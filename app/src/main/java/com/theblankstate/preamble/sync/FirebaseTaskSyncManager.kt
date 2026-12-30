package com.theblankstate.preamble.sync

import androidx.annotation.Keep
import com.theblankstate.preamble.billing.PremiumGate
import com.theblankstate.preamble.billing.PremiumState
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.theblankstate.preamble.data.Task
import com.theblankstate.preamble.data.TaskDao
import com.theblankstate.preamble.data.TaskTagOverride
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

class FirebaseTaskSyncManager(
    context: Context,
    private val dao: TaskDao
) {
    private val prefs: SharedPreferences = context.getSharedPreferences("preamble_sync_prefs", Context.MODE_PRIVATE)
    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance(FIRESTORE_DATABASE_ID)
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)

    private val pendingUpserts = ConcurrentHashMap.newKeySet<String>()
    private val pendingDeletes = ConcurrentHashMap.newKeySet<String>()
    private val recentLocalWrites = ConcurrentHashMap<String, Long>()

    private val applicationContext = context.applicationContext
    private val reconcileMutex = Mutex()
    // Only local database work holds this lock. A slow network must never block sign-out.
    private val accountMutex = Mutex()
    private var restoredUid: String? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var started = false

    private fun canSync(uid: String): Boolean =
        auth.currentUser?.uid == uid && PremiumGate.cloudBackupAllowed

    private fun taskSyncKey(uid: String) = "$PREFS_LAST_TASK_SYNC:$uid"
    private fun tagSyncKey(uid: String) = "$PREFS_LAST_TAG_SYNC:$uid"

    fun start() {
        if (started) {
            Log.d(TAG, "start() called but already started")
            return
        }
        started = true
        Log.i(TAG, "FirebaseTaskSyncManager started, database=$FIRESTORE_DATABASE_ID")
        registerNetworkCallback()
        // A paid user can sign in before the quota response or upgrade in place.
        // Reconcile only on activation, never on each change to the AI balance.
        appScope.launch {
            PremiumState.snapshot.map { Triple(it.userId, it.isPro, it.cloudBackupAllowed) }
                .distinctUntilChanged().collect { (uid, pro, backup) ->
                    if (uid == null) {
                        GoogleSyncWorker.cancelPeriodic(applicationContext)
                        return@collect
                    }
                    // Restore offline data on Free too, before starting either sync.
                    if (!restoreAccount(uid)) return@collect
                    if (pro && PremiumGate.googleSyncAllowed &&
                        (GoogleCalendarManager.isLinked.value || GoogleTasksManager.isLinked.value)) {
                        GoogleSyncWorker.schedulePeriodic(applicationContext)
                        GoogleSyncQueueWorker.enqueue(applicationContext)
                        GoogleSyncWorker.enqueueImmediate(applicationContext, reason = "premium_active")
                    } else {
                        GoogleSyncWorker.cancelPeriodic(applicationContext)
                    }
                    if (backup) appScope.launch { reconcile(uid) }
                }
        }
    }

    private suspend fun restoreAccount(uid: String): Boolean = accountMutex.withLock {
        if (auth.currentUser?.uid != uid) return@withLock false
        if (restoredUid != uid) {
            try {
                dao.restoreForLogin(uid)
                restoredUid = uid
            } catch (e: android.database.SQLException) {
                Log.e(TAG, "Unable to restore offline tasks", e)
                return@withLock false
            }
        }
        true
    }

    suspend fun signOutKeepingLocalData() {
        val uid = auth.currentUser?.uid ?: return
        if (canSync(uid)) flushPendingWrites(timeoutMs = 2_000L)
        accountMutex.withLock {
            if (auth.currentUser?.uid != uid) return@withLock
            // Finish the move even if Settings is dismissed mid-transaction.
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                dao.archiveForLogout(uid)
                restoredUid = null
                if (GoogleCalendarManager.isLinked.value) GoogleCalendarManager.unlink(applicationContext)
                if (GoogleTasksManager.isLinked.value) GoogleTasksManager.unlink(applicationContext)
                com.theblankstate.preamble.notification.PushTokenCleanup.clearForSignOut(uid)
                com.theblankstate.preamble.auth.AuthManager.signOut()
            }
        }
    }

    suspend fun runParityCheckNow(): MirrorParitySummary? {
        val uid = auth.currentUser?.uid ?: return null
        if (!canSync(uid)) return null
        Log.i(TAG, "Manual parity check requested for uid=$uid")
        return verifyMirrorParity(uid)
    }

    suspend fun pushTask(task: Task) {
        Log.d(TAG, "pushTask called: id=${task.id} title=${task.title} source=${task.source}")

        // Cloud backup is the headline Premium capability. On the free plan tasks
        // stay in Room on the device and are never uploaded — note this only
        // stops *new* uploads. Anything already in Firestore from a previous
        // subscription is deliberately left untouched, so a lapsed subscriber
        // loses syncing, never data.
        if (!PremiumGate.cloudBackupAllowed) {
            Log.d(TAG, "Skipping pushTask(${task.id}) - cloud backup is Premium-only")
            return
        }

        // Don't push calendar events or Google Tasks to Firebase
        if (task.source != "local") {
            Log.d(TAG, "Skipping pushTask(${task.id}) - source is ${task.source}, not local")
            return
        }
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Log.d(TAG, "Skipping pushTask(${task.id}) because no authenticated user")
            return
        }
        Log.d(TAG, "Pushing task to Firestore: uid=$uid taskId=${task.id}")
        rememberLocalWrite(task.id)
        pendingDeletes.remove(task.id)
        pendingUpserts.add(task.id)
        
        appScope.launch {
            try {
                if (!canSync(uid)) return@launch
                val remoteTask = RemoteTask.fromLocal(task, uid)
                taskDoc(uid, task.id).set(remoteTask).await()
                Log.i(TAG, "Firestore pushTask SUCCESS: uid=$uid taskId=${task.id}")
            } catch (exception: Exception) {
                Log.e(TAG, "Firestore pushTask FAILED: uid=$uid taskId=${task.id}", exception)
            } finally {
                pendingUpserts.remove(task.id)
            }
        }
    }

    suspend fun deleteTask(taskId: String) {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Log.d(TAG, "Skipping deleteTask($taskId) because no authenticated user")
            return
        }
        if (!canSync(uid) && !prefs.contains(taskSyncKey(uid))) return
        Log.d(TAG, "Deleting task from Firestore: uid=$uid taskId=$taskId")
        rememberLocalWrite(taskId)
        pendingUpserts.remove(taskId)
        pendingDeletes.add(taskId)
        appScope.launch {
            try {
                if (auth.currentUser?.uid != uid) return@launch
                taskDoc(uid, taskId).delete().await()
                Log.i(TAG, "Firestore deleteTask SUCCESS: uid=$uid taskId=$taskId")
            } catch (exception: Exception) {
                Log.e(TAG, "Firestore deleteTask failed for uid=$uid taskId=$taskId", exception)
            } finally {
                pendingDeletes.remove(taskId)
                Log.v(TAG, "deleteTask finalized: pendingDeletes=${pendingDeletes.size} pendingUpserts=${pendingUpserts.size}")
            }
        }
    }

    // ── Tag Override Firebase Sync ──

    /**
     * Push a tag override to Firebase for cross-device sync.
     * Stored at tagOverrides/{uid::googleId}
     */
    suspend fun pushTagOverride(googleId: String, tags: String) {
        val uid = auth.currentUser?.uid ?: return
        if (!canSync(uid)) return
        Log.d(TAG, "pushTagOverride called: uid=$uid googleId=$googleId tagsLen=${tags.length}")
        val updatedTimestamp = System.currentTimeMillis()
        pushTagOverrideToDatastores(
            uid = uid,
            override = TaskTagOverride(
                googleId = googleId,
                tags = tags,
                updatedTimestamp = updatedTimestamp
            )
        )
        Log.d(TAG, "Pushed tag override: $googleId -> $tags")
    }

    /**
     * Delete a tag override from Firebase.
     */
    suspend fun deleteTagOverride(googleId: String) {
        val uid = auth.currentUser?.uid ?: return
        if (!canSync(uid) && !prefs.contains(tagSyncKey(uid))) return
        Log.d(TAG, "deleteTagOverride called: uid=$uid googleId=$googleId")
        appScope.launch {
            try {
                if (auth.currentUser?.uid != uid) return@launch
                tagOverrideDoc(uid, googleId).delete().await()
                Log.i(TAG, "deleteTagOverride SUCCESS: uid=$uid googleId=$googleId")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete Firestore tag override for $googleId", e)
            }
        }
        Log.d(TAG, "Deleted tag override: $googleId")
    }

    suspend fun syncAllLocalToRemote() {
        val uid = auth.currentUser?.uid ?: return
        if (!canSync(uid)) return
        uploadLocalChanges(uid, 0L, 0L)
    }

    private suspend fun uploadLocalChanges(uid: String, taskSince: Long, tagSince: Long) {
        if (!canSync(uid)) return
        // Bound concurrent writes and avoid re-uploading the full database on
        // every foreground transition or reconnect. Firestore queues offline writes.
        val tasks = dao.getAllLocalTasks().filter { taskSince == 0L || it.updatedTimestamp >= taskSince }
        for (chunk in tasks.chunked(100)) {
            if (!canSync(uid)) return
            val batch = firestore.batch()
            chunk.forEach { task ->
                batch.set(taskDoc(uid, task.id), RemoteTask.fromLocal(task, uid))
            }
            batch.commit().await()
        }
        val overrides = dao.getAllTagOverrides().filter { tagSince == 0L || it.updatedTimestamp >= tagSince }
        for (override in overrides) {
            if (!canSync(uid)) return
            pushTagOverrideToDatastores(uid, override)
        }
    }

    suspend fun forceSyncBidirectional() {
        val uid = auth.currentUser?.uid ?: return
        reconcile(uid, force = true)
    }

    // Restore before upload so a stale device cannot overwrite newer cloud edits.
    // Missing remote rows may be perfectly valid local tasks created on Free.
    private suspend fun reconcile(uid: String, force: Boolean = false) = reconcileMutex.withLock {
        if (!canSync(uid) || !restoreAccount(uid)) return@withLock
        if (force) prefs.edit().remove(taskSyncKey(uid)).remove(tagSyncKey(uid)).apply()
        val taskSince = prefs.getLong(taskSyncKey(uid), 0L)
        val tagSince = prefs.getLong(tagSyncKey(uid), 0L)
        try {
            ensureUserProfile(uid)
            if (syncDelta(uid)) uploadLocalChanges(uid, taskSince, tagSince)
        } catch (e: Exception) {
            // Retry the same interval on reconnection instead of dropping offline changes.
            prefs.edit().putLong(taskSyncKey(uid), taskSince).putLong(tagSyncKey(uid), tagSince).apply()
            Log.w(TAG, "Backup reconciliation failed", e)
        }
    }

    suspend fun flushPendingWrites(timeoutMs: Long = 8000L): Boolean {
        auth.currentUser?.uid ?: return true
        Log.d(TAG, "flushPendingWrites requested with timeoutMs=$timeoutMs")
        return withTimeoutOrNull(timeoutMs) {
            try {
                firestore.waitForPendingWrites().await()
                Log.i(TAG, "flushPendingWrites SUCCESS")
                true
            } catch (exception: Exception) {
                Log.e(TAG, "Firestore flushPendingWrites failed", exception)
                false
            }
        } ?: run {
            Log.w(TAG, "flushPendingWrites timed out after ${timeoutMs}ms")
            false
        }
    }

    /**
     * Incrementally sync tasks changed since lastSyncAt.
     * Reads only the delta — drastically cheaper than a full collection snapshot listener.
     */
    private suspend fun syncDelta(uid: String): Boolean {
        if (!canSync(uid)) return false
        Log.d(TAG, "syncDelta started for uid=$uid")
        try {
            // -- Tasks delta --
            val lastTaskSync = prefs.getLong(taskSyncKey(uid), 0L)
            val now = System.currentTimeMillis()

            val deltaQuery = if (lastTaskSync > 0L) {
                Log.i(COST_OPT_TAG, "[DELTA_QUERY] tasks: fetching only changed since ${lastTaskSync}ms ago — SAVES reading all unchanged tasks")
                tasksQueryForUid(uid).whereGreaterThan("updatedTimestamp", lastTaskSync)
            } else {
                Log.i(COST_OPT_TAG, "[FULL_QUERY] tasks: first-ever sync, reading full collection (one-time cost)")
                tasksQueryForUid(uid)
            }

            val changedTasks = deltaQuery.get().await().documents.mapNotNull { doc ->
                val remote = doc.toObject(RemoteTask::class.java) ?: return@mapNotNull null
                remote.toLocal(decodeFirestoreDocId(doc.id))
            }
            Log.i(COST_OPT_TAG, "[DELTA_RESULT] tasks: read ${changedTasks.size} docs (vs full collection without optimization)")
            accountMutex.withLock {
                if (!canSync(uid)) return false
                if (changedTasks.isNotEmpty()) mergeRemoteIntoLocal(changedTasks, isFull = lastTaskSync == 0L)
            }

            // -- Deleted tasks (tombstone collection) --
            if (lastTaskSync > 0L) {
                Log.d(COST_OPT_TAG, "[TOMBSTONE] querying deletedTasks since lastSync=$lastTaskSync")
                val deletedIds = firestore.collection("deletedTasks")
                    .whereEqualTo("uid", uid)
                    .whereGreaterThan("deletedAt", lastTaskSync)
                    .get().await()
                    .documents.mapNotNull { it.getString("taskId") }
                Log.i(COST_OPT_TAG, "[TOMBSTONE] found ${deletedIds.size} deleted tasks to remove locally")
                accountMutex.withLock {
                    if (!canSync(uid)) return false
                    for (taskId in deletedIds) {
                        if (!pendingUpserts.contains(taskId) && !isRecentLocalWrite(taskId, now)) {
                            dao.deleteTaskById(taskId)
                        }
                    }
                }
            }

            // -- Tag overrides delta --
            val lastTagSync = prefs.getLong(tagSyncKey(uid), 0L)
            val tagDeltaQuery = if (lastTagSync > 0L) {
                Log.i(COST_OPT_TAG, "[DELTA_QUERY] tagOverrides: fetching only changed since ${lastTagSync}ms ago")
                tagOverridesQueryForUid(uid).whereGreaterThan("updatedTimestamp", lastTagSync)
            } else {
                Log.i(COST_OPT_TAG, "[FULL_QUERY] tagOverrides: first-ever sync")
                tagOverridesQueryForUid(uid)
            }
            val changedOverrides = tagDeltaQuery.get().await().documents.mapNotNull { doc ->
                val googleId = doc.getString("googleId") ?: decodeFirestoreDocId(doc.id)
                val tags = doc.getString("tags") ?: return@mapNotNull null
                val updatedTs = doc.getLong("updatedTimestamp") ?: System.currentTimeMillis()
                TaskTagOverride(googleId = googleId, tags = tags, updatedTimestamp = updatedTs)
            }
            Log.i(COST_OPT_TAG, "[DELTA_RESULT] tagOverrides: read ${changedOverrides.size} docs")
            accountMutex.withLock {
                if (!canSync(uid)) return false
                if (changedOverrides.isNotEmpty()) mergeTagOverridesFromRemote(changedOverrides)
            }

            prefs.edit()
                .putLong(taskSyncKey(uid), now)
                .putLong(tagSyncKey(uid), now)
                .apply()
            Log.i(COST_OPT_TAG, "[SYNC_DONE] syncDelta completed — tasks:${changedTasks.size} tagOverrides:${changedOverrides.size} uid=$uid")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "syncDelta failed", e)
            return false
        }
    }

    /** Called by FCM data message or foreground transition. Debounced by DELTA_SYNC_THRESHOLD_MS. */
    fun triggerSyncIfNeeded() {
        appScope.launch {
            // Free plan: no cloud round-trip at all. Checked here as well as in
            // pushTask so a free user costs zero Firestore reads, not just zero
            // writes.
            if (!PremiumGate.cloudBackupAllowed) {
                Log.d(COST_OPT_TAG, "[GATE] delta sync skipped - cloud backup is Premium-only")
                return@launch
            }
            val uid = auth.currentUser?.uid ?: return@launch
            val lastSync = prefs.getLong(taskSyncKey(uid), 0L)
            val elapsed = System.currentTimeMillis() - lastSync
            if (elapsed >= DELTA_SYNC_THRESHOLD_MS) {
                Log.i(COST_OPT_TAG, "[TRIGGER] triggerSyncIfNeeded: firing delta sync (${elapsed}ms since last sync)")
                reconcile(uid)
            } else {
                Log.d(COST_OPT_TAG, "[TRIGGER_DEBOUNCED] skipped delta — only ${elapsed}ms since last sync (threshold=${DELTA_SYNC_THRESHOLD_MS}ms)")
            }
        }
    }

    private suspend fun mergeTagOverridesFromRemote(remoteOverrides: List<TaskTagOverride>) {
        Log.d(TAG, "mergeTagOverridesFromRemote: received=${remoteOverrides.size}")
        var upserts = 0
        for (remote in remoteOverrides) {
            val local = dao.getTagOverride(remote.googleId)
            if (local == null || remote.updatedTimestamp >= local.updatedTimestamp) {
                dao.upsertTagOverride(remote)
                upserts++
            }
        }
        Log.d(TAG, "mergeTagOverridesFromRemote completed: upserts=$upserts")
    }

    private suspend fun mergeRemoteIntoLocal(remoteTasks: List<Task>, isFull: Boolean = false) {
        Log.d(TAG, "mergeRemoteIntoLocal: received ${remoteTasks.size} tasks from Firestore (isFull=$isFull)")
        // Only load local-origin tasks for merging (skip calendar/google-tasks)
        val localTasks = dao.getAllLocalTasks()
        val localById = localTasks.associateBy { it.id }

        val upserts = remoteTasks.filter { remote ->
            if (pendingUpserts.contains(remote.id) || pendingDeletes.contains(remote.id)) {
                false
            } else {
                val local = localById[remote.id]
                local == null || remote.updatedTimestamp >= local.updatedTimestamp
            }
        }.map { remote ->
            // Preserve local remindersJson if remote doesn't have it (backward compat:
            // old Firestore docs were pushed before remindersJson was synced)
            val local = localById[remote.id]
            if (local == null) remote else remote.copy(
                remindersJson = remote.remindersJson ?: local.remindersJson,
                deferredFromDate = remote.deferredFromDate ?: local.deferredFromDate,
            )
        }

        if (upserts.isNotEmpty()) {
            dao.insertTasks(upserts)
        }

        // Deletions require an explicit tombstone. A partial restore, interrupted
        // sync or newly upgraded device must never prune an unbacked local task.
        Log.d(TAG, "Merged ${upserts.size} tasks from backup")
    }

    private suspend fun verifyMirrorParity(uid: String): MirrorParitySummary? {
        try {
            Log.d(TAG, "verifyMirrorParity started for uid=$uid")
            // Compare local Room and Firestore task IDs.
            val localTaskIds = dao.getAllLocalTasks().map { it.id }.toSet()

            val firestoreTaskIds = tasksQueryForUid(uid).get().await().documents.mapNotNull { doc ->
                val id = doc.getString("id")
                when {
                    !id.isNullOrBlank() -> id
                    else -> decodeFirestoreDocId(doc.id)
                }
            }.toSet()

            // Compare local Room and Firestore tag override IDs.
            val localTagOverrideIds = dao.getAllTagOverrides().map { it.googleId }.toSet()

            val firestoreTagOverrideIds = tagOverridesQueryForUid(uid).get().await().documents.mapNotNull { doc ->
                val googleId = doc.getString("googleId")
                when {
                    !googleId.isNullOrBlank() -> googleId
                    else -> decodeFirestoreDocId(doc.id)
                }
            }.toSet()

            val tasksDiff = logParitySetDiff(
                label = "tasks",
                uid = uid,
                baselineIds = localTaskIds,
                firestoreIds = firestoreTaskIds
            )
            val tagOverridesDiff = logParitySetDiff(
                label = "tagOverrides",
                uid = uid,
                baselineIds = localTagOverrideIds,
                firestoreIds = firestoreTagOverrideIds
            )
            val summary = MirrorParitySummary(
                tasksMatch = tasksDiff.matches,
                tagOverridesMatch = tagOverridesDiff.matches,
                tasksBaselineCount = tasksDiff.baselineCount,
                tasksFirestoreCount = tasksDiff.firestoreCount,
                tagOverridesBaselineCount = tagOverridesDiff.baselineCount,
                tagOverridesFirestoreCount = tagOverridesDiff.firestoreCount
            )
            Log.i(
                TAG,
                "verifyMirrorParity completed for uid=$uid: isMatch=${summary.isMatch} tasks=${summary.tasksBaselineCount}/${summary.tasksFirestoreCount} tagOverrides=${summary.tagOverridesBaselineCount}/${summary.tagOverridesFirestoreCount}"
            )
            return summary
        } catch (exception: Exception) {
            Log.w(TAG, "Parity check failed for uid=$uid", exception)
            return null
        }
    }

    private fun logParitySetDiff(
        label: String,
        uid: String,
        baselineIds: Set<String>,
        firestoreIds: Set<String>
    ): ParitySetDiff {
        val missingInFirestore = (baselineIds - firestoreIds).take(PARITY_SAMPLE_LIMIT)
        val missingInBaseline = (firestoreIds - baselineIds).take(PARITY_SAMPLE_LIMIT)
        val matches = missingInFirestore.isEmpty() && missingInBaseline.isEmpty()

        if (matches) {
            Log.i(
                TAG,
                "Parity OK for $label uid=$uid count=${baselineIds.size}"
            )
            return ParitySetDiff(matches = true, baselineCount = baselineIds.size, firestoreCount = firestoreIds.size)
        }

        Log.w(
            TAG,
            "Parity mismatch for $label uid=$uid baseline=${baselineIds.size} firestore=${firestoreIds.size} " +
                "missingInFirestore=${missingInFirestore.size} missingInBaseline=${missingInBaseline.size} " +
                "sampleMissingInFirestore=$missingInFirestore sampleMissingInBaseline=$missingInBaseline"
        )
        return ParitySetDiff(matches = false, baselineCount = baselineIds.size, firestoreCount = firestoreIds.size)
    }

    private suspend fun pushTagOverrideToDatastores(uid: String, override: TaskTagOverride) {
        val data = mapOf(
            "uid" to uid,
            "googleId" to override.googleId,
            "tags" to override.tags,
            "updatedTimestamp" to override.updatedTimestamp
        )

        appScope.launch {
            try {
                if (!canSync(uid)) return@launch
                tagOverrideDoc(uid, override.googleId)
                    .set(data)
                    .await()
                Log.v(TAG, "pushTagOverrideToDatastores SUCCESS: uid=$uid googleId=${override.googleId}")
            } catch (exception: Exception) {
                Log.e(TAG, "Failed to write tag override to Firestore for ${override.googleId}", exception)
            }
        }
    }

    private fun registerNetworkCallback() {
        if (networkCallback != null) return

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Log.i(TAG, "Network became available; triggering delta sync")
                if (PremiumGate.cloudBackupAllowed) triggerSyncIfNeeded()
                else if (auth.currentUser != null && PremiumState.isReady &&
                    com.theblankstate.preamble.ai.AiQuotaManager.quota.value.userId == null) {
                    PremiumState.invalidate()
                }
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        try {
            connectivityManager.registerNetworkCallback(request, callback)
            networkCallback = callback
            Log.d(TAG, "Network callback registered")
        } catch (exception: Exception) {
            Log.w(TAG, "Failed to register network callback", exception)
        }
    }

    private suspend fun ensureUserProfile(uid: String) {
        val user = auth.currentUser
        val now = System.currentTimeMillis()
        val profile = mutableMapOf<String, Any>(
            "uid" to uid,
            "lastSeenAt" to now,
            "updatedTimestamp" to now,
            "appVersionCode" to com.theblankstate.preamble.BuildConfig.VERSION_CODE,
            "appVersionName" to com.theblankstate.preamble.BuildConfig.VERSION_NAME
        )
        user?.email?.takeIf { it.isNotBlank() }?.let { profile["email"] = it }

        try {
            firestore.collection("users")
                .document(uid)
                .set(profile, com.google.firebase.firestore.SetOptions.merge())
                .await()
        } catch (exception: Exception) {
            Log.w(TAG, "Failed to ensure user profile for uid=$uid", exception)
        }
    }

    private fun rememberLocalWrite(taskId: String) {
        recentLocalWrites[taskId] = System.currentTimeMillis()
        Log.v(TAG, "rememberLocalWrite: taskId=$taskId recentWrites=${recentLocalWrites.size}")
    }

    private fun isRecentLocalWrite(taskId: String, now: Long): Boolean {
        val last = recentLocalWrites[taskId] ?: return false
        return now - last < LOCAL_WRITE_GRACE_MS
    }

    private fun tasksCollection() = firestore.collection("tasks")

    private fun tasksQueryForUid(uid: String) =
        tasksCollection().whereEqualTo("uid", uid)

    private fun taskDoc(uid: String, taskId: String) =
        tasksCollection().document(firestoreDocId("$uid::$taskId"))

    private fun tagOverridesCollection() = firestore.collection("tagOverrides")

    private fun tagOverridesQueryForUid(uid: String) =
        tagOverridesCollection().whereEqualTo("uid", uid)

    private fun tagOverrideDoc(uid: String, googleId: String) =
        tagOverridesCollection().document(firestoreDocId("$uid::$googleId"))

    private fun firestoreDocId(rawId: String): String = rawId.replace("/", "%2F")

    private fun decodeFirestoreDocId(rawId: String): String = rawId.replace("%2F", "/")

    companion object {
        private const val TAG = "FirebaseTaskSync"
        /** Unified cost-optimization tag — filter Logcat with: tag:COST_OPT */
        const val COST_OPT_TAG = "COST_OPT"
        private const val LOCAL_WRITE_GRACE_MS = 15_000L
        private const val PARITY_SAMPLE_LIMIT = 10
        private const val FIRESTORE_DATABASE_ID = "preamble"
        private const val PREFS_LAST_TASK_SYNC = "last_task_sync_at"
        private const val PREFS_LAST_TAG_SYNC = "last_tag_override_sync_at"
        private const val DELTA_SYNC_THRESHOLD_MS = 60_000L

        @Volatile
        private var persistenceInitialized = false

        fun enableOfflinePersistence() {
            if (persistenceInitialized) return
            synchronized(this) {
                if (persistenceInitialized) return
                // Firestore Android SDK enables local persistence by default.
                FirebaseFirestore.getInstance(FIRESTORE_DATABASE_ID)
                persistenceInitialized = true
            }
        }
    }
}

data class MirrorParitySummary(
    val tasksMatch: Boolean,
    val tagOverridesMatch: Boolean,
    val tasksBaselineCount: Int,
    val tasksFirestoreCount: Int,
    val tagOverridesBaselineCount: Int,
    val tagOverridesFirestoreCount: Int
) {
    val isMatch: Boolean
        get() = tasksMatch && tagOverridesMatch
}

private data class ParitySetDiff(
    val matches: Boolean,
    val baselineCount: Int,
    val firestoreCount: Int
)

/** @Keep: deserialized by Firestore `toObject`. See WorkspaceRepository. */
@Keep
@Suppress("unused")
data class RemoteTask(
    var uid: String = "",
    var id: String = "",
    var title: String = "",
    var isCompleted: Boolean = false,
    var createdDate: String = "",
    var createdTimestamp: Long = 0L,
    var completedTimestamp: Long? = null,
    var deadlineTime: String? = null,
    var updatedTimestamp: Long = 0L,
    var source: String = "local",
    var priority: Int = 0,
    var description: String? = null,
    var recurrenceType: String? = null,
    var recurrenceInterval: Int? = null,
    var recurrenceDays: String? = null,
    var recurrenceEndDate: String? = null,
    var recurrenceParentId: String? = null,
    var parentTaskId: String? = null,
    var tags: String? = null,
    var googleCalendarId: String? = null,
    var googleRecurrenceInfo: String? = null,
    var completedDate: String? = null,
    var subtasksJson: String? = null,
    var customAlarmTimeMs: Long? = null,
    var isAlarmPaused: Boolean = false,
    var snoozedUntil: Long? = null,
    var mediaJson: String? = null,
    var linksJson: String? = null,
    var remindersJson: String? = null,
    var deferredFromDate: String? = null,
    var isHabit: Boolean = false,
    var habitSuperStreakCount: Int = 0,
    var isEvent: Boolean = false,
    var eventIcon: String? = null,
    var eventColor: String? = null
) {
    fun toLocal(fallbackId: String): Task? {
        val resolvedId = id.ifBlank { fallbackId }
        if (resolvedId.isBlank() || title.isBlank() || createdDate.isBlank()) return null

        val safeCreated = if (createdTimestamp > 0L) createdTimestamp else System.currentTimeMillis()
        val safeUpdated = if (updatedTimestamp > 0L) updatedTimestamp else safeCreated

        return Task(
            id = resolvedId,
            title = title,
            isCompleted = isCompleted,
            createdDate = createdDate,
            createdTimestamp = safeCreated,
            completedTimestamp = completedTimestamp,
            deadlineTime = deadlineTime,
            updatedTimestamp = safeUpdated,
            source = source,
            priority = priority,
            description = description,
            recurrenceType = recurrenceType,
            recurrenceInterval = recurrenceInterval,
            recurrenceDays = recurrenceDays,
            recurrenceEndDate = recurrenceEndDate,
            recurrenceParentId = recurrenceParentId,
            parentTaskId = parentTaskId,
            tags = tags,
            googleCalendarId = googleCalendarId,
            googleRecurrenceInfo = googleRecurrenceInfo,
            completedDate = completedDate,
            subtasksJson = subtasksJson,
            customAlarmTimeMs = customAlarmTimeMs,
            isAlarmPaused = isAlarmPaused,
            snoozedUntil = snoozedUntil,
            mediaJson = mediaJson,
            linksJson = linksJson,
            remindersJson = remindersJson,
            deferredFromDate = deferredFromDate,
            isHabit = isHabit,
            habitSuperStreakCount = habitSuperStreakCount,
            isEvent = isEvent,
            eventIcon = eventIcon,
            eventColor = eventColor
        )
    }

    companion object {
        fun fromLocal(task: Task, uid: String): RemoteTask {
            return RemoteTask(
                uid = uid,
                id = task.id,
                title = task.title,
                isCompleted = task.isCompleted,
                createdDate = task.createdDate,
                createdTimestamp = task.createdTimestamp,
                completedTimestamp = task.completedTimestamp,
                deadlineTime = task.deadlineTime,
                updatedTimestamp = task.updatedTimestamp,
                source = task.source,
                priority = task.priority,
                description = task.description,
                recurrenceType = task.recurrenceType,
                recurrenceInterval = task.recurrenceInterval,
                recurrenceDays = task.recurrenceDays,
                recurrenceEndDate = task.recurrenceEndDate,
                recurrenceParentId = task.recurrenceParentId,
                parentTaskId = task.parentTaskId,
                tags = task.tags,
                googleCalendarId = task.googleCalendarId,
                googleRecurrenceInfo = task.googleRecurrenceInfo,
                completedDate = task.completedDate,
                subtasksJson = task.subtasksJson,
                customAlarmTimeMs = task.customAlarmTimeMs,
                isAlarmPaused = task.isAlarmPaused,
                snoozedUntil = task.snoozedUntil,
                mediaJson = task.mediaJson,
                linksJson = task.linksJson,
                remindersJson = task.remindersJson,
                deferredFromDate = task.deferredFromDate,
                isHabit = task.isHabit,
                habitSuperStreakCount = task.habitSuperStreakCount,
                isEvent = task.isEvent,
                eventIcon = task.eventIcon,
                eventColor = task.eventColor
            )
        }
    }
}

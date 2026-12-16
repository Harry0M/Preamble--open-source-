package com.theblankstate.preamble.repository

import android.content.Context
import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.theblankstate.preamble.billing.PremiumGate
import com.theblankstate.preamble.billing.PremiumState
import com.theblankstate.preamble.data.FocusSession
import com.theblankstate.preamble.data.FocusSessionDao
import com.theblankstate.preamble.data.PreambleDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Room owns the history. Only the application instance starts the optional backup worker. */
class TimerSessionRepository(
    context: Context,
    private val dao: FocusSessionDao = PreambleDatabase.getInstance(context).focusSessionDao()
) {
    private val prefs = context.applicationContext
        .getSharedPreferences("preamble_timer_sync_prefs", Context.MODE_PRIVATE)
    private val firestore by lazy { FirebaseFirestore.getInstance("preamble") }
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private var syncJob: Job? = null

    @Synchronized
    fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            PremiumState.snapshot.map { if (it.cloudBackupAllowed) it.userId else null }
                .distinctUntilChanged()
                .collectLatest { uid ->
                    // Changing accounts or losing access cancels the old account's sync.
                    if (uid == null) return@collectLatest
                    requestSync()
                    while (true) {
                        requests.receive()
                        if (!canSync(uid)) continue
                        // A failed restore must not prevent a local backup, and vice versa.
                        attempt("restore") { restoreChanges(uid) }
                        attempt("upload") { uploadPending(uid) }
                    }
                }
        }
    }

    private fun canSync(uid: String): Boolean {
        val user = FirebaseAuth.getInstance().currentUser ?: return false
        return !user.isAnonymous && user.uid == uid && PremiumGate.cloudBackupAllowed &&
            PremiumState.snapshot.value.userId == uid
    }

    /** Foreground, entitlement and local-save triggers share a single conflated queue. */
    fun requestSync() {
        if (PremiumState.isReady && PremiumGate.cloudBackupAllowed) requests.trySend(Unit)
    }

    suspend fun saveSession(session: FocusSession) {
        // The timer captures identity when it starts. Never assign previous/guest
        // sessions to the account that happens to be signed in when it stops.
        dao.insertSession(session.copy(backupPending = !session.ownerUid.isNullOrBlank()))
        if (session.ownerUid != null) requestSync()
    }

    private suspend fun attempt(operation: String, action: suspend () -> Unit) {
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Timer $operation deferred until the next sync", e)
        }
    }

    private suspend fun uploadPending(uid: String) {
        val collection = firestore.collection("users").document(uid).collection("timer_sessions")
        while (canSync(uid)) {
            val rows = dao.pendingBackups(uid, BATCH_SIZE)
            if (rows.isEmpty() || !canSync(uid)) return
            val batch = firestore.batch()
            for (session in rows) {
                batch.set(collection.document(session.id), mapOf(
                    "sessionId" to session.id,
                    "taskId" to session.taskId,
                    "taskName" to session.taskTitle,
                    "durationSelected" to session.durationSelectedSeconds,
                    "actualDurationCompleted" to session.actualDurationCompletedSeconds,
                    "startedAt" to session.startTimestamp,
                    "endedAt" to session.endTimestamp,
                    "completionStatus" to session.completionStatus,
                    "createdTimestamp" to session.createdTimestamp,
                    "date" to session.date,
                    // A session recorded offline belongs in the next restore even if it started days ago.
                    "updatedAt" to FieldValue.serverTimestamp()
                ))
            }
            if (!canSync(uid)) return
            batch.commit().await()
            dao.markBackedUp(uid, rows.map { it.id })
            if (rows.size < BATCH_SIZE) return
        }
    }

    private suspend fun restoreChanges(uid: String) {
        val key = "timer_restore_$uid"
        val lastCheck = prefs.getLong("$key.checked", 0L)
        if (System.currentTimeMillis() - lastCheck in 0 until RESTORE_INTERVAL_MS) return
        val base = firestore.collection("users").document(uid).collection("timer_sessions")
            .orderBy("updatedAt").orderBy(FieldPath.documentId()).limit(BATCH_SIZE.toLong())
        var query = base
        prefs.getString("$key.id", null)?.let { id ->
            val stamp = prefs.getLong("$key.stamp", 0L)
            val nanos = prefs.getInt("$key.nanos", -1)
            // Pre-migration backups used numeric milliseconds. New backups use server timestamps.
            val value: Any = if (nanos < 0) stamp else Timestamp(stamp, nanos)
            query = base.startAfter(value, id)
        }
        while (canSync(uid)) {
            val snapshot = query.get(Source.SERVER).await()
            if (!canSync(uid) || snapshot.metadata.hasPendingWrites()) return
            val documents = snapshot.documents
            if (documents.isNotEmpty()) {
                val sessions = documents.mapNotNull { parseSession(it, uid) }
                // Insert-only restore never clobbers a pending write or another account's local row.
                if (sessions.isNotEmpty()) dao.restoreSessions(sessions)
                val last = documents.last()
                val updatedAt = last.get("updatedAt")
                val cursor = prefs.edit().putString("$key.id", last.id)
                when (updatedAt) {
                    is Timestamp -> cursor.putLong("$key.stamp", updatedAt.seconds)
                        .putInt("$key.nanos", updatedAt.nanoseconds)
                    is Number -> cursor.putLong("$key.stamp", updatedAt.toLong()).putInt("$key.nanos", -1)
                    else -> return
                }
                // Advance only after Room has committed this entire page. The document ID
                // disambiguates the identical server timestamps produced by a batch write.
                cursor.apply()
                query = base.startAfter(last)
            }
            if (documents.size < BATCH_SIZE) {
                prefs.edit().putLong("$key.checked", System.currentTimeMillis()).apply()
                return
            }
        }
    }

    private fun parseSession(doc: DocumentSnapshot, uid: String): FocusSession? {
        return try {
            val started = doc.getLong("startedAt") ?: doc.getLong("startTimestamp") ?: return null
            val ended = doc.getLong("endedAt") ?: doc.getLong("endTimestamp") ?: started
            val actual = doc.getLong("actualDurationCompleted")
                ?: doc.getLong("actualDurationCompletedSeconds") ?: doc.getLong("durationSeconds") ?: return null
            if (actual !in 1L..Int.MAX_VALUE.toLong()) return null
            val selected = doc.getLong("durationSelected") ?: doc.getLong("durationSelectedSeconds") ?: actual
            FocusSession(
                id = doc.id,
                taskId = doc.getString("taskId"),
                taskTitle = doc.getString("taskName") ?: doc.getString("taskTitle"),
                startTimestamp = started,
                endTimestamp = ended,
                durationSeconds = actual.toInt(),
                durationSelectedSeconds = selected.toInt(),
                actualDurationCompletedSeconds = actual.toInt(),
                completionStatus = doc.getString("completionStatus") ?: "COMPLETED",
                createdTimestamp = doc.getLong("createdTimestamp") ?: started,
                date = doc.getString("date") ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(started)),
                ownerUid = uid
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "Skipping an invalid timer backup", e)
            null
        }
    }

    private companion object {
        const val TAG = "TimerCloudSync"
        const val BATCH_SIZE = 50
        val RESTORE_INTERVAL_MS = TimeUnit.MINUTES.toMillis(15)
    }
}
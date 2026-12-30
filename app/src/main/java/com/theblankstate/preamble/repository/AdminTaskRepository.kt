package com.theblankstate.preamble.repository

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.theblankstate.preamble.data.AdminTask
import com.theblankstate.preamble.analytics.AnalyticsManager
import com.theblankstate.preamble.notification.TaskNotificationService
import com.theblankstate.preamble.sync.GoogleCalendarManager
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import com.theblankstate.preamble.R

/**
 * Fetches admin-pushed broadcast tasks from Firestore and manages
 * dismiss state locally via SharedPreferences.
 *
 * Also generates feature-discovery tasks based on user's current
 * feature adoption state (e.g. "Try custom theme" if not yet unlocked).
 */
class AdminTaskRepository(private val appContext: Context) {

    companion object {
        private const val TAG = "AdminTaskRepo"
        private const val FIRESTORE_DB_ID = "preamble"
        private const val COLLECTION = "broadcasts"
        private const val PREFS_NAME = "admin_task_prefs"
        private const val KEY_DISMISSED = "dismissed_ids"
        private const val KEY_INTERACTED = "interacted_ids"
        private const val KEY_LAST_BROADCAST_SYNC = "last_broadcast_sync_at"
        private const val BROADCAST_TTL_MS = 60 * 60 * 1000L // 1 hour
    }

    private val firestore = FirebaseFirestore.getInstance(FIRESTORE_DB_ID)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _adminTasks = MutableStateFlow<List<AdminTask>>(emptyList())
    val adminTasks: StateFlow<List<AdminTask>> = _adminTasks.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // ── Dismissed / interacted tracking ──

    private fun getDismissedIds(): Set<String> {
        return prefs.getStringSet(KEY_DISMISSED, emptySet()) ?: emptySet()
    }

    private fun getInteractedIds(): Set<String> {
        return prefs.getStringSet(KEY_INTERACTED, emptySet()) ?: emptySet()
    }

    fun dismissTask(taskId: String) {
        val current = getDismissedIds().toMutableSet()
        current.add(taskId)
        prefs.edit().putStringSet(KEY_DISMISSED, current).apply()

        // PostHog: Announcement dismiss track karo
        val task = _adminTasks.value.find { it.id == taskId }
        if (task != null) {
            AnalyticsManager.trackAnnouncementDismissed(taskId, task.type)
        }

        // Remove from live list
        _adminTasks.value = _adminTasks.value.filter { it.id != taskId }
    }

    fun markInteracted(taskId: String) {
        // PostHog: Announcement action click track karo
        val task = _adminTasks.value.find { it.id == taskId }
        if (task != null) {
            AnalyticsManager.trackAnnouncementClicked(taskId, task.type, task.actionLabel)
        }

        val current = getInteractedIds().toMutableSet()
        current.add(taskId)
        prefs.edit().putStringSet(KEY_INTERACTED, current).apply()
        // Also dismiss after interaction
        dismissTask(taskId)
    }

    // ── Fetch from Firestore ──

    suspend fun refresh() {
        if (_isLoading.value) return
        // TTL guard: skip Firestore fetch if broadcasts were refreshed recently
        val lastSync = prefs.getLong(KEY_LAST_BROADCAST_SYNC, 0L)
        val now = System.currentTimeMillis()
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val skipRemoteFetch = uid == null || (lastSync > 0L && (now - lastSync) < BROADCAST_TTL_MS)
        if (skipRemoteFetch) {
            Log.i("COST_OPT", "[CACHE_HIT] admin_broadcasts TTL: skipping Firestore read (${(now - lastSync) / 60_000}min old, TTL=${BROADCAST_TTL_MS / 60_000}min) — 0 docs read")
        } else if (lastSync == 0L) {
            Log.i("COST_OPT", "[FULL_QUERY] admin_broadcasts: first fetch (server-side active=true filter applied)")
        } else {
            Log.i("COST_OPT", "[CACHE_EXPIRED] admin_broadcasts: TTL expired, fetching from Firestore")
        }
        _isLoading.value = true
        try {
            val remoteTasks = if (skipRemoteFetch) emptyList() else fetchRemoteBroadcasts()
            val featureTasks = generateFeatureDiscoveryTasks()
            val dismissed = getDismissedIds()

            val combined = (remoteTasks + featureTasks)
                .filter { it.active }
                .filter { it.id !in dismissed }
                .filter { it.expiresAt == null || it.expiresAt > now }
                .filter { msg ->
                    // Client-side targeted broadcast filtering
                    msg.targetType == "all" ||
                    (msg.targetType == "single" && uid != null && msg.targetUids?.contains(uid) == true) ||
                    (msg.targetType == "group" && uid != null && msg.targetUids?.contains(uid) == true)
                }
                .filter { !shouldHideFeatureTask(it) }
                .sortedByDescending { it.priority }

            _adminTasks.value = combined
            if (!skipRemoteFetch) {
                prefs.edit().putLong(KEY_LAST_BROADCAST_SYNC, now).apply()
                Log.i("COST_OPT", "[FETCH_DONE] admin_broadcasts: fetched ${remoteTasks.size} remote docs (active=true filter saved reading inactive docs)")
            }
            Log.d(TAG, "Loaded ${combined.size} admin tasks (${remoteTasks.size} remote + ${featureTasks.size} feature)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to refresh admin tasks", e)
        } finally {
            _isLoading.value = false
        }
    }

    private suspend fun fetchRemoteBroadcasts(): List<AdminTask> = withContext(Dispatchers.IO) {
        try {
            val snapshot = firestore.collection(COLLECTION)
                .whereEqualTo("active", true)
                .get()
                .await()

            snapshot.documents.mapNotNull { doc ->
                try {
                    val data = doc.data ?: return@mapNotNull null
                    AdminTask.fromMap(doc.id, data)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to parse broadcast ${doc.id}", e)
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Firestore fetch failed", e)
            emptyList()
        }
    }

    // ── Feature Discovery Tasks ──

    private fun generateFeatureDiscoveryTasks(): List<AdminTask> {
        val tasks = mutableListOf<AdminTask>()
        // Generated on every fetch and never stored, so the text follows the app language.
        val res = appContext

        // 1. Custom theme
        if (!isThemeUnlocked()) {
            tasks.add(
                AdminTask(
                    id = "feature_${AdminTask.FEATURE_THEME_CUSTOM}",
                    title = res.getString(R.string.admin_theme_title),
                    description = res.getString(R.string.admin_theme_body),
                    type = "feature",
                    actionLabel = res.getString(R.string.admin_try_now),
                    deepLink = "preamble://settings/theme",
                    featureKey = AdminTask.FEATURE_THEME_CUSTOM,
                    priority = 50,
                    createdAt = System.currentTimeMillis(),
                    tags = listOf(
                        com.theblankstate.preamble.data.AdminTaskTag(res.getString(R.string.admin_tag_new_feature), "#6366F1")
                    )
                )
            )
        }

        // 2. Google Calendar link
        if (com.theblankstate.preamble.billing.PremiumGate.googleSyncAllowed && !isCalendarLinked()) {
            tasks.add(
                AdminTask(
                    id = "feature_${AdminTask.FEATURE_CALENDAR_LINK}",
                    title = res.getString(R.string.admin_calendar_title),
                    description = res.getString(R.string.admin_calendar_body),
                    type = "feature",
                    actionLabel = res.getString(R.string.admin_link_now),
                    deepLink = "preamble://settings/calendar",
                    featureKey = AdminTask.FEATURE_CALENDAR_LINK,
                    priority = 80,
                    createdAt = System.currentTimeMillis(),
                    tags = listOf(
                        com.theblankstate.preamble.data.AdminTaskTag(res.getString(R.string.admin_tag_integration), "#4285F4")
                    )
                )
            )
        }

        // 3. Voice task sync to Google Tasks
        if (com.theblankstate.preamble.billing.PremiumGate.googleSyncAllowed && isCalendarLinked() && !isVoiceSyncEnabled()) {
            tasks.add(
                AdminTask(
                    id = "feature_${AdminTask.FEATURE_VOICE_SYNC}",
                    title = res.getString(R.string.admin_voice_sync_title),
                    description = res.getString(R.string.admin_voice_sync_body),
                    type = "feature",
                    actionLabel = res.getString(R.string.admin_enable),
                    deepLink = "preamble://settings/calendar",
                    featureKey = AdminTask.FEATURE_VOICE_SYNC,
                    priority = 40,
                    createdAt = System.currentTimeMillis(),
                    tags = listOf(
                        com.theblankstate.preamble.data.AdminTaskTag(res.getString(R.string.admin_tag_productivity), "#34A853")
                    )
                )
            )
        }

        // 4. Smart task breakdown
        tasks.add(
            AdminTask(
                id = "feature_${AdminTask.FEATURE_SMART_BREAKDOWN}",
                title = res.getString(R.string.admin_breakdown_title),
                description = res.getString(R.string.admin_breakdown_body),
                type = "feature",
                actionLabel = res.getString(R.string.admin_try_it),
                deepLink = "preamble://home",
                featureKey = AdminTask.FEATURE_SMART_BREAKDOWN,
                priority = 60,
                createdAt = System.currentTimeMillis(),
                tags = listOf(
                    com.theblankstate.preamble.data.AdminTaskTag("AI", "#FF6F00")
                )
            )
        )

        // 5. Persistent notification
        if (!isPersistentNotificationEnabled()) {
            tasks.add(
                AdminTask(
                    id = "feature_${AdminTask.FEATURE_PERMANENT_NOTIFICATION}",
                    title = res.getString(R.string.admin_notification_title),
                    description = res.getString(R.string.admin_notification_body),
                    type = "feature",
                    actionLabel = res.getString(R.string.admin_enable),
                    deepLink = "preamble://settings/notifications",
                    featureKey = AdminTask.FEATURE_PERMANENT_NOTIFICATION,
                    priority = 30,
                    createdAt = System.currentTimeMillis(),
                    tags = listOf(
                        com.theblankstate.preamble.data.AdminTaskTag(res.getString(R.string.admin_tag_tip), "#00BCD4")
                    )
                )
            )
        }

        return tasks
    }

    /**
     * Check if a feature-discovery task should be hidden because
     * the user already has that feature enabled/used.
     */
    private fun shouldHideFeatureTask(task: AdminTask): Boolean {
        val key = task.featureKey ?: return false
        return when (key) {
            AdminTask.FEATURE_THEME_CUSTOM -> isThemeUnlocked()
            AdminTask.FEATURE_CALENDAR_LINK -> isCalendarLinked()
            AdminTask.FEATURE_VOICE_SYNC -> isVoiceSyncEnabled() || !isCalendarLinked()
            AdminTask.FEATURE_PERMANENT_NOTIFICATION -> isPersistentNotificationEnabled()
            // Smart breakdown is always shown (one-time discovery, dismissed on interaction)
            else -> false
        }
    }

    // ── Feature state checks ──

    private fun isThemeUnlocked(): Boolean {
        return true // Theme customisation is always unlocked — no ads/premium
    }

    private fun isCalendarLinked(): Boolean {
        return GoogleCalendarManager.isLinked.value
    }

    private fun isVoiceSyncEnabled(): Boolean {
        // Check if Google Tasks is linked (voice sync requires it)
        return com.theblankstate.preamble.sync.GoogleTasksManager.isLinked.value
    }

    private fun isPersistentNotificationEnabled(): Boolean {
        return TaskNotificationService.isEnabled(appContext)
    }
}

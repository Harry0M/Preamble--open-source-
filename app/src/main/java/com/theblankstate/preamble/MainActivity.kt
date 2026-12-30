package com.theblankstate.preamble

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.theblankstate.preamble.ai.AiChatViewModel
import com.theblankstate.preamble.notification.TaskNotificationService
import com.theblankstate.preamble.ui.screens.CalendarScreen
import com.theblankstate.preamble.ui.screens.FocusHistoryScreen
import com.theblankstate.preamble.ui.screens.HomeScreen
import com.theblankstate.preamble.ui.screens.OnboardingScreen
import com.theblankstate.preamble.ui.screens.SettingsScreen
import com.theblankstate.preamble.ui.screens.StudentOfferScreen
import com.theblankstate.preamble.billing.PremiumState
import com.theblankstate.preamble.ui.components.FocusTimerSheet
import com.theblankstate.preamble.sync.GoogleSyncCoordinator
import com.theblankstate.preamble.ui.theme.PreambleTheme
import com.theblankstate.preamble.ui.theme.ThemePreferences
import com.theblankstate.preamble.auth.AuthManager
import com.theblankstate.preamble.ui.components.ExpressiveNavItem
import com.theblankstate.preamble.ui.components.ExpressiveNavigationBar
import com.theblankstate.preamble.viewmodel.TaskViewModel
import com.theblankstate.preamble.analytics.AnalyticsManager
import com.theblankstate.preamble.ui.viewmodels.WorkspaceViewModel
import com.theblankstate.preamble.ui.screens.SocialHubScreen
import com.theblankstate.preamble.ui.screens.SocialHubRoute
import com.theblankstate.preamble.repository.Friend
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Deep link target parsed from the incoming intent (preamble://…). */
    private val _deepLinkTarget = mutableStateOf<String?>(null)

    /** Set true when VoiceEntryActivity redirects here to ask for mic permission */
    private val _requestMicPermission = mutableStateOf(false)

    private lateinit var inAppUpdateManager: com.theblankstate.preamble.util.InAppUpdateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePreferences.init(this)
        enableEdgeToEdge()

        inAppUpdateManager = com.theblankstate.preamble.util.InAppUpdateManager(this)
        inAppUpdateManager.checkForUpdate()

        // Parse deep link from launch intent, falling back to an invite captured
        // from the Play install referrer (the browser landing page's hand-off).
        _deepLinkTarget.value = parseDeepLink(intent) ?: pendingInstallReferrerTarget()
        captureReferrerIfPresent(_deepLinkTarget.value)

        if (intent.action == "REQUEST_MIC_PERMISSION") {
            _requestMicPermission.value = true
        }

        // PostHog: Agar FCM notification se app khula hai, click track karo
        trackCampaignClickIfPresent(intent)

        val prefs = getSharedPreferences("preamble_prefs", MODE_PRIVATE)
        val onboardingDone = prefs.getBoolean("onboarding_done", false)

        // Start persistent notification service only if user hasn't disabled it
        try {
            if (TaskNotificationService.isEnabled(this)) {
                TaskNotificationService.start(this)
            }
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Failed to start notification service", e)
        }

        // On aggressive-OEM devices (especially Vivo), battery optimization kills the
        // foreground service within 10–15 min. Request "Unrestricted" on first launch
        // so the OS never targets it. Show only once; user can revisit in Settings.
        if (com.theblankstate.preamble.util.OemHelper.isAggressiveKiller &&
            !com.theblankstate.preamble.util.OemHelper.isBatteryOptimizationIgnored(this) &&
            !prefs.getBoolean("battery_opt_asked", false)) {
            prefs.edit().putBoolean("battery_opt_asked", true).apply()
            try {
                com.theblankstate.preamble.util.OemHelper.requestIgnoreBatteryOptimizations(this)
            } catch (e: Exception) {
                android.util.Log.w("MainActivity", "Battery opt request failed", e)
            }
        }

        setContent {
            PreambleTheme {
                var showOnboarding by remember { mutableStateOf(!onboardingDone) }
                val deepLinkTarget by _deepLinkTarget

                var studentOfferProfile by remember {
                    mutableStateOf<com.theblankstate.preamble.data.UserProfile?>(null)
                }

                if (showOnboarding) {
                    OnboardingScreen(
                        onComplete = {
                            prefs.edit().putBoolean("onboarding_done", true).apply()
                            showOnboarding = false
                            requestExactAlarmPermission()
                            postNotification()

                            // PostHog: Onboarding complete event track karo
                            AnalyticsManager.trackOnboardingComplete(AuthManager.isSignedIn())

                            // The student offer, once, for a profile that
                            // qualifies and is not already paying. Shown here
                            // rather than inside onboarding so the user has
                            // finished setting up before being offered anything.
                            val profile = com.theblankstate.preamble.data.UserProfileStore.load(this@MainActivity)
                            val qualifies = com.theblankstate.preamble.billing.StudentEligibility.decide(
                                profile.role,
                                profile.age,
                            ) == com.theblankstate.preamble.billing.StudentEligibility.Eligibility.Eligible
                            if (qualifies &&
                                !PremiumState.snapshot.value.isPro &&
                                !prefs.getBoolean("student_offer_shown", false)
                            ) {
                                studentOfferProfile = profile
                            }
                        }
                    )
                } else if (studentOfferProfile != null) {
                    StudentOfferScreen(
                        profile = checkNotNull(studentOfferProfile),
                        onComplete = {
                            prefs.edit().putBoolean("student_offer_shown", true).apply()
                            studentOfferProfile = null
                        },
                    )
                } else {
                    val app = application as PreambleApplication
                    val viewModel: TaskViewModel = viewModel(
                        factory = TaskViewModel.Factory(app.repository, app)
                    )
                    val workspaceViewModel: WorkspaceViewModel = viewModel()

                    var showChangelog by remember {
                        mutableStateOf(prefs.getInt("last_changelog_version", 0) < BuildConfig.VERSION_CODE)
                    }

                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier.fillMaxSize()
                    ) {
                        PreambleApp(
                            viewModel = viewModel,
                            workspaceViewModel = workspaceViewModel,
                            deepLinkTarget = deepLinkTarget,
                            onDeepLinkConsumed = { _deepLinkTarget.value = null },
                        )
                        if (showChangelog) {
                            com.theblankstate.preamble.ui.components.ChangelogSheet(
                                onDismissRequest = {
                                    showChangelog = false
                                    prefs.edit().putInt("last_changelog_version", BuildConfig.VERSION_CODE).apply()
                                }
                            )
                        }

                        val requestMic by _requestMicPermission
                        if (requestMic) {
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { _requestMicPermission.value = false },
                                title = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.notif_mic_permission_title)) },
                                text = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.notif_mic_permission_body)) },
                                confirmButton = {
                                    androidx.compose.material3.TextButton(onClick = {
                                        _requestMicPermission.value = false
                                        val settingsIntent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = android.net.Uri.fromParts("package", packageName, null)
                                        }
                                        startActivity(settingsIntent)
                                    }) {
                                        androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.notif_go_to_settings))
                                    }
                                },
                                dismissButton = {
                                    androidx.compose.material3.TextButton(onClick = { _requestMicPermission.value = false }) {
                                        androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.common_cancel))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        parseDeepLink(intent)?.let { target ->
            _deepLinkTarget.value = target
            captureReferrerIfPresent(target)
        }
        if (intent.action == "REQUEST_MIC_PERMISSION") {
            _requestMicPermission.value = true
        }
        // PostHog: Agar FCM notification se naya intent aaya, click track karo
        trackCampaignClickIfPresent(intent)
    }

    /**
     * FCM notification click track karta hai PostHog mein.
     * Admin panel se campaign_id aur variant intent extras mein aate hain.
     */
    private fun trackCampaignClickIfPresent(intent: Intent?) {
        val campaignId = intent?.getStringExtra("campaign_id") ?: return
        if (campaignId == "unknown") return
        val variant = intent.getStringExtra("campaign_variant") ?: "default"
        AnalyticsManager.trackNotificationClicked(
            campaignId = campaignId,
            notificationType = variant
        )
    }

    /**
     * Parse deep link from intent.
     * Supported schemes:
     *   preamble://home
     *   preamble://settings
     *   preamble://settings/theme
     *   preamble://settings/calendar
     *   preamble://settings/notifications
     *   preamble://stats
     *   preamble://calendar
     */
    private fun parseDeepLink(intent: Intent?): String? {
        // Old shortcuts and already-delivered recap notifications open the new history.
        if (intent?.getBooleanExtra("open_recap", false) == true) return "stats"
        val data = intent?.data ?: return null
        if (data.scheme == "preamble" || data.scheme == "https") {
            // Handle https://preamble.theblankstate.com/invite/XXXXXX
            if (data.host == "preamble.theblankstate.com" && data.path?.startsWith("/invite/") == true) {
                return "invite/" + data.lastPathSegment
            }
            if (data.scheme == "preamble") {
                val host = data.host ?: return null
                val path = data.path?.trimStart('/') ?: ""
                return if (path.isNotEmpty()) "$host/$path" else host
            }
        }
        return null
    }

    /**
     * Captures the referring Preamble_ID from an `invite/{id}` deep link before an
     * account exists on this device (Requirement 2.1), and records the
     * `referral-invite-opened` funnel event (Requirement 6.2).
     *
     * The referrer id is persisted single-use via [com.theblankstate.preamble.referral.PendingReferrerStore]
     * so it survives until the first account creation, where the attribution is
     * written. When an account already exists there is no pre-signup attribution to
     * retain, so the capture is skipped.
     */
    private fun captureReferrerIfPresent(target: String?) {
        if (target == null || !target.startsWith("invite/")) return
        if (AuthManager.isSignedIn()) return

        val normalizedId = com.theblankstate.preamble.collab.PreambleId
            .normalize(target.removePrefix("invite/"))
        if (normalizedId.isBlank()) return

        com.theblankstate.preamble.referral.PendingReferrerStore.save(this, normalizedId)
        AnalyticsManager.trackReferralInviteOpened()
    }

    /**
     * Turns an invite captured from the Play install referrer into the same
     * `invite/{id}` target a deep link produces, so [PreambleApp] prefills it as
     * `initialInviteId`. Single-use: the stored value is cleared on read.
     */
    private fun pendingInstallReferrerTarget(): String? =
        com.theblankstate.preamble.collab.InstallReferrerInvite
            .consumePendingInvite(this)
            ?.let { "invite/$it" }

    override fun onResume() {
        super.onResume()
        if (::inAppUpdateManager.isInitialized) {
            inAppUpdateManager.onResume()
        }
        // The referrer is read asynchronously in PreambleApplication, so on a
        // fresh install it can land after onCreate has already looked.
        if (_deepLinkTarget.value == null) {
            pendingInstallReferrerTarget()?.let { target ->
                _deepLinkTarget.value = target
                captureReferrerIfPresent(target)
            }
        }
        val prefs = getSharedPreferences("preamble_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("onboarding_done", false)) {
            postNotification()
            autoSyncGoogleData()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::inAppUpdateManager.isInitialized) {
            inAppUpdateManager.onDestroy()
        }
    }

    /**
     * Efficient auto-sync on resume:
     * - Skips if last sync was within the 60-second cooldown.
     * - Skips incremental sync if no syncToken exists yet (background full sync is in progress
     *   after first link — no point doing an empty incremental call).
     * - Runs in background so UI is not blocked.
     */
    private fun autoSyncGoogleData() {
        val cooldownMs = 60 * 1000L

        lifecycleScope.launch {
            try {
                // If Calendar is linked but no syncToken exists yet, the background full sync
                // is still in progress. Skip the incremental call entirely.
                val calendarLinked = com.theblankstate.preamble.sync.GoogleCalendarManager.isLinked.value
                val hasToken = com.theblankstate.preamble.sync.GoogleCalendarManager
                    .hasAnySyncToken(this@MainActivity)
                if (calendarLinked && !hasToken) {
                    android.util.Log.d(
                        "MainActivity",
                        "onResume sync skipped — no syncToken yet, full sync in progress"
                    )
                    return@launch
                }

                val summary = GoogleSyncCoordinator.syncLinkedDataIfStale(
                    context = this@MainActivity,
                    staleAfterMs = cooldownMs,
                    reason = "activity_resume"
                )
                if (summary != null) {
                    android.util.Log.d(
                        "MainActivity",
                        "Auto-synced ${summary.calendarEvents} calendar events + ${summary.googleTasks} Google tasks"
                    )
                }
            } catch (e: Throwable) {
                android.util.Log.e("MainActivity", "Auto-sync failed", e)
            }
        }
    }

    private fun requestExactAlarmPermission() {
        // USE_EXACT_ALARM is auto-granted for alarm/calendar apps (cannot be revoked by user)
        // No runtime permission request needed
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(android.app.AlarmManager::class.java)
            if (!alarmManager.canScheduleExactAlarms()) {
                android.util.Log.w("MainActivity", "USE_EXACT_ALARM not granted — this shouldn't happen for alarm apps")
            }
        }
    }

    private fun postNotification() {
        // Called after onboarding completes and POST_NOTIFICATIONS has been granted.
        // Service may already be running but notification was blocked during startup
        // (Android 13+ requires permission before any notification shows).
        // Re-starting here forces a fresh startForeground() with permission now active.
        if (TaskNotificationService.isEnabled(this)) {
            TaskNotificationService.start(this)
        }
    }
}

private enum class MainTab(val screen: String) {
    TASKS("HomeScreen"),
    STATS("StatsScreen"),
    CALENDAR("CalendarScreen"),
    CIRCLES("WorkspaceScreen"),
    SETTINGS("SettingsScreen")
}

@Composable
fun PreambleApp(
    viewModel: TaskViewModel,
    workspaceViewModel: WorkspaceViewModel,
    deepLinkTarget: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
) {
    var selectedTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(MainTab.TASKS) }
    var quickAddTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(selectedTab) {
        AnalyticsManager.trackScreenView(selectedTab.screen)
    }
    if (selectedTab == MainTab.CIRCLES) {
        val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        androidx.compose.runtime.DisposableEffect(owner) {
            var openedAt: Long? = null
            fun close() {
                openedAt?.let { AnalyticsManager.trackScreenClosed("workspace_screen", (android.os.SystemClock.elapsedRealtime() - it) / 1000.0) }
                openedAt = null
            }
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                        openedAt = android.os.SystemClock.elapsedRealtime()
                        AnalyticsManager.trackScreenOpened("workspace_screen")
                    }
                    androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> close()
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer); close() }
        }
    }

    val tasks by viewModel.todayTasks.collectAsState()
    val pastTasks by viewModel.pastTasks.collectAsState()
    val habitStreaks by viewModel.habitStreaks.collectAsState()
    var isAiChatVisible by remember(selectedTab) { mutableStateOf(false) }

    val incomingAssignments by workspaceViewModel.incomingAssignments.collectAsState()
    val requestsSections by workspaceViewModel.requestsSections.collectAsState()
    val friends by workspaceViewModel.friends.collectAsState()
    val lastCheckedTimestamp = workspaceViewModel.lastCheckedNotificationsTimestamp

    val pendingRequestsCount = remember(requestsSections, friends, lastCheckedTimestamp) {
        requestsSections.incoming.count { it.timestamp > lastCheckedTimestamp } +
        friends.count { it.addedAt > lastCheckedTimestamp }
    }
    val pendingAssignmentsCount = remember(incomingAssignments, lastCheckedTimestamp) {
        incomingAssignments.count { it.assignmentStatus == "pending" && it.createdTimestamp > lastCheckedTimestamp }
    }
    val socialHubBadgeCount = pendingAssignmentsCount + pendingRequestsCount

    // Holds a one-shot requested landing destination for the Circles hub — set by the avatar
    // shortcut on Home and by deep links, consumed exactly once by SocialHubScreen.
    var socialHubInitialRoute by remember { mutableStateOf<SocialHubRoute?>(null) }

    val navLabels = listOf(
        androidx.compose.ui.res.stringResource(R.string.nav_tasks),
        androidx.compose.ui.res.stringResource(R.string.nav_stats),
        androidx.compose.ui.res.stringResource(R.string.nav_calendar),
        androidx.compose.ui.res.stringResource(R.string.nav_circles),
        androidx.compose.ui.res.stringResource(R.string.nav_settings),
    )
    val expressiveNavItems = remember(socialHubBadgeCount, navLabels) {
        listOf(
            ExpressiveNavItem(navLabels[0], Icons.Default.Home),
            ExpressiveNavItem(navLabels[1], Icons.Filled.Analytics),
            ExpressiveNavItem(navLabels[2], Icons.Default.DateRange),
            // "Circles" (formerly "Workspace"): the single merged entry point for Friends,
            // Leaderboard, Circles, and shared/assigned Tasks (SocialHubScreen).
            ExpressiveNavItem(navLabels[3], Icons.Default.Groups, badgeCount = socialHubBadgeCount),
            ExpressiveNavItem(navLabels[4], Icons.Default.Settings),
        )
    }

    var initialInviteId by remember { mutableStateOf<String?>(null) }
    var timerOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var openHistory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var timerTaskId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var timerTaskTitle by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    // Handle deep link navigation
    androidx.compose.runtime.LaunchedEffect(deepLinkTarget) {
        if (deepLinkTarget != null) {
            // Refresh admin tasks whenever a deep link brings us back
            viewModel.refreshAdminTasks()
            when {
                deepLinkTarget == "home/add" -> {
                    selectedTab = MainTab.TASKS
                    quickAddTrigger += 1
                }
                deepLinkTarget.startsWith("home") -> selectedTab = MainTab.TASKS
                deepLinkTarget == "recap" || deepLinkTarget.startsWith("stats") ||
                    deepLinkTarget == "timer/history" -> {
                    timerOpen = false
                    selectedTab = MainTab.STATS
                }
                deepLinkTarget.startsWith("calendar") -> selectedTab = MainTab.CALENDAR
                deepLinkTarget.startsWith("invite/") -> {
                    initialInviteId = deepLinkTarget.removePrefix("invite/")
                    socialHubInitialRoute = SocialHubRoute.Friends
                    selectedTab = MainTab.CIRCLES
                }
                deepLinkTarget == "social" -> {
                    socialHubInitialRoute = SocialHubRoute.Friends
                    selectedTab = MainTab.CIRCLES
                }
                deepLinkTarget.startsWith("task/") -> {
                    socialHubInitialRoute = SocialHubRoute.Tasks
                    selectedTab = MainTab.CIRCLES
                }
                deepLinkTarget.startsWith("timer") -> {
                    timerTaskId = null
                    timerTaskTitle = null
                    openHistory = false
                    timerOpen = true
                }
                deepLinkTarget.startsWith("settings") -> selectedTab = MainTab.SETTINGS
            }
            onDeepLinkConsumed()
        }
    }

    // Refresh admin tasks when app resumes (e.g. after tapping a notification)
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAdminTasks()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val aiChatViewModel: AiChatViewModel = viewModel(
        factory = AiChatViewModel.Factory(
            androidx.compose.ui.platform.LocalContext.current.applicationContext as android.app.Application,
            viewModel
        )
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (!isAiChatVisible) {
                ExpressiveNavigationBar(
                    items = expressiveNavItems,
                    selectedIndex = selectedTab.ordinal,
                    onItemSelected = { selectedTab = MainTab.entries[it] },
                )
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            MainTab.TASKS -> HomeScreen(
                onOpenFriends = {
                    socialHubInitialRoute = if (socialHubBadgeCount > 0) SocialHubRoute.Tasks else SocialHubRoute.Friends
                    selectedTab = MainTab.CIRCLES
                },
                pendingRequestsCount = pendingRequestsCount,
                pendingAssignmentsCount = pendingAssignmentsCount,
                tasks = tasks,
                pastTasks = pastTasks,
                onAddTask = { title, date, deadlineTime, syncToGoogle, syncToCalendar, priority, description, tags, subtasks, isHabit, isEvent, eventIcon, eventColor, assignedToFriends ->
                    viewModel.addTask(title, date, deadlineTime, syncToGoogle, syncToCalendar, priority, description, tags, subtasks, isHabit, isEvent, eventIcon, eventColor, assignedToFriends)
                },
                onToggleTask = { viewModel.toggleTask(it) },
                onDeleteTask = { viewModel.deleteTask(it) },
                onToggleHabit = { viewModel.toggleHabit(it) },
                onEditTask = { task, title, date, time, priority, description, tags, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate, isEvent, eventIcon, eventColor ->
                    viewModel.updateTask(task, title, date, time, priority, description, tags, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate, isEvent, eventIcon, eventColor)
                },
                onAddRecurringTask = { title, date, deadlineTime, priority, description, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate, syncToCalendar, tags, subtasks, isHabit, isEvent, eventIcon, eventColor ->
                    viewModel.addRecurringTask(title, date, deadlineTime, priority, description, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate, syncToCalendar, tags, subtasks, isHabit, isEvent, eventIcon, eventColor)
                },
                onAddTaskPendingParse = { rawText, date, deadlineTime, syncToGoogle, syncToCalendar, priority, description, tags, subtasks, isHabit, isEvent, eventIcon, eventColor, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate, userOverrides, assignedToFriends ->
                    viewModel.addTaskWithPendingAiParse(rawText, date, deadlineTime, syncToGoogle, syncToCalendar, priority, description, tags, subtasks, isHabit, isEvent, eventIcon, eventColor, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate, userOverrides, assignedToFriends)
                },
                onSyncGoogle = { viewModel.syncGoogleData() },
                isRefreshing = viewModel.isRefreshing.collectAsState().value,
                isBackgroundDeleting = viewModel.isBackgroundDeleting.collectAsState().value,
                aiChatViewModel = aiChatViewModel,
                searchQuery = viewModel.searchQuery.collectAsState().value,
                searchResults = viewModel.searchResults.collectAsState().value,
                onSearchQueryChanged = { viewModel.setSearchQuery(it) },
                onUpdateTaskPriority = { task, priority -> viewModel.updateTaskPriority(task, priority) },
                subtaskCounts = viewModel.subtaskCounts.collectAsState().value,
                expandedTasks = viewModel.expandedTasks.collectAsState().value,
                onToggleTaskExpanded = { viewModel.toggleTaskExpanded(it) },
                onAddSubtask = { parentId, title -> viewModel.addSubtask(parentId, title) },
                onToggleSubtask = { subtaskId, isCompleted -> viewModel.toggleSubtaskCompletion(subtaskId, isCompleted) },
                onDeleteSubtask = { subtaskId -> viewModel.deleteSubtask(subtaskId) },
                onCompleteAllSubtasks = { parentId -> viewModel.completeAllSubtasks(parentId) },
                subtasksProvider = { taskId -> viewModel.getSubtasksForTask(taskId) },
                selectedTagFilter = viewModel.selectedTagFilter.collectAsState().value,
                onTagFilterChanged = { viewModel.setTagFilter(it) },
                isInitialLoad = viewModel.isInitialLoad.collectAsState().value,
                onUpdateAlarmStatus = { task, newTime, paused -> viewModel.updateAlarmStatus(task, newTime, paused) },
                onRetrySync = { task -> viewModel.retrySync(task) },
                onSnoozeTask = { taskId, duration -> viewModel.snoozeTask(taskId, duration) },
                onUnsnoozeTask = { taskId -> viewModel.unsnoozeTask(taskId) },
                onCopyTaskToToday = { task -> viewModel.copyTaskToToday(task) },
                onDeleteAllRecurrences = { task -> viewModel.deleteAllRecurrences(task) },
                onAddReminder = { task, reminder -> viewModel.addReminder(task, reminder) },
                onRemoveReminder = { task, index -> viewModel.removeReminder(task, index) },
                snackbarEvent = viewModel.snackbarEvent,
                celebrationEvent = viewModel.celebrationEvent,
                openAddTrigger = quickAddTrigger,
                adminTasks = viewModel.adminTasks.collectAsState().value,
                onDismissAdminTask = { viewModel.dismissAdminTask(it) },
                onAdminTaskAction = { viewModel.adminTaskActioned(it) },
                isSignedIn = AuthManager.isSignedIn(),
                habitStreaks = habitStreaks,
                onAiChatVisibilityChanged = { isAiChatVisible = it },
                modifier = Modifier.padding(innerPadding)
            )
            MainTab.STATS -> FocusHistoryScreen(
                modifier = Modifier.padding(innerPadding),
                onStartFocusTask = { id, title ->
                    timerTaskId = id
                    timerTaskTitle = title
                    openHistory = false
                    timerOpen = true
                },
            )
            MainTab.CALENDAR -> {
                var calendarDetailTask by remember { mutableStateOf<com.theblankstate.preamble.data.Task?>(null) }
                var showCalendarAddSheet by remember { mutableStateOf(false) }
                var calendarEditTask by remember { mutableStateOf<com.theblankstate.preamble.data.Task?>(null) }

                CalendarScreen(
                    selectedDateTasks = viewModel.selectedDateTasks.collectAsState().value,
                    getCachedMonthData = { key -> viewModel.getCachedMonthData(key) },
                    loadMonthData = { y, m -> viewModel.loadMonthDataSuspend(y, m) },
                    refreshTick = viewModel.calendarRefreshTick.collectAsState().value,
                    onDateSelected = { viewModel.selectDate(it) },
                    onToggleTask = { viewModel.toggleTask(it) },
                    onDeleteTask = { viewModel.deleteTask(it) },
                    onTaskDetail = { calendarDetailTask = it },
                    onAddTask = { showCalendarAddSheet = true },
                    modifier = Modifier.padding(innerPadding)
                )

                // TaskDetailBottomSheet — full detail like HomeScreen; past tasks are view-only
                calendarDetailTask?.let { task ->
                    val todayDate = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date()) }
                    val isPast = task.createdDate < todayDate
                    val calSubtasks by viewModel.getSubtasksForTask(task.id)
                        .collectAsState(initial = emptyList())
                    com.theblankstate.preamble.ui.components.TaskDetailBottomSheet(
                        task = task,
                        onDismiss = { calendarDetailTask = null },
                        onStartFocus = if (task.isInfoOnly) null else {{
                            calendarDetailTask = null
                            timerTaskId = task.id
                            timerTaskTitle = task.title
                            openHistory = false
                            timerOpen = true
                        }},
                        onViewFocusHistory = {
                            calendarDetailTask = null
                            timerTaskId = task.id
                            timerTaskTitle = task.title
                            openHistory = true
                            timerOpen = true
                        },
                        onEdit = if (!isPast && !task.isInfoOnly) {{ calendarEditTask = task; calendarDetailTask = null }} else null,
                        onDelete = {
                            if (!isPast) viewModel.deleteTask(task)
                            calendarDetailTask = null
                        },
                        subtasks = calSubtasks,
                        onAddSubtask = if (!isPast) { { title -> viewModel.addSubtask(task.id, title) } } else null,
                        onToggleSubtask = if (!isPast) { { subtaskId, isCompleted -> viewModel.toggleSubtaskCompletion(subtaskId, isCompleted) } } else null,
                        onDeleteSubtask = if (!isPast) { { subtaskId -> viewModel.deleteSubtask(subtaskId) } } else null,
                        onCompleteAllSubtasks = if (!isPast) { { viewModel.completeAllSubtasks(task.id) } } else null,
                        onAddReminder = if (!isPast) { { reminder -> viewModel.addReminder(task, reminder) } } else null,
                        onRemoveReminder = if (!isPast) { { idx -> viewModel.removeReminder(task, idx) } } else null,
                        onToggleRollover = if (!isPast && !task.isCompleted && task.source == "local" && !task.isRecurrenceTemplate && task.recurrenceParentId == null) {
                            {
                                val newType = if (task.recurrenceType == "rollover") null else "rollover"
                                viewModel.updateTask(task, task.title, task.createdDate, task.deadlineTime, task.priority, task.description, task.tags, newType, task.recurrenceInterval ?: 1, task.recurrenceDays, task.recurrenceEndDate)
                            }
                        } else null,
                        isPastTask = isPast,
                        habitStreakData = habitStreaks[task.recurrenceParentId ?: task.id]
                    )
                }

                // Edit task sheet
                if (calendarEditTask != null) {
                    com.theblankstate.preamble.ui.components.EditTaskSheet(
                        task = calendarEditTask!!,
                        onDismiss = { calendarEditTask = null },
                        onUpdateTask = { title, date, time, priority, description, tags, isEvent, eventIcon, eventColor ->
                            viewModel.updateTask(calendarEditTask!!, title, date, time, priority, description, tags, null, 0, null, null, isEvent, eventIcon, eventColor)
                            calendarEditTask = null
                        },
                        onToggleHabit = { viewModel.toggleHabit(it) }
                    )
                }

                // Add task sheet
                if (showCalendarAddSheet) {
                    com.theblankstate.preamble.ui.components.AddTaskSheet(
                        onDismiss = { showCalendarAddSheet = false },
                        onAddTask = { title, date, deadlineTime, syncToGoogle, syncToCalendar, priority, description, tags, subtasks, isHabit, isEvent, eventIcon, eventColor, _ ->
                            viewModel.addTask(title, date, deadlineTime, syncToGoogle, syncToCalendar, priority, description, tags, subtasks, isHabit, isEvent, eventIcon, eventColor)
                            showCalendarAddSheet = false
                        },
                        onAddRecurringTask = { title, date, deadlineTime, priority, description, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate, syncToCalendar, tags, subtasks, isHabit, isEvent, eventIcon, eventColor ->
                            viewModel.addRecurringTask(title, date, deadlineTime, priority, description, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate, syncToCalendar, tags, subtasks, isHabit, isEvent, eventIcon, eventColor)
                            showCalendarAddSheet = false
                        },
                        aiChatViewModel = aiChatViewModel
                    )
                }
            }
            MainTab.CIRCLES -> {
                // Circles hub: merges Friends, Leaderboard, Circles, and shared/assigned Tasks
                SocialHubScreen(
                    workspaceViewModel = workspaceViewModel,
                    initialInviteId = initialInviteId,
                    onInviteConsumed = { initialInviteId = null },
                    initialRoute = socialHubInitialRoute,
                    onInitialRouteConsumed = { socialHubInitialRoute = null },
                    modifier = Modifier.padding(innerPadding)
                )
            }
            MainTab.SETTINGS -> SettingsScreen(
                modifier = Modifier.padding(innerPadding)
            )
        }
    }

    if (timerOpen) {
        FocusTimerSheet(
            onDismiss = { timerOpen = false },
            taskId = timerTaskId,
            taskTitle = timerTaskTitle,
            initialHistory = openHistory,
        )
    }
}

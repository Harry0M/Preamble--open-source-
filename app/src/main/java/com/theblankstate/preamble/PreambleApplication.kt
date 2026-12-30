package com.theblankstate.preamble

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.theblankstate.preamble.data.PreambleDatabase
import com.theblankstate.preamble.notification.NotificationKeepAliveJobService
import com.theblankstate.preamble.notification.NotificationKeepAliveScheduler
import com.theblankstate.preamble.notification.NotificationKeepAliveWorker
import com.theblankstate.preamble.notification.TaskNotificationService
import com.theblankstate.preamble.repository.TaskRepository
import com.theblankstate.preamble.sync.FirebaseTaskSyncManager
import com.theblankstate.preamble.sync.GoogleCalendarManager
import com.theblankstate.preamble.sync.GoogleTasksManager
import com.theblankstate.preamble.ads.FeatureGateManager
import com.theblankstate.preamble.analytics.AnalyticsConsent
import com.theblankstate.preamble.analytics.AnalyticsManager
import com.theblankstate.preamble.recurrence.RecurrenceWorker
import com.theblankstate.preamble.sync.GoogleSyncWorker
import com.theblankstate.preamble.widget.WidgetUpdater
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class PreambleApplication : Application() {

    /** Application-scoped coroutine scope — survives configuration changes and screen navigations. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val database by lazy { PreambleDatabase.getInstance(this) }
    val syncManager: FirebaseTaskSyncManager? by lazy {
        if (isMainProcess(this)) FirebaseTaskSyncManager(this, database.taskDao()) else null
    }
    val repository by lazy { TaskRepository(database.taskDao(), syncManager) }
    val timerSessionRepository by lazy { com.theblankstate.preamble.repository.TimerSessionRepository(this, database.focusSessionDao()) }

    override fun onCreate() {
        super.onCreate()
        com.theblankstate.preamble.debug.EmulatorBridge.connect()

        // Initialize Google Analytics (Firebase Analytics)
        AnalyticsManager.initialize(this)

        // --- WORKAROUND FOR CURSOR WINDOW SIZE LIMIT ---
        // Prevents "java.lang.IllegalStateException: Couldn't read row X, col Y from CursorWindow"
        // when reading large JSON blobs (e.g., syncMetadataJson, large descriptions) by increasing the window size to 10MB.
        try {
            val field = android.database.CursorWindow::class.java.getDeclaredField("sCursorWindowSize")
            field.isAccessible = true
            field.set(null, 10 * 1024 * 1024) // 10MB
        } catch (e: Exception) {
            android.util.Log.w("PreambleApp", "Could not increase CursorWindow size", e)
        }

        // --- WORKAROUND FOR FIREBASE AUTH BACKGROUND CRASH ---
        // Firebase Auth @@24.0.1 has a bug where an internal token refresh fails on a background thread
        // with a FirebaseNetworkException, and it bubbles up and crashes the app.
        // We catch it globally and ignore it if it's purely a network error from Firebase on a background thread.
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, exception ->
            val isFirebaseNetworkError = exception.javaClass.name.contains("FirebaseNetworkException") ||
                    exception.cause?.javaClass?.name?.contains("FirebaseNetworkException") == true ||
                    (exception.message?.contains("A network error") == true && thread.name.contains("ThreadPool"))
            
            if (isFirebaseNetworkError) {
                android.util.Log.e("PreambleApp", "Caught internal FirebaseNetworkException on thread ${thread.name}, preventing fatal crash.", exception)
                return@setDefaultUncaughtExceptionHandler
            }
            // Otherwise, pass to default handler (Crashlytics, etc.)
            defaultHandler?.uncaughtException(thread, exception)
        }

        // 1. Process Verification: Only initialize heavy SDKs and Firestore in the Main process.
        // This prevents SQLiteDatabaseLockedException when OEM battery savers start background processes.
        if (!isMainProcess(this)) {
            android.util.Log.i("PreambleApp", "Secondary process started, skipping heavy initialization.")
            // Do the bare minimum for notifications
            com.theblankstate.preamble.notification.PreambleFcmService.createChannels(this)
            return
        }

        // 2. Thread-Race Prevention: Enable offline persistence synchronously on the Main Thread FIRST
        // before any Dispatchers.IO coroutines can attempt to initialize Firestore concurrently.
        FirebaseTaskSyncManager.enableOfflinePersistence()

        // 3. Read the Play install referrer once per install, so an invite that
        // arrived through the browser landing page (referrer=invite%3D{ID})
        // still reaches Friends. The referrer client is absent on non-Play
        // installs, hence runCatching.
        runCatching {
            com.theblankstate.preamble.collab.InstallReferrerInvite.captureOnce(this)
        }.onFailure {
            android.util.Log.w("PreambleApp", "Install referrer read failed", it)
        }

        // 4. Consent before collection. The manifest defaults Firebase Analytics
        // and Crashlytics collection to false, so nothing is collected before this
        // point; here the stored choice (or, with no choice yet, the user's
        // country) decides. Outside the opt-in countries this switches collection
        // on immediately, which is exactly today's behaviour.
        val analyticsCountry = runCatching {
            com.theblankstate.preamble.locale.LanguageCatalog.detectSuggestion(this).countryCode
        }.getOrDefault("")
        val analyticsGranted = AnalyticsConsent.isCollectionAllowed(this, analyticsCountry)
        AnalyticsManager.applyConsent(this, analyticsGranted)

        // Keep events and feature flags without recording screen sessions.
        val posthogConfig = PostHogAndroidConfig(
            apiKey = BuildConfig.POSTHOG_API_KEY,
            host = BuildConfig.POSTHOG_HOST
        ).apply {
            // Opted out until consent is in hand: PostHog then queues nothing.
            optOut = !analyticsGranted
            // App lifecycle events automatically capture karo (app_opened, app_backgrounded etc.)
            captureApplicationLifecycleEvents = true
            // Screen views auto-capture (Activity-based; Compose screens manually track hoti hain)
            captureScreenViews = true
            sessionReplay = false
            // Feature flags preload karo app start pe — A/B test flags turant available honge
            preloadFeatureFlags = true
            // Debug mode sirf debug builds mein (verbose logging)
            debug = BuildConfig.DEBUG
        }
        PostHogAndroid.setup(this, posthogConfig)

        // Super properties register karo — har event ke saath attach hongi
        AnalyticsManager.registerSuperProperties(
            appVersion = BuildConfig.VERSION_NAME,
            buildType = if (BuildConfig.DEBUG) "debug" else "release"
        )

        // Crash tracking setup — app crash hone pe PostHog ko report hoga
        AnalyticsManager.setupCrashTracking()

        // Agar user already signed in hai, toh identify karo PostHog mein
        identifyCurrentUser()

        // Register foreground observer: trigger a delta sync each time the app returns to
        // foreground (replaces the always-on Firestore snapshot listener for task sync).
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // App came to foreground (from background or fresh launch)
                android.util.Log.i("COST_OPT", "[FOREGROUND_TRIGGER] app moved to foreground — calling triggerSyncIfNeeded() (replaces always-on listener)")
                syncManager?.triggerSyncIfNeeded()
                timerSessionRepository.requestSync()
            }
        })
        com.theblankstate.preamble.notification.PreambleFcmService.createChannels(this)
        persistFcmToken()
        com.theblankstate.preamble.telemetry.AppVersionStamp.stamp()
        GoogleCalendarManager.init(this)
        GoogleTasksManager.init(this)
        FeatureGateManager.init(this)
        com.theblankstate.preamble.billing.RevenueCatManager.initialize(this)
        // Must start after RevenueCat: PremiumState combines the SDK's pro flow
        // with the server quota, and every paywall entry point reads it.
        com.theblankstate.preamble.billing.PremiumState.start(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
        )
        syncManager?.start()
        timerSessionRepository.startSync()

        // Start the persistent notification service only if user hasn't disabled it
        if (TaskNotificationService.isEnabled(this)) {
            TaskNotificationService.start(this)
        }
        // Schedule a periodic keep-alive worker so the OS can't permanently
        // kill the notification service in background
        scheduleNotificationKeepAlive()
        NotificationKeepAliveScheduler.schedule(this)
        // Independent recovery path on platform JobScheduler. Several OEMs freeze
        // WorkManager-managed jobs while leaving raw JobScheduler alone, so we run both.
        NotificationKeepAliveJobService.schedule(this)
        // Schedule recurring task instance generation
        scheduleRecurrenceWorker()
        generateRecurrenceInstancesNow()
        // Schedule daily 6 PM evening task summary reminder
        com.theblankstate.preamble.notification.EveningReminderScheduler.schedule(this)
        // Schedule daily AI-generated personalized reminder
        com.theblankstate.preamble.ai.AiReminderEngine.ensureChannel(this)
        com.theblankstate.preamble.notification.AiReminderScheduler.schedule(this)
        // Remote Config also controls non-chat features. Chat history and memory
        // are refreshed from the AI UI, never by a background process start.
        appScope.launch(Dispatchers.IO) {
            try {
                com.theblankstate.preamble.ai.AiConfigService.initialize()
            } catch (e: Exception) {
                android.util.Log.w("PreambleApp", "AiConfigService init failed", e)
            }
        }
        // Keep periodic Google sync dormant unless an account is linked and signed in
        scheduleGoogleSyncWorker()
        // Observe task changes to refresh home screen widget
        observeTaskChangesForWidget()
    }

    /**
     * Firebase se currently signed-in user ko PostHog mein identify karta hai.
     * Isse PostHog events Firebase UID se link ho jaate hain — cross-referencing possible hoti hai.
     * Only the UID is sent: no email or display name.
     */
    private fun identifyCurrentUser() {
        try {
            val firebaseUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            if (firebaseUser != null) {
                AnalyticsManager.identifyUser(firebaseUid = firebaseUser.uid)
            }
        } catch (e: Exception) {
            android.util.Log.w("PreambleApp", "PostHog identify failed", e)
        }
    }

    private fun scheduleNotificationKeepAlive() {
        // The first run waits one interval. A periodic request with no delay is
        // handed to JobScheduler as due now, so on a fresh install it was
        // dispatched during the first cold start, the slowest one, and its
        // main-thread onStartJob timed out. onCreate starts the service itself
        // just above, so a check at install time had nothing to recover.
        val request = PeriodicWorkRequestBuilder<NotificationKeepAliveWorker>(
            15, TimeUnit.MINUTES  // minimum WorkManager interval
        ).setInitialDelay(15, TimeUnit.MINUTES).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            NotificationKeepAliveWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun scheduleRecurrenceWorker() {
        // Delayed one interval for the same reason as the keep-alive: the start-up
        // pass in generateRecurrenceInstancesNow() already covers today.
        val request = PeriodicWorkRequestBuilder<RecurrenceWorker>(
            24, TimeUnit.HOURS
        ).setInitialDelay(24, TimeUnit.HOURS).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            RecurrenceWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun scheduleGoogleSyncWorker() {
        val isSignedIn = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null
        val hasGoogleLink = GoogleCalendarManager.isLinked.value || GoogleTasksManager.isLinked.value
        if (!isSignedIn || !hasGoogleLink) {
            GoogleSyncWorker.cancelPeriodic(this)
        }
        // Pro entitlement is confirmed asynchronously by PremiumState; FirebaseTaskSyncManager
        // schedules or cancels the periodic worker once PremiumState settles.
    }

    /**
     * Materializes today's and tomorrow's recurring instances on every process start.
     *
     * Runs in-process, not as a one-time WorkManager request. WorkManager hands
     * every request to JobScheduler, which bound SystemJobService and called
     * onStartJob within milliseconds of each launch, just as the main thread began
     * the activity's first frame. onStartJob runs on the main thread and must
     * answer within 8 s; on a slow cold start it could not, and Android raised
     * "No response to onStartJob". The daily RecurrenceWorker still covers the
     * days the app is not opened.
     */
    private fun generateRecurrenceInstancesNow() {
        appScope.launch(Dispatchers.IO) {
            runCatching { RecurrenceWorker.materializeUpcoming(this@PreambleApplication) }
                .onFailure { android.util.Log.w("PreambleApp", "Start-up recurrence pass failed", it) }
        }
    }

    private fun persistFcmToken() {
        appScope.launch(Dispatchers.IO) {
            try {
                com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: return@addOnSuccessListener
                        com.google.firebase.firestore.FirebaseFirestore.getInstance("preamble")
                            .collection("users").document(uid)
                            .update(mapOf("fcmToken" to token, "fcmTokenUpdatedAt" to System.currentTimeMillis()))
                    }
            } catch (e: Exception) {
                android.util.Log.w("PreambleApp", "FCM token persist failed", e)
            }
        }
    }

    private fun observeTaskChangesForWidget() {
        appScope.launch(Dispatchers.IO) {
            val today = com.theblankstate.preamble.repository.TaskRepository.todayString()
            repository.getTasksForDate(today).collect {
                WidgetUpdater.refresh(this@PreambleApplication)
            }
        }
    }

    private fun isMainProcess(context: Context): Boolean {
        try {
            val pid = android.os.Process.myPid()
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            for (processInfo in manager.runningAppProcesses ?: emptyList()) {
                if (processInfo.pid == pid) {
                    return processInfo.processName == context.packageName
                }
            }
        } catch (e: Exception) {
            // Ignore
        }
        return false
    }
}

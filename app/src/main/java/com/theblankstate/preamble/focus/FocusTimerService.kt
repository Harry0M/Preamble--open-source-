package com.theblankstate.preamble.focus

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.theblankstate.preamble.MainActivity
import com.theblankstate.preamble.PreambleApplication
import com.theblankstate.preamble.R
import com.theblankstate.preamble.analytics.AnalyticsManager
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class FocusTimerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timerJob: Job? = null
    private var clock: FocusClock? = null
    private var saving = false
    private val snapshot by lazy { getSharedPreferences("active_focus_timer", MODE_PRIVATE) }
    private val bootCount by lazy { Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (saving) return START_STICKY
        val now = SystemClock.elapsedRealtime()
        val action = intent?.action
        if (clock == null) {
            if (intent != null && action == ACTION_START) {
                val duration = intent.getIntExtra(EXTRA_DURATION_SECONDS, FocusTimerDefaults.WORK_MINUTES * 60)
                val newClock = FocusClock(
                    selectedSeconds = duration.coerceAtLeast(1),
                    startedAt = System.currentTimeMillis(),
                    anchorMs = now,
                    taskId = intent.getStringExtra(EXTRA_TASK_ID),
                    taskTitle = intent.getStringExtra(EXTRA_TASK_TITLE),
                    ownerUid = FirebaseAuth.getInstance().currentUser?.takeUnless { it.isAnonymous }?.uid
                )
                activate(newClock)
                AnalyticsManager.trackFocusMode(action = "started", taskId = newClock.taskId)
                return START_STICKY
            }
            // Android can restart a sticky service with a null intent, including while paused.
            val restored = restoreClock(now)
            if (restored == null) {
                snapshot.edit().clear().apply()
                stopSelf(startId)
                return START_NOT_STICKY
            }
            val pendingStatus = snapshot.getString("result", null)
            val pendingEnd = snapshot.getLong("endedAt", 0L)
            if (pendingStatus != null) {
                clock = restored
                publish(restored, now)
                promoteToForeground()
                finish(restored, now, pendingStatus == "COMPLETED", pendingEnd)
                return START_STICKY
            }
            activate(restored)
        }
        val current = clock ?: return START_NOT_STICKY
        when {
            current.remainingMs(now) == 0L -> finish(current, now, completed = true)
            action == ACTION_PAUSE && !current.paused -> {
                activate(current.pause(now))
                AnalyticsManager.trackFocusMode(action = "paused", taskId = current.taskId)
            }
            action == ACTION_RESUME && current.paused -> {
                activate(current.resume(now))
                AnalyticsManager.trackFocusMode(action = "resumed", taskId = current.taskId)
            }
            action == ACTION_STOP || action == ACTION_SKIP -> finish(current, now, completed = false)
            action == ACTION_FINISH -> finish(current, now, completed = true)
            intent != null && action == ACTION_ADD_TIME -> activate(current.extend(intent.getIntExtra(EXTRA_ADD_SECONDS, 300)))
        }
        return START_STICKY
    }

    private fun activate(current: FocusClock) {
        clock = current
        saveClock(current)
        publish(current, SystemClock.elapsedRealtime())
        // The system renders the countdown. No notification rebuild or binder call per second.
        promoteToForeground()
        timerJob?.cancel()
        if (current.paused) return
        timerJob = serviceScope.launch {
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val left = current.remainingMs(now)
                if (left == 0L) {
                    finish(current, now, completed = true)
                    break
                }
                publish(current, now)
                delay((left - 1L) % 1000L + 1L)
            }
        }
    }

    private fun publish(current: FocusClock, nowMs: Long) {
        _state.value = FocusTimerState(
            isRunning = true,
            isPaused = current.paused,
            remainingSeconds = ((current.remainingMs(nowMs) + 999L) / 1000L).toInt(),
            totalSeconds = current.selectedSeconds,
            durationSelectedSeconds = current.selectedSeconds,
            taskId = current.taskId,
            taskTitle = current.taskTitle
        )
    }

    private fun finish(current: FocusClock, now: Long, completed: Boolean, wallTime: Long = System.currentTimeMillis()) {
        if (saving || clock != current) return
        saving = true
        timerJob?.cancel()
        val session = current.session(now, wallTime, completed)
        if (session == null) {
            clearTimer()
            return
        }
        // Freeze the result before writing. A sticky restart retries with the same primary key.
        saveClock(current.pause(now), session.completionStatus, wallTime)
        serviceScope.launch {
            try {
                val app = applicationContext as PreambleApplication
                app.timerSessionRepository.saveSession(session)
                val action = when {
                    session.completionStatus == "STOPPED" -> "cancelled"
                    session.actualDurationCompletedSeconds < session.durationSelectedSeconds -> "finished_early"
                    else -> "finished"
                }
                AnalyticsManager.trackFocusMode(
                    action = action,
                    durationSeconds = session.actualDurationCompletedSeconds,
                    taskId = session.taskId
                )
                clearTimer(session.completionStatus)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("FocusTimer", "Unable to save focus session", error)
                // Keep the frozen result for a service restart. Never report a failed write as completed.
                _state.value = FocusTimerState(completionStatus = "STOPPED")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun clearTimer(status: String = "STOPPED") {
        snapshot.edit().clear().apply()
        clock = null
        saving = false
        _state.value = FocusTimerState(completionStatus = status, sessionsCompleted = if (status == "COMPLETED") 1 else 0)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // Checkpoints are written only on user actions, never on countdown ticks.
    private fun saveClock(value: FocusClock, result: String? = null, endedAt: Long = 0L) {
        snapshot.edit()
            .putString("id", value.id)
            .putString("task", value.taskId)
            .putString("title", value.taskTitle)
            .putString("owner", value.ownerUid)
            .putInt("duration", value.selectedSeconds)
            .putLong("start", value.startedAt)
            .putLong("anchor", value.anchorMs)
            .putLong("elapsed", value.accumulatedMs)
            .putBoolean("paused", value.paused)
            .putInt("boot", bootCount)
            .putString("result", result)
            .putLong("endedAt", endedAt)
            .apply()
    }

    private fun restoreClock(now: Long): FocusClock? {
        val id = snapshot.getString("id", null) ?: return null
        val anchor = snapshot.getLong("anchor", -1L)
        val duration = snapshot.getInt("duration", 0)
        if (anchor !in 0L..now || duration <= 0 || snapshot.getInt("boot", -1) != bootCount) return null
        return FocusClock(
            selectedSeconds = duration,
            startedAt = snapshot.getLong("start", System.currentTimeMillis()),
            anchorMs = anchor,
            taskId = snapshot.getString("task", null),
            taskTitle = snapshot.getString("title", null),
            ownerUid = snapshot.getString("owner", null),
            id = id,
            accumulatedMs = snapshot.getLong("elapsed", 0L),
            paused = snapshot.getBoolean("paused", false)
        )
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): android.app.Notification {
        val state = _state.value
        val minutes = state.remainingSeconds / 60
        val seconds = state.remainingSeconds % 60
        val timeText = String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)

        val title = if (state.taskTitle != null) getString(R.string.notif_focus_title, state.taskTitle) else getString(R.string.notif_task_timer)
        val deadline = System.currentTimeMillis() + (clock?.remainingMs(SystemClock.elapsedRealtime()) ?: 0L)

        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_timer)
            .setContentTitle(title)
            .setContentText(if (state.isPaused) getString(R.string.notif_focus_paused, timeText) else null)
            .setWhen(deadline)
            .setShowWhen(!state.isPaused)
            .setUsesChronometer(!state.isPaused)
            .setChronometerCountDown(!state.isPaused)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)

        if (state.isPaused) {
            val resumeIntent = PendingIntent.getBroadcast(
                this, 1,
                Intent(this, FocusTimerReceiver::class.java).apply { action = ACTION_RESUME },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_notif_play, getString(R.string.notif_resume), resumeIntent)
        } else {
            val pauseIntent = PendingIntent.getBroadcast(
                this, 2,
                Intent(this, FocusTimerReceiver::class.java).apply { action = ACTION_PAUSE },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_notif_pause, getString(R.string.notif_pause), pauseIntent)
        }

        val stopIntent = PendingIntent.getBroadcast(
            this, 3,
            Intent(this, FocusTimerReceiver::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(R.drawable.ic_notif_stop, getString(R.string.notif_stop), stopIntent)

        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_timer),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_timer_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "preamble_focus_timer"
        const val NOTIFICATION_ID = 1002
        const val ACTION_START = "com.theblankstate.preamble.FOCUS_START"
        const val ACTION_PAUSE = "com.theblankstate.preamble.FOCUS_PAUSE"
        const val ACTION_RESUME = "com.theblankstate.preamble.FOCUS_RESUME"
        const val ACTION_STOP = "com.theblankstate.preamble.FOCUS_STOP"
        const val ACTION_FINISH = "com.theblankstate.preamble.FOCUS_FINISH"
        const val ACTION_SKIP = "com.theblankstate.preamble.FOCUS_SKIP"
        const val ACTION_ADD_TIME = "com.theblankstate.preamble.FOCUS_ADD_TIME"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_TASK_TITLE = "task_title"
        const val EXTRA_DURATION_SECONDS = "duration_seconds"
        const val EXTRA_ADD_SECONDS = "add_seconds"

        private val _state = MutableStateFlow(FocusTimerState())
        val state: StateFlow<FocusTimerState> = _state.asStateFlow()

        fun start(context: Context, taskId: String? = null, taskTitle: String? = null, durationSeconds: Int = 1500) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_TASK_TITLE, taskTitle)
                putExtra(EXTRA_DURATION_SECONDS, durationSeconds)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pause(context: Context) {
            context.startService(Intent(context, FocusTimerService::class.java).apply { action = ACTION_PAUSE })
        }

        fun resume(context: Context) {
            context.startService(Intent(context, FocusTimerService::class.java).apply { action = ACTION_RESUME })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, FocusTimerService::class.java).apply { action = ACTION_STOP })
        }

        fun finish(context: Context) {
            context.startService(Intent(context, FocusTimerService::class.java).apply { action = ACTION_FINISH })
        }

        fun skip(context: Context) {
            context.startService(Intent(context, FocusTimerService::class.java).apply { action = ACTION_SKIP })
        }

        fun addTime(context: Context, extraSeconds: Int) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_ADD_TIME
                putExtra(EXTRA_ADD_SECONDS, extraSeconds)
            }
            context.startService(intent)
        }
    }
}

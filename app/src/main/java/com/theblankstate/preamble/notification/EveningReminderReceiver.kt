package com.theblankstate.preamble.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.theblankstate.preamble.MainActivity
import com.theblankstate.preamble.PreambleApplication
import com.theblankstate.preamble.R
import com.theblankstate.preamble.repository.TaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Fires daily at 6 AM. Counts today's pending tasks (all types including rollover).
 * Shows a single beautiful summary notification with a unique style for each day of the week.
 * Then reschedules itself for tomorrow 6 AM.
 */
class EveningReminderReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION = "com.theblankstate.preamble.EVENING_REMINDER"
        const val CHANNEL_ID = "preamble_evening_reminder"
        const val NOTIFICATION_ID = 7002
        private const val TAG = "EveningReminder"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return

        Log.d(TAG, "Morning reminder fired")
        val pendingResult = goAsync()
        val app = context.applicationContext as PreambleApplication

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val today = TaskRepository.todayString()
                val pendingTasks = app.database.taskDao().getPendingTasksForDate(today)

                // Only notify if there are pending tasks
                if (pendingTasks.isNotEmpty()) {
                    val count = pendingTasks.size
                    ensureChannel(context)
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIFICATION_ID, buildNotification(context, count, pendingTasks.map { it.title }))
                    Log.d(TAG, "Morning notification posted: $count tasks")
                } else {
                    Log.d(TAG, "All tasks done — skipping morning notification")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in evening reminder", e)
            } finally {
                // Reschedule for tomorrow 6 PM
                EveningReminderScheduler.schedule(context)
                pendingResult.finish()
            }
        }
    }

    private fun buildNotification(context: Context, count: Int, taskTitles: List<String>) =
        run {
            val cal = Calendar.getInstance()
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val userName = com.theblankstate.preamble.data.UserProfileStore.load(context)
                .name?.trim()?.takeIf { it.isNotBlank() }

            val (title, body) = getDayStyle(context, dow, count, userName)

            // Build BigTextStyle with task list
            val listLines = taskTitles.take(5).joinToString("\n") { "  •  $it" }
            val overflow = if (count > 5) "\n  " + context.resources.getQuantityString(R.plurals.notif_more_overflow, count - 5, count - 5) else ""
            val bigText = "$body\n\n$listLines$overflow"

            val openIntent = PendingIntent.getActivity(
                context, NOTIFICATION_ID,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bigText).setBigContentTitle(title))
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setShowWhen(true)
                .build()
        }

    /**
     * 7 unique styles — one per day of week.
     * Returns Pair(title, bodyText).
     */
    private fun getDayStyle(context: Context, dayOfWeek: Int, count: Int, userName: String? = null): Pair<String, String> {
        val n = count
        val res = context.resources
        val greet = userName?.let { context.getString(R.string.notif_good_morning_name, it) }
            ?: context.getString(R.string.notif_good_morning)
        return when (dayOfWeek) {
            Calendar.MONDAY -> Pair(
                context.getString(R.string.notif_morning_mon_title),
                res.getQuantityString(R.plurals.notif_morning_mon_body, n, greet, n)
            )
            Calendar.TUESDAY -> Pair(
                context.getString(R.string.notif_morning_tue_title),
                res.getQuantityString(R.plurals.notif_morning_tue_body, n, n)
            )
            Calendar.WEDNESDAY -> Pair(
                context.getString(R.string.notif_morning_wed_title),
                res.getQuantityString(R.plurals.notif_morning_wed_body, n, n)
            )
            Calendar.THURSDAY -> Pair(
                context.getString(R.string.notif_morning_thu_title),
                res.getQuantityString(R.plurals.notif_morning_thu_body, n, n)
            )
            Calendar.FRIDAY -> Pair(
                context.getString(R.string.notif_morning_fri_title),
                res.getQuantityString(R.plurals.notif_morning_fri_body, n, n)
            )
            Calendar.SATURDAY -> Pair(
                context.getString(R.string.notif_morning_sat_title),
                res.getQuantityString(R.plurals.notif_morning_sat_body, n, n)
            )
            Calendar.SUNDAY -> Pair(
                context.getString(R.string.notif_morning_sun_title),
                res.getQuantityString(R.plurals.notif_morning_sun_body, n, n)
            )
            else -> Pair(
                context.getString(R.string.notif_morning_default_title),
                res.getQuantityString(R.plurals.notif_morning_default_body, n, greet, n)
            )
        }
    }

    private fun ensureChannel(context: Context) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) {
            // Android updates only the name and description of an existing channel, so this
            // keeps them in the app language without touching the user's channel settings.
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.notif_channel_morning), existing.importance).apply {
                    description = context.getString(R.string.notif_channel_morning_desc)
                }
            )
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_morning),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_morning_desc)
            enableVibration(false)
            setShowBadge(true)
        }
        nm.createNotificationChannel(channel)
    }
}

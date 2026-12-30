package com.theblankstate.preamble.data

import androidx.compose.runtime.Stable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID
import com.theblankstate.preamble.R
import com.theblankstate.preamble.util.LocaleFormats

// Nested data classes for advanced fields
@Stable
data class Media(
    val url: String,
    val type: String, // MIME type
    val size: Long? = null
)

@Stable
data class Link(
    val url: String,
    val title: String? = null,
    val addedAt: Long = System.currentTimeMillis()
)

@Stable
data class Subtask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val isCompleted: Boolean = false
)

/**
 * Reminder for a task. Supports two modes:
 * - Relative: `minutesBefore` minutes before the task's deadline time
 * - Exact: absolute `epochMs` timestamp (for date-specific reminders)
 */
@Stable
data class Reminder(
    val minutesBefore: Int? = null,    // e.g. 10 = "10 min before"
    val epochMs: Long? = null,         // Exact trigger time (for calendar date reminders)
    val type: String? = "before"       // "before" or "exact"
) {
    companion object {
        const val MAX_REMINDERS = 5
        val DEFAULT = Reminder(minutesBefore = 10, type = "before") // 10 min before
        const val ALL_DAY_DEFAULT_HOUR = 9 // 9:00 AM morning reminder for all-day tasks

        /** Create a default 9:00 AM reminder for all-day tasks (no deadline) */
        fun defaultAllDay(taskDate: String): Reminder? {
            return try {
                val cal = java.util.Calendar.getInstance().apply {
                    val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                    time = sdf.parse(taskDate) ?: return null
                    set(java.util.Calendar.HOUR_OF_DAY, ALL_DAY_DEFAULT_HOUR)
                    set(java.util.Calendar.MINUTE, 0)
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                if (cal.timeInMillis > System.currentTimeMillis()) {
                    Reminder(epochMs = cal.timeInMillis, type = "exact")
                } else null // Don't create past reminders
            } catch (_: Exception) { null }
        }

        fun fromJson(json: String?): List<Reminder> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                // Gson can produce platform-null elements in the list; filterNotNull to stay safe.
                @Suppress("UNCHECKED_CAST")
                val raw: List<Reminder?> = Gson().fromJson(json, object : TypeToken<List<Reminder?>>() {}.type)
                raw.filterNotNull()
            } catch (e: Exception) {
                // Fallback: try parsing Google Calendar format [{method, minutes}]
                try {
                    val googleReminders: List<Map<String, Any>> = Gson().fromJson(json, object : TypeToken<List<Map<String, Any>>>() {}.type)
                    googleReminders.mapNotNull { map ->
                        val minutes = (map["minutes"] as? Number)?.toInt()
                        if (minutes != null) Reminder(minutesBefore = minutes, type = "before") else null
                    }
                } catch (_: Exception) { emptyList() }
            }
        }

        fun toJson(reminders: List<Reminder>): String? {
            if (reminders.isEmpty()) return null
            return Gson().toJson(reminders)
        }
    }

    /** Display text for the UI, in the user's language. */
    fun displayText(context: android.content.Context): String {
        val safeType = type ?: "before"
        val res = context.resources
        return when {
            safeType == "exact" && epochMs != null ->
                LocaleFormats.format(epochMs, LocaleFormats.MONTH_DAY_2DIGIT + LocaleFormats.TIME_2DIGIT)
            minutesBefore != null -> when {
                minutesBefore < 60 -> res.getQuantityString(R.plurals.task_reminder_minutes_before, minutesBefore, minutesBefore)
                minutesBefore < 1440 -> (minutesBefore / 60).let { res.getQuantityString(R.plurals.task_reminder_hours_before, it, it) }
                else -> (minutesBefore / 1440).let { res.getQuantityString(R.plurals.task_reminder_days_before, it, it) }
            }
            else -> context.getString(R.string.task_reminder_generic)
        }
    }
}

@Stable
data class CollabAssigneeStatus(
    val uid: String,
    val name: String,
    // Member's photo (Req 26), carried in the canonical document so every member can
    // read photos from the shared doc without an extra lookup. Nullable + defaulted so
    // it is additive and backward-compatible with documents/rows that predate this field
    // (it is serialized inside the existing collabAssigneesJson TEXT column — no Room
    // migration is required).
    val photoUrl: String? = null,
    val status: String = "pending",
    val isCompleted: Boolean = false,
    val completedTimestamp: Long? = null,
    val assignedTimestamp: Long = System.currentTimeMillis()
)

@Stable
@Entity(
    tableName = "tasks",
    indices = [
        Index(value = ["createdDate"]),
        Index(value = ["recurrenceType", "recurrenceParentId"]),
        Index(value = ["recurrenceParentId", "createdDate"]),
        Index(value = ["isCompleted", "createdDate"]),
        Index(value = ["source"])
    ]
)
data class Task(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val isCompleted: Boolean = false,
    val createdDate: String,
    val createdTimestamp: Long = System.currentTimeMillis(),
    val completedTimestamp: Long? = null,
    val completedDate: String? = null,
    val deadlineTime: String? = null,
    val updatedTimestamp: Long = System.currentTimeMillis(),
    val source: String = "local",  // "local", "google_calendar", "google_tasks"
    val deletedFromGoogle: Boolean = false,
    val isSyncing: Boolean = false,
    val syncFailed: Boolean = false,
    val priority: Int = 0,  // 0=None, 1=Low, 2=Medium, 3=High
    val description: String? = null,
    val recurrenceType: String? = null,       // "daily","weekly","monthly","yearly","custom"
    val recurrenceInterval: Int? = null,       // every N units
    val recurrenceDays: String? = null,        // comma-separated Calendar.DAY_OF_WEEK values e.g. "2,4,6"
    val recurrenceEndDate: String? = null,     // "yyyy-MM-dd"
    val recurrenceParentId: String? = null,    // ID of template task that generated this instance
    val parentTaskId: String? = null,          // ID of parent task (for subtasks)
    val tags: String? = null,                   // Comma-separated tag names e.g. "work,personal"
    val googleCalendarId: String? = null,        // Calendar ID for write-back (e.g. "primary")
    val googleRecurrenceInfo: String? = null,     // Human-readable recurrence text from Google Cal (display only)
    // ── New Google Calendar fields ──
    val eventType: String? = null,               // "default","birthday","holiday","focusTime","outOfOffice","fromGmail"
    val calendarName: String? = null,            // Source calendar name e.g. "Holidays in India", "Work"
    val location: String? = null,                // Event location/venue
    val endTime: String? = null,                 // Event end time "HH:mm" (null for all-day)
    val meetingLink: String? = null,               // Google Meet / conference URL
    // ── Extended Google Calendar metadata ──
    val attendeesJson: String? = null,            // JSON: [{email, displayName, responseStatus}]
    val remindersJson: String? = null,            // JSON: [{method, minutes}]
    val htmlLink: String? = null,                 // Direct link to Google Calendar event
    val organizerJson: String? = null,            // JSON: {email, displayName}
    val visibility: String? = null,               // default/public/private/confidential
    val attachmentsJson: String? = null,          // JSON: [{title, fileUrl, mimeType}]
    val conferencePhone: String? = null,          // Phone dial-in with PIN
    // ── Extended Google Tasks metadata ──
    val webViewLink: String? = null,              // Browser link to task
    val taskLinksJson: String? = null,            // JSON: [{type, description, link}]
    // ── Independent Alarm overrides ──
    val customAlarmTimeMs: Long? = null,           // Explicit trigger override decoupled from `deadlineTime`
    val isAlarmPaused: Boolean = false,             // User completely halted the alarm from ringing
    // ── Advanced Fields ──
    val mediaJson: String? = null,                 // JSON: Media object
    val linksJson: String? = null,                 // JSON: List<Link>
    val subtasksJson: String? = null,              // JSON: List<Subtask>
    val syncMetadataJson: String? = null,          // JSON: Map<String, Any> for future sync
    val snoozedUntil: Long? = null,                 // Epoch millis: hide rollover task until this time
    val isHabit: Boolean = false,                  // Whether this recurring/rollover task is tracked as a habit
    val habitSuperStreakCount: Int = 0,             // Number of completed 21-day cycles
    val isEvent: Boolean = false,                  // Whether this task is tracked as an event (hides checkbox)
    val eventIcon: String? = null,                 // Custom emoji icon representing the event
    val eventColor: String? = null,                 // Hex color code for event tinting
    val assignedByUid: String? = null,
    val assignedByName: String? = null,
    val assignedToUid: String? = null,
    val assignedToName: String? = null,
    val assignmentStatus: String? = null,
    val collabAssigneesJson: String? = null,
    val collabAdminUid: String? = null,
    val collabAdminName: String? = null,
    val reactionsJson: String? = null,
    val deferredFromDate: String? = null,  // first due date missed before rescheduling, yyyy-MM-dd
    val collabSendStatus: String? = null  // null for non-collaborative; else "parsing"/"queued"/"sending"/"sent"/"send_failed"
) {
    val isCalendarEvent: Boolean get() = source == "google_calendar"
    val isGoogleTask: Boolean get() = source == "google_tasks"
    val isRecurrenceTemplate: Boolean get() = recurrenceType != null && recurrenceParentId == null
    val isRecurrenceInstance: Boolean get() = recurrenceParentId != null
    val canBeHabit: Boolean get() = recurrenceType != null && recurrenceType != "rollover" && parentTaskId == null && source == "local"
    val isSubtask: Boolean get() = parentTaskId != null
    // Calendar event type helpers
    val isHoliday: Boolean get() = eventType == "holiday"
    val isBirthday: Boolean get() = eventType == "birthday"
    val isInfoOnly: Boolean get() = isEvent || eventType in listOf("holiday", "birthday", "focusTime", "outOfOffice")
    // Extended metadata helpers
    val hasAttendees: Boolean get() = !attendeesJson.isNullOrBlank()
    val hasReminders: Boolean get() = !remindersJson.isNullOrBlank()
    val hasAttachments: Boolean get() = !attachmentsJson.isNullOrBlank()
    // Lazily parsed: computed once per instance, not on every access
    val tagList: List<String> by lazy { tags?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList() }
    val media: Media? by lazy { mediaJson?.let { Gson().fromJson(it, Media::class.java) } }
    val links: List<Link> by lazy { linksJson?.let { Gson().fromJson(it, object : TypeToken<List<Link>>() {}.type) } ?: emptyList() }
    val subtasks: List<Subtask> by lazy { subtasksJson?.let { Gson().fromJson(it, object : TypeToken<List<Subtask>>() {}.type) } ?: emptyList() }
    val syncMetadata: Map<String, Any>? by lazy { syncMetadataJson?.let { Gson().fromJson(it, object : TypeToken<Map<String, Any>>() {}.type) } }
    val localReminders: List<Reminder> by lazy { Reminder.fromJson(remindersJson) }
    val collabAssignees: List<CollabAssigneeStatus> by lazy {
        collabAssigneesJson?.let {
            Gson().fromJson(it, object : TypeToken<List<CollabAssigneeStatus>>() {}.type)
        } ?: emptyList()
    }
    val collabAssigneeUids: List<String> by lazy {
        collabAssignees.map { it.uid }
    }

    /**
     * The reactions projected onto this task from the canonical document's top-level
     * `reactions` map (social-engagement Requirements 3.1, 3.3). Empty when there are
     * none. Each entry carries the reactor's uid, resolved display name, and emoji.
     */
    val collabReactions: List<com.theblankstate.preamble.collab.TaskReaction> by lazy {
        reactionsJson?.let {
            runCatching {
                Gson().fromJson<List<com.theblankstate.preamble.collab.TaskReaction>>(
                    it,
                    object : TypeToken<List<com.theblankstate.preamble.collab.TaskReaction>>() {}.type
                )
            }.getOrNull()
        } ?: emptyList()
    }

    /**
     * Compute trigger times in epoch millis for each reminder.
     * Returns list of (reminderIndex, triggerMs) pairs.
     */
    fun computeReminderTriggerMs(): List<Pair<Int, Long>> {
        val reminders = localReminders
        if (reminders.isEmpty()) return emptyList()

        // Base time: task's deadline time on its date
        val baseMs = if (deadlineTime != null) {
            try {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                sdf.parse("$createdDate $deadlineTime")?.time
            } catch (_: Exception) { null }
        } else null

        return reminders.mapIndexedNotNull { index, rem ->
            // Defensive: Gson can sneak platform-null through Kotlin's type system in release builds.
            @Suppress("SENSELESS_NULL_IN_WHEN", "USELESS_IS_CHECK")
            val reminder: Reminder? = rem as? Reminder
            if (reminder == null) return@mapIndexedNotNull null
            val safeType = reminder.type ?: "before"
            val triggerMs: Long? = when {
                safeType == "exact" -> reminder.epochMs
                safeType == "before" && baseMs != null && reminder.minutesBefore != null -> {
                    baseMs - (reminder.minutesBefore * 60 * 1000L)
                }
                else -> null
            }
            if (triggerMs != null) Pair(index, triggerMs) else null
        }
    }
}


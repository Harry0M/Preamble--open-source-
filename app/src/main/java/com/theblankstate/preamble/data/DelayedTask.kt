package com.theblankstate.preamble.data

/** A current, actionable task. Nothing about a person's intent is inferred. */
data class DelayedTask(val id: String, val title: String, val pendingDays: Int)

internal const val DELAYED_TASK_DAYS = 3

/** Keep the missed date when a due task is pushed forward. Editing a future plan isn't a delay. */
internal fun Task.deferredFrom(newDate: String?, today: String): String? {
    if (isCompleted || isEvent || isHabit || isSubtask || isCalendarEvent ||
        isRecurrenceInstance || (recurrenceType != null && recurrenceType != "rollover")
    ) return null
    if (newDate.isNullOrBlank() || newDate == createdDate) return deferredFromDate
    if (newDate < createdDate) return deferredFromDate?.let { minOf(it, newDate) }
    return deferredFromDate ?: createdDate.takeIf { it <= today }
}

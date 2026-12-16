package com.theblankstate.preamble.focus

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

internal data class FocusWindow(val fromDate: String, val throughDate: String, val nextMidnight: Long)

/** Inclusive local dates. Calendar arithmetic keeps DST and month/year boundaries intact. */
internal fun focusWindow(days: Int, now: Calendar = Calendar.getInstance()): FocusWindow {
    require(days > 0)
    val calendar = now.clone() as Calendar
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = calendar.timeZone }
    val throughDate = formatter.format(calendar.time)
    calendar.add(Calendar.DAY_OF_MONTH, 1 - days)
    val fromDate = formatter.format(calendar.time)
    calendar.add(Calendar.DAY_OF_MONTH, days)
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return FocusWindow(fromDate, throughDate, calendar.timeInMillis)
}

internal fun focusDuration(seconds: Long): String = buildList {
    val hours = seconds / 3600
    val minutes = (seconds / 60) % 60
    val remainder = seconds % 60
    if (hours > 0) add("${hours}h")
    if (minutes > 0) add("${minutes}m")
    if (remainder > 0 || isEmpty()) add("${remainder}s")
}.joinToString(" ")

internal fun focusCounts(completed: Int, stopped: Int): String =
    when {
        stopped == 0 -> "$completed completed"
        completed == 0 -> "$stopped stopped"
        else -> "$completed completed  ·  $stopped stopped"
    }

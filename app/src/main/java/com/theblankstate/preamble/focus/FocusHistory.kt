package com.theblankstate.preamble.focus

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.theblankstate.preamble.R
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

/** Compact duration such as "1h 3m 5s"; the unit formats default to the English abbreviations. */
internal fun focusDuration(
    seconds: Long,
    hourFormat: String = "%dh",
    minuteFormat: String = "%dm",
    secondFormat: String = "%ds",
): String = buildList {
    val hours = seconds / 3600
    val minutes = (seconds / 60) % 60
    val remainder = seconds % 60
    if (hours > 0) add(String.format(hourFormat, hours))
    if (minutes > 0) add(String.format(minuteFormat, minutes))
    if (remainder > 0 || isEmpty()) add(String.format(secondFormat, remainder))
}.joinToString(" ")

/** [focusDuration] with the unit abbreviations of the user's language. */
@Composable
internal fun focusDurationText(seconds: Long): String = focusDuration(
    seconds,
    stringResource(R.string.focus_duration_hours),
    stringResource(R.string.focus_duration_minutes),
    stringResource(R.string.focus_duration_seconds),
)

@Composable
internal fun focusCounts(completed: Int, stopped: Int): String {
    val completedText = pluralStringResource(R.plurals.focus_count_completed, completed, completed)
    val stoppedText = pluralStringResource(R.plurals.focus_count_stopped, stopped, stopped)
    return when {
        stopped == 0 -> completedText
        completed == 0 -> stoppedText
        else -> stringResource(R.string.focus_counts_both, completedText, stoppedText)
    }
}

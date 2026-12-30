package com.theblankstate.preamble.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.theblankstate.preamble.R
import com.theblankstate.preamble.util.LocaleFormats

/** Display label for a stored recurrence type ("daily", "weekly", ...); unknown values are shown as they are. */
@Composable
fun recurrenceTypeLabel(type: String?): String = when (type) {
    null -> stringResource(R.string.task_recurrence_none)
    "daily" -> stringResource(R.string.task_recurrence_daily)
    "weekly" -> stringResource(R.string.task_recurrence_weekly)
    "monthly" -> stringResource(R.string.task_recurrence_monthly)
    "yearly" -> stringResource(R.string.task_recurrence_yearly)
    "custom" -> stringResource(R.string.task_recurrence_custom)
    "rollover" -> stringResource(R.string.task_type_active)
    else -> type
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecurrencePicker(
    recurrenceType: String?,
    recurrenceInterval: Int,
    recurrenceDays: Set<Int>,
    recurrenceEndDate: String?,
    onRecurrenceTypeChanged: (String?) -> Unit,
    onIntervalChanged: (Int) -> Unit,
    onDaysChanged: (Set<Int>) -> Unit,
    onEndDateChanged: (String?) -> Unit
) {
    val types = listOf(null, "daily", "weekly", "monthly", "yearly", "custom").map { it to recurrenceTypeLabel(it) }
    val sdf = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val displaySdf = remember { SimpleDateFormat(LocaleFormats.pattern(LocaleFormats.DATE), Locale.getDefault()) }
    var showEndDatePicker by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.task_repeat),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            types.forEach { (type, label) ->
                FilterChip(
                    selected = recurrenceType == type,
                    onClick = { onRecurrenceTypeChanged(type) },
                    label = { Text(label, style = MaterialTheme.typography.bodySmall) }
                )
            }
        }

        // Weekly: weekday selector
        AnimatedVisibility(visible = recurrenceType == "weekly") {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    text = stringResource(R.string.task_repeat_on_days),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                val weekdays = remember {
                    listOf(
                        Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                        Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY
                    ).map { it to LocaleFormats.weekdayNarrow(java.time.DayOfWeek.of((it + 5) % 7 + 1)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    weekdays.forEach { (dayValue, label) ->
                        FilterChip(
                            selected = dayValue in recurrenceDays,
                            onClick = {
                                val newDays = recurrenceDays.toMutableSet()
                                if (dayValue in newDays) newDays.remove(dayValue) else newDays.add(dayValue)
                                onDaysChanged(newDays)
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.size(height = 32.dp, width = 40.dp)
                        )
                    }
                }
            }
        }

        // Custom: interval picker "Every N days"
        AnimatedVisibility(visible = recurrenceType == "custom") {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.task_repeat_every_prefix), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { if (recurrenceInterval > 1) onIntervalChanged(recurrenceInterval - 1) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.task_decrease), modifier = Modifier.size(16.dp))
                }
                Text(
                    text = "$recurrenceInterval",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                IconButton(
                    onClick = { onIntervalChanged(recurrenceInterval + 1) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.task_increase), modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(pluralStringResource(R.plurals.task_repeat_unit_days, recurrenceInterval), style = MaterialTheme.typography.bodyMedium)
            }
        }

        // Interval picker for daily/weekly/monthly/yearly
        AnimatedVisibility(visible = recurrenceType != null && recurrenceType != "custom") {
            val periodLabel = when (recurrenceType) {
                "daily" -> pluralStringResource(R.plurals.task_repeat_unit_days, recurrenceInterval)
                "weekly" -> pluralStringResource(R.plurals.task_repeat_unit_weeks, recurrenceInterval)
                "monthly" -> pluralStringResource(R.plurals.task_repeat_unit_months, recurrenceInterval)
                "yearly" -> pluralStringResource(R.plurals.task_repeat_unit_years, recurrenceInterval)
                else -> ""
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.task_repeat_every_prefix), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { if (recurrenceInterval > 1) onIntervalChanged(recurrenceInterval - 1) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.task_decrease), modifier = Modifier.size(16.dp))
                }
                Text(
                    text = "$recurrenceInterval",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                IconButton(
                    onClick = { onIntervalChanged(recurrenceInterval + 1) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.task_increase), modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(periodLabel, style = MaterialTheme.typography.bodyMedium)
            }
        }

        // End date picker
        AnimatedVisibility(visible = recurrenceType != null) {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showEndDatePicker = true },
                    shape = CircleShape
                ) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (recurrenceEndDate != null) {
                            stringResource(R.string.task_repeat_ends_on, try { displaySdf.format(sdf.parse(recurrenceEndDate)!!) } catch (_: Exception) { recurrenceEndDate })
                        } else stringResource(R.string.task_repeat_no_end_date),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (recurrenceEndDate != null) {
                    TextButton(onClick = { onEndDateChanged(null) }) {
                        Text(stringResource(R.string.common_clear), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    if (showEndDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = recurrenceEndDate?.let {
                try { sdf.parse(it)?.time } catch (_: Exception) { null }
            } ?: (System.currentTimeMillis() + 86400000L)
        )
        DatePickerDialog(
            onDismissRequest = { showEndDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        onEndDateChanged(sdf.format(Date(millis)))
                    }
                    showEndDatePicker = false
                }) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showEndDatePicker = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

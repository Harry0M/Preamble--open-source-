package com.theblankstate.preamble.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.CircleShape as FoundationCircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Festival
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theblankstate.preamble.data.PredefinedTags
import com.theblankstate.preamble.util.EventIconHelper
import com.theblankstate.preamble.data.Task
import com.theblankstate.preamble.ui.theme.ThemePreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.theblankstate.preamble.repository.TaskRepository
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.theblankstate.preamble.R
import com.theblankstate.preamble.util.LocaleFormats

// Haptic config provided once at the screen level, read by every TaskItem without extra lookups
data class HapticConfig(val enabled: Boolean, val vibrator: android.os.Vibrator?)
val LocalHapticConfig = staticCompositionLocalOf { HapticConfig(true, null) }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskItem(
    task: Task,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDetail: (() -> Unit)? = null,
    onStartFocus: (() -> Unit)? = null,
    onRetrySync: (() -> Unit)? = null,
    isEditable: Boolean = true,
    subtaskCount: Pair<Int, Int>? = null,
    isExpanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    habitStreakData: TaskRepository.HabitStreakData? = null,
    swipeProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hapticConfig = LocalHapticConfig.current
    val hapticEnabled = hapticConfig.enabled
    val vibrator = hapticConfig.vibrator
    val showCategoryTags by ThemePreferences.showCategoryTags.collectAsState()
    val parsedColor = remember(task.eventColor) {
        try {
            if (!task.eventColor.isNullOrBlank()) Color(android.graphics.Color.parseColor(task.eventColor))
            else Color(0xFF2979FF)
        } catch (_: Exception) {
            Color(0xFF2979FF)
        }
    }
    val isSnoozed = remember(task.snoozedUntil) {
        task.snoozedUntil != null && task.snoozedUntil > System.currentTimeMillis()
    }
    val snoozeTimeText = remember(task.snoozedUntil, isSnoozed) {
        if (isSnoozed && task.snoozedUntil != null) {
            LocaleFormats.format(task.snoozedUntil, LocaleFormats.TIME)
        } else null
    }
    val cardAlpha by animateFloatAsState(
        targetValue = when {
            isSnoozed -> 0.4f
            task.isCompleted -> 0.5f
            else -> 1f
        },
        label = "alpha"
    )

    val isOverdue = remember(task) {
        if (task.isCompleted || task.deadlineTime == null) false
        else {
            try {
                val deadlineDateStr = "${task.createdDate} ${task.deadlineTime}"
                val fullSdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                val deadlineDate = fullSdf.parse(deadlineDateStr)
                deadlineDate != null && deadlineDate.before(Date())
            } catch (_: Exception) {
                false
            }
        }
    }

    val isPastDayUncompleted = remember(task.isCompleted, task.createdDate) {
        if (task.isCompleted) false
        else {
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
            task.createdDate < todayStr
        }
    }

    val daysRolledOver = remember(task.recurrenceType, task.createdDate, task.isCompleted, task.completedDate) {
        if (task.recurrenceType == "rollover") {
            try {
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                val createdDate = sdf.parse(task.createdDate)
                val targetDateStr = task.completedDate ?: sdf.format(Date())
                val targetDate = sdf.parse(targetDateStr)
                if (createdDate != null && targetDate != null && createdDate.before(targetDate)) {
                    val diff = targetDate.time - createdDate.time
                    (diff / (1000 * 60 * 60 * 24)).toInt()
                } else null
            } catch (e: Exception) { null }
        } else null
    }

    // Escalating urgency: 0 = normal, 1 = warm (3+ days), 2 = hot (7+ days)
    val rolloverUrgency = remember(daysRolledOver, task.isCompleted) {
        if (task.isCompleted || daysRolledOver == null) 0
        else when {
            daysRolledOver >= 7 -> 2
            daysRolledOver >= 3 -> 1
            else -> 0
        }
    }

    val rightElementsAlpha = remember(swipeProgress) { (1f - swipeProgress * 5f).coerceIn(0f, 1f) }

    val errorColor = MaterialTheme.colorScheme.error
    val errorContainerColor = MaterialTheme.colorScheme.errorContainer
    val onErrorContainerColor = MaterialTheme.colorScheme.onErrorContainer
    val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainerColor = MaterialTheme.colorScheme.onPrimaryContainer

    var showMenu by remember { mutableStateOf(false) }
    var showDetailDialog by remember { mutableStateOf(false) }

    if (showDetailDialog) {
        TaskDetailDialog(task = task, onDismiss = { showDetailDialog = false })
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(cardAlpha)
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    isOverdue -> errorContainerColor.copy(alpha = 0.3f)
                    rolloverUrgency == 2 -> errorContainerColor.copy(alpha = 0.2f)
                    rolloverUrgency == 1 -> Color(0xFFFFF3E0).copy(alpha = 0.5f)
                    else -> Color.Transparent
                }
            )
            .combinedClickable(
                enabled = isEditable || onDetail != null,
                onClick = { onDetail?.invoke() ?: run { showDetailDialog = true } },
                onLongClick = { onDetail?.invoke() ?: run { showDetailDialog = true } }
            )
            .padding(vertical = 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // For info-only events (holidays, birthdays, etc.) show a styled material icon inside a circular container instead of checkbox
        if (task.isInfoOnly) {
            if (task.isEvent) {
                val icon = EventIconHelper.getIconByName(task.eventIcon)
                Box(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(FoundationCircleShape)
                            .background(parsedColor.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(R.string.task_event),
                            tint = parsedColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                val icon = when (task.eventType) {
                    "holiday" -> Icons.Default.Festival
                    "birthday" -> Icons.Default.Cake
                    "focusTime" -> Icons.Default.CenterFocusStrong
                    "outOfOffice" -> Icons.Default.Flight
                    else -> Icons.AutoMirrored.Filled.EventNote
                }
                val tintColor = when (task.eventType) {
                    "holiday" -> Color(0xFFE91E63) // Pink/Magenta for festivals
                    "birthday" -> Color(0xFFFF9800) // Orange for cake
                    "focusTime" -> Color(0xFF9C27B0) // Purple for focus
                    else -> MaterialTheme.colorScheme.primary
                }
                Box(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(FoundationCircleShape)
                            .background(tintColor.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = when (task.eventType) {
                                "holiday" -> stringResource(R.string.task_event_holiday)
                                "birthday" -> stringResource(R.string.task_event_birthday)
                                "focusTime" -> stringResource(R.string.task_event_focus_time)
                                "outOfOffice" -> stringResource(R.string.task_event_out_of_office)
                                else -> stringResource(R.string.task_event)
                            },
                            tint = tintColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        } else {
            IconButton(
                onClick = {
                    if (isEditable && !task.isSyncing) {
                        if (hapticEnabled) {
                            try {
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    vibrator?.vibrate(android.os.VibrationEffect.createOneShot(30, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                                } else {
                                    @Suppress("DEPRECATION")
                                    vibrator?.vibrate(30)
                                }
                            } catch (_: Exception) {}
                        }
                        onToggle()
                    }
                },
                modifier = Modifier.padding(end = 4.dp).size(40.dp), // Increased touch target
                enabled = isEditable && !task.isSyncing
            ) {
                if (task.isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    // Determine task archetype for visual encoding
                    val isRollover = task.recurrenceType == "rollover"
                    val isRecurring = task.isRecurrenceTemplate || task.isRecurrenceInstance

                    val circleColor = when {
                        task.isCompleted -> MaterialTheme.colorScheme.primary
                        task.priority > 0 -> {
                            when (task.priority) {
                                3 -> Color(0xFFEF4444) // Red - High
                                2 -> Color(0xFFF97316) // Orange - Medium
                                1 -> Color(0xFF3B82F6) // Blue - Low
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        }
                        isPastDayUncompleted -> MaterialTheme.colorScheme.error
                        isRollover -> MaterialTheme.colorScheme.tertiary
                        isRecurring -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    if (task.isCompleted) {
                        // TaskAlt = circle with tick inside — matches task detail sheet exactly
                        Icon(
                            imageVector = Icons.Default.TaskAlt,
                            contentDescription = stringResource(R.string.task_status_completed),
                            tint = circleColor,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                    // Canvas circle: encodes task type visually for uncompleted tasks
                    // Normal       → solid ring
                    // Rollover     → half dashed / half solid ring
                    // Recurring    → fully dashed ring
                    Canvas(
                        modifier = Modifier.size(20.dp),
                        contentDescription = when {
                            isPastDayUncompleted -> stringResource(R.string.task_status_missed)
                            isRollover -> stringResource(R.string.task_keep_active_until_completed)
                            isRecurring -> stringResource(R.string.task_status_recurring)
                            else -> stringResource(R.string.task_status_uncompleted)
                        }
                    ) {
                        val strokeWidthPx = 2.2f * density
                        val radius = (size.minDimension / 2f) - (strokeWidthPx / 2f)
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val topLeft = Offset(center.x - radius, center.y - radius)
                        val arcSize = Size(radius * 2, radius * 2)

                        if (isRollover) {
                            // Half solid (top half) + half dashed (bottom half)
                            // Solid arc: top semicircle (270° start, 180° sweep = left-top-right)
                            drawArc(
                                color = circleColor,
                                startAngle = -180f,
                                sweepAngle = 180f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidthPx, cap = StrokeCap.Butt)
                            )
                            // Dashed arc: bottom semicircle (90° start, 180° sweep)
                            val dashCount = 5
                            val arcLengthPx = Math.PI.toFloat() * radius
                            val dashLen = arcLengthPx / (dashCount * 2 - 1)
                            val gapLen = dashLen
                            val totalDash = dashLen + gapLen
                            var sweepAccum = 0f
                            repeat(dashCount) { i ->
                                val startSweep = (sweepAccum / (arcLengthPx)) * 180f
                                val dashSweep = (dashLen / arcLengthPx) * 180f
                                drawArc(
                                    color = circleColor,
                                    startAngle = 0f + startSweep,
                                    sweepAngle = dashSweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                                )
                                sweepAccum += totalDash
                            }
                        } else if (isRecurring) {
                            // Fully dashed ring
                            val dashCount = 8
                            val fullCircumference = 2 * Math.PI.toFloat() * radius
                            val dashLen = fullCircumference / (dashCount * 2 - 1)
                            val gapLen = dashLen
                            val totalDash = dashLen + gapLen
                            var sweepAccum = 0f
                            repeat(dashCount) { _ ->
                                val startSweep = (sweepAccum / fullCircumference) * 360f
                                val dashSweep = (dashLen / fullCircumference) * 360f
                                drawArc(
                                    color = circleColor,
                                    startAngle = -90f + startSweep,
                                    sweepAngle = dashSweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                                )
                                sweepAccum += totalDash
                            }
                        } else {
                            // Normal task: simple solid ring
                            drawCircle(
                                color = circleColor,
                                radius = radius,
                                center = center,
                                style = Stroke(width = strokeWidthPx)
                            )
                        }
                    }
                    } // end uncompleted Canvas block
                }
            }
        }
        
        // Priority indicator is now encoded in the checkbox circle itself

        Column(modifier = Modifier.weight(1f)) {
            // Strip legacy emoji prefixes for backward compatibility
            val strippedTitle = task.title.removePrefix("📅 ").trim()
            
            Text(
                text = strippedTitle,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (task.isCompleted) {
                        TextDecoration.LineThrough
                    } else {
                        TextDecoration.None
                    }
                ),
                color = when {
                    task.isCompleted -> MaterialTheme.colorScheme.onSurfaceVariant
                    isOverdue -> errorColor
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Description preview
            if (!task.description.isNullOrBlank()) {
                Text(
                    text = task.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            // Location
            if (!task.location.isNullOrBlank()) {
                Text(
                    text = "📍 ${task.location}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            // Meeting link indicator
            if (!task.meetingLink.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Text(
                        text = "📹",
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.task_google_meet),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF1A73E8)
                    )
                }
            }

            // Recurrence indicator — shown only when 'Show Recurrence Labels' is enabled in Settings
            val showRecurrenceLabel by ThemePreferences.showRecurrenceLabel.collectAsState()
            if (showRecurrenceLabel && (task.recurrenceParentId != null || task.isRecurrenceTemplate)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = stringResource(R.string.task_status_recurring),
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (task.isRecurrenceTemplate) stringResource(R.string.task_repeat_generic) else stringResource(R.string.task_status_recurring),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Subtask count indicator
            if (subtaskCount != null && subtaskCount.second > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { subtaskCount.first.toFloat() / subtaskCount.second },
                        modifier = Modifier.weight(1f).padding(end = 8.dp).height(4.dp),
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onToggleExpand?.invoke() }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pluralStringResource(R.plurals.task_subtask_steps, subtaskCount.second, subtaskCount.first, subtaskCount.second),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = stringResource(R.string.task_expand_subtasks),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Snoozed indicator chip
            if (isSnoozed && snoozeTimeText != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            Icons.Default.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.task_snoozed_until, snoozeTimeText),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Rollover chip with escalating urgency colors
            if (daysRolledOver != null && daysRolledOver > 0) {
                val chipColor = when {
                    task.isCompleted -> MaterialTheme.colorScheme.tertiaryContainer
                    rolloverUrgency == 2 -> MaterialTheme.colorScheme.errorContainer
                    rolloverUrgency == 1 -> Color(0xFFFFF3E0)
                    else -> MaterialTheme.colorScheme.tertiaryContainer
                }
                val chipTextColor = when {
                    task.isCompleted -> MaterialTheme.colorScheme.onTertiaryContainer
                    rolloverUrgency == 2 -> MaterialTheme.colorScheme.onErrorContainer
                    rolloverUrgency == 1 -> Color(0xFFE65100)
                    else -> MaterialTheme.colorScheme.onTertiaryContainer
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = chipColor,
                    modifier = Modifier.padding(top = 4.dp, bottom = if (showCategoryTags && !task.tags.isNullOrBlank()) 4.dp else 0.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(12.dp), tint = chipTextColor)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (task.isCompleted) pluralStringResource(R.plurals.task_completed_days_late, daysRolledOver, daysRolledOver) else stringResource(R.string.task_days_pending_short, daysRolledOver),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = chipTextColor
                        )
                    }
                }
            }

            // Tag chips
            if (showCategoryTags && !task.tags.isNullOrBlank()) {
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    task.tagList.take(3).forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = PredefinedTags.colorForTag(tag).copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = PredefinedTags.displayName(tag),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = PredefinedTags.colorForTag(tag),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (task.tagList.size > 3) {
                        Text(
                            text = "+${task.tagList.size - 3}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Habit streak progress bar
            if (task.isHabit && habitStreakData != null) {
                val streakColor = remember(habitStreakData.superStreakCount) {
                    when {
                        habitStreakData.superStreakCount >= 4 -> Color(0xFFFF5722) // Deep orange
                        habitStreakData.superStreakCount == 3 -> Color(0xFFFF9800) // Gold
                        habitStreakData.superStreakCount == 2 -> Color(0xFF9C27B0) // Purple
                        habitStreakData.superStreakCount == 1 -> Color(0xFF2196F3) // Blue
                        else -> Color(0xFF4CAF50) // Green
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = streakColor.copy(alpha = 0.10f),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Segmented streak bar (21 dots)
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(21) { index ->
                                val isFilled = index < habitStreakData.currentStreak
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (isFilled) streakColor
                                            else streakColor.copy(alpha = 0.15f)
                                        )
                                )
                            }
                        }
                        if (habitStreakData.superStreakCount > 0) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "🔥×${habitStreakData.superStreakCount}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = streakColor
                            )
                        }
                    }
                }
            }

            if (task.isCalendarEvent || task.isGoogleTask) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .then(
                            if (task.syncFailed && onRetrySync != null) {
                                Modifier.clickable {
                                    if (hapticEnabled) {
                                        try {
                                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                                vibrator?.vibrate(android.os.VibrationEffect.createOneShot(30, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                                            } else {
                                                @Suppress("DEPRECATION")
                                                vibrator?.vibrate(30)
                                            }
                                        } catch (_: Exception) {}
                                    }
                                    onRetrySync()
                                }
                            } else Modifier
                        )
                ) {
                    val iconTint = if (task.syncFailed) MaterialTheme.colorScheme.error else Color(0xFF4285F4)
                    
                    if (task.isCalendarEvent) {
                        Icon(
                            imageVector = if (task.syncFailed) Icons.Default.CloudOff else if (task.isSyncing) Icons.Default.Sync else Icons.Default.Event,
                            contentDescription = stringResource(R.string.task_google_calendar_event),
                            modifier = Modifier.size(14.dp),
                            tint = iconTint
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        // Show calendar name or event type label
                        val calLabel = when {
                            task.syncFailed -> stringResource(R.string.task_tap_to_retry)
                            task.isSyncing -> stringResource(R.string.task_syncing)
                            else -> when (task.eventType) {
                                "holiday" -> task.calendarName ?: stringResource(R.string.task_event_holiday)
                                "birthday" -> stringResource(R.string.task_event_birthdays)
                                "focusTime" -> stringResource(R.string.task_event_focus_time)
                                "outOfOffice" -> stringResource(R.string.task_event_out_of_office)
                                else -> task.calendarName ?: stringResource(R.string.task_calendar)
                            }
                        }
                        Text(
                            text = calLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = iconTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (task.syncFailed) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.task_retry_sync),
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    } else if (task.isGoogleTask) {
                        Icon(
                            imageVector = if (task.syncFailed) Icons.Default.CloudOff else if (task.isSyncing) Icons.Default.Sync else Icons.AutoMirrored.Filled.Assignment,
                            contentDescription = stringResource(R.string.task_google_task),
                            modifier = Modifier.size(14.dp),
                            tint = iconTint
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (task.syncFailed) stringResource(R.string.task_tap_to_retry) else if (task.isSyncing) stringResource(R.string.task_syncing) else stringResource(R.string.task_google_tasks_brand),
                            style = MaterialTheme.typography.labelSmall,
                            color = iconTint
                        )
                        if (task.syncFailed) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.task_retry_sync),
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            if (task.deletedFromGoogle) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = stringResource(R.string.task_deleted_from_google_tasks),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            // Collaborative Send_Status chip (WS3): the Admin-visible status is derived purely
            // from task.collabSendStatus. null (non-collaborative / n/a) and "sent" intentionally
            // render no chip to avoid clutter; this does not touch the row's click/completion
            // behavior or the avatar cluster.
            val sendStatus = task.collabSendStatus
            if (sendStatus == "parsing" || sendStatus == "queued" || sendStatus == "sending" || sendStatus == "send_failed") {
                val isSendError = sendStatus == "send_failed"
                val sendLabel = when (sendStatus) {
                    "parsing" -> stringResource(R.string.task_send_parsing)
                    "queued" -> stringResource(R.string.task_send_queued)
                    "sending" -> stringResource(R.string.task_send_sending)
                    else -> stringResource(R.string.task_send_failed)
                }
                val sendIcon = when (sendStatus) {
                    "queued" -> Icons.Default.Schedule
                    "send_failed" -> Icons.Default.CloudOff
                    else -> Icons.Default.Sync
                }
                val sendContainer = if (isSendError) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.secondaryContainer
                val sendContent = if (isSendError) MaterialTheme.colorScheme.onErrorContainer
                    else MaterialTheme.colorScheme.onSecondaryContainer
                // M3 Expressive pill chip, consistent with the rollover/snoozed indicators above.
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = sendContainer,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = sendIcon,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = sendContent
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = sendLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = sendContent
                        )
                    }
                }
            }
        }
        if (task.deadlineTime != null) {
            Box(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .graphicsLayer { alpha = rightElementsAlpha }
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isOverdue) errorContainerColor
                        else primaryContainerColor
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (isOverdue) "⚠ ${task.deadlineTime}" else task.deadlineTime,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    color = if (isOverdue) onErrorContainerColor else onPrimaryContainerColor
                )
            }
        }
        // Collaborative-task avatar cluster (Requirement 22): compact, end-aligned in the row's
        // header area. Renders nothing for non-collaborative tasks (22.5), and leaves the row's
        // combinedClickable, the completion toggle, and the completion-driven Home reordering
        // untouched (22.6).
        CollaboratorAvatarCluster(
            task = task,
            modifier = Modifier
                .padding(start = 8.dp)
                .graphicsLayer { alpha = rightElementsAlpha }
        )
        if (isEditable) {
            Box(modifier = Modifier.graphicsLayer { alpha = rightElementsAlpha }) {
                IconButton(
                    onClick = { if (rightElementsAlpha > 0.1f) showMenu = true },
                    modifier = Modifier.size(32.dp),
                    enabled = rightElementsAlpha > 0.1f
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.task_options),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    if (onDetail != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.task_details)) },
                            onClick = {
                                showMenu = false
                                onDetail()
                            }
                        )
                    }
                    if (onEdit != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.common_edit)) },
                            onClick = {
                                showMenu = false
                                onEdit()
                            }
                        )
                    }
                    if (onStartFocus != null) {
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Timer,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.home_focus_timer))
                                }
                            },
                            onClick = {
                                showMenu = false
                                onStartFocus()
                            }
                        )
                    }
                    if (!task.isInfoOnly) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeableTaskItem(
    task: Task,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDetail: (() -> Unit)? = null,
    onStartFocus: (() -> Unit)? = null,
    onRetrySync: (() -> Unit)? = null,
    isEditable: Boolean = true,
    subtaskCount: Pair<Int, Int>? = null,
    isExpanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    habitStreakData: TaskRepository.HabitStreakData? = null,
    modifier: Modifier = Modifier
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> {
                    onDelete()
                    false // reset immediately
                }
                else -> false
            }
        }
    )

    if (!isEditable) {
        TaskItem(
            task = task,
            onToggle = onToggle,
            onDelete = onDelete,
            onEdit = onEdit,
            onDetail = onDetail,
            onStartFocus = onStartFocus,
            onRetrySync = onRetrySync,
            isEditable = false,
            subtaskCount = subtaskCount,
            isExpanded = isExpanded,
            onToggleExpand = onToggleExpand,
            habitStreakData = habitStreakData,
            modifier = modifier
        )
        return
    }

    val swipeProgress = if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
        dismissState.progress
    } else {
        0f
    }

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            if (direction == SwipeToDismissBoxValue.EndToStart) {
                val progress = dismissState.progress
                val backgroundAlpha = (progress * 1.5f).coerceIn(0f, 1f)
                
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFFFF3B30).copy(alpha = backgroundAlpha * 0.3f), // smooth rose red
                                    Color(0xFFE11D48).copy(alpha = backgroundAlpha * 0.95f) // deep saturated crimson
                                )
                            )
                        )
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    val textAlpha = ((progress - 0.15f) * 3f).coerceIn(0f, 1f)
                    val scale = 0.85f + (progress * 0.15f).coerceIn(0f, 0.15f)
                    
                    Text(
                        text = stringResource(R.string.common_delete),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier
                            .graphicsLayer {
                                alpha = textAlpha
                                scaleX = scale
                                scaleY = scale
                            }
                    )
                }
            }
        },
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = !task.isInfoOnly
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        ) {
            TaskItem(
                task = task,
                onToggle = onToggle,
                onDelete = onDelete,
                onEdit = onEdit,
                onDetail = onDetail,
                onStartFocus = onStartFocus,
                onRetrySync = onRetrySync,
                isEditable = true,
                subtaskCount = subtaskCount,
                isExpanded = isExpanded,
                onToggleExpand = onToggleExpand,
                habitStreakData = habitStreakData,
                swipeProgress = swipeProgress
            )
        }
    }
}

@Composable
fun SubtaskList(
    subtasks: List<Task>,
    onToggleSubtask: (Task) -> Unit,
    onAddSubtask: (String) -> Unit,
    onDeleteSubtask: (Task) -> Unit,
    modifier: Modifier = Modifier
) {
    var newSubtaskTitle by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 40.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        subtasks.forEach { subtask ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleSubtask(subtask) }
                    .padding(vertical = 4.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onToggleSubtask(subtask) },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = if (subtask.isCompleted) Icons.Default.CheckCircle else Icons.Outlined.Circle,
                        contentDescription = if (subtask.isCompleted) stringResource(R.string.task_status_completed) else stringResource(R.string.task_status_uncompleted),
                        tint = if (subtask.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = subtask.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (subtask.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (subtask.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Inline add subtask using AddSubtaskInline
        AddSubtaskInline(
            title = newSubtaskTitle,
            onTitleChange = { newSubtaskTitle = it },
            onAdd = {
                if (newSubtaskTitle.isNotBlank()) {
                    onAddSubtask(newSubtaskTitle.trim())
                    newSubtaskTitle = ""
                }
            },
            onCancel = {
                newSubtaskTitle = ""
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 8.dp)
        )
    }
}

package com.theblankstate.preamble.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Attachment
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.theblankstate.preamble.ui.screens.TaskCollaboratorsScreen
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theblankstate.preamble.PreambleApplication
import com.theblankstate.preamble.auth.AuthManager
import com.theblankstate.preamble.focus.focusCounts
import com.theblankstate.preamble.focus.focusDurationText
import com.theblankstate.preamble.data.PredefinedTags
import com.theblankstate.preamble.data.Task
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.theblankstate.preamble.R
import com.theblankstate.preamble.util.LocaleFormats

// === DESIGN TOKENS === //
private val SpaceXS = 4.dp
private val SpaceSM = 8.dp
private val SpaceMD = 12.dp
private val SpaceLG = 16.dp
private val SpaceXL = 24.dp
private val SpaceXXL = 32.dp

private val RadiusSM = 8.dp
private val RadiusMD = 12.dp
private val RadiusLG = 16.dp
private val RadiusXL = 24.dp
private val RadiusFull = 100.dp

private val MinTouchTarget = 48.dp

// Component Animation Helper
@Composable
private fun Modifier.pressClickEffect(): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(targetValue = if (isPressed) 0.97f else 1f, label = "pressScale", animationSpec = tween(150))
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

// Color constants
private val GoogleBlue = Color(0xFF4285F4)
private val GoogleGreen = Color(0xFF34A853)
private val GoogleRed = Color(0xFFEA4335)
private val GoogleYellow = Color(0xFFFBBC05)
private val CopyTeal = Color(0xFF00897B)

/**
 * Read-only task detail bottom sheet with professional UI.
 * Shows all task information in a clean, organized layout.
 * Use TaskDetailSheet for editing.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskDetailBottomSheet(
    task: Task,
    onDismiss: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: () -> Unit,
    onStartFocus: (() -> Unit)? = null,
    subtasks: List<Task> = emptyList(),
    onAddSubtask: ((String) -> Unit)? = null,
    onToggleSubtask: ((String, Boolean) -> Unit)? = null,
    onDeleteSubtask: ((String) -> Unit)? = null,
    onCompleteAllSubtasks: (() -> Unit)? = null,
    onSnooze: ((Long) -> Unit)? = null,
    onUnsnooze: (() -> Unit)? = null,
    onCopyToToday: (() -> Unit)? = null,
    onAddReminder: ((com.theblankstate.preamble.data.Reminder) -> Unit)? = null,
    onRemoveReminder: ((Int) -> Unit)? = null,
    onToggleRollover: (() -> Unit)? = null,
    isPastTask: Boolean = false,
    habitStreakData: com.theblankstate.preamble.repository.TaskRepository.HabitStreakData? = null,
    currentUserUid: String? = null,
    onReact: ((String) -> Unit)? = null,
    onNudge: ((String) -> Unit)? = null,
    canNudge: ((String) -> Boolean)? = null,
    nudgeCooldownRemaining: ((String) -> Long)? = null,
    onViewFocusHistory: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showFullCollaboratorsScreen by remember { mutableStateOf(false) }

    androidx.compose.runtime.DisposableEffect(Unit) {
        val start = System.currentTimeMillis()
        com.theblankstate.preamble.analytics.AnalyticsManager.trackScreenOpened("task_detail_sheet")
        onDispose {
            val elapsedSec = (System.currentTimeMillis() - start) / 1000.0
            com.theblankstate.preamble.analytics.AnalyticsManager.trackScreenClosed("task_detail_sheet", elapsedSec)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = SpaceMD)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .animateContentSize(animationSpec = tween(250))
                .padding(horizontal = SpaceXL)
                .padding(bottom = SpaceXXL)
        ) {
            // ═══════════════════════════════════════════════════════════════
            // HEADER: Title + Action Buttons
            // ═══════════════════════════════════════════════════════════════
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Title
                Column(modifier = Modifier.weight(1f)) {
                    val cleanTitle = task.title.removePrefix("📅 ").trim()
                    Text(
                        text = cleanTitle,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null
                        ),
                        color = if (task.isCompleted)
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        else
                            MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // Full title in small text — always visible when headline truncates
                    if (cleanTitle.length > 35) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = cleanTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Action buttons
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Focus timer (for non-info-only tasks)
                    if (!task.isInfoOnly && onStartFocus != null) {
                        IconButton(onClick = onStartFocus) {
                            Icon(
                                Icons.Default.Timer,
                                contentDescription = stringResource(R.string.task_start_focus_timer),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Copy to Today button
                    if (isPastTask && onCopyToToday != null && !task.isInfoOnly) {
                        IconButton(onClick = {
                            onCopyToToday()
                            onDismiss()
                        }) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = stringResource(R.string.task_copy_to_today),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // ═══════════════════════════════════════════════════════════════
            // SOURCE BADGE
            // ═══════════════════════════════════════════════════════════════
            SourceBadge(task)



            // ═══════════════════════════════════════════════════════════════
            // TAGS & PRIORITY
            // ═══════════════════════════════════════════════════════════════
            if (task.priority > 0 || task.tagList.isNotEmpty() || task.eventType != null && task.eventType != "default") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    // Priority chip
                    if (task.priority > 0) {
                        PriorityChip(task.priority)
                    }

                    // Event type chip (holiday, birthday, etc.)
                    task.eventType?.let { eventType ->
                        if (eventType != "default") {
                            EventTypeChip(eventType)
                        }
                    }

                    // Tags
                    task.tagList.forEach { tag ->
                        DetailTag(text = PredefinedTags.displayName(tag), color = PredefinedTags.colorForTag(tag))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }

            // ═══════════════════════════════════════════════════════════════
            // DATE & TIME
            // ═══════════════════════════════════════════════════════════════
            DetailSection(title = null) {
                // Date
                DetailRow(
                    icon = Icons.Default.CalendarToday,
                    iconColor = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = formatDisplayDate(task.createdDate),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Time (if not all-day)
                if (task.deadlineTime != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    DetailRow(
                        icon = Icons.Default.AccessTime,
                        iconColor = MaterialTheme.colorScheme.secondary
                    ) {
                        val timeText = buildString {
                            append(task.deadlineTime)
                            if (task.endTime != null) {
                                append(" - ${task.endTime}")
                            }
                        }
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }


            }



            // ═══════════════════════════════════════════════════════════════
            // DESCRIPTION
            // ═══════════════════════════════════════════════════════════════
            if (!task.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailSection(title = stringResource(R.string.task_description)) {
                    Text(
                        text = task.description!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // SUBTASKS (App-native only)
            // ═══════════════════════════════════════════════════════════════
            Spacer(modifier = Modifier.height(16.dp))
            SubtaskSection(
                parentTask = task,
                subtasks = subtasks,
                onAddSubtask = { title -> onAddSubtask?.invoke(title) },
                onToggleSubtask = { subtaskId, isCompleted -> onToggleSubtask?.invoke(subtaskId, isCompleted) },
                onDeleteSubtask = { subtaskId -> onDeleteSubtask?.invoke(subtaskId) },
                onCompleteAllSubtasks = { onCompleteAllSubtasks?.invoke() }
            )

            // ═══════════════════════════════════════════════════════════════
            // TASK TIMER & FOCUS METRICS (Below Subtasks)
            // ═══════════════════════════════════════════════════════════════
            if (!task.isInfoOnly) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailSection(title = stringResource(R.string.task_focus_time)) {
                    val user by AuthManager.currentUser.collectAsState()
                    val uid = user?.takeUnless { it.isAnonymous }?.uid
                    key(task.id, uid) {
                        val summary by remember {
                            val app = context.applicationContext as PreambleApplication
                            app.database.focusSessionDao().observeTaskFocus(uid, task.id)
                        }.collectAsState(initial = null)
                        summary?.let { tracked ->
                            Text(
                                text = focusDurationText(tracked.totalSeconds),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = focusCounts(tracked.completedCount, tracked.stoppedCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onStartFocus != null) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onStartFocus() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.task_start_timer),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }

                        if (onViewFocusHistory != null) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onViewFocusHistory() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.task_focus_history),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                }
            }

            // ═══════════════════════════════════════════════════════════════
            // COLLABORATORS (read-only, shown only for collaborative tasks)
            // ═══════════════════════════════════════════════════════════════
            if (task.collabAdminUid != null || task.collabAssignees.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailSection(title = stringResource(R.string.task_collaborators)) {
                    CollaboratorMemberList(
                        adminUid = task.collabAdminUid,
                        adminName = task.collabAdminName,
                        assignees = task.collabAssignees,
                        currentUserUid = currentUserUid,
                        showRoleControls = false,
                        reactions = task.collabReactions,
                        onReact = onReact,
                        onNudge = onNudge,
                        canNudge = canNudge,
                        nudgeCooldownRemaining = nudgeCooldownRemaining,
                        onOpenFullCollaboratorsScreen = { showFullCollaboratorsScreen = true }
                    )
                }
            }

            if (showFullCollaboratorsScreen) {
                androidx.compose.ui.window.Dialog(
                    onDismissRequest = { showFullCollaboratorsScreen = false },
                    properties = androidx.compose.ui.window.DialogProperties(
                        usePlatformDefaultWidth = false,
                        decorFitsSystemWindows = false
                    )
                ) {
                    TaskCollaboratorsScreen(
                        task = task,
                        currentUserUid = currentUserUid,
                        onBack = { showFullCollaboratorsScreen = false },
                        showRoleControls = false,
                        onReact = onReact,
                        onNudge = onNudge,
                        canNudge = canNudge,
                        nudgeCooldownRemaining = nudgeCooldownRemaining
                    )
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // LOCATION WITH MAP PREVIEW
            // ═══════════════════════════════════════════════════════════════
            if (!task.location.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailSection(title = stringResource(R.string.task_location)) {
                    LocationMapPreview(
                        location = task.location!!,
                        onClick = {
                            val gmmIntentUri = Uri.parse("geo:0,0?q=${Uri.encode(task.location)}")
                            val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri).apply {
                                setPackage("com.google.android.apps.maps")
                            }
                            try {
                                context.startActivity(mapIntent)
                            } catch (e: Exception) {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW,
                                        Uri.parse("https://maps.google.com/?q=${Uri.encode(task.location)}"))
                                )
                            }
                        }
                    )
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // MEETING LINKS
            // ═══════════════════════════════════════════════════════════════
            if (!task.meetingLink.isNullOrBlank() || !task.conferencePhone.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailSection(title = stringResource(R.string.task_meeting)) {
                    // Video meeting link
                    if (!task.meetingLink.isNullOrBlank()) {
                        Surface(
                            onClick = {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(task.meetingLink)))
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = GoogleBlue.copy(alpha = 0.1f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Videocam,
                                    contentDescription = null,
                                    tint = GoogleBlue,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.task_join_video_meeting),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = GoogleBlue
                                    )
                                    Text(
                                        text = task.meetingLink!!.removePrefix("https://").take(40) + "...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    tint = GoogleBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Phone dial-in
                    if (!task.conferencePhone.isNullOrBlank()) {
                        if (!task.meetingLink.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        DetailRow(
                            icon = Icons.Default.Phone,
                            iconColor = GoogleGreen
                        ) {
                            Text(
                                text = task.conferencePhone!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // ATTENDEES
            // ═══════════════════════════════════════════════════════════════
            if (task.hasAttendees) {
                Spacer(modifier = Modifier.height(16.dp))
                val attendees = parseAttendees(task.attendeesJson)
                DetailSection(title = stringResource(R.string.task_attendees_count, attendees.size)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        attendees.forEach { attendee ->
                            AttendeeChip(attendee)
                        }
                    }
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // REMINDERS (interactive)
            // ═══════════════════════════════════════════════════════════════
            if (task.hasReminders || (onAddReminder != null && !task.isInfoOnly)) {
                Spacer(modifier = Modifier.height(16.dp))
                val reminders = task.localReminders
                var showAddReminderMenu by remember { mutableStateOf(false) }
                var showCustomTimePicker by remember { mutableStateOf(false) }

                DetailSection(title = stringResource(R.string.task_reminders)) {
                    // Existing reminders with delete button
                    reminders.forEachIndexed { index, reminder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Notifications,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = GoogleYellow
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = reminder.displayText(context),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (onRemoveReminder != null && !isPastTask) {
                                IconButton(
                                    onClick = { onRemoveReminder(index) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.task_remove_reminder),
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                                    )
                                }
                            }
                        }
                    }

                    // Add reminder button (max 5)
                    if (onAddReminder != null && !isPastTask && reminders.size < com.theblankstate.preamble.data.Reminder.MAX_REMINDERS) {
                        Spacer(modifier = Modifier.height(8.dp))

                        if (showAddReminderMenu) {
                            // Preset options
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        stringResource(R.string.task_add_reminder),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                    val now = System.currentTimeMillis()
                                    val hasDeadline = task.deadlineTime != null

                                    if (hasDeadline) {
                                        // ── TASKS WITH DEADLINE ──
                                        val deadlineEpoch = remember(task.createdDate, task.deadlineTime) {
                                            try {
                                                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                                                sdf.parse("${task.createdDate} ${task.deadlineTime}")?.time
                                            } catch (_: Exception) { null }
                                        }
                                        val allBeforePresetsExpired = deadlineEpoch != null && (deadlineEpoch - 5 * 60 * 1000L) <= now

                                        if (!allBeforePresetsExpired) {
                                            // Normal mode: show "X min before" presets, filtering out expired ones
                                            val beforePresets = listOf(5, 10, 15, 30, 60, 1440).map { minutes ->
                                                com.theblankstate.preamble.data.Reminder(minutesBefore = minutes, type = "before").displayText(context) to minutes
                                            }.filter { (_, minutes) ->
                                                deadlineEpoch == null || (deadlineEpoch - minutes * 60 * 1000L) > now
                                            }
                                            for (row in beforePresets.chunked(2)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    for ((label, minutes) in row) {
                                                        val alreadyExists = reminders.any { it.minutesBefore == minutes && it.type == "before" }
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = if (alreadyExists)
                                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
                                                            else
                                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .padding(vertical = 3.dp)
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable(enabled = !alreadyExists) {
                                                                    onAddReminder(com.theblankstate.preamble.data.Reminder(minutesBefore = minutes, type = "before"))
                                                                    showAddReminderMenu = false
                                                                }
                                                        ) {
                                                            Text(
                                                                text = if (alreadyExists) stringResource(R.string.task_reminder_already_set, label) else label,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                                color = if (alreadyExists)
                                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                                else
                                                                    MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    }
                                                    if (row.size == 1) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        } else {
                                            // Overdue mode: deadline has passed, show "from now" alternatives
                                            Text(
                                                stringResource(R.string.task_reminder_deadline_passed),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(bottom = 6.dp)
                                            )
                                            val fromNowPresets = listOf(
                                                pluralStringResource(R.plurals.task_reminder_in_minutes, 5, 5) to 5L,
                                                pluralStringResource(R.plurals.task_reminder_in_minutes, 15, 15) to 15L,
                                                pluralStringResource(R.plurals.task_reminder_in_minutes, 30, 30) to 30L,
                                                pluralStringResource(R.plurals.task_reminder_in_hours, 1, 1) to 60L
                                            )
                                            for (row in fromNowPresets.chunked(2)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    for ((label, minutes) in row) {
                                                        Surface(
                                                            shape = RoundedCornerShape(RadiusMD),
                                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .padding(vertical = SpaceXS)
                                                                .clip(RoundedCornerShape(RadiusMD))
                                                                .clickable {
                                                                    val triggerMs = System.currentTimeMillis() + minutes * 60 * 1000L
                                                                    onAddReminder(com.theblankstate.preamble.data.Reminder(epochMs = triggerMs, type = "exact"))
                                                                    showAddReminderMenu = false
                                                                }
                                                                .pressClickEffect()
                                                        ) {
                                                            Box(
                                                                modifier = Modifier.height(MinTouchTarget),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text(
                                                                    text = label,
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = MaterialTheme.colorScheme.primary
                                                                )
                                                            }
                                                        }
                                                    }
                                                    if (row.size == 1) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        // ── ALL-DAY TASKS (no deadline) ──
                                        // Show absolute time presets like industry apps (Todoist, Microsoft To Do, TickTick)
                                        Text(
                                            stringResource(R.string.task_reminder_all_day_hint),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(bottom = 6.dp)
                                        )
                                        // Build smart presets based on current time of day
                                        val cal = java.util.Calendar.getInstance()
                                        val currentHour = cal.get(java.util.Calendar.HOUR_OF_DAY)
                                        val allDayPresets = remember(currentHour) {
                                            val presets = mutableListOf<Pair<String, Long>>()
                                            val c = java.util.Calendar.getInstance()

                                            // "In 1 hour" — always useful
                                            presets.add(context.resources.getQuantityString(R.plurals.task_reminder_in_hours, 1, 1) to (System.currentTimeMillis() + 60 * 60 * 1000L))

                                            // "In 3 hours" — always useful
                                            presets.add(context.resources.getQuantityString(R.plurals.task_reminder_in_hours, 3, 3) to (System.currentTimeMillis() + 3 * 60 * 60 * 1000L))

                                            // "Today 6 PM" — only if before 6 PM
                                            if (currentHour < 18) {
                                                c.timeInMillis = System.currentTimeMillis()
                                                c.set(java.util.Calendar.HOUR_OF_DAY, 18)
                                                c.set(java.util.Calendar.MINUTE, 0)
                                                c.set(java.util.Calendar.SECOND, 0)
                                                c.set(java.util.Calendar.MILLISECOND, 0)
                                                if (c.timeInMillis > System.currentTimeMillis()) {
                                                    presets.add(context.getString(R.string.task_reminder_today_at, LocaleFormats.format(c.timeInMillis, LocaleFormats.HOUR)) to c.timeInMillis)
                                                }
                                            }

                                            // "Tomorrow 9 AM" — always useful
                                            c.timeInMillis = System.currentTimeMillis()
                                            c.add(java.util.Calendar.DAY_OF_YEAR, 1)
                                            c.set(java.util.Calendar.HOUR_OF_DAY, 9)
                                            c.set(java.util.Calendar.MINUTE, 0)
                                            c.set(java.util.Calendar.SECOND, 0)
                                            c.set(java.util.Calendar.MILLISECOND, 0)
                                            presets.add(context.getString(R.string.task_reminder_tomorrow_at, LocaleFormats.format(c.timeInMillis, LocaleFormats.HOUR)) to c.timeInMillis)

                                            presets.toList()
                                        }
                                        for (row in allDayPresets.chunked(2)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                for ((label, epochMs) in row) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(vertical = 3.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable {
                                                                onAddReminder(com.theblankstate.preamble.data.Reminder(epochMs = epochMs, type = "exact"))
                                                                showAddReminderMenu = false
                                                            }
                                                    ) {
                                                        Text(
                                                            text = label,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                                if (row.size == 1) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }

                                    // Custom exact time option
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showCustomTimePicker = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Default.Schedule,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.tertiary
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                stringResource(R.string.task_reminder_custom),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // "+ Add Reminder" chip
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { showAddReminderMenu = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Notifications,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.task_add_reminder_chip),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        // Custom time picker dialog
                        if (showCustomTimePicker) {
                            val ctx = LocalContext.current
                            LaunchedEffect(Unit) {
                                // Date picker first, then time picker
                                val now = java.util.Calendar.getInstance()
                                android.app.DatePickerDialog(
                                    ctx,
                                    { _, year, month, day ->
                                        // Now show time picker
                                        android.app.TimePickerDialog(
                                            ctx,
                                            { _, hour, minute ->
                                                val cal = java.util.Calendar.getInstance().apply {
                                                    set(year, month, day, hour, minute, 0)
                                                    set(java.util.Calendar.MILLISECOND, 0)
                                                }
                                                onAddReminder(
                                                    com.theblankstate.preamble.data.Reminder(
                                                        epochMs = cal.timeInMillis,
                                                        type = "exact"
                                                    )
                                                )
                                                showCustomTimePicker = false
                                                showAddReminderMenu = false
                                            },
                                            now.get(java.util.Calendar.HOUR_OF_DAY),
                                            now.get(java.util.Calendar.MINUTE),
                                            false
                                        ).apply {
                                            setOnDismissListener { showCustomTimePicker = false }
                                            show()
                                        }
                                    },
                                    now.get(java.util.Calendar.YEAR),
                                    now.get(java.util.Calendar.MONTH),
                                    now.get(java.util.Calendar.DAY_OF_MONTH)
                                ).apply {
                                    setOnDismissListener { showCustomTimePicker = false }
                                    show()
                                }
                            }
                        }
                    }
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // ROLLOVER TOGGLE — flip rollover on/off after create
            // ═══════════════════════════════════════════════════════════════
            run {
                val canToggle = onToggleRollover != null &&
                        !task.isCompleted &&
                        !isPastTask &&
                        !task.isRecurrenceTemplate &&
                        task.recurrenceParentId == null &&
                        (task.recurrenceType == null || task.recurrenceType == "rollover") &&
                        task.source == "local"
                if (canToggle) {
                    val isRollover = task.recurrenceType == "rollover"
                    Spacer(modifier = Modifier.height(12.dp))
                    SuggestionChip(
                        onClick = { onToggleRollover?.invoke() },
                        label = {
                            Text(
                                if (isRollover) stringResource(R.string.task_rollover_on_hint)
                                else stringResource(R.string.task_rollover_off_hint),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // HABIT TRACKER
            // ═══════════════════════════════════════════════════════════════
            if (task.isHabit && habitStreakData != null) {
                Spacer(modifier = Modifier.height(16.dp))

                val streakColor = remember(habitStreakData.superStreakCount) {
                    when {
                        habitStreakData.superStreakCount >= 4 -> androidx.compose.ui.graphics.Color(0xFFFF5722)
                        habitStreakData.superStreakCount == 3 -> androidx.compose.ui.graphics.Color(0xFFFF9800)
                        habitStreakData.superStreakCount == 2 -> androidx.compose.ui.graphics.Color(0xFF9C27B0)
                        habitStreakData.superStreakCount == 1 -> androidx.compose.ui.graphics.Color(0xFF2196F3)
                        else -> androidx.compose.ui.graphics.Color(0xFF4CAF50)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = streakColor.copy(alpha = 0.06f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        // Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = streakColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.task_habit_tracker),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                    color = streakColor
                                )
                            }
                            if (habitStreakData.superStreakCount > 0) {
                                Text(
                                    "\uD83D\uDD25\u00D7${habitStreakData.superStreakCount}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = streakColor
                                )
                            }
                        }

                        var currentMonthCal by remember(task.id) {
                            mutableStateOf(java.util.Calendar.getInstance().apply {
                                set(java.util.Calendar.DAY_OF_MONTH, 1)
                            })
                        }
                        val todayStr = remember {
                            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                        }

                        // Swipable Month Selector Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    val prev = (currentMonthCal.clone() as java.util.Calendar).apply {
                                        add(java.util.Calendar.MONTH, -1)
                                    }
                                    currentMonthCal = prev
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.common_previous_month),
                                    tint = streakColor
                                )
                            }

                            val monthYearLabel = remember(currentMonthCal) {
                                LocaleFormats.format(currentMonthCal.time, LocaleFormats.MONTH_YEAR)
                            }
                            Text(
                                text = monthYearLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            IconButton(
                                onClick = {
                                    val next = (currentMonthCal.clone() as java.util.Calendar).apply {
                                        add(java.util.Calendar.MONTH, 1)
                                    }
                                    currentMonthCal = next
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.common_next_month),
                                    tint = streakColor
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Week Days Header
                        val dayLabels = remember { java.time.DayOfWeek.values().map { LocaleFormats.weekdayShort(it) } }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            dayLabels.forEach { label ->
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.weight(1f),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Days of Month Grid
                        val sdf = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US) }
                        val weeks = remember(currentMonthCal, habitStreakData) {
                            val daysInMonth = currentMonthCal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
                            val firstDayOfWeek = (currentMonthCal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
                            
                            val totalDaysList = mutableListOf<String?>()
                            repeat(firstDayOfWeek) {
                                totalDaysList.add(null)
                            }
                            
                            val monthCal = currentMonthCal.clone() as java.util.Calendar
                            for (d in 1..daysInMonth) {
                                monthCal.set(java.util.Calendar.DAY_OF_MONTH, d)
                                totalDaysList.add(sdf.format(monthCal.time))
                            }
                            
                            val remaining = totalDaysList.size % 7
                            if (remaining > 0) {
                                repeat(7 - remaining) {
                                    totalDaysList.add(null)
                                }
                            }
                            
                            totalDaysList.chunked(7)
                        }

                        weeks.forEach { weekDays ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                weekDays.forEach { dateStr ->
                                    if (dateStr == null) {
                                        Spacer(modifier = Modifier.weight(1f).height(28.dp))
                                    } else {
                                        val dayNum = dateStr.substring(8).toInt().toString()
                                        val isToday = dateStr == todayStr
                                        val isFuture = dateStr > todayStr
                                        val completed = habitStreakData.completionHistory[dateStr]

                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(28.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        when {
                                                            completed == true -> streakColor
                                                            completed == false && !isToday && !isFuture -> androidx.compose.ui.graphics.Color(0xFFEF5350)
                                                            isToday -> streakColor.copy(alpha = 0.15f)
                                                            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)
                                                        }
                                                    )
                                                    .then(
                                                        if (isToday) Modifier.border(1.5.dp, streakColor, CircleShape)
                                                        else Modifier
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = dayNum,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                    fontWeight = if (isToday) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
                                                    color = when {
                                                        completed == true -> androidx.compose.ui.graphics.Color.White
                                                        completed == false && !isToday && !isFuture -> androidx.compose.ui.graphics.Color.White
                                                        isToday -> streakColor
                                                        isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Streak progress bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                            ) {
                                repeat(21) { index ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(
                                                if (index < habitStreakData.currentStreak) streakColor
                                                else streakColor.copy(alpha = 0.12f)
                                            )
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "${habitStreakData.currentStreak}/21",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                color = streakColor
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                pluralStringResource(R.plurals.task_habit_current_streak, habitStreakData.currentStreak, habitStreakData.currentStreak),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (habitStreakData.superStreakCount > 0) {
                                Text(
                                    stringResource(R.string.task_habit_super_streaks, "\uD83D\uDD25".repeat(habitStreakData.superStreakCount.coerceAtMost(5)), habitStreakData.superStreakCount),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = streakColor
                                )
                            }
                        }
                    }
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // RECURRENCE & PROGRESS
            // ═══════════════════════════════════════════════════════════════
            if ((task.googleRecurrenceInfo != null && !task.isRecurrenceTemplate) ||
                task.isRecurrenceTemplate || task.recurrenceParentId != null ||
                task.recurrenceType == "rollover") {
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // Recurrence — rich card for local recurring tasks, simple row for Google
                if (task.googleRecurrenceInfo != null && !task.isRecurrenceTemplate) {
                    // Google Calendar recurrence: show as simple row
                    DetailRow(
                        icon = Icons.Default.Repeat,
                        iconColor = MaterialTheme.colorScheme.tertiary
                    ) {
                        Text(
                            text = task.googleRecurrenceInfo!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val isRecurring = task.isRecurrenceTemplate || task.recurrenceParentId != null
                    val isRollover = task.recurrenceType == "rollover"
                    if (isRecurring || isRollover) {
                        TaskStatusAndRecurrenceCard(task = task, startCollapsed = isRollover)
                    }
                }

                // Snooze / Unsnooze section (Material Chips)
                val isSnoozed = task.snoozedUntil != null && task.snoozedUntil > System.currentTimeMillis()
                if (!task.isCompleted && (onSnooze != null || (isSnoozed && onUnsnooze != null))) {
                    Spacer(modifier = Modifier.height(8.dp))
                    if (isSnoozed && onUnsnooze != null) {
                        val snoozedUntilText = remember(task.snoozedUntil) {
                            LocaleFormats.format(task.snoozedUntil!!, LocaleFormats.TIME)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SuggestionChip(
                                onClick = {
                                    onUnsnooze()
                                    onDismiss()
                                },
                                label = { Text(stringResource(R.string.task_snoozed_until, snoozedUntilText)) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = Color(0xFFFFF3E0),
                                    labelColor = Color(0xFFE65100),
                                    iconContentColor = Color(0xFFE65100)
                                ),
                                border = null
                            )
                        }
                    } else if (onSnooze != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.task_snooze_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            listOf(
                                pluralStringResource(R.plurals.task_snooze_hours, 1, 1) to 1 * 60 * 60 * 1000L,
                                pluralStringResource(R.plurals.task_snooze_hours, 4, 4) to 4 * 60 * 60 * 1000L,
                                stringResource(R.string.common_tomorrow) to 24 * 60 * 60 * 1000L
                            ).forEach { (label, duration) ->
                                SuggestionChip(
                                    onClick = {
                                        onSnooze(duration)
                                        onDismiss()
                                    },
                                    label = { Text(label) },
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Default.AccessTime,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // ATTACHMENTS
            // ═══════════════════════════════════════════════════════════════
            if (task.hasAttachments) {
                Spacer(modifier = Modifier.height(16.dp))
                val attachments = parseAttachments(task.attachmentsJson)
                DetailSection(title = stringResource(R.string.task_attachments_count, attachments.size)) {
                    attachments.forEach { attachment ->
                        Surface(
                            onClick = {
                                attachment["fileUrl"]?.let { url ->
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Attachment,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = attachment["title"] ?: stringResource(R.string.task_attachment),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // LINKS (Open in Google)
            // ═══════════════════════════════════════════════════════════════
            if (!task.htmlLink.isNullOrBlank() || !task.webViewLink.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailSection(title = stringResource(R.string.task_open_in)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Google Calendar link
                        if (!task.htmlLink.isNullOrBlank()) {
                            Surface(
                                onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(task.htmlLink)))
                                },
                                shape = RoundedCornerShape(20.dp),
                                color = GoogleBlue.copy(alpha = 0.1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Event,
                                        contentDescription = null,
                                        tint = GoogleBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Google Calendar",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = GoogleBlue
                                    )
                                }
                            }
                        }

                        // Google Tasks link
                        if (!task.webViewLink.isNullOrBlank()) {
                            Surface(
                                onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(task.webViewLink)))
                                },
                                shape = RoundedCornerShape(20.dp),
                                color = GoogleGreen.copy(alpha = 0.1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Assignment,
                                        contentDescription = null,
                                        tint = GoogleGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Google Tasks",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = GoogleGreen
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // METADATA
            // ═══════════════════════════════════════════════════════════════
            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(12.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Completed status
                if (task.isCompleted && task.completedTimestamp != null) {
                    MetadataText(
                        icon = Icons.Default.TaskAlt,
                        text = stringResource(R.string.task_completed_at, formatTimestamp(context, task.completedTimestamp))
                    )
                }

                // Organizer
                task.organizerJson?.let { json ->
                    parseOrganizer(json)?.let { organizer ->
                        val name = organizer["displayName"]?.takeIf { it.isNotBlank() } ?: organizer["email"]
                        if (!name.isNullOrBlank()) {
                            MetadataText(
                                icon = Icons.Default.Person,
                                text = stringResource(R.string.task_organized_by, name)
                            )
                        }
                    }
                }

                // Visibility
                if (!task.visibility.isNullOrBlank() && task.visibility != "default") {
                    MetadataText(
                        icon = when (task.visibility) {
                            "private", "confidential" -> Icons.Default.Lock
                            else -> Icons.Default.Public
                        },
                        text = when (task.visibility) {
                            "public" -> stringResource(R.string.task_visibility_public)
                            "private" -> stringResource(R.string.task_visibility_private)
                            "confidential" -> stringResource(R.string.task_visibility_confidential)
                            else -> task.visibility!!.replaceFirstChar { it.uppercase() }
                        }
                    )
                }

                // Calendar name
                if (!task.calendarName.isNullOrBlank()) {
                    MetadataText(
                        icon = Icons.Default.Event,
                        text = stringResource(R.string.task_from_calendar, task.calendarName.orEmpty())
                    )
                }
            }

            // One banner for free users while the sheet is open, at the end,
            // with 24dp on both sides so it sits well apart from the buttons.
            com.theblankstate.preamble.ads.SheetBannerAd(Modifier.padding(top = 24.dp))

            // ═══════════════════════════════════════════════════════════════
            // ACTIONS (Edit / Delete)
            // ═══════════════════════════════════════════════════════════════
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SpaceMD)
            ) {
                if (!task.isInfoOnly && onEdit != null) {
                    androidx.compose.material3.Button(
                        onClick = { onEdit() },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = MinTouchTarget),
                        shape = RoundedCornerShape(RadiusFull),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(SpaceSM))
                        Text(stringResource(R.string.common_edit), fontWeight = FontWeight.SemiBold)
                    }
                }

                androidx.compose.material3.Button(
                    onClick = { onDelete() },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = MinTouchTarget),
                    shape = RoundedCornerShape(RadiusFull),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(SpaceSM))
                    Text(stringResource(R.string.common_delete), fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(SpaceLG))
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Helper Composables
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun SourceBadge(task: Task) {
    if (!task.isCalendarEvent && !task.isGoogleTask) return

    val (icon, text, color) = when {
        task.isCalendarEvent -> Triple(
            Icons.Default.Event,
            task.calendarName ?: "Google Calendar",
            GoogleBlue
        )
        else -> Triple(
            Icons.AutoMirrored.Filled.Assignment,
            "Google Tasks",
            GoogleGreen
        )
    }

    Surface(
        shape = RoundedCornerShape(RadiusMD),
        color = color.copy(alpha = 0.12f),
        modifier = Modifier.padding(bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = color
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
        }
    }
}

@Composable
private fun LocationMapPreview(
    location: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            // Decorative map-like grid lines
            val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
            val roadColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
            
            androidx.compose.foundation.Canvas(
                modifier = Modifier.fillMaxSize()
            ) {
                // Horizontal lines
                for (i in 0..6) {
                    val y = (size.height / 7) * i
                    drawLine(
                        color = gridColor,
                        start = androidx.compose.ui.geometry.Offset(0f, y),
                        end = androidx.compose.ui.geometry.Offset(size.width, y),
                        strokeWidth = 1f
                    )
                }
                // Vertical lines
                for (i in 0..8) {
                    val x = (size.width / 9) * i
                    drawLine(
                        color = gridColor,
                        start = androidx.compose.ui.geometry.Offset(x, 0f),
                        end = androidx.compose.ui.geometry.Offset(x, size.height),
                        strokeWidth = 1f
                    )
                }
                // Diagonal "road" line
                drawLine(
                    color = roadColor,
                    start = androidx.compose.ui.geometry.Offset(0f, size.height * 0.7f),
                    end = androidx.compose.ui.geometry.Offset(size.width, size.height * 0.3f),
                    strokeWidth = 12f
                )
            }

            // Location pin in center
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Pin shadow
                    Box(
                        modifier = Modifier
                            .size(20.dp, 6.dp)
                            .offset(y = 36.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.2f))
                    )
                    // Pin icon
                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
                        color = GoogleRed,
                        shadowElevation = 4.dp
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp, 48.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                }
            }

            val surfaceColor = MaterialTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                surfaceColor.copy(alpha = 0.9f),
                                surfaceColor
                            )
                        )
                    )
                    .padding(SpaceMD)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = GoogleRed,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(SpaceSM))
                    Text(
                        text = location,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.task_open_in_maps),
                        tint = GoogleBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PriorityChip(priority: Int) {
    val (text, color) = when (priority) {
        3 -> stringResource(R.string.task_priority_high_label) to MaterialTheme.colorScheme.error
        2 -> stringResource(R.string.task_priority_medium_label) to MaterialTheme.colorScheme.secondary
        1 -> stringResource(R.string.task_priority_low_label) to MaterialTheme.colorScheme.tertiary
        else -> return
    }

    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = SpaceMD, vertical = SpaceSM),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Flag,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = color
            )
            Spacer(modifier = Modifier.width(SpaceXS))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
        }
    }
}

@Composable
private fun EventTypeChip(eventType: String) {
    val (text, icon, color) = when (eventType) {
        "holiday" -> Triple(stringResource(R.string.task_event_holiday), Icons.Default.WbSunny, MaterialTheme.colorScheme.secondary)
        "birthday" -> Triple(stringResource(R.string.task_event_birthday), Icons.Default.Cake, MaterialTheme.colorScheme.tertiary)
        "focusTime" -> Triple(stringResource(R.string.task_event_focus_time), Icons.Default.Timer, MaterialTheme.colorScheme.primary)
        "outOfOffice" -> Triple(stringResource(R.string.task_event_out_of_office), Icons.Default.Event, MaterialTheme.colorScheme.error)
        else -> return
    }

    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = SpaceMD, vertical = SpaceSM),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = color
            )
            Spacer(modifier = Modifier.width(SpaceXS))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
        }
    }
}

@Composable
private fun DetailTag(text: String, color: Color) {
    SuggestionChip(
        onClick = { },
        label = {
            Text(
                text = text,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
        },
        shape = CircleShape,
        colors = SuggestionChipDefaults.suggestionChipColors(
            containerColor = color.copy(alpha = 0.12f)
        ),
        border = null
    )
}

@Composable
private fun DetailSection(
    title: String?,
    content: @Composable () -> Unit
) {
    Column {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        content()
    }
}

@Composable
private fun DetailRow(
    icon: ImageVector,
    iconColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = iconColor
        )
        Spacer(modifier = Modifier.width(12.dp))
        content()
    }
}

@Composable
private fun AttendeeChip(attendee: Map<String, Any>) {
    val email = attendee["email"] as? String ?: ""
    val displayName = attendee["displayName"] as? String
    val responseStatus = attendee["responseStatus"] as? String ?: "needsAction"
    val isOrganizer = attendee["organizer"] as? Boolean ?: false

    val statusColor = when (responseStatus) {
        "accepted" -> GoogleGreen
        "declined" -> GoogleRed
        "tentative" -> GoogleYellow
        else -> Color.Gray
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Status indicator
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore("@"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isOrganizer) FontWeight.Bold else FontWeight.Normal
                )
                if (isOrganizer) {
                    Text(
                        text = stringResource(R.string.task_organizer),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun MetadataText(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Helper Functions
// ═══════════════════════════════════════════════════════════════════════════

private fun formatDisplayDate(dateStr: String): String {
    return try {
        val inputFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val date = inputFormat.parse(dateStr)
        date?.let { LocaleFormats.format(it, LocaleFormats.FULL_DATE) } ?: dateStr
    } catch (e: Exception) {
        dateStr
    }
}

private fun formatTimestamp(context: android.content.Context, timestamp: Long): String {
    return try {
        context.getString(
            R.string.task_date_at_time,
            LocaleFormats.format(timestamp, LocaleFormats.DATE),
            LocaleFormats.format(timestamp, LocaleFormats.TIME)
        )
    } catch (e: Exception) {
        ""
    }
}

private fun parseAttendees(json: String?): List<Map<String, Any>> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val type = object : TypeToken<List<Map<String, Any>>>() {}.type
        Gson().fromJson(json, type)
    } catch (e: Exception) {
        emptyList()
    }
}

private fun parseReminders(json: String?): List<Map<String, Any>> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val type = object : TypeToken<List<Map<String, Any>>>() {}.type
        Gson().fromJson(json, type)
    } catch (e: Exception) {
        emptyList()
    }
}

private fun parseAttachments(json: String?): List<Map<String, String>> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val type = object : TypeToken<List<Map<String, String>>>() {}.type
        Gson().fromJson(json, type)
    } catch (e: Exception) {
        emptyList()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Rollover "Stuck Task" Card — visual timeline showing how long task is pending
// ─────────────────────────────────────────────────────────────────────────────

private data class RolloverTier(
    val bgColor: androidx.compose.ui.graphics.Color,
    val accentColor: androidx.compose.ui.graphics.Color,
    val emoji: String,
    val headline: String,
    val subline: String
)

@Composable
private fun TaskStatusAndRecurrenceCard(task: Task, startCollapsed: Boolean = false) {
    var isExpanded by remember(task.id) { mutableStateOf(!startCollapsed) }
    
    val daysRolledOver = remember(task.createdDate, task.isCompleted, task.completedDate) {
        try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val createdDate = sdf.parse(task.createdDate)
            val targetDateStr = task.completedDate ?: sdf.format(Date())
            val targetDate = sdf.parse(targetDateStr)
            if (createdDate != null && targetDate != null && createdDate.before(targetDate)) {
                val diff = targetDate.time - createdDate.time
                (diff / (1000 * 60 * 60 * 24)).toInt()
            } else 0
        } catch (e: Exception) { 0 }
    }

    val isRecurring = task.isRecurrenceTemplate || task.recurrenceParentId != null
    val isRollover = task.recurrenceType == "rollover"

    // Determine Colors & Icons
    val accentColor: Color
    val bgColor: Color
    val icon: ImageVector
    val headline: String
    val subline: String

    if (isRollover) {
        val rolloverColor = when {
            task.isCompleted -> MaterialTheme.colorScheme.tertiary
            daysRolledOver >= 7 -> MaterialTheme.colorScheme.error
            daysRolledOver >= 3 -> Color(0xFFE65100)
            daysRolledOver >= 1 -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.primary
        }
        
        val rolloverBg = when {
            task.isCompleted -> MaterialTheme.colorScheme.tertiaryContainer
            daysRolledOver >= 7 -> MaterialTheme.colorScheme.errorContainer
            daysRolledOver >= 3 -> MaterialTheme.colorScheme.surfaceVariant
            daysRolledOver >= 1 -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primaryContainer
        }

        val rolloverIcon = when {
            task.isCompleted -> Icons.Default.CheckCircle
            daysRolledOver >= 7 -> Icons.Default.LocalFireDepartment
            daysRolledOver >= 3 -> Icons.Default.Warning
            daysRolledOver >= 1 -> Icons.Default.HourglassBottom
            else -> Icons.Default.PushPin
        }

        val rolloverHeadline = when {
            task.isCompleted -> stringResource(R.string.task_rollover_finally_done)
            daysRolledOver >= 7 -> pluralStringResource(R.plurals.task_rollover_on_fire, daysRolledOver, daysRolledOver)
            daysRolledOver >= 3 -> stringResource(R.string.task_rollover_getting_overdue)
            daysRolledOver >= 1 -> stringResource(R.string.task_rollover_moved_from_yesterday)
            else -> stringResource(R.string.task_rollover_active)
        }

        val baseSubline = when {
            task.isCompleted -> if (daysRolledOver > 0) pluralStringResource(R.plurals.task_rollover_completed_after, daysRolledOver, daysRolledOver) else stringResource(R.string.task_rollover_completed_today)
            daysRolledOver >= 7 -> stringResource(R.string.task_rollover_waiting_since, formatDaysAgoDate(task.createdDate))
            daysRolledOver >= 3 -> pluralStringResource(R.plurals.task_rollover_carrying_over, daysRolledOver, daysRolledOver)
            daysRolledOver >= 1 -> pluralStringResource(R.plurals.task_rollover_rolled_over_ago, daysRolledOver, daysRolledOver)
            else -> stringResource(R.string.task_rollover_created_today)
        }

        accentColor = rolloverColor
        bgColor = rolloverBg
        icon = rolloverIcon
        headline = rolloverHeadline
        
        subline = baseSubline
    } else {
        // Just recurring
        accentColor = when (task.recurrenceType) {
            "daily" -> Color(0xFF7C3AED)
            "weekly" -> Color(0xFF0891B2)
            "monthly" -> Color(0xFF059669)
            "yearly" -> Color(0xFFD97706)
            else -> Color(0xFF6366F1)
        }
        bgColor = accentColor.copy(alpha = 0.08f)
        icon = Icons.Default.EventRepeat
        headline = stringResource(R.string.task_recurring_task)
        subline = formatRecurrencePattern(LocalContext.current, task.recurrenceType, task.recurrenceInterval, task.recurrenceDays)
    }

    val sdf = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val displaySdf = remember { SimpleDateFormat(LocaleFormats.pattern(LocaleFormats.DATE), Locale.getDefault()) }

    // Progress for recurring end dates
    val progressData = remember(task.createdDate, task.recurrenceEndDate) {
        try {
            val start = sdf.parse(task.createdDate) ?: return@remember null
            val today = sdf.parse(sdf.format(Date())) ?: return@remember null
            val end = task.recurrenceEndDate?.let { sdf.parse(it) }
            val elapsed = ((today.time - start.time) / 86_400_000L).toInt().coerceAtLeast(0)
            if (end != null && end.after(start)) {
                val total = ((end.time - start.time) / 86_400_000L).toInt()
                Triple(elapsed, total, (elapsed.toFloat() / total).coerceIn(0f, 1f))
            } else {
                Triple(elapsed, -1, -1f)
            }
        } catch (_: Exception) { null }
    }

    val startText = remember(task.createdDate) {
        try { displaySdf.format(sdf.parse(task.createdDate)!!) } catch (_: Exception) { task.createdDate }
    }
    val endText = remember(task.recurrenceEndDate) {
        task.recurrenceEndDate?.let {
            try { displaySdf.format(sdf.parse(it)!!) } catch (_: Exception) { it }
        }
    }

    // Animated progress variables
    var targetProgressRecurrence by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(progressData) {
        targetProgressRecurrence = progressData?.third?.coerceAtLeast(0f) ?: 0f
    }
    val animatedProgressRecurrence by animateFloatAsState(
        targetValue = targetProgressRecurrence,
        animationSpec = tween(durationMillis = 800),
        label = "recurrenceProgress"
    )

    val rawProgressRollover = if (daysRolledOver > 0) {
        val scaleMax = daysRolledOver.coerceAtLeast(14)
        daysRolledOver.toFloat() / scaleMax
    } else 0f
    var targetProgressRollover by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(daysRolledOver) { targetProgressRollover = rawProgressRollover }
    val animatedProgressRollover by animateFloatAsState(
        targetValue = targetProgressRollover,
        animationSpec = tween(durationMillis = 700),
        label = "rolloverProgress"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row: Status icon + title info + expand/collapse button (if recurring)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentColor.copy(alpha = 0.15f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                    Text(
                        text = subline,
                        style = MaterialTheme.typography.bodySmall,
                        color = accentColor.copy(alpha = 0.75f)
                    )
                }
                if (isRecurring) {
                    IconButton(
                        onClick = { isExpanded = !isExpanded },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.task_toggle_expand),
                            tint = accentColor
                        )
                    }
                }
            }

            // Pending Rollover progress bar (always visible if rollover and pending)
            if (isRollover && daysRolledOver >= 1) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.HourglassBottom,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.task_pending_duration),
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor.copy(alpha = 0.7f)
                        )
                    }
                    Text(
                        text = pluralStringResource(R.plurals.task_days_count, daysRolledOver, daysRolledOver),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                    val segmentCount = 14
                    val gap = 3.dp.toPx()
                    val segW = (size.width - gap * (segmentCount - 1)) / segmentCount
                    val filledSegs = (segmentCount * animatedProgressRollover).toInt()
                    for (i in 0 until segmentCount) {
                        val x = i * (segW + gap)
                        drawRoundRect(
                            color = if (i < filledSegs) accentColor else accentColor.copy(alpha = 0.15f),
                            topLeft = androidx.compose.ui.geometry.Offset(x, 0f),
                            size = androidx.compose.ui.geometry.Size(segW, size.height),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.task_day_number, 1),
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor.copy(alpha = 0.45f)
                    )
                    Text(
                        text = if (task.isCompleted) stringResource(R.string.task_status_completed) else stringResource(R.string.common_today),
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Expanded details for recurrence
            if (isRecurring) {
                AnimatedVisibility(visible = isExpanded) {
                    Column {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = accentColor.copy(alpha = 0.15f))
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        // Recurrence pattern description
                        if (isRollover) {
                            Text(
                                text = stringResource(R.string.task_schedule, formatRecurrencePattern(LocalContext.current, task.recurrenceType, task.recurrenceInterval, task.recurrenceDays)),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = accentColor
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Start date pill
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = accentColor.copy(alpha = 0.12f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DateRange,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        Text(
                                            text = stringResource(R.string.task_started),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accentColor.copy(alpha = 0.7f)
                                        )
                                        Text(
                                            text = startText,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = accentColor
                                        )
                                    }
                                }
                            }
                            // End date pill
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (endText != null) accentColor.copy(alpha = 0.12f)
                                        else Color(0xFF10B981).copy(alpha = 0.12f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (endText != null) Icons.Default.Event else Icons.Default.Repeat,
                                        contentDescription = null,
                                        tint = if (endText != null) accentColor else Color(0xFF10B981),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        Text(
                                            text = if (endText != null) stringResource(R.string.task_ends) else stringResource(R.string.task_status),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (endText != null) accentColor.copy(alpha = 0.7f)
                                                    else Color(0xFF10B981).copy(alpha = 0.7f)
                                        )
                                        Text(
                                            text = endText ?: stringResource(R.string.task_ongoing),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (endText != null) accentColor else Color(0xFF10B981)
                                        )
                                    }
                                }
                            }
                        }

                        // Progress Bar (if end date exists)
                        if (progressData != null && progressData.third >= 0f) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.task_progress),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentColor.copy(alpha = 0.7f)
                                )
                                Text(
                                    text = pluralStringResource(R.plurals.task_recurrence_progress, progressData.second, (animatedProgressRecurrence * 100).toInt(), progressData.first, progressData.second),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accentColor
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                                val segmentCount = 20
                                val gap = 3.dp.toPx()
                                val segW = (size.width - gap * (segmentCount - 1)) / segmentCount
                                val filledSegs = (segmentCount * animatedProgressRecurrence).toInt()
                                for (i in 0 until segmentCount) {
                                    val x = i * (segW + gap)
                                    drawRoundRect(
                                        color = if (i < filledSegs) accentColor else accentColor.copy(alpha = 0.15f),
                                        topLeft = androidx.compose.ui.geometry.Offset(x, 0f),
                                        size = androidx.compose.ui.geometry.Size(segW, size.height),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                                    )
                                }
                            }
                        } else if (progressData != null) {
                            // No end date — show elapsed days counter
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (progressData.first == 0) stringResource(R.string.task_started_today)
                                           else pluralStringResource(R.plurals.task_running_for_days, progressData.first, progressData.first),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accentColor,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDaysAgoDate(dateStr: String): String {
    return try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        LocaleFormats.format(sdf.parse(dateStr)!!, LocaleFormats.MONTH_DAY)
    } catch (_: Exception) { dateStr }
}

private fun parseOrganizer(json: String?): Map<String, String>? {
    if (json.isNullOrBlank()) return null
    return try {
        val type = object : com.google.gson.reflect.TypeToken<Map<String, String>>() {}.type
        com.google.gson.Gson().fromJson(json, type)
    } catch (e: Exception) {
        null
    }
}

private fun formatRecurrencePattern(
    context: android.content.Context,
    recurrenceType: String?,
    interval: Int?,
    days: String?
): String {
    val n = interval ?: 1
    val res = context.resources
    return when (recurrenceType) {
        "daily" -> if (n == 1) context.getString(R.string.task_repeat_daily) else res.getQuantityString(R.plurals.task_repeat_every_days, n, n)
        "weekly" -> {
            val dayNames = days?.split(",")?.mapNotNull { d ->
                when (d.trim()) {
                    "2" -> java.time.DayOfWeek.MONDAY; "3" -> java.time.DayOfWeek.TUESDAY; "4" -> java.time.DayOfWeek.WEDNESDAY
                    "5" -> java.time.DayOfWeek.THURSDAY; "6" -> java.time.DayOfWeek.FRIDAY; "7" -> java.time.DayOfWeek.SATURDAY; "1" -> java.time.DayOfWeek.SUNDAY
                    else -> null
                }?.let { LocaleFormats.weekdayShort(it) }
            }
            if (dayNames.isNullOrEmpty()) {
                if (n == 1) context.getString(R.string.task_repeat_weekly) else res.getQuantityString(R.plurals.task_repeat_every_weeks, n, n)
            } else {
                val dayStr = dayNames.joinToString(", ")
                if (n == 1) context.getString(R.string.task_repeat_weekly_on, dayStr) else res.getQuantityString(R.plurals.task_repeat_every_weeks_on, n, n, dayStr)
            }
        }
        "monthly" -> if (n == 1) context.getString(R.string.task_repeat_monthly) else res.getQuantityString(R.plurals.task_repeat_every_months, n, n)
        "yearly" -> if (n == 1) context.getString(R.string.task_repeat_yearly) else res.getQuantityString(R.plurals.task_repeat_every_years, n, n)
        "custom" -> if (n == 1) context.getString(R.string.task_repeat_custom) else res.getQuantityString(R.plurals.task_repeat_every_days_custom, n, n)
        else -> context.getString(R.string.task_repeat_generic)
    }
}

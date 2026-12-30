package com.theblankstate.preamble.ui.components

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.theblankstate.preamble.data.PredefinedTags
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.theblankstate.preamble.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.sp
import com.theblankstate.preamble.data.TaskInputValidator
import com.theblankstate.preamble.collab.Recipient
import com.theblankstate.preamble.collab.RecipientResolution
import com.theblankstate.preamble.repository.Circle
import com.theblankstate.preamble.repository.Friend
import com.google.firebase.auth.FirebaseAuth
import androidx.compose.foundation.lazy.LazyRow
import com.theblankstate.preamble.util.EventIconHelper
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.filled.EventNote
import com.theblankstate.preamble.ai.AiChatViewModel
import com.theblankstate.preamble.sync.GoogleCalendarManager
import com.theblankstate.preamble.sync.GoogleTasksManager
import com.theblankstate.preamble.util.NaturalDateParser
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.sin
import kotlinx.coroutines.launch
import androidx.compose.ui.res.pluralStringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTaskSheet(
    onDismiss: () -> Unit,
    onAddTask: (title: String, date: String?, deadlineTime: String?, syncToGoogle: Boolean, syncToCalendar: Boolean, priority: Int, description: String?, tags: String?, subtasks: List<String>, isHabit: Boolean, isEvent: Boolean, eventIcon: String?, eventColor: String?, assignedToFriends: List<Friend>) -> Unit,
    onAddRecurringTask: ((title: String, date: String?, deadlineTime: String?, priority: Int, description: String?, recurrenceType: String, recurrenceInterval: Int, recurrenceDays: String?, recurrenceEndDate: String?, syncToCalendar: Boolean, tags: String?, subtasks: List<String>, isHabit: Boolean, isEvent: Boolean, eventIcon: String?, eventColor: String?) -> Unit)? = null,
    aiChatViewModel: AiChatViewModel? = null,
    onAddTaskPendingParse: ((rawText: String, date: String?, deadlineTime: String?, syncToGoogle: Boolean, syncToCalendar: Boolean, priority: Int, description: String?, tags: String?, subtasks: List<String>, isHabit: Boolean, isEvent: Boolean, eventIcon: String?, eventColor: String?, recurrenceType: String?, recurrenceInterval: Int, recurrenceDays: String?, recurrenceEndDate: String?, userOverrides: String, assignedToFriends: List<Friend>) -> Unit)? = null,
    friends: List<Friend> = emptyList(),
    circles: List<Circle> = emptyList(),
    initiallySelectedRecipients: List<Recipient> = emptyList(),
    isRecipientSelectionLocked: Boolean = false
) {
    val context = LocalContext.current
    // Haptic feedback support
    val hapticEnabled = remember {
        context.getSharedPreferences("preamble_prefs", android.content.Context.MODE_PRIVATE)
            .getBoolean("haptic_feedback_enabled", true)
    }
    val vibrator = remember {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
        }
    }
    var taskTitle by remember { mutableStateOf("") }
    var taskDescription by remember { mutableStateOf("") }
    var newSubtasks by remember { mutableStateOf(listOf<String>()) }
    var pendingSubtaskTitle by remember { mutableStateOf("") }
    var selectedRecipients by remember { mutableStateOf<List<Recipient>>(initiallySelectedRecipients) }
    var showRecipientPicker by remember { mutableStateOf(false) }
    // Sender uid is always excluded from the Resolved_Assignee_Set (Req 28.5).
    val senderUid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val circlesById = remember(circles) { circles.associateBy { it.id } }

    // Live Resolved_Assignee_Set for the confirmed selection: dedupe + sender-exclusion applied
    // once by the pure resolver (Req 28.2-28.5). Used for the summary count and materialization.
    val resolvedAssignment = remember(selectedRecipients, senderUid) {
        val friendUids = selectedRecipients
            .filterIsInstance<Recipient.FriendRecipient>()
            .map { it.friend.uid }
        val circleMemberUids = selectedRecipients
            .filterIsInstance<Recipient.CircleRecipient>()
            .map { it.circle.memberUids }
        RecipientResolution.resolve(friendUids, circleMemberUids, senderUid)
    }
    // Materialize the Resolved_Assignee_Set into the List<Friend> handed to the unchanged
    // assignment path: FriendRecipients contribute their Friend; CircleRecipients contribute a
    // Friend per member (from Circle.members uid/name), all filtered to exactly the resolver's
    // uid set so dedupe + sender-exclusion apply once (Req 28.6, 28.7).
    val resolvedAssignedFriends: List<Friend> = remember(selectedRecipients, resolvedAssignment, circlesById) {
        val candidates = LinkedHashMap<String, Friend>()
        selectedRecipients.filterIsInstance<Recipient.FriendRecipient>().forEach { fr ->
            candidates.putIfAbsent(
                fr.friend.uid,
                Friend(
                    uid = fr.friend.uid,
                    name = fr.friend.name,
                    preambleId = fr.friend.preambleId,
                    photoUrl = fr.friend.photoUrl
                )
            )
        }
        selectedRecipients.filterIsInstance<Recipient.CircleRecipient>().forEach { cr ->
            circlesById[cr.circle.id]?.members?.forEach { member ->
                candidates.putIfAbsent(member.uid, Friend(uid = member.uid, name = member.name))
            }
        }
        resolvedAssignment.assigneeUids.map { uid -> candidates[uid] ?: Friend(uid = uid) }
    }
    val selectedFriendRecipients = selectedRecipients.filterIsInstance<Recipient.FriendRecipient>()
    val selectedCircleRecipients = selectedRecipients.filterIsInstance<Recipient.CircleRecipient>()
    var selectedTime by remember { mutableStateOf<String?>(null) }
    var selectedDate by remember { mutableStateOf<String?>(null) }
    var selectedPriority by remember { mutableStateOf(0) }
    var selectedTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var syncToGoogle by remember { mutableStateOf(false) }
    var syncToCalendar by remember { mutableStateOf(false) }
    var recurrenceType by remember { mutableStateOf<String?>("rollover") }
    var recurrenceInterval by remember { mutableStateOf(1) }
    var recurrenceDays by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var recurrenceEndDate by remember { mutableStateOf<String?>(null) }
    var isHabit by remember { mutableStateOf(false) }
    var isEvent by remember { mutableStateOf(false) }
    var eventIcon by remember { mutableStateOf<String?>(null) }
    var eventColor by remember { mutableStateOf<String?>(null) }
    var showEventDialog by remember { mutableStateOf(false) }
    val premium by com.theblankstate.preamble.billing.PremiumState.snapshot.collectAsState()
    val googleLinked = GoogleTasksManager.isLinked.collectAsState().value && premium.isPro
    val calendarLinked = GoogleCalendarManager.isLinked.collectAsState().value && premium.isPro
    // A free user can never link Google, so these two toggles never appeared at
    // all and the gate was invisible. Show them locked instead. When the user is
    // Premium and simply has not linked, they stay hidden: that is a linking
    // problem, not a paywall.
    val syncLockedByPlan = !premium.isPro
    var showSyncPaywall by remember { mutableStateOf(false) }
    var syncPaywallReason by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(googleLinked, calendarLinked) {
        if (!googleLinked) syncToGoogle = false
        if (!calendarLinked) syncToCalendar = false
    }
    var isListening by remember { mutableStateOf(false) }
    var wantsToListen by remember { mutableStateOf(false) }
    var showScheduleSheet by remember { mutableStateOf(false) }
    var showRepeatSheet by remember { mutableStateOf(false) }
    var showDescription by remember { mutableStateOf(false) }
    var showTagsDialog by remember { mutableStateOf(false) }
    var showPriorityDialog by remember { mutableStateOf(false) }
    var showTaskTypeInfo by remember { mutableStateOf(false) }
    var showTaskOptionsInfo by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isKeyboardVisible = WindowInsets.ime.getBottom(density) > 0
    var isExpandingByEventClick by remember { mutableStateOf(false) }

    LaunchedEffect(isKeyboardVisible) {
        if (!isKeyboardVisible && !isExpandingByEventClick) {
            sheetState.partialExpand()
        }
    }
    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val isToday = selectedDate == null || selectedDate == todayStr

    // Auto-clear rollover when user picks a non-today date
    LaunchedEffect(isToday) {
        if (!isToday && recurrenceType == "rollover") {
            recurrenceType = null
        }
    }

    // ── AI live-format (controls sheet fields as user types) ──
    val aiControlEnabled = remember {
        context.getSharedPreferences("preamble_prefs", android.content.Context.MODE_PRIVATE)
            .getBoolean("ai_control_task_sheet", true)
    }
    var isAiParsing by remember { mutableStateOf(false) }
    var aiLastParsed by remember { mutableStateOf("") }
    var aiParsedTitle by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(taskTitle) {
        if (!aiControlEnabled) return@LaunchedEffect
        if (aiChatViewModel == null || !aiChatViewModel.isConfigured()) return@LaunchedEffect
        if (isListening || wantsToListen) return@LaunchedEffect
        val input = taskTitle.trim()
        if (input.length < 8) return@LaunchedEffect
        if (input == aiLastParsed) return@LaunchedEffect
        kotlinx.coroutines.delay(700)
        if (taskTitle.trim() != input) return@LaunchedEffect  // user kept typing
        aiParsedTitle = null  // Clear old preview while re-parsing
        isAiParsing = true
        val result = aiChatViewModel.parseTaskPreview(input)
        isAiParsing = false
        if (result != null) {
            val newTitle = result["title"]?.takeIf { it.isNotBlank() } ?: input
            aiLastParsed = input
            // Problem 1 fix: Don't overwrite taskTitle. Show parsed title as preview instead.
            aiParsedTitle = newTitle
            if (selectedTime == null) result["deadline_time"]?.takeIf { it.isNotBlank() }?.let { selectedTime = it }
            if (selectedDate == null) result["date"]?.takeIf { it.isNotBlank() }?.let { selectedDate = it }
            if (selectedPriority == 0) result["priority"]?.toIntOrNull()?.let { selectedPriority = it }
            if (selectedTags.isEmpty()) result["tags"]?.takeIf { it.isNotBlank() }?.let { raw ->
                selectedTags = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
            }
            if (taskDescription.isBlank()) result["description"]?.takeIf { it.isNotBlank() }?.let { taskDescription = it }
            if (newSubtasks.isEmpty()) {
                val aiSubtasks = com.theblankstate.preamble.ai.TaskTools.parseSubtasks(result["subtasks"])
                if (aiSubtasks.isNotEmpty()) newSubtasks = aiSubtasks
            }
            val aiRecurrence = result["recurrence"]?.takeIf { it.isNotBlank() }
            if (aiRecurrence != null) {
                recurrenceType = aiRecurrence
            } else if (recurrenceType == null || recurrenceType == "rollover") {
                when (result["rollover"]?.lowercase()) {
                    "true", "yes", "1" -> recurrenceType = "rollover"
                    "false", "no", "0" -> recurrenceType = null
                    else -> {}
                }
            }

            val aiRecurrenceInterval = result["recurrence_interval"]?.toIntOrNull()
            if (aiRecurrenceInterval != null) {
                recurrenceInterval = aiRecurrenceInterval
            }
            val aiRecurrenceDays = result["recurrence_days"]?.takeIf { it.isNotBlank() }
            if (aiRecurrenceDays != null) {
                recurrenceDays = aiRecurrenceDays.split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .toSet()
            }

            val aiIsHabit = result["is_habit"]?.lowercase()?.let { it == "true" || it == "1" } ?: false
            val aiIsEvent = result["is_event"]?.lowercase()?.let { it == "true" || it == "1" } ?: false
            val aiEventIcon = result["event_icon"]?.takeIf { it.isNotBlank() }
            val aiEventColor = result["event_color"]?.takeIf { it.isNotBlank() }

            if (!isHabit && aiIsHabit) {
                isHabit = true
                isEvent = false
                if (recurrenceType !in listOf("daily", "weekly", "monthly", "yearly")) {
                    recurrenceType = "daily"
                }
            }
            if (!isEvent && aiIsEvent) {
                isEvent = true
                isHabit = false
                if (eventIcon.isNullOrBlank()) eventIcon = aiEventIcon
                if (eventColor.isNullOrBlank()) eventColor = aiEventColor
            }
        } else {
            aiLastParsed = input
        }
    }
    val focusRequester = remember { FocusRequester() }

    // Lazily create SpeechRecognizer only when user taps mic (saves ~3-5MB)
    var speechRecognizerRef by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun getOrCreateRecognizer(): SpeechRecognizer {
        return speechRecognizerRef ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            speechRecognizerRef = it
        }
    }

    fun createSpeechIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
        }
    }

    val recognizerListener = remember {
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isListening = false
                wantsToListen = false
            }
            override fun onError(error: Int) {
                isListening = false
                wantsToListen = false
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    // Use AI to parse date/time from voice input if configured
                    if (aiChatViewModel != null && aiChatViewModel.isConfigured()) {
                        aiChatViewModel.processTaskInput(spoken) { handled ->
                            if (handled) {
                                // AI parsed and added the task — close sheet
                                onDismiss()
                            } else {
                                // AI didn't parse — fill text field for manual add
                                taskTitle = spoken
                            }
                        }
                    } else {
                        taskTitle = spoken
                    }
                }
                isListening = false
                wantsToListen = false
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    taskTitle = matches[0]
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            speechRecognizerRef?.destroy()
            speechRecognizerRef = null
        }
    }

    val saveTask = {
        if (taskTitle.isNotBlank()) {
            val finalSubtasks = newSubtasks.toMutableList()
            if (pendingSubtaskTitle.isNotBlank()) {
                finalSubtasks.add(pendingSubtaskTitle.trim())
            }
            
            val desc = taskDescription.trim().ifBlank { null }
            // Problem 1: Use AI parsed title if available, otherwise raw input
            val finalTitle = (aiParsedTitle ?: taskTitle.trim()).trim()

            // Problem 2: If AI is still parsing and user saves early, use async path
            if (isAiParsing && aiParsedTitle == null && onAddTaskPendingParse != null) {
                // Calculate which fields the user explicitly set (protect from async AI overwrite)
                val overrides = mutableListOf<String>()
                if (selectedPriority != 0) overrides.add("priority")
                if (selectedDate != null) overrides.add("date")
                if (selectedTime != null) overrides.add("time")
                if (selectedTags.isNotEmpty()) overrides.add("tags")
                if (desc != null) overrides.add("description")
                if (finalSubtasks.isNotEmpty()) overrides.add("subtasks")
                val daysStr = if (recurrenceDays.isNotEmpty()) recurrenceDays.sorted().joinToString(",") else null
                onAddTaskPendingParse(
                    taskTitle.trim(),
                    selectedDate,
                    selectedTime,
                    syncToGoogle,
                    syncToCalendar,
                    selectedPriority,
                    desc,
                    if (selectedTags.isNotEmpty()) selectedTags.joinToString(",") else null,
                    finalSubtasks,
                    isHabit,
                    isEvent,
                    eventIcon,
                    eventColor,
                    recurrenceType,
                    recurrenceInterval,
                    daysStr,
                    recurrenceEndDate,
                    overrides.joinToString(","),
                    resolvedAssignedFriends
                )
            } else if (recurrenceType != null && onAddRecurringTask != null) {
                val daysStr = if (recurrenceDays.isNotEmpty()) recurrenceDays.sorted().joinToString(",") else null
                onAddRecurringTask(
                    finalTitle,
                    selectedDate,
                    selectedTime,
                    selectedPriority,
                    desc,
                    recurrenceType!!,
                    recurrenceInterval,
                    daysStr,
                    recurrenceEndDate,
                    syncToCalendar,
                    if (selectedTags.isNotEmpty()) selectedTags.joinToString(",") else null,
                    finalSubtasks,
                    isHabit,
                    isEvent,
                    eventIcon,
                    eventColor
                )
            } else {
                onAddTask(
                    finalTitle,
                    selectedDate,
                    selectedTime,
                    syncToGoogle,
                    syncToCalendar,
                    selectedPriority,
                    desc,
                    if (selectedTags.isNotEmpty()) selectedTags.joinToString(",") else null,
                    finalSubtasks,
                    isHabit,
                    isEvent,
                    eventIcon,
                    eventColor,
                    resolvedAssignedFriends
                )
            }
            // Haptic + toast confirmation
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
            android.widget.Toast.makeText(context, context.getString(R.string.task_added_toast), android.widget.Toast.LENGTH_SHORT).show()
        }
    }



    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            val placeholders = listOf(
                stringResource(R.string.task_add_hint_1),
                stringResource(R.string.task_add_hint_2),
                stringResource(R.string.task_add_hint_3),
                stringResource(R.string.task_add_hint_4)
            )
            var currentPlaceholderIndex by remember { mutableStateOf(0) }
            
            LaunchedEffect(Unit) {
                while(true) {
                    kotlinx.coroutines.delay(3500)
                    currentPlaceholderIndex = (currentPlaceholderIndex + 1) % placeholders.size
                }
            }
            
            // Selected info chips hoisted to the top
            Box(modifier = Modifier.fillMaxWidth().animateContentSize()) {
                if (selectedDate != null || selectedTime != null || (recurrenceType != null && recurrenceType != "rollover") || selectedTags.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp)
                    ) {
                        if (selectedDate != null) {
                            SuggestionChip(
                                onClick = { showScheduleSheet = true },
                                label = { Text(selectedDate!!, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        if (selectedTime != null) {
                            SuggestionChip(
                                onClick = { showScheduleSheet = true },
                                label = { Text(selectedTime!!, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        if (recurrenceType != null && recurrenceType != "rollover") {
                            SuggestionChip(
                                onClick = { showRepeatSheet = true },
                                label = { Text(recurrenceTypeLabel(recurrenceType), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        if (selectedTags.isNotEmpty()) {
                            SuggestionChip(
                                onClick = { showTagsDialog = true },
                                label = { Text(if (selectedTags.size == 1) PredefinedTags.displayName(selectedTags.first()) else pluralStringResource(R.plurals.task_tags_count, selectedTags.size, selectedTags.size), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            // AI status: "Thinking…" while parsing, or parsed title preview when done
            AnimatedVisibility(
                visible = isAiParsing || aiParsedTitle != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isAiParsing) {
                        NotationIcon(
                            type = "half_dotted",
                            size = 12.dp,
                            color = MaterialTheme.colorScheme.primary,
                            spinning = true
                        )
                        Text(
                            stringResource(R.string.task_ai_thinking),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (aiParsedTitle != null) {
                        Text(
                            "✨",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            aiParsedTitle!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Notation icon showing current task type
                val currentNotationType = when {
                    recurrenceType == "rollover" -> "half_dotted"
                    recurrenceType != null && recurrenceType != "rollover" -> "fully_dotted"
                    else -> "solid"
                }
                NotationIcon(
                    type = currentNotationType,
                    size = 22.dp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp),
                    spinning = isAiParsing
                )

                TextField(
                    value = taskTitle,
                    onValueChange = {
                        if (it.length <= TaskInputValidator.TITLE_MAX_LENGTH) {
                            taskTitle = it
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    placeholder = { 
                        androidx.compose.animation.AnimatedContent(
                            targetState = currentPlaceholderIndex,
                            transitionSpec = {
                                (fadeIn(animationSpec = tween(500)) + slideInVertically(animationSpec = tween(500)) { height -> height }) togetherWith
                                (fadeOut(animationSpec = tween(500)) + slideOutVertically(animationSpec = tween(500)) { height -> -height })
                            },
                            label = "placeholderAnim"
                        ) { targetIndex ->
                            Text(
                                text = placeholders[targetIndex],
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                maxLines = 1
                            )
                        }
                    },
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        cursorColor = MaterialTheme.colorScheme.primary
                    ),
                    textStyle = MaterialTheme.typography.titleLarge,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { saveTask() })
                )
                Spacer(modifier = Modifier.width(8.dp))
                FloatingActionButton(
                    onClick = {
                        if (isListening || wantsToListen) {
                            wantsToListen = false
                            speechRecognizerRef?.stopListening()
                            isListening = false
                        } else {
                            wantsToListen = true
                            val recognizer = getOrCreateRecognizer()
                            recognizer.setRecognitionListener(recognizerListener)
                            recognizer.startListening(createSpeechIntent())
                            isListening = true
                        }
                    },
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    containerColor = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (isListening) stringResource(R.string.home_voice_stop) else stringResource(R.string.home_voice_input)
                    )
                }
            }

            // Wave animation while listening (smooth Preamble spring animation)
            AnimatedVisibility(
                visible = isListening,
                enter = fadeIn() + expandVertically() + slideInVertically(),
                exit = fadeOut() + shrinkVertically() + slideOutVertically()
            ) {
                WaveAnimation(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Confirmed recipient selection summary — distinguishes selected Friends from
            // selected Circles and shows the live resolved assignee count (Req 30.8).
            AnimatedVisibility(visible = selectedRecipients.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedFriendRecipients.isNotEmpty()) {
                        SuggestionChip(
                            onClick = { if (!isRecipientSelectionLocked) showRecipientPicker = true },
                            label = {
                                Text(
                                    if (selectedFriendRecipients.size == 1)
                                        selectedFriendRecipients.first().friend.name
                                    else pluralStringResource(R.plurals.task_friends_count, selectedFriendRecipients.size, selectedFriendRecipients.size),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            icon = {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    if (selectedCircleRecipients.isNotEmpty()) {
                        SuggestionChip(
                            onClick = { if (!isRecipientSelectionLocked) showRecipientPicker = true },
                            label = {
                                Text(
                                    if (selectedCircleRecipients.size == 1)
                                        selectedCircleRecipients.first().circle.name
                                    else pluralStringResource(R.plurals.task_circles_count, selectedCircleRecipients.size, selectedCircleRecipients.size),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            icon = {
                                Icon(
                                    Icons.Default.Group,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    val resolvedCount = resolvedAssignment.size
                    Text(
                        text = pluralStringResource(R.plurals.task_assignees_count_lower, resolvedCount, resolvedCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (resolvedAssignment.withinLimit)
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error
                    )
                }
            }

            // NLP date/time suggestion chips
            val parsedDateTime = remember(taskTitle) { NaturalDateParser.parse(taskTitle) }
            AnimatedVisibility(visible = parsedDateTime != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (parsedDateTime?.date != null) {
                        SuggestionChip(
                            onClick = {
                                selectedDate = parsedDateTime.date
                            },
                            label = { Text(parsedDateTime.date, style = MaterialTheme.typography.labelSmall) },
                            icon = { Icon(Icons.Default.DateRange, null, Modifier.size(16.dp)) }
                        )
                    }
                    if (parsedDateTime?.time != null) {
                        SuggestionChip(
                            onClick = {
                                selectedTime = parsedDateTime.time
                            },
                            label = { Text(parsedDateTime.time, style = MaterialTheme.typography.labelSmall) },
                            icon = { Icon(Icons.Default.AccessTime, null, Modifier.size(16.dp)) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Task type notation selector row
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Normal (one-day) task notation
                val isNormal = recurrenceType == null
                val isRollover = recurrenceType == "rollover"
                val isRecurring = recurrenceType != null && recurrenceType != "rollover"
                val primaryCol = MaterialTheme.colorScheme.primary
                val mutedCol = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                val surfVariant = MaterialTheme.colorScheme.surfaceVariant

                // One-Day Task button
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            recurrenceType = null
                            isHabit = false
                        }
                        .then(
                            if (isNormal) Modifier.background(surfVariant, CircleShape).padding(horizontal = 12.dp)
                            else Modifier.padding(horizontal = 12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NotationIcon(type = "solid", size = 14.dp, color = if (isNormal) primaryCol else mutedCol)
                        Text(
                            stringResource(R.string.task_type_one_day),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isNormal) primaryCol else mutedCol
                        )
                    }
                }

                // Rollover (Active) button — only for today
                if (isToday) {
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                recurrenceType = "rollover"
                                isHabit = false
                            }
                            .then(
                                if (isRollover) Modifier.background(surfVariant, CircleShape).padding(horizontal = 12.dp)
                                else Modifier.padding(horizontal = 12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NotationIcon(type = "half_dotted", size = 14.dp, color = if (isRollover) primaryCol else mutedCol)
                            Text(
                                stringResource(R.string.task_type_active),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isRollover) primaryCol else mutedCol
                            )
                        }
                    }
                }

                // Recurring button
                if (onAddRecurringTask != null) {
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (isRecurring) {
                                    // Toggle off recurrence
                                    recurrenceType = if (isToday) "rollover" else null
                                    recurrenceInterval = 1
                                    recurrenceDays = emptySet()
                                    recurrenceEndDate = null
                                    isHabit = false
                                } else {
                                    showRepeatSheet = true
                                }
                            }
                            .then(
                                if (isRecurring) Modifier.background(surfVariant, CircleShape).padding(horizontal = 12.dp)
                                else Modifier.padding(horizontal = 12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NotationIcon(type = "fully_dotted", size = 14.dp, color = if (isRecurring) primaryCol else mutedCol)
                            Text(
                                stringResource(R.string.task_repeat),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isRecurring) primaryCol else mutedCol
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // Info button
                IconButton(onClick = { showTaskTypeInfo = true }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = stringResource(R.string.task_type_info),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Track whether extended action items are expanded
            var isActionListExpanded by remember { mutableStateOf(false) }

            // Auto-expand if non-default fields are set or filled by AI
            LaunchedEffect(aiParsedTitle, taskDescription, selectedRecipients, syncToCalendar) {
                if (taskDescription.isNotBlank() || selectedRecipients.isNotEmpty() || syncToCalendar) {
                    isActionListExpanded = true
                }
            }

            // Action Chips Container with Pinned Arrow Toggle on the Right Edge of Screen
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Scrollable Chips Row (items flow horizontally through this container)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessLow
                            )
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // 1. Schedule (Clock) Chip - Date & Time (Primary, Always Visible)
                    val hasSchedule = selectedTime != null || selectedDate != null
                    val scheduleInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (hasSchedule) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent
                            )
                            .clickable(
                                interactionSource = scheduleInteraction,
                                indication = null
                            ) { showScheduleSheet = true }
                            .padding(horizontal = if (hasSchedule) 12.dp else 8.dp)
                            .animateContentSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.AccessTime,
                            contentDescription = stringResource(R.string.task_schedule_cd),
                            tint = if (hasSchedule)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                        if (hasSchedule) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = listOfNotNull(selectedDate, selectedTime).joinToString(", "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // 2. Priority Chip - Flag (Primary, Always Visible)
                    val priorityColorsCache = remember {
                        listOf(
                            Color.Transparent,
                            Color(0xFF4CAF50),
                            Color(0xFFFF9800),
                            Color(0xFFF44336)
                        )
                    }
                    val hasPriority = selectedPriority != 0
                    val priorityInteraction = remember { MutableInteractionSource() }
                    Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (hasPriority) priorityColorsCache[selectedPriority].copy(alpha = 0.15f)
                                    else Color.Transparent
                                )
                                .clickable(
                                    interactionSource = priorityInteraction,
                                    indication = null
                                ) { showPriorityDialog = true }
                                .padding(horizontal = if (hasPriority) 12.dp else 8.dp)
                                .animateContentSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (hasPriority) Icons.Default.Flag else Icons.Outlined.Flag,
                                contentDescription = stringResource(R.string.task_priority),
                                tint = if (hasPriority) priorityColorsCache[selectedPriority] else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                            if (hasPriority) {
                                Spacer(modifier = Modifier.width(6.dp))
                                val priorityLabel = when (selectedPriority) {
                                    1 -> stringResource(R.string.task_priority_low)
                                    2 -> stringResource(R.string.task_priority_medium)
                                    3 -> stringResource(R.string.task_priority_high)
                                    else -> ""
                                }
                                Text(
                                    text = priorityLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = priorityColorsCache[selectedPriority],
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showPriorityDialog,
                            onDismissRequest = { showPriorityDialog = false },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.widthIn(max = 240.dp),
                            properties = PopupProperties(focusable = false)
                        ) {
                            val priorities = listOf(
                                0 to stringResource(R.string.task_priority_none_default),
                                1 to stringResource(R.string.task_priority_low_label),
                                2 to stringResource(R.string.task_priority_medium_label),
                                3 to stringResource(R.string.task_priority_high_label)
                            )
                            priorities.forEach { (value, label) ->
                                val isSelected = selectedPriority == value
                                DropdownMenuItem(
                                    text = { 
                                        Text(
                                            text = label, 
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (isSelected) priorityColorsCache[value].takeIf { value != 0 } ?: MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
                                        ) 
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (value != 0) Icons.Default.Flag else Icons.Outlined.Flag,
                                            contentDescription = null,
                                            tint = if (value != 0) priorityColorsCache[value] else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingIcon = {
                                        if (isSelected) {
                                            Icon(
                                                Icons.Default.Check, 
                                                contentDescription = stringResource(R.string.task_selected), 
                                                tint = if (value != 0) priorityColorsCache[value] else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        selectedPriority = value
                                        showPriorityDialog = false
                                    }
                                )
                            }
                        }
                    }

                    // 3. Tags Chip (Primary, Always Visible)
                    val hasTags = selectedTags.isNotEmpty()
                    val tagsInteraction = remember { MutableInteractionSource() }
                    Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (hasTags) MaterialTheme.colorScheme.secondaryContainer
                                    else Color.Transparent
                                )
                                .clickable(
                                    interactionSource = tagsInteraction,
                                    indication = null
                                ) { showTagsDialog = true }
                                .padding(horizontal = if (hasTags) 12.dp else 8.dp)
                                .animateContentSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Label,
                                contentDescription = stringResource(R.string.task_tags),
                                tint = if (hasTags)
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                            if (hasTags) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (selectedTags.size == 1) PredefinedTags.displayName(selectedTags.first()) else pluralStringResource(R.plurals.task_tags_count, selectedTags.size, selectedTags.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showTagsDialog,
                            onDismissRequest = { showTagsDialog = false },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.widthIn(max = 240.dp).heightIn(max = 300.dp),
                            properties = PopupProperties(focusable = false)
                        ) {
                            PredefinedTags.tags.forEach { tag ->
                                val isSelected = tag.name in selectedTags
                                DropdownMenuItem(
                                    text = { Text(PredefinedTags.displayName(tag.name), style = MaterialTheme.typography.bodyMedium) },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .background(tag.color, CircleShape)
                                        )
                                    },
                                    trailingIcon = {
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = stringResource(R.string.task_selected), tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    onClick = {
                                        val newTags = if (isSelected) selectedTags - tag.name else selectedTags + tag.name
                                        selectedTags = newTags
                                    }
                                )
                            }
                        }
                    }

                    // 4. Habit Toggle Chip (Primary, Always Visible if non-Google)
                    if (!syncToGoogle && !syncToCalendar) {
                        val habitInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isHabit) Color(0xFFFF6D00).copy(alpha = 0.15f)
                                    else Color.Transparent
                                )
                                .clickable(
                                    interactionSource = habitInteraction,
                                    indication = null
                                ) {
                                    isHabit = !isHabit
                                    if (isHabit) {
                                        isEvent = false
                                        if (recurrenceType !in listOf("daily", "weekly", "monthly", "yearly")) {
                                            recurrenceType = "daily"
                                            showRepeatSheet = true
                                        }
                                    }
                                }
                                .padding(horizontal = if (isHabit) 12.dp else 8.dp)
                                .animateContentSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isHabit) Icons.Default.LocalFireDepartment
                                else Icons.Outlined.LocalFireDepartment,
                                contentDescription = stringResource(R.string.task_track_as_habit),
                                tint = if (isHabit) Color(0xFFFF6D00)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                            if (isHabit) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.task_habit),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFF6D00),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // Extended Action Items (Revealed inside the scrollable container when isActionListExpanded is True)
                    AnimatedVisibility(
                        visible = isActionListExpanded,
                        enter = fadeIn() + slideInHorizontally { -it / 2 },
                        exit = fadeOut() + slideOutHorizontally { -it / 2 }
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Details / Description Chip
                            val hasDesc = taskDescription.isNotBlank()
                            val descInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (hasDesc || showDescription) MaterialTheme.colorScheme.primaryContainer
                                        else Color.Transparent
                                    )
                                    .clickable(
                                        interactionSource = descInteraction,
                                        indication = null
                                    ) { showDescription = !showDescription }
                                    .padding(horizontal = if (hasDesc || showDescription) 12.dp else 8.dp)
                                    .animateContentSize(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Notes,
                                    contentDescription = stringResource(R.string.task_details),
                                    tint = if (hasDesc || showDescription)
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                                if (hasDesc) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.task_notes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            // Recipient / Assignees Chip
                            if (friends.isNotEmpty() || circles.isNotEmpty()) {
                                val hasRecipients = selectedRecipients.isNotEmpty()
                                val recipientInteraction = remember { MutableInteractionSource() }
                                Row(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (hasRecipients) MaterialTheme.colorScheme.secondaryContainer
                                            else Color.Transparent
                                        )
                                        .clickable(
                                            enabled = !isRecipientSelectionLocked,
                                            interactionSource = recipientInteraction,
                                            indication = null
                                        ) { showRecipientPicker = true }
                                        .padding(horizontal = if (hasRecipients) 12.dp else 8.dp)
                                        .animateContentSize(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Group,
                                        contentDescription = stringResource(R.string.task_assignees),
                                        tint = if (hasRecipients)
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    if (hasRecipients) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = pluralStringResource(R.plurals.task_assignees_count, selectedRecipients.size, selectedRecipients.size),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            // Event Toggle Chip
                            val eventColorParsed = try { Color(android.graphics.Color.parseColor(eventColor ?: "#2979FF")) }
                            catch (_: Exception) { MaterialTheme.colorScheme.primary }
                            val eventInteraction = remember { MutableInteractionSource() }

                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isEvent) eventColorParsed.copy(alpha = 0.15f)
                                        else Color.Transparent
                                    )
                                    .clickable(
                                        interactionSource = eventInteraction,
                                        indication = null
                                    ) {
                                        if (!isEvent) {
                                            isEvent = true
                                            isHabit = false
                                            val colors = listOf(
                                                "#D500F9", "#00E676", "#E91E63", "#FF3D00", "#FFEA00",
                                                "#FF6D00", "#00E5FF", "#FF007F", "#2979FF", "#00C853", "#FF1744"
                                            )
                                            eventColor = colors.random()
                                            eventIcon = "event"
                                        } else {
                                            isEvent = false
                                        }
                                    }
                                    .padding(horizontal = if (isEvent) 12.dp else 8.dp)
                                    .animateContentSize(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.EventNote,
                                    contentDescription = stringResource(R.string.task_mark_as_event),
                                    tint = if (isEvent) eventColorParsed else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                                if (isEvent) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.task_event),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = eventColorParsed,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            // Info button for options
                            IconButton(
                                onClick = { showTaskOptionsInfo = true },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = stringResource(R.string.task_options_info),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                // 2. Pinned Greater-Than / Arrow Toggle Chip (Stays pinned at the right edge of the screen!)
                val expandInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = { isActionListExpanded = !isActionListExpanded },
                    shape = CircleShape,
                    color = if (isActionListExpanded)
                        MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .size(40.dp)
                        .expressivePressScale(expandInteraction)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isActionListExpanded)
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft
                            else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = if (isActionListExpanded) stringResource(R.string.task_collapse_options) else stringResource(R.string.task_more_options),
                            tint = if (isActionListExpanded)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            // Event options inline picker
            AnimatedVisibility(visible = isEvent) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.task_event_icon),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    val eventIconsList = listOf(
                        "event", "festival", "cake", "flight", "restaurant", "local_bar",
                        "fitness_center", "directions_run", "directions_car", "work", "school",
                        "celebration", "lightbulb", "shopping_cart", "favorite", "medical_services",
                        "sports_esports", "music_note"
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(eventIconsList.size) { index ->
                            val iconName = eventIconsList[index]
                            val iconVector = EventIconHelper.getIconByName(iconName)
                            val isSelected = eventIcon == iconName
                            val selectedColor = try { Color(android.graphics.Color.parseColor(eventColor ?: "#2979FF")) } catch(_: Exception) { MaterialTheme.colorScheme.primary }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) selectedColor.copy(alpha = 0.15f) else Color.Transparent)
                                    .clickable { eventIcon = iconName },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = iconVector,
                                    contentDescription = iconName,
                                    tint = if (isSelected) selectedColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.task_event_color),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    val colors = listOf(
                        "#D500F9", "#00E676", "#E91E63", "#FF3D00", "#FFEA00",
                        "#FF6D00", "#00E5FF", "#FF007F", "#2979FF", "#00C853", "#FF1744"
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        items(colors.size) { index ->
                            val colHex = colors[index]
                            val col = try { Color(android.graphics.Color.parseColor(colHex)) } catch(_: Exception) { Color.Gray }
                            val isSelected = eventColor == colHex
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { eventColor = colHex }
                            )
                        }
                    }
                }
            }

            // Description field (toggled by details icon)
            AnimatedVisibility(visible = showDescription) {
                TextField(
                    value = taskDescription,
                    onValueChange = {
                        if (it.length <= TaskInputValidator.DESCRIPTION_MAX_LENGTH) {
                            taskDescription = it
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    placeholder = { Text(stringResource(R.string.task_add_details_hint)) },
                    minLines = 2,
                    maxLines = 4,
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            // Subtasks Section (App-native only)
            if (!syncToGoogle && !syncToCalendar) {
                Spacer(modifier = Modifier.height(8.dp))
                var showAddSubtask by remember { mutableStateOf(false) }
                Text(
                    stringResource(R.string.task_subtasks),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                val keyboardController = LocalSoftwareKeyboardController.current
                
                Column(
                    modifier = Modifier.fillMaxWidth().animateContentSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    newSubtasks.forEachIndexed { index, subtask ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Circle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = subtask,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { 
                                    newSubtasks = newSubtasks.toMutableList().apply { removeAt(index) } 
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.common_remove),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    
                    androidx.compose.animation.AnimatedContent(
                        targetState = showAddSubtask,
                        label = "addSubtaskAnim"
                    ) { adding ->
                        if (adding) {
                            AddSubtaskInline(
                                title = pendingSubtaskTitle,
                                onTitleChange = { pendingSubtaskTitle = it },
                                onAdd = {
                                    if (pendingSubtaskTitle.isNotBlank()) {
                                        newSubtasks = newSubtasks + pendingSubtaskTitle.trim()
                                        pendingSubtaskTitle = ""
                                        showAddSubtask = false
                                        keyboardController?.hide()
                                    }
                                },
                                onCancel = {
                                    pendingSubtaskTitle = ""
                                    showAddSubtask = false
                                    keyboardController?.hide()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            TextButton(
                                onClick = { showAddSubtask = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.task_add_subtask))
                            }
                        }
                    }
                }
            }


            // Sync to Google Calendar toggle (only visible when linked)
            if (calendarLinked) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        stringResource(R.string.task_sync_google_calendar),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    androidx.compose.material3.Switch(
                        checked = syncToCalendar,
                        onCheckedChange = {
                            syncToCalendar = it
                            if (it) syncToGoogle = false
                        }
                    )
                }
            } else if (syncLockedByPlan) {
                PremiumSyncLockedRow(
                    title = stringResource(R.string.task_sync_google_calendar),
                    onClick = {
                        syncPaywallReason = com.theblankstate.preamble.billing.PremiumGate.explain(context,
                            com.theblankstate.preamble.billing.PremiumGate.Capability.CALENDAR_SYNC
                        )
                        showSyncPaywall = true
                    }
                )
            }

            // Sync to Google Tasks toggle (only visible when linked and not recurring)
            if (googleLinked) {
                if (recurrenceType == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            stringResource(R.string.task_sync_google_tasks),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        androidx.compose.material3.Switch(
                            checked = syncToGoogle,
                            onCheckedChange = {
                                syncToGoogle = it
                                if (it) syncToCalendar = false
                            }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = stringResource(R.string.task_info),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp).padding(end = 6.dp)
                        )
                        Text(
                            stringResource(R.string.task_google_tasks_no_repeat),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (syncLockedByPlan && recurrenceType == null) {
                PremiumSyncLockedRow(
                    title = stringResource(R.string.task_sync_google_tasks),
                    onClick = {
                        syncPaywallReason = com.theblankstate.preamble.billing.PremiumGate.explain(context,
                            com.theblankstate.preamble.billing.PremiumGate.Capability.GOOGLE_TASKS_SYNC
                        )
                        showSyncPaywall = true
                    }
                )
            }

            Button(
                onClick = { saveTask() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .height(48.dp),
                enabled = taskTitle.trim().isNotBlank(),
                shape = CircleShape
            ) {
                Text(stringResource(R.string.common_add))
            }
        }
    }

    if (showSyncPaywall) {
        PremiumPaywallSheet(
            onDismissRequest = {
                showSyncPaywall = false
                syncPaywallReason = null
            },
            triggeredBy = syncPaywallReason,
        )
    }

    // Recipient_Picker — the sole recipient-selection control (Friends + Circles), opened from
    // the recipient control. Keyed selection persists across reopen within the session (Req 31.5).
    if (showRecipientPicker) {
        RecipientPicker(
            friends = friends,
            circles = circles,
            senderUid = senderUid,
            initiallySelectedKeys = selectedRecipients.map { it.key }.toSet(),
            onConfirm = { selectedRecipients = it },
            onDismiss = { showRecipientPicker = false }
        )
    }

    // Schedule Dialog - Calendar + optional TimePicker
    if (showScheduleSheet) {
        val cal = Calendar.getInstance()
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        val tomorrowMillis = tomorrow.timeInMillis
        var showTimeDialog by remember { mutableStateOf(false) }

        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate?.let {
                try { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(it)?.time } catch (_: Exception) { null }
            },
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return utcTimeMillis >= tomorrowMillis - 86400000L
                }
            }
        )

        DatePickerDialog(
            onDismissRequest = { showScheduleSheet = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                        selectedDate = sdf.format(Date(millis))
                    }
                    showScheduleSheet = false
                }) { Text(stringResource(R.string.common_done)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showScheduleSheet = false }) { Text(stringResource(R.string.common_cancel)) }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = { showTimeDialog = true }) {
                        Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (selectedTime != null) selectedTime!! else stringResource(R.string.task_set_time))
                    }
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }

        // Separate TimePicker dialog
        if (showTimeDialog) {
            val timePickerState = rememberTimePickerState(
                initialHour = selectedTime?.split(":")?.getOrNull(0)?.toIntOrNull() ?: cal.get(Calendar.HOUR_OF_DAY),
                initialMinute = selectedTime?.split(":")?.getOrNull(1)?.toIntOrNull() ?: cal.get(Calendar.MINUTE),
                is24Hour = true
            )
            DatePickerDialog(
                onDismissRequest = { showTimeDialog = false },
                confirmButton = {
                    TextButton(onClick = {
                        selectedTime = String.format(Locale.US, "%02d:%02d", timePickerState.hour, timePickerState.minute)
                        showTimeDialog = false
                    }) { Text(stringResource(R.string.common_ok)) }
                },
                dismissButton = {
                    TextButton(onClick = { showTimeDialog = false }) { Text(stringResource(R.string.common_cancel)) }
                }
            ) {
                TimePicker(
                    state = timePickerState,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }

    // Repeat Bottom Sheet
    if (showRepeatSheet) {
        ModalBottomSheet(
            onDismissRequest = { showRepeatSheet = false },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    text = stringResource(R.string.task_repeat),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                RecurrencePicker(
                    recurrenceType = recurrenceType,
                    recurrenceInterval = recurrenceInterval,
                    recurrenceDays = recurrenceDays,
                    recurrenceEndDate = recurrenceEndDate,
                    onRecurrenceTypeChanged = { recurrenceType = it; if (it == null) { recurrenceInterval = 1; recurrenceDays = emptySet(); recurrenceEndDate = null; isHabit = false } },
                    onIntervalChanged = { recurrenceInterval = it },
                    onDaysChanged = { recurrenceDays = it },
                    onEndDateChanged = { recurrenceEndDate = it }
                )
            }
        }
    }

    // Task type info dialog
    if (showTaskTypeInfo) {
        TaskTypeInfoDialog(onDismiss = { showTaskTypeInfo = false })
    }

    // Task options info dialog (explaining Habit, Event, Flag, Tag)
    if (showTaskOptionsInfo) {
        TaskOptionsInfoDialog(onDismiss = { showTaskOptionsInfo = false })
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
}

@Composable
fun WaveAnimation(modifier: Modifier = Modifier, color: Color) {
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        val barCount = 30
        val gap = w / barCount
        val barWidth = gap * 0.4f

        for (i in 0 until barCount) {
            val x = i * gap + gap / 2
            val amplitude = midY * 0.8f
            val barH = amplitude * kotlin.math.abs(sin(phase + i * 0.3f)) + 3.dp.toPx()

            drawLine(
                color = color,
                start = Offset(x, midY - barH / 2),
                end = Offset(x, midY + barH / 2),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun PriorityAnimatedSlider(
    selectedPriority: Int,
    onPrioritySelected: (Int) -> Unit
) {
    Spacer(modifier = Modifier.height(16.dp))
    val priorities = listOf(
        0 to stringResource(R.string.task_priority_none),
        1 to stringResource(R.string.task_priority_low),
        2 to stringResource(R.string.task_priority_medium),
        3 to stringResource(R.string.task_priority_high)
    )
    
    val fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val priorityColors = remember {
        listOf(
            fallbackColor,
            Color(0xFF4CAF50), // Low - Green
            Color(0xFFFF9800), // Medium - Orange
            Color(0xFFF44336)  // High - Red
        )
    }
    
    val targetColor = if (selectedPriority in priorityColors.indices) priorityColors[selectedPriority] else fallbackColor
    val animatedColor by androidx.compose.animation.animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(400),
        label = "priorityColor"
    )
    
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.task_priority), 
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = priorities[selectedPriority].second,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                color = if (selectedPriority == 0) MaterialTheme.colorScheme.onSurfaceVariant else animatedColor
            )
        }
        
        androidx.compose.material3.Slider(
            value = selectedPriority.toFloat(),
            onValueChange = { onPrioritySelected(java.lang.Math.round(it)) },
            valueRange = 0f..3f,
            steps = 2,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = if (selectedPriority == 0) MaterialTheme.colorScheme.onSurfaceVariant else animatedColor,
                activeTrackColor = if (selectedPriority == 0) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else animatedColor.copy(alpha = 0.7f),
                inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun NotationIcon(
    type: String,
    size: androidx.compose.ui.unit.Dp,
    color: Color,
    modifier: Modifier = Modifier,
    spinning: Boolean = false
) {
    val rotation = if (spinning) {
        val t = rememberInfiniteTransition(label = "notationSpin")
        t.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Restart
            ),
            label = "notationSpinAngle"
        ).value
    } else 0f
    Canvas(modifier = modifier.size(size).graphicsLayer { rotationZ = rotation }) {
        val strokeW = 2.dp.toPx()
        val r = (this.size.width - strokeW) / 2f
        when (type) {
            "solid" -> {
                drawCircle(color = color, radius = r)
            }
            "half_dotted" -> {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    style = Stroke(width = strokeW)
                )
                drawArc(
                    color = color,
                    startAngle = 90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    style = Stroke(
                        width = strokeW,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                    )
                )
            }
            "fully_dotted" -> {
                drawCircle(
                    color = color,
                    radius = r,
                    style = Stroke(
                        width = strokeW,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                    )
                )
            }
        }
    }
}

@Composable
fun TaskTypeInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.task_got_it)) }
        },
        title = { Text(stringResource(R.string.task_types_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(
                    stringResource(R.string.task_types_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    NotationIcon(type = "solid", size = 22.dp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 2.dp))
                    Column {
                        Text(stringResource(R.string.task_types_one_day_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.task_types_one_day_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    NotationIcon(type = "half_dotted", size = 22.dp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 2.dp))
                    Column {
                        Text(stringResource(R.string.task_types_active_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.task_types_active_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    NotationIcon(type = "fully_dotted", size = 22.dp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 2.dp))
                    Column {
                        Text(stringResource(R.string.task_recurring_task), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.task_types_recurring_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    )
}

@Composable
fun TaskOptionsInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.task_got_it)) }
        },
        title = { Text(stringResource(R.string.task_options_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(
                    stringResource(R.string.task_options_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // 1. Habit (fire icon)
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(
                        imageVector = Icons.Default.LocalFireDepartment,
                        contentDescription = stringResource(R.string.task_habit),
                        tint = Color(0xFFFF6D00),
                        modifier = Modifier.size(22.dp).padding(top = 2.dp)
                    )
                    Column {
                        Text(stringResource(R.string.task_habit), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.task_options_habit_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // 2. Event (event note icon)
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.EventNote,
                        contentDescription = stringResource(R.string.task_event),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp).padding(top = 2.dp)
                    )
                    Column {
                        Text(stringResource(R.string.task_event), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.task_options_event_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // 3. Flag (priority flag icon)
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = stringResource(R.string.task_priority),
                        tint = Color(0xFFF44336),
                        modifier = Modifier.size(22.dp).padding(top = 2.dp)
                    )
                    Column {
                        Text(stringResource(R.string.task_options_priority_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.task_options_priority_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // 4. Tag (label icon)
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(
                        imageVector = Icons.Default.Label,
                        contentDescription = stringResource(R.string.task_tag),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp).padding(top = 2.dp)
                    )
                    Column {
                        Text(stringResource(R.string.task_tag), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.task_options_tag_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    )
}

/**
 * A per-task sync toggle a free user cannot use, shown rather than hidden.
 *
 * The switch is inert and the row itself opens the paywall, so the user learns
 * what the control is for instead of never seeing it.
 */
@Composable
private fun PremiumSyncLockedRow(title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // weight(fill = false) lets a long translated title wrap instead of
        // pushing the switch off the edge; short titles keep today's layout.
        Row(
            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Text(
                    stringResource(R.string.premium_locked_badge),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        androidx.compose.material3.Switch(
            checked = false,
            onCheckedChange = null,
            enabled = false
        )
    }
}

@Composable
private fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.92f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "expressivePressScale"
    )
    return this.scale(scale)
}

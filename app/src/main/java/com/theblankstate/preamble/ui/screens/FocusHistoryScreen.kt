package com.theblankstate.preamble.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.theblankstate.preamble.PreambleApplication
import com.theblankstate.preamble.R
import com.theblankstate.preamble.auth.AuthManager
import com.theblankstate.preamble.billing.PremiumGate
import com.theblankstate.preamble.billing.PremiumState
import com.theblankstate.preamble.data.FocusHistoryItem
import com.theblankstate.preamble.data.FocusSession
import com.theblankstate.preamble.focus.focusCounts
import com.theblankstate.preamble.focus.focusDurationText
import com.theblankstate.preamble.focus.focusWindow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.DateFormat
import java.util.Date
import androidx.compose.ui.res.pluralStringResource

@Composable
fun FocusHistoryScreen(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    timerBusy: Boolean = false,
    onStartFocusTask: ((taskId: String, taskTitle: String) -> Unit)? = null,
    pendingTasks: (@Composable () -> Unit)? = null,
) {
    val app = LocalContext.current.applicationContext as PreambleApplication
    val dao = remember(app) { app.database.focusSessionDao() }
    val taskDao = remember(app) { app.database.taskDao() }
    val user by AuthManager.currentUser.collectAsState()
    val uid = user?.takeUnless { it.isAnonymous }?.uid
    val premium by PremiumState.snapshot.collectAsState()
    var showPaywall by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scale = (LocalConfiguration.current.screenWidthDp / 360f).coerceIn(0.85f, 1.15f)
    var days by rememberSaveable { mutableIntStateOf(1) }
    val window by produceState(focusWindow(days), days, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                value = focusWindow(days)
                delay((value.nextMidnight - System.currentTimeMillis()).coerceAtLeast(1L))
            }
        }
    }

    key(uid, window) {
        val rows by remember(dao, lifecycle) {
            dao.observeFocusHistory(uid, window.fromDate, window.throughDate).flowWithLifecycle(lifecycle)
        }.collectAsState(initial = null)
        var showingSessions by rememberSaveable { mutableStateOf(false) }
        var taskId by rememberSaveable { mutableStateOf<String?>(null) }
        val selected = if (showingSessions) rows?.find { it.taskId == taskId } else null
        val goBack: () -> Unit = { if (showingSessions) showingSessions = false else onBack?.invoke() }
        BackHandler(enabled = showingSessions || onBack != null) { goBack() }

        // Only observe individual sessions while the selected task is open.
        val sessions = if (selected != null) {
            remember(dao, taskId, lifecycle) {
                dao.observeFocusSessions(uid, taskId, window.fromDate, window.throughDate)
                    .flowWithLifecycle(lifecycle)
            }.collectAsState(initial = null).value
        } else null
        val historyState = rememberLazyListState()
        val listState = if (selected != null) rememberLazyListState() else historyState
        val embeddedInTab = onBack == null
        val topInset = if (embeddedInTab) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val rootModifier = if (embeddedInTab) {
            modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        } else {
            modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()
        }
        val showHeader by remember(listState) {
            derivedStateOf { !listState.canScrollBackward || !listState.lastScrolledForward }
        }

        Box(rootModifier) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(
                    start = 18.dp * scale, end = 18.dp * scale,
                    top = topInset + 74.dp * scale, bottom = 32.dp * scale
                )
            ) {
                if (selected == null) {
                    item { HistoryRanges(days, onSelect = { days = it }) }
                    // The focus-history backup gate fires in TimerSessionRepository
                    // with nothing on screen to explain it. This is the only place
                    // the user can learn that their sessions stay on this device.
                    if (uid != null && !premium.cloudBackupAllowed) {
                        item { FocusBackupUpsell(scale) { showPaywall = true } }
                    }
                    item {
                        when (val groups = rows) {
                            null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 24.dp))
                            else -> if (groups.isEmpty()) {
                                EmptyHistory(scale, onBack)
                            } else {
                                FocusTotal(
                                    stringResource(R.string.task_focus_time), groups.sumOf { it.totalSeconds },
                                    groups.sumOf { it.completedCount }, groups.sumOf { it.stoppedCount }
                                )
                            }
                        }
                    }
                    item {
                        if (pendingTasks != null) {
                            pendingTasks()
                        } else {
                            com.theblankstate.preamble.ui.components.DelayedTasks(
                                dao = taskDao,
                                timerBusy = timerBusy,
                                onSelect = { delayed ->
                                    onStartFocusTask?.invoke(delayed.id, delayed.title)
                                }
                            )
                        }
                    }
                    if (!rows.isNullOrEmpty()) {
                        item { SectionTitle(stringResource(R.string.focus_time_by_task)) }
                        items(rows.orEmpty(), key = { it.taskId?.let { id -> "task:$id" } ?: "standalone" }) { row ->
                            HistoryRow(row, scale) {
                                taskId = row.taskId
                                showingSessions = true
                            }
                        }
                    }
                } else {
                    item {
                        FocusTotal(selected.label(), selected.totalSeconds, selected.completedCount, selected.stoppedCount)
                        SectionTitle(if (days == 1) stringResource(R.string.focus_todays_sessions) else pluralStringResource(R.plurals.focus_sessions_last_days, days, days))
                    }
                    if (sessions == null) {
                        item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 20.dp)) }
                    } else {
                        items(sessions, key = { it.id }) { SessionRow(it) }
                    }
                }
            }
            AnimatedVisibility(
                visible = showHeader,
                enter = slideInVertically { -it },
                exit = slideOutVertically { -it }
            ) {
                val headerPadding = if (embeddedInTab) {
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp * scale, vertical = 6.dp * scale)
                } else {
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp * scale, vertical = 6.dp * scale)
                }
                Box(headerPadding) {
                    if (onBack != null || showingSessions) {
                        Box(
                            Modifier.size(48.dp * scale).clip(CircleShape).background(Color(0xFFA1C6FF)).historyTap(goBack),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = Color(0xFF18263B))
                        }
                    }
                    Surface(
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 52.dp * scale),
                        shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            if (showingSessions) stringResource(R.string.focus_sessions) else if (embeddedInTab) stringResource(R.string.focus_stats) else stringResource(R.string.task_focus_history),
                            Modifier.padding(horizontal = 16.dp * scale, vertical = 9.dp * scale),
                            fontSize = 16.sp * scale, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (showPaywall) {
                com.theblankstate.preamble.ui.components.PremiumPaywallSheet(
                    onDismissRequest = { showPaywall = false },
                    triggeredBy = androidx.compose.ui.res.stringResource(PremiumGate.explainRes(PremiumGate.Capability.CLOUD_BACKUP)),
                )
            }
        }
    }
}

/**
 * The only place the free plan's local-only focus history is stated.
 *
 * Borderless and quiet: it sits in a history list, so it must not read as an
 * interstitial. Tapping it is the user's own move into the paywall.
 */
@Composable
private fun FocusBackupUpsell(scale: Float, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(18.dp * scale))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp * scale),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp * scale, vertical = 13.dp * scale),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(38.dp * scale).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.CloudOff, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp * scale)
                )
            }
            Spacer(Modifier.width(12.dp * scale))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.premium_backup_row_title),
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.premium_backup_row_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HistoryRanges(days: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (length in listOf(1, 7, 30)) {
            val active = days == length
            Text(
                if (length == 1) stringResource(R.string.common_today) else pluralStringResource(R.plurals.focus_last_days, length, length),
                modifier = Modifier.clip(CircleShape)
                    .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .semantics { selected = active }
                    .historyTap { onSelect(length) }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun FocusTotal(label: String, seconds: Long, completed: Int, stopped: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 22.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            focusDurationText(seconds), style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 4.dp)
        )
        Text(focusCounts(completed, stopped), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionTitle(label: String) {
    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
}

@Composable
private fun FocusHistoryItem.label() =
    if (taskId == null) stringResource(R.string.focus_without_task) else taskTitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.focus_untitled_task)

@Composable
private fun HistoryRow(group: FocusHistoryItem, scale: Float, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().historyTap(onOpen).padding(vertical = 12.dp * scale),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp * scale)
    ) {
        Box(
            Modifier.size(44.dp * scale).background(
                if (group.taskId == null) Color(0xFFFFD166) else Color(0xFFB8E5D0), CircleShape
            ), contentAlignment = Alignment.Center
        ) {
            Icon(if (group.taskId == null) Icons.Default.Timer else Icons.Default.TaskAlt, null, tint = Color(0xFF192721))
        }
        Column(Modifier.weight(1f)) {
            Text(group.label(), fontWeight = FontWeight.Bold, fontSize = 16.sp * scale, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                focusCounts(group.completedCount, group.stoppedCount),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(focusDurationText(group.totalSeconds), fontWeight = FontWeight.SemiBold)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SessionRow(session: FocusSession) {
    val formatter = remember(LocalConfiguration.current) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(formatter.format(Date(session.startTimestamp)), fontWeight = FontWeight.SemiBold)
            Text(
                if (session.completionStatus == "COMPLETED") stringResource(R.string.task_status_completed) else stringResource(R.string.focus_stopped),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(focusDurationText(session.actualDurationCompletedSeconds.toLong()), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EmptyHistory(scale: Float, onBack: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 20.dp).background(
            MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(24.dp * scale)
        ).padding(20.dp * scale),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(54.dp * scale).background(Color(0xFFA1C6FF), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Timer, contentDescription = null, tint = Color(0xFF18263B))
        }
        Text(stringResource(R.string.focus_empty_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.focus_empty_body), style = MaterialTheme.typography.bodySmall)
        if (onBack != null) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
        }
    }
}

@Composable
private fun Modifier.historyTap(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "focusPress"
    )
    return scale(scale).clickable(
        interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick
    )
}

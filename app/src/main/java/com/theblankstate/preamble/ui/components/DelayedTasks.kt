package com.theblankstate.preamble.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.theblankstate.preamble.data.DELAYED_TASK_DAYS
import com.theblankstate.preamble.data.DelayedTask
import com.theblankstate.preamble.data.ProcrastinationLevel
import com.theblankstate.preamble.data.ProcrastinationScorer
import com.theblankstate.preamble.data.ProcrastinationSnapshot
import com.theblankstate.preamble.data.ProcrastinationSummary
import com.theblankstate.preamble.data.TaskDao
import com.theblankstate.preamble.focus.focusWindow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.theblankstate.preamble.R

@Composable
internal fun DelayedTasks(
    dao: TaskDao,
    timerBusy: Boolean,
    showScoreCard: Boolean = true,
    onSelect: (DelayedTask) -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scale = (LocalConfiguration.current.screenWidthDp / 360f).coerceIn(0.85f, 1.15f)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val limit = if (expanded) 10 else 4

    val state by produceState(DelayedUiState(), dao, lifecycle, limit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val overdueWindow = focusWindow(2) // pending >= 1 calendar day
                val chronicCutoff = focusWindow(DELAYED_TASK_DAYS + 1).fromDate
                val now = System.currentTimeMillis()
                coroutineScope {
                    val listJob = launch {
                        dao.observeDelayedTasks(overdueWindow.throughDate, overdueWindow.fromDate, now, limit + 1)
                            .collect { rows -> value = value.copy(tasks = rows) }
                    }
                    val snapJob = launch {
                        dao.observeProcrastinationSnapshot(overdueWindow.throughDate, chronicCutoff, now)
                            .collect { snap -> value = value.copy(snapshot = snap) }
                    }
                    delay((overdueWindow.nextMidnight - now).coerceAtLeast(1L))
                    listJob.cancel()
                    snapJob.cancel()
                }
            }
        }
    }

    val summary = remember(state.snapshot) { ProcrastinationScorer.score(state.snapshot) }
    val tasks = state.tasks
    if (!showScoreCard && tasks.isEmpty()) return

    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        if (showScoreCard) {
            ProcrastinationScoreCard(summary = summary, scale = scale)
        }

        if (tasks.isEmpty()) return@Column

        Spacer(Modifier.height(14.dp * scale))
        Text(
            stringResource(R.string.task_procrastinating_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            if (timerBusy) stringResource(R.string.task_procrastinating_busy)
            else stringResource(R.string.task_procrastinating_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 3.dp, bottom = 8.dp)
        )
        tasks.take(limit).forEach { task ->
            key(task.id) {
                val isChronic = task.pendingDays >= DELAYED_TASK_DAYS
                val badgeBg = if (isChronic) Color(0xFFFFD6CE) else Color(0xFFFFDEA7)
                val badgeTint = if (isChronic) Color(0xFF5C1E17) else Color(0xFF483214)
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable(enabled = !timerBusy, onClickLabel = stringResource(R.string.task_set_timer_for, task.title)) { onSelect(task) }
                        .padding(vertical = 7.dp * scale),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp * scale)
                ) {
                    Box(
                        Modifier.size(42.dp * scale).clip(CircleShape).background(badgeBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Timer, null, tint = badgeTint, modifier = Modifier.size(21.dp * scale))
                    }
                    Text(
                        task.title,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        pluralStringResource(R.plurals.task_days_count, task.pendingDays, task.pendingDays),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isChronic) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isChronic) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (tasks.size > 4 || expanded) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) stringResource(R.string.task_show_less) else stringResource(R.string.task_show_more))
            }
        }
    }
}

private data class DelayedUiState(
    val snapshot: ProcrastinationSnapshot = ProcrastinationSnapshot(),
    val tasks: List<DelayedTask> = emptyList(),
)

@Composable
private fun ProcrastinationScoreCard(
    summary: ProcrastinationSummary,
    scale: Float,
) {
    val (pillBg, pillText) = when (summary.level) {
        ProcrastinationLevel.CLEAR -> Color(0xFFB8E5D0) to Color(0xFF143526)
        ProcrastinationLevel.LIGHT -> Color(0xFFCDE8FF) to Color(0xFF142B3E)
        ProcrastinationLevel.MODERATE -> Color(0xFFFFDEA7) to Color(0xFF483214)
        ProcrastinationLevel.HIGH -> Color(0xFFFFD6CE) to Color(0xFF5C1E17)
    }
    val snap = summary.snapshot
    val details = if (snap.delayedCount == 0) {
        stringResource(R.string.task_procrastination_all_caught_up)
    } else {
        listOfNotNull(
            pluralStringResource(R.plurals.task_delayed_tasks_count, snap.delayedCount, snap.delayedCount),
            stringResource(R.string.task_total_delay_days, snap.totalDelayDays),
            if (snap.chronicCount > 0) stringResource(R.string.task_chronic_count, snap.chronicCount, DELAYED_TASK_DAYS) else null,
            stringResource(R.string.task_lower_is_better)
        ).joinToString(" · ")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp * scale))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(16.dp * scale),
        verticalArrangement = Arrangement.spacedBy(10.dp * scale)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // The title side takes the remaining width, so a long translated
            // title wraps inside it instead of squeezing the score badge
            // ("46/ 100" in es, "46/1 00" in it).
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp * scale),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp * scale)
            ) {
                Box(
                    Modifier.size(38.dp * scale).clip(CircleShape).background(pillBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Schedule,
                        contentDescription = null,
                        tint = pillText,
                        modifier = Modifier.size(20.dp * scale)
                    )
                }
                Column {
                    Text(
                        stringResource(R.string.task_procrastination_score),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(summary.level.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(pillBg)
                    .padding(horizontal = 12.dp * scale, vertical = 6.dp * scale)
            ) {
                Text(
                    "${summary.score}/100",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = pillText,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        LinearProgressIndicator(
            progress = { (summary.score / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp * scale)
                .clip(CircleShape),
            color = pillBg,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )

        Text(
            details,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

package com.theblankstate.preamble.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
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
import com.theblankstate.preamble.data.TaskDao
import com.theblankstate.preamble.focus.focusWindow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun DelayedTasks(
    dao: TaskDao,
    timerBusy: Boolean,
    onSelect: (DelayedTask) -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scale = (LocalConfiguration.current.screenWidthDp / 360f).coerceIn(0.85f, 1.15f)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val limit = if (expanded) 10 else 3
    val tasks by produceState(emptyList<DelayedTask>(), dao, lifecycle, limit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val dates = focusWindow(DELAYED_TASK_DAYS + 1)
                val now = System.currentTimeMillis()
                // Refresh only while visible. Room handles task changes immediately.
                coroutineScope {
                    val observer = launch {
                        dao.observeDelayedTasks(dates.throughDate, dates.fromDate, now, limit + 1)
                            .collect { value = it }
                    }
                    delay((dates.nextMidnight - now).coerceAtLeast(1L))
                    observer.cancel()
                }
            }
        }
    }
    if (tasks.isEmpty()) return

    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text("Still pending", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            if (timerBusy) "Finish your current session before picking another task."
            else "Due for at least $DELAYED_TASK_DAYS days. Pick a task to set its timer.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 3.dp, bottom = 8.dp)
        )
        tasks.take(limit).forEach { task ->
            key(task.id) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable(enabled = !timerBusy, onClickLabel = "Set timer for " + task.title) { onSelect(task) }
                        .padding(vertical = 7.dp * scale),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp * scale)
                ) {
                    Box(
                        Modifier.size(42.dp * scale).clip(CircleShape).background(Color(0xFFFFDEA7)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Timer, null, tint = Color(0xFF483214), modifier = Modifier.size(21.dp * scale))
                    }
                    Text(task.title, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text("${task.pendingDays} days", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (tasks.size > 3 || expanded) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Show less" else "Show more")
            }
        }
    }
}

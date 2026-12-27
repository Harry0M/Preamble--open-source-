package com.theblankstate.preamble.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.theblankstate.preamble.PreambleApplication
import com.theblankstate.preamble.ui.screens.FocusHistoryScreen
import com.theblankstate.preamble.ui.screens.TaskTimerScreen
import com.theblankstate.preamble.ui.viewmodels.TaskTimerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Shared by the home timer, task details, calendar and launcher shortcuts. */
@Composable
fun FocusTimerSheet(
    onDismiss: () -> Unit,
    taskId: String? = null,
    taskTitle: String? = null,
    initialHistory: Boolean = false,
) {
    val app = LocalContext.current.applicationContext as PreambleApplication
    val timer: TaskTimerViewModel = viewModel(factory = TaskTimerViewModel.Factory(app))
    var history by rememberSaveable(initialHistory) { mutableStateOf(initialHistory) }
    var returnToTimer by rememberSaveable { mutableStateOf(!initialHistory) }
    var targetId by rememberSaveable(taskId) { mutableStateOf(taskId) }
    var targetTitle by rememberSaveable(taskTitle) { mutableStateOf(taskTitle) }
    val back: () -> Unit = { if (history && returnToTimer) history = false else onDismiss() }

    Dialog(
        onDismissRequest = back,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val view = LocalView.current
        val lightBackground = MaterialTheme.colorScheme.background.luminance() > 0.5f
        LaunchedEffect(view, lightBackground) {
            val window = (view.parent as? DialogWindowProvider)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = lightBackground
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    controller.isAppearanceLightNavigationBars = lightBackground
                }
            }
        }
        // API 24–25 always draws white navigation icons over the dialog content.
        val navigationInset = if (android.os.Build.VERSION.SDK_INT < 26) {
            Modifier.background(Color.Black).navigationBarsPadding()
        } else Modifier
        Box(Modifier.fillMaxSize().then(navigationInset)) {
            if (history) {
                val running by remember(timer) {
                    timer.timerState.map { it.isRunning }.distinctUntilChanged()
                }.collectAsState(timer.timerState.value.isRunning)
                FocusHistoryScreen(
                    onBack = back,
                    timerBusy = running,
                    onStartFocusTask = { id, title ->
                        if (!timer.timerState.value.isRunning) {
                            targetId = id
                            targetTitle = title
                            history = false
                        }
                    },
                )
            } else {
                TaskTimerScreen(
                    timerViewModel = timer,
                    initialTaskId = targetId,
                    initialTaskTitle = targetTitle,
                    onBack = onDismiss,
                    onOpenHistory = { returnToTimer = true; history = true }
                )
            }
        }
    }
}

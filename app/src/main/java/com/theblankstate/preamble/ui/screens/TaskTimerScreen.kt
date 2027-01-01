package com.theblankstate.preamble.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CircularProgressIndicator
import com.theblankstate.preamble.ui.components.CustomDurationBottomSheet
import com.theblankstate.preamble.ui.viewmodels.TaskTimerViewModel
import kotlinx.coroutines.delay
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.theblankstate.preamble.R

@Composable
private fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.92f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "expressivePressScale",
    )
    return this.scale(scale)
}

@Composable
fun TaskTimerScreen(
    timerViewModel: TaskTimerViewModel,
    initialTaskId: String? = null,
    initialTaskTitle: String? = null,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Hardware / Gesture Back Press Handler
    BackHandler { onBack() }

    val haptic = LocalHapticFeedback.current

    val configuration = LocalConfiguration.current
    val scaleFactor = (configuration.screenWidthDp / 360f).coerceIn(0.85f, 1.15f)
    // Leave room for pause/stop on short screens, even with the three-button navigation bar.
    val ringSize = minOf(270f * scaleFactor, (configuration.screenHeightDp * 0.38f).coerceAtLeast(184f))
    val ringScale = ringSize / 270f

    val timerState by timerViewModel.timerState.collectAsState()
    val selectedPresetMinutes by timerViewModel.selectedPresetMinutes.collectAsState()
    val showCustomSheet by timerViewModel.showCustomDurationSheet.collectAsState()

    val currentTaskId = if (timerState.isRunning) timerState.taskId else initialTaskId
    val currentTaskTitle = if (timerState.isRunning) timerState.taskTitle else initialTaskTitle

    // Extension Pulsing Ripple Wave feedback trigger state
    var showExtensionRipple by remember { mutableStateOf(false) }

    LaunchedEffect(showExtensionRipple) {
        if (showExtensionRipple) {
            delay(1500)
            showExtensionRipple = false
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            // Under-Status-Bar Scrollable Layout
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp * scaleFactor),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.statusBarsPadding().height(68.dp * scaleFactor))

                // ═══════════════════════════════════════════════════════════════
                // TASK BADGE / STANDALONE INDICATOR
                // ═══════════════════════════════════════════════════════════════
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (currentTaskId != null)
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
                    else
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier.padding(bottom = 12.dp * scaleFactor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp * scaleFactor, vertical = 8.dp * scaleFactor),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            tint = if (currentTaskId != null)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp * scaleFactor)
                        )
                        Spacer(modifier = Modifier.width(8.dp * scaleFactor))
                        Text(
                            text = currentTaskTitle?.takeIf { it.isNotBlank() } ?: if (currentTaskId != null) stringResource(R.string.focus_untitled_task) else stringResource(R.string.focus_standalone_session),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp * scaleFactor
                            ),
                            color = if (currentTaskId != null)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp * scaleFactor))

                // ═══════════════════════════════════════════════════════════════
                // TIMER RING DISPLAY
                // ═══════════════════════════════════════════════════════════════
                val totalSec = if (timerState.isRunning) timerState.totalSeconds else selectedPresetMinutes * 60
                val remainingSec = if (timerState.isRunning) timerState.remainingSeconds else totalSec
                val rawProgress = if (totalSec > 0) (remainingSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f) else 1f

                val animatedProgress by animateFloatAsState(
                    targetValue = rawProgress,
                    animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
                    label = "timerProgress"
                )

                val minutes = remainingSec / 60
                val seconds = remainingSec % 60
                val formattedTime = String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)

                Box(
                    modifier = Modifier
                        .size(ringSize.dp)
                        .padding(12.dp * scaleFactor),
                    contentAlignment = Alignment.Center
                ) {
                    // Pulsing Ripple Wave Animation Overlay on Time Extension
                    if (showExtensionRipple) {
                        RipplePulseRing(scaleFactor = scaleFactor)
                    }

                    // A determinate arc does no continuous path animation while idle or paused.
                    CircularProgressIndicator(
                        progress = { animatedProgress },
                        strokeWidth = 14.dp * scaleFactor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxSize()
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 48.sp * ringScale
                            ),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(4.dp * scaleFactor))
                        Text(
                            text = if (timerState.isRunning) {
                                if (timerState.isPaused) stringResource(R.string.focus_state_paused) else stringResource(R.string.focus_state_focused)
                            } else stringResource(R.string.focus_state_ready),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp * scaleFactor
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp * scaleFactor))

                if (timerState.isRunning) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.focus_add_time),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp * scaleFactor
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            modifier = Modifier.padding(bottom = 6.dp * scaleFactor)
                        )

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp * scaleFactor),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Minutes to add. The leading "+" is the Add icon; the unit
                            // comes from focus_add_minutes_chip so it is localized
                            // ("min", "Min.", "分", "분"...), which "+5m" never was.
                            val timeAddMinutes = listOf(5, 10, 15, 30)

                            timeAddMinutes.forEach { minutes ->
                                val addSeconds = minutes * 60
                                val label = stringResource(R.string.focus_add_minutes_chip, minutes)
                                val interactionSource = remember { MutableInteractionSource() }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable(
                                            interactionSource = interactionSource,
                                            indication = null
                                        ) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            timerViewModel.addTimeSeconds(addSeconds)
                                            showExtensionRipple = true
                                        }
                                        .expressivePressScale(interactionSource)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            horizontal = 12.dp * scaleFactor,
                                            vertical = 8.dp * scaleFactor
                                        ),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(13.dp * scaleFactor)
                                        )
                                        Spacer(Modifier.width(2.dp * scaleFactor))
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            softWrap = false,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp * scaleFactor
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.focus_session_length),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp * scaleFactor
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp * scaleFactor)
                    )

                    val presets = listOf(25, 30, 45, 60)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp * scaleFactor),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        presets.forEach { preset ->
                            val isSelected = selectedPresetMinutes == preset
                            val interactionSource = remember { MutableInteractionSource() }

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isSelected)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null
                                    ) {
                                        timerViewModel.selectPreset(preset)
                                    }
                                    .expressivePressScale(interactionSource)
                            ) {
                                Text(
                                    text = stringResource(R.string.focus_duration_minutes_short, preset),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 13.sp * scaleFactor
                                    ),
                                    color = if (isSelected)
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp * scaleFactor, vertical = 8.dp * scaleFactor)
                                )
                            }
                        }

                        // Auto-scaling Custom preset pill
                        val isCustomSelected = !presets.contains(selectedPresetMinutes)
                        val customInteractionSource = remember { MutableInteractionSource() }
                        val customLabel = if (isCustomSelected) stringResource(R.string.focus_duration_minutes_short, selectedPresetMinutes) else stringResource(R.string.task_recurrence_custom)

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isCustomSelected)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    interactionSource = customInteractionSource,
                                    indication = null
                                ) {
                                    timerViewModel.openCustomDurationSheet()
                                }
                                .expressivePressScale(customInteractionSource)
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 10.dp * scaleFactor, vertical = 8.dp * scaleFactor),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = customLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isCustomSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = if (customLabel.length > 4) (10.sp * scaleFactor) else (12.sp * scaleFactor)
                                    ),
                                    color = if (isCustomSelected)
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(3.dp * scaleFactor))
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = stringResource(R.string.focus_custom_duration),
                                    tint = if (isCustomSelected)
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp * scaleFactor)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp * scaleFactor))

                // ═══════════════════════════════════════════════════════════════
                // CONTROLS ROW
                // ═══════════════════════════════════════════════════════════════
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp * scaleFactor),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!timerState.isRunning) {
                        // Start button
                        val startInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(72.dp * scaleFactor)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = startInteraction,
                                    indication = null
                                ) {
                                    timerViewModel.startTimer(currentTaskId, currentTaskTitle)
                                }
                                .expressivePressScale(startInteraction)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.task_start_timer),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(36.dp * scaleFactor)
                                )
                            }
                        }
                    } else {
                        // Stop button
                        val stopInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .size(56.dp * scaleFactor)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = stopInteraction,
                                    indication = null
                                ) {
                                    timerViewModel.stopTimer()
                                }
                                .expressivePressScale(stopInteraction)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = stringResource(R.string.focus_stop_timer),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(26.dp * scaleFactor)
                                )
                            }
                        }

                        // Pause / Resume button
                        val playPauseInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(72.dp * scaleFactor)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = playPauseInteraction,
                                    indication = null
                                ) {
                                    if (timerState.isPaused) {
                                        timerViewModel.resumeTimer()
                                    } else {
                                        timerViewModel.pauseTimer()
                                    }
                                }
                                .expressivePressScale(playPauseInteraction)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (timerState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = if (timerState.isPaused) stringResource(R.string.focus_resume) else stringResource(R.string.focus_pause),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(36.dp * scaleFactor)
                                )
                            }
                        }

                        // Complete / Finish button
                        val finishInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .size(56.dp * scaleFactor)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = finishInteraction,
                                    indication = null
                                ) {
                                    timerViewModel.finishTimer()
                                }
                                .expressivePressScale(finishInteraction)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = stringResource(R.string.focus_complete_session),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(26.dp * scaleFactor)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp * scaleFactor))
            }

            // ═══════════════════════════════════════════════════════════════
            // FLOATING HEADER ROW (FAB-Style Streamlined)
            // ═══════════════════════════════════════════════════════════════
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp * scaleFactor, vertical = 6.dp * scaleFactor),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Back FAB
                val backInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                    modifier = Modifier
                        .size(44.dp * scaleFactor)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = backInteraction,
                            indication = null
                        ) { onBack() }
                        .expressivePressScale(backInteraction)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.focus_back_to_home),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp * scaleFactor)
                        )
                    }
                }

                // Title Pill Capsule
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                    modifier = Modifier.padding(horizontal = 4.dp * scaleFactor)
                ) {
                    Text(
                        text = stringResource(R.string.focus_task_timer),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp * scaleFactor
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp * scaleFactor, vertical = 8.dp * scaleFactor)
                    )
                }

                // Focus history
                val historyInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                    modifier = Modifier
                        .size(44.dp * scaleFactor)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = historyInteraction,
                            indication = null
                        ) { onOpenHistory() }
                        .expressivePressScale(historyInteraction)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = stringResource(R.string.task_focus_history),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp * scaleFactor)
                        )
                    }
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // CUSTOM DURATION SLIDER BOTTOM SHEET
    // ═══════════════════════════════════════════════════════════════
    if (showCustomSheet) {
        CustomDurationBottomSheet(
            initialMinutes = selectedPresetMinutes,
            onDismiss = { timerViewModel.closeCustomDurationSheet() },
            onConfirm = { minutes -> timerViewModel.setCustomDurationMinutes(minutes) }
        )
    }
}

@Composable
private fun RipplePulseRing(scaleFactor: Float) {
    val infiniteTransition = rememberInfiniteTransition(label = "ripplePulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rippleScale"
    )

    Canvas(modifier = Modifier.fillMaxSize().scale(scale)) {
        val radius = (size.minDimension) / 2
        drawCircle(
            color = Color(0xFFA1C6FF).copy(alpha = 0.35f),
            radius = radius
        )
    }
}

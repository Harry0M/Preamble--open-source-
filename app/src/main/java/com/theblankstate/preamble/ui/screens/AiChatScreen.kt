package com.theblankstate.preamble.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import com.theblankstate.preamble.ui.screens.MorphPolygonShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.theblankstate.preamble.R
import com.theblankstate.preamble.ai.AiChatScreenViewModel
import com.theblankstate.preamble.ai.AiQuota
import com.theblankstate.preamble.ai.AiQuotaManager
import com.theblankstate.preamble.ui.components.markdown.MarkdownText
import com.theblankstate.preamble.data.ChatConversationPreview
import com.theblankstate.preamble.data.ChatMessageEntity
import com.theblankstate.preamble.data.UserProfileStore
import android.app.Activity
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import androidx.annotation.StringRes
import com.theblankstate.preamble.util.LocaleFormats

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiChatScreen(
    viewModel: AiChatScreenViewModel,
    showInternalHeader: Boolean = false,
    externalShowChatSheet: Boolean = false,
    onDismissChatSheet: () -> Unit = {},
    onClose: (() -> Unit)? = null,
    /** Opens the premium sheet. When null, the limit card omits the upgrade row. */
    onOpenPremium: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val messages by viewModel.messages.collectAsState()
    val visibleMessages = messages.orEmpty()
    val isHistoryReady by viewModel.isHistoryReady.collectAsState()
    val isSending by viewModel.isSending.collectAsState()
    val error by viewModel.error.collectAsState()
    val dismissedSuggestions by viewModel.dismissedSuggestions.collectAsState()
    val conversations by viewModel.conversations.collectAsState()
    val currentConversationId by viewModel.currentConversationId.collectAsState()

    var input by remember { mutableStateOf("") }
    var editingMessageId by remember { mutableStateOf<String?>(null) }
    var showChatSheet by remember { mutableStateOf(false) }

    LaunchedEffect(externalShowChatSheet) {
        if (externalShowChatSheet) {
            showChatSheet = true
            onDismissChatSheet()
        }
    }
    val tokensRemaining by viewModel.tokensRemaining.collectAsState()
    val isDailyLimitReached = error == "DAILY_LIMIT_REACHED" || tokensRemaining == 0
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // Quota is server-owned: how many messages are left and whether the user is
    // on Premium both come from the backend, never from the app.
    val quota by AiQuotaManager.quota.collectAsState()

    LaunchedEffect(Unit) { AiQuotaManager.refreshQuota(scope) }
    val showScrollToBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible < info.totalItemsCount - 1
        }
    }

    val applyChatSoftInputMode = remember(activity) {
        {
            val window = activity?.window
            val stateMode = window?.attributes?.softInputMode
                ?.and(WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE)
                ?: 0
            window?.setSoftInputMode(stateMode or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            Unit
        }
    }
    SideEffect { applyChatSoftInputMode() }

    DisposableEffect(activity, lifecycleOwner) {
        val window = activity?.window
        val previousSoftInputMode = window?.attributes?.softInputMode
        applyChatSoftInputMode()
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START ||
                event == androidx.lifecycle.Lifecycle.Event.ON_RESUME
            ) {
                applyChatSoftInputMode()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            previousSoftInputMode?.let { window?.setSoftInputMode(it) }
        }
    }

    // Instant jump to bottom when opening or loading conversation (no animation lag)
    LaunchedEffect(currentConversationId, isHistoryReady) {
        editingMessageId = null
        input = ""
        if (visibleMessages.isNotEmpty()) {
            listState.scrollToItem(visibleMessages.size - 1)
        }
    }

    // Smooth scroll to bottom only when actively sending a new message
    LaunchedEffect(visibleMessages.size, isSending) {
        if (visibleMessages.isNotEmpty() && isSending) {
            listState.animateScrollToItem(visibleMessages.size - 1)
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topHeaderOffset = if (showInternalHeader) statusBarTop + 60.dp else 44.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            if (messages == null || (visibleMessages.isEmpty() && !isHistoryReady)) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = topHeaderOffset))
            } else if (visibleMessages.isEmpty()) {
                EmptyChatPlaceholder(
                    modifier = Modifier.weight(1f).padding(top = topHeaderOffset),
                    onSuggestion = { suggestion ->
                        input = suggestion
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = topHeaderOffset, bottom = 96.dp)
                ) {
                    items(visibleMessages, key = { it.id }) { msg ->
                        MessageRow(
                            msg = msg,
                            dismissedSuggestions = dismissedSuggestions,
                            onEditUserMessage = { message ->
                                editingMessageId = message.id
                                input = message.content
                                viewModel.clearError()
                            },
                            onApproveSuggestion = { idx, args -> viewModel.approveTaskSuggestion(msg.id, idx, args) },
                            onDismissSuggestion = { idx -> viewModel.dismissSuggestion(msg.id, idx) },
                        )
                    }
                    if (isSending) {
                        item("typing") { TypingIndicator() }
                    }
                }
            }
        }

        if (error != null && error != "DAILY_LIMIT_REACHED") {
            AiChatErrorBanner(
                error = error!!,
                onDismiss = { viewModel.clearError() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(
                        bottom = when {
                            editingMessageId != null -> 112.dp
                            else -> 70.dp
                        }
                    ),
            )
        }

        AnimatedVisibility(
            visible = showScrollToBottom,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp)
                .padding(
                    bottom = when {
                        isDailyLimitReached -> 88.dp
                        error != null && error != "DAILY_LIMIT_REACHED" -> 128.dp
                        editingMessageId != null -> 118.dp
                        else -> 78.dp
                    }
                ),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable {
                        scope.launch {
                            val lastIndex = listState.layoutInfo.totalItemsCount - 1
                            if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
                        }
                    },
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = stringResource(R.string.ai_chat_go_to_bottom),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }

        val isImeVisible = WindowInsets.isImeVisible
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomFadeHeight = navBarBottom + if (isImeVisible) 80.dp else 98.dp

        // Bottom Soft Gradient Scrim / Fade (prevents messages from clashing with composer & bottom nav)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomFadeHeight)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.25f to MaterialTheme.colorScheme.surface.copy(alpha = 0.50f),
                        0.60f to MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        1.0f to MaterialTheme.colorScheme.surface
                    )
                )
        )

        if (isDailyLimitReached) {
            AiChatDailyLimitCard(
                quota = quota,
                onUpgrade = onOpenPremium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = if (isImeVisible) 8.dp else 12.dp),
            )
        } else {
            AiChatComposer(
                input = input,
                onInputChange = { input = it },
                isEditing = editingMessageId != null,
                onCancelEdit = {
                    editingMessageId = null
                    input = ""
                },
                isSending = isSending,
                onFocus = applyChatSoftInputMode,
                onSend = {
                    if (input.isNotBlank() && !isSending) {
                        val text = input.trim()
                        val editingId = editingMessageId
                        if (editingId != null) {
                            viewModel.editAndResend(editingId, text)
                        } else {
                            viewModel.send(text)
                        }
                        editingMessageId = null
                        input = ""
                        keyboard?.hide()
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = if (isImeVisible) 8.dp else 12.dp),
            )
        }

        // Top Soft Gradient Scrim / Fade (prevents messages from mixing with status bar & header)
        val headerFadeHeight = if (showInternalHeader) statusBarTop + 72.dp else statusBarTop + 24.dp
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(headerFadeHeight)
                .background(
                    Brush.verticalGradient(
                        0.0f to MaterialTheme.colorScheme.surface,
                        0.55f to MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        0.80f to MaterialTheme.colorScheme.surface.copy(alpha = 0.60f),
                        1.0f to Color.Transparent
                    )
                )
        )

        if (showInternalHeader) {
            AiChatHeader(
                onOpenChats = { showChatSheet = true },
                onClose = onClose,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding(),
            )
        }
    }

    if (showChatSheet) {
        ChatHistorySheet(
            conversations = conversations,
            currentConversationId = currentConversationId,
            onDismiss = { showChatSheet = false },
            onNewChat = {
                viewModel.newConversation()
                showChatSheet = false
            },
            onSelect = { cid ->
                viewModel.selectConversation(cid)
                showChatSheet = false
            },
            onDelete = { cid -> viewModel.deleteConversation(cid) },
        )
    }
}

@Composable
private fun AiChatErrorBanner(
    error: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The caller never shows this banner for DAILY_LIMIT_REACHED (the limit card
    // takes over). "Sign in to use AI features." is a sentinel from AiChatEngine.
    val errorDisplay = when (error) {
        "Sign in to use AI features." -> stringResource(R.string.ai_chat_sign_in_banner)
        else -> error
    }

    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            Modifier
                .clickable { onDismiss() }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                errorDisplay,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(R.string.ai_chat_tap_to_dismiss),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.92f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "expressivePressScale"
    )
    return this.scale(scale)
}

/**
 * Shown in place of the composer once today's messages are used up.
 *
 * There are exactly two ways forward now that the app serves no ads: upgrade, or
 * wait for the daily reset. The reset time comes from [quota] rather than being
 * hardcoded, so the copy stays truthful when limits are retuned from the
 * Firebase Console.
 */
@Composable
private fun AiChatDailyLimitCard(
    quota: AiQuota,
    onUpgrade: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val scaleFactor = (screenWidth.value / 360f).coerceIn(0.85f, 1.15f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp * scaleFactor),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f),
        tonalElevation = 1.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 16.dp * scaleFactor,
                vertical = 12.dp * scaleFactor,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp * scaleFactor),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp * scaleFactor),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(36.dp * scaleFactor),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = stringResource(R.string.ai_limit_title),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp * scaleFactor),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ai_limit_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp * scaleFactor,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (quota.isPro) {
                            stringResource(R.string.ai_limit_pro_resets, quota.resetAt)
                        } else {
                            stringResource(R.string.ai_limit_resets_at, quota.resetAt)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp * scaleFactor,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    )
                }
            }

            if (onUpgrade != null && !quota.isPro) {
                LimitActionButton(
                    label = stringResource(R.string.ai_premium_bigger_limit),
                    icon = Icons.Filled.AutoAwesome,
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                    scaleFactor = scaleFactor,
                    onClick = onUpgrade,
                )
            }
        }
    }
}

@Composable
private fun LimitActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    container: Color,
    content: Color,
    scaleFactor: Float,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp * scaleFactor))
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        shape = RoundedCornerShape(16.dp * scaleFactor),
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = 14.dp * scaleFactor,
                vertical = 10.dp * scaleFactor,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(17.dp * scaleFactor),
            )
            Spacer(Modifier.width(8.dp * scaleFactor))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 12.5.sp * scaleFactor,
                fontWeight = FontWeight.SemiBold,
                color = content,
            )
        }
    }
}

@Composable
private fun AiChatComposer(
    input: String,
    onInputChange: (String) -> Unit,
    isEditing: Boolean,
    onCancelEdit: () -> Unit,
    isSending: Boolean,
    onFocus: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val scaleFactor = (screenWidth.value / 360f).coerceIn(0.85f, 1.15f)

    val canSend = input.isNotBlank() && !isSending
    val sendInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp * scaleFactor),
    ) {
        if (isEditing) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier.align(Alignment.End),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp * scaleFactor, vertical = 6.dp * scaleFactor),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp * scaleFactor),
                ) {
                    Text(
                        stringResource(R.string.ai_chat_editing_question),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp * scaleFactor,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        stringResource(R.string.common_cancel),
                        modifier = Modifier.clickable { onCancelEdit() },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp * scaleFactor,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Text Input Bar with Pill Surface & Expressive Send Button
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 46.dp * scaleFactor)
                    .padding(start = 16.dp * scaleFactor, end = 6.dp * scaleFactor, top = 4.dp * scaleFactor, bottom = 4.dp * scaleFactor),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) onFocus()
                        },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.5.sp * scaleFactor
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (canSend) onSend()
                        },
                    ),
                    maxLines = 4,
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (input.isBlank()) {
                                Text(
                                    stringResource(R.string.ai_chat_input_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 13.5.sp * scaleFactor,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.58f),
                                )
                            }
                            innerTextField()
                        }
                    },
                )

                Surface(
                    onClick = { if (canSend) onSend() },
                    enabled = canSend,
                    shape = CircleShape,
                    color = if (canSend) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .padding(start = 6.dp * scaleFactor)
                        .size(36.dp * scaleFactor)
                        .expressivePressScale(sendInteraction)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.ai_chat_send),
                            modifier = Modifier.size(16.dp * scaleFactor),
                            tint = if (canSend) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
                        )
                    }
                }
            }
        }
    }
}

private fun solidThemeColor(color: Color, surface: Color): Color =
    color.compositeOver(surface).copy(alpha = 1f)

private fun readableThemeColor(background: Color, preferred: Color): Color {
    val solidPreferred = preferred.compositeOver(background).copy(alpha = 1f)
    val contrast = kotlin.math.abs(background.luminance() - solidPreferred.luminance())
    if (contrast >= 0.32f) return solidPreferred
    return if (background.luminance() > 0.55f) Color.Black else Color.White
}

@Composable
private fun AiChatHeader(
    onOpenChats: () -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (onClose != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable { onClose() },
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.common_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    com.theblankstate.preamble.ui.components.NotationIcon(
                        type = "half_dotted",
                        size = 14.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "Preamble AI",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .clickable { onOpenChats() },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.ChatBubbleOutline,
                    contentDescription = stringResource(R.string.ai_chat_chats),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatHistorySheet(
    conversations: List<ChatConversationPreview>,
    currentConversationId: String,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.ai_chat_chats),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.clickable { onNewChat() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            stringResource(R.string.ai_chat_new_chat),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (conversations.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.ai_chat_no_chats),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(conversations, key = { it.conversationId }) { convo ->
                        ChatConversationRow(
                            convo = convo,
                            selected = convo.conversationId == currentConversationId,
                            onSelect = { onSelect(convo.conversationId) },
                            onDelete = { onDelete(convo.conversationId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatConversationRow(
    convo: ChatConversationPreview,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .clickable { onSelect() }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier.size(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                com.theblankstate.preamble.ui.components.NotationIcon(
                    type = if (selected) "half_dotted" else "solid",
                    size = 16.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    conversationTitle(convo),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(
                        R.plurals.ai_chat_message_count,
                        convo.messageCount,
                        convo.messageCount,
                        formatConversationTime(convo.lastTimestamp),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Filled.DeleteForever,
                    contentDescription = stringResource(R.string.ai_chat_delete_chat),
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun conversationTitle(convo: ChatConversationPreview): String {
    val content = convo.lastContent?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
    if (content.isNotBlank()) return content.take(54)
    return stringResource(if (convo.conversationId == "default") R.string.ai_chat_default_chat else R.string.ai_chat_untitled_chat)
}

@Composable
private fun formatConversationTime(timestamp: Long): String {
    if (timestamp <= 0L) return stringResource(R.string.ai_chat_just_now)
    return LocaleFormats.format(timestamp, LocaleFormats.MONTH_DAY + LocaleFormats.TIME)
}

@Composable
private fun MessageRow(
    msg: ChatMessageEntity,
    dismissedSuggestions: Set<String> = emptySet(),
    onEditUserMessage: (ChatMessageEntity) -> Unit = {},
    onApproveSuggestion: (Int, Map<String, String>) -> Unit = { _, _ -> },
    onDismissSuggestion: (Int) -> Unit = {},
) {
    when (msg.role) {
        "user" -> UserBubble(msg, onEdit = { onEditUserMessage(msg) })
        "assistant" -> AssistantBubble(msg, dismissedSuggestions, onApproveSuggestion, onDismissSuggestion)
        "summary" -> SystemNote(stringResource(R.string.ai_chat_summary_note, msg.content.take(180)))
        else -> SystemNote(msg.content)
    }
}

@Composable
private fun UserBubble(
    msg: ChatMessageEntity,
    onEdit: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
            color = MaterialTheme.colorScheme.primary,
            tonalElevation = 2.dp,
            modifier = Modifier.padding(start = 56.dp),
        ) {
            Text(
                msg.content,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.bodyLarge,
                lineHeight = 22.sp,
            )
        }
        Row(
            modifier = Modifier
                .padding(top = 2.dp, end = 4.dp)
                .clickable { onEdit() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Icons.Filled.Edit,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            )
            Text(
                stringResource(R.string.common_edit),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun AssistantBubble(
    msg: ChatMessageEntity,
    dismissedSuggestions: Set<String>,
    onApproveSuggestion: (Int, Map<String, String>) -> Unit,
    onDismissSuggestion: (Int) -> Unit,
) {
    val context = LocalContext.current

    // Parse toolCalls JSON into typed buckets once
    val thinkingText = remember(msg.toolCalls) { extractThinking(msg.toolCalls) }
    val actionSteps = remember(msg.toolCalls, msg.toolResults) {
        parseToolSteps(msg.toolCalls ?: "", msg.toolResults)
            .filter { it.name !in setOf("thinking", "suggest_task") }
    }
    val suggestions = remember(msg.toolCalls) { extractSuggestions(msg.toolCalls) }
    val renderBlocks = remember(msg.renderBlocksJson) { parseRenderBlocks(msg.renderBlocksJson) }
    val renderBlocksIncludeSuggestions = remember(renderBlocks) {
        renderBlocks.any { it.type == "suggested_task" }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(end = 24.dp)) {

        // 1. Collapsible thinking (like Claude) — only for thinking-capable models
        if (!thinkingText.isNullOrBlank()) {
            ThinkingCollapsible(thinkingText)
            Spacer(Modifier.height(4.dp))
        }

        // 2. Task action chips (add/modify/delete/complete/list)
        if (renderBlocks.isEmpty() && actionSteps.isNotEmpty()) {
            ThinkingSection(actionSteps)
            Spacer(Modifier.height(8.dp))
        }

        if (renderBlocks.isNotEmpty()) {
            Text(
                "Preamble",
                modifier = Modifier.padding(bottom = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.6.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f),
            )
            RenderAssistantBlocks(
                messageId = msg.id,
                blocks = renderBlocks,
                dismissedSuggestions = dismissedSuggestions,
                onApproveSuggestion = onApproveSuggestion,
                onDismissSuggestion = onDismissSuggestion,
            )
            ResponseMetaRow(context = context, msg = msg)
            if (!renderBlocksIncludeSuggestions) {
                SuggestionList(
                    messageId = msg.id,
                    suggestions = suggestions,
                    dismissedSuggestions = dismissedSuggestions,
                    onApproveSuggestion = onApproveSuggestion,
                    onDismissSuggestion = onDismissSuggestion,
                )
            }
        } else {
            // 3. Main response text
            if (msg.content.isNotBlank()) {
                Text(
                    "Preamble",
                    modifier = Modifier.padding(bottom = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.6.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f),
                )
                SelectionContainer {
                    RichMarkdownText(
                        text = msg.content,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                ResponseMetaRow(context = context, msg = msg)
            }

            // 4. Task suggestions (approve / skip) — shown below response
            SuggestionList(
                messageId = msg.id,
                suggestions = suggestions,
                dismissedSuggestions = dismissedSuggestions,
                onApproveSuggestion = onApproveSuggestion,
                onDismissSuggestion = onDismissSuggestion,
            )
        }
    }
}

@Composable
private fun SuggestionList(
    messageId: String,
    suggestions: List<Map<String, String>>,
    dismissedSuggestions: Set<String>,
    onApproveSuggestion: (Int, Map<String, String>) -> Unit,
    onDismissSuggestion: (Int) -> Unit,
) {
    suggestions.forEachIndexed { idx, args ->
        val key = "$messageId:$idx"
        if (key !in dismissedSuggestions) {
            Spacer(Modifier.height(10.dp))
            SuggestionCard(
                args = args,
                onApprove = { onApproveSuggestion(idx, args) },
                onDismiss = { onDismissSuggestion(idx) },
            )
        }
    }
}

@Composable
private fun ResponseMetaRow(context: Context, msg: ChatMessageEntity) {
    if (msg.content.isBlank() && msg.modelUsed.isNullOrBlank() && msg.timestamp <= 0L) return
    Row(
        modifier = Modifier
            .padding(top = 2.dp)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (msg.content.isNotBlank()) {
            IconButton(
                onClick = {
                    val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clip.setPrimaryClip(ClipData.newPlainText("AI Response", msg.content))
                    Toast.makeText(context, context.getString(R.string.copied_toast), Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy),
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }
        com.theblankstate.preamble.ui.safety.ReportAiResponseButton(msg = msg)
        msg.modelUsed?.takeIf { it.isNotBlank() }?.let { ModelBadge(it) }
        if (msg.timestamp > 0L) {
            MetaBadge(formatConversationTime(msg.timestamp))
        }
    }
}

@Composable
private fun RenderAssistantBlocks(
    messageId: String,
    blocks: List<AiRenderBlock>,
    dismissedSuggestions: Set<String>,
    onApproveSuggestion: (Int, Map<String, String>) -> Unit,
    onDismissSuggestion: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block.type) {
                "answer", "table", "code", "checklist", "steps" -> {
                    block.markdown?.takeIf { it.isNotBlank() }?.let { markdown ->
                        SelectionContainer {
                            RichMarkdownText(
                                text = markdown,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                "task_list" -> TaskListRenderBlock(block)
                "suggested_task" -> {
                    val args = block.args.orEmpty().toMutableMap()
                    if (args["title"].isNullOrBlank()) args["title"] = block.title.orEmpty()
                    if (args["description"].isNullOrBlank()) args["description"] = block.subtitle.orEmpty()
                    val key = "$messageId:$index"
                    if (key !in dismissedSuggestions) {
                        SuggestionCard(
                            args = args,
                            onApprove = { onApproveSuggestion(index, args) },
                            onDismiss = { onDismissSuggestion(index) },
                        )
                    }
                }
                else -> StatusRenderCard(block)
            }
        }
    }
}

@Composable
private fun StatusRenderCard(block: AiRenderBlock) {
    val accent = when (block.status) {
        "error" -> MaterialTheme.colorScheme.error
        "warning" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .background(accent, CircleShape),
                )
                Text(
                    renderBlockTitle(block),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            block.subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(
                    localizedRenderText(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MetadataRow(block.items.orEmpty())
        }
    }
}

@Composable
private fun StructuredListBlock(block: AiRenderBlock, numbered: Boolean) {
    val items = block.items.orEmpty()
    if (items.isEmpty()) {
        block.markdown?.let {
            SelectionContainer {
                RichMarkdownText(text = it, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        return
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                block.title?.takeIf { it.isNotBlank() }?.let { localizedRenderText(it) }
                    ?: stringResource(if (numbered) R.string.ai_card_steps else R.string.ai_card_checklist),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            items.forEachIndexed { index, item ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (numbered) "${index + 1}." else "•",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        item.title.orEmpty(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskListRenderBlock(block: AiRenderBlock) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                block.title?.takeIf { it.isNotBlank() }?.let { localizedRenderText(it) }
                    ?: stringResource(R.string.ai_card_tasks),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val groups = block.groups.orEmpty()
            if (groups.isEmpty()) {
                block.markdown?.let {
                    SelectionContainer {
                        RichMarkdownText(text = it, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            } else {
                groups.forEach { group ->
                    Text(
                        localizedRenderText(group.title.orEmpty()),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    group.items.orEmpty().forEach { item ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val done = item.status == "done"
                            Text(
                                if (done) "✓" else "○",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (done) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                item.title.orEmpty(),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataRow(items: List<AiRenderItem>) {
    val visible = items.filter { !it.label.isNullOrBlank() && !it.value.isNullOrBlank() }
    if (visible.isEmpty()) return
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        visible.forEach { item ->
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
            ) {
                Text(
                    stringResource(
                        R.string.ai_card_metadata,
                        localizedRenderText(item.label.orEmpty()),
                        localizedMetadataValue(item.label.orEmpty(), item.value.orEmpty()),
                    ),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun renderBlockTitle(block: AiRenderBlock): String {
    block.title?.takeIf { it.isNotBlank() }?.let { return localizedRenderText(it) }
    return stringResource(
        when (block.type) {
            "task_created" -> R.string.ai_card_task_created
            "reminder_set" -> R.string.ai_card_reminder_set
            "task_updated" -> R.string.ai_card_task_updated
            "task_completed" -> R.string.ai_card_task_completed
            "task_deleted" -> R.string.ai_card_task_deleted
            "memory_saved" -> R.string.ai_card_memory_saved
            "memory_updated" -> R.string.ai_card_memory_updated
            else -> R.string.ai_card_result
        }
    )
}

private data class AiRenderEnvelope(
    val version: Int? = null,
    val blocks: List<AiRenderBlock>? = null,
)

private data class AiRenderBlock(
    val type: String = "answer",
    val title: String? = null,
    val subtitle: String? = null,
    val status: String? = null,
    val markdown: String? = null,
    val items: List<AiRenderItem>? = null,
    val groups: List<AiRenderGroup>? = null,
    val args: Map<String, String>? = null,
)

private data class AiRenderGroup(
    val title: String? = null,
    val items: List<AiRenderItem>? = null,
)

private data class AiRenderItem(
    val title: String? = null,
    val label: String? = null,
    val value: String? = null,
    val status: String? = null,
)

private fun parseRenderBlocks(json: String?): List<AiRenderBlock> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        com.google.gson.Gson().fromJson(json, AiRenderEnvelope::class.java)
            ?.blocks
            .orEmpty()
            .filter { it.type.isNotBlank() }
    }.getOrDefault(emptyList())
}

@Composable
private fun MetaBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ModelBadge(model: String) {
    val short = when {
        model.contains("flash-lite") -> "Flash Lite"
        model.contains("gemini-2.5-flash") -> "Flash"
        model.contains("gemini-2.5-pro") -> "Pro"
        model.contains("mistral-medium") -> "Mistral M"
        model.contains("mistral-small") -> "Mistral S"
        model.equals("gemini", ignoreCase = true) -> "Gemini"
        model.equals("mistral", ignoreCase = true) -> "Mistral"
        else -> model.take(20)
    }
    MetaBadge(short)
}

// ───────────── Helpers: parse toolCalls JSON into typed buckets ─────────────

private fun extractThinking(toolCallsJson: String?): String? {
    if (toolCallsJson.isNullOrBlank()) return null
    return runCatching {
        val arr = com.google.gson.JsonParser.parseString(toolCallsJson).asJsonArray
        arr.firstOrNull { it.asJsonObject.get("name")?.asString == "thinking" }
            ?.asJsonObject?.getAsJsonObject("args")?.get("text")?.asString
    }.getOrNull()
}

private fun extractSuggestions(toolCallsJson: String?): List<Map<String, String>> {
    if (toolCallsJson.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = com.google.gson.JsonParser.parseString(toolCallsJson).asJsonArray
        arr.filter { it.asJsonObject.get("name")?.asString == "suggest_task" }
            .mapNotNull { el ->
                val argsObj = el.asJsonObject.getAsJsonObject("args") ?: return@mapNotNull null
                argsObj.entrySet().associate { (k, v) ->
                    k to if (v.isJsonPrimitive) v.asString else v.toString()
                }
            }
    }.getOrDefault(emptyList())
}

// ───────────── Thinking / Tool Calls Section ─────────────

/** Tool names are protocol; unknown ones are shown humanized, as before. */
@Composable
private fun toolDisplayName(name: String): String = when (name) {
    "list_tasks" -> stringResource(R.string.ai_tool_list_tasks)
    "add_task" -> stringResource(R.string.ai_tool_add_task)
    "modify_task" -> stringResource(R.string.ai_tool_modify_task)
    "delete_task" -> stringResource(R.string.ai_tool_delete_task)
    "complete_task" -> stringResource(R.string.ai_tool_complete_task)
    "set_reminder" -> stringResource(R.string.ai_tool_set_reminder)
    else -> name.replace("_", " ").replaceFirstChar { it.uppercase() }
}

/** One line per executed tool: what it did and on what, as one sentence. */
@Composable
private fun toolStepLine(step: ToolStep): String {
    val title = step.args["title"]?.takeIf { it.isNotBlank() }
    return when (step.name) {
        "list_tasks" -> step.args["date"]?.let { stringResource(R.string.ai_tool_list_tasks_for, it) }
            ?: stringResource(R.string.ai_tool_list_tasks_today)
        "add_task" -> title?.let { stringResource(R.string.ai_tool_add_task_titled, it) } ?: toolDisplayName(step.name)
        "modify_task" -> title?.let { stringResource(R.string.ai_tool_modify_task_titled, it) } ?: toolDisplayName(step.name)
        "delete_task" -> title?.let { stringResource(R.string.ai_tool_delete_task_titled, it) } ?: toolDisplayName(step.name)
        "complete_task" -> title?.let { stringResource(R.string.ai_tool_complete_task_titled, it) } ?: toolDisplayName(step.name)
        "set_reminder" -> title?.let { stringResource(R.string.ai_tool_set_reminder_titled, it) } ?: toolDisplayName(step.name)
        else -> {
            val summary = step.args.entries.joinToString(", ") { "${it.key}: ${it.value}" }
            val display = toolDisplayName(step.name)
            if (summary.isNotBlank()) "$display $summary" else display
        }
    }
}

private data class ToolStep(
    val name: String,
    val result: String,
    val args: Map<String, String> = emptyMap(),
)

private fun parseToolSteps(toolCallsJson: String, toolResultsJson: String?): List<ToolStep> {
    return runCatching {
        val parsed = com.google.gson.JsonParser.parseString(toolCallsJson)
        if (!parsed.isJsonArray) return@runCatching emptyList()
        val arr = parsed.asJsonArray
        // Try parsing results
        val results = toolResultsJson?.let {
            runCatching {
                val r = com.google.gson.JsonParser.parseString(it)
                if (r.isJsonArray) r.asJsonArray else null
            }.getOrNull()
        }
        arr.mapIndexed { idx, el ->
            val obj = el.asJsonObject
            val fnName = obj.get("name")?.asString ?: "tool"
            val args = mutableMapOf<String, String>()
            obj.getAsJsonObject("args")?.entrySet()?.forEach { (k, v) ->
                args[k] = if (v.isJsonPrimitive) v.asString else v.toString()
            }
            val result = results?.let { r ->
                if (idx < r.size()) {
                    val rObj = r[idx].asJsonObject
                    rObj.get("result")?.asString ?: ""
                } else ""
            } ?: ""
            ToolStep(fnName, result, args)
        }
    }.getOrDefault(emptyList())
}

// Collapsible "Thought for a moment" block — like Claude
@Composable
private fun ThinkingCollapsible(thinkingText: String) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Filled.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f),
            )
            Text(
                stringResource(if (expanded) R.string.ai_chat_thinking else R.string.ai_chat_thought_for_a_moment),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.8f),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            )
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically(), exit = shrinkVertically()) {
            androidx.compose.material3.Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            ) {
                SelectionContainer {
                    Text(
                        thinkingText,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}

// Suggestion card with approve / skip
@Composable
private fun SuggestionCard(
    args: Map<String, String>,
    onApprove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = args["title"] ?: return
    val description = args["description"]
    val tags = args["tags"]?.split("|")?.firstOrNull()
    val priority = args["priority"]?.toIntOrNull() ?: 0
    val deadlineTime = args["deadline_time"]
    val recurrence = args["recurrence"]
    val isHabit = args["is_habit"]?.lowercase() == "true"
    val isEvent = args["is_event"]?.lowercase() == "true"
    val eventIcon = args["event_icon"]
    val eventColor = args["event_color"]?.let {
        runCatching {
            val hex = it.trimStart('#')
            Color(android.graphics.Color.parseColor("#$hex"))
        }.getOrNull()
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.97f else 1f, label = "suggest_press")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .scale(scale),
    ) {
        Text(
            stringResource(R.string.ai_chat_suggested_task),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 4.dp),
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            tonalElevation = 0.dp,
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {

                // Title row with optional event icon or priority
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isEvent && !eventIcon.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(
                                    eventColor?.copy(alpha = 0.2f)
                                        ?: MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(eventIcon, style = MaterialTheme.typography.bodyMedium)
                        }
                    } else if (isHabit) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f),
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("🔥", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(
                        title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (priority >= 2) {
                        val priColor = if (priority == 3) Color(0xFFE53935) else Color(0xFFFF9800)
                        Text(
                            "P$priority",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = priColor,
                        )
                    }
                }

                // Description
                if (!description.isNullOrBlank()) {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                // Metadata pills row
                val hasMeta = !tags.isNullOrBlank() || !deadlineTime.isNullOrBlank() ||
                    !recurrence.isNullOrBlank() || isHabit || isEvent
                if (hasMeta) {
                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Tag pill
                        tags?.takeIf { it.isNotBlank() }?.let { tag ->
                            SuggestionPill(label = "#$tag")
                        }
                        // Time pill
                        deadlineTime?.takeIf { it.isNotBlank() }?.let { t ->
                            SuggestionPill(label = "⏰ $t")
                        }
                        // Recurrence pill
                        recurrence?.takeIf { it.isNotBlank() }?.let { r ->
                            val label = when (r) {
                                "daily" -> stringResource(if (isHabit) R.string.ai_chat_pill_habit else R.string.ai_chat_pill_daily)
                                "weekly" -> stringResource(R.string.ai_chat_pill_weekly)
                                "monthly" -> stringResource(R.string.ai_chat_pill_monthly)
                                "rollover" -> stringResource(R.string.ai_chat_pill_rollover)
                                else -> "🔁 $r"
                            }
                            SuggestionPill(label = label)
                        }
                        // Event type pill (if is_event but no recurrence)
                        if (isEvent && recurrence.isNullOrBlank()) {
                            SuggestionPill(label = stringResource(R.string.ai_chat_pill_event))
                        }
                    }
                }

                // Action buttons
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        stringResource(R.string.ai_chat_add_suggested_task),
                        modifier = Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                        ) { onApprove() },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.common_dismiss),
                        modifier = Modifier.clickable { onDismiss() },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestionPill(label: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ThinkingSection(steps: List<ToolStep>) {
    if (steps.isEmpty()) return

    // Single task action → structured inline card (no expand needed)
    if (steps.size == 1 && steps[0].name in setOf("add_task", "modify_task", "delete_task", "complete_task")) {
        InlineTaskActionRow(steps[0])
        Spacer(Modifier.height(6.dp))
        return
    }

    // Multi-tool or non-task action → borderless collapsible hint
    var expanded by remember { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Filled.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f),
            )
            Text(
                steps.map { toolDisplayName(it.name) }.joinToString(" · ").take(80),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            Column(Modifier.padding(start = 19.dp, bottom = 6.dp)) {
                steps.forEach { step ->
                    Row(
                        modifier = Modifier.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        )
                        Column {
                            Text(
                                toolStepLine(step),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (step.result.isNotBlank()) {
                                Text(
                                    localizedRenderText(step.result),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}

// Inline card for a single task creation/modification/completion
@Composable
private fun InlineTaskActionRow(step: ToolStep) {
    val (actionLabel, dotColor) = when (step.name) {
        "add_task" -> stringResource(R.string.ai_card_added) to MaterialTheme.colorScheme.primary
        "modify_task" -> stringResource(R.string.ai_chat_action_updated) to MaterialTheme.colorScheme.secondary
        "delete_task" -> stringResource(R.string.ai_chat_action_deleted) to MaterialTheme.colorScheme.error
        "complete_task" -> stringResource(R.string.ai_chat_action_completed) to MaterialTheme.colorScheme.tertiary
        else -> toolDisplayName(step.name) to MaterialTheme.colorScheme.onSurfaceVariant
    }
    // The four task tools summarized their args as the quoted title, so the
    // title comes straight from args.
    val title = step.args["title"]?.takeIf { it.isNotBlank() }
    val time = step.args["deadline_time"]
    val tagsRaw = step.args["tags"]
    val priority = step.args["priority"]?.toIntOrNull() ?: 0

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor.copy(alpha = 0.75f), CircleShape)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = dotColor.copy(alpha = 0.8f),
                fontWeight = FontWeight.SemiBold,
            )
            if (!title.isNullOrBlank()) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 2.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!time.isNullOrBlank() || !tagsRaw.isNullOrBlank() || priority > 0) {
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    time?.takeIf { it.isNotBlank() }?.let { TimeCapsule(it) }
                    tagsRaw?.split(",")?.take(3)?.forEach { tag ->
                        val trimmed = tag.trim()
                        if (trimmed.isNotBlank()) TagCapsule(trimmed)
                    }
                    if (priority > 0) PriorityCapsule(priority)
                }
            }
        }
    }
}

@Composable
private fun TimeCapsule(time: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
    ) {
        Text(
            "⏰ $time",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TagCapsule(tag: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
    ) {
        Text(
            tag,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun PriorityCapsule(priority: Int) {
    val (label, color) = when (priority) {
        3 -> stringResource(R.string.ai_chat_priority_high) to MaterialTheme.colorScheme.error
        2 -> stringResource(R.string.ai_chat_priority_medium) to MaterialTheme.colorScheme.primary
        else -> stringResource(R.string.ai_chat_priority_low) to MaterialTheme.colorScheme.secondary
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = color.copy(alpha = 0.10f),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SystemNote(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(8.dp),
        )
    }
}

@Composable
private fun TypingIndicator() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = 24.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.theblankstate.preamble.ui.components.NotationIcon(
            type = "half_dotted",
            size = 14.dp,
            color = MaterialTheme.colorScheme.primary,
            spinning = true,
        )
        Text(
            stringResource(R.string.ai_chat_typing),
            modifier = Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WigglingMaterialShapeHeader(scaleFactor: Float) {
    val shapeColor = MaterialTheme.colorScheme.secondaryContainer

    val morph = remember {
        Morph(
            start = RoundedPolygon.star(
                numVerticesPerRadius = 6,
                innerRadius = 0.65f,
                rounding = CornerRounding(0.25f),
            ),
            end = RoundedPolygon(
                numVertices = 8,
                rounding = CornerRounding(0.35f),
            ),
        )
    }
    val transition = rememberInfiniteTransition(label = "chatSetupWiggle")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "chatSetupMorphProgress",
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000),
            repeatMode = RepeatMode.Restart,
        ),
        label = "chatSetupRotation",
    )

    Box(
        modifier = Modifier
            .size(100.dp * scaleFactor)
            .clip(MorphPolygonShape(morph, progress, rotation))
            .background(shapeColor),
        contentAlignment = Alignment.Center,
    ) {
        com.theblankstate.preamble.ui.components.NotationIcon(
            type = "half_dotted",
            size = 40.dp * scaleFactor,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            spinning = true,
        )
    }
}

private data class AiSuggestionItem(@StringRes val text: Int, val notationType: String)

private val AI_CHAT_50_SUGGESTIONS = listOf(
    AiSuggestionItem(R.string.ai_sugg_01, "solid"),
    AiSuggestionItem(R.string.ai_sugg_02, "solid"),
    AiSuggestionItem(R.string.ai_sugg_03, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_04, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_05, "solid"),
    AiSuggestionItem(R.string.ai_sugg_06, "solid"),
    AiSuggestionItem(R.string.ai_sugg_07, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_08, "solid"),
    AiSuggestionItem(R.string.ai_sugg_09, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_10, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_11, "solid"),
    AiSuggestionItem(R.string.ai_sugg_12, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_13, "solid"),
    AiSuggestionItem(R.string.ai_sugg_14, "solid"),
    AiSuggestionItem(R.string.ai_sugg_15, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_16, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_17, "solid"),
    AiSuggestionItem(R.string.ai_sugg_18, "solid"),
    AiSuggestionItem(R.string.ai_sugg_19, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_20, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_21, "solid"),
    AiSuggestionItem(R.string.ai_sugg_22, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_23, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_24, "solid"),
    AiSuggestionItem(R.string.ai_sugg_25, "solid"),
    AiSuggestionItem(R.string.ai_sugg_26, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_27, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_28, "solid"),
    AiSuggestionItem(R.string.ai_sugg_29, "solid"),
    AiSuggestionItem(R.string.ai_sugg_30, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_31, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_32, "solid"),
    AiSuggestionItem(R.string.ai_sugg_33, "solid"),
    AiSuggestionItem(R.string.ai_sugg_34, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_35, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_36, "solid"),
    AiSuggestionItem(R.string.ai_sugg_37, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_38, "solid"),
    AiSuggestionItem(R.string.ai_sugg_39, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_40, "solid"),
    AiSuggestionItem(R.string.ai_sugg_41, "solid"),
    AiSuggestionItem(R.string.ai_sugg_42, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_43, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_44, "solid"),
    AiSuggestionItem(R.string.ai_sugg_45, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_46, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_47, "solid"),
    AiSuggestionItem(R.string.ai_sugg_48, "solid"),
    AiSuggestionItem(R.string.ai_sugg_49, "half_dotted"),
    AiSuggestionItem(R.string.ai_sugg_50, "fully_dotted"),
    AiSuggestionItem(R.string.ai_sugg_51, "solid"),
    AiSuggestionItem(R.string.ai_sugg_52, "solid")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatPlaceholder(modifier: Modifier = Modifier, onSuggestion: (String) -> Unit) {
    val context = LocalContext.current
    val name = remember { UserProfileStore.load(context).name?.takeIf { it.isNotBlank() } }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val scaleFactor = (screenWidth.value / 360f).coerceIn(0.85f, 1.15f)

    val motivationalList = remember {
        listOf(
            R.string.ai_chat_motto_1_title to R.string.ai_chat_motto_1_body,
            R.string.ai_chat_motto_2_title to R.string.ai_chat_motto_2_body,
            R.string.ai_chat_motto_3_title to R.string.ai_chat_motto_3_body,
            R.string.ai_chat_motto_4_title to R.string.ai_chat_motto_4_body,
        )
    }
    val motivational = remember { motivationalList.random() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp * scaleFactor)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.height(50.dp * scaleFactor))

        // Wiggling Morphing Material Shape Header (same as Plan Day Init screen!)
        WigglingMaterialShapeHeader(scaleFactor = scaleFactor)

        Spacer(modifier = Modifier.height(20.dp * scaleFactor))

        // Dynamic Energetic Title (without hand emoji)
        Text(
            text = if (name != null) stringResource(R.string.ai_chat_greeting_named, name, stringResource(motivational.first))
            else stringResource(motivational.first),
            fontWeight = FontWeight.Black,
            fontSize = 20.sp * scaleFactor,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp * scaleFactor))

        // Dynamic Motivational Subtitle
        Text(
            text = stringResource(motivational.second),
            fontSize = 12.sp * scaleFactor,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp * scaleFactor)
        )

        Spacer(modifier = Modifier.height(24.dp * scaleFactor))

        // Sample 6 random suggestions from the 50+ variant pool
        val suggestions = remember { AI_CHAT_50_SUGGESTIONS.shuffled().take(6) }

        // FlowRow staggered horizontal chips layout matching:
        //   ----------
        //   -- ----  ---
        // ----------------
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.spacedBy(10.dp * scaleFactor),
            modifier = Modifier.fillMaxWidth()
        ) {
            for (s in suggestions) {
                val suggestionInteraction = remember { MutableInteractionSource() }
                val suggestionText = stringResource(s.text)
                Surface(
                    onClick = { onSuggestion(suggestionText) },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.70f),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .padding(horizontal = 4.dp * scaleFactor)
                        .expressivePressScale(suggestionInteraction),
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = 14.dp * scaleFactor,
                            vertical = 10.dp * scaleFactor
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp * scaleFactor),
                    ) {
                        com.theblankstate.preamble.ui.components.NotationIcon(
                            type = s.notationType,
                            size = 14.dp * scaleFactor,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            suggestionText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.sp * scaleFactor,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp * scaleFactor),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(150.dp * scaleFactor))
    }
}

// ───────────── Rich Markdown Text ─────────────

/**
 * Renders assistant prose. The markdown work itself lives in
 * [com.theblankstate.preamble.ui.components.markdown.MarkdownText]; this wrapper
 * only strips the `[SUGGEST:{…}]` control markers the model appends, which are
 * consumed by the suggestion cards and must never reach the screen.
 */
@Composable
private fun RichMarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val cleaned = remember(text) { stripSuggestionMarkers(text) }
    if (cleaned.isBlank()) return
    MarkdownText(text = cleaned, modifier = modifier, color = color)
}

// Every closing brace and bracket is escaped on purpose. Android's regex engine is
// ICU, which rejects a `}` or `]` that closes nothing — it throws
// PatternSyntaxException while this file's top-level properties initialize, so the
// screen dies on open. The JVM accepts the unescaped form, which is why the build
// and the JVM tests never caught it.
private val SUGGEST_MARKER = Regex("""\[SUGGEST:\s*\{[\s\S]*?\}\s*\]""")

private fun stripSuggestionMarkers(raw: String): String =
    SUGGEST_MARKER.replace(raw, "")
        // A stripped marker can leave a dangling blank run behind it.
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()

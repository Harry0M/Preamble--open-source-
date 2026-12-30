package com.theblankstate.preamble.ui.safety

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.theblankstate.preamble.R
import com.theblankstate.preamble.ai.ChatRepository
import com.theblankstate.preamble.data.ChatMessageEntity
import com.theblankstate.preamble.safety.SafetyRepository
import kotlinx.coroutines.launch

/** reportAiResponse reasons (functions/src/safety-policy.ts AI_REASONS), in display order. */
private val AI_REASONS: List<Pair<String, Int>> = listOf(
    "harmful" to R.string.ai_reason_harmful,
    "hateful" to R.string.ai_reason_hateful,
    "sexual" to R.string.ai_reason_sexual,
    "false" to R.string.ai_reason_false,
    "privacy" to R.string.ai_reason_privacy,
    "other" to R.string.ai_reason_other
)

/** Server limits (AI_RESPONSE_MAX and AI_PROMPT_MAX in functions/src/safety-policy.ts). */
private const val RESPONSE_TEXT_MAX = 8000
private const val PROMPT_TEXT_MAX = 2000

/** Flag button next to an AI response's copy button. Hidden while the response streams. */
@Composable
fun ReportAiResponseButton(msg: ChatMessageEntity) {
    if (msg.isStreaming) return
    var showSheet by remember { mutableStateOf(false) }
    IconButton(onClick = { showSheet = true }, modifier = Modifier.size(30.dp)) {
        Icon(
            imageVector = Icons.Outlined.Flag,
            contentDescription = stringResource(R.string.ai_report_response),
            modifier = Modifier.size(15.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
    }
    if (showSheet) ReportAiResponseSheet(msg = msg, onDismiss = { showSheet = false })
}

/**
 * Reports one AI response. The report carries the response, the user message
 * just before it and the model, so the team can review what was generated.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportAiResponseSheet(msg: ChatMessageEntity, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var reason by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = { if (!sending) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.ai_report_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.ai_report_reason_heading),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ReasonList(reasons = AI_REASONS, selected = reason, onSelect = { reason = it })

            OutlinedTextField(
                value = details,
                onValueChange = { details = it.take(REPORT_DETAILS_MAX) },
                label = { Text(stringResource(R.string.ai_report_details_hint)) },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = stringResource(R.string.ai_report_privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp)
            )

            Button(
                enabled = reason != null && !sending,
                onClick = {
                    val chosen = reason ?: return@Button
                    sending = true
                    val app = context.applicationContext
                    safetyScope(context).launch {
                        val promptText = runCatching {
                            ChatRepository.get(app).snapshot(msg.conversationId)
                                .lastOrNull { it.role == "user" && it.timestamp < msg.timestamp }
                                ?.content
                                ?.take(PROMPT_TEXT_MAX)
                        }.getOrNull()
                        val result = SafetyRepository.reportAiResponse(
                            conversationId = msg.conversationId,
                            messageId = msg.id,
                            responseText = msg.content.ifBlank { msg.renderBlocksJson.orEmpty() }.take(RESPONSE_TEXT_MAX),
                            promptText = promptText,
                            model = msg.modelUsed,
                            reason = chosen,
                            details = details
                        )
                        sending = false
                        val message = if (result.isSuccess) R.string.ai_report_sent else R.string.ai_report_failed
                        Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
                        if (result.isSuccess) onDismiss()
                    }
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (sending) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.ai_report_submit), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

package com.theblankstate.preamble.ui.safety

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.theblankstate.preamble.R
import com.theblankstate.preamble.safety.SafetyRepository
import kotlinx.coroutines.launch

/** submitAbuseReport reasons (functions/src/safety-policy.ts ABUSE_REASONS), in display order. */
private val ABUSE_REASONS: List<Pair<String, Int>> = listOf(
    "harassment" to R.string.safety_reason_harassment,
    "hate" to R.string.safety_reason_hate,
    "sexual" to R.string.safety_reason_sexual,
    "violence" to R.string.safety_reason_violence,
    "spam" to R.string.safety_reason_spam,
    "impersonation" to R.string.safety_reason_impersonation,
    "illegal" to R.string.safety_reason_illegal,
    "other" to R.string.safety_reason_other
)

/** The server keeps at most this many characters of details (DETAILS_MAX). */
internal const val REPORT_DETAILS_MAX = 1000

/**
 * Reports a person, or a shared task or circle through its admin. The server
 * snapshots the shared content, so the report survives the content's deletion.
 * "Also block this person" starts checked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportUserSheet(
    target: SafetyTarget,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.safety_report_user_title, target.displayName)
) {
    val context = LocalContext.current
    var reason by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf("") }
    var alsoBlock by remember { mutableStateOf(true) }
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
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.safety_report_reason_heading),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ReasonList(reasons = ABUSE_REASONS, selected = reason, onSelect = { reason = it })

            OutlinedTextField(
                value = details,
                onValueChange = { details = it.take(REPORT_DETAILS_MAX) },
                label = { Text(stringResource(R.string.safety_report_details_hint)) },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = alsoBlock, role = Role.Checkbox, onValueChange = { alsoBlock = it })
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = alsoBlock, onCheckedChange = null)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.safety_report_also_block),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                enabled = reason != null && !sending,
                onClick = {
                    val chosen = reason ?: return@Button
                    sending = true
                    val app = context.applicationContext
                    safetyScope(context).launch {
                        val result = SafetyRepository.reportUser(
                            reportedUid = target.uid,
                            contextType = target.contextType,
                            contextId = target.contextId,
                            reason = chosen,
                            details = details,
                            alsoBlock = alsoBlock
                        )
                        sending = false
                        val message = if (result.isSuccess) R.string.safety_report_sent else R.string.safety_report_failed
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
                    Text(stringResource(R.string.safety_report_submit), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Single-choice reason list shared by the user and AI report sheets. */
@Composable
internal fun ReasonList(
    reasons: List<Pair<String, Int>>,
    selected: String?,
    onSelect: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        reasons.forEach { (key, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = selected == key, role = Role.RadioButton, onClick = { onSelect(key) })
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = selected == key, onClick = null)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

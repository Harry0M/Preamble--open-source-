package com.theblankstate.preamble.ui.safety

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.theblankstate.preamble.PreambleApplication
import com.theblankstate.preamble.R
import com.theblankstate.preamble.safety.SafetyRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The person a report or block is about, and where the user met them.
 * [contextType] and [contextId] follow the submitAbuseReport contract.
 */
data class SafetyTarget(
    val uid: String,
    val name: String,
    val preambleId: String,
    val contextType: String,
    val contextId: String? = null
) {
    val displayName: String get() = name.ifBlank { preambleId }

    companion object {
        const val CONTEXT_FRIEND = "friend"
        const val CONTEXT_FRIEND_REQUEST = "friend_request"
        const val CONTEXT_SHARED_TASK = "shared_task"
        const val CONTEXT_CIRCLE = "circle"
    }
}

/**
 * Report and block calls run on the application scope: a blocked friend's card
 * leaves the screen as soon as the server removes the friendship, and that must
 * not cancel the call or its confirmation toast.
 */
internal fun safetyScope(context: Context): CoroutineScope =
    (context.applicationContext as PreambleApplication).appScope

/** Report and Block buttons for a friend's expanded card. */
@Composable
fun SafetyActionsRow(target: SafetyTarget, modifier: Modifier = Modifier) {
    var showReport by remember { mutableStateOf(false) }
    var showBlock by remember { mutableStateOf(false) }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = { showReport = true }) {
            Icon(Icons.Outlined.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.safety_report))
        }
        TextButton(
            onClick = { showBlock = true },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) {
            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.safety_block))
        }
    }

    if (showReport) ReportUserSheet(target = target, onDismiss = { showReport = false })
    if (showBlock) BlockConfirmDialog(target = target, onDismiss = { showBlock = false })
}

/** A More options menu with Report and Block, for compact rows such as friend requests. */
@Composable
fun SafetyOverflowButton(target: SafetyTarget, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var showBlock by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.safety_more_options),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.safety_report)) },
                leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null) },
                onClick = {
                    expanded = false
                    showReport = true
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.safety_block), color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                },
                onClick = {
                    expanded = false
                    showBlock = true
                }
            )
        }
    }

    if (showReport) ReportUserSheet(target = target, onDismiss = { showReport = false })
    if (showBlock) BlockConfirmDialog(target = target, onDismiss = { showBlock = false })
}

/** Confirms a block, explains what it does, then calls setUserBlocked. */
@Composable
fun BlockConfirmDialog(target: SafetyTarget, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var working by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        icon = { Icon(Icons.Default.Block, contentDescription = null) },
        title = { Text(stringResource(R.string.safety_block_dialog_title, target.displayName)) },
        text = { Text(stringResource(R.string.safety_block_dialog_body)) },
        confirmButton = {
            TextButton(
                enabled = !working,
                onClick = {
                    working = true
                    val app = context.applicationContext
                    safetyScope(context).launch {
                        val result = SafetyRepository.setBlocked(target.uid, blocked = true)
                        working = false
                        val message = if (result.isSuccess) {
                            app.getString(R.string.safety_blocked_toast, target.displayName)
                        } else {
                            app.getString(R.string.safety_block_failed)
                        }
                        Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
                        if (result.isSuccess) onDismiss()
                    }
                }
            ) {
                if (working) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text = stringResource(R.string.safety_block_confirm),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !working, onClick = onDismiss) {
                Text(stringResource(R.string.delete_account_cancel))
            }
        }
    )
}

/**
 * Who do you want to report or block? Lists the people of a shared task or a
 * circle (never the viewer), each with Report and Block.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SafetyPeopleSheet(people: List<SafetyTarget>, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.safety_pick_person_heading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            people.forEachIndexed { index, person ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = person.displayName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    SafetyActionsRow(target = person)
                }
            }
        }
    }
}

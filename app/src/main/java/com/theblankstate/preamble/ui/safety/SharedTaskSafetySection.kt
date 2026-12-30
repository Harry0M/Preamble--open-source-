package com.theblankstate.preamble.ui.safety

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.theblankstate.preamble.R
import com.theblankstate.preamble.data.Task

/**
 * Safety actions at the end of a shared task's collaborator list: report the
 * task (through its admin) when the viewer is not the admin, and report or
 * block any other member.
 */
@Composable
fun SharedTaskSafetySection(task: Task, currentUserUid: String?) {
    if (currentUserUid == null) return
    val adminUid = task.collabAdminUid ?: return
    val adminName = task.collabAdminName.orEmpty()
    val isAdmin = adminUid == currentUserUid

    val people = remember(task.id, adminUid, adminName, task.collabAssigneesJson, currentUserUid) {
        buildList {
            if (!isAdmin) add(SafetyTarget(adminUid, adminName, "", SafetyTarget.CONTEXT_SHARED_TASK, task.id))
            task.collabAssignees
                .filter { it.uid != currentUserUid && it.uid != adminUid }
                .forEach { add(SafetyTarget(it.uid, it.name, "", SafetyTarget.CONTEXT_SHARED_TASK, task.id)) }
        }
    }
    if (people.isEmpty()) return

    var showTaskReport by remember { mutableStateOf(false) }
    var showPeople by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = stringResource(R.string.safety_section_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp, bottom = 2.dp)
        )
        if (!isAdmin) {
            TextButton(onClick = { showTaskReport = true }) {
                Icon(Icons.Outlined.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.safety_report_task_title))
            }
        }
        TextButton(onClick = { showPeople = true }) {
            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.safety_report_or_block_member))
        }
    }

    if (showTaskReport) {
        ReportUserSheet(
            target = SafetyTarget(adminUid, adminName, "", SafetyTarget.CONTEXT_SHARED_TASK, task.id),
            title = stringResource(R.string.safety_report_task_title),
            onDismiss = { showTaskReport = false }
        )
    }
    if (showPeople) SafetyPeopleSheet(people = people, onDismiss = { showPeople = false })
}

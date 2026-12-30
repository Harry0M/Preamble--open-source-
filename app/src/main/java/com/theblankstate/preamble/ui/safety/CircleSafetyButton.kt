package com.theblankstate.preamble.ui.safety

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.theblankstate.preamble.R

/**
 * Flag button for a circle's top bar. Its sheet reports the circle (through its
 * admin) when the viewer is not the admin, and lets the viewer report or block
 * any other member. [members] are (uid, name) pairs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CircleSafetyButton(
    circleId: String,
    circleName: String,
    adminUid: String,
    members: List<Pair<String, String>>,
    scaleFactor: Float = 1f
) {
    val currentUid = FirebaseAuth.getInstance().currentUser?.uid ?: return
    val isAdmin = adminUid == currentUid
    val adminName = members.firstOrNull { it.first == adminUid }?.second.orEmpty()
    val people = remember(circleId, members, currentUid) {
        members
            .filter { (uid, _) -> uid != currentUid }
            .map { (uid, name) -> SafetyTarget(uid, name, "", SafetyTarget.CONTEXT_CIRCLE, circleId) }
    }
    if (isAdmin && people.isEmpty()) return

    var showSheet by remember { mutableStateOf(false) }
    var showCircleReport by remember { mutableStateOf(false) }
    var showPeople by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(40.dp * scaleFactor)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { showSheet = true },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Flag,
            contentDescription = stringResource(R.string.safety_section_title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp * scaleFactor)
        )
    }

    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = circleName.ifBlank { stringResource(R.string.safety_section_title) },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                if (!isAdmin) {
                    TextButton(onClick = {
                        showSheet = false
                        showCircleReport = true
                    }) {
                        Icon(Icons.Outlined.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.safety_report_circle_title))
                    }
                }
                if (people.isNotEmpty()) {
                    TextButton(onClick = {
                        showSheet = false
                        showPeople = true
                    }) {
                        Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.safety_report_or_block_member))
                    }
                }
            }
        }
    }

    if (showCircleReport) {
        ReportUserSheet(
            target = SafetyTarget(adminUid, adminName, "", SafetyTarget.CONTEXT_CIRCLE, circleId),
            title = stringResource(R.string.safety_report_circle_title),
            onDismiss = { showCircleReport = false }
        )
    }
    if (showPeople) SafetyPeopleSheet(people = people, onDismiss = { showPeople = false })
}

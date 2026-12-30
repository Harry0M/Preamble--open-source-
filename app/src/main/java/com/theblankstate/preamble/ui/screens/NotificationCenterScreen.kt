package com.theblankstate.preamble.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.theblankstate.preamble.collab.OutgoingInvite
import com.theblankstate.preamble.collab.RequestsListOrganizer
import com.theblankstate.preamble.data.Task
import com.theblankstate.preamble.repository.WorkspaceInvite
import com.theblankstate.preamble.ui.viewmodels.WorkspaceViewModel
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.text.AnnotatedString
import com.theblankstate.preamble.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationCenterScreen(
    viewModel: WorkspaceViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Incoming", "Outgoing")

    LaunchedEffect(Unit) {
        viewModel.markNotificationsAsRead()
    }

    val incomingTasks by viewModel.incomingAssignments.collectAsState()
    val outgoingTasks by viewModel.outgoingAssignments.collectAsState()
    val requestsSections by viewModel.requestsSections.collectAsState()
    val friends by viewModel.friends.collectAsState()

    // Extract friend requests lists
    val incomingRequests = requestsSections.incoming
    val outgoingRequests = requestsSections.outgoing

    val recentlyAddedFriends = remember(friends) {
        friends.filter { System.currentTimeMillis() - it.addedAt < 7 * 24 * 60 * 60 * 1000L }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.social_activity_title),
                        fontWeight = FontWeight.Black,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Filter Chips (Flat style)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filters.forEach { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = { Text(stringResource(socialFilterLabel(filter))) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = null,
                        shape = RoundedCornerShape(50)
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                thickness = 1.dp
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                // Show Friend Requests
                if (selectedFilter == "All" || selectedFilter == "Incoming") {
                    if (incomingRequests.isNotEmpty()) {
                        item(key = "hdr_incoming_req") {
                            NotificationSubHeader(stringResource(R.string.social_hdr_friend_requests))
                        }
                        items(incomingRequests, key = { "in_req_${it.id}" }) { invite ->
                            ActivityNotificationRow(
                                avatarSeed = invite.senderPreambleId,
                                text = styledSentence(
                                    stringResource(R.string.social_activity_sent_request, invite.senderName),
                                    invite.senderName to SpanStyle(fontWeight = FontWeight.Bold)
                                ),
                                actions = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Button(
                                            onClick = {
                                                viewModel.acceptInvite(invite)
                                                Toast.makeText(context, context.getString(R.string.social_toast_request_accepted), Toast.LENGTH_SHORT).show()
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.social_confirm), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.declineInvite(invite.id)
                                                Toast.makeText(context, context.getString(R.string.social_toast_request_deleted), Toast.LENGTH_SHORT).show()
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.common_delete), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                // Show Accepted Friend Requests (Updates)
                if (selectedFilter == "All" || selectedFilter == "Incoming") {
                    if (recentlyAddedFriends.isNotEmpty()) {
                        item(key = "hdr_accepted_req") {
                            NotificationSubHeader(stringResource(R.string.social_hdr_updates))
                        }
                        items(recentlyAddedFriends, key = { "accepted_req_${it.uid}" }) { friend ->
                            ActivityNotificationRow(
                                avatarSeed = friend.preambleId,
                                text = styledSentence(
                                    stringResource(R.string.social_activity_accepted_request, friend.name),
                                    friend.name to SpanStyle(fontWeight = FontWeight.Bold)
                                ),
                                actions = {}
                            )
                        }
                    }
                }

                if (selectedFilter == "All" || selectedFilter == "Outgoing") {
                    if (outgoingRequests.isNotEmpty()) {
                        item(key = "hdr_outgoing_req") {
                            NotificationSubHeader(stringResource(R.string.social_hdr_sent_requests))
                        }
                        items(outgoingRequests, key = { "out_req_${it.targetUid}" }) { invite ->
                            ActivityNotificationRow(
                                avatarSeed = invite.targetPreambleId,
                                text = styledSentence(
                                    stringResource(R.string.social_activity_requested_follow, invite.targetPreambleId),
                                    invite.targetPreambleId to SpanStyle(fontWeight = FontWeight.Bold)
                                ),
                                actions = {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.withdrawInvite(invite.targetUid)
                                            Toast.makeText(context, context.getString(R.string.social_toast_request_recalled), Toast.LENGTH_SHORT).show()
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text(stringResource(R.string.social_withdraw), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            )
                        }
                    }
                }

                // Show Task Assignments
                if (selectedFilter == "All" || selectedFilter == "Incoming") {
                    if (incomingTasks.isNotEmpty()) {
                        item(key = "hdr_incoming_tasks") {
                            NotificationSubHeader(stringResource(R.string.social_hdr_incoming_tasks))
                        }
                        items(incomingTasks, key = { "in_task_${it.id}" }) { task ->
                            val status = task.assignmentStatus ?: "pending"
                            ActivityNotificationRow(
                                avatarSeed = task.assignedByName ?: "Friend",
                                text = run {
                                    val sender = task.assignedByName ?: stringResource(R.string.social_a_friend)
                                    styledSentence(
                                        stringResource(R.string.social_activity_assigned_you, sender, task.title),
                                        sender to SpanStyle(fontWeight = FontWeight.Bold),
                                        task.title to SpanStyle(fontWeight = FontWeight.Bold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                    )
                                },
                                actions = {
                                    if (status == "pending") {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Button(
                                                onClick = {
                                                    viewModel.acceptAssignment(task)
                                                    Toast.makeText(context, context.getString(R.string.social_toast_task_accepted), Toast.LENGTH_SHORT).show()
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text(stringResource(R.string.social_accept), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.declineAssignment(task)
                                                    Toast.makeText(context, context.getString(R.string.social_toast_task_declined), Toast.LENGTH_SHORT).show()
                                                },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text(stringResource(R.string.social_decline), fontSize = 12.sp)
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = if (task.isCompleted) stringResource(R.string.social_status_completed_check) else stringResource(R.string.social_status_active),
                                            color = if (task.isCompleted) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(end = 8.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }

                if (selectedFilter == "All" || selectedFilter == "Outgoing") {
                    if (outgoingTasks.isNotEmpty()) {
                        item(key = "hdr_outgoing_tasks") {
                            NotificationSubHeader(stringResource(R.string.social_hdr_assigned_tasks))
                        }
                        items(outgoingTasks, key = { "out_task_${it.id}" }) { task ->
                            val status = task.assignmentStatus ?: "pending"
                            ActivityNotificationRow(
                                avatarSeed = task.assignedToName ?: "Friend",
                                text = run {
                                    val assignee = task.assignedToName ?: stringResource(R.string.social_friend)
                                    styledSentence(
                                        stringResource(R.string.social_activity_you_assigned, task.title, assignee),
                                        task.title to SpanStyle(fontWeight = FontWeight.Bold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                                        assignee to SpanStyle(fontWeight = FontWeight.Bold)
                                    )
                                },
                                actions = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = assignmentStatusLabel(status),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (task.isCompleted) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (status == "pending") {
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.recallAssignment(task)
                                                    Toast.makeText(context, context.getString(R.string.social_toast_assignment_recalled), Toast.LENGTH_SHORT).show()
                                                },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text(stringResource(R.string.common_cancel), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                // Empty state if no notifications match the filter
                val isIncomingEmpty = incomingTasks.isEmpty() && incomingRequests.isEmpty()
                val isOutgoingEmpty = outgoingTasks.isEmpty() && outgoingRequests.isEmpty()
                val isEmpty = when (selectedFilter) {
                    "All" -> isIncomingEmpty && isOutgoingEmpty
                    "Incoming" -> isIncomingEmpty
                    "Outgoing" -> isOutgoingEmpty
                    else -> true
                }

                if (isEmpty) {
                    item(key = "empty_notification_state") {
                        Box(
                            modifier = Modifier
                                .fillParentMaxHeight(0.7f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = null,
                                    modifier = Modifier.size(64.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    stringResource(R.string.social_no_activity),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Display label for a filter key ("All", "Incoming", "Outgoing"); the keys stay English. */
@StringRes
internal fun socialFilterLabel(filter: String): Int = when (filter) {
    "Incoming" -> R.string.social_filter_incoming
    "Outgoing" -> R.string.social_filter_outgoing
    else -> R.string.social_filter_all
}

/** Display label for a stored assignment status ("pending", "accepted", ...). */
@Composable
internal fun assignmentStatusLabel(status: String): String = when (status.lowercase()) {
    "pending" -> stringResource(R.string.social_status_pending)
    "accepted" -> stringResource(R.string.social_status_accepted)
    "declined" -> stringResource(R.string.social_status_declined)
    "completed" -> stringResource(R.string.social_status_completed)
    else -> status.replaceFirstChar { it.uppercase() }
}

/**
 * Styles each argument where it occurs in an already formatted sentence, so a
 * translation can put the names in any order.
 */
internal fun styledSentence(text: String, vararg spans: Pair<String, SpanStyle>): AnnotatedString =
    buildAnnotatedString {
        append(text)
        spans.forEach { (arg, style) ->
            val start = if (arg.isEmpty()) -1 else text.indexOf(arg)
            if (start >= 0) addStyle(style, start, start + arg.length)
        }
    }

@Composable
fun NotificationSubHeader(text: String) {
    Text(
        text = text,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

@Composable
fun ActivityNotificationRow(
    avatarSeed: String,
    text: androidx.compose.ui.text.AnnotatedString,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Circular Avatar
        AsyncImage(
            model = "https://api.dicebear.com/9.x/micah/png?seed=$avatarSeed",
            contentDescription = stringResource(R.string.social_avatar),
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        
        Spacer(modifier = Modifier.width(12.dp))
        
        // Notification Text
        Text(
            text = text,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        
        Spacer(modifier = Modifier.width(8.dp))
        
        // Inline actions
        actions()
    }
}

package com.theblankstate.preamble.ui.viewmodels

import android.content.Context
import com.theblankstate.preamble.R
import com.theblankstate.preamble.circles.CircleMemberOps
import com.theblankstate.preamble.collab.CollaborativeMemberOps
import com.theblankstate.preamble.collab.MemberStatusTransitions
import com.theblankstate.preamble.collab.Reactions

/**
 * Maps the English messages thrown by the social repositories (WorkspaceRepository,
 * CircleRepository, CollaborativeMemberOps) and the rejection reasons of the Circle, shared-task,
 * status and reaction ops to display strings.
 *
 * The repositories keep throwing English: the messages are internal, they reach the user only
 * through the view models' error states, and keeping them fixed keeps the repositories free of
 * Android resources. A message that is not listed here (for example a Firestore error) is
 * shown unchanged.
 */
internal object SocialErrorText {
    private val maxAssignees = Regex("^A task can have at most (\\d+) assignees$")

    fun localize(context: Context, message: String): String {
        maxAssignees.matchEntire(message)?.let { match ->
            val max = match.groupValues[1].toInt()
            return context.resources.getQuantityString(R.plurals.social_err_max_assignees, max, max)
        }
        val id = when (message) {
            "A Preamble ID is required" -> R.string.social_err_id_required
            "You cannot invite yourself" -> R.string.social_err_self_invite
            "You are already friends" -> R.string.social_err_already_friends
            "A request to that user is already pending" -> R.string.social_err_already_pending
            "No user exists with that Preamble ID" -> R.string.social_err_no_such_user
            "The target user's directory entry is invalid" -> R.string.social_err_directory_invalid
            "Invalid invite" -> R.string.social_err_invalid_invite
            "Invalid friend" -> R.string.social_err_invalid_friend
            "Invalid member" -> R.string.social_err_invalid_member
            "Invalid task" -> R.string.social_err_invalid_task
            "Invalid collaborator" -> R.string.social_err_invalid_collaborator
            "Invalid assignment status" -> R.string.social_err_invalid_status
            "Only the task admin can finalize task details" -> R.string.social_err_admin_finalize
            "Only the task admin can edit task details" -> R.string.social_err_admin_edit
            "You can only update your own assignment status" -> R.string.social_err_own_status
            "Shared task no longer exists" -> R.string.social_err_task_gone
            "Not logged in" -> R.string.social_err_not_logged_in
            "You cannot nudge yourself" -> R.string.social_err_self_nudge
            "The nudge could not be sent" -> R.string.social_err_nudge_failed
            "Only the admin can remove members" -> R.string.social_err_admin_remove
            "That user is not a member of this task" -> R.string.social_err_not_member
            "Only the admin can add members" -> R.string.social_err_admin_add
            "That user is already a member of this task" -> R.string.social_err_already_member
            "Only the admin can transfer ownership" -> R.string.social_err_admin_transfer
            "Choose at least one friend" -> R.string.social_err_choose_friend
            "Sign in to use collaboration" -> R.string.social_err_sign_in_collab
            "Transfer ownership before leaving a task you administer." -> R.string.social_err_transfer_before_leaving
            "A Circle name is required" -> R.string.social_err_circle_name_required
            "Circle no longer exists" -> R.string.social_err_circle_gone
            "A task title is required" -> R.string.social_err_title_required
            "Sign in to use Circles" -> R.string.social_err_sign_in_circles
            CircleMemberOps.REASON_NOT_FRIEND -> R.string.social_err_circle_not_friend
            CircleMemberOps.REASON_ALREADY_MEMBER -> R.string.social_err_circle_already_member
            CircleMemberOps.REASON_CIRCLE_FULL -> R.string.social_err_circle_full
            CircleMemberOps.REASON_ADMIN_CANNOT_LEAVE -> R.string.social_err_circle_admin_leave
            CircleMemberOps.REASON_ADMIN_CANNOT_REMOVE_SELF -> R.string.social_err_circle_admin_remove_self
            CircleMemberOps.REASON_NOT_ADMIN -> R.string.social_err_circle_not_admin
            CircleMemberOps.REASON_NOT_A_MEMBER -> R.string.social_err_circle_not_member
            CircleMemberOps.REASON_EMPTY_NAME -> R.string.social_err_circle_name_required
            CollaborativeMemberOps.REASON_TRANSFER_NON_MEMBER -> R.string.social_err_transfer_non_member
            CollaborativeMemberOps.REASON_TRANSFER_TO_ADMIN -> R.string.social_err_transfer_to_admin
            CollaborativeMemberOps.REASON_NOT_A_MEMBER -> R.string.social_err_not_task_member_self
            MemberStatusTransitions.REASON_NOT_PENDING -> R.string.social_err_task_not_pending
            MemberStatusTransitions.REASON_NOT_ACCEPTED -> R.string.social_err_task_not_accepted
            Reactions.REASON_INVALID_EMOJI -> R.string.social_err_reaction_invalid
            else -> return message
        }
        return context.getString(id)
    }
}

package com.theblankstate.preamble.ui.viewmodels

import android.content.Context
import com.theblankstate.preamble.R

/**
 * Maps the English messages thrown by the social repositories (WorkspaceRepository,
 * CircleRepository, CollaborativeMemberOps) to display strings.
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
            else -> return message
        }
        return context.getString(id)
    }
}

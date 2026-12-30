package com.theblankstate.preamble.share

import android.content.Context
import com.theblankstate.preamble.R

/** The task completion card can be shared without exposing individual task titles. */
enum class ShareKind { PERFECT_DAY }

/** The display fields a branded shareable Composable renders, plus the caption body text. */
data class ShareableContent(
    val kind: ShareKind,
    val headline: String,
    val metricLabel: String,
    val subtitle: String,
    val captionBody: String,
)

object ShareableContentMapper {

    /** Perfect-day content; the defining metric is the completed-task count (Requirement 9.2). */
    fun fromPerfectDay(context: Context, tasksCompleted: Int): ShareableContent =
        ShareableContent(
            kind = ShareKind.PERFECT_DAY,
            headline = context.getString(R.string.share_perfect_day_headline),
            metricLabel = context.getString(R.string.share_perfect_day_metric, tasksCompleted, tasksCompleted),
            subtitle = context.resources.getQuantityString(R.plurals.share_perfect_day_subtitle, tasksCompleted, tasksCompleted),
            captionBody = context.getString(R.string.share_perfect_day_caption),
        )
}

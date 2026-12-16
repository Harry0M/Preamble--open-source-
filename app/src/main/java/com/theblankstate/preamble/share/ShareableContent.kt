package com.theblankstate.preamble.share

/** The task completion card can be shared without exposing individual task titles. */
enum class ShareKind { PERFECT_DAY }

/** The display fields a branded shareable Composable renders. */
data class ShareableContent(
    val kind: ShareKind,
    val headline: String,
    val metricLabel: String,
    val subtitle: String,
)

object ShareableContentMapper {

    /** Perfect-day content; the defining metric is the completed-task count (Requirement 9.2). */
    fun fromPerfectDay(tasksCompleted: Int): ShareableContent =
        ShareableContent(
            kind = ShareKind.PERFECT_DAY,
            headline = "Perfect day",
            metricLabel = "$tasksCompleted/$tasksCompleted done",
            subtitle = "Completed all $tasksCompleted tasks today",
        )
}

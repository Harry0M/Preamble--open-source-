package com.theblankstate.preamble.data

import androidx.annotation.StringRes
import com.theblankstate.preamble.R
import kotlin.math.roundToInt

/** Aggregate counts for overdue or deferred actionable tasks computed in SQLite. */
data class ProcrastinationSnapshot(
    val activeCount: Int = 0,
    val delayedCount: Int = 0,
    val chronicCount: Int = 0,
    val totalDelayDays: Int = 0,
    val maxDelayDays: Int = 0,
)

enum class ProcrastinationLevel(@StringRes val labelRes: Int) {
    CLEAR(R.string.task_procrastination_level_clear),
    LIGHT(R.string.task_procrastination_level_light),
    MODERATE(R.string.task_procrastination_level_moderate),
    HIGH(R.string.task_procrastination_level_high),
}

data class ProcrastinationSummary(
    val score: Int,
    val level: ProcrastinationLevel,
    val snapshot: ProcrastinationSnapshot,
)

/**
 * Computes a deterministic 0–100 procrastination score from current overdue/deferred tasks.
 * Lower scores indicate fewer stalled tasks; 0 means no actionable tasks are sitting overdue.
 */
object ProcrastinationScorer {

    fun score(snapshot: ProcrastinationSnapshot): ProcrastinationSummary {
        if (snapshot.delayedCount <= 0 || snapshot.totalDelayDays <= 0) {
            return ProcrastinationSummary(
                score = 0,
                level = ProcrastinationLevel.CLEAR,
                snapshot = snapshot,
            )
        }

        val delayedCount = snapshot.delayedCount
        val safeActive = snapshot.activeCount.coerceAtLeast(delayedCount).coerceAtLeast(1)
        val chronicCount = snapshot.chronicCount.coerceIn(0, delayedCount)
        val recentDelayed = delayedCount - chronicCount
        val totalDays = snapshot.totalDelayDays.coerceAtLeast(delayedCount)
        val maxDays = snapshot.maxDelayDays.coerceAtLeast(1)

        // Blend three signals: share of active backlog delayed (20), task count + 3d+ stalls (40),
        // and cumulative/worst delay depth (40).
        val backlogShare = ((delayedCount.toFloat() / safeActive) * 20f).roundToInt().coerceIn(0, 20)
        val taskVolume = (recentDelayed * 5 + chronicCount * 11).coerceIn(0, 40)
        val ageDrag = (totalDays * 2 + maxDays).coerceIn(0, 40)
        val totalScore = (backlogShare + taskVolume + ageDrag).coerceIn(1, 100)

        val level = when {
            totalScore < 30 -> ProcrastinationLevel.LIGHT
            totalScore < 60 -> ProcrastinationLevel.MODERATE
            else -> ProcrastinationLevel.HIGH
        }
        return ProcrastinationSummary(
            score = totalScore,
            level = level,
            snapshot = snapshot,
        )
    }
}

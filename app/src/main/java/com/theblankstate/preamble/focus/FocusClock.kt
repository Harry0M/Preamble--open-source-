package com.theblankstate.preamble.focus

import com.theblankstate.preamble.data.FocusSession
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** A monotonic anchor survives delayed ticks and deep sleep. Wall time only labels the session. */
internal data class FocusClock(
    val selectedSeconds: Int,
    val startedAt: Long,
    val anchorMs: Long,
    val taskId: String? = null,
    val taskTitle: String? = null,
    val ownerUid: String? = null,
    val id: String = UUID.randomUUID().toString(),
    val accumulatedMs: Long = 0,
    val paused: Boolean = false
) {
    private fun elapsedMs(nowMs: Long) =
        accumulatedMs + if (paused) 0L else (nowMs - anchorMs).coerceAtLeast(0L)

    fun remainingMs(nowMs: Long) = (selectedSeconds * 1000L - elapsedMs(nowMs)).coerceAtLeast(0L)

    fun pause(nowMs: Long) = copy(accumulatedMs = elapsedMs(nowMs), anchorMs = nowMs, paused = true)

    fun resume(nowMs: Long) = if (paused) copy(anchorMs = nowMs, paused = false) else this

    fun extend(seconds: Int) = copy(
        selectedSeconds = (selectedSeconds.toLong() + seconds.coerceAtLeast(0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    )

    fun session(nowMs: Long, wallTime: Long, completed: Boolean): FocusSession? {
        val elapsed = elapsedMs(nowMs)
        val actualSeconds = (elapsed / 1000L).coerceAtMost(selectedSeconds.toLong()).toInt()
        if (actualSeconds <= 0) return null
        // A late scheduler wakeup must not move a completed session into the next day.
        val endedAt = (wallTime - (elapsed - selectedSeconds * 1000L).coerceAtLeast(0L))
            .coerceAtLeast(startedAt)
        return FocusSession(
            id = id,
            taskId = taskId,
            taskTitle = taskTitle,
            ownerUid = ownerUid,
            startTimestamp = startedAt,
            endTimestamp = endedAt,
            durationSeconds = actualSeconds,
            durationSelectedSeconds = selectedSeconds,
            actualDurationCompletedSeconds = actualSeconds,
            completionStatus = if (completed || actualSeconds == selectedSeconds) "COMPLETED" else "STOPPED",
            date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(endedAt))
        )
    }
}

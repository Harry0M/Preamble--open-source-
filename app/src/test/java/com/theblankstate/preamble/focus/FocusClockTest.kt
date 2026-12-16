package com.theblankstate.preamble.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

class FocusClockTest {
    private val clock = FocusClock(
        selectedSeconds = 1500, startedAt = 1_700_000_000_000L, anchorMs = 8_000L,
        taskId = "math", taskTitle = "Practice", ownerUid = "owner"
    )

    @Test
    fun instantFinishDoesNotCreateAFullSession() {
        assertNull(clock.session(8_000, clock.startedAt, completed = true))
        assertNull(clock.session(8_999, clock.startedAt + 999, completed = false))
    }

    @Test
    fun pauseAndResumeKeepFractionsAndExcludePausedTime() {
        val paused = clock.pause(8_750)
        assertEquals(1_499_250L, paused.remainingMs(70_000))
        val resumed = paused.resume(70_000)
        assertEquals(1_499_000L, resumed.remainingMs(70_250))
        val session = requireNotNull(resumed.session(78_250, clock.startedAt + 70_250, completed = false))
        assertEquals(9, session.actualDurationCompletedSeconds)
        assertEquals(9, session.durationSeconds)
        assertEquals(1500, session.durationSelectedSeconds)
        assertEquals("STOPPED", session.completionStatus)
        assertEquals("owner", session.ownerUid)
        assertEquals("math", session.taskId)
    }

    @Test
    fun pausedExtensionAndEarlyCompletionPreserveActualTime() {
        val extended = clock.pause(68_000).extend(300)
        assertEquals(1_740_000L, extended.remainingMs(12_000_000))
        val session = requireNotNull(extended.session(12_000_000, clock.startedAt + 12_000_000, completed = true))
        assertEquals(60, session.actualDurationCompletedSeconds)
        assertEquals(1800, session.durationSelectedSeconds)
        assertEquals("COMPLETED", session.completionStatus)
        assertEquals(clock.id, session.id)
    }

    @Test
    fun delayedWakeupCapsDurationAndUsesTheRealDeadline() {
        val late = clock.session(1_518_000, clock.startedAt + 1_510_000, completed = false)!!
        assertEquals(1500, late.actualDurationCompletedSeconds)
        assertEquals(clock.startedAt + 1_500_000, late.endTimestamp)
        assertEquals("COMPLETED", late.completionStatus)
        assertEquals(late.id, clock.session(1_518_000, late.endTimestamp + 10_000, completed = true)!!.id)
    }

    @Test
    fun windowsIncludeTodayAndOnlyThePrecedingCalendarDates() {
        val now = GregorianCalendar(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            clear()
            set(2026, Calendar.JANUARY, 1, 23, 59, 59)
        }
        val today = focusWindow(1, now)
        assertEquals("2026-01-01", today.fromDate)
        assertEquals("2026-01-01", today.throughDate)
        assertEquals(1000L, today.nextMidnight - now.timeInMillis)
        assertEquals("2025-12-26", focusWindow(7, now).fromDate)
        assertEquals("2025-12-03", focusWindow(30, now).fromDate)
    }

    @Test
    fun formattingDoesNotRoundShortSessionsDownToZeroMinutes() {
        assertEquals("0s", focusDuration(0))
        assertEquals("9s", focusDuration(9))
        assertEquals("25m", focusDuration(1500))
        assertEquals("1h 3m 5s", focusDuration(3785))
    }
}

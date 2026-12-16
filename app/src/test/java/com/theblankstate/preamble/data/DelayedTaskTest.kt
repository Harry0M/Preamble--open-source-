package com.theblankstate.preamble.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DelayedTaskTest {
    private val task = Task(title = "Submit report", createdDate = "2026-12-10")

    @Test fun movingAFuturePlanIsNotADelay() {
        assertNull(task.deferredFrom("2026-12-15", today = "2026-12-09"))
        assertNull(task.deferredFrom("2026-12-10", today = "2026-12-12"))
    }

    @Test fun successiveDeferralsKeepTheFirstDueDate() {
        val original = task.deferredFrom("2026-12-13", today = "2026-12-10")
        assertEquals("2026-12-10", original)
        val moved = task.copy(createdDate = "2026-12-13", deferredFromDate = original)
        assertEquals(original, moved.deferredFrom("2026-12-19", today = "2026-12-14"))
        assertEquals(original, moved.deferredFrom(null, today = "2026-12-14"))
    }

    @Test fun onlyActionableTasksCanBeDeferred() {
        listOf(task.copy(isEvent = true), task.copy(isHabit = true), task.copy(isCompleted = true),
            task.copy(parentTaskId = "parent"), task.copy(recurrenceType = "weekly"),
            task.copy(recurrenceParentId = "template"), task.copy(source = "google_calendar")
        ).forEach { assertNull(it.deferredFrom("2026-12-16", "2026-12-15")) }
        assertEquals("2026-12-10", task.copy(recurrenceType = "rollover")
            .deferredFrom("2026-12-16", "2026-12-15"))
    }
}

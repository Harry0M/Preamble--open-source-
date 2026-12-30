package com.theblankstate.preamble.ai

import com.theblankstate.preamble.data.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiContextPolicyTest {

    private fun task(id: String, source: String) =
        Task(id = id, title = "Task $id", createdDate = "2026-06-22", source = source)

    @Test
    fun localTasksAreEligible() {
        assertTrue(AiContextPolicy.eligible(task("local-1", "local")))
    }

    @Test
    fun googleCalendarEventsAreExcluded() {
        assertFalse(AiContextPolicy.eligible(task("cal-1", "google_calendar")))
    }

    @Test
    fun googleTasksAreExcluded() {
        assertFalse(AiContextPolicy.eligible(task("gt-1", "google_tasks")))
    }

    @Test
    fun filterKeepsOnlyLocalTasksInOrder() {
        val tasks = listOf(
            task("local-1", "local"),
            task("cal-1", "google_calendar"),
            task("gt-1", "google_tasks"),
            task("local-2", "local"),
        )
        assertEquals(listOf("local-1", "local-2"), AiContextPolicy.filter(tasks).map { it.id })
    }
}

package com.theblankstate.preamble.collab

import com.theblankstate.preamble.data.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TaskProjectionPrivacyTest {

    @Test
    fun calendarOnlyFieldsNeverReachTheSharedPayload() {
        val task = Task(
            id = "shared-1",
            title = "Design review",
            createdDate = "2026-06-22",
            deadlineTime = "15:30",
            description = "Walk through the new flow",
            tags = "work,design",
            subtasksJson = "[{\"id\":\"s1\",\"title\":\"Slides\",\"isCompleted\":false}]",
            source = "google_calendar",
            googleCalendarId = "primary",
            location = "Room 4",
            meetingLink = "https://meet.example.com/abc-defg-hij",
            attendeesJson = "[{\"email\":\"guest@example.com\",\"responseStatus\":\"accepted\"}]",
            organizerJson = "{\"email\":\"organizer@example.com\"}",
            attachmentsJson = "[{\"title\":\"Spec\",\"fileUrl\":\"https://drive.example.com/spec\"}]",
            conferencePhone = "+1 555 0100 PIN 1234",
            htmlLink = "https://calendar.google.com/event?eid=abc",
            webViewLink = "https://tasks.google.com/task/abc",
            taskLinksJson = "[{\"type\":\"email\",\"link\":\"https://mail.example.com/abc\"}]",
        )

        val payload = TaskProjection.taskPayload(task)

        assertEquals(10, TaskProjection.CALENDAR_ONLY_FIELDS.size)
        for (key in TaskProjection.CALENDAR_ONLY_FIELDS) {
            assertFalse("$key must not be shared", payload.containsKey(key))
        }
        assertEquals("Design review", payload["title"])
        assertEquals("Walk through the new flow", payload["description"])
        assertEquals(task.subtasksJson, payload["subtasksJson"])
        assertEquals("15:30", payload["deadlineTime"])
        assertEquals("work,design", payload["tags"])
    }
}

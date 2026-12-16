package com.theblankstate.preamble.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DelayedTasksDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, PreambleDatabase::class.java
    ).build()
    private val dao = db.taskDao()
    private val task = Task(id = "a", title = "Call", createdDate = "2026-12-13")

    @After fun close() = db.close()

    @Test fun delayedMeansActionableAndAtLeastThreeCalendarDaysLate() = runBlocking {
        dao.insertTasks(listOf(
            task, task.copy(id = "new", createdDate = "2026-12-14"),
            task.copy(id = "later", createdDate = "2026-12-17", deferredFromDate = "2026-12-01"),
            task.copy(id = "moved", createdDate = "2026-12-16", deferredFromDate = "2026-12-07"),
            task.copy(id = "sub", parentTaskId = "a"), task.copy(id = "done", isCompleted = true),
            task.copy(id = "habit", isHabit = true), task.copy(id = "event", isEvent = true),
            task.copy(id = "calendar", source = "google_calendar"), task.copy(id = "hidden", snoozedUntil = 50),
            task.copy(id = "daily", recurrenceType = "daily"), task.copy(id = "invite", assignmentStatus = "pending"),
            task.copy(id = "old", recurrenceType = "rollover", createdDate = "2026-12-10")
        ))
        val rows = dao.observeDelayedTasks("2026-12-16", "2026-12-13", 10, 10).first()
        assertEquals(listOf("moved", "old", "a"), rows.map { it.id })
        assertEquals(listOf(9, 6, 3), rows.map { it.pendingDays })
        dao.updateTask(task.copy(isCompleted = true))
        assertEquals(2, dao.observeDelayedTasks("2026-12-16", "2026-12-13", 10, 10).first().size)
    }

    @Test fun signOutRetainsOfflineTasksAndQueuedChangesOnlyForTheirOwner() = runBlocking {
        val personal = task.copy(deferredFromDate = "2026-12-01", remindersJson = "[]", tags = "home")
        dao.insertTasks(listOf(personal, task.copy(id = "child", parentTaskId = personal.id)))
        val tag = TaskTagOverride("google", "work")
        dao.upsertTagOverride(tag)
        db.syncMutationDao().insert(SyncMutation(taskId = "a", provider = "GOOGLE_TASKS",
            actionType = "UPDATE", payloadJson = "{}"))
        dao.archiveForLogout("alice")
        dao.restoreForLogin("bob")
        assertTrue(dao.getAllTasks().isEmpty())
        assertNull(dao.getTagOverride("google"))
        assertEquals(0, db.syncMutationDao().getCount())

        dao.insertTask(task.copy(title = "Bob's task"))
        dao.archiveForLogout("bob")
        dao.restoreForLogin("alice")
        dao.restoreForLogin("alice")
        assertEquals(personal, dao.getTaskById("a"))
        assertEquals("a", dao.getTaskById("child")?.parentTaskId)
        assertEquals(tag, dao.getTagOverride("google"))
        assertEquals(1, db.syncMutationDao().getCount())
        assertFalse(dao.hasOfflineData("alice"))
        dao.archiveForLogout("alice")
        dao.restoreForLogin("bob")
        assertEquals("Bob's task", dao.getAllTasks().single().title)
        assertEquals(0, db.syncMutationDao().getCount())
    }
}

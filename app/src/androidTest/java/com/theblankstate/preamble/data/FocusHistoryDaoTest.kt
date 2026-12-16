package com.theblankstate.preamble.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusHistoryDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, PreambleDatabase::class.java
    ).build()
    private val dao = db.focusSessionDao()
    private val today = "2026-01-01"

    @After
    fun close() = db.close()

    private fun session(
        task: String?, seconds: Int, start: Long, status: String = "COMPLETED",
        date: String = today, owner: String? = "me"
    ) = FocusSession(
        taskId = task, taskTitle = if (task == null) null else "Practice",
        startTimestamp = start, endTimestamp = start + seconds * 1000L,
        durationSeconds = 1500, durationSelectedSeconds = 1500,
        actualDurationCompletedSeconds = seconds, completionStatus = status, date = date, ownerUid = owner
    )

    @Test
    fun isolatesOwnersAndSameNamedTasksAndIncludesStandalone() = runBlocking {
        dao.insertSession(session("a", 60, 1))
        dao.insertSession(session("a", 17, 2, "STOPPED"))
        dao.insertSession(session("b", 20, 3))
        dao.insertSession(session(null, 7, 4, owner = null))
        dao.insertSession(session("a", 500, 5, owner = "somebody-else"))
        dao.insertSession(session("b", 0, 6))
        val groups = dao.observeFocusHistory("me", today, today).first()
        assertEquals(listOf("a", "b", null), groups.map { it.taskId })
        assertEquals(listOf(77L, 20L, 7L), groups.map { it.totalSeconds })
        assertEquals(1, groups.first().completedCount)
        assertEquals(1, groups.first().stoppedCount)
        assertEquals(77L, dao.observeTaskFocus("me", "a").first()!!.totalSeconds)
        assertNull(dao.observeTaskFocus(null, "a").first())
        assertEquals(7, dao.observeFocusSessions("me", null, today, today).first().single().actualDurationCompletedSeconds)
        assertEquals(1, dao.observeFocusHistory(null, today, today).first().size)
    }

    @Test
    fun rangeIncludesBothBoundariesAndAllSessionsBeyondTheOldTwentyRowLimit() = runBlocking {
        repeat(25) { dao.insertSession(session("a", 60, it.toLong())) }
        dao.insertSession(session("a", 10, 26, date = "2025-12-26"))
        dao.insertSession(session("a", 20, 27, date = "2025-12-25"))
        dao.insertSession(session("a", 40, 28, date = "2026-01-02"))
        val row = dao.observeFocusHistory("me", "2025-12-26", today).first().single()
        assertEquals(1510L, row.totalSeconds)
        assertEquals(26, dao.observeFocusSessions("me", "a", "2025-12-26", today).first().size)
        assertEquals(25, dao.observeFocusSessions("me", "a", today, today).first().size)
    }
}

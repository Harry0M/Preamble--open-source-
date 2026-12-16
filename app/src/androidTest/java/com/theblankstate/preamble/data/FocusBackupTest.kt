package com.theblankstate.preamble.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusBackupTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, PreambleDatabase::class.java
    ).build()

    @After
    fun close() = db.close()

    @Test
    fun migrationPreservesLegacySecondsAndNeverAssignsUnknownHistoryToAnAccount() {
        // Recreate only the v31 table in this isolated, in-memory test database.
        val sql = db.openHelper.writableDatabase
        sql.execSQL("DROP TABLE focus_sessions")
        sql.execSQL("""
            CREATE TABLE focus_sessions (
                id TEXT PRIMARY KEY NOT NULL, taskId TEXT, taskTitle TEXT, startTimestamp INTEGER NOT NULL,
                endTimestamp INTEGER NOT NULL, durationSeconds INTEGER NOT NULL, date TEXT NOT NULL
            )
        """.trimIndent())
        sql.execSQL("INSERT INTO focus_sessions VALUES ('old', NULL, NULL, 1000, 96000, 95, '2026-01-02')")
        PreambleDatabase.MIGRATION_31_32.migrate(sql)
        sql.execSQL("""
            INSERT INTO focus_sessions VALUES
                ('partial', NULL, NULL, 2000, 25000, 1500, '2026-01-02', 1500, 23, 'STOPPED', 2000)
        """.trimIndent())
        PreambleDatabase.MIGRATION_32_33.migrate(sql)
        sql.query("""
            SELECT actualDurationCompletedSeconds, durationSelectedSeconds, createdTimestamp,
                   ownerUid, backupPending FROM focus_sessions ORDER BY id
        """.trimIndent()).use { rows ->
            assertEquals(2, rows.count)
            assertTrue(rows.moveToFirst())
            assertEquals(95, rows.getInt(0))
            assertEquals(95, rows.getInt(1))
            assertEquals(1000L, rows.getLong(2))
            assertTrue(rows.isNull(3))
            assertEquals(0, rows.getInt(4))
            assertTrue(rows.moveToNext())
            assertEquals(23, rows.getInt(0))
            assertEquals(1500, rows.getInt(1))
            assertTrue(rows.isNull(3))
            assertEquals(0, rows.getInt(4))
        }
    }

    @Test
    fun pendingQueueIsOwnerScopedAndRestoreCannotClobberAnUnsentSession() = runBlocking {
        val dao = db.focusSessionDao()
        val original = FocusSession(
            id = "mine", startTimestamp = 1000, endTimestamp = 61000, durationSeconds = 60,
            date = "2026-01-02", ownerUid = "one", backupPending = true
        )
        dao.insertSession(original)
        dao.insertSession(original.copy(id = "theirs", ownerUid = "two"))
        dao.insertSession(original.copy(id = "guest", ownerUid = null, backupPending = false))
        dao.restoreSessions(listOf(original.copy(actualDurationCompletedSeconds = 5, backupPending = false)))
        assertEquals(listOf(original), dao.pendingBackups("one", 50))
        dao.markBackedUp("one", listOf("mine", "theirs"))
        assertTrue(dao.pendingBackups("one", 50).isEmpty())
        assertEquals("theirs", dao.pendingBackups("two", 50).single().id)
    }
}

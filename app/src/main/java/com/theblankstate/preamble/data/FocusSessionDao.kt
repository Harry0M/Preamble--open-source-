package com.theblankstate.preamble.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class FocusHistoryItem(
    val taskId: String?,
    val taskTitle: String?,
    val totalSeconds: Long,
    val completedCount: Int,
    val stoppedCount: Int,
    val lastStartedAt: Long
)

// The single MAX picks the latest stored title in SQLite when the task was deleted.
private const val HISTORY_SELECT = """
    SELECT s.taskId,
           COALESCE((SELECT t.title FROM tasks t WHERE t.id = s.taskId), s.taskTitle) AS taskTitle,
           SUM(s.actualDurationCompletedSeconds) AS totalSeconds,
           SUM(CASE WHEN s.completionStatus = 'COMPLETED' THEN 1 ELSE 0 END) AS completedCount,
           SUM(CASE WHEN s.completionStatus = 'STOPPED' THEN 1 ELSE 0 END) AS stoppedCount,
           MAX(s.startTimestamp) AS lastStartedAt
    FROM focus_sessions s
    WHERE (s.ownerUid IS NULL OR s.ownerUid = :uid) AND s.actualDurationCompletedSeconds > 0
"""

@Dao
interface FocusSessionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: FocusSession)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restoreSessions(sessions: List<FocusSession>)

    @Query("SELECT * FROM focus_sessions WHERE ownerUid = :uid AND backupPending = 1 ORDER BY startTimestamp LIMIT :limit")
    suspend fun pendingBackups(uid: String, limit: Int): List<FocusSession>

    @Query("UPDATE focus_sessions SET backupPending = 0 WHERE ownerUid = :uid AND id IN (:ids)")
    suspend fun markBackedUp(uid: String, ids: List<String>)

    @Query(HISTORY_SELECT + """
        AND s.date BETWEEN :fromDate AND :throughDate
        GROUP BY s.taskId ORDER BY totalSeconds DESC, lastStartedAt DESC
    """)
    fun observeFocusHistory(uid: String?, fromDate: String, throughDate: String): Flow<List<FocusHistoryItem>>

    @Query(HISTORY_SELECT + " AND s.taskId = :taskId GROUP BY s.taskId")
    fun observeTaskFocus(uid: String?, taskId: String): Flow<FocusHistoryItem?>

    // IS matches the unassigned group when taskId is null, too.
    @Query("""
        SELECT * FROM focus_sessions
        WHERE (ownerUid IS NULL OR ownerUid = :uid) AND actualDurationCompletedSeconds > 0
          AND taskId IS :taskId AND date BETWEEN :fromDate AND :throughDate
        ORDER BY startTimestamp DESC
    """)
    fun observeFocusSessions(
        uid: String?, taskId: String?, fromDate: String, throughDate: String
    ): Flow<List<FocusSession>>

}

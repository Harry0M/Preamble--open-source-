package com.theblankstate.preamble.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class DateStats(
    val createdDate: String,
    val total: Int,
    val completed: Int
)

data class SubtaskStats(
    val parentTaskId: String,
    val total: Int,
    val completed: Int
)

private const val ACTIONABLE_TASK_WHERE = """
    isCompleted = 0 AND createdDate <= :today
      AND parentTaskId IS NULL AND recurrenceParentId IS NULL
      AND (recurrenceType IS NULL OR recurrenceType = 'rollover')
      AND isHabit = 0 AND isEvent = 0 AND deletedFromGoogle = 0
      AND source != 'google_calendar'
      AND (eventType IS NULL OR eventType NOT IN ('holiday', 'birthday', 'focusTime', 'outOfOffice'))
      AND (assignmentStatus IS NULL OR assignmentStatus = 'accepted')
      AND (snoozedUntil IS NULL OR snoozedUntil <= :now)
      AND julianday(COALESCE(deferredFromDate, createdDate)) IS NOT NULL
"""

@Dao
interface TaskDao {

    // Use local calendar dates. Measuring 24-hour intervals miscounts daylight-saving days.
    @Query("""
        SELECT id, title, CAST(julianday(:today) -
            julianday(COALESCE(deferredFromDate, createdDate)) AS INTEGER) AS pendingDays
        FROM tasks
        WHERE $ACTIONABLE_TASK_WHERE
          AND COALESCE(deferredFromDate, createdDate) <= :cutoff
        ORDER BY pendingDays DESC, priority DESC, id
        LIMIT :limit
    """)
    fun observeDelayedTasks(today: String, cutoff: String, now: Long, limit: Int): Flow<List<DelayedTask>>

    @Query("""
        SELECT
            COUNT(*) AS activeCount,
            COALESCE(SUM(CASE WHEN COALESCE(deferredFromDate, createdDate) < :today THEN 1 ELSE 0 END), 0) AS delayedCount,
            COALESCE(SUM(CASE WHEN COALESCE(deferredFromDate, createdDate) <= :chronicCutoff THEN 1 ELSE 0 END), 0) AS chronicCount,
            COALESCE(SUM(CASE WHEN COALESCE(deferredFromDate, createdDate) < :today
                THEN MAX(0, CAST(julianday(:today) - julianday(COALESCE(deferredFromDate, createdDate)) AS INTEGER))
                ELSE 0 END), 0) AS totalDelayDays,
            COALESCE(MAX(CASE WHEN COALESCE(deferredFromDate, createdDate) < :today
                THEN MAX(0, CAST(julianday(:today) - julianday(COALESCE(deferredFromDate, createdDate)) AS INTEGER))
                ELSE 0 END), 0) AS maxDelayDays
        FROM tasks
        WHERE $ACTIONABLE_TASK_WHERE
    """)
    fun observeProcrastinationSnapshot(
        today: String,
        chronicCutoff: String,
        now: Long,
    ): Flow<ProcrastinationSnapshot>

    @Query("SELECT * FROM tasks WHERE ( (IFNULL(recurrenceType, '') != 'rollover' AND createdDate = :date) OR (recurrenceType = 'rollover' AND isCompleted = 0 AND createdDate <= :date) OR (recurrenceType = 'rollover' AND isCompleted = 1 AND completedDate = :date) ) AND parentTaskId IS NULL ORDER BY isCompleted ASC, CASE WHEN recurrenceType = 'rollover' AND isCompleted = 0 THEN 0 ELSE 1 END ASC, priority DESC, createdTimestamp DESC")
    fun getTasksByDate(date: String): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE ( (IFNULL(recurrenceType, '') != 'rollover' AND createdDate = :date) OR (recurrenceType = 'rollover' AND isCompleted = 0 AND createdDate <= :date) OR (recurrenceType = 'rollover' AND isCompleted = 1 AND completedDate = :date) ) AND parentTaskId IS NULL ORDER BY isCompleted ASC, CASE WHEN recurrenceType = 'rollover' AND isCompleted = 0 THEN 0 ELSE 1 END ASC, priority DESC, createdTimestamp DESC")
    suspend fun getTasksByDateSync(date: String): List<Task>

    @Query("SELECT * FROM tasks WHERE ( (IFNULL(recurrenceType, '') != 'rollover' AND createdDate IN (:dates)) OR (recurrenceType = 'rollover' AND isCompleted = 0 AND createdDate <= :maxDate) OR (recurrenceType = 'rollover' AND isCompleted = 1 AND completedDate IN (:dates)) ) AND parentTaskId IS NULL ORDER BY createdDate DESC, isCompleted ASC, priority DESC, createdTimestamp DESC")
    fun getTasksForDates(dates: List<String>, maxDate: String): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE ( (IFNULL(recurrenceType, '') != 'rollover' AND createdDate IN (:dates)) OR (recurrenceType = 'rollover' AND isCompleted = 0 AND createdDate <= :maxDate) OR (recurrenceType = 'rollover' AND isCompleted = 1 AND completedDate IN (:dates)) ) AND parentTaskId IS NULL ORDER BY isCompleted ASC, priority DESC, createdTimestamp DESC")
    suspend fun getTasksForDatesSync(dates: List<String>, maxDate: String): List<Task>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 AND ( (IFNULL(recurrenceType, '') != 'rollover' AND createdDate = :date) OR (recurrenceType = 'rollover' AND createdDate <= :date) ) AND parentTaskId IS NULL ORDER BY CASE WHEN recurrenceType = 'rollover' THEN 0 ELSE 1 END ASC, priority DESC, createdTimestamp DESC")
    suspend fun getPendingTasksForDate(date: String): List<Task>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 AND ( (IFNULL(recurrenceType, '') != 'rollover' AND createdDate = :date) OR (recurrenceType = 'rollover' AND createdDate <= :date) ) AND parentTaskId IS NULL ORDER BY CASE WHEN recurrenceType = 'rollover' THEN 0 ELSE 1 END ASC, priority DESC, createdTimestamp DESC")
    fun observePendingTasksForDate(date: String): Flow<List<Task>>

    @Query("SELECT DISTINCT createdDate FROM tasks ORDER BY createdDate DESC")
    suspend fun getAllDatesWithTasks(): List<String>

    @Query("SELECT * FROM tasks")
    suspend fun getAllTasks(): List<Task>

    @Query("SELECT * FROM tasks WHERE createdDate >= :startDate AND createdDate <= :endDate AND parentTaskId IS NULL ORDER BY createdDate ASC, isCompleted ASC, priority DESC, createdTimestamp DESC")
    suspend fun getTasksBetweenDates(startDate: String, endDate: String): List<Task>


    @Query("SELECT * FROM tasks WHERE parentTaskId IS NULL ORDER BY createdDate DESC, isCompleted ASC, priority DESC, createdTimestamp DESC")
    fun getAllTasksFlow(): Flow<List<Task>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasks(tasks: List<Task>)

    @Query("DELETE FROM tasks")
    suspend fun clearAllTasks()

    @Query("""INSERT OR REPLACE INTO archived_tasks (accountUid, """ + TASK_COLUMNS + """)
        SELECT :uid, """ + TASK_COLUMNS + """ FROM tasks""")
    suspend fun archiveTasks(uid: String)

    @Query("""INSERT OR IGNORE INTO tasks (""" + TASK_COLUMNS + """)
        SELECT """ + TASK_COLUMNS + """ FROM archived_tasks WHERE accountUid = :uid""")
    suspend fun restoreTasks(uid: String)

    @Query("DELETE FROM archived_tasks WHERE accountUid = :uid")
    suspend fun clearArchivedTasks(uid: String)

    @Query("""INSERT OR REPLACE INTO archived_task_tag_overrides (accountUid, googleId, tags, updatedTimestamp)
        SELECT :uid, googleId, tags, updatedTimestamp FROM task_tag_overrides""")
    suspend fun archiveTags(uid: String)

    @Query("""INSERT OR IGNORE INTO task_tag_overrides (googleId, tags, updatedTimestamp)
        SELECT googleId, tags, updatedTimestamp FROM archived_task_tag_overrides WHERE accountUid = :uid""")
    suspend fun restoreTags(uid: String)

    @Query("DELETE FROM archived_task_tag_overrides WHERE accountUid = :uid")
    suspend fun clearArchivedTags(uid: String)

    @Query("DELETE FROM task_tag_overrides")
    suspend fun clearActiveTags()

    @Query("""INSERT OR REPLACE INTO archived_sync_mutations (accountUid, id, taskId, provider, actionType, payloadJson, timestamp, attemptCount)
        SELECT :uid, id, taskId, provider, actionType, payloadJson, timestamp, attemptCount FROM sync_mutations""")
    suspend fun archiveMutations(uid: String)

    @Query("""INSERT OR IGNORE INTO sync_mutations (id, taskId, provider, actionType, payloadJson, timestamp, attemptCount)
        SELECT id, taskId, provider, actionType, payloadJson, timestamp, attemptCount FROM archived_sync_mutations WHERE accountUid = :uid""")
    suspend fun restoreMutations(uid: String)

    @Query("DELETE FROM archived_sync_mutations WHERE accountUid = :uid")
    suspend fun clearArchivedMutations(uid: String)

    @Query("DELETE FROM sync_mutations")
    suspend fun clearActiveMutations()

    @Transaction
    suspend fun archiveForLogout(uid: String) {
        require(uid.isNotBlank())
        archiveTasks(uid)
        archiveTags(uid)
        archiveMutations(uid)
        clearAllTasks()
        clearActiveTags()
        clearActiveMutations()
    }

    @Query("""SELECT EXISTS(SELECT 1 FROM archived_tasks WHERE accountUid = :uid)
        OR EXISTS(SELECT 1 FROM archived_task_tag_overrides WHERE accountUid = :uid)
        OR EXISTS(SELECT 1 FROM archived_sync_mutations WHERE accountUid = :uid)""")
    suspend fun hasOfflineData(uid: String): Boolean

    @Transaction
    suspend fun restoreForLogin(uid: String) {
        require(uid.isNotBlank())
        if (!hasOfflineData(uid)) return
        restoreTasks(uid)
        restoreTags(uid)
        restoreMutations(uid)
        clearArchivedTasks(uid)
        clearArchivedTags(uid)
        clearArchivedMutations(uid)
    }

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: String): Task?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: Task)

    @Update
    suspend fun updateTask(task: Task)

    @Delete
    suspend fun deleteTask(task: Task)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: String)

    // ── Batch stats queries (avoids N+1 per-day queries) ──

    @Query("SELECT CASE WHEN recurrenceType = 'rollover' AND completedDate IS NOT NULL THEN completedDate ELSE createdDate END as createdDate, COUNT(*) as total, SUM(CASE WHEN isCompleted = 1 THEN 1 ELSE 0 END) as completed FROM tasks WHERE ( (IFNULL(recurrenceType, '') != 'rollover' AND createdDate IN (:dates)) OR (recurrenceType = 'rollover' AND isCompleted = 1 AND completedDate IN (:dates)) ) GROUP BY CASE WHEN recurrenceType = 'rollover' AND completedDate IS NOT NULL THEN completedDate ELSE createdDate END")
    suspend fun getStatsForDates(dates: List<String>): List<DateStats>

    @Query("SELECT COUNT(*) FROM tasks WHERE isCompleted = 0 AND ( (IFNULL(recurrenceType, '') != 'rollover' AND createdDate = :date) OR (recurrenceType = 'rollover' AND createdDate <= :date) )")
    suspend fun getPendingCountForDate(date: String): Int

    @Query("SELECT * FROM tasks WHERE source = 'local'")
    suspend fun getAllLocalTasks(): List<Task>

    // Calendar sync queries
    @Query("SELECT * FROM tasks WHERE source = 'google_calendar'")
    suspend fun getAllCalendarTasks(): List<Task>

    @Query("DELETE FROM tasks WHERE source = 'google_calendar'")
    suspend fun deleteAllCalendarTasks()

    @Query("SELECT id FROM tasks WHERE source = 'google_calendar'")
    suspend fun getAllCalendarTaskIds(): List<String>

    // Google Tasks sync queries
    @Query("SELECT * FROM tasks WHERE source = 'google_tasks'")
    suspend fun getAllGoogleTasks(): List<Task>

    @Query("DELETE FROM tasks WHERE source = 'google_tasks'")
    suspend fun deleteAllGoogleTasks()

    @Query("SELECT id FROM tasks WHERE source = 'google_tasks'")
    suspend fun getAllGoogleTaskIds(): List<String>

    @Query("SELECT * FROM tasks WHERE title = :title AND isCompleted = 0 LIMIT 1")
    suspend fun getPendingTaskByTitle(title: String): Task?

    @Query("SELECT * FROM tasks WHERE (title LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%') ORDER BY createdDate DESC, priority DESC, isCompleted ASC, createdTimestamp DESC")
    fun searchTasks(query: String): Flow<List<Task>>

    // ── Rollover queries ──

    @Query("SELECT * FROM tasks WHERE recurrenceType = 'rollover' AND isCompleted = 0 AND parentTaskId IS NULL")
    suspend fun getPendingRolloverTasks(): List<Task>

    // ── Recurrence queries ──

    @Query("SELECT * FROM tasks WHERE recurrenceType IS NOT NULL AND recurrenceParentId IS NULL")
    suspend fun getAllRecurrenceTemplates(): List<Task>

    @Query("SELECT MAX(createdDate) FROM tasks WHERE recurrenceParentId = :parentId")
    suspend fun getLatestInstanceDate(parentId: String): String?

    @Query("SELECT COUNT(*) FROM tasks WHERE recurrenceParentId = :parentId AND createdDate = :date")
    suspend fun instanceExistsForDate(parentId: String, date: String): Int

    @Query("SELECT * FROM tasks WHERE recurrenceParentId = :parentId ORDER BY createdDate DESC")
    suspend fun getInstancesForTemplate(parentId: String): List<Task>

    // Batch query: get ALL instances at once (avoids N+1 per-template queries)
    @Query("SELECT * FROM tasks WHERE recurrenceParentId IS NOT NULL")
    suspend fun getAllRecurrenceInstances(): List<Task>

    // Scoped query: only instances for specific template IDs (much faster than loading all 2000+)
    @Query("SELECT * FROM tasks WHERE recurrenceParentId IN (:parentIds)")
    suspend fun getRecurrenceInstancesForParents(parentIds: List<String>): List<Task>

    // ── Subtask queries ──

    @Query("SELECT * FROM tasks WHERE parentTaskId = :parentId ORDER BY isCompleted ASC, createdTimestamp ASC")
    fun getSubtasksForParent(parentId: String): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE parentTaskId = :parentId ORDER BY isCompleted ASC, createdTimestamp ASC")
    suspend fun getSubtasksForParentSync(parentId: String): List<Task>

    @Query("SELECT parentTaskId, COUNT(*) as total, SUM(CASE WHEN isCompleted = 1 THEN 1 ELSE 0 END) as completed FROM tasks WHERE parentTaskId IN (:parentIds) GROUP BY parentTaskId")
    suspend fun getSubtaskStatsForParents(parentIds: List<String>): List<SubtaskStats>

    @Query("SELECT parentTaskId, COUNT(*) as total, SUM(CASE WHEN isCompleted = 1 THEN 1 ELSE 0 END) as completed FROM tasks WHERE parentTaskId IN (:parentIds) GROUP BY parentTaskId")
    fun observeSubtaskStatsForParents(parentIds: List<String>): Flow<List<SubtaskStats>>

    @Query("DELETE FROM tasks WHERE parentTaskId = :parentId")
    suspend fun deleteAllSubtasks(parentId: String)

    // ── Tag queries ──

    @Query("SELECT * FROM tasks WHERE tags LIKE '%' || :tag || '%' AND parentTaskId IS NULL ORDER BY createdDate DESC, isCompleted ASC, priority DESC, createdTimestamp DESC")
    fun getTasksByTag(tag: String): Flow<List<Task>>

    // ── Tag Override queries (for Google Calendar/Tasks tag persistence) ──

    @Query("SELECT * FROM task_tag_overrides WHERE googleId = :googleId")
    suspend fun getTagOverride(googleId: String): TaskTagOverride?

    @Query("SELECT * FROM task_tag_overrides")
    suspend fun getAllTagOverrides(): List<TaskTagOverride>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTagOverride(override: TaskTagOverride)

    @Query("DELETE FROM task_tag_overrides WHERE googleId = :googleId")
    suspend fun deleteTagOverride(googleId: String)

    // ── Habit tracking ──
    data class HabitDayStatus(
        val habitId: String, val superStreakCount: Int, val rollover: Boolean,
        val createdDate: String, val isCompleted: Boolean, val completedDate: String?,
    )

    @Query("""
        SELECT h.id AS habitId, h.habitSuperStreakCount AS superStreakCount,
               IFNULL(h.recurrenceType = 'rollover', 0) AS rollover,
               d.createdDate, d.isCompleted, d.completedDate
        FROM tasks h JOIN tasks d ON (d.id = h.id OR d.recurrenceParentId = h.id)
        WHERE h.isHabit = 1 AND h.parentTaskId IS NULL AND h.recurrenceParentId IS NULL
          AND d.parentTaskId IS NULL
        ORDER BY h.id, d.createdDate, (d.id = h.id) DESC, d.updatedTimestamp
    """)
    fun observeHabitDays(): Flow<List<HabitDayStatus>>

    @Query("SELECT * FROM tasks WHERE assignedByUid IS NOT NULL")
    suspend fun getLocalAssignedTasks(): List<Task>
}

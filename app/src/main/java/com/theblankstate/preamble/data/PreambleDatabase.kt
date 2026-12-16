package com.theblankstate.preamble.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Task::class, TaskTagOverride::class, FocusSession::class, AiMemoryEntity::class, AiProcessLogEntity::class, ChatMessageEntity::class, SyncMutation::class,
        ArchivedTask::class, ArchivedTaskTagOverride::class, ArchivedSyncMutation::class],
    version = 34,
    exportSchema = false
)
abstract class PreambleDatabase : RoomDatabase() {

    abstract fun taskDao(): TaskDao
    abstract fun focusSessionDao(): FocusSessionDao
    abstract fun aiMemoryDao(): AiMemoryDao
    abstract fun aiProcessLogDao(): AiProcessLogDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun syncMutationDao(): SyncMutationDao

    companion object {
        @Volatile
        private var INSTANCE: PreambleDatabase? = null

        fun getInstance(context: Context): PreambleDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PreambleDatabase::class.java,
                    "preamble_db"
                )
                .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34)
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns = mutableSetOf<String>()
                val cursor = db.query("PRAGMA table_info(`tasks`)")
                try {
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0) {
                            columns.add(cursor.getString(nameIndex))
                        }
                    }
                } finally {
                    cursor.close()
                }

                val createdTimestampExpr = if (columns.contains("createdTimestamp")) {
                    "`createdTimestamp`"
                } else {
                    "strftime('%s','now') * 1000"
                }
                val completedTimestampExpr = if (columns.contains("completedTimestamp")) {
                    "`completedTimestamp`"
                } else {
                    "NULL"
                }
                val deadlineTimeExpr = if (columns.contains("deadlineTime")) {
                    "`deadlineTime`"
                } else {
                    "NULL"
                }
                val updatedTimestampExpr = if (columns.contains("updatedTimestamp")) {
                    "COALESCE(`updatedTimestamp`, $createdTimestampExpr, strftime('%s','now') * 1000)"
                } else {
                    "COALESCE($createdTimestampExpr, strftime('%s','now') * 1000)"
                }

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tasks_new` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `createdDate` TEXT NOT NULL,
                        `createdTimestamp` INTEGER NOT NULL,
                        `completedTimestamp` INTEGER,
                        `deadlineTime` TEXT,
                        `updatedTimestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    INSERT INTO `tasks_new` (
                        `id`,
                        `title`,
                        `isCompleted`,
                        `createdDate`,
                        `createdTimestamp`,
                        `completedTimestamp`,
                        `deadlineTime`,
                        `updatedTimestamp`
                    )
                    SELECT
                        CAST(`id` AS TEXT),
                        `title`,
                        `isCompleted`,
                        `createdDate`,
                        $createdTimestampExpr,
                        $completedTimestampExpr,
                        $deadlineTimeExpr,
                        $updatedTimestampExpr
                    FROM `tasks`
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE `tasks`")
                db.execSQL("ALTER TABLE `tasks_new` RENAME TO `tasks`")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add 'source' column with default value 'local'
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'local'")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add 'deletedFromGoogle' column with default 0 (false)
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `deletedFromGoogle` INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `priority` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `description` TEXT")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `recurrenceType` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `recurrenceInterval` INTEGER")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `recurrenceDays` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `recurrenceEndDate` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `recurrenceParentId` TEXT")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `parentTaskId` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `tags` TEXT")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `googleCalendarId` TEXT")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add display-only recurrence info column
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `googleRecurrenceInfo` TEXT")
                // Create tag overrides table for persistent tag storage
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `task_tag_overrides` (
                        `googleId` TEXT NOT NULL,
                        `tags` TEXT NOT NULL,
                        `updatedTimestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`googleId`)
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add Google Calendar event metadata columns
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `eventType` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `calendarName` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `location` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `endTime` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `meetingLink` TEXT")
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add optimistic UI sync status columns
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `isSyncing` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `syncFailed` INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Independent alarm management columns
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `customAlarmTimeMs` INTEGER")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `isAlarmPaused` INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Extended Google Calendar metadata columns
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `attendeesJson` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `remindersJson` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `htmlLink` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `organizerJson` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `visibility` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `attachmentsJson` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `conferencePhone` TEXT")
                // Extended Google Tasks metadata columns
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `webViewLink` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `taskLinksJson` TEXT")
            }
        }

        private val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ai_chat_message` ADD COLUMN `modelUsed` TEXT")
            }
        }

        private val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ai_chat_message` ADD COLUMN `renderBlocksJson` TEXT")
            }
        }

        private val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `pomodoro_sessions` RENAME TO `focus_sessions`")
                db.execSQL("DROP INDEX IF EXISTS `index_pomodoro_sessions_taskId`")
                db.execSQL("DROP INDEX IF EXISTS `index_pomodoro_sessions_date`")
                db.execSQL("DROP INDEX IF EXISTS `index_pomodoro_sessions_startTimestamp`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_taskId` ON `focus_sessions` (`taskId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_date` ON `focus_sessions` (`date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_startTimestamp` ON `focus_sessions` (`startTimestamp`)")
            }
        }

        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `ai_chat_message` (
                        `id` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `toolCalls` TEXT,
                        `toolResults` TEXT,
                        `isStreaming` INTEGER NOT NULL DEFAULT 0,
                        `syncPending` INTEGER NOT NULL DEFAULT 1,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_message_conversationId` ON `ai_chat_message` (`conversationId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_message_timestamp` ON `ai_chat_message` (`timestamp`)")
            }
        }

        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `ai_memory` (
                        `id` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `key` TEXT NOT NULL,
                        `value` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `confidence` REAL NOT NULL,
                        `source` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `lastUsedAt` INTEGER NOT NULL,
                        `syncPending` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_memory_userId` ON `ai_memory` (`userId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_memory_category` ON `ai_memory` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_memory_key` ON `ai_memory` (`key`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `ai_process_log` (
                        `id` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `op` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `model` TEXT,
                        `input` TEXT NOT NULL,
                        `output` TEXT,
                        `toolCalls` TEXT,
                        `durationMs` INTEGER NOT NULL,
                        `success` INTEGER NOT NULL,
                        `error` TEXT,
                        `thought` TEXT,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_process_log_timestamp` ON `ai_process_log` (`timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_process_log_op` ON `ai_process_log` (`op`)")
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `pomodoro_sessions` (
                        `id` TEXT NOT NULL,
                        `taskId` TEXT,
                        `taskTitle` TEXT,
                        `startTimestamp` INTEGER NOT NULL,
                        `endTimestamp` INTEGER NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `date` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pomodoro_sessions_taskId` ON `pomodoro_sessions` (`taskId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pomodoro_sessions_date` ON `pomodoro_sessions` (`date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pomodoro_sessions_startTimestamp` ON `pomodoro_sessions` (`startTimestamp`)")
            }
        }

        private val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `sync_mutations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `taskId` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `actionType` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `attemptCount` INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `isHabit` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `habitSuperStreakCount` INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `isEvent` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `eventIcon` TEXT")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `eventColor` TEXT")
            }
        }

        private val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `assignedByUid` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `assignedByName` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `assignedToUid` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `assignedToName` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `assignmentStatus` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `collabAssigneesJson` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `collabAdminUid` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `collabAdminName` TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns = mutableSetOf<String>()
                val cursor = db.query("PRAGMA table_info(`tasks`)")
                try {
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0) {
                            columns.add(cursor.getString(nameIndex))
                        }
                    }
                } finally {
                    cursor.close()
                }

                fun addColumnIfNeeded(columnName: String, typeAndConstraints: String) {
                    if (!columns.contains(columnName)) {
                        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `$columnName` $typeAndConstraints")
                    }
                }

                addColumnIfNeeded("assignedByUid", "TEXT DEFAULT NULL")
                addColumnIfNeeded("assignedByName", "TEXT DEFAULT NULL")
                addColumnIfNeeded("assignedToUid", "TEXT DEFAULT NULL")
                addColumnIfNeeded("assignedToName", "TEXT DEFAULT NULL")
                addColumnIfNeeded("assignmentStatus", "TEXT DEFAULT NULL")
                addColumnIfNeeded("collabAssigneesJson", "TEXT DEFAULT NULL")
                addColumnIfNeeded("collabAdminUid", "TEXT DEFAULT NULL")
                addColumnIfNeeded("collabAdminName", "TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN reactionsJson TEXT")
            }
        }

        val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `collabSendStatus` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_31_32 = object : Migration(31, 32) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `focus_sessions` ADD COLUMN `durationSelectedSeconds` INTEGER NOT NULL DEFAULT 1500")
                db.execSQL("ALTER TABLE `focus_sessions` ADD COLUMN `actualDurationCompletedSeconds` INTEGER NOT NULL DEFAULT 1500")
                db.execSQL("ALTER TABLE `focus_sessions` ADD COLUMN `completionStatus` TEXT NOT NULL DEFAULT 'COMPLETED'")
                db.execSQL("ALTER TABLE `focus_sessions` ADD COLUMN `createdTimestamp` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_33_34 = object : Migration(33, 34) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN deferredFromDate TEXT")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS archived_tasks (
                        accountUid TEXT NOT NULL, id TEXT NOT NULL, title TEXT NOT NULL, isCompleted INTEGER NOT NULL,
                        createdDate TEXT NOT NULL, createdTimestamp INTEGER NOT NULL, completedTimestamp INTEGER, completedDate
                        TEXT, deadlineTime TEXT, updatedTimestamp INTEGER NOT NULL, source TEXT NOT NULL, deletedFromGoogle
                        INTEGER NOT NULL, isSyncing INTEGER NOT NULL, syncFailed INTEGER NOT NULL, priority INTEGER NOT NULL,
                        description TEXT, recurrenceType TEXT, recurrenceInterval INTEGER, recurrenceDays TEXT, recurrenceEndDate
                        TEXT, recurrenceParentId TEXT, parentTaskId TEXT, tags TEXT, googleCalendarId TEXT, googleRecurrenceInfo
                        TEXT, eventType TEXT, calendarName TEXT, location TEXT, endTime TEXT, meetingLink TEXT, attendeesJson
                        TEXT, remindersJson TEXT, htmlLink TEXT, organizerJson TEXT, visibility TEXT, attachmentsJson TEXT,
                        conferencePhone TEXT, webViewLink TEXT, taskLinksJson TEXT, customAlarmTimeMs INTEGER, isAlarmPaused
                        INTEGER NOT NULL, mediaJson TEXT, linksJson TEXT, subtasksJson TEXT, syncMetadataJson TEXT, snoozedUntil
                        INTEGER, isHabit INTEGER NOT NULL, habitSuperStreakCount INTEGER NOT NULL, isEvent INTEGER NOT NULL,
                        eventIcon TEXT, eventColor TEXT, assignedByUid TEXT, assignedByName TEXT, assignedToUid TEXT,
                        assignedToName TEXT, assignmentStatus TEXT, collabAssigneesJson TEXT, collabAdminUid TEXT,
                        collabAdminName TEXT, reactionsJson TEXT, deferredFromDate TEXT, collabSendStatus TEXT, PRIMARY
                        KEY(accountUid, id)
                    )
                """)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS archived_task_tag_overrides (
                        accountUid TEXT NOT NULL, googleId TEXT NOT NULL, tags TEXT NOT NULL, updatedTimestamp INTEGER NOT NULL,
                        PRIMARY KEY(accountUid, googleId)
                    )
                """)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS archived_sync_mutations (
                        accountUid TEXT NOT NULL, id INTEGER NOT NULL, taskId TEXT NOT NULL, provider TEXT NOT NULL, actionType
                        TEXT NOT NULL, payloadJson TEXT NOT NULL, timestamp INTEGER NOT NULL, attemptCount INTEGER NOT NULL,
                        PRIMARY KEY(accountUid, id)
                    )
                """)
            }
        }

        val MIGRATION_32_33 = object : Migration(32, 33) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE focus_sessions ADD COLUMN ownerUid TEXT")
                db.execSQL("ALTER TABLE focus_sessions ADD COLUMN backupPending INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX index_focus_sessions_ownerUid_backupPending_startTimestamp ON focus_sessions(ownerUid, backupPending, startTimestamp)")
                // v31 had only durationSeconds. v32 filled every old session with a 25-minute placeholder.
                db.execSQL("""
                    UPDATE focus_sessions
                    SET actualDurationCompletedSeconds = durationSeconds,
                        durationSelectedSeconds = durationSeconds, createdTimestamp = startTimestamp
                    WHERE createdTimestamp = 0 AND actualDurationCompletedSeconds = 1500
                        AND durationSelectedSeconds = 1500
                """.trimIndent())
            }
        }
    }
}

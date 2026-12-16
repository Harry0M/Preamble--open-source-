package com.theblankstate.preamble.data

import androidx.room.Embedded
import androidx.room.Entity

// An account occupies either the active tables or these offline rows, never both.
// The compound keys also keep identical task IDs from two accounts separate.

@Entity(tableName = "archived_tasks", primaryKeys = ["accountUid", "id"])
data class ArchivedTask(val accountUid: String, @Embedded val row: Task)


// Name both projections explicitly. Upgraded databases can have a different
// column order from fresh installs. SQLite moves all rows without Kotlin copies.
internal const val TASK_COLUMNS = """
    id, title, isCompleted, createdDate, createdTimestamp, completedTimestamp, completedDate,
    deadlineTime, updatedTimestamp, source, deletedFromGoogle, isSyncing, syncFailed, priority,
    description, recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate,
    recurrenceParentId, parentTaskId, tags, googleCalendarId, googleRecurrenceInfo, eventType,
    calendarName, location, endTime, meetingLink, attendeesJson, remindersJson, htmlLink, organizerJson,
    visibility, attachmentsJson, conferencePhone, webViewLink, taskLinksJson, customAlarmTimeMs,
    isAlarmPaused, mediaJson, linksJson, subtasksJson, syncMetadataJson, snoozedUntil, isHabit,
    habitSuperStreakCount, isEvent, eventIcon, eventColor, assignedByUid, assignedByName, assignedToUid,
    assignedToName, assignmentStatus, collabAssigneesJson, collabAdminUid, collabAdminName,
    reactionsJson, deferredFromDate, collabSendStatus
"""

@Entity(tableName = "archived_task_tag_overrides", primaryKeys = ["accountUid", "googleId"])
data class ArchivedTaskTagOverride(val accountUid: String, @Embedded val row: TaskTagOverride)

@Entity(tableName = "archived_sync_mutations", primaryKeys = ["accountUid", "id"])
data class ArchivedSyncMutation(val accountUid: String, @Embedded val row: SyncMutation)

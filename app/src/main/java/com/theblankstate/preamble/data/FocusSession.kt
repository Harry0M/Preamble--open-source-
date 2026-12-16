package com.theblankstate.preamble.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "focus_sessions",
    indices = [
        Index(value = ["taskId"]),
        Index(value = ["date"]),
        Index(value = ["startTimestamp"]),
        Index(value = ["ownerUid", "backupPending", "startTimestamp"])
    ]
)
data class FocusSession(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val taskId: String? = null,
    val taskTitle: String? = null,
    val startTimestamp: Long,
    val endTimestamp: Long,
    val durationSeconds: Int,
    val durationSelectedSeconds: Int = durationSeconds,
    val actualDurationCompletedSeconds: Int = durationSeconds,
    val completionStatus: String = "COMPLETED", // "COMPLETED" or "STOPPED"
    val createdTimestamp: Long = startTimestamp,
    val date: String, // yyyy-MM-dd
    // Legacy and guest sessions remain on the device. Never infer an owner at login.
    val ownerUid: String? = null,
    @ColumnInfo(defaultValue = "0") val backupPending: Boolean = false
)

package com.example.data.local

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "focus_sessions",
    primaryKeys = ["ownerKey", "sessionId"],
    indices = [
        Index(value = ["ownerKey", "blockId"], unique = true),
        Index(value = ["ownerKey", "dateKey"])
    ]
)
data class FocusSessionEntity(
    val sessionId: String,
    val blockId: String,
    val dateKey: String,
    val status: String, // NOT_STARTED, RUNNING, PAUSED, COMPLETED, CANCELLED
    val plannedDurationMs: Long,
    val initialFocusMs: Long = 0L,
    val accumulatedFocusMs: Long = 0L,
    val totalPausedMs: Long = 0L,
    val firstStartWallMs: Long? = null,
    val endWallMs: Long? = null,
    val activeSegmentStartWallMs: Long? = null,
    val activeSegmentStartElapsedRealtimeMs: Long? = null,
    val activeSegmentBootCount: Int? = null,
    val lastUpdatedWallMs: Long = 0L,
    val ownerKey: String = "default"
)

@Entity(
    tableName = "focus_intervals",
    primaryKeys = ["ownerKey", "id"],
    indices = [
        Index(value = ["ownerKey", "sessionId"]),
        Index(value = ["ownerKey", "blockId"])
    ]
)
data class FocusIntervalEntity(
    val id: String,
    val sessionId: String,
    val blockId: String,
    val kind: String, // FOCUS, PAUSE
    val startWallMs: Long,
    val endWallMs: Long? = null,
    val startElapsedRealtimeMs: Long? = null,
    val endElapsedRealtimeMs: Long? = null,
    val sequenceOrder: Int = 0,
    val ownerKey: String = "default"
)

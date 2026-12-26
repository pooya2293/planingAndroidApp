package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "daily_metrics",
    primaryKeys = ["ownerKey"]
)
data class DailyMetricsEntity(
    val id: Int = 1,
    val calories: Int,
    val proteinGrams: Int,
    val waterLiters: Float,
    val waterMaxLiters: Float,
    val caffeineCount: Int,
    val caffeineMax: Int,
    val cigCount: Int,
    val cigMax: Int,
    val streakDays: Int,
    val earnedUsd: Double,
    val bedtimeMins: Int,
    val locationName: String,
    val activeQuickLogIdsCsv: String,
    val habitCountsCsv: String,
    val weeklyHolidaysCsv: String = "FRIDAY",
    val streakDailyRequirement: Int = 3,
    val sleepTrackingStartMins: Int = 1320,
    val sleepConfirmMins: Int = 180,
    val ownerKey: String = "default"
)

@Entity(
    tableName = "day_metrics",
    primaryKeys = ["ownerKey", "dateKey"],
    indices = [Index(value = ["ownerKey"]), Index(value = ["dateKey"])]
)
data class DayMetricsEntity(
    val dateKey: String,
    val calories: Int,
    val proteinGrams: Int,
    val waterLiters: Float,
    val waterMaxLiters: Float,
    val caffeineCount: Int,
    val caffeineMax: Int,
    val cigCount: Int,
    val cigMax: Int,
    val activeQuickLogIdsCsv: String,
    val habitCountsCsv: String,
    val ownerKey: String = "default"
)

@Entity(
    tableName = "schedule_blocks",
    primaryKeys = ["ownerKey", "id"],
    indices = [Index(value = ["ownerKey", "dateKey"]), Index(value = ["dateKey"])]
)
data class ScheduleBlockEntity(
    val id: String,
    val dateKey: String,
    val periodName: String,
    val startTime: String,
    val endTime: String,
    val label: String,
    val fillHex: Long,
    val iconKey: String,
    val isCompleted: Boolean,
    val sortOrder: Int,
    val executionStatus: String = if (isCompleted) "COMPLETED" else "SCHEDULED",
    val focusStartedAtMillis: Long? = null,
    val focusElapsedMs: Long = 0L,
    val isFocusPaused: Boolean = false,
    val startPromptSent: Boolean = false,
    val endPromptSent: Boolean = false,
    val isManualFocus: Boolean = false,
    val activityId: String? = null,
    val goalId: String? = null,
    val scheduledActivityId: String? = null,
    val ownerKey: String = "default"
)

@Entity(
    tableName = "upcoming_activities",
    primaryKeys = ["ownerKey", "id"],
    indices = [Index(value = ["ownerKey", "dateKey"]), Index(value = ["dateKey"])]
)
data class UpcomingActivityEntity(
    val id: String,
    val dateKey: String,
    val title: String,
    val durationLabel: String,
    val progressFraction: Float,
    val fillHex: Long,
    val iconKey: String,
    val isCompleted: Boolean,
    val linkedBlockId: String?,
    val sortOrder: Int,
    val activityId: String? = null,
    val goalId: String? = null,
    val scheduledActivityId: String? = null,
    val ownerKey: String = "default"
)

@Entity(
    tableName = "goals",
    primaryKeys = ["ownerKey", "id"],
    indices = [Index(value = ["ownerKey"])]
)
data class GoalEntity(
    val id: String,
    val title: String,
    val percent: Int,
    val fillHex: Long,
    val iconKey: String,
    val sortOrder: Int,
    val ownerKey: String = "default"
)

@Entity(
    tableName = "goal_nodes",
    primaryKeys = ["ownerKey", "id"],
    indices = [Index(value = ["parentGoalId"]), Index(value = ["ownerKey"])]
)
data class GoalNodeEntity(
    val id: String,
    val title: String,
    val parentGoalId: String?,
    val level: Int,
    val fillHex: Long,
    val iconKey: String,
    val sortOrder: Int,
    val ownerKey: String = "default"
)

@Entity(
    tableName = "goal_activities",
    primaryKeys = ["ownerKey", "id"],
    indices = [Index(value = ["goalId"]), Index(value = ["ownerKey"])]
)
data class GoalActivityEntity(
    val id: String,
    val title: String,
    val goalId: String,
    val description: String,
    val status: String,
    val fillHex: Long,
    val iconKey: String,
    val defaultDurationMins: Int,
    val isArchived: Boolean = false,
    val sortOrder: Int,
    val ownerKey: String = "default"
)

@Entity(
    tableName = "scheduled_activities",
    primaryKeys = ["ownerKey", "id"],
    indices = [
        Index(value = ["activityId"]),
        Index(value = ["date"]),
        Index(value = ["ownerKey"]),
        Index(
            value = ["ownerKey", "activityId", "date", "startTime", "endTime"],
            unique = true
        )
    ]
)
data class ScheduledActivityEntity(
    val id: String,
    val activityId: String,
    val date: String,
    val startTime: String,
    val endTime: String,
    val linkedBlockBaseId: String? = null,
    val ownerKey: String = "default"
)

@Entity(tableName = "goal_seed_state")
data class GoalSeedStateEntity(
    @PrimaryKey val ownerKey: String,
    val seededAtMillis: Long
)

@Entity(tableName = "legacy_migration_state")
data class LegacyMigrationStateEntity(
    @PrimaryKey val key: String = "legacy_default_claim",
    val claimedByOwnerKey: String? = null,
    val dismissedByOwnerKeysCsv: String = "",
    val updatedAtMillis: Long = 0L
)

@Entity(tableName = "local_accounts")
data class LocalAccountEntity(
    @PrimaryKey val id: String,
    val username: String,
    val usernameLower: String,
    val passwordSaltBase64: String,
    val passwordHashBase64: String,
    val avatarUri: String?,
    val linkedGoogleUid: String?,
    val cloudMigrationPending: Boolean = false,
    val cloudMigrationStarted: Boolean = false,
    val createdAtMillis: Long
)

@Entity(tableName = "auth_session")
data class AuthSessionEntity(
    @PrimaryKey val id: Int = 1,
    val mode: String, // "NONE", "GOOGLE", "LOCAL"
    val activeLocalAccountId: String?,
    val activeGoogleUid: String?,
    val googleAvatarOverrideUri: String?,
    val googleUsernameOverride: String?
)

object PendingSyncEntityType {
    const val SETTINGS = "SETTINGS"
    const val DAY_METRICS = "DAY_METRICS"
    const val SCHEDULE_BLOCK = "SCHEDULE_BLOCK"
    const val UPCOMING_ACTIVITY = "UPCOMING_ACTIVITY"
    const val GOAL = "GOAL"
    const val GOAL_NODE = "GOAL_NODE"
    const val GOAL_ACTIVITY = "GOAL_ACTIVITY"
    const val SCHEDULED_ACTIVITY = "SCHEDULED_ACTIVITY"
    const val SLEEP_RECORD = "SLEEP_RECORD"
}

object PendingSyncOperation {
    const val UPSERT = "UPSERT"
    const val DELETE = "DELETE"
}

@Entity(
    tableName = "pending_sync_changes",
    primaryKeys = ["ownerKey", "entityType", "entityId"],
    indices = [Index(value = ["ownerKey"])]
)
data class PendingSyncChangeEntity(
    val ownerKey: String,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val updatedAtMillis: Long,
    val lastError: String? = null
)

@Entity(
    tableName = "sleep_records",
    primaryKeys = ["ownerKey", "id"],
    indices = [
        Index(value = ["ownerKey"]),
        Index(value = ["ownerKey", "dateKey"])
    ]
)
data class SleepRecordEntity(
    val id: String,
    val dateKey: String,
    val bedtimeEpochMs: Long,
    val wakeEpochMs: Long,
    val durationMinutes: Int,
    val source: String,
    val confidence: String,
    val detectedAlarmEpochMs: Long? = null,
    val isUserEdited: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
    val ownerKey: String = "default"
)


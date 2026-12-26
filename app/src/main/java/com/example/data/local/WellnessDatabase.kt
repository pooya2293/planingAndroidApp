package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DailyMetricsEntity::class,
        DayMetricsEntity::class,
        ScheduleBlockEntity::class,
        UpcomingActivityEntity::class,
        GoalEntity::class,
        GoalNodeEntity::class,
        GoalActivityEntity::class,
        ScheduledActivityEntity::class,
        GoalSeedStateEntity::class,
        LegacyMigrationStateEntity::class,
        LocalAccountEntity::class,
        AuthSessionEntity::class,
        PendingSyncChangeEntity::class,
        SleepRecordEntity::class,
        FocusSessionEntity::class,
        FocusIntervalEntity::class
    ],
    version = 15,
    exportSchema = false
)
abstract class WellnessDatabase : RoomDatabase() {
    abstract fun wellnessDao(): WellnessDao
    abstract fun goalTreeDao(): GoalTreeDao
    abstract fun syncOutboxDao(): SyncOutboxDao
    abstract fun sleepRecordDao(): SleepRecordDao
    abstract fun focusSessionDao(): FocusSessionDao

    companion object {
        @Volatile
        private var INSTANCE: WellnessDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_accounts` (
                        `id` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `usernameLower` TEXT NOT NULL,
                        `passwordSaltBase64` TEXT NOT NULL,
                        `passwordHashBase64` TEXT NOT NULL,
                        `avatarUri` TEXT,
                        `linkedGoogleUid` TEXT,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `auth_session` (
                        `id` INTEGER NOT NULL,
                        `mode` TEXT NOT NULL,
                        `activeLocalAccountId` TEXT,
                        `activeGoogleUid` TEXT,
                        `googleAvatarOverrideUri` TEXT,
                        `googleUsernameOverride` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val todayKey = java.time.LocalDate.now().toString()
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `day_metrics` (
                        `dateKey` TEXT NOT NULL,
                        `calories` INTEGER NOT NULL,
                        `proteinGrams` INTEGER NOT NULL,
                        `waterLiters` REAL NOT NULL,
                        `waterMaxLiters` REAL NOT NULL,
                        `caffeineCount` INTEGER NOT NULL,
                        `caffeineMax` INTEGER NOT NULL,
                        `cigCount` INTEGER NOT NULL,
                        `cigMax` INTEGER NOT NULL,
                        `activeQuickLogIdsCsv` TEXT NOT NULL,
                        `habitCountsCsv` TEXT NOT NULL,
                        PRIMARY KEY(`dateKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `day_metrics` (
                        `dateKey`, `calories`, `proteinGrams`, `waterLiters`, `waterMaxLiters`,
                        `caffeineCount`, `caffeineMax`, `cigCount`, `cigMax`,
                        `activeQuickLogIdsCsv`, `habitCountsCsv`
                    )
                    SELECT '$todayKey', `calories`, `proteinGrams`, `waterLiters`, `waterMaxLiters`,
                           `caffeineCount`, `caffeineMax`, `cigCount`, `cigMax`,
                           `activeQuickLogIdsCsv`, `habitCountsCsv`
                    FROM `daily_metrics` WHERE `id` = 1
                    """.trimIndent()
                )
                db.execSQL(
                    "ALTER TABLE `schedule_blocks` ADD COLUMN `dateKey` TEXT NOT NULL DEFAULT '$todayKey'"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_schedule_blocks_dateKey` ON `schedule_blocks` (`dateKey`)"
                )
                db.execSQL(
                    "ALTER TABLE `upcoming_activities` ADD COLUMN `dateKey` TEXT NOT NULL DEFAULT '$todayKey'"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_upcoming_activities_dateKey` ON `upcoming_activities` (`dateKey`)"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `daily_metrics` ADD COLUMN `weeklyHolidaysCsv` TEXT NOT NULL DEFAULT 'FRIDAY'"
                )
                db.execSQL(
                    "ALTER TABLE `daily_metrics` ADD COLUMN `streakDailyRequirement` INTEGER NOT NULL DEFAULT 3"
                )
                db.execSQL(
                    "ALTER TABLE `schedule_blocks` ADD COLUMN `executionStatus` TEXT NOT NULL DEFAULT 'SCHEDULED'"
                )
                db.execSQL(
                    "ALTER TABLE `schedule_blocks` ADD COLUMN `focusStartedAtMillis` INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE `schedule_blocks` ADD COLUMN `focusElapsedMs` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `schedule_blocks` ADD COLUMN `isFocusPaused` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `schedule_blocks` ADD COLUMN `startPromptSent` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `schedule_blocks` ADD COLUMN `endPromptSent` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "UPDATE `schedule_blocks` SET `executionStatus` = 'COMPLETED' WHERE `isCompleted` = 1"
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `schedule_blocks` ADD COLUMN `isManualFocus` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_nodes` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `parentGoalId` TEXT,
                        `level` INTEGER NOT NULL,
                        `fillHex` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_goal_nodes_parentGoalId` ON `goal_nodes` (`parentGoalId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_activities` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `goalId` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `fillHex` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `defaultDurationMins` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL DEFAULT 0,
                        `sortOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_goal_activities_goalId` ON `goal_activities` (`goalId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scheduled_activities` (
                        `id` TEXT NOT NULL,
                        `activityId` TEXT NOT NULL,
                        `date` TEXT NOT NULL,
                        `startTime` TEXT NOT NULL,
                        `endTime` TEXT NOT NULL,
                        `linkedBlockBaseId` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_scheduled_activities_activityId` ON `scheduled_activities` (`activityId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_scheduled_activities_date` ON `scheduled_activities` (`date`)"
                )
                db.execSQL("ALTER TABLE `schedule_blocks` ADD COLUMN `activityId` TEXT")
                db.execSQL("ALTER TABLE `schedule_blocks` ADD COLUMN `goalId` TEXT")
                db.execSQL("ALTER TABLE `schedule_blocks` ADD COLUMN `scheduledActivityId` TEXT")
                db.execSQL("ALTER TABLE `upcoming_activities` ADD COLUMN `activityId` TEXT")
                db.execSQL("ALTER TABLE `upcoming_activities` ADD COLUMN `goalId` TEXT")
                db.execSQL("ALTER TABLE `upcoming_activities` ADD COLUMN `scheduledActivityId` TEXT")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `goal_nodes` ADD COLUMN `ownerKey` TEXT NOT NULL DEFAULT 'default'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_nodes_ownerKey` ON `goal_nodes` (`ownerKey`)")
                db.execSQL("ALTER TABLE `goal_activities` ADD COLUMN `ownerKey` TEXT NOT NULL DEFAULT 'default'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_activities_ownerKey` ON `goal_activities` (`ownerKey`)")
                db.execSQL("ALTER TABLE `scheduled_activities` ADD COLUMN `ownerKey` TEXT NOT NULL DEFAULT 'default'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_activities_ownerKey` ON `scheduled_activities` (`ownerKey`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_seed_state` (
                        `ownerKey` TEXT NOT NULL,
                        `seededAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`ownerKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Rebuild daily_metrics with PK ownerKey (preserving existing row as 'default')
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_metrics_new` (
                        `id` INTEGER NOT NULL,
                        `calories` INTEGER NOT NULL,
                        `proteinGrams` INTEGER NOT NULL,
                        `waterLiters` REAL NOT NULL,
                        `waterMaxLiters` REAL NOT NULL,
                        `caffeineCount` INTEGER NOT NULL,
                        `caffeineMax` INTEGER NOT NULL,
                        `cigCount` INTEGER NOT NULL,
                        `cigMax` INTEGER NOT NULL,
                        `streakDays` INTEGER NOT NULL,
                        `earnedUsd` REAL NOT NULL,
                        `bedtimeMins` INTEGER NOT NULL,
                        `locationName` TEXT NOT NULL,
                        `activeQuickLogIdsCsv` TEXT NOT NULL,
                        `habitCountsCsv` TEXT NOT NULL,
                        `weeklyHolidaysCsv` TEXT NOT NULL,
                        `streakDailyRequirement` INTEGER NOT NULL,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `daily_metrics_new` (
                        `id`, `calories`, `proteinGrams`, `waterLiters`, `waterMaxLiters`,
                        `caffeineCount`, `caffeineMax`, `cigCount`, `cigMax`,
                        `streakDays`, `earnedUsd`, `bedtimeMins`, `locationName`,
                        `activeQuickLogIdsCsv`, `habitCountsCsv`, `weeklyHolidaysCsv`,
                        `streakDailyRequirement`, `ownerKey`
                    )
                    SELECT `id`, `calories`, `proteinGrams`, `waterLiters`, `waterMaxLiters`,
                           `caffeineCount`, `caffeineMax`, `cigCount`, `cigMax`,
                           `streakDays`, `earnedUsd`, `bedtimeMins`, `locationName`,
                           `activeQuickLogIdsCsv`, `habitCountsCsv`, `weeklyHolidaysCsv`,
                           `streakDailyRequirement`, 'default'
                    FROM `daily_metrics`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `daily_metrics`")
                db.execSQL("ALTER TABLE `daily_metrics_new` RENAME TO `daily_metrics`")

                // 2. Rebuild day_metrics with PK (ownerKey, dateKey)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `day_metrics_new` (
                        `dateKey` TEXT NOT NULL,
                        `calories` INTEGER NOT NULL,
                        `proteinGrams` INTEGER NOT NULL,
                        `waterLiters` REAL NOT NULL,
                        `waterMaxLiters` REAL NOT NULL,
                        `caffeineCount` INTEGER NOT NULL,
                        `caffeineMax` INTEGER NOT NULL,
                        `cigCount` INTEGER NOT NULL,
                        `cigMax` INTEGER NOT NULL,
                        `activeQuickLogIdsCsv` TEXT NOT NULL,
                        `habitCountsCsv` TEXT NOT NULL,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `dateKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `day_metrics_new` (
                        `dateKey`, `calories`, `proteinGrams`, `waterLiters`, `waterMaxLiters`,
                        `caffeineCount`, `caffeineMax`, `cigCount`, `cigMax`,
                        `activeQuickLogIdsCsv`, `habitCountsCsv`, `ownerKey`
                    )
                    SELECT `dateKey`, `calories`, `proteinGrams`, `waterLiters`, `waterMaxLiters`,
                           `caffeineCount`, `caffeineMax`, `cigCount`, `cigMax`,
                           `activeQuickLogIdsCsv`, `habitCountsCsv`, 'default'
                    FROM `day_metrics`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `day_metrics`")
                db.execSQL("ALTER TABLE `day_metrics_new` RENAME TO `day_metrics`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_day_metrics_ownerKey` ON `day_metrics` (`ownerKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_day_metrics_dateKey` ON `day_metrics` (`dateKey`)")

                // 3. Rebuild schedule_blocks with PK (ownerKey, id)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `schedule_blocks_new` (
                        `id` TEXT NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `periodName` TEXT NOT NULL,
                        `startTime` TEXT NOT NULL,
                        `endTime` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `fillHex` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `executionStatus` TEXT NOT NULL,
                        `focusStartedAtMillis` INTEGER,
                        `focusElapsedMs` INTEGER NOT NULL,
                        `isFocusPaused` INTEGER NOT NULL,
                        `startPromptSent` INTEGER NOT NULL,
                        `endPromptSent` INTEGER NOT NULL,
                        `isManualFocus` INTEGER NOT NULL,
                        `activityId` TEXT,
                        `goalId` TEXT,
                        `scheduledActivityId` TEXT,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `schedule_blocks_new` (
                        `id`, `dateKey`, `periodName`, `startTime`, `endTime`, `label`,
                        `fillHex`, `iconKey`, `isCompleted`, `sortOrder`, `executionStatus`,
                        `focusStartedAtMillis`, `focusElapsedMs`, `isFocusPaused`,
                        `startPromptSent`, `endPromptSent`, `isManualFocus`,
                        `activityId`, `goalId`, `scheduledActivityId`, `ownerKey`
                    )
                    SELECT `id`, `dateKey`, `periodName`, `startTime`, `endTime`, `label`,
                           `fillHex`, `iconKey`, `isCompleted`, `sortOrder`, `executionStatus`,
                           `focusStartedAtMillis`, `focusElapsedMs`, `isFocusPaused`,
                           `startPromptSent`, `endPromptSent`, `isManualFocus`,
                           `activityId`, `goalId`, `scheduledActivityId`, 'default'
                    FROM `schedule_blocks`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `schedule_blocks`")
                db.execSQL("ALTER TABLE `schedule_blocks_new` RENAME TO `schedule_blocks`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_blocks_ownerKey_dateKey` ON `schedule_blocks` (`ownerKey`, `dateKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_blocks_dateKey` ON `schedule_blocks` (`dateKey`)")

                // 4. Rebuild upcoming_activities with PK (ownerKey, id)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `upcoming_activities_new` (
                        `id` TEXT NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `durationLabel` TEXT NOT NULL,
                        `progressFraction` REAL NOT NULL,
                        `fillHex` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `linkedBlockId` TEXT,
                        `sortOrder` INTEGER NOT NULL,
                        `activityId` TEXT,
                        `goalId` TEXT,
                        `scheduledActivityId` TEXT,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `upcoming_activities_new` (
                        `id`, `dateKey`, `title`, `durationLabel`, `progressFraction`,
                        `fillHex`, `iconKey`, `isCompleted`, `linkedBlockId`, `sortOrder`,
                        `activityId`, `goalId`, `scheduledActivityId`, `ownerKey`
                    )
                    SELECT `id`, `dateKey`, `title`, `durationLabel`, `progressFraction`,
                           `fillHex`, `iconKey`, `isCompleted`, `linkedBlockId`, `sortOrder`,
                           `activityId`, `goalId`, `scheduledActivityId`, 'default'
                    FROM `upcoming_activities`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `upcoming_activities`")
                db.execSQL("ALTER TABLE `upcoming_activities_new` RENAME TO `upcoming_activities`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_upcoming_activities_ownerKey_dateKey` ON `upcoming_activities` (`ownerKey`, `dateKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_upcoming_activities_dateKey` ON `upcoming_activities` (`dateKey`)")

                // 5. Rebuild goals with PK (ownerKey, id)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goals_new` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `percent` INTEGER NOT NULL,
                        `fillHex` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `goals_new` (
                        `id`, `title`, `percent`, `fillHex`, `iconKey`, `sortOrder`, `ownerKey`
                    )
                    SELECT `id`, `title`, `percent`, `fillHex`, `iconKey`, `sortOrder`, 'default'
                    FROM `goals`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `goals`")
                db.execSQL("ALTER TABLE `goals_new` RENAME TO `goals`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goals_ownerKey` ON `goals` (`ownerKey`)")

                // 6. Rebuild goal_nodes with PK (ownerKey, id), preserving existing ownerKey!
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_nodes_new` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `parentGoalId` TEXT,
                        `level` INTEGER NOT NULL,
                        `fillHex` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `goal_nodes_new` (
                        `id`, `title`, `parentGoalId`, `level`, `fillHex`, `iconKey`, `sortOrder`, `ownerKey`
                    )
                    SELECT `id`, `title`, `parentGoalId`, `level`, `fillHex`, `iconKey`, `sortOrder`, `ownerKey`
                    FROM `goal_nodes`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `goal_nodes`")
                db.execSQL("ALTER TABLE `goal_nodes_new` RENAME TO `goal_nodes`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_nodes_parentGoalId` ON `goal_nodes` (`parentGoalId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_nodes_ownerKey` ON `goal_nodes` (`ownerKey`)")

                // 7. Rebuild goal_activities with PK (ownerKey, id), preserving existing ownerKey!
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_activities_new` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `goalId` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `fillHex` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `defaultDurationMins` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `goal_activities_new` (
                        `id`, `title`, `goalId`, `description`, `status`, `fillHex`,
                        `iconKey`, `defaultDurationMins`, `isArchived`, `sortOrder`, `ownerKey`
                    )
                    SELECT `id`, `title`, `goalId`, `description`, `status`, `fillHex`,
                           `iconKey`, `defaultDurationMins`, `isArchived`, `sortOrder`, `ownerKey`
                    FROM `goal_activities`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `goal_activities`")
                db.execSQL("ALTER TABLE `goal_activities_new` RENAME TO `goal_activities`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_activities_goalId` ON `goal_activities` (`goalId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_activities_ownerKey` ON `goal_activities` (`ownerKey`)")

                // 8. Rebuild scheduled_activities with PK (ownerKey, id), preserving existing ownerKey!
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scheduled_activities_new` (
                        `id` TEXT NOT NULL,
                        `activityId` TEXT NOT NULL,
                        `date` TEXT NOT NULL,
                        `startTime` TEXT NOT NULL,
                        `endTime` TEXT NOT NULL,
                        `linkedBlockBaseId` TEXT,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `scheduled_activities_new` (
                        `id`, `activityId`, `date`, `startTime`, `endTime`, `linkedBlockBaseId`, `ownerKey`
                    )
                    SELECT `id`, `activityId`, `date`, `startTime`, `endTime`, `linkedBlockBaseId`, `ownerKey`
                    FROM `scheduled_activities`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `scheduled_activities`")
                db.execSQL("ALTER TABLE `scheduled_activities_new` RENAME TO `scheduled_activities`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_activities_activityId` ON `scheduled_activities` (`activityId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_activities_date` ON `scheduled_activities` (`date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_activities_ownerKey` ON `scheduled_activities` (`ownerKey`)")

                // 9. Create safe legacy migration state table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `legacy_migration_state` (
                        `key` TEXT NOT NULL,
                        `claimedByOwnerKey` TEXT,
                        `dismissedByOwnerKeysCsv` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`key`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `local_accounts` ADD COLUMN `cloudMigrationPending` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `local_accounts` ADD COLUMN `cloudMigrationStarted` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_sync_changes` (
                        `ownerKey` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `entityId` TEXT NOT NULL,
                        `operation` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        `lastError` TEXT,
                        PRIMARY KEY(`ownerKey`, `entityType`, `entityId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pending_sync_changes_ownerKey` ON `pending_sync_changes` (`ownerKey`)"
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sleep_records` (
                        `id` TEXT NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `bedtimeEpochMs` INTEGER NOT NULL,
                        `wakeEpochMs` INTEGER NOT NULL,
                        `durationMinutes` INTEGER NOT NULL,
                        `source` TEXT NOT NULL,
                        `confidence` TEXT NOT NULL,
                        `detectedAlarmEpochMs` INTEGER,
                        `isUserEdited` INTEGER NOT NULL DEFAULT 0,
                        `updatedAtEpochMs` INTEGER NOT NULL DEFAULT 0,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sleep_records_ownerKey` ON `sleep_records` (`ownerKey`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sleep_records_ownerKey_dateKey` ON `sleep_records` (`ownerKey`, `dateKey`)"
                )
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `daily_metrics` ADD COLUMN `sleepTrackingStartMins` INTEGER NOT NULL DEFAULT 1320"
                )
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `daily_metrics` ADD COLUMN `sleepConfirmMins` INTEGER NOT NULL DEFAULT 180"
                )
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Remove only exact duplicate scheduling slots before adding the unique index,
                // keeping the earliest canonical row for every (ownerKey, activityId, date, startTime, endTime).
                db.execSQL(
                    """
                    DELETE FROM `scheduled_activities`
                    WHERE rowid NOT IN (
                        SELECT MIN(rowid)
                        FROM `scheduled_activities`
                        GROUP BY `ownerKey`, `activityId`, `date`, `startTime`, `endTime`
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS
                        `index_scheduled_activities_ownerKey_activityId_date_startTime_endTime`
                    ON `scheduled_activities` (`ownerKey`, `activityId`, `date`, `startTime`, `endTime`)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `focus_sessions` (
                        `sessionId` TEXT NOT NULL,
                        `blockId` TEXT NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `plannedDurationMs` INTEGER NOT NULL,
                        `initialFocusMs` INTEGER NOT NULL,
                        `accumulatedFocusMs` INTEGER NOT NULL,
                        `totalPausedMs` INTEGER NOT NULL,
                        `firstStartWallMs` INTEGER,
                        `endWallMs` INTEGER,
                        `activeSegmentStartWallMs` INTEGER,
                        `activeSegmentStartElapsedRealtimeMs` INTEGER,
                        `activeSegmentBootCount` INTEGER,
                        `lastUpdatedWallMs` INTEGER NOT NULL,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `sessionId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_focus_sessions_ownerKey_blockId` ON `focus_sessions` (`ownerKey`, `blockId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_focus_sessions_ownerKey_dateKey` ON `focus_sessions` (`ownerKey`, `dateKey`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `focus_intervals` (
                        `id` TEXT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `blockId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `startWallMs` INTEGER NOT NULL,
                        `endWallMs` INTEGER,
                        `startElapsedRealtimeMs` INTEGER,
                        `endElapsedRealtimeMs` INTEGER,
                        `sequenceOrder` INTEGER NOT NULL,
                        `ownerKey` TEXT NOT NULL,
                        PRIMARY KEY(`ownerKey`, `id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_focus_intervals_ownerKey_sessionId` ON `focus_intervals` (`ownerKey`, `sessionId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_focus_intervals_ownerKey_blockId` ON `focus_intervals` (`ownerKey`, `blockId`)"
                )
            }
        }

        fun getInstance(context: Context): WellnessDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    WellnessDatabase::class.java,
                    "sketchbook_wellness.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15
                    )
                    .build().also { INSTANCE = it }
            }
        }
    }
}

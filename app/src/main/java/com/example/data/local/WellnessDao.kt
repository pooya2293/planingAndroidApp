package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class DateCountSummaryTuple(
    val dateKey: String,
    val totalCount: Int,
    val completedCount: Int
)

@Dao
interface WellnessDao {
    // Global metrics / gamification metadata scoped by ownerKey
    @Query("SELECT * FROM daily_metrics WHERE ownerKey = :ownerKey LIMIT 1")
    fun observeMetrics(ownerKey: String): Flow<DailyMetricsEntity?>

    @Query("SELECT * FROM daily_metrics WHERE ownerKey = :ownerKey LIMIT 1")
    suspend fun getMetricsOnce(ownerKey: String): DailyMetricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetrics(entity: DailyMetricsEntity)

    // Date-isolated daily metrics scoped by ownerKey
    @Query("SELECT * FROM day_metrics WHERE ownerKey = :ownerKey AND dateKey = :dateKey")
    fun observeDayMetrics(ownerKey: String, dateKey: String): Flow<DayMetricsEntity?>

    @Query("SELECT * FROM day_metrics WHERE ownerKey = :ownerKey AND dateKey = :dateKey")
    suspend fun getDayMetricsOnce(ownerKey: String, dateKey: String): DayMetricsEntity?

    @Query("SELECT * FROM day_metrics WHERE ownerKey = :ownerKey ORDER BY dateKey ASC")
    suspend fun getAllDayMetricsOnce(ownerKey: String): List<DayMetricsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayMetrics(entity: DayMetricsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayMetricsList(entities: List<DayMetricsEntity>)

    @Query("DELETE FROM day_metrics WHERE ownerKey = :ownerKey AND dateKey IN (:dateKeys)")
    suspend fun deleteDayMetricsByDateKeys(ownerKey: String, dateKeys: List<String>)

    // Date-isolated schedule blocks scoped by ownerKey
    @Query("SELECT * FROM schedule_blocks WHERE ownerKey = :ownerKey AND dateKey = :dateKey ORDER BY sortOrder ASC, startTime ASC")
    fun observeScheduleBlocksForDate(ownerKey: String, dateKey: String): Flow<List<ScheduleBlockEntity>>

    @Query("SELECT * FROM schedule_blocks WHERE ownerKey = :ownerKey AND dateKey = :dateKey ORDER BY sortOrder ASC, startTime ASC")
    suspend fun getBlocksForDateOnce(ownerKey: String, dateKey: String): List<ScheduleBlockEntity>

    @Query("SELECT * FROM schedule_blocks WHERE ownerKey = :ownerKey AND id = :id")
    suspend fun getBlockById(ownerKey: String, id: String): ScheduleBlockEntity?

    @Query("SELECT COUNT(*) FROM schedule_blocks WHERE ownerKey = :ownerKey")
    suspend fun countAllScheduleBlocks(ownerKey: String): Int

    @Query("SELECT COUNT(*) FROM schedule_blocks WHERE ownerKey = :ownerKey AND dateKey = :dateKey")
    suspend fun countScheduleBlocksForDate(ownerKey: String, dateKey: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduleBlocks(blocks: List<ScheduleBlockEntity>)

    @Query("SELECT * FROM schedule_blocks WHERE ownerKey = :ownerKey ORDER BY dateKey ASC, sortOrder ASC, startTime ASC")
    fun observeAllScheduleBlocks(ownerKey: String): Flow<List<ScheduleBlockEntity>>

    @Query("SELECT * FROM schedule_blocks WHERE ownerKey = :ownerKey ORDER BY dateKey ASC, sortOrder ASC, startTime ASC")
    suspend fun getAllScheduleBlocksOnce(ownerKey: String): List<ScheduleBlockEntity>

    @Query("SELECT * FROM schedule_blocks WHERE ownerKey = :ownerKey AND dateKey IN (:dateKeys) ORDER BY dateKey ASC, sortOrder ASC, startTime ASC")
    suspend fun getScheduleBlocksForDatesOnce(ownerKey: String, dateKeys: List<String>): List<ScheduleBlockEntity>

    @Query("DELETE FROM schedule_blocks WHERE ownerKey = :ownerKey AND dateKey = :dateKey AND periodName = :periodName")
    suspend fun deleteBlocksByDateAndPeriod(ownerKey: String, dateKey: String, periodName: String)

    @Query("DELETE FROM schedule_blocks WHERE ownerKey = :ownerKey AND dateKey = :dateKey AND (id = :id OR id LIKE :prefix)")
    suspend fun deleteBlocksByDateAndIdOrPrefix(ownerKey: String, dateKey: String, id: String, prefix: String)

    @Query("DELETE FROM schedule_blocks WHERE ownerKey = :ownerKey AND id IN (:ids)")
    suspend fun deleteScheduleBlocksByIds(ownerKey: String, ids: List<String>)

    // Date-isolated upcoming activities scoped by ownerKey
    @Query("SELECT * FROM upcoming_activities WHERE ownerKey = :ownerKey AND dateKey = :dateKey ORDER BY sortOrder ASC")
    fun observeUpcomingActivitiesForDate(ownerKey: String, dateKey: String): Flow<List<UpcomingActivityEntity>>

    @Query("SELECT * FROM upcoming_activities WHERE ownerKey = :ownerKey ORDER BY dateKey ASC, sortOrder ASC")
    fun observeAllUpcomingActivities(ownerKey: String): Flow<List<UpcomingActivityEntity>>

    @Query("SELECT * FROM upcoming_activities WHERE ownerKey = :ownerKey ORDER BY dateKey ASC, sortOrder ASC")
    suspend fun getAllUpcomingActivitiesOnce(ownerKey: String): List<UpcomingActivityEntity>

    @Query("SELECT * FROM upcoming_activities WHERE ownerKey = :ownerKey AND dateKey = :dateKey ORDER BY sortOrder ASC")
    suspend fun getUpcomingActivitiesForDateOnce(ownerKey: String, dateKey: String): List<UpcomingActivityEntity>

    @Query("SELECT * FROM upcoming_activities WHERE ownerKey = :ownerKey AND id = :id")
    suspend fun getUpcomingActivityById(ownerKey: String, id: String): UpcomingActivityEntity?

    @Query("SELECT COUNT(*) FROM upcoming_activities WHERE ownerKey = :ownerKey")
    suspend fun countAllUpcomingActivities(ownerKey: String): Int

    @Query("SELECT COUNT(*) FROM upcoming_activities WHERE ownerKey = :ownerKey AND dateKey = :dateKey")
    suspend fun countUpcomingActivitiesForDate(ownerKey: String, dateKey: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUpcomingActivities(activities: List<UpcomingActivityEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUpcomingActivity(activity: UpcomingActivityEntity)

    @Query("DELETE FROM upcoming_activities WHERE ownerKey = :ownerKey AND id = :id")
    suspend fun deleteUpcomingActivity(ownerKey: String, id: String)

    @Query("DELETE FROM upcoming_activities WHERE ownerKey = :ownerKey AND id IN (:ids)")
    suspend fun deleteUpcomingActivitiesByIds(ownerKey: String, ids: List<String>)

    // Batch range summaries for progressive Monthly Calendar Path scoped by ownerKey
    @Query(
        """
        SELECT dateKey,
               COUNT(*) AS totalCount,
               COALESCE(SUM(CASE WHEN isCompleted = 1 THEN 1 ELSE 0 END), 0) AS completedCount
        FROM upcoming_activities
        WHERE ownerKey = :ownerKey AND dateKey >= :startDateKey AND dateKey <= :endDateKey
        GROUP BY dateKey
        """
    )
    fun observeActivitySummariesInRange(
        ownerKey: String,
        startDateKey: String,
        endDateKey: String
    ): Flow<List<DateCountSummaryTuple>>

    @Query(
        """
        SELECT dateKey,
               COUNT(*) AS totalCount,
               COALESCE(SUM(CASE WHEN isCompleted = 1 THEN 1 ELSE 0 END), 0) AS completedCount
        FROM schedule_blocks
        WHERE ownerKey = :ownerKey AND dateKey >= :startDateKey AND dateKey <= :endDateKey
        GROUP BY dateKey
        """
    )
    fun observeBlockSummariesInRange(
        ownerKey: String,
        startDateKey: String,
        endDateKey: String
    ): Flow<List<DateCountSummaryTuple>>

    // Goals scoped by ownerKey
    @Query("SELECT * FROM goals WHERE ownerKey = :ownerKey ORDER BY sortOrder ASC")
    fun observeGoals(ownerKey: String): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals WHERE ownerKey = :ownerKey ORDER BY sortOrder ASC")
    suspend fun getAllGoalsOnce(ownerKey: String): List<GoalEntity>

    @Query("SELECT COUNT(*) FROM goals WHERE ownerKey = :ownerKey")
    suspend fun countGoals(ownerKey: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoals(goals: List<GoalEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoal(goal: GoalEntity)

    @Query("DELETE FROM goals WHERE ownerKey = :ownerKey AND id IN (:ids)")
    suspend fun deleteGoalsByIds(ownerKey: String, ids: List<String>)

    // Safe legacy data ownership tracking
    @Query("SELECT * FROM legacy_migration_state WHERE `key` = 'legacy_default_claim' LIMIT 1")
    fun observeLegacyMigrationState(): Flow<LegacyMigrationStateEntity?>

    @Query("SELECT * FROM legacy_migration_state WHERE `key` = 'legacy_default_claim' LIMIT 1")
    suspend fun getLegacyMigrationStateOnce(): LegacyMigrationStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLegacyMigrationState(state: LegacyMigrationStateEntity)

    // Authentication tables
    @Query("SELECT * FROM local_accounts WHERE id = :id")
    suspend fun getLocalAccountById(id: String): LocalAccountEntity?

    @Query("SELECT * FROM local_accounts WHERE id = :id")
    fun observeLocalAccountById(id: String): Flow<LocalAccountEntity?>

    @Query(
        "SELECT * FROM local_accounts WHERE usernameLower = :usernameLower " +
            "ORDER BY CASE WHEN linkedGoogleUid IS NULL THEN 0 ELSE 1 END LIMIT 1"
    )
    suspend fun getLocalAccountByUsername(usernameLower: String): LocalAccountEntity?

    @Query("SELECT * FROM local_accounts WHERE linkedGoogleUid = :googleUid LIMIT 1")
    suspend fun getLocalAccountByGoogleUid(googleUid: String): LocalAccountEntity?

    @Query("SELECT * FROM local_accounts WHERE linkedGoogleUid = :googleUid LIMIT 1")
    fun observeLocalAccountByGoogleUid(googleUid: String): Flow<LocalAccountEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalAccount(account: LocalAccountEntity)

    @Query("SELECT * FROM auth_session WHERE id = 1")
    fun observeAuthSession(): Flow<AuthSessionEntity?>

    @Query("SELECT * FROM auth_session WHERE id = 1")
    suspend fun getAuthSessionOnce(): AuthSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAuthSession(session: AuthSessionEntity)
}

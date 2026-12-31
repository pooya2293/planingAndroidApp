package com.example.data.repository

import androidx.room.withTransaction
import com.example.calendar.DaySummary
import com.example.data.focus.FocusInterval
import com.example.data.focus.FocusIntervalKind
import com.example.data.focus.FocusSession
import com.example.data.focus.FocusSessionEngine
import com.example.data.focus.FocusSessionStatus
import com.example.data.focus.FocusTimeClock
import com.example.data.focus.SystemFocusTimeClock
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DayMetricsEntity
import com.example.data.local.FocusIntervalEntity
import com.example.data.local.FocusSessionDao
import com.example.data.local.FocusSessionEntity
import com.example.data.local.GoalActivityEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalNodeEntity
import com.example.data.local.GoalSeedStateEntity
import com.example.data.local.GoalTreeDao
import com.example.data.local.InMemoryFocusSessionDao
import com.example.data.local.InMemoryGoalTreeDao
import com.example.data.local.InMemorySleepRecordDao
import com.example.data.local.InMemorySyncOutboxDao
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.PendingSyncOperation
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.SleepRecordDao
import com.example.data.local.SleepRecordEntity
import com.example.data.local.SyncOutboxDao
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDao
import com.example.data.local.WellnessDatabase
import com.example.data.sleep.SleepConfidence
import com.example.data.sleep.SleepDetectionEngine
import com.example.data.sleep.SleepDetectionSource
import com.example.data.sleep.SleepRecord
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.DailyMetrics
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalItem
import com.example.data.model.GoalNode
import com.example.data.model.QuickLogKind
import com.example.data.model.ScheduleBlock
import com.example.data.model.ScheduledActivity
import com.example.data.model.UpcomingActivity
import com.example.data.model.WeatherCondition
import com.example.data.model.WeatherSlot
import com.example.data.model.formatDurationShort
import com.example.data.model.minsToHHMM
import com.example.data.model.toMins24
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.math.roundToInt

sealed class GoalMutationResult {
    data class Success(val id: String, val message: String) : GoalMutationResult()
    data class Error(val message: String) : GoalMutationResult()
}

data class GoalActivityFocusSessionResult(
    val block: ScheduleBlock,
    val scheduledActivity: ScheduledActivityEntity,
    val blockEntities: List<ScheduleBlockEntity>,
    val upcomingActivity: UpcomingActivityEntity?,
    val reusedExisting: Boolean
)

class WellnessRepository(
    private val dao: WellnessDao,
    private val todayKey: String = LocalDate.now().toString(),
    private val goalDao: GoalTreeDao = InMemoryGoalTreeDao(),
    private val isDefaultGoalTreeSeeded: () -> Boolean = { false },
    private val markDefaultGoalTreeSeeded: () -> Unit = {},
    private val ownerKey: String = "default",
    private val firebaseUid: String? = ownerKey.removePrefix("google:").takeIf {
        ownerKey.startsWith("google:") && it.isNotBlank()
    },
    private val remoteDataSource: FirestoreWellnessDataSource = NoOpFirestoreWellnessDataSource,
    private val legacyLocalOwnerKey: String? = null,
    private val onSyncError: (String) -> Unit = {},
    private val syncOutboxDao: SyncOutboxDao = InMemorySyncOutboxDao(),
    private val sleepDao: SleepRecordDao = InMemorySleepRecordDao(),
    private val database: WellnessDatabase? = null,
    private val focusSessionDao: FocusSessionDao = database?.focusSessionDao() ?: InMemoryFocusSessionDao(),
    private val focusClock: FocusTimeClock = SystemFocusTimeClock()
) {
    val currentOwnerKey: String get() = ownerKey

    private var seededGoalTreeThisInstance = false
    private val goalSeedMutex = Mutex()
    private val scheduleMutex = Mutex()
    private val focusSessionMutex = Mutex()
    private val syncManager = WellnessCloudSyncManager(
        dao = dao,
        goalDao = goalDao,
        syncOutboxDao = syncOutboxDao,
        ownerKey = ownerKey,
        firebaseUid = firebaseUid,
        remote = remoteDataSource,
        legacyLocalOwnerKey = legacyLocalOwnerKey,
        onSyncError = onSyncError,
        sleepDao = sleepDao
    )

    fun observeSleepRecords(): Flow<List<SleepRecord>> =
        sleepDao.observeAllSleepRecords(ownerKey).map { entities ->
            entities.map { it.toDomainSleepRecord() }
        }

    suspend fun getSleepRecordsOnce(): List<SleepRecord> =
        sleepDao.getAllSleepRecordsOnce(ownerKey).map { it.toDomainSleepRecord() }

    /**
     * Persists an automatically detected sleep session immediately in Room and queues it
     * for Firebase sync. Never overwrites user-edited records or longer sessions on the same date.
     */
    suspend fun saveDetectedSleepRecord(detected: SleepRecord): Boolean {
        val existingEntity = sleepDao.getSleepRecordByDateKey(ownerKey, detected.dateKey)
        val existing = existingEntity?.toDomainSleepRecord()
        if (!SleepDetectionEngine.shouldReplaceExisting(existing, detected)) {
            return false
        }
        val entity = detected.copy(
            id = SleepRecord.deterministicIdForDate(detected.dateKey),
            durationMinutes = SleepRecord.computeSleepDurationMinutes(detected.bedtimeEpochMs, detected.wakeEpochMs),
            isUserEdited = false
        ).toEntity(ownerKey)
        sleepDao.upsertSleepRecord(entity)
        syncManager.pushSleepRecords(listOf(entity))
        return true
    }

    /**
     * Saves a user-reviewed/edited sleep record with `isUserEdited = true`, protecting it from
     * future automatic overwrites both locally and during cloud reconciliation.
     */
    suspend fun saveManualSleepRecord(
        dateKey: String,
        bedtimeEpochMs: Long,
        wakeEpochMs: Long
    ): SleepRecord? {
        if (wakeEpochMs <= bedtimeEpochMs) return null
        val durationMins = SleepRecord.computeSleepDurationMinutes(bedtimeEpochMs, wakeEpochMs)
        if (durationMins <= 0) return null
        val existing = sleepDao.getSleepRecordByDateKey(ownerKey, dateKey)
        val record = SleepRecord(
            id = SleepRecord.deterministicIdForDate(dateKey),
            dateKey = dateKey,
            bedtimeEpochMs = bedtimeEpochMs,
            wakeEpochMs = wakeEpochMs,
            durationMinutes = durationMins,
            source = SleepDetectionSource.USER_EDITED,
            confidence = SleepConfidence.HIGH,
            detectedAlarmEpochMs = existing?.detectedAlarmEpochMs,
            isUserEdited = true,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        val entity = record.toEntity(ownerKey)
        sleepDao.upsertSleepRecord(entity)
        syncManager.pushSleepRecords(listOf(entity))
        return record
    }

    suspend fun deleteSleepRecord(recordId: String) {
        sleepDao.deleteSleepRecordById(ownerKey, recordId)
        syncManager.deleteSleepRecords(listOf(recordId))
    }

    private fun SleepRecordEntity.toDomainSleepRecord(): SleepRecord = SleepRecord(
        id = id,
        dateKey = dateKey,
        bedtimeEpochMs = bedtimeEpochMs,
        wakeEpochMs = wakeEpochMs,
        durationMinutes = durationMinutes,
        source = SleepDetectionSource.fromNameOrDefault(source),
        confidence = SleepConfidence.fromNameOrDefault(confidence),
        detectedAlarmEpochMs = detectedAlarmEpochMs,
        isUserEdited = isUserEdited,
        updatedAtEpochMs = updatedAtEpochMs
    )

    private fun SleepRecord.toEntity(ownerKey: String): SleepRecordEntity = SleepRecordEntity(
        id = id,
        dateKey = dateKey,
        bedtimeEpochMs = bedtimeEpochMs,
        wakeEpochMs = wakeEpochMs,
        durationMinutes = durationMinutes,
        source = source.name,
        confidence = confidence.name,
        detectedAlarmEpochMs = detectedAlarmEpochMs,
        isUserEdited = isUserEdited,
        updatedAtEpochMs = updatedAtEpochMs,
        ownerKey = ownerKey
    )

    fun startRealtimeSync(scope: CoroutineScope) {
        syncManager.startRealtimeListeners(scope) {
            seededGoalTreeThisInstance = true
            markDefaultGoalTreeSeeded()
        }
    }

    fun stopRealtimeSync() {
        syncManager.stop()
    }

    val manualSyncUiStateFlow: Flow<ManualSyncUiState> =
        syncManager.observeManualSyncUiState()

    suspend fun syncPendingChangesNow(showUiProgress: Boolean = true): Result<Unit> =
        syncManager.syncPendingChangesNow(showUiProgress = showUiProgress)

    private fun pinCustomIcon(icon: BlockIcon) {
        icon.iconifyId?.let { com.example.icons.IconVectorCache.pin(it) }
    }

    fun clearManualSyncSuccess() {
        syncManager.clearManualSyncSuccess()
    }

    val hasUnclaimedLegacyDataFlow: Flow<Boolean> =
        syncManager.observeHasUnclaimedLegacyData()

    suspend fun importLegacyDefaultData(): Result<Unit> =
        syncManager.importLegacyDefaultData()

    suspend fun dismissLegacyDefaultData() {
        syncManager.dismissLegacyDefaultDataForCurrentUser()
    }

    fun metricsForDateFlow(dateKey: String): Flow<DailyMetrics> = combine(
        dao.observeMetrics(ownerKey),
        dao.observeDayMetrics(ownerKey, dateKey)
    ) { globalEntity, dayEntity ->
        combineMetrics(globalEntity, dayEntity)
    }

    fun observeWeeklyHolidaysFlow(): Flow<Set<DayOfWeek>> =
        dao.observeMetrics(ownerKey).map { entity ->
            if (entity == null) WeekScheduleConfig.DEFAULT_HOLIDAYS
            else WeekScheduleConfig.parseHolidaysCsv(entity.weeklyHolidaysCsv)
        }

    fun observeStreakResultFlow(todayFlow: Flow<LocalDate>): Flow<StreakCalculationResult> = combine(
        todayFlow,
        dao.observeMetrics(ownerKey),
        dao.observeAllUpcomingActivities(ownerKey),
        dao.observeAllScheduleBlocks(ownerKey)
    ) { todayDate, globalMetrics, allActivities, allBlocks ->
        val requirement = (globalMetrics?.streakDailyRequirement ?: 3).coerceAtLeast(1)
        StreakCalculator.calculateStreak(
            today = todayDate,
            allActivities = allActivities,
            allBlocks = allBlocks,
            dailyRequirement = requirement
        )
    }

    fun quickLogIdsForDateFlow(dateKey: String): Flow<List<QuickLogKind>> =
        dao.observeDayMetrics(ownerKey, dateKey).map { entity ->
            val csv = entity?.activeQuickLogIdsCsv ?: DEFAULT_QUICK_LOG_CSV
            csv.split(",")
                .mapNotNull { QuickLogKind.fromId(it.trim()) }
                .ifEmpty { listOf(QuickLogKind.CIG, QuickLogKind.CAFFEINE, QuickLogKind.WATER) }
        }

    fun extraHabitCountsForDateFlow(dateKey: String): Flow<Map<QuickLogKind, Int>> =
        dao.observeDayMetrics(ownerKey, dateKey).map { entity ->
            parseHabitCounts(entity?.habitCountsCsv.orEmpty())
        }

    fun scheduleBlocksForDateFlow(dateKey: String): Flow<List<ScheduleBlock>> =
        dao.observeScheduleBlocksForDate(ownerKey, dateKey).map { list ->
            list.map { it.toDomain() }
        }

    fun upcomingActivitiesForDateFlow(dateKey: String): Flow<List<UpcomingActivity>> =
        dao.observeUpcomingActivitiesForDate(ownerKey, dateKey).map { list ->
            list.map { it.toDomain() }
        }

    fun allScheduleBlocksByDateFlow(): Flow<Map<String, List<ScheduleBlock>>> =
        dao.observeAllScheduleBlocks(ownerKey).map { list ->
            list.groupBy { it.dateKey }.mapValues { (_, items) -> items.map { it.toDomain() } }
        }

    fun allUpcomingActivitiesByDateFlow(): Flow<Map<String, List<UpcomingActivity>>> =
        dao.observeAllUpcomingActivities(ownerKey).map { list ->
            list.groupBy { it.dateKey }.mapValues { (_, items) -> items.map { it.toDomain() } }
        }

    fun observeDaySummariesInRange(
        startDateKey: String,
        endDateKey: String
    ): Flow<Map<String, DaySummary>> = combine(
        dao.observeActivitySummariesInRange(ownerKey, startDateKey, endDateKey),
        dao.observeBlockSummariesInRange(ownerKey, startDateKey, endDateKey)
    ) { activityTuples, blockTuples ->
        val actMap = activityTuples.associateBy { it.dateKey }
        val blkMap = blockTuples.associateBy { it.dateKey }
        val allKeys = (actMap.keys + blkMap.keys).distinct()
        allKeys.associateWith { dk ->
            val a = actMap[dk]
            val b = blkMap[dk]
            DaySummary(
                dateKey = dk,
                totalActivities = a?.totalCount ?: 0,
                completedActivities = a?.completedCount ?: 0,
                totalBlocks = b?.totalCount ?: 0,
                completedBlocks = b?.completedCount ?: 0
            )
        }
    }

    val goalsFlow: Flow<List<GoalItem>> = dao.observeGoals(ownerKey).map { list ->
        list.map { it.toDomain() }
    }

    val goalNodesFlow: Flow<List<GoalNode>> = goalDao.observeAllGoalNodes(ownerKey).map { list ->
        list.map { it.toDomain() }
    }

    val goalActivitiesFlow: Flow<List<GoalActivity>> = goalDao.observeActiveGoalActivities(ownerKey).map { list ->
        list.map { it.toDomain() }
    }

    val scheduledActivitiesFlow: Flow<List<ScheduledActivity>> = goalDao.observeAllScheduledActivities(ownerKey).map { list ->
        list.map { it.toDomain() }
    }

    private fun defaultMetricsEntityForOwner(): DailyMetricsEntity = DailyMetricsEntity(
        id = 1,
        calories = 420,
        proteinGrams = 32,
        waterLiters = 1.2f,
        waterMaxLiters = 2.5f,
        caffeineCount = 2,
        caffeineMax = 4,
        cigCount = 1,
        cigMax = 5,
        streakDays = 0,
        earnedUsd = 12.50,
        bedtimeMins = 1440,
        locationName = "Tehran, IR",
        activeQuickLogIdsCsv = DEFAULT_QUICK_LOG_CSV,
        habitCountsCsv = "",
        weeklyHolidaysCsv = WeekScheduleConfig.serializeHolidaysCsv(WeekScheduleConfig.DEFAULT_HOLIDAYS),
        streakDailyRequirement = 3,
        sleepTrackingStartMins = 1320,
        sleepConfirmMins = 180,
        ownerKey = ownerKey
    )

    private fun defaultDayMetricsEntityForOwner(seedDateKey: String): DayMetricsEntity = DayMetricsEntity(
        dateKey = seedDateKey,
        calories = 420,
        proteinGrams = 32,
        waterLiters = 1.2f,
        waterMaxLiters = 2.5f,
        caffeineCount = 2,
        caffeineMax = 4,
        cigCount = 1,
        cigMax = 5,
        activeQuickLogIdsCsv = DEFAULT_QUICK_LOG_CSV,
        habitCountsCsv = "",
        ownerKey = ownerKey
    )

    suspend fun ensureSeeded(seedDateKey: String = todayKey) {
        goalSeedMutex.withLock {
            if (remoteDataSource.isEnabled && !firebaseUid.isNullOrBlank()) {
                syncManager.syncInitialAndSeedIfNeeded(
                    seedDateKey = seedDateKey,
                    defaultMetricsFactory = ::defaultMetricsEntityForOwner,
                    defaultDayMetricsFactory = ::defaultDayMetricsEntityForOwner,
                    defaultBlocksFactory = { dk ->
                        defaultBlocks().mapIndexed { idx, block ->
                            block.copy(id = "${dk}_${block.id}").toEntity(dk, idx)
                        }
                    },
                    defaultUpcomingFactory = { dk ->
                        defaultActivities().mapIndexed { idx, act ->
                            act.copy(
                                id = "${dk}_${act.id}",
                                linkedBlockId = act.linkedBlockId?.let { "${dk}_$it" }
                            ).toEntity(dk, idx)
                        }
                    },
                    defaultGoalsFactory = {
                        defaultGoals().mapIndexed { idx, goal -> goal.toEntity(idx) }
                    },
                    defaultGoalNodesFactory = { defaultGoalNodes(ownerKey) },
                    onGoalTreeMarkedSeeded = {
                        seededGoalTreeThisInstance = true
                        markDefaultGoalTreeSeeded()
                    }
                )
            }

            if (dao.getMetricsOnce(ownerKey) == null) {
                val created = defaultMetricsEntityForOwner()
                dao.upsertMetrics(created)
            }
            val isFreshOwner = dao.countAllScheduleBlocks(ownerKey) == 0 &&
                dao.countAllUpcomingActivities(ownerKey) == 0 &&
                dao.getDayMetricsOnce(ownerKey, seedDateKey) == null

            if (isFreshOwner) {
                dao.upsertDayMetrics(defaultDayMetricsEntityForOwner(seedDateKey))
                dao.insertScheduleBlocks(defaultBlocks().mapIndexed { idx, block ->
                    block.copy(id = "${seedDateKey}_${block.id}").toEntity(seedDateKey, idx)
                })
                dao.insertUpcomingActivities(defaultActivities().mapIndexed { idx, act ->
                    act.copy(
                        id = "${seedDateKey}_${act.id}",
                        linkedBlockId = act.linkedBlockId?.let { "${seedDateKey}_$it" }
                    ).toEntity(seedDateKey, idx)
                })
            }
            if (dao.countGoals(ownerKey) == 0) {
                dao.insertGoals(defaultGoals().mapIndexed { idx, goal ->
                    goal.toEntity(idx)
                })
            }

            val alreadySeededInDb = goalDao.hasSeededDefaultGoals(ownerKey)
            val alreadySeededExternal = isDefaultGoalTreeSeeded()
            val hasExistingGoals = goalDao.countRootGoalNodes(ownerKey) > 0 ||
                goalDao.countAllGoalActivities(ownerKey) > 0
            if (!seededGoalTreeThisInstance &&
                !alreadySeededInDb &&
                !alreadySeededExternal &&
                !hasExistingGoals
            ) {
                goalDao.upsertGoalNodes(defaultGoalNodes(ownerKey))
                goalDao.markDefaultGoalsSeeded(
                    GoalSeedStateEntity(
                        ownerKey = ownerKey,
                        seededAtMillis = System.currentTimeMillis()
                    )
                )
                seededGoalTreeThisInstance = true
                markDefaultGoalTreeSeeded()
            } else if (hasExistingGoals || alreadySeededInDb || alreadySeededExternal) {
                if (!alreadySeededInDb && (hasExistingGoals || alreadySeededExternal)) {
                    goalDao.markDefaultGoalsSeeded(
                        GoalSeedStateEntity(
                            ownerKey = ownerKey,
                            seededAtMillis = System.currentTimeMillis()
                        )
                    )
                }
                seededGoalTreeThisInstance = true
                markDefaultGoalTreeSeeded()
            }
        }
    }

    private suspend fun getOrCreateDayMetrics(dateKey: String): DayMetricsEntity {
        return dao.getDayMetricsOnce(ownerKey, dateKey) ?: DayMetricsEntity(
            dateKey = dateKey,
            calories = 0,
            proteinGrams = 0,
            waterLiters = 0f,
            waterMaxLiters = 2.5f,
            caffeineCount = 0,
            caffeineMax = 4,
            cigCount = 0,
            cigMax = 5,
            activeQuickLogIdsCsv = DEFAULT_QUICK_LOG_CSV,
            habitCountsCsv = "",
            ownerKey = ownerKey
        )
    }

    private suspend fun upsertAndSyncDayMetrics(entity: DayMetricsEntity) {
        val scoped = entity.copy(ownerKey = ownerKey)
        dao.upsertDayMetrics(scoped)
        syncManager.pushDayMetrics(scoped)
    }

    suspend fun updateCalories(dateKey: String, calories: Int) {
        val current = getOrCreateDayMetrics(dateKey)
        upsertAndSyncDayMetrics(current.copy(calories = calories.coerceAtLeast(0)))
    }

    suspend fun updateProtein(dateKey: String, grams: Int) {
        val current = getOrCreateDayMetrics(dateKey)
        upsertAndSyncDayMetrics(current.copy(proteinGrams = grams.coerceAtLeast(0)))
    }

    suspend fun updateWater(dateKey: String, liters: Float) {
        val current = getOrCreateDayMetrics(dateKey)
        val rounded = ((liters.coerceIn(0f, current.waterMaxLiters) * 100f).roundToInt()) / 100f
        upsertAndSyncDayMetrics(current.copy(waterLiters = rounded))
    }

    suspend fun updateCaffeine(dateKey: String, count: Int) {
        val current = getOrCreateDayMetrics(dateKey)
        upsertAndSyncDayMetrics(current.copy(caffeineCount = count.coerceIn(0, current.caffeineMax)))
    }

    suspend fun updateCigarettes(dateKey: String, count: Int) {
        val current = getOrCreateDayMetrics(dateKey)
        upsertAndSyncDayMetrics(current.copy(cigCount = count.coerceIn(0, current.cigMax)))
    }

    suspend fun triggerQuickLog(dateKey: String, kind: QuickLogKind) {
        val current = getOrCreateDayMetrics(dateKey)
        when (kind) {
            QuickLogKind.WATER -> {
                val next = ((current.waterLiters + 0.25f).coerceAtMost(current.waterMaxLiters) * 100f).roundToInt() / 100f
                upsertAndSyncDayMetrics(current.copy(waterLiters = next))
            }
            QuickLogKind.CAFFEINE -> {
                upsertAndSyncDayMetrics(current.copy(caffeineCount = (current.caffeineCount + 1).coerceAtMost(current.caffeineMax)))
            }
            QuickLogKind.CIG -> {
                upsertAndSyncDayMetrics(current.copy(cigCount = (current.cigCount + 1).coerceAtMost(current.cigMax)))
            }
            else -> {
                val map = parseHabitCounts(current.habitCountsCsv).toMutableMap()
                map[kind] = (map[kind] ?: 0) + kind.quickIncrement
                upsertAndSyncDayMetrics(current.copy(habitCountsCsv = serializeHabitCounts(map)))
            }
        }
    }

    suspend fun updateExtraHabitCount(dateKey: String, kind: QuickLogKind, count: Int) {
        val current = getOrCreateDayMetrics(dateKey)
        when (kind) {
            QuickLogKind.WATER -> updateWater(dateKey, count.toFloat())
            QuickLogKind.CAFFEINE -> updateCaffeine(dateKey, count)
            QuickLogKind.CIG -> updateCigarettes(dateKey, count)
            else -> {
                val map = parseHabitCounts(current.habitCountsCsv).toMutableMap()
                map[kind] = count.coerceAtLeast(0)
                upsertAndSyncDayMetrics(current.copy(habitCountsCsv = serializeHabitCounts(map)))
            }
        }
    }

    suspend fun setActiveQuickLogs(dateKey: String, kinds: List<QuickLogKind>) {
        val current = getOrCreateDayMetrics(dateKey)
        val csv = kinds.distinct().take(5).joinToString(",") { it.id }
        if (csv.isNotBlank()) {
            upsertAndSyncDayMetrics(current.copy(activeQuickLogIdsCsv = csv))
        }
    }

    suspend fun savePeriodBlocks(dateKey: String, period: ClockPeriod, blocks: List<ScheduleBlock>) {
        val existingPeriodIds = dao.getBlocksForDateOnce(ownerKey, dateKey)
            .filter { it.periodName == period.name }
            .map { it.id }
            .toSet()
        val entities = blocks.mapIndexed { idx, block -> block.toEntity(dateKey, idx) }
        val nextIds = entities.map { it.id }.toSet()
        val removedIds = (existingPeriodIds - nextIds).toList()

        dao.deleteBlocksByDateAndPeriod(ownerKey, dateKey, period.name)
        dao.insertScheduleBlocks(entities)
        syncManager.deleteScheduleBlocks(removedIds)
        syncManager.pushScheduleBlocks(entities)
        syncScheduledActivityTimesForBlocks(blocks)
    }

    private suspend fun syncScheduledActivityTimesForBlocks(blocks: List<ScheduleBlock>) {
        val grouped = blocks.filter { !it.scheduledActivityId.isNullOrBlank() }
            .groupBy { it.scheduledActivityId!! }
        val updatedRemote = mutableListOf<ScheduledActivityEntity>()
        grouped.forEach { (saId, group) ->
            val minStart = group.minOfOrNull { it.startMins } ?: return@forEach
            val maxEnd = group.maxOfOrNull { it.endMins } ?: return@forEach
            if (maxEnd > minStart) {
                val startStr = minsToHHMM(minStart)
                val endStr = minsToHHMM(maxEnd)
                if (updateScheduledActivityTimeSafely(saId, startStr, endStr)) {
                    goalDao.getScheduledActivityById(saId, ownerKey)?.let { updatedRemote += it }
                }
            }
        }
        syncManager.pushScheduledActivities(updatedRemote)
    }

    private suspend fun updateScheduledActivityTimeSafely(
        saId: String,
        startTime: String,
        endTime: String
    ): Boolean {
        val existing = goalDao.getScheduledActivityById(saId, ownerKey) ?: return false
        if (existing.startTime == startTime && existing.endTime == endTime) return false
        val colliding = goalDao.getScheduledActivityBySlot(
            ownerKey = ownerKey,
            activityId = existing.activityId,
            date = existing.date,
            startTime = startTime,
            endTime = endTime
        )
        if (colliding != null && colliding.id != saId) {
            return false
        }
        goalDao.updateScheduledActivityTime(saId, ownerKey, startTime, endTime)
        return true
    }

    suspend fun addCustomActivity(
        dateKey: String,
        title: String,
        startTime: String,
        endTime: String,
        fillHex: Long,
        icon: BlockIcon,
        goalId: String? = null
    ) {
        val trimmed = title.trim()
        val startM = toMins24(startTime)
        val endM = toMins24(endTime)
        if (trimmed.isEmpty() || endM <= startM) return

        val resolvedGoalId = goalId
            ?.takeIf { it.isNotBlank() }
            ?.let { id -> goalDao.getGoalNodeById(id, ownerKey)?.id }

        if (resolvedGoalId != null) {
            // Reuse the canonical GoalActivity + ScheduledActivity model so the activity
            // immediately appears under the selected Goal in the Goal Tree without duplicates.
            val goalActivityEntity = GoalActivityEntity(
                id = "gact-${UUID.randomUUID()}",
                title = trimmed,
                goalId = resolvedGoalId,
                description = "",
                status = GoalActivityStatus.ACTIVE.name,
                fillHex = fillHex,
                iconKey = icon.key,
                defaultDurationMins = (endM - startM).coerceIn(1, 1435),
                isArchived = false,
                sortOrder = goalDao.countAllGoalActivities(ownerKey),
                ownerKey = ownerKey
            )
            scheduleGoalActivityInternal(
                activity = goalActivityEntity.toDomain(),
                dateKey = dateKey,
                startTime = startTime,
                endTime = endTime,
                overrideTitle = trimmed,
                overrideFillHex = fillHex,
                overrideIcon = icon,
                newGoalActivityEntity = goalActivityEntity
            )
            return
        }

        val uid = "${dateKey}_custom-${System.nanoTime()}"
        val newBlocks = splitBlocksForRange(
            baseId = uid,
            startTime = startTime,
            endTime = endTime,
            title = trimmed,
            fillHex = fillHex,
            icon = icon,
            goalId = null
        )
        val existingCount = dao.countScheduleBlocksForDate(ownerKey, dateKey)
        val blockEntities = newBlocks.mapIndexed { idx, b -> b.toEntity(dateKey, existingCount + idx) }
        val actCount = dao.countUpcomingActivitiesForDate(ownerKey, dateKey)
        val activity = UpcomingActivity(
            id = "act-$uid",
            title = "$trimmed ($startTime)",
            durationLabel = formatDurationShort(endM - startM),
            progressFraction = 0.2f,
            fillHex = fillHex,
            icon = icon,
            isCompleted = false,
            linkedBlockId = newBlocks.first().id,
            goalId = null
        )
        val actEntity = activity.toEntity(dateKey, actCount)
        pinCustomIcon(icon)
        dao.insertScheduleBlocks(blockEntities)
        dao.upsertUpcomingActivity(actEntity)
        syncManager.enqueuePendingChanges(
            com.example.data.local.PendingSyncEntityType.SCHEDULE_BLOCK,
            blockEntities.map { it.id },
            com.example.data.local.PendingSyncOperation.UPSERT
        )
        syncManager.enqueuePendingChanges(
            com.example.data.local.PendingSyncEntityType.UPCOMING_ACTIVITY,
            listOf(actEntity.id),
            com.example.data.local.PendingSyncOperation.UPSERT
        )
        syncManager.pushScheduleBlocks(blockEntities)
        syncManager.pushUpcomingActivities(listOf(actEntity))
    }

    suspend fun updateUpcomingActivity(
        dateKey: String,
        activity: UpcomingActivity,
        newTitle: String,
        startTime: String,
        endTime: String,
        fillHex: Long,
        icon: BlockIcon,
        updateGoalLink: Boolean = false,
        goalId: String? = null
    ) {
        val trimmed = newTitle.trim()
        val startM = toMins24(startTime)
        val endM = toMins24(endTime)
        if (trimmed.isEmpty() || endM <= startM) return

        val existingEntity = dao.getUpcomingActivityById(ownerKey, activity.id)
        val sortOrder = existingEntity?.sortOrder ?: 0
        val existingActivityId = existingEntity?.activityId ?: activity.activityId
        val existingScheduledActivityId = existingEntity?.scheduledActivityId ?: activity.scheduledActivityId
        val existingGoalActivity = existingActivityId?.let { goalDao.getGoalActivityById(it, ownerKey) }

        val resolvedGoalId = if (updateGoalLink) {
            goalId
                ?.takeIf { it.isNotBlank() }
                ?.let { id -> goalDao.getGoalNodeById(id, ownerKey)?.id }
        } else {
            existingEntity?.goalId ?: activity.goalId
        }

        val oldLinkedId = activity.linkedBlockId
        val baseId = oldLinkedId
            ?.removeSuffix("-am")
            ?.removeSuffix("-pm")
            ?: "${dateKey}_act-block-${activity.id}"

        var finalActivityId: String? = existingActivityId
        var finalScheduledActivityId: String? = existingScheduledActivityId
        var goalActivityToSync: GoalActivityEntity? = null
        var reparentedGoalActivity: GoalActivityEntity? = null
        var deletedScheduledActivityId: String? = null
        var createdOrUpdatedSa: ScheduledActivityEntity? = null

        if (updateGoalLink) {
            if (resolvedGoalId == null) {
                finalActivityId = null
                finalScheduledActivityId = null
                if (existingScheduledActivityId != null) {
                    goalDao.deleteScheduledActivityById(existingScheduledActivityId, ownerKey)
                    deletedScheduledActivityId = existingScheduledActivityId
                }
            } else if (existingGoalActivity != null && !existingGoalActivity.isArchived) {
                finalActivityId = existingGoalActivity.id
                if (existingGoalActivity.goalId != resolvedGoalId) {
                    val reparented = existingGoalActivity.copy(goalId = resolvedGoalId)
                    goalDao.upsertGoalActivity(reparented)
                    goalActivityToSync = reparented
                    reparentedGoalActivity = reparented
                }
            } else {
                // No active GoalActivity exists yet (e.g., activity was unlinked or its previous goal was deleted).
                val newGoalAct = GoalActivityEntity(
                    id = "gact-${UUID.randomUUID()}",
                    title = trimmed,
                    goalId = resolvedGoalId,
                    description = "",
                    status = if (activity.isCompleted) GoalActivityStatus.COMPLETED.name else GoalActivityStatus.ACTIVE.name,
                    fillHex = fillHex,
                    iconKey = icon.key,
                    defaultDurationMins = (endM - startM).coerceIn(1, 1435),
                    isArchived = false,
                    sortOrder = goalDao.countAllGoalActivities(ownerKey),
                    ownerKey = ownerKey
                )
                goalDao.upsertGoalActivity(newGoalAct)
                finalActivityId = newGoalAct.id
                finalScheduledActivityId = existingScheduledActivityId ?: "sa-${UUID.randomUUID()}"
                goalActivityToSync = newGoalAct
            }
        }

        val removedBlockIds = if (oldLinkedId != null) {
            dao.getBlocksForDateOnce(ownerKey, dateKey)
                .filter { it.id == oldLinkedId || it.id.startsWith("$baseId-") }
                .map { it.id }
        } else emptyList()

        if (oldLinkedId != null) {
            dao.deleteBlocksByDateAndIdOrPrefix(ownerKey, dateKey, oldLinkedId, "$baseId-%")
        }

        val updatedBlocks = splitBlocksForRange(
            baseId = baseId,
            startTime = startTime,
            endTime = endTime,
            title = trimmed,
            fillHex = fillHex,
            icon = icon,
            activityId = finalActivityId,
            goalId = resolvedGoalId,
            scheduledActivityId = finalScheduledActivityId
        )
        pinCustomIcon(icon)
        val existingCount = dao.countScheduleBlocksForDate(ownerKey, dateKey)
        val updatedBlockEntities = updatedBlocks.mapIndexed { idx, b -> b.toEntity(dateKey, existingCount + idx) }
        dao.insertScheduleBlocks(updatedBlockEntities)

        val keptIds = updatedBlockEntities.map { it.id }.toSet()
        val deletedBlockIds = removedBlockIds.filter { it !in keptIds }

        val updatedActivity = activity.copy(
            title = "$trimmed ($startTime)",
            durationLabel = formatDurationShort(endM - startM),
            fillHex = fillHex,
            icon = icon,
            linkedBlockId = updatedBlocks.first().id,
            activityId = finalActivityId,
            goalId = resolvedGoalId,
            scheduledActivityId = finalScheduledActivityId
        )
        val actEntity = updatedActivity.toEntity(dateKey, sortOrder)
        dao.upsertUpcomingActivity(actEntity)

        if (finalActivityId != null && finalScheduledActivityId != null) {
            val existingSa = goalDao.getScheduledActivityById(finalScheduledActivityId, ownerKey)
            val saEntity = if (existingSa != null && existingSa.activityId == finalActivityId) {
                updateScheduledActivityTimeSafely(finalScheduledActivityId, startTime, endTime)
                goalDao.getScheduledActivityById(finalScheduledActivityId, ownerKey)
            } else {
                ScheduledActivityEntity(
                    id = finalScheduledActivityId,
                    activityId = finalActivityId,
                    date = dateKey,
                    startTime = startTime,
                    endTime = endTime,
                    linkedBlockBaseId = baseId,
                    ownerKey = ownerKey
                ).also { goalDao.upsertScheduledActivity(it) }
            }
            createdOrUpdatedSa = saEntity
        }

        val otherBlocksToSync = mutableListOf<ScheduleBlockEntity>()
        val otherUpcomingToSync = mutableListOf<UpcomingActivityEntity>()
        if (reparentedGoalActivity != null) {
            val scheduledDates = (goalDao.getAllScheduledActivitiesOnce(ownerKey)
                .filter { it.activityId == reparentedGoalActivity.id }
                .map { it.date } + dateKey + todayKey)
                .distinct()
            for (dk in scheduledDates) {
                val blocks = dao.getBlocksForDateOnce(ownerKey, dk)
                    .filter { it.activityId == reparentedGoalActivity.id && it.id !in keptIds && it.goalId != reparentedGoalActivity.goalId }
                if (blocks.isNotEmpty()) {
                    val nextBlocks = blocks.map { it.copy(goalId = reparentedGoalActivity.goalId) }
                    dao.insertScheduleBlocks(nextBlocks)
                    otherBlocksToSync += nextBlocks
                }
                val upcoming = dao.getUpcomingActivitiesForDateOnce(ownerKey, dk)
                    .filter { it.activityId == reparentedGoalActivity.id && it.id != actEntity.id && it.goalId != reparentedGoalActivity.goalId }
                if (upcoming.isNotEmpty()) {
                    val nextUpcoming = upcoming.map { it.copy(goalId = reparentedGoalActivity.goalId) }
                    dao.insertUpcomingActivities(nextUpcoming)
                    otherUpcomingToSync += nextUpcoming
                }
            }
        }

        val allUpsertBlocks = updatedBlockEntities + otherBlocksToSync
        val allUpsertUpcoming = listOf(actEntity) + otherUpcomingToSync

        // Record all outbox rows upfront before awaiting any potentially slow network call.
        goalActivityToSync?.let { gAct ->
            syncManager.enqueuePendingChanges(
                com.example.data.local.PendingSyncEntityType.GOAL_ACTIVITY,
                listOf(gAct.id),
                com.example.data.local.PendingSyncOperation.UPSERT
            )
        }
        syncManager.enqueuePendingChanges(
            com.example.data.local.PendingSyncEntityType.SCHEDULE_BLOCK,
            deletedBlockIds,
            com.example.data.local.PendingSyncOperation.DELETE
        )
        syncManager.enqueuePendingChanges(
            com.example.data.local.PendingSyncEntityType.SCHEDULE_BLOCK,
            allUpsertBlocks.map { it.id },
            com.example.data.local.PendingSyncOperation.UPSERT
        )
        syncManager.enqueuePendingChanges(
            com.example.data.local.PendingSyncEntityType.UPCOMING_ACTIVITY,
            allUpsertUpcoming.map { it.id },
            com.example.data.local.PendingSyncOperation.UPSERT
        )
        deletedScheduledActivityId?.let { delSaId ->
            syncManager.enqueuePendingChanges(
                com.example.data.local.PendingSyncEntityType.SCHEDULED_ACTIVITY,
                listOf(delSaId),
                com.example.data.local.PendingSyncOperation.DELETE
            )
        }
        createdOrUpdatedSa?.let { sa ->
            syncManager.enqueuePendingChanges(
                com.example.data.local.PendingSyncEntityType.SCHEDULED_ACTIVITY,
                listOf(sa.id),
                com.example.data.local.PendingSyncOperation.UPSERT
            )
        }

        goalActivityToSync?.let { syncManager.pushGoalActivities(listOf(it)) }
        syncManager.deleteScheduleBlocks(deletedBlockIds)
        syncManager.pushScheduleBlocks(allUpsertBlocks)
        syncManager.pushUpcomingActivities(allUpsertUpcoming)
        deletedScheduledActivityId?.let { syncManager.deleteScheduledActivities(listOf(it)) }
        createdOrUpdatedSa?.let { syncManager.pushScheduledActivities(listOf(it)) }
    }

    suspend fun deleteUpcomingActivity(dateKey: String, activity: UpcomingActivity) {
        val existing = dao.getUpcomingActivityById(ownerKey, activity.id)
        val saId = existing?.scheduledActivityId ?: activity.scheduledActivityId
        dao.deleteUpcomingActivity(ownerKey, activity.id)
        if (saId != null) {
            goalDao.deleteScheduledActivityById(saId, ownerKey)
        }
        val linkedId = activity.linkedBlockId
        val idsToDelete = if (linkedId != null) {
            val baseId = linkedId.removeSuffix("-am").removeSuffix("-pm")
            val found = if (baseId.contains("custom-") || baseId.contains("act-block-") || baseId.contains("goal-sched-")) {
                dao.getBlocksForDateOnce(ownerKey, dateKey)
                    .filter { it.id == linkedId || it.id.startsWith("$baseId-") }
                    .map { it.id }
                    .ifEmpty { listOf(linkedId) }
            } else {
                listOf(linkedId)
            }
            if (baseId.contains("custom-") || baseId.contains("act-block-") || baseId.contains("goal-sched-")) {
                dao.deleteBlocksByDateAndIdOrPrefix(ownerKey, dateKey, linkedId, "$baseId-%")
            } else {
                dao.deleteBlocksByDateAndIdOrPrefix(ownerKey, dateKey, linkedId, linkedId)
            }
            found
        } else {
            emptyList()
        }

        syncManager.deleteUpcomingActivities(listOf(activity.id))
        if (saId != null) {
            syncManager.deleteScheduledActivities(listOf(saId))
        }
        if (idsToDelete.isNotEmpty()) {
            syncManager.deleteScheduleBlocks(idsToDelete)
        }
    }

    suspend fun deleteScheduleBlock(dateKey: String, block: ScheduleBlock) {
        val existing = dao.getBlockById(ownerKey, block.id)
        val saId = existing?.scheduledActivityId ?: block.scheduledActivityId
        dao.deleteBlocksByDateAndIdOrPrefix(ownerKey, dateKey, block.id, block.id)
        syncManager.deleteScheduleBlocks(listOf(block.id))
        if (saId != null) {
            val remaining = dao.getBlocksForDateOnce(ownerKey, dateKey).any { it.scheduledActivityId == saId }
            if (!remaining) {
                goalDao.deleteScheduledActivityById(saId, ownerKey)
                syncManager.deleteScheduledActivities(listOf(saId))
            }
        }
    }

    suspend fun addClockBlock(
        dateKey: String,
        title: String,
        startTime: String,
        endTime: String,
        fillHex: Long,
        icon: BlockIcon,
        linkToActivity: UpcomingActivity? = null,
        goalActivity: GoalActivity? = null
    ) {
        if (goalActivity != null) {
            scheduleGoalActivity(
                activity = goalActivity,
                dateKey = dateKey,
                startTime = startTime,
                endTime = endTime,
                overrideTitle = title,
                overrideFillHex = fillHex,
                overrideIcon = icon
            )
            return
        }
        val trimmed = title.trim()
        val startM = toMins24(startTime)
        val endM = toMins24(endTime)
        if (trimmed.isEmpty() || endM <= startM) return

        val baseId = "${dateKey}_blk-${System.nanoTime()}"
        val newBlocks = splitBlocksForRange(
            baseId = baseId,
            startTime = startTime,
            endTime = endTime,
            title = trimmed,
            fillHex = fillHex,
            icon = icon,
            activityId = linkToActivity?.activityId,
            goalId = linkToActivity?.goalId,
            scheduledActivityId = linkToActivity?.scheduledActivityId
        )
        pinCustomIcon(icon)
        val existingCount = dao.countScheduleBlocksForDate(ownerKey, dateKey)
        val blockEntities = newBlocks.mapIndexed { idx, b -> b.toEntity(dateKey, existingCount + idx) }
        dao.insertScheduleBlocks(blockEntities)
        syncManager.pushScheduleBlocks(blockEntities)

        if (linkToActivity != null) {
            val existingLinked = linkToActivity.linkedBlockId?.let { dao.getBlockById(ownerKey, it) }
            if (existingLinked == null) {
                val existingAct = dao.getUpcomingActivityById(ownerKey, linkToActivity.id)
                val sortOrder = existingAct?.sortOrder ?: 0
                val actEntity = linkToActivity.copy(linkedBlockId = newBlocks.first().id).toEntity(dateKey, sortOrder)
                dao.upsertUpcomingActivity(actEntity)
                syncManager.pushUpcomingActivities(listOf(actEntity))
            }
        }
    }

    suspend fun updateScheduleBlock(
        dateKey: String,
        block: ScheduleBlock,
        newLabel: String,
        startTime: String,
        endTime: String,
        fillHex: Long,
        icon: BlockIcon
    ) {
        val trimmed = newLabel.trim()
        val startM = toMins24(startTime)
        val endM = toMins24(endTime)
        if (trimmed.isEmpty() || endM <= startM) return

        val existing = dao.getBlockById(ownerKey, block.id)
        val sortOrder = existing?.sortOrder ?: 0

        val singlePeriod: ClockPeriod? = when {
            endM <= 720 -> ClockPeriod.AM
            startM >= 720 -> ClockPeriod.PM
            else -> null
        }

        if (singlePeriod != null) {
            val updated = block.copy(
                period = singlePeriod,
                start = startTime,
                end = endTime,
                label = trimmed,
                fillHex = fillHex,
                icon = icon
            )
            pinCustomIcon(icon)
            val entities = listOf(updated.toEntity(dateKey, sortOrder))
            dao.insertScheduleBlocks(entities)
            syncManager.pushScheduleBlocks(entities)
        } else {
            dao.deleteBlocksByDateAndIdOrPrefix(ownerKey, dateKey, block.id, block.id)
            syncManager.deleteScheduleBlocks(listOf(block.id))
            val baseId = block.id.removeSuffix("-am").removeSuffix("-pm")
            val split = splitBlocksForRange(
                baseId = baseId,
                startTime = startTime,
                endTime = endTime,
                title = trimmed,
                fillHex = fillHex,
                icon = icon,
                activityId = existing?.activityId ?: block.activityId,
                goalId = existing?.goalId ?: block.goalId,
                scheduledActivityId = existing?.scheduledActivityId ?: block.scheduledActivityId
            )
            val count = dao.countScheduleBlocksForDate(ownerKey, dateKey)
            val entities = split.mapIndexed { idx, b -> b.toEntity(dateKey, count + idx) }
            dao.insertScheduleBlocks(entities)
            syncManager.pushScheduleBlocks(entities)
        }
        val saId = existing?.scheduledActivityId ?: block.scheduledActivityId
        if (saId != null) {
            if (updateScheduledActivityTimeSafely(saId, startTime, endTime)) {
                goalDao.getScheduledActivityById(saId, ownerKey)?.let {
                    syncManager.pushScheduledActivities(listOf(it))
                }
            }
        }
    }

    suspend fun replaceAllScheduleBlocks(dateKey: String, blocks: List<ScheduleBlock>) {
        val existingIds = dao.getBlocksForDateOnce(ownerKey, dateKey).map { it.id }.toSet()
        val entities = blocks.mapIndexed { idx, block -> block.toEntity(dateKey, idx) }
        val nextIds = entities.map { it.id }.toSet()
        val removedIds = (existingIds - nextIds).toList()

        dao.deleteBlocksByDateAndPeriod(ownerKey, dateKey, ClockPeriod.AM.name)
        dao.deleteBlocksByDateAndPeriod(ownerKey, dateKey, ClockPeriod.PM.name)
        dao.insertScheduleBlocks(entities)
        syncManager.deleteScheduleBlocks(removedIds)
        syncManager.pushScheduleBlocks(entities)
        syncScheduledActivityTimesForBlocks(blocks)
    }

    suspend fun reorderClockBlocks(
        dateKey: String,
        draggedId: String,
        orderedIds: List<String>
    ): Pair<List<ScheduleBlock>, String>? {
        val current = dao.getBlocksForDateOnce(ownerKey, dateKey)
            .map { it.toDomain() }
            .sortedBy { it.startMins }
        val updated = DragConflictResolver.reorderBlocksByDragOrder(
            originalChronological = current,
            draggedId = draggedId,
            orderedIds = orderedIds
        )
        if (updated == current) return null
        replaceAllScheduleBlocks(dateKey, updated)
        val draggedLabel = current.firstOrNull { it.id == draggedId }?.label ?: "block"
        return current to draggedLabel
    }

    private fun splitBlocksForRange(
        baseId: String,
        startTime: String,
        endTime: String,
        title: String,
        fillHex: Long,
        icon: BlockIcon,
        activityId: String? = null,
        goalId: String? = null,
        scheduledActivityId: String? = null
    ): List<ScheduleBlock> {
        val startM = toMins24(startTime)
        val endM = toMins24(endTime)
        return when {
            endM <= 720 -> listOf(
                ScheduleBlock(
                    id = "$baseId-am",
                    period = ClockPeriod.AM,
                    start = startTime,
                    end = endTime,
                    label = title,
                    fillHex = fillHex,
                    icon = icon,
                    activityId = activityId,
                    goalId = goalId,
                    scheduledActivityId = scheduledActivityId
                )
            )
            startM >= 720 -> listOf(
                ScheduleBlock(
                    id = "$baseId-pm",
                    period = ClockPeriod.PM,
                    start = startTime,
                    end = endTime,
                    label = title,
                    fillHex = fillHex,
                    icon = icon,
                    activityId = activityId,
                    goalId = goalId,
                    scheduledActivityId = scheduledActivityId
                )
            )
            else -> listOf(
                ScheduleBlock(
                    id = "$baseId-am",
                    period = ClockPeriod.AM,
                    start = startTime,
                    end = "12:00",
                    label = title,
                    fillHex = fillHex,
                    icon = icon,
                    activityId = activityId,
                    goalId = goalId,
                    scheduledActivityId = scheduledActivityId
                ),
                ScheduleBlock(
                    id = "$baseId-pm",
                    period = ClockPeriod.PM,
                    start = "12:00",
                    end = endTime,
                    label = title,
                    fillHex = fillHex,
                    icon = icon,
                    activityId = activityId,
                    goalId = goalId,
                    scheduledActivityId = scheduledActivityId
                )
            )
        }
    }

    suspend fun toggleActivityCompleted(dateKey: String, activity: UpcomingActivity) {
        val existing = dao.getUpcomingActivityById(ownerKey, activity.id)
        val sortOrder = existing?.sortOrder ?: 0
        val nextDone = !activity.isCompleted
        val updatedAct = activity.copy(
            isCompleted = nextDone,
            progressFraction = if (nextDone) 1.0f else activity.progressFraction.coerceAtMost(0.85f)
        ).toEntity(dateKey, sortOrder)
        dao.upsertUpcomingActivity(updatedAct)
        syncManager.pushUpcomingActivities(listOf(updatedAct))

        val linkedId = activity.linkedBlockId
        if (linkedId != null) {
            dao.getBlockById(ownerKey, linkedId)?.let { linkedBlock ->
                val updatedBlock = linkedBlock.copy(
                    isCompleted = nextDone,
                    executionStatus = if (nextDone) BlockExecutionStatus.COMPLETED.name else BlockExecutionStatus.SCHEDULED.name,
                    isFocusPaused = false
                )
                dao.insertScheduleBlocks(listOf(updatedBlock))
                syncManager.pushScheduleBlocks(listOf(updatedBlock))
            }
        }
        val current = dao.getMetricsOnce(ownerKey) ?: return
        val deltaUsd = if (nextDone) 0.50 else -0.50
        val updatedMetrics = current.copy(earnedUsd = (current.earnedUsd + deltaUsd).coerceAtLeast(0.0))
        dao.upsertMetrics(updatedMetrics)
        syncManager.pushSettings(updatedMetrics)
    }

    suspend fun getScheduleBlocksForDatesOnce(dateKeys: List<String>): Map<String, List<ScheduleBlock>> {
        if (dateKeys.isEmpty()) return emptyMap()
        return dao.getScheduleBlocksForDatesOnce(ownerKey, dateKeys)
            .map { it.dateKey to it.toDomain() }
            .groupBy({ it.first }, { it.second })
    }

    suspend fun getBlockOnce(blockId: String): ScheduleBlock? =
        dao.getBlockById(ownerKey, blockId)?.toDomain()

    suspend fun getBlockDateKeyOnce(blockId: String): String? =
        dao.getBlockById(ownerKey, blockId)?.dateKey

    suspend fun updateWeeklyHolidays(holidays: Set<DayOfWeek>) {
        val sanitized = WeekScheduleConfig.sanitizeHolidays(holidays)
        val current = dao.getMetricsOnce(ownerKey) ?: return
        val updated = current.copy(weeklyHolidaysCsv = WeekScheduleConfig.serializeHolidaysCsv(sanitized))
        dao.upsertMetrics(updated)
        syncManager.pushSettings(updated)
    }

    suspend fun updateStreakDailyRequirement(requirement: Int) {
        val clamped = requirement.coerceIn(1, 12)
        val current = dao.getMetricsOnce(ownerKey) ?: return
        val updated = current.copy(streakDailyRequirement = clamped)
        dao.upsertMetrics(updated)
        syncManager.pushSettings(updated)
    }

    suspend fun updateSleepTrackingStartMins(startMins: Int) {
        val normalized = ((startMins % 1440) + 1440) % 1440
        val current = dao.getMetricsOnce(ownerKey) ?: defaultMetricsEntityForOwner()
        val updated = current.copy(sleepTrackingStartMins = normalized)
        dao.upsertMetrics(updated)
        syncManager.pushSettings(updated)
    }

    suspend fun updateSleepConfirmMins(confirmMins: Int) {
        val normalized = ((confirmMins % 1440) + 1440) % 1440
        val current = dao.getMetricsOnce(ownerKey) ?: defaultMetricsEntityForOwner()
        val updated = current.copy(sleepConfirmMins = normalized)
        dao.upsertMetrics(updated)
        syncManager.pushSettings(updated)
    }

    suspend fun markStartPromptSent(blockId: String) {
        val entity = dao.getBlockById(ownerKey, blockId) ?: return
        if (!entity.startPromptSent) {
            val updated = entity.copy(startPromptSent = true)
            dao.insertScheduleBlocks(listOf(updated))
            syncManager.pushScheduleBlocks(listOf(updated))
        }
    }

    suspend fun markEndPromptSent(blockId: String) {
        val entity = dao.getBlockById(ownerKey, blockId) ?: return
        if (!entity.endPromptSent) {
            val updated = entity.copy(endPromptSent = true)
            dao.insertScheduleBlocks(listOf(updated))
            syncManager.pushScheduleBlocks(listOf(updated))
        }
    }

    fun currentFocusElapsedRealtimeMs(): Long = focusClock.elapsedRealtimeMs()

    fun currentFocusBootCount(): Int? = focusClock.bootCount()

    @kotlinx.coroutines.ExperimentalCoroutinesApi
    fun observeFocusSessionForBlock(blockId: String): Flow<FocusSession?> =
        focusSessionDao.observeSessionForBlock(ownerKey, blockId).flatMapLatest { entity ->
            if (entity == null) {
                flowOf(null)
            } else {
                focusSessionDao.observeIntervalsForSession(ownerKey, entity.sessionId).map { intervals ->
                    entity.toDomain(intervals)
                }
            }
        }

    @kotlinx.coroutines.ExperimentalCoroutinesApi
    fun observeFocusSessionsForDate(dateKey: String): Flow<Map<String, FocusSession>> =
        focusSessionDao.observeSessionsForDate(ownerKey, dateKey).flatMapLatest { sessions ->
            if (sessions.isEmpty()) {
                flowOf(emptyMap())
            } else {
                val sessionIds = sessions.map { it.sessionId }
                focusSessionDao.observeIntervalsForSessions(ownerKey, sessionIds).map { allIntervals ->
                    val bySessionId = allIntervals.groupBy { it.sessionId }
                    sessions.associate { entity ->
                        entity.blockId to entity.toDomain(bySessionId[entity.sessionId].orEmpty())
                    }
                }
            }
        }

    suspend fun getFocusSessionForBlockOnce(blockId: String): FocusSession? {
        val entity = focusSessionDao.getSessionForBlockOnce(ownerKey, blockId) ?: return null
        val intervals = focusSessionDao.getIntervalsForSessionOnce(ownerKey, entity.sessionId)
        return entity.toDomain(intervals)
    }

    private fun computePlannedBoundsEpochMillis(
        entity: ScheduleBlockEntity,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val baseDate = runCatching { LocalDate.parse(entity.dateKey) }.getOrElse { LocalDate.now(zoneId) }
        val startMinsRaw = toMins24(entity.startTime).coerceIn(0, 1440)
        val endMinsRaw = toMins24(entity.endTime).coerceIn(0, 1440)
        val startDate = if (startMinsRaw >= 1440) baseDate.plusDays(1) else baseDate
        val startTime = if (startMinsRaw >= 1440) LocalTime.MIDNIGHT else LocalTime.of(startMinsRaw / 60, startMinsRaw % 60)
        val crossesMidnight = endMinsRaw < startMinsRaw
        val endDate = when {
            endMinsRaw >= 1440 -> baseDate.plusDays(1)
            crossesMidnight -> startDate.plusDays(1)
            else -> startDate
        }
        val endTime = if (endMinsRaw >= 1440) LocalTime.MIDNIGHT else LocalTime.of(endMinsRaw / 60, endMinsRaw % 60)
        val startMs = ZonedDateTime.of(startDate, startTime, zoneId).toInstant().toEpochMilli()
        val endMs = ZonedDateTime.of(endDate, endTime, zoneId).toInstant().toEpochMilli()
        return startMs to endMs
    }

    private fun isLiveStartEntity(entity: ScheduleBlockEntity): Boolean =
        entity.isManualFocus || entity.id.contains("goal-sched-play-")

    private fun computePlannedDurationMs(entity: ScheduleBlockEntity): Long {
        val (startMs, endMs) = computePlannedBoundsEpochMillis(entity)
        return (endMs - startMs).coerceAtLeast(0L)
    }

    private suspend fun computeLinkedPlannedDurationMs(entity: ScheduleBlockEntity): Long {
        if (!entity.isManualFocus) {
            val saId = entity.scheduledActivityId
            if (!saId.isNullOrBlank()) {
                val sa = goalDao.getScheduledActivityById(saId, ownerKey)
                if (sa != null) {
                    val spanMins = toMins24(sa.endTime) - toMins24(sa.startTime)
                    if (spanMins > 0) return spanMins * 60_000L
                }
            }
            val baseId = ScheduleDecisionEngine.baseIdOf(entity.id)
            val siblings = dao.getBlocksForDateOnce(ownerKey, entity.dateKey).filter {
                !it.isManualFocus && (
                    (!saId.isNullOrBlank() && it.scheduledActivityId == saId) ||
                        ScheduleDecisionEngine.baseIdOf(it.id) == baseId
                    )
            }
            if (siblings.size > 1) {
                val totalMins = siblings.sumOf { (toMins24(it.endTime) - toMins24(it.startTime)).coerceAtLeast(0) }
                if (totalMins > 0) return totalMins * 60_000L
            }
        }
        return computePlannedDurationMs(entity)
    }

    private fun computeInitialFocusMs(entity: ScheduleBlockEntity, nowWallMs: Long, plannedDurationMs: Long): Long {
        if (isLiveStartEntity(entity) || plannedDurationMs <= 0L) return 0L
        val (startMs, _) = computePlannedBoundsEpochMillis(entity)
        return (nowWallMs - startMs).coerceIn(0L, plannedDurationMs)
    }

    private fun FocusSessionEntity.toDomain(intervals: List<FocusIntervalEntity>): FocusSession =
        FocusSession(
            sessionId = sessionId,
            blockId = blockId,
            dateKey = dateKey,
            status = FocusSessionStatus.fromKey(status),
            plannedDurationMs = plannedDurationMs,
            initialFocusMs = initialFocusMs,
            accumulatedFocusMs = accumulatedFocusMs,
            totalPausedMs = totalPausedMs,
            firstStartWallMs = firstStartWallMs,
            endWallMs = endWallMs,
            activeSegmentStartWallMs = activeSegmentStartWallMs,
            activeSegmentStartElapsedRealtimeMs = activeSegmentStartElapsedRealtimeMs,
            activeSegmentBootCount = activeSegmentBootCount,
            lastUpdatedWallMs = lastUpdatedWallMs,
            intervals = intervals.map {
                FocusInterval(
                    id = it.id,
                    sessionId = it.sessionId,
                    blockId = it.blockId,
                    kind = FocusIntervalKind.fromKey(it.kind),
                    startWallMs = it.startWallMs,
                    endWallMs = it.endWallMs,
                    startElapsedRealtimeMs = it.startElapsedRealtimeMs,
                    endElapsedRealtimeMs = it.endElapsedRealtimeMs,
                    sequenceOrder = it.sequenceOrder
                )
            }
        )

    private suspend fun createOrKeepFocusSessionInternal(
        entity: ScheduleBlockEntity,
        nowWallMs: Long,
        nowElapsedMs: Long,
        bootCount: Int?,
        resetIfCompleted: Boolean = false,
        plannedDurationMsOverride: Long? = null
    ): FocusSessionEntity {
        val existing = focusSessionDao.getSessionForBlockOnce(ownerKey, entity.id)
        if (existing != null) {
            val status = FocusSessionStatus.fromKey(existing.status)
            if (status == FocusSessionStatus.RUNNING || status == FocusSessionStatus.PAUSED) {
                return existing
            }
            if ((status == FocusSessionStatus.COMPLETED || status == FocusSessionStatus.CANCELLED) && !resetIfCompleted) {
                return existing
            }
        }
        val plannedMs = plannedDurationMsOverride?.coerceAtLeast(0L) ?: computePlannedDurationMs(entity)
        val initialMs = computeInitialFocusMs(entity, nowWallMs, plannedMs)
        val sessionId = existing?.sessionId ?: FocusSessionEngine.sessionIdForBlock(entity.id)
        if (resetIfCompleted && existing != null) {
            focusSessionDao.deleteIntervalsForBlock(ownerKey, entity.id)
        }
        val session = FocusSessionEntity(
            sessionId = sessionId,
            blockId = entity.id,
            dateKey = entity.dateKey,
            status = FocusSessionStatus.RUNNING.name,
            plannedDurationMs = plannedMs,
            initialFocusMs = initialMs,
            accumulatedFocusMs = 0L,
            totalPausedMs = 0L,
            firstStartWallMs = nowWallMs,
            endWallMs = null,
            activeSegmentStartWallMs = nowWallMs,
            activeSegmentStartElapsedRealtimeMs = nowElapsedMs,
            activeSegmentBootCount = bootCount,
            lastUpdatedWallMs = nowWallMs,
            ownerKey = ownerKey
        )
        val interval = FocusIntervalEntity(
            id = "$sessionId-seg-0",
            sessionId = sessionId,
            blockId = entity.id,
            kind = FocusIntervalKind.FOCUS.name,
            startWallMs = nowWallMs,
            endWallMs = null,
            startElapsedRealtimeMs = nowElapsedMs,
            endElapsedRealtimeMs = null,
            sequenceOrder = 0,
            ownerKey = ownerKey
        )
        focusSessionDao.upsertSession(session)
        focusSessionDao.upsertInterval(interval)
        return session
    }

    /**
     * Lazily migrates an active pre-v15 [ScheduleBlockEntity] into a [FocusSessionEntity]
     * so Pause/Resume works seamlessly on sessions started before the upgrade.
     */
    private suspend fun bootstrapSessionFromLegacyBlock(
        entity: ScheduleBlockEntity,
        nowWallMs: Long,
        nowElapsedMs: Long,
        bootCount: Int?
    ): FocusSessionEntity {
        val plannedMs = computeLinkedPlannedDurationMs(entity)
        val sessionId = FocusSessionEngine.sessionIdForBlock(entity.id)
        val firstStart = entity.focusStartedAtMillis ?: nowWallMs
        val isPaused = entity.isFocusPaused
        val priorFocusMs = entity.focusElapsedMs.coerceAtLeast(0L)
        val initialMs = if (isLiveStartEntity(entity)) {
            0L
        } else {
            computeInitialFocusMs(entity, firstStart, plannedMs)
        }
        val session = FocusSessionEntity(
            sessionId = sessionId,
            blockId = entity.id,
            dateKey = entity.dateKey,
            status = if (isPaused) FocusSessionStatus.PAUSED.name else FocusSessionStatus.RUNNING.name,
            plannedDurationMs = plannedMs,
            initialFocusMs = initialMs,
            accumulatedFocusMs = priorFocusMs,
            totalPausedMs = 0L,
            firstStartWallMs = firstStart,
            endWallMs = null,
            activeSegmentStartWallMs = if (isPaused) nowWallMs else firstStart,
            activeSegmentStartElapsedRealtimeMs = if (isPaused) nowElapsedMs else null,
            activeSegmentBootCount = if (isPaused) bootCount else null,
            lastUpdatedWallMs = nowWallMs,
            ownerKey = ownerKey
        )
        val intervals = mutableListOf<FocusIntervalEntity>()
        if (isPaused) {
            if (priorFocusMs > 0L) {
                intervals += FocusIntervalEntity(
                    id = "$sessionId-seg-0",
                    sessionId = sessionId,
                    blockId = entity.id,
                    kind = FocusIntervalKind.FOCUS.name,
                    startWallMs = (nowWallMs - priorFocusMs).coerceAtLeast(0L),
                    endWallMs = nowWallMs,
                    sequenceOrder = 0,
                    ownerKey = ownerKey
                )
            }
            intervals += FocusIntervalEntity(
                id = "$sessionId-seg-${intervals.size}",
                sessionId = sessionId,
                blockId = entity.id,
                kind = FocusIntervalKind.PAUSE.name,
                startWallMs = nowWallMs,
                endWallMs = null,
                startElapsedRealtimeMs = nowElapsedMs,
                sequenceOrder = intervals.size,
                ownerKey = ownerKey
            )
        } else {
            intervals += FocusIntervalEntity(
                id = "$sessionId-seg-0",
                sessionId = sessionId,
                blockId = entity.id,
                kind = FocusIntervalKind.FOCUS.name,
                startWallMs = firstStart,
                endWallMs = null,
                sequenceOrder = 0,
                ownerKey = ownerKey
            )
        }
        focusSessionDao.upsertSession(session)
        focusSessionDao.upsertIntervals(intervals)
        return session
    }

    suspend fun startFocusSession(
        blockId: String,
        nowEpochMillis: Long,
        nowElapsedRealtimeMs: Long = focusClock.elapsedRealtimeMs()
    ): ScheduleBlock? = focusSessionMutex.withLock {
        val bootCount = focusClock.bootCount()
        val updated = runFocusTransaction {
            val entity = dao.getBlockById(ownerKey, blockId) ?: return@runFocusTransaction null
            val existingSession = focusSessionDao.getSessionForBlockOnce(ownerKey, blockId)
            val existingStatus = FocusSessionStatus.fromKey(existingSession?.status)
            if (existingSession != null && (existingStatus == FocusSessionStatus.RUNNING || existingStatus == FocusSessionStatus.PAUSED)) {
                // Keep existing active/paused session intact so firstStartWallMs and intervals are never reset.
                return@runFocusTransaction entity
            }
            val next = entity.copy(
                isCompleted = false,
                executionStatus = BlockExecutionStatus.IN_PROGRESS.name,
                focusStartedAtMillis = nowEpochMillis,
                focusElapsedMs = 0L,
                isFocusPaused = false,
                startPromptSent = true,
                endPromptSent = false
            )
            dao.insertScheduleBlocks(listOf(next))
            val fullPlannedMs = computeLinkedPlannedDurationMs(next)
            createOrKeepFocusSessionInternal(
                entity = next,
                nowWallMs = nowEpochMillis,
                nowElapsedMs = nowElapsedRealtimeMs,
                bootCount = bootCount,
                plannedDurationMsOverride = fullPlannedMs
            )
            syncManager.enqueuePendingChanges(
                PendingSyncEntityType.SCHEDULE_BLOCK,
                listOf(next.id),
                PendingSyncOperation.UPSERT
            )
            next
        } ?: return@withLock null
        syncManager.pushScheduleBlocks(listOf(updated))
        return@withLock updated.toDomain()
    }

    private suspend fun <T> runFocusTransaction(block: suspend () -> T): T {
        val db = database
        return if (db != null) db.withTransaction { block() } else block()
    }

    /**
     * Creates and immediately starts a standalone manual Focus Mode session without overwriting or
     * altering any existing scheduled activities.
     */
    suspend fun startManualFocusSession(
        dateKey: String,
        title: String,
        startMins24: Int,
        durationMins: Int,
        fillHex: Long,
        icon: BlockIcon,
        nowEpochMillis: Long,
        nowElapsedRealtimeMs: Long = focusClock.elapsedRealtimeMs()
    ): ScheduleBlock? = focusSessionMutex.withLock {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return@withLock null
        val safeDur = durationMins.coerceIn(1, 1435)
        val safeStart = startMins24.coerceIn(0, 1439)
        val safeEnd = (safeStart + safeDur).coerceAtMost(1440)
        if (safeEnd <= safeStart) return@withLock null

        val period = if (safeStart < 720) ClockPeriod.AM else ClockPeriod.PM
        val id = "${dateKey}_manual-focus-${System.nanoTime()}"
        val bootCount = focusClock.bootCount()
        val (block, entity) = runFocusTransaction {
            val sortOrder = dao.countScheduleBlocksForDate(ownerKey, dateKey)
            val created = ScheduleBlock(
                id = id,
                period = period,
                start = minsToHHMM(safeStart),
                end = minsToHHMM(safeEnd),
                label = trimmed,
                fillHex = fillHex,
                icon = icon,
                isCompleted = false,
                executionStatus = BlockExecutionStatus.IN_PROGRESS,
                focusStartedAtEpochMillis = nowEpochMillis,
                focusElapsedMs = 0L,
                isFocusPaused = false,
                startPromptSent = true,
                endPromptSent = false,
                isManualFocus = true,
                dateKey = dateKey
            )
            val createdEntity = created.toEntity(dateKey, sortOrder)
            dao.insertScheduleBlocks(listOf(createdEntity))
            createOrKeepFocusSessionInternal(
                entity = createdEntity,
                nowWallMs = nowEpochMillis,
                nowElapsedMs = nowElapsedRealtimeMs,
                bootCount = bootCount,
                plannedDurationMsOverride = safeDur * 60_000L
            )
            syncManager.enqueuePendingChanges(
                PendingSyncEntityType.SCHEDULE_BLOCK,
                listOf(createdEntity.id),
                PendingSyncOperation.UPSERT
            )
            created to createdEntity
        }
        syncManager.pushScheduleBlocks(listOf(entity))
        return@withLock block
    }

    /**
     * Atomically transitions a Focus Mode session between RUNNING and PAUSED locally in Room
     * without blocking on Firebase. Uses monotonic elapsed time to exclude pauses accurately.
     */
    suspend fun toggleFocusPause(
        blockId: String,
        nowEpochMillis: Long = focusClock.wallTimeMs(),
        nowElapsedRealtimeMs: Long = focusClock.elapsedRealtimeMs()
    ): ScheduleBlock? = focusSessionMutex.withLock {
        val bootCount = focusClock.bootCount()
        val updated = runFocusTransaction {
            val entity = dao.getBlockById(ownerKey, blockId) ?: return@runFocusTransaction null
            if (entity.isCompleted || entity.executionStatus == BlockExecutionStatus.COMPLETED.name) {
                return@runFocusTransaction entity
            }
            val session = focusSessionDao.getSessionForBlockOnce(ownerKey, blockId)
                ?: bootstrapSessionFromLegacyBlock(entity, nowEpochMillis, nowElapsedRealtimeMs, bootCount)
            val status = FocusSessionStatus.fromKey(session.status)
            if (status == FocusSessionStatus.COMPLETED || status == FocusSessionStatus.CANCELLED) {
                return@runFocusTransaction entity
            }

            val intervals = focusSessionDao.getIntervalsForSessionOnce(ownerKey, session.sessionId)
            val openInterval = intervals.lastOrNull { it.endWallMs == null }
            val nextSeq = (intervals.maxOfOrNull { it.sequenceOrder } ?: -1) + 1

            val deltaMs = FocusSessionEngine.computeSafeSegmentDeltaMs(
                startWallMs = openInterval?.startWallMs ?: session.activeSegmentStartWallMs,
                startElapsedRealtimeMs = openInterval?.startElapsedRealtimeMs ?: session.activeSegmentStartElapsedRealtimeMs,
                startBootCount = session.activeSegmentBootCount,
                nowWallMs = nowEpochMillis,
                nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                currentBootCount = bootCount
            )

            // Close the currently open interval cleanly.
            if (openInterval != null) {
                focusSessionDao.upsertInterval(
                    openInterval.copy(
                        endWallMs = maxOf(nowEpochMillis, openInterval.startWallMs + deltaMs),
                        endElapsedRealtimeMs = if (openInterval.startElapsedRealtimeMs != null &&
                            nowElapsedRealtimeMs >= openInterval.startElapsedRealtimeMs
                        ) {
                            nowElapsedRealtimeMs
                        } else {
                            null
                        }
                    )
                )
            }

            val nextEntity: ScheduleBlockEntity
            if (status == FocusSessionStatus.PAUSED || (status == FocusSessionStatus.NOT_STARTED && entity.isFocusPaused)) {
                // PAUSED -> RUNNING: accumulate pause duration, never count pause as focus time.
                val nextPausedMs = session.totalPausedMs + deltaMs
                focusSessionDao.upsertSession(
                    session.copy(
                        status = FocusSessionStatus.RUNNING.name,
                        totalPausedMs = nextPausedMs,
                        activeSegmentStartWallMs = nowEpochMillis,
                        activeSegmentStartElapsedRealtimeMs = nowElapsedRealtimeMs,
                        activeSegmentBootCount = bootCount,
                        lastUpdatedWallMs = nowEpochMillis
                    )
                )
                focusSessionDao.upsertInterval(
                    FocusIntervalEntity(
                        id = "${session.sessionId}-seg-$nextSeq",
                        sessionId = session.sessionId,
                        blockId = blockId,
                        kind = FocusIntervalKind.FOCUS.name,
                        startWallMs = nowEpochMillis,
                        endWallMs = null,
                        startElapsedRealtimeMs = nowElapsedRealtimeMs,
                        endElapsedRealtimeMs = null,
                        sequenceOrder = nextSeq,
                        ownerKey = ownerKey
                    )
                )
                nextEntity = entity.copy(
                    isFocusPaused = false,
                    focusStartedAtMillis = nowEpochMillis,
                    focusElapsedMs = session.accumulatedFocusMs
                )
            } else {
                // RUNNING -> PAUSED: freeze countdown, accumulate active focus duration, open PAUSE interval.
                val nextAccumulatedFocusMs = session.accumulatedFocusMs + deltaMs
                focusSessionDao.upsertSession(
                    session.copy(
                        status = FocusSessionStatus.PAUSED.name,
                        accumulatedFocusMs = nextAccumulatedFocusMs,
                        activeSegmentStartWallMs = nowEpochMillis,
                        activeSegmentStartElapsedRealtimeMs = nowElapsedRealtimeMs,
                        activeSegmentBootCount = bootCount,
                        lastUpdatedWallMs = nowEpochMillis
                    )
                )
                focusSessionDao.upsertInterval(
                    FocusIntervalEntity(
                        id = "${session.sessionId}-seg-$nextSeq",
                        sessionId = session.sessionId,
                        blockId = blockId,
                        kind = FocusIntervalKind.PAUSE.name,
                        startWallMs = nowEpochMillis,
                        endWallMs = null,
                        startElapsedRealtimeMs = nowElapsedRealtimeMs,
                        endElapsedRealtimeMs = null,
                        sequenceOrder = nextSeq,
                        ownerKey = ownerKey
                    )
                )
                nextEntity = entity.copy(
                    isFocusPaused = true,
                    focusElapsedMs = nextAccumulatedFocusMs,
                    focusStartedAtMillis = null,
                    endPromptSent = false
                )
            }
            dao.insertScheduleBlocks(listOf(nextEntity))
            syncManager.enqueuePendingChanges(
                PendingSyncEntityType.SCHEDULE_BLOCK,
                listOf(nextEntity.id),
                PendingSyncOperation.UPSERT
            )
            nextEntity
        } ?: return@withLock null
        return@withLock updated.toDomain()
    }

    /**
     * Pushes a single local [ScheduleBlock] update to Firestore without blocking UI state transitions.
     */
    suspend fun pushScheduleBlockToCloud(blockId: String) {
        val entity = dao.getBlockById(ownerKey, blockId) ?: return
        syncManager.pushScheduleBlocks(listOf(entity))
    }

    /**
     * Completes [blockId] (idempotently) and marks any linked UpcomingActivity complete,
     * keeping streak & earnings strictly accurate without double-counting.
     * Closes any active FocusSession interval accurately (excluding paused intervals from focus time)
     * while preserving the first start time and recording the final completion time.
     */
    suspend fun completeScheduleBlock(
        dateKey: String,
        blockId: String,
        actualStopMins24: Int? = null,
        nowEpochMillis: Long? = null,
        nowElapsedRealtimeMs: Long = focusClock.elapsedRealtimeMs()
    ): ScheduleBlock? = focusSessionMutex.withLock {
        val effectiveNowMs = nowEpochMillis ?: focusClock.wallTimeMs()
        val bootCount = focusClock.bootCount()
        val entity = dao.getBlockById(ownerKey, blockId) ?: return@withLock null
        val baseId = ScheduleDecisionEngine.baseIdOf(entity.id)
        val dateBlocks = dao.getBlocksForDateOnce(ownerKey, dateKey)
        val matchingBlocks = dateBlocks
            .filter { ScheduleDecisionEngine.baseIdOf(it.id) == baseId }
            .sortedBy { it.startTime }
        if (matchingBlocks.isEmpty()) return@withLock null

        val existingSession = focusSessionDao.getSessionForBlockOnce(ownerKey, entity.id)
        val wasAlreadyCompleted = matchingBlocks.all {
            it.isCompleted || it.executionStatus == BlockExecutionStatus.COMPLETED.name
        } || existingSession?.status == FocusSessionStatus.COMPLETED.name

        // Close any open focus/pause interval idempotently (never double-close an already completed session).
        var finalTrackedFocusMs: Long? = existingSession?.accumulatedFocusMs
        var hasPauseHistory = (existingSession?.totalPausedMs ?: 0L) > 0L
        if (!wasAlreadyCompleted && existingSession != null) {
            val status = FocusSessionStatus.fromKey(existingSession.status)
            val intervals = focusSessionDao.getIntervalsForSessionOnce(ownerKey, existingSession.sessionId)
            val openInterval = intervals.lastOrNull { it.endWallMs == null }
            val deltaMs = if (openInterval != null) {
                FocusSessionEngine.computeSafeSegmentDeltaMs(
                    startWallMs = openInterval.startWallMs,
                    startElapsedRealtimeMs = openInterval.startElapsedRealtimeMs,
                    startBootCount = existingSession.activeSegmentBootCount,
                    nowWallMs = effectiveNowMs,
                    nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                    currentBootCount = bootCount
                )
            } else {
                0L
            }
            if (openInterval != null) {
                focusSessionDao.upsertInterval(
                    openInterval.copy(
                        endWallMs = maxOf(effectiveNowMs, openInterval.startWallMs + deltaMs),
                        endElapsedRealtimeMs = if (openInterval.startElapsedRealtimeMs != null &&
                            nowElapsedRealtimeMs >= openInterval.startElapsedRealtimeMs
                        ) {
                            nowElapsedRealtimeMs
                        } else {
                            null
                        }
                    )
                )
            }
            val nextFocusMs = if (status == FocusSessionStatus.RUNNING) {
                existingSession.accumulatedFocusMs + deltaMs
            } else {
                existingSession.accumulatedFocusMs
            }
            val nextPausedMs = if (status == FocusSessionStatus.PAUSED) {
                existingSession.totalPausedMs + deltaMs
            } else {
                existingSession.totalPausedMs
            }
            hasPauseHistory = nextPausedMs > 0L
            val completedEndWallMs = existingSession.firstStartWallMs?.let { firstStart ->
                maxOf(effectiveNowMs, firstStart + nextFocusMs + nextPausedMs)
            } ?: effectiveNowMs
            focusSessionDao.upsertSession(
                existingSession.copy(
                    status = FocusSessionStatus.COMPLETED.name,
                    accumulatedFocusMs = nextFocusMs,
                    totalPausedMs = nextPausedMs,
                    endWallMs = completedEndWallMs,
                    activeSegmentStartWallMs = null,
                    activeSegmentStartElapsedRealtimeMs = null,
                    activeSegmentBootCount = null,
                    lastUpdatedWallMs = completedEndWallMs
                )
            )
            finalTrackedFocusMs = nextFocusMs
        }

        val origStartMins = toMins24(matchingBlocks.first().startTime)
        val origEndMins = toMins24(matchingBlocks.last().endTime)
        val shouldShorten = !wasAlreadyCompleted &&
            actualStopMins24 != null &&
            actualStopMins24 < origEndMins
        val derivedEndMinsFromPause = if (!wasAlreadyCompleted && hasPauseHistory && actualStopMins24 == null && nowEpochMillis != null) {
            val zdt = Instant.ofEpochMilli(effectiveNowMs).atZone(ZoneId.systemDefault())
            val mins = zdt.hour * 60 + zdt.minute
            mins.takeIf { it > origEndMins && it <= 1440 }
        } else null
        val shouldExtendForPause = !wasAlreadyCompleted &&
            hasPauseHistory &&
            ((actualStopMins24 != null && actualStopMins24 > origEndMins) || derivedEndMinsFromPause != null)
        val adjustedEndMins = when {
            shouldShorten -> maxOf(origStartMins + 1, actualStopMins24!!)
            shouldExtendForPause -> (actualStopMins24 ?: derivedEndMinsFromPause ?: origEndMins).coerceIn(origStartMins + 1, 1440)
            else -> origEndMins
        }
        val adjustedDurationMins = (adjustedEndMins - origStartMins).coerceAtLeast(1)

        fun updatedElapsed(blk: ScheduleBlockEntity): Long {
            if (blk.id == entity.id && finalTrackedFocusMs != null) return finalTrackedFocusMs
            if (nowEpochMillis == null) return blk.focusElapsedMs
            val delta = if (!blk.isFocusPaused && blk.focusStartedAtMillis != null) {
                (nowEpochMillis - blk.focusStartedAtMillis).coerceAtLeast(0L)
            } else {
                0L
            }
            return blk.focusElapsedMs + delta
        }

        val updatedBlocks = mutableListOf<ScheduleBlockEntity>()
        val blocksToDelete = mutableListOf<ScheduleBlockEntity>()

        if (matchingBlocks.size == 1) {
            val blk = matchingBlocks.first()
            val blkStart = toMins24(blk.startTime)
            val safeEnd = maxOf(blkStart + 1, adjustedEndMins)
            updatedBlocks += blk.copy(
                endTime = minsToHHMM(safeEnd),
                isCompleted = true,
                executionStatus = BlockExecutionStatus.COMPLETED.name,
                isFocusPaused = false,
                focusStartedAtMillis = null,
                focusElapsedMs = updatedElapsed(blk),
                endPromptSent = true
            )
        } else {
            matchingBlocks.forEachIndexed { idx, blk ->
                val blkStart = toMins24(blk.startTime)
                val blkEnd = toMins24(blk.endTime)
                if (shouldShorten && adjustedEndMins <= blkStart) {
                    blocksToDelete += blk
                } else {
                    val newBlkEnd = when {
                        shouldShorten -> minOf(blkEnd, adjustedEndMins)
                        shouldExtendForPause && idx == matchingBlocks.lastIndex -> adjustedEndMins
                        else -> blkEnd
                    }
                    updatedBlocks += blk.copy(
                        endTime = minsToHHMM(maxOf(blkStart + 1, newBlkEnd)),
                        isCompleted = true,
                        executionStatus = BlockExecutionStatus.COMPLETED.name,
                        isFocusPaused = false,
                        focusStartedAtMillis = null,
                        focusElapsedMs = updatedElapsed(blk),
                        endPromptSent = true
                    )
                }
            }
        }

        blocksToDelete.forEach { blk ->
            dao.deleteBlocksByDateAndIdOrPrefix(ownerKey, dateKey, blk.id, blk.id)
        }
        if (blocksToDelete.isNotEmpty()) {
            syncManager.deleteScheduleBlocks(blocksToDelete.map { it.id })
        }
        if (updatedBlocks.isNotEmpty()) {
            dao.insertScheduleBlocks(updatedBlocks)
            syncManager.pushScheduleBlocks(updatedBlocks)
        }

        if (!entity.isManualFocus) {
            val dateActivities = dao.getUpcomingActivitiesForDateOnce(ownerKey, dateKey)
            val updatedActs = mutableListOf<UpcomingActivityEntity>()
            dateActivities.forEach { act ->
                val actBase = act.linkedBlockId?.let { ScheduleDecisionEngine.baseIdOf(it) }
                if (act.linkedBlockId == entity.id || actBase == baseId) {
                    val nextAct = act.copy(
                        durationLabel = if (shouldShorten) {
                            formatDurationShort(adjustedDurationMins)
                        } else {
                            act.durationLabel
                        },
                        isCompleted = true,
                        progressFraction = 1.0f
                    )
                    dao.upsertUpcomingActivity(nextAct)
                    updatedActs += nextAct
                }
            }
            syncManager.pushUpcomingActivities(updatedActs)
        }

        if (!wasAlreadyCompleted) {
            dao.getMetricsOnce(ownerKey)?.let { metrics ->
                val updatedMetrics = metrics.copy(earnedUsd = metrics.earnedUsd + 0.50)
                dao.upsertMetrics(updatedMetrics)
                syncManager.pushSettings(updatedMetrics)
            }
        }
        return updatedBlocks.firstOrNull { it.id == entity.id }?.toDomain()
            ?: updatedBlocks.firstOrNull()?.toDomain()
            ?: entity.toDomain()
    }

    suspend fun markBlockMissedIfExpired(dateKey: String, blockId: String): Boolean {
        val entity = dao.getBlockById(ownerKey, blockId) ?: return false
        if (entity.isCompleted) return false
        if (entity.executionStatus != BlockExecutionStatus.SCHEDULED.name) return false
        val updated = entity.copy(
            executionStatus = BlockExecutionStatus.MISSED.name,
            startPromptSent = true
        )
        dao.insertScheduleBlocks(listOf(updated))
        syncManager.pushScheduleBlocks(listOf(updated))
        return true
    }

    /**
     * Postpones [blockId] cleanly to the next open slot at or after max(start + minShift, nowMins24)
     * without duplicating blocks.
     */
    suspend fun postponeScheduleBlock(
        dateKey: String,
        blockId: String,
        nowMins24: Int,
        minShiftMins: Int = 15
    ): ScheduleBlock? {
        val dateBlocks = dao.getBlocksForDateOnce(ownerKey, dateKey).map { it.toDomain() }
        val target = dateBlocks.firstOrNull { it.id == blockId } ?: return null
        val candidateStart = maxOf(target.startMins + minShiftMins, nowMins24)
        val slot = ScheduleDecisionEngine.findNextFreeSlot(
            allBlocks = dateBlocks,
            movingBlock = target,
            earliestCandidateStartMins = candidateStart
        ) ?: return null

        val (newStart, newEnd) = slot
        val newPeriod = if (newStart < 720 && newEnd <= 720) ClockPeriod.AM else ClockPeriod.PM
        val existingEntity = dao.getBlockById(ownerKey, blockId)
        val sortOrder = existingEntity?.sortOrder ?: 0
        val updated = target.copy(
            period = newPeriod,
            start = minsToHHMM(newStart),
            end = minsToHHMM(newEnd),
            isCompleted = false,
            executionStatus = BlockExecutionStatus.SCHEDULED,
            focusStartedAtEpochMillis = null,
            focusElapsedMs = 0L,
            isFocusPaused = false,
            startPromptSent = false,
            endPromptSent = false
        )
        val blockEntity = updated.toEntity(dateKey, sortOrder)
        dao.insertScheduleBlocks(listOf(blockEntity))
        syncManager.pushScheduleBlocks(listOf(blockEntity))

        val baseId = ScheduleDecisionEngine.baseIdOf(blockId)
        val updatedActs = mutableListOf<UpcomingActivityEntity>()
        dao.getUpcomingActivitiesForDateOnce(ownerKey, dateKey).forEach { act ->
            val actBase = act.linkedBlockId?.let { ScheduleDecisionEngine.baseIdOf(it) }
            if (act.linkedBlockId == blockId || actBase == baseId) {
                val nextAct = act.copy(title = "${updated.label} (${updated.start})")
                dao.upsertUpcomingActivity(nextAct)
                updatedActs += nextAct
            }
        }
        syncManager.pushUpcomingActivities(updatedActs)
        updated.scheduledActivityId?.let { saId ->
            if (updateScheduledActivityTimeSafely(saId, updated.start, updated.end)) {
                goalDao.getScheduledActivityById(saId, ownerKey)?.let {
                    syncManager.pushScheduledActivities(listOf(it))
                }
            }
        }
        return updated
    }

    suspend fun skipOrDeleteScheduleBlock(dateKey: String, blockId: String) {
        val existingBlock = dao.getBlockById(ownerKey, blockId)
        val baseId = ScheduleDecisionEngine.baseIdOf(blockId)
        val blockIdsToDelete = dao.getBlocksForDateOnce(ownerKey, dateKey)
            .filter { it.id == blockId || it.id.startsWith("$baseId-") }
            .map { it.id }
            .ifEmpty { listOf(blockId) }
        dao.deleteBlocksByDateAndIdOrPrefix(ownerKey, dateKey, blockId, "$baseId-%")
        syncManager.deleteScheduleBlocks(blockIdsToDelete)

        var saIdToRemove = existingBlock?.scheduledActivityId
        val actIdsToDelete = mutableListOf<String>()
        dao.getUpcomingActivitiesForDateOnce(ownerKey, dateKey).forEach { act ->
            val actBase = act.linkedBlockId?.let { ScheduleDecisionEngine.baseIdOf(it) }
            if (act.linkedBlockId == blockId || actBase == baseId) {
                if (saIdToRemove == null) saIdToRemove = act.scheduledActivityId
                dao.deleteUpcomingActivity(ownerKey, act.id)
                actIdsToDelete += act.id
            }
        }
        syncManager.deleteUpcomingActivities(actIdsToDelete)
        saIdToRemove?.let { saId ->
            goalDao.deleteScheduledActivityById(saId, ownerKey)
            syncManager.deleteScheduledActivities(listOf(saId))
        }
    }

    /**
     * Alternative Action 1: Delete the original scheduled block cleanly while keeping the selected
     * alternative activity intact at its own scheduled time slot.
     */
    suspend fun deleteCurrentAndKeepAlternative(
        dateKey: String,
        currentBlockId: String,
        alternativeBlockId: String
    ): ScheduleBlock? {
        skipOrDeleteScheduleBlock(dateKey, currentBlockId)
        return dao.getBlockById(ownerKey, alternativeBlockId)?.toDomain()
    }

    /**
     * Alternative Action 2: Replace [currentBlockId]'s original time slot with the selected
     * [alternativeBlockId] identity (removing [alternativeBlockId]'s old duplicate slot cleanly)
     * and start Focus Mode in that slot.
     */
    suspend fun replaceCurrentWithAlternative(
        dateKey: String,
        currentBlockId: String,
        alternativeBlockId: String,
        nowEpochMillis: Long
    ): ScheduleBlock? {
        val currentEntity = dao.getBlockById(ownerKey, currentBlockId) ?: return null
        val altEntity = dao.getBlockById(ownerKey, alternativeBlockId) ?: return null
        if (ScheduleDecisionEngine.baseIdOf(currentEntity.id) == ScheduleDecisionEngine.baseIdOf(altEntity.id)) {
            return startFocusSession(currentEntity.id, nowEpochMillis)
        }

        // Remove alternative's old slot so there is zero duplication
        val altBaseId = ScheduleDecisionEngine.baseIdOf(altEntity.id)
        val removedAltIds = dao.getBlocksForDateOnce(ownerKey, dateKey)
            .filter { it.id == altEntity.id || it.id.startsWith("$altBaseId-") }
            .map { it.id }
            .ifEmpty { listOf(altEntity.id) }
        dao.deleteBlocksByDateAndIdOrPrefix(ownerKey, dateKey, altEntity.id, "$altBaseId-%")
        syncManager.deleteScheduleBlocks(removedAltIds)

        // Replace current block's identity inside current block's exact time range [startTime..endTime]
        val replaced = currentEntity.copy(
            label = altEntity.label,
            fillHex = altEntity.fillHex,
            iconKey = altEntity.iconKey,
            isCompleted = false,
            executionStatus = BlockExecutionStatus.IN_PROGRESS.name,
            focusStartedAtMillis = nowEpochMillis,
            focusElapsedMs = 0L,
            isFocusPaused = false,
            startPromptSent = true,
            endPromptSent = false
        )
        dao.insertScheduleBlocks(listOf(replaced))
        createOrKeepFocusSessionInternal(
            entity = replaced,
            nowWallMs = nowEpochMillis,
            nowElapsedMs = focusClock.elapsedRealtimeMs(),
            bootCount = focusClock.bootCount(),
            resetIfCompleted = true
        )
        syncManager.pushScheduleBlocks(listOf(replaced))

        // Update linked upcoming activity pointers cleanly without leaving stale/duplicate rows
        val curBaseId = ScheduleDecisionEngine.baseIdOf(currentEntity.id)
        val durationStr = formatDurationShort(toMins24(replaced.endTime) - toMins24(replaced.startTime))
        val activities = dao.getUpcomingActivitiesForDateOnce(ownerKey, dateKey)
        val upsertedActs = mutableListOf<UpcomingActivityEntity>()
        val deletedActs = mutableListOf<String>()
        activities.forEach { act ->
            val actBase = act.linkedBlockId?.let { ScheduleDecisionEngine.baseIdOf(it) }
            when {
                act.linkedBlockId == altEntity.id || actBase == altBaseId -> {
                    val updatedAct = act.copy(
                        title = "${replaced.label} (${replaced.startTime})",
                        durationLabel = durationStr,
                        linkedBlockId = replaced.id
                    )
                    dao.upsertUpcomingActivity(updatedAct)
                    upsertedActs += updatedAct
                }
                act.linkedBlockId == currentEntity.id || actBase == curBaseId -> {
                    dao.deleteUpcomingActivity(ownerKey, act.id)
                    deletedActs += act.id
                }
            }
        }
        syncManager.pushUpcomingActivities(upsertedActs)
        syncManager.deleteUpcomingActivities(deletedActs)
        return replaced.toDomain()
    }

    /**
     * Extends an active or about-to-end block by [addMinutes] (+15, +30, or +60m), resets endPromptSent
     * so the new end warning will fire cleanly once, and shifts colliding subsequent blocks.
     */
    suspend fun extendScheduleBlock(
        dateKey: String,
        blockId: String,
        addMinutes: Int
    ): ScheduleBlock? {
        val currentBlocks = dao.getBlocksForDateOnce(ownerKey, dateKey).map { it.toDomain() }
        if (currentBlocks.none { it.id == blockId }) return null
        val updatedAll = ScheduleDecisionEngine.extendBlockAndResolveNeighbors(
            allBlocks = currentBlocks,
            targetBlockId = blockId,
            addMinutes = addMinutes
        )
        replaceAllScheduleBlocks(dateKey, updatedAll)
        val updatedTarget = updatedAll.firstOrNull { it.id == blockId } ?: return null

        val baseId = ScheduleDecisionEngine.baseIdOf(blockId)
        val newDur = formatDurationShort(updatedTarget.durationMins)
        val updatedActs = mutableListOf<UpcomingActivityEntity>()
        dao.getUpcomingActivitiesForDateOnce(ownerKey, dateKey).forEach { act ->
            val actBase = act.linkedBlockId?.let { ScheduleDecisionEngine.baseIdOf(it) }
            if (act.linkedBlockId == blockId || actBase == baseId) {
                val nextAct = act.copy(durationLabel = newDur)
                dao.upsertUpcomingActivity(nextAct)
                updatedActs += nextAct
            }
        }
        syncManager.pushUpcomingActivities(updatedActs)
        return updatedTarget
    }

    suspend fun updateGoalPercent(goal: GoalItem, newPercent: Int) {
        val existing = dao.getAllGoalsOnce(ownerKey).firstOrNull { it.id == goal.id }
        val order = existing?.sortOrder ?: 0
        val updated = goal.copy(percent = newPercent.coerceIn(0, 100)).toEntity(order)
        dao.upsertGoal(updated)
        syncManager.pushGoal(updated)
    }

    // ---- Goal Hierarchy, Goal Activities & Scheduled Activities ----

    suspend fun createGoalNode(
        title: String,
        parentGoalId: String?,
        fillHex: Long,
        icon: BlockIcon
    ): GoalMutationResult {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return GoalMutationResult.Error("Goal title cannot be empty.")

        val targetLevel: Int
        val currentCount: Int
        if (parentGoalId == null) {
            targetLevel = 1
            currentCount = goalDao.countRootGoalNodes(ownerKey)
            if (currentCount >= MAX_MAIN_GOALS) {
                return GoalMutationResult.Error("Maximum of $MAX_MAIN_GOALS main goals reached.")
            }
        } else {
            val parent = goalDao.getGoalNodeById(parentGoalId, ownerKey)
                ?: return GoalMutationResult.Error("Parent goal no longer exists.")
            if (parent.level >= MAX_GOAL_HIERARCHY_LEVEL) {
                return GoalMutationResult.Error("Maximum hierarchy depth ($MAX_GOAL_HIERARCHY_LEVEL levels) reached.")
            }
            currentCount = goalDao.countChildGoalNodes(parentGoalId, ownerKey)
            if (currentCount >= MAX_SUBGOALS_PER_PARENT) {
                return GoalMutationResult.Error("Maximum of $MAX_SUBGOALS_PER_PARENT child goals reached for \"${parent.title}\".")
            }
            targetLevel = parent.level + 1
        }

        pinCustomIcon(icon)
        val id = "goalnode-${System.nanoTime()}"
        val entity = GoalNodeEntity(
            id = id,
            title = trimmed,
            parentGoalId = parentGoalId,
            level = targetLevel,
            fillHex = fillHex,
            iconKey = icon.key,
            sortOrder = currentCount,
            ownerKey = ownerKey
        )
        goalDao.upsertGoalNode(entity)
        syncManager.pushGoalNodes(listOf(entity))
        return GoalMutationResult.Success(id, "Added \"$trimmed\"")
    }

    suspend fun updateGoalNode(
        goalId: String,
        title: String,
        fillHex: Long,
        icon: BlockIcon
    ): GoalMutationResult {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return GoalMutationResult.Error("Goal title cannot be empty.")
        val existing = goalDao.getGoalNodeById(goalId, ownerKey)
            ?: return GoalMutationResult.Error("Goal not found.")
        pinCustomIcon(icon)
        val updated = existing.copy(
            title = trimmed,
            fillHex = fillHex,
            iconKey = icon.key
        )
        goalDao.upsertGoalNode(updated)
        syncManager.pushGoalNodes(listOf(updated))
        return GoalMutationResult.Success(goalId, "Updated \"$trimmed\"")
    }

    /**
     * Removes [goalId] and its child goal nodes from the hierarchy.
     * Attached GoalActivities are soft-archived (preserving their permanent goalId), and any
     * ScheduledActivities / ScheduleBlocks / UpcomingActivities already placed on the schedule are
     * intentionally preserved and NEVER deleted.
     */
    suspend fun deleteGoalNode(goalId: String): Boolean {
        val allNodes = goalDao.getAllGoalNodesOnce(ownerKey)
        if (allNodes.none { it.id == goalId }) return false

        val toDelete = mutableListOf(goalId)
        var frontier = listOf(goalId)
        while (frontier.isNotEmpty()) {
            val children = allNodes.filter { it.parentGoalId in frontier }.map { it.id }
            if (children.isEmpty()) break
            toDelete += children
            frontier = children
        }
        val distinctIds = toDelete.distinct()
        goalDao.archiveActivitiesForGoals(distinctIds, ownerKey)
        val archivedActivities = goalDao.getAllGoalActivitiesOnce(ownerKey)
            .filter { it.goalId in distinctIds }
        goalDao.deleteGoalNodesByIds(distinctIds, ownerKey)
        goalDao.markDefaultGoalsSeeded(
            GoalSeedStateEntity(
                ownerKey = ownerKey,
                seededAtMillis = System.currentTimeMillis()
            )
        )
        seededGoalTreeThisInstance = true
        markDefaultGoalTreeSeeded()

        val deletedIdSet = distinctIds.toSet()
        val detachedActivities = dao.getAllUpcomingActivitiesOnce(ownerKey)
            .filter { it.goalId in deletedIdSet }
            .map { it.copy(goalId = null) }
        if (detachedActivities.isNotEmpty()) {
            dao.insertUpcomingActivities(detachedActivities)
        }
        val detachedBlocks = dao.getAllScheduleBlocksOnce(ownerKey)
            .filter { it.goalId in deletedIdSet }
            .map { it.copy(goalId = null) }
        if (detachedBlocks.isNotEmpty()) {
            dao.insertScheduleBlocks(detachedBlocks)
        }

        syncManager.pushGoalActivities(archivedActivities)
        if (detachedActivities.isNotEmpty()) {
            syncManager.pushUpcomingActivities(detachedActivities)
        }
        if (detachedBlocks.isNotEmpty()) {
            syncManager.pushScheduleBlocks(detachedBlocks)
        }
        syncManager.deleteGoalNodes(distinctIds)
        dao.getMetricsOnce(ownerKey)?.let { syncManager.pushSettings(it) }
        return true
    }

    suspend fun createGoalActivity(
        goalId: String,
        title: String,
        description: String,
        status: GoalActivityStatus,
        fillHex: Long,
        icon: BlockIcon,
        defaultDurationMins: Int = 30
    ): GoalActivity? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return null
        goalDao.getGoalNodeById(goalId, ownerKey) ?: return null
        val sortOrder = goalDao.countAllGoalActivities(ownerKey)
        val id = "gact-${UUID.randomUUID()}"
        val entity = GoalActivityEntity(
            id = id,
            title = trimmed,
            goalId = goalId,
            description = description.trim(),
            status = status.name,
            fillHex = fillHex,
            iconKey = icon.key,
            defaultDurationMins = defaultDurationMins.coerceIn(1, 1435),
            isArchived = false,
            sortOrder = sortOrder,
            ownerKey = ownerKey
        )
        pinCustomIcon(icon)
        goalDao.upsertGoalActivity(entity)
        syncManager.pushGoalActivities(listOf(entity))
        return entity.toDomain()
    }

    suspend fun updateGoalActivity(
        activityId: String,
        title: String,
        description: String,
        status: GoalActivityStatus,
        fillHex: Long,
        icon: BlockIcon,
        defaultDurationMins: Int
    ): GoalActivity? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return null
        val existing = goalDao.getGoalActivityById(activityId, ownerKey) ?: return null
        pinCustomIcon(icon)
        val updated = existing.copy(
            title = trimmed,
            description = description.trim(),
            status = status.name,
            fillHex = fillHex,
            iconKey = icon.key,
            defaultDurationMins = defaultDurationMins.coerceIn(1, 1435)
        )
        goalDao.upsertGoalActivity(updated)
        val domainUpdated = updated.toDomain()

        // Apply local Room updates for all linked schedule instances AND record every pending
        // outbox row before awaiting any remote push that could time out while offline.
        val (affectedBlocks, affectedUpcoming) = applyGoalActivityEditsToLocalSchedule(domainUpdated)
        syncManager.enqueuePendingChanges(
            com.example.data.local.PendingSyncEntityType.GOAL_ACTIVITY,
            listOf(updated.id),
            com.example.data.local.PendingSyncOperation.UPSERT
        )
        if (affectedBlocks.isNotEmpty()) {
            syncManager.enqueuePendingChanges(
                com.example.data.local.PendingSyncEntityType.SCHEDULE_BLOCK,
                affectedBlocks.map { it.id },
                com.example.data.local.PendingSyncOperation.UPSERT
            )
        }
        if (affectedUpcoming.isNotEmpty()) {
            syncManager.enqueuePendingChanges(
                com.example.data.local.PendingSyncEntityType.UPCOMING_ACTIVITY,
                affectedUpcoming.map { it.id },
                com.example.data.local.PendingSyncOperation.UPSERT
            )
        }

        syncManager.pushGoalActivities(listOf(updated))
        if (affectedBlocks.isNotEmpty()) {
            syncManager.pushScheduleBlocks(affectedBlocks)
        }
        if (affectedUpcoming.isNotEmpty()) {
            syncManager.pushUpcomingActivities(affectedUpcoming)
        }
        return domainUpdated
    }

    private suspend fun applyGoalActivityEditsToLocalSchedule(
        activity: GoalActivity
    ): Pair<List<ScheduleBlockEntity>, List<UpcomingActivityEntity>> {
        val scheduledDates = (goalDao.getAllScheduledActivitiesOnce(ownerKey)
            .filter { it.activityId == activity.id }
            .map { it.date } + todayKey)
            .distinct()

        val allUpdatedBlocks = mutableListOf<ScheduleBlockEntity>()
        val allUpdatedUpcoming = mutableListOf<UpcomingActivityEntity>()
        for (dk in scheduledDates) {
            val blocks = dao.getBlocksForDateOnce(ownerKey, dk)
            val matchingBlocks = blocks.filter { it.activityId == activity.id && !it.isCompleted }
            if (matchingBlocks.isNotEmpty()) {
                val updatedBlocks = matchingBlocks.map {
                    it.copy(
                        label = activity.title,
                        fillHex = activity.fillHex,
                        iconKey = activity.icon.key,
                        goalId = activity.goalId
                    )
                }
                dao.insertScheduleBlocks(updatedBlocks)
                allUpdatedBlocks += updatedBlocks
            }
            val upcoming = dao.getUpcomingActivitiesForDateOnce(ownerKey, dk)
            upcoming.filter { it.activityId == activity.id && !it.isCompleted }.forEach { act ->
                val linkedStart = act.linkedBlockId?.let { dao.getBlockById(ownerKey, it)?.startTime }
                val formattedTitle = if (linkedStart != null) "${activity.title} ($linkedStart)" else activity.title
                val nextAct = act.copy(
                    title = formattedTitle,
                    fillHex = activity.fillHex,
                    iconKey = activity.icon.key,
                    goalId = activity.goalId
                )
                dao.upsertUpcomingActivity(nextAct)
                allUpdatedUpcoming += nextAct
            }
        }
        return allUpdatedBlocks to allUpdatedUpcoming
    }

    suspend fun archiveGoalActivity(activityId: String) {
        goalDao.archiveGoalActivityById(activityId, ownerKey)
        goalDao.getGoalActivityById(activityId, ownerKey)?.let {
            syncManager.pushGoalActivities(listOf(it))
        }
    }

    /**
     * Schedules an existing [GoalActivity] onto [dateKey] from [startTime] to [endTime].
     * Reuses the same [GoalActivity.id] & [GoalActivity.goalId] without duplicating the Activity.
     */
    suspend fun scheduleGoalActivity(
        activity: GoalActivity,
        dateKey: String,
        startTime: String,
        endTime: String,
        overrideTitle: String? = null,
        overrideFillHex: Long? = null,
        overrideIcon: BlockIcon? = null
    ): ScheduledActivity? = scheduleGoalActivityInternal(
        activity = activity,
        dateKey = dateKey,
        startTime = startTime,
        endTime = endTime,
        overrideTitle = overrideTitle,
        overrideFillHex = overrideFillHex,
        overrideIcon = overrideIcon,
        newGoalActivityEntity = null
    )

    /**
     * Schedules [activity] onto today's Timeline starting at [startMins24] and returns the local
     * [ScheduleBlock] immediately after committing to Room + `sync_outbox`.
     * Network synchronization is decoupled and NEVER blocks Focus Mode entry.
     */
    suspend fun startGoalActivityFocusSession(
        activity: GoalActivity,
        dateKey: String,
        startMins24: Int,
        nowEpochMillis: Long
    ): ScheduleBlock? = startGoalActivityFocusSessionDetailed(
        activity = activity,
        dateKey = dateKey,
        startMins24 = startMins24,
        nowEpochMillis = nowEpochMillis
    )?.block

    suspend fun startGoalActivityFocusSessionDetailed(
        activity: GoalActivity,
        dateKey: String,
        startMins24: Int,
        nowEpochMillis: Long
    ): GoalActivityFocusSessionResult? {
        val safeStart = startMins24.coerceIn(0, 1439)
        val safeDur = activity.defaultDurationMins.coerceIn(1, 1435)
        val safeEnd = (safeStart + safeDur).coerceAtMost(1440)
        if (safeEnd <= safeStart) return null
        var sessionResult: GoalActivityFocusSessionResult? = null
        scheduleGoalActivityInternal(
            activity = activity,
            dateKey = dateKey,
            startTime = minsToHHMM(safeStart),
            endTime = minsToHHMM(safeEnd),
            overrideTitle = activity.title,
            overrideFillHex = activity.fillHex,
            overrideIcon = activity.icon,
            newGoalActivityEntity = null,
            startFocusNowEpochMillis = nowEpochMillis,
            plannedDurationMsOverride = safeDur * 60_000L,
            awaitRemoteSync = false,
            onSessionPrepared = { sessionResult = it }
        )
        return sessionResult
    }

    /**
     * Asynchronously pushes a locally persisted Focus Mode session to Firestore.
     * Failures keep local records intact in Room and pending in `sync_outbox` for retry.
     */
    suspend fun pushGoalFocusSessionToCloud(session: GoalActivityFocusSessionResult) {
        syncManager.pushScheduledActivities(listOf(session.scheduledActivity))
        if (session.blockEntities.isNotEmpty()) {
            syncManager.pushScheduleBlocks(session.blockEntities)
        }
        session.upcomingActivity?.let { syncManager.pushUpcomingActivities(listOf(it)) }
    }

    private suspend fun runLocalAtomic(block: suspend () -> Unit) {
        val db = database
        if (db != null) {
            db.withTransaction { block() }
        } else {
            block()
        }
    }

    private fun deterministicScheduledActivityKey(
        ownerKey: String,
        activityId: String,
        dateKey: String,
        startTime: String,
        endTime: String
    ): String {
        val input = "$ownerKey|$activityId|$dateKey|$startTime|$endTime"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private suspend fun scheduleGoalActivityInternal(
        activity: GoalActivity,
        dateKey: String,
        startTime: String,
        endTime: String,
        overrideTitle: String? = null,
        overrideFillHex: Long? = null,
        overrideIcon: BlockIcon? = null,
        newGoalActivityEntity: GoalActivityEntity? = null,
        startFocusNowEpochMillis: Long? = null,
        plannedDurationMsOverride: Long? = null,
        awaitRemoteSync: Boolean = true,
        onSessionPrepared: ((GoalActivityFocusSessionResult) -> Unit)? = null
    ): ScheduledActivity? {
        val startM = toMins24(startTime)
        val endM = toMins24(endTime)
        val effectiveTitle = overrideTitle?.trim()?.takeIf { it.isNotEmpty() } ?: activity.title
        val effectiveColor = overrideFillHex ?: activity.fillHex
        val effectiveIcon = overrideIcon ?: activity.icon
        if (effectiveTitle.isEmpty() || endM <= startM) return null

        var saEntityToPush: ScheduledActivityEntity? = null
        var blocksToPush: List<ScheduleBlockEntity> = emptyList()
        var upcomingToPush: UpcomingActivityEntity? = null
        var shouldPushNewGoalActivity = false
        var preparedResult: GoalActivityFocusSessionResult? = null

        scheduleMutex.withLock {
            runLocalAtomic {
                // 1. In Play Mode, reuse an already IN_PROGRESS Focus block for this exact activity today
                // so repeated taps across a minute boundary never spawn a second concurrent session.
                if (startFocusNowEpochMillis != null) {
                    val activeBlock = dao.getBlocksForDateOnce(ownerKey, dateKey).firstOrNull { block ->
                        block.activityId == activity.id &&
                            block.executionStatus == BlockExecutionStatus.IN_PROGRESS.name &&
                            !block.isCompleted
                    }
                    if (activeBlock != null) {
                        val linkedSa = activeBlock.scheduledActivityId?.let {
                            goalDao.getScheduledActivityById(it, ownerKey)
                        } ?: goalDao.getScheduledActivityBySlot(ownerKey, activity.id, dateKey, activeBlock.startTime, activeBlock.endTime)
                        if (linkedSa != null) {
                            val linkedUpcoming = dao.getUpcomingActivitiesForDateOnce(ownerKey, dateKey)
                                .firstOrNull { it.scheduledActivityId == linkedSa.id || it.linkedBlockId == activeBlock.id }
                            saEntityToPush = linkedSa
                            blocksToPush = listOf(activeBlock)
                            upcomingToPush = linkedUpcoming
                            preparedResult = GoalActivityFocusSessionResult(
                                block = activeBlock.toDomain(),
                                scheduledActivity = linkedSa,
                                blockEntities = listOf(activeBlock),
                                upcomingActivity = linkedUpcoming,
                                reusedExisting = true
                            )
                            return@runLocalAtomic
                        }
                    }
                }

                // 2. Check idempotency key (ownerKey, activityId, date, startTime, endTime) — never activity title.
                val existingSlot = goalDao.getScheduledActivityBySlot(
                    ownerKey = ownerKey,
                    activityId = activity.id,
                    date = dateKey,
                    startTime = startTime,
                    endTime = endTime
                )
                val stableKey = deterministicScheduledActivityKey(
                    ownerKey = ownerKey,
                    activityId = activity.id,
                    dateKey = dateKey,
                    startTime = startTime,
                    endTime = endTime
                )
                val candidateSaId = "sa-$stableKey"
                val candidateBaseId = if (startFocusNowEpochMillis != null) {
                    "${dateKey}_goal-sched-play-$stableKey"
                } else {
                    "${dateKey}_goal-sched-$stableKey"
                }
                val candidateSa = ScheduledActivityEntity(
                    id = candidateSaId,
                    activityId = activity.id,
                    date = dateKey,
                    startTime = startTime,
                    endTime = endTime,
                    linkedBlockBaseId = candidateBaseId,
                    ownerKey = ownerKey
                )

                val resolvedSa: ScheduledActivityEntity
                val insertedNewSa: Boolean
                if (existingSlot != null) {
                    resolvedSa = existingSlot
                    insertedNewSa = false
                } else {
                    val rowId = goalDao.insertScheduledActivityIgnore(candidateSa)
                    if (rowId != -1L) {
                        resolvedSa = candidateSa
                        insertedNewSa = true
                    } else {
                        resolvedSa = goalDao.getScheduledActivityBySlot(
                            ownerKey = ownerKey,
                            activityId = activity.id,
                            date = dateKey,
                            startTime = startTime,
                            endTime = endTime
                        ) ?: candidateSa
                        insertedNewSa = false
                    }
                }

                val existingLinkedBlocks = dao.getBlocksForDateOnce(ownerKey, dateKey).filter { block ->
                    block.scheduledActivityId == resolvedSa.id ||
                        (resolvedSa.linkedBlockBaseId != null &&
                            ScheduleDecisionEngine.baseIdOf(block.id) == resolvedSa.linkedBlockBaseId)
                }

                if (!insertedNewSa && existingLinkedBlocks.isNotEmpty()) {
                    val existingFirst = existingLinkedBlocks.first()
                    val existingUpcoming = dao.getUpcomingActivitiesForDateOnce(ownerKey, dateKey)
                        .firstOrNull { it.scheduledActivityId == resolvedSa.id || it.linkedBlockId == existingFirst.id }
                    val finalBlocks = if (startFocusNowEpochMillis != null &&
                        existingFirst.executionStatus != BlockExecutionStatus.IN_PROGRESS.name
                    ) {
                        val started = existingLinkedBlocks.map { entity ->
                            entity.copy(
                                isCompleted = false,
                                executionStatus = BlockExecutionStatus.IN_PROGRESS.name,
                                focusStartedAtMillis = startFocusNowEpochMillis,
                                focusElapsedMs = 0L,
                                isFocusPaused = false,
                                startPromptSent = true,
                                endPromptSent = false
                            )
                        }
                        dao.insertScheduleBlocks(started)
                        val fullPlannedMs = plannedDurationMsOverride ?: (toMins24(resolvedSa.endTime) - toMins24(resolvedSa.startTime))
                            .takeIf { it > 0 }
                            ?.let { it * 60_000L }
                        createOrKeepFocusSessionInternal(
                            entity = started.first(),
                            nowWallMs = startFocusNowEpochMillis,
                            nowElapsedMs = focusClock.elapsedRealtimeMs(),
                            bootCount = focusClock.bootCount(),
                            resetIfCompleted = true,
                            plannedDurationMsOverride = fullPlannedMs
                        )
                        syncManager.enqueuePendingChanges(
                            PendingSyncEntityType.SCHEDULE_BLOCK,
                            started.map { it.id },
                            PendingSyncOperation.UPSERT
                        )
                        started
                    } else {
                        existingLinkedBlocks
                    }
                    saEntityToPush = resolvedSa
                    blocksToPush = finalBlocks
                    upcomingToPush = existingUpcoming
                    preparedResult = GoalActivityFocusSessionResult(
                        block = finalBlocks.first().toDomain(),
                        scheduledActivity = resolvedSa,
                        blockEntities = finalBlocks,
                        upcomingActivity = existingUpcoming,
                        reusedExisting = true
                    )
                    return@runLocalAtomic
                }

                val resolvedBaseId = resolvedSa.linkedBlockBaseId ?: candidateBaseId
                val newBlocks = splitBlocksForRange(
                    baseId = resolvedBaseId,
                    startTime = startTime,
                    endTime = endTime,
                    title = effectiveTitle,
                    fillHex = effectiveColor,
                    icon = effectiveIcon,
                    activityId = activity.id,
                    goalId = activity.goalId,
                    scheduledActivityId = resolvedSa.id
                )
                val existingBlockCount = dao.countScheduleBlocksForDate(ownerKey, dateKey)
                val blockEntities = newBlocks.mapIndexed { idx, b ->
                    val entity = b.toEntity(dateKey, existingBlockCount + idx)
                    if (startFocusNowEpochMillis != null) {
                        entity.copy(
                            executionStatus = BlockExecutionStatus.IN_PROGRESS.name,
                            focusStartedAtMillis = startFocusNowEpochMillis,
                            focusElapsedMs = 0L,
                            isFocusPaused = false,
                            startPromptSent = true,
                            endPromptSent = false
                        )
                    } else {
                        entity
                    }
                }

                val actCount = dao.countUpcomingActivitiesForDate(ownerKey, dateKey)
                val upcoming = UpcomingActivity(
                    id = "act-$resolvedBaseId",
                    title = "$effectiveTitle ($startTime)",
                    durationLabel = formatDurationShort(endM - startM),
                    progressFraction = if (activity.status == GoalActivityStatus.COMPLETED) 1.0f else 0.2f,
                    fillHex = effectiveColor,
                    icon = effectiveIcon,
                    isCompleted = false,
                    linkedBlockId = newBlocks.first().id,
                    activityId = activity.id,
                    goalId = activity.goalId,
                    scheduledActivityId = resolvedSa.id
                )
                val actEntity = upcoming.toEntity(dateKey, actCount)

                pinCustomIcon(effectiveIcon)
                if (newGoalActivityEntity != null && insertedNewSa) {
                    goalDao.upsertGoalActivity(newGoalActivityEntity)
                    shouldPushNewGoalActivity = true
                }
                dao.insertScheduleBlocks(blockEntities)
                if (startFocusNowEpochMillis != null) {
                    createOrKeepFocusSessionInternal(
                        entity = blockEntities.first(),
                        nowWallMs = startFocusNowEpochMillis,
                        nowElapsedMs = focusClock.elapsedRealtimeMs(),
                        bootCount = focusClock.bootCount(),
                        plannedDurationMsOverride = plannedDurationMsOverride ?: ((endM - startM).coerceAtLeast(1) * 60_000L)
                    )
                }
                dao.upsertUpcomingActivity(actEntity)

                // Shield all linked records in sync_outbox atomically before returning or pushing remotely.
                if (shouldPushNewGoalActivity && newGoalActivityEntity != null) {
                    syncManager.enqueuePendingChanges(
                        PendingSyncEntityType.GOAL_ACTIVITY,
                        listOf(newGoalActivityEntity.id),
                        PendingSyncOperation.UPSERT
                    )
                }
                syncManager.enqueuePendingChanges(
                    PendingSyncEntityType.SCHEDULED_ACTIVITY,
                    listOf(resolvedSa.id),
                    PendingSyncOperation.UPSERT
                )
                syncManager.enqueuePendingChanges(
                    PendingSyncEntityType.SCHEDULE_BLOCK,
                    blockEntities.map { it.id },
                    PendingSyncOperation.UPSERT
                )
                syncManager.enqueuePendingChanges(
                    PendingSyncEntityType.UPCOMING_ACTIVITY,
                    listOf(actEntity.id),
                    PendingSyncOperation.UPSERT
                )

                saEntityToPush = resolvedSa
                blocksToPush = blockEntities
                upcomingToPush = actEntity
                preparedResult = GoalActivityFocusSessionResult(
                    block = blockEntities.first().toDomain(),
                    scheduledActivity = resolvedSa,
                    blockEntities = blockEntities,
                    upcomingActivity = actEntity,
                    reusedExisting = !insertedNewSa
                )
            }
        }

        val finalResult = preparedResult ?: return null
        if (awaitRemoteSync) {
            if (shouldPushNewGoalActivity && newGoalActivityEntity != null) {
                syncManager.pushGoalActivities(listOf(newGoalActivityEntity))
            }
            saEntityToPush?.let { syncManager.pushScheduledActivities(listOf(it)) }
            if (blocksToPush.isNotEmpty()) {
                syncManager.pushScheduleBlocks(blocksToPush)
            }
            upcomingToPush?.let { syncManager.pushUpcomingActivities(listOf(it)) }
        }
        onSessionPrepared?.invoke(finalResult)
        return finalResult.scheduledActivity.toDomain()
    }

    fun weatherForPeriod(period: ClockPeriod): List<WeatherSlot> =
        com.example.data.weather.WeatherMapper.unavailableWeatherSlots(period)

    private fun combineMetrics(
        globalEntity: DailyMetricsEntity?,
        dayEntity: DayMetricsEntity?
    ): DailyMetrics {
        val g = globalEntity
        val d = dayEntity
        val holidays = if (g == null) {
            WeekScheduleConfig.DEFAULT_HOLIDAYS
        } else {
            WeekScheduleConfig.parseHolidaysCsv(g.weeklyHolidaysCsv)
        }
        return DailyMetrics(
            calories = d?.calories ?: 0,
            proteinGrams = d?.proteinGrams ?: 0,
            waterLiters = d?.waterLiters ?: 0f,
            waterMaxLiters = d?.waterMaxLiters ?: (g?.waterMaxLiters ?: 2.5f),
            caffeineCount = d?.caffeineCount ?: 0,
            caffeineMax = d?.caffeineMax ?: (g?.caffeineMax ?: 4),
            cigCount = d?.cigCount ?: 0,
            cigMax = d?.cigMax ?: (g?.cigMax ?: 5),
            streakDays = g?.streakDays ?: 0,
            streakDailyRequirement = (g?.streakDailyRequirement ?: 3).coerceIn(1, 12),
            weeklyHolidays = holidays,
            earnedUsd = g?.earnedUsd ?: 12.50,
            bedtimeMins = g?.bedtimeMins ?: 1440,
            sleepTrackingStartMins = (g?.sleepTrackingStartMins ?: 1320).coerceIn(0, 1439),
            sleepConfirmMins = (g?.sleepConfirmMins ?: 180).coerceIn(0, 1439),
            locationName = g?.locationName ?: "Tehran, IR"
        )
    }

    private fun ScheduleBlockEntity.toDomain(): ScheduleBlock {
        val parsedStatus = runCatching { BlockExecutionStatus.valueOf(executionStatus) }
            .getOrElse { if (isCompleted) BlockExecutionStatus.COMPLETED else BlockExecutionStatus.SCHEDULED }
        return ScheduleBlock(
            id = id,
            period = if (periodName == ClockPeriod.AM.name) ClockPeriod.AM else ClockPeriod.PM,
            start = startTime,
            end = endTime,
            label = label,
            fillHex = fillHex,
            icon = BlockIcon.fromKey(iconKey),
            isCompleted = isCompleted,
            executionStatus = if (isCompleted) BlockExecutionStatus.COMPLETED else parsedStatus,
            focusStartedAtEpochMillis = focusStartedAtMillis,
            focusElapsedMs = focusElapsedMs,
            isFocusPaused = isFocusPaused,
            startPromptSent = startPromptSent,
            endPromptSent = endPromptSent,
            isManualFocus = isManualFocus,
            activityId = activityId,
            goalId = goalId,
            scheduledActivityId = scheduledActivityId,
            dateKey = dateKey
        )
    }

    private fun ScheduleBlock.toEntity(dateKey: String, order: Int) = ScheduleBlockEntity(
        id = id,
        dateKey = dateKey,
        periodName = period.name,
        startTime = start,
        endTime = end,
        label = label,
        fillHex = fillHex,
        iconKey = icon.key,
        isCompleted = isCompleted,
        sortOrder = order,
        executionStatus = if (isCompleted) BlockExecutionStatus.COMPLETED.name else executionStatus.name,
        focusStartedAtMillis = focusStartedAtEpochMillis,
        focusElapsedMs = focusElapsedMs,
        isFocusPaused = isFocusPaused,
        startPromptSent = startPromptSent,
        endPromptSent = endPromptSent,
        isManualFocus = isManualFocus,
        activityId = activityId,
        goalId = goalId,
        scheduledActivityId = scheduledActivityId,
        ownerKey = ownerKey
    )

    private fun UpcomingActivityEntity.toDomain() = UpcomingActivity(
        id = id,
        title = title,
        durationLabel = durationLabel,
        progressFraction = progressFraction,
        fillHex = fillHex,
        icon = BlockIcon.fromKey(iconKey),
        isCompleted = isCompleted,
        linkedBlockId = linkedBlockId,
        activityId = activityId,
        goalId = goalId,
        scheduledActivityId = scheduledActivityId
    )

    private fun UpcomingActivity.toEntity(dateKey: String, order: Int) = UpcomingActivityEntity(
        id = id,
        dateKey = dateKey,
        title = title,
        durationLabel = durationLabel,
        progressFraction = progressFraction,
        fillHex = fillHex,
        iconKey = icon.key,
        isCompleted = isCompleted,
        linkedBlockId = linkedBlockId,
        sortOrder = order,
        activityId = activityId,
        goalId = goalId,
        scheduledActivityId = scheduledActivityId,
        ownerKey = ownerKey
    )

    private fun GoalEntity.toDomain() = GoalItem(
        id = id,
        title = title,
        percent = percent,
        fillHex = fillHex,
        icon = BlockIcon.fromKey(iconKey)
    )

    private fun GoalItem.toEntity(order: Int) = GoalEntity(
        id = id,
        title = title,
        percent = percent,
        fillHex = fillHex,
        iconKey = icon.key,
        sortOrder = order,
        ownerKey = ownerKey
    )

    private fun GoalNodeEntity.toDomain() = GoalNode(
        id = id,
        title = title,
        parentGoalId = parentGoalId,
        level = level,
        fillHex = fillHex,
        icon = BlockIcon.fromKey(iconKey),
        sortOrder = sortOrder
    )

    private fun GoalActivityEntity.toDomain() = GoalActivity(
        id = id,
        title = title,
        goalId = goalId,
        description = description,
        status = GoalActivityStatus.fromKey(status),
        fillHex = fillHex,
        icon = BlockIcon.fromKey(iconKey),
        defaultDurationMins = defaultDurationMins,
        isArchived = isArchived,
        sortOrder = sortOrder
    )

    private fun ScheduledActivityEntity.toDomain() = ScheduledActivity(
        id = id,
        activityId = activityId,
        date = date,
        startTime = startTime,
        endTime = endTime,
        linkedBlockBaseId = linkedBlockBaseId
    )

    private fun parseHabitCounts(csv: String): Map<QuickLogKind, Int> {
        if (csv.isBlank()) return emptyMap()
        return csv.split(",").mapNotNull { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val kind = QuickLogKind.fromId(parts[0])
                val count = parts[1].toIntOrNull()
                if (kind != null && count != null) kind to count else null
            } else null
        }.toMap()
    }

    private fun serializeHabitCounts(map: Map<QuickLogKind, Int>): String =
        map.entries.joinToString(",") { "${it.key.id}:${it.value}" }

    companion object {
        private const val DEFAULT_QUICK_LOG_CSV = "cig,caffeine,water"
        const val MAX_MAIN_GOALS = 20
        const val MAX_SUBGOALS_PER_PARENT = 20
        const val MAX_CHILD_GOALS_PER_LEVEL = 20
        const val MAX_GOAL_HIERARCHY_LEVEL = 3

        fun defaultBlocks(): List<ScheduleBlock> = listOf(
            // AM blocks
            ScheduleBlock("am-1", ClockPeriod.AM, "00:25", "05:35", "Sleep", 0xFF8DA4D0, BlockIcon.SLEEP),
            ScheduleBlock("am-2", ClockPeriod.AM, "06:45", "07:45", "Language", 0xFF8ABCE2, BlockIcon.BOOK),
            ScheduleBlock("am-3", ClockPeriod.AM, "09:00", "12:00", "Coding", 0xFFE5BC63, BlockIcon.CODE),
            // PM blocks
            ScheduleBlock("pm-1", ClockPeriod.PM, "12:00", "12:30", "Coding", 0xFFE5BC63, BlockIcon.CODE),
            ScheduleBlock("pm-2", ClockPeriod.PM, "12:35", "12:45", "Coffee", 0xFFD87A70, BlockIcon.COFFEE),
            ScheduleBlock("pm-3", ClockPeriod.PM, "13:00", "13:50", "Lunch", 0xFFE5BC63, BlockIcon.UTENSILS),
            ScheduleBlock("pm-4", ClockPeriod.PM, "14:00", "16:15", "Deep Work", 0xFF8ABCE2, BlockIcon.CODE),
            ScheduleBlock("pm-5", ClockPeriod.PM, "16:30", "17:20", "Music", 0xFFE5BC63, BlockIcon.MUSIC),
            ScheduleBlock("pm-6", ClockPeriod.PM, "17:30", "18:30", "Workout", 0xFFDF8578, BlockIcon.DUMBBELL),
            ScheduleBlock("pm-7", ClockPeriod.PM, "18:35", "18:45", "Notes", 0xFF8DA4D0, BlockIcon.BOOK),
            ScheduleBlock("pm-8", ClockPeriod.PM, "19:30", "20:20", "Dinner", 0xFFD87A70, BlockIcon.UTENSILS),
            ScheduleBlock("pm-9", ClockPeriod.PM, "20:30", "22:00", "Gaming", 0xFF8ABCE2, BlockIcon.GAMEPAD),
            ScheduleBlock("pm-10", ClockPeriod.PM, "22:15", "23:10", "Reading", 0xFF8DA4D0, BlockIcon.BOOK)
        )

        fun defaultActivities(): List<UpcomingActivity> = listOf(
            UpcomingActivity(
                id = "act-1",
                title = "Language (Metro 06:45)",
                durationLabel = "1h",
                progressFraction = 1.0f,
                fillHex = 0xFF8ABCE2,
                icon = BlockIcon.BOOK,
                isCompleted = false,
                linkedBlockId = "am-2"
            ),
            UpcomingActivity(
                id = "act-2",
                title = "Coding (Work)",
                durationLabel = "3h 30m",
                progressFraction = 0.65f,
                fillHex = 0xFFE5BC63,
                icon = BlockIcon.CODE,
                isCompleted = false,
                linkedBlockId = "am-3"
            ),
            UpcomingActivity(
                id = "act-3",
                title = "Workout (17:30)",
                durationLabel = "1h",
                progressFraction = 0.35f,
                fillHex = 0xFFDF8578,
                icon = BlockIcon.DUMBBELL,
                isCompleted = false,
                linkedBlockId = "pm-6"
            )
        )

        fun defaultGoals(): List<GoalItem> = listOf(
            GoalItem("goal-1", "Music", 70, 0xFFE5BC63, BlockIcon.MUSIC),
            GoalItem("goal-2", "Language", 45, 0xFF8ABCE2, BlockIcon.BOOK),
            GoalItem("goal-3", "Entertainment", 60, 0xFF8DA4D0, BlockIcon.GAMEPAD),
            GoalItem("goal-4", "Fitness", 30, 0xFFDF8578, BlockIcon.DUMBBELL)
        )

        fun defaultGoalNodes(ownerKey: String = "default"): List<GoalNodeEntity> {
            fun root(slug: String, title: String, color: Long, iconId: String, order: Int) = GoalNodeEntity(
                id = slug,
                title = title,
                parentGoalId = null,
                level = 1,
                fillHex = color,
                iconKey = BlockIcon.iconify(iconId).key,
                sortOrder = order,
                ownerKey = ownerKey
            )
            fun sub(slug: String, parentSlug: String, title: String, color: Long, iconId: String, order: Int) = GoalNodeEntity(
                id = slug,
                title = title,
                parentGoalId = parentSlug,
                level = 2,
                fillHex = color,
                iconKey = BlockIcon.iconify(iconId).key,
                sortOrder = order,
                ownerKey = ownerKey
            )

            val workColor = 0xFF5C8CE8L
            val uniColor = 0xFF7B6CE6L
            val entColor = 0xFFE87A48L
            val sportsColor = 0xFF3E9EB8L
            val healthColor = 0xFFE05C7AL
            val learnColor = 0xFF479D70L

            return listOf(
                // 1. Work
                root("default-goal-work", "Work", workColor, "lucide:briefcase", 0),
                sub("default-goal-work-learning", "default-goal-work", "Learning", workColor, "lucide:lightbulb", 0),
                sub("default-goal-work-career", "default-goal-work", "Career Development", workColor, "lucide:trending-up", 1),
                sub("default-goal-work-p1", "default-goal-work", "Project 1", workColor, "lucide:layers", 2),
                sub("default-goal-work-p2", "default-goal-work", "Project 2", workColor, "lucide:rocket", 3),

                // 2. University
                root("default-goal-university", "University", uniColor, "lucide:graduation-cap", 1),
                sub("default-goal-uni-studying", "default-goal-university", "Studying", uniColor, "lucide:notebook", 0),
                sub("default-goal-uni-practice", "default-goal-university", "Practice", uniColor, "lucide:pencil", 1),
                sub("default-goal-uni-p1", "default-goal-university", "Project 1", uniColor, "lucide:presentation", 2),
                sub("default-goal-uni-p2", "default-goal-university", "Project 2", uniColor, "lucide:clipboard-list", 3),
                sub("default-goal-uni-exams", "default-goal-university", "Exams", uniColor, "lucide:file-check", 4),

                // 3. Entertainment
                root("default-goal-entertainment", "Entertainment", entColor, "lucide:film", 2),
                sub("default-goal-ent-gaming", "default-goal-entertainment", "Gaming", entColor, "lucide:gamepad-2", 0),
                sub("default-goal-ent-novels", "default-goal-entertainment", "Novels", entColor, "lucide:book-marked", 1),
                sub("default-goal-ent-going-out", "default-goal-entertainment", "Going Out", entColor, "lucide:compass", 2),
                sub("default-goal-ent-movies", "default-goal-entertainment", "Movies & TV Shows", entColor, "lucide:tv", 3),
                sub("default-goal-ent-youtube", "default-goal-entertainment", "YouTube", entColor, "lucide:play-circle", 4),

                // 4. Sports
                root("default-goal-sports", "Sports", sportsColor, "lucide:trophy", 3),
                sub("default-goal-sports-cardio", "default-goal-sports", "Cardio", sportsColor, "tabler:run", 0),
                sub("default-goal-sports-weights", "default-goal-sports", "Weight Training", sportsColor, "lucide:dumbbell", 1),
                sub("default-goal-sports-chess", "default-goal-sports", "Chess", sportsColor, "lucide:crown", 2),
                sub("default-goal-sports-swimming", "default-goal-sports", "Swimming", sportsColor, "lucide:waves", 3),

                // 5. Health
                root("default-goal-health", "Health", healthColor, "lucide:heart-pulse", 4),
                sub("default-goal-health-reading", "default-goal-health", "Reading", healthColor, "lucide:glasses", 0),
                sub("default-goal-health-meditation", "default-goal-health", "Meditation", healthColor, "lucide:sparkles", 1),
                sub("default-goal-health-supplements", "default-goal-health", "Supplements", healthColor, "lucide:pill", 2),
                sub("default-goal-health-diet", "default-goal-health", "Diet Plan", healthColor, "lucide:apple", 3),
                sub("default-goal-health-relationships", "default-goal-health", "Relationships", healthColor, "lucide:users", 4),

                // 6. Learning
                root("default-goal-learning", "Learning", learnColor, "lucide:book-open", 5),
                sub("default-goal-learn-books", "default-goal-learning", "Books", learnColor, "lucide:library", 0),
                sub("default-goal-learn-videos", "default-goal-learning", "Videos", learnColor, "lucide:video", 1),
                sub("default-goal-learn-english", "default-goal-learning", "English Language", learnColor, "lucide:globe", 2),
                sub("default-goal-learn-programming", "default-goal-learning", "Programming", learnColor, "lucide:code", 3)
            )
        }
    }
}

package com.example.data.repository

import android.util.Log
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalActivityEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalNodeEntity
import com.example.data.local.GoalSeedStateEntity
import com.example.data.local.GoalTreeDao
import com.example.data.local.InMemorySleepRecordDao
import com.example.data.local.InMemorySyncOutboxDao
import com.example.data.local.LegacyMigrationStateEntity
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.PendingSyncOperation
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.SleepRecordDao
import com.example.data.local.SleepRecordEntity
import com.example.data.local.SyncOutboxDao
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "WellnessCloudSync"

/**
 * Coordinates UID-isolated Cloud Firestore synchronization, initial server-first seeding checks,
 * real-time multi-device reconciliation into Room cache, explicit ownership-verified migration
 * of legacy unowned (`ownerKey = "default"`) local data, and durable outbox-backed manual sync.
 */
internal class WellnessCloudSyncManager(
    private val dao: WellnessDao,
    private val goalDao: GoalTreeDao,
    private val syncOutboxDao: SyncOutboxDao = InMemorySyncOutboxDao(),
    private val ownerKey: String,
    private val firebaseUid: String?,
    private val remote: FirestoreWellnessDataSource,
    legacyLocalOwnerKey: String?,
    private val onSyncError: (String) -> Unit,
    private val sleepDao: SleepRecordDao = InMemorySleepRecordDao()
) {
    private var listenerJobs: List<Job> = emptyList()
    private var pendingLegacyLocalOwnerKey: String? = legacyLocalOwnerKey
    private val importMutex = Mutex()
    private val hasRemote: Boolean
        get() = remote.isEnabled && !firebaseUid.isNullOrBlank()

    private val outboxCoordinator = SyncOutboxCoordinator(
        dao = dao,
        goalDao = goalDao,
        syncOutboxDao = syncOutboxDao,
        ownerKey = ownerKey,
        firebaseUid = firebaseUid,
        remote = remote,
        sleepDao = sleepDao
    )

    fun observeManualSyncUiState(): Flow<ManualSyncUiState> =
        outboxCoordinator.observeManualSyncUiState()

    suspend fun syncPendingChangesNow(showUiProgress: Boolean = true): Result<Unit> =
        outboxCoordinator.syncPendingChangesNow(showUiProgress = showUiProgress)

    suspend fun enqueuePendingChanges(
        entityType: String,
        entityIds: List<String>,
        operation: String
    ) {
        outboxCoordinator.enqueuePendingChanges(entityType, entityIds, operation)
    }

    fun clearManualSyncSuccess() {
        outboxCoordinator.clearJustSyncedSuccess()
    }

    fun stop() {
        listenerJobs.forEach { it.cancel() }
        listenerJobs = emptyList()
    }

    suspend fun normalizeLegacyOwnerPrefixedGoalIdsIfNeeded() {
        val prefix = "${ownerKey}::"
        val nodes = goalDao.getAllGoalNodesOnce(ownerKey)
        if (nodes.any { it.id.startsWith(prefix) || (it.parentGoalId?.startsWith(prefix) == true) }) {
            val normalizedNodes = nodes.map { n ->
                n.copy(
                    id = n.id.removePrefix(prefix),
                    parentGoalId = n.parentGoalId?.removePrefix(prefix)
                )
            }
            val oldIds = nodes.map { it.id }
            goalDao.deleteGoalNodesByIds(oldIds, ownerKey)
            goalDao.upsertGoalNodes(normalizedNodes)
        }
        val acts = goalDao.getAllGoalActivitiesOnce(ownerKey)
        if (acts.any { it.id.startsWith(prefix) || it.goalId.startsWith(prefix) }) {
            val normalizedActs = acts.map { a ->
                a.copy(
                    id = a.id.removePrefix(prefix),
                    goalId = a.goalId.removePrefix(prefix)
                )
            }
            goalDao.deleteGoalActivitiesByIds(acts.map { it.id }, ownerKey)
            goalDao.upsertGoalActivities(normalizedActs)
        }
        val scheds = goalDao.getAllScheduledActivitiesOnce(ownerKey)
        if (scheds.any { it.id.startsWith(prefix) || it.activityId.startsWith(prefix) }) {
            val normalizedScheds = scheds.map { s ->
                s.copy(
                    id = s.id.removePrefix(prefix),
                    activityId = s.activityId.removePrefix(prefix)
                )
            }
            goalDao.deleteScheduledActivitiesByIds(scheds.map { it.id }, ownerKey)
            goalDao.upsertScheduledActivities(normalizedScheds)
        }
    }

    /**
     * Fetches the authenticated user's remote Firestore state before deciding whether defaults need
     * to be seeded. Never overwrites existing cloud user data, and only uploads verified local data
     * already owned by [ownerKey].
     */
    suspend fun syncInitialAndSeedIfNeeded(
        seedDateKey: String,
        defaultMetricsFactory: () -> DailyMetricsEntity,
        defaultDayMetricsFactory: (String) -> DayMetricsEntity,
        defaultBlocksFactory: (String) -> List<ScheduleBlockEntity>,
        defaultUpcomingFactory: (String) -> List<UpcomingActivityEntity>,
        defaultGoalsFactory: () -> List<GoalEntity>,
        defaultGoalNodesFactory: () -> List<GoalNodeEntity>,
        onGoalTreeMarkedSeeded: () -> Unit
    ) {
        if (!hasRemote) return
        val uid = firebaseUid!!

        normalizeLegacyOwnerPrefixedGoalIdsIfNeeded()

        val bundleResult = remote.fetchInitialBundle(uid)
        val bundle = bundleResult.getOrElse { err ->
            Log.e(TAG, "Initial Firestore fetch failed for uid=$uid; cloud seeding skipped", err)
            onSyncError(err.localizedMessage ?: "Unable to sync your cloud data right now.")
            return
        }

        if (bundle.isFromCache) {
            Log.w(
                TAG,
                "Initial Firestore fetch for uid=$uid was cache-only; " +
                    "hasData=${bundle.hasAnyRemoteData}. Cloud seeding skipped until server is verified."
            )
            if (bundle.hasAnyRemoteData) {
                applyRemoteBundleToLocal(bundle, onGoalTreeMarkedSeeded)
            }
            onSyncError(
                "Could not verify cloud data with Firebase. Existing data was preserved; " +
                    "default data was not uploaded."
            )
            return
        }

        pendingLegacyLocalOwnerKey?.let { sourceOwner ->
            when (
                migrateLocalAccountData(
                    uid = uid,
                    sourceOwnerKey = sourceOwner,
                    serverHasData = bundle.hasAnyRemoteData,
                    defaultMetricsFactory = defaultMetricsFactory
                )
            ) {
                LocalMigrationResult.COMPLETED -> {
                    pendingLegacyLocalOwnerKey = null
                    return
                }
                LocalMigrationResult.FAILED -> return
                LocalMigrationResult.BLOCKED -> {
                    pendingLegacyLocalOwnerKey = null
                    return
                }
                LocalMigrationResult.NO_SOURCE_DATA -> pendingLegacyLocalOwnerKey = null
            }
        }

        if (bundle.hasAnyRemoteData) {
            Log.i(TAG, "Restoring server-confirmed Firestore data for uid=$uid")
            applyRemoteBundleToLocal(bundle, onGoalTreeMarkedSeeded)

            val shouldSeedTreeRemotely = bundle.settings?.defaultGoalTreeSeeded != true &&
                bundle.goalNodes.isEmpty() &&
                !goalDao.hasSeededDefaultGoals(ownerKey)
            if (shouldSeedTreeRemotely) {
                val defaultNodes = defaultGoalNodesFactory()
                goalDao.upsertGoalNodes(defaultNodes)
                goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
                onGoalTreeMarkedSeeded()
                pushGoalNodes(defaultNodes)
                val metrics = dao.getMetricsOnce(ownerKey) ?: defaultMetricsFactory().also { dao.upsertMetrics(it) }
                pushSettings(
                    metrics = metrics,
                    defaultGoalTreeSeededOverride = true,
                    defaultScheduleSeededOverride = bundle.settings?.defaultScheduleSeeded ?: true
                )
            }

            if (outboxCoordinator.hasPendingChanges()) {
                outboxCoordinator.syncPendingChangesNow(showUiProgress = false)
            }

            return
        }

        // Firestore is genuinely empty for this UID: upload existing UID-owned local rows if present,
        // otherwise seed fresh defaults strictly under this user's Firestore UID.
        Log.w(TAG, "Server confirms no wellness documents for uid=$uid; seeding only this user's data")
        val existingMetrics = dao.getMetricsOnce(ownerKey)
        val existingDays = dao.getAllDayMetricsOnce(ownerKey)
        val existingBlocks = dao.getAllScheduleBlocksOnce(ownerKey)
        val existingUpcoming = dao.getAllUpcomingActivitiesOnce(ownerKey)
        val existingGoals = dao.getAllGoalsOnce(ownerKey)
        val existingNodes = goalDao.getAllGoalNodesOnce(ownerKey)
        val existingGoalActs = goalDao.getAllGoalActivitiesOnce(ownerKey)
        val existingScheduled = goalDao.getAllScheduledActivitiesOnce(ownerKey)
        val existingSleepRecords = sleepDao.getAllSleepRecordsOnce(ownerKey)
        val hadOwnedLocalData = existingMetrics != null ||
            existingDays.isNotEmpty() ||
            existingBlocks.isNotEmpty() ||
            existingUpcoming.isNotEmpty() ||
            existingNodes.isNotEmpty() ||
            existingGoalActs.isNotEmpty() ||
            existingSleepRecords.isNotEmpty()

        val metricsToSave = existingMetrics ?: defaultMetricsFactory().also { dao.upsertMetrics(it) }
        val dayMetricsToSave = if (existingDays.isNotEmpty()) existingDays else {
            listOf(defaultDayMetricsFactory(seedDateKey).also { dao.upsertDayMetrics(it) })
        }
        val blocksToSave = if (existingBlocks.isNotEmpty() || existingUpcoming.isNotEmpty() || existingDays.isNotEmpty()) {
            existingBlocks
        } else {
            defaultBlocksFactory(seedDateKey).also { dao.insertScheduleBlocks(it) }
        }
        val upcomingToSave = if (existingUpcoming.isNotEmpty() || existingBlocks.isNotEmpty() || existingDays.isNotEmpty()) {
            existingUpcoming
        } else {
            defaultUpcomingFactory(seedDateKey).also { dao.insertUpcomingActivities(it) }
        }
        val goalsToSave = if (existingGoals.isNotEmpty()) existingGoals else {
            defaultGoalsFactory().also { dao.insertGoals(it) }
        }
        val nodesToSave = if (existingNodes.isNotEmpty() || goalDao.hasSeededDefaultGoals(ownerKey)) {
            existingNodes
        } else {
            defaultGoalNodesFactory().also {
                goalDao.upsertGoalNodes(it)
                goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
                onGoalTreeMarkedSeeded()
            }
        }

        pushGoals(goalsToSave)
        pushDayMetricsList(dayMetricsToSave)
        if (blocksToSave.isNotEmpty()) {
            pushScheduleBlocks(blocksToSave)
        }
        if (upcomingToSave.isNotEmpty()) {
            pushUpcomingActivities(upcomingToSave)
        }
        if (nodesToSave.isNotEmpty()) {
            pushGoalNodes(nodesToSave)
        }
        if (existingGoalActs.isNotEmpty()) {
            pushGoalActivities(existingGoalActs)
        }
        if (existingScheduled.isNotEmpty()) {
            pushScheduledActivities(existingScheduled)
        }
        if (existingSleepRecords.isNotEmpty()) {
            pushSleepRecords(existingSleepRecords)
        }
        pushSettings(
            metrics = metricsToSave,
            defaultGoalTreeSeededOverride = true,
            defaultScheduleSeededOverride = hadOwnedLocalData || blocksToSave.isNotEmpty()
        )
    }

    private enum class LocalMigrationResult {
        COMPLETED,
        FAILED,
        BLOCKED,
        NO_SOURCE_DATA
    }

    private suspend fun migrateLocalAccountData(
        uid: String,
        sourceOwnerKey: String,
        serverHasData: Boolean,
        defaultMetricsFactory: () -> DailyMetricsEntity
    ): LocalMigrationResult {
        val sourceMetrics = dao.getMetricsOnce(sourceOwnerKey)
        val sourceDays = dao.getAllDayMetricsOnce(sourceOwnerKey)
        val sourceBlocks = dao.getAllScheduleBlocksOnce(sourceOwnerKey)
        val sourceUpcoming = dao.getAllUpcomingActivitiesOnce(sourceOwnerKey)
        val sourceGoals = dao.getAllGoalsOnce(sourceOwnerKey)
        val sourceNodes = goalDao.getAllGoalNodesOnce(sourceOwnerKey)
        val sourceActivities = goalDao.getAllGoalActivitiesOnce(sourceOwnerKey)
        val sourceScheduled = goalDao.getAllScheduledActivitiesOnce(sourceOwnerKey)
        val sourceSleepRecords = sleepDao.getAllSleepRecordsOnce(sourceOwnerKey)
        val hasSourceData = sourceMetrics != null ||
            sourceDays.isNotEmpty() ||
            sourceBlocks.isNotEmpty() ||
            sourceUpcoming.isNotEmpty() ||
            sourceGoals.isNotEmpty() ||
            sourceNodes.isNotEmpty() ||
            sourceActivities.isNotEmpty() ||
            sourceScheduled.isNotEmpty() ||
            sourceSleepRecords.isNotEmpty()
        val localAccountId = sourceOwnerKey.removePrefix("local:")
        val localAccount = dao.getLocalAccountById(localAccountId)

        if (!hasSourceData) {
            Log.i(TAG, "No Room data to migrate for UID=$uid from $sourceOwnerKey")
            localAccount?.let {
                dao.upsertLocalAccount(it.copy(cloudMigrationPending = false, cloudMigrationStarted = false))
            }
            return LocalMigrationResult.NO_SOURCE_DATA
        }
        if (localAccount == null) {
            val error = IllegalStateException("Local account required for cloud migration was not found.")
            Log.e(TAG, "Cannot migrate Room data for UID=$uid", error)
            reportError(error)
            return LocalMigrationResult.BLOCKED
        }
        if (serverHasData && !localAccount.cloudMigrationStarted) {
            val error = IllegalStateException(
                "Cloud data already exists for this Firebase UID; local account data was retained without merging."
            )
            Log.e(TAG, "Refusing to overwrite pre-existing cloud data for UID=$uid", error)
            reportError(error)
            return LocalMigrationResult.BLOCKED
        }
        if (!localAccount.cloudMigrationStarted) {
            dao.upsertLocalAccount(localAccount.copy(cloudMigrationStarted = true))
        }

        Log.i(TAG, "Migrating Room data from $sourceOwnerKey to Firebase UID=$uid")
        val prefix = "$sourceOwnerKey::"
        fun normalizeId(id: String): String = id.removePrefix(prefix)
        fun normalizeOptionalId(id: String?): String? = id?.let(::normalizeId)
        val metrics = sourceMetrics ?: defaultMetricsFactory()
        val days = sourceDays.map { it.copy(ownerKey = ownerKey) }
        val blocks = sourceBlocks.map {
            it.copy(
                id = normalizeId(it.id),
                activityId = normalizeOptionalId(it.activityId),
                goalId = normalizeOptionalId(it.goalId),
                scheduledActivityId = normalizeOptionalId(it.scheduledActivityId),
                ownerKey = ownerKey
            )
        }
        val upcoming = sourceUpcoming.map {
            it.copy(
                id = normalizeId(it.id),
                linkedBlockId = normalizeOptionalId(it.linkedBlockId),
                activityId = normalizeOptionalId(it.activityId),
                goalId = normalizeOptionalId(it.goalId),
                scheduledActivityId = normalizeOptionalId(it.scheduledActivityId),
                ownerKey = ownerKey
            )
        }
        val goals = sourceGoals.map { it.copy(id = normalizeId(it.id), ownerKey = ownerKey) }
        val nodes = sourceNodes.map {
            it.copy(
                id = normalizeId(it.id),
                parentGoalId = normalizeOptionalId(it.parentGoalId),
                ownerKey = ownerKey
            )
        }
        val activities = sourceActivities.map {
            it.copy(id = normalizeId(it.id), goalId = normalizeId(it.goalId), ownerKey = ownerKey)
        }
        val scheduled = sourceScheduled.map {
            it.copy(
                id = normalizeId(it.id),
                activityId = normalizeId(it.activityId),
                linkedBlockBaseId = normalizeOptionalId(it.linkedBlockBaseId),
                ownerKey = ownerKey
            )
        }

        val sleepRecords = sourceSleepRecords.map {
            it.copy(
                id = normalizeId(it.id),
                ownerKey = ownerKey
            )
        }

        val writes = listOf(
            remote.upsertDayMetrics(uid, days),
            remote.upsertScheduleBlocks(uid, blocks),
            remote.upsertUpcomingActivities(uid, upcoming),
            remote.upsertGoals(uid, goals),
            remote.upsertGoalNodes(uid, nodes),
            remote.upsertGoalActivities(uid, activities),
            remote.upsertScheduledActivities(uid, scheduled),
            remote.upsertSettings(
                uid = uid,
                metrics = metrics,
                defaultGoalTreeSeeded = nodes.isNotEmpty(),
                defaultScheduleSeeded = blocks.isNotEmpty() || upcoming.isNotEmpty()
            )
        )
        val failedWrite = writes.firstOrNull { it.isFailure }
        if (failedWrite != null) {
            val error = failedWrite.exceptionOrNull()
                ?: IllegalStateException("A Firebase migration write failed without an exception.")
            Log.e(TAG, "Room-to-Firestore migration failed for UID=$uid; source data retained", error)
            reportError(error)
            return LocalMigrationResult.FAILED
        }

        sourceMetrics?.let { dao.upsertMetrics(it.copy(ownerKey = ownerKey)) }
        if (days.isNotEmpty()) dao.upsertDayMetricsList(days)
        if (blocks.isNotEmpty()) dao.insertScheduleBlocks(blocks)
        if (upcoming.isNotEmpty()) dao.insertUpcomingActivities(upcoming)
        if (goals.isNotEmpty()) dao.insertGoals(goals)
        if (nodes.isNotEmpty()) {
            goalDao.upsertGoalNodes(nodes)
            goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
        }
        if (activities.isNotEmpty()) goalDao.upsertGoalActivities(activities)
        if (scheduled.isNotEmpty()) goalDao.upsertScheduledActivities(scheduled)
        if (sleepRecords.isNotEmpty()) {
            sleepDao.upsertSleepRecords(sleepRecords)
            // Keep sleep isolated: enqueue/push without blocking core account migration if rules aren't deployed yet.
            pushSleepRecords(sleepRecords)
        }

        dao.upsertLocalAccount(localAccount.copy(cloudMigrationPending = false, cloudMigrationStarted = false))
        Log.i(TAG, "Room-to-Firestore migration completed for UID=$uid")
        return LocalMigrationResult.COMPLETED
    }

    fun startRealtimeListeners(
        scope: CoroutineScope,
        onGoalTreeMarkedSeeded: () -> Unit
    ) {
        stop()
        if (!hasRemote) return
        val uid = firebaseUid!!

        val jobs = mutableListOf<Job>()

        jobs += scope.launch {
            runCatching {
                remote.observeSettings(uid).collect { batch ->
                    val settings = batch.items.firstOrNull { it.id == "main" } ?: batch.items.firstOrNull()
                    if (settings != null) {
                        reconcileSettings(settings, onGoalTreeMarkedSeeded)
                    }
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        jobs += scope.launch {
            runCatching {
                remote.observeDayMetrics(uid, ownerKey).collect { batch ->
                    reconcileDayMetrics(batch)
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        jobs += scope.launch {
            runCatching {
                remote.observeScheduleBlocks(uid, ownerKey).collect { batch ->
                    reconcileScheduleBlocks(batch)
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        jobs += scope.launch {
            runCatching {
                remote.observeUpcomingActivities(uid, ownerKey).collect { batch ->
                    reconcileUpcomingActivities(batch)
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        jobs += scope.launch {
            runCatching {
                remote.observeGoals(uid, ownerKey).collect { batch ->
                    reconcileGoals(batch)
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        jobs += scope.launch {
            runCatching {
                remote.observeGoalNodes(uid, ownerKey).collect { batch ->
                    reconcileGoalNodes(batch, onGoalTreeMarkedSeeded)
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        jobs += scope.launch {
            runCatching {
                remote.observeGoalActivities(uid, ownerKey).collect { batch ->
                    reconcileGoalActivities(batch)
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        jobs += scope.launch {
            runCatching {
                remote.observeScheduledActivities(uid, ownerKey).collect { batch ->
                    reconcileScheduledActivities(batch)
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        jobs += scope.launch {
            runCatching {
                remote.observeSleepRecords(uid, ownerKey).collect { batch ->
                    reconcileSleepRecords(batch)
                }
            }.onFailure { if (it !is CancellationException) reportError(it) }
        }

        listenerJobs = jobs
    }

    private suspend fun applyRemoteBundleToLocal(
        bundle: RemoteWellnessInitialBundle,
        onGoalTreeMarkedSeeded: () -> Unit
    ) {
        val pendingByType = outboxCoordinator.getPendingIdsByType()
        bundle.settings?.let { settings ->
            reconcileSettings(settings, onGoalTreeMarkedSeeded, pendingByType[PendingSyncEntityType.SETTINGS].orEmpty())
        }
        reconcileDayMetrics(
            RemoteSnapshotBatch(bundle.dayMetrics, hasPendingWrites = false, isFromCache = bundle.isFromCache),
            pendingByType[PendingSyncEntityType.DAY_METRICS].orEmpty()
        )
        reconcileScheduleBlocks(
            RemoteSnapshotBatch(bundle.scheduleBlocks, hasPendingWrites = false, isFromCache = bundle.isFromCache),
            pendingByType[PendingSyncEntityType.SCHEDULE_BLOCK].orEmpty()
        )
        reconcileUpcomingActivities(
            RemoteSnapshotBatch(bundle.upcomingActivities, hasPendingWrites = false, isFromCache = bundle.isFromCache),
            pendingByType[PendingSyncEntityType.UPCOMING_ACTIVITY].orEmpty()
        )
        reconcileGoals(
            RemoteSnapshotBatch(bundle.goals, hasPendingWrites = false, isFromCache = bundle.isFromCache),
            pendingByType[PendingSyncEntityType.GOAL].orEmpty()
        )
        reconcileGoalNodes(
            RemoteSnapshotBatch(bundle.goalNodes, hasPendingWrites = false, isFromCache = bundle.isFromCache),
            onGoalTreeMarkedSeeded,
            pendingByType[PendingSyncEntityType.GOAL_NODE].orEmpty()
        )
        reconcileGoalActivities(
            RemoteSnapshotBatch(bundle.goalActivities, hasPendingWrites = false, isFromCache = bundle.isFromCache),
            pendingByType[PendingSyncEntityType.GOAL_ACTIVITY].orEmpty()
        )
        reconcileScheduledActivities(
            RemoteSnapshotBatch(bundle.scheduledActivities, hasPendingWrites = false, isFromCache = bundle.isFromCache),
            pendingByType[PendingSyncEntityType.SCHEDULED_ACTIVITY].orEmpty()
        )
        if (!bundle.sleepRecordsUnavailable) {
            reconcileSleepRecords(
                RemoteSnapshotBatch(bundle.sleepRecords, hasPendingWrites = false, isFromCache = bundle.isFromCache),
                pendingByType[PendingSyncEntityType.SLEEP_RECORD].orEmpty()
            )
        } else {
            Log.w(TAG, "Skipping remote sleepRecords reconciliation because collection was unavailable; local records retained.")
        }
    }

    private suspend fun reconcileSettings(
        settings: UserWellnessSettingsDoc,
        onGoalTreeMarkedSeeded: () -> Unit,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.SETTINGS].orEmpty()
        if ("main" !in pendingIds) {
            val current = dao.getMetricsOnce(ownerKey)
            val entity = (current ?: DailyMetricsEntity(
                id = 1,
                calories = 0,
                proteinGrams = 0,
                waterLiters = 0f,
                waterMaxLiters = settings.waterMaxLiters.toFloat(),
                caffeineCount = 0,
                caffeineMax = settings.caffeineMax,
                cigCount = 0,
                cigMax = settings.cigMax,
                streakDays = settings.streakDays,
                earnedUsd = settings.earnedUsd,
                bedtimeMins = settings.bedtimeMins,
                sleepTrackingStartMins = settings.sleepTrackingStartMins.coerceIn(0, 1439),
                sleepConfirmMins = settings.sleepConfirmMins.coerceIn(0, 1439),
                locationName = settings.locationName,
                activeQuickLogIdsCsv = "cig,caffeine,water",
                habitCountsCsv = "",
                weeklyHolidaysCsv = settings.weeklyHolidaysCsv,
                streakDailyRequirement = settings.streakDailyRequirement,
                ownerKey = ownerKey
            )).copy(
                streakDays = settings.streakDays,
                earnedUsd = settings.earnedUsd,
                bedtimeMins = settings.bedtimeMins,
                sleepTrackingStartMins = settings.sleepTrackingStartMins.coerceIn(0, 1439),
                sleepConfirmMins = settings.sleepConfirmMins.coerceIn(0, 1439),
                locationName = settings.locationName,
                weeklyHolidaysCsv = settings.weeklyHolidaysCsv,
                streakDailyRequirement = settings.streakDailyRequirement,
                waterMaxLiters = settings.waterMaxLiters.toFloat(),
                caffeineMax = settings.caffeineMax,
                cigMax = settings.cigMax,
                ownerKey = ownerKey
            )
            if (current != entity) {
                dao.upsertMetrics(entity)
            }
        }
        if (settings.defaultGoalTreeSeeded) {
            goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
            onGoalTreeMarkedSeeded()
        }
    }

    private suspend fun reconcileDayMetrics(
        batch: RemoteSnapshotBatch<DayMetricsEntity>,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.DAY_METRICS].orEmpty()
        val current = dao.getAllDayMetricsOnce(ownerKey)
        val currentByKey = current.associateBy { it.dateKey }
        val remoteByKey = batch.items.associateBy { it.dateKey }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentByKey.keys.filter {
                it !in remoteByKey.keys && !outboxCoordinator.isPendingId(it, pendingIds)
            }
            if (toDelete.isNotEmpty()) dao.deleteDayMetricsByDateKeys(ownerKey, toDelete)
        }
        val toUpsert = batch.items.filter { item ->
            !outboxCoordinator.isPendingId(item.dateKey, pendingIds) && currentByKey[item.dateKey] != item
        }
        if (toUpsert.isNotEmpty()) {
            dao.upsertDayMetricsList(toUpsert)
        }
    }

    private suspend fun reconcileScheduleBlocks(
        batch: RemoteSnapshotBatch<ScheduleBlockEntity>,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.SCHEDULE_BLOCK].orEmpty()
        val current = dao.getAllScheduleBlocksOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter {
                it !in remoteById.keys && !outboxCoordinator.isPendingId(it, pendingIds)
            }
            if (toDelete.isNotEmpty()) dao.deleteScheduleBlocksByIds(ownerKey, toDelete)
        }
        val toUpsert = batch.items.filter { item ->
            !outboxCoordinator.isPendingId(item.id, pendingIds) && currentById[item.id] != item
        }
        if (toUpsert.isNotEmpty()) {
            dao.insertScheduleBlocks(toUpsert)
        }
    }

    private suspend fun reconcileUpcomingActivities(
        batch: RemoteSnapshotBatch<UpcomingActivityEntity>,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.UPCOMING_ACTIVITY].orEmpty()
        val current = dao.getAllUpcomingActivitiesOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter {
                it !in remoteById.keys && !outboxCoordinator.isPendingId(it, pendingIds)
            }
            if (toDelete.isNotEmpty()) dao.deleteUpcomingActivitiesByIds(ownerKey, toDelete)
        }
        val toUpsert = batch.items.filter { item ->
            !outboxCoordinator.isPendingId(item.id, pendingIds) && currentById[item.id] != item
        }
        if (toUpsert.isNotEmpty()) {
            dao.insertUpcomingActivities(toUpsert)
        }
    }

    private suspend fun reconcileGoals(
        batch: RemoteSnapshotBatch<GoalEntity>,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.GOAL].orEmpty()
        val current = dao.getAllGoalsOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter {
                it !in remoteById.keys && !outboxCoordinator.isPendingId(it, pendingIds)
            }
            if (toDelete.isNotEmpty()) dao.deleteGoalsByIds(ownerKey, toDelete)
        }
        val toUpsert = batch.items.filter { item ->
            !outboxCoordinator.isPendingId(item.id, pendingIds) && currentById[item.id] != item
        }
        if (toUpsert.isNotEmpty()) {
            dao.insertGoals(toUpsert)
        }
    }

    private suspend fun reconcileGoalNodes(
        batch: RemoteSnapshotBatch<GoalNodeEntity>,
        onGoalTreeMarkedSeeded: () -> Unit,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.GOAL_NODE].orEmpty()
        val current = goalDao.getAllGoalNodesOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter {
                it !in remoteById.keys && !outboxCoordinator.isPendingId(it, pendingIds)
            }
            if (toDelete.isNotEmpty()) goalDao.deleteGoalNodesByIds(toDelete, ownerKey)
        }
        if (batch.items.isNotEmpty()) {
            val toUpsert = batch.items.filter { item ->
                !outboxCoordinator.isPendingId(item.id, pendingIds) && currentById[item.id] != item
            }
            if (toUpsert.isNotEmpty()) {
                goalDao.upsertGoalNodes(toUpsert)
            }
            goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
            onGoalTreeMarkedSeeded()
        }
    }

    private suspend fun reconcileGoalActivities(
        batch: RemoteSnapshotBatch<GoalActivityEntity>,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.GOAL_ACTIVITY].orEmpty()
        val current = goalDao.getAllGoalActivitiesOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter {
                it !in remoteById.keys && !outboxCoordinator.isPendingId(it, pendingIds)
            }
            if (toDelete.isNotEmpty()) goalDao.deleteGoalActivitiesByIds(toDelete, ownerKey)
        }
        val toUpsert = batch.items.filter { item ->
            !outboxCoordinator.isPendingId(item.id, pendingIds) && currentById[item.id] != item
        }
        if (toUpsert.isNotEmpty()) {
            goalDao.upsertGoalActivities(toUpsert)
        }
    }

    private suspend fun reconcileScheduledActivities(
        batch: RemoteSnapshotBatch<ScheduledActivityEntity>,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.SCHEDULED_ACTIVITY].orEmpty()
        val current = goalDao.getAllScheduledActivitiesOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter {
                it !in remoteById.keys && !outboxCoordinator.isPendingId(it, pendingIds)
            }
            if (toDelete.isNotEmpty()) goalDao.deleteScheduledActivitiesByIds(toDelete, ownerKey)
        }
        val pendingSlotKeys = current
            .filter { outboxCoordinator.isPendingId(it.id, pendingIds) }
            .map { Triple(it.activityId, it.date, it.startTime to it.endTime) }
            .toSet()
        val toUpsert = batch.items.filter { item ->
            !outboxCoordinator.isPendingId(item.id, pendingIds) &&
                Triple(item.activityId, item.date, item.startTime to item.endTime) !in pendingSlotKeys &&
                currentById[item.id] != item
        }
        if (toUpsert.isNotEmpty()) {
            goalDao.upsertScheduledActivities(toUpsert)
        }
    }

    private suspend fun reconcileSleepRecords(
        batch: RemoteSnapshotBatch<SleepRecordEntity>,
        pendingIdsOverride: Set<String>? = null
    ) {
        val pendingIds = pendingIdsOverride ?: outboxCoordinator.getPendingIdsByType()[PendingSyncEntityType.SLEEP_RECORD].orEmpty()
        val current = sleepDao.getAllSleepRecordsOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter {
                it !in remoteById.keys && !outboxCoordinator.isPendingId(it, pendingIds)
            }
            if (toDelete.isNotEmpty()) sleepDao.deleteSleepRecordsByIds(ownerKey, toDelete)
        }
        val toUpsert = batch.items.filter { item ->
            if (outboxCoordinator.isPendingId(item.id, pendingIds)) return@filter false
            val local = currentById[item.id]
            if (local == item) return@filter false
            // Never let a remote auto-estimate overwrite a local user-edited record
            if (local != null && local.isUserEdited && !item.isUserEdited) return@filter false
            true
        }
        if (toUpsert.isNotEmpty()) {
            sleepDao.upsertSleepRecords(toUpsert)
        }
    }

    suspend fun pushSettings(
        metrics: DailyMetricsEntity,
        defaultGoalTreeSeededOverride: Boolean? = null,
        defaultScheduleSeededOverride: Boolean? = null
    ) {
        if (!hasRemote) return
        val seeded = defaultGoalTreeSeededOverride ?: goalDao.hasSeededDefaultGoals(ownerKey)
        val scheduleSeeded = defaultScheduleSeededOverride ?: true
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.SETTINGS,
            entityIds = listOf("main"),
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertSettings(
                uid = uid,
                metrics = metrics,
                defaultGoalTreeSeeded = seeded,
                defaultScheduleSeeded = scheduleSeeded
            )
        }
    }

    suspend fun pushDayMetrics(entity: DayMetricsEntity) {
        pushDayMetricsList(listOf(entity))
    }

    suspend fun pushDayMetricsList(list: List<DayMetricsEntity>) {
        if (!hasRemote || list.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.DAY_METRICS,
            entityIds = list.map { it.dateKey },
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertDayMetrics(uid, list)
        }
    }

    suspend fun pushScheduleBlocks(blocks: List<ScheduleBlockEntity>) {
        if (!hasRemote || blocks.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.SCHEDULE_BLOCK,
            entityIds = blocks.map { it.id },
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertScheduleBlocks(uid, blocks)
        }
    }

    suspend fun deleteScheduleBlocks(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.SCHEDULE_BLOCK,
            entityIds = ids,
            operation = PendingSyncOperation.DELETE,
            onError = ::reportError
        ) { uid ->
            remote.deleteScheduleBlocks(uid, ids)
        }
    }

    suspend fun pushUpcomingActivities(activities: List<UpcomingActivityEntity>) {
        if (!hasRemote || activities.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.UPCOMING_ACTIVITY,
            entityIds = activities.map { it.id },
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertUpcomingActivities(uid, activities)
        }
    }

    suspend fun deleteUpcomingActivities(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.UPCOMING_ACTIVITY,
            entityIds = ids,
            operation = PendingSyncOperation.DELETE,
            onError = ::reportError
        ) { uid ->
            remote.deleteUpcomingActivities(uid, ids)
        }
    }

    suspend fun pushGoal(goal: GoalEntity) {
        pushGoals(listOf(goal))
    }

    suspend fun pushGoals(goals: List<GoalEntity>) {
        if (!hasRemote || goals.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.GOAL,
            entityIds = goals.map { it.id },
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertGoals(uid, goals)
        }
    }

    suspend fun pushGoalNodes(nodes: List<GoalNodeEntity>) {
        if (!hasRemote || nodes.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.GOAL_NODE,
            entityIds = nodes.map { it.id },
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertGoalNodes(uid, nodes)
        }
    }

    suspend fun deleteGoalNodes(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.GOAL_NODE,
            entityIds = ids,
            operation = PendingSyncOperation.DELETE,
            onError = ::reportError
        ) { uid ->
            remote.deleteGoalNodes(uid, ids)
        }
    }

    suspend fun pushGoalActivities(activities: List<GoalActivityEntity>) {
        if (!hasRemote || activities.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.GOAL_ACTIVITY,
            entityIds = activities.map { it.id },
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertGoalActivities(uid, activities)
        }
    }

    suspend fun pushScheduledActivities(scheduled: List<ScheduledActivityEntity>) {
        if (!hasRemote || scheduled.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.SCHEDULED_ACTIVITY,
            entityIds = scheduled.map { it.id },
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertScheduledActivities(uid, scheduled)
        }
    }

    suspend fun deleteScheduledActivities(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.SCHEDULED_ACTIVITY,
            entityIds = ids,
            operation = PendingSyncOperation.DELETE,
            onError = ::reportError
        ) { uid ->
            remote.deleteScheduledActivities(uid, ids)
        }
    }

    suspend fun pushSleepRecords(records: List<SleepRecordEntity>) {
        if (!hasRemote || records.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.SLEEP_RECORD,
            entityIds = records.map { it.id },
            operation = PendingSyncOperation.UPSERT,
            onError = ::reportError
        ) { uid ->
            remote.upsertSleepRecords(uid, records)
        }
    }

    suspend fun deleteSleepRecords(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        outboxCoordinator.recordAndAttemptPush(
            entityType = PendingSyncEntityType.SLEEP_RECORD,
            entityIds = ids,
            operation = PendingSyncOperation.DELETE,
            onError = ::reportError
        ) { uid ->
            remote.deleteSleepRecords(uid, ids)
        }
    }

    fun observeHasUnclaimedLegacyData(): Flow<Boolean> {
        if (ownerKey == "default" || firebaseUid.isNullOrBlank()) {
            return flowOf(false)
        }
        return combine(
            dao.observeLegacyMigrationState(),
            dao.observeAllScheduleBlocks("default"),
            dao.observeAllUpcomingActivities("default"),
            dao.observeMetrics("default"),
            goalDao.observeAllGoalActivities("default")
        ) { state, defaultBlocks, defaultUpcoming, defaultMetrics, defaultGoalActs ->
            val alreadyClaimed = state?.claimedByOwnerKey != null
            val dismissedSet = state?.dismissedByOwnerKeysCsv
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                .orEmpty()
            val hasDefaultRows = defaultBlocks.isNotEmpty() ||
                defaultUpcoming.isNotEmpty() ||
                defaultMetrics != null ||
                defaultGoalActs.isNotEmpty()
            !alreadyClaimed && ownerKey !in dismissedSet && hasDefaultRows
        }
    }

    /**
     * Explicit, ownership-verified migration of legacy unowned (`"default"`) local data
     * into the current user's isolated account & Cloud Firestore path. Never overwrites existing
     * cloud or local user data, aborts cleanly on remote failure before mutating local state, and
     * records the claim only after verification succeeds.
     */
    suspend fun importLegacyDefaultData(): Result<Unit> = importMutex.withLock {
        if (ownerKey == "default") {
            return@withLock Result.failure(IllegalStateException("Sign in to an account to import legacy data."))
        }
        if (remote.isEnabled) {
            val uid = firebaseUid
                ?: return@withLock Result.failure(IllegalStateException("Authenticated Firebase UID is required to import data."))
            if (ownerKey != "google:$uid") {
                return@withLock Result.failure(IllegalStateException("Account owner key mismatch; refusing cross-account import."))
            }
            val authCheck = remote.verifyAuthenticatedUid(uid)
            if (authCheck.isFailure) {
                return@withLock Result.failure(
                    authCheck.exceptionOrNull()
                        ?: IllegalStateException("Authenticated Firebase user does not match active account.")
                )
            }
        }

        val state = dao.getLegacyMigrationStateOnce()
        if (state?.claimedByOwnerKey != null && state.claimedByOwnerKey != ownerKey) {
            return@withLock Result.failure(IllegalStateException("Legacy local data was already claimed by another account."))
        }

        val legacyPrefix = "default::"
        fun cleanLegacyId(raw: String): String =
            FirestoreWellnessRepository.sanitizeFirestoreDocId(raw.removePrefix(legacyPrefix))

        fun cleanOptionalLegacyId(raw: String?): String? =
            FirestoreWellnessRepository.sanitizeOptionalFirestoreDocId(raw?.removePrefix(legacyPrefix))

        val legacyMetrics = dao.getMetricsOnce("default")?.copy(ownerKey = ownerKey)
        val legacyDays = dao.getAllDayMetricsOnce("default")
            .map { it.copy(ownerKey = ownerKey) }
            .distinctBy { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.dateKey) }
        val legacyBlocks = dao.getAllScheduleBlocksOnce("default")
            .map {
                it.copy(
                    id = cleanLegacyId(it.id),
                    activityId = cleanOptionalLegacyId(it.activityId),
                    goalId = cleanOptionalLegacyId(it.goalId),
                    scheduledActivityId = cleanOptionalLegacyId(it.scheduledActivityId),
                    ownerKey = ownerKey
                )
            }
            .distinctBy { it.id }
        val legacyUpcoming = dao.getAllUpcomingActivitiesOnce("default")
            .map {
                it.copy(
                    id = cleanLegacyId(it.id),
                    linkedBlockId = cleanOptionalLegacyId(it.linkedBlockId),
                    activityId = cleanOptionalLegacyId(it.activityId),
                    goalId = cleanOptionalLegacyId(it.goalId),
                    scheduledActivityId = cleanOptionalLegacyId(it.scheduledActivityId),
                    ownerKey = ownerKey
                )
            }
            .distinctBy { it.id }
        val legacyGoals = dao.getAllGoalsOnce("default")
            .map { it.copy(id = cleanLegacyId(it.id), ownerKey = ownerKey) }
            .distinctBy { it.id }
        val legacyGoalNodes = goalDao.getAllGoalNodesOnce("default")
            .map {
                it.copy(
                    id = cleanLegacyId(it.id),
                    parentGoalId = cleanOptionalLegacyId(it.parentGoalId),
                    ownerKey = ownerKey
                )
            }
            .distinctBy { it.id }
        val legacyGoalActs = goalDao.getAllGoalActivitiesOnce("default")
            .map {
                it.copy(
                    id = cleanLegacyId(it.id),
                    goalId = cleanLegacyId(it.goalId),
                    ownerKey = ownerKey
                )
            }
            .distinctBy { it.id }
        val legacyScheduled = goalDao.getAllScheduledActivitiesOnce("default")
            .map {
                it.copy(
                    id = cleanLegacyId(it.id),
                    activityId = cleanLegacyId(it.activityId),
                    linkedBlockBaseId = cleanOptionalLegacyId(it.linkedBlockBaseId),
                    ownerKey = ownerKey
                )
            }
            .distinctBy { it.id }

        if (hasRemote) {
            val uid = firebaseUid!!
            val bundle = remote.fetchInitialBundle(uid).getOrElse { err ->
                Log.e(TAG, "Legacy import aborted: failed to verify existing cloud data for uid=$uid", err)
                return@withLock Result.failure(err)
            }
            if (bundle.isFromCache) {
                val err = IllegalStateException(
                    "Unable to verify cloud data while offline. Existing data was preserved; reconnect and retry import."
                )
                Log.w(TAG, "Legacy import aborted for uid=$uid because initial fetch came from cache")
                return@withLock Result.failure(err)
            }

            val remoteDayKeys = bundle.dayMetrics
                .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.dateKey) }
                .toSet()
            val remoteBlockIds = bundle.scheduleBlocks
                .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                .toSet()
            val remoteUpcomingIds = bundle.upcomingActivities
                .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                .toSet()
            val remoteGoalIds = bundle.goals
                .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                .toSet()
            val remoteNodeIds = bundle.goalNodes
                .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                .toSet()
            val remoteActIds = bundle.goalActivities
                .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                .toSet()
            val remoteScheduledIds = bundle.scheduledActivities
                .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                .toSet()

            val daysToUpload = legacyDays.filter {
                FirestoreWellnessRepository.sanitizeFirestoreDocId(it.dateKey) !in remoteDayKeys
            }
            val blocksToUpload = legacyBlocks.filter { it.id !in remoteBlockIds }
            val upcomingToUpload = legacyUpcoming.filter { it.id !in remoteUpcomingIds }
            val goalsToUpload = legacyGoals.filter { it.id !in remoteGoalIds }
            val nodesToUpload = legacyGoalNodes.filter { it.id !in remoteNodeIds }
            val actsToUpload = legacyGoalActs.filter { it.id !in remoteActIds }
            val scheduledToUpload = legacyScheduled.filter { it.id !in remoteScheduledIds }

            if (daysToUpload.isNotEmpty()) {
                val res = remote.upsertDayMetrics(uid, daysToUpload)
                if (res.isFailure) return@withLock res
            }
            if (blocksToUpload.isNotEmpty()) {
                val res = remote.upsertScheduleBlocks(uid, blocksToUpload)
                if (res.isFailure) return@withLock res
            }
            if (upcomingToUpload.isNotEmpty()) {
                val res = remote.upsertUpcomingActivities(uid, upcomingToUpload)
                if (res.isFailure) return@withLock res
            }
            if (goalsToUpload.isNotEmpty()) {
                val res = remote.upsertGoals(uid, goalsToUpload)
                if (res.isFailure) return@withLock res
            }
            if (nodesToUpload.isNotEmpty()) {
                val res = remote.upsertGoalNodes(uid, nodesToUpload)
                if (res.isFailure) return@withLock res
            }
            if (actsToUpload.isNotEmpty()) {
                val res = remote.upsertGoalActivities(uid, actsToUpload)
                if (res.isFailure) return@withLock res
            }
            if (scheduledToUpload.isNotEmpty()) {
                val res = remote.upsertScheduledActivities(uid, scheduledToUpload)
                if (res.isFailure) return@withLock res
            }
            if (legacyMetrics != null && bundle.settings == null) {
                val res = remote.upsertSettings(
                    uid = uid,
                    metrics = legacyMetrics,
                    defaultGoalTreeSeeded = nodesToUpload.isNotEmpty() || bundle.goalNodes.isNotEmpty(),
                    defaultScheduleSeeded = blocksToUpload.isNotEmpty() || upcomingToUpload.isNotEmpty() || bundle.scheduleBlocks.isNotEmpty()
                )
                if (res.isFailure) return@withLock res
            }
        }

        val existingRoomMetrics = dao.getMetricsOnce(ownerKey)
        val existingRoomDayKeys = dao.getAllDayMetricsOnce(ownerKey).map { it.dateKey }.toSet()
        val existingRoomBlockIds = dao.getAllScheduleBlocksOnce(ownerKey).map { it.id }.toSet()
        val existingRoomUpcomingIds = dao.getAllUpcomingActivitiesOnce(ownerKey).map { it.id }.toSet()
        val existingRoomGoalIds = dao.getAllGoalsOnce(ownerKey).map { it.id }.toSet()
        val existingRoomNodeIds = goalDao.getAllGoalNodesOnce(ownerKey).map { it.id }.toSet()
        val existingRoomActIds = goalDao.getAllGoalActivitiesOnce(ownerKey).map { it.id }.toSet()
        val existingRoomScheduledIds = goalDao.getAllScheduledActivitiesOnce(ownerKey).map { it.id }.toSet()

        val daysToInsert = legacyDays.filter { it.dateKey !in existingRoomDayKeys }
        val blocksToInsert = legacyBlocks.filter { it.id !in existingRoomBlockIds }
        val upcomingToInsert = legacyUpcoming.filter { it.id !in existingRoomUpcomingIds }
        val goalsToInsert = legacyGoals.filter { it.id !in existingRoomGoalIds }
        val nodesToInsert = legacyGoalNodes.filter { it.id !in existingRoomNodeIds }
        val actsToInsert = legacyGoalActs.filter { it.id !in existingRoomActIds }
        val scheduledToInsert = legacyScheduled.filter { it.id !in existingRoomScheduledIds }

        if (legacyMetrics != null && existingRoomMetrics == null) dao.upsertMetrics(legacyMetrics)
        if (daysToInsert.isNotEmpty()) dao.upsertDayMetricsList(daysToInsert)
        if (blocksToInsert.isNotEmpty()) dao.insertScheduleBlocks(blocksToInsert)
        if (upcomingToInsert.isNotEmpty()) dao.insertUpcomingActivities(upcomingToInsert)
        if (goalsToInsert.isNotEmpty()) dao.insertGoals(goalsToInsert)
        if (nodesToInsert.isNotEmpty()) {
            goalDao.upsertGoalNodes(nodesToInsert)
            goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
        }
        if (actsToInsert.isNotEmpty()) goalDao.upsertGoalActivities(actsToInsert)
        if (scheduledToInsert.isNotEmpty()) goalDao.upsertScheduledActivities(scheduledToInsert)

        dao.upsertLegacyMigrationState(
            LegacyMigrationStateEntity(
                key = "legacy_default_claim",
                claimedByOwnerKey = ownerKey,
                dismissedByOwnerKeysCsv = state?.dismissedByOwnerKeysCsv.orEmpty(),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
        return@withLock Result.success(Unit)
    }

    suspend fun dismissLegacyDefaultDataForCurrentUser() {
        val current = dao.getLegacyMigrationStateOnce()
        val existingSet = current?.dismissedByOwnerKeysCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toMutableSet()
            ?: mutableSetOf()
        existingSet.add(ownerKey)
        dao.upsertLegacyMigrationState(
            LegacyMigrationStateEntity(
                key = "legacy_default_claim",
                claimedByOwnerKey = current?.claimedByOwnerKey,
                dismissedByOwnerKeysCsv = existingSet.joinToString(","),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    private fun reportError(err: Throwable) {
        if (err is CancellationException) return
        Log.e(TAG, "Firestore synchronization failed for uid=${firebaseUid ?: "none"}", err)
        onSyncError(err.localizedMessage ?: "Cloud sync error occurred.")
    }
}

package com.example.data.repository

import android.util.Log
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalActivityEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalNodeEntity
import com.example.data.local.GoalSeedStateEntity
import com.example.data.local.GoalTreeDao
import com.example.data.local.LegacyMigrationStateEntity
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val TAG = "WellnessCloudSync"

/**
 * Coordinates UID-isolated Cloud Firestore synchronization, initial server-first seeding checks,
 * real-time multi-device reconciliation into Room cache, and explicit ownership-verified migration
 * of legacy unowned (`ownerKey = "default"`) local data.
 */
internal class WellnessCloudSyncManager(
    private val dao: WellnessDao,
    private val goalDao: GoalTreeDao,
    private val ownerKey: String,
    private val firebaseUid: String?,
    private val remote: FirestoreWellnessDataSource,
    legacyLocalOwnerKey: String?,
    private val onSyncError: (String) -> Unit
) {
    private var listenerJobs: List<Job> = emptyList()
    private var pendingLegacyLocalOwnerKey: String? = legacyLocalOwnerKey
    private val hasRemote: Boolean
        get() = remote.isEnabled && !firebaseUid.isNullOrBlank()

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
                remote.upsertGoalNodes(uid, defaultNodes).onFailure { reportError(it) }
                val metrics = dao.getMetricsOnce(ownerKey) ?: defaultMetricsFactory().also { dao.upsertMetrics(it) }
                remote.upsertSettings(
                    uid = uid,
                    metrics = metrics,
                    defaultGoalTreeSeeded = true,
                    defaultScheduleSeeded = bundle.settings?.defaultScheduleSeeded ?: true
                ).onFailure { reportError(it) }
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
        val hadOwnedLocalData = existingMetrics != null ||
            existingDays.isNotEmpty() ||
            existingBlocks.isNotEmpty() ||
            existingUpcoming.isNotEmpty() ||
            existingNodes.isNotEmpty() ||
            existingGoalActs.isNotEmpty()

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

        remote.upsertGoals(uid, goalsToSave).onFailure { reportError(it) }
        remote.upsertDayMetrics(uid, dayMetricsToSave).onFailure { reportError(it) }
        if (blocksToSave.isNotEmpty()) {
            remote.upsertScheduleBlocks(uid, blocksToSave).onFailure { reportError(it) }
        }
        if (upcomingToSave.isNotEmpty()) {
            remote.upsertUpcomingActivities(uid, upcomingToSave).onFailure { reportError(it) }
        }
        if (nodesToSave.isNotEmpty()) {
            remote.upsertGoalNodes(uid, nodesToSave).onFailure { reportError(it) }
        }
        if (existingGoalActs.isNotEmpty()) {
            remote.upsertGoalActivities(uid, existingGoalActs).onFailure { reportError(it) }
        }
        if (existingScheduled.isNotEmpty()) {
            remote.upsertScheduledActivities(uid, existingScheduled).onFailure { reportError(it) }
        }
        remote.upsertSettings(
            uid = uid,
            metrics = metricsToSave,
            defaultGoalTreeSeeded = true,
            defaultScheduleSeeded = hadOwnedLocalData || blocksToSave.isNotEmpty()
        ).onFailure { reportError(it) }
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
        val hasSourceData = sourceMetrics != null ||
            sourceDays.isNotEmpty() ||
            sourceBlocks.isNotEmpty() ||
            sourceUpcoming.isNotEmpty() ||
            sourceGoals.isNotEmpty() ||
            sourceNodes.isNotEmpty() ||
            sourceActivities.isNotEmpty() ||
            sourceScheduled.isNotEmpty()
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
                        val current = dao.getMetricsOnce(ownerKey)
                        val updated = (current ?: DailyMetricsEntity(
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
                            locationName = settings.locationName,
                            weeklyHolidaysCsv = settings.weeklyHolidaysCsv,
                            streakDailyRequirement = settings.streakDailyRequirement,
                            waterMaxLiters = settings.waterMaxLiters.toFloat(),
                            caffeineMax = settings.caffeineMax,
                            cigMax = settings.cigMax,
                            ownerKey = ownerKey
                        )
                        if (current != updated) {
                            dao.upsertMetrics(updated)
                        }
                        if (settings.defaultGoalTreeSeeded) {
                            goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
                            onGoalTreeMarkedSeeded()
                        }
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

        listenerJobs = jobs
    }

    private suspend fun applyRemoteBundleToLocal(
        bundle: RemoteWellnessInitialBundle,
        onGoalTreeMarkedSeeded: () -> Unit
    ) {
        bundle.settings?.let { settings ->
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
                locationName = settings.locationName,
                weeklyHolidaysCsv = settings.weeklyHolidaysCsv,
                streakDailyRequirement = settings.streakDailyRequirement,
                waterMaxLiters = settings.waterMaxLiters.toFloat(),
                caffeineMax = settings.caffeineMax,
                cigMax = settings.cigMax,
                ownerKey = ownerKey
            )
            dao.upsertMetrics(entity)
            if (settings.defaultGoalTreeSeeded) {
                goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
                onGoalTreeMarkedSeeded()
            }
        }
        reconcileDayMetrics(RemoteSnapshotBatch(bundle.dayMetrics, hasPendingWrites = false, isFromCache = bundle.isFromCache))
        reconcileScheduleBlocks(RemoteSnapshotBatch(bundle.scheduleBlocks, hasPendingWrites = false, isFromCache = bundle.isFromCache))
        reconcileUpcomingActivities(RemoteSnapshotBatch(bundle.upcomingActivities, hasPendingWrites = false, isFromCache = bundle.isFromCache))
        reconcileGoals(RemoteSnapshotBatch(bundle.goals, hasPendingWrites = false, isFromCache = bundle.isFromCache))
        reconcileGoalNodes(RemoteSnapshotBatch(bundle.goalNodes, hasPendingWrites = false, isFromCache = bundle.isFromCache), onGoalTreeMarkedSeeded)
        reconcileGoalActivities(RemoteSnapshotBatch(bundle.goalActivities, hasPendingWrites = false, isFromCache = bundle.isFromCache))
        reconcileScheduledActivities(RemoteSnapshotBatch(bundle.scheduledActivities, hasPendingWrites = false, isFromCache = bundle.isFromCache))
    }

    private suspend fun reconcileDayMetrics(batch: RemoteSnapshotBatch<DayMetricsEntity>) {
        val current = dao.getAllDayMetricsOnce(ownerKey)
        val currentByKey = current.associateBy { it.dateKey }
        val remoteByKey = batch.items.associateBy { it.dateKey }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentByKey.keys.filter { it !in remoteByKey.keys }
            if (toDelete.isNotEmpty()) dao.deleteDayMetricsByDateKeys(ownerKey, toDelete)
        }
        if (batch.items.isNotEmpty() && currentByKey != remoteByKey) {
            dao.upsertDayMetricsList(batch.items)
        }
    }

    private suspend fun reconcileScheduleBlocks(batch: RemoteSnapshotBatch<ScheduleBlockEntity>) {
        val current = dao.getAllScheduleBlocksOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter { it !in remoteById.keys }
            if (toDelete.isNotEmpty()) dao.deleteScheduleBlocksByIds(ownerKey, toDelete)
        }
        if (batch.items.isNotEmpty() && currentById != remoteById) {
            dao.insertScheduleBlocks(batch.items)
        }
    }

    private suspend fun reconcileUpcomingActivities(batch: RemoteSnapshotBatch<UpcomingActivityEntity>) {
        val current = dao.getAllUpcomingActivitiesOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter { it !in remoteById.keys }
            if (toDelete.isNotEmpty()) dao.deleteUpcomingActivitiesByIds(ownerKey, toDelete)
        }
        if (batch.items.isNotEmpty() && currentById != remoteById) {
            dao.insertUpcomingActivities(batch.items)
        }
    }

    private suspend fun reconcileGoals(batch: RemoteSnapshotBatch<GoalEntity>) {
        val current = dao.getAllGoalsOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter { it !in remoteById.keys }
            if (toDelete.isNotEmpty()) dao.deleteGoalsByIds(ownerKey, toDelete)
        }
        if (batch.items.isNotEmpty() && currentById != remoteById) {
            dao.insertGoals(batch.items)
        }
    }

    private suspend fun reconcileGoalNodes(
        batch: RemoteSnapshotBatch<GoalNodeEntity>,
        onGoalTreeMarkedSeeded: () -> Unit
    ) {
        val current = goalDao.getAllGoalNodesOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter { it !in remoteById.keys }
            if (toDelete.isNotEmpty()) goalDao.deleteGoalNodesByIds(toDelete, ownerKey)
        }
        if (batch.items.isNotEmpty()) {
            if (currentById != remoteById) {
                goalDao.upsertGoalNodes(batch.items)
            }
            goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
            onGoalTreeMarkedSeeded()
        }
    }

    private suspend fun reconcileGoalActivities(batch: RemoteSnapshotBatch<GoalActivityEntity>) {
        val current = goalDao.getAllGoalActivitiesOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter { it !in remoteById.keys }
            if (toDelete.isNotEmpty()) goalDao.deleteGoalActivitiesByIds(toDelete, ownerKey)
        }
        if (batch.items.isNotEmpty() && currentById != remoteById) {
            goalDao.upsertGoalActivities(batch.items)
        }
    }

    private suspend fun reconcileScheduledActivities(batch: RemoteSnapshotBatch<ScheduledActivityEntity>) {
        val current = goalDao.getAllScheduledActivitiesOnce(ownerKey)
        val currentById = current.associateBy { it.id }
        val remoteById = batch.items.associateBy { it.id }
        if (!batch.hasPendingWrites && !batch.isFromCache) {
            val toDelete = currentById.keys.filter { it !in remoteById.keys }
            if (toDelete.isNotEmpty()) goalDao.deleteScheduledActivitiesByIds(toDelete, ownerKey)
        }
        if (batch.items.isNotEmpty() && currentById != remoteById) {
            goalDao.upsertScheduledActivities(batch.items)
        }
    }

    suspend fun pushSettings(metrics: DailyMetricsEntity) {
        if (!hasRemote) return
        val seeded = goalDao.hasSeededDefaultGoals(ownerKey)
        remote.upsertSettings(
            uid = firebaseUid!!,
            metrics = metrics,
            defaultGoalTreeSeeded = seeded,
            defaultScheduleSeeded = true
        ).onFailure { reportError(it) }
    }

    suspend fun pushDayMetrics(entity: DayMetricsEntity) {
        if (!hasRemote) return
        remote.upsertDayMetrics(firebaseUid!!, listOf(entity)).onFailure { reportError(it) }
    }

    suspend fun pushScheduleBlocks(blocks: List<ScheduleBlockEntity>) {
        if (!hasRemote || blocks.isEmpty()) return
        remote.upsertScheduleBlocks(firebaseUid!!, blocks).onFailure { reportError(it) }
    }

    suspend fun deleteScheduleBlocks(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        remote.deleteScheduleBlocks(firebaseUid!!, ids).onFailure { reportError(it) }
    }

    suspend fun pushUpcomingActivities(activities: List<UpcomingActivityEntity>) {
        if (!hasRemote || activities.isEmpty()) return
        remote.upsertUpcomingActivities(firebaseUid!!, activities).onFailure { reportError(it) }
    }

    suspend fun deleteUpcomingActivities(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        remote.deleteUpcomingActivities(firebaseUid!!, ids).onFailure { reportError(it) }
    }

    suspend fun pushGoal(goal: GoalEntity) {
        if (!hasRemote) return
        remote.upsertGoals(firebaseUid!!, listOf(goal)).onFailure { reportError(it) }
    }

    suspend fun pushGoalNodes(nodes: List<GoalNodeEntity>) {
        if (!hasRemote || nodes.isEmpty()) return
        remote.upsertGoalNodes(firebaseUid!!, nodes).onFailure { reportError(it) }
    }

    suspend fun deleteGoalNodes(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        remote.deleteGoalNodes(firebaseUid!!, ids).onFailure { reportError(it) }
    }

    suspend fun pushGoalActivities(activities: List<GoalActivityEntity>) {
        if (!hasRemote || activities.isEmpty()) return
        remote.upsertGoalActivities(firebaseUid!!, activities).onFailure { reportError(it) }
    }

    suspend fun pushScheduledActivities(scheduled: List<ScheduledActivityEntity>) {
        if (!hasRemote || scheduled.isEmpty()) return
        remote.upsertScheduledActivities(firebaseUid!!, scheduled).onFailure { reportError(it) }
    }

    suspend fun deleteScheduledActivities(ids: List<String>) {
        if (!hasRemote || ids.isEmpty()) return
        remote.deleteScheduledActivities(firebaseUid!!, ids).onFailure { reportError(it) }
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
     * into the current user's isolated account & Cloud Firestore path. Never deletes legacy rows
     * without safely preserving them, and marks the claim so another account cannot claim it again.
     */
    suspend fun importLegacyDefaultData(): Result<Unit> {
        if (ownerKey == "default") {
            return Result.failure(IllegalStateException("Sign in to an account to import legacy data."))
        }
        val state = dao.getLegacyMigrationStateOnce()
        if (state?.claimedByOwnerKey != null && state.claimedByOwnerKey != ownerKey) {
            return Result.failure(IllegalStateException("Legacy local data was already claimed by another account."))
        }

        val legacyMetrics = dao.getMetricsOnce("default")?.copy(ownerKey = ownerKey)
        val legacyDays = dao.getAllDayMetricsOnce("default").map { it.copy(ownerKey = ownerKey) }
        val legacyBlocks = dao.getAllScheduleBlocksOnce("default").map { it.copy(ownerKey = ownerKey) }
        val legacyUpcoming = dao.getAllUpcomingActivitiesOnce("default").map { it.copy(ownerKey = ownerKey) }
        val legacyGoals = dao.getAllGoalsOnce("default").map { it.copy(ownerKey = ownerKey) }
        val legacyPrefix = "default::"
        val legacyGoalNodes = goalDao.getAllGoalNodesOnce("default").map {
            it.copy(
                id = it.id.removePrefix(legacyPrefix),
                parentGoalId = it.parentGoalId?.removePrefix(legacyPrefix),
                ownerKey = ownerKey
            )
        }
        val legacyGoalActs = goalDao.getAllGoalActivitiesOnce("default").map {
            it.copy(
                id = it.id.removePrefix(legacyPrefix),
                goalId = it.goalId.removePrefix(legacyPrefix),
                ownerKey = ownerKey
            )
        }
        val legacyScheduled = goalDao.getAllScheduledActivitiesOnce("default").map {
            it.copy(
                id = it.id.removePrefix(legacyPrefix),
                activityId = it.activityId.removePrefix(legacyPrefix),
                ownerKey = ownerKey
            )
        }

        if (hasRemote) {
            val uid = firebaseUid!!
            if (legacyDays.isNotEmpty()) {
                val res = remote.upsertDayMetrics(uid, legacyDays)
                if (res.isFailure) return res
            }
            if (legacyBlocks.isNotEmpty()) {
                val res = remote.upsertScheduleBlocks(uid, legacyBlocks)
                if (res.isFailure) return res
            }
            if (legacyUpcoming.isNotEmpty()) {
                val res = remote.upsertUpcomingActivities(uid, legacyUpcoming)
                if (res.isFailure) return res
            }
            if (legacyGoals.isNotEmpty()) {
                val res = remote.upsertGoals(uid, legacyGoals)
                if (res.isFailure) return res
            }
            if (legacyGoalNodes.isNotEmpty()) {
                val res = remote.upsertGoalNodes(uid, legacyGoalNodes)
                if (res.isFailure) return res
            }
            if (legacyGoalActs.isNotEmpty()) {
                val res = remote.upsertGoalActivities(uid, legacyGoalActs)
                if (res.isFailure) return res
            }
            if (legacyScheduled.isNotEmpty()) {
                val res = remote.upsertScheduledActivities(uid, legacyScheduled)
                if (res.isFailure) return res
            }
            if (legacyMetrics != null) {
                val res = remote.upsertSettings(
                    uid = uid,
                    metrics = legacyMetrics,
                    defaultGoalTreeSeeded = true,
                    defaultScheduleSeeded = true
                )
                if (res.isFailure) return res
            }
        }

        if (legacyMetrics != null) dao.upsertMetrics(legacyMetrics)
        if (legacyDays.isNotEmpty()) dao.upsertDayMetricsList(legacyDays)
        if (legacyBlocks.isNotEmpty()) dao.insertScheduleBlocks(legacyBlocks)
        if (legacyUpcoming.isNotEmpty()) dao.insertUpcomingActivities(legacyUpcoming)
        if (legacyGoals.isNotEmpty()) dao.insertGoals(legacyGoals)
        if (legacyGoalNodes.isNotEmpty()) {
            goalDao.upsertGoalNodes(legacyGoalNodes)
            goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
        }
        if (legacyGoalActs.isNotEmpty()) goalDao.upsertGoalActivities(legacyGoalActs)
        if (legacyScheduled.isNotEmpty()) goalDao.upsertScheduledActivities(legacyScheduled)

        dao.upsertLegacyMigrationState(
            LegacyMigrationStateEntity(
                key = "legacy_default_claim",
                claimedByOwnerKey = ownerKey,
                dismissedByOwnerKeysCsv = state?.dismissedByOwnerKeysCsv.orEmpty(),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
        return Result.success(Unit)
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

package com.example.data.repository

import android.util.Log
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.GoalSeedStateEntity
import com.example.data.local.GoalTreeDao
import com.example.data.local.InMemorySleepRecordDao
import com.example.data.local.PendingSyncChangeEntity
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.PendingSyncOperation
import com.example.data.local.SleepRecordDao
import com.example.data.local.SyncOutboxDao
import com.example.data.local.WellnessDao
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout

private const val OUTBOX_TAG = "SyncOutbox"
private const val AUTO_PUSH_TIMEOUT_MS = 8_000L
private const val AUTO_PUSH_TRANSIENT_RETRY_DELAY_MS = 600L
private const val MANUAL_SYNC_TIMEOUT_MS = 12_000L

data class ManualSyncUiState(
    val pendingCount: Int = 0,
    val isSyncing: Boolean = false,
    val syncedSteps: Int = 0,
    val totalSteps: Int = 0,
    val justSyncedSuccess: Boolean = false,
    val errorMessage: String? = null,
    val requiresManualSync: Boolean = pendingCount > 0 || !errorMessage.isNullOrBlank()
) {
    val hasPendingChanges: Boolean
        get() = pendingCount > 0

    val isVisible: Boolean
        get() = isSyncing || justSyncedSuccess || !errorMessage.isNullOrBlank() || (requiresManualSync && pendingCount > 0)

    val progressFraction: Float
        get() = if (totalSteps <= 0) 0f else (syncedSteps.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
}

/**
 * Persists dirty upserts & deletion tombstones in Room, shields unsynced local changes from
 * cloud listener reconciliation, and executes idempotent dependency-ordered manual synchronization.
 */
internal class SyncOutboxCoordinator(
    private val dao: WellnessDao,
    private val goalDao: GoalTreeDao,
    private val syncOutboxDao: SyncOutboxDao,
    private val ownerKey: String,
    private val firebaseUid: String?,
    private val remote: FirestoreWellnessDataSource,
    private val sleepDao: SleepRecordDao = InMemorySleepRecordDao(),
    private val autoPushTimeoutMs: Long = AUTO_PUSH_TIMEOUT_MS,
    private val manualSyncTimeoutMs: Long = MANUAL_SYNC_TIMEOUT_MS
) {
    private data class ProgressSnapshot(
        val isSyncing: Boolean = false,
        val syncedSteps: Int = 0,
        val totalSteps: Int = 0,
        val justSyncedSuccess: Boolean = false,
        val errorMessage: String? = null
    )

    private val syncMutex = Mutex()
    private val progressFlow = MutableStateFlow(ProgressSnapshot())

    val hasRemote: Boolean
        get() = remote.isEnabled && !firebaseUid.isNullOrBlank()

    fun observeManualSyncUiState(): Flow<ManualSyncUiState> {
        if (!hasRemote) return flowOf(ManualSyncUiState())
        return combine(
            syncOutboxDao.observePendingChanges(ownerKey),
            progressFlow
        ) { pending, progress ->
            val hasFailedPending = pending.any { !it.lastError.isNullOrBlank() }
            val needsManualIntervention = hasFailedPending || !progress.errorMessage.isNullOrBlank()
            val visiblePendingCount = when {
                progress.isSyncing || needsManualIntervention -> pending.size
                else -> 0
            }
            ManualSyncUiState(
                pendingCount = visiblePendingCount,
                isSyncing = progress.isSyncing,
                syncedSteps = progress.syncedSteps,
                totalSteps = progress.totalSteps,
                justSyncedSuccess = progress.justSyncedSuccess,
                errorMessage = progress.errorMessage,
                requiresManualSync = needsManualIntervention
            )
        }
    }

    fun clearJustSyncedSuccess() {
        val current = progressFlow.value
        if (current.justSyncedSuccess) {
            progressFlow.value = current.copy(justSyncedSuccess = false)
        }
    }

    suspend fun getPendingIdsByType(): Map<String, Set<String>> {
        if (!hasRemote) return emptyMap()
        val entries = syncOutboxDao.getPendingChangesOnce(ownerKey)
        if (entries.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, MutableSet<String>>()
        entries.forEach { entry ->
            val set = out.getOrPut(entry.entityType) { LinkedHashSet() }
            set.add(entry.entityId)
            set.add(FirestoreWellnessRepository.sanitizeFirestoreDocId(entry.entityId))
        }
        return out
    }

    fun isPendingId(entityId: String, pendingIds: Set<String>): Boolean {
        if (pendingIds.isEmpty()) return false
        return entityId in pendingIds ||
            FirestoreWellnessRepository.sanitizeFirestoreDocId(entityId) in pendingIds
    }

    suspend fun hasPendingChanges(): Boolean {
        if (!hasRemote) return false
        return syncOutboxDao.getPendingChangesOnce(ownerKey).isNotEmpty()
    }

    /**
     * Durably records pending changes in Room immediately before any network write attempt,
     * so multi-table offline mutations are completely shielded even if the app stops mid-timeout.
     */
    suspend fun enqueuePendingChanges(
        entityType: String,
        entityIds: List<String>,
        operation: String
    ) {
        val distinctIds = entityIds.filter { it.isNotBlank() }.distinct()
        if (!hasRemote || distinctIds.isEmpty()) return
        val existingErrorsById = syncOutboxDao.getPendingChangesOnce(ownerKey)
            .asSequence()
            .filter { it.entityType == entityType && !it.lastError.isNullOrBlank() }
            .associate { it.entityId to it.lastError }
        val now = System.currentTimeMillis()
        syncOutboxDao.upsertPendingChanges(
            distinctIds.map { id ->
                PendingSyncChangeEntity(
                    ownerKey = ownerKey,
                    entityType = entityType,
                    entityId = id,
                    operation = operation,
                    updatedAtMillis = now,
                    // Preserve any prior failure so re-editing an offline item doesn't flicker the banner off.
                    lastError = existingErrorsById[id]
                )
            }
        )
    }

    suspend fun recordAndAttemptPush(
        entityType: String,
        entityIds: List<String>,
        operation: String,
        onError: (Throwable) -> Unit,
        remoteCall: suspend (String) -> Result<Unit>
    ): Boolean {
        val distinctIds = entityIds.filter { it.isNotBlank() }.distinct()
        if (!hasRemote || distinctIds.isEmpty()) return true
        val uid = firebaseUid!!

        enqueuePendingChanges(entityType, distinctIds, operation)

        return try {
            var res = withTimeout(autoPushTimeoutMs) {
                remoteCall(uid)
            }
            if (res.isFailure) {
                val firstErr = res.exceptionOrNull()
                if (firstErr != null && isTransientAutoRetryableError(firstErr)) {
                    delay(AUTO_PUSH_TRANSIENT_RETRY_DELAY_MS)
                    res = withTimeout(autoPushTimeoutMs) {
                        remoteCall(uid)
                    }
                }
            }
            if (res.isSuccess) {
                syncOutboxDao.deletePendingChangesForTypeAndIds(ownerKey, entityType, distinctIds)
                if (progressFlow.value.errorMessage != null &&
                    syncOutboxDao.getPendingChangesOnce(ownerKey).none { !it.lastError.isNullOrBlank() }
                ) {
                    progressFlow.value = progressFlow.value.copy(errorMessage = null)
                }
                true
            } else {
                val err = res.exceptionOrNull()
                    ?: IllegalStateException("Cloud synchronization failed.")
                syncOutboxDao.updatePendingErrorsForTypeAndIds(
                    ownerKey = ownerKey,
                    entityType = entityType,
                    entityIds = distinctIds,
                    error = mapReadableError(err)
                )
                onError(err)
                false
            }
        } catch (t: TimeoutCancellationException) {
            Log.w(OUTBOX_TAG, "Background cloud sync timed out for $entityType (${distinctIds.size}); queued for manual sync", t)
            syncOutboxDao.updatePendingErrorsForTypeAndIds(
                ownerKey = ownerKey,
                entityType = entityType,
                entityIds = distinctIds,
                error = "Connection timed out. Tap Sync Changes to retry."
            )
            false
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            syncOutboxDao.updatePendingErrorsForTypeAndIds(
                ownerKey = ownerKey,
                entityType = entityType,
                entityIds = distinctIds,
                error = mapReadableError(t)
            )
            onError(t)
            false
        }
    }

    private fun isTransientAutoRetryableError(t: Throwable): Boolean {
        val firestoreCode = generateSequence(t) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
            ?.code
        return firestoreCode == FirebaseFirestoreException.Code.ABORTED ||
            firestoreCode == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
            firestoreCode == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED
    }

    suspend fun syncPendingChangesNow(showUiProgress: Boolean = true): Result<Unit> {
        if (!hasRemote) {
            return Result.failure(IllegalStateException("Sign in with Google to synchronize with Firebase."))
        }
        if (!syncMutex.tryLock()) {
            return Result.success(Unit)
        }
        try {
            val uid = firebaseUid!!
            remote.verifyAuthenticatedUid(uid).getOrElse { err ->
                if (showUiProgress) {
                    val readable = mapReadableError(err)
                    progressFlow.value = ProgressSnapshot(
                        isSyncing = false,
                        errorMessage = readable
                    )
                }
                return Result.failure(err)
            }

            val pending = syncOutboxDao.getPendingChangesOnce(ownerKey)
            if (pending.isEmpty()) {
                if (showUiProgress || progressFlow.value.errorMessage != null) {
                    progressFlow.value = ProgressSnapshot(
                        isSyncing = false,
                        syncedSteps = 0,
                        totalSteps = 0,
                        justSyncedSuccess = false,
                        errorMessage = null
                    )
                }
                return Result.success(Unit)
            }

            val groupedSteps = buildOrderedStepList(pending)
            val totalSteps = groupedSteps.size + 1 // +1 for initial server verification step
            if (showUiProgress) {
                progressFlow.value = ProgressSnapshot(
                    isSyncing = true,
                    syncedSteps = 0,
                    totalSteps = totalSteps,
                    justSyncedSuccess = false,
                    errorMessage = null
                )
            }

            // 1. Fetch remote state first to verify live connectivity and avoid blind overwrites
            val bundle = try {
                withTimeout(manualSyncTimeoutMs) {
                    remote.fetchInitialBundle(uid)
                }.getOrElse { err ->
                    if (showUiProgress) {
                        val readable = mapReadableError(err)
                        progressFlow.value = ProgressSnapshot(isSyncing = false, errorMessage = readable)
                    }
                    return Result.failure(err)
                }
            } catch (t: TimeoutCancellationException) {
                val err = IllegalStateException("Sync timed out while checking Firebase. Check your connection and try again.", t)
                if (showUiProgress) {
                    progressFlow.value = ProgressSnapshot(isSyncing = false, errorMessage = err.message)
                }
                return Result.failure(err)
            }

            if (bundle.isFromCache) {
                val err = IllegalStateException("You're currently offline. Reconnect to sync changes with Firebase.")
                if (showUiProgress) {
                    progressFlow.value = ProgressSnapshot(isSyncing = false, errorMessage = err.message)
                }
                return Result.failure(err)
            }

            var completedSteps = 1
            if (showUiProgress) {
                progressFlow.value = progressFlow.value.copy(syncedSteps = completedSteps)
            }

            for (step in groupedSteps) {
                val stepRes = try {
                    executeSyncStep(uid, step, bundle)
                } catch (t: TimeoutCancellationException) {
                    Result.failure(
                        IllegalStateException("Connection timed out during sync. Tap Retry to continue.", t)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Result.failure(t)
                }

                if (stepRes.isFailure) {
                    val err = stepRes.exceptionOrNull()
                        ?: IllegalStateException("Synchronization failed.")
                    val readable = mapReadableError(err)
                    syncOutboxDao.updatePendingErrorsForTypeAndIds(
                        ownerKey = ownerKey,
                        entityType = step.entityType,
                        entityIds = step.entityIds,
                        error = readable
                    )
                    if (showUiProgress) {
                        progressFlow.value = ProgressSnapshot(
                            isSyncing = false,
                            syncedSteps = completedSteps,
                            totalSteps = totalSteps,
                            justSyncedSuccess = false,
                            errorMessage = readable
                        )
                    }
                    return Result.failure(err)
                }

                syncOutboxDao.deletePendingChangesForTypeAndIds(
                    ownerKey = ownerKey,
                    entityType = step.entityType,
                    entityIds = step.entityIds
                )
                completedSteps += 1
                if (showUiProgress) {
                    progressFlow.value = progressFlow.value.copy(
                        syncedSteps = completedSteps,
                        errorMessage = null
                    )
                }
            }

            if (bundle.goalNodes.isNotEmpty() || goalDao.getAllGoalNodesOnce(ownerKey).isNotEmpty()) {
                goalDao.markDefaultGoalsSeeded(GoalSeedStateEntity(ownerKey, System.currentTimeMillis()))
            }

            progressFlow.value = if (showUiProgress) {
                ProgressSnapshot(
                    isSyncing = false,
                    syncedSteps = totalSteps,
                    totalSteps = totalSteps,
                    justSyncedSuccess = true,
                    errorMessage = null
                )
            } else {
                ProgressSnapshot(
                    isSyncing = false,
                    syncedSteps = 0,
                    totalSteps = 0,
                    justSyncedSuccess = false,
                    errorMessage = null
                )
            }
            return Result.success(Unit)
        } finally {
            syncMutex.unlock()
        }
    }

    private data class OutboxSyncStep(
        val entityType: String,
        val operation: String,
        val entityIds: List<String>
    )

    private fun buildOrderedStepList(pending: List<PendingSyncChangeEntity>): List<OutboxSyncStep> {
        val grouped = pending.groupBy { it.entityType to it.operation }
        val order = listOf(
            PendingSyncEntityType.SETTINGS to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.GOAL_NODE to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.GOAL_ACTIVITY to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.GOAL to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.DAY_METRICS to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.SCHEDULE_BLOCK to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.UPCOMING_ACTIVITY to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.SCHEDULED_ACTIVITY to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.SLEEP_RECORD to PendingSyncOperation.UPSERT,
            PendingSyncEntityType.SLEEP_RECORD to PendingSyncOperation.DELETE,
            PendingSyncEntityType.SCHEDULED_ACTIVITY to PendingSyncOperation.DELETE,
            PendingSyncEntityType.UPCOMING_ACTIVITY to PendingSyncOperation.DELETE,
            PendingSyncEntityType.SCHEDULE_BLOCK to PendingSyncOperation.DELETE,
            PendingSyncEntityType.GOAL_NODE to PendingSyncOperation.DELETE
        )
        val steps = mutableListOf<OutboxSyncStep>()
        val handledKeys = mutableSetOf<Pair<String, String>>()
        order.forEach { key ->
            val items = grouped[key]
            if (!items.isNullOrEmpty()) {
                handledKeys += key
                steps += OutboxSyncStep(
                    entityType = key.first,
                    operation = key.second,
                    entityIds = items.map { it.entityId }.distinct()
                )
            }
        }
        grouped.forEach { (key, items) ->
            if (key !in handledKeys && items.isNotEmpty()) {
                steps += OutboxSyncStep(
                    entityType = key.first,
                    operation = key.second,
                    entityIds = items.map { it.entityId }.distinct()
                )
            }
        }
        return steps
    }

    private suspend fun executeRemoteWithTimeout(call: suspend () -> Result<Unit>): Result<Unit> =
        withTimeout(manualSyncTimeoutMs) { call() }

    private suspend fun executeSyncStep(
        uid: String,
        step: OutboxSyncStep,
        bundle: RemoteWellnessInitialBundle
    ): Result<Unit> {
        val idSet = step.entityIds.toSet()
        return when (step.entityType to step.operation) {
            PendingSyncEntityType.SETTINGS to PendingSyncOperation.UPSERT -> {
                val localMetrics = dao.getMetricsOnce(ownerKey) ?: return Result.success(Unit)
                val seeded = goalDao.hasSeededDefaultGoals(ownerKey)
                val scheduleSeeded = bundle.settings?.defaultScheduleSeeded
                    ?: (dao.countAllScheduleBlocks(ownerKey) > 0 || dao.countAllUpcomingActivities(ownerKey) > 0)
                val remoteSettings = bundle.settings
                val alreadyMatches = remoteSettings != null &&
                    remoteSettings.streakDays == localMetrics.streakDays &&
                    remoteSettings.earnedUsd == localMetrics.earnedUsd &&
                    remoteSettings.bedtimeMins == localMetrics.bedtimeMins &&
                    remoteSettings.sleepTrackingStartMins == localMetrics.sleepTrackingStartMins &&
                    remoteSettings.sleepConfirmMins == localMetrics.sleepConfirmMins &&
                    remoteSettings.locationName == localMetrics.locationName &&
                    remoteSettings.weeklyHolidaysCsv == localMetrics.weeklyHolidaysCsv &&
                    remoteSettings.streakDailyRequirement == localMetrics.streakDailyRequirement &&
                    remoteSettings.waterMaxLiters.toFloat() == localMetrics.waterMaxLiters &&
                    remoteSettings.caffeineMax == localMetrics.caffeineMax &&
                    remoteSettings.cigMax == localMetrics.cigMax &&
                    remoteSettings.defaultGoalTreeSeeded == seeded
                if (alreadyMatches) {
                    Result.success(Unit)
                } else {
                    executeRemoteWithTimeout {
                        remote.upsertSettings(
                            uid = uid,
                            metrics = localMetrics,
                            defaultGoalTreeSeeded = seeded,
                            defaultScheduleSeeded = scheduleSeeded
                        )
                    }
                }
            }

            PendingSyncEntityType.GOAL_NODE to PendingSyncOperation.UPSERT -> {
                val remoteById = bundle.goalNodes.associateBy {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id)
                }
                val toPush = goalDao.getAllGoalNodesOnce(ownerKey)
                    .filter { it.id in idSet }
                    .filter { local ->
                        val docId = FirestoreWellnessRepository.sanitizeFirestoreDocId(local.id)
                        remoteById[docId] != local
                    }
                if (toPush.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.upsertGoalNodes(uid, toPush) }
            }

            PendingSyncEntityType.GOAL_ACTIVITY to PendingSyncOperation.UPSERT -> {
                val remoteById = bundle.goalActivities.associateBy {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id)
                }
                val toPush = goalDao.getAllGoalActivitiesOnce(ownerKey)
                    .filter { it.id in idSet }
                    .filter { local ->
                        val docId = FirestoreWellnessRepository.sanitizeFirestoreDocId(local.id)
                        remoteById[docId] != local
                    }
                if (toPush.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.upsertGoalActivities(uid, toPush) }
            }

            PendingSyncEntityType.GOAL to PendingSyncOperation.UPSERT -> {
                val remoteById = bundle.goals.associateBy {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id)
                }
                val toPush = dao.getAllGoalsOnce(ownerKey)
                    .filter { it.id in idSet }
                    .filter { local ->
                        val docId = FirestoreWellnessRepository.sanitizeFirestoreDocId(local.id)
                        remoteById[docId] != local
                    }
                if (toPush.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.upsertGoals(uid, toPush) }
            }

            PendingSyncEntityType.DAY_METRICS to PendingSyncOperation.UPSERT -> {
                val remoteByKey = bundle.dayMetrics.associateBy {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it.dateKey)
                }
                val toPush = dao.getAllDayMetricsOnce(ownerKey)
                    .filter { it.dateKey in idSet }
                    .filter { local ->
                        val docId = FirestoreWellnessRepository.sanitizeFirestoreDocId(local.dateKey)
                        remoteByKey[docId] != local
                    }
                if (toPush.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.upsertDayMetrics(uid, toPush) }
            }

            PendingSyncEntityType.SCHEDULE_BLOCK to PendingSyncOperation.UPSERT -> {
                val remoteById = bundle.scheduleBlocks.associateBy {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id)
                }
                val toPush = dao.getAllScheduleBlocksOnce(ownerKey)
                    .filter { it.id in idSet }
                    .filter { local ->
                        val docId = FirestoreWellnessRepository.sanitizeFirestoreDocId(local.id)
                        remoteById[docId] != local
                    }
                if (toPush.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.upsertScheduleBlocks(uid, toPush) }
            }

            PendingSyncEntityType.UPCOMING_ACTIVITY to PendingSyncOperation.UPSERT -> {
                val remoteById = bundle.upcomingActivities.associateBy {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id)
                }
                val toPush = dao.getAllUpcomingActivitiesOnce(ownerKey)
                    .filter { it.id in idSet }
                    .filter { local ->
                        val docId = FirestoreWellnessRepository.sanitizeFirestoreDocId(local.id)
                        remoteById[docId] != local
                    }
                if (toPush.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.upsertUpcomingActivities(uid, toPush) }
            }

            PendingSyncEntityType.SCHEDULED_ACTIVITY to PendingSyncOperation.UPSERT -> {
                val remoteById = bundle.scheduledActivities.associateBy {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id)
                }
                val toPush = goalDao.getAllScheduledActivitiesOnce(ownerKey)
                    .filter { it.id in idSet }
                    .filter { local ->
                        val docId = FirestoreWellnessRepository.sanitizeFirestoreDocId(local.id)
                        remoteById[docId] != local
                    }
                if (toPush.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.upsertScheduledActivities(uid, toPush) }
            }

            PendingSyncEntityType.SCHEDULED_ACTIVITY to PendingSyncOperation.DELETE -> {
                val remoteDocIds = bundle.scheduledActivities
                    .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                    .toSet()
                val toDelete = step.entityIds.filter {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it) in remoteDocIds
                }
                if (toDelete.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.deleteScheduledActivities(uid, toDelete) }
            }

            PendingSyncEntityType.SLEEP_RECORD to PendingSyncOperation.UPSERT -> {
                val remoteById = bundle.sleepRecords.associateBy {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id)
                }
                val toPush = sleepDao.getAllSleepRecordsOnce(ownerKey)
                    .filter { it.id in idSet }
                    .filter { local ->
                        val docId = FirestoreWellnessRepository.sanitizeFirestoreDocId(local.id)
                        remoteById[docId] != local
                    }
                if (toPush.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.upsertSleepRecords(uid, toPush) }
            }

            PendingSyncEntityType.SLEEP_RECORD to PendingSyncOperation.DELETE -> {
                val remoteDocIds = bundle.sleepRecords
                    .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                    .toSet()
                val toDelete = step.entityIds.filter {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it) in remoteDocIds
                }
                if (toDelete.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.deleteSleepRecords(uid, toDelete) }
            }

            PendingSyncEntityType.UPCOMING_ACTIVITY to PendingSyncOperation.DELETE -> {
                val remoteDocIds = bundle.upcomingActivities
                    .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                    .toSet()
                val toDelete = step.entityIds.filter {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it) in remoteDocIds
                }
                if (toDelete.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.deleteUpcomingActivities(uid, toDelete) }
            }

            PendingSyncEntityType.SCHEDULE_BLOCK to PendingSyncOperation.DELETE -> {
                val remoteDocIds = bundle.scheduleBlocks
                    .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                    .toSet()
                val toDelete = step.entityIds.filter {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it) in remoteDocIds
                }
                if (toDelete.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.deleteScheduleBlocks(uid, toDelete) }
            }

            PendingSyncEntityType.GOAL_NODE to PendingSyncOperation.DELETE -> {
                val remoteDocIds = bundle.goalNodes
                    .map { FirestoreWellnessRepository.sanitizeFirestoreDocId(it.id) }
                    .toSet()
                val toDelete = step.entityIds.filter {
                    FirestoreWellnessRepository.sanitizeFirestoreDocId(it) in remoteDocIds
                }
                if (toDelete.isEmpty()) Result.success(Unit) else executeRemoteWithTimeout { remote.deleteGoalNodes(uid, toDelete) }
            }

            else -> Result.success(Unit)
        }
    }

    private fun mapReadableError(t: Throwable): String {
        val firestoreCode = generateSequence(t) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
            ?.code
        val hasNetworkCause = generateSequence(t) { it.cause }
            .any { it is FirebaseNetworkException }
        return when {
            firestoreCode == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Permission denied while syncing. Please verify your signed-in Google account."
            firestoreCode == FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Sign-in expired. Please sign in again to sync."
            firestoreCode == FirebaseFirestoreException.Code.UNAVAILABLE || hasNetworkCause ->
                "Unable to reach Firebase. Check your internet connection and retry."
            else -> t.localizedMessage?.takeIf { it.isNotBlank() }?.take(120)
                ?: "Sync failed. Check your connection and tap Retry."
        }
    }
}

package com.example.data.repository

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalActivityEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalNodeEntity
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.SleepRecordEntity
import com.example.data.local.UpcomingActivityEntity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

@Keep
@IgnoreExtraProperties
data class UserWellnessSettingsDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val streakDays: Int = 0,
    val earnedUsd: Double = 12.50,
    val bedtimeMins: Int = 1440,
    val sleepTrackingStartMins: Int = 1320,
    val sleepConfirmMins: Int = 180,
    val locationName: String = "Tehran, IR",
    val weeklyHolidaysCsv: String = "FRIDAY",
    val streakDailyRequirement: Int = 3,
    val waterMaxLiters: Double = 2.5,
    val caffeineMax: Int = 4,
    val cigMax: Int = 5,
    val defaultGoalTreeSeeded: Boolean = false,
    val defaultScheduleSeeded: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DayMetricsDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val calories: Int = 0,
    val proteinGrams: Int = 0,
    val waterLiters: Double = 0.0,
    val waterMaxLiters: Double = 2.5,
    val caffeineCount: Int = 0,
    val caffeineMax: Int = 4,
    val cigCount: Int = 0,
    val cigMax: Int = 5,
    val activeQuickLogIdsCsv: String = "cig,caffeine,water",
    val habitCountsCsv: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScheduleBlockDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val periodName: String = "AM",
    val startTime: String = "08:00",
    val endTime: String = "09:00",
    val label: String = "",
    val fillHex: Long = 0xFF8ABCE2L,
    val iconKey: String = "book",
    val completed: Boolean = false,
    val sortOrder: Int = 0,
    val executionStatus: String = "SCHEDULED",
    val focusStartedAtMillis: Long? = null,
    val focusElapsedMs: Long = 0L,
    val focusPaused: Boolean = false,
    val startPromptSent: Boolean = false,
    val endPromptSent: Boolean = false,
    val manualFocus: Boolean = false,
    val activityId: String? = null,
    val goalId: String? = null,
    val scheduledActivityId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UpcomingActivityDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val title: String = "",
    val durationLabel: String = "1h",
    val progressFraction: Double = 0.2,
    val fillHex: Long = 0xFF8ABCE2L,
    val iconKey: String = "book",
    val completed: Boolean = false,
    val linkedBlockId: String? = null,
    val sortOrder: Int = 0,
    val activityId: String? = null,
    val goalId: String? = null,
    val scheduledActivityId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GoalItemDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val percent: Int = 0,
    val fillHex: Long = 0xFFE5BC63L,
    val iconKey: String = "music",
    val sortOrder: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GoalNodeDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val parentGoalId: String? = null,
    val level: Int = 1,
    val fillHex: Long = 0xFF5C8CE8L,
    val iconKey: String = "book",
    val sortOrder: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GoalActivityDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val goalId: String = "",
    val description: String = "",
    val status: String = "NOT_STARTED",
    val fillHex: Long = 0xFF5C8CE8L,
    val iconKey: String = "book",
    val defaultDurationMins: Int = 30,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScheduledActivityDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val activityId: String = "",
    val date: String = "",
    val startTime: String = "09:00",
    val endTime: String = "10:00",
    val linkedBlockBaseId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SleepRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val bedtimeEpochMs: Long = 0L,
    val wakeEpochMs: Long = 0L,
    val durationMinutes: Int = 0,
    val source: String = "SCREEN_INACTIVITY_FALLBACK",
    val confidence: String = "MEDIUM",
    val detectedAlarmEpochMs: Long? = null,
    val userEdited: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class RemoteSnapshotBatch<T>(
    val items: List<T>,
    val hasPendingWrites: Boolean,
    val isFromCache: Boolean
)

data class RemoteWellnessInitialBundle(
    val settings: UserWellnessSettingsDoc?,
    val dayMetrics: List<DayMetricsEntity>,
    val scheduleBlocks: List<ScheduleBlockEntity>,
    val upcomingActivities: List<UpcomingActivityEntity>,
    val goals: List<GoalEntity>,
    val goalNodes: List<GoalNodeEntity>,
    val goalActivities: List<GoalActivityEntity>,
    val scheduledActivities: List<ScheduledActivityEntity>,
    val isFromCache: Boolean,
    val sleepRecords: List<SleepRecordEntity> = emptyList(),
    val sleepRecordsUnavailable: Boolean = false
) {
    val hasAnyRemoteData: Boolean
        get() = settings != null ||
            dayMetrics.isNotEmpty() ||
            scheduleBlocks.isNotEmpty() ||
            upcomingActivities.isNotEmpty() ||
            goals.isNotEmpty() ||
            goalNodes.isNotEmpty() ||
            goalActivities.isNotEmpty() ||
            scheduledActivities.isNotEmpty() ||
            sleepRecords.isNotEmpty()
}

interface FirestoreWellnessDataSource {
    val isEnabled: Boolean
    fun verifyAuthenticatedUid(expectedUid: String): Result<String>
    suspend fun fetchInitialBundle(uid: String): Result<RemoteWellnessInitialBundle>

    fun observeSettings(uid: String): Flow<RemoteSnapshotBatch<UserWellnessSettingsDoc>>
    fun observeDayMetrics(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<DayMetricsEntity>>
    fun observeScheduleBlocks(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduleBlockEntity>>
    fun observeUpcomingActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<UpcomingActivityEntity>>
    fun observeGoals(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalEntity>>
    fun observeGoalNodes(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalNodeEntity>>
    fun observeGoalActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalActivityEntity>>
    fun observeScheduledActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduledActivityEntity>>
    fun observeSleepRecords(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<SleepRecordEntity>> = emptyFlow()

    suspend fun upsertSettings(
        uid: String,
        metrics: DailyMetricsEntity,
        defaultGoalTreeSeeded: Boolean,
        defaultScheduleSeeded: Boolean
    ): Result<Unit>

    suspend fun upsertDayMetrics(uid: String, list: List<DayMetricsEntity>): Result<Unit>
    suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit>
    suspend fun deleteScheduleBlocks(uid: String, blockIds: List<String>): Result<Unit>
    suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit>
    suspend fun deleteUpcomingActivities(uid: String, ids: List<String>): Result<Unit>
    suspend fun upsertGoals(uid: String, goals: List<GoalEntity>): Result<Unit>
    suspend fun upsertGoalNodes(uid: String, nodes: List<GoalNodeEntity>): Result<Unit>
    suspend fun deleteGoalNodes(uid: String, ids: List<String>): Result<Unit>
    suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit>
    suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit>
    suspend fun deleteScheduledActivities(uid: String, ids: List<String>): Result<Unit>
    suspend fun upsertSleepRecords(uid: String, records: List<SleepRecordEntity>): Result<Unit> = Result.success(Unit)
    suspend fun deleteSleepRecords(uid: String, ids: List<String>): Result<Unit> = Result.success(Unit)
}

object NoOpFirestoreWellnessDataSource : FirestoreWellnessDataSource {
    override val isEnabled: Boolean = false
    override fun verifyAuthenticatedUid(expectedUid: String): Result<String> = Result.success(expectedUid)
    override suspend fun fetchInitialBundle(uid: String): Result<RemoteWellnessInitialBundle> =
        Result.success(
            RemoteWellnessInitialBundle(
                settings = null,
                dayMetrics = emptyList(),
                scheduleBlocks = emptyList(),
                upcomingActivities = emptyList(),
                goals = emptyList(),
                goalNodes = emptyList(),
                goalActivities = emptyList(),
                scheduledActivities = emptyList(),
                isFromCache = false
            )
        )

    override fun observeSettings(uid: String): Flow<RemoteSnapshotBatch<UserWellnessSettingsDoc>> = emptyFlow()
    override fun observeDayMetrics(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<DayMetricsEntity>> = emptyFlow()
    override fun observeScheduleBlocks(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduleBlockEntity>> = emptyFlow()
    override fun observeUpcomingActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<UpcomingActivityEntity>> = emptyFlow()
    override fun observeGoals(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalEntity>> = emptyFlow()
    override fun observeGoalNodes(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalNodeEntity>> = emptyFlow()
    override fun observeGoalActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalActivityEntity>> = emptyFlow()
    override fun observeScheduledActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduledActivityEntity>> = emptyFlow()

    override suspend fun upsertSettings(
        uid: String,
        metrics: DailyMetricsEntity,
        defaultGoalTreeSeeded: Boolean,
        defaultScheduleSeeded: Boolean
    ): Result<Unit> = Result.success(Unit)

    override suspend fun upsertDayMetrics(uid: String, list: List<DayMetricsEntity>): Result<Unit> = Result.success(Unit)
    override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> = Result.success(Unit)
    override suspend fun deleteScheduleBlocks(uid: String, blockIds: List<String>): Result<Unit> = Result.success(Unit)
    override suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit> = Result.success(Unit)
    override suspend fun deleteUpcomingActivities(uid: String, ids: List<String>): Result<Unit> = Result.success(Unit)
    override suspend fun upsertGoals(uid: String, goals: List<GoalEntity>): Result<Unit> = Result.success(Unit)
    override suspend fun upsertGoalNodes(uid: String, nodes: List<GoalNodeEntity>): Result<Unit> = Result.success(Unit)
    override suspend fun deleteGoalNodes(uid: String, ids: List<String>): Result<Unit> = Result.success(Unit)
    override suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit> = Result.success(Unit)
    override suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit> = Result.success(Unit)
    override suspend fun deleteScheduledActivities(uid: String, ids: List<String>): Result<Unit> = Result.success(Unit)
}

class FirestoreWellnessRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : FirestoreWellnessDataSource {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    override val isEnabled: Boolean = true

    // Tracks known existing document IDs per (uid, collectionName) so updates preserve immutable createdAt
    private val knownExistingIds = ConcurrentHashMap<String, MutableSet<String>>()

    private fun knownSet(uid: String, collection: String): MutableSet<String> =
        knownExistingIds.computeIfAbsent("$uid/$collection") { ConcurrentHashMap.newKeySet() }

    override fun verifyAuthenticatedUid(expectedUid: String): Result<String> = runCatching {
        requireActiveUid(expectedUid)
    }

    private fun requireActiveUid(expectedUid: String): String {
        val current = auth.currentUser?.uid
            ?: throw IllegalStateException("Google authentication is required to access Firestore.")
        check(current == expectedUid) {
            "Signed-in Firebase UID changed; refusing cross-account Firestore access."
        }
        return current
    }

    private fun userRoot(uid: String): DocumentReference =
        db.collection("users").document(uid)

    private fun subCol(uid: String, name: String): CollectionReference =
        userRoot(uid).collection(name)

    override suspend fun fetchInitialBundle(uid: String): Result<RemoteWellnessInitialBundle> {
        val path = "users/$uid"
        return try {
            requireActiveUid(uid)
            val ownerKey = "google:$uid"
            val settingsSnap = subCol(uid, COL_SETTINGS).get().await()
            val daySnap = subCol(uid, COL_DAY_METRICS).get().await()
            val blocksSnap = subCol(uid, COL_SCHEDULE_BLOCKS).get().await()
            val upcomingSnap = subCol(uid, COL_UPCOMING_ACTIVITIES).get().await()
            val goalsSnap = subCol(uid, COL_GOALS).get().await()
            val goalNodesSnap = subCol(uid, COL_GOAL_NODES).get().await()
            val goalActsSnap = subCol(uid, COL_GOAL_ACTIVITIES).get().await()
            val scheduledSnap = subCol(uid, COL_SCHEDULED_ACTIVITIES).get().await()
            var sleepRecordsUnavailable = false
            val sleepSnap = try {
                subCol(uid, COL_SLEEP_RECORDS).get().await()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                sleepRecordsUnavailable = true
                handleFirestoreError(e, OperationType.GET, "$path/$COL_SLEEP_RECORDS")
                null
            }

            recordKnownIds(uid, COL_SETTINGS, settingsSnap)
            recordKnownIds(uid, COL_DAY_METRICS, daySnap)
            recordKnownIds(uid, COL_SCHEDULE_BLOCKS, blocksSnap)
            recordKnownIds(uid, COL_UPCOMING_ACTIVITIES, upcomingSnap)
            recordKnownIds(uid, COL_GOALS, goalsSnap)
            recordKnownIds(uid, COL_GOAL_NODES, goalNodesSnap)
            recordKnownIds(uid, COL_GOAL_ACTIVITIES, goalActsSnap)
            recordKnownIds(uid, COL_SCHEDULED_ACTIVITIES, scheduledSnap)
            if (sleepSnap != null) {
                recordKnownIds(uid, COL_SLEEP_RECORDS, sleepSnap)
            }

            val settingsDoc = settingsSnap.documents.firstOrNull { it.id == "main" }
                ?.toObject(UserWellnessSettingsDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: settingsSnap.documents.firstOrNull()
                    ?.toObject(UserWellnessSettingsDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val isCached = listOfNotNull(
                settingsSnap,
                daySnap,
                blocksSnap,
                upcomingSnap,
                goalsSnap,
                goalNodesSnap,
                goalActsSnap,
                scheduledSnap,
                sleepSnap
            ).any { it.metadata.isFromCache }

            android.util.Log.i(
                "FirestoreWellness",
                "Initial fetch for uid=$uid: settings=${settingsSnap.size()}, dayMetrics=${daySnap.size()}, " +
                    "scheduleBlocks=${blocksSnap.size()}, upcomingActivities=${upcomingSnap.size()}, " +
                    "goals=${goalsSnap.size()}, goalNodes=${goalNodesSnap.size()}, " +
                    "goalActivities=${goalActsSnap.size()}, scheduledActivities=${scheduledSnap.size()}, " +
                    "sleepRecords=${sleepSnap?.size() ?: "unavailable"}, fromCache=$isCached"
            )

            Result.success(
                RemoteWellnessInitialBundle(
                    settings = settingsDoc,
                    dayMetrics = daySnap.documents.mapNotNull { it.toDayMetricsEntity(ownerKey) },
                    scheduleBlocks = blocksSnap.documents.mapNotNull { it.toScheduleBlockEntity(ownerKey) },
                    upcomingActivities = upcomingSnap.documents.mapNotNull { it.toUpcomingActivityEntity(ownerKey) },
                    goals = goalsSnap.documents.mapNotNull { it.toGoalEntity(ownerKey) },
                    goalNodes = goalNodesSnap.documents.mapNotNull { it.toGoalNodeEntity(ownerKey) },
                    goalActivities = goalActsSnap.documents.mapNotNull { it.toGoalActivityEntity(ownerKey) },
                    scheduledActivities = scheduledSnap.documents.mapNotNull { it.toScheduledActivityEntity(ownerKey) },
                    isFromCache = isCached,
                    sleepRecords = sleepSnap?.documents?.mapNotNull { it.toSleepRecordEntity(ownerKey) }.orEmpty(),
                    sleepRecordsUnavailable = sleepRecordsUnavailable
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    private fun recordKnownIds(uid: String, col: String, snap: QuerySnapshot) {
        val set = knownSet(uid, col)
        set.clear()
        snap.documents.forEach { set.add(it.id) }
    }

    private inline fun <T : Any> observeSubcollection(
        uid: String,
        collectionName: String,
        crossinline mapper: (DocumentSnapshot) -> T?
    ): Flow<RemoteSnapshotBatch<T>> = flow {
        val activeUid = requireActiveUid(uid)
        val path = "users/$activeUid/$collectionName"
        emitAll(
            subCol(activeUid, collectionName)
                .snapshots()
                .map { snapshot ->
                    recordKnownIds(activeUid, collectionName, snapshot)
                    RemoteSnapshotBatch(
                        items = snapshot.documents.mapNotNull(mapper),
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                        isFromCache = snapshot.metadata.isFromCache
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == activeUid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeSettings(uid: String): Flow<RemoteSnapshotBatch<UserWellnessSettingsDoc>> =
        observeSubcollection(uid, COL_SETTINGS) { doc ->
            doc.toObject(UserWellnessSettingsDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    override fun observeDayMetrics(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<DayMetricsEntity>> =
        observeSubcollection(uid, COL_DAY_METRICS) { it.toDayMetricsEntity(ownerKey) }

    override fun observeScheduleBlocks(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduleBlockEntity>> =
        observeSubcollection(uid, COL_SCHEDULE_BLOCKS) { it.toScheduleBlockEntity(ownerKey) }

    override fun observeUpcomingActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<UpcomingActivityEntity>> =
        observeSubcollection(uid, COL_UPCOMING_ACTIVITIES) { it.toUpcomingActivityEntity(ownerKey) }

    override fun observeGoals(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalEntity>> =
        observeSubcollection(uid, COL_GOALS) { it.toGoalEntity(ownerKey) }

    override fun observeGoalNodes(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalNodeEntity>> =
        observeSubcollection(uid, COL_GOAL_NODES) { it.toGoalNodeEntity(ownerKey) }

    override fun observeGoalActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalActivityEntity>> =
        observeSubcollection(uid, COL_GOAL_ACTIVITIES) { it.toGoalActivityEntity(ownerKey) }

    override fun observeScheduledActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduledActivityEntity>> =
        observeSubcollection(uid, COL_SCHEDULED_ACTIVITIES) { it.toScheduledActivityEntity(ownerKey) }

    override fun observeSleepRecords(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<SleepRecordEntity>> =
        observeSubcollection(uid, COL_SLEEP_RECORDS) { it.toSleepRecordEntity(ownerKey) }

    override suspend fun upsertSettings(
        uid: String,
        metrics: DailyMetricsEntity,
        defaultGoalTreeSeeded: Boolean,
        defaultScheduleSeeded: Boolean
    ): Result<Unit> {
        val mutableFields = mutableMapOf<String, Any?>(
            "streakDays" to metrics.streakDays.coerceIn(0, 100_000),
            "earnedUsd" to (metrics.earnedUsd.takeIf { it.isFinite() }?.coerceIn(0.0, 10_000_000.0) ?: 0.0),
            "bedtimeMins" to metrics.bedtimeMins.coerceIn(0, 1440),
            "sleepTrackingStartMins" to metrics.sleepTrackingStartMins.coerceIn(0, 1439),
            "sleepConfirmMins" to metrics.sleepConfirmMins.coerceIn(0, 1439),
            "locationName" to metrics.locationName.ifBlank { "Tehran, IR" }.take(120),
            "weeklyHolidaysCsv" to metrics.weeklyHolidaysCsv.take(120),
            "streakDailyRequirement" to metrics.streakDailyRequirement.coerceIn(1, 12),
            "waterMaxLiters" to (metrics.waterMaxLiters.toDouble().takeIf { it.isFinite() }?.coerceIn(0.5, 25.0) ?: 2.5),
            "caffeineMax" to metrics.caffeineMax.coerceIn(1, 50),
            "cigMax" to metrics.cigMax.coerceIn(1, 100),
            "defaultGoalTreeSeeded" to defaultGoalTreeSeeded,
            "defaultScheduleSeeded" to defaultScheduleSeeded
        )
        return upsertSingleDoc(uid, COL_SETTINGS, "main", mutableFields)
    }

    override suspend fun upsertDayMetrics(uid: String, list: List<DayMetricsEntity>): Result<Unit> {
        if (list.isEmpty()) return Result.success(Unit)
        val entries = list.map { entity ->
            val docId = sanitizeFirestoreDocId(normalizeDateKey(entity.dateKey))
            val fields = mutableMapOf<String, Any?>(
                "dateKey" to docId,
                "calories" to entity.calories.coerceIn(0, 100_000),
                "proteinGrams" to entity.proteinGrams.coerceIn(0, 10_000),
                "waterLiters" to (entity.waterLiters.toDouble().takeIf { it.isFinite() }?.coerceIn(0.0, 25.0) ?: 0.0),
                "waterMaxLiters" to (entity.waterMaxLiters.toDouble().takeIf { it.isFinite() }?.coerceIn(0.5, 25.0) ?: 2.5),
                "caffeineCount" to entity.caffeineCount.coerceIn(0, 50),
                "caffeineMax" to entity.caffeineMax.coerceIn(1, 50),
                "cigCount" to entity.cigCount.coerceIn(0, 100),
                "cigMax" to entity.cigMax.coerceIn(1, 100),
                "activeQuickLogIdsCsv" to entity.activeQuickLogIdsCsv.take(120),
                "habitCountsCsv" to entity.habitCountsCsv.take(500)
            )
            docId to fields
        }
        return upsertBatchDocs(uid, COL_DAY_METRICS, entries)
    }

    override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> {
        if (blocks.isEmpty()) return Result.success(Unit)
        val entries = blocks.map { b ->
            val docId = sanitizeFirestoreDocId(b.id)
            val fields = mutableMapOf<String, Any?>(
                "dateKey" to normalizeDateKey(b.dateKey),
                "periodName" to normalizePeriodName(b.periodName),
                "startTime" to normalizeTimeString(b.startTime, "08:00"),
                "endTime" to normalizeTimeString(b.endTime, "09:00"),
                "label" to b.label.ifBlank { "Activity" }.take(140),
                "fillHex" to normalizeFillHex(b.fillHex),
                "iconKey" to b.iconKey.ifBlank { "book" }.take(120),
                "completed" to b.isCompleted,
                "sortOrder" to b.sortOrder.coerceIn(0, 10_000),
                "executionStatus" to normalizeExecutionStatus(b.executionStatus, b.isCompleted),
                "focusStartedAtMillis" to b.focusStartedAtMillis?.coerceAtLeast(0L),
                "focusElapsedMs" to b.focusElapsedMs.coerceAtLeast(0L),
                "focusPaused" to b.isFocusPaused,
                "startPromptSent" to b.startPromptSent,
                "endPromptSent" to b.endPromptSent,
                "manualFocus" to b.isManualFocus,
                "activityId" to sanitizeOptionalFirestoreDocId(b.activityId),
                "goalId" to sanitizeOptionalFirestoreDocId(b.goalId),
                "scheduledActivityId" to sanitizeOptionalFirestoreDocId(b.scheduledActivityId)
            )
            docId to fields
        }
        return upsertBatchDocs(uid, COL_SCHEDULE_BLOCKS, entries)
    }

    override suspend fun deleteScheduleBlocks(uid: String, blockIds: List<String>): Result<Unit> =
        deleteBatchDocs(uid, COL_SCHEDULE_BLOCKS, blockIds.map(::sanitizeFirestoreDocId))

    override suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit> {
        if (activities.isEmpty()) return Result.success(Unit)
        val entries = activities.map { a ->
            val docId = sanitizeFirestoreDocId(a.id)
            val fields = mutableMapOf<String, Any?>(
                "dateKey" to normalizeDateKey(a.dateKey),
                "title" to a.title.ifBlank { "Activity" }.take(160),
                "durationLabel" to a.durationLabel.ifBlank { "30m" }.take(40),
                "progressFraction" to (a.progressFraction.toDouble().takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0),
                "fillHex" to normalizeFillHex(a.fillHex),
                "iconKey" to a.iconKey.ifBlank { "book" }.take(120),
                "completed" to a.isCompleted,
                "linkedBlockId" to sanitizeOptionalFirestoreDocId(a.linkedBlockId),
                "sortOrder" to a.sortOrder.coerceIn(0, 10_000),
                "activityId" to sanitizeOptionalFirestoreDocId(a.activityId),
                "goalId" to sanitizeOptionalFirestoreDocId(a.goalId),
                "scheduledActivityId" to sanitizeOptionalFirestoreDocId(a.scheduledActivityId)
            )
            docId to fields
        }
        return upsertBatchDocs(uid, COL_UPCOMING_ACTIVITIES, entries)
    }

    override suspend fun deleteUpcomingActivities(uid: String, ids: List<String>): Result<Unit> =
        deleteBatchDocs(uid, COL_UPCOMING_ACTIVITIES, ids.map(::sanitizeFirestoreDocId))

    override suspend fun upsertGoals(uid: String, goals: List<GoalEntity>): Result<Unit> {
        if (goals.isEmpty()) return Result.success(Unit)
        val entries = goals.map { g ->
            val docId = sanitizeFirestoreDocId(g.id)
            val fields = mutableMapOf<String, Any?>(
                "title" to g.title.ifBlank { "Goal" }.take(80),
                "percent" to g.percent.coerceIn(0, 100),
                "fillHex" to normalizeFillHex(g.fillHex),
                "iconKey" to g.iconKey.ifBlank { "music" }.take(120),
                "sortOrder" to g.sortOrder.coerceIn(0, 1000)
            )
            docId to fields
        }
        return upsertBatchDocs(uid, COL_GOALS, entries)
    }

    override suspend fun upsertGoalNodes(uid: String, nodes: List<GoalNodeEntity>): Result<Unit> {
        if (nodes.isEmpty()) return Result.success(Unit)
        val entries = nodes.map { n ->
            val docId = sanitizeFirestoreDocId(n.id)
            val fields = mutableMapOf<String, Any?>(
                "title" to n.title.ifBlank { "Goal" }.take(80),
                "parentGoalId" to sanitizeOptionalFirestoreDocId(n.parentGoalId),
                "level" to n.level.coerceIn(1, 5),
                "fillHex" to normalizeFillHex(n.fillHex),
                "iconKey" to n.iconKey.ifBlank { "book" }.take(120),
                "sortOrder" to n.sortOrder.coerceIn(0, 1000)
            )
            docId to fields
        }
        return upsertBatchDocs(uid, COL_GOAL_NODES, entries)
    }

    override suspend fun deleteGoalNodes(uid: String, ids: List<String>): Result<Unit> =
        deleteBatchDocs(uid, COL_GOAL_NODES, ids.map(::sanitizeFirestoreDocId))

    override suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit> {
        if (activities.isEmpty()) return Result.success(Unit)
        val entries = activities.map { a ->
            val docId = sanitizeFirestoreDocId(a.id)
            val fields = mutableMapOf<String, Any?>(
                "title" to a.title.ifBlank { "Activity" }.take(120),
                "goalId" to sanitizeFirestoreDocId(a.goalId),
                "description" to a.description.take(500),
                "status" to normalizeGoalActivityStatus(a.status),
                "fillHex" to normalizeFillHex(a.fillHex),
                "iconKey" to a.iconKey.ifBlank { "book" }.take(120),
                "defaultDurationMins" to a.defaultDurationMins.coerceIn(1, 1435),
                "archived" to a.isArchived,
                "sortOrder" to a.sortOrder.coerceIn(0, 10_000)
            )
            docId to fields
        }
        return upsertBatchDocs(uid, COL_GOAL_ACTIVITIES, entries)
    }

    override suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit> {
        if (scheduled.isEmpty()) return Result.success(Unit)
        val entries = scheduled.map { s ->
            val docId = sanitizeFirestoreDocId(s.id)
            val fields = mutableMapOf<String, Any?>(
                "activityId" to sanitizeFirestoreDocId(s.activityId),
                "date" to normalizeDateKey(s.date),
                "startTime" to normalizeTimeString(s.startTime, "09:00"),
                "endTime" to normalizeTimeString(s.endTime, "10:00"),
                "linkedBlockBaseId" to sanitizeOptionalFirestoreDocId(s.linkedBlockBaseId)
            )
            docId to fields
        }
        return upsertBatchDocs(uid, COL_SCHEDULED_ACTIVITIES, entries)
    }

    override suspend fun deleteScheduledActivities(uid: String, ids: List<String>): Result<Unit> =
        deleteBatchDocs(uid, COL_SCHEDULED_ACTIVITIES, ids.map(::sanitizeFirestoreDocId))

    override suspend fun upsertSleepRecords(uid: String, records: List<SleepRecordEntity>): Result<Unit> {
        if (records.isEmpty()) return Result.success(Unit)
        val entries = records.map { r ->
            val docId = sanitizeFirestoreDocId(r.id)
            val safeBedtime = r.bedtimeEpochMs.coerceAtLeast(0L)
            val safeWake = r.wakeEpochMs.coerceAtLeast(safeBedtime)
            val fields = mutableMapOf<String, Any?>(
                "dateKey" to normalizeDateKey(r.dateKey),
                "bedtimeEpochMs" to safeBedtime,
                "wakeEpochMs" to safeWake,
                "durationMinutes" to r.durationMinutes.coerceIn(0, 1440),
                "source" to normalizeSleepSource(r.source),
                "confidence" to normalizeSleepConfidence(r.confidence),
                "detectedAlarmEpochMs" to r.detectedAlarmEpochMs?.coerceAtLeast(0L),
                "userEdited" to r.isUserEdited,
                "updatedAtEpochMs" to r.updatedAtEpochMs.coerceAtLeast(0L)
            )
            docId to fields
        }
        return upsertBatchDocs(uid, COL_SLEEP_RECORDS, entries)
    }

    override suspend fun deleteSleepRecords(uid: String, ids: List<String>): Result<Unit> =
        deleteBatchDocs(uid, COL_SLEEP_RECORDS, ids.map(::sanitizeFirestoreDocId))

    private suspend fun upsertSingleDoc(
        uid: String,
        collection: String,
        docId: String,
        mutableFields: Map<String, Any?>
    ): Result<Unit> {
        val path = "users/$uid/$collection/$docId"
        var currentOp = OperationType.WRITE
        return try {
            requireActiveUid(uid)
            val docRef = subCol(uid, collection).document(docId)
            val known = knownSet(uid, collection)
            val nonNullMutable = mutableFields.filterValues { it != null } + ("updatedAt" to FieldValue.serverTimestamp())
            if (docId in known) {
                try {
                    currentOp = OperationType.UPDATE
                    docRef.update(nonNullMutable).await()
                    return Result.success(Unit)
                } catch (e: FirebaseFirestoreException) {
                    if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e
                    known.remove(docId)
                }
            }
            currentOp = OperationType.GET
            val existsOnServer = docRef.get().await().exists()
            if (existsOnServer) {
                known.add(docId)
                currentOp = OperationType.UPDATE
                docRef.update(nonNullMutable).await()
            } else {
                val createPayload = mutableFields.filterValues { it != null } + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                currentOp = OperationType.CREATE
                docRef.set(createPayload).await()
                known.add(docId)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, currentOp, path)
            Result.failure(e)
        }
    }

    private suspend fun upsertBatchDocs(
        uid: String,
        collection: String,
        entries: List<Pair<String, Map<String, Any?>>>
    ): Result<Unit> {
        val path = "users/$uid/$collection"
        return try {
            requireActiveUid(uid)
            val known = knownSet(uid, collection)
            entries.chunked(350).forEach { chunk ->
                try {
                    val batch = db.batch()
                    chunk.forEach { (docId, mutableFields) ->
                        val docRef = subCol(uid, collection).document(docId)
                        if (docId in known) {
                            val updatePayload = buildUpdatePayload(mutableFields)
                            batch.update(docRef, updatePayload)
                        } else {
                            val createPayload = mutableFields.filterValues { it != null } + mapOf(
                                "userId" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            batch.set(docRef, createPayload)
                        }
                    }
                    batch.commit().await()
                    chunk.forEach { (docId, _) -> known.add(docId) }
                } catch (e: FirebaseFirestoreException) {
                    if (e.code != FirebaseFirestoreException.Code.NOT_FOUND &&
                        e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED
                    ) {
                        throw e
                    }
                    // Fallback per-doc check so exact failing docId & OperationType are logged cleanly
                    chunk.forEach { (docId, mutableFields) ->
                        known.remove(docId)
                        val single = upsertSingleDocSafe(uid, collection, docId, mutableFields)
                        if (single.isFailure) return single
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun upsertSingleDocSafe(
        uid: String,
        collection: String,
        docId: String,
        mutableFields: Map<String, Any?>
    ): Result<Unit> {
        val path = "users/$uid/$collection/$docId"
        var currentOp = OperationType.GET
        return try {
            requireActiveUid(uid)
            val docRef = subCol(uid, collection).document(docId)
            val known = knownSet(uid, collection)
            val snap = docRef.get().await()
            if (snap.exists()) {
                known.add(docId)
                currentOp = OperationType.UPDATE
                docRef.update(buildUpdatePayload(mutableFields)).await()
            } else {
                val createPayload = mutableFields.filterValues { it != null } + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                currentOp = OperationType.CREATE
                docRef.set(createPayload).await()
                known.add(docId)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, currentOp, path)
            Result.failure(e)
        }
    }

    private fun buildUpdatePayload(mutableFields: Map<String, Any?>): Map<String, Any> {
        val out = LinkedHashMap<String, Any>(mutableFields.size + 1)
        for ((k, v) in mutableFields) {
            if (v != null) {
                out[k] = v
            } else {
                out[k] = FieldValue.delete()
            }
        }
        out["updatedAt"] = FieldValue.serverTimestamp()
        return out
    }

    private suspend fun deleteBatchDocs(
        uid: String,
        collection: String,
        docIds: List<String>
    ): Result<Unit> {
        val distinct = docIds.distinct()
        if (distinct.isEmpty()) return Result.success(Unit)
        val path = "users/$uid/$collection"
        return try {
            requireActiveUid(uid)
            val known = knownSet(uid, collection)
            distinct.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { docId ->
                    batch.delete(subCol(uid, collection).document(docId))
                }
                batch.commit().await()
                known.removeAll(chunk.toSet())
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun DocumentSnapshot.toDayMetricsEntity(ownerKey: String): DayMetricsEntity? {
        val doc = toObject(DayMetricsDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        val dk = doc.dateKey.ifBlank { id }
        return DayMetricsEntity(
            dateKey = dk,
            calories = doc.calories,
            proteinGrams = doc.proteinGrams,
            waterLiters = doc.waterLiters.toFloat(),
            waterMaxLiters = doc.waterMaxLiters.toFloat(),
            caffeineCount = doc.caffeineCount,
            caffeineMax = doc.caffeineMax,
            cigCount = doc.cigCount,
            cigMax = doc.cigMax,
            activeQuickLogIdsCsv = doc.activeQuickLogIdsCsv,
            habitCountsCsv = doc.habitCountsCsv,
            ownerKey = ownerKey
        )
    }

    private fun DocumentSnapshot.toScheduleBlockEntity(ownerKey: String): ScheduleBlockEntity? {
        val doc = toObject(ScheduleBlockDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        return ScheduleBlockEntity(
            id = doc.id.ifBlank { id },
            dateKey = doc.dateKey,
            periodName = doc.periodName,
            startTime = doc.startTime,
            endTime = doc.endTime,
            label = doc.label,
            fillHex = doc.fillHex,
            iconKey = doc.iconKey,
            isCompleted = doc.completed,
            sortOrder = doc.sortOrder,
            executionStatus = doc.executionStatus,
            focusStartedAtMillis = doc.focusStartedAtMillis,
            focusElapsedMs = doc.focusElapsedMs,
            isFocusPaused = doc.focusPaused,
            startPromptSent = doc.startPromptSent,
            endPromptSent = doc.endPromptSent,
            isManualFocus = doc.manualFocus,
            activityId = doc.activityId,
            goalId = doc.goalId,
            scheduledActivityId = doc.scheduledActivityId,
            ownerKey = ownerKey
        )
    }

    private fun DocumentSnapshot.toUpcomingActivityEntity(ownerKey: String): UpcomingActivityEntity? {
        val doc = toObject(UpcomingActivityDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        return UpcomingActivityEntity(
            id = doc.id.ifBlank { id },
            dateKey = doc.dateKey,
            title = doc.title,
            durationLabel = doc.durationLabel,
            progressFraction = doc.progressFraction.toFloat(),
            fillHex = doc.fillHex,
            iconKey = doc.iconKey,
            isCompleted = doc.completed,
            linkedBlockId = doc.linkedBlockId,
            sortOrder = doc.sortOrder,
            activityId = doc.activityId,
            goalId = doc.goalId,
            scheduledActivityId = doc.scheduledActivityId,
            ownerKey = ownerKey
        )
    }

    private fun DocumentSnapshot.toGoalEntity(ownerKey: String): GoalEntity? {
        val doc = toObject(GoalItemDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        return GoalEntity(
            id = doc.id.ifBlank { id },
            title = doc.title,
            percent = doc.percent,
            fillHex = doc.fillHex,
            iconKey = doc.iconKey,
            sortOrder = doc.sortOrder,
            ownerKey = ownerKey
        )
    }

    private fun DocumentSnapshot.toGoalNodeEntity(ownerKey: String): GoalNodeEntity? {
        val doc = toObject(GoalNodeDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        return GoalNodeEntity(
            id = doc.id.ifBlank { id },
            title = doc.title,
            parentGoalId = doc.parentGoalId,
            level = doc.level,
            fillHex = doc.fillHex,
            iconKey = doc.iconKey,
            sortOrder = doc.sortOrder,
            ownerKey = ownerKey
        )
    }

    private fun DocumentSnapshot.toGoalActivityEntity(ownerKey: String): GoalActivityEntity? {
        val doc = toObject(GoalActivityDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        return GoalActivityEntity(
            id = doc.id.ifBlank { id },
            title = doc.title,
            goalId = doc.goalId,
            description = doc.description,
            status = doc.status,
            fillHex = doc.fillHex,
            iconKey = doc.iconKey,
            defaultDurationMins = doc.defaultDurationMins,
            isArchived = doc.archived,
            sortOrder = doc.sortOrder,
            ownerKey = ownerKey
        )
    }

    private fun DocumentSnapshot.toScheduledActivityEntity(ownerKey: String): ScheduledActivityEntity? {
        val doc = toObject(ScheduledActivityDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        return ScheduledActivityEntity(
            id = doc.id.ifBlank { id },
            activityId = doc.activityId,
            date = doc.date,
            startTime = doc.startTime,
            endTime = doc.endTime,
            linkedBlockBaseId = doc.linkedBlockBaseId,
            ownerKey = ownerKey
        )
    }

    private fun DocumentSnapshot.toSleepRecordEntity(ownerKey: String): SleepRecordEntity? {
        val doc = toObject(SleepRecordDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null
        val docId = doc.id.ifBlank { id }
        return SleepRecordEntity(
            id = docId,
            dateKey = doc.dateKey,
            bedtimeEpochMs = doc.bedtimeEpochMs,
            wakeEpochMs = doc.wakeEpochMs,
            durationMinutes = doc.durationMinutes,
            source = doc.source,
            confidence = doc.confidence,
            detectedAlarmEpochMs = doc.detectedAlarmEpochMs,
            isUserEdited = doc.userEdited,
            updatedAtEpochMs = doc.updatedAtEpochMs,
            ownerKey = ownerKey
        )
    }

    companion object {
        const val COL_SETTINGS = "settings"
        const val COL_DAY_METRICS = "dayMetrics"
        const val COL_SCHEDULE_BLOCKS = "scheduleBlocks"
        const val COL_UPCOMING_ACTIVITIES = "upcomingActivities"
        const val COL_GOALS = "goals"
        const val COL_GOAL_NODES = "goalNodes"
        const val COL_GOAL_ACTIVITIES = "goalActivities"
        const val COL_SCHEDULED_ACTIVITIES = "scheduledActivities"
        const val COL_SLEEP_RECORDS = "sleepRecords"

        private val VALID_ID_REGEX = Regex("[^a-zA-Z0-9_\\-]")
        private val VALID_EXECUTION_STATUSES = setOf("SCHEDULED", "IN_PROGRESS", "COMPLETED", "MISSED")
        private val VALID_GOAL_ACTIVITY_STATUSES = setOf("ACTIVE", "NOT_STARTED", "IN_PROGRESS", "COMPLETED")
        private val VALID_SLEEP_SOURCES = setOf(
            "ALARM_AND_INTERACTION",
            "SCREEN_INACTIVITY_FALLBACK",
            "MISSED_ALARM_FALLBACK",
            "POST_REBOOT_ESTIMATE",
            "USER_EDITED"
        )
        private val VALID_SLEEP_CONFIDENCES = setOf("HIGH", "MEDIUM", "LOW")

        /**
         * Ensures every Firestore document ID matches security rules `^[a-zA-Z0-9_\-]+$` (1..128 chars).
         */
        fun sanitizeFirestoreDocId(raw: String): String {
            val withoutOwnerPrefix = raw.substringAfter("::", raw)
            val cleaned = withoutOwnerPrefix.replace(VALID_ID_REGEX, "_")
            return cleaned.take(128).ifEmpty { "doc_${System.nanoTime()}" }
        }

        fun sanitizeOptionalFirestoreDocId(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val withoutOwnerPrefix = raw.substringAfter("::", raw).trim()
            if (withoutOwnerPrefix.isEmpty()) return null
            return sanitizeFirestoreDocId(withoutOwnerPrefix)
        }

        fun normalizeDateKey(raw: String, fallback: String = "2026-01-01"): String {
            val trimmed = raw.trim().take(20)
            return if (trimmed.length >= 8) trimmed else fallback
        }

        fun normalizeTimeString(raw: String, fallback: String): String {
            val trimmed = raw.trim().take(8)
            return if (trimmed.length >= 4) trimmed else fallback
        }

        fun normalizePeriodName(raw: String): String =
            if (raw.trim().equals("PM", ignoreCase = true)) "PM" else "AM"

        fun normalizeFillHex(raw: Long): Long =
            if (raw >= 0L) raw else (raw and 0xFFFFFFFFL)

        fun normalizeExecutionStatus(raw: String, isCompleted: Boolean): String {
            val upper = raw.trim().uppercase()
            if (upper in VALID_EXECUTION_STATUSES) return upper
            return if (isCompleted) "COMPLETED" else "SCHEDULED"
        }

        fun normalizeGoalActivityStatus(raw: String): String {
            val upper = raw.trim().uppercase()
            return if (upper in VALID_GOAL_ACTIVITY_STATUSES) upper else "ACTIVE"
        }

        fun normalizeSleepSource(raw: String): String {
            val upper = raw.trim().uppercase()
            return if (upper in VALID_SLEEP_SOURCES) upper else "SCREEN_INACTIVITY_FALLBACK"
        }

        fun normalizeSleepConfidence(raw: String): String {
            val upper = raw.trim().uppercase()
            return if (upper in VALID_SLEEP_CONFIDENCES) upper else "MEDIUM"
        }
    }
}

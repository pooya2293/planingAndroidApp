package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalActivityEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalNodeEntity
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDatabase
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.FirestoreWellnessRepository
import com.example.data.repository.RemoteSnapshotBatch
import com.example.data.repository.RemoteWellnessInitialBundle
import com.example.data.repository.UserWellnessSettingsDoc
import com.example.data.repository.WellnessRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LegacyImportSyncTest {

    private lateinit var db: WellnessDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun sanitizeAndNormalizeHelpers_produceFirestoreRuleCompliantValues() {
        assertEquals("default-goal-work", FirestoreWellnessRepository.sanitizeFirestoreDocId("default::default-goal-work"))
        assertEquals("custom_goal_1", FirestoreWellnessRepository.sanitizeFirestoreDocId("custom:goal/1"))
        assertNull(FirestoreWellnessRepository.sanitizeOptionalFirestoreDocId(null))
        assertNull(FirestoreWellnessRepository.sanitizeOptionalFirestoreDocId(""))
        assertNull(FirestoreWellnessRepository.sanitizeOptionalFirestoreDocId("   "))
        assertNull(FirestoreWellnessRepository.sanitizeOptionalFirestoreDocId("default::"))
        assertEquals("work_node", FirestoreWellnessRepository.sanitizeOptionalFirestoreDocId("default::work node"))

        assertEquals("SCHEDULED", FirestoreWellnessRepository.normalizeExecutionStatus("POSTPONED", false))
        assertEquals("COMPLETED", FirestoreWellnessRepository.normalizeExecutionStatus("SKIPPED", true))
        assertEquals("IN_PROGRESS", FirestoreWellnessRepository.normalizeExecutionStatus("in_progress", false))

        assertEquals("ACTIVE", FirestoreWellnessRepository.normalizeGoalActivityStatus("ACTIVE"))
        assertEquals("ACTIVE", FirestoreWellnessRepository.normalizeGoalActivityStatus("UNKNOWN"))
        assertEquals("COMPLETED", FirestoreWellnessRepository.normalizeGoalActivityStatus("completed"))

        assertTrue(FirestoreWellnessRepository.normalizeFillHex(-7684894L) >= 0L)
        assertEquals("PM", FirestoreWellnessRepository.normalizePeriodName("pm"))
        assertEquals("AM", FirestoreWellnessRepository.normalizePeriodName("invalid"))
        assertEquals("2026-12-10", FirestoreWellnessRepository.normalizeDateKey("2026-12-10"))
        assertEquals("2026-01-01", FirestoreWellnessRepository.normalizeDateKey("bad"))
        assertEquals("08:00", FirestoreWellnessRepository.normalizeTimeString("", "08:00"))
    }

    @Test
    fun importLegacyDefaultData_importsAllNormalizedEntitiesWithoutOverwritingCloudData() = runBlocking {
        val uid = "uid_alice_001"
        val ownerKey = "google:$uid"
        val dao = db.wellnessDao()
        val goalDao = db.goalTreeDao()

        // Seed legacy "default" local data (with legacy default:: prefixes & optional empty IDs)
        dao.upsertMetrics(
            DailyMetricsEntity(
                calories = 1500,
                proteinGrams = 95,
                waterLiters = 1.5f,
                waterMaxLiters = 2.5f,
                caffeineCount = 2,
                caffeineMax = 4,
                cigCount = 0,
                cigMax = 5,
                streakDays = 4,
                earnedUsd = 20.0,
                bedtimeMins = 1410,
                locationName = "Tehran, IR",
                activeQuickLogIdsCsv = "cig,caffeine,water",
                habitCountsCsv = "",
                ownerKey = "default"
            )
        )
        dao.upsertDayMetrics(
            DayMetricsEntity(
                dateKey = "2026-12-10",
                calories = 1800,
                proteinGrams = 100,
                waterLiters = 2.0f,
                waterMaxLiters = 2.5f,
                caffeineCount = 1,
                caffeineMax = 4,
                cigCount = 0,
                cigMax = 5,
                activeQuickLogIdsCsv = "cig,caffeine,water",
                habitCountsCsv = "",
                ownerKey = "default"
            )
        )
        // Conflicting dayMetrics date that already exists on cloud for Alice
        dao.upsertDayMetrics(
            DayMetricsEntity(
                dateKey = "2026-12-18",
                calories = 100,
                proteinGrams = 10,
                waterLiters = 0.5f,
                waterMaxLiters = 2.5f,
                caffeineCount = 0,
                caffeineMax = 4,
                cigCount = 0,
                cigMax = 5,
                activeQuickLogIdsCsv = "cig",
                habitCountsCsv = "",
                ownerKey = "default"
            )
        )
        dao.insertScheduleBlocks(
            listOf(
                ScheduleBlockEntity(
                    id = "default::2026-12-10_block-1",
                    dateKey = "2026-12-10",
                    periodName = "AM",
                    startTime = "08:00",
                    endTime = "09:00",
                    label = "Legacy Deep Work",
                    fillHex = -7684894L,
                    iconKey = "code",
                    isCompleted = false,
                    sortOrder = 0,
                    executionStatus = "POSTPONED",
                    activityId = "default::act-legacy-1",
                    goalId = "default::goal-legacy-1",
                    scheduledActivityId = "",
                    ownerKey = "default"
                )
            )
        )
        dao.insertUpcomingActivities(
            listOf(
                UpcomingActivityEntity(
                    id = "default::up-2026-12-10-1",
                    dateKey = "2026-12-10",
                    title = "Legacy Deep Work (08:00)",
                    durationLabel = "1h",
                    progressFraction = 0.0f,
                    fillHex = 0xFF8ABCE2L,
                    iconKey = "code",
                    isCompleted = false,
                    linkedBlockId = "default::2026-12-10_block-1",
                    sortOrder = 0,
                    activityId = "default::act-legacy-1",
                    goalId = "default::goal-legacy-1",
                    scheduledActivityId = null,
                    ownerKey = "default"
                )
            )
        )
        dao.insertGoals(
            listOf(
                GoalEntity(
                    id = "default::goal-top-1",
                    title = "Music",
                    percent = 60,
                    fillHex = 0xFFE5BC63L,
                    iconKey = "music",
                    sortOrder = 0,
                    ownerKey = "default"
                )
            )
        )
        goalDao.upsertGoalNodes(
            listOf(
                GoalNodeEntity(
                    id = "default::default-goal-work",
                    title = "Work (Legacy)",
                    parentGoalId = null,
                    level = 1,
                    fillHex = 0xFF5C8CE8L,
                    iconKey = "book",
                    sortOrder = 0,
                    ownerKey = "default"
                ),
                GoalNodeEntity(
                    id = "default::goal-legacy-1",
                    title = "Side Project",
                    parentGoalId = "default::default-goal-work",
                    level = 2,
                    fillHex = 0xFF5C8CE8L,
                    iconKey = "iconify:lucide:rocket",
                    sortOrder = 1,
                    ownerKey = "default"
                )
            )
        )
        goalDao.upsertGoalActivities(
            listOf(
                GoalActivityEntity(
                    id = "default::act-legacy-1",
                    title = "Build App",
                    goalId = "default::goal-legacy-1",
                    description = "Imported activity",
                    status = "ACTIVE",
                    fillHex = 0xFF5C8CE8L,
                    iconKey = "iconify:lucide:rocket",
                    defaultDurationMins = 45,
                    isArchived = false,
                    sortOrder = 0,
                    ownerKey = "default"
                )
            )
        )
        goalDao.upsertScheduledActivities(
            listOf(
                ScheduledActivityEntity(
                    id = "default::sa-legacy-1",
                    activityId = "default::act-legacy-1",
                    date = "2026-12-10",
                    startTime = "08:00",
                    endTime = "08:45",
                    linkedBlockBaseId = "default::2026-12-10_block-1",
                    ownerKey = "default"
                )
            )
        )

        // Pre-existing cloud data for Alice that MUST NOT be overwritten
        val existingCloudBundle = RemoteWellnessInitialBundle(
            settings = UserWellnessSettingsDoc(
                id = "main",
                userId = uid,
                streakDays = 10,
                earnedUsd = 99.0,
                defaultGoalTreeSeeded = true,
                defaultScheduleSeeded = true
            ),
            dayMetrics = listOf(
                DayMetricsEntity(
                    dateKey = "2026-12-18",
                    calories = 2200,
                    proteinGrams = 140,
                    waterLiters = 2.5f,
                    waterMaxLiters = 2.5f,
                    caffeineCount = 1,
                    caffeineMax = 4,
                    cigCount = 0,
                    cigMax = 5,
                    activeQuickLogIdsCsv = "cig,caffeine,water",
                    habitCountsCsv = "",
                    ownerKey = ownerKey
                )
            ),
            scheduleBlocks = emptyList(),
            upcomingActivities = emptyList(),
            goals = emptyList(),
            goalNodes = listOf(
                GoalNodeEntity(
                    id = "default-goal-work",
                    title = "Work",
                    parentGoalId = null,
                    level = 1,
                    fillHex = 0xFF5C8CE8L,
                    iconKey = "iconify:lucide:briefcase",
                    sortOrder = 0,
                    ownerKey = ownerKey
                )
            ),
            goalActivities = emptyList(),
            scheduledActivities = emptyList(),
            isFromCache = false
        )
        val fakeRemote = RecordingFakeFirestoreDataSource(
            activeUid = uid,
            initialBundle = existingCloudBundle
        )
        val repo = WellnessRepository(
            dao = dao,
            todayKey = "2026-12-18",
            goalDao = goalDao,
            ownerKey = ownerKey,
            firebaseUid = uid,
            remoteDataSource = fakeRemote
        )

        val result = repo.importLegacyDefaultData()
        assertTrue("Expected import success but got: ${result.exceptionOrNull()}", result.isSuccess)

        // All writes scoped strictly to Alice's UID
        assertTrue(fakeRemote.seenUids.all { it == uid })
        // Pre-existing cloud settings, dayMetrics 2026-12-18, and default-goal-work were NOT overwritten
        assertEquals(0, fakeRemote.uploadedSettingsCalls)
        assertEquals(listOf("2026-12-10"), fakeRemote.uploadedDayMetrics.map { it.dateKey })
        assertEquals(listOf("goal-legacy-1"), fakeRemote.uploadedGoalNodes.map { it.id })
        assertEquals("default-goal-work", fakeRemote.uploadedGoalNodes.first().parentGoalId)

        // Non-conflicting items were uploaded cleanly without default:: prefixes
        assertEquals(listOf("2026-12-10_block-1"), fakeRemote.uploadedBlocks.map { it.id })
        assertEquals("act-legacy-1", fakeRemote.uploadedBlocks.first().activityId)
        assertEquals("goal-legacy-1", fakeRemote.uploadedBlocks.first().goalId)
        assertNull(fakeRemote.uploadedBlocks.first().scheduledActivityId)
        assertEquals(listOf("up-2026-12-10-1"), fakeRemote.uploadedUpcoming.map { it.id })
        assertEquals("2026-12-10_block-1", fakeRemote.uploadedUpcoming.first().linkedBlockId)
        assertEquals(listOf("goal-top-1"), fakeRemote.uploadedGoals.map { it.id })
        assertEquals(listOf("act-legacy-1"), fakeRemote.uploadedGoalActivities.map { it.id })
        assertEquals("goal-legacy-1", fakeRemote.uploadedGoalActivities.first().goalId)
        assertEquals(listOf("sa-legacy-1"), fakeRemote.uploadedScheduled.map { it.id })
        assertEquals("act-legacy-1", fakeRemote.uploadedScheduled.first().activityId)

        // Legacy data remains preserved under "default" and claim is recorded for ownerKey
        assertNotNull(dao.getMetricsOnce("default"))
        assertEquals(ownerKey, dao.getLegacyMigrationStateOnce()?.claimedByOwnerKey)
        assertFalse(repo.hasUnclaimedLegacyDataFlow.first())

        // Cross-account isolation: Bob sees zero of Alice's imported data
        assertTrue(dao.getAllScheduleBlocksOnce("google:uid_bob_002").isEmpty())
        assertTrue(goalDao.getAllGoalActivitiesOnce("google:uid_bob_002").isEmpty())
    }

    @Test
    fun importLegacyDefaultData_onPermissionDenied_abortsWithoutMutatingRoomOrClaim() = runBlocking {
        val uid = "uid_alice_001"
        val ownerKey = "google:$uid"
        val dao = db.wellnessDao()
        val goalDao = db.goalTreeDao()

        dao.upsertMetrics(
            DailyMetricsEntity(
                calories = 900,
                proteinGrams = 50,
                waterLiters = 1.0f,
                waterMaxLiters = 2.5f,
                caffeineCount = 1,
                caffeineMax = 4,
                cigCount = 0,
                cigMax = 5,
                streakDays = 1,
                earnedUsd = 5.0,
                bedtimeMins = 1440,
                locationName = "Tehran, IR",
                activeQuickLogIdsCsv = "cig,caffeine,water",
                habitCountsCsv = "",
                ownerKey = "default"
            )
        )
        goalDao.upsertGoalActivities(
            listOf(
                GoalActivityEntity(
                    id = "act-1",
                    title = "Legacy Task",
                    goalId = "default-goal-work",
                    description = "",
                    status = "ACTIVE",
                    fillHex = 0xFF5C8CE8L,
                    iconKey = "book",
                    defaultDurationMins = 30,
                    isArchived = false,
                    sortOrder = 0,
                    ownerKey = "default"
                )
            )
        )

        val emptyBundle = RemoteWellnessInitialBundle(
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
        val failingRemote = RecordingFakeFirestoreDataSource(
            activeUid = uid,
            initialBundle = emptyBundle,
            failGoalActivitiesWith = FirebaseFirestoreException(
                "PERMISSION_DENIED: Missing or insufficient permissions.",
                FirebaseFirestoreException.Code.PERMISSION_DENIED
            )
        )
        val repo = WellnessRepository(
            dao = dao,
            todayKey = "2026-12-18",
            goalDao = goalDao,
            ownerKey = ownerKey,
            firebaseUid = uid,
            remoteDataSource = failingRemote
        )

        val result = repo.importLegacyDefaultData()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is FirebaseFirestoreException)

        // Neither Room ownerKey nor legacy claim nor "default" rows were touched
        assertTrue(goalDao.getAllGoalActivitiesOnce(ownerKey).isEmpty())
        assertNull(dao.getMetricsOnce(ownerKey))
        assertNull(dao.getLegacyMigrationStateOnce()?.claimedByOwnerKey)
        assertNotNull(dao.getMetricsOnce("default"))
        assertTrue(repo.hasUnclaimedLegacyDataFlow.first())
    }

    @Test
    fun importLegacyDefaultData_rejectsUidMismatch() = runBlocking {
        val dao = db.wellnessDao()
        val goalDao = db.goalTreeDao()
        val fakeRemote = RecordingFakeFirestoreDataSource(
            activeUid = "uid_other_999",
            initialBundle = RemoteWellnessInitialBundle(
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
        val repo = WellnessRepository(
            dao = dao,
            todayKey = "2026-12-18",
            goalDao = goalDao,
            ownerKey = "google:uid_alice_001",
            firebaseUid = "uid_alice_001",
            remoteDataSource = fakeRemote
        )

        val result = repo.importLegacyDefaultData()
        assertTrue(result.isFailure)
    }

    private class RecordingFakeFirestoreDataSource(
        private val activeUid: String,
        private val initialBundle: RemoteWellnessInitialBundle,
        private val failGoalActivitiesWith: Throwable? = null
    ) : FirestoreWellnessDataSource {
        override val isEnabled: Boolean = true
        val seenUids = mutableSetOf<String>()
        var uploadedSettingsCalls = 0
        val uploadedDayMetrics = mutableListOf<DayMetricsEntity>()
        val uploadedBlocks = mutableListOf<ScheduleBlockEntity>()
        val uploadedUpcoming = mutableListOf<UpcomingActivityEntity>()
        val uploadedGoals = mutableListOf<GoalEntity>()
        val uploadedGoalNodes = mutableListOf<GoalNodeEntity>()
        val uploadedGoalActivities = mutableListOf<GoalActivityEntity>()
        val uploadedScheduled = mutableListOf<ScheduledActivityEntity>()

        override fun verifyAuthenticatedUid(expectedUid: String): Result<String> {
            return if (expectedUid == activeUid) Result.success(activeUid)
            else Result.failure(IllegalStateException("UID mismatch"))
        }

        override suspend fun fetchInitialBundle(uid: String): Result<RemoteWellnessInitialBundle> {
            seenUids.add(uid)
            return Result.success(initialBundle)
        }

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
        ): Result<Unit> {
            seenUids.add(uid)
            uploadedSettingsCalls++
            return Result.success(Unit)
        }

        override suspend fun upsertDayMetrics(uid: String, list: List<DayMetricsEntity>): Result<Unit> {
            seenUids.add(uid)
            uploadedDayMetrics.addAll(list)
            return Result.success(Unit)
        }

        override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> {
            seenUids.add(uid)
            uploadedBlocks.addAll(blocks)
            return Result.success(Unit)
        }

        override suspend fun deleteScheduleBlocks(uid: String, blockIds: List<String>): Result<Unit> = Result.success(Unit)

        override suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit> {
            seenUids.add(uid)
            uploadedUpcoming.addAll(activities)
            return Result.success(Unit)
        }

        override suspend fun deleteUpcomingActivities(uid: String, ids: List<String>): Result<Unit> = Result.success(Unit)

        override suspend fun upsertGoals(uid: String, goals: List<GoalEntity>): Result<Unit> {
            seenUids.add(uid)
            uploadedGoals.addAll(goals)
            return Result.success(Unit)
        }

        override suspend fun upsertGoalNodes(uid: String, nodes: List<GoalNodeEntity>): Result<Unit> {
            seenUids.add(uid)
            uploadedGoalNodes.addAll(nodes)
            return Result.success(Unit)
        }

        override suspend fun deleteGoalNodes(uid: String, ids: List<String>): Result<Unit> = Result.success(Unit)

        override suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit> {
            seenUids.add(uid)
            if (failGoalActivitiesWith != null) return Result.failure(failGoalActivitiesWith)
            uploadedGoalActivities.addAll(activities)
            return Result.success(Unit)
        }

        override suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit> {
            seenUids.add(uid)
            uploadedScheduled.addAll(scheduled)
            return Result.success(Unit)
        }

        override suspend fun deleteScheduledActivities(uid: String, ids: List<String>): Result<Unit> = Result.success(Unit)
    }
}

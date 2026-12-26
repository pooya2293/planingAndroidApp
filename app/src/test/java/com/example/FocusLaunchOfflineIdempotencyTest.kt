package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GoalTreeDao
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.GoalMutationResult
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.RemoteWellnessInitialBundle
import com.example.data.repository.WellnessRepository
import com.example.ui.screens.GoalsMindMapScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FocusLaunchOfflineIdempotencyTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeCloudDataSource(
        var isOnline: AtomicBoolean = AtomicBoolean(true),
        var blockOnPush: CompletableDeferred<Unit>? = null
    ) : FirestoreWellnessDataSource by NoOpFirestoreWellnessDataSource {
        override val isEnabled: Boolean = true
        val scheduledDocs = ConcurrentHashMap<String, ScheduledActivityEntity>()
        val blockDocs = ConcurrentHashMap<String, ScheduleBlockEntity>()
        val upcomingDocs = ConcurrentHashMap<String, UpcomingActivityEntity>()
        val upsertScheduledCallCount = AtomicInteger(0)

        override fun verifyAuthenticatedUid(expectedUid: String): Result<String> =
            if (isOnline.get()) Result.success(expectedUid) else Result.failure(IOException("Offline"))

        override suspend fun fetchInitialBundle(uid: String): Result<RemoteWellnessInitialBundle> {
            if (!isOnline.get()) return Result.failure(IOException("Offline"))
            return Result.success(
                RemoteWellnessInitialBundle(
                    settings = null,
                    dayMetrics = emptyList(),
                    scheduleBlocks = blockDocs.values.toList(),
                    upcomingActivities = upcomingDocs.values.toList(),
                    goals = emptyList(),
                    goalNodes = emptyList(),
                    goalActivities = emptyList(),
                    scheduledActivities = scheduledDocs.values.toList(),
                    isFromCache = false
                )
            )
        }

        override suspend fun upsertScheduledActivities(
            uid: String,
            scheduled: List<ScheduledActivityEntity>
        ): Result<Unit> {
            upsertScheduledCallCount.incrementAndGet()
            blockOnPush?.await()
            if (!isOnline.get()) return Result.failure(IOException("Network unavailable"))
            scheduled.forEach { scheduledDocs[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun upsertScheduleBlocks(
            uid: String,
            blocks: List<ScheduleBlockEntity>
        ): Result<Unit> {
            blockOnPush?.await()
            if (!isOnline.get()) return Result.failure(IOException("Network unavailable"))
            blocks.forEach { blockDocs[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun upsertUpcomingActivities(
            uid: String,
            activities: List<UpcomingActivityEntity>
        ): Result<Unit> {
            blockOnPush?.await()
            if (!isOnline.get()) return Result.failure(IOException("Network unavailable"))
            activities.forEach { upcomingDocs[it.id] = it }
            return Result.success(Unit)
        }
    }

    private fun newDb(): WellnessDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        WellnessDatabase::class.java
    ).allowMainThreadQueries().build()

    private suspend fun seedGoalAndActivity(
        repo: WellnessRepository,
        goalTitle: String = "Deep Work",
        activityTitle: String = "Write Spec",
        durationMins: Int = 30
    ): GoalActivity {
        val goal = repo.createGoalNode(goalTitle, null, 0xFF7CB7F8L, BlockIcon.BOOK) as GoalMutationResult.Success
        return repo.createGoalActivity(
            goalId = goal.id,
            title = activityTitle,
            description = "",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFF7CB7F8L,
            icon = BlockIcon.BOOK,
            defaultDurationMins = durationMins
        )!!
    }

    @Test
    fun singleTap_createsExactlyOneScheduledActivityBlockAndUpcomingActivity() = runBlocking {
        val db = newDb()
        try {
            val ownerKey = "google:uid-single"
            val remote = FakeCloudDataSource()
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = ownerKey,
                firebaseUid = "uid-single",
                remoteDataSource = remote,
                todayKey = "2026-12-25",
                database = db
            )
            val act = seedGoalAndActivity(repo)
            val block = repo.startGoalActivityFocusSession(act, "2026-12-25", 10 * 60, 1_798_000_000_000L)
            assertNotNull(block)

            assertEquals(1, db.goalTreeDao().getAllScheduledActivitiesOnce(ownerKey).size)
            assertEquals(1, db.wellnessDao().getBlocksForDateOnce(ownerKey, "2026-12-25").size)
            assertEquals(1, db.wellnessDao().getUpcomingActivitiesForDateOnce(ownerKey, "2026-12-25").size)
        } finally {
            db.close()
        }
    }

    @Test
    fun tenRapidTaps_singleFlightCreatesOnlyOneScheduledActivity() {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val db = newDb()
                try {
                    val ownerKey = "google:uid-rapid"
                    val remote = FakeCloudDataSource(isOnline = AtomicBoolean(false))
                    val repo = WellnessRepository(
                        dao = db.wellnessDao(),
                        goalDao = db.goalTreeDao(),
                        syncOutboxDao = db.syncOutboxDao(),
                        ownerKey = ownerKey,
                        firebaseUid = "uid-rapid",
                        remoteDataSource = remote,
                        todayKey = "2026-12-25",
                        database = db
                    )
                    val act = seedGoalAndActivity(repo)
                    val vm = WellnessViewModel(
                        repository = repo,
                        aiRepository = PlaceholderAiCoachRepository(),
                        initialToday = java.time.LocalDate.of(2026, 12, 25),
                        enableClockTicker = false
                    )
                    val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
                        vm.uiState.collect {}
                    }
                    advanceUntilIdle()

                    val now = LocalDateTime.of(2026, 12, 25, 11, 0)
                    val nowMs = 1_798_000_000_000L
                    repeat(10) {
                        vm.startGoalActivityFocus(act, nowDateTime = now, nowEpochMillis = nowMs + it * 50L)
                    }
                    val deadline = System.currentTimeMillis() + 5_000L
                    while (!vm.uiState.value.isFocusScreenVisible && System.currentTimeMillis() < deadline) {
                        advanceUntilIdle()
                        Thread.sleep(20)
                    }
                    advanceUntilIdle()

                    assertTrue(vm.uiState.value.isFocusScreenVisible)
                    val scheduled = db.goalTreeDao().getAllScheduledActivitiesOnce(ownerKey)
                    assertEquals(1, scheduled.size)
                    val saId = scheduled.single().id
                    assertEquals(
                        1,
                        db.wellnessDao().getBlocksForDateOnce(ownerKey, "2026-12-25")
                            .count { it.scheduledActivityId == saId || it.activityId == act.id }
                    )
                    assertEquals(
                        1,
                        db.wellnessDao().getUpcomingActivitiesForDateOnce(ownerKey, "2026-12-25")
                            .count { it.scheduledActivityId == saId || it.activityId == act.id }
                    )
                    assertTrue(vm.uiState.value.inFlightFocusActivityIds.isEmpty())
                    collectJob.cancel()
                    Thread.sleep(30)
                } finally {
                    db.close()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun concurrentRequestsForSameActivityAndSlot_produceZeroDuplicates() = runBlocking {
        val db = newDb()
        try {
            val ownerKey = "google:uid-concurrent"
            val remote = FakeCloudDataSource(isOnline = AtomicBoolean(false))
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = ownerKey,
                firebaseUid = "uid-concurrent",
                remoteDataSource = remote,
                todayKey = "2026-12-25",
                database = db
            )
            val act = seedGoalAndActivity(repo)
            val results = (1..8).map { idx ->
                async(Dispatchers.Default) {
                    repo.startGoalActivityFocusSessionDetailed(
                        activity = act,
                        dateKey = "2026-12-25",
                        startMins24 = 14 * 60,
                        nowEpochMillis = 1_798_000_000_000L + idx
                    )
                }
            }.awaitAll()

            val saIds = results.mapNotNull { it?.scheduledActivity?.id }.toSet()
            val blockIds = results.mapNotNull { it?.block?.id }.toSet()
            assertEquals(1, saIds.size)
            assertEquals(1, blockIds.size)
            assertEquals(1, db.goalTreeDao().getAllScheduledActivitiesOnce(ownerKey).size)
            assertEquals(1, db.wellnessDao().getBlocksForDateOnce(ownerKey, "2026-12-25").size)
            assertEquals(1, db.wellnessDao().getUpcomingActivitiesForDateOnce(ownerKey, "2026-12-25").size)
        } finally {
            db.close()
        }
    }

    @Test
    fun slowAndOfflineFirebase_focusModeOpensImmediately_keepsLocalRecord_andRetriesOnReconnect() {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val db = newDb()
                try {
                    val ownerKey = "google:uid-offline"
                    val slowGate = CompletableDeferred<Unit>()
                    val onlineFlag = AtomicBoolean(false)
                    val remote = FakeCloudDataSource(isOnline = onlineFlag, blockOnPush = slowGate)
                    val repo = WellnessRepository(
                        dao = db.wellnessDao(),
                        goalDao = db.goalTreeDao(),
                        syncOutboxDao = db.syncOutboxDao(),
                        ownerKey = ownerKey,
                        firebaseUid = "uid-offline",
                        remoteDataSource = remote,
                        todayKey = "2026-12-25",
                        database = db
                    )
                    val act = seedGoalAndActivity(repo)
                    val vm = WellnessViewModel(
                        repository = repo,
                        aiRepository = PlaceholderAiCoachRepository(),
                        initialToday = java.time.LocalDate.of(2026, 12, 25),
                        enableClockTicker = false
                    )
                    val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
                        vm.uiState.collect {}
                    }
                    advanceUntilIdle()

                    // Firebase is completely stalled on slowGate AND offline
                    val startMs = System.currentTimeMillis()
                    vm.startGoalActivityFocus(
                        act,
                        nowDateTime = LocalDateTime.of(2026, 12, 25, 15, 0),
                        nowEpochMillis = 1_798_000_000_000L
                    )
                    val deadline = System.currentTimeMillis() + 2_000L
                    while (!vm.uiState.value.isFocusScreenVisible && System.currentTimeMillis() < deadline) {
                        advanceUntilIdle()
                        Thread.sleep(15)
                    }
                    val elapsedMs = System.currentTimeMillis() - startMs

                    // Focus Mode opened immediately WITHOUT waiting for slowGate!
                    assertTrue("Expected Focus Mode to open while Firebase is stalled", vm.uiState.value.isFocusScreenVisible)
                    assertTrue("Expected fast offline entry (<2000ms), was ${elapsedMs}ms", elapsedMs < 2_000L)
                    assertEquals(1, db.goalTreeDao().getAllScheduledActivitiesOnce(ownerKey).size)
                    val saId = db.goalTreeDao().getAllScheduledActivitiesOnce(ownerKey).single().id

                    // Release stalled Firebase while offline -> push fails, local record stays intact & pending in outbox
                    slowGate.complete(Unit)
                    advanceUntilIdle()
                    assertEquals(1, db.goalTreeDao().getAllScheduledActivitiesOnce(ownerKey).size)
                    assertTrue(
                        db.syncOutboxDao().getPendingChangesOnce(ownerKey).any {
                            it.entityType == PendingSyncEntityType.SCHEDULED_ACTIVITY && it.entityId == saId
                        }
                    )
                    assertTrue(remote.scheduledDocs.isEmpty())

                    // Internet reconnects -> pending record syncs cleanly without duplicates
                    remote.blockOnPush = null
                    onlineFlag.set(true)
                    val syncRes = repo.syncPendingChangesNow(showUiProgress = false)
                    assertTrue("Expected sync retry to succeed: ${syncRes.exceptionOrNull()}", syncRes.isSuccess)
                    assertEquals(1, remote.scheduledDocs.size)
                    assertTrue(remote.scheduledDocs.containsKey(saId))
                    assertEquals(1, remote.blockDocs.size)
                    assertEquals(1, remote.upcomingDocs.size)
                    assertTrue(db.syncOutboxDao().getPendingChangesOnce(ownerKey).isEmpty())

                    // Calling sync again does not duplicate remote docs
                    assertTrue(repo.syncPendingChangesNow(showUiProgress = false).isSuccess)
                    assertEquals(1, remote.scheduledDocs.size)

                    collectJob.cancel()
                    Thread.sleep(30)
                } finally {
                    db.close()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun differentDatesTimesAndSameNamedActivities_allCreateDistinctRecords() = runBlocking {
        val db = newDb()
        try {
            val ownerKey = "google:uid-distinct"
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = ownerKey,
                firebaseUid = "uid-distinct",
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                todayKey = "2026-12-25",
                database = db
            )
            val actA = seedGoalAndActivity(repo, goalTitle = "Learning", activityTitle = "Read", durationMins = 30)
            val actB = seedGoalAndActivity(repo, goalTitle = "Leisure", activityTitle = "Read", durationMins = 30)

            // Same activity on two different dates
            val saDay1 = repo.scheduleGoalActivity(actA, "2026-12-25", "09:00", "09:30")
            val saDay2 = repo.scheduleGoalActivity(actA, "2026-12-26", "09:00", "09:30")
            // Same activity at a different time on the same date
            val saDay1Evening = repo.scheduleGoalActivity(actA, "2026-12-25", "18:00", "18:30")
            // Different activity with identical title at the exact same date and time
            val saOtherSameTitle = repo.scheduleGoalActivity(actB, "2026-12-25", "09:00", "09:30")

            assertNotNull(saDay1)
            assertNotNull(saDay2)
            assertNotNull(saDay1Evening)
            assertNotNull(saOtherSameTitle)
            assertEquals(4, db.goalTreeDao().getAllScheduledActivitiesOnce(ownerKey).size)
        } finally {
            db.close()
        }
    }

    @Test
    fun twoDifferentActivities_doNotBlockEachOther() = runBlocking {
        val db = newDb()
        try {
            val ownerKey = "google:uid-two"
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = ownerKey,
                firebaseUid = "uid-two",
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                todayKey = "2026-12-25",
                database = db
            )
            val act1 = seedGoalAndActivity(repo, activityTitle = "Study")
            val act2 = seedGoalAndActivity(repo, activityTitle = "Workout")

            val d1 = async(Dispatchers.Default) {
                repo.startGoalActivityFocusSession(act1, "2026-12-25", 10 * 60, 1_798_000_000_000L)
            }
            val d2 = async(Dispatchers.Default) {
                repo.startGoalActivityFocusSession(act2, "2026-12-25", 10 * 60, 1_798_000_000_000L)
            }
            val b1 = d1.await()
            val b2 = d2.await()
            assertNotNull(b1)
            assertNotNull(b2)
            assertEquals(2, db.goalTreeDao().getAllScheduledActivitiesOnce(ownerKey).size)
        } finally {
            db.close()
        }
    }

    @Test
    fun localPersistenceFailure_doesNotOpenFocusMode_showsError_andAllowsRetry() {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val db = newDb()
                try {
                    val ownerKey = "google:uid-fail"
                    val shouldFailInsert = AtomicBoolean(true)
                    val realGoalDao = db.goalTreeDao()
                    val failingGoalDao = object : GoalTreeDao by realGoalDao {
                        override suspend fun insertScheduledActivityIgnore(entity: ScheduledActivityEntity): Long {
                            if (shouldFailInsert.get()) throw RuntimeException("Disk full")
                            return realGoalDao.insertScheduledActivityIgnore(entity)
                        }
                    }
                    val repo = WellnessRepository(
                        dao = db.wellnessDao(),
                        goalDao = failingGoalDao,
                        syncOutboxDao = db.syncOutboxDao(),
                        ownerKey = ownerKey,
                        firebaseUid = "uid-fail",
                        remoteDataSource = NoOpFirestoreWellnessDataSource,
                        todayKey = "2026-12-25"
                    )
                    val act = seedGoalAndActivity(repo)
                    val vm = WellnessViewModel(
                        repository = repo,
                        aiRepository = PlaceholderAiCoachRepository(),
                        initialToday = java.time.LocalDate.of(2026, 12, 25),
                        enableClockTicker = false
                    )
                    val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
                        vm.uiState.collect {}
                    }
                    advanceUntilIdle()

                    val now = LocalDateTime.of(2026, 12, 25, 12, 0)
                    vm.startGoalActivityFocus(act, nowDateTime = now, nowEpochMillis = 1_798_000_000_000L)
                    // Use runCurrent() rather than advanceUntilIdle() so showBanner's 2200ms auto-dismiss does not clear the banner first.
                    val failDeadline = System.currentTimeMillis() + 3_000L
                    while (vm.uiState.value.statusBanner == null && System.currentTimeMillis() < failDeadline) {
                        runCurrent()
                        if (vm.uiState.value.statusBanner == null) Thread.sleep(20)
                    }

                    assertFalse("Focus Mode must NOT open when local persistence fails", vm.uiState.value.isFocusScreenVisible)
                    assertTrue(
                        "Expected error banner containing 'Couldn't start', got: ${vm.uiState.value.statusBanner}",
                        vm.uiState.value.statusBanner?.contains("Couldn't start") == true
                    )
                    assertTrue("Single-flight guard must release on failure for retry", vm.uiState.value.inFlightFocusActivityIds.isEmpty())

                    // Retry succeeds once local DB recovers
                    shouldFailInsert.set(false)
                    vm.startGoalActivityFocus(act, nowDateTime = now, nowEpochMillis = 1_798_000_001_000L)
                    val deadline = System.currentTimeMillis() + 3_000L
                    while (!vm.uiState.value.isFocusScreenVisible && System.currentTimeMillis() < deadline) {
                        runCurrent()
                        if (!vm.uiState.value.isFocusScreenVisible) Thread.sleep(20)
                    }
                    runCurrent()
                    assertTrue(vm.uiState.value.isFocusScreenVisible)
                    assertEquals(1, realGoalDao.getAllScheduledActivitiesOnce(ownerKey).size)
                    collectJob.cancel()
                    Thread.sleep(30)
                } finally {
                    db.close()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun migration13To14_deduplicatesExactDuplicates_preservesUniqueRows_andEnforcesUniqueIndex() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_13_14_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        try {
            val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            raw.execSQL(
                """
                CREATE TABLE `scheduled_activities` (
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
            // Exact duplicates for act1 on 2026-12-25 10:00-10:30
            raw.execSQL("INSERT INTO `scheduled_activities` VALUES ('sa-1', 'act1', '2026-12-25', '10:00', '10:30', 'base1', 'u1')")
            raw.execSQL("INSERT INTO `scheduled_activities` VALUES ('sa-2', 'act1', '2026-12-25', '10:00', '10:30', 'base2', 'u1')")
            raw.execSQL("INSERT INTO `scheduled_activities` VALUES ('sa-3', 'act1', '2026-12-25', '10:00', '10:30', 'base3', 'u1')")
            // Legitimate different date and time rows
            raw.execSQL("INSERT INTO `scheduled_activities` VALUES ('sa-4', 'act1', '2026-12-26', '10:00', '10:30', 'base4', 'u1')")
            raw.execSQL("INSERT INTO `scheduled_activities` VALUES ('sa-5', 'act1', '2026-12-25', '14:00', '14:30', 'base5', 'u1')")
            raw.execSQL("INSERT INTO `scheduled_activities` VALUES ('sa-6', 'act2', '2026-12-25', '10:00', '10:30', 'base6', 'u1')")
            raw.close()

            val helper = FrameworkSQLiteOpenHelperFactory().create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(14) {
                        override fun onCreate(db: SupportSQLiteDatabase) {}
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                    })
                    .build()
            )
            val sqliteDb = helper.writableDatabase
            WellnessDatabase.MIGRATION_13_14.migrate(sqliteDb)

            val cursor = sqliteDb.query("SELECT id FROM `scheduled_activities` ORDER BY id ASC")
            val keptIds = mutableListOf<String>()
            while (cursor.moveToNext()) {
                keptIds += cursor.getString(0)
            }
            cursor.close()
            assertEquals(listOf("sa-1", "sa-4", "sa-5", "sa-6"), keptIds)

            // Unique index rejects inserting another duplicate slot
            var threwConstraint = false
            try {
                sqliteDb.execSQL(
                    "INSERT INTO `scheduled_activities` VALUES ('sa-dup', 'act1', '2026-12-25', '10:00', '10:30', 'baseDup', 'u1')"
                )
            } catch (_: android.database.sqlite.SQLiteConstraintException) {
                threwConstraint = true
            }
            assertTrue("Expected unique index to reject duplicate slot", threwConstraint)
            helper.close()
        } finally {
            dbFile.delete()
        }
    }

    @Test
    fun ui_inFlightActivityBadgeIsDisabledWhileOtherActivityRemainsClickable() {
        val root = GoalNode("g1", "Focus", null, 1, 0xFF7CB7F8L, BlockIcon.BOOK, 0)
        val act1 = GoalActivity("a1", "Write", "g1", "", GoalActivityStatus.ACTIVE, 0xFF7CB7F8L, BlockIcon.BOOK, 30)
        val act2 = GoalActivity("a2", "Walk", "g1", "", GoalActivityStatus.ACTIVE, 0xFF7CB7F8L, BlockIcon.DUMBBELL, 20)
        val clicked = mutableListOf<String>()

        composeTestRule.setContent {
            SketchbookTheme {
                GoalsMindMapScreen(
                    uiState = WellnessUiState(
                        goalNodes = listOf(root),
                        goalActivities = listOf(act1, act2),
                        inFlightFocusActivityIds = setOf("a1")
                    ),
                    onCreateGoalNode = { _, _, _, _ -> },
                    onUpdateGoalNode = { _, _, _, _ -> },
                    onDeleteGoalNode = {},
                    onCreateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onArchiveGoalActivity = {},
                    onQuickLog = {},
                    onUpdateGoalPercent = { _, _ -> },
                    onBackHome = {},
                    onOpenProfile = {},
                    onPlayGoalActivity = { clicked += it.id }
                )
            }
        }

        // Switch to Play Mode
        composeTestRule.onNodeWithTag("goals_mode_toggle_button").performClick()
        composeTestRule.waitForIdle()

        // Activity a1 is disabled while starting, a2 remains clickable
        composeTestRule.onNodeWithTag("goal_activity_badge_a1").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("goal_activity_badge_a2").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("a2"), clicked)
    }
}

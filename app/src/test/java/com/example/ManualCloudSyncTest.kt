package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalActivityEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalNodeEntity
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.PendingSyncOperation
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivityStatus
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.ManualSyncUiState
import com.example.data.repository.RemoteSnapshotBatch
import com.example.data.repository.RemoteWellnessInitialBundle
import com.example.data.repository.UserWellnessSettingsDoc
import com.example.data.repository.WellnessRepository
import com.example.ui.components.CloudSyncBannerButton
import com.example.ui.theme.SketchbookTheme
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.DayOfWeek
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ManualCloudSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: WellnessDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            WellnessDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun syncButton_hiddenWhenClean_visibleWhenDirty_tracksUpsertsDeletesAndSettings_andClearsAfterRetry() = runTest {
        val uid = "uid-sync-1"
        val ownerKey = "google:$uid"
        val dateKey = "2026-12-18"
        val remote = StatefulFakeFirestoreDataSource(activeUid = uid)

        val repo = WellnessRepository(
            dao = db.wellnessDao(),
            goalDao = db.goalTreeDao(),
            syncOutboxDao = db.syncOutboxDao(),
            todayKey = dateKey,
            ownerKey = ownerKey,
            firebaseUid = uid,
            remoteDataSource = remote
        )

        // 1. Online initial seed -> everything synced -> button stays hidden
        repo.ensureSeeded(dateKey)
        val initialSyncState = repo.manualSyncUiStateFlow.first()
        assertEquals(0, initialSyncState.pendingCount)
        assertFalse(initialSyncState.isVisible)

        // 2. Simulate going offline / network failures for all subsequent writes
        remote.failNextWritesWith = IOException("Simulated network unavailable")

        // Create goal node, edit goal node, create goal activity, schedule activity, add custom activity, delete activity, change settings & metrics
        val goalRes = repo.createGoalNode("Deep Work", null, 0xFF5C8CE8L, BlockIcon.BOOK)
        assertTrue(goalRes is com.example.data.repository.GoalMutationResult.Success)
        val goalId = (goalRes as com.example.data.repository.GoalMutationResult.Success).id
        repo.updateGoalNode(goalId, "Deep Focus", 0xFF5C8CE8L, BlockIcon.CODE)

        val gAct = repo.createGoalActivity(
            goalId = goalId,
            title = "Write Architecture Spec",
            description = "Draft design",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFF5C8CE8L,
            icon = BlockIcon.BOOK,
            defaultDurationMins = 45
        )!!
        repo.scheduleGoalActivity(gAct, dateKey, "09:00", "09:45")

        // Add & then delete another custom activity -> tests deletion tombstone creation
        repo.addCustomActivity(dateKey, "Temp Task", "10:00", "10:30", 0xFF8ABCE2L, BlockIcon.MUSIC)
        val tempUpcoming = repo.upcomingActivitiesForDateFlow(dateKey).first()
            .first { it.title.contains("Temp Task") }
        repo.deleteUpcomingActivity(dateKey, tempUpcoming)

        // Delete a goal node -> tests GOAL_NODE deletion tombstone
        val tempGoal = (repo.createGoalNode("Ephemeral Goal", null, 0xFF5C8CE8L, BlockIcon.MUSIC)
            as com.example.data.repository.GoalMutationResult.Success).id
        repo.deleteGoalNode(tempGoal)

        // Modify settings & daily metrics
        repo.updateWeeklyHolidays(setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY))
        repo.updateStreakDailyRequirement(4)
        repo.updateWater(dateKey, 1.5f)

        val outbox = db.syncOutboxDao().getPendingChangesOnce(ownerKey)
        assertTrue("Expected pending changes in outbox", outbox.isNotEmpty())
        assertTrue(
            "Expected GOAL_NODE delete tombstone",
            outbox.any {
                it.entityType == PendingSyncEntityType.GOAL_NODE &&
                    it.entityId == tempGoal &&
                    it.operation == PendingSyncOperation.DELETE
            }
        )
        assertTrue(
            "Expected UPCOMING_ACTIVITY delete tombstone",
            outbox.any {
                it.entityType == PendingSyncEntityType.UPCOMING_ACTIVITY &&
                    it.entityId == tempUpcoming.id &&
                    it.operation == PendingSyncOperation.DELETE
            }
        )
        assertTrue(
            "Expected SETTINGS upsert",
            outbox.any { it.entityType == PendingSyncEntityType.SETTINGS && it.operation == PendingSyncOperation.UPSERT }
        )
        assertTrue(
            "Expected DAY_METRICS upsert",
            outbox.any { it.entityType == PendingSyncEntityType.DAY_METRICS && it.operation == PendingSyncOperation.UPSERT }
        )

        val dirtyState = repo.manualSyncUiStateFlow.first()
        assertTrue(dirtyState.isVisible)
        assertTrue(dirtyState.pendingCount >= 6)

        // 3. Attempting manual sync while offline/cache-only fails gracefully and retains pending changes
        remote.forceCacheOnlyInitialBundle = true
        val offlineRes = repo.syncPendingChangesNow()
        assertTrue(offlineRes.isFailure)
        val errorState = repo.manualSyncUiStateFlow.first()
        assertTrue(errorState.isVisible)
        assertFalse(errorState.isSyncing)
        assertTrue(!errorState.errorMessage.isNullOrBlank())
        assertTrue(db.syncOutboxDao().getPendingChangesOnce(ownerKey).isNotEmpty())

        // 4. Reconnect and retry manual sync -> succeeds idempotently & clears outbox
        remote.forceCacheOnlyInitialBundle = false
        remote.failNextWritesWith = null
        val retryRes = repo.syncPendingChangesNow()
        assertTrue("Expected retry sync to succeed: ${retryRes.exceptionOrNull()}", retryRes.isSuccess)

        val afterSuccessState = repo.manualSyncUiStateFlow.first()
        assertEquals(0, afterSuccessState.pendingCount)
        assertTrue(afterSuccessState.justSyncedSuccess)
        assertTrue(afterSuccessState.isVisible)
        assertEquals(null, afterSuccessState.errorMessage)
        assertTrue(db.syncOutboxDao().getPendingChangesOnce(ownerKey).isEmpty())

        // Verify remote holds edited goal, goal activity, schedule, settings, metrics, and does NOT contain deleted goal/activity
        assertEquals("Deep Focus", remote.goalNodes[goalId]?.title)
        assertFalse(remote.goalNodes.containsKey(tempGoal))
        assertFalse(remote.upcomingActivities.containsKey(tempUpcoming.id))
        assertEquals(4, remote.settings?.streakDailyRequirement)
        assertEquals(1.5f, remote.dayMetrics[dateKey]?.waterLiters)

        // Clear transient completion confirmation -> banner hides completely
        repo.clearManualSyncSuccess()
        val finalState = repo.manualSyncUiStateFlow.first()
        assertFalse(finalState.isVisible)
    }

    @Test
    fun realtimeListenerSnapshot_doesNotOverwritePendingLocalEditsOrResurrectDeletedBlocks() = runTest {
        val uid = "uid-listener-shield"
        val ownerKey = "google:$uid"
        val dateKey = "2026-12-18"
        val remote = StatefulFakeFirestoreDataSource(activeUid = uid)

        val repo = WellnessRepository(
            dao = db.wellnessDao(),
            goalDao = db.goalTreeDao(),
            syncOutboxDao = db.syncOutboxDao(),
            todayKey = dateKey,
            ownerKey = ownerKey,
            firebaseUid = uid,
            remoteDataSource = remote
        )
        repo.ensureSeeded(dateKey)
        repo.startRealtimeSync(backgroundScope)

        val originalBlock = db.wellnessDao().getBlocksForDateOnce(ownerKey, dateKey).first()
        val goalNode = db.goalTreeDao().getAllGoalNodesOnce(ownerKey).first()

        // Make remote fail, then update goalNode & delete originalBlock locally
        remote.failNextWritesWith = IOException("Offline")
        repo.updateGoalNode(goalNode.id, "Offline Edited Title", goalNode.fillHex, BlockIcon.fromKey(goalNode.iconKey))
        repo.deleteScheduleBlock(
            dateKey,
            com.example.data.model.ScheduleBlock(
                id = originalBlock.id,
                period = com.example.data.model.ClockPeriod.valueOf(originalBlock.periodName),
                start = originalBlock.startTime,
                end = originalBlock.endTime,
                label = originalBlock.label,
                fillHex = originalBlock.fillHex,
                icon = BlockIcon.fromKey(originalBlock.iconKey)
            )
        )

        // Remote listener emits stale snapshot containing old goalNode title and deleted originalBlock
        remote.goalNodesStream.emit(
            RemoteSnapshotBatch(
                items = listOf(goalNode.copy(title = "Stale Cloud Title")),
                hasPendingWrites = false,
                isFromCache = false
            )
        )
        remote.scheduleBlocksStream.emit(
            RemoteSnapshotBatch(
                items = listOf(originalBlock),
                hasPendingWrites = false,
                isFromCache = false
            )
        )
        delay(50)

        // Local Room must preserve edited title and keep deleted block deleted until manual sync pushes!
        assertEquals("Offline Edited Title", db.goalTreeDao().getGoalNodeById(goalNode.id, ownerKey)?.title)
        assertEquals(null, db.wellnessDao().getBlockById(ownerKey, originalBlock.id))

        repo.stopRealtimeSync()
    }

    @Test
    fun syncPendingChangesNow_preventsConcurrentDuplicateExecution() = runTest {
        val uid = "uid-mutex"
        val ownerKey = "google:$uid"
        val dateKey = "2026-12-18"
        val remote = StatefulFakeFirestoreDataSource(activeUid = uid)
        val repo = WellnessRepository(
            dao = db.wellnessDao(),
            goalDao = db.goalTreeDao(),
            syncOutboxDao = db.syncOutboxDao(),
            todayKey = dateKey,
            ownerKey = ownerKey,
            firebaseUid = uid,
            remoteDataSource = remote
        )
        repo.ensureSeeded(dateKey)

        remote.failNextWritesWith = IOException("Offline")
        repo.updateWater(dateKey, 2.0f)
        remote.failNextWritesWith = null
        remote.fetchBundleCalls.set(0)

        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        remote.fetchBundleEntered = entered
        remote.fetchBundleGate = gate

        val firstCall = async { repo.syncPendingChangesNow() }
        entered.await()
        val secondCall = async { repo.syncPendingChangesNow() }
        delay(30)

        // Second call returned immediately as no-op because Mutex was locked; only 1 bundle fetch started
        assertEquals(1, remote.fetchBundleCalls.get())
        gate.complete(Unit)

        assertTrue(firstCall.await().isSuccess)
        assertTrue(secondCall.await().isSuccess)
        assertEquals(1, remote.fetchBundleCalls.get())
    }

    @Test
    fun cloudSyncBannerButton_displaysIdleSyncingErrorAndHiddenStatesInCompose() {
        val clicks = AtomicInteger(0)
        var currentState by androidx.compose.runtime.mutableStateOf(ManualSyncUiState())

        composeRule.setContent {
            SketchbookTheme {
                CloudSyncBannerButton(
                    syncState = currentState,
                    onSyncClick = { clicks.incrementAndGet() }
                )
            }
        }

        // Hidden when clean
        composeRule.onNodeWithTag("manual_cloud_sync_button").assertDoesNotExist()

        // Visible with badge when dirty
        currentState = ManualSyncUiState(pendingCount = 3)
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manual_cloud_sync_button").assertIsDisplayed()
        composeRule.onNodeWithText("Sync Changes", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("manual_cloud_sync_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("manual_cloud_sync_button").performClick()
        assertEquals(1, clicks.get())

        // Syncing shows progress and blocks duplicate click
        currentState = ManualSyncUiState(pendingCount = 3, isSyncing = true, syncedSteps = 2, totalSteps = 4)
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Syncing…", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("manual_cloud_sync_progress", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("manual_cloud_sync_button").performClick()
        assertEquals(1, clicks.get())

        // Failure surfaces error message and allows retry click
        currentState = ManualSyncUiState(pendingCount = 3, isSyncing = false, errorMessage = "Offline error")
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manual_cloud_sync_error", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Offline error", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("manual_cloud_sync_button").performClick()
        assertEquals(2, clicks.get())

        // Success shows completion banner, then hides when reset
        currentState = ManualSyncUiState(pendingCount = 0, justSyncedSuccess = true)
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("All changes synced", useUnmergedTree = true).assertIsDisplayed()

        currentState = ManualSyncUiState()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manual_cloud_sync_button").assertDoesNotExist()
    }

    @Test
    fun migration9To10_createsPendingSyncChangesTableCleanly() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "migration_9_10_test.db"
        context.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(9) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `auth_session` (`id` INTEGER NOT NULL, `mode` TEXT NOT NULL, `activeLocalAccountId` TEXT, `activeGoogleUid` TEXT, `googleAvatarOverrideUri` TEXT, `googleUsernameOverride` TEXT, PRIMARY KEY(`id`))")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val rawDb = helper.writableDatabase
        WellnessDatabase.MIGRATION_9_10.migrate(rawDb)
        rawDb.execSQL(
            "INSERT INTO pending_sync_changes (ownerKey, entityType, entityId, operation, updatedAtMillis, lastError) " +
                "VALUES ('google:u1', 'GOAL_NODE', 'node-1', 'UPSERT', 1000, NULL)"
        )
        val cursor = rawDb.query("SELECT entityId, operation FROM pending_sync_changes WHERE ownerKey = 'google:u1'")
        assertTrue(cursor.moveToFirst())
        assertEquals("node-1", cursor.getString(0))
        assertEquals("UPSERT", cursor.getString(1))
        cursor.close()
        rawDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun automaticSync_staysHiddenDuringNormalAndTransientSync_andShowsOnlyWhenManualActionRequired() = runTest {
        val uid = "uid-auto-hidden"
        val ownerKey = "google:$uid"
        val dateKey = "2026-12-18"
        val remote = StatefulFakeFirestoreDataSource(activeUid = uid)

        val repo = WellnessRepository(
            dao = db.wellnessDao(),
            goalDao = db.goalTreeDao(),
            syncOutboxDao = db.syncOutboxDao(),
            todayKey = dateKey,
            ownerKey = ownerKey,
            firebaseUid = uid,
            remoteDataSource = remote
        )
        repo.ensureSeeded(dateKey)

        // Record every state emitted during automatic background sync operations.
        val observedVisibleStates = mutableListOf<ManualSyncUiState>()
        val observerJob = backgroundScope.launch {
            repo.manualSyncUiStateFlow.collect { state ->
                if (state.isVisible) {
                    observedVisibleStates += state
                }
            }
        }

        // 1. Slow/in-flight online write never flashes the sync indicator.
        // Subscribe directly and allow Room IO emissions without triggering runTest's
        // auto-advance on the coordinator's withTimeout(8_000L) coroutine.
        val writeEntered = CompletableDeferred<Unit>()
        val writeGate = CompletableDeferred<Unit>()
        remote.writeEntered = writeEntered
        remote.writeGate = writeGate

        val updateJob = async(kotlinx.coroutines.Dispatchers.IO) { repo.updateWater(dateKey, 1.0f) }
        writeEntered.await()
        val inFlightRow = db.syncOutboxDao().getPendingChangesOnce(ownerKey)
        assertTrue("Expected in-flight row in outbox", inFlightRow.isNotEmpty())
        assertTrue("Expected in-flight row to have no error yet", inFlightRow.all { it.lastError.isNullOrBlank() })
        writeGate.complete(Unit)
        updateJob.await()
        remote.writeEntered = null
        remote.writeGate = null
        val afterOnlineState = repo.manualSyncUiStateFlow.first()
        assertFalse("Expected hidden state after online sync, got: $afterOnlineState", afterOnlineState.isVisible)

        // 2. Transient Firestore ABORTED error retries silently without showing the indicator.
        remote.transientFailuresRemaining = 1
        remote.transientFailure = FirebaseFirestoreException(
            "Temporary contention",
            FirebaseFirestoreException.Code.ABORTED
        )
        repo.updateWater(dateKey, 1.25f)
        assertEquals(0, remote.transientFailuresRemaining)
        assertEquals(1.25f, remote.dayMetrics[dateKey]?.waterLiters)
        assertTrue(
            "Expected sync indicator to stay hidden during normal and transient auto sync, got: $observedVisibleStates",
            observedVisibleStates.isEmpty()
        )
        observerJob.cancel()

        // 3. Offline write fails -> indicator appears and requires manual sync.
        remote.failNextWritesWith = IOException("Simulated offline")
        val goalRes = repo.createGoalNode("Offline Goal", null, 0xFF5C8CE8L, BlockIcon.BOOK)
        val goalId = (goalRes as com.example.data.repository.GoalMutationResult.Success).id
        val failedState = repo.manualSyncUiStateFlow.first()
        assertTrue(failedState.isVisible)
        assertTrue(failedState.requiresManualSync)
        assertTrue(failedState.pendingCount >= 1)

        // 4. Re-editing the failed item while offline must keep the indicator steadily visible (no flicker off).
        val editObservedHidden = mutableListOf<ManualSyncUiState>()
        val editObserverJob = backgroundScope.launch {
            repo.manualSyncUiStateFlow.collect { state ->
                if (!state.isVisible) editObservedHidden += state
            }
        }
        repo.updateGoalNode(goalId, "Offline Goal Edited", 0xFF5C8CE8L, BlockIcon.CODE)
        delay(20)
        assertTrue("Indicator must not flicker hidden during re-edit of failed item", editObservedHidden.isEmpty())
        editObserverJob.cancel()

        // 5. Reconnecting and updating a *different* item leaves the failed goal requiring manual sync.
        remote.failNextWritesWith = null
        repo.updateWater(dateKey, 2.0f)
        val stillDirty = repo.manualSyncUiStateFlow.first()
        assertTrue(stillDirty.isVisible)
        assertTrue(stillDirty.requiresManualSync)

        // 6. Manual sync resolves remaining failed change and hides cleanly when success clears.
        val manualRes = repo.syncPendingChangesNow()
        assertTrue(manualRes.isSuccess)
        assertEquals("Offline Goal Edited", remote.goalNodes[goalId]?.title)
        repo.clearManualSyncSuccess()
        val afterClear = repo.manualSyncUiStateFlow.first()
        assertFalse(afterClear.isVisible)
        assertFalse(afterClear.requiresManualSync)
        assertEquals(0, afterClear.pendingCount)
    }

    private class StatefulFakeFirestoreDataSource(
        private val activeUid: String
    ) : FirestoreWellnessDataSource {
        override val isEnabled: Boolean = true
        var failNextWritesWith: Throwable? = null
        var transientFailure: Throwable? = null
        var transientFailuresRemaining: Int = 0
        var writeEntered: CompletableDeferred<Unit>? = null
        var writeGate: CompletableDeferred<Unit>? = null
        var forceCacheOnlyInitialBundle: Boolean = false
        var fetchBundleEntered: CompletableDeferred<Unit>? = null
        var fetchBundleGate: CompletableDeferred<Unit>? = null
        val fetchBundleCalls = AtomicInteger(0)

        var settings: UserWellnessSettingsDoc? = null
        val dayMetrics = LinkedHashMap<String, DayMetricsEntity>()
        val scheduleBlocks = LinkedHashMap<String, ScheduleBlockEntity>()
        val upcomingActivities = LinkedHashMap<String, UpcomingActivityEntity>()
        val goalsMap = LinkedHashMap<String, GoalEntity>()
        val goalNodes = LinkedHashMap<String, GoalNodeEntity>()
        val goalActivities = LinkedHashMap<String, GoalActivityEntity>()
        val scheduledActivities = LinkedHashMap<String, ScheduledActivityEntity>()

        val goalNodesStream = MutableSharedFlow<RemoteSnapshotBatch<GoalNodeEntity>>(extraBufferCapacity = 8)
        val scheduleBlocksStream = MutableSharedFlow<RemoteSnapshotBatch<ScheduleBlockEntity>>(extraBufferCapacity = 8)

        override fun verifyAuthenticatedUid(expectedUid: String): Result<String> =
            if (expectedUid == activeUid) Result.success(activeUid)
            else Result.failure(IllegalStateException("UID mismatch"))

        override suspend fun fetchInitialBundle(uid: String): Result<RemoteWellnessInitialBundle> {
            fetchBundleCalls.incrementAndGet()
            fetchBundleEntered?.complete(Unit)
            fetchBundleGate?.await()
            return Result.success(
                RemoteWellnessInitialBundle(
                    settings = settings,
                    dayMetrics = dayMetrics.values.toList(),
                    scheduleBlocks = scheduleBlocks.values.toList(),
                    upcomingActivities = upcomingActivities.values.toList(),
                    goals = goalsMap.values.toList(),
                    goalNodes = goalNodes.values.toList(),
                    goalActivities = goalActivities.values.toList(),
                    scheduledActivities = scheduledActivities.values.toList(),
                    isFromCache = forceCacheOnlyInitialBundle
                )
            )
        }

        override fun observeSettings(uid: String): Flow<RemoteSnapshotBatch<UserWellnessSettingsDoc>> = emptyFlow()
        override fun observeDayMetrics(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<DayMetricsEntity>> = emptyFlow()
        override fun observeScheduleBlocks(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduleBlockEntity>> = scheduleBlocksStream
        override fun observeUpcomingActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<UpcomingActivityEntity>> = emptyFlow()
        override fun observeGoals(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalEntity>> = emptyFlow()
        override fun observeGoalNodes(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalNodeEntity>> = goalNodesStream
        override fun observeGoalActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalActivityEntity>> = emptyFlow()
        override fun observeScheduledActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduledActivityEntity>> = emptyFlow()

        private suspend fun checkWrite(): Result<Unit>? {
            writeEntered?.complete(Unit)
            writeGate?.await()
            if (transientFailuresRemaining > 0 && transientFailure != null) {
                transientFailuresRemaining -= 1
                return Result.failure(transientFailure!!)
            }
            return failNextWritesWith?.let { Result.failure(it) }
        }

        override suspend fun upsertSettings(
            uid: String,
            metrics: DailyMetricsEntity,
            defaultGoalTreeSeeded: Boolean,
            defaultScheduleSeeded: Boolean
        ): Result<Unit> {
            checkWrite()?.let { return it }
            settings = UserWellnessSettingsDoc(
                id = "main",
                userId = uid,
                streakDays = metrics.streakDays,
                earnedUsd = metrics.earnedUsd,
                bedtimeMins = metrics.bedtimeMins,
                locationName = metrics.locationName,
                weeklyHolidaysCsv = metrics.weeklyHolidaysCsv,
                streakDailyRequirement = metrics.streakDailyRequirement,
                waterMaxLiters = metrics.waterMaxLiters.toDouble(),
                caffeineMax = metrics.caffeineMax,
                cigMax = metrics.cigMax,
                defaultGoalTreeSeeded = defaultGoalTreeSeeded,
                defaultScheduleSeeded = defaultScheduleSeeded
            )
            return Result.success(Unit)
        }

        override suspend fun upsertDayMetrics(uid: String, list: List<DayMetricsEntity>): Result<Unit> {
            checkWrite()?.let { return it }
            list.forEach { dayMetrics[it.dateKey] = it }
            return Result.success(Unit)
        }

        override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> {
            checkWrite()?.let { return it }
            blocks.forEach { scheduleBlocks[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun deleteScheduleBlocks(uid: String, blockIds: List<String>): Result<Unit> {
            checkWrite()?.let { return it }
            blockIds.forEach { scheduleBlocks.remove(it) }
            return Result.success(Unit)
        }

        override suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit> {
            checkWrite()?.let { return it }
            activities.forEach { upcomingActivities[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun deleteUpcomingActivities(uid: String, ids: List<String>): Result<Unit> {
            checkWrite()?.let { return it }
            ids.forEach { upcomingActivities.remove(it) }
            return Result.success(Unit)
        }

        override suspend fun upsertGoals(uid: String, goals: List<GoalEntity>): Result<Unit> {
            checkWrite()?.let { return it }
            goals.forEach { goalsMap[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun upsertGoalNodes(uid: String, nodes: List<GoalNodeEntity>): Result<Unit> {
            checkWrite()?.let { return it }
            nodes.forEach { goalNodes[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun deleteGoalNodes(uid: String, ids: List<String>): Result<Unit> {
            checkWrite()?.let { return it }
            ids.forEach { goalNodes.remove(it) }
            return Result.success(Unit)
        }

        override suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit> {
            checkWrite()?.let { return it }
            activities.forEach { goalActivities[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit> {
            checkWrite()?.let { return it }
            scheduled.forEach { scheduledActivities[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun deleteScheduledActivities(uid: String, ids: List<String>): Result<Unit> {
            checkWrite()?.let { return it }
            ids.forEach { scheduledActivities.remove(it) }
            return Result.success(Unit)
        }
    }
}

package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.focus.FocusIntervalKind
import com.example.data.focus.FocusSessionEngine
import com.example.data.focus.FocusSessionStatus
import com.example.data.focus.FocusTimeClock
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.notifications.AlarmSpecKind
import com.example.notifications.ScheduleNotificationScheduler
import com.example.ui.components.FocusModeScreen
import com.example.ui.components.computeFocusTimingMetrics
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FocusPauseResumeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeClock(
        var wallMs: Long,
        var elapsedMs: Long,
        var boot: Int? = 1
    ) : FocusTimeClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun bootCount(): Int? = boot
        fun advanceBoth(deltaMs: Long) {
            wallMs += deltaMs
            elapsedMs += deltaMs
        }
    }

    private fun epochOf(
        hour: Int,
        minute: Int,
        second: Int = 0,
        zoneId: ZoneId = ZoneId.of("UTC")
    ): Long = ZonedDateTime.of(
        LocalDateTime.of(2026, 12, 26, hour, minute, second),
        zoneId
    ).toInstant().toEpochMilli()

    private fun newInMemoryDb(): WellnessDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        WellnessDatabase::class.java
    ).allowMainThreadQueries().build()

    private suspend fun seedBlock(
        db: WellnessDatabase,
        ownerKey: String = "google:uid-pause",
        blockId: String = "2026-12-26_am-focus",
        startTime: String = "10:00",
        endTime: String = "10:30",
        label: String = "Deep Work",
        isManual: Boolean = false
    ) {
        db.wellnessDao().insertScheduleBlocks(
            listOf(
                ScheduleBlockEntity(
                    id = blockId,
                    dateKey = "2026-12-26",
                    periodName = "AM",
                    startTime = startTime,
                    endTime = endTime,
                    label = label,
                    fillHex = 0xFF8ABCE2L,
                    iconKey = "code",
                    isCompleted = false,
                    sortOrder = 0,
                    executionStatus = BlockExecutionStatus.SCHEDULED.name,
                    isManualFocus = isManual,
                    ownerKey = ownerKey
                )
            )
        )
    }

    private fun withUtcDefaultZone(block: () -> Unit) {
        val original = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun workedExample_multiplePauses_matchesExactFocusPausedWallClockAndTimeline() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val ownerKey = "google:uid-worked"
                val blockId = "2026-12-26_am-worked"
                val t1000 = epochOf(10, 0)
                val clock = FakeClock(wallMs = t1000, elapsedMs = 1_000_000L, boot = 7)
                seedBlock(db, ownerKey = ownerKey, blockId = blockId, startTime = "10:00", endTime = "10:30")
                val repo = WellnessRepository(
                    dao = db.wellnessDao(),
                    goalDao = db.goalTreeDao(),
                    syncOutboxDao = db.syncOutboxDao(),
                    ownerKey = ownerKey,
                    firebaseUid = "uid-worked",
                    remoteDataSource = NoOpFirestoreWellnessDataSource,
                    todayKey = "2026-12-26",
                    database = db,
                    focusClock = clock
                )

                // 10:00 Start
                val started = repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                assertNotNull(started)

                // 10:00 -> 10:10 Focus (10m) then Pause
                clock.advanceBoth(10 * 60_000L)
                val p1 = repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                assertTrue(p1!!.isFocusPaused)

                // Check metrics mid-pause at 10:12 (2m paused so far, countdown frozen at 20:00 remaining)
                clock.advanceBoth(2 * 60_000L)
                val midPauseSession = repo.getFocusSessionForBlockOnce(blockId)!!
                val midPauseMetrics = FocusSessionEngine.computeMetrics(midPauseSession, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(FocusSessionStatus.PAUSED, midPauseMetrics.status)
                assertEquals(10 * 60_000L, midPauseMetrics.trackedActiveFocusMs)
                assertEquals(20 * 60_000L, midPauseMetrics.remainingFocusMs)
                assertEquals(2 * 60_000L, midPauseMetrics.totalPausedMs)
                assertEquals(12 * 60_000L, midPauseMetrics.elapsedWallMs)

                // 10:15 Resume (5m total pause 1)
                clock.advanceBoth(3 * 60_000L)
                val r1 = repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                assertFalse(r1!!.isFocusPaused)

                // 10:15 -> 10:23 Focus (8m) then Pause 2
                clock.advanceBoth(8 * 60_000L)
                val p2 = repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                assertTrue(p2!!.isFocusPaused)

                // 10:23 -> 10:30 Paused (7m) then Resume 2
                clock.advanceBoth(7 * 60_000L)
                val r2 = repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                assertFalse(r2!!.isFocusPaused)

                // 10:30 -> 10:42 Focus (12m) -> Complete at 10:42
                clock.advanceBoth(12 * 60_000L)
                val completedBlock = repo.completeScheduleBlock(
                    dateKey = "2026-12-26",
                    blockId = blockId,
                    actualStopMins24 = 10 * 60 + 42,
                    nowEpochMillis = clock.wallMs,
                    nowElapsedRealtimeMs = clock.elapsedMs
                )
                assertNotNull(completedBlock)
                assertEquals("10:00", completedBlock!!.start)
                assertEquals("10:42", completedBlock.end)
                assertTrue(completedBlock.isCompleted)

                val finalSession = repo.getFocusSessionForBlockOnce(blockId)!!
                val finalMetrics = FocusSessionEngine.computeMetrics(finalSession, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(FocusSessionStatus.COMPLETED, finalSession.status)
                assertEquals(30 * 60_000L, finalSession.plannedDurationMs)
                assertEquals(30 * 60_000L, finalSession.accumulatedFocusMs)
                assertEquals(12 * 60_000L, finalSession.totalPausedMs)
                assertEquals(42 * 60_000L, finalMetrics.elapsedWallMs)
                assertEquals(t1000, finalSession.firstStartWallMs)
                assertEquals(epochOf(10, 42), finalSession.endWallMs)
                assertEquals(0L, finalMetrics.remainingFocusMs)
                assertTrue(finalMetrics.isTargetReached)

                // Verify exact chronological 5-segment timeline
                assertEquals(5, finalMetrics.timelineSegments.size)
                assertEquals(
                    listOf(
                        FocusIntervalKind.FOCUS to 10 * 60_000L,
                        FocusIntervalKind.PAUSE to 5 * 60_000L,
                        FocusIntervalKind.FOCUS to 8 * 60_000L,
                        FocusIntervalKind.PAUSE to 7 * 60_000L,
                        FocusIntervalKind.FOCUS to 12 * 60_000L
                    ),
                    finalMetrics.timelineSegments.map { it.kind to it.durationMs }
                )
                assertEquals(0f, finalMetrics.timelineSegments.first().fractionStart, 0.0001f)
                assertEquals(1f, finalMetrics.timelineSegments.last().fractionEnd, 0.0001f)
                for (i in 0 until finalMetrics.timelineSegments.size - 1) {
                    assertEquals(
                        finalMetrics.timelineSegments[i].fractionEnd,
                        finalMetrics.timelineSegments[i + 1].fractionStart,
                        0.0001f
                    )
                }
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun regularScheduledBlock_pauseFreezesCountdownAndRing_evenPastScheduledEnd() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val ownerKey = "google:uid-sched-pause"
                val blockId = "2026-12-26_am-regular"
                val clock = FakeClock(wallMs = epochOf(10, 0), elapsedMs = 500_000L, boot = 3)
                seedBlock(db, ownerKey = ownerKey, blockId = blockId, startTime = "10:00", endTime = "10:30")
                val repo = WellnessRepository(
                    dao = db.wellnessDao(),
                    ownerKey = ownerKey,
                    todayKey = "2026-12-26",
                    database = db,
                    focusClock = clock
                )

                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                clock.advanceBoth(5 * 60_000L) // 10:05
                val pausedBlock = repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)!!
                val session = repo.getFocusSessionForBlockOnce(blockId)!!

                // Move far past the original 10:30 scheduled end time while still paused!
                clock.advanceBoth(35 * 60_000L) // 10:40
                val m = computeFocusTimingMetrics(
                    block = pausedBlock,
                    nowHours24 = 10,
                    nowMinutes = 40,
                    nowSeconds = 0,
                    nowEpochMillis = clock.wallMs,
                    scheduledDateKey = "2026-12-26",
                    zoneId = ZoneId.of("UTC"),
                    focusSession = session,
                    nowElapsedRealtimeMs = clock.elapsedMs,
                    currentBootCount = clock.boot
                )
                assertTrue(m.isPaused)
                assertEquals(5 * 60, m.elapsedSeconds)
                assertEquals(25 * 60, m.remainingSeconds)
                assertEquals(25f / 30f, m.remainingFraction, 0.0001f)
                assertEquals(35 * 60, m.totalPausedSeconds)
                assertEquals(40 * 60, m.wallElapsedSeconds)

                // Even without FocusSession attached, legacy fallback still freezes when isFocusPaused = true
                val fallback = computeFocusTimingMetrics(
                    block = pausedBlock,
                    nowHours24 = 10,
                    nowMinutes = 40,
                    nowSeconds = 0,
                    nowEpochMillis = clock.wallMs,
                    scheduledDateKey = "2026-12-26",
                    zoneId = ZoneId.of("UTC")
                )
                assertEquals(5 * 60, fallback.elapsedSeconds)
                assertEquals(25 * 60, fallback.remainingSeconds)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun pauseAndProcessDeathRecovery_andPostRebootRecovery_preserveExactState() = withUtcDefaultZone {
        runBlocking {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "focus_recovery_${UUID.randomUUID()}.db"
            val ownerKey = "google:uid-recover"
            val blockId = "2026-12-26_am-recover"
            val clock = FakeClock(wallMs = epochOf(10, 0), elapsedMs = 200_000L, boot = 10)

            // Phase 1: Start, focus 5m, pause, then close DB (simulating process kill while paused)
            val db1 = Room.databaseBuilder(ctx, WellnessDatabase::class.java, dbName).allowMainThreadQueries().build()
            seedBlock(db1, ownerKey = ownerKey, blockId = blockId, startTime = "10:00", endTime = "10:30")
            val repo1 = WellnessRepository(
                dao = db1.wellnessDao(),
                ownerKey = ownerKey,
                todayKey = "2026-12-26",
                database = db1,
                focusClock = clock
            )
            repo1.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
            clock.advanceBoth(5 * 60_000L) // 10:05
            repo1.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
            db1.close()

            // Phase 2: Simulate reboot (bootCount 10 -> 11, elapsedRealtime resets to 10_000L) 15 minutes later (10:20)
            clock.wallMs += 15 * 60_000L // 10:20
            clock.elapsedMs = 10_000L
            clock.boot = 11

            val db2 = Room.databaseBuilder(ctx, WellnessDatabase::class.java, dbName).allowMainThreadQueries().build()
            try {
                val repo2 = WellnessRepository(
                    dao = db2.wellnessDao(),
                    ownerKey = ownerKey,
                    todayKey = "2026-12-26",
                    database = db2,
                    focusClock = clock
                )
                val recovered = repo2.getFocusSessionForBlockOnce(blockId)!!
                val recoveredMetrics = FocusSessionEngine.computeMetrics(recovered, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(FocusSessionStatus.PAUSED, recovered.status)
                assertEquals(5 * 60_000L, recoveredMetrics.trackedActiveFocusMs)
                assertEquals(25 * 60_000L, recoveredMetrics.remainingFocusMs)
                assertEquals(15 * 60_000L, recoveredMetrics.totalPausedMs)

                // Resume after reboot -> focus 2m -> verify active time is 7m (not reset!)
                repo2.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                clock.advanceBoth(2 * 60_000L)
                val afterResume = repo2.getFocusSessionForBlockOnce(blockId)!!
                val resumedMetrics = FocusSessionEngine.computeMetrics(afterResume, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(FocusSessionStatus.RUNNING, afterResume.status)
                assertEquals(7 * 60_000L, resumedMetrics.trackedActiveFocusMs)
                assertEquals(23 * 60_000L, resumedMetrics.remainingFocusMs)
                assertEquals(15 * 60_000L, resumedMetrics.totalPausedMs)
            } finally {
                db2.close()
                ctx.deleteDatabase(dbName)
            }
        }
    }

    @Test
    fun deviceClockChangeWhileRunning_monotonicClockPreventsJump() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val ownerKey = "google:uid-clockjump"
                val blockId = "2026-12-26_am-jump"
                val clock = FakeClock(wallMs = epochOf(10, 0), elapsedMs = 1_000_000L, boot = 5)
                seedBlock(db, ownerKey = ownerKey, blockId = blockId, startTime = "10:00", endTime = "10:30")
                val repo = WellnessRepository(
                    dao = db.wellnessDao(),
                    ownerKey = ownerKey,
                    todayKey = "2026-12-26",
                    database = db,
                    focusClock = clock
                )

                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)

                // User moves device clock FORWARD by 2 hours while only 3 real minutes elapsed!
                clock.wallMs += 2 * 60 * 60_000L
                clock.elapsedMs += 3 * 60_000L
                val sForward = repo.getFocusSessionForBlockOnce(blockId)!!
                val mForward = FocusSessionEngine.computeMetrics(sForward, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(3 * 60_000L, mForward.trackedActiveFocusMs)
                assertEquals(27 * 60_000L, mForward.remainingFocusMs)

                // User moves device clock BACKWARD by 3 hours while 2 more real minutes elapsed!
                clock.wallMs -= 3 * 60 * 60_000L
                clock.elapsedMs += 2 * 60_000L
                val mBackward = FocusSessionEngine.computeMetrics(sForward, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(5 * 60_000L, mBackward.trackedActiveFocusMs)
                assertEquals(25 * 60_000L, mBackward.remainingFocusMs)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun rapidPauseResumeToggles_andDuplicateCompletion_andCompleteWhilePaused() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val ownerKey = "google:uid-rapid"
                val blockId = "2026-12-26_am-rapid"
                val clock = FakeClock(wallMs = epochOf(10, 0), elapsedMs = 100_000L, boot = 2)
                seedBlock(db, ownerKey = ownerKey, blockId = blockId, startTime = "10:00", endTime = "10:30")
                val repo = WellnessRepository(
                    dao = db.wellnessDao(),
                    ownerKey = ownerKey,
                    todayKey = "2026-12-26",
                    database = db,
                    focusClock = clock
                )

                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                // 10 rapid alternating toggles (5 pause + 5 resume)
                repeat(10) { idx ->
                    clock.advanceBoth(1_000L)
                    repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                    val s = repo.getFocusSessionForBlockOnce(blockId)!!
                    assertEquals(if (idx % 2 == 0) FocusSessionStatus.PAUSED else FocusSessionStatus.RUNNING, s.status)
                }
                val afterToggles = repo.getFocusSessionForBlockOnce(blockId)!!
                // 1 initial FOCUS + 10 transitions = 11 strictly alternating segments
                assertEquals(11, afterToggles.intervals.size)
                afterToggles.intervals.forEachIndexed { idx, interval ->
                    val expectedKind = if (idx % 2 == 0) FocusIntervalKind.FOCUS else FocusIntervalKind.PAUSE
                    assertEquals(expectedKind, interval.kind)
                    if (idx < afterToggles.intervals.lastIndex) {
                        assertNotNull("Closed interval $idx must have endWallMs", interval.endWallMs)
                    } else {
                        assertNull("Last interval must stay open while active", interval.endWallMs)
                    }
                }

                // Pause, wait 8 minutes, then complete while paused -> paused 8m must NOT count as focus!
                clock.advanceBoth(55_000L) // 1m total active across 6 focus intervals (5x1s + 55s = 60s)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                clock.advanceBoth(8 * 60_000L)
                repo.completeScheduleBlock("2026-12-26", blockId, nowEpochMillis = clock.wallMs, nowElapsedRealtimeMs = clock.elapsedMs)
                val completed1 = repo.getFocusSessionForBlockOnce(blockId)!!
                val expectedFocusMs = 60_000L // 6 focus intervals (5x1s + 55s = 60s)
                val expectedPausedMs = 5 * 1_000L + 8 * 60_000L
                assertEquals(expectedFocusMs, completed1.accumulatedFocusMs)
                assertEquals(expectedPausedMs, completed1.totalPausedMs)
                val countAfterFirstComplete = completed1.intervals.size
                val endAfterFirstComplete = completed1.endWallMs

                // Duplicate completion attempt + pause after completion must be strict no-ops
                clock.advanceBoth(5 * 60_000L)
                repo.completeScheduleBlock("2026-12-26", blockId, nowEpochMillis = clock.wallMs, nowElapsedRealtimeMs = clock.elapsedMs)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                val completed2 = repo.getFocusSessionForBlockOnce(blockId)!!
                assertEquals(FocusSessionStatus.COMPLETED, completed2.status)
                assertEquals(endAfterFirstComplete, completed2.endWallMs)
                assertEquals(countAfterFirstComplete, completed2.intervals.size)
                assertEquals(expectedFocusMs, completed2.accumulatedFocusMs)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun schedulerAndViewModel_doNotTriggerEndWarningWhilePaused() = withUtcDefaultZone {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val db = Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext<Context>(),
                    WellnessDatabase::class.java
                )
                    .allowMainThreadQueries()
                    .setQueryExecutor { it.run() }
                    .setTransactionExecutor { it.run() }
                    .build()
                try {
                    val ownerKey = "google:uid-alarm"
                    val blockId = "2026-12-26_am-alarm"
                    val clock = FakeClock(wallMs = epochOf(10, 0), elapsedMs = 10_000L, boot = 1)
                    seedBlock(db, ownerKey = ownerKey, blockId = blockId, startTime = "10:00", endTime = "10:30")
                    val repo = WellnessRepository(
                        dao = db.wellnessDao(),
                        goalDao = db.goalTreeDao(),
                        ownerKey = ownerKey,
                        todayKey = "2026-12-26",
                        database = db,
                        focusClock = clock
                    )
                    repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                    clock.advanceBoth(5 * 60_000L)
                    val pausedBlock = repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)!!

                    // Scheduler emits zero END_WARNING alarms for paused block even past scheduled end time!
                    val specs = ScheduleNotificationScheduler.computeNextAlarmSpecs(
                        nowMillis = epochOf(10, 29, 30),
                        zoneId = ZoneId.of("UTC"),
                        todayKey = "2026-12-26",
                        tomorrowKey = "2026-12-27",
                        blocksByDate = mapOf("2026-12-26" to listOf(pausedBlock))
                    )
                    assertTrue(specs.none { it.kind == AlarmSpecKind.END_WARNING })

                    // ViewModel does not fire end prompt while paused or past 10:30 scheduled end
                    val vm = WellnessViewModel(
                        repository = repo,
                        aiRepository = PlaceholderAiCoachRepository(),
                        initialToday = LocalDate.of(2026, 12, 26),
                        enableClockTicker = false
                    )
                    advanceUntilIdle()
                    vm.evaluateSchedulingForTest(
                        now = LocalDateTime.of(2026, 12, 26, 10, 35),
                        epochMillis = epochOf(10, 35)
                    )
                    advanceUntilIdle()
                    assertNull(vm.uiState.value.activeEndPrompt)
                } finally {
                    db.close()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun offlinePauseAndResume_updatesRoomImmediatelyWhileCloudHangs() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val hangGate = CompletableDeferred<Unit>()
                val slowRemote = object : FirestoreWellnessDataSource by NoOpFirestoreWellnessDataSource {
                    override val isEnabled: Boolean = true
                    override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> {
                        hangGate.await()
                        return Result.success(Unit)
                    }
                }
                val ownerKey = "google:uid-offline-pause"
                val blockId = "2026-12-26_am-offline"
                val clock = FakeClock(wallMs = epochOf(10, 0), elapsedMs = 50_000L, boot = 1)
                seedBlock(db, ownerKey = ownerKey, blockId = blockId, startTime = "10:00", endTime = "10:30")
                val repo = WellnessRepository(
                    dao = db.wellnessDao(),
                    syncOutboxDao = db.syncOutboxDao(),
                    ownerKey = ownerKey,
                    firebaseUid = "uid-offline-pause",
                    remoteDataSource = slowRemote,
                    todayKey = "2026-12-26",
                    database = db,
                    focusClock = clock
                )

                // Seed session directly, then pause while Firestore hangs indefinitely.
                repo.getFocusSessionForBlockOnce(blockId)
                clock.advanceBoth(2 * 60_000L)
                val paused = withTimeout(1_500L) {
                    repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                }
                assertNotNull(paused)
                assertTrue(paused!!.isFocusPaused)
                val pending = db.syncOutboxDao().getPendingChangesOnce(ownerKey)
                assertTrue(pending.any { it.entityType == PendingSyncEntityType.SCHEDULE_BLOCK && it.entityId == blockId })
                hangGate.complete(Unit)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun migration14To15_createsFocusTablesAndPreservesExistingBlocks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_14_15_${UUID.randomUUID()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(14) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE `schedule_blocks` (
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
                            INSERT INTO `schedule_blocks` VALUES (
                                'b1', '2026-12-26', 'AM', '10:00', '10:30', 'Deep Work', 4287282402,
                                'code', 0, 0, 'IN_PROGRESS', 1000, 60000, 0, 1, 0, 0, NULL, NULL, NULL, 'owner1'
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val sqliteDb = helper.writableDatabase
            WellnessDatabase.MIGRATION_14_15.migrate(sqliteDb)

            // Existing schedule block preserved
            sqliteDb.query("SELECT label, focusElapsedMs FROM schedule_blocks WHERE ownerKey='owner1' AND id='b1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Deep Work", c.getString(0))
                assertEquals(60000L, c.getLong(1))
            }

            // New tables exist and unique index on (ownerKey, blockId) rejects duplicates
            sqliteDb.execSQL(
                """
                INSERT INTO `focus_sessions` VALUES (
                    'fs-b1', 'b1', '2026-12-26', 'RUNNING', 1800000, 0, 0, 0, 1000, NULL, 1000, 500, 1, 1000, 'owner1'
                )
                """.trimIndent()
            )
            var duplicateBlocked = false
            try {
                sqliteDb.execSQL(
                    """
                    INSERT INTO `focus_sessions` VALUES (
                        'fs-b1-dup', 'b1', '2026-12-26', 'RUNNING', 1800000, 0, 0, 0, 1000, NULL, 1000, 500, 1, 1000, 'owner1'
                    )
                    """.trimIndent()
                )
            } catch (_: android.database.sqlite.SQLiteConstraintException) {
                duplicateBlocked = true
            }
            assertTrue("Unique index on focus_sessions(ownerKey, blockId) must reject duplicates", duplicateBlocked)
            sqliteDb.query("SELECT COUNT(*) FROM focus_intervals").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun composeUi_displaysPausedIndicatorFrozenTimerSingleStartEndAndTimelineGaps() = withUtcDefaultZone {
        val zone = ZoneId.of("UTC")
        val block = ScheduleBlock(
            id = "2026-12-26_am-ui",
            period = ClockPeriod.AM,
            start = "10:00",
            end = "10:30",
            label = "Write Spec",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.BOOK,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = null,
            focusElapsedMs = 10 * 60_000L,
            isFocusPaused = true,
            dateKey = "2026-12-26"
        )
        val session = com.example.data.focus.FocusSession(
            sessionId = "fs-${block.id}",
            blockId = block.id,
            dateKey = "2026-12-26",
            status = FocusSessionStatus.PAUSED,
            plannedDurationMs = 30 * 60_000L,
            initialFocusMs = 0L,
            accumulatedFocusMs = 10 * 60_000L,
            totalPausedMs = 5 * 60_000L,
            firstStartWallMs = epochOf(10, 0, zoneId = zone),
            endWallMs = null,
            activeSegmentStartWallMs = epochOf(10, 15, zoneId = zone),
            activeSegmentStartElapsedRealtimeMs = 1_000_000L,
            activeSegmentBootCount = 1,
            intervals = listOf(
                com.example.data.focus.FocusInterval("i0", "fs-${block.id}", block.id, FocusIntervalKind.FOCUS, epochOf(10, 0), epochOf(10, 10), 100_000L, 700_000L, 0),
                com.example.data.focus.FocusInterval("i1", "fs-${block.id}", block.id, FocusIntervalKind.PAUSE, epochOf(10, 10), epochOf(10, 15), 700_000L, 1_000_000L, 1),
                com.example.data.focus.FocusInterval("i2", "fs-${block.id}", block.id, FocusIntervalKind.PAUSE, epochOf(10, 15), null, 1_000_000L, null, 2)
            )
        )
        val nowMs = epochOf(10, 22, zoneId = zone)
        val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
        composeTestRule.setContent {
            SketchbookTheme {
                FocusModeScreen(
                    block = block,
                    nowHours24 = zdt.hour,
                    nowMinutes = zdt.minute,
                    nowSeconds = zdt.second,
                    nowMins24 = zdt.hour * 60 + zdt.minute,
                    nowEpochMillis = nowMs,
                    amBlocks = listOf(block),
                    pmBlocks = emptyList(),
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    sleepBoundaryMins24 = 22 * 60 + 30,
                    activeAmbientSound = null,
                    onTogglePause = {},
                    onStopFinish = {},
                    onSelectAmbientSound = {},
                    onMinimize = {},
                    scheduledDateKey = "2026-12-26",
                    zoneId = zone,
                    focusSession = session,
                    nowElapsedRealtimeMs = 1_420_000L, // +7m into ongoing pause -> 12m total paused
                    currentBootCount = 1
                )
            }
        }

        composeTestRule.onNodeWithTag("focus_status_pill").assertIsDisplayed()
        composeTestRule.onNodeWithText("Paused").assertIsDisplayed()
        composeTestRule.onNodeWithText("Session Paused").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_start_end_text").assertTextContains("Start: 10:00  •  End: 10:42")
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:20:00")
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 20f / 30f, range = 0f..1f))
        composeTestRule.onNodeWithTag("focus_timeline_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_total_paused_text").assertTextContains("Paused 12m")
        composeTestRule.onNodeWithContentDescription("Resume Focus").assertIsDisplayed()
    }
}

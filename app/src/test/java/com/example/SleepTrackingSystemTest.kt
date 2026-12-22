package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.auth.ActiveAuthUser
import com.example.auth.AuthMode
import com.example.ui.viewmodel.AuthUiFeedback
import com.example.data.local.DayMetricsEntity
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.PendingSyncOperation
import com.example.data.local.SleepRecordEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.ClockPeriod
import com.example.data.model.DailyMetrics
import com.example.data.model.ScheduleImpact
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.RemoteWellnessInitialBundle
import com.example.data.repository.WellnessRepository
import com.example.data.sleep.SleepActivityMonitor
import com.example.data.sleep.SleepConfidence
import com.example.data.sleep.SleepDetectionEngine
import com.example.data.sleep.SleepDetectionSource
import com.example.data.sleep.SleepRecord
import com.example.data.sleep.SleepSystemEvent
import com.example.data.sleep.SleepSystemEventType
import com.example.data.sleep.SleepTrackerState
import com.example.data.sleep.SleepTrackerStateStore
import com.example.data.sleep.SleepTrackingPhase
import com.example.data.sleep.computeSleepArcsForDate
import com.example.data.sleep.computeSleepPeriodReport
import com.example.ui.components.AnalogScheduleClockFace
import com.example.ui.components.HeroCoinClockSection
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.components.clipSleepArcsForFace
import com.example.ui.screens.ProfileScreen
import com.example.ui.stats.SleepReportSection
import com.example.ui.stats.StatsAnalyticsEngine
import com.example.ui.stats.StatsReportPeriod
import com.example.ui.stats.StatsScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SleepTrackingSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("UTC")

    private fun epoch(dateTimeIso: String, targetZone: ZoneId = zone): Long =
        LocalDateTime.parse(dateTimeIso).atZone(targetZone).toInstant().toEpochMilli()

    // =========================================================================
    // REQUIRED SCENARIOS (1–5) FOR OS LOCK/UNLOCK DAILY CYCLE
    // =========================================================================

    @Test
    fun scenario1a_lockedBefore10pmUnlockedAfter10pmShortGapEmitsNoRecord() {
        val lockBefore10 = epoch("2026-12-20T21:30:00")
        val unlockAfter10 = epoch("2026-12-20T22:30:00") // 1h < 3h minimum
        val sleepLock = epoch("2026-12-20T23:00:00")
        val morningWake = epoch("2026-12-21T07:00:00")

        var state = SleepTrackerState(trackingStartMins = 22 * 60)
        // Lock before 22:00 while waiting for cycle start
        state = SleepDetectionEngine.onPhoneLocked(state, lockBefore10, zoneId = zone)
        assertEquals(lockBefore10, state.preWindowLockEpochMs)

        // Unlock at 22:30 promotes the pre-window lock, sees 1h < 3h, emits NO record and stays ACTIVE_NO_LOCK
        val shortResult = SleepDetectionEngine.onPhoneUnlocked(state, unlockAfter10, zoneId = zone)
        assertNull(shortResult.detectedRecord)
        assertEquals(SleepTrackingPhase.ACTIVE_NO_LOCK, shortResult.state.phase)
        assertNull(shortResult.state.preWindowLockEpochMs)

        // Subsequent real sleep lock at 23:00 -> unlock at 07:00 records 8h cleanly
        val lockedState = SleepDetectionEngine.onPhoneLocked(shortResult.state, sleepLock, zoneId = zone)
        val wakeResult = SleepDetectionEngine.onPhoneUnlocked(lockedState, morningWake, zoneId = zone)
        val rec = wakeResult.detectedRecord
        assertNotNull(rec)
        assertEquals("2026-12-21", rec!!.dateKey)
        assertEquals(sleepLock, rec.bedtimeEpochMs)
        assertEquals(morningWake, rec.wakeEpochMs)
        assertEquals(480, rec.durationMinutes)
        assertEquals(SleepTrackingPhase.COMPLETED_FOR_CYCLE, wakeResult.state.phase)
    }

    @Test
    fun scenario1b_lockedBefore10pmUnlockedNextMorningRecordsFullSleep() {
        val lockBefore10 = epoch("2026-12-20T21:30:00")
        val wakeNextMorning = epoch("2026-12-21T06:30:00") // 9h overnight

        var state = SleepTrackerState(trackingStartMins = 22 * 60)
        state = SleepDetectionEngine.onPhoneLocked(state, lockBefore10, zoneId = zone)
        val result = SleepDetectionEngine.onPhoneUnlocked(state, wakeNextMorning, zoneId = zone)

        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals("2026-12-21", rec!!.dateKey)
        assertEquals(lockBefore10, rec.bedtimeEpochMs)
        assertEquals(wakeNextMorning, rec.wakeEpochMs)
        assertEquals(540, rec.durationMinutes)
        assertEquals(SleepTrackingPhase.COMPLETED_FOR_CYCLE, result.state.phase)
    }

    @Test
    fun scenario2_locked11pmUnlocked7amRecordsOvernightAndCompletesCycle() {
        val lock11pm = epoch("2026-12-19T23:00:00")
        val alarm7am = epoch("2026-12-20T07:00:00")
        val unlock7am = epoch("2026-12-20T07:00:00")

        var state = SleepTrackerState(trackingStartMins = 22 * 60)
        state = SleepDetectionEngine.onPhoneLocked(state, lock11pm, reportedAlarmEpochMs = alarm7am, zoneId = zone)
        assertEquals(SleepTrackingPhase.ACTIVE_LOCKED, state.phase)
        assertEquals(lock11pm, state.lastLockEpochMs)

        val result = SleepDetectionEngine.onPhoneUnlocked(state, unlock7am, reportedAlarmEpochMs = null, zoneId = zone)
        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals("2026-12-20", rec!!.dateKey)
        assertEquals(lock11pm, rec.bedtimeEpochMs)
        assertEquals(unlock7am, rec.wakeEpochMs)
        assertEquals(480, rec.durationMinutes)
        assertEquals(SleepDetectionSource.ALARM_AND_INTERACTION, rec.source)
        assertEquals(SleepConfidence.HIGH, rec.confidence)
        assertEquals(SleepTrackingPhase.COMPLETED_FOR_CYCLE, result.state.phase)

        // Verify midnight split on daily clock arcs
        val prevArcs = computeSleepArcsForDate(listOf(rec), "2026-12-19", zone)
        assertEquals(1, prevArcs.size)
        assertEquals(23 * 60, prevArcs[0].startMins24)
        assertEquals(1440, prevArcs[0].endMins24)

        val wakeArcs = computeSleepArcsForDate(listOf(rec), "2026-12-20", zone)
        assertEquals(1, wakeArcs.size)
        assertEquals(0, wakeArcs[0].startMins24)
        assertEquals(7 * 60, wakeArcs[0].endMins24)
    }

    @Test
    fun scenario3_multipleDaytimeLocksAndUnlocksCreateZeroRecordsUntilNextStartTime() {
        val bedtime = epoch("2026-12-19T23:00:00")
        val wake = epoch("2026-12-20T07:00:00")

        var state = SleepTrackerState(trackingStartMins = 22 * 60)
        state = SleepDetectionEngine.onPhoneLocked(state, bedtime, zoneId = zone)
        val wakeResult = SleepDetectionEngine.onPhoneUnlocked(state, wake, zoneId = zone)
        assertNotNull(wakeResult.detectedRecord)
        state = wakeResult.state
        assertEquals(SleepTrackingPhase.COMPLETED_FOR_CYCLE, state.phase)

        // Daytime long lock #1: 09:00 -> 12:30 (3.5h)
        state = SleepDetectionEngine.onPhoneLocked(state, epoch("2026-12-20T09:00:00"), zoneId = zone)
        val day1 = SleepDetectionEngine.onPhoneUnlocked(state, epoch("2026-12-20T12:30:00"), zoneId = zone)
        assertNull(day1.detectedRecord)
        assertEquals(SleepTrackingPhase.COMPLETED_FOR_CYCLE, day1.state.phase)

        // Daytime long lock #2: 14:00 -> 17:30 (3.5h)
        state = SleepDetectionEngine.onPhoneLocked(day1.state, epoch("2026-12-20T14:00:00"), zoneId = zone)
        val day2 = SleepDetectionEngine.onPhoneUnlocked(state, epoch("2026-12-20T17:30:00"), zoneId = zone)
        assertNull(day2.detectedRecord)
        assertEquals(SleepTrackingPhase.COMPLETED_FOR_CYCLE, day2.state.phase)

        // At next 22:00, tracking reactivates cleanly for the new cycle
        val reactivated = SleepDetectionEngine.advanceCycleIfNeeded(
            day2.state,
            epoch("2026-12-20T22:00:00"),
            zoneId = zone
        )
        assertEquals(SleepTrackingPhase.ACTIVE_NO_LOCK, reactivated.phase)
        assertEquals("2026-12-20", reactivated.activeCycleKey)
    }

    @Test
    fun scenario4_appClosedOvernightRecoversRealLockUnlockEventsAndIgnoresAppOpenTime() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val initialState = SleepTrackerState(trackingStartMins = 22 * 60)
        SleepTrackerStateStore.save(ctx, initialState, commitSync = true)

        val lock11pm = epoch("2026-12-19T23:00:00")
        val unlock7am = epoch("2026-12-20T07:00:00")
        val appOpen930am = epoch("2026-12-20T09:30:00")

        // Replay OS events gathered while app was completely killed overnight
        val replay = SleepDetectionEngine.replaySystemEvents(
            state = initialState,
            events = listOf(
                SleepSystemEvent(SleepSystemEventType.LOCK, lock11pm),
                SleepSystemEvent(SleepSystemEventType.UNLOCK, unlock7am)
            ),
            reportedAlarmEpochMs = null,
            zoneId = zone
        )
        assertEquals(1, replay.detectedRecords.size)
        val rec = replay.detectedRecords.single()
        assertEquals(lock11pm, rec.bedtimeEpochMs)
        assertEquals(unlock7am, rec.wakeEpochMs) // NOT 09:30 app open time!
        assertEquals(480, rec.durationMinutes)

        // Replaying the same events again is idempotent (0 duplicates)
        val duplicateReplay = SleepDetectionEngine.replaySystemEvents(
            state = replay.state,
            events = listOf(
                SleepSystemEvent(SleepSystemEventType.LOCK, lock11pm),
                SleepSystemEvent(SleepSystemEventType.UNLOCK, unlock7am)
            ),
            reportedAlarmEpochMs = null,
            zoneId = zone
        )
        assertTrue(duplicateReplay.detectedRecords.isEmpty())

        // Opening the app later at 09:30 with no lock/unlock events NEVER fabricates sleep
        val detectedOnOpen = mutableListOf<SleepRecord>()
        val monitor = SleepActivityMonitor(ctx) { detectedOnOpen.add(it) }
        try {
            SleepTrackerStateStore.save(
                ctx,
                SleepTrackerState(
                    trackingStartMins = 22 * 60,
                    phase = SleepTrackingPhase.ACTIVE_LOCKED,
                    activeCycleKey = "2026-12-19",
                    lastLockEpochMs = lock11pm
                ),
                commitSync = true
            )
            monitor.onAppForegrounded(nowEpochMs = appOpen930am)
            assertTrue(detectedOnOpen.isEmpty())
            val stateAfterOpen = SleepTrackerStateStore.load(ctx)
            // Lock anchor untouched; app open did NOT finalize sleep at 09:30!
            assertEquals(lock11pm, stateAfterOpen.lastLockEpochMs)
            assertEquals(SleepTrackingPhase.ACTIVE_LOCKED, stateAfterOpen.phase)
        } finally {
            monitor.stop()
        }
    }

    @Test
    fun scenario5_deviceRestartDuringActiveTrackingPreservesLockAnchor() {
        val bedtime = epoch("2026-12-19T23:00:00")
        val rebootTime = epoch("2026-12-20T02:30:00")
        val wake = epoch("2026-12-20T07:00:00")

        var state = SleepDetectionEngine.onPhoneLocked(
            SleepTrackerState(trackingStartMins = 22 * 60),
            bedtime,
            reportedAlarmEpochMs = epoch("2026-12-20T07:00:00"),
            zoneId = zone
        )
        state = SleepDetectionEngine.onBootCompleted(
            state = state,
            bootEpochMs = rebootTime,
            reportedAlarmEpochMs = epoch("2026-12-20T07:00:00"),
            zoneId = zone
        )
        assertTrue(state.rebootedDuringSleep)
        assertEquals(bedtime, state.lastLockEpochMs)
        assertEquals(SleepTrackingPhase.ACTIVE_LOCKED, state.phase)

        val result = SleepDetectionEngine.onPhoneUnlocked(state, wake, reportedAlarmEpochMs = null, zoneId = zone)
        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals(SleepDetectionSource.POST_REBOOT_ESTIMATE, rec!!.source)
        assertEquals(SleepConfidence.LOW, rec.confidence)
        assertEquals(bedtime, rec.bedtimeEpochMs)
        assertEquals(wake, rec.wakeEpochMs)
        assertEquals(480, rec.durationMinutes)
        assertFalse(result.state.rebootedDuringSleep)
        assertEquals(SleepTrackingPhase.COMPLETED_FOR_CYCLE, result.state.phase)
    }

    // =========================================================================
    // EDGE CASES: CUSTOM START TIME, TIMEZONE, ALARM, SHORT GAP
    // =========================================================================

    @Test
    fun customStartTimeAndTimezoneChangePreserveDurationAndAssignNewZoneWakeDate() {
        val la = ZoneId.of("America/Los_Angeles")
        val ny = ZoneId.of("America/New_York")

        // Custom start time: 23:00
        val start2300 = 23 * 60
        var state = SleepTrackerState(trackingStartMins = start2300)
        val lockAt2245 = epoch("2026-12-19T22:45:00", la)
        state = SleepDetectionEngine.onPhoneLocked(state, lockAt2245, zoneId = la)
        assertEquals(lockAt2245, state.preWindowLockEpochMs)

        // User wakes up after flying LA -> NY (9h real elapsed duration = 540 mins)
        val wakeInNy = lockAt2245 + 9L * 60L * 60L * 1000L // 2026-12-20T10:45 EST
        val result = SleepDetectionEngine.onPhoneUnlocked(state, wakeInNy, zoneId = ny)
        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals("2026-12-20", rec!!.dateKey)
        assertEquals(540, rec.durationMinutes)
    }

    @Test
    fun detection_usesLastLockAndAlarmPlusUnlock() {
        val bedtime = epoch("2026-12-19T23:15:00")
        val alarm = epoch("2026-12-20T07:00:00")
        val wake = epoch("2026-12-20T07:06:00")

        var state = SleepTrackerState()
        state = SleepDetectionEngine.onPhoneLocked(state, bedtime, reportedAlarmEpochMs = alarm, zoneId = zone)
        val result = SleepDetectionEngine.onPhoneUnlocked(
            state = state,
            unlockEpochMs = wake,
            reportedAlarmEpochMs = epoch("2026-12-21T07:00:00"), // AlarmManager moved to tomorrow
            zoneId = zone
        )

        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals("2026-12-20", rec!!.dateKey)
        assertEquals("sleep_2026-12-20", rec.id)
        assertEquals(471, rec.durationMinutes)
        assertEquals(SleepDetectionSource.ALARM_AND_INTERACTION, rec.source)
        assertEquals(SleepConfidence.HIGH, rec.confidence)
        assertEquals(alarm, rec.detectedAlarmEpochMs)
    }

    @Test
    fun detection_fallsBackWhenNoAlarmAvailable() {
        val bedtime = epoch("2026-12-19T23:30:00")
        val wake = epoch("2026-12-20T06:45:00")

        var state = SleepTrackerState()
        state = SleepDetectionEngine.onPhoneLocked(state, bedtime, reportedAlarmEpochMs = null, zoneId = zone)
        val result = SleepDetectionEngine.onPhoneUnlocked(state, wake, reportedAlarmEpochMs = null, zoneId = zone)

        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals(SleepDetectionSource.SCREEN_INACTIVITY_FALLBACK, rec!!.source)
        assertEquals(SleepConfidence.MEDIUM, rec.confidence)
        assertNull(rec.detectedAlarmEpochMs)
        assertEquals(435, rec.durationMinutes)
    }

    @Test
    fun detection_handlesChangedAlarmWithoutPrematureFinalization() {
        val bedtime = epoch("2026-12-19T23:00:00")
        val initialAlarm = epoch("2026-12-20T06:30:00")
        val updatedAlarm = epoch("2026-12-20T08:00:00")
        val wake = epoch("2026-12-20T08:04:00")

        var state = SleepDetectionEngine.onPhoneLocked(SleepTrackerState(), bedtime, initialAlarm, zoneId = zone)
        state = SleepDetectionEngine.onNextAlarmChanged(state, updatedAlarm, epoch("2026-12-19T23:05:00"))
        assertEquals(updatedAlarm, state.pendingAlarmEpochMs)
        assertEquals(bedtime, state.lastLockEpochMs)

        val result = SleepDetectionEngine.onPhoneUnlocked(state, wake, updatedAlarm, zoneId = zone)
        assertEquals(SleepDetectionSource.ALARM_AND_INTERACTION, result.detectedRecord?.source)
        assertEquals(updatedAlarm, result.detectedRecord?.detectedAlarmEpochMs)
    }

    @Test
    fun detection_handlesMissedAlarmUsingActualUnlockTime() {
        val bedtime = epoch("2026-12-19T23:00:00")
        val alarm = epoch("2026-12-20T06:30:00")
        val lateWake = epoch("2026-12-20T08:20:00") // 110m after alarm (> 45m grace)

        val state = SleepDetectionEngine.onPhoneLocked(SleepTrackerState(), bedtime, alarm, zoneId = zone)
        val result = SleepDetectionEngine.onPhoneUnlocked(state, lateWake, null, zoneId = zone)

        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals(SleepDetectionSource.MISSED_ALARM_FALLBACK, rec!!.source)
        assertEquals(SleepConfidence.MEDIUM, rec.confidence)
        assertEquals(lateWake, rec.wakeEpochMs)
        assertEquals(alarm, rec.detectedAlarmEpochMs)
    }

    @Test
    fun detection_shortGapDoesNotCreateSleepRecord() {
        val bedtime = epoch("2026-12-19T23:00:00")
        val quickCheck = epoch("2026-12-19T23:45:00")

        val state = SleepDetectionEngine.onPhoneLocked(SleepTrackerState(), bedtime, null, zoneId = zone)
        val result = SleepDetectionEngine.onPhoneUnlocked(state, quickCheck, null, zoneId = zone)

        assertNull(result.detectedRecord)
        assertEquals(SleepTrackingPhase.ACTIVE_NO_LOCK, result.state.phase)
    }

    @Test
    fun regression_alarmChangedAfterRingingDoesNotWipeTodaysAlarm() {
        val bedtime = epoch("2026-12-19T23:15:00")
        val todaysAlarm = epoch("2026-12-20T07:00:00")
        val tomorrowsAlarm = epoch("2026-12-21T07:00:00")
        val dismissBroadcastTime = epoch("2026-12-20T07:00:05")
        val unlockTime = epoch("2026-12-20T07:06:00")

        var state = SleepDetectionEngine.onPhoneLocked(SleepTrackerState(), bedtime, todaysAlarm, zoneId = zone)
        state = SleepDetectionEngine.onNextAlarmChanged(state, tomorrowsAlarm, dismissBroadcastTime)
        assertEquals(todaysAlarm, state.pendingAlarmEpochMs)

        val result = SleepDetectionEngine.onPhoneUnlocked(state, unlockTime, tomorrowsAlarm, zoneId = zone)
        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals(SleepDetectionSource.ALARM_AND_INTERACTION, rec!!.source)
        assertEquals(SleepConfidence.HIGH, rec.confidence)
        assertEquals(todaysAlarm, rec.detectedAlarmEpochMs)
        assertEquals(471, rec.durationMinutes)
    }

    // =========================================================================
    // ARCS, ROOM PERSISTENCE, SYNC, ISOLATION, REPORTS & COMPOSE UI
    // =========================================================================

    @Test
    fun overnightArcs_splitCleanlyAcrossMidnight() {
        val rec = SleepRecord(
            id = "sleep_2026-12-20",
            dateKey = "2026-12-20",
            bedtimeEpochMs = epoch("2026-12-19T23:15:00"),
            wakeEpochMs = epoch("2026-12-20T07:00:00"),
            source = SleepDetectionSource.ALARM_AND_INTERACTION,
            confidence = SleepConfidence.HIGH
        )

        val prevArcs = computeSleepArcsForDate(listOf(rec), "2026-12-19", zone)
        assertEquals(1, prevArcs.size)
        assertEquals(23 * 60 + 15, prevArcs[0].startMins24)
        assertEquals(1440, prevArcs[0].endMins24)
        assertTrue(prevArcs[0].endsNextMorning)
        assertFalse(prevArcs[0].startsPrevNight)

        val wakeArcs = computeSleepArcsForDate(listOf(rec), "2026-12-20", zone)
        assertEquals(1, wakeArcs.size)
        assertEquals(0, wakeArcs[0].startMins24)
        assertEquals(7 * 60, wakeArcs[0].endMins24)
        assertTrue(wakeArcs[0].startsPrevNight)
        assertFalse(wakeArcs[0].endsNextMorning)

        val clippedAm = clipSleepArcsForFace(wakeArcs, ClockPeriod.AM, nowHours24 = 8)
        assertEquals(1, clippedAm.size)
        assertEquals(360, clippedAm[0].startMins24)
        assertEquals(420, clippedAm[0].endMins24)

        val clippedPm = clipSleepArcsForFace(wakeArcs, ClockPeriod.PM, nowHours24 = 8)
        assertEquals(1, clippedPm.size)
        assertEquals(0, clippedPm[0].startMins24)
        assertEquals(360, clippedPm[0].endMins24)
    }

    @Test
    fun persistence_roomDefaultStartTimeAndOfflineOutboxOwnerIsolation() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            WellnessDatabase::class.java
        ).allowMainThreadQueries().build()

        val offlineRemote = object : FirestoreWellnessDataSource by NoOpFirestoreWellnessDataSource {
            override val isEnabled: Boolean = true
            override suspend fun fetchInitialBundle(uid: String) = Result.success(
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
            override suspend fun upsertSleepRecords(uid: String, records: List<SleepRecordEntity>): Result<Unit> =
                Result.failure(RuntimeException("Offline"))
        }

        try {
            val repoA = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                sleepDao = db.sleepRecordDao(),
                ownerKey = "google:userA",
                firebaseUid = "userA",
                remoteDataSource = offlineRemote
            )
            val repoB = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                sleepDao = db.sleepRecordDao(),
                ownerKey = "google:userB",
                firebaseUid = "userB",
                remoteDataSource = NoOpFirestoreWellnessDataSource
            )

            // Verify default Sleep Tracking Start Time is 22:00 (1320 mins) and updates persist
            repoA.ensureSeeded("2026-12-20")
            assertEquals(1320, db.wellnessDao().getMetricsOnce("google:userA")?.sleepTrackingStartMins)
            repoA.updateSleepTrackingStartMins(23 * 60 + 15)
            assertEquals(23 * 60 + 15, db.wellnessDao().getMetricsOnce("google:userA")?.sleepTrackingStartMins)

            val autoRec = SleepRecord(
                id = "sleep_2026-12-20",
                dateKey = "2026-12-20",
                bedtimeEpochMs = epoch("2026-12-19T23:00:00"),
                wakeEpochMs = epoch("2026-12-20T07:00:00"),
                source = SleepDetectionSource.ALARM_AND_INTERACTION,
                confidence = SleepConfidence.HIGH
            )
            assertTrue(repoA.saveDetectedSleepRecord(autoRec))
            assertEquals(1, repoA.getSleepRecordsOnce().size)
            assertEquals(0, repoB.getSleepRecordsOnce().size)

            val pending = db.syncOutboxDao().getPendingChangesOnce("google:userA")
            assertTrue(pending.any {
                it.entityType == PendingSyncEntityType.SLEEP_RECORD &&
                    it.entityId == "sleep_2026-12-20" &&
                    it.operation == PendingSyncOperation.UPSERT
            })

            val edited = repoA.saveManualSleepRecord(
                dateKey = "2026-12-20",
                bedtimeEpochMs = epoch("2026-12-19T23:30:00"),
                wakeEpochMs = epoch("2026-12-20T06:45:00")
            )
            assertNotNull(edited)
            assertTrue(edited!!.isUserEdited)

            val laterAuto = autoRec.copy(wakeEpochMs = epoch("2026-12-20T09:00:00"))
            assertFalse(repoA.saveDetectedSleepRecord(laterAuto))
            assertEquals(435, repoA.getSleepRecordsOnce().single().durationMinutes)

            val dayStats = StatsAnalyticsEngine.computeDayAnalytics(
                dateKey = "2026-12-20",
                blocks = emptyList(),
                activities = emptyList(),
                goalNodes = emptyList()
            )
            assertEquals(0, dayStats.totalTrackedMins)
            assertEquals(0, dayStats.completedEntries)
        } finally {
            db.close()
        }
    }

    @Test
    fun syncResilience_unavailableRemoteSleepRecordsDoesNotDeleteLocalRecords() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            WellnessDatabase::class.java
        ).allowMainThreadQueries().build()

        val unavailableRemote = object : FirestoreWellnessDataSource by NoOpFirestoreWellnessDataSource {
            override val isEnabled: Boolean = true
            override suspend fun fetchInitialBundle(uid: String) = Result.success(
                RemoteWellnessInitialBundle(
                    settings = null,
                    dayMetrics = listOf(
                        DayMetricsEntity(
                            dateKey = "2026-12-20",
                            calories = 100,
                            proteinGrams = 10,
                            waterLiters = 1f,
                            waterMaxLiters = 2.5f,
                            caffeineCount = 1,
                            caffeineMax = 4,
                            cigCount = 0,
                            cigMax = 10,
                            activeQuickLogIdsCsv = "",
                            habitCountsCsv = "",
                            ownerKey = "google:userA"
                        )
                    ),
                    scheduleBlocks = emptyList(),
                    upcomingActivities = emptyList(),
                    goals = emptyList(),
                    goalNodes = emptyList(),
                    goalActivities = emptyList(),
                    scheduledActivities = emptyList(),
                    isFromCache = false,
                    sleepRecords = emptyList(),
                    sleepRecordsUnavailable = true
                )
            )
        }

        try {
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                sleepDao = db.sleepRecordDao(),
                ownerKey = "google:userA",
                firebaseUid = "userA",
                remoteDataSource = unavailableRemote
            )
            val localRec = SleepRecord(
                id = "sleep_2026-12-20",
                dateKey = "2026-12-20",
                bedtimeEpochMs = epoch("2026-12-19T23:00:00"),
                wakeEpochMs = epoch("2026-12-20T07:00:00"),
                source = SleepDetectionSource.SCREEN_INACTIVITY_FALLBACK,
                confidence = SleepConfidence.MEDIUM
            )
            assertTrue(repo.saveDetectedSleepRecord(localRec))
            repo.ensureSeeded("2026-12-20")
            val stillPresent = repo.getSleepRecordsOnce()
            assertEquals(1, stillPresent.size)
            assertEquals(480, stillPresent[0].durationMinutes)
        } finally {
            db.close()
        }
    }

    @Test
    fun periodReport_computesWeeklyAveragesAndWrappedBedtime() {
        val d1 = LocalDate.of(2026, 12, 19)
        val d2 = LocalDate.of(2026, 12, 20)
        val records = mapOf(
            "2026-12-19" to SleepRecord(
                id = "sleep_2026-12-19",
                dateKey = "2026-12-19",
                bedtimeEpochMs = epoch("2026-12-18T23:00:00"),
                wakeEpochMs = epoch("2026-12-19T07:00:00")
            ),
            "2026-12-20" to SleepRecord(
                id = "sleep_2026-12-20",
                dateKey = "2026-12-20",
                bedtimeEpochMs = epoch("2026-12-20T01:00:00"),
                wakeEpochMs = epoch("2026-12-20T07:00:00")
            )
        )

        val report = computeSleepPeriodReport(
            periodLabel = "Test Week",
            dates = listOf(d1, d2),
            recordsByDateKey = records,
            selectedDate = d2,
            today = d2,
            shortLabelForDate = { it.dayOfWeek.name.take(3) },
            dayNumberForDate = { it.dayOfMonth.toString() },
            zoneId = zone
        )

        assertEquals(2, report.trackedDaysCount)
        assertEquals(420, report.averageDurationMinutes)
        assertEquals(360, report.shortestDurationMinutes)
        assertEquals(480, report.longestDurationMinutes)
        assertEquals(0, report.averageBedtimeMinutesFromMidnightWrapped)
        assertEquals(420, report.averageWakeMinutesFromMidnight)
    }

    @Test
    fun ui_profileScreenShowsSleepTrackingStartTimeCardWithDefault2200AndSteppers() {
        var updatedStartMins: Int? = null
        composeRule.setContent {
            SketchbookTheme {
                ProfileScreen(
                    uiState = WellnessUiState(metrics = DailyMetrics(sleepTrackingStartMins = 1320)),
                    activeUser = ActiveAuthUser(
                        mode = AuthMode.LOCAL,
                        sessionKey = "local:acc1",
                        username = "tester",
                        email = null,
                        avatarModel = null,
                        hasLocalPassword = true,
                        googleUid = null,
                        localAccountId = "acc1"
                    ),
                    authFeedback = AuthUiFeedback(),
                    onPickProfilePhoto = {},
                    onUpdateUsername = {},
                    onChangePassword = { _, _, _ -> },
                    onClearAuthFeedback = {},
                    onSignOut = {},
                    onOpenAiDrawer = {},
                    onBackHome = {},
                    onUpdateSleepTrackingStartMins = { updatedStartMins = it }
                )
            }
        }

        composeRule.onNodeWithTag("sleep_tracking_settings_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_tracking_start_time_value").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_tracking_start_plus_btn").performScrollTo().performClick()
        assertEquals(1335, updatedStartMins)
        composeRule.onNodeWithTag("sleep_tracking_start_minus_btn").performScrollTo().performClick()
        assertEquals(1305, updatedStartMins)
        composeRule.onNodeWithTag("sleep_usage_access_status").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun ui_sleepReportSectionAndClockFaceRenderCleanly() {
        val rec = SleepRecord(
            id = "sleep_2026-12-20",
            dateKey = "2026-12-20",
            bedtimeEpochMs = epoch("2026-12-19T23:15:00"),
            wakeEpochMs = epoch("2026-12-20T07:00:00"),
            source = SleepDetectionSource.ALARM_AND_INTERACTION,
            confidence = SleepConfidence.HIGH,
            detectedAlarmEpochMs = epoch("2026-12-20T07:00:00")
        )
        val arcs = computeSleepArcsForDate(listOf(rec), "2026-12-20", zone)
        val today = LocalDate.of(2026, 12, 20)

        composeRule.setContent {
            SketchbookTheme {
                Box(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SleepReportSection(
                        period = StatsReportPeriod.WEEKLY,
                        selectedDate = today,
                        today = today,
                        weekDates = (0..6).map { today.minusDays(it.toLong()) }.reversed(),
                        monthDates = listOf(today),
                        periodLabel = "Test Period",
                        sleepRecords = listOf(rec),
                        onSelectDate = {},
                        onSaveSleepRecord = { _, _, _ -> },
                        onDeleteSleepRecord = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("sleep_report_section").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_daily_card").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_source_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_weekly_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_trend_bar_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_tracker_status_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_status_start_time").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_info_toggle_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("sleep_limitations_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_review_edit_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("sleep_edit_dialog").assertIsDisplayed()
        assertTrue(arcs.isNotEmpty())
    }

    @Test
    fun ui_clockDisplayConfigIncludesSleepArcsWithoutAlteringActivities() {
        val rec = SleepRecord(
            id = "sleep_2026-12-20",
            dateKey = "2026-12-20",
            bedtimeEpochMs = epoch("2026-12-19T23:00:00"),
            wakeEpochMs = epoch("2026-12-20T06:30:00")
        )
        val arcs = computeSleepArcsForDate(listOf(rec), "2026-12-20", zone)
        val cfg = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 9,
            nowMins24 = 540,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepIntervals = arcs
        )

        assertTrue(cfg.wedges.isEmpty())
        assertEquals(1, cfg.visibleSleepArcs.size)

        composeRule.setContent {
            SketchbookTheme {
                AnalogScheduleClockFace(
                    displayConfig = cfg,
                    nowHours24 = 9,
                    nowMinutes = 0,
                    nowMins24 = 540,
                    selectedBlockId = null,
                    highlightedWeatherIdx = null,
                    onTapWeatherHalo = {},
                    onTapEmptyFace = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun ui_heroClockDisplaysSleepChipAndFlipsWhenArcIsOnOppositeFace() {
        val rec = SleepRecord(
            id = "sleep_2026-12-20",
            dateKey = "2026-12-20",
            bedtimeEpochMs = epoch("2026-12-19T23:15:00"),
            wakeEpochMs = epoch("2026-12-20T07:00:00")
        )
        val arcs = computeSleepArcsForDate(listOf(rec), "2026-12-20", zone)
        var flipCalls = 0

        composeRule.setContent {
            SketchbookTheme {
                HeroCoinClockSection(
                    isPmSide = true,
                    nowHours24 = 19,
                    nowMinutes = 30,
                    nowMins24 = 19 * 60 + 30,
                    amBlocks = emptyList(),
                    pmBlocks = emptyList(),
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedBlock = null,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 23 * 60,
                    onToggleCoinFlip = { flipCalls++ },
                    onOpenExpanded = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    onAdjustDuration = {},
                    onResetPreview = {},
                    onDoneEditing = {},
                    sleepIntervals = arcs
                )
            }
        }

        composeRule.onNodeWithTag("clock_sleep_interval_chip").assertIsDisplayed().performClick()
        assertEquals(1, flipCalls)
    }

    @Test
    fun ui_statsScreenShowsSleepBannerAndDedicatedSleepReportTabAboveFold() {
        val rec1 = SleepRecord(
            id = "sleep_2026-12-19",
            dateKey = "2026-12-19",
            bedtimeEpochMs = epoch("2026-12-18T23:00:00"),
            wakeEpochMs = epoch("2026-12-19T07:00:00"),
            source = SleepDetectionSource.ALARM_AND_INTERACTION,
            confidence = SleepConfidence.HIGH
        )
        val rec2 = SleepRecord(
            id = "sleep_2026-12-20",
            dateKey = "2026-12-20",
            bedtimeEpochMs = epoch("2026-12-19T23:15:00"),
            wakeEpochMs = epoch("2026-12-20T07:00:00"),
            source = SleepDetectionSource.ALARM_AND_INTERACTION,
            confidence = SleepConfidence.HIGH,
            detectedAlarmEpochMs = epoch("2026-12-20T07:00:00")
        )
        val uiState = WellnessUiState(
            todayKey = "2026-12-20",
            statsSelectedDateKey = "2026-12-20",
            sleepRecords = listOf(rec1, rec2)
        )

        composeRule.setContent {
            SketchbookTheme {
                StatsScreen(
                    uiState = uiState,
                    onBackHome = {}
                )
            }
        }

        composeRule.onNodeWithTag("sleep_overview_banner_card").assertIsDisplayed()
        composeRule.onNodeWithTag("stats_section_sleep_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("sleep_report_section").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_daily_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_weekly_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_tracker_status_card").performScrollTo().assertIsDisplayed()
    }
}

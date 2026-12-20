package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.PendingSyncOperation
import com.example.data.local.SleepRecordEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.ClockPeriod
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.RemoteWellnessInitialBundle
import com.example.data.repository.WellnessRepository
import com.example.data.sleep.SleepConfidence
import com.example.data.sleep.SleepDetectionEngine
import com.example.data.sleep.SleepDetectionSource
import com.example.data.sleep.SleepRecord
import com.example.data.sleep.SleepTrackerState
import com.example.data.sleep.computeSleepArcsForDate
import com.example.data.sleep.computeSleepPeriodReport
import com.example.ui.components.AnalogScheduleClockFace
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.components.clipSleepArcsForFace
import com.example.ui.stats.SleepReportSection
import com.example.ui.stats.StatsAnalyticsEngine
import com.example.ui.stats.StatsReportPeriod
import com.example.ui.theme.SketchbookTheme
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

    private fun epoch(dateTimeIso: String): Long =
        LocalDateTime.parse(dateTimeIso).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun detection_usesLastScreenOffAndAlarmPlusInteraction() {
        val bedtime = epoch("2026-12-19T23:15:00")
        val alarm = epoch("2026-12-20T07:00:00")
        val wake = epoch("2026-12-20T07:06:00")

        var state = SleepTrackerState()
        state = SleepDetectionEngine.onScreenOff(state, bedtime, currentNextAlarmEpochMs = alarm)
        val result = SleepDetectionEngine.onUserInteractionOrUnlock(
            state = state,
            wakeEpochMs = wake,
            reportedAlarmEpochMs = epoch("2026-12-21T07:00:00"), // AlarmManager moved to tomorrow
            zoneId = zone
        )

        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals("2026-12-20", rec!!.dateKey)
        assertEquals("sleep_2026-12-20", rec.id)
        assertEquals(bedtime, rec.bedtimeEpochMs)
        assertEquals(wake, rec.wakeEpochMs)
        assertEquals(471, rec.durationMinutes)
        assertEquals(SleepDetectionSource.ALARM_AND_INTERACTION, rec.source)
        assertEquals(SleepConfidence.HIGH, rec.confidence)
        assertEquals(alarm, rec.detectedAlarmEpochMs)
    }

    @Test
    fun detection_fallsBackToScreenInactivityWhenNoAlarmAvailable() {
        val bedtime = epoch("2026-12-19T23:30:00")
        val wake = epoch("2026-12-20T06:45:00")

        var state = SleepTrackerState()
        state = SleepDetectionEngine.onScreenOff(state, bedtime, currentNextAlarmEpochMs = null)
        val result = SleepDetectionEngine.onUserInteractionOrUnlock(
            state = state,
            wakeEpochMs = wake,
            reportedAlarmEpochMs = null,
            zoneId = zone
        )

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

        var state = SleepDetectionEngine.onScreenOff(SleepTrackerState(), bedtime, initialAlarm)
        state = SleepDetectionEngine.onNextAlarmChanged(state, updatedAlarm, epoch("2026-12-19T23:05:00"))
        assertEquals(updatedAlarm, state.pendingAlarmEpochMs)
        assertEquals(bedtime, state.lastScreenOffEpochMs)

        val result = SleepDetectionEngine.onUserInteractionOrUnlock(state, wake, updatedAlarm, zoneId = zone)
        assertEquals(SleepDetectionSource.ALARM_AND_INTERACTION, result.detectedRecord?.source)
        assertEquals(updatedAlarm, result.detectedRecord?.detectedAlarmEpochMs)
    }

    @Test
    fun detection_handlesMissedAlarmUsingActualUnlockTime() {
        val bedtime = epoch("2026-12-19T23:00:00")
        val alarm = epoch("2026-12-20T06:30:00")
        val lateWake = epoch("2026-12-20T08:20:00") // 110m after alarm (> 45m grace)

        val state = SleepDetectionEngine.onScreenOff(SleepTrackerState(), bedtime, alarm)
        val result = SleepDetectionEngine.onUserInteractionOrUnlock(state, lateWake, null, zoneId = zone)

        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals(SleepDetectionSource.MISSED_ALARM_FALLBACK, rec!!.source)
        assertEquals(SleepConfidence.MEDIUM, rec.confidence)
        assertEquals(lateWake, rec.wakeEpochMs)
        assertEquals(alarm, rec.detectedAlarmEpochMs)
    }

    @Test
    fun detection_handlesRebootDuringSleepAndPreservesBedtimeAnchor() {
        val bedtime = epoch("2026-12-19T23:10:00")
        val rebootTime = epoch("2026-12-20T03:00:00")
        val wake = epoch("2026-12-20T07:00:00")

        var state = SleepDetectionEngine.onScreenOff(SleepTrackerState(), bedtime, epoch("2026-12-20T07:00:00"))
        state = SleepDetectionEngine.onBootCompleted(state, rebootTime, epoch("2026-12-20T07:00:00"))
        assertTrue(state.rebootedDuringSleep)

        val result = SleepDetectionEngine.onUserInteractionOrUnlock(state, wake, null, zoneId = zone)
        val rec = result.detectedRecord
        assertNotNull(rec)
        assertEquals(SleepDetectionSource.POST_REBOOT_ESTIMATE, rec!!.source)
        assertEquals(SleepConfidence.LOW, rec.confidence)
        assertEquals(bedtime, rec.bedtimeEpochMs)
        assertFalse(result.state.rebootedDuringSleep)
    }

    @Test
    fun detection_shortGapDoesNotCreateSleepRecord() {
        val bedtime = epoch("2026-12-19T23:00:00")
        val quickCheck = epoch("2026-12-19T23:45:00")

        val state = SleepDetectionEngine.onScreenOff(SleepTrackerState(), bedtime, null)
        val result = SleepDetectionEngine.onUserInteractionOrUnlock(state, quickCheck, null, zoneId = zone)

        assertNull(result.detectedRecord)
    }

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

        // Verify clipping on morning split layout (08:00 AM):
        // AM face shows 06:00..18:00 -> clip wake arc to 06:00..07:00
        val clippedAm = clipSleepArcsForFace(wakeArcs, ClockPeriod.AM, nowHours24 = 8)
        assertEquals(1, clippedAm.size)
        assertEquals(360, clippedAm[0].startMins24)
        assertEquals(420, clippedAm[0].endMins24)

        // PM face (secondary night face) shows 18:00..24:00 & 00:00..06:00 -> clip wake arc to 00:00..06:00
        val clippedPm = clipSleepArcsForFace(wakeArcs, ClockPeriod.PM, nowHours24 = 8)
        assertEquals(1, clippedPm.size)
        assertEquals(0, clippedPm[0].startMins24)
        assertEquals(360, clippedPm[0].endMins24)
    }

    @Test
    fun persistence_roomOfflineOutboxOwnerIsolationAndUserEditProtection() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            WellnessDatabase::class.java
        ).allowMainThreadQueries().build()

        val pushedIds = mutableListOf<String>()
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
            override suspend fun upsertSleepRecords(uid: String, records: List<SleepRecordEntity>): Result<Unit> {
                pushedIds.addAll(records.map { it.id })
                return Result.failure(RuntimeException("Offline"))
            }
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

            // Save auto-detected record offline -> persisted in Room and queued in outbox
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
            assertEquals(0, repoB.getSleepRecordsOnce().size) // Strict ownerKey isolation

            val pending = db.syncOutboxDao().getPendingChangesOnce("google:userA")
            assertTrue(pending.any {
                it.entityType == PendingSyncEntityType.SLEEP_RECORD &&
                    it.entityId == "sleep_2026-12-20" &&
                    it.operation == PendingSyncOperation.UPSERT
            })

            // User edits the record -> isUserEdited = true protects against auto-overwrite
            val edited = repoA.saveManualSleepRecord(
                dateKey = "2026-12-20",
                bedtimeEpochMs = epoch("2026-12-19T23:30:00"),
                wakeEpochMs = epoch("2026-12-20T06:45:00")
            )
            assertNotNull(edited)
            assertTrue(edited!!.isUserEdited)

            val laterAuto = autoRec.copy(wakeEpochMs = epoch("2026-12-20T09:00:00"))
            assertFalse(repoA.saveDetectedSleepRecord(laterAuto))

            val stored = repoA.getSleepRecordsOnce().single()
            assertEquals(435, stored.durationMinutes)
            assertEquals(SleepDetectionSource.USER_EDITED, stored.source)

            // Strict isolation: sleep creates NO ScheduleBlocks, Goals, or UpcomingActivities
            assertTrue(db.wellnessDao().getAllScheduleBlocksOnce("google:userA").isEmpty())
            assertTrue(db.wellnessDao().getAllUpcomingActivitiesOnce("google:userA").isEmpty())
            assertTrue(db.goalTreeDao().getAllGoalActivitiesOnce("google:userA").isEmpty())
            assertTrue(db.goalTreeDao().getAllGoalNodesOnce("google:userA").isEmpty())

            // Activity analytics remain 0 because sleep is never fed into StatsAnalyticsEngine
            val dayStats = StatsAnalyticsEngine.computeDayAnalytics(
                dateKey = "2026-12-20",
                blocks = repoA.allScheduleBlocksByDateFlow().first()["2026-12-20"].orEmpty(),
                activities = repoA.allUpcomingActivitiesByDateFlow().first()["2026-12-20"].orEmpty(),
                goalNodes = emptyList()
            )
            assertEquals(0, dayStats.totalTrackedMins)
            assertEquals(0, dayStats.completedEntries)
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
                bedtimeEpochMs = epoch("2026-12-18T23:00:00"), // -60
                wakeEpochMs = epoch("2026-12-19T07:00:00") // 480m
            ),
            "2026-12-20" to SleepRecord(
                id = "sleep_2026-12-20",
                dateKey = "2026-12-20",
                bedtimeEpochMs = epoch("2026-12-20T01:00:00"), // +60
                wakeEpochMs = epoch("2026-12-20T07:00:00") // 360m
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
        assertEquals(420, report.averageDurationMinutes) // avg(480, 360) = 420
        assertEquals(360, report.shortestDurationMinutes)
        assertEquals(480, report.longestDurationMinutes)
        assertEquals(0, report.averageBedtimeMinutesFromMidnightWrapped) // avg(-60, +60) = 00:00
        assertEquals(420, report.averageWakeMinutesFromMidnight) // 07:00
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

        assertTrue(cfg.wedges.isEmpty()) // No fake activity created for sleep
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
}

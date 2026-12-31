package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.focus.FocusIntervalKind
import com.example.data.focus.FocusSessionEngine
import com.example.data.focus.FocusSessionStatus
import com.example.data.focus.FocusTimeClock
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.WellnessRepository
import com.example.notifications.AlarmSpecKind
import com.example.notifications.ScheduleNotificationScheduler
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.components.formatDayMinsClock
import com.example.ui.components.formatExecutedFocusSummary
import com.example.ui.components.resolveExecutedFocusWedgeData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FocusDynamicEndTimeTest {

    private val dateKey = "2026-12-31"
    private val nextDateKey = "2027-01-01"
    private val ownerKey = "google:uid-dyn-end"
    private val zoneId: ZoneId = ZoneId.of("UTC")

    private class FakeClock(
        var wallMs: Long,
        var elapsedMs: Long,
        var boot: Int? = 42
    ) : FocusTimeClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun bootCount(): Int? = boot
        fun advance(deltaMs: Long) {
            wallMs += deltaMs
            elapsedMs += deltaMs
        }
    }

    private fun epochAt(dateStr: String = dateKey, hour: Int, minute: Int, second: Int = 0): Long {
        val d = LocalDate.parse(dateStr)
        return LocalDateTime.of(d.year, d.month, d.dayOfMonth, hour, minute, second)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
    }

    private fun withUtcDefaultZone(block: () -> Unit) {
        val prev = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            block()
        } finally {
            TimeZone.setDefault(prev)
        }
    }

    private fun newInMemoryDb(): WellnessDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WellnessDatabase::class.java
    )
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

    private suspend fun seedBlock(
        db: WellnessDatabase,
        id: String,
        start: String,
        end: String,
        label: String = "Deep Focus",
        period: String = "AM",
        dk: String = dateKey,
        sortOrder: Int = 0
    ) {
        db.wellnessDao().insertScheduleBlocks(
            listOf(
                ScheduleBlockEntity(
                    id = id,
                    dateKey = dk,
                    periodName = period,
                    startTime = start,
                    endTime = end,
                    label = label,
                    fillHex = 0xFF8FB8DEL,
                    iconKey = "code",
                    isCompleted = false,
                    sortOrder = sortOrder,
                    executionStatus = BlockExecutionStatus.SCHEDULED.name,
                    isManualFocus = false,
                    ownerKey = ownerKey
                )
            )
        )
    }

    private fun newRepo(db: WellnessDatabase, clock: FakeClock, dk: String = dateKey): WellnessRepository =
        WellnessRepository(
            dao = db.wellnessDao(),
            goalDao = db.goalTreeDao(),
            syncOutboxDao = db.syncOutboxDao(),
            ownerKey = ownerKey,
            firebaseUid = "uid-dyn-end",
            remoteDataSource = NoOpFirestoreWellnessDataSource,
            todayKey = dk,
            database = db,
            focusClock = clock
        )

    // Cases 1, 6: 30-minute activity without pause completes in 30 minutes
    @Test
    fun case1_noPause_completesIn30Minutes() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val blockId = "${dateKey}_no_pause"
                val clock = FakeClock(epochAt(hour = 10, minute = 0), 100_000L)
                seedBlock(db, blockId, "10:00", "10:30")
                val repo = newRepo(db, clock)

                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                clock.advance(30 * 60_000L)
                val completed = repo.completeScheduleBlock(dateKey, blockId, nowEpochMillis = clock.wallMs, nowElapsedRealtimeMs = clock.elapsedMs)
                assertNotNull(completed)

                val s = repo.getFocusSessionForBlockOnce(blockId)!!
                val m = FocusSessionEngine.computeMetrics(s, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(FocusSessionStatus.COMPLETED, m.status)
                assertEquals(30 * 60_000L, m.trackedActiveFocusMs)
                assertEquals(0L, m.totalPausedMs)
                assertEquals(30 * 60_000L, m.elapsedWallMs)
                assertEquals(epochAt(hour = 10, minute = 30), m.displayEndWallMs)
            } finally {
                db.close()
            }
        }
    }

    // Cases 2, 4, 5, 6, 8, 9, 10, 11: Worked example 10:00–10:15 Focus, 10:15–10:25 Pause, 10:25–10:40 Focus
    @Test
    fun cases2_4_5_6_8_9_10_11_workedExample_dynamicEndTimeAndDailyClockExtension() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val blockId = "${dateKey}_worked"
                val clock = FakeClock(epochAt(hour = 10, minute = 0), 200_000L)
                seedBlock(db, blockId, "10:00", "10:30")
                val repo = newRepo(db, clock)

                // Start 10:00
                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                var blk = repo.getBlockOnce(blockId)!!
                var s = repo.getFocusSessionForBlockOnce(blockId)!!
                var m = FocusSessionEngine.computeMetrics(s, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(epochAt(hour = 10, minute = 30), m.displayEndWallMs)

                // 10:15 -> Pause (15m focus done, 15m remaining)
                clock.advance(15 * 60_000L)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                blk = repo.getBlockOnce(blockId)!!
                s = repo.getFocusSessionForBlockOnce(blockId)!!
                m = FocusSessionEngine.computeMetrics(s, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(15 * 60_000L, m.trackedActiveFocusMs)
                assertEquals(15 * 60_000L, m.remainingFocusMs)
                assertEquals(epochAt(hour = 10, minute = 30), m.displayEndWallMs)

                // Case 4: Every paused second extends expected end time dynamically while paused
                clock.advance(1_000L) // 10:15:01
                m = FocusSessionEngine.computeMetrics(s, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(epochAt(hour = 10, minute = 30, second = 1), m.displayEndWallMs)
                assertEquals(15 * 60_000L, m.trackedActiveFocusMs)

                clock.advance(5 * 60_000L - 1_000L) // 10:20:00 (5m paused)
                var wedge = resolveExecutedFocusWedgeData(blk, s, 0..720, clock.wallMs, clock.elapsedMs, clock.boot, zoneId)!!
                assertTrue(wedge.isPaused)
                assertEquals(615f, wedge.segments[0].endMinsFloat, 0.001f) // focus frozen at 10:15
                assertEquals(620f, wedge.segments[1].endMinsFloat, 0.001f) // pause growing to 10:20
                assertTrue(wedge.segments[2].isProjected)
                assertEquals(620f, wedge.segments[2].startMinsFloat, 0.001f)
                assertEquals(635f, wedge.segments[2].endMinsFloat, 0.001f) // expected end 10:35!
                assertEquals(635f, wedge.displayEndMinsFloat, 0.001f)

                clock.advance(5 * 60_000L) // 10:25:00 (10m paused)
                wedge = resolveExecutedFocusWedgeData(blk, s, 0..720, clock.wallMs, clock.elapsedMs, clock.boot, zoneId)!!
                assertEquals(625f, wedge.segments[1].endMinsFloat, 0.001f) // pause gap 10:15–10:25
                assertEquals(640f, wedge.displayEndMinsFloat, 0.001f) // outer block 10:00–10:40!

                // Case 5: Resume at 10:25 -> expected end stays consistently 10:40
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                blk = repo.getBlockOnce(blockId)!!
                s = repo.getFocusSessionForBlockOnce(blockId)!!
                m = FocusSessionEngine.computeMetrics(s, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(epochAt(hour = 10, minute = 40), m.displayEndWallMs)
                assertEquals(15 * 60_000L, m.trackedActiveFocusMs)
                assertEquals(10 * 60_000L, m.totalPausedMs)

                // Check at 10:30 (original planned end!) — still RUNNING with 10m left, NOT completed!
                clock.advance(5 * 60_000L)
                m = FocusSessionEngine.computeMetrics(s, clock.wallMs, clock.elapsedMs, clock.boot)
                assertFalse(m.isTargetReached)
                assertEquals(10 * 60_000L, m.remainingFocusMs)
                assertEquals(epochAt(hour = 10, minute = 40), m.displayEndWallMs)

                // Check Daily Clock summary text for running activity ("Est. End 10:40")
                val cfg = buildClockDisplayConfig(
                    facePeriod = ClockPeriod.AM,
                    nowHours24 = 10,
                    nowMins24 = 630,
                    amBlocks = listOf(blk),
                    pmBlocks = emptyList(),
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    sleepBoundaryMins24 = null,
                    focusSessionsByBlockId = mapOf(blockId to s),
                    nowEpochMillis = clock.wallMs,
                    nowElapsedRealtimeMs = clock.elapsedMs,
                    currentBootCount = clock.boot,
                    zoneId = zoneId
                )
                assertEquals(1, cfg.wedges.size)
                val runningWedge = cfg.wedges.single()
                assertEquals(640f, runningWedge.displayEndMinsFloat, 0.001f)
                val summary = formatExecutedFocusSummary(runningWedge)
                assertTrue("Expected Est. End 10:40 in '$summary'", summary.contains("Est. End 10:40"))
                assertTrue(summary.contains("Paused 10m"))
                assertTrue(summary.contains("Planned 30m"))

                // 10:40 -> Complete after full 30m active focus!
                clock.advance(10 * 60_000L)
                repo.completeScheduleBlock(dateKey, blockId, nowEpochMillis = clock.wallMs, nowElapsedRealtimeMs = clock.elapsedMs)
                val finalSession = repo.getFocusSessionForBlockOnce(blockId)!!
                val finalMetrics = FocusSessionEngine.computeMetrics(finalSession, clock.wallMs, clock.elapsedMs, clock.boot)
                assertTrue(finalMetrics.isTargetReached)
                assertEquals(30 * 60_000L, finalMetrics.trackedActiveFocusMs)
                assertEquals(10 * 60_000L, finalMetrics.totalPausedMs)
                assertEquals(40 * 60_000L, finalMetrics.elapsedWallMs)
                assertEquals(epochAt(hour = 10, minute = 40), finalMetrics.displayEndWallMs)
            } finally {
                db.close()
            }
        }
    }

    // Case 3: Three pauses extend completion by exact sum of all three pause durations (3m + 5m + 7m = 15m -> 10:45)
    @Test
    fun case3_threePauses_extendsBySumOfAllPauses() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val blockId = "${dateKey}_three_pauses"
                val clock = FakeClock(epochAt(hour = 10, minute = 0), 300_000L)
                seedBlock(db, blockId, "10:00", "10:30")
                val repo = newRepo(db, clock)

                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                clock.advance(5 * 60_000L) // 10:05
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                clock.advance(3 * 60_000L) // 10:08 (+3m)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)

                clock.advance(10 * 60_000L) // 10:18
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                clock.advance(5 * 60_000L) // 10:23 (+5m)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)

                clock.advance(8 * 60_000L) // 10:31
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                clock.advance(7 * 60_000L) // 10:38 (+7m)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)

                clock.advance(7 * 60_000L) // 10:45 (total active focus = 5+10+8+7 = 30m)
                val s = repo.getFocusSessionForBlockOnce(blockId)!!
                val m = FocusSessionEngine.computeMetrics(s, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(30 * 60_000L, m.trackedActiveFocusMs)
                assertEquals(15 * 60_000L, m.totalPausedMs)
                assertEquals(45 * 60_000L, m.elapsedWallMs)
                assertEquals(epochAt(hour = 10, minute = 45), m.displayEndWallMs)
                assertTrue(m.isTargetReached)
            } finally {
                db.close()
            }
        }
    }

    // Case 7: Alarm scheduler never fires END_WARNING while paused or at stale original end time, and re-arms after pause during warning window
    @Test
    fun case7_alarmsRespectDynamicEndTimeAndResetEndPromptOnPause() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val blockId = "${dateKey}_alarm_dyn"
                val clock = FakeClock(epochAt(hour = 10, minute = 0), 400_000L)
                seedBlock(db, blockId, "10:00", "10:30")
                val repo = newRepo(db, clock)

                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)

                // Pause at 10:15
                clock.advance(15 * 60_000L)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                var blk = repo.getBlockOnce(blockId)!!
                var s = repo.getFocusSessionForBlockOnce(blockId)!!

                // While PAUSED -> NO END_WARNING alarm scheduled!
                val specsWhilePaused = ScheduleNotificationScheduler.computeNextAlarmSpecs(
                    nowMillis = clock.wallMs,
                    zoneId = zoneId,
                    todayKey = dateKey,
                    tomorrowKey = nextDateKey,
                    blocksByDate = mapOf(dateKey to listOf(blk)),
                    focusSessionsByBlockId = mapOf(blockId to s),
                    nowElapsedRealtimeMs = clock.elapsedMs,
                    currentBootCount = clock.boot
                )
                assertTrue(specsWhilePaused.none { it.kind == AlarmSpecKind.END_WARNING })

                // Resume at 10:25 -> END_WARNING alarm must target 10:39:45 (15s before dynamic 10:40 end!), NOT 10:29!
                clock.advance(10 * 60_000L)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                blk = repo.getBlockOnce(blockId)!!
                s = repo.getFocusSessionForBlockOnce(blockId)!!

                val specsAfterResume = ScheduleNotificationScheduler.computeNextAlarmSpecs(
                    nowMillis = clock.wallMs,
                    zoneId = zoneId,
                    todayKey = dateKey,
                    tomorrowKey = nextDateKey,
                    blocksByDate = mapOf(dateKey to listOf(blk)),
                    focusSessionsByBlockId = mapOf(blockId to s),
                    nowElapsedRealtimeMs = clock.elapsedMs,
                    currentBootCount = clock.boot
                )
                val endSpec = specsAfterResume.single { it.kind == AlarmSpecKind.END_WARNING }
                assertEquals(epochAt(hour = 10, minute = 39, second = 45), endSpec.triggerAtEpochMillis)
                assertEquals("10:40", endSpec.endTime)

                // If end warning fires at 10:39:45 and user pauses at 10:39:50 -> endPromptSent resets to false!
                clock.advance(14 * 60_000L + 45_000L) // 10:39:45
                repo.markEndPromptSent(blockId)
                assertTrue(repo.getBlockOnce(blockId)!!.endPromptSent)
                clock.advance(5_000L) // 10:39:50
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                assertFalse(repo.getBlockOnce(blockId)!!.endPromptSent)
            } finally {
                db.close()
            }
        }
    }

    // Case 12: App restart restores exact expected completion time from persisted SQLite Room database
    @Test
    fun case12_appRestart_restoresExactExpectedCompletionTime() = withUtcDefaultZone {
        val dbFile = File.createTempFile("myplan_restart_test_", ".db")
        try {
            val blockId = "${dateKey}_restart"
            val clock1 = FakeClock(epochAt(hour = 10, minute = 0), 500_000L, boot = 7)
            val db1 = Room.databaseBuilder(
                ApplicationProvider.getApplicationContext(),
                WellnessDatabase::class.java,
                dbFile.absolutePath
            )
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .build()
            runBlocking {
                seedBlock(db1, blockId, "10:00", "10:30")
                val repo1 = newRepo(db1, clock1)
                repo1.startFocusSession(blockId, clock1.wallMs, clock1.elapsedMs)
                clock1.advance(15 * 60_000L) // 10:15
                repo1.toggleFocusPause(blockId, clock1.wallMs, clock1.elapsedMs)
            }
            db1.close()

            // Simulate process kill + device reboot (new boot count, elapsedRealtime reset) at 10:25
            val clock2 = FakeClock(epochAt(hour = 10, minute = 25), 12_000L, boot = 8)
            val db2 = Room.databaseBuilder(
                ApplicationProvider.getApplicationContext(),
                WellnessDatabase::class.java,
                dbFile.absolutePath
            )
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .build()
            try {
                runBlocking {
                    val repo2 = newRepo(db2, clock2)
                    val restored = repo2.getFocusSessionForBlockOnce(blockId)!!
                    val m = FocusSessionEngine.computeMetrics(restored, clock2.wallMs, clock2.elapsedMs, clock2.boot)
                    assertEquals(FocusSessionStatus.PAUSED, m.status)
                    assertEquals(15 * 60_000L, m.trackedActiveFocusMs)
                    assertEquals(10 * 60_000L, m.totalPausedMs)
                    assertEquals(epochAt(hour = 10, minute = 40), m.displayEndWallMs)
                }
            } finally {
                db2.close()
            }
        } finally {
            dbFile.delete()
        }
    }

    // Case 13: Activity crossing midnight (23:45 start, 30m planned, 10m pause -> 00:25 next day)
    @Test
    fun case13_midnightCrossing_preservesPostMidnightEndTime() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val blockId = "${dateKey}_midnight"
                val clock = FakeClock(epochAt(dateKey, 23, 45), 600_000L)
                seedBlock(db, blockId, "23:45", "00:15", period = "PM")
                val repo = newRepo(db, clock)

                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                clock.advance(15 * 60_000L) // 00:00 next day
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
                clock.advance(10 * 60_000L) // 00:10 next day

                val blk = repo.getBlockOnce(blockId)!!
                val s = repo.getFocusSessionForBlockOnce(blockId)!!
                val m = FocusSessionEngine.computeMetrics(s, clock.wallMs, clock.elapsedMs, clock.boot)
                assertEquals(epochAt(nextDateKey, 0, 25), m.displayEndWallMs)

                val wedge = resolveExecutedFocusWedgeData(blk, s, 720..1440, clock.wallMs, clock.elapsedMs, clock.boot, zoneId)!!
                assertTrue(wedge.crossesMidnight)
                assertEquals(1465, wedge.actualEndMins)
                assertEquals("00:25", formatDayMinsClock(wedge.actualEndMins))
                assertEquals(1440f, wedge.displayEndMinsFloat, 0.001f) // clipped cleanly to end of PM face
            } finally {
                db.close()
            }
        }
    }

    // Cases 14, 15: Other scheduled activities are untouched & no duplicate records are created
    @Test
    fun cases14_15_overlappingScheduledActivityUntouched_andNoDuplicates() = withUtcDefaultZone {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val activeId = "${dateKey}_active_1000"
                val nextId = "${dateKey}_next_1030"
                val clock = FakeClock(epochAt(hour = 10, minute = 0), 700_000L)
                seedBlock(db, activeId, "10:00", "10:30", label = "Writing", sortOrder = 0)
                seedBlock(db, nextId, "10:30", "11:00", label = "Standup", sortOrder = 1)
                val repo = newRepo(db, clock)

                repo.startFocusSession(activeId, clock.wallMs, clock.elapsedMs)
                clock.advance(15 * 60_000L)
                repo.toggleFocusPause(blockId = activeId, nowEpochMillis = clock.wallMs, nowElapsedRealtimeMs = clock.elapsedMs)
                clock.advance(10 * 60_000L)
                repo.toggleFocusPause(blockId = activeId, nowEpochMillis = clock.wallMs, nowElapsedRealtimeMs = clock.elapsedMs)
                clock.advance(15 * 60_000L)
                repo.completeScheduleBlock(dateKey, activeId, nowEpochMillis = clock.wallMs, nowElapsedRealtimeMs = clock.elapsedMs)

                val allBlocks = db.wellnessDao().getBlocksForDateOnce(ownerKey, dateKey)
                assertEquals(2, allBlocks.size) // strictly no duplicates!

                val standup = allBlocks.first { it.id == nextId }
                assertEquals("10:30", standup.startTime)
                assertEquals("11:00", standup.endTime)
                assertEquals(BlockExecutionStatus.SCHEDULED.name, standup.executionStatus)

                val sessions = db.focusSessionDao().getSessionsForDateOnce(ownerKey, dateKey)
                assertEquals(1, sessions.size)
            } finally {
                db.close()
            }
        }
    }
}

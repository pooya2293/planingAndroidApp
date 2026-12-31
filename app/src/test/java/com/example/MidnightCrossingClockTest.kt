package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.focus.FocusInterval
import com.example.data.focus.FocusIntervalKind
import com.example.data.focus.FocusSession
import com.example.data.focus.FocusSessionStatus
import com.example.data.focus.FocusTimeClock
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.WellnessRepository
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.components.epochMillisToDayMinsFloat
import com.example.ui.components.formatExecutedFocusSummary
import com.example.ui.components.resolveCrossMidnightSpillover
import com.example.ui.components.resolveExecutedFocusWedgeData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class MidnightCrossingClockTest {

    private val dec31 = "2026-12-31"
    private val jan01 = "2027-01-01"
    private val ownerKey = "google:uid-midnight"
    private val utc: ZoneId = ZoneId.of("UTC")
    private val ny: ZoneId = ZoneId.of("America/New_York")
    private val london: ZoneId = ZoneId.of("Europe/London")

    private class FakeClock(
        var wallMs: Long,
        var elapsedMs: Long,
        var boot: Int? = 7
    ) : FocusTimeClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun bootCount(): Int? = boot
        fun advance(deltaMs: Long) {
            wallMs += deltaMs
            elapsedMs += deltaMs
        }
    }

    private fun epochAt(
        dateStr: String,
        hour: Int,
        minute: Int,
        second: Int = 0,
        zoneId: ZoneId = utc
    ): Long {
        val d = LocalDate.parse(dateStr)
        return LocalDateTime.of(d.year, d.month, d.dayOfMonth, hour, minute, second)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
    }

    private fun epochAtOffset(
        dateStr: String,
        hour: Int,
        minute: Int,
        offsetHours: Int
    ): Long {
        val d = LocalDate.parse(dateStr)
        return LocalDateTime.of(d.year, d.month, d.dayOfMonth, hour, minute, 0)
            .toInstant(ZoneOffset.ofHours(offsetHours))
            .toEpochMilli()
    }

    private fun withDefaultZone(zoneId: ZoneId, block: () -> Unit) {
        val prev = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
        try {
            block()
        } finally {
            TimeZone.setDefault(prev)
        }
    }

    private fun makeBlock(
        id: String = "b_midnight",
        dateKey: String = dec31,
        start: String = "23:45",
        end: String = "24:00",
        label: String = "Late Reading",
        period: ClockPeriod = ClockPeriod.PM,
        status: BlockExecutionStatus = BlockExecutionStatus.COMPLETED
    ) = ScheduleBlock(
        id = id,
        period = period,
        start = start,
        end = end,
        label = label,
        fillHex = 0xFF8FB8DE,
        icon = BlockIcon.BOOK,
        executionStatus = status,
        dateKey = dateKey
    )

    private fun newInMemoryDb(): WellnessDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WellnessDatabase::class.java
    )
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

    private fun newRepo(db: WellnessDatabase, clock: FakeClock, dk: String = dec31): WellnessRepository =
        WellnessRepository(
            dao = db.wellnessDao(),
            goalDao = db.goalTreeDao(),
            syncOutboxDao = db.syncOutboxDao(),
            ownerKey = ownerKey,
            firebaseUid = "uid-midnight",
            remoteDataSource = NoOpFirestoreWellnessDataSource,
            todayKey = dk,
            database = db,
            focusClock = clock
        )

    // 1. Crossing midnight WITHOUT pauses: Dec 31 PM shows 23:45-24:00, Jan 1 AM (and morning split night face) shows 00:00-00:15
    @Test
    fun test1_crossingMidnightWithoutPauses_splitsCleanlyAcrossBothDays() {
        val block = makeBlock(id = "b_no_pause_mid", start = "23:45", end = "24:00")
        val tStart = epochAt(dec31, 23, 45)
        val tEnd = epochAt(jan01, 0, 15)
        val session = FocusSession(
            sessionId = "s_no_pause_mid",
            blockId = block.id,
            dateKey = dec31,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = tStart,
            endWallMs = tEnd,
            intervals = listOf(
                FocusInterval("i1", "s_no_pause_mid", block.id, FocusIntervalKind.FOCUS, tStart, tEnd, sequenceOrder = 0)
            )
        )

        // Dec 31 PM clock face (12:00-24:00)
        val dec31Pm = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 23,
            nowMins24 = 50,
            amBlocks = emptyList(),
            pmBlocks = listOf(block),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            focusSessionsByBlockId = mapOf(block.id to session),
            nowEpochMillis = tEnd,
            zoneId = utc,
            displayDateKey = dec31
        )
        val dec31Wedge = dec31Pm.wedges.single { it.block.id == block.id }
        assertEquals(1425f, dec31Wedge.displayStartMinsFloat, 0.01f)
        assertEquals(1440f, dec31Wedge.displayEndMinsFloat, 0.01f)
        assertTrue(dec31Wedge.crossesMidnight)
        assertFalse(dec31Wedge.isContinuationFromPrevDay)
        assertEquals(1, dec31Wedge.focusSegments.size)
        assertEquals(FocusIntervalKind.FOCUS, dec31Wedge.focusSegments[0].kind)
        assertEquals(1425f, dec31Wedge.focusSegments[0].startMinsFloat, 0.01f)
        assertEquals(1440f, dec31Wedge.focusSegments[0].endMinsFloat, 0.01f)

        // Spillover resolver for Jan 1 reuses exact same block and session
        val (spillBlocks, spillSessions) = resolveCrossMidnightSpillover(
            displayDateKey = jan01,
            prevDateBlocks = listOf(block),
            prevDateSessions = mapOf(block.id to session),
            nowEpochMillis = tEnd,
            zoneId = utc
        )
        assertEquals(listOf(block.id), spillBlocks.map { it.id })
        assertEquals(session.sessionId, spillSessions[block.id]?.sessionId)

        // Jan 1 regular AM clock face (00:00-12:00) at 01:00
        val jan01Am = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 1,
            nowMins24 = 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            nowEpochMillis = tEnd,
            zoneId = utc,
            displayDateKey = jan01,
            spilloverBlocks = spillBlocks,
            spilloverFocusSessions = spillSessions
        )
        val jan01Wedge = jan01Am.wedges.single { it.block.id == block.id }
        assertEquals(block.id, jan01Wedge.block.id)
        assertEquals(0f, jan01Wedge.displayStartMinsFloat, 0.01f)
        assertEquals(15f, jan01Wedge.displayEndMinsFloat, 0.01f)
        assertTrue(jan01Wedge.crossesMidnight)
        assertTrue(jan01Wedge.isContinuationFromPrevDay)
        assertEquals(1, jan01Wedge.focusSegments.size)
        assertEquals(0f, jan01Wedge.focusSegments[0].startMinsFloat, 0.01f)
        assertEquals(15f, jan01Wedge.focusSegments[0].endMinsFloat, 0.01f)

        // Jan 1 morning split night face (PM 18-24 • AM 00-06) at 08:30
        val jan01SplitNight = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 8,
            nowMins24 = 510,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            nowEpochMillis = tEnd,
            zoneId = utc,
            displayDateKey = jan01,
            spilloverBlocks = spillBlocks,
            spilloverFocusSessions = spillSessions
        )
        val splitWedge = jan01SplitNight.wedges.single { it.block.id == block.id }
        assertEquals(0f, splitWedge.displayStartMinsFloat, 0.01f)
        assertEquals(15f, splitWedge.displayEndMinsFloat, 0.01f)
        assertTrue(splitWedge.isContinuationFromPrevDay)

        // Jan 1 regular PM clock face (12:00-24:00) must NOT show a phantom 23:45-24:00 wedge
        val jan01Pm = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 14,
            nowMins24 = 840,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            nowEpochMillis = tEnd,
            zoneId = utc,
            displayDateKey = jan01,
            spilloverBlocks = spillBlocks,
            spilloverFocusSessions = spillSessions
        )
        assertTrue("Jan 1 PM face must not show Dec 31 planned block", jan01Pm.wedges.none { it.block.id == block.id })

        // Consistent summary metadata on both days
        val dec31Summary = formatExecutedFocusSummary(dec31Wedge)
        val jan01Summary = formatExecutedFocusSummary(jan01Wedge)
        assertTrue("Dec 31 summary was: $dec31Summary", dec31Summary.contains("Start 23:45") && dec31Summary.contains("End 00:15 (+1d)") && dec31Summary.contains("Focus 30m"))
        assertTrue("Jan 1 summary was: $jan01Summary", jan01Summary.contains("Start 23:45 (-1d)") && jan01Summary.contains("End 00:15") && jan01Summary.contains("Focus 30m"))
    }

    // 2. Crossing midnight WITH pauses: preserves internal focus/pause intervals on both day faces
    @Test
    fun test2_crossingMidnightWithPauses_preservesInternalIntervalsAndMetadata() {
        val block = makeBlock(id = "b_pause_mid", start = "23:45", end = "24:00")
        val tStart = epochAt(dec31, 23, 45)
        val tPauseStart = epochAt(dec31, 23, 55)
        val tPauseEnd = epochAt(jan01, 0, 5)
        val tEnd = epochAt(jan01, 0, 25)
        val session = FocusSession(
            sessionId = "s_pause_mid",
            blockId = block.id,
            dateKey = dec31,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 10 * 60_000L,
            firstStartWallMs = tStart,
            endWallMs = tEnd,
            intervals = listOf(
                FocusInterval("i1", "s_pause_mid", block.id, FocusIntervalKind.FOCUS, tStart, tPauseStart, sequenceOrder = 0),
                FocusInterval("i2", "s_pause_mid", block.id, FocusIntervalKind.PAUSE, tPauseStart, tPauseEnd, sequenceOrder = 1),
                FocusInterval("i3", "s_pause_mid", block.id, FocusIntervalKind.FOCUS, tPauseEnd, tEnd, sequenceOrder = 2)
            )
        )

        val dec31Pm = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 23,
            nowMins24 = 59,
            amBlocks = emptyList(),
            pmBlocks = listOf(block),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            focusSessionsByBlockId = mapOf(block.id to session),
            nowEpochMillis = tEnd,
            zoneId = utc,
            displayDateKey = dec31
        )
        val dec31Wedge = dec31Pm.wedges.single { it.block.id == block.id }
        assertEquals(2, dec31Wedge.focusSegments.size)
        assertEquals(FocusIntervalKind.FOCUS, dec31Wedge.focusSegments[0].kind)
        assertEquals(1425f, dec31Wedge.focusSegments[0].startMinsFloat, 0.01f)
        assertEquals(1435f, dec31Wedge.focusSegments[0].endMinsFloat, 0.01f)
        assertEquals(FocusIntervalKind.PAUSE, dec31Wedge.focusSegments[1].kind)
        assertEquals(1435f, dec31Wedge.focusSegments[1].startMinsFloat, 0.01f)
        assertEquals(1440f, dec31Wedge.focusSegments[1].endMinsFloat, 0.01f)

        val (spillBlocks, spillSessions) = resolveCrossMidnightSpillover(
            displayDateKey = jan01,
            prevDateBlocks = listOf(block),
            prevDateSessions = mapOf(block.id to session),
            nowEpochMillis = tEnd,
            zoneId = utc
        )
        val jan01Am = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 1,
            nowMins24 = 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            nowEpochMillis = tEnd,
            zoneId = utc,
            displayDateKey = jan01,
            spilloverBlocks = spillBlocks,
            spilloverFocusSessions = spillSessions
        )
        val jan01Wedge = jan01Am.wedges.single { it.block.id == block.id }
        assertEquals(2, jan01Wedge.focusSegments.size)
        assertEquals(FocusIntervalKind.PAUSE, jan01Wedge.focusSegments[0].kind)
        assertEquals(0f, jan01Wedge.focusSegments[0].startMinsFloat, 0.01f)
        assertEquals(5f, jan01Wedge.focusSegments[0].endMinsFloat, 0.01f)
        assertEquals(FocusIntervalKind.FOCUS, jan01Wedge.focusSegments[1].kind)
        assertEquals(5f, jan01Wedge.focusSegments[1].startMinsFloat, 0.01f)
        assertEquals(25f, jan01Wedge.focusSegments[1].endMinsFloat, 0.01f)

        // Identical logical metadata on both days
        assertEquals(dec31Wedge.actualFocusMins, jan01Wedge.actualFocusMins)
        assertEquals(dec31Wedge.pausedMins, jan01Wedge.pausedMins)
        assertEquals(dec31Wedge.plannedDurationMins, jan01Wedge.plannedDurationMins)
        assertEquals(30, jan01Wedge.actualFocusMins)
        assertEquals(10, jan01Wedge.pausedMins)
        assertEquals(30, jan01Wedge.plannedDurationMins)

        val decSummary = formatExecutedFocusSummary(dec31Wedge)
        val janSummary = formatExecutedFocusSummary(jan01Wedge)
        assertTrue(decSummary.contains("Start 23:45") && decSummary.contains("End 00:25 (+1d)") && decSummary.contains("Focus 30m") && decSummary.contains("Paused 10m") && decSummary.contains("Planned 30m"))
        assertTrue(janSummary.contains("Start 23:45 (-1d)") && janSummary.contains("End 00:25") && janSummary.contains("Focus 30m") && janSummary.contains("Paused 10m") && janSummary.contains("Planned 30m"))
    }

    // 3. Session remaining PAUSED across midnight projects dynamically onto Jan 1
    @Test
    fun test3_pausedAcrossMidnight_projectsOngoingPauseAndRemainingFocusDynamically() {
        val block = makeBlock(id = "b_paused_live", start = "23:45", end = "24:00", status = BlockExecutionStatus.IN_PROGRESS)
        val tStart = epochAt(dec31, 23, 45)
        val tPauseStart = epochAt(dec31, 23, 55) // 10m focused, 20m remaining
        val tCheck1 = epochAt(jan01, 0, 5)       // 10m paused -> est end 00:25
        val tCheck2 = epochAt(jan01, 0, 10)      // 15m paused -> est end 00:30
        val session = FocusSession(
            sessionId = "s_paused_live",
            blockId = block.id,
            dateKey = dec31,
            status = FocusSessionStatus.PAUSED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 10 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = tStart,
            activeSegmentStartWallMs = tPauseStart,
            activeSegmentStartElapsedRealtimeMs = 100_000L,
            activeSegmentBootCount = 7,
            intervals = listOf(
                FocusInterval("i1", "s_paused_live", block.id, FocusIntervalKind.FOCUS, tStart, tPauseStart, sequenceOrder = 0),
                FocusInterval("i2", "s_paused_live", block.id, FocusIntervalKind.PAUSE, tPauseStart, null, startElapsedRealtimeMs = 100_000L, sequenceOrder = 1)
            )
        )

        // Check 1: at 00:05 Jan 1
        val (spill1Blocks, spill1Sessions) = resolveCrossMidnightSpillover(
            displayDateKey = jan01,
            prevDateBlocks = listOf(block),
            prevDateSessions = mapOf(block.id to session),
            nowEpochMillis = tCheck1,
            nowElapsedRealtimeMs = 100_000L + 10 * 60_000L,
            currentBootCount = 7,
            zoneId = utc
        )
        assertEquals(1, spill1Blocks.size)
        val w1 = resolveExecutedFocusWedgeData(
            block = block,
            session = spill1Sessions[block.id],
            window = 0..720,
            nowEpochMillis = tCheck1,
            nowElapsedRealtimeMs = 100_000L + 10 * 60_000L,
            currentBootCount = 7,
            zoneId = utc,
            displayDateKey = jan01
        )!!
        assertTrue(w1.isContinuationFromPrevDay)
        assertTrue(w1.isPaused)
        assertEquals(2, w1.segments.size)
        assertEquals(FocusIntervalKind.PAUSE, w1.segments[0].kind)
        assertTrue(w1.segments[0].isOngoing)
        assertEquals(0f, w1.segments[0].startMinsFloat, 0.01f)
        assertEquals(5f, w1.segments[0].endMinsFloat, 0.01f)
        assertEquals(FocusIntervalKind.FOCUS, w1.segments[1].kind)
        assertTrue(w1.segments[1].isProjected)
        assertEquals(5f, w1.segments[1].startMinsFloat, 0.01f)
        assertEquals(25f, w1.segments[1].endMinsFloat, 0.01f)

        // Check 2: 5 minutes later at 00:10 Jan 1, pause gap & projected end advance to 00:30
        val w2 = resolveExecutedFocusWedgeData(
            block = block,
            session = session,
            window = 0..720,
            nowEpochMillis = tCheck2,
            nowElapsedRealtimeMs = 100_000L + 15 * 60_000L,
            currentBootCount = 7,
            zoneId = utc,
            displayDateKey = jan01
        )!!
        assertEquals(0f, w2.segments[0].startMinsFloat, 0.01f)
        assertEquals(10f, w2.segments[0].endMinsFloat, 0.01f)
        assertEquals(10f, w2.segments[1].startMinsFloat, 0.01f)
        assertEquals(30f, w2.segments[1].endMinsFloat, 0.01f)
        assertEquals(30, w2.actualEndMins)
    }

    // 4 & 6. Persisted Room DB: activity completing after midnight creates NO duplicates across day boundaries
    @Test
    fun test4And6_persistedCompletionAfterMidnight_noDuplicateBlocksOrSessions() = withDefaultZone(utc) {
        runBlocking {
            val db = newInMemoryDb()
            try {
                val blockId = "${dec31}_late_focus"
                val tStart = epochAt(dec31, 23, 45)
                val clock = FakeClock(tStart, 500_000L)
                db.wellnessDao().insertScheduleBlocks(
                    listOf(
                        ScheduleBlockEntity(
                            id = blockId,
                            dateKey = dec31,
                            periodName = "PM",
                            startTime = "23:45",
                            endTime = "24:00",
                            label = "Midnight Coding",
                            fillHex = 0xFF8FB8DEL,
                            iconKey = "code",
                            isCompleted = false,
                            sortOrder = 0,
                            executionStatus = BlockExecutionStatus.SCHEDULED.name,
                            isManualFocus = false,
                            ownerKey = ownerKey
                        )
                    )
                )
                val repo = newRepo(db, clock, dec31)

                // Start 30m session at 23:45 Dec 31
                repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
                // Override planned duration to 30m for the exact scenario (block was 23:45-24:00)
                val started = repo.getFocusSessionForBlockOnce(blockId)!!
                val sessionId = started.sessionId

                // Focus 10m -> 23:55
                clock.advance(10 * 60_000L)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)

                // Pause 10m -> 00:05 Jan 1
                clock.advance(10 * 60_000L)
                repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)

                // Finish 5m later -> 00:10 Jan 1 (15m total focus, 10m paused)
                clock.advance(5 * 60_000L)
                val finished = repo.completeScheduleBlock(dec31, blockId, nowEpochMillis = clock.wallMs, nowElapsedRealtimeMs = clock.elapsedMs)
                assertNotNull(finished)

                // Verify Room DB has strictly 1 block on Dec 31, 0 on Jan 1, and 1 FocusSession
                val decBlocks = repo.scheduleBlocksForDateFlow(dec31).first()
                val janBlocks = repo.scheduleBlocksForDateFlow(jan01).first()
                val decSessions = repo.observeFocusSessionsForDate(dec31).first()
                val janSessions = repo.observeFocusSessionsForDate(jan01).first()
                assertEquals(1, decBlocks.size)
                assertEquals(0, janBlocks.size)
                assertEquals(1, decSessions.size)
                assertEquals(0, janSessions.size)

                // Spillover projects the SAME logical block and session onto Jan 1
                val (spillBlocks, spillSessions) = resolveCrossMidnightSpillover(
                    displayDateKey = jan01,
                    prevDateBlocks = decBlocks,
                    prevDateSessions = decSessions,
                    nowEpochMillis = clock.wallMs,
                    nowElapsedRealtimeMs = clock.elapsedMs,
                    currentBootCount = clock.boot,
                    zoneId = utc
                )
                assertEquals(1, spillBlocks.size)
                assertEquals(blockId, spillBlocks[0].id)
                assertEquals(sessionId, spillSessions[blockId]?.sessionId)

                // Even if accidentally included in both sources, buildClockDisplayConfig deduplicates by block.id
                val janConfig = buildClockDisplayConfig(
                    facePeriod = ClockPeriod.AM,
                    nowHours24 = 1,
                    nowMins24 = 60,
                    amBlocks = emptyList(),
                    pmBlocks = emptyList(),
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    nowEpochMillis = clock.wallMs,
                    nowElapsedRealtimeMs = clock.elapsedMs,
                    currentBootCount = clock.boot,
                    zoneId = utc,
                    displayDateKey = jan01,
                    spilloverBlocks = spillBlocks + spillBlocks,
                    spilloverFocusSessions = spillSessions
                )
                assertEquals(1, janConfig.wedges.count { it.block.id == blockId })
                val janWedge = janConfig.wedges.single()
                assertEquals(2, janWedge.focusSegments.size)
                assertEquals(FocusIntervalKind.PAUSE, janWedge.focusSegments[0].kind)
                assertEquals(0f, janWedge.focusSegments[0].startMinsFloat, 0.01f)
                assertEquals(5f, janWedge.focusSegments[0].endMinsFloat, 0.01f)
                assertEquals(FocusIntervalKind.FOCUS, janWedge.focusSegments[1].kind)
                assertEquals(5f, janWedge.focusSegments[1].startMinsFloat, 0.01f)
                assertEquals(10f, janWedge.focusSegments[1].endMinsFloat, 0.01f)
            } finally {
                db.close()
            }
        }
    }

    // 5a. DST Spring Forward (America/New_York 2026-03-08, 23-hour day)
    @Test
    fun test5a_dstSpringForward_midnightBoundaryAndSkippedHour() {
        val mar08 = "2026-03-08"
        val mar09 = "2026-03-09"
        // 01:45 EST (-05:00) -> 03:15 EDT (-04:00) is exactly 30 elapsed minutes
        val tStart = epochAtOffset(mar08, 1, 45, -5)
        val tEnd = epochAtOffset(mar08, 3, 15, -4)
        assertEquals(30 * 60_000L, tEnd - tStart)

        val block = makeBlock(id = "b_spring", dateKey = mar08, start = "01:45", end = "03:15", period = ClockPeriod.AM)
        val session = FocusSession(
            sessionId = "s_spring",
            blockId = block.id,
            dateKey = mar08,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = tStart,
            endWallMs = tEnd,
            intervals = listOf(
                FocusInterval("i1", "s_spring", block.id, FocusIntervalKind.FOCUS, tStart, tEnd, sequenceOrder = 0)
            )
        )
        val wedge = resolveExecutedFocusWedgeData(
            block = block,
            session = session,
            window = 0..720,
            nowEpochMillis = tEnd,
            zoneId = ny,
            displayDateKey = mar08
        )!!
        assertEquals(105f, wedge.displayStartMinsFloat, 0.01f) // 01:45
        assertEquals(195f, wedge.displayEndMinsFloat, 0.01f)   // 03:15
        assertEquals(30, wedge.actualFocusMins)                // exact elapsed focus time
        assertFalse(wedge.crossesMidnight)

        // Midnight crossing after Spring Forward (23:45 EDT Mar 8 -> 00:25 EDT Mar 9)
        val nightStart = epochAt(mar08, 23, 45, zoneId = ny)
        val nightEnd = epochAt(mar09, 0, 25, zoneId = ny)
        assertEquals(40 * 60_000L, nightEnd - nightStart)
        val nightBlock = makeBlock(id = "b_spring_mid", dateKey = mar08, start = "23:45", end = "24:00", period = ClockPeriod.PM)
        val nightSession = FocusSession(
            sessionId = "s_spring_mid",
            blockId = nightBlock.id,
            dateKey = mar08,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 40 * 60_000L,
            accumulatedFocusMs = 40 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = nightStart,
            endWallMs = nightEnd,
            intervals = listOf(
                FocusInterval("i1", "s_spring_mid", nightBlock.id, FocusIntervalKind.FOCUS, nightStart, nightEnd, sequenceOrder = 0)
            )
        )
        val mar08Wedge = resolveExecutedFocusWedgeData(nightBlock, nightSession, 720..1440, nightEnd, zoneId = ny, displayDateKey = mar08)!!
        val mar09Wedge = resolveExecutedFocusWedgeData(nightBlock, nightSession, 0..720, nightEnd, zoneId = ny, displayDateKey = mar09)!!
        assertEquals(1425f, mar08Wedge.displayStartMinsFloat, 0.01f)
        assertEquals(1440f, mar08Wedge.displayEndMinsFloat, 0.01f)
        assertEquals(0f, mar09Wedge.displayStartMinsFloat, 0.01f)
        assertEquals(25f, mar09Wedge.displayEndMinsFloat, 0.01f)
        assertTrue(mar09Wedge.isContinuationFromPrevDay)
    }

    // 5b. DST Fall Back (America/New_York 2026-11-01, 25-hour day)
    @Test
    fun test5b_dstFallBack_repeatedHourAnd25HourMidnightBoundary() {
        val nov01 = "2026-11-01"
        val nov02 = "2026-11-02"

        // 01:45 EDT (-04:00) -> 01:15 EST (-05:00) is 30 real elapsed minutes across the repeated hour
        val tStart = epochAtOffset(nov01, 1, 45, -4)
        val tEnd = epochAtOffset(nov01, 1, 15, -5)
        assertEquals(30 * 60_000L, tEnd - tStart)

        val block = makeBlock(id = "b_fall", dateKey = nov01, start = "01:45", end = "02:15", period = ClockPeriod.AM)
        val session = FocusSession(
            sessionId = "s_fall",
            blockId = block.id,
            dateKey = nov01,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = tStart,
            endWallMs = tEnd,
            intervals = listOf(
                FocusInterval("i1", "s_fall", block.id, FocusIntervalKind.FOCUS, tStart, tEnd, sequenceOrder = 0)
            )
        )
        val wedge = resolveExecutedFocusWedgeData(
            block = block,
            session = session,
            window = 0..720,
            nowEpochMillis = tEnd,
            zoneId = ny,
            displayDateKey = nov01
        )
        assertNotNull("Fall Back repeated-hour segment must not be dropped", wedge)
        assertTrue("Fall Back segment must not invert", wedge!!.displayEndMinsFloat > wedge.displayStartMinsFloat)
        assertEquals(105f, wedge.displayStartMinsFloat, 0.01f)
        assertEquals(135f, wedge.displayEndMinsFloat, 0.01f) // 30m safe monotonic visual span
        assertEquals(30, wedge.actualFocusMins)

        // 25-hour local day: 23:45 EST on Nov 1 is STILL Nov 1 (NOT prematurely spilled at 23:00!)
        val lateStart = epochAt(nov01, 23, 45, zoneId = ny)
        val lateEnd = epochAt(nov02, 0, 25, zoneId = ny)
        assertEquals(40 * 60_000L, lateEnd - lateStart)
        val lateBlock = makeBlock(id = "b_fall_mid", dateKey = nov01, start = "23:45", end = "24:00", period = ClockPeriod.PM)
        val lateSession = FocusSession(
            sessionId = "s_fall_mid",
            blockId = lateBlock.id,
            dateKey = nov01,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 40 * 60_000L,
            accumulatedFocusMs = 40 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = lateStart,
            endWallMs = lateEnd,
            intervals = listOf(
                FocusInterval("i1", "s_fall_mid", lateBlock.id, FocusIntervalKind.FOCUS, lateStart, lateEnd, sequenceOrder = 0)
            )
        )
        val nov01Wedge = resolveExecutedFocusWedgeData(lateBlock, lateSession, 720..1440, lateEnd, zoneId = ny, displayDateKey = nov01)!!
        val nov02Wedge = resolveExecutedFocusWedgeData(lateBlock, lateSession, 0..720, lateEnd, zoneId = ny, displayDateKey = nov02)!!
        assertEquals(1425f, nov01Wedge.displayStartMinsFloat, 0.01f)
        assertEquals(1440f, nov01Wedge.displayEndMinsFloat, 0.01f)
        assertEquals(0f, nov02Wedge.displayStartMinsFloat, 0.01f)
        assertEquals(25f, nov02Wedge.displayEndMinsFloat, 0.01f)
        assertTrue(nov02Wedge.isContinuationFromPrevDay)

        // Verify Europe/London helper respects local wall-clock minutes during DST day (2026-10-25, 25h day)
        val ukLate = epochAt("2026-10-25", 23, 30, zoneId = london)
        assertEquals(1410f, epochMillisToDayMinsFloat(ukLate, "2026-10-25", london), 0.01f)
        val ukNext = epochAt("2026-10-26", 0, 15, zoneId = london)
        assertEquals(1455f, epochMillisToDayMinsFloat(ukNext, "2026-10-25", london), 0.01f)
    }

    // Extra safety: exact midnight end (23:45-00:00) must NOT spill into Jan 1
    @Test
    fun exactMidnightEnd_doesNotSpillIntoNextDay() {
        val block = makeBlock(id = "b_exact_mid", start = "23:45", end = "24:00")
        val tStart = epochAt(dec31, 23, 45)
        val tEnd = epochAt(jan01, 0, 0)
        val session = FocusSession(
            sessionId = "s_exact_mid",
            blockId = block.id,
            dateKey = dec31,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 15 * 60_000L,
            accumulatedFocusMs = 15 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = tStart,
            endWallMs = tEnd,
            intervals = listOf(
                FocusInterval("i1", "s_exact_mid", block.id, FocusIntervalKind.FOCUS, tStart, tEnd, sequenceOrder = 0)
            )
        )
        val (spillBlocks, spillSessions) = resolveCrossMidnightSpillover(
            displayDateKey = jan01,
            prevDateBlocks = listOf(block),
            prevDateSessions = mapOf(block.id to session),
            nowEpochMillis = tEnd,
            zoneId = utc
        )
        assertTrue(spillBlocks.isEmpty())
        assertTrue(spillSessions.isEmpty())
        assertNull(resolveExecutedFocusWedgeData(block, session, 0..720, tEnd, zoneId = utc, displayDateKey = jan01))
    }
}

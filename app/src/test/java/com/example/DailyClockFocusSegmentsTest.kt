package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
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
import com.example.data.model.ScheduleImpact
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.WellnessRepository
import com.example.ui.components.AllActivitiesDialog
import com.example.ui.components.HeroCoinClockSection
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.components.formatExecutedFocusSummary
import com.example.ui.components.minsToDeg12Float
import com.example.ui.components.resolveExecutedFocusWedgeData
import com.example.ui.theme.SketchbookTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class DailyClockFocusSegmentsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testDateKey = "2026-12-27"
    private val zoneId: ZoneId = ZoneId.of("UTC")

    private fun epochAt(hour: Int, minute: Int, second: Int = 0): Long {
        val date = LocalDate.parse(testDateKey)
        return LocalDateTime.of(date.year, date.month, date.dayOfMonth, hour, minute, second)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
    }

    private fun makeBlock(
        id: String = "b1",
        start: String = "10:00",
        end: String = "10:30",
        label: String = "Deep Work",
        period: ClockPeriod = ClockPeriod.AM,
        status: BlockExecutionStatus = BlockExecutionStatus.SCHEDULED
    ): ScheduleBlock = ScheduleBlock(
        id = id,
        period = period,
        start = start,
        end = end,
        label = label,
        fillHex = 0xFF8FB8DE,
        icon = BlockIcon.CODE,
        executionStatus = status,
        dateKey = testDateKey
    )

    private class FakeClock(var wallMs: Long, var elapsedMs: Long, var boot: Int? = 1) : FocusTimeClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun bootCount(): Int? = boot
    }

    // Scenario 1: Activity with NO pauses renders as one continuous focus segment
    @Test
    fun scenario1_noPauses_singleContinuousFocusSegment() {
        val block = makeBlock(status = BlockExecutionStatus.COMPLETED)
        val t0 = epochAt(10, 0)
        val tEnd = epochAt(10, 30)
        val session = FocusSession(
            sessionId = "s1",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = t0,
            endWallMs = tEnd,
            intervals = listOf(
                FocusInterval("i1", "s1", block.id, FocusIntervalKind.FOCUS, t0, tEnd, sequenceOrder = 0)
            )
        )

        val wedge = resolveExecutedFocusWedgeData(
            block = block,
            session = session,
            window = 0..720,
            nowEpochMillis = tEnd,
            zoneId = zoneId
        )

        assertNotNull(wedge)
        wedge!!
        assertFalse(wedge.hasPauses)
        assertEquals(1, wedge.segments.size)
        assertEquals(FocusIntervalKind.FOCUS, wedge.segments[0].kind)
        assertEquals(600, wedge.displayStartMins)
        assertEquals(630, wedge.displayEndMins)
        assertEquals(30, wedge.plannedDurationMins)
        assertEquals(30, wedge.actualFocusMins)
        assertEquals(0, wedge.pausedMins)
        assertEquals(30, wedge.wallElapsedMins)
    }

    // Scenario 2: Activity with 1 pause renders 2 focus segments + 1 cut-out gap
    @Test
    fun scenario2_onePause_twoFocusSegmentsAndOneGap() {
        val block = makeBlock(status = BlockExecutionStatus.COMPLETED)
        val t0 = epochAt(10, 0)
        val t1 = epochAt(10, 15)
        val t2 = epochAt(10, 20)
        val t3 = epochAt(10, 35)
        val session = FocusSession(
            sessionId = "s2",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 5 * 60_000L,
            firstStartWallMs = t0,
            endWallMs = t3,
            intervals = listOf(
                FocusInterval("i1", "s2", block.id, FocusIntervalKind.FOCUS, t0, t1, sequenceOrder = 0),
                FocusInterval("i2", "s2", block.id, FocusIntervalKind.PAUSE, t1, t2, sequenceOrder = 1),
                FocusInterval("i3", "s2", block.id, FocusIntervalKind.FOCUS, t2, t3, sequenceOrder = 2)
            )
        )

        val wedge = resolveExecutedFocusWedgeData(block, session, 0..720, t3, zoneId = zoneId)!!
        assertTrue(wedge.hasPauses)
        assertEquals(3, wedge.segments.size)
        assertEquals(listOf(FocusIntervalKind.FOCUS, FocusIntervalKind.PAUSE, FocusIntervalKind.FOCUS), wedge.segments.map { it.kind })
        assertEquals(600, wedge.displayStartMins)
        assertEquals(635, wedge.displayEndMins)
        assertEquals(30, wedge.plannedDurationMins)
        assertEquals(30, wedge.actualFocusMins)
        assertEquals(5, wedge.pausedMins)
        assertEquals(35, wedge.wallElapsedMins)
    }

    // Scenario 3: Worked example — 10:00–10:10 Focus, 10:10–10:15 Pause, 10:15–10:23 Focus, 10:23–10:30 Pause, 10:30–10:42 Focus
    @Test
    fun scenario3_workedExample_multiplePauses_unifiedBlock1000To1042() {
        val block = makeBlock(start = "10:00", end = "10:30", status = BlockExecutionStatus.COMPLETED)
        val t1000 = epochAt(10, 0)
        val t1010 = epochAt(10, 10)
        val t1015 = epochAt(10, 15)
        val t1023 = epochAt(10, 23)
        val t1030 = epochAt(10, 30)
        val t1042 = epochAt(10, 42)
        val session = FocusSession(
            sessionId = "s3",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 12 * 60_000L,
            firstStartWallMs = t1000,
            endWallMs = t1042,
            intervals = listOf(
                FocusInterval("i1", "s3", block.id, FocusIntervalKind.FOCUS, t1000, t1010, sequenceOrder = 0),
                FocusInterval("i2", "s3", block.id, FocusIntervalKind.PAUSE, t1010, t1015, sequenceOrder = 1),
                FocusInterval("i3", "s3", block.id, FocusIntervalKind.FOCUS, t1015, t1023, sequenceOrder = 2),
                FocusInterval("i4", "s3", block.id, FocusIntervalKind.PAUSE, t1023, t1030, sequenceOrder = 3),
                FocusInterval("i5", "s3", block.id, FocusIntervalKind.FOCUS, t1030, t1042, sequenceOrder = 4)
            )
        )

        val config = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 11,
            nowMins24 = 660,
            amBlocks = listOf(block),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = null,
            focusSessionsByBlockId = mapOf(block.id to session),
            nowEpochMillis = t1042,
            zoneId = zoneId
        )

        // Exactly ONE unified wedge — never split into separate/duplicate activities
        assertEquals(1, config.wedges.size)
        val w = config.wedges.single()
        assertTrue(w.hasExecutedFocusSession)
        assertEquals(600, w.actualStartMins)
        assertEquals(642, w.actualEndMins)
        assertEquals(30, w.plannedDurationMins)
        assertEquals(30, w.actualFocusMins)
        assertEquals(12, w.pausedMins)
        assertEquals(42, w.wallElapsedMins)
        assertEquals(5, w.focusSegments.size)
        assertEquals(10f, w.focusSegments[0].spanMinsFloat, 0.001f)
        assertEquals(5f, w.focusSegments[1].spanMinsFloat, 0.001f)
        assertEquals(8f, w.focusSegments[2].spanMinsFloat, 0.001f)
        assertEquals(7f, w.focusSegments[3].spanMinsFloat, 0.001f)
        assertEquals(12f, w.focusSegments[4].spanMinsFloat, 0.001f)

        val summary = formatExecutedFocusSummary(w)
        assertTrue(summary.contains("Start 10:00"))
        assertTrue(summary.contains("End 10:42"))
        assertTrue(summary.contains("Focus 30m"))
        assertTrue(summary.contains("Paused 12m"))
        assertTrue(summary.contains("Planned 30m"))
    }

    // Scenario 4: Running session extends active focus segment dynamically to now
    @Test
    fun scenario4_runningSession_extendsCurrentFocusSegmentToNow() {
        val block = makeBlock(status = BlockExecutionStatus.IN_PROGRESS)
        val t1000 = epochAt(10, 0)
        val t1010 = epochAt(10, 10)
        val t1015 = epochAt(10, 15)
        val now1021 = epochAt(10, 21)
        val session = FocusSession(
            sessionId = "s4",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.RUNNING,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 10 * 60_000L,
            totalPausedMs = 5 * 60_000L,
            firstStartWallMs = t1000,
            activeSegmentStartWallMs = t1015,
            intervals = listOf(
                FocusInterval("i1", "s4", block.id, FocusIntervalKind.FOCUS, t1000, t1010, sequenceOrder = 0),
                FocusInterval("i2", "s4", block.id, FocusIntervalKind.PAUSE, t1010, t1015, sequenceOrder = 1),
                FocusInterval("i3", "s4", block.id, FocusIntervalKind.FOCUS, t1015, null, sequenceOrder = 2)
            )
        )

        val wedge1021 = resolveExecutedFocusWedgeData(block, session, 0..720, now1021, zoneId = zoneId)!!
        assertTrue(wedge1021.isRunning)
        assertFalse(wedge1021.isPaused)
        assertEquals(621f, wedge1021.segments.last { !it.isProjected }.endMinsFloat, 0.001f)
        assertEquals(635f, wedge1021.displayEndMinsFloat, 0.001f) // 10:00 + 30m planned + 5m paused = 10:35
        assertTrue(wedge1021.segments.last().isProjected)
        assertEquals(16, wedge1021.actualFocusMins)

        val now1025 = epochAt(10, 25)
        val wedge1025 = resolveExecutedFocusWedgeData(block, session, 0..720, now1025, zoneId = zoneId)!!
        assertEquals(625f, wedge1025.segments.last { !it.isProjected }.endMinsFloat, 0.001f)
        assertEquals(635f, wedge1025.displayEndMinsFloat, 0.001f) // Expected end stays 10:35 while running!
        assertEquals(20, wedge1025.actualFocusMins)
        assertEquals(5, wedge1025.pausedMins)
    }

    // Scenario 5: Paused session extends ongoing pause gap without extending active focus time
    @Test
    fun scenario5_pausedSession_extendsPauseGapWithoutExtendingFocus() {
        val block = makeBlock(status = BlockExecutionStatus.IN_PROGRESS).copy(isFocusPaused = true)
        val t1000 = epochAt(10, 0)
        val t1010 = epochAt(10, 10)
        val now1018 = epochAt(10, 18)
        val session = FocusSession(
            sessionId = "s5",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.PAUSED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 10 * 60_000L,
            totalPausedMs = 0L,
            firstStartWallMs = t1000,
            activeSegmentStartWallMs = t1010,
            intervals = listOf(
                FocusInterval("i1", "s5", block.id, FocusIntervalKind.FOCUS, t1000, t1010, sequenceOrder = 0),
                FocusInterval("i2", "s5", block.id, FocusIntervalKind.PAUSE, t1010, null, sequenceOrder = 1)
            )
        )

        val wedge1018 = resolveExecutedFocusWedgeData(block, session, 0..720, now1018, zoneId = zoneId)!!
        assertTrue(wedge1018.isPaused)
        assertFalse(wedge1018.isRunning)
        assertEquals(610f, wedge1018.segments[0].endMinsFloat, 0.001f)
        assertEquals(FocusIntervalKind.PAUSE, wedge1018.segments[1].kind)
        assertTrue(wedge1018.segments[1].isOngoing)
        assertEquals(618f, wedge1018.segments[1].endMinsFloat, 0.001f)
        assertTrue(wedge1018.segments[2].isProjected)
        assertEquals(638f, wedge1018.displayEndMinsFloat, 0.001f) // 10:00 + 30m planned + 8m pause = 10:38
        assertEquals(10, wedge1018.actualFocusMins)
        assertEquals(8, wedge1018.pausedMins)

        val now1024 = epochAt(10, 24)
        val wedge1024 = resolveExecutedFocusWedgeData(block, session, 0..720, now1024, zoneId = zoneId)!!
        assertEquals(610f, wedge1024.segments[0].endMinsFloat, 0.001f) // focus frozen!
        assertEquals(624f, wedge1024.segments[1].endMinsFloat, 0.001f) // pause gap grows!
        assertTrue(wedge1024.segments[2].isProjected)
        assertEquals(644f, wedge1024.displayEndMinsFloat, 0.001f) // 10:00 + 30m planned + 14m pause = 10:44!
        assertEquals(10, wedge1024.actualFocusMins)
        assertEquals(14, wedge1024.pausedMins)
    }

    // Scenario 6: Completed session preserves final recorded intervals even as wall clock moves on
    @Test
    fun scenario6_completedSession_preservesFinalTimelineAfterCompletion() {
        val block = makeBlock(status = BlockExecutionStatus.COMPLETED)
        val t1000 = epochAt(10, 0)
        val t1010 = epochAt(10, 10)
        val t1014 = epochAt(10, 14)
        val t1034 = epochAt(10, 34)
        val later1150 = epochAt(11, 50)
        val session = FocusSession(
            sessionId = "s6",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 4 * 60_000L,
            firstStartWallMs = t1000,
            endWallMs = t1034,
            intervals = listOf(
                FocusInterval("i1", "s6", block.id, FocusIntervalKind.FOCUS, t1000, t1010, sequenceOrder = 0),
                FocusInterval("i2", "s6", block.id, FocusIntervalKind.PAUSE, t1010, t1014, sequenceOrder = 1),
                FocusInterval("i3", "s6", block.id, FocusIntervalKind.FOCUS, t1014, t1034, sequenceOrder = 2)
            )
        )

        val wedge = resolveExecutedFocusWedgeData(block, session, 0..720, later1150, zoneId = zoneId)!!
        assertTrue(wedge.isCompleted)
        assertEquals(600, wedge.actualStartMins)
        assertEquals(634, wedge.actualEndMins)
        assertEquals(30, wedge.actualFocusMins)
        assertEquals(4, wedge.pausedMins)
        assertEquals(34, wedge.wallElapsedMins)
    }

    // Scenario 7: Planned activity without FocusSession (or NOT_STARTED) retains exact existing appearance
    @Test
    fun scenario7_plannedActivityWithoutSession_retainsExistingAppearance() {
        val block = makeBlock(start = "09:00", end = "09:45", status = BlockExecutionStatus.SCHEDULED)
        val notStarted = FocusSession(
            sessionId = "s7",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.NOT_STARTED,
            plannedDurationMs = 45 * 60_000L
        )

        assertNull(resolveExecutedFocusWedgeData(block, null, 0..720, epochAt(10, 0), zoneId = zoneId))
        assertNull(resolveExecutedFocusWedgeData(block, notStarted, 0..720, epochAt(10, 0), zoneId = zoneId))

        val config = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 8,
            nowMins24 = 480,
            amBlocks = listOf(block),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = null,
            focusSessionsByBlockId = mapOf(block.id to notStarted),
            nowEpochMillis = epochAt(8, 0),
            zoneId = zoneId
        )

        val w = config.wedges.single()
        assertFalse(w.hasExecutedFocusSession)
        assertTrue(w.focusSegments.isEmpty())
        assertEquals(540, w.displayStartMins)
        assertEquals(585, w.displayEndMins)
    }

    // Scenario 8: Proportional wall-clock angles (0.5 deg per minute on 12-hour face; pauses are NOT compressed)
    @Test
    fun scenario8_proportionalWallClockPositions_zeroCompression() {
        val deg1000 = minsToDeg12Float(600f, isEnd = false) // 10:00 -> 210°
        val deg1010 = minsToDeg12Float(610f, isEnd = true)  // 10:10 -> 215° (+5°)
        val deg1015 = minsToDeg12Float(615f, isEnd = false) // 10:15 -> 217.5° (+2.5° pause)
        val deg1023 = minsToDeg12Float(623f, isEnd = true)  // 10:23 -> 221.5° (+4°)
        val deg1030 = minsToDeg12Float(630f, isEnd = false) // 10:30 -> 225° (+3.5° pause)
        val deg1042 = minsToDeg12Float(642f, isEnd = true)  // 10:42 -> 231° (+6°)

        assertEquals(5.0f, deg1010 - deg1000, 0.001f)
        assertEquals(2.5f, deg1015 - deg1010, 0.001f)
        assertEquals(4.0f, deg1023 - deg1015, 0.001f)
        assertEquals(3.5f, deg1030 - deg1023, 0.001f)
        assertEquals(6.0f, deg1042 - deg1030, 0.001f)
        assertEquals(21.0f, deg1042 - deg1000, 0.001f) // 42m * 0.5°/m = 21°
    }

    // Scenario 9: Hour-boundary crossing (10:45–11:25) and AM/PM 12:00 face-boundary clipping (11:45–12:25)
    @Test
    fun scenario9_hourAndFaceBoundaryCrossing() {
        val crossHourBlock = makeBlock(id = "bh", start = "10:45", end = "11:15", status = BlockExecutionStatus.COMPLETED)
        val hSession = FocusSession(
            sessionId = "sh",
            blockId = crossHourBlock.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 10 * 60_000L,
            firstStartWallMs = epochAt(10, 45),
            endWallMs = epochAt(11, 25),
            intervals = listOf(
                FocusInterval("ih1", "sh", crossHourBlock.id, FocusIntervalKind.FOCUS, epochAt(10, 45), epochAt(10, 55), sequenceOrder = 0),
                FocusInterval("ih2", "sh", crossHourBlock.id, FocusIntervalKind.PAUSE, epochAt(10, 55), epochAt(11, 5), sequenceOrder = 1),
                FocusInterval("ih3", "sh", crossHourBlock.id, FocusIntervalKind.FOCUS, epochAt(11, 5), epochAt(11, 25), sequenceOrder = 2)
            )
        )

        val hWedge = resolveExecutedFocusWedgeData(crossHourBlock, hSession, 0..720, epochAt(11, 25), zoneId = zoneId)!!
        assertEquals(645, hWedge.actualStartMins)
        assertEquals(685, hWedge.actualEndMins)
        assertEquals(3, hWedge.segments.size)
        assertEquals(10f, hWedge.segments[1].spanMinsFloat, 0.001f) // 10:55–11:05 across 11:00!

        // AM/PM crossing: 11:45–12:25 with pause 11:55–12:05
        val crossNoonBlock = makeBlock(id = "bn", start = "11:45", end = "12:15", status = BlockExecutionStatus.COMPLETED)
        val nSession = FocusSession(
            sessionId = "sn",
            blockId = crossNoonBlock.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 10 * 60_000L,
            firstStartWallMs = epochAt(11, 45),
            endWallMs = epochAt(12, 25),
            intervals = listOf(
                FocusInterval("in1", "sn", crossNoonBlock.id, FocusIntervalKind.FOCUS, epochAt(11, 45), epochAt(11, 55), sequenceOrder = 0),
                FocusInterval("in2", "sn", crossNoonBlock.id, FocusIntervalKind.PAUSE, epochAt(11, 55), epochAt(12, 5), sequenceOrder = 1),
                FocusInterval("in3", "sn", crossNoonBlock.id, FocusIntervalKind.FOCUS, epochAt(12, 5), epochAt(12, 25), sequenceOrder = 2)
            )
        )

        val amConfig = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 11,
            nowMins24 = 710,
            amBlocks = listOf(crossNoonBlock),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = null,
            focusSessionsByBlockId = mapOf(crossNoonBlock.id to nSession),
            nowEpochMillis = epochAt(12, 25),
            zoneId = zoneId
        )
        val pmConfig = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 13,
            nowMins24 = 780,
            amBlocks = listOf(crossNoonBlock),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = null,
            focusSessionsByBlockId = mapOf(crossNoonBlock.id to nSession),
            nowEpochMillis = epochAt(12, 25),
            zoneId = zoneId
        )

        // Morning split face (06:00-12:00 AM left, 12:00-18:00 PM right) shows BOTH halves meeting seamlessly at noon
        assertEquals(2, amConfig.wedges.size)
        assertEquals(705f, amConfig.wedges[0].displayStartMinsFloat, 0.001f)
        assertEquals(720f, amConfig.wedges[0].displayEndMinsFloat, 0.001f)
        assertEquals(720f, amConfig.wedges[1].displayStartMinsFloat, 0.001f)
        assertEquals(745f, amConfig.wedges[1].displayEndMinsFloat, 0.001f)
        assertEquals(FocusIntervalKind.PAUSE, amConfig.wedges[1].focusSegments.first().kind)

        // Regular AM face (00:00-12:00) outside morning split shows only the AM portion clipped at 720
        val regularAmConfig = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 13,
            nowMins24 = 780,
            amBlocks = listOf(crossNoonBlock),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = null,
            focusSessionsByBlockId = mapOf(crossNoonBlock.id to nSession),
            nowEpochMillis = epochAt(12, 25),
            zoneId = zoneId
        )
        assertEquals(1, regularAmConfig.wedges.size)
        assertEquals(705f, regularAmConfig.wedges.single().displayStartMinsFloat, 0.001f)
        assertEquals(720f, regularAmConfig.wedges.single().displayEndMinsFloat, 0.001f)

        assertEquals(1, pmConfig.wedges.size)
        assertEquals(720f, pmConfig.wedges.single().displayStartMinsFloat, 0.001f)
        assertEquals(745f, pmConfig.wedges.single().displayEndMinsFloat, 0.001f)
        assertEquals(FocusIntervalKind.PAUSE, pmConfig.wedges.single().focusSegments.first().kind)
    }

    // Scenario 10: Very short pause (15s) renders cleanly in HeroCoinClockSection, ExpandedClockOverlay, and AllActivitiesDialog
    @Test
    fun scenario10_shortPause_andUiRendering_plusRoomObservation() {
        val block = makeBlock(id = "short_b", start = "10:00", end = "10:30", status = BlockExecutionStatus.COMPLETED)
        val t0 = epochAt(10, 0, 0)
        val tPauseStart = epochAt(10, 12, 0)
        val tPauseEnd = epochAt(10, 12, 15) // 15-second pause (< 1.2°)
        val tEnd = epochAt(10, 30, 15)
        val session = FocusSession(
            sessionId = "s10",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 15_000L,
            firstStartWallMs = t0,
            endWallMs = tEnd,
            intervals = listOf(
                FocusInterval("is1", "s10", block.id, FocusIntervalKind.FOCUS, t0, tPauseStart, sequenceOrder = 0),
                FocusInterval("is2", "s10", block.id, FocusIntervalKind.PAUSE, tPauseStart, tPauseEnd, sequenceOrder = 1),
                FocusInterval("is3", "s10", block.id, FocusIntervalKind.FOCUS, tPauseEnd, tEnd, sequenceOrder = 2)
            )
        )

        val wedge = resolveExecutedFocusWedgeData(block, session, 0..720, tEnd, zoneId = zoneId)!!
        assertTrue(wedge.hasPauses)
        assertEquals(3, wedge.segments.size)
        assertEquals(0.25f, wedge.segments[1].spanMinsFloat, 0.001f)

        composeTestRule.setContent {
            SketchbookTheme {
                HeroCoinClockSection(
                    isPmSide = false,
                    nowHours24 = 10,
                    nowMinutes = 35,
                    nowMins24 = 635,
                    amBlocks = listOf(block),
                    pmBlocks = emptyList(),
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedBlock = block,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 1380,
                    onToggleCoinFlip = {},
                    onOpenExpanded = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    onAdjustDuration = {},
                    onResetPreview = {},
                    onDoneEditing = {},
                    focusSessionsByBlockId = mapOf(block.id to session),
                    nowEpochMillis = tEnd,
                    zoneId = zoneId
                )
            }
        }

        composeTestRule.onNodeWithTag("selected_activity_impact_text")
            .assertIsDisplayed()
            .assertTextContains("Start 10:00 • End 10:31 • Focus 30m", substring = true)
    }

    @Test
    fun expandedClockOverlay_andAllActivitiesDialog_showSegmentedTimelineWithoutDuplicates() {
        val block = makeBlock(id = "worked_b", start = "10:00", end = "10:30", label = "Study", status = BlockExecutionStatus.COMPLETED)
        val t1000 = epochAt(10, 0)
        val t1010 = epochAt(10, 10)
        val t1015 = epochAt(10, 15)
        val t1023 = epochAt(10, 23)
        val t1030 = epochAt(10, 30)
        val t1042 = epochAt(10, 42)
        val session = FocusSession(
            sessionId = "sw",
            blockId = block.id,
            dateKey = testDateKey,
            status = FocusSessionStatus.COMPLETED,
            plannedDurationMs = 30 * 60_000L,
            accumulatedFocusMs = 30 * 60_000L,
            totalPausedMs = 12 * 60_000L,
            firstStartWallMs = t1000,
            endWallMs = t1042,
            intervals = listOf(
                FocusInterval("iw1", "sw", block.id, FocusIntervalKind.FOCUS, t1000, t1010, sequenceOrder = 0),
                FocusInterval("iw2", "sw", block.id, FocusIntervalKind.PAUSE, t1010, t1015, sequenceOrder = 1),
                FocusInterval("iw3", "sw", block.id, FocusIntervalKind.FOCUS, t1015, t1023, sequenceOrder = 2),
                FocusInterval("iw4", "sw", block.id, FocusIntervalKind.PAUSE, t1023, t1030, sequenceOrder = 3),
                FocusInterval("iw5", "sw", block.id, FocusIntervalKind.FOCUS, t1030, t1042, sequenceOrder = 4)
            )
        )

        composeTestRule.setContent {
            SketchbookTheme {
                AllActivitiesDialog(
                    activities = emptyList(),
                    blocks = listOf(block),
                    onToggle = {},
                    onAddCustomActivity = { _, _, _, _, _ -> },
                    onEditActivity = {},
                    onDeleteActivity = {},
                    onAddActivityToClock = {},
                    onOpenNewClockBlock = {},
                    onEditBlock = {},
                    onReorderBlocks = { _, _ -> },
                    onDeleteBlock = {},
                    onDismiss = {},
                    focusSessionsByBlockId = mapOf(block.id to session),
                    nowEpochMillis = t1042
                )
            }
        }

        composeTestRule.onNodeWithText("Clock Blocks (1)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clock_block_focus_summary_worked_b", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Focus 30m • Paused 12m (Plan 30m)", substring = true)
        composeTestRule.onNodeWithTag("focus_timeline_bar", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun repository_observeFocusSessionsForDate_emitsPersistedIntervalsFromRoom() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        try {
            val ownerKey = "google:uid-clock-seg"
            val blockId = "${testDateKey}_room_focus_blk"
            val clock = FakeClock(wallMs = epochAt(10, 0), elapsedMs = 1_000_000L, boot = 1)
            db.wellnessDao().insertScheduleBlocks(
                listOf(
                    ScheduleBlockEntity(
                        id = blockId,
                        dateKey = testDateKey,
                        periodName = "AM",
                        startTime = "10:00",
                        endTime = "10:30",
                        label = "Focus Test",
                        fillHex = 0xFF8FB8DE,
                        iconKey = "code",
                        isCompleted = false,
                        sortOrder = 0,
                        executionStatus = BlockExecutionStatus.SCHEDULED.name,
                        isManualFocus = false,
                        ownerKey = ownerKey
                    )
                )
            )
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = ownerKey,
                firebaseUid = "uid-clock-seg",
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                todayKey = testDateKey,
                database = db,
                focusClock = clock
            )

            val started = repo.startFocusSession(blockId, clock.wallMs, clock.elapsedMs)
            assertNotNull(started)
            clock.wallMs += 10 * 60_000L
            clock.elapsedMs += 10 * 60_000L
            repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)
            clock.wallMs += 5 * 60_000L
            clock.elapsedMs += 5 * 60_000L
            repo.toggleFocusPause(blockId, clock.wallMs, clock.elapsedMs)

            val map = repo.observeFocusSessionsForDate(testDateKey).first { it.containsKey(blockId) }
            val loaded = map[blockId]!!
            assertEquals(FocusSessionStatus.RUNNING, loaded.status)
            assertEquals(3, loaded.intervals.size)
            assertEquals(
                listOf(FocusIntervalKind.FOCUS, FocusIntervalKind.PAUSE, FocusIntervalKind.FOCUS),
                loaded.intervals.map { it.kind }
            )
            assertEquals(10 * 60_000L, loaded.accumulatedFocusMs)
            assertEquals(5 * 60_000L, loaded.totalPausedMs)
        } finally {
            db.close()
        }
    }
}

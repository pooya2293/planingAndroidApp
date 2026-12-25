package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.ui.components.FocusModeScreen
import com.example.ui.components.computeFocusTimingMetrics
import com.example.ui.theme.SketchbookTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FocusModeProgressTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun epochOf(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0,
        zoneId: ZoneId = ZoneId.of("UTC")
    ): Long = ZonedDateTime.of(
        LocalDateTime.of(year, month, day, hour, minute, second),
        zoneId
    ).toInstant().toEpochMilli()

    private fun metricsAt(
        block: ScheduleBlock,
        nowMs: Long,
        scheduledDateKey: String? = block.dateKey,
        zoneId: ZoneId = ZoneId.of("UTC")
    ) = Instant.ofEpochMilli(nowMs).atZone(zoneId).let { zdt ->
        computeFocusTimingMetrics(
            block = block,
            nowHours24 = zdt.hour,
            nowMinutes = zdt.minute,
            nowSeconds = zdt.second,
            nowEpochMillis = nowMs,
            scheduledDateKey = scheduledDateKey,
            zoneId = zoneId
        )
    }

    @Test
    fun pastStartTime_immediatelyReportsElapsedPercentage_notZero() {
        val zone = ZoneId.of("UTC")
        val enteredAt = epochOf(2026, 12, 20, 10, 15, 0, zone)
        val block = ScheduleBlock(
            id = "2026-12-20_b1",
            period = ClockPeriod.AM,
            start = "10:00",
            end = "10:30",
            label = "Deep Work",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.CODE,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = enteredAt,
            focusElapsedMs = 0L,
            isFocusPaused = false,
            dateKey = "2026-12-20"
        )

        val m = metricsAt(block, enteredAt, zoneId = zone)
        assertEquals(1800, m.totalSeconds)
        assertEquals(900, m.elapsedSeconds)
        assertEquals(900, m.remainingSeconds)
        assertEquals(0.5f, m.progressFraction, 0.0001f)
        assertEquals(0.5f, m.remainingFraction, 0.0001f)
        assertEquals(50, m.percentInt)
    }

    @Test
    fun futureAndEndedActivities_clampProgressBetweenZeroAndHundred() {
        val zone = ZoneId.of("UTC")
        val block = ScheduleBlock(
            id = "2026-12-20_b2",
            period = ClockPeriod.AM,
            start = "10:00",
            end = "10:30",
            label = "Reading",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.BOOK,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            dateKey = "2026-12-20"
        )

        // Before start -> 0% elapsed, 100% ring remaining
        val before = metricsAt(block, epochOf(2026, 12, 20, 9, 45, 0, zone), zoneId = zone)
        assertEquals(0, before.elapsedSeconds)
        assertEquals(1800, before.remainingSeconds)
        assertEquals(0f, before.progressFraction, 0.0001f)
        assertEquals(1f, before.remainingFraction, 0.0001f)
        assertEquals(0, before.percentInt)

        // Exact start -> 0% elapsed, 100% ring remaining
        val atStart = metricsAt(block, epochOf(2026, 12, 20, 10, 0, 0, zone), zoneId = zone)
        assertEquals(0, atStart.elapsedSeconds)
        assertEquals(1f, atStart.remainingFraction, 0.0001f)
        assertEquals(0, atStart.percentInt)

        // Exact end -> 100% elapsed, 0% ring remaining
        val atEnd = metricsAt(block, epochOf(2026, 12, 20, 10, 30, 0, zone), zoneId = zone)
        assertEquals(1800, atEnd.elapsedSeconds)
        assertEquals(0, atEnd.remainingSeconds)
        assertEquals(1f, atEnd.progressFraction, 0.0001f)
        assertEquals(0f, atEnd.remainingFraction, 0.0001f)
        assertEquals(100, atEnd.percentInt)

        // After end -> capped at 100% elapsed, 0% ring remaining
        val afterEnd = metricsAt(block, epochOf(2026, 12, 20, 11, 0, 0, zone), zoneId = zone)
        assertEquals(1800, afterEnd.elapsedSeconds)
        assertEquals(0, afterEnd.remainingSeconds)
        assertEquals(1f, afterEnd.progressFraction, 0.0001f)
        assertEquals(0f, afterEnd.remainingFraction, 0.0001f)
        assertEquals(100, afterEnd.percentInt)
    }

    @Test
    fun crossesMidnight_andExplicitDateRollover_calculateAccurately() {
        val zone = ZoneId.of("Asia/Tehran")
        val overnight = ScheduleBlock(
            id = "2026-12-20_night",
            period = ClockPeriod.PM,
            start = "23:30",
            end = "00:30",
            label = "Night Study",
            fillHex = 0xFF8DA4D0L,
            icon = BlockIcon.BOOK,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = epochOf(2026, 12, 21, 0, 15, 0, zone),
            dateKey = "2026-12-20"
        )

        // Before start on Dec 20 -> 0% elapsed, 100% ring remaining
        val overnightBefore = metricsAt(overnight, epochOf(2026, 12, 20, 23, 15, 0, zone), scheduledDateKey = "2026-12-20", zoneId = zone)
        assertEquals(0, overnightBefore.percentInt)
        assertEquals(1f, overnightBefore.remainingFraction, 0.0001f)

        // 15m in before midnight -> 25% elapsed, 75% ring remaining
        val beforeMidnight = metricsAt(overnight, epochOf(2026, 12, 20, 23, 45, 0, zone), scheduledDateKey = "2026-12-20", zoneId = zone)
        assertEquals(3600, beforeMidnight.totalSeconds)
        assertEquals(900, beforeMidnight.elapsedSeconds)
        assertEquals(25, beforeMidnight.percentInt)
        assertEquals(0.75f, beforeMidnight.remainingFraction, 0.0001f)

        // At midnight -> 50% elapsed, 50% ring remaining
        val atMidnight = metricsAt(overnight, epochOf(2026, 12, 21, 0, 0, 0, zone), scheduledDateKey = "2026-12-21", zoneId = zone)
        assertEquals(1800, atMidnight.elapsedSeconds)
        assertEquals(50, atMidnight.percentInt)
        assertEquals(0.5f, atMidnight.remainingFraction, 0.0001f)

        // After midnight with rolled-over todayKey -> block.dateKey wins -> 75% elapsed, 25% ring remaining
        val afterMidnight = metricsAt(overnight, epochOf(2026, 12, 21, 0, 15, 0, zone), scheduledDateKey = "2026-12-21", zoneId = zone)
        assertEquals(2700, afterMidnight.elapsedSeconds)
        assertEquals(900, afterMidnight.remainingSeconds)
        assertEquals(75, afterMidnight.percentInt)
        assertEquals(0.25f, afterMidnight.remainingFraction, 0.0001f)

        // After midnight without explicit dateKey -> anchors to previous day -> 75%
        val noDate = overnight.copy(dateKey = null)
        assertEquals(75, metricsAt(noDate, epochOf(2026, 12, 21, 0, 15, 0, zone), scheduledDateKey = null, zoneId = zone).percentInt)

        // Ending at 00:00 and 24:00
        val endZero = overnight.copy(end = "00:00")
        assertEquals(50, metricsAt(endZero, epochOf(2026, 12, 20, 23, 45, 0, zone), zoneId = zone).percentInt)
        val end24 = overnight.copy(end = "24:00")
        assertEquals(50, metricsAt(end24, epochOf(2026, 12, 20, 23, 45, 0, zone), zoneId = zone).percentInt)

        // Zero-length block (10:00–10:00) must not become 24 hours
        val zeroLen = overnight.copy(start = "10:00", end = "10:00")
        val zeroBefore = metricsAt(zeroLen, epochOf(2026, 12, 20, 9, 59, 0, zone), zoneId = zone)
        assertEquals(0, zeroBefore.percentInt)
        assertEquals(1f, zeroBefore.remainingFraction, 0.0001f)
        val zeroAt = metricsAt(zeroLen, epochOf(2026, 12, 20, 10, 0, 0, zone), zoneId = zone)
        assertEquals(100, zeroAt.percentInt)
        assertEquals(0f, zeroAt.remainingFraction, 0.0001f)
    }

    @Test
    fun dstTransitionsAndManualFocus_behaveCorrectly() {
        val ny = ZoneId.of("America/New_York")
        // Spring forward on 2026-03-08: 02:00 EST jumps to 03:00 EDT, so 01:30–03:30 is 1 real hour
        val dstBlock = ScheduleBlock(
            id = "2026-03-08_dst",
            period = ClockPeriod.AM,
            start = "01:30",
            end = "03:30",
            label = "Night Watch",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.CODE,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            dateKey = "2026-03-08"
        )
        val mSpring = metricsAt(dstBlock, epochOf(2026, 3, 8, 3, 15, 0, ny), zoneId = ny)
        assertEquals(3600, mSpring.totalSeconds)
        assertEquals(2700, mSpring.elapsedSeconds)
        assertEquals(75, mSpring.percentInt)
        assertEquals(0.25f, mSpring.remainingFraction, 0.0001f)

        // Fall back on 2026-11-01: 01:00–02:00 occurs twice, so 00:30–02:30 is 3 real hours
        val fallBlock = dstBlock.copy(id = "2026-11-01_dst", start = "00:30", end = "02:30", dateKey = "2026-11-01")
        val mFall = metricsAt(fallBlock, epochOf(2026, 11, 1, 2, 30, 0, ny), zoneId = ny)
        assertEquals(10_800, mFall.totalSeconds)
        assertEquals(100, mFall.percentInt)
        assertEquals(0f, mFall.remainingFraction, 0.0001f)

        // Ad-hoc manual focus session remains anchored to tap timestamp (ring starts full at 100% remaining)
        val manualStartMs = epochOf(2026, 12, 20, 10, 15, 40, ZoneId.of("UTC"))
        val manual = ScheduleBlock(
            id = "2026-12-20_manual",
            period = ClockPeriod.AM,
            start = "10:15",
            end = "10:16",
            label = "Quick Reset",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.COFFEE,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = manualStartMs,
            isManualFocus = true,
            dateKey = "2026-12-20"
        )
        val manualStart = metricsAt(manual, manualStartMs, zoneId = ZoneId.of("UTC"))
        assertEquals(0, manualStart.percentInt)
        assertEquals(1f, manualStart.remainingFraction, 0.0001f)
        val manualMid = metricsAt(manual, manualStartMs + 30_000L, zoneId = ZoneId.of("UTC"))
        assertEquals(50, manualMid.percentInt)
        assertEquals(0.5f, manualMid.remainingFraction, 0.0001f)
        val manualEnd = metricsAt(manual, manualStartMs + 60_000L, zoneId = ZoneId.of("UTC"))
        assertEquals(100, manualEnd.percentInt)
        assertEquals(0f, manualEnd.remainingFraction, 0.0001f)
    }

    @Test
    fun composeFocusModeScreen_opensAtFiftyPercent_andUpdatesInRealTime() {
        val zone = ZoneId.of("UTC")
        val block = ScheduleBlock(
            id = "2026-12-20_focus",
            period = ClockPeriod.AM,
            start = "10:00",
            end = "10:30",
            label = "Writing",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.BOOK,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = epochOf(2026, 12, 20, 10, 15, 0, zone),
            dateKey = "2026-12-20"
        )
        var currentNowMs by mutableLongStateOf(epochOf(2026, 12, 20, 10, 15, 0, zone))

        composeTestRule.setContent {
            val zdt = Instant.ofEpochMilli(currentNowMs).atZone(zone)
            SketchbookTheme {
                FocusModeScreen(
                    block = block,
                    nowHours24 = zdt.hour,
                    nowMinutes = zdt.minute,
                    nowSeconds = zdt.second,
                    nowMins24 = zdt.hour * 60 + zdt.minute,
                    nowEpochMillis = currentNowMs,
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
                    scheduledDateKey = "2026-12-20",
                    zoneId = zone
                )
            }
        }

        // Immediately opens at 50% elapsed / 50% countdown ring remaining (00:15:00 remaining)
        composeTestRule.onNodeWithText("50%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 0.5f, range = 0f..1f))
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:15:00")
        composeTestRule.onNodeWithText("-15:00").assertIsDisplayed()

        // 10:12 on a 10:00–10:30 block displays 00:18:00 remaining (60% ring) and ticks every second
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 12, 0, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 0.6f, range = 0f..1f))
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:18:00")

        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 12, 1, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 1079f / 1800f, range = 0f..1f))
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:17:59")

        // Advances in real time to 75% elapsed / 25% ring remaining (00:07:30 remaining)
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 22, 30, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("75%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 0.25f, range = 0f..1f))
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:07:30")

        // Before start clamps to 0% elapsed / 100% full countdown ring with full scheduled duration remaining
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 9, 55, 0, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("0%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 1f, range = 0f..1f))
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:30:00")

        // At exact end time displays 00:00:00 and empty (0%) countdown ring
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 30, 0, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("100%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 0f, range = 0f..1f))
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:00:00")

        // Past end clamps to 100% elapsed, 0% ring remaining, and 00:00:00 (never negative)
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 45, 0, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("100%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 0f, range = 0f..1f))
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:00:00")
    }

    @Test
    fun goalTreePlaySession_startsAtZeroEvenMidMinute_andMultipleSessionsStayIsolated() {
        val zone = ZoneId.of("UTC")
        // User taps Play on Activity A at 13:42:40 -> block startTime is minute-truncated to "13:42"
        val startMsA = epochOf(2026, 12, 22, 13, 42, 40, zone)
        val blockA = ScheduleBlock(
            id = "2026-12-22_goal-sched-play-aaa111",
            period = ClockPeriod.PM,
            start = "13:42",
            end = "14:12",
            label = "Practice Scales",
            fillHex = 0xFFE5BC63L,
            icon = BlockIcon.MUSIC,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = startMsA,
            focusElapsedMs = 0L,
            isFocusPaused = false,
            isManualFocus = false,
            goalId = "goal-1",
            activityId = "act-1",
            scheduledActivityId = "sa-1",
            dateKey = "2026-12-22"
        )

        // Immediately at 13:42:40 -> MUST start at 00:00 elapsed, full 30:00 remaining, 100% ring (NOT 00:40!)
        val openA = metricsAt(blockA, startMsA, zoneId = zone)
        assertEquals(0, openA.elapsedSeconds)
        assertEquals(1800, openA.remainingSeconds)
        assertEquals(0, openA.percentInt)
        assertEquals(0f, openA.progressFraction, 0.0001f)
        assertEquals(1f, openA.remainingFraction, 0.0001f)

        // 1 second later at 13:42:41 -> 00:01 elapsed, 29:59 remaining
        val tickA = metricsAt(blockA, startMsA + 1_000L, zoneId = zone)
        assertEquals(1, tickA.elapsedSeconds)
        assertEquals(1799, tickA.remainingSeconds)

        // Pause after 60s, wait 5 min, resume -> stays at 60s elapsed without jumping to scheduled start
        val pausedA = blockA.copy(
            isFocusPaused = true,
            focusStartedAtEpochMillis = null,
            focusElapsedMs = 60_000L
        )
        val whilePaused = metricsAt(pausedA, startMsA + 360_000L, zoneId = zone)
        assertEquals(60, whilePaused.elapsedSeconds)
        assertEquals(1740, whilePaused.remainingSeconds)

        val resumedAt = startMsA + 360_000L
        val resumedA = pausedA.copy(
            isFocusPaused = false,
            focusStartedAtEpochMillis = resumedAt
        )
        val rightAfterResume = metricsAt(resumedA, resumedAt, zoneId = zone)
        assertEquals(60, rightAfterResume.elapsedSeconds)
        assertEquals(1740, rightAfterResume.remainingSeconds)

        // Start a second different Activity B at 13:50:55 -> MUST start cleanly at 00:00 elapsed, 100% ring
        val startMsB = epochOf(2026, 12, 22, 13, 50, 55, zone)
        val blockB = ScheduleBlock(
            id = "2026-12-22_goal-sched-play-bbb222",
            period = ClockPeriod.PM,
            start = "13:50",
            end = "14:10",
            label = "Read Chapter 4",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.BOOK,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = startMsB,
            focusElapsedMs = 0L,
            isFocusPaused = false,
            isManualFocus = false,
            goalId = "goal-2",
            activityId = "act-2",
            scheduledActivityId = "sa-2",
            dateKey = "2026-12-22"
        )
        val openB = metricsAt(blockB, startMsB, zoneId = zone)
        assertEquals(0, openB.elapsedSeconds)
        assertEquals(1200, openB.remainingSeconds)
        assertEquals(0, openB.percentInt)
        assertEquals(1f, openB.remainingFraction, 0.0001f)

        // Verify Compose screen displays 00:20:00 remaining, 00:00 elapsed, 0%, and full ring on Activity B
        var activeBlock = blockA
        var currentNowMs by mutableLongStateOf(startMsA)
        val triggerSwitch = androidx.compose.runtime.mutableStateOf(false)
        composeTestRule.setContent {
            val shown = if (triggerSwitch.value) blockB else activeBlock
            val zdt = Instant.ofEpochMilli(currentNowMs).atZone(zone)
            SketchbookTheme {
                FocusModeScreen(
                    block = shown,
                    nowHours24 = zdt.hour,
                    nowMinutes = zdt.minute,
                    nowSeconds = zdt.second,
                    nowMins24 = zdt.hour * 60 + zdt.minute,
                    nowEpochMillis = currentNowMs,
                    amBlocks = emptyList(),
                    pmBlocks = listOf(shown),
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    sleepBoundaryMins24 = 22 * 60 + 30,
                    activeAmbientSound = null,
                    onTogglePause = {},
                    onStopFinish = {},
                    onSelectAmbientSound = {},
                    onMinimize = {},
                    scheduledDateKey = "2026-12-22",
                    zoneId = zone
                )
            }
        }
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:30:00")
        composeTestRule.onNodeWithText("00:00").assertIsDisplayed()
        composeTestRule.onNodeWithText("0%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 1f, range = 0f..1f))

        composeTestRule.runOnIdle {
            triggerSwitch.value = true
            currentNowMs = startMsB
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:20:00")
        composeTestRule.onNodeWithText("00:00").assertIsDisplayed()
        composeTestRule.onNodeWithText("0%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_clock_ring")
            .assertRangeInfoEquals(ProgressBarRangeInfo(current = 1f, range = 0f..1f))
    }

    @Test
    fun scheduledNonPlayGoalActivity_stillPreservesPastStartProgress() {
        val zone = ZoneId.of("UTC")
        // Scheduled in advance (no "play" marker) for 10:00–10:30, opened late at 10:15 -> 50%
        val scheduled = ScheduleBlock(
            id = "2026-12-22_goal-sched-ccc333",
            period = ClockPeriod.AM,
            start = "10:00",
            end = "10:30",
            label = "Planned Review",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.BOOK,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = epochOf(2026, 12, 22, 10, 15, 0, zone),
            dateKey = "2026-12-22"
        )
        val m = metricsAt(scheduled, epochOf(2026, 12, 22, 10, 15, 0, zone), zoneId = zone)
        assertEquals(900, m.elapsedSeconds)
        assertEquals(900, m.remainingSeconds)
        assertEquals(50, m.percentInt)
        assertEquals(0.5f, m.remainingFraction, 0.0001f)
    }
}

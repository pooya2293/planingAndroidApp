package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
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

        // Before start -> 0%
        val before = metricsAt(block, epochOf(2026, 12, 20, 9, 45, 0, zone), zoneId = zone)
        assertEquals(0, before.elapsedSeconds)
        assertEquals(1800, before.remainingSeconds)
        assertEquals(0f, before.progressFraction, 0.0001f)
        assertEquals(0, before.percentInt)

        // Exact start -> 0%
        val atStart = metricsAt(block, epochOf(2026, 12, 20, 10, 0, 0, zone), zoneId = zone)
        assertEquals(0, atStart.elapsedSeconds)
        assertEquals(0, atStart.percentInt)

        // Exact end -> 100%
        val atEnd = metricsAt(block, epochOf(2026, 12, 20, 10, 30, 0, zone), zoneId = zone)
        assertEquals(1800, atEnd.elapsedSeconds)
        assertEquals(0, atEnd.remainingSeconds)
        assertEquals(1f, atEnd.progressFraction, 0.0001f)
        assertEquals(100, atEnd.percentInt)

        // After end -> capped at 100%
        val afterEnd = metricsAt(block, epochOf(2026, 12, 20, 11, 0, 0, zone), zoneId = zone)
        assertEquals(1800, afterEnd.elapsedSeconds)
        assertEquals(0, afterEnd.remainingSeconds)
        assertEquals(1f, afterEnd.progressFraction, 0.0001f)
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

        // Before start on Dec 20 -> 0%
        assertEquals(0, metricsAt(overnight, epochOf(2026, 12, 20, 23, 15, 0, zone), scheduledDateKey = "2026-12-20", zoneId = zone).percentInt)

        // 15m in before midnight -> 25%
        val beforeMidnight = metricsAt(overnight, epochOf(2026, 12, 20, 23, 45, 0, zone), scheduledDateKey = "2026-12-20", zoneId = zone)
        assertEquals(3600, beforeMidnight.totalSeconds)
        assertEquals(900, beforeMidnight.elapsedSeconds)
        assertEquals(25, beforeMidnight.percentInt)

        // At midnight -> 50%
        val atMidnight = metricsAt(overnight, epochOf(2026, 12, 21, 0, 0, 0, zone), scheduledDateKey = "2026-12-21", zoneId = zone)
        assertEquals(1800, atMidnight.elapsedSeconds)
        assertEquals(50, atMidnight.percentInt)

        // After midnight with rolled-over todayKey -> block.dateKey wins -> 75%
        val afterMidnight = metricsAt(overnight, epochOf(2026, 12, 21, 0, 15, 0, zone), scheduledDateKey = "2026-12-21", zoneId = zone)
        assertEquals(2700, afterMidnight.elapsedSeconds)
        assertEquals(900, afterMidnight.remainingSeconds)
        assertEquals(75, afterMidnight.percentInt)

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
        assertEquals(0, metricsAt(zeroLen, epochOf(2026, 12, 20, 9, 59, 0, zone), zoneId = zone).percentInt)
        assertEquals(100, metricsAt(zeroLen, epochOf(2026, 12, 20, 10, 0, 0, zone), zoneId = zone).percentInt)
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

        // Fall back on 2026-11-01: 01:00–02:00 occurs twice, so 00:30–02:30 is 3 real hours
        val fallBlock = dstBlock.copy(id = "2026-11-01_dst", start = "00:30", end = "02:30", dateKey = "2026-11-01")
        val mFall = metricsAt(fallBlock, epochOf(2026, 11, 1, 2, 30, 0, ny), zoneId = ny)
        assertEquals(10_800, mFall.totalSeconds)
        assertEquals(100, mFall.percentInt)

        // Ad-hoc manual focus session remains anchored to tap timestamp (starts at 0%)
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
        assertEquals(0, metricsAt(manual, manualStartMs, zoneId = ZoneId.of("UTC")).percentInt)
        assertEquals(50, metricsAt(manual, manualStartMs + 30_000L, zoneId = ZoneId.of("UTC")).percentInt)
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

        // Immediately opens at 50% (00:15:00 remaining, -15:00 remaining)
        composeTestRule.onNodeWithText("50%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:15:00")
        composeTestRule.onNodeWithText("-15:00").assertIsDisplayed()

        // 10:12 on a 10:00–10:30 block displays 00:18:00 remaining and ticks every second
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 12, 0, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:18:00")

        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 12, 1, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:17:59")

        // Advances in real time to 75% (00:07:30 remaining)
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 22, 30, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("75%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:07:30")

        // Before start clamps to 0% with full scheduled duration remaining
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 9, 55, 0, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("0%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:30:00")

        // At exact end time displays 00:00:00
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 30, 0, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("100%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:00:00")

        // Past end clamps to 100% and 00:00:00 (never negative)
        composeTestRule.runOnIdle { currentNowMs = epochOf(2026, 12, 20, 10, 45, 0, zone) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("100%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:00:00")
    }
}

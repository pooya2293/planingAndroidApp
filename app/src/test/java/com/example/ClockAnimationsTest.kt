package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.ScheduleImpact
import com.example.ui.components.AnalogScheduleClockFace
import com.example.ui.components.DisplayWedge
import com.example.ui.components.ExpandedClockOverlay
import com.example.ui.components.HeroCoinClockSection
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.components.computeInstagramWaveArc
import com.example.ui.components.computeTickingSecondPosition
import com.example.ui.components.computeWedgeCompletionFraction
import com.example.ui.components.instagramSpeedCurve
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ClockAnimationsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun block(
        id: String,
        period: ClockPeriod,
        start: String,
        end: String,
        label: String,
        icon: BlockIcon = BlockIcon.BOOK
    ) = ScheduleBlock(
        id = id,
        period = period,
        start = start,
        end = end,
        label = label,
        fillHex = 0xFF8DA4D0,
        icon = icon
    )

    @Test
    fun wedgeCompletionFraction_transitionsAcrossBeforePassingAndPassed() {
        val wedge = DisplayWedge(
            block = block("b1", ClockPeriod.AM, "09:00", "10:00", "Study"),
            displayStartMins = 9 * 60,
            displayEndMins = 10 * 60,
            isFuture = false,
            isActive = true,
            isCompleted = false
        )

        // Before hour hand reaches 09:00
        assertEquals(
            0f,
            computeWedgeCompletionFraction(wedge, ClockPeriod.AM, nowHours24 = 8, handMins24Float = 8 * 60 + 59.5f),
            0.0001f
        )

        // Midpoint at 09:30:00
        assertEquals(
            0.5f,
            computeWedgeCompletionFraction(wedge, ClockPeriod.AM, nowHours24 = 9, handMins24Float = 9 * 60 + 30f),
            0.0001f
        )

        // Smooth fractional progression with seconds (09:15:30 -> 15.5 / 60)
        assertEquals(
            15.5f / 60f,
            computeWedgeCompletionFraction(wedge, ClockPeriod.AM, nowHours24 = 9, handMins24Float = 9 * 60 + 15.5f),
            0.0001f
        )

        // Completely passed at 10:00+
        assertEquals(
            1f,
            computeWedgeCompletionFraction(wedge, ClockPeriod.AM, nowHours24 = 10, handMins24Float = 10 * 60f),
            0.0001f
        )
        assertEquals(
            1f,
            computeWedgeCompletionFraction(wedge, ClockPeriod.AM, nowHours24 = 11, handMins24Float = 11 * 60f),
            0.0001f
        )
    }

    @Test
    fun wedgeCompletionFraction_respectsRollingNightAndFlippedFaces() {
        val afterMidnightWedge = DisplayWedge(
            block = block("night", ClockPeriod.AM, "00:30", "05:30", "Sleep", BlockIcon.SLEEP),
            displayStartMins = 30,
            displayEndMins = 330,
            isFuture = true,
            isActive = false,
            isCompleted = false
        )
        // At 10:00 AM (morning split), PM night face (18-24 / 00-06) wedges are upcoming -> 0f
        assertEquals(
            0f,
            computeWedgeCompletionFraction(afterMidnightWedge, ClockPeriod.PM, nowHours24 = 10, handMins24Float = 10 * 60f),
            0.0001f
        )

        // At 21:00 (full PM mode), flipped AM face (00-12) wedges have already passed -> 1f
        val morningWedge = DisplayWedge(
            block = block("morn", ClockPeriod.AM, "08:00", "09:00", "Walk"),
            displayStartMins = 480,
            displayEndMins = 540,
            isFuture = false,
            isActive = false,
            isCompleted = true
        )
        assertEquals(
            1f,
            computeWedgeCompletionFraction(morningWedge, ClockPeriod.AM, nowHours24 = 21, handMins24Float = 21 * 60f),
            0.0001f
        )

        // At 10:00 AM viewing flipped PM night face -> evening wedges stay 0f
        val eveningWedge = DisplayWedge(
            block = block("pm_ev", ClockPeriod.PM, "19:00", "20:00", "Read", BlockIcon.BOOK),
            displayStartMins = 19 * 60,
            displayEndMins = 20 * 60,
            isFuture = true,
            isActive = false,
            isCompleted = false
        )
        assertEquals(
            0f,
            computeWedgeCompletionFraction(eveningWedge, ClockPeriod.PM, nowHours24 = 10, handMins24Float = 10 * 60f),
            0.0001f
        )

        // At 14:30 viewing primary PM face (12-24) -> 14:00-15:00 block is 0.5f complete
        val afternoonWedge = DisplayWedge(
            block = block("pm1", ClockPeriod.PM, "14:00", "15:00", "Code", BlockIcon.CODE),
            displayStartMins = 14 * 60,
            displayEndMins = 15 * 60,
            isFuture = false,
            isActive = true,
            isCompleted = false
        )
        assertEquals(
            0.5f,
            computeWedgeCompletionFraction(afternoonWedge, ClockPeriod.PM, nowHours24 = 14, handMins24Float = 14 * 60 + 30f, nowMinutes = 30),
            0.0001f
        )

        // Before 06:00 AM (e.g. 03:00), PM face (12-24 of the new day) is future -> 0f
        assertEquals(
            0f,
            computeWedgeCompletionFraction(afternoonWedge, ClockPeriod.PM, nowHours24 = 3, handMins24Float = 3 * 60f),
            0.0001f
        )
    }

    @Test
    fun instagramWaveArc_accelerates12To6AndDecelerates6To12InContinuousLoop() {
        // Half-revolution midpoint hits 6 o'clock (u = 0.5 -> 0.5 progress)
        assertEquals(0.5f, instagramSpeedCurve(0.5f), 0.0001f)
        assertEquals(0f, instagramSpeedCurve(0f), 0.0001f)
        assertEquals(1f, instagramSpeedCurve(1f), 0.0001f)

        // Measure angular velocity in 12 -> 6 (u in 0..0.5): slow -> fast
        val delta = 0.01f
        val vEarly = instagramSpeedCurve(0.05f + delta) - instagramSpeedCurve(0.05f)
        val vQuarter = instagramSpeedCurve(0.25f + delta) - instagramSpeedCurve(0.25f)
        val vNearSix = instagramSpeedCurve(0.45f + delta) - instagramSpeedCurve(0.45f)
        assertTrue(vNearSix > vQuarter && vQuarter > vEarly)

        // Measure angular velocity in 6 -> 12 (u in 0.5..1.0): fast -> slow
        val vAfterSix = instagramSpeedCurve(0.54f + delta) - instagramSpeedCurve(0.54f)
        val vThreeQuarters = instagramSpeedCurve(0.75f + delta) - instagramSpeedCurve(0.75f)
        val vNearTwelve = instagramSpeedCurve(0.94f + delta) - instagramSpeedCurve(0.94f)
        assertTrue(vAfterSix > vThreeQuarters && vThreeQuarters > vNearTwelve)

        // Phase [0f, 0.5f): clockwise fill from 12 o'clock (0f) to 360f
        val fillStart = computeInstagramWaveArc(0f)
        assertTrue(fillStart.isFillPhase)
        assertEquals(0f, fillStart.startDegClockwiseFrom12, 0.0001f)
        assertEquals(0f, fillStart.sweepDeg, 0.0001f)

        val fillMid = computeInstagramWaveArc(0.25f) // at 6 o'clock
        assertTrue(fillMid.isFillPhase)
        assertEquals(0f, fillMid.startDegClockwiseFrom12, 0.0001f)
        assertEquals(180f, fillMid.sweepDeg, 0.1f)

        val fillAlmostFull = computeInstagramWaveArc(0.499f)
        assertTrue(fillAlmostFull.isFillPhase)
        assertTrue(fillAlmostFull.sweepDeg > 358f)

        // Phase [0.5f, 1.0f): solid returns clockwise back to dashed
        val returnStart = computeInstagramWaveArc(0.5f)
        assertFalse(returnStart.isFillPhase)
        assertEquals(0f, returnStart.startDegClockwiseFrom12, 0.0001f)
        assertEquals(360f, returnStart.sweepDeg, 0.0001f)

        val returnMid = computeInstagramWaveArc(0.75f) // half solid remains from 6 -> 12 o'clock
        assertFalse(returnMid.isFillPhase)
        assertEquals(180f, returnMid.startDegClockwiseFrom12, 0.1f)
        assertEquals(180f, returnMid.sweepDeg, 0.1f)

        val returnAlmostDone = computeInstagramWaveArc(0.999f)
        assertFalse(returnAlmostDone.isFillPhase)
        assertTrue(returnAlmostDone.sweepDeg < 2f)
    }

    @Test
    fun tickingSecondPosition_movesInDiscreteOneSecondIncrements() {
        // After the crisp 130ms mechanical tick settles, hand rests stationary at the integer second
        assertEquals(12f, computeTickingSecondPosition(12, 150_000_000), 0.0001f)
        assertEquals(12f, computeTickingSecondPosition(12, 500_000_000), 0.0001f)
        assertEquals(12f, computeTickingSecondPosition(12, 999_000_000), 0.0001f)

        // At start of second rollover (0ms), starts cleanly from previous integer second (including 59 -> 0)
        assertEquals(11f, computeTickingSecondPosition(12, 0), 0.0001f)
        assertEquals(-1f, computeTickingSecondPosition(0, 0), 0.0001f)

        // Mid-tick moves quickly from previous second toward target second
        val midTick = computeTickingSecondPosition(12, 65_000_000)
        assertTrue(midTick > 11.4f && midTick <= 12.05f)
    }

    @Test
    fun analogClockFace_rendersMixedBeforePassingPassedAndMultipleShortCallouts() {
        // Short (< 24 deg, i.e., < 48 mins) + Long (>= 24 deg) blocks
        val shortDone = block("s1", ClockPeriod.AM, "08:00", "08:25", "Espresso", BlockIcon.COFFEE)
        val shortActive = block("s2", ClockPeriod.AM, "09:15", "09:45", "Standup", BlockIcon.BOOK)
        val shortActiveOverlap = block("s3", ClockPeriod.AM, "09:30", "09:50", "Notes", BlockIcon.CODE)
        val longActive = block("l1", ClockPeriod.AM, "08:30", "11:00", "Deep Focus", BlockIcon.CODE)
        val shortFuture = block("s4", ClockPeriod.AM, "11:10", "11:30", "Stretch", BlockIcon.DUMBBELL)

        val config = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 9,
            nowMins24 = 9 * 60 + 35,
            amBlocks = listOf(shortDone, shortActive, shortActiveOverlap, longActive, shortFuture),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList()
        )

        composeTestRule.setContent {
            SketchbookTheme {
                AnalogScheduleClockFace(
                    displayConfig = config,
                    nowHours24 = 9,
                    nowMinutes = 35,
                    nowMins24 = 9 * 60 + 35,
                    selectedBlockId = "s2",
                    highlightedWeatherIdx = null,
                    nowSecondsOverride = 18.08f,
                    wavePhaseOverride = 0.25f,
                    onTapWeatherHalo = {},
                    onTapEmptyFace = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    modifier = androidx.compose.ui.Modifier
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun heroCoinClockAndExpandedOverlay_renderLiveTickingAndWaveAnimationsWithoutError() {
        val amBlocks = listOf(
            block("a1", ClockPeriod.AM, "07:00", "07:20", "Coffee", BlockIcon.COFFEE),
            block("a2", ClockPeriod.AM, "09:00", "09:30", "Daily Sync", BlockIcon.CODE),
            block("a3", ClockPeriod.AM, "10:00", "11:30", "Build", BlockIcon.CODE)
        )
        val pmBlocks = listOf(
            block("p1", ClockPeriod.PM, "18:30", "19:00", "Walk", BlockIcon.DUMBBELL),
            block("p2", ClockPeriod.PM, "22:45", "24:00", "Sleep", BlockIcon.SLEEP)
        )

        composeTestRule.setContent {
            SketchbookTheme {
                HeroCoinClockSection(
                    isPmSide = false,
                    nowHours24 = 9,
                    nowMinutes = 15,
                    nowMins24 = 9 * 60 + 15,
                    amBlocks = amBlocks,
                    pmBlocks = pmBlocks,
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedBlock = null,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 22 * 60 + 45,
                    sleepBoundaryMins24 = 22 * 60 + 45,
                    nowSecondsOverride = null,
                    onToggleCoinFlip = {},
                    onOpenExpanded = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    onAdjustDuration = {},
                    onResetPreview = {},
                    onDoneEditing = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analog_clock_am").assertIsDisplayed()
    }

    @Test
    fun expandedClockOverlay_rendersDuringActiveShortActivityWithWavePhase() {
        val amBlocks = listOf(
            block("short_active", ClockPeriod.AM, "09:10", "09:35", "Quick Stretch", BlockIcon.DUMBBELL)
        )
        composeTestRule.setContent {
            SketchbookTheme {
                ExpandedClockOverlay(
                    locationName = "Tehran, IR",
                    expandedPeriod = ClockPeriod.AM,
                    nowHours24 = 9,
                    nowMinutes = 20,
                    nowMins24 = 9 * 60 + 20,
                    amBlocks = amBlocks,
                    pmBlocks = emptyList(),
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedWeatherIndex = null,
                    selectedBlock = null,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 23 * 60,
                    sleepBoundaryMins24 = 23 * 60,
                    nowSecondsOverride = 42.02f,
                    onTogglePeriod = {},
                    onSelectWeatherSlot = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    onAdjustDuration = {},
                    onResetPreview = {},
                    onDoneEditing = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("close_expanded_clock").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clock_hands_overlay").assertIsDisplayed()
    }

    @Test
    fun homeDashboardClock_hidesHandsOnPastDay_andRestoresWhenReturningToToday() {
        var isToday by mutableStateOf(true)
        var selectedDateKey by mutableStateOf("2026-12-19")
        val amBlocks = listOf(
            block("a1", ClockPeriod.AM, "08:00", "09:30", "Focus", BlockIcon.CODE)
        )

        composeTestRule.setContent {
            SketchbookTheme {
                HomeDashboardScreen(
                    uiState = WellnessUiState(
                        todayKey = "2026-12-19",
                        selectedDateKey = selectedDateKey,
                        isSelectedDateToday = isToday,
                        nowHours24 = 9,
                        nowMinutes = 15,
                        nowSeconds = 0,
                        nowMins24 = 9 * 60 + 15,
                        isPmCoinSide = false,
                        amBlocks = amBlocks,
                        pmBlocks = emptyList()
                    ),
                    onOpenProfile = {},
                    onToggleCoinFlip = {},
                    onOpenExpandedClock = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    onAdjustDuration = {},
                    onResetPreview = {},
                    onDoneEditing = {},
                    onUpdateCalories = {},
                    onUpdateProtein = {},
                    onAddQuickMeal = { _, _ -> },
                    onUpdateWater = {},
                    onUpdateCaffeine = {},
                    onUpdateCigarettes = {},
                    onUpdateExtraHabit = { _, _ -> },
                    onQuickLog = {},
                    onSaveQuickLogs = {},
                    onToggleActivityCompleted = {},
                    onAddCustomActivity = { _, _, _, _, _ -> },
                    onUpdateActivity = { _, _, _, _, _, _ -> },
                    onDeleteActivity = {},
                    onAddClockBlock = { _, _, _, _, _, _ -> },
                    onUpdateScheduleBlock = { _, _, _, _, _, _ -> },
                    onReorderScheduleBlocks = { _, _ -> },
                    onDeleteScheduleBlock = {},
                    onUpdateGoalPercent = { _, _ -> }
                )
            }
        }

        // Current day displays active clock hands
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clock_hands_overlay").assertIsDisplayed()

        // Navigate to previous day -> clock hands must disappear completely
        composeTestRule.runOnIdle {
            selectedDateKey = "2026-12-18"
            isToday = false
        }
        composeTestRule.waitForIdle()
        assertEquals(0, composeTestRule.onAllNodesWithTag("clock_hands_overlay").fetchSemanticsNodes().size)

        // Return to current day -> clock hands reappear
        composeTestRule.runOnIdle {
            selectedDateKey = "2026-12-19"
            isToday = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clock_hands_overlay").assertIsDisplayed()
    }

    @Test
    fun expandedClockOverlay_hidesHandsOnPastDay() {
        composeTestRule.setContent {
            SketchbookTheme {
                ExpandedClockOverlay(
                    locationName = "Tehran, IR",
                    expandedPeriod = ClockPeriod.AM,
                    nowHours24 = 9,
                    nowMinutes = 20,
                    nowMins24 = 9 * 60 + 20,
                    amBlocks = listOf(block("a1", ClockPeriod.AM, "09:10", "09:35", "Read", BlockIcon.BOOK)),
                    pmBlocks = emptyList(),
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedWeatherIndex = null,
                    selectedBlock = null,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 23 * 60,
                    nowSecondsOverride = 12f,
                    isCurrentDay = false,
                    onTogglePeriod = {},
                    onSelectWeatherSlot = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    onAdjustDuration = {},
                    onResetPreview = {},
                    onDoneEditing = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("close_expanded_clock").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("clock_hands_overlay").fetchSemanticsNodes().size)
    }
}

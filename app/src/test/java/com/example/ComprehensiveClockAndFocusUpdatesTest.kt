package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AuthSessionEntity
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DateCountSummaryTuple
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalEntity
import com.example.data.local.LegacyMigrationStateEntity
import com.example.data.local.LocalAccountEntity
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDao
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.ScheduleImpact
import com.example.data.model.WeatherCondition
import com.example.data.model.WeatherSlot
import com.example.data.model.formatDurationShort
import com.example.data.repository.DragConflictResolver
import com.example.data.repository.MIN_DRAG_BLOCK_MINS
import com.example.data.repository.PendingDropConflict
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.icons.CachedSvgRecord
import com.example.icons.IconRemoteDataSource
import com.example.icons.IconSearchRepository
import com.example.ui.components.AnalogScheduleClockFace
import com.example.ui.components.ExpandedClockOverlay
import com.example.ui.components.FocusModeScreen
import com.example.ui.components.HeroCoinClockSection
import com.example.ui.components.ManualFocusDialog
import com.example.ui.components.SelectedActivityBar
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.components.doesWedgeIconFitInside
import com.example.ui.components.resolveClockFacePeriodForBlock
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
@OptIn(ExperimentalCoroutinesApi::class)
class ComprehensiveClockAndFocusUpdatesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val offlineIconRepo = IconSearchRepository(
        remoteDataSource = object : IconRemoteDataSource {
            override suspend fun search(keyword: String, limit: Int): List<String> = emptyList()
            override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> = emptyMap()
        }
    )

    private fun block(
        id: String,
        period: ClockPeriod,
        start: String,
        end: String,
        label: String,
        icon: BlockIcon = BlockIcon.CODE,
        status: BlockExecutionStatus = BlockExecutionStatus.SCHEDULED
    ) = ScheduleBlock(
        id = id,
        period = period,
        start = start,
        end = end,
        label = label,
        fillHex = 0xFF8ABCE2L,
        icon = icon,
        executionStatus = status
    )

    // ---- TASK 1: Minimum 1-Minute Block Duration ----

    @Test
    fun minimumDurationOneMinute_supportedInConflictResolverAndSplitting() {
        assertEquals(1, MIN_DRAG_BLOCK_MINS)
        assertEquals("1m", formatDurationShort(1))

        val oneMin = block("b1m", ClockPeriod.PM, "12:00", "12:01", "Micro Check")
        val dragRes = DragConflictResolver.applyFreeDragPosition(
            baseList = listOf(oneMin),
            editedId = "b1m",
            newStartM = 13 * 60 + 42,
            minBound = 720,
            maxBound = 1440
        )
        val moved = dragRes.previewBlocks.first()
        assertEquals("13:42", moved.start)
        assertEquals("13:43", moved.end)
        assertEquals(1, moved.durationMins)

        val threeMin = block("b3m", ClockPeriod.PM, "14:00", "14:03", "Stretch")
        val split = DragConflictResolver.resolveDropWithSplit(
            baseBlocks = listOf(oneMin, threeMin),
            conflict = PendingDropConflict(
                period = ClockPeriod.PM,
                draggedBlock = oneMin,
                targetStartMins = 14 * 60 + 1,
                targetEndMins = 14 * 60 + 2,
                overlappedBlocks = listOf(threeMin)
            ),
            minBound = 720,
            maxBound = 1440
        )
        assertEquals(3, split.size)
        assertEquals("14:00" to "14:01", split[0].start to split[0].end)
        assertEquals("14:01" to "14:02", split[1].start to split[1].end)
        assertEquals("14:02" to "14:03", split[2].start to split[2].end)
    }

    @Test
    fun minimumDurationOneMinute_supportedEndToEndInViewModelAndManualFocus() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val dao = InMemoryUpdateTestDao()
            val today = LocalDate.of(2026, 12, 13)
            val dk = today.toString()
            val repo = WellnessRepository(dao, todayKey = dk)
            val vm = WellnessViewModel(repo, PlaceholderAiCoachRepository(), initialToday = today, enableClockTicker = false)
            val collectJob = launch { vm.uiState.collect {} }
            advanceUntilIdle()

            // Create 1m, 2m, 3m, 4m blocks
            vm.addClockBlock("1m Task", "09:00", "09:01", 0xFF8ABCE2L, BlockIcon.BOOK)
            vm.addClockBlock("2m Task", "09:10", "09:12", 0xFFE5BC63L, BlockIcon.COFFEE)
            vm.addClockBlock("3m Task", "09:20", "09:23", 0xFF7FB685L, BlockIcon.CODE)
            vm.addClockBlock("4m Task", "09:30", "09:34", 0xFFDF8578L, BlockIcon.DUMBBELL)
            advanceUntilIdle()

            val savedBlocks = vm.uiState.value.amBlocks
            assertEquals(1, savedBlocks.first { it.label == "1m Task" }.durationMins)
            assertEquals(2, savedBlocks.first { it.label == "2m Task" }.durationMins)
            assertEquals(3, savedBlocks.first { it.label == "3m Task" }.durationMins)
            assertEquals(4, savedBlocks.first { it.label == "4m Task" }.durationMins)

            // Adjusting a 4m block down with -1m and -15m clamps cleanly to 1m (never 5m)
            val fourMinBlock = savedBlocks.first { it.label == "4m Task" }
            vm.selectScheduleBlock(fourMinBlock)
            vm.adjustSelectedDuration(-1)
            advanceUntilIdle()
            assertEquals("09:33", vm.uiState.value.amBlocks.first { it.id == fourMinBlock.id }.end)
            vm.adjustSelectedDuration(-15)
            advanceUntilIdle()
            assertEquals("09:31", vm.uiState.value.amBlocks.first { it.id == fourMinBlock.id }.end)
            vm.commitSelectedBlock()
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.amBlocks.first { it.id == fourMinBlock.id }.durationMins)

            // Start a 1-minute manual Focus Session
            vm.startManualFocusSession(
                title = "One Minute Reset",
                durationMins = 1,
                fillHex = 0xFF8ABCE2L,
                icon = BlockIcon.COFFEE,
                nowDateTime = LocalDateTime.of(2026, 12, 13, 14, 10),
                nowEpochMillis = 500_000L
            )
            advanceUntilIdle()
            val activeManual = vm.uiState.value.activeFocusBlock
            assertNotNull(activeManual)
            assertEquals(1, activeManual!!.durationMins)
            assertEquals("14:10", activeManual.start)
            assertEquals("14:11", activeManual.end)

            collectJob.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun uiControls_selectedActivityBarAllowsOneMinute() {
        var adjustedDelta: Int? = null
        composeTestRule.setContent {
            SketchbookTheme {
                SelectedActivityBar(
                    selectedBlock = block("b1", ClockPeriod.AM, "09:00", "09:01", "Micro"),
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 1440,
                    onAdjustDuration = { adjustedDelta = it },
                    onResetPreview = {},
                    onDoneEditing = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Micro • 09:00–09:01 (1m)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("duration_minus_1").assertIsDisplayed().performClick()
        assertEquals(-1, adjustedDelta)
        composeTestRule.onNodeWithTag("duration_plus_1").assertIsDisplayed().performClick()
        assertEquals(1, adjustedDelta)
    }

    @Test
    fun manualFocusDialog_supportsOneMinutePresetAndMinusOneStep() {
        var capturedDuration: Int? = null
        composeTestRule.setContent {
            SketchbookTheme {
                ManualFocusDialog(
                    nowMins24 = 14 * 60 + 20,
                    activities = emptyList(),
                    scheduleBlocks = emptyList(),
                    onStartFocus = { _, dur, _, _ -> capturedDuration = dur },
                    onDismiss = {},
                    iconRepository = offlineIconRepo
                )
            }
        }
        composeTestRule.waitForIdle()
        // Select 1m preset and verify -1m keeps it clamped at 1m (never 5m)
        composeTestRule.onNodeWithTag("manual_focus_dur_1").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("manual_focus_dur_minus_1").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Enter title and advance past 450ms semantic icon lookup debounce
        composeTestRule.onNodeWithTag("manual_focus_title_input").performTextReplacement("Quick")
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("manual_focus_start_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, capturedDuration)
    }

    // ---- TASK 2 & 3: Focus Mode Enlarged Clock, Zero Weather Halo, Smart Icon & Progressive Fill ----

    @Test
    fun focusMode_enlargesClockWithoutWeatherHalo_andPlacesIconsSmartlyAcrossAllSizes() {
        assertFalse(doesWedgeIconFitInside(0.5f))  // 1 minute
        assertFalse(doesWedgeIconFitInside(2.5f))  // 5 minutes
        assertFalse(doesWedgeIconFitInside(15f))   // 30 minutes
        assertFalse(doesWedgeIconFitInside(23.5f)) // 47 minutes
        assertTrue(doesWedgeIconFitInside(24f))    // 48 minutes
        assertTrue(doesWedgeIconFitInside(30f))    // 60 minutes

        val oneMinAfternoon = block(
            id = "f-1m",
            period = ClockPeriod.PM,
            start = "14:10",
            end = "14:11",
            label = "1m Check",
            icon = BlockIcon.COFFEE,
            status = BlockExecutionStatus.IN_PROGRESS
        )
        val sixtyMinAfternoon = block(
            id = "f-60m",
            period = ClockPeriod.PM,
            start = "14:00",
            end = "15:00",
            label = "Afternoon Deep Work",
            icon = BlockIcon.CODE,
            status = BlockExecutionStatus.IN_PROGRESS
        )
        val weather = listOf(
            WeatherSlot("12:00", "14:00", WeatherCondition.SUNNY, "Sunny", "20°C", 0xFFE5BC63L),
            WeatherSlot("14:00", "16:00", WeatherCondition.PARTLY, "Partly", "18°C", 0xFF8ABCE2L)
        )

        var activeBlock by mutableStateOf(sixtyMinAfternoon)
        var currentNowMins by mutableStateOf(14 * 60 + 30)

        composeTestRule.setContent {
            SketchbookTheme {
                FocusModeScreen(
                    block = activeBlock,
                    nowHours24 = 14,
                    nowMinutes = currentNowMins % 60,
                    nowSeconds = 15,
                    nowMins24 = currentNowMins,
                    nowEpochMillis = 100_000L,
                    amBlocks = emptyList(),
                    pmBlocks = listOf(activeBlock),
                    amWeather = weather,
                    pmWeather = weather,
                    sleepBoundaryMins24 = null,
                    activeAmbientSound = null,
                    onTogglePause = {},
                    onStopFinish = {},
                    onSelectAmbientSound = {},
                    onMinimize = {},
                    nowSecondsOverride = 15f
                )
            }
        }
        composeTestRule.waitForIdle()
        val ringBounds = composeTestRule.onNodeWithTag("focus_clock_ring").getUnclippedBoundsInRoot()
        val faceBounds = composeTestRule.onNodeWithTag("focus_clock_face").getUnclippedBoundsInRoot()
        assertTrue("Focus ring should be enlarged (>= 250dp)", ringBounds.right - ringBounds.left >= 250.dp)
        assertTrue("Focus clock dial should be enlarged (>= 230dp)", faceBounds.right - faceBounds.left >= 230.dp)

        // Switch active block to 1m (0.5 deg) and verify FocusModeScreen renders its outer callout cleanly
        activeBlock = oneMinAfternoon
        currentNowMins = 14 * 60 + 10
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focus_clock_face").assertIsDisplayed()

        // Also confirm config resolution for afternoon 1m focus block maps to PM face (both halves PM) without weather
        val afternoonConfig = buildClockDisplayConfig(
            facePeriod = resolveClockFacePeriodForBlock(oneMinAfternoon, nowHours24 = 14, nowMins24 = 14 * 60 + 10),
            nowHours24 = 14,
            nowMins24 = 14 * 60 + 10,
            amBlocks = emptyList(),
            pmBlocks = listOf(oneMinAfternoon),
            amWeather = emptyList(),
            pmWeather = emptyList()
        )
        assertEquals(ClockPeriod.PM, afternoonConfig.period)
        assertEquals("PM", afternoonConfig.leftLabel)
        assertEquals("PM", afternoonConfig.rightLabel)
        assertTrue(afternoonConfig.showHands)
        assertTrue(afternoonConfig.weatherSlots.isEmpty())
        assertTrue(afternoonConfig.wedges.any { it.block.id == "f-1m" })
    }

    // ---- TASK 4: Exact AM/PM Rules & Immediate Midnight Rollover ----

    @Test
    fun amPmHalfCircleSwitch_andMidnightRollover_enforcedAcrossClockAndViewModel() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val sampleAm = listOf(
                block("sleep", ClockPeriod.AM, "01:00", "05:00", "Sleep", BlockIcon.SLEEP),
                block("study", ClockPeriod.AM, "08:00", "10:00", "Study", BlockIcon.BOOK)
            )
            val samplePm = listOf(
                block("lunch", ClockPeriod.PM, "13:00", "14:00", "Lunch", BlockIcon.COFFEE),
                block("dinner", ClockPeriod.PM, "20:00", "21:00", "Dinner", BlockIcon.COFFEE)
            )

            // 1. At 05:59:59 (before 06:00:00): both halves display PM on primary face
            val beforeSixPm = buildClockDisplayConfig(
                ClockPeriod.PM, 5, 5 * 60 + 59, sampleAm, samplePm, emptyList(), emptyList(), nowMinutes = 59, nowSeconds = 59
            )
            assertEquals("PM", beforeSixPm.leftLabel)
            assertEquals("PM", beforeSixPm.rightLabel)
            assertTrue(beforeSixPm.showHands)
            assertEquals(listOf("lunch", "dinner"), beforeSixPm.wedges.map { it.block.id })

            // 2. At 06:00:00 exact and 12:00:00 exact: left = AM, right = PM
            listOf(Triple(6, 0, 0), Triple(12, 0, 0)).forEach { (h, m, s) ->
                val morningDay = buildClockDisplayConfig(
                    ClockPeriod.AM, h, h * 60 + m, sampleAm, samplePm, emptyList(), emptyList(), nowMinutes = m, nowSeconds = s
                )
                assertEquals("AM", morningDay.leftLabel)
                assertEquals("PM", morningDay.rightLabel)
                assertEquals("AM 06–12 • PM 12–18", morningDay.pillLabel)
                assertTrue(morningDay.showHands)
                assertEquals(listOf("study", "lunch"), morningDay.wedges.map { it.block.id })
            }

            // 3. Immediately at 12:00:01: both halves switch to PM
            val afterNoonPm = buildClockDisplayConfig(
                ClockPeriod.PM, 12, 12 * 60, sampleAm, samplePm, emptyList(), emptyList(), nowMinutes = 0, nowSeconds = 1
            )
            assertEquals("PM", afterNoonPm.leftLabel)
            assertEquals("PM", afterNoonPm.rightLabel)
            assertTrue(afterNoonPm.showHands)
            assertEquals(listOf("lunch", "dinner"), afterNoonPm.wedges.map { it.block.id })

            // 4. ViewModel automatic transitions & immediate 00:00:00 date rollover
            val dao = InMemoryUpdateTestDao()
            val startDay = LocalDate.of(2026, 12, 13)
            val repo = WellnessRepository(dao, todayKey = startDay.toString())
            val vm = WellnessViewModel(repo, PlaceholderAiCoachRepository(), initialToday = startDay, enableClockTicker = false)
            val job = launch { vm.uiState.collect {} }
            advanceUntilIdle()

            // Initial default (14:30) -> PM mode (both halves PM)
            assertEquals(14, vm.uiState.value.nowHours24)
            assertTrue(vm.uiState.value.isPmCoinSide)
            assertEquals("2026-12-13", vm.uiState.value.todayKey)
            assertEquals("2026-12-13", vm.uiState.value.selectedDateKey)

            // Manually flip to AM side, then tick to 23:59:59 -> date has NOT changed yet
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)

            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 13, 23, 59, 59), 1_000L)
            advanceUntilIdle()
            assertEquals("2026-12-13", vm.uiState.value.todayKey)

            // Exact midnight 00:00:00 -> immediately advances date to 2026-12-14 and resets to PM (both halves PM)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 14, 0, 0, 0), 2_000L)
            advanceUntilIdle()
            assertEquals("2026-12-14", vm.uiState.value.todayKey)
            assertEquals("2026-12-14", vm.uiState.value.selectedDateKey)
            assertTrue(vm.uiState.value.isPmCoinSide)

            // At 05:59:59 -> stays PM mode
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 14, 5, 59, 59), 3_000L)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)

            // At 06:00:00 -> automatically switches to morning split (AM left / PM right)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 14, 6, 0, 0), 4_000L)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)

            // At 12:00:00 -> remains morning split
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 14, 12, 0, 0), 5_000L)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)

            // At 12:00:01 -> immediately switches to full PM (both halves PM)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 14, 12, 0, 1), 6_000L)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)

            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun heroCoinClock_rendersAfternoonPmFaceWithoutError() {
        val sampleBlocks = WellnessRepository.defaultBlocks()
        val amBlocks = sampleBlocks.filter { it.period == ClockPeriod.AM }
        val pmBlocks = sampleBlocks.filter { it.period == ClockPeriod.PM }

        composeTestRule.setContent {
            SketchbookTheme {
                HeroCoinClockSection(
                    isPmSide = true,
                    nowHours24 = 14,
                    nowMinutes = 25,
                    nowSeconds = 5,
                    nowMins24 = 14 * 60 + 25,
                    amBlocks = amBlocks,
                    pmBlocks = pmBlocks,
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedBlock = null,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 23 * 60,
                    sleepBoundaryMins24 = 23 * 60,
                    nowSecondsOverride = 12f,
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
        composeTestRule.onNodeWithTag("analog_clock_pm").assertIsDisplayed()
    }

    @Test
    fun expandedClockOverlay_rendersMorningAndAfternoonPillsCorrectly() {
        val sampleBlocks = WellnessRepository.defaultBlocks()
        val amBlocks = sampleBlocks.filter { it.period == ClockPeriod.AM }
        val pmBlocks = sampleBlocks.filter { it.period == ClockPeriod.PM }

        var testHour by mutableStateOf(9)
        var testPeriod by mutableStateOf(ClockPeriod.AM)
        var testSec by mutableStateOf(0)

        composeTestRule.setContent {
            SketchbookTheme {
                ExpandedClockOverlay(
                    locationName = "Tehran, IR",
                    expandedPeriod = testPeriod,
                    nowHours24 = testHour,
                    nowMinutes = 0,
                    nowSeconds = testSec,
                    nowMins24 = testHour * 60,
                    amBlocks = amBlocks,
                    pmBlocks = pmBlocks,
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedWeatherIndex = null,
                    selectedBlock = null,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 23 * 60,
                    sleepBoundaryMins24 = 23 * 60,
                    nowSecondsOverride = 12f,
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
        composeTestRule.onNodeWithTag("expanded_period_toggle").assertTextContains("AM 06–12 • PM 12–18")

        // Switch past 12:00:01 -> full PM mode
        testHour = 12
        testSec = 1
        testPeriod = ClockPeriod.PM
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("expanded_period_toggle").assertTextContains(ClockPeriod.PM.pillLabel)
    }

    // ---- TASK 5: Navigation Reset of Clock Side to Current Real-World Time ----

    @Test
    fun clockNavigation_allowsManualFlipOnClockScreen_andResetsToCurrentTimeSideAcrossNavigation() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val dao = InMemoryUpdateTestDao()
            val today = LocalDate.of(2026, 12, 13)
            val repo = WellnessRepository(dao, todayKey = today.toString())
            val vm = WellnessViewModel(repo, PlaceholderAiCoachRepository(), initialToday = today, enableClockTicker = false)
            val job = launch { vm.uiState.collect {} }
            advanceUntilIdle()

            // A. Morning split window (09:15 -> current-time side is AM split: isPmCoinSide = false)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 13, 9, 15, 0), 10_000L)
            vm.openDailyPlanner(today)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)
            assertEquals(ClockPeriod.AM, vm.uiState.value.expandedPeriod)

            // Manual flip works back and forth while staying on clock screen
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)

            // Flip to inactive PM side, navigate to Your Goals tab, and return -> resets to AM side
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)
            vm.selectTab(com.example.data.model.DashboardTab.HABITS)
            advanceUntilIdle()
            vm.openDailyPlanner(today)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)
            assertEquals(ClockPeriod.AM, vm.uiState.value.expandedPeriod)

            // Flip to inactive PM side, navigate back to Calendar, and reopen -> resets to AM side
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)
            vm.backToCalendar()
            advanceUntilIdle()
            vm.openDailyPlanner(today)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)

            // Flip to inactive PM side, open Profile and return -> resets to AM side
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)
            vm.openProfile()
            advanceUntilIdle()
            vm.closeProfile()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)

            // Flip to inactive PM side, enter Focus Mode and minimize -> resets to AM side
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)
            vm.startManualFocusSession(
                title = "Deep Read",
                durationMins = 20,
                fillHex = 0xFF8ABCE2L,
                icon = BlockIcon.BOOK,
                nowDateTime = LocalDateTime.of(2026, 12, 13, 9, 15, 0),
                nowEpochMillis = 20_000L
            )
            advanceUntilIdle()
            vm.minimizeFocusScreen()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)

            // B. Afternoon PM window (14:30 -> current-time side is PM: isPmCoinSide = true)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 13, 14, 30, 0), 30_000L)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)
            assertEquals(ClockPeriod.PM, vm.uiState.value.expandedPeriod)

            // Flip to inactive AM side -> stays AM while on clock screen, resets to PM after navigating away and back
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)
            vm.selectTab(com.example.data.model.DashboardTab.STATS)
            advanceUntilIdle()
            vm.openDailyPlanner(today)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)
            assertEquals(ClockPeriod.PM, vm.uiState.value.expandedPeriod)

            // Late-night / early-morning window (01:28 -> PM side is front/current-time side)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 14, 1, 28, 0), 40_000L)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)
            vm.toggleCoinFlip()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isPmCoinSide)
            vm.openProfile()
            advanceUntilIdle()
            vm.closeProfile()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPmCoinSide)

            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun clockNavigationUi_manualFlipWorksOnClockScreen_andResetsWhenReturningFromNavigation() {
        val dao = InMemoryUpdateTestDao()
        val today = LocalDate.of(2026, 12, 13)
        val repo = WellnessRepository(dao, todayKey = today.toString())
        val vm = WellnessViewModel(repo, PlaceholderAiCoachRepository(), initialToday = today, enableClockTicker = false)

        composeTestRule.setContent {
            val state = vm.uiState.collectAsStateWithLifecycle().value
            val isClockScreenVisible = !state.isProfileOpen &&
                state.currentTab == com.example.data.model.DashboardTab.HOME &&
                state.isDailyPlannerOpen &&
                !state.isFocusScreenVisible
            androidx.compose.runtime.LaunchedEffect(isClockScreenVisible) {
                if (!isClockScreenVisible) {
                    vm.resetClockSideToCurrentTime()
                }
            }
            SketchbookTheme {
                androidx.compose.material3.Scaffold(
                    bottomBar = {
                        com.example.ui.components.ThreeItemBottomNavBar(
                            currentTab = state.currentTab,
                            onSelectTab = vm::selectTab
                        )
                    }
                ) { padding ->
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier.padding(padding)
                    ) {
                        when {
                            state.isProfileOpen -> {
                                androidx.compose.material3.Text("Profile Screen")
                            }
                            state.currentTab == com.example.data.model.DashboardTab.HOME && state.isDailyPlannerOpen -> {
                                com.example.ui.screens.HomeDashboardScreen(
                                    uiState = state,
                                    onOpenProfile = vm::openProfile,
                                    onBackToCalendar = vm::backToCalendar,
                                    onToggleCoinFlip = vm::toggleCoinFlip,
                                    onOpenExpandedClock = vm::openExpandedClock,
                                    onSelectBlock = vm::selectScheduleBlock,
                                    onDragBlockTo = vm::dragSelectedBlockTo,
                                    onDropBlock = vm::onDropDraggedBlock,
                                    onAdjustDuration = vm::adjustSelectedDuration,
                                    onResetPreview = vm::resetSelectedPreview,
                                    onDoneEditing = vm::commitSelectedBlock,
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
                            else -> {
                                androidx.compose.material3.Text("Other Screen: ${state.currentTab.label}")
                            }
                        }
                    }
                }
            }
        }

        // Set time to 09:15 (morning split -> AM face is current-time front face) and open clock screen
        kotlinx.coroutines.runBlocking {
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 13, 9, 15, 0), 10_000L)
        }
        vm.openDailyPlanner(today)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analog_clock_am").assertIsDisplayed()

        // Flip manually on the clock screen -> switches to PM side and stays on PM side
        composeTestRule.onNodeWithTag("coin_flip_pill").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analog_clock_pm").assertIsDisplayed()

        // Leave clock screen via bottom nav to Your Goals, then return to clock screen
        composeTestRule.onNodeWithTag("bottom_nav_habits").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Other Screen: Your Goals").assertIsDisplayed()

        vm.openDailyPlanner(today)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analog_clock_am").assertIsDisplayed()
        composeTestRule.onNodeWithTag("analog_clock_pm").assertDoesNotExist()

        // Flip manually again, navigate to Profile and back -> resets to AM side
        composeTestRule.onNodeWithTag("coin_flip_pill").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analog_clock_pm").assertIsDisplayed()

        vm.openProfile()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Profile Screen").assertIsDisplayed()

        vm.closeProfile()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analog_clock_am").assertIsDisplayed()
        composeTestRule.onNodeWithTag("analog_clock_pm").assertDoesNotExist()
    }
}

private class InMemoryUpdateTestDao : WellnessDao {
    private val metricsFlow = MutableStateFlow<Map<String, DailyMetricsEntity>>(emptyMap())
    private val dayMetricsFlow = MutableStateFlow<Map<Pair<String, String>, DayMetricsEntity>>(emptyMap())
    private val blocksFlow = MutableStateFlow<List<ScheduleBlockEntity>>(emptyList())
    private val activitiesFlow = MutableStateFlow<List<UpcomingActivityEntity>>(emptyList())
    private val goalsFlow = MutableStateFlow<List<GoalEntity>>(emptyList())
    private val legacyMigrationFlow = MutableStateFlow<LegacyMigrationStateEntity?>(null)
    private val accountsFlow = MutableStateFlow<Map<String, LocalAccountEntity>>(emptyMap())
    private val sessionFlow = MutableStateFlow<AuthSessionEntity?>(null)

    override fun observeMetrics(ownerKey: String): Flow<DailyMetricsEntity?> = metricsFlow.map { it[ownerKey] }
    override suspend fun getMetricsOnce(ownerKey: String): DailyMetricsEntity? = metricsFlow.value[ownerKey]
    override suspend fun upsertMetrics(entity: DailyMetricsEntity) {
        metricsFlow.value = metricsFlow.value + (entity.ownerKey to entity)
    }
    override fun observeDayMetrics(ownerKey: String, dateKey: String): Flow<DayMetricsEntity?> =
        dayMetricsFlow.map { it[ownerKey to dateKey] }
    override suspend fun getDayMetricsOnce(ownerKey: String, dateKey: String): DayMetricsEntity? =
        dayMetricsFlow.value[ownerKey to dateKey]
    override suspend fun getAllDayMetricsOnce(ownerKey: String): List<DayMetricsEntity> =
        dayMetricsFlow.value.values.filter { it.ownerKey == ownerKey }.sortedBy { it.dateKey }
    override suspend fun upsertDayMetrics(entity: DayMetricsEntity) {
        dayMetricsFlow.value = dayMetricsFlow.value + ((entity.ownerKey to entity.dateKey) to entity)
    }
    override suspend fun upsertDayMetricsList(entities: List<DayMetricsEntity>) {
        val next = dayMetricsFlow.value.toMutableMap()
        entities.forEach { next[it.ownerKey to it.dateKey] = it }
        dayMetricsFlow.value = next
    }
    override suspend fun deleteDayMetricsByDateKeys(ownerKey: String, dateKeys: List<String>) {
        val set = dateKeys.toSet()
        dayMetricsFlow.value = dayMetricsFlow.value.filterKeys { !(it.first == ownerKey && it.second in set) }
    }
    override fun observeScheduleBlocksForDate(ownerKey: String, dateKey: String): Flow<List<ScheduleBlockEntity>> =
        blocksFlow.map { list ->
            list.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }
                .sortedWith(compareBy({ it.sortOrder }, { it.startTime }))
        }
    override suspend fun getBlocksForDateOnce(ownerKey: String, dateKey: String): List<ScheduleBlockEntity> =
        blocksFlow.value.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }
            .sortedWith(compareBy({ it.sortOrder }, { it.startTime }))
    override suspend fun getBlockById(ownerKey: String, id: String): ScheduleBlockEntity? =
        blocksFlow.value.firstOrNull { it.ownerKey == ownerKey && it.id == id }
    override suspend fun countAllScheduleBlocks(ownerKey: String): Int =
        blocksFlow.value.count { it.ownerKey == ownerKey }
    override suspend fun countScheduleBlocksForDate(ownerKey: String, dateKey: String): Int =
        blocksFlow.value.count { it.ownerKey == ownerKey && it.dateKey == dateKey }
    override suspend fun insertScheduleBlocks(blocks: List<ScheduleBlockEntity>) {
        val byKey = blocksFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        blocks.forEach { byKey[it.ownerKey to it.id] = it }
        blocksFlow.value = byKey.values.toList()
    }
    override fun observeAllScheduleBlocks(ownerKey: String): Flow<List<ScheduleBlockEntity>> =
        blocksFlow.map { list -> list.filter { it.ownerKey == ownerKey } }
    override suspend fun getAllScheduleBlocksOnce(ownerKey: String): List<ScheduleBlockEntity> =
        blocksFlow.value.filter { it.ownerKey == ownerKey }
            .sortedWith(compareBy({ it.dateKey }, { it.sortOrder }, { it.startTime }))
    override suspend fun getScheduleBlocksForDatesOnce(ownerKey: String, dateKeys: List<String>): List<ScheduleBlockEntity> {
        val keySet = dateKeys.toSet()
        return blocksFlow.value.filter { it.ownerKey == ownerKey && it.dateKey in keySet }
            .sortedWith(compareBy({ it.dateKey }, { it.sortOrder }, { it.startTime }))
    }
    override suspend fun deleteBlocksByDateAndPeriod(ownerKey: String, dateKey: String, periodName: String) {
        blocksFlow.value = blocksFlow.value.filterNot {
            it.ownerKey == ownerKey && it.dateKey == dateKey && it.periodName == periodName
        }
    }
    override suspend fun deleteBlocksByDateAndIdOrPrefix(ownerKey: String, dateKey: String, id: String, prefix: String) {
        val rawPrefix = prefix.removeSuffix("%")
        blocksFlow.value = blocksFlow.value.filterNot {
            it.ownerKey == ownerKey && it.dateKey == dateKey && (it.id == id || it.id.startsWith(rawPrefix))
        }
    }
    override suspend fun deleteScheduleBlocksByIds(ownerKey: String, ids: List<String>) {
        val set = ids.toSet()
        blocksFlow.value = blocksFlow.value.filterNot { it.ownerKey == ownerKey && it.id in set }
    }
    override fun observeUpcomingActivitiesForDate(ownerKey: String, dateKey: String): Flow<List<UpcomingActivityEntity>> =
        activitiesFlow.map { list ->
            list.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }.sortedBy { it.sortOrder }
        }
    override fun observeAllUpcomingActivities(ownerKey: String): Flow<List<UpcomingActivityEntity>> =
        activitiesFlow.map { list -> list.filter { it.ownerKey == ownerKey } }
    override suspend fun getAllUpcomingActivitiesOnce(ownerKey: String): List<UpcomingActivityEntity> =
        activitiesFlow.value.filter { it.ownerKey == ownerKey }.sortedWith(compareBy({ it.dateKey }, { it.sortOrder }))
    override suspend fun getUpcomingActivitiesForDateOnce(ownerKey: String, dateKey: String): List<UpcomingActivityEntity> =
        activitiesFlow.value.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }.sortedBy { it.sortOrder }
    override suspend fun getUpcomingActivityById(ownerKey: String, id: String): UpcomingActivityEntity? =
        activitiesFlow.value.firstOrNull { it.ownerKey == ownerKey && it.id == id }
    override suspend fun countAllUpcomingActivities(ownerKey: String): Int =
        activitiesFlow.value.count { it.ownerKey == ownerKey }
    override suspend fun countUpcomingActivitiesForDate(ownerKey: String, dateKey: String): Int =
        activitiesFlow.value.count { it.ownerKey == ownerKey && it.dateKey == dateKey }
    override suspend fun insertUpcomingActivities(activities: List<UpcomingActivityEntity>) {
        val byKey = activitiesFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        activities.forEach { byKey[it.ownerKey to it.id] = it }
        activitiesFlow.value = byKey.values.toList()
    }
    override suspend fun upsertUpcomingActivity(activity: UpcomingActivityEntity) {
        val byKey = activitiesFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        byKey[activity.ownerKey to activity.id] = activity
        activitiesFlow.value = byKey.values.toList()
    }
    override suspend fun deleteUpcomingActivity(ownerKey: String, id: String) {
        activitiesFlow.value = activitiesFlow.value.filterNot { it.ownerKey == ownerKey && it.id == id }
    }
    override suspend fun deleteUpcomingActivitiesByIds(ownerKey: String, ids: List<String>) {
        val set = ids.toSet()
        activitiesFlow.value = activitiesFlow.value.filterNot { it.ownerKey == ownerKey && it.id in set }
    }
    override fun observeActivitySummariesInRange(ownerKey: String, startDateKey: String, endDateKey: String): Flow<List<DateCountSummaryTuple>> = activitiesFlow.map { emptyList() }
    override fun observeBlockSummariesInRange(ownerKey: String, startDateKey: String, endDateKey: String): Flow<List<DateCountSummaryTuple>> = blocksFlow.map { emptyList() }
    override fun observeGoals(ownerKey: String): Flow<List<GoalEntity>> =
        goalsFlow.map { list -> list.filter { it.ownerKey == ownerKey }.sortedBy { it.sortOrder } }
    override suspend fun getAllGoalsOnce(ownerKey: String): List<GoalEntity> =
        goalsFlow.value.filter { it.ownerKey == ownerKey }.sortedBy { it.sortOrder }
    override suspend fun countGoals(ownerKey: String): Int = goalsFlow.value.count { it.ownerKey == ownerKey }
    override suspend fun insertGoals(goals: List<GoalEntity>) {
        val byKey = goalsFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        goals.forEach { byKey[it.ownerKey to it.id] = it }
        goalsFlow.value = byKey.values.toList()
    }
    override suspend fun upsertGoal(goal: GoalEntity) {
        val byKey = goalsFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        byKey[goal.ownerKey to goal.id] = goal
        goalsFlow.value = byKey.values.toList()
    }
    override suspend fun deleteGoalsByIds(ownerKey: String, ids: List<String>) {
        val set = ids.toSet()
        goalsFlow.value = goalsFlow.value.filterNot { it.ownerKey == ownerKey && it.id in set }
    }
    override fun observeLegacyMigrationState(): Flow<LegacyMigrationStateEntity?> = legacyMigrationFlow
    override suspend fun getLegacyMigrationStateOnce(): LegacyMigrationStateEntity? = legacyMigrationFlow.value
    override suspend fun upsertLegacyMigrationState(state: LegacyMigrationStateEntity) {
        legacyMigrationFlow.value = state
    }
    override suspend fun getLocalAccountById(id: String): LocalAccountEntity? = accountsFlow.value[id]
    override fun observeLocalAccountById(id: String): Flow<LocalAccountEntity?> = accountsFlow.map { it[id] }
    override suspend fun getLocalAccountByUsername(usernameLower: String): LocalAccountEntity? = null
    override suspend fun getLocalAccountByGoogleUid(googleUid: String): LocalAccountEntity? = null
    override fun observeLocalAccountByGoogleUid(googleUid: String): Flow<LocalAccountEntity?> = accountsFlow.map { null }
    override suspend fun upsertLocalAccount(account: LocalAccountEntity) { accountsFlow.value = accountsFlow.value + (account.id to account) }
    override fun observeAuthSession(): Flow<AuthSessionEntity?> = sessionFlow
    override suspend fun getAuthSessionOnce(): AuthSessionEntity? = sessionFlow.value
    override suspend fun upsertAuthSession(session: AuthSessionEntity) { sessionFlow.value = session }
}

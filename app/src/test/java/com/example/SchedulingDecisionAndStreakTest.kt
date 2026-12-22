package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.auth.ActiveAuthUser
import com.example.auth.AuthMode
import com.example.calendar.CalendarPathBuilder
import com.example.calendar.CalendarPathEntry
import com.example.calendar.DaySummary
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
import com.example.data.model.DailyMetrics
import com.example.data.model.ScheduleBlock
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.ScheduleDecisionEngine
import com.example.data.repository.StreakCalculator
import com.example.data.repository.WeekScheduleConfig
import com.example.data.repository.WellnessRepository
import com.example.notifications.AlarmSpecKind
import com.example.notifications.ScheduleNotificationScheduler
import com.example.ui.components.ActivityEndDecisionOverlay
import com.example.ui.components.ActivityEndPromptState
import com.example.ui.components.ActivityStartDecisionOverlay
import com.example.ui.components.ActivityStartPromptState
import com.example.ui.components.AmbientSoundKind
import com.example.ui.components.FocusModeScreen
import com.example.ui.components.TopProfileStrip
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.AuthUiFeedback
import com.example.ui.viewmodel.WellnessUiState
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
@OptIn(ExperimentalCoroutinesApi::class)
class SchedulingDecisionAndStreakTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun blockEntity(
        dateKey: String,
        id: String,
        period: ClockPeriod,
        start: String,
        end: String,
        label: String,
        icon: BlockIcon = BlockIcon.BOOK,
        isCompleted: Boolean = false,
        status: BlockExecutionStatus = if (isCompleted) BlockExecutionStatus.COMPLETED else BlockExecutionStatus.SCHEDULED,
        sortOrder: Int = 0
    ) = ScheduleBlockEntity(
        id = id,
        dateKey = dateKey,
        periodName = period.name,
        startTime = start,
        endTime = end,
        label = label,
        fillHex = 0xFF8ABCE2,
        iconKey = icon.key,
        isCompleted = isCompleted,
        sortOrder = sortOrder,
        executionStatus = status.name
    )

    private fun activityEntity(
        dateKey: String,
        id: String,
        title: String,
        isCompleted: Boolean = false,
        linkedBlockId: String? = null,
        sortOrder: Int = 0
    ) = UpcomingActivityEntity(
        id = id,
        dateKey = dateKey,
        title = title,
        durationLabel = "1h",
        progressFraction = if (isCompleted) 1f else 0f,
        fillHex = 0xFF8ABCE2,
        iconKey = BlockIcon.BOOK.key,
        isCompleted = isCompleted,
        linkedBlockId = linkedBlockId,
        sortOrder = sortOrder
    )

    @Test
    fun weekScheduleConfig_derivesFirstWorkingDayAndRegroupsCalendar() {
        assertEquals(DayOfWeek.SATURDAY, WeekScheduleConfig.determineFirstWorkingDay(setOf(DayOfWeek.FRIDAY)))
        assertEquals(
            DayOfWeek.SATURDAY,
            WeekScheduleConfig.determineFirstWorkingDay(setOf(DayOfWeek.THURSDAY, DayOfWeek.FRIDAY))
        )
        assertEquals(
            DayOfWeek.MONDAY,
            WeekScheduleConfig.determineFirstWorkingDay(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
        )
        assertEquals(
            DayOfWeek.SUNDAY,
            WeekScheduleConfig.determineFirstWorkingDay(setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY))
        )
        assertEquals(DayOfWeek.MONDAY, WeekScheduleConfig.determineFirstWorkingDay(setOf(DayOfWeek.SUNDAY)))
        assertEquals(DayOfWeek.SATURDAY, WeekScheduleConfig.determineFirstWorkingDay(emptySet()))

        // Sanitizing all 7 days preserves at least 1 working day
        val allSeven = DayOfWeek.entries.toSet()
        val sanitized = WeekScheduleConfig.sanitizeHolidays(allSeven)
        assertEquals(6, sanitized.size)

        // CalendarPathBuilder regroups weeks dynamically when holidays change to Sat+Sun
        val today = LocalDate.of(2026, 12, 14) // Monday
        val dates = (0L..8L).map { today.plusDays(it) }
        val entries = CalendarPathBuilder.buildPathEntries(
            loadedDates = dates,
            today = today,
            summaries = emptyMap(),
            hasReachedNewYearBoundary = false,
            nextJalaliYear = 1406,
            holidays = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        )
        val weekHeaders = entries.filterIsInstance<CalendarPathEntry.WeekHeaderItem>()
        assertTrue(weekHeaders.isNotEmpty())
        assertEquals("دوشنبه", weekHeaders.first().progress.firstWorkingDayLabel)

        val dayNodes = entries.filterIsInstance<CalendarPathEntry.DayNodeItem>()
        assertTrue(dayNodes.first { it.localDate.dayOfWeek == DayOfWeek.SATURDAY }.isHoliday)
        assertTrue(dayNodes.first { it.localDate.dayOfWeek == DayOfWeek.SUNDAY }.isHoliday)
        assertFalse(dayNodes.first { it.localDate.dayOfWeek == DayOfWeek.MONDAY }.isHoliday)
    }

    @Test
    fun streakCalculator_deduplicatesAndHandlesMidnightAndMissedCorrectly() {
        val today = LocalDate.of(2026, 12, 13)
        val yest = today.minusDays(1).toString()
        val twoDaysAgo = today.minusDays(2).toString()
        val threeDaysAgo = today.minusDays(3).toString()
        val todayKey = today.toString()

        val blocks = listOf(
            // 3 days ago: 1 completed, 1 missed -> count 1 (< req 2), breaks streak before 2 days ago
            blockEntity(threeDaysAgo, "d3-1", ClockPeriod.AM, "08:00", "09:00", "Study", isCompleted = true),
            blockEntity(threeDaysAgo, "d3-2", ClockPeriod.AM, "09:30", "10:30", "Skipped", isCompleted = false, status = BlockExecutionStatus.MISSED),
            // 2 days ago: split am/pm pair + linked activity -> still counts once, plus second block = 2
            blockEntity(twoDaysAgo, "split1-am", ClockPeriod.AM, "11:00", "12:00", "Deep", isCompleted = true),
            blockEntity(twoDaysAgo, "split1-pm", ClockPeriod.PM, "12:00", "13:00", "Deep", isCompleted = true),
            blockEntity(twoDaysAgo, "d2-2", ClockPeriod.PM, "14:00", "15:00", "Gym", isCompleted = true),
            // Yesterday: 2 distinct completed -> streak stays 2 while today is in progress
            blockEntity(yest, "d1-1", ClockPeriod.AM, "09:00", "10:00", "Lang", isCompleted = true),
            blockEntity(yest, "d1-2", ClockPeriod.PM, "15:00", "16:00", "Read", isCompleted = true),
            // Today: 1 completed, 1 missed -> count 1 (< req 2), yesterday's 2-day streak stays alive
            blockEntity(todayKey, "t-1", ClockPeriod.AM, "09:00", "10:00", "Lang", isCompleted = true),
            blockEntity(todayKey, "t-2", ClockPeriod.AM, "10:15", "11:00", "Missed Task", isCompleted = false, status = BlockExecutionStatus.MISSED)
        )
        val activities = listOf(
            activityEntity(twoDaysAgo, "act-split1", "Deep", isCompleted = true, linkedBlockId = "split1-am"),
            activityEntity(todayKey, "act-t1", "Lang", isCompleted = true, linkedBlockId = "t-1")
        )

        val resReq2 = StreakCalculator.calculateStreak(today, activities, blocks, dailyRequirement = 2)
        assertEquals(1, resReq2.todayCompletedCount)
        assertEquals(2, resReq2.streakDays)

        // Lowering requirement to 1 immediately counts today and 3 days ago -> streak jumps to 4
        val resReq1 = StreakCalculator.calculateStreak(today, activities, blocks, dailyRequirement = 1)
        assertEquals(4, resReq1.streakDays)

        // Advancing to tomorrow when today never reached req=2 breaks the streak to 0
        val resTomorrow = StreakCalculator.calculateStreak(today.plusDays(1), activities, blocks, dailyRequirement = 2)
        assertEquals(0, resTomorrow.todayCompletedCount)
        assertEquals(0, resTomorrow.streakDays)
    }

    @Test
    fun schedulingEngine_startAcceptDeclineAlternativesMissedAndEndExtendFlow() = runTest(testDispatcher) {
        val dao = InMemorySchedulingDao()
        val today = LocalDate.of(2026, 12, 13)
        val dk = today.toString()
        dao.upsertMetrics(
            DailyMetricsEntity(
                id = 1,
                calories = 0,
                proteinGrams = 0,
                waterLiters = 0f,
                waterMaxLiters = 2.5f,
                caffeineCount = 0,
                caffeineMax = 4,
                cigCount = 0,
                cigMax = 5,
                streakDays = 0,
                earnedUsd = 12.5,
                bedtimeMins = 1440,
                locationName = "Tehran, IR",
                activeQuickLogIdsCsv = "cig,caffeine,water",
                habitCountsCsv = "",
                weeklyHolidaysCsv = "FRIDAY",
                streakDailyRequirement = 1
            )
        )
        dao.insertScheduleBlocks(
            listOf(
                blockEntity(dk, "b1", ClockPeriod.AM, "09:00", "10:00", "Learning English", BlockIcon.BOOK, sortOrder = 0),
                blockEntity(dk, "b2", ClockPeriod.AM, "10:15", "11:15", "Coding", BlockIcon.CODE, sortOrder = 1),
                blockEntity(dk, "b3", ClockPeriod.PM, "13:00", "14:00", "Workout", BlockIcon.DUMBBELL, sortOrder = 2),
                blockEntity(dk, "b4", ClockPeriod.PM, "16:00", "17:00", "Reading", BlockIcon.BOOK, sortOrder = 3),
                blockEntity(dk, "b-sleep", ClockPeriod.PM, "22:30", "24:00", "Night Sleep", BlockIcon.SLEEP, sortOrder = 4)
            )
        )
        dao.insertUpcomingActivities(
            listOf(
                activityEntity(dk, "a1", "Learning English (09:00)", linkedBlockId = "b1", sortOrder = 0),
                activityEntity(dk, "a2", "Coding (10:15)", linkedBlockId = "b2", sortOrder = 1)
            )
        )

        val repo = WellnessRepository(dao, todayKey = dk)
        val vm = WellnessViewModel(repo, PlaceholderAiCoachRepository(), initialToday = today, enableClockTicker = false)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        val zone = ZoneId.systemDefault()
        val startEpoch = ScheduleNotificationScheduler.blockMinsToEpochMillis(today, 9 * 60, zone)

        // 1. Reaching start time triggers start prompt with 3 non-sleep alternatives (b2, b3, b4 — never sleep)
        vm.evaluateSchedulingForTest(today.atTime(9, 0), startEpoch)
        advanceUntilIdle()

        val prompt = vm.uiState.value.activeStartPrompt
        assertNotNull(prompt)
        assertEquals("b1", prompt!!.block.id)
        assertEquals(listOf("b2", "b3", "b4"), prompt.nextAlternatives.map { it.id })

        // 2. Accept -> transitions to IN_PROGRESS, opens Focus Mode
        vm.acceptStartPrompt(nowEpochMillis = startEpoch)
        advanceUntilIdle()
        assertNull(vm.uiState.value.activeStartPrompt)
        assertTrue(vm.uiState.value.isFocusScreenVisible)
        assertEquals(BlockExecutionStatus.IN_PROGRESS, vm.uiState.value.activeFocusBlock?.effectiveStatus)

        // 3. Scheduler computes END_WARNING at 60s before end (09:59:00)
        val endEpoch = ScheduleNotificationScheduler.blockMinsToEpochMillis(today, 10 * 60, zone)
        val specs = ScheduleNotificationScheduler.computeNextAlarmSpecs(
            nowMillis = startEpoch + 60_000L,
            zoneId = zone,
            todayKey = dk,
            tomorrowKey = today.plusDays(1).toString(),
            blocksByDate = mapOf(dk to vm.uiState.value.todayAllBlocks)
        )
        val endSpec = specs.firstOrNull { it.kind == AlarmSpecKind.END_WARNING && it.blockId == "b1" }
        assertNotNull(endSpec)
        assertEquals(endEpoch - 60_000L, endSpec!!.triggerAtEpochMillis)

        // 4. Trigger 60s-before-end warning
        vm.evaluateSchedulingForTest(today.atTime(9, 59, 0), endEpoch - 60_000L)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.activeEndPrompt)

        // 5. Selecting +15m requires explicit confirmation; cancelling leaves duration unchanged
        vm.openEndContinue()
        vm.requestExtendMinutes(15)
        advanceUntilIdle()
        assertEquals(15, vm.uiState.value.activeEndPrompt?.pendingExtensionMins)
        vm.cancelExtendRequest()
        advanceUntilIdle()
        assertNull(vm.uiState.value.activeEndPrompt?.pendingExtensionMins)
        assertEquals("10:00", dao.getBlockById("default", "b1")?.endTime)

        // 6. Confirming +30m extends b1 to 10:30 and cleanly shifts colliding b2 (10:15-11:15 -> 10:30-11:30)
        vm.requestExtendMinutes(30)
        vm.confirmExtendActivity()
        advanceUntilIdle()
        val extendedB1 = dao.getBlockById("default", "b1")!!
        val shiftedB2 = dao.getBlockById("default", "b2")!!
        assertEquals("10:30", extendedB1.endTime)
        assertFalse(extendedB1.endPromptSent)
        assertEquals("10:30", shiftedB2.startTime)
        assertEquals("11:30", shiftedB2.endTime)

        // 7. New end - 60s warning fires at 10:29:00; ignoring for 120s auto-finishes & increments streak
        val newEndEpoch = ScheduleNotificationScheduler.blockMinsToEpochMillis(today, 10 * 60 + 30, zone)
        vm.evaluateSchedulingForTest(today.atTime(10, 29, 0), newEndEpoch - 60_000L)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.activeEndPrompt)

        vm.evaluateSchedulingForTest(today.atTime(10, 31, 1), (newEndEpoch - 60_000L) + 121_000L)
        advanceUntilIdle()
        assertNull(vm.uiState.value.activeEndPrompt)
        assertFalse(vm.uiState.value.isFocusScreenVisible)
        assertTrue(dao.getBlockById("default", "b1")!!.isCompleted)
        assertEquals(1, vm.uiState.value.metrics.streakDays)

        // 8. Ignoring b2's start prompt until after its end (11:30) marks b2 MISSED and flags clock wedge isMissed=true
        val missCheckEpoch = ScheduleNotificationScheduler.blockMinsToEpochMillis(today, 11 * 60 + 35, zone)
        vm.evaluateSchedulingForTest(today.atTime(11, 35), missCheckEpoch)
        advanceUntilIdle()
        val missedB2 = dao.getBlockById("default", "b2")!!
        assertEquals(BlockExecutionStatus.MISSED.name, missedB2.executionStatus)
        assertFalse(missedB2.isCompleted)

        val displayConfig = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 11,
            nowMins24 = 11 * 60 + 35,
            amBlocks = vm.uiState.value.amBlocks,
            pmBlocks = vm.uiState.value.pmBlocks,
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = null
        )
        assertTrue(displayConfig.wedges.first { it.block.id == "b2" }.isMissed)

        collectJob.cancel()
    }

    @Test
    fun startPrompt_postponeAndAlternativeReplaceFlowsKeepZeroDuplicates() = runTest(testDispatcher) {
        val dao = InMemorySchedulingDao()
        val today = LocalDate.of(2026, 12, 13)
        val dk = today.toString()
        dao.insertScheduleBlocks(
            listOf(
                blockEntity(dk, "b1", ClockPeriod.PM, "13:00", "14:00", "Deep Work", BlockIcon.CODE, sortOrder = 0),
                blockEntity(dk, "b2", ClockPeriod.PM, "14:00", "15:00", "Language", BlockIcon.BOOK, sortOrder = 1)
            )
        )
        dao.insertUpcomingActivities(
            listOf(
                activityEntity(dk, "a1", "Deep Work (13:00)", linkedBlockId = "b1", sortOrder = 0),
                activityEntity(dk, "a2", "Language (14:00)", linkedBlockId = "b2", sortOrder = 1)
            )
        )

        val repo = WellnessRepository(dao, todayKey = dk)
        val postponed = repo.postponeScheduleBlock(dk, "b1", nowMins24 = 13 * 60)
        assertNotNull(postponed)
        // Since 14:00..15:00 is occupied by b2, postponed b1 shifts cleanly to 15:00..16:00 without overlap or duplicate
        assertEquals("15:00", postponed!!.start)
        assertEquals("16:00", postponed.end)
        assertEquals(2, dao.getBlocksForDateOnce("default", dk).size)

        // Alternative Action 2: Replace current (b2 at 14:00..15:00) with b1 (Deep Work) -> opens Focus Mode in 14:00..15:00, no duplicate
        val replaced = repo.replaceCurrentWithAlternative(
            dateKey = dk,
            currentBlockId = "b2",
            alternativeBlockId = "b1",
            nowEpochMillis = 123_456L
        )
        assertNotNull(replaced)
        assertEquals("14:00", replaced!!.start)
        assertEquals("15:00", replaced.end)
        assertEquals("Deep Work", replaced.label)
        assertEquals(BlockExecutionStatus.IN_PROGRESS, replaced.effectiveStatus)
        assertEquals(1, dao.getBlocksForDateOnce("default", dk).size)
    }

    @Test
    fun composeUi_streakFlame_profileControls_decisionOverlays_andFocusMode() {
        var toggledHoliday: DayOfWeek? = null
        var updatedGoalReq: Int? = null

        composeTestRule.setContent {
            var state by rememberState(
                WellnessUiState(
                    metrics = DailyMetrics(
                        streakDays = 5,
                        streakDailyRequirement = 3,
                        todayCompletedQualifyingCount = 2,
                        weeklyHolidays = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
                    )
                )
            )
            SketchbookTheme {
                ProfileScreen(
                    uiState = state,
                    activeUser = ActiveAuthUser(
                        sessionKey = "local-1",
                        mode = AuthMode.LOCAL,
                        username = "Pooria",
                        email = null,
                        avatarModel = null,
                        hasLocalPassword = true
                    ),
                    authFeedback = AuthUiFeedback(),
                    onPickProfilePhoto = {},
                    onUpdateUsername = {},
                    onChangePassword = { _, _, _ -> },
                    onClearAuthFeedback = {},
                    onSignOut = {},
                    onOpenAiDrawer = {},
                    onToggleWeeklyHoliday = { toggledHoliday = it },
                    onUpdateStreakRequirement = {
                        updatedGoalReq = it
                        state = state.copy(metrics = state.metrics.copy(streakDailyRequirement = it))
                    },
                    onBackHome = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("streak_pill").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("5 day streak").assertIsDisplayed()
        composeTestRule.onNodeWithTag("weekly_holidays_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("first_working_day_summary").assertTextContains("Monday", substring = true)
        composeTestRule.onNodeWithTag("holiday_toggle_THURSDAY").performScrollTo().performClick()
        assertEquals(DayOfWeek.THURSDAY, toggledHoliday)

        composeTestRule.onNodeWithTag("streak_goal_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("streak_req_plus").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(4, updatedGoalReq)
        composeTestRule.onNodeWithTag("streak_req_value").assertTextContains("4")
    }

    @Test
    fun composeUi_startDecisionOverlay_focusMode_andEndWarningConfirmation() {
        val sampleBlock = ScheduleBlock(
            id = "b1",
            period = ClockPeriod.AM,
            start = "06:45",
            end = "07:45",
            label = "Learning English",
            fillHex = 0xFF8ABCE2,
            icon = BlockIcon.BOOK,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            focusStartedAtEpochMillis = 1_000_000L
        )
        val alts = listOf(
            ScheduleBlock("b2", ClockPeriod.AM, "09:00", "11:00", "Coding", 0xFFE5BC63, BlockIcon.CODE),
            ScheduleBlock("b3", ClockPeriod.PM, "17:30", "18:30", "Workout", 0xFFDF8578, BlockIcon.DUMBBELL),
            ScheduleBlock("b4", ClockPeriod.PM, "20:00", "21:00", "Reading", 0xFF8DA4D0, BlockIcon.BOOK)
        )

        var startPromptState by mutableStateOf<ActivityStartPromptState?>(
            ActivityStartPromptState(dateKey = "2026-12-13", block = sampleBlock, nextAlternatives = alts)
        )
        var showFocus by mutableStateOf(false)
        var endPromptState by mutableStateOf<ActivityEndPromptState?>(null)
        var selectedSound by mutableStateOf<AmbientSoundKind?>(null)
        var confirmedMinutes: Int? = null

        composeTestRule.setContent {
            SketchbookTheme {
                TopProfileStrip(
                    formattedDate = "Sun, 13 Dec 2026",
                    streakDays = 7,
                    earnedUsd = 12.50,
                    onProfileClick = {}
                )
                startPromptState?.let { sp ->
                    ActivityStartDecisionOverlay(
                        state = sp,
                        onAcceptStart = {
                            startPromptState = null
                            showFocus = true
                        },
                        onExpandDecline = { startPromptState = sp.copy(isDeclineExpanded = true) },
                        onPostpone = {},
                        onSkipDelete = {},
                        onSelectAlternative = { id -> startPromptState = sp.copy(selectedAlternativeBlockId = id) },
                        onDeleteCurrentKeepAlternative = {},
                        onReplaceCurrentWithAlternative = {},
                        onDismissIgnore = {}
                    )
                }
                if (showFocus) {
                    val focusNowEpochMs = java.time.LocalDateTime.of(2026, 12, 13, 7, 13, 11)
                        .atZone(java.time.ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                    FocusModeScreen(
                        block = sampleBlock,
                        nowHours24 = 7,
                        nowMinutes = 13,
                        nowSeconds = 11,
                        nowMins24 = 7 * 60 + 13,
                        nowEpochMillis = focusNowEpochMs,
                        amBlocks = listOf(sampleBlock),
                        pmBlocks = emptyList(),
                        amWeather = emptyList(),
                        pmWeather = emptyList(),
                        sleepBoundaryMins24 = 22 * 60 + 30,
                        activeAmbientSound = selectedSound,
                        onTogglePause = {},
                        onStopFinish = {
                            endPromptState = ActivityEndPromptState(
                                dateKey = "2026-12-13",
                                block = sampleBlock,
                                remainingTimeoutSeconds = 120
                            )
                        },
                        onSelectAmbientSound = { selectedSound = it },
                        onMinimize = { showFocus = false },
                        scheduledDateKey = "2026-12-13"
                    )
                }
                endPromptState?.let { ep ->
                    ActivityEndDecisionOverlay(
                        state = ep,
                        onFinishNow = { endPromptState = null },
                        onExpandContinue = { endPromptState = ep.copy(isContinueExpanded = true) },
                        onRequestExtendMins = { m -> endPromptState = ep.copy(pendingExtensionMins = m) },
                        onConfirmExtend = {
                            confirmedMinutes = ep.pendingExtensionMins
                            endPromptState = null
                        },
                        onCancelExtend = { endPromptState = ep.copy(pendingExtensionMins = null) }
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("7 day streak").assertIsDisplayed()
        composeTestRule.onNodeWithTag("activity_start_decision_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithText("Ready to focus?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Would you rather do something else?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("alt_card_b2").assertIsDisplayed()

        // Expand decline -> shows Postpone and Skip / Delete
        composeTestRule.onNodeWithTag("start_decision_not_now").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("start_decision_postpone").assertIsDisplayed()
        composeTestRule.onNodeWithTag("start_decision_skip").assertIsDisplayed()

        // Selecting an alternative reveals Replace Slot & Delete Current actions
        composeTestRule.onNodeWithTag("alt_card_b2").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("alt_action_replace_slot").assertIsDisplayed()
        composeTestRule.onNodeWithTag("alt_action_delete_keep_separate").assertIsDisplayed()

        // Deselect alternative, accept start -> Focus Mode opens
        composeTestRule.onNodeWithTag("alt_card_b2").performClick()
        composeTestRule.waitForIdle()
        startPromptState = startPromptState?.copy(isDeclineExpanded = false, selectedAlternativeBlockId = null)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("start_decision_accept").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("focus_mode_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("Focus Mode").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_timer_text").assertTextContains("00:31:49")
        composeTestRule.onNodeWithTag("focus_pause_resume").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ambient_sound_rain").performClick()
        composeTestRule.waitForIdle()
        assertEquals(AmbientSoundKind.RAIN, selectedSound)

        // Open End Warning -> Continue -> +15m -> Confirmation Box -> Confirm
        composeTestRule.onNodeWithTag("focus_stop_finish").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_end_decision_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("end_prompt_countdown_label").assertTextContains("120s", substring = true)
        composeTestRule.onNodeWithTag("end_decision_continue").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("end_extend_15").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("end_extend_confirmation_box").assertIsDisplayed()
        composeTestRule.onNodeWithTag("end_extend_confirm").performClick()
        composeTestRule.waitForIdle()
        assertEquals(15, confirmedMinutes)
    }
}

@androidx.compose.runtime.Composable
private fun <T> rememberState(initial: T) = androidx.compose.runtime.remember { mutableStateOf(initial) }

private class InMemorySchedulingDao : WellnessDao {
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
        blocksFlow.map { list ->
            list.filter { it.ownerKey == ownerKey }
                .sortedWith(compareBy({ it.dateKey }, { it.sortOrder }, { it.startTime }))
        }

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
        activitiesFlow.map { list ->
            list.filter { it.ownerKey == ownerKey }.sortedWith(compareBy({ it.dateKey }, { it.sortOrder }))
        }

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

    override fun observeActivitySummariesInRange(
        ownerKey: String,
        startDateKey: String,
        endDateKey: String
    ): Flow<List<DateCountSummaryTuple>> = activitiesFlow.map { list ->
        list.filter { it.ownerKey == ownerKey && it.dateKey >= startDateKey && it.dateKey <= endDateKey }
            .groupBy { it.dateKey }
            .map { (dk, items) ->
                DateCountSummaryTuple(dk, items.size, items.count { it.isCompleted })
            }
    }

    override fun observeBlockSummariesInRange(
        ownerKey: String,
        startDateKey: String,
        endDateKey: String
    ): Flow<List<DateCountSummaryTuple>> = blocksFlow.map { list ->
        list.filter { it.ownerKey == ownerKey && it.dateKey >= startDateKey && it.dateKey <= endDateKey }
            .groupBy { it.dateKey }
            .map { (dk, items) ->
                DateCountSummaryTuple(dk, items.size, items.count { it.isCompleted })
            }
    }

    override fun observeGoals(ownerKey: String): Flow<List<GoalEntity>> =
        goalsFlow.map { list -> list.filter { it.ownerKey == ownerKey }.sortedBy { it.sortOrder } }

    override suspend fun getAllGoalsOnce(ownerKey: String): List<GoalEntity> =
        goalsFlow.value.filter { it.ownerKey == ownerKey }.sortedBy { it.sortOrder }

    override suspend fun countGoals(ownerKey: String): Int =
        goalsFlow.value.count { it.ownerKey == ownerKey }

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
    override suspend fun getLocalAccountByUsername(usernameLower: String): LocalAccountEntity? =
        accountsFlow.value.values.firstOrNull { it.usernameLower == usernameLower }
    override suspend fun getLocalAccountByGoogleUid(googleUid: String): LocalAccountEntity? =
        accountsFlow.value.values.firstOrNull { it.linkedGoogleUid == googleUid }
    override fun observeLocalAccountByGoogleUid(googleUid: String): Flow<LocalAccountEntity?> =
        accountsFlow.map { map -> map.values.firstOrNull { it.linkedGoogleUid == googleUid } }
    override suspend fun upsertLocalAccount(account: LocalAccountEntity) {
        accountsFlow.value = accountsFlow.value + (account.id to account)
    }

    override fun observeAuthSession(): Flow<AuthSessionEntity?> = sessionFlow
    override suspend fun getAuthSessionOnce(): AuthSessionEntity? = sessionFlow.value
    override suspend fun upsertAuthSession(session: AuthSessionEntity) {
        sessionFlow.value = session
    }
}

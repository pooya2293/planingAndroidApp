package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.calendar.JalaliCalendar
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.GoalNode
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.ui.stats.StatsAnalyticsEngine
import com.example.ui.stats.StatsReportPeriod
import com.example.ui.stats.StatsScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StatsDashboardTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun analyticsEngine_deduplicatesSplitBlocks_aggregatesDirectGoalsOnly_andExcludesUnlinked() {
        val studyGoal = GoalNode(id = "g_study", title = "Study", parentGoalId = null, level = 1, fillHex = 0xFF8ABCE2L, icon = BlockIcon.BOOK)
        val kotlinGoal = GoalNode(id = "g_kotlin", title = "Kotlin", parentGoalId = "g_study", level = 2, fillHex = 0xFF9EAFF6L, icon = BlockIcon.CODE)
        val fitnessGoal = GoalNode(id = "g_fit", title = "Fitness", parentGoalId = null, level = 1, fillHex = 0xFF2AC769L, icon = BlockIcon.DUMBBELL)

        // Split AM/PM block sharing base ID "blk1" -> 30m + 60m = 90m (NOT double-counted with UpcomingActivity)
        val blocks = listOf(
            ScheduleBlock(
                id = "blk1-am",
                period = ClockPeriod.AM,
                start = "11:30",
                end = "12:00",
                label = "Kotlin Lab",
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.CODE,
                isCompleted = true,
                executionStatus = BlockExecutionStatus.COMPLETED,
                goalId = "g_kotlin"
            ),
            ScheduleBlock(
                id = "blk1-pm",
                period = ClockPeriod.PM,
                start = "12:00",
                end = "13:00",
                label = "Kotlin Lab",
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.CODE,
                isCompleted = true,
                executionStatus = BlockExecutionStatus.COMPLETED,
                goalId = "g_kotlin"
            ),
            ScheduleBlock(
                id = "blk2",
                period = ClockPeriod.PM,
                start = "15:00",
                end = "15:30",
                label = "Run",
                fillHex = 0xFFF09184L,
                icon = BlockIcon.DUMBBELL,
                goalId = "g_fit"
            ),
            ScheduleBlock(
                id = "blk3",
                period = ClockPeriod.PM,
                start = "18:00",
                end = "19:00",
                label = "Chores",
                fillHex = 0xFFF3DFA4L,
                icon = BlockIcon.COFFEE,
                goalId = null
            ),
            ScheduleBlock(
                id = "blk4",
                period = ClockPeriod.PM,
                start = "20:00",
                end = "20:30",
                label = "Legacy Task",
                fillHex = 0xFFC5DDFBL,
                icon = BlockIcon.MUSIC,
                goalId = "deleted_goal_id"
            )
        )

        val activities = listOf(
            // Linked to blk1-am -> must NOT double count with blk1
            UpcomingActivity(
                id = "ua1",
                title = "Kotlin Lab (11:30–13:00)",
                durationLabel = "1h 30m",
                progressFraction = 1f,
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.CODE,
                isCompleted = true,
                linkedBlockId = "blk1-am",
                goalId = "g_kotlin"
            )
        )

        val stats = StatsAnalyticsEngine.computeDayAnalytics(
            dateKey = "2026-12-18",
            blocks = blocks,
            activities = activities,
            goalNodes = listOf(studyGoal, kotlinGoal, fitnessGoal)
        )

        // 90 (Kotlin Lab) + 30 (Run) + 60 (Chores) + 30 (Legacy Task) = 210m
        assertEquals(210, stats.totalTrackedMins)
        assertEquals(4, stats.totalEntries)
        assertEquals(1, stats.completedEntries)
        assertEquals("Kotlin Lab", stats.topActivity?.label)
        assertEquals(90, stats.topActivity?.minutes)

        // Goals mode must include ONLY direct existing goals (Kotlin 90m + Fitness 30m = 120m).
        // Parent "Study" must NOT absorb "Kotlin"; "Chores" and deleted goal must remain unlinked.
        assertEquals(120, stats.totalGoalTrackedMins)
        assertEquals(90, stats.unlinkedMinutes)
        assertEquals(2, stats.unlinkedEntriesCount)
        assertEquals(listOf("g_kotlin", "g_fit"), stats.goalItems.map { it.goalNode?.id })
        assertEquals(75f, stats.goalItems[0].percentOfTotal, 0.01f)
        assertEquals(25f, stats.goalItems[1].percentOfTotal, 0.01f)
        assertEquals(BlockIcon.CODE, stats.goalItems[0].icon)
    }

    @Test
    fun jalaliWeekDays_returnsSaturdayThroughFridayInPersian() {
        val anchor = LocalDate.of(2026, 12, 18) // Friday
        val days = StatsAnalyticsEngine.jalaliWeekDays(
            anchorDate = anchor,
            selectedDate = anchor,
            today = anchor,
            dayMinutesMap = mapOf("2026-12-18" to 120)
        )
        assertEquals(7, days.size)
        assertEquals(DayOfWeek.SATURDAY, days.first().date.dayOfWeek)
        assertEquals(DayOfWeek.FRIDAY, days.last().date.dayOfWeek)
        assertEquals("شنبه", days.first().persianWeekday)
        assertEquals("جمعه", days.last().persianWeekday)
        assertTrue(days.last().isSelected)
        assertEquals(120, days.last().totalMinutes)
    }

    @Test
    fun statsScreen_switchesWeekdays_slicesActivitiesAndGoals_andSwitchesAllChartTypes() {
        val day1 = "2026-12-18" // Friday
        val day2 = "2026-12-17" // Thursday
        val goal = GoalNode(id = "g1", title = "Career Growth", parentGoalId = null, level = 1, fillHex = 0xFF9EAFF6L, icon = BlockIcon.CODE)

        var selectedKey by mutableStateOf(day1)
        val blocksByDate = mapOf(
            day1 to listOf(
                ScheduleBlock(id = "b1", period = ClockPeriod.AM, start = "09:00", end = "11:00", label = "Coding", fillHex = 0xFF8ABCE2L, icon = BlockIcon.CODE, goalId = "g1"),
                ScheduleBlock(id = "b2", period = ClockPeriod.PM, start = "14:00", end = "15:00", label = "Walk", fillHex = 0xFF2AC769L, icon = BlockIcon.DUMBBELL, goalId = null)
            ),
            day2 to emptyList()
        )

        composeRule.setContent {
            SketchbookTheme {
                StatsScreen(
                    uiState = WellnessUiState(
                        todayKey = day1,
                        statsSelectedDateKey = selectedKey,
                        statsBlocksByDate = blocksByDate,
                        statsActivitiesByDate = emptyMap(),
                        goalNodes = listOf(goal)
                    ),
                    onSelectStatsDate = { selectedKey = it },
                    onBackHome = {}
                )
            }
        }

        // Jalali Persian weekday selector renders all 7 weekdays
        composeRule.onNodeWithTag("stats_weekday_selector").assertIsDisplayed()
        composeRule.onNodeWithText("شنبه", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("جمعه", useUnmergedTree = true).assertIsDisplayed()

        // Default mode: Activities + Percentage Bar Chart
        composeRule.onNodeWithTag("stats_percent_bar_chart").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Coding", useUnmergedTree = true)[0].assertIsDisplayed()

        // Switch chart types: Pie -> Columns
        composeRule.onNodeWithTag("stats_chart_pie").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_pie_chart").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("stats_chart_column").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_column_chart").performScrollTo().assertIsDisplayed()

        // Toggle slicer to Goals -> aggregates directly linked goal & notes unlinked activity
        composeRule.onNodeWithTag("stats_slice_goals").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Career Growth", useUnmergedTree = true)[0].assertIsDisplayed()
        composeRule.onNodeWithTag("stats_unlinked_note").performScrollTo().assertIsDisplayed()

        // Switch weekday to an empty day -> displays friendly empty state
        composeRule.onNodeWithTag("stats_weekday_$day2").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_empty_state").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun jalaliMonthDates_and_shiftJalaliMonth_handleExactLengthsAndClamping() {
        val shahrivar31 = JalaliCalendar.jalaliToGregorian(1405, 6, 31)
        assertEquals(31, StatsAnalyticsEngine.jalaliMonthDates(shahrivar31).size)

        val mehrClamped = JalaliCalendar.gregorianToJalali(StatsAnalyticsEngine.shiftJalaliMonth(shahrivar31, 1))
        assertEquals(1405, mehrClamped.year)
        assertEquals(7, mehrClamped.month)
        assertEquals(30, mehrClamped.day)
        assertEquals(30, StatsAnalyticsEngine.jalaliMonthDates(mehrClamped.toLocalDate()).size)

        val dey30 = JalaliCalendar.jalaliToGregorian(1405, 10, 30)
        val esfandCommon = JalaliCalendar.gregorianToJalali(StatsAnalyticsEngine.shiftJalaliMonth(dey30, 2))
        assertEquals(1405, esfandCommon.year)
        assertEquals(12, esfandCommon.month)
        assertEquals(29, esfandCommon.day)
        assertEquals(29, StatsAnalyticsEngine.jalaliMonthDates(esfandCommon.toLocalDate()).size)

        val esfandLeap = JalaliCalendar.jalaliToGregorian(1403, 12, 15)
        assertEquals(30, StatsAnalyticsEngine.jalaliMonthDates(esfandLeap).size)
    }

    @Test
    fun computePeriodAnalytics_weeklyAndMonthly_aggregateAccuratelyAcrossDays() {
        val parentGoal = GoalNode(id = "g_parent", title = "Growth", parentGoalId = null, level = 1, fillHex = 0xFF8ABCE2L, icon = BlockIcon.BOOK)
        val childGoal = GoalNode(id = "g_code", title = "Coding", parentGoalId = "g_parent", level = 2, fillHex = 0xFF9EAFF6L, icon = BlockIcon.CODE)
        val healthGoal = GoalNode(id = "g_health", title = "Health", parentGoalId = null, level = 1, fillHex = 0xFF2AC769L, icon = BlockIcon.DUMBBELL)

        // Azar 1405 (30 days): select 21..27 Azar (a Jalali week)
        val anchor = JalaliCalendar.jalaliToGregorian(1405, 9, 25) // week containing Azar 25
        val weekDates = StatsAnalyticsEngine.jalaliWeekDays(anchor, anchor, anchor, emptyMap()).map { it.date }
        val monthDates = StatsAnalyticsEngine.jalaliMonthDates(anchor)
        assertEquals(7, weekDates.size)
        assertEquals(30, monthDates.size)

        val dayInWeekA = weekDates[0].toString() // Saturday
        val dayInWeekB = weekDates[2].toString() // Monday
        val earlierInMonth = JalaliCalendar.jalaliToGregorian(1405, 9, 3).toString() // Azar 3 (week bucket 1)

        val blocksByDate = mapOf(
            // Split AM/PM block (60m + 60m = 120m), linked to childGoal
            dayInWeekA to listOf(
                ScheduleBlock(
                    id = "s1-am",
                    period = ClockPeriod.AM,
                    start = "11:00",
                    end = "12:00",
                    label = "Deep Work",
                    fillHex = 0xFF9EAFF6L,
                    icon = BlockIcon.CODE,
                    isCompleted = true,
                    executionStatus = BlockExecutionStatus.COMPLETED,
                    goalId = "g_code"
                ),
                ScheduleBlock(
                    id = "s1-pm",
                    period = ClockPeriod.PM,
                    start = "12:00",
                    end = "13:00",
                    label = "Deep Work",
                    fillHex = 0xFF9EAFF6L,
                    icon = BlockIcon.CODE,
                    isCompleted = true,
                    executionStatus = BlockExecutionStatus.COMPLETED,
                    goalId = "g_code"
                )
            ),
            // 60m health + 60m unlinked errands = 120m
            dayInWeekB to listOf(
                ScheduleBlock(
                    id = "s2",
                    period = ClockPeriod.PM,
                    start = "17:00",
                    end = "18:00",
                    label = "Workout",
                    fillHex = 0xFF2AC769L,
                    icon = BlockIcon.DUMBBELL,
                    goalId = "g_health"
                ),
                ScheduleBlock(
                    id = "s3",
                    period = ClockPeriod.PM,
                    start = "19:00",
                    end = "20:00",
                    label = "Errands",
                    fillHex = 0xFFF3DFA4L,
                    icon = BlockIcon.COFFEE,
                    goalId = null
                )
            ),
            // Earlier in same Jalali month: 180m Deep Work linked to childGoal
            earlierInMonth to listOf(
                ScheduleBlock(
                    id = "s4",
                    period = ClockPeriod.AM,
                    start = "09:00",
                    end = "12:00",
                    label = "Deep Work",
                    fillHex = 0xFF9EAFF6L,
                    icon = BlockIcon.CODE,
                    isCompleted = true,
                    executionStatus = BlockExecutionStatus.COMPLETED,
                    goalId = "g_code"
                )
            )
        )

        val activitiesByDate = mapOf(
            // Linked to s1-am -> must NOT double-count
            dayInWeekA to listOf(
                UpcomingActivity(
                    id = "ua_linked",
                    title = "Deep Work",
                    durationLabel = "2h",
                    progressFraction = 1f,
                    fillHex = 0xFF9EAFF6L,
                    icon = BlockIcon.CODE,
                    isCompleted = true,
                    linkedBlockId = "s1-am",
                    goalId = "g_code"
                )
            )
        )

        val weekly = StatsAnalyticsEngine.computePeriodAnalytics(
            period = StatsReportPeriod.WEEKLY,
            dates = weekDates,
            selectedDate = anchor,
            today = anchor,
            blocksByDate = blocksByDate,
            activitiesByDate = activitiesByDate,
            goalNodes = listOf(parentGoal, childGoal, healthGoal)
        )
        assertEquals(240, weekly.totalTrackedMins)
        assertEquals(180, weekly.totalGoalTrackedMins)
        assertEquals(60, weekly.unlinkedMinutes)
        assertEquals(1, weekly.unlinkedEntriesCount)
        assertEquals(2, weekly.activeDaysCount)
        assertEquals(2, weekly.goalActiveDaysCount)
        assertEquals(7, weekly.dailyTrendPoints.size)
        assertEquals("Deep Work", weekly.topActivity?.label)
        assertEquals(listOf("g_code", "g_health"), weekly.goalItems.map { it.goalNode?.id })
        assertEquals(34, weekly.averageMinutesPerPeriodDay(com.example.ui.stats.StatsSliceMode.ACTIVITIES))

        val monthly = StatsAnalyticsEngine.computePeriodAnalytics(
            period = StatsReportPeriod.MONTHLY,
            dates = monthDates,
            selectedDate = anchor,
            today = anchor,
            blocksByDate = blocksByDate,
            activitiesByDate = activitiesByDate,
            goalNodes = listOf(parentGoal, childGoal, healthGoal)
        )
        assertEquals(420, monthly.totalTrackedMins)
        assertEquals(360, monthly.totalGoalTrackedMins)
        assertEquals(60, monthly.unlinkedMinutes)
        assertEquals(3, monthly.activeDaysCount)
        assertEquals(30, monthly.dailyTrendPoints.size)
        assertEquals(5, monthly.monthWeekBuckets.size) // 30 days -> weeks 1..5
        assertEquals(180, monthly.monthWeekBuckets[0].totalMinutes)
        assertEquals(180, monthly.monthWeekBuckets[0].goalMinutes)
        assertEquals(earlierInMonth, monthly.peakTrendPointForMode(com.example.ui.stats.StatsSliceMode.ACTIVITIES)?.dateKey)
        assertEquals(300, monthly.topActivity?.minutes)
        assertEquals("Coding", monthly.topGoal?.label)
    }

    @Test
    fun statsScreen_switchesDailyWeeklyMonthly_navigatesMonthAndWeek_andSlicesGoals() {
        val anchor = "2026-12-18" // 27 Azar 1405
        val dayEarlierInWeek = "2026-12-14" // 23 Azar 1405
        val dayEarlierInMonth = "2026-11-24" // 3 Azar 1405
        val goal = GoalNode(id = "g1", title = "Career Growth", parentGoalId = null, level = 1, fillHex = 0xFF9EAFF6L, icon = BlockIcon.CODE)

        var selectedKey by mutableStateOf(anchor)
        var weekShiftDelta = 0
        var monthShiftDelta = 0

        val blocksByDate = mapOf(
            anchor to listOf(
                ScheduleBlock(id = "b1", period = ClockPeriod.AM, start = "09:00", end = "11:00", label = "Coding", fillHex = 0xFF8ABCE2L, icon = BlockIcon.CODE, goalId = "g1"),
                ScheduleBlock(id = "b2", period = ClockPeriod.PM, start = "14:00", end = "15:00", label = "Walk", fillHex = 0xFF2AC769L, icon = BlockIcon.DUMBBELL, goalId = null)
            ),
            dayEarlierInWeek to listOf(
                ScheduleBlock(id = "b3", period = ClockPeriod.AM, start = "10:00", end = "11:00", label = "Coding", fillHex = 0xFF8ABCE2L, icon = BlockIcon.CODE, goalId = "g1")
            ),
            dayEarlierInMonth to listOf(
                ScheduleBlock(id = "b4", period = ClockPeriod.AM, start = "08:00", end = "10:00", label = "Design", fillHex = 0xFFF09184L, icon = BlockIcon.BOOK, goalId = "g1")
            )
        )

        composeRule.setContent {
            SketchbookTheme {
                StatsScreen(
                    uiState = WellnessUiState(
                        todayKey = anchor,
                        statsSelectedDateKey = selectedKey,
                        statsBlocksByDate = blocksByDate,
                        statsActivitiesByDate = emptyMap(),
                        goalNodes = listOf(goal)
                    ),
                    onSelectStatsDate = { selectedKey = it },
                    onShiftStatsWeek = { delta ->
                        weekShiftDelta += delta
                        selectedKey = LocalDate.parse(selectedKey).plusWeeks(delta.toLong()).toString()
                    },
                    onShiftStatsMonth = { delta ->
                        monthShiftDelta += delta
                        selectedKey = StatsAnalyticsEngine.shiftJalaliMonth(LocalDate.parse(selectedKey), delta).toString()
                    },
                    onJumpStatsToToday = { selectedKey = anchor },
                    onBackHome = {}
                )
            }
        }

        // Switch to Weekly
        composeRule.onNodeWithTag("stats_period_weekly").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_weekly_trend_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Weekly Activity Breakdown", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("stats_prev_week_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(-1, weekShiftDelta)
        composeRule.onNodeWithTag("stats_jump_today_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Toggle Goals in Weekly mode
        composeRule.onNodeWithTag("stats_slice_goals").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Weekly Goal Breakdown", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Career Growth", useUnmergedTree = true)[0].performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("stats_unlinked_note").performScrollTo().assertIsDisplayed()

        // Switch to Monthly
        composeRule.onNodeWithTag("stats_period_monthly").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stats_monthly_trend_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("stats_monthly_trend_canvas").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Monthly Goal Breakdown", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        // Switch back to Activities in Monthly mode -> includes "Design" from earlier in the month
        composeRule.onNodeWithTag("stats_slice_activities").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Monthly Activity Breakdown", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Design", useUnmergedTree = true)[0].performScrollTo().assertIsDisplayed()

        // Navigate to previous Jalali month (empty)
        composeRule.onNodeWithTag("stats_prev_month_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(-1, monthShiftDelta)
        composeRule.onNodeWithTag("stats_empty_state").performScrollTo().assertIsDisplayed()
    }
}

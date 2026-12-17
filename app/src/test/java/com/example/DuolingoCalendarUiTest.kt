package com.example

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.calendar.CalendarPathBuilder
import com.example.calendar.DateCompletionStatus
import com.example.calendar.DaySummary
import com.example.calendar.JalaliCalendar
import com.example.ui.components.CalendarDayNodeVisual
import com.example.ui.components.DayVisualTier
import com.example.ui.components.classifyDayVisualTier
import com.example.ui.components.computeElectricRippleOffset
import com.example.ui.screens.MonthlyCalendarPathScreen
import com.example.ui.screens.computeCurvedPathHorizontalBias
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.math.PI

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class DuolingoCalendarUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun electricRippleOffset_isStrictlyPeriodicWithZeroFrameSeam() {
        val sampleAngles = listOf(0.0, 0.37, PI / 2.0, PI, 4.21, 2.0 * PI)
        sampleAngles.forEach { angle ->
            val atStart = computeElectricRippleOffset(angle, 0f)
            val atEnd = computeElectricRippleOffset(angle, 1f)
            val atWrap = computeElectricRippleOffset(angle, 2f)
            assertEquals("Phase 0 and 1 must match seamlessly at angle=$angle", atStart, atEnd, 1e-5f)
            assertEquals("Phase 0 and 2 must match seamlessly at angle=$angle", atStart, atWrap, 1e-5f)
        }

        // Closed circumference continuity: angle 0 == 2*PI at any animation phase
        listOf(0f, 0.17f, 0.5f, 0.83f).forEach { phase ->
            assertEquals(
                computeElectricRippleOffset(0.0, phase),
                computeElectricRippleOffset(2.0 * PI, phase),
                1e-5f
            )
        }
    }

    @Test
    fun curvedPathHorizontalBias_oscillatesLeftAndRightSmoothlyAcrossMonth() {
        val start = LocalDate.of(2026, 12, 10)
        val biases = (0 until 16).map { offset ->
            computeCurvedPathHorizontalBias(start.plusDays(offset.toLong()))
        }
        assertTrue("Expected negative (left) curve positions", biases.any { it < -0.5f })
        assertTrue("Expected positive (right) curve positions", biases.any { it > 0.5f })

        // Smoothness: adjacent days should not teleport from extreme left to extreme right
        for (i in 0 until biases.lastIndex) {
            val step = kotlin.math.abs(biases[i + 1] - biases[i])
            assertTrue("Step between day $i and ${i + 1} too abrupt: $step", step < 0.85f)
        }
    }

    @Test
    fun visualTierClassification_distinguishesPastPresentAndFuture() {
        assertEquals(DayVisualTier.TODAY, classifyDayVisualTier(isToday = true, status = DateCompletionStatus.IN_PROGRESS))
        assertEquals(DayVisualTier.PAST, classifyDayVisualTier(isToday = false, status = DateCompletionStatus.COMPLETED))
        assertEquals(DayVisualTier.PAST, classifyDayVisualTier(isToday = false, status = DateCompletionStatus.IN_PROGRESS))
        assertEquals(DayVisualTier.PAST, classifyDayVisualTier(isToday = false, status = DateCompletionStatus.EMPTY))
        assertEquals(DayVisualTier.FUTURE, classifyDayVisualTier(isToday = false, status = DateCompletionStatus.PLANNED_FUTURE))
        assertEquals(DayVisualTier.FUTURE, classifyDayVisualTier(isToday = false, status = DateCompletionStatus.FUTURE))
    }

    @Test
    fun monthlyCalendarPath_displaysOnlyWeekdayAndDayNumberInsideButtonsAndPreservesSelection() {
        // 2026-12-13 = Sunday (یکشنبه) 22 Azar 1405
        val today = LocalDate.of(2026, 12, 13)
        val yesterday = today.minusDays(1) // شنبه ۲۱
        val tomorrow = today.plusDays(1)   // دوشنبه ۲۳
        val dates = listOf(yesterday, today, tomorrow)

        val entries = CalendarPathBuilder.buildPathEntries(
            loadedDates = dates,
            today = today,
            summaries = mapOf(
                yesterday.toString() to DaySummary(yesterday.toString(), totalActivities = 2, completedActivities = 2),
                today.toString() to DaySummary(today.toString(), totalActivities = 3, completedActivities = 1),
                tomorrow.toString() to DaySummary(tomorrow.toString(), totalActivities = 1, completedActivities = 0)
            ),
            hasReachedNewYearBoundary = false,
            nextJalaliYear = 1406
        )
        val jToday = JalaliCalendar.gregorianToJalali(today)
        val uiState = WellnessUiState(
            todayKey = today.toString(),
            todayJalaliHeader = jToday.formatPersianHeader(),
            visibleJalaliYear = jToday.year,
            visibleJalaliMonth = jToday.month,
            visibleMonthYearLabel = jToday.formatMonthYearPersian(),
            calendarPathEntries = entries,
            loadedDatesCount = dates.size
        )

        var selectedDate: LocalDate? = null
        composeTestRule.setContent {
            SketchbookTheme {
                val listState = rememberLazyListState()
                MonthlyCalendarPathScreen(
                    uiState = uiState,
                    listState = listState,
                    userAvatarModel = null,
                    onSelectDate = { selectedDate = it },
                    onNavigateMonth = {},
                    onJumpToToday = {},
                    onLoadMoreForward = {},
                    onLoadEarlierDays = {},
                    onContinueBeyondNewYear = {},
                    onVisibleMonthDateChanged = {},
                    onOpenProfile = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Pure white root and no road graphics
        composeTestRule.onNodeWithTag("calendar_pure_white_root").assertIsDisplayed()
        composeTestRule.onNodeWithTag("calendar_road_canvas").assertDoesNotExist()

        // Only weekday + Persian day number appear inside each circular day button
        composeTestRule.onNodeWithText("شنبه", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("۲۱", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("یکشنبه", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("۲۲", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("دوشنبه", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("۲۳", useUnmergedTree = true).assertIsDisplayed()

        // Extra under-button clutter labels removed
        composeTestRule.onNodeWithText("شنبه ۲۱", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("۱ برنامه", useUnmergedTree = true).assertDoesNotExist()

        // Clicking a day node preserves existing navigation callback
        composeTestRule.onNodeWithTag("calendar_day_$tomorrow").performClick()
        composeTestRule.waitForIdle()
        assertEquals(tomorrow, selectedDate)
    }

    @Test
    fun calendarDayNodeVisual_rendersCurrentDayWithElectricPhasesCleanly() {
        composeTestRule.setContent {
            SketchbookTheme {
                CalendarDayNodeVisual(
                    weekdayName = "یکشنبه",
                    dayNumberText = "۲۲",
                    isToday = true,
                    status = DateCompletionStatus.IN_PROGRESS,
                    electricPhaseOverride = 0.35f
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("یکشنبه").assertIsDisplayed()
        composeTestRule.onNodeWithText("۲۲").assertIsDisplayed()
    }
}

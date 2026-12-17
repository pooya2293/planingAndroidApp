package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.example.calendar.JalaliCalendar
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.GoalItem
import com.example.data.model.QuickLogKind
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.ui.screens.HomeDashboardScreen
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CompactClockPageUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleState(): WellnessUiState {
        val date = LocalDate.of(2026, 12, 13)
        val jalaliHeader = JalaliCalendar.gregorianToJalali(date).formatPersianHeader()
        return WellnessUiState(
            selectedDateKey = date.toString(),
            selectedJalaliHeader = jalaliHeader,
            formattedDate = "Sun, 13 Dec 2026",
            nowHours24 = 10,
            nowMinutes = 15,
            nowMins24 = 10 * 60 + 15,
            isPmCoinSide = false,
            amBlocks = listOf(
                ScheduleBlock(
                    id = "b1",
                    period = ClockPeriod.AM,
                    start = "09:00",
                    end = "11:00",
                    label = "Deep Work",
                    fillHex = 0xFF8DA4D0,
                    icon = BlockIcon.CODE
                )
            ),
            upcomingActivities = listOf(
                UpcomingActivity(
                    id = "a1",
                    title = "Deep Work",
                    durationLabel = "2h",
                    progressFraction = 0.5f,
                    fillHex = 0xFF8DA4D0,
                    icon = BlockIcon.CODE,
                    isCompleted = false
                )
            ),
            goals = listOf(
                GoalItem("g1", "Sleep", 80, 0xFF9EAFF6, BlockIcon.SLEEP),
                GoalItem("g2", "Focus", 60, 0xFF7BB9F8, BlockIcon.CODE),
                GoalItem("g3", "Read", 45, 0xFFF6C24E, BlockIcon.BOOK),
                GoalItem("g4", "Move", 90, 0xFF2AC769, BlockIcon.DUMBBELL)
            )
        )
    }

    @Test
    fun clockPage_fitsSingleScreen_showsJalaliHeader_bottomRightFlipButton_andNoQuickLogStrip() {
        val state = sampleState()
        var flipClicks = 0

        composeTestRule.setContent {
            SketchbookTheme {
                // Simulate phone content area inside Scaffold (excluding status bar + bottom nav)
                Box(modifier = Modifier.width(411.dp).height(760.dp)) {
                    HomeDashboardScreen(
                        uiState = state,
                        onOpenProfile = {},
                        onBackToCalendar = {},
                        onToggleCoinFlip = { flipClicks++ },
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
        }
        composeTestRule.waitForIdle()

        // 1. Top calendar back button removed; Jalali date shown instead of Gregorian
        composeTestRule.onNodeWithTag("back_to_calendar_button").assertDoesNotExist()
        composeTestRule.onNodeWithText("تقویم ماهانه").assertDoesNotExist()
        composeTestRule.onNodeWithText(state.selectedJalaliHeader).assertIsDisplayed()
        composeTestRule.onNodeWithText("Sun, 13 Dec 2026").assertDoesNotExist()

        // 2. Three quick-log buttons below activities removed
        composeTestRule.onNodeWithTag("quick_log_${QuickLogKind.WATER.id}").assertDoesNotExist()
        composeTestRule.onNodeWithTag("quick_log_${QuickLogKind.CAFFEINE.id}").assertDoesNotExist()
        composeTestRule.onNodeWithTag("quick_log_${QuickLogKind.CIG.id}").assertDoesNotExist()
        composeTestRule.onNodeWithTag("customize_quick_logs_button").assertDoesNotExist()

        // 3. Minimal circular flip button sits inside the bottom-right corner of the clock
        val clockBounds = composeTestRule.onNodeWithTag("analog_clock_am").fetchSemanticsNode().boundsInRoot
        val flipBounds = composeTestRule.onNodeWithTag("coin_flip_pill").fetchSemanticsNode().boundsInRoot
        assertTrue("Flip button should sit in right half of clock", flipBounds.center.x > clockBounds.center.x)
        assertTrue("Flip button should sit in bottom half of clock", flipBounds.center.y > clockBounds.center.y)
        assertTrue("Flip button should remain compact", flipBounds.width <= clockBounds.width * 0.35f)

        composeTestRule.onNodeWithTag("coin_flip_pill").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, flipClicks)

        // 4. Activities, pager, and pagination dots all fit on one screen within 760dp viewport
        composeTestRule.onNodeWithText("Upcoming Activities").assertIsDisplayed()
        composeTestRule.onNodeWithTag("activities_goals_pager").assertIsDisplayed()
        val dotsBounds = composeTestRule.onNodeWithTag("pager_pagination_dots").fetchSemanticsNode().boundsInRoot
        composeTestRule.onNodeWithTag("pager_pagination_dots").assertIsDisplayed()
        composeTestRule.onNodeWithTag("slider_dot_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("slider_dot_1").assertIsDisplayed()
        assertTrue("Bottom dots ($dotsBounds) must fit inside single screen", dotsBounds.bottom > 0f)
    }

    @Test
    fun clockPage_horizontalPagerSwipesBetweenActivitiesAndYourGoalsAndUpdatesDots() {
        val state = sampleState()
        var updatedGoalPercent = -1

        composeTestRule.setContent {
            SketchbookTheme {
                Box(modifier = Modifier.width(360.dp).height(640.dp)) {
                    HomeDashboardScreen(
                        uiState = state,
                        onOpenProfile = {},
                        onBackToCalendar = {},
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
                        onUpdateGoalPercent = { _, pct -> updatedGoalPercent = pct }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Initially on Page 0 (Upcoming Activities): dot 0 is wider than dot 1
        composeTestRule.onNodeWithText("Upcoming Activities").assertIsDisplayed()
        val dot0InitialWidth = composeTestRule.onNodeWithTag("slider_dot_0").fetchSemanticsNode().boundsInRoot.width
        val dot1InitialWidth = composeTestRule.onNodeWithTag("slider_dot_1").fetchSemanticsNode().boundsInRoot.width
        assertTrue("Active dot 0 should be wider than inactive dot 1", dot0InitialWidth > dot1InitialWidth)

        // Swipe left on pager -> smoothly switches to Page 1 (Your Goals)
        composeTestRule.onNodeWithTag("activities_goals_pager").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Your Goals").assertIsDisplayed()
        val dot0AfterSwipeWidth = composeTestRule.onNodeWithTag("slider_dot_0").fetchSemanticsNode().boundsInRoot.width
        val dot1AfterSwipeWidth = composeTestRule.onNodeWithTag("slider_dot_1").fetchSemanticsNode().boundsInRoot.width
        assertTrue("Active dot 1 should now be wider than inactive dot 0", dot1AfterSwipeWidth > dot0AfterSwipeWidth)

        // Tap a goal item inside Page 1 to verify Goals interactions still work
        composeTestRule.onNodeWithTag("goal_item_g1").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Save").performClick()
        composeTestRule.waitForIdle()
        assertEquals(80, updatedGoalPercent)

        // Swipe right on pager -> returns cleanly to Upcoming Activities
        composeTestRule.onNodeWithTag("activities_goals_pager").performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Upcoming Activities").assertIsDisplayed()
    }
}

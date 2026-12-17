package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.icons.CachedSvgRecord
import com.example.icons.IconRemoteDataSource
import com.example.icons.IconSearchRepository
import com.example.ui.components.EditActivityDialog
import com.example.ui.components.InlineAddActivityForm
import com.example.ui.components.formatTime12Label
import com.example.ui.components.from12HourParts
import com.example.ui.components.to12HourParts
import com.example.ui.theme.SketchbookTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class TimeWheelPickerUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val offlineIconRepo = IconSearchRepository(
        remoteDataSource = object : IconRemoteDataSource {
            override suspend fun search(keyword: String, limit: Int): List<String> = emptyList()
            override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> = emptyMap()
        }
    )

    @Test
    fun time12Conversion_roundTripsAcrossAmPmNoonAndMidnightEnd() {
        // Midnight start -> 12:00 AM
        val midnightStart = to12HourParts(0)
        assertEquals(12, midnightStart.hour12)
        assertEquals(0, midnightStart.minute)
        assertEquals(false, midnightStart.isPm)
        assertEquals(0, from12HourParts(12, 0, isPm = false, isEndTime = false, startMins24 = 0))

        // Noon -> 12:00 PM
        val noon = to12HourParts(12 * 60)
        assertEquals(12, noon.hour12)
        assertEquals(0, noon.minute)
        assertEquals(true, noon.isPm)
        assertEquals(720, from12HourParts(12, 0, isPm = true))

        // 17:35 -> 05:35 PM
        val evening = to12HourParts(17 * 60 + 35)
        assertEquals(5, evening.hour12)
        assertEquals(35, evening.minute)
        assertEquals(true, evening.isPm)
        assertEquals(17 * 60 + 35, from12HourParts(5, 35, isPm = true))
        assertEquals("05:35 PM", formatTime12Label(17 * 60 + 35))

        // 24:00 end-of-day -> 12:00 AM and converts back to 1440 when startMins24 > 0
        val eod = to12HourParts(1440)
        assertEquals(12, eod.hour12)
        assertEquals(0, eod.minute)
        assertEquals(false, eod.isPm)
        assertEquals(1440, from12HourParts(12, 0, isPm = false, isEndTime = true, startMins24 = 22 * 60))
    }

    @Test
    fun editActivityDialog_replacesStepperButtonsWithWheelPickers_andSavesIndependentScrollChanges() {
        val activity = UpcomingActivity(
            id = "a1",
            title = "Study Session",
            durationLabel = "1h",
            progressFraction = 0f,
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.BOOK,
            isCompleted = false,
            linkedBlockId = "b1"
        )
        val block = ScheduleBlock(
            id = "b1",
            period = ClockPeriod.AM,
            start = "09:15",
            end = "10:30",
            label = "Study Session",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.BOOK
        )

        var savedStart = ""
        var savedEnd = ""

        composeTestRule.setContent {
            SketchbookTheme {
                EditActivityDialog(
                    activity = activity,
                    linkedBlocks = listOf(block),
                    onSave = { _, s, e, _, _ ->
                        savedStart = s
                        savedEnd = e
                    },
                    onDelete = {},
                    onDismiss = {},
                    iconRepository = offlineIconRepo
                )
            }
        }
        composeTestRule.waitForIdle()

        // Old stepper buttons must not exist
        composeTestRule.onNodeWithTag("edit_start_minus_1h").assertDoesNotExist()
        composeTestRule.onNodeWithTag("edit_start_minus_15m").assertDoesNotExist()
        composeTestRule.onNodeWithTag("edit_start_plus_15m").assertDoesNotExist()
        composeTestRule.onNodeWithTag("edit_start_plus_1h").assertDoesNotExist()
        composeTestRule.onNodeWithTag("edit_end_minus_1h").assertDoesNotExist()
        composeTestRule.onNodeWithTag("edit_end_plus_1h").assertDoesNotExist()

        // Start & End wheel cards, independent hour/minute wheels, and AM/PM selectors are displayed
        composeTestRule.onNodeWithTag("edit_start_wheel_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_end_wheel_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_start_hour_wheel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_start_minute_wheel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_start_am_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_start_pm_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_end_hour_wheel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_end_minute_wheel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_end_am_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_end_pm_button").assertIsDisplayed()

        // Initial badges reflect 09:15 AM and 10:30 AM
        composeTestRule.onNodeWithText("09:15 AM").assertIsDisplayed()
        composeTestRule.onNodeWithText("10:30 AM").assertIsDisplayed()

        // Scroll Start hour wheel and minute wheel independently
        composeTestRule.onNodeWithTag("edit_start_hour_wheel").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("edit_start_minute_wheel").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()

        // Switch Start to PM (which automatically bumps End past Start to keep valid duration)
        composeTestRule.onNodeWithTag("edit_start_pm_button").performClick()
        composeTestRule.waitForIdle()

        // Scroll End minute wheel independently
        composeTestRule.onNodeWithTag("edit_end_minute_wheel").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("edit_activity_save_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertNotEquals("", savedStart)
        assertNotEquals("", savedEnd)
        assertNotEquals("09:15", savedStart)
        // Start was moved to PM so savedStart hour >= 12
        val startHour24 = savedStart.substringBefore(":").toInt()
        val endHour24 = savedEnd.substringBefore(":").toInt()
        assertEquals(true, startHour24 >= 12)
        assertEquals(true, endHour24 >= 12)
    }

    @Test
    fun inlineAddActivityForm_usesWheelPickersWithoutOldStepperButtons_andSubmitsSelectedTime() {
        var submittedTitle = ""
        var submittedStart = ""
        var submittedEnd = ""

        composeTestRule.setContent {
            SketchbookTheme {
                InlineAddActivityForm(
                    testTagPrefix = "new",
                    onCancel = {},
                    onSubmit = { title, start, end, _, _ ->
                        submittedTitle = title
                        submittedStart = start
                        submittedEnd = end
                    },
                    iconRepository = offlineIconRepo
                )
            }
        }
        composeTestRule.waitForIdle()

        // Old stepper buttons removed
        composeTestRule.onNodeWithTag("new_start_minus_1h").assertDoesNotExist()
        composeTestRule.onNodeWithTag("new_start_plus_15m").assertDoesNotExist()
        composeTestRule.onNodeWithTag("new_end_minus_1h").assertDoesNotExist()
        composeTestRule.onNodeWithTag("new_end_plus_15m").assertDoesNotExist()

        // Wheel pickers visible with default 03:00 PM - 03:45 PM
        composeTestRule.onNodeWithTag("new_start_wheel_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("new_end_wheel_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("03:00 PM").assertIsDisplayed()
        composeTestRule.onNodeWithText("03:45 PM").assertIsDisplayed()

        // Toggle Start & End to AM cleanly
        composeTestRule.onNodeWithTag("new_start_am_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("new_end_am_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("03:00 AM").assertIsDisplayed()
        composeTestRule.onNodeWithText("03:45 AM").assertIsDisplayed()

        // Enter title and submit
        composeTestRule.onNodeWithTag("new_activity_title_input").performTextInput("Morning Run")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("submit_new_activity").performClick()
        composeTestRule.waitForIdle()

        assertEquals("Morning Run", submittedTitle)
        assertEquals("03:00", submittedStart)
        assertEquals("03:45", submittedEnd)
    }
}

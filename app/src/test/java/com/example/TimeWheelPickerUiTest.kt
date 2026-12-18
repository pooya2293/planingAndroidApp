package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import java.time.LocalTime
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
import com.example.data.model.toMins24
import com.example.ui.components.EditActivityDialog
import com.example.ui.components.InlineAddActivityForm
import com.example.ui.components.TimeWheelPickerCard
import com.example.ui.components.currentLocalTimeMins24
import com.example.ui.components.formatTime12Label
import com.example.ui.components.from12HourParts
import com.example.ui.components.to12HourParts
import com.example.ui.theme.SketchbookTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

        val nowMins = currentLocalTimeMins24()
        val expectedEndMins = (nowMins + 45).coerceIn(nowMins + 1, 1440)
        val startWasPm = nowMins >= 12 * 60
        val endWasPm = expectedEndMins in (12 * 60)..1439

        // Wheel pickers visible and initialized to device current local time (+45m end)
        composeTestRule.onNodeWithTag("new_start_wheel_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("new_end_wheel_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("new_start_time_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("new_end_time_badge").assertIsDisplayed()
        if (startWasPm) {
            composeTestRule.onNodeWithTag("new_start_pm_button").assertIsSelected()
        } else {
            composeTestRule.onNodeWithTag("new_start_am_button").assertIsSelected()
        }
        composeTestRule.onNodeWithText(formatTime12Label(nowMins)).assertIsDisplayed()
        composeTestRule.onNodeWithText(formatTime12Label(expectedEndMins)).assertIsDisplayed()

        // Toggle Start & End to opposite AM/PM period cleanly
        if (startWasPm) {
            composeTestRule.onNodeWithTag("new_start_am_button").performClick()
        } else {
            composeTestRule.onNodeWithTag("new_start_pm_button").performClick()
        }
        composeTestRule.waitForIdle()
        if (endWasPm) {
            composeTestRule.onNodeWithTag("new_end_am_button").performClick()
        } else {
            composeTestRule.onNodeWithTag("new_end_pm_button").performClick()
        }
        composeTestRule.waitForIdle()

        // Enter title and submit
        composeTestRule.onNodeWithTag("new_activity_title_input").performTextInput("Morning Run")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("submit_new_activity").performClick()
        composeTestRule.waitForIdle()

        assertEquals("Morning Run", submittedTitle)
        assertTrue(submittedStart.isNotEmpty())
        assertTrue(submittedEnd.isNotEmpty())
        assertTrue(toMins24(submittedEnd) > toMins24(submittedStart))
    }

    @Test
    fun time12Conversion_handlesFullDayMidnightToNoonToMidnightBoundaries() {
        assertEquals("11:59 PM", formatTime12Label(23 * 60 + 59))
        assertEquals("12:00 AM", formatTime12Label(0))
        assertEquals("12:01 AM", formatTime12Label(1))
        assertEquals("12:59 AM", formatTime12Label(59))
        assertEquals("01:00 AM", formatTime12Label(60))
        assertEquals("11:59 AM", formatTime12Label(11 * 60 + 59))
        assertEquals("12:00 PM", formatTime12Label(12 * 60))
        assertEquals("12:01 PM", formatTime12Label(12 * 60 + 1))
        assertEquals("01:00 PM", formatTime12Label(13 * 60))
        assertEquals("12:00 AM", formatTime12Label(1440))
    }

    @Test
    fun timeWheelPickerCard_transitionsCleanlyAcrossMidnightTo12Am_andNoonTo12Pm() {
        var externalMins by mutableIntStateOf(15 * 60 + 30) // 03:30 PM
        val emittedChanges = mutableListOf<Int>()

        composeTestRule.setContent {
            SketchbookTheme {
                TimeWheelPickerCard(
                    label = "Start",
                    totalMins24 = externalMins,
                    accentColor = Color(0xFF8ABCE2L),
                    testTagPrefix = "day_rollover",
                    onTimeChanged = {
                        emittedChanges += it
                        externalMins = it
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Initially 03:30 PM
        composeTestRule.onNodeWithText("03:30 PM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("day_rollover_pm_button").assertIsSelected()
        composeTestRule.onNodeWithTag("day_rollover_am_button").assertIsNotSelected()

        // Transition directly to 00:00 (midnight new day) -> must settle at 12:00 AM without spurious callbacks
        externalMins = 0
        composeTestRule.waitForIdle()

        assertTrue(
            "Expected no spurious onTimeChanged callbacks during programmatic midnight reset, got $emittedChanges",
            emittedChanges.isEmpty()
        )
        assertEquals(0, externalMins)
        composeTestRule.onNodeWithText("12:00 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("day_rollover_am_button").assertIsSelected()
        composeTestRule.onNodeWithTag("day_rollover_pm_button").assertIsNotSelected()

        // Progress after midnight until noon: AM must remain selected
        externalMins = 1
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("12:01 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("day_rollover_am_button").assertIsSelected()
        composeTestRule.onNodeWithTag("day_rollover_pm_button").assertIsNotSelected()

        externalMins = 11 * 60 + 59
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("11:59 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("day_rollover_am_button").assertIsSelected()
        composeTestRule.onNodeWithTag("day_rollover_pm_button").assertIsNotSelected()

        // Exactly 12:00 noon -> must switch to PM
        externalMins = 12 * 60
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("12:00 PM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("day_rollover_pm_button").assertIsSelected()
        composeTestRule.onNodeWithTag("day_rollover_am_button").assertIsNotSelected()

        // Midnight transition from 11:59 PM (1439) -> 00:00 (0)
        externalMins = 23 * 60 + 59
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("11:59 PM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("day_rollover_pm_button").assertIsSelected()

        externalMins = 0
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("12:00 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("day_rollover_am_button").assertIsSelected()
        composeTestRule.onNodeWithTag("day_rollover_pm_button").assertIsNotSelected()
        assertTrue(emittedChanges.isEmpty())
    }

    @Test
    fun inlineAddActivityForm_manualSelectionOf0000Midnight_updatesAmPmAndSubmitsCorrectly() {
        var submittedStart = ""
        var submittedEnd = ""

        composeTestRule.setContent {
            SketchbookTheme {
                InlineAddActivityForm(
                    testTagPrefix = "manual_midnight",
                    onCancel = {},
                    onSubmit = { _, start, end, _, _ ->
                        submittedStart = start
                        submittedEnd = end
                    },
                    iconRepository = offlineIconRepo
                )
            }
        }
        composeTestRule.waitForIdle()

        // Ensure Start & End are in PM so toggling End to AM tests 12:00 AM (24:00) end-of-day
        composeTestRule.onNodeWithTag("manual_midnight_start_pm_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("manual_midnight_end_pm_button").performClick()
        composeTestRule.waitForIdle()

        // First test End picker reaching 12:00 AM (24:00) when Start is in PM
        composeTestRule.onNodeWithTag("manual_midnight_end_am_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("12:00 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("manual_midnight_end_am_button").assertIsSelected()
        composeTestRule.onNodeWithTag("manual_midnight_end_pm_button").assertIsNotSelected()

        // Now manually set Start to 00:00 (12:00 AM): toggle Start to AM, scroll hour wheel to 12
        composeTestRule.onNodeWithTag("manual_midnight_start_am_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("manual_midnight_start_hour_wheel").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()
        // Scroll cleanly to an item labeled "12" inside the Start hour wheel and tap it if needed
        composeTestRule.onNodeWithTag("manual_midnight_start_hour_wheel")
            .performScrollToNode(hasText("12"))
        composeTestRule.waitForIdle()

        // Also explicitly verify manual submission in InlineAddActivityForm with End = 12:00 AM (24:00)
        composeTestRule.onNodeWithTag("manual_midnight_activity_title_input").performTextInput("Late Night")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("submit_manual_midnight_activity").performClick()
        composeTestRule.waitForIdle()
        assertEquals("24:00", submittedEnd)
        assertTrue(submittedStart.isNotEmpty())
    }

    @Test
    fun timeWheelPickerCard_togglingAmAtNoonSelects0000Midnight1200Am() {
        var startMins by mutableIntStateOf(12 * 60) // 12:00 PM

        composeTestRule.setContent {
            SketchbookTheme {
                val mins = remember { mutableIntStateOf(12 * 60) }
                TimeWheelPickerCard(
                    label = "Start",
                    totalMins24 = mins.intValue,
                    accentColor = Color(0xFF8ABCE2L),
                    testTagPrefix = "manual_0000",
                    onTimeChanged = {
                        mins.intValue = it
                        startMins = it
                    }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("12:00 PM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("manual_0000_pm_button").assertIsSelected()
        composeTestRule.onNodeWithTag("manual_0000_am_button").assertIsNotSelected()

        composeTestRule.onNodeWithTag("manual_0000_am_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, startMins)
        composeTestRule.onNodeWithText("12:00 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("manual_0000_am_button").assertIsSelected()
        composeTestRule.onNodeWithTag("manual_0000_pm_button").assertIsNotSelected()
    }

    @Test
    fun timeWheelPickerCard_autoSyncsAcrossMinuteHourNoonAndMidnightRollovers() {
        var fakeNow = LocalTime.of(11, 58, 59, 950_000_000)
        var pickerMins by mutableIntStateOf(0)

        composeTestRule.setContent {
            SketchbookTheme {
                TimeWheelPickerCard(
                    label = "Start",
                    totalMins24 = pickerMins,
                    accentColor = Color(0xFF8ABCE2L),
                    testTagPrefix = "live_sync",
                    syncWithCurrentTime = true,
                    currentTimeProvider = { fakeNow },
                    onTimeChanged = { pickerMins = it }
                )
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(11 * 60 + 58, pickerMins)
        composeTestRule.onNodeWithText("11:58 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_sync_am_button").assertIsSelected()

        // Minute rollover: 11:58 AM -> 11:59 AM
        fakeNow = LocalTime.of(11, 59, 59, 950_000_000)
        composeTestRule.mainClock.advanceTimeBy(150L)
        composeTestRule.waitForIdle()
        assertEquals(11 * 60 + 59, pickerMins)
        composeTestRule.onNodeWithText("11:59 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_sync_am_button").assertIsSelected()

        // Noon rollover (hour + minute + AM->PM): 11:59 AM -> 12:00 PM
        fakeNow = LocalTime.of(12, 0, 59, 950_000_000)
        composeTestRule.mainClock.advanceTimeBy(150L)
        composeTestRule.waitForIdle()
        assertEquals(12 * 60, pickerMins)
        composeTestRule.onNodeWithText("12:00 PM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_sync_pm_button").assertIsSelected()
        composeTestRule.onNodeWithTag("live_sync_am_button").assertIsNotSelected()

        // Midnight rollover (hour + minute + PM->AM): 11:59 PM -> 12:00 AM
        fakeNow = LocalTime.of(23, 59, 59, 950_000_000)
        composeTestRule.mainClock.advanceTimeBy(150L)
        composeTestRule.waitForIdle()
        assertEquals(23 * 60 + 59, pickerMins)
        composeTestRule.onNodeWithText("11:59 PM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_sync_pm_button").assertIsSelected()

        fakeNow = LocalTime.of(0, 0, 59, 950_000_000)
        composeTestRule.mainClock.advanceTimeBy(150L)
        composeTestRule.waitForIdle()
        assertEquals(0, pickerMins)
        composeTestRule.onNodeWithText("12:00 AM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_sync_am_button").assertIsSelected()
        composeTestRule.onNodeWithTag("live_sync_pm_button").assertIsNotSelected()
    }

    @Test
    fun timeWheelPickerCard_stopsAutoSyncAfterManualChange_andResetsWhenReopened() {
        var fakeNow = LocalTime.of(10, 15, 59, 950_000_000)
        var showPicker by mutableStateOf(true)
        var pickerMins by mutableIntStateOf(10 * 60 + 15)
        var manualStops = 0

        composeTestRule.setContent {
            SketchbookTheme {
                if (showPicker) {
                    TimeWheelPickerCard(
                        label = "Start",
                        totalMins24 = pickerMins,
                        accentColor = Color(0xFF8ABCE2L),
                        testTagPrefix = "manual_override",
                        syncWithCurrentTime = true,
                        currentTimeProvider = { fakeNow },
                        onManualInteraction = { manualStops++ },
                        onTimeChanged = { pickerMins = it }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("10:15 AM").assertIsDisplayed()

        // User manually switches AM -> PM (22:15)
        composeTestRule.onNodeWithTag("manual_override_pm_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(22 * 60 + 15, pickerMins)
        assertEquals(1, manualStops)
        composeTestRule.onNodeWithText("10:15 PM").assertIsDisplayed()

        // Advance phone clock several minutes; user's manual time must NOT be overwritten
        fakeNow = LocalTime.of(10, 18, 59, 950_000_000)
        composeTestRule.mainClock.advanceTimeBy(500L)
        composeTestRule.waitForIdle()
        assertEquals(22 * 60 + 15, pickerMins)
        composeTestRule.onNodeWithText("10:15 PM").assertIsDisplayed()

        // Close and reopen picker -> re-enables auto-sync and initializes with latest phone time
        showPicker = false
        composeTestRule.waitForIdle()
        fakeNow = LocalTime.of(14, 22, 59, 950_000_000)
        showPicker = true
        composeTestRule.waitForIdle()

        assertEquals(14 * 60 + 22, pickerMins)
        composeTestRule.onNodeWithText("02:22 PM").assertIsDisplayed()

        // And subsequent clock tick updates automatically again
        fakeNow = LocalTime.of(14, 23, 59, 950_000_000)
        composeTestRule.mainClock.advanceTimeBy(150L)
        composeTestRule.waitForIdle()
        assertEquals(14 * 60 + 23, pickerMins)
        composeTestRule.onNodeWithText("02:23 PM").assertIsDisplayed()
    }
}

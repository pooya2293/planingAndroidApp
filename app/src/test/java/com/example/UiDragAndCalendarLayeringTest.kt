package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.calendar.CalendarPathBuilder
import com.example.calendar.DaySummary
import com.example.calendar.JalaliCalendar
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.data.repository.DragConflictResolver
import com.example.ui.components.AllActivitiesDialog
import com.example.ui.components.computeClockBlockDragLayout
import com.example.ui.screens.MonthlyCalendarPathScreen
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
class UiDragAndCalendarLayeringTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleBlock(
        id: String,
        start: String,
        end: String,
        label: String
    ) = ScheduleBlock(
        id = id,
        period = ClockPeriod.PM,
        start = start,
        end = end,
        label = label,
        fillHex = 0xFFE5BC63,
        icon = BlockIcon.CODE
    )

    @Test
    fun dragLayoutHelper_variableHeightsProduceDisjointTargetSlots() {
        val blocks = listOf(
            sampleBlock("b1", "12:00", "13:00", "Tall Block"),
            sampleBlock("b2", "13:00", "14:00", "Short 1"),
            sampleBlock("b3", "14:00", "15:00", "Short 2")
        )
        val heights = mapOf("b1" to 160, "b2" to 80, "b3" to 80)
        val spacing = 12f

        // Drag tall b1 down past both short cards
        val layout = computeClockBlockDragLayout(
            frozenBlocks = blocks,
            draggedBlockId = "b1",
            rawDragDeltaY = 210f,
            rowHeightsPx = heights,
            spacingPx = spacing,
            defaultRowPx = 100f
        )

        assertEquals(2, layout.targetIndex)
        assertEquals(listOf("b2", "b3", "b1"), layout.previewOrder.map { it.id })

        // Verify all target slots in previewOrder are strictly non-overlapping with spacing gap
        val intervals = layout.previewOrder.map { blk ->
            val top = layout.targetTopById[blk.id]!!
            val bottom = top + heights[blk.id]!!
            top to bottom
        }
        for (i in 0 until intervals.lastIndex) {
            assertTrue(
                "Target slots overlap between index $i (${intervals[i]}) and ${i + 1} (${intervals[i + 1]})",
                intervals[i].second + spacing <= intervals[i + 1].first + 0.01f
            )
        }
    }

    @Test
    fun clockBlocksDialog_multiItemAndOscillatingDragShowsIndicatorAndNeverOverlaps() {
        var blocksState by mutableStateOf(
            listOf(
                sampleBlock("b1", "12:00", "12:45", "Morning Review"),
                sampleBlock("b2", "13:00", "14:00", "Deep Work"),
                sampleBlock("b3", "14:15", "15:00", "Design Sync"),
                sampleBlock("b4", "15:15", "16:00", "Workout")
            )
        )
        val reorderCalls = mutableListOf<Pair<String, List<String>>>()

        composeTestRule.setContent {
            SketchbookTheme {
                AllActivitiesDialog(
                    activities = emptyList<UpcomingActivity>(),
                    blocks = blocksState,
                    onToggle = {},
                    onAddCustomActivity = { _, _, _, _, _ -> },
                    onEditActivity = {},
                    onDeleteActivity = {},
                    onAddActivityToClock = {},
                    onOpenNewClockBlock = {},
                    onEditBlock = {},
                    onReorderBlocks = { draggedId, orderedIds ->
                        reorderCalls += draggedId to orderedIds
                        blocksState = DragConflictResolver.reorderBlocksByDragOrder(
                            originalChronological = blocksState,
                            draggedId = draggedId,
                            orderedIds = orderedIds
                        )
                    },
                    onDeleteBlock = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        val row1BoundsBefore = boundsOf("clock_block_row_b1")
        val row2BoundsBefore = boundsOf("clock_block_row_b2")
        val row3BoundsBefore = boundsOf("clock_block_row_b3")
        val row4BoundsBefore = boundsOf("clock_block_row_b4")
        val stepPx = row2BoundsBefore.top - row1BoundsBefore.top
        // Oscillating multi-item drag: move b1 down past b3, back up above b2, then down to slot after b3
        composeTestRule.onNodeWithTag("drag_handle_b1", useUnmergedTree = true).performTouchInput {
            val slop = viewConfiguration.touchSlop
            down(center)
            moveBy(Offset(0f, slop + 1f))
            moveBy(Offset(0f, stepPx * 2.0f))
        }
        composeTestRule.waitForIdle()

        // Destination drop indicator must be clearly visible during active drag
        composeTestRule.onNodeWithTag("clock_block_drop_indicator").assertIsDisplayed()
        // Non-dragged sibling cards must remain strictly non-overlapping mid-drag
        assertBoundsDoNotOverlap(listOf("b2", "b3", "b4").map { boundsOf("clock_block_row_$it") })

        // Rapid reversal up then down again before releasing
        composeTestRule.onNodeWithTag("drag_handle_b1", useUnmergedTree = true).performTouchInput {
            moveBy(Offset(0f, -stepPx * 2.0f))
        }
        composeTestRule.waitForIdle()
        assertBoundsDoNotOverlap(listOf("b2", "b3", "b4").map { boundsOf("clock_block_row_$it") })

        composeTestRule.onNodeWithTag("drag_handle_b1", useUnmergedTree = true).performTouchInput {
            moveBy(Offset(0f, stepPx * 2.0f))
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(1, reorderCalls.size)
        assertEquals("b1", reorderCalls.first().first)
        assertEquals(listOf("b2", "b3", "b1", "b4"), reorderCalls.first().second)

        val finalBounds = listOf("b2", "b3", "b1", "b4").map { boundsOf("clock_block_row_$it") }
        assertBoundsDoNotOverlap(finalBounds)
        assertStrictlyOrderedTopToBottom(finalBounds)

        // Confirm b4 remained in bottom slot after b1 moved ahead of it
        assertTrue(boundsOf("clock_block_row_b4").top >= row4BoundsBefore.top - 2f)
        assertTrue(boundsOf("clock_block_row_b1").top > boundsOf("clock_block_row_b3").bottom)
        assertTrue(boundsOf("clock_block_row_b3").top > row3BoundsBefore.top - stepPx - 2f)
    }

    @Test
    fun clockBlocksDialog_rapidConsecutiveDragsWithDelayedStateUpdateNeverOverlap() {
        var blocksState by mutableStateOf(
            listOf(
                sampleBlock("b1", "12:00", "12:30", "Block One"),
                sampleBlock("b2", "12:45", "13:15", "Block Two"),
                sampleBlock("b3", "13:30", "14:00", "Block Three"),
                sampleBlock("b4", "14:15", "14:45", "Block Four")
            )
        )
        val pendingQueue = mutableListOf<Pair<String, List<String>>>()

        composeTestRule.setContent {
            SketchbookTheme {
                AllActivitiesDialog(
                    activities = emptyList<UpcomingActivity>(),
                    blocks = blocksState,
                    onToggle = {},
                    onAddCustomActivity = { _, _, _, _, _ -> },
                    onEditActivity = {},
                    onDeleteActivity = {},
                    onAddActivityToClock = {},
                    onOpenNewClockBlock = {},
                    onEditBlock = {},
                    onReorderBlocks = { draggedId, orderedIds ->
                        // Deliberately queue backend/Room emissions to test pending synchronization!
                        pendingQueue += draggedId to orderedIds
                    },
                    onDeleteBlock = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        val stepPx = boundsOf("clock_block_row_b2").top - boundsOf("clock_block_row_b1").top

        // Drag #1: Move b1 down past b2 & b3 -> [b2, b3, b1, b4]
        composeTestRule.onNodeWithTag("drag_handle_b1", useUnmergedTree = true).performTouchInput {
            val slop = viewConfiguration.touchSlop
            down(center)
            moveBy(Offset(0f, slop + 1f))
            moveBy(Offset(0f, stepPx * 2.0f))
            up()
        }
        // Advance only 1 frame (do NOT commit backend yet) and verify zero overlap and zero snap-back
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
        assertEquals(listOf("b2", "b3", "b1", "b4"), pendingQueue.last().second)
        val afterDrag1 = listOf("b2", "b3", "b1", "b4").map { boundsOf("clock_block_row_$it") }
        assertBoundsDoNotOverlap(afterDrag1)
        assertStrictlyOrderedTopToBottom(afterDrag1)

        // Commit Drag #1 asynchronously as Room would
        pendingQueue.forEach { (id, order) ->
            blocksState = DragConflictResolver.reorderBlocksByDragOrder(blocksState, id, order)
        }
        pendingQueue.clear()
        composeTestRule.waitForIdle()

        // Drag #2 immediately: Move b4 up to the very top above b2 -> [b4, b2, b3, b1]
        composeTestRule.onNodeWithTag("drag_handle_b4", useUnmergedTree = true).performTouchInput {
            val slop = viewConfiguration.touchSlop
            down(center)
            moveBy(Offset(0f, -(slop + 1f)))
            moveBy(Offset(0f, -stepPx * 3.0f))
            up()
        }
        // Immediately start Drag #3 before committing Drag #2! Move b2 down below b1 -> [b4, b3, b1, b2]
        composeTestRule.mainClock.advanceTimeBy(32L)
        composeTestRule.onNodeWithTag("drag_handle_b2", useUnmergedTree = true).performTouchInput {
            val slop = viewConfiguration.touchSlop
            down(center)
            moveBy(Offset(0f, slop + 1f))
            moveBy(Offset(0f, stepPx * 2.0f))
            up()
        }
        composeTestRule.waitForIdle()

        // Flush queued reorders FIFO to backing state
        pendingQueue.forEach { (id, order) ->
            blocksState = DragConflictResolver.reorderBlocksByDragOrder(blocksState, id, order)
        }
        pendingQueue.clear()
        composeTestRule.waitForIdle()

        val allFinalBounds = listOf("b4", "b3", "b1", "b2").map { boundsOf("clock_block_row_$it") }
        assertBoundsDoNotOverlap(allFinalBounds)
        assertStrictlyOrderedTopToBottom(allFinalBounds)
    }

    @Test
    fun monthlyCalendarPath_curvedButtonsStayClippedBelowHeaderWithoutRoadGraphics() {
        val today = LocalDate.of(2026, 12, 12)
        val dates = (0 until 45).map { today.minusDays(5).plusDays(it.toLong()) }
        val entries = CalendarPathBuilder.buildPathEntries(
            loadedDates = dates,
            today = today,
            summaries = mapOf(
                today.toString() to DaySummary(today.toString(), totalActivities = 3, completedActivities = 2)
            ),
            hasReachedNewYearBoundary = false,
            nextJalaliYear = 1406
        )
        val jalaliToday = JalaliCalendar.gregorianToJalali(today)
        val uiState = WellnessUiState(
            todayKey = today.toString(),
            todayJalaliHeader = jalaliToday.formatPersianHeader(),
            visibleJalaliYear = jalaliToday.year,
            visibleJalaliMonth = jalaliToday.month,
            visibleMonthYearLabel = jalaliToday.formatMonthYearPersian(),
            calendarPathEntries = entries,
            loadedDatesCount = dates.size
        )

        composeTestRule.setContent {
            SketchbookTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    val listState = rememberLazyListState()
                    MonthlyCalendarPathScreen(
                        uiState = uiState,
                        listState = listState,
                        userAvatarModel = null,
                        onSelectDate = {},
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
        }
        composeTestRule.waitForIdle()

        // Road graphics must not be rendered
        composeTestRule.onNodeWithTag("calendar_road_canvas").assertDoesNotExist()

        // Verify curved list sits strictly below the Month/Year selector bar
        val monthLabelBounds = boundsOf("calendar_month_label")
        val initialListBounds = boundsOf("calendar_path_list")
        assertTrue(
            "Curved calendar list ($initialListBounds) must stay below Month/Year header ($monthLabelBounds)",
            initialListBounds.top >= monthLabelBounds.bottom - 0.5f
        )

        // Verify visible day buttons do not overlap and curve across X positions
        val dayBounds = dates.take(4).map { boundsOf("calendar_day_$it") }
        assertBoundsDoNotOverlap(dayBounds)
        assertTrue(
            "Expected curved alternating horizontal centers across consecutive days",
            dayBounds.map { it.center.x }.distinct().size >= 3
        )

        // Scroll deeply across weeks & month transitions cleanly
        composeTestRule.onNodeWithTag("calendar_path_list").performScrollToIndex(15)
        composeTestRule.waitForIdle()

        val monthLabelAfterScroll = boundsOf("calendar_month_label")
        val listBoundsAfterScroll = boundsOf("calendar_path_list")
        assertTrue(
            "Curved list leaked over Month/Year title after scroll",
            listBoundsAfterScroll.top >= monthLabelAfterScroll.bottom - 0.5f
        )
    }

    private fun boundsOf(tag: String): Rect {
        val rect = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue("Expected positive non-clipped bounds for $tag, got $rect", rect.height > 0f && rect.width > 0f)
        return rect
    }

    private fun assertBoundsDoNotOverlap(boundsList: List<Rect>) {
        val sorted = boundsList.sortedBy { it.top }
        for (i in 0 until sorted.lastIndex) {
            val current = sorted[i]
            val next = sorted[i + 1]
            assertTrue(
                "Cards overlap vertically: $current overlaps $next",
                current.bottom <= next.top + 1.0f
            )
        }
    }

    private fun assertStrictlyOrderedTopToBottom(boundsList: List<Rect>) {
        for (i in 0 until boundsList.lastIndex) {
            assertTrue(
                "Expected card $i (${boundsList[i]}) to be above card ${i + 1} (${boundsList[i + 1]})",
                boundsList[i].top < boundsList[i + 1].top
            )
        }
    }
}

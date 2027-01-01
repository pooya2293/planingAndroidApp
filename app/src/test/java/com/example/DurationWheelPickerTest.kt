package com.example

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.focus.FocusSessionEngine
import com.example.data.focus.FocusTimeClock
import com.example.data.local.GoalNodeEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.WellnessRepository
import com.example.ui.components.DURATION_MINUTE_VALUES
import com.example.ui.components.DurationWheelPickerDialog
import com.example.ui.components.GoalActivityEditorDialog
import com.example.ui.components.MAX_WHEEL_DURATION_MINS
import com.example.ui.components.durationMinuteValuesForMax
import com.example.ui.components.formatDurationWheelDigits
import com.example.ui.components.fromDurationWheelParts
import com.example.ui.components.parseDurationMinutesFallback
import com.example.ui.components.resolveCrossMidnightSpillover
import com.example.ui.components.toDurationWheelParts
import com.example.ui.screens.ActivityEditorScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.ActivityEditorMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class DurationWheelPickerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeClock(var wallMs: Long, var elapsedMs: Long) : FocusTimeClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun bootCount(): Int? = 5
    }

    @Test
    fun durationConversionHelpers_formatLeadingZeros_stepBy5_andClampBounds() {
        assertEquals("01 : 30", formatDurationWheelDigits(1, 30))
        assertEquals("00 : 05", formatDurationWheelDigits(0, 5))
        assertEquals("23 : 55", formatDurationWheelDigits(23, 55))
        assertEquals(90, fromDurationWheelParts(1, 30))
        assertEquals(MAX_WHEEL_DURATION_MINS, fromDurationWheelParts(23, 55))

        val p90 = toDurationWheelParts(90)
        assertEquals(1, p90.hours)
        assertEquals(30, p90.minutes)

        // Rounds non-5m values cleanly to nearest 5-minute wheel slot
        val p22 = toDurationWheelParts(22)
        assertEquals(0, p22.hours)
        assertEquals(20, p22.minutes)

        val p23 = toDurationWheelParts(23)
        assertEquals(0, p23.hours)
        assertEquals(25, p23.minutes)

        // Floors invalid 0m to positive minimum 5m
        val p0 = toDurationWheelParts(0, minDurationMins = 5)
        assertEquals(0, p0.hours)
        assertEquals(5, p0.minutes)

        // Audit boundary values: 00:05, 00:30, 01:30, 07:45, 12:00, 23:55
        val cases = listOf(
            Triple(5, 0, 5) to "00 : 05",
            Triple(30, 0, 30) to "00 : 30",
            Triple(90, 1, 30) to "01 : 30",
            Triple(465, 7, 45) to "07 : 45",
            Triple(720, 12, 0) to "12 : 00",
            Triple(1435, 23, 55) to "23 : 55"
        )
        cases.forEach { (expected, label) ->
            val (mins, h, m) = expected
            val parts = toDurationWheelParts(mins)
            assertEquals(h, parts.hours)
            assertEquals(m, parts.minutes)
            assertEquals(mins, fromDurationWheelParts(h, m))
            assertEquals(label, formatDurationWheelDigits(h, m))
            // Ensure ms conversion fits cleanly with no overflow
            assertEquals(mins.toLong() * 60_000L, fromDurationWheelParts(h, m).toLong() * 60_000L)
        }

        // Max caps at 23:55 (values above supported max)
        val pMax = toDurationWheelParts(9999)
        assertEquals(23, pMax.hours)
        assertEquals(55, pMax.minutes)

        // parseDurationMinutesFallback no longer truncates at legacy 360m cap
        assertEquals(465, parseDurationMinutesFallback("7h 45m"))
        assertEquals(720, parseDurationMinutesFallback("12h"))
        assertEquals(1435, parseDurationMinutesFallback("23h 55m"))
        assertEquals(1435, parseDurationMinutesFallback("30h"))
        assertEquals(30, parseDurationMinutesFallback("0m"))
    }

    @Test
    fun dialog_allowsSelectingHoursAndMinutes_preventsZeroAndOverMax_cancelAndConfirmBehaveCorrectly() {
        var confirmed: Int? = null
        var dismissed = false

        composeTestRule.setContent {
            SketchbookTheme {
                DurationWheelPickerDialog(
                    initialDurationMins = 45,
                    minDurationMins = 5,
                    maxDurationMins = 180,
                    onConfirm = { confirmed = it },
                    onDismiss = { dismissed = true }
                )
            }
        }

        // Initial preview shows leading zeros "00 : 45"
        composeTestRule.onNodeWithTag("duration_picker_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("00 : 45")
        composeTestRule.onNodeWithTag("duration_picker_preview_label").assertTextEquals("45m")
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").assertIsEnabled()

        // Scroll hours to 1 and minutes to 30 -> "01 : 30" (1h 30m)
        composeTestRule.onNodeWithTag("duration_picker_hour_wheel").performScrollToIndex(1)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_minute_wheel").performScrollToIndex(6) // 6 * 5 = 30
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("01 : 30")
        composeTestRule.onNodeWithTag("duration_picker_preview_label").assertTextEquals("1h 30m")

        // Scroll to 00 : 00 -> Confirm disabled with validation error
        composeTestRule.onNodeWithTag("duration_picker_hour_wheel").performScrollToIndex(0)
        composeTestRule.onNodeWithTag("duration_picker_minute_wheel").performScrollToIndex(0)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("00 : 00")
        composeTestRule.onNodeWithTag("duration_picker_error").assertIsDisplayed()
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").assertIsNotEnabled()

        // Scroll to 04 : 00 (exceeds max 180m) -> Confirm disabled with max validation error
        composeTestRule.onNodeWithTag("duration_picker_hour_wheel").performScrollToIndex(4)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_error").assertIsDisplayed()
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").assertIsNotEnabled()

        // Select valid 02 : 15 (135m) and confirm
        composeTestRule.onNodeWithTag("duration_picker_hour_wheel").performScrollToIndex(2)
        composeTestRule.onNodeWithTag("duration_picker_minute_wheel").performScrollToIndex(3) // 15
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("02 : 15")
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        assertEquals(135, confirmed)
        assertEquals(false, dismissed)
    }

    @Test
    fun activityEditor_editExistingActivity_loadsDuration_cancelKeepsOld_confirmUpdatesAndSavesCorrectEndTime() {
        val editing = UpcomingActivity(
            id = "act-edit-1",
            title = "Deep Study",
            durationLabel = "1h",
            progressFraction = 0f,
            fillHex = 0xFFE5BC63L,
            icon = BlockIcon.BOOK,
            isCompleted = false
        )
        val linked = listOf(
            ScheduleBlock(
                id = "blk-edit-1",
                period = ClockPeriod.AM,
                start = "09:00",
                end = "10:00",
                label = "Deep Study",
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.BOOK,
                isCompleted = false
            )
        )
        var savedStart: String? = null
        var savedEnd: String? = null

        composeTestRule.setContent {
            SketchbookTheme {
                ActivityEditorScreen(
                    mode = ActivityEditorMode.Edit(editing),
                    linkedBlocks = linked,
                    onSaveNewActivity = { _, _, _, _, _ -> },
                    onUpdateActivity = { _, _, start, end, _, _ ->
                        savedStart = start
                        savedEnd = end
                    },
                    onNavigateBack = {}
                )
            }
        }

        // Loaded existing duration 1h -> open wheel picker from preview badge
        composeTestRule.onNodeWithTag("activity_editor_duration_badge").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("01 : 00")

        // Change to 02 : 30 then CANCEL -> duration stays 1h
        composeTestRule.onNodeWithTag("duration_picker_hour_wheel").performScrollToIndex(2)
        composeTestRule.onNodeWithTag("duration_picker_minute_wheel").performScrollToIndex(6)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_cancel_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithTag("duration_picker_dialog").fetchSemanticsNodes().isEmpty())
        composeTestRule.onNodeWithTag("activity_editor_save_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("09:00", savedStart)
        assertEquals("10:00", savedEnd)

        // Re-open via schedule duration chip, select 01 : 45 and CONFIRM -> updates end time to 10:45
        savedStart = null
        savedEnd = null
        composeTestRule.onNodeWithTag("activity_editor_scroll_body")
            .performScrollToNode(hasText("Duration: 1h"))
        composeTestRule.onNodeWithTag("activity_editor_schedule_duration_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_minute_wheel").performScrollToIndex(9) // 45
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("01 : 45")
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").performClick()
        composeTestRule.waitForIdle()

        // Save emits updated end time 10:45 (105m)
        composeTestRule.onNodeWithTag("activity_editor_save_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("09:00", savedStart)
        assertEquals("10:45", savedEnd)
    }

    @Test
    fun goalActivityEditorDialog_opensWheelPicker_persistsAcrossRecomposition_andSavesCanonicalDuration() {
        var savedDuration: Int? = null
        var tick by mutableIntStateOf(0)
        val existing = GoalActivity(
            id = "ga-1",
            title = "Write Thesis",
            goalId = "g-1",
            description = "",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFFC7E8C2L,
            icon = BlockIcon.BOOK,
            defaultDurationMins = 90
        )

        composeTestRule.setContent {
            @Suppress("UNUSED_EXPRESSION")
            tick
            SketchbookTheme {
                GoalActivityEditorDialog(
                    goalTitle = "Degree",
                    initialActivity = existing,
                    onSave = { _, _, _, _, _, dur -> savedDuration = dur },
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("goal_activity_duration_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("01 : 30")

        composeTestRule.onNodeWithTag("duration_picker_hour_wheel").performScrollToIndex(2)
        composeTestRule.onNodeWithTag("duration_picker_minute_wheel").performScrollToIndex(3) // 15
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").performClick()
        composeTestRule.waitForIdle()

        // Trigger recomposition and verify selected duration (135m) is retained
        composeTestRule.runOnIdle { tick++ }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("goal_activity_save_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(135, savedDuration)
    }

    @Test
    fun repositoryIntegration_persistsExtendedDuration_andFeedsFocusModeAndDailyClockEndTime() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        try {
            val date = LocalDate.of(2026, 12, 31)
            val dk = date.toString()
            val startWall = date.atTime(9, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
            val clock = FakeClock(wallMs = startWall, elapsedMs = 1_000L)
            val ownerKey = "google:uid-dur"
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = ownerKey,
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                database = db,
                focusClock = clock
            )
            db.goalTreeDao().upsertGoalNode(
                GoalNodeEntity(
                    id = "g-long",
                    title = "Marathon Prep",
                    parentGoalId = null,
                    level = 1,
                    fillHex = 0xFFC7E8C2L,
                    iconKey = "book",
                    sortOrder = 0,
                    ownerKey = ownerKey
                )
            )

            // 8h 15m = 495 mins (exceeds legacy 360m / 240m caps)
            val created = repo.createGoalActivity(
                goalId = "g-long",
                title = "Long Workshop",
                description = "",
                status = GoalActivityStatus.ACTIVE,
                fillHex = 0xFFC7E8C2L,
                icon = BlockIcon.BOOK,
                defaultDurationMins = 495
            )
            assertNotNull(created)
            assertEquals(495, created!!.defaultDurationMins)

            val sessionResult = repo.startGoalActivityFocusSessionDetailed(
                activity = created,
                dateKey = dk,
                startMins24 = 9 * 60, // 09:00
                nowEpochMillis = startWall
            )
            assertNotNull(sessionResult)
            // Scheduled activity end time = 09:00 + 8h 15m = 17:15
            assertEquals("09:00", sessionResult!!.scheduledActivity.startTime)
            assertEquals("17:15", sessionResult.scheduledActivity.endTime)
            // Daily Clock blocks split cleanly across AM (09:00–12:00) and PM (12:00–17:15)
            val blocks = sessionResult.blockEntities.sortedBy { it.startTime }
            assertEquals(2, blocks.size)
            assertEquals("09:00", blocks[0].startTime)
            assertEquals("12:00", blocks[0].endTime)
            assertEquals("12:00", blocks[1].startTime)
            assertEquals("17:15", blocks[1].endTime)
            assertEquals("AM", blocks[0].periodName)
            assertEquals("PM", blocks[1].periodName)

            // Focus Mode planned duration = 495 * 60_000ms
            val focusSession = repo.getFocusSessionForBlockOnce(sessionResult.block.id)
            assertNotNull(focusSession)
            val metrics = FocusSessionEngine.computeMetrics(
                session = focusSession!!,
                nowWallMs = startWall,
                nowElapsedRealtimeMs = 1_000L,
                currentBootCount = 5
            )
            assertEquals(495L * 60_000L, metrics.plannedDurationMs)

            // Confirm updating to 0m is prevented cleanly by repository positive bound (>=1m)
            val updated = repo.updateGoalActivity(
                activityId = created.id,
                title = "Long Workshop",
                description = "",
                status = GoalActivityStatus.ACTIVE,
                fillHex = 0xFFC7E8C2L,
                icon = BlockIcon.BOOK,
                defaultDurationMins = 0
            )
            assertEquals(1, updated?.defaultDurationMins)

            assertNull(
                repo.startManualFocusSession(
                    dateKey = dk,
                    title = "",
                    startMins24 = 540,
                    durationMins = 60,
                    fillHex = 0xFFC7E8C2L,
                    icon = BlockIcon.BOOK,
                    nowEpochMillis = startWall
                )
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun noonCrossing_startFocusSessionFromAmBlock_retainsFullPlannedDuration() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        try {
            val dk = "2026-12-31"
            val startWall = LocalDate.parse(dk).atTime(11, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
            val clock = FakeClock(wallMs = startWall, elapsedMs = 1_000L)
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = "google:uid-noon",
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                database = db,
                focusClock = clock
            )
            // Regular scheduled activity crossing noon: 11:00–13:00 (2h = 120m)
            repo.addCustomActivity(
                dateKey = dk,
                title = "Noon Workshop",
                startTime = "11:00",
                endTime = "13:00",
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.BOOK
            )
            val blocks = db.wellnessDao().getBlocksForDateOnce("google:uid-noon", dk).sortedBy { it.startTime }
            assertEquals(2, blocks.size)
            val amBlock = blocks[0]
            assertEquals("11:00", amBlock.startTime)
            assertEquals("12:00", amBlock.endTime)

            // Starting Focus Mode from the AM split block must keep the FULL 120m duration
            repo.startFocusSession(
                blockId = amBlock.id,
                nowEpochMillis = startWall,
                nowElapsedRealtimeMs = 1_000L
            )
            val session = repo.getFocusSessionForBlockOnce(amBlock.id)
            assertNotNull(session)
            assertEquals(120L * 60_000L, session!!.plannedDurationMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun midnightCrossing_liveGoalAndManualSessions_retainFullPlannedDuration_pauseExtendsEnd_andSpillsToNextDay() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        try {
            val dec31 = "2026-12-31"
            val jan01 = "2027-01-01"
            val utc = ZoneId.of("UTC")
            val ownerKey = "google:uid-mid-audit"
            val startWall = LocalDate.parse(dec31).atTime(23, 30).atZone(utc).toInstant().toEpochMilli()
            val clock = FakeClock(wallMs = startWall, elapsedMs = 10_000L)
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = ownerKey,
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                database = db,
                focusClock = clock
            )
            db.goalTreeDao().upsertGoalNode(
                GoalNodeEntity(
                    id = "g-mid",
                    title = "Night Study",
                    parentGoalId = null,
                    level = 1,
                    fillHex = 0xFF8ABCE2L,
                    iconKey = "book",
                    sortOrder = 0,
                    ownerKey = ownerKey
                )
            )
            val goalAct = repo.createGoalActivity(
                goalId = "g-mid",
                title = "Late Reading",
                description = "",
                status = GoalActivityStatus.ACTIVE,
                fillHex = 0xFF8ABCE2L,
                icon = BlockIcon.BOOK,
                defaultDurationMins = 90 // 01:30
            )!!

            // Start at 23:30 for 90m -> Day 1 block ends at 24:00, FocusSession plannedDurationMs = 90m
            val res = repo.startGoalActivityFocusSessionDetailed(
                activity = goalAct,
                dateKey = dec31,
                startMins24 = 23 * 60 + 30,
                nowEpochMillis = startWall
            )!!
            assertEquals("23:30", res.block.start)
            assertEquals("24:00", res.block.end)

            val initialSession = repo.getFocusSessionForBlockOnce(res.block.id)!!
            assertEquals(90L * 60_000L, initialSession.plannedDurationMs)

            // Focus 10m (23:30-23:40), pause 15m (23:40-23:55), resume at 23:55
            val tenMins = 10L * 60_000L
            val fifteenMins = 15L * 60_000L
            clock.wallMs = startWall + tenMins
            clock.elapsedMs = 10_000L + tenMins
            repo.toggleFocusPause(res.block.id, clock.wallMs, clock.elapsedMs)

            clock.wallMs = startWall + tenMins + fifteenMins
            clock.elapsedMs = 10_000L + tenMins + fifteenMins
            repo.toggleFocusPause(res.block.id, clock.wallMs, clock.elapsedMs)

            val resumedSession = repo.getFocusSessionForBlockOnce(res.block.id)!!
            val metrics = FocusSessionEngine.computeMetrics(
                session = resumedSession,
                nowWallMs = clock.wallMs,
                nowElapsedRealtimeMs = clock.elapsedMs,
                currentBootCount = 5
            )
            // Original 90m + 15m pause = 105m -> projected end = 01:15 on Jan 1
            assertEquals(90L * 60_000L, metrics.plannedDurationMs)
            assertEquals(startWall + (90L + 15L) * 60_000L, metrics.displayEndWallMs)

            val prevBlocks = repo.scheduleBlocksForDateFlow(dec31).first()
            val prevSessions = repo.observeFocusSessionsForDate(dec31).first()
            val (spillBlocks, spillSessions) = resolveCrossMidnightSpillover(
                displayDateKey = jan01,
                prevDateBlocks = prevBlocks,
                prevDateSessions = prevSessions,
                nowEpochMillis = clock.wallMs,
                nowElapsedRealtimeMs = clock.elapsedMs,
                currentBootCount = 5,
                zoneId = utc
            )
            assertEquals(1, spillBlocks.size)
            assertTrue(spillSessions.containsKey(res.block.id))

            // Manual focus session at 23:45 for 45m also retains full 45m plannedDurationMs
            val manualWall = LocalDate.parse(dec31).atTime(23, 45).atZone(utc).toInstant().toEpochMilli()
            clock.wallMs = manualWall
            clock.elapsedMs = 500_000L
            val manualBlock = repo.startManualFocusSession(
                dateKey = dec31,
                title = "Midnight Sprint",
                startMins24 = 23 * 60 + 45,
                durationMins = 45,
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.CODE,
                nowEpochMillis = manualWall,
                nowElapsedRealtimeMs = 500_000L
            )!!
            assertEquals("23:45", manualBlock.start)
            assertEquals("24:00", manualBlock.end)
            val manualSession = repo.getFocusSessionForBlockOnce(manualBlock.id)!!
            assertEquals(45L * 60_000L, manualSession.plannedDurationMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun subFiveMinuteBoundaries_2355Through2359_allowExactSelection_preventZeroAndOverMax_andKeepNormal5mWheel() {
        // Ordinary durations (>= 5m) keep the exact 5-minute wheel increments unchanged
        assertEquals(DURATION_MINUTE_VALUES, durationMinuteValuesForMax(5))
        assertEquals(DURATION_MINUTE_VALUES, durationMinuteValuesForMax(30))
        assertEquals(DURATION_MINUTE_VALUES, durationMinuteValuesForMax(MAX_WHEEL_DURATION_MINS))

        // Sub-5-minute boundaries expose exact minute slots with zero rounding
        assertEquals(listOf(0, 1, 2, 3, 4), durationMinuteValuesForMax(4)) // 23:56
        assertEquals(listOf(0, 1, 2, 3), durationMinuteValuesForMax(3))    // 23:57
        assertEquals(listOf(0, 1, 2), durationMinuteValuesForMax(2))       // 23:58
        assertEquals(listOf(0, 1), durationMinuteValuesForMax(1))          // 23:59

        val exactCases = listOf(4, 3, 2, 1)
        exactCases.forEach { maxMins ->
            val parts = toDurationWheelParts(totalMinutes = maxMins, minDurationMins = 1, maxDurationMins = maxMins)
            assertEquals(0, parts.hours)
            assertEquals(maxMins, parts.minutes)
        }

        // Verify Compose dialog interaction for Start 23:56 (max 4m) and Start 23:58 (max 2m)
        var confirmed: Int? = null
        composeTestRule.setContent {
            SketchbookTheme {
                DurationWheelPickerDialog(
                    initialDurationMins = 4,
                    minDurationMins = 1,
                    maxDurationMins = 4,
                    onConfirm = { confirmed = it },
                    onDismiss = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("00 : 04")
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").assertIsEnabled()

        // Selecting 00 : 00 disables Confirm with validation error
        composeTestRule.onNodeWithTag("duration_picker_minute_wheel").performScrollToIndex(0)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("00 : 00")
        composeTestRule.onNodeWithTag("duration_picker_error").assertIsDisplayed()
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").assertIsNotEnabled()

        // Selecting exact max 00 : 04 re-enables Confirm and returns 4 exactly (no rounding)
        composeTestRule.onNodeWithTag("duration_picker_minute_wheel").performScrollToIndex(4)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duration_picker_preview_digits").assertTextEquals("00 : 04")
        composeTestRule.onNodeWithTag("duration_picker_confirm_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()
        assertEquals(4, confirmed)
    }

    @Test
    fun subFiveMinuteBoundaries_2355Through2359_persistExactEndTimesInRepository() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        try {
            val dk = "2026-12-31"
            val utc = ZoneId.of("UTC")
            val clock = FakeClock(wallMs = 0L, elapsedMs = 1_000L)
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = "google:uid-late",
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                database = db,
                focusClock = clock
            )
            // Start 23:55 -> 5m, 23:56 -> 4m, 23:57 -> 3m, 23:58 -> 2m, 23:59 -> 1m
            listOf(55 to 5, 56 to 4, 57 to 3, 58 to 2, 59 to 1).forEach { (startMin, durMins) ->
                val wall = LocalDate.parse(dk).atTime(23, startMin).atZone(utc).toInstant().toEpochMilli()
                clock.wallMs = wall
                val block = repo.startManualFocusSession(
                    dateKey = dk,
                    title = "Late-$startMin",
                    startMins24 = 23 * 60 + startMin,
                    durationMins = durMins,
                    fillHex = 0xFFE5BC63L,
                    icon = BlockIcon.BOOK,
                    nowEpochMillis = wall,
                    nowElapsedRealtimeMs = 1_000L
                )
                assertNotNull(block)
                assertEquals("23:$startMin", block!!.start)
                assertEquals("24:00", block.end)
                assertEquals(durMins, block.durationMins)
            }
        } finally {
            db.close()
        }
    }
}

package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.focus.FocusTimeClock
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.notifications.ScheduleNotificationChannels
import com.example.notifications.ScheduleNotificationScheduler
import com.example.ui.components.ActivityEndDecisionOverlay
import com.example.ui.components.ActivityEndPromptState
import com.example.ui.theme.SketchbookTheme
import com.example.notifications.SchedulePromptBridge
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FinalFifteenSecondPromptTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testDispatcher = StandardTestDispatcher()
    private val date = LocalDate.of(2026, 12, 31)
    private val dk = "2026-12-31"
    private val zone = ZoneId.of("UTC")
    private val ownerKey = "google:uid-15s"
    private lateinit var prevTz: TimeZone

    private class FakeClock(
        var wallMs: Long,
        var elapsedMs: Long,
        var boot: Int? = 9
    ) : FocusTimeClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun bootCount(): Int? = boot
        fun advance(deltaMs: Long) {
            wallMs += deltaMs
            elapsedMs += deltaMs
        }
    }

    private class FakePromptBridge : SchedulePromptBridge {
        var triggerCount = 0
        var resolvedCount = 0
        private val deadlines = mutableMapOf<String, Long>()

        override fun onEndWarningTriggered(
            dateKey: String,
            block: ScheduleBlock,
            deadlineEpochMillis: Long
        ) {
            triggerCount++
            deadlines["$dateKey|${block.id}"] = deadlineEpochMillis
        }

        override fun onEndPromptResolved(dateKey: String, blockId: String) {
            resolvedCount++
            deadlines.remove("$dateKey|$blockId")
        }

        override fun getActiveEndPromptDeadline(dateKey: String, blockId: String): Long? =
            deadlines["$dateKey|$blockId"]
    }

    @Before
    fun setUp() {
        prevTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(prevTz)
    }

    private fun epochAt(hour: Int, minute: Int, second: Int = 0): Long =
        LocalDateTime.of(date.year, date.month, date.dayOfMonth, hour, minute, second)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    private fun newDb(): WellnessDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WellnessDatabase::class.java
    )
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

    private fun newRepo(db: WellnessDatabase, clock: FakeClock): WellnessRepository =
        WellnessRepository(
            dao = db.wellnessDao(),
            goalDao = db.goalTreeDao(),
            syncOutboxDao = db.syncOutboxDao(),
            ownerKey = ownerKey,
            firebaseUid = "uid-15s",
            remoteDataSource = NoOpFirestoreWellnessDataSource,
            todayKey = dk,
            database = db,
            focusClock = clock
        )

    private suspend fun seedBlock(db: WellnessDatabase, id: String = "b15") {
        db.wellnessDao().insertScheduleBlocks(
            listOf(
                ScheduleBlockEntity(
                    id = id,
                    dateKey = dk,
                    periodName = "AM",
                    startTime = "10:00",
                    endTime = "10:30",
                    label = "Deep Writing",
                    fillHex = 0xFF8FB8DEL,
                    iconKey = "book",
                    isCompleted = false,
                    sortOrder = 0,
                    executionStatus = BlockExecutionStatus.SCHEDULED.name,
                    isManualFocus = false,
                    ownerKey = ownerKey
                )
            )
        )
    }

    // Covers tests 1, 2, 3, 4, 5, 7, 8: >15s silent, 15s triggers once, counts 15..0, pauses & freezes, resumes accurately, no duplicates on reopen
    @Test
    fun promptTrigger_countdown_pauseFreeze_resume_andNoDuplicates() = runTest(testDispatcher) {
        val db = newDb()
        try {
            seedBlock(db, "b15")
            val clock = FakeClock(epochAt(10, 0, 0), 100_000L)
            val repo = newRepo(db, clock)
            val bridge = FakePromptBridge()
            repo.startFocusSession("b15", clock.wallMs, clock.elapsedMs)

            val vm = WellnessViewModel(
                repository = repo,
                aiRepository = PlaceholderAiCoachRepository(),
                initialToday = date,
                enableClockTicker = false,
                promptBridge = bridge
            )
            val job = launch { vm.uiState.collect {} }
            advanceUntilIdle()

            // 1. At 16s remaining (10:29:44) -> prompt MUST NOT appear
            clock.advance(29 * 60_000L + 44_000L)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 29, 44), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertNull(vm.uiState.value.activeEndPrompt)
            assertEquals(0, bridge.triggerCount)

            // 2. At 15s remaining (10:29:45) -> prompt appears ONCE at 15s
            clock.advance(1_000L)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 29, 45), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.activeEndPrompt)
            assertEquals(15, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)
            assertFalse(vm.uiState.value.activeEndPrompt!!.isPaused)
            assertEquals(1, bridge.triggerCount)

            // 3. Countdown decreases accurately: 14, 13, 12, 11, 10
            for (expectedSec in 14 downTo 10) {
                clock.advance(1_000L)
                val lt = LocalDateTime.of(2026, 12, 31, 10, 29, 45 + (15 - expectedSec))
                vm.evaluateSchedulingForTest(lt, clock.wallMs, clock.elapsedMs)
                advanceUntilIdle()
                assertEquals(expectedSec, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)
            }
            assertEquals(1, bridge.triggerCount) // never re-triggered

            // 4. Pause at 10s remaining -> countdown freezes at 10s even after 5 wall-clock minutes!
            vm.toggleFocusPause(clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.activeEndPrompt?.isPaused == true)
            assertEquals(10, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)

            clock.advance(5 * 60_000L) // 10:34:50
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 34, 50), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.activeEndPrompt)
            assertTrue(vm.uiState.value.activeEndPrompt!!.isPaused)
            assertEquals(10, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)

            // 5. Resume -> continues from 10s (NOT reset to 15s!)
            vm.toggleFocusPause(clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.activeEndPrompt!!.isPaused)
            assertEquals(10, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)

            clock.advance(1_000L)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 34, 51), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertEquals(9, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)

            // 7 & 8. Reopening via notification intent in the same window preserves 9s without duplicating prompt
            val triggersBeforeIntent = bridge.triggerCount
            vm.handleNotificationIntent(ScheduleNotificationChannels.PROMPT_END, "b15", dk)
            advanceUntilIdle()
            assertEquals(9, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)
            assertEquals(triggersBeforeIntent, bridge.triggerCount)

            // Advance down to 1s, then 0s -> auto-finishes cleanly, never negative
            clock.advance(8_000L)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 34, 59), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)

            clock.advance(1_000L)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 35, 0), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertNull(vm.uiState.value.activeEndPrompt)
            assertTrue(repo.getBlockOnce("b15")!!.isCompleted)

            job.cancel()
        } finally {
            db.close()
        }
    }

    // Covers pause earlier in session: wall clock reaching 10:29:45 while paused must NOT trigger prematurely
    @Test
    fun earlyPausePreventsPremature15sTriggerAtOriginalScheduledEnd() = runTest(testDispatcher) {
        val db = newDb()
        try {
            seedBlock(db, "b_early_pause")
            val clock = FakeClock(epochAt(10, 0, 0), 200_000L)
            val repo = newRepo(db, clock)
            val bridge = FakePromptBridge()
            repo.startFocusSession("b_early_pause", clock.wallMs, clock.elapsedMs)

            // Pause at 10:10 for 20 minutes -> 10:30 wall clock has only 10m actual focus
            clock.advance(10 * 60_000L)
            repo.toggleFocusPause("b_early_pause", clock.wallMs, clock.elapsedMs)
            clock.advance(20 * 60_000L)

            val vm = WellnessViewModel(
                repository = repo,
                aiRepository = PlaceholderAiCoachRepository(),
                initialToday = date,
                enableClockTicker = false,
                promptBridge = bridge
            )
            val job = launch { vm.uiState.collect {} }
            advanceUntilIdle()

            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 30, 0), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertNull(vm.uiState.value.activeEndPrompt)
            assertEquals(0, bridge.triggerCount)

            // Also verify scheduler emits zero END_WARNING alarms while paused
            val blocks = repo.getScheduleBlocksForDatesOnce(listOf(dk))[dk].orEmpty()
            val s = repo.getFocusSessionForBlockOnce("b_early_pause")!!
            val specs = ScheduleNotificationScheduler.computeNextAlarmSpecs(
                nowMillis = clock.wallMs,
                zoneId = zone,
                todayKey = dk,
                tomorrowKey = date.plusDays(1).toString(),
                blocksByDate = mapOf(dk to blocks),
                focusSessionsByBlockId = mapOf("b_early_pause" to s),
                nowElapsedRealtimeMs = clock.elapsedMs,
                currentBootCount = clock.boot
            )
            assertTrue(specs.isEmpty())

            job.cancel()
        } finally {
            db.close()
        }
    }

    // Covers tests 6 & 9: Compose UI displays prominent countdown, recomposition does not reset it, Finish & Continue work
    @Test
    fun overlay_prominentCountdown_noResetOnRecomposition_andActionsWork() {
        val sampleBlock = ScheduleBlock(
            id = "b_ui",
            period = ClockPeriod.AM,
            start = "10:00",
            end = "10:30",
            label = "Deep Writing",
            fillHex = 0xFF8FB8DE,
            icon = BlockIcon.BOOK,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            dateKey = dk
        )
        var seconds by mutableIntStateOf(12)
        var finishedCalled = false
        var continuedCalled = false

        composeTestRule.setContent {
            SketchbookTheme {
                ActivityEndDecisionOverlay(
                    state = ActivityEndPromptState(
                        dateKey = dk,
                        block = sampleBlock,
                        remainingTimeoutSeconds = seconds
                    ),
                    onFinishNow = { finishedCalled = true },
                    onExpandContinue = { continuedCalled = true },
                    onRequestExtendMins = {},
                    onConfirmExtend = {},
                    onCancelExtend = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("end_prompt_countdown_label").assertIsDisplayed()
        composeTestRule.onNodeWithTag("end_prompt_countdown_label").assertTextEquals("12s")
        composeTestRule.onNodeWithText("seconds remaining").assertIsDisplayed()

        // Recompose to 11s -> displays 11s (never resets to 15s)
        seconds = 11
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("end_prompt_countdown_label").assertTextEquals("11s")

        // Never shows negative values
        seconds = -3
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("end_prompt_countdown_label").assertTextEquals("0s")

        // Existing Finish Now & Continue buttons remain wired and visible
        composeTestRule.onNodeWithTag("end_decision_continue").performClick()
        assertTrue(continuedCalled)
        composeTestRule.onNodeWithTag("end_decision_finish").performClick()
        assertTrue(finishedCalled)
    }
}

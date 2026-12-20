package com.example

import android.content.Context
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockIcon
import com.example.data.model.DashboardTab
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.ui.components.ThreeItemBottomNavBar
import com.example.ui.screens.GoalsMindMapScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.stats.StatsScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class PersistentHomeNavigationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun viewModel_preservesSelectedDayAndClockStateAcrossAllTabSwitches_untilExplicitBack() {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val dec20 = LocalDate.of(2026, 12, 20)
                val dec22 = LocalDate.of(2026, 12, 22)
                val context = ApplicationProvider.getApplicationContext<Context>()
                val db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
                try {
                val repo = WellnessRepository(
                    dao = db.wellnessDao(),
                    goalDao = db.goalTreeDao(),
                    todayKey = dec20.toString()
                )
                val vm = WellnessViewModel(
                    repository = repo,
                    aiRepository = PlaceholderAiCoachRepository(),
                    initialToday = dec20,
                    enableClockTicker = false
                )
                val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.uiState.collect {}
                }
                fun awaitState(description: String, predicate: () -> Boolean) {
                    val deadline = System.currentTimeMillis() + 5000L
                    while (!predicate() && System.currentTimeMillis() < deadline) {
                        advanceUntilIdle()
                        Thread.sleep(25)
                    }
                    advanceUntilIdle()
                    assertTrue(description, predicate())
                }
                advanceUntilIdle()

                // 1. Fresh app launch -> Days View
                assertEquals(DashboardTab.HOME, vm.uiState.value.currentTab)
                assertFalse(vm.uiState.value.isDailyPlannerOpen)

                // 2. Select Dec 20 -> Daily Clock View
                vm.openDailyPlanner(dec20)
                awaitState("Expected Daily Clock View open on Dec 20") {
                    vm.uiState.value.currentTab == DashboardTab.HOME &&
                        vm.uiState.value.isDailyPlannerOpen &&
                        vm.uiState.value.selectedDateKey == "2026-12-20"
                }

                // Flip clock side and add a scheduled activity on Dec 20
                val initialPmSide = vm.uiState.value.isPmCoinSide
                val expectedPmSide = !initialPmSide
                vm.toggleCoinFlip()
                vm.addCustomActivity("Deep Work", "15:00", "16:30", 0xFF8ABCE2L, BlockIcon.CODE)
                awaitState("Expected flipped clock side and Deep Work activity on Dec 20") {
                    vm.uiState.value.isPmCoinSide == expectedPmSide &&
                        vm.uiState.value.upcomingActivities.any { it.title.startsWith("Deep Work") }
                }

                // 3. Switch to My Goals -> Return to Home -> Same Daily Clock View (Dec 20)
                vm.selectTab(DashboardTab.HABITS)
                awaitState("Expected HABITS tab while keeping Dec 20 open") {
                    vm.uiState.value.currentTab == DashboardTab.HABITS &&
                        vm.uiState.value.isDailyPlannerOpen &&
                        vm.uiState.value.selectedDateKey == "2026-12-20"
                }

                vm.selectTab(DashboardTab.HOME)
                awaitState("Expected returning to HOME to show Dec 20 clock and state") {
                    vm.uiState.value.currentTab == DashboardTab.HOME &&
                        vm.uiState.value.isDailyPlannerOpen &&
                        vm.uiState.value.selectedDateKey == "2026-12-20" &&
                        vm.uiState.value.isPmCoinSide == expectedPmSide &&
                        vm.uiState.value.upcomingActivities.any { it.title.startsWith("Deep Work") }
                }

                // 4. Switch to Statistics -> Return to Home -> Same Daily Clock View (Dec 20)
                vm.selectTab(DashboardTab.STATS)
                awaitState("Expected STATS tab while keeping Dec 20 open") {
                    vm.uiState.value.currentTab == DashboardTab.STATS &&
                        vm.uiState.value.isDailyPlannerOpen
                }

                // Tapping Home tab stays on Dec 20 clock; tapping Home again also stays on Dec 20 clock
                vm.selectTab(DashboardTab.HOME)
                vm.selectTab(DashboardTab.HOME)
                awaitState("Expected repeated HOME taps to preserve Dec 20 clock") {
                    vm.uiState.value.currentTab == DashboardTab.HOME &&
                        vm.uiState.value.isDailyPlannerOpen &&
                        vm.uiState.value.selectedDateKey == "2026-12-20" &&
                        vm.uiState.value.isPmCoinSide == expectedPmSide
                }

                // 5. Explicit Back from Daily Clock View -> Days View (selectedDateKey NOT wiped)
                vm.backToCalendar()
                awaitState("Expected explicit back to return to Days View without wiping date") {
                    vm.uiState.value.currentTab == DashboardTab.HOME &&
                        !vm.uiState.value.isDailyPlannerOpen &&
                        vm.uiState.value.selectedDateKey == "2026-12-20"
                }

                // Switching tabs while on Days View stays on Days View when returning to Home
                vm.selectTab(DashboardTab.HABITS)
                vm.selectTab(DashboardTab.HOME)
                awaitState("Expected returning from HABITS to stay on Days View") {
                    vm.uiState.value.currentTab == DashboardTab.HOME &&
                        !vm.uiState.value.isDailyPlannerOpen
                }

                // 6. Select a different day (Dec 22) -> New day's clock appears
                vm.openDailyPlanner(dec22)
                awaitState("Expected opening Dec 22 clock") {
                    vm.uiState.value.isDailyPlannerOpen &&
                        vm.uiState.value.selectedDateKey == "2026-12-22"
                }

                // 7. Switch between tabs again -> Newly selected day (Dec 22) remains visible
                vm.selectTab(DashboardTab.HABITS)
                vm.selectTab(DashboardTab.STATS)
                vm.selectTab(DashboardTab.HOME)
                awaitState("Expected returning to HOME to preserve newly selected Dec 22") {
                    vm.uiState.value.currentTab == DashboardTab.HOME &&
                        vm.uiState.value.isDailyPlannerOpen &&
                        vm.uiState.value.selectedDateKey == "2026-12-22"
                }

                collectJob.cancel()
                Thread.sleep(50)
                } finally {
                    db.close()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun composeNavigation_backButtonAndTabStateHolder_preserveClockAndModeState() {
        val dec20 = LocalDate.of(2026, 12, 20)
        val dec22 = LocalDate.of(2026, 12, 22)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
        val repo = WellnessRepository(
            dao = db.wellnessDao(),
            goalDao = db.goalTreeDao(),
            todayKey = dec20.toString()
        )
        val vm = WellnessViewModel(
            repository = repo,
            aiRepository = PlaceholderAiCoachRepository(),
            initialToday = dec20,
            enableClockTicker = false
        )

        var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null

        composeTestRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val tabStateHolder = rememberSaveableStateHolder()

            SketchbookTheme {
                androidx.compose.material3.Scaffold(
                    bottomBar = {
                        ThreeItemBottomNavBar(
                            currentTab = uiState.currentTab,
                            onSelectTab = vm::selectTab
                        )
                    }
                ) { padding ->
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier.padding(padding)
                    ) {
                        val key = when (uiState.currentTab) {
                            DashboardTab.HOME -> if (uiState.isDailyPlannerOpen) "home_day_${uiState.selectedDateKey}" else "home_calendar"
                            DashboardTab.STATS -> "stats"
                            DashboardTab.HABITS -> "habits"
                        }
                        tabStateHolder.SaveableStateProvider(key = key) {
                            when (uiState.currentTab) {
                                DashboardTab.HOME -> if (uiState.isDailyPlannerOpen) {
                                    HomeDashboardScreen(
                                        uiState = uiState,
                                        onOpenProfile = {},
                                        onBackToCalendar = vm::backToCalendar,
                                        onToggleCoinFlip = vm::toggleCoinFlip,
                                        onOpenExpandedClock = {},
                                        onSelectBlock = {},
                                        onDragBlockTo = { _ -> },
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
                                } else {
                                    androidx.compose.material3.Text(
                                        text = "DAYS_VIEW",
                                        modifier = androidx.compose.ui.Modifier.testTag("days_view_marker")
                                    )
                                }
                                DashboardTab.STATS -> StatsScreen(
                                    uiState = uiState,
                                    onBackHome = { vm.selectTab(DashboardTab.HOME) }
                                )
                                DashboardTab.HABITS -> GoalsMindMapScreen(
                                    uiState = uiState,
                                    onCreateGoalNode = { _, _, _, _ -> },
                                    onUpdateGoalNode = { _, _, _, _ -> },
                                    onDeleteGoalNode = {},
                                    onCreateGoalActivity = { _, _, _, _, _, _, _ -> },
                                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                                    onArchiveGoalActivity = {},
                                    onQuickLog = {},
                                    onUpdateGoalPercent = { _, _ -> },
                                    onBackHome = { vm.selectTab(DashboardTab.HOME) },
                                    onOpenProfile = {}
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1. Fresh launch -> Days View
        composeTestRule.onNodeWithTag("days_view_marker").assertIsDisplayed()

        // 2. Open Dec 20 -> Daily Clock View
        composeTestRule.runOnIdle { vm.openDailyPlanner(dec20) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("days_view_marker").assertDoesNotExist()
        assertEquals("2026-12-20", vm.uiState.value.selectedDateKey)

        // 3. Switch to My Goals, toggle Play Mode, and press system Back -> returns to Dec 20 clock
        composeTestRule.runOnIdle { vm.selectTab(DashboardTab.HABITS) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goals_mode_toggle_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goals_mode_toggle_button")
            .assertContentDescriptionEquals("Play mode active. Switch to edit mode")

        composeTestRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeTestRule.waitForIdle()
        assertEquals(DashboardTab.HOME, vm.uiState.value.currentTab)
        assertTrue(vm.uiState.value.isDailyPlannerOpen)
        assertEquals("2026-12-20", vm.uiState.value.selectedDateKey)

        // 4. Switch to Statistics and press system Back -> returns to Dec 20 clock
        composeTestRule.runOnIdle { vm.selectTab(DashboardTab.STATS) }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeTestRule.waitForIdle()
        assertEquals(DashboardTab.HOME, vm.uiState.value.currentTab)
        assertTrue(vm.uiState.value.isDailyPlannerOpen)
        assertEquals("2026-12-20", vm.uiState.value.selectedDateKey)

        // Confirm My Goals Play Mode was preserved via SaveableStateHolder
        composeTestRule.runOnIdle { vm.selectTab(DashboardTab.HABITS) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goals_mode_toggle_button")
            .assertContentDescriptionEquals("Play mode active. Switch to edit mode")

        // Return to Home (Dec 20 clock) and press Android system Back -> returns to Days View
        composeTestRule.runOnIdle { vm.selectTab(DashboardTab.HOME) }
        composeTestRule.waitForIdle()
        assertTrue(vm.uiState.value.isDailyPlannerOpen)
        composeTestRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("days_view_marker").assertIsDisplayed()
        assertFalse(vm.uiState.value.isDailyPlannerOpen)

        // Open Dec 22 and switch across tabs -> stays on Dec 22 clock
        composeTestRule.runOnIdle { vm.openDailyPlanner(dec22) }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { vm.selectTab(DashboardTab.STATS) }
        composeTestRule.runOnIdle { vm.selectTab(DashboardTab.HABITS) }
        composeTestRule.runOnIdle { vm.selectTab(DashboardTab.HOME) }
        composeTestRule.waitForIdle()
        assertTrue(vm.uiState.value.isDailyPlannerOpen)
        assertEquals("2026-12-22", vm.uiState.value.selectedDateKey)
        } finally {
            db.close()
        }
    }
}

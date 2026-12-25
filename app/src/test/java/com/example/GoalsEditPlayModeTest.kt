package com.example

import android.content.Context
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.data.repository.GoalMutationResult
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.ui.screens.GoalsMindMapScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class GoalsEditPlayModeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun editAndPlayModes_switchIconsAndRouteClicksWithoutSideEffects() {
        val root = GoalNode("g1", "Health", null, 1, 0xFF7CB7F8L, BlockIcon.DUMBBELL, 0)
        val builtInAct = GoalActivity(
            id = "a_builtin",
            title = "Run 5k",
            goalId = "g1",
            description = "Easy pace",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFF7CB7F8L,
            icon = BlockIcon.DUMBBELL,
            defaultDurationMins = 30
        )
        val customIconAct = GoalActivity(
            id = "a_custom",
            title = "Breathwork",
            goalId = "g1",
            description = "",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFFE5BC63L,
            icon = BlockIcon.iconify("lucide:wind"),
            defaultDurationMins = 15
        )
        val playedActivities = mutableListOf<GoalActivity>()

        composeTestRule.setContent {
            SketchbookTheme {
                GoalsMindMapScreen(
                    uiState = WellnessUiState(
                        goalNodes = listOf(root),
                        goalActivities = listOf(builtInAct, customIconAct)
                    ),
                    onCreateGoalNode = { _, _, _, _ -> },
                    onUpdateGoalNode = { _, _, _, _ -> },
                    onDeleteGoalNode = {},
                    onCreateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onArchiveGoalActivity = {},
                    onQuickLog = {},
                    onUpdateGoalPercent = { _, _ -> },
                    onBackHome = {},
                    onOpenProfile = {},
                    onPlayGoalActivity = { playedActivities += it }
                )
            }
        }

        // Default is Edit Mode: mode button shows edit state, activities show pencil icons
        composeTestRule.onNodeWithTag("goals_mode_toggle_button")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Edit mode active. Switch to play mode")
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_edit_a_builtin", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_edit_a_custom", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_play_a_builtin", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_play_a_custom", useUnmergedTree = true).assertDoesNotExist()

        // Tapping an activity in Edit Mode opens editor and does NOT start Focus Mode
        composeTestRule.onNodeWithTag("goal_activity_badge_a_builtin").performClick()
        composeTestRule.onNodeWithTag("goal_activity_editor_dialog").assertIsDisplayed()
        assertTrue(playedActivities.isEmpty())
        composeTestRule.onNodeWithText("Cancel").performClick()
        composeTestRule.waitForIdle()

        // Switch to Play Mode -> must NOT trigger editing or play
        composeTestRule.onNodeWithTag("goals_mode_toggle_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goals_mode_toggle_button")
            .assertContentDescriptionEquals("Play mode active. Switch to edit mode")
        composeTestRule.onNodeWithTag("goal_activity_editor_dialog").assertDoesNotExist()
        assertTrue(playedActivities.isEmpty())

        // All activity badges immediately swap pencil icon for their own icon
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_play_a_builtin", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_play_a_custom", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_edit_a_builtin", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_edit_a_custom", useUnmergedTree = true).assertDoesNotExist()

        // Tapping custom-icon activity in Play Mode immediately invokes onPlayGoalActivity preserving icon & goal
        composeTestRule.onNodeWithTag("goal_activity_badge_a_custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goal_activity_editor_dialog").assertDoesNotExist()
        assertEquals(1, playedActivities.size)
        assertEquals(customIconAct.id, playedActivities.single().id)
        assertEquals(customIconAct.goalId, playedActivities.single().goalId)
        assertEquals(customIconAct.title, playedActivities.single().title)
        assertEquals(customIconAct.icon, playedActivities.single().icon)

        // Switching back to Edit Mode restores pencil icons
        composeTestRule.onNodeWithTag("goals_mode_toggle_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_edit_a_builtin", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("goal_activity_badge_mode_edit_a_custom", useUnmergedTree = true).assertExists()
        assertEquals(1, playedActivities.size)
    }

    @Test
    fun relocatedAddRootButton_sitsAtAvatarTopRight_andPreservesLevel1BehaviorAndProfileClick() {
        var profileClicks = 0
        val createdRootTitle = mutableListOf<String>()

        composeTestRule.setContent {
            SketchbookTheme {
                GoalsMindMapScreen(
                    uiState = WellnessUiState(),
                    onCreateGoalNode = { title, parentId, _, _ ->
                        assertEquals(null, parentId)
                        createdRootTitle += title
                    },
                    onUpdateGoalNode = { _, _, _, _ -> },
                    onDeleteGoalNode = {},
                    onCreateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onArchiveGoalActivity = {},
                    onQuickLog = {},
                    onUpdateGoalPercent = { _, _ -> },
                    onBackHome = {},
                    onOpenProfile = { profileClicks++ }
                )
            }
        }

        val toggleBounds = composeTestRule.onNodeWithTag("goals_mode_toggle_button").getUnclippedBoundsInRoot()
        val addBounds = composeTestRule.onNodeWithTag("goals_add_root_button").getUnclippedBoundsInRoot()
        val avatarBounds = composeTestRule.onNodeWithTag("goals_center_profile").getUnclippedBoundsInRoot()

        val toggleCenterY = (toggleBounds.top + toggleBounds.bottom) / 2
        val addCenterX = (addBounds.left + addBounds.right) / 2
        val addCenterY = (addBounds.top + addBounds.bottom) / 2
        val avatarCenterX = (avatarBounds.left + avatarBounds.right) / 2
        val avatarCenterY = (avatarBounds.top + avatarBounds.bottom) / 2

        // Confirm (+) moved out of the top header to the upper-right shoulder of the center avatar
        assertTrue("Expected (+) below header toggle", addCenterY > toggleCenterY)
        assertTrue("Expected (+) to the right of avatar center", addCenterX > avatarCenterX)
        assertTrue("Expected (+) above avatar center", addCenterY < avatarCenterY)

        // Tapping (+) opens New Main Goal dialog WITHOUT triggering profile click
        composeTestRule.onNodeWithTag("goals_add_root_button").performClick()
        composeTestRule.onNodeWithText("New Main Goal").assertIsDisplayed()
        assertEquals(0, profileClicks)
        composeTestRule.onNodeWithText("Cancel").performClick()
        composeTestRule.waitForIdle()

        // Tapping avatar still opens profile
        composeTestRule.onNodeWithTag("goals_center_profile").performClick()
        assertEquals(1, profileClicks)
    }

    @Test
    fun relocatedAddRootButton_respectsMaxMainGoalsLimitNotice() {
        val fiveRoots = (1..WellnessRepository.MAX_MAIN_GOALS).map { idx ->
            GoalNode("g$idx", "Goal $idx", null, 1, 0xFF7CB7F8L, BlockIcon.BOOK, idx)
        }
        composeTestRule.setContent {
            SketchbookTheme {
                GoalsMindMapScreen(
                    uiState = WellnessUiState(goalNodes = fiveRoots),
                    onCreateGoalNode = { _, _, _, _ -> },
                    onUpdateGoalNode = { _, _, _, _ -> },
                    onDeleteGoalNode = {},
                    onCreateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onArchiveGoalActivity = {},
                    onQuickLog = {},
                    onUpdateGoalPercent = { _, _ -> },
                    onBackHome = {},
                    onOpenProfile = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("goals_add_root_button").performClick()
        composeTestRule.onNodeWithTag("root_goal_limit_banner").assertIsDisplayed()
    }

    @Test
    fun repositoryAndViewModel_playGoalActivity_addsToTimelinePreservesGoalAndCustomIcon_andLaunchesFocus() {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val context = ApplicationProvider.getApplicationContext<Context>()
                val db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
                try {
                    val today = "2026-12-20"
                    val ownerKey = "google:uid-play-mode"
                    val offlineRemote = object : com.example.data.repository.FirestoreWellnessDataSource by NoOpFirestoreWellnessDataSource {
                        override val isEnabled: Boolean = true
                        override fun verifyAuthenticatedUid(expectedUid: String): Result<String> =
                            Result.failure(IllegalStateException("Offline"))
                        override suspend fun upsertGoalActivities(uid: String, activities: List<com.example.data.local.GoalActivityEntity>): Result<Unit> =
                            Result.failure(IllegalStateException("Offline"))
                        override suspend fun upsertScheduledActivities(uid: String, scheduled: List<com.example.data.local.ScheduledActivityEntity>): Result<Unit> =
                            Result.failure(IllegalStateException("Offline"))
                        override suspend fun upsertScheduleBlocks(uid: String, blocks: List<com.example.data.local.ScheduleBlockEntity>): Result<Unit> =
                            Result.failure(IllegalStateException("Offline"))
                        override suspend fun upsertUpcomingActivities(uid: String, activities: List<com.example.data.local.UpcomingActivityEntity>): Result<Unit> =
                            Result.failure(IllegalStateException("Offline"))
                    }
                    val repo = WellnessRepository(
                        dao = db.wellnessDao(),
                        goalDao = db.goalTreeDao(),
                        ownerKey = ownerKey,
                        firebaseUid = "uid-play-mode",
                        remoteDataSource = offlineRemote,
                        syncOutboxDao = db.syncOutboxDao(),
                        todayKey = today
                    )
                    val goal = repo.createGoalNode("Music", null, 0xFFE5BC63L, BlockIcon.MUSIC) as GoalMutationResult.Success
                    val customIcon = BlockIcon.iconify("lucide:guitar")
                    val gAct = repo.createGoalActivity(
                        goalId = goal.id,
                        title = "Scale Drills",
                        description = "Pentatonic",
                        status = GoalActivityStatus.ACTIVE,
                        fillHex = 0xFFE5BC63L,
                        icon = customIcon,
                        defaultDurationMins = 25
                    )!!

                    val now = LocalDateTime.of(2026, 12, 20, 14, 15)
                    val nowMs = 1_797_776_100_000L
                    val started = repo.startGoalActivityFocusSession(
                        activity = gAct,
                        dateKey = today,
                        startMins24 = 14 * 60 + 15,
                        nowEpochMillis = nowMs
                    )
                    assertNotNull(started)
                    started!!

                    assertEquals("Scale Drills", started.label)
                    assertEquals(customIcon, started.icon)
                    assertEquals(goal.id, started.goalId)
                    assertEquals(gAct.id, started.activityId)
                    assertNotNull(started.scheduledActivityId)
                    assertTrue("Expected live-start Play session ID marker", started.id.contains("goal-sched-play-"))
                    assertEquals(BlockExecutionStatus.IN_PROGRESS, started.effectiveStatus)
                    assertEquals(nowMs, started.focusStartedAtEpochMillis)
                    assertEquals(0L, started.focusElapsedMs)
                    assertEquals("14:15", started.start)
                    assertEquals("14:40", started.end)
                    assertFalse(started.isCompleted)
                    assertFalse(started.isManualFocus)

                    // Confirm Timeline UpcomingActivity and ScheduledActivity records match and carry Goal link
                    val upcoming = repo.upcomingActivitiesForDateFlow(today).first().first { it.activityId == gAct.id }
                    assertEquals(goal.id, upcoming.goalId)
                    assertEquals(customIcon, upcoming.icon)
                    assertEquals(started.id, upcoming.linkedBlockId)
                    assertEquals(started.scheduledActivityId, upcoming.scheduledActivityId)

                    val sa = db.goalTreeDao().getScheduledActivityById(started.scheduledActivityId!!, ownerKey)
                    assertNotNull(sa)
                    assertEquals(gAct.id, sa!!.activityId)

                    // Confirm outbox queued all 3 linked entities for Firebase sync
                    val pending = db.syncOutboxDao().getPendingChangesOnce(ownerKey)
                    assertTrue(pending.any { it.entityType == PendingSyncEntityType.SCHEDULED_ACTIVITY && it.entityId == sa.id })
                    assertTrue(pending.any { it.entityType == PendingSyncEntityType.SCHEDULE_BLOCK && it.entityId == started.id })
                    assertTrue(pending.any { it.entityType == PendingSyncEntityType.UPCOMING_ACTIVITY && it.entityId == upcoming.id })

                    // Verify ViewModel launch sets Focus Mode visible with preserved block
                    val vm = WellnessViewModel(
                        repository = repo,
                        aiRepository = PlaceholderAiCoachRepository(),
                        initialToday = now.toLocalDate(),
                        enableClockTicker = false
                    )
                    val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
                        vm.uiState.collect {}
                    }
                    advanceUntilIdle()

                    vm.startGoalActivityFocus(gAct, nowDateTime = now, nowEpochMillis = nowMs + 1000L)
                    val waitDeadline = System.currentTimeMillis() + 5000L
                    while (!vm.uiState.value.isFocusScreenVisible && System.currentTimeMillis() < waitDeadline) {
                        advanceUntilIdle()
                        Thread.sleep(25)
                    }
                    advanceUntilIdle()

                    assertTrue("Expected Focus Mode screen to open", vm.uiState.value.isFocusScreenVisible)
                    val activeBlock = vm.uiState.value.activeFocusBlock
                    assertNotNull("Expected active focus block", activeBlock)
                    assertEquals(goal.id, activeBlock!!.goalId)
                    assertEquals(gAct.id, activeBlock.activityId)
                    assertEquals(customIcon, activeBlock.icon)
                    assertEquals("Scale Drills", activeBlock.label)
                    collectJob.cancel()
                    // Give WhileSubscribed flows a beat to tear down before closing SQLite pool
                    Thread.sleep(50)
                } finally {
                    db.close()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}

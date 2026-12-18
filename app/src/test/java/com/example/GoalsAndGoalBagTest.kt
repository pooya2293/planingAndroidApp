package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.data.repository.GoalMutationResult
import com.example.data.repository.WellnessRepository
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.UpcomingActivity
import com.example.ui.components.GoalBagDialog
import com.example.ui.components.ManualFocusDialog
import com.example.ui.components.UpcomingActivitiesCard
import com.example.ui.screens.GoalsMindMapScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class GoalsAndGoalBagTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var db: WellnessDatabase
    private lateinit var repo: WellnessRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = WellnessRepository(
            dao = db.wellnessDao(),
            todayKey = "2026-12-14",
            goalDao = db.goalTreeDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun repository_seedsDefaultSixBranchGoalTree_withUniqueIconsAndSeedOncePersistence() = runBlocking {
        val userRepo = WellnessRepository(
            dao = db.wellnessDao(),
            todayKey = "2026-12-14",
            goalDao = db.goalTreeDao(),
            ownerKey = "local:user-alpha"
        )
        userRepo.ensureSeeded("2026-12-14")
        val nodes = userRepo.goalNodesFlow.first()
        val roots = nodes.filter { it.parentGoalId == null }.sortedBy { it.sortOrder }
        assertEquals(6, roots.size)
        assertEquals(
            listOf("Work", "University", "Entertainment", "Sports", "Health", "Learning"),
            roots.map { it.title }
        )
        assertEquals(33, nodes.size) // 6 Level-1 + 27 Level-2 sub-goals

        fun childrenOf(rootTitle: String): List<String> {
            val parent = roots.first { it.title == rootTitle }
            return nodes.filter { it.parentGoalId == parent.id }
                .sortedBy { it.sortOrder }
                .map { it.title }
        }

        assertEquals(listOf("Learning", "Career Development", "Project 1", "Project 2"), childrenOf("Work"))
        assertEquals(listOf("Studying", "Practice", "Project 1", "Project 2", "Exams"), childrenOf("University"))
        assertEquals(listOf("Gaming", "Novels", "Going Out", "Movies & TV Shows", "YouTube"), childrenOf("Entertainment"))
        assertEquals(listOf("Cardio", "Weight Training", "Chess", "Swimming"), childrenOf("Sports"))
        assertEquals(listOf("Reading", "Meditation", "Supplements", "Diet Plan", "Relationships"), childrenOf("Health"))
        assertEquals(listOf("Books", "Videos", "English Language", "Programming"), childrenOf("Learning"))

        // Every single main goal and sub-goal has its own distinct, bundled offline icon
        val iconKeys = nodes.map { it.icon.key }
        assertEquals(33, iconKeys.distinct().size)
        nodes.forEach { node ->
            val iconId = node.icon.iconifyId
            assertNotNull("Expected Iconify vector for ${node.title}", iconId)
            assertTrue(
                "Expected bundled SVG for ${node.title} ($iconId)",
                com.example.icons.OfflineIconCatalog.bundledVectors.containsKey(iconId)
            )
        }

        // Deleting all goals is respected on subsequent ensureSeeded calls and across new repository instances
        roots.forEach { userRepo.deleteGoalNode(it.id) }
        userRepo.ensureSeeded("2026-12-14")
        assertTrue(userRepo.goalNodesFlow.first().isEmpty())

        val reopenedRepo = WellnessRepository(
            dao = db.wellnessDao(),
            todayKey = "2026-12-14",
            goalDao = db.goalTreeDao(),
            ownerKey = "local:user-alpha"
        )
        reopenedRepo.ensureSeeded("2026-12-14")
        assertTrue(reopenedRepo.goalNodesFlow.first().isEmpty())
    }

    @Test
    fun repository_isolatesGoalsPerUserAccount_withoutCrossContamination() = runBlocking {
        val userARepo = WellnessRepository(
            dao = db.wellnessDao(),
            todayKey = "2026-12-14",
            goalDao = db.goalTreeDao(),
            ownerKey = "local:user-a"
        )
        val userBRepo = WellnessRepository(
            dao = db.wellnessDao(),
            todayKey = "2026-12-14",
            goalDao = db.goalTreeDao(),
            ownerKey = "google:user-b"
        )

        userARepo.ensureSeeded("2026-12-14")
        val aNodes = userARepo.goalNodesFlow.first()
        val aWork = aNodes.first { it.parentGoalId == null && it.title == "Work" }
        val aUni = aNodes.first { it.parentGoalId == null && it.title == "University" }

        // User A renames Work, deletes University, adds a custom goal and activity
        userARepo.updateGoalNode(aWork.id, "Freelance Studio", aWork.fillHex, BlockIcon.CODE)
        userARepo.deleteGoalNode(aUni.id)
        userARepo.createGoalNode("Side Hustle", null, 0xFF479D70L, BlockIcon.COFFEE)
        userARepo.createGoalActivity(
            goalId = aWork.id,
            title = "Client Pitch",
            description = "Prep deck",
            status = GoalActivityStatus.ACTIVE,
            fillHex = aWork.fillHex,
            icon = BlockIcon.BOOK,
            defaultDurationMins = 30
        )

        // Initialize User B on the same database: User B must receive the intact 33-node default tree
        userBRepo.ensureSeeded("2026-12-14")
        val bNodes = userBRepo.goalNodesFlow.first()
        val bRoots = bNodes.filter { it.parentGoalId == null }.sortedBy { it.sortOrder }
        assertEquals(33, bNodes.size)
        assertEquals(
            listOf("Work", "University", "Entertainment", "Sports", "Health", "Learning"),
            bRoots.map { it.title }
        )
        assertTrue(userBRepo.goalActivitiesFlow.first().isEmpty())

        // User A's edits/deletions remain intact and are never overwritten
        val aRefreshed = userARepo.goalNodesFlow.first()
        assertTrue(aRefreshed.any { it.title == "Freelance Studio" })
        assertTrue(aRefreshed.any { it.title == "Side Hustle" })
        assertTrue(aRefreshed.none { it.title == "University" })
        assertEquals(1, userARepo.goalActivitiesFlow.first().size)
    }

    @Test
    fun repository_enforcesTwentyGoalLimitAtLevel1AndLevel2_andUnlimitedActivities() = runBlocking {
        val emptyStartRepo = WellnessRepository(
            dao = db.wellnessDao(),
            todayKey = "2026-12-14",
            goalDao = db.goalTreeDao(),
            isDefaultGoalTreeSeeded = { true }
        )
        emptyStartRepo.ensureSeeded("2026-12-14")

        // Create 20 Level-1 main goals
        val rootIds = (1..20).map { idx ->
            val res = emptyStartRepo.createGoalNode("Root $idx", null, 0xFF8ABCE2L, BlockIcon.BOOK)
            assertTrue("Expected root #$idx to succeed", res is GoalMutationResult.Success)
            (res as GoalMutationResult.Success).id
        }
        // 21st Level-1 goal must be rejected
        val rootOverflow = emptyStartRepo.createGoalNode("Root 21", null, 0xFF8ABCE2L, BlockIcon.BOOK)
        assertTrue(rootOverflow is GoalMutationResult.Error)

        // Create 20 Level-2 sub-goals under Root 1
        val l2Ids = (1..20).map { idx ->
            val res = emptyStartRepo.createGoalNode("Sub $idx", rootIds.first(), 0xFFE5BC63L, BlockIcon.CODE)
            assertTrue("Expected sub #$idx to succeed", res is GoalMutationResult.Success)
            (res as GoalMutationResult.Success).id
        }
        val l2Overflow = emptyStartRepo.createGoalNode("Sub 21", rootIds.first(), 0xFFE5BC63L, BlockIcon.CODE)
        assertTrue(l2Overflow is GoalMutationResult.Error)

        // Create a Level-3 goal under Sub 1, and verify Level-4 is rejected
        val l3Res = emptyStartRepo.createGoalNode("Leaf 1", l2Ids.first(), 0xFF8DA4D0L, BlockIcon.MUSIC)
        assertTrue(l3Res is GoalMutationResult.Success)
        val l3Id = (l3Res as GoalMutationResult.Success).id
        val l4Forbidden = emptyStartRepo.createGoalNode("Too Deep", l3Id, 0xFF8DA4D0L, BlockIcon.MUSIC)
        assertTrue(l4Forbidden is GoalMutationResult.Error)

        // Unlimited activities: attach 25 activities directly to a single goal across levels without creating child goals
        val nodeCountBefore = emptyStartRepo.goalNodesFlow.first().size
        val createdActs = (1..25).map { idx ->
            emptyStartRepo.createGoalActivity(
                l3Id,
                "Practice Task $idx",
                "Unlimited step",
                GoalActivityStatus.ACTIVE,
                0xFFE5BC63L,
                BlockIcon.BOOK,
                15
            )
        }
        assertTrue(createdActs.all { it != null })
        assertEquals(25, emptyStartRepo.goalActivitiesFlow.first().size)
        assertEquals(nodeCountBefore, emptyStartRepo.goalNodesFlow.first().size)
    }

    @Test
    fun repository_scheduleGoalActivityMultipleTimes_withoutDuplicating_andDeletingGoalPreservesSchedule() = runBlocking {
        val emptyStartRepo = WellnessRepository(
            dao = db.wellnessDao(),
            todayKey = "2026-12-14",
            goalDao = db.goalTreeDao(),
            isDefaultGoalTreeSeeded = { true }
        )
        emptyStartRepo.ensureSeeded("2026-12-14")
        val goalRes = emptyStartRepo.createGoalNode("Learn English", null, 0xFF8ABCE2L, BlockIcon.BOOK) as GoalMutationResult.Success
        val subRes = emptyStartRepo.createGoalNode("Vocabulary", goalRes.id, 0xFF8DA4D0L, BlockIcon.BOOK) as GoalMutationResult.Success
        val activity = emptyStartRepo.createGoalActivity(
            goalId = subRes.id,
            title = "Anki 20m",
            description = "Spaced repetition",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFFE5BC63L,
            icon = BlockIcon.BOOK,
            defaultDurationMins = 20
        )!!

        // Schedule the same GoalActivity twice on different dates/times
        val sa1 = emptyStartRepo.scheduleGoalActivity(activity, "2026-12-14", "15:00", "15:20")
        val sa2 = emptyStartRepo.scheduleGoalActivity(activity, "2026-12-15", "09:00", "09:20")
        assertNotNull(sa1)
        assertNotNull(sa2)

        // GoalActivity must NOT be duplicated
        assertEquals(1, emptyStartRepo.goalActivitiesFlow.first().size)
        assertEquals(2, emptyStartRepo.scheduledActivitiesFlow.first().size)

        // Blocks carry activityId, goalId, and scheduledActivityId
        val day14Blocks = emptyStartRepo.scheduleBlocksForDateFlow("2026-12-14").first()
        val sa1NonNull = sa1!!
        val linkedBlock = day14Blocks.firstOrNull { it.scheduledActivityId == sa1NonNull.id }
        assertNotNull(linkedBlock)
        assertEquals(activity.id, linkedBlock!!.activityId)
        assertEquals(subRes.id, linkedBlock.goalId)

        // Editing GoalActivity updates linked non-completed scheduled block
        emptyStartRepo.updateGoalActivity(
            activityId = activity.id,
            title = "Anki 25m",
            description = "Updated",
            status = GoalActivityStatus.IN_PROGRESS,
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.CODE,
            defaultDurationMins = 25
        )
        val refreshedBlock = emptyStartRepo.scheduleBlocksForDateFlow("2026-12-14").first().first { it.scheduledActivityId == sa1NonNull.id }
        assertEquals("Anki 25m", refreshedBlock.label)

        // Deleting the parent goal removes goal nodes from hierarchy, while scheduled records remain intact
        assertTrue(emptyStartRepo.deleteGoalNode(goalRes.id))
        assertTrue(emptyStartRepo.goalNodesFlow.first().isEmpty())
        assertEquals(2, emptyStartRepo.scheduledActivitiesFlow.first().size)
        val survivingBlock = emptyStartRepo.scheduleBlocksForDateFlow("2026-12-14").first().firstOrNull { it.scheduledActivityId == sa1NonNull.id }
        assertNotNull(survivingBlock)
        assertEquals("Anki 25m", survivingBlock!!.label)
    }

    @Test
    fun repository_schedulesDifferentGoalActivitiesOnSameDay_withIndependentRowsAndBlocks() = runBlocking {
        repo.ensureSeeded("2026-12-14")
        val goal = repo.createGoalNode("Learning", null, 0xFF8ABCE2L, BlockIcon.BOOK) as GoalMutationResult.Success
        val firstActivity = repo.createGoalActivity(
            goalId = goal.id,
            title = "Read",
            description = "",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFFE5BC63L,
            icon = BlockIcon.BOOK,
            defaultDurationMins = 20
        )!!
        val secondActivity = repo.createGoalActivity(
            goalId = goal.id,
            title = "Practice",
            description = "",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFF8DA4D0L,
            icon = BlockIcon.MUSIC,
            defaultDurationMins = 20
        )!!

        val firstScheduled = checkNotNull(
            repo.scheduleGoalActivity(firstActivity, "2026-12-14", "15:00", "15:20")
        )
        val secondScheduled = checkNotNull(
            repo.scheduleGoalActivity(secondActivity, "2026-12-14", "15:30", "15:50")
        )

        assertTrue(firstScheduled.id != secondScheduled.id)
        val upcoming = repo.upcomingActivitiesForDateFlow("2026-12-14").first()
        assertEquals(2, upcoming.size)
        assertEquals(setOf(firstActivity.id, secondActivity.id), upcoming.mapNotNull { it.activityId }.toSet())
        assertEquals(2, upcoming.map { it.id }.toSet().size)

        val blocks = repo.scheduleBlocksForDateFlow("2026-12-14").first()
        assertEquals(2, blocks.size)
        assertEquals(setOf(firstScheduled.id, secondScheduled.id), blocks.mapNotNull { it.scheduledActivityId }.toSet())
    }

    @Test
    fun goalsMindMapScreen_plusButtonAlwaysShowsMandatoryChooser_evenAtLevel3() {
        val root = GoalNode("g1", "Learn English", null, 1, 0xFF8ABCE2L, BlockIcon.BOOK, 0)
        val sub = GoalNode("g2", "Speaking", "g1", 2, 0xFF8DA4D0L, BlockIcon.MUSIC, 0)
        val leaf = GoalNode("g3", "Accent", "g2", 3, 0xFFE5BC63L, BlockIcon.BOOK, 0)
        val attached1 = GoalActivity("a1", "Anki 20m", "g3", "", GoalActivityStatus.ACTIVE, 0xFFE5BC63L, BlockIcon.BOOK, 20)
        val attached2 = GoalActivity("a2", "Vocab Drill", "g3", "", GoalActivityStatus.ACTIVE, 0xFFE5BC63L, BlockIcon.BOOK, 15)
        val attached3 = GoalActivity("a3", "Listening 10m", "g3", "", GoalActivityStatus.ACTIVE, 0xFFE5BC63L, BlockIcon.MUSIC, 10)
        val attached4 = GoalActivity("a4", "Read Aloud", "g3", "", GoalActivityStatus.ACTIVE, 0xFFE5BC63L, BlockIcon.BOOK, 15)

        var createdActivityTitle: String? = null
        var createdActivityGoalId: String? = null

        val state = WellnessUiState(
            goalNodes = listOf(root, sub, leaf),
            goalActivities = listOf(attached1, attached2, attached3, attached4)
        )

        composeTestRule.setContent {
            SketchbookTheme {
                GoalsMindMapScreen(
                    uiState = state,
                    onCreateGoalNode = { _, _, _, _ -> },
                    onUpdateGoalNode = { _, _, _, _ -> },
                    onDeleteGoalNode = {},
                    onCreateGoalActivity = { gid, title, _, _, _, _, _ ->
                        createdActivityGoalId = gid
                        createdActivityTitle = title
                    },
                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onArchiveGoalActivity = {},
                    onQuickLog = {},
                    onUpdateGoalPercent = { _, _ -> },
                    onBackHome = {},
                    onOpenProfile = {}
                )
            }
        }

        // Verify center profile, zoom indicator 68%, mini-map, nodes, and ALL 4 detached activity badges
        composeTestRule.onNodeWithTag("goals_center_profile").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goals_zoom_label").assertIsDisplayed()
        composeTestRule.onNodeWithText("68%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goals_minimap").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_activity_badge_a1").assertExists()
        composeTestRule.onNodeWithTag("goal_activity_badge_a2").assertExists()
        composeTestRule.onNodeWithTag("goal_activity_badge_a3").assertExists()
        composeTestRule.onNodeWithTag("goal_activity_badge_a4").assertExists()

        // Click (+) on Level 3 node — chooser MUST NOT be skipped!
        composeTestRule.onNodeWithTag("goal_add_btn_g3").performClick()
        composeTestRule.onNodeWithTag("add_goal_or_activity_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("What would you like to add?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chooser_add_goal").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chooser_add_activity").assertIsDisplayed()

        // Tapping Add Goal on Level 3 displays depth limit notice instead of skipping
        composeTestRule.onNodeWithTag("chooser_add_goal").performClick()
        composeTestRule.onNodeWithTag("goal_limit_notice").assertIsDisplayed()

        // Tapping Add Activity opens GoalActivityEditorDialog directly attached to g3
        composeTestRule.onNodeWithTag("chooser_add_activity").performClick()
        composeTestRule.onNodeWithTag("goal_activity_editor_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_activity_title_input").performTextReplacement("Shadowing 15m")
        composeTestRule.onNodeWithTag("goal_activity_save_button").performClick()

        assertEquals("g3", createdActivityGoalId)
        assertEquals("Shadowing 15m", createdActivityTitle)
    }

    @Test
    fun goalBag_isolatesActivitiesStrictlyBySelectedGoal_andSchedulesFromClockCard() {
        val g1 = GoalNode("g1", "Learn English", null, 1, 0xFF8ABCE2L, BlockIcon.BOOK, 0)
        val g2 = GoalNode("g2", "Vocabulary", "g1", 2, 0xFF8DA4D0L, BlockIcon.BOOK, 0)
        val g3 = GoalNode("g3", "Shadowing", "g2", 3, 0xFFE5BC63L, BlockIcon.MUSIC, 0)

        val act1 = GoalActivity("a1", "Read Article", "g1", "", GoalActivityStatus.ACTIVE, 0xFF8ABCE2L, BlockIcon.BOOK, 30)
        val act3 = GoalActivity("a3", "Podcast Clip", "g3", "", GoalActivityStatus.ACTIVE, 0xFFE5BC63L, BlockIcon.MUSIC, 20)

        var scheduledActivity: GoalActivity? = null

        composeTestRule.setContent {
            SketchbookTheme {
                UpcomingActivitiesCard(
                    activities = emptyList(),
                    allScheduleBlocks = emptyList(),
                    onToggleCompleted = {},
                    onAddCustomActivity = { _, _, _, _, _ -> },
                    onUpdateActivity = { _, _, _, _, _, _ -> },
                    onDeleteActivity = {},
                    onAddClockBlock = { _, _, _, _, _, _ -> },
                    onUpdateScheduleBlock = { _, _, _, _, _, _ -> },
                    onReorderScheduleBlocks = { _, _ -> },
                    onDeleteScheduleBlock = {},
                    goalNodes = listOf(g1, g2, g3),
                    goalActivities = listOf(act1, act3),
                    onScheduleGoalActivity = { act, _, _, _, _, _ ->
                        scheduledActivity = act
                    }
                )
            }
        }

        // Open Goal Bag directly from UpcomingActivitiesCard
        composeTestRule.onNodeWithTag("open_goal_bag_button").performClick()
        composeTestRule.onNodeWithTag("goal_bag_dialog").assertIsDisplayed()

        // Initially only L1 goal (g1) is displayed and selected -> only act1 visible, g2/g3/act3 hidden
        composeTestRule.onNodeWithTag("goal_bag_goal_g1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_goal_g2").assertDoesNotExist()
        composeTestRule.onNodeWithTag("goal_bag_goal_g3").assertDoesNotExist()
        composeTestRule.onNodeWithTag("goal_bag_activity_a1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_activity_a3").assertDoesNotExist()

        // Tap L1 goal (g1) to expand its L2 child (g2), then select g2 (which also expands g3)
        composeTestRule.onNodeWithTag("goal_bag_goal_g1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goal_bag_goal_g2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_goal_g3").assertDoesNotExist()

        composeTestRule.onNodeWithTag("goal_bag_goal_g2").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goal_bag_no_activities").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_activity_a1").assertDoesNotExist()
        composeTestRule.onNodeWithTag("goal_bag_activity_a3").assertDoesNotExist()

        // Select Level 3 goal (g3) -> only act3 visible
        composeTestRule.onNodeWithTag("goal_bag_goal_g3").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goal_bag_activity_a3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_activity_a1").assertDoesNotExist()

        // Add selected activity to schedule
        composeTestRule.onNodeWithTag("goal_bag_schedule_confirm_button").performClick()
        assertEquals("a3", scheduledActivity?.id)
    }

    @Test
    fun goalBag_expandsAndCollapsesL1GoalsIndependently() {
        val g1a = GoalNode("l1_a", "Health", null, 1, 0xFFDF8578L, BlockIcon.DUMBBELL, 0)
        val g2a = GoalNode("l2_a", "Cardio", "l1_a", 2, 0xFFDF8578L, BlockIcon.DUMBBELL, 0)
        val g1b = GoalNode("l1_b", "Career", null, 1, 0xFF8ABCE2L, BlockIcon.CODE, 1)
        val g2b = GoalNode("l2_b", "Android", "l1_b", 2, 0xFF8ABCE2L, BlockIcon.CODE, 0)

        composeTestRule.setContent {
            SketchbookTheme {
                GoalBagDialog(
                    goalNodes = listOf(g1a, g2a, g1b, g2b),
                    goalActivities = emptyList(),
                    onCreateGoalActivity = { _, _, _, _, _, _, _, _ -> },
                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onScheduleGoalActivity = { _, _, _ -> },
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Initially only L1 goals are visible
        composeTestRule.onNodeWithTag("goal_bag_goal_l1_a").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_goal_l1_b").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_goal_l2_a").assertDoesNotExist()
        composeTestRule.onNodeWithTag("goal_bag_goal_l2_b").assertDoesNotExist()

        // Expand first L1 goal -> only its L2 child appears
        composeTestRule.onNodeWithTag("goal_bag_goal_l1_a").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goal_bag_goal_l2_a").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_goal_l2_b").assertDoesNotExist()

        // Expand second L1 goal independently -> both L2 children remain visible
        composeTestRule.onNodeWithTag("goal_bag_goal_l1_b").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goal_bag_goal_l2_a").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_goal_l2_b").assertIsDisplayed()

        // Collapse first L1 goal -> only its L2 child hides; second remains expanded
        composeTestRule.onNodeWithTag("goal_bag_goal_l1_a").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goal_bag_goal_l2_a").assertDoesNotExist()
        composeTestRule.onNodeWithTag("goal_bag_goal_l2_b").assertIsDisplayed()
    }

    @Test
    fun manualFocusDialog_showsGoalBagButtonBelowChooseActivity_andAppliesPickedGoalActivity() {
        val g1 = GoalNode("fg1", "Learning", null, 1, 0xFF8ABCE2L, BlockIcon.BOOK, 0)
        val gAct = GoalActivity("fa1", "Deep Reading", "fg1", "", GoalActivityStatus.ACTIVE, 0xFFE5BC63L, BlockIcon.BOOK, 40)
        val quickAct = UpcomingActivity(
            id = "u1",
            title = "Morning Run",
            durationLabel = "30m",
            progressFraction = 0f,
            fillHex = 0xFFDF8578L,
            icon = BlockIcon.DUMBBELL,
            isCompleted = false
        )
        var startedTitle = ""
        var startedDuration = 0

        composeTestRule.setContent {
            SketchbookTheme {
                ManualFocusDialog(
                    nowMins24 = 10 * 60,
                    activities = listOf(quickAct),
                    scheduleBlocks = emptyList(),
                    onStartFocus = { t, d, _, _ ->
                        startedTitle = t
                        startedDuration = d
                    },
                    onDismiss = {},
                    goalNodes = listOf(g1),
                    goalActivities = listOf(gAct)
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Choose an activity").assertIsDisplayed()
        composeTestRule.onNodeWithTag("manual_focus_goal_bag_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        // Opens existing GoalBagDialog
        composeTestRule.onNodeWithTag("goal_bag_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_activity_fa1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goal_bag_schedule_confirm_button").performClick()
        composeTestRule.waitForIdle()

        // Returns to Start Focus Session with picked title & duration applied
        composeTestRule.onNodeWithTag("goal_bag_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithText("Goal Bag • Deep Reading").assertIsDisplayed()
        composeTestRule.onNodeWithTag("manual_focus_start_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals("Deep Reading", startedTitle)
        assertEquals(40, startedDuration)
    }
}

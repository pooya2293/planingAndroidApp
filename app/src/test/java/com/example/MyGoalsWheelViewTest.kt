package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.ui.screens.GoalsMindMapScreen
import com.example.ui.screens.wheel.GoalWheelHierarchyBuilder
import com.example.ui.screens.wheel.MyGoalsViewMode
import com.example.ui.screens.wheel.WheelNodeEntry
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class MyGoalsWheelViewTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleGoals(): List<GoalNode> = listOf(
        GoalNode("l1_english", "Learn English", null, 1, 0xFF8ABCE2L, BlockIcon.BOOK, 0),
        GoalNode("l1_personal", "Personal Dev", null, 1, 0xFF2F948AL, BlockIcon.MUSIC, 1),
        GoalNode("l1_fitness", "Fitness", null, 1, 0xFFDF8578L, BlockIcon.DUMBBELL, 2),
        GoalNode("l2_reading", "Reading", "l1_english", 2, 0xFF8DA4D0L, BlockIcon.BOOK, 0),
        GoalNode("l2_speaking", "Speaking", "l1_english", 2, 0xFF8DA4D0L, BlockIcon.MUSIC, 1),
        GoalNode("l2_journal", "Journal", "l1_personal", 2, 0xFF9EAFF6L, BlockIcon.BOOK, 0),
        GoalNode("l2_mindful", "Mindful", "l1_personal", 2, 0xFF9EAFF6L, BlockIcon.MUSIC, 1),
        GoalNode("l3_fiction", "Fiction Books", "l2_reading", 3, 0xFFE5BC63L, BlockIcon.BOOK, 0),
        GoalNode("l3_academic", "Academic", "l2_reading", 3, 0xFFE5BC63L, BlockIcon.BOOK, 1),
        GoalNode("l4_notes", "Deep Notes", "l3_fiction", 4, 0xFFB5A7F8L, BlockIcon.CODE, 0)
    )

    private fun sampleActivities(): List<GoalActivity> = listOf(
        GoalActivity("act_vocab", "Anki 20m", "l2_speaking", "", GoalActivityStatus.ACTIVE, 0xFFE5BC63L, BlockIcon.BOOK, 20),
        GoalActivity("act_run", "Morning Run", "l1_fitness", "", GoalActivityStatus.ACTIVE, 0xFFDF8578L, BlockIcon.DUMBBELL, 30)
    )

    @Test
    fun hierarchyBuilder_preservesStrictParentChildContainment_andDynamicDeeperLevels() {
        val goals = sampleGoals()
        val acts = sampleActivities()

        // Initial collapsed state: ONLY Level 1 goals are visible
        val collapsed = GoalWheelHierarchyBuilder.buildLayout(
            goalNodes = goals,
            goalActivities = acts,
            expandedGoalIds = emptySet(),
            maxVisibleDepth = 3
        )
        assertEquals(3, collapsed.sectors.size)
        assertEquals(setOf("l1_english", "l1_personal", "l1_fitness"), collapsed.sectors.map { it.entry.id }.toSet())
        assertEquals(4, collapsed.maxAvailableDepth) // L4 exists dynamically!
        assertTrue(collapsed.connectors.isEmpty())

        // Expand ONLY Learn English -> reveals ONLY its Level 2 children; unrelated branches stay collapsed
        val expEng = GoalWheelHierarchyBuilder.buildLayout(
            goalNodes = goals,
            goalActivities = acts,
            expandedGoalIds = setOf("l1_english"),
            maxVisibleDepth = 3
        )
        val engParent = expEng.sectors.first { it.entry.id == "l1_english" }
        val engChildren = expEng.sectors.filter { it.depth == 2 }
        assertEquals(setOf("l2_reading", "l2_speaking"), engChildren.map { it.entry.id }.toSet())
        // Personal Dev & Fitness stay collapsed
        assertFalse(expEng.sectors.any { it.entry.id == "l2_journal" })
        assertFalse(expEng.sectors.any { it.entry.id == "act_run" })
        // Every child lies strictly inside its parent's angular sector
        engChildren.forEach { child ->
            assertTrue(child.startAngleDeg >= engParent.startAngleDeg - 0.01f)
            assertTrue(child.endAngleDeg <= engParent.endAngleDeg + 0.01f)
        }

        // Expand Reading (L2) and Fiction (L3) with maxVisibleDepth = 4 -> supports L3 and L4 strictly under parents
        val deep = GoalWheelHierarchyBuilder.buildLayout(
            goalNodes = goals,
            goalActivities = acts,
            expandedGoalIds = setOf("l1_english", "l2_reading", "l3_fiction"),
            maxVisibleDepth = 4
        )
        val readingSector = deep.sectors.first { it.entry.id == "l2_reading" }
        val l3Children = deep.sectors.filter { it.depth == 3 }
        assertEquals(setOf("l3_fiction", "l3_academic"), l3Children.map { it.entry.id }.toSet())
        l3Children.forEach { c ->
            assertTrue(c.startAngleDeg >= readingSector.startAngleDeg - 0.01f)
            assertTrue(c.endAngleDeg <= readingSector.endAngleDeg + 0.01f)
        }
        val fictionSector = deep.sectors.first { it.entry.id == "l3_fiction" }
        val l4Child = deep.sectors.first { it.entry.id == "l4_notes" }
        assertEquals(4, l4Child.depth)
        assertTrue(l4Child.startAngleDeg >= fictionSector.startAngleDeg - 0.01f)
        assertTrue(l4Child.endAngleDeg <= fictionSector.endAngleDeg + 0.01f)

        // Level selector L1 hides children strictly without altering underlying hierarchy or expanded IDs
        val l1Only = GoalWheelHierarchyBuilder.buildLayout(
            goalNodes = goals,
            goalActivities = acts,
            expandedGoalIds = setOf("l1_english", "l2_reading", "l3_fiction"),
            maxVisibleDepth = 1
        )
        assertEquals(3, l1Only.sectors.size)
        assertTrue(l1Only.sectors.all { it.depth == 1 })
    }

    @Test
    fun hierarchyBuilder_emptyBranchesShowNoIndicator_andHitTestRespectsRotationAndZoom() {
        val goals = listOf(
            GoalNode("leaf", "Leaf Goal", null, 1, 0xFF8ABCE2L, BlockIcon.BOOK, 0),
            GoalNode("parent", "Parent Goal", null, 1, 0xFF2F948AL, BlockIcon.MUSIC, 1),
            GoalNode("child", "Child", "parent", 2, 0xFF9EAFF6L, BlockIcon.BOOK, 0)
        )
        val layout = GoalWheelHierarchyBuilder.buildLayout(
            goalNodes = goals,
            goalActivities = emptyList(),
            expandedGoalIds = emptySet(),
            maxVisibleDepth = 3
        )
        val leafEntry = layout.sectors.first { it.entry.id == "leaf" }.entry as WheelNodeEntry.Goal
        val parentEntry = layout.sectors.first { it.entry.id == "parent" }.entry as WheelNodeEntry.Goal
        assertFalse(leafEntry.hasChildren)
        assertTrue(parentEntry.hasChildren)
        assertTrue(layout.connectors.isEmpty())

        // Rotate by 90 degrees and zoom to 1.5x -> hit test still finds the exact rotated sector
        val leafSector = layout.sectors.first { it.entry.id == "leaf" }
        val rot = 90f
        val zoom = 1.5f
        val midRad = Math.toRadians((leafSector.midAngleDeg + rot).toDouble())
        val cx = 400f
        val cy = 400f
        val radiusInWorld = 120f
        val tapX = cx + (radiusInWorld * zoom) * cos(midRad).toFloat()
        val tapY = cy + (radiusInWorld * zoom) * sin(midRad).toFloat()

        val hit = GoalWheelHierarchyBuilder.hitTestSector(
            tapX = tapX,
            tapY = tapY,
            centerX = cx,
            centerY = cy,
            rotationDeg = rot,
            zoom = zoom,
            baseInnerRadiusPx = 80f,
            ringThicknessPx = 90f,
            ringGapPx = 0f,
            sectors = layout.sectors
        )
        assertNotNull(hit)
        assertEquals("leaf", hit!!.entry.id)

        // Tapping inside the fixed profile hub returns null (does not hit any sector)
        val hubHit = GoalWheelHierarchyBuilder.hitTestSector(
            tapX = cx,
            tapY = cy,
            centerX = cx,
            centerY = cy,
            rotationDeg = rot,
            zoom = zoom,
            baseInnerRadiusPx = 80f,
            ringThicknessPx = 90f,
            ringGapPx = 0f,
            sectors = layout.sectors
        )
        assertNull(hubHit)
    }

    @Test
    fun switcherAndSharedState_syncsChangesBetweenOrbitAndWheelWithoutDuplicates_andShowsDynamicL4() {
        var state by mutableStateOf(
            WellnessUiState(
                goalNodes = sampleGoals(),
                goalActivities = sampleActivities()
            )
        )

        composeTestRule.setContent {
            SketchbookTheme(darkTheme = true) {
                GoalsMindMapScreen(
                    uiState = state,
                    isDarkTheme = true,
                    onCreateGoalNode = { title, parentId, fill, icon ->
                        state = state.copy(
                            goalNodes = state.goalNodes + GoalNode(
                                id = "new_${state.goalNodes.size}",
                                title = title,
                                parentGoalId = parentId,
                                level = if (parentId == null) 1 else 2,
                                fillHex = fill,
                                icon = icon
                            )
                        )
                    },
                    onUpdateGoalNode = { id, title, fill, icon ->
                        state = state.copy(
                            goalNodes = state.goalNodes.map {
                                if (it.id == id) it.copy(title = title, fillHex = fill, icon = icon) else it
                            }
                        )
                    },
                    onDeleteGoalNode = { id ->
                        state = state.copy(goalNodes = state.goalNodes.filterNot { it.id == id })
                    },
                    onCreateGoalActivity = { goalId, title, desc, status, fill, icon, dur ->
                        state = state.copy(
                            goalActivities = state.goalActivities + GoalActivity(
                                id = "act_new_${state.goalActivities.size}",
                                title = title,
                                goalId = goalId,
                                description = desc,
                                status = status,
                                fillHex = fill,
                                icon = icon,
                                defaultDurationMins = dur
                            )
                        )
                    },
                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onArchiveGoalActivity = { id ->
                        state = state.copy(goalActivities = state.goalActivities.filterNot { it.id == id })
                    },
                    onQuickLog = {},
                    onUpdateGoalPercent = { _, _ -> },
                    onBackHome = {},
                    onOpenProfile = {},
                    initialViewMode = MyGoalsViewMode.ORBIT
                )
            }
        }

        // Default Orbit View renders cleanly with the view switcher on top
        composeTestRule.onNodeWithTag("my_goals_view_switcher").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goals_minimap").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("goals_wheel_view").fetchSemanticsNodes().size)

        // Switch instantaneously to Wheel View
        composeTestRule.onNodeWithTag("view_switcher_wheel").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goals_wheel_view").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wheel_level_L1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wheel_level_L2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wheel_level_L3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wheel_level_L4").assertIsDisplayed() // dynamic deeper level!
        composeTestRule.onNodeWithTag("wheel_fit_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wheel_center_profile").assertIsDisplayed()

        // Only L1 goals shown initially (no L2/L3 expanded yet)
        composeTestRule.onNodeWithTag("wheel_goal_label_l1_english").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("wheel_goal_label_l2_reading").fetchSemanticsNodes().size)

        // Level selector L1 / L2 / L3 + Zoom controls do not duplicate records
        val initialNodeCount = state.goalNodes.size
        val initialActCount = state.goalActivities.size
        composeTestRule.onNodeWithTag("wheel_level_L1").performClick()
        composeTestRule.onNodeWithTag("wheel_zoom_in").performClick()
        composeTestRule.onNodeWithTag("wheel_zoom_out").performClick()
        composeTestRule.onNodeWithTag("wheel_fit_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(initialNodeCount, state.goalNodes.size)
        assertEquals(initialActCount, state.goalActivities.size)

        // Updating a goal via shared state immediately reflects in Wheel View
        composeTestRule.runOnIdle {
            state = state.copy(
                goalNodes = state.goalNodes.map {
                    if (it.id == "l1_english") it.copy(title = "Fluent English") else it
                }
            )
        }
        composeTestRule.waitForIdle()
        assertEquals("Fluent English", state.goalNodes.first { it.id == "l1_english" }.title)
        assertEquals(initialNodeCount, state.goalNodes.size)

        // Switching back to Orbit View keeps exact same records with zero duplicates
        composeTestRule.onNodeWithTag("view_switcher_orbit").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goals_minimap").assertIsDisplayed()
        assertEquals(initialNodeCount, state.goalNodes.size)
        assertEquals(initialActCount, state.goalActivities.size)
    }
}

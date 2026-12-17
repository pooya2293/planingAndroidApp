package com.example

import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.data.repository.WellnessRepository
import com.example.ui.screens.GoalMindMapLayout
import com.example.ui.screens.GoalTreeLayoutEngine
import com.example.ui.screens.MindMapBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class GoalTreeLayoutEngineTest {

    private fun assertZeroOverlaps(layout: GoalMindMapLayout) {
        val boxes = mutableListOf<Pair<String, MindMapBox>>()
        layout.positionedNodes.forEach { p ->
            boxes += "goal:${p.node.id}(${p.node.title})" to
                GoalTreeLayoutEngine.estimateNodeBox(p.node, p.xDp, p.yDp)
        }
        layout.activityBadges.forEach { b ->
            boxes += "act:${b.activity.id}(${b.activity.title})" to
                GoalTreeLayoutEngine.estimateActivityBox(b.activity, b.xDp, b.yDp)
        }
        val centerAvatarBox = MindMapBox(-48f, -48f, 48f, 48f)
        boxes.forEach { (label, box) ->
            assertFalse(
                "$label overlapped center avatar: $box",
                GoalTreeLayoutEngine.boxesOverlap(box, centerAvatarBox, padding = 2f)
            )
        }
        for (i in boxes.indices) {
            for (j in i + 1 until boxes.size) {
                val (labelA, boxA) = boxes[i]
                val (labelB, boxB) = boxes[j]
                assertFalse(
                    "Overlap detected between $labelA ($boxA) and $labelB ($boxB)",
                    GoalTreeLayoutEngine.boxesOverlap(boxA, boxB, padding = 0f)
                )
            }
        }
    }

    @Test
    fun defaultSixBranchGoalTree_hasZeroOverlaps() {
        val nodes = WellnessRepository.defaultGoalNodes("test-user").map { e ->
            GoalNode(
                id = e.id,
                title = e.title,
                parentGoalId = e.parentGoalId,
                level = e.level,
                fillHex = e.fillHex,
                icon = BlockIcon.fromKey(e.iconKey),
                sortOrder = e.sortOrder
            )
        }
        val layout = GoalTreeLayoutEngine.computeLayout(nodes, emptyList())
        assertEquals(33, layout.positionedNodes.size)
        assertZeroOverlaps(layout)
    }

    @Test
    fun twentyMainGoals_expandsDynamicallyWithZeroOverlaps() {
        val nodes = (1..20).map { i ->
            GoalNode(
                id = "r$i",
                title = "Main Goal $i",
                parentGoalId = null,
                level = 1,
                sortOrder = i - 1
            )
        }
        val layout = GoalTreeLayoutEngine.computeLayout(nodes, emptyList())
        assertEquals(20, layout.positionedNodes.size)
        assertZeroOverlaps(layout)
    }

    @Test
    fun twentySubGoalsUnderSingleParent_expandsDynamicallyWithZeroOverlaps() {
        val nodes = mutableListOf<GoalNode>()
        nodes += GoalNode("r1", "Work", null, 1, sortOrder = 0)
        nodes += GoalNode("r2", "Health", null, 1, sortOrder = 1)
        nodes += GoalNode("r3", "Learning", null, 1, sortOrder = 2)
        (1..20).forEach { i ->
            nodes += GoalNode("s$i", "Sub-goal Item $i", "r1", 2, sortOrder = i - 1)
        }
        val layout = GoalTreeLayoutEngine.computeLayout(nodes, emptyList())
        assertEquals(23, layout.positionedNodes.size)
        assertZeroOverlaps(layout)
    }

    @Test
    fun unlimitedActivitiesOnSingleGoal_allBadgesPlacedWithZeroOverlaps() {
        val nodes = listOf(
            GoalNode("r1", "Learning", null, 1, sortOrder = 0),
            GoalNode("r2", "Sports", null, 1, sortOrder = 1),
            GoalNode("s1", "English Language", "r1", 2, sortOrder = 0),
            GoalNode("l1", "Vocabulary", "s1", 3, sortOrder = 0)
        )
        val activities = (1..18).map { i ->
            GoalActivity(
                id = "act$i",
                title = "Drill $i 15m",
                goalId = if (i <= 14) "l1" else "r1",
                status = GoalActivityStatus.ACTIVE,
                sortOrder = i - 1
            )
        }
        val layout = GoalTreeLayoutEngine.computeLayout(nodes, activities)
        assertEquals(18, layout.activityBadges.size)
        assertZeroOverlaps(layout)
    }
}

package com.example.ui.screens.wheel

import android.content.Context
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalNode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * UI-only presentation switch for the My Goals screen.
 * Both modes read and mutate the exact same existing Goal Tree database and repository.
 */
enum class MyGoalsViewMode(val storageKey: String) {
    ORBIT("orbit"),
    WHEEL("wheel");

    companion object {
        fun fromKey(raw: String?): MyGoalsViewMode =
            entries.firstOrNull { it.storageKey == raw } ?: ORBIT
    }
}

/**
 * Lightweight UI preference helper for remembering Orbit vs Wheel view selection.
 * Never stores or duplicates any goal or activity data.
 */
object MyGoalsViewPreferences {
    private const val PREFS_NAME = "my_goals_ui_prefs"
    private const val KEY_VIEW_MODE = "view_mode"

    fun getViewMode(context: Context): MyGoalsViewMode = runCatching {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_VIEW_MODE, MyGoalsViewMode.ORBIT.storageKey)
        MyGoalsViewMode.fromKey(raw)
    }.getOrDefault(MyGoalsViewMode.ORBIT)

    fun setViewMode(context: Context, mode: MyGoalsViewMode) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_VIEW_MODE, mode.storageKey)
                .apply()
        }
    }
}

/**
 * Transient UI wrapper referencing an existing [GoalNode] or [GoalActivity] by its real ID.
 * Never persisted or stored outside the current composition frame.
 */
sealed class WheelNodeEntry {
    abstract val stableKey: String
    abstract val id: String
    abstract val title: String
    abstract val fillHex: Long
    abstract val icon: BlockIcon
    abstract val depth: Int
    abstract val parentGoalId: String?

    data class Goal(
        val node: GoalNode,
        override val depth: Int,
        val hasChildren: Boolean,
        val childGoalCount: Int,
        val activityCount: Int,
        val isExpanded: Boolean
    ) : WheelNodeEntry() {
        override val stableKey: String = "goal:${node.id}"
        override val id: String = node.id
        override val title: String = node.title
        override val fillHex: Long = node.fillHex
        override val icon: BlockIcon = node.icon
        override val parentGoalId: String? = node.parentGoalId
    }

    data class Activity(
        val activity: GoalActivity,
        override val depth: Int,
        override val parentGoalId: String
    ) : WheelNodeEntry() {
        override val stableKey: String = "activity:${activity.id}"
        override val id: String = activity.id
        override val title: String = activity.title
        override val fillHex: Long = activity.fillHex
        override val icon: BlockIcon = activity.icon
    }
}

data class WheelSector(
    val entry: WheelNodeEntry,
    val startAngleDeg: Float,
    val sweepAngleDeg: Float,
    val depth: Int,
    val siblingIndex: Int,
    val siblingCount: Int,
    val parentMidAngleDeg: Float,
    val parentId: String?
) {
    val midAngleDeg: Float get() = startAngleDeg + sweepAngleDeg / 2f
    val endAngleDeg: Float get() = startAngleDeg + sweepAngleDeg
}

data class WheelConnector(
    val parentId: String,
    val parentDepth: Int,
    val parentMidAngleDeg: Float,
    val childDepth: Int,
    val childMidAnglesDeg: List<Float>,
    val parentSweepStartDeg: Float,
    val parentSweepEndDeg: Float
)

data class WheelLayout(
    val sectors: List<WheelSector>,
    val connectors: List<WheelConnector>,
    val maxAvailableDepth: Int,
    val maxVisibleRingDepth: Int,
    val rootCount: Int
)

object GoalWheelHierarchyBuilder {

    /**
     * Derives the radial wheel layout strictly from existing [goalNodes] and [goalActivities]
     * using real `parentGoalId` / `goalId` relationships. Supports arbitrary hierarchy depth
     * (L1, L2, L3, L4, ...) without duplicating records or emitting empty sectors.
     */
    fun buildLayout(
        goalNodes: List<GoalNode>,
        goalActivities: List<GoalActivity>,
        expandedGoalIds: Set<String>,
        maxVisibleDepth: Int
    ): WheelLayout {
        if (goalNodes.isEmpty()) {
            return WheelLayout(
                sectors = emptyList(),
                connectors = emptyList(),
                maxAvailableDepth = 1,
                maxVisibleRingDepth = 1,
                rootCount = 0
            )
        }

        val nodeById = goalNodes.associateBy { it.id }
        val activeActivities = goalActivities.filter { !it.isArchived }

        val childrenByParent = goalNodes
            .filter { it.parentGoalId != null && it.parentGoalId in nodeById && it.parentGoalId != it.id }
            .groupBy { it.parentGoalId!! }
            .mapValues { (_, list) ->
                list.sortedWith(compareBy<GoalNode> { it.sortOrder }.thenBy { it.title.lowercase() })
            }

        val activitiesByGoal = activeActivities
            .filter { it.goalId in nodeById }
            .groupBy { it.goalId }
            .mapValues { (_, list) ->
                list.sortedWith(compareBy<GoalActivity> { it.sortOrder }.thenBy { it.title.lowercase() })
            }

        val rootNodes = goalNodes
            .filter { it.parentGoalId == null || it.parentGoalId !in nodeById || it.parentGoalId == it.id }
            .sortedWith(compareBy<GoalNode> { it.sortOrder }.thenBy { it.title.lowercase() })

        // Compute true maximum depth across arbitrary hierarchy levels (guarded against cycles).
        fun computeNodeMaxDepth(node: GoalNode, depth: Int, visited: Set<String>): Int {
            if (node.id in visited) return depth
            val nextVisited = visited + node.id
            val childGoals = childrenByParent[node.id].orEmpty()
            val attachedActs = activitiesByGoal[node.id].orEmpty()
            var maxD = depth
            if (attachedActs.isNotEmpty()) {
                maxD = maxOf(maxD, depth + 1)
            }
            for (child in childGoals) {
                maxD = maxOf(maxD, computeNodeMaxDepth(child, depth + 1, nextVisited))
            }
            return maxD
        }

        val maxAvailableDepth = rootNodes.maxOfOrNull {
            computeNodeMaxDepth(it, depth = 1, visited = emptySet())
        } ?: 1

        val clampedMaxDepth = maxVisibleDepth.coerceAtLeast(1)

        // Weight each node gently by its expanded direct children so expanded branches open smoothly
        // while keeping every descendant strictly inside its own parent's angular sector.
        fun computeWeight(node: GoalNode, depth: Int, visited: Set<String>): Float {
            if (node.id in visited || depth >= clampedMaxDepth || node.id !in expandedGoalIds) {
                return 1f
            }
            val nextVisited = visited + node.id
            val childGoals = childrenByParent[node.id].orEmpty()
            val attachedActs = activitiesByGoal[node.id].orEmpty()
            val totalDirect = childGoals.size + attachedActs.size
            if (totalDirect <= 0) return 1f
            val childGoalWeightSum = childGoals.sumOf {
                computeWeight(it, depth + 1, nextVisited).toDouble()
            }.toFloat()
            val rawWeight = childGoalWeightSum + attachedActs.size.toFloat() * 0.85f
            return if (depth == 1) {
                rawWeight.coerceIn(1.25f, 2.75f)
            } else {
                rawWeight.coerceIn(1.1f, 2.2f)
            }
        }

        val rootWeights = rootNodes.map { computeWeight(it, depth = 1, visited = emptySet()) }
        val totalRootWeight = rootWeights.sum().coerceAtLeast(1f)

        val sectors = mutableListOf<WheelSector>()
        val connectors = mutableListOf<WheelConnector>()

        fun emitNode(
            node: GoalNode,
            depth: Int,
            startAngleDeg: Float,
            sweepAngleDeg: Float,
            siblingIndex: Int,
            siblingCount: Int,
            parentMidAngleDeg: Float,
            parentId: String?,
            visited: Set<String>
        ) {
            if (node.id in visited) return
            val nextVisited = visited + node.id
            val childGoals = childrenByParent[node.id].orEmpty()
            val attachedActs = activitiesByGoal[node.id].orEmpty()
            val hasChildren = childGoals.isNotEmpty() || attachedActs.isNotEmpty()
            val isExpanded = hasChildren && node.id in expandedGoalIds && depth < clampedMaxDepth

            val sector = WheelSector(
                entry = WheelNodeEntry.Goal(
                    node = node,
                    depth = depth,
                    hasChildren = hasChildren,
                    childGoalCount = childGoals.size,
                    activityCount = attachedActs.size,
                    isExpanded = isExpanded
                ),
                startAngleDeg = startAngleDeg,
                sweepAngleDeg = sweepAngleDeg,
                depth = depth,
                siblingIndex = siblingIndex,
                siblingCount = siblingCount,
                parentMidAngleDeg = parentMidAngleDeg,
                parentId = parentId
            )
            sectors += sector

            if (!isExpanded) return

            val childEntriesCount = childGoals.size + attachedActs.size
            if (childEntriesCount == 0) return

            val childWeights = buildList {
                childGoals.forEach { add(computeWeight(it, depth + 1, nextVisited)) }
                repeat(attachedActs.size) { add(0.9f) }
            }
            val totalChildWeight = childWeights.sum().coerceAtLeast(1f)
            val childMidAngles = mutableListOf<Float>()

            var cursor = startAngleDeg
            var idx = 0
            for (childGoal in childGoals) {
                val childSweep = sweepAngleDeg * (childWeights[idx] / totalChildWeight)
                val childMid = cursor + childSweep / 2f
                childMidAngles += childMid
                emitNode(
                    node = childGoal,
                    depth = depth + 1,
                    startAngleDeg = cursor,
                    sweepAngleDeg = childSweep,
                    siblingIndex = idx,
                    siblingCount = childEntriesCount,
                    parentMidAngleDeg = sector.midAngleDeg,
                    parentId = node.id,
                    visited = nextVisited
                )
                cursor += childSweep
                idx++
            }
            for (activity in attachedActs) {
                val childSweep = sweepAngleDeg * (childWeights[idx] / totalChildWeight)
                val childMid = cursor + childSweep / 2f
                childMidAngles += childMid
                sectors += WheelSector(
                    entry = WheelNodeEntry.Activity(
                        activity = activity,
                        depth = depth + 1,
                        parentGoalId = node.id
                    ),
                    startAngleDeg = cursor,
                    sweepAngleDeg = childSweep,
                    depth = depth + 1,
                    siblingIndex = idx,
                    siblingCount = childEntriesCount,
                    parentMidAngleDeg = sector.midAngleDeg,
                    parentId = node.id
                )
                cursor += childSweep
                idx++
            }

            if (childMidAngles.isNotEmpty()) {
                connectors += WheelConnector(
                    parentId = node.id,
                    parentDepth = depth,
                    parentMidAngleDeg = sector.midAngleDeg,
                    childDepth = depth + 1,
                    childMidAnglesDeg = childMidAngles,
                    parentSweepStartDeg = startAngleDeg,
                    parentSweepEndDeg = startAngleDeg + sweepAngleDeg
                )
            }
        }

        // Anchor the first Level 1 root centered at 180° (pointing directly left in the half-wheel).
        val firstRootSweep = 360f * (rootWeights.first() / totalRootWeight)
        var cursorAngle = 180f - firstRootSweep / 2f
        rootNodes.forEachIndexed { index, root ->
            val sweep = 360f * (rootWeights[index] / totalRootWeight)
            emitNode(
                node = root,
                depth = 1,
                startAngleDeg = cursorAngle,
                sweepAngleDeg = sweep,
                siblingIndex = index,
                siblingCount = rootNodes.size,
                parentMidAngleDeg = cursorAngle + sweep / 2f,
                parentId = null,
                visited = emptySet()
            )
            cursorAngle += sweep
        }

        val maxVisibleRingDepth = sectors.maxOfOrNull { it.depth } ?: 1
        return WheelLayout(
            sectors = sectors,
            connectors = connectors,
            maxAvailableDepth = maxAvailableDepth,
            maxVisibleRingDepth = maxVisibleRingDepth,
            rootCount = rootNodes.size
        )
    }

    /**
     * Collects the IDs of a goal and all its descendants so collapsing a branch
     * cleanly hides its entire expanded subtree without mutating unrelated branches.
     */
    fun collectDescendantIds(rootId: String, goalNodes: List<GoalNode>): Set<String> {
        val childrenByParent = goalNodes
            .filter { it.parentGoalId != null }
            .groupBy { it.parentGoalId!! }
        val result = mutableSetOf<String>()
        val stack = ArrayDeque<String>()
        stack.addLast(rootId)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (!result.add(current)) continue
            childrenByParent[current].orEmpty().forEach { child ->
                if (child.id !in result) stack.addLast(child.id)
            }
        }
        return result
    }

    /**
     * Returns the visible [WheelSector] under `(tapX, tapY)`, checking outermost rings first.
     */
    fun hitTestSector(
        tapX: Float,
        tapY: Float,
        centerX: Float,
        centerY: Float,
        rotationDeg: Float,
        zoom: Float,
        baseInnerRadiusPx: Float,
        ringThicknessPx: Float,
        ringGapPx: Float,
        sectors: List<WheelSector>
    ): WheelSector? {
        if (zoom <= 0f || sectors.isEmpty()) return null
        val dx = (tapX - centerX) / zoom
        val dy = (tapY - centerY) / zoom
        val dist = hypot(dx, dy)
        if (dist < baseInnerRadiusPx) return null

        val screenAngle = normalizeAngle360((atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat())
        val wheelAngle = normalizeAngle360(screenAngle - rotationDeg)

        return sectors
            .asSequence()
            .sortedByDescending { it.depth }
            .firstOrNull { sector ->
                val innerR = ringInnerRadiusPx(sector.depth, baseInnerRadiusPx, ringThicknessPx, ringGapPx)
                val outerR = ringOuterRadiusPx(sector.depth, baseInnerRadiusPx, ringThicknessPx, ringGapPx)
                dist in innerR..outerR && isAngleInSector(wheelAngle, sector.startAngleDeg, sector.sweepAngleDeg)
            }
    }

    fun ringInnerRadiusPx(
        depth: Int,
        baseInnerRadiusPx: Float,
        ringThicknessPx: Float,
        ringGapPx: Float
    ): Float {
        val safeDepth = depth.coerceAtLeast(1)
        return baseInnerRadiusPx + (safeDepth - 1) * (ringThicknessPx + ringGapPx)
    }

    fun ringOuterRadiusPx(
        depth: Int,
        baseInnerRadiusPx: Float,
        ringThicknessPx: Float,
        ringGapPx: Float
    ): Float = ringInnerRadiusPx(depth, baseInnerRadiusPx, ringThicknessPx, ringGapPx) + ringThicknessPx

    fun normalizeAngle360(angleDeg: Float): Float {
        val mod = angleDeg % 360f
        return if (mod < 0f) mod + 360f else mod
    }

    fun isAngleInSector(angleDeg: Float, startDeg: Float, sweepDeg: Float): Boolean {
        if (sweepDeg >= 360f) return true
        if (sweepDeg <= 0f) return false
        val rel = normalizeAngle360(angleDeg - startDeg)
        return rel >= 0f && rel <= sweepDeg
    }
}

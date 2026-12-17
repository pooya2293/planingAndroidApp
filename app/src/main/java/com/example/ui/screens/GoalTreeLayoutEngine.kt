package com.example.ui.screens

import com.example.data.model.GoalActivity
import com.example.data.model.GoalNode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class PositionedGoalNode(
    val node: GoalNode,
    val xDp: Float,
    val yDp: Float,
    val angleDeg: Float,
    val parentXdp: Float,
    val parentYdp: Float
)

data class PositionedActivityBadge(
    val activity: GoalActivity,
    val ownerNode: PositionedGoalNode,
    val xDp: Float,
    val yDp: Float
)

data class MindMapBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class GoalMindMapLayout(
    val positionedNodes: List<PositionedGoalNode>,
    val activityBadges: List<PositionedActivityBadge>,
    val ringRadiiDp: List<Float>,
    val maxExtentRadiusDp: Float
)

private class MutableNodePos(
    val node: GoalNode,
    var x: Float,
    var y: Float,
    val angleDeg: Float,
    val parentId: String?
)

object GoalTreeLayoutEngine {

    private const val CENTER_AVATAR_SAFE_RADIUS_DP = 56f
    private const val BASE_L1_RADIUS_DP = 144f
    private const val MIN_TIER_GAP_L1_L2_DP = 118f
    private const val MIN_TIER_GAP_L2_L3_DP = 110f
    private const val NODE_CLEARANCE_DP = 10f
    private const val BADGE_CLEARANCE_DP = 7f

    fun nodeDiameterDp(level: Int): Float = when (level) {
        1 -> 58f
        2 -> 50f
        else -> 46f
    }

    fun estimateNodeBox(node: GoalNode, centerX: Float, centerY: Float): MindMapBox {
        val diam = nodeDiameterDp(node.level)
        val circleRadius = diam / 2f + 7f
        val estLabelW = (node.title.length * 6.7f + 22f).coerceIn(58f, 130f)
        val halfW = max(circleRadius, estLabelW / 2f)
        val topHalf = circleRadius
        val bottomHalf = diam / 2f + 24f
        return MindMapBox(
            left = centerX - halfW,
            top = centerY - topHalf,
            right = centerX + halfW,
            bottom = centerY + bottomHalf
        )
    }

    fun estimateActivityBox(activity: GoalActivity, centerX: Float, centerY: Float): MindMapBox {
        val estW = (activity.title.length * 6.3f + 36f).coerceIn(72f, 140f)
        val halfW = estW / 2f
        val halfH = 14f
        return MindMapBox(
            left = centerX - halfW,
            top = centerY - halfH,
            right = centerX + halfW,
            bottom = centerY + halfH
        )
    }

    fun boxesOverlap(a: MindMapBox, b: MindMapBox, padding: Float = 0f): Boolean {
        return (a.left - padding) < b.right &&
            (a.right + padding) > b.left &&
            (a.top - padding) < b.bottom &&
            (a.bottom + padding) > b.top
    }

    fun computeLayout(
        nodes: List<GoalNode>,
        activities: List<GoalActivity>
    ): GoalMindMapLayout {
        if (nodes.isEmpty()) {
            return GoalMindMapLayout(
                positionedNodes = emptyList(),
                activityBadges = emptyList(),
                ringRadiiDp = listOf(BASE_L1_RADIUS_DP, BASE_L1_RADIUS_DP + MIN_TIER_GAP_L1_L2_DP),
                maxExtentRadiusDp = 340f
            )
        }

        val byParent = nodes.groupBy { it.parentGoalId }
        val activitiesByGoal = activities.groupBy { it.goalId }
        val roots = byParent[null].orEmpty().sortedBy { it.sortOrder }

        val weightCache = HashMap<String, Float>()
        fun subtreeWeight(node: GoalNode): Float {
            weightCache[node.id]?.let { return it }
            val children = byParent[node.id].orEmpty()
            val ownActs = activitiesByGoal[node.id].orEmpty().size
            val actBonus = ownActs * 0.42f
            val w = if (children.isEmpty()) {
                1.0f + actBonus
            } else {
                val childSum = children.sumOf { subtreeWeight(it).toDouble() }.toFloat()
                max(1.1f + actBonus, childSum + ownActs * 0.25f)
            }
            weightCache[node.id] = w
            return w
        }

        val rootWeights = roots.map { subtreeWeight(it) }
        val totalRootWeight = rootWeights.sum().coerceAtLeast(1f)

        val rawSectors = rootWeights.map { w ->
            val uniform = 360f / roots.size.coerceAtLeast(1)
            val proportional = 360f * (w / totalRootWeight)
            (0.38f * uniform + 0.62f * proportional).coerceAtLeast(if (roots.size <= 12) 22f else 15f)
        }
        val rawSectorSum = rawSectors.sum().coerceAtLeast(1f)
        val sectors = rawSectors.map { it * (360f / rawSectorSum) }

        val rootAngles = FloatArray(roots.size)
        if (roots.isNotEmpty()) {
            rootAngles[0] = -90f
            var cursor = -90f + sectors[0] / 2f
            for (i in 1 until roots.size) {
                rootAngles[i] = cursor + sectors[i] / 2f
                cursor += sectors[i]
            }
        }

        val l1RequiredCirc = roots.sumOf { r ->
            (estimateNodeBox(r, 0f, 0f).width + 22f).toDouble()
        }.toFloat()
        val radiusL1 = max(BASE_L1_RADIUS_DP, l1RequiredCirc / (2f * PI.toFloat()))

        var maxRequiredR2 = radiusL1 + MIN_TIER_GAP_L1_L2_DP
        roots.forEachIndexed { idx, root ->
            val children = byParent[root.id].orEmpty()
            if (children.isNotEmpty()) {
                val sectorRad = (sectors[idx] * 0.90f) * (PI.toFloat() / 180f)
                val layers = when {
                    children.size <= 2 -> 1
                    children.size <= 9 -> 2
                    else -> 3
                }
                val totalFootprint = children.sumOf { c ->
                    (estimateNodeBox(c, 0f, 0f).width + 18f).toDouble()
                }.toFloat()
                val reqR = totalFootprint / (layers * sectorRad.coerceAtLeast(0.28f))
                maxRequiredR2 = max(maxRequiredR2, reqR)
            }
        }
        val radiusL2Base = maxRequiredR2

        val placedMap = LinkedHashMap<String, MutableNodePos>()
        val allPlaced = mutableListOf<MutableNodePos>()

        var actualMaxL2R = radiusL2Base
        var sumL2R = 0f
        var countL2 = 0
        var sumL3R = 0f
        var countL3 = 0

        roots.forEachIndexed { rIdx, root ->
            val a1 = rootAngles[rIdx]
            val rad1 = a1 * (PI / 180.0)
            val x1 = (radiusL1 * cos(rad1)).toFloat()
            val y1 = (radiusL1 * sin(rad1)).toFloat()
            val m1 = MutableNodePos(root, x1, y1, a1, null)
            placedMap[root.id] = m1
            allPlaced += m1

            val l2Children = byParent[root.id].orEmpty().sortedBy { it.sortOrder }
            if (l2Children.isNotEmpty()) {
                val availSpan2 = sectors[rIdx] * 0.88f
                val l2Weights = l2Children.map { subtreeWeight(it) }
                val l2Angles = distributeAnglesInSector(
                    centerAngle = a1,
                    sectorSpan = availSpan2,
                    weights = l2Weights
                )

                val staggerOffsets2 = computeStaggerOffsets(l2Children.size, stepDp = 46f)
                l2Children.forEachIndexed { c2Idx, child2 ->
                    val a2 = l2Angles[c2Idx]
                    val rad2 = a2 * (PI / 180.0)
                    val r2 = radiusL2Base + staggerOffsets2[c2Idx]
                    actualMaxL2R = max(actualMaxL2R, r2)
                    sumL2R += r2
                    countL2++

                    val x2 = (r2 * cos(rad2)).toFloat()
                    val y2 = (r2 * sin(rad2)).toFloat()
                    val m2 = MutableNodePos(child2, x2, y2, a2, root.id)
                    placedMap[child2.id] = m2
                    allPlaced += m2
                }
            }
        }

        val baseL3Radius = max(actualMaxL2R + MIN_TIER_GAP_L2_L3_DP, radiusL2Base + MIN_TIER_GAP_L2_L3_DP)
        roots.forEachIndexed { rIdx, root ->
            val l2Children = byParent[root.id].orEmpty().sortedBy { it.sortOrder }
            val sector1 = sectors[rIdx] * 0.88f
            val perL2Slice = if (l2Children.isEmpty()) sector1 else (sector1 / l2Children.size)

            l2Children.forEach { child2 ->
                val l3Children = byParent[child2.id].orEmpty().sortedBy { it.sortOrder }
                if (l3Children.isNotEmpty()) {
                    val m2 = placedMap.getValue(child2.id)
                    val span3 = max(perL2Slice * 0.92f, min(86f, l3Children.size * 20f))
                    val l3Weights = l3Children.map { subtreeWeight(it) }
                    val l3Angles = distributeAnglesInSector(m2.angleDeg, span3, l3Weights)
                    val span3Rad = (span3 * PI.toFloat() / 180f).coerceAtLeast(0.24f)
                    val l3Layers = if (l3Children.size <= 3) 1 else if (l3Children.size <= 10) 2 else 3
                    val reqR3 = l3Children.sumOf { (estimateNodeBox(it, 0f, 0f).width + 16f).toDouble() }.toFloat() /
                        (l3Layers * span3Rad)
                    val parentActualR2 = hypot(m2.x, m2.y)
                    val r3Base = max(baseL3Radius, max(parentActualR2 + MIN_TIER_GAP_L2_L3_DP, reqR3))
                    val staggers3 = computeStaggerOffsets(l3Children.size, stepDp = 42f)

                    l3Children.forEachIndexed { c3Idx, child3 ->
                        val a3 = l3Angles[c3Idx]
                        val rad3 = a3 * (PI / 180.0)
                        val r3 = r3Base + staggers3[c3Idx]
                        sumL3R += r3
                        countL3++
                        val x3 = (r3 * cos(rad3)).toFloat()
                        val y3 = (r3 * sin(rad3)).toFloat()
                        val m3 = MutableNodePos(child3, x3, y3, a3, child2.id)
                        placedMap[child3.id] = m3
                        allPlaced += m3
                    }
                }
            }
        }

        resolveGoalNodeOverlaps(allPlaced)

        val finalizedGoalMap = HashMap<String, PositionedGoalNode>()
        val sortedPlaced = allPlaced.sortedBy { it.node.level }
        val positionedNodes = sortedPlaced.map { m ->
            val parent = m.parentId?.let { finalizedGoalMap[it] }
            val pNode = PositionedGoalNode(
                node = m.node,
                xDp = m.x,
                yDp = m.y,
                angleDeg = atan2(m.y, m.x) * (180f / PI.toFloat()),
                parentXdp = parent?.xDp ?: 0f,
                parentYdp = parent?.yDp ?: 0f
            )
            finalizedGoalMap[m.node.id] = pNode
            pNode
        }

        val occupiedBoxes = positionedNodes.map { estimateNodeBox(it.node, it.xDp, it.yDp) }.toMutableList()
        val activityBadges = placeAllActivitiesWithoutOverlap(
            positionedNodes = positionedNodes,
            byParent = byParent,
            activitiesByGoal = activitiesByGoal,
            occupiedBoxes = occupiedBoxes
        )

        val ringRadii = buildList {
            add(radiusL1)
            if (countL2 > 0) add(sumL2R / countL2)
            if (countL3 > 0) add(sumL3R / countL3)
        }

        var maxExtent = radiusL1 + 100f
        positionedNodes.forEach { p ->
            val box = estimateNodeBox(p.node, p.xDp, p.yDp)
            val cornerR = max(
                max(hypot(box.left, box.top), hypot(box.right, box.top)),
                max(hypot(box.left, box.bottom), hypot(box.right, box.bottom))
            )
            maxExtent = max(maxExtent, cornerR)
        }
        activityBadges.forEach { b ->
            val box = estimateActivityBox(b.activity, b.xDp, b.yDp)
            val cornerR = max(
                max(hypot(box.left, box.top), hypot(box.right, box.top)),
                max(hypot(box.left, box.bottom), hypot(box.right, box.bottom))
            )
            maxExtent = max(maxExtent, cornerR)
        }

        return GoalMindMapLayout(
            positionedNodes = positionedNodes,
            activityBadges = activityBadges,
            ringRadiiDp = ringRadii,
            maxExtentRadiusDp = maxExtent
        )
    }

    private fun distributeAnglesInSector(
        centerAngle: Float,
        sectorSpan: Float,
        weights: List<Float>
    ): FloatArray {
        val n = weights.size
        if (n == 0) return FloatArray(0)
        if (n == 1) return floatArrayOf(centerAngle)

        val totalW = weights.sum().coerceAtLeast(1f)
        val start = centerAngle - sectorSpan / 2f
        val result = FloatArray(n)
        var cursor = start
        for (i in 0 until n) {
            val slice = sectorSpan * (weights[i] / totalW)
            result[i] = cursor + slice / 2f
            cursor += slice
        }
        return result
    }

    private fun computeStaggerOffsets(count: Int, stepDp: Float): FloatArray {
        if (count <= 2) return FloatArray(count) { 0f }
        if (count <= 9) {
            return FloatArray(count) { idx ->
                if (idx % 2 == 0) -stepDp * 0.45f else stepDp * 0.55f
            }
        }
        return FloatArray(count) { idx ->
            when (idx % 3) {
                0 -> -stepDp * 0.65f
                1 -> stepDp * 0.35f
                else -> stepDp * 1.35f
            }
        }
    }

    private fun resolveGoalNodeOverlaps(nodes: List<MutableNodePos>) {
        if (nodes.size <= 1) return
        val maxIterations = 80
        for (iter in 0 until maxIterations) {
            var anyMoved = false

            // Keep clear of center avatar
            for (n in nodes) {
                val minR = CENTER_AVATAR_SAFE_RADIUS_DP + nodeDiameterDp(n.node.level) / 2f + 12f
                val dist = hypot(n.x, n.y)
                if (dist < minR) {
                    val rad = n.angleDeg * (PI / 180.0)
                    val ux = if (dist > 0.1f) n.x / dist else cos(rad).toFloat()
                    val uy = if (dist > 0.1f) n.y / dist else sin(rad).toFloat()
                    n.x = ux * minR
                    n.y = uy * minR
                    anyMoved = true
                }
            }

            // Pairwise bounding-box separation
            for (i in 0 until nodes.size) {
                val a = nodes[i]
                for (j in i + 1 until nodes.size) {
                    val b = nodes[j]
                    val boxA = estimateNodeBox(a.node, a.x, a.y)
                    val boxB = estimateNodeBox(b.node, b.x, b.y)
                    if (!boxesOverlap(boxA, boxB, NODE_CLEARANCE_DP)) continue

                    val overlapX = min(boxA.right, boxB.right) + NODE_CLEARANCE_DP - max(boxA.left, boxB.left)
                    val overlapY = min(boxA.bottom, boxB.bottom) + NODE_CLEARANCE_DP - max(boxA.top, boxB.top)
                    if (overlapX <= 0f || overlapY <= 0f) continue

                    // Bias pushing outer-level nodes more so Level-1 anchors stay clean
                    val (wA, wB) = when {
                        a.node.level < b.node.level -> 0.15f to 0.85f
                        b.node.level < a.node.level -> 0.85f to 0.15f
                        else -> 0.5f to 0.5f
                    }

                    val dxCenters = boxB.centerX - boxA.centerX
                    val dyCenters = boxB.centerY - boxA.centerY

                    if (overlapX < overlapY) {
                        val dirX = if (dxCenters >= 0f) 1f else -1f
                        val push = overlapX * 0.62f
                        a.x -= dirX * push * wA
                        b.x += dirX * push * wB
                    } else {
                        val dirY = if (dyCenters >= 0f) 1f else -1f
                        val push = overlapY * 0.62f
                        a.y -= dirY * push * wA
                        b.y += dirY * push * wB
                    }
                    anyMoved = true
                }
            }

            if (!anyMoved) break
        }
    }

    private fun placeAllActivitiesWithoutOverlap(
        positionedNodes: List<PositionedGoalNode>,
        byParent: Map<String?, List<GoalNode>>,
        activitiesByGoal: Map<String, List<GoalActivity>>,
        occupiedBoxes: MutableList<MindMapBox>
    ): List<PositionedActivityBadge> {
        if (positionedNodes.isEmpty() || activitiesByGoal.isEmpty()) return emptyList()
        val result = mutableListOf<PositionedActivityBadge>()
        val centerBox = MindMapBox(
            left = -CENTER_AVATAR_SAFE_RADIUS_DP,
            top = -CENTER_AVATAR_SAFE_RADIUS_DP,
            right = CENTER_AVATAR_SAFE_RADIUS_DP,
            bottom = CENTER_AVATAR_SAFE_RADIUS_DP
        )

        positionedNodes.forEach { pNode ->
            val attached = activitiesByGoal[pNode.node.id].orEmpty().sortedBy { it.sortOrder }
            if (attached.isEmpty()) return@forEach

            val hasChildGoals = byParent[pNode.node.id].orEmpty().isNotEmpty()
            val baseAngle = pNode.angleDeg

            attached.forEachIndexed { idx, act ->
                val placedPos = findFreeBadgePosition(
                    owner = pNode,
                    activity = act,
                    indexInOwner = idx,
                    hasChildGoals = hasChildGoals,
                    baseAngleDeg = baseAngle,
                    occupiedBoxes = occupiedBoxes,
                    centerBox = centerBox
                )
                occupiedBoxes += estimateActivityBox(act, placedPos.first, placedPos.second)
                result += PositionedActivityBadge(act, pNode, placedPos.first, placedPos.second)
            }
        }
        return result
    }

    private fun findFreeBadgePosition(
        owner: PositionedGoalNode,
        activity: GoalActivity,
        indexInOwner: Int,
        hasChildGoals: Boolean,
        baseAngleDeg: Float,
        occupiedBoxes: List<MindMapBox>,
        centerBox: MindMapBox
    ): Pair<Float, Float> {
        // Build ordered angle offsets: leaf nodes fan directly outward; branch nodes try side gaps first
        val angleOffsets: List<Float> = if (!hasChildGoals) {
            buildList {
                add(if (indexInOwner % 2 == 0) 16f else -16f)
                add(0f)
                var step = 12f
                while (step <= 84f) {
                    if (indexInOwner % 2 == 0) {
                        add(step)
                        add(-step)
                    } else {
                        add(-step)
                        add(step)
                    }
                    step += 12f
                }
            }
        } else {
            buildList {
                val sign = if (indexInOwner % 2 == 0) 1f else -1f
                var step = 34f
                while (step <= 150f) {
                    add(sign * step)
                    add(-sign * step)
                    step += 16f
                }
                add(0f)
            }
        }

        val startRing = if (!hasChildGoals) {
            84f + (indexInOwner / 3) * 34f
        } else {
            90f + (indexInOwner / 4) * 34f
        }

        var dist = startRing
        for (ringAttempt in 0 until 18) {
            for (angleOff in angleOffsets) {
                val angleRad = (baseAngleDeg + angleOff) * (PI / 180.0)
                val cx = owner.xDp + (dist * cos(angleRad)).toFloat()
                val cy = owner.yDp + (dist * sin(angleRad)).toFloat()
                val candBox = estimateActivityBox(activity, cx, cy)
                if (boxesOverlap(candBox, centerBox, BADGE_CLEARANCE_DP)) continue
                val collides = occupiedBoxes.any { boxesOverlap(candBox, it, BADGE_CLEARANCE_DP) }
                if (!collides) {
                    return cx to cy
                }
            }
            dist += 28f
        }

        // Fallback radially far outward along owner's outward vector
        val fallbackDist = startRing + 18 * 28f
        val rad = baseAngleDeg * (PI / 180.0)
        return (owner.xDp + (fallbackDist * cos(rad)).toFloat()) to
            (owner.yDp + (fallbackDist * sin(rad)).toFloat())
    }
}

package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalItem
import com.example.data.model.GoalNode
import com.example.data.model.QuickLogKind
import com.example.data.model.formatHabitLedgerValue
import com.example.data.repository.WellnessRepository
import com.example.ui.components.AddGoalOrActivityChooserDialog
import com.example.ui.components.DeleteGoalConfirmDialog
import com.example.ui.components.GoalActivityEditorDialog
import com.example.ui.components.GoalDetailSheetDialog
import com.example.ui.components.GoalEditorDialog
import com.example.ui.components.GoalGaugeItem
import com.example.ui.components.SketchBlockIconView
import com.example.ui.components.SketchQuickLogIconView
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalToggleDarkTheme
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.ToggleActiveThumbNavy
import com.example.ui.theme.ToggleSunGold
import com.example.ui.theme.WarmCreamBorder
import com.example.ui.theme.WarmCreamSurface
import com.example.ui.screens.wheel.MyGoalsViewMode
import com.example.ui.screens.wheel.MyGoalsViewPreferences
import com.example.ui.screens.wheel.MyGoalsViewSwitcher
import com.example.ui.screens.wheel.MyGoalsWheelView
import com.example.ui.viewmodel.WellnessUiState
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val DEFAULT_GOALS_ZOOM = 0.68f
private const val MIN_GOALS_ZOOM = 0.25f
private const val MAX_GOALS_ZOOM = 1.60f

enum class GoalTreeInteractionMode {
    EDIT,
    PLAY
}

@Composable
fun GoalsMindMapScreen(
    uiState: WellnessUiState,
    userAvatarModel: String? = null,
    isDarkTheme: Boolean = LocalIsDarkTheme.current,
    onToggleDarkTheme: () -> Unit = LocalToggleDarkTheme.current,
    onCreateGoalNode: (title: String, parentGoalId: String?, fillHex: Long, icon: BlockIcon) -> Unit,
    onUpdateGoalNode: (goalId: String, title: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onDeleteGoalNode: (goalId: String) -> Unit,
    onCreateGoalActivity: (goalId: String, title: String, description: String, status: GoalActivityStatus, fillHex: Long, icon: BlockIcon, defaultDurationMins: Int) -> Unit,
    onUpdateGoalActivity: (activityId: String, title: String, description: String, status: GoalActivityStatus, fillHex: Long, icon: BlockIcon, defaultDurationMins: Int) -> Unit,
    onArchiveGoalActivity: (activityId: String) -> Unit,
    onQuickLog: (QuickLogKind) -> Unit,
    onUpdateGoalPercent: (GoalItem, Int) -> Unit,
    onBackHome: () -> Unit,
    onOpenProfile: () -> Unit,
    onPlayGoalActivity: (GoalActivity) -> Unit = {},
    initialViewMode: MyGoalsViewMode? = null,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBackHome)

    val context = LocalContext.current
    var viewMode by rememberSaveable {
        mutableStateOf(initialViewMode ?: MyGoalsViewPreferences.getViewMode(context))
    }
    var selectedGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    var interactionMode by rememberSaveable { mutableStateOf(GoalTreeInteractionMode.EDIT) }
    var zoom by rememberSaveable { mutableFloatStateOf(DEFAULT_GOALS_ZOOM) }
    var panX by rememberSaveable { mutableFloatStateOf(0f) }
    var panY by rememberSaveable { mutableFloatStateOf(0f) }

    var showRootLimitNotice by remember { mutableStateOf(false) }
    var showCreateRootGoalDialog by remember { mutableStateOf(false) }
    var chooserTargetGoal by remember { mutableStateOf<GoalNode?>(null) }
    var createChildGoalParent by remember { mutableStateOf<GoalNode?>(null) }
    var editingGoal by remember { mutableStateOf<GoalNode?>(null) }
    var inspectingGoalId by remember { mutableStateOf<String?>(null) }
    var deletingGoal by remember { mutableStateOf<GoalNode?>(null) }

    var createActivityForGoal by remember { mutableStateOf<GoalNode?>(null) }
    var editingGoalActivity by remember { mutableStateOf<GoalActivity?>(null) }
    var showHabitsLedgerSheet by remember { mutableStateOf(false) }

    val nodes = uiState.goalNodes
    val activities = uiState.goalActivities
    val rootNodes = remember(nodes) { nodes.filter { it.parentGoalId == null } }

    val layout = remember(nodes, activities) {
        GoalTreeLayoutEngine.computeLayout(nodes, activities)
    }
    val positionedNodes = layout.positionedNodes
    val activityBadges = layout.activityBadges

    val inspectingGoal = remember(inspectingGoalId, nodes) {
        inspectingGoalId?.let { id -> nodes.firstOrNull { it.id == id } }
    }

    val density = LocalDensity.current
    val basePanBoundPx = with(density) { (layout.maxExtentRadiusDp + 220f).dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("goals_mind_map_screen")
    ) {
        if (viewMode == MyGoalsViewMode.WHEEL) {
            MyGoalsWheelView(
                goalNodes = nodes,
                goalActivities = activities,
                inFlightFocusActivityIds = uiState.inFlightFocusActivityIds,
                selectedGoalId = selectedGoalId,
                interactionMode = interactionMode,
                userAvatarModel = userAvatarModel,
                isDarkTheme = isDarkTheme,
                onSelectGoalId = { selectedGoalId = it },
                onOpenProfile = onOpenProfile,
                onAddRootGoal = {
                    if (rootNodes.size >= WellnessRepository.MAX_MAIN_GOALS) {
                        showRootLimitNotice = true
                    } else {
                        showCreateRootGoalDialog = true
                    }
                },
                onOpenGoalDetails = { target ->
                    selectedGoalId = target.id
                    inspectingGoalId = target.id
                },
                onOpenAddChooser = { target -> chooserTargetGoal = target },
                onEditGoal = { target -> editingGoal = target },
                onEditGoalActivity = { act -> editingGoalActivity = act },
                onPlayGoalActivity = onPlayGoalActivity,
                onOpenHabitsLedger = { showHabitsLedgerSheet = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
        // Subtle dot-matrix grid & atmospheric corner sparkles matching the reference screenshots
        Canvas(modifier = Modifier.fillMaxSize()) {
            val spacingPx = 18.dp.toPx()
            val dotRadiusPx = 1.15.dp.toPx()
            val dotColor = if (isDarkTheme) {
                Color(0xFF6B80C7).copy(alpha = 0.24f)
            } else {
                Color(0xFF9FB0E8).copy(alpha = 0.30f)
            }
            var x = spacingPx / 2f
            while (x < size.width) {
                var y = spacingPx / 2f
                while (y < size.height) {
                    drawCircle(color = dotColor, radius = dotRadiusPx, center = Offset(x, y))
                    y += spacingPx
                }
                x += spacingPx
            }

            drawSparkleStar(
                center = Offset(size.width * 0.11f, size.height * 0.145f),
                radius = 5.dp.toPx(),
                color = PastelPeriwinkle.copy(alpha = 0.72f)
            )
            drawSparkleStar(
                center = Offset(size.width * 0.89f, size.height * 0.185f),
                radius = 5.dp.toPx(),
                color = PastelPeriwinkle.copy(alpha = 0.72f)
            )
        }

        // Interactive Mind-Map Viewport
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(basePanBoundPx) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        val nextZoom = (zoom * gestureZoom).coerceIn(MIN_GOALS_ZOOM, MAX_GOALS_ZOOM)
                        zoom = nextZoom
                        val dynamicLimit = (basePanBoundPx * nextZoom).coerceAtLeast(680f)
                        panX = (panX + pan.x).coerceIn(-dynamicLimit, dynamicLimit)
                        panY = (panY + pan.y).coerceIn(-dynamicLimit, dynamicLimit)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val centerXPx = constraints.maxWidth / 2f
            val centerYPx = constraints.maxHeight / 2f

            // Scaled world layer centered on screen
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = panX
                        translationY = panY
                        scaleX = zoom
                        scaleY = zoom
                    },
                contentAlignment = Alignment.Center
            ) {
                // Concentric dashed rings + organic curved branches + curved dashed activity tethers
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val dashRing = PathEffect.dashPathEffect(floatArrayOf(11f, 11f), 0f)
                    layout.ringRadiiDp.forEach { rDpVal ->
                        drawCircle(
                            color = Color(0xFFAEC0EC).copy(alpha = 0.74f),
                            radius = rDpVal.dp.toPx(),
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.4.dp.toPx(), pathEffect = dashRing)
                        )
                    }

                    // Radial spokes from center to Level 1 + organic Bezier branches from Level 1 outward
                    positionedNodes.forEach { pNode ->
                        val sx = cx + pNode.parentXdp.dp.toPx()
                        val sy = cy + pNode.parentYdp.dp.toPx()
                        val ex = cx + pNode.xDp.dp.toPx()
                        val ey = cy + pNode.yDp.dp.toPx()
                        if (pNode.node.parentGoalId == null) {
                            drawLine(
                                color = Color(0xFF8CA1E8).copy(alpha = 0.88f),
                                start = Offset(sx, sy),
                                end = Offset(ex, ey),
                                strokeWidth = 2.0.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        } else {
                            val pLen = hypot(pNode.parentXdp, pNode.parentYdp).coerceAtLeast(1f)
                            val cLen = hypot(pNode.xDp, pNode.yDp).coerceAtLeast(1f)
                            val branchLen = hypot(ex - sx, ey - sy)
                            val uxParent = pNode.parentXdp / pLen
                            val uyParent = pNode.parentYdp / pLen
                            val uxChild = pNode.xDp / cLen
                            val uyChild = pNode.yDp / cLen
                            val ctrlDist = branchLen * 0.42f
                            val ctrl1 = Offset(sx + uxParent * ctrlDist, sy + uyParent * ctrlDist)
                            val ctrl2 = Offset(ex - uxChild * ctrlDist, ey - uyChild * ctrlDist)
                            val branchPath = Path().apply {
                                moveTo(sx, sy)
                                cubicTo(ctrl1.x, ctrl1.y, ctrl2.x, ctrl2.y, ex, ey)
                            }
                            drawPath(
                                path = branchPath,
                                color = Color(0xFF9EB0EC).copy(alpha = 0.85f),
                                style = Stroke(width = 1.55.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }

                    // Short curved dashed tether to detached activity pill badges (NEVER branches)
                    val dashTether = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
                    activityBadges.forEach { badge ->
                        val sx = cx + badge.ownerNode.xDp.dp.toPx()
                        val sy = cy + badge.ownerNode.yDp.dp.toPx()
                        val ex = cx + badge.xDp.dp.toPx()
                        val ey = cy + badge.yDp.dp.toPx()
                        val mx = (sx + ex) / 2f
                        val my = (sy + ey) / 2f - 10.dp.toPx()
                        val path = Path().apply {
                            moveTo(sx, sy)
                            quadraticTo(mx, my, ex, ey)
                        }
                        drawPath(
                            path = path,
                            color = Color(0xFF8C7FE6).copy(alpha = 0.74f),
                            style = Stroke(width = 1.4.dp.toPx(), pathEffect = dashTether)
                        )
                    }
                }

                // Center User Profile Picture with relocated glowing Level 1 (+) button
                CenterProfileAvatarNode(
                    avatarModel = userAvatarModel,
                    isDarkTheme = isDarkTheme,
                    onClickProfile = onOpenProfile,
                    onClickAddRoot = {
                        if (rootNodes.size >= WellnessRepository.MAX_MAIN_GOALS) {
                            showRootLimitNotice = true
                        } else {
                            showCreateRootGoalDialog = true
                        }
                    }
                )

                // Goal Nodes (Level 1, 2, 3) — aligned so icon circle centers sit on exact (xDp, yDp)
                val labelHalfOffsetPx = with(density) { 9.dp.toPx() }.roundToInt()
                positionedNodes.forEach { pNode ->
                    val node = pNode.node
                    val nodeDiameter = GoalTreeLayoutEngine.nodeDiameterDp(node.level).dp
                    val xPx = with(density) { pNode.xDp.dp.toPx() }.roundToInt()
                    val yPx = with(density) { pNode.yDp.dp.toPx() }.roundToInt()

                    GoalMindMapNodeItem(
                        node = node,
                        diameterDp = nodeDiameter,
                        onOpenDetail = {
                            selectedGoalId = node.id
                            inspectingGoalId = node.id
                        },
                        onClickPlus = { chooserTargetGoal = node },
                        modifier = Modifier.offset { IntOffset(xPx, yPx + labelHalfOffsetPx) }
                    )
                }

                // Detached Activity Callout Badges (Edit Mode: Pencil -> Edit, Play Mode: Activity Icon -> Focus Mode)
                activityBadges.forEach { badge ->
                    val xPx = with(density) { badge.xDp.dp.toPx() }.roundToInt()
                    val yPx = with(density) { badge.yDp.dp.toPx() }.roundToInt()
                    val isStartingFocus = interactionMode == GoalTreeInteractionMode.PLAY &&
                        badge.activity.id in uiState.inFlightFocusActivityIds
                    DetachedActivityPillBadge(
                        activity = badge.activity,
                        interactionMode = interactionMode,
                        isStartingFocus = isStartingFocus,
                        onClick = {
                            when (interactionMode) {
                                GoalTreeInteractionMode.EDIT -> editingGoalActivity = badge.activity
                                GoalTreeInteractionMode.PLAY -> if (!isStartingFocus) onPlayGoalActivity(badge.activity)
                            }
                        },
                        modifier = Modifier.offset { IntOffset(xPx, yPx) }
                    )
                }
            }

            // Empty state gentle prompt positioned below center avatar when no goals exist
            if (nodes.isEmpty()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = 128.dp)
                        .widthIn(max = 270.dp)
                        .testTag("goals_empty_state_card"),
                    shape = RoundedCornerShape(22.dp),
                    color = CardWhite.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Start your goal map",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy
                        )
                        Text(
                            text = "Add up to ${WellnessRepository.MAX_MAIN_GOALS} main goals around your profile, each branching up to 3 levels.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted,
                            textAlign = TextAlign.Center
                        )
                        Surface(
                            modifier = Modifier
                                .testTag("goals_empty_add_cta")
                                .clip(CircleShape)
                                .clickable { showCreateRootGoalDialog = true },
                            shape = CircleShape,
                            color = InkNavy
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = OnInkNavy, modifier = Modifier.size(16.dp))
                                Text("Add Main Goal", style = MaterialTheme.typography.labelMedium, color = OnInkNavy)
                            }
                        }
                    }
                }
            }

            // Keep center coordinates referenced cleanly
            @Suppress("UNUSED_VARIABLE")
            val _viewportCenter = centerXPx + centerYPx
        }
        }

        // Upper Section matching reference: Day/Night theme toggle (left), centered "My Goals" with curved underline, mode / add actions (right)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            DayNightThemeTogglePill(
                isDarkTheme = isDarkTheme,
                onToggle = onToggleDarkTheme,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .testTag("goals_theme_toggle")
            )

            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "My Goals",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = InkNavy
                )
                Spacer(modifier = Modifier.height(1.dp))
                Canvas(modifier = Modifier.size(width = 96.dp, height = 8.dp)) {
                    val path = Path().apply {
                        moveTo(4f, size.height * 0.70f)
                        quadraticTo(size.width / 2f, -1f, size.width - 4f, size.height * 0.70f)
                    }
                    drawPath(
                        path = path,
                        color = Color(0xFF90A4FC),
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (viewMode == MyGoalsViewMode.WHEEL) {
                    TopCircleFloatingButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Add main goal",
                        tag = "wheel_add_root_button",
                        onClick = {
                            if (rootNodes.size >= WellnessRepository.MAX_MAIN_GOALS) {
                                showRootLimitNotice = true
                            } else {
                                showCreateRootGoalDialog = true
                            }
                        }
                    )
                }
                GoalInteractionModeToggleButton(
                    mode = interactionMode,
                    isDarkTheme = isDarkTheme,
                    tag = "goals_mode_toggle_button",
                    onToggle = {
                        interactionMode = if (interactionMode == GoalTreeInteractionMode.EDIT) {
                            GoalTreeInteractionMode.PLAY
                        } else {
                            GoalTreeInteractionMode.EDIT
                        }
                    }
                )
            }
        }

        // Segmented toggle switching instantaneously between Orbit View and Wheel View
        MyGoalsViewSwitcher(
            selectedMode = viewMode,
            isDarkTheme = isDarkTheme,
            onSelectMode = { nextMode ->
                viewMode = nextMode
                MyGoalsViewPreferences.setViewMode(context, nextMode)
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 68.dp)
        )

        if (showRootLimitNotice) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 122.dp, start = 24.dp, end = 24.dp)
                    .testTag("root_goal_limit_banner")
                    .clickable { showRootLimitNotice = false },
                shape = RoundedCornerShape(16.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = "Maximum of ${WellnessRepository.MAX_MAIN_GOALS} main goals reached. Tap a goal's (+) to add sub-goals or activities.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkNavy,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        if (viewMode == MyGoalsViewMode.ORBIT) {
            // Bottom-Left Mini-Map Preview
            GoalsMiniMapPreview(
                positionedNodes = positionedNodes,
                activityBadges = activityBadges,
                maxExtentRadiusDp = layout.maxExtentRadiusDp,
                zoom = zoom,
                panX = panX,
                panY = panY,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 14.dp)
                    .testTag("goals_minimap")
            )

            // Bottom-Right Controls: Habits Ledger + Zoom Pill (- 68% +)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TopCircleFloatingButton(
                    icon = Icons.Rounded.Bedtime,
                    contentDescription = "Open daily habits ledger",
                    tag = "goals_habits_sheet_button",
                    onClick = { showHabitsLedgerSheet = true }
                )
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = CardWhite.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("goals_zoom_out")
                                .clip(CircleShape)
                                .clickable {
                                    zoom = (zoom - 0.1f).coerceIn(MIN_GOALS_ZOOM, MAX_GOALS_ZOOM)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Zoom out", tint = InkNavy, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = "${(zoom * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy,
                            modifier = Modifier
                                .testTag("goals_zoom_label")
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    zoom = DEFAULT_GOALS_ZOOM
                                    panX = 0f
                                    panY = 0f
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("goals_zoom_in")
                                .clip(CircleShape)
                                .clickable {
                                    zoom = (zoom + 0.1f).coerceIn(MIN_GOALS_ZOOM, MAX_GOALS_ZOOM)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Zoom in", tint = InkNavy, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    // ---- Dialog Flows ----

    if (showCreateRootGoalDialog) {
        GoalEditorDialog(
            headerTitle = "New Main Goal",
            subtitle = "Level 1 • ${rootNodes.size}/${WellnessRepository.MAX_MAIN_GOALS} main goals",
            saveButtonText = "Create Goal",
            onSave = { title, fillHex, icon ->
                onCreateGoalNode(title, null, fillHex, icon)
                showCreateRootGoalDialog = false
            },
            onDismiss = { showCreateRootGoalDialog = false }
        )
    }

    chooserTargetGoal?.let { target ->
        val childCount = nodes.count { it.parentGoalId == target.id }
        AddGoalOrActivityChooserDialog(
            parentGoal = target,
            existingChildCount = childCount,
            onChooseAddGoal = {
                createChildGoalParent = target
                chooserTargetGoal = null
            },
            onChooseAddActivity = {
                createActivityForGoal = target
                chooserTargetGoal = null
            },
            onDismiss = { chooserTargetGoal = null }
        )
    }

    createChildGoalParent?.let { parent ->
        GoalEditorDialog(
            headerTitle = "New Sub-goal",
            subtitle = "Under \"${parent.title}\" (Level ${parent.level + 1})",
            initialColor = parent.fillHex,
            initialIcon = parent.icon,
            saveButtonText = "Add Sub-goal",
            onSave = { title, fillHex, icon ->
                onCreateGoalNode(title, parent.id, fillHex, icon)
                createChildGoalParent = null
            },
            onDismiss = { createChildGoalParent = null }
        )
    }

    editingGoal?.let { target ->
        GoalEditorDialog(
            headerTitle = "Edit Goal",
            subtitle = "Level ${target.level}",
            initialTitle = target.title,
            initialColor = target.fillHex,
            initialIcon = target.icon,
            saveButtonText = "Save",
            onSave = { title, fillHex, icon ->
                onUpdateGoalNode(target.id, title, fillHex, icon)
                editingGoal = null
            },
            onDelete = {
                deletingGoal = target
                editingGoal = null
            },
            onDismiss = { editingGoal = null }
        )
    }

    inspectingGoal?.let { target ->
        val childGoals = nodes.filter { it.parentGoalId == target.id }
        val attachedActs = activities.filter { it.goalId == target.id }
        GoalDetailSheetDialog(
            goal = target,
            childGoals = childGoals,
            activities = attachedActs,
            onClickAddPlus = {
                chooserTargetGoal = target
            },
            onEditGoal = {
                editingGoal = target
            },
            onDeleteGoal = {
                deletingGoal = target
                inspectingGoalId = null
            },
            onSelectChildGoal = { child ->
                inspectingGoalId = child.id
            },
            onEditActivity = { act ->
                editingGoalActivity = act
            },
            onDismiss = { inspectingGoalId = null }
        )
    }

    deletingGoal?.let { target ->
        DeleteGoalConfirmDialog(
            goal = target,
            onConfirm = {
                onDeleteGoalNode(target.id)
                if (inspectingGoalId == target.id) inspectingGoalId = null
                deletingGoal = null
            },
            onDismiss = { deletingGoal = null }
        )
    }

    createActivityForGoal?.let { owner ->
        GoalActivityEditorDialog(
            goalTitle = owner.title,
            defaultAccentColor = owner.fillHex,
            onSave = { title, desc, status, fillHex, icon, durMins ->
                onCreateGoalActivity(owner.id, title, desc, status, fillHex, icon, durMins)
                createActivityForGoal = null
            },
            onDismiss = { createActivityForGoal = null }
        )
    }

    editingGoalActivity?.let { act ->
        val ownerName = nodes.firstOrNull { it.id == act.goalId }?.title ?: "Goal"
        GoalActivityEditorDialog(
            goalTitle = ownerName,
            initialActivity = act,
            onSave = { title, desc, status, fillHex, icon, durMins ->
                onUpdateGoalActivity(act.id, title, desc, status, fillHex, icon, durMins)
                editingGoalActivity = null
            },
            onArchive = {
                onArchiveGoalActivity(act.id)
                editingGoalActivity = null
            },
            onDismiss = { editingGoalActivity = null }
        )
    }

    if (showHabitsLedgerSheet) {
        DailyHabitsLedgerModal(
            uiState = uiState,
            onQuickLog = onQuickLog,
            onUpdateGoalPercent = onUpdateGoalPercent,
            onDismiss = { showHabitsLedgerSheet = false }
        )
    }
}

@Composable
private fun DayNightThemeTogglePill(
    isDarkTheme: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbOffsetX by animateDpAsState(
        targetValue = if (isDarkTheme) 40.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "theme_toggle_thumb_x"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDarkTheme) Color(0xFF2B3F7D) else ToggleActiveThumbNavy,
        animationSpec = tween(durationMillis = 220),
        label = "theme_toggle_thumb_color"
    )
    val sunColor by animateColorAsState(
        targetValue = if (!isDarkTheme) ToggleSunGold else InkMuted,
        animationSpec = tween(durationMillis = 200),
        label = "theme_toggle_sun_color"
    )
    val moonColor by animateColorAsState(
        targetValue = if (isDarkTheme) ToggleSunGold else Color(0xFF425282),
        animationSpec = tween(durationMillis = 200),
        label = "theme_toggle_moon_color"
    )

    Surface(
        modifier = modifier
            .size(width = 88.dp, height = 48.dp)
            .clip(CircleShape)
            .semantics {
                role = Role.Switch
                contentDescription = if (isDarkTheme) "Switch to light mode" else "Switch to dark mode"
            }
            .clickable(onClick = onToggle),
        shape = CircleShape,
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue.copy(alpha = 0.75f)),
        shadowElevation = 6.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffsetX)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WbSunny,
                        contentDescription = null,
                        tint = sunColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DarkMode,
                        contentDescription = null,
                        tint = moonColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TopCircleFloatingButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .size(48.dp)
            .testTag(tag)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = CardWhite.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, SoftBorderBlue.copy(alpha = 0.75f)),
        shadowElevation = 6.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = InkNavy,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun GoalInteractionModeToggleButton(
    mode: GoalTreeInteractionMode,
    isDarkTheme: Boolean,
    tag: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPlayMode = mode == GoalTreeInteractionMode.PLAY
    val containerColor by animateColorAsState(
        targetValue = when {
            isPlayMode && isDarkTheme -> Color(0xFF23376B)
            isPlayMode -> ToggleActiveThumbNavy
            else -> CardWhite.copy(alpha = 0.96f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "goal_mode_toggle_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPlayMode) {
            OnlineGreen.copy(alpha = 0.72f)
        } else {
            SoftBorderBlue.copy(alpha = 0.75f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "goal_mode_toggle_border"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isPlayMode) {
            Color(0xFF66E299)
        } else {
            InkNavy
        },
        animationSpec = tween(durationMillis = 200),
        label = "goal_mode_toggle_tint"
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (isPlayMode) (if (isDarkTheme) 0.30f else 0.22f) else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "goal_mode_toggle_halo"
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .drawBehind {
                if (haloAlpha > 0.005f) {
                    val haloRadius = size.minDimension * 0.68f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                OnlineGreen.copy(alpha = haloAlpha),
                                OnlineGreen.copy(alpha = 0f)
                            ),
                            center = center,
                            radius = haloRadius
                        ),
                        radius = haloRadius,
                        center = center
                    )
                }
            }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag(tag)
                .clip(CircleShape)
                .semantics {
                    role = Role.Switch
                    contentDescription = if (isPlayMode) {
                        "Play mode active. Switch to edit mode"
                    } else {
                        "Edit mode active. Switch to play mode"
                    }
                }
                .clickable(onClick = onToggle),
            shape = CircleShape,
            color = containerColor,
            border = BorderStroke(if (isPlayMode) 1.4.dp else 1.dp, borderColor),
            shadowElevation = 6.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(initialScale = 0.7f, animationSpec = tween(180))) togetherWith
                            (fadeOut(tween(140)) + scaleOut(targetScale = 0.7f, animationSpec = tween(140)))
                    },
                    label = "goal_mode_toggle_icon"
                ) { activeMode ->
                    Icon(
                        imageVector = when (activeMode) {
                            GoalTreeInteractionMode.EDIT -> Icons.Rounded.Edit
                            GoalTreeInteractionMode.PLAY -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(if (activeMode == GoalTreeInteractionMode.PLAY) 24.dp else 20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CenterProfileAvatarNode(
    avatarModel: String?,
    isDarkTheme: Boolean,
    onClickProfile: () -> Unit,
    onClickAddRoot: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glowTransition = rememberInfiniteTransition(label = "root_add_glow_transition")
    val glowPulse by glowTransition.animateFloat(
        initialValue = 0.68f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "root_add_glow_pulse"
    )
    val haloPeakAlpha = (if (isDarkTheme) 0.44f else 0.34f) * glowPulse

    Box(
        modifier = modifier.size(96.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .testTag("goals_center_profile")
                .clip(CircleShape)
                .background(CardWhite.copy(alpha = 0.45f))
                .clickable(onClick = onClickProfile),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.size(82.dp),
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(3.dp, CardWhite),
                shadowElevation = 8.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (!avatarModel.isNullOrBlank()) {
                        SubcomposeAsyncImage(
                            model = avatarModel,
                            contentDescription = "Your profile",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            error = {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "Profile avatar",
                                    tint = InkNavy,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = "Your profile",
                            tint = InkNavy,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
            }
        }

        // Relocated Level 1 (+) button matching goal-level (+) dimensions (21.dp circle, 13.dp icon)
        // with a restrained online-status-style soft glow halo and 48.dp touch target centered on it.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 9.dp, y = (-9).dp)
                .size(48.dp)
                .testTag("goals_add_root_button")
                .semantics {
                    role = Role.Button
                    contentDescription = "Add main goal"
                }
                .clickable(onClick = onClickAddRoot),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(21.dp)
                    .drawBehind {
                        val outerRadius = 21.dp.toPx()
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    OnlineGreen.copy(alpha = haloPeakAlpha),
                                    OnlineGreen.copy(alpha = haloPeakAlpha * 0.42f),
                                    OnlineGreen.copy(alpha = 0f)
                                ),
                                center = center,
                                radius = outerRadius
                            ),
                            radius = outerRadius,
                            center = center
                        )
                    }
                    .shadow(elevation = 4.dp, shape = CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF5EE094),
                                OnlineGreen
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = if (isDarkTheme) 0.65f else 0.85f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun GoalMindMapNodeItem(
    node: GoalNode,
    diameterDp: androidx.compose.ui.unit.Dp,
    onOpenDetail: () -> Unit,
    onClickPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(diameterDp + 14.dp),
            contentAlignment = Alignment.Center
        ) {
            // Node circle
            Surface(
                modifier = Modifier
                    .size(diameterDp)
                    .testTag("goal_node_${node.id}")
                    .clip(CircleShape)
                    .clickable(onClick = onOpenDetail),
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SketchBlockIconView(
                        icon = node.icon,
                        size = diameterDp * 0.42f,
                        tint = Color(node.fillHex)
                    )
                }
            }

            // Top-right (+) button (ALWAYS opens "What would you like to add?")
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(30.dp)
                    .testTag("goal_add_btn_${node.id}")
                    .clip(CircleShape)
                    .clickable(onClick = onClickPlus),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.size(21.dp),
                    shape = CircleShape,
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 3.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add goal or activity to ${node.title}",
                            tint = InkNavy,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }

        // White rounded label pill beneath the node circle
        Surface(
            modifier = Modifier
                .offset(y = (-4).dp)
                .widthIn(max = 128.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenDetail),
            shape = RoundedCornerShape(10.dp),
            color = CardWhite.copy(alpha = 0.94f),
            border = BorderStroke(0.8.dp, SoftBorderBlue),
            shadowElevation = 3.dp
        ) {
            Text(
                text = node.title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                ),
                color = InkNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun DetachedActivityPillBadge(
    activity: GoalActivity,
    interactionMode: GoalTreeInteractionMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isStartingFocus: Boolean = false
) {
    val borderColor by animateColorAsState(
        targetValue = when (interactionMode) {
            GoalTreeInteractionMode.EDIT -> WarmCreamBorder
            GoalTreeInteractionMode.PLAY -> OnlineGreen.copy(alpha = if (isStartingFocus) 0.35f else 0.62f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "activity_badge_border"
    )

    Surface(
        modifier = modifier
            .widthIn(max = 136.dp)
            .testTag("goal_activity_badge_${activity.id}")
            .shadow(3.dp, CircleShape)
            .clip(CircleShape)
            .semantics {
                contentDescription = when (interactionMode) {
                    GoalTreeInteractionMode.EDIT -> "Edit ${activity.title}"
                    GoalTreeInteractionMode.PLAY -> if (isStartingFocus) {
                        "Starting ${activity.title} in Focus Mode"
                    } else {
                        "Start ${activity.title} in Focus Mode"
                    }
                }
            }
            .clickable(enabled = !isStartingFocus, onClick = onClick),
        shape = CircleShape,
        color = if (isStartingFocus) WarmCreamSurface.copy(alpha = 0.72f) else WarmCreamSurface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AnimatedContent(
                targetState = interactionMode,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.72f, animationSpec = tween(180))) togetherWith
                        (fadeOut(tween(140)) + scaleOut(targetScale = 0.72f, animationSpec = tween(140)))
                },
                label = "activity_badge_mode_icon"
            ) { mode ->
                when (mode) {
                    GoalTreeInteractionMode.EDIT -> {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .testTag("goal_activity_badge_mode_edit_${activity.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = InkNavy,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                    GoalTreeInteractionMode.PLAY -> {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .testTag("goal_activity_badge_mode_play_${activity.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            SketchBlockIconView(
                                icon = activity.icon,
                                size = 12.dp,
                                tint = InkNavy
                            )
                        }
                    }
                }
            }
            Text(
                text = activity.title,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = InkNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GoalsMiniMapPreview(
    positionedNodes: List<PositionedGoalNode>,
    activityBadges: List<PositionedActivityBadge>,
    maxExtentRadiusDp: Float,
    zoom: Float,
    panX: Float,
    panY: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.size(74.dp),
        shape = RoundedCornerShape(18.dp),
        color = CardWhite.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 6.dp
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val worldSpan = (maxExtentRadiusDp * 2.15f).coerceAtLeast(760f)
            val scale = size.minDimension / worldSpan

            // Center dot
            drawCircle(
                color = InkNavy.copy(alpha = 0.28f),
                radius = 3.5.dp.toPx(),
                center = Offset(cx, cy)
            )

            positionedNodes.forEach { pNode ->
                drawCircle(
                    color = Color(pNode.node.fillHex),
                    radius = if (pNode.node.level == 1) 2.5.dp.toPx() else 1.8.dp.toPx(),
                    center = Offset(cx + pNode.xDp * scale, cy + pNode.yDp * scale)
                )
            }

            activityBadges.forEach { badge ->
                drawCircle(
                    color = Color(0xFFE5BC63),
                    radius = 1.4.dp.toPx(),
                    center = Offset(cx + badge.xDp * scale, cy + badge.yDp * scale)
                )
            }

            // Small viewport indicator box relative to pan/zoom
            val panXdp = panX.toDp().value
            val panYdp = panY.toDp().value
            val vpSize = (24.dp.toPx() / zoom).coerceIn(10.dp.toPx(), size.minDimension * 0.72f)
            val vx = (cx - (panXdp / zoom.coerceAtLeast(0.1f)) * scale - vpSize / 2f).coerceIn(0f, size.width - vpSize)
            val vy = (cy - (panYdp / zoom.coerceAtLeast(0.1f)) * scale - vpSize / 2f).coerceIn(0f, size.height - vpSize)
            drawRoundRect(
                color = InkMuted.copy(alpha = 0.45f),
                topLeft = Offset(vx, vy),
                size = Size(vpSize, vpSize),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                style = Stroke(width = 1.2.dp.toPx())
            )
        }
    }
}

@Composable
private fun DailyHabitsLedgerModal(
    uiState: WellnessUiState,
    onQuickLog: (QuickLogKind) -> Unit,
    onUpdateGoalPercent: (GoalItem, Int) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 430.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .heightIn(max = 580.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Daily Habit Ledger",
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkNavy
                    )
                    QuickLogKind.entries.forEach { kind ->
                        val countText = formatHabitLedgerValue(kind, uiState.metrics, uiState.extraHabitCounts)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceLow)
                                .border(1.dp, SoftBorderBlue, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SketchQuickLogIconView(kind = kind, size = 20.dp, tint = InkNavy)
                                Column {
                                    Text(kind.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = InkNavy)
                                    Text(countText, style = MaterialTheme.typography.labelSmall, color = InkMuted)
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onQuickLog(kind) },
                                shape = CircleShape,
                                color = InkNavy
                            ) {
                                Text(
                                    text = "+ Log",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnInkNavy,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    if (uiState.goals.isNotEmpty()) {
                        HorizontalDivider(color = SoftBorderBlue)
                        Text("Weekly Rings", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkNavy)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.goals.forEach { goal ->
                                GoalGaugeItem(
                                    goal = goal,
                                    onClick = {
                                        val next = if (goal.percent >= 100) 0 else (goal.percent + 10).coerceAtMost(100)
                                        onUpdateGoalPercent(goal, next)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onDismiss),
                            shape = RoundedCornerShape(12.dp),
                            color = InkNavy
                        ) {
                            Text(
                                text = "Close",
                                style = MaterialTheme.typography.labelLarge,
                                color = OnInkNavy,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSparkleStar(
    center: Offset,
    radius: Float,
    color: Color
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x, center.y, center.x + radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y + radius)
        quadraticTo(center.x, center.y, center.x - radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = color)
}

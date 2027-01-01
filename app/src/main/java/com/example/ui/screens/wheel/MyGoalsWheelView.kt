package com.example.ui.screens.wheel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.example.data.model.GoalActivity
import com.example.data.model.GoalNode
import com.example.ui.components.SketchBlockIconView
import com.example.ui.screens.GoalTreeInteractionMode
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SoftBorderBlue
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DEFAULT_WHEEL_ZOOM = 1.0f
private const val MIN_WHEEL_ZOOM = 0.55f
private const val MAX_WHEEL_ZOOM = 1.85f

// Violet / navy visual palette matching the attached Wheel View design reference
private val WheelVioletActive = Color(0xFF8F77F2)
private val WheelVioletLightActive = Color(0xFF6E5AF0)
private val WheelSelectedTealStart = Color(0xFF1E6E6B)
private val WheelSelectedTealEnd = Color(0xFF2F948A)
private val WheelDarkBgTop = Color(0xFF0C1124)
private val WheelDarkBgMid = Color(0xFF131932)
private val WheelDarkBgBottom = Color(0xFF0E1328)
private val WheelDarkSurface = Color(0xFF1A223D)
private val WheelDarkBorder = Color(0xFF455387)
private val WheelDarkHubRing = Color(0xFF2B3261)

/**
 * Capsule segmented toggle switching instantaneously between Orbit View (existing Goal Tree)
 * and Wheel View (radial visualization) without reloading or modifying goal data.
 */
@Composable
fun MyGoalsViewSwitcher(
    selectedMode: MyGoalsViewMode,
    isDarkTheme: Boolean,
    onSelectMode: (MyGoalsViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val containerBg = if (isDarkTheme) WheelDarkSurface.copy(alpha = 0.92f) else CardWhite.copy(alpha = 0.95f)
    val containerBorder = if (isDarkTheme) WheelDarkBorder.copy(alpha = 0.55f) else SoftBorderBlue
    val activeFill = if (isDarkTheme) WheelVioletActive else WheelVioletLightActive

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerBg,
        border = BorderStroke(1.dp, containerBorder),
        shadowElevation = if (isDarkTheme) 4.dp else 3.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 248.dp, max = 304.dp)
            .testTag("my_goals_view_switcher")
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ViewSwitcherSegment(
                label = "Orbit View",
                selected = selectedMode == MyGoalsViewMode.ORBIT,
                isDarkTheme = isDarkTheme,
                activeFill = activeFill,
                icon = Icons.Rounded.Hub,
                testTag = "view_switcher_orbit",
                onClick = { onSelectMode(MyGoalsViewMode.ORBIT) },
                modifier = Modifier.weight(1f)
            )
            ViewSwitcherSegment(
                label = "Wheel View",
                selected = selectedMode == MyGoalsViewMode.WHEEL,
                isDarkTheme = isDarkTheme,
                activeFill = activeFill,
                icon = Icons.Rounded.Public,
                testTag = "view_switcher_wheel",
                onClick = { onSelectMode(MyGoalsViewMode.WHEEL) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ViewSwitcherSegment(
    label: String,
    selected: Boolean,
    isDarkTheme: Boolean,
    activeFill: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) activeFill else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "view_switcher_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected -> Color.White
            isDarkTheme -> Color(0xFFB5C0E3)
            else -> InkMuted
        },
        animationSpec = tween(durationMillis = 180),
        label = "view_switcher_fg"
    )

    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Tab
                semanticsSelected = selected
                contentDescription = label
            }
            .testTag(testTag)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 13.sp
                ),
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

/**
 * Main interactive half-wheel visualization backed 100% by existing [GoalNode] and [GoalActivity]
 * lists from `WellnessUiState`. All edits, additions, deletions, and Focus starts delegate straight
 * to existing MyPlan callbacks and dialogs.
 */
@Composable
fun MyGoalsWheelView(
    goalNodes: List<GoalNode>,
    goalActivities: List<GoalActivity>,
    inFlightFocusActivityIds: Set<String>,
    selectedGoalId: String?,
    interactionMode: GoalTreeInteractionMode,
    userAvatarModel: String?,
    isDarkTheme: Boolean,
    onSelectGoalId: (String?) -> Unit,
    onOpenProfile: () -> Unit,
    onAddRootGoal: () -> Unit,
    onOpenGoalDetails: (GoalNode) -> Unit,
    onOpenAddChooser: (GoalNode) -> Unit,
    onEditGoal: (GoalNode) -> Unit,
    onEditGoalActivity: (GoalActivity) -> Unit,
    onPlayGoalActivity: (GoalActivity) -> Unit,
    onOpenHabitsLedger: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Pure visualization state (never persisted to Room/Firestore, never mutates Goal Tree data).
    var expandedGoalIds by remember { mutableStateOf(emptySet<String>()) }
    var maxVisibleDepth by rememberSaveable { mutableIntStateOf(3) }
    var rotationDeg by rememberSaveable { mutableFloatStateOf(0f) }
    var zoom by rememberSaveable { mutableFloatStateOf(DEFAULT_WHEEL_ZOOM) }

    // Prune stale expanded IDs automatically when goals are deleted in either view.
    val currentGoalIds = remember(goalNodes) { goalNodes.map { it.id }.toSet() }
    LaunchedEffect(currentGoalIds) {
        val pruned = expandedGoalIds.filter { it in currentGoalIds }.toSet()
        if (pruned.size != expandedGoalIds.size) {
            expandedGoalIds = pruned
        }
        if (selectedGoalId != null && selectedGoalId !in currentGoalIds) {
            onSelectGoalId(null)
        }
    }

    val wheelLayout = remember(goalNodes, goalActivities, expandedGoalIds, maxVisibleDepth) {
        GoalWheelHierarchyBuilder.buildLayout(
            goalNodes = goalNodes,
            goalActivities = goalActivities,
            expandedGoalIds = expandedGoalIds,
            maxVisibleDepth = maxVisibleDepth
        )
    }

    val levelOptions = remember(wheelLayout.maxAvailableDepth) {
        val maxLevel = maxOf(3, wheelLayout.maxAvailableDepth)
        (1..maxLevel).toList()
    }

    val selectedGoalNode = remember(selectedGoalId, goalNodes) {
        selectedGoalId?.let { id -> goalNodes.firstOrNull { it.id == id } }
    }
    val selectedGoalDirectChildCount = remember(selectedGoalNode?.id, goalNodes) {
        selectedGoalNode?.let { g -> goalNodes.count { it.parentGoalId == g.id } } ?: 0
    }
    val selectedGoalActivityCount = remember(selectedGoalNode?.id, goalActivities) {
        selectedGoalNode?.let { g -> goalActivities.count { it.goalId == g.id && !it.isArchived } } ?: 0
    }

    val bgBrush = if (isDarkTheme) {
        Brush.radialGradient(
            colors = listOf(Color(0xFF1A2246), WheelDarkBgMid, WheelDarkBgTop, WheelDarkBgBottom)
        )
    } else {
        Brush.radialGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFF3F5FF), Color(0xFFE7ECFE))
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
            .testTag("goals_wheel_view")
    ) {
        if (goalNodes.isEmpty()) {
            // Empty state matching MyPlan aesthetics
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 276.dp)
                    .padding(horizontal = 20.dp)
                    .testTag("wheel_empty_state_card"),
                shape = RoundedCornerShape(24.dp),
                color = if (isDarkTheme) WheelDarkSurface else CardWhite,
                border = BorderStroke(1.dp, if (isDarkTheme) WheelDarkBorder else SoftBorderBlue),
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Your Wheel is empty",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                    Text(
                        text = "Add a main goal to build your radial wheel. Everything stays synced with Orbit View.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (isDarkTheme) WheelVioletActive else WheelVioletLightActive,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onAddRootGoal)
                            .testTag("wheel_empty_add_cta")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Add Main Goal",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }
            }
        } else {
            RadialGoalWheel(
                layout = wheelLayout,
                selectedGoalId = selectedGoalId,
                inFlightFocusActivityIds = inFlightFocusActivityIds,
                interactionMode = interactionMode,
                userAvatarModel = userAvatarModel,
                isDarkTheme = isDarkTheme,
                rotationDeg = rotationDeg,
                zoom = zoom,
                onRotationChange = { rotationDeg = it },
                onZoomChange = { zoom = it.coerceIn(MIN_WHEEL_ZOOM, MAX_WHEEL_ZOOM) },
                onTapGoal = { goalEntry ->
                    onSelectGoalId(goalEntry.id)
                    if (goalEntry.hasChildren) {
                        expandedGoalIds = if (goalEntry.id in expandedGoalIds) {
                            val toCollapse = GoalWheelHierarchyBuilder.collectDescendantIds(goalEntry.id, goalNodes)
                            expandedGoalIds - toCollapse
                        } else {
                            expandedGoalIds + goalEntry.id
                        }
                    } else {
                        onOpenGoalDetails(goalEntry.node)
                    }
                },
                onTapActivity = { actEntry ->
                    when (interactionMode) {
                        GoalTreeInteractionMode.EDIT -> onEditGoalActivity(actEntry.activity)
                        GoalTreeInteractionMode.PLAY -> {
                            if (actEntry.id !in inFlightFocusActivityIds) {
                                onPlayGoalActivity(actEntry.activity)
                            }
                        }
                    }
                },
                onTapProfile = onOpenProfile,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Compact floating quick-action bar for the currently selected goal
        AnimatedVisibility(
            visible = selectedGoalNode != null,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(180)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 74.dp)
        ) {
            selectedGoalNode?.let { goal ->
                SelectedWheelGoalActionBar(
                    goal = goal,
                    childCount = selectedGoalDirectChildCount,
                    activityCount = selectedGoalActivityCount,
                    isDarkTheme = isDarkTheme,
                    onOpenDetails = { onOpenGoalDetails(goal) },
                    onEdit = { onEditGoal(goal) },
                    onAdd = { onOpenAddChooser(goal) }
                )
            }
        }

        // Bottom-left: circular list button + compact L1 / L2 / L3 (+ dynamic deeper levels) selector
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (isDarkTheme) WheelDarkSurface.copy(alpha = 0.95f) else CardWhite.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, if (isDarkTheme) WheelDarkBorder.copy(alpha = 0.65f) else SoftBorderBlue),
                shadowElevation = 5.dp,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable {
                        if (selectedGoalNode != null) {
                            onOpenGoalDetails(selectedGoalNode)
                        } else {
                            onOpenHabitsLedger()
                        }
                    }
                    .testTag("wheel_details_or_list_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                        contentDescription = if (selectedGoalNode != null) {
                            "Open ${selectedGoalNode.title} details"
                        } else {
                            "Open daily habits ledger"
                        },
                        tint = if (isDarkTheme) Color(0xFFD6DFF8) else InkNavy,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            WheelLevelSelector(
                levels = levelOptions,
                selectedMaxDepth = maxVisibleDepth,
                isDarkTheme = isDarkTheme,
                onSelectDepth = { newDepth -> maxVisibleDepth = newDepth }
            )
        }

        // Bottom-right: compact - Fit + zoom control
        WheelZoomControls(
            zoom = zoom,
            isDarkTheme = isDarkTheme,
            onZoomOut = { zoom = (zoom - 0.14f).coerceIn(MIN_WHEEL_ZOOM, MAX_WHEEL_ZOOM) },
            onFit = {
                zoom = DEFAULT_WHEEL_ZOOM
                rotationDeg = 0f
            },
            onZoomIn = { zoom = (zoom + 0.14f).coerceIn(MIN_WHEEL_ZOOM, MAX_WHEEL_ZOOM) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 14.dp)
        )
    }
}

@Composable
private fun SelectedWheelGoalActionBar(
    goal: GoalNode,
    childCount: Int,
    activityCount: Int,
    isDarkTheme: Boolean,
    onOpenDetails: () -> Unit,
    onEdit: () -> Unit,
    onAdd: () -> Unit
) {
    val bg = if (isDarkTheme) Color(0xFF1A2342).copy(alpha = 0.94f) else CardWhite.copy(alpha = 0.96f)
    val border = if (isDarkTheme) WheelVioletActive.copy(alpha = 0.55f) else SoftBorderBlue

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        shadowElevation = 6.dp,
        modifier = Modifier
            .widthIn(max = 330.dp)
            .testTag("wheel_selected_goal_bar")
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = onOpenDetails)
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SketchBlockIconView(
                icon = goal.icon,
                size = 18.dp,
                tint = Color(goal.fillHex)
            )
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = goal.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val summary = buildString {
                    append("L${goal.level}")
                    if (childCount > 0) append(" • $childCount sub")
                    if (activityCount > 0) append(" • $activityCount act")
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onEdit)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Edit ${goal.title}"
                    }
                    .testTag("wheel_selected_goal_edit"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, tint = InkNavy, modifier = Modifier.size(16.dp))
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (isDarkTheme) WheelVioletActive else WheelVioletLightActive)
                    .clickable(onClick = onAdd)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Add sub-goal or activity to ${goal.title}"
                    }
                    .testTag("wheel_selected_goal_add"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun WheelLevelSelector(
    levels: List<Int>,
    selectedMaxDepth: Int,
    isDarkTheme: Boolean,
    onSelectDepth: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeFill = if (isDarkTheme) WheelVioletActive else WheelVioletLightActive
    val pillBg = if (isDarkTheme) WheelDarkSurface.copy(alpha = 0.95f) else CardWhite.copy(alpha = 0.96f)
    val pillBorder = if (isDarkTheme) WheelDarkBorder.copy(alpha = 0.65f) else SoftBorderBlue

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = pillBg,
        border = BorderStroke(1.dp, pillBorder),
        shadowElevation = 5.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("wheel_level_selector")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            levels.forEach { level ->
                val isSel = level == selectedMaxDepth
                val bg by animateColorAsState(
                    targetValue = if (isSel) activeFill else Color.Transparent,
                    animationSpec = tween(durationMillis = 180),
                    label = "wheel_level_bg"
                )
                val fg by animateColorAsState(
                    targetValue = when {
                        isSel -> Color.White
                        isDarkTheme -> Color(0xFFB5C0E3)
                        else -> InkMuted
                    },
                    animationSpec = tween(durationMillis = 160),
                    label = "wheel_level_fg"
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(40.dp)
                        .widthIn(min = 38.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .clickable { onSelectDepth(level) }
                        .semantics {
                            role = Role.RadioButton
                            semanticsSelected = isSel
                            contentDescription = "Show up to level $level"
                        }
                        .testTag("wheel_level_L$level")
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "L$level",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 12.sp
                        ),
                        color = fg
                    )
                }
            }
        }
    }
}

@Composable
fun WheelZoomControls(
    zoom: Float,
    isDarkTheme: Boolean,
    onZoomOut: () -> Unit,
    onFit: () -> Unit,
    onZoomIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = if (isDarkTheme) WheelDarkSurface.copy(alpha = 0.95f) else CardWhite.copy(alpha = 0.96f)
    val pillBorder = if (isDarkTheme) WheelDarkBorder.copy(alpha = 0.65f) else SoftBorderBlue
    val fg = if (isDarkTheme) Color(0xFFE7EDFF) else InkNavy

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = pillBg,
        border = BorderStroke(1.dp, pillBorder),
        shadowElevation = 5.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("wheel_zoom_controls")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(enabled = zoom > MIN_WHEEL_ZOOM + 0.01f, onClick = onZoomOut)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Zoom out wheel"
                    }
                    .testTag("wheel_zoom_out"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = null,
                    tint = fg.copy(alpha = if (zoom > MIN_WHEEL_ZOOM + 0.01f) 1f else 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onFit)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Fit wheel to screen"
                    }
                    .testTag("wheel_fit_button")
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Fit",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = fg
                )
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(enabled = zoom < MAX_WHEEL_ZOOM - 0.01f, onClick = onZoomIn)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Zoom in wheel"
                    }
                    .testTag("wheel_zoom_in"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = fg.copy(alpha = if (zoom < MAX_WHEEL_ZOOM - 0.01f) 1f else 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Interactive cropped half-wheel positioned off the right screen edge with a fixed center-right
 * user profile hub, mechanical spring-animated radial sectors, curved dashed connector arcs,
 * circular touch rotation, pinch zoom, and exact polar hit-testing.
 */
@Composable
fun RadialGoalWheel(
    layout: WheelLayout,
    selectedGoalId: String?,
    inFlightFocusActivityIds: Set<String>,
    interactionMode: GoalTreeInteractionMode,
    userAvatarModel: String?,
    isDarkTheme: Boolean,
    rotationDeg: Float,
    zoom: Float,
    onRotationChange: (Float) -> Unit,
    onZoomChange: (Float) -> Unit,
    onTapGoal: (WheelNodeEntry.Goal) -> Unit,
    onTapActivity: (WheelNodeEntry.Activity) -> Unit,
    onTapProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current

    val latestRotation by rememberUpdatedState(rotationDeg)
    val latestZoom by rememberUpdatedState(zoom)
    val latestLayout by rememberUpdatedState(layout)
    val latestOnRotationChange by rememberUpdatedState(onRotationChange)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)
    val latestOnTapGoal by rememberUpdatedState(onTapGoal)
    val latestOnTapActivity by rememberUpdatedState(onTapActivity)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        // Crop wheel dramatically off the right edge, matching the reference half-wheel composition.
        val hubRadiusDp = 64.dp
        val baseInnerRadiusDp = 82.dp
        val ringThicknessDp = 96.dp
        val ringGapDp = 0.dp

        val hubRadiusPx = with(density) { hubRadiusDp.toPx() }
        val baseInnerRadiusPx = with(density) { baseInnerRadiusDp.toPx() }
        val ringThicknessPx = with(density) { ringThicknessDp.toPx() }
        val ringGapPx = with(density) { ringGapDp.toPx() }

        val centerX = widthPx + hubRadiusPx * 0.14f
        val centerY = heightPx * 0.50f

        // Per-sector mechanical emergence animations keyed by stable existing IDs.
        val sectorProgressMap = mutableMapOf<String, Float>()
        layout.sectors.forEach { sector ->
            val delayKey = sector.entry.stableKey
            key(delayKey) {
                var appeared by remember(delayKey) { mutableStateOf(sector.depth == 1) }
                LaunchedEffect(delayKey) {
                    if (!appeared) {
                        val staggerMs = (sector.siblingIndex * 38L).coerceAtMost(190L)
                        if (staggerMs > 0L) kotlinx.coroutines.delay(staggerMs)
                        appeared = true
                    }
                }
                val progress by animateFloatAsState(
                    targetValue = if (appeared) 1f else 0f,
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "wheel_sector_pop"
                )
                sectorProgressMap[delayKey] = progress
            }
        }

        val animatedZoom by animateFloatAsState(
            targetValue = zoom,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
            label = "wheel_zoom_anim"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(centerX, centerY, baseInnerRadiusPx, ringThicknessPx, ringGapPx) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val startPos = firstDown.position
                        var moved = false
                        var lastAngleDeg = atan2(
                            (startPos.y - centerY).toDouble(),
                            (startPos.x - centerX).toDouble()
                        ).toFloat() * (180f / PI.toFloat())
                        var currentRot = latestRotation

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                moved = true
                                val pinch = event.calculateZoom()
                                if (pinch != 1f) {
                                    latestOnZoomChange(latestZoom * pinch)
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val p = pressed.first()
                                val distFromDown = hypot(p.position.x - startPos.x, p.position.y - startPos.y)
                                if (distFromDown > viewConfiguration.touchSlop) {
                                    moved = true
                                }
                                if (moved) {
                                    val newAngle = atan2(
                                        (p.position.y - centerY).toDouble(),
                                        (p.position.x - centerX).toDouble()
                                    ).toFloat() * (180f / PI.toFloat())
                                    var delta = newAngle - lastAngleDeg
                                    if (delta > 180f) delta -= 360f
                                    if (delta < -180f) delta += 360f
                                    currentRot = GoalWheelHierarchyBuilder.normalizeAngle360(currentRot + delta)
                                    lastAngleDeg = newAngle
                                    latestOnRotationChange(currentRot)
                                    p.consume()
                                }
                            }
                        }

                        if (!moved) {
                            val hit = GoalWheelHierarchyBuilder.hitTestSector(
                                tapX = startPos.x,
                                tapY = startPos.y,
                                centerX = centerX,
                                centerY = centerY,
                                rotationDeg = latestRotation,
                                zoom = latestZoom,
                                baseInnerRadiusPx = baseInnerRadiusPx,
                                ringThicknessPx = ringThicknessPx,
                                ringGapPx = ringGapPx,
                                sectors = latestLayout.sectors
                            )
                            if (hit != null) {
                                when (val entry = hit.entry) {
                                    is WheelNodeEntry.Goal -> latestOnTapGoal(entry)
                                    is WheelNodeEntry.Activity -> latestOnTapActivity(entry)
                                }
                            }
                        }
                    }
                }
        ) {
            // 1. Atmospheric halo + annular radial sectors + curved dashed branch connectors
            Canvas(modifier = Modifier.fillMaxSize()) {
                val z = animatedZoom
                val baseInner = baseInnerRadiusPx * z
                val ringThick = ringThicknessPx * z
                val ringGap = ringGapPx * z
                val center = Offset(centerX, centerY)

                // Soft radial hub glow matching the reference navy/violet atmosphere
                val maxExtent = baseInner + (layout.maxVisibleRingDepth + 0.5f) * ringThick
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = if (isDarkTheme) {
                            listOf(
                                WheelVioletActive.copy(alpha = 0.22f),
                                Color(0xFF233267).copy(alpha = 0.14f),
                                Color.Transparent
                            )
                        } else {
                            listOf(
                                WheelVioletLightActive.copy(alpha = 0.12f),
                                PastelPeriwinkle.copy(alpha = 0.10f),
                                Color.Transparent
                            )
                        },
                        center = center,
                        radius = maxExtent.coerceAtLeast(baseInner * 2f)
                    ),
                    radius = maxExtent.coerceAtLeast(baseInner * 2f),
                    center = center
                )

                // Draw inner-to-outer radial sectors with smooth mechanical emergence
                layout.sectors
                    .sortedBy { it.depth }
                    .forEach { sector ->
                        val p = (sectorProgressMap[sector.entry.stableKey] ?: 1f).coerceIn(0f, 1.05f)
                        val clampedAlpha = p.coerceIn(0f, 1f)
                        if (clampedAlpha <= 0.01f) return@forEach

                        val targetInner = GoalWheelHierarchyBuilder.ringInnerRadiusPx(
                            sector.depth,
                            baseInner,
                            ringThick,
                            ringGap
                        )
                        val targetOuter = targetInner + ringThick
                        val parentOuter = (targetInner - ringGap).coerceAtLeast(baseInner)

                        val animInner = if (sector.depth == 1) targetInner else lerpFloat(parentOuter * 0.92f, targetInner, p)
                        val animOuter = if (sector.depth == 1) targetOuter else lerpFloat(parentOuter, targetOuter, p)

                        val targetStart = sector.startAngleDeg + rotationDeg
                        val targetSweep = sector.sweepAngleDeg
                        val animStart = if (sector.depth == 1) {
                            targetStart
                        } else {
                            val parentMid = sector.parentMidAngleDeg + rotationDeg
                            val midNow = lerpFloat(parentMid, targetStart + targetSweep / 2f, p)
                            midNow - (targetSweep * p.coerceIn(0.35f, 1f)) / 2f
                        }
                        val animSweep = if (sector.depth == 1) targetSweep else targetSweep * p.coerceIn(0.35f, 1f)

                        val path = buildAnnularSectorPath(
                            center = center,
                            innerRadius = animInner,
                            outerRadius = animOuter,
                            startAngleDeg = animStart,
                            sweepAngleDeg = animSweep
                        )

                        val isSelected = sector.entry is WheelNodeEntry.Goal && sector.entry.id == selectedGoalId
                        val isExpanded = sector.entry is WheelNodeEntry.Goal && sector.entry.isExpanded
                        val isGoalAccent = Color(sector.entry.fillHex)

                        val fillBrush = when {
                            isDarkTheme && sector.depth == 1 && (isSelected || isExpanded) -> {
                                Brush.radialGradient(
                                    colors = listOf(
                                        WheelSelectedTealEnd.copy(alpha = 0.96f * clampedAlpha),
                                        WheelSelectedTealStart.copy(alpha = 0.92f * clampedAlpha)
                                    ),
                                    center = center,
                                    radius = animOuter
                                )
                            }
                            isDarkTheme && sector.depth == 1 -> {
                                val tinted = lerp(Color(0xFF1D2745), isGoalAccent, 0.14f)
                                Brush.radialGradient(
                                    colors = listOf(
                                        tinted.copy(alpha = 0.92f * clampedAlpha),
                                        Color(0xFF19223C).copy(alpha = 0.92f * clampedAlpha)
                                    ),
                                    center = center,
                                    radius = animOuter
                                )
                            }
                            isDarkTheme && sector.entry is WheelNodeEntry.Activity -> {
                                val tinted = lerp(Color(0xFF2D3668), isGoalAccent, 0.28f)
                                Brush.radialGradient(
                                    colors = listOf(
                                        tinted.copy(alpha = 0.88f * clampedAlpha),
                                        Color(0xFF252D58).copy(alpha = 0.86f * clampedAlpha)
                                    ),
                                    center = center,
                                    radius = animOuter
                                )
                            }
                            isDarkTheme -> {
                                val baseColor = lerp(Color(0xFF333E74), Color(0xFF262E59), ((sector.depth - 2) * 0.25f).coerceIn(0f, 0.6f))
                                val tinted = if (isSelected || isExpanded) {
                                    lerp(WheelSelectedTealStart, WheelVioletActive, 0.35f)
                                } else {
                                    lerp(baseColor, isGoalAccent, 0.18f)
                                }
                                Brush.radialGradient(
                                    colors = listOf(
                                        tinted.copy(alpha = 0.94f * clampedAlpha),
                                        lerp(tinted, Color(0xFF1E2549), 0.35f).copy(alpha = 0.90f * clampedAlpha)
                                    ),
                                    center = center,
                                    radius = animOuter
                                )
                            }
                            // Light Mode — crisp white/pastel lavender with indigo-violet accents
                            !isDarkTheme && sector.depth == 1 && (isSelected || isExpanded) -> {
                                Brush.radialGradient(
                                    colors = listOf(
                                        WheelVioletLightActive.copy(alpha = 0.88f * clampedAlpha),
                                        Color(0xFF5644C9).copy(alpha = 0.84f * clampedAlpha)
                                    ),
                                    center = center,
                                    radius = animOuter
                                )
                            }
                            !isDarkTheme && sector.depth == 1 -> {
                                val tinted = lerp(Color(0xFFFFFFFF), isGoalAccent, 0.20f)
                                Brush.radialGradient(
                                    colors = listOf(
                                        tinted.copy(alpha = 0.96f * clampedAlpha),
                                        lerp(Color(0xFFEFF2FF), isGoalAccent, 0.14f).copy(alpha = 0.94f * clampedAlpha)
                                    ),
                                    center = center,
                                    radius = animOuter
                                )
                            }
                            else -> {
                                val tinted = lerp(Color(0xFFF1F0FF), isGoalAccent, 0.24f)
                                Brush.radialGradient(
                                    colors = listOf(
                                        tinted.copy(alpha = 0.96f * clampedAlpha),
                                        Color(0xFFE4E6FE).copy(alpha = 0.94f * clampedAlpha)
                                    ),
                                    center = center,
                                    radius = animOuter
                                )
                            }
                        }

                        drawPath(path = path, brush = fillBrush)

                        val borderColor = when {
                            isSelected || isExpanded -> if (isDarkTheme) {
                                Color(0xFF9DF0DF).copy(alpha = 0.65f * clampedAlpha)
                            } else {
                                WheelVioletLightActive.copy(alpha = 0.82f * clampedAlpha)
                            }
                            isDarkTheme -> Color(0xFF7B8FD8).copy(alpha = 0.42f * clampedAlpha)
                            else -> Color(0xFFA9B3E8).copy(alpha = 0.72f * clampedAlpha)
                        }
                        drawPath(
                            path = path,
                            color = borderColor,
                            style = Stroke(width = (if (isSelected || isExpanded) 1.5.dp else 1.0.dp).toPx())
                        )
                    }

                // Draw curved dashed arc connectors with solid branch dots (exact screenshot signature!)
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
                val connectorColor = if (isDarkTheme) Color.White.copy(alpha = 0.78f) else WheelVioletLightActive.copy(alpha = 0.82f)
                layout.connectors.forEach { conn ->
                    val parentOuterR = GoalWheelHierarchyBuilder.ringOuterRadiusPx(
                        conn.parentDepth,
                        baseInner,
                        ringThick,
                        ringGap
                    )
                    val arcR = parentOuterR + ringThick * 0.14f
                    val firstChildAngle = conn.childMidAnglesDeg.minOrNull() ?: return@forEach
                    val lastChildAngle = conn.childMidAnglesDeg.maxOrNull() ?: return@forEach
                    val sweep = (lastChildAngle - firstChildAngle).coerceAtLeast(0.5f)
                    val startScreen = firstChildAngle + rotationDeg
                    val parentMidScreen = conn.parentMidAngleDeg + rotationDeg

                    // Short spoke from parent outer rim to the dashed connector arc
                    val spokeStart = polarPoint(center, parentOuterR, parentMidScreen)
                    val spokeEnd = polarPoint(center, arcR, parentMidScreen)
                    drawLine(
                        color = connectorColor,
                        start = spokeStart,
                        end = spokeEnd,
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Curved dashed arc spanning direct children's mid-angles
                    if (conn.childMidAnglesDeg.size > 1) {
                        drawArc(
                            color = connectorColor,
                            startAngle = startScreen,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(center.x - arcR, center.y - arcR),
                            size = Size(arcR * 2f, arcR * 2f),
                            style = Stroke(width = 1.5.dp.toPx(), pathEffect = dashEffect, cap = StrokeCap.Round)
                        )
                    }

                    // Small hollow-ringed dots at each child branch point on the arc
                    conn.childMidAnglesDeg.forEach { childMid ->
                        val pt = polarPoint(center, arcR, childMid + rotationDeg)
                        drawCircle(
                            color = if (isDarkTheme) WheelDarkBgMid else Color.White,
                            radius = 4.2.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = connectorColor,
                            radius = 4.2.dp.toPx(),
                            center = pt,
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }
            }

            // 2. Crisp Compose labels, compact icons, and expand chevrons anchored on sector centroids
            layout.sectors.forEach { sector ->
                val p = (sectorProgressMap[sector.entry.stableKey] ?: 1f).coerceIn(0f, 1f)
                if (p <= 0.05f) return@forEach

                val z = animatedZoom
                val baseInner = baseInnerRadiusPx * z
                val ringThick = ringThicknessPx * z
                val ringGap = ringGapPx * z
                val targetInner = GoalWheelHierarchyBuilder.ringInnerRadiusPx(sector.depth, baseInner, ringThick, ringGap)
                val targetOuter = targetInner + ringThick
                val labelRadius = if (sector.depth == 1) {
                    (targetInner + targetOuter) * 0.50f
                } else {
                    lerpFloat(targetInner, (targetInner + targetOuter) * 0.53f, p)
                }

                val midScreenAngle = if (sector.depth == 1) {
                    sector.midAngleDeg + rotationDeg
                } else {
                    lerpFloat(sector.parentMidAngleDeg + rotationDeg, sector.midAngleDeg + rotationDeg, p)
                }
                val pos = polarPoint(Offset(centerX, centerY), labelRadius, midScreenAngle)

                val isSelectedLightL1 = !isDarkTheme && sector.depth == 1 && sector.entry is WheelNodeEntry.Goal &&
                    (sector.entry.id == selectedGoalId || sector.entry.isExpanded)
                val labelColor = when {
                    isDarkTheme -> Color.White.copy(alpha = 0.96f)
                    isSelectedLightL1 -> Color.White
                    else -> InkNavy
                }
                val iconTint = when {
                    isSelectedLightL1 -> Color.White
                    isDarkTheme -> lerp(Color(sector.entry.fillHex), Color.White, 0.45f)
                    else -> lerp(Color(sector.entry.fillHex), InkNavy, 0.35f)
                }

                val maxLabelWidth = with(density) { (sector.sweepAngleDeg / 360f * 2f * PI.toFloat() * labelRadius * 0.72f).toDp() }
                    .coerceIn(48.dp, 96.dp)

                val halfW = with(density) { (maxLabelWidth / 2f).toPx() }
                val halfH = with(density) { 26.dp.toPx() }

                val isGoalStartingFocus = sector.entry is WheelNodeEntry.Activity &&
                    interactionMode == GoalTreeInteractionMode.PLAY &&
                    sector.entry.id in inFlightFocusActivityIds

                Box(
                    modifier = Modifier
                        .offset { IntOffset((pos.x - halfW).roundToInt(), (pos.y - halfH).roundToInt()) }
                        .width(maxLabelWidth)
                        .height(52.dp)
                        .graphicsLayer {
                            alpha = p
                            scaleX = lerpFloat(0.75f, 1f, p)
                            scaleY = lerpFloat(0.75f, 1f, p)
                        }
                        .semantics {
                            contentDescription = when (val e = sector.entry) {
                                is WheelNodeEntry.Goal -> if (e.hasChildren) {
                                    "${e.title}, level ${e.depth}, ${if (e.isExpanded) "expanded" else "collapsed"}"
                                } else {
                                    "${e.title}, level ${e.depth}"
                                }
                                is WheelNodeEntry.Activity -> "${e.title}, activity"
                            }
                        }
                        .testTag(
                            when (val e = sector.entry) {
                                is WheelNodeEntry.Goal -> "wheel_goal_label_${e.id}"
                                is WheelNodeEntry.Activity -> "wheel_activity_label_${e.id}"
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (isGoalStartingFocus) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Starting focus",
                                tint = OnlineGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            SketchBlockIconView(
                                icon = sector.entry.icon,
                                size = if (sector.depth == 1) 18.dp else 16.dp,
                                tint = iconTint
                            )
                        }
                        Text(
                            text = sector.entry.title,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (sector.depth == 1) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = if (sector.depth == 1) 11.sp else 10.sp,
                                lineHeight = 12.sp
                            ),
                            color = labelColor,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Expansion indicator badge strictly ONLY when a goal actually has children
                if (sector.entry is WheelNodeEntry.Goal && sector.entry.hasChildren) {
                    val badgeRadius = targetOuter - with(density) { 10.dp.toPx() }
                    val badgeAngle = midScreenAngle + (sector.sweepAngleDeg * 0.24f).coerceAtMost(14f)
                    val badgePos = polarPoint(Offset(centerX, centerY), badgeRadius, badgeAngle)
                    val badgeSize = 18.dp
                    val badgeHalfPx = with(density) { (badgeSize / 2f).toPx() }

                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (badgePos.x - badgeHalfPx).roundToInt(),
                                    (badgePos.y - badgeHalfPx).roundToInt()
                                )
                            }
                            .size(badgeSize)
                            .graphicsLayer { alpha = p }
                            .clip(CircleShape)
                            .background(if (isDarkTheme) Color(0xFF1A223D).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.92f))
                            .border(
                                width = 1.dp,
                                color = if (isDarkTheme) Color.White.copy(alpha = 0.45f) else WheelVioletLightActive.copy(alpha = 0.6f),
                                shape = CircleShape
                            )
                            .testTag("wheel_expand_indicator_${sector.entry.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (sector.entry.isExpanded) {
                                Icons.Rounded.KeyboardArrowUp
                            } else {
                                Icons.Rounded.KeyboardArrowDown
                            },
                            contentDescription = null,
                            tint = if (isDarkTheme) Color.White else InkNavy,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            // 3. Fixed User Profile Hub cropped neatly at the right boundary (never rotates with the wheel)
            val hubDisplaySize = hubRadiusDp * 2f * animatedZoom.coerceIn(0.85f, 1.18f)
            val hubHalfPx = with(density) { (hubDisplaySize / 2f).toPx() }
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (centerX - hubHalfPx).roundToInt(),
                            (centerY - hubHalfPx).roundToInt()
                        )
                    }
                    .size(hubDisplaySize)
                    .clip(CircleShape)
                    .background(if (isDarkTheme) WheelDarkHubRing else Color.White)
                    .border(
                        width = 2.dp,
                        color = if (isDarkTheme) Color(0xFF7B82DC).copy(alpha = 0.72f) else WheelVioletLightActive.copy(alpha = 0.55f),
                        shape = CircleShape
                    )
                    .clickable(onClick = onTapProfile)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Your profile"
                    }
                    .testTag("wheel_center_profile")
                    .padding(7.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isDarkTheme) Color(0xFFF3F5FC) else CardWhite,
                    border = BorderStroke(2.dp, Color.White),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (!userAvatarModel.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = userAvatarModel,
                                contentDescription = "Your profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = "Profile avatar",
                                        tint = Color(0xFF192758),
                                        modifier = Modifier.size(44.dp)
                                    )
                                }
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "Your profile",
                                tint = Color(0xFF192758),
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun polarPoint(center: Offset, radius: Float, angleDeg: Float): Offset {
    val rad = angleDeg * (PI.toFloat() / 180f)
    return Offset(
        x = center.x + radius * cos(rad),
        y = center.y + radius * sin(rad)
    )
}

private fun buildAnnularSectorPath(
    center: Offset,
    innerRadius: Float,
    outerRadius: Float,
    startAngleDeg: Float,
    sweepAngleDeg: Float
): Path {
    val clampedSweep = sweepAngleDeg.coerceIn(0.2f, 359.8f)
    val outerRectLeft = center.x - outerRadius
    val outerRectTop = center.y - outerRadius
    val innerRectLeft = center.x - innerRadius
    val innerRectTop = center.y - innerRadius

    val startRad = startAngleDeg * (PI.toFloat() / 180f)
    val endRad = (startAngleDeg + clampedSweep) * (PI.toFloat() / 180f)

    return Path().apply {
        moveTo(
            center.x + innerRadius * cos(startRad),
            center.y + innerRadius * sin(startRad)
        )
        lineTo(
            center.x + outerRadius * cos(startRad),
            center.y + outerRadius * sin(startRad)
        )
        arcTo(
            rect = androidx.compose.ui.geometry.Rect(
                left = outerRectLeft,
                top = outerRectTop,
                right = outerRectLeft + outerRadius * 2f,
                bottom = outerRectTop + outerRadius * 2f
            ),
            startAngleDegrees = startAngleDeg,
            sweepAngleDegrees = clampedSweep,
            forceMoveTo = false
        )
        lineTo(
            center.x + innerRadius * cos(endRad),
            center.y + innerRadius * sin(endRad)
        )
        arcTo(
            rect = androidx.compose.ui.geometry.Rect(
                left = innerRectLeft,
                top = innerRectTop,
                right = innerRectLeft + innerRadius * 2f,
                bottom = innerRectTop + innerRadius * 2f
            ),
            startAngleDegrees = startAngleDeg + clampedSweep,
            sweepAngleDegrees = -clampedSweep,
            forceMoveTo = false
        )
        close()
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

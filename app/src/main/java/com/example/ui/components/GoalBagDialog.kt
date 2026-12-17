package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.data.model.formatDurationShort
import com.example.data.model.minsToHHMM
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow

/**
 * Goal Bag browser & scheduler dialog.
 * Lets users browse any goal across Level 1–3, see ONLY activities belonging to that goal,
 * create/edit activities under that goal, and schedule an activity onto the day's clock.
 */
@Composable
fun GoalBagDialog(
    goalNodes: List<GoalNode>,
    goalActivities: List<GoalActivity>,
    onCreateGoalActivity: (
        goalId: String,
        title: String,
        description: String,
        status: GoalActivityStatus,
        fillHex: Long,
        icon: BlockIcon,
        defaultDurationMins: Int,
        onCreated: ((GoalActivity) -> Unit)?
    ) -> Unit,
    onUpdateGoalActivity: (
        activityId: String,
        title: String,
        description: String,
        status: GoalActivityStatus,
        fillHex: Long,
        icon: BlockIcon,
        defaultDurationMins: Int
    ) -> Unit,
    onScheduleGoalActivity: (activity: GoalActivity, startTime: String, endTime: String) -> Unit,
    onPickForEditor: ((GoalActivity) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val orderedGoals = remember(goalNodes) { flattenGoalHierarchyInTreeOrder(goalNodes) }
    var selectedGoalId by remember(orderedGoals) {
        mutableStateOf(
            orderedGoals.firstOrNull { g -> goalActivities.any { it.goalId == g.id } }?.id
                ?: orderedGoals.firstOrNull()?.id
        )
    }
    val selectedGoal = remember(selectedGoalId, orderedGoals) {
        orderedGoals.firstOrNull { it.id == selectedGoalId } ?: orderedGoals.firstOrNull()
    }

    // Strict isolation: only activities directly attached to selectedGoal.id
    val activitiesForSelectedGoal = remember(selectedGoal?.id, goalActivities) {
        val gid = selectedGoal?.id ?: return@remember emptyList()
        goalActivities.filter { it.goalId == gid }
    }

    var selectedActivityId by remember(selectedGoal?.id, activitiesForSelectedGoal) {
        mutableStateOf(activitiesForSelectedGoal.firstOrNull()?.id)
    }
    val selectedActivity = remember(selectedActivityId, activitiesForSelectedGoal) {
        activitiesForSelectedGoal.firstOrNull { it.id == selectedActivityId }
    }

    var startMins by remember(selectedActivity?.id) { mutableIntStateOf(15 * 60) }
    var endMins by remember(selectedActivity?.id) {
        val dur = selectedActivity?.defaultDurationMins ?: 30
        mutableIntStateOf((15 * 60 + dur).coerceIn(15 * 60 + 1, 1440))
    }

    var showCreateActivityDialog by remember { mutableStateOf(false) }
    var editingActivity by remember { mutableStateOf<GoalActivity?>(null) }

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
                    .widthIn(max = 440.dp)
                    .heightIn(max = 640.dp)
                    .testTag("goal_bag_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFDF5D8))
                                .border(1.dp, Color(0xFFE7CE87), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Inventory2,
                                contentDescription = "Goal Bag",
                                tint = InkNavy,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Goal Bag",
                                style = MaterialTheme.typography.headlineSmall,
                                color = InkNavy
                            )
                            Text(
                                text = "Browse any goal across all levels and schedule its activities",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }

                    HorizontalDivider(color = SoftBorderBlue)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {

                    if (orderedGoals.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = SurfaceLow,
                            border = BorderStroke(1.dp, SoftBorderBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("goal_bag_empty_goals")
                        ) {
                            Text(
                                text = "No goals created yet. Open the Your Goals tab to build your goal map, then pick activities here anytime.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkMuted,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        // Step 1: Browse Goal Tree (Levels 1, 2, 3)
                        Text(
                            text = "1. Select a Goal (Levels 1–3)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 170.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            orderedGoals.forEach { goal ->
                                val isSelected = goal.id == selectedGoal?.id
                                val indentDp = ((goal.level - 1).coerceAtLeast(0) * 16).dp
                                val activityCount = goalActivities.count { it.goalId == goal.id }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = indentDp)
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("goal_bag_goal_${goal.id}")
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                selectedGoalId = goal.id
                                            },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isSelected) Color(goal.fillHex).copy(alpha = 0.22f) else SurfaceLow,
                                        border = BorderStroke(
                                            width = if (isSelected) 1.6.dp else 1.dp,
                                            color = if (isSelected) InkNavy else SoftBorderBlue
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (goal.level > 1) {
                                                Icon(
                                                    imageVector = Icons.Rounded.SubdirectoryArrowRight,
                                                    contentDescription = null,
                                                    tint = InkMuted,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                            SketchBlockIconView(
                                                icon = goal.icon,
                                                size = 16.dp,
                                                tint = Color(goal.fillHex)
                                            )
                                            Text(
                                                text = goal.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = InkNavy,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = CardWhite,
                                                border = BorderStroke(0.8.dp, SoftBorderBlue)
                                            ) {
                                                Text(
                                                    text = "L${goal.level} • $activityCount",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = InkMuted,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Step 2: Activities ONLY for the selected Goal
                        selectedGoal?.let { goal ->
                            HorizontalDivider(color = SoftBorderBlue)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "2. Activities for \"${goal.title}\"",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = InkNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    modifier = Modifier
                                        .testTag("goal_bag_new_activity_button")
                                        .clip(CircleShape)
                                        .clickable { showCreateActivityDialog = true },
                                    shape = CircleShape,
                                    color = InkNavy.copy(alpha = 0.1f),
                                    border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.55f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, tint = InkNavy, modifier = Modifier.size(14.dp))
                                        Text("New Activity", style = MaterialTheme.typography.labelSmall, color = InkNavy)
                                    }
                                }
                            }

                            if (activitiesForSelectedGoal.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = SurfaceLow,
                                    border = BorderStroke(1.dp, SoftBorderBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("goal_bag_no_activities")
                                ) {
                                    Text(
                                        text = "No activities in \"${goal.title}\" yet. Tap \"+ New Activity\" to create one right under this goal.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    activitiesForSelectedGoal.forEach { act ->
                                        val isPicked = selectedActivity?.id == act.id
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("goal_bag_activity_${act.id}")
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { selectedActivityId = act.id },
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isPicked) Color(0xFFFDF5D8) else SurfaceLow,
                                            border = BorderStroke(
                                                width = if (isPicked) 1.6.dp else 1.dp,
                                                color = if (isPicked) InkNavy else SoftBorderBlue
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isPicked) InkNavy else CardWhite)
                                                        .border(1.dp, if (isPicked) InkNavy else SoftBorderBlue, CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = if (isPicked) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
                                                        contentDescription = null,
                                                        tint = if (isPicked) Color.White else InkNavy,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                                SketchBlockIconView(icon = act.icon, size = 16.dp, tint = InkNavy)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = act.title,
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = InkNavy,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${act.status.label} • ${formatDurationShort(act.defaultDurationMins)}" +
                                                            if (act.description.isNotBlank()) " • ${act.description}" else "",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = InkMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .testTag("goal_bag_edit_activity_${act.id}")
                                                        .clip(CircleShape)
                                                        .clickable { editingActivity = act },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Edit,
                                                        contentDescription = "Edit ${act.title}",
                                                        tint = InkMuted,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Step 3: Time Selection (when scheduling directly)
                            if (selectedActivity != null && onPickForEditor == null) {
                                HorizontalDivider(color = SoftBorderBlue)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "3. Schedule Time",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = InkNavy
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = SurfaceContainer,
                                        border = BorderStroke(1.dp, SoftBorderBlue)
                                    ) {
                                        Text(
                                            text = formatDurationShort(endMins - startMins),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkNavy,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                TimeWheelPickerCard(
                                    label = "Start",
                                    totalMins24 = startMins,
                                    accentColor = Color(selectedActivity.fillHex),
                                    testTagPrefix = "goal_bag_start",
                                    isEndTime = false,
                                    minValidMins24 = 0,
                                    maxValidMins24 = 1439,
                                    compact = true,
                                    onTimeChanged = { nextStart ->
                                        startMins = nextStart
                                        if (endMins <= nextStart) {
                                            endMins = (nextStart + selectedActivity.defaultDurationMins).coerceAtMost(1440)
                                        }
                                    }
                                )

                                TimeWheelPickerCard(
                                    label = "End",
                                    totalMins24 = endMins,
                                    accentColor = Color(selectedActivity.fillHex),
                                    testTagPrefix = "goal_bag_end",
                                    isEndTime = true,
                                    minValidMins24 = startMins + 1,
                                    maxValidMins24 = 1440,
                                    compact = true,
                                    onTimeChanged = { nextEnd ->
                                        endMins = nextEnd.coerceIn(startMins + 1, 1440)
                                    }
                                )
                            }
                        }
                    }
                    }

                    HorizontalDivider(color = SoftBorderBlue)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onDismiss),
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceLow,
                            border = BorderStroke(1.dp, SoftBorderBlue)
                        ) {
                            Text(
                                text = "Close",
                                style = MaterialTheme.typography.labelLarge,
                                color = InkNavy,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }

                        if (selectedActivity != null) {
                            Spacer(modifier = Modifier.size(8.dp))
                            Surface(
                                modifier = Modifier
                                    .testTag("goal_bag_schedule_confirm_button")
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (onPickForEditor != null) {
                                            onPickForEditor(selectedActivity)
                                        } else if (endMins > startMins) {
                                            onScheduleGoalActivity(
                                                selectedActivity,
                                                minsToHHMM(startMins),
                                                minsToHHMM(endMins)
                                            )
                                            onDismiss()
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = InkNavy
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (onPickForEditor != null) "Use Activity" else "Add to Schedule",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateActivityDialog && selectedGoal != null) {
        GoalActivityEditorDialog(
            goalTitle = selectedGoal.title,
            defaultAccentColor = selectedGoal.fillHex,
            onSave = { title, desc, status, fillHex, icon, durMins ->
                onCreateGoalActivity(
                    selectedGoal.id,
                    title,
                    desc,
                    status,
                    fillHex,
                    icon,
                    durMins
                ) { created ->
                    selectedActivityId = created.id
                }
                showCreateActivityDialog = false
            },
            onDismiss = { showCreateActivityDialog = false }
        )
    }

    editingActivity?.let { target ->
        val ownerTitle = orderedGoals.firstOrNull { it.id == target.goalId }?.title ?: "Goal"
        GoalActivityEditorDialog(
            goalTitle = ownerTitle,
            initialActivity = target,
            onSave = { title, desc, status, fillHex, icon, durMins ->
                onUpdateGoalActivity(target.id, title, desc, status, fillHex, icon, durMins)
                editingActivity = null
            },
            onDismiss = { editingActivity = null }
        )
    }
}

internal fun flattenGoalHierarchyInTreeOrder(nodes: List<GoalNode>): List<GoalNode> {
    if (nodes.isEmpty()) return emptyList()
    val byParent = nodes.groupBy { it.parentGoalId }
    val result = mutableListOf<GoalNode>()
    fun dfs(parentId: String?) {
        val children = byParent[parentId].orEmpty().sortedBy { it.sortOrder }
        children.forEach { child ->
            result += child
            dfs(child.id)
        }
    }
    dfs(null)
    return result
}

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.data.model.formatDurationShort
import com.example.data.model.minsToHHMM
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.InkNavyLight
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.ProgressBlueEnd
import com.example.ui.theme.ProgressLavenderStart
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.WarmCreamSurface
import com.example.ui.theme.WarmCreamBorder

@Composable
fun UpcomingActivitiesCard(
    activities: List<UpcomingActivity>,
    allScheduleBlocks: List<ScheduleBlock>,
    onToggleCompleted: (UpcomingActivity) -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onAddCustomActivity: (title: String, start: String, end: String, fillHex: Long, icon: BlockIcon) -> Unit = { _, _, _, _, _ -> },
    @Suppress("UNUSED_PARAMETER")
    onUpdateActivity: (activity: UpcomingActivity, newTitle: String, start: String, end: String, fillHex: Long, icon: BlockIcon) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteActivity: (UpcomingActivity) -> Unit,
    onAddClockBlock: (title: String, start: String, end: String, fillHex: Long, icon: BlockIcon, linkToActivity: UpcomingActivity?) -> Unit,
    onUpdateScheduleBlock: (block: ScheduleBlock, newLabel: String, start: String, end: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onReorderScheduleBlocks: (draggedId: String, orderedIds: List<String>) -> Unit,
    onDeleteScheduleBlock: (ScheduleBlock) -> Unit,
    modifier: Modifier = Modifier,
    fillCardHeight: Boolean = false,
    onOpenCreateActivity: () -> Unit = {},
    onOpenEditActivity: (UpcomingActivity) -> Unit = {},
    goalNodes: List<GoalNode> = emptyList(),
    goalActivities: List<GoalActivity> = emptyList(),
    onCreateGoalActivity: (
        goalId: String,
        title: String,
        description: String,
        status: GoalActivityStatus,
        fillHex: Long,
        icon: BlockIcon,
        defaultDurationMins: Int,
        onCreated: ((GoalActivity) -> Unit)?
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onUpdateGoalActivity: (
        activityId: String,
        title: String,
        description: String,
        status: GoalActivityStatus,
        fillHex: Long,
        icon: BlockIcon,
        defaultDurationMins: Int
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onScheduleGoalActivity: (
        activity: GoalActivity,
        startTime: String,
        endTime: String,
        overrideTitle: String?,
        overrideFillHex: Long?,
        overrideIcon: BlockIcon?
    ) -> Unit = { _, _, _, _, _, _ -> },
    focusSessionsByBlockId: Map<String, com.example.data.focus.FocusSession> = emptyMap(),
    nowEpochMillis: Long = System.currentTimeMillis(),
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null
) {
    var showAllDialog by remember { mutableStateOf(false) }
    var showGoalBagDialog by remember { mutableStateOf(false) }
    var deletingActivity by remember { mutableStateOf<UpcomingActivity?>(null) }

    var showNewClockBlockDialog by remember { mutableStateOf(false) }
    var prefillClockActivity by remember { mutableStateOf<UpcomingActivity?>(null) }
    var editingClockBlock by remember { mutableStateOf<ScheduleBlock?>(null) }

    Surface(
        modifier = if (fillCardHeight) modifier.fillMaxWidth().fillMaxHeight() else modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .let { if (fillCardHeight) it.fillMaxHeight() else it }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "Upcoming Activities",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .testTag("open_goal_bag_button")
                            .clip(CircleShape)
                            .clickable { showGoalBagDialog = true },
                        shape = CircleShape,
                        color = WarmCreamSurface,
                        border = BorderStroke(1.dp, WarmCreamBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Inventory2,
                                contentDescription = "Open Goal Bag",
                                tint = InkNavy,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Goal Bag",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy
                            )
                        }
                    }

                    Text(
                        text = "See more >",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = InkNavyLight,
                        modifier = Modifier
                            .testTag("see_more_activities")
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showAllDialog = true }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            }

            // Scrollable Activity List
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (fillCardHeight) it.weight(1f) else it.heightIn(max = 210.dp) }
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (activities.isEmpty()) {
                    Text(
                        text = "No activities planned for this day yet. Tap Add new to start.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("empty_activities_message")
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                    )
                }

                activities.forEach { activity ->
                    ActivityRowItem(
                        activity = activity,
                        allScheduleBlocks = allScheduleBlocks,
                        goalNodes = goalNodes,
                        onToggle = { onToggleCompleted(activity) },
                        onEdit = { onOpenEditActivity(activity) },
                        onDelete = { deletingActivity = activity }
                    )
                }

                // Add New capsule row opening the dedicated full-screen Activity Editor page
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("add_new_activity_row")
                        .clip(CircleShape)
                        .background(SurfaceLow)
                        .drawBehind {
                            drawRoundRect(
                                color = SoftBorderBlue,
                                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                style = Stroke(
                                    width = 1.2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                                )
                            )
                        }
                        .clickable { onOpenCreateActivity() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(SurfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add new activity",
                            tint = InkNavyLight,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = "Add new",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = InkNavy
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "+ Activity",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkMuted
                    )
                }
            }
        }
    }

    if (showAllDialog) {
        AllActivitiesDialog(
            activities = activities,
            blocks = allScheduleBlocks,
            onToggle = onToggleCompleted,
            onAddCustomActivity = onAddCustomActivity,
            onOpenCreateActivity = {
                showAllDialog = false
                onOpenCreateActivity()
            },
            onEditActivity = { act ->
                showAllDialog = false
                onOpenEditActivity(act)
            },
            onDeleteActivity = { act -> deletingActivity = act },
            onAddActivityToClock = { act -> prefillClockActivity = act },
            onOpenNewClockBlock = { showNewClockBlockDialog = true },
            onEditBlock = { blk -> editingClockBlock = blk },
            onReorderBlocks = onReorderScheduleBlocks,
            onDeleteBlock = onDeleteScheduleBlock,
            onDismiss = { showAllDialog = false },
            onOpenGoalBag = { showGoalBagDialog = true },
            goalNodes = goalNodes,
            focusSessionsByBlockId = focusSessionsByBlockId,
            nowEpochMillis = nowEpochMillis,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            currentBootCount = currentBootCount
        )
    }

    deletingActivity?.let { target ->
        DeleteActivityConfirmDialog(
            activity = target,
            onConfirm = {
                onDeleteActivity(target)
                deletingActivity = null
            },
            onDismiss = { deletingActivity = null }
        )
    }

    if (showNewClockBlockDialog || prefillClockActivity != null || editingClockBlock != null) {
        val currentEdit = editingClockBlock
        ClockBlockEditorDialog(
            editingBlock = currentEdit,
            prefillFromActivity = prefillClockActivity,
            allActivities = activities,
            allBlocks = allScheduleBlocks,
            onSave = { title, start, end, colorHex, icon, linkedAct ->
                if (currentEdit != null) {
                    onUpdateScheduleBlock(currentEdit, title, start, end, colorHex, icon)
                } else {
                    onAddClockBlock(title, start, end, colorHex, icon, linkedAct)
                }
                showNewClockBlockDialog = false
                prefillClockActivity = null
                editingClockBlock = null
            },
            onDelete = if (currentEdit != null) {
                {
                    onDeleteScheduleBlock(currentEdit)
                    editingClockBlock = null
                }
            } else null,
            onDismiss = {
                showNewClockBlockDialog = false
                prefillClockActivity = null
                editingClockBlock = null
            },
            goalNodes = goalNodes,
            goalActivities = goalActivities,
            onCreateGoalActivity = onCreateGoalActivity,
            onUpdateGoalActivity = onUpdateGoalActivity,
            onScheduleGoalActivity = onScheduleGoalActivity
        )
    }

    if (showGoalBagDialog) {
        GoalBagDialog(
            goalNodes = goalNodes,
            goalActivities = goalActivities,
            onCreateGoalActivity = onCreateGoalActivity,
            onUpdateGoalActivity = onUpdateGoalActivity,
            onScheduleGoalActivity = { act, start, end ->
                onScheduleGoalActivity(act, start, end, null, null, null)
            },
            onDismiss = { showGoalBagDialog = false }
        )
    }
}

internal fun resolveLinkedScheduleBlocks(
    activity: UpcomingActivity,
    allScheduleBlocks: List<ScheduleBlock>
): List<ScheduleBlock> {
    if (allScheduleBlocks.isEmpty()) return emptyList()
    val lid = activity.linkedBlockId
    val base = lid?.removeSuffix("-am")?.removeSuffix("-pm")
    val saId = activity.scheduledActivityId?.takeIf { it.isNotBlank() }

    return allScheduleBlocks
        .filter { block ->
            (lid != null && (block.id == lid || block.id == "$base-am" || block.id == "$base-pm")) ||
                (saId != null && block.scheduledActivityId == saId)
        }
        .sortedBy { it.startMins }
}

internal fun formatActivityScheduleRange(linkedBlocks: List<ScheduleBlock>): String? {
    if (linkedBlocks.isEmpty()) return null
    val startMins = linkedBlocks.minOf { it.startMins }
    val endMins = linkedBlocks.maxOf { it.endMins }
    return "${minsToHHMM(startMins)}–${minsToHHMM(endMins)}"
}

internal fun formatActivityDurationLabel(
    activity: UpcomingActivity,
    linkedBlocks: List<ScheduleBlock>
): String {
    if (linkedBlocks.isEmpty()) return activity.durationLabel
    val startMins = linkedBlocks.minOf { it.startMins }
    val endMins = linkedBlocks.maxOf { it.endMins }
    return formatDurationShort((endMins - startMins).coerceAtLeast(1))
}

@Composable
internal fun ActivityRowItem(
    activity: UpcomingActivity,
    allScheduleBlocks: List<ScheduleBlock> = emptyList(),
    goalNodes: List<GoalNode> = emptyList(),
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val linkedBlocks = remember(activity.linkedBlockId, activity.scheduledActivityId, allScheduleBlocks) {
        resolveLinkedScheduleBlocks(activity, allScheduleBlocks)
    }
    val linkedGoal = remember(activity.goalId, goalNodes) {
        val directGoalId = activity.goalId?.takeIf { it.isNotBlank() } ?: return@remember null
        goalNodes.firstOrNull { it.id == directGoalId }
    }
    val timeRangeLabel = remember(linkedBlocks) {
        formatActivityScheduleRange(linkedBlocks)
    }
    val displayTitle = remember(activity.title, timeRangeLabel) {
        if (timeRangeLabel != null) {
            cleanActivityTitleForEdit(activity.title).ifBlank { activity.title }
        } else {
            activity.title
        }
    }
    val displayDuration = remember(activity.durationLabel, linkedBlocks) {
        formatActivityDurationLabel(activity, linkedBlocks)
    }
    val accessibleName = if (timeRangeLabel != null) "$displayTitle ($timeRangeLabel)" else displayTitle
    val titleDecoration = if (activity.isCompleted) TextDecoration.LineThrough else TextDecoration.None
    val titleColor = if (activity.isCompleted) InkMuted else InkNavy
    val timeLabelSize = MaterialTheme.typography.labelMedium.fontSize

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Soft circular toggle check
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(24.dp)
                .testTag("activity_check_${activity.id}")
                .clip(CircleShape)
                .background(if (activity.isCompleted) InkNavy else SurfaceLow)
                .border(1.4.dp, if (activity.isCompleted) InkNavy else SoftBorderBlue, CircleShape)
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            if (activity.isCompleted) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Completed $accessibleName",
                    tint = OnInkNavy,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        SketchBlockIconView(
            icon = activity.icon,
            size = 20.dp,
            tint = InkNavyLight
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("edit_activity_${activity.id}")
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Edit $displayTitle", onClick = onEdit)
                .padding(horizontal = 2.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    color = titleColor,
                                    fontWeight = FontWeight.SemiBold,
                                    textDecoration = titleDecoration
                                )
                            ) {
                                append(displayTitle)
                            }
                            if (timeRangeLabel != null) {
                                withStyle(
                                    SpanStyle(
                                        color = InkMuted,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = timeLabelSize,
                                        textDecoration = titleDecoration
                                    )
                                ) {
                                    append(" ($timeRangeLabel)")
                                }
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (linkedGoal != null) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .testTag("activity_goal_badge_${activity.id}")
                                .semantics { contentDescription = "Goal: ${linkedGoal.title}" }
                                .clip(CircleShape)
                                .background(Color(linkedGoal.fillHex).copy(alpha = 0.24f)),
                            contentAlignment = Alignment.Center
                        ) {
                            SketchBlockIconView(
                                icon = linkedGoal.icon,
                                size = 10.dp,
                                tint = InkNavyLight.copy(alpha = 0.80f)
                            )
                        }
                    }
                }
                Text(
                    text = displayDuration,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = InkNavy,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            // Soft pastel gradient progress track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(SurfaceContainer)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(activity.progressFraction.coerceIn(0.06f, 1f))
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(ProgressLavenderStart, ProgressBlueEnd)
                            )
                        )
                )
            }
        }

        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(28.dp)
                .testTag("delete_activity_${activity.id}")
                .clip(CircleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete $accessibleName",
                tint = MatteTerracotta,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

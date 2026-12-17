package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.data.model.formatDurationShort
import com.example.data.model.minsToHHMM
import com.example.icons.IconSearchRepository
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

@Composable
fun UpcomingActivitiesCard(
    activities: List<UpcomingActivity>,
    allScheduleBlocks: List<ScheduleBlock>,
    onToggleCompleted: (UpcomingActivity) -> Unit,
    onAddCustomActivity: (title: String, start: String, end: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onUpdateActivity: (activity: UpcomingActivity, newTitle: String, start: String, end: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onDeleteActivity: (UpcomingActivity) -> Unit,
    onAddClockBlock: (title: String, start: String, end: String, fillHex: Long, icon: BlockIcon, linkToActivity: UpcomingActivity?) -> Unit,
    onUpdateScheduleBlock: (block: ScheduleBlock, newLabel: String, start: String, end: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onReorderScheduleBlocks: (draggedId: String, orderedIds: List<String>) -> Unit,
    onDeleteScheduleBlock: (ScheduleBlock) -> Unit,
    modifier: Modifier = Modifier,
    fillCardHeight: Boolean = false,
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
    ) -> Unit = { _, _, _, _, _, _ -> }
) {
    var showAddForm by remember { mutableStateOf(false) }
    var showAllDialog by remember { mutableStateOf(false) }
    var showGoalBagDialog by remember { mutableStateOf(false) }
    var editingActivity by remember { mutableStateOf<UpcomingActivity?>(null) }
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
                        color = Color(0xFFFDF5D8),
                        border = BorderStroke(1.dp, Color(0xFFE7CE87))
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
                        onToggle = { onToggleCompleted(activity) },
                        onEdit = { editingActivity = activity },
                        onDelete = { deletingActivity = activity }
                    )
                }

                // Add New dashed capsule row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                        .clickable { showAddForm = !showAddForm }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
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
                            contentDescription = "Add activity",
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
                        text = "+ Schedule",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkMuted
                    )
                }
                if (fillCardHeight) {
                    AnimatedVisibility(visible = showAddForm) {
                        InlineAddActivityForm(
                            testTagPrefix = "new",
                            onCancel = { showAddForm = false },
                            onOpenGoalBag = { showGoalBagDialog = true },
                            onSubmit = { title, start, end, colorHex, icon ->
                                onAddCustomActivity(title, start, end, colorHex, icon)
                                showAddForm = false
                            }
                        )
                    }
                }
            }

            // Inline Add Activity Form (for non-bounded standalone usage)
            if (!fillCardHeight) {
                AnimatedVisibility(visible = showAddForm) {
                    InlineAddActivityForm(
                        testTagPrefix = "new",
                        onCancel = { showAddForm = false },
                        onOpenGoalBag = { showGoalBagDialog = true },
                        onSubmit = { title, start, end, colorHex, icon ->
                            onAddCustomActivity(title, start, end, colorHex, icon)
                            showAddForm = false
                        }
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
            onEditActivity = { act -> editingActivity = act },
            onDeleteActivity = { act -> deletingActivity = act },
            onAddActivityToClock = { act -> prefillClockActivity = act },
            onOpenNewClockBlock = { showNewClockBlockDialog = true },
            onEditBlock = { blk -> editingClockBlock = blk },
            onReorderBlocks = onReorderScheduleBlocks,
            onDeleteBlock = onDeleteScheduleBlock,
            onDismiss = { showAllDialog = false },
            onOpenGoalBag = { showGoalBagDialog = true }
        )
    }

    editingActivity?.let { target ->
        val linkedBlocks = remember(target, allScheduleBlocks) {
            val lid = target.linkedBlockId
            if (lid == null) emptyList()
            else {
                val base = lid.removeSuffix("-am").removeSuffix("-pm")
                allScheduleBlocks.filter {
                    it.id == lid || ((lid.endsWith("-am") || lid.endsWith("-pm")) && (it.id == "$base-am" || it.id == "$base-pm"))
                }.sortedBy { it.startMins }
            }
        }
        EditActivityDialog(
            activity = target,
            linkedBlocks = linkedBlocks,
            onSave = { title, start, end, colorHex, icon ->
                onUpdateActivity(target, title, start, end, colorHex, icon)
                editingActivity = null
            },
            onDelete = {
                onDeleteActivity(target)
                editingActivity = null
            },
            onDismiss = { editingActivity = null }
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
                showAddForm = false
            },
            onDismiss = { showGoalBagDialog = false }
        )
    }
}

@Composable
internal fun InlineAddActivityForm(
    testTagPrefix: String,
    onCancel: () -> Unit,
    onSubmit: (title: String, start: String, end: String, fillHex: Long, icon: BlockIcon) -> Unit,
    iconRepository: IconSearchRepository = SharedIconSearchProvider.repository,
    onOpenGoalBag: (() -> Unit)? = null
) {
    var newTitle by remember { mutableStateOf("") }
    var newStartMins by remember { mutableIntStateOf(15 * 60) }
    var newEndMins by remember { mutableIntStateOf(15 * 60 + 45) }
    var selectedColor by remember { mutableLongStateOf(0xFFE5BC63L) }
    var selectedIcon by remember { mutableStateOf(BlockIcon.BOOK) }

    val submitTag = if (testTagPrefix == "new") "submit_new_activity" else "submit_${testTagPrefix}_activity"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(color = SoftBorderBlue, thickness = 1.dp)

        if (onOpenGoalBag != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_goal_bag_button")
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenGoalBag),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFFDF5D8),
                border = BorderStroke(1.dp, Color(0xFFE7CE87))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Inventory2,
                        contentDescription = "Goal Bag",
                        tint = InkNavy,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Pick from Goal Bag",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkNavy
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceLow)
                .border(1.dp, SoftBorderBlue, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (newTitle.isEmpty()) {
                Text(
                    text = "Activity name...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
            }
            BasicTextField(
                value = newTitle,
                onValueChange = { newTitle = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkNavy),
                cursorBrush = SolidColor(InkNavy),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_activity_title_input")
            )
        }

        SemanticIconPickerSection(
            queryText = newTitle,
            selectedIcon = selectedIcon,
            onSelectIcon = { selectedIcon = it },
            accentColor = Color(selectedColor),
            testTagPrefix = "${testTagPrefix}_inline",
            repository = iconRepository
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Time",
                style = MaterialTheme.typography.labelMedium,
                color = InkNavy.copy(alpha = 0.78f)
            )
            Surface(
                shape = CircleShape,
                color = Color(selectedColor).copy(alpha = 0.35f),
                border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.55f))
            ) {
                Text(
                    text = "Duration: ${formatDurationShort(newEndMins - newStartMins)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkNavy,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        TimeWheelPickerCard(
            label = "Start",
            totalMins24 = newStartMins,
            accentColor = Color(selectedColor),
            testTagPrefix = "${testTagPrefix}_start",
            isEndTime = false,
            minValidMins24 = 0,
            maxValidMins24 = 1439,
            compact = true,
            onTimeChanged = { nextStart ->
                newStartMins = nextStart
                if (newEndMins <= nextStart) {
                    newEndMins = (nextStart + 30).coerceAtMost(1440)
                }
            }
        )

        TimeWheelPickerCard(
            label = "End",
            totalMins24 = newEndMins,
            accentColor = Color(selectedColor),
            testTagPrefix = "${testTagPrefix}_end",
            isEndTime = true,
            minValidMins24 = newStartMins + 1,
            maxValidMins24 = 1440,
            compact = true,
            onTimeChanged = { nextEnd ->
                newEndMins = nextEnd.coerceIn(newStartMins + 1, 1440)
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ActivityColorPalette.forEach { hex ->
                    val isSel = selectedColor == hex
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (isSel) 2.dp else 1.dp,
                                color = if (isSel) InkNavy else InkNavy.copy(alpha = 0.5f),
                                shape = CircleShape
                            )
                            .clickable { selectedColor = hex }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onCancel),
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceLow,
                    border = BorderStroke(1.dp, SoftBorderBlue)
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkNavy,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    modifier = Modifier
                        .testTag(submitTag)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            if (newTitle.isNotBlank() && newEndMins > newStartMins) {
                                onSubmit(
                                    newTitle.trim(),
                                    minsToHHMM(newStartMins),
                                    minsToHHMM(newEndMins),
                                    selectedColor,
                                    selectedIcon
                                )
                                newTitle = ""
                            }
                        },
                    shape = RoundedCornerShape(8.dp),
                    color = InkNavy
                ) {
                    Text(
                        text = "Add",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun ActivityRowItem(
    activity: UpcomingActivity,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAddToClock: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Soft circular toggle check
        Box(
            modifier = Modifier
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
                    contentDescription = "Completed ${activity.title}",
                    tint = Color.White,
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
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onEdit)
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activity.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (activity.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (activity.isCompleted) InkMuted else InkNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = activity.durationLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = InkNavy,
                    modifier = Modifier.padding(start = 6.dp)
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

        if (onAddToClock != null) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .testTag("add_activity_to_clock_${activity.id}")
                    .clip(CircleShape)
                    .background(SurfaceContainer)
                    .clickable(onClick = onAddToClock),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = "Add ${activity.title} to clock blocks",
                    tint = InkNavy,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .size(28.dp)
                .testTag("edit_activity_${activity.id}")
                .clip(CircleShape)
                .clickable(onClick = onEdit),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit ${activity.title}",
                tint = InkMuted,
                modifier = Modifier.size(15.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(28.dp)
                .testTag("delete_activity_${activity.id}")
                .clip(CircleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete ${activity.title}",
                tint = MatteTerracotta,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.example.data.focus.FocusSession
import com.example.data.focus.FocusSessionEngine
import com.example.data.focus.FocusSessionStatus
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
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.WarmCreamSurface
import com.example.ui.theme.WarmCreamBorder
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal val ActivityColorPalette = listOf(
    0xFFE5BC63L, // Pastel Amber
    0xFFD87A70L, // Matte Terracotta
    0xFFDF8578L, // Warm Coral
    0xFF8ABCE2L, // Sky Accent
    0xFF8DA4D0L, // Pastel Periwinkle
    0xFF7FB685L  // Sage Leaf
)

internal fun cleanActivityTitleForEdit(rawTitle: String): String =
    rawTitle
        .replace(Regex("""\s*\(\d{2}:\d{2}(?:\s*[–-]\s*\d{2}:\d{2})?\)$"""), "")
        .replace(Regex("""\s*\(([^)]*?)\s+\d{2}:\d{2}(?:\s*[–-]\s*\d{2}:\d{2})?\)$"""), " ($1)")
        .trim()

internal fun parseDurationMinutesFallback(label: String): Int {
    val hours = Regex("""(\d+)h""").find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val mins = Regex("""(\d+)m""").find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val total = hours * 60 + mins
    return if (total > 0) total.coerceIn(1, MAX_WHEEL_DURATION_MINS) else 30
}

@Composable
internal fun EditActivityDialog(
    activity: UpcomingActivity,
    linkedBlocks: List<ScheduleBlock>,
    onSave: (newTitle: String, startTime: String, endTime: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    iconRepository: IconSearchRepository = SharedIconSearchProvider.repository
) {
    val defaultStart = linkedBlocks.firstOrNull()?.startMins ?: (9 * 60)
    val defaultEnd = linkedBlocks.lastOrNull()?.endMins
        ?: (defaultStart + parseDurationMinutesFallback(activity.durationLabel)).coerceAtMost(1440)

    ScheduleEditorModal(
        headerTitle = "Edit Activity",
        initialTitle = cleanActivityTitleForEdit(activity.title),
        initialStartMins = defaultStart,
        initialEndMins = defaultEnd,
        initialColor = activity.fillHex,
        initialIcon = activity.icon,
        saveButtonText = "Save",
        saveTag = "edit_activity_save_button",
        titleTag = "edit_activity_title_input",
        deleteTag = "edit_activity_delete_button",
        activitiesForQuickFill = emptyList(),
        isEditMode = true,
        iconRepository = iconRepository,
        onSave = onSave,
        onDelete = onDelete,
        onDismiss = onDismiss
    )
}

@Composable
internal fun ClockBlockEditorDialog(
    editingBlock: ScheduleBlock?,
    prefillFromActivity: UpcomingActivity?,
    allActivities: List<UpcomingActivity>,
    allBlocks: List<ScheduleBlock>,
    onSave: (title: String, startTime: String, endTime: String, fillHex: Long, icon: BlockIcon, linkedActivity: UpcomingActivity?) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
    iconRepository: IconSearchRepository = SharedIconSearchProvider.repository,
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
    onScheduleGoalActivity: ((activity: GoalActivity, startTime: String, endTime: String, overrideTitle: String?, overrideFillHex: Long?, overrideIcon: BlockIcon?) -> Unit)? = null
) {
    val prefillLinked = remember(prefillFromActivity, allBlocks) {
        val act = prefillFromActivity ?: return@remember null
        val lid = act.linkedBlockId
        allBlocks.firstOrNull { it.id == lid }
    }

    val initialTitle = when {
        editingBlock != null -> editingBlock.label
        prefillFromActivity != null -> cleanActivityTitleForEdit(prefillFromActivity.title)
        else -> ""
    }
    val shouldSyncStartWithNow = editingBlock == null && prefillFromActivity == null
    val initialStart = remember(editingBlock?.id, prefillFromActivity?.id, prefillLinked?.id) {
        when {
            editingBlock != null -> editingBlock.startMins
            prefillLinked != null -> prefillLinked.startMins
            else -> currentLocalTimeMins24()
        }
    }
    val initialEnd = remember(editingBlock?.id, prefillFromActivity?.id, prefillLinked?.id, initialStart) {
        when {
            editingBlock != null -> editingBlock.endMins
            prefillLinked != null -> prefillLinked.endMins
            prefillFromActivity != null -> (initialStart + parseDurationMinutesFallback(prefillFromActivity.durationLabel)).coerceAtMost(1440)
            else -> (initialStart + 45).coerceIn(initialStart + 1, 1440)
        }
    }
    val initialColor = when {
        editingBlock != null -> editingBlock.fillHex
        prefillFromActivity != null -> prefillFromActivity.fillHex
        else -> 0xFFE5BC63L
    }
    val initialIcon = when {
        editingBlock != null -> editingBlock.icon
        prefillFromActivity != null -> prefillFromActivity.icon
        else -> BlockIcon.BOOK
    }

    var pickedActivity by remember(editingBlock?.id, prefillFromActivity?.id) {
        mutableStateOf(prefillFromActivity)
    }
    var pickedGoalActivity by remember(editingBlock?.id, prefillFromActivity?.id) {
        mutableStateOf<GoalActivity?>(null)
    }
    var showGoalBagPicker by remember { mutableStateOf(false) }

    ScheduleEditorModal(
        headerTitle = if (editingBlock != null) "Edit Clock Block" else "Add to Clock Blocks",
        initialTitle = initialTitle,
        initialStartMins = initialStart,
        initialEndMins = initialEnd,
        initialColor = initialColor,
        initialIcon = initialIcon,
        saveButtonText = if (editingBlock != null) "Save" else "Add",
        saveTag = "clock_block_save_button",
        titleTag = "clock_block_title_input",
        deleteTag = "clock_block_delete_button",
        activitiesForQuickFill = if (editingBlock == null) allActivities else emptyList(),
        isEditMode = editingBlock != null,
        syncStartWithCurrentTime = shouldSyncStartWithNow,
        iconRepository = iconRepository,
        onOpenGoalBag = if (editingBlock == null && onScheduleGoalActivity != null) {
            { showGoalBagPicker = true }
        } else null,
        pickedGoalActivity = pickedGoalActivity,
        onQuickFillPicked = {
            pickedActivity = it
            pickedGoalActivity = null
        },
        onSave = { t, s, e, col, ic ->
            val goalAct = pickedGoalActivity
            if (goalAct != null && onScheduleGoalActivity != null) {
                onScheduleGoalActivity(goalAct, s, e, t, col, ic)
                onDismiss()
            } else {
                onSave(t, s, e, col, ic, pickedActivity)
            }
        },
        onDelete = onDelete,
        onDismiss = onDismiss
    )

    if (showGoalBagPicker && onScheduleGoalActivity != null) {
        GoalBagDialog(
            goalNodes = goalNodes,
            goalActivities = goalActivities,
            onCreateGoalActivity = onCreateGoalActivity,
            onUpdateGoalActivity = onUpdateGoalActivity,
            onScheduleGoalActivity = { act, s, e ->
                onScheduleGoalActivity(act, s, e, null, null, null)
            },
            onPickForEditor = { chosen ->
                pickedGoalActivity = chosen
                pickedActivity = null
                showGoalBagPicker = false
            },
            onDismiss = { showGoalBagPicker = false }
        )
    }
}

@Composable
private fun ScheduleEditorModal(
    headerTitle: String,
    initialTitle: String,
    initialStartMins: Int,
    initialEndMins: Int,
    initialColor: Long,
    initialIcon: BlockIcon,
    saveButtonText: String,
    saveTag: String,
    titleTag: String,
    deleteTag: String,
    activitiesForQuickFill: List<UpcomingActivity>,
    isEditMode: Boolean = false,
    syncStartWithCurrentTime: Boolean = false,
    iconRepository: IconSearchRepository = SharedIconSearchProvider.repository,
    onOpenGoalBag: (() -> Unit)? = null,
    pickedGoalActivity: GoalActivity? = null,
    onQuickFillPicked: (UpcomingActivity) -> Unit = {},
    onSave: (newTitle: String, startTime: String, endTime: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var title by remember(headerTitle, initialTitle) { mutableStateOf(initialTitle) }
    var startMins by remember(headerTitle, initialStartMins) { mutableIntStateOf(initialStartMins.coerceIn(0, 1439)) }
    var endMins by remember(headerTitle, initialEndMins) {
        mutableIntStateOf(initialEndMins.coerceIn(initialStartMins.coerceIn(0, 1439) + 1, 1440))
    }
    var autoSyncTime by remember(headerTitle, syncStartWithCurrentTime) {
        mutableStateOf(syncStartWithCurrentTime)
    }
    var autoSyncDurationMins by remember(headerTitle, initialStartMins, initialEndMins) {
        mutableIntStateOf((initialEndMins - initialStartMins).coerceIn(1, MAX_WHEEL_DURATION_MINS))
    }
    var selectedColor by remember(headerTitle, initialColor) { mutableLongStateOf(initialColor) }
    var selectedIcon by remember(headerTitle, initialIcon) { mutableStateOf(initialIcon) }
    var showDurationPicker by remember(headerTitle, initialStartMins, initialEndMins) { mutableStateOf(false) }

    LaunchedEffect(pickedGoalActivity) {
        val gAct = pickedGoalActivity ?: return@LaunchedEffect
        title = gAct.title
        selectedColor = gAct.fillHex
        selectedIcon = gAct.icon
        autoSyncDurationMins = gAct.defaultDurationMins.coerceIn(1, MAX_WHEEL_DURATION_MINS)
        endMins = (startMins + autoSyncDurationMins).coerceIn(startMins + 1, 1440)
    }

    val colorChoices = remember(selectedColor) {
        if (ActivityColorPalette.contains(selectedColor)) ActivityColorPalette
        else listOf(selectedColor) + ActivityColorPalette
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .heightIn(max = 640.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(selectedColor).copy(alpha = 0.28f))
                            .border(1.dp, SoftBorderBlue, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        SketchBlockIconView(icon = selectedIcon, size = 20.dp, tint = InkNavy)
                    }
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkNavy
                    )
                }

                if (onOpenGoalBag != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clock_block_goal_bag_button")
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenGoalBag),
                        shape = RoundedCornerShape(14.dp),
                        color = WarmCreamSurface,
                        border = BorderStroke(1.dp, WarmCreamBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Inventory2,
                                contentDescription = "Open Goal Bag",
                                tint = InkNavy,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (pickedGoalActivity != null) {
                                        "Goal Bag • Selected: ${pickedGoalActivity.title}"
                                    } else {
                                        "Goal Bag"
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Browse any goal & schedule an attached activity",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }
                    }
                }

                if (activitiesForQuickFill.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Add from activities",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkNavy.copy(alpha = 0.78f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activitiesForQuickFill.forEach { act ->
                                Surface(
                                    modifier = Modifier
                                        .testTag("quick_fill_activity_${act.id}")
                                        .clip(CircleShape)
                                        .clickable {
                                            title = cleanActivityTitleForEdit(act.title)
                                            selectedColor = act.fillHex
                                            selectedIcon = act.icon
                                            val dur = parseDurationMinutesFallback(act.durationLabel)
                                            endMins = (startMins + dur).coerceIn(startMins + 1, 1440)
                                            onQuickFillPicked(act)
                                        },
                                    shape = CircleShape,
                                    color = Color(act.fillHex).copy(alpha = 0.28f),
                                    border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        SketchBlockIconView(icon = act.icon, size = 14.dp, tint = InkNavy)
                                        Text(
                                            text = cleanActivityTitleForEdit(act.title),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkNavy
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Title / Text field
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Title",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkMuted
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceLow)
                            .border(1.dp, SoftBorderBlue, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        if (title.isEmpty()) {
                            Text(
                                text = "Name...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = InkMuted
                            )
                        }
                        BasicTextField(
                            value = title,
                            onValueChange = { title = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = InkNavy),
                            cursorBrush = SolidColor(InkNavy),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(titleTag)
                        )
                    }

                    SemanticIconPickerSection(
                        selectedIcon = selectedIcon,
                        onSelectIcon = { selectedIcon = it },
                        accentColor = Color(selectedColor),
                        testTagPrefix = titleTag,
                        repository = iconRepository
                    )
                }

                // Time range steppers
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        ClickableDurationChip(
                            durationMins = (endMins - startMins).coerceAtLeast(1),
                            accentColor = Color(selectedColor),
                            labelPrefix = "Duration: ",
                            testTag = "edit_duration_button",
                            onClick = { showDurationPicker = true }
                        )
                    }

                    TimeWheelPickerCard(
                        label = "Start",
                        totalMins24 = startMins,
                        accentColor = Color(selectedColor),
                        testTagPrefix = "edit_start",
                        isEndTime = false,
                        minValidMins24 = 0,
                        maxValidMins24 = 1439,
                        syncWithCurrentTime = autoSyncTime,
                        onAutoSyncTimeChanged = { nextStart ->
                            startMins = nextStart
                            endMins = (nextStart + autoSyncDurationMins).coerceIn(nextStart + 1, 1440)
                        },
                        onManualInteraction = { autoSyncTime = false },
                        onTimeChanged = { nextStart ->
                            autoSyncTime = false
                            startMins = nextStart
                            if (endMins <= nextStart) {
                                endMins = (nextStart + 30).coerceAtMost(1440)
                            }
                        }
                    )

                    TimeWheelPickerCard(
                        label = "End",
                        totalMins24 = endMins,
                        accentColor = Color(selectedColor),
                        testTagPrefix = "edit_end",
                        isEndTime = true,
                        minValidMins24 = startMins + 1,
                        maxValidMins24 = 1440,
                        onManualInteraction = { autoSyncTime = false },
                        onTimeChanged = { nextEnd ->
                            autoSyncTime = false
                            endMins = nextEnd.coerceIn(startMins + 1, 1440)
                        }
                    )
                }

                // Color picker
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Color",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkNavy.copy(alpha = 0.78f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        colorChoices.forEachIndexed { idx, hex ->
                            val isSel = selectedColor == hex
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("edit_color_$idx")
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (isSel) 2.5.dp else 1.2.dp,
                                        color = if (isSel) InkNavy else InkNavy.copy(alpha = 0.45f),
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = hex }
                            )
                        }
                    }
                }

                HorizontalDivider(color = SoftBorderBlue)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (onDelete != null) Arrangement.SpaceBetween else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onDelete != null) {
                        Surface(
                            modifier = Modifier
                                .testTag(deleteTag)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onDelete),
                            shape = RoundedCornerShape(12.dp),
                            color = MatteTerracotta
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Delete",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onDismiss),
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceLow,
                            border = BorderStroke(1.dp, SoftBorderBlue)
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                color = InkNavy,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .testTag(saveTag)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (title.isNotBlank() && endMins > startMins) {
                                        onSave(
                                            title.trim(),
                                            minsToHHMM(startMins),
                                            minsToHHMM(endMins),
                                            selectedColor,
                                            selectedIcon
                                        )
                                    }
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = InkNavy
                        ) {
                            Text(
                                text = saveButtonText,
                                style = MaterialTheme.typography.labelLarge,
                                color = OnInkNavy,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
            }
        }
    }

    if (showDurationPicker) {
        val maxSchedulable = (1440 - startMins).coerceIn(1, MAX_WHEEL_DURATION_MINS)
        val minSchedulable = if (maxSchedulable < 5) 1 else 5
        DurationWheelPickerDialog(
            initialDurationMins = (endMins - startMins).coerceAtLeast(1),
            accentColor = Color(selectedColor),
            minDurationMins = minSchedulable,
            maxDurationMins = maxSchedulable,
            onConfirm = { chosenMins ->
                autoSyncDurationMins = chosenMins
                endMins = (startMins + chosenMins).coerceIn(startMins + 1, 1440)
                showDurationPicker = false
            },
            onDismiss = { showDurationPicker = false }
        )
    }
}

@Composable
private fun SmallStepPill(text: String, tag: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .testTag(tag)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = SurfaceContainer,
        border = BorderStroke(1.dp, SoftBorderBlue)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = InkNavy,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
        )
    }
}

@Composable
internal fun DeleteActivityConfirmDialog(
    activity: UpcomingActivity,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Delete Activity?",
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkNavy
                )
                Text(
                    text = "Remove \"${activity.title}\" from your activities and clock schedule?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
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
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkNavy,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                    Spacer(modifier = Modifier.size(8.dp))
                    Surface(
                        modifier = Modifier
                            .testTag("confirm_delete_activity_button")
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onConfirm),
                        shape = RoundedCornerShape(12.dp),
                        color = MatteTerracotta
                    ) {
                        Text(
                            text = "Delete",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

internal data class ClockBlockDragLayout(
    val origTopById: Map<String, Float>,
    val targetTopById: Map<String, Float>,
    val previewOrder: List<ScheduleBlock>,
    val targetIndex: Int,
    val clampedDeltaY: Float,
    val draggedHeightPx: Float,
    val targetSlotTopPx: Float
)

internal fun computeClockBlockDragLayout(
    frozenBlocks: List<ScheduleBlock>,
    draggedBlockId: String?,
    rawDragDeltaY: Float,
    rowHeightsPx: Map<String, Int>,
    spacingPx: Float,
    defaultRowPx: Float
): ClockBlockDragLayout {
    fun heightOf(id: String): Float = (rowHeightsPx[id]?.toFloat() ?: defaultRowPx).coerceAtLeast(1f)

    val origTopById = HashMap<String, Float>(frozenBlocks.size)
    var yCursor = 0f
    frozenBlocks.forEachIndexed { index, blk ->
        origTopById[blk.id] = yCursor
        yCursor += heightOf(blk.id)
        if (index < frozenBlocks.lastIndex) {
            yCursor += spacingPx
        }
    }
    val totalHeight = yCursor

    val dragOrigIdx = if (draggedBlockId != null) {
        frozenBlocks.indexOfFirst { it.id == draggedBlockId }
    } else {
        -1
    }
    if (draggedBlockId == null || dragOrigIdx == -1) {
        return ClockBlockDragLayout(
            origTopById = origTopById,
            targetTopById = origTopById,
            previewOrder = frozenBlocks,
            targetIndex = -1,
            clampedDeltaY = 0f,
            draggedHeightPx = 0f,
            targetSlotTopPx = 0f
        )
    }

    val draggedOrigTop = origTopById[draggedBlockId] ?: 0f
    val draggedHeight = heightOf(draggedBlockId)
    val minDelta = -draggedOrigTop
    val maxDelta = (totalHeight - draggedHeight - draggedOrigTop).coerceAtLeast(minDelta)
    val clampedDelta = rawDragDeltaY.coerceIn(minDelta, maxDelta)
    val draggedVisualTop = draggedOrigTop + clampedDelta
    val draggedVisualBottom = draggedVisualTop + draggedHeight

    var targetIndex = dragOrigIdx
    if (clampedDelta > 0f) {
        for (i in (dragOrigIdx + 1) until frozenBlocks.size) {
            val other = frozenBlocks[i]
            val otherCenterY = (origTopById[other.id] ?: 0f) + heightOf(other.id) / 2f
            if (draggedVisualBottom > otherCenterY) {
                targetIndex = i
            }
        }
    } else if (clampedDelta < 0f) {
        for (i in (dragOrigIdx - 1) downTo 0) {
            val other = frozenBlocks[i]
            val otherCenterY = (origTopById[other.id] ?: 0f) + heightOf(other.id) / 2f
            if (draggedVisualTop < otherCenterY) {
                targetIndex = i
            }
        }
    }
    targetIndex = targetIndex.coerceIn(0, frozenBlocks.lastIndex)

    val previewOrder = frozenBlocks.toMutableList().apply {
        val moved = removeAt(dragOrigIdx)
        add(targetIndex, moved)
    }
    val targetTopById = HashMap<String, Float>(previewOrder.size)
    var targetCursor = 0f
    previewOrder.forEachIndexed { index, blk ->
        targetTopById[blk.id] = targetCursor
        targetCursor += heightOf(blk.id)
        if (index < previewOrder.lastIndex) {
            targetCursor += spacingPx
        }
    }

    return ClockBlockDragLayout(
        origTopById = origTopById,
        targetTopById = targetTopById,
        previewOrder = previewOrder,
        targetIndex = targetIndex,
        clampedDeltaY = clampedDelta,
        draggedHeightPx = draggedHeight,
        targetSlotTopPx = targetTopById[draggedBlockId] ?: draggedOrigTop
    )
}

@Composable
internal fun AllActivitiesDialog(
    activities: List<UpcomingActivity>,
    blocks: List<ScheduleBlock>,
    onToggle: (UpcomingActivity) -> Unit,
    onAddCustomActivity: (title: String, start: String, end: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onEditActivity: (UpcomingActivity) -> Unit,
    onDeleteActivity: (UpcomingActivity) -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onAddActivityToClock: (UpcomingActivity) -> Unit,
    onOpenNewClockBlock: () -> Unit,
    onEditBlock: (ScheduleBlock) -> Unit,
    onReorderBlocks: (draggedId: String, orderedIds: List<String>) -> Unit,
    onDeleteBlock: (ScheduleBlock) -> Unit,
    onDismiss: () -> Unit,
    onOpenGoalBag: (() -> Unit)? = null,
    onOpenCreateActivity: (() -> Unit)? = null,
    goalNodes: List<GoalNode> = emptyList(),
    focusSessionsByBlockId: Map<String, FocusSession> = emptyMap(),
    nowEpochMillis: Long = System.currentTimeMillis(),
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null
) {
    var showInlineAdd by remember { mutableStateOf(false) }
    val sortedBlocks = remember(blocks) { blocks.sortedBy { it.startMins } }
    val currentSortedBlocks by rememberUpdatedState(sortedBlocks)
    val currentOnReorderBlocks by rememberUpdatedState(onReorderBlocks)
    var frozenBlocks by remember { mutableStateOf(sortedBlocks) }
    var pendingOrderIds by remember { mutableStateOf<List<String>?>(null) }
    var pendingBaselineIds by remember { mutableStateOf<List<String>?>(null) }
    var draggingBlockId by remember { mutableStateOf<String?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }
    val rowHeightsPx = remember { mutableStateMapOf<String, Int>() }
    val animatables = remember { mutableMapOf<String, Animatable<Float, AnimationVector1D>>() }
    val coroutineScope = rememberCoroutineScope()
    val dialogScrollState = rememberScrollState()
    val density = LocalDensity.current
    val spacingPx = with(density) { 6.dp.toPx() }
    val defaultRowPx = with(density) { 52.dp.toPx() }
    val reorderSpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        )
    }

    LaunchedEffect(sortedBlocks, draggingBlockId) {
        if (draggingBlockId != null) return@LaunchedEffect
        val sortedIds = sortedBlocks.map { it.id }
        val pending = pendingOrderIds
        if (pending != null) {
            if (sortedIds == pending || sortedIds != pendingBaselineIds) {
                frozenBlocks = sortedBlocks
                pendingOrderIds = null
                pendingBaselineIds = null
            }
        } else {
            frozenBlocks = sortedBlocks
        }
    }

    LaunchedEffect(pendingOrderIds) {
        if (pendingOrderIds != null) {
            delay(2000L)
            if (draggingBlockId == null) {
                pendingOrderIds = null
                pendingBaselineIds = null
                frozenBlocks = currentSortedBlocks
            }
        }
    }

    LaunchedEffect(frozenBlocks) {
        val activeIds = frozenBlocks.map { it.id }.toSet()
        animatables.keys.retainAll(activeIds)
        rowHeightsPx.keys.retainAll(activeIds)
    }

    val dragLayout = computeClockBlockDragLayout(
        frozenBlocks = frozenBlocks,
        draggedBlockId = draggingBlockId,
        rawDragDeltaY = dragDeltaY,
        rowHeightsPx = rowHeightsPx,
        spacingPx = spacingPx,
        defaultRowPx = defaultRowPx
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .heightIn(max = 540.dp)
                    .verticalScroll(dialogScrollState, enabled = draggingBlockId == null),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Full Day Schedule",
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkNavy
                )
                if (activities.isEmpty()) {
                    Text(
                        text = "No upcoming activities yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )
                } else {
                    activities.forEach { act ->
                        ActivityRowItem(
                            activity = act,
                            allScheduleBlocks = blocks,
                            goalNodes = goalNodes,
                            onToggle = { onToggle(act) },
                            onEdit = { onEditActivity(act) },
                            onDelete = { onDeleteActivity(act) }
                        )
                    }
                }

                // Add New dashed row inside See More dialog -> opens dedicated full-screen page when wired
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_add_new_activity_row")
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
                        .clickable {
                            if (onOpenCreateActivity != null) {
                                onOpenCreateActivity()
                            } else {
                                showInlineAdd = !showInlineAdd
                            }
                        }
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
                            tint = InkNavy,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = "Add new",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkNavy
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "+ Activity",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }

                if (onOpenCreateActivity == null) {
                    AnimatedVisibility(visible = showInlineAdd) {
                        InlineAddActivityForm(
                            testTagPrefix = "dialog_new",
                            onCancel = { showInlineAdd = false },
                            onOpenGoalBag = onOpenGoalBag,
                            onSubmit = { title, start, end, colorHex, icon ->
                                onAddCustomActivity(title, start, end, colorHex, icon)
                                showInlineAdd = false
                            }
                        )
                    }
                }

                HorizontalDivider(color = SoftBorderBlue)

                // Clock Blocks Header + Goal Bag + Add Block buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Clock Blocks (${frozenBlocks.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkNavy
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (onOpenGoalBag != null) {
                            Surface(
                                modifier = Modifier
                                    .testTag("dialog_goal_bag_button")
                                    .clip(CircleShape)
                                    .clickable(onClick = onOpenGoalBag),
                                shape = CircleShape,
                                color = WarmCreamSurface,
                                border = BorderStroke(1.dp, WarmCreamBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Inventory2,
                                        contentDescription = "Goal Bag",
                                        tint = InkNavy,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Goal Bag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkNavy
                                    )
                                }
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .testTag("add_clock_block_button")
                                .clip(CircleShape)
                                .clickable(onClick = onOpenNewClockBlock),
                            shape = CircleShape,
                            color = InkNavy.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Add clock block",
                                    tint = InkNavy,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Add Block",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkNavy
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    // Highlighted destination slot indicator sitting cleanly inside the opened gap
                    if (draggingBlockId != null && dragLayout.targetIndex >= 0 && dragLayout.draggedHeightPx > 0f) {
                        val slotHeightDp = with(density) { dragLayout.draggedHeightPx.toDp() }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(0, dragLayout.targetSlotTopPx.roundToInt()) }
                                .height(slotHeightDp)
                                .zIndex(0f)
                                .testTag("clock_block_drop_indicator")
                                .clip(RoundedCornerShape(14.dp))
                                .background(PastelPeriwinkle.copy(alpha = 0.16f))
                                .drawBehind {
                                    drawRoundRect(
                                        color = InkNavy.copy(alpha = 0.55f),
                                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                        style = Stroke(
                                            width = 1.6.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                                        )
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Drop here • #${dragLayout.targetIndex + 1}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy.copy(alpha = 0.78f)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        frozenBlocks.forEach { block ->
                            key(block.id) {
                                val isDraggingThis = draggingBlockId == block.id
                                val itemAnim = remember(block.id) {
                                    animatables.getOrPut(block.id) { Animatable(0f) }
                                }
                                val targetSiblingOffset = if (!isDraggingThis && draggingBlockId != null) {
                                    (dragLayout.targetTopById[block.id] ?: 0f) - (dragLayout.origTopById[block.id] ?: 0f)
                                } else {
                                    0f
                                }

                                LaunchedEffect(draggingBlockId, targetSiblingOffset) {
                                    if (!isDraggingThis && draggingBlockId != null) {
                                        itemAnim.animateTo(
                                            targetValue = targetSiblingOffset,
                                            animationSpec = reorderSpring
                                        )
                                    }
                                }

                                val session = focusSessionsByBlockId[block.id]?.takeIf {
                                    it.status != FocusSessionStatus.NOT_STARTED &&
                                        it.firstStartWallMs != null &&
                                        it.intervals.isNotEmpty()
                                }
                                val sessionMetrics = session?.let { s ->
                                    FocusSessionEngine.computeMetrics(
                                        session = s,
                                        nowWallMs = nowEpochMillis,
                                        nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                                        currentBootCount = currentBootCount
                                    )
                                }
                                val hasPausedIntervals = sessionMetrics != null &&
                                    (sessionMetrics.totalPausedMs > 0L || sessionMetrics.status == FocusSessionStatus.PAUSED)

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("clock_block_row_${block.id}")
                                        .zIndex(if (isDraggingThis) 10f else 1f)
                                        .onSizeChanged { rowHeightsPx[block.id] = it.height }
                                        .graphicsLayer {
                                            translationY = if (isDraggingThis) dragLayout.clampedDeltaY else itemAnim.value
                                            scaleX = if (isDraggingThis) 1.02f else 1f
                                            scaleY = if (isDraggingThis) 1.02f else 1f
                                            shadowElevation = if (isDraggingThis) 12f else 0f
                                        }
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isDraggingThis) {
                                                CardWhite
                                            } else {
                                                block.fillColor.copy(alpha = 0.16f)
                                            }
                                        )
                                        .background(
                                            if (isDraggingThis) block.fillColor.copy(alpha = 0.28f) else Color.Transparent
                                        )
                                        .border(
                                            width = if (isDraggingThis) 1.5.dp else 1.dp,
                                            color = if (isDraggingThis) InkNavy else SoftBorderBlue,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable(enabled = draggingBlockId == null) { onEditBlock(block) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        SketchBlockIconView(icon = block.icon, size = 18.dp, tint = InkNavy)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = block.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = InkNavy,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (session != null && sessionMetrics != null && hasPausedIntervals) {
                                                val startWallStr = formatWallClockTime(sessionMetrics.timelineStartWallMs)
                                                val endWallStr = formatWallClockTime(sessionMetrics.timelineEndWallMs)
                                                val actualFocusMins = (sessionMetrics.trackedActiveFocusMs / 60_000L).toInt().coerceAtLeast(0)
                                                val pausedSecs = (sessionMetrics.totalPausedMs / 1_000L).toInt().coerceAtLeast(0)
                                                val plannedMins = (session.plannedDurationMs / 60_000L).toInt()
                                                    .takeIf { it > 0 }
                                                    ?: block.durationMins.coerceAtLeast(1)
                                                Text(
                                                    text = "$startWallStr–$endWallStr • Focus ${formatDurationShort(actualFocusMins)} • Paused ${formatPauseDurationCompact(pausedSecs)} (Plan ${formatDurationShort(plannedMins)})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = InkNavy.copy(alpha = 0.80f),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.testTag("clock_block_focus_summary_${block.id}")
                                                )
                                            } else {
                                                Text(
                                                    text = "${block.start}–${block.end} • ${formatDurationShort(block.durationMins)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = InkNavy.copy(alpha = 0.78f)
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .testTag("drag_handle_${block.id}")
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (isDraggingThis) InkNavy.copy(alpha = 0.14f) else InkNavy.copy(alpha = 0.06f)
                                                )
                                                .pointerInput(block.id) {
                                                    detectVerticalDragGestures(
                                                        onDragStart = {
                                                            val currentAnim = animatables[block.id]
                                                            val residual = currentAnim?.value ?: 0f
                                                            if (residual != 0f && currentAnim != null) {
                                                                coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                                    currentAnim.snapTo(0f)
                                                                }
                                                            }
                                                            draggingBlockId = block.id
                                                            dragDeltaY = residual
                                                        },
                                                        onVerticalDrag = { change, dragAmount ->
                                                            change.consume()
                                                            val nextLayout = computeClockBlockDragLayout(
                                                                frozenBlocks = frozenBlocks,
                                                                draggedBlockId = block.id,
                                                                rawDragDeltaY = dragDeltaY + dragAmount,
                                                                rowHeightsPx = rowHeightsPx,
                                                                spacingPx = spacingPx,
                                                                defaultRowPx = defaultRowPx
                                                            )
                                                            dragDeltaY = nextLayout.clampedDeltaY
                                                        },
                                                        onDragEnd = {
                                                            val finalLayout = computeClockBlockDragLayout(
                                                                frozenBlocks = frozenBlocks,
                                                                draggedBlockId = block.id,
                                                                rawDragDeltaY = dragDeltaY,
                                                                rowHeightsPx = rowHeightsPx,
                                                                spacingPx = spacingPx,
                                                                defaultRowPx = defaultRowPx
                                                            )
                                                            val origIdx = frozenBlocks.indexOfFirst { it.id == block.id }
                                                            val didReorder = origIdx != -1 &&
                                                                finalLayout.targetIndex != -1 &&
                                                                finalLayout.targetIndex != origIdx

                                                            if (!didReorder) {
                                                                val draggedAnim = animatables.getOrPut(block.id) { Animatable(0f) }
                                                                val startY = finalLayout.clampedDeltaY
                                                                draggingBlockId = null
                                                                dragDeltaY = 0f
                                                                coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                                    draggedAnim.snapTo(startY)
                                                                    if (startY != 0f) {
                                                                        draggedAnim.animateTo(0f, reorderSpring)
                                                                    }
                                                                }
                                                                frozenBlocks.forEach { other ->
                                                                    if (other.id != block.id) {
                                                                        val otherAnim = animatables[other.id]
                                                                        if (otherAnim != null && otherAnim.value != 0f) {
                                                                            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                                                otherAnim.animateTo(0f, reorderSpring)
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            } else {
                                                                val finalBlocks = finalLayout.previewOrder
                                                                val finalIds = finalBlocks.map { it.id }
                                                                val residualById = HashMap<String, Float>(finalBlocks.size)
                                                                finalBlocks.forEach { b ->
                                                                    val oldOrigTop = finalLayout.origTopById[b.id] ?: 0f
                                                                    val currentVisualShift = if (b.id == block.id) {
                                                                        finalLayout.clampedDeltaY
                                                                    } else {
                                                                        animatables[b.id]?.value ?: 0f
                                                                    }
                                                                    val newTop = finalLayout.targetTopById[b.id] ?: oldOrigTop
                                                                    residualById[b.id] = (oldOrigTop + currentVisualShift) - newTop
                                                                }

                                                                pendingBaselineIds = currentSortedBlocks.map { it.id }
                                                                pendingOrderIds = finalIds
                                                                frozenBlocks = finalBlocks
                                                                draggingBlockId = null
                                                                dragDeltaY = 0f

                                                                finalBlocks.forEach { b ->
                                                                    val anim = animatables.getOrPut(b.id) { Animatable(0f) }
                                                                    val residual = residualById[b.id] ?: 0f
                                                                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                                        anim.snapTo(residual)
                                                                        if (residual != 0f) {
                                                                            anim.animateTo(0f, reorderSpring)
                                                                        }
                                                                    }
                                                                }
                                                                currentOnReorderBlocks(block.id, finalIds)
                                                            }
                                                        },
                                                        onDragCancel = {
                                                            val cancelLayout = computeClockBlockDragLayout(
                                                                frozenBlocks = frozenBlocks,
                                                                draggedBlockId = block.id,
                                                                rawDragDeltaY = dragDeltaY,
                                                                rowHeightsPx = rowHeightsPx,
                                                                spacingPx = spacingPx,
                                                                defaultRowPx = defaultRowPx
                                                            )
                                                            val draggedAnim = animatables.getOrPut(block.id) { Animatable(0f) }
                                                            val startY = cancelLayout.clampedDeltaY
                                                            draggingBlockId = null
                                                            dragDeltaY = 0f
                                                            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                                draggedAnim.snapTo(startY)
                                                                if (startY != 0f) {
                                                                    draggedAnim.animateTo(0f, reorderSpring)
                                                                }
                                                            }
                                                            frozenBlocks.forEach { other ->
                                                                if (other.id != block.id) {
                                                                    val otherAnim = animatables[other.id]
                                                                    if (otherAnim != null && otherAnim.value != 0f) {
                                                                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                                            otherAnim.animateTo(0f, reorderSpring)
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    )
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DragHandle,
                                                contentDescription = "Drag to reorder ${block.label}",
                                                tint = if (isDraggingThis) InkNavy else InkNavy.copy(alpha = 0.78f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .testTag("delete_block_${block.id}")
                                                .clip(CircleShape)
                                                .clickable(enabled = draggingBlockId == null) { onDeleteBlock(block) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete block ${block.label}",
                                                tint = MatteTerracotta,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    }
                                    if (sessionMetrics != null && hasPausedIntervals) {
                                        val pausedSecs = (sessionMetrics.totalPausedMs / 1_000L).toInt().coerceAtLeast(0)
                                        FocusSegmentedTimelineBar(
                                            segments = sessionMetrics.timelineSegments,
                                            isPaused = sessionMetrics.status == FocusSessionStatus.PAUSED,
                                            totalPausedSeconds = pausedSecs,
                                            modifier = Modifier.padding(horizontal = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss),
                    shape = RoundedCornerShape(12.dp),
                    color = InkNavy
                ) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelLarge,
                        color = OnInkNavy,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

private data class FocusActivityOption(
    val key: String,
    val label: String,
    val fillHex: Long,
    val icon: BlockIcon,
    val suggestedDurationMins: Int
)

@Composable
internal fun ManualFocusDialog(
    nowMins24: Int,
    activities: List<UpcomingActivity>,
    scheduleBlocks: List<ScheduleBlock>,
    onStartFocus: (title: String, durationMins: Int, fillHex: Long, icon: BlockIcon) -> Unit,
    onDismiss: () -> Unit,
    iconRepository: com.example.icons.IconSearchRepository = SharedIconSearchProvider.repository,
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
    onScheduleGoalActivity: (activity: GoalActivity, startTime: String, endTime: String) -> Unit = { _, _, _ -> }
) {
    val quickOptions = remember(activities, scheduleBlocks) {
        val seen = linkedSetOf<String>()
        val list = mutableListOf<FocusActivityOption>()
        activities.forEach { act ->
            val clean = cleanActivityTitleForEdit(act.title)
            val norm = clean.lowercase()
            if (clean.isNotBlank() && norm !in seen) {
                seen += norm
                list += FocusActivityOption(
                    key = "act_${act.id}",
                    label = clean,
                    fillHex = act.fillHex,
                    icon = act.icon,
                    suggestedDurationMins = parseDurationMinutesFallback(act.durationLabel).coerceIn(1, MAX_WHEEL_DURATION_MINS)
                )
            }
        }
        scheduleBlocks.filter { !it.isManualFocus }.forEach { blk ->
            val clean = blk.label.trim()
            val norm = clean.lowercase()
            if (clean.isNotBlank() && norm !in seen) {
                seen += norm
                list += FocusActivityOption(
                    key = "blk_${blk.id}",
                    label = clean,
                    fillHex = blk.fillHex,
                    icon = blk.icon,
                    suggestedDurationMins = blk.durationMins.coerceIn(1, MAX_WHEEL_DURATION_MINS)
                )
            }
        }
        list
    }

    var title by remember { mutableStateOf("") }
    var durationMins by remember { mutableIntStateOf(25) }
    var selectedColor by remember { mutableLongStateOf(0xFF8ABCE2L) }
    var selectedIcon by remember { mutableStateOf(BlockIcon.CODE) }
    var pickedOptionKey by remember { mutableStateOf<String?>(null) }
    var pickedGoalActivityTitle by remember { mutableStateOf<String?>(null) }
    var showGoalBagDialog by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }

    val colorChoices = remember(selectedColor) {
        if (ActivityColorPalette.contains(selectedColor)) ActivityColorPalette
        else listOf(selectedColor) + ActivityColorPalette
    }

    val clampedStart = nowMins24.coerceIn(0, 1439)
    val maxPossibleDuration = (1440 - clampedStart).coerceIn(1, MAX_WHEEL_DURATION_MINS)
    val effectiveDuration = durationMins.coerceIn(1, maxPossibleDuration)
    val plannedEnd = (clampedStart + effectiveDuration).coerceAtMost(1440)
    val presetDurations = remember(maxPossibleDuration) {
        listOf(1, 5, 15, 25, 45, 60, 90).filter { it <= maxPossibleDuration }.ifEmpty { listOf(maxPossibleDuration) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .testTag("manual_focus_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .heightIn(max = 640.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(selectedColor).copy(alpha = 0.28f))
                            .border(1.dp, SoftBorderBlue, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        SketchBlockIconView(icon = selectedIcon, size = 20.dp, tint = InkNavy)
                    }
                    Column {
                        Text(
                            text = "Start Focus Session",
                            style = MaterialTheme.typography.headlineSmall,
                            color = InkNavy
                        )
                        Text(
                            text = "${minsToHHMM(clampedStart)} – ${minsToHHMM(plannedEnd)} • ${formatDurationShort(effectiveDuration)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                }

                if (quickOptions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Choose an activity",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkNavy.copy(alpha = 0.78f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickOptions.forEach { option ->
                                val isPicked = pickedOptionKey == option.key
                                Surface(
                                    modifier = Modifier
                                        .testTag("manual_focus_pick_${option.key}")
                                        .clip(CircleShape)
                                        .clickable {
                                            pickedOptionKey = option.key
                                            pickedGoalActivityTitle = null
                                            title = option.label
                                            selectedColor = option.fillHex
                                            selectedIcon = option.icon
                                            durationMins = option.suggestedDurationMins
                                        },
                                    shape = CircleShape,
                                    color = if (isPicked) {
                                        Color(option.fillHex).copy(alpha = 0.45f)
                                    } else {
                                        Color(option.fillHex).copy(alpha = 0.18f)
                                    },
                                    border = BorderStroke(
                                        width = if (isPicked) 1.8.dp else 1.dp,
                                        color = if (isPicked) InkNavy else SoftBorderBlue
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        SketchBlockIconView(icon = option.icon, size = 14.dp, tint = InkNavy)
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkNavy
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Goal Bag button directly below "Choose an activity"
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("manual_focus_goal_bag_button")
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showGoalBagDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = WarmCreamSurface,
                    border = BorderStroke(1.dp, WarmCreamBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Inventory2,
                            contentDescription = "Open Goal Bag",
                            tint = InkNavy,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (pickedGoalActivityTitle != null) {
                                "Goal Bag • $pickedGoalActivityTitle"
                            } else {
                                "Goal Bag"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Browse",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                }

                // Or type a new activity name
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Or type activity name",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkMuted
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceLow)
                            .border(1.dp, SoftBorderBlue, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        if (title.isEmpty()) {
                            Text(
                                text = "What do you want to focus on?",
                                style = MaterialTheme.typography.bodyLarge,
                                color = InkMuted
                            )
                        }
                        BasicTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                pickedOptionKey = null
                                pickedGoalActivityTitle = null
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = InkNavy),
                            cursorBrush = SolidColor(InkNavy),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_focus_title_input")
                        )
                    }

                    SemanticIconPickerSection(
                        queryText = title,
                        selectedIcon = selectedIcon,
                        onSelectIcon = { selectedIcon = it },
                        accentColor = Color(selectedColor),
                        testTagPrefix = "manual_focus",
                        repository = iconRepository
                    )
                }

                // Duration picker
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Duration",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkNavy.copy(alpha = 0.78f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            SmallStepPill("-5m", "manual_focus_dur_minus_5") {
                                durationMins = (effectiveDuration - 5).coerceAtLeast(1)
                            }
                            SmallStepPill("-1m", "manual_focus_dur_minus_1") {
                                durationMins = (effectiveDuration - 1).coerceAtLeast(1)
                            }
                            ClickableDurationChip(
                                durationMins = effectiveDuration,
                                accentColor = Color(selectedColor),
                                labelPrefix = "",
                                testTag = "manual_focus_duration_button",
                                onClick = { showDurationPicker = true }
                            )
                            SmallStepPill("+1m", "manual_focus_dur_plus_1") {
                                durationMins = (effectiveDuration + 1).coerceAtMost(maxPossibleDuration)
                            }
                            SmallStepPill("+5m", "manual_focus_dur_plus_5") {
                                durationMins = (effectiveDuration + 5).coerceAtMost(maxPossibleDuration)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presetDurations.forEach { preset ->
                            val isSel = effectiveDuration == preset
                            Surface(
                                modifier = Modifier
                                    .testTag("manual_focus_dur_$preset")
                                    .clip(CircleShape)
                                    .clickable { durationMins = preset },
                                shape = CircleShape,
                                color = if (isSel) InkNavy else SurfaceContainer,
                                border = BorderStroke(1.dp, if (isSel) InkNavy else SoftBorderBlue)
                            ) {
                                Text(
                                    text = formatDurationShort(preset),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = if (isSel) OnInkNavy else InkNavy,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Accent color row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    colorChoices.forEachIndexed { idx, hex ->
                        val isSel = selectedColor == hex
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("manual_focus_color_$idx")
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isSel) 2.5.dp else 1.dp,
                                    color = if (isSel) InkNavy else InkNavy.copy(alpha = 0.45f),
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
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
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkNavy,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                    Spacer(modifier = Modifier.size(8.dp))
                    Surface(
                        modifier = Modifier
                            .testTag("manual_focus_start_button")
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = title.isNotBlank()) {
                                val trimmed = title.trim()
                                if (trimmed.isNotEmpty()) {
                                    onStartFocus(trimmed, effectiveDuration, selectedColor, selectedIcon)
                                }
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (title.isNotBlank()) InkNavy else InkNavy.copy(alpha = 0.35f)
                    ) {
                        Text(
                            text = "Start Focus",
                            style = MaterialTheme.typography.labelLarge,
                            color = OnInkNavy,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
        }
    }

    if (showGoalBagDialog) {
        GoalBagDialog(
            goalNodes = goalNodes,
            goalActivities = goalActivities,
            onCreateGoalActivity = onCreateGoalActivity,
            onUpdateGoalActivity = onUpdateGoalActivity,
            onScheduleGoalActivity = onScheduleGoalActivity,
            onPickForEditor = { chosen ->
                pickedOptionKey = null
                pickedGoalActivityTitle = chosen.title
                title = chosen.title
                selectedColor = chosen.fillHex
                selectedIcon = chosen.icon
                durationMins = chosen.defaultDurationMins.coerceIn(1, maxPossibleDuration)
                showGoalBagDialog = false
            },
            onDismiss = { showGoalBagDialog = false }
        )
    }

    if (showDurationPicker) {
        val minSchedulable = if (maxPossibleDuration < 5) 1 else 5
        DurationWheelPickerDialog(
            initialDurationMins = effectiveDuration,
            accentColor = Color(selectedColor),
            minDurationMins = minSchedulable,
            maxDurationMins = maxPossibleDuration,
            onConfirm = { chosenMins ->
                durationMins = chosenMins.coerceIn(1, maxPossibleDuration)
                showDurationPicker = false
            },
            onDismiss = { showDurationPicker = false }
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
    var autoSyncTime by remember { mutableStateOf(true) }
    var newStartMins by remember { mutableIntStateOf(currentLocalTimeMins24()) }
    var autoSyncDurationMins by remember { mutableIntStateOf(45) }
    var newEndMins by remember { mutableIntStateOf((newStartMins + 45).coerceIn(newStartMins + 1, 1440)) }
    var selectedColor by remember { mutableLongStateOf(0xFFE5BC63L) }
    var selectedIcon by remember { mutableStateOf(BlockIcon.BOOK) }
    var showDurationPicker by remember { mutableStateOf(false) }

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
                color = WarmCreamSurface,
                border = BorderStroke(1.dp, WarmCreamBorder)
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
            ClickableDurationChip(
                durationMins = (newEndMins - newStartMins).coerceAtLeast(1),
                accentColor = Color(selectedColor),
                labelPrefix = "Duration: ",
                testTag = "${testTagPrefix}_duration_button",
                onClick = { showDurationPicker = true }
            )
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
            syncWithCurrentTime = autoSyncTime,
            onAutoSyncTimeChanged = { nextStart ->
                newStartMins = nextStart
                newEndMins = (nextStart + autoSyncDurationMins).coerceIn(nextStart + 1, 1440)
            },
            onManualInteraction = { autoSyncTime = false },
            onTimeChanged = { nextStart ->
                autoSyncTime = false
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
            onManualInteraction = { autoSyncTime = false },
            onTimeChanged = { nextEnd ->
                autoSyncTime = false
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
                        color = OnInkNavy,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }

    if (showDurationPicker) {
        val maxSchedulable = (1440 - newStartMins).coerceIn(1, MAX_WHEEL_DURATION_MINS)
        val minSchedulable = if (maxSchedulable < 5) 1 else 5
        DurationWheelPickerDialog(
            initialDurationMins = (newEndMins - newStartMins).coerceAtLeast(1),
            accentColor = Color(selectedColor),
            minDurationMins = minSchedulable,
            maxDurationMins = maxSchedulable,
            onConfirm = { chosenMins ->
                autoSyncDurationMins = chosenMins
                newEndMins = (newStartMins + chosenMins).coerceIn(newStartMins + 1, 1440)
                showDurationPicker = false
            },
            onDismiss = { showDurationPicker = false }
        )
    }
}

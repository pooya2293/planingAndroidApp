package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalNode
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.data.model.formatDurationShort
import com.example.data.model.minsToHHMM
import com.example.icons.IconSearchRepository
import com.example.ui.components.ActivityColorPalette
import com.example.ui.components.ClickableDurationChip
import com.example.ui.components.DeleteActivityConfirmDialog
import com.example.ui.components.DurationWheelPickerDialog
import com.example.ui.components.GoalBagDialog
import com.example.ui.components.MAX_WHEEL_DURATION_MINS
import com.example.ui.components.SemanticIconPickerSection
import com.example.ui.components.SharedIconSearchProvider
import com.example.ui.components.SketchBlockIconView
import com.example.ui.components.TimeWheelPickerCard
import com.example.ui.components.cleanActivityTitleForEdit
import com.example.ui.components.currentLocalTimeMins24
import com.example.ui.components.formatTime12Label
import com.example.ui.components.parseDurationMinutesFallback
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.WarmCreamSurface
import com.example.ui.theme.WarmCreamBorder
import com.example.ui.viewmodel.ActivityEditorMode

@Composable
fun ActivityEditorScreen(
    mode: ActivityEditorMode,
    linkedBlocks: List<ScheduleBlock> = emptyList(),
    goalNodes: List<GoalNode> = emptyList(),
    goalActivities: List<GoalActivity> = emptyList(),
    iconRepository: IconSearchRepository = SharedIconSearchProvider.repository,
    onSaveNewActivity: (title: String, startTime: String, endTime: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onUpdateActivity: (activity: UpcomingActivity, newTitle: String, startTime: String, endTime: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onDeleteActivity: (UpcomingActivity) -> Unit = {},
    onSaveNewActivityWithGoal: ((title: String, startTime: String, endTime: String, fillHex: Long, icon: BlockIcon, goalId: String?) -> Unit)? = null,
    onUpdateActivityWithGoal: ((activity: UpcomingActivity, newTitle: String, startTime: String, endTime: String, fillHex: Long, icon: BlockIcon, goalId: String?) -> Unit)? = null,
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
    onScheduleGoalActivity: ((
        activity: GoalActivity,
        startTime: String,
        endTime: String,
        overrideTitle: String?,
        overrideFillHex: Long?,
        overrideIcon: BlockIcon?
    ) -> Unit)? = null,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val editingActivity = (mode as? ActivityEditorMode.Edit)?.activity
    val isEditMode = editingActivity != null
    val sessionKey = editingActivity?.id ?: "create_new"

    val initialTitle = remember(sessionKey) {
        if (editingActivity != null) cleanActivityTitleForEdit(editingActivity.title) else ""
    }
    val initialStartMins = remember(sessionKey, linkedBlocks) {
        if (editingActivity != null) {
            (linkedBlocks.firstOrNull()?.startMins ?: (9 * 60)).coerceIn(0, 1439)
        } else {
            currentLocalTimeMins24()
        }
    }
    val initialEndMins = remember(sessionKey, linkedBlocks, initialStartMins) {
        val rawEnd = if (editingActivity != null) {
            linkedBlocks.lastOrNull()?.endMins
                ?: (initialStartMins + parseDurationMinutesFallback(editingActivity.durationLabel))
        } else {
            initialStartMins + 45
        }
        rawEnd.coerceIn(initialStartMins + 1, 1440)
    }
    val initialColor = remember(sessionKey) {
        editingActivity?.fillHex ?: 0xFFE5BC63L
    }
    val initialIconKey = remember(sessionKey) {
        (editingActivity?.icon ?: BlockIcon.BOOK).key
    }

    var title by rememberSaveable(sessionKey) { mutableStateOf(initialTitle) }
    var startMins by rememberSaveable(sessionKey) { mutableIntStateOf(initialStartMins) }
    var endMins by rememberSaveable(sessionKey) { mutableIntStateOf(initialEndMins) }
    var autoSyncTime by rememberSaveable(sessionKey) { mutableStateOf(!isEditMode) }
    var autoSyncDurationMins by rememberSaveable(sessionKey) { mutableIntStateOf(45) }
    var selectedColor by rememberSaveable(sessionKey) { mutableLongStateOf(initialColor) }
    var selectedIconKey by rememberSaveable(sessionKey) { mutableStateOf(initialIconKey) }
    val selectedIcon = remember(selectedIconKey) { BlockIcon.fromKey(selectedIconKey) }

    val initialGoalId = remember(sessionKey, goalNodes) {
        editingActivity?.goalId?.takeIf { id -> goalNodes.any { it.id == id } }
    }
    var selectedGoalId by rememberSaveable(sessionKey) { mutableStateOf(initialGoalId) }
    val selectedGoalNode = remember(selectedGoalId, goalNodes) {
        selectedGoalId?.let { id -> goalNodes.firstOrNull { it.id == id } }
    }
    var goalPickerExpanded by remember { mutableStateOf(false) }

    var pickedGoalActivity by remember(sessionKey) { mutableStateOf<GoalActivity?>(null) }
    var showGoalBagDialog by remember { mutableStateOf(false) }
    var showDurationPicker by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var showTitleError by remember(sessionKey) { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()

    val hasUnsavedChanges = remember(
        title,
        startMins,
        endMins,
        autoSyncTime,
        isEditMode,
        selectedColor,
        selectedIconKey,
        selectedGoalId,
        pickedGoalActivity,
        initialTitle,
        initialStartMins,
        initialEndMins,
        initialColor,
        initialIconKey,
        initialGoalId
    ) {
        val timeChangedByUser = if (!isEditMode && autoSyncTime) {
            false
        } else {
            startMins != initialStartMins || endMins != initialEndMins
        }
        title.trim() != initialTitle.trim() ||
            timeChangedByUser ||
            selectedColor != initialColor ||
            selectedIconKey != initialIconKey ||
            selectedGoalId != initialGoalId ||
            pickedGoalActivity != null
    }

    fun handleAttemptBack() {
        focusManager.clearFocus()
        if (hasUnsavedChanges) {
            showDiscardDialog = true
        } else {
            onNavigateBack()
        }
    }

    fun handleSave() {
        focusManager.clearFocus()
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            showTitleError = true
            return
        }
        if (endMins <= startMins) {
            return
        }
        val startStr = minsToHHMM(startMins)
        val endStr = minsToHHMM(endMins)
        val validGoalId = selectedGoalNode?.id
        if (editingActivity != null) {
            if (onUpdateActivityWithGoal != null) {
                onUpdateActivityWithGoal(editingActivity, trimmedTitle, startStr, endStr, selectedColor, selectedIcon, validGoalId)
            } else {
                onUpdateActivity(editingActivity, trimmedTitle, startStr, endStr, selectedColor, selectedIcon)
            }
        } else {
            val goalAct = pickedGoalActivity
            if (goalAct != null && validGoalId == goalAct.goalId && onScheduleGoalActivity != null) {
                onScheduleGoalActivity(goalAct, startStr, endStr, trimmedTitle, selectedColor, selectedIcon)
            } else if (onSaveNewActivityWithGoal != null) {
                onSaveNewActivityWithGoal(trimmedTitle, startStr, endStr, selectedColor, selectedIcon, validGoalId)
            } else {
                onSaveNewActivity(trimmedTitle, startStr, endStr, selectedColor, selectedIcon)
            }
        }
    }

    BackHandler(enabled = !showDiscardDialog && !showDeleteConfirmDialog && !showGoalBagDialog && !showDurationPicker) {
        handleAttemptBack()
    }

    val colorChoices = remember(selectedColor) {
        if (ActivityColorPalette.contains(selectedColor)) ActivityColorPalette
        else listOf(selectedColor) + ActivityColorPalette
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("activity_editor_screen")
    ) {
        // Dedicated Page Header
        Surface(
            color = CardWhite.copy(alpha = 0.92f),
            shadowElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = ::handleAttemptBack,
                        modifier = Modifier.testTag("activity_editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.activity_editor_cd_back),
                            tint = InkNavy
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                if (isEditMode) R.string.activity_editor_edit_title
                                else R.string.activity_editor_create_title
                            ),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                if (isEditMode) R.string.activity_editor_edit_subtitle
                                else R.string.activity_editor_create_subtitle
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (editingActivity != null) {
                        IconButton(
                            onClick = { showDeleteConfirmDialog = true },
                            modifier = Modifier.testTag("activity_editor_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.activity_editor_cd_delete),
                                tint = MatteTerracotta
                            )
                        }
                    }
                }
                HorizontalDivider(color = SoftBorderBlue)
            }
        }

        // Spacious Scrollable Configuration Body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .verticalScroll(scrollState)
                    .testTag("activity_editor_scroll_body")
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Live Activity Preview Header Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CardWhite,
                    border = BorderStroke(1.2.dp, Color(selectedColor).copy(alpha = 0.72f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("activity_editor_preview_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(selectedColor).copy(alpha = 0.12f))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color(selectedColor).copy(alpha = 0.30f))
                                .border(1.5.dp, InkNavy.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            SketchBlockIconView(
                                icon = selectedIcon,
                                size = 26.dp,
                                tint = InkNavy
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = title.trim().ifEmpty {
                                    stringResource(R.string.activity_editor_preview_placeholder)
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (title.trim().isEmpty()) InkMuted else InkNavy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = InkMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${formatTime12Label(startMins)} – ${formatTime12Label(endMins)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = InkMuted
                                )
                            }
                        }

                        ClickableDurationChip(
                            durationMins = (endMins - startMins).coerceAtLeast(1),
                            accentColor = Color(selectedColor),
                            labelPrefix = "",
                            testTag = "activity_editor_duration_badge",
                            onClick = {
                                focusManager.clearFocus()
                                showDurationPicker = true
                            }
                        )
                    }
                }

                // Goal Bag Quick-Pick Option (Create Mode)
                if (!isEditMode && onScheduleGoalActivity != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("activity_editor_goal_bag_button")
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showGoalBagDialog = true },
                        shape = RoundedCornerShape(18.dp),
                        color = WarmCreamSurface,
                        border = BorderStroke(1.dp, WarmCreamBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(CardWhite.copy(alpha = 0.78f))
                                    .border(1.dp, WarmCreamBorder, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Inventory2,
                                    contentDescription = null,
                                    tint = InkNavy,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (pickedGoalActivity != null) {
                                        "Goal Bag • ${pickedGoalActivity?.title}"
                                    } else {
                                        stringResource(R.string.activity_editor_goal_bag_title)
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.activity_editor_goal_bag_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (pickedGoalActivity != null) {
                                IconButton(
                                    onClick = {
                                        val prevGoalId = pickedGoalActivity?.goalId
                                        pickedGoalActivity = null
                                        if (selectedGoalId == prevGoalId) {
                                            selectedGoalId = null
                                        }
                                    },
                                    modifier = Modifier.testTag("activity_editor_clear_goal_bag_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear selected goal activity",
                                        tint = InkNavy
                                    )
                                }
                            }
                        }
                    }
                }

                // Activity Name Input Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.activity_editor_name_label),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy
                        )

                        OutlinedTextField(
                            value = title,
                            onValueChange = { next ->
                                title = next
                                if (showTitleError && next.isNotBlank()) {
                                    showTitleError = false
                                }
                            },
                            singleLine = true,
                            isError = showTitleError,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.activity_editor_name_placeholder),
                                    color = InkMuted
                                )
                            },
                            trailingIcon = if (title.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = { title = "" },
                                        modifier = Modifier.testTag("activity_editor_clear_title_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.activity_editor_cd_clear_title),
                                            tint = InkMuted
                                        )
                                    }
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = InkNavy,
                                unfocusedBorderColor = SoftBorderBlue,
                                focusedContainerColor = SurfaceLow,
                                unfocusedContainerColor = SurfaceLow,
                                cursorColor = InkNavy,
                                focusedTextColor = InkNavy,
                                unfocusedTextColor = InkNavy
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("activity_editor_title_input")
                        )

                        if (showTitleError) {
                            Text(
                                text = stringResource(R.string.activity_editor_name_error),
                                style = MaterialTheme.typography.labelMedium,
                                color = MatteTerracotta,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .testTag("activity_editor_title_error")
                            )
                        }

                        HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.7f))

                        // Complete Icon Selection Section including "More" online browser
                        SemanticIconPickerSection(
                            queryText = title,
                            selectedIcon = selectedIcon,
                            onSelectIcon = { selectedIconKey = it.key },
                            accentColor = Color(selectedColor),
                            testTagPrefix = "activity_editor_icon",
                            repository = iconRepository,
                            isEditMode = isEditMode
                        )
                    }
                }

                // Schedule Time Selection Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.activity_editor_schedule_section),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = InkNavy
                            )
                            ClickableDurationChip(
                                durationMins = (endMins - startMins).coerceAtLeast(1),
                                accentColor = Color(selectedColor),
                                labelPrefix = "Duration: ",
                                testTag = "activity_editor_schedule_duration_button",
                                onClick = {
                                    focusManager.clearFocus()
                                    showDurationPicker = true
                                }
                            )
                        }

                        TimeWheelPickerCard(
                            label = "Start",
                            totalMins24 = startMins,
                            accentColor = Color(selectedColor),
                            testTagPrefix = "activity_editor_start",
                            isEndTime = false,
                            minValidMins24 = 0,
                            maxValidMins24 = 1439,
                            compact = false,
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
                            testTagPrefix = "activity_editor_end",
                            isEndTime = true,
                            minValidMins24 = startMins + 1,
                            maxValidMins24 = 1440,
                            compact = false,
                            onManualInteraction = { autoSyncTime = false },
                            onTimeChanged = { nextEnd ->
                                autoSyncTime = false
                                endMins = nextEnd.coerceIn(startMins + 1, 1440)
                            }
                        )
                    }
                }

                // Optional Goal Assignment Card (Hierarchical Goal Tree Picker)
                val goalTreeOptions = remember(goalNodes) { flattenGoalTree(goalNodes) }
                val chevronRotation by animateFloatAsState(
                    targetValue = if (goalPickerExpanded) 180f else 0f,
                    label = "goal_picker_chevron"
                )
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("activity_editor_goal_card")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("activity_editor_goal_field")
                                .clickable {
                                    focusManager.clearFocus()
                                    goalPickerExpanded = !goalPickerExpanded
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (selectedGoalNode != null) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(selectedGoalNode.fillHex).copy(alpha = 0.24f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    SketchBlockIconView(
                                        icon = selectedGoalNode.icon,
                                        size = 18.dp,
                                        tint = InkNavy
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(SurfaceLow),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Flag,
                                        contentDescription = null,
                                        tint = InkMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.activity_editor_goal_section),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = InkNavy
                                    )
                                    Text(
                                        text = stringResource(R.string.activity_editor_goal_optional),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkMuted
                                    )
                                }
                                Text(
                                    text = selectedGoalNode?.title
                                        ?: stringResource(R.string.activity_editor_goal_none),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selectedGoalNode != null) InkNavy else InkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (selectedGoalNode != null) {
                                IconButton(
                                    onClick = { selectedGoalId = null },
                                    modifier = Modifier.testTag("activity_editor_goal_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.activity_editor_goal_clear_cd),
                                        tint = InkMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = InkMuted,
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(chevronRotation)
                            )
                        }

                        AnimatedVisibility(
                            visible = goalPickerExpanded,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                HorizontalDivider(
                                    color = SoftBorderBlue.copy(alpha = 0.7f),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                )

                                // "No goal assigned" option
                                val isNoneSelected = selectedGoalNode == null
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("activity_editor_goal_option_none")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isNoneSelected) SurfaceContainer else Color.Transparent)
                                        .clickable {
                                            selectedGoalId = null
                                            goalPickerExpanded = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(SurfaceLow),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = null,
                                            tint = InkMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.activity_editor_goal_none),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isNoneSelected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (isNoneSelected) InkNavy else InkMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isNoneSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = InkNavy,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                if (goalTreeOptions.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.activity_editor_goal_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                } else {
                                    goalTreeOptions.forEach { option ->
                                        val node = option.node
                                        val isSelected = selectedGoalNode?.id == node.id
                                        val indentDp = (option.depth.coerceAtMost(4) * 18).dp
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("activity_editor_goal_option_${node.id}")
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(if (isSelected) SurfaceContainer else Color.Transparent)
                                                .clickable {
                                                    selectedGoalId = node.id
                                                    goalPickerExpanded = false
                                                }
                                                .padding(
                                                    start = 12.dp + indentDp,
                                                    end = 12.dp,
                                                    top = 8.dp,
                                                    bottom = 8.dp
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(node.fillHex).copy(alpha = 0.24f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                SketchBlockIconView(
                                                    icon = node.icon,
                                                    size = 15.dp,
                                                    tint = InkNavy
                                                )
                                            }
                                            Text(
                                                text = node.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = if (option.depth == 0 || isSelected) {
                                                        FontWeight.SemiBold
                                                    } else {
                                                        FontWeight.Normal
                                                    }
                                                ),
                                                color = InkNavy,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = InkNavy,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Accent Color Selection Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("activity_editor_color_section")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.activity_editor_color_section),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy
                        )

                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            colorChoices.forEachIndexed { idx, hex ->
                                val isSel = selectedColor == hex
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("activity_editor_color_$idx")
                                        .clip(CircleShape)
                                        .semantics {
                                            selected = isSel
                                            contentDescription = "Select activity color ${idx + 1}"
                                        }
                                        .clickable { selectedColor = hex },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (isSel) 38.dp else 34.dp)
                                            .clip(CircleShape)
                                            .background(Color(hex))
                                            .border(
                                                width = if (isSel) 2.5.dp else 1.2.dp,
                                                color = if (isSel) InkNavy else InkNavy.copy(alpha = 0.42f),
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSel) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = InkNavy,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        // Bottom Sticky Action Bar
        Surface(
            color = CardWhite,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                HorizontalDivider(color = SoftBorderBlue)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = ::handleAttemptBack,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, SoftBorderBlue),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = SurfaceLow,
                                contentColor = InkNavy
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("activity_editor_cancel_button")
                        ) {
                            Text(
                                text = stringResource(R.string.activity_editor_cancel_cta),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }

                        Button(
                            onClick = ::handleSave,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = InkNavy,
                                contentColor = OnInkNavy
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("activity_editor_save_button")
                        ) {
                            Text(
                                text = stringResource(
                                    if (isEditMode) R.string.activity_editor_save_cta
                                    else R.string.activity_editor_create_cta
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showGoalBagDialog && onScheduleGoalActivity != null) {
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
                selectedGoalId = chosen.goalId.takeIf { id -> goalNodes.any { it.id == id } }
                title = chosen.title
                selectedColor = chosen.fillHex
                selectedIconKey = chosen.icon.key
                autoSyncDurationMins = chosen.defaultDurationMins.coerceIn(1, MAX_WHEEL_DURATION_MINS)
                endMins = (startMins + autoSyncDurationMins).coerceIn(startMins + 1, 1440)
                showTitleError = false
                showGoalBagDialog = false
            },
            onDismiss = { showGoalBagDialog = false }
        )
    }

    if (showDurationPicker) {
        val currentDuration = (endMins - startMins).coerceAtLeast(1)
        val maxSchedulable = (1440 - startMins).coerceIn(1, MAX_WHEEL_DURATION_MINS)
        val minSchedulable = if (maxSchedulable < 5) 1 else 5
        DurationWheelPickerDialog(
            initialDurationMins = currentDuration,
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

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = CardWhite,
            title = {
                Text(
                    text = stringResource(R.string.activity_editor_discard_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkNavy
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.activity_editor_discard_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onNavigateBack()
                    },
                    modifier = Modifier.testTag("activity_editor_confirm_discard_button")
                ) {
                    Text(
                        text = stringResource(R.string.activity_editor_discard_confirm),
                        color = MatteTerracotta,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDiscardDialog = false },
                    modifier = Modifier.testTag("activity_editor_keep_editing_button")
                ) {
                    Text(
                        text = stringResource(R.string.activity_editor_discard_keep),
                        color = InkNavy,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            modifier = Modifier.testTag("activity_editor_discard_dialog")
        )
    }

    if (showDeleteConfirmDialog && editingActivity != null) {
        DeleteActivityConfirmDialog(
            activity = editingActivity,
            onConfirm = {
                showDeleteConfirmDialog = false
                onDeleteActivity(editingActivity)
            },
            onDismiss = { showDeleteConfirmDialog = false }
        )
    }
}

internal data class GoalTreeOption(
    val node: GoalNode,
    val depth: Int
)

/**
 * Flattens the user's Goal Tree into DFS parent-before-children display order
 * while safely handling orphaned nodes whose parent no longer exists.
 */
internal fun flattenGoalTree(goalNodes: List<GoalNode>): List<GoalTreeOption> {
    if (goalNodes.isEmpty()) return emptyList()
    val ids = goalNodes.map { it.id }.toSet()
    val childrenByParent = goalNodes.groupBy { node ->
        val pid = node.parentGoalId
        if (pid != null && pid in ids) pid else null
    }
    val visited = mutableSetOf<String>()
    val result = mutableListOf<GoalTreeOption>()

    fun visit(node: GoalNode, depth: Int) {
        if (!visited.add(node.id)) return
        result += GoalTreeOption(node = node, depth = depth)
        childrenByParent[node.id]
            .orEmpty()
            .sortedWith(compareBy<GoalNode>({ it.sortOrder }, { it.title.lowercase() }))
            .forEach { child -> visit(child, depth + 1) }
    }

    childrenByParent[null]
        .orEmpty()
        .sortedWith(compareBy<GoalNode>({ it.sortOrder }, { it.title.lowercase() }))
        .forEach { root -> visit(root, 0) }

    // Safety fallback for any cyclic/unreachable entries
    goalNodes
        .filter { it.id !in visited }
        .sortedWith(compareBy<GoalNode>({ it.level }, { it.sortOrder }, { it.title.lowercase() }))
        .forEach { orphan -> visit(orphan, (orphan.level - 1).coerceAtLeast(0)) }

    return result
}

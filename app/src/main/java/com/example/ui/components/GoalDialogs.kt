package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TrackChanges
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.example.data.repository.WellnessRepository
import com.example.icons.IconSearchRepository
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.WarmCreamSurface
import com.example.ui.theme.WarmCreamBorder

/**
 * Mandatory chooser dialog shown whenever the user clicks a goal's (+) button.
 * Always asks "What would you like to add?" with Add Goal & Add Activity options.
 */
@Composable
fun AddGoalOrActivityChooserDialog(
    parentGoal: GoalNode,
    existingChildCount: Int,
    onChooseAddGoal: () -> Unit,
    onChooseAddActivity: () -> Unit,
    onDismiss: () -> Unit
) {
    val canAddChildGoal = parentGoal.level < WellnessRepository.MAX_GOAL_HIERARCHY_LEVEL &&
        existingChildCount < WellnessRepository.MAX_SUBGOALS_PER_PARENT
    var limitNotice by remember(parentGoal.id, existingChildCount) { mutableStateOf<String?>(null) }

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
                    .widthIn(max = 390.dp)
                    .testTag("add_goal_or_activity_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "What would you like to add?",
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkNavy
                    )
                    Text(
                        text = "Under \"${parentGoal.title}\" (Level ${parentGoal.level})",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )

                    if (limitNotice != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MatteTerracotta.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MatteTerracotta.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("goal_limit_notice")
                        ) {
                            Text(
                                text = limitNotice!!,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MatteTerracotta,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // Choice 1: Add Goal
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chooser_add_goal")
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                if (canAddChildGoal) {
                                    onChooseAddGoal()
                                } else {
                                    limitNotice = if (parentGoal.level >= WellnessRepository.MAX_GOAL_HIERARCHY_LEVEL) {
                                        "Maximum hierarchy depth (${WellnessRepository.MAX_GOAL_HIERARCHY_LEVEL} levels) reached. You can still attach activities to this goal."
                                    } else {
                                        "Maximum of ${WellnessRepository.MAX_SUBGOALS_PER_PARENT} child goals reached for \"${parentGoal.title}\"."
                                    }
                                }
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = if (canAddChildGoal) SurfaceLow else SurfaceLow.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, SoftBorderBlue)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(parentGoal.fillHex).copy(alpha = 0.25f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountTree,
                                    contentDescription = "Add Goal",
                                    tint = InkNavy,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Add Goal",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (canAddChildGoal) InkNavy else InkMuted
                                )
                                val subText = when {
                                    parentGoal.level >= WellnessRepository.MAX_GOAL_HIERARCHY_LEVEL ->
                                        "Limit: maximum 3 hierarchy levels reached"
                                    existingChildCount >= WellnessRepository.MAX_SUBGOALS_PER_PARENT ->
                                        "Limit: ${WellnessRepository.MAX_SUBGOALS_PER_PARENT} of ${WellnessRepository.MAX_SUBGOALS_PER_PARENT} child goals reached"
                                    else -> "Create a sub-goal (${existingChildCount}/${WellnessRepository.MAX_SUBGOALS_PER_PARENT} used)"
                                }
                                Text(
                                    text = subText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }
                    }

                    // Choice 2: Add Activity
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chooser_add_activity")
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onChooseAddActivity),
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceLow,
                        border = BorderStroke(1.dp, SoftBorderBlue)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(WarmCreamSurface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Add Activity",
                                    tint = InkNavy,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Add Activity",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy
                                )
                                Text(
                                    text = "Attach an actionable task to this goal",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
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
                            color = SurfaceLow,
                            border = BorderStroke(1.dp, SoftBorderBlue)
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                color = InkNavy,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GoalEditorDialog(
    headerTitle: String,
    subtitle: String? = null,
    initialTitle: String = "",
    initialColor: Long = 0xFF8ABCE2L,
    initialIcon: BlockIcon = BlockIcon.BOOK,
    saveButtonText: String = "Save",
    onSave: (title: String, fillHex: Long, icon: BlockIcon) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    iconRepository: IconSearchRepository = SharedIconSearchProvider.repository
) {
    var title by remember(headerTitle, initialTitle) { mutableStateOf(initialTitle) }
    var selectedColor by remember(headerTitle, initialColor) { mutableLongStateOf(initialColor) }
    var selectedIcon by remember(headerTitle, initialIcon) { mutableStateOf(initialIcon) }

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
                    .widthIn(max = 410.dp)
                    .heightIn(max = 600.dp)
                    .testTag("goal_editor_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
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
                                .background(Color(selectedColor).copy(alpha = 0.25f))
                                .border(1.dp, SoftBorderBlue, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            SketchBlockIconView(icon = selectedIcon, size = 20.dp, tint = Color(selectedColor))
                        }
                        Column {
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                color = InkNavy
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Goal Name",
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
                                    text = "e.g., Learn English",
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
                                    .testTag("goal_title_input")
                            )
                        }

                        SemanticIconPickerSection(
                            queryText = title,
                            selectedIcon = selectedIcon,
                            onSelectIcon = { selectedIcon = it },
                            accentColor = Color(selectedColor),
                            testTagPrefix = "goal_editor",
                            repository = iconRepository
                        )
                    }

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
                            ActivityColorPalette.forEachIndexed { idx, hex ->
                                val isSel = selectedColor == hex
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .testTag("goal_color_$idx")
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(
                                            width = if (isSel) 2.5.dp else 1.dp,
                                            color = if (isSel) InkNavy else InkNavy.copy(alpha = 0.4f),
                                            shape = CircleShape
                                        )
                                        .clickable { selectedColor = hex }
                                )
                            }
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
                                    .testTag("goal_editor_delete_button")
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onDelete),
                                shape = RoundedCornerShape(12.dp),
                                color = MatteTerracotta
                            ) {
                                Text(
                                    text = "Delete",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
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
                                    .testTag("goal_editor_save_button")
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = title.isNotBlank()) {
                                        if (title.isNotBlank()) {
                                            onSave(title.trim(), selectedColor, selectedIcon)
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (title.isNotBlank()) InkNavy else InkNavy.copy(alpha = 0.35f)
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
}

@Composable
fun GoalActivityEditorDialog(
    goalTitle: String,
    initialActivity: GoalActivity? = null,
    defaultAccentColor: Long = 0xFFE5BC63L,
    onSave: (title: String, description: String, status: GoalActivityStatus, fillHex: Long, icon: BlockIcon, defaultDurationMins: Int) -> Unit,
    onArchive: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    iconRepository: IconSearchRepository = SharedIconSearchProvider.repository
) {
    var title by remember(initialActivity?.id) { mutableStateOf(initialActivity?.title.orEmpty()) }
    var description by remember(initialActivity?.id) { mutableStateOf(initialActivity?.description.orEmpty()) }
    var status by remember(initialActivity?.id) { mutableStateOf(initialActivity?.status ?: GoalActivityStatus.ACTIVE) }
    var selectedColor by remember(initialActivity?.id) {
        mutableLongStateOf(initialActivity?.fillHex ?: defaultAccentColor)
    }
    var selectedIcon by remember(initialActivity?.id) {
        mutableStateOf(initialActivity?.icon ?: BlockIcon.BOOK)
    }
    var durationMins by remember(initialActivity?.id) {
        mutableIntStateOf(initialActivity?.defaultDurationMins ?: 20)
    }
    var showDurationPicker by remember(initialActivity?.id) { mutableStateOf(false) }
    val presetDurations = remember { listOf(10, 15, 20, 30, 45, 60) }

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
                    .heightIn(max = 620.dp)
                    .testTag("goal_activity_editor_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(WarmCreamSurface)
                                .border(1.dp, WarmCreamBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            SketchBlockIconView(icon = selectedIcon, size = 20.dp, tint = InkNavy)
                        }
                        Column {
                            Text(
                                text = if (initialActivity == null) "Add Activity" else "Edit Activity",
                                style = MaterialTheme.typography.headlineSmall,
                                color = InkNavy
                            )
                            Text(
                                text = "Goal: $goalTitle",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {

                    // Title
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Activity Title",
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
                                    text = "e.g., Anki 20m",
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
                                    .testTag("goal_activity_title_input")
                            )
                        }
                    }

                    // Description
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Description (optional)",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkMuted
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceLow)
                                .border(1.dp, SoftBorderBlue, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            if (description.isEmpty()) {
                                Text(
                                    text = "Notes, checklist, or focus cue...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkMuted
                                )
                            }
                            BasicTextField(
                                value = description,
                                onValueChange = { description = it },
                                maxLines = 3,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkNavy),
                                cursorBrush = SolidColor(InkNavy),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("goal_activity_desc_input")
                            )
                        }
                    }

                    // Status selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Status",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkNavy.copy(alpha = 0.78f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GoalActivityStatus.entries.forEach { st ->
                                val selected = status == st
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("goal_activity_status_${st.name}")
                                        .clip(CircleShape)
                                        .clickable { status = st },
                                    shape = CircleShape,
                                    color = if (selected) InkNavy else SurfaceLow,
                                    border = BorderStroke(1.dp, if (selected) InkNavy else SoftBorderBlue)
                                ) {
                                    Text(
                                        text = st.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (selected) OnInkNavy else InkNavy,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Default duration selector (clickable wheel picker + quick presets)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Suggested Duration",
                                style = MaterialTheme.typography.labelMedium,
                                color = InkNavy.copy(alpha = 0.78f)
                            )
                            ClickableDurationChip(
                                durationMins = durationMins,
                                accentColor = Color(selectedColor),
                                labelPrefix = "",
                                testTag = "goal_activity_duration_button",
                                onClick = { showDurationPicker = true }
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            presetDurations.forEach { mins ->
                                val isSel = durationMins == mins
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { durationMins = mins },
                                    shape = CircleShape,
                                    color = if (isSel) InkNavy else SurfaceContainer,
                                    border = BorderStroke(1.dp, if (isSel) InkNavy else SoftBorderBlue)
                                ) {
                                    Text(
                                        text = formatDurationShort(mins),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSel) OnInkNavy else InkNavy,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    SemanticIconPickerSection(
                        queryText = title,
                        selectedIcon = selectedIcon,
                        onSelectIcon = { selectedIcon = it },
                        accentColor = Color(selectedColor),
                        testTagPrefix = "goal_activity",
                        repository = iconRepository
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ActivityColorPalette.forEach { hex ->
                            val isSel = selectedColor == hex
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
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
                    }

                    HorizontalDivider(color = SoftBorderBlue)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (onArchive != null) Arrangement.SpaceBetween else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onArchive != null) {
                            Surface(
                                modifier = Modifier
                                    .testTag("goal_activity_archive_button")
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onArchive),
                                shape = RoundedCornerShape(12.dp),
                                color = MatteTerracotta
                            ) {
                                Text(
                                    text = "Delete",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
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
                                    .testTag("goal_activity_save_button")
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = title.isNotBlank()) {
                                        if (title.isNotBlank()) {
                                            onSave(
                                                title.trim(),
                                                description.trim(),
                                                status,
                                                selectedColor,
                                                selectedIcon,
                                                durationMins
                                            )
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (title.isNotBlank()) InkNavy else InkNavy.copy(alpha = 0.35f)
                            ) {
                                Text(
                                    text = if (initialActivity == null) "Add Activity" else "Save",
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
        DurationWheelPickerDialog(
            initialDurationMins = durationMins,
            accentColor = Color(selectedColor),
            minDurationMins = 5,
            maxDurationMins = MAX_WHEEL_DURATION_MINS,
            onConfirm = { chosenMins ->
                durationMins = chosenMins
                showDurationPicker = false
            },
            onDismiss = { showDurationPicker = false }
        )
    }
}

@Composable
fun GoalDetailSheetDialog(
    goal: GoalNode,
    childGoals: List<GoalNode>,
    activities: List<GoalActivity>,
    onClickAddPlus: () -> Unit,
    onEditGoal: () -> Unit,
    onDeleteGoal: () -> Unit,
    onSelectChildGoal: (GoalNode) -> Unit,
    onEditActivity: (GoalActivity) -> Unit,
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
                    .widthIn(max = 420.dp)
                    .heightIn(max = 580.dp)
                    .testTag("goal_detail_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(goal.fillHex).copy(alpha = 0.22f))
                                    .border(1.dp, SoftBorderBlue, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                SketchBlockIconView(icon = goal.icon, size = 22.dp, tint = Color(goal.fillHex))
                            }
                            Column {
                                Text(
                                    text = goal.title,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Level ${goal.level} Goal • ${childGoals.size}/${WellnessRepository.MAX_SUBGOALS_PER_PARENT} sub-goals • ${activities.size} activities",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("goal_detail_edit_button")
                                    .clip(CircleShape)
                                    .clickable(onClick = onEditGoal),
                                shape = CircleShape,
                                color = SurfaceLow,
                                border = BorderStroke(1.dp, SoftBorderBlue)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit goal", tint = InkNavy, modifier = Modifier.size(16.dp))
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("goal_detail_add_button")
                                    .clip(CircleShape)
                                    .clickable(onClick = onClickAddPlus),
                                shape = CircleShape,
                                color = InkNavy
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Add to goal", tint = OnInkNavy, modifier = Modifier.size(18.dp))
                                }
                            }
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
                    // Sub-goals section
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Sub-goals (${childGoals.size}/${WellnessRepository.MAX_SUBGOALS_PER_PARENT})",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy
                        )
                        if (childGoals.isEmpty()) {
                            Text(
                                text = if (goal.level >= WellnessRepository.MAX_GOAL_HIERARCHY_LEVEL) {
                                    "Level 3 is the deepest goal level."
                                } else {
                                    "No sub-goals yet. Tap + to add a sub-goal or activity."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                childGoals.forEach { child ->
                                    Surface(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { onSelectChildGoal(child) },
                                        shape = CircleShape,
                                        color = SurfaceLow,
                                        border = BorderStroke(1.dp, SoftBorderBlue)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            SketchBlockIconView(icon = child.icon, size = 14.dp, tint = Color(child.fillHex))
                                            Text(
                                                text = child.title,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = InkNavy
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Activities attached directly to this goal
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Attached Activities (${activities.size})",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy
                        )
                        if (activities.isEmpty()) {
                            Text(
                                text = "No activities attached yet. Tap + and choose \"Add Activity\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        } else {
                            activities.forEach { act ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("goal_detail_activity_${act.id}")
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onEditActivity(act) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = WarmCreamSurface,
                                    border = BorderStroke(1.dp, WarmCreamBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        SketchBlockIconView(icon = act.icon, size = 18.dp, tint = InkNavy)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = act.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = InkNavy,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val meta = buildString {
                                                append(act.status.label)
                                                append(" • ")
                                                append(formatDurationShort(act.defaultDurationMins))
                                                if (act.description.isNotBlank()) {
                                                    append(" • ")
                                                    append(act.description)
                                                }
                                            }
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = InkMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = if (act.status == GoalActivityStatus.COMPLETED) Icons.Rounded.CheckCircle else Icons.Rounded.Edit,
                                            contentDescription = "Edit ${act.title}",
                                            tint = if (act.status == GoalActivityStatus.COMPLETED) OnlineGreen else InkMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }

                    HorizontalDivider(color = SoftBorderBlue)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .testTag("goal_detail_delete_button")
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onDeleteGoal),
                            shape = RoundedCornerShape(12.dp),
                            color = MatteTerracotta.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MatteTerracotta.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MatteTerracotta, modifier = Modifier.size(16.dp))
                                Text("Delete Goal", style = MaterialTheme.typography.labelLarge, color = MatteTerracotta)
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onDismiss),
                            shape = RoundedCornerShape(12.dp),
                            color = InkNavy
                        ) {
                            Text(
                                text = "Done",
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

@Composable
fun DeleteGoalConfirmDialog(
    goal: GoalNode,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.TrackChanges, contentDescription = null, tint = MatteTerracotta)
                    Text(
                        text = "Delete Goal?",
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkNavy
                    )
                }
                Text(
                    text = "Remove \"${goal.title}\" and its sub-goals? Any activities already placed on your schedule will remain safely scheduled.",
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
                            .testTag("confirm_delete_goal_button")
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

package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.calendar.JalaliCalendar
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalItem
import com.example.data.model.QuickLogKind
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.ui.components.ActiveMetricDialog
import com.example.ui.components.CloudSyncBannerButton
import com.example.ui.components.GoalsCard
import com.example.ui.components.HabitMetricPillsRow
import com.example.ui.components.HeroCoinClockSection
import com.example.ui.components.ManualFocusDialog
import com.example.ui.components.NumericMetricEditDialog
import com.example.ui.components.NutritionMacroPillsRow
import com.example.ui.components.QuickMealPresetDialog
import com.example.ui.components.TopProfileStrip
import com.example.ui.components.UpcomingActivitiesCard
import com.example.ui.theme.InkNavy
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.viewmodel.WellnessUiState
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun HomeDashboardScreen(
    uiState: WellnessUiState,
    onOpenProfile: () -> Unit,
    onBackToCalendar: (() -> Unit)? = null,
    onToggleCoinFlip: () -> Unit,
    onOpenExpandedClock: (ClockPeriod) -> Unit,
    onSelectBlock: (ScheduleBlock) -> Unit,
    onDragBlockTo: (Int) -> Unit,
    onDropBlock: () -> Unit,
    onAdjustDuration: (Int) -> Unit,
    onResetPreview: () -> Unit,
    onDoneEditing: () -> Unit,
    onUpdateCalories: (Int) -> Unit,
    onUpdateProtein: (Int) -> Unit,
    onAddQuickMeal: (Int, Int) -> Unit,
    onUpdateWater: (Float) -> Unit,
    onUpdateCaffeine: (Int) -> Unit,
    onUpdateCigarettes: (Int) -> Unit,
    onUpdateExtraHabit: (QuickLogKind, Int) -> Unit,
    onQuickLog: (QuickLogKind) -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onSaveQuickLogs: (List<QuickLogKind>) -> Unit,
    onToggleActivityCompleted: (UpcomingActivity) -> Unit,
    onAddCustomActivity: (String, String, String, Long, BlockIcon) -> Unit,
    onUpdateActivity: (UpcomingActivity, String, String, String, Long, BlockIcon) -> Unit,
    onDeleteActivity: (UpcomingActivity) -> Unit,
    onOpenCreateActivity: () -> Unit = {},
    onOpenEditActivity: (UpcomingActivity) -> Unit = {},
    onAddClockBlock: (String, String, String, Long, BlockIcon, UpcomingActivity?) -> Unit,
    onUpdateScheduleBlock: (ScheduleBlock, String, String, String, Long, BlockIcon) -> Unit,
    onReorderScheduleBlocks: (String, List<String>) -> Unit,
    onDeleteScheduleBlock: (ScheduleBlock) -> Unit,
    onUpdateGoalPercent: (GoalItem, Int) -> Unit,
    userAvatarModel: String? = null,
    onStartManualFocus: (title: String, durationMins: Int, fillHex: Long, icon: BlockIcon) -> Unit = { _, _, _, _ -> },
    onOpenActiveFocus: () -> Unit = {},
    onSyncChangesToCloud: () -> Unit = {},
    modifier: Modifier = Modifier,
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
    if (onBackToCalendar != null) {
        BackHandler(onBack = onBackToCalendar)
    }

    var activeDialog by remember { mutableStateOf<ActiveMetricDialog?>(null) }
    var showManualFocusDialog by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()

    val selectedBlock = remember(
        uiState.selectedBlockId,
        uiState.amBlocks,
        uiState.pmBlocks,
        uiState.selectedDateSpilloverBlocks
    ) {
        (uiState.amBlocks + uiState.pmBlocks + uiState.selectedDateSpilloverBlocks)
            .firstOrNull { it.id == uiState.selectedBlockId }
    }

    // Display the selected day in the Persian (Jalali) calendar inside the minimal top header
    val jalaliDateText = remember(uiState.selectedJalaliHeader, uiState.selectedDateKey, uiState.formattedDate) {
        uiState.selectedJalaliHeader.ifBlank {
            runCatching {
                JalaliCalendar.gregorianToJalali(LocalDate.parse(uiState.selectedDateKey)).formatPersianHeader()
            }.getOrElse { uiState.formattedDate }
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val canFitSingleScreen = constraints.hasBoundedHeight && maxHeight >= 520.dp
        val availH = maxHeight
        val isSyncBannerVisible = uiState.manualSyncState.isVisible
        val clockSize = when {
            !canFitSingleScreen -> 208.dp
            availH < 630.dp -> if (isSyncBannerVisible) 168.dp else 184.dp
            availH < 710.dp -> if (isSyncBannerVisible) 186.dp else 204.dp
            else -> if (isSyncBannerVisible) 204.dp else 222.dp
        }
        val sectionGap = if (canFitSingleScreen && availH < 660.dp) 6.dp else 8.dp

        val columnModifier = if (canFitSingleScreen) {
            Modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .padding(horizontal = 16.dp, vertical = 6.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        }

        Column(
            modifier = columnModifier,
            verticalArrangement = Arrangement.spacedBy(sectionGap),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal Top Strip: Profile + Jalali Date + Streak + Earned Money
            TopProfileStrip(
                formattedDate = jalaliDateText,
                streakDays = uiState.metrics.streakDays,
                earnedUsd = uiState.metrics.earnedUsd,
                avatarModel = userAvatarModel,
                onProfileClick = onOpenProfile
            )

            // Dynamic Manual Firebase Sync Banner (shown only when local & cloud differ)
            CloudSyncBannerButton(
                syncState = uiState.manualSyncState,
                onSyncClick = onSyncChangesToCloud
            )

            // Horizontal Habit Metric Pills Above the Clock
            HabitMetricPillsRow(
                activeQuickLogs = uiState.activeQuickLogs,
                metrics = uiState.metrics,
                extraHabitCounts = uiState.extraHabitCounts,
                onQuickLogHabit = onQuickLog,
                onEditHabit = { kind -> activeDialog = ActiveMetricDialog.Habit(kind) }
            )

            val isViewingCurrentDay = uiState.isSelectedDateToday &&
                (uiState.selectedDateKey.isBlank() || uiState.selectedDateKey == uiState.todayKey)

            // Centered Hero Analog Coin Clock with minimal bottom-right rotation button
            HeroCoinClockSection(
                isPmSide = uiState.isPmCoinSide,
                nowHours24 = uiState.nowHours24,
                nowMinutes = uiState.nowMinutes,
                nowSeconds = uiState.nowSeconds,
                nowMins24 = uiState.nowMins24,
                amBlocks = uiState.amBlocks,
                pmBlocks = uiState.pmBlocks,
                amWeather = uiState.amWeather,
                pmWeather = uiState.pmWeather,
                selectedBlock = selectedBlock,
                scheduleImpact = uiState.scheduleImpact,
                bedtimeMins = uiState.metrics.bedtimeMins,
                sleepBoundaryMins24 = uiState.sleepBoundaryMins24,
                onToggleCoinFlip = onToggleCoinFlip,
                onOpenExpanded = onOpenExpandedClock,
                onSelectBlock = onSelectBlock,
                onDragBlockTo = onDragBlockTo,
                onDropBlock = onDropBlock,
                onAdjustDuration = onAdjustDuration,
                onResetPreview = onResetPreview,
                onDoneEditing = onDoneEditing,
                clockSize = clockSize,
                activeFocusBlock = uiState.activeFocusBlock,
                onOpenFocusEntry = {
                    if (uiState.activeFocusBlock != null) {
                        onOpenActiveFocus()
                    } else {
                        showManualFocusDialog = true
                    }
                },
                isCurrentDay = isViewingCurrentDay,
                sleepIntervals = uiState.selectedDateSleepArcs,
                focusSessionsByBlockId = uiState.selectedDateFocusSessions,
                nowEpochMillis = uiState.nowEpochMillis,
                nowElapsedRealtimeMs = uiState.nowElapsedRealtimeMs,
                currentBootCount = uiState.currentBootCount,
                displayDateKey = uiState.selectedDateKey,
                spilloverBlocks = uiState.selectedDateSpilloverBlocks,
                spilloverFocusSessions = uiState.selectedDateSpilloverSessions,
                modifier = Modifier.fillMaxWidth()
            )

            // Horizontal Nutrition Macro Pills Below the Clock
            NutritionMacroPillsRow(
                metrics = uiState.metrics,
                onEditCalorie = { activeDialog = ActiveMetricDialog.Calories },
                onEditProtein = { activeDialog = ActiveMetricDialog.Protein },
                onQuickMeal = { activeDialog = ActiveMetricDialog.QuickMeal }
            )

            // Swipeable Two-Page Slider: Page 0 = Upcoming Activities, Page 1 = Your Goals
            val pagerModifier = if (canFitSingleScreen) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("activities_goals_pager")
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(248.dp)
                    .testTag("activities_goals_pager")
            }

            HorizontalPager(
                state = pagerState,
                pageSpacing = 12.dp,
                modifier = pagerModifier
            ) { page ->
                when (page) {
                    0 -> UpcomingActivitiesCard(
                        activities = uiState.upcomingActivities,
                        allScheduleBlocks = uiState.amBlocks + uiState.pmBlocks,
                        onToggleCompleted = onToggleActivityCompleted,
                        onAddCustomActivity = onAddCustomActivity,
                        onUpdateActivity = onUpdateActivity,
                        onDeleteActivity = onDeleteActivity,
                        onOpenCreateActivity = onOpenCreateActivity,
                        onOpenEditActivity = onOpenEditActivity,
                        onAddClockBlock = onAddClockBlock,
                        onUpdateScheduleBlock = onUpdateScheduleBlock,
                        onReorderScheduleBlocks = onReorderScheduleBlocks,
                        onDeleteScheduleBlock = onDeleteScheduleBlock,
                        fillCardHeight = true,
                        goalNodes = uiState.goalNodes,
                        goalActivities = uiState.goalActivities,
                        onCreateGoalActivity = onCreateGoalActivity,
                        onUpdateGoalActivity = onUpdateGoalActivity,
                        onScheduleGoalActivity = onScheduleGoalActivity,
                        focusSessionsByBlockId = uiState.selectedDateFocusSessions,
                        nowEpochMillis = uiState.nowEpochMillis,
                        nowElapsedRealtimeMs = uiState.nowElapsedRealtimeMs,
                        currentBootCount = uiState.currentBootCount
                    )
                    else -> GoalsCard(
                        goals = uiState.goals,
                        onUpdateGoalPercent = onUpdateGoalPercent,
                        fillCardHeight = true
                    )
                }
            }

            // Minimal Pagination Indicator Dots below the slider
            PagerPaginationDots(
                pageCount = 2,
                currentPage = pagerState.currentPage,
                onSelectPage = { target ->
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(target)
                    }
                },
                modifier = Modifier
                    .padding(bottom = 2.dp)
                    .testTag("pager_pagination_dots")
            )
        }
    }

    when (val dialog = activeDialog) {
        ActiveMetricDialog.Calories -> NumericMetricEditDialog(
            title = "Edit Calories",
            unitLabel = "kcal",
            initialValue = uiState.metrics.calories.toString(),
            onSave = { raw ->
                raw.toIntOrNull()?.let(onUpdateCalories)
                activeDialog = null
            },
            onDismiss = { activeDialog = null }
        )
        ActiveMetricDialog.Protein -> NumericMetricEditDialog(
            title = "Edit Protein",
            unitLabel = "g",
            initialValue = uiState.metrics.proteinGrams.toString(),
            onSave = { raw ->
                raw.toIntOrNull()?.let(onUpdateProtein)
                activeDialog = null
            },
            onDismiss = { activeDialog = null }
        )
        ActiveMetricDialog.QuickMeal -> QuickMealPresetDialog(
            onAddPreset = onAddQuickMeal,
            onDismiss = { activeDialog = null }
        )
        is ActiveMetricDialog.Habit -> {
            val kind = dialog.kind
            val (unitLbl, initialVal, isDec) = when (kind) {
                QuickLogKind.WATER -> Triple("L (max ${uiState.metrics.waterMaxLiters}L)", uiState.metrics.waterLiters.toString(), true)
                QuickLogKind.CAFFEINE -> Triple("cups (max ${uiState.metrics.caffeineMax})", uiState.metrics.caffeineCount.toString(), false)
                QuickLogKind.CIG -> Triple("cig (max ${uiState.metrics.cigMax})", uiState.metrics.cigCount.toString(), false)
                else -> Triple(kind.unitLabel, (uiState.extraHabitCounts[kind] ?: 0).toString(), false)
            }
            NumericMetricEditDialog(
                title = "Edit ${kind.label}",
                unitLabel = unitLbl,
                initialValue = initialVal,
                isDecimal = isDec,
                onSave = { raw ->
                    when (kind) {
                        QuickLogKind.WATER -> raw.toFloatOrNull()?.let(onUpdateWater)
                        QuickLogKind.CAFFEINE -> raw.toIntOrNull()?.let(onUpdateCaffeine)
                        QuickLogKind.CIG -> raw.toIntOrNull()?.let(onUpdateCigarettes)
                        else -> raw.toIntOrNull()?.let { onUpdateExtraHabit(kind, it) }
                    }
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
        null -> Unit
    }

    if (showManualFocusDialog) {
        ManualFocusDialog(
            nowMins24 = uiState.nowMins24,
            activities = uiState.upcomingActivities,
            scheduleBlocks = uiState.amBlocks + uiState.pmBlocks,
            onStartFocus = { title, durationMins, fillHex, icon ->
                showManualFocusDialog = false
                onStartManualFocus(title, durationMins, fillHex, icon)
            },
            onDismiss = { showManualFocusDialog = false },
            goalNodes = uiState.goalNodes,
            goalActivities = uiState.goalActivities,
            onCreateGoalActivity = onCreateGoalActivity,
            onUpdateGoalActivity = onUpdateGoalActivity,
            onScheduleGoalActivity = { act, start, end ->
                onScheduleGoalActivity(act, start, end, null, null, null)
            }
        )
    }
}

@Composable
private fun PagerPaginationDots(
    pageCount: Int,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(pageCount) { index ->
            val isSelected = index == currentPage
            val width by animateDpAsState(
                targetValue = if (isSelected) 22.dp else 8.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "dot_width_$index"
            )
            val color by animateColorAsState(
                targetValue = if (isSelected) InkNavy else PastelPeriwinkle.copy(alpha = 0.45f),
                label = "dot_color_$index"
            )
            val pageTitle = if (index == 0) "Upcoming Activities" else "Your Goals"

            Box(
                modifier = Modifier
                    .height(14.dp)
                    .width(width)
                    .testTag("slider_dot_$index")
                    .clip(CircleShape)
                    .clickable { onSelectPage(index) }
                    .semantics {
                        contentDescription = if (isSelected) {
                            "$pageTitle page selected"
                        } else {
                            "Switch to $pageTitle page"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .height(7.dp)
                        .width(width)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
    }
}

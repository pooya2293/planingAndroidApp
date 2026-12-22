package com.example.ui.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TaskAlt
import com.example.data.sleep.SleepRecord
import com.example.data.sleep.formatEpochToTimeLabel
import com.example.data.sleep.formatSleepDuration
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.calendar.JalaliCalendar
import com.example.data.model.formatDurationShort
import com.example.ui.components.SketchBlockIconView
import com.example.ui.components.TopProfileStrip
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.InkNavyLight
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelAmber
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.viewmodel.WellnessUiState
import java.time.LocalDate

@Composable
fun StatsScreen(
    uiState: WellnessUiState,
    userAvatarModel: String? = null,
    onSelectStatsDate: (String) -> Unit = {},
    onShiftStatsWeek: (Int) -> Unit = {},
    onShiftStatsMonth: (Int) -> Unit = {},
    onJumpStatsToToday: () -> Unit = {},
    onBackHome: () -> Unit,
    onOpenProfile: () -> Unit = onBackHome,
    onSaveSleepRecord: (dateKey: String, bedtimeEpochMs: Long, wakeEpochMs: Long) -> Unit = { _, _, _ -> },
    onDeleteSleepRecord: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBackHome)

    var reportPeriod by rememberSaveable { mutableStateOf(StatsReportPeriod.DAILY) }
    var sliceMode by rememberSaveable { mutableStateOf(StatsSliceMode.ACTIVITIES) }
    var chartType by rememberSaveable { mutableStateOf(StatsChartType.PERCENT_BAR) }
    var showSleepSection by rememberSaveable { mutableStateOf(false) }

    val today = remember(uiState.todayKey) {
        runCatching { LocalDate.parse(uiState.todayKey) }.getOrDefault(LocalDate.now())
    }
    val selectedDate = remember(uiState.statsSelectedDateKey, today) {
        runCatching { LocalDate.parse(uiState.statsSelectedDateKey) }.getOrDefault(today)
    }

    val dayMinutesMap = remember(uiState.statsBlocksByDate, uiState.statsActivitiesByDate) {
        StatsAnalyticsEngine.computeDayMinutesMap(
            blocksByDate = uiState.statsBlocksByDate,
            activitiesByDate = uiState.statsActivitiesByDate
        )
    }

    val weekDays = remember(selectedDate, today, dayMinutesMap) {
        StatsAnalyticsEngine.jalaliWeekDays(
            anchorDate = selectedDate,
            selectedDate = selectedDate,
            today = today,
            dayMinutesMap = dayMinutesMap
        )
    }
    val monthDates = remember(selectedDate) {
        StatsAnalyticsEngine.jalaliMonthDates(selectedDate)
    }
    val weekRangeLabel = remember(weekDays) {
        StatsAnalyticsEngine.formatJalaliWeekRange(weekDays)
    }
    val monthRangeLabel = remember(selectedDate) {
        StatsAnalyticsEngine.formatJalaliMonthHeader(selectedDate)
    }
    val todayJalali = remember(today) {
        JalaliCalendar.gregorianToJalali(today)
    }
    val selectedJalali = remember(selectedDate) {
        JalaliCalendar.gregorianToJalali(selectedDate)
    }
    val isCurrentWeek = remember(weekDays, today) {
        weekDays.any { it.date == today }
    }
    val isCurrentMonth = selectedJalali.year == todayJalali.year &&
        selectedJalali.month == todayJalali.month
    val activeRangeLabel = if (reportPeriod == StatsReportPeriod.MONTHLY) {
        monthRangeLabel
    } else {
        weekRangeLabel
    }
    val isCurrentPeriod = if (reportPeriod == StatsReportPeriod.MONTHLY) {
        isCurrentMonth
    } else {
        isCurrentWeek
    }

    val analytics = remember(
        reportPeriod,
        selectedDate,
        weekDays,
        monthDates,
        today,
        uiState.statsBlocksByDate,
        uiState.statsActivitiesByDate,
        uiState.goalNodes,
        uiState.goalActivities
    ) {
        val targetDates = when (reportPeriod) {
            StatsReportPeriod.DAILY -> listOf(selectedDate)
            StatsReportPeriod.WEEKLY -> weekDays.map { it.date }
            StatsReportPeriod.MONTHLY -> monthDates
        }
        StatsAnalyticsEngine.computePeriodAnalytics(
            period = reportPeriod,
            dates = targetDates,
            selectedDate = selectedDate,
            today = today,
            blocksByDate = uiState.statsBlocksByDate,
            activitiesByDate = uiState.statsActivitiesByDate,
            goalNodes = uiState.goalNodes,
            goalActivities = uiState.goalActivities
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TopProfileStrip(
                formattedDate = selectedJalali.formatPersianHeader(),
                streakDays = uiState.metrics.streakDays,
                earnedUsd = uiState.metrics.earnedUsd,
                avatarModel = userAvatarModel,
                onProfileClick = onOpenProfile
            )

            // Header Title + Active Jalali Period Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = stringResource(R.string.stats_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                    Text(
                        text = activeRangeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("stats_week_range_label")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (!isCurrentPeriod) {
                        Surface(
                            shape = CircleShape,
                            color = SurfaceContainer,
                            border = BorderStroke(1.dp, SoftBorderBlue),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .testTag("stats_jump_today_button")
                                .clickable(onClick = onJumpStatsToToday)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.stats_jump_today),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = InkNavy
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            if (reportPeriod == StatsReportPeriod.MONTHLY) {
                                onShiftStatsMonth(-1)
                            } else {
                                onShiftStatsWeek(-1)
                            }
                        },
                        modifier = Modifier.testTag(
                            if (reportPeriod == StatsReportPeriod.MONTHLY) {
                                "stats_prev_month_button"
                            } else {
                                "stats_prev_week_button"
                            }
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = stringResource(
                                if (reportPeriod == StatsReportPeriod.MONTHLY) {
                                    R.string.stats_prev_month_cd
                                } else {
                                    R.string.stats_prev_week_cd
                                }
                            ),
                            tint = InkNavy
                        )
                    }
                    IconButton(
                        onClick = {
                            if (reportPeriod == StatsReportPeriod.MONTHLY) {
                                onShiftStatsMonth(1)
                            } else {
                                onShiftStatsWeek(1)
                            }
                        },
                        modifier = Modifier.testTag(
                            if (reportPeriod == StatsReportPeriod.MONTHLY) {
                                "stats_next_month_button"
                            } else {
                                "stats_next_week_button"
                            }
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(
                                if (reportPeriod == StatsReportPeriod.MONTHLY) {
                                    R.string.stats_next_month_cd
                                } else {
                                    R.string.stats_next_week_cd
                                }
                            ),
                            tint = InkNavy
                        )
                    }
                }
            }

            // Minimalist Reporting Period Selector (Daily / Weekly / Monthly)
            StatsReportPeriodToggle(
                selectedPeriod = reportPeriod,
                onSelectPeriod = { reportPeriod = it }
            )

            // Top-level Overview / Sleep Report switcher (keeps Sleep strictly isolated & above the fold)
            StatsSectionToggle(
                showSleep = showSleepSection,
                onSelectShowSleep = { showSleepSection = it }
            )

            // 1. Horizontal Jalali Weekday Selector (shown in Daily mode)
            if (reportPeriod == StatsReportPeriod.DAILY) {
                JalaliWeekdaySelectorCard(
                    weekDays = weekDays,
                    onSelectDate = onSelectStatsDate
                )
            }

            if (showSleepSection) {
                SleepReportSection(
                    period = reportPeriod,
                    selectedDate = selectedDate,
                    today = today,
                    weekDates = weekDays.map { it.date },
                    monthDates = monthDates,
                    periodLabel = if (reportPeriod == StatsReportPeriod.MONTHLY) monthRangeLabel else weekRangeLabel,
                    sleepRecords = uiState.sleepRecords,
                    onSelectDate = onSelectStatsDate,
                    onSaveSleepRecord = onSaveSleepRecord,
                    onDeleteSleepRecord = onDeleteSleepRecord
                )
            } else {
                // Compact above-the-fold Sleep Summary Banner so Sleep duration is immediately visible
                val selectedSleepRecord = remember(uiState.sleepRecords, selectedDate) {
                    val key = selectedDate.toString()
                    uiState.sleepRecords.firstOrNull { it.dateKey == key }
                }
                SleepOverviewBannerCard(
                    record = selectedSleepRecord,
                    onOpenSleepReport = { showSleepSection = true }
                )

                // 2. Minimalist Power BI-Style Activity / Goal Slicer Toggle
                StatsSliceModeToggle(
                    selectedMode = sliceMode,
                    onSelectMode = { sliceMode = it }
                )

                // 3. Dynamically Animated Dashboard Body (KPIs + Trend + Chart + Breakdown)
            AnimatedContent(
                targetState = Triple(reportPeriod, sliceMode, analytics),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "stats_dashboard_transition"
            ) { (activePeriod, mode, dayStats) ->
                val items = dayStats.itemsForMode(mode)
                val totalMins = dayStats.totalMinsForMode(mode)
                val topItem = dayStats.topItemForMode(mode)

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Summary KPI Row
                    StatsKpiSummaryRow(
                        period = activePeriod,
                        mode = mode,
                        totalMinutes = totalMins,
                        dayStats = dayStats,
                        topItem = topItem
                    )

                    // Weekly / Monthly Trend Visualization Card
                    if (activePeriod != StatsReportPeriod.DAILY) {
                        StatsTrendCard(
                            period = activePeriod,
                            mode = mode,
                            analytics = dayStats
                        )
                    }

                    // Interactive Chart Card (Percentage Bars / Pie / Columns)
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = CardWhite,
                        border = BorderStroke(1.dp, SoftBorderBlue),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stats_chart_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (mode == StatsSliceMode.ACTIVITIES) {
                                        stringResource(R.string.stats_chart_title_activities)
                                    } else {
                                        stringResource(R.string.stats_chart_title_goals)
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            StatsChartTypeSelector(
                                selectedType = chartType,
                                onSelectType = { chartType = it },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )

                            if (items.isEmpty()) {
                                StatsEmptyStateBlock(mode = mode, period = activePeriod)
                            } else {
                                AnimatedContent(
                                    targetState = chartType,
                                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                                    label = "stats_chart_type_transition"
                                ) { activeChart ->
                                    when (activeChart) {
                                        StatsChartType.PERCENT_BAR -> StatsPercentageBarChart(items = items)
                                        StatsChartType.PIE -> StatsPieChart(
                                            items = items,
                                            totalMinutes = totalMins,
                                            centerSubtitle = if (mode == StatsSliceMode.ACTIVITIES) {
                                                "${items.size} activities"
                                            } else {
                                                "${items.size} goals"
                                            }
                                        )
                                        StatsChartType.COLUMN -> StatsColumnChart(items = items)
                                    }
                                }
                            }
                        }
                    }

                    // Period Time Allocation Breakdown & Comparison Card
                    if (items.isNotEmpty() || (mode == StatsSliceMode.GOALS && dayStats.unlinkedEntriesCount > 0)) {
                        StatsBreakdownCard(
                            mode = mode,
                            period = activePeriod,
                            items = items,
                            dayStats = dayStats
                        )
                    }
                }
            }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StatsSectionToggle(
    showSleep: Boolean,
    onSelectShowSleep: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_section_toggle")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                Triple(false, R.string.stats_section_overview, "stats_section_overview_button"),
                Triple(true, R.string.stats_section_sleep, "stats_section_sleep_button")
            ).forEach { (isSleepTab, labelRes, tag) ->
                val isSelected = showSleep == isSleepTab
                val bg by animateColorAsState(
                    targetValue = if (isSelected) {
                        if (isSleepTab) Color(0xFF4A5BA8) else InkNavy
                    } else Color.Transparent,
                    animationSpec = tween(180),
                    label = "stats_section_bg"
                )
                val fg = if (isSelected) OnInkNavy else InkNavy
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .clickable { onSelectShowSleep(isSleepTab) }
                        .semantics { selected = isSelected }
                        .testTag(tag),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isSleepTab) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoGraph,
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepOverviewBannerCard(
    record: SleepRecord?,
    onOpenSleepReport: () -> Unit
) {
    val sleepIndigo = Color(0xFF4A5BA8)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, sleepIndigo.copy(alpha = 0.28f)),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenSleepReport)
            .testTag("sleep_overview_banner_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(sleepIndigo.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = stringResource(R.string.sleep_report_title),
                    tint = sleepIndigo,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (record != null) {
                        "${stringResource(R.string.sleep_clock_chip_label)}: ${formatSleepDuration(record.durationMinutes)}"
                    } else {
                        stringResource(R.string.sleep_report_title)
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (record != null) {
                        "${formatEpochToTimeLabel(record.bedtimeEpochMs)} – ${formatEpochToTimeLabel(record.wakeEpochMs)}"
                    } else {
                        stringResource(R.string.sleep_overview_banner_empty)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = stringResource(R.string.sleep_overview_banner_cta),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = sleepIndigo,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StatsReportPeriodToggle(
    selectedPeriod: StatsReportPeriod,
    onSelectPeriod: (StatsReportPeriod) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_period_toggle")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                Triple(StatsReportPeriod.DAILY, R.string.stats_period_daily, "stats_period_daily"),
                Triple(StatsReportPeriod.WEEKLY, R.string.stats_period_weekly, "stats_period_weekly"),
                Triple(StatsReportPeriod.MONTHLY, R.string.stats_period_monthly, "stats_period_monthly")
            ).forEach { (period, labelRes, tag) ->
                val isSelected = selectedPeriod == period
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) InkNavy else Color.Transparent,
                    animationSpec = tween(180),
                    label = "period_bg_$tag"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) OnInkNavy else InkMuted,
                    animationSpec = tween(180),
                    label = "period_fg_$tag"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgColor)
                        .semantics { selected = isSelected }
                        .testTag(tag)
                        .clickable { onSelectPeriod(period) }
                        .padding(horizontal = 8.dp)
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = fgColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun JalaliWeekdaySelectorCard(
    weekDays: List<StatsWeekdayEntry>,
    onSelectDate: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_weekday_selector")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            weekDays.forEach { day ->
                val bgColor by animateColorAsState(
                    targetValue = when {
                        day.isSelected -> InkNavy
                        day.isToday -> SurfaceContainer
                        else -> Color.Transparent
                    },
                    animationSpec = tween(180),
                    label = "weekday_bg_${day.dateKey}"
                )
                val textColor by animateColorAsState(
                    targetValue = if (day.isSelected) OnInkNavy else InkNavy,
                    animationSpec = tween(180),
                    label = "weekday_fg_${day.dateKey}"
                )
                val subTextColor by animateColorAsState(
                    targetValue = if (day.isSelected) OnInkNavy.copy(alpha = 0.85f) else InkMuted,
                    animationSpec = tween(180),
                    label = "weekday_sub_${day.dateKey}"
                )
                val borderModifier = if (day.isToday && !day.isSelected) {
                    Modifier.border(1.dp, PastelPeriwinkle, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 66.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(bgColor)
                        .then(borderModifier)
                        .semantics { selected = day.isSelected }
                        .testTag("stats_weekday_${day.dateKey}")
                        .clickable { onSelectDate(day.dateKey) }
                        .padding(vertical = 8.dp, horizontal = 2.dp)
                ) {
                    Text(
                        text = day.persianWeekday,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = if (day.isSelected || day.isToday) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = subTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = day.jalaliDayDigits,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        ),
                        color = textColor,
                        maxLines = 1
                    )
                    // Subtle activity dot indicating recorded time on that day
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    day.totalMinutes <= 0 -> Color.Transparent
                                    day.isSelected -> OnInkNavy.copy(alpha = 0.85f)
                                    else -> SkyAccent
                                }
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsSliceModeToggle(
    selectedMode: StatsSliceMode,
    onSelectMode: (StatsSliceMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_slice_mode_toggle")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                Triple(StatsSliceMode.ACTIVITIES, R.string.stats_slice_activities, Icons.Rounded.TaskAlt to "stats_slice_activities"),
                Triple(StatsSliceMode.GOALS, R.string.stats_slice_goals, Icons.Rounded.Flag to "stats_slice_goals")
            ).forEach { (mode, labelRes, iconAndTag) ->
                val isSelected = selectedMode == mode
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) InkNavy else Color.Transparent,
                    animationSpec = tween(200),
                    label = "slice_bg"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) OnInkNavy else InkMuted,
                    animationSpec = tween(200),
                    label = "slice_fg"
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(bgColor)
                        .semantics { selected = isSelected }
                        .testTag(iconAndTag.second)
                        .clickable { onSelectMode(mode) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = iconAndTag.first,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = fgColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsKpiSummaryRow(
    period: StatsReportPeriod,
    mode: StatsSliceMode,
    totalMinutes: Int,
    dayStats: StatsDayAnalytics,
    topItem: StatsSliceItem?
) {
    val totalPctOfDay = if (totalMinutes <= 0) 0f else (totalMinutes / StatsAnalyticsEngine.FULL_DAY_MINUTES) * 100f
    val totalSublabel = if (period == StatsReportPeriod.DAILY) {
        "${StatsAnalyticsEngine.formatPercent(totalPctOfDay)} of 24h"
    } else {
        "Avg ${formatDurationShort(dayStats.averageMinutesPerPeriodDay(mode))}/day"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Total Tracked Time
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 3.dp,
            modifier = Modifier
                .weight(1f)
                .testTag("stats_kpi_total")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(SkyAccent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = InkNavy,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = formatDurationShort(totalMinutes),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy,
                    maxLines = 1
                )
                Text(
                    text = if (mode == StatsSliceMode.ACTIVITIES) {
                        stringResource(R.string.stats_kpi_total_tracked)
                    } else {
                        stringResource(R.string.stats_kpi_goal_tracked)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkMuted,
                    maxLines = 1
                )
                Text(
                    text = totalSublabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                    color = InkNavyLight,
                    maxLines = 1
                )
            }
        }

        // Most Time-Consuming Activity / Goal
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 3.dp,
            modifier = Modifier
                .weight(1.15f)
                .testTag("stats_kpi_top")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (topItem != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(topItem.fillHex).copy(alpha = 0.26f)),
                        contentAlignment = Alignment.Center
                    ) {
                        SketchBlockIconView(
                            icon = topItem.icon,
                            size = 15.dp,
                            tint = InkNavyLight
                        )
                    }
                    Text(
                        text = topItem.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (mode == StatsSliceMode.ACTIVITIES) {
                            stringResource(R.string.stats_kpi_top_activity)
                        } else {
                            stringResource(R.string.stats_kpi_top_goal)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = InkMuted,
                        maxLines = 1
                    )
                    Text(
                        text = "${formatDurationShort(topItem.minutes)} • ${StatsAnalyticsEngine.formatPercent(topItem.percentOfTotal)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                        color = InkNavyLight,
                        maxLines = 1
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(PastelAmber.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = InkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "—",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkMuted
                    )
                    Text(
                        text = if (mode == StatsSliceMode.ACTIVITIES) {
                            stringResource(R.string.stats_kpi_top_activity)
                        } else {
                            stringResource(R.string.stats_kpi_top_goal)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = InkMuted,
                        maxLines = 1
                    )
                    Text(
                        text = "0m",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = InkMuted
                    )
                }
            }
        }

        // Completion Ratio
        val completedCount = if (mode == StatsSliceMode.ACTIVITIES) {
            dayStats.completedEntries
        } else {
            dayStats.goalItems.sumOf { it.completedCount }
        }
        val totalCount = if (mode == StatsSliceMode.ACTIVITIES) {
            dayStats.totalEntries
        } else {
            dayStats.goalItems.sumOf { it.entryCount }
        }
        val completionPct = if (totalCount <= 0) 0f else (completedCount.toFloat() / totalCount.toFloat()) * 100f

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 3.dp,
            modifier = Modifier
                .weight(0.95f)
                .testTag("stats_kpi_completed")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(OnlineGreen.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        tint = OnlineGreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = "$completedCount / $totalCount",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy,
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.stats_kpi_completed),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkMuted,
                    maxLines = 1
                )
                Text(
                    text = StatsAnalyticsEngine.formatPercent(completionPct),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                    color = InkNavyLight,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StatsBreakdownCard(
    mode: StatsSliceMode,
    period: StatsReportPeriod,
    items: List<StatsSliceItem>,
    dayStats: StatsDayAnalytics
) {
    val titleRes = when (period) {
        StatsReportPeriod.DAILY -> if (mode == StatsSliceMode.ACTIVITIES) {
            R.string.stats_breakdown_title_activities
        } else {
            R.string.stats_breakdown_title_goals
        }
        StatsReportPeriod.WEEKLY -> if (mode == StatsSliceMode.ACTIVITIES) {
            R.string.stats_breakdown_title_weekly_activities
        } else {
            R.string.stats_breakdown_title_weekly_goals
        }
        StatsReportPeriod.MONTHLY -> if (mode == StatsSliceMode.ACTIVITIES) {
            R.string.stats_breakdown_title_monthly_activities
        } else {
            R.string.stats_breakdown_title_monthly_goals
        }
    }
    val capacityLabel = when (period) {
        StatsReportPeriod.DAILY -> "of 24h"
        StatsReportPeriod.WEEKLY -> "of week"
        StatsReportPeriod.MONTHLY -> "of month"
    }
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_breakdown_card")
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
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )
                Text(
                    text = "${items.size} ${if (mode == StatsSliceMode.ACTIVITIES) "items" else "goals"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }

            if (items.isNotEmpty()) {
                StatsStackedAllocationStrip(items = items)

                items.forEachIndexed { index, item ->
                    val itemColor = Color(item.fillHex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = InkMuted,
                            modifier = Modifier.widthIn(min = 16.dp),
                            textAlign = TextAlign.Center
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(itemColor.copy(alpha = 0.24f)),
                            contentAlignment = Alignment.Center
                        ) {
                            SketchBlockIconView(
                                icon = item.icon,
                                size = 17.dp,
                                tint = InkNavyLight
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val countSuffix = if (item.entryCount == 1) "1 entry" else "${item.entryCount} entries"
                            Text(
                                text = "$countSuffix • ${StatsAnalyticsEngine.formatPercent(item.percentOfDay)} $capacityLabel",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = InkMuted,
                                maxLines = 1
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = formatDurationShort(item.minutes),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = InkNavy
                            )
                            Text(
                                text = StatsAnalyticsEngine.formatPercent(item.percentOfTotal),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = InkNavyLight
                            )
                        }
                    }

                    if (index < items.lastIndex) {
                        HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.55f))
                    }
                }
            }

            if (mode == StatsSliceMode.GOALS && dayStats.unlinkedEntriesCount > 0) {
                if (items.isNotEmpty()) {
                    HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.7f))
                }
                val actWord = if (dayStats.unlinkedEntriesCount == 1) "activity" else "activities"
                Text(
                    text = "${formatDurationShort(dayStats.unlinkedMinutes)} across ${dayStats.unlinkedEntriesCount} unlinked $actWord (shown in Activities mode).",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = InkMuted,
                    modifier = Modifier.testTag("stats_unlinked_note")
                )
            }
        }
    }
}

@Composable
private fun StatsEmptyStateBlock(
    mode: StatsSliceMode,
    period: StatsReportPeriod = StatsReportPeriod.DAILY
) {
    val bodyRes = when (mode) {
        StatsSliceMode.ACTIVITIES -> when (period) {
            StatsReportPeriod.DAILY -> R.string.stats_empty_activities_body
            StatsReportPeriod.WEEKLY -> R.string.stats_empty_weekly_body
            StatsReportPeriod.MONTHLY -> R.string.stats_empty_monthly_body
        }
        StatsSliceMode.GOALS -> when (period) {
            StatsReportPeriod.DAILY -> R.string.stats_empty_goals_body
            StatsReportPeriod.WEEKLY, StatsReportPeriod.MONTHLY -> R.string.stats_empty_goals_period_body
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stats_empty_state")
            .padding(vertical = 28.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(SurfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (mode == StatsSliceMode.ACTIVITIES) Icons.Rounded.AutoGraph else Icons.Rounded.Flag,
                contentDescription = null,
                tint = InkMuted,
                modifier = Modifier.size(28.dp)
            )
        }
        Text(
            text = if (mode == StatsSliceMode.ACTIVITIES) {
                stringResource(R.string.stats_empty_activities_title)
            } else {
                stringResource(R.string.stats_empty_goals_title)
            },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = InkNavy,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(bodyRes),
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
            textAlign = TextAlign.Center
        )
    }
}

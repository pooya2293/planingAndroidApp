package com.example.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.calendar.JalaliCalendar
import com.example.data.sleep.SleepDayComparison
import com.example.data.sleep.SleepDetectionSource
import com.example.data.sleep.SleepPeriodReport
import com.example.data.sleep.SleepRecord
import com.example.data.sleep.computeSleepPeriodReport
import com.example.data.sleep.formatEpochToTimeLabel
import com.example.data.sleep.formatMinutesOfDay
import com.example.data.sleep.formatSleepDuration
import com.example.data.sleep.formatWrappedBedtimeMinutes
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.data.sleep.SleepActivityMonitor
import com.example.data.sleep.SleepTrackerStatus
import com.example.data.sleep.SleepTrackingPhase
import com.example.data.sleep.SleepUsageEventsReader
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import kotlin.math.max

private val SleepIndigo = Color(0xFF4A5BA8)
private val SleepIndigoSoft = Color(0xFFE8ECF9)

/**
 * Dedicated Sleep Report section rendered separately inside [StatsScreen].
 * Never mixes sleep duration with Activities, Goals, streaks, or productivity scores.
 */
@Composable
internal fun SleepReportSection(
    period: StatsReportPeriod,
    selectedDate: LocalDate,
    today: LocalDate,
    weekDates: List<LocalDate>,
    monthDates: List<LocalDate>,
    periodLabel: String,
    sleepRecords: List<SleepRecord>,
    onSelectDate: (String) -> Unit,
    onSaveSleepRecord: (dateKey: String, bedtimeEpochMs: Long, wakeEpochMs: Long) -> Unit,
    onDeleteSleepRecord: (String) -> Unit,
    modifier: Modifier = Modifier,
    trackerStatusOverride: SleepTrackerStatus? = null
) {
    var editingDateKey by remember { mutableStateOf<String?>(null) }
    var showLimitationsInfo by remember { mutableStateOf(false) }

    val recordsByDate = remember(sleepRecords) {
        sleepRecords.associateBy { it.dateKey }
    }
    val selectedDateKey = selectedDate.toString()
    val selectedRecord = recordsByDate[selectedDateKey]

    val activeDates = if (period == StatsReportPeriod.MONTHLY) monthDates else weekDates
    val periodReport = remember(activeDates, recordsByDate, selectedDate, today, periodLabel) {
        computeSleepPeriodReport(
            periodLabel = periodLabel,
            dates = activeDates,
            recordsByDateKey = recordsByDate,
            selectedDate = selectedDate,
            today = today,
            shortLabelForDate = { d ->
                d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US).take(3)
            },
            dayNumberForDate = { d ->
                JalaliCalendar.gregorianToJalali(d).day.toString()
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sleep_report_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section Header separating Sleep cleanly from Activity Analytics
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, start = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(SleepIndigo.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = null,
                    tint = SleepIndigo,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sleep_report_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )
                Text(
                    text = stringResource(R.string.sleep_report_isolated_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { showLimitationsInfo = !showLimitationsInfo }
                    .testTag("sleep_info_toggle_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = stringResource(R.string.sleep_report_limitations_title),
                        tint = SleepIndigo,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (showLimitationsInfo) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SleepIndigo.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, SleepIndigo.copy(alpha = 0.24f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sleep_limitations_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.sleep_report_limitations_title),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = SleepIndigo
                    )
                    Text(
                        text = stringResource(R.string.sleep_report_limitations_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = InkNavy
                    )
                }
            }
        }

        // Daily Sleep Card (always shown in Daily mode, and compactly in Weekly/Monthly for selected day)
        SleepDailySummaryCard(
            dateKey = selectedDateKey,
            record = selectedRecord,
            onReviewOrAdd = { editingDateKey = selectedDateKey }
        )

        // Weekly / Monthly Averages & Comparison Charts
        if (period != StatsReportPeriod.DAILY) {
            SleepPeriodSummaryCard(
                period = period,
                report = periodReport,
                onSelectDate = onSelectDate
            )
        } else if (periodReport.hasData) {
            // Even in Daily mode, show compact 7-day comparison so user can spot trends across days
            SleepPeriodSummaryCard(
                period = StatsReportPeriod.WEEKLY,
                report = periodReport,
                onSelectDate = onSelectDate
            )
        }

        // Honest live diagnostic status card showing daily cycle phase, alarm & Usage Access
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var resumeTick by remember { mutableIntStateOf(0) }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    resumeTick++
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        val trackerStatus = remember(trackerStatusOverride, sleepRecords.size, selectedDateKey, resumeTick) {
            trackerStatusOverride ?: runCatching {
                SleepActivityMonitor.loadStatusSummary(context)
            }.getOrNull()
        }
        if (trackerStatus != null) {
            SleepTrackerStatusCard(
                status = trackerStatus,
                onOpenUsageAccess = { SleepUsageEventsReader.openUsageAccessSettings(context) }
            )
        }
    }

    val activeEditKey = editingDateKey
    if (activeEditKey != null) {
        SleepEditDialog(
            dateKey = activeEditKey,
            existingRecord = recordsByDate[activeEditKey],
            onSave = onSaveSleepRecord,
            onDelete = onDeleteSleepRecord,
            onDismiss = { editingDateKey = null }
        )
    }
}

@Composable
private fun SleepDailySummaryCard(
    dateKey: String,
    record: SleepRecord?,
    onReviewOrAdd: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sleep_daily_card")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sleep_report_daily_duration),
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    Text(
                        text = if (record != null) formatSleepDuration(record.durationMinutes) else "—",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (record != null) SleepIndigo else InkMuted,
                        modifier = Modifier.testTag("sleep_daily_duration_value")
                    )
                }
                if (record != null) {
                    val badgeColor = when {
                        record.isUserEdited -> SleepIndigo
                        record.source == SleepDetectionSource.ALARM_AND_INTERACTION -> Color(0xFF2E7D5E)
                        else -> Color(0xFFB27B2A)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.30f)),
                        modifier = Modifier.testTag("sleep_source_badge")
                    ) {
                        Text(
                            text = record.source.shortBadge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            maxLines = 1
                        )
                    }
                }
            }

            if (record != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SleepMetaTile(
                        label = stringResource(R.string.sleep_report_bedtime),
                        value = formatEpochToTimeLabel(record.bedtimeEpochMs),
                        icon = Icons.Rounded.Bedtime,
                        modifier = Modifier.weight(1f)
                    )
                    SleepMetaTile(
                        label = stringResource(R.string.sleep_report_wake),
                        value = formatEpochToTimeLabel(record.wakeEpochMs),
                        icon = Icons.Rounded.WbSunny,
                        modifier = Modifier.weight(1f)
                    )
                    record.detectedAlarmEpochMs?.let { alarmMs ->
                        SleepMetaTile(
                            label = stringResource(R.string.sleep_report_alarm),
                            value = formatEpochToTimeLabel(alarmMs),
                            icon = Icons.Rounded.Alarm,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.sleep_report_empty_daily_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                    modifier = Modifier.testTag("sleep_daily_empty_state")
                )
            }

            HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.6f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (record != null) "${record.confidence.label} • $dateKey" else dateKey,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onReviewOrAdd,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SleepIndigo.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sleep_review_edit_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = SleepIndigo,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(
                            if (record != null) R.string.sleep_report_review_edit
                            else R.string.sleep_report_add_manual
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = SleepIndigo,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SleepMetaTile(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(SurfaceContainer.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SleepIndigo,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkMuted,
                maxLines = 1
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = InkNavy,
            maxLines = 1
        )
    }
}

@Composable
private fun SleepPeriodSummaryCard(
    period: StatsReportPeriod,
    report: SleepPeriodReport,
    onSelectDate: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(if (period == StatsReportPeriod.MONTHLY) "sleep_monthly_card" else "sleep_weekly_card")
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
                    text = stringResource(
                        if (period == StatsReportPeriod.MONTHLY) R.string.sleep_report_monthly_trend
                        else R.string.sleep_report_weekly_trend
                    ),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )
                Text(
                    text = "${report.trackedDaysCount}/${report.totalDaysInPeriod} days",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }

            if (!report.hasData) {
                Text(
                    text = stringResource(R.string.sleep_report_empty_period_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                // KPI mini row: average, min–max range, avg schedule
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SleepMetaTile(
                        label = stringResource(
                            if (period == StatsReportPeriod.MONTHLY) R.string.sleep_report_monthly_avg
                            else R.string.sleep_report_weekly_avg
                        ),
                        value = formatSleepDuration(report.averageDurationMinutes),
                        icon = Icons.Rounded.Bedtime,
                        modifier = Modifier.weight(1f)
                    )
                    SleepMetaTile(
                        label = stringResource(R.string.sleep_report_range),
                        value = "${formatSleepDuration(report.shortestDurationMinutes)}–${formatSleepDuration(report.longestDurationMinutes)}",
                        icon = Icons.Rounded.Alarm,
                        modifier = Modifier.weight(1f)
                    )
                }

                val avgBed = report.averageBedtimeMinutesFromMidnightWrapped
                val avgWake = report.averageWakeMinutesFromMidnight
                if (avgBed != null && avgWake != null) {
                    Text(
                        text = "${stringResource(R.string.sleep_report_avg_bed_wake)}: ${formatWrappedBedtimeMinutes(avgBed)} → ${formatMinutesOfDay(avgWake)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = SleepIndigo
                    )
                }

                // Trend Bar Chart with 8h recommended guide line
                SleepTrendBarChart(
                    comparisons = report.dayComparisons,
                    compactMonthly = period == StatsReportPeriod.MONTHLY,
                    onSelectDate = onSelectDate
                )

                // Day-by-day comparison rows (show tracked days in weekly view; top 5 recent in monthly)
                val rowsToShow = if (period == StatsReportPeriod.MONTHLY) {
                    report.dayComparisons.filter { it.hasRecord }.takeLast(5).reversed()
                } else {
                    report.dayComparisons.filter { it.hasRecord }
                }
                if (rowsToShow.isNotEmpty()) {
                    HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.55f))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowsToShow.forEach { day ->
                            val rec = day.record ?: return@forEach
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectDate(day.dateKey) }
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${day.shortLabel} ${day.dayNumberLabel}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (day.isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (day.isSelected) SleepIndigo else InkNavy,
                                    modifier = Modifier.widthIn(min = 60.dp)
                                )
                                Text(
                                    text = "${formatEpochToTimeLabel(rec.bedtimeEpochMs)} – ${formatEpochToTimeLabel(rec.wakeEpochMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                                Text(
                                    text = formatSleepDuration(day.durationMinutes),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy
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
private fun SleepTrendBarChart(
    comparisons: List<SleepDayComparison>,
    compactMonthly: Boolean,
    onSelectDate: (String) -> Unit
) {
    val maxMinutes = remember(comparisons) {
        max(600, comparisons.maxOfOrNull { it.durationMinutes } ?: 600) // at least 10h scale
    }
    val ref8hFraction = (480f / maxMinutes.toFloat()).coerceIn(0.1f, 0.95f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .testTag("sleep_trend_bar_chart")
        ) {
            val count = comparisons.size.coerceAtLeast(1)
            val gap = if (compactMonthly) 2.dp.toPx() else 8.dp.toPx()
            val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)

            // 8h dashed reference line
            val refY = size.height * (1f - ref8hFraction)
            drawLine(
                color = SleepIndigo.copy(alpha = 0.35f),
                start = Offset(0f, refY),
                end = Offset(size.width, refY),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
            )

            comparisons.forEachIndexed { index, item ->
                val x = index * (barWidth + gap)
                val heightFraction = if (item.hasRecord) {
                    (item.durationMinutes.toFloat() / maxMinutes.toFloat()).coerceIn(0.06f, 1f)
                } else {
                    0.04f
                }
                val barHeight = size.height * heightFraction
                val y = size.height - barHeight
                val barColor = when {
                    !item.hasRecord -> SleepIndigoSoft.copy(alpha = 0.7f)
                    item.isSelected -> SleepIndigo
                    else -> SleepIndigo.copy(alpha = 0.52f)
                }
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
        }

        if (!compactMonthly) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                comparisons.forEach { day ->
                    Text(
                        text = day.shortLabel.take(2),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (day.isSelected) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = if (day.isSelected) SleepIndigo else InkMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectDate(day.dateKey) }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = comparisons.firstOrNull()?.dayNumberLabel.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
                Text(
                    text = "Dashed line: 8h",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = SleepIndigo.copy(alpha = 0.8f)
                )
                Text(
                    text = comparisons.lastOrNull()?.dayNumberLabel.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
        }
    }
}

@Composable
private fun SleepTrackerStatusCard(
    status: SleepTrackerStatus,
    onOpenUsageAccess: () -> Unit = {}
) {
    val startTimeLabel = formatMinutesOfDay(status.trackingStartMins)
    val confirmTimeLabel = formatMinutesOfDay(status.confirmationMins)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sleep_tracker_status_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = stringResource(R.string.sleep_status_title),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = InkNavy
            )
            Text(
                text = stringResource(R.string.sleep_status_start_time, startTimeLabel),
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                modifier = Modifier.testTag("sleep_status_start_time")
            )
            Text(
                text = stringResource(R.string.sleep_status_confirm_time, confirmTimeLabel),
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                modifier = Modifier.testTag("sleep_status_confirm_time")
            )
            val phaseText = when (status.phase) {
                SleepTrackingPhase.WAITING_FOR_START ->
                    stringResource(R.string.sleep_status_phase_waiting, startTimeLabel)
                SleepTrackingPhase.ACTIVE_NO_LOCK ->
                    stringResource(R.string.sleep_status_phase_active_no_lock)
                SleepTrackingPhase.ACTIVE_LOCKED -> {
                    val lockText = status.activeLockEpochMs?.let { formatEpochToTimeLabel(it) } ?: startTimeLabel
                    if (status.isConfirmedForCycle) {
                        stringResource(R.string.sleep_status_phase_locked_confirmed, lockText)
                    } else {
                        stringResource(R.string.sleep_status_phase_locked, lockText, confirmTimeLabel)
                    }
                }
                SleepTrackingPhase.COMPLETED_FOR_CYCLE ->
                    stringResource(R.string.sleep_status_phase_completed, startTimeLabel)
            }
            Text(
                text = phaseText,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = if (status.phase == SleepTrackingPhase.ACTIVE_LOCKED) SleepIndigo else InkNavy,
                modifier = Modifier.testTag("sleep_status_phase")
            )
            val alarmText = status.pendingAlarmEpochMs?.let { alarmMs ->
                stringResource(R.string.sleep_status_next_alarm, formatEpochToTimeLabel(alarmMs))
            } ?: stringResource(R.string.sleep_status_no_alarm)
            Text(
                text = alarmText,
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted
            )
            if (status.rebootedDuringSleep) {
                Text(
                    text = stringResource(R.string.sleep_status_reboot_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
            status.lastProcessedWakeDateKey?.let { wakeDate ->
                Text(
                    text = stringResource(R.string.sleep_status_last_detected, wakeDate),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
            Text(
                text = if (status.usageAccessGranted) {
                    stringResource(R.string.sleep_usage_access_enabled)
                } else {
                    stringResource(R.string.sleep_usage_access_off)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (status.usageAccessGranted) SleepIndigo else InkMuted,
                modifier = Modifier.testTag("sleep_status_usage_access")
            )
            if (!status.usageAccessGranted) {
                OutlinedButton(
                    onClick = onOpenUsageAccess,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("sleep_status_enable_usage_access_btn")
                ) {
                    Text(stringResource(R.string.sleep_usage_access_enable_btn))
                }
            }
        }
    }
}

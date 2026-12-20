package com.example.ui.stats

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.calendar.JalaliCalendar
import com.example.data.model.formatDurationShort
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.InkNavyLight
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow

@Composable
internal fun StatsTrendCard(
    period: StatsReportPeriod,
    mode: StatsSliceMode,
    analytics: StatsDayAnalytics,
    modifier: Modifier = Modifier
) {
    val accentColor = if (mode == StatsSliceMode.ACTIVITIES) SkyAccent else PastelPeriwinkle
    val peakPoint = remember(analytics, mode) { analytics.peakTrendPointForMode(mode) }
    val activeDays = analytics.activeDaysForMode(mode)
    var inspectedPointId by remember(analytics.dateKey, period, mode) { mutableStateOf<String?>(null) }
    val inspectedPoint = analytics.dailyTrendPoints.firstOrNull { it.id == inspectedPointId }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag(
                if (period == StatsReportPeriod.WEEKLY) "stats_weekly_trend_card"
                else "stats_monthly_trend_card"
            )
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = InkNavy,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = if (period == StatsReportPeriod.WEEKLY) {
                                stringResource(R.string.stats_trend_weekly_title)
                            } else {
                                stringResource(R.string.stats_trend_monthly_title)
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy
                        )
                        Text(
                            text = "$activeDays / ${analytics.periodDaysCount} active days • Avg ${formatDurationShort(analytics.averageMinutesPerPeriodDay(mode))}/day",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (peakPoint != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = OnlineGreen.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "Peak ${formatDurationShort(peakPoint.minutesForMode(mode))}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = InkNavy,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (inspectedPoint != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceLow,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = inspectedPoint.label,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy
                        )
                        Text(
                            text = formatDurationShort(inspectedPoint.minutesForMode(mode)),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = InkNavyLight
                        )
                    }
                }
            }

            if (period == StatsReportPeriod.WEEKLY) {
                WeeklyTrendBars(
                    points = analytics.dailyTrendPoints,
                    mode = mode,
                    accentColor = accentColor,
                    selectedId = inspectedPointId,
                    onSelectPoint = { id ->
                        inspectedPointId = if (inspectedPointId == id) null else id
                    }
                )
            } else {
                MonthlyTrendChart(
                    points = analytics.dailyTrendPoints,
                    weekBuckets = analytics.monthWeekBuckets,
                    mode = mode,
                    accentColor = accentColor
                )
            }
        }
    }
}

@Composable
private fun WeeklyTrendBars(
    points: List<StatsTrendPoint>,
    mode: StatsSliceMode,
    accentColor: Color,
    selectedId: String?,
    onSelectPoint: (String) -> Unit
) {
    val maxMins = remember(points, mode) {
        points.maxOfOrNull { it.minutesForMode(mode) }?.coerceAtLeast(1) ?: 1
    }
    val gridColor = SoftBorderBlue.copy(alpha = 0.55f)
    val emptyBarColor = SurfaceContainer

    Box(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .padding(top = 18.dp)
        ) {
            listOf(0f, 0.5f, 1f).forEach { level ->
                val y = size.height * (1f - level)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            points.forEach { point ->
                val mins = point.minutesForMode(mode)
                val targetRatio = if (mins <= 0) 0.04f else (mins.toFloat() / maxMins.toFloat()).coerceIn(0.08f, 1f)
                val animatedRatio by animateFloatAsState(
                    targetValue = targetRatio,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.82f),
                    label = "weekly_bar_${point.id}"
                )
                val isSelected = selectedId == point.id
                val barBrush = when {
                    mins <= 0 -> Brush.verticalGradient(listOf(emptyBarColor, emptyBarColor))
                    isSelected || point.isToday -> Brush.verticalGradient(listOf(InkNavy, InkNavyLight))
                    else -> Brush.verticalGradient(listOf(accentColor, accentColor.copy(alpha = 0.68f)))
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectPoint(point.id) }
                        .padding(vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .height(126.dp)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Text(
                                text = if (mins > 0) formatDurationShort(mins) else "",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.5.sp,
                                    fontWeight = if (isSelected || point.isToday) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isSelected || point.isToday) InkNavy else InkMuted,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Canvas(
                                modifier = Modifier
                                    .size(
                                        width = if (isSelected) 24.dp else 20.dp,
                                        height = (96f * animatedRatio).dp
                                    )
                            ) {
                                drawRoundRect(
                                    brush = barBrush,
                                    topLeft = Offset.Zero,
                                    size = Size(size.width, size.height),
                                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = point.shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = if (isSelected || point.isToday) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = if (isSelected || point.isToday) InkNavy else InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthlyTrendChart(
    points: List<StatsTrendPoint>,
    weekBuckets: List<StatsWeekBucket>,
    mode: StatsSliceMode,
    accentColor: Color
) {
    val maxMins = remember(points, mode) {
        points.maxOfOrNull { it.minutesForMode(mode) }?.coerceAtLeast(1) ?: 1
    }
    val hasAnyData = remember(points, mode) { points.any { it.minutesForMode(mode) > 0 } }
    val drawProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 480),
        label = "monthly_trend_progress"
    )
    val gridColor = SoftBorderBlue.copy(alpha = 0.55f)
    val peakColor = InkNavy
    val cardBg = CardWhite

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Daily Trend Curve across all days of the Jalali month (29/30/31)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .testTag("stats_monthly_trend_canvas")
        ) {
            val topPad = 14.dp.toPx()
            val bottomPad = 8.dp.toPx()
            val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
            val chartW = size.width.coerceAtLeast(1f)

            listOf(0f, 0.5f, 1f).forEach { level ->
                val y = topPad + chartH * (1f - level)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(chartW, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (points.isEmpty() || !hasAnyData) return@Canvas

            val stepX = if (points.size <= 1) 0f else chartW / (points.size - 1).toFloat()
            val coords = points.mapIndexed { idx, pt ->
                val mins = pt.minutesForMode(mode).toFloat()
                val frac = (mins / maxMins.toFloat()).coerceIn(0f, 1f) * drawProgress
                Offset(idx * stepX, topPad + chartH * (1f - frac))
            }

            val linePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 1 until coords.size) {
                    val prev = coords[i - 1]
                    val curr = coords[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }

            val areaPath = Path().apply {
                addPath(linePath)
                lineTo(coords.last().x, topPad + chartH)
                lineTo(coords.first().x, topPad + chartH)
                close()
            }

            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accentColor.copy(alpha = 0.34f), accentColor.copy(alpha = 0.02f)),
                    startY = topPad,
                    endY = topPad + chartH
                )
            )
            drawPath(
                path = linePath,
                color = accentColor,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Mark active points subtly, highlighting peak day
            val peakIdx = points.indices.maxByOrNull { points[it].minutesForMode(mode) } ?: -1
            coords.forEachIndexed { idx, offset ->
                val mins = points[idx].minutesForMode(mode)
                if (mins > 0) {
                    val isPeak = idx == peakIdx
                    drawCircle(
                        color = if (isPeak) peakColor else accentColor,
                        radius = if (isPeak) 5.dp.toPx() else 2.8.dp.toPx(),
                        center = offset
                    )
                    if (isPeak) {
                        drawCircle(
                            color = cardBg,
                            radius = 2.dp.toPx(),
                            center = offset
                        )
                    }
                }
            }
        }

        // Jalali day axis markers (1, 8, 15, 22, last)
        if (points.isNotEmpty()) {
            val lastIdx = points.lastIndex
            val axisLabels = listOf(0, 7, 14, 21, lastIdx)
                .distinct()
                .filter { it in points.indices }
                .map { JalaliCalendar.toPersianDigits(it + 1) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                axisLabels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = InkMuted
                    )
                }
            }
        }

        // Compact Week-of-Month Totals Rollup (هفته ۱ .. هفته ۴/۵)
        if (weekBuckets.isNotEmpty()) {
            HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.55f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                weekBuckets.forEach { bucket ->
                    val bucketMins = bucket.minutesForMode(mode)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (bucketMins > 0) SurfaceContainer else SurfaceLow,
                        border = BorderStroke(1.dp, SoftBorderBlue.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = bucket.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Medium),
                                color = InkMuted,
                                maxLines = 1
                            )
                            Text(
                                text = formatDurationShort(bucketMins),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (bucketMins > 0) InkNavy else InkMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

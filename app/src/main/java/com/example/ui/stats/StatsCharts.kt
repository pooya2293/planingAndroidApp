package com.example.ui.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.StackedBarChart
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.data.model.formatDurationShort
import com.example.ui.components.SketchBlockIconView
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.InkNavyLight
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow

@Composable
internal fun StatsChartTypeSelector(
    selectedType: StatsChartType,
    onSelectType: (StatsChartType) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceLow,
        border = BorderStroke(1.dp, SoftBorderBlue),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val options = listOf(
                Triple(StatsChartType.PERCENT_BAR, R.string.stats_chart_bars, Icons.Rounded.StackedBarChart to "stats_chart_bar"),
                Triple(StatsChartType.PIE, R.string.stats_chart_pie, Icons.Rounded.PieChart to "stats_chart_pie"),
                Triple(StatsChartType.COLUMN, R.string.stats_chart_columns, Icons.Rounded.BarChart to "stats_chart_column")
            )
            options.forEach { (type, labelRes, iconAndTag) ->
                val isSelected = selectedType == type
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) InkNavy else Color.Transparent,
                    animationSpec = tween(180),
                    label = "chart_type_bg"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) OnInkNavy else InkMuted,
                    animationSpec = tween(180),
                    label = "chart_type_fg"
                )
                val label = stringResource(labelRes)
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(bgColor)
                        .semantics { selected = isSelected }
                        .testTag(iconAndTag.second)
                        .clickable { onSelectType(type) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = iconAndTag.first,
                            contentDescription = label,
                            tint = fgColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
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
}

@Composable
internal fun StatsPercentageBarChart(
    items: List<StatsSliceItem>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stats_percent_bar_chart"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items.forEach { item ->
            val targetFraction = (item.percentOfTotal / 100f).coerceIn(0f, 1f)
            val animatedFraction by animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
                label = "percent_bar_${item.id}"
            )
            val barColor = Color(item.fillHex)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(barColor.copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center
                    ) {
                        SketchBlockIconView(
                            icon = item.icon,
                            size = 15.dp,
                            tint = InkNavyLight
                        )
                    }
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatDurationShort(item.minutes),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = InkMuted
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = barColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = StatsAnalyticsEngine.formatPercent(item.percentOfTotal),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            ),
                            color = InkNavy,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(SurfaceContainer)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedFraction.coerceAtLeast(0.03f))
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(barColor.copy(alpha = 0.78f), barColor)
                                )
                            )
                    )
                }
            }
        }
    }
}

@Composable
internal fun StatsPieChart(
    items: List<StatsSliceItem>,
    totalMinutes: Int,
    centerSubtitle: String,
    modifier: Modifier = Modifier
) {
    var selectedItemId by remember(items) { mutableStateOf<String?>(null) }
    val activeItem = items.firstOrNull { it.id == selectedItemId }
    val sweepProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 520),
        label = "pie_sweep_progress"
    )
    val trackColor = SurfaceContainer
    val dividerColor = CardWhite

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stats_pie_chart"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier.size(216.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(204.dp)) {
                val strokeWidth = 34.dp.toPx()
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                )

                var startAngle = -90f
                val gapDeg = if (items.size > 1) 2.2f else 0f
                val totalGap = gapDeg * items.size
                val availableDeg = (360f - totalGap).coerceAtLeast(1f)

                items.forEach { item ->
                    val rawSweep = (item.percentOfTotal / 100f) * availableDeg * sweepProgress
                    val isSelected = selectedItemId == item.id
                    val sliceStroke = if (isSelected) strokeWidth + 6.dp.toPx() else strokeWidth
                    val sliceOffset = if (isSelected) -3.dp.toPx() else 0f
                    val drawColor = Color(item.fillHex).let { c ->
                        if (selectedItemId != null && !isSelected) c.copy(alpha = 0.42f) else c
                    }

                    if (rawSweep > 0.5f) {
                        drawArc(
                            color = drawColor,
                            startAngle = startAngle,
                            sweepAngle = rawSweep,
                            useCenter = false,
                            topLeft = Offset(topLeft.x + sliceOffset, topLeft.y + sliceOffset),
                            size = Size(arcSize.width - sliceOffset * 2f, arcSize.height - sliceOffset * 2f),
                            style = Stroke(width = sliceStroke, cap = StrokeCap.Butt)
                        )
                    }
                    startAngle += rawSweep + gapDeg
                }

                // Subtle inner hairline ring for crisp sketchbook polish
                val innerRadius = (arcSize.minDimension - strokeWidth) / 2f - 4.dp.toPx()
                if (innerRadius > 0f) {
                    drawCircle(
                        color = dividerColor.copy(alpha = 0.65f),
                        radius = innerRadius,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            }

            // Dynamic Center Readout
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 36.dp)
            ) {
                if (activeItem != null) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(activeItem.fillHex).copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center
                    ) {
                        SketchBlockIconView(
                            icon = activeItem.icon,
                            size = 14.dp,
                            tint = InkNavyLight
                        )
                    }
                    Text(
                        text = StatsAnalyticsEngine.formatPercent(activeItem.percentOfTotal),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                    Text(
                        text = activeItem.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = InkNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = formatDurationShort(activeItem.minutes),
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                } else {
                    Text(
                        text = formatDurationShort(totalMinutes),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                    Text(
                        text = centerSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Interactive Legend Chips
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items.forEach { item ->
                val isSelected = selectedItemId == item.id
                val sliceColor = Color(item.fillHex)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) SurfaceContainer else SurfaceLow.copy(alpha = 0.65f))
                        .clickable {
                            selectedItemId = if (isSelected) null else item.id
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(sliceColor)
                    )
                    SketchBlockIconView(
                        icon = item.icon,
                        size = 15.dp,
                        tint = InkNavyLight
                    )
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = InkNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatDurationShort(item.minutes),
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    Text(
                        text = StatsAnalyticsEngine.formatPercent(item.percentOfTotal),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                }
            }
        }
    }
}

@Composable
internal fun StatsColumnChart(
    items: List<StatsSliceItem>,
    modifier: Modifier = Modifier
) {
    val maxMinutes = remember(items) { items.maxOfOrNull { it.minutes }?.coerceAtLeast(1) ?: 1 }
    var selectedItemId by remember(items) { mutableStateOf<String?>(null) }
    val activeItem = items.firstOrNull { it.id == selectedItemId }
    val gridColor = SoftBorderBlue.copy(alpha = 0.55f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stats_column_chart"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeItem != null) {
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(activeItem.fillHex).copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center
                    ) {
                        SketchBlockIconView(icon = activeItem.icon, size = 14.dp, tint = InkNavyLight)
                    }
                    Text(
                        text = activeItem.label,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${formatDurationShort(activeItem.minutes)} • ${StatsAnalyticsEngine.formatPercent(activeItem.percentOfTotal)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkMuted
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle horizontal reference gridlines
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .padding(top = 22.dp)
            ) {
                val levels = listOf(0f, 0.33f, 0.66f, 1f)
                levels.forEach { level ->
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
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.Bottom
            ) {
                items.forEach { item ->
                    val ratio = (item.minutes.toFloat() / maxMinutes.toFloat()).coerceIn(0.06f, 1f)
                    val animatedHeightRatio by animateFloatAsState(
                        targetValue = ratio,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.8f),
                        label = "col_height_${item.id}"
                    )
                    val isSelected = selectedItemId == item.id
                    val colColor = Color(item.fillHex)

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                selectedItemId = if (isSelected) null else item.id
                            }
                            .padding(vertical = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .height(150.dp)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = formatDurationShort(item.minutes),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) InkNavy else InkMuted,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Canvas(
                                    modifier = Modifier
                                        .width(if (isSelected) 34.dp else 28.dp)
                                        .height((120f * animatedHeightRatio).dp)
                                ) {
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                colColor,
                                                colColor.copy(alpha = 0.68f)
                                            )
                                        ),
                                        topLeft = Offset.Zero,
                                        size = Size(size.width, size.height),
                                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) colColor.copy(alpha = 0.36f)
                                    else colColor.copy(alpha = 0.20f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            SketchBlockIconView(
                                icon = item.icon,
                                size = 14.dp,
                                tint = InkNavyLight
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (isSelected) InkNavy else InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun StatsStackedAllocationStrip(
    items: List<StatsSliceItem>,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val trackBg = SurfaceContainer
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
            .background(trackBg),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items.forEach { item ->
            val weight = item.percentOfTotal.coerceAtLeast(1f)
            Box(
                modifier = Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(item.fillHex))
            )
        }
    }
}

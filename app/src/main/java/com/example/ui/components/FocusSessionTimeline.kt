package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.focus.FocusIntervalKind
import com.example.data.focus.FocusTimelineSegment
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.ProgressBlueEnd
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val focusClockTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

internal fun formatWallClockTime(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalTime().format(focusClockTimeFormatter)

internal fun formatPauseDurationCompact(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        m > 0 && sec > 0 -> "${m}m ${sec}s"
        m > 0 -> "${m}m"
        else -> "${sec}s"
    }
}

/**
 * Segmented chronological Focus Mode timeline bar showing active focus periods as solid
 * navy-to-blue segments and paused intervals as visually cut-out hatched gap sections.
 */
@Composable
internal fun FocusSegmentedTimelineBar(
    segments: List<FocusTimelineSegment>,
    isPaused: Boolean,
    totalPausedSeconds: Int,
    modifier: Modifier = Modifier
) {
    val description = buildString {
        append("Focus timeline with ")
        val focusCount = segments.count { it.kind == FocusIntervalKind.FOCUS }
        val pauseCount = segments.count { it.kind == FocusIntervalKind.PAUSE }
        append("$focusCount focus segments and $pauseCount paused gaps")
        if (isPaused) append(". Currently paused")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = description }
            .testTag("focus_timeline_bar"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            val trackH = 8.dp.toPx()
            val trackTop = (size.height - trackH) / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            // Remaining planned duration base track
            drawRoundRect(
                color = SurfaceContainer,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackH),
                cornerRadius = corner
            )

            val focusBrush = Brush.horizontalGradient(
                colors = listOf(InkNavy, ProgressBlueEnd),
                startX = 0f,
                endX = size.width.coerceAtLeast(1f)
            )
            val gapPx = 1.5.dp.toPx()
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
            val hatchStep = 5.dp.toPx()

            segments.forEach { seg ->
                val rawStart = seg.fractionStart.coerceIn(0f, 1f) * size.width
                val rawEnd = seg.fractionEnd.coerceIn(seg.fractionStart, 1f) * size.width
                val segWidth = (rawEnd - rawStart).coerceAtLeast(if (seg.isOngoing) 3.dp.toPx() else 0f)
                if (segWidth <= 0.5f) return@forEach

                val drawLeft = (rawStart + if (rawStart > 0f) gapPx / 2f else 0f)
                    .coerceIn(0f, (size.width - 1f).coerceAtLeast(0f))
                val drawWidth = (segWidth - gapPx).coerceAtLeast(2.dp.toPx())
                    .coerceAtMost((size.width - drawLeft).coerceAtLeast(0f))
                if (drawWidth <= 0.5f) return@forEach

                when (seg.kind) {
                    FocusIntervalKind.FOCUS -> {
                        drawRoundRect(
                            brush = focusBrush,
                            topLeft = Offset(drawLeft, trackTop),
                            size = Size(drawWidth, trackH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }
                    FocusIntervalKind.PAUSE -> {
                        // Cut-out white/paper gap with subtle diagonal hatching and dashed outline
                        val bgTint = if (seg.isOngoing && isPaused) {
                            SoftBorderBlue.copy(alpha = 0.28f)
                        } else {
                            Color.White.copy(alpha = 0.92f)
                        }
                        val outlineColor = if (seg.isOngoing && isPaused) {
                            InkNavy.copy(alpha = 0.58f)
                        } else {
                            InkMuted.copy(alpha = 0.50f)
                        }
                        drawRoundRect(
                            color = bgTint,
                            topLeft = Offset(drawLeft, trackTop),
                            size = Size(drawWidth, trackH),
                            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                        )
                        clipRect(
                            left = drawLeft,
                            top = trackTop,
                            right = drawLeft + drawWidth,
                            bottom = trackTop + trackH
                        ) {
                            var x = drawLeft - trackH
                            while (x < drawLeft + drawWidth + trackH) {
                                drawLine(
                                    color = outlineColor.copy(alpha = 0.40f),
                                    start = Offset(x, trackTop + trackH),
                                    end = Offset(x + trackH, trackTop),
                                    strokeWidth = 1.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                                x += hatchStep
                            }
                        }
                        drawRoundRect(
                            color = outlineColor,
                            topLeft = Offset(drawLeft, trackTop),
                            size = Size(drawWidth, trackH),
                            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx(), pathEffect = dashEffect)
                        )
                    }
                }
            }
        }

        if (totalPausedSeconds > 0 || isPaused) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPaused) "Paused interval in progress" else "Includes paused gaps",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPaused) InkNavy else InkMuted,
                    fontWeight = if (isPaused) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.testTag("focus_pause_timeline_hint")
                )
                Text(
                    text = "Paused ${formatPauseDurationCompact(totalPausedSeconds)}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = InkMuted,
                    modifier = Modifier.testTag("focus_total_paused_text")
                )
            }
        }
    }
}

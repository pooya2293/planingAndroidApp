package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ScheduleBlock
import com.example.data.model.minsToHHMM
import com.example.data.repository.DragConflictResolver
import com.example.data.repository.DropConflictResolution
import com.example.data.repository.PendingDropConflict
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteCoral
import com.example.ui.theme.PaperCream
import com.example.ui.theme.PaperRule
import com.example.ui.theme.PastelAmber
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun ScheduleConflictDialog(
    conflict: PendingDropConflict,
    minBound: Int,
    maxBound: Int,
    allBlocksInPeriod: List<ScheduleBlock>,
    onResolve: (DropConflictResolution) -> Unit,
    onCancel: () -> Unit
) {
    val dropStart = minsToHHMM(conflict.targetStartMins)
    val dropEnd = minsToHHMM(conflict.targetEndMins)
    val firstUnder = conflict.overlappedBlocks.firstOrNull()
    val underLabel = when (conflict.overlappedBlocks.size) {
        0 -> "another block"
        1 -> conflict.overlappedBlocks.first().label
        else -> "${conflict.overlappedBlocks.first().label} + ${conflict.overlappedBlocks.size - 1} more"
    }
    val underColor = firstUnder?.fillColor ?: PastelAmber
    val draggedColor = conflict.draggedBlock.fillColor

    val splitDesc = DragConflictResolver.describeSplitOutcome(conflict)
    val moveDesc = DragConflictResolver.describeMoveOutcome(
        conflict = conflict,
        minBound = minBound,
        maxBound = maxBound,
        allBlocksInPeriod = allBlocksInPeriod
    )

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .testTag("schedule_conflict_dialog"),
            shape = RoundedCornerShape(28.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = PastelAmber.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, SoftBorderBlue),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "Schedule overlap",
                                tint = InkNavy,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Time Slot Overlap",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy
                        )
                        Text(
                            text = "\"${conflict.draggedBlock.label}\" ($dropStart–$dropEnd) overlaps \"$underLabel\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Option 1: Split Underlying Activity
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceLow,
                    border = BorderStroke(1.dp, SoftBorderBlue)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCut,
                                    contentDescription = null,
                                    tint = InkNavy,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "1. Split Underlying Activity",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = InkNavy
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = MatteCoral.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "Cut in place",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkNavy,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        SplitConflictGifPreview(
                            draggedLabel = conflict.draggedBlock.label,
                            underLabel = firstUnder?.label ?: "Existing",
                            draggedColor = draggedColor,
                            underColor = underColor
                        )

                        Text(
                            text = splitDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = InkNavy.copy(alpha = 0.85f)
                        )

                        Button(
                            onClick = { onResolve(DropConflictResolution.SPLIT_UNDERLYING) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("conflict_resolve_split"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PastelAmber,
                                contentColor = InkNavy
                            ),
                            border = BorderStroke(1.5.dp, InkNavy)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCut,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = "Split & Place Here",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                // Option 2: Move / Swap Underlying Activity
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceLow,
                    border = BorderStroke(1.dp, SoftBorderBlue)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    tint = InkNavy,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "2. Move Right Next To It",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = InkNavy
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = SkyAccent.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "Side by side",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkNavy,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        MoveConflictGifPreview(
                            draggedLabel = conflict.draggedBlock.label,
                            underLabel = firstUnder?.label ?: "Existing",
                            draggedColor = draggedColor,
                            underColor = underColor
                        )

                        Text(
                            text = moveDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = InkNavy.copy(alpha = 0.85f)
                        )

                        Button(
                            onClick = { onResolve(DropConflictResolution.MOVE_UNDERLYING) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("conflict_resolve_move"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = InkNavy,
                                contentColor = OnInkNavy
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = "Move / Swap Activity",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                // Cancel Drop
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("conflict_resolve_cancel"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.4.dp, InkNavy.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = InkNavy)
                ) {
                    Text(
                        text = "Cancel & Keep Original Time",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitConflictGifPreview(
    draggedLabel: String,
    underLabel: String,
    draggedColor: Color,
    underColor: Color
) {
    val transition = rememberInfiniteTransition(label = "split_gif")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "split_loop"
    )
    val textMeasurer = rememberTextMeasurer()
    val shortDragged = draggedLabel.take(8)
    val shortUnder = underLabel.take(10)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(106.dp),
        shape = RoundedCornerShape(16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue)
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(106.dp)) {
            val w = size.width
            val h = size.height
            drawTimelineStageGrid(w, h)

            val trackLeft = w * 0.06f
            val trackWidth = w * 0.88f
            val trackTop = h * 0.56f
            val blockH = h * 0.30f

            // Track background
            drawRoundRect(
                color = PaperRule.copy(alpha = 0.45f),
                topLeft = Offset(trackLeft, trackTop),
                size = Size(trackWidth, blockH),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            )

            // Phase caption badge inside stage
            val caption = when {
                t < 0.30f -> "1. Drop on top"
                t < 0.56f -> "2. Slice both sides"
                else -> "3. Split into 2 parts"
            }
            drawStageStepPill(textMeasurer, caption, w)

            // Phases:
            // 0.00..0.30: dragged block glides down onto middle [0.40..0.60] of underlying block [0.16..0.84]
            // 0.30..0.56: cut lines & sparks flash at 0.40 and 0.60
            // 0.56..0.82: left piece shifts outward to [0.10..0.36], right piece to [0.64..0.90]
            // 0.82..1.00: hold clean split result
            val dropFrac = easeOutCubic(((t - 0.04f) / 0.24f).coerceIn(0f, 1f))
            val splitFrac = easeOutCubic(((t - 0.54f) / 0.26f).coerceIn(0f, 1f))
            val cutFlash = if (t in 0.28f..0.62f) {
                (0.55f + 0.45f * sin(((t - 0.28f) / 0.34f) * PI * 4).toFloat()).coerceIn(0f, 1f)
            } else 0f

            if (splitFrac <= 0.02f) {
                // Single intact underlying block before split
                val uX = trackLeft + trackWidth * 0.16f
                val uW = trackWidth * 0.68f
                drawAnimatedBlock(
                    textMeasurer = textMeasurer,
                    label = shortUnder,
                    color = underColor,
                    left = uX,
                    top = trackTop,
                    width = uW,
                    height = blockH
                )
            } else {
                // Splitting outward into Left + Right pieces
                val leftStartX = trackLeft + trackWidth * lerp(0.16f, 0.10f, splitFrac)
                val leftEndX = trackLeft + trackWidth * lerp(0.40f, 0.37f, splitFrac)
                drawAnimatedBlock(
                    textMeasurer = textMeasurer,
                    label = "${shortUnder.take(5)} 1",
                    color = underColor,
                    left = leftStartX,
                    top = trackTop,
                    width = leftEndX - leftStartX,
                    height = blockH
                )

                val rightStartX = trackLeft + trackWidth * lerp(0.60f, 0.63f, splitFrac)
                val rightEndX = trackLeft + trackWidth * lerp(0.84f, 0.90f, splitFrac)
                drawAnimatedBlock(
                    textMeasurer = textMeasurer,
                    label = "${shortUnder.take(5)} 2",
                    color = underColor,
                    left = rightStartX,
                    top = trackTop,
                    width = rightEndX - rightStartX,
                    height = blockH
                )
            }

            // Dragged block dropping smoothly from above onto [0.40..0.60]
            val dragX = trackLeft + trackWidth * lerp(0.24f, 0.40f, dropFrac)
            val dragY = lerp(h * 0.14f, trackTop, dropFrac)
            val dragW = trackWidth * 0.20f
            drawAnimatedBlock(
                textMeasurer = textMeasurer,
                label = shortDragged,
                color = draggedColor,
                left = dragX,
                top = dragY,
                width = dragW,
                height = blockH,
                elevated = dropFrac < 0.98f
            )

            // Animated cut beams & mini scissors spark at cut edges
            if (cutFlash > 0.01f) {
                val leftCutX = trackLeft + trackWidth * 0.40f
                val rightCutX = trackLeft + trackWidth * 0.60f
                val beamTop = trackTop - 10.dp.toPx()
                val beamBottom = trackTop + blockH + 8.dp.toPx()
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))

                listOf(leftCutX, rightCutX).forEach { cx ->
                    drawLine(
                        color = MatteCoral.copy(alpha = cutFlash),
                        start = Offset(cx, beamTop),
                        end = Offset(cx, beamBottom),
                        strokeWidth = 2.2.dp.toPx(),
                        pathEffect = dash,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = MatteCoral.copy(alpha = cutFlash),
                        radius = 4.dp.toPx(),
                        center = Offset(cx, beamTop)
                    )
                }
            }
        }
    }
}

@Composable
private fun MoveConflictGifPreview(
    draggedLabel: String,
    underLabel: String,
    draggedColor: Color,
    underColor: Color
) {
    val transition = rememberInfiniteTransition(label = "move_gif")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "move_loop"
    )
    val textMeasurer = rememberTextMeasurer()
    val shortDragged = draggedLabel.take(8)
    val shortUnder = underLabel.take(9)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(106.dp),
        shape = RoundedCornerShape(16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue)
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(106.dp)) {
            val w = size.width
            val h = size.height
            drawTimelineStageGrid(w, h)

            val trackLeft = w * 0.06f
            val trackWidth = w * 0.88f
            val trackTop = h * 0.56f
            val blockH = h * 0.30f

            drawRoundRect(
                color = PaperRule.copy(alpha = 0.45f),
                topLeft = Offset(trackLeft, trackTop),
                size = Size(trackWidth, blockH),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            )

            val caption = when {
                t < 0.36f -> "1. Drop onto slot"
                t < 0.74f -> "2. Slide next to it"
                else -> "3. Side-by-side!"
            }
            drawStageStepPill(textMeasurer, caption, w)

            // Phases:
            // 0.04..0.38: dragged arcs from [0.06..0.28] -> [0.36..0.58] (onto underlying [0.36..0.64])
            // 0.34..0.72: underlying slides smoothly right next to dragged -> [0.59..0.87]
            // 0.72..1.00: hold side-by-side result [0.36..0.58] + [0.59..0.87]
            val dragFrac = easeInOutCubic(((t - 0.04f) / 0.34f).coerceIn(0f, 1f))
            val moveFrac = easeInOutCubic(((t - 0.34f) / 0.38f).coerceIn(0f, 1f))

            // Draw dashed trajectory arcs showing drag & adjacent slide
            if (t in 0.04f..0.74f) {
                val arcAlpha = if (t < 0.55f) 0.78f else (1f - (t - 0.55f) / 0.19f).coerceIn(0f, 1f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                val dragArc = Path().apply {
                    moveTo(trackLeft + trackWidth * 0.17f, trackTop - 3.dp.toPx())
                    quadraticTo(
                        trackLeft + trackWidth * 0.32f,
                        h * 0.20f,
                        trackLeft + trackWidth * 0.47f,
                        trackTop - 3.dp.toPx()
                    )
                }
                drawPath(
                    path = dragArc,
                    color = InkNavy.copy(alpha = arcAlpha * 0.55f),
                    style = Stroke(width = 1.6.dp.toPx(), pathEffect = dash, cap = StrokeCap.Round)
                )

                if (t >= 0.30f) {
                    val pushY = trackTop + blockH + 7.dp.toPx()
                    val x1 = trackLeft + trackWidth * 0.50f
                    val x2 = trackLeft + trackWidth * 0.74f
                    drawLine(
                        color = SkyAccent.copy(alpha = arcAlpha),
                        start = Offset(x1, pushY),
                        end = Offset(x2, pushY),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = SkyAccent.copy(alpha = arcAlpha),
                        start = Offset(x2 - 5.dp.toPx(), pushY - 4.dp.toPx()),
                        end = Offset(x2, pushY),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = SkyAccent.copy(alpha = arcAlpha),
                        start = Offset(x2 - 5.dp.toPx(), pushY + 4.dp.toPx()),
                        end = Offset(x2, pushY),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Underlying block sliding smoothly immediately to the right edge [0.59..0.87]
            val underXFrac = lerp(0.36f, 0.59f, moveFrac)
            drawAnimatedBlock(
                textMeasurer = textMeasurer,
                label = shortUnder,
                color = underColor,
                left = trackLeft + trackWidth * underXFrac,
                top = trackTop,
                width = trackWidth * 0.28f,
                height = blockH,
                elevated = moveFrac in 0.05f..0.95f
            )

            // Dragged block arching smoothly over into [0.36..0.58]
            val dragXFrac = lerp(0.06f, 0.36f, dragFrac)
            val dragLift = sin(dragFrac * PI).toFloat() * (h * 0.28f)
            drawAnimatedBlock(
                textMeasurer = textMeasurer,
                label = shortDragged,
                color = draggedColor,
                left = trackLeft + trackWidth * dragXFrac,
                top = trackTop - dragLift,
                width = trackWidth * 0.22f,
                height = blockH,
                elevated = dragFrac in 0.03f..0.97f
            )

            // Subtle seam glow showing edge-to-edge placement
            if (t >= 0.74f) {
                val pulse = 1f - ((t - 0.74f) / 0.26f).coerceIn(0f, 1f) * 0.4f
                val seamX = trackLeft + trackWidth * 0.585f
                drawLine(
                    color = SkyAccent.copy(alpha = pulse),
                    start = Offset(seamX, trackTop - 5.dp.toPx()),
                    end = Offset(seamX, trackTop + blockH + 5.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

private fun DrawScope.drawTimelineStageGrid(w: Float, h: Float) {
    val lineGap = 14.dp.toPx()
    var y = lineGap
    while (y < h) {
        drawLine(
            color = PaperRule.copy(alpha = 0.6f),
            start = Offset(0f, y),
            end = Offset(w, y),
            strokeWidth = 1f
        )
        y += lineGap
    }
}

private fun DrawScope.drawStageStepPill(
    textMeasurer: TextMeasurer,
    text: String,
    stageWidth: Float
) {
    val result = textMeasurer.measure(
        text = text,
        style = TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = InkNavy
        )
    )
    val padH = 8.dp.toPx()
    val padV = 3.dp.toPx()
    val pillW = result.size.width + padH * 2
    val pillH = result.size.height + padV * 2
    val left = stageWidth - pillW - 8.dp.toPx()
    val top = 7.dp.toPx()
    drawRoundRect(
        color = PaperCream.copy(alpha = 0.94f),
        topLeft = Offset(left, top),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
    )
    drawRoundRect(
        color = InkNavy.copy(alpha = 0.45f),
        topLeft = Offset(left, top),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
        style = Stroke(width = 1.dp.toPx())
    )
    drawText(
        textLayoutResult = result,
        topLeft = Offset(left + padH, top + padV)
    )
}

private fun DrawScope.drawAnimatedBlock(
    textMeasurer: TextMeasurer,
    label: String,
    color: Color,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    elevated: Boolean = false
) {
    if (width <= 2f) return
    val radius = 8.dp.toPx()
    if (elevated) {
        drawRoundRect(
            color = InkNavy.copy(alpha = 0.16f),
            topLeft = Offset(left + 2.dp.toPx(), top + 3.dp.toPx()),
            size = Size(width, height),
            cornerRadius = CornerRadius(radius, radius)
        )
    }
    drawRoundRect(
        color = color.copy(alpha = 0.92f),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(radius, radius)
    )
    drawRoundRect(
        color = InkNavy,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(radius, radius),
        style = Stroke(
            width = (if (elevated) 2.dp else 1.4.dp).toPx(),
            join = StrokeJoin.Round
        )
    )

    val measured = textMeasurer.measure(
        text = label,
        style = TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = InkNavy
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    if (measured.size.width <= width - 6.dp.toPx()) {
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                x = left + (width - measured.size.width) / 2f,
                y = top + (height - measured.size.height) / 2f
            )
        )
    }
}

private fun lerp(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction

private fun easeOutCubic(x: Float): Float {
    val inv = 1f - x.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

private fun easeInOutCubic(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return if (c < 0.5f) 4f * c * c * c else {
        val f = -2f * c + 2f
        1f - (f * f * f) / 2f
    }
}

@Composable
fun ScheduleStatusBanner(
    message: String?,
    canUndo: Boolean,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (message != null) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .widthIn(max = 460.dp)
                    .testTag("schedule_status_banner"),
                shape = RoundedCornerShape(22.dp),
                color = InkNavy,
                border = BorderStroke(1.2.dp, PaperCream.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = 14.dp,
                        end = if (canUndo) 8.dp else 14.dp,
                        top = 6.dp,
                        bottom = 6.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = OnInkNavy,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (canUndo) {
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onUndo)
                                .testTag("banner_undo_button"),
                            shape = CircleShape,
                            color = PastelAmber,
                            border = BorderStroke(1.dp, PaperCream)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                                    contentDescription = "Undo schedule change",
                                    tint = InkNavy,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Undo",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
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

package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.BlockIcon
import com.example.data.model.QuickLogKind
import com.example.data.model.WeatherCondition
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteCoral
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.PastelAmber
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.PastelSky
import com.example.ui.theme.SkyAccent

/**
 * Hand-drawn Sketchbook iconography matching the exact SVG paths in the Stitch design.
 */
object SketchDraw {

    fun DrawScope.drawFlame(
        center: Offset,
        scale: Float,
        fillColor: Color,
        strokeColor: Color = InkNavy,
        strokeWidth: Float = 1.7f * scale
    ) {
        val s = scale
        val path = Path().apply {
            moveTo(center.x + 0f * s, center.y - 10f * s)
            cubicTo(center.x + 1.5f * s, center.y - 6.5f * s, center.x + 5f * s, center.y - 4.5f * s, center.x + 5f * s, center.y + 0f * s)
            arcTo(
                Rect(center.x - 5f * s, center.y - 5f * s, center.x + 5f * s, center.y + 5f * s),
                0f, 180f, false
            )
            cubicTo(center.x - 5f * s, center.y - 2.5f * s, center.x - 3.8f * s, center.y - 4.5f * s, center.x - 2.5f * s, center.y - 6f * s)
            cubicTo(center.x - 2.3f * s, center.y - 4.2f * s, center.x - 1.3f * s, center.y - 3.2f * s, center.x - 0.5f * s, center.y - 3f * s)
            cubicTo(center.x - 0.2f * s, center.y - 5.5f * s, center.x - 0.4f * s, center.y - 7.8f * s, center.x + 0f * s, center.y - 10f * s)
            close()
        }
        drawPath(path, color = fillColor)
        drawPath(path, color = strokeColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    fun DrawScope.drawCoin(center: Offset, scale: Float, strokeColor: Color = InkNavy) {
        val r = 8.5f * scale
        drawCircle(color = PastelAmber.copy(alpha = 0.8f), radius = r, center = center)
        drawCircle(color = strokeColor, radius = r, center = center, style = Stroke(width = 1.7f * scale))
        drawLine(
            color = strokeColor,
            start = Offset(center.x, center.y - 4.5f * scale),
            end = Offset(center.x, center.y + 4.5f * scale),
            strokeWidth = 1.4f * scale,
            cap = StrokeCap.Round
        )
        val dollar = Path().apply {
            moveTo(center.x + 2.2f * scale, center.y - 2.5f * scale)
            cubicTo(center.x + 2.2f * scale, center.y - 3.6f * scale, center.x - 2.2f * scale, center.y - 3.6f * scale, center.x - 2.2f * scale, center.y - 2.2f * scale)
            cubicTo(center.x - 2.2f * scale, center.y - 0.8f * scale, center.x + 2.2f * scale, center.y - 0.4f * scale, center.x + 2.2f * scale, center.y + 1.4f * scale)
            cubicTo(center.x + 2.2f * scale, center.y + 2.8f * scale, center.x - 2.2f * scale, center.y + 2.8f * scale, center.x - 2.2f * scale, center.y + 1.5f * scale)
        }
        drawPath(dollar, color = strokeColor, style = Stroke(width = 1.4f * scale, cap = StrokeCap.Round))
    }

    fun DrawScope.drawProtein(center: Offset, scale: Float, strokeColor: Color = InkNavy) {
        val s = scale
        val p = Path().apply {
            moveTo(center.x - 4.5f * s, center.y + 5.5f * s)
            cubicTo(center.x - 6.5f * s, center.y + 5.5f * s, center.x - 8f * s, center.y + 4f * s, center.x - 8f * s, center.y + 1.5f * s)
            cubicTo(center.x - 8f * s, center.y - 2f * s, center.x - 5f * s, center.y - 5.5f * s, center.x - 2f * s, center.y - 7f * s)
            cubicTo(center.x - 1f * s, center.y - 7.5f * s, center.x + 0.5f * s, center.y - 7.2f * s, center.x + 0.5f * s, center.y - 6f * s)
            cubicTo(center.x + 0.5f * s, center.y - 5f * s, center.x - 0.3f * s, center.y - 4.2f * s, center.x - 1f * s, center.y - 3.7f * s)
            cubicTo(center.x + 0.5f * s, center.y - 4f * s, center.x + 2.5f * s, center.y - 3.3f * s, center.x + 3.5f * s, center.y - 1.7f * s)
            cubicTo(center.x + 4.7f * s, center.y + 0.1f * s, center.x + 4.3f * s, center.y + 2.5f * s, center.x + 2.7f * s, center.y + 3.8f * s)
            cubicTo(center.x + 0.9f * s, center.y + 5.3f * s, center.x - 2f * s, center.y + 5.5f * s, center.x - 4.5f * s, center.y + 5.5f * s)
            close()
        }
        drawPath(p, color = PastelSky.copy(alpha = 0.35f))
        drawPath(p, color = strokeColor, style = Stroke(width = 1.7f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val inner = Path().apply {
            moveTo(center.x - 2f * s, center.y + 1f * s)
            quadraticTo(center.x - 0.3f * s, center.y - 0.2f * s, center.x + 1.5f * s, center.y + 1f * s)
        }
        drawPath(inner, color = strokeColor, style = Stroke(width = 1.5f * s, cap = StrokeCap.Round))
    }

    fun DrawScope.drawWaterDrop(center: Offset, scale: Float, fillColor: Color = PastelSky, strokeColor: Color = InkNavy) {
        val s = scale
        val p = Path().apply {
            moveTo(center.x, center.y - 9f * s)
            cubicTo(center.x, center.y - 9f * s, center.x - 6.5f * s, center.y - 1f * s, center.x - 6.5f * s, center.y + 3.5f * s)
            arcTo(
                Rect(center.x - 6.5f * s, center.y - 3f * s, center.x + 6.5f * s, center.y + 10f * s),
                180f, -180f, false
            )
            cubicTo(center.x + 6.5f * s, center.y - 1f * s, center.x, center.y - 9f * s, center.x, center.y - 9f * s)
            close()
        }
        drawPath(p, color = fillColor)
        drawPath(p, color = strokeColor, style = Stroke(width = 1.7f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    fun DrawScope.drawCoffeeCup(center: Offset, scale: Float, strokeColor: Color = InkNavy) {
        val s = scale
        val cup = Path().apply {
            moveTo(center.x - 6f * s, center.y - 2f * s)
            lineTo(center.x + 4f * s, center.y - 2f * s)
            lineTo(center.x + 4f * s, center.y + 3f * s)
            arcTo(Rect(center.x - 6f * s, center.y - 1f * s, center.x + 4f * s, center.y + 7.5f * s), 0f, 180f, false)
            close()
        }
        drawPath(cup, color = PastelPeriwinkle.copy(alpha = 0.35f))
        drawPath(cup, color = strokeColor, style = Stroke(width = 1.7f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val handle = Path().apply {
            moveTo(center.x + 4f * s, center.y - 0.5f * s)
            lineTo(center.x + 6f * s, center.y - 0.5f * s)
            arcTo(Rect(center.x + 4f * s, center.y - 0.5f * s, center.x + 8f * s, center.y + 3.2f * s), -90f, 180f, false)
            lineTo(center.x + 4f * s, center.y + 3.2f * s)
        }
        drawPath(handle, color = strokeColor, style = Stroke(width = 1.6f * s, cap = StrokeCap.Round))
        // Steam lines
        drawLine(strokeColor, Offset(center.x - 2.5f * s, center.y - 4.5f * s), Offset(center.x - 2f * s, center.y - 7.5f * s), strokeWidth = 1.3f * s, cap = StrokeCap.Round)
        drawLine(strokeColor, Offset(center.x + 1f * s, center.y - 4.5f * s), Offset(center.x + 1.5f * s, center.y - 7.5f * s), strokeWidth = 1.3f * s, cap = StrokeCap.Round)
    }

    fun DrawScope.drawNoSmoke(center: Offset, scale: Float, strokeColor: Color = InkNavy) {
        val s = scale
        drawCircle(color = strokeColor, radius = 8.5f * s, center = center, style = Stroke(width = 1.7f * s))
        drawLine(strokeColor, Offset(center.x - 5.2f * s, center.y + 1f * s), Offset(center.x + 5.2f * s, center.y + 1f * s), strokeWidth = 1.7f * s, cap = StrokeCap.Round)
        drawLine(strokeColor, Offset(center.x - 5.8f * s, center.y - 5.8f * s), Offset(center.x + 5.8f * s, center.y + 5.8f * s), strokeWidth = 1.7f * s, cap = StrokeCap.Round)
    }

    fun DrawScope.drawCigarette(center: Offset, scale: Float, strokeColor: Color = InkNavy) {
        val s = scale
        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(center.x - 10f * s, center.y + 2f * s),
            size = Size(20f * s, 4f * s),
            cornerRadius = CornerRadius(1f * s, 1f * s),
            style = Stroke(width = 1.6f * s)
        )
        drawLine(strokeColor, Offset(center.x - 5f * s, center.y + 2f * s), Offset(center.x - 5f * s, center.y + 6f * s), strokeWidth = 1.5f * s)
        val smoke1 = Path().apply {
            moveTo(center.x + 7f * s, center.y - 1f * s)
            cubicTo(center.x + 7f * s, center.y - 3f * s, center.x + 9f * s, center.y - 3.5f * s, center.x + 9f * s, center.y - 5.5f * s)
        }
        val smoke2 = Path().apply {
            moveTo(center.x + 10.5f * s, center.y - 1f * s)
            cubicTo(center.x + 10.5f * s, center.y - 3f * s, center.x + 12f * s, center.y - 3.5f * s, center.x + 12f * s, center.y - 5.5f * s)
        }
        drawPath(smoke1, color = strokeColor, style = Stroke(width = 1.5f * s, cap = StrokeCap.Round))
        drawPath(smoke2, color = strokeColor, style = Stroke(width = 1.5f * s, cap = StrokeCap.Round))
    }

    private val parsedPathCache = java.util.concurrent.ConcurrentHashMap<String, Path>()

    private fun parseCachedSvgPath(d: String): Path {
        return parsedPathCache.getOrPut(d) {
            runCatching {
                androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath()
            }.getOrDefault(Path())
        }
    }

    private fun DrawScope.drawIconifyVector(
        vector: com.example.icons.IconVectorData,
        center: Offset,
        scale: Float,
        strokeColor: Color,
        strokeWidth: Float
    ) {
        val targetDim = 15.5f * scale
        val vbW = vector.width.coerceAtLeast(1f)
        val vbH = vector.height.coerceAtLeast(1f)
        val uniformScale = targetDim / maxOf(vbW, vbH)
        val left = center.x - (vbW * uniformScale) / 2f
        val top = center.y - (vbH * uniformScale) / 2f

        translate(left = left, top = top) {
            for (el in vector.elements) {
                val elStrokeWidth = maxOf(strokeWidth, (elWidth(el) * uniformScale) * 0.85f)
                when (el) {
                    is com.example.icons.SvgElement.PathEl -> {
                        val rawPath = parseCachedSvgPath(el.d)
                        val scaledPath = Path().apply {
                            addPath(rawPath)
                            val m = androidx.compose.ui.graphics.Matrix()
                            m.scale(uniformScale, uniformScale, 1f)
                            transform(m)
                        }
                        if (el.isFill) {
                            drawPath(scaledPath, color = strokeColor)
                        } else {
                            drawPath(
                                path = scaledPath,
                                color = strokeColor,
                                style = Stroke(
                                    width = elStrokeWidth,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }
                    is com.example.icons.SvgElement.CircleEl -> {
                        val c = Offset(el.cx * uniformScale, el.cy * uniformScale)
                        val r = el.r * uniformScale
                        if (el.isFill) {
                            drawCircle(color = strokeColor, radius = maxOf(r, 1f * scale), center = c)
                        } else {
                            drawCircle(
                                color = strokeColor,
                                radius = r,
                                center = c,
                                style = Stroke(width = elStrokeWidth)
                            )
                        }
                    }
                    is com.example.icons.SvgElement.EllipseEl -> {
                        val tl = Offset((el.cx - el.rx) * uniformScale, (el.cy - el.ry) * uniformScale)
                        val sz = Size(el.rx * 2f * uniformScale, el.ry * 2f * uniformScale)
                        if (el.isFill) {
                            drawOval(color = strokeColor, topLeft = tl, size = sz)
                        } else {
                            drawOval(
                                color = strokeColor,
                                topLeft = tl,
                                size = sz,
                                style = Stroke(width = elStrokeWidth)
                            )
                        }
                    }
                    is com.example.icons.SvgElement.RectEl -> {
                        val tl = Offset(el.x * uniformScale, el.y * uniformScale)
                        val sz = Size(el.w * uniformScale, el.h * uniformScale)
                        val cr = CornerRadius(el.rx * uniformScale, el.ry * uniformScale)
                        if (el.isFill) {
                            drawRoundRect(color = strokeColor, topLeft = tl, size = sz, cornerRadius = cr)
                        } else {
                            drawRoundRect(
                                color = strokeColor,
                                topLeft = tl,
                                size = sz,
                                cornerRadius = cr,
                                style = Stroke(width = elStrokeWidth)
                            )
                        }
                    }
                    is com.example.icons.SvgElement.LineEl -> {
                        drawLine(
                            color = strokeColor,
                            start = Offset(el.x1 * uniformScale, el.y1 * uniformScale),
                            end = Offset(el.x2 * uniformScale, el.y2 * uniformScale),
                            strokeWidth = elStrokeWidth,
                            cap = StrokeCap.Round
                        )
                    }
                    is com.example.icons.SvgElement.PolyEl -> {
                        val polyPath = Path().apply {
                            val first = el.points.firstOrNull() ?: return@apply
                            moveTo(first.first * uniformScale, first.second * uniformScale)
                            for (i in 1 until el.points.size) {
                                val pt = el.points[i]
                                lineTo(pt.first * uniformScale, pt.second * uniformScale)
                            }
                            if (el.closed) close()
                        }
                        if (el.isFill) {
                            drawPath(polyPath, color = strokeColor)
                        } else {
                            drawPath(
                                path = polyPath,
                                color = strokeColor,
                                style = Stroke(
                                    width = elStrokeWidth,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun elWidth(el: com.example.icons.SvgElement): Float = when (el) {
        is com.example.icons.SvgElement.PathEl -> el.strokeWidth
        is com.example.icons.SvgElement.CircleEl -> el.strokeWidth
        is com.example.icons.SvgElement.RectEl -> el.strokeWidth
        is com.example.icons.SvgElement.LineEl -> el.strokeWidth
        is com.example.icons.SvgElement.PolyEl -> el.strokeWidth
        is com.example.icons.SvgElement.EllipseEl -> el.strokeWidth
    }

    fun DrawScope.drawBlockIcon(
        icon: BlockIcon,
        center: Offset,
        scale: Float,
        strokeColor: Color = InkNavy,
        strokeWidth: Float = 1.6f * scale
    ) {
        val iconifyId = icon.iconifyId
        if (iconifyId != null) {
            val cached = com.example.icons.IconVectorCache.get(iconifyId)
            if (cached != null && cached.elements.isNotEmpty()) {
                drawIconifyVector(
                    vector = cached,
                    center = center,
                    scale = scale,
                    strokeColor = strokeColor,
                    strokeWidth = strokeWidth
                )
                return
            }
        }

        val s = scale
        when (icon) {
            BlockIcon.SLEEP -> {
                drawLine(strokeColor, Offset(center.x - 8 * s, center.y + 3 * s), Offset(center.x - 8 * s, center.y - 3 * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x - 8 * s, center.y + 1 * s), Offset(center.x + 8 * s, center.y + 1 * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x + 8 * s, center.y + 3 * s), Offset(center.x + 8 * s, center.y - 1 * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x, center.y - 3 * s), Offset(center.x + 6 * s, center.y - 3 * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x, center.y - 3 * s), Offset(center.x, center.y + 1 * s), strokeWidth, StrokeCap.Round)
                drawCircle(strokeColor, radius = 1.3f * s, center = Offset(center.x - 4.5f * s, center.y - 1.5f * s), style = Stroke(strokeWidth))
                // tiny Z
                val z = Path().apply {
                    moveTo(center.x + 1 * s, center.y - 6 * s)
                    lineTo(center.x + 4 * s, center.y - 6 * s)
                    lineTo(center.x + 1 * s, center.y - 3.5f * s)
                    lineTo(center.x + 4 * s, center.y - 3.5f * s)
                }
                drawPath(z, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            BlockIcon.CODE -> {
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(center.x - 7 * s, center.y - 5 * s),
                    size = Size(14 * s, 9 * s),
                    cornerRadius = CornerRadius(1.2f * s, 1.2f * s),
                    style = Stroke(strokeWidth)
                )
                drawLine(strokeColor, Offset(center.x - 9 * s, center.y + 6 * s), Offset(center.x + 9 * s, center.y + 6 * s), strokeWidth, StrokeCap.Round)
                val codeSym = Path().apply {
                    moveTo(center.x - 2.5f * s, center.y - 2f * s)
                    lineTo(center.x - 4f * s, center.y - 0.5f * s)
                    lineTo(center.x - 2.5f * s, center.y + 1f * s)
                    moveTo(center.x + 2.5f * s, center.y - 2f * s)
                    lineTo(center.x + 4f * s, center.y - 0.5f * s)
                    lineTo(center.x + 2.5f * s, center.y + 1f * s)
                    moveTo(center.x + 0.7f * s, center.y - 2.3f * s)
                    lineTo(center.x - 0.7f * s, center.y + 1.3f * s)
                }
                drawPath(codeSym, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            BlockIcon.COFFEE -> {
                drawCoffeeCup(center, scale * 0.85f, strokeColor)
            }
            BlockIcon.DUMBBELL -> {
                drawLine(strokeColor, Offset(center.x - 4 * s, center.y - 3 * s), Offset(center.x - 4 * s, center.y + 3 * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x + 4 * s, center.y - 3 * s), Offset(center.x + 4 * s, center.y + 3 * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x - 6 * s, center.y - 1.8f * s), Offset(center.x - 6 * s, center.y + 1.8f * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x + 6 * s, center.y - 1.8f * s), Offset(center.x + 6 * s, center.y + 1.8f * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x - 4 * s, center.y), Offset(center.x + 4 * s, center.y), strokeWidth, StrokeCap.Round)
            }
            BlockIcon.UTENSILS -> {
                val fork = Path().apply {
                    moveTo(center.x - 3 * s, center.y - 6 * s)
                    lineTo(center.x - 3 * s, center.y)
                    arcTo(Rect(center.x - 3 * s, center.y - 2 * s, center.x + 1 * s, center.y + 2 * s), 180f, -180f, false)
                    lineTo(center.x + 1 * s, center.y - 6 * s)
                    moveTo(center.x - 1 * s, center.y - 6 * s)
                    lineTo(center.x - 1 * s, center.y + 6 * s)
                }
                val knife = Path().apply {
                    moveTo(center.x + 4 * s, center.y - 6 * s)
                    lineTo(center.x + 4 * s, center.y + 6 * s)
                    moveTo(center.x + 4 * s, center.y - 6 * s)
                    cubicTo(center.x + 6 * s, center.y - 4 * s, center.x + 6 * s, center.y - 1 * s, center.x + 4 * s, center.y)
                }
                drawPath(fork, strokeColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(knife, strokeColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            BlockIcon.MUSIC -> {
                val stem = Path().apply {
                    moveTo(center.x - 2 * s, center.y + 4 * s)
                    lineTo(center.x - 2 * s, center.y - 5 * s)
                    lineTo(center.x + 5 * s, center.y - 6.5f * s)
                    lineTo(center.x + 5 * s, center.y + 2.5f * s)
                }
                drawPath(stem, strokeColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(strokeColor, 2f * s, Offset(center.x - 4 * s, center.y + 4.5f * s), style = Stroke(strokeWidth))
                drawCircle(strokeColor, 2f * s, Offset(center.x + 3 * s, center.y + 3f * s), style = Stroke(strokeWidth))
            }
            BlockIcon.GAMEPAD -> {
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(center.x - 7 * s, center.y - 4 * s),
                    size = Size(14 * s, 8 * s),
                    cornerRadius = CornerRadius(4 * s, 4 * s),
                    style = Stroke(strokeWidth)
                )
                drawLine(strokeColor, Offset(center.x - 4 * s, center.y - 1.5f * s), Offset(center.x - 4 * s, center.y + 1.5f * s), strokeWidth, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x - 5.5f * s, center.y), Offset(center.x - 2.5f * s, center.y), strokeWidth, StrokeCap.Round)
                drawCircle(strokeColor, 0.9f * s, Offset(center.x + 3 * s, center.y - 1 * s))
                drawCircle(strokeColor, 0.9f * s, Offset(center.x + 4.8f * s, center.y + 1 * s))
            }
            else -> {
                val p = Path().apply {
                    moveTo(center.x - 6 * s, center.y - 4 * s)
                    cubicTo(center.x - 4 * s, center.y - 4.7f * s, center.x - 1.5f * s, center.y - 4.7f * s, center.x, center.y - 3 * s)
                    cubicTo(center.x + 1.5f * s, center.y - 4.7f * s, center.x + 4 * s, center.y - 4.7f * s, center.x + 6 * s, center.y - 4 * s)
                    lineTo(center.x + 6 * s, center.y + 4 * s)
                    cubicTo(center.x + 4 * s, center.y + 3.3f * s, center.x + 1.5f * s, center.y + 3.3f * s, center.x, center.y + 5 * s)
                    cubicTo(center.x - 1.5f * s, center.y + 3.3f * s, center.x - 4 * s, center.y + 3.3f * s, center.x - 6 * s, center.y + 4 * s)
                    close()
                }
                drawPath(p, strokeColor, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(strokeColor, Offset(center.x, center.y - 3 * s), Offset(center.x, center.y + 5 * s), strokeWidth, StrokeCap.Round)
            }
        }
    }

    fun DrawScope.drawWeatherGlyph(
        condition: WeatherCondition,
        center: Offset,
        scale: Float,
        strokeColor: Color
    ) {
        val s = scale
        when (condition) {
            WeatherCondition.SUNNY -> {
                drawCircle(strokeColor, 2.6f * s, center, style = Stroke(1.2f * s))
                val rays = listOf(
                    Offset(0f, -5.2f) to Offset(0f, -4f),
                    Offset(0f, 4f) to Offset(0f, 5.2f),
                    Offset(-5.2f, 0f) to Offset(-4f, 0f),
                    Offset(4f, 0f) to Offset(5.2f, 0f),
                    Offset(-3.6f, -3.6f) to Offset(-2.7f, -2.7f),
                    Offset(2.7f, 2.7f) to Offset(3.6f, 3.6f),
                    Offset(3.6f, -3.6f) to Offset(2.7f, -2.7f),
                    Offset(-2.7f, 2.7f) to Offset(-3.6f, 3.6f)
                )
                rays.forEach { (a, b) ->
                    drawLine(strokeColor, Offset(center.x + a.x * s, center.y + a.y * s), Offset(center.x + b.x * s, center.y + b.y * s), 1.15f * s, StrokeCap.Round)
                }
            }
            WeatherCondition.PARTLY -> {
                drawCircle(strokeColor, 2f * s, Offset(center.x + 1.8f * s, center.y - 1.8f * s), style = Stroke(1.2f * s))
                val cloud = Path().apply {
                    moveTo(center.x - 4 * s, center.y + 2.5f * s)
                    lineTo(center.x + 2.5f * s, center.y + 2.5f * s)
                    cubicTo(center.x + 4.5f * s, center.y + 2.5f * s, center.x + 4.5f * s, center.y - 1.5f * s, center.x + 2.5f * s, center.y - 1.5f * s)
                    cubicTo(center.x + 1f * s, center.y - 3f * s, center.x - 2f * s, center.y - 2.5f * s, center.x - 2.5f * s, center.y - 0.5f * s)
                    cubicTo(center.x - 4.2f * s, center.y - 0.3f * s, center.x - 4.5f * s, center.y + 2f * s, center.x - 4 * s, center.y + 2.5f * s)
                    close()
                }
                drawPath(cloud, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            WeatherCondition.CLOUDY -> {
                val cloud = Path().apply {
                    moveTo(center.x - 4.2f * s, center.y + 2.5f * s)
                    lineTo(center.x + 3.6f * s, center.y + 2.5f * s)
                    cubicTo(center.x + 5.6f * s, center.y + 2.5f * s, center.x + 5.6f * s, center.y - 1.5f * s, center.x + 3.6f * s, center.y - 1.5f * s)
                    cubicTo(center.x + 2f * s, center.y - 3.8f * s, center.x - 1.2f * s, center.y - 3.8f * s, center.x - 1.8f * s, center.y - 1.8f * s)
                    cubicTo(center.x - 4f * s, center.y - 1.5f * s, center.x - 4.6f * s, center.y + 1.5f * s, center.x - 4.2f * s, center.y + 2.5f * s)
                    close()
                }
                drawPath(cloud, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            WeatherCondition.RAIN -> {
                val cloud = Path().apply {
                    moveTo(center.x - 4 * s, center.y + 0.5f * s)
                    lineTo(center.x + 3.4f * s, center.y + 0.5f * s)
                    cubicTo(center.x + 5.2f * s, center.y + 0.5f * s, center.x + 5.2f * s, center.y - 3 * s, center.x + 3.4f * s, center.y - 3 * s)
                    cubicTo(center.x + 1.8f * s, center.y - 5f * s, center.x - 1 * s, center.y - 4.8f * s, center.x - 1.6f * s, center.y - 3.2f * s)
                    cubicTo(center.x - 3.8f * s, center.y - 2.8f * s, center.x - 4.2f * s, center.y - 0.5f * s, center.x - 4 * s, center.y + 0.5f * s)
                    close()
                }
                drawPath(cloud, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(strokeColor, Offset(center.x - 2 * s, center.y + 2.5f * s), Offset(center.x - 2.8f * s, center.y + 4.6f * s), 1.15f * s, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x + 0.5f * s, center.y + 2.5f * s), Offset(center.x - 0.3f * s, center.y + 4.6f * s), 1.15f * s, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x + 3 * s, center.y + 2.5f * s), Offset(center.x + 2.2f * s, center.y + 4.6f * s), 1.15f * s, StrokeCap.Round)
            }
            WeatherCondition.FOG -> {
                val cloud = Path().apply {
                    moveTo(center.x - 4f * s, center.y + 0.2f * s)
                    lineTo(center.x + 3.4f * s, center.y + 0.2f * s)
                    cubicTo(center.x + 5.1f * s, center.y + 0.2f * s, center.x + 5.1f * s, center.y - 3f * s, center.x + 3.3f * s, center.y - 3f * s)
                    cubicTo(center.x + 1.8f * s, center.y - 4.8f * s, center.x - 1f * s, center.y - 4.6f * s, center.x - 1.6f * s, center.y - 3f * s)
                    cubicTo(center.x - 3.6f * s, center.y - 2.6f * s, center.x - 4.2f * s, center.y - 0.6f * s, center.x - 4f * s, center.y + 0.2f * s)
                    close()
                }
                drawPath(cloud, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(strokeColor, Offset(center.x - 3.8f * s, center.y + 2.3f * s), Offset(center.x + 3.8f * s, center.y + 2.3f * s), 1.1f * s, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x - 2.6f * s, center.y + 4.3f * s), Offset(center.x + 2.6f * s, center.y + 4.3f * s), 1.1f * s, StrokeCap.Round)
            }
            WeatherCondition.THUNDERSTORM -> {
                val cloud = Path().apply {
                    moveTo(center.x - 4f * s, center.y + 0.3f * s)
                    lineTo(center.x + 3.4f * s, center.y + 0.3f * s)
                    cubicTo(center.x + 5.2f * s, center.y + 0.3f * s, center.x + 5.2f * s, center.y - 3f * s, center.x + 3.4f * s, center.y - 3f * s)
                    cubicTo(center.x + 1.8f * s, center.y - 5f * s, center.x - 1f * s, center.y - 4.8f * s, center.x - 1.6f * s, center.y - 3.2f * s)
                    cubicTo(center.x - 3.8f * s, center.y - 2.8f * s, center.x - 4.2f * s, center.y - 0.5f * s, center.x - 4f * s, center.y + 0.3f * s)
                    close()
                }
                drawPath(cloud, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                val bolt = Path().apply {
                    moveTo(center.x + 0.7f * s, center.y + 0.8f * s)
                    lineTo(center.x - 1.3f * s, center.y + 3.2f * s)
                    lineTo(center.x + 0.4f * s, center.y + 3.2f * s)
                    lineTo(center.x - 0.9f * s, center.y + 5.3f * s)
                }
                drawPath(bolt, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            WeatherCondition.SNOW -> {
                drawLine(strokeColor, Offset(center.x, center.y - 4.5f * s), Offset(center.x, center.y + 4.5f * s), 1.15f * s, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x - 3.9f * s, center.y - 2.2f * s), Offset(center.x + 3.9f * s, center.y + 2.2f * s), 1.15f * s, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x - 3.9f * s, center.y + 2.2f * s), Offset(center.x + 3.9f * s, center.y - 2.2f * s), 1.15f * s, StrokeCap.Round)
                drawCircle(strokeColor, 1f * s, center)
            }
            WeatherCondition.CLEAR_NIGHT -> {
                val moon = Path().apply {
                    moveTo(center.x + 1.2f * s, center.y - 4.2f * s)
                    cubicTo(center.x - 3.8f * s, center.y - 4.0f * s, center.x - 4.8f * s, center.y + 2.4f * s, center.x - 0.2f * s, center.y + 4.2f * s)
                    cubicTo(center.x + 2.4f * s, center.y + 5.1f * s, center.x + 4.4f * s, center.y + 3.2f * s, center.x + 4.3f * s, center.y + 1.4f * s)
                    cubicTo(center.x + 2.4f * s, center.y + 2.2f * s, center.x - 0.2f * s, center.y + 1.2f * s, center.x - 0.6f * s, center.y - 1.0f * s)
                    cubicTo(center.x - 0.9f * s, center.y - 2.6f * s, center.x + 0.1f * s, center.y - 3.8f * s, center.x + 1.2f * s, center.y - 4.2f * s)
                    close()
                }
                drawPath(moon, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(strokeColor, 0.7f * s, Offset(center.x + 3.2f * s, center.y - 2.6f * s))
            }
            WeatherCondition.PARTLY_NIGHT -> {
                val moon = Path().apply {
                    moveTo(center.x + 2.2f * s, center.y - 4.6f * s)
                    cubicTo(center.x - 0.4f * s, center.y - 4.4f * s, center.x - 0.8f * s, center.y - 1.2f * s, center.x + 1.4f * s, center.y - 0.6f * s)
                    cubicTo(center.x + 3.1f * s, center.y - 0.1f * s, center.x + 4.4f * s, center.y - 1.2f * s, center.x + 4.2f * s, center.y - 2.2f * s)
                    cubicTo(center.x + 3.1f * s, center.y - 1.9f * s, center.x + 1.8f * s, center.y - 2.4f * s, center.x + 1.6f * s, center.y - 3.5f * s)
                    cubicTo(center.x + 1.5f * s, center.y - 4.0f * s, center.x + 1.8f * s, center.y - 4.4f * s, center.x + 2.2f * s, center.y - 4.6f * s)
                    close()
                }
                drawPath(moon, strokeColor, style = Stroke(1.1f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                val cloud = Path().apply {
                    moveTo(center.x - 4f * s, center.y + 3.0f * s)
                    lineTo(center.x + 2.6f * s, center.y + 3.0f * s)
                    cubicTo(center.x + 4.5f * s, center.y + 3.0f * s, center.x + 4.5f * s, center.y - 0.8f * s, center.x + 2.5f * s, center.y - 0.8f * s)
                    cubicTo(center.x + 1f * s, center.y - 2.5f * s, center.x - 2f * s, center.y - 2.0f * s, center.x - 2.5f * s, center.y + 0.0f * s)
                    cubicTo(center.x - 4.2f * s, center.y + 0.2f * s, center.x - 4.5f * s, center.y + 2.4f * s, center.x - 4f * s, center.y + 3.0f * s)
                    close()
                }
                drawPath(cloud, strokeColor, style = Stroke(1.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            WeatherCondition.UNKNOWN -> {
                drawLine(
                    color = strokeColor.copy(alpha = (strokeColor.alpha * 0.65f).coerceIn(0f, 1f)),
                    start = Offset(center.x - 2.8f * s, center.y),
                    end = Offset(center.x + 2.8f * s, center.y),
                    strokeWidth = 1.2f * s,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    fun DrawScope.drawQuickLogIcon(kind: QuickLogKind, center: Offset, scale: Float, strokeColor: Color = InkNavy) {
        val s = scale
        when (kind) {
            QuickLogKind.WATER -> drawWaterDrop(center, s, PastelSky.copy(alpha = 0.7f), strokeColor)
            QuickLogKind.CIG -> drawCigarette(center, s * 0.9f, strokeColor)
            QuickLogKind.CAFFEINE -> drawCoffeeCup(center, s, strokeColor)
            QuickLogKind.PILLS -> {
                rotate(degrees = -35f, pivot = center) {
                    drawRoundRect(
                        color = PastelAmber.copy(alpha = 0.4f),
                        topLeft = Offset(center.x - 7 * s, center.y - 4.5f * s),
                        size = Size(14 * s, 9 * s),
                        cornerRadius = CornerRadius(4.5f * s, 4.5f * s)
                    )
                    drawRoundRect(
                        color = strokeColor,
                        topLeft = Offset(center.x - 7 * s, center.y - 4.5f * s),
                        size = Size(14 * s, 9 * s),
                        cornerRadius = CornerRadius(4.5f * s, 4.5f * s),
                        style = Stroke(1.7f * s)
                    )
                    drawLine(strokeColor, Offset(center.x, center.y - 4.5f * s), Offset(center.x, center.y + 4.5f * s), 1.6f * s)
                }
            }
            QuickLogKind.VEGGIES -> {
                val carrot = Path().apply {
                    moveTo(center.x - 5 * s, center.y + 7 * s)
                    lineTo(center.x + 4 * s, center.y - 2 * s)
                    arcTo(Rect(center.x - 1 * s, center.y - 7 * s, center.x + 6 * s, center.y), -45f, -180f, false)
                    close()
                }
                drawPath(carrot, MatteCoral.copy(alpha = 0.45f))
                drawPath(carrot, strokeColor, style = Stroke(1.7f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(strokeColor, Offset(center.x + 3 * s, center.y - 5 * s), Offset(center.x + 6 * s, center.y - 8 * s), 1.6f * s, StrokeCap.Round)
                drawLine(strokeColor, Offset(center.x + 5 * s, center.y - 3 * s), Offset(center.x + 8 * s, center.y - 2 * s), 1.6f * s, StrokeCap.Round)
            }
            QuickLogKind.FRUIT -> {
                val apple = Path().apply {
                    moveTo(center.x, center.y - 4 * s)
                    cubicTo(center.x - 4 * s, center.y - 5.5f * s, center.x - 7 * s, center.y - 2 * s, center.x - 7 * s, center.y + 2 * s)
                    cubicTo(center.x - 7 * s, center.y + 6 * s, center.x - 4 * s, center.y + 8 * s, center.x - 1.5f * s, center.y + 8 * s)
                    lineTo(center.x + 1.5f * s, center.y + 8 * s)
                    cubicTo(center.x + 4 * s, center.y + 8 * s, center.x + 7 * s, center.y + 6 * s, center.x + 7 * s, center.y + 2 * s)
                    cubicTo(center.x + 7 * s, center.y - 2 * s, center.x + 4 * s, center.y - 5.5f * s, center.x, center.y - 4 * s)
                    close()
                }
                drawPath(apple, MatteTerracotta.copy(alpha = 0.45f))
                drawPath(apple, strokeColor, style = Stroke(1.7f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(strokeColor, Offset(center.x, center.y - 4 * s), Offset(center.x + 3 * s, center.y - 8 * s), 1.6f * s, StrokeCap.Round)
            }
            QuickLogKind.NUTS -> {
                val nut = Path().apply {
                    moveTo(center.x, center.y - 8 * s)
                    cubicTo(center.x + 4 * s, center.y - 8 * s, center.x + 6 * s, center.y - 4 * s, center.x + 6 * s, center.y)
                    cubicTo(center.x + 6 * s, center.y + 4 * s, center.x + 3 * s, center.y + 8 * s, center.x, center.y + 8 * s)
                    cubicTo(center.x - 3 * s, center.y + 8 * s, center.x - 6 * s, center.y + 4 * s, center.x - 6 * s, center.y)
                    cubicTo(center.x - 6 * s, center.y - 4 * s, center.x - 4 * s, center.y - 8 * s, center.x, center.y - 8 * s)
                    close()
                }
                drawPath(nut, PastelAmber.copy(alpha = 0.45f))
                drawPath(nut, strokeColor, style = Stroke(1.7f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(strokeColor, Offset(center.x, center.y - 8 * s), Offset(center.x, center.y + 8 * s), 1.4f * s)
            }
            QuickLogKind.TEA -> drawCoffeeCup(center, s, strokeColor)
            QuickLogKind.MEDITATION -> {
                drawCircle(strokeColor, 2.3f * s, Offset(center.x, center.y - 5.5f * s), style = Stroke(1.7f * s))
                val body = Path().apply {
                    moveTo(center.x - 6 * s, center.y + 5 * s)
                    cubicTo(center.x - 4 * s, center.y + 1 * s, center.x - 2 * s, center.y, center.x, center.y)
                    cubicTo(center.x + 2 * s, center.y, center.x + 4 * s, center.y + 1 * s, center.x + 6 * s, center.y + 5 * s)
                }
                drawPath(body, strokeColor, style = Stroke(1.7f * s, cap = StrokeCap.Round))
                drawLine(strokeColor, Offset(center.x - 8 * s, center.y + 7 * s), Offset(center.x + 8 * s, center.y + 7 * s), 1.7f * s, StrokeCap.Round)
            }
        }
    }
}

@Composable
fun SketchFlameIcon(size: Dp = 16.dp, fillColor: Color = MatteCoral.copy(alpha = 0.75f)) {
    Canvas(modifier = Modifier.size(size)) {
        with(SketchDraw) {
            drawFlame(center = Offset(this@Canvas.size.width / 2f, this@Canvas.size.height / 2f), scale = this@Canvas.size.minDimension / 24f, fillColor = fillColor)
        }
    }
}

@Composable
fun SketchCoinIcon(size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        with(SketchDraw) {
            drawCoin(center = Offset(this@Canvas.size.width / 2f, this@Canvas.size.height / 2f), scale = this@Canvas.size.minDimension / 24f)
        }
    }
}

@Composable
fun SketchBlockIconView(icon: BlockIcon, size: Dp = 24.dp, tint: Color = InkNavy) {
    val cacheRev = com.example.icons.IconVectorCache.revision.intValue
    val iconifyId = icon.iconifyId
    if (iconifyId != null) {
        androidx.compose.runtime.LaunchedEffect(iconifyId) {
            if (!com.example.icons.IconVectorCache.contains(iconifyId)) {
                SharedIconSearchProvider.ensureAndPinVector(iconifyId)
            }
        }
    }
    Canvas(modifier = Modifier.size(size)) {
        @Suppress("UNUSED_EXPRESSION")
        cacheRev
        with(SketchDraw) {
            drawBlockIcon(
                icon = icon,
                center = Offset(this@Canvas.size.width / 2f, this@Canvas.size.height / 2f),
                scale = this@Canvas.size.minDimension / 20f,
                strokeColor = tint
            )
        }
    }
}

@Composable
fun SketchQuickLogIconView(kind: QuickLogKind, size: Dp = 28.dp, tint: Color = InkNavy) {
    Canvas(modifier = Modifier.size(size)) {
        with(SketchDraw) {
            drawQuickLogIcon(
                kind = kind,
                center = Offset(this@Canvas.size.width / 2f, this@Canvas.size.height / 2f),
                scale = this@Canvas.size.minDimension / 24f,
                strokeColor = tint
            )
        }
    }
}

@Composable
fun SketchWeatherGlyphView(condition: WeatherCondition, size: Dp = 20.dp, tint: Color = InkNavy) {
    Canvas(modifier = Modifier.size(size)) {
        with(SketchDraw) {
            drawWeatherGlyph(
                condition = condition,
                center = Offset(this@Canvas.size.width / 2f, this@Canvas.size.height / 2f),
                scale = this@Canvas.size.minDimension / 14f,
                strokeColor = tint
            )
        }
    }
}

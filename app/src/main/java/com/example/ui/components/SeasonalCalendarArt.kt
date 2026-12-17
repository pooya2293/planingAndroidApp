package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.calendar.CalendarSeason
import com.example.calendar.DateCompletionStatus
import com.example.calendar.JalaliCalendar
import com.example.ui.theme.CardWhite
import com.example.ui.theme.GoldCoinAccent
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.PastelSky
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SoftBorderBlue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class DayVisualTier {
    PAST,
    TODAY,
    FUTURE
}

internal fun classifyDayVisualTier(
    isToday: Boolean,
    status: DateCompletionStatus
): DayVisualTier = when {
    isToday -> DayVisualTier.TODAY
    status == DateCompletionStatus.FUTURE || status == DateCompletionStatus.PLANNED_FUTURE -> DayVisualTier.FUTURE
    else -> DayVisualTier.PAST
}

/**
 * Closed, C-infinity periodic harmonic offset used for the current-day electric border wave.
 * Guaranteed seamless across both angle [0, 2*PI] and normalized animation phase [0f, 1f).
 */
internal fun computeElectricRippleOffset(angleRad: Double, phase: Float): Float {
    val wrapped = ((phase % 1f) + 1f) % 1f
    val theta = wrapped * (2.0 * PI)
    val primary = sin(5.0 * angleRad - theta) * cos(2.0 * angleRad + theta)
    val secondary = 0.55 * sin(8.0 * angleRad + 2.0 * theta)
    return (0.72 * primary + 0.28 * secondary).toFloat()
}

private val ElectricCyan = Color(0xFF38BDF8)
private val ElectricPeriwinkle = Color(0xFF818CF8)
private val ElectricViolet = Color(0xFFA855F7)
private val ElectricHotCore = Color(0xFFE6FAFF)

@Composable
fun CalendarDayNodeVisual(
    weekdayName: String,
    dayNumberText: String,
    isToday: Boolean,
    status: DateCompletionStatus,
    modifier: Modifier = Modifier,
    isHoliday: Boolean = false,
    electricPhaseOverride: Float? = null
) {
    val tier = classifyDayVisualTier(isToday = isToday, status = status)
    val containerSize = if (tier == DayVisualTier.TODAY) 104.dp else 84.dp
    val circleSize = if (tier == DayVisualTier.TODAY) 78.dp else 70.dp
    val depthOffsetY = when (tier) {
        DayVisualTier.TODAY -> 4.5.dp
        DayVisualTier.PAST -> 4.dp
        DayVisualTier.FUTURE -> 3.dp
    }

    val faceBrush: Brush
    val lipColor: Color
    val borderColor: Color
    val weekdayColor: Color
    val dayNumberColor: Color
    val shadowDp = when (tier) {
        DayVisualTier.TODAY -> 10.dp
        DayVisualTier.PAST -> 6.dp
        DayVisualTier.FUTURE -> 2.dp
    }

    when (tier) {
        DayVisualTier.TODAY -> {
            faceBrush = Brush.verticalGradient(
                listOf(Color(0xFF2F4AA4), InkNavy)
            )
            lipColor = Color(0xFF0E1940)
            borderColor = if (isHoliday) Color(0xFFFFC1A6) else Color.White.copy(alpha = 0.90f)
            weekdayColor = Color.White.copy(alpha = 0.86f)
            dayNumberColor = Color.White
        }
        DayVisualTier.PAST -> when {
            status == DateCompletionStatus.COMPLETED -> {
                faceBrush = Brush.verticalGradient(
                    listOf(Color(0xFFFFE083), GoldCoinAccent)
                )
                lipColor = Color(0xFFC88B0E)
                borderColor = Color(0xFFFFF4CC)
                weekdayColor = InkNavy.copy(alpha = 0.82f)
                dayNumberColor = InkNavy
            }
            isHoliday -> {
                faceBrush = Brush.verticalGradient(
                    listOf(Color(0xFFFFEFEA), Color(0xFFFCDAD2))
                )
                lipColor = Color(0xFFDF9B8F)
                borderColor = Color(0xFFF6BEB3)
                weekdayColor = Color(0xFF9F473D)
                dayNumberColor = Color(0xFF7B2E26)
            }
            status == DateCompletionStatus.IN_PROGRESS -> {
                faceBrush = Brush.verticalGradient(
                    listOf(Color(0xFFCAD7FF), Color(0xFF93AFF8))
                )
                lipColor = Color(0xFF5D7CE0)
                borderColor = Color(0xFFE9EFFF)
                weekdayColor = InkNavy.copy(alpha = 0.84f)
                dayNumberColor = InkNavy
            }
            else -> {
                faceBrush = Brush.verticalGradient(
                    listOf(Color(0xFFE7EEFF), Color(0xFFD2DFFA))
                )
                lipColor = Color(0xFF9AB0E6)
                borderColor = Color(0xFFF5F8FF)
                weekdayColor = InkNavy.copy(alpha = 0.80f)
                dayNumberColor = InkNavy
            }
        }
        DayVisualTier.FUTURE -> when {
            isHoliday -> {
                faceBrush = Brush.verticalGradient(
                    listOf(Color(0xFFFFF4F0), Color(0xFFFDE4DD))
                )
                lipColor = Color(0xFFE6B6AC)
                borderColor = Color(0xFFF6CAC0)
                weekdayColor = Color(0xFFA85449).copy(alpha = 0.88f)
                dayNumberColor = Color(0xFF8B3B31).copy(alpha = 0.78f)
            }
            status == DateCompletionStatus.PLANNED_FUTURE -> {
                faceBrush = Brush.verticalGradient(
                    listOf(Color(0xFFF3F6FD), Color(0xFFE7EEFA))
                )
                lipColor = Color(0xFFCDD8EC)
                borderColor = Color(0xFFD7E2F7)
                weekdayColor = InkMuted.copy(alpha = 0.78f)
                dayNumberColor = InkNavy.copy(alpha = 0.64f)
            }
            else -> {
                faceBrush = Brush.verticalGradient(
                    listOf(Color(0xFFF7F8FC), Color(0xFFECEFF6))
                )
                lipColor = Color(0xFFD4DAE6)
                borderColor = Color(0xFFE2E6F0)
                weekdayColor = InkMuted.copy(alpha = 0.72f)
                dayNumberColor = InkNavy.copy(alpha = 0.56f)
            }
        }
    }

    Box(
        modifier = modifier.size(containerSize),
        contentAlignment = Alignment.Center
    ) {
        if (tier == DayVisualTier.TODAY) {
            TodayElectricBorderCanvas(
                buttonRadiusDp = circleSize / 2f,
                electricPhaseOverride = electricPhaseOverride,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Tactile Duolingo-inspired 3D lower depth lip
        Box(
            modifier = Modifier
                .offset(y = depthOffsetY)
                .size(circleSize)
                .shadow(
                    elevation = shadowDp,
                    shape = CircleShape,
                    ambientColor = InkNavy.copy(alpha = 0.14f),
                    spotColor = InkNavy.copy(alpha = 0.16f)
                )
                .clip(CircleShape)
                .background(lipColor)
        )

        // Main circular day button face containing ONLY weekday name + bold day number
        Box(
            modifier = Modifier
                .size(circleSize)
                .clip(CircleShape)
                .background(faceBrush)
                .border(
                    width = if (tier == DayVisualTier.TODAY) 1.8.dp else 1.2.dp,
                    color = borderColor,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            // Subtle inner upper specular highlight for playful sculpted depth
            Canvas(modifier = Modifier.fillMaxSize()) {
                val highlightAlpha = when (tier) {
                    DayVisualTier.TODAY -> 0.18f
                    DayVisualTier.PAST -> 0.34f
                    DayVisualTier.FUTURE -> 0.40f
                }
                drawArc(
                    color = Color.White.copy(alpha = highlightAlpha),
                    startAngle = 212f,
                    sweepAngle = 116f,
                    useCenter = false,
                    topLeft = Offset(size.width * 0.12f, size.height * 0.08f),
                    size = Size(size.width * 0.76f, size.height * 0.62f),
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Text(
                    text = weekdayName,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = if (tier == DayVisualTier.TODAY) 10.5.sp else 9.5.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (tier == DayVisualTier.FUTURE) FontWeight.Normal else FontWeight.Medium
                    ),
                    color = weekdayColor,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = dayNumberText,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = OutfitFontFamily,
                        fontSize = if (tier == DayVisualTier.TODAY) 24.sp else 21.sp,
                        lineHeight = if (tier == DayVisualTier.TODAY) 26.sp else 23.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = dayNumberColor,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Draws an uninterrupted, strictly periodic electric energy wave exclusively around the
 * circumference of the current day's circular button without overlapping inner text.
 */
@Composable
private fun TodayElectricBorderCanvas(
    buttonRadiusDp: androidx.compose.ui.unit.Dp,
    electricPhaseOverride: Float?,
    modifier: Modifier = Modifier
) {
    val infinitePhase = if (electricPhaseOverride == null) {
        val transition = rememberInfiniteTransition(label = "today_electric_border")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "today_electric_phase"
        )
    } else null

    val filamentPath = androidx.compose.runtime.remember { Path() }

    Canvas(modifier = modifier) {
        val phase = ((electricPhaseOverride ?: infinitePhase?.value ?: 0f) % 1f + 1f) % 1f
        val buttonR = buttonRadiusDp.toPx()
        val ringR = buttonR + 6.5.dp.toPx()
        val sweepRotDeg = 360f * phase

        val electricSweepBrush = Brush.sweepGradient(
            0.00f to ElectricCyan.copy(alpha = 0.24f),
            0.14f to ElectricPeriwinkle.copy(alpha = 0.80f),
            0.25f to ElectricHotCore,
            0.36f to ElectricViolet.copy(alpha = 0.88f),
            0.50f to ElectricCyan.copy(alpha = 0.24f),
            0.64f to ElectricPeriwinkle.copy(alpha = 0.80f),
            0.75f to ElectricHotCore,
            0.86f to ElectricViolet.copy(alpha = 0.88f),
            1.00f to ElectricCyan.copy(alpha = 0.24f),
            center = center
        )

        val softAuraBrush = Brush.sweepGradient(
            0.00f to ElectricCyan.copy(alpha = 0.10f),
            0.25f to ElectricCyan.copy(alpha = 0.36f),
            0.50f to ElectricCyan.copy(alpha = 0.10f),
            0.75f to ElectricViolet.copy(alpha = 0.34f),
            1.00f to ElectricCyan.copy(alpha = 0.10f),
            center = center
        )

        // Subtle outer conduit base ring
        drawCircle(
            color = PastelPeriwinkle.copy(alpha = 0.26f),
            radius = ringR,
            center = center,
            style = Stroke(width = 4.dp.toPx())
        )

        // Continuously rotating outer glow halo + energized current ring
        withTransform({
            rotate(degrees = sweepRotDeg, pivot = center)
        }) {
            drawCircle(
                brush = softAuraBrush,
                radius = ringR,
                center = center,
                style = Stroke(width = 7.5.dp.toPx())
            )
            drawCircle(
                brush = electricSweepBrush,
                radius = ringR,
                center = center,
                style = Stroke(width = 3.2.dp.toPx())
            )
        }

        // Closed, seamless organic electric filament shimmering along the outer ring
        val samples = 96
        val rippleAmp = 1.25.dp.toPx()
        filamentPath.reset()
        for (i in 0 until samples) {
            val angle = (2.0 * PI * i) / samples
            val r = ringR + rippleAmp * computeElectricRippleOffset(angle, phase)
            val x = center.x + (r * cos(angle)).toFloat()
            val y = center.y + (r * sin(angle)).toFloat()
            if (i == 0) filamentPath.moveTo(x, y) else filamentPath.lineTo(x, y)
        }
        filamentPath.close()

        withTransform({
            rotate(degrees = sweepRotDeg, pivot = center)
        }) {
            drawPath(
                path = filamentPath,
                brush = electricSweepBrush,
                style = Stroke(
                    width = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        // Two counter-balanced orbiting electric energy sparks on the ring circumference
        val baseTheta = phase * 2.0 * PI
        listOf(baseTheta, baseTheta + PI).forEach { sparkAngle ->
            val sparkR = ringR + rippleAmp * computeElectricRippleOffset(sparkAngle, phase)
            val sparkCenter = Offset(
                x = center.x + (sparkR * cos(sparkAngle)).toFloat(),
                y = center.y + (sparkR * sin(sparkAngle)).toFloat()
            )
            drawCircle(
                color = ElectricCyan.copy(alpha = 0.34f),
                radius = 4.6.dp.toPx(),
                center = sparkCenter
            )
            drawCircle(
                color = ElectricViolet.copy(alpha = 0.85f),
                radius = 2.7.dp.toPx(),
                center = sparkCenter
            )
            drawCircle(
                color = Color.White,
                radius = 1.4.dp.toPx(),
                center = sparkCenter
            )
        }
    }
}

@Composable
fun SeasonTransitionBannerCard(
    season: CalendarSeason,
    jalaliYear: Int,
    modifier: Modifier = Modifier
) {
    val accentDot = when (season) {
        CalendarSeason.AUTUMN -> Color(0xFFE5955D)
        CalendarSeason.WINTER -> SkyAccent
        CalendarSeason.SPRING -> Color(0xFF72C68B)
        CalendarSeason.SUMMER -> GoldCoinAccent
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = CardWhite,
            border = BorderStroke(1.dp, accentDot.copy(alpha = 0.42f)),
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentDot)
                )
                Text(
                    text = "فصل ${season.persianTitle} • ${JalaliCalendar.toPersianDigits(jalaliYear)}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )
            }
        }
    }
}

@Composable
fun MonthTransitionBannerCard(
    jalaliYear: Int,
    jalaliMonth: Int,
    season: CalendarSeason,
    modifier: Modifier = Modifier
) {
    val accent = when (season) {
        CalendarSeason.AUTUMN -> Color(0xFFF3DFA4)
        CalendarSeason.WINTER -> PastelSky
        CalendarSeason.SPRING -> Color(0xFFD5F0DC)
        CalendarSeason.SUMMER -> Color(0xFFF3DFA4)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(SoftBorderBlue.copy(alpha = 0.75f))
        )
        Surface(
            shape = CircleShape,
            color = CardWhite,
            border = BorderStroke(1.dp, accent),
            shadowElevation = 2.dp
        ) {
            Text(
                text = "${JalaliCalendar.persianMonthName(jalaliMonth)} ${JalaliCalendar.toPersianDigits(jalaliYear)}",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = InkNavy,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(SoftBorderBlue.copy(alpha = 0.75f))
        )
    }
}

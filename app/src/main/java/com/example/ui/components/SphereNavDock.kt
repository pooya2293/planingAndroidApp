package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.model.DashboardTab
import com.example.ui.theme.InkNavy
import com.example.ui.theme.PaperCream
import com.example.ui.theme.SphereDomeBottom
import com.example.ui.theme.SphereDomeTop
import com.example.ui.theme.OnInkNavy
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val SPHERE_STEP_DEG = 11f

@Composable
fun BottomAiAndSphereDock(
    currentTab: DashboardTab,
    onSelectTab: (DashboardTab) -> Unit,
    onOpenAiDrawer: () -> Unit,
    onSubmitAiPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // AI Chat Input Pill
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = CircleShape,
            color = PaperCream.copy(alpha = 0.95f),
            border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.75f)),
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .size(30.dp)
                        .testTag("ai_sparkle_button")
                        .clip(CircleShape)
                        .clickable(onClick = onOpenAiDrawer),
                    shape = CircleShape,
                    color = InkNavy
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Open AI assistant",
                            tint = OnInkNavy,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = "Ask AI to plan, adjust, or log...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkNavy.copy(alpha = 0.5f),
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkNavy),
                        cursorBrush = SolidColor(InkNavy),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            val trimmed = inputText.trim()
                            inputText = ""
                            onSubmitAiPrompt(trimmed)
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_dock_input")
                    )
                }

                Surface(
                    modifier = Modifier
                        .size(30.dp)
                        .testTag("ai_dock_send")
                        .clip(CircleShape)
                        .clickable {
                            val trimmed = inputText.trim()
                            inputText = ""
                            onSubmitAiPrompt(trimmed)
                        },
                    shape = CircleShape,
                    color = InkNavy.copy(alpha = 0.12f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Send message to AI",
                            tint = InkNavy,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Edge-to-Edge Ultra-Low Minimal Dark Sphere-Arc Navigation Dial
        SphereArcNavDial(
            currentTab = currentTab,
            onSelectTab = onSelectTab
        )
    }
}

@Composable
fun SphereArcNavDial(
    currentTab: DashboardTab,
    onSelectTab: (DashboardTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = DashboardTab.entries
    val totalCycle = tabs.size * SPHERE_STEP_DEG
    val scope = rememberCoroutineScope()
    val angleAnim = remember { Animatable(currentTab.ordinal * SPHERE_STEP_DEG) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(currentTab) {
        if (!isDragging) {
            val targetAngle = currentTab.ordinal * SPHERE_STEP_DEG
            val startAngle = angleAnim.value
            var delta = targetAngle - startAngle
            while (delta > totalCycle / 2f) delta -= totalCycle
            while (delta < -totalCycle / 2f) delta += totalCycle
            angleAnim.animateTo(
                targetValue = startAngle + delta,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .testTag("nav_sphere_dial")
            .semantics { contentDescription = "Primary sphere navigation dial. Current tab: ${currentTab.label}. Swipe horizontally or tap left and right to switch tabs." }
            .pointerInput(currentTab) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat()
                    when {
                        offset.x < w * 0.36f -> {
                            val prev = tabs[(currentTab.ordinal - 1 + tabs.size) % tabs.size]
                            onSelectTab(prev)
                        }
                        offset.x > w * 0.64f -> {
                            val next = tabs[(currentTab.ordinal + 1) % tabs.size]
                            onSelectTab(next)
                        }
                        else -> {
                            val next = tabs[(currentTab.ordinal + 1) % tabs.size]
                            onSelectTab(next)
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                // Slow, deliberate drag speed: ~160dp of horizontal drag per tab step
                val pxPerTab = 160.dp.toPx().coerceAtLeast(240f)
                val degPerPx = SPHERE_STEP_DEG / pxPerTab
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = {
                        isDragging = false
                        val snappedIdx = ((angleAnim.value / SPHERE_STEP_DEG).roundToInt() % tabs.size + tabs.size) % tabs.size
                        onSelectTab(tabs[snappedIdx])
                        scope.launch {
                            val targetAngle = snappedIdx * SPHERE_STEP_DEG
                            val startAngle = angleAnim.value
                            var delta = targetAngle - startAngle
                            while (delta > totalCycle / 2f) delta -= totalCycle
                            while (delta < -totalCycle / 2f) delta += totalCycle
                            angleAnim.animateTo(
                                targetValue = startAngle + delta,
                                animationSpec = tween(460, easing = FastOutSlowInEasing)
                            )
                        }
                    },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            angleAnim.snapTo(angleAnim.value - dragAmount * degPerPx)
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scaleX = size.width / 390f
            val scaleY = size.height / 34f
            val s = minOf(scaleX, scaleY)

            // Draw the full-width low-profile dome
            val domeTopY = 7f * scaleY
            val domePath = Path().apply {
                moveTo(0f, size.height)
                quadraticTo(size.width / 2f, -domeTopY * 1.15f, size.width, size.height)
                close()
            }
            drawPath(
                path = domePath,
                brush = Brush.radialGradient(
                    colors = listOf(SphereDomeTop, InkNavy, SphereDomeBottom),
                    center = Offset(size.width / 2f, size.height * 0.1f),
                    radius = size.width * 0.7f
                )
            )
            drawPath(
                path = domePath,
                color = InkNavy,
                style = Stroke(width = 1.4.dp.toPx())
            )

            // Dashed cream arc inside dome
            val dashedArc = Path().apply {
                moveTo(12f * scaleX, size.height)
                quadraticTo(size.width / 2f, -domeTopY * 0.85f, size.width - 12f * scaleX, size.height)
            }
            drawPath(
                path = dashedArc,
                color = PaperCream.copy(alpha = 0.48f),
                style = Stroke(
                    width = 1.1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                )
            )

            // Rotating tab nodes along the sphere arc (show apex + gentle neighbor previews)
            val cx = 195f * scaleX
            val currentAngle = angleAnim.value

            tabs.forEachIndexed { idx, tab ->
                var diff = idx * SPHERE_STEP_DEG - currentAngle
                while (diff > totalCycle / 2f) diff -= totalCycle
                while (diff < -totalCycle / 2f) diff += totalCycle

                val isApex = abs(diff) < 3.5f
                if (abs(diff) > SPHERE_STEP_DEG * 1.35f) return@forEachIndexed

                val closeness = max(0f, 1f - abs(diff) / (SPHERE_STEP_DEG * 1.25f))
                val rNode = (875f + 8f * closeness) * scaleY
                val rad = ((diff - 90f) * PI / 180.0).toFloat()
                val nodeX = cx + (rNode * (scaleX / scaleY) * 0.9f) * cos(rad)
                val nodeY = (17f * scaleY) + (1f - closeness) * 14f * scaleY
                val nodeCenter = Offset(nodeX, nodeY)
                val nodeScale = (0.76f + 0.24f * closeness) * s

                if (isApex) {
                    drawCircle(
                        color = PaperCream,
                        radius = 12.5f * nodeScale,
                        center = nodeCenter
                    )
                    drawCircle(
                        color = InkNavy,
                        radius = 12.5f * nodeScale,
                        center = nodeCenter,
                        style = Stroke(width = 1.6f * nodeScale)
                    )
                } else {
                    val ghostAlpha = if (isDragging) 0.52f + 0.25f * closeness else 0.34f
                    drawCircle(
                        color = PaperCream.copy(alpha = 0.12f),
                        radius = 10.5f * nodeScale,
                        center = nodeCenter
                    )
                    drawCircle(
                        color = PaperCream.copy(alpha = ghostAlpha),
                        radius = 10.5f * nodeScale,
                        center = nodeCenter,
                        style = Stroke(
                            width = 1f * nodeScale,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))
                        )
                    )
                }

                drawNavTabIcon(
                    tab = tab,
                    center = nodeCenter,
                    scale = 0.67f * nodeScale,
                    color = if (isApex) InkNavy else PaperCream.copy(alpha = if (isDragging) 0.72f + 0.25f * closeness else 0.55f)
                )
            }
        }
    }
}

private fun DrawScope.drawNavTabIcon(
    tab: DashboardTab,
    center: Offset,
    scale: Float,
    color: Color
) {
    val stroke = Stroke(width = 1.9f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (tab) {
        DashboardTab.HOME -> {
            val house = Path().apply {
                moveTo(center.x - 9 * scale, center.y - 1.5f * scale)
                lineTo(center.x, center.y - 9 * scale)
                lineTo(center.x + 9 * scale, center.y - 1.5f * scale)
                lineTo(center.x + 9 * scale, center.y + 8 * scale)
                lineTo(center.x + 3 * scale, center.y + 8 * scale)
                lineTo(center.x + 3 * scale, center.y + 2 * scale)
                lineTo(center.x - 3 * scale, center.y + 2 * scale)
                lineTo(center.x - 3 * scale, center.y + 8 * scale)
                lineTo(center.x - 9 * scale, center.y + 8 * scale)
                close()
            }
            drawPath(house, color = color)
        }
        DashboardTab.STATS -> {
            drawRect(color, Offset(center.x - 8 * scale, center.y), Size(3.5f * scale, 8 * scale), style = stroke)
            drawRect(color, Offset(center.x - 1.75f * scale, center.y - 6 * scale), Size(3.5f * scale, 14 * scale), style = stroke)
            drawRect(color, Offset(center.x + 4.5f * scale, center.y - 2 * scale), Size(3.5f * scale, 10 * scale), style = stroke)
        }
        DashboardTab.HABITS -> {
            drawCircle(color, 8.5f * scale, center, style = stroke)
            val check = Path().apply {
                moveTo(center.x - 3.5f * scale, center.y + 0.5f * scale)
                lineTo(center.x - 1 * scale, center.y + 3 * scale)
                lineTo(center.x + 3.5f * scale, center.y - 2 * scale)
            }
            drawPath(check, color, style = stroke)
        }
    }
}

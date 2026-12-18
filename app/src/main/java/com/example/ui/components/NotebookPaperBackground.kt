package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlowPeriwinkle
import com.example.ui.theme.LavenderBgBottom
import com.example.ui.theme.LavenderBgMid
import com.example.ui.theme.LavenderBgTop
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PastelPeriwinkle

@Composable
fun NotebookPaperBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        LavenderBgTop,
                        LavenderBgMid,
                        LavenderBgBottom
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft luminous upper-center & lower-right atmospheric washes matching reference
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        GlowPeriwinkle.copy(alpha = if (isDark) 0.34f else 0.42f),
                        GlowPeriwinkle.copy(alpha = if (isDark) 0.12f else 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.50f, h * 0.30f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.50f, h * 0.30f)
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (isDark) GlowPeriwinkle.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.58f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.22f, h * 0.62f),
                    radius = w * 0.55f
                ),
                radius = w * 0.55f,
                center = Offset(w * 0.22f, h * 0.62f)
            )

            // Delicate 4-point sparkle stars around hero areas
            drawSparkleStar(
                Offset(w * 0.86f, h * 0.17f),
                6.5.dp.toPx(),
                PastelPeriwinkle.copy(alpha = if (isDark) 0.48f else 0.75f)
            )
            drawSparkleStar(
                Offset(w * 0.14f, h * 0.41f),
                5.5.dp.toPx(),
                PastelPeriwinkle.copy(alpha = if (isDark) 0.40f else 0.65f)
            )
            drawSparkleStar(
                Offset(w * 0.88f, h * 0.64f),
                4.5.dp.toPx(),
                if (isDark) PastelPeriwinkle.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.85f)
            )
        }
        content()
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSparkleStar(
    center: Offset,
    radius: Float,
    color: Color
) {
    val inner = radius * 0.28f
    val star = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x + inner * 0.4f, center.y - inner * 0.4f, center.x + radius, center.y)
        quadraticTo(center.x + inner * 0.4f, center.y + inner * 0.4f, center.x, center.y + radius)
        quadraticTo(center.x - inner * 0.4f, center.y + inner * 0.4f, center.x - radius, center.y)
        quadraticTo(center.x - inner * 0.4f, center.y - inner * 0.4f, center.x, center.y - radius)
        close()
    }
    drawPath(star, color = color)
}

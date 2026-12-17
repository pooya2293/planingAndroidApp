package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LuminousLightColorScheme = lightColorScheme(
    primary = InkNavy,
    onPrimary = Color.White,
    primaryContainer = SurfaceContainer,
    onPrimaryContainer = InkNavy,
    secondary = PastelPeriwinkle,
    onSecondary = InkNavy,
    secondaryContainer = PastelSky,
    onSecondaryContainer = InkNavy,
    tertiary = BrightAmber,
    onTertiary = Color(0xFF291800),
    tertiaryContainer = PastelAmber,
    onTertiaryContainer = Color(0xFF291800),
    background = LavenderBgMid,
    onBackground = InkNavy,
    surface = CardWhite,
    onSurface = InkNavy,
    surfaceVariant = SurfaceLow,
    onSurfaceVariant = InkMuted,
    outline = SoftBorderBlue,
    outlineVariant = PaperRule,
    error = Color(0xFFD64550),
    onError = Color.White
)

private val LuminousShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun SketchbookTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LuminousLightColorScheme,
        typography = SketchbookTypography,
        shapes = LuminousShapes,
        content = content
    )
}

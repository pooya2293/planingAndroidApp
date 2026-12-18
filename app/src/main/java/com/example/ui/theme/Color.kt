package com.example.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

internal var isDarkThemeState by mutableStateOf(false)

// Immutable Light Mode base palette (exact reference UI tokens)
internal val LightInkNavy = Color(0xFF192758)
internal val LightInkNavyLight = Color(0xFF283A7A)
internal val LightInkMuted = Color(0xFF6A779B)
internal val LightLavenderBgTop = Color(0xFFE6ECFD)
internal val LightLavenderBgMid = Color(0xFFF3F6FF)
internal val LightLavenderBgBottom = Color(0xFFE5ECFC)
internal val LightGlowPeriwinkle = Color(0xFFBFCBF8)
internal val LightCardWhite = Color(0xFFFFFFFF)
internal val LightPaperCream = Color(0xFFFCFDFF)
internal val LightBgBase = Color(0xFFF5F7FF)
internal val LightPaperRule = Color(0xFFE4E9F8)
internal val LightSoftBorderBlue = Color(0xFFDCE4F7)
internal val LightSurfaceLow = Color(0xFFF6F8FE)
internal val LightSurfaceContainer = Color(0xFFEEF2FD)
internal val LightSurfaceHigh = Color(0xFFE6ECFA)

// Immutable Dark Mode counterpart palette
val DarkBackground = Color(0xFF121626)
val DarkSurface = Color(0xFF191F33)
val DarkOnSurface = Color(0xFFE9EEFD)
val DarkPrimary = Color(0xFFB8C6FF)
val DarkOnPrimary = Color(0xFF15255B)
val DarkSecondary = Color(0xFF9FB8F5)
val DarkTertiary = Color(0xFFF7CB72)

internal val DarkInkNavy = Color(0xFFE7EDFF)
internal val DarkInkNavyLight = Color(0xFFBFCCF6)
internal val DarkInkMuted = Color(0xFF97A6CD)
internal val DarkLavenderBgTop = Color(0xFF0E1322)
internal val DarkLavenderBgMid = Color(0xFF12182B)
internal val DarkLavenderBgBottom = Color(0xFF0F1526)
internal val DarkGlowPeriwinkle = Color(0xFF283A74)
internal val DarkCardSurface = Color(0xFF1B233A)
internal val DarkPaperCream = Color(0xFF171E33)
internal val DarkPaperRule = Color(0xFF25304F)
internal val DarkSoftBorderBlue = Color(0xFF2E3C63)
internal val DarkSurfaceLow = Color(0xFF151C30)
internal val DarkSurfaceContainer = Color(0xFF222D4A)
internal val DarkSurfaceHigh = Color(0xFF2B385B)

// Reactive semantic color tokens backed by SketchbookTheme's active light/dark mode
val InkNavy: Color
    get() = if (isDarkThemeState) DarkInkNavy else LightInkNavy
val InkNavyLight: Color
    get() = if (isDarkThemeState) DarkInkNavyLight else LightInkNavyLight
val InkMuted: Color
    get() = if (isDarkThemeState) DarkInkMuted else LightInkMuted
val OnInkNavy: Color
    get() = if (isDarkThemeState) Color(0xFF121A34) else Color.White

// Soft Lavender-Periwinkle Atmospheric Background & Floating Card Surfaces
val LavenderBgTop: Color
    get() = if (isDarkThemeState) DarkLavenderBgTop else LightLavenderBgTop
val LavenderBgMid: Color
    get() = if (isDarkThemeState) DarkLavenderBgMid else LightLavenderBgMid
val LavenderBgBottom: Color
    get() = if (isDarkThemeState) DarkLavenderBgBottom else LightLavenderBgBottom
val GlowPeriwinkle: Color
    get() = if (isDarkThemeState) DarkGlowPeriwinkle else LightGlowPeriwinkle

val CardWhite: Color
    get() = if (isDarkThemeState) DarkCardSurface else LightCardWhite
val PaperCream: Color
    get() = if (isDarkThemeState) DarkPaperCream else LightPaperCream
val LightBackground: Color
    get() = if (isDarkThemeState) DarkLavenderBgMid else LightBgBase
val PaperRule: Color
    get() = if (isDarkThemeState) DarkPaperRule else LightPaperRule
val SoftBorderBlue: Color
    get() = if (isDarkThemeState) DarkSoftBorderBlue else LightSoftBorderBlue
val SurfaceLow: Color
    get() = if (isDarkThemeState) DarkSurfaceLow else LightSurfaceLow
val SurfaceContainer: Color
    get() = if (isDarkThemeState) DarkSurfaceContainer else LightSurfaceContainer
val SurfaceHigh: Color
    get() = if (isDarkThemeState) DarkSurfaceHigh else LightSurfaceHigh
val WarmCreamSurface: Color
    get() = if (isDarkThemeState) Color(0xFF332C1A) else Color(0xFFFDF5D8)
val WarmCreamBorder: Color
    get() = if (isDarkThemeState) Color(0xFF756537) else Color(0xFFE7CE87)

// Pastel Accent & Progress Gradient Tokens
val PastelPeriwinkle = Color(0xFF9EAFF6)
val PastelSky = Color(0xFFC5DDFB)
val SkyAccent = Color(0xFF7BB9F8)
val PastelAmber = Color(0xFFF3DFA4)
val BrightAmber = Color(0xFFF6C24E)
val MatteCoral = Color(0xFFF09184)
val MatteTerracotta = Color(0xFFD96B6B)

val ProgressLavenderStart = Color(0xFFB5A7F8)
val ProgressBlueEnd = Color(0xFF7CB7F8)
val ProgressPinkStart = Color(0xFFE5A4F6)
val OnlineGreen = Color(0xFF2AC769)
val GoldCoinAccent = Color(0xFFF5BC38)
val FlameOrangeAccent = Color(0xFFFF8C42)
val WaterBlueAccent = Color(0xFF56A6F8)

val SphereDomeTop = Color(0xFF253A84)
val SphereDomeBottom = Color(0xFF142152)
val ToggleActiveThumbNavy = Color(0xFF1B2E66)
val ToggleSunGold = Color(0xFFF4CE5A)

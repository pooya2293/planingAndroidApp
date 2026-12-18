package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import java.util.Calendar
import java.util.TimeZone

const val AUTO_THEME_LIGHT_START_HOUR = 6
const val AUTO_THEME_DARK_START_HOUR = 18

val LocalIsDarkTheme = staticCompositionLocalOf { false }
val LocalToggleDarkTheme = staticCompositionLocalOf<() -> Unit> { {} }
val LocalAutoThemeEnabled = staticCompositionLocalOf { true }
val LocalSetAutoThemeEnabled = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * Returns true during the scheduled Dark Mode window: 6:00 PM (18:00) until 6:00 AM (06:00).
 */
fun isScheduledDarkTime(hour24: Int): Boolean =
    hour24 >= AUTO_THEME_DARK_START_HOUR || hour24 < AUTO_THEME_LIGHT_START_HOUR

fun isScheduledDarkTimeNow(
    nowEpochMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): Boolean {
    val calendar = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowEpochMillis
    }
    return isScheduledDarkTime(calendar.get(Calendar.HOUR_OF_DAY))
}

/**
 * Computes milliseconds until the next local 06:00 or 18:00 theme transition boundary.
 */
fun millisUntilNextThemeTransition(
    nowEpochMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    val candidates = buildList {
        for (dayOffset in 0..1) {
            for (targetHour in listOf(AUTO_THEME_LIGHT_START_HOUR, AUTO_THEME_DARK_START_HOUR)) {
                val cal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowEpochMillis
                    if (dayOffset > 0) {
                        add(Calendar.DAY_OF_YEAR, dayOffset)
                    }
                    set(Calendar.HOUR_OF_DAY, targetHour)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (cal.timeInMillis > nowEpochMillis) {
                    add(cal.timeInMillis)
                }
            }
        }
    }
    val nextTransitionMillis = candidates.minOrNull() ?: (nowEpochMillis + 60_000L)
    return (nextTransitionMillis - nowEpochMillis).coerceAtLeast(1_000L)
}

object ThemePreferences {
    const val DEFAULT_USER_KEY = "default"
    private const val PREFS_NAME = "app_theme_prefs"
    private const val LEGACY_KEY_DARK_MODE = "dark_mode_enabled"
    private const val KEY_DARK_MODE_PREFIX = "dark_mode_enabled::"
    private const val KEY_AUTO_THEME_PREFIX = "auto_theme_enabled::"

    private fun normalizeUserKey(userKey: String?): String =
        userKey?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_USER_KEY

    private fun darkModeKey(userKey: String?): String =
        "$KEY_DARK_MODE_PREFIX${normalizeUserKey(userKey)}"

    private fun autoThemeKey(userKey: String?): String =
        "$KEY_AUTO_THEME_PREFIX${normalizeUserKey(userKey)}"

    fun isDarkMode(context: Context, userKey: String? = DEFAULT_USER_KEY): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val scopedKey = darkModeKey(userKey)
        if (prefs.contains(scopedKey)) {
            return prefs.getBoolean(scopedKey, false)
        }
        return if (normalizeUserKey(userKey) == DEFAULT_USER_KEY) {
            prefs.getBoolean(LEGACY_KEY_DARK_MODE, false)
        } else {
            false
        }
    }

    fun setDarkMode(context: Context, enabled: Boolean, userKey: String? = DEFAULT_USER_KEY) {
        val editor = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(darkModeKey(userKey), enabled)
        if (normalizeUserKey(userKey) == DEFAULT_USER_KEY) {
            editor.putBoolean(LEGACY_KEY_DARK_MODE, enabled)
        }
        editor.apply()
    }

    fun isAutoThemeEnabled(context: Context, userKey: String? = DEFAULT_USER_KEY): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(autoThemeKey(userKey), true)

    fun setAutoThemeEnabled(context: Context, enabled: Boolean, userKey: String? = DEFAULT_USER_KEY) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(autoThemeKey(userKey), enabled)
            .apply()
    }

    fun resolveEffectiveDarkTheme(
        context: Context,
        userKey: String? = DEFAULT_USER_KEY,
        nowEpochMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean = if (isAutoThemeEnabled(context, userKey)) {
        isScheduledDarkTimeNow(nowEpochMillis, timeZone)
    } else {
        isDarkMode(context, userKey)
    }

    fun clearUserPreferences(context: Context, userKey: String? = DEFAULT_USER_KEY) {
        val editor = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(darkModeKey(userKey))
            .remove(autoThemeKey(userKey))
        if (normalizeUserKey(userKey) == DEFAULT_USER_KEY) {
            editor.remove(LEGACY_KEY_DARK_MODE)
        }
        editor.apply()
    }
}

private val LuminousLightColorScheme = lightColorScheme(
    primary = LightInkNavy,
    onPrimary = Color.White,
    primaryContainer = LightSurfaceContainer,
    onPrimaryContainer = LightInkNavy,
    secondary = PastelPeriwinkle,
    onSecondary = LightInkNavy,
    secondaryContainer = PastelSky,
    onSecondaryContainer = LightInkNavy,
    tertiary = BrightAmber,
    onTertiary = Color(0xFF291800),
    tertiaryContainer = PastelAmber,
    onTertiaryContainer = Color(0xFF291800),
    background = LightLavenderBgMid,
    onBackground = LightInkNavy,
    surface = LightCardWhite,
    onSurface = LightInkNavy,
    surfaceVariant = LightSurfaceLow,
    onSurfaceVariant = LightInkMuted,
    outline = LightSoftBorderBlue,
    outlineVariant = LightPaperRule,
    error = Color(0xFFD64550),
    onError = Color.White
)

private val LuminousDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkSurfaceContainer,
    onPrimaryContainer = DarkOnSurface,
    secondary = DarkSecondary,
    onSecondary = DarkOnPrimary,
    secondaryContainer = DarkSurfaceHigh,
    onSecondaryContainer = DarkOnSurface,
    tertiary = DarkTertiary,
    onTertiary = Color(0xFF291800),
    tertiaryContainer = Color(0xFF3E331A),
    onTertiaryContainer = DarkTertiary,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkCardSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceLow,
    onSurfaceVariant = DarkInkMuted,
    outline = DarkSoftBorderBlue,
    outlineVariant = DarkPaperRule,
    error = Color(0xFFFF6B76),
    onError = Color(0xFF3C000A)
)

private val LuminousShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SketchbookTheme(
    darkTheme: Boolean = false,
    onToggleDarkTheme: () -> Unit = {},
    autoThemeEnabled: Boolean = false,
    onSetAutoThemeEnabled: (Boolean) -> Unit = {},
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    SideEffect {
        if (isDarkThemeState != darkTheme) {
            isDarkThemeState = darkTheme
        }
        if (!view.isInEditMode) {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val colorScheme = if (darkTheme) LuminousDarkColorScheme else LuminousLightColorScheme

    CompositionLocalProvider(
        LocalIsDarkTheme provides darkTheme,
        LocalToggleDarkTheme provides onToggleDarkTheme,
        LocalAutoThemeEnabled provides autoThemeEnabled,
        LocalSetAutoThemeEnabled provides onSetAutoThemeEnabled
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SketchbookTypography,
            shapes = LuminousShapes,
            content = content
        )
    }
}

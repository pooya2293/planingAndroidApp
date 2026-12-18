package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.auth.ActiveAuthUser
import com.example.auth.AuthMode
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.LocalAutoThemeEnabled
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SketchbookTheme
import com.example.ui.theme.ThemePreferences
import com.example.ui.theme.isDarkThemeState
import com.example.ui.theme.isScheduledDarkTime
import com.example.ui.theme.isScheduledDarkTimeNow
import com.example.ui.theme.millisUntilNextThemeTransition
import com.example.ui.viewmodel.AuthUiFeedback
import com.example.ui.viewmodel.WellnessUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AutomaticThemeSwitchingTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @After
    fun tearDown() {
        val app = RuntimeEnvironment.getApplication()
        ThemePreferences.clearUserPreferences(app, ThemePreferences.DEFAULT_USER_KEY)
        ThemePreferences.clearUserPreferences(app, "google:userA")
        ThemePreferences.clearUserPreferences(app, "google:userB")
        isDarkThemeState = false
    }

    private fun epochFor(hour: Int, minute: Int, second: Int = 0, tz: TimeZone): Long =
        Calendar.getInstance(tz).apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, 18)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, second)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun scheduleWindow_darkFrom18To06_lightFrom06To18() {
        assertTrue(isScheduledDarkTime(0))
        assertTrue(isScheduledDarkTime(5))
        assertFalse(isScheduledDarkTime(6))
        assertFalse(isScheduledDarkTime(12))
        assertFalse(isScheduledDarkTime(17))
        assertTrue(isScheduledDarkTime(18))
        assertTrue(isScheduledDarkTime(23))

        val utc = TimeZone.getTimeZone("UTC")
        assertTrue(isScheduledDarkTimeNow(epochFor(5, 59, 59, utc), utc))
        assertFalse(isScheduledDarkTimeNow(epochFor(6, 0, 0, utc), utc))
        assertFalse(isScheduledDarkTimeNow(epochFor(17, 59, 59, utc), utc))
        assertTrue(isScheduledDarkTimeNow(epochFor(18, 0, 0, utc), utc))
    }

    @Test
    fun scheduleWindow_respectsDifferentTimeZones() {
        val utc = TimeZone.getTimeZone("UTC")
        val tokyo = TimeZone.getTimeZone("Asia/Tokyo") // UTC+9
        // 12:00 UTC is 21:00 JST
        val instant = epochFor(12, 0, 0, utc)

        assertFalse(isScheduledDarkTimeNow(instant, utc))
        assertTrue(isScheduledDarkTimeNow(instant, tokyo))
    }

    @Test
    fun millisUntilNextThemeTransition_targetsExactNextBoundary() {
        val utc = TimeZone.getTimeZone("UTC")

        // 05:59:30 -> 30s until 06:00:00
        assertEquals(30_000L, millisUntilNextThemeTransition(epochFor(5, 59, 30, utc), utc))
        // 06:00:00 -> 12h until 18:00:00
        assertEquals(12L * 3_600_000L, millisUntilNextThemeTransition(epochFor(6, 0, 0, utc), utc))
        // 17:59:45 -> 15s until 18:00:00
        assertEquals(15_000L, millisUntilNextThemeTransition(epochFor(17, 59, 45, utc), utc))
        // 18:00:00 -> 12h until next day's 06:00:00
        assertEquals(12L * 3_600_000L, millisUntilNextThemeTransition(epochFor(18, 0, 0, utc), utc))
    }

    @Test
    fun themePreferences_defaultsAutoEnabledTrue_andIsolatesPerUser() {
        val app = RuntimeEnvironment.getApplication()
        val utc = TimeZone.getTimeZone("UTC")
        val daytime = epochFor(11, 0, 0, utc)
        val nighttime = epochFor(20, 0, 0, utc)

        // Default is ON for every account
        assertTrue(ThemePreferences.isAutoThemeEnabled(app, "google:userA"))
        assertTrue(ThemePreferences.isAutoThemeEnabled(app, "google:userB"))
        assertFalse(ThemePreferences.resolveEffectiveDarkTheme(app, "google:userA", daytime, utc))
        assertTrue(ThemePreferences.resolveEffectiveDarkTheme(app, "google:userA", nighttime, utc))

        // Disable auto for userA and pin dark mode
        ThemePreferences.setAutoThemeEnabled(app, false, "google:userA")
        ThemePreferences.setDarkMode(app, true, "google:userA")

        // userA stays dark even during daytime
        assertFalse(ThemePreferences.isAutoThemeEnabled(app, "google:userA"))
        assertTrue(ThemePreferences.resolveEffectiveDarkTheme(app, "google:userA", daytime, utc))

        // userB remains completely isolated with auto ON
        assertTrue(ThemePreferences.isAutoThemeEnabled(app, "google:userB"))
        assertFalse(ThemePreferences.resolveEffectiveDarkTheme(app, "google:userB", daytime, utc))
        assertTrue(ThemePreferences.resolveEffectiveDarkTheme(app, "google:userB", nighttime, utc))
    }

    @Test
    fun profileSettings_toggleAutoTheme_preservesThemeWhenOff_andReappliesScheduleWhenOn() {
        val app = RuntimeEnvironment.getApplication()
        val utc = TimeZone.getTimeZone("UTC")
        val simulatedNow = epochFor(21, 0, 0, utc) // 9:00 PM -> scheduled Dark Mode
        val userKey = "google:userA"

        var observedAuto = false
        var observedDark = false

        val fakeUser = ActiveAuthUser(
            sessionKey = userKey,
            mode = AuthMode.GOOGLE,
            username = "Test User",
            email = "test@example.com",
            googleUid = "userA"
        )

        composeTestRule.setContent {
            var autoEnabled by remember { mutableStateOf(true) }
            var isDark by remember { mutableStateOf(isScheduledDarkTimeNow(simulatedNow, utc)) }

            SketchbookTheme(
                darkTheme = isDark,
                autoThemeEnabled = autoEnabled,
                onSetAutoThemeEnabled = { enabled ->
                    autoEnabled = enabled
                    ThemePreferences.setAutoThemeEnabled(app, enabled, userKey)
                    if (enabled) {
                        val scheduledDark = isScheduledDarkTimeNow(simulatedNow, utc)
                        isDark = scheduledDark
                        isDarkThemeState = scheduledDark
                    } else {
                        ThemePreferences.setDarkMode(app, isDark, userKey)
                    }
                },
                onToggleDarkTheme = {
                    val next = !isDark
                    isDark = next
                    isDarkThemeState = next
                    ThemePreferences.setDarkMode(app, next, userKey)
                }
            ) {
                observedAuto = LocalAutoThemeEnabled.current
                observedDark = LocalIsDarkTheme.current

                ProfileScreen(
                    uiState = WellnessUiState(),
                    activeUser = fakeUser,
                    authFeedback = AuthUiFeedback(),
                    onPickProfilePhoto = {},
                    onUpdateUsername = {},
                    onChangePassword = { _, _, _ -> },
                    onClearAuthFeedback = {},
                    onSignOut = {},
                    onOpenAiDrawer = {},
                    onBackHome = {}
                )
            }
        }

        // Starts ON with Dark Mode active at 21:00
        composeTestRule.onNodeWithText("Automatic Theme Switching").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("auto_theme_switch").assertIsOn()
        assertTrue(observedAuto)
        assertTrue(observedDark)

        // Turn OFF -> preserves current Dark Mode and persists preference
        composeTestRule.onNodeWithTag("auto_theme_switch").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("auto_theme_switch").assertIsOff()
        assertFalse(observedAuto)
        assertTrue(observedDark)
        assertFalse(ThemePreferences.isAutoThemeEnabled(app, userKey))
        assertTrue(ThemePreferences.isDarkMode(app, userKey))

        // Simulate user manually switching to Light while auto is OFF
        composeTestRule.runOnIdle {
            ThemePreferences.setDarkMode(app, false, userKey)
        }

        // Turn ON -> immediately reapplies scheduled Dark Mode for 21:00
        composeTestRule.onNodeWithTag("auto_theme_switch").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("auto_theme_switch").assertIsOn()
        assertTrue(observedAuto)
        assertTrue(observedDark)
        assertTrue(ThemePreferences.isAutoThemeEnabled(app, userKey))
    }
}

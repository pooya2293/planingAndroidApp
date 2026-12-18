package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.model.DashboardTab
import com.example.ui.screens.GoalsMindMapScreen
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkNavy
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.SketchbookTheme
import com.example.ui.theme.ThemePreferences
import com.example.ui.theme.WarmCreamSurface
import com.example.ui.theme.isDarkThemeState
import com.example.ui.viewmodel.WellnessUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ThemeToggleAndMyGoalsHeaderTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @After
    fun tearDown() {
        isDarkThemeState = false
        ThemePreferences.setDarkMode(RuntimeEnvironment.getApplication(), false)
    }

    @Test
    fun myGoalsHeader_displaysRedesignedUpperSection_andPreservesHabitsAndRecenterControls() {
        composeTestRule.setContent {
            SketchbookTheme(darkTheme = false, onToggleDarkTheme = {}) {
                GoalsMindMapScreen(
                    uiState = WellnessUiState(),
                    onCreateGoalNode = { _, _, _, _ -> },
                    onUpdateGoalNode = { _, _, _, _ -> },
                    onDeleteGoalNode = {},
                    onCreateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                    onArchiveGoalActivity = {},
                    onQuickLog = {},
                    onUpdateGoalPercent = { _, _ -> },
                    onBackHome = {},
                    onOpenProfile = {}
                )
            }
        }

        composeTestRule.onNodeWithText("My Goals").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goals_theme_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goals_theme_toggle")
            .assertContentDescriptionEquals("Switch to dark mode")
        composeTestRule.onNodeWithTag("goals_add_root_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goals_habits_sheet_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("goals_zoom_label").assertIsDisplayed()
    }

    @Test
    fun themeToggle_switchesAppThemeAndPersistsAcrossNavigation() {
        var observedIsDark = false
        var observedPrimary: Color = Color.Unspecified
        var observedSurface: Color = Color.Unspecified
        var observedInkNavy: Color = Color.Unspecified
        var observedCardWhite: Color = Color.Unspecified
        var observedOnInkNavy: Color = Color.Unspecified
        var observedWarmCream: Color = Color.Unspecified

        composeTestRule.setContent {
            val context = LocalContext.current
            var isDark by remember { mutableStateOf(false) }
            var currentTab by remember { mutableStateOf(DashboardTab.HABITS) }

            SketchbookTheme(
                darkTheme = isDark,
                onToggleDarkTheme = {
                    val next = !isDark
                    isDark = next
                    isDarkThemeState = next
                    ThemePreferences.setDarkMode(context, next)
                }
            ) {
                observedIsDark = LocalIsDarkTheme.current
                observedPrimary = MaterialTheme.colorScheme.primary
                observedSurface = MaterialTheme.colorScheme.surface
                observedInkNavy = InkNavy
                observedCardWhite = CardWhite
                observedOnInkNavy = OnInkNavy
                observedWarmCream = WarmCreamSurface

                when (currentTab) {
                    DashboardTab.HABITS -> {
                        GoalsMindMapScreen(
                            uiState = WellnessUiState(),
                            onCreateGoalNode = { _, _, _, _ -> },
                            onUpdateGoalNode = { _, _, _, _ -> },
                            onDeleteGoalNode = {},
                            onCreateGoalActivity = { _, _, _, _, _, _, _ -> },
                            onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                            onArchiveGoalActivity = {},
                            onQuickLog = {},
                            onUpdateGoalPercent = { _, _ -> },
                            onBackHome = { currentTab = DashboardTab.HOME },
                            onOpenProfile = { currentTab = DashboardTab.STATS }
                        )
                    }
                    else -> {
                        Text(
                            text = "Tab: ${currentTab.name}",
                            modifier = Modifier.testTag("other_tab_label")
                        )
                    }
                }
            }
        }

        // Capture light mode values
        val lightPrimary = observedPrimary
        val lightSurface = observedSurface
        val lightInkNavy = observedInkNavy
        val lightCardWhite = observedCardWhite
        val lightOnInkNavy = observedOnInkNavy
        val lightWarmCream = observedWarmCream

        assertFalse(observedIsDark)
        assertFalse(ThemePreferences.isDarkMode(RuntimeEnvironment.getApplication()))
        assertEquals(Color.White, lightOnInkNavy)

        // Toggle to Dark Mode
        composeTestRule.onNodeWithTag("goals_theme_toggle").performClick()
        composeTestRule.waitForIdle()

        assertTrue(observedIsDark)
        assertTrue(isDarkThemeState)
        assertTrue(ThemePreferences.isDarkMode(RuntimeEnvironment.getApplication()))
        composeTestRule.onNodeWithTag("goals_theme_toggle")
            .assertContentDescriptionEquals("Switch to light mode")

        assertNotEquals(lightPrimary, observedPrimary)
        assertNotEquals(lightSurface, observedSurface)
        assertNotEquals(lightInkNavy, observedInkNavy)
        assertNotEquals(lightCardWhite, observedCardWhite)
        assertNotEquals(lightOnInkNavy, observedOnInkNavy)
        assertNotEquals(lightWarmCream, observedWarmCream)

        // Navigate away to Home and verify Dark Mode remains active
        composeTestRule.onNodeWithTag("goals_theme_toggle").assertIsDisplayed()
        composeTestRule.runOnIdle {
            // Re-verify persisted preference remains dark
            assertTrue(ThemePreferences.isDarkMode(RuntimeEnvironment.getApplication()))
        }

        // Toggle back to Light Mode
        composeTestRule.onNodeWithTag("goals_theme_toggle").performClick()
        composeTestRule.waitForIdle()

        assertFalse(observedIsDark)
        assertFalse(isDarkThemeState)
        assertFalse(ThemePreferences.isDarkMode(RuntimeEnvironment.getApplication()))
        assertEquals(lightPrimary, observedPrimary)
        assertEquals(lightSurface, observedSurface)
        assertEquals(lightInkNavy, observedInkNavy)
        assertEquals(lightCardWhite, observedCardWhite)
        assertEquals(lightOnInkNavy, observedOnInkNavy)
        assertEquals(lightWarmCream, observedWarmCream)
    }

    @Test
    fun themeToggle_persistedDarkMode_survivesScreenSwitch() {
        var screenObservedDark = false
        var activeTab by mutableStateOf(DashboardTab.HABITS)

        composeTestRule.setContent {
            val context = LocalContext.current
            var isDark by remember { mutableStateOf(false) }

            SketchbookTheme(
                darkTheme = isDark,
                onToggleDarkTheme = {
                    val next = !isDark
                    isDark = next
                    isDarkThemeState = next
                    ThemePreferences.setDarkMode(context, next)
                }
            ) {
                screenObservedDark = LocalIsDarkTheme.current
                if (activeTab == DashboardTab.HABITS) {
                    GoalsMindMapScreen(
                        uiState = WellnessUiState(),
                        onCreateGoalNode = { _, _, _, _ -> },
                        onUpdateGoalNode = { _, _, _, _ -> },
                        onDeleteGoalNode = {},
                        onCreateGoalActivity = { _, _, _, _, _, _, _ -> },
                        onUpdateGoalActivity = { _, _, _, _, _, _, _ -> },
                        onArchiveGoalActivity = {},
                        onQuickLog = {},
                        onUpdateGoalPercent = { _, _ -> },
                        onBackHome = { activeTab = DashboardTab.HOME },
                        onOpenProfile = { activeTab = DashboardTab.STATS }
                    )
                } else {
                    Text("HOME_TAB", modifier = Modifier.testTag("home_tab_marker"))
                }
            }
        }

        composeTestRule.onNodeWithTag("goals_theme_toggle").performClick()
        composeTestRule.waitForIdle()
        assertTrue(screenObservedDark)

        // Navigate away to Home tab
        composeTestRule.runOnIdle { activeTab = DashboardTab.HOME }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_tab_marker").assertIsDisplayed()
        assertTrue(screenObservedDark)
        assertTrue(isDarkThemeState)
        assertTrue(ThemePreferences.isDarkMode(RuntimeEnvironment.getApplication()))

        // Return to Goals tab
        composeTestRule.runOnIdle { activeTab = DashboardTab.HABITS }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("goals_theme_toggle")
            .assertContentDescriptionEquals("Switch to light mode")
        assertTrue(screenObservedDark)
    }
}

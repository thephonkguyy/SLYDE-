package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.model.AppSettings
import com.example.ui.components.FirstTimeTutorialDialog
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirstTimeTutorialTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun appSettings_defaultsToFirstTimeTutorialPending() {
        val defaultSettings = AppSettings()
        assertFalse(defaultSettings.tutorialCompleted)
        assertFalse(defaultSettings.dontShowTutorialAgain)
    }

    @Test
    fun preferencesManager_tutorialPreferencesFlowCorrectly() = runBlocking {
        val prefs = PreferencesManager(context)
        prefs.resetTutorial()

        var current = prefs.settingsFlow.first()
        assertFalse(current.tutorialCompleted)
        assertFalse(current.dontShowTutorialAgain)

        prefs.setTutorialCompleted(true)
        current = prefs.settingsFlow.first()
        assertTrue(current.tutorialCompleted)
        assertFalse(current.dontShowTutorialAgain)

        prefs.setDontShowTutorialAgain(true)
        current = prefs.settingsFlow.first()
        assertTrue(current.tutorialCompleted)
        assertTrue(current.dontShowTutorialAgain)

        prefs.resetTutorial()
        current = prefs.settingsFlow.first()
        assertFalse(current.tutorialCompleted)
        assertFalse(current.dontShowTutorialAgain)
    }

    @Test
    fun tutorialDialog_rendersWelcomeCardAndFirstStep() {
        var dismissed = false
        var dontShowAgainResult = false

        composeTestRule.setContent {
            SlydeFixTheme {
                FirstTimeTutorialDialog(
                    animationsEnabled = false,
                    onDismiss = { dontShow ->
                        dismissed = true
                        dontShowAgainResult = dontShow
                    }
                )
            }
        }

        // Welcome Header
        composeTestRule.onNodeWithText("Welcome to SLYDE!").assertIsDisplayed()
        composeTestRule.onNodeWithText("Your files, your space. Let's show you around.").assertIsDisplayed()

        // Step 1: Home
        composeTestRule.onNodeWithText("Step 1 of 7").assertIsDisplayed()
        composeTestRule.onNodeWithText("Home").assertIsDisplayed()
        composeTestRule.onNodeWithText("Everything starts here. Check your storage and find your recent files.").assertIsDisplayed()

        // Controls
        composeTestRule.onNodeWithTag("tutorial_skip_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tutorial_next_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("tutorial_dont_show_again_checkbox").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun tutorialDialog_navigatesAllStepsToGetStarted() {
        var dismissed = false
        var dontShowAgainResult = false

        composeTestRule.setContent {
            SlydeFixTheme {
                FirstTimeTutorialDialog(
                    animationsEnabled = false,
                    onDismiss = { dontShow ->
                        dismissed = true
                        dontShowAgainResult = dontShow
                    }
                )
            }
        }

        // Toggle "Don't show again"
        composeTestRule.onNodeWithTag("tutorial_dont_show_again_checkbox").performScrollTo().performClick()

        // Step 1 -> 2 (Explorer)
        composeTestRule.onNodeWithTag("tutorial_next_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Step 2 of 7").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Explorer").performScrollTo().assertIsDisplayed()

        // Step 2 -> 3 (Gallery)
        composeTestRule.onNodeWithTag("tutorial_next_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Step 3 of 7").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Gallery").performScrollTo().assertIsDisplayed()

        // Step 3 -> 4 (Media Player)
        composeTestRule.onNodeWithTag("tutorial_next_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Step 4 of 7").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Media Player").performScrollTo().assertIsDisplayed()

        // Step 4 -> 5 (Swipe Cleaner)
        composeTestRule.onNodeWithTag("tutorial_next_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Step 5 of 7").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Swipe Cleaner").performScrollTo().assertIsDisplayed()

        // Step 5 -> 6 (Private Vault)
        composeTestRule.onNodeWithTag("tutorial_next_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Step 6 of 7").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Private Vault").performScrollTo().assertIsDisplayed()

        // Step 6 -> 7 (Trash)
        composeTestRule.onNodeWithTag("tutorial_next_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Step 7 of 7").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Trash").performScrollTo().assertIsDisplayed()

        // Final Step button is "Get Started"
        composeTestRule.onNodeWithTag("tutorial_get_started_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Get Started").performScrollTo().assertIsDisplayed()

        // Click Get Started
        assertFalse(dismissed)
        composeTestRule.onNodeWithTag("tutorial_get_started_button").performScrollTo().performClick()
        assertTrue(dismissed)
        assertTrue(dontShowAgainResult)
    }

    @Test
    fun tutorialDialog_skipButtonDismissesImmediately() {
        var dismissed = false
        var dontShowAgainResult = false

        composeTestRule.setContent {
            SlydeFixTheme {
                FirstTimeTutorialDialog(
                    animationsEnabled = false,
                    onDismiss = { dontShow ->
                        dismissed = true
                        dontShowAgainResult = dontShow
                    }
                )
            }
        }

        assertFalse(dismissed)
        composeTestRule.onNodeWithTag("tutorial_skip_button").performClick()
        assertTrue(dismissed)
        assertFalse(dontShowAgainResult)
    }
}

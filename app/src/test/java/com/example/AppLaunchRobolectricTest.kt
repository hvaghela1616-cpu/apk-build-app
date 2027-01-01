package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AppLaunchRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesAndNavigatesAllTabsAndCoreFlows() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_create").performClick()
        composeRule.waitForIdle()

        // Switch to ZIP mode and test built-in Sample ZIP
        composeRule.onNodeWithTag("mode_zip_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("try_sample_zip_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag("zip_result_card").assertIsDisplayed()
            }.isSuccess
        }
        composeRule.onNodeWithText("SampleApp-nested.zip").assertIsDisplayed()

        // Test Zip-Slip block guard directly from Home shortcut
        composeRule.onNodeWithTag("nav_home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_zip_card").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_zip_slip_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithText("untrusted-traversal.zip").assertIsDisplayed()
            }.isSuccess
        }

        // Switch back to Prompt -> Load Template
        composeRule.onNodeWithTag("mode_prompt_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("load_template_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Releases, Builds, and Home tabs
        composeRule.onNodeWithTag("nav_releases").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_builds").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_home").performClick()
        composeRule.waitForIdle()

        // Open Connect GitHub sheet and verify all 3 options render cleanly
        composeRule.onNodeWithTag("connect_with_token_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("github_tab_0").assertIsDisplayed()
        composeRule.onNodeWithTag("github_tab_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("github_tab_2").performClick()
        composeRule.waitForIdle()
    }
}

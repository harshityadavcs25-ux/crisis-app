package app.crisis

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLaunchTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appLaunches_andRendersOnboardingOrNav() {
        // Either onboarding (first-run, default) or the bottom-nav tabs must render.
        composeTestRule.waitForIdle()
        // The welcome string ships in onboarding; the Map nav label ships in the nav host.
        // One of these must be visible.
        var welcomeFound = false
        var mapFound = false
        runCatching {
            composeTestRule.onNodeWithText("For when the network goes down.").assertIsDisplayed()
            welcomeFound = true
        }
        runCatching {
            composeTestRule.onNodeWithText("Map").assertIsDisplayed()
            mapFound = true
        }
        assert(welcomeFound || mapFound) {
            "Neither onboarding welcome nor Map tab is visible after app launch."
        }
    }
}

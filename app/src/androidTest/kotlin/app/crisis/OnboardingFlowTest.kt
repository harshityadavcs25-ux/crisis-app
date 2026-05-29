package app.crisis

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.crisis.data.Settings
import app.crisis.data.Storage
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingFlowTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun markOnboardingDone() {
        // Skip onboarding so the test starts in the main nav.
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { Settings(ctx).setOnboardingDone(true) }
    }

    @Test
    fun bottomNav_hasFourTabs() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Map").assertIsDisplayed()
        composeTestRule.onNodeWithText("Chat").assertIsDisplayed()
        composeTestRule.onNodeWithText("Downloads").assertIsDisplayed()
        composeTestRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun chat_showsMissingModelPane_whenNoModelOnDisk() {
        // Ensure the model file does not exist
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        Storage.defaultModelFile(ctx).delete()

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Chat").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("No AI model on this device").assertIsDisplayed()
    }

    @Test
    fun downloads_showsModelMissingState_byDefault() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        Storage.defaultModelFile(ctx).delete()

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Downloads").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("AI model").assertIsDisplayed()
        composeTestRule.onNodeWithText("Not installed").assertIsDisplayed()
    }

    @Test
    fun settings_rendersSliders() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("AI model parameters").assertIsDisplayed()
        composeTestRule.onNodeWithText("Temperature").assertIsDisplayed()
    }
}

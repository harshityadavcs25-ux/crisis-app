package app.crisis

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.crisis.data.Settings
import app.crisis.data.Storage
import app.crisis.feature.chat.LlmRuntime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatStreamingTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking { Settings(ctx).setOnboardingDone(true) }

        // Make hasModelOnDisk() return true so the chat input pane shows.
        val modelFile = Storage.defaultModelFile(ctx)
        modelFile.parentFile?.mkdirs()
        modelFile.writeBytes(ByteArray(8))

        // Inject a synthetic streaming provider that mimics Gemma 4: a hidden
        // reasoning channel followed by the user-facing answer, streamed token
        // by token. This proves the entire UI streaming pipeline works.
        LlmRuntime.streamOverride = { _ ->
            flow {
                val hidden = "<|channel>thought The user is in a crisis. I should give clear first-aid steps.<channel|>"
                val visible = "Apply firm pressure to the wound with a clean cloth. Elevate the limb above the heart. Call for help. Do not remove the cloth even if it soaks through; add another on top."
                // Emit the reasoning chunk all at once (the filter will eat it).
                emit(hidden)
                // Then stream the visible answer in word-sized chunks.
                visible.split(" ").forEachIndexed { i, word ->
                    emit(if (i == 0) word else " $word")
                    delay(30)
                }
            }
        }
    }

    @After
    fun tearDown() {
        LlmRuntime.streamOverride = null
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        Storage.defaultModelFile(ctx).delete()
    }

    @Test
    fun chat_streamsTokens_andStripsReasoningChannel() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Chat").performClick()
        composeTestRule.waitForIdle()

        // Tap the example prompt that the plan's verification calls out.
        composeTestRule.onNodeWithText("First aid for heavy bleeding").performClick()

        // Wait for streaming to complete (~5s of word emits + buffer).
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule.onAllNodesWithSubstring("Apply firm pressure")
                .fetchSemanticsNodes().isNotEmpty()
        }

        // The user prompt rendered.
        composeTestRule.onNodeWithText("First aid for heavy bleeding").assertIsDisplayed()
        // The streamed visible answer rendered. The reasoning block ("crisis", "first-aid steps")
        // was inside <|channel>thought ... <channel|> and must be filtered out.
        composeTestRule.onAllNodesWithSubstring("Apply firm pressure").assertCountAtLeastOne()
        composeTestRule.onAllNodesWithSubstring("Elevate the limb").assertCountAtLeastOne()
        composeTestRule.onAllNodesWithSubstring("crisis").assertNoneVisible()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountAtLeastOne() {
        if (fetchSemanticsNodes().isEmpty()) {
            throw AssertionError("Expected at least one matching node, got 0")
        }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertNoneVisible() {
        val n = fetchSemanticsNodes().size
        if (n > 0) {
            throw AssertionError("Expected 0 matching nodes (reasoning text leaked), got $n")
        }
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithSubstring(
        text: String,
    ) = onAllNodes(androidx.compose.ui.test.hasText(text, substring = true))
}

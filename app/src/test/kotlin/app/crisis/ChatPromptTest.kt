package app.crisis.feature.chat

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPromptTest {

    @Test fun systemPromptIsNotEmpty() {
        assertNotNull(DEFAULT_SYSTEM_PROMPT)
        assertTrue(DEFAULT_SYSTEM_PROMPT.isNotBlank())
    }

    @Test fun systemPromptMentionsOffline() {
        assertTrue(DEFAULT_SYSTEM_PROMPT.lowercase().contains("offline"))
    }

    @Test fun systemPromptEnablesGemma4ReasoningChannel() {
        // Gemma 4 routes reasoning through a separate channel when the system
        // prompt opens with the <|think|> control token. See model card.
        assertTrue(DEFAULT_SYSTEM_PROMPT.startsWith("<|think|>"))
    }
}


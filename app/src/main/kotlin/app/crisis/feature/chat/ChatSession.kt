package app.crisis.feature.chat

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

data class ContentPart(val type: String, val value: String)

fun buildMultimodalContents(text: String, attachments: List<Attachment>): List<ContentPart> {
    val parts = mutableListOf<ContentPart>()
    for (att in attachments) {
        when (att) {
            is Attachment.Image -> parts.add(ContentPart("image", att.path))
            is Attachment.Audio -> parts.add(ContentPart("audio", att.path))
            is Attachment.Document -> {
                val ext = att.path.substringAfterLast('.', "").lowercase()
                if (ext == "txt" || ext == "md") {
                    val text = java.io.File(att.path).readText()
                    parts.add(ContentPart("text", text))
                } else {
                    parts.add(ContentPart("image", att.path))
                }
            }
        }
    }
    if (text.isNotBlank()) {
        parts.add(ContentPart("text", text))
    }
    return parts
}

/**
 * Wraps a LiteRT-LM [Conversation] and exposes streaming partial-token output
 * as a Flow<String>.
 *
 * LiteRT-LM streaming model:
 *   - [Conversation.sendMessageAsync] returns a `Flow<Message>`. Each partial
 *     emission is a `Message` whose `toString()` is the latest text chunk.
 *   - The conversation tracks system prompt + history internally; we just feed
 *     the user message and consume the stream.
 *
 * Gemma 4 reasoning channel:
 *   - When the engine is in "thinking" mode, partial tokens may include a
 *     `<|channel>thought ... <channel|>` block before the user-facing answer.
 *   - We strip that block on the fly so users only see the final response,
 *     while still letting the model reason internally.
 */
class ChatSession(
    engine: Engine,
    temperature: Float,
    topK: Int,
    topP: Float,
    systemPrompt: String,
) : AutoCloseable {

    private val conversation: Conversation = engine.createConversation(
        ConversationConfig(
            systemInstruction = Contents.of(systemPrompt),
            samplerConfig = SamplerConfig(
                topK = topK,
                topP = topP.toDouble(),
                temperature = temperature.toDouble(),
            ),
        ),
    )

    /** Stream a model response for [userPrompt]. Emits incremental partial tokens. */
    fun stream(userPrompt: String, attachments: List<Attachment> = emptyList()): Flow<String> = flow {
        val filter = ReasoningChannelFilter()
        if (attachments.isEmpty()) {
            conversation.sendMessageAsync(userPrompt).collect { message ->
                val partial = message.toString()
                val visible = filter.feed(partial)
                if (visible.isNotEmpty()) emit(visible)
            }
        } else {
            val parts = buildMultimodalContents(userPrompt, attachments)
            val contentList = parts.map { part ->
                when (part.type) {
                    "image" -> Content.ImageFile(part.value)
                    "audio" -> Content.AudioFile(part.value)
                    else -> Content.Text(part.value)
                }
            }
            conversation.sendMessageAsync(Contents.of(*contentList.toTypedArray())).collect { message ->
                val partial = message.toString()
                val visible = filter.feed(partial)
                if (visible.isNotEmpty()) emit(visible)
            }
        }
    }

    override fun close() {
        conversation.close()
    }
}

/**
 * Strips Gemma 4's `<|channel>thought ... <channel|>` reasoning block from a
 * stream of token chunks, returning only the user-facing portion. Tolerates
 * the delimiter being split across chunks.
 */
internal class ReasoningChannelFilter {
    private enum class State { Visible, InThinking, MaybeOpen, MaybeClose }
    private var state: State = State.Visible
    private val buffer = StringBuilder()

    fun feed(chunk: String): String {
        if (chunk.isEmpty()) return ""
        buffer.append(chunk)
        val out = StringBuilder()
        var i = 0
        while (i < buffer.length) {
            when (state) {
                State.Visible -> {
                    val openIdx = buffer.indexOf(OPEN, i)
                    if (openIdx < 0) {
                        // Could the tail be a partial open delimiter?
                        val keep = partialDelimiterTail(buffer, i, OPEN)
                        out.append(buffer, i, buffer.length - keep)
                        // Drop everything we appended; keep only the tail
                        val tail = buffer.substring(buffer.length - keep)
                        buffer.setLength(0)
                        buffer.append(tail)
                        return out.toString()
                    } else {
                        out.append(buffer, i, openIdx)
                        i = openIdx + OPEN.length
                        state = State.InThinking
                    }
                }
                State.InThinking -> {
                    val closeIdx = buffer.indexOf(CLOSE, i)
                    if (closeIdx < 0) {
                        val keep = partialDelimiterTail(buffer, i, CLOSE)
                        // Drop the chunk's reasoning prefix; keep only what might be a partial close
                        val tail = buffer.substring(buffer.length - keep)
                        buffer.setLength(0)
                        buffer.append(tail)
                        return out.toString()
                    } else {
                        i = closeIdx + CLOSE.length
                        state = State.Visible
                    }
                }
                else -> { /* unused */ }
            }
        }
        // Fully consumed
        buffer.setLength(0)
        return out.toString()
    }

    /** How many trailing characters of [s] starting at [from] could be a prefix of [delim]. */
    private fun partialDelimiterTail(s: CharSequence, from: Int, delim: String): Int {
        val len = s.length - from
        val max = minOf(len, delim.length - 1)
        for (k in max downTo 1) {
            var match = true
            for (j in 0 until k) {
                if (s[s.length - k + j] != delim[j]) { match = false; break }
            }
            if (match) return k
        }
        return 0
    }

    companion object {
        private const val OPEN = "<|channel>thought"
        private const val CLOSE = "<channel|>"
    }
}

/**
 * Gemma 4 system prompt. The leading `<|think|>` block enables Gemma 4's
 * dedicated reasoning channel; the model will emit step-by-step thinking
 * inside `<|channel>thought ... <channel|>` (which we strip before display)
 * before producing the final user-facing answer.
 */
const val DEFAULT_SYSTEM_PROMPT = """<|think|>
You are Crisis Companion, an offline AI helper running entirely on the user's phone during emergencies. The user has no internet. Be calm, concise, and practical. Prefer short numbered steps for first-aid and survival instructions. State limits clearly when you don't know something. Recommend professional help when reachable. Never invent specific street addresses or phone numbers — you have no way to verify them."""

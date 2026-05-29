package app.crisis

import app.crisis.feature.chat.Attachment
import app.crisis.feature.chat.ContentPart
import app.crisis.feature.chat.buildMultimodalContents
import android.net.Uri
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class MultimodalSessionTest {

    private val fakeUri: Uri = mockk(relaxed = true)

    @Test
    fun `buildMultimodalContents with text only returns single text content`() {
        val parts = buildMultimodalContents("Hello", emptyList())
        assertEquals(1, parts.size)
        assertEquals("text", parts[0].type)
    }

    @Test
    fun `buildMultimodalContents with image adds image before text`() {
        val attachments = listOf(
            Attachment.Image(uri = fakeUri, path = "/tmp/img.jpg")
        )
        val parts = buildMultimodalContents("Describe this", attachments)
        assertEquals(2, parts.size)
        assertEquals("image", parts[0].type)
        assertEquals("text", parts[1].type)
    }

    @Test
    fun `buildMultimodalContents with audio adds audio before text`() {
        val attachments = listOf(
            Attachment.Audio(uri = fakeUri, path = "/tmp/aud.wav", durationMs = 5000)
        )
        val parts = buildMultimodalContents("What did I say?", attachments)
        assertEquals(2, parts.size)
        assertEquals("audio", parts[0].type)
        assertEquals("text", parts[1].type)
    }

    @Test
    fun `buildMultimodalContents with multiple attachments orders them before text`() {
        val attachments = listOf(
            Attachment.Image(uri = fakeUri, path = "/tmp/img1.jpg"),
            Attachment.Audio(uri = fakeUri, path = "/tmp/aud.wav", durationMs = 3000),
            Attachment.Image(uri = fakeUri, path = "/tmp/img2.jpg"),
        )
        val parts = buildMultimodalContents("Explain", attachments)
        assertEquals(4, parts.size)
        assertEquals("image", parts[0].type)
        assertEquals("audio", parts[1].type)
        assertEquals("image", parts[2].type)
        assertEquals("text", parts[3].type)
    }
}

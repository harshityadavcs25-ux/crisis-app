package app.crisis

import app.crisis.feature.chat.Attachment
import app.crisis.feature.chat.AttachmentUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentTest {

    @Test
    fun `generateFilename for image uses img prefix and jpg extension`() {
        val name = AttachmentUtils.generateFilename(Attachment.Type.IMAGE)
        assertTrue(name.startsWith("img_"))
        assertTrue(name.endsWith(".jpg"))
    }

    @Test
    fun `generateFilename for audio uses aud prefix and wav extension`() {
        val name = AttachmentUtils.generateFilename(Attachment.Type.AUDIO)
        assertTrue(name.startsWith("aud_"))
        assertTrue(name.endsWith(".wav"))
    }

    @Test
    fun `generateFilename for document preserves extension`() {
        val name = AttachmentUtils.generateFilename(Attachment.Type.DOCUMENT, originalExt = "pdf")
        assertTrue(name.startsWith("doc_"))
        assertTrue(name.endsWith(".pdf"))
    }

    @Test
    fun `MAX_ATTACHMENTS is 5`() {
        assertEquals(5, AttachmentUtils.MAX_ATTACHMENTS)
    }
}

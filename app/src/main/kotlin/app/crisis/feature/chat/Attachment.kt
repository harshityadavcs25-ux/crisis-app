package app.crisis.feature.chat

import android.net.Uri

sealed class Attachment {
    data class Image(val uri: Uri, val path: String) : Attachment()
    data class Audio(val uri: Uri, val path: String, val durationMs: Long) : Attachment()
    data class Document(val uri: Uri, val path: String, val name: String, val sizeBytes: Long) : Attachment()

    enum class Type { IMAGE, AUDIO, DOCUMENT }
}

object AttachmentUtils {
    const val MAX_ATTACHMENTS = 5
    const val MAX_IMAGE_DIMENSION = 2048
    const val MAX_AUDIO_DURATION_MS = 120_000L
    const val MAX_PDF_PAGES = 5
    const val MAX_DOCUMENT_BYTES = 10L * 1024 * 1024
    const val ATTACHMENTS_DIR = "attachments"

    fun generateFilename(type: Attachment.Type, originalExt: String = ""): String {
        val timestamp = System.currentTimeMillis()
        return when (type) {
            Attachment.Type.IMAGE -> "img_$timestamp.jpg"
            Attachment.Type.AUDIO -> "aud_$timestamp.wav"
            Attachment.Type.DOCUMENT -> "doc_$timestamp.${originalExt.ifEmpty { "bin" }}"
        }
    }
}

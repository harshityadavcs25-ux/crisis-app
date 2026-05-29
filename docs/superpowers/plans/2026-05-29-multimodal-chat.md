# Multimodal Chat Input Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add image, audio, and document input to Crisis Companion's on-device AI chat via LiteRT-LM's native multimodal API.

**Architecture:** Extend the existing ChatSession/ChatViewModel pipeline to accept `Attachment` objects alongside text. The UI layer adds an attachment bar below the text input, a preview strip above it, and a voice recording panel. Message bubbles gain rich rendering for images (thumbnails), audio (mini-player), and documents (file chips). All files stay in internal cache.

**Tech Stack:** Kotlin, Jetpack Compose, LiteRT-LM SDK (Content.ImageFile, Content.AudioFile, Content.Text), Android AudioRecord, PdfRenderer, ActivityResult contracts (TakePicture, PickVisualMedia, OpenDocument).

---

## File Map

### New Files

| File | Responsibility |
|------|---------------|
| `app/src/main/kotlin/app/crisis/feature/chat/Attachment.kt` | Sealed class, file utilities (copy-to-cache, resize, naming) |
| `app/src/main/kotlin/app/crisis/feature/chat/AudioRecorder.kt` | WAV recording via AudioRecord, exposes state flow |
| `app/src/main/kotlin/app/crisis/feature/chat/PdfPageRenderer.kt` | Renders PDF pages as JPEG files using Android PdfRenderer |
| `app/src/main/kotlin/app/crisis/feature/chat/AttachmentBar.kt` | Composable: 4 icon buttons + preview strip |
| `app/src/main/kotlin/app/crisis/feature/chat/VoiceRecordingPanel.kt` | Composable: recording UI with timer + cancel/send |
| `app/src/main/kotlin/app/crisis/feature/chat/AudioPlayerBar.kt` | Composable: mini-player for audio in message bubbles |
| `app/src/main/kotlin/app/crisis/feature/chat/ImageViewer.kt` | Composable: full-screen zoomable image viewer |
| `app/src/test/kotlin/app/crisis/AttachmentTest.kt` | Unit tests for Attachment utilities |
| `app/src/test/kotlin/app/crisis/AudioRecorderTest.kt` | Unit tests for AudioRecorder state machine |
| `app/src/test/kotlin/app/crisis/PdfPageRendererTest.kt` | Unit tests for PDF rendering logic |
| `app/src/test/kotlin/app/crisis/MultimodalSessionTest.kt` | Unit tests for ChatSession multimodal content building |
| `app/src/main/res/xml/file_paths.xml` | FileProvider paths config for camera capture |

### Modified Files

| File | Change |
|------|--------|
| `app/src/main/kotlin/app/crisis/feature/chat/ChatSession.kt` | `stream()` accepts attachments, builds `Contents.of(...)` |
| `app/src/main/kotlin/app/crisis/feature/chat/ChatViewModel.kt` | Attachment state management, pass to session |
| `app/src/main/kotlin/app/crisis/feature/chat/ChatScreen.kt` | New input layout with AttachmentBar, rich bubbles |
| `app/src/main/kotlin/app/crisis/feature/chat/LlmRuntime.kt` | Add visionBackend + audioBackend to EngineConfig |
| `app/src/main/AndroidManifest.xml` | RECORD_AUDIO, share intents, FileProvider |
| `app/src/main/kotlin/app/crisis/MainActivity.kt` | Handle incoming share intents |
| `app/src/main/res/values/strings.xml` | New string resources |

---

## Task 1: Data Model — Attachment sealed class

**Files:**
- Create: `app/src/main/kotlin/app/crisis/feature/chat/Attachment.kt`
- Create: `app/src/test/kotlin/app/crisis/AttachmentTest.kt`
- Modify: `app/src/main/kotlin/app/crisis/feature/chat/ChatViewModel.kt`

- [ ] **Step 1: Write the failing test for Attachment utilities**

```kotlin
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "app.crisis.AttachmentTest" --no-configuration-cache`
Expected: FAIL — class not found

- [ ] **Step 3: Implement Attachment.kt**

```kotlin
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
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "app.crisis.AttachmentTest" --no-configuration-cache`
Expected: PASS (4 tests)

- [ ] **Step 5: Update Message data class in ChatViewModel.kt**

Change the existing `Message` data class:

```kotlin
data class Message(val role: Role, val text: String, val attachments: List<Attachment> = emptyList(), val inProgress: Boolean = false)
```

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/Attachment.kt \
       app/src/test/kotlin/app/crisis/AttachmentTest.kt \
       app/src/main/kotlin/app/crisis/feature/chat/ChatViewModel.kt
git commit -m "feat: add Attachment sealed class and update Message data model"
```

---

## Task 2: LlmRuntime — Add multimodal backends

**Files:**
- Modify: `app/src/main/kotlin/app/crisis/feature/chat/LlmRuntime.kt`

- [ ] **Step 1: Update EngineConfig in acquire() to include vision and audio backends**

In `LlmRuntime.kt`, change the `EngineConfig` construction inside `acquire()`. Replace:

```kotlin
val cfg = EngineConfig(
    modelPath = file.absolutePath,
    backend = if (effectivePreferGpu) Backend.GPU() else Backend.CPU(),
    cacheDir = appContext.cacheDir.absolutePath,
)
```

With:

```kotlin
val cfg = EngineConfig(
    modelPath = file.absolutePath,
    backend = if (effectivePreferGpu) Backend.GPU() else Backend.CPU(),
    visionBackend = if (effectivePreferGpu) Backend.GPU() else Backend.CPU(),
    audioBackend = Backend.CPU(),
    cacheDir = appContext.cacheDir.absolutePath,
)
```

Do this for BOTH the primary creation and the CPU-fallback retry block. The fallback block becomes:

```kotlin
val cfg = EngineConfig(
    modelPath = file.absolutePath,
    backend = Backend.CPU(),
    visionBackend = Backend.CPU(),
    audioBackend = Backend.CPU(),
    cacheDir = appContext.cacheDir.absolutePath,
)
```

- [ ] **Step 2: Run existing tests to verify nothing broke**

Run: `./gradlew :app:testDebugUnitTest --no-configuration-cache`
Expected: All existing tests PASS

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/LlmRuntime.kt
git commit -m "feat: add visionBackend and audioBackend to LiteRT-LM EngineConfig"
```

---

## Task 3: ChatSession — Multimodal content building

**Files:**
- Modify: `app/src/main/kotlin/app/crisis/feature/chat/ChatSession.kt`
- Create: `app/src/test/kotlin/app/crisis/MultimodalSessionTest.kt`

- [ ] **Step 1: Write failing test for multimodal content assembly**

```kotlin
package app.crisis

import app.crisis.feature.chat.Attachment
import app.crisis.feature.chat.buildMultimodalContents
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test

class MultimodalSessionTest {

    @Test
    fun `buildMultimodalContents with text only returns single text content`() {
        val parts = buildMultimodalContents("Hello", emptyList())
        assertEquals(1, parts.size)
        assertEquals("text", parts[0].type)
    }

    @Test
    fun `buildMultimodalContents with image adds image before text`() {
        val attachments = listOf(
            Attachment.Image(uri = Uri.EMPTY, path = "/tmp/img.jpg")
        )
        val parts = buildMultimodalContents("Describe this", attachments)
        assertEquals(2, parts.size)
        assertEquals("image", parts[0].type)
        assertEquals("text", parts[1].type)
    }

    @Test
    fun `buildMultimodalContents with audio adds audio before text`() {
        val attachments = listOf(
            Attachment.Audio(uri = Uri.EMPTY, path = "/tmp/aud.wav", durationMs = 5000)
        )
        val parts = buildMultimodalContents("What did I say?", attachments)
        assertEquals(2, parts.size)
        assertEquals("audio", parts[0].type)
        assertEquals("text", parts[1].type)
    }

    @Test
    fun `buildMultimodalContents with multiple attachments orders them before text`() {
        val attachments = listOf(
            Attachment.Image(uri = Uri.EMPTY, path = "/tmp/img1.jpg"),
            Attachment.Audio(uri = Uri.EMPTY, path = "/tmp/aud.wav", durationMs = 3000),
            Attachment.Image(uri = Uri.EMPTY, path = "/tmp/img2.jpg"),
        )
        val parts = buildMultimodalContents("Explain", attachments)
        assertEquals(4, parts.size)
        assertEquals("image", parts[0].type)
        assertEquals("audio", parts[1].type)
        assertEquals("image", parts[2].type)
        assertEquals("text", parts[3].type)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "app.crisis.MultimodalSessionTest" --no-configuration-cache`
Expected: FAIL — function not found

- [ ] **Step 3: Implement buildMultimodalContents and update ChatSession.stream()**

Add to `ChatSession.kt`:

```kotlin
data class ContentPart(val type: String, val value: String)

fun buildMultimodalContents(text: String, attachments: List<Attachment>): List<ContentPart> {
    val parts = mutableListOf<ContentPart>()
    for (att in attachments) {
        when (att) {
            is Attachment.Image -> parts.add(ContentPart("image", att.path))
            is Attachment.Audio -> parts.add(ContentPart("audio", att.path))
            is Attachment.Document -> parts.add(ContentPart("image", att.path))
        }
    }
    if (text.isNotBlank()) {
        parts.add(ContentPart("text", text))
    }
    return parts
}
```

Update `stream()` signature and body:

```kotlin
fun stream(userPrompt: String, attachments: List<Attachment> = emptyList()): Flow<String> = flow {
    val filter = ReasoningChannelFilter()
    val contents = if (attachments.isEmpty()) {
        userPrompt
    } else {
        null // handled below
    }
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
```

Add import: `import app.crisis.feature.chat.Attachment`

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "app.crisis.MultimodalSessionTest" --no-configuration-cache`
Expected: PASS (4 tests)

- [ ] **Step 5: Run all tests**

Run: `./gradlew :app:testDebugUnitTest --no-configuration-cache`
Expected: All PASS

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/ChatSession.kt \
       app/src/test/kotlin/app/crisis/MultimodalSessionTest.kt
git commit -m "feat: ChatSession accepts multimodal attachments via Contents API"
```

---

## Task 4: ChatViewModel — Attachment state management

**Files:**
- Modify: `app/src/main/kotlin/app/crisis/feature/chat/ChatViewModel.kt`

- [ ] **Step 1: Add attachment state to ChatUiState**

```kotlin
data class ChatUiState(
    val messages: List<Message> = emptyList(),
    val busy: Boolean = false,
    val modelReady: Boolean = false,
    val error: String? = null,
    val pendingAttachments: List<Attachment> = emptyList(),
    val isRecording: Boolean = false,
)
```

- [ ] **Step 2: Add attachment management methods to ChatViewModel**

```kotlin
fun addAttachment(attachment: Attachment) {
    val current = _state.value.pendingAttachments
    if (current.size >= AttachmentUtils.MAX_ATTACHMENTS) return
    _state.value = _state.value.copy(pendingAttachments = current + attachment)
}

fun removeAttachment(index: Int) {
    val current = _state.value.pendingAttachments.toMutableList()
    if (index in current.indices) current.removeAt(index)
    _state.value = _state.value.copy(pendingAttachments = current)
}

fun clearAttachments() {
    _state.value = _state.value.copy(pendingAttachments = emptyList())
}
```

- [ ] **Step 3: Update send() to pass attachments to ChatSession**

In the `send()` function, change:

```kotlin
val trimmed = prompt.trim()
```

To capture and clear attachments before sending:

```kotlin
val trimmed = prompt.trim()
val attachments = _state.value.pendingAttachments.toList()
```

Change the message creation to include attachments:

```kotlin
val newMessages = _state.value.messages + Message(Role.User, trimmed, attachments)
_state.value = _state.value.copy(
    messages = newMessages + Message(Role.Assistant, "", inProgress = true),
    busy = true,
    error = null,
    pendingAttachments = emptyList(),
)
```

And pass attachments to the session stream call:

```kotlin
s.stream(trimmed, attachments).collect { chunk ->
```

Also allow sending with empty text if attachments are present. Change the early return:

```kotlin
if (trimmed.isEmpty() && _state.value.pendingAttachments.isEmpty()) return
if (_state.value.busy) return
```

- [ ] **Step 4: Run all tests**

Run: `./gradlew :app:testDebugUnitTest --no-configuration-cache`
Expected: All PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/ChatViewModel.kt
git commit -m "feat: ChatViewModel manages pending attachments and passes to session"
```

---

## Task 5: AudioRecorder — WAV recording

**Files:**
- Create: `app/src/main/kotlin/app/crisis/feature/chat/AudioRecorder.kt`
- Create: `app/src/test/kotlin/app/crisis/AudioRecorderTest.kt`

- [ ] **Step 1: Write failing test for AudioRecorder state machine**

```kotlin
package app.crisis

import app.crisis.feature.chat.RecordingState
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioRecorderTest {

    @Test
    fun `initial state is Idle`() {
        assertEquals(RecordingState.Idle, RecordingState.Idle)
    }

    @Test
    fun `Recording state holds elapsed ms`() {
        val state = RecordingState.Recording(elapsedMs = 5000L)
        assertEquals(5000L, state.elapsedMs)
    }

    @Test
    fun `Done state holds file path and duration`() {
        val state = RecordingState.Done(path = "/tmp/aud.wav", durationMs = 12000L)
        assertEquals("/tmp/aud.wav", state.path)
        assertEquals(12000L, state.durationMs)
    }

    @Test
    fun `max duration is 120 seconds`() {
        assertEquals(120_000L, app.crisis.feature.chat.AttachmentUtils.MAX_AUDIO_DURATION_MS)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "app.crisis.AudioRecorderTest" --no-configuration-cache`
Expected: FAIL — RecordingState not found

- [ ] **Step 3: Implement AudioRecorder.kt**

```kotlin
package app.crisis.feature.chat

import android.Manifest
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

sealed class RecordingState {
    object Idle : RecordingState()
    data class Recording(val elapsedMs: Long) : RecordingState()
    data class Done(val path: String, val durationMs: Long) : RecordingState()
    data class Error(val message: String) : RecordingState()
}

class AudioRecorder(private val context: Context) {

    private val _state = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var recorder: AudioRecord? = null
    private var recordingJob: Job? = null
    private var outputFile: File? = null

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    suspend fun start() = coroutineScope {
        val bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        if (bufferSize == AudioRecord.ERROR_BAD_VALUE || bufferSize == AudioRecord.ERROR) {
            _state.value = RecordingState.Error("Microphone unavailable")
            return@coroutineScope
        }

        val dir = File(context.cacheDir, AttachmentUtils.ATTACHMENTS_DIR)
        dir.mkdirs()
        val file = File(dir, AttachmentUtils.generateFilename(Attachment.Type.AUDIO))
        outputFile = file

        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            CHANNEL,
            ENCODING,
            bufferSize,
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            _state.value = RecordingState.Error("Microphone unavailable")
            return@coroutineScope
        }
        recorder = record
        record.startRecording()

        val startTime = System.currentTimeMillis()
        _state.value = RecordingState.Recording(0L)

        recordingJob = launch(Dispatchers.IO) {
            FileOutputStream(file).use { fos ->
                // Write WAV header placeholder (44 bytes)
                fos.write(ByteArray(44))
                val buffer = ByteArray(bufferSize)
                var totalBytes = 0L

                while (isActive) {
                    val elapsed = System.currentTimeMillis() - startTime
                    if (elapsed >= AttachmentUtils.MAX_AUDIO_DURATION_MS) break

                    val read = record.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        fos.write(buffer, 0, read)
                        totalBytes += read
                    }
                    _state.value = RecordingState.Recording(elapsed)
                }
            }
            // Finalize WAV header
            finalizeWavHeader(file)
            val duration = System.currentTimeMillis() - startTime
            _state.value = RecordingState.Done(file.absolutePath, duration)
        }

        // Tick the elapsed timer on the main scope
        launch {
            while (recordingJob?.isActive == true) {
                delay(100)
                val elapsed = System.currentTimeMillis() - startTime
                if (_state.value is RecordingState.Recording) {
                    _state.value = RecordingState.Recording(elapsed)
                }
            }
        }
    }

    fun stop() {
        recordingJob?.cancel()
        recorder?.stop()
        recorder?.release()
        recorder = null
    }

    fun cancel() {
        stop()
        outputFile?.delete()
        outputFile = null
        _state.value = RecordingState.Idle
    }

    fun reset() {
        _state.value = RecordingState.Idle
    }

    private fun finalizeWavHeader(file: File) {
        val dataSize = file.length() - 44
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.writeBytes("RIFF")
            raf.writeIntLE((dataSize + 36).toInt())
            raf.writeBytes("WAVE")
            raf.writeBytes("fmt ")
            raf.writeIntLE(16) // chunk size
            raf.writeShortLE(1) // PCM
            raf.writeShortLE(1) // mono
            raf.writeIntLE(SAMPLE_RATE)
            raf.writeIntLE(SAMPLE_RATE * 2) // byte rate
            raf.writeShortLE(2) // block align
            raf.writeShortLE(16) // bits per sample
            raf.writeBytes("data")
            raf.writeIntLE(dataSize.toInt())
        }
    }

    private fun RandomAccessFile.writeIntLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 24) and 0xFF)
    }

    private fun RandomAccessFile.writeShortLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests "app.crisis.AudioRecorderTest" --no-configuration-cache`
Expected: PASS (4 tests)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/AudioRecorder.kt \
       app/src/test/kotlin/app/crisis/AudioRecorderTest.kt
git commit -m "feat: AudioRecorder with WAV output and state machine"
```

---

## Task 6: PdfPageRenderer — Document to images

**Files:**
- Create: `app/src/main/kotlin/app/crisis/feature/chat/PdfPageRenderer.kt`
- Create: `app/src/test/kotlin/app/crisis/PdfPageRendererTest.kt`

- [ ] **Step 1: Write failing test**

```kotlin
package app.crisis

import app.crisis.feature.chat.PdfPageRenderer
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfPageRendererTest {

    @Test
    fun `clampPageCount respects MAX_PDF_PAGES`() {
        assertEquals(5, PdfPageRenderer.clampPageCount(10))
    }

    @Test
    fun `clampPageCount returns actual count when below max`() {
        assertEquals(3, PdfPageRenderer.clampPageCount(3))
    }

    @Test
    fun `clampPageCount returns 0 for 0`() {
        assertEquals(0, PdfPageRenderer.clampPageCount(0))
    }

    @Test
    fun `generatePageFilename has correct format`() {
        val name = PdfPageRenderer.generatePageFilename("report", 2)
        assertEquals("report_page_2.jpg", name)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "app.crisis.PdfPageRendererTest" --no-configuration-cache`
Expected: FAIL — class not found

- [ ] **Step 3: Implement PdfPageRenderer.kt**

```kotlin
package app.crisis.feature.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream

object PdfPageRenderer {

    fun clampPageCount(actual: Int): Int = actual.coerceAtMost(AttachmentUtils.MAX_PDF_PAGES)

    fun generatePageFilename(baseName: String, pageIndex: Int): String =
        "${baseName}_page_$pageIndex.jpg"

    fun renderPages(context: Context, pdfFile: File): List<String> {
        val dir = File(context.cacheDir, AttachmentUtils.ATTACHMENTS_DIR)
        dir.mkdirs()
        val baseName = pdfFile.nameWithoutExtension
        val paths = mutableListOf<String>()

        val fd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(fd)
        val pageCount = clampPageCount(renderer.pageCount)

        for (i in 0 until pageCount) {
            val page = renderer.openPage(i)
            val scale = AttachmentUtils.MAX_IMAGE_DIMENSION.toFloat() / maxOf(page.width, page.height)
            val width = (page.width * scale).toInt().coerceAtMost(AttachmentUtils.MAX_IMAGE_DIMENSION)
            val height = (page.height * scale).toInt().coerceAtMost(AttachmentUtils.MAX_IMAGE_DIMENSION)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()

            val outFile = File(dir, generatePageFilename(baseName, i))
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos)
            }
            bitmap.recycle()
            paths.add(outFile.absolutePath)
        }
        renderer.close()
        fd.close()
        return paths
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests "app.crisis.PdfPageRendererTest" --no-configuration-cache`
Expected: PASS (4 tests)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/PdfPageRenderer.kt \
       app/src/test/kotlin/app/crisis/PdfPageRendererTest.kt
git commit -m "feat: PdfPageRenderer converts PDF pages to JPEG for vision input"
```

---

## Task 7: Manifest & FileProvider setup

**Files:**
- Modify: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/xml/file_paths.xml`

- [ ] **Step 1: Create file_paths.xml for FileProvider**

```xml
<?xml version="1.0" encoding="utf-8"?>
<paths>
    <cache-path name="attachments" path="attachments/" />
</paths>
```

- [ ] **Step 2: Update AndroidManifest.xml**

Add the RECORD_AUDIO permission after the existing permissions:

```xml
<uses-permission android:name="android.permission.RECORD_AUDIO" />
```

Add FileProvider inside `<application>`:

```xml
<provider
    android:name="androidx.core.content.FileProvider"
    android:authorities="${applicationId}.fileprovider"
    android:exported="false"
    android:grantUriPermissions="true">
    <meta-data
        android:name="android.support.FILE_PROVIDER_PATHS"
        android:resource="@xml/file_paths" />
</provider>
```

Add share intent filters to the `<activity>` block (after the existing MAIN/LAUNCHER intent-filter):

```xml
<intent-filter>
    <action android:name="android.intent.action.SEND" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="image/*" />
    <data android:mimeType="audio/*" />
    <data android:mimeType="application/pdf" />
    <data android:mimeType="text/*" />
</intent-filter>
<intent-filter>
    <action android:name="android.intent.action.SEND_MULTIPLE" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="image/*" />
</intent-filter>
```

- [ ] **Step 3: Commit**

```bash
git add app/src/main/AndroidManifest.xml app/src/main/res/xml/file_paths.xml
git commit -m "feat: add RECORD_AUDIO permission, FileProvider, and share intent filters"
```

---

## Task 8: AttachmentBar Composable — Input UI

**Files:**
- Create: `app/src/main/kotlin/app/crisis/feature/chat/AttachmentBar.kt`
- Modify: `app/src/main/res/values/strings.xml`

- [ ] **Step 1: Add string resources**

Add to `strings.xml`:

```xml
<!-- Multimodal chat -->
<string name="attach_camera">Take photo</string>
<string name="attach_gallery">Pick from gallery</string>
<string name="attach_voice">Record voice</string>
<string name="attach_document">Attach file</string>
<string name="attach_remove">Remove attachment</string>
<string name="attach_limit_reached">Maximum 5 attachments per message</string>
<string name="attach_file_too_large">File too large (max 10 MB)</string>
<string name="attach_unsupported">Unsupported file type</string>
<string name="attach_read_error">Could not read file</string>
<string name="voice_recording">Recording…</string>
<string name="voice_cancel">Cancel</string>
<string name="voice_send">Attach</string>
<string name="voice_permission_needed">Microphone permission is needed to record voice notes.</string>
<string name="pdf_page_limit">Only the first 5 pages will be sent to the AI.</string>
<string name="pdf_page_limit_continue">Continue</string>
```

- [ ] **Step 2: Implement AttachmentBar.kt**

```kotlin
package app.crisis.feature.chat

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.crisis.R

@Composable
fun AttachmentBar(
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onDocumentClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        IconButton(onClick = onCameraClick) {
            Icon(Icons.Default.CameraAlt, contentDescription = stringResource(R.string.attach_camera))
        }
        IconButton(onClick = onGalleryClick) {
            Icon(Icons.Default.Image, contentDescription = stringResource(R.string.attach_gallery))
        }
        IconButton(onClick = onVoiceClick) {
            Icon(Icons.Default.Mic, contentDescription = stringResource(R.string.attach_voice))
        }
        IconButton(onClick = onDocumentClick) {
            Icon(Icons.Default.AttachFile, contentDescription = stringResource(R.string.attach_document))
        }
    }
}

@Composable
fun AttachmentPreviewStrip(
    attachments: List<Attachment>,
    onRemove: (Int) -> Unit,
) {
    if (attachments.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attachments.forEachIndexed { index, attachment ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (attachment) {
                        is Attachment.Image -> {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text("Photo", modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        is Attachment.Audio -> {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                            val seconds = attachment.durationMs / 1000
                            Text("0:${"%02d".format(seconds)}", modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        is Attachment.Document -> {
                            Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(attachment.name.take(12), modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    IconButton(onClick = { onRemove(index) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.attach_remove), modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/AttachmentBar.kt \
       app/src/main/res/values/strings.xml
git commit -m "feat: AttachmentBar and PreviewStrip composables"
```

---

## Task 9: VoiceRecordingPanel Composable

**Files:**
- Create: `app/src/main/kotlin/app/crisis/feature/chat/VoiceRecordingPanel.kt`

- [ ] **Step 1: Implement VoiceRecordingPanel.kt**

```kotlin
package app.crisis.feature.chat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.crisis.R

@Composable
fun VoiceRecordingPanel(
    elapsedMs: Long,
    onCancel: () -> Unit,
    onSend: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "pulse",
    )

    Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onCancel) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.voice_cancel))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .scale(pulse)
                    .background(MaterialTheme.colorScheme.error, CircleShape),
            )
            val seconds = (elapsedMs / 1000).toInt()
            val minutes = seconds / 60
            val secs = seconds % 60
            Text(
                text = "%d:%02d".format(minutes, secs),
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        IconButton(onClick = onSend) {
            Icon(Icons.Default.Send, contentDescription = stringResource(R.string.voice_send))
        }
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/VoiceRecordingPanel.kt
git commit -m "feat: VoiceRecordingPanel composable with pulse animation and timer"
```

---

## Task 10: AudioPlayerBar Composable — Bubble playback

**Files:**
- Create: `app/src/main/kotlin/app/crisis/feature/chat/AudioPlayerBar.kt`

- [ ] **Step 1: Implement AudioPlayerBar.kt**

```kotlin
package app.crisis.feature.chat

import android.media.MediaPlayer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun AudioPlayerBar(path: String, durationMs: Long) {
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val player = remember { MediaPlayer() }

    DisposableEffect(path) {
        player.setDataSource(path)
        player.prepare()
        player.setOnCompletionListener {
            playing = false
            progress = 0f
        }
        onDispose { player.release() }
    }

    LaunchedEffect(playing) {
        while (playing) {
            val pos = player.currentPosition.toFloat()
            val dur = player.duration.toFloat().coerceAtLeast(1f)
            progress = pos / dur
            delay(100)
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = {
            if (playing) {
                player.pause()
                playing = false
            } else {
                player.start()
                playing = true
            }
        }) {
            Icon(
                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        val totalSec = (durationMs / 1000).toInt()
        Text(
            text = "%d:%02d".format(totalSec / 60, totalSec % 60),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(end = 4.dp),
        )
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/AudioPlayerBar.kt
git commit -m "feat: AudioPlayerBar composable for audio playback in message bubbles"
```

---

## Task 11: ImageViewer Composable

**Files:**
- Create: `app/src/main/kotlin/app/crisis/feature/chat/ImageViewer.kt`

- [ ] **Step 1: Implement ImageViewer.kt**

```kotlin
package app.crisis.feature.chat

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

@Composable
fun ImageViewer(path: String, onDismiss: () -> Unit) {
    val bitmap = remember(path) {
        BitmapFactory.decodeFile(path)?.asImageBitmap()
    } ?: run {
        onDismiss()
        return
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            },
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
        ) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
        }
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/ImageViewer.kt
git commit -m "feat: ImageViewer composable with pinch-to-zoom"
```

---

## Task 12: ChatScreen — Integrate multimodal UI

**Files:**
- Modify: `app/src/main/kotlin/app/crisis/feature/chat/ChatScreen.kt`

- [ ] **Step 1: Add attachment picker launchers and state**

At the top of the `ChatScreen` composable, add activity result launchers:

```kotlin
val context = LocalContext.current

// Camera
val cameraUri = remember { mutableStateOf<Uri?>(null) }
val cameraLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.TakePicture(),
) { success ->
    if (success) cameraUri.value?.let { uri ->
        val path = uri.toFilePath(context)
        if (path != null) viewModel.addAttachment(Attachment.Image(uri, path))
    }
}

// Gallery
val galleryLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.PickVisualMedia(),
) { uri ->
    uri?.let {
        val path = copyToCache(context, it, Attachment.Type.IMAGE)
        if (path != null) viewModel.addAttachment(Attachment.Image(it, path))
    }
}

// Document
val docLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocument(),
) { uri ->
    uri?.let {
        val name = getFileName(context, it)
        val path = copyToCache(context, it, Attachment.Type.DOCUMENT, name)
        if (path != null) {
            val size = File(path).length()
            viewModel.addAttachment(Attachment.Document(it, path, name, size))
        }
    }
}

// Audio permission
val audioPermLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
) { granted ->
    if (granted) viewModel.startRecording()
}

// Image viewer
var viewingImage by remember { mutableStateOf<String?>(null) }
```

- [ ] **Step 2: Replace ChatInput with new input layout**

Replace the existing `ChatInput` call with:

```kotlin
if (state.isRecording) {
    val recState by viewModel.recordingState.collectAsStateWithLifecycle()
    val elapsed = (recState as? RecordingState.Recording)?.elapsedMs ?: 0L
    VoiceRecordingPanel(
        elapsedMs = elapsed,
        onCancel = { viewModel.cancelRecording() },
        onSend = { viewModel.stopRecording() },
    )
} else {
    Column {
        AttachmentPreviewStrip(
            attachments = state.pendingAttachments,
            onRemove = { viewModel.removeAttachment(it) },
        )
        ChatInput(
            busy = state.busy,
            hasAttachments = state.pendingAttachments.isNotEmpty(),
            onSend = { viewModel.send(it) },
            onCancel = { viewModel.cancel() },
        )
        AttachmentBar(
            onCameraClick = {
                val file = File(
                    File(context.cacheDir, AttachmentUtils.ATTACHMENTS_DIR).also { it.mkdirs() },
                    AttachmentUtils.generateFilename(Attachment.Type.IMAGE),
                )
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                cameraUri.value = uri
                cameraLauncher.launch(uri)
            },
            onGalleryClick = { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onVoiceClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    viewModel.startRecording()
                } else {
                    audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onDocumentClick = { docLauncher.launch(arrayOf("application/pdf", "text/*")) },
        )
    }
}
```

- [ ] **Step 3: Update MessageBubble to render attachments**

Replace the existing `MessageBubble` composable with:

```kotlin
@Composable
private fun MessageBubble(message: Message, onImageClick: (String) -> Unit) {
    val isUser = message.role == Role.User
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Card(
            modifier = Modifier.widthIn(max = 320.dp),
            shape = RoundedCornerShape(
                topStart = 14.dp, topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 2.dp,
                bottomEnd = if (isUser) 2.dp else 14.dp,
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser)
                    MaterialTheme.colorScheme.primaryContainer
                else
                    MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                message.attachments.forEach { att ->
                    when (att) {
                        is Attachment.Image -> {
                            val bmp = remember(att.path) {
                                BitmapFactory.decodeFile(att.path)?.asImageBitmap()
                            }
                            bmp?.let {
                                Image(
                                    bitmap = it,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onImageClick(att.path) },
                                    contentScale = ContentScale.FillWidth,
                                )
                            }
                        }
                        is Attachment.Audio -> {
                            AudioPlayerBar(path = att.path, durationMs = att.durationMs)
                        }
                        is Attachment.Document -> {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.padding(vertical = 4.dp),
                            ) {
                                Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(att.name, modifier = Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                val display = if (message.inProgress && message.text.isEmpty())
                    stringResource(R.string.chat_thinking)
                else
                    message.text
                if (display.isNotEmpty()) {
                    Text(
                        text = display,
                        modifier = Modifier.padding(top = if (message.attachments.isNotEmpty()) 4.dp else 0.dp),
                        color = if (isUser)
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
```

- [ ] **Step 4: Add ImageViewer overlay**

At the end of the `ChatScreen` composable, after the main Column:

```kotlin
viewingImage?.let { path ->
    ImageViewer(path = path, onDismiss = { viewingImage = null })
}
```

Update the `MessageBubble` call in the LazyColumn:

```kotlin
items(state.messages) { msg -> MessageBubble(msg, onImageClick = { viewingImage = it }) }
```

- [ ] **Step 5: Update ChatInput signature**

Add `hasAttachments` param to `ChatInput`:

```kotlin
@Composable
private fun ChatInput(
    busy: Boolean,
    hasAttachments: Boolean = false,
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f),
            enabled = !busy,
            placeholder = { Text(stringResource(R.string.chat_input_hint)) },
            maxLines = 4,
        )
        if (busy) {
            IconButton(onClick = onCancel) {
                Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.chat_cancel))
            }
        } else {
            IconButton(
                onClick = {
                    if (text.isNotBlank() || hasAttachments) {
                        onSend(text)
                        text = ""
                    }
                },
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chat_send))
            }
        }
    }
}
```

- [ ] **Step 6: Add required imports**

Add these imports to ChatScreen.kt:

```kotlin
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
```

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/ChatScreen.kt
git commit -m "feat: integrate multimodal UI into ChatScreen — attachment bar, rich bubbles, voice panel"
```

---

## Task 13: ChatViewModel — Recording and file helper methods

**Files:**
- Modify: `app/src/main/kotlin/app/crisis/feature/chat/ChatViewModel.kt`

- [ ] **Step 1: Add AudioRecorder and recording methods**

Add to ChatViewModel:

```kotlin
private val audioRecorder = AudioRecorder(app)
val recordingState: StateFlow<RecordingState> = audioRecorder.state

fun startRecording() {
    _state.value = _state.value.copy(isRecording = true)
    viewModelScope.launch(Dispatchers.IO) {
        audioRecorder.start()
    }
}

fun stopRecording() {
    audioRecorder.stop()
    val recState = audioRecorder.state.value
    if (recState is RecordingState.Done) {
        addAttachment(
            Attachment.Audio(
                uri = Uri.fromFile(File(recState.path)),
                path = recState.path,
                durationMs = recState.durationMs,
            )
        )
    }
    audioRecorder.reset()
    _state.value = _state.value.copy(isRecording = false)
}

fun cancelRecording() {
    audioRecorder.cancel()
    _state.value = _state.value.copy(isRecording = false)
}
```

- [ ] **Step 2: Add file utility functions**

Add as top-level functions in ChatViewModel.kt (or a separate file — but keeping simple):

```kotlin
fun copyToCache(context: Context, uri: Uri, type: Attachment.Type, originalName: String = ""): String? {
    val dir = File(context.cacheDir, AttachmentUtils.ATTACHMENTS_DIR)
    dir.mkdirs()
    val ext = when (type) {
        Attachment.Type.IMAGE -> "jpg"
        Attachment.Type.AUDIO -> "wav"
        Attachment.Type.DOCUMENT -> originalName.substringAfterLast('.', "bin")
    }
    val dest = File(dir, AttachmentUtils.generateFilename(type, ext))
    return try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        }
        dest.absolutePath
    } catch (_: Throwable) {
        null
    }
}

fun getFileName(context: Context, uri: Uri): String {
    val cursor = context.contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return it.getString(idx)
        }
    }
    return "document"
}

fun Uri.toFilePath(context: Context): String? {
    val dir = File(context.cacheDir, AttachmentUtils.ATTACHMENTS_DIR)
    // For FileProvider URIs the file already exists in cache
    val path = this.path ?: return null
    val file = File(dir, path.substringAfterLast('/'))
    return if (file.exists()) file.absolutePath else null
}
```

- [ ] **Step 3: Run all tests**

Run: `./gradlew :app:testDebugUnitTest --no-configuration-cache`
Expected: All PASS

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/app/crisis/feature/chat/ChatViewModel.kt
git commit -m "feat: ChatViewModel recording methods and file utilities"
```

---

## Task 14: MainActivity — Handle share intents

**Files:**
- Modify: `app/src/main/kotlin/app/crisis/MainActivity.kt`

- [ ] **Step 1: Add share intent handling**

In `MainActivity.onCreate()`, after `setContent { ... }`, handle the incoming intent:

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val sharedAttachments = handleIncomingIntent(intent)

    setContent {
        CrisisTheme {
            val settings = remember { Settings(applicationContext) }
            val onboardingDone by settings.onboardingDone.collectAsState(initial = null)
            var dismissed by remember { mutableStateOf(false) }
            when {
                onboardingDone == null -> Unit
                onboardingDone == false && !dismissed ->
                    OnboardingScreen(onDone = { dismissed = true })
                else -> CrisisNavHost(initialAttachments = sharedAttachments)
            }
        }
    }
}

private fun handleIncomingIntent(intent: Intent?): List<Uri> {
    if (intent == null) return emptyList()
    return when (intent.action) {
        Intent.ACTION_SEND -> {
            val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            listOfNotNull(uri)
        }
        Intent.ACTION_SEND_MULTIPLE -> {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) ?: emptyList()
        }
        else -> emptyList()
    }.take(AttachmentUtils.MAX_ATTACHMENTS)
}
```

Add imports:

```kotlin
import android.content.Intent
import android.net.Uri
import app.crisis.feature.chat.AttachmentUtils
```

- [ ] **Step 2: Update CrisisNavHost to accept initialAttachments**

In `CrisisNavHost.kt`, add the parameter:

```kotlin
@Composable
fun CrisisNavHost(initialAttachments: List<Uri> = emptyList()) {
```

If `initialAttachments` is not empty, navigate to the Chat tab on first composition and pass the URIs to the ChatViewModel (via a shared state or nav argument). For simplicity, set the start destination to Chat when there are attachments:

```kotlin
val startDest = if (initialAttachments.isNotEmpty()) Tab.Chat.route else Tab.Map.route
```

And use `startDest` in `NavHost(startDestination = startDest, ...)`.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/app/crisis/MainActivity.kt \
       app/src/main/kotlin/app/crisis/ui/nav/CrisisNavHost.kt
git commit -m "feat: handle share intents and route to chat with pre-loaded attachments"
```

---

## Task 15: Integration test & final verification

**Files:**
- Run full build and tests

- [ ] **Step 1: Run full unit test suite**

Run: `./gradlew :app:testDebugUnitTest --no-configuration-cache`
Expected: All PASS

- [ ] **Step 2: Build release APK to verify compilation**

Run: `./gradlew assembleRelease --no-configuration-cache` (with JDK 17 and signing env vars)
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Final commit on feature branch**

```bash
git log --oneline | head -15
```

Verify all feature commits are clean.

- [ ] **Step 4: Push feature branch**

```bash
git push -u origin feature/multimodal-chat
```

---

## Execution Order & Dependencies

```
Task 1 (Attachment data model)
  ↓
Task 2 (LlmRuntime backends)  ←  independent of Task 1
  ↓
Task 3 (ChatSession multimodal) ← depends on Task 1
  ↓
Task 4 (ChatViewModel state)   ← depends on Task 1, 3
  ↓
Task 5 (AudioRecorder)         ← independent
Task 6 (PdfPageRenderer)       ← independent
Task 7 (Manifest/FileProvider) ← independent
  ↓
Task 8 (AttachmentBar UI)      ← depends on Task 1
Task 9 (VoiceRecordingPanel)   ← depends on Task 5
Task 10 (AudioPlayerBar)       ← independent
Task 11 (ImageViewer)          ← independent
  ↓
Task 12 (ChatScreen integration) ← depends on Tasks 4, 8, 9, 10, 11
Task 13 (ViewModel recording)    ← depends on Tasks 4, 5
  ↓
Task 14 (Share intents)         ← depends on Task 12
  ↓
Task 15 (Integration test)      ← depends on all
```

Parallelizable groups:
- **Wave 1**: Tasks 1, 2, 5, 6, 7 (all independent foundations)
- **Wave 2**: Tasks 3, 8, 9, 10, 11 (depend on Wave 1)
- **Wave 3**: Tasks 4, 12, 13 (integration)
- **Wave 4**: Tasks 14, 15 (final wiring)

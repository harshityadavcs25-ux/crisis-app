package app.crisis.feature.chat

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.crisis.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val settings = Settings(app)

    private val _state = MutableStateFlow(
        ChatUiState(
            modelReady = LlmRuntime.hasModelOnDisk(),
        ),
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var currentJob: Job? = null
    private var session: ChatSession? = null

    private val audioRecorder = AudioRecorder(app)
    val recordingState: StateFlow<RecordingState> = audioRecorder.state

    fun refreshModelPresence() {
        _state.value = _state.value.copy(modelReady = LlmRuntime.hasModelOnDisk())
    }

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

    @SuppressLint("MissingPermission")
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

    fun send(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() && _state.value.pendingAttachments.isEmpty()) return
        if (_state.value.busy) return
        val attachments = _state.value.pendingAttachments.toList()
        if (!LlmRuntime.hasModelOnDisk()) {
            _state.value = _state.value.copy(modelReady = false)
            return
        }

        val newMessages = _state.value.messages + Message(Role.User, trimmed, attachments)
        _state.value = _state.value.copy(
            messages = newMessages + Message(Role.Assistant, "", inProgress = true),
            busy = true,
            error = null,
            pendingAttachments = emptyList(),
        )

        currentJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                // Pre-process Document attachments: render PDF pages as JPEGs so
                // LiteRT-LM receives image files it can decode (not raw PDFs).
                val processedAttachments = attachments.flatMap { att ->
                    when (att) {
                        is Attachment.Document -> {
                            val file = File(att.path)
                            if (file.extension.equals("pdf", ignoreCase = true)) {
                                PdfPageRenderer.renderPages(getApplication(), file).map { pagePath ->
                                    Attachment.Image(uri = Uri.fromFile(File(pagePath)), path = pagePath)
                                }
                            } else {
                                // Text files: pass content as text, not as image
                                listOf(att)
                            }
                        }
                        else -> listOf(att)
                    }
                }

                // Test seam: instrumented tests can inject a fake stream provider so
                // the streaming UI pipeline can be verified without a real model.
                val override = LlmRuntime.streamOverride
                if (override != null) {
                    val builder = StringBuilder()
                    override.invoke(trimmed).collect { chunk ->
                        builder.append(chunk)
                        val msgs = _state.value.messages.toMutableList()
                        val lastIdx = msgs.lastIndex
                        if (lastIdx >= 0) {
                            msgs[lastIdx] = msgs[lastIdx].copy(text = builder.toString())
                            _state.value = _state.value.copy(messages = msgs)
                        }
                    }
                    val msgs = _state.value.messages.toMutableList()
                    val lastIdx = msgs.lastIndex
                    if (lastIdx >= 0) msgs[lastIdx] = msgs[lastIdx].copy(inProgress = false)
                    _state.value = _state.value.copy(messages = msgs, busy = false)
                    return@launch
                }

                val powerSave = settings.powerSaver.first()
                val engine = LlmRuntime.acquire(
                    preferGpu = !powerSave,
                )
                val s = session ?: ChatSession(
                    engine = engine,
                    temperature = settings.temperature.first(),
                    topK = settings.topK.first(),
                    topP = settings.topP.first(),
                    systemPrompt = DEFAULT_SYSTEM_PROMPT,
                ).also { session = it }

                val builder = StringBuilder()
                s.stream(trimmed, processedAttachments).collect { chunk ->
                    builder.append(chunk)
                    val msgs = _state.value.messages.toMutableList()
                    val lastIdx = msgs.lastIndex
                    if (lastIdx >= 0) {
                        msgs[lastIdx] = msgs[lastIdx].copy(text = builder.toString())
                        _state.value = _state.value.copy(messages = msgs)
                    }
                }
                // Mark final
                val msgs = _state.value.messages.toMutableList()
                val lastIdx = msgs.lastIndex
                if (lastIdx >= 0) {
                    msgs[lastIdx] = msgs[lastIdx].copy(inProgress = false)
                }
                _state.value = _state.value.copy(messages = msgs, busy = false)
            } catch (e: ModelMissingException) {
                _state.value = _state.value.copy(
                    busy = false,
                    modelReady = false,
                    messages = _state.value.messages.dropLast(1),
                )
            } catch (e: Throwable) {
                android.util.Log.e("ChatViewModel", "send() failed: ${e.javaClass.name}: ${e.message}", e)
                // If the engine fails to initialize (corrupt .litertlm, OOM, etc.), the model file
                // is suspect. Surface the error and let the user choose to re-download.
                val msg = e.message.orEmpty()
                val cls = e.javaClass.name
                val isInitFailure = msg.contains("initialize", ignoreCase = true) ||
                    (msg.contains("model", ignoreCase = true) && !msg.contains("image", ignoreCase = true)) ||
                    e is ModelMissingException
                _state.value = _state.value.copy(
                    busy = false,
                    error = e.message ?: e.javaClass.simpleName,
                    messages = _state.value.messages.dropLast(1),
                    modelReady = if (isInitFailure) false else _state.value.modelReady,
                )
            }
        }
    }

    fun cancel() {
        currentJob?.cancel()
        currentJob = null
        // Drop the in-progress placeholder if the user stopped before any tokens.
        val msgs = _state.value.messages.toMutableList()
        if (msgs.isNotEmpty() && msgs.last().inProgress && msgs.last().text.isEmpty()) {
            msgs.removeAt(msgs.lastIndex)
        } else if (msgs.isNotEmpty() && msgs.last().inProgress) {
            msgs[msgs.lastIndex] = msgs.last().copy(inProgress = false)
        }
        _state.value = _state.value.copy(messages = msgs, busy = false)
    }

    override fun onCleared() {
        session?.close()
        session = null
        super.onCleared()
    }
}

data class Message(val role: Role, val text: String, val attachments: List<Attachment> = emptyList(), val inProgress: Boolean = false)
enum class Role { User, Assistant }

data class ChatUiState(
    val messages: List<Message> = emptyList(),
    val busy: Boolean = false,
    val modelReady: Boolean = false,
    val error: String? = null,
    val pendingAttachments: List<Attachment> = emptyList(),
    val isRecording: Boolean = false,
)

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

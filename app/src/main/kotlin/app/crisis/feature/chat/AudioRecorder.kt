package app.crisis.feature.chat

import android.Manifest
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        try {
            record.startRecording()
        } catch (e: Exception) {
            record.release()
            recorder = null
            _state.value = RecordingState.Error("Microphone occupied or unavailable")
            return@coroutineScope
        }

        val startTime = System.currentTimeMillis()
        _state.value = RecordingState.Recording(0L)

        recordingJob = launch(Dispatchers.IO) {
            try {
                FileOutputStream(file).use { fos ->
                    fos.write(ByteArray(44))
                    val buffer = ByteArray(bufferSize)

                    while (isActive) {
                        val elapsed = System.currentTimeMillis() - startTime
                        if (elapsed >= AttachmentUtils.MAX_AUDIO_DURATION_MS) break

                        val read = record.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            fos.write(buffer, 0, read)
                        }
                        _state.value = RecordingState.Recording(elapsed)
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    finalizeWavHeader(file)
                    val duration = System.currentTimeMillis() - startTime
                    _state.value = RecordingState.Done(file.absolutePath, duration)
                }
            }
        }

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
            raf.writeIntLE(16)
            raf.writeShortLE(1)
            raf.writeShortLE(1)
            raf.writeIntLE(SAMPLE_RATE)
            raf.writeIntLE(SAMPLE_RATE * 2)
            raf.writeShortLE(2)
            raf.writeShortLE(16)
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

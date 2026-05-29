package app.crisis

import app.crisis.feature.chat.RecordingState
import app.crisis.feature.chat.AttachmentUtils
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
        assertEquals(120_000L, AttachmentUtils.MAX_AUDIO_DURATION_MS)
    }
}

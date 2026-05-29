package app.crisis.feature.chat

import android.content.Context
import androidx.annotation.GuardedBy
import androidx.annotation.VisibleForTesting
import app.crisis.data.Storage
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-wide holder for the LiteRT-LM [Engine]. The engine is expensive to
 * create (loads the model file into memory and warms native runtime state),
 * so we keep one instance and only re-create it when the user changes the
 * model file or backend preference.
 *
 * LiteRT-LM is the successor to MediaPipe `tasks-genai` for on-device LLMs;
 * MediaPipe `LlmInference` is in maintenance mode for Gemma 4. Streaming is
 * exposed through [com.google.ai.edge.litertlm.Conversation.sendMessageAsync]
 * which returns a Kotlin [Flow], so unlike the old `OutputHandler.ProgressListener`
 * fan-out we don't need a process-wide subscriber.
 */
object LlmRuntime {

    private lateinit var appContext: Context
    private val mutex = Mutex()

    @GuardedBy("mutex")
    private var engine: Engine? = null

    @GuardedBy("mutex")
    private var loadedKey: LoadKey? = null

    fun init(context: Context) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
    }

    fun hasModelOnDisk(): Boolean {
        val f = Storage.defaultModelFile(appContext)
        val exists = f.exists()
        val len = if (exists) f.length() else -1
        android.util.Log.i("LlmRuntime", "hasModelOnDisk path=${f.absolutePath} exists=$exists len=$len")
        return exists && len > 0
    }

    fun activeModelFile(): File? =
        Storage.defaultModelFile(appContext).takeIf { it.exists() }

    /**
     * Test seam: when set, [ChatViewModel] uses this provider for streaming
     * instead of the real LiteRT-LM engine. Used by instrumented tests to verify
     * the streaming UI pipeline end-to-end without requiring a Gemma 4 `.litertlm`
     * file on disk or arm64 native libs. Production code never sets this.
     */
    @VisibleForTesting
    var streamOverride: ((String) -> Flow<String>)? = null

    /** Acquire (or lazily create) the LiteRT-LM engine. Must be called off the main thread. */
    suspend fun acquire(preferGpu: Boolean): Engine = mutex.withLock {
        // x86/x86_64 emulators don't have working GPU drivers for LiteRT-LM. Force CPU
        // there to avoid a native SIGSEGV inside nativeCreateEngine on the GPU→CPU
        // retry path. Real arm64 phones still honor the user's preferGpu setting.
        val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val effectivePreferGpu = preferGpu && !abi.startsWith("x86")
        android.util.Log.i(
            "LlmRuntime",
            "acquire() entered, preferGpu=$preferGpu effective=$effectivePreferGpu abi=$abi",
        )
        val file = activeModelFile()
            ?: throw ModelMissingException("No model file at ${Storage.defaultModelFile(appContext)}")
        android.util.Log.i("LlmRuntime", "acquire() using model file=${file.absolutePath} size=${file.length()}")
        val key = LoadKey(file.absolutePath, file.lastModified(), effectivePreferGpu)
        val existing = engine
        if (existing != null && loadedKey == key) return@withLock existing

        existing?.close()
        engine = null
        loadedKey = null

        try {
            android.util.Log.i("LlmRuntime", "creating engine with backend=${if (effectivePreferGpu) "GPU" else "CPU"}")
            val cfg = EngineConfig(
                modelPath = file.absolutePath,
                backend = if (effectivePreferGpu) Backend.GPU() else Backend.CPU(),
                visionBackend = if (effectivePreferGpu) Backend.GPU() else Backend.CPU(),
                audioBackend = Backend.CPU(),
                cacheDir = appContext.cacheDir.absolutePath,
            )
            val e = Engine(cfg)
            e.initialize()
            android.util.Log.i("LlmRuntime", "engine created OK")
            engine = e
            loadedKey = key
            e
        } catch (gpuFailure: Throwable) {
            android.util.Log.w("LlmRuntime", "engine creation failed: ${gpuFailure.javaClass.simpleName}: ${gpuFailure.message}")
            if (!effectivePreferGpu) throw gpuFailure
            // GPU init failed — try to clean up native state before falling back. Closing
            // the (partially-initialized) engine helps release the dispatch context, which
            // otherwise causes nativeCreateEngine to SIGSEGV on the CPU retry.
            try { engine?.close() } catch (_: Throwable) {}
            engine = null
            loadedKey = null

            android.util.Log.i("LlmRuntime", "retrying with CPU backend")
            val cfg = EngineConfig(
                modelPath = file.absolutePath,
                backend = Backend.CPU(),
                visionBackend = Backend.CPU(),
                audioBackend = Backend.CPU(),
                cacheDir = appContext.cacheDir.absolutePath,
            )
            val e = Engine(cfg)
            e.initialize()
            android.util.Log.i("LlmRuntime", "CPU engine created OK")
            engine = e
            loadedKey = key.copy(preferGpu = false)
            e
        }
    }

    suspend fun release() = mutex.withLock {
        engine?.close()
        engine = null
        loadedKey = null
    }

    private data class LoadKey(
        val path: String,
        val mtime: Long,
        val preferGpu: Boolean,
    )
}

class ModelMissingException(message: String) : RuntimeException(message)

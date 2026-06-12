package app.crisis.data

import android.content.Context
import android.os.StatFs
import java.io.File

object Storage {

    private const val MODEL_DIR = "models"
    private const val MODEL_FILE = "gemma.litertlm"

    fun modelDir(context: Context): File =
        File(context.filesDir, MODEL_DIR).apply { if (!exists()) mkdirs() }

    fun defaultModelFile(context: Context): File =
        File(modelDir(context), MODEL_FILE)

    /** Bytes free on the partition that backs [context.filesDir]. */
    fun freeBytes(context: Context): Long {
        val stat = StatFs(context.filesDir.absolutePath)
        return stat.availableBytes
    }

    fun humanSize(bytes: Long): String {
        if (bytes < 0) return "?"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) {
            v /= 1024
            i++
        }
        return if (i == 0) "$bytes ${units[0]}" else "%.1f %s".format(v, units[i])
    }

    fun ensureOfflineStyleUri(ctx: Context): String {
        val outFile = File(ctx.filesDir, "offline-raster.json")
        if (!outFile.exists() || outFile.length() == 0L) {
            runCatching {
                ctx.assets.open("styles/offline-raster.json").use { input ->
                    outFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }.onFailure {
                android.util.Log.e("Storage", "Error copying offline style", it)
            }
        }
        return "file://" + outFile.absolutePath
    }
}

package app.crisis.feature.downloads

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import app.crisis.data.Storage
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resumable HTTP download for the on-device LLM `.litertlm` file. Uses a `.part` sibling
 * file and HTTP `Range` requests to resume on retry. Verifies SHA-256 if provided.
 *
 * Reports progress via [setProgress] with keys [KEY_BYTES_DOWNLOADED] and
 * [KEY_BYTES_TOTAL] so the UI can render a real progress bar.
 *
 * Inputs: [KEY_URL] (required), [KEY_SHA256] (optional), [KEY_DEST] (optional, defaults
 * to the standard model location).
 */
class ModelDownloadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val expectedSha = inputData.getString(KEY_SHA256)
        val destPath = inputData.getString(KEY_DEST)
            ?: Storage.defaultModelFile(applicationContext).absolutePath
        val dest = File(destPath)
        val partial = File("$destPath.part")
        dest.parentFile?.mkdirs()

        DownloadService.start(applicationContext, "Downloading AI model")
        try {
            downloadResumable(url, partial)
            if (expectedSha?.isNotEmpty() == true) {
                val actual = sha256(partial)
                if (!actual.equals(expectedSha, ignoreCase = true)) {
                    partial.delete()
                    return@withContext Result.failure(
                        Data.Builder().putString(KEY_ERROR, "checksum mismatch: $actual").build(),
                    )
                }
            }
            if (dest.exists()) dest.delete()
            if (!partial.renameTo(dest)) {
                return@withContext Result.failure(
                    Data.Builder().putString(KEY_ERROR, "rename failed").build(),
                )
            }
            Result.success()
        } catch (e: HttpException) {
            // Permanent HTTP failures (4xx) — retrying won't help.
            if (e.code in 400..499) {
                Result.failure(Data.Builder().putString(KEY_ERROR, "HTTP ${e.code}").build())
            } else {
                Result.retry()
            }
        } catch (e: Throwable) {
            // Network blip, server 5xx, IO error — try again.
            Result.retry()
        } finally {
            DownloadService.stop(applicationContext)
        }
    }

    private suspend fun downloadResumable(url: String, dest: File) {
        val resumeFrom = if (dest.exists()) dest.length() else 0L
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            if (resumeFrom > 0) setRequestProperty("Range", "bytes=$resumeFrom-")
        }

        connection.connect()
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            throw HttpException(code)
        }
        val isResumed = code == HttpURLConnection.HTTP_PARTIAL

        // Total = resumeFrom + Content-Length when resumed, otherwise just Content-Length.
        // Server may omit Content-Length on chunked responses — guard with -1.
        val contentLength = connection.contentLengthLong.takeIf { it >= 0 } ?: -1L
        val total = if (contentLength < 0) -1L
                    else if (isResumed) resumeFrom + contentLength
                    else contentLength

        var written = if (isResumed) resumeFrom else 0L
        var lastReported = 0L
        suspend fun report() {
            // Throttle setProgress calls to ~once every 256 KB so we don't flood WorkManager.
            if (written - lastReported >= 256 * 1024 || written == total) {
                setProgress(
                    Data.Builder()
                        .putLong(KEY_BYTES_DOWNLOADED, written)
                        .putLong(KEY_BYTES_TOTAL, total)
                        .build(),
                )
                lastReported = written
            }
        }

        connection.inputStream.use { input ->
            if (isResumed) {
                RandomAccessFile(dest, "rw").use { raf ->
                    raf.seek(resumeFrom)
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        written += n
                        report()
                    }
                }
            } else {
                FileOutputStream(dest, false).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        report()
                    }
                }
            }
        }
        connection.disconnect()
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private class HttpException(val code: Int) : RuntimeException("HTTP $code")

    companion object {
        const val KEY_URL = "url"
        const val KEY_SHA256 = "sha256"
        const val KEY_DEST = "dest"
        const val KEY_ERROR = "error"
        const val KEY_BYTES_DOWNLOADED = "bytes_downloaded"
        const val KEY_BYTES_TOTAL = "bytes_total"
        const val UNIQUE = "model_download"
    }
}

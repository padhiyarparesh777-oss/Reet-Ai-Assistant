package com.reet.assistant.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object ModelDownloader {
    suspend fun downloadGguf(
        context: Context,
        rawUrl: String,
        fileName: String = "reet-ai-assistant-Q4_K_M.gguf",
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        require(url.startsWith("https://") || url.startsWith("http://")) {
            "Enter a valid http/https GGUF URL."
        }

        val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
        val safeName = fileName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
        val targetFile = File(modelsDir, safeName)
        val tempFile = File(modelsDir, "$safeName.downloading")

        var currentUrl = url
        var connection: HttpURLConnection? = null
        try {
            repeat(5) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect missing Location header.")
                    conn.disconnect()
                    currentUrl = URL(URL(currentUrl), location).toString()
                } else {
                    connection = conn
                    return@repeat
                }
            }

            val finalConn = connection ?: throw IllegalStateException("Too many redirects.")
            if (finalConn.responseCode !in 200..299) {
                throw IllegalStateException("Download failed with HTTP ${finalConn.responseCode}")
            }

            val totalBytes = finalConn.contentLengthLong
            var downloaded = 0L
            val buffer = ByteArray(16 * 1024)

            finalConn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, totalBytes)
                    }
                }
            }

            if (!OfflineLlmEngine.hasGgufHeader(tempFile)) {
                tempFile.delete()
                throw IllegalArgumentException(
                    "Downloaded file is not a valid GGUF model (check that URL is a direct file link)."
                )
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            targetFile
        } finally {
            connection?.disconnect()
            if (tempFile.exists()) tempFile.delete()
        }
    }
}

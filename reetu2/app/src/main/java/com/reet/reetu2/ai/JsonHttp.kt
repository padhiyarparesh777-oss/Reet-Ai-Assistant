package com.reet.reetu2.ai

import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.monitor.GuardianSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Small non-streaming JSON/HTTP helper used by search, image generation, and cloud sync. */
internal object JsonHttp {

    data class Response(val code: Int, val body: String) {
        val ok: Boolean get() = code in 200..299
    }

    suspend fun post(
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String,
        timeoutMs: Int = 120_000,
    ): Response = request("POST", url, headers, body, timeoutMs)

    suspend fun patch(
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String,
        timeoutMs: Int = 60_000,
    ): Response = request("PATCH", url, headers, body, timeoutMs)

    suspend fun put(
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String,
        timeoutMs: Int = 60_000,
    ): Response = request("PUT", url, headers, body, timeoutMs)

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 60_000,
    ): Response = request("GET", url, headers, null, timeoutMs)

    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        timeoutMs: Int = 60_000,
    ): Response = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = timeoutMs
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            readResponse(connection).also { res ->
                if (!res.ok) {
                    GuardianLog.warning(
                        component = GuardianComponent.NETWORK,
                        message = "HTTP $method failed (${res.code})",
                        detail = "URL=${GuardianSanitizer.sanitizeText(url, 180)}; body=${GuardianSanitizer.sanitizeText(res.body, 220)}",
                        httpCode = res.code,
                    )
                }
            }
        } catch (t: Throwable) {
            GuardianLog.error(
                component = GuardianComponent.NETWORK,
                message = "Network $method error: ${t.message ?: t.javaClass.simpleName}",
                throwable = t,
                detail = "URL=${GuardianSanitizer.sanitizeText(url, 180)}",
            )
            throw t
        } finally {
            connection.disconnect()
        }
    }

    suspend fun getBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 180_000
        }
        try {
            if (connection.responseCode !in 200..299) {
                val code = connection.responseCode
                GuardianLog.warning(
                    component = GuardianComponent.NETWORK,
                    message = "Download failed (HTTP $code)",
                    detail = "URL=${GuardianSanitizer.sanitizeText(url, 180)}",
                    httpCode = code,
                )
                throw IOException("Image download failed (HTTP $code)")
            }
            connection.inputStream.use { it.readBytes() }
        } catch (t: Throwable) {
            if (t !is IOException || t.message?.startsWith("Image download failed") != true) {
                GuardianLog.error(
                    component = GuardianComponent.NETWORK,
                    message = "Download error: ${t.message ?: t.javaClass.simpleName}",
                    throwable = t,
                    detail = "URL=${GuardianSanitizer.sanitizeText(url, 180)}",
                )
            }
            throw t
        } finally {
            connection.disconnect()
        }
    }

    private fun readResponse(connection: HttpURLConnection): Response {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        return Response(code, body)
    }
}

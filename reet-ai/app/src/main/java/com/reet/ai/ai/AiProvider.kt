package com.reet.ai.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** A chat turn in provider-neutral form. */
data class ChatTurn(
    val role: String,
    val text: String,
    val imageDataUris: List<String> = emptyList(),
)

data class ChatRequest(
    val model: String,
    val systemPrompt: String,
    val turns: List<ChatTurn>,
    val temperature: Double = 0.7,
    val maxTokens: Int = 2048,
)

data class TokenUsage(val input: Long = 0L, val output: Long = 0L)

sealed class ProviderReply {
    data class Success(val text: String, val usage: TokenUsage = TokenUsage()) : ProviderReply()
    data class Failure(val message: String, val retryable: Boolean = true) : ProviderReply()
}

/** Every chat provider implements this single streaming surface. */
interface AiProvider {
    val label: String
    suspend fun stream(request: ChatRequest, onDelta: suspend (String) -> Unit): ProviderReply
}

internal data class SseOutcome(
    val httpCode: Int,
    val errorBody: String,
    val receivedData: Boolean,
)

/**
 * Minimal SSE client over [HttpURLConnection].
 *
 * Works with OpenAI, Gemini (`alt=sse`), Anthropic and any OpenAI-compatible
 * gateway, including the bundled Reet proxy. Cancelling the calling coroutine
 * disconnects the socket immediately so "Stop generating" really stops.
 */
internal object HttpSse {

    fun openPost(
        url: String,
        headers: Map<String, String>,
        body: String,
        accept: String = "text/event-stream",
    ): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 30_000
        connection.readTimeout = 180_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Accept", accept)
        headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        return connection
    }

    suspend fun stream(
        connection: HttpURLConnection,
        onData: suspend (String) -> Unit,
    ): SseOutcome = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()[Job]
        val disconnectOnCancel = job?.invokeOnCompletion {
            runCatching { connection.disconnect() }
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val errorBody = runCatching {
                    (connection.errorStream ?: connection.inputStream)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        .orEmpty()
                }.getOrDefault("")
                return@withContext SseOutcome(code, errorBody, receivedData = false)
            }

            var received = false
            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue
                    received = true
                    onData(payload)
                }
            }
            SseOutcome(connection.responseCode, "", received)
        } finally {
            disconnectOnCancel?.dispose()
        }
    }

    fun friendlyHttpError(code: Int, body: String): String {
        val detail = extractErrorMessage(body)
        val base = when (code) {
            400 -> "The provider rejected the request (400)."
            401, 403 -> "API key was rejected ($code). Check the key in Settings → AI Providers."
            404 -> "Model or endpoint not found (404). Check the model id and base URL."
            413 -> "Request too large (413). Remove attachments or shorten the chat."
            429 -> "Rate limit reached (429). Wait a moment or switch models."
            in 500..599 -> "Provider is having trouble ($code). Try again shortly."
            else -> "Provider returned HTTP $code."
        }
        return if (detail.isBlank()) base else "$base $detail"
    }

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return ""
        return runCatching {
            val json = JSONObject(body)
            val error = json.optJSONObject("error")
            when {
                error != null && error.optString("message").isNotBlank() -> error.optString("message")
                error != null && error.optString("type").isNotBlank() -> error.optString("type")
                json.optString("message").isNotBlank() -> json.optString("message")
                else -> body.take(240)
            }
        }.getOrElse { body.take(240) }
    }

    /** Rough token estimate used only when a provider omits usage data. */
    fun estimateTokens(text: String): Long {
        if (text.isBlank()) return 0L
        return estimateTokensFromChars(text.length)
    }

    fun estimateTokensFromChars(chars: Int): Long =
        (chars / 4).toLong().coerceAtLeast(1L)
}

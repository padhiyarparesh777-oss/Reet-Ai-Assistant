package com.reet.reetu2.ai

import kotlinx.coroutines.CancellationException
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
    val tools: List<ToolSpec> = emptyList(),
    /** Optional reasoning effort ("low" | "medium" | "high") for reasoning-capable models. */
    val reasoningEffort: String? = null,
)

data class TokenUsage(
    val input: Long = 0L,
    val output: Long = 0L,
    /** Subset of output tokens spent on hidden reasoning by reasoning-capable models. */
    val reasoning: Long = 0L,
)

sealed class ProviderReply {
    data class Success(
        val text: String,
        val usage: TokenUsage = TokenUsage(),
        val toolCalls: List<PhoneActionCall> = emptyList(),
        /** Hidden reasoning/thought stream when the provider exposes it. */
        val reasoning: String = "",
    ) : ProviderReply()

    data class Failure(val message: String, val retryable: Boolean = true) : ProviderReply()
}

/** Every chat provider implements this single streaming surface. */
interface AiProvider {
    val label: String
    suspend fun stream(request: ChatRequest, onDelta: suspend (String) -> Unit): ProviderReply
}

internal sealed class SseResult {
    data class Http(val code: Int, val errorBody: String) : SseResult()
    data class ConnectError(val message: String) : SseResult()
    data class StreamError(val message: String) : SseResult()
}

internal fun SseResult.toFailureOrNull(
    connectPrefix: String,
    streamPrefix: String,
): ProviderReply.Failure? = when (this) {
    is SseResult.ConnectError -> ProviderReply.Failure("$connectPrefix: $message")
    is SseResult.StreamError -> ProviderReply.Failure("$streamPrefix: $message")
    is SseResult.Http -> if (code !in 200..299) {
        ProviderReply.Failure(
            HttpSse.friendlyHttpError(code, errorBody),
            retryable = code != 401 && code != 403,
        )
    } else {
        null
    }
}

/** Splits a `data:<mime>;base64,<payload>` URI into `(mime, base64)`. */
internal fun parseDataUri(dataUri: String): Pair<String, String>? {
    if (!dataUri.startsWith("data:")) return null
    val comma = dataUri.indexOf(',')
    if (comma <= 5) return null
    val meta = dataUri.substring(5, comma)
    val mime = meta.substringBefore(';').ifBlank { "image/jpeg" }
    return mime to dataUri.substring(comma + 1)
}

/** Reads a JSON string field while treating explicit JSON `null` as empty instead of `"null"`. */
internal fun JSONObject.nonNullString(key: String): String =
    if (isNull(key)) "" else optString(key, "")

/**
 * Minimal SSE client over [HttpURLConnection].
 *
 * Runs entirely on [Dispatchers.IO] and disconnects the socket immediately when
 * the calling coroutine is cancelled so "Stop generating" really stops.
 */
internal object HttpSse {

    suspend fun postAndStream(
        url: String,
        headers: Map<String, String>,
        body: String,
        accept: String = "text/event-stream",
        onData: suspend (String) -> Unit,
    ): SseResult = withContext(Dispatchers.IO) {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", accept)
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return@withContext SseResult.ConnectError(error.message ?: "network error")
        }

        val job = currentCoroutineContext()[Job]
        val disconnectOnCancel = job?.invokeOnCompletion {
            runCatching { connection.disconnect() }
        }
        try {
            try {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                return@withContext SseResult.ConnectError(error.message ?: "network error")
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
                    return@withContext SseResult.Http(code, errorBody)
                }

                BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val payload = line.removePrefix("data:").trim()
                        if (payload.isEmpty() || payload == "[DONE]") continue
                        onData(payload)
                    }
                }
                SseResult.Http(code, "")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                SseResult.StreamError(error.message ?: "connection lost")
            }
        } finally {
            disconnectOnCancel?.dispose()
            runCatching { connection.disconnect() }
        }
    }

    fun friendlyHttpError(code: Int, body: String): String {
        val detail = extractErrorMessage(body)
        val base = when (code) {
            400 -> "The provider rejected the request (400)."
            401, 403 -> "API key was rejected ($code). Check the key in Settings → AI Models & Memory → AI providers & models."
            402 -> "Free tier cooldown or quota reached (402). Wait ~45 seconds or switch providers."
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
                error != null && error.nonNullString("message").isNotBlank() -> error.nonNullString("message")
                error != null && error.nonNullString("type").isNotBlank() -> error.nonNullString("type")
                json.nonNullString("message").isNotBlank() -> json.nonNullString("message")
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

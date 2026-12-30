package com.reet.reetu2.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

internal object GradioSseUtils {

    /**
     * Extracts cumulative generated text from a Gradio `data: [...]` JSON array line
     * without throwing on empty/heartbeat lines. Pure stdlib string scan for JVM safety.
     */
    fun extractCumulativeText(dataLine: String): String? {
        val trimmed = dataLine.trim()
        if (!trimmed.startsWith("[")) return null
        val firstQuote = trimmed.indexOf('"')
        if (firstQuote < 0) return null
        val sb = StringBuilder()
        var i = firstQuote + 1
        var escaped = false
        while (i < trimmed.length) {
            val ch = trimmed[i]
            if (escaped) {
                when (ch) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'u' -> {
                        if (i + 4 < trimmed.length) {
                            val hex = trimmed.substring(i + 1, i + 5)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 4
                            }
                        }
                    }
                    else -> sb.append(ch)
                }
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == '"') {
                return sb.toString()
            } else {
                sb.append(ch)
            }
            i++
        }
        return null
    }

    /** Computes the new incremental delta given the cumulative text emitted so far. */
    fun computeDelta(previousCumulative: String, nextCumulative: String): String {
        if (nextCumulative.isEmpty()) return ""
        return when {
            previousCumulative.isEmpty() -> nextCumulative
            nextCumulative.startsWith(previousCumulative) -> nextCumulative.substring(previousCumulative.length)
            nextCumulative.length > previousCumulative.length -> nextCumulative.substring(previousCumulative.length)
            else -> ""
        }
    }

    fun buildCombinedPrompt(request: ChatRequest): String = buildString {
        if (request.systemPrompt.isNotBlank()) {
            appendLine("System:")
            appendLine(request.systemPrompt.trim())
            appendLine()
        }
        val recent = request.turns.takeLast(8)
        recent.forEach { turn ->
            val speaker = if (turn.role == "assistant") "Assistant" else "User"
            append(speaker).append(": ").appendLine(turn.text.trim())
        }
        append("Assistant:")
    }
}

/**
 * Multi-engine Free AI provider requiring zero API key:
 * - Primary (`openai-fast`): Pollinations OpenAI-compatible SSE endpoint
 * - Built-in zero-cooldown open backups: Hugging Face `Llama 3.2 3B` and `Gemma 2 2B`
 *
 * Also handles custom base URLs seamlessly if a user overrides the Free AI endpoint.
 */
class FreeAiProvider(
    private val baseUrl: String,
    private val apiKey: String,
    override val label: String = "Free AI (No Key)",
) : AiProvider {

    override suspend fun stream(
        request: ChatRequest,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply {
        val model = request.model.trim().lowercase()
        val isCustomUrl = baseUrl.isNotBlank() && !baseUrl.contains("pollinations.ai", ignoreCase = true)
        if (isCustomUrl) {
            return OpenAiCompatibleProvider(baseUrl, apiKey, label = label).stream(request, onDelta)
        }

        if (model == MODEL_LLAMA_FREE) {
            return streamWithGradioFallback(
                request = request,
                engines = listOf(LLAMA_32_3B, GEMMA_2_2B),
                onDelta = onDelta,
            )
        }
        if (model == MODEL_GEMMA_FREE) {
            return streamWithGradioFallback(
                request = request,
                engines = listOf(GEMMA_2_2B, LLAMA_32_3B),
                onDelta = onDelta,
            )
        }

        // Try Pollinations first if not cooling down from a recent 402/429.
        val now = System.currentTimeMillis()
        var pollinationsFailure: ProviderReply.Failure? = null
        if (now >= pollinationsCooldownUntilMs) {
            var emitted = 0
            val primary = OpenAiCompatibleProvider(
                baseUrl = baseUrl.ifBlank { DEFAULT_POLLINATIONS_URL },
                apiKey = apiKey,
                label = label,
            ).stream(request) { chunk ->
                emitted += chunk.length
                onDelta(chunk)
            }
            if (primary is ProviderReply.Success) return primary
            if (primary is ProviderReply.Failure) {
                if (emitted > 0) return primary
                pollinationsFailure = primary
                if (primary.message.contains("402") || primary.message.contains("429")) {
                    pollinationsCooldownUntilMs = System.currentTimeMillis() + 45_000L
                }
            }
        }

        // Seamless automatic fallback to zero-key Hugging Face open models before failing.
        val hfReply = streamWithGradioFallback(
            request = request,
            engines = listOf(LLAMA_32_3B, GEMMA_2_2B),
            onDelta = onDelta,
        )
        if (hfReply is ProviderReply.Success) return hfReply
        return pollinationsFailure ?: hfReply
    }

    private suspend fun streamWithGradioFallback(
        request: ChatRequest,
        engines: List<GradioEngine>,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply {
        var lastError = ""
        for (engine in engines) {
            var emitted = 0
            val reply = callGradioGenerate(engine, request) { chunk ->
                emitted += chunk.length
                onDelta(chunk)
            }
            if (reply is ProviderReply.Success) return reply
            if (reply is ProviderReply.Failure) {
                if (emitted > 0) return reply
                lastError = reply.message
            }
        }
        return ProviderReply.Failure(
            lastError.ifBlank { "All built-in free AI engines are temporarily busy. Wait a moment or retry." },
        )
    }

    private suspend fun callGradioGenerate(
        engine: GradioEngine,
        request: ChatRequest,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply = withContext(Dispatchers.IO) {
        val combinedPrompt = GradioSseUtils.buildCombinedPrompt(request)
        val postUrl = "${engine.baseUrl}/gradio_api/call/generate"
        val payload = JSONObject().put(
            "data",
            JSONArray()
                .put(combinedPrompt)
                .put(request.maxTokens.coerceIn(128, 1024))
                .put(request.temperature.coerceIn(0.1, 1.0))
                .put(0.9)
                .put(50)
                .put(1.1),
        ).toString()

        val postConn = try {
            (URL(postUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "ReetAI/1.0")
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            return@withContext ProviderReply.Failure("${engine.label}: ${e.message ?: "connect failed"}")
        }

        val cancelPost = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { postConn.disconnect() }
        }
        val eventId = try {
            postConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = postConn.responseCode
            val body = (if (code in 200..299) postConn.inputStream else postConn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                return@withContext ProviderReply.Failure("${engine.label} returned HTTP $code")
            }
            runCatching { JSONObject(body).optString("event_id") }.getOrNull().orEmpty()
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            return@withContext ProviderReply.Failure("${engine.label}: ${e.message ?: "post failed"}")
        } finally {
            cancelPost?.dispose()
            postConn.disconnect()
        }

        if (eventId.isBlank()) {
            return@withContext ProviderReply.Failure("${engine.label} returned no event id.")
        }

        val sseUrl = "${engine.baseUrl}/gradio_api/call/generate/$eventId"
        val sseConn = try {
            (URL(sseUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 25_000
                setRequestProperty("Accept", "text/event-stream")
                setRequestProperty("User-Agent", "ReetAI/1.0")
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            return@withContext ProviderReply.Failure("${engine.label}: ${e.message ?: "stream failed"}")
        }

        val cumulativeBuilder = StringBuilder()
        var previousCumulative = ""
        val cancelSse = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { sseConn.disconnect() }
        }
        try {
            val code = sseConn.responseCode
            if (code !in 200..299) {
                return@withContext ProviderReply.Failure("${engine.label} stream HTTP $code")
            }
            var currentEvent = ""
            BufferedReader(InputStreamReader(sseConn.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    when {
                        trimmed.startsWith("event:") -> {
                            currentEvent = trimmed.removePrefix("event:").trim().lowercase()
                        }
                        trimmed.startsWith("data:") -> {
                            val dataPayload = trimmed.removePrefix("data:").trim()
                            when (currentEvent) {
                                "error" -> return@withContext ProviderReply.Failure(
                                    "${engine.label} is busy (${dataPayload.take(100)}).",
                                )
                                "generating", "complete" -> {
                                    val next = GradioSseUtils.extractCumulativeText(dataPayload).orEmpty()
                                    val delta = GradioSseUtils.computeDelta(previousCumulative, next)
                                    if (delta.isNotEmpty()) {
                                        cumulativeBuilder.append(delta)
                                        onDelta(delta)
                                        previousCumulative = next
                                    } else if (next.length > previousCumulative.length) {
                                        previousCumulative = next
                                    }
                                    if (currentEvent == "complete") break
                                }
                            }
                        }
                    }
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            return@withContext ProviderReply.Failure("${engine.label}: ${e.message ?: "stream interrupted"}")
        } finally {
            cancelSse?.dispose()
            sseConn.disconnect()
        }

        val text = cumulativeBuilder.toString().trim()
        if (text.isEmpty()) {
            return@withContext ProviderReply.Failure("${engine.label} returned an empty response.")
        }
        ProviderReply.Success(
            text = text,
            usage = TokenUsage(
                input = HttpSse.estimateTokensFromChars(combinedPrompt.length),
                output = HttpSse.estimateTokens(text),
            ),
        )
    }

    private data class GradioEngine(val label: String, val baseUrl: String)

    companion object {
        const val DEFAULT_POLLINATIONS_URL = "https://text.pollinations.ai/openai"
        const val MODEL_LLAMA_FREE = "llama-3.2-3b-free"
        const val MODEL_GEMMA_FREE = "gemma-2-2b-free"

        @Volatile
        private var pollinationsCooldownUntilMs: Long = 0L

        private val LLAMA_32_3B = GradioEngine(
            label = "Llama 3.2 3B Free",
            baseUrl = "https://huggingface-projects-llama-3-2-3b-instruct.hf.space",
        )
        private val GEMMA_2_2B = GradioEngine(
            label = "Gemma 2 2B Free",
            baseUrl = "https://huggingface-projects-gemma-2-2b-it.hf.space",
        )
    }
}

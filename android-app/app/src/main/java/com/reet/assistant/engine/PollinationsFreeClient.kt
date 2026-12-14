package com.reet.assistant.engine

import com.reet.assistant.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

internal object OpenAiSseParser {
    private val RETRY_SECONDS_REGEX = Regex("""retry\s+after\s+(\d+)\s*s""", RegexOption.IGNORE_CASE)

    fun parseChunkLine(rawLine: String): String? {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(":")) return null

        val payload = if (trimmed.startsWith("data:")) {
            trimmed.removePrefix("data:").trim()
        } else if (trimmed.startsWith("{")) {
            trimmed
        } else {
            return null
        }

        if (payload.isEmpty() || payload == "[DONE]") return null

        val root = MiniJson.parse(payload) as? Map<*, *> ?: return null
        val choices = root["choices"] as? List<*> ?: return null
        val firstChoice = choices.firstOrNull() as? Map<*, *> ?: return null

        val delta = firstChoice["delta"] as? Map<*, *>
        if (delta != null) {
            val content = delta["content"] as? String
            if (!content.isNullOrEmpty()) return content
            return null
        }

        val message = firstChoice["message"] as? Map<*, *>
        val msgContent = message?.get("content") as? String
        return msgContent?.takeIf { it.isNotEmpty() }
    }

    fun parseRateLimitMessage(
        rawBody: String,
        httpCode: Int,
        providerLabel: String = "Free AI",
    ): String {
        val root = MiniJson.parse(rawBody.trim()) as? Map<*, *>
        val errorObj = root?.get("error") as? Map<*, *>
        val code = errorObj?.get("code") as? String
        val serverMessage = (errorObj?.get("message") as? String).orEmpty()

        val retryMatch = RETRY_SECONDS_REGEX.find(serverMessage)
        val waitHint = retryMatch?.groupValues?.getOrNull(1)?.let { "${it}s" }

        if (httpCode == 402 || code == "FREE_LIMIT") {
            val waitPart = if (waitHint != null) "Please wait $waitHint and try again" else "Please wait ~45s and try again"
            return "Free AI cooldown (1 reply / 45s per IP). $waitPart — or add a free Groq / Gemini API Key in Settings for instant replies."
        }
        if (httpCode == 429) {
            return "$providerLabel rate limit reached. ${serverMessage.ifBlank { "Please retry shortly." }}"
        }

        val detail = serverMessage.ifBlank { rawBody.trim() }.take(220)
        return "$providerLabel error ($httpCode): ${detail.ifBlank { "Request failed" }}"
    }

    private class MiniJson(private val src: String) {
        private var pos = 0

        companion object {
            fun parse(input: String): Any? {
                if (input.isBlank()) return null
                return try {
                    val parser = MiniJson(input)
                    parser.skipWs()
                    parser.readValue()
                } catch (_: Exception) {
                    null
                }
            }
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun readValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?> {
            pos++ // skip '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                if (pos >= src.length || src[pos] != '"') break
                val key = readString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') break
                pos++
                val value = readValue()
                map[key] = value
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == '}') pos++
                    break
                }
            }
            return map
        }

        private fun readArray(): List<Any?> {
            pos++ // skip '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(readValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == ']') pos++
                    break
                }
            }
            return list
        }

        private fun readString(): String {
            pos++ // skip '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) break
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 <= src.length) {
                                    val hex = src.substring(pos, pos + 4)
                                    pos += 4
                                    hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun readLiteral(token: String, value: Any?): Any? {
            if (src.startsWith(token, pos)) {
                pos += token.length
                return value
            }
            return null
        }

        private fun readNumber(): Number? {
            val start = pos
            while (pos < src.length) {
                val c = src[pos]
                if (c.isDigit() || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    pos++
                } else {
                    break
                }
            }
            val raw = src.substring(start, pos)
            return raw.toLongOrNull() ?: raw.toDoubleOrNull()
        }
    }
}

object PollinationsFreeClient {
    private const val POLLINATIONS_ENDPOINT_URL = "https://text.pollinations.ai/openai"
    private const val GROQ_ENDPOINT_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val OPENROUTER_ENDPOINT_URL = "https://openrouter.ai/api/v1/chat/completions"
    const val DEFAULT_FREE_MODEL = "openai-fast"
    const val DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile"
    const val DEFAULT_OPENROUTER_MODEL = "openrouter/free"

    suspend fun generateStreamingChat(
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText = streamOpenAiChat(
        endpointUrl = POLLINATIONS_ENDPOINT_URL,
        modelName = DEFAULT_FREE_MODEL,
        apiKey = null,
        includePrivateFlag = true,
        providerLabel = "Free AI",
        systemPrompt = systemPrompt,
        history = history,
        memoryContext = memoryContext,
        userMessage = userMessage,
        onPartialText = onPartialText,
    )

    suspend fun generateGroqChat(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText = streamOpenAiChat(
        endpointUrl = GROQ_ENDPOINT_URL,
        modelName = modelName.trim().ifBlank { DEFAULT_GROQ_MODEL },
        apiKey = apiKey,
        includePrivateFlag = false,
        providerLabel = "Groq AI",
        systemPrompt = systemPrompt,
        history = history,
        memoryContext = memoryContext,
        userMessage = userMessage,
        onPartialText = onPartialText,
    )

    suspend fun generateOpenRouterChat(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText = streamOpenAiChat(
        endpointUrl = OPENROUTER_ENDPOINT_URL,
        modelName = modelName.trim().ifBlank { DEFAULT_OPENROUTER_MODEL },
        apiKey = apiKey,
        includePrivateFlag = false,
        providerLabel = "Jarvis (OpenRouter)",
        extraHeaders = mapOf(
            "HTTP-Referer" to "https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant",
            "X-Title" to "Reet AI",
        ),
        systemPrompt = systemPrompt,
        history = history,
        memoryContext = memoryContext,
        userMessage = userMessage,
        onPartialText = onPartialText,
    )

    private suspend fun streamOpenAiChat(
        endpointUrl: String,
        modelName: String,
        apiKey: String?,
        includePrivateFlag: Boolean,
        providerLabel: String,
        extraHeaders: Map<String, String> = emptyMap(),
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText = withContext(Dispatchers.IO) {
        val messages = JSONArray()
        if (systemPrompt.isNotBlank()) {
            messages.put(
                JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt.trim())
                }
            )
        }

        for (msg in history.takeLast(8)) {
            if (msg.content.isBlank()) continue
            val role = if (msg.role == "assistant") "assistant" else "user"
            messages.put(
                JSONObject().apply {
                    put("role", role)
                    put("content", msg.content)
                }
            )
        }

        val finalPrompt = if (memoryContext.isNotBlank()) {
            "$memoryContext\n$userMessage"
        } else {
            userMessage
        }
        messages.put(
            JSONObject().apply {
                put("role", "user")
                put("content", finalPrompt)
            }
        )

        val payload = JSONObject().apply {
            put("model", modelName)
            put("messages", messages)
            put("stream", true)
            if (includePrivateFlag) {
                put("private", true)
            }
        }

        val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("User-Agent", "Reet-AI-Android/1.0")
            if (!apiKey.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            for ((k, v) in extraHeaders) {
                setRequestProperty(k, v)
            }
        }

        try {
            conn.outputStream.use { out ->
                out.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: conn.inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: ""
                throw IllegalStateException(
                    OpenAiSseParser.parseRateLimitMessage(errText, code, providerLabel)
                )
            }

            val fullText = StringBuilder()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    val delta = OpenAiSseParser.parseChunkLine(line)
                    if (!delta.isNullOrEmpty()) {
                        fullText.append(delta)
                        onPartialText?.invoke(fullText.toString())
                    }
                }
            }

            val reply = fullText.toString().trim()
            if (reply.isEmpty()) {
                throw IllegalStateException("$providerLabel returned an empty response. Please try again.")
            }

            GeminiTurnResult.FinalText(
                text = reply,
                toolsUsed = emptyList(),
                citations = emptyList(),
            )
        } finally {
            conn.disconnect()
        }
    }
}

package com.reet.assistant.engine

import com.reet.assistant.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    fun parseModelIds(rawJson: String): List<String> {
        val root = MiniJson.parse(rawJson.trim()) as? Map<*, *> ?: return emptyList()
        val data = (root["data"] as? List<*>) ?: (root["models"] as? List<*>) ?: return emptyList()
        return data.mapNotNull { item ->
            val obj = item as? Map<*, *> ?: return@mapNotNull null
            val active = obj["active"] as? Boolean ?: true
            if (!active) return@mapNotNull null
            val id = (obj["id"] as? String) ?: (obj["name"] as? String) ?: (obj["model"] as? String)
            id?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    fun extractNonStreamingReply(rawBody: String): String? {
        val root = MiniJson.parse(rawBody.trim()) as? Map<*, *> ?: return null
        val choices = root["choices"] as? List<*>
        val firstChoice = choices?.firstOrNull() as? Map<*, *>
        val choiceMsg = firstChoice?.get("message") as? Map<*, *>
        val choiceText = (choiceMsg?.get("content") as? String) ?: (firstChoice?.get("text") as? String)
        if (!choiceText.isNullOrBlank()) return choiceText.trim()

        val topMsg = root["message"] as? Map<*, *>
        val topContent = (topMsg?.get("content") as? String)
            ?: (root["response"] as? String)
            ?: (root["output_text"] as? String)
        return topContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal class MiniJson(private val src: String) {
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

object OpenAiModelCatalog {
    private val NON_CHAT_TOKENS = listOf(
        "whisper", "distil-whisper", "tts", "orpheus", "guard", "safeguard", "prompt-guard",
        "embed", "rerank", "playai", "moderation", "audio", "speech",
    )

    private val GROQ_PRIORITY_PREFIXES = listOf(
        "openai/gpt-oss-120b",
        "llama-3.3-70b",
        "meta-llama/llama-4",
        "qwen/",
        "moonshotai/kimi",
        "openai/gpt-oss-20b",
        "llama-3.1-8b",
        "llama",
        "gemma",
    )

    fun isGroqChatModel(modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        if (lower.isEmpty()) return false
        return NON_CHAT_TOKENS.none { token -> lower.contains(token) }
    }

    fun rankGroqChatModels(rawIds: List<String>): List<String> =
        rawIds.distinct()
            .filter { isGroqChatModel(it) }
            .sortedWith(
                compareBy<String> { id ->
                    val lower = id.lowercase()
                    val idx = GROQ_PRIORITY_PREFIXES.indexOfFirst { lower.startsWith(it) || lower.contains(it) }
                    if (idx >= 0) idx else GROQ_PRIORITY_PREFIXES.size
                }.thenBy { it }
            )

    fun pickFallbackGroqModel(rawIds: List<String>, failedModel: String): String? {
        val cleanFailed = failedModel.trim()
        return rankGroqChatModels(rawIds).firstOrNull { !it.equals(cleanFailed, ignoreCase = true) }
    }
}

object CustomProviderUrlHelper {
    private val LOCAL_HOST_PREFIXES = listOf("localhost", "127.0.0.1", "10.", "192.168.", "172.")

    fun normalizeBaseInput(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        val lower = trimmed.lowercase()
        val scheme = if (LOCAL_HOST_PREFIXES.any { lower.startsWith(it) }) "http://" else "https://"
        return "$scheme$trimmed"
    }

    fun normalizeChatUrl(rawUrl: String): String {
        val base = normalizeBaseInput(rawUrl)
        if (base.isEmpty()) return ""
        val lower = base.lowercase()
        return when {
            lower.endsWith("/chat/completions") ||
                lower.endsWith("/completions") ||
                lower.endsWith("/openai") ||
                lower.endsWith("/api/chat") -> base
            lower.endsWith("/v1") || lower.endsWith("/v1beta/openai") -> "$base/chat/completions"
            else -> "$base/v1/chat/completions"
        }
    }

    fun deriveModelsUrl(rawUrl: String): String {
        val base = normalizeBaseInput(rawUrl)
        if (base.isEmpty()) return ""
        val lower = base.lowercase()
        return when {
            lower.endsWith("/chat/completions") -> base.dropLast("/chat/completions".length) + "/models"
            lower.endsWith("/completions") -> base.dropLast("/completions".length) + "/models"
            lower.endsWith("/api/chat") -> base.dropLast("/api/chat".length) + "/api/tags"
            lower.endsWith("/openai") -> "$base/models"
            lower.endsWith("/v1") || lower.endsWith("/v1beta/openai") -> "$base/models"
            else -> "$base/v1/models"
        }
    }

    fun alternateChatUrl(normalizedChatUrl: String): String? {
        val suffix = "/v1/chat/completions"
        return if (normalizedChatUrl.lowercase().endsWith(suffix)) {
            normalizedChatUrl.dropLast(suffix.length) + "/chat/completions"
        } else {
            null
        }
    }
}

internal class ModelAccessException(
    message: String,
    val httpCode: Int,
) : IllegalStateException(message)

object PollinationsFreeClient {
    private const val POLLINATIONS_ENDPOINT_URL = "https://text.pollinations.ai/openai"
    private const val GROQ_ENDPOINT_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val GROQ_MODELS_URL = "https://api.groq.com/openai/v1/models"
    private const val OPENROUTER_ENDPOINT_URL = "https://openrouter.ai/api/v1/chat/completions"
    const val DEFAULT_FREE_MODEL = "openai-fast"
    const val DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile"
    const val DEFAULT_OPENROUTER_MODEL = "openrouter/free"
    private const val POLLINATIONS_COOLDOWN_MS = 46_000L
    private val pollinationsMutex = Mutex()

    @Volatile
    private var pollinationsBlockedUntilMs: Long = 0L

    fun isPollinationsCoolingDown(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs < pollinationsBlockedUntilMs

    fun pollinationsCooldownRemainingMs(nowMs: Long = System.currentTimeMillis()): Long =
        (pollinationsBlockedUntilMs - nowMs).coerceAtLeast(0L)

    fun parseRetryAfterSeconds(rawBody: String): Long? {
        val m = Regex("""retry\s+after\s+(\d+)\s*s""", RegexOption.IGNORE_CASE).find(rawBody)
        return m?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    suspend fun fetchAvailableGroqModels(apiKey: String): List<String> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return emptyList()
        return fetchModelsAtUrl(GROQ_MODELS_URL, cleanKey)
    }

    suspend fun fetchModelsForCustomUrl(rawEndpointUrl: String, apiKey: String? = null): List<String> {
        val modelsUrl = CustomProviderUrlHelper.deriveModelsUrl(rawEndpointUrl)
        if (modelsUrl.isEmpty()) return emptyList()
        val primary = fetchModelsAtUrl(modelsUrl, apiKey?.trim()?.ifBlank { null })
        if (primary.isNotEmpty()) return primary
        val altModelsUrl = CustomProviderUrlHelper.normalizeBaseInput(rawEndpointUrl)
            .takeIf { it.isNotEmpty() && !it.lowercase().endsWith("/models") }
            ?.let { "$it/models" }
        return if (altModelsUrl != null && !altModelsUrl.equals(modelsUrl, ignoreCase = true)) {
            fetchModelsAtUrl(altModelsUrl, apiKey?.trim()?.ifBlank { null })
        } else {
            emptyList()
        }
    }

    private suspend fun fetchModelsAtUrl(modelsUrl: String, apiKey: String?): List<String> = withContext(Dispatchers.IO) {
        val conn = (URL(modelsUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "Reet-AI-Android/1.0")
            if (!apiKey.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
        }
        try {
            if (conn.responseCode !in 200..299) return@withContext emptyList()
            val body = conn.inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            OpenAiModelCatalog.rankGroqChatModels(OpenAiSseParser.parseModelIds(body))
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    suspend fun generateStreamingChat(
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText = pollinationsMutex.withLock {
        val result = streamOpenAiChat(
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
        pollinationsBlockedUntilMs = System.currentTimeMillis() + POLLINATIONS_COOLDOWN_MS
        result
    }

    suspend fun generateStreamingChatWaitingCooldown(
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        maxWaitMs: Long = 49_000L,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText = pollinationsMutex.withLock {
        val remaining = pollinationsCooldownRemainingMs()
        if (remaining > 0L) {
            if (remaining > maxWaitMs) {
                throw IllegalStateException("Free AI cooldown ${(remaining / 1000L) + 1}s remaining")
            }
            onPartialText?.invoke("Waiting ${(remaining / 1000L) + 1}s for free rate limit...")
            delay(remaining + 450L)
        }
        val result = streamOpenAiChat(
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
        pollinationsBlockedUntilMs = System.currentTimeMillis() + POLLINATIONS_COOLDOWN_MS
        result
    }

    suspend fun generateGroqChat(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onModelAutoSwitched: ((String) -> Unit)? = null,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText {
        val requested = modelName.trim().ifBlank { DEFAULT_GROQ_MODEL }
        return try {
            streamOpenAiChat(
                endpointUrl = GROQ_ENDPOINT_URL,
                modelName = requested,
                apiKey = apiKey,
                includePrivateFlag = false,
                providerLabel = "Friday (Groq)",
                systemPrompt = systemPrompt,
                history = history,
                memoryContext = memoryContext,
                userMessage = userMessage,
                onPartialText = onPartialText,
            )
        } catch (err: ModelAccessException) {
            val available = fetchAvailableGroqModels(apiKey)
            val fallback = OpenAiModelCatalog.pickFallbackGroqModel(available, failedModel = requested)
            if (fallback != null) {
                onModelAutoSwitched?.invoke(fallback)
                streamOpenAiChat(
                    endpointUrl = GROQ_ENDPOINT_URL,
                    modelName = fallback,
                    apiKey = apiKey,
                    includePrivateFlag = false,
                    providerLabel = "Friday (Groq)",
                    systemPrompt = systemPrompt,
                    history = history,
                    memoryContext = memoryContext,
                    userMessage = userMessage,
                    onPartialText = onPartialText,
                )
            } else {
                val hint = if (available.isEmpty()) {
                    "Aapke Groq account par koi chat model enabled nahi mila. https://console.groq.com/settings/limits par models enable karein ya apni Groq key check karein."
                } else {
                    "Groq account ke active models: ${available.joinToString(", ")}"
                }
                throw IllegalStateException("${err.message}\n$hint")
            }
        }
    }

    suspend fun generateOpenRouterChat(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onModelAutoSwitched: ((String) -> Unit)? = null,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText {
        val requested = modelName.trim().ifBlank { DEFAULT_OPENROUTER_MODEL }
        val openRouterHeaders = mapOf(
            "HTTP-Referer" to "https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant",
            "X-Title" to "Reet AI",
        )
        return try {
            streamOpenAiChat(
                endpointUrl = OPENROUTER_ENDPOINT_URL,
                modelName = requested,
                apiKey = apiKey,
                includePrivateFlag = false,
                providerLabel = "Jarvis (OpenRouter)",
                extraHeaders = openRouterHeaders,
                systemPrompt = systemPrompt,
                history = history,
                memoryContext = memoryContext,
                userMessage = userMessage,
                onPartialText = onPartialText,
            )
        } catch (err: ModelAccessException) {
            if (!requested.equals(DEFAULT_OPENROUTER_MODEL, ignoreCase = true)) {
                onModelAutoSwitched?.invoke(DEFAULT_OPENROUTER_MODEL)
                streamOpenAiChat(
                    endpointUrl = OPENROUTER_ENDPOINT_URL,
                    modelName = DEFAULT_OPENROUTER_MODEL,
                    apiKey = apiKey,
                    includePrivateFlag = false,
                    providerLabel = "Jarvis (OpenRouter)",
                    extraHeaders = openRouterHeaders,
                    systemPrompt = systemPrompt,
                    history = history,
                    memoryContext = memoryContext,
                    userMessage = userMessage,
                    onPartialText = onPartialText,
                )
            } else {
                throw err
            }
        }
    }

    suspend fun generateCustomProviderChat(
        endpointUrl: String,
        apiKey: String,
        modelName: String,
        providerLabel: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onModelAutoSwitched: ((String) -> Unit)? = null,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText {
        val chatUrl = CustomProviderUrlHelper.normalizeChatUrl(endpointUrl)
        require(chatUrl.isNotEmpty()) { "$providerLabel link invalid hai. Settings mein sahi URL daalein." }
        val cleanKey = apiKey.trim().ifBlank { null }
        var resolvedModel = modelName.trim()
        if (resolvedModel.isEmpty()) {
            val discovered = fetchModelsForCustomUrl(endpointUrl, cleanKey)
            if (discovered.isNotEmpty()) {
                resolvedModel = discovered.first()
                onModelAutoSwitched?.invoke(resolvedModel)
            } else {
                resolvedModel = "default"
            }
        }
        return try {
            streamOpenAiChat(
                endpointUrl = chatUrl,
                modelName = resolvedModel,
                apiKey = cleanKey,
                includePrivateFlag = false,
                providerLabel = providerLabel,
                systemPrompt = systemPrompt,
                history = history,
                memoryContext = memoryContext,
                userMessage = userMessage,
                onPartialText = onPartialText,
            )
        } catch (err: ModelAccessException) {
            val discovered = fetchModelsForCustomUrl(endpointUrl, cleanKey)
            val fallbackModel = OpenAiModelCatalog.pickFallbackGroqModel(discovered, resolvedModel)
            if (fallbackModel != null) {
                onModelAutoSwitched?.invoke(fallbackModel)
                return streamOpenAiChat(
                    endpointUrl = chatUrl,
                    modelName = fallbackModel,
                    apiKey = cleanKey,
                    includePrivateFlag = false,
                    providerLabel = providerLabel,
                    systemPrompt = systemPrompt,
                    history = history,
                    memoryContext = memoryContext,
                    userMessage = userMessage,
                    onPartialText = onPartialText,
                )
            }
            val altUrl = CustomProviderUrlHelper.alternateChatUrl(chatUrl)
            if (altUrl != null) {
                return streamOpenAiChat(
                    endpointUrl = altUrl,
                    modelName = resolvedModel,
                    apiKey = cleanKey,
                    includePrivateFlag = false,
                    providerLabel = providerLabel,
                    systemPrompt = systemPrompt,
                    history = history,
                    memoryContext = memoryContext,
                    userMessage = userMessage,
                    onPartialText = onPartialText,
                )
            }
            throw err
        }
    }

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
                val msg = OpenAiSseParser.parseRateLimitMessage(errText, code, providerLabel)
                if (endpointUrl == POLLINATIONS_ENDPOINT_URL && (code == 402 || code == 429)) {
                    val waitSec = parseRetryAfterSeconds(errText)?.coerceIn(5L, 90L) ?: 46L
                    pollinationsBlockedUntilMs = System.currentTimeMillis() + (waitSec * 1000L)
                }
                if (code == 404 ||
                    errText.contains("model_not_found", ignoreCase = true) ||
                    errText.contains("does not exist or you do not have access", ignoreCase = true)
                ) {
                    throw ModelAccessException(msg, code)
                }
                throw IllegalStateException(msg)
            }

            val fullText = StringBuilder()
            val rawFallback = StringBuilder()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    if (rawFallback.length < 131_072) {
                        rawFallback.append(line).append('\n')
                    }
                    val delta = OpenAiSseParser.parseChunkLine(line)
                    if (!delta.isNullOrEmpty()) {
                        fullText.append(delta)
                        onPartialText?.invoke(fullText.toString())
                    }
                }
            }

            if (fullText.isEmpty() && rawFallback.isNotEmpty()) {
                val parsedDirect = OpenAiSseParser.extractNonStreamingReply(rawFallback.toString())
                if (!parsedDirect.isNullOrBlank()) {
                    fullText.append(parsedDirect)
                    onPartialText?.invoke(parsedDirect)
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

package com.reet.assistant.engine

import android.content.Context
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.plugins.AppPreviewTagParser
import com.reet.assistant.plugins.PluginRegistry
import com.reet.assistant.plugins.PluginToolSpec
import com.reet.assistant.plugins.UniversalToolCallParser
import kotlinx.coroutines.CancellationException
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

internal data class ToolCallDeltaChunk(
    val index: Int,
    val id: String? = null,
    val nameDelta: String? = null,
    val argsDelta: String? = null,
)

internal data class ParsedOpenAiDelta(
    val textDelta: String = "",
    val toolChunks: List<ToolCallDeltaChunk> = emptyList(),
)

internal data class CompletedToolCall(
    val id: String,
    val name: String,
    val argsJson: String,
)

internal object OpenAiSseParser {
    private val RETRY_SECONDS_REGEX = Regex("""retry\s+after\s+(\d+)\s*s""", RegexOption.IGNORE_CASE)

    fun parseChunkLine(rawLine: String): String? = parseDeltaLine(rawLine).textDelta.takeIf { it.isNotEmpty() }

    fun parseDeltaLine(rawLine: String): ParsedOpenAiDelta {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(":")) return ParsedOpenAiDelta()

        val payload = if (trimmed.startsWith("data:")) {
            trimmed.removePrefix("data:").trim()
        } else if (trimmed.startsWith("{")) {
            trimmed
        } else {
            return ParsedOpenAiDelta()
        }

        if (payload.isEmpty() || payload == "[DONE]") return ParsedOpenAiDelta()

        val root = MiniJson.parse(payload) as? Map<*, *> ?: return ParsedOpenAiDelta()
        val choices = root["choices"] as? List<*> ?: return ParsedOpenAiDelta()
        val firstChoice = choices.firstOrNull() as? Map<*, *> ?: return ParsedOpenAiDelta()

        val delta = firstChoice["delta"] as? Map<*, *>
        if (delta != null) {
            val content = (delta["content"] as? String).orEmpty()
            val rawToolCalls = delta["tool_calls"] as? List<*>
            val chunks = rawToolCalls?.mapIndexedNotNull { posIdx, entry ->
                val obj = entry as? Map<*, *> ?: return@mapIndexedNotNull null
                val idx = (obj["index"] as? Number)?.toInt() ?: posIdx
                val fn = obj["function"] as? Map<*, *>
                ToolCallDeltaChunk(
                    index = idx,
                    id = obj["id"] as? String,
                    nameDelta = fn?.get("name") as? String,
                    argsDelta = fn?.get("arguments") as? String,
                )
            }.orEmpty()
            return ParsedOpenAiDelta(textDelta = content, toolChunks = chunks)
        }

        val message = firstChoice["message"] as? Map<*, *>
        val msgContent = (message?.get("content") as? String).orEmpty()
        val msgToolCalls = message?.get("tool_calls") as? List<*>
        val fullChunks = msgToolCalls?.mapIndexedNotNull { posIdx, entry ->
            val obj = entry as? Map<*, *> ?: return@mapIndexedNotNull null
            val idx = (obj["index"] as? Number)?.toInt() ?: posIdx
            val fn = obj["function"] as? Map<*, *>
            ToolCallDeltaChunk(
                index = idx,
                id = obj["id"] as? String,
                nameDelta = fn?.get("name") as? String,
                argsDelta = fn?.get("arguments") as? String,
            )
        }.orEmpty()
        return ParsedOpenAiDelta(textDelta = msgContent, toolChunks = fullChunks)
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

    fun parseArgsObject(rawArgsJson: String): Map<String, String> {
        val obj = MiniJson.parse(rawArgsJson.trim()) as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((k, v) in obj) {
            val key = (k as? String)?.trim().orEmpty()
            if (key.isNotEmpty() && v != null) {
                out[key] = v.toString()
            }
        }
        return out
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

    fun pickGroqModelForAgent(
        availableIds: List<String>,
        preferredGroqModel: String,
        agentName: String,
    ): String {
        val cleanPreferred = preferredGroqModel.trim().ifBlank { "llama-3.3-70b-versatile" }
        val ranked = rankGroqChatModels(availableIds)
        val pool = if (ranked.isNotEmpty()) ranked else listOf(
            cleanPreferred,
            "openai/gpt-oss-120b",
            "qwen/qwen3-32b",
            "openai/gpt-oss-20b",
            "llama-3.1-8b-instant",
            "llama-3.3-70b-versatile",
        ).distinct()
        return when (agentName.trim().lowercase()) {
            "jarvis" -> pool.firstOrNull {
                val low = it.lowercase()
                ("qwen" in low || "deepseek" in low || "gpt-oss-120b" in low) &&
                    !it.equals(cleanPreferred, ignoreCase = true)
            } ?: pool.firstOrNull { !it.equals(cleanPreferred, ignoreCase = true) } ?: cleanPreferred
            "reet" -> pool.firstOrNull {
                val low = it.lowercase()
                ("gpt-oss-20b" in low || "llama-4" in low || "llama-3.1-8b" in low) &&
                    !it.equals(cleanPreferred, ignoreCase = true)
            } ?: pool.firstOrNull { !it.equals(cleanPreferred, ignoreCase = true) } ?: cleanPreferred
            else -> cleanPreferred
        }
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
        context: Context? = null,
        prefs: AppPreferences? = null,
        activeTools: List<PluginToolSpec> = emptyList(),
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
            context = context,
            prefs = prefs,
            activeTools = activeTools,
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
        context: Context? = null,
        prefs: AppPreferences? = null,
        activeTools: List<PluginToolSpec> = emptyList(),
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
            context = context,
            prefs = prefs,
            activeTools = activeTools,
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
        context: Context? = null,
        prefs: AppPreferences? = null,
        activeTools: List<PluginToolSpec> = emptyList(),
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
                providerLabel = "Groq AI",
                systemPrompt = systemPrompt,
                history = history,
                memoryContext = memoryContext,
                userMessage = userMessage,
                context = context,
                prefs = prefs,
                activeTools = activeTools,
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
                    providerLabel = "Groq AI",
                    systemPrompt = systemPrompt,
                    history = history,
                    memoryContext = memoryContext,
                    userMessage = userMessage,
                    context = context,
                    prefs = prefs,
                    activeTools = activeTools,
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
        context: Context? = null,
        prefs: AppPreferences? = null,
        activeTools: List<PluginToolSpec> = emptyList(),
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
                context = context,
                prefs = prefs,
                activeTools = activeTools,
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
                    context = context,
                    prefs = prefs,
                    activeTools = activeTools,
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
        context: Context? = null,
        prefs: AppPreferences? = null,
        activeTools: List<PluginToolSpec> = emptyList(),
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
                context = context,
                prefs = prefs,
                activeTools = activeTools,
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
                    context = context,
                    prefs = prefs,
                    activeTools = activeTools,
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
                    context = context,
                    prefs = prefs,
                    activeTools = activeTools,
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
        context: Context? = null,
        prefs: AppPreferences? = null,
        activeTools: List<PluginToolSpec> = emptyList(),
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult.FinalText {
        val cappedTools = if (context != null && prefs != null && activeTools.isNotEmpty() && !includePrivateFlag) {
            activeTools.filter { it.category != "screen_control" || it.name.startsWith("screen_") }.take(28)
        } else {
            emptyList()
        }

        val textToolAddendum = if (cappedTools.isEmpty() && context != null && prefs != null && activeTools.isNotEmpty()) {
            PluginRegistry.buildTextToolInstruction(activeTools)
        } else {
            ""
        }
        val effectiveSys = if (textToolAddendum.isNotBlank()) "$systemPrompt\n$textToolAddendum" else systemPrompt

        val messages = JSONArray()
        if (effectiveSys.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", effectiveSys.trim()))
        }
        for (msg in history.takeLast(8)) {
            if (msg.content.isBlank()) continue
            val role = if (msg.role == "assistant") "assistant" else "user"
            messages.put(JSONObject().put("role", role).put("content", msg.content))
        }
        val finalPrompt = if (memoryContext.isNotBlank()) "$memoryContext\n$userMessage" else userMessage
        messages.put(JSONObject().put("role", "user").put("content", finalPrompt))

        val toolsJson = if (cappedTools.isNotEmpty()) PluginRegistry.toOpenAiToolsJsonArray(cappedTools) else null
        val toolsUsed = mutableListOf<String>()
        val previewTags = mutableSetOf<String>()
        var useNativeToolsThisCall = toolsJson != null

        for (step in 0 until 5) {
            coroutineContext.ensureActive()
            val stepResult = try {
                singleOpenAiStreamStep(
                    endpointUrl = endpointUrl,
                    modelName = modelName,
                    apiKey = apiKey,
                    includePrivateFlag = includePrivateFlag,
                    providerLabel = providerLabel,
                    extraHeaders = extraHeaders,
                    messages = messages,
                    toolsJson = if (useNativeToolsThisCall) toolsJson else null,
                    onPartialText = onPartialText,
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val lower = e.message.orEmpty().lowercase()
                if (useNativeToolsThisCall && ("400" in lower || "tool" in lower || "function" in lower)) {
                    // Model does not support native OpenAI function calling cleanly -> retry without native tools
                    useNativeToolsThisCall = false
                    singleOpenAiStreamStep(
                        endpointUrl = endpointUrl,
                        modelName = modelName,
                        apiKey = apiKey,
                        includePrivateFlag = includePrivateFlag,
                        providerLabel = providerLabel,
                        extraHeaders = extraHeaders,
                        messages = messages,
                        toolsJson = null,
                        onPartialText = onPartialText,
                    )
                } else {
                    throw e
                }
            }

            if (stepResult.toolCalls.isNotEmpty() && context != null && prefs != null) {
                val tcJsonArr = JSONArray()
                for (tc in stepResult.toolCalls) {
                    tcJsonArr.put(
                        JSONObject()
                            .put("id", tc.id)
                            .put("type", "function")
                            .put(
                                "function",
                                JSONObject().put("name", tc.name).put("arguments", tc.argsJson.ifBlank { "{}" }),
                            ),
                    )
                }
                messages.put(
                    JSONObject()
                        .put("role", "assistant")
                        .put("content", stepResult.text.ifBlank { JSONObject.NULL })
                        .put("tool_calls", tcJsonArr),
                )

                for (tc in stepResult.toolCalls) {
                    toolsUsed.add(tc.name)
                    onPartialText?.invoke("Running ${tc.name}...")
                    val parsedArgs = OpenAiSseParser.parseArgsObject(tc.argsJson)
                    val out = try {
                        PluginRegistry.executeTool(context, prefs, tc.name, parsedArgs)
                    } catch (ex: Exception) {
                        if (ex is CancellationException) throw ex
                        "Tool error (${tc.name}): ${ex.message ?: "Failed"}"
                    }
                    AppPreviewTagParser.parse(out).preview?.let { p ->
                        previewTags.add(AppPreviewTagParser.formatTag(p.workspace, p.entryFile, p.title))
                    }
                    messages.put(
                        JSONObject()
                            .put("role", "tool")
                            .put("tool_call_id", tc.id)
                            .put("name", tc.name)
                            .put("content", out),
                    )
                }
                continue
            }

            // Fallback text [TOOL_CALL:name|{args}] handling for free/custom models without native tool_calls
            val inlineCalls = if (context != null && prefs != null) {
                UniversalToolCallParser.extractToolCalls(stepResult.text)
            } else {
                emptyList()
            }
            if (inlineCalls.isNotEmpty() && context != null && prefs != null) {
                messages.put(JSONObject().put("role", "assistant").put("content", stepResult.text))
                val resultsText = StringBuilder()
                for (ic in inlineCalls) {
                    toolsUsed.add(ic.toolName)
                    onPartialText?.invoke("Running ${ic.toolName}...")
                    val out = try {
                        PluginRegistry.executeTool(context, prefs, ic.toolName, ic.args)
                    } catch (ex: Exception) {
                        if (ex is CancellationException) throw ex
                        "Tool error (${ic.toolName}): ${ex.message ?: "Failed"}"
                    }
                    AppPreviewTagParser.parse(out).preview?.let { p ->
                        previewTags.add(AppPreviewTagParser.formatTag(p.workspace, p.entryFile, p.title))
                    }
                    resultsText.append("[Tool Result ${ic.toolName}]:\n").append(out).append("\n\n")
                }
                messages.put(
                    JSONObject()
                        .put("role", "user")
                        .put("content", "${resultsText.toString().trim()}\nNow write the clean final reply for the user (keep any [[APP_PREVIEW:...]] tag)."),
                )
                continue
            }

            var finalReply = UniversalToolCallParser.stripToolCalls(stepResult.text).trim()
            for (tag in previewTags) {
                if (tag !in finalReply) {
                    finalReply = if (finalReply.isBlank()) tag else "$finalReply\n\n$tag"
                }
            }
            if (finalReply.isEmpty()) {
                throw IllegalStateException("$providerLabel returned an empty response. Please try again.")
            }
            return GeminiTurnResult.FinalText(
                text = finalReply,
                toolsUsed = toolsUsed.distinct(),
                citations = emptyList(),
            )
        }

        val fallbackDone = buildString {
            append("Completed actions (${toolsUsed.distinct().joinToString(", ")}).")
            for (tag in previewTags) append("\n\n").append(tag)
        }
        return GeminiTurnResult.FinalText(
            text = fallbackDone,
            toolsUsed = toolsUsed.distinct(),
            citations = emptyList(),
        )
    }

    private data class OpenAiStepOutput(
        val text: String,
        val toolCalls: List<CompletedToolCall>,
    )

    private suspend fun singleOpenAiStreamStep(
        endpointUrl: String,
        modelName: String,
        apiKey: String?,
        includePrivateFlag: Boolean,
        providerLabel: String,
        extraHeaders: Map<String, String>,
        messages: JSONArray,
        toolsJson: JSONArray?,
        onPartialText: (suspend (String) -> Unit)?,
    ): OpenAiStepOutput = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("model", modelName)
            put("messages", messages)
            put("stream", true)
            if (toolsJson != null && toolsJson.length() > 0) {
                put("tools", toolsJson)
                put("tool_choice", "auto")
            }
            if (includePrivateFlag) {
                put("private", true)
            }
        }

        val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 35_000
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
            val tcIds = linkedMapOf<Int, String>()
            val tcNames = linkedMapOf<Int, StringBuilder>()
            val tcArgs = linkedMapOf<Int, StringBuilder>()

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    if (rawFallback.length < 131_072) {
                        rawFallback.append(line).append('\n')
                    }
                    val parsedDelta = OpenAiSseParser.parseDeltaLine(line)
                    if (parsedDelta.textDelta.isNotEmpty()) {
                        fullText.append(parsedDelta.textDelta)
                        val visiblePartial = UniversalToolCallParser.stripToolCalls(fullText.toString())
                        if (visiblePartial.isNotEmpty()) {
                            onPartialText?.invoke(visiblePartial)
                        }
                    }
                    for (chunk in parsedDelta.toolChunks) {
                        if (!chunk.id.isNullOrBlank()) {
                            tcIds[chunk.index] = chunk.id
                        }
                        if (!chunk.nameDelta.isNullOrEmpty()) {
                            tcNames.getOrPut(chunk.index) { StringBuilder() }.append(chunk.nameDelta)
                        }
                        if (!chunk.argsDelta.isNullOrEmpty()) {
                            tcArgs.getOrPut(chunk.index) { StringBuilder() }.append(chunk.argsDelta)
                        }
                    }
                }
            }

            if (fullText.isEmpty() && tcNames.isEmpty() && rawFallback.isNotEmpty()) {
                val parsedDirect = OpenAiSseParser.extractNonStreamingReply(rawFallback.toString())
                if (!parsedDirect.isNullOrBlank()) {
                    fullText.append(parsedDirect)
                    onPartialText?.invoke(parsedDirect)
                }
            }

            val completedCalls = tcNames.keys.sorted().mapNotNull { idx ->
                val name = tcNames[idx]?.toString()?.trim().orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                CompletedToolCall(
                    id = tcIds[idx] ?: "call_$idx",
                    name = name,
                    argsJson = tcArgs[idx]?.toString()?.trim().orEmpty().ifBlank { "{}" },
                )
            }

            OpenAiStepOutput(text = fullText.toString().trim(), toolCalls = completedCalls)
        } finally {
            conn.disconnect()
        }
    }
}

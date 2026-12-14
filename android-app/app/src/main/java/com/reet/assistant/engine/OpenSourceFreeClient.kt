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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

enum class FreeAgentRole {
    REET,
    FRIDAY,
    JARVIS,
}

enum class FreeOpenEngine(
    val displayLabel: String,
    val baseUrl: String,
    val endpointName: String,
    val payloadKind: GradioPayloadKind,
    val isPollinations: Boolean = false,
) {
    POLLINATIONS_FAST(
        displayLabel = "GPT-6 Luna Free",
        baseUrl = "https://text.pollinations.ai/openai",
        endpointName = "",
        payloadKind = GradioPayloadKind.GENERATE_SINGLE,
        isPollinations = true,
    ),
    DEEPSEEK_QWEN35_MAIN(
        displayLabel = "DeepSeek V4 Free",
        baseUrl = "https://edelweiss91-deepseek-v4-pro-qwen35-4b-heretic-gguf-demo.hf.space",
        endpointName = "respond",
        payloadKind = GradioPayloadKind.RESPOND_CHATBOT,
    ),
    DEEPSEEK_QWEN35_MIRROR(
        displayLabel = "DeepSeek V4 Mirror",
        baseUrl = "https://melokane-deepseek-v4-pro-qwen3-5-4b-heretic-gguf-demo.hf.space",
        endpointName = "respond",
        payloadKind = GradioPayloadKind.RESPOND_MULTIMODAL,
    ),
    LLAMA_3_2_3B(
        displayLabel = "Llama 3.2 3B Free",
        baseUrl = "https://huggingface-projects-llama-3-2-3b-instruct.hf.space",
        endpointName = "generate",
        payloadKind = GradioPayloadKind.GENERATE_SINGLE,
    ),
    GEMMA_4_E4B(
        displayLabel = "Gemma 4 Free",
        baseUrl = "https://huggingface-projects-gemma-4-e4b-it.hf.space",
        endpointName = "chat",
        payloadKind = GradioPayloadKind.GEMMA4_CHAT,
    ),
    GEMMA_2_2B(
        displayLabel = "Gemma 2 2B Free",
        baseUrl = "https://huggingface-projects-gemma-2-2b-it.hf.space",
        endpointName = "generate",
        payloadKind = GradioPayloadKind.GENERATE_SINGLE,
    ),
}

enum class GradioPayloadKind {
    RESPOND_CHATBOT,
    RESPOND_MULTIMODAL,
    GENERATE_SINGLE,
    GEMMA4_CHAT,
}

data class OpenSourceFreeResult(
    val text: String,
    val engineLabel: String,
)

internal object GradioSseParser {
    private val THINK_BLOCK_REGEX = Regex("""<think>[\s\S]*?(?:</think>|$)""", RegexOption.IGNORE_CASE)

    fun extractEventId(rawJson: String): String? {
        val obj = OpenAiSseParser.MiniJson.parse(rawJson.trim()) as? Map<*, *> ?: return null
        val id = obj["event_id"] as? String ?: return null
        return id.trim().takeIf { it.isNotEmpty() }
    }

    fun stripThinkTags(raw: String): String =
        THINK_BLOCK_REGEX.replace(raw, "").trim()

    fun extractTextFromDataJson(rawDataJson: String): String? {
        val trimmed = rawDataJson.trim()
        if (trimmed.isEmpty() || trimmed == "null") return null
        val parsed = OpenAiSseParser.MiniJson.parse(trimmed) ?: return null
        val rawText = extractFirstTextNode(parsed)?.let(::stripThinkTags) ?: return null
        return rawText.takeIf { it.isNotEmpty() }
    }

    fun extractErrorFromDataJson(rawDataJson: String): String? {
        val trimmed = rawDataJson.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed == "null") return "ZeroGPU worker busy"
        val parsed = OpenAiSseParser.MiniJson.parse(trimmed)
        if (parsed is Map<*, *>) {
            val err = (parsed["error"] as? String)
                ?: (parsed["detail"] as? String)
                ?: (parsed["message"] as? String)
            if (!err.isNullOrBlank()) return err.trim()
        }
        val text = extractFirstTextNode(parsed)
        if (!text.isNullOrBlank()) return text
        return trimmed.take(180)
    }

    private fun extractFirstTextNode(node: Any?): String? {
        when (node) {
            is String -> return node.trim().takeIf { it.isNotEmpty() }
            is Map<*, *> -> {
                val role = node["role"] as? String
                if (role != null && role.equals("user", ignoreCase = true)) {
                    return null
                }
                val content = (node["content"] as? String)
                    ?: (node["text"] as? String)
                    ?: (node["response"] as? String)
                if (!content.isNullOrBlank()) return content.trim()
                return null
            }
            is List<*> -> {
                val hasMessageRoles = node.any { it is Map<*, *> && it["role"] != null }
                val iterable = if (hasMessageRoles) node.asReversed() else node
                for (item in iterable) {
                    val found = extractFirstTextNode(item)
                    if (!found.isNullOrBlank()) return found
                }
                return null
            }
            else -> return null
        }
    }

    fun buildCombinedPrompt(
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
    ): String {
        val sb = StringBuilder()
        if (systemPrompt.isNotBlank()) {
            sb.append("System Instructions:\n")
                .append(systemPrompt.trim())
                .append("\n\n")
        }
        if (memoryContext.isNotBlank()) {
            sb.append("Relevant Memory:\n")
                .append(memoryContext.trim().take(1200))
                .append("\n\n")
        }
        val recentHistory = history.filter { it.content.isNotBlank() }.takeLast(4)
        if (recentHistory.isNotEmpty()) {
            sb.append("Recent Chat:\n")
            for (msg in recentHistory) {
                val speaker = if (msg.role == "assistant") "Assistant" else "User"
                sb.append(speaker)
                    .append(": ")
                    .append(msg.content.trim().take(420))
                    .append('\n')
            }
            sb.append('\n')
        }
        sb.append("User: ").append(userMessage.trim()).append("\nAssistant:")
        return sb.toString()
    }

    fun buildTurnWithContext(
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
    ): String {
        val parts = mutableListOf<String>()
        if (memoryContext.isNotBlank()) {
            parts.add("[Context]\n${memoryContext.trim().take(1000)}")
        }
        val recentHistory = history.filter { it.content.isNotBlank() }.takeLast(4)
        if (recentHistory.isNotEmpty()) {
            val hist = recentHistory.joinToString("\n") { msg ->
                val who = if (msg.role == "assistant") "Assistant" else "User"
                "$who: ${msg.content.trim().take(360)}"
            }
            parts.add("[Recent Chat]\n$hist")
        }
        parts.add(userMessage.trim())
        return parts.joinToString("\n\n")
    }

    fun buildPayloadJson(
        engine: FreeOpenEngine,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
    ): String {
        val cleanSystem = systemPrompt.trim().ifBlank {
            "You are a helpful AI assistant."
        }
        val dataArray = JSONArray()
        when (engine.payloadKind) {
            GradioPayloadKind.RESPOND_CHATBOT -> {
                val promptWithContext = buildTurnWithContext(history, memoryContext, userMessage)
                dataArray.put(promptWithContext)
                dataArray.put(cleanSystem)
                dataArray.put(768)
                dataArray.put(0.7)
                dataArray.put(0.95)
                dataArray.put(40)
                dataArray.put(1.05)
                dataArray.put(false)
            }
            GradioPayloadKind.RESPOND_MULTIMODAL -> {
                val promptWithContext = buildTurnWithContext(history, memoryContext, userMessage)
                dataArray.put(
                    org.json.JSONObject()
                        .put("text", promptWithContext)
                        .put("files", JSONArray())
                )
                dataArray.put(cleanSystem)
                dataArray.put(768)
                dataArray.put(0.7)
                dataArray.put(0.95)
                dataArray.put(40)
                dataArray.put(1.05)
                dataArray.put(false)
            }
            GradioPayloadKind.GENERATE_SINGLE -> {
                val combined = buildCombinedPrompt(cleanSystem, history, memoryContext, userMessage)
                dataArray.put(combined)
                dataArray.put(768)
                dataArray.put(0.65)
                dataArray.put(0.9)
                dataArray.put(50)
                dataArray.put(1.15)
            }
            GradioPayloadKind.GEMMA4_CHAT -> {
                val promptWithContext = buildTurnWithContext(history, memoryContext, userMessage)
                dataArray.put(promptWithContext)
                dataArray.put(org.json.JSONObject.NULL)
                dataArray.put(org.json.JSONObject.NULL)
                dataArray.put(false)
                dataArray.put(768)
                dataArray.put(280)
                dataArray.put(cleanSystem)
                dataArray.put(0.7)
                dataArray.put(0.95)
                dataArray.put(64)
                dataArray.put(1.0)
            }
        }
        return org.json.JSONObject().put("data", dataArray).toString()
    }
}

object OpenSourceFreeClient {
    private const val ENGINE_COOLDOWN_MS = 180_000L
    private const val GRADIO_CALL_TIMEOUT_MS = 20_000L
    private val engineBlockedUntilMs = ConcurrentHashMap<FreeOpenEngine, Long>()

    fun cascadeOrderForRole(role: FreeAgentRole, pollinationsCoolingDown: Boolean = false): List<FreeOpenEngine> {
        val base = when (role) {
            FreeAgentRole.JARVIS -> listOf(
                FreeOpenEngine.DEEPSEEK_QWEN35_MAIN,
                FreeOpenEngine.DEEPSEEK_QWEN35_MIRROR,
                FreeOpenEngine.LLAMA_3_2_3B,
                FreeOpenEngine.POLLINATIONS_FAST,
                FreeOpenEngine.GEMMA_4_E4B,
                FreeOpenEngine.GEMMA_2_2B,
            )
            FreeAgentRole.FRIDAY -> listOf(
                FreeOpenEngine.LLAMA_3_2_3B,
                FreeOpenEngine.GEMMA_2_2B,
                FreeOpenEngine.DEEPSEEK_QWEN35_MAIN,
                FreeOpenEngine.POLLINATIONS_FAST,
                FreeOpenEngine.DEEPSEEK_QWEN35_MIRROR,
                FreeOpenEngine.GEMMA_4_E4B,
            )
            FreeAgentRole.REET -> listOf(
                FreeOpenEngine.POLLINATIONS_FAST,
                FreeOpenEngine.GEMMA_4_E4B,
                FreeOpenEngine.DEEPSEEK_QWEN35_MAIN,
                FreeOpenEngine.LLAMA_3_2_3B,
                FreeOpenEngine.DEEPSEEK_QWEN35_MIRROR,
                FreeOpenEngine.GEMMA_2_2B,
            )
        }
        return if (pollinationsCoolingDown) {
            base.filterNot { it.isPollinations }
        } else {
            base
        }
    }

    suspend fun generateForRole(
        role: FreeAgentRole,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        context: Context? = null,
        prefs: AppPreferences? = null,
        activeTools: List<PluginToolSpec> = emptyList(),
        onPartialText: (suspend (String) -> Unit)? = null,
    ): OpenSourceFreeResult {
        val toolInstruction = if (context != null && prefs != null && activeTools.isNotEmpty()) {
            PluginRegistry.buildTextToolInstruction(activeTools)
        } else {
            ""
        }
        val effectiveSystem = if (toolInstruction.isNotBlank()) "$systemPrompt\n$toolInstruction" else systemPrompt
        var mutableHistory = history
        var mutableUserMsg = userMessage
        val previewTags = mutableSetOf<String>()
        var lastEngineLabel = ""

        for (step in 0 until 4) {
            val singleRes = generateSingleTurnInternal(
                role = role,
                systemPrompt = effectiveSystem,
                history = mutableHistory,
                memoryContext = if (step == 0) memoryContext else "",
                userMessage = mutableUserMsg,
                onPartialText = onPartialText,
            )
            lastEngineLabel = singleRes.engineLabel

            val parsedCalls = if (context != null && prefs != null && activeTools.isNotEmpty()) {
                UniversalToolCallParser.extractToolCalls(singleRes.text)
            } else {
                emptyList()
            }
            if (parsedCalls.isEmpty() || context == null || prefs == null) {
                var cleaned = UniversalToolCallParser.stripToolCalls(singleRes.text).trim()
                for (tag in previewTags) {
                    if (tag !in cleaned) cleaned = if (cleaned.isBlank()) tag else "$cleaned\n\n$tag"
                }
                return OpenSourceFreeResult(cleaned.ifBlank { singleRes.text }, lastEngineLabel)
            }

            val toolOutputs = StringBuilder()
            for (call in parsedCalls) {
                onPartialText?.invoke("Running ${call.toolName}...")
                val res = try {
                    PluginRegistry.executeTool(context, prefs, call.toolName, call.args)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    "Tool error (${call.toolName}): ${e.message ?: "Failed"}"
                }
                AppPreviewTagParser.parse(res).preview?.let { p ->
                    previewTags.add(AppPreviewTagParser.formatTag(p.workspace, p.entryFile, p.title))
                }
                toolOutputs.append("[Tool ${call.toolName} result]:\n").append(res).append("\n\n")
            }
            mutableHistory = mutableHistory +
                ChatMessage(id = -1L, sessionId = -1L, role = "user", content = mutableUserMsg) +
                ChatMessage(id = -2L, sessionId = -1L, role = "assistant", content = singleRes.text)
            mutableUserMsg = "${toolOutputs.toString().trim()}\nNow write the clean final reply for the user (keep any [[APP_PREVIEW:...]] tag)."
        }

        val fallback = buildString {
            append("Completed requested actions.")
            for (tag in previewTags) append("\n\n").append(tag)
        }
        return OpenSourceFreeResult(fallback, lastEngineLabel.ifBlank { "Free Open AI" })
    }

    private suspend fun generateSingleTurnInternal(
        role: FreeAgentRole,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): OpenSourceFreeResult {
        val errors = mutableListOf<String>()
        val now = System.currentTimeMillis()
        val engines = cascadeOrderForRole(role, PollinationsFreeClient.isPollinationsCoolingDown())
            .filter { eng -> eng.isPollinations || (engineBlockedUntilMs[eng] ?: 0L) <= now }

        for (engine in engines) {
            coroutineContext.ensureActive()
            try {
                if (engine.isPollinations) {
                    val res = PollinationsFreeClient.generateStreamingChat(
                        systemPrompt = systemPrompt,
                        history = history,
                        memoryContext = memoryContext,
                        userMessage = userMessage,
                        onPartialText = onPartialText,
                    )
                    return OpenSourceFreeResult(res.text, engine.displayLabel)
                } else {
                    val text = callGradioEngine(
                        engine = engine,
                        systemPrompt = systemPrompt,
                        history = history,
                        memoryContext = memoryContext,
                        userMessage = userMessage,
                        onPartialText = onPartialText,
                    )
                    engineBlockedUntilMs.remove(engine)
                    return OpenSourceFreeResult(text, engine.displayLabel)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                if (!engine.isPollinations) {
                    engineBlockedUntilMs[engine] = System.currentTimeMillis() + ENGINE_COOLDOWN_MS
                }
                errors.add("${engine.displayLabel}: ${e.message ?: "failed"}")
            }
        }

        // Last rescue: serialize safely through Pollinations cooldown wait so All/Discuss never drops a reply.
        try {
            val res = PollinationsFreeClient.generateStreamingChatWaitingCooldown(
                systemPrompt = systemPrompt,
                history = history,
                memoryContext = memoryContext,
                userMessage = userMessage,
                maxWaitMs = 49_000L,
                onPartialText = onPartialText,
            )
            return OpenSourceFreeResult(res.text, FreeOpenEngine.POLLINATIONS_FAST.displayLabel)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            errors.add("GPT-6 Luna Free: ${e.message ?: "failed"}")
        }

        throw IllegalStateException(
            "Free Open-Source AI engines temporarily busy. Please retry in a few seconds. (${errors.take(2).joinToString(" | ")})"
        )
    }

    private suspend fun callGradioEngine(
        engine: FreeOpenEngine,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): String = withTimeout(GRADIO_CALL_TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
            val base = engine.baseUrl.trimEnd('/')
            val postUrl = "$base/gradio_api/call/${engine.endpointName}"
            val payloadJson = GradioSseParser.buildPayloadJson(
                engine = engine,
                systemPrompt = systemPrompt,
                history = history,
                memoryContext = memoryContext,
                userMessage = userMessage,
            )

            val postConn = (URL(postUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 7_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Reet-AI-Android/1.0")
            }

            val eventId = try {
                postConn.outputStream.use { out ->
                    out.write(payloadJson.toByteArray(Charsets.UTF_8))
                }
                val code = postConn.responseCode
                val body = (if (code in 200..299) postConn.inputStream else postConn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code ${body.take(120)}".trim())
                }
                GradioSseParser.extractEventId(body)
                    ?: throw IllegalStateException("No event_id from ${engine.displayLabel}")
            } finally {
                postConn.disconnect()
            }

            val sseUrl = "$base/gradio_api/call/${engine.endpointName}/$eventId"
            val sseConn = (URL(sseUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7_000
                readTimeout = 18_000
                setRequestProperty("Accept", "text/event-stream")
                setRequestProperty("User-Agent", "Reet-AI-Android/1.0")
            }

            try {
                val code = sseConn.responseCode
                if (code !in 200..299) {
                    val errBody = sseConn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    throw IllegalStateException("SSE HTTP $code ${errBody.take(120)}".trim())
                }

                var currentEvent = ""
                var latestText = ""
                BufferedReader(InputStreamReader(sseConn.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        when {
                            trimmed.startsWith("event:") -> {
                                currentEvent = trimmed.removePrefix("event:").trim().lowercase()
                            }
                            trimmed.startsWith("data:") -> {
                                val dataPayload = trimmed.removePrefix("data:").trim()
                                when (currentEvent) {
                                    "error" -> {
                                        val errMsg = GradioSseParser.extractErrorFromDataJson(dataPayload)
                                            ?: "Gradio stream error"
                                        throw IllegalStateException(errMsg)
                                    }
                                    "generating" -> {
                                        val partial = GradioSseParser.extractTextFromDataJson(dataPayload)
                                        if (!partial.isNullOrBlank()) {
                                            latestText = partial
                                            onPartialText?.invoke(
                                                UniversalToolCallParser.stripToolCalls(partial).ifBlank { partial }
                                            )
                                        }
                                    }
                                    "complete" -> {
                                        val completed = GradioSseParser.extractTextFromDataJson(dataPayload)
                                        if (!completed.isNullOrBlank()) {
                                            latestText = completed
                                        }
                                        break
                                    }
                                }
                            }
                        }
                    }
                }

                val clean = latestText.trim()
                if (clean.isEmpty()) {
                    throw IllegalStateException("${engine.displayLabel} returned empty output")
                }
                clean
            } finally {
                sseConn.disconnect()
            }
        }
    }
}

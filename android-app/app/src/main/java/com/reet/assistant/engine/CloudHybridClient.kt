package com.reet.assistant.engine

import android.content.Context
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.AttachedImage
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.plugins.AppPreviewTagParser
import com.reet.assistant.plugins.PendingPluginAction
import com.reet.assistant.plugins.PluginRegistry
import com.reet.assistant.plugins.PluginToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class WebCitation(
    val title: String,
    val url: String,
)

sealed class GeminiTurnResult {
    data class FinalText(
        val text: String,
        val toolsUsed: List<String> = emptyList(),
        val citations: List<WebCitation> = emptyList(),
    ) : GeminiTurnResult()

    data class NeedsConfirmation(
        val pendingAction: PendingPluginAction,
        val savedContents: JSONArray,
        val toolsUsedSoFar: List<String>,
    ) : GeminiTurnResult()
}

internal data class ParsedSseChunk(
    val textDelta: String = "",
    val functionCall: JSONObject? = null,
    val rawParts: List<JSONObject> = emptyList(),
    val citations: List<WebCitation> = emptyList(),
)

internal object GeminiSseParser {
    fun parseChunkJson(rawJson: String): ParsedSseChunk {
        val root = JSONObject(rawJson)
        val candidates = root.optJSONArray("candidates") ?: return ParsedSseChunk()
        if (candidates.length() == 0) return ParsedSseChunk()
        val firstCandidate = candidates.optJSONObject(0) ?: return ParsedSseChunk()

        val citations = extractCitations(firstCandidate)
        val contentObj = firstCandidate.optJSONObject("content") ?: return ParsedSseChunk(citations = citations)
        val parts = contentObj.optJSONArray("parts") ?: return ParsedSseChunk(citations = citations)

        val deltaBuilder = StringBuilder()
        var functionCallObj: JSONObject? = null
        val rawParts = mutableListOf<JSONObject>()

        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            rawParts.add(part)
            if (part.has("functionCall") && functionCallObj == null) {
                functionCallObj = part.optJSONObject("functionCall")
            } else if (part.has("text") && !part.optBoolean("thought", false)) {
                deltaBuilder.append(part.optString("text", ""))
            }
        }

        return ParsedSseChunk(
            textDelta = deltaBuilder.toString(),
            functionCall = functionCallObj,
            rawParts = rawParts,
            citations = citations,
        )
    }

    fun extractCitations(candidateObj: JSONObject): List<WebCitation> {
        val grounding = candidateObj.optJSONObject("groundingMetadata") ?: return emptyList()
        val chunks = grounding.optJSONArray("groundingChunks") ?: return emptyList()
        val out = mutableListOf<WebCitation>()
        for (i in 0 until chunks.length()) {
            val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
            val uri = web.optString("uri", "").trim()
            val title = web.optString("title", "Source").trim()
            if (uri.startsWith("http")) {
                out.add(WebCitation(title = title.ifBlank { uri }, url = uri))
            }
        }
        return out.take(4)
    }
}

object GeminiModelCatalog {
    val CURATED_FALLBACKS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash",
        "gemini-3.5-pro",
        "gemini-2.5-flash-lite",
        "gemini-2.5-pro",
    )

    private val NON_CHAT_TOKENS = listOf(
        "embedding",
        "imagen",
        "veo",
        "tts",
        "aqa",
        "bisect",
        "robotics",
        "native-audio",
        "computer-use",
        "deep-research",
    )

    private val PRIORITY_PREFIXES = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash",
        "gemini-3.5-pro",
        "gemini-3.5",
        "gemini-3-flash",
        "gemini-3-pro",
        "gemini-3",
        "gemini-2.5-flash-lite",
        "gemini-2.5-pro",
        "gemini-2.5",
    )

    private val MODEL_NAME_REGEX = Regex(""""name"\s*:\s*"models/([^"]+)"""")
    private val METHODS_BLOCK_REGEX = Regex(""""supportedGenerationMethods"\s*:\s*\[([^\]]*)]""")

    fun normalizeId(modelId: String): String = modelId.trim().removePrefix("models/")

    fun isGeminiChatModel(modelId: String): Boolean {
        val clean = normalizeId(modelId).lowercase()
        if (clean.isEmpty()) return false
        if (!clean.contains("gemini") && !clean.contains("gemma")) return false
        if (clean in AppPreferences.RETIRED_GEMINI_MODELS) return false
        return NON_CHAT_TOKENS.none { clean.contains(it) }
    }

    fun rankGeminiModels(rawIds: List<String>): List<String> =
        rawIds.map { normalizeId(it) }
            .distinct()
            .filter { isGeminiChatModel(it) }
            .sortedWith(
                compareBy<String> { id ->
                    val lower = id.lowercase()
                    val idx = PRIORITY_PREFIXES.indexOfFirst { lower.startsWith(it) || lower.contains(it) }
                    if (idx >= 0) idx else PRIORITY_PREFIXES.size
                }.thenBy { it }
            )

    fun extractSupportedGenerateContentModels(rawJson: String): List<String> {
        val matches = MODEL_NAME_REGEX.findAll(rawJson).toList()
        if (matches.isEmpty()) return emptyList()
        val collected = mutableListOf<String>()
        for (i in matches.indices) {
            val start = matches[i].range.first
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else rawJson.length
            val slice = rawJson.substring(start, end)
            val methodsMatch = METHODS_BLOCK_REGEX.find(slice)
            val supportsGenerate = methodsMatch == null || methodsMatch.groupValues[1].contains("generateContent")
            if (supportsGenerate) {
                collected.add(matches[i].groupValues[1])
            }
        }
        return rankGeminiModels(collected)
    }

    fun pickFallbackGeminiModel(
        discoveredIds: List<String>,
        triedModels: Set<String>,
    ): String? {
        val normalizedTried = triedModels.map { normalizeId(it).lowercase() }.toSet()
        val combined = (rankGeminiModels(discoveredIds) + CURATED_FALLBACKS).distinct()
        return combined.firstOrNull { normalizeId(it).lowercase() !in normalizedTried }
    }

    fun isModelUnavailableError(message: String?): Boolean {
        val lower = message.orEmpty().lowercase()
        if (lower.isEmpty()) return false
        return "(404)" in lower ||
            "no longer available" in lower ||
            "is not found for api version" in lower ||
            "not supported for generatecontent" in lower ||
            "does not exist" in lower
    }
}

object CloudHybridClient {
    suspend fun fetchAvailableGeminiModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@withContext emptyList()
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models?key=$cleanKey"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
        }
        try {
            if (conn.responseCode !in 200..299) return@withContext emptyList()
            val body = conn.inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            GeminiModelCatalog.extractSupportedGenerateContentModels(body)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    suspend fun generateWithPlugins(
        context: Context,
        prefs: AppPreferences,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
        attachedImage: AttachedImage?,
        activeTools: List<PluginToolSpec>,
        enableWebSearch: Boolean,
        onModelAutoSwitched: ((String) -> Unit)? = null,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult {
        val contents = JSONArray()
        for (msg in history.takeLast(8)) {
            if (msg.content.isBlank()) continue
            val geminiRole = if (msg.role == "assistant") "model" else "user"
            contents.put(
                JSONObject().apply {
                    put("role", geminiRole)
                    put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
                }
            )
        }

        val finalPrompt = if (memoryContext.isNotBlank()) {
            "$memoryContext\n$userMessage"
        } else {
            userMessage
        }

        val userParts = JSONArray().apply {
            if (attachedImage != null) {
                put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().apply {
                            put("mimeType", attachedImage.mimeType)
                            put("data", attachedImage.base64Data)
                        }
                    )
                )
            }
            put(JSONObject().put("text", finalPrompt))
        }

        contents.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", userParts)
            }
        )

        return runToolLoop(
            context = context,
            prefs = prefs,
            apiKey = apiKey,
            modelName = AppPreferences.normalizeGeminiModelId(modelName),
            systemPrompt = systemPrompt,
            contents = contents,
            activeTools = activeTools,
            enableWebSearch = enableWebSearch,
            toolsUsed = mutableListOf(),
            onModelAutoSwitched = onModelAutoSwitched,
            onPartialText = onPartialText,
        )
    }

    suspend fun resumeAfterConfirmation(
        context: Context,
        prefs: AppPreferences,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        savedContents: JSONArray,
        pendingAction: PendingPluginAction,
        approved: Boolean,
        activeTools: List<PluginToolSpec>,
        enableWebSearch: Boolean,
        toolsUsedSoFar: List<String>,
        onModelAutoSwitched: ((String) -> Unit)? = null,
        onPartialText: (suspend (String) -> Unit)? = null,
    ): GeminiTurnResult {
        val toolsUsed = toolsUsedSoFar.toMutableList()
        val outcome = if (approved) {
            toolsUsed.add(pendingAction.toolName)
            try {
                PluginRegistry.executeTool(
                    context = context,
                    prefs = prefs,
                    toolName = pendingAction.toolName,
                    args = pendingAction.argsMap,
                )
            } catch (e: Exception) {
                "Error executing ${pendingAction.toolName}: ${e.message ?: "Unknown error"}"
            }
        } else {
            "User cancelled ${pendingAction.toolName}. Do not run it."
        }

        savedContents.put(
            JSONObject().apply {
                put("role", "function")
                put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject().apply {
                                put("name", pendingAction.toolName)
                                put("response", JSONObject().put("result", outcome))
                            }
                        )
                    )
                )
            }
        )

        return runToolLoop(
            context = context,
            prefs = prefs,
            apiKey = apiKey,
            modelName = AppPreferences.normalizeGeminiModelId(modelName),
            systemPrompt = systemPrompt,
            contents = savedContents,
            activeTools = activeTools,
            enableWebSearch = enableWebSearch,
            toolsUsed = toolsUsed,
            onModelAutoSwitched = onModelAutoSwitched,
            onPartialText = onPartialText,
        )
    }

    suspend fun generateSmartTitle(
        apiKey: String,
        userMessage: String,
        assistantReply: String,
        modelName: String = AppPreferences.DEFAULT_GEMINI_MODEL,
    ): String? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return null
        return try {
            val contents = JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put(
                                "text",
                                "Write a short 2 to 5 word title summarizing this chat. Reply with ONLY the title and no quotes or trailing punctuation.\nUser: ${
                                    userMessage.take(220)
                                }\nAssistant: ${assistantReply.take(220)}"
                            )
                        )
                    )
                }
            )
            val initialModel = AppPreferences.normalizeGeminiModelId(modelName)
            val responseJson = try {
                callGeminiApi(
                    apiKey = cleanKey,
                    modelName = initialModel,
                    systemPrompt = "You generate crisp 2-5 word chat titles.",
                    contents = contents,
                    toolsJson = null,
                    timeoutMs = 15_000,
                )
            } catch (e: IllegalStateException) {
                if (!GeminiModelCatalog.isModelUnavailableError(e.message)) throw e
                val fallback = GeminiModelCatalog.pickFallbackGeminiModel(
                    discoveredIds = fetchAvailableGeminiModels(cleanKey),
                    triedModels = setOf(initialModel),
                ) ?: throw e
                callGeminiApi(
                    apiKey = cleanKey,
                    modelName = fallback,
                    systemPrompt = "You generate crisp 2-5 word chat titles.",
                    contents = contents,
                    toolsJson = null,
                    timeoutMs = 15_000,
                )
            }
            val parsed = GeminiSseParser.parseChunkJson(responseJson.toString())
            val title = parsed.textDelta
                .lineSequence()
                .firstOrNull()
                .orEmpty()
                .trim()
                .trim('"', '\'', '.', ':', '-', '*')
                .take(44)
            title.ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun runToolLoop(
        context: Context,
        prefs: AppPreferences,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        contents: JSONArray,
        activeTools: List<PluginToolSpec>,
        enableWebSearch: Boolean,
        toolsUsed: MutableList<String>,
        onModelAutoSwitched: ((String) -> Unit)? = null,
        onPartialText: (suspend (String) -> Unit)?,
    ): GeminiTurnResult {
        val toolsCombined = buildToolsPayload(activeTools, enableWebSearch)
        val toolsFunctionsOnly = buildToolsPayload(activeTools, includeSearch = false)
        val collectedCitations = linkedMapOf<String, WebCitation>()
        val collectedPreviewTags = linkedSetOf<String>()
        var currentModel = GeminiModelCatalog.normalizeId(modelName).ifBlank { AppPreferences.DEFAULT_GEMINI_MODEL }

        repeat(5) {
            val (usedModel, stepResult) = streamWithModelFallback(
                apiKey = apiKey,
                initialModel = currentModel,
                systemPrompt = systemPrompt,
                contents = contents,
                toolsCombined = toolsCombined,
                toolsFunctionsOnly = toolsFunctionsOnly,
                allowToolOnlyRetry = enableWebSearch && activeTools.isNotEmpty(),
                onModelAutoSwitched = onModelAutoSwitched,
                onPartialText = onPartialText,
            )
            currentModel = usedModel

            stepResult.citations.forEach { collectedCitations[it.url] = it }

            val functionCallObj = stepResult.functionCall
            if (functionCallObj == null) {
                var finalReply = stepResult.fullText.trim()
                for (tag in collectedPreviewTags) {
                    if (tag !in finalReply) {
                        finalReply = if (finalReply.isBlank()) tag else "$finalReply\n\n$tag"
                    }
                }
                if (finalReply.isEmpty()) {
                    throw IllegalStateException("Gemini returned an empty reply.")
                }
                return GeminiTurnResult.FinalText(
                    text = finalReply,
                    toolsUsed = toolsUsed.toList(),
                    citations = collectedCitations.values.toList(),
                )
            }

            val toolName = functionCallObj.optString("name")
            val argsJson = functionCallObj.optJSONObject("args") ?: JSONObject()
            val argsMap = mutableMapOf<String, String>()
            val keys = argsJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                argsMap[key] = argsJson.opt(key)?.toString().orEmpty()
            }

            val modelContentObj = JSONObject().apply {
                put("role", "model")
                val partsArray = JSONArray()
                for (p in stepResult.rawParts) {
                    partsArray.put(p)
                }
                put("parts", partsArray)
            }
            contents.put(modelContentObj)

            val spec = PluginRegistry.findSpec(toolName)
            if (spec?.requiresConfirmation == true) {
                val summary = PluginRegistry.buildActionSummary(toolName, argsMap)
                return GeminiTurnResult.NeedsConfirmation(
                    pendingAction = PendingPluginAction(toolName, summary, argsMap),
                    savedContents = contents,
                    toolsUsedSoFar = toolsUsed.toList(),
                )
            }

            toolsUsed.add(toolName)
            val toolOutput = try {
                PluginRegistry.executeTool(context, prefs, toolName, argsMap)
            } catch (e: Exception) {
                "Error executing $toolName: ${e.message ?: "Unknown error"}"
            }
            AppPreviewTagParser.parse(toolOutput).preview?.let { p ->
                collectedPreviewTags.add(AppPreviewTagParser.formatTag(p.workspace, p.entryFile, p.title))
            }

            contents.put(
                JSONObject().apply {
                    put("role", "function")
                    put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put(
                                "functionResponse",
                                JSONObject().apply {
                                    put("name", toolName)
                                    functionCallObj.optString("id").takeIf { it.isNotEmpty() }?.let { put("id", it) }
                                    put("response", JSONObject().put("result", toolOutput))
                                }
                            )
                        )
                    )
                }
            )
        }

        return GeminiTurnResult.FinalText(
            text = "Completed plugin actions (${toolsUsed.joinToString()}).",
            toolsUsed = toolsUsed.toList(),
            citations = collectedCitations.values.toList(),
        )
    }

    private suspend fun streamWithModelFallback(
        apiKey: String,
        initialModel: String,
        systemPrompt: String,
        contents: JSONArray,
        toolsCombined: JSONArray?,
        toolsFunctionsOnly: JSONArray?,
        allowToolOnlyRetry: Boolean,
        onModelAutoSwitched: ((String) -> Unit)?,
        onPartialText: (suspend (String) -> Unit)?,
    ): Pair<String, StreamedStepResult> {
        var activeModel = GeminiModelCatalog.normalizeId(initialModel).ifBlank { AppPreferences.DEFAULT_GEMINI_MODEL }
        val tried = linkedSetOf(activeModel)
        var discoveredCache: List<String>? = null
        var lastError: IllegalStateException? = null

        repeat(4) {
            try {
                val res = try {
                    streamGeminiTurn(
                        apiKey = apiKey,
                        modelName = activeModel,
                        systemPrompt = systemPrompt,
                        contents = contents,
                        toolsJson = toolsCombined,
                        onPartialText = onPartialText,
                    )
                } catch (e: IllegalStateException) {
                    if (allowToolOnlyRetry && e.message?.contains("(400)") == true) {
                        streamGeminiTurn(
                            apiKey = apiKey,
                            modelName = activeModel,
                            systemPrompt = systemPrompt,
                            contents = contents,
                            toolsJson = toolsFunctionsOnly,
                            onPartialText = onPartialText,
                        )
                    } else {
                        throw e
                    }
                }
                return activeModel to res
            } catch (e: IllegalStateException) {
                if (!GeminiModelCatalog.isModelUnavailableError(e.message)) {
                    throw e
                }
                lastError = e
                val discovered = discoveredCache ?: fetchAvailableGeminiModels(apiKey).also { discoveredCache = it }
                val fallback = GeminiModelCatalog.pickFallbackGeminiModel(discovered, tried) ?: throw e
                tried.add(fallback)
                activeModel = fallback
                onModelAutoSwitched?.invoke(fallback)
            }
        }
        throw lastError ?: IllegalStateException("No working Gemini model found for this API key.")
    }

    private data class StreamedStepResult(
        val fullText: String,
        val functionCall: JSONObject?,
        val rawParts: List<JSONObject>,
        val citations: List<WebCitation>,
    )

    private suspend fun streamGeminiTurn(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        contents: JSONArray,
        toolsJson: JSONArray?,
        onPartialText: (suspend (String) -> Unit)?,
    ): StreamedStepResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "Add a Gemini API key to activate Reet." }

        val cleanModel = GeminiModelCatalog.normalizeId(modelName).ifBlank { AppPreferences.DEFAULT_GEMINI_MODEL }
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:streamGenerateContent?alt=sse&key=$cleanKey"

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", contents)
            if (toolsJson != null) {
                put("tools", toolsJson)
            }
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "text/event-stream")
        }

        val textBuilder = StringBuilder()
        var functionCallObj: JSONObject? = null
        val rawParts = mutableListOf<JSONObject>()
        val citations = linkedMapOf<String, WebCitation>()

        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                throw IllegalStateException("Cloud API error ($code): ${errBody.take(260)}")
            }

            suspend fun flushSseBuffer(chunkStr: String) {
                val trimmed = chunkStr.trim()
                if (trimmed.isEmpty() || trimmed == "[DONE]") return
                val parsed = GeminiSseParser.parseChunkJson(trimmed)
                parsed.citations.forEach { citations[it.url] = it }
                rawParts.addAll(parsed.rawParts)
                if (functionCallObj == null && parsed.functionCall != null) {
                    functionCallObj = parsed.functionCall
                }
                if (parsed.textDelta.isNotEmpty()) {
                    textBuilder.append(parsed.textDelta)
                    onPartialText?.invoke(textBuilder.toString())
                }
            }

            conn.inputStream.bufferedReader().use { reader ->
                val dataBuffer = StringBuilder()
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) {
                        if (dataBuffer.isNotEmpty()) {
                            flushSseBuffer(dataBuffer.toString())
                            dataBuffer.clear()
                        }
                    } else if (line.startsWith("data:")) {
                        if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                        dataBuffer.append(line.removePrefix("data:").trim())
                    }
                }
                if (dataBuffer.isNotEmpty()) {
                    flushSseBuffer(dataBuffer.toString())
                }
            }

            StreamedStepResult(
                fullText = textBuilder.toString(),
                functionCall = functionCallObj,
                rawParts = rawParts,
                citations = citations.values.toList(),
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun buildToolsPayload(
        activeTools: List<PluginToolSpec>,
        includeSearch: Boolean,
    ): JSONArray? {
        if (activeTools.isEmpty() && !includeSearch) return null
        val toolsArray = JSONArray()
        if (includeSearch) {
            toolsArray.put(JSONObject().put("googleSearch", JSONObject()))
        }
        if (activeTools.isNotEmpty()) {
            val declarations = JSONArray()
            for (spec in activeTools) {
                val decl = JSONObject().apply {
                    put("name", spec.name)
                    put("description", spec.description)
                    if (spec.params.isNotEmpty()) {
                        val props = JSONObject()
                        val req = JSONArray()
                        for (param in spec.params) {
                            props.put(
                                param.name,
                                JSONObject().apply {
                                    put("type", param.type)
                                    put("description", param.description)
                                }
                            )
                            if (param.required) req.put(param.name)
                        }
                        put(
                            "parameters",
                            JSONObject().apply {
                                put("type", "OBJECT")
                                put("properties", props)
                                if (req.length() > 0) put("required", req)
                            }
                        )
                    }
                }
                declarations.put(decl)
            }
            toolsArray.put(JSONObject().put("functionDeclarations", declarations))
        }
        return toolsArray
    }

    private suspend fun callGeminiApi(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        contents: JSONArray,
        toolsJson: JSONArray?,
        timeoutMs: Int = 45_000,
    ): JSONObject = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "Add a Gemini API key to activate Reet." }

        val cleanModel = GeminiModelCatalog.normalizeId(modelName).ifBlank { AppPreferences.DEFAULT_GEMINI_MODEL }
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$cleanKey"

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", contents)
            if (toolsJson != null) {
                put("tools", toolsJson)
            }
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Cloud API error ($code): ${body.take(260)}")
            }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }
}

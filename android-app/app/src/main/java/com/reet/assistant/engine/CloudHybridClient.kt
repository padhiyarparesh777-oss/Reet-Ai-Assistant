package com.reet.assistant.engine

import android.content.Context
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.AttachedImage
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.plugins.PendingPluginAction
import com.reet.assistant.plugins.PluginRegistry
import com.reet.assistant.plugins.PluginToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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

object CloudHybridClient {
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
            modelName = modelName,
            systemPrompt = systemPrompt,
            contents = contents,
            activeTools = activeTools,
            enableWebSearch = enableWebSearch,
            toolsUsed = mutableListOf(),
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
            modelName = modelName,
            systemPrompt = systemPrompt,
            contents = savedContents,
            activeTools = activeTools,
            enableWebSearch = enableWebSearch,
            toolsUsed = toolsUsed,
        )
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
    ): GeminiTurnResult {
        val toolsCombined = buildToolsPayload(activeTools, enableWebSearch)
        val toolsFunctionsOnly = buildToolsPayload(activeTools, includeSearch = false)
        val collectedCitations = linkedMapOf<String, WebCitation>()

        repeat(5) {
            val responseJson = try {
                callGeminiApi(apiKey, modelName, systemPrompt, contents, toolsCombined)
            } catch (e: IllegalStateException) {
                if (enableWebSearch && activeTools.isNotEmpty() && e.message?.contains("(400)") == true) {
                    callGeminiApi(apiKey, modelName, systemPrompt, contents, toolsFunctionsOnly)
                } else {
                    throw e
                }
            }

            val candidates = responseJson.optJSONArray("candidates")
                ?: throw IllegalStateException("Empty response from Gemini API.")
            val firstCandidate = candidates.getJSONObject(0)
            extractCitations(firstCandidate).forEach { collectedCitations[it.url] = it }

            val contentObj = firstCandidate.getJSONObject("content")
            val parts = contentObj.optJSONArray("parts") ?: JSONArray()

            var functionCallObj: JSONObject? = null
            val textBuilder = StringBuilder()

            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (part.has("functionCall")) {
                    functionCallObj = part.getJSONObject("functionCall")
                    break
                }
                if (part.has("text")) {
                    textBuilder.append(part.optString("text", ""))
                }
            }

            if (functionCallObj == null) {
                val finalReply = textBuilder.toString().trim()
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

            contents.put(contentObj)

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

    private fun extractCitations(candidateObj: JSONObject): List<WebCitation> {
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
    ): JSONObject = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "Add a Gemini API key to activate Reet." }

        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/${modelName.trim()}:generateContent?key=$cleanKey"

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
            readTimeout = 45_000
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

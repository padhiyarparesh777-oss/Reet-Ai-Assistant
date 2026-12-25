package com.reet.reetu2.ai

import org.json.JSONArray
import org.json.JSONObject

/** Google Gemini via the native `streamGenerateContent?alt=sse` endpoint, supporting vision and function declarations. */
class GeminiProvider(
    private val baseUrl: String,
    private val apiKey: String,
    override val label: String = "Google Gemini",
) : AiProvider {

    override suspend fun stream(
        request: ChatRequest,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply {
        if (apiKey.isBlank()) {
            return ProviderReply.Failure("Gemini API key is missing. Add it in Settings → AI Providers.")
        }

        val url = buildRequestUrl(baseUrl, request.model)
        val headers = buildHeaders(apiKey)

        val contents = JSONArray()
        request.turns.forEach { turn ->
            val parts = JSONArray()
            if (turn.text.isNotBlank()) {
                parts.put(JSONObject().put("text", turn.text))
            }
            turn.imageDataUris.forEach { dataUri ->
                parseDataUri(dataUri)?.let { (mime, data) ->
                    parts.put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject().put("mime_type", mime).put("data", data),
                        ),
                    )
                }
            }
            if (parts.length() > 0) {
                contents.put(
                    JSONObject()
                        .put("role", if (turn.role == "assistant") "model" else "user")
                        .put("parts", parts),
                )
            }
        }
        if (contents.length() == 0) {
            return ProviderReply.Failure("Gemini request has no non-empty turns.")
        }

        val body = JSONObject()
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", request.temperature)
                    .put("maxOutputTokens", request.maxTokens),
            )
        if (request.systemPrompt.isNotBlank()) {
            body.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", request.systemPrompt))),
            )
        }
        if (request.tools.isNotEmpty()) {
            val decls = JSONArray()
            request.tools.forEach { spec ->
                val props = JSONObject()
                spec.argKeys.forEach { key ->
                    props.put(key, JSONObject().put("type", "STRING"))
                }
                val schema = JSONObject().put("type", "OBJECT")
                if (props.length() > 0) schema.put("properties", props)
                decls.put(
                    JSONObject()
                        .put("name", spec.name)
                        .put("description", spec.description)
                        .put("parameters", schema),
                )
            }
            body.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decls)))
        }

        val builder = StringBuilder()
        val toolCalls = mutableListOf<PhoneActionCall>()
        var inputTokens = 0L
        var outputTokens = 0L
        val result = HttpSse.postAndStream(url, headers, body.toString()) { payload ->
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postAndStream
            val usage = json.optJSONObject("usageMetadata")
            if (usage != null) {
                inputTokens = usage.optLong("promptTokenCount", inputTokens)
                outputTokens = usage.optLong("candidatesTokenCount", outputTokens)
            }
            val candidates = json.optJSONArray("candidates") ?: return@postAndStream
            for (index in 0 until candidates.length()) {
                val parts = candidates.optJSONObject(index)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: continue
                for (partIndex in 0 until parts.length()) {
                    val part = parts.optJSONObject(partIndex) ?: continue
                    val text = part.nonNullString("text")
                    if (text.isNotEmpty()) {
                        builder.append(text)
                        onDelta(text)
                    }
                    val fnCall = part.optJSONObject("functionCall")
                    if (fnCall != null) {
                        val name = fnCall.nonNullString("name").trim()
                        if (name.isNotEmpty()) {
                            val argsMap = linkedMapOf<String, String>()
                            val argsObj = fnCall.optJSONObject("args")
                            if (argsObj != null) {
                                val keys = argsObj.keys()
                                while (keys.hasNext()) {
                                    val key = keys.next()
                                    if (!argsObj.isNull(key)) {
                                        argsMap[key] = argsObj.opt(key)?.toString().orEmpty()
                                    }
                                }
                            }
                            toolCalls.add(PhoneActionCall(tool = name, args = argsMap))
                        }
                    }
                }
            }
        }

        result.toFailureOrNull("Could not reach Gemini", "Gemini stream interrupted")?.let { return it }
        val text = builder.toString()
        if (text.isBlank() && toolCalls.isEmpty()) {
            return ProviderReply.Failure("Gemini returned an empty response.")
        }

        val promptChars = request.systemPrompt.length + request.turns.sumOf { it.text.length }
        return ProviderReply.Success(
            text = text,
            usage = TokenUsage(
                input = if (inputTokens > 0) inputTokens else HttpSse.estimateTokensFromChars(promptChars),
                output = if (outputTokens > 0) outputTokens else HttpSse.estimateTokens(text),
            ),
            toolCalls = toolCalls,
        )
    }

    companion object {
        internal fun buildRequestUrl(baseUrl: String, model: String): String =
            baseUrl.trimEnd('/') + "/models/" + model + ":streamGenerateContent?alt=sse"

        internal fun buildHeaders(apiKey: String): Map<String, String> =
            mapOf("x-goog-api-key" to apiKey)
    }
}

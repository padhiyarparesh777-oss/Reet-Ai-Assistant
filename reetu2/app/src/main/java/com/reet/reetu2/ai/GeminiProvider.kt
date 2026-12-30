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
            return ProviderReply.Failure("Gemini API key is missing. Add it in Settings → AI Models & Memory → AI providers & models.")
        }

        val effectiveModel = normalizeModelId(request.model)
        val isGemma = effectiveModel.startsWith("gemma-", ignoreCase = true)
        val url = buildRequestUrl(baseUrl, effectiveModel)
        val headers = buildHeaders(apiKey)

        val effectiveTurns = if (isGemma && request.systemPrompt.isNotBlank()) {
            val firstUserIdx = request.turns.indexOfFirst { it.role != "assistant" }
            if (firstUserIdx >= 0) {
                request.turns.mapIndexed { idx, t ->
                    if (idx == firstUserIdx) t.copy(text = "${request.systemPrompt.trim()}\n\n${t.text}") else t
                }
            } else {
                request.turns
            }
        } else {
            request.turns
        }

        val contents = buildContents(effectiveTurns)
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
        if (!isGemma && request.systemPrompt.isNotBlank()) {
            body.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", request.systemPrompt))),
            )
        }
        if (!isGemma && request.tools.isNotEmpty()) {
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
        var nonStopFinishReason = ""
        val result = HttpSse.postAndStream(url, headers, body.toString()) { payload ->
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postAndStream
            if (json.has("error") && !json.isNull("error")) {
                val errorObj = json.optJSONObject("error")
                val message = if (errorObj != null) {
                    errorObj.nonNullString("message").trim().takeIf { it.isNotEmpty() }
                        ?: errorObj.nonNullString("status").trim().takeIf { it.isNotEmpty() }
                        ?: errorObj.nonNullString("code").trim().takeIf { it.isNotEmpty() }
                        ?: "Gemini reported a streaming error."
                } else {
                    json.nonNullString("error").trim().takeIf { it.isNotEmpty() }
                        ?: "Gemini reported a streaming error."
                }
                throw IllegalStateException(message)
            }
            val usage = json.optJSONObject("usageMetadata")
            if (usage != null) {
                inputTokens = usage.optLong("promptTokenCount", inputTokens)
                outputTokens = usage.optLong("candidatesTokenCount", outputTokens)
            }
            val candidates = json.optJSONArray("candidates") ?: return@postAndStream
            for (index in 0 until candidates.length()) {
                val candidate = candidates.optJSONObject(index) ?: continue
                val finishReason = candidate.nonNullString("finishReason").trim()
                if (finishReason.isNotEmpty() && !finishReason.equals("STOP", ignoreCase = true)) {
                    nonStopFinishReason = finishReason
                }
                val parts = candidate
                    .optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: continue
                for (partIndex in 0 until parts.length()) {
                    val part = parts.optJSONObject(partIndex) ?: continue
                    if (part.optBoolean("thought", false)) continue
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
            return ProviderReply.Failure(
                if (nonStopFinishReason.isNotBlank()) {
                    "Gemini returned no text (finishReason=$nonStopFinishReason)."
                } else {
                    "Gemini returned an empty response."
                },
            )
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
        /** Serializes turns into Gemini `contents`, merging consecutive same-role turns. */
        internal fun buildContents(turns: List<ChatTurn>): JSONArray {
            val contents = JSONArray()
            turns.forEach { turn ->
                val role = if (turn.role == "assistant") "model" else "user"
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
                if (parts.length() == 0) return@forEach
                val lastContent = if (contents.length() > 0) {
                    contents.optJSONObject(contents.length() - 1)
                } else {
                    null
                }
                val existingParts = if (lastContent != null &&
                    lastContent.nonNullString("role") == role
                ) {
                    lastContent.optJSONArray("parts")
                } else {
                    null
                }
                if (existingParts != null) {
                    for (i in 0 until parts.length()) {
                        existingParts.put(parts.get(i))
                    }
                } else {
                    contents.put(
                        JSONObject()
                            .put("role", role)
                            .put("parts", parts),
                    )
                }
            }
            return contents
        }

        internal fun normalizeModelId(model: String): String {
            val clean = model.trim().removePrefix("models/")
            return if (clean in ModelCatalog.RETIRED_GEMINI_MODEL_IDS) {
                ModelCatalog.DEFAULT_GEMINI_MODEL_ID
            } else {
                clean.ifBlank { ModelCatalog.DEFAULT_GEMINI_MODEL_ID }
            }
        }

        internal fun buildRequestUrl(baseUrl: String, model: String): String {
            var base = baseUrl.trim().trimEnd('/')
            if (base.isEmpty()) base = "https://generativelanguage.googleapis.com/v1beta"
            if (!base.endsWith("/v1beta") && !base.endsWith("/v1")) {
                base = "$base/v1beta"
            }
            return "$base/models/${normalizeModelId(model)}:streamGenerateContent?alt=sse"
        }

        internal fun buildHeaders(apiKey: String): Map<String, String> =
            mapOf("x-goog-api-key" to apiKey)
    }
}

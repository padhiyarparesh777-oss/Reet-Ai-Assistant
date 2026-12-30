package com.reet.reetu2.ai

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Works with OpenAI Chat Completions and every compatible gateway
 * (OpenRouter, Groq, Together, vLLM, llama.cpp, the Reet proxy, ...).
 * Supports both SSE text streaming and native function `tool_calls`.
 */
class OpenAiCompatibleProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val extraHeaders: Map<String, String> = emptyMap(),
    override val label: String = "OpenAI-compatible",
    internal val includeStreamUsage: Boolean = false,
) : AiProvider {

    override suspend fun stream(
        request: ChatRequest,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply {
        var omitTemperature = isReasoningModel(request.model)
        var omitReasoningEffort = false
        var useMaxCompletionTokens = false
        var includeTools = request.tools.isNotEmpty()
        var result = streamInternal(
            request = request,
            includeTools = includeTools,
            includeTemperature = !omitTemperature,
            includeReasoningEffort = !omitReasoningEffort,
            useMaxCompletionTokens = useMaxCompletionTokens,
            onDelta = onDelta,
        )
        repeat(4) {
            val failure = result as? ProviderReply.Failure ?: return result
            if (!failure.message.contains("(400)")) return result
            val switchMaxCompletion = !useMaxCompletionTokens &&
                failure.message.contains("max_tokens", ignoreCase = true)
            val hasReasoningEffort = request.reasoningEffort?.isNotBlank() == true ||
                defaultReasoningEffort(request.model) != null
            val dropReasoningEffort = !switchMaxCompletion &&
                !omitReasoningEffort &&
                hasReasoningEffort &&
                failure.message.contains("reasoning_effort", ignoreCase = true)
            val dropTemperature = !switchMaxCompletion &&
                !omitTemperature &&
                !dropReasoningEffort &&
                failure.message.contains("temperature", ignoreCase = true)
            val dropTools = includeTools && !switchMaxCompletion && !dropReasoningEffort && !dropTemperature
            if (!switchMaxCompletion && !dropReasoningEffort && !dropTemperature && !dropTools) return result
            if (switchMaxCompletion) {
                useMaxCompletionTokens = true
            }
            if (dropReasoningEffort) {
                omitReasoningEffort = true
            }
            if (dropTemperature) {
                // Reasoning models / gateways may reject non-default temperature; retry without it.
                omitTemperature = true
            }
            if (dropTools) {
                // Some gateways/models reject tool schemas with HTTP 400; fall back to tag-only actions.
                includeTools = false
            }
            result = streamInternal(
                request = request,
                includeTools = includeTools,
                includeTemperature = !omitTemperature,
                includeReasoningEffort = !omitReasoningEffort,
                useMaxCompletionTokens = useMaxCompletionTokens,
                onDelta = onDelta,
            )
        }
        return result
    }

    private suspend fun streamInternal(
        request: ChatRequest,
        includeTools: Boolean,
        includeTemperature: Boolean,
        includeReasoningEffort: Boolean,
        useMaxCompletionTokens: Boolean,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply {
        val url = completionsUrl(baseUrl)
        val headers = buildMap {
            if (apiKey.isNotBlank()) put("Authorization", "Bearer $apiKey")
            putAll(extraHeaders)
        }

        val body = buildRequestBody(
            request = request,
            includeTools = includeTools,
            includeTemperature = includeTemperature,
            includeReasoningEffort = includeReasoningEffort,
            useMaxCompletionTokens = useMaxCompletionTokens,
            includeStreamUsage = includeStreamUsage,
        )

        val builder = StringBuilder()
        val reasoningBuilder = StringBuilder()
        val toolAccumulators = linkedMapOf<Int, MutableToolBuffer>()
        var lastFinishReason = ""
        var usagePrompt: Long? = null
        var usageCompletion: Long? = null
        var usageReasoning: Long = 0L
        val result = HttpSse.postAndStream(url, headers, body.toString()) { payload ->
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postAndStream
            if (json.has("error") && !json.isNull("error")) {
                throw IllegalStateException(streamErrorMessage(json))
            }
            parseStreamUsage(json)?.let { usage ->
                usage.promptTokens?.let { usagePrompt = it }
                usage.completionTokens?.let { usageCompletion = it }
                usage.reasoningTokens?.let { if (it > usageReasoning) usageReasoning = it }
            }
            val choices = json.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val choice = choices.optJSONObject(0)
                val finish = choice?.nonNullString("finish_reason").orEmpty().trim()
                if (finish.isNotEmpty()) lastFinishReason = finish
                val delta = choice?.optJSONObject("delta")
                val text = delta?.nonNullString("content").orEmpty()
                if (text.isNotEmpty()) {
                    builder.append(text)
                    onDelta(text)
                }
                // OpenRouter / DeepSeek-style gateways stream hidden reasoning separately.
                val reasoningDelta = delta?.nonNullString("reasoning").orEmpty()
                    .ifEmpty { delta?.nonNullString("reasoning_content").orEmpty() }
                if (reasoningDelta.isNotEmpty()) {
                    reasoningBuilder.append(reasoningDelta)
                }
                val tcArr = delta?.optJSONArray("tool_calls")
                if (tcArr != null) {
                    for (i in 0 until tcArr.length()) {
                        val tc = tcArr.optJSONObject(i) ?: continue
                        val callId = tc.nonNullString("id").trim()
                        val fn = tc.optJSONObject("function")
                        val fnName = fn?.nonNullString("name").orEmpty().trim()
                        val fnArgs = fn?.nonNullString("arguments").orEmpty()
                        if (callId.isEmpty() && fnName.isEmpty() && fnArgs.isEmpty()) continue
                        val explicitIndex = if (tc.has("index") && !tc.isNull("index")) {
                            tc.optInt("index", -1)
                        } else {
                            -1
                        }
                        val idx = resolveToolBufferIndex(
                            buffers = toolAccumulators,
                            explicitIndex = explicitIndex,
                            hintedIndex = i,
                            callId = callId,
                            fnName = fnName,
                            hasArgsDelta = fnArgs.isNotEmpty(),
                        )
                        val buf = toolAccumulators.getOrPut(idx) { MutableToolBuffer() }
                        if (callId.isNotEmpty()) buf.id = callId
                        if (fn != null) {
                            if (fnName.isNotEmpty() && buf.name.isEmpty()) buf.name = fnName
                            if (fnArgs.isNotEmpty()) buf.argsJson.append(fnArgs)
                        }
                    }
                }
            }
        }

        result.toFailureOrNull("Could not reach $label", "Stream interrupted")?.let { return it }
        val text = builder.toString()
        val toolCalls = toolAccumulators.values.mapNotNull { it.toCallOrNull() }
        val malformedToolCall = toolAccumulators.values.any { it.malformedArgs }
        if (text.isBlank() && toolCalls.isEmpty()) {
            return ProviderReply.Failure(
                when {
                    malformedToolCall -> "$label returned a malformed tool call."
                    lastFinishReason.equals("content_filter", ignoreCase = true) ->
                        "$label filtered the response (content_filter)."
                    lastFinishReason.equals("length", ignoreCase = true) ->
                        "$label hit the token limit before producing a reply (finish_reason=length)."
                    else -> "$label returned an empty response."
                },
            )
        }
        val promptLength = request.systemPrompt.length + request.turns.sumOf { it.text.length }
        return ProviderReply.Success(
            text = text,
            usage = TokenUsage(
                input = usagePrompt ?: HttpSse.estimateTokensFromChars(promptLength),
                output = usageCompletion ?: HttpSse.estimateTokens(text),
                reasoning = usageReasoning,
            ),
            toolCalls = toolCalls,
            reasoning = reasoningBuilder.toString().trim(),
        )
    }

    internal class MutableToolBuffer {
        var id: String = ""
        var name: String = ""
        val argsJson = StringBuilder()
        var malformedArgs: Boolean = false
            private set

        fun toCallOrNull(): PhoneActionCall? {
            val cleanName = name.trim()
            if (cleanName.isEmpty()) return null
            val rawArgs = argsJson.toString().trim()
            val argsMap = if (rawArgs.isEmpty()) {
                emptyMap()
            } else {
                PhoneActionProtocol.parseToolArgsObject(rawArgs) ?: run {
                    malformedArgs = true
                    return null
                }
            }
            return PhoneActionCall(tool = cleanName, args = argsMap, id = id)
        }
    }

    private fun resolveToolBufferIndex(
        buffers: LinkedHashMap<Int, MutableToolBuffer>,
        explicitIndex: Int,
        hintedIndex: Int,
        callId: String,
        fnName: String,
        hasArgsDelta: Boolean,
    ): Int {
        if (explicitIndex >= 0) return explicitIndex
        fun nextFreeIndex(): Int = (buffers.keys.maxOrNull() ?: -1) + 1
        if (callId.isNotEmpty()) {
            buffers.entries.firstOrNull { it.value.id == callId }?.let { return it.key }
            // A different id without an explicit index is a new tool call: never overwrite key 0.
            return nextFreeIndex()
        }
        if (fnName.isNotEmpty()) {
            buffers.entries.firstOrNull { it.value.name == fnName }?.let { return it.key }
            val hinted = buffers[hintedIndex]
            if (hinted != null && hinted.name.isEmpty()) return hintedIndex
            return nextFreeIndex()
        }
        val hinted = buffers[hintedIndex]
        if (hinted != null) return hintedIndex
        return if (hasArgsDelta) hintedIndex else nextFreeIndex()
    }

    private fun streamErrorMessage(json: JSONObject): String {
        val error = json.optJSONObject("error")
        if (error != null) {
            error.nonNullString("message").trim().takeIf { it.isNotEmpty() }?.let { return it }
            error.nonNullString("type").trim().takeIf { it.isNotEmpty() }?.let { return it }
            error.nonNullString("code").trim().takeIf { it.isNotEmpty() }?.let { return it }
        }
        val rawError = runCatching { json.get("error") }.getOrNull()
        if (rawError is String && rawError.isNotBlank()) return rawError
        json.nonNullString("message").trim().takeIf { it.isNotEmpty() }?.let { return it }
        return "Provider reported a streaming error."
    }

    companion object {
        internal data class StreamUsage(
            val promptTokens: Long? = null,
            val completionTokens: Long? = null,
            val reasoningTokens: Long? = null,
        )

        internal fun buildRequestBody(
            request: ChatRequest,
            includeTools: Boolean,
            includeTemperature: Boolean,
            includeReasoningEffort: Boolean,
            useMaxCompletionTokens: Boolean,
            includeStreamUsage: Boolean,
        ): JSONObject {
            val messages = JSONArray()
            if (request.systemPrompt.isNotBlank()) {
                messages.put(JSONObject().put("role", "system").put("content", request.systemPrompt))
            }
            request.turns.forEach { turn ->
                messages.put(
                    JSONObject()
                        .put("role", turn.role)
                        .put("content", turnContent(turn)),
                )
            }

            val body = JSONObject()
                .put("model", request.model)
                .put("messages", messages)
                .put("stream", true)
                .put(if (useMaxCompletionTokens) "max_completion_tokens" else "max_tokens", request.maxTokens)
            if (includeStreamUsage) {
                body.put("stream_options", JSONObject().put("include_usage", true))
            }
            if (includeTemperature) {
                body.put("temperature", request.temperature)
            }
            if (includeReasoningEffort) {
                val effort = request.reasoningEffort
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
                    ?.takeIf { it in setOf("low", "medium", "high") }
                    ?: defaultReasoningEffort(request.model)
                if (effort != null) {
                    body.put("reasoning_effort", effort)
                }
            }
            if (includeTools && request.tools.isNotEmpty()) {
                val toolsArr = JSONArray()
                ProviderRouter.buildOpenAiToolSchemas(request.tools).forEach { toolsArr.put(it) }
                body.put("tools", toolsArr)
                body.put("tool_choice", "auto")
            }
            return body
        }

        /**
         * Reads OpenAI-compatible streaming usage chunks (OpenRouter includes
         * `completion_tokens_details.reasoning_tokens` in its final usage event).
         */
        internal fun parseStreamUsage(json: JSONObject): StreamUsage? {
            val usage = json.optJSONObject("usage") ?: return null
            val promptTokens = usage.longOrNull("prompt_tokens") ?: usage.longOrNull("input_tokens")
            val completionTokens = usage.longOrNull("completion_tokens") ?: usage.longOrNull("output_tokens")
            val details = usage.optJSONObject("completion_tokens_details")
                ?: usage.optJSONObject("output_tokens_details")
            val reasoningTokens = details?.longOrNull("reasoning_tokens")
                ?: usage.longOrNull("reasoning_tokens")
            if (promptTokens == null && completionTokens == null && reasoningTokens == null) return null
            return StreamUsage(
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                reasoningTokens = reasoningTokens,
            )
        }

        private fun JSONObject.longOrNull(key: String): Long? {
            if (!has(key) || isNull(key)) return null
            return runCatching { getLong(key) }.getOrNull()
                ?: nonNullString(key).trim().toLongOrNull()
        }

        private fun turnContent(turn: ChatTurn): Any {
            if (turn.imageDataUris.isEmpty()) return turn.text
            val parts = JSONArray()
            if (turn.text.isNotBlank()) {
                parts.put(JSONObject().put("type", "text").put("text", turn.text))
            }
            turn.imageDataUris.forEach { dataUri ->
                parts.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", dataUri)),
                )
            }
            return parts
        }

        /** Reasoning models reject non-default sampling temperature on OpenAI-compatible APIs. */
        internal fun isReasoningModel(model: String): Boolean {
            val id = model.trim().substringAfterLast('/').lowercase(Locale.ROOT)
            if (id.isEmpty()) return false
            return (id.startsWith("o") && id.length > 1 && id[1].isDigit()) ||
                id.startsWith("gpt-5") ||
                id.startsWith("gpt-oss-")
        }

        /**
         * GPT-OSS reasoning models spend small `max_tokens` budgets on hidden reasoning
         * tokens unless `reasoning_effort` is lowered.
         */
        internal fun defaultReasoningEffort(model: String): String? {
            val id = model.trim().substringAfterLast('/').lowercase(Locale.ROOT)
            return if (id.startsWith("gpt-oss-")) "low" else null
        }

        /**
         * Resolves the chat-completions endpoint URL without double-appending for
         * direct completion routes such as Pollinations (`.../openai`) or full URLs
         * already ending in `/chat/completions`.
         */
        internal fun completionsUrl(rawBase: String): String {
            val base = rawBase.trim().trimEnd('/')
            return if (base.endsWith("/chat/completions") || base.endsWith("/openai")) {
                base
            } else {
                "$base/chat/completions"
            }
        }
    }
}

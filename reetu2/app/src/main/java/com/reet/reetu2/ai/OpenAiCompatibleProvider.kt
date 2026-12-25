package com.reet.reetu2.ai

import org.json.JSONArray
import org.json.JSONObject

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
) : AiProvider {

    override suspend fun stream(
        request: ChatRequest,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply {
        val primary = streamInternal(request, includeTools = request.tools.isNotEmpty(), onDelta = onDelta)
        if (primary is ProviderReply.Failure &&
            request.tools.isNotEmpty() &&
            primary.message.contains("(400)")
        ) {
            // Some OpenAI-compatible gateways/models reject tool schemas with HTTP 400;
            // fall back transparently to text-only + [[REET_ACTION]] structured tags.
            return streamInternal(request, includeTools = false, onDelta = onDelta)
        }
        return primary
    }

    private suspend fun streamInternal(
        request: ChatRequest,
        includeTools: Boolean,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply {
        val url = completionsUrl(baseUrl)
        val headers = buildMap {
            if (apiKey.isNotBlank()) put("Authorization", "Bearer $apiKey")
            putAll(extraHeaders)
        }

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
            .put("temperature", request.temperature)
            .put("max_tokens", request.maxTokens)

        if (includeTools && request.tools.isNotEmpty()) {
            val toolsArr = JSONArray()
            ProviderRouter.buildOpenAiToolSchemas(request.tools).forEach { toolsArr.put(it) }
            body.put("tools", toolsArr)
            body.put("tool_choice", "auto")
        }

        val builder = StringBuilder()
        val toolAccumulators = linkedMapOf<Int, MutableToolBuffer>()
        val result = HttpSse.postAndStream(url, headers, body.toString()) { payload ->
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postAndStream
            val choices = json.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val choice = choices.optJSONObject(0)
                val delta = choice?.optJSONObject("delta")
                val text = delta?.nonNullString("content").orEmpty()
                if (text.isNotEmpty()) {
                    builder.append(text)
                    onDelta(text)
                }
                val tcArr = delta?.optJSONArray("tool_calls")
                if (tcArr != null) {
                    for (i in 0 until tcArr.length()) {
                        val tc = tcArr.optJSONObject(i) ?: continue
                        val idx = tc.optInt("index", i)
                        val buf = toolAccumulators.getOrPut(idx) { MutableToolBuffer() }
                        tc.nonNullString("id").takeIf { it.isNotBlank() }?.let { buf.id = it }
                        val fn = tc.optJSONObject("function")
                        if (fn != null) {
                            fn.nonNullString("name").takeIf { it.isNotBlank() }?.let { buf.name += it }
                            fn.nonNullString("arguments").takeIf { it.isNotEmpty() }?.let { buf.argsJson.append(it) }
                        }
                    }
                }
            }
        }

        result.toFailureOrNull("Could not reach $label", "Stream interrupted")?.let { return it }
        val text = builder.toString()
        val toolCalls = toolAccumulators.values.mapNotNull { it.toCallOrNull() }
        if (text.isBlank() && toolCalls.isEmpty()) {
            return ProviderReply.Failure("$label returned an empty response.")
        }
        val promptLength = request.systemPrompt.length + request.turns.sumOf { it.text.length }
        return ProviderReply.Success(
            text = text,
            usage = TokenUsage(
                input = HttpSse.estimateTokensFromChars(promptLength),
                output = HttpSse.estimateTokens(text),
            ),
            toolCalls = toolCalls,
        )
    }

    private class MutableToolBuffer {
        var id: String = ""
        var name: String = ""
        val argsJson = StringBuilder()

        fun toCallOrNull(): PhoneActionCall? {
            val cleanName = name.trim()
            if (cleanName.isEmpty()) return null
            val argsMap = linkedMapOf<String, String>()
            val rawArgs = argsJson.toString().trim()
            if (rawArgs.isNotEmpty()) {
                runCatching {
                    val obj = JSONObject(rawArgs)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (!obj.isNull(key)) {
                            argsMap[key] = obj.opt(key)?.toString().orEmpty()
                        }
                    }
                }
            }
            return PhoneActionCall(tool = cleanName, args = argsMap, id = id)
        }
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

    companion object {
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

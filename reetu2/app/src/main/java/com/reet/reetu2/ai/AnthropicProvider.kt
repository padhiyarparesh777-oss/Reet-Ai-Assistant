package com.reet.reetu2.ai

import org.json.JSONArray
import org.json.JSONObject

/** Anthropic Messages API with native SSE streaming. */
class AnthropicProvider(
    private val baseUrl: String,
    private val apiKey: String,
    override val label: String = "Anthropic",
) : AiProvider {

    override suspend fun stream(
        request: ChatRequest,
        onDelta: suspend (String) -> Unit,
    ): ProviderReply {
        if (apiKey.isBlank()) {
            return ProviderReply.Failure("Anthropic API key is missing. Add it in Settings → AI Providers.")
        }

        val url = baseUrl.trimEnd('/') + "/messages"
        val headers = mapOf(
            "x-api-key" to apiKey,
            "anthropic-version" to "2023-06-01",
        )

        val messages = buildNormalizedMessages(request.turns)
        if (messages.length() == 0) {
            return ProviderReply.Failure("Anthropic request has no non-empty messages.")
        }

        val body = JSONObject()
            .put("model", request.model)
            .put("max_tokens", request.maxTokens)
            .put("messages", messages)
            .put("stream", true)
            .put("temperature", request.temperature)
        if (request.systemPrompt.isNotBlank()) {
            body.put("system", request.systemPrompt)
        }

        val builder = StringBuilder()
        var inputTokens = 0L
        var outputTokens = 0L
        val result = HttpSse.postAndStream(url, headers, body.toString()) { payload ->
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postAndStream
            when (json.nonNullString("type")) {
                "message_start" -> {
                    val usage = json.optJSONObject("message")?.optJSONObject("usage")
                    if (usage != null) inputTokens = usage.optLong("input_tokens", 0L)
                }
                "content_block_delta" -> {
                    val text = json.optJSONObject("delta")?.nonNullString("text").orEmpty()
                    if (text.isNotEmpty()) {
                        builder.append(text)
                        onDelta(text)
                    }
                }
                "message_delta" -> {
                    val usage = json.optJSONObject("usage")
                    if (usage != null) outputTokens = usage.optLong("output_tokens", outputTokens)
                }
                "error" -> {
                    val message = json.optJSONObject("error")?.nonNullString("message")
                        ?.ifBlank { "Anthropic reported an error." }
                        ?: "Anthropic reported an error."
                    throw IllegalStateException(message)
                }
            }
        }

        result.toFailureOrNull("Could not reach Anthropic", "Anthropic stream failed")?.let { return it }
        val text = builder.toString()
        if (text.isBlank()) return ProviderReply.Failure("Anthropic returned an empty response.")

        val promptChars = request.systemPrompt.length + request.turns.sumOf { it.text.length }
        return ProviderReply.Success(
            text = text,
            usage = TokenUsage(
                input = if (inputTokens > 0) inputTokens else HttpSse.estimateTokensFromChars(promptChars),
                output = if (outputTokens > 0) outputTokens else HttpSse.estimateTokens(text),
            ),
        )
    }

    private fun buildNormalizedMessages(turns: List<ChatTurn>): JSONArray {
        val messages = JSONArray()
        normalizeTurnsForAnthropic(turns).forEach { turn ->
            val arr = JSONArray()
            turn.blocks.forEach { block ->
                when (block) {
                    is NormalizedBlock.Image -> arr.put(
                        JSONObject()
                            .put("type", "image")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", block.mime)
                                    .put("data", block.data),
                            ),
                    )
                    is NormalizedBlock.Text -> arr.put(
                        JSONObject().put("type", "text").put("text", block.text),
                    )
                }
            }
            messages.put(JSONObject().put("role", turn.role).put("content", arr))
        }
        return messages
    }

    internal sealed class NormalizedBlock {
        data class Text(val text: String) : NormalizedBlock()
        data class Image(val mime: String, val data: String) : NormalizedBlock()
    }

    internal data class NormalizedTurn(
        val role: String,
        val blocks: List<NormalizedBlock>,
    )

    companion object {
        /**
         * Pure-Kotlin turn normalization for Anthropic Messages API:
         * - Drops empty turns (blank text and no valid images)
         * - Merges consecutive same-role turns
         * - Drops leading assistant turns when user turns exist (Anthropic requires user-first)
         */
        internal fun normalizeTurnsForAnthropic(turns: List<ChatTurn>): List<NormalizedTurn> {
            val merged = mutableListOf<Pair<String, MutableList<NormalizedBlock>>>()
            for (turn in turns) {
                val role = if (turn.role == "assistant") "assistant" else "user"
                val blocks = mutableListOf<NormalizedBlock>()
                turn.imageDataUris.forEach { dataUri ->
                    parseDataUri(dataUri)?.let { (mime, data) ->
                        blocks.add(NormalizedBlock.Image(mime = mime, data = data))
                    }
                }
                if (turn.text.isNotBlank()) {
                    blocks.add(NormalizedBlock.Text(turn.text))
                }
                if (blocks.isEmpty()) continue
                val last = merged.lastOrNull()
                if (last != null && last.first == role) {
                    last.second.addAll(blocks)
                } else {
                    merged.add(role to blocks)
                }
            }
            if (merged.any { it.first == "user" }) {
                while (merged.isNotEmpty() && merged.first().first == "assistant") {
                    merged.removeAt(0)
                }
            }
            return merged.map { (role, blocks) -> NormalizedTurn(role, blocks.toList()) }
        }
    }
}

package com.reet.reetu2.ai

import org.json.JSONArray
import org.json.JSONObject

/** Anthropic Messages API with native SSE streaming, vision, and tool_use support. */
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
            return ProviderReply.Failure("Anthropic API key is missing. Add it in Settings → AI Models & Memory → AI providers & models.")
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
        if (request.tools.isNotEmpty()) {
            val toolsArr = JSONArray()
            request.tools.forEach { spec ->
                val props = JSONObject()
                spec.argKeys.forEach { key ->
                    props.put(key, JSONObject().put("type", "string"))
                }
                toolsArr.put(
                    JSONObject()
                        .put("name", spec.name)
                        .put("description", spec.description)
                        .put(
                            "input_schema",
                            JSONObject()
                                .put("type", "object")
                                .put("properties", props),
                        ),
                )
            }
            body.put("tools", toolsArr)
        }

        val builder = StringBuilder()
        val toolBlocks = linkedMapOf<Int, MutableToolUse>()
        var inputTokens = 0L
        var outputTokens = 0L
        val result = HttpSse.postAndStream(url, headers, body.toString()) { payload ->
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postAndStream
            when (json.nonNullString("type")) {
                "message_start" -> {
                    val usage = json.optJSONObject("message")?.optJSONObject("usage")
                    if (usage != null) inputTokens = usage.optLong("input_tokens", 0L)
                }
                "content_block_start" -> {
                    val idx = json.optInt("index", -1)
                    val block = json.optJSONObject("content_block")
                    if (idx >= 0 && block != null && block.nonNullString("type") == "tool_use") {
                        toolBlocks[idx] = MutableToolUse(
                            id = block.nonNullString("id"),
                            name = block.nonNullString("name"),
                        )
                    }
                }
                "content_block_delta" -> {
                    val idx = json.optInt("index", -1)
                    val delta = json.optJSONObject("delta")
                    val deltaType = delta?.nonNullString("type").orEmpty()
                    if (deltaType == "input_json_delta" && idx >= 0) {
                        val partial = delta?.nonNullString("partial_json").orEmpty()
                        toolBlocks[idx]?.inputJson?.append(partial)
                    } else {
                        val text = delta?.nonNullString("text").orEmpty()
                        if (text.isNotEmpty()) {
                            builder.append(text)
                            onDelta(text)
                        }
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
        val toolCalls = toolBlocks.values.mapNotNull { it.toCallOrNull() }
        val malformedToolCall = toolBlocks.values.any { it.malformedArgs }
        if (text.isBlank() && toolCalls.isEmpty()) {
            return ProviderReply.Failure(
                if (malformedToolCall) {
                    "Anthropic returned a malformed tool call."
                } else {
                    "Anthropic returned an empty response."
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

    internal class MutableToolUse(
        val id: String,
        val name: String,
        val inputJson: StringBuilder = StringBuilder(),
    ) {
        var malformedArgs: Boolean = false
            private set

        fun toCallOrNull(): PhoneActionCall? {
            val cleanName = name.trim()
            if (cleanName.isEmpty()) return null
            val raw = inputJson.toString().trim()
            val argsMap = if (raw.isEmpty()) {
                emptyMap()
            } else {
                PhoneActionProtocol.parseToolArgsObject(raw) ?: run {
                    malformedArgs = true
                    return null
                }
            }
            return PhoneActionCall(tool = cleanName, args = argsMap, id = id)
        }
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

package com.reet.ai.ai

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

        val messages = JSONArray()
        request.turns.forEach { turn ->
            val content = JSONArray()
            turn.imageDataUris.forEach { dataUri ->
                parseDataUri(dataUri)?.let { (mime, data) ->
                    content.put(
                        JSONObject()
                            .put("type", "image")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", mime)
                                    .put("data", data),
                            ),
                    )
                }
            }
            content.put(JSONObject().put("type", "text").put("text", turn.text))
            messages.put(
                JSONObject()
                    .put("role", if (turn.role == "assistant") "assistant" else "user")
                    .put("content", content),
            )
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

        val connection = try {
            HttpSse.openPost(url, headers, body.toString())
        } catch (error: Exception) {
            return ProviderReply.Failure("Could not reach Anthropic: ${error.message ?: "network error"}")
        }

        val builder = StringBuilder()
        var inputTokens = 0L
        var outputTokens = 0L
        val outcome = try {
            HttpSse.stream(connection) { payload ->
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@stream
                when (json.optString("type")) {
                    "message_start" -> {
                        val usage = json.optJSONObject("message")?.optJSONObject("usage")
                        if (usage != null) inputTokens = usage.optLong("input_tokens", 0L)
                    }
                    "content_block_delta" -> {
                        val text = json.optJSONObject("delta")?.optString("text").orEmpty()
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
                        val message = json.optJSONObject("error")?.optString("message")
                            ?: "Anthropic reported an error."
                        throw IllegalStateException(message)
                    }
                }
            }
        } catch (error: Exception) {
            return ProviderReply.Failure("Anthropic stream failed: ${error.message ?: "connection lost"}")
        } finally {
            connection.disconnect()
        }

        if (outcome.httpCode !in 200..299) {
            return ProviderReply.Failure(
                HttpSse.friendlyHttpError(outcome.httpCode, outcome.errorBody),
                retryable = outcome.httpCode != 401 && outcome.httpCode != 403,
            )
        }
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

    private fun parseDataUri(dataUri: String): Pair<String, String>? {
        if (!dataUri.startsWith("data:")) return null
        val comma = dataUri.indexOf(',')
        if (comma <= 5) return null
        val meta = dataUri.substring(5, comma)
        val mime = meta.substringBefore(';').ifBlank { "image/jpeg" }
        return mime to dataUri.substring(comma + 1)
    }
}

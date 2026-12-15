package com.reet.ai.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Works with OpenAI Chat Completions and every compatible gateway
 * (OpenRouter, Groq, Together, vLLM, llama.cpp, the Reet proxy, ...).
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
        val url = baseUrl.trimEnd('/') + "/chat/completions"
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

        val connection = try {
            HttpSse.openPost(url, headers, body.toString())
        } catch (error: Exception) {
            return ProviderReply.Failure("Could not reach $label: ${error.message ?: "network error"}")
        }

        val builder = StringBuilder()
        val outcome = try {
            HttpSse.stream(connection) { payload ->
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@stream
                val choices = json.optJSONArray("choices")
                if (choices != null && choices.length() > 0) {
                    val choice = choices.optJSONObject(0)
                    val delta = choice?.optJSONObject("delta")
                    val text = delta?.optString("content").orEmpty()
                    if (text.isNotEmpty()) {
                        builder.append(text)
                        onDelta(text)
                    }
                }
            }
        } catch (error: Exception) {
            return ProviderReply.Failure("Stream interrupted: ${error.message ?: "connection lost"}")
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
        if (text.isBlank()) {
            return ProviderReply.Failure("$label returned an empty response.")
        }
        val promptLength = request.systemPrompt.length + request.turns.sumOf { it.text.length }
        return ProviderReply.Success(
            text = text,
            usage = TokenUsage(
                input = HttpSse.estimateTokensFromChars(promptLength),
                output = HttpSse.estimateTokens(text),
            ),
        )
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
}

package com.reet.ai.ai

import org.json.JSONArray
import org.json.JSONObject

/** Google Gemini via the native `streamGenerateContent?alt=sse` endpoint. */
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

        val url = baseUrl.trimEnd('/') +
            "/models/" + request.model + ":streamGenerateContent?alt=sse&key=" + apiKey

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
            contents.put(
                JSONObject()
                    .put("role", if (turn.role == "assistant") "model" else "user")
                    .put("parts", parts),
            )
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

        val connection = try {
            HttpSse.openPost(url, emptyMap(), body.toString())
        } catch (error: Exception) {
            return ProviderReply.Failure("Could not reach Gemini: ${error.message ?: "network error"}")
        }

        val builder = StringBuilder()
        var inputTokens = 0L
        var outputTokens = 0L
        val outcome = try {
            HttpSse.stream(connection) { payload ->
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@stream
                val usage = json.optJSONObject("usageMetadata")
                if (usage != null) {
                    inputTokens = usage.optLong("promptTokenCount", inputTokens)
                    outputTokens = usage.optLong("candidatesTokenCount", outputTokens)
                }
                val candidates = json.optJSONArray("candidates") ?: return@stream
                for (index in 0 until candidates.length()) {
                    val parts = candidates.optJSONObject(index)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?: continue
                    for (partIndex in 0 until parts.length()) {
                        val text = parts.optJSONObject(partIndex)?.optString("text").orEmpty()
                        if (text.isNotEmpty()) {
                            builder.append(text)
                            onDelta(text)
                        }
                    }
                }
            }
        } catch (error: Exception) {
            return ProviderReply.Failure("Gemini stream interrupted: ${error.message ?: "connection lost"}")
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
        if (text.isBlank()) return ProviderReply.Failure("Gemini returned an empty response.")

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

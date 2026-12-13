package com.reet.assistant.engine

import com.reet.assistant.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object CloudHybridClient {
    suspend fun generateReply(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userMessage: String,
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "Add a Gemini API key in Settings to use Smart Online Mode." }

        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/${modelName.trim()}:generateContent?key=$cleanKey"

        val contents = JSONArray()
        for (msg in history.takeLast(8)) {
            val geminiRole = if (msg.role == "assistant") "model" else "user"
            contents.put(
                JSONObject().apply {
                    put("role", geminiRole)
                    put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", msg.content))
                    )
                }
            )
        }

        val finalPrompt = if (memoryContext.isNotBlank()) {
            "$memoryContext\n$userMessage"
        } else {
            userMessage
        }
        contents.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", finalPrompt)))
            }
        )

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", contents)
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
                throw IllegalStateException("Cloud API error ($code): ${body.take(240)}")
            }

            val json = JSONObject(body)
            val candidates = json.optJSONArray("candidates")
                ?: throw IllegalStateException("Empty response from Cloud API.")
            val parts = candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
            val text = parts.getJSONObject(0).optString("text", "").trim()
            if (text.isEmpty()) throw IllegalStateException("Model returned empty text.")
            text
        } finally {
            conn.disconnect()
        }
    }
}

package com.reet.reetu2.voice

import com.reet.reetu2.core.AgentId
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

data class GeminiTtsStats(
    val firstAudioMs: Long,
    val totalMs: Long,
    val audioDurationMs: Long,
    val sampleRate: Int,
    val chunks: Int,
    val voiceName: String,
    val modelId: String,
)

class GeminiTtsException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Pure JVM + Android REST client for Gemini 3.8 / 3.1 TTS via `/v1beta/interactions`.
 *
 * Uses `gemini-3.8-flash-tts` (default), `gemini-3.8-flash-lite-tts`, or
 * `gemini-3.1-flash-tts-preview` with strictly enforced female voices for REET AI and
 * male voices for JARVIS AI.
 */
object GeminiTtsClient {

    private const val INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 45_000

    internal fun resolveStylePrompt(
        agentId: AgentId,
        text: String,
        languageHint: String = "auto",
    ): String {
        val indicOrHinglish = GeminiVoiceCatalog.isHindiOrHinglish(text, languageHint) ||
            languageHint.trim().lowercase().endsWith("-in")
        return when {
            agentId == AgentId.JARVIS && indicOrHinglish ->
                "calm, deep, composed Indian male AI assistant tone with natural Hindi, Hinglish, and English pronunciation"
            agentId == AgentId.JARVIS ->
                "calm, deep, composed, authoritative male AI assistant tone"
            indicOrHinglish ->
                "warm, friendly, expressive Indian female tone with natural conversational Hindi and Hinglish pronunciation"
            else ->
                "warm, friendly, bright, natural female conversational tone"
        }
    }

    internal fun buildTtsPayload(
        modelId: String,
        text: String,
        voiceName: String,
        stream: Boolean = false,
        stylePrompt: String? = null,
    ): String {
        val cleanStyle = stylePrompt?.trim().orEmpty()
        val inputValue: Any = if (modelId.startsWith("gemini-3.8", ignoreCase = true) && cleanStyle.isNotEmpty()) {
            val contentItem = JSONObject()
                .put("type", "text")
                .put("text", text)
                .put(
                    "annotations",
                    JSONArray().put(
                        JSONObject()
                            .put("type", "speech_metadata")
                            .put("style", cleanStyle),
                    ),
                )
            JSONArray().put(
                JSONObject()
                    .put("type", "user_input")
                    .put("content", JSONArray().put(contentItem)),
            )
        } else {
            text
        }
        return JSONObject()
            .put("model", modelId)
            .put("input", inputValue)
            .put("response_format", JSONObject().put("type", "audio"))
            .put(
                "generation_config",
                JSONObject().put(
                    "speech_config",
                    JSONArray().put(JSONObject().put("voice", voiceName)),
                ),
            )
            .apply { if (stream) put("stream", true) }
            .toString()
    }

    internal fun extractAudioFromInteractionJson(rawJson: String): Pair<ByteArray, String>? {
        if (rawJson.isBlank()) {
            throw GeminiTtsException("Gemini TTS returned an empty response.")
        }
        val root = try {
            JSONObject(rawJson)
        } catch (e: JSONException) {
            throw GeminiTtsException("Gemini TTS returned malformed JSON.", e)
        }
        val steps = root.optJSONArray("steps") ?: return null
        for (i in 0 until steps.length()) {
            val step = steps.optJSONObject(i) ?: continue
            val content = step.optJSONArray("content") ?: continue
            for (j in 0 until content.length()) {
                val part = content.optJSONObject(j) ?: continue
                if (part.optString("type") == "audio") {
                    val b64 = part.optString("data")
                    if (b64.isNotBlank()) {
                        val bytes = try {
                            Base64.getDecoder().decode(b64)
                        } catch (e: IllegalArgumentException) {
                            throw GeminiTtsException("Gemini TTS returned invalid base64 audio.", e)
                        }
                        val mime = part.optString("mime_type", "audio/wav")
                        return bytes to mime
                    }
                }
            }
        }
        return null
    }

    fun synthesise(
        apiKey: String,
        text: String,
        agentId: AgentId,
        voiceName: String?,
        modelId: String? = null,
        languageHint: String = "auto",
        interactionsUrl: String = INTERACTIONS_URL,
        shouldStop: () -> Boolean = { false },
        onRegisterCancelable: (HttpURLConnection?) -> Unit = {},
        onPcmChunk: (ShortArray, Int) -> Unit,
    ): GeminiTtsStats {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            throw GeminiTtsException("Gemini API key is missing. Add it in Settings -> AI Models & Memory -> AI providers & models.")
        }
        val cleanText = VoxCpmTextProcessor.prepareSpeechText(text)
        if (cleanText.isBlank()) {
            throw GeminiTtsException("Nothing to speak.")
        }
        val enforcedVoice = GeminiVoiceCatalog.enforceVoiceForAgent(agentId, voiceName)
        val safeModel = GeminiVoiceCatalog.ttsModelSpec(modelId).id
        val stylePrompt = resolveStylePrompt(agentId, cleanText, languageHint)
        val payload = buildTtsPayload(
            modelId = safeModel,
            text = cleanText,
            voiceName = enforcedVoice.name,
            stream = false,
            stylePrompt = stylePrompt,
        )

        val t0 = System.nanoTime()
        val conn = (URL(interactionsUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", cleanKey)
            doOutput = true
        }
        onRegisterCancelable(conn)
        return try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val success = code in 200..299
            val stream = try {
                if (success) conn.inputStream else conn.errorStream
            } catch (e: IOException) {
                if (success) throw GeminiTtsException("Gemini TTS response could not be read.", e)
                null
            }
            val expectedBytes = if (success && conn.contentEncoding.isNullOrBlank()) conn.contentLength else -1
            val rawBody = readStreamText(stream, expectedBytes, strict = success)
            if (!success) {
                throw GeminiTtsException(friendlyHttpError(code, rawBody))
            }
            if (rawBody.isBlank()) {
                throw GeminiTtsException("Gemini TTS returned an empty response.")
            }
            if (shouldStop()) {
                val ms = (System.nanoTime() - t0) / 1_000_000L
                return GeminiTtsStats(ms, ms, 0L, GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE, 0, enforcedVoice.name, safeModel)
            }
            val (audioBytes, mime) = extractAudioFromInteractionJson(rawBody)
                ?: throw GeminiTtsException("Gemini TTS response contained no audio.")

            val (pcm, sampleRate) = if (mime.contains("wav", ignoreCase = true) ||
                (audioBytes.size >= 4 && String(audioBytes, 0, 4, Charsets.US_ASCII) == "RIFF")
            ) {
                val decoded = runCatching {
                    WavAudioCodec.decodeWavPcm16(audioBytes, GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE)
                }.getOrElse { err ->
                    throw GeminiTtsException(err.message ?: "Failed to decode Gemini WAV audio.", err)
                }
                decoded.pcm to decoded.sampleRate
            } else {
                WavAudioCodec.pcm16LeBytesToShorts(audioBytes) to GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE
            }

            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            val chunks = WavAudioCodec.emitInSlices(pcm, sampleRate, shouldStop, onPcmChunk)
            GeminiTtsStats(
                firstAudioMs = elapsedMs,
                totalMs = elapsedMs,
                audioDurationMs = (pcm.size * 1000L) / sampleRate.toLong().coerceAtLeast(1L),
                sampleRate = sampleRate,
                chunks = chunks,
                voiceName = enforcedVoice.name,
                modelId = safeModel,
            )
        } finally {
            onRegisterCancelable(null)
            conn.disconnect()
        }
    }

    /**
     * Reads a response body. Strict mode (2xx responses) surfaces read failures, truncated
     * bodies (short Content-Length) and empty bodies instead of silently returning partial data.
     */
    internal fun readStreamText(
        stream: InputStream?,
        expectedBytes: Int = -1,
        strict: Boolean = false,
    ): String {
        if (stream == null) {
            if (strict) throw GeminiTtsException("Gemini TTS returned an empty response.")
            return ""
        }
        val out = ByteArrayOutputStream()
        try {
            stream.use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n > 0) out.write(buf, 0, n)
                }
            }
        } catch (e: IOException) {
            if (strict) {
                throw GeminiTtsException("Gemini TTS response was interrupted or truncated.", e)
            }
            return ""
        }
        val bytes = out.toByteArray()
        if (strict && expectedBytes >= 0 && bytes.size < expectedBytes) {
            throw GeminiTtsException(
                "Gemini TTS response was truncated (${bytes.size} of $expectedBytes bytes).",
            )
        }
        return String(bytes, Charsets.UTF_8)
    }

    internal fun friendlyHttpError(code: Int, rawBody: String): String {
        val msg = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("").ifBlank { rawBody.trim().take(180) }
        return when {
            code == 401 || code == 403 -> "Gemini API key rejected (HTTP $code). Check your key in Settings -> AI Models & Memory -> AI providers & models."
            code == 429 -> "Gemini TTS rate/quota limit hit (HTTP 429). Try Gemini 3.8 Flash-Lite TTS or check quota."
            code == 503 -> "Gemini TTS temporarily busy (503). Retry shortly."
            msg.isNotBlank() -> "Gemini TTS HTTP $code: $msg"
            else -> "Gemini TTS returned HTTP $code."
        }
    }
}

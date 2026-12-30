package com.reet.reetu2.voice

import android.content.Context
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.ai.GeminiKeyPool
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.security.SecretsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.Locale
import java.util.UUID

/**
 * Silent WAV -> text transcriber for [SpeechInput]'s on-device `AudioRecord` VAD pipeline.
 *
 * Completely bypasses Android's `SpeechRecognizer` UI/chimes whenever any Groq Whisper
 * or Gemini API key is configured:
 * 1) Groq Whisper (`whisper-large-v3-turbo`) — fastest low-latency bilingual Hindi/Hinglish/English STT.
 * 2) Gemini Audio (`gemini-3.5-flash-lite`, fallback `gemini-2.5-flash`) via pooled [GeminiKeyPool]
 *    keys (automatically rotates Key #1 -> Key #2 -> Key #3 on quota/429).
 */
object SilentSpeechTranscriber {

    sealed class Result {
        data class Text(val transcript: String, val provider: String) : Result()
        data object EmptyNoise : Result()
        data class Failure(val message: String) : Result()
    }

    private const val GROQ_STT_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
    private const val GROQ_STT_MODEL = "whisper-large-v3-turbo"
    private const val GEMINI_STT_PRIMARY_MODEL = "gemini-3.5-flash-lite"
    private const val GEMINI_STT_FALLBACK_MODEL = "gemini-3.5-flash"

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 18_000

    fun hasCloudSttCredentials(context: Context): Boolean {
        val secrets = SecretsStore(context.applicationContext)
        val groqKey = resolveGroqKey(secrets)
        if (groqKey.isNotBlank()) return true
        val geminiKeys = resolveGeminiKeys(context.applicationContext, secrets)
        return geminiKeys.isNotEmpty()
    }

    private fun resolveGroqKey(secrets: SecretsStore): String =
        secrets.get(SecretsStore.KEY_TRANSCRIPTION)
            .ifBlank { secrets.get(SecretsStore.KEY_GROQ) }
            .ifBlank { BuildConfig.PRESET_GROQ_KEY }
            .trim()

    private fun resolveGeminiKeys(context: Context, secrets: SecretsStore): List<String> {
        GeminiKeyPool.attach(context)
        return GeminiKeyPool.orderedKeySlots(
            rawPool = secrets.get(SecretsStore.KEY_GEMINI),
            presetKey = BuildConfig.PRESET_GEMINI_KEY,
            dailyBudgetPerKey = GeminiKeyPool.configuredBudgetPerKey,
        ).map { it.key }
    }

    suspend fun transcribeWav(
        context: Context,
        wavBytes: ByteArray,
        languageTag: String = "en-IN",
    ): Result = withContext(Dispatchers.IO) {
        if (wavBytes.size <= 44) return@withContext Result.EmptyNoise
        val appCtx = context.applicationContext
        val secrets = SecretsStore(appCtx)

        val errors = mutableListOf<String>()

        // 1. Fastest silent STT: Groq Whisper v3 Turbo (handles Hinglish, Hindi, English seamlessly)
        val groqKey = resolveGroqKey(secrets)
        if (groqKey.isNotBlank()) {
            when (val groqResult = transcribeWithGroq(groqKey, wavBytes, languageTag)) {
                is Result.Text -> return@withContext groqResult
                Result.EmptyNoise -> return@withContext Result.EmptyNoise
                is Result.Failure -> errors += groqResult.message
            }
        }

        // 2. Pooled Gemini Multimodal Audio (rotates Key #1 -> Key #2 -> Key #3 automatically)
        val geminiKeys = resolveGeminiKeys(appCtx, secrets)
        if (geminiKeys.isNotEmpty()) {
            for (key in geminiKeys) {
                for (model in listOf(GEMINI_STT_PRIMARY_MODEL, GEMINI_STT_FALLBACK_MODEL)) {
                    when (val gemResult = transcribeWithGemini(key, model, wavBytes, languageTag)) {
                        is Result.Text -> return@withContext gemResult
                        Result.EmptyNoise -> return@withContext Result.EmptyNoise
                        is Result.Failure -> {
                            errors += gemResult.message
                            if (GeminiKeyPool.isQuotaFailure(gemResult.message)) {
                                GeminiKeyPool.markQuotaExhausted(key, gemResult.message)
                                break // rotate to next pooled Gemini key immediately
                            }
                        }
                    }
                }
            }
        }

        val failureMessage = errors.lastOrNull().orEmpty().ifBlank { "No STT key configured." }
        GuardianLog.warning(
            component = GuardianComponent.STT,
            message = "Cloud speech-to-text failed",
            detail = "Attempts=${errors.size}; $failureMessage",
            voiceEngine = "Silent VAD STT",
            httpCode = com.reet.reetu2.monitor.GuardianSanitizer.extractHttpCode(failureMessage),
        )
        Result.Failure(failureMessage)
    }

    private fun transcribeWithGroq(
        apiKey: String,
        wavBytes: ByteArray,
        languageTag: String,
    ): Result {
        val boundary = "----ReetVad${UUID.randomUUID().toString().replace("-", "")}"
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(Charsets.UTF_8))

        w("--$boundary\r\n")
        w("Content-Disposition: form-data; name=\"model\"\r\n\r\n$GROQ_STT_MODEL\r\n")
        w("--$boundary\r\n")
        w("Content-Disposition: form-data; name=\"response_format\"\r\n\r\njson\r\n")

        // For Gujarati force 'gu' hint; for Hindi/Hinglish/en-IN keep auto + Hinglish prompt so app names stay crisp Latin.
        if (languageTag.equals("gu-IN", ignoreCase = true)) {
            w("--$boundary\r\n")
            w("Content-Disposition: form-data; name=\"language\"\r\n\r\ngu\r\n")
        }
        w("--$boundary\r\n")
        w(
            "Content-Disposition: form-data; name=\"prompt\"\r\n\r\n" +
                "Hey Reet, Hey Jarvis, Instagram, WhatsApp, Maps, YouTube, open karo, kholo, bhejo, call lagao, Hindi Hinglish English.\r\n",
        )
        w("--$boundary\r\n")
        w("Content-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\n")
        w("Content-Type: audio/wav\r\n\r\n")
        out.write(wavBytes)
        w("\r\n--$boundary--\r\n")

        val conn = (URL(GROQ_STT_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(out.toByteArray()) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            if (code !in 200..299) {
                return Result.Failure("Groq STT ($code): ${extractErrorMessage(body)}")
            }
            val clean = parseGroqTranscript(body)
            if (clean.isEmpty()) Result.EmptyNoise else Result.Text(clean, "groq-whisper")
        } catch (t: Throwable) {
            Result.Failure("Groq STT network error: ${t.message ?: "failed"}")
        } finally {
            conn.disconnect()
        }
    }

    private fun transcribeWithGemini(
        apiKey: String,
        modelId: String,
        wavBytes: ByteArray,
        languageTag: String,
    ): Result {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
        val b64 = Base64.getEncoder().encodeToString(wavBytes)
        val langNote = when {
            languageTag.equals("gu-IN", ignoreCase = true) -> "Gujarati, Hindi, Hinglish, or English"
            languageTag.equals("hi-IN", ignoreCase = true) -> "Hindi, Hinglish, or English"
            else -> "Hinglish, Hindi, or English"
        }
        val prompt = "Listen carefully to this short voice audio. Transcribe the exact spoken words verbatim " +
            "in natural $langNote. Keep names/apps clean (Hey Reet, Hey Jarvis, Instagram, Maps, WhatsApp). " +
            "Return ONLY the spoken words with zero quotes or commentary. " +
            "If there is only silence, breathing, or background noise, return EMPTY."

        val bodyJson = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put(
                            "parts",
                            JSONArray()
                                .put(
                                    JSONObject().put(
                                        "inline_data",
                                        JSONObject()
                                            .put("mime_type", "audio/wav")
                                            .put("data", b64),
                                    ),
                                )
                                .put(JSONObject().put("text", prompt)),
                        ),
                ),
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.0)
                    .put("maxOutputTokens", 128),
            )
            .toString()

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("Content-Type", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            if (code !in 200..299) {
                return Result.Failure("Gemini Audio ($code): ${extractErrorMessage(raw)}")
            }
            val tokens = extractGeminiUsageTokens(raw)
            if (tokens > 0L) GeminiKeyPool.recordUsage(apiKey, tokens)
            val clean = parseGeminiTranscript(raw)
            if (clean.isEmpty()) Result.EmptyNoise else Result.Text(clean, "gemini-audio")
        } catch (t: Throwable) {
            Result.Failure("Gemini Audio error: ${t.message ?: "failed"}")
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseGroqTranscript(jsonBody: String): String {
        val raw = runCatching { JSONObject(jsonBody).optString("text") }.getOrDefault("")
        return AudioVadEngine.filterHallucination(raw)
    }

    internal fun parseGeminiTranscript(jsonBody: String): String = runCatching {
        val root = JSONObject(jsonBody)
        val candidates = root.optJSONArray("candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            sb.append(part.optString("text"))
        }
        AudioVadEngine.filterHallucination(sb.toString())
    }.getOrDefault("")

    internal fun extractGeminiUsageTokens(jsonBody: String): Long = runCatching {
        val meta = JSONObject(jsonBody).optJSONObject("usageMetadata") ?: return 0L
        meta.optLong("totalTokenCount", 0L).takeIf { it > 0L }
            ?: (meta.optLong("promptTokenCount", 0L) + meta.optLong("candidatesTokenCount", 0L))
    }.getOrDefault(0L)

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return "HTTP error"
        return runCatching {
            val root = JSONObject(body)
            val err = root.optJSONObject("error")
            err?.optString("message").orEmpty()
                .ifBlank { root.optString("message") }
                .ifBlank { body.take(160) }
        }.getOrDefault(body.take(160))
    }
}

package com.reet.reetu2.voice

import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.TtsProviderType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/**
 * Pure-Kotlin helpers for ElevenLabs & Free Neural Hindi+English TTS synthesis,
 * kept free of Android framework calls for fast JVM unit testing.
 */
object NeuralTtsUtils {

    val EDGE_FEMALE_VOICES: List<Pair<String, String>> = listOf(
        "hi-IN-SwaraNeural - hi-IN (Female)" to "Swara · Hindi + Hinglish Female (Free)",
        "en-IN-NeerjaExpressiveNeural - en-IN (Female)" to "Neerja Expressive · Indian English Female (Free)",
        "en-IN-NeerjaNeural - en-IN (Female)" to "Neerja · Indian English Female (Free)",
    )

    val ELEVENLABS_FEMALE_VOICES: List<Pair<String, String>> = listOf(
        "cjdvj1xfq4kI74qe4wz1" to "Nehal · Hindi Female (Multilingual v2)",
        "JNaMjd7t4u3EhgkVknn3" to "Janvi · Hindi Conversational Female",
        "cgSgspJ2msm6clMCkdW9" to "Jessica · Warm Playful Female",
        "EXAVITQu4vr4xnSDxMaL" to "Sarah · Soft Calm Female",
    )

    fun edgeVoiceLabel(value: String): String =
        EDGE_FEMALE_VOICES.firstOrNull { it.first == value }?.second ?: value.ifBlank { "Swara (Free)" }

    fun elevenLabsVoiceLabel(voiceId: String): String =
        ELEVENLABS_FEMALE_VOICES.firstOrNull { it.first == voiceId }?.second
            ?: voiceId.ifBlank { "Nehal" }

    fun ratePercentFromSpeed(speed: Float): Int =
        ((speed.coerceIn(0.6f, 1.6f) - 1.0f) * 100f).roundToInt().coerceIn(-40, 60)

    /** Cleans markdown, action logs, and memory footers so TTS reads spoken words naturally. */
    fun prepareSpeechText(rawText: String, maxChars: Int = 750): String {
        val withoutFooters = PhoneActionProtocol.stripControlTagsForDisplay(rawText)
            .substringBefore("**Phone Actions**")
            .substringBefore("**Sources**")
            .replace(Regex("""_Saved to memory:[^\n]*_"""), "")
        val clean = withoutFooters
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), " ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("[*_`#>|~✓⚠✕●]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.length <= maxChars) return clean
        val cut = clean.take(maxChars)
        val stop = maxOf(cut.lastIndexOf('।'), cut.lastIndexOf('.'), cut.lastIndexOf('!'), cut.lastIndexOf('?'))
        return if (stop > maxChars / 2) cut.substring(0, stop + 1).trim() else cut.trim()
    }

    /** Extracts the generated MP3 download URL from an Edge-TTS Gradio SSE response. */
    fun extractGradioFileUrl(sseBody: String): String? {
        val urlRegex = Regex(""""url"\s*:\s*"(https://[^"]+\.(?:mp3|wav))"""")
        return urlRegex.find(sseBody)?.groupValues?.getOrNull(1)
    }
}

/** Downloads real female Hindi+English MP3 speech audio from ElevenLabs or free Edge Neural TTS. */
internal object NeuralTtsClient {

    private const val EDGE_GRADIO_ENDPOINT = "https://innoai-edge-tts-text-to-speech.hf.space/gradio_api/call/tts_interface"
    private const val ELEVENLABS_BASE = "https://api.elevenlabs.io/v1/text-to-speech"

    suspend fun synthesizeToMp3File(
        cacheDir: File,
        text: String,
        settings: AppSettings,
        elevenLabsKey: String,
    ): File = when (settings.ttsProvider) {
        TtsProviderType.ELEVENLABS -> synthesizeElevenLabs(
            cacheDir = cacheDir,
            text = text,
            voiceId = settings.elevenLabsVoiceId.ifBlank { "cjdvj1xfq4kI74qe4wz1" },
            modelId = settings.elevenLabsModel.ifBlank { "eleven_multilingual_v2" },
            apiKey = elevenLabsKey,
        )
        TtsProviderType.EDGE_FREE -> synthesizeEdgeFree(
            cacheDir = cacheDir,
            text = text,
            voice = settings.edgeVoice.ifBlank { NeuralTtsUtils.EDGE_FEMALE_VOICES.first().first },
            ratePercent = NeuralTtsUtils.ratePercentFromSpeed(settings.voiceSpeed),
        )
        TtsProviderType.DEVICE -> error("Device TTS does not synthesize remote MP3 files.")
    }

    private suspend fun synthesizeElevenLabs(
        cacheDir: File,
        text: String,
        voiceId: String,
        modelId: String,
        apiKey: String,
    ): File = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        require(key.isNotEmpty()) {
            "Add your free ElevenLabs API key in Settings → Voice, or switch to Free Neural Voice."
        }
        val url = "$ELEVENLABS_BASE/${voiceId.trim()}?output_format=mp3_44100_128"
        val body = JSONObject()
            .put("text", text)
            .put("model_id", modelId)
            .put(
                "voice_settings",
                JSONObject()
                    .put("stability", 0.45)
                    .put("similarity_boost", 0.80)
                    .put("style", 0.35),
            )
            .toString()

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 25_000
            doOutput = true
            setRequestProperty("xi-api-key", key)
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "audio/mpeg")
        }
        val cancelHook = currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { conn.disconnect() } }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val msg = runCatching {
                    JSONObject(err).optJSONObject("detail")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw IllegalStateException(
                    "ElevenLabs returned HTTP $code. ${msg.ifBlank { err.take(160) }}".trim(),
                )
            }
            val audioBytes = conn.inputStream.use { it.readBytes() }
            require(audioBytes.size > 128) { "ElevenLabs returned empty audio." }
            writeTempMp3(cacheDir, audioBytes)
        } catch (c: CancellationException) {
            throw c
        } finally {
            cancelHook?.dispose()
            conn.disconnect()
        }
    }

    private suspend fun synthesizeEdgeFree(
        cacheDir: File,
        text: String,
        voice: String,
        ratePercent: Int,
    ): File = withContext(Dispatchers.IO) {
        val payload = JSONObject().put(
            "data",
            JSONArray()
                .put(text)
                .put(voice)
                .put(ratePercent)
                .put(0),
        ).toString()

        val postConn = (URL(EDGE_GRADIO_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("User-Agent", "Reetu2.0/2.0")
        }
        val cancelPost = currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { postConn.disconnect() } }
        val eventId = try {
            postConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (postConn.responseCode !in 200..299) {
                throw IllegalStateException("Free Neural TTS HTTP ${postConn.responseCode}")
            }
            val resp = postConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(resp).optString("event_id")
        } finally {
            cancelPost?.dispose()
            postConn.disconnect()
        }
        require(eventId.isNotBlank()) { "Free Neural TTS did not return an event id." }

        val sseConn = (URL("$EDGE_GRADIO_ENDPOINT/$eventId").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("User-Agent", "Reetu2.0/2.0")
        }
        val cancelSse = currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { sseConn.disconnect() } }
        val sseBody = try {
            if (sseConn.responseCode !in 200..299) {
                throw IllegalStateException("Free Neural TTS stream HTTP ${sseConn.responseCode}")
            }
            sseConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            cancelSse?.dispose()
            sseConn.disconnect()
        }

        val fileUrl = NeuralTtsUtils.extractGradioFileUrl(sseBody)
            ?: throw IllegalStateException("Free Neural TTS returned no audio URL.")

        val dlConn = (URL(fileUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "Reetu2.0/2.0")
        }
        val cancelDl = currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { dlConn.disconnect() } }
        try {
            if (dlConn.responseCode !in 200..299) {
                throw IllegalStateException("Audio download HTTP ${dlConn.responseCode}")
            }
            val audioBytes = dlConn.inputStream.use { it.readBytes() }
            require(audioBytes.size > 128) { "Empty MP3 downloaded." }
            writeTempMp3(cacheDir, audioBytes)
        } finally {
            cancelDl?.dispose()
            dlConn.disconnect()
        }
    }

    private fun writeTempMp3(cacheDir: File, bytes: ByteArray): File {
        val dir = File(cacheDir, "tts").apply { mkdirs() }
        val out = File(dir, "reetu_voice_${System.currentTimeMillis()}.mp3")
        out.writeBytes(bytes)
        return out
    }
}

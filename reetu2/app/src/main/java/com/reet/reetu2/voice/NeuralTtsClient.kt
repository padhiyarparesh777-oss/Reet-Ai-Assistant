package com.reet.reetu2.voice

import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.FISH_AUDIO_DEFAULT_MODEL
import com.reet.reetu2.core.FISH_AUDIO_DEFAULT_REFERENCE_ID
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
 * Pure-Kotlin helpers for ElevenLabs, Fish Audio & Free Pro Female Voice (Edge neural)
 * Hindi+English TTS synthesis, kept free of Android framework calls for fast JVM unit testing.
 */
object NeuralTtsUtils {

    val EDGE_FEMALE_VOICES: List<Pair<String, String>> = listOf(
        "hi-IN-SwaraNeural - hi-IN (Female)" to "Swara · Professional Hindi + Hinglish Female (Free)",
        "en-IN-NeerjaNeural - en-IN (Female)" to "Neerja · Professional Indian English Female (Free)",
        "en-IN-NeerjaExpressiveNeural - en-IN (Female)" to "Neerja Expressive · Warm Indian English Female (Free)",
        "en-US-AriaNeural - en-US (Female)" to "Aria · Natural US English Female (Free)",
        "en-US-JennyNeural - en-US (Female)" to "Jenny · Professional US English Female (Free)",
        "en-GB-HollieNeural - en-GB (Female)" to "Hollie · Natural UK English Female (Free)",
    )

    val EDGE_JARVIS_VOICES: List<Pair<String, String>> = listOf(
        "en-IN-PrabhatNeural - en-IN (Male)" to "Prabhat · Natural Indian English Male (Free)",
        "en-US-AndrewMultilingualNeural - en-US (Male)" to "Andrew · Warm Hindi + English Male (Free)",
        "hi-IN-MadhurNeural - hi-IN (Male)" to "Madhur · Natural Hindi + Hinglish Male (Free)",
        "en-US-BrianMultilingualNeural - en-US (Male)" to "Brian · Calm Expressive Male (Free)",
        "en-US-GuyNeural - en-US (Male)" to "Guy · Composed Tactical English Male (Free)",
    )

    val ALL_EDGE_VOICES: List<Pair<String, String>> = EDGE_FEMALE_VOICES + EDGE_JARVIS_VOICES

    fun edgeVoicesFor(agentId: AgentId): List<Pair<String, String>> =
        if (agentId == AgentId.JARVIS) EDGE_JARVIS_VOICES + EDGE_FEMALE_VOICES
        else EDGE_FEMALE_VOICES + EDGE_JARVIS_VOICES

    val ELEVENLABS_FEMALE_VOICES: List<Pair<String, String>> = listOf(
        "cjdvj1xfq4kI74qe4wz1" to "Nehal · Professional Hindi Female (Multilingual v2)",
        "JNaMjd7t4u3EhgkVknn3" to "Janvi · Conversational Hindi Female",
        "cgSgspJ2msm6clMCkdW9" to "Jessica · Warm Friendly Female",
        "EXAVITQu4vr4xnSDxMaL" to "Sarah · Calm Clear Female",
    )

    fun edgeVoiceLabel(value: String): String =
        ALL_EDGE_VOICES.firstOrNull { it.first == value }?.second
            ?: value.ifBlank { EDGE_FEMALE_VOICES.first().second }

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

    const val FISH_AUDIO_ENDPOINT = "https://api.fish.audio/v1/tts"

    fun fishAudioModelOrDefault(model: String): String =
        model.trim().ifBlank { FISH_AUDIO_DEFAULT_MODEL }

    fun fishAudioReferenceOrDefault(referenceId: String): String =
        referenceId.trim().ifBlank { FISH_AUDIO_DEFAULT_REFERENCE_ID }

    fun fishAudioPayload(text: String, referenceId: String): String =
        "{\"text\":${jsonString(text)},\"reference_id\":${jsonString(fishAudioReferenceOrDefault(referenceId))},\"format\":\"mp3\"}"

    fun fishAudioHeaders(apiKey: String, modelId: String): Map<String, String> = linkedMapOf(
        "Authorization" to "Bearer ${apiKey.trim()}",
        "Content-Type" to "application/json",
        "Accept" to "audio/mpeg",
        "model" to fishAudioModelOrDefault(modelId),
    )

    fun looksLikeMp3(contentType: String?, bytes: ByteArray): Boolean {
        if (bytes.size >= 3 &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()
        ) return true
        if (bytes.size >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xE0) == 0xE0
        ) return true
        if (bytes.isEmpty()) return false
        val first = bytes[0].toInt().toChar()
        if (first == '{' || first == '[' || first == '<') return false
        return contentType?.trim()?.startsWith("audio/", ignoreCase = true) == true
    }

    /**
     * Providers to retry after [primary] fails. Free Pro Female Voice stays the shared
     * free fallback; ElevenLabs is used only when a key is available.
     */
    fun fallbackProviders(
        primary: TtsProviderType,
        hasElevenLabsKey: Boolean,
    ): List<TtsProviderType> = when (primary) {
        TtsProviderType.EDGE_FREE ->
            if (hasElevenLabsKey) listOf(TtsProviderType.ELEVENLABS) else emptyList()
        TtsProviderType.ELEVENLABS -> emptyList()
        TtsProviderType.FISH_AUDIO -> buildList {
            add(TtsProviderType.EDGE_FREE)
            if (hasElevenLabsKey) add(TtsProviderType.ELEVENLABS)
        }
    }

    fun friendlyTtsError(error: Throwable): String {
        val raw = error.message?.trim().orEmpty()
        val mentionsFish = raw.contains("Fish Audio", ignoreCase = true)
        val mentionsEleven = raw.contains("ElevenLabs", ignoreCase = true)
        val mentionsEdge = raw.contains("Free Pro Female Voice", ignoreCase = true) ||
            raw.contains("Free Girl Voice", ignoreCase = true) ||
            raw.contains("Audio download", ignoreCase = true) ||
            raw.contains("Empty MP3", ignoreCase = true) ||
            raw.contains("Free Neural", ignoreCase = true)
        return when {
            raw.startsWith("Add your ElevenLabs") -> raw
            raw.startsWith("Add your Fish Audio") -> raw
            mentionsFish && (mentionsEdge || mentionsEleven) ->
                "Voice audio nahi mila — internet check karo ya Settings → Voice me doosri female voice chuno."
            mentionsFish ->
                "Fish Audio voice abhi online nahi hai — internet check karo ya Settings → Voice me Free Pro Female Voice chuno."
            mentionsEleven && !mentionsEdge -> raw
            mentionsEdge ->
                "Free Pro Female Voice abhi online nahi hai — internet check karo ya Settings → Voice me ElevenLabs voice chuno."
            else -> "Voice audio nahi mila — internet check karo ya Settings → Voice me doosri female voice chuno."
        }
    }

    private fun jsonString(value: String): String = buildString(value.length + 16) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }
}

/** Downloads real neural Hindi+English MP3 speech audio from ElevenLabs, Fish Audio or Edge Neural TTS (Direct WS primary + HF fallback). */
internal object NeuralTtsClient {

    data class SynthesizedAudio(
        val file: File,
        val nativeProsodyApplied: Boolean = false,
    )

    private const val EDGE_GRADIO_ENDPOINT = "https://innoai-edge-tts-text-to-speech.hf.space/gradio_api/call/tts_interface"
    private const val ELEVENLABS_BASE = "https://api.elevenlabs.io/v1/text-to-speech"

    suspend fun synthesizeToMp3Result(
        cacheDir: File,
        text: String,
        settings: AppSettings,
        elevenLabsKey: String = "",
        fishAudioKey: String = "",
    ): SynthesizedAudio = when (settings.ttsProvider) {
        TtsProviderType.ELEVENLABS -> SynthesizedAudio(
            file = synthesizeElevenLabs(
                cacheDir = cacheDir,
                text = text,
                voiceId = settings.elevenLabsVoiceId.ifBlank { "cjdvj1xfq4kI74qe4wz1" },
                modelId = settings.elevenLabsModel.ifBlank { "eleven_multilingual_v2" },
                apiKey = elevenLabsKey,
            ),
            nativeProsodyApplied = false,
        )
        TtsProviderType.EDGE_FREE -> synthesizeEdgeFreeWithProsody(
            cacheDir = cacheDir,
            text = text,
            voice = settings.edgeVoice.ifBlank { NeuralTtsUtils.EDGE_FEMALE_VOICES.first().first },
            ratePercent = NeuralTtsUtils.ratePercentFromSpeed(settings.voiceSpeed),
            pitch = settings.voicePitch,
        )
        TtsProviderType.FISH_AUDIO -> SynthesizedAudio(
            file = synthesizeFishAudio(
                cacheDir = cacheDir,
                text = text,
                referenceId = NeuralTtsUtils.fishAudioReferenceOrDefault(settings.fishAudioReferenceId),
                modelId = NeuralTtsUtils.fishAudioModelOrDefault(settings.fishAudioModel),
                apiKey = fishAudioKey,
            ),
            nativeProsodyApplied = false,
        )
    }

    suspend fun synthesizeToMp3File(
        cacheDir: File,
        text: String,
        settings: AppSettings,
        elevenLabsKey: String = "",
        fishAudioKey: String = "",
    ): File = synthesizeToMp3Result(cacheDir, text, settings, elevenLabsKey, fishAudioKey).file

    private suspend fun synthesizeElevenLabs(
        cacheDir: File,
        text: String,
        voiceId: String,
        modelId: String,
        apiKey: String,
    ): File = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        require(key.isNotEmpty()) {
            "Add your ElevenLabs API key in Settings → Voice, or switch to Free Pro Female Voice."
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

    private suspend fun synthesizeEdgeFreeWithProsody(
        cacheDir: File,
        text: String,
        voice: String,
        ratePercent: Int,
        pitch: Float,
    ): SynthesizedAudio {
        // Primary: direct Microsoft Edge Neural WebSocket (~0.35s-1.2s, native neural pitch & rate).
        val directResult = try {
            val dir = File(cacheDir, "tts").apply { mkdirs() }
            SynthesizedAudio(
                file = EdgeDirectTtsClient.synthesizeToMp3File(
                    cacheDir = dir,
                    text = text,
                    voice = voice,
                    ratePercent = ratePercent,
                    pitch = pitch,
                ),
                nativeProsodyApplied = true,
            )
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            null
        }
        if (directResult != null) return directResult

        // Fallback: Hugging Face Edge-TTS Space.
        return SynthesizedAudio(
            file = synthesizeEdgeGradioFallback(cacheDir, text, voice, ratePercent),
            nativeProsodyApplied = false,
        )
    }

    private suspend fun synthesizeEdgeGradioFallback(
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
            connectTimeout = 7_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("User-Agent", "Reetu2.0/2.0")
        }
        val cancelPost = currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { postConn.disconnect() } }
        val eventId = try {
            postConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (postConn.responseCode !in 200..299) {
                throw IllegalStateException("Free Pro Female Voice HTTP ${postConn.responseCode}")
            }
            val resp = postConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(resp).optString("event_id")
        } finally {
            cancelPost?.dispose()
            postConn.disconnect()
        }
        require(eventId.isNotBlank()) { "Free Pro Female Voice did not return an event id." }

        val sseConn = (URL("$EDGE_GRADIO_ENDPOINT/$eventId").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 14_000
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("User-Agent", "Reetu2.0/2.0")
        }
        val cancelSse = currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { sseConn.disconnect() } }
        val sseBody = try {
            if (sseConn.responseCode !in 200..299) {
                throw IllegalStateException("Free Pro Female Voice stream HTTP ${sseConn.responseCode}")
            }
            sseConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            cancelSse?.dispose()
            sseConn.disconnect()
        }

        val fileUrl = NeuralTtsUtils.extractGradioFileUrl(sseBody)
            ?: throw IllegalStateException("Free Pro Female Voice returned no audio URL.")

        val dlConn = (URL(fileUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 10_000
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

    private suspend fun synthesizeFishAudio(
        cacheDir: File,
        text: String,
        referenceId: String,
        modelId: String,
        apiKey: String,
    ): File = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        require(key.isNotEmpty()) {
            "Add your Fish Audio API key in Settings → Voice, or switch to Free Pro Female Voice."
        }
        val body = NeuralTtsUtils.fishAudioPayload(text, referenceId)
        val headers = NeuralTtsUtils.fishAudioHeaders(key, modelId)
        val conn = (URL(NeuralTtsUtils.FISH_AUDIO_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 40_000
            doOutput = true
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
            setRequestProperty("User-Agent", "Reetu2.0/2.0")
        }
        val cancelHook = currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { conn.disconnect() } }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val detail = fishApiError(err).ifBlank { "Request failed." }
                throw IllegalStateException("Fish Audio returned HTTP $code. $detail")
            }
            val contentType = conn.contentType
            val audioBytes = conn.inputStream.use { it.readBytes() }
            if (audioBytes.size <= 128) {
                val textBody = String(audioBytes, Charsets.UTF_8)
                val detail = if (textBody.trimStart().startsWith("{")) fishApiError(textBody) else ""
                throw IllegalStateException(
                    if (detail.isNotBlank()) {
                        "Fish Audio returned error: $detail"
                    } else {
                        "Fish Audio returned empty audio."
                    },
                )
            }
            if (!NeuralTtsUtils.looksLikeMp3(contentType, audioBytes)) {
                val detail = fishApiError(String(audioBytes, Charsets.UTF_8))
                val fallbackDetail = if (detail.isNotBlank()) {
                    detail
                } else {
                    val type = contentType.orEmpty().ifBlank { "unknown" }
                    "Unexpected content type $type."
                }
                throw IllegalStateException("Fish Audio returned non-audio response. $fallbackDetail")
            }
            writeTempMp3(cacheDir, audioBytes)
        } catch (c: CancellationException) {
            throw c
        } finally {
            cancelHook?.dispose()
            conn.disconnect()
        }
    }

    private fun fishApiError(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = runCatching {
            val obj = JSONObject(trimmed)
            listOf("message", "error", "detail", "msg")
                .asSequence()
                .map { it to obj.optString(it).trim() }
                .firstOrNull { (_, value) -> value.isNotEmpty() && value != "null" }
                ?.second
                .orEmpty()
        }.getOrDefault("")
        return parsed.ifBlank { trimmed.take(180) }
    }

    private fun writeTempMp3(cacheDir: File, bytes: ByteArray): File {
        val dir = File(cacheDir, "tts").apply { mkdirs() }
        val out = File(dir, "reetu_voice_${System.currentTimeMillis()}.mp3")
        out.writeBytes(bytes)
        return out
    }
}

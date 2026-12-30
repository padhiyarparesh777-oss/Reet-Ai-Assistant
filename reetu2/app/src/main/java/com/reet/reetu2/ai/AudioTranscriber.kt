package com.reet.reetu2.ai

import android.content.Context
import android.net.Uri
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.Attachment
import com.reet.reetu2.core.TranscriptionProviderType
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.monitor.GuardianSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

sealed class TranscriptionOutcome {
    data class Success(val text: String) : TranscriptionOutcome()
    data class NotConfigured(val message: String) : TranscriptionOutcome()
    data class Failure(val message: String) : TranscriptionOutcome()
}

/**
 * Audio-to-text transcription via OpenAI Whisper or a compatible `/audio/transcriptions`
 * endpoint. Nothing is simulated: when unconfigured, returns [TranscriptionOutcome.NotConfigured].
 */
class AudioTranscriber(private val providers: ProviderRepository) {

    fun isConfigured(settings: AppSettings): Boolean = when (settings.transcriptionProvider) {
        TranscriptionProviderType.NONE -> false
        TranscriptionProviderType.OPENAI -> providers.transcriptionKey().isNotBlank()
        TranscriptionProviderType.GROQ ->
            providers.transcriptionKey().isNotBlank() || providers.groqKey().isNotBlank()
        TranscriptionProviderType.CUSTOM -> settings.transcriptionEndpoint.isNotBlank()
    }

    suspend fun transcribe(
        context: Context,
        settings: AppSettings,
        attachment: Attachment,
    ): TranscriptionOutcome = withContext(Dispatchers.IO) {
        val provider = settings.transcriptionProvider
        val endpoint = when (provider) {
            TranscriptionProviderType.NONE -> return@withContext TranscriptionOutcome.NotConfigured(
                "Audio transcription is not configured. Set it up in Settings → Voice & Gemini Live → Voice, Gemini Live & Speech (long-press Advanced for transcription).",
            )
            TranscriptionProviderType.OPENAI ->
                settings.transcriptionEndpoint.trim().ifBlank { DEFAULT_OPENAI_ENDPOINT }
            TranscriptionProviderType.GROQ ->
                settings.transcriptionEndpoint.trim().ifBlank { DEFAULT_GROQ_ENDPOINT }
            TranscriptionProviderType.CUSTOM -> settings.transcriptionEndpoint.trim()
        }
        if (endpoint.isBlank()) {
            return@withContext TranscriptionOutcome.NotConfigured(
                "Custom transcription endpoint is empty. Set it in Settings → Voice & Gemini Live → Voice, Gemini Live & Speech (long-press Advanced for transcription).",
            )
        }
        val key = when (provider) {
            TranscriptionProviderType.GROQ -> providers.transcriptionKey().ifBlank { providers.groqKey() }
            else -> providers.transcriptionKey()
        }
        if ((provider == TranscriptionProviderType.OPENAI || provider == TranscriptionProviderType.GROQ) &&
            key.isBlank()
        ) {
            return@withContext TranscriptionOutcome.NotConfigured(
                "${provider.label} key missing. Add it in Settings → Voice & Gemini Live → Voice, Gemini Live & Speech (long-press Advanced for transcription).",
            )
        }

        val bytes = readAudioBytes(context, attachment.uri)
            ?: return@withContext transcriptionFailure("Could not read ${attachment.name}.")
        if (bytes.size > MAX_AUDIO_BYTES) {
            return@withContext transcriptionFailure("Audio file exceeds the 25 MB upload limit.")
        }

        val defaultModel = if (provider == TranscriptionProviderType.GROQ) DEFAULT_GROQ_MODEL else DEFAULT_MODEL
        val model = settings.transcriptionModel.trim().ifBlank { defaultModel }
        val boundary = "----ReetBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val payload = buildMultipartBody(
            boundary = boundary,
            fileName = attachment.name,
            mime = attachment.mime.ifBlank { "audio/mpeg" },
            audioBytes = bytes,
            model = model,
        )

        val connection = try {
            (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 180_000
                doOutput = true
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("Accept", "application/json")
                if (key.isNotBlank()) setRequestProperty("Authorization", "Bearer $key")
            }
        } catch (error: Exception) {
            return@withContext transcriptionFailure(
                "Could not reach transcription service: ${error.message ?: "network error"}",
            )
        }

        try {
            connection.outputStream.use { it.write(payload) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                return@withContext transcriptionFailure(
                    HttpSse.friendlyHttpError(code, body),
                    httpCode = code,
                )
            }
            val transcript = parseTranscript(body)
            if (transcript.isBlank()) {
                transcriptionFailure("Transcription returned empty text.")
            } else {
                TranscriptionOutcome.Success(transcript)
            }
        } catch (error: Exception) {
            transcriptionFailure("Transcription failed: ${error.message ?: "network error"}")
        } finally {
            connection.disconnect()
        }
    }

    private fun transcriptionFailure(message: String, httpCode: Int? = null): TranscriptionOutcome.Failure {
        GuardianLog.warning(
            component = GuardianComponent.STT,
            message = "Audio transcription failed",
            detail = message,
            httpCode = httpCode ?: GuardianSanitizer.extractHttpCode(message),
        )
        return TranscriptionOutcome.Failure(message)
    }

    private fun readAudioBytes(context: Context, uriString: String): ByteArray? = runCatching {
        when {
            uriString.startsWith("/") || uriString.startsWith("file://") ->
                File(uriString.removePrefix("file://")).takeIf { it.exists() }?.readBytes()
            else -> context.contentResolver.openInputStream(Uri.parse(uriString))?.use { it.readBytes() }
        }
    }.getOrNull()

    private fun buildMultipartBody(
        boundary: String,
        fileName: String,
        mime: String,
        audioBytes: ByteArray,
        model: String,
    ): ByteArray {
        val safeName = sanitizeHeaderValue(fileName).ifBlank { "audio.m4a" }
        val safeMime = sanitizeHeaderValue(mime).ifBlank { "audio/mpeg" }
        val out = ByteArrayOutputStream()
        fun writeStr(s: String) = out.write(s.toByteArray(Charsets.UTF_8))

        writeStr("--$boundary\r\n")
        writeStr("Content-Disposition: form-data; name=\"model\"\r\n\r\n")
        writeStr("$model\r\n")

        writeStr("--$boundary\r\n")
        writeStr("Content-Disposition: form-data; name=\"file\"; filename=\"$safeName\"\r\n")
        writeStr("Content-Type: $safeMime\r\n\r\n")
        out.write(audioBytes)
        writeStr("\r\n--$boundary--\r\n")
        return out.toByteArray()
    }

    companion object {
        private const val DEFAULT_OPENAI_ENDPOINT = "https://api.openai.com/v1/audio/transcriptions"
        private const val DEFAULT_GROQ_ENDPOINT = "https://api.groq.com/openai/v1/audio/transcriptions"
        private const val DEFAULT_MODEL = "whisper-1"
        private const val DEFAULT_GROQ_MODEL = "whisper-large-v3-turbo"
        private const val MAX_AUDIO_BYTES = 25 * 1024 * 1024

        internal fun sanitizeHeaderValue(value: String): String =
            value.replace(Regex("""["\r\n]"""), "_").trim()

        internal fun parseTranscript(body: String): String {
            if (body.isBlank()) return ""
            return runCatching {
                val json = JSONObject(body)
                json.nonNullString("text").ifBlank { json.nonNullString("transcript") }.trim()
            }.getOrDefault("")
        }
    }
}

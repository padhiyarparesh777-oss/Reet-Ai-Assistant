package com.reet.reetu2.voice

import com.reet.reetu2.core.AgentId
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

data class VoxCpmServerHealth(
    val ok: Boolean,
    val modelId: String,
    val sampleRate: Int,
    val streaming: Boolean,
    val latencyMs: Long,
    val transportLabel: String,
    val error: String? = null,
)

data class VoxCpmSynthesisStats(
    val firstAudioMs: Long,
    val totalMs: Long,
    val audioDurationMs: Long,
    val sampleRate: Int,
    val chunks: Int,
    val transport: String,
)

class VoxCpmException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Pure JVM + Android HTTP/Streaming client for OpenBMB/VoxCPM.
 *
 * Automatically speaks both:
 * 1) Reet AI's `voxcpm_server.py` (streamed `VCPM` PCM16 @ 48 kHz over HTTP chunked encoding
 *    with WAV `/v1/tts` fallback), and
 * 2) Hugging Face Gradio Spaces (`*.hf.space`) hosting `OpenBMB/VoxCPM` (`app.py`).
 */
object VoxCpmClient {

    private const val STREAM_MAGIC = "VCPM"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 60_000

    fun normalizeServerUrl(raw: String): String {
        var u = raw.trim()
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://", ignoreCase = true) && !u.startsWith("https://", ignoreCase = true)) {
            val isLocal = u.startsWith("127.") ||
                u.startsWith("localhost") ||
                u.startsWith("10.") ||
                u.startsWith("192.168.") ||
                u.startsWith("172.")
            u = (if (isLocal) "http://" else "https://") + u
        }
        u = u.trimEnd('/')
        for (suffix in listOf("/gradio_api/info", "/gradio_api/call/generate", "/gradio_api", "/v1/tts/stream", "/v1/tts", "/health")) {
            if (u.endsWith(suffix, ignoreCase = true)) {
                u = u.removeSuffix(suffix).trimEnd('/')
            }
        }
        return u
    }

    fun isGradioSpaceUrl(normalizedUrl: String): Boolean =
        normalizedUrl.contains(".hf.space", ignoreCase = true) ||
            gradioDetectedHosts.contains(normalizedUrl)

    fun checkHealth(rawServerUrl: String, apiToken: String = ""): VoxCpmServerHealth {
        val base = normalizeServerUrl(rawServerUrl)
        if (base.isEmpty()) {
            return VoxCpmServerHealth(
                ok = false,
                modelId = "",
                sampleRate = 0,
                streaming = false,
                latencyMs = 0L,
                transportLabel = "Not configured",
                error = "Enter your VoxCPM server or private Hugging Face Space URL first.",
            )
        }
        val t0 = System.nanoTime()
        val isGradio = isGradioSpaceUrl(base)
        if (isGradio) {
            return checkGradioHealth(base, apiToken, t0)
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = openConnection("$base/health", method = "GET", apiToken = apiToken, timeoutMs = 10_000)
            val code = conn.responseCode
            val body = readTextBody(if (code in 200..299) conn.inputStream else conn.errorStream)
            val elapsed = (System.nanoTime() - t0) / 1_000_000L
            if (code == 404) {
                conn.disconnect()
                conn = null
                return checkGradioHealth(base, apiToken, t0)
            }
            if (code !in 200..299) {
                VoxCpmServerHealth(
                    ok = false,
                    modelId = "",
                    sampleRate = 0,
                    streaming = false,
                    latencyMs = elapsed,
                    transportLabel = "VoxCPM Server",
                    error = friendlyHttpError(code, body),
                )
            } else {
                val json = JSONObject(body)
                VoxCpmServerHealth(
                    ok = json.optBoolean("ok", true) && json.optBoolean("ready", true),
                    modelId = json.optString("model", VoxCpmVoiceCatalog.DEFAULT_MODEL_ID),
                    sampleRate = json.optInt("sample_rate", VoxCpmVoiceCatalog.DEFAULT_SAMPLE_RATE),
                    streaming = json.optBoolean("streaming", true),
                    latencyMs = elapsed,
                    transportLabel = if (json.optBoolean("streaming", true)) "Direct PCM Stream" else "WAV HTTP",
                    error = null,
                )
            }
        } catch (t: Throwable) {
            val elapsed = (System.nanoTime() - t0) / 1_000_000L
            VoxCpmServerHealth(
                ok = false,
                modelId = "",
                sampleRate = 0,
                streaming = false,
                latencyMs = elapsed,
                transportLabel = "VoxCPM Server",
                error = t.message ?: "Unable to connect to $base",
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun checkGradioHealth(base: String, apiToken: String, startNs: Long): VoxCpmServerHealth {
        var conn: HttpURLConnection? = null
        return try {
            conn = openConnection("$base/gradio_api/info", method = "GET", apiToken = apiToken, timeoutMs = 10_000)
            val code = conn.responseCode
            val body = readTextBody(if (code in 200..299) conn.inputStream else conn.errorStream)
            val elapsed = (System.nanoTime() - startNs) / 1_000_000L
            if (code !in 200..299) {
                VoxCpmServerHealth(
                    ok = false,
                    modelId = "",
                    sampleRate = 0,
                    streaming = false,
                    latencyMs = elapsed,
                    transportLabel = "Gradio / VoxCPM",
                    error = friendlyHttpError(code, body),
                )
            } else {
                val hasGenerate = body.contains("/generate")
                if (hasGenerate) gradioDetectedHosts.add(base)
                VoxCpmServerHealth(
                    ok = hasGenerate,
                    modelId = "VoxCPM Gradio WebUI",
                    sampleRate = VoxCpmVoiceCatalog.DEFAULT_SAMPLE_RATE,
                    streaming = false,
                    latencyMs = elapsed,
                    transportLabel = "HF Gradio Space",
                    error = if (hasGenerate) null else "Server does not expose VoxCPM /generate endpoint.",
                )
            }
        } catch (t: Throwable) {
            val elapsed = (System.nanoTime() - startNs) / 1_000_000L
            VoxCpmServerHealth(
                ok = false,
                modelId = "",
                sampleRate = 0,
                streaming = false,
                latencyMs = elapsed,
                transportLabel = "HF Gradio Space",
                error = t.message ?: "Unable to connect to $base",
            )
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Synthesizes speech via OpenBMB/VoxCPM and emits 16-bit mono PCM chunks via [onPcmChunk].
     * Supports immediate cancellation via [shouldStop] + disconnecting active HTTP sockets.
     */
    fun streamSpeech(
        rawServerUrl: String,
        apiToken: String,
        text: String,
        agentId: AgentId,
        voiceId: String,
        controlInstruction: String,
        cfgValue: Float = VoxCpmVoiceCatalog.DEFAULT_CFG_VALUE,
        inferenceSteps: Int = VoxCpmVoiceCatalog.DEFAULT_INFERENCE_STEPS,
        normalizeText: Boolean = false,
        denoiseRef: Boolean = false,
        shouldStop: () -> Boolean = { false },
        onRegisterCancelable: (HttpURLConnection?) -> Unit = {},
        onPcmChunk: (ShortArray, Int) -> Unit,
    ): VoxCpmSynthesisStats {
        val base = normalizeServerUrl(rawServerUrl)
        if (base.isEmpty()) {
            throw VoxCpmException(
                "VoxCPM server URL not configured. Set your VoxCPM2 server or Space URL in Settings -> Voice & speech.",
            )
        }
        val enforcedVoice = VoxCpmVoiceCatalog.enforceVoiceForAgent(agentId, voiceId)
        val safeControl = VoxCpmVoiceCatalog.resolveControlInstruction(agentId, enforcedVoice.id, controlInstruction)
        val safeText = VoxCpmTextProcessor.prepareSpeechText(text)
        if (safeText.isBlank()) {
            throw VoxCpmException("Nothing to speak.")
        }

        return if (isGradioSpaceUrl(base)) {
            synthesiseViaGradio(
                base = base,
                apiToken = apiToken,
                text = safeText,
                controlInstruction = safeControl,
                cfgValue = cfgValue,
                inferenceSteps = inferenceSteps,
                normalizeText = normalizeText,
                denoiseRef = denoiseRef,
                shouldStop = shouldStop,
                onRegisterCancelable = onRegisterCancelable,
                onPcmChunk = onPcmChunk,
            )
        } else {
            synthesiseViaDirectServer(
                base = base,
                apiToken = apiToken,
                text = safeText,
                agentId = agentId,
                voiceId = enforcedVoice.id,
                controlInstruction = safeControl,
                cfgValue = cfgValue,
                inferenceSteps = inferenceSteps,
                normalizeText = normalizeText,
                denoiseRef = denoiseRef,
                shouldStop = shouldStop,
                onRegisterCancelable = onRegisterCancelable,
                onPcmChunk = onPcmChunk,
            )
        }
    }

    private fun synthesiseViaDirectServer(
        base: String,
        apiToken: String,
        text: String,
        agentId: AgentId,
        voiceId: String,
        controlInstruction: String,
        cfgValue: Float,
        inferenceSteps: Int,
        normalizeText: Boolean,
        denoiseRef: Boolean,
        shouldStop: () -> Boolean,
        onRegisterCancelable: (HttpURLConnection?) -> Unit,
        onPcmChunk: (ShortArray, Int) -> Unit,
    ): VoxCpmSynthesisStats {
        val t0 = System.nanoTime()
        val payload = JSONObject()
            .put("text", text)
            .put("agent", agentId.name)
            .put("voice", voiceId)
            .put("control_instruction", controlInstruction)
            .put("cfg_value", cfgValue.toDouble())
            .put("inference_timesteps", inferenceSteps.coerceIn(4, 30))
            .put("normalize", normalizeText)
            .put("denoise", denoiseRef)
            .toString()

        val conn = openConnection("$base/v1/tts/stream", method = "POST", apiToken = apiToken, timeoutMs = READ_TIMEOUT_MS)
        onRegisterCancelable(conn)
        try {
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code == 404) {
                conn.disconnect()
                return synthesiseViaWavEndpoint(
                    base = base,
                    apiToken = apiToken,
                    payload = payload,
                    text = text,
                    controlInstruction = controlInstruction,
                    cfgValue = cfgValue,
                    inferenceSteps = inferenceSteps,
                    normalizeText = normalizeText,
                    denoiseRef = denoiseRef,
                    startNs = t0,
                    shouldStop = shouldStop,
                    onRegisterCancelable = onRegisterCancelable,
                    onPcmChunk = onPcmChunk,
                )
            }
            if (code !in 200..299) {
                val err = readTextBody(conn.errorStream)
                throw VoxCpmException(friendlyHttpError(code, err))
            }

            val input = BufferedInputStream(conn.inputStream, 8192)
            val header = readExact(input, 8)
            val magic = String(header, 0, 4, Charsets.US_ASCII)
            if (magic == "RIFF") {
                val rest = input.readBytes()
                val fullWav = header + rest
                val decoded = decodeWavPcm16(fullWav)
                val firstMs = (System.nanoTime() - t0) / 1_000_000L
                val totalMs = firstMs
                if (!shouldStop()) {
                    emitInSlices(decoded.pcm, decoded.sampleRate, shouldStop, onPcmChunk)
                }
                return VoxCpmSynthesisStats(
                    firstAudioMs = firstMs,
                    totalMs = totalMs,
                    audioDurationMs = (decoded.pcm.size * 1000L) / decoded.sampleRate.toLong(),
                    sampleRate = decoded.sampleRate,
                    chunks = 1,
                    transport = "wav",
                )
            }
            if (magic != STREAM_MAGIC) {
                throw VoxCpmException("Unexpected VoxCPM stream header '$magic'.")
            }

            val sampleRate = ByteBuffer.wrap(header, 4, 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .int
                .coerceIn(8_000, 96_000)

            var firstAudioMs = -1L
            var chunks = 0
            var totalSamples = 0L
            val buf = ByteArray(4096)
            var leftoverByte: Byte? = null

            while (!shouldStop()) {
                val read = input.read(buf)
                if (read < 0) break
                if (read == 0) continue

                val usableBytes: ByteArray
                val usableLen: Int
                val prev = leftoverByte
                if (prev != null) {
                    usableBytes = ByteArray(read + 1)
                    usableBytes[0] = prev
                    System.arraycopy(buf, 0, usableBytes, 1, read)
                    usableLen = read + 1
                    leftoverByte = null
                } else {
                    usableBytes = buf
                    usableLen = read
                }

                val evenLen = (usableLen / 2) * 2
                if (usableLen > evenLen) {
                    leftoverByte = usableBytes[evenLen]
                }
                val sampleCount = evenLen / 2
                if (sampleCount > 0) {
                    val shorts = ShortArray(sampleCount)
                    val bb = ByteBuffer.wrap(usableBytes, 0, evenLen).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until sampleCount) {
                        shorts[i] = bb.short
                    }
                    if (firstAudioMs < 0L) {
                        firstAudioMs = (System.nanoTime() - t0) / 1_000_000L
                    }
                    chunks++
                    totalSamples += sampleCount
                    onPcmChunk(shorts, sampleRate)
                }
            }

            val totalMs = (System.nanoTime() - t0) / 1_000_000L
            val audioMs = (totalSamples * 1000L) / sampleRate.toLong()
            return VoxCpmSynthesisStats(
                firstAudioMs = if (firstAudioMs >= 0L) firstAudioMs else totalMs,
                totalMs = totalMs,
                audioDurationMs = audioMs,
                sampleRate = sampleRate,
                chunks = chunks,
                transport = "stream",
            )
        } finally {
            onRegisterCancelable(null)
            conn.disconnect()
        }
    }

    private fun synthesiseViaWavEndpoint(
        base: String,
        apiToken: String,
        payload: String,
        text: String,
        controlInstruction: String,
        cfgValue: Float,
        inferenceSteps: Int,
        normalizeText: Boolean,
        denoiseRef: Boolean,
        startNs: Long,
        shouldStop: () -> Boolean,
        onRegisterCancelable: (HttpURLConnection?) -> Unit,
        onPcmChunk: (ShortArray, Int) -> Unit,
    ): VoxCpmSynthesisStats {
        val conn = openConnection("$base/v1/tts", method = "POST", apiToken = apiToken, timeoutMs = READ_TIMEOUT_MS)
        onRegisterCancelable(conn)
        return try {
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = readTextBody(conn.errorStream)
                conn.disconnect()
                if (code == 404) {
                    // Target may be OpenBMB/VoxCPM's Gradio app.py on a custom/Cloudflare tunnel domain.
                    val health = checkGradioHealth(base, apiToken, startNs)
                    if (health.ok) {
                        return synthesiseViaGradio(
                            base = base,
                            apiToken = apiToken,
                            text = text,
                            controlInstruction = controlInstruction,
                            cfgValue = cfgValue,
                            inferenceSteps = inferenceSteps,
                            normalizeText = normalizeText,
                            denoiseRef = denoiseRef,
                            shouldStop = shouldStop,
                            onRegisterCancelable = onRegisterCancelable,
                            onPcmChunk = onPcmChunk,
                        )
                    }
                }
                throw VoxCpmException(friendlyHttpError(code, errBody))
            }
            val wavBytes = conn.inputStream.use { it.readBytes() }
            val decoded = decodeWavPcm16(wavBytes)
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            val chunks = emitInSlices(decoded.pcm, decoded.sampleRate, shouldStop, onPcmChunk)
            VoxCpmSynthesisStats(
                firstAudioMs = elapsedMs,
                totalMs = elapsedMs,
                audioDurationMs = (decoded.pcm.size * 1000L) / decoded.sampleRate.toLong(),
                sampleRate = decoded.sampleRate,
                chunks = chunks,
                transport = "wav",
            )
        } finally {
            onRegisterCancelable(null)
            conn.disconnect()
        }
    }

    private fun synthesiseViaGradio(
        base: String,
        apiToken: String,
        text: String,
        controlInstruction: String,
        cfgValue: Float,
        inferenceSteps: Int,
        normalizeText: Boolean,
        denoiseRef: Boolean,
        shouldStop: () -> Boolean,
        onRegisterCancelable: (HttpURLConnection?) -> Unit,
        onPcmChunk: (ShortArray, Int) -> Unit,
    ): VoxCpmSynthesisStats {
        val t0 = System.nanoTime()
        val paramCount = detectGradioGenerateParamCount(base, apiToken)
        val dataArr = JSONArray()
            .put(text)
            .put(controlInstruction)
            .put(JSONObject.NULL)
            .put(false)
            .put("")
            .put(cfgValue.toDouble())
            .put(normalizeText)
            .put(denoiseRef)
        if (paramCount >= 10) {
            // OpenBMB/VoxCPM/app.py exposes 10 args including dit_steps and seed
            dataArr.put(inferenceSteps.coerceIn(4, 30))
            dataArr.put(-1)
        }
        val postBody = JSONObject().put("data", dataArr).toString()

        val callConn = openConnection(
            "$base/gradio_api/call/generate",
            method = "POST",
            apiToken = apiToken,
            timeoutMs = READ_TIMEOUT_MS,
        )
        onRegisterCancelable(callConn)
        val eventId: String
        try {
            callConn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            callConn.doOutput = true
            callConn.outputStream.use { it.write(postBody.toByteArray(Charsets.UTF_8)) }
            val code = callConn.responseCode
            val body = readTextBody(if (code in 200..299) callConn.inputStream else callConn.errorStream)
            if (code !in 200..299) {
                throw VoxCpmException(friendlyHttpError(code, body))
            }
            eventId = JSONObject(body).optString("event_id")
            if (eventId.isBlank()) {
                throw VoxCpmException("VoxCPM Space returned empty event_id: $body")
            }
        } finally {
            onRegisterCancelable(null)
            callConn.disconnect()
        }

        if (shouldStop()) {
            val ms = (System.nanoTime() - t0) / 1_000_000L
            return VoxCpmSynthesisStats(ms, ms, 0L, VoxCpmVoiceCatalog.DEFAULT_SAMPLE_RATE, 0, "gradio")
        }

        val sseConn = openConnection(
            "$base/gradio_api/call/generate/$eventId",
            method = "GET",
            apiToken = apiToken,
            timeoutMs = READ_TIMEOUT_MS,
        )
        onRegisterCancelable(sseConn)
        val fileUrl: String
        try {
            val code = sseConn.responseCode
            if (code !in 200..299) {
                throw VoxCpmException(friendlyHttpError(code, readTextBody(sseConn.errorStream)))
            }
            fileUrl = readGradioAudioUrl(sseConn.inputStream, base, shouldStop)
                ?: throw VoxCpmException("VoxCPM Space returned no audio output.")
        } finally {
            onRegisterCancelable(null)
            sseConn.disconnect()
        }

        if (shouldStop()) {
            val ms = (System.nanoTime() - t0) / 1_000_000L
            return VoxCpmSynthesisStats(ms, ms, 0L, VoxCpmVoiceCatalog.DEFAULT_SAMPLE_RATE, 0, "gradio")
        }

        val wavConn = openConnection(fileUrl, method = "GET", apiToken = apiToken, timeoutMs = READ_TIMEOUT_MS)
        onRegisterCancelable(wavConn)
        return try {
            val code = wavConn.responseCode
            if (code !in 200..299) {
                throw VoxCpmException(friendlyHttpError(code, readTextBody(wavConn.errorStream)))
            }
            val wavBytes = wavConn.inputStream.use { it.readBytes() }
            val decoded = decodeWavPcm16(wavBytes)
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            val chunks = emitInSlices(decoded.pcm, decoded.sampleRate, shouldStop, onPcmChunk)
            VoxCpmSynthesisStats(
                firstAudioMs = elapsedMs,
                totalMs = elapsedMs,
                audioDurationMs = (decoded.pcm.size * 1000L) / decoded.sampleRate.toLong(),
                sampleRate = decoded.sampleRate,
                chunks = chunks,
                transport = "gradio",
            )
        } finally {
            onRegisterCancelable(null)
            wavConn.disconnect()
        }
    }

    internal fun readGradioAudioUrl(
        input: InputStream,
        base: String,
        shouldStop: () -> Boolean,
    ): String? {
        val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
        var currentEvent = ""
        while (!shouldStop()) {
            val line = reader.readLine() ?: break
            if (line.startsWith("event:")) {
                currentEvent = line.removePrefix("event:").trim()
            } else if (line.startsWith("data:")) {
                val rawData = line.removePrefix("data:").trim()
                if (currentEvent == "error") {
                    throw VoxCpmException("VoxCPM Space error: $rawData")
                }
                if (currentEvent == "complete" && rawData != "null") {
                    val arr = JSONArray(rawData)
                    if (arr.length() > 0) {
                        val first = arr.optJSONObject(0) ?: return null
                        val u = first.optString("url")
                        if (u.isNotBlank()) return u
                        val p = first.optString("path")
                        if (p.isNotBlank()) return "$base/gradio_api/file=$p"
                    }
                }
            }
        }
        return null
    }

    data class DecodedWav(val sampleRate: Int, val pcm: ShortArray)

    internal fun decodeWavPcm16(wavBytes: ByteArray): DecodedWav {
        if (wavBytes.size < 44) throw VoxCpmException("Invalid WAV payload (${wavBytes.size} bytes)")
        val header = String(wavBytes, 0, 4, Charsets.US_ASCII)
        val wave = String(wavBytes, 8, 4, Charsets.US_ASCII)
        if (header != "RIFF" || wave != "WAVE") {
            throw VoxCpmException("Expected RIFF/WAVE audio response.")
        }

        val bb = ByteBuffer.wrap(wavBytes).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var channels = 1
        var sampleRate = VoxCpmVoiceCatalog.DEFAULT_SAMPLE_RATE
        var bitsPerSample = 16
        var audioFormat = 1
        var dataOffset = -1
        var dataSize = 0

        while (offset + 8 <= wavBytes.size) {
            val chunkId = String(wavBytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(offset + 4).coerceAtLeast(0)
            val bodyPos = offset + 8
            when (chunkId) {
                "fmt " -> if (bodyPos + 16 <= wavBytes.size) {
                    audioFormat = bb.getShort(bodyPos).toInt() and 0xFFFF
                    channels = (bb.getShort(bodyPos + 2).toInt() and 0xFFFF).coerceAtLeast(1)
                    sampleRate = bb.getInt(bodyPos + 4).coerceIn(8_000, 96_000)
                    bitsPerSample = bb.getShort(bodyPos + 14).toInt() and 0xFFFF
                }
                "data" -> {
                    dataOffset = bodyPos
                    dataSize = min(chunkSize, wavBytes.size - bodyPos)
                    break
                }
            }
            val padded = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
            offset = bodyPos + padded
        }

        if (dataOffset < 0 || dataSize <= 0) {
            throw VoxCpmException("WAV audio contained no sample data.")
        }

        val pcm: ShortArray = when {
            audioFormat == 3 && bitsPerSample == 32 -> {
                val frames = dataSize / (4 * channels)
                ShortArray(frames) { f ->
                    val sample = bb.getFloat(dataOffset + f * 4 * channels).coerceIn(-1f, 1f)
                    (sample * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                }
            }
            bitsPerSample == 16 -> {
                val frames = dataSize / (2 * channels)
                ShortArray(frames) { f ->
                    bb.getShort(dataOffset + f * 2 * channels)
                }
            }
            else -> throw VoxCpmException("Unsupported WAV format ($audioFormat, $bitsPerSample-bit).")
        }
        return DecodedWav(sampleRate = sampleRate, pcm = pcm)
    }

    private fun emitInSlices(
        pcm: ShortArray,
        sampleRate: Int,
        shouldStop: () -> Boolean,
        onPcmChunk: (ShortArray, Int) -> Unit,
    ): Int {
        val sliceSamples = (sampleRate / 20).coerceAtLeast(800) // ~50 ms slices for fluid orb reactivity
        var pos = 0
        var count = 0
        while (pos < pcm.size && !shouldStop()) {
            val len = min(sliceSamples, pcm.size - pos)
            onPcmChunk(pcm.copyOfRange(pos, pos + len), sampleRate)
            pos += len
            count++
        }
        return count
    }

    private fun openConnection(url: String, method: String, apiToken: String, timeoutMs: Int): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("Accept", "*/*")
            if (apiToken.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer ${apiToken.trim()}")
            }
        }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var pos = 0
        while (pos < count) {
            val n = input.read(out, pos, count - pos)
            if (n < 0) throw EOFException("Unexpected end of stream reading $count bytes (got $pos)")
            pos += n
        }
        return out
    }

    private fun readTextBody(stream: InputStream?): String {
        if (stream == null) return ""
        return try {
            val out = ByteArrayOutputStream()
            stream.copyTo(out)
            out.toString(Charsets.UTF_8.name())
        } catch (_: Throwable) {
            ""
        }
    }

    private val gradioDetectedHosts = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    private val gradioParamCountCache = java.util.concurrent.ConcurrentHashMap<String, Int>()

    internal fun detectGradioGenerateParamCount(base: String, apiToken: String): Int {
        gradioParamCountCache[base]?.let { return it }
        val resolved = runCatching {
            val conn = openConnection("$base/gradio_api/info", method = "GET", apiToken = apiToken, timeoutMs = 4_000)
            try {
                if (conn.responseCode in 200..299) {
                    val body = readTextBody(conn.inputStream)
                    val params = JSONObject(body)
                        .optJSONObject("named_endpoints")
                        ?.optJSONObject("/generate")
                        ?.optJSONArray("parameters")
                    if (params != null && params.length() in 6..16) params.length() else 8
                } else {
                    8
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(8)
        gradioParamCountCache[base] = resolved
        return resolved
    }

    internal fun friendlyHttpError(code: Int, rawBody: String): String {
        val detail = rawBody.trim().take(200)
        return when {
            code == 401 || code == 403 -> "VoxCPM server rejected token (HTTP $code). Check your Access Token in Settings."
            code == 503 && detail.contains("Queue is full", ignoreCase = true) ->
                "VoxCPM public Space queue is full (200/200). Point Voice settings to your own GPU/Colab/private Space server."
            detail.isNotBlank() -> "VoxCPM HTTP $code: $detail"
            else -> "VoxCPM returned HTTP $code."
        }
    }
}

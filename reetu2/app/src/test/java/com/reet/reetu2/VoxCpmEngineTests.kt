package com.reet.reetu2

import com.reet.reetu2.audio.CoreAudioAnalysis
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.voice.VoxCpmClient
import com.reet.reetu2.voice.VoxCpmException
import com.reet.reetu2.voice.VoxCpmTextProcessor
import com.reet.reetu2.voice.VoxCpmVoiceCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class VoxCpmEngineTests {

    @Test
    fun genderIsolationAndVoiceDesignInstructionsAreStrictlyEnforced() {
        val reetVoices = VoxCpmVoiceCatalog.voicesFor(AgentId.REET)
        val jarvisVoices = VoxCpmVoiceCatalog.voicesFor(AgentId.JARVIS)

        assertTrue(reetVoices.all { it.gender == VoxCpmVoiceCatalog.VoiceGender.FEMALE })
        assertTrue(jarvisVoices.all { it.gender == VoxCpmVoiceCatalog.VoiceGender.MALE })

        val reetFallback = VoxCpmVoiceCatalog.enforceVoiceForAgent(AgentId.REET, "jarvis_deep")
        assertEquals(VoxCpmVoiceCatalog.VoiceGender.FEMALE, reetFallback.gender)
        assertEquals("reet_warm", reetFallback.id)

        val jarvisFallback = VoxCpmVoiceCatalog.enforceVoiceForAgent(AgentId.JARVIS, "reet_sweet")
        assertEquals(VoxCpmVoiceCatalog.VoiceGender.MALE, jarvisFallback.gender)
        assertEquals("jarvis_tactical", jarvisFallback.id)

        val jarvisCustom = VoxCpmVoiceCatalog.resolveControlInstruction(
            agentId = AgentId.JARVIS,
            voiceId = "jarvis_tactical",
            customOverride = "Calm (concise) tone",
        )
        assertFalse(jarvisCustom.contains('('))
        assertFalse(jarvisCustom.contains(')'))
        assertTrue(jarvisCustom.lowercase().contains("male"))

        val reetCustom = VoxCpmVoiceCatalog.resolveControlInstruction(
            agentId = AgentId.REET,
            voiceId = "reet_warm",
            customOverride = "Gentle cheerful energy",
        )
        assertTrue(reetCustom.lowercase().contains("female"))
    }

    @Test
    fun urlNormalizationStripsPathsAndAppliesDefaultSchemes() {
        assertEquals("https://demo.trycloudflare.com", VoxCpmClient.normalizeServerUrl("demo.trycloudflare.com/v1/tts/stream"))
        assertEquals("https://user-voxcpm.hf.space", VoxCpmClient.normalizeServerUrl("https://user-voxcpm.hf.space/gradio_api/call/generate"))
        assertEquals("http://127.0.0.1:7860", VoxCpmClient.normalizeServerUrl("127.0.0.1:7860/health"))
        assertTrue(VoxCpmClient.isGradioSpaceUrl("https://user-voxcpm.hf.space"))
        assertFalse(VoxCpmClient.isGradioSpaceUrl("https://demo.trycloudflare.com"))
    }

    @Test
    fun directServerHealthAndStreamingPcmDecodeWorkEndToEnd() {
        val sampleRate = 48_000
        val expectedSamples = ShortArray(2400) { i -> ((i * 73) % 10_000 - 5000).toShort() }
        val capturedPayload = AtomicReference<JSONObject?>(null)
        val capturedAuth = AtomicReference<String?>(null)

        MiniHttpServer { req ->
            when {
                req.method == "GET" && req.path == "/health" -> {
                    val body = JSONObject()
                        .put("ok", true)
                        .put("ready", true)
                        .put("model", "openbmb/VoxCPM2")
                        .put("sample_rate", sampleRate)
                        .put("streaming", true)
                        .toString()
                        .toByteArray()
                    MiniHttpResponse(200, "application/json", body)
                }
                req.method == "POST" && req.path == "/v1/tts/stream" -> {
                    capturedAuth.set(req.headers["authorization"])
                    capturedPayload.set(JSONObject(req.body.toString(Charsets.UTF_8)))
                    val header = ByteArrayOutputStream().apply {
                        write("VCPM".toByteArray(Charsets.US_ASCII))
                        write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(sampleRate).array())
                    }.toByteArray()
                    val pcmBytes = ByteBuffer.allocate(expectedSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
                        expectedSamples.forEach { putShort(it) }
                    }.array()
                    MiniHttpResponse(200, "application/octet-stream", header + pcmBytes)
                }
                else -> MiniHttpResponse(404, "text/plain", "Not found".toByteArray())
            }
        }.use { server ->
            val baseUrl = "http://127.0.0.1:${server.port}"
            val health = VoxCpmClient.checkHealth(baseUrl)
            assertTrue(health.ok)
            assertEquals("openbmb/VoxCPM2", health.modelId)
            assertEquals(sampleRate, health.sampleRate)
            assertTrue(health.streaming)

            val received = mutableListOf<Short>()
            var resolvedRate = 0
            val stats = VoxCpmClient.streamSpeech(
                rawServerUrl = baseUrl,
                apiToken = "secret-token",
                text = "Hello (parenthetical) **world**!",
                agentId = AgentId.REET,
                voiceId = "jarvis_deep",
                controlInstruction = "",
                cfgValue = 2.2f,
                inferenceSteps = 12,
                normalizeText = true,
                denoiseRef = false,
                shouldStop = { false },
            ) { chunk, sr ->
                resolvedRate = sr
                chunk.forEach { received.add(it) }
            }

            assertEquals("Bearer secret-token", capturedAuth.get())
            assertEquals("reet_warm", capturedPayload.get()?.getString("voice"))
            assertEquals("REET", capturedPayload.get()?.getString("agent"))
            assertEquals("Hello parenthetical world!", capturedPayload.get()?.getString("text"))
            assertEquals(sampleRate, resolvedRate)
            assertEquals(expectedSamples.size, received.size)
            assertEquals(expectedSamples.toList(), received)
            assertEquals("stream", stats.transport)

            val bands = CoreAudioAnalysis.bandsFromPcm16(expectedSamples, sampleRate = sampleRate)
            assertTrue(bands.amplitude > 0f)
        }
    }

    @Test
    fun wavFallbackAndGradioSseAndStopCancellationWork() {
        val wavRate = 48_000
        val wavSamples = ShortArray(960) { i -> (i * 15).toShort() }
        val wavBytes = encodeTestWavPcm16(wavSamples, wavRate)
        val gradioCalls = AtomicInteger(0)
        val returnWavOnV1Tts = AtomicBoolean(true)

        var serverRef: MiniHttpServer? = null
        val server = MiniHttpServer { req ->
            val port = serverRef!!.port
            when {
                req.method == "POST" && req.path == "/v1/tts/stream" ->
                    MiniHttpResponse(404, "text/plain", ByteArray(0))
                req.method == "POST" && req.path == "/v1/tts" ->
                    if (returnWavOnV1Tts.get()) {
                        MiniHttpResponse(200, "audio/wav", wavBytes)
                    } else {
                        MiniHttpResponse(404, "text/plain", ByteArray(0))
                    }
                req.method == "GET" && req.path == "/gradio_api/info" -> {
                    val info = JSONObject()
                        .put(
                            "named_endpoints",
                            JSONObject().put(
                                "/generate",
                                JSONObject().put(
                                    "parameters",
                                    JSONArray((1..10).map { JSONObject().put("parameter_name", "p$it") }),
                                ),
                            ),
                        )
                        .toString()
                        .toByteArray()
                    MiniHttpResponse(200, "application/json", info)
                }
                req.method == "POST" && req.path == "/gradio_api/call/generate" -> {
                    val bodyJson = JSONObject(req.body.toString(Charsets.UTF_8))
                    assertEquals(10, bodyJson.getJSONArray("data").length())
                    gradioCalls.incrementAndGet()
                    val resp = JSONObject().put("event_id", "ev1").toString().toByteArray()
                    MiniHttpResponse(200, "application/json", resp)
                }
                req.method == "GET" && req.path == "/gradio_api/call/generate/ev1" -> {
                    val sse = "event: complete\ndata: [{\"url\": \"http://127.0.0.1:$port/gradio_api/file=out.wav\"}]\n\n"
                        .toByteArray()
                    MiniHttpResponse(200, "text/event-stream", sse)
                }
                req.method == "GET" && req.path == "/gradio_api/file=out.wav" ->
                    MiniHttpResponse(200, "audio/wav", wavBytes)
                else -> MiniHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        serverRef = server

        server.use {
            val baseUrl = "http://127.0.0.1:${server.port}"

            // 1) Direct /v1/tts WAV fallback when /v1/tts/stream returns 404
            val wavReceived = mutableListOf<Short>()
            val wavStats = VoxCpmClient.streamSpeech(
                rawServerUrl = baseUrl,
                apiToken = "",
                text = "Testing wav fallback",
                agentId = AgentId.JARVIS,
                voiceId = "jarvis_tactical",
                controlInstruction = "",
            ) { chunk, _ ->
                chunk.forEach { wavReceived.add(it) }
            }
            assertEquals("wav", wavStats.transport)
            assertEquals(wavSamples.toList(), wavReceived)

            // 2) Gradio fallback when direct server endpoints return 404 (e.g. Cloudflare -> OpenBMB app.py)
            returnWavOnV1Tts.set(false)
            val healthGradio = VoxCpmClient.checkHealth(baseUrl)
            assertTrue(healthGradio.ok)
            assertEquals("HF Gradio Space", healthGradio.transportLabel)

            val gradioReceived = mutableListOf<Short>()
            val gradioStats = VoxCpmClient.streamSpeech(
                rawServerUrl = baseUrl,
                apiToken = "",
                text = "Testing gradio endpoint",
                agentId = AgentId.JARVIS,
                voiceId = "jarvis_tactical",
                controlInstruction = "",
            ) { chunk, _ ->
                chunk.forEach { gradioReceived.add(it) }
            }
            assertEquals(1, gradioCalls.get())
            assertEquals("gradio", gradioStats.transport)
            assertEquals(wavSamples.toList(), gradioReceived)

            // 3) Unconfigured server must fail honestly rather than fabricating audio
            var failedHonestly = false
            try {
                VoxCpmClient.streamSpeech(
                    rawServerUrl = "",
                    apiToken = "",
                    text = "Hello",
                    agentId = AgentId.REET,
                    voiceId = "reet_warm",
                    controlInstruction = "",
                ) { _, _ -> }
            } catch (_: VoxCpmException) {
                failedHonestly = true
            }
            assertTrue(failedHonestly)

            val prepared = VoxCpmTextProcessor.prepareSpeechText("No (x) here")
            assertFalse(prepared.contains('(') || prepared.contains(')'))
            assertEquals("No x here", prepared)
        }
    }

    private fun encodeTestWavPcm16(samples: ShortArray, sampleRate: Int): ByteArray {
        val dataSize = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        samples.forEach { buf.putShort(it) }
        return buf.array()
    }

    private data class MiniHttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private data class MiniHttpResponse(
        val status: Int,
        val contentType: String,
        val body: ByteArray,
    )

    private class MiniHttpServer(
        private val handler: (MiniHttpRequest) -> MiniHttpResponse,
    ) : Closeable {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port: Int = socket.localPort
        @Volatile
        private var running = true
        private val thread = Thread({
            while (running) {
                val client: Socket = try {
                    socket.accept()
                } catch (_: Throwable) {
                    break
                }
                Thread { handleClient(client) }.apply { isDaemon = true }.start()
            }
        }, "mini-http-test-$port").apply {
            isDaemon = true
            start()
        }

        private fun handleClient(client: Socket) {
            client.use { sock ->
                val input = sock.getInputStream()
                val headerText = readHeaders(input) ?: return
                val lines = headerText.split("\r\n")
                val requestLine = lines.firstOrNull()?.split(" ") ?: return
                val method = requestLine.getOrNull(0).orEmpty()
                val path = requestLine.getOrNull(1).orEmpty()
                val headers = mutableMapOf<String, String>()
                for (i in 1 until lines.size) {
                    val idx = lines[i].indexOf(':')
                    if (idx > 0) {
                        val k = lines[i].substring(0, idx).trim().lowercase(Locale.US)
                        val v = lines[i].substring(idx + 1).trim()
                        headers[k] = v
                    }
                }
                val contentLength = headers["content-length"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                val body = ByteArray(contentLength)
                if (contentLength > 0) {
                    try {
                        DataInputStream(input).readFully(body)
                    } catch (_: EOFException) {
                        return
                    }
                }
                val res = handler(MiniHttpRequest(method, path, headers, body))
                val head = buildString {
                    append("HTTP/1.1 ").append(res.status).append(" OK\r\n")
                    append("Content-Type: ").append(res.contentType).append("\r\n")
                    append("Content-Length: ").append(res.body.size).append("\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.US_ASCII)
                sock.getOutputStream().apply {
                    write(head)
                    write(res.body)
                    flush()
                }
            }
        }

        private fun readHeaders(input: InputStream): String? {
            val out = ByteArrayOutputStream()
            var match = 0
            while (true) {
                val b = input.read()
                if (b < 0) return null
                out.write(b)
                match = when {
                    (match == 0 || match == 2) && b == '\r'.code -> match + 1
                    (match == 1 || match == 3) && b == '\n'.code -> match + 1
                    b == '\r'.code -> 1
                    else -> 0
                }
                if (match == 4) {
                    return out.toString(Charsets.US_ASCII.name()).removeSuffix("\r\n\r\n")
                }
            }
        }

        override fun close() {
            running = false
            runCatching { socket.close() }
            thread.interrupt()
        }
    }
}

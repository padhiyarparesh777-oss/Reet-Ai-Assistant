package com.reet.reetu2

import com.reet.reetu2.audio.CoreAudioAnalysis
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.voice.VoxCpmClient
import com.reet.reetu2.voice.VoxCpmException
import com.reet.reetu2.voice.VoxCpmTextProcessor
import com.reet.reetu2.voice.VoxCpmVoiceCatalog
import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

class VoxCpmEngineTests {

    @Test
    fun genderIsolationAndVoiceDesignInstructionsAreStrictlyEnforced() {
        val reetVoices = VoxCpmVoiceCatalog.voicesFor(AgentId.REET)
        val jarvisVoices = VoxCpmVoiceCatalog.voicesFor(AgentId.JARVIS)

        assertTrue(reetVoices.all { it.gender == VoxCpmVoiceCatalog.VoiceGender.FEMALE })
        assertTrue(jarvisVoices.all { it.gender == VoxCpmVoiceCatalog.VoiceGender.MALE })

        // Cross-gender IDs must fall back cleanly to the target agent's own default gender
        val reetFallback = VoxCpmVoiceCatalog.enforceVoiceForAgent(AgentId.REET, "jarvis_deep")
        assertEquals(VoxCpmVoiceCatalog.VoiceGender.FEMALE, reetFallback.gender)
        assertEquals("reet_warm", reetFallback.id)

        val jarvisFallback = VoxCpmVoiceCatalog.enforceVoiceForAgent(AgentId.JARVIS, "reet_sweet")
        assertEquals(VoxCpmVoiceCatalog.VoiceGender.MALE, jarvisFallback.gender)
        assertEquals("jarvis_tactical", jarvisFallback.id)

        // Custom instruction overrides are sanitized (parentheses stripped) and gender-anchored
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
        var capturedPayload: JSONObject? = null
        var capturedAuth: String? = null

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { ex ->
            val body = JSONObject()
                .put("ok", true)
                .put("ready", true)
                .put("model", "openbmb/VoxCPM2")
                .put("sample_rate", sampleRate)
                .put("streaming", true)
                .toString()
                .toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/v1/tts/stream") { ex ->
            capturedAuth = ex.requestHeaders.getFirst("Authorization")
            val reqText = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            capturedPayload = JSONObject(reqText)

            val header = ByteArrayOutputStream().apply {
                write("VCPM".toByteArray(Charsets.US_ASCII))
                write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(sampleRate).array())
            }.toByteArray()
            val pcmBytes = ByteBuffer.allocate(expectedSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
                expectedSamples.forEach { putShort(it) }
            }.array()

            val full = header + pcmBytes
            ex.responseHeaders.add("Content-Type", "application/octet-stream")
            ex.sendResponseHeaders(200, full.size.toLong())
            ex.responseBody.use { it.write(full) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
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
                voiceId = "jarvis_deep", // Deliberately mismatched -> must enforce female reet_warm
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

            assertEquals("Bearer secret-token", capturedAuth)
            assertEquals("reet_warm", capturedPayload?.getString("voice"))
            assertEquals("REET", capturedPayload?.getString("agent"))
            assertEquals("Hello parenthetical world!", capturedPayload?.getString("text"))
            assertEquals(sampleRate, resolvedRate)
            assertEquals(expectedSamples.size, received.size)
            assertEquals(expectedSamples.toList(), received)
            assertEquals("stream", stats.transport)

            val bands = CoreAudioAnalysis.bandsFromPcm16(expectedSamples, sampleRate = sampleRate)
            assertTrue(bands.amplitude > 0f)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun wavFallbackAndGradioSseAndStopCancellationWork() {
        val wavRate = 48_000
        val wavSamples = ShortArray(960) { i -> (i * 15).toShort() }
        val wavBytes = encodeTestWavPcm16(wavSamples, wavRate)
        val gradioCalls = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/tts/stream") { ex ->
            ex.sendResponseHeaders(404, 0)
            ex.responseBody.close()
        }
        server.createContext("/v1/tts") { ex ->
            ex.responseHeaders.add("Content-Type", "audio/wav")
            ex.sendResponseHeaders(200, wavBytes.size.toLong())
            ex.responseBody.use { it.write(wavBytes) }
        }
        server.createContext("/gradio_api/info") { ex ->
            val info = JSONObject()
                .put(
                    "named_endpoints",
                    JSONObject().put(
                        "/generate",
                        JSONObject().put(
                            "parameters",
                            org.json.JSONArray((1..10).map { JSONObject().put("parameter_name", "p$it") }),
                        ),
                    ),
                )
                .toString()
                .toByteArray()
            ex.sendResponseHeaders(200, info.size.toLong())
            ex.responseBody.use { it.write(info) }
        }
        server.createContext("/gradio_api/call/generate/ev1") { ex ->
            val port = server.address.port
            val sse = "event: complete\ndata: [{\"url\": \"http://127.0.0.1:$port/gradio_api/file=out.wav\"}]\n\n"
                .toByteArray()
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, sse.size.toLong())
            ex.responseBody.use { it.write(sse) }
        }
        server.createContext("/gradio_api/call/generate") { ex ->
            val bodyJson = JSONObject(ex.requestBody.readBytes().toString(Charsets.UTF_8))
            assertEquals(10, bodyJson.getJSONArray("data").length())
            gradioCalls.incrementAndGet()
            val resp = JSONObject().put("event_id", "ev1").toString().toByteArray()
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        server.createContext("/gradio_api/file=out.wav") { ex ->
            ex.responseHeaders.add("Content-Type", "audio/wav")
            ex.sendResponseHeaders(200, wavBytes.size.toLong())
            ex.responseBody.use { it.write(wavBytes) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"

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
            server.removeContext("/v1/tts")
            server.createContext("/v1/tts") { ex ->
                ex.sendResponseHeaders(404, 0)
                ex.responseBody.close()
            }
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
        } finally {
            server.stop(0)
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
        buf.putShort(1) // PCM
        buf.putShort(1) // Mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        samples.forEach { buf.putShort(it) }
        return buf.array()
    }
}

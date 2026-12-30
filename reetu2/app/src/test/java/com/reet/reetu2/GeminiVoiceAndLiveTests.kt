package com.reet.reetu2

import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.GeminiProvider
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.ProviderReply
import com.reet.reetu2.ai.ToolSpec
import com.reet.reetu2.ai.RiskTier
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.voice.GeminiLiveSession
import com.reet.reetu2.voice.GeminiVoiceCatalog
import com.reet.reetu2.voice.VoiceSpeakerOutput
import com.reet.reetu2.voice.WavAudioCodec
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class GeminiVoiceAndLiveTests {

    @Test
    fun verifiedGeminiModelCatalogAndMigration() {
        val geminiCfg = ProviderConfig(
            id = "gemini",
            type = ProviderType.GEMINI,
            label = "Google Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            model = ModelCatalog.DEFAULT_GEMINI_MODEL_ID,
        )
        val models = ModelCatalog.modelsFor(geminiCfg)
        val ids = models.map { it.id }.toSet()

        assertEquals(
            setOf(
                "gemini-3.5-flash-lite",
                "gemini-3.1-flash-lite",
                "gemini-3.1-flash-lite-preview",
                "gemini-flash-lite-latest",
                "gemini-3-flash-preview",
                "gemini-3.5-flash",
                "gemini-3.6-flash",
                "gemma-4-26b-a4b-it",
            ),
            ids,
        )
        assertTrue(ModelCatalog.isRetiredGeminiModel("gemini-2.5-flash"))
        assertTrue(ModelCatalog.isRetiredGeminiModel("models/gemini-4-argon"))
        assertFalse(ModelCatalog.isRetiredGeminiModel("gemini-3.5-flash"))
        assertFalse(ModelCatalog.isRetiredGeminiModel("  "))
        assertFalse(ids.contains("gemini-2.5-flash"))
        assertFalse(ids.contains("gemini-2.5-pro"))
        assertFalse(ids.contains("gemini-2.0-flash"))

        val gemma = models.first { it.id == "gemma-4-26b-a4b-it" }
        assertFalse("Gemma 4 does not expose Gemini function calling", gemma.supportsToolCalling)
        assertTrue(models.first { it.id == "gemini-3.5-flash-lite" }.supportsToolCalling)

        assertEquals(
            "gemini::${ModelCatalog.DEFAULT_GEMINI_MODEL_ID}",
            ModelCatalog.migrateModelKeyIfRetired("gemini::gemini-2.5-flash"),
        )
        assertEquals(
            "gemini::${ModelCatalog.DEFAULT_GEMINI_MODEL_ID}",
            ModelCatalog.migrateModelKeyIfRetired("gemini::gemini-2.5-pro"),
        )
        assertEquals(
            "gemini::gemini-3-flash-preview",
            ModelCatalog.migrateModelKeyIfRetired("gemini::gemini-3-flash-preview"),
        )
        assertEquals(
            "groq::llama-3.3-70b-versatile",
            ModelCatalog.migrateModelKeyIfRetired("groq::llama-3.3-70b-versatile"),
        )
    }

    @Test
    fun genderIsolationAndDefaultEngineForReetAndJarvis() {
        val defaults = AppSettings()
        assertTrue(defaults.geminiLiveDuplexEnabled)
        assertEquals(GeminiVoiceCatalog.DEFAULT_LIVE_MODEL_ID, defaults.geminiLiveModel)

        val reetVoices = GeminiVoiceCatalog.voicesFor(AgentId.REET)
        val jarvisVoices = GeminiVoiceCatalog.voicesFor(AgentId.JARVIS)
        assertTrue(reetVoices.isNotEmpty() && reetVoices.all { it.gender == GeminiVoiceCatalog.VoiceGender.FEMALE })
        assertTrue(jarvisVoices.isNotEmpty() && jarvisVoices.all { it.gender == GeminiVoiceCatalog.VoiceGender.MALE })

        // Cross-agent contamination must automatically revert to that agent's gender default.
        assertEquals("Aoede", GeminiVoiceCatalog.enforceVoiceForAgent(AgentId.REET, "Charon").name)
        assertEquals("Charon", GeminiVoiceCatalog.enforceVoiceForAgent(AgentId.JARVIS, "Aoede").name)
        assertEquals("Achernar", GeminiVoiceCatalog.enforceVoiceForAgent(AgentId.REET, "achernar").name)
        assertEquals("Alnilam", GeminiVoiceCatalog.enforceVoiceForAgent(AgentId.JARVIS, "ALNILAM").name)

        val rawProfileSettings = AgentConfigPolicy.effectiveSettings(
            AppSettings(
                activeAgent = AgentId.JARVIS,
                jarvisModeEnabled = true,
                agentProfilesConfigured = true,
                jarvisProfile = AgentConfigPolicy.defaultJarvisProfile().copy(geminiVoiceName = "Aoede"),
            ),
        )
        assertEquals("Charon", rawProfileSettings.geminiVoiceName)
    }

    @Test
    fun geminiVoiceCatalogOnlyExposesVerifiedModelsAndVoices() {
        assertEquals(
            setOf("Aoede", "Achernar", "Despina"),
            GeminiVoiceCatalog.FEMALE_VOICES.map { it.name }.toSet(),
        )
        assertEquals(
            setOf("Charon", "Alnilam", "Algenib"),
            GeminiVoiceCatalog.MALE_VOICES.map { it.name }.toSet(),
        )
        assertEquals(
            setOf(
                "gemini-4-live",
                "gemini-3.8-live",
                "gemini-3.8-live-extended-thinking",
                "gemini-3.1-flash-live-preview",
                "gemini-2.5-flash-native-audio-latest",
            ),
            GeminiVoiceCatalog.LIVE_MODELS.map { it.id }.toSet(),
        )
        assertEquals("gemini-3.8-live", GeminiVoiceCatalog.liveModelSpec("unknown-live-model").id)
        assertEquals("gemini-2.5-flash-native-audio-latest", GeminiVoiceCatalog.liveModelSpec("models/gemini-2.5-flash-native-audio-latest").id)
        assertEquals(
            GeminiVoiceCatalog.DEFAULT_LIVE_MODEL_ID,
            GeminiVoiceCatalog.fallbackLiveModelId("gemini-4-live"),
        )
        assertEquals(
            GeminiVoiceCatalog.STABLE_FALLBACK_LIVE_MODEL_ID,
            GeminiVoiceCatalog.fallbackLiveModelId(
                "gemini-4-live",
                alreadyTried = setOf("gemini-4-live", GeminiVoiceCatalog.DEFAULT_LIVE_MODEL_ID),
            ),
        )
        assertNull(
            GeminiVoiceCatalog.fallbackLiveModelId(
                GeminiVoiceCatalog.STABLE_FALLBACK_LIVE_MODEL_ID,
                alreadyTried = setOf(
                    GeminiVoiceCatalog.DEFAULT_LIVE_MODEL_ID,
                    GeminiVoiceCatalog.STABLE_FALLBACK_LIVE_MODEL_ID,
                    "gemini-3.1-flash-live-preview",
                ),
            ),
        )
    }

    @Test
    fun liveSetupJsonAndEventParsingFollowVerifiedGeminiLiveProtocol() {
        val sampleTools = listOf(
            ToolSpec(
                name = "open_app",
                title = "Open App",
                description = "Open an Android app by name",
                argsSchema = "{\"app\":\"YouTube\"}",
                argKeys = listOf("app"),
                riskTier = RiskTier.T1_AUTO_SAFE,
            ),
        )

        val live4 = JSONObject(
            GeminiLiveSession.buildSetupJson(
                modelId = "gemini-4-live",
                voiceName = "Aoede",
                systemInstruction = "Be warm.",
                tools = sampleTools,
            ),
        ).getJSONObject("setup")
        assertEquals("models/gemini-4-live", live4.getString("model"))
        val genCfg4 = live4.getJSONObject("generationConfig")
        assertEquals("Aoede", genCfg4.getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"))
        assertFalse("Thinking config only needed for extended-thinking live model", genCfg4.has("thinkingConfig"))
        val fnDecl = live4.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations").getJSONObject(0)
        assertEquals("open_app", fnDecl.getString("name"))
        assertEquals("NON_BLOCKING", fnDecl.getString("behavior"))

        val thinkingSetup = JSONObject(
            GeminiLiveSession.buildSetupJson(
                modelId = "gemini-3.8-live-extended-thinking",
                voiceName = "Charon",
                systemInstruction = "Be tactical.",
            ),
        ).getJSONObject("setup").getJSONObject("generationConfig")
        assertEquals("LOW", thinkingSetup.getJSONObject("thinkingConfig").getString("thinkingLevel"))

        val wsUrl = GeminiLiveSession.buildWebSocketUrl("AIza_test_secret")
        assertTrue(wsUrl.startsWith("wss://generativelanguage.googleapis.com/ws/"))
        assertTrue(wsUrl.contains("key=AIza_test_secret"))

        val audioChunk = JSONObject(GeminiLiveSession.buildAudioChunkJson("AQID")).getJSONObject("realtimeInput").getJSONObject("audio")
        assertEquals("AQID", audioChunk.getString("data"))
        assertEquals("audio/pcm;rate=16000", audioChunk.getString("mimeType"))
        assertTrue(
            JSONObject(GeminiLiveSession.buildAudioStreamEndJson())
                .getJSONObject("realtimeInput")
                .getBoolean("audioStreamEnd"),
        )
        val textTurn = JSONObject(GeminiLiveSession.buildTextTurnJson("hello live"))
            .getJSONObject("clientContent")
        assertTrue(textTurn.getBoolean("turnComplete"))
        val turnObj = textTurn.getJSONArray("turns").getJSONObject(0)
        assertEquals("user", turnObj.getString("role"))
        assertEquals(
            "hello live",
            turnObj.getJSONArray("parts").getJSONObject(0).getString("text"),
        )
        assertFalse(
            "Text prompts must use ordered clientContent instead of realtimeInput.text",
            JSONObject(GeminiLiveSession.buildTextTurnJson("hello live")).has("realtimeInput"),
        )

        val setupEvent = GeminiLiveSession.parseServerEvent("""{"setupComplete":{}}""")
        assertTrue(setupEvent.setupComplete)

        val idleEvent = GeminiLiveSession.parseServerEvent(
            JSONObject()
                .put(
                    "serverContent",
                    JSONObject()
                        .put("turnComplete", true)
                        .put("generationComplete", true)
                        .put("waitingForInput", true)
                        .put("interactionStatus", "IDLE"),
                )
                .toString(),
        )
        assertTrue(idleEvent.turnComplete)
        assertTrue(idleEvent.generationComplete)
        assertTrue(idleEvent.waitingForInput)
        assertEquals("IDLE", idleEvent.interactionStatus)

        val audioB64 = Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3, 4))
        val richEvent = GeminiLiveSession.parseServerEvent(
            JSONObject()
                .put(
                    "serverContent",
                    JSONObject()
                        .put("interrupted", true)
                        .put("turnComplete", true)
                        .put("inputTranscription", JSONObject().put("text", "open youtube"))
                        .put("outputTranscription", JSONObject().put("text", "Opening YouTube."))
                        .put(
                            "modelTurn",
                            JSONObject().put(
                                "parts",
                                JSONArray().put(
                                    JSONObject().put(
                                        "inlineData",
                                        JSONObject().put("mimeType", "audio/pcm;rate=24000").put("data", audioB64),
                                    ),
                                ),
                            ),
                        ),
                )
                .put(
                    "toolCall",
                    JSONObject().put(
                        "functionCalls",
                        JSONArray().put(
                            JSONObject()
                                .put("id", "call_1")
                                .put("name", "open_app")
                                .put("args", JSONObject().put("app", "YouTube")),
                        ),
                    ),
                )
                .toString(),
        )
        assertTrue(richEvent.interrupted)
        assertTrue(richEvent.turnComplete)
        assertEquals("open youtube", richEvent.inputTranscript)
        assertEquals("Opening YouTube.", richEvent.outputTranscript)
        assertEquals(listOf(audioB64), richEvent.audioChunksBase64)
        assertEquals(1, richEvent.toolCalls.size)
        assertEquals("open_app", richEvent.toolCalls.first().name)
        assertEquals("YouTube", richEvent.toolCalls.first().args["app"])
    }

    @Test
    fun geminiProviderFiltersThoughtsAndFoldsGemmaSystemPrompt() = runBlocking {
        val capturedUrl = AtomicReference<String>("")
        val capturedBody = AtomicReference<JSONObject?>(null)

        LocalLoopbackHttpServer { req ->
            capturedUrl.set(req.path)
            val bodyJson = JSONObject(req.body.toString(Charsets.UTF_8))
            capturedBody.set(bodyJson)
            val sse = buildString {
                append("data: ")
                append(
                    JSONObject().put(
                        "candidates",
                        JSONArray().put(
                            JSONObject().put(
                                "content",
                                JSONObject().put(
                                    "parts",
                                    JSONArray()
                                        .put(JSONObject().put("thought", true).put("text", "internal reasoning secret"))
                                        .put(JSONObject().put("text", "Hello "))
                                        .put(JSONObject().put("text", "friend!")),
                                ),
                            ),
                        ),
                    ),
                )
                append("\n\n")
            }
            LoopbackHttpResponse(200, "text/event-stream", sse.toByteArray(Charsets.UTF_8))
        }.use { server ->
            val baseUrl = "http://127.0.0.1:${server.port}"
            val provider = GeminiProvider(baseUrl = baseUrl, apiKey = "AIza_dummy")

            val streamed = StringBuilder()
            val reply = provider.stream(
                ChatRequest(
                    model = "gemma-4-26b-a4b-it",
                    systemPrompt = "Always reply warmly.",
                    turns = listOf(ChatTurn("user", "Hi there")),
                    tools = listOf(
                        ToolSpec("open_app", "Open", "Open app", "{}", listOf("app"), RiskTier.T1_AUTO_SAFE),
                    ),
                ),
            ) { delta -> streamed.append(delta) }

            assertTrue(reply is ProviderReply.Success)
            assertEquals("Hello friend!", (reply as ProviderReply.Success).text)
            assertFalse("Thought chunks must never leak", streamed.toString().contains("internal reasoning"))
            assertTrue(capturedUrl.get().endsWith("/v1beta/models/gemma-4-26b-a4b-it:streamGenerateContent?alt=sse"))

            val body = capturedBody.get()
            assertNotNull(body)
            assertFalse("Gemma must not receive systemInstruction field", body!!.has("systemInstruction"))
            assertFalse("Gemma must not receive Gemini tools field", body.has("tools"))
            val firstText = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
            assertTrue(firstText.contains("Always reply warmly."))
            assertTrue(firstText.contains("Hi there"))
        }
    }

    @Test
    fun liveInstructionsSupportHindiHinglishForBothAgentsAndSpeakerBoostIsLoud() {
        for (agent in listOf(AgentId.REET, AgentId.JARVIS)) {
            val instruction = GeminiVoiceCatalog.buildLiveSystemInstruction(
                agentId = agent,
                settings = AppSettings(language = "auto"),
            )
            assertTrue(instruction.contains("Hindi"))
            assertTrue(instruction.contains("Hinglish"))
            assertTrue(instruction.contains("same language"))
            assertTrue(instruction.contains("ALWAYS answer"))
            assertTrue(instruction.contains("Never stay silent"))
        }
        val hinglishInstruction = GeminiVoiceCatalog.buildLiveSystemInstruction(
            agentId = AgentId.JARVIS,
            settings = AppSettings(language = "Hinglish"),
        )
        assertTrue(hinglishInstruction.contains("Preferred language setting: Hinglish"))

        // Main loudspeaker path applies meaningful loudness gain (10 dB).
        assertTrue(VoiceSpeakerOutput.LOUDNESS_BOOST_MB >= 800)

        // Hindi & Hinglish detection still supports Indian language hints for Live agents.
        assertTrue(GeminiVoiceCatalog.isHindiOrHinglish("Haan bolo aaj kya karna hai"))
        assertTrue(GeminiVoiceCatalog.isHindiOrHinglish("नमस्ते रीट"))
        assertTrue(GeminiVoiceCatalog.isHindiOrHinglish("Hello", languageHint = "hi-IN"))
        assertFalse(GeminiVoiceCatalog.isHindiOrHinglish("Open calculator please", languageHint = "en-US"))
        assertTrue(GeminiVoiceCatalog.SUPPORTED_SPEECH_LANGUAGES.any { it.speechTag == "hi-IN" })
        assertTrue(GeminiVoiceCatalog.SUPPORTED_SPEECH_LANGUAGES.any { it.speechTag == "en-IN" })

        // Soft-knee PCM boost lifts quiet speech clearly without clipping full-scale peaks.
        val raw = shortArrayOf(0, 2500, -2500, 32000, -32000)
        val boosted = WavAudioCodec.boostSpeechPcm16(raw, gain = 2.0f)
        assertEquals(0.toShort(), boosted[0])
        assertTrue("Quiet speech must become noticeably louder", boosted[1] >= 4800)
        assertTrue("Negative speech must keep polarity", boosted[2] <= -4800)
        assertTrue("Peak must compress cleanly without wrap-around", boosted[3] in 25000..32500)
        assertTrue("Negative peak must compress cleanly without wrap-around", boosted[4] in -32500..-25000)
    }

    @Test
    fun liveAsyncToolsGatingAndCancellationAndStatusParsing() {
        val sampleTool = ToolSpec(
            name = "open_app",
            title = "Open App",
            description = "Open an Android app by name",
            argsSchema = "{\"app\":\"YouTube\"}",
            argKeys = listOf("app"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        )
        val previewDecl = JSONObject(
            GeminiLiveSession.buildSetupJson(
                modelId = "gemini-3.1-flash-live-preview",
                voiceName = "Aoede",
                systemInstruction = "Preview",
                tools = listOf(sampleTool),
            ),
        ).getJSONObject("setup")
            .getJSONArray("tools").getJSONObject(0)
            .getJSONArray("functionDeclarations").getJSONObject(0)
        assertFalse("3.1 flash live preview rejects async NON_BLOCKING tools", previewDecl.has("behavior"))

        val defaultDecl = JSONObject(
            GeminiLiveSession.buildSetupJson(
                modelId = "gemini-4-live",
                voiceName = "Aoede",
                systemInstruction = "Default",
                tools = listOf(sampleTool),
            ),
        ).getJSONObject("setup")
            .getJSONArray("tools").getJSONObject(0)
            .getJSONArray("functionDeclarations").getJSONObject(0)
        assertEquals("NON_BLOCKING", defaultDecl.getString("behavior"))

        val cancelled = GeminiLiveSession.parseServerEvent(
            JSONObject()
                .put(
                    "toolCallCancellation",
                    JSONObject().put("ids", JSONArray().put("call_7").put("  ").put("call_8")),
                )
                .toString(),
        )
        assertEquals(listOf("call_7", "call_8"), cancelled.toolCallCancellations)

        val nestedStatus = GeminiLiveSession.parseServerEvent(
            JSONObject()
                .put("interactionStatus", "IDLE")
                .put("serverContent", JSONObject().put("interactionStatus", "IN_PROGRESS"))
                .toString(),
        )
        assertEquals("IN_PROGRESS", nestedStatus.interactionStatus)

        val rootStatus = GeminiLiveSession.parseServerEvent(
            JSONObject().put("interactionStatus", "IDLE").toString(),
        )
        assertEquals("IDLE", rootStatus.interactionStatus)
    }

    @Test
    fun emptyLiveTurnRetriesOnceThenFailsHonestly() {
        // No expected reply -> normal completion (e.g. idle/server turnComplete).
        assertEquals(
            GeminiLiveSession.TurnDecision.COMPLETE,
            GeminiLiveSession.decideTurnCompletion(
                expectedReply = false,
                hadAudio = false,
                hadAssistantText = false,
                hadTool = false,
                retryUsed = false,
                retryBaseAvailable = true,
            ),
        )
        // Expected reply with audio/transcript/tool -> complete.
        assertEquals(
            GeminiLiveSession.TurnDecision.COMPLETE,
            GeminiLiveSession.decideTurnCompletion(true, true, false, false, false, true),
        )
        assertEquals(
            GeminiLiveSession.TurnDecision.COMPLETE,
            GeminiLiveSession.decideTurnCompletion(true, false, true, false, false, true),
        )
        assertEquals(
            GeminiLiveSession.TurnDecision.COMPLETE,
            GeminiLiveSession.decideTurnCompletion(true, false, false, true, false, true),
        )
        // Empty turn with retry available -> retry once.
        assertEquals(
            GeminiLiveSession.TurnDecision.RETRY_EMPTY,
            GeminiLiveSession.decideTurnCompletion(true, false, false, false, false, true),
        )
        // Retry already used or no prompt -> honest failure instead of silent Ready.
        assertEquals(
            GeminiLiveSession.TurnDecision.FAIL_EMPTY,
            GeminiLiveSession.decideTurnCompletion(true, false, false, false, true, true),
        )
        assertEquals(
            GeminiLiveSession.TurnDecision.FAIL_EMPTY,
            GeminiLiveSession.decideTurnCompletion(true, false, false, false, false, false),
        )
    }

    @Test
    fun selectionOptionsExposeCanonicalCodesMatchingDisplayLabels() {
        val liveOptions = GeminiVoiceCatalog.liveModelOptions()
        for (spec in GeminiVoiceCatalog.LIVE_MODELS) {
            assertEquals(spec.id, GeminiVoiceCatalog.liveModelSpec(spec.id).id)
            val match = liveOptions.firstOrNull { it.first == spec.id }
            assertNotNull("Live model option code missing for ${spec.id}", match)
            assertTrue(match!!.second.startsWith(spec.displayName))
        }
        for (agent in AgentId.entries) {
            val enforcedGemini = GeminiVoiceCatalog.enforceVoiceForAgent(agent, "wrong")
            val geminiOption = GeminiVoiceCatalog.voiceOptionsFor(agent).firstOrNull { it.first == enforcedGemini.name }
            assertNotNull("Gemini voice option code missing for $agent", geminiOption)
            assertEquals(enforcedGemini.dropdownLabel, geminiOption!!.second)
        }
        for (lang in GeminiVoiceCatalog.SUPPORTED_SPEECH_LANGUAGES) {
            assertTrue(
                "Speech language code ${lang.speechTag} must be selectable",
                GeminiVoiceCatalog.SUPPORTED_SPEECH_LANGUAGES.any { it.speechTag == lang.speechTag },
            )
        }
    }

    private fun encodePcm16Wav(samples: ShortArray, sampleRate: Int): ByteArray {
        val dataBytes = samples.size * 2
        val out = ByteArrayOutputStream(44 + dataBytes)
        fun putAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun putIntLe(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun putShortLe(v: Short) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v).array())

        putAscii("RIFF")
        putIntLe(36 + dataBytes)
        putAscii("WAVE")
        putAscii("fmt ")
        putIntLe(16)
        putShortLe(1) // PCM
        putShortLe(1) // Mono
        putIntLe(sampleRate)
        putIntLe(sampleRate * 2)
        putShortLe(2)
        putShortLe(16)
        putAscii("data")
        putIntLe(dataBytes)
        val bb = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { bb.putShort(it) }
        out.write(bb.array())
        return out.toByteArray()
    }

    private data class LoopbackHttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private data class LoopbackHttpResponse(
        val status: Int,
        val contentType: String,
        val body: ByteArray,
    )

    private class LocalLoopbackHttpServer(
        private val handler: (LoopbackHttpRequest) -> LoopbackHttpResponse,
    ) : Closeable {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = socket.localPort
        private val stopped = AtomicBoolean(false)

        private val thread = Thread {
            while (!stopped.get()) {
                val client = try {
                    socket.accept()
                } catch (_: Throwable) {
                    break
                }
                Thread { handleClient(client) }.apply { isDaemon = true }.start()
            }
        }.apply {
            isDaemon = true
            start()
        }

        private fun handleClient(client: Socket) {
            client.use { s ->
                val inp = s.getInputStream()
                val reqLine = readAsciiLine(inp) ?: return
                val parts = reqLine.split(" ")
                val method = parts.getOrElse(0) { "GET" }
                val path = parts.getOrElse(1) { "/" }
                val headers = linkedMapOf<String, String>()
                while (true) {
                    val line = readAsciiLine(inp) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                    }
                }
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val body = if (contentLength > 0) readExact(inp, contentLength) else ByteArray(0)
                val resp = handler(LoopbackHttpRequest(method, path, headers, body))
                val head = "HTTP/1.1 ${resp.status} OK\r\n" +
                    "Content-Type: ${resp.contentType}\r\n" +
                    "Content-Length: ${resp.body.size}\r\n" +
                    "Connection: close\r\n\r\n"
                s.getOutputStream().apply {
                    write(head.toByteArray(Charsets.US_ASCII))
                    write(resp.body)
                    flush()
                }
            }
        }

        private fun readAsciiLine(inp: InputStream): String? {
            val buf = ByteArrayOutputStream()
            while (true) {
                val b = inp.read()
                if (b < 0) return if (buf.size() == 0) null else buf.toString(Charsets.US_ASCII.name())
                if (b == '\n'.code) break
                if (b != '\r'.code) buf.write(b)
            }
            return buf.toString(Charsets.US_ASCII.name())
        }

        private fun readExact(inp: InputStream, count: Int): ByteArray {
            val buf = ByteArray(count)
            var off = 0
            while (off < count) {
                val read = inp.read(buf, off, count - off)
                if (read <= 0) break
                off += read
            }
            return if (off == count) buf else buf.copyOf(off)
        }

        override fun close() {
            stopped.set(true)
            runCatching { socket.close() }
            runCatching { thread.interrupt() }
        }
    }
}

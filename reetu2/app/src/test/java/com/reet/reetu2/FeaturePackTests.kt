package com.reet.reetu2

import com.reet.reetu2.agent.AutoAgentRouter
import com.reet.reetu2.ai.GeminiKeyPool
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ProxyConfig
import com.reet.reetu2.cloud.FirebaseConfigParser
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentUsage
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.UsageSummary
import com.reet.reetu2.phone.FloatingOverlayVisualPolicy
import com.reet.reetu2.phone.ReetForegroundTurnBus
import com.reet.reetu2.telemetry.TelemetryAiContextBuilder
import com.reet.reetu2.telemetry.TelemetrySnapshot
import com.reet.reetu2.ui.theme.JARVIS_CYBER_PALETTE
import com.reet.reetu2.voice.AudioVadEngine
import com.reet.reetu2.voice.SilentSpeechTranscriber
import com.reet.reetu2.voice.WavAudioCodec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FeaturePackTests {

    @Before
    fun setUp() {
        GeminiKeyPool.clearAllForTesting()
        ReetForegroundTurnBus.clearWakeGrace()
    }

    @After
    fun tearDown() {
        GeminiKeyPool.clearAllForTesting()
        ReetForegroundTurnBus.clearWakeGrace()
    }

    @Test
    fun jarvisPaletteAndOverlayUseCyberEmeraldAndCyanInsteadOfSkyBlue() {
        val accent = JARVIS_CYBER_PALETTE.accent
        val secondary = JARVIS_CYBER_PALETTE.hudSecondary
        // Cyan accent (G+B > R) and Emerald green secondary (green > blue)
        assertTrue(accent.green > accent.red)
        assertTrue(secondary.green > secondary.blue)

        val overlay = FloatingOverlayVisualPolicy.OverlayThemeVariant.JARVIS_CYBER
        assertEquals("#FF00F0FF", overlay.primaryHex)
        assertEquals("#FF00E676", overlay.accentHex)
    }

    @Test
    fun geminiKeyPoolParsesAndRotatesAcrossMultipleAccountsOnQuotaAndBudget() {
        val rawPool = """
            AIzaSyKeyOne1111111111111
            AIzaSyKeyTwo2222222222222, AIzaSyKeyThree3333333333
            AIzaSyKeyOne1111111111111
        """.trimIndent()
        val parsed = GeminiKeyPool.parseKeys(rawPool)
        assertEquals(3, parsed.size)

        // Initially Key #1 leads
        assertEquals("AIzaSyKeyOne1111111111111", GeminiKeyPool.selectActiveKey(rawPool, dailyBudgetPerKey = 1_000_000L))

        // Quota exhaustion on Key #1 rotates immediately to Key #2
        GeminiKeyPool.markQuotaExhausted("AIzaSyKeyOne1111111111111", "HTTP (429) RESOURCE_EXHAUSTED")
        assertEquals("AIzaSyKeyTwo2222222222222", GeminiKeyPool.selectActiveKey(rawPool, dailyBudgetPerKey = 1_000_000L))

        // Exceeding daily token budget on Key #2 rotates immediately to Key #3
        GeminiKeyPool.recordUsage("AIzaSyKeyTwo2222222222222", 1_050_000L)
        assertEquals("AIzaSyKeyThree3333333333", GeminiKeyPool.selectActiveKey(rawPool, dailyBudgetPerKey = 1_000_000L))

        val summary = GeminiKeyPool.summarizePool(rawPool, dailyBudgetPerKey = 1_000_000L)
        assertEquals(3, summary.keyCount)
        assertEquals(3, summary.activeSlot)
        assertEquals(3_000_000L, summary.totalDailyBudget)
        assertEquals(1_050_000L, summary.totalTokensToday)
        assertEquals(1_950_000L, summary.remainingTokensToday)
        assertEquals(65, summary.remainingPercent)
    }

    @Test
    fun providerChainExpandsAllGeminiPoolKeysInHealthyOrder() {
        val rawPool = "AIzaKey1\nAIzaKey2\nAIzaKey3"
        GeminiKeyPool.recordUsage("AIzaKey1", 2_000_000L) // Key #1 over 1M cap

        val geminiCfg = ProviderConfig(
            id = "gemini",
            type = ProviderType.GEMINI,
            label = "Google Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            model = "gemini-2.5-flash",
            enabled = true,
        )
        val settings = AppSettings(
            activeModelKey = "gemini::gemini-2.5-flash",
            geminiDailyTokenBudgetPerKey = 1_000_000L,
        )
        val candidates = ProviderChain.buildCandidates(
            configs = listOf(geminiCfg),
            settings = settings,
            proxy = ProxyConfig(),
            apiKeyFor = { rawPool },
        )
        assertEquals(3, candidates.size)
        // Healthy Key #2 leads ahead of over-budget Key #1
        assertEquals("AIzaKey2", candidates[0].apiKey)
        assertEquals("AIzaKey3", candidates[1].apiKey)
        assertEquals("AIzaKey1", candidates[2].apiKey)
    }

    @Test
    fun autoAgentRouterRoutesTacticalVsCompanionAndRespectsExplicitWake() {
        assertEquals(
            AgentId.JARVIS,
            AutoAgentRouter.decideAgent("Instagram open karo", currentAgent = AgentId.REET),
        )
        assertEquals(
            AgentId.JARVIS,
            AutoAgentRouter.decideAgent("Check battery and ram status", currentAgent = AgentId.REET),
        )
        assertEquals(
            AgentId.REET,
            AutoAgentRouter.decideAgent("Kaise ho baby, ek joke sunao", currentAgent = AgentId.JARVIS),
        )
        assertEquals(
            AgentId.REET,
            AutoAgentRouter.decideAgent(
                userText = "Instagram open karo",
                currentAgent = AgentId.JARVIS,
                explicitWakeAgent = AgentId.REET,
            ),
        )
        assertEquals(
            AgentId.JARVIS,
            AutoAgentRouter.decideAgent(
                userText = "Okay",
                currentAgent = AgentId.JARVIS,
            ),
        )
    }

    @Test
    fun firebaseConfigParserExtractsProjectAndGoogleWebClientId() {
        val sampleGoogleServicesJson = """
            {
              "project_info": {
                "project_number": "1234567890",
                "project_id": "reet-ai-prod",
                "firebase_url": "https://reet-ai-prod.firebaseio.com"
              },
              "client": [
                {
                  "client_info": {
                    "mobilesdk_app_id": "1:1234567890:android:abcdef"
                  },
                  "oauth_client": [
                    { "client_id": "12345-android.apps.googleusercontent.com", "client_type": 1 },
                    { "client_id": "12345-webclient.apps.googleusercontent.com", "client_type": 3 }
                  ],
                  "api_key": [ { "current_key": "AIzaSyFirebaseWebKey123" } ]
                }
              ]
            }
        """.trimIndent()
        val parsed = FirebaseConfigParser.parseJson(sampleGoogleServicesJson)
        assertNotNull(parsed)
        assertEquals("reet-ai-prod", parsed!!.projectId)
        assertEquals("1:1234567890:android:abcdef", parsed.appId)
        assertEquals("AIzaSyFirebaseWebKey123", parsed.apiKey)
        assertEquals("https://reet-ai-prod.firebaseio.com", parsed.databaseUrl)
        assertEquals("12345-webclient.apps.googleusercontent.com", parsed.googleWebClientId)
    }

    @Test
    fun telemetrySummaryIncludesRealMetricsAndHonestNaForMissingSensors() {
        val snap = TelemetrySnapshot(
            batteryPercent = 82,
            batteryStatus = "Charging",
            isCharging = true,
            pluggedType = "USB-C PD",
            ramTotalBytes = 8L * 1024 * 1024 * 1024,
            ramUsedBytes = 4L * 1024 * 1024 * 1024,
            ramUsedPercent = 50,
            storageTotalBytes = 128L * 1024 * 1024 * 1024,
            storageUsedBytes = 64L * 1024 * 1024 * 1024,
            storageFreeBytes = 64L * 1024 * 1024 * 1024,
            storageUsedPercent = 50,
            cpuUsagePercent = null,
            cpuMetricLabel = "Unsupported",
            gpuRenderer = null,
            deviceModel = "Test Phone",
            androidVersion = "Android 15",
            wifiConnected = true,
            wifiSsid = "Home5G",
            nowMillis = 1_700_000_000_000L,
            uptimeMillis = 3600_000L,
        )
        val summary = TelemetryAiContextBuilder.formatSummary(
            t = snap,
            foregroundAppLabel = "com.instagram.android",
            unreadEmails = 3,
            latestEmailSummary = "Alice: Build ready",
        )
        assertTrue(summary.contains("82%"))
        assertTrue(summary.contains("50% used"))
        assertTrue(summary.contains("CPU: Unsupported"))
        assertTrue(summary.contains("GPU: N/A"))
        assertTrue(summary.contains("com.instagram.android"))
        assertTrue(summary.contains("Gmail unread=3"))
    }

    @Test
    fun usageSummaryExposesPerAgentTodayUsage() {
        val summary = UsageSummary(
            requestsToday = 3,
            tokensInToday = 900,
            tokensOutToday = 300,
            byAgentToday = mapOf(
                AgentId.REET to AgentUsage(requestsToday = 1, tokensInToday = 200, tokensOutToday = 100),
                AgentId.JARVIS to AgentUsage(requestsToday = 2, tokensInToday = 700, tokensOutToday = 200),
            ),
        )
        assertEquals(300L, summary.agentToday(AgentId.REET).tokensToday)
        assertEquals(900L, summary.agentToday(AgentId.JARVIS).tokensToday)
        assertEquals(1, summary.agentToday(AgentId.REET).requestsToday)
        assertEquals(700L, summary.agentToday(AgentId.JARVIS).tokensInToday)
    }

    @Test
    fun foregroundTurnBusPreservesWakeGraceAcrossAppSwitch() {
        val t0 = 10_000L
        assertFalse(ReetForegroundTurnBus.isWakeGraceActive(t0, 60_000L))
        ReetForegroundTurnBus.touchWakeGrace(t0)
        assertTrue(ReetForegroundTurnBus.isWakeGraceActive(t0 + 45_000L, 60_000L))
        assertFalse(ReetForegroundTurnBus.isWakeGraceActive(t0 + 65_000L, 60_000L))
        ReetForegroundTurnBus.clearWakeGrace()
        assertFalse(ReetForegroundTurnBus.isWakeGraceActive(t0 + 1_000L, 60_000L))
    }

    @Test
    fun audioVadEngineIgnoresSilenceAndCapturesSustainedSpeechWithPreRoll() {
        val vad = AudioVadEngine()
        val quietFrame = ShortArray(AudioVadEngine.FRAME_SAMPLES) { 40 } // ~0.003 normalized RMS
        val loudFrame = ShortArray(AudioVadEngine.FRAME_SAMPLES) { 6_000 } // ~0.44 normalized RMS

        // Calibrate + ambient silence + single short 2-frame knock should never trigger an utterance
        repeat(15) {
            val (_, ev) = vad.processFrame(quietFrame)
            assertTrue(ev is AudioVadEngine.Event.Idle)
        }
        repeat(2) { vad.processFrame(loudFrame) }
        repeat(6) {
            val (_, ev) = vad.processFrame(quietFrame)
            assertTrue(ev is AudioVadEngine.Event.Idle)
        }

        // Sustained speech (>= 12 frames = 240ms) followed by 42 trailing silence frames (~840ms)
        var triggeredSpeech = false
        repeat(16) {
            val (_, ev) = vad.processFrame(loudFrame)
            if (ev is AudioVadEngine.Event.SpeechActive) triggeredSpeech = true
        }
        assertTrue(triggeredSpeech)
        assertTrue(vad.isSpeechActive)

        var readyPcm: ShortArray? = null
        repeat(45) {
            val (_, ev) = vad.processFrame(quietFrame)
            if (ev is AudioVadEngine.Event.UtteranceReady) {
                readyPcm = ev.pcm16
            }
        }
        assertNotNull(readyPcm)
        assertFalse(vad.isSpeechActive)
        // Must include pre-roll + speech + trailing silence
        assertTrue(readyPcm!!.size > AudioVadEngine.FRAME_SAMPLES * 20)

        // WAV encode/decode roundtrip check
        val wav = AudioVadEngine.encodePcm16Wav(readyPcm!!)
        val decoded = WavAudioCodec.decodeWavPcm16(wav, AudioVadEngine.SAMPLE_RATE)
        assertEquals(AudioVadEngine.SAMPLE_RATE, decoded.sampleRate)
        assertEquals(readyPcm!!.size, decoded.pcm.size)
    }

    @Test
    fun hallucinationFilterAndSilentTranscriberParsersBehaveCleanly() {
        assertEquals("", AudioVadEngine.filterHallucination("EMPTY"))
        assertEquals("", AudioVadEngine.filterHallucination(" [Music] "))
        assertEquals("", AudioVadEngine.filterHallucination("..."))
        assertEquals("", AudioVadEngine.filterHallucination("Thanks for watching!"))
        assertEquals(
            "Hey Reet Instagram open karo",
            AudioVadEngine.filterHallucination("  \"Hey Reet Instagram open karo\" "),
        )
        assertEquals(
            "Thank you Reet",
            AudioVadEngine.filterHallucination("Thank you Reet"),
        )

        val geminiJson = """
            {
              "candidates": [
                { "content": { "parts": [ { "text": "Hey Jarvis battery check karo" } ] } }
              ],
              "usageMetadata": { "promptTokenCount": 320, "candidatesTokenCount": 12, "totalTokenCount": 332 }
            }
        """.trimIndent()
        assertEquals("Hey Jarvis battery check karo", SilentSpeechTranscriber.parseGeminiTranscript(geminiJson))
        assertEquals(332L, SilentSpeechTranscriber.extractGeminiUsageTokens(geminiJson))
        assertEquals(
            "Ab Maps kholo",
            SilentSpeechTranscriber.parseGroqTranscript("""{"text": " Ab Maps kholo "}"""),
        )
    }
}

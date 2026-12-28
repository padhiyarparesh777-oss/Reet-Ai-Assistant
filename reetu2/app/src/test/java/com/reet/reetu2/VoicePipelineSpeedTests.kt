package com.reet.reetu2

import com.reet.reetu2.ai.AgentLoopRunner
import com.reet.reetu2.ai.AiProvider
import com.reet.reetu2.ai.ChatEngine
import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.HostedFreeLlmApi
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ProviderCooldownTracker
import com.reet.reetu2.ai.ProviderReply
import com.reet.reetu2.ai.TokenUsage
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.voice.EdgeDirectTtsClient
import com.reet.reetu2.voice.EdgeDrmV2
import com.reet.reetu2.voice.NeuralTtsUtils
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePipelineSpeedTests {

    @Test
    fun edgeDrmV2ProducesBitExactTokensAndCalibratesClockSkew() {
        assertEquals(
            "2CD23A2CA0B2595A-F3C846C370E05F9CC83ACC5F995C5F5D87A4D0F14CE8936A0F902E64099E38A2",
            EdgeDrmV2.generateSecMsGecV2(1_700_000_000.0),
        )
        assertEquals(
            "F818742D1B5C9301-78034CADDD647F6395E2A1758601E111B312176D685D38CB4E1DB8200AC18758",
            EdgeDrmV2.generateSecMsGecV2(1_798_443_230.0),
        )

        val prevSkew = EdgeDrmV2.clockSkewSeconds
        try {
            EdgeDrmV2.clockSkewSeconds = 0L
            assertTrue(
                EdgeDrmV2.adjustClockSkewFromDateHeader(
                    "Mon, 28 Dec 2026 07:34:22 GMT",
                    clientUnixSec = 1_798_443_200L,
                ),
            )
            assertEquals(62L, EdgeDrmV2.clockSkewSeconds)
        } finally {
            EdgeDrmV2.clockSkewSeconds = prevSkew
        }
    }

    @Test
    fun directEdgeVoiceFormattingProducesValidSsmlInputs() {
        val (reetVoice, reetLocale) = EdgeDirectTtsClient.parseVoiceShortAndLocale(
            "en-IN-NeerjaExpressiveNeural - en-IN (Female)",
        )
        assertEquals("en-IN-NeerjaExpressiveNeural", reetVoice)
        assertEquals("en-IN", reetLocale)

        val (jarvisVoice, jarvisLocale) = EdgeDirectTtsClient.parseVoiceShortAndLocale(
            "en-IN-PrabhatNeural - en-IN (Male)",
        )
        assertEquals("en-IN-PrabhatNeural", jarvisVoice)
        assertEquals("en-IN", jarvisLocale)

        assertEquals("+2Hz", EdgeDirectTtsClient.pitchHzTag(1.03f))
        assertEquals("-2Hz", EdgeDirectTtsClient.pitchHzTag(0.97f))
        assertEquals("+4%", EdgeDirectTtsClient.rateTag(4))
        assertEquals(
            "A &amp; B &lt;tag&gt; &quot;hi&quot; &apos;ok&apos;",
            EdgeDirectTtsClient.escapeXml("A & B <tag> \"hi\" 'ok'"),
        )
    }

    @Test
    fun agentLoopRunnerPipelinesMultiSentenceFollowUpChunksWithoutDroppingText() = runBlocking {
        val early = mutableListOf<String>()
        val followUps = mutableListOf<String>()

        val outcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "Battery aur time batao")),
            settings = AppSettings(
                phoneControlEnabled = false,
                speakInlineVoiceReplies = true,
            ),
            conversationId = 1L,
            lastUserPrompt = "Battery aur time batao",
            speakOverride = true,
            voiceMuted = false,
            streamRound = { _, _, onDelta ->
                onDelta("Battery abhi 84 percent hai aur charging chal rahi hai. ")
                onDelta("Abhi shaam ke ek baj rahe hain. ")
                onDelta("Kya aur kuch check karun?")
                AgentLoopRunner.StreamRoundResult(
                    ok = true,
                    text = "Battery abhi 84 percent hai aur charging chal rahi hai. Abhi shaam ke ek baj rahe hain. Kya aur kuch check karun?",
                )
            },
            executeTool = { _, _ -> error("No tools") },
            onSpeakEarlyChunk = { early.add(it) },
            onSpeakFollowUpChunk = { followUps.add(it) },
            delayFn = {},
        )

        assertTrue(outcome.earlySpoken)
        assertEquals(1, early.size)
        assertEquals("Battery abhi 84 percent hai aur charging chal rahi hai.", early.first())
        assertTrue(
            "Follow-up sentences must stream seamlessly to TTS queue",
            followUps.joinToString(" ").contains("ek baj rahe hain"),
        )
        assertFalse(outcome.shouldSpeakFinal)
    }

    @Test
    fun voiceLatencyOptimizerPromotesFastRoutesWithoutOverridingCustomModels() {
        val providers = listOf(
            ProviderConfig("free", ProviderType.FREE, "Free AI", "https://text.pollinations.ai/openai", "openai-fast"),
            ProviderConfig("groq", ProviderType.GROQ, "Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-20b"),
            ProviderConfig("gemini", ProviderType.GEMINI, "Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash"),
            ProviderConfig("freellmapi", ProviderType.FREELLMAPI, "FreeLLMAPI", "https://example.com/v1", "auto"),
        )

        val autoOptimized = ChatEngine.optimizeForLowLatencyVoice(
            AppSettings(activeModelKey = ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY),
            providers,
            presetGroqKey = "gsk_test",
        )
        assertEquals(ModelCatalog.DEFAULT_GROQ_MODEL_KEY, autoOptimized.activeModelKey)

        val autoWithoutPresetGroq = ChatEngine.optimizeForLowLatencyVoice(
            AppSettings(activeModelKey = ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY),
            providers,
            presetGroqKey = "",
        )
        assertEquals("freellmapi::auto:fast", autoWithoutPresetGroq.activeModelKey)

        val freeOptimized = ChatEngine.optimizeForLowLatencyVoice(
            AppSettings(activeModelKey = ModelCatalog.DEFAULT_FREE_MODEL_KEY),
            providers,
            presetGroqKey = "gsk_test",
        )
        assertEquals(ModelCatalog.DEFAULT_GROQ_MODEL_KEY, freeOptimized.activeModelKey)
        assertEquals(ModelCatalog.DEFAULT_FREE_MODEL_KEY, freeOptimized.fallbackModelKey)

        val customKept = ChatEngine.optimizeForLowLatencyVoice(
            AppSettings(activeModelKey = "gemini::gemini-2.5-flash"),
            providers,
            presetGroqKey = "gsk_test",
        )
        assertEquals("gemini::gemini-2.5-flash", customKept.activeModelKey)

        assertTrue(NeuralTtsUtils.edgeVoicesFor(AgentId.REET).first().first.contains("(Female)"))
        assertTrue(NeuralTtsUtils.edgeVoicesFor(AgentId.JARVIS).any { it.first.contains("AndrewMultilingualNeural") && it.first.contains("(Male)") })
    }

    @Test
    fun voiceFastFailoverSkipsHostedColdStartRetriesAndRemainingAutoVariants() = runBlocking {
        val hostedConfig = ProviderConfig(
            "freellmapi",
            ProviderType.FREELLMAPI,
            HostedFreeLlmApi.HOSTED_PROVIDER_LABEL,
            "https://hosted.example/v1",
            "auto",
        )
        val hostedModels = ModelCatalog.modelsFor(hostedConfig)
        val autoCandidates = listOf("auto", "auto:fast", "auto:smart").map { id ->
            ProviderChain.Candidate(
                config = hostedConfig,
                model = hostedModels.first { it.id == id },
                apiKey = "hosted_key",
                label = "$id · Hosted",
                autoRouted = true,
            )
        }
        val freeConfig = ProviderConfig(
            "free",
            ProviderType.FREE,
            "Free AI",
            "https://free.example/openai",
            "openai-fast",
        )
        val freeCandidate = ProviderChain.Candidate(
            config = freeConfig,
            model = ModelCatalog.modelsFor(freeConfig).first { it.id == "openai-fast" },
            apiKey = "",
            label = "Free AI Fast",
        )
        val hosted = HostedFreeLlmApi.Hosted("https://hosted.example/v1", "hosted_key")
        var hostedAttempts = 0
        var freeAttempts = 0
        var warmUps = 0
        var emitted = ""
        val result = ProviderChain.execute(
            candidates = autoCandidates + freeCandidate,
            requestFor = { candidate ->
                ChatRequest(candidate.model.id, "", listOf(ChatTurn("user", "hi")))
            },
            providerFor = { candidate ->
                object : AiProvider {
                    override val label: String = candidate.label
                    override suspend fun stream(
                        request: ChatRequest,
                        onDelta: suspend (String) -> Unit,
                    ): ProviderReply {
                        if (candidate.config.type == ProviderType.FREELLMAPI) {
                            hostedAttempts++
                            return ProviderReply.Failure("Could not reach FreeLLMAPI (Hosted): (502)")
                        }
                        freeAttempts++
                        onDelta("Done")
                        return ProviderReply.Success("Done", TokenUsage(1, 1))
                    }
                }
            },
            onDelta = { emitted += it },
            hostedFor = { candidate ->
                hosted.takeIf { HostedFreeLlmApi.isSameHostedUrl(candidate.config.baseUrl, it) }
            },
            warmUpHosted = { warmUps++ },
            cooldownTracker = ProviderCooldownTracker(),
            fastFailover = true,
        )
        assertTrue(result.ok)
        assertEquals("Done", emitted)
        assertEquals(1, hostedAttempts)
        assertEquals(1, freeAttempts)
        assertEquals(0, warmUps)
        assertFalse(result.attemptedLabels.any { it.contains("auto:fast") || it.contains("auto:smart") })
    }

    @Test
    fun continuousMicBackoffAndForegroundExclusivityPreventStopStartGlitches() {
        val busyCode = android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY
        assertFalse(com.reet.reetu2.voice.ContinuousListeningPolicy.isFastRestartError(busyCode))
        assertEquals(250L, com.reet.reetu2.voice.ContinuousListeningPolicy.retryDelayMs(busyCode, 1))
        assertEquals(600L, com.reet.reetu2.voice.ContinuousListeningPolicy.retryDelayMs(busyCode, 2))
        assertEquals(1_200L, com.reet.reetu2.voice.ContinuousListeningPolicy.retryDelayMs(busyCode, 3))

        val fgAction = com.reet.reetu2.phone.BackgroundListeningPolicy.decide(
            stopping = false,
            settingsLoaded = true,
            foreground = true,
            screenInteractive = true,
            deviceLocked = false,
            hasMicPermission = true,
            micForegroundTypeReady = true,
            floatingPetEnabled = true,
            backgroundListeningEnabled = true,
            speaking = false,
            speechPending = false,
            streaming = false,
            requestInFlight = false,
            awaitingReply = false,
            activeOrPending = true,
            nowElapsed = 10_000L,
            notBeforeElapsed = 0L,
            audioBusy = false,
        )
        assertEquals(com.reet.reetu2.phone.BackgroundListeningAction.PAUSE, fgAction)
    }
}

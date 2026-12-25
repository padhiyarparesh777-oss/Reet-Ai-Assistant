package com.reet.reetu2

import com.reet.reetu2.agent.AgentActivityLog
import com.reet.reetu2.agent.AgentPhase
import com.reet.reetu2.agent.ScreenObservation
import com.reet.reetu2.agent.StateVerificationEngine
import com.reet.reetu2.agent.UIElementInfo
import com.reet.reetu2.agent.UIElementResolver
import com.reet.reetu2.ai.AgentLoopRunner
import com.reet.reetu2.ai.CallValidationResult
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ProviderRouter
import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.phone.PhoneExecutionResult
import com.reet.reetu2.ui.hud.CoreReactionModel
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.reduceOrbState
import com.reet.reetu2.vision.ScreenCapturePolicy
import com.reet.reetu2.vision.ScreenVisionStatus
import com.reet.reetu2.vision.SensitiveScreenDetector
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenVisionAndAgentTests {

    @Test
    fun screenCapturePolicyDeduplicatesStaticScreensAndAdaptsIntervals() {
        val frameA = IntArray(16 * 16) { 28 }
        val frameSame = IntArray(16 * 16) { 29 }
        val frameChanged = IntArray(16 * 16) { idx -> if (idx < 128) 235 else 20 }

        val sigA = ScreenCapturePolicy.computeBlockSignature(frameA, 16, 16)
        val sigSame = ScreenCapturePolicy.computeBlockSignature(frameSame, 16, 16)
        val sigChanged = ScreenCapturePolicy.computeBlockSignature(frameChanged, 16, 16)

        assertEquals(64, sigA.size)
        assertFalse(ScreenCapturePolicy.isMeaningfulChange(sigA, sigSame))
        assertTrue(ScreenCapturePolicy.isMeaningfulChange(sigA, sigChanged))
        assertTrue(ScreenCapturePolicy.normalizedDiffScore(sigA, sigChanged) > 0.3f)

        assertEquals(
            ScreenCapturePolicy.ACTIVE_INTERVAL_MS,
            ScreenCapturePolicy.adaptiveIntervalMs(sessionActive = true, agentActing = true, lastChangeAgeMs = 10_000L),
        )
        assertEquals(
            ScreenCapturePolicy.STEADY_INTERVAL_MS,
            ScreenCapturePolicy.adaptiveIntervalMs(sessionActive = true, agentActing = false, lastChangeAgeMs = 9_000L),
        )
        assertEquals(
            ScreenCapturePolicy.IDLE_INTERVAL_MS,
            ScreenCapturePolicy.adaptiveIntervalMs(sessionActive = false, agentActing = false, lastChangeAgeMs = 9_000L),
        )

        assertTrue(ScreenCapturePolicy.shouldProcessFrame(ScreenVisionStatus.CAPTURING, screenInteractive = true, deviceLocked = false))
        assertFalse(ScreenCapturePolicy.shouldProcessFrame(ScreenVisionStatus.CAPTURING, screenInteractive = true, deviceLocked = true))
        assertFalse(ScreenCapturePolicy.shouldProcessFrame(ScreenVisionStatus.CAPTURING, screenInteractive = false, deviceLocked = false))
        assertFalse(ScreenCapturePolicy.shouldProcessFrame(ScreenVisionStatus.PAUSED, screenInteractive = true, deviceLocked = false))
        assertFalse(ScreenCapturePolicy.shouldProcessFrame(ScreenVisionStatus.STOPPED, screenInteractive = true, deviceLocked = false))
    }

    @Test
    fun sensitiveScreenDetectorFlagsLockSecurePasswordsUpiAndOtp() {
        assertTrue(
            SensitiveScreenDetector.assess(
                packageName = "com.google.android.youtube",
                deviceLocked = true,
            ).isSensitive,
        )
        assertTrue(
            SensitiveScreenDetector.assess(
                packageName = "com.google.android.youtube",
                secureWindowDetected = true,
            ).isSensitive,
        )
        assertTrue(
            SensitiveScreenDetector.assess(
                packageName = "com.example.login",
                hasPasswordField = true,
            ).isSensitive,
        )
        assertTrue(
            SensitiveScreenDetector.assess(
                packageName = "com.phonepe.app",
            ).isSensitive,
        )
        assertTrue(
            SensitiveScreenDetector.assess(
                packageName = "com.example.checkout",
                visibleLabels = listOf("Enter OTP sent to 98xxxx10", "Continue"),
            ).isSensitive,
        )
        assertFalse(
            SensitiveScreenDetector.assess(
                packageName = "com.google.android.youtube",
                activityClass = "HomeActivity",
                visibleLabels = listOf("Search", "Subscriptions", "Krishna bhajan"),
            ).isSensitive,
        )
    }

    @Test
    fun uiElementResolverAndStateVerificationEngineWorkAccurately() {
        val elements = listOf(
            UIElementInfo(0, "input", "Password", resourceId = "pwd", editable = true, password = true, width = 400, height = 80, centerX = 300f, centerY = 200f),
            UIElementInfo(1, "button", "Next Step", resourceId = "btn_next_disabled", clickable = true, enabled = false, width = 200, height = 60, centerX = 200f, centerY = 400f),
            UIElementInfo(2, "button", "Next", resourceId = "btn_next", clickable = true, enabled = true, width = 200, height = 60, centerX = 500f, centerY = 900f),
            UIElementInfo(3, "input", "Search YouTube", resourceId = "search_edit_text", editable = true, enabled = true, width = 600, height = 70, centerX = 450f, centerY = 120f),
        )

        val resolvedNext = UIElementResolver.resolveBest(elements, "next", requireClickable = true)
        assertNotNull(resolvedNext)
        assertEquals(2, resolvedNext?.index)

        val resolvedPwd = UIElementResolver.resolveBest(elements, "password", requireEditable = true)
        assertNull("Password fields must never be resolved for autonomous entry", resolvedPwd)

        val before = ScreenObservation(
            packageName = "com.android.launcher",
            uiEventSeq = 10L,
            elements = listOf(elements[2]),
        )
        val afterOpen = ScreenObservation(
            packageName = "com.google.android.youtube",
            uiEventSeq = 12L,
            elements = listOf(elements[3]),
        )
        val openCheck = StateVerificationEngine.verify(
            tool = "open_app",
            args = mapOf("app" to "YouTube"),
            before = before,
            after = afterOpen,
        )
        assertTrue(openCheck.verified)
        assertTrue(openCheck.stateChanged)

        val errorScreen = ScreenObservation(
            packageName = "com.google.android.youtube",
            uiEventSeq = 13L,
            hasErrorDialog = true,
            errorSnippet = "No internet connection",
        )
        val errCheck = StateVerificationEngine.verify("tap_text", mapOf("text" to "Next"), afterOpen, errorScreen)
        assertFalse(errCheck.verified)
        assertEquals("No internet connection", errCheck.errorDetected)

        val typedAfter = ScreenObservation(
            packageName = "com.google.android.youtube",
            uiEventSeq = 15L,
            elements = listOf(
                UIElementInfo(0, "input", "Krishna bhajan", editable = true, width = 500, height = 60, centerX = 300f, centerY = 120f),
            ),
        )
        val typeCheck = StateVerificationEngine.verify(
            tool = "type_text",
            args = mapOf("text" to "Krishna bhajan"),
            before = afterOpen,
            after = typedAfter,
        )
        assertTrue(typeCheck.verified)
    }

    @Test
    fun phoneActionProtocolValidatesSchemaAndBoundsAndSanitizesArgs() {
        assertTrue(PhoneActionProtocol.validateAndSanitizeCall(PhoneActionCall("run_root")) is CallValidationResult.Invalid)
        assertTrue(PhoneActionProtocol.validateAndSanitizeCall(PhoneActionCall("nonexistent_tool")) is CallValidationResult.Invalid)
        assertTrue(PhoneActionProtocol.validateAndSanitizeCall(PhoneActionCall("set_brightness", mapOf("percent" to "150"))) is CallValidationResult.Invalid)
        assertTrue(PhoneActionProtocol.validateAndSanitizeCall(PhoneActionCall("set_alarm", mapOf("hour" to "25"))) is CallValidationResult.Invalid)
        assertTrue(PhoneActionProtocol.validateAndSanitizeCall(PhoneActionCall("tap_node", mapOf("index" to "-3"))) is CallValidationResult.Invalid)

        val validLongPress = PhoneActionProtocol.validateAndSanitizeCall(
            PhoneActionCall("long_press", mapOf("text" to "Message", "injected_extra" to "drop_me")),
        )
        assertTrue(validLongPress is CallValidationResult.Valid)
        val cleanCall = (validLongPress as CallValidationResult.Valid).call
        assertEquals("Message", cleanCall.args["text"])
        assertFalse(cleanCall.args.containsKey("injected_extra"))
    }

    @Test
    fun providerRouterPrefersVisionCapableCandidateOrFailsOverHonestly() {
        val textCfg = ProviderConfig(
            id = "groq",
            type = ProviderType.GROQ,
            label = "Groq",
            baseUrl = "https://api.groq.com/openai/v1",
            model = "openai/gpt-oss-20b",
        )
        val textSpec = ModelSpec(
            id = "openai/gpt-oss-20b",
            label = "GPT-OSS 20B",
            description = "Text reasoning",
            providerId = "groq",
            providerLabel = "Groq",
            supportsImages = false,
            supportsToolCalling = true,
        )
        val geminiCfg = ProviderConfig(
            id = "gemini",
            type = ProviderType.GEMINI,
            label = "Gemini",
            baseUrl = "https://generativelanguage.googleapis.com",
            model = "gemini-2.5-flash",
        )
        val geminiSpec = ModelSpec(
            id = "gemini-2.5-flash",
            label = "Gemini 2.5 Flash",
            description = "Multimodal",
            providerId = "gemini",
            providerLabel = "Gemini",
            supportsImages = true,
            supportsToolCalling = true,
        )

        val textCand = ProviderChain.Candidate(textCfg, textSpec, "gsk_123")
        val geminiCand = ProviderChain.Candidate(geminiCfg, geminiSpec, "AIza123")

        val routedToGemini = ProviderRouter.routeForVision(listOf(textCand, geminiCand), hasImages = true)
        assertTrue(routedToGemini.visionSupported)
        assertTrue(routedToGemini.switchedForVision)
        assertEquals("gemini::gemini-2.5-flash", routedToGemini.candidates.first().model.key)

        val routedToScout = ProviderRouter.routeForVision(listOf(textCand), hasImages = true)
        assertTrue(routedToScout.visionSupported)
        assertTrue(routedToScout.switchedForVision)
        assertEquals("meta-llama/llama-4-scout-17b-16e-instruct", routedToScout.candidates.first().model.id)

        val freeCfg = ProviderConfig(
            id = "free",
            type = ProviderType.FREE,
            label = "Free",
            baseUrl = "https://text.pollinations.ai",
            model = "openai-fast",
        )
        val freeSpec = ModelSpec(
            id = "openai-fast",
            label = "Free",
            description = "No key",
            providerId = "free",
            providerLabel = "Free",
            supportsImages = false,
            supportsToolCalling = false,
        )
        val noVision = ProviderRouter.routeForVision(
            listOf(ProviderChain.Candidate(freeCfg, freeSpec, "")),
            hasImages = true,
        )
        assertFalse(noVision.visionSupported)
        assertTrue(noVision.capabilityNotice.isNotBlank())

        val stripped = ProviderRouter.sanitizeTurnsForModel(
            turns = listOf(ChatTurn("user", "See screen", listOf("data:image/jpeg;base64,AAA"))),
            modelSupportsImages = false,
        )
        assertTrue(stripped.first().imageDataUris.isEmpty())

        val schemas = ProviderRouter.buildOpenAiToolSpecMaps(ToolCatalog.llmAllowedTools(null).take(2))
        assertEquals(2, schemas.size)
        assertEquals("function", schemas[0]["type"])
    }

    @Test
    fun eightStateOrbReducerAndReactionModelRespondProperly() {
        assertEquals(
            OrbState.ANALYZING_SCREEN,
            reduceOrbState(listening = false, speaking = false, isStreaming = false, analyzingScreen = true),
        )
        assertEquals(
            OrbState.SUCCESS,
            reduceOrbState(listening = false, speaking = false, isStreaming = false, recentOutcomeSuccess = true),
        )
        assertEquals(
            OrbState.ERROR,
            reduceOrbState(listening = false, speaking = false, isStreaming = false, recentOutcomeSuccess = false),
        )

        val model = CoreReactionModel()
        val scanStatic = model.settleStatic(OrbState.ANALYZING_SCREEN)
        assertTrue(scanStatic.scanPulse > 0.5f)
        assertEquals(0f, scanStatic.alertTint, 0.01f)

        val errStatic = model.settleStatic(OrbState.ERROR)
        assertTrue(errStatic.alertTint > 0.9f)

        var stepFrame = model.current()
        for (i in 1..20) {
            stepFrame = model.step(1f / 60f, OrbState.ANALYZING_SCREEN, timeSec = i / 60f)
        }
        assertTrue(stepFrame.scanPulse > 0.25f)
    }

    @Test
    fun agentLoopExecutesNativeToolCallVerifiesScreenAndLogsActivity() = runBlocking {
        AgentActivityLog.clear()
        val beforeObs = ScreenObservation(
            packageName = "com.android.launcher",
            uiEventSeq = 1L,
            elements = listOf(
                UIElementInfo(0, "button", "YouTube", clickable = true, width = 120, height = 120, centerX = 200f, centerY = 400f),
            ),
        )
        val afterObs = ScreenObservation(
            packageName = "com.google.android.youtube",
            uiEventSeq = 5L,
            elements = listOf(
                UIElementInfo(0, "input", "Search", editable = true, width = 500, height = 80, centerX = 350f, centerY = 120f),
            ),
        )
        var screenPollCount = 0
        var round = 0
        val phases = mutableListOf<AgentPhase>()

        val outcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "YouTube kholo")),
            settings = AppSettings(
                phoneControlEnabled = true,
                allowAiPhoneActions = true,
                autoExecuteActions = true,
                multiStepAgent = true,
                screenVisionContextEnabled = true,
            ),
            conversationId = 1L,
            lastUserPrompt = "YouTube kholo",
            speakOverride = false,
            voiceMuted = true,
            streamRound = { _, _, _ -> error("multimodal callback expected") },
            streamRoundMultimodal = { _, _, frameUri, _ ->
                round++
                if (round == 1) {
                    assertTrue(frameUri.startsWith("data:image/jpeg"))
                    AgentLoopRunner.StreamRoundResult(
                        ok = true,
                        text = "YouTube open kar rahi hoon.",
                        modelLabel = "Gemini 2.5 Flash",
                        toolCalls = listOf(PhoneActionCall("open_app", mapOf("app" to "YouTube"))),
                    )
                } else {
                    AgentLoopRunner.StreamRoundResult(
                        ok = true,
                        text = "YouTube khul gaya.",
                        modelLabel = "Gemini 2.5 Flash",
                    )
                }
            },
            executeTool = { call, _ ->
                PhoneExecutionResult(
                    tool = call.tool,
                    ok = true,
                    message = "Opened YouTube.",
                    needsObservation = call.tool in ToolCatalog.observationTools,
                )
            },
            observeScreen = {
                screenPollCount++
                if (screenPollCount == 1) beforeObs else afterObs
            },
            awaitUiTransition = { _, _ -> true },
            getScreenFrame = { "data:image/jpeg;base64,FAKE" },
            isAccessibilityEnabled = { true },
            onPhaseChanged = { phases.add(it) },
            delayFn = {},
        )

        assertTrue(outcome.ok)
        assertEquals(1, outcome.actionOutcomes.size)
        assertTrue(outcome.actionOutcomes.first().ok)
        assertTrue(phases.contains(AgentPhase.PLANNING))
        assertTrue(phases.contains(AgentPhase.EXECUTING))
        assertTrue(phases.contains(AgentPhase.VERIFYING))
        assertTrue(AgentActivityLog.entries.value.isNotEmpty())
    }
}

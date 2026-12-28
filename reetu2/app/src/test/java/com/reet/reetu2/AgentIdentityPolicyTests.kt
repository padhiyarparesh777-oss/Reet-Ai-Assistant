package com.reet.reetu2

import com.reet.reetu2.agent.AgentActivityLog
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.agent.AgentPhase
import com.reet.reetu2.ai.AgentLoopRunner
import com.reet.reetu2.ai.ChatEngine
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.ToolPermission
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentMode
import com.reet.reetu2.core.AgentToolPermissions
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.ResponseStyle
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.phone.PhoneExecutionResult
import com.reet.reetu2.ui.hud.JarvisCoreGeometryFactory
import com.reet.reetu2.voice.VoxCpmVoiceCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentIdentityPolicyTests {

    @Test
    fun reetAndJarvisProfilesStayIndependentAcrossSwitches() {
        var settings = AppSettings()
        settings = AgentConfigPolicy.updateProfile(settings, AgentId.REET) { profile ->
            profile.copy(
                mode = AgentMode.PERSONAL_COMPANION,
                customInstructions = "Call me by first name warmly.",
                modelKey = "groq::llama-3.3-70b-versatile",
                voxcpmVoiceId = "reet_sweet",
                permissions = AgentToolPermissions(
                    phoneControlEnabled = true,
                    aiPhoneActionsEnabled = true,
                    webSearchEnabled = false,
                    memoryEnabled = true,
                ),
            )
        }
        settings = AgentConfigPolicy.updateProfile(settings, AgentId.JARVIS) { profile ->
            profile.copy(
                mode = AgentMode.AUTOMATION_AGENT,
                customInstructions = "Respond with tactical brevity.",
                modelKey = "openrouter::anthropic/claude-3.5-sonnet",
                voxcpmVoiceId = "jarvis_deep",
                permissions = AgentToolPermissions(
                    phoneControlEnabled = true,
                    aiPhoneActionsEnabled = true,
                    webSearchEnabled = true,
                    memoryEnabled = false,
                ),
            )
        }

        // Switching to JARVIS projects JARVIS settings without altering REET's profile.
        val jarvisActive = AgentConfigPolicy.switchAgent(settings, AgentId.JARVIS)
        assertEquals(AgentId.JARVIS, jarvisActive.activeAgent)
        assertEquals("Respond with tactical brevity.", jarvisActive.customInstructions)
        assertEquals("openrouter::anthropic/claude-3.5-sonnet", jarvisActive.activeModelKey)
        assertEquals("jarvis_deep", jarvisActive.voxcpmVoiceId)
        assertTrue(jarvisActive.webSearchEnabled)
        assertFalse(jarvisActive.autoSaveMemories)

        // Switching back to REET restores REET's distinct settings cleanly.
        val reetRestored = AgentConfigPolicy.switchAgent(jarvisActive, AgentId.REET)
        assertEquals(AgentId.REET, reetRestored.activeAgent)
        assertEquals("Call me by first name warmly.", reetRestored.customInstructions)
        assertEquals("groq::llama-3.3-70b-versatile", reetRestored.activeModelKey)
        assertEquals("reet_sweet", reetRestored.voxcpmVoiceId)
        assertFalse(reetRestored.webSearchEnabled)
        assertTrue(reetRestored.autoSaveMemories)
        assertEquals("Respond with tactical brevity.", reetRestored.jarvisProfile.customInstructions)
    }

    @Test
    fun profileJsonRoundTripPreservesAllIndependentFields() {
        val original = AgentConfigPolicy.defaultJarvisProfile().copy(
            mode = AgentMode.RESEARCH_AGENT,
            customInstructions = "Cite uncertainties clearly.",
            responseStyle = ResponseStyle.DETAILED,
            voxcpmVoiceId = "jarvis_analytic",
            voxcpmControlInstruction = "Calm deep male voice",
            voxcpmCfgValue = 2.4f,
            voxcpmInferenceSteps = 12,
            voiceSpeed = 1.15f,
            voicePitch = 0.92f,
            speechLanguage = "en-US",
            modelKey = "free::openai",
            fallbackModelKey = "free::mistral",
            permissions = AgentToolPermissions(
                phoneControlEnabled = false,
                aiPhoneActionsEnabled = false,
                multiStepAutomationEnabled = false,
                screenVisionEnabled = false,
                webSearchEnabled = true,
                memoryEnabled = false,
                notificationsAndEmailEnabled = true,
            ),
        )
        val encoded = AgentConfigPolicy.encodeProfileJson(original)
        val decoded = AgentConfigPolicy.decodeProfileJson(encoded, AgentConfigPolicy.defaultJarvisProfile())
        assertEquals(original.agentId, decoded.agentId)
        assertEquals(original.mode, decoded.mode)
        assertEquals(original.customInstructions, decoded.customInstructions)
        assertEquals(original.responseStyle, decoded.responseStyle)
        assertEquals(original.voxcpmVoiceId, decoded.voxcpmVoiceId)
        assertEquals(original.voxcpmControlInstruction, decoded.voxcpmControlInstruction)
        assertEquals(original.voxcpmCfgValue, decoded.voxcpmCfgValue, 0.001f)
        assertEquals(original.voxcpmInferenceSteps, decoded.voxcpmInferenceSteps)
        assertEquals(original.voiceSpeed, decoded.voiceSpeed, 0.001f)
        assertEquals(original.voicePitch, decoded.voicePitch, 0.001f)
        assertEquals(original.speechLanguage, decoded.speechLanguage)
        assertEquals(original.modelKey, decoded.modelKey)
        assertEquals(original.fallbackModelKey, decoded.fallbackModelKey)
        assertEquals(original.permissions, decoded.permissions)
    }

    @Test
    fun toolFilteringAndTruthfulnessNoticeEnforcePermissionsAndDisconnection() {
        val allGranted = setOf(
            ToolPermission.NONE,
            ToolPermission.ACCESSIBILITY,
            ToolPermission.WRITE_SETTINGS,
            ToolPermission.DND_ACCESS,
        )
        val disabledControl = AgentConfigPolicy.defaultJarvisProfile().copy(
            permissions = AgentToolPermissions(
                phoneControlEnabled = false,
                aiPhoneActionsEnabled = false,
                webSearchEnabled = true,
                memoryEnabled = false,
            ),
        )
        assertTrue(AgentConfigPolicy.filterAllowedTools(disabledControl, allGranted).isEmpty())

        val researchProfile = AgentConfigPolicy.defaultJarvisProfile().copy(
            mode = AgentMode.RESEARCH_AGENT,
            permissions = AgentToolPermissions(
                phoneControlEnabled = true,
                aiPhoneActionsEnabled = true,
                webSearchEnabled = false,
                memoryEnabled = true,
            ),
        )
        val researchTools = AgentConfigPolicy.filterAllowedTools(researchProfile, allGranted).map { it.name }.toSet()
        assertFalse("Research mode must exclude screen tap tools", "tap_text" in researchTools)
        assertTrue("device_status allowed", "device_status" in researchTools)

        val noticeNoSearch = AgentConfigPolicy.unavailableCapabilitiesNotice(
            agentConfig = researchProfile,
            settings = AppSettings(searchProvider = SearchProviderType.NONE),
            grantedOsPermissions = setOf(ToolPermission.NONE),
        )
        assertTrue(noticeNoSearch.contains("Accessibility Service is OFF"))
        assertTrue(noticeNoSearch.contains("Web Search is OFF"))

        val unconfiguredSearch = AgentConfigPolicy.defaultJarvisProfile().copy(
            permissions = AgentToolPermissions(webSearchEnabled = true),
        )
        val noticeUnconfigured = AgentConfigPolicy.unavailableCapabilitiesNotice(
            agentConfig = unconfiguredSearch,
            settings = AppSettings(searchProvider = SearchProviderType.NONE),
            grantedOsPermissions = allGranted,
        )
        assertTrue(noticeUnconfigured.contains("no Search Provider API"))
    }

    @Test
    fun chatEngineBuildsDistinctPromptsAndReservesMemoryByAgentPermission() {
        val memories = listOf(MemoryItem(id = 1L, docId = "m1", fact = "Favorite drink is chai", category = "preference"))
        val reetSettings = AgentConfigPolicy.switchAgent(AppSettings(), AgentId.REET)
        val jarvisSettings = AgentConfigPolicy.updateProfile(
            AgentConfigPolicy.switchAgent(AppSettings(), AgentId.JARVIS),
            AgentId.JARVIS,
        ) {
            it.copy(
                mode = AgentMode.SYSTEM_CONTROL,
                permissions = it.permissions.copy(memoryEnabled = false),
            )
        }

        val reetPrompt = ChatEngine.buildSystemPrompt(
            settings = reetSettings,
            memories = memories,
            query = "chai",
        )
        val jarvisPrompt = ChatEngine.buildSystemPrompt(
            settings = jarvisSettings,
            memories = memories,
            query = "chai",
        )

        assertTrue(reetPrompt.contains("You are REET AI"))
        assertTrue(reetPrompt.contains("Favorite drink is chai"))
        assertTrue(jarvisPrompt.contains("You are JARVIS AI"))
        assertFalse("Disabled memory permission must withhold personal memories", jarvisPrompt.contains("Favorite drink is chai"))
        assertNotEquals(reetPrompt, jarvisPrompt)
    }

    @Test
    fun voiceAgentSwitchParserAndActivityLogTrackAgentContext() {
        assertEquals(AgentId.JARVIS, AgentConfigPolicy.parseVoiceAgentSwitch("Switch to Jarvis"))
        assertEquals(AgentId.JARVIS, AgentConfigPolicy.parseVoiceAgentSwitch("activate jarvis ai"))
        assertEquals(AgentId.REET, AgentConfigPolicy.parseVoiceAgentSwitch("Switch to Reet"))
        assertEquals(AgentId.REET, AgentConfigPolicy.parseVoiceAgentSwitch("use reet ai"))
        assertNull(AgentConfigPolicy.parseVoiceAgentSwitch("What can Jarvis do?"))

        AgentActivityLog.clear()
        AgentActivityLog.setActiveAgentContext(AgentId.JARVIS, AgentMode.AUTOMATION_AGENT)
        AgentActivityLog.record(phase = AgentPhase.EXECUTING, title = "Ran automation step")
        val latest = AgentActivityLog.entries.value.last()
        assertEquals(AgentId.JARVIS, latest.agentId)
        assertEquals(AgentMode.AUTOMATION_AGENT, latest.agentMode)
        AgentActivityLog.clear()
    }

    @Test
    fun organicOrbitGeometryAndDualAgentVoicesAreConfigured() {
        val geom = JarvisCoreGeometryFactory.shared
        assertEquals(5600, geom.particleCount)
        assertTrue(geom.orbitVertexCount >= 400)
        assertTrue(geom.linkEdgeCount >= 1800)

        assertEquals(3, VoxCpmVoiceCatalog.FEMALE_VOICES.size)
        assertEquals(3, VoxCpmVoiceCatalog.MALE_VOICES.size)
        assertTrue(VoxCpmVoiceCatalog.voicesFor(AgentId.JARVIS).any { it.id == "jarvis_tactical" })
    }

    @Test
    fun legacyMigrationKeepsFlatConfigWhileSeparatingAgentDefaultsAndPrompts() {
        val legacy = AppSettings(
            phoneControlEnabled = false,
            allowAiPhoneActions = false,
            autoSaveMemories = false,
            notificationFeedEnabled = false,
            customInstructions = "Keep it short",
            activeModelKey = "groq::llama-3.3-70b-versatile",
            reetuStyle = ReetuStyle.JARVIS,
            jarvisModeEnabled = true,
        )
        val jarvisProfile = AgentConfigPolicy.profileFor(legacy, AgentId.JARVIS)
        assertEquals(AgentMode.SYSTEM_CONTROL, jarvisProfile.mode)
        assertEquals(ResponseStyle.CONCISE, jarvisProfile.responseStyle)
        assertEquals("Keep it short", jarvisProfile.customInstructions)
        assertEquals("groq::llama-3.3-70b-versatile", jarvisProfile.modelKey)
        assertFalse(jarvisProfile.permissions.phoneControlEnabled)
        assertFalse(jarvisProfile.permissions.memoryEnabled)
        assertFalse(jarvisProfile.permissions.notificationsAndEmailEnabled)
        assertEquals("jarvis_tactical", jarvisProfile.voxcpmVoiceId)

        val reetProfile = AgentConfigPolicy.profileFor(legacy, AgentId.REET)
        assertEquals(legacy.responseStyle, reetProfile.responseStyle)
        assertEquals("reet_warm", reetProfile.voxcpmVoiceId)
        assertEquals(
            AgentConfigPolicy.DEFAULT_REET_VOXCPM_VOICE,
            AgentConfigPolicy.profileFor(legacy.copy(voxcpmVoiceId = ""), AgentId.REET).voxcpmVoiceId,
        )
        assertFalse(reetProfile.permissions.notificationsAndEmailEnabled)

        // Configured REET remains REET even if the legacy flat style was JARVIS.
        val configuredReet = AgentConfigPolicy.switchAgent(
            legacy.copy(activeAgent = AgentId.REET, jarvisModeEnabled = false),
            AgentId.REET,
        )
        assertTrue(configuredReet.agentProfilesConfigured)
        assertEquals(AgentId.REET, configuredReet.activeAgent)
        assertEquals(ReetuStyle.JARVIS, configuredReet.reetuStyle)
        val reetPrompt = ChatEngine.buildSystemPrompt(settings = configuredReet)
        assertTrue(reetPrompt.contains("You are REET AI"))
        assertFalse(reetPrompt.contains("You are JARVIS AI"))

        // Independent notification/email permission projects through effective settings.
        val notificationsOff = AgentConfigPolicy.updateProfile(configuredReet, AgentId.REET) { profile ->
            profile.copy(permissions = profile.permissions.copy(notificationsAndEmailEnabled = false))
        }
        assertFalse(notificationsOff.notificationFeedEnabled)
        val jarvisNotificationsOn = AgentConfigPolicy.updateProfile(notificationsOff, AgentId.JARVIS) { profile ->
            profile.copy(permissions = profile.permissions.copy(notificationsAndEmailEnabled = true))
        }
        // Editing JARVIS must not mutate the active REET agent's effective permissions.
        assertFalse(jarvisNotificationsOn.notificationFeedEnabled)
        val switchedToJarvis = AgentConfigPolicy.switchAgent(jarvisNotificationsOn, AgentId.JARVIS)
        assertTrue(switchedToJarvis.notificationFeedEnabled)
        val switchedBackToReet = AgentConfigPolicy.switchAgent(switchedToJarvis, AgentId.REET)
        assertFalse(switchedBackToReet.notificationFeedEnabled)
        val notificationsBackOn = AgentConfigPolicy.updateProfile(switchedBackToReet, AgentId.REET) { profile ->
            profile.copy(permissions = profile.permissions.copy(notificationsAndEmailEnabled = true))
        }
        assertTrue(notificationsBackOn.notificationFeedEnabled)
    }

    @Test
    fun configuredResearchAgentBlocksDisallowedToolsBeforeExecution() = runBlocking {
        val base = AppSettings(
            activeModelKey = "free::openai-fast",
            phoneControlEnabled = true,
            allowAiPhoneActions = true,
            autoExecuteActions = true,
            multiStepAgent = true,
            screenVisionContextEnabled = true,
            autoSaveMemories = true,
            notificationFeedEnabled = true,
        )
        var settings = AgentConfigPolicy.switchAgent(base, AgentId.JARVIS)
        settings = AgentConfigPolicy.updateProfile(settings, AgentId.JARVIS) { profile ->
            profile.copy(
                mode = AgentMode.RESEARCH_AGENT,
                permissions = profile.permissions.copy(
                    phoneControlEnabled = true,
                    aiPhoneActionsEnabled = true,
                    memoryEnabled = true,
                ),
            )
        }
        assertEquals(AgentId.JARVIS, settings.activeAgent)
        val researchProfile = AgentConfigPolicy.profileFor(settings)
        val researchTools = AgentConfigPolicy.filterAllowedTools(
            researchProfile,
            setOf(ToolPermission.NONE, ToolPermission.ACCESSIBILITY, ToolPermission.WRITE_SETTINGS, ToolPermission.DND_ACCESS),
        ).map { it.name }.toSet()
        assertTrue("done" in researchTools)
        assertTrue("wait" in researchTools)
        assertFalse("open_app" in researchTools)

        var executed = 0
        val outcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "Research karo aur YouTube kholo")),
            settings = settings,
            conversationId = 9L,
            lastUserPrompt = "Research karo aur YouTube kholo",
            speakOverride = false,
            voiceMuted = true,
            streamRound = { _, _, _ ->
                AgentLoopRunner.StreamRoundResult(
                    ok = true,
                    text = "Research shuru kar raha hoon.",
                    modelLabel = "Test",
                    toolCalls = listOf(PhoneActionCall("open_app", mapOf("app" to "YouTube"))),
                )
            },
            executeTool = { call, _ ->
                executed++
                PhoneExecutionResult(tool = call.tool, ok = true, message = "Should not execute")
            },
            delayFn = {},
        )
        assertEquals(0, executed)
        val blocked = outcome.actionOutcomes.single()
        assertFalse(blocked.ok)
        assertTrue(blocked.message.contains("disabled for JARVIS AI"))
        assertTrue(blocked.message.contains(AgentMode.RESEARCH_AGENT.label))
    }
}

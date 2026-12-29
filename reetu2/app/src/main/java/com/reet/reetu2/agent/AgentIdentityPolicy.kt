package com.reet.reetu2.agent

import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.ai.ToolPermission
import com.reet.reetu2.ai.ToolSpec
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentMode
import com.reet.reetu2.core.AgentProfileConfig
import com.reet.reetu2.core.AgentToolPermissions
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.ResponseStyle
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.voice.GeminiVoiceCatalog
import com.reet.reetu2.voice.VoxCpmVoiceCatalog
import org.json.JSONObject
import java.util.Locale

/**
 * Pure-Kotlin configuration, capability gating, serialization, and switching policy
 * for REET AI (Neon Pink personal companion) and JARVIS AI (Cyan/Emerald tactical OS).
 */
object AgentConfigPolicy {

    const val DEFAULT_REET_GEMINI_VOICE = GeminiVoiceCatalog.DEFAULT_REET_VOICE
    const val DEFAULT_JARVIS_GEMINI_VOICE = GeminiVoiceCatalog.DEFAULT_JARVIS_VOICE
    const val DEFAULT_REET_VOXCPM_VOICE = VoxCpmVoiceCatalog.DEFAULT_REET_VOICE_ID
    const val DEFAULT_JARVIS_VOXCPM_VOICE = VoxCpmVoiceCatalog.DEFAULT_JARVIS_VOICE_ID

    private val NON_CONTROL_SAFE_TOOLS = setOf(
        "wait",
        "done",
        "device_status",
        "get_battery",
        "open_settings",
        "read_clipboard",
    )

    private val MEMORY_TOOLS = setOf(
        "remember_fact",
        "forget_fact",
        "list_memories",
        "save_note",
        "list_notes",
        "delete_note",
        "set_reminder",
    )

    private val SCREEN_VISION_TOOLS = setOf(
        "read_screen",
        "tap_text",
        "tap_node",
        "tap_xy",
        "tap_region",
        "long_press",
        "scroll",
        "swipe",
        "type_text",
        "press_send",
        "global_action",
        "android_control",
        "capture_screenshot",
        "press_key",
        "run_ui_plan",
    )

    private val RESEARCH_TOOLS = setOf(
        "wait",
        "done",
        "device_status",
        "get_battery",
        "list_memories",
        "remember_fact",
        "list_notes",
        "save_note",
        "query_calendar",
        "open_url",
    )

    fun defaultReetProfile(defaultModelKey: String = "free::openai-fast"): AgentProfileConfig = AgentProfileConfig(
        agentId = AgentId.REET,
        mode = AgentMode.PERSONAL_COMPANION,
        customInstructions = "",
        responseStyle = ResponseStyle.BALANCED,
        language = "auto",
        geminiVoiceName = DEFAULT_REET_GEMINI_VOICE,
        voxcpmVoiceId = DEFAULT_REET_VOXCPM_VOICE,
        voxcpmControlInstruction = "",
        voxcpmCfgValue = VoxCpmVoiceCatalog.DEFAULT_CFG_VALUE,
        voxcpmInferenceSteps = VoxCpmVoiceCatalog.DEFAULT_INFERENCE_STEPS,
        voiceSpeed = 1.0f,
        voicePitch = 1.03f,
        speechLanguage = "en-IN",
        modelKey = defaultModelKey.ifBlank { "free::openai-fast" },
        fallbackModelKey = "",
        permissions = AgentToolPermissions(
            phoneControlEnabled = true,
            aiPhoneActionsEnabled = true,
            multiStepAutomationEnabled = true,
            screenVisionEnabled = true,
            webSearchEnabled = false,
            memoryEnabled = true,
            notificationsAndEmailEnabled = true,
        ),
    )

    fun defaultJarvisProfile(defaultModelKey: String = "free::openai-fast"): AgentProfileConfig = AgentProfileConfig(
        agentId = AgentId.JARVIS,
        mode = AgentMode.SYSTEM_CONTROL,
        customInstructions = "",
        responseStyle = ResponseStyle.CONCISE,
        language = "auto",
        geminiVoiceName = DEFAULT_JARVIS_GEMINI_VOICE,
        voxcpmVoiceId = DEFAULT_JARVIS_VOXCPM_VOICE,
        voxcpmControlInstruction = "",
        voxcpmCfgValue = VoxCpmVoiceCatalog.DEFAULT_CFG_VALUE,
        voxcpmInferenceSteps = VoxCpmVoiceCatalog.DEFAULT_INFERENCE_STEPS,
        voiceSpeed = 1.04f,
        voicePitch = 0.97f,
        speechLanguage = "en-IN",
        modelKey = defaultModelKey.ifBlank { "free::openai-fast" },
        fallbackModelKey = "",
        permissions = AgentToolPermissions(
            phoneControlEnabled = true,
            aiPhoneActionsEnabled = true,
            multiStepAutomationEnabled = true,
            screenVisionEnabled = true,
            webSearchEnabled = false,
            memoryEnabled = true,
            notificationsAndEmailEnabled = true,
        ),
    )

    fun activeAgent(settings: AppSettings): AgentId =
        if (settings.activeAgent == AgentId.JARVIS || settings.jarvisModeEnabled) {
            AgentId.JARVIS
        } else {
            AgentId.REET
        }

    fun profileFor(settings: AppSettings, agentId: AgentId = activeAgent(settings)): AgentProfileConfig {
        if (!settings.agentProfilesConfigured) {
            val base = if (agentId == AgentId.JARVIS) defaultJarvisProfile() else defaultReetProfile()
            val flatPermissions = AgentToolPermissions(
                phoneControlEnabled = settings.phoneControlEnabled,
                aiPhoneActionsEnabled = settings.allowAiPhoneActions,
                multiStepAutomationEnabled = settings.multiStepAgent,
                screenVisionEnabled = settings.screenVisionContextEnabled,
                webSearchEnabled = settings.webSearchEnabled,
                memoryEnabled = settings.autoSaveMemories,
                notificationsAndEmailEnabled = settings.notificationFeedEnabled,
            )
            return if (agentId == AgentId.REET) {
                base.copy(
                    customInstructions = settings.customInstructions,
                    responseStyle = settings.responseStyle,
                    language = settings.language,
                    geminiVoiceName = GeminiVoiceCatalog.enforceVoiceForAgent(AgentId.REET, settings.geminiVoiceName).name,
                    voxcpmVoiceId = VoxCpmVoiceCatalog.enforceVoiceForAgent(AgentId.REET, settings.voxcpmVoiceId).id,
                    voxcpmControlInstruction = settings.voxcpmControlInstruction,
                    voxcpmCfgValue = settings.voxcpmCfgValue.coerceIn(1.0f, 5.0f),
                    voxcpmInferenceSteps = settings.voxcpmInferenceSteps.coerceIn(4, 30),
                    voiceSpeed = settings.voiceSpeed,
                    voicePitch = settings.voicePitch,
                    speechLanguage = settings.speechLanguage,
                    modelKey = ModelCatalog.migrateModelKeyIfRetired(settings.activeModelKey),
                    fallbackModelKey = ModelCatalog.migrateModelKeyIfRetired(settings.fallbackModelKey),
                    permissions = flatPermissions,
                )
            } else {
                // Legacy migration keeps the user's existing flat permissions/model/instructions,
                // while JARVIS enforces its tactical mode, concise style, and male voice.
                base.copy(
                    customInstructions = settings.customInstructions,
                    language = settings.language,
                    geminiVoiceName = DEFAULT_JARVIS_GEMINI_VOICE,
                    voxcpmVoiceId = DEFAULT_JARVIS_VOXCPM_VOICE,
                    modelKey = ModelCatalog.migrateModelKeyIfRetired(settings.activeModelKey),
                    fallbackModelKey = ModelCatalog.migrateModelKeyIfRetired(settings.fallbackModelKey),
                    permissions = flatPermissions,
                )
            }
        }
        val stored = when (agentId) {
            AgentId.REET -> settings.reetProfile.copy(agentId = AgentId.REET)
            AgentId.JARVIS -> settings.jarvisProfile.copy(agentId = AgentId.JARVIS)
        }
        return stored.copy(
            geminiVoiceName = GeminiVoiceCatalog.enforceVoiceForAgent(agentId, stored.geminiVoiceName).name,
            voxcpmVoiceId = VoxCpmVoiceCatalog.enforceVoiceForAgent(agentId, stored.voxcpmVoiceId).id,
            voxcpmCfgValue = stored.voxcpmCfgValue.coerceIn(1.0f, 5.0f),
            voxcpmInferenceSteps = stored.voxcpmInferenceSteps.coerceIn(4, 30),
            modelKey = ModelCatalog.migrateModelKeyIfRetired(stored.modelKey),
            fallbackModelKey = ModelCatalog.migrateModelKeyIfRetired(stored.fallbackModelKey),
        )
    }

    /**
     * Projects the active agent profile onto [AppSettings] so downstream subsystems
     * (ProviderChain, ChatEngine, TtsPlayer, AgentLoopRunner) honor each agent independently.
     */
    fun effectiveSettings(settings: AppSettings): AppSettings {
        val agent = activeAgent(settings)
        if (!settings.agentProfilesConfigured && agent == AgentId.REET) {
            val safeVoxVoice = VoxCpmVoiceCatalog.enforceVoiceForAgent(AgentId.REET, settings.voxcpmVoiceId).id
            val safeGeminiVoice = GeminiVoiceCatalog.enforceVoiceForAgent(AgentId.REET, settings.geminiVoiceName).name
            val safeModel = ModelCatalog.migrateModelKeyIfRetired(settings.activeModelKey)
            return if (safeVoxVoice == settings.voxcpmVoiceId && safeGeminiVoice == settings.geminiVoiceName && safeModel == settings.activeModelKey) {
                settings
            } else {
                settings.copy(
                    voxcpmVoiceId = safeVoxVoice,
                    geminiVoiceName = safeGeminiVoice,
                    activeModelKey = safeModel,
                )
            }
        }
        val profile = profileFor(settings, agent)
        return settings.copy(
            activeAgent = agent,
            jarvisModeEnabled = agent == AgentId.JARVIS,
            reetuStyle = if (agent == AgentId.JARVIS) ReetuStyle.JARVIS else settings.reetuStyle,
            customInstructions = profile.customInstructions,
            responseStyle = profile.responseStyle,
            language = profile.language,
            geminiVoiceName = GeminiVoiceCatalog.enforceVoiceForAgent(agent, profile.geminiVoiceName).name,
            voxcpmVoiceId = VoxCpmVoiceCatalog.enforceVoiceForAgent(agent, profile.voxcpmVoiceId).id,
            voxcpmControlInstruction = profile.voxcpmControlInstruction,
            voxcpmCfgValue = profile.voxcpmCfgValue.coerceIn(1.0f, 5.0f),
            voxcpmInferenceSteps = profile.voxcpmInferenceSteps.coerceIn(4, 30),
            voiceSpeed = profile.voiceSpeed,
            voicePitch = profile.voicePitch,
            speechLanguage = profile.speechLanguage,
            activeModelKey = ModelCatalog.migrateModelKeyIfRetired(profile.modelKey).ifBlank {
                ModelCatalog.migrateModelKeyIfRetired(settings.activeModelKey)
            },
            fallbackModelKey = ModelCatalog.migrateModelKeyIfRetired(profile.fallbackModelKey),
            webSearchEnabled = profile.permissions.webSearchEnabled,
            phoneControlEnabled = profile.permissions.phoneControlEnabled,
            allowAiPhoneActions = profile.permissions.aiPhoneActionsEnabled,
            multiStepAgent = profile.permissions.multiStepAutomationEnabled,
            screenVisionContextEnabled = profile.permissions.screenVisionEnabled,
            autoSaveMemories = profile.permissions.memoryEnabled,
            notificationFeedEnabled = profile.permissions.notificationsAndEmailEnabled,
            agentProfilesConfigured = true,
        )
    }

    fun switchAgent(settings: AppSettings, target: AgentId): AppSettings {
        val initialized = if (settings.agentProfilesConfigured) {
            settings
        } else {
            settings.copy(
                agentProfilesConfigured = true,
                reetProfile = profileFor(settings, AgentId.REET),
                jarvisProfile = profileFor(settings, AgentId.JARVIS),
            )
        }
        val switched = initialized.copy(
            activeAgent = target,
            jarvisModeEnabled = target == AgentId.JARVIS,
        )
        return effectiveSettings(switched).copy(
            reetProfile = initialized.reetProfile,
            jarvisProfile = initialized.jarvisProfile,
        )
    }

    fun updateProfile(
        settings: AppSettings,
        target: AgentId,
        transform: (AgentProfileConfig) -> AgentProfileConfig,
    ): AppSettings {
        val initialized = if (settings.agentProfilesConfigured) {
            settings
        } else {
            settings.copy(
                agentProfilesConfigured = true,
                reetProfile = profileFor(settings, AgentId.REET),
                jarvisProfile = profileFor(settings, AgentId.JARVIS),
            )
        }
        val updatedRaw = transform(profileFor(initialized, target)).copy(agentId = target)
        val updatedProfile = updatedRaw.copy(
            geminiVoiceName = GeminiVoiceCatalog.enforceVoiceForAgent(target, updatedRaw.geminiVoiceName).name,
            voxcpmVoiceId = VoxCpmVoiceCatalog.enforceVoiceForAgent(target, updatedRaw.voxcpmVoiceId).id,
            voxcpmCfgValue = updatedRaw.voxcpmCfgValue.coerceIn(1.0f, 5.0f),
            voxcpmInferenceSteps = updatedRaw.voxcpmInferenceSteps.coerceIn(4, 30),
            modelKey = ModelCatalog.migrateModelKeyIfRetired(updatedRaw.modelKey),
            fallbackModelKey = ModelCatalog.migrateModelKeyIfRetired(updatedRaw.fallbackModelKey),
        )
        val next = when (target) {
            AgentId.REET -> initialized.copy(reetProfile = updatedProfile)
            AgentId.JARVIS -> initialized.copy(jarvisProfile = updatedProfile)
        }
        return if (activeAgent(next) == target) effectiveSettings(next) else next
    }

    fun updateActiveProfile(
        settings: AppSettings,
        transform: (AgentProfileConfig) -> AgentProfileConfig,
    ): AppSettings = updateProfile(settings, activeAgent(settings), transform)

    /**
     * Filters executable tools strictly by BOTH the active agent's configured tool
     * permissions + Agent Mode AND real Android OS runtime permissions.
     */
    fun filterAllowedTools(
        agentConfig: AgentProfileConfig,
        grantedOsPermissions: Set<ToolPermission>?,
    ): List<ToolSpec> {
        val perms = agentConfig.permissions
        val baseOsAllowed = ToolCatalog.llmAllowedTools(grantedOsPermissions)
        if (!perms.phoneControlEnabled || !perms.aiPhoneActionsEnabled) {
            return if (perms.memoryEnabled) {
                baseOsAllowed.filter { it.name in MEMORY_TOOLS }
            } else {
                emptyList()
            }
        }
        return baseOsAllowed.filter { spec ->
            if (!perms.memoryEnabled && spec.name in MEMORY_TOOLS) return@filter false
            if (!perms.screenVisionEnabled && spec.name in SCREEN_VISION_TOOLS) return@filter false
            if (agentConfig.mode == AgentMode.RESEARCH_AGENT) {
                spec.name in RESEARCH_TOOLS
            } else {
                true
            }
        }
    }

    fun enabledCapabilitiesCount(config: AgentProfileConfig): Int {
        val p = config.permissions
        var count = 0
        if (p.phoneControlEnabled && p.aiPhoneActionsEnabled) count++
        if (p.multiStepAutomationEnabled) count++
        if (p.screenVisionEnabled) count++
        if (p.webSearchEnabled) count++
        if (p.memoryEnabled) count++
        if (p.notificationsAndEmailEnabled) count++
        return count
    }

    /**
     * Truthful capability audit string injected into system prompt so an agent never
     * claims an action or web search ran when tools/permissions/search are disconnected.
     */
    fun unavailableCapabilitiesNotice(
        agentConfig: AgentProfileConfig,
        settings: AppSettings,
        grantedOsPermissions: Set<ToolPermission>?,
    ): String {
        val lines = mutableListOf<String>()
        val perms = agentConfig.permissions
        if (!perms.phoneControlEnabled || !perms.aiPhoneActionsEnabled) {
            lines.add("Phone Control / Device Actions are DISABLED for ${agentConfig.agentId.displayName}. Do not claim to tap, change settings, or run phone actions.")
        } else if (grantedOsPermissions != null && ToolPermission.ACCESSIBILITY !in grantedOsPermissions) {
            lines.add("Android Accessibility Service is OFF. Screen reading and tap/scroll UI automation cannot execute until enabled in Permissions.")
        }
        if (agentConfig.mode == AgentMode.RESEARCH_AGENT && !perms.webSearchEnabled) {
            lines.add("Research Mode is selected while Web Search is OFF for this agent. Do not pretend you searched the live web.")
        } else if (perms.webSearchEnabled && settings.searchProvider == SearchProviderType.NONE) {
            lines.add("Web Search toggle is ON, but no Search Provider API (Tavily/Brave) is configured in Settings -> Hidden Advanced (long-press) -> Web search & proxy. Live web retrieval is unavailable.")
        }
        if (!perms.memoryEnabled) {
            lines.add("Personal Memory is DISABLED for ${agentConfig.agentId.displayName}. Do not claim to save memories.")
        }
        return lines.joinToString("\n")
    }

    fun activeConversationId(settings: AppSettings, agentId: AgentId = activeAgent(settings)): Long? =
        when (agentId) {
            AgentId.REET -> settings.reetActiveConversationId
            AgentId.JARVIS -> settings.jarvisActiveConversationId
        }

    fun withActiveConversationId(
        settings: AppSettings,
        agentId: AgentId,
        conversationId: Long?,
    ): AppSettings = when (agentId) {
        AgentId.REET -> settings.copy(reetActiveConversationId = conversationId)
        AgentId.JARVIS -> settings.copy(jarvisActiveConversationId = conversationId)
    }

    fun parseVoiceAgentSwitch(transcript: String): AgentId? {
        val norm = transcript.trim().lowercase(Locale.ROOT)
            .replace(Regex("""[.,!?;:"']+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (norm.isEmpty() || norm.contains("?") || norm.length > 70) return null
        val reetSwitches = listOf(
            Regex("""^(?:switch\s+to|activate|enable|open|call|use)\s+reet(?:\s+ai|\s+mode)?$"""),
            Regex("""^reet(?:\s+ai|\s+mode)?\s+(?:on|activate|chalu)$"""),
        )
        val jarvisSwitches = listOf(
            Regex("""^(?:switch\s+to|activate|enable|open|call|use)\s+jarvis(?:\s+ai|\s+mode)?$"""),
            Regex("""^jarvis(?:\s+ai|\s+mode)?\s+(?:on|activate|chalu)$"""),
        )
        return when {
            jarvisSwitches.any { it.matches(norm) } -> AgentId.JARVIS
            reetSwitches.any { it.matches(norm) } -> AgentId.REET
            else -> null
        }
    }

    fun encodeProfileJson(profile: AgentProfileConfig): String {
        val p = profile.permissions
        return JSONObject()
            .put("agentId", profile.agentId.name)
            .put("mode", profile.mode.name)
            .put("customInstructions", profile.customInstructions)
            .put("responseStyle", profile.responseStyle.name)
            .put("language", profile.language)
            .put("geminiVoiceName", GeminiVoiceCatalog.enforceVoiceForAgent(profile.agentId, profile.geminiVoiceName).name)
            .put("voxcpmVoiceId", VoxCpmVoiceCatalog.enforceVoiceForAgent(profile.agentId, profile.voxcpmVoiceId).id)
            .put("voxcpmControlInstruction", profile.voxcpmControlInstruction)
            .put("voxcpmCfgValue", profile.voxcpmCfgValue.coerceIn(1.0f, 5.0f).toDouble())
            .put("voxcpmInferenceSteps", profile.voxcpmInferenceSteps.coerceIn(4, 30))
            .put("voiceSpeed", profile.voiceSpeed.toDouble())
            .put("voicePitch", profile.voicePitch.toDouble())
            .put("speechLanguage", profile.speechLanguage)
            .put("modelKey", profile.modelKey)
            .put("fallbackModelKey", profile.fallbackModelKey)
            .put("phoneControlEnabled", p.phoneControlEnabled)
            .put("aiPhoneActionsEnabled", p.aiPhoneActionsEnabled)
            .put("multiStepAutomationEnabled", p.multiStepAutomationEnabled)
            .put("screenVisionEnabled", p.screenVisionEnabled)
            .put("webSearchEnabled", p.webSearchEnabled)
            .put("memoryEnabled", p.memoryEnabled)
            .put("notificationsAndEmailEnabled", p.notificationsAndEmailEnabled)
            .toString()
    }

    fun decodeProfileJson(raw: String, fallback: AgentProfileConfig): AgentProfileConfig {
        if (raw.isBlank()) return fallback
        return runCatching {
            val obj = JSONObject(raw)
            val mode = runCatching { AgentMode.valueOf(obj.optString("mode")) }.getOrDefault(fallback.mode)
            val style = runCatching { ResponseStyle.valueOf(obj.optString("responseStyle")) }.getOrDefault(fallback.responseStyle)
            val safeVoice = VoxCpmVoiceCatalog.enforceVoiceForAgent(
                fallback.agentId,
                obj.optString("voxcpmVoiceId", fallback.voxcpmVoiceId),
            ).id
            val safeGeminiVoice = GeminiVoiceCatalog.enforceVoiceForAgent(
                fallback.agentId,
                obj.optString("geminiVoiceName", fallback.geminiVoiceName),
            ).name
            AgentProfileConfig(
                agentId = fallback.agentId,
                mode = mode,
                customInstructions = obj.optString("customInstructions", fallback.customInstructions),
                responseStyle = style,
                language = obj.optString("language", fallback.language).ifBlank { "auto" },
                geminiVoiceName = safeGeminiVoice,
                voxcpmVoiceId = safeVoice,
                voxcpmControlInstruction = obj.optString("voxcpmControlInstruction", fallback.voxcpmControlInstruction),
                voxcpmCfgValue = obj.optDouble("voxcpmCfgValue", fallback.voxcpmCfgValue.toDouble()).toFloat().coerceIn(1.0f, 5.0f),
                voxcpmInferenceSteps = obj.optInt("voxcpmInferenceSteps", fallback.voxcpmInferenceSteps).coerceIn(4, 30),
                voiceSpeed = obj.optDouble("voiceSpeed", fallback.voiceSpeed.toDouble()).toFloat().coerceIn(0.6f, 1.6f),
                voicePitch = obj.optDouble("voicePitch", fallback.voicePitch.toDouble()).toFloat().coerceIn(0.6f, 1.6f),
                speechLanguage = obj.optString("speechLanguage", fallback.speechLanguage).ifBlank { "en-IN" },
                modelKey = ModelCatalog.migrateModelKeyIfRetired(
                    obj.optString("modelKey", fallback.modelKey).ifBlank { fallback.modelKey },
                ),
                fallbackModelKey = ModelCatalog.migrateModelKeyIfRetired(
                    obj.optString("fallbackModelKey", fallback.fallbackModelKey),
                ),
                permissions = AgentToolPermissions(
                    phoneControlEnabled = obj.optBoolean("phoneControlEnabled", fallback.permissions.phoneControlEnabled),
                    aiPhoneActionsEnabled = obj.optBoolean("aiPhoneActionsEnabled", fallback.permissions.aiPhoneActionsEnabled),
                    multiStepAutomationEnabled = obj.optBoolean("multiStepAutomationEnabled", fallback.permissions.multiStepAutomationEnabled),
                    screenVisionEnabled = obj.optBoolean("screenVisionEnabled", fallback.permissions.screenVisionEnabled),
                    webSearchEnabled = obj.optBoolean("webSearchEnabled", fallback.permissions.webSearchEnabled),
                    memoryEnabled = obj.optBoolean("memoryEnabled", fallback.permissions.memoryEnabled),
                    notificationsAndEmailEnabled = obj.optBoolean("notificationsAndEmailEnabled", fallback.permissions.notificationsAndEmailEnabled),
                ),
            )
        }.getOrDefault(fallback)
    }
}

package com.reet.reetu2.agent

import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.ai.ToolPermission
import com.reet.reetu2.ai.ToolSpec
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentMode
import com.reet.reetu2.core.AgentProfileConfig
import com.reet.reetu2.core.AgentToolPermissions
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.FISH_AUDIO_DEFAULT_REFERENCE_ID
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.ResponseStyle
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.core.TtsProviderType
import org.json.JSONObject
import java.util.Locale

/**
 * Pure-Kotlin configuration, capability gating, serialization, and switching policy
 * for REET AI (Neon Pink personal companion) and JARVIS AI (Cyan/Emerald tactical OS).
 */
object AgentConfigPolicy {

    const val DEFAULT_REET_EDGE_VOICE = "en-IN-NeerjaExpressiveNeural - en-IN (Female)"
    const val DEFAULT_JARVIS_EDGE_VOICE = "en-IN-PrabhatNeural - en-IN (Male)"
    const val DEFAULT_REET_ELEVEN_VOICE = "JNaMjd7t4u3EhgkVknn3"
    const val DEFAULT_JARVIS_ELEVEN_VOICE = "cjdvj1xfq4kI74qe4wz1"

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
    )

    private val RESEARCH_TOOLS = setOf(
        "device_status",
        "get_battery",
        "list_memories",
        "remember_fact",
        "list_notes",
        "save_note",
        "query_calendar",
        "open_url",
    )

    fun defaultReetProfile(): AgentProfileConfig = AgentProfileConfig(
        agentId = AgentId.REET,
        mode = AgentMode.PERSONAL_COMPANION,
        customInstructions = "",
        responseStyle = ResponseStyle.BALANCED,
        language = "auto",
        ttsProvider = TtsProviderType.EDGE_FREE,
        edgeVoice = DEFAULT_REET_EDGE_VOICE,
        elevenLabsVoiceId = DEFAULT_REET_ELEVEN_VOICE,
        fishAudioReferenceId = FISH_AUDIO_DEFAULT_REFERENCE_ID,
        voiceSpeed = 1.0f,
        voicePitch = 1.03f,
        speechLanguage = "en-IN",
        modelKey = "free::openai-fast",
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

    fun defaultJarvisProfile(): AgentProfileConfig = AgentProfileConfig(
        agentId = AgentId.JARVIS,
        mode = AgentMode.SYSTEM_CONTROL,
        customInstructions = "",
        responseStyle = ResponseStyle.CONCISE,
        language = "auto",
        ttsProvider = TtsProviderType.EDGE_FREE,
        edgeVoice = DEFAULT_JARVIS_EDGE_VOICE,
        elevenLabsVoiceId = DEFAULT_JARVIS_ELEVEN_VOICE,
        fishAudioReferenceId = FISH_AUDIO_DEFAULT_REFERENCE_ID,
        voiceSpeed = 1.04f,
        voicePitch = 0.97f,
        speechLanguage = "en-IN",
        modelKey = "free::openai-fast",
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
            return if (agentId == AgentId.REET) {
                base.copy(
                    customInstructions = settings.customInstructions,
                    responseStyle = settings.responseStyle,
                    language = settings.language,
                    ttsProvider = settings.ttsProvider,
                    edgeVoice = settings.edgeVoice.ifBlank { DEFAULT_REET_EDGE_VOICE },
                    elevenLabsVoiceId = settings.elevenLabsVoiceId.ifBlank { DEFAULT_REET_ELEVEN_VOICE },
                    fishAudioReferenceId = settings.fishAudioReferenceId,
                    voiceSpeed = settings.voiceSpeed,
                    voicePitch = settings.voicePitch,
                    speechLanguage = settings.speechLanguage,
                    modelKey = settings.activeModelKey,
                    fallbackModelKey = settings.fallbackModelKey,
                    permissions = AgentToolPermissions(
                        phoneControlEnabled = settings.phoneControlEnabled,
                        aiPhoneActionsEnabled = settings.allowAiPhoneActions,
                        multiStepAutomationEnabled = settings.multiStepAgent,
                        screenVisionEnabled = settings.screenVisionContextEnabled,
                        webSearchEnabled = settings.webSearchEnabled,
                        memoryEnabled = settings.autoSaveMemories,
                        notificationsAndEmailEnabled = settings.notificationFeedEnabled,
                    ),
                )
            } else {
                base
            }
        }
        return when (agentId) {
            AgentId.REET -> settings.reetProfile.copy(agentId = AgentId.REET)
            AgentId.JARVIS -> settings.jarvisProfile.copy(agentId = AgentId.JARVIS)
        }
    }

    /**
     * Projects the active agent profile onto [AppSettings] so downstream subsystems
     * (ProviderChain, ChatEngine, TtsPlayer, AgentLoopRunner) honor each agent independently.
     */
    fun effectiveSettings(settings: AppSettings): AppSettings {
        val agent = activeAgent(settings)
        if (!settings.agentProfilesConfigured && agent == AgentId.REET) {
            return settings
        }
        val profile = profileFor(settings, agent)
        return settings.copy(
            activeAgent = agent,
            jarvisModeEnabled = agent == AgentId.JARVIS,
            reetuStyle = if (agent == AgentId.JARVIS) ReetuStyle.JARVIS else settings.reetuStyle,
            customInstructions = profile.customInstructions,
            responseStyle = profile.responseStyle,
            language = profile.language,
            ttsProvider = profile.ttsProvider,
            edgeVoice = profile.edgeVoice,
            elevenLabsVoiceId = profile.elevenLabsVoiceId,
            fishAudioReferenceId = profile.fishAudioReferenceId,
            voiceSpeed = profile.voiceSpeed,
            voicePitch = profile.voicePitch,
            speechLanguage = profile.speechLanguage,
            activeModelKey = profile.modelKey.ifBlank { settings.activeModelKey },
            fallbackModelKey = profile.fallbackModelKey,
            webSearchEnabled = profile.permissions.webSearchEnabled,
            phoneControlEnabled = profile.permissions.phoneControlEnabled,
            allowAiPhoneActions = profile.permissions.aiPhoneActionsEnabled,
            multiStepAgent = profile.permissions.multiStepAutomationEnabled,
            screenVisionContextEnabled = profile.permissions.screenVisionEnabled,
            autoSaveMemories = profile.permissions.memoryEnabled,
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
        val updatedProfile = transform(profileFor(initialized, target)).copy(agentId = target)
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
            if (!perms.screenVisionEnabled && spec.name in SCREEN_VISION_TOOLS) {
                if (spec.requiredPermission == ToolPermission.ACCESSIBILITY) return@filter false
            }
            when (agentConfig.mode) {
                AgentMode.RESEARCH_AGENT ->
                    spec.name in RESEARCH_TOOLS || (perms.memoryEnabled && spec.name in MEMORY_TOOLS)
                AgentMode.PERSONAL_COMPANION ->
                    spec.name in RESEARCH_TOOLS || spec.name in MEMORY_TOOLS || spec.name in NON_CONTROL_SAFE_TOOLS ||
                        spec.name in setOf(
                            "open_app",
                            "play_music",
                            "media_control",
                            "play_youtube",
                            "play_spotify",
                            "set_alarm",
                            "set_timer",
                            "set_auto_rotate",
                            "quick_toggle",
                            "set_brightness",
                            "set_volume",
                            "toggle_flashlight",
                        )
                AgentMode.INTELLIGENT_ASSISTANT,
                AgentMode.SYSTEM_CONTROL,
                AgentMode.AUTOMATION_AGENT -> true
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
            lines.add("Web Search toggle is ON, but no Search Provider API (Tavily/Brave) is configured in Settings -> Web & Image. Live web retrieval is unavailable.")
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
            .put("ttsProvider", profile.ttsProvider.name)
            .put("edgeVoice", profile.edgeVoice)
            .put("elevenLabsVoiceId", profile.elevenLabsVoiceId)
            .put("fishAudioReferenceId", profile.fishAudioReferenceId)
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
            val tts = TtsProviderType.fromStored(obj.optString("ttsProvider", fallback.ttsProvider.name))
            AgentProfileConfig(
                agentId = fallback.agentId,
                mode = mode,
                customInstructions = obj.optString("customInstructions", fallback.customInstructions),
                responseStyle = style,
                language = obj.optString("language", fallback.language).ifBlank { "auto" },
                ttsProvider = tts,
                edgeVoice = obj.optString("edgeVoice", fallback.edgeVoice).ifBlank { fallback.edgeVoice },
                elevenLabsVoiceId = obj.optString("elevenLabsVoiceId", fallback.elevenLabsVoiceId),
                fishAudioReferenceId = obj.optString("fishAudioReferenceId", fallback.fishAudioReferenceId),
                voiceSpeed = obj.optDouble("voiceSpeed", fallback.voiceSpeed.toDouble()).toFloat().coerceIn(0.6f, 1.6f),
                voicePitch = obj.optDouble("voicePitch", fallback.voicePitch.toDouble()).toFloat().coerceIn(0.6f, 1.6f),
                speechLanguage = obj.optString("speechLanguage", fallback.speechLanguage).ifBlank { "en-IN" },
                modelKey = obj.optString("modelKey", fallback.modelKey).ifBlank { fallback.modelKey },
                fallbackModelKey = obj.optString("fallbackModelKey", fallback.fallbackModelKey),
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

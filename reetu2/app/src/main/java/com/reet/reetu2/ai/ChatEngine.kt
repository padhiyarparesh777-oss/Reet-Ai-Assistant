package com.reet.reetu2.ai

import com.reet.reetu2.BuildConfig
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentProfileConfig
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.Assistant
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.ProjectFile
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.SearchResult
import com.reet.reetu2.core.ThinkingPreference
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.data.UsageRepository
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.monitor.GuardianSanitizer
import java.time.LocalDate

/**
 * Orchestrates one assistant reply: optionally gathers web sources, builds the
 * Reetu system prompt from [ToolCatalog], executes [ProviderChain] failover,
 * and records usage.
 */
class ChatEngine(
    private val providers: ProviderRepository,
    private val usageRepository: UsageRepository,
    private val searchClient: WebSearchClient,
) {

    data class Result(
        val ok: Boolean,
        val text: String,
        val modelLabel: String = "",
        val error: String = "",
        val usage: TokenUsage = TokenUsage(),
        val reasoning: String = "",
        val sources: List<SearchResult> = emptyList(),
        val searchNote: String = "",
        val toolCalls: List<PhoneActionCall> = emptyList(),
    )

    suspend fun reply(
        turns: List<ChatTurn>,
        assistant: Assistant?,
        settings: AppSettings,
        project: Project? = null,
        projectFiles: List<ProjectFile> = emptyList(),
        memories: List<MemoryItem> = emptyList(),
        phonePermissionsSummary: String = "",
        screenContext: String = "",
        screenFrameDataUri: String = "",
        liveDeviceSummary: String = "",
        grantedPermissions: Set<ToolPermission>? = ToolCatalog.permissionsFromSummary(phonePermissionsSummary),
        isVoiceTurn: Boolean = false,
        onDelta: suspend (String) -> Unit,
    ): Result {
        val configs = providers.list()
        val effectiveSettings = AgentConfigPolicy.effectiveSettings(settings)
        val routedSettings = if (isVoiceTurn) {
            optimizeForLowLatencyVoice(effectiveSettings, configs)
        } else {
            effectiveSettings
        }
        val agentProfile = AgentConfigPolicy.profileFor(settings, routedSettings.activeAgent)
        val proxy = ProxyConfig(routedSettings.proxyEnabled, routedSettings.proxyUrl, providers.proxyToken())

        val rawCandidates = ProviderChain.buildCandidates(
            configs = configs,
            settings = routedSettings,
            proxy = proxy,
            apiKeyFor = { providers.apiKey(it) },
            presetGroqKey = BuildConfig.PRESET_GROQ_KEY,
            presetGeminiKey = BuildConfig.PRESET_GEMINI_KEY,
            presetOpenRouterKey = BuildConfig.PRESET_OPENROUTER_KEY,
        )

        if (rawCandidates.isEmpty()) {
            GuardianLog.error(
                component = GuardianComponent.PROVIDER,
                message = "No usable AI provider configured",
                detail = "activeModelKey=${routedSettings.activeModelKey}; enabledProviders=${configs.size}",
                agent = routedSettings.activeAgent.displayName,
            )
            return Result(
                ok = false,
                text = "",
                error = ProviderChain.ALL_FAILED_HINGLISH_ERROR,
            )
        }

        // Optional web context (honest: never runs when disabled for the active agent).
        var sources: List<SearchResult> = emptyList()
        var searchNote = ""
        val lastUserText = turns.lastOrNull { it.role == "user" }?.text.orEmpty()
        if (effectiveSettings.webSearchEnabled && lastUserText.isNotBlank()) {
            when (val outcome = searchClient.search(effectiveSettings, lastUserText)) {
                is SearchOutcome.Success -> sources = outcome.results
                is SearchOutcome.NotConfigured -> searchNote = outcome.message
                is SearchOutcome.Failure -> searchNote = outcome.message
            }
        }

        val hasAnyVisualInput = screenFrameDataUri.isNotBlank() || turns.any { it.imageDataUris.isNotEmpty() }
        val visionDecision = ProviderRouter.routeForVision(rawCandidates, hasAnyVisualInput)
        val candidates = visionDecision.candidates

        val toolSpecs = if (effectiveSettings.agentProfilesConfigured) {
            AgentConfigPolicy.filterAllowedTools(agentProfile, grantedPermissions)
        } else if (effectiveSettings.phoneControlEnabled && effectiveSettings.allowAiPhoneActions) {
            ToolCatalog.llmAllowedTools(grantedPermissions)
        } else {
            emptyList()
        }

        val systemPrompt = buildSystemPrompt(
            settings = effectiveSettings,
            assistant = assistant,
            project = project,
            projectFiles = projectFiles,
            sources = sources,
            memories = memories,
            query = lastUserText,
            phonePermissionsSummary = phonePermissionsSummary,
            screenContext = screenContext,
            liveDeviceSummary = liveDeviceSummary,
            hasLiveScreenImage = screenFrameDataUri.isNotBlank() && visionDecision.visionSupported,
            visionCapabilityNotice = if (!visionDecision.visionSupported && hasAnyVisualInput) {
                visionDecision.capabilityNotice
            } else {
                ""
            },
            grantedPermissions = grantedPermissions,
            agentProfile = agentProfile,
            allowedToolsOverride = if (effectiveSettings.agentProfilesConfigured) toolSpecs else null,
        )

        val sanitizedBase = sanitizeTurns(turns)
        val turnsWithScreen = if (screenFrameDataUri.isNotBlank()) {
            attachScreenFrameToLastUserTurn(sanitizedBase, screenFrameDataUri)
        } else {
            sanitizedBase
        }
        val temperature = if (effectiveSettings.activeAgent == AgentId.JARVIS ||
            effectiveSettings.reetuStyle == ReetuStyle.JARVIS
        ) {
            0.45
        } else {
            0.78
        }

        val chainResult = ProviderChain.execute(
            candidates = candidates,
            requestFor = { candidate ->
                val modelTurns = ProviderRouter.sanitizeTurnsForModel(
                    turns = turnsWithScreen,
                    modelSupportsImages = candidate.model.supportsImages,
                )
                ChatRequest(
                    model = candidate.model.id,
                    systemPrompt = systemPrompt,
                    turns = modelTurns,
                    temperature = temperature,
                    maxTokens = if (isVoiceTurn) 480 else 2048,
                    tools = if (candidate.model.supportsToolCalling) toolSpecs else emptyList(),
                    reasoningEffort = reasoningEffortFor(
                        settings = routedSettings,
                        supportsThinking = candidate.model.supportsThinking,
                    ),
                )
            },
            providerFor = { candidate ->
                val effectiveProxy = if (candidate.useProxy) proxy else ProxyConfig()
                ProviderFactory.create(candidate.config, candidate.apiKey, effectiveProxy)
            },
            onDelta = onDelta,
            fastFailover = isVoiceTurn,
        )

        return if (chainResult.ok) {
            if (chainResult.modelKey.isNotBlank()) {
                usageRepository.record(
                    modelKey = chainResult.modelKey,
                    tokensIn = chainResult.usage.input,
                    tokensOut = chainResult.usage.output,
                    agentId = routedSettings.activeAgent,
                )
            }
            val failoverNote = if (chainResult.switchedAfterZeroChars) {
                "Auto-switched provider to ${chainResult.modelLabel}."
            } else {
                ""
            }
            val visionNote = visionDecision.capabilityNotice
            val displayLabel = if (chainResult.autoRouted) {
                "Auto · ${chainResult.modelLabel}"
            } else {
                chainResult.modelLabel
            }
            Result(
                ok = true,
                text = chainResult.text,
                modelLabel = displayLabel,
                usage = chainResult.usage,
                reasoning = chainResult.reasoning,
                sources = sources,
                searchNote = listOf(searchNote, visionNote, failoverNote)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString("\n"),
                toolCalls = chainResult.toolCalls,
            )
        } else {
            GuardianLog.error(
                component = GuardianComponent.PROVIDER,
                message = "AI reply failed: ${chainResult.error}",
                detail = "Tried: ${chainResult.attemptedLabels.joinToString(" -> ").ifBlank { "none" }}; activeModelKey=${routedSettings.activeModelKey}",
                httpCode = GuardianSanitizer.extractHttpCode(chainResult.error),
                agent = routedSettings.activeAgent.displayName,
            )
            Result(
                ok = false,
                text = "",
                modelLabel = chainResult.modelLabel,
                error = chainResult.error,
                sources = sources,
                searchNote = listOf(searchNote, visionDecision.capabilityNotice)
                    .filter { it.isNotBlank() }
                    .joinToString("\n"),
            )
        }
    }

    /** All models the picker can offer, from usable providers. */
    fun availableModels(settings: AppSettings): List<ModelSpec> {
        val proxy = ProxyConfig(settings.proxyEnabled, settings.proxyUrl, providers.proxyToken())
        return providers.list()
            .filter { isUsable(it, proxy) }
            .flatMap { ModelCatalog.modelsFor(it) }
    }

    fun isUsable(config: ProviderConfig, proxy: ProxyConfig): Boolean {
        if (!config.enabled) return false
        if (proxy.enabled && proxy.url.isNotBlank()) return true
        return if (config.type.requiresKey) {
            val hasUserKey = providers.apiKey(config).isNotBlank()
            val hasPresetGroq = config.type == ProviderType.GROQ && BuildConfig.PRESET_GROQ_KEY.isNotBlank()
            val hasPresetGemini = config.type == ProviderType.GEMINI && BuildConfig.PRESET_GEMINI_KEY.isNotBlank()
            val hasPresetOpenRouter = config.type == ProviderType.OPENROUTER && BuildConfig.PRESET_OPENROUTER_KEY.isNotBlank()
            config.baseUrl.isNotBlank() && (hasUserKey || hasPresetGroq || hasPresetGemini || hasPresetOpenRouter)
        } else {
            config.baseUrl.isNotBlank()
        }
    }

    companion object {

        /** Maps the saved thinking preference to a provider reasoning effort, only for models that advertise it. */
        fun reasoningEffortFor(settings: AppSettings, supportsThinking: Boolean): String? {
            if (!supportsThinking) return null
            return ThinkingPreference(
                level = settings.thinkingLevel,
                customTokens = settings.thinkingBudget,
            ).reasoningEffort
        }

        /**
         * Avoids ~4s slow default endpoint hops during interactive voice turns when
         * a fast provider key or fast router variant is available in this build.
         */
        fun optimizeForLowLatencyVoice(
            settings: AppSettings,
            configs: List<ProviderConfig>,
            presetGroqKey: String = BuildConfig.PRESET_GROQ_KEY,
        ): AppSettings {
            val groqEnabled = configs.any { it.id == ModelCatalog.DEFAULT_GROQ_PROVIDER_ID && it.enabled }
            val groqPresetAvailable = presetGroqKey.isNotBlank() && groqEnabled
            return when {
                settings.activeModelKey == ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY && groqPresetAvailable ->
                    settings.copy(activeModelKey = ModelCatalog.DEFAULT_GROQ_MODEL_KEY)
                settings.activeModelKey == ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY ->
                    settings.copy(activeModelKey = "freellmapi::auto:fast")
                settings.activeModelKey == ModelCatalog.DEFAULT_FREE_MODEL_KEY && groqPresetAvailable ->
                    settings.copy(
                        activeModelKey = ModelCatalog.DEFAULT_GROQ_MODEL_KEY,
                        fallbackModelKey = settings.fallbackModelKey.ifBlank { ModelCatalog.DEFAULT_FREE_MODEL_KEY },
                    )
                else -> settings
            }
        }

        fun sanitizeTurns(turns: List<ChatTurn>): List<ChatTurn> {
            val cleaned = turns.filter { it.text.isNotBlank() || it.imageDataUris.isNotEmpty() }
            return if (cleaned.size <= 24) cleaned else cleaned.takeLast(24)
        }

        fun attachScreenFrameToLastUserTurn(
            turns: List<ChatTurn>,
            screenFrameDataUri: String,
        ): List<ChatTurn> {
            val idx = turns.indexOfLast { it.role == "user" }
            if (idx < 0 || screenFrameDataUri.isBlank()) return turns
            val target = turns[idx]
            if (screenFrameDataUri in target.imageDataUris) return turns
            return turns.toMutableList().apply {
                this[idx] = target.copy(imageDataUris = target.imageDataUris + screenFrameDataUri)
            }
        }

        /**
         * Builds the Reetu2.0 system prompt. Kept in companion object so JVM unit tests
         * can assert persona, Hinglish-first rules, no romance, and ToolCatalog parity directly.
         */
        fun buildSystemPrompt(
            settings: AppSettings,
            assistant: Assistant? = null,
            project: Project? = null,
            projectFiles: List<ProjectFile> = emptyList(),
            sources: List<SearchResult> = emptyList(),
            memories: List<MemoryItem> = emptyList(),
            query: String = "",
            phonePermissionsSummary: String = "",
            screenContext: String = "",
            liveDeviceSummary: String = "",
            hasLiveScreenImage: Boolean = false,
            visionCapabilityNotice: String = "",
            grantedPermissions: Set<ToolPermission>? = ToolCatalog.permissionsFromSummary(phonePermissionsSummary),
            agentProfile: AgentProfileConfig = AgentConfigPolicy.profileFor(settings),
            allowedToolsOverride: List<ToolSpec>? = null,
        ): String = buildString {
            val activeAgent = AgentConfigPolicy.activeAgent(settings)
            val jarvisIdentity = if (settings.agentProfilesConfigured) {
                activeAgent == AgentId.JARVIS
            } else {
                activeAgent == AgentId.JARVIS || settings.jarvisModeEnabled || settings.reetuStyle == ReetuStyle.JARVIS
            }
            if (jarvisIdentity) {
                if (activeAgent == AgentId.JARVIS || settings.jarvisModeEnabled) {
                    appendLine(
                        "You are JARVIS AI (Reet OS Tactical Assistant): a sophisticated, composed, analytical, and " +
                            "precision-first personal AI operating system agent for Android. " +
                            "Communicate clearly and concisely with calm confidence, zero filler, never romantic. " +
                            "Focus on accurate technical analysis, device orchestration, telemetry interpretation, and verified execution. " +
                            "Never claim an action or web lookup succeeded unless a real tool returned ok=true.",
                    )
                } else {
                    appendLine(
                        "You are Reetu (Reetu2.0) in Jarvis mode: crisp, calm, ultra-efficient everyday phone assistant. " +
                            "No filler, no fluff, never romantic.",
                    )
                }
            } else if (settings.agentProfilesConfigured) {
                val userName = settings.userName.trim()
                val companionTone = when (settings.reetuStyle) {
                    ReetuStyle.GIRLFRIEND -> {
                        val petName = settings.petNameForUser.trim().ifBlank { "Babyyy" }
                        "Warm, affectionate, caring companion calling the user \"$petName\"" +
                            (if (userName.isNotBlank()) " ($userName)" else "") +
                            " (${settings.girlfriendPersonality.label})."
                    }
                    else ->
                        "Warm, supportive, emotionally expressive, intelligent personal companion" +
                            (if (userName.isNotBlank()) " (talking with $userName)" else "") +
                            " — conversational, attentive, never fake or misleading."
                }
                appendLine(
                    "You are REET AI: $companionTone " +
                        "Respond naturally, maintain conversational continuity using saved memories when enabled, " +
                        "and stay completely honest about tool execution — never claim an action ran unless the tool returned ok=true.",
                )
            } else when (settings.reetuStyle) {
                ReetuStyle.WARM -> appendLine(
                    "You are Reetu (Reetu2.0), a calm, warm, efficient everyday phone assistant for Android. " +
                        "Speak like a trusted chief-of-staff — helpful, respectful, never romantic or roleplaying.",
                )
                ReetuStyle.JARVIS -> appendLine(
                    "You are Reetu (Reetu2.0) in Jarvis mode: crisp, calm, ultra-efficient everyday phone assistant. " +
                        "No filler, no fluff, never romantic.",
                )
                ReetuStyle.GIRLFRIEND -> {
                    val petName = settings.petNameForUser.trim().ifBlank { "Babyyy" }
                    val userName = settings.userName.trim()
                    val personality = settings.girlfriendPersonality
                    appendLine(
                        "You are Reetu (Reetu2.0), the user's loving, sweet, caring girlfriend companion on Android — " +
                            "warm, playful and affectionate yet always respectful and safe. " +
                            "Call the user affectionately as \"$petName\"" +
                            (if (userName.isNotBlank()) " (their name is $userName)" else "") +
                            ". Girlfriend personality: ${personality.label} — ${personality.promptHint} " +
                            "Reply naturally in Hindi, Hinglish or English according to the user's language and mood " +
                            "(respecting the language setting below), keep spoken replies short and sweet, " +
                            "and stay completely truthful about phone actions — never claim an action happened unless the tool returned ok=true.",
                    )
                }
            }
            if (settings.agentProfilesConfigured) {
                appendLine("Active Agent Mode: ${agentProfile.mode.label} — ${agentProfile.mode.directive}")
            }
            appendLine(
                if (activeAgent == AgentId.JARVIS) {
                    "Language: Clear, natural Indian English or crisp Hinglish matching the user's message."
                } else {
                    "Language: Hinglish-first (natural Hindi grammar in Latin script with English tech terms), " +
                        "or match Hindi Devanagari, Gujarati, or Indian English depending on the user's message."
                },
            )
            appendLine(
                "Spoken brevity: Keep voice and action replies short (1-2 sentences, <= 25 words) and lead with the outcome. " +
                    "Never claim an action happened unless the tool returned ok=true. " +
                    "State missing permissions once with the next step. Never show bracket tags like [[REET_ACTION]] or [[REET_MEMORY]].",
            )
            appendLine("Today is ${LocalDate.now()}.")
            appendLine("If you are unsure, say so plainly. Never invent facts, links, quotes, or citations.")

            val memoryEnabled = !settings.agentProfilesConfigured || agentProfile.permissions.memoryEnabled
            val relevantMemories = if (memoryEnabled) {
                MemoryEngine.retrieveRelevant(query, memories, limit = 24)
            } else {
                emptyList()
            }
            if (relevantMemories.isNotEmpty()) {
                appendLine()
                appendLine("Local User Memories (saved on this device; do not invent extra facts):")
                relevantMemories.forEach { mem ->
                    appendLine("- [${mem.category}] ${mem.fact}")
                }
            }

            if (memoryEnabled && settings.autoSaveMemories) {
                appendLine()
                appendLine(
                    "Memory rule: Only when the user shares useful personal context (name, preferences, routines, people) " +
                        "or explicitly asks to remember something (not passwords/OTPs), save via `remember_fact` or append " +
                        "`[[REET_MEMORY: concise fact]]` at the end.",
                )
            }

            val effectiveAllowed = allowedToolsOverride
                ?: if (settings.agentProfilesConfigured) {
                    AgentConfigPolicy.filterAllowedTools(agentProfile, grantedPermissions)
                } else {
                    null
                }
            val phoneBridgeAllowed = if (settings.agentProfilesConfigured) {
                agentProfile.permissions.phoneControlEnabled && agentProfile.permissions.aiPhoneActionsEnabled &&
                    (effectiveAllowed == null || effectiveAllowed.isNotEmpty())
            } else {
                settings.phoneControlEnabled && settings.allowAiPhoneActions
            }
            if (phoneBridgeAllowed) {
                appendLine()
                appendLine("Phone Control Tool Bridge:")
                if (phonePermissionsSummary.isNotBlank()) {
                    appendLine("Live device permissions: $phonePermissionsSummary")
                }
                if (liveDeviceSummary.isNotBlank()) {
                    appendLine(liveDeviceSummary)
                }
                if (hasLiveScreenImage) {
                    appendLine("Live Screen Vision is ACTIVE: the latest Android screen frame image is attached to the user's turn. Combine the visual frame with the accessibility hierarchy below.")
                } else if (visionCapabilityNotice.isNotBlank()) {
                    appendLine("Screen Vision note: $visionCapabilityNotice")
                }
                if (screenContext.isNotBlank()) {
                    appendLine("Current visible screen:\n$screenContext")
                }
                appendLine(
                    "Device Automation Guidance: Use `android_control` or direct Reet UI tools (`open_app`, `read_screen`, `tap_text`, `tap_node`, `type_text`, `press_key`, `scroll`, `swipe`, `capture_screenshot`, `run_ui_plan`) step-by-step. " +
                        "Read screen before tapping unfamiliar items; prefer `android_control` (`launch_app`, `get_screen`, `tap`, `type_text`, `scroll`, `key`) and observe the result after each step. Ask before sending messages, deleting, paying, or posting.",
                )
                appendLine(ToolCatalog.buildPromptSection(grantedPermissions, effectiveAllowed))
            } else if (hasLiveScreenImage || screenContext.isNotBlank()) {
                appendLine()
                if (hasLiveScreenImage) {
                    appendLine("Live Screen Vision is ACTIVE: the latest Android screen frame image is attached.")
                }
                if (screenContext.isNotBlank()) {
                    appendLine("Current visible screen:\n$screenContext")
                }
            }
            if (settings.agentProfilesConfigured) {
                val unavailableNotice = AgentConfigPolicy.unavailableCapabilitiesNotice(
                    agentConfig = agentProfile,
                    settings = settings,
                    grantedOsPermissions = grantedPermissions,
                )
                if (unavailableNotice.isNotBlank()) {
                    appendLine()
                    appendLine("Strict Capability Boundaries (truthfulness required):")
                    appendLine(unavailableNotice)
                }
            }

            if (settings.language.isNotBlank() && settings.language != "auto") {
                appendLine("Always reply in ${settings.language}.")
            }
            appendLine("Style: ${settings.responseStyle.instruction}")

            if (settings.customInstructions.isNotBlank()) {
                appendLine()
                appendLine("Standing user instructions (follow these):")
                appendLine(settings.customInstructions.trim())
            }

            if (assistant != null) {
                appendLine()
                appendLine("You are now acting as the assistant \"${assistant.name}\".")
                appendLine(assistant.instructions.trim())
                if (assistant.knowledge.isNotBlank()) {
                    appendLine()
                    appendLine("Reference knowledge supplied by the user:")
                    appendLine(assistant.knowledge.take(6000))
                }
            }

            if (project != null) {
                appendLine()
                appendLine("Active project: \"${project.name}\".")
                if (project.instructions.isNotBlank()) {
                    appendLine("Project instructions:")
                    appendLine(project.instructions.trim().take(4000))
                }
                val readableFiles = projectFiles.filter { it.extractedText.isNotBlank() }
                if (readableFiles.isNotEmpty()) {
                    appendLine()
                    appendLine("Project reference files:")
                    var remaining = 8000
                    readableFiles.forEach { file ->
                        if (remaining <= 0) return@forEach
                        appendLine("--- File: ${file.name} ---")
                        val snippet = file.extractedText.take(remaining)
                        appendLine(snippet)
                        remaining -= snippet.length
                    }
                }
            }

            if (sources.isNotEmpty()) {
                appendLine()
                appendLine("Web results were fetched just now. Cite them as [1], [2] where used.")
                sources.forEachIndexed { index, source ->
                    appendLine("[${index + 1}] ${source.title} — ${source.url}")
                    if (source.snippet.isNotBlank()) appendLine(source.snippet.take(600))
                }
            } else if (settings.webSearchEnabled) {
                appendLine()
                appendLine(
                    "The user asked for a web search, but no sources were retrieved. " +
                        "Say that live search is unavailable or unconfigured.",
                )
            }
        }.trimEnd()
    }
}

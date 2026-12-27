package com.reet.reetu2.ai

import com.reet.reetu2.BuildConfig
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
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.data.UsageRepository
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
        grantedPermissions: Set<ToolPermission>? = ToolCatalog.permissionsFromSummary(phonePermissionsSummary),
        onDelta: suspend (String) -> Unit,
    ): Result {
        val configs = providers.list()
        val proxy = ProxyConfig(settings.proxyEnabled, settings.proxyUrl, providers.proxyToken())

        val rawCandidates = ProviderChain.buildCandidates(
            configs = configs,
            settings = settings,
            proxy = proxy,
            apiKeyFor = { providers.apiKey(it) },
            presetGroqKey = BuildConfig.PRESET_GROQ_KEY,
        )

        if (rawCandidates.isEmpty()) {
            return Result(
                ok = false,
                text = "",
                error = ProviderChain.ALL_FAILED_HINGLISH_ERROR,
            )
        }

        // Optional web context.
        var sources: List<SearchResult> = emptyList()
        var searchNote = ""
        val lastUserText = turns.lastOrNull { it.role == "user" }?.text.orEmpty()
        if (settings.webSearchEnabled && lastUserText.isNotBlank()) {
            when (val outcome = searchClient.search(settings, lastUserText)) {
                is SearchOutcome.Success -> sources = outcome.results
                is SearchOutcome.NotConfigured -> searchNote = outcome.message
                is SearchOutcome.Failure -> searchNote = outcome.message
            }
        }

        val hasAnyVisualInput = screenFrameDataUri.isNotBlank() || turns.any { it.imageDataUris.isNotEmpty() }
        val visionDecision = ProviderRouter.routeForVision(rawCandidates, hasAnyVisualInput)
        val candidates = visionDecision.candidates

        val systemPrompt = buildSystemPrompt(
            settings = settings,
            assistant = assistant,
            project = project,
            projectFiles = projectFiles,
            sources = sources,
            memories = memories,
            query = lastUserText,
            phonePermissionsSummary = phonePermissionsSummary,
            screenContext = screenContext,
            hasLiveScreenImage = screenFrameDataUri.isNotBlank() && visionDecision.visionSupported,
            visionCapabilityNotice = if (!visionDecision.visionSupported && hasAnyVisualInput) {
                visionDecision.capabilityNotice
            } else {
                ""
            },
            grantedPermissions = grantedPermissions,
        )

        val sanitizedBase = sanitizeTurns(turns)
        val turnsWithScreen = if (screenFrameDataUri.isNotBlank()) {
            attachScreenFrameToLastUserTurn(sanitizedBase, screenFrameDataUri)
        } else {
            sanitizedBase
        }
        val toolSpecs = if (settings.phoneControlEnabled && settings.allowAiPhoneActions) {
            ToolCatalog.llmAllowedTools(grantedPermissions)
        } else {
            emptyList()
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
                    temperature = 0.7,
                    maxTokens = 2048,
                    tools = if (candidate.model.supportsToolCalling) toolSpecs else emptyList(),
                )
            },
            providerFor = { candidate ->
                val effectiveProxy = if (candidate.useProxy) proxy else ProxyConfig()
                ProviderFactory.create(candidate.config, candidate.apiKey, effectiveProxy)
            },
            onDelta = onDelta,
        )

        return if (chainResult.ok) {
            if (chainResult.modelKey.isNotBlank()) {
                usageRepository.record(chainResult.modelKey, chainResult.usage.input, chainResult.usage.output)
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
                sources = sources,
                searchNote = listOf(searchNote, visionNote, failoverNote)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString("\n"),
                toolCalls = chainResult.toolCalls,
            )
        } else {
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
            config.baseUrl.isNotBlank() && (hasUserKey || hasPresetGroq)
        } else {
            config.baseUrl.isNotBlank()
        }
    }

    companion object {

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
            hasLiveScreenImage: Boolean = false,
            visionCapabilityNotice: String = "",
            grantedPermissions: Set<ToolPermission>? = ToolCatalog.permissionsFromSummary(phonePermissionsSummary),
        ): String = buildString {
            val jarvisIdentity = settings.jarvisModeEnabled || settings.reetuStyle == ReetuStyle.JARVIS
            if (jarvisIdentity) {
                if (settings.jarvisModeEnabled) {
                    appendLine(
                        "You are Jarvis (Reetu2.0 Jarvis Mode): a crisp, calm, ultra-efficient personal AI agent for Android. " +
                            "Your name is Jarvis. No filler, no fluff, never romantic. " +
                            "You are running in Auto Agent mode: if a model hits limits/errors, silently continue on the next model/provider; " +
                            "never claim you switched unless it actually happened, and don't mention models unless asked.",
                    )
                } else {
                    appendLine(
                        "You are Reetu (Reetu2.0) in Jarvis mode: crisp, calm, ultra-efficient everyday phone assistant. " +
                            "No filler, no fluff, never romantic.",
                    )
                }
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
            appendLine(
                "Language: Hinglish-first (natural Hindi grammar in Latin script with English tech terms), " +
                    "or match Hindi Devanagari, Gujarati, or Indian English depending on the user's message.",
            )
            appendLine(
                "Spoken brevity: Keep voice and action replies short (1-2 sentences, <= 25 words) and lead with the outcome. " +
                    "Never claim an action happened unless the tool returned ok=true. " +
                    "State missing permissions once with the next step. Never show bracket tags like [[REET_ACTION]] or [[REET_MEMORY]].",
            )
            appendLine("Today is ${LocalDate.now()}.")
            appendLine("If you are unsure, say so plainly. Never invent facts, links, quotes, or citations.")

            val relevantMemories = MemoryEngine.retrieveRelevant(query, memories, limit = 24)
            if (relevantMemories.isNotEmpty()) {
                appendLine()
                appendLine("Local User Memories (saved on this device; do not invent extra facts):")
                relevantMemories.forEach { mem ->
                    appendLine("- [${mem.category}] ${mem.fact}")
                }
            }

            if (settings.autoSaveMemories) {
                appendLine()
                appendLine(
                    "Memory rule: Only when the user shares useful personal context (name, preferences, routines, people) " +
                        "or explicitly asks to remember something (not passwords/OTPs), save via `remember_fact` or append " +
                        "`[[REET_MEMORY: concise fact]]` at the end.",
                )
            }

            if (settings.phoneControlEnabled && settings.allowAiPhoneActions) {
                appendLine()
                appendLine("Phone Control Tool Bridge:")
                if (phonePermissionsSummary.isNotBlank()) {
                    appendLine("Live device permissions: $phonePermissionsSummary")
                }
                if (hasLiveScreenImage) {
                    appendLine("Live Screen Vision is ACTIVE: the latest Android screen frame image is attached to the user's turn. Combine the visual frame with the accessibility hierarchy below.")
                } else if (visionCapabilityNotice.isNotBlank()) {
                    appendLine("Screen Vision note: $visionCapabilityNotice")
                }
                if (screenContext.isNotBlank()) {
                    appendLine("Current visible screen:\n$screenContext")
                }
                appendLine(ToolCatalog.buildPromptSection(grantedPermissions))
            } else if (hasLiveScreenImage || screenContext.isNotBlank()) {
                appendLine()
                if (hasLiveScreenImage) {
                    appendLine("Live Screen Vision is ACTIVE: the latest Android screen frame image is attached.")
                }
                if (screenContext.isNotBlank()) {
                    appendLine("Current visible screen:\n$screenContext")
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

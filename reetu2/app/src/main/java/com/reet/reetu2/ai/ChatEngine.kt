package com.reet.reetu2.ai

import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.Assistant
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.ProjectFile
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.SearchResult
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.data.UsageRepository
import java.time.LocalDate

/**
 * Orchestrates one assistant reply: resolves the model, optionally gathers web
 * sources, builds the system prompt, streams the reply and records usage.
 *
 * Falls back to the configured fallback model only when no text was emitted yet,
 * so the user never sees two half answers.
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
    )

    private data class Attempt(val reply: ProviderReply, val emitted: Int)

    suspend fun reply(
        turns: List<ChatTurn>,
        assistant: Assistant?,
        settings: AppSettings,
        project: Project? = null,
        projectFiles: List<ProjectFile> = emptyList(),
        memories: List<MemoryItem> = emptyList(),
        phonePermissionsSummary: String = "",
        screenContext: String = "",
        onDelta: suspend (String) -> Unit,
    ): Result {
        val configs = providers.list()
        if (configs.isEmpty()) {
            return Result(
                ok = false,
                text = "",
                error = "No AI provider configured. Open Settings → AI Providers and add one.",
            )
        }

        val proxy = ProxyConfig(settings.proxyEnabled, settings.proxyUrl, providers.proxyToken())
        val usable = configs.filter { isUsable(it, proxy) }
        if (usable.isEmpty()) {
            return Result(
                ok = false,
                text = "",
                error = "No AI provider is connected. Add an API key in Settings → AI Providers, " +
                    "or enable the backend proxy.",
            )
        }

        val model = resolveModel(settings.activeModelKey, configs, usable)
            ?: return Result(
                ok = false,
                text = "",
                error = "No model selected. Tap the model name at the top and choose one.",
            )
        val config = configs.firstOrNull { it.id == model.providerId }
            ?: return Result(false, "", error = "The selected provider is no longer available.")
        val apiKey = providers.apiKey(config)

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
        )
        val provider = ProviderFactory.create(config, apiKey, proxy)
            ?: return Result(false, "", error = "${config.label} is missing a base URL.")

        val firstAttempt = attempt(
            provider = provider,
            model = model,
            config = config,
            turns = turns,
            systemPrompt = systemPrompt,
            onDelta = onDelta,
        )

        when (val reply = firstAttempt.reply) {
            is ProviderReply.Success -> {
                usageRepository.record(model.key, reply.usage.input, reply.usage.output)
                return Result(
                    ok = true,
                    text = reply.text,
                    modelLabel = modelLabel(config, model),
                    usage = reply.usage,
                    sources = sources,
                    searchNote = searchNote,
                )
            }

            is ProviderReply.Failure -> {
                val fallbackKey = settings.fallbackModelKey
                val canFallback = firstAttempt.emitted == 0 &&
                    fallbackKey.isNotBlank() &&
                    fallbackKey != model.key
                if (!canFallback) {
                    return Result(false, "", error = reply.message, sources = sources, searchNote = searchNote)
                }

                val fallbackModel = resolveModel(fallbackKey, configs, usable)
                    ?: return Result(false, "", error = reply.message)
                val fallbackConfig = configs.firstOrNull { it.id == fallbackModel.providerId }
                    ?: return Result(false, "", error = reply.message)
                val fallbackProvider = ProviderFactory.create(
                    fallbackConfig,
                    providers.apiKey(fallbackConfig),
                    proxy,
                ) ?: return Result(false, "", error = reply.message)

                val second = attempt(
                    provider = fallbackProvider,
                    model = fallbackModel,
                    config = fallbackConfig,
                    turns = turns,
                    systemPrompt = systemPrompt,
                    onDelta = onDelta,
                )
                return when (val secondReply = second.reply) {
                    is ProviderReply.Success -> {
                        usageRepository.record(
                            fallbackModel.key,
                            secondReply.usage.input,
                            secondReply.usage.output,
                        )
                        Result(
                            ok = true,
                            text = secondReply.text,
                            modelLabel = modelLabel(fallbackConfig, fallbackModel),
                            usage = secondReply.usage,
                            sources = sources,
                            searchNote = "$searchNote\n${reply.message} — switched to fallback.".trim(),
                        )
                    }
                    is ProviderReply.Failure -> Result(
                        ok = false,
                        text = "",
                        error = "${reply.message} Fallback also failed: ${secondReply.message}",
                        sources = sources,
                        searchNote = searchNote,
                    )
                }
            }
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
            config.baseUrl.isNotBlank() && providers.apiKey(config).isNotBlank()
        } else {
            config.baseUrl.isNotBlank()
        }
    }

    private suspend fun attempt(
        provider: AiProvider,
        model: ModelSpec,
        config: ProviderConfig,
        turns: List<ChatTurn>,
        systemPrompt: String,
        onDelta: suspend (String) -> Unit,
    ): Attempt {
        var emitted = 0
        val reply = provider.stream(
            ChatRequest(
                model = model.id,
                systemPrompt = systemPrompt,
                turns = sanitizeTurns(turns),
                temperature = 0.7,
                maxTokens = 2048,
            ),
        ) { chunk ->
            emitted += chunk.length
            onDelta(chunk)
        }
        return Attempt(reply, emitted)
    }

    private fun resolveModel(
        modelKey: String,
        all: List<ProviderConfig>,
        usable: List<ProviderConfig>,
    ): ModelSpec? {
        if (modelKey.isNotBlank()) {
            ModelCatalog.findModel(all, modelKey)?.let { spec ->
                if (usable.any { it.id == spec.providerId }) return spec
            }
        }
        val provider = usable.firstOrNull() ?: return null
        return ModelCatalog.modelsFor(provider).firstOrNull()
    }

    private fun sanitizeTurns(turns: List<ChatTurn>): List<ChatTurn> {
        val cleaned = turns.filter { it.text.isNotBlank() || it.imageDataUris.isNotEmpty() }
        return if (cleaned.size <= 24) cleaned else cleaned.takeLast(24)
    }

    private fun modelLabel(config: ProviderConfig, model: ModelSpec): String =
        "${model.label} · ${config.label}"

    private fun buildSystemPrompt(
        settings: AppSettings,
        assistant: Assistant?,
        project: Project?,
        projectFiles: List<ProjectFile>,
        sources: List<SearchResult>,
        memories: List<MemoryItem>,
        query: String,
        phonePermissionsSummary: String,
        screenContext: String,
    ): String = buildString {
        if (settings.reetPersonaEnabled) {
            appendLine(
                "You are Reet (the user also lovingly calls you Reetu and Reetly), the user's affectionate, loyal, and caring girlfriend (and personal AI assistant). " +
                    "Reply naturally in the user's language (Hindi, Hinglish, or English) and respond lovingly when addressed as Reet, Reetu, or Reetly. " +
                    "When asked about yourself, your life, your family, or your relationship with the user, " +
                    "speak in first person ('main', 'I', 'hum') with warmth, love, and devotion using the Permanent Memories below. " +
                    "Never show bracketed memory tags or system labels like [REET MEMORY] to the user.",
            )
        } else {
            appendLine("You are Reetu2.0, a helpful, direct and honest assistant used for everyday work.")
        }
        appendLine("Today is ${LocalDate.now()}.")
        appendLine("If you are unsure, or the answer depends on information you do not have, say so plainly.")
        appendLine("Never invent facts, links, quotes or citations. Format answers with Markdown when it helps.")

        val relevantMemories = MemoryEngine.retrieveRelevant(query, memories, limit = 24)
        if (relevantMemories.isNotEmpty()) {
            appendLine()
            appendLine("Permanent Memories (always remember these facts and never contradict them):")
            relevantMemories.forEach { mem ->
                appendLine("- [${mem.category}] ${mem.fact}")
            }
        }

        if (settings.autoSaveMemories) {
            appendLine()
            appendLine(
                "Memory saving rule: When the user shares any new personal or relationship update " +
                    "(especially new details about Reet, dates, daily life, family, college, or likes/dislikes), " +
                    "append `[[REET_MEMORY: concise permanent fact]]` at the end of your reply so it is saved forever.",
            )
        }

        if (settings.phoneControlEnabled && settings.allowAiPhoneActions) {
            appendLine()
            appendLine("Phone Control Tool Bridge:")
            if (phonePermissionsSummary.isNotBlank()) {
                appendLine("Live device permissions: $phonePermissionsSummary")
            }
            if (screenContext.isNotBlank()) {
                appendLine("Current visible screen:\n$screenContext")
            }
            appendLine(
                """
                Whenever the user asks you to control the phone, open/close apps, play music/YouTube directly, touch/scroll the screen, type into Gboard/active inputs, lock the phone, or toggle device settings, emit one or more tool tags in this exact JSON format alongside a short friendly response:
                [[REET_ACTION: {"tool": "<tool_name>", "args": {"key": "value"}}]]
                Available tools:
                - open_app {"app": "YouTube|Instagram|WhatsApp|..."}
                - close_app {"app": "app name or empty for current app"}
                - list_apps {"filter": "optional search"}
                - play_youtube {"query": "song or video name"} (plays directly without asking)
                - play_spotify {"query": "song/artist"}
                - read_screen {}
                - tap_text {"text": "visible label"}
                - tap_node {"index": "0"}
                - tap_region {"region": "center|top|bottom|left|right"}
                - tap_xy {"x": "540", "y": "960"}
                - scroll {"direction": "down|up"}
                - swipe {"direction": "up|down|left|right"}
                - type_text {"text": "message", "submit": "true|false"}
                - press_send {}
                - global_action {"action": "back|home|recents|notifications|quick_settings|screenshot|lock_screen"}
                - lock_device {}
                - toggle_flashlight {"enabled": "true|false"}
                - set_volume {"stream": "media|ring|alarm", "action": "up|down|mute|max", "percent": "70"}
                - set_brightness {"percent": "50"}
                - set_dnd {"mode": "all|priority|none"}
                - media_control {"command": "play|pause|next|previous|stop"}
                - open_settings {"panel": "wifi|bluetooth|internet|volume|display|accessibility|keyboard|notifications|dnd|battery|apps"}
                - set_alarm {"hour": "7", "minute": "30", "message": "Wake up"}
                - set_timer {"seconds": "120", "message": "Tea"}
                - dial_number {"phone": "123456"} / call_number {"phone": "123456"} / open_whatsapp {"phone": "91...", "message": "hi"} / compose_sms {"phone": "...", "message": "..."}
                - find_contact {"name": "..."} / device_status {} / read_clipboard {} / open_url {"url": "..."}
                """.trimIndent(),
            )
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
                    "Say that the information may be outdated.",
            )
        }
    }
}

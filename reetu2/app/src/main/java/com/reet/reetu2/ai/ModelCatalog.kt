package com.reet.reetu2.ai

import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType

/**
 * Known-good model ids per provider, used to populate the picker.
 *
 * The catalog is only a convenience: every provider screen also accepts a
 * free-text model id, so new or self-hosted models work without an app update.
 */
object ModelCatalog {

    const val DEFAULT_GROQ_PROVIDER_ID = "groq"
    const val DEFAULT_GROQ_MODEL_ID = "openai/gpt-oss-20b"
    const val DEFAULT_GROQ_MODEL_KEY = "$DEFAULT_GROQ_PROVIDER_ID::$DEFAULT_GROQ_MODEL_ID"

    const val DEFAULT_GEMINI_PROVIDER_ID = "gemini"
    const val DEFAULT_GEMINI_MODEL_ID = "gemini-3.5-flash-lite"
    const val DEFAULT_GEMINI_MODEL_KEY = "$DEFAULT_GEMINI_PROVIDER_ID::$DEFAULT_GEMINI_MODEL_ID"

    const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"
    const val DEFAULT_OPENROUTER_PROVIDER_ID = "openrouter"
    const val DEFAULT_OPENROUTER_MODEL_ID = "google/gemma-4-31b-it:free"
    const val DEFAULT_OPENROUTER_MODEL_KEY = "$DEFAULT_OPENROUTER_PROVIDER_ID::$DEFAULT_OPENROUTER_MODEL_ID"

    val RETIRED_GEMINI_MODEL_IDS: Set<String> = setOf(
        "gemini-2.5-flash",
        "gemini-2.5-pro",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash",
        "gemini-4-argon",
    )

    /** True when [modelId] is a retired/unavailable Gemini id (accepts optional `models/` prefix). */
    fun isRetiredGeminiModel(modelId: String): Boolean =
        modelId.trim().removePrefix("models/") in RETIRED_GEMINI_MODEL_IDS

    fun migrateModelKeyIfRetired(key: String): String {
        val clean = key.trim()
        val parts = splitKey(clean) ?: return clean
        return if (
            parts.first == DEFAULT_GEMINI_PROVIDER_ID &&
            isRetiredGeminiModel(parts.second)
        ) {
            DEFAULT_GEMINI_MODEL_KEY
        } else {
            clean
        }
    }

    const val DEFAULT_FREE_PROVIDER_ID = "free"
    const val DEFAULT_FREE_MODEL_ID = "openai-fast"
    const val DEFAULT_FREE_MODEL_KEY = "$DEFAULT_FREE_PROVIDER_ID::$DEFAULT_FREE_MODEL_ID"

    const val DEFAULT_FREELLMAPI_PROVIDER_ID = "freellmapi"
    const val DEFAULT_FREELLMAPI_MODEL_ID = "auto"
    const val DEFAULT_FREELLMAPI_MODEL_KEY = "$DEFAULT_FREELLMAPI_PROVIDER_ID::$DEFAULT_FREELLMAPI_MODEL_ID"

    /** True for `auto`, `auto:fast`, `auto:smart` and the other FreeLLMAPI auto strategies. */
    fun isAutoModelId(modelId: String): Boolean {
        val clean = modelId.trim().lowercase()
        return clean == "auto" || clean.startsWith("auto:")
    }
    const val FREELLMAPI_LOCAL_BASE_URL = "http://127.0.0.1:3001/v1"

    data class Entry(
        val id: String,
        val label: String,
        val description: String,
        val supportsImages: Boolean = false,
        val supportsFiles: Boolean = true,
        val supportsWebSearch: Boolean = true,
        val supportsStreaming: Boolean = true,
        val supportsToolCalling: Boolean = false,
        val supportsAudioInput: Boolean = false,
        val supportsThinking: Boolean = false,
    )

    private val openAi = listOf(
        Entry("gpt-4o-mini", "GPT-4o mini", "Fast, cheap everyday chat", supportsImages = true, supportsToolCalling = true),
        Entry("gpt-4o", "GPT-4o", "Strong general model with vision", supportsImages = true, supportsToolCalling = true),
        Entry("gpt-4.1-mini", "GPT-4.1 mini", "Balanced speed and quality", supportsImages = true, supportsToolCalling = true),
        Entry("gpt-4.1", "GPT-4.1", "Deep reasoning and long context", supportsImages = true, supportsToolCalling = true),
        Entry("o4-mini", "o4-mini", "Reasoning-focused, slower", supportsImages = false, supportsToolCalling = true, supportsThinking = true),
    )

    private val gemini = listOf(
        Entry("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", "Fastest verified multimodal Gemini · tools & audio", supportsImages = true, supportsToolCalling = true, supportsAudioInput = true),
        Entry("gemini-3.1-flash-lite", "Gemini 3.1 Flash-Lite", "Stable low-latency multimodal + tool calling", supportsImages = true, supportsToolCalling = true, supportsAudioInput = true),
        Entry("gemini-3.1-flash-lite-preview", "Gemini 3.1 Flash-Lite Preview", "Preview Flash-Lite with multimodal understanding", supportsImages = true, supportsToolCalling = true, supportsAudioInput = true),
        Entry("gemini-flash-lite-latest", "Gemini Flash-Lite Latest", "Rolling latest Flash-Lite alias", supportsImages = true, supportsToolCalling = true, supportsAudioInput = true),
        Entry("gemini-3-flash-preview", "Gemini 3 Flash Preview", "Balanced reasoning + multimodal + tools", supportsImages = true, supportsToolCalling = true, supportsAudioInput = true),
        Entry("gemini-3.5-flash", "Gemini 3.5 Flash", "Verified Flash text + tool calling with multimodal input", supportsImages = true, supportsToolCalling = true, supportsAudioInput = true),
        Entry("gemini-3.6-flash", "Gemini 3.6 Flash", "Verified newer Flash text + tool calling", supportsImages = true, supportsToolCalling = true, supportsAudioInput = true),
        Entry("gemma-4-26b-a4b-it", "Gemma 4 26B A4B", "Open-weights Gemma 4 MoE chat & vision (no tool calling)", supportsImages = true, supportsToolCalling = false, supportsAudioInput = false),
    )

    private val anthropic = listOf(
        Entry("claude-sonnet-4-5", "Claude Sonnet 4.5", "Balanced flagship", supportsImages = true, supportsToolCalling = true),
        Entry("claude-haiku-4-5", "Claude Haiku 4.5", "Fastest Claude", supportsImages = true, supportsToolCalling = true),
        Entry("claude-opus-4-1", "Claude Opus 4.1", "Deepest reasoning", supportsImages = true, supportsToolCalling = true),
    )

    private val groq = listOf(
        Entry("openai/gpt-oss-20b", "GPT-OSS 20B", "Fast open-weights reasoning", supportsImages = false, supportsToolCalling = true, supportsThinking = true),
        Entry("openai/gpt-oss-120b", "GPT-OSS 120B", "High-capacity reasoning & coding", supportsImages = false, supportsToolCalling = true, supportsThinking = true),
        Entry("qwen/qwen3.8-27b", "Qwen 3.8 27B", "Fast multilingual & coding (Hindi/Hinglish)", supportsImages = false, supportsToolCalling = true),
        Entry("llama-3.3-70b-versatile", "Llama 3.3 70B", "Fast flagship open-weights generalist", supportsImages = false, supportsToolCalling = true),
        Entry("llama-3.1-8b-instant", "Llama 3.1 8B Instant", "Ultra-fast, low latency everyday chat", supportsImages = false, supportsToolCalling = true),
        Entry("meta-llama/llama-4-scout-17b-16e-instruct", "Llama 4 Scout", "Fast multimodal vision + text", supportsImages = true, supportsToolCalling = true),
        Entry("qwen/qwen3-32b", "Qwen 3 32B", "Strong multilingual & coding", supportsImages = false, supportsToolCalling = true),
    )

    // Snapshot of OpenRouter's live :free tool-capable catalog (2026). Every entry is
    // zero-cost; Guardian additionally enforces that only :free models run on OpenRouter.
    private val openRouter = listOf(
        Entry(
            "google/gemma-4-31b-it:free",
            "Gemma 4 31B (Free)",
            "OpenRouter free flagship · 262K ctx · reasoning, tools, image & video input",
            supportsImages = true,
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "google/gemma-4-26b-a4b-it:free",
            "Gemma 4 26B A4B (Free)",
            "OpenRouter free MoE · 262K ctx · reasoning, tools, image & video input",
            supportsImages = true,
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "prime-intellect/intellect-4:free",
            "INTRLLECT-4 (Free)",
            "Prime Intellect INTELLECT-4 · 1M ctx · reasoning effort, tools",
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "~recursive/flint-latest:free",
            "Flint Latest (Free)",
            "Recursive Flint Latest · 262K ctx · reasoning, tools",
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "recursive/flint-v1.1:free",
            "Flint 1.1 (Free)",
            "Recursive Flint 1.1 · 262K ctx · reasoning, tools",
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "scaledown/toolcall:free",
            "ScaleDown Toolcall (Free)",
            "Tool-calling specialist · 1M ctx · fast function calling",
            supportsToolCalling = true,
        ),
        Entry(
            "liquid/lfm-3-1.7b:free",
            "LFM3 1.7B (Free)",
            "LiquidAI LFM3 1.7B · 262K ctx · reasoning, tools",
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "particle-ai/particle-1:free",
            "Particle-1 (Free)",
            "Particle AI Particle-1 · 1M ctx · vision, reasoning effort, tools",
            supportsImages = true,
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "nvidia/nemotron-3.5-super-vl:free",
            "Nemotron 3.5 Super VL (Free)",
            "NVIDIA Nemotron 3.5 Super VL · 1M ctx · vision, video, reasoning, tools",
            supportsImages = true,
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "~z-ai/glm-latest:free",
            "GLM Latest (Free)",
            "Z.ai GLM Latest · 1M ctx · reasoning effort, tools",
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "z-ai/glm-5.3:free",
            "GLM 5.3 (Free)",
            "Z.ai GLM 5.3 · 1M ctx · reasoning effort, tools",
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "nvidia/nemotron-3.5-lightning:free",
            "Nemotron 3.5 Lightning (Free)",
            "NVIDIA Nemotron 3.5 Lightning · 1M ctx · fast reasoning, tools",
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "nvidia/nemotron-3-ultra-550b-a55b:free",
            "Nemotron 3 Ultra (Free)",
            "NVIDIA Nemotron 3 Ultra · 1M ctx · reasoning effort, tools",
            supportsToolCalling = true,
            supportsThinking = true,
        ),
        Entry(
            "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
            "Nemotron 3 Nano Omni (Free)",
            "NVIDIA Nemotron 3 Nano Omni · 256K ctx · text, audio, image & video input",
            supportsImages = true,
            supportsToolCalling = true,
            supportsAudioInput = true,
            supportsThinking = true,
        ),
        Entry(
            "openrouter/free",
            "OpenRouter Free Auto",
            "Auto-picks any available OpenRouter free model with reasoning & tools",
            supportsImages = true,
            supportsToolCalling = true,
            supportsThinking = true,
        ),
    )

    private val free = listOf(
        Entry("openai-fast", "Free AI Fast · Free Default", "No API key needed · Auto-switches if busy", false),
        Entry("llama-3.2-3b-free", "Llama 3.2 3B (HF Free)", "No API key or cooldown · Open-weights chat", false),
        Entry("gemma-2-2b-free", "Gemma 2 2B (HF Free)", "No API key · Fast everyday chat", false),
    )

    private val freeLlmApi = listOf(
        Entry("auto", "FreeLLMAPI Auto", "FreeLLMAPI router · auto-picks a free model", supportsImages = false, supportsToolCalling = true),
        Entry("auto:fast", "FreeLLMAPI Fast", "Fastest available free model via FreeLLMAPI router", supportsImages = false, supportsToolCalling = true),
        Entry("auto:smart", "FreeLLMAPI Smart", "Smartest available free model via FreeLLMAPI router", supportsImages = false, supportsToolCalling = true),
        Entry("auto:cheap", "FreeLLMAPI Cheap", "Budget-balanced free routing via FreeLLMAPI router", supportsImages = false, supportsToolCalling = true),
        Entry("auto:reliable", "FreeLLMAPI Reliable", "Reliability-first free routing via FreeLLMAPI router", supportsImages = false, supportsToolCalling = true),
        Entry("auto:balanced", "FreeLLMAPI Balanced", "Balanced speed and quality routing via FreeLLMAPI router", supportsImages = false, supportsToolCalling = true),
    )

    private val compatible = listOf(
        Entry("qwen/qwen3-32b", "Qwen3 32B", "Open-weights, strong multilingual", supportsImages = false, supportsToolCalling = true),
        Entry("meta-llama/llama-3.3-70b-instruct", "Llama 3.3 70B", "Open-weights generalist", supportsImages = false, supportsToolCalling = true),
        Entry("mistralai/mistral-small-3.2-24b-instruct", "Mistral Small 3.2", "Fast open-weights model", supportsImages = false, supportsToolCalling = true),
        Entry("deepseek/deepseek-chat-v3", "DeepSeek V3", "Strong coding and math", supportsImages = false, supportsToolCalling = true),
    )

    fun entriesFor(type: ProviderType): List<Entry> = when (type) {
        ProviderType.OPENAI -> openAi
        ProviderType.GEMINI -> gemini
        ProviderType.ANTHROPIC -> anthropic
        ProviderType.GROQ -> groq
        ProviderType.OPENROUTER -> openRouter
        ProviderType.FREE -> free
        ProviderType.FREELLMAPI -> freeLlmApi
        ProviderType.OPENAI_COMPATIBLE -> compatible
        ProviderType.CUSTOM -> emptyList()
    }

    /** Catalog entries for a provider plus its configured model id (if custom). */
    fun modelsFor(config: ProviderConfig): List<ModelSpec> {
        val catalog = entriesFor(config.type).map { entry ->
            ModelSpec(
                id = entry.id,
                label = entry.label,
                description = entry.description,
                providerId = config.id,
                providerLabel = config.label,
                supportsImages = entry.supportsImages,
                supportsFiles = entry.supportsFiles,
                supportsWebSearch = entry.supportsWebSearch,
                supportsStreaming = entry.supportsStreaming,
                supportsToolCalling = entry.supportsToolCalling,
                supportsAudioInput = entry.supportsAudioInput,
                supportsThinking = entry.supportsThinking,
            )
        }
        if (config.model.isBlank()) return catalog
        if (catalog.any { it.id == config.model }) return catalog
        return catalog + ModelSpec(
            id = config.model,
            label = config.model,
            description = "Custom model id",
            providerId = config.id,
            providerLabel = config.label,
            supportsImages = false,
            supportsFiles = true,
            supportsWebSearch = true,
            supportsStreaming = true,
        )
    }

    /** Resolves the active [ModelSpec], falling back to the first available model. */
    fun resolveActive(models: List<ModelSpec>, activeKey: String): ModelSpec? =
        models.firstOrNull { it.key == activeKey } ?: models.firstOrNull()

    /** Parses "providerId::modelId" back into its parts. */
    fun splitKey(key: String): Pair<String, String>? {
        val index = key.indexOf("::")
        if (index <= 0 || index + 2 >= key.length) return null
        return key.substring(0, index) to key.substring(index + 2)
    }

    fun findModel(providers: List<ProviderConfig>, key: String): ModelSpec? {
        val parts = splitKey(key) ?: return null
        val provider = providers.firstOrNull { it.id == parts.first } ?: return null
        return modelsFor(provider).firstOrNull { it.id == parts.second }
    }
}

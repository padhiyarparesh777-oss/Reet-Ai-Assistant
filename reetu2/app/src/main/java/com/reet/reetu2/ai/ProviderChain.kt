package com.reet.reetu2.ai

import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pure-Kotlin ordered failover chain across AI providers:
 * - When `proxy.enabled` is true: proxy candidates (using `activeModelKey` provider first) lead,
 *   followed by direct configured fallbacks.
 * - When `settings.providerOrder` is non-empty: respects user order.
 * - Default order when `providerOrder` is empty:
 *   1. Selected `activeModelKey` provider (if usable; default is keyless Free AI `free::openai-fast`)
 *   2. Groq (preset or user key)
 *   3. User providers (Gemini / OpenRouter / OpenAI / Anthropic / FreeLLMAPI / Custom)
 *   4. Free AI (no key) LAST when another provider is explicitly selected — serialized by a single-flight concurrency mutex
 *   5. Clear Hinglish error
 *
 * Advances to the next candidate ONLY when zero characters were emitted by the current attempt.
 */
object ProviderChain {

    const val ALL_FAILED_HINGLISH_ERROR =
        "AI jawab nahi de pa raha. Settings → AI providers me key/connection test karo."

    private val freeProviderMutex = Mutex()

    data class Candidate(
        val config: ProviderConfig,
        val model: ModelSpec,
        val apiKey: String,
        val useProxy: Boolean = false,
        val label: String = "${model.label} · ${config.label}",
    )

    data class ExecutionResult(
        val ok: Boolean,
        val text: String,
        val modelLabel: String = "",
        val modelKey: String = "",
        val error: String = "",
        val usage: TokenUsage = TokenUsage(),
        val attemptedLabels: List<String> = emptyList(),
        val switchedAfterZeroChars: Boolean = false,
        val toolCalls: List<PhoneActionCall> = emptyList(),
    )

    /**
     * Builds the ordered failover candidate list from provider configs, keys, and settings.
     * Pure Kotlin so JVM unit tests verify ordering, skipping, and proxy target selection without Context.
     */
    fun buildCandidates(
        configs: List<ProviderConfig>,
        settings: AppSettings,
        proxy: ProxyConfig,
        apiKeyFor: (ProviderConfig) -> String,
        presetGroqKey: String = "",
    ): List<Candidate> {
        val enabled = configs.filter { it.enabled }
        val activePair = ModelCatalog.splitKey(settings.activeModelKey)
        val fallbackPair = ModelCatalog.splitKey(settings.fallbackModelKey)

        fun resolveSpec(cfg: ProviderConfig): ModelSpec? {
            val catalog = ModelCatalog.modelsFor(cfg)
            if (activePair != null && activePair.first == cfg.id) {
                catalog.firstOrNull { it.id == activePair.second }?.let { return it }
            }
            if (fallbackPair != null && fallbackPair.first == cfg.id) {
                catalog.firstOrNull { it.id == fallbackPair.second }?.let { return it }
            }
            if (cfg.model.isNotBlank()) {
                catalog.firstOrNull { it.id == cfg.model }?.let { return it }
            }
            return catalog.firstOrNull()
        }

        fun resolveKey(cfg: ProviderConfig): String {
            val userKey = apiKeyFor(cfg).trim()
            if (userKey.isNotEmpty()) return userKey
            if (cfg.type == ProviderType.GROQ && presetGroqKey.isNotBlank()) {
                return presetGroqKey.trim()
            }
            return ""
        }

        fun isDirectlyUsable(cfg: ProviderConfig, key: String): Boolean {
            if (cfg.baseUrl.isBlank()) return false
            return !cfg.type.requiresKey || key.isNotBlank()
        }

        val orderedConfigs: List<ProviderConfig> = if (settings.providerOrder.isNotEmpty()) {
            val byId = enabled.associateBy { it.id }
            val explicit = settings.providerOrder.mapNotNull { byId[it] }
            val remaining = enabled.filterNot { it.id in settings.providerOrder }
            val remainingGroq = remaining.filter { it.type == ProviderType.GROQ }
            val remainingUser = remaining.filter { it.type != ProviderType.FREE && it.type != ProviderType.GROQ }
            val remainingFree = remaining.filter { it.type == ProviderType.FREE }
            explicit + remainingGroq + remainingUser + remainingFree
        } else {
            val selectedConfig = activePair?.first?.let { pid -> enabled.firstOrNull { it.id == pid } }
            val fallbackConfig = fallbackPair?.first
                ?.takeIf { it != selectedConfig?.id }
                ?.let { pid -> enabled.firstOrNull { it.id == pid } }
            val chosenIds = setOfNotNull(selectedConfig?.id, fallbackConfig?.id)
            val groqList = enabled.filter { it.type == ProviderType.GROQ && it.id !in chosenIds }
            val userList = enabled.filter {
                it.type != ProviderType.FREE && it.type != ProviderType.GROQ && it.id !in chosenIds
            }
            val freeList = enabled.filter { it.type == ProviderType.FREE && it.id !in chosenIds }
            buildList {
                if (selectedConfig != null) add(selectedConfig)
                if (fallbackConfig != null) add(fallbackConfig)
                addAll(groqList)
                addAll(userList)
                addAll(freeList)
            }
        }

        val directCandidates = orderedConfigs.mapNotNull { cfg ->
            val key = resolveKey(cfg)
            if (!isDirectlyUsable(cfg, key)) return@mapNotNull null
            val model = resolveSpec(cfg) ?: return@mapNotNull null
            Candidate(
                config = cfg,
                model = model,
                apiKey = key,
                useProxy = false,
                label = "${model.label} · ${cfg.label}",
            )
        }

        val proxyCandidates = buildList {
            if (proxy.enabled && proxy.url.isNotBlank()) {
                val activeCfg = activePair?.first?.let { pid -> enabled.firstOrNull { it.id == pid } }
                val proxyTarget = activeCfg
                    ?: directCandidates.firstOrNull { it.config.type != ProviderType.FREE }?.config
                    ?: orderedConfigs.firstOrNull { it.type != ProviderType.FREE }
                    ?: orderedConfigs.firstOrNull()
                    ?: ProviderConfig(
                        id = "proxy",
                        type = ProviderType.CUSTOM,
                        label = "Backend Proxy",
                        baseUrl = proxy.url,
                        model = "default",
                    )
                val proxyModel = resolveSpec(proxyTarget)
                    ?: ModelSpec(
                        id = proxyTarget.model.ifBlank { "default" },
                        label = proxyTarget.model.ifBlank { "Proxy" },
                        description = "Backend proxy model",
                        providerId = proxyTarget.id,
                        providerLabel = "${proxyTarget.label} (proxy)",
                    )
                add(
                    Candidate(
                        config = proxyTarget,
                        model = proxyModel,
                        apiKey = proxy.token,
                        useProxy = true,
                        label = "${proxyModel.label} · ${proxyTarget.label} (proxy)",
                    ),
                )
            }
        }

        return if (proxyCandidates.isNotEmpty()) {
            proxyCandidates + directCandidates
        } else {
            directCandidates
        }
    }

    /**
     * Executes candidates in order. Advances ONLY if the failing attempt emitted 0 chars.
     * Serializes `ProviderType.FREE` requests via [freeProviderMutex].
     */
    suspend fun execute(
        candidates: List<Candidate>,
        requestFor: (Candidate) -> ChatRequest,
        providerFor: (Candidate) -> AiProvider?,
        onDelta: suspend (String) -> Unit,
    ): ExecutionResult {
        if (candidates.isEmpty()) {
            return ExecutionResult(
                ok = false,
                text = "",
                error = ALL_FAILED_HINGLISH_ERROR,
            )
        }

        val attempted = mutableListOf<String>()
        var lastError = ""

        for ((index, candidate) in candidates.withIndex()) {
            val provider = providerFor(candidate)
            if (provider == null) {
                lastError = "${candidate.config.label} configuration incomplete."
                continue
            }

            attempted.add(candidate.label)
            var emitted = 0
            val runAttempt: suspend () -> ProviderReply = {
                provider.stream(requestFor(candidate)) { chunk ->
                    if (chunk.isNotEmpty()) {
                        emitted += chunk.length
                        onDelta(chunk)
                    }
                }
            }

            val reply = if (candidate.config.type == ProviderType.FREE && !candidate.useProxy) {
                freeProviderMutex.withLock { runAttempt() }
            } else {
                runAttempt()
            }

            when (reply) {
                is ProviderReply.Success -> {
                    return ExecutionResult(
                        ok = true,
                        text = reply.text,
                        modelLabel = candidate.label,
                        modelKey = candidate.model.key,
                        usage = reply.usage,
                        attemptedLabels = attempted,
                        switchedAfterZeroChars = index > 0,
                        toolCalls = reply.toolCalls,
                    )
                }
                is ProviderReply.Failure -> {
                    // Never switch silently mid-stream once any characters have already been emitted.
                    if (emitted > 0) {
                        return ExecutionResult(
                            ok = false,
                            text = "",
                            modelLabel = candidate.label,
                            modelKey = candidate.model.key,
                            error = "${reply.message} (Stream mid-way interrupted — switched nahi kiya.)",
                            attemptedLabels = attempted,
                        )
                    }
                    lastError = reply.message
                }
            }
        }

        val detail = if (lastError.isNotBlank()) " ($lastError)" else ""
        return ExecutionResult(
            ok = false,
            text = "",
            error = "$ALL_FAILED_HINGLISH_ERROR$detail",
            attemptedLabels = attempted,
        )
    }
}

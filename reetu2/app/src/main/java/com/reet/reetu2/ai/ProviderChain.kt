package com.reet.reetu2.ai

import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.monitor.GuardianSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
        "AI jawab nahi de pa raha. Settings → AI Models & Memory me key/connection test karo."

    /** FreeLLMAPI auto strategies tried in order when an `auto*` model is selected. */
    val AUTO_AGENT_VARIANTS: List<String> = listOf(
        "auto",
        "auto:fast",
        "auto:smart",
        "auto:reliable",
        "auto:balanced",
        "auto:cheap",
    )

    private val freeProviderMutex = Mutex()

    /** Shared process-wide cooldown state; auto-agent requests skip recently limited models. */
    val defaultCooldownTracker: ProviderCooldownTracker = ProviderCooldownTracker()

    data class Candidate(
        val config: ProviderConfig,
        val model: ModelSpec,
        val apiKey: String,
        val useProxy: Boolean = false,
        val label: String = "${model.label} · ${config.label}",
        /** True for expanded FreeLLMAPI auto-strategy candidates shown as "Auto · ...". */
        val autoRouted: Boolean = false,
    )

    data class ExecutionResult(
        val ok: Boolean,
        val text: String,
        val modelLabel: String = "",
        val modelKey: String = "",
        val error: String = "",
        val usage: TokenUsage = TokenUsage(),
        val reasoning: String = "",
        val attemptedLabels: List<String> = emptyList(),
        val switchedAfterZeroChars: Boolean = false,
        val toolCalls: List<PhoneActionCall> = emptyList(),
        val autoRouted: Boolean = false,
    )

    /**
     * How long a failed candidate should be skipped by auto-routing.
     * Limit/quota failures cool down for a minute; transient server/network/empty
     * failures cool down briefly. Request validation/auth errors are not cooled
     * down because they are usually specific to one request or need a key fix.
     */
    fun cooldownMsFor(errorMessage: String): Long? {
        val msg = errorMessage.lowercase()
        val quotaMarkers = listOf(
            "(429)",
            "(402)",
            "rate limit",
            "quota",
            "too many requests",
            "limit reached",
            "usage limit",
            "out of credit",
            "credits exhausted",
        )
        if (quotaMarkers.any { msg.contains(it) }) return 60_000L
        val transientMarkers = listOf(
            "(500)",
            "(502)",
            "(503)",
            "(504)",
            "timed out",
            "timeout",
            "could not reach",
            "connection",
            "network",
            "offline",
            "unavailable",
            "overloaded",
            "stream interrupted",
            "empty response",
            "malformed tool call",
            "failed to connect",
        )
        if (transientMarkers.any { msg.contains(it) }) return 20_000L
        return null
    }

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
        presetGeminiKey: String = "",
        presetOpenRouterKey: String = "",
        dailyBudgetPerKey: Long = settings.geminiDailyTokenBudgetPerKey,
    ): List<Candidate> {
        val enabled = configs.filter { it.enabled }
        val activePair = ModelCatalog.splitKey(ModelCatalog.migrateModelKeyIfRetired(settings.activeModelKey))
        val fallbackPair = ModelCatalog.splitKey(ModelCatalog.migrateModelKeyIfRetired(settings.fallbackModelKey))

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
            if (cfg.type == ProviderType.GEMINI && presetGeminiKey.isNotBlank()) {
                return presetGeminiKey.trim()
            }
            if (cfg.type == ProviderType.OPENROUTER && presetOpenRouterKey.isNotBlank()) {
                return presetOpenRouterKey.trim()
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

        val directCandidates = orderedConfigs.flatMap { cfg ->
            val key = resolveKey(cfg)
            if (!isDirectlyUsable(cfg, key)) return@flatMap emptyList()
            val model = resolveSpec(cfg) ?: return@flatMap emptyList()
            if (cfg.type == ProviderType.GEMINI) {
                val slots = GeminiKeyPool.orderedKeySlots(
                    rawPool = apiKeyFor(cfg),
                    presetKey = presetGeminiKey,
                    dailyBudgetPerKey = dailyBudgetPerKey,
                )
                return@flatMap slots.map { slot ->
                    val slotLabel = if (slots.size > 1) {
                        "${model.label} (Key #${slot.slotNumber}) · ${cfg.label}"
                    } else {
                        "${model.label} · ${cfg.label}"
                    }
                    Candidate(
                        config = cfg,
                        model = model,
                        apiKey = slot.key,
                        useProxy = false,
                        label = slotLabel,
                    )
                }
            }
            val isFreeLlmApiAuto = cfg.type == ProviderType.FREELLMAPI &&
                ModelCatalog.isAutoModelId(model.id)
            if (!isFreeLlmApiAuto) {
                return@flatMap listOf(
                    Candidate(
                        config = cfg,
                        model = model,
                        apiKey = key,
                        useProxy = false,
                        label = "${model.label} · ${cfg.label}",
                    ),
                )
            }
            // Auto-agent: expand FreeLLMAPI auto model into every routing strategy so a
            // rate-limited/quota-hit strategy immediately fails over to the next one.
            val catalog = ModelCatalog.modelsFor(cfg)
            val orderedIds = listOf(model.id) + AUTO_AGENT_VARIANTS.filter { it != model.id }
            orderedIds.mapNotNull { id -> catalog.firstOrNull { it.id == id } }.map { spec ->
                Candidate(
                    config = cfg,
                    model = spec,
                    apiKey = key,
                    useProxy = false,
                    label = "${spec.label} · ${cfg.label}",
                    autoRouted = true,
                )
            }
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

    /** Cold-start failures are retried after waking the hosted instance; auth/validation/rate errors are not. */
    internal fun isHostedColdStartFailure(failure: ProviderReply.Failure): Boolean {
        if (!failure.retryable) return false
        val message = failure.message
        val nonColdStartCodes = listOf("(400)", "(401)", "(402)", "(403)", "(404)", "(413)", "(429)")
        if (nonColdStartCodes.any { message.contains(it) }) return false
        if (message.contains("malformed tool call", ignoreCase = true)) return false
        return true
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
        hostedFor: (Candidate) -> HostedFreeLlmApi.Hosted? = { candidate ->
            HostedFreeLlmApi.current()?.takeIf { HostedFreeLlmApi.isSameHostedUrl(candidate.config.baseUrl, it) }
        },
        warmUpHosted: suspend (HostedFreeLlmApi.Hosted) -> Unit = { hosted ->
            withContext(Dispatchers.IO) { HostedFreeLlmApi.warmUp(hosted) }
        },
        cooldownTracker: ProviderCooldownTracker = defaultCooldownTracker,
        fastFailover: Boolean = false,
    ): ExecutionResult {
        if (candidates.isEmpty()) {
            return ExecutionResult(
                ok = false,
                text = "",
                error = ALL_FAILED_HINGLISH_ERROR,
            )
        }

        // Auto-agent: recently rate-limited / failed candidates go to the back of the
        // queue; if every candidate is cooling we still try them all in original order.
        val healthy = candidates.filter { !cooldownTracker.isCooling(cooldownTracker.keyFor(it)) }
        val orderedCandidates = if (healthy.isEmpty()) {
            candidates
        } else {
            healthy + candidates.filter { cooldownTracker.isCooling(cooldownTracker.keyFor(it)) }
        }

        val attempted = mutableListOf<String>()
        var lastError = ""
        val skippedHostedAutoProviders = mutableSetOf<String>()

        for ((index, candidate) in orderedCandidates.withIndex()) {
            // Interactive voice turns stay snappy: once a hosted auto-router fails
            // with a cold-start/outage error, don't replay every auto strategy on
            // the same unreachable server before reaching the next provider.
            if (fastFailover && candidate.autoRouted && candidate.config.id in skippedHostedAutoProviders) {
                continue
            }
            val provider = providerFor(candidate)
            if (provider == null) {
                lastError = "${candidate.config.label} configuration incomplete."
                continue
            }
            val healthKey = cooldownTracker.keyFor(candidate)

            attempted.add(candidate.label)
            val hosted = hostedFor(candidate)
            val maxColdStartRetries = if (hosted != null && !fastFailover) {
                HostedFreeLlmApi.HOSTED_COLD_START_RETRIES
            } else {
                0
            }
            var emitted = 0
            var reply: ProviderReply
            var coldStartAttempt = 0
            while (true) {
                emitted = 0
                val runAttempt: suspend () -> ProviderReply = {
                    provider.stream(requestFor(candidate)) { chunk ->
                        if (chunk.isNotEmpty()) {
                            emitted += chunk.length
                            onDelta(chunk)
                        }
                    }
                }
                reply = if (candidate.config.type == ProviderType.FREE && !candidate.useProxy) {
                    freeProviderMutex.withLock { runAttempt() }
                } else {
                    runAttempt()
                }
                val failure = reply as? ProviderReply.Failure
                val retryColdStart = failure != null &&
                    emitted == 0 &&
                    hosted != null &&
                    coldStartAttempt < maxColdStartRetries &&
                    isHostedColdStartFailure(failure)
                if (!retryColdStart) break
                coldStartAttempt += 1
                warmUpHosted(hosted!!)
            }

            when (val finalReply = reply) {
                is ProviderReply.Success -> {
                    cooldownTracker.recordSuccess(healthKey)
                    if (candidate.config.type == ProviderType.GEMINI && candidate.apiKey.isNotBlank()) {
                        GeminiKeyPool.recordUsage(
                            candidate.apiKey,
                            finalReply.usage.input + finalReply.usage.output,
                        )
                    }
                    if (index > 0) {
                        GuardianLog.info(
                            component = GuardianComponent.AI_MODEL,
                            message = "Provider failover succeeded",
                            detail = "Switched to ${candidate.label} after ${attempted.size} attempt(s).",
                            provider = candidate.config.label,
                            model = candidate.model.id,
                        )
                    }
                    return ExecutionResult(
                        ok = true,
                        text = finalReply.text,
                        modelLabel = candidate.label,
                        modelKey = candidate.model.key,
                        usage = finalReply.usage,
                        reasoning = finalReply.reasoning,
                        attemptedLabels = attempted,
                        switchedAfterZeroChars = index > 0,
                        toolCalls = finalReply.toolCalls,
                        autoRouted = candidate.autoRouted,
                    )
                }
                is ProviderReply.Failure -> {
                    GuardianLog.warning(
                        component = GuardianComponent.PROVIDER,
                        message = "Provider attempt failed: ${finalReply.message.ifBlank { "empty failure" }}",
                        detail = "Provider=${candidate.config.label}; model=${candidate.model.id}; attempt=${attempted.size}; emittedChars=$emitted; retryable=${finalReply.retryable}",
                        provider = candidate.config.label,
                        model = candidate.model.id,
                        httpCode = GuardianSanitizer.extractHttpCode(finalReply.message),
                    )
                    // Never switch silently mid-stream once any characters have already been emitted.
                    if (emitted > 0) {
                        return ExecutionResult(
                            ok = false,
                            text = "",
                            modelLabel = candidate.label,
                            modelKey = candidate.model.key,
                            error = "${finalReply.message} (Stream mid-way interrupted — switched nahi kiya.)",
                            attemptedLabels = attempted,
                        )
                    }
                    if (fastFailover && hosted != null && candidate.autoRouted &&
                        isHostedColdStartFailure(finalReply)
                    ) {
                        skippedHostedAutoProviders.add(candidate.config.id)
                    }
                    if (candidate.config.type == ProviderType.GEMINI &&
                        candidate.apiKey.isNotBlank() &&
                        GeminiKeyPool.isQuotaFailure(finalReply.message)
                    ) {
                        GeminiKeyPool.markQuotaExhausted(candidate.apiKey, finalReply.message)
                    }
                    cooldownTracker.recordFailure(healthKey, finalReply.message)
                    lastError = finalReply.message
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

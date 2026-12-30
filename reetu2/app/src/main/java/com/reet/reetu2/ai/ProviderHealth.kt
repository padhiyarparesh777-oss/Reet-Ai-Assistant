package com.reet.reetu2.ai

import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers provider/model pairs that recently hit rate limits, quota errors, or
 * transient failures so the auto-agent chain tries healthy candidates first.
 *
 * Pure Kotlin with an injectable clock so JVM unit tests can advance time without
 * sleeping. When every candidate is cooling the chain still retries them in order.
 */
class ProviderCooldownTracker(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private data class FailureState(val untilMs: Long, val reason: String)

    private val states = ConcurrentHashMap<String, FailureState>()

    fun keyFor(candidate: ProviderChain.Candidate): String =
        if (candidate.config.type == com.reet.reetu2.core.ProviderType.GEMINI && candidate.apiKey.isNotBlank()) {
            "${candidate.config.id}|${GeminiKeyPool.keyFingerprint(candidate.apiKey)}|${candidate.model.id}|${candidate.config.baseUrl}"
        } else {
            "${candidate.config.id}|${candidate.model.id}|${candidate.config.baseUrl}"
        }

    fun recordFailure(key: String, errorMessage: String) {
        val cooldown = ProviderChain.cooldownMsFor(errorMessage) ?: return
        states[key] = FailureState(clockMs() + cooldown, errorMessage)
    }

    fun recordSuccess(key: String) {
        states.remove(key)
    }

    fun isCooling(key: String): Boolean = cooldownRemainingMs(key) > 0L

    fun cooldownRemainingMs(key: String): Long {
        val state = states[key] ?: return 0L
        val remaining = state.untilMs - clockMs()
        if (remaining <= 0L) {
            states.remove(key, state)
            return 0L
        }
        return remaining
    }

    fun reasonFor(key: String): String = states[key]?.reason.orEmpty()

    fun clear() {
        states.clear()
    }
}

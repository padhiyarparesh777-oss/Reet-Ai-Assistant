package com.reet.assistant.plugins

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

class AgentCallContextElement(
    val currentAgent: String,
    val depth: Int,
    val chain: List<String>,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AgentCallContextElement>
}

interface TeammateAskDelegate {
    suspend fun askTeammate(
        fromAgent: String,
        targetTeammate: String,
        prompt: String,
    ): String
}

object InterAiAgentBus {
    private const val MAX_DELEGATION_DEPTH = 2

    @Volatile
    private var activeDelegate: TeammateAskDelegate? = null

    fun registerDelegate(delegate: TeammateAskDelegate?) {
        activeDelegate = delegate
    }

    fun normalizeTargetName(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val lower = trimmed.lowercase()
        val exact = when (lower) {
            "reet", "reet ai", "reet assistant" -> "Reet"
            "friday" -> "Friday"
            "jarvis" -> "Jarvis"
            else -> null
        }
        if (exact != null) return exact

        val tokens = lower.split(Regex("[^a-z0-9_]+")).filter { it.isNotBlank() }
        val tokenMatch = when {
            "reet" in tokens -> "Reet"
            "friday" in tokens -> "Friday"
            "jarvis" in tokens -> "Jarvis"
            else -> null
        }
        if (tokenMatch != null) return tokenMatch

        // Safe fallback: preserve explicit custom/unknown target, but do not guess built-ins.
        return trimmed
    }

    fun canDelegate(currentChain: List<String>, targetAgent: String, depth: Int): Boolean {
        if (depth >= MAX_DELEGATION_DEPTH) return false
        return currentChain.none { it.equals(targetAgent, ignoreCase = true) }
    }

    suspend fun askTeammate(
        targetTeammateRaw: String,
        prompt: String,
    ): String {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return "Provide a non-empty prompt to send to your teammate."
        val target = normalizeTargetName(targetTeammateRaw)
            ?: return "Unknown teammate '$targetTeammateRaw'. Choose Reet, Friday, or Jarvis."

        val ctxElem = currentCoroutineContext()[AgentCallContextElement]
        val caller = ctxElem?.currentAgent ?: "Reet"
        val depth = ctxElem?.depth ?: 0
        val chain = ctxElem?.chain ?: listOf(caller)

        if (target.equals(caller, ignoreCase = true)) {
            return "You are $caller — answer directly instead of calling yourself."
        }
        if (!canDelegate(chain, target, depth)) {
            return "Delegation limit reached ($caller -> ${chain.joinToString(" -> ")}). Synthesize the answer directly."
        }

        val delegate = activeDelegate
            ?: return "Inter-AI chat bridge is only available during an active chat turn."

        val nextElement = AgentCallContextElement(
            currentAgent = target,
            depth = depth + 1,
            chain = chain + target,
        )
        return withContext(nextElement) {
            delegate.askTeammate(
                fromAgent = caller,
                targetTeammate = target,
                prompt = cleanPrompt,
            )
        }
    }
}

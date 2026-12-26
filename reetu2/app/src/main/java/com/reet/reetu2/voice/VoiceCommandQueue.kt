package com.reet.reetu2.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the voice dispatcher should do with an utterance at this moment. */
enum class VoiceCommandDisposition {
    /** No turn is running; send the utterance immediately. */
    SEND_NOW,
    /** A turn is running and the utterance is an explicit stop/cancel. */
    INTERRUPT_STOP,
    /** A turn is running; keep the instruction for after the current turn. */
    QUEUE_FOR_TURN,
}

/**
 * Pure-Kotlin policy for busy-state voice input.
 *
 * Mid-task speech should steer the assistant without cancelling the work already in
 * progress, so only short, explicit stop/cancel phrases interrupt. Everything else
 * spoken while a turn is active is queued and replayed when the turn finishes.
 */
object VoiceInterruptPolicy {
    private val LEADING_FILLERS = Regex(
        """^(?:(?:arre|arrey|are|achha|accha|ok|okay|hey|o|reet|reetu|रीत|रीतु|सुनो|please|plz|zara|yaar|bhai|abhi|ek|second|minute)\s+)+""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_FILLERS = Regex(
        """(?:\s+(?:please|plz|zara|yaar|bhai|abhi|jaldi))+$""",
        RegexOption.IGNORE_CASE,
    )
    private val PUNCTUATION = Regex("""[.,!;:…।॥"'“”‘’()\-]+""")
    private val WHITESPACE = Regex("""\s+""")

    /**
     * Exact phrases that only mean "stop what you are doing". Kept as whole-phrase
     * matches so action commands such as "music band karo" or "alarm cancel karo"
     * still reach the phone-action pipeline instead of aborting the turn.
     */
    private val STOP_PHRASES: Set<String> = setOf(
        "ruko", "ruk jao", "ruk", "thoda ruko", "ek second ruko", "ruko ruko",
        "stop", "stop it", "stop now", "stop this", "stop that", "stop please",
        "stop karo", "stop kar do", "stop kardo", "stop everything",
        "band karo", "band kar do", "band kardo",
        "bas", "bas karo", "bas kar do", "bas bas",
        "cancel", "cancel it", "cancel this", "cancel karo", "cancel kar do",
        "cancel kardo", "cancel task", "task cancel", "task cancel karo",
        "chhodo", "chhod do", "chodo", "chhod bhi do", "chhod do ise",
        "rehne do", "rehne do ise", "mat karo", "mat karna", "abhi mat karo",
        "iske mat karo", "ise mat karo", "ye mat karo", "na karo", "nahi karo",
        "nahin karo", "sab band karo", "sab ruko", "rok do", "rok",
        "wait", "wait karo", "wait a second", "wait a minute",
        "स्टॉप", "रुको", "रुक जाओ", "बंद करो", "रद्द करो", "छोड़ो", "छोड़ दो",
        "बस करो", "मत करो",
    )

    fun normalize(raw: String): String {
        val cleaned = PUNCTUATION.replace(raw.trim().lowercase(), " ")
        return WHITESPACE.replace(cleaned, " ").trim()
    }

    /** True only for short, standalone stop/cancel phrases (not action commands or questions). */
    fun isExplicitStopCommand(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 48) return false
        if (trimmed.contains('?')) return false
        val base = normalize(trimmed)
        if (base.isEmpty()) return false
        val candidates = linkedSetOf(
            base,
            LEADING_FILLERS.replace(base, "").trim(),
            TRAILING_FILLERS.replace(base, "").trim(),
        )
        for (candidate in candidates) {
            val stripped = TRAILING_FILLERS
                .replace(LEADING_FILLERS.replace(candidate, ""), "")
                .trim()
            if (stripped in STOP_PHRASES) return true
        }
        return false
    }

    fun decide(raw: String, turnBusy: Boolean): VoiceCommandDisposition = when {
        !turnBusy -> VoiceCommandDisposition.SEND_NOW
        isExplicitStopCommand(raw) -> VoiceCommandDisposition.INTERRUPT_STOP
        else -> VoiceCommandDisposition.QUEUE_FOR_TURN
    }
}

/**
 * Bounded FIFO of spoken instructions captured while a turn is already running.
 * Consecutive duplicates are ignored so a repeated partial/final transcript only
 * queues the instruction once.
 */
class VoiceCommandQueue(private val maxPending: Int = 5) {
    init {
        require(maxPending > 0) { "maxPending must be positive" }
    }

    private val items = ArrayDeque<String>()

    fun enqueue(raw: String): Boolean {
        val text = raw.trim()
        if (text.isEmpty()) return false
        if (items.lastOrNull()?.equals(text, ignoreCase = true) == true) return false
        if (items.size >= maxPending) return false
        items.addLast(text)
        return true
    }

    fun poll(): String? = if (items.isEmpty()) null else items.removeFirst()

    fun first(): String? = items.firstOrNull()

    fun size(): Int = items.size

    fun isEmpty(): Boolean = items.isEmpty()

    fun snapshot(): List<String> = items.toList()

    fun clear(): List<String> = items.toList().also { items.clear() }
}

/** Lightweight bus so the HUD and overlay can show queued mid-task instructions. */
object VoiceQueueBus {
    private val _queued = MutableStateFlow<List<String>>(emptyList())
    val queued: StateFlow<List<String>> = _queued.asStateFlow()

    fun publish(items: List<String>) {
        _queued.value = items.toList()
    }

    fun clear() {
        _queued.value = emptyList()
    }
}

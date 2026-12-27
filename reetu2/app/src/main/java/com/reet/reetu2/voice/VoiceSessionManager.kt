package com.reet.reetu2.voice

import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Explicit lifecycle states for Reet's continuous voice-operated assistant loop.
 */
enum class VoiceSessionState(val label: String) {
    IDLE("Idle"),
    LISTENING("Listening"),
    COMMAND_DETECTED("Command detected"),
    UNDERSTANDING("Understanding"),
    EXECUTING("Executing"),
    VERIFYING("Verifying"),
    SPEAKING("Speaking"),
    LISTENING_AGAIN("Listening again"),
    PAUSED("Paused"),
    STOPPED("Stopped"),
}

/**
 * Pure-Kotlin continuous speech restart & backoff policy shared across
 * HUD, Floating Orb service, and JVM unit tests.
 */
object ContinuousListeningPolicy {
    const val RECOVERABLE_SILENCE_DELAY_MS = 90L
    const val POST_ACTION_RESUME_DELAY_MS = 40L
    const val PERMISSION_REQUIRED_MESSAGE =
        "Microphone permission band hai — Permissions Center me allow karein."

    fun isFastRestartError(errorCode: Int): Boolean =
        errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
            errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

    fun isFatalStopError(errorCode: Int): Boolean =
        errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
            errorCode == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
            errorCode == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE

    fun retryDelayMs(errorCode: Int, consecutiveErrors: Int): Long = when {
        isFastRestartError(errorCode) -> RECOVERABLE_SILENCE_DELAY_MS
        isFatalStopError(errorCode) -> Long.MAX_VALUE
        else -> when (consecutiveErrors.coerceAtLeast(1)) {
            1 -> 250L
            2 -> 600L
            else -> 1_200L
        }
    }
}

/**
 * Process-local reactive bus mirroring live [VoiceSessionState] across HUD and overlay.
 */
object VoiceSessionBus {
    private val _state = MutableStateFlow(VoiceSessionState.IDLE)
    val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    fun publish(state: VoiceSessionState, sessionActive: Boolean? = null) {
        _state.value = state
        if (sessionActive != null) {
            _active.value = sessionActive
        }
    }

    fun setSessionActive(active: Boolean) {
        _active.value = active
        if (!active && _state.value !in setOf(VoiceSessionState.PAUSED, VoiceSessionState.STOPPED)) {
            _state.value = VoiceSessionState.STOPPED
        }
    }
}

/**
 * Pure-Kotlin wake-word parser shared by the HUD, floating orb voice loop and unit tests.
 * Matches the configured wake word (or the built-in "Reet/Reetu/रीत/रीतु" family) only at
 * the start of an utterance, optionally preceded by a short greeting like "hey" or "सुनो".
 */
object WakeWordMatcher {
    data class WakeResult(val matched: Boolean, val strippedCommand: String)

    private const val DEFAULT_WAKE_WORD = "Reet"
    private const val SEPARATORS = ",.;:!?…-–—।॥\"'“”‘’"
    private val GREETING_PREFIXES = listOf("hey", "ok", "hi", "hello", "सुनो", "अरे")
    private val STANDARD_WAKE_VARIANTS = listOf("reet", "reetu", "रीत", "रीतु", "रीतू", "jarvis", "जार्विस")

    fun extractCommandAfterWakeWord(transcript: String, customWakeWord: String): WakeResult {
        val raw = transcript.trim()
        if (raw.isEmpty()) return WakeResult(false, raw)

        val configured = customWakeWord.trim().ifBlank { DEFAULT_WAKE_WORD }
        val wakeCandidates = LinkedHashSet<String>().apply {
            add(configured)
            val lower = configured.lowercase()
            if (lower == "reet" || lower.startsWith("reet")) {
                addAll(STANDARD_WAKE_VARIANTS)
            }
        }.sortedByDescending { it.length }

        val leadingStart = skipSeparators(raw, 0)
        matchWakeAt(raw, leadingStart, wakeCandidates)?.let { return it }

        for (greeting in GREETING_PREFIXES) {
            if (!matchesTokenAt(raw, leadingStart, greeting)) continue
            val wakeStart = skipSeparators(raw, leadingStart + greeting.length)
            if (wakeStart >= raw.length) continue
            matchWakeAt(raw, wakeStart, wakeCandidates)?.let { return it }
        }
        return WakeResult(false, raw)
    }

    fun processTranscript(
        transcript: String,
        wakeWordEnabled: Boolean,
        customWakeWord: String,
        inActiveGraceWindow: Boolean,
    ): WakeResult {
        val trimmed = transcript.trim()
        if (!wakeWordEnabled || inActiveGraceWindow) {
            val stripped = extractCommandAfterWakeWord(trimmed, customWakeWord)
            return if (stripped.matched) stripped else WakeResult(true, trimmed)
        }
        return extractCommandAfterWakeWord(trimmed, customWakeWord)
    }

    private fun matchWakeAt(raw: String, start: Int, candidates: List<String>): WakeResult? {
        for (candidate in candidates) {
            if (!matchesTokenAt(raw, start, candidate)) continue
            val commandStart = skipSeparators(raw, start + candidate.length)
            return WakeResult(true, raw.substring(commandStart).trim())
        }
        return null
    }

    private fun matchesTokenAt(text: String, start: Int, token: String): Boolean {
        if (token.isEmpty() || start < 0 || start + token.length > text.length) return false
        if (start > 0 && isWordChar(text[start - 1])) return false
        if (!text.regionMatches(start, token, 0, token.length, ignoreCase = true)) return false
        val end = start + token.length
        if (end < text.length && (isWordChar(text[end]) || text[end] == '\'' || text[end] == '’')) return false
        return true
    }

    private fun skipSeparators(text: String, from: Int): Int {
        var index = from.coerceAtLeast(0)
        while (index < text.length && isSeparator(text[index])) index++
        return index
    }

    private fun isSeparator(ch: Char): Boolean = ch.isWhitespace() || ch in SEPARATORS

    private fun isWordChar(ch: Char): Boolean {
        if (ch.isLetterOrDigit()) return true
        val type = Character.getType(ch)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }
}

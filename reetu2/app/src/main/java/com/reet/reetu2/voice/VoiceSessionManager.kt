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

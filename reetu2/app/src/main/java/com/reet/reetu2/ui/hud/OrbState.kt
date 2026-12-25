package com.reet.reetu2.ui.hud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    ACTING,
    SPEAKING,
}

/**
 * Pure reducer mapping existing voice + ChatViewModel state into the 5 HUD/overlay orb states.
 */
fun reduceOrbState(
    listening: Boolean,
    speaking: Boolean,
    isStreaming: Boolean,
    localActing: Boolean = false,
    streamingPreview: String = "",
    transcribing: Boolean = false,
    hasLiveSteps: Boolean = false,
    currentStepLabel: String = "",
): OrbState = when {
    listening -> OrbState.LISTENING
    transcribing -> OrbState.THINKING
    localActing -> OrbState.ACTING
    speaking -> OrbState.SPEAKING
    isStreaming -> {
        val hintsAction = hasLiveSteps ||
            currentStepLabel.isNotBlank() ||
            streamingPreview.contains("REET_ACTION", ignoreCase = true) ||
            streamingPreview.contains("Checking device", ignoreCase = true) ||
            streamingPreview.contains("**Phone Actions**", ignoreCase = true)
        if (hintsAction) OrbState.ACTING else OrbState.THINKING
    }
    else -> OrbState.IDLE
}

/**
 * Lightweight process-local bridge syncing live [OrbState] and notification Stop requests
 * between the Home HUD and [com.reet.reetu2.phone.ReetFloatingPetService] / Quick Tile.
 */
object ReetuOrbStateBus {
    private val _state = MutableStateFlow(OrbState.IDLE)
    val state: StateFlow<OrbState> = _state.asStateFlow()

    private val _stopSeq = MutableStateFlow(0)
    val stopSeq: StateFlow<Int> = _stopSeq.asStateFlow()

    fun publish(orbState: OrbState) {
        _state.value = orbState
    }

    fun requestStop() {
        _stopSeq.update { it + 1 }
    }
}

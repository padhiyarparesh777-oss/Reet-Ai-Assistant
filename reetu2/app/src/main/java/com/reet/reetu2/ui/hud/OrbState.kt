package com.reet.reetu2.ui.hud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    ANALYZING_SCREEN,
    ACTING,
    SPEAKING,
    SUCCESS,
    ERROR,
}

/**
 * Pure reducer mapping voice, Screen Vision, and ChatViewModel state into
 * the 8 HUD/overlay orb states.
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
    speechPending: Boolean = false,
    requestInFlight: Boolean = false,
    analyzingScreen: Boolean = false,
    recentOutcomeSuccess: Boolean? = null,
): OrbState = when {
    listening -> OrbState.LISTENING
    analyzingScreen -> OrbState.ANALYZING_SCREEN
    transcribing -> OrbState.THINKING
    localActing -> OrbState.ACTING
    speaking || speechPending -> OrbState.SPEAKING
    isStreaming || requestInFlight -> {
        val hintsAction = hasLiveSteps ||
            currentStepLabel.isNotBlank() ||
            streamingPreview.contains("REET_ACTION", ignoreCase = true) ||
            streamingPreview.contains("Checking device", ignoreCase = true) ||
            streamingPreview.contains("**Phone Actions**", ignoreCase = true)
        val hintsScreen = currentStepLabel.contains("screen", ignoreCase = true) ||
            currentStepLabel.contains("vision", ignoreCase = true) ||
            currentStepLabel.contains("Read screen", ignoreCase = true)
        when {
            hintsScreen -> OrbState.ANALYZING_SCREEN
            hintsAction -> OrbState.ACTING
            else -> OrbState.THINKING
        }
    }
    recentOutcomeSuccess == true -> OrbState.SUCCESS
    recentOutcomeSuccess == false -> OrbState.ERROR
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

package com.reet.reetu2.phone

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-local state of the foreground (Activity-owned) [com.reet.reetu2.vm.ChatViewModel]
 * while it keeps finishing a turn/TTS after the app goes to the background.
 *
 * The floating-orb service uses [ForegroundTurnState.busy] to keep background
 * microphone listening paused until the foreground turn/TTS really settles,
 * [requestStop] lets a background Stop/orb tap cancel that foreground turn too,
 * and [touchWakeGrace] / [isWakeGraceActive] seamlessly hand off an active wake-word
 * conversation window when an action (e.g., "Instagram open karo") backgrounds MainActivity.
 */
data class ForegroundTurnState(
    val busy: Boolean = false,
    val speaking: Boolean = false,
    val thinking: Boolean = false,
)

object ReetForegroundTurnBus {
    private val _state = MutableStateFlow(ForegroundTurnState())
    val state: StateFlow<ForegroundTurnState> = _state.asStateFlow()
    private val lock = Any()
    private val stopActions = mutableListOf<Pair<Any, () -> Unit>>()

    @Volatile
    var lastWakeGraceElapsedMs: Long = 0L
        private set

    fun setState(value: ForegroundTurnState) {
        _state.value = value
    }

    fun clear() {
        _state.value = ForegroundTurnState()
    }

    fun touchWakeGrace(nowElapsedMs: Long) {
        if (nowElapsedMs > 0L) {
            lastWakeGraceElapsedMs = maxOf(lastWakeGraceElapsedMs, nowElapsedMs)
        }
    }

    fun clearWakeGrace() {
        lastWakeGraceElapsedMs = 0L
    }

    fun isWakeGraceActive(nowElapsedMs: Long, windowMs: Long): Boolean {
        val last = lastWakeGraceElapsedMs
        return last > 0L && (nowElapsedMs - last) in 0L until windowMs
    }

    fun registerStop(owner: Any, action: () -> Unit) {
        synchronized(lock) {
            stopActions.removeAll { it.first === owner }
            stopActions.add(owner to action)
        }
    }

    fun unregisterStop(owner: Any) {
        synchronized(lock) {
            stopActions.removeAll { it.first === owner }
        }
    }

    fun requestStop() {
        val actions = synchronized(lock) { stopActions.map { it.second } }
        actions.forEach { runCatching { it() } }
    }
}

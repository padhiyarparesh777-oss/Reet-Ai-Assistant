package com.reet.reetu2.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.CopyOnWriteArrayList

enum class AutomationStatus(val label: String) {
    READY("READY"),
    ACTING("ACTING"),
    PAUSED("PAUSED"),
    STOPPED("STOPPED"),
    ACCESSIBILITY_OFF("A11Y OFF"),
}

data class AutomationState(
    val status: AutomationStatus = AutomationStatus.READY,
    val paused: Boolean = false,
    val cursorEnabled: Boolean = true,
    val activeTaskLabel: String = "",
    val lastResultNote: String = "",
    val emergencyStopCount: Long = 0L,
    val accessibilityDropNotified: Boolean = false,
    val updatedAtMs: Long = 0L,
)

/**
 * Shared process-local controller for REET AI & JARVIS AI Android automation:
 * - Emergency Stop immediately cancels running multi-step loops, UI plans, and cursor overlays.
 * - Pause/Resume gates all accessibility UI actions cleanly without disabling Android settings.
 * - Detects Accessibility service disconnects so the UI can prompt sanctioned recovery.
 */
object AutomationControlBus {
    private val _state = MutableStateFlow(AutomationState())
    val state: StateFlow<AutomationState> = _state.asStateFlow()

    @Volatile
    private var activePlanExecutor: PilotPlanExecutor? = null

    private val emergencyHooks = CopyOnWriteArrayList<() -> Unit>()

    fun registerEmergencyHook(hook: () -> Unit): () -> Unit {
        emergencyHooks.add(hook)
        return { emergencyHooks.remove(hook) }
    }

    fun registerPlanExecutor(executor: PilotPlanExecutor?) {
        activePlanExecutor = executor
    }

    fun isPaused(): Boolean = _state.value.paused

    fun setCursorEnabled(enabled: Boolean) {
        _state.update { it.copy(cursorEnabled = enabled, updatedAtMs = System.currentTimeMillis()) }
    }

    fun markTaskStarted(taskLabel: String) {
        _state.update { current ->
            if (current.paused) {
                current
            } else {
                current.copy(
                    status = AutomationStatus.ACTING,
                    activeTaskLabel = taskLabel.take(80),
                    updatedAtMs = System.currentTimeMillis(),
                )
            }
        }
    }

    fun markTaskFinished(note: String = "") {
        _state.update { current ->
            current.copy(
                status = if (current.paused) AutomationStatus.PAUSED else AutomationStatus.READY,
                activeTaskLabel = "",
                lastResultNote = note.ifBlank { current.lastResultNote }.take(120),
                updatedAtMs = System.currentTimeMillis(),
            )
        }
    }

    fun pause(reason: String = "Automation paused by user") {
        runCatching { activePlanExecutor?.cancel() }
        AgentActionCoordinator.nextCommandToken()
        _state.update {
            it.copy(
                status = AutomationStatus.PAUSED,
                paused = true,
                activeTaskLabel = "",
                lastResultNote = reason.take(120),
                updatedAtMs = System.currentTimeMillis(),
            )
        }
        AgentActivityLog.record(
            phase = AgentPhase.STOPPED,
            title = "Automation paused",
            detail = reason,
            ok = true,
        )
    }

    fun resume() {
        _state.update {
            it.copy(
                status = AutomationStatus.READY,
                paused = false,
                lastResultNote = "Automation resumed",
                updatedAtMs = System.currentTimeMillis(),
            )
        }
        AgentActivityLog.record(
            phase = AgentPhase.UNDERSTANDING,
            title = "Automation resumed",
            detail = "Shared REET/JARVIS Android control ready.",
            ok = true,
        )
    }

    fun togglePause(): Boolean =
        if (_state.value.paused) {
            resume()
            false
        } else {
            pause()
            true
        }

    fun emergencyStop(reason: String = "Emergency stop triggered") {
        runCatching { activePlanExecutor?.cancel() }
        activePlanExecutor = null
        AgentActionCoordinator.nextCommandToken()
        _state.update { current ->
            current.copy(
                status = if (current.paused) AutomationStatus.PAUSED else AutomationStatus.STOPPED,
                activeTaskLabel = "",
                lastResultNote = reason.take(120),
                emergencyStopCount = current.emergencyStopCount + 1L,
                updatedAtMs = System.currentTimeMillis(),
            )
        }
        AgentActivityLog.record(
            phase = AgentPhase.STOPPED,
            title = "Emergency stop",
            detail = reason,
            ok = false,
        )
        emergencyHooks.forEach { hook -> runCatching { hook() } }
    }

    fun reportAccessibilityState(enabled: Boolean) {
        _state.update { current ->
            when {
                !enabled -> current.copy(
                    status = AutomationStatus.ACCESSIBILITY_OFF,
                    activeTaskLabel = "",
                    accessibilityDropNotified = true,
                    updatedAtMs = System.currentTimeMillis(),
                )
                current.paused -> current.copy(
                    status = AutomationStatus.PAUSED,
                    accessibilityDropNotified = false,
                    updatedAtMs = System.currentTimeMillis(),
                )
                else -> current.copy(
                    status = AutomationStatus.READY,
                    accessibilityDropNotified = false,
                    updatedAtMs = System.currentTimeMillis(),
                )
            }
        }
    }

    fun resetForTests() {
        activePlanExecutor = null
        _state.value = AutomationState()
    }
}

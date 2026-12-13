package com.reet.assistant.voice

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

data class WakeEvent(
    val matchedPhrase: String,
    val trailingCommand: String,
    val triggeredAt: Long = System.currentTimeMillis(),
)

object WakeWordBus {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    @Volatile
    var isAppForeground: Boolean = false
        private set

    private val _ttsPaused = MutableStateFlow(false)
    private val _voiceCapturePaused = MutableStateFlow(false)
    val isPausedFlow = combine(_ttsPaused, _voiceCapturePaused) { tts, voice -> tts || voice }

    private val _wakeEvents = MutableSharedFlow<WakeEvent>(extraBufferCapacity = 2)
    val wakeEvents: SharedFlow<WakeEvent> = _wakeEvents.asSharedFlow()

    private val _serviceStatus = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val serviceStatus: SharedFlow<String> = _serviceStatus.asSharedFlow()

    private val _serviceStoppedExternally = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val serviceStoppedExternally: SharedFlow<Unit> = _serviceStoppedExternally.asSharedFlow()

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun setAppForeground(foreground: Boolean) {
        isAppForeground = foreground
    }

    fun setTtsPaused(paused: Boolean) {
        _ttsPaused.value = paused
    }

    fun setVoiceCapturePaused(paused: Boolean) {
        _voiceCapturePaused.value = paused
    }

    fun isPausedNow(): Boolean = _ttsPaused.value || _voiceCapturePaused.value

    fun emitWake(event: WakeEvent) {
        _wakeEvents.tryEmit(event)
    }

    fun emitStatus(message: String) {
        _serviceStatus.tryEmit(message)
    }

    fun emitStoppedExternally() {
        _serviceStoppedExternally.tryEmit(Unit)
    }
}

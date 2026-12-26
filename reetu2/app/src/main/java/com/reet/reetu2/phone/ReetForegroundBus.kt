package com.reet.reetu2.phone

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-local activity visibility bridge.
 *
 * - [isForeground] tracks whether MainActivity is started so the floating-orb
 *   foreground service pauses its own microphone listener while the HUD owns speech.
 * - [hudVisible] tracks whether the Compose HUD is on screen and rendering the
 *   live caption card, so the overlay service does not draw a duplicate card.
 */
object ReetForegroundBus {
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    private val _hudVisible = MutableStateFlow(false)
    val hudVisible: StateFlow<Boolean> = _hudVisible.asStateFlow()

    fun setForeground(value: Boolean) {
        _isForeground.value = value
    }

    fun setHudVisible(value: Boolean) {
        _hudVisible.value = value
    }
}

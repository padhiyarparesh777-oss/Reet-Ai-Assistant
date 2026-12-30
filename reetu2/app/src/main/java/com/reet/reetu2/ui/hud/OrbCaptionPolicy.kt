package com.reet.reetu2.ui.hud

/**
 * Pure visibility rules shared by the HUD caption card and the floating overlay
 * service. A caption stays visible while a voice turn is genuinely active or
 * streaming, then expires [IDLE_HIDE_MS] after its last update/activity. A bare
 * re-armed listening state must never resurrect an already-settled turn.
 */
object OrbCaptionPolicy {
    const val IDLE_HIDE_MS = 10_000L

    fun keepsAlive(
        caption: OrbCaptionState,
        orbState: OrbState,
        transcribing: Boolean = false,
        awaitingReply: Boolean = false,
    ): Boolean {
        if (caption.isEmpty) return false
        if (caption.streaming || transcribing || awaitingReply) return true
        return when (orbState) {
            OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING, OrbState.SPEAKING -> true
            OrbState.LISTENING -> caption.utterance.isNotBlank() && !caption.utteranceFinal
            OrbState.IDLE, OrbState.SUCCESS, OrbState.ERROR -> false
        }
    }

    fun shouldShow(
        caption: OrbCaptionState,
        nowElapsedMs: Long,
        lastVisibleElapsedMs: Long,
        keepsAlive: Boolean,
        idleHideMs: Long = IDLE_HIDE_MS,
    ): Boolean {
        if (caption.isEmpty) return false
        if (keepsAlive) return true
        return nowElapsedMs - lastVisibleElapsedMs < idleHideMs
    }

    fun isExpired(
        caption: OrbCaptionState,
        nowElapsedMs: Long,
        lastVisibleElapsedMs: Long,
        keepsAlive: Boolean,
        idleHideMs: Long = IDLE_HIDE_MS,
    ): Boolean = !caption.isEmpty &&
        !keepsAlive &&
        !shouldShow(caption, nowElapsedMs, lastVisibleElapsedMs, keepsAlive, idleHideMs)

    /** Remaining visible time using wall-clock age, for fresh compositions with cached captions. */
    fun remainingMs(
        caption: OrbCaptionState,
        nowWallMs: Long,
        keepsAlive: Boolean,
        idleHideMs: Long = IDLE_HIDE_MS,
    ): Long {
        if (caption.isEmpty) return 0L
        if (keepsAlive) return idleHideMs
        val age = (nowWallMs - caption.updatedAtMs).coerceAtLeast(0L)
        return (idleHideMs - age).coerceAtLeast(0L)
    }
}

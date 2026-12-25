package com.reet.reetu2.vision

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-local reactive hub for live MediaProjection screen vision state and the
 * latest deduplicated screen frame.
 */
object ScreenVisionBus {

    private val _state = MutableStateFlow(ScreenVisionState())
    val state: StateFlow<ScreenVisionState> = _state.asStateFlow()

    @Volatile
    var onPauseRequested: (() -> Unit)? = null

    @Volatile
    var onResumeRequested: (() -> Unit)? = null

    @Volatile
    var onStopRequested: (() -> Unit)? = null

    fun setRequestingPermission() {
        _state.update {
            it.copy(
                status = ScreenVisionStatus.REQUESTING_PERMISSION,
                lastError = "",
                protectedReason = "",
                lastUpdatedMs = System.currentTimeMillis(),
            )
        }
    }

    fun setCapturingStarted(continuousObservation: Boolean = true) {
        _state.update {
            it.copy(
                status = ScreenVisionStatus.CAPTURING,
                paused = false,
                continuousObservation = continuousObservation,
                protectedReason = "",
                lastError = "",
                lastUpdatedMs = System.currentTimeMillis(),
            )
        }
    }

    fun publishFrame(snapshot: ScreenFrameSnapshot) {
        _state.update { current ->
            current.copy(
                status = ScreenVisionStatus.CAPTURING,
                latestFrame = snapshot,
                framesCaptured = current.framesCaptured + 1L,
                paused = false,
                protectedReason = "",
                lastError = "",
                lastUpdatedMs = snapshot.capturedAtMs,
            )
        }
    }

    fun recordDuplicateSkipped(intervalMs: Long) {
        _state.update { current ->
            current.copy(
                framesSkippedDuplicate = current.framesSkippedDuplicate + 1L,
                adaptiveIntervalMs = intervalMs,
            )
        }
    }

    fun updateAdaptiveInterval(intervalMs: Long) {
        _state.update { current ->
            if (current.adaptiveIntervalMs == intervalMs) current else current.copy(adaptiveIntervalMs = intervalMs)
        }
    }

    fun setPaused(paused: Boolean) {
        _state.update { current ->
            if (!current.isSharingActive) {
                current
            } else {
                current.copy(
                    status = if (paused) ScreenVisionStatus.PAUSED else ScreenVisionStatus.CAPTURING,
                    paused = paused,
                    protectedReason = if (paused) "" else current.protectedReason,
                    lastUpdatedMs = System.currentTimeMillis(),
                )
            }
        }
    }

    fun setProtectedScreen(reason: String) {
        _state.update { current ->
            if (!current.isSharingActive) {
                current
            } else {
                current.copy(
                    status = ScreenVisionStatus.PROTECTED_SCREEN,
                    latestFrame = null,
                    protectedReason = reason,
                    lastUpdatedMs = System.currentTimeMillis(),
                )
            }
        }
    }

    fun clearProtectedScreenIfActive() {
        _state.update { current ->
            if (current.status == ScreenVisionStatus.PROTECTED_SCREEN) {
                current.copy(
                    status = if (current.paused) ScreenVisionStatus.PAUSED else ScreenVisionStatus.CAPTURING,
                    protectedReason = "",
                    lastUpdatedMs = System.currentTimeMillis(),
                )
            } else {
                current
            }
        }
    }

    fun setError(message: String) {
        _state.update {
            ScreenVisionState(
                status = ScreenVisionStatus.ERROR,
                lastError = message,
                lastUpdatedMs = System.currentTimeMillis(),
            )
        }
    }

    fun resetStopped() {
        _state.value = ScreenVisionState(
            status = ScreenVisionStatus.STOPPED,
            lastUpdatedMs = System.currentTimeMillis(),
        )
    }

    /** Returns the latest screen frame only if sharing is actively capturing and not stale. */
    fun latestFreshFrame(maxAgeMs: Long = ScreenCapturePolicy.DEFAULT_FRESH_MAX_AGE_MS): ScreenFrameSnapshot? {
        val current = _state.value
        if (current.status != ScreenVisionStatus.CAPTURING) return null
        val frame = current.latestFrame ?: return null
        val age = (System.currentTimeMillis() - frame.capturedAtMs).coerceAtLeast(0L)
        return if (age <= maxAgeMs) frame else null
    }

    fun requestStart(context: Context) {
        val intent = Intent(context, ScreenVisionPermissionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { err ->
                setError("Screen share permission screen nahi khul payi: ${err.message ?: "blocked"}")
            }
    }

    fun requestPause(context: Context? = null) {
        val cb = onPauseRequested
        if (cb != null) {
            cb()
            return
        }
        if (context != null && _state.value.isSharingActive) {
            val intent = Intent(context, ScreenVisionService::class.java).setAction(ScreenVisionService.ACTION_PAUSE)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }

    fun requestResume(context: Context? = null) {
        val cb = onResumeRequested
        if (cb != null) {
            cb()
            return
        }
        if (context != null && _state.value.isSharingActive) {
            val intent = Intent(context, ScreenVisionService::class.java).setAction(ScreenVisionService.ACTION_RESUME)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }

    fun requestStop(context: Context? = null) {
        val cb = onStopRequested
        if (cb != null) {
            cb()
            return
        }
        if (context != null) {
            runCatching { context.stopService(Intent(context, ScreenVisionService::class.java)) }
        }
        resetStopped()
    }
}

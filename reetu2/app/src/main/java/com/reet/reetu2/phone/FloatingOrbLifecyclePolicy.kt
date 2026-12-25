package com.reet.reetu2.phone

/**
 * Pure startId/generation guard for the floating orb service's hide-then-stop flow.
 *
 * A hide request saves settings asynchronously and then stops the service. If a
 * newer ACTION_START/ACTION_STOP_ACTIVE arrives in the meantime, its startId and
 * generation advance and the stale hide continuation must neither overwrite the
 * freshly enabled setting nor call stopSelf() on the restarted overlay.
 */
object FloatingOrbLifecyclePolicy {
    fun isHideStillCurrent(
        hideGeneration: Int,
        currentGeneration: Int,
        hideStartId: Int,
        latestStartId: Int,
    ): Boolean = hideGeneration == currentGeneration && hideStartId == latestStartId

    /** ACTION_START after a hide must un-hide the existing overlay root. */
    fun shouldRestoreOverlayOnRestart(stopping: Boolean, hasOverlayRoot: Boolean): Boolean =
        hasOverlayRoot && stopping

    /** A delayed "open blocked" fallback must not fire after foreground arrival or hide supersedes it. */
    fun shouldPostOpenFallback(requestToken: Int, currentToken: Int, foreground: Boolean): Boolean =
        requestToken == currentToken && !foreground
}

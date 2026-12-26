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

data class OrbAttachedPanelCoordinates(
    val x: Int,
    val y: Int,
    val placedRight: Boolean,
)

/**
 * Pure-Kotlin coordinated window geometry keeping the floating text overlay
 * anchored beside the orb without covering the orb or clipping system bars / IME.
 */
object OrbAttachedPanelLayoutPolicy {
    fun compute(
        orbX: Int,
        orbY: Int,
        orbSizePx: Int,
        panelWidthPx: Int,
        panelHeightPx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int,
        gapPx: Int,
        marginPx: Int,
        topSafePx: Int,
        bottomSafePx: Int,
    ): OrbAttachedPanelCoordinates {
        val safeScreenW = screenWidthPx.coerceAtLeast(panelWidthPx + marginPx * 2)
        val safeScreenH = screenHeightPx.coerceAtLeast(topSafePx + bottomSafePx + panelHeightPx)
        val orbCenterX = orbX + orbSizePx / 2
        val spaceRight = safeScreenW - (orbX + orbSizePx + gapPx + marginPx)
        val spaceLeft = orbX - (gapPx + marginPx)
        val placeRight = when {
            spaceRight >= panelWidthPx -> true
            spaceLeft >= panelWidthPx -> false
            else -> orbCenterX <= safeScreenW / 2
        }
        val rawX = if (placeRight) {
            orbX + orbSizePx + gapPx
        } else {
            orbX - panelWidthPx - gapPx
        }
        val maxX = (safeScreenW - panelWidthPx - marginPx).coerceAtLeast(marginPx)
        val clampedX = rawX.coerceIn(marginPx, maxX)

        val minY = topSafePx.coerceAtLeast(marginPx)
        val maxY = (safeScreenH - bottomSafePx - panelHeightPx).coerceAtLeast(minY)
        val idealY = orbY + (orbSizePx - panelHeightPx) / 2
        val clampedY = idealY.coerceIn(minY, maxY)
        return OrbAttachedPanelCoordinates(
            x = clampedX,
            y = clampedY,
            placedRight = placeRight,
        )
    }
}

/**
 * Pure-Kotlin geometry for floating character edge-peek hiding and safe
 * attached-panel / thought-bubble alignment when Reet is partially tucked on an edge.
 */
object EdgePeekPolicy {
    fun computeEdgeX(
        onLeftEdge: Boolean,
        screenWidthPx: Int,
        characterSizePx: Int,
        peeking: Boolean,
        hidePercent: Int,
    ): Int {
        if (!peeking) {
            return if (onLeftEdge) 0 else (screenWidthPx - characterSizePx).coerceAtLeast(0)
        }
        val offset = (characterSizePx * hidePercent.coerceIn(15, 65)) / 100
        return if (onLeftEdge) {
            -offset
        } else {
            screenWidthPx - characterSizePx + offset
        }
    }

    fun attachedVisibleOrbX(
        rawOrbX: Int,
        screenWidthPx: Int,
        orbSizePx: Int,
    ): Int = rawOrbX.coerceIn(0, (screenWidthPx - orbSizePx).coerceAtLeast(0))
}

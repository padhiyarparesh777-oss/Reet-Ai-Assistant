package com.reet.reetu2.ui.hud

/**
 * Adaptive quality tiers for the real-time OpenGL 3D particle core. Even the
 * LOW tier draws more than 2,000 particles on the full-size HUD field.
 */
internal enum class CoreQualityTier(
    val particleFraction: Float,
    val lineFraction: Float,
    val renderScale: Float,
    val bloomIterations: Int,
) {
    HIGH(particleFraction = 1.00f, lineFraction = 1.00f, renderScale = 0.86f, bloomIterations = 2),
    MEDIUM(particleFraction = 0.78f, lineFraction = 0.80f, renderScale = 0.72f, bloomIterations = 2),
    LOW(particleFraction = 0.58f, lineFraction = 0.58f, renderScale = 0.60f, bloomIterations = 1),
}

/**
 * Frame-pacing governor: lowers render scale / particle / line counts if the
 * device sustains slow frames, and restores quality after a sustained run at
 * 60 fps or faster. Pure Kotlin so it is covered by JVM tests without a GPU.
 */
internal class CoreQualityGovernor(initialTier: CoreQualityTier = CoreQualityTier.HIGH) {

    var tier: CoreQualityTier = initialTier
        private set

    private var smoothedFrameMs = 16.6f
    private var slowAccum = 0f
    private var fastAccum = 0f
    private var cooldown = 0f

    /** Feed one measured frame delta. Returns true when the tier changed. */
    fun update(dtSec: Float): Boolean {
        if (dtSec <= 0f || dtSec > 0.25f) return false
        val ms = dtSec * 1000f
        smoothedFrameMs += (ms - smoothedFrameMs) * 0.08f

        if (cooldown > 0f) {
            cooldown = (cooldown - dtSec).coerceAtLeast(0f)
            return false
        }

        if (smoothedFrameMs > 21.0f) {
            slowAccum += dtSec
            fastAccum = (fastAccum - dtSec * 0.5f).coerceAtLeast(0f)
            if (slowAccum >= 1.1f) {
                slowAccum = 0f
                return stepDown()
            }
        } else if (smoothedFrameMs < 19.0f) {
            fastAccum += dtSec
            slowAccum = (slowAccum - dtSec * 0.5f).coerceAtLeast(0f)
            if (fastAccum >= 6.0f) {
                fastAccum = 0f
                return stepUp()
            }
        } else {
            slowAccum = (slowAccum - dtSec * 0.6f).coerceAtLeast(0f)
            fastAccum = (fastAccum - dtSec * 0.6f).coerceAtLeast(0f)
        }
        return false
    }

    fun reset(initialTier: CoreQualityTier) {
        tier = initialTier
        smoothedFrameMs = 16.6f
        slowAccum = 0f
        fastAccum = 0f
        cooldown = 0f
    }

    private fun stepDown(): Boolean {
        val nextOrdinal = tier.ordinal + 1
        if (nextOrdinal >= CoreQualityTier.entries.size) return false
        tier = CoreQualityTier.entries[nextOrdinal]
        cooldown = 2.0f
        return true
    }

    private fun stepUp(): Boolean {
        val nextOrdinal = tier.ordinal - 1
        if (nextOrdinal < 0) return false
        tier = CoreQualityTier.entries[nextOrdinal]
        cooldown = 3.0f
        return true
    }
}

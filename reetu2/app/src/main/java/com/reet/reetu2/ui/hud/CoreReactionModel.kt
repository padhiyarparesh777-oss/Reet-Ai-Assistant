package com.reet.reetu2.ui.hud

import com.reet.reetu2.audio.AudioBands
import com.reet.reetu2.audio.CoreAudioAnalysis
import kotlin.math.exp
import kotlin.math.sin

/**
 * Smoothed, renderer-ready energy values derived from orb state + live audio.
 * All values are frame-rate independent and continuous across state changes.
 */
internal data class CoreFrame(
    val amplitude: Float,
    val bass: Float,
    val mid: Float,
    val treble: Float,
    val energy: Float,
    val rotationSpeed: Float,
    val glow: Float,
    val alertTint: Float = 0f,
    val scanPulse: Float = 0f,
    val patternFactor: Float = 0f,
)

/**
 * Pure-Kotlin envelope/smoothing model shared by the OpenGL renderer and the
 * floating overlay orb. Attack/release smoothing guarantees the core never
 * jumps, freezes, or resets when transitioning between states, and decays
 * smoothly back to the quiet idle baseline after listening/speaking ends.
 */
internal class CoreReactionModel {

    private var amplitude = 0f
    private var bass = 0f
    private var mid = 0f
    private var treble = 0f
    private var energy = IDLE_ENERGY
    private var rotationSpeed = IDLE_SPEED
    private var glow = 0.42f + 0.50f * IDLE_ENERGY
    private var alertTint = 0f
    private var scanPulse = 0f
    private var patternFactor = 0f

    fun step(
        dtRaw: Float,
        state: OrbState,
        micRms: Float = 0f,
        liveAudio: Boolean = false,
        liveAmplitude: Float = 0f,
        liveBass: Float = 0f,
        liveMid: Float = 0f,
        liveTreble: Float = 0f,
        timeSec: Float = 0f,
    ): CoreFrame {
        val dt = dtRaw.coerceIn(0f, 0.05f)
        val mic = micRms.coerceIn(0f, 1f)
        val la = liveAmplitude.coerceIn(0f, 1f)
        val lb = liveBass.coerceIn(0f, 1f)
        val lm = liveMid.coerceIn(0f, 1f)
        val lt = liveTreble.coerceIn(0f, 1f)

        var targetAmp = 0f
        var targetBass = 0f
        var targetMid = 0f
        var targetTreble = 0f
        var targetAlertTint = 0f
        var targetScanPulse = 0f
        var targetPattern = 0f
        val baseEnergy: Float
        val baseSpeed: Float
        when (state) {
            OrbState.IDLE -> {
                baseEnergy = IDLE_ENERGY
                baseSpeed = IDLE_SPEED
            }
            OrbState.THINKING -> {
                targetMid = 0.28f + 0.22f * sin(timeSec * 3.1f)
                targetTreble = 0.32f + 0.24f * sin(timeSec * 5.2f)
                targetPattern = 1.0f
                baseEnergy = 0.56f
                baseSpeed = 1.15f
            }
            OrbState.ANALYZING_SCREEN -> {
                val wave = 0.5f + 0.5f * sin(timeSec * 4.4f)
                targetMid = 0.25f + 0.35f * wave
                targetTreble = 0.30f + 0.40f * wave
                targetScanPulse = 0.55f + 0.45f * wave
                targetPattern = 0.85f
                baseEnergy = 0.60f
                baseSpeed = 0.96f
            }
            OrbState.ACTING -> {
                targetPattern = 0.65f
                baseEnergy = 0.66f
                baseSpeed = 1.04f
            }
            OrbState.SUCCESS -> {
                targetBass = 0.35f
                targetMid = 0.25f
                baseEnergy = 0.72f
                baseSpeed = 0.46f
            }
            OrbState.ERROR -> {
                val throb = 0.5f + 0.5f * sin(timeSec * 7.8f)
                targetBass = 0.30f * throb
                targetAlertTint = 1f
                baseEnergy = 0.58f
                baseSpeed = 1.18f
            }
            OrbState.LISTENING -> {
                val livePresent = liveAudio && (la > 0.002f || lb > 0.002f || lm > 0.002f || lt > 0.002f)
                val bands = if (livePresent) {
                    AudioBands(maxOf(mic, la), lb, lm, lt)
                } else {
                    CoreAudioAnalysis.bandsFromRms(mic)
                }
                targetAmp = bands.amplitude
                targetBass = bands.bass
                targetMid = bands.mid
                targetTreble = bands.treble
                baseEnergy = 0.36f
                baseSpeed = 0.72f
            }
            OrbState.SPEAKING -> {
                val livePresent = liveAudio && (la > 0.004f || lb > 0.004f || lm > 0.004f || lt > 0.004f)
                val bands = if (livePresent) {
                    AudioBands(la, lb, lm, lt)
                } else {
                    // The platform Visualizer can be unavailable while TTS still plays.
                    // Speech-cadence shaping keeps the core alive without faking audio data.
                    CoreAudioAnalysis.syntheticSpeechBands(timeSec)
                }
                targetAmp = bands.amplitude
                targetBass = bands.bass
                targetMid = bands.mid
                targetTreble = bands.treble
                baseEnergy = 0.34f
                baseSpeed = 0.66f
            }
        }

        amplitude = envelope(amplitude, targetAmp, dt, 0.075f, 0.22f)
        bass = envelope(bass, targetBass, dt, 0.085f, 0.26f)
        mid = envelope(mid, targetMid, dt, 0.065f, 0.22f)
        treble = envelope(treble, targetTreble, dt, 0.050f, 0.18f)
        alertTint = envelope(alertTint, targetAlertTint, dt, 0.08f, 0.30f)
        scanPulse = envelope(scanPulse, targetScanPulse, dt, 0.10f, 0.28f)
        patternFactor = envelope(patternFactor, targetPattern, dt, 0.14f, 0.32f)

        val energyTarget = (baseEnergy + 0.50f * amplitude + 0.16f * bass + 0.08f * mid)
            .coerceIn(0.18f, 1.35f)
        energy = envelope(energy, energyTarget, dt, 0.20f, 0.42f)

        val speedTarget = (baseSpeed + 0.34f * amplitude + 0.16f * bass + 0.10f * mid)
            .coerceIn(0.24f, 1.60f)
        rotationSpeed = envelope(rotationSpeed, speedTarget, dt, 0.30f, 0.45f)

        val glowTarget = (0.42f + 0.50f * energy + 0.35f * bass + 0.25f * amplitude + 0.10f * treble)
            .coerceIn(0.30f, 1.80f)
        glow = envelope(glow, glowTarget, dt, 0.18f, 0.36f)

        return current()
    }

    /** Snap to a deterministic still frame (animations disabled / battery saver). */
    fun settleStatic(state: OrbState): CoreFrame {
        amplitude = 0f
        bass = 0f
        mid = 0f
        treble = 0f
        alertTint = if (state == OrbState.ERROR) 1f else 0f
        scanPulse = if (state == OrbState.ANALYZING_SCREEN) 0.7f else 0f
        patternFactor = if (state == OrbState.THINKING || state == OrbState.ANALYZING_SCREEN) 0.8f else 0f
        val baseEnergy = when (state) {
            OrbState.IDLE -> IDLE_ENERGY
            OrbState.THINKING -> 0.52f
            OrbState.ANALYZING_SCREEN -> 0.58f
            OrbState.ACTING -> 0.64f
            OrbState.LISTENING -> 0.38f
            OrbState.SPEAKING -> 0.36f
            OrbState.SUCCESS -> 0.70f
            OrbState.ERROR -> 0.58f
        }
        val baseSpeed = when (state) {
            OrbState.IDLE -> IDLE_SPEED
            OrbState.THINKING -> 1.02f
            OrbState.ANALYZING_SCREEN -> 0.90f
            OrbState.ACTING -> 0.92f
            OrbState.LISTENING -> 0.68f
            OrbState.SPEAKING -> 0.62f
            OrbState.SUCCESS -> 0.46f
            OrbState.ERROR -> 1.18f
        }
        energy = baseEnergy
        rotationSpeed = baseSpeed
        glow = (0.42f + 0.50f * baseEnergy).coerceIn(0.30f, 1.30f)
        return current()
    }

    fun current(): CoreFrame = CoreFrame(
        amplitude = amplitude,
        bass = bass,
        mid = mid,
        treble = treble,
        energy = energy,
        rotationSpeed = rotationSpeed,
        glow = glow,
        alertTint = alertTint,
        scanPulse = scanPulse,
        patternFactor = patternFactor,
    )

    private fun envelope(current: Float, target: Float, dt: Float, attackTau: Float, releaseTau: Float): Float {
        if (dt <= 0f) return current
        val tau = if (target > current) attackTau else releaseTau
        val k = 1f - exp(-dt / tau)
        return current + (target - current) * k
    }

    companion object {
        const val IDLE_ENERGY = 0.28f
        const val IDLE_SPEED = 0.30f
    }
}

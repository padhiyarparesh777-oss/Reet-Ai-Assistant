package com.reet.reetu2.ui.hud

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Pure-Kotlin articulated kitten motion model shared by the Compose HUD/preview
 * renderer and the Android floating-overlay renderer.
 *
 * Every body part (head, ears, eyes/pupils, body, front paws, tail) has its own
 * continuous drive values derived deterministically from pose, orb state, audio
 * level, touch/drag interaction and a monotonic animation clock.
 */
enum class CatEyeMode {
    OPEN,
    HAPPY,
    SLEEPY,
    LOVE,
    SAD,
}

/** User touch state fed into the articulated cat. */
data class CatInteraction(
    val pressed: Boolean = false,
    /** Normalized horizontal drag in -1..1. */
    val dragX: Float = 0f,
    /** Normalized vertical drag in -1..1. */
    val dragY: Float = 0f,
    /** Decaying 0..1 tap accent. */
    val tapPulse: Float = 0f,
)

/** Fully articulated cat frame. All offsets/sizes are fractions of the square cat box. */
data class CatFrame(
    val eyeMode: CatEyeMode = CatEyeMode.OPEN,
    val eyeOpen: Float = 1f,
    val wink: Float = 0f,
    val pupilX: Float = 0f,
    val pupilY: Float = 0f,
    val headTiltDeg: Float = 0f,
    val headOffsetX: Float = 0f,
    val headOffsetY: Float = 0f,
    val earLeftDeg: Float = 0f,
    val earRightDeg: Float = 0f,
    val earFlatten: Float = 0f,
    val bodyTiltDeg: Float = 0f,
    val bodyStretchX: Float = 1f,
    val bodyStretchY: Float = 1f,
    val bodyOffsetX: Float = 0f,
    val bodyOffsetY: Float = 0f,
    val hop: Float = 0f,
    val tailWag: Float = 0f,
    val tailCurl: Float = 0.55f,
    val leftPawAngleDeg: Float = 0f,
    val rightPawAngleDeg: Float = 0f,
    val leftPawLift: Float = 0f,
    val rightPawLift: Float = 0f,
    val mouthOpen: Float = 0f,
    val smile: Float = 0.6f,
    val blush: Float = 0f,
    val squish: Float = 0f,
    val aura: Float = 0f,
    val showHearts: Boolean = false,
    val showZzz: Boolean = false,
    val showSparkles: Boolean = false,
    val tear: Float = 0f,
) {
    companion object {
        /** Smoothly blends continuous articulation values while adopting discrete eye/particle flags. */
        fun blend(from: CatFrame, to: CatFrame, alpha: Float): CatFrame {
            val a = alpha.coerceIn(0f, 1f)
            fun f(start: Float, end: Float) = start + (end - start) * a
            return CatFrame(
                eyeMode = if (a >= 0.5f) to.eyeMode else from.eyeMode,
                eyeOpen = f(from.eyeOpen, to.eyeOpen),
                wink = f(from.wink, to.wink),
                pupilX = f(from.pupilX, to.pupilX),
                pupilY = f(from.pupilY, to.pupilY),
                headTiltDeg = f(from.headTiltDeg, to.headTiltDeg),
                headOffsetX = f(from.headOffsetX, to.headOffsetX),
                headOffsetY = f(from.headOffsetY, to.headOffsetY),
                earLeftDeg = f(from.earLeftDeg, to.earLeftDeg),
                earRightDeg = f(from.earRightDeg, to.earRightDeg),
                earFlatten = f(from.earFlatten, to.earFlatten),
                bodyTiltDeg = f(from.bodyTiltDeg, to.bodyTiltDeg),
                bodyStretchX = f(from.bodyStretchX, to.bodyStretchX),
                bodyStretchY = f(from.bodyStretchY, to.bodyStretchY),
                bodyOffsetX = f(from.bodyOffsetX, to.bodyOffsetX),
                bodyOffsetY = f(from.bodyOffsetY, to.bodyOffsetY),
                hop = f(from.hop, to.hop),
                tailWag = f(from.tailWag, to.tailWag),
                tailCurl = f(from.tailCurl, to.tailCurl),
                leftPawAngleDeg = f(from.leftPawAngleDeg, to.leftPawAngleDeg),
                rightPawAngleDeg = f(from.rightPawAngleDeg, to.rightPawAngleDeg),
                leftPawLift = f(from.leftPawLift, to.leftPawLift),
                rightPawLift = f(from.rightPawLift, to.rightPawLift),
                mouthOpen = f(from.mouthOpen, to.mouthOpen),
                smile = f(from.smile, to.smile),
                blush = f(from.blush, to.blush),
                squish = f(from.squish, to.squish),
                aura = f(from.aura, to.aura),
                showHearts = if (a >= 0.5f) to.showHearts else from.showHearts,
                showZzz = if (a >= 0.5f) to.showZzz else from.showZzz,
                showSparkles = if (a >= 0.5f) to.showSparkles else from.showSparkles,
                tear = f(from.tear, to.tear),
            )
        }
    }
}

object CatMotionEngine {

    fun frame(
        pose: ReetPose,
        orbState: OrbState,
        t: Float,
        rms: Float = 0f,
        idleStep: Int = 0,
        interaction: CatInteraction = CatInteraction(),
    ): CatFrame {
        val energy = rms.coerceIn(0f, 1f)
        val breath = sin(t * 2.15f)
        val earPhase = idleStep * 1.3f

        var eyeMode = CatEyeMode.OPEN
        var eyeOpen = 1f
        var wink = 0f
        var pupilX = 0f
        var pupilY = 0f
        var headTilt = 0f
        var headX = 0f
        var headY = 0f
        var earL = 0f
        var earR = 0f
        var earFlatten = 0f
        var bodyTilt = 0f
        var stretchX = 1f + 0.018f * breath
        var stretchY = 1f + 0.022f * breath
        var bodyX = 0f
        var bodyY = -0.006f * breath
        var hop = 0f
        var tailWag = 0.5f * sin(t * 2.4f + 0.4f)
        var tailCurl = 0.58f
        var leftPaw = 0f
        var rightPaw = 0f
        var leftLift = 0f
        var rightLift = 0f
        var mouthOpen = 0f
        var smile = 0.62f
        var blush = 0f
        var squish = 0f
        var aura = 0f
        var showHearts = false
        var showZzz = false
        var showSparkles = false
        var tear = 0f

        // Subtle always-alive ear micro-twitches and occasional blink.
        earL += 2.2f * sin(t * 1.1f + earPhase)
        earR += 2.2f * sin(t * 1.25f + 1.7f + earPhase)
        val blinkCycle = (t % 4.4f)
        if (blinkCycle > 4.12f) {
            val p = sin(((blinkCycle - 4.12f) / 0.28f).coerceIn(0f, 1f) * Math.PI.toFloat())
            eyeOpen = (1f - 0.92f * p).coerceIn(0.08f, 1f)
        }

        when (pose) {
            ReetPose.IDLE_BREATHING, ReetPose.IDLE_BLINK -> Unit
            ReetPose.IDLE_TAIL_WAG -> {
                tailWag = sin(t * 5.4f)
                tailCurl = 0.66f
                bodyTilt = 1.4f * sin(t * 5.4f)
                earL += 4f * sin(t * 5.4f)
                earR -= 4f * sin(t * 5.4f + 0.5f)
            }
            ReetPose.IDLE_SWAY -> {
                bodyTilt = 3.6f * sin(t * 2.0f)
                bodyX = 0.015f * sin(t * 2.0f)
                headTilt = 2.6f * sin(t * 2.0f + 0.4f)
                tailWag = -0.7f * sin(t * 2.0f)
            }
            ReetPose.IDLE_LOOK_AROUND -> {
                headTilt = 5.2f * sin(t * 1.6f)
                pupilX = 0.7f * sin(t * 1.6f + 0.3f)
                pupilY = -0.15f * abs(sin(t * 1.6f))
                earL += 5f * maxOf(0f, sin(t * 1.6f))
                earR -= 5f * maxOf(0f, -sin(t * 1.6f))
                tailWag = 0.45f * sin(t * 1.8f + 1f)
            }
            ReetPose.HAPPY_JUMP -> {
                hop = abs(sin(t * 5.4f))
                stretchY = 1f + 0.045f * hop - 0.028f * (1f - hop)
                stretchX = 1f - 0.02f * hop + 0.02f * (1f - hop)
                bodyTilt = 3.0f * sin(t * 5.4f)
                headTilt = 2.5f * sin(t * 5.4f + 0.5f)
                eyeMode = CatEyeMode.HAPPY
                rightPaw = -48f * hop
                leftPaw = 38f * hop
                leftLift = 0.35f * hop
                rightLift = 0.35f * hop
                tailWag = sin(t * 8.5f)
                tailCurl = 0.72f
                mouthOpen = 0.35f + 0.25f * hop
                smile = 0.95f
                blush = 0.35f
                aura = 0.35f
                showHearts = true
                showSparkles = true
            }
            ReetPose.WINK_WAVE -> {
                eyeMode = CatEyeMode.OPEN
                wink = 1f
                headTilt = -5f + 1.8f * sin(t * 3.8f)
                bodyTilt = 1.5f * sin(t * 3.8f)
                hop = 0.12f * abs(sin(t * 3.8f))
                rightPaw = -112f + 16f * sin(t * 9.0f)
                rightLift = 0.2f
                leftPaw = 6f
                tailWag = sin(t * 6.5f)
                tailCurl = 0.7f
                smile = 0.9f
                mouthOpen = 0.12f
                blush = 0.32f
                aura = 0.22f
                showSparkles = true
            }
            ReetPose.LISTENING -> {
                earL = -7f + 2.5f * sin(t * 4.2f)
                earR = 7f + 2.5f * sin(t * 4.2f + 0.8f)
                headTilt = -6.5f + 1.8f * sin(t * 3.0f)
                headY = 0.006f * energy
                pupilX = 0.25f * sin(t * 1.2f)
                pupilY = -0.2f
                bodyTilt = -1.2f
                tailWag = 0.55f * sin(t * 2.6f)
                tailCurl = 0.66f
                mouthOpen = 0f
                smile = 0.55f
                blush = 0.12f + 0.18f * energy
                aura = (0.42f + 0.42f * energy + 0.14f * (0.5f + 0.5f * sin(t * 4.5f))).coerceIn(0f, 1f)
            }
            ReetPose.TALKING -> {
                val talkWave = 0.5f + 0.5f * sin(t * 10.5f)
                val cadence = abs(sin(t * 8.6f))
                mouthOpen = ((0.25f + 0.75f * talkWave) * (0.45f + 0.55f * energy)).coerceIn(0f, 1f)
                hop = 0.10f * cadence * (0.4f + 0.6f * energy)
                stretchY *= 1f + 0.03f * energy
                headTilt = 3.2f * sin(t * 6.2f) * (0.35f + 0.65f * energy)
                headY = -0.008f * energy * cadence
                earL = -5f + 2.5f * sin(t * 5.2f)
                earR = 5f + 2.5f * sin(t * 5.2f + 0.7f)
                leftPaw = 24f * (0.5f + 0.5f * sin(t * 5.0f)) * (0.4f + 0.6f * energy)
                rightPaw = -24f * (0.5f + 0.5f * sin(t * 5.0f + 1.2f)) * (0.4f + 0.6f * energy)
                smile = 0.85f
                blush = (0.28f + 0.22f * energy).coerceIn(0f, 1f)
                tailWag = sin(t * 6.8f)
                tailCurl = 0.64f
                aura = (0.28f + 0.42f * energy).coerceIn(0f, 1f)
            }
            ReetPose.SLEEPING -> {
                eyeMode = CatEyeMode.SLEEPY
                stretchX = 1f + 0.022f * sin(t * 1.15f)
                stretchY = 1.025f + 0.03f * sin(t * 1.15f)
                bodyY = 0.008f + 0.006f * sin(t * 1.15f)
                bodyTilt = 1.8f
                headTilt = 6.5f + 1f * sin(t * 1.15f)
                headY = 0.02f
                earFlatten = 0.22f
                earL = 6f
                earR = -6f
                tailWag = 0.25f * sin(t * 1.2f)
                tailCurl = 0.82f
                smile = 0.45f
                blush = 0.18f
                showZzz = true
            }
            ReetPose.SHY -> {
                eyeOpen = 0.68f + 0.05f * sin(t * 2.2f)
                headTilt = -7f + 1.8f * sin(t * 2.4f)
                bodyTilt = -2f
                earFlatten = 0.4f
                earL = 7f + 3f * sin(t * 2.4f)
                earR = -7f + 3f * sin(t * 2.4f + 0.6f)
                stretchX = 0.985f
                leftPaw = 16f
                rightPaw = -16f
                blush = 0.85f
                smile = 0.5f
                mouthOpen = 0f
                tailWag = 0.3f * sin(t * 2.2f)
                tailCurl = 0.5f
                showSparkles = true
            }
            ReetPose.SAD -> {
                eyeMode = CatEyeMode.SAD
                headTilt = -4.5f + 0.8f * sin(t * 1.3f)
                headY = 0.015f
                earFlatten = 0.72f
                earL = 10f + 2f * sin(t * 1.4f)
                earR = -10f + 2f * sin(t * 1.4f + 0.5f)
                bodyY = 0.015f
                stretchY = 0.975f
                smile = 0.08f
                mouthOpen = 0f
                tear = (0.65f + 0.35f * sin(t * 3.2f)).coerceIn(0f, 1f)
                tailWag = 0.2f * sin(t * 1.1f)
                tailCurl = 0.16f
                pupilY = 0.35f
                pupilX = 0.1f * sin(t * 1.3f)
            }
            ReetPose.LOVE_EYES -> {
                eyeMode = CatEyeMode.LOVE
                blush = 0.72f
                headTilt = 3.0f * sin(t * 2.4f)
                bodyTilt = 1.6f * sin(t * 2.4f)
                hop = 0.32f * abs(sin(t * 3.4f))
                stretchX = 1.02f
                stretchY = 1.02f
                earL = -5f
                earR = 5f
                tailWag = sin(t * 6.2f)
                tailCurl = 0.72f
                smile = 0.95f
                mouthOpen = 0.14f
                showHearts = true
                showSparkles = true
                aura = 0.3f
            }
        }

        // Orb-state overrides for states that can reuse an idle pose.
        when (orbState) {
            OrbState.THINKING, OrbState.ANALYZING_SCREEN -> {
                eyeMode = CatEyeMode.OPEN
                eyeOpen = 0.9f
                headTilt = 7f * sin(t * 0.95f) + 3.5f
                pupilX = 0.45f * sin(t * 1.9f)
                pupilY = -0.55f
                earL = -6f + 4f * sin(t * 2.3f)
                earR = 4f * sin(t * 2.3f + 1f)
                mouthOpen = 0f
                smile = 0.35f
                aura = 0.2f
                tailWag = 0.5f * sin(t * 1.8f)
                tailCurl = 0.5f
                showHearts = false
                showZzz = false
            }
            OrbState.SPEAKING -> {
                if (pose == ReetPose.IDLE_BREATHING || pose == ReetPose.IDLE_BLINK ||
                    pose == ReetPose.IDLE_SWAY || pose == ReetPose.IDLE_TAIL_WAG ||
                    pose == ReetPose.IDLE_LOOK_AROUND
                ) {
                    val talkWave = 0.5f + 0.5f * sin(t * 10.5f)
                    mouthOpen = ((0.22f + 0.6f * talkWave) * (0.4f + 0.6f * energy)).coerceIn(0f, 1f)
                    aura = (0.3f + 0.4f * energy).coerceIn(0f, 1f)
                }
            }
            else -> Unit
        }

        // Touch / drag interaction overlays: squish, look toward finger, ear flatten, paw brace.
        val ix = interaction.dragX.coerceIn(-1f, 1f)
        val iy = interaction.dragY.coerceIn(-1f, 1f)
        if (interaction.pressed) {
            squish += 0.32f
            earFlatten += 0.42f
            eyeOpen = (eyeOpen * 1.0f).coerceIn(0.25f, 1f)
            leftLift += 0.18f
            rightLift += 0.18f
        }
        tapPulseBoost(interaction.tapPulse).let { pulse ->
            squish += 0.22f * pulse
            hop += 0.18f * pulse
            earL += 6f * pulse
            earR -= 6f * pulse
        }
        if (abs(ix) > 0.001f || abs(iy) > 0.001f) {
            headTilt += ix * 15f
            headX += ix * 0.035f
            headY += iy * 0.025f
            bodyTilt += ix * 4.5f
            pupilX = (pupilX + ix * 0.45f).coerceIn(-1f, 1f)
            pupilY = (pupilY + iy * 0.3f).coerceIn(-1f, 1f)
            tailWag = (tailWag - ix * 0.5f).coerceIn(-1f, 1f)
        }

        val finalEyeOpen = if (eyeMode == CatEyeMode.OPEN) eyeOpen.coerceIn(0.04f, 1f) else eyeOpen.coerceIn(0f, 1f)
        val stretchXFinal = (stretchX * (1f + 0.10f * squish)).coerceIn(0.84f, 1.22f)
        val stretchYFinal = (stretchY * (1f - 0.12f * squish).coerceAtLeast(0.72f)).coerceIn(0.72f, 1.2f)
        val tailCurlFinal = (tailCurl - 0.22f * squish + 0.1f * aura).coerceIn(0.05f, 0.95f)
        return CatFrame(
            eyeMode = eyeMode,
            eyeOpen = finalEyeOpen,
            wink = wink,
            pupilX = pupilX.coerceIn(-1f, 1f),
            pupilY = pupilY.coerceIn(-1f, 1f),
            headTiltDeg = (headTilt + 2f * ix).coerceIn(-26f, 26f),
            headOffsetX = (headX + 0.015f * ix).coerceIn(-0.06f, 0.06f),
            headOffsetY = (headY + 0.02f * squish).coerceIn(-0.04f, 0.06f),
            earLeftDeg = earL.coerceIn(-25f, 25f),
            earRightDeg = earR.coerceIn(-25f, 25f),
            earFlatten = earFlatten.coerceIn(0f, 1f),
            bodyTiltDeg = (bodyTilt + 2.5f * ix).coerceIn(-15f, 15f),
            bodyStretchX = stretchXFinal,
            bodyStretchY = stretchYFinal,
            bodyOffsetX = (bodyX + 0.025f * ix).coerceIn(-0.06f, 0.06f),
            bodyOffsetY = (bodyY - 0.01f * squish).coerceIn(-0.04f, 0.06f),
            hop = hop.coerceIn(0f, 1f),
            tailWag = tailWag.coerceIn(-1f, 1f),
            tailCurl = tailCurlFinal,
            leftPawAngleDeg = (leftPaw + 10f * squish).coerceIn(-15f, 70f),
            rightPawAngleDeg = (rightPaw - 10f * squish).coerceIn(-140f, 15f),
            leftPawLift = leftLift.coerceIn(0f, 1f),
            rightPawLift = rightLift.coerceIn(0f, 1f),
            mouthOpen = mouthOpen.coerceIn(0f, 1f),
            smile = smile.coerceIn(0f, 1f),
            blush = blush.coerceIn(0f, 1f),
            squish = squish.coerceIn(0f, 1f),
            aura = aura.coerceIn(0f, 1f),
            showHearts = showHearts,
            showZzz = showZzz,
            showSparkles = showSparkles,
            tear = tear.coerceIn(0f, 1f),
        )
    }

    private fun tapPulseBoost(value: Float): Float = value.coerceIn(0f, 1f)
}

/**
 * Frame-rate independent smoother that blends pose transitions so eyes/ears/body
 * never snap between idle, listening, talking and action poses.
 */
class CatAnimator {
    var frame: CatFrame = CatMotionEngine.frame(ReetPose.IDLE_BREATHING, OrbState.IDLE, 0f)
        private set
    private var started = false

    fun advance(
        dtSeconds: Float,
        pose: ReetPose,
        orbState: OrbState,
        timeSeconds: Float,
        rms: Float,
        idleStep: Int = 0,
        interaction: CatInteraction = CatInteraction(),
    ): CatFrame {
        val target = CatMotionEngine.frame(pose, orbState, timeSeconds, rms, idleStep, interaction)
        frame = if (!started) {
            started = true
            target
        } else {
            val alpha = (1f - exp(-dtSeconds.coerceIn(0f, 0.1f) * 16f)).coerceIn(0.04f, 1f)
            CatFrame.blend(frame, target, alpha)
        }
        return frame
    }

    fun snap(
        pose: ReetPose,
        orbState: OrbState,
        timeSeconds: Float = 0f,
        rms: Float = 0f,
        idleStep: Int = 0,
        interaction: CatInteraction = CatInteraction(),
    ): CatFrame {
        frame = CatMotionEngine.frame(pose, orbState, timeSeconds, rms, idleStep, interaction)
        started = true
        return frame
    }

    fun reset() {
        started = false
    }
}

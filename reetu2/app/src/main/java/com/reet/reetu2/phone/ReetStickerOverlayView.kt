package com.reet.reetu2.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import androidx.core.content.ContextCompat
import com.reet.reetu2.R
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ReetAnimSpeed
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetPose
import com.reet.reetu2.ui.hud.ReetStickerAnchors
import com.reet.reetu2.ui.hud.ReetThoughtBubbleEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Floating full-body Kitten Reet sticker overlay rendered at 60fps on Canvas.
 *
 * Uses the full-body transparent `R.drawable.reet` PNG without circular clipping,
 * preserving the face and pink polka-dot bow across every pose while animating
 * breathing, blinking, tail wag, sway, listening head-tilt, audio-reactive talking
 * bobbing, happy jump, wink wave, shy blush, sleeping Zzz, sad shimmer and love eyes
 * strictly anchored to [ReetStickerAnchors].
 */
class ReetStickerOverlayView(context: Context) : View(context), Choreographer.FrameCallback {

    private var state: OrbState = OrbState.IDLE
    private var currentSettings: AppSettings = AppSettings()
    private var animSpeed: ReetAnimSpeed = currentSettings.animationSpeed
    private var idleAnimationEnabled: Boolean = currentSettings.idleAnimationEnabled
    private var enabledIdleAnimations: Set<String> = currentSettings.enabledIdleAnimations

    private var animationsEnabled = true
    private var screenVisionActive = false
    private var animating = false
    private var lastFrameNanos = 0L
    private var clock = 0f
    private var idleStep = 0
    private var idleElapsedMs = 0L
    private var smoothedAudioLevel = 0f

    private var poseOverride: ReetPose? = null
    private var poseOverrideUntilElapsedMs = 0L
    private var poseOverrideStartClock = 0f

    private val density = resources.displayMetrics.density
    private val stickerBitmap: Bitmap? = getOrLoadStickerBitmap(context)

    private var viewW = 0f
    private var viewH = 0f
    private var minDim = 0f
    private val stickerDestRect = RectF()
    private val tmpRect = RectF()
    private val heartPath = Path()
    private val lashPath = Path()
    private val motionPath = Path()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    // Warm cream fur mask matching the kitten's eye surround for smooth blink/wink/sleep/love overlays.
    private val eyeMaskOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(175, 255, 245, 234)
    }
    private val eyeMaskInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(255, 246, 236)
    }
    private val lashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.rgb(45, 25, 20)
    }
    private val blushPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(255, 118, 162)
    }
    private val blushStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(175, 233, 30, 99)
    }
    private val heartFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(233, 30, 99)
    }
    private val heartInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(255, 130, 178)
    }
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(255, 255, 255)
    }
    private val motionAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.rgb(242, 110, 158)
    }
    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(215, 255, 255, 255)
    }
    private val tearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(210, 148, 214, 255)
    }
    private val zzzStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val zzzFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(216, 75, 138)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val listeningAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(233, 30, 99)
    }
    private val visionDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(233, 30, 99)
    }
    private val visionRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1.2f, 1.3f * density)
        color = Color.argb(185, 255, 255, 255)
    }

    init {
        contentDescription = "Reet companion ready. Tap to talk."
        setWillNotDraw(false)
        applySettings(currentSettings)
    }

    fun setOrbState(state: OrbState) {
        if (this.state == state) return
        this.state = state
        if (state != OrbState.IDLE) {
            poseOverride = null
        }
        contentDescription = when (state) {
            OrbState.IDLE -> "Reet companion ready. Tap to talk."
            OrbState.LISTENING -> "Reet listening"
            OrbState.THINKING -> "Reet thinking"
            OrbState.ANALYZING_SCREEN -> "Reet analyzing screen"
            OrbState.ACTING -> "Reet acting"
            OrbState.SPEAKING -> "Reet speaking"
            OrbState.SUCCESS -> "Reet task succeeded"
            OrbState.ERROR -> "Reet attention needed"
        }
        invalidate()
    }

    fun applySettings(settings: AppSettings) {
        currentSettings = settings
        animSpeed = settings.animationSpeed
        idleAnimationEnabled = settings.idleAnimationEnabled
        enabledIdleAnimations = settings.enabledIdleAnimations
        alpha = settings.characterOpacity.coerceIn(0.30f, 1.0f)
        if (!idleAnimationEnabled && state == OrbState.IDLE && activePoseOverride() == null) {
            idleElapsedMs = 0L
        }
        syncAnimator()
        invalidate()
    }

    fun setPoseOverride(pose: ReetPose?, durationMs: Long = 1_400L) {
        if (pose == null) {
            poseOverride = null
            poseOverrideUntilElapsedMs = 0L
        } else {
            poseOverride = pose
            poseOverrideUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs.coerceAtLeast(100L)
            poseOverrideStartClock = clock
        }
        syncAnimator()
        invalidate()
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        if (animationsEnabled == enabled) return
        animationsEnabled = enabled
        syncAnimator()
    }

    fun stopAnimations() {
        val wasAnimating = animating
        animating = false
        lastFrameNanos = 0L
        Choreographer.getInstance().removeFrameCallback(this)
        if (wasAnimating) {
            smoothedAudioLevel = 0f
            invalidate()
        }
    }

    fun refreshAnimationGate() = syncAnimator()

    fun setScreenVisionActive(active: Boolean) {
        if (screenVisionActive == active) return
        screenVisionActive = active
        invalidate()
    }

    fun currentPose(): ReetPose = ReetThoughtBubbleEngine.poseFor(
        orbState = state,
        tapReactPose = activePoseOverride(),
        idleStep = idleStep,
        settings = currentSettings.copy(
            idleAnimationEnabled = idleAnimationEnabled,
            enabledIdleAnimations = enabledIdleAnimations,
        ),
    )

    private fun activePoseOverride(): ReetPose? {
        val override = poseOverride ?: return null
        if (SystemClock.elapsedRealtime() >= poseOverrideUntilElapsedMs) {
            poseOverride = null
            return null
        }
        return override
    }

    private fun systemAnimationScaleEnabled(): Boolean = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }.getOrDefault(true)

    private fun isAttachedAndVisible(): Boolean =
        isAttachedToWindow &&
            isShown &&
            visibility == VISIBLE &&
            windowVisibility == VISIBLE

    private fun canAnimate(): Boolean =
        animationsEnabled &&
            systemAnimationScaleEnabled() &&
            isAttachedAndVisible()

    private fun syncAnimator() {
        if (canAnimate()) {
            startAnimator()
        } else {
            stopAnimations()
        }
    }

    private fun startAnimator() {
        if (animating) return
        if (!canAnimate()) {
            stopAnimations()
            return
        }
        lastFrameNanos = 0L
        animating = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!animating) return
        if (!canAnimate()) {
            stopAnimations()
            return
        }
        if (lastFrameNanos != 0L) {
            val dt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            val speedFactor = 1f / animSpeed.durationMultiplier.coerceAtLeast(0.4f)
            clock += dt * speedFactor

            if (poseOverride != null && SystemClock.elapsedRealtime() >= poseOverrideUntilElapsedMs) {
                poseOverride = null
            }

            if (state == OrbState.IDLE && poseOverride == null && idleAnimationEnabled) {
                val intervalMs = (ReetThoughtBubbleEngine.IDLE_CHANGE_INTERVAL_MS * animSpeed.durationMultiplier)
                    .toLong()
                    .coerceAtLeast(1_500L)
                idleElapsedMs += (dt * 1_000f).toLong()
                if (idleElapsedMs >= intervalMs) {
                    idleElapsedMs %= intervalMs
                    idleStep++
                }
            } else {
                idleElapsedMs = 0L
            }

            val snap = OrbAudioBus.snapshot()
            val liveLevel = if (
                snap.ageMs <= 400L &&
                (state == OrbState.SPEAKING || state == OrbState.LISTENING)
            ) {
                snap.amplitude.coerceIn(0f, 1f)
            } else {
                0f
            }
            val smoothStep = (dt * 18f).coerceIn(0.15f, 1f)
            smoothedAudioLevel += (liveLevel - smoothedAudioLevel) * smoothStep
        }
        lastFrameNanos = frameTimeNanos
        invalidate()
        if (animating) {
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimator()
    }

    override fun onDetachedFromWindow() {
        stopAnimations()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimator()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncAnimator()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        viewW = w.toFloat()
        viewH = h.toFloat()
        minDim = min(viewW, viewH)
        updateStickerRect()
    }

    private fun updateStickerRect() {
        if (minDim <= 0f) return
        val pad = minDim * 0.08f
        val availW = (viewW - pad * 2f).coerceAtLeast(1f)
        val availH = (viewH - pad * 2f).coerceAtLeast(1f)
        val bmp = stickerBitmap
        val aspect = if (bmp != null && bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 1f
        val targetW: Float
        val targetH: Float
        if (availW / availH > aspect) {
            targetH = availH
            targetW = targetH * aspect
        } else {
            targetW = availW
            targetH = targetW / aspect
        }
        val left = (viewW - targetW) * 0.5f
        val top = (viewH - targetH) * 0.54f
        stickerDestRect.set(left, top, left + targetW, top + targetH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = stickerBitmap ?: return
        if (minDim <= 0f || stickerDestRect.width() <= 1f) return

        val pose = currentPose()
        val t = if (animating) clock else 0f
        val audio = if (animating) smoothedAudioLevel else 0f

        var tx = 0f
        var ty = 0f
        var rotDeg = 0f
        var scaleX = 1f
        var scaleY = 1f

        if (animating) {
            val breath = sin(t * 2.2f)
            scaleY = 1f + 0.016f * breath
            scaleX = 1f - 0.007f * breath
            ty = -0.006f * minDim * breath

            when (pose) {
                ReetPose.IDLE_BREATHING, ReetPose.IDLE_BLINK -> Unit
                ReetPose.IDLE_TAIL_WAG -> {
                    rotDeg = 1.8f * sin(t * 5.2f)
                    tx = 0.008f * minDim * sin(t * 5.2f)
                }
                ReetPose.IDLE_SWAY -> {
                    rotDeg = 3.6f * sin(t * 2.0f)
                    tx = 0.015f * minDim * sin(t * 2.0f)
                }
                ReetPose.IDLE_LOOK_AROUND -> {
                    rotDeg = 2.8f * sin(t * 1.6f)
                }
                ReetPose.HAPPY_JUMP -> {
                    val phase = (t - poseOverrideStartClock).coerceAtLeast(0f)
                    val hop = abs(sin(phase * 5.5f))
                    ty = -0.068f * minDim * hop
                    scaleY = 1f + 0.045f * hop - 0.025f * (1f - hop)
                    scaleX = 1f / sqrt(scaleY.coerceAtLeast(0.85f))
                    rotDeg = 2.5f * sin(phase * 5.5f)
                }
                ReetPose.WINK_WAVE -> {
                    val phase = (t - poseOverrideStartClock).coerceAtLeast(0f)
                    ty = -0.020f * minDim * abs(sin(phase * 3.8f))
                    rotDeg = -2.4f + 2.0f * sin(phase * 4.5f)
                }
                ReetPose.LISTENING -> {
                    rotDeg = -4.2f + 1.4f * sin(t * 3.0f)
                    val listenPulse = 1f + 0.045f * audio
                    scaleX *= listenPulse
                    scaleY *= listenPulse
                }
                ReetPose.TALKING -> {
                    val speechEnergy = max(audio, 0.22f * abs(sin(t * 7.5f)))
                    ty = -0.032f * minDim * speechEnergy
                    scaleY = 1f + 0.035f * speechEnergy
                    scaleX = 1f - 0.012f * speechEnergy
                    rotDeg = 1.9f * sin(t * 6.5f) * (0.35f + 0.65f * speechEnergy)
                }
                ReetPose.SLEEPING -> {
                    val slowBreath = sin(t * 1.15f)
                    scaleY = 1f + 0.022f * slowBreath
                    scaleX = 1f - 0.010f * slowBreath
                    rotDeg = 2.6f
                    ty = 0.008f * minDim
                }
                ReetPose.SHY -> {
                    rotDeg = -3.4f + 1.2f * sin(t * 2.4f)
                    tx = -0.010f * minDim * sin(t * 2.4f)
                }
                ReetPose.SAD -> {
                    ty = 0.016f * minDim
                    rotDeg = -2.4f + 0.8f * sin(t * 1.4f)
                    scaleY = 0.985f
                    scaleX = 1.01f
                }
                ReetPose.LOVE_EYES -> {
                    val bounce = abs(sin(t * 3.8f))
                    ty = -0.024f * minDim * bounce
                    scaleY = 1f + 0.026f * bounce
                    rotDeg = 2.0f * sin(t * 3.2f)
                }
            }
        }

        val dstW = stickerDestRect.width()
        val dstH = stickerDestRect.height()
        val lx = stickerDestRect.left + ReetStickerAnchors.LEFT_EYE_CX * dstW
        val ly = stickerDestRect.top + ReetStickerAnchors.LEFT_EYE_CY * dstH
        val lw = ReetStickerAnchors.LEFT_EYE_W * dstW
        val lh = ReetStickerAnchors.LEFT_EYE_H * dstH

        val rx = stickerDestRect.left + ReetStickerAnchors.RIGHT_EYE_CX * dstW
        val ry = stickerDestRect.top + ReetStickerAnchors.RIGHT_EYE_CY * dstH
        val rw = ReetStickerAnchors.RIGHT_EYE_W * dstW
        val rh = ReetStickerAnchors.RIGHT_EYE_H * dstH

        val headTiltDeg = Math.toDegrees(atan2((ry - ly).toDouble(), (rx - lx).toDouble())).toFloat()

        val lCheekX = stickerDestRect.left + ReetStickerAnchors.LEFT_CHEEK_CX * dstW
        val lCheekY = stickerDestRect.top + ReetStickerAnchors.LEFT_CHEEK_CY * dstH
        val rCheekX = stickerDestRect.left + ReetStickerAnchors.RIGHT_CHEEK_CX * dstW
        val rCheekY = stickerDestRect.top + ReetStickerAnchors.RIGHT_CHEEK_CY * dstH

        val wavePawX = stickerDestRect.left + ReetStickerAnchors.WAVE_PAW_CX * dstW
        val wavePawY = stickerDestRect.top + ReetStickerAnchors.WAVE_PAW_CY * dstH

        val tailX = stickerDestRect.left + ReetStickerAnchors.TAIL_CX * dstW
        val tailY = stickerDestRect.top + ReetStickerAnchors.TAIL_CY * dstH

        if (pose == ReetPose.LISTENING && animating) {
            val auraR = minDim * (0.43f + 0.03f * sin(t * 4.5f) + 0.04f * audio)
            listeningAuraPaint.strokeWidth = max(1.4f, 1.6f * density)
            listeningAuraPaint.alpha = (55 + (95 * audio).toInt()).coerceIn(40, 150)
            canvas.drawCircle(viewW * 0.5f, viewH * 0.5f, auraR, listeningAuraPaint)
        }

        val pivotX = stickerDestRect.centerX()
        val pivotY = stickerDestRect.bottom - dstH * 0.08f

        canvas.save()
        canvas.translate(tx, ty)
        canvas.rotate(rotDeg, pivotX, pivotY)
        canvas.scale(scaleX, scaleY, pivotX, pivotY)

        // Draw original full-body sticker untouched inside padded bounds (no circular clipping).
        canvas.drawBitmap(bmp, null, stickerDestRect, bitmapPaint)

        // Draw pose-specific, face-anchored vector overlays keeping face contours & pink bow identical.
        when (pose) {
            ReetPose.IDLE_BLINK -> {
                val cycle = (t % 3.2f)
                if (animating && cycle < 0.24f) {
                    val blinkProgress = sin((cycle / 0.24f) * PI).toFloat()
                    if (blinkProgress > 0.35f) {
                        drawClosedEye(canvas, lx, ly, lw, lh, headTiltDeg, happy = false)
                        drawClosedEye(canvas, rx, ry, rw, rh, headTiltDeg, happy = false)
                    }
                }
            }
            ReetPose.WINK_WAVE -> {
                drawClosedEye(canvas, rx, ry, rw, rh, headTiltDeg, happy = true)
                drawEyeSparkle(canvas, lx - lw * 0.14f, ly - lh * 0.16f, lw * 0.16f, t)
                drawWavePawEffect(canvas, wavePawX, wavePawY, dstW * 0.09f, t)
            }
            ReetPose.HAPPY_JUMP -> {
                drawClosedEye(canvas, lx, ly, lw, lh, headTiltDeg, happy = true)
                drawClosedEye(canvas, rx, ry, rw, rh, headTiltDeg, happy = true)
                drawCheekBlush(canvas, lCheekX, lCheekY, dstW * 0.055f, dstH * 0.032f, headTiltDeg, 0.42f, shyLines = false)
                drawCheekBlush(canvas, rCheekX, rCheekY, dstW * 0.055f, dstH * 0.032f, headTiltDeg, 0.42f, shyLines = false)
            }
            ReetPose.SHY -> {
                drawClosedEye(canvas, lx, ly, lw, lh, headTiltDeg, happy = false)
                drawClosedEye(canvas, rx, ry, rw, rh, headTiltDeg, happy = false)
                drawCheekBlush(canvas, lCheekX, lCheekY, dstW * 0.068f, dstH * 0.038f, headTiltDeg, 0.65f, shyLines = true)
                drawCheekBlush(canvas, rCheekX, rCheekY, dstW * 0.068f, dstH * 0.038f, headTiltDeg, 0.65f, shyLines = true)
            }
            ReetPose.SLEEPING -> {
                drawClosedEye(canvas, lx, ly, lw, lh, headTiltDeg, happy = false)
                drawClosedEye(canvas, rx, ry, rw, rh, headTiltDeg, happy = false)
            }
            ReetPose.SAD -> {
                drawSadDetails(canvas, lx, ly, lw, lh, rx, ry, rw, rh, headTiltDeg, t)
            }
            ReetPose.LOVE_EYES -> {
                val pulse = 1f + 0.12f * sin(t * 6.5f)
                drawLoveEye(canvas, lx, ly, lw, lh, headTiltDeg, pulse)
                drawLoveEye(canvas, rx, ry, rw, rh, headTiltDeg, pulse)
                drawCheekBlush(canvas, lCheekX, lCheekY, dstW * 0.058f, dstH * 0.034f, headTiltDeg, 0.46f, shyLines = false)
                drawCheekBlush(canvas, rCheekX, rCheekY, dstW * 0.058f, dstH * 0.034f, headTiltDeg, 0.46f, shyLines = false)
            }
            ReetPose.IDLE_LOOK_AROUND -> {
                val shift = sin(t * 1.9f) * lw * 0.14f
                drawLookGlint(canvas, lx + shift, ly - lh * 0.12f, lw * 0.11f)
                drawLookGlint(canvas, rx + shift, ry - rh * 0.12f, rw * 0.11f)
            }
            ReetPose.IDLE_TAIL_WAG -> {
                drawTailWagEffect(canvas, tailX, tailY, dstW * 0.075f, t)
            }
            ReetPose.TALKING -> {
                val blushIntensity = (0.28f + 0.22f * audio).coerceIn(0.25f, 0.55f)
                drawCheekBlush(canvas, lCheekX, lCheekY, dstW * 0.052f, dstH * 0.030f, headTiltDeg, blushIntensity, shyLines = false)
                drawCheekBlush(canvas, rCheekX, rCheekY, dstW * 0.052f, dstH * 0.030f, headTiltDeg, blushIntensity, shyLines = false)
                drawTailWagEffect(canvas, tailX, tailY, dstW * 0.06f, t * 1.2f)
            }
            ReetPose.LISTENING -> {
                drawEyeSparkle(canvas, lx - lw * 0.13f, ly - lh * 0.15f, lw * 0.12f, t)
                drawEyeSparkle(canvas, rx - rw * 0.13f, ry - rh * 0.15f, rw * 0.12f, t + 0.5f)
            }
            ReetPose.IDLE_BREATHING, ReetPose.IDLE_SWAY -> Unit
        }

        canvas.restore()

        // Floating external particles rendered cleanly inside padded view bounds.
        if (pose == ReetPose.SLEEPING) {
            drawFloatingZzz(canvas, stickerDestRect, t)
        } else if (pose == ReetPose.LOVE_EYES || pose == ReetPose.HAPPY_JUMP) {
            drawFloatingHearts(canvas, stickerDestRect, t)
        }

        if (screenVisionActive) {
            drawScreenVisionDot(canvas, t)
        }
    }

    private fun drawEyeMask(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        tiltDeg: Float,
    ) {
        canvas.save()
        canvas.rotate(tiltDeg, cx, cy)
        tmpRect.set(cx - w * 0.49f, cy - h * 0.50f, cx + w * 0.49f, cy + h * 0.50f)
        canvas.drawOval(tmpRect, eyeMaskOuterPaint)
        tmpRect.set(cx - w * 0.43f, cy - h * 0.44f, cx + w * 0.43f, cy + h * 0.44f)
        canvas.drawOval(tmpRect, eyeMaskInnerPaint)
        canvas.restore()
    }

    private fun drawClosedEye(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        tiltDeg: Float,
        happy: Boolean,
    ) {
        drawEyeMask(canvas, cx, cy, w, h, tiltDeg)
        canvas.save()
        canvas.rotate(tiltDeg, cx, cy)
        lashPaint.strokeWidth = max(1.6f, w * 0.14f)
        lashPath.reset()
        val halfW = w * 0.36f
        if (happy) {
            lashPath.moveTo(cx - halfW, cy + h * 0.12f)
            lashPath.quadTo(cx, cy - h * 0.34f, cx + halfW, cy + h * 0.12f)
        } else {
            lashPath.moveTo(cx - halfW, cy - h * 0.04f)
            lashPath.quadTo(cx, cy + h * 0.28f, cx + halfW, cy - h * 0.04f)
            lashPath.moveTo(cx + halfW * 0.85f, cy + h * 0.04f)
            lashPath.lineTo(cx + halfW * 1.15f, cy - h * 0.14f)
        }
        canvas.drawPath(lashPath, lashPaint)
        canvas.restore()
    }

    private fun drawLoveEye(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        tiltDeg: Float,
        pulse: Float,
    ) {
        drawEyeMask(canvas, cx, cy, w, h, tiltDeg)
        canvas.save()
        canvas.rotate(tiltDeg, cx, cy)
        val r = min(w, h) * 0.42f * pulse
        buildHeartPath(cx, cy + r * 0.10f, r)
        canvas.drawPath(heartPath, heartFillPaint)
        buildHeartPath(cx, cy + r * 0.10f, r * 0.62f)
        canvas.drawPath(heartPath, heartInnerPaint)
        canvas.drawCircle(cx - r * 0.32f, cy - r * 0.24f, max(1f, r * 0.18f), sparklePaint)
        canvas.restore()
    }

    private fun drawLookGlint(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        canvas.drawCircle(cx, cy, max(1.2f, radius), glintPaint)
    }

    private fun drawEyeSparkle(canvas: Canvas, cx: Float, cy: Float, radius: Float, t: Float) {
        val r = max(1.2f, radius * (0.85f + 0.25f * sin(t * 7f)))
        sparklePaint.alpha = 225
        canvas.drawCircle(cx, cy, r, sparklePaint)
        sparklePaint.alpha = 255
    }

    private fun drawCheekBlush(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        tiltDeg: Float,
        intensity: Float,
        shyLines: Boolean,
    ) {
        canvas.save()
        canvas.rotate(tiltDeg, cx, cy)
        blushPaint.alpha = (intensity * 255f).toInt().coerceIn(30, 220)
        tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(tmpRect, blushPaint)
        if (shyLines) {
            blushStrokePaint.strokeWidth = max(1f, rx * 0.16f)
            val dx = rx * 0.42f
            val dy = ry * 0.48f
            canvas.drawLine(cx - dx, cy + dy, cx - dx * 0.4f, cy - dy, blushStrokePaint)
            canvas.drawLine(cx, cy + dy, cx + dx * 0.6f, cy - dy, blushStrokePaint)
            canvas.drawLine(cx + dx, cy + dy, cx + dx * 1.4f, cy - dy, blushStrokePaint)
        }
        canvas.restore()
    }

    private fun drawWavePawEffect(canvas: Canvas, px: Float, py: Float, size: Float, t: Float) {
        val wave = sin(t * 9f)
        motionAccentPaint.strokeWidth = max(1.2f, size * 0.20f)
        motionAccentPaint.alpha = 200
        motionPath.reset()
        motionPath.moveTo(px + size * 0.45f, py - size * 0.35f + wave * size * 0.18f)
        motionPath.quadTo(
            px + size * 0.90f,
            py - size * 0.85f + wave * size * 0.15f,
            px + size * 1.15f,
            py - size * 0.25f + wave * size * 0.20f,
        )
        canvas.drawPath(motionPath, motionAccentPaint)
        drawStarSparkle(canvas, px + size * 0.65f, py - size * 1.05f, size * 0.32f, t)
    }

    private fun drawTailWagEffect(canvas: Canvas, tx: Float, ty: Float, size: Float, t: Float) {
        val wag = sin(t * 9.5f)
        motionAccentPaint.strokeWidth = max(1.2f, size * 0.22f)
        motionAccentPaint.alpha = 185
        motionPath.reset()
        motionPath.moveTo(tx + size * 0.35f, ty - size * 0.60f)
        motionPath.quadTo(
            tx + size * (0.95f + 0.25f * wag),
            ty - size * 0.10f,
            tx + size * (0.55f + 0.20f * wag),
            ty + size * 0.55f,
        )
        motionPath.moveTo(tx + size * 0.75f, ty - size * 0.45f)
        motionPath.quadTo(
            tx + size * (1.25f + 0.25f * wag),
            ty,
            tx + size * (0.90f + 0.20f * wag),
            ty + size * 0.45f,
        )
        canvas.drawPath(motionPath, motionAccentPaint)
    }

    private fun drawSadDetails(
        canvas: Canvas,
        lx: Float,
        ly: Float,
        lw: Float,
        lh: Float,
        rx: Float,
        ry: Float,
        rw: Float,
        rh: Float,
        tiltDeg: Float,
        t: Float,
    ) {
        canvas.save()
        canvas.rotate(tiltDeg, lx, ly)
        lashPaint.strokeWidth = max(1.2f, lw * 0.11f)
        lashPath.reset()
        lashPath.moveTo(lx - lw * 0.36f, ly - lh * 0.44f)
        lashPath.quadTo(lx, ly - lh * 0.66f, lx + lw * 0.32f, ly - lh * 0.54f)
        canvas.drawPath(lashPath, lashPaint)
        canvas.restore()

        canvas.save()
        canvas.rotate(tiltDeg, rx, ry)
        lashPaint.strokeWidth = max(1.2f, rw * 0.11f)
        lashPath.reset()
        lashPath.moveTo(rx - rw * 0.32f, ry - rh * 0.54f)
        lashPath.quadTo(rx, ry - rh * 0.66f, rx + rw * 0.36f, ry - rh * 0.44f)
        canvas.drawPath(lashPath, lashPaint)
        canvas.restore()

        val tearPulse = 0.85f + 0.2f * sin(t * 3.5f)
        canvas.drawCircle(lx - lw * 0.28f, ly + lh * 0.36f, max(1.5f, lw * 0.10f * tearPulse), tearPaint)
        canvas.drawCircle(rx + rw * 0.28f, ry + rh * 0.36f, max(1.5f, rw * 0.10f * tearPulse), tearPaint)
    }

    private fun drawFloatingHearts(canvas: Canvas, dst: RectF, t: Float) {
        val baseSize = minDim * 0.048f
        for (i in 0 until 3) {
            val phase = ((t * 0.55f + i * 0.33f) % 1f)
            val alpha = (sin(phase * PI) * 235.0).toInt().coerceIn(0, 235)
            val hx = dst.left + dst.width() * (0.20f + i * 0.30f) + sin(t * 2.5f + i) * minDim * 0.025f
            val hy = dst.top + dst.height() * 0.22f - phase * minDim * 0.16f
            heartFillPaint.alpha = alpha
            buildHeartPath(hx, hy, baseSize * (0.75f + 0.35f * sin(phase * PI).toFloat()))
            canvas.drawPath(heartPath, heartFillPaint)
        }
        heartFillPaint.alpha = 255
    }

    private fun drawFloatingZzz(canvas: Canvas, dst: RectF, t: Float) {
        val letters = arrayOf("z", "Z", "Z")
        for (i in 0 until 3) {
            val phase = ((t * 0.42f + i * 0.33f) % 1f)
            val alpha = (sin(phase * PI) * 240.0).toInt().coerceIn(0, 240)
            val zx = dst.right - dst.width() * 0.22f + i * minDim * 0.045f + sin(t * 2f + i) * minDim * 0.015f
            val zy = dst.top + dst.height() * 0.22f - phase * minDim * 0.16f
            val size = minDim * (0.095f + i * 0.02f)
            zzzStrokePaint.textSize = size
            zzzStrokePaint.strokeWidth = max(1.5f, size * 0.24f)
            zzzStrokePaint.alpha = alpha
            zzzFillPaint.textSize = size
            zzzFillPaint.alpha = alpha
            canvas.drawText(letters[i], zx, zy, zzzStrokePaint)
            canvas.drawText(letters[i], zx, zy, zzzFillPaint)
        }
    }

    private fun drawStarSparkle(canvas: Canvas, cx: Float, cy: Float, radius: Float, t: Float) {
        val scale = 0.8f + 0.3f * sin(t * 6f)
        val r = radius * scale
        sparklePaint.color = Color.rgb(255, 214, 102)
        sparklePaint.alpha = 230
        motionPath.reset()
        motionPath.moveTo(cx, cy - r)
        motionPath.lineTo(cx + r * 0.28f, cy - r * 0.28f)
        motionPath.lineTo(cx + r, cy)
        motionPath.lineTo(cx + r * 0.28f, cy + r * 0.28f)
        motionPath.lineTo(cx, cy + r)
        motionPath.lineTo(cx - r * 0.28f, cy + r * 0.28f)
        motionPath.lineTo(cx - r, cy)
        motionPath.lineTo(cx - r * 0.28f, cy - r * 0.28f)
        motionPath.close()
        canvas.drawPath(motionPath, sparklePaint)
        sparklePaint.color = Color.WHITE
        sparklePaint.alpha = 255
    }

    private fun drawScreenVisionDot(canvas: Canvas, t: Float) {
        val dotX = viewW * 0.84f
        val dotY = viewH * 0.16f
        val pulse = 0.72f + 0.28f * sin(t * 4.2f)
        visionDotPaint.color = Color.rgb(233, 30, 99)
        visionDotPaint.alpha = (230f * pulse).toInt().coerceIn(95, 255)
        visionRingPaint.alpha = (180f * pulse).toInt().coerceIn(60, 220)
        canvas.drawCircle(dotX, dotY, 4.4f * density, visionRingPaint)
        canvas.drawCircle(dotX, dotY, 2.8f * density, visionDotPaint)
    }

    private fun buildHeartPath(cx: Float, cy: Float, r: Float) {
        heartPath.reset()
        heartPath.moveTo(cx, cy + r * 0.85f)
        heartPath.cubicTo(
            cx - r * 1.25f,
            cy + r * 0.15f,
            cx - r * 0.95f,
            cy - r * 0.95f,
            cx,
            cy - r * 0.25f,
        )
        heartPath.cubicTo(
            cx + r * 0.95f,
            cy - r * 0.95f,
            cx + r * 1.25f,
            cy + r * 0.15f,
            cx,
            cy + r * 0.85f,
        )
        heartPath.close()
    }

    companion object {
        @Volatile
        private var cachedStickerBitmap: Bitmap? = null

        private fun getOrLoadStickerBitmap(context: Context): Bitmap? {
            cachedStickerBitmap?.takeIf { !it.isRecycled }?.let { return it }
            synchronized(this) {
                cachedStickerBitmap?.takeIf { !it.isRecycled }?.let { return it }
                val opts = BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = runCatching {
                    BitmapFactory.decodeResource(context.resources, R.drawable.reet, opts)
                }.getOrNull() ?: runCatching {
                    val drawable = ContextCompat.getDrawable(context, R.drawable.reet)
                        ?: return@runCatching null
                    val w = drawable.intrinsicWidth.coerceAtLeast(256)
                    val h = drawable.intrinsicHeight.coerceAtLeast(256)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                        val c = Canvas(bmp)
                        drawable.setBounds(0, 0, w, h)
                        drawable.draw(c)
                    }
                }.getOrNull()
                if (decoded != null) {
                    cachedStickerBitmap = decoded
                }
                return decoded
            }
        }
    }
}

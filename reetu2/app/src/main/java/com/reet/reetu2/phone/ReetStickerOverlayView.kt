package com.reet.reetu2.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import androidx.compose.ui.graphics.toArgb
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ReetAnimSpeed
import com.reet.reetu2.ui.hud.CatAnimator
import com.reet.reetu2.ui.hud.CatInteraction
import com.reet.reetu2.ui.hud.CatMotionEngine
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetPose
import com.reet.reetu2.ui.hud.ReetThoughtBubbleEngine
import com.reet.reetu2.ui.theme.ReetuColors
import kotlin.math.max
import kotlin.math.sin

/**
 * Floating articulated kitten overlay rendered at 60fps on Android Canvas.
 *
 * Replaces the old static sticker bitmap with the shared procedural cat model
 * ([CatMotionEngine] / [CatAnimator] + [CatCanvasRenderer]) so head, ears, eyes,
 * body, front paws and tail all animate independently, react to touch/drag, lip-sync
 * with the voice amplitude and pose-switch smoothly.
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

    private var touchPressed = false
    private var touchDragX = 0f
    private var touchDragY = 0f

    private var viewW = 0f
    private var viewH = 0f
    private val density = resources.displayMetrics.density
    private val animator = CatAnimator()
    private val catRenderer = CatCanvasRenderer()

    private val visionDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.rgb(233, 30, 99)
    }
    private val visionRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1.2f, 1.3f * density)
        color = android.graphics.Color.argb(185, 255, 255, 255)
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

    /** Feeds drag/press state from the floating window touch handler into the cat articulation. */
    fun setTouchInteraction(pressed: Boolean, dragX: Float = 0f, dragY: Float = 0f) {
        val nx = dragX.coerceIn(-1f, 1f)
        val ny = dragY.coerceIn(-1f, 1f)
        if (touchPressed == pressed && touchDragX == nx && touchDragY == ny) return
        touchPressed = pressed
        touchDragX = nx
        touchDragY = ny
        invalidate()
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        if (animationsEnabled == enabled) return
        animationsEnabled = enabled
        syncAnimator()
        invalidate()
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

    private fun interaction(): CatInteraction = CatInteraction(
        pressed = touchPressed,
        dragX = touchDragX,
        dragY = touchDragY,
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

            animator.advance(
                dtSeconds = dt,
                pose = currentPose(),
                orbState = state,
                timeSeconds = clock,
                rms = smoothedAudioLevel,
                idleStep = idleStep,
                interaction = interaction(),
            )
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
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (viewW <= 1f || viewH <= 1f) return

        val pose = currentPose()
        val frame = if (animating) {
            animator.frame
        } else {
            CatMotionEngine.frame(
                pose = pose,
                orbState = state,
                t = 0f,
                rms = 0f,
                idleStep = idleStep,
                interaction = interaction(),
            )
        }
        val auraColor = if (ReetuColors.isPinkTheme) {
            ReetuColors.accent.toArgb()
        } else {
            ReetuColors.energyGold.toArgb()
        }
        catRenderer.draw(
            canvas = canvas,
            viewW = viewW,
            viewH = viewH,
            frame = frame,
            t = clock,
            animating = animating,
            auraColor = auraColor,
            alpha = currentSettings.characterOpacity.coerceIn(0.30f, 1.0f),
        )

        if (screenVisionActive) {
            val t = if (animating) clock else 0f
            val dotX = viewW * 0.84f
            val dotY = viewH * 0.16f
            val pulse = 0.72f + 0.28f * sin(t * 4.2f)
            visionDotPaint.alpha = (230f * pulse).toInt().coerceIn(95, 255)
            visionRingPaint.alpha = (180f * pulse).toInt().coerceIn(60, 220)
            canvas.drawCircle(dotX, dotY, 4.4f * density, visionRingPaint)
            canvas.drawCircle(dotX, dotY, 2.8f * density, visionDotPaint)
        }
    }
}

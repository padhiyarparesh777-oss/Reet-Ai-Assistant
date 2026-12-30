package com.reet.reetu2.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.PowerManager
import android.view.Choreographer
import android.view.View
import android.widget.FrameLayout
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.ui.hud.CoreReactionModel
import com.reet.reetu2.ui.hud.CoreTextureView
import com.reet.reetu2.ui.hud.JarvisCoreGeometry
import com.reet.reetu2.ui.hud.JarvisCoreGeometryFactory
import com.reet.reetu2.ui.hud.JarvisCoreGlRenderer
import com.reet.reetu2.ui.hud.OrbState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Floating 3D Particle Neural Orbit overlay backed by real-time OpenGL ES 3.0 HDR bloom
 * ([CoreTextureView] + [JarvisCoreGlRenderer]) with an automatic 3D-projected Canvas
 * fallback for Power-Save mode or constrained GPUs.
 *
 * Mounted on a 100% transparent WindowManager surface with zero square card backing:
 * - 5,600+ connected RF particles, glowing plasma shards, multi-plane irregular orbital
 *   rings, Gaussian HDR bloom, and real-time voice-amplitude reaction.
 * - Smooth shader-interpolated morphing between active agent identities:
 *   - [AgentId.REET]: Neon Pink -> Magenta -> Soft Rose volumetric core
 *   - [AgentId.JARVIS]: Electric Cyan -> Emerald Green -> Luminous Mint volumetric core
 */
class ReetuOrbOverlayView(context: Context) : FrameLayout(context) {

    private var orbState: OrbState = OrbState.IDLE
    private var targetAgentId: AgentId = AgentId.REET
    private var animationsEnabled: Boolean = true
    private var screenVisionActive: Boolean = false
    private var glFailed: Boolean = false

    private val glView = CoreTextureView(context, JarvisCoreGlRenderer()).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        isClickable = false
        isFocusable = false
        onRenderFailure = {
            glFailed = true
            syncRendererMode()
        }
    }

    private val fallbackView = OrbitCanvasFallbackView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        isClickable = false
        isFocusable = false
        visibility = GONE
    }

    private val visionDotView = VisionIndicatorView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        isClickable = false
        isFocusable = false
    }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren = false
        clipToPadding = false
        addView(glView)
        addView(fallbackView)
        addView(visionDotView)
        syncRendererMode()
    }

    fun setOrbState(state: OrbState) {
        if (orbState == state) return
        val wasActing = orbState == OrbState.ACTING
        orbState = state
        syncRendererMode()
        if (state == OrbState.ACTING && !wasActing && !shouldUseFallback()) {
            glView.pulse()
        }
    }

    fun setAgentId(agentId: AgentId) {
        if (targetAgentId == agentId) return
        targetAgentId = agentId
        syncRendererMode()
        visionDotView.invalidate()
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        if (animationsEnabled == enabled) return
        animationsEnabled = enabled
        syncRendererMode()
    }

    fun setScreenVisionActive(active: Boolean) {
        if (screenVisionActive == active) return
        screenVisionActive = active
        visionDotView.invalidate()
    }

    fun refreshAnimationGate() {
        syncRendererMode()
    }

    fun stopAnimations() {
        glView.onPause()
        fallbackView.stopAnimations()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncRendererMode()
    }

    override fun onDetachedFromWindow() {
        glView.onPause()
        fallbackView.stopAnimations()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncRendererMode()
    }

    private fun shouldAnimate(): Boolean = animationsEnabled && !isPowerSaveActive()

    private fun shouldUseFallback(): Boolean = glFailed || isPowerSaveActive()

    private fun isPowerSaveActive(): Boolean = runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
    }.getOrDefault(false)

    private fun syncRendererMode() {
        val visible = isAttachedToWindow && visibility == VISIBLE && isShown
        val animate = shouldAnimate()
        val themeMix = if (targetAgentId == AgentId.JARVIS) 1f else 0f
        if (shouldUseFallback()) {
            glView.onPause()
            glView.visibility = GONE
            fallbackView.visibility = VISIBLE
            fallbackView.update(orbState, targetAgentId, animate)
        } else {
            fallbackView.stopAnimations()
            fallbackView.visibility = GONE
            glView.visibility = VISIBLE
            glView.update(orbState, 0f, animate, themeMix)
            if (visible) {
                glView.onResume()
            } else {
                glView.onPause()
            }
        }
    }

    private inner class VisionIndicatorView(context: Context) : View(context) {
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        init {
            setBackgroundColor(Color.TRANSPARENT)
        }

        override fun onDraw(canvas: Canvas) {
            if (!screenVisionActive) return
            val minDim = min(width.toFloat(), height.toFloat())
            if (minDim <= 0f) return
            val isJarvis = targetAgentId == AgentId.JARVIS
            dotPaint.color = if (isJarvis) {
                Color.argb(235, 16, 217, 138) // Emerald Green
            } else {
                Color.argb(235, 255, 79, 168) // Neon Pink
            }
            val r = max(3f, minDim * 0.030f)
            canvas.drawCircle(width * 0.5f + minDim * 0.34f, height * 0.5f - minDim * 0.34f, r, dotPaint)
        }
    }

    /**
     * Lightweight 3D-projected Canvas fallback used only under battery-saver mode
     * or if a device fails OpenGL ES 3.0 TextureView initialization.
     */
    private class OrbitCanvasFallbackView(context: Context) : View(context), Choreographer.FrameCallback {
        private var state: OrbState = OrbState.IDLE
        private var agentId: AgentId = AgentId.REET
        private var agentBlend: Float = 0f
        private var animate: Boolean = true
        private var lastFrameNanos: Long = 0L
        private var clockSec: Float = 4.2f
        private var yawDeg: Float = 18f
        private var frameScheduled: Boolean = false

        private val reaction = CoreReactionModel()
        private val geometry = JarvisCoreGeometryFactory.shared

        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val linkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val orbitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        private var cachedHaloRadius: Float = -1f
        private var cachedHaloBlendBucket: Int = -1
        private var cachedHaloShader: RadialGradient? = null
        private val outA = FloatArray(3)
        private val outB = FloatArray(3)

        init {
            setBackgroundColor(Color.TRANSPARENT)
            setWillNotDraw(false)
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }

        fun update(nextState: OrbState, nextAgent: AgentId, nextAnimate: Boolean) {
            state = nextState
            agentId = nextAgent
            animate = nextAnimate
            if (!animate) {
                agentBlend = if (nextAgent == AgentId.JARVIS) 1f else 0f
                cachedHaloBlendBucket = -1
                reaction.settleStatic(state)
                cancelFrameCallback()
                invalidate()
            } else if (isAttachedToWindow && visibility == VISIBLE) {
                ensureFrameCallback()
            }
        }

        fun stopAnimations() {
            cancelFrameCallback()
            lastFrameNanos = 0L
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (animate && visibility == VISIBLE) ensureFrameCallback()
        }

        override fun onDetachedFromWindow() {
            cancelFrameCallback()
            super.onDetachedFromWindow()
        }

        private fun ensureFrameCallback() {
            if (!frameScheduled) {
                frameScheduled = true
                Choreographer.getInstance().postFrameCallback(this)
            }
        }

        private fun cancelFrameCallback() {
            if (frameScheduled) {
                frameScheduled = false
                Choreographer.getInstance().removeFrameCallback(this)
            }
        }

        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (!isAttachedToWindow || visibility != VISIBLE || !animate) return
            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            }
            lastFrameNanos = frameTimeNanos

            val snapshot = OrbAudioBus.snapshot()
            val liveMic = when {
                state == OrbState.LISTENING &&
                    snapshot.source == OrbAudioBus.Source.LISTENING &&
                    snapshot.ageMs <= 400L -> snapshot.amplitude
                state == OrbState.SPEAKING &&
                    snapshot.source == OrbAudioBus.Source.SPEAKING &&
                    snapshot.ageMs <= 400L -> snapshot.amplitude
                else -> 0f
            }
            val frame = reaction.step(
                dtRaw = dt,
                state = state,
                micRms = liveMic,
                timeSec = clockSec,
            )
            clockSec += dt
            val rotMul = when (state) {
                OrbState.IDLE -> 34f
                OrbState.LISTENING -> 52f
                OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING -> 68f
                OrbState.SPEAKING -> 58f
                OrbState.SUCCESS -> 42f
                OrbState.ERROR -> 26f
            }
            yawDeg = (yawDeg + dt * frame.rotationSpeed * rotMul) % 360f
            val targetBlend = if (agentId == AgentId.JARVIS) 1f else 0f
            agentBlend += (targetBlend - agentBlend) * min(1f, dt * 6.5f)
            invalidate()
            ensureFrameCallback()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val minDim = min(w, h)
            if (minDim <= 0f) return

            val cx = w * 0.5f
            val cy = h * 0.5f
            val frame = if (animate) reaction.current() else reaction.settleStatic(state)
            val t = clockSec
            val b = agentBlend.coerceIn(0f, 1f)

            // Palette: REET (0 = Neon Pink / Magenta / Rose) <-> JARVIS (1 = Electric Cyan / Emerald / Mint)
            val primaryR = lerpInt(255, 0, b)
            val primaryG = lerpInt(59, 240, b)
            val primaryB = lerpInt(154, 255, b)

            val secondaryR = lerpInt(224, 0, b)
            val secondaryG = lerpInt(32, 255, b)
            val secondaryB = lerpInt(184, 136, b)

            val coreR = lerpInt(255, 224, b)
            val coreG = lerpInt(212, 255, b)
            val coreB = lerpInt(238, 244, b)

            val haloRadius = (minDim * 0.44f * (0.94f + 0.08f * frame.energy + 0.08f * frame.amplitude))
                .coerceIn(minDim * 0.28f, minDim * 0.50f)
            val blendBucket = (b * 24f).toInt()
            if (cachedHaloShader == null ||
                kotlin.math.abs(haloRadius - cachedHaloRadius) > 3f ||
                blendBucket != cachedHaloBlendBucket
            ) {
                cachedHaloRadius = haloRadius
                cachedHaloBlendBucket = blendBucket
                cachedHaloShader = RadialGradient(
                    cx,
                    cy,
                    haloRadius,
                    intArrayOf(
                        Color.argb(120, coreR, coreG, coreB),
                        Color.argb(72, primaryR, primaryG, primaryB),
                        Color.argb(26, secondaryR, secondaryG, secondaryB),
                        Color.TRANSPARENT,
                    ),
                    floatArrayOf(0f, 0.28f, 0.64f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            glowPaint.shader = cachedHaloShader
            glowPaint.alpha = (165 + (80f * frame.energy).toInt()).coerceIn(130, 245)
            canvas.drawCircle(cx, cy, haloRadius, glowPaint)

            val unit = minDim / 180f
            val scalePx = minDim * 0.285f
            val deg2Rad = (PI / 180.0).toFloat()
            val yaw = yawDeg * deg2Rad
            val pitch = (yawDeg * 0.55f + 22f) * deg2Rad
            val roll = (yawDeg * 0.31f + 12f) * deg2Rad
            val cy0 = cos(yaw); val sy0 = sin(yaw)
            val cp = cos(pitch); val sp = sin(pitch)
            val cr = cos(roll); val sr = sin(roll)

            val breathe = 1f + 0.045f * sin(t * 1.15f) + 0.14f * frame.bass + 0.08f * frame.amplitude
            val turb = 0.012f + 0.026f * frame.energy + 0.055f * frame.amplitude + 0.050f * frame.patternFactor

            fun project(x: Float, y: Float, z: Float, out: FloatArray) {
                val dx = x * breathe + turb * sin(y * 4.6f + t * 1.4f)
                val dy = y * breathe + turb * sin(z * 4.9f + t * 1.2f + 1.5f)
                val dz = z * breathe + turb * cos(x * 4.4f - t * 1.1f + 2.7f)
                val x1 = dx * cy0 + dz * sy0
                val z1 = -dx * sy0 + dz * cy0
                val y2 = dy * cp - z1 * sp
                val z2 = dy * sp + z1 * cp
                val x3 = x1 * cr - y2 * sr
                val y3 = x1 * sr + y2 * cr
                val factor = 4.25f / max(0.7f, 4.25f - z2)
                out[0] = cx + x3 * factor * scalePx
                out[1] = cy - y3 * factor * scalePx
                out[2] = z2
            }

            val orbitVerts = geometry.orbitVertexCount
            val strideL = JarvisCoreGeometry.STRIDE_LINE
            val ov = geometry.orbitVertices
            orbitPaint.strokeWidth = max(0.7f, 1.05f * unit)
            val orbitAlphaBase = (0.34f + 0.34f * frame.energy + 0.24f * frame.amplitude).coerceIn(0.24f, 0.90f)
            var v = 0
            while (v + 1 < orbitVerts) {
                if ((v / 2) % 2 == 0) {
                    val aBase = v * strideL
                    val bBase = (v + 1) * strideL
                    project(ov[aBase], ov[aBase + 1], ov[aBase + 2], outA)
                    project(ov[bBase], ov[bBase + 1], ov[bBase + 2], outB)
                    val depth = ((outA[2] + outB[2]) * 0.5f + 1.35f) / 2.70f
                    val phase = ov[aBase + 3]
                    val pulse = 0.65f + 0.35f * sin(t * (2.0f + 1.8f * frame.energy) - phase * 6.2831853f)
                    val alpha = (orbitAlphaBase * (0.28f + 0.72f * depth.coerceIn(0f, 1f)) * pulse * 255f)
                        .toInt().coerceIn(0, 240)
                    if (alpha > 10) {
                        val heat = ov[aBase + 4].coerceIn(0f, 1f)
                        orbitPaint.color = Color.argb(
                            alpha,
                            lerpInt(primaryR, secondaryR, heat),
                            lerpInt(primaryG, secondaryG, heat),
                            lerpInt(primaryB, secondaryB, heat),
                        )
                        canvas.drawLine(outA[0], outA[1], outB[0], outB[1], orbitPaint)
                    }
                }
                v += 2
            }

            val drawParticles = min(geometry.particleCount, 480)
            val linkVerts = geometry.linkVertexCountFor(drawParticles, 0.45f)
            val lv = geometry.linkVertices
            linkPaint.strokeWidth = max(0.55f, 0.80f * unit)
            val linkBase = (0.16f + 0.25f * frame.energy + 0.20f * frame.amplitude).coerceIn(0.10f, 0.56f)
            var e = 0
            while (e + 1 < linkVerts) {
                val aBase = e * strideL
                val bBase = (e + 1) * strideL
                project(lv[aBase], lv[aBase + 1], lv[aBase + 2], outA)
                project(lv[bBase], lv[bBase + 1], lv[bBase + 2], outB)
                val depth = ((outA[2] + outB[2]) * 0.5f + 1.25f) / 2.50f
                val alpha = (linkBase * (0.30f + 0.70f * depth.coerceIn(0f, 1f)) * 255f).toInt().coerceIn(0, 180)
                if (alpha > 8) {
                    linkPaint.color = Color.argb(alpha, primaryR, primaryG, primaryB)
                    canvas.drawLine(outA[0], outA[1], outB[0], outB[1], linkPaint)
                }
                e += 2
            }

            val pv = geometry.particleVertices
            val strideP = JarvisCoreGeometry.STRIDE_PARTICLE
            val sizeBoost = 0.88f + 0.34f * frame.energy + 0.30f * frame.amplitude
            for (i in 0 until drawParticles) {
                val base = i * strideP
                project(pv[base], pv[base + 1], pv[base + 2], outA)
                val depth = ((outA[2] + 1.28f) / 2.56f).coerceIn(0f, 1f)
                val heat = pv[base + 5].coerceIn(0f, 1f)
                val phase = pv[base + 4]
                val twinkle = 0.72f + 0.28f * sin(t * (1.5f + phase) + phase * 6.2831853f)
                val radius = ((0.65f + pv[base + 3] * 0.44f) * unit * sizeBoost *
                    (0.55f + 0.65f * depth) * twinkle).coerceIn(0.60f, minDim * 0.042f)
                val alpha = ((0.30f + 0.70f * depth) * (0.62f + 0.38f * heat) *
                    (0.82f + 0.28f * frame.energy) * (0.76f + 0.24f * twinkle) * 255f)
                    .toInt().coerceIn(18, 252)

                val (cr, cg, cb) = if (heat < 0.48f) {
                    val u = heat / 0.48f
                    Triple(
                        lerpInt(primaryR, secondaryR, u),
                        lerpInt(primaryG, secondaryG, u),
                        lerpInt(primaryB, secondaryB, u),
                    )
                } else {
                    val u = ((heat - 0.48f) / 0.52f).coerceIn(0f, 1f)
                    Triple(
                        lerpInt(secondaryR, coreR, u),
                        lerpInt(secondaryG, coreG, u),
                        lerpInt(secondaryB, coreB, u),
                    )
                }
                dotPaint.color = Color.argb(alpha, cr, cg, cb)
                canvas.drawCircle(outA[0], outA[1], radius, dotPaint)
            }

            val centerR = (minDim * (0.042f + 0.018f * frame.energy + 0.020f * frame.amplitude))
                .coerceIn(minDim * 0.03f, minDim * 0.085f)
            dotPaint.color = Color.argb((210 + (45f * frame.energy).toInt()).coerceIn(180, 255), coreR, coreG, coreB)
            canvas.drawCircle(cx, cy, centerR, dotPaint)
        }

        private fun lerpInt(a: Int, b: Int, t: Float): Int =
            (a + (b - a) * t).toInt().coerceIn(0, 255)
    }
}

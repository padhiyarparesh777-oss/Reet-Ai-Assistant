package com.reet.reetu2.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.ui.hud.CoreReactionModel
import com.reet.reetu2.ui.hud.CoreParticleGeometry
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ParticleCoreGeometryFactory
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val OVERLAY_STATIC_TIME = 4.2f
private const val OVERLAY_STATIC_ROT_X = 26f
private const val OVERLAY_STATIC_ROT_Y = 18f
private const val OVERLAY_STATIC_ROT_Z = 9f
private const val OVERLAY_CAMERA = 4.1f
private const val OVERLAY_DEG_TO_RAD = 0.017453292f

/**
 * Floating 72dp organic particle core: a compact 3D-projected subset of the
 * same living-galaxy geometry used by the Home HUD's OpenGL renderer.
 *
 * Golden-orange nano particles, glowing neighbor links and soft radial depth
 * glow rotate continuously through 360° on all three axes and react to live
 * microphone/TTS energy from [OrbAudioBus]. There are no rings, arcs, ticks,
 * orbits or fixed circular HUD frames; only a soft translucent dark halo keeps
 * the particles legible over other apps.
 */
class ReetuOrbOverlayView(context: Context) : View(context), Choreographer.FrameCallback {

    private var state: OrbState = OrbState.IDLE
    private var clock = OVERLAY_STATIC_TIME
    private var rotXDeg = OVERLAY_STATIC_ROT_X
    private var rotYDeg = OVERLAY_STATIC_ROT_Y
    private var rotZDeg = OVERLAY_STATIC_ROT_Z
    private var lastFrameNanos = 0L
    private var animating = false
    private var animationsEnabled = true
    private var screenVisionActive = false

    private val density = resources.displayMetrics.density
    private val visionDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(255, 200, 61)
    }
    private val visionRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1.2f, 1.3f * density)
        color = Color.argb(170, 255, 200, 61)
    }
    private val reaction = CoreReactionModel()
    private val geometry = ParticleCoreGeometryFactory.shared
    private val drawParticles = minOf(300, geometry.particleCount)
    private val maxLinkEdges = geometry.linkVertexCountFor(drawParticles, 1f) / 2
    private val linkCoords = FloatArray(maxLinkEdges * 4)
    private val bucketOf = IntArray(drawParticles)

    private var cx = 0f
    private var cy = 0f
    private var minDim = 0f
    private val tmpA = FloatArray(3)
    private val tmpB = FloatArray(3)

    private val linkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = max(1f, 0.72f * density)
        color = Color.rgb(255, 150, 38)
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private class PointBatch(
        red: Int,
        green: Int,
        blue: Int,
        val baseAlpha: Int,
        widthPx: Float,
        capacity: Int,
    ) {
        val coords = FloatArray(capacity * 2)
        var count = 0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = widthPx
            color = Color.rgb(red, green, blue)
        }
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = widthPx * 2.8f
            color = Color.rgb(red, green, blue)
        }
    }

    private val buckets: Array<PointBatch>

    init {
        contentDescription = "Reetu orb idle. Tap to talk."
        val heatColors = intArrayOf(
            194, 87, 10,
            255, 138, 30,
            255, 200, 61,
            255, 246, 216,
        )
        val heatAlpha = intArrayOf(172, 204, 228, 244)
        val smallWidth = max(1f, 0.98f * density)
        val largeWidth = max(1.4f, 1.72f * density)
        buckets = Array(8) { index ->
            val heatBucket = index / 2
            val large = index % 2 == 1
            PointBatch(
                red = heatColors[heatBucket * 3],
                green = heatColors[heatBucket * 3 + 1],
                blue = heatColors[heatBucket * 3 + 2],
                baseAlpha = (heatAlpha[heatBucket] + if (large) 10 else 0).coerceAtMost(255),
                widthPx = if (large) largeWidth else smallWidth,
                capacity = drawParticles,
            )
        }

        val pv = geometry.particleVertices
        val strideP = CoreParticleGeometry.STRIDE_PARTICLE
        for (i in 0 until drawParticles) {
            val base = i * strideP
            val heat = pv[base + 5]
            val size = pv[base + 3]
            val kind = pv[base + 6]
            val heatBucket = when {
                heat >= 0.80f -> 3
                heat >= 0.58f -> 2
                heat >= 0.34f -> 1
                else -> 0
            }
            val large = size >= 2.8f || kind > 1.5f
            bucketOf[i] = heatBucket * 2 + if (large) 1 else 0
        }
    }

    private fun systemAnimationScaleEnabled(): Boolean = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }.getOrDefault(true)

    /**
     * Combined animation gate: app Settings animation preference, system animator
     * scale, battery saver/screen state from the service, and actual view visibility.
     */
    private fun canAnimate(): Boolean =
        animationsEnabled &&
            systemAnimationScaleEnabled() &&
            isAttachedAndVisible()

    /** Called by the overlay service with app animation prefs, power-save and screen state. */
    fun setAnimationsEnabled(enabled: Boolean) {
        if (animationsEnabled == enabled) return
        animationsEnabled = enabled
        syncAnimator()
    }

    /** Re-checks the system animator scale and view visibility without allocating a new gate. */
    fun refreshAnimationGate() = syncAnimator()

    private fun isAttachedAndVisible(): Boolean =
        isAttachedToWindow &&
            isShown &&
            visibility == View.VISIBLE &&
            windowVisibility == View.VISIBLE

    fun setOrbState(next: OrbState) {
        if (state == next) return
        state = next
        contentDescription = when (next) {
            OrbState.IDLE -> "Reetu orb idle. Tap to talk."
            OrbState.LISTENING -> "Reetu listening"
            OrbState.THINKING -> "Reetu thinking"
            OrbState.ANALYZING_SCREEN -> "Reetu analyzing screen"
            OrbState.ACTING -> "Reetu acting"
            OrbState.SPEAKING -> "Reetu speaking"
            OrbState.SUCCESS -> "Reetu task succeeded"
            OrbState.ERROR -> "Reetu attention needed"
        }
        invalidate()
    }

    fun setScreenVisionActive(active: Boolean) {
        if (screenVisionActive == active) return
        screenVisionActive = active
        invalidate()
    }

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
        if (!animationsEnabled || !isAttachedAndVisible()) {
            stopAnimations()
            return
        }
        if (lastFrameNanos != 0L) {
            // VSYNC-locked frame delta; clamped so a dropped frame never jumps.
            val dt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            val snapshot = OrbAudioBus.snapshot()
            val live = when (state) {
                OrbState.LISTENING ->
                    snapshot.source == OrbAudioBus.Source.LISTENING && snapshot.ageMs <= 400L
                OrbState.SPEAKING ->
                    snapshot.source == OrbAudioBus.Source.SPEAKING && snapshot.ageMs <= 400L
                else -> false
            }
            val micRms = if (live && state == OrbState.LISTENING) snapshot.amplitude else 0f
            val frame = reaction.step(
                dtRaw = dt,
                state = state,
                micRms = micRms,
                liveAudio = live,
                liveAmplitude = snapshot.amplitude,
                liveBass = snapshot.bass,
                liveMid = snapshot.mid,
                liveTreble = snapshot.treble,
                timeSec = clock,
            )
            clock += dt
            rotXDeg = (rotXDeg + dt * frame.rotationSpeed * 27f) % 360f
            rotYDeg = (rotYDeg + dt * frame.rotationSpeed * 44f) % 360f
            rotZDeg = (rotZDeg + dt * frame.rotationSpeed * 19f) % 360f
        }
        lastFrameNanos = frameTimeNanos
        invalidate()
        if (animating) Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopAnimations() {
        val wasAnimating = animating
        animating = false
        lastFrameNanos = 0L
        Choreographer.getInstance().removeFrameCallback(this)
        if (wasAnimating) {
            reaction.settleStatic(state)
            invalidate()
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
        cx = w / 2f
        cy = h / 2f
        minDim = min(w, h).toFloat()
        if (minDim <= 0f) return
        val haloRadius = minDim * 0.52f
        haloPaint.shader = RadialGradient(
            cx,
            cy,
            haloRadius,
            intArrayOf(
                Color.argb(230, 0, 0, 0),
                Color.argb(196, 0, 0, 0),
                Color.argb(86, 0, 0, 0),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.54f, 0.82f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (minDim <= 0f) return
        val frame = if (animating) reaction.current() else reaction.settleStatic(state)
        val t = if (animating) clock else OVERLAY_STATIC_TIME

        val haloRadius = minDim * 0.52f
        canvas.drawCircle(cx, cy, haloRadius, haloPaint)

        val scalePx = minDim * 0.27f
        val breathe = 1f +
            0.044f * sin(t * 0.82f) +
            0.125f * frame.bass +
            0.060f * frame.amplitude -
            0.040f * frame.amplitude * sin(t * 8.3f)
        val turb = 0.014f +
            0.026f * frame.energy +
            0.060f * frame.amplitude +
            0.040f * frame.bass +
            0.015f * frame.mid
        val drift = 0.030f * sin(t * 0.63f) + 0.050f * frame.mid

        val yaw = (if (animating) rotYDeg else OVERLAY_STATIC_ROT_Y) * OVERLAY_DEG_TO_RAD
        val pitch = (if (animating) rotXDeg else OVERLAY_STATIC_ROT_X) * OVERLAY_DEG_TO_RAD
        val roll = (if (animating) rotZDeg else OVERLAY_STATIC_ROT_Z) * OVERLAY_DEG_TO_RAD
        val cy0 = cos(yaw)
        val sy0 = sin(yaw)
        val cx0 = cos(pitch)
        val sx0 = sin(pitch)
        val cz0 = cos(roll)
        val sz0 = sin(roll)

        fun project(x: Float, y: Float, z: Float, out: FloatArray) {
            var qx = x * breathe + turb * (
                sin(y * 4.3f + t * 1.25f) +
                    0.45f * sin(z * 7.1f - t * 0.9f)
                )
            var qy = y * breathe + turb * (
                sin(z * 4.8f + t * 1.05f + 1.7f) +
                    0.45f * sin(x * 6.4f + t * 1.4f)
                )
            var qz = z * breathe + turb * (
                sin(x * 4.1f + t * 0.95f + 3.1f) +
                    0.45f * sin(y * 6.8f - t * 1.1f)
                )
            qx += drift * sin(z * 2.1f + 0.4f)
            qy += drift * sin(x * 2.3f + 1.3f)
            qz += drift * sin(y * 2.0f + 2.1f)

            // Full 360° combined rotation: roll (Z), yaw (Y), pitch (X).
            val x1 = qx * cz0 - qy * sz0
            val y1 = qx * sz0 + qy * cz0
            val x2 = x1 * cy0 + qz * sy0
            val z2 = -x1 * sy0 + qz * cy0
            val y3 = y1 * cx0 - z2 * sx0
            val z3 = y1 * sx0 + z2 * cx0
            val factor = OVERLAY_CAMERA / max(0.7f, OVERLAY_CAMERA - z3)
            out[0] = cx + x2 * factor * scalePx
            out[1] = cy - y3 * factor * scalePx
            out[2] = z3
        }

        // Glowing neighbor connections (organic links, not orbital rings).
        val linkVerts = geometry.linkVertexCountFor(drawParticles, 0.78f)
        val edgeCount = linkVerts / 2
        if (edgeCount > 0) {
            val lv = geometry.linkVertices
            val strideL = CoreParticleGeometry.STRIDE_LINE
            var coordIndex = 0
            for (edge in 0 until edgeCount) {
                val aBase = edge * 2 * strideL
                val bBase = aBase + strideL
                project(lv[aBase], lv[aBase + 1], lv[aBase + 2], tmpA)
                project(lv[bBase], lv[bBase + 1], lv[bBase + 2], tmpB)
                linkCoords[coordIndex++] = tmpA[0]
                linkCoords[coordIndex++] = tmpA[1]
                linkCoords[coordIndex++] = tmpB[0]
                linkCoords[coordIndex++] = tmpB[1]
            }
            linkPaint.alpha = (
                (0.14f + 0.22f * frame.energy + 0.16f * frame.amplitude) * 255f
                ).toInt().coerceIn(0, 255)
            canvas.drawLines(linkCoords, 0, coordIndex, linkPaint)
        }

        // Batch particles into heat/size buckets for fast drawPoints rendering.
        for (batch in buckets) batch.count = 0
        val pv = geometry.particleVertices
        val strideP = CoreParticleGeometry.STRIDE_PARTICLE
        for (i in 0 until drawParticles) {
            val base = i * strideP
            project(pv[base], pv[base + 1], pv[base + 2], tmpA)
            val batch = buckets[bucketOf[i]]
            val idx = batch.count * 2
            if (idx + 1 < batch.coords.size) {
                batch.coords[idx] = tmpA[0]
                batch.coords[idx + 1] = tmpA[1]
                batch.count++
            }
        }

        val alphaBoost = (
            0.78f + 0.28f * frame.energy + 0.22f * frame.amplitude + 0.14f * frame.scanPulse
            ).coerceIn(0.40f, 1.35f)
        for (batch in buckets) {
            if (batch.count == 0) continue
            batch.glowPaint.alpha = (batch.baseAlpha * alphaBoost * 0.14f).toInt().coerceIn(0, 255)
            canvas.drawPoints(batch.coords, 0, batch.count * 2, batch.glowPaint)
        }
        for (batch in buckets) {
            if (batch.count == 0) continue
            batch.paint.alpha = (batch.baseAlpha * alphaBoost).toInt().coerceIn(0, 255)
            canvas.drawPoints(batch.coords, 0, batch.count * 2, batch.paint)
        }
        if (screenVisionActive) {
            val dotX = cx + minDim * 0.30f
            val dotY = cy - minDim * 0.30f
            val pulse = 0.72f + 0.28f * sin(t * 4.2f)
            visionDotPaint.color = if (frame.alertTint > 0.4f) {
                Color.rgb(255, 90, 82)
            } else {
                Color.rgb(255, 200, 61)
            }
            visionDotPaint.alpha = (220f * pulse).toInt().coerceIn(90, 255)
            visionRingPaint.alpha = (150f * pulse).toInt().coerceIn(50, 200)
            canvas.drawCircle(dotX, dotY, 4.4f * density, visionRingPaint)
            canvas.drawCircle(dotX, dotY, 2.8f * density, visionDotPaint)
        }
    }
}

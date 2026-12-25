package com.reet.reetu2.phone

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.animation.LinearInterpolator
import com.reet.reetu2.ui.hud.OrbState
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private const val OVERLAY_TWO_PI = 6.2831855f
private const val OVERLAY_DEG_TO_RAD = 0.017453292f
private val OVERLAY_SPIRAL_ORDER = intArrayOf(1, 3, 5, 6, 0, 2, 4)

/**
 * Floating 72dp holo core: a compact version of the Home HUD's Obsidian Gold
 * golden galaxy (unbalanced spiral particles, RF waveform rings, segmented
 * HUD rings, fragments and a blazing nucleus) drawn on pure black with smooth
 * frame-driven animation across all five [OrbState]s.
 */
class ReetuOrbOverlayView(context: Context) : View(context) {

    private var state: OrbState = OrbState.IDLE
    private var clock = 4.2f
    private var lastTickMs = 0L
    private var activeAnimator: ValueAnimator? = null

    private val density = resources.displayMetrics.density
    private var cx = 0f
    private var cy = 0f
    private var baseR = 0f

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flarePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcRect = RectF()
    private val rfPathA = Path()
    private val rfPathB = Path()

    private class DotBatch(val dotColor: Int, val widthDp: Float, capacity: Int) {
        val coords = FloatArray(capacity * 2)
        var count = 0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = dotColor
        }
    }

    private class Fragment(
        val radiusFactor: Float,
        val angleDeg: Float,
        val speedDeg: Float,
        val selfDeg: Float,
        val spinDeg: Float,
        val sizeFactor: Float,
        val kind: Int,
    )

    private val batches: Array<DotBatch>
    private val pCount: Int
    private val pBucket: IntArray
    private val pAng: FloatArray
    private val pRad: FloatArray
    private val pOmega: FloatArray
    private val pPhase: FloatArray

    private val heroCount = 6
    private val heroAng = FloatArray(heroCount)
    private val heroRad = FloatArray(heroCount)
    private val heroOmega = FloatArray(heroCount)
    private val heroSize = FloatArray(heroCount)
    private val heroPhase = FloatArray(heroCount)

    private val fragments: List<Fragment>

    init {
        contentDescription = "Reetu orb idle. Tap to talk."
        val rnd = Random(20261225)
        val totalSpiral = 130
        val totalDust = 26
        val largeCap = totalSpiral + 16
        val dustCap = totalDust + 8
        batches = arrayOf(
            DotBatch(Color.argb(246, 255, 246, 216), 1.30f, largeCap),
            DotBatch(Color.argb(140, 255, 246, 216), 0.95f, largeCap),
            DotBatch(Color.argb(240, 255, 200, 61), 1.30f, largeCap),
            DotBatch(Color.argb(148, 255, 200, 61), 0.95f, largeCap),
            DotBatch(Color.argb(230, 255, 138, 30), 1.30f, largeCap),
            DotBatch(Color.argb(140, 255, 138, 30), 0.95f, largeCap),
            DotBatch(Color.argb(140, 194, 87, 10), 0.95f, largeCap),
            DotBatch(Color.argb(92, 255, 200, 61), 0.80f, dustCap),
            DotBatch(Color.argb(88, 255, 138, 30), 0.80f, dustCap),
            DotBatch(Color.argb(96, 255, 246, 216), 0.80f, dustCap),
        )
        for (b in batches) {
            b.paint.strokeWidth = b.widthDp * density
        }

        val armStarts = floatArrayOf(-0.55f, 1.05f, 2.65f)
        pCount = totalSpiral + totalDust
        pBucket = IntArray(pCount)
        pAng = FloatArray(pCount)
        pRad = FloatArray(pCount)
        pOmega = FloatArray(pCount)
        pPhase = FloatArray(pCount)

        for (i in 0 until totalSpiral) {
            val kind = rnd.nextFloat()
            val arm = when {
                kind < 0.46f -> 0
                kind < 0.78f -> 1
                else -> 2
            }
            val coreCloud = rnd.nextFloat() < 0.14f
            val rf: Float
            val ang: Float
            if (coreCloud) {
                rf = 0.10f + rnd.nextFloat() * 0.26f
                ang = rnd.nextFloat() * OVERLAY_TWO_PI
            } else {
                val u = rnd.nextFloat()
                rf = when (arm) {
                    0 -> 0.16f + (0.92f - 0.16f) * u.pow(0.85f)
                    1 -> 0.18f + (0.80f - 0.18f) * u
                    else -> 0.20f + (0.66f - 0.20f) * u
                }
                val wind = when (arm) {
                    0 -> 2.35f
                    1 -> 2.05f
                    else -> 1.55f
                }
                val armWidth = (0.10f + 0.22f * rf) * (rnd.nextFloat() - 0.5f) * 2f
                ang = armStarts[arm] + rf * wind + armWidth + (rnd.nextFloat() - 0.5f) * 0.10f
            }
            val bright = rnd.nextFloat() < 0.62f
            pBucket[i] = when {
                coreCloud -> if (bright) 0 else 1
                arm == 2 -> when {
                    bright -> 3
                    rnd.nextFloat() < 0.5f -> 5
                    else -> 6
                }
                rf < 0.34f -> if (bright) 0 else 1
                rf < 0.64f -> if (bright) 2 else 3
                else -> if (bright) 4 else 5
            }
            pAng[i] = ang
            pRad[i] = rf.coerceIn(0.08f, 0.94f)
            pOmega[i] = 0.62f / (0.42f + rf) * (if (rnd.nextFloat() < 0.12f) 0.72f else 1f)
            pPhase[i] = rnd.nextFloat() * OVERLAY_TWO_PI
        }

        for (j in 0 until totalDust) {
            val i = totalSpiral + j
            val rf = 0.44f + rnd.nextFloat() * 0.82f
            val dir = if (rnd.nextFloat() < 0.22f) -1f else 1f
            val dustKind = rnd.nextFloat()
            pBucket[i] = when {
                dustKind < 0.38f -> 7
                dustKind < 0.76f -> 8
                else -> 9
            }
            pAng[i] = rnd.nextFloat() * OVERLAY_TWO_PI
            pRad[i] = rf
            pOmega[i] = dir * (0.16f + rnd.nextFloat() * 0.22f)
            pPhase[i] = rnd.nextFloat() * OVERLAY_TWO_PI
        }

        for (i in 0 until heroCount) {
            val rf = 0.24f + rnd.nextFloat() * 0.78f
            heroAng[i] = rnd.nextFloat() * OVERLAY_TWO_PI
            heroRad[i] = rf
            heroOmega[i] = 0.58f / (0.40f + rf)
            heroSize[i] = 0.030f + rnd.nextFloat() * 0.024f
            heroPhase[i] = rnd.nextFloat() * OVERLAY_TWO_PI
        }

        fragments = buildList {
            for (k in 0 until 5) {
                add(
                    Fragment(
                        radiusFactor = 1.07f + rnd.nextFloat() * 0.17f,
                        angleDeg = rnd.nextFloat() * 360f,
                        speedDeg = (if (rnd.nextFloat() < 0.78f) 1f else -1f) *
                            (5f + rnd.nextFloat() * 8f),
                        selfDeg = rnd.nextFloat() * 360f,
                        spinDeg = (if (rnd.nextBoolean()) 1f else -1f) *
                            (22f + rnd.nextFloat() * 30f),
                        sizeFactor = 0.070f + rnd.nextFloat() * 0.035f,
                        kind = k % 4,
                    ),
                )
            }
        }
    }

    private fun animationScaleEnabled(): Boolean = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }.getOrDefault(true)

    fun setOrbState(next: OrbState) {
        if (state == next) return
        state = next
        contentDescription = when (next) {
            OrbState.IDLE -> "Reetu orb idle. Tap to talk."
            OrbState.LISTENING -> "Reetu listening"
            OrbState.THINKING -> "Reetu thinking"
            OrbState.ACTING -> "Reetu acting"
            OrbState.SPEAKING -> "Reetu speaking"
        }
        invalidate()
    }

    private fun speedForState(): Float = when (state) {
        OrbState.IDLE -> 0.52f
        OrbState.LISTENING -> 1.30f
        OrbState.THINKING -> 1.90f
        OrbState.ACTING -> 1.65f
        OrbState.SPEAKING -> 1.05f
    }

    private fun startAnimator() {
        activeAnimator?.cancel()
        activeAnimator = null
        lastTickMs = 0L
        if (!animationScaleEnabled()) return
        activeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = SystemClock.uptimeMillis()
                if (lastTickMs != 0L) {
                    val dt = ((now - lastTickMs) / 1000f).coerceIn(0f, 0.05f)
                    clock += dt * speedForState()
                }
                lastTickMs = now
                invalidate()
            }
            start()
        }
    }

    fun stopAnimations() {
        activeAnimator?.cancel()
        activeAnimator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimator()
    }

    override fun onDetachedFromWindow() {
        stopAnimations()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        cy = h / 2f
        baseR = minOf(w, h) * 0.365f
        if (baseR <= 0f) return

        haloPaint.shader = RadialGradient(
            cx,
            cy,
            baseR * 1.36f,
            intArrayOf(
                Color.argb(100, 255, 138, 30),
                Color.argb(46, 255, 138, 30),
                Color.argb(20, 194, 87, 10),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.32f, 0.62f, 1f),
            Shader.TileMode.CLAMP,
        )
        glowPaint.shader = RadialGradient(
            cx,
            cy,
            baseR * 0.66f,
            intArrayOf(
                Color.argb(242, 255, 246, 216),
                Color.argb(217, 255, 200, 61),
                Color.argb(140, 255, 138, 30),
                Color.argb(61, 194, 87, 10),
                Color.argb(20, 58, 28, 3),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.10f, 0.28f, 0.52f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        corePaint.shader = RadialGradient(
            cx,
            cy,
            baseR * 0.27f,
            intArrayOf(
                Color.WHITE,
                Color.rgb(255, 246, 216),
                Color.rgb(255, 200, 61),
                Color.argb(224, 255, 138, 30),
                Color.argb(41, 255, 138, 30),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.16f, 0.40f, 0.64f, 0.86f, 1f),
            Shader.TileMode.CLAMP,
        )
        flarePaint.shader = LinearGradient(
            cx - baseR * 1.30f,
            cy,
            cx + baseR * 1.30f,
            cy,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(56, 255, 138, 30),
                Color.argb(191, 255, 200, 61),
                Color.rgb(255, 246, 216),
                Color.argb(191, 255, 200, 61),
                Color.argb(56, 255, 138, 30),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.28f, 0.44f, 0.50f, 0.56f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun drawArcR(
        canvas: Canvas,
        radiusFactor: Float,
        startDeg: Float,
        sweepDeg: Float,
        color: Int,
        widthDp: Float,
    ) {
        val rad = baseR * radiusFactor
        arcRect.set(cx - rad, cy - rad, cx + rad, cy + rad)
        strokePaint.color = color
        strokePaint.strokeWidth = widthDp * density
        canvas.drawArc(arcRect, startDeg, sweepDeg, false, strokePaint)
    }

    private fun drawRingR(
        canvas: Canvas,
        radiusFactor: Float,
        color: Int,
        widthDp: Float,
    ) {
        strokePaint.color = color
        strokePaint.strokeWidth = widthDp * density
        canvas.drawCircle(cx, cy, baseR * radiusFactor, strokePaint)
    }

    private fun drawFlare(canvas: Canvas, degrees: Float, halfLen: Float, widthDp: Float) {
        val save = canvas.save()
        canvas.rotate(degrees, cx, cy)
        flarePaint.strokeWidth = widthDp * density
        canvas.drawLine(cx - halfLen, cy, cx + halfLen, cy, flarePaint)
        canvas.restoreToCount(save)
    }

    private fun buildRfPath(
        path: Path,
        baseFactor: Float,
        ampFactor: Float,
        amp: Float,
        samples: Int,
        phase: Float,
        t: Float,
        r: Float,
    ) {
        path.reset()
        for (i in 0 until samples) {
            val a = OVERLAY_TWO_PI * i / samples
            val wave = sin(a * 7f + t * 3.1f + phase) * 0.55f +
                sin(a * 11f - t * 2.3f + 1.1f + phase) * 0.28f +
                sin(a * 3f + t * 1.4f + phase * 0.5f) * 0.17f
            val rr = (baseFactor + wave * ampFactor * amp) * r
            val x = cx + cos(a) * rr
            val y = cy + sin(a) * rr
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (baseR <= 0f) return
        val t = clock
        val R = baseR

        val idleBreath = 0.5f + 0.5f * sin(t * 1.45f)
        val speakWave = 0.5f + 0.5f * sin(t * 8.2f)
        val listenWave = 0.5f + 0.5f * sin(t * 5.4f)
        val rmsNorm = when (state) {
            OrbState.LISTENING -> 0.35f + 0.45f * listenWave
            OrbState.SPEAKING -> 0.30f + 0.40f * speakWave
            OrbState.THINKING -> 0.25f
            OrbState.ACTING -> 0.55f
            OrbState.IDLE -> 0f
        }
        val energy = when (state) {
            OrbState.IDLE -> 0.55f + 0.12f * idleBreath
            OrbState.LISTENING -> 0.72f + 0.28f * rmsNorm
            OrbState.THINKING -> 0.68f
            OrbState.ACTING -> 0.90f
            OrbState.SPEAKING -> 0.72f + 0.28f * speakWave
        }

        val saveAll = canvas.save()
        if (state == OrbState.ACTING) {
            val pop = 1f + 0.045f * (0.5f + 0.5f * sin(t * 5.0f))
            canvas.scale(pop, pop, cx, cy)
        }

        // Translucent black disc for legibility over any app + molten amber halo.
        fillPaint.color = Color.argb(236, 0, 0, 0)
        canvas.drawCircle(cx, cy, R * 1.33f, fillPaint)
        haloPaint.alpha = (150f + 70f * energy).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, R * 1.36f, haloPaint)

        // Golden-orange particle cloud.
        for (b in batches) b.count = 0
        for (i in 0 until pCount) {
            val rad = pRad[i] * (1f + 0.032f * sin(t * 0.9f + pPhase[i]))
            val ang = pAng[i] + t * pOmega[i]
            val rr = rad * R
            val b = batches[pBucket[i]]
            val idx = b.count * 2
            if (idx + 1 < b.coords.size) {
                b.coords[idx] = cx + cos(ang) * rr
                b.coords[idx + 1] = cy + sin(ang) * rr
                b.count++
            }
        }
        for (idx in 7..9) {
            val b = batches[idx]
            if (b.count > 0) canvas.drawPoints(b.coords, 0, b.count * 2, b.paint)
        }
        for (idx in OVERLAY_SPIRAL_ORDER) {
            val b = batches[idx]
            if (b.count > 0) canvas.drawPoints(b.coords, 0, b.count * 2, b.paint)
        }

        // Twinkling hero stars.
        for (i in 0 until heroCount) {
            val rad = heroRad[i] * (1f + 0.03f * sin(t * 0.7f + heroPhase[i]))
            val ang = heroAng[i] + t * heroOmega[i]
            val rr = rad * R
            val px = cx + cos(ang) * rr
            val py = cy + sin(ang) * rr
            val twinkle = 0.5f + 0.5f * sin(t * 2.3f + heroPhase[i])
            val sz = heroSize[i] * R
            fillPaint.color = Color.argb((42f + 42f * twinkle).toInt(), 255, 138, 30)
            canvas.drawCircle(px, py, sz * 2.9f, fillPaint)
            fillPaint.color = Color.argb((140f + 115f * twinkle).toInt(), 255, 246, 216)
            canvas.drawCircle(px, py, sz * 0.9f, fillPaint)
        }

        // RF carrier waveform rings.
        val rfAmp = when (state) {
            OrbState.IDLE -> 0.16f + 0.05f * idleBreath
            OrbState.LISTENING -> 0.34f + 0.66f * rmsNorm
            OrbState.THINKING -> 0.30f
            OrbState.ACTING -> 0.55f
            OrbState.SPEAKING -> 0.42f + 0.58f * speakWave
        }
        buildRfPath(rfPathA, 0.585f, 0.052f, rfAmp, 40, 0f, t, R)
        buildRfPath(rfPathB, 0.665f, 0.030f, rfAmp, 40, 1.9f, t, R)
        strokePaint.color = Color.argb(46, 255, 138, 30)
        strokePaint.strokeWidth = 3.2f * density
        canvas.drawPath(rfPathA, strokePaint)
        strokePaint.color = Color.argb(235, 255, 200, 61)
        strokePaint.strokeWidth = 1.15f * density
        canvas.drawPath(rfPathA, strokePaint)
        strokePaint.color = Color.argb(140, 255, 138, 30)
        strokePaint.strokeWidth = 0.85f * density
        canvas.drawPath(rfPathB, strokePaint)

        // Expanding RF ripples.
        val rippleStrength = when (state) {
            OrbState.IDLE -> 0.16f + 0.07f * idleBreath
            OrbState.LISTENING -> 0.45f + 0.55f * rmsNorm
            OrbState.THINKING -> 0.34f
            OrbState.ACTING -> 0.65f
            OrbState.SPEAKING -> 0.45f + 0.50f * speakWave
        }
        for (i in 0 until 2) {
            val progress = (t * 0.22f + i * 0.5f) % 1f
            val alpha = ((1f - progress) * (1f - progress) * rippleStrength * 140f).toInt()
            if (alpha > 3) {
                drawRingR(canvas, 0.64f + 0.58f * progress, Color.argb(alpha, 255, 200, 61), 1.0f)
            }
        }

        // Outer HUD ring + bracket arcs.
        drawRingR(canvas, 1.20f, Color.argb(28, 255, 255, 255), 1.0f)
        val bracketRot = t * 5f
        for (k in 0 until 4) {
            drawArcR(canvas, 1.20f, bracketRot + k * 90f + 10f, 28f, Color.argb(155, 255, 200, 61), 1.5f)
        }

        // Rotating segmented ring.
        drawRingR(canvas, 1.045f, Color.argb(22, 255, 255, 255), 1.3f)
        val segRot = t * 14f
        for (k in 0 until 3) {
            val start = segRot + k * 120f
            drawArcR(canvas, 1.045f, start, 86f, Color.argb(225, 255, 200, 61), 2.0f)
            val rad = start * OVERLAY_DEG_TO_RAD
            fillPaint.color = Color.argb(235, 255, 246, 216)
            canvas.drawCircle(
                cx + cos(rad) * R * 1.045f,
                cy + sin(rad) * R * 1.045f,
                1.9f * density,
                fillPaint,
            )
        }

        // Rotating scan-beam trail.
        val sweepDeg = t * 46f
        val sliverCount = 9
        for (k in 0 until sliverCount) {
            val f = 1f - k / sliverCount.toFloat()
            val alpha = (110f * f * f).toInt().coerceIn(0, 255)
            if (alpha > 2) {
                drawArcR(canvas, 1.125f, sweepDeg - k * 3.4f, 3.8f, Color.argb(alpha, 255, 200, 61), 2.0f)
            }
        }
        val leadRad = sweepDeg * OVERLAY_DEG_TO_RAD
        val lx = cx + cos(leadRad) * R * 1.125f
        val ly = cy + sin(leadRad) * R * 1.125f
        fillPaint.color = Color.argb(90, 255, 200, 61)
        canvas.drawCircle(lx, ly, 4.6f * density, fillPaint)
        fillPaint.color = Color.argb(242, 255, 255, 255)
        canvas.drawCircle(lx, ly, 1.9f * density, fillPaint)

        // Mechanical tick ring.
        drawRingR(canvas, 0.905f, Color.argb(32, 255, 255, 255), 1.0f)
        val tickCount = 36
        val tickR = 0.905f * R
        val tickRot = -t * 7f
        for (k in 0 until tickCount) {
            val deg = tickRot + k * (360f / tickCount)
            val major = k % 3 == 0
            val len = (if (major) 0.050f else 0.025f) * R
            val rad = deg * OVERLAY_DEG_TO_RAD
            val dx = cos(rad)
            val dy = sin(rad)
            strokePaint.strokeWidth = (if (major) 1.4f else 0.95f) * density
            strokePaint.color = if (major) {
                Color.argb(210, 255, 200, 61)
            } else {
                Color.argb(76, 255, 255, 255)
            }
            canvas.drawLine(
                cx + dx * tickR,
                cy + dy * tickR,
                cx + dx * (tickR + len),
                cy + dy * (tickR + len),
                strokePaint,
            )
        }

        // Counter-rotating dashed amber ring.
        drawRingR(canvas, 0.775f, Color.argb(26, 255, 138, 30), 1.1f)
        val dashRot = -t * 24f
        for (k in 0 until 4) {
            drawArcR(canvas, 0.775f, dashRot + k * 90f, 40f, Color.argb(210, 255, 138, 30), 2.4f)
        }

        // Floating digital fragments.
        for (fr in fragments) {
            val deg = fr.angleDeg + t * fr.speedDeg
            val orbit = fr.radiusFactor * R
            val rad = deg * OVERLAY_DEG_TO_RAD
            val px = cx + cos(rad) * orbit
            val py = cy + sin(rad) * orbit
            val s = fr.sizeFactor * R
            val save = canvas.save()
            canvas.rotate(fr.selfDeg + t * fr.spinDeg, px, py)
            when (fr.kind) {
                0 -> {
                    strokePaint.color = Color.argb(200, 255, 200, 61)
                    strokePaint.strokeWidth = 1.15f * density
                    canvas.drawRect(px - s / 2f, py - s / 2f, px + s / 2f, py + s / 2f, strokePaint)
                    fillPaint.color = Color.argb(235, 255, 246, 216)
                    canvas.drawCircle(px, py, s * 0.16f, fillPaint)
                }
                1 -> {
                    strokePaint.color = Color.argb(165, 255, 246, 216)
                    strokePaint.strokeWidth = 1.15f * density
                    canvas.drawLine(px - s * 0.6f, py, px + s * 0.6f, py, strokePaint)
                    canvas.drawLine(px, py - s * 0.6f, px, py + s * 0.6f, strokePaint)
                }
                2 -> {
                    fillPaint.color = Color.argb(220, 255, 138, 30)
                    canvas.drawRect(px - s * 0.32f, py - s * 0.32f, px + s * 0.32f, py + s * 0.32f, fillPaint)
                    fillPaint.color = Color.argb(195, 255, 255, 255)
                    canvas.drawCircle(px + s * 0.74f, py - s * 0.18f, s * 0.13f, fillPaint)
                }
                else -> {
                    strokePaint.color = Color.argb(195, 255, 200, 55)
                    strokePaint.strokeWidth = 1.2f * density
                    canvas.drawLine(px - s * 0.40f, py - s * 0.42f, px + s * 0.30f, py, strokePaint)
                    canvas.drawLine(px + s * 0.30f, py, px - s * 0.40f, py + s * 0.42f, strokePaint)
                }
            }
            canvas.restoreToCount(save)
        }

        // Blazing nucleus: lens-flare rays, plasma glow, orbital arcs, white-hot core.
        val breath = when (state) {
            OrbState.IDLE -> 0.96f + 0.04f * idleBreath
            OrbState.LISTENING -> 1f + 0.07f * rmsNorm
            OrbState.THINKING -> 0.98f + 0.02f * sin(t * 3.5f)
            OrbState.ACTING -> 1.06f + 0.04f * sin(t * 5.2f)
            OrbState.SPEAKING -> 1f + 0.06f * speakWave
        }
        val flareAlpha = when (state) {
            OrbState.IDLE -> 0.30f + 0.10f * idleBreath
            OrbState.LISTENING -> 0.42f + 0.36f * rmsNorm
            OrbState.THINKING -> 0.36f
            OrbState.ACTING -> 0.82f
            OrbState.SPEAKING -> 0.46f + 0.30f * speakWave
        }.coerceIn(0f, 1f)
        val flareLen = 1.24f * R * (0.94f + 0.06f * breath)
        flarePaint.alpha = (flareAlpha * 255f).toInt().coerceIn(0, 255)
        drawFlare(canvas, 0f, flareLen, 2.0f)
        drawFlare(canvas, 90f, flareLen * 0.82f, 1.6f)
        drawFlare(canvas, 45f, flareLen * 0.62f, 1.3f)
        drawFlare(canvas, -45f, flareLen * 0.62f, 1.3f)

        val glowAlpha = when (state) {
            OrbState.IDLE -> 0.70f + 0.12f * idleBreath
            OrbState.LISTENING -> 0.78f + 0.22f * rmsNorm
            OrbState.THINKING -> 0.66f + 0.05f * sin(t * 3.3f)
            OrbState.ACTING -> 0.98f
            OrbState.SPEAKING -> 0.78f + 0.22f * speakWave
        }.coerceIn(0f, 1f)
        glowPaint.alpha = (glowAlpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, R * 0.66f, glowPaint)

        val arcR = R * 0.30f * breath
        arcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        strokePaint.color = Color.argb(140, 255, 200, 61)
        strokePaint.strokeWidth = 1.3f * density
        canvas.drawCircle(cx, cy, arcR, strokePaint)
        strokePaint.color = Color.argb(230, 255, 246, 216)
        strokePaint.strokeWidth = 1.8f * density
        canvas.drawArc(arcRect, t * 52f, 76f, false, strokePaint)
        strokePaint.color = Color.argb(190, 255, 138, 30)
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawArc(arcRect, -t * 38f + 180f, 58f, false, strokePaint)

        canvas.drawCircle(cx, cy, R * 0.27f, corePaint)
        fillPaint.color = Color.argb(
            (216f + 39f * glowAlpha).toInt().coerceIn(0, 255),
            255,
            255,
            255,
        )
        canvas.drawCircle(cx, cy, R * 0.058f * (0.92f + 0.10f * glowAlpha), fillPaint)

        canvas.restoreToCount(saveAll)
    }
}

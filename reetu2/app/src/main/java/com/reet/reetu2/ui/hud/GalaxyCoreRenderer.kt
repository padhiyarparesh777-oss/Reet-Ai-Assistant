package com.reet.reetu2.ui.hud

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.reet.reetu2.ui.theme.ReetuColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private const val TWO_PI = 6.2831855f
private const val DEG_TO_RAD = 0.017453292f

private val DUST_DRAW_ORDER = intArrayOf(8, 7, 9)
private val SPIRAL_DRAW_ORDER = intArrayOf(1, 3, 5, 6, 0, 2, 4)

internal class ParticleBucket(
    val color: Color,
    val paint: Paint,
    capacity: Int,
) {
    // Interleaved x/y coordinates consumed by native Canvas.drawPoints (zero per-frame allocations).
    val coords = FloatArray(capacity * 2)
    var count = 0
}

private fun newPointPaint(color: Color, widthPx: Float): Paint {
    val argb = color.toArgb()
    return Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = widthPx
        this.color = argb
    }
}

internal class CircuitTrace(
    val path: Path,
    val nodeA: Offset,
    val nodeB: Offset,
)

internal class DigitalFragment(
    val radiusFactor: Float,
    val angleDeg: Float,
    val speedDeg: Float,
    val selfDeg: Float,
    val spinDeg: Float,
    val sizeFactor: Float,
    val kind: Int,
)

/**
 * Precomputed geometry for the Reetu2.0 holographic galaxy core.
 *
 * Everything is procedural: an asymmetric three-arm particle spiral (the
 * "unbalanced galaxy"), golden-orange dust, blazing nucleus, radio-frequency
 * carrier waveform rings, segmented holographic rings, mechanical ticks,
 * circuit traces, floating digital fragments and a clipped scan sweep.
 * Positions are seeded once so the look is stable across recompositions and
 * cheap to animate at 60 fps (particles batch into 10 drawPoints calls).
 */
internal class GalaxyCoreRenderer(
    boxPx: Float,
    baseRadiusPx: Float,
    density: Float,
    compact: Boolean,
) {
    val center = Offset(boxPx / 2f, boxPx / 2f)
    val baseR = baseRadiusPx
    val density = density
    val compact = compact

    private val rnd = Random(20261225)

    val armStarts = floatArrayOf(-0.55f, 1.05f, 2.65f)
    val armWinds = floatArrayOf(2.35f, 2.05f, 1.55f)

    val backdropBrush: Brush = Brush.radialGradient(
        0.00f to ReetuColors.energyAmber.copy(alpha = 0.32f),
        0.30f to ReetuColors.energyAmber.copy(alpha = 0.16f),
        0.58f to ReetuColors.energyEmber.copy(alpha = 0.08f),
        0.82f to ReetuColors.energyDeep.copy(alpha = 0.03f),
        1.00f to Color.Transparent,
        center = center,
        radius = baseR * 1.36f,
    )

    val nucleusGlowBrush: Brush = Brush.radialGradient(
        0.00f to ReetuColors.energyCore.copy(alpha = 0.95f),
        0.10f to ReetuColors.energyGold.copy(alpha = 0.85f),
        0.28f to ReetuColors.energyAmber.copy(alpha = 0.55f),
        0.52f to ReetuColors.energyEmber.copy(alpha = 0.24f),
        0.78f to ReetuColors.energyDeep.copy(alpha = 0.08f),
        1.00f to Color.Transparent,
        center = center,
        radius = baseR * 0.66f,
    )

    val coreBrush: Brush = Brush.radialGradient(
        0.00f to Color.White,
        0.16f to ReetuColors.energyCore,
        0.40f to ReetuColors.energyGold,
        0.64f to ReetuColors.energyAmber.copy(alpha = 0.88f),
        0.86f to ReetuColors.energyAmber.copy(alpha = 0.16f),
        1.00f to Color.Transparent,
        center = center,
        radius = baseR * 0.27f,
    )

    val flareBrush: Brush = Brush.horizontalGradient(
        0.00f to Color.Transparent,
        0.28f to ReetuColors.energyAmber.copy(alpha = 0.22f),
        0.44f to ReetuColors.energyGold.copy(alpha = 0.75f),
        0.50f to ReetuColors.energyCore,
        0.56f to ReetuColors.energyGold.copy(alpha = 0.75f),
        0.72f to ReetuColors.energyAmber.copy(alpha = 0.22f),
        1.00f to Color.Transparent,
        startX = center.x - baseR * 1.30f,
        endX = center.x + baseR * 1.30f,
    )

    val scanBrush: Brush = Brush.horizontalGradient(
        0.00f to Color.Transparent,
        0.22f to Color.White.copy(alpha = 0.05f),
        0.44f to ReetuColors.energyCore.copy(alpha = 0.42f),
        0.52f to ReetuColors.energyGold.copy(alpha = 0.32f),
        0.78f to ReetuColors.energyAmber.copy(alpha = 0.06f),
        1.00f to Color.Transparent,
        startX = center.x - baseR * 0.92f,
        endX = center.x + baseR * 0.92f,
    )

    val scanClip: Path = Path().apply {
        addOval(
            Rect(
                center.x - baseR * 0.92f,
                center.y - baseR * 0.92f,
                center.x + baseR * 0.92f,
                center.y + baseR * 0.92f,
            ),
        )
    }

    val buckets: Array<ParticleBucket>
    val pCount: Int
    val pBucket: IntArray
    val pAng: FloatArray
    val pRad: FloatArray
    val pOmega: FloatArray
    val pPhase: FloatArray

    val heroCount: Int
    val heroAng: FloatArray
    val heroRad: FloatArray
    val heroOmega: FloatArray
    val heroSize: FloatArray
    val heroPhase: FloatArray

    val circuits: List<CircuitTrace>
    val fragments: List<DigitalFragment>

    val rfPathA = Path()
    val rfPathB = Path()

    init {
        val largeW = max(baseR * 0.014f, 1.9f * density)
        val smallW = max(baseR * 0.0085f, 1.3f * density)
        val dustW = max(baseR * 0.0055f, 1.0f * density)

        val totalSpiral = if (compact) 150 else 430
        val totalDust = if (compact) 34 else 104
        val bucketCapacity = totalSpiral + 24
        val dustCapacity = totalDust + 8

        fun pointBucket(color: Color, widthPx: Float, capacity: Int): ParticleBucket =
            ParticleBucket(color, newPointPaint(color, widthPx), capacity)
        buckets = arrayOf(
            pointBucket(ReetuColors.energyCore.copy(alpha = 0.96f), largeW, bucketCapacity),
            pointBucket(ReetuColors.energyCore.copy(alpha = 0.55f), smallW, bucketCapacity),
            pointBucket(ReetuColors.energyGold.copy(alpha = 0.94f), largeW, bucketCapacity),
            pointBucket(ReetuColors.energyGold.copy(alpha = 0.58f), smallW, bucketCapacity),
            pointBucket(ReetuColors.energyAmber.copy(alpha = 0.90f), largeW, bucketCapacity),
            pointBucket(ReetuColors.energyAmber.copy(alpha = 0.55f), smallW, bucketCapacity),
            pointBucket(ReetuColors.energyEmber.copy(alpha = 0.55f), smallW, bucketCapacity),
            pointBucket(ReetuColors.energyGold.copy(alpha = 0.36f), dustW, dustCapacity),
            pointBucket(ReetuColors.energyAmber.copy(alpha = 0.34f), dustW, dustCapacity),
            pointBucket(ReetuColors.energyCore.copy(alpha = 0.38f), dustW, dustCapacity),
        )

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
                ang = rnd.nextFloat() * TWO_PI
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
            val speedJitter = if (rnd.nextFloat() < 0.12f) 0.72f else 1f
            val omega = 0.62f / (0.42f + rf) * speedJitter
            val bright = rnd.nextFloat() < 0.62f
            val bucket = when {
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
            pBucket[i] = bucket
            pAng[i] = ang
            pRad[i] = rf.coerceIn(0.08f, 0.94f)
            pOmega[i] = omega
            pPhase[i] = rnd.nextFloat() * TWO_PI
        }

        for (j in 0 until totalDust) {
            val i = totalSpiral + j
            val rf = 0.44f + rnd.nextFloat() * 0.82f
            val dir = if (rnd.nextFloat() < 0.22f) -1f else 1f
            val omega = dir * (0.16f + rnd.nextFloat() * 0.22f)
            val dustKind = rnd.nextFloat()
            pBucket[i] = when {
                dustKind < 0.38f -> 7
                dustKind < 0.76f -> 8
                else -> 9
            }
            pAng[i] = rnd.nextFloat() * TWO_PI
            pRad[i] = rf
            pOmega[i] = omega
            pPhase[i] = rnd.nextFloat() * TWO_PI
        }

        heroCount = if (compact) 8 else 22
        heroAng = FloatArray(heroCount)
        heroRad = FloatArray(heroCount)
        heroOmega = FloatArray(heroCount)
        heroSize = FloatArray(heroCount)
        heroPhase = FloatArray(heroCount)
        for (i in 0 until heroCount) {
            val rf = 0.24f + rnd.nextFloat() * 0.80f
            heroAng[i] = rnd.nextFloat() * TWO_PI
            heroRad[i] = rf
            heroOmega[i] = 0.58f / (0.40f + rf) * (if (rnd.nextFloat() < 0.2f) -0.8f else 1f)
            heroSize[i] = 0.009f + rnd.nextFloat() * 0.012f
            heroPhase[i] = rnd.nextFloat() * TWO_PI
        }

        circuits = buildList {
            val count = if (compact) 2 else 4
            for (k in 0 until count) {
                val theta = (k * (360f / count) + 22f) * PI / 180.0
                val cosT = cos(theta).toFloat()
                val sinT = sin(theta).toFloat()
                val tx = -sinT
                val ty = cosT
                val rA = baseR * 1.03f
                val rB = baseR * 1.085f
                val p0 = Offset(
                    center.x + cosT * rA - tx * baseR * 0.06f,
                    center.y + sinT * rA - ty * baseR * 0.06f,
                )
                val p1 = Offset(center.x + cosT * rB, center.y + sinT * rB)
                val p2 = Offset(p1.x + cosT * baseR * 0.055f, p1.y + sinT * baseR * 0.055f)
                val p3 = Offset(p2.x + tx * baseR * 0.075f, p2.y + ty * baseR * 0.075f)
                val p4 = Offset(p3.x + cosT * baseR * 0.04f, p3.y + sinT * baseR * 0.04f)
                val path = Path().apply {
                    moveTo(p0.x, p0.y)
                    lineTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    lineTo(p3.x, p3.y)
                    lineTo(p4.x, p4.y)
                }
                add(CircuitTrace(path, p0, p4))
            }
        }

        fragments = buildList {
            val count = if (compact) 4 else 9
            for (k in 0 until count) {
                add(
                    DigitalFragment(
                        radiusFactor = 1.06f + rnd.nextFloat() * 0.20f,
                        angleDeg = rnd.nextFloat() * 360f,
                        speedDeg = (if (rnd.nextFloat() < 0.78f) 1f else -1f) *
                            (4.5f + rnd.nextFloat() * 9f),
                        selfDeg = rnd.nextFloat() * 360f,
                        spinDeg = (if (rnd.nextBoolean()) 1f else -1f) *
                            (18f + rnd.nextFloat() * 34f),
                        sizeFactor = 0.020f + rnd.nextFloat() * 0.020f,
                        kind = k % 4,
                    ),
                )
            }
        }
    }
}

private fun buildRfPath(
    path: Path,
    c: Offset,
    r: Float,
    t: Float,
    baseFactor: Float,
    ampFactor: Float,
    ampRms: Float,
    samples: Int,
    phase: Float,
) {
    path.reset()
    for (i in 0 until samples) {
        val a = TWO_PI * i / samples
        val wave = sin(a * 7f + t * 3.1f + phase) * 0.55f +
            sin(a * 11f - t * 2.3f + 1.1f + phase) * 0.28f +
            sin(a * 3f + t * 1.4f + phase * 0.5f) * 0.17f
        val rr = (baseFactor + wave * ampFactor * ampRms) * r
        val x = c.x + cos(a) * rr
        val y = c.y + sin(a) * rr
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

internal fun DrawScope.drawGalaxyCore(
    geo: GalaxyCoreRenderer,
    state: OrbState,
    t: Float,
    rms: Float,
) {
    val c = geo.center
    val R = geo.baseR
    val d = geo.density
    val idleBreath = 0.5f + 0.5f * sin(t * 1.45f)
    val speakWave = 0.5f + 0.5f * sin(t * 8.2f)
    val rmsNorm = ((rms - 0.2f) / 0.7f).coerceIn(0f, 1f)
    val energy = when (state) {
        OrbState.IDLE -> 0.55f + 0.12f * idleBreath
        OrbState.LISTENING -> 0.72f + 0.28f * rmsNorm
        OrbState.THINKING -> 0.68f
        OrbState.ACTING -> 0.90f
        OrbState.SPEAKING -> 0.72f + 0.28f * speakWave
    }

    // 1. Molten amber deep-space halo on pure black.
    drawCircle(
        brush = geo.backdropBrush,
        radius = R * 1.36f,
        center = c,
        alpha = 0.55f + 0.45f * energy,
    )

    // 2. Soft nebula arms that follow the asymmetric spiral.
    val armCount = if (geo.compact) 2 else 3
    val armSegments = if (geo.compact) 6 else 10
    for (arm in 0 until armCount) {
        val start = geo.armStarts[arm]
        val wind = geo.armWinds[arm]
        val rMin = if (arm == 2) 0.20f else 0.16f
        val rMax = if (arm == 2) 0.66f else 0.92f
        val armWeight = when (arm) {
            0 -> 1f
            1 -> 0.72f
            else -> 0.48f
        }
        for (s in 0 until armSegments) {
            val f = (s + 0.5f) / armSegments
            val rf = rMin + (rMax - rMin) * f
            val angleDeg = (start + rf * wind + t * (0.62f / (0.42f + rf))) * (180f / PI.toFloat())
            val radius = rf * R
            val topLeft = Offset(c.x - radius, c.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            val fade = (1f - f * 0.55f) * armWeight
            drawArc(
                color = ReetuColors.energyAmber.copy(alpha = 0.055f * fade),
                startAngle = angleDeg,
                sweepAngle = 34f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = R * 0.085f * (1f - rf * 0.35f), cap = StrokeCap.Round),
            )
            drawArc(
                color = ReetuColors.energyGold.copy(alpha = 0.10f * fade),
                startAngle = angleDeg + 4f,
                sweepAngle = 22f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = R * 0.022f * (1f - rf * 0.30f), cap = StrokeCap.Round),
            )
        }
    }

    // 3. Golden-orange particle cloud (batched native drawPoints for smooth 60 fps).
    for (b in geo.buckets) b.count = 0
    for (i in 0 until geo.pCount) {
        val rad = geo.pRad[i] * (1f + 0.032f * sin(t * 0.9f + geo.pPhase[i]))
        val ang = geo.pAng[i] + t * geo.pOmega[i]
        val rr = rad * R
        val b = geo.buckets[geo.pBucket[i]]
        val idx = b.count * 2
        if (idx + 1 < b.coords.size) {
            b.coords[idx] = c.x + cos(ang) * rr
            b.coords[idx + 1] = c.y + sin(ang) * rr
            b.count++
        }
    }
    val dustAlpha = (0.72f + 0.28f * energy).coerceAtMost(1f)
    val starAlpha = (0.76f + 0.24f * energy).coerceAtMost(1f)
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        for (idx in DUST_DRAW_ORDER) {
            val b = geo.buckets[idx]
            if (b.count > 0) {
                b.paint.alpha = ((b.color.alpha * dustAlpha) * 255f).toInt().coerceIn(0, 255)
                native.drawPoints(b.coords, 0, b.count * 2, b.paint)
            }
        }
        for (idx in SPIRAL_DRAW_ORDER) {
            val b = geo.buckets[idx]
            if (b.count > 0) {
                b.paint.alpha = ((b.color.alpha * starAlpha) * 255f).toInt().coerceIn(0, 255)
                native.drawPoints(b.coords, 0, b.count * 2, b.paint)
            }
        }
    }

    // Twinkling hero stars orbiting with the galaxy.
    for (i in 0 until geo.heroCount) {
        val rad = geo.heroRad[i] * (1f + 0.03f * sin(t * 0.7f + geo.heroPhase[i]))
        val ang = geo.heroAng[i] + t * geo.heroOmega[i]
        val rr = rad * R
        val pos = Offset(c.x + cos(ang) * rr, c.y + sin(ang) * rr)
        val twinkle = 0.5f + 0.5f * sin(t * 2.3f + geo.heroPhase[i])
        val sz = geo.heroSize[i] * R
        drawCircle(
            color = ReetuColors.energyAmber,
            radius = sz * 2.9f,
            center = pos,
            alpha = 0.16f + 0.16f * twinkle,
        )
        drawCircle(
            color = ReetuColors.energyCore,
            radius = sz * 0.9f,
            center = pos,
            alpha = 0.55f + 0.45f * twinkle,
        )
    }

    // 4. Radio-frequency carrier waveform rings locked around the nucleus.
    val rfAmp = when (state) {
        OrbState.IDLE -> 0.16f + 0.05f * idleBreath
        OrbState.LISTENING -> 0.34f + 0.66f * rmsNorm
        OrbState.THINKING -> 0.30f
        OrbState.ACTING -> 0.55f
        OrbState.SPEAKING -> 0.42f + 0.58f * speakWave
    }
    val samples = if (geo.compact) 52 else 88
    buildRfPath(
        path = geo.rfPathA,
        c = c,
        r = R,
        t = t,
        baseFactor = 0.585f,
        ampFactor = 0.052f,
        ampRms = rfAmp,
        samples = samples,
        phase = 0f,
    )
    buildRfPath(
        path = geo.rfPathB,
        c = c,
        r = R,
        t = t,
        baseFactor = 0.665f,
        ampFactor = 0.030f,
        ampRms = rfAmp,
        samples = samples,
        phase = 1.9f,
    )
    drawPath(
        path = geo.rfPathA,
        color = ReetuColors.energyAmber.copy(alpha = 0.18f),
        style = Stroke(width = 5.2f * d, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    drawPath(
        path = geo.rfPathA,
        color = ReetuColors.energyGold.copy(alpha = 0.92f),
        style = Stroke(width = 1.7f * d, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    drawPath(
        path = geo.rfPathB,
        color = ReetuColors.energyAmber.copy(alpha = 0.55f),
        style = Stroke(width = 1.15f * d, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    // Expanding RF ripples.
    val rippleStrength = when (state) {
        OrbState.IDLE -> 0.16f + 0.07f * idleBreath
        OrbState.LISTENING -> 0.45f + 0.55f * rmsNorm
        OrbState.THINKING -> 0.34f
        OrbState.ACTING -> 0.65f
        OrbState.SPEAKING -> 0.45f + 0.50f * speakWave
    }
    val rippleCount = if (geo.compact) 2 else 3
    for (i in 0 until rippleCount) {
        val progress = (t * 0.22f + i / rippleCount.toFloat()) % 1f
        val radius = R * (0.64f + 0.60f * progress)
        val alpha = (1f - progress) * (1f - progress) * rippleStrength * 0.55f
        if (alpha > 0.012f) {
            drawCircle(
                color = ReetuColors.energyGold.copy(alpha = alpha),
                radius = radius,
                center = c,
                style = Stroke(width = 1.3f * d),
            )
        }
    }

    // 5. Outer holographic HUD frame.
    val outerR = 1.20f * R
    drawCircle(
        color = Color.White.copy(alpha = 0.10f),
        radius = outerR,
        center = c,
        style = Stroke(width = 1.0f * d),
    )
    val bracketRot = t * 5f
    for (k in 0 until 4) {
        drawArc(
            color = ReetuColors.energyGold.copy(alpha = 0.58f),
            startAngle = bracketRot + k * 90f + 10f,
            sweepAngle = 28f,
            useCenter = false,
            topLeft = Offset(c.x - outerR, c.y - outerR),
            size = Size(outerR * 2f, outerR * 2f),
            style = Stroke(width = 1.6f * d, cap = StrokeCap.Round),
        )
    }

    // Rotating segmented ring.
    val segR = 1.045f * R
    drawCircle(
        color = Color.White.copy(alpha = 0.08f),
        radius = segR,
        center = c,
        style = Stroke(width = 1.3f * d),
    )
    val segTL = Offset(c.x - segR, c.y - segR)
    val segSize = Size(segR * 2f, segR * 2f)
    val segRot = t * 14f
    for (k in 0 until 3) {
        val start = segRot + k * 120f
        drawArc(
            color = ReetuColors.energyGold.copy(alpha = 0.86f),
            startAngle = start,
            sweepAngle = 86f,
            useCenter = false,
            topLeft = segTL,
            size = segSize,
            style = Stroke(width = 2.1f * d, cap = StrokeCap.Round),
        )
        val rad = start * DEG_TO_RAD
        drawCircle(
            color = ReetuColors.energyCore.copy(alpha = 0.90f),
            radius = 2.0f * d,
            center = Offset(c.x + cos(rad) * segR, c.y + sin(rad) * segR),
        )
    }

    // Rotating scan-beam trail on the outer HUD ring.
    val trailR = 1.125f * R
    val trailTL = Offset(c.x - trailR, c.y - trailR)
    val trailSize = Size(trailR * 2f, trailR * 2f)
    val sweepDeg = t * 46f
    val sliverCount = if (geo.compact) 7 else 12
    for (k in 0 until sliverCount) {
        val f = 1f - k / sliverCount.toFloat()
        drawArc(
            color = ReetuColors.energyGold.copy(alpha = 0.38f * f * f),
            startAngle = sweepDeg - k * 3.1f,
            sweepAngle = 3.5f,
            useCenter = false,
            topLeft = trailTL,
            size = trailSize,
            style = Stroke(width = 2.2f * d, cap = StrokeCap.Round),
        )
    }
    val leadRad = sweepDeg * DEG_TO_RAD
    val leadPos = Offset(c.x + cos(leadRad) * trailR, c.y + sin(leadRad) * trailR)
    drawCircle(color = ReetuColors.energyGold, radius = 5.2f * d, center = leadPos, alpha = 0.32f)
    drawCircle(color = Color.White, radius = 2.2f * d, center = leadPos, alpha = 0.95f)

    // Counter-rotating mechanical tick ring.
    val tickR = 0.905f * R
    drawCircle(
        color = Color.White.copy(alpha = 0.12f),
        radius = tickR,
        center = c,
        style = Stroke(width = 1.0f * d),
    )
    val tickCount = if (geo.compact) 36 else 60
    val tickStep = 360f / tickCount
    val tickRot = -t * 7f
    for (k in 0 until tickCount) {
        val deg = tickRot + k * tickStep
        val major = if (geo.compact) k % 3 == 0 else k % 5 == 0
        val len = if (major) 0.050f * R else 0.025f * R
        val rad = deg * DEG_TO_RAD
        val dx = cos(rad)
        val dy = sin(rad)
        drawLine(
            color = if (major) {
                ReetuColors.energyGold.copy(alpha = 0.82f)
            } else {
                Color.White.copy(alpha = 0.30f)
            },
            start = Offset(c.x + dx * tickR, c.y + dy * tickR),
            end = Offset(c.x + dx * (tickR + len), c.y + dy * (tickR + len)),
            strokeWidth = if (major) 1.7f * d else 1.1f * d,
            cap = StrokeCap.Round,
        )
    }

    // Counter-rotating dashed amber ring.
    val dashR = 0.775f * R
    drawCircle(
        color = ReetuColors.energyAmber.copy(alpha = 0.10f),
        radius = dashR,
        center = c,
        style = Stroke(width = 1.2f * d),
    )
    val dashRot = -t * 24f
    for (k in 0 until 4) {
        drawArc(
            color = ReetuColors.energyAmber.copy(alpha = 0.82f),
            startAngle = dashRot + k * 90f,
            sweepAngle = 40f,
            useCenter = false,
            topLeft = Offset(c.x - dashR, c.y - dashR),
            size = Size(dashR * 2f, dashR * 2f),
            style = Stroke(width = 2.8f * d, cap = StrokeCap.Round),
        )
    }

    // Interconnected technical circuit traces.
    rotate(degrees = t * 3.6f, pivot = c) {
        for (trace in geo.circuits) {
            drawPath(
                path = trace.path,
                color = ReetuColors.energyGold.copy(alpha = 0.34f),
                style = Stroke(width = 1.25f * d, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawCircle(
                color = ReetuColors.energyCore.copy(alpha = 0.72f),
                radius = 1.8f * d,
                center = trace.nodeA,
            )
            drawCircle(
                color = ReetuColors.energyGold.copy(alpha = 0.60f),
                radius = 1.5f * d,
                center = trace.nodeB,
            )
        }
    }

    // Floating digital fragments.
    for (fr in geo.fragments) {
        val deg = fr.angleDeg + t * fr.speedDeg
        val orbit = fr.radiusFactor * R
        val rad = deg * DEG_TO_RAD
        val pos = Offset(c.x + cos(rad) * orbit, c.y + sin(rad) * orbit)
        val selfDeg = fr.selfDeg + t * fr.spinDeg
        val s = fr.sizeFactor * R
        rotate(degrees = selfDeg, pivot = pos) {
            when (fr.kind) {
                0 -> {
                    drawRect(
                        color = ReetuColors.energyGold.copy(alpha = 0.78f),
                        topLeft = Offset(pos.x - s / 2f, pos.y - s / 2f),
                        size = Size(s, s),
                        style = Stroke(width = 1.3f * d),
                    )
                    drawCircle(
                        color = ReetuColors.energyCore.copy(alpha = 0.90f),
                        radius = s * 0.16f,
                        center = pos,
                    )
                }
                1 -> {
                    drawLine(
                        color = ReetuColors.energyCore.copy(alpha = 0.62f),
                        start = Offset(pos.x - s * 0.6f, pos.y),
                        end = Offset(pos.x + s * 0.6f, pos.y),
                        strokeWidth = 1.3f * d,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = ReetuColors.energyCore.copy(alpha = 0.62f),
                        start = Offset(pos.x, pos.y - s * 0.6f),
                        end = Offset(pos.x, pos.y + s * 0.6f),
                        strokeWidth = 1.3f * d,
                        cap = StrokeCap.Round,
                    )
                }
                2 -> {
                    drawRect(
                        color = ReetuColors.energyAmber.copy(alpha = 0.85f),
                        topLeft = Offset(pos.x - s * 0.32f, pos.y - s * 0.32f),
                        size = Size(s * 0.64f, s * 0.64f),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.75f),
                        radius = s * 0.13f,
                        center = Offset(pos.x + s * 0.74f, pos.y - s * 0.18f),
                    )
                }
                else -> {
                    val p1 = Offset(pos.x - s * 0.40f, pos.y - s * 0.42f)
                    val p2 = Offset(pos.x + s * 0.30f, pos.y)
                    val p3 = Offset(pos.x - s * 0.40f, pos.y + s * 0.42f)
                    drawLine(
                        color = ReetuColors.energyGold.copy(alpha = 0.75f),
                        start = p1,
                        end = p2,
                        strokeWidth = 1.4f * d,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = ReetuColors.energyGold.copy(alpha = 0.75f),
                        start = p2,
                        end = p3,
                        strokeWidth = 1.4f * d,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }

    // Vertical holographic scan-line sweep clipped to the inner sphere.
    val scanY = sin(t * 0.85f) * 0.86f * R
    clipPath(geo.scanClip) {
        translate(top = scanY) {
            drawLine(
                brush = geo.scanBrush,
                start = Offset(c.x - 0.92f * R, c.y),
                end = Offset(c.x + 0.92f * R, c.y),
                strokeWidth = 1.5f * d,
                cap = StrokeCap.Round,
            )
        }
    }

    // 6. Blazing nucleus: lens-flare rays, plasma glow, orbital arcs, white-hot core.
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
    drawLine(
        brush = geo.flareBrush,
        start = Offset(c.x - flareLen, c.y),
        end = Offset(c.x + flareLen, c.y),
        strokeWidth = 2.0f * d,
        cap = StrokeCap.Round,
        alpha = flareAlpha,
    )
    rotate(degrees = 90f, pivot = c) {
        drawLine(
            brush = geo.flareBrush,
            start = Offset(c.x - flareLen * 0.82f, c.y),
            end = Offset(c.x + flareLen * 0.82f, c.y),
            strokeWidth = 1.6f * d,
            cap = StrokeCap.Round,
            alpha = flareAlpha * 0.80f,
        )
    }
    rotate(degrees = 45f, pivot = c) {
        drawLine(
            brush = geo.flareBrush,
            start = Offset(c.x - flareLen * 0.62f, c.y),
            end = Offset(c.x + flareLen * 0.62f, c.y),
            strokeWidth = 1.3f * d,
            cap = StrokeCap.Round,
            alpha = flareAlpha * 0.52f,
        )
    }
    rotate(degrees = -45f, pivot = c) {
        drawLine(
            brush = geo.flareBrush,
            start = Offset(c.x - flareLen * 0.62f, c.y),
            end = Offset(c.x + flareLen * 0.62f, c.y),
            strokeWidth = 1.3f * d,
            cap = StrokeCap.Round,
            alpha = flareAlpha * 0.52f,
        )
    }

    val glowAlpha = when (state) {
        OrbState.IDLE -> 0.70f + 0.12f * idleBreath
        OrbState.LISTENING -> 0.78f + 0.22f * rmsNorm
        OrbState.THINKING -> 0.66f + 0.05f * sin(t * 3.3f)
        OrbState.ACTING -> 0.98f
        OrbState.SPEAKING -> 0.78f + 0.22f * speakWave
    }.coerceIn(0f, 1f)
    drawCircle(
        brush = geo.nucleusGlowBrush,
        radius = 0.66f * R,
        center = c,
        alpha = glowAlpha,
    )

    val arcR = 0.30f * R * breath
    drawCircle(
        color = ReetuColors.energyGold.copy(alpha = 0.55f),
        radius = arcR,
        center = c,
        style = Stroke(width = 1.5f * d),
    )
    drawArc(
        color = ReetuColors.energyCore.copy(alpha = 0.90f),
        startAngle = t * 52f,
        sweepAngle = 76f,
        useCenter = false,
        topLeft = Offset(c.x - arcR, c.y - arcR),
        size = Size(arcR * 2f, arcR * 2f),
        style = Stroke(width = 2.0f * d, cap = StrokeCap.Round),
    )
    drawArc(
        color = ReetuColors.energyAmber.copy(alpha = 0.75f),
        startAngle = -t * 38f + 180f,
        sweepAngle = 58f,
        useCenter = false,
        topLeft = Offset(c.x - arcR, c.y - arcR),
        size = Size(arcR * 2f, arcR * 2f),
        style = Stroke(width = 1.5f * d, cap = StrokeCap.Round),
    )

    drawCircle(brush = geo.coreBrush, radius = 0.27f * R, center = c)
    drawCircle(
        color = Color.White,
        radius = 0.058f * R * (0.92f + 0.10f * glowAlpha),
        center = c,
        alpha = 0.85f + 0.15f * glowAlpha,
    )
}

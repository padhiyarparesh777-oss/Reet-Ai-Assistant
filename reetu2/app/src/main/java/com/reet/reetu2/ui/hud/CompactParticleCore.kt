package com.reet.reetu2.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import com.reet.reetu2.ui.theme.ReetuColors
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val COMPACT_STATIC_CLOCK = 4.2f
private const val COMPACT_CAMERA = 4.1f
private const val COMPACT_DEG_TO_RAD = 0.017453292f

/**
 * Lightweight 3D-projected particle cloud for compact [ReetuOrb] instances
 * (e.g. the 72dp About ornament). It reuses the same organically generated
 * particle field as the OpenGL HUD core and projects it with the same combined
 * X/Y/Z rotation, breathing and particle-link geometry, with no rings or
 * circular HUD overlays.
 */
@Composable
internal fun CompactParticleCore(
    state: OrbState,
    animations: Boolean,
    modifier: Modifier = Modifier,
) {
    val geometry = remember { ParticleCoreGeometryFactory.shared }
    val reaction = remember { CoreReactionModel() }
    var clock by remember { mutableFloatStateOf(COMPACT_STATIC_CLOCK) }
    var angleDeg by remember { mutableFloatStateOf(18f) }

    LaunchedEffect(animations, state) {
        if (!animations) return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val frame = reaction.step(dtRaw = dt, state = state, timeSec = clock)
                    clock += dt
                    angleDeg = (angleDeg + dt * frame.rotationSpeed * 44f) % 360f
                }
                last = now
            }
        }
    }

    Canvas(modifier = modifier) {
        val t = clock
        val frame = if (animations) reaction.current() else reaction.settleStatic(state)
        val w = size.width
        val h = size.height
        val minDim = min(w, h)
        if (minDim <= 0f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.5f
        val scalePx = minDim * 0.27f
        val unit = minDim / 260f

        val yaw = angleDeg * COMPACT_DEG_TO_RAD
        val pitch = (angleDeg * 0.55f + 22f) * COMPACT_DEG_TO_RAD
        val roll = (angleDeg * 0.31f + 12f) * COMPACT_DEG_TO_RAD
        val cy0 = cos(yaw)
        val sy0 = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        val cr = cos(roll)
        val sr = sin(roll)

        val breathe = 1f + 0.045f * sin(t * 0.82f) + 0.11f * frame.bass + 0.055f * frame.amplitude
        val turb = 0.012f + 0.028f * frame.energy + 0.055f * frame.amplitude + 0.035f * frame.bass
        val outA = FloatArray(3)
        val outB = FloatArray(3)

        fun project(x: Float, y: Float, z: Float, out: FloatArray) {
            val dx = x * breathe + turb * sin(y * 4.3f + t * 1.25f)
            val dy = y * breathe + turb * sin(z * 4.8f + t * 1.05f + 1.7f)
            val dz = z * breathe + turb * sin(x * 4.1f + t * 0.95f + 3.1f)
            // Yaw (Y), then pitch (X), then roll (Z).
            val x1 = dx * cy0 + dz * sy0
            val z1 = -dx * sy0 + dz * cy0
            val y2 = dy * cp - z1 * sp
            val z2 = dy * sp + z1 * cp
            val x3 = x1 * cr - y2 * sr
            val y3 = x1 * sr + y2 * cr
            val factor = COMPACT_CAMERA / max(0.7f, COMPACT_CAMERA - z2)
            out[0] = cx + x3 * factor * scalePx
            out[1] = cy - y3 * factor * scalePx
            out[2] = z2
        }

        val drawParticles = min(geometry.particleCount, 520)
        val linkVerts = geometry.linkVertexCountFor(drawParticles, 1f)
        val lineStroke = max(0.6f, 0.9f * unit)
        val linkBaseAlpha = (0.16f + 0.24f * frame.energy + 0.16f * frame.amplitude).coerceIn(0.08f, 0.48f)

        // Glowing interconnections first (behind the particles).
        val strideL = CoreParticleGeometry.STRIDE_LINE
        val lv = geometry.linkVertices
        var edge = 0
        while (edge < linkVerts / 2) {
            val aBase = edge * 2 * strideL
            val bBase = aBase + strideL
            project(lv[aBase], lv[aBase + 1], lv[aBase + 2], outA)
            project(lv[bBase], lv[bBase + 1], lv[bBase + 2], outB)
            val depth = ((outA[2] + outB[2]) * 0.5f + 1.2f) / 2.4f
            val alpha = linkBaseAlpha * (0.35f + 0.65f * depth.coerceIn(0f, 1f))
            if (alpha > 0.015f) {
                drawLine(
                    color = ReetuColors.energyAmber.copy(alpha = alpha),
                    start = Offset(outA[0], outA[1]),
                    end = Offset(outB[0], outB[1]),
                    strokeWidth = lineStroke,
                    cap = StrokeCap.Round,
                )
            }
            edge++
        }

        // Golden-orange nano particles with depth-based size/brightness.
        val pv = geometry.particleVertices
        val strideP = CoreParticleGeometry.STRIDE_PARTICLE
        val energyBoost = 0.85f + 0.35f * frame.energy + 0.28f * frame.amplitude
        for (i in 0 until drawParticles) {
            val base = i * strideP
            project(pv[base], pv[base + 1], pv[base + 2], outA)
            val depth = ((outA[2] + 1.25f) / 2.5f).coerceIn(0f, 1f)
            val heat = pv[base + 5].coerceIn(0f, 1f)
            val baseSize = pv[base + 3]
            val kind = pv[base + 6]
            val twinkle = 0.72f + 0.28f * sin(t * (1.4f + pv[base + 4] * 0.9f) + pv[base + 4] * 6.2831853f)
            val radius = ((0.75f + baseSize * 0.55f) * unit * energyBoost *
                (0.55f + 0.65f * depth) * twinkle).coerceIn(0.55f, minDim * 0.095f)
            val alpha = ((0.26f + 0.74f * depth) * (0.64f + 0.36f * heat) *
                (0.78f + 0.30f * frame.energy) * (0.75f + 0.25f * twinkle)).coerceIn(0.08f, 0.96f)
            val px = outA[0]
            val py = outA[1]
            if (heat > 0.72f || baseSize > 4.6f) {
                drawCircle(
                    color = rampColor(heat, alpha * 0.16f),
                    radius = radius * 2.7f,
                    center = Offset(px, py),
                )
            }
            if (kind > 1.5f) {
                val half = radius * 0.72f
                drawRect(
                    color = rampColor(heat, alpha * 0.86f),
                    topLeft = Offset(px - half, py - half),
                    size = Size(half * 2f, half * 2f),
                )
            } else {
                drawCircle(
                    color = rampColor(heat, alpha),
                    radius = radius,
                    center = Offset(px, py),
                )
            }
        }
    }
}

private fun rampColor(heat: Float, alpha: Float): Color {
    val h = heat.coerceIn(0f, 1f)
    val c = when {
        h < 0.32f -> lerp(ReetuColors.energyEmber, ReetuColors.energyAmber, h / 0.32f)
        h < 0.70f -> lerp(
            ReetuColors.energyAmber,
            ReetuColors.energyGold,
            (h - 0.32f) / 0.38f,
        )
        else -> lerp(
            ReetuColors.energyGold,
            ReetuColors.energyCore,
            ((h - 0.70f) / 0.30f) * 0.86f,
        )
    }
    return c.copy(alpha = alpha.coerceIn(0f, 1f))
}

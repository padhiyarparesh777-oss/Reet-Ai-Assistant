package com.reet.reetu2.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.ReetuColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reetu2.0 mark: the 3D Neural Particle Orbit core matching the launcher icon,
 * status glyph and floating overlay — a luminous nucleus, two tilted orbital
 * ellipses with synaptic RF nodes and a broken HUD reticle.
 */
@Composable
fun ReetuMark(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    accentColor: Color = ReetuColors.accent,
) {
    Canvas(modifier = modifier.size(size)) {
        val px = this.size.minDimension
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val stroke = (px * 0.075f).coerceAtLeast(1.2.dp.toPx())
        val secondary = ReetuColors.hudSecondary
        val hot = ReetuColors.hudPrimary

        // Soft orbital glow behind the core.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    hot.copy(alpha = 0.42f),
                    accentColor.copy(alpha = 0.16f),
                    Color.Transparent,
                ),
                center = c,
                radius = px * 0.52f,
            ),
            radius = px * 0.52f,
            center = c,
        )

        // Broken HUD outer reticle arcs.
        val reticle = px * 0.44f
        drawArc(
            color = hot.copy(alpha = 0.55f),
            startAngle = -62f,
            sweepAngle = 78f,
            useCenter = false,
            topLeft = Offset(c.x - reticle, c.y - reticle),
            size = Size(reticle * 2f, reticle * 2f),
            style = Stroke(width = stroke * 0.62f, cap = StrokeCap.Round),
        )
        drawArc(
            color = hot.copy(alpha = 0.55f),
            startAngle = 118f,
            sweepAngle = 78f,
            useCenter = false,
            topLeft = Offset(c.x - reticle, c.y - reticle),
            size = Size(reticle * 2f, reticle * 2f),
            style = Stroke(width = stroke * 0.62f, cap = StrokeCap.Round),
        )

        // Primary tilted orbit ellipse.
        val orbitW = px * 0.84f
        val orbitH = px * 0.36f
        rotate(degrees = 32f, pivot = c) {
            drawOval(
                color = hot.copy(alpha = 0.34f),
                topLeft = Offset(c.x - orbitW / 2f, c.y - orbitH / 2f),
                size = Size(orbitW, orbitH),
                style = Stroke(width = stroke * 1.6f),
            )
            drawArc(
                color = accentColor,
                startAngle = -24f,
                sweepAngle = 230f,
                useCenter = false,
                topLeft = Offset(c.x - orbitW / 2f, c.y - orbitH / 2f),
                size = Size(orbitW, orbitH),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }

        // Secondary counter-tilted orbit ellipse.
        val orbitW2 = px * 0.76f
        val orbitH2 = px * 0.30f
        rotate(degrees = -34f, pivot = c) {
            drawOval(
                color = secondary.copy(alpha = 0.30f),
                topLeft = Offset(c.x - orbitW2 / 2f, c.y - orbitH2 / 2f),
                size = Size(orbitW2, orbitH2),
                style = Stroke(width = stroke * 1.4f),
            )
            drawArc(
                color = secondary,
                startAngle = 142f,
                sweepAngle = 196f,
                useCenter = false,
                topLeft = Offset(c.x - orbitW2 / 2f, c.y - orbitH2 / 2f),
                size = Size(orbitW2, orbitH2),
                style = Stroke(width = stroke * 0.86f, cap = StrokeCap.Round),
            )
        }

        // Synaptic RF nodes riding the orbits.
        val a1 = 32.0 * PI / 180.0
        val a2 = -34.0 * PI / 180.0
        val rx1 = px * 0.40f
        val ry1 = px * 0.13f
        val node1 = Offset(
            c.x + (rx1 * cos(0.6) * cos(a1) - ry1 * sin(0.6) * sin(a1)).toFloat(),
            c.y + (rx1 * cos(0.6) * sin(a1) + ry1 * sin(0.6) * cos(a1)).toFloat(),
        )
        drawCircle(color = Color(0xFFE0F7FF), radius = px * 0.048f, center = node1)
        val rx2 = px * 0.37f
        val ry2 = px * 0.11f
        val node2 = Offset(
            c.x + (rx2 * cos(3.7) * cos(a2) - ry2 * sin(3.7) * sin(a2)).toFloat(),
            c.y + (rx2 * cos(3.7) * sin(a2) + ry2 * sin(3.7) * cos(a2)).toFloat(),
        )
        drawCircle(color = hot, radius = px * 0.040f, center = node2)

        // Luminous nucleus.
        val glowR = px * 0.24f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White,
                    ReetuColors.hudSecondary,
                    hot.copy(alpha = 0.55f),
                    Color.Transparent,
                ),
                center = c,
                radius = glowR,
            ),
            radius = glowR,
            center = c,
        )
        drawCircle(
            color = Color.White,
            radius = px * 0.072f,
            center = c,
        )
    }
}

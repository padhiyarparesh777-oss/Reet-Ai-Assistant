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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.ReetuColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reetu2.0 mark: a minimal golden galaxy core (white segmented holo-ring,
 * amber inner arcs, blazing gold nucleus) on the Obsidian Gold monochrome chrome.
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
        val radius = px * 0.43f
        val stroke = (px * 0.075f).coerceAtLeast(1.2.dp.toPx())

        // Soft amber halo behind the mark.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    ReetuColors.energyAmber.copy(alpha = 0.42f),
                    ReetuColors.energyAmber.copy(alpha = 0.10f),
                    Color.Transparent,
                ),
                center = c,
                radius = px * 0.50f,
            ),
            radius = px * 0.50f,
            center = c,
        )

        // White segmented outer holo-ring.
        drawArc(
            color = accentColor.copy(alpha = 0.95f),
            startAngle = -70f,
            sweepAngle = 205f,
            useCenter = false,
            topLeft = Offset(c.x - radius, c.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawArc(
            color = accentColor.copy(alpha = 0.50f),
            startAngle = 155f,
            sweepAngle = 75f,
            useCenter = false,
            topLeft = Offset(c.x - radius, c.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = stroke * 0.82f, cap = StrokeCap.Round),
        )

        // Amber/gold inner orbit arcs.
        val inner = radius * 0.62f
        drawArc(
            color = ReetuColors.energyAmber.copy(alpha = 0.90f),
            startAngle = 20f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(c.x - inner, c.y - inner),
            size = Size(inner * 2f, inner * 2f),
            style = Stroke(width = stroke * 0.62f, cap = StrokeCap.Round),
        )
        drawArc(
            color = ReetuColors.energyGold.copy(alpha = 0.85f),
            startAngle = 200f,
            sweepAngle = 85f,
            useCenter = false,
            topLeft = Offset(c.x - inner, c.y - inner),
            size = Size(inner * 2f, inner * 2f),
            style = Stroke(width = stroke * 0.62f, cap = StrokeCap.Round),
        )

        // Blazing nucleus with gold → amber glow.
        val glowR = px * 0.25f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    ReetuColors.energyCore,
                    ReetuColors.energyGold,
                    ReetuColors.energyAmber.copy(alpha = 0.55f),
                    Color.Transparent,
                ),
                center = c,
                radius = glowR,
            ),
            radius = glowR,
            center = c,
        )
        drawCircle(
            color = ReetuColors.energyCore,
            radius = px * 0.075f,
            center = c,
        )

        // Single satellite spark on the holo-ring.
        val sparkAngle = (-42.0 * PI / 180.0)
        drawCircle(
            color = ReetuColors.energyGold,
            radius = px * 0.055f,
            center = Offset(
                c.x + cos(sparkAngle).toFloat() * radius,
                c.y + sin(sparkAngle).toFloat() * radius,
            ),
        )
    }
}

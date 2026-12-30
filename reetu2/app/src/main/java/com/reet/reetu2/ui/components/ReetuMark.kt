package com.reet.reetu2.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.ReetuColors

/**
 * Reetu2.0 brand mark matching the launcher icon: a minimal, geometric Gemini-inspired
 * 4-point AI spark inside a single precision ring with a subtle micro-spark accent.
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
        val stroke = (px * 0.068f).coerceAtLeast(1.2.dp.toPx())
        val secondary = ReetuColors.hudGreen
        val hot = ReetuColors.hudCyan

        // Soft minimal radial aura behind the emblem.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    secondary.copy(alpha = 0.28f),
                    hot.copy(alpha = 0.12f),
                    Color.Transparent,
                ),
                center = c,
                radius = px * 0.50f,
            ),
            radius = px * 0.50f,
            center = c,
        )

        // Single clean precision ring.
        val ringR = px * 0.41f
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(hot, secondary, accentColor),
                start = Offset(c.x - ringR, c.y - ringR),
                end = Offset(c.x + ringR, c.y + ringR),
            ),
            radius = ringR,
            center = c,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )

        // Sculpted 4-point AI spark centered in the ring.
        val arm = px * 0.31f
        val waist = px * 0.065f
        val sparkPath = Path().apply {
            moveTo(c.x, c.y - arm)
            cubicTo(
                c.x + waist * 0.45f, c.y - waist,
                c.x + waist, c.y - waist * 0.45f,
                c.x + arm, c.y,
            )
            cubicTo(
                c.x + waist, c.y + waist * 0.45f,
                c.x + waist * 0.45f, c.y + waist,
                c.x, c.y + arm,
            )
            cubicTo(
                c.x - waist * 0.45f, c.y + waist,
                c.x - waist, c.y + waist * 0.45f,
                c.x - arm, c.y,
            )
            cubicTo(
                c.x - waist, c.y - waist * 0.45f,
                c.x - waist * 0.45f, c.y - waist,
                c.x, c.y - arm,
            )
            close()
        }
        drawPath(
            path = sparkPath,
            brush = Brush.linearGradient(
                colors = listOf(Color.White, Color(0xFFE6FFF4), secondary),
                start = Offset(c.x - arm, c.y - arm),
                end = Offset(c.x + arm, c.y + arm),
            ),
        )

        // Luminous inner core highlight.
        drawCircle(
            color = Color.White,
            radius = (px * 0.065f).coerceAtLeast(1.dp.toPx()),
            center = c,
        )

        // Subtle companion micro-spark at upper-right.
        val mx = c.x + px * 0.255f
        val my = c.y - px * 0.245f
        val mArm = px * 0.075f
        val mWaist = px * 0.018f
        val microSpark = Path().apply {
            moveTo(mx, my - mArm)
            cubicTo(mx + mWaist, my - mWaist, mx + mWaist, my - mWaist, mx + mArm, my)
            cubicTo(mx + mWaist, my + mWaist, mx + mWaist, my + mWaist, mx, my + mArm)
            cubicTo(mx - mWaist, my + mWaist, mx - mWaist, my + mWaist, mx - mArm, my)
            cubicTo(mx - mWaist, my - mWaist, mx - mWaist, my - mWaist, mx, my - mArm)
            close()
        }
        drawPath(path = microSpark, color = hot)
    }
}

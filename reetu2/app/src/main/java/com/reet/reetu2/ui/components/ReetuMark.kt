package com.reet.reetu2.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.ReetuColors

/** Minimal Reetu2.0 mark: concentric icy-cyan ring and core dot on AMOLED surface. */
@Composable
fun ReetuMark(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    accentColor: Color = ReetuColors.accent,
) {
    Canvas(modifier = modifier.size(size)) {
        val strokeWidth = (this.size.minDimension * 0.085f).coerceAtLeast(1.4.dp.toPx())
        val outerRadius = (this.size.minDimension - strokeWidth) / 2f
        drawCircle(
            color = ReetuColors.surface1,
            radius = outerRadius,
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.85f),
            radius = outerRadius,
            style = Stroke(width = strokeWidth),
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.25f),
            radius = outerRadius * 0.62f,
            style = Stroke(width = strokeWidth * 0.65f),
        )
        drawCircle(
            color = accentColor,
            radius = outerRadius * 0.24f,
        )
    }
}

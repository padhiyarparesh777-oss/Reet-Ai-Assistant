package com.reet.reetu2.ui.dashboard

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.ReetuColors
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Pure black AMOLED background with subtle glowing circuit traces and ambient HUD motes. */
@Composable
fun HudCircuitBackground(
    modifier: Modifier = Modifier,
) {
    val animations = LocalAnimationsEnabled.current
    val transition = rememberInfiniteTransition(label = "hudBgPulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hudBgGlow",
    )
    val phase = if (animations) pulse else 0.5f
    val dust = remember {
        val rnd = Random(202612)
        List(36) { Triple(rnd.nextFloat(), rnd.nextFloat(), 0.7f + rnd.nextFloat() * 1.4f) }
    }
    val cyan = ReetuColors.hudCyan
    val green = ReetuColors.hudGreen

    Canvas(modifier = modifier.background(Color.Black)) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.44f

        // Subtle center ambient core glow on pure black
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    cyan.copy(alpha = 0.08f + 0.03f * phase),
                    green.copy(alpha = 0.04f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = max(w, h) * 0.56f,
            ),
        )

        // Thin top/bottom circuit traces
        val traceColor = cyan.copy(alpha = 0.16f + 0.06f * phase)
        val nodeColor = green.copy(alpha = 0.42f + 0.18f * phase)
        val stroke = 1.dp.toPx()

        // Top left -> center trace
        drawLine(traceColor, Offset(w * 0.18f, 38.dp.toPx()), Offset(w * 0.34f, 38.dp.toPx()), stroke)
        drawLine(traceColor, Offset(w * 0.34f, 38.dp.toPx()), Offset(w * 0.37f, 52.dp.toPx()), stroke)
        drawCircle(nodeColor, 2.2.dp.toPx(), Offset(w * 0.37f, 52.dp.toPx()))

        // Top right -> center trace
        drawLine(traceColor, Offset(w * 0.82f, 38.dp.toPx()), Offset(w * 0.66f, 38.dp.toPx()), stroke)
        drawLine(traceColor, Offset(w * 0.66f, 38.dp.toPx()), Offset(w * 0.63f, 52.dp.toPx()), stroke)
        drawCircle(nodeColor, 2.2.dp.toPx(), Offset(w * 0.63f, 52.dp.toPx()))

        // Subtle starlight dust
        dust.forEachIndexed { idx, (fx, fy, r) ->
            val col = if (idx % 4 == 0) green else cyan
            drawCircle(
                color = col.copy(alpha = 0.08f + 0.10f * ((idx + phase) % 1f)),
                radius = r,
                center = Offset(fx * w, fy * h),
            )
        }
    }
}

/** Futuristic corner-bracketed HUD panel card. */
@Composable
fun HudPanelFrame(
    title: String,
    icon: ImageVector? = null,
    badgeText: String? = null,
    badgeColor: Color = ReetuColors.hudGreen,
    liveDot: Boolean = false,
    onHeaderClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cyan = ReetuColors.hudCyan
    val borderCol = ReetuColors.hudBorder
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ReetuColors.hudCardBg)
            .border(0.8.dp, borderCol, shape)
            .drawBehind {
                val bracket = 9.dp.toPx()
                val stroke = 1.6.dp.toPx()
                val cornerCol = cyan.copy(alpha = 0.82f)
                val w = size.width
                val h = size.height
                // Top-left bracket
                drawLine(cornerCol, Offset(0f, bracket), Offset(0f, 0f), stroke)
                drawLine(cornerCol, Offset(0f, 0f), Offset(bracket, 0f), stroke)
                // Top-right bracket
                drawLine(cornerCol, Offset(w - bracket, 0f), Offset(w, 0f), stroke)
                drawLine(cornerCol, Offset(w, 0f), Offset(w, bracket), stroke)
                // Bottom-left bracket
                drawLine(cornerCol, Offset(0f, h - bracket), Offset(0f, h), stroke)
                drawLine(cornerCol, Offset(0f, h), Offset(bracket, h), stroke)
                // Bottom-right bracket
                drawLine(cornerCol, Offset(w - bracket, h), Offset(w, h), stroke)
                drawLine(cornerCol, Offset(w, h - bracket), Offset(w, h), stroke)
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (onHeaderClick != null) Modifier.clickable(onClick = onHeaderClick)
                        else Modifier,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = cyan,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = title.uppercase(),
                    color = ReetuColors.textSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (liveDot) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(badgeColor),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (!badgeText.isNullOrBlank()) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.6.dp)
                    .background(cyan.copy(alpha = 0.22f)),
            )
            content()
        }
    }
}

/** Circular neon cyan/green arc gauge (used for Battery). */
@Composable
fun HudArcGauge(
    percent: Int?,
    centerLabel: String,
    accentColor: Color = ReetuColors.hudGreen,
    size: Dp = 64.dp,
    subIcon: ImageVector? = null,
) {
    val pct = (percent ?: 0).coerceIn(0, 100)
    val cyan = ReetuColors.hudCyan
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 5.dp.toPx()
            val pad = stroke * 0.7f
            val arcSize = Size(this.size.width - pad * 2f, this.size.height - pad * 2f)
            val topLeft = Offset(pad, pad)
            drawArc(
                color = cyan.copy(alpha = 0.16f),
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (percent != null && pct > 0) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(cyan, accentColor, cyan)),
                    startAngle = 135f,
                    sweepAngle = 270f * (pct / 100f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                color = ReetuColors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            if (subIcon != null) {
                Icon(
                    imageVector = subIcon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

/** Segmented HUD energy bar (used for RAM, Storage, and CPU cores). */
@Composable
fun HudSegmentedBar(
    percent: Int,
    segments: Int = 18,
    height: Dp = 7.dp,
    fillColorStart: Color = ReetuColors.hudCyan,
    fillColorEnd: Color = ReetuColors.hudGreen,
    modifier: Modifier = Modifier,
) {
    val clamped = percent.coerceIn(0, 100)
    val litCount = ((clamped / 100f) * segments).toInt().coerceIn(0, segments)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val gap = 2.dp.toPx()
        val segW = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(1.5f)
        for (i in 0 until segments) {
            val x = i * (segW + gap)
            val lit = i < litCount
            val frac = if (segments > 1) i.toFloat() / (segments - 1) else 0f
            val color = if (lit) {
                Color(
                    red = fillColorStart.red + (fillColorEnd.red - fillColorStart.red) * frac,
                    green = fillColorStart.green + (fillColorEnd.green - fillColorStart.green) * frac,
                    blue = fillColorStart.blue + (fillColorEnd.blue - fillColorStart.blue) * frac,
                    alpha = 0.95f,
                )
            } else {
                fillColorStart.copy(alpha = 0.14f)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
            )
        }
    }
}

/** Live scrolling HUD sparkline / area chart for Network Traffic and CPU load. */
@Composable
fun HudLiveLineGraph(
    primarySeries: List<Float>,
    secondarySeries: List<Float> = emptyList(),
    maxScale: Float = 100f,
    primaryColor: Color = ReetuColors.hudGreen,
    secondaryColor: Color = ReetuColors.hudCyan,
    height: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Subtle grid lines
        val gridCol = secondaryColor.copy(alpha = 0.13f)
        for (row in 0..2) {
            val y = (row / 2f) * (h - 2f) + 1f
            drawLine(gridCol, Offset(0f, y), Offset(w, y), strokeWidth = 0.7.dp.toPx())
        }

        val effectiveMax = max(maxScale, 1f)
        fun drawSeries(values: List<Float>, strokeCol: Color, fillArea: Boolean) {
            if (values.size < 2) {
                val y = h - 2.dp.toPx()
                drawLine(strokeCol.copy(alpha = 0.45f), Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                return
            }
            val linePath = Path()
            val areaPath = Path()
            val stepX = w / (values.size - 1).coerceAtLeast(1)
            values.forEachIndexed { idx, v ->
                val x = idx * stepX
                val norm = (v / effectiveMax).coerceIn(0f, 1f)
                val y = h - norm * (h - 4.dp.toPx()) - 2.dp.toPx()
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    areaPath.moveTo(x, h)
                    areaPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    areaPath.lineTo(x, y)
                }
                if (idx == values.lastIndex) {
                    areaPath.lineTo(x, h)
                    areaPath.close()
                }
            }
            if (fillArea) {
                drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(strokeCol.copy(alpha = 0.28f), Color.Transparent),
                    ),
                )
            }
            drawPath(
                path = linePath,
                color = strokeCol,
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        if (secondarySeries.isNotEmpty()) {
            drawSeries(secondarySeries, secondaryColor, fillArea = false)
        }
        drawSeries(primarySeries, primaryColor, fillArea = true)
    }
}

/** Mini rotating radar sweep ornament matching the Time & System panel. */
@Composable
fun HudRadarGraphic(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val animations = LocalAnimationsEnabled.current
    val transition = rememberInfiniteTransition(label = "hudRadar")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hudRadarSweep",
    )
    val deg = if (animations) sweep else 45f
    val cyan = ReetuColors.hudCyan
    val green = ReetuColors.hudGreen

    Canvas(modifier = modifier.size(size)) {
        val r = min(this.size.width, this.size.height) * 0.46f
        val c = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
        drawCircle(cyan.copy(alpha = 0.24f), r, c, style = Stroke(0.9.dp.toPx()))
        drawCircle(cyan.copy(alpha = 0.18f), r * 0.65f, c, style = Stroke(0.8.dp.toPx()))
        drawCircle(green.copy(alpha = 0.35f), r * 0.28f, c, style = Stroke(0.8.dp.toPx()))
        drawLine(cyan.copy(alpha = 0.18f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 0.7.dp.toPx())
        drawLine(cyan.copy(alpha = 0.18f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 0.7.dp.toPx())
        rotate(degrees = deg, pivot = c) {
            drawArc(
                brush = Brush.sweepGradient(
                    0.0f to Color.Transparent,
                    0.18f to green.copy(alpha = 0.40f),
                    0.22f to Color.Transparent,
                ),
                startAngle = 0f,
                sweepAngle = 75f,
                useCenter = true,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(r * 2f, r * 2f),
            )
            val rad = 0.017453292f * 75f
            drawLine(green.copy(alpha = 0.85f), c, Offset(c.x + cos(rad) * r, c.y + sin(rad) * r), 1.2.dp.toPx())
        }
    }
}

/** Sharp futuristic hexagonal R brand mark for the REET AI header. */
@Composable
fun HudHexMark(size: Dp = 28.dp, modifier: Modifier = Modifier) {
    val cyan = ReetuColors.hudCyan
    val green = ReetuColors.hudGreen
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = min(w, h) * 0.44f
        val hex = Path()
        for (i in 0 until 6) {
            val ang = (i * 60f - 90f) * 0.017453292f
            val px = cx + cos(ang) * r
            val py = cy + sin(ang) * r
            if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
        }
        hex.close()
        drawPath(
            path = hex,
            brush = Brush.linearGradient(listOf(cyan, green)),
            style = Stroke(width = 1.8.dp.toPx()),
        )
        // Inner R circuit core lines
        val innerR = r * 0.45f
        drawCircle(green.copy(alpha = 0.9f), innerR * 0.35f, Offset(cx, cy))
        drawLine(cyan, Offset(cx - innerR, cy + innerR * 0.8f), Offset(cx - innerR, cy - innerR * 0.8f), 1.6.dp.toPx())
        drawLine(cyan, Offset(cx - innerR, cy - innerR * 0.8f), Offset(cx + innerR * 0.65f, cy - innerR * 0.4f), 1.6.dp.toPx())
        drawLine(green, Offset(cx + innerR * 0.65f, cy - innerR * 0.4f), Offset(cx - innerR * 0.2f, cy + innerR * 0.1f), 1.6.dp.toPx())
        drawLine(green, Offset(cx - innerR * 0.1f, cy + innerR * 0.1f), Offset(cx + innerR * 0.8f, cy + innerR * 0.85f), 1.6.dp.toPx())
    }
}

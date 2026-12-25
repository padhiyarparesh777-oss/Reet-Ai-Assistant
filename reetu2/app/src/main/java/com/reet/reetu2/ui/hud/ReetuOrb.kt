package com.reet.reetu2.ui.hud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.ReetuColors
import androidx.core.content.ContextCompat
import com.reet.reetu2.ui.theme.ReetuMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ReetuOrb(
    state: OrbState,
    modifier: Modifier = Modifier,
    orbSize: Dp = 176.dp,
    rmsLevel: Float = 0f,
    actingStepTick: Int = 0,
    onClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var powerSaveMode by remember { mutableStateOf(isPowerSaveMode(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                powerSaveMode = isPowerSaveMode(context)
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val rawAnimations = LocalAnimationsEnabled.current
    // Keep the idle orb static in Battery Saver, matching the overlay service behaviour.
    val animations = rawAnimations && !(state == OrbState.IDLE && powerSaveMode)
    val boxSize = orbSize * 1.36f // 176dp orb inside ~240dp halo box

    val clampedRms by animateFloatAsState(
        targetValue = (0.2f + 0.7f * rmsLevel.coerceIn(0f, 1f)).coerceIn(0.2f, 0.9f),
        animationSpec = tween(durationMillis = if (animations) 110 else 0),
        label = "orbRms",
    )

    val actingPop = remember { Animatable(1f) }
    LaunchedEffect(state, actingStepTick, animations) {
        if (state == OrbState.ACTING && animations) {
            actingPop.snapTo(1f)
            actingPop.animateTo(1.06f, tween(90, easing = FastOutSlowInEasing))
            actingPop.animateTo(1f, tween(90, easing = FastOutSlowInEasing))
        } else {
            actingPop.snapTo(1f)
        }
    }

    val idlePulse: Float
    val idleHaloAlpha: Float
    val listeningExpand: Float
    val thinkingAngle: Float
    val speakingPhase: Float

    if (animations) {
        val infinite = rememberInfiniteTransition(label = "orb")
        idlePulse = if (state == OrbState.IDLE) {
            val v by infinite.animateFloat(
                initialValue = 0.96f,
                targetValue = 1.00f,
                animationSpec = infiniteRepeatable(
                    animation = tween(ReetuMotion.idlePulseMs, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "idleScale",
            )
            v
        } else {
            1f
        }
        idleHaloAlpha = if (state == OrbState.IDLE) {
            val v by infinite.animateFloat(
                initialValue = 0.10f,
                targetValue = 0.18f,
                animationSpec = infiniteRepeatable(
                    animation = tween(ReetuMotion.idlePulseMs, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "idleHalo",
            )
            v
        } else {
            0.12f
        }
        listeningExpand = if (state == OrbState.LISTENING) {
            val v by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(ReetuMotion.listeningPulseMs, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "listenExpand",
            )
            v
        } else {
            0f
        }
        thinkingAngle = if (state == OrbState.THINKING) {
            val v by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(ReetuMotion.thinkingRevMs, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "thinkRot",
            )
            v
        } else {
            0f
        }
        speakingPhase = if (state == OrbState.SPEAKING) {
            val v by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(ReetuMotion.speakingTickMs, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "speakTick",
            )
            v
        } else {
            0f
        }
    } else {
        idlePulse = 1f
        idleHaloAlpha = 0.12f
        listeningExpand = 0.35f
        thinkingAngle = 45f
        speakingPhase = 0.5f
    }

    val cd = when (state) {
        OrbState.IDLE -> "Reetu, idle. Double tap to talk."
        OrbState.LISTENING -> "Reetu, listening. Double tap to stop."
        OrbState.THINKING -> "Reetu, thinking. Double tap to cancel."
        OrbState.ACTING -> "Reetu, executing command."
        OrbState.SPEAKING -> "Reetu, speaking. Double tap to stop."
    }

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(boxSize)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = cd
                if (onClick != null) role = Role.Button
            }
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick,
                        )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = (orbSize.toPx() / 2f)
            val scale = when (state) {
                OrbState.IDLE -> idlePulse
                OrbState.ACTING -> actingPop.value
                else -> 1f
            }
            val r = baseRadius * scale

            // 1. Subtle outer halo (radial glow limited strictly to the orb).
            val haloAlpha = when (state) {
                OrbState.IDLE -> idleHaloAlpha
                OrbState.LISTENING -> 0.12f + 0.14f * clampedRms
                OrbState.THINKING -> 0.08f
                OrbState.ACTING -> 0.22f
                OrbState.SPEAKING -> 0.16f + 0.10f * speakingPhase
            }
            val haloRadius = r * 1.32f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ReetuColors.accent.copy(alpha = haloAlpha),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                center = center,
            )

            // 2. Solid surface1 core + state-reactive inner core glow.
            drawCircle(
                color = ReetuColors.surface1,
                radius = r,
                center = center,
            )
            val coreGlowAlpha = when (state) {
                OrbState.IDLE -> 0.08f
                OrbState.LISTENING -> clampedRms * 0.42f
                OrbState.THINKING -> 0.04f
                OrbState.ACTING -> 0.24f
                OrbState.SPEAKING -> 0.35f + 0.20f * speakingPhase
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ReetuColors.accent.copy(alpha = coreGlowAlpha),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = r * 0.85f,
                ),
                radius = r * 0.85f,
                center = center,
            )

            // 3. State-specific outer ring / arcs / radial ticks.
            when (state) {
                OrbState.IDLE -> {
                    drawCircle(
                        color = ReetuColors.accent.copy(alpha = 0.45f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    drawCircle(
                        color = ReetuColors.accent.copy(alpha = 0.18f),
                        radius = r * 0.56f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    drawCircle(
                        color = ReetuColors.accent.copy(alpha = 0.55f),
                        radius = 4.dp.toPx(),
                        center = center,
                    )
                }

                OrbState.LISTENING -> {
                    // Expanding outer wave ring 1.0 -> 1.14
                    val expandRadius = r * (1f + 0.14f * listeningExpand)
                    val expandAlpha = (1f - listeningExpand) * 0.55f
                    if (expandAlpha > 0.02f) {
                        drawCircle(
                            color = ReetuColors.accent.copy(alpha = expandAlpha),
                            radius = expandRadius,
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }
                    // Crisp active ring
                    drawCircle(
                        color = ReetuColors.accent.copy(alpha = 0.92f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    // Inner RMS reactivity ring
                    drawCircle(
                        color = ReetuColors.accent.copy(alpha = 0.35f + 0.35f * clampedRms),
                        radius = r * (0.42f + 0.24f * clampedRms),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }

                OrbState.THINKING -> {
                    // Dimmed track ring + two opposing 90-degree counter-rotating arcs
                    drawCircle(
                        color = ReetuColors.hairline,
                        radius = r,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    val arcTopLeft = Offset(center.x - r, center.y - r)
                    val arcSize = Size(r * 2f, r * 2f)
                    val stroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(
                        color = ReetuColors.accent.copy(alpha = 0.85f),
                        startAngle = thinkingAngle,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = stroke,
                    )
                    drawArc(
                        color = ReetuColors.accent.copy(alpha = 0.55f),
                        startAngle = -thinkingAngle + 180f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = stroke,
                    )
                }

                OrbState.ACTING -> {
                    drawCircle(
                        color = ReetuColors.accent,
                        radius = r,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    val innerR = r * 0.72f
                    drawArc(
                        color = ReetuColors.accent.copy(alpha = 0.5f),
                        startAngle = -140f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(center.x - innerR, center.y - innerR),
                        size = Size(innerR * 2f, innerR * 2f),
                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawCircle(
                        color = ReetuColors.accent,
                        radius = 5.dp.toPx(),
                        center = center,
                    )
                }

                OrbState.SPEAKING -> {
                    drawCircle(
                        color = ReetuColors.accent.copy(alpha = 0.78f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                    // 7 radial ticks along the lower arc (36 deg .. 144 deg)
                    val tickCount = 7
                    val startDeg = 36f
                    val stepDeg = 18f
                    val minTick = 5.dp.toPx()
                    val maxTick = 15.dp.toPx()
                    for (i in 0 until tickCount) {
                        val deg = startDeg + i * stepDeg
                        val rad = deg * (PI / 180.0)
                        val waveWeight = if (i % 2 == 0) speakingPhase else (1f - speakingPhase)
                        val envelope = 1f - kotlin.math.abs(i - (tickCount - 1) / 2f) / 4f
                        val len = minTick + (maxTick - minTick) * waveWeight * envelope
                        val innerStart = r + 5.dp.toPx()
                        val sx = center.x + (innerStart * cos(rad)).toFloat()
                        val sy = center.y + (innerStart * sin(rad)).toFloat()
                        val ex = center.x + ((innerStart + len) * cos(rad)).toFloat()
                        val ey = center.y + ((innerStart + len) * sin(rad)).toFloat()
                        drawLine(
                            color = ReetuColors.accent.copy(alpha = 0.88f),
                            start = Offset(sx, sy),
                            end = Offset(ex, ey),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

private fun isPowerSaveMode(context: Context): Boolean = runCatching {
    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
}.getOrDefault(false)

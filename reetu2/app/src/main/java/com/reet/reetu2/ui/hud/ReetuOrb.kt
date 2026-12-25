package com.reet.reetu2.ui.hud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import kotlinx.coroutines.isActive

/** Deterministic still-frame clock used when animations are disabled or Battery Saver is on. */
private const val STATIC_CLOCK = 4.2f

/**
 * Reetu2.0 Obsidian Gold hero core.
 *
 * A smooth, fully procedural holographic galaxy rendered with Compose Canvas:
 * unbalanced golden-orange spiral particles, RF carrier waveform rings,
 * counter-rotating HUD rings, circuit traces, floating fragments, scanning
 * sweep and a blazing white-hot nucleus. One frame clock drives every layer so
 * the animation keeps 60 fps and reacts to [OrbState] and [rmsLevel].
 */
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
    // Keep the idle core static in Battery Saver, matching the overlay service behaviour.
    val animations = rawAnimations && !(state == OrbState.IDLE && powerSaveMode)
    val boxSize = orbSize * 1.36f // 176dp core inside a ~240dp hologram stage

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

    val density = LocalDensity.current
    val orbPx = with(density) { orbSize.toPx() }
    val boxPx = orbPx * 1.36f
    val compact = orbSize < 110.dp
    val renderer = remember(boxPx, orbPx, density.density, compact) {
        GalaxyCoreRenderer(
            boxPx = boxPx,
            baseRadiusPx = orbPx / 2f,
            density = density.density,
            compact = compact,
        )
    }

    val currentState by rememberUpdatedState(state)
    val currentRms by rememberUpdatedState(clampedRms)
    var clock by remember { mutableFloatStateOf(STATIC_CLOCK) }
    LaunchedEffect(animations) {
        if (!animations) {
            clock = STATIC_CLOCK
            return@LaunchedEffect
        }
        var lastFrame = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (lastFrame != 0L) {
                    val dt = ((now - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val speed = when (currentState) {
                        OrbState.IDLE -> 0.55f
                        OrbState.LISTENING -> 1.15f + 0.45f * currentRms
                        OrbState.THINKING -> 1.90f
                        OrbState.ACTING -> 1.65f
                        OrbState.SPEAKING -> 0.95f + 0.25f * currentRms
                    }
                    clock += dt * speed
                }
                lastFrame = now
            }
        }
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
            val t = clock
            val pop = actingPop.value
            scale(scaleX = pop, scaleY = pop, pivot = renderer.center) {
                drawGalaxyCore(renderer, state, t, clampedRms)
            }
        }
    }
}

private fun isPowerSaveMode(context: Context): Boolean = runCatching {
    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
}.getOrDefault(false)

package com.reet.reetu2.ui.hud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.ReetuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val JARVIS_GL_TIMEOUT_MS = 2_000L

/**
 * Central REET AI 3D Energy Core with OpenGL ES 3.0 RF particle/orbital renderer,
 * Canvas 3D fallback, and outer precision rotating HUD reticle rings.
 */
@Composable
fun JarvisEnergyCore(
    state: OrbState,
    orbSize: Dp,
    rmsLevel: Float = 0f,
    actingStepTick: Int = 0,
    themeMix: Float = ReetuColors.cyberThemeMix,
    agentLabel: String = ReetuColors.activeAgent.displayName,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var powerSaveMode by remember { mutableStateOf(isPowerSaveActive(context)) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                powerSaveMode = isPowerSaveActive(context)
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
    val animations = rawAnimations && !(state == OrbState.IDLE && powerSaveMode)
    val useGl = orbSize >= 100.dp
    var glReady by remember { mutableStateOf(false) }
    var glTimedOut by remember { mutableStateOf(false) }
    var lifecycleResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> lifecycleResumed = true
                Lifecycle.Event.ON_PAUSE -> lifecycleResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (useGl && !glTimedOut) {
        LaunchedEffect(useGl, lifecycleResumed, glReady) {
            if (lifecycleResumed && !glReady) {
                delay(JARVIS_GL_TIMEOUT_MS)
                if (!glReady) glTimedOut = true
            }
        }
    }

    val cd = when (state) {
        OrbState.IDLE -> "$agentLabel neural orbit ready. Tap to talk."
        OrbState.LISTENING -> "$agentLabel listening. Tap to stop."
        OrbState.THINKING -> "$agentLabel thinking. Tap to cancel."
        OrbState.ANALYZING_SCREEN -> "$agentLabel processing screen. Tap to cancel."
        OrbState.ACTING -> "$agentLabel executing action."
        OrbState.SPEAKING -> "$agentLabel speaking. Tap to stop."
        OrbState.SUCCESS -> "$agentLabel task complete. Tap to talk."
        OrbState.ERROR -> "$agentLabel needs attention. Tap to retry."
    }

    val interactionSource = remember { MutableInteractionSource() }
    val boxModifier = if (onClick != null) {
        modifier
            .size(orbSize)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = cd
                role = Role.Button
            }
    } else {
        modifier.size(orbSize)
    }

    Box(modifier = boxModifier, contentAlignment = Alignment.Center) {
        // Subtle radial micro-tick halo underneath the transparent GL neural orbit (zero solid circles)
        JarvisCoreReticleOverlay(
            state = state,
            rmsLevel = rmsLevel,
            animations = animations,
            modifier = Modifier.fillMaxSize(),
        )

        // Transparent 3D OpenGL ES 3.0 RF Neural Orbit particle system
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (useGl && !glTimedOut) {
                var glView by remember { mutableStateOf<CoreTextureView?>(null) }
                AndroidView(
                    factory = { ctx ->
                        CoreTextureView(ctx, JarvisCoreGlRenderer()).also { view ->
                            glView = view
                            view.onFirstFrame = { if (!glTimedOut) glReady = true }
                            view.onRenderFailure = {
                                glReady = false
                                glTimedOut = true
                            }
                            view.update(state, rmsLevel, animations, themeMix)
                            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                view.onResume()
                            }
                        }
                    },
                    update = { view ->
                        glView = view
                        view.onFirstFrame = { if (!glTimedOut) glReady = true }
                        view.onRenderFailure = {
                            glReady = false
                            glTimedOut = true
                        }
                        view.update(state, rmsLevel, animations, themeMix)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                DisposableEffect(lifecycleOwner, glView) {
                    val target = glView
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> target?.onResume()
                            Lifecycle.Event.ON_PAUSE -> target?.onPause()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        target?.onPause()
                    }
                }
                var lastPulseTick by remember { mutableIntStateOf(actingStepTick) }
                LaunchedEffect(actingStepTick) {
                    if (actingStepTick > lastPulseTick) glView?.pulse()
                    lastPulseTick = actingStepTick
                }
            }

            if (!useGl || glTimedOut) {
                JarvisCompactCore(
                    state = state,
                    rmsLevel = rmsLevel,
                    animations = animations,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (onClick != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    ),
            )
        }
    }
}

@Composable
private fun JarvisCoreReticleOverlay(
    state: OrbState,
    rmsLevel: Float,
    animations: Boolean,
    modifier: Modifier = Modifier,
) {
    var phaseDeg by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animations, state) {
        if (!animations) return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val mult = when (state) {
                        OrbState.LISTENING -> 2.1f
                        OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING -> 2.7f
                        OrbState.SPEAKING -> 1.8f
                        else -> 0.55f
                    }
                    phaseDeg = (phaseDeg + dt * 22f * mult) % 360f
                }
                last = now
            }
        }
    }

    val cyan = ReetuColors.hudCyan
    val green = ReetuColors.hudGreen
    val amber = ReetuColors.hudAmber
    val rms = rmsLevel.coerceIn(0f, 1f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val minDim = min(w, h)
        if (minDim <= 0f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.5f
        val center = Offset(cx, cy)
        val rOuter = minDim * 0.485f
        val rMid = minDim * 0.445f
        val rInner = minDim * 0.405f
        val accentBoost = when (state) {
            OrbState.LISTENING, OrbState.SPEAKING -> 0.25f + 0.35f * rms
            OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING -> 0.28f
            OrbState.ERROR -> 0.3f
            else -> 0f
        }

        // Soft emerald-cyan center halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    green.copy(alpha = (0.14f + accentBoost * 0.4f).coerceIn(0f, 0.42f)),
                    cyan.copy(alpha = (0.06f + accentBoost * 0.2f).coerceIn(0f, 0.22f)),
                    Color.Transparent,
                ),
                center = center,
                radius = rOuter,
            ),
            radius = rOuter,
            center = center,
        )

        // Delicate organic varying-length radial frequency ticks (no heavy geometric ring)
        rotate(degrees = phaseDeg * 0.42f, pivot = center) {
            val tickCount = 64
            for (i in 0 until tickCount) {
                if (i % 8 == 5 || i % 11 == 3) continue
                val ang = i * (360f / tickCount) * 0.017453292f
                val wave = sin(i * 0.9f + phaseDeg * 0.03f)
                val major = i % 8 == 0
                val inner = rOuter - (if (major) 7.dp.toPx() else (2.0f + 1.8f * abs(wave)).dp.toPx())
                val tickCol = when {
                    state == OrbState.ERROR && major -> Color(0xFFFF5A52)
                    major -> green.copy(alpha = 0.56f + accentBoost * 0.42f)
                    else -> cyan.copy(alpha = 0.22f + accentBoost * 0.26f)
                }
                drawLine(
                    color = tickCol,
                    start = Offset(cx + cos(ang) * inner, cy + sin(ang) * inner),
                    end = Offset(cx + cos(ang) * rOuter, cy + sin(ang) * rOuter),
                    strokeWidth = if (major) 1.3.dp.toPx() else 0.75.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        // Subtle drifting outer energy micro-nodes at asymmetric radii (no solid circle borders)
        rotate(degrees = -phaseDeg * 0.75f, pivot = center) {
            val nodeAngles = floatArrayOf(18f, 74f, 138f, 206f, 268f, 326f)
            nodeAngles.forEachIndexed { idx, deg ->
                val rad = deg * 0.017453292f
                val rNode = (if (idx % 2 == 0) rMid else rInner) + sin(phaseDeg * 0.04f + idx) * 4.dp.toPx()
                val nodeCol = if (state == OrbState.THINKING || state == OrbState.ACTING) amber else cyan
                drawCircle(
                    color = nodeCol.copy(alpha = (0.35f + accentBoost * 0.45f).coerceIn(0.2f, 0.85f)),
                    radius = if (idx % 2 == 0) 2.2.dp.toPx() else 1.5.dp.toPx(),
                    center = Offset(cx + cos(rad) * rNode, cy + sin(rad) * rNode),
                )
            }
        }

        // Minimal hairline axis markers far outside the core
        val tickReach = rOuter + 5.dp.toPx()
        val gap = rOuter - 2.dp.toPx()
        val crossCol = cyan.copy(alpha = 0.20f)
        drawLine(crossCol, Offset(cx - tickReach, cy), Offset(cx - gap, cy), strokeWidth = 0.9.dp.toPx())
        drawLine(crossCol, Offset(cx + gap, cy), Offset(cx + tickReach, cy), strokeWidth = 0.9.dp.toPx())
        drawLine(crossCol, Offset(cx, cy - tickReach), Offset(cx, cy - gap), strokeWidth = 0.9.dp.toPx())
        drawLine(crossCol, Offset(cx, cy + gap), Offset(cx, cy + tickReach), strokeWidth = 0.9.dp.toPx())
    }
}

/**
 * Lightweight 3D-projected Canvas fallback rendering the organic RF neural orbit
 * dynamically in the active agent's colors (Pink/Magenta for REET, Cyan/Emerald for JARVIS).
 */
@Composable
internal fun JarvisCompactCore(
    state: OrbState,
    rmsLevel: Float = 0f,
    animations: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val geometry = remember { JarvisCoreGeometryFactory.shared }
    val reaction = remember { CoreReactionModel() }
    var clock by remember { mutableFloatStateOf(4.2f) }
    var angleDeg by remember { mutableFloatStateOf(18f) }

    LaunchedEffect(animations, state) {
        if (!animations) return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val frame = reaction.step(
                        dtRaw = dt,
                        state = state,
                        micRms = rmsLevel,
                        timeSec = clock,
                    )
                    clock += dt
                    angleDeg = (angleDeg + dt * frame.rotationSpeed * 46f) % 360f
                }
                last = now
            }
        }
    }

    val cyan = ReetuColors.hudCyan
    val green = ReetuColors.hudGreen
    val mint = ReetuColors.energyCore

    Canvas(modifier = modifier) {
        val t = clock
        val frame = if (animations) reaction.current() else reaction.settleStatic(state)
        val w = size.width
        val h = size.height
        val minDim = min(w, h)
        if (minDim <= 0f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.5f
        val scalePx = minDim * 0.28f
        val unit = minDim / 260f

        val yaw = angleDeg * 0.017453292f
        val pitch = (angleDeg * 0.55f + 22f) * 0.017453292f
        val roll = (angleDeg * 0.31f + 12f) * 0.017453292f
        val cy0 = cos(yaw); val sy0 = sin(yaw)
        val cp = cos(pitch); val sp = sin(pitch)
        val cr = cos(roll); val sr = sin(roll)

        val breathe = 1f + 0.04f * sin(t * 0.9f) + 0.13f * frame.bass + 0.07f * frame.amplitude
        val turb = 0.012f + 0.025f * frame.energy + 0.05f * frame.amplitude + 0.05f * frame.patternFactor
        val outA = FloatArray(3)
        val outB = FloatArray(3)

        fun project(x: Float, y: Float, z: Float, out: FloatArray) {
            val dx = x * breathe + turb * sin(y * 4.6f + t * 1.4f)
            val dy = y * breathe + turb * sin(z * 4.9f + t * 1.2f + 1.5f)
            val dz = z * breathe + turb * cos(x * 4.4f - t * 1.1f + 2.7f)
            val x1 = dx * cy0 + dz * sy0
            val z1 = -dx * sy0 + dz * cy0
            val y2 = dy * cp - z1 * sp
            val z2 = dy * sp + z1 * cp
            val x3 = x1 * cr - y2 * sr
            val y3 = x1 * sr + y2 * cr
            val factor = 4.25f / max(0.7f, 4.25f - z2)
            out[0] = cx + x3 * factor * scalePx
            out[1] = cy - y3 * factor * scalePx
            out[2] = z2
        }

        val drawParticles = min(geometry.particleCount, 580)
        val linkVerts = geometry.linkVertexCountFor(drawParticles, 1f)
        val lineStroke = max(0.6f, 0.9f * unit)
        val linkBaseAlpha = (0.16f + 0.24f * frame.energy + 0.18f * frame.amplitude).coerceIn(0.08f, 0.50f)

        val strideL = JarvisCoreGeometry.STRIDE_LINE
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
                    color = cyan.copy(alpha = alpha),
                    start = Offset(outA[0], outA[1]),
                    end = Offset(outB[0], outB[1]),
                    strokeWidth = lineStroke,
                    cap = StrokeCap.Round,
                )
            }
            edge++
        }

        val pv = geometry.particleVertices
        val strideP = JarvisCoreGeometry.STRIDE_PARTICLE
        val energyBoost = 0.88f + 0.36f * frame.energy + 0.28f * frame.amplitude
        for (i in 0 until drawParticles) {
            val base = i * strideP
            project(pv[base], pv[base + 1], pv[base + 2], outA)
            val depth = ((outA[2] + 1.25f) / 2.5f).coerceIn(0f, 1f)
            val heat = pv[base + 5].coerceIn(0f, 1f)
            val baseSize = pv[base + 3]
            val twinkle = 0.72f + 0.28f * sin(t * (1.5f + pv[base + 4]) + pv[base + 4] * 6.2831853f)
            val radius = ((0.75f + baseSize * 0.52f) * unit * energyBoost *
                (0.55f + 0.65f * depth) * twinkle).coerceIn(0.55f, minDim * 0.09f)
            val alpha = ((0.28f + 0.72f * depth) * (0.65f + 0.35f * heat) *
                (0.80f + 0.30f * frame.energy) * (0.75f + 0.25f * twinkle)).coerceIn(0.08f, 0.96f)
            val col = when {
                heat < 0.45f -> cyan
                heat < 0.80f -> lerp(cyan, green, (heat - 0.45f) / 0.35f)
                else -> lerp(green, mint, (heat - 0.80f) / 0.20f)
            }
            if (heat > 0.76f) {
                drawCircle(
                    color = green.copy(alpha = alpha * 0.16f),
                    radius = radius * 2.6f,
                    center = Offset(outA[0], outA[1]),
                )
            }
            drawCircle(
                color = col.copy(alpha = alpha),
                radius = radius,
                center = Offset(outA[0], outA[1]),
            )
        }
    }
}

private fun isPowerSaveActive(context: Context): Boolean = runCatching {
    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
}.getOrDefault(false)

package com.reet.reetu2.ui.hud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.delay

private val COMPACT_GL_THRESHOLD = 110.dp

/**
 * Reetu2.0 hero core.
 *
 * On the Home HUD this hosts a native OpenGL ES 3.0 TextureView renderer with thousands of
 * golden-orange nano particles, glowing interconnections, flowing filaments and
 * holographic shards rotating through full 360° 3D space and reacting to live
 * audio energy. Small instances (for example the About screen) use a matching
 * lightweight 3D-projected particle canvas to avoid an extra GL surface.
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
    val lifecycleOwner = LocalLifecycleOwner.current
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
    // Keep the idle core still in Battery Saver, matching the overlay service.
    val animations = rawAnimations && !(state == OrbState.IDLE && powerSaveMode)
    val cd = when (state) {
        OrbState.IDLE -> "Reetu, idle. Tap to talk."
        OrbState.LISTENING -> "Reetu, listening. Tap to stop."
        OrbState.THINKING -> "Reetu, thinking. Tap to cancel."
        OrbState.ANALYZING_SCREEN -> "Reetu, analyzing screen. Tap to cancel."
        OrbState.ACTING -> "Reetu, executing command."
        OrbState.SPEAKING -> "Reetu, speaking. Tap to stop."
        OrbState.SUCCESS -> "Reetu, task completed. Tap to talk."
        OrbState.ERROR -> "Reetu, action needs attention. Tap to talk."
    }
    val interactionSource = remember { MutableInteractionSource() }
    val useGl = orbSize >= COMPACT_GL_THRESHOLD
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
        // Only count down while the screen is actually resumed, so sitting in a
        // permission dialog or backgrounding the app before frame 1 does not
        // falsely disable the GL core for the rest of the HUD visit.
        LaunchedEffect(useGl, lifecycleResumed, glReady) {
            if (lifecycleResumed && !glReady) {
                delay(GL_FIRST_FRAME_TIMEOUT_MS)
                if (!glReady) glTimedOut = true
            }
        }
    }

    val orbModifier = if (onClick != null) {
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

    Box(
        modifier = orbModifier,
        contentAlignment = Alignment.Center,
    ) {
        if (useGl && !glTimedOut) {
            var glView by remember { mutableStateOf<CoreTextureView?>(null) }
            AndroidView(
                factory = { ctx ->
                    CoreTextureView(ctx).also { view ->
                        glView = view
                        view.onFirstFrame = {
                            if (!glTimedOut) glReady = true
                        }
                        view.onRenderFailure = {
                            glReady = false
                            glTimedOut = true
                        }
                        view.update(state, rmsLevel, animations)
                        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            view.onResume()
                        }
                    }
                },
                update = { view ->
                    glView = view
                    view.onFirstFrame = {
                        if (!glTimedOut) glReady = true
                    }
                    view.onRenderFailure = {
                        glReady = false
                        glTimedOut = true
                    }
                    view.update(state, rmsLevel, animations)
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
        // If no GL frame (or a non-black scene) arrives in time, drop the GL
        // view entirely and show the Canvas 3D core so the HUD is never blank.
        if (!useGl || glTimedOut) {
            CompactParticleCore(
                state = state,
                animations = animations,
                modifier = Modifier.fillMaxSize(),
            )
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

private const val GL_FIRST_FRAME_TIMEOUT_MS = 2000L

private fun isPowerSaveMode(context: Context): Boolean = runCatching {
    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
}.getOrDefault(false)

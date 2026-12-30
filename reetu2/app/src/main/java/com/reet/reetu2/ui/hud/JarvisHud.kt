@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.reet.reetu2.ui.hud

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.vision.ScreenVisionStatus
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private const val JARVIS_INTRO_DURATION_MS = 3_200L

private val JarvisSky = Color(0xFF00F0FF)
private val JarvisSkySoft = Color(0xFF00FF88)
private val JarvisSkyDeep = Color(0xFF00B87A)
private val JarvisGold = Color(0xFFFFD54A)
private val JarvisGoldSoft = Color(0xFFFFE58A)
private val JarvisInk = Color(0xFFE6FFF5)
private val JarvisMuted = Color(0xFF8CD5C8)
private val JarvisPanel = Color(0xD9031214)
private val JarvisPanelBorder = Color(0x6600FF88)

private data class RoomParticle(
    val x: Float,
    val y: Float,
    val radius: Float,
    val phase: Float,
    val gold: Boolean,
)

/**
 * Full Jarvis Mode HUD: cyber emerald + cyan perspective room, medium-large golden particle orb
 * that reacts to voice/assistant state, auto-agent status chips, and the cinematic tunnel intro.
 */
@Composable
fun JarvisHud(
    orbState: OrbState,
    rmsLevel: Float,
    actingStepTick: Int,
    modelLabel: String,
    conversationCount: Int,
    visionStatus: ScreenVisionStatus,
    visionSharingActive: Boolean,
    autoReady: Boolean,
    isAgentBusy: Boolean,
    caption: OrbCaptionState,
    captionActive: Boolean,
    queuedVoice: List<String>,
    showIntro: Boolean,
    onIntroFinished: () -> Unit,
    onPrimaryOrbTap: () -> Unit,
    onOpenChat: () -> Unit,
    onShowRecent: () -> Unit,
    onOpenActivityLog: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProviders: () -> Unit,
    onToggleVision: () -> Unit,
    onStopVision: () -> Unit,
    onOpenPermissions: () -> Unit,
    onStopAgent: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onClearQueue: () -> Unit,
    onExitJarvis: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val orbSize = minOf(maxWidth * 0.62f, maxHeight * 0.37f).coerceIn(150.dp, 330.dp)
        Box(modifier = Modifier.fillMaxSize()) {
            JarvisRoomBackground(
                orbState = orbState,
                rmsLevel = rmsLevel,
                modifier = Modifier.fillMaxSize(),
            )

            Column(modifier = Modifier.fillMaxSize()) {
                JarvisHeader(
                    orbState = orbState,
                    modelLabel = modelLabel,
                    conversationCount = conversationCount,
                    visionStatus = visionStatus,
                    visionSharingActive = visionSharingActive,
                    autoReady = autoReady,
                    isAgentBusy = isAgentBusy,
                    onOpenChat = onOpenChat,
                    onShowRecent = onShowRecent,
                    onOpenActivityLog = onOpenActivityLog,
                    onOpenSettings = onOpenSettings,
                    onOpenProviders = onOpenProviders,
                    onToggleVision = onToggleVision,
                    onStopVision = onStopVision,
                    onOpenPermissions = onOpenPermissions,
                    onStopAgent = onStopAgent,
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        JarvisOrbStage(
                            orbState = orbState,
                            orbSize = orbSize,
                            rmsLevel = rmsLevel,
                            actingStepTick = actingStepTick,
                            onClick = onPrimaryOrbTap,
                        )
                        Text(
                            text = "JARVIS",
                            color = JarvisGold,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 6.sp,
                        )
                        Text(
                            text = "AUTO AGENT · ${jarvisStatusLabel(orbState).uppercase()}",
                            color = JarvisSkySoft,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.4.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            JarvisChip(
                                label = "Auto Agent",
                                dotColor = JarvisGold,
                                onClick = onOpenProviders,
                            )
                            JarvisChip(
                                label = "Exit Jarvis",
                                icon = Icons.Outlined.Close,
                                dotColor = JarvisSkySoft,
                                onClick = onExitJarvis,
                            )
                        }
                    }
                }

                JarvisBottomDock(
                    caption = caption,
                    captionActive = captionActive,
                    queuedVoice = queuedVoice,
                    onClearQueue = onClearQueue,
                    orbState = orbState,
                    onPrimaryMicTap = onPrimaryOrbTap,
                    onOpenChat = onOpenChat,
                    onOpenMemory = onOpenMemory,
                    onOpenPermissions = onOpenPermissions,
                    onOpenPrivacy = onOpenPrivacy,
                )
            }

            if (showIntro) {
                JarvisTunnelIntro(
                    modifier = Modifier.fillMaxSize(),
                    onFinished = onIntroFinished,
                )
            }
        }
    }
}

private fun jarvisStatusLabel(state: OrbState): String = when (state) {
    OrbState.IDLE -> "Ready · Bolo Jarvis"
    OrbState.LISTENING -> "Listening…"
    OrbState.THINKING -> "Thinking…"
    OrbState.ANALYZING_SCREEN -> "Reading screen…"
    OrbState.ACTING -> "Executing…"
    OrbState.SPEAKING -> "Speaking…"
    OrbState.SUCCESS -> "Task complete"
    OrbState.ERROR -> "Needs attention"
}

@Composable
private fun JarvisRoomBackground(
    orbState: OrbState,
    rmsLevel: Float,
    modifier: Modifier = Modifier,
) {
    val animations = LocalAnimationsEnabled.current
    val transition = rememberInfiniteTransition(label = "jarvisRoomBreath")
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5_400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "jarvisRoomGlow",
    )
    val particles = remember {
        val rng = Random(2026)
        List(54) {
            RoomParticle(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                radius = 0.8f + rng.nextFloat() * 2.2f,
                phase = rng.nextFloat(),
                gold = it % 5 == 0,
            )
        }
    }
    val activeBoost = when (orbState) {
        OrbState.LISTENING, OrbState.SPEAKING, OrbState.THINKING -> 0.18f
        OrbState.ACTING, OrbState.ANALYZING_SCREEN -> 0.12f
        else -> 0f
    }
    val glowPulse = if (animations) breath else 0.5f

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val cx = w * 0.5f
        val horizon = h * 0.43f
        val maxDim = max(w, h)

        // Deep black + cyber emerald-cyan room base.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF010806),
                    Color(0xFF021614),
                    Color(0xFF042B26),
                    Color(0xFF010807),
                ),
            ),
        )

        // Emerald-cyan horizon aura radiating from the room's vanishing point.
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    JarvisSky.copy(alpha = 0.42f + 0.08f * glowPulse + activeBoost * 0.5f),
                    JarvisSkyDeep.copy(alpha = 0.20f + activeBoost * 0.3f),
                    Color.Transparent,
                ),
                center = Offset(cx, horizon),
                radius = maxDim * 0.78f,
            ),
        )

        val ceilingColor = JarvisSky.copy(alpha = 0.09f)
        // Ceiling beams converging to the horizon center.
        for (i in -5..5) {
            val topX = cx + i * w * 0.26f
            drawLine(
                color = ceilingColor,
                start = Offset(cx, horizon),
                end = Offset(topX, -h * 0.04f),
                strokeWidth = 1.1f,
            )
        }

        // Side wall columns.
        for (i in 0..5) {
            val alpha = 0.12f - i * 0.015f
            val leftX = w * (0.06f + i * 0.055f)
            val rightX = w - leftX
            drawLine(
                color = JarvisSky.copy(alpha = alpha.coerceAtLeast(0.03f)),
                start = Offset(leftX, 0f),
                end = Offset(leftX, horizon),
                strokeWidth = 1f,
            )
            drawLine(
                color = JarvisSky.copy(alpha = alpha.coerceAtLeast(0.03f)),
                start = Offset(rightX, 0f),
                end = Offset(rightX, horizon),
                strokeWidth = 1f,
            )
        }

        // Floor perspective fan.
        for (i in -12..12) {
            val floorEndX = cx + i * w * 0.13f
            drawLine(
                color = JarvisSky.copy(alpha = 0.10f),
                start = Offset(cx, horizon),
                end = Offset(floorEndX, h),
                strokeWidth = 1.2f,
            )
        }

        // Receding floor grid rows.
        for (i in 1..12) {
            val frac = i / 12f
            val y = horizon + (h - horizon) * frac.pow(1.75f)
            val alpha = (0.06f + 0.20f * frac) * (1f + activeBoost)
            drawLine(
                color = JarvisSky.copy(alpha = alpha.coerceIn(0f, 0.36f)),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f + frac * 0.8f,
            )
        }

        // Glowing horizon seam.
        drawLine(
            color = JarvisSkySoft.copy(alpha = 0.14f),
            start = Offset(0f, horizon),
            end = Offset(w, horizon),
            strokeWidth = 10f,
        )
        drawLine(
            color = JarvisSkySoft.copy(alpha = 0.58f + 0.16f * glowPulse),
            start = Offset(0f, horizon),
            end = Offset(w, horizon),
            strokeWidth = 1.6f,
        )

        // Floating room dust / holographic motes.
        val drift = glowPulse * 0.04f
        particles.forEach { particle ->
            val py = (((particle.y - drift) % 1f) + 1f) % 1f
            val px = particle.x
            val twinkle = 0.35f + 0.55f * sin((glowPulse + particle.phase) * 6.2831853f).let { (it + 1f) * 0.5f }
            val color = if (particle.gold) JarvisGoldSoft else JarvisSkySoft
            drawCircle(
                color = color.copy(alpha = (0.10f + 0.22f * twinkle).coerceIn(0f, 0.4f)),
                radius = particle.radius,
                center = Offset(px * w, py * h * 0.82f),
            )
        }

        // Edge vignette for depth.
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color(0xD9000409)),
                center = Offset(cx, h * 0.46f),
                radius = maxDim * 0.72f,
            ),
        )
    }
}

@Composable
private fun JarvisOrbStage(
    orbState: OrbState,
    orbSize: androidx.compose.ui.unit.Dp,
    rmsLevel: Float,
    actingStepTick: Int,
    onClick: () -> Unit,
) {
    val animations = LocalAnimationsEnabled.current
    val transition = rememberInfiniteTransition(label = "jarvisOrbHalo")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "jarvisOrbHaloPulse",
    )
    val activity = when (orbState) {
        OrbState.LISTENING, OrbState.SPEAKING -> 1f
        OrbState.THINKING, OrbState.ACTING, OrbState.ANALYZING_SCREEN -> 0.85f
        OrbState.SUCCESS -> 0.6f
        OrbState.ERROR -> 0.5f
        else -> 0.35f
    }
    val beat = if (animations) pulse else 0.5f
    val rms = rmsLevel.coerceIn(0f, 1f)
    val haloSize = orbSize + 120.dp

    Box(
        modifier = Modifier.size(haloSize),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val radius = size.minDimension * 0.5f
            val breathe = 1f + 0.05f * beat * activity + 0.11f * rms
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        JarvisGold.copy(alpha = 0.30f + 0.22f * activity + 0.12f * rms),
                        JarvisSky.copy(alpha = 0.17f + 0.08f * activity),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius * breathe,
                ),
                radius = radius * breathe,
                center = center,
            )
            drawCircle(
                color = JarvisSkySoft.copy(alpha = 0.24f + 0.12f * activity),
                radius = radius * 0.72f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx()),
            )
            drawCircle(
                color = JarvisGold.copy(alpha = 0.20f + 0.22f * activity),
                radius = radius * (0.83f + 0.035f * beat),
                center = center,
                style = Stroke(width = 1.1.dp.toPx()),
            )
        }
        ReetuOrb(
            state = orbState,
            orbSize = orbSize,
            rmsLevel = rmsLevel,
            actingStepTick = actingStepTick,
            onClick = onClick,
        )
    }
}

@Composable
private fun JarvisHeader(
    orbState: OrbState,
    modelLabel: String,
    conversationCount: Int,
    visionStatus: ScreenVisionStatus,
    visionSharingActive: Boolean,
    autoReady: Boolean,
    isAgentBusy: Boolean,
    onOpenChat: () -> Unit,
    onShowRecent: () -> Unit,
    onOpenActivityLog: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProviders: () -> Unit,
    onToggleVision: () -> Unit,
    onStopVision: () -> Unit,
    onOpenPermissions: () -> Unit,
    onStopAgent: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onOpenChat)
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .padding(horizontal = 2.dp)
                    .semantics { contentDescription = "Jarvis, open chat" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(JarvisSky),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "JARVIS",
                    color = JarvisGold,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "MODE",
                    color = JarvisSkySoft,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp,
                )
            }

            Spacer(Modifier.weight(1f))

            if (conversationCount > 0) {
                JarvisChip(
                    label = "Recent ($conversationCount)",
                    dotColor = JarvisGold,
                    onClick = onShowRecent,
                )
                Spacer(Modifier.width(6.dp))
            }

            IconButton(
                onClick = onOpenActivityLog,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = "Agent activity console",
                    tint = JarvisSkySoft,
                    modifier = Modifier.size(21.dp),
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Open settings",
                    tint = JarvisInk,
                    modifier = Modifier.size(23.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (statusLabel, statusDot) = when (orbState) {
                OrbState.IDLE -> "Ready" to JarvisMuted
                OrbState.LISTENING -> "Listening" to JarvisSky
                OrbState.THINKING -> "Thinking" to JarvisGold
                OrbState.ANALYZING_SCREEN -> "Reading screen" to JarvisSky
                OrbState.ACTING -> "Controlling phone" to JarvisGold
                OrbState.SPEAKING -> "Speaking" to JarvisGold
                OrbState.SUCCESS -> "Verified" to JarvisSkySoft
                OrbState.ERROR -> "Issue" to Color(0xFFF87171)
            }
            JarvisChip(label = statusLabel, dotColor = statusDot, onClick = onOpenActivityLog)
            JarvisChip(
                label = modelLabel.ifBlank { "Auto · Jarvis Agent" },
                dotColor = JarvisGold,
                onClick = onOpenProviders,
            )

            val (visionLabel, visionDot) = when (visionStatus) {
                ScreenVisionStatus.CAPTURING -> "Vision LIVE" to JarvisGold
                ScreenVisionStatus.PAUSED -> "Vision Paused" to Color(0xFFFBBF24)
                ScreenVisionStatus.PROTECTED_SCREEN -> "Protected" to Color(0xFFFBBF24)
                ScreenVisionStatus.REQUESTING_PERMISSION -> "Vision Consent…" to JarvisMuted
                else -> "See Screen" to JarvisMuted
            }
            JarvisChip(
                label = visionLabel,
                icon = Icons.Outlined.RemoveRedEye,
                dotColor = visionDot,
                onClick = onToggleVision,
            )
            if (visionSharingActive) {
                JarvisChip(
                    label = "Stop Share",
                    icon = Icons.Outlined.Close,
                    dotColor = Color(0xFFF87171),
                    onClick = onStopVision,
                )
            }

            JarvisChip(
                label = if (autoReady) "Automation ON" else "Setup Access",
                icon = Icons.Outlined.TouchApp,
                dotColor = if (autoReady) JarvisSkySoft else Color(0xFFFBBF24),
                onClick = onOpenPermissions,
            )

            if (isAgentBusy) {
                JarvisChip(
                    label = "Stop Agent",
                    icon = Icons.Outlined.Stop,
                    dotColor = Color(0xFFF87171),
                    borderColor = Color(0x99F87171),
                    onClick = onStopAgent,
                )
            }
        }
    }
}

@Composable
private fun JarvisBottomDock(
    caption: OrbCaptionState,
    captionActive: Boolean,
    queuedVoice: List<String>,
    onClearQueue: () -> Unit,
    orbState: OrbState,
    onPrimaryMicTap: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    val type = LocalReetuTypography.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (queuedVoice.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(ReetuRadius.lg),
                color = Color(0xE6071A2B),
                border = BorderStroke(1.dp, JarvisSky.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (queuedVoice.size == 1) "Queue me 1 instruction" else "Queue me ${queuedVoice.size} instructions",
                            style = type.meta.copy(fontWeight = FontWeight.Bold),
                            color = JarvisSkySoft,
                        )
                        Text(
                            text = queuedVoice.joinToString("  →  "),
                            style = type.bodySmall,
                            color = JarvisInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onClearQueue, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear queued instructions",
                            tint = JarvisMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        OrbCaptionCard(
            caption = caption,
            active = captionActive,
            darkJarvisStyle = true,
        )

        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xD9061524),
            border = BorderStroke(1.dp, JarvisPanelBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                JarvisDockAction(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    label = "Chat",
                    onClick = onOpenChat,
                )
                JarvisDockAction(
                    icon = Icons.Outlined.Psychology,
                    label = "Memory",
                    onClick = onOpenMemory,
                )
                JarvisMicButton(orbState = orbState, onClick = onPrimaryMicTap)
                JarvisDockAction(
                    icon = Icons.Outlined.TouchApp,
                    label = "Access",
                    onClick = onOpenPermissions,
                )
                JarvisDockAction(
                    icon = Icons.Outlined.Security,
                    label = "Privacy",
                    onClick = onOpenPrivacy,
                )
            }
        }
    }
}

@Composable
private fun JarvisChip(
    label: String,
    dotColor: Color,
    icon: ImageVector? = null,
    borderColor: Color = JarvisPanelBorder,
    onClick: () -> Unit,
) {
    val type = LocalReetuTypography.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = JarvisPanel,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.sizeIn(minHeight = 32.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = dotColor,
                    modifier = Modifier.size(13.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                text = label,
                style = type.meta,
                color = JarvisInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun JarvisDockAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val type = LocalReetuTypography.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = JarvisSkySoft,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = type.meta,
            color = JarvisMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun JarvisMicButton(
    orbState: OrbState,
    onClick: () -> Unit,
) {
    val isStopMode = orbState == OrbState.LISTENING ||
        orbState == OrbState.SPEAKING ||
        orbState == OrbState.THINKING ||
        orbState == OrbState.ANALYZING_SCREEN ||
        orbState == OrbState.ACTING
    val cd = when (orbState) {
        OrbState.IDLE -> "Tap to talk to Jarvis"
        OrbState.LISTENING -> "Stop listening"
        OrbState.THINKING -> "Cancel request"
        OrbState.ANALYZING_SCREEN -> "Cancel screen analysis"
        OrbState.ACTING -> "Cancel action"
        OrbState.SPEAKING -> "Interrupt speaking"
        OrbState.SUCCESS -> "Done — tap to talk again"
        OrbState.ERROR -> "Tap to retry with Jarvis"
    }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (isStopMode) Color(0xFF102A3F) else JarvisGold,
        border = BorderStroke(
            width = if (isStopMode) 1.5.dp else 1.dp,
            color = if (isStopMode) JarvisGold else JarvisGoldSoft,
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .size(56.dp)
            .semantics {
                role = Role.Button
                contentDescription = cd
            },
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isStopMode) Icons.Outlined.Stop else Icons.Outlined.Mic,
                contentDescription = null,
                tint = if (isStopMode) JarvisGold else Color(0xFF06131F),
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/**
 * Procedural ~3.2s sci-fi tunnel fly-through shown when Jarvis Mode activates.
 * No bundled video asset: a Canvas draws receding octagonal gates, warp streaks,
 * a growing golden core and a final emerald-cyan flash. Tap anywhere to skip.
 */
@Composable
fun JarvisTunnelIntro(
    modifier: Modifier = Modifier,
    onFinished: () -> Unit,
) {
    val animations = LocalAnimationsEnabled.current
    val type = LocalReetuTypography.current
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var finished by remember { mutableStateOf(false) }

    fun finishOnce() {
        if (!finished) {
            finished = true
            onFinished()
        }
    }

    LaunchedEffect(animations) {
        if (!animations) {
            finishOnce()
            return@LaunchedEffect
        }
        val startNanos = withFrameNanos { it }
        while (isActive && !finished) {
            withFrameNanos { now ->
                val elapsed = ((now - startNanos) / 1_000_000L).coerceAtLeast(0L)
                elapsedMs = elapsed.coerceAtMost(JARVIS_INTRO_DURATION_MS)
                if (elapsed >= JARVIS_INTRO_DURATION_MS) {
                    finishOnce()
                }
            }
        }
    }

    val progress = (elapsedMs.toFloat() / JARVIS_INTRO_DURATION_MS.toFloat()).coerceIn(0f, 1f)
    val wordAlpha = when {
        progress < 0.18f -> progress / 0.18f
        progress > 0.86f -> ((1f - progress) / 0.14f).coerceIn(0f, 1f)
        else -> 1f
    }

    Box(
        modifier = modifier
            .background(Color(0xFF010807))
            .clickable(
                role = Role.Button,
                onClickLabel = "Skip Jarvis Mode intro",
                onClick = { finishOnce() },
            )
            .semantics {
                contentDescription = "Jarvis Mode intro animation. Tap to skip."
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val cx = w * 0.5f
            val cy = h * 0.5f
            val minDim = min(w, h)
            val maxDim = max(w, h)

            // Deep space base.
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF010807), Color(0xFF03221D), Color(0xFF010807)),
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        JarvisSkyDeep.copy(alpha = 0.30f + 0.25f * progress),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = maxDim * 0.62f,
                ),
            )

            // Warp streak lines radiating from the vanishing point.
            val streakCount = 72
            for (i in 0 until streakCount) {
                val angle = i * 2.3999632f
                val seed = ((i * 37) % 100) / 100f
                val phase = ((seed + progress * (1.7f + seed)) % 1f)
                val inner = minDim * (0.035f + phase * 0.62f)
                val streakLen = minDim * (0.03f + 0.11f * progress + 0.05f * seed)
                val outer = inner + streakLen
                val alpha = (phase * (1f - phase) * 4f).coerceIn(0f, 1f) * 0.85f
                val color = if (i % 6 == 0) JarvisGoldSoft else JarvisSkySoft
                drawLine(
                    color = color.copy(alpha = alpha),
                    start = Offset(cx + cos(angle) * inner, cy + sin(angle) * inner),
                    end = Offset(cx + cos(angle) * outer, cy + sin(angle) * outer),
                    strokeWidth = 1.2f + phase * 2.4f,
                    cap = StrokeCap.Round,
                )
            }

            // Tunnel gates flying past the camera.
            val gateCount = 15
            val travel = progress * 2.45f
            for (i in 0 until gateCount) {
                val phase = ((i.toFloat() / gateCount.toFloat() + travel) % 1f)
                val expand = phase.pow(2.1f)
                val half = minDim * (0.032f + expand * 0.98f)
                val alpha = (1f - phase).pow(1.35f) * 0.9f
                if (alpha <= 0.02f) continue
                val rotation = i * 7.5f + progress * 150f
                rotate(degrees = rotation, pivot = Offset(cx, cy)) {
                    val topLeft = Offset(cx - half, cy - half)
                    val gateSize = Size(half * 2f, half * 2f)
                    val corner = CornerRadius(half * 0.16f, half * 0.16f)
                    drawRoundRect(
                        color = JarvisSky.copy(alpha = alpha * 0.28f),
                        topLeft = topLeft,
                        size = gateSize,
                        cornerRadius = corner,
                        style = Stroke(width = 8f * expand + 1.5f),
                    )
                    drawRoundRect(
                        color = JarvisSkySoft.copy(alpha = alpha),
                        topLeft = topLeft,
                        size = gateSize,
                        cornerRadius = corner,
                        style = Stroke(width = 2f * expand + 1f),
                    )
                    if (i % 3 == 0) {
                        drawRoundRect(
                            color = JarvisGold.copy(alpha = alpha * 0.55f),
                            topLeft = Offset(cx - half * 0.92f, cy - half * 0.92f),
                            size = Size(half * 1.84f, half * 1.84f),
                            cornerRadius = CornerRadius(half * 0.12f, half * 0.12f),
                            style = Stroke(width = 1f),
                        )
                    }
                }
            }

            // Golden core growing as the tunnel ends.
            val coreRadius = minDim * (0.07f + 0.11f * progress)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        JarvisGold.copy(alpha = 0.85f),
                        JarvisGold.copy(alpha = 0.30f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = coreRadius * 2.1f,
                ),
                radius = coreRadius * 2.1f,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = JarvisGold.copy(alpha = 0.55f),
                radius = coreRadius * 1.25f,
                center = Offset(cx, cy),
                style = Stroke(width = 2f),
            )

            // Final emerald-cyan flash into the room.
            if (progress > 0.84f) {
                val flash = ((progress - 0.84f) / 0.16f).coerceIn(0f, 1f)
                drawRect(color = JarvisSkySoft.copy(alpha = flash * 0.82f))
            }
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "JARVIS",
                color = JarvisGold.copy(alpha = wordAlpha),
                fontSize = 46.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 12.sp,
            )
            Text(
                text = "MODE",
                color = JarvisSkySoft.copy(alpha = wordAlpha),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 10.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Entering Auto-Agent Room",
                color = JarvisInk.copy(alpha = wordAlpha * 0.82f),
                style = type.bodySmall,
                letterSpacing = 1.2.sp,
            )
        }

        Text(
            text = "Tap to skip",
            color = JarvisInk.copy(alpha = 0.55f),
            style = type.meta,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 34.dp),
        )
    }
}

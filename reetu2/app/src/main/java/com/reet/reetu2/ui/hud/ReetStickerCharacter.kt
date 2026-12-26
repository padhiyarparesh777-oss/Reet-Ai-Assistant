package com.reet.reetu2.ui.hud

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.R
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.ReetuColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val HEAD_TILT_DEG = -19f
private val EYE_FUR_LIGHT = Color(0xFFFFF8F2)
private val EYE_FUR_EDGE = Color(0xFFF3E0D4)
private val LASH_COLOR = Color(0xFF3E2723)
private val BLUSH_ROSE = Color(0xFFFF6B9E)
private val HEART_ROSE = Color(0xFFFF3B7F)
private val HEART_LIGHT = Color(0xFFFF88B5)
private val GOLD_SPARKLE = Color(0xFFFFD54F)
private val TEAR_BLUE = Color(0xFF64B5F6)
private val SLEEP_PINK = Color(0xFFF48FB1)
private val SLEEP_LAVENDER = Color(0xFFCE93D8)

@Immutable
data class ReetIdleTick(
    val poseStep: Int,
    val bubbleStep: Int,
)

/**
 * Lightweight idle scheduler shared across HUD and Live Preview to cycle idle poses every
 * ~5–10s (scaled by [AppSettings.animationSpeed]) and thought-bubble phrases every
 * [AppSettings.bubbleCycleSeconds].
 */
@Composable
fun rememberReetIdleTick(
    settings: AppSettings,
    active: Boolean = true,
): ReetIdleTick {
    var poseStep by remember { mutableIntStateOf(0) }
    var bubbleStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(active, settings.idleAnimationEnabled, settings.animationSpeed) {
        if (!active || !settings.idleAnimationEnabled) return@LaunchedEffect
        val intervalMs = (ReetThoughtBubbleEngine.IDLE_CHANGE_INTERVAL_MS * settings.animationSpeed.durationMultiplier)
            .toLong()
            .coerceIn(4_500L, 10_500L)
        while (true) {
            delay(intervalMs)
            poseStep += 1
        }
    }

    LaunchedEffect(active, settings.thoughtBubbleEnabled, settings.bubbleCycleSeconds) {
        if (!active || !settings.thoughtBubbleEnabled) return@LaunchedEffect
        val intervalMs = settings.bubbleCycleSeconds.coerceIn(3, 30) * 1_000L
        while (true) {
            delay(intervalMs)
            bubbleStep += 1
        }
    }

    return ReetIdleTick(poseStep = poseStep, bubbleStep = bubbleStep)
}

/**
 * Full-body animated Reet kitten sticker keeping face contours and pink polka-dot bow
 * completely intact while overlaying pixel-aligned eye/cheek/paw/heart/sparkle animations
 * and an optional pure-white scalloped [WhiteCloudThoughtBubble] above her head.
 */
@Composable
fun ReetStickerCharacter(
    pose: ReetPose,
    orbState: OrbState,
    settings: AppSettings,
    rmsLevel: Float = 0f,
    bubbleText: String = "",
    showBubble: Boolean = settings.thoughtBubbleEnabled,
    characterSize: Dp = settings.characterSizeDp.dp,
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    val speedMultiplier by rememberUpdatedState(settings.animationSpeed.durationMultiplier.coerceIn(0.5f, 2.0f))
    val stickerAlpha = settings.characterOpacity.coerceIn(0.30f, 1.0f)

    // Monotonic phase accumulator so changing Slow/Normal/Fast in Live Preview adjusts
    // motion speed smoothly without jarring jumps.
    var animPhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) {
            animPhase = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    animPhase += dt / speedMultiplier
                }
                lastNanos = frameNanos
            }
        }
    }

    val smoothRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = if (animationsEnabled) 90 else 0),
        label = "reetRms",
    )

    val targetBaseTilt = when (pose) {
        ReetPose.LISTENING -> -7f
        ReetPose.WINK_WAVE -> -3.5f
        ReetPose.SAD -> -2.5f
        else -> 0f
    }
    val smoothBaseTilt by animateFloatAsState(
        targetValue = targetBaseTilt,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "reetBaseTilt",
    )

    val textMeasurer = rememberTextMeasurer()
    val zLargeStyle = remember {
        TextStyle(color = SLEEP_PINK, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
    }
    val zMidStyle = remember {
        TextStyle(color = SLEEP_LAVENDER, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
    val zSmallStyle = remember {
        TextStyle(color = SLEEP_PINK.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
    val zLargeLayout = remember(textMeasurer, zLargeStyle) { textMeasurer.measure("Z", zLargeStyle) }
    val zMidLayout = remember(textMeasurer, zMidStyle) { textMeasurer.measure("z", zMidStyle) }
    val zSmallLayout = remember(textMeasurer, zSmallStyle) { textMeasurer.measure("z", zSmallStyle) }

    val auraColor = if (ReetuColors.isPinkTheme) ReetuColors.accent else ReetuColors.energyGold
    val cd = when (orbState) {
        OrbState.IDLE -> "Reet, ready. Tap to talk."
        OrbState.LISTENING -> "Reet, listening. Tap to stop."
        OrbState.THINKING -> "Reet, thinking. Tap to cancel."
        OrbState.ANALYZING_SCREEN -> "Reet, reading screen. Tap to cancel."
        OrbState.ACTING -> "Reet, doing action."
        OrbState.SPEAKING -> "Reet, speaking. Tap to stop."
        OrbState.SUCCESS -> "Reet, done. Tap to talk."
        OrbState.ERROR -> "Reet, issue. Tap to retry."
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showBubble && bubbleText.isNotBlank()) {
            WhiteCloudThoughtBubble(
                text = bubbleText,
                bubbleScale = settings.thoughtBubbleSize,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }

        val tapModifier = if (onTap != null) {
            val interaction = remember { MutableInteractionSource() }
            Modifier
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onTap,
                )
                .semantics {
                    role = Role.Button
                    contentDescription = cd
                }
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .size(characterSize)
                .then(tapModifier)
                .drawBehind {
                    val t = animPhase
                    val showListeningHalo = pose == ReetPose.LISTENING || orbState == OrbState.LISTENING
                    val showSpeakingHalo = pose == ReetPose.TALKING || orbState == OrbState.SPEAKING
                    if (showListeningHalo || showSpeakingHalo) {
                        val pulse = if (animationsEnabled) 0.5f + 0.5f * sin(t * 4.5f) else 0.5f
                        val energy = max(smoothRms, if (showSpeakingHalo) 0.30f else 0.18f)
                        val haloAlpha = (0.16f + 0.24f * energy + 0.08f * pulse) * stickerAlpha
                        val haloRadius = size.minDimension * (0.52f + 0.08f * energy + 0.03f * pulse)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    auraColor.copy(alpha = haloAlpha),
                                    auraColor.copy(alpha = haloAlpha * 0.35f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.54f),
                                radius = haloRadius,
                            ),
                            radius = haloRadius,
                            center = Offset(size.width * 0.5f, size.height * 0.54f),
                        )
                    }
                }
                .graphicsLayer {
                    val t = animPhase
                    val px = size.minDimension
                    var sX = 1f
                    var sY = 1f
                    var tx = 0f
                    var ty = 0f
                    var rot = smoothBaseTilt

                    if (animationsEnabled) {
                        when (pose) {
                            ReetPose.IDLE_BREATHING, ReetPose.IDLE_BLINK -> {
                                val breath = sin(t * 2.1f)
                                sX = 1f + 0.020f * breath
                                sY = 1f + 0.024f * breath
                                ty = -px * 0.008f * breath
                            }
                            ReetPose.HAPPY_JUMP -> {
                                val bounce = abs(sin(t * 4.8f))
                                ty = -px * 0.075f * bounce
                                sY = 1f + 0.042f * bounce
                                sX = 1f - 0.022f * bounce
                                rot += 3.2f * sin(t * 4.8f)
                            }
                            ReetPose.LISTENING -> {
                                val pulse = sin(t * 2.6f)
                                rot += 1.2f * pulse
                                val boost = 1.035f + 0.025f * smoothRms
                                sX = boost
                                sY = boost
                            }
                            ReetPose.TALKING -> {
                                val cadence = 0.5f + 0.5f * sin(t * 10.5f)
                                val energy = max(smoothRms, 0.34f * cadence)
                                val bob = abs(sin(t * 8.5f))
                                ty = -px * (0.014f + 0.036f * energy) * bob
                                rot += 3.0f * sin(t * 6.0f) * (0.4f + 0.6f * energy)
                                val talkScale = 1.015f + 0.032f * energy
                                sX = talkScale
                                sY = talkScale
                            }
                            ReetPose.IDLE_SWAY, ReetPose.IDLE_TAIL_WAG -> {
                                val sway = sin(t * 2.6f)
                                rot += 3.5f * sway
                                tx = px * 0.018f * sway
                            }
                            ReetPose.IDLE_LOOK_AROUND -> {
                                val pan = sin(t * 1.6f)
                                rot += 4.2f * pan
                                tx = px * 0.028f * pan
                                sX = 1f + 0.012f * cos(t * 1.6f)
                            }
                            ReetPose.WINK_WAVE -> {
                                rot += 1.8f * sin(t * 3.8f)
                                sX = 1.03f
                                sY = 1.03f
                            }
                            ReetPose.SHY -> {
                                val tuck = sin(t * 2.2f)
                                rot += 3.2f * tuck
                                sX = 0.975f + 0.010f * tuck
                                sY = 0.975f + 0.010f * tuck
                            }
                            ReetPose.SAD -> {
                                ty = px * 0.016f
                                rot += 0.9f * sin(t * 1.3f)
                                sX = 0.97f
                                sY = 0.97f
                            }
                            ReetPose.SLEEPING -> {
                                val sleepBreath = sin(t * 1.25f)
                                sX = 0.985f + 0.018f * sleepBreath
                                sY = 0.985f + 0.024f * sleepBreath
                                ty = px * 0.012f * sleepBreath
                            }
                            ReetPose.LOVE_EYES -> {
                                val pulse = abs(sin(t * 3.2f))
                                sX = 1.015f + 0.026f * pulse
                                sY = 1.015f + 0.026f * pulse
                                rot += 2.4f * sin(t * 2.4f)
                            }
                        }
                    }

                    scaleX = sX
                    scaleY = sY
                    translationX = tx
                    translationY = ty
                    rotationZ = rot
                    alpha = stickerAlpha
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = R.drawable.reet),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = animPhase
                val leftEyeCenter = Offset(
                    x = size.width * ReetStickerAnchors.LEFT_EYE_CX,
                    y = size.height * ReetStickerAnchors.LEFT_EYE_CY,
                )
                val leftEyeSize = Size(
                    width = size.width * ReetStickerAnchors.LEFT_EYE_W,
                    height = size.height * ReetStickerAnchors.LEFT_EYE_H,
                )
                val rightEyeCenter = Offset(
                    x = size.width * ReetStickerAnchors.RIGHT_EYE_CX,
                    y = size.height * ReetStickerAnchors.RIGHT_EYE_CY,
                )
                val rightEyeSize = Size(
                    width = size.width * ReetStickerAnchors.RIGHT_EYE_W,
                    height = size.height * ReetStickerAnchors.RIGHT_EYE_H,
                )

                when (pose) {
                    ReetPose.IDLE_BLINK -> {
                        val cycle = if (animationsEnabled) (t % 3.0f) else 2.85f
                        if (cycle >= 2.70f) {
                            val progress = sin(PI * ((cycle - 2.70f) / 0.30f)).toFloat().coerceIn(0f, 1f)
                            if (progress > 0.03f) {
                                drawBlinkingEyelid(leftEyeCenter, leftEyeSize, progress)
                                drawBlinkingEyelid(rightEyeCenter, rightEyeSize, progress)
                            }
                        }
                    }

                    ReetPose.WINK_WAVE -> {
                        drawHappyWinkEye(rightEyeCenter, rightEyeSize)
                        val starCenter = Offset(
                            x = size.width * (ReetStickerAnchors.RIGHT_EYE_CX + 0.145f),
                            y = size.height * (ReetStickerAnchors.RIGHT_EYE_CY - 0.105f),
                        )
                        val starPulse = if (animationsEnabled) 0.85f + 0.25f * sin(t * 5.8f) else 1f
                        drawSparkle(starCenter, size.minDimension * 0.042f * starPulse, GOLD_SPARKLE)
                        drawWavingPaw(
                            center = Offset(
                                x = size.width * ReetStickerAnchors.WAVE_PAW_CX,
                                y = size.height * ReetStickerAnchors.WAVE_PAW_CY,
                            ),
                            radius = size.minDimension * 0.088f,
                            waveAngleDeg = if (animationsEnabled) -14f + 16f * sin(t * 7.0f) else -10f,
                        )
                    }

                    ReetPose.HAPPY_JUMP -> {
                        val sPulse = if (animationsEnabled) 0.80f + 0.30f * sin(t * 6.0f) else 1f
                        drawSparkle(
                            Offset(size.width * 0.21f, size.height * 0.24f),
                            size.minDimension * 0.040f * sPulse,
                            GOLD_SPARKLE,
                        )
                        drawSparkle(
                            Offset(size.width * 0.81f, size.height * 0.21f),
                            size.minDimension * 0.036f * sPulse,
                            Color(0xFFFFB3D1),
                        )
                        drawRisingHearts(t = t, animationsEnabled = animationsEnabled)
                    }

                    ReetPose.LOVE_EYES -> {
                        val heartBeat = if (animationsEnabled) 1f + 0.08f * sin(t * 5.5f) else 1f
                        drawEyeHeart(leftEyeCenter, leftEyeSize.minDimension * 0.72f * heartBeat)
                        drawEyeHeart(rightEyeCenter, rightEyeSize.minDimension * 0.72f * heartBeat)
                        drawRisingHearts(t = t, animationsEnabled = animationsEnabled)
                    }

                    ReetPose.SLEEPING -> {
                        drawSleepingEye(leftEyeCenter, leftEyeSize)
                        drawSleepingEye(rightEyeCenter, rightEyeSize)
                        drawFloatingZzz(
                            t = t,
                            animationsEnabled = animationsEnabled,
                            zLargeLayout = zLargeLayout,
                            zMidLayout = zMidLayout,
                            zSmallLayout = zSmallLayout,
                        )
                    }

                    ReetPose.SHY -> {
                        val blushPulse = if (animationsEnabled) 0.72f + 0.28f * sin(t * 2.6f) else 0.9f
                        drawBlushCheek(
                            center = Offset(
                                x = size.width * ReetStickerAnchors.LEFT_CHEEK_CX,
                                y = size.height * ReetStickerAnchors.LEFT_CHEEK_CY,
                            ),
                            rx = size.width * 0.072f,
                            ry = size.height * 0.038f,
                            alpha = blushPulse,
                        )
                        drawBlushCheek(
                            center = Offset(
                                x = size.width * ReetStickerAnchors.RIGHT_CHEEK_CX,
                                y = size.height * ReetStickerAnchors.RIGHT_CHEEK_CY,
                            ),
                            rx = size.width * 0.072f,
                            ry = size.height * 0.038f,
                            alpha = blushPulse,
                        )
                    }

                    ReetPose.SAD -> {
                        drawSadDroopyLid(leftEyeCenter, leftEyeSize, innerSlopeSign = -1f)
                        drawSadDroopyLid(rightEyeCenter, rightEyeSize, innerSlopeSign = 1f)
                        val shimmer = if (animationsEnabled) 0.85f + 0.15f * sin(t * 4.0f) else 1f
                        drawTeardrop(
                            tip = Offset(
                                x = leftEyeCenter.x - leftEyeSize.width * 0.05f,
                                y = leftEyeCenter.y + leftEyeSize.height * 0.42f,
                            ),
                            dropSize = size.minDimension * 0.038f * shimmer,
                        )
                    }

                    ReetPose.IDLE_TAIL_WAG -> {
                        val tailCenter = Offset(
                            x = size.width * ReetStickerAnchors.TAIL_CX,
                            y = size.height * ReetStickerAnchors.TAIL_CY,
                        )
                        val wag = if (animationsEnabled) sin(t * 6.2f) else 0.6f
                        drawTailWagAura(
                            center = tailCenter,
                            radius = size.minDimension * 0.095f,
                            wagPhase = wag,
                        )
                    }

                    ReetPose.LISTENING -> {
                        val wave = if (animationsEnabled) 0.5f + 0.5f * sin(t * 5.0f) else 0.7f
                        drawListeningArcs(auraColor, wave, smoothRms)
                    }

                    else -> Unit
                }
            }
        }
    }
}

/**
 * Pure-white scalloped cloud thought bubble with soft pink hairline border `#FFF2B8D0`,
 * two descending white cloud dots pointing to Reet's head, spring pop-in animation when
 * text changes, and dark berry text `#FF331122`.
 */
@Composable
fun WhiteCloudThoughtBubble(
    text: String,
    bubbleScale: Float,
    modifier: Modifier = Modifier,
) {
    val safeScale = bubbleScale.coerceIn(0.75f, 1.5f)
    val animationsEnabled = LocalAnimationsEnabled.current
    val popScale = remember { Animatable(1f) }

    LaunchedEffect(text, animationsEnabled) {
        if (!animationsEnabled) {
            popScale.snapTo(1f)
            return@LaunchedEffect
        }
        popScale.snapTo(0.84f)
        popScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.54f,
                stiffness = Spring.StiffnessMedium,
            ),
        )
    }

    val tailSpace = (14f * safeScale).dp
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
            .drawWithCache {
                val tailPx = tailSpace.toPx()
                val bodyHeight = (size.height - tailPx).coerceAtLeast(16f)
                val bodyWidth = size.width.coerceAtLeast(24f)
                val puffInset = (5.5f * safeScale).dp.toPx()
                val borderStrokePx = (3.0f * safeScale).dp.toPx()

                val baseRect = Rect(
                    left = puffInset,
                    top = puffInset,
                    right = (bodyWidth - puffInset).coerceAtLeast(puffInset + 4f),
                    bottom = (bodyHeight - puffInset).coerceAtLeast(puffInset + 4f),
                )
                var cloudPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            rect = baseRect,
                            cornerRadius = CornerRadius(baseRect.height * 0.42f, baseRect.height * 0.42f),
                        ),
                    )
                }

                // Add fluffy scalloped puffs along top, sides, and bottom edges.
                val puffRadiusX = (baseRect.width * 0.19f).coerceIn(10f, 24f * safeScale)
                val puffRadiusY = (baseRect.height * 0.34f).coerceIn(8f, 18f * safeScale)
                val puffCenters = listOf(
                    Offset(baseRect.left + baseRect.width * 0.18f, baseRect.top + puffRadiusY * 0.25f),
                    Offset(baseRect.left + baseRect.width * 0.50f, baseRect.top - puffRadiusY * 0.08f),
                    Offset(baseRect.left + baseRect.width * 0.82f, baseRect.top + puffRadiusY * 0.25f),
                    Offset(baseRect.left + puffRadiusX * 0.10f, baseRect.center.y),
                    Offset(baseRect.right - puffRadiusX * 0.10f, baseRect.center.y),
                    Offset(baseRect.left + baseRect.width * 0.24f, baseRect.bottom - puffRadiusY * 0.18f),
                    Offset(baseRect.left + baseRect.width * 0.54f, baseRect.bottom - puffRadiusY * 0.08f),
                    Offset(baseRect.left + baseRect.width * 0.80f, baseRect.bottom - puffRadiusY * 0.18f),
                )
                puffCenters.forEach { c ->
                    val puff = Path().apply {
                        addOval(
                            Rect(
                                left = c.x - puffRadiusX,
                                top = c.y - puffRadiusY,
                                right = c.x + puffRadiusX,
                                bottom = c.y + puffRadiusY,
                            ),
                        )
                    }
                    cloudPath = Path().apply { op(cloudPath, puff, PathOperation.Union) }
                }

                val shadowOffset = (2.0f * safeScale).dp.toPx()
                val dot1Center = Offset(bodyWidth * 0.49f, bodyHeight + (2.5f * safeScale).dp.toPx())
                val dot1R = (4.2f * safeScale).dp.toPx()
                val dot2Center = Offset(bodyWidth * 0.45f, bodyHeight + (9.5f * safeScale).dp.toPx())
                val dot2R = (2.6f * safeScale).dp.toPx()

                val borderColor = Color(0xFFF2B8D0)
                val fillColor = Color(0xFFFFFFFF)
                val shadowColor = Color(0x1AE91E63)
                val hairlineDotStroke = (1.3f * safeScale).dp.toPx()

                onDrawBehind {
                    translate(top = shadowOffset) {
                        drawPath(cloudPath, color = shadowColor)
                    }
                    drawPath(
                        path = cloudPath,
                        color = borderColor,
                        style = Stroke(width = borderStrokePx, join = StrokeJoin.Round),
                    )
                    drawPath(path = cloudPath, color = fillColor)

                    drawCircle(color = shadowColor, radius = dot1R, center = dot1Center.copy(y = dot1Center.y + 1.5f))
                    drawCircle(color = fillColor, radius = dot1R, center = dot1Center)
                    drawCircle(color = borderColor, radius = dot1R, center = dot1Center, style = Stroke(hairlineDotStroke))

                    drawCircle(color = fillColor, radius = dot2R, center = dot2Center)
                    drawCircle(color = borderColor, radius = dot2R, center = dot2Center, style = Stroke(hairlineDotStroke))
                }
            }
            .padding(
                start = (18f * safeScale).dp,
                end = (18f * safeScale).dp,
                top = (11f * safeScale).dp,
                bottom = (11f * safeScale).dp + tailSpace,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = Color(0xFF331122),
            fontSize = (13f * safeScale).sp,
            lineHeight = (17f * safeScale).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(
                min = (76f * safeScale).dp,
                max = (232f * safeScale).dp,
            ),
        )
    }
}

private fun DrawScope.drawBlinkingEyelid(center: Offset, eyeSize: Size, progress: Float) {
    val w = eyeSize.width * 1.08f
    val h = eyeSize.height * 1.12f
    val left = center.x - w / 2f
    val top = center.y - h / 2f
    val ovalPath = Path().apply {
        addOval(Rect(left, top, left + w, top + h))
    }
    rotate(degrees = HEAD_TILT_DEG, pivot = center) {
        clipPath(ovalPath) {
            val lidHeight = h * progress
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(EYE_FUR_EDGE, EYE_FUR_LIGHT),
                    startY = top,
                    endY = top + lidHeight,
                ),
                topLeft = Offset(left, top),
                size = Size(w, lidHeight),
            )
        }
        val lashY = top + h * progress
        val curveDepth = h * 0.14f * progress
        val lashPath = Path().apply {
            moveTo(center.x - w * 0.44f, lashY - curveDepth * 0.4f)
            quadraticTo(center.x, lashY + curveDepth, center.x + w * 0.44f, lashY - curveDepth * 0.4f)
        }
        drawPath(
            path = lashPath,
            color = LASH_COLOR,
            style = Stroke(width = max(1.6f, w * 0.09f), cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawHappyWinkEye(center: Offset, eyeSize: Size) {
    val w = eyeSize.width * 1.10f
    val h = eyeSize.height * 1.15f
    val left = center.x - w / 2f
    val top = center.y - h / 2f
    rotate(degrees = HEAD_TILT_DEG, pivot = center) {
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(EYE_FUR_LIGHT, EYE_FUR_LIGHT, EYE_FUR_EDGE.copy(alpha = 0.92f)),
                center = center,
                radius = max(w, h) * 0.58f,
            ),
            topLeft = Offset(left, top),
            size = Size(w, h),
        )
        val winkPath = Path().apply {
            moveTo(center.x - w * 0.36f, center.y + h * 0.08f)
            quadraticTo(center.x, center.y - h * 0.28f, center.x + w * 0.38f, center.y + h * 0.08f)
        }
        val strokeW = max(2.0f, w * 0.115f)
        drawPath(
            path = winkPath,
            color = LASH_COLOR,
            style = Stroke(width = strokeW, cap = StrokeCap.Round),
        )
        // Cute tiny outer wink lashes
        drawLine(
            color = LASH_COLOR,
            start = Offset(center.x + w * 0.36f, center.y + h * 0.05f),
            end = Offset(center.x + w * 0.48f, center.y - h * 0.06f),
            strokeWidth = strokeW * 0.72f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawSleepingEye(center: Offset, eyeSize: Size) {
    val w = eyeSize.width * 1.10f
    val h = eyeSize.height * 1.14f
    val left = center.x - w / 2f
    val top = center.y - h / 2f
    rotate(degrees = HEAD_TILT_DEG, pivot = center) {
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(EYE_FUR_LIGHT, EYE_FUR_LIGHT, EYE_FUR_EDGE.copy(alpha = 0.92f)),
                center = center,
                radius = max(w, h) * 0.58f,
            ),
            topLeft = Offset(left, top),
            size = Size(w, h),
        )
        val lidPath = Path().apply {
            moveTo(center.x - w * 0.36f, center.y - h * 0.04f)
            quadraticTo(center.x, center.y + h * 0.26f, center.x + w * 0.36f, center.y - h * 0.04f)
        }
        drawPath(
            path = lidPath,
            color = LASH_COLOR,
            style = Stroke(width = max(1.8f, w * 0.10f), cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawSadDroopyLid(center: Offset, eyeSize: Size, innerSlopeSign: Float) {
    val w = eyeSize.width * 1.06f
    val h = eyeSize.height * 1.08f
    val left = center.x - w / 2f
    val top = center.y - h / 2f
    val ovalPath = Path().apply {
        addOval(Rect(left, top, left + w, top + h))
    }
    rotate(degrees = HEAD_TILT_DEG, pivot = center) {
        val leftY = center.y - h * (0.14f - 0.10f * innerSlopeSign)
        val rightY = center.y - h * (0.14f + 0.10f * innerSlopeSign)
        val lidPath = Path().apply {
            moveTo(left, top)
            lineTo(left + w, top)
            lineTo(left + w, rightY)
            lineTo(left, leftY)
            close()
        }
        clipPath(ovalPath) {
            drawPath(
                path = lidPath,
                brush = Brush.verticalGradient(
                    colors = listOf(EYE_FUR_EDGE, EYE_FUR_LIGHT),
                    startY = top,
                    endY = center.y,
                ),
            )
        }
        drawLine(
            color = LASH_COLOR,
            start = Offset(left + w * 0.08f, leftY),
            end = Offset(left + w * 0.92f, rightY),
            strokeWidth = max(1.6f, w * 0.085f),
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawTeardrop(tip: Offset, dropSize: Float) {
    val dropPath = Path().apply {
        moveTo(tip.x, tip.y)
        cubicTo(
            tip.x + dropSize * 0.65f,
            tip.y + dropSize * 0.65f,
            tip.x + dropSize * 0.55f,
            tip.y + dropSize * 1.25f,
            tip.x,
            tip.y + dropSize * 1.25f,
        )
        cubicTo(
            tip.x - dropSize * 0.55f,
            tip.y + dropSize * 1.25f,
            tip.x - dropSize * 0.65f,
            tip.y + dropSize * 0.65f,
            tip.x,
            tip.y,
        )
        close()
    }
    drawPath(
        path = dropPath,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFB3E5FC), TEAR_BLUE),
            startY = tip.y,
            endY = tip.y + dropSize * 1.25f,
        ),
    )
    drawCircle(
        color = Color(0xFFE3F2FD),
        radius = dropSize * 0.16f,
        center = Offset(tip.x - dropSize * 0.16f, tip.y + dropSize * 0.72f),
    )
}

private fun DrawScope.drawBlushCheek(center: Offset, rx: Float, ry: Float, alpha: Float) {
    rotate(degrees = HEAD_TILT_DEG, pivot = center) {
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    BLUSH_ROSE.copy(alpha = 0.78f * alpha),
                    BLUSH_ROSE.copy(alpha = 0.35f * alpha),
                    Color.Transparent,
                ),
                center = center,
                radius = rx,
            ),
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
        )
        val lineStroke = max(1.2f, rx * 0.08f)
        for (i in -1..1) {
            val lx = center.x + i * rx * 0.34f
            drawLine(
                color = HEART_ROSE.copy(alpha = 0.62f * alpha),
                start = Offset(lx - rx * 0.12f, center.y + ry * 0.38f),
                end = Offset(lx + rx * 0.12f, center.y - ry * 0.38f),
                strokeWidth = lineStroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawEyeHeart(center: Offset, heartSize: Float) {
    rotate(degrees = HEAD_TILT_DEG, pivot = center) {
        val heartPath = buildHeartPath(center, heartSize)
        drawPath(
            path = heartPath,
            brush = Brush.verticalGradient(
                colors = listOf(HEART_LIGHT, HEART_ROSE),
                startY = center.y - heartSize * 0.5f,
                endY = center.y + heartSize * 0.5f,
            ),
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.88f),
            radius = heartSize * 0.12f,
            center = Offset(center.x - heartSize * 0.22f, center.y - heartSize * 0.18f),
        )
    }
}

private fun DrawScope.drawWavingPaw(center: Offset, radius: Float, waveAngleDeg: Float) {
    val pivot = Offset(center.x, center.y + radius * 0.65f)
    rotate(degrees = waveAngleDeg, pivot = pivot) {
        // Soft drop shadow
        drawCircle(
            color = Color(0x22331122),
            radius = radius * 1.04f,
            center = Offset(center.x, center.y + radius * 0.10f),
        )
        // Cream fur paw silhouette
        drawOval(
            color = Color(0xFFFFF8F2),
            topLeft = Offset(center.x - radius, center.y - radius * 0.92f),
            size = Size(radius * 2f, radius * 1.88f),
        )
        drawOval(
            color = Color(0xFF6B5046),
            topLeft = Offset(center.x - radius, center.y - radius * 0.92f),
            size = Size(radius * 2f, radius * 1.88f),
            style = Stroke(width = max(1.4f, radius * 0.08f)),
        )
        // Three cute pink toe beans
        val beanOffsets = listOf(
            Offset(-radius * 0.44f, -radius * 0.34f),
            Offset(0f, -radius * 0.50f),
            Offset(radius * 0.44f, -radius * 0.34f),
        )
        beanOffsets.forEach { offset ->
            drawOval(
                color = Color(0xFFF48FB1),
                topLeft = Offset(center.x + offset.x - radius * 0.17f, center.y + offset.y - radius * 0.20f),
                size = Size(radius * 0.34f, radius * 0.40f),
            )
        }
        // Central pink heart pad
        drawPath(
            path = buildHeartPath(Offset(center.x, center.y + radius * 0.24f), radius * 0.72f),
            color = Color(0xFFFF6B9E),
        )
    }
}

private fun DrawScope.drawRisingHearts(t: Float, animationsEnabled: Boolean) {
    val specs = listOf(
        Triple(0.18f, 0.38f, 0.0f),
        Triple(0.83f, 0.34f, 0.35f),
        Triple(0.24f, 0.27f, 0.68f),
    )
    specs.forEachIndexed { idx, (nx, baseNy, phaseShift) ->
        val progress = if (animationsEnabled) ((t * 0.48f + phaseShift) % 1f) else (0.25f + idx * 0.2f)
        val alpha = (1f - progress).coerceIn(0f, 1f)
        val sway = sin(progress * 2f * PI.toFloat()) * size.width * 0.025f
        val center = Offset(
            x = size.width * nx + sway,
            y = size.height * (baseNy - progress * 0.22f),
        )
        val hSize = size.minDimension * (0.056f + 0.012f * (idx % 2))
        val color = if (idx % 2 == 0) HEART_ROSE else Color(0xFFFF7AA8)
        drawPath(
            path = buildHeartPath(center, hSize),
            color = color.copy(alpha = alpha * 0.92f),
        )
    }
}

private fun DrawScope.drawFloatingZzz(
    t: Float,
    animationsEnabled: Boolean,
    zLargeLayout: androidx.compose.ui.text.TextLayoutResult,
    zMidLayout: androidx.compose.ui.text.TextLayoutResult,
    zSmallLayout: androidx.compose.ui.text.TextLayoutResult,
) {
    val items = listOf(
        Triple(zLargeLayout, 0.67f to 0.22f, 0.0f),
        Triple(zMidLayout, 0.74f to 0.14f, 0.33f),
        Triple(zSmallLayout, 0.80f to 0.08f, 0.66f),
    )
    items.forEach { (layout, baseNorm, shift) ->
        val progress = if (animationsEnabled) ((t * 0.42f + shift) % 1f) else (0.3f + shift * 0.3f)
        val alpha = (sin(progress * PI.toFloat())).coerceIn(0.15f, 1f)
        val topLeft = Offset(
            x = size.width * (baseNorm.first + 0.04f * progress),
            y = size.height * (baseNorm.second - 0.09f * progress),
        )
        drawText(
            textLayoutResult = layout,
            alpha = alpha,
            topLeft = topLeft,
        )
    }
}

private fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x + radius * 0.14f, center.y - radius * 0.14f, center.x + radius, center.y)
        quadraticTo(center.x + radius * 0.14f, center.y + radius * 0.14f, center.x, center.y + radius)
        quadraticTo(center.x - radius * 0.14f, center.y + radius * 0.14f, center.x - radius, center.y)
        quadraticTo(center.x - radius * 0.14f, center.y - radius * 0.14f, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = color)
    drawCircle(color = Color.White.copy(alpha = 0.9f), radius = radius * 0.20f, center = center)
}

private fun DrawScope.drawTailWagAura(center: Offset, radius: Float, wagPhase: Float) {
    val wagColor = if (ReetuColors.isPinkTheme) BLUSH_ROSE else GOLD_SPARKLE
    val shiftX = radius * 0.26f * wagPhase
    val strokeW = max(1.6f, radius * 0.10f)
    for (i in 0..1) {
        val r = radius * (0.72f + i * 0.28f)
        drawArc(
            color = wagColor.copy(alpha = 0.55f - i * 0.18f),
            startAngle = -52f + wagPhase * 16f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(center.x + shiftX - r, center.y - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = strokeW, cap = StrokeCap.Round),
        )
    }
    drawSparkle(
        center = Offset(center.x + shiftX + radius * 0.55f, center.y - radius * 0.52f),
        radius = radius * 0.34f,
        color = wagColor.copy(alpha = 0.85f),
    )
}

private fun DrawScope.drawListeningArcs(color: Color, wave: Float, rms: Float) {
    val strokeW = max(1.8f, size.minDimension * 0.012f)
    val reach = size.minDimension * (0.045f + 0.025f * rms + 0.015f * wave)
    val alpha = 0.42f + 0.38f * wave
    val leftAnchor = Offset(size.width * 0.16f, size.height * 0.30f)
    drawArc(
        color = color.copy(alpha = alpha),
        startAngle = 140f,
        sweepAngle = 60f,
        useCenter = false,
        topLeft = Offset(leftAnchor.x - reach, leftAnchor.y - reach),
        size = Size(reach * 2f, reach * 2f),
        style = Stroke(width = strokeW, cap = StrokeCap.Round),
    )
    val rightAnchor = Offset(size.width * 0.84f, size.height * 0.22f)
    drawArc(
        color = color.copy(alpha = alpha),
        startAngle = -40f,
        sweepAngle = 60f,
        useCenter = false,
        topLeft = Offset(rightAnchor.x - reach, rightAnchor.y - reach),
        size = Size(reach * 2f, reach * 2f),
        style = Stroke(width = strokeW, cap = StrokeCap.Round),
    )
}

private fun buildHeartPath(center: Offset, size: Float): Path {
    val half = size * 0.5f
    return Path().apply {
        moveTo(center.x, center.y + half * 0.88f)
        cubicTo(
            center.x - half * 1.15f,
            center.y + half * 0.22f,
            center.x - half * 1.05f,
            center.y - half * 0.78f,
            center.x,
            center.y - half * 0.30f,
        )
        cubicTo(
            center.x + half * 1.05f,
            center.y - half * 0.78f,
            center.x + half * 1.15f,
            center.y + half * 0.22f,
            center.x,
            center.y + half * 0.88f,
        )
        close()
    }
}

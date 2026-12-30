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
    // v2.1: the static bitmap kitten is replaced by the fully articulated procedural cat.
    ArticulatedCatCharacter(
        pose = pose,
        orbState = orbState,
        settings = settings,
        rmsLevel = rmsLevel,
        bubbleText = bubbleText,
        showBubble = showBubble,
        characterSize = characterSize,
        onTap = onTap,
        modifier = modifier,
    )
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

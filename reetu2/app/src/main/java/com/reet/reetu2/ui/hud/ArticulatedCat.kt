package com.reet.reetu2.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Shared palette for the articulated kitten renderer (Compose + overlay). */
internal object CatPalette {
    val outline = Color(0xFFC98E77)
    val furDark = Color(0xFFF4C8AE)
    val furMid = Color(0xFFFFDCC5)
    val furLight = Color(0xFFFFF5EA)
    val belly = Color(0xFFFFFAF3)
    val patch = Color(0xFFF6BE98)
    val stripe = Color(0xFFE6A98A)
    val earInner = Color(0xFFFFD2DD)
    val earInnerDeep = Color(0xFFFF9DB4)
    val eyeWhite = Color(0xFFFFFDF9)
    val eyeDark = Color(0xFF3A221A)
    val irisTop = Color(0xFF9C5A30)
    val irisBottom = Color(0xFFFFC56A)
    val nose = Color(0xFFFF8FA3)
    val mouth = Color(0xFF7A3B36)
    val tongue = Color(0xFFFF8FA8)
    val cheek = Color(0xFFFF6F9F)
    val heart = Color(0xFFFF4D8D)
    val heartLight = Color(0xFFFFA6C8)
    val gold = Color(0xFFFFC94D)
    val goldDeep = Color(0xFFE09A1F)
    val tear = Color(0xFF7CC4FF)
    val bow = Color(0xFFFF6F9F)
    val bowDeep = Color(0xFFE84E84)
}

private val CatZzzPink = Color(0xFFF48FB1)
private val CatZzzLavender = Color(0xFFCE93D8)

private data class Pt(val x: Float, val y: Float)

private fun rotateAround(base: Pt, point: Pt, deg: Float): Pt {
    val r = Math.toRadians(deg.toDouble())
    val c = cos(r).toFloat()
    val s = sin(r).toFloat()
    val dx = point.x - base.x
    val dy = point.y - base.y
    return Pt(base.x + dx * c - dy * s, base.y + dx * s + dy * c)
}

private fun lerpPt(a: Pt, b: Pt, t: Float): Pt = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

private fun heartPath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    moveTo(cx, cy + r * 0.85f)
    cubicTo(cx - r * 1.25f, cy + r * 0.15f, cx - r * 0.95f, cy - r * 0.95f, cx, cy - r * 0.25f)
    cubicTo(cx + r * 0.95f, cy - r * 0.95f, cx + r * 1.25f, cy + r * 0.15f, cx, cy + r * 0.85f)
    close()
}

private fun starPath(cx: Float, cy: Float, outer: Float, inner: Float): Path = Path().apply {
    for (i in 0 until 8) {
        val angle = (-PI / 2.0) + i * (PI / 4.0)
        val r = if (i % 2 == 0) outer else inner
        val px = cx + (cos(angle) * r).toFloat()
        val py = cy + (sin(angle) * r).toFloat()
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
}

/**
 * High-detail procedural articulated kitten: independent head/ears/eyes/pupils/body/
 * paws/tail driven by [CatMotionEngine], with touch squish, drag look-around, audio
 * lip-sync, listening aura and particle accents. No static bitmap is used.
 */
@Composable
fun ArticulatedCatCharacter(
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
    val speedMultiplier = settings.animationSpeed.durationMultiplier.coerceIn(0.5f, 2.0f)
    val stickerAlpha = settings.characterOpacity.coerceIn(0.30f, 1.0f)

    var time by remember { mutableFloatStateOf(0f) }
    var smoothedRms by remember { mutableFloatStateOf(0f) }
    var tapPulse by remember { mutableFloatStateOf(0f) }
    var pressed by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var viewSize by remember { mutableFloatStateOf(1f) }
    val animator = remember { CatAnimator() }
    var frame by remember { mutableStateOf(CatMotionEngine.frame(pose, orbState, 0f, rmsLevel)) }

    val latestPose by rememberUpdatedState(pose)
    val latestOrb by rememberUpdatedState(orbState)
    val latestRms by rememberUpdatedState(rmsLevel)
    val currentOnTap by rememberUpdatedState(onTap)

    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) {
            frame = animator.snap(
                pose = latestPose,
                orbState = latestOrb,
                timeSeconds = 0f,
                rms = 0f,
                idleStep = 0,
                interaction = CatInteraction(pressed, dragX, dragY, tapPulse),
            )
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    time += dt / speedMultiplier
                    smoothedRms += (latestRms.coerceIn(0f, 1f) - smoothedRms) * (dt * 16f).coerceIn(0.05f, 1f)
                    tapPulse = (tapPulse * exp(-dt * 7f)).coerceIn(0f, 1f)
                    frame = animator.advance(
                        dtSeconds = dt,
                        pose = latestPose,
                        orbState = latestOrb,
                        timeSeconds = time,
                        rms = smoothedRms,
                        idleStep = (time / 7f).toInt(),
                        interaction = CatInteraction(pressed, dragX, dragY, tapPulse),
                    )
                }
                lastNanos = now
            }
        }
    }

    // Keep a static frame responsive to pose/touch when animations are disabled.
    LaunchedEffect(animationsEnabled, pose, orbState, pressed, dragX, dragY) {
        if (!animationsEnabled) {
            frame = animator.snap(
                pose = pose,
                orbState = orbState,
                timeSeconds = 0f,
                rms = 0f,
                idleStep = 0,
                interaction = CatInteraction(pressed, dragX, dragY, tapPulse),
            )
        }
    }

    val auraColor = if (com.reet.reetu2.ui.theme.ReetuColors.isPinkTheme) {
        com.reet.reetu2.ui.theme.ReetuColors.accent
    } else {
        com.reet.reetu2.ui.theme.ReetuColors.energyGold
    }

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
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }

        val baseModifier = Modifier
            .size(characterSize)
            .onSizeChanged { viewSize = it.width.coerceAtLeast(1).toFloat() }
            .semantics {
                if (onTap != null) {
                    role = Role.Button
                    onClick(label = "Talk to Reet") {
                        currentOnTap?.invoke()
                        true
                    }
                }
                contentDescription = cd
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                        }
                    },
                    onTap = {
                        tapPulse = 1f
                        currentOnTap?.invoke()
                    },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { pressed = true },
                    onDragEnd = {
                        pressed = false
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragCancel = {
                        pressed = false
                        dragX = 0f
                        dragY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val unit = viewSize * 0.32f
                        dragX = (dragX + dragAmount.x / unit).coerceIn(-1f, 1f)
                        dragY = (dragY + dragAmount.y / unit).coerceIn(-1f, 1f)
                    },
                )
            }

        Box(
            modifier = baseModifier,
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawArticulatedCat(
                    frame = frame,
                    t = time,
                    auraColor = auraColor,
                    animationsEnabled = animationsEnabled,
                    alpha = stickerAlpha,
                )
            }
        }
    }
}

private fun DrawScope.drawArticulatedCat(
    frame: CatFrame,
    t: Float,
    auraColor: Color,
    animationsEnabled: Boolean,
    alpha: Float,
) {
    val s = min(size.width, size.height)
    if (s <= 1f) return
    val left = (size.width - s) * 0.5f
    val top = (size.height - s) * 0.5f
    fun X(v: Float) = left + v * s
    fun Y(v: Float) = top + v * s
    fun O(x: Float, y: Float) = Offset(X(x), Y(y))
    val animT = if (animationsEnabled) t else 0f
    val hopPx = -frame.hop * 0.075f * s
    val bodyPivot = O(0.50f, 0.88f)

    // 1) Soft aura / listening-speaking halo behind the kitten.
    if (frame.aura > 0.02f) {
        val pulse = 0.5f + 0.5f * sin(animT * 4.5f)
        val radius = s * (0.34f + 0.05f * frame.aura + 0.025f * pulse)
        val center = O(0.50f, 0.48f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    auraColor.copy(alpha = (0.30f * frame.aura * alpha).coerceIn(0f, 0.5f)),
                    auraColor.copy(alpha = (0.10f * frame.aura * alpha).coerceIn(0f, 0.3f)),
                    Color.Transparent,
                ),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
        for (i in 0 until 2) {
            val r = s * (0.275f + i * 0.045f + 0.012f * sin(animT * 4.5f + i * 0.8f))
            val strokeAlpha = ((0.55f - i * 0.18f) * (0.35f + 0.65f * frame.aura) * alpha).coerceIn(0f, 0.7f)
            if (strokeAlpha > 0.01f) {
                val stroke = Stroke(width = s * 0.010f, cap = StrokeCap.Round)
                // left arc
                drawArc(
                    color = auraColor.copy(alpha = strokeAlpha),
                    startAngle = 140f + i * 6f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = Offset(center.x - r, center.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke,
                )
                // right arc
                drawArc(
                    color = auraColor.copy(alpha = strokeAlpha),
                    startAngle = -32f - i * 6f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = Offset(center.x - r, center.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke,
                )
            }
        }
    }

    // 2) Ground contact shadow (shrinks slightly while hopping).
    val shadowRx = s * 0.225f * (1f - 0.28f * frame.hop)
    val shadowRy = s * 0.036f * (1f - 0.25f * frame.hop)
    drawOval(
        color = Color(0xFF5A2A3A).copy(alpha = (0.16f - 0.05f * frame.hop) * alpha),
        topLeft = Offset(X(0.50f + frame.bodyOffsetX * 0.4f) - shadowRx, Y(0.89f) - shadowRy),
        size = Size(shadowRx * 2f, shadowRy * 2f),
    )

    // 3) Whole cat body group: tilt around ground pivot, then hop/offset translate.
    rotate(degrees = frame.bodyTiltDeg, pivot = bodyPivot) {
        translate(left = frame.bodyOffsetX * s, top = hopPx + frame.bodyOffsetY * s) {
            // ---- Tail (behind body) ----
            val wag = frame.tailWag
            val curl = frame.tailCurl
            val tailBase = Pt(0.64f, 0.755f)
            val tailC1 = Pt(0.77f + 0.02f * wag, 0.79f - 0.04f * curl)
            val tailC2 = Pt(0.93f + 0.035f * wag, 0.74f - 0.25f * curl)
            val tailTip = Pt(
                0.83f + 0.13f * wag,
                0.70f - 0.34f * curl + 0.04f * abs(wag),
            )
            val tailPath = Path().apply {
                moveTo(X(tailBase.x), Y(tailBase.y))
                cubicTo(
                    X(tailC1.x), Y(tailC1.y),
                    X(tailC2.x), Y(tailC2.y),
                    X(tailTip.x), Y(tailTip.y),
                )
            }
            drawPath(
                path = tailPath,
                color = CatPalette.outline.copy(alpha = 0.85f * alpha),
                style = Stroke(width = s * 0.096f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = tailPath,
                brush = Brush.linearGradient(
                    colors = listOf(CatPalette.furLight, CatPalette.furMid, CatPalette.furDark),
                    start = O(tailBase.x, tailBase.y),
                    end = O(tailTip.x, tailTip.y),
                ),
                style = Stroke(width = s * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                alpha = alpha,
            )
            drawPath(
                path = tailPath,
                color = Color.White.copy(alpha = 0.5f * alpha),
                style = Stroke(width = s * 0.016f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawCircle(
                color = CatPalette.furLight,
                radius = s * 0.038f,
                center = O(tailTip.x, tailTip.y),
                alpha = alpha,
            )

            // ---- Body ----
            val bodyCenter = O(0.50f, 0.715f)
            val bodyRx = 0.205f * frame.bodyStretchX * s
            val bodyRy = 0.178f * frame.bodyStretchY * s
            val bodyTopLeft = Offset(bodyCenter.x - bodyRx, bodyCenter.y - bodyRy)
            val bodySize = Size(bodyRx * 2f, bodyRy * 2f)
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(CatPalette.furLight, CatPalette.furMid, CatPalette.furDark),
                    startY = bodyCenter.y - bodyRy,
                    endY = bodyCenter.y + bodyRy,
                ),
                topLeft = bodyTopLeft,
                size = bodySize,
                alpha = alpha,
            )
            drawOval(
                color = CatPalette.outline.copy(alpha = 0.9f * alpha),
                topLeft = bodyTopLeft,
                size = bodySize,
                style = Stroke(width = s * 0.012f),
            )
            // Belly fluff
            val bellyRx = 0.128f * frame.bodyStretchX * s
            val bellyRy = 0.130f * frame.bodyStretchY * s
            val bellyCenter = O(0.50f, 0.752f)
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.95f), CatPalette.belly, CatPalette.furMid.copy(alpha = 0.8f)),
                    startY = bellyCenter.y - bellyRy,
                    endY = bellyCenter.y + bellyRy,
                ),
                topLeft = Offset(bellyCenter.x - bellyRx, bellyCenter.y - bellyRy),
                size = Size(bellyRx * 2f, bellyRy * 2f),
                alpha = alpha,
            )

            // ---- Hind paws ----
            fun drawHindPaw(cx: Float) {
                val rx = 0.090f * frame.bodyStretchX * s
                val ry = 0.052f * s
                val cy = Y(0.852f)
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(CatPalette.furLight, CatPalette.furMid),
                        startY = cy - ry,
                        endY = cy + ry,
                    ),
                    topLeft = Offset(X(cx) - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    alpha = alpha,
                )
                drawOval(
                    color = CatPalette.outline.copy(alpha = 0.85f * alpha),
                    topLeft = Offset(X(cx) - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = s * 0.010f),
                )
                val toeColor = CatPalette.outline.copy(alpha = 0.75f * alpha)
                for (k in -1..1) {
                    val tx = X(cx) + k * rx * 0.30f
                    drawLine(
                        color = toeColor,
                        start = Offset(tx, cy + ry * 0.10f),
                        end = Offset(tx, cy + ry * 0.62f),
                        strokeWidth = s * 0.009f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            drawHindPaw(0.355f)
            drawHindPaw(0.645f)

            // ---- Front legs/paws (articulated) ----
            fun drawFrontPaw(shoulderX: Float, angleDeg: Float, lift: Float, mirrored: Boolean) {
                val rad = Math.toRadians(angleDeg.toDouble())
                val len = s * (0.155f - 0.018f * lift)
                val sx = X(shoulderX)
                val sy = Y(0.70f)
                val ex = sx - sin(rad).toFloat() * len
                val ey = sy + cos(rad).toFloat() * len
                drawLine(
                    color = CatPalette.outline.copy(alpha = 0.8f * alpha),
                    start = Offset(sx, sy),
                    end = Offset(ex, ey),
                    strokeWidth = s * 0.082f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(CatPalette.furMid, CatPalette.furLight),
                        startY = sy,
                        endY = ey + s * 0.04f,
                    ),
                    start = Offset(sx, sy),
                    end = Offset(ex, ey),
                    strokeWidth = s * 0.064f,
                    cap = StrokeCap.Round,
                    alpha = alpha,
                )
                val pawR = s * 0.051f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(CatPalette.furLight, CatPalette.furMid),
                        center = Offset(ex, ey),
                        radius = pawR,
                    ),
                    radius = pawR,
                    center = Offset(ex, ey),
                    alpha = alpha,
                )
                drawCircle(
                    color = CatPalette.outline.copy(alpha = 0.85f * alpha),
                    radius = pawR,
                    center = Offset(ex, ey),
                    style = Stroke(width = s * 0.010f),
                )
                val raised = lift > 0.05f || abs(angleDeg) > 25f
                if (raised) {
                    // Cute pink toe beans on raised/waving paw.
                    rotate(degrees = angleDeg, pivot = Offset(ex, ey)) {
                        drawOval(
                            color = CatPalette.cheek.copy(alpha = 0.85f * alpha),
                            topLeft = Offset(ex - pawR * 0.42f, ey - pawR * 0.05f),
                            size = Size(pawR * 0.84f, pawR * 0.62f),
                        )
                        for (k in -1..1) {
                            drawCircle(
                                color = CatPalette.cheek.copy(alpha = 0.8f * alpha),
                                radius = pawR * 0.17f,
                                center = Offset(ex + k * pawR * 0.34f, ey - pawR * 0.42f),
                            )
                        }
                    }
                } else {
                    val toeColor = CatPalette.outline.copy(alpha = 0.7f * alpha)
                    for (k in -1..1) {
                        val tx = ex + k * pawR * 0.34f
                        drawLine(
                            color = toeColor,
                            start = Offset(tx, ey + pawR * 0.12f),
                            end = Offset(tx, ey + pawR * 0.58f),
                            strokeWidth = s * 0.008f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            drawFrontPaw(0.43f, frame.leftPawAngleDeg + frame.leftPawLift * 22f, frame.leftPawLift, mirrored = false)
            drawFrontPaw(0.57f, frame.rightPawAngleDeg - frame.rightPawLift * 18f, frame.rightPawLift, mirrored = true)

            // ---- Chest fluff ----
            val chestPath = Path().apply {
                moveTo(X(0.438f), Y(0.612f))
                quadraticTo(X(0.47f), Y(0.672f), X(0.50f), Y(0.648f))
                quadraticTo(X(0.53f), Y(0.672f), X(0.562f), Y(0.612f))
                close()
            }
            drawPath(path = chestPath, color = CatPalette.belly, alpha = alpha)

            // ---- Collar + golden bell ----
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFFFF8FB0), Color(0xFFFF5F8A), Color(0xFFFF8FB0)),
                ),
                topLeft = O(0.413f, 0.588f),
                size = Size(s * 0.174f, s * 0.030f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.015f),
                alpha = alpha,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFF2B8), CatPalette.gold, CatPalette.goldDeep),
                    center = O(0.493f, 0.622f),
                    radius = s * 0.032f,
                ),
                radius = s * 0.028f,
                center = O(0.50f, 0.630f),
                alpha = alpha,
            )
            drawCircle(
                color = CatPalette.goldDeep.copy(alpha = 0.9f * alpha),
                radius = s * 0.028f,
                center = O(0.50f, 0.630f),
                style = Stroke(width = s * 0.007f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.85f * alpha),
                radius = s * 0.007f,
                center = O(0.492f, 0.622f),
            )
            drawCircle(
                color = CatPalette.goldDeep.copy(alpha = 0.9f * alpha),
                radius = s * 0.006f,
                center = O(0.50f, 0.634f),
            )

            // ---- Head group (tilt + offset) ----
            val neckPivot = O(0.50f, 0.585f)
            rotate(degrees = frame.headTiltDeg, pivot = neckPivot) {
                translate(left = frame.headOffsetX * s, top = frame.headOffsetY * s) {
                    val hx = 0.50f
                    val hy = 0.445f
                    val headRx = 0.205f * s
                    val headRy = 0.176f * s

                    // Ears (behind head shape).
                    fun drawCatEar(isLeft: Boolean, twitchDeg: Float) {
                        val dir = if (isLeft) -1f else 1f
                        val baseOuter = Pt(hx + dir * 0.195f, 0.345f)
                        val baseInner = Pt(hx + dir * 0.095f, 0.300f)
                        val flatten = frame.earFlatten.coerceIn(0f, 1f)
                        val origTip = Pt(hx + dir * 0.225f, 0.150f)
                        val loweredTip = Pt(
                            origTip.x + dir * flatten * 0.085f,
                            baseOuter.y + (origTip.y - baseOuter.y) * (1f - 0.68f * flatten),
                        )
                        val basePivot = lerpPt(baseOuter, baseInner, 0.5f)
                        val tip = rotateAround(basePivot, loweredTip, -twitchDeg * dir)
                        val baseOuterR = rotateAround(basePivot, baseOuter, -twitchDeg * dir)
                        val baseInnerR = rotateAround(basePivot, baseInner, -twitchDeg * dir)

                        val earPath = Path().apply {
                            moveTo(X(baseInnerR.x), Y(baseInnerR.y))
                            quadraticTo(
                                X(lerpPt(baseInnerR, tip, 0.70f).x + dir * 0.015f),
                                Y(lerpPt(baseInnerR, tip, 0.70f).y - 0.015f),
                                X(tip.x),
                                Y(tip.y),
                            )
                            quadraticTo(
                                X(lerpPt(baseOuterR, tip, 0.72f).x + dir * 0.012f),
                                Y(lerpPt(baseOuterR, tip, 0.72f).y + 0.010f),
                                X(baseOuterR.x),
                                Y(baseOuterR.y),
                            )
                            close()
                        }
                        drawPath(
                            path = earPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(CatPalette.furMid, CatPalette.furLight),
                                startY = Y(min(tip.y, baseOuterR.y)),
                                endY = Y(max(baseOuterR.y, baseInnerR.y)),
                            ),
                            alpha = alpha,
                        )
                        drawPath(
                            path = earPath,
                            color = CatPalette.outline.copy(alpha = 0.9f * alpha),
                            style = Stroke(width = s * 0.011f, join = StrokeJoin.Round),
                        )
                        // Inner pink ear
                        val centroid = Pt(
                            (baseInnerR.x + baseOuterR.x + tip.x) / 3f,
                            (baseInnerR.y + baseOuterR.y + tip.y) / 3f,
                        )
                        fun inner(p: Pt): Pt = lerpPt(centroid, p, 0.62f)
                        val iInner = inner(baseInnerR)
                        val iOuter = inner(baseOuterR)
                        val iTip = inner(tip)
                        val innerPath = Path().apply {
                            moveTo(X(iInner.x), Y(iInner.y))
                            quadraticTo(X(iTip.x + dir * 0.006f), Y(iTip.y - 0.004f), X(iTip.x), Y(iTip.y))
                            quadraticTo(X(iOuter.x + dir * 0.004f), Y(iOuter.y), X(iOuter.x), Y(iOuter.y))
                            close()
                        }
                        drawPath(
                            path = innerPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(CatPalette.earInnerDeep, CatPalette.earInner),
                                startY = Y(iTip.y),
                                endY = Y(iOuter.y),
                            ),
                            alpha = 0.95f * alpha,
                        )
                    }
                    drawCatEar(isLeft = true, twitchDeg = frame.earLeftDeg)
                    drawCatEar(isLeft = false, twitchDeg = frame.earRightDeg)

                    // Head oval with warm gradient shading.
                    val headRectTopLeft = Offset(X(hx) - headRx, Y(hy) - headRy)
                    val headSize = Size(headRx * 2f, headRy * 2f)
                    val headPath = Path().apply {
                        addOval(
                            androidx.compose.ui.geometry.Rect(
                                X(hx) - headRx,
                                Y(hy) - headRy,
                                X(hx) + headRx,
                                Y(hy) + headRy,
                            ),
                        )
                    }
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(CatPalette.furLight, CatPalette.furLight, CatPalette.furMid, CatPalette.furDark),
                            center = Offset(X(hx - 0.03f), Y(hy - 0.05f)),
                            radius = headRx * 1.45f,
                        ),
                        topLeft = headRectTopLeft,
                        size = headSize,
                        alpha = alpha,
                    )
                    // Calico patches + forehead markings clipped to head.
                    clipPath(headPath) {
                        drawCircle(
                            color = CatPalette.patch.copy(alpha = 0.80f * alpha),
                            radius = s * 0.088f,
                            center = O(hx + 0.118f, hy - 0.105f),
                        )
                        drawCircle(
                            color = CatPalette.patch.copy(alpha = 0.46f * alpha),
                            radius = s * 0.062f,
                            center = O(hx - 0.150f, hy - 0.085f),
                        )
                        val markColor = CatPalette.stripe.copy(alpha = 0.75f * alpha)
                        for (i in -1..1) {
                            val sx = X(hx + i * 0.042f)
                            drawLine(
                                color = markColor,
                                start = Offset(sx, Y(hy - 0.165f)),
                                end = Offset(sx + i * 0.008f * s, Y(hy - 0.118f)),
                                strokeWidth = s * 0.014f,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                    drawOval(
                        color = CatPalette.outline.copy(alpha = 0.9f * alpha),
                        topLeft = headRectTopLeft,
                        size = headSize,
                        style = Stroke(width = s * 0.013f),
                    )

                    // Little pink polka-dot bow near right ear (Reet identity).
                    rotate(degrees = 18f, pivot = O(hx + 0.150f, hy - 0.135f)) {
                        val bcx = X(hx + 0.150f)
                        val bcy = Y(hy - 0.135f)
                        fun bowWing(sign: Float) {
                            val wing = Path().apply {
                                moveTo(bcx, bcy)
                                quadraticTo(bcx + sign * s * 0.060f, bcy - s * 0.048f, bcx + sign * s * 0.078f, bcy - s * 0.004f)
                                quadraticTo(bcx + sign * s * 0.060f, bcy + s * 0.042f, bcx, bcy)
                                close()
                            }
                            drawPath(path = wing, color = CatPalette.bow.copy(alpha = alpha))
                            drawPath(
                                path = wing,
                                color = CatPalette.bowDeep.copy(alpha = 0.85f * alpha),
                                style = Stroke(width = s * 0.006f, join = StrokeJoin.Round),
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.9f * alpha),
                                radius = s * 0.007f,
                                center = Offset(bcx + sign * s * 0.040f, bcy - s * 0.004f),
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.85f * alpha),
                                radius = s * 0.005f,
                                center = Offset(bcx + sign * s * 0.057f, bcy + s * 0.018f),
                            )
                        }
                        bowWing(-1f)
                        bowWing(1f)
                        drawCircle(color = CatPalette.bowDeep.copy(alpha = alpha), radius = s * 0.021f, center = Offset(bcx, bcy))
                        drawCircle(color = Color(0xFFFFC2D8).copy(alpha = alpha), radius = s * 0.012f, center = Offset(bcx, bcy))
                    }

                    // ---- Eyes ----
                    val eyeY = hy - 0.008f
                    val leftEye = Pt(hx - 0.080f, eyeY)
                    val rightEye = Pt(hx + 0.080f, eyeY)
                    val eyeRx = 0.045f * s
                    val eyeRy = 0.056f * s

                    fun drawClosedArc(center: Pt, happy: Boolean, strokeColor: Color, width: Float) {
                        val path = Path().apply {
                            if (happy) {
                                moveTo(X(center.x) - eyeRx * 0.92f, Y(center.y) + eyeRy * 0.24f)
                                quadraticTo(X(center.x), Y(center.y) - eyeRy * 0.86f, X(center.x) + eyeRx * 0.92f, Y(center.y) + eyeRy * 0.24f)
                            } else {
                                moveTo(X(center.x) - eyeRx * 0.92f, Y(center.y) - eyeRy * 0.10f)
                                quadraticTo(X(center.x), Y(center.y) + eyeRy * 0.58f, X(center.x) + eyeRx * 0.92f, Y(center.y) - eyeRy * 0.10f)
                            }
                        }
                        drawPath(
                            path = path,
                            color = strokeColor,
                            style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        // Tiny outer lash
                        drawLine(
                            color = strokeColor,
                            start = Offset(X(center.x) + eyeRx * 0.86f, Y(center.y) + eyeRy * 0.16f),
                            end = Offset(X(center.x) + eyeRx * 1.16f, Y(center.y) + eyeRy * 0.02f),
                            strokeWidth = width * 0.72f,
                            cap = StrokeCap.Round,
                        )
                    }

                    fun drawOpenEye(center: Pt) {
                        val open = frame.eyeOpen.coerceIn(0.05f, 1f)
                        val ovalRect = androidx.compose.ui.geometry.Rect(
                            X(center.x) - eyeRx,
                            Y(center.y) - eyeRy,
                            X(center.x) + eyeRx,
                            Y(center.y) + eyeRy,
                        )
                        if (open < 0.16f) {
                            drawClosedArc(center, happy = false, strokeColor = CatPalette.eyeDark.copy(alpha = alpha), width = s * 0.014f)
                            return
                        }
                        val eyeOval = Path().apply { addOval(ovalRect) }
                        clipPath(eyeOval) {
                            drawRect(
                                color = CatPalette.eyeWhite.copy(alpha = alpha),
                                topLeft = ovalRect.topLeft,
                                size = ovalRect.size,
                            )
                            val irisCx = X(center.x) + frame.pupilX * 0.016f * s
                            val irisCy = Y(center.y) + frame.pupilY * 0.014f * s + eyeRy * 0.05f
                            val irisRx = eyeRx * 0.88f
                            val irisRy = eyeRy * 0.92f
                            drawOval(
                                brush = Brush.verticalGradient(
                                    colors = listOf(CatPalette.irisTop, Color(0xFFD88A45), CatPalette.irisBottom),
                                    startY = irisCy - irisRy,
                                    endY = irisCy + irisRy,
                                ),
                                topLeft = Offset(irisCx - irisRx, irisCy - irisRy),
                                size = Size(irisRx * 2f, irisRy * 2f),
                                alpha = alpha,
                            )
                            drawOval(
                                color = CatPalette.eyeDark.copy(alpha = 0.85f * alpha),
                                topLeft = Offset(irisCx - irisRx, irisCy - irisRy),
                                size = Size(irisRx * 2f, irisRy * 2f),
                                style = Stroke(width = s * 0.006f),
                            )
                            // Pupil
                            val pupilRx = eyeRx * 0.38f
                            val pupilRy = eyeRy * 0.60f
                            drawOval(
                                color = Color(0xFF1D1210).copy(alpha = alpha),
                                topLeft = Offset(irisCx - pupilRx, irisCy - pupilRy),
                                size = Size(pupilRx * 2f, pupilRy * 2f),
                            )
                            // Glossy highlights
                            drawCircle(
                                color = Color.White.copy(alpha = 0.95f * alpha),
                                radius = eyeRx * 0.30f,
                                center = Offset(irisCx - eyeRx * 0.32f, irisCy - eyeRy * 0.42f),
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.72f * alpha),
                                radius = eyeRx * 0.14f,
                                center = Offset(irisCx + eyeRx * 0.36f, irisCy + eyeRy * 0.30f),
                            )
                            // Eyelid closing (blink / shy / droop).
                            if (open < 0.97f) {
                                val lidHeight = (1f - open) * eyeRy * 2f
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(CatPalette.furMid, CatPalette.furLight),
                                        startY = ovalRect.top,
                                        endY = ovalRect.top + max(lidHeight, 0.01f),
                                    ),
                                    topLeft = ovalRect.topLeft,
                                    size = Size(eyeRx * 2f, lidHeight.coerceIn(0f, eyeRy * 2f)),
                                    alpha = alpha,
                                )
                                drawLine(
                                    color = CatPalette.eyeDark.copy(alpha = 0.9f * alpha),
                                    start = Offset(ovalRect.left, ovalRect.top + lidHeight),
                                    end = Offset(ovalRect.right, ovalRect.top + lidHeight),
                                    strokeWidth = s * 0.011f,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                        drawOval(
                            color = CatPalette.eyeDark.copy(alpha = 0.45f * alpha),
                            topLeft = ovalRect.topLeft,
                            size = ovalRect.size,
                            style = Stroke(width = s * 0.007f),
                        )
                    }

                    fun drawLoveEye(center: Pt) {
                        val pulse = 1f + 0.10f * sin(animT * 6.5f)
                        val r = s * 0.050f * pulse
                        val hp = heartPath(X(center.x), Y(center.y) + s * 0.004f, r)
                        drawPath(
                            path = hp,
                            brush = Brush.linearGradient(
                                colors = listOf(CatPalette.heartLight, CatPalette.heart),
                                start = Offset(X(center.x) - r, Y(center.y) - r),
                                end = Offset(X(center.x) + r, Y(center.y) + r),
                            ),
                            alpha = alpha,
                        )
                        drawPath(
                            path = hp,
                            color = Color(0xFFD62F72).copy(alpha = 0.8f * alpha),
                            style = Stroke(width = s * 0.007f, join = StrokeJoin.Round),
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.9f * alpha),
                            radius = r * 0.20f,
                            center = Offset(X(center.x) - r * 0.34f, Y(center.y) - r * 0.28f),
                        )
                    }

                    val darkStroke = CatPalette.eyeDark.copy(alpha = alpha)
                    when (frame.eyeMode) {
                        CatEyeMode.HAPPY -> {
                            drawClosedArc(leftEye, happy = true, strokeColor = darkStroke, width = s * 0.015f)
                            drawClosedArc(rightEye, happy = true, strokeColor = darkStroke, width = s * 0.015f)
                        }
                        CatEyeMode.SLEEPY -> {
                            drawClosedArc(leftEye, happy = false, strokeColor = darkStroke, width = s * 0.014f)
                            drawClosedArc(rightEye, happy = false, strokeColor = darkStroke, width = s * 0.014f)
                        }
                        CatEyeMode.LOVE -> {
                            drawLoveEye(leftEye)
                            drawLoveEye(rightEye)
                        }
                        CatEyeMode.SAD -> {
                            drawOpenEye(leftEye)
                            drawOpenEye(rightEye)
                            val browColor = CatPalette.eyeDark.copy(alpha = 0.8f * alpha)
                            drawLine(
                                color = browColor,
                                start = Offset(X(leftEye.x) - eyeRx * 0.85f, Y(leftEye.y) - eyeRy * 1.05f),
                                end = Offset(X(leftEye.x) + eyeRx * 0.55f, Y(leftEye.y) - eyeRy * 1.38f),
                                strokeWidth = s * 0.012f,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = browColor,
                                start = Offset(X(rightEye.x) + eyeRx * 0.85f, Y(rightEye.y) - eyeRy * 1.05f),
                                end = Offset(X(rightEye.x) - eyeRx * 0.55f, Y(rightEye.y) - eyeRy * 1.38f),
                                strokeWidth = s * 0.012f,
                                cap = StrokeCap.Round,
                            )
                            // Animated teardrop under left eye.
                            val tearR = s * (0.014f + 0.010f * frame.tear)
                            val tearX = X(leftEye.x) - eyeRx * 0.35f
                            val tearY = Y(leftEye.y) + eyeRy * 1.05f + frame.tear * s * 0.016f
                            val drop = Path().apply {
                                moveTo(tearX, tearY - tearR * 1.5f)
                                quadraticTo(tearX + tearR * 1.15f, tearY + tearR * 0.35f, tearX, tearY + tearR)
                                quadraticTo(tearX - tearR * 1.15f, tearY + tearR * 0.35f, tearX, tearY - tearR * 1.5f)
                                close()
                            }
                            drawPath(path = drop, color = CatPalette.tear.copy(alpha = 0.85f * alpha))
                            drawCircle(
                                color = Color.White.copy(alpha = 0.8f * alpha),
                                radius = tearR * 0.28f,
                                center = Offset(tearX - tearR * 0.25f, tearY - tearR * 0.10f),
                            )
                        }
                        CatEyeMode.OPEN -> {
                            drawOpenEye(leftEye)
                            if (frame.wink > 0.5f) {
                                drawClosedArc(rightEye, happy = true, strokeColor = darkStroke, width = s * 0.015f)
                            } else {
                                drawOpenEye(rightEye)
                            }
                        }
                    }

                    // ---- Whiskers ----
                    val whiskerColor = Color(0xFF9B7263).copy(alpha = 0.55f * alpha)
                    for (side in listOf(-1f, 1f)) {
                        val baseX = X(hx + side * 0.125f)
                        for (k in 0..1) {
                            val endX = X(hx + side * (0.235f))
                            val endY = Y(hy + 0.032f + k * 0.030f)
                            val midX = X(hx + side * 0.185f)
                            val midY = Y(hy + 0.040f + k * 0.012f) - k * 0.010f * s
                            val wp = Path().apply {
                                moveTo(baseX, Y(hy + 0.046f + k * 0.010f))
                                quadraticTo(midX, midY, endX, endY)
                            }
                            drawPath(
                                path = wp,
                                color = whiskerColor,
                                style = Stroke(width = s * 0.0065f, cap = StrokeCap.Round),
                            )
                        }
                    }

                    // ---- Blush ----
                    if (frame.blush > 0.02f) {
                        for (side in listOf(-1f, 1f)) {
                            val cx = X(hx + side * 0.132f)
                            val cy = Y(hy + 0.056f)
                            val rx = s * 0.050f
                            val ry = s * 0.026f
                            drawOval(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        CatPalette.cheek.copy(alpha = (0.62f * frame.blush * alpha).coerceIn(0f, 0.75f)),
                                        CatPalette.cheek.copy(alpha = (0.20f * frame.blush * alpha).coerceIn(0f, 0.4f)),
                                        Color.Transparent,
                                    ),
                                    center = Offset(cx, cy),
                                    radius = rx,
                                ),
                                topLeft = Offset(cx - rx, cy - ry),
                                size = Size(rx * 2f, ry * 2f),
                            )
                            if (frame.blush > 0.55f) {
                                val lc = CatPalette.heart.copy(alpha = 0.55f * alpha)
                                for (k in -1..1) {
                                    drawLine(
                                        color = lc,
                                        start = Offset(cx + k * rx * 0.38f - 0.004f * s, cy + ry * 0.45f),
                                        end = Offset(cx + k * rx * 0.38f + 0.010f * s, cy - ry * 0.45f),
                                        strokeWidth = s * 0.007f,
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                    }

                    // ---- Nose ----
                    val noseCx = X(hx)
                    val noseCy = Y(hy + 0.044f)
                    val noseW = s * 0.026f
                    val noseH = s * 0.020f
                    val nosePath = Path().apply {
                        moveTo(noseCx - noseW * 0.72f, noseCy - noseH * 0.35f)
                        quadraticTo(noseCx, noseCy - noseH * 0.60f, noseCx + noseW * 0.72f, noseCy - noseH * 0.35f)
                        quadraticTo(noseCx + noseW * 0.55f, noseCy + noseH * 0.55f, noseCx, noseCy + noseH * 0.60f)
                        quadraticTo(noseCx - noseW * 0.55f, noseCy + noseH * 0.55f, noseCx - noseW * 0.72f, noseCy - noseH * 0.35f)
                        close()
                    }
                    drawPath(path = nosePath, color = CatPalette.nose.copy(alpha = alpha))
                    drawPath(
                        path = nosePath,
                        color = Color(0xFFE06A84).copy(alpha = 0.8f * alpha),
                        style = Stroke(width = s * 0.0055f, join = StrokeJoin.Round),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.75f * alpha),
                        radius = s * 0.006f,
                        center = Offset(noseCx - noseW * 0.24f, noseCy - noseH * 0.16f),
                    )

                    // ---- Mouth ----
                    val mouthTop = Y(hy + 0.058f)
                    val philtrumEnd = Y(hy + 0.073f)
                    drawLine(
                        color = CatPalette.mouth.copy(alpha = 0.9f * alpha),
                        start = Offset(noseCx, noseCy + noseH * 0.55f),
                        end = Offset(noseCx, philtrumEnd),
                        strokeWidth = s * 0.0085f,
                        cap = StrokeCap.Round,
                    )
                    if (frame.mouthOpen > 0.07f) {
                        val mouthW = s * (0.030f + 0.008f * frame.mouthOpen)
                        val mouthH = s * (0.010f + 0.040f * frame.mouthOpen)
                        val mouthCenterY = philtrumEnd + mouthH * 0.55f
                        val mouthPath = Path().apply {
                            moveTo(noseCx - mouthW, philtrumEnd)
                            quadraticTo(noseCx, philtrumEnd + mouthH * 0.28f, noseCx + mouthW, philtrumEnd)
                            quadraticTo(noseCx + mouthW * 0.82f, mouthCenterY + mouthH * 0.70f, noseCx, mouthCenterY + mouthH * 0.60f)
                            quadraticTo(noseCx - mouthW * 0.82f, mouthCenterY + mouthH * 0.70f, noseCx - mouthW, philtrumEnd)
                            close()
                        }
                        drawPath(path = mouthPath, color = CatPalette.mouth.copy(alpha = alpha))
                        if (frame.mouthOpen > 0.25f) {
                            clipPath(mouthPath) {
                                drawOval(
                                    color = CatPalette.tongue.copy(alpha = alpha),
                                    topLeft = Offset(noseCx - mouthW * 0.62f, mouthCenterY + mouthH * 0.16f),
                                    size = Size(mouthW * 1.24f, mouthH * 0.75f),
                                )
                            }
                        }
                        drawPath(
                            path = mouthPath,
                            color = CatPalette.mouth.copy(alpha = 0.9f * alpha),
                            style = Stroke(width = s * 0.007f, join = StrokeJoin.Round),
                        )
                    } else {
                        val smileDrop = s * 0.018f * (0.45f + 0.55f * frame.smile)
                        val mouthColor = CatPalette.mouth.copy(alpha = 0.9f * alpha)
                        val leftMouth = Path().apply {
                            moveTo(noseCx, philtrumEnd)
                            quadraticTo(noseCx - s * 0.020f, philtrumEnd + smileDrop, noseCx - s * 0.045f, philtrumEnd + smileDrop * 0.18f)
                        }
                        val rightMouth = Path().apply {
                            moveTo(noseCx, philtrumEnd)
                            quadraticTo(noseCx + s * 0.020f, philtrumEnd + smileDrop, noseCx + s * 0.045f, philtrumEnd + smileDrop * 0.18f)
                        }
                        drawPath(leftMouth, color = mouthColor, style = Stroke(width = s * 0.009f, cap = StrokeCap.Round))
                        drawPath(rightMouth, color = mouthColor, style = Stroke(width = s * 0.009f, cap = StrokeCap.Round))
                    }
                }
            }
        }
    }

    // 4) Floating particles (outside body transform so they drift upward cleanly).
    if (frame.showHearts) {
        for (i in 0 until 3) {
            val phase = ((animT * 0.55f + i * 0.33f) % 1f + 1f) % 1f
            val heartAlpha = (sin(phase * PI).toFloat().coerceIn(0f, 1f) * 0.92f * alpha)
            if (heartAlpha > 0.02f) {
                val hx = X(0.20f + i * 0.30f) + sin(animT * 2.5f + i) * s * 0.022f
                val hy = Y(0.31f) + hopPx - phase * s * 0.20f
                val r = s * 0.032f * (0.72f + 0.36f * sin(phase * PI).toFloat())
                val hp = heartPath(hx, hy, r)
                drawPath(path = hp, color = CatPalette.heart.copy(alpha = heartAlpha))
                drawCircle(
                    color = Color.White.copy(alpha = 0.7f * heartAlpha),
                    radius = r * 0.20f,
                    center = Offset(hx - r * 0.35f, hy - r * 0.28f),
                )
            }
        }
    }
    if (frame.showSparkles) {
        val spots = listOf(
            Triple(0.19f, 0.24f, 0f),
            Triple(0.82f, 0.20f, 1.3f),
            Triple(0.11f, 0.50f, 2.4f),
            Triple(0.89f, 0.47f, 3.3f),
        )
        spots.forEachIndexed { idx, (sx, sy, phase) ->
            val pulse = 0.72f + 0.36f * abs(sin(animT * 5.6f + phase))
            val r = s * 0.030f * pulse
            val color = if (idx % 2 == 0) CatPalette.gold else Color(0xFFFFB3D1)
            val sp = starPath(X(sx), Y(sy) + hopPx * 0.6f, r, r * 0.30f)
            drawPath(path = sp, color = color.copy(alpha = 0.9f * alpha))
        }
    }
    if (frame.showZzz) {
        for (i in 0 until 3) {
            val phase = ((animT * 0.42f + i * 0.33f) % 1f + 1f) % 1f
            val zAlpha = (sin(phase * PI).toFloat().coerceIn(0f, 1f) * 0.9f * alpha)
            val sizeZ = s * (0.046f + i * 0.011f)
            val zx = X(0.73f) + i * s * 0.045f + sin(animT * 2f + i) * s * 0.014f
            val zy = Y(0.33f) + hopPx - phase * s * 0.16f
            val zp = Path().apply {
                moveTo(zx - sizeZ * 0.55f, zy - sizeZ * 0.55f)
                lineTo(zx + sizeZ * 0.55f, zy - sizeZ * 0.55f)
                lineTo(zx - sizeZ * 0.55f, zy + sizeZ * 0.55f)
                lineTo(zx + sizeZ * 0.55f, zy + sizeZ * 0.55f)
            }
            val color = if (i == 0) CatZzzLavender else CatZzzPink
            drawPath(
                path = zp,
                color = color.copy(alpha = zAlpha),
                style = Stroke(width = sizeZ * 0.26f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

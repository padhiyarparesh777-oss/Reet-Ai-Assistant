package com.reet.reetu2.phone

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.reet.reetu2.ui.hud.CatEyeMode
import com.reet.reetu2.ui.hud.CatFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Android Canvas mirror of the Compose articulated kitten renderer used by the
 * floating overlay view. Draws every body part independently from [CatFrame]
 * with gradients, outlines, particles and audio-reactive poses.
 */
internal class CatCanvasRenderer {

    private data class P(val x: Float, val y: Float)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val shaderFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shaderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val path2 = Path()
    private val rect = RectF()

    private var s = 1f
    private var ox = 0f
    private var oy = 0f
    private var globalAlpha = 1f

    fun draw(
        canvas: Canvas,
        viewW: Float,
        viewH: Float,
        frame: CatFrame,
        t: Float,
        animating: Boolean,
        auraColor: Int,
        alpha: Float,
    ) {
        s = min(viewW, viewH)
        if (s <= 1f) return
        ox = (viewW - s) * 0.5f
        oy = (viewH - s) * 0.5f
        globalAlpha = alpha.coerceIn(0f, 1f)
        val animT = if (animating) t else 0f
        val hopPx = -frame.hop * 0.075f * s

        // 1) Aura + listening arcs.
        if (frame.aura > 0.02f) {
            val pulse = 0.5f + 0.5f * sin(animT * 4.5f)
            val radius = s * (0.34f + 0.05f * frame.aura + 0.025f * pulse)
            val cx = X(0.50f)
            val cy = Y(0.48f)
            shaderFill.shader = RadialGradient(
                cx,
                cy,
                radius.coerceAtLeast(1f),
                intArrayOf(
                    withAlpha(auraColor, 0.30f * frame.aura * globalAlpha),
                    withAlpha(auraColor, 0.10f * frame.aura * globalAlpha),
                    withAlpha(auraColor, 0f),
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius, shaderFill)
            for (i in 0 until 2) {
                val r = s * (0.275f + i * 0.045f + 0.012f * sin(animT * 4.5f + i * 0.8f))
                val strokeAlpha = ((0.55f - i * 0.18f) * (0.35f + 0.65f * frame.aura) * globalAlpha).coerceIn(0f, 0.7f)
                if (strokeAlpha > 0.01f) {
                    stroke.color = withAlpha(auraColor, strokeAlpha)
                    stroke.strokeWidth = s * 0.010f
                    rect.set(cx - r, cy - r, cx + r, cy + r)
                    canvas.drawArc(rect, 140f + i * 6f, 72f, false, stroke)
                    canvas.drawArc(rect, -32f - i * 6f, 72f, false, stroke)
                }
            }
        }

        // 2) Shadow.
        val shadowRx = s * 0.225f * (1f - 0.28f * frame.hop)
        val shadowRy = s * 0.036f * (1f - 0.25f * frame.hop)
        fill.color = withAlpha(0xFF5A2A3A.toInt(), (0.16f - 0.05f * frame.hop) * globalAlpha)
        rect.set(X(0.50f + frame.bodyOffsetX * 0.4f) - shadowRx, Y(0.89f) - shadowRy, X(0.50f + frame.bodyOffsetX * 0.4f) + shadowRx, Y(0.89f) + shadowRy)
        canvas.drawOval(rect, fill)

        // 3) Body group.
        canvas.save()
        canvas.rotate(frame.bodyTiltDeg, X(0.50f), Y(0.88f))
        canvas.translate(frame.bodyOffsetX * s, hopPx + frame.bodyOffsetY * s)

        drawTail(canvas, frame)
        drawBodyAndPaws(canvas, frame)
        drawHead(canvas, frame, animT)

        canvas.restore()

        // 4) Particles.
        drawParticles(canvas, frame, animT, hopPx)
    }

    private fun X(v: Float) = ox + v * s
    private fun Y(v: Float) = oy + v * s
    private fun a(color: Int, alpha: Float): Int = withAlpha(color, alpha * globalAlpha)

    private fun withAlpha(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    private fun rotateAround(base: P, point: P, deg: Float): P {
        val r = Math.toRadians(deg.toDouble())
        val c = cos(r).toFloat()
        val sn = sin(r).toFloat()
        val dx = point.x - base.x
        val dy = point.y - base.y
        return P(base.x + dx * c - dy * sn, base.y + dx * sn + dy * c)
    }

    private fun lerp(a: P, b: P, t: Float): P = P(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    private fun linearShader(x0: Float, y0: Float, x1: Float, y1: Float, colors: IntArray): Shader =
        LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP)

    private fun drawTail(canvas: Canvas, f: CatFrame) {
        val wag = f.tailWag
        val curl = f.tailCurl
        val base = P(0.64f, 0.755f)
        val c1 = P(0.77f + 0.02f * wag, 0.79f - 0.04f * curl)
        val c2 = P(0.93f + 0.035f * wag, 0.74f - 0.25f * curl)
        val tip = P(0.83f + 0.13f * wag, 0.70f - 0.34f * curl + 0.04f * abs(wag))
        path.reset()
        path.moveTo(X(base.x), Y(base.y))
        path.cubicTo(X(c1.x), Y(c1.y), X(c2.x), Y(c2.y), X(tip.x), Y(tip.y))

        stroke.color = a(OUTLINE, 0.85f)
        stroke.strokeWidth = s * 0.096f
        canvas.drawPath(path, stroke)

        shaderStroke.shader = linearShader(
            X(base.x), Y(base.y), X(tip.x), Y(tip.y),
            intArrayOf(FUR_LIGHT, FUR_MID, FUR_DARK),
        )
        shaderStroke.strokeWidth = s * 0.072f
        canvas.drawPath(path, shaderStroke)

        stroke.color = a(Color.WHITE, 0.5f)
        stroke.strokeWidth = s * 0.016f
        canvas.drawPath(path, stroke)

        fill.color = a(FUR_LIGHT, 1f)
        canvas.drawCircle(X(tip.x), Y(tip.y), s * 0.038f, fill)
    }

    private fun drawBodyAndPaws(canvas: Canvas, f: CatFrame) {
        // Body oval.
        val bcx = X(0.50f)
        val bcy = Y(0.715f)
        val brx = 0.205f * f.bodyStretchX * s
        val bry = 0.178f * f.bodyStretchY * s
        rect.set(bcx - brx, bcy - bry, bcx + brx, bcy + bry)
        shaderFill.shader = linearShader(
            bcx, bcy - bry, bcx, bcy + bry,
            intArrayOf(FUR_LIGHT, FUR_MID, FUR_DARK),
        )
        canvas.drawOval(rect, shaderFill)
        stroke.color = a(OUTLINE, 0.9f)
        stroke.strokeWidth = s * 0.012f
        canvas.drawOval(rect, stroke)

        // Belly fluff.
        val belRx = 0.128f * f.bodyStretchX * s
        val belRy = 0.130f * f.bodyStretchY * s
        val belCy = Y(0.752f)
        rect.set(bcx - belRx, belCy - belRy, bcx + belRx, belCy + belRy)
        shaderFill.shader = linearShader(
            bcx, belCy - belRy, bcx, belCy + belRy,
            intArrayOf(withAlpha(Color.WHITE, 0.95f), BELLY, withAlpha(FUR_MID, 0.8f)),
        )
        canvas.drawOval(rect, shaderFill)

        // Hind paws.
        drawHindPaw(canvas, 0.355f, f)
        drawHindPaw(canvas, 0.645f, f)

        // Front articulated paws.
        drawFrontPaw(canvas, 0.43f, f.leftPawAngleDeg + f.leftPawLift * 22f, f.leftPawLift, f)
        drawFrontPaw(canvas, 0.57f, f.rightPawAngleDeg - f.rightPawLift * 18f, f.rightPawLift, f)

        // Chest fluff.
        path.reset()
        path.moveTo(X(0.438f), Y(0.612f))
        path.quadTo(X(0.47f), Y(0.672f), X(0.50f), Y(0.648f))
        path.quadTo(X(0.53f), Y(0.672f), X(0.562f), Y(0.612f))
        path.close()
        fill.color = a(BELLY, 1f)
        canvas.drawPath(path, fill)

        // Collar.
        rect.set(X(0.413f), Y(0.588f), X(0.587f), Y(0.618f))
        shaderFill.shader = linearShader(
            X(0.413f), Y(0.60f), X(0.587f), Y(0.60f),
            intArrayOf(0xFFFF8FB0.toInt(), 0xFFFF5F8A.toInt(), 0xFFFF8FB0.toInt()),
        )
        canvas.drawRoundRect(rect, s * 0.015f, s * 0.015f, shaderFill)

        // Bell.
        val bellX = X(0.50f)
        val bellY = Y(0.630f)
        val bellR = s * 0.028f
        shaderFill.shader = RadialGradient(
            X(0.493f), Y(0.622f), bellR * 1.2f,
            intArrayOf(0xFFFFF2B8.toInt(), GOLD, GOLD_DEEP),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(bellX, bellY, bellR, shaderFill)
        stroke.color = a(GOLD_DEEP, 0.9f)
        stroke.strokeWidth = s * 0.007f
        canvas.drawCircle(bellX, bellY, bellR, stroke)
        fill.color = a(Color.WHITE, 0.85f)
        canvas.drawCircle(X(0.492f), Y(0.622f), s * 0.007f, fill)
        fill.color = a(GOLD_DEEP, 0.9f)
        canvas.drawCircle(X(0.50f), Y(0.634f), s * 0.006f, fill)
    }

    private fun drawHindPaw(canvas: Canvas, cx: Float, f: CatFrame) {
        val rx = 0.090f * f.bodyStretchX * s
        val ry = 0.052f * s
        val cy = Y(0.852f)
        rect.set(X(cx) - rx, cy - ry, X(cx) + rx, cy + ry)
        shaderFill.shader = linearShader(X(cx), cy - ry, X(cx), cy + ry, intArrayOf(FUR_LIGHT, FUR_MID))
        canvas.drawOval(rect, shaderFill)
        stroke.color = a(OUTLINE, 0.85f)
        stroke.strokeWidth = s * 0.010f
        canvas.drawOval(rect, stroke)
        stroke.color = a(OUTLINE, 0.75f)
        stroke.strokeWidth = s * 0.009f
        for (k in -1..1) {
            val tx = X(cx) + k * rx * 0.30f
            canvas.drawLine(tx, cy + ry * 0.10f, tx, cy + ry * 0.62f, stroke)
        }
    }

    private fun drawFrontPaw(canvas: Canvas, shoulderX: Float, angleDeg: Float, lift: Float, f: CatFrame) {
        val rad = Math.toRadians(angleDeg.toDouble())
        val len = s * (0.155f - 0.018f * lift)
        val sx = X(shoulderX)
        val sy = Y(0.70f)
        val ex = sx - sin(rad).toFloat() * len
        val ey = sy + cos(rad).toFloat() * len

        stroke.color = a(OUTLINE, 0.8f)
        stroke.strokeWidth = s * 0.082f
        canvas.drawLine(sx, sy, ex, ey, stroke)
        shaderStroke.shader = linearShader(sx, sy, ex, ey + s * 0.04f, intArrayOf(FUR_MID, FUR_LIGHT))
        shaderStroke.strokeWidth = s * 0.064f
        canvas.drawLine(sx, sy, ex, ey, shaderStroke)

        val pawR = s * 0.051f
        shaderFill.shader = RadialGradient(ex, ey, pawR, intArrayOf(FUR_LIGHT, FUR_MID), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(ex, ey, pawR, shaderFill)
        stroke.color = a(OUTLINE, 0.85f)
        stroke.strokeWidth = s * 0.010f
        canvas.drawCircle(ex, ey, pawR, stroke)

        val raised = lift > 0.05f || abs(angleDeg) > 25f
        if (raised) {
            canvas.save()
            canvas.rotate(angleDeg, ex, ey)
            fill.color = a(CHEEK, 0.85f)
            rect.set(ex - pawR * 0.42f, ey - pawR * 0.05f, ex + pawR * 0.42f, ey + pawR * 0.57f)
            canvas.drawOval(rect, fill)
            for (k in -1..1) {
                canvas.drawCircle(ex + k * pawR * 0.34f, ey - pawR * 0.42f, pawR * 0.17f, fill)
            }
            canvas.restore()
        } else {
            stroke.color = a(OUTLINE, 0.7f)
            stroke.strokeWidth = s * 0.008f
            for (k in -1..1) {
                val tx = ex + k * pawR * 0.34f
                canvas.drawLine(tx, ey + pawR * 0.12f, tx, ey + pawR * 0.58f, stroke)
            }
        }
    }

    private fun drawHead(canvas: Canvas, f: CatFrame, t: Float) {
        canvas.save()
        canvas.rotate(f.headTiltDeg, X(0.50f), Y(0.585f))
        canvas.translate(f.headOffsetX * s, f.headOffsetY * s)

        val hx = 0.50f
        val hy = 0.445f
        val headRx = 0.205f * s
        val headRy = 0.176f * s

        drawEar(canvas, f, hx, isLeft = true, twitch = f.earLeftDeg)
        drawEar(canvas, f, hx, isLeft = false, twitch = f.earRightDeg)

        // Head oval.
        rect.set(X(hx) - headRx, Y(hy) - headRy, X(hx) + headRx, Y(hy) + headRy)
        val headCenterX = X(hx - 0.03f)
        val headCenterY = Y(hy - 0.05f)
        shaderFill.shader = RadialGradient(
            headCenterX, headCenterY, headRx * 1.45f,
            intArrayOf(FUR_LIGHT, FUR_LIGHT, FUR_MID, FUR_DARK),
            floatArrayOf(0f, 0.36f, 0.74f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawOval(rect, shaderFill)

        // Patches + forehead stripes clipped to head.
        path2.reset()
        path2.addOval(rect, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path2)
        fill.color = a(PATCH, 0.80f)
        canvas.drawCircle(X(hx + 0.118f), Y(hy - 0.105f), s * 0.088f, fill)
        fill.color = a(PATCH, 0.46f)
        canvas.drawCircle(X(hx - 0.150f), Y(hy - 0.085f), s * 0.062f, fill)
        stroke.color = a(STRIPE, 0.75f)
        stroke.strokeWidth = s * 0.014f
        for (i in -1..1) {
            val sx = X(hx + i * 0.042f)
            canvas.drawLine(sx, Y(hy - 0.165f), sx + i * 0.008f * s, Y(hy - 0.118f), stroke)
        }
        canvas.restore()

        stroke.color = a(OUTLINE, 0.9f)
        stroke.strokeWidth = s * 0.013f
        canvas.drawOval(rect, stroke)

        drawBow(canvas, hx, hy)
        drawEyes(canvas, f, hx, hy, t)
        drawWhiskers(canvas, f, hx, hy)
        drawBlush(canvas, f, hx, hy)
        drawNoseAndMouth(canvas, f, hx, hy)

        canvas.restore()
    }

    private fun drawEar(canvas: Canvas, f: CatFrame, hx: Float, isLeft: Boolean, twitch: Float) {
        val dir = if (isLeft) -1f else 1f
        val baseOuter = P(hx + dir * 0.195f, 0.345f)
        val baseInner = P(hx + dir * 0.095f, 0.300f)
        val flatten = f.earFlatten.coerceIn(0f, 1f)
        val origTip = P(hx + dir * 0.225f, 0.150f)
        val loweredTip = P(
            origTip.x + dir * flatten * 0.085f,
            baseOuter.y + (origTip.y - baseOuter.y) * (1f - 0.68f * flatten),
        )
        val basePivot = lerp(baseOuter, baseInner, 0.5f)
        val tip = rotateAround(basePivot, loweredTip, -twitch * dir)
        val outerR = rotateAround(basePivot, baseOuter, -twitch * dir)
        val innerR = rotateAround(basePivot, baseInner, -twitch * dir)

        path.reset()
        path.moveTo(X(innerR.x), Y(innerR.y))
        val q1 = lerp(innerR, tip, 0.70f)
        path.quadTo(X(q1.x + dir * 0.015f), Y(q1.y - 0.015f), X(tip.x), Y(tip.y))
        val q2 = lerp(outerR, tip, 0.72f)
        path.quadTo(X(q2.x + dir * 0.012f), Y(q2.y + 0.010f), X(outerR.x), Y(outerR.y))
        path.close()

        shaderFill.shader = linearShader(
            X(baseInner.x), Y(min(tip.y, outerR.y)), X(outerR.x), Y(max(outerR.y, innerR.y)),
            intArrayOf(FUR_MID, FUR_LIGHT),
        )
        canvas.drawPath(path, shaderFill)
        stroke.color = a(OUTLINE, 0.9f)
        stroke.strokeWidth = s * 0.011f
        canvas.drawPath(path, stroke)

        val centroid = P((innerR.x + outerR.x + tip.x) / 3f, (innerR.y + outerR.y + tip.y) / 3f)
        val iInner = lerp(centroid, innerR, 0.62f)
        val iOuter = lerp(centroid, outerR, 0.62f)
        val iTip = lerp(centroid, tip, 0.62f)
        path.reset()
        path.moveTo(X(iInner.x), Y(iInner.y))
        path.quadTo(X(iTip.x + dir * 0.006f), Y(iTip.y - 0.004f), X(iTip.x), Y(iTip.y))
        path.quadTo(X(iOuter.x + dir * 0.004f), Y(iOuter.y), X(iOuter.x), Y(iOuter.y))
        path.close()
        shaderFill.shader = linearShader(
            X(iTip.x), Y(iTip.y), X(iOuter.x), Y(iOuter.y),
            intArrayOf(EAR_INNER_DEEP, EAR_INNER),
        )
        canvas.drawPath(path, shaderFill)
    }

    private fun drawBow(canvas: Canvas, hx: Float, hy: Float) {
        val bcx = X(hx + 0.150f)
        val bcy = Y(hy - 0.135f)
        canvas.save()
        canvas.rotate(18f, bcx, bcy)
        for (sign in intArrayOf(-1, 1)) {
            path.reset()
            path.moveTo(bcx, bcy)
            path.quadTo(bcx + sign * s * 0.060f, bcy - s * 0.048f, bcx + sign * s * 0.078f, bcy - s * 0.004f)
            path.quadTo(bcx + sign * s * 0.060f, bcy + s * 0.042f, bcx, bcy)
            path.close()
            fill.color = a(BOW, 1f)
            canvas.drawPath(path, fill)
            stroke.color = a(BOW_DEEP, 0.85f)
            stroke.strokeWidth = s * 0.006f
            canvas.drawPath(path, stroke)
            fill.color = a(Color.WHITE, 0.9f)
            canvas.drawCircle(bcx + sign * s * 0.040f, bcy - s * 0.004f, s * 0.007f, fill)
            fill.color = a(Color.WHITE, 0.85f)
            canvas.drawCircle(bcx + sign * s * 0.057f, bcy + s * 0.018f, s * 0.005f, fill)
        }
        fill.color = a(BOW_DEEP, 1f)
        canvas.drawCircle(bcx, bcy, s * 0.021f, fill)
        fill.color = a(0xFFFFC2D8.toInt(), 1f)
        canvas.drawCircle(bcx, bcy, s * 0.012f, fill)
        canvas.restore()
    }

    private fun drawEyes(canvas: Canvas, f: CatFrame, hx: Float, hy: Float, t: Float) {
        val eyeY = hy - 0.008f
        val left = P(hx - 0.080f, eyeY)
        val right = P(hx + 0.080f, eyeY)
        val eyeRx = 0.045f * s
        val eyeRy = 0.056f * s

        fun drawClosed(c: P, happy: Boolean) {
            path.reset()
            if (happy) {
                path.moveTo(X(c.x) - eyeRx * 0.92f, Y(c.y) + eyeRy * 0.24f)
                path.quadTo(X(c.x), Y(c.y) - eyeRy * 0.86f, X(c.x) + eyeRx * 0.92f, Y(c.y) + eyeRy * 0.24f)
            } else {
                path.moveTo(X(c.x) - eyeRx * 0.92f, Y(c.y) - eyeRy * 0.10f)
                path.quadTo(X(c.x), Y(c.y) + eyeRy * 0.58f, X(c.x) + eyeRx * 0.92f, Y(c.y) - eyeRy * 0.10f)
            }
            stroke.color = a(EYE_DARK, 1f)
            stroke.strokeWidth = s * 0.014f
            canvas.drawPath(path, stroke)
            canvas.drawLine(
                X(c.x) + eyeRx * 0.86f, Y(c.y) + eyeRy * 0.16f,
                X(c.x) + eyeRx * 1.16f, Y(c.y) + eyeRy * 0.02f,
                stroke,
            )
        }

        fun drawOpen(c: P) {
            val open = f.eyeOpen.coerceIn(0.05f, 1f)
            if (open < 0.16f) {
                drawClosed(c, happy = false)
                return
            }
            rect.set(X(c.x) - eyeRx, Y(c.y) - eyeRy, X(c.x) + eyeRx, Y(c.y) + eyeRy)
            path2.reset()
            path2.addOval(rect, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(path2)
            fill.color = a(EYE_WHITE, 1f)
            canvas.drawRect(rect, fill)

            val irisCx = X(c.x) + f.pupilX * 0.016f * s
            val irisCy = Y(c.y) + f.pupilY * 0.014f * s + eyeRy * 0.05f
            val irisRx = eyeRx * 0.88f
            val irisRy = eyeRy * 0.92f
            rect.set(irisCx - irisRx, irisCy - irisRy, irisCx + irisRx, irisCy + irisRy)
            shaderFill.shader = linearShader(
                irisCx, irisCy - irisRy, irisCx, irisCy + irisRy,
                intArrayOf(IRIS_TOP, 0xFFD88A45.toInt(), IRIS_BOTTOM),
            )
            canvas.drawOval(rect, shaderFill)
            stroke.color = a(EYE_DARK, 0.85f)
            stroke.strokeWidth = s * 0.006f
            canvas.drawOval(rect, stroke)

            val pupilRx = eyeRx * 0.38f
            val pupilRy = eyeRy * 0.60f
            rect.set(irisCx - pupilRx, irisCy - pupilRy, irisCx + pupilRx, irisCy + pupilRy)
            fill.color = a(0xFF1D1210.toInt(), 1f)
            canvas.drawOval(rect, fill)

            fill.color = a(Color.WHITE, 0.95f)
            canvas.drawCircle(irisCx - eyeRx * 0.32f, irisCy - eyeRy * 0.42f, eyeRx * 0.30f, fill)
            fill.color = a(Color.WHITE, 0.72f)
            canvas.drawCircle(irisCx + eyeRx * 0.36f, irisCy + eyeRy * 0.30f, eyeRx * 0.14f, fill)

            if (open < 0.97f) {
                val lidH = (1f - open) * eyeRy * 2f
                shaderFill.shader = linearShader(
                    X(c.x), Y(c.y) - eyeRy, X(c.x), Y(c.y) - eyeRy + max(lidH, 0.01f),
                    intArrayOf(FUR_MID, FUR_LIGHT),
                )
                canvas.drawRect(X(c.x) - eyeRx, Y(c.y) - eyeRy, X(c.x) + eyeRx, Y(c.y) - eyeRy + lidH, shaderFill)
                stroke.color = a(EYE_DARK, 0.9f)
                stroke.strokeWidth = s * 0.011f
                canvas.drawLine(X(c.x) - eyeRx, Y(c.y) - eyeRy + lidH, X(c.x) + eyeRx, Y(c.y) - eyeRy + lidH, stroke)
            }
            canvas.restore()
            stroke.color = a(EYE_DARK, 0.45f)
            stroke.strokeWidth = s * 0.007f
            rect.set(X(c.x) - eyeRx, Y(c.y) - eyeRy, X(c.x) + eyeRx, Y(c.y) + eyeRy)
            canvas.drawOval(rect, stroke)
        }

        fun drawLove(c: P) {
            val pulse = 1f + 0.10f * sin(t * 6.5f)
            val r = s * 0.050f * pulse
            val cx = X(c.x)
            val cy = Y(c.y) + s * 0.004f
            heartPath(path, cx, cy, r)
            shaderFill.shader = linearShader(cx - r, cy - r, cx + r, cy + r, intArrayOf(HEART_LIGHT, HEART))
            canvas.drawPath(path, shaderFill)
            stroke.color = a(0xFFD62F72.toInt(), 0.8f)
            stroke.strokeWidth = s * 0.007f
            canvas.drawPath(path, stroke)
            fill.color = a(Color.WHITE, 0.9f)
            canvas.drawCircle(cx - r * 0.34f, cy - r * 0.28f, r * 0.20f, fill)
        }

        when (f.eyeMode) {
            CatEyeMode.HAPPY -> {
                drawClosed(left, happy = true)
                drawClosed(right, happy = true)
            }
            CatEyeMode.SLEEPY -> {
                drawClosed(left, happy = false)
                drawClosed(right, happy = false)
            }
            CatEyeMode.LOVE -> {
                drawLove(left)
                drawLove(right)
            }
            CatEyeMode.SAD -> {
                drawOpen(left)
                drawOpen(right)
                stroke.color = a(EYE_DARK, 0.8f)
                stroke.strokeWidth = s * 0.012f
                canvas.drawLine(X(left.x) - eyeRx * 0.85f, Y(left.y) - eyeRy * 1.05f, X(left.x) + eyeRx * 0.55f, Y(left.y) - eyeRy * 1.38f, stroke)
                canvas.drawLine(X(right.x) + eyeRx * 0.85f, Y(right.y) - eyeRy * 1.05f, X(right.x) - eyeRx * 0.55f, Y(right.y) - eyeRy * 1.38f, stroke)
                val tearR = s * (0.014f + 0.010f * f.tear)
                val tearX = X(left.x) - eyeRx * 0.35f
                val tearY = Y(left.y) + eyeRy * 1.05f + f.tear * s * 0.016f
                path.reset()
                path.moveTo(tearX, tearY - tearR * 1.5f)
                path.quadTo(tearX + tearR * 1.15f, tearY + tearR * 0.35f, tearX, tearY + tearR)
                path.quadTo(tearX - tearR * 1.15f, tearY + tearR * 0.35f, tearX, tearY - tearR * 1.5f)
                path.close()
                fill.color = a(TEAR, 0.85f)
                canvas.drawPath(path, fill)
                fill.color = a(Color.WHITE, 0.8f)
                canvas.drawCircle(tearX - tearR * 0.25f, tearY - tearR * 0.10f, tearR * 0.28f, fill)
            }
            CatEyeMode.OPEN -> {
                drawOpen(left)
                if (f.wink > 0.5f) drawClosed(right, happy = true) else drawOpen(right)
            }
        }
    }

    private fun drawWhiskers(canvas: Canvas, f: CatFrame, hx: Float, hy: Float) {
        stroke.color = a(0xFF9B7263.toInt(), 0.55f)
        stroke.strokeWidth = s * 0.0065f
        for (side in intArrayOf(-1, 1)) {
            val sx = X(hx + side * 0.125f)
            for (k in 0..1) {
                path.reset()
                path.moveTo(sx, Y(hy + 0.046f + k * 0.010f))
                path.quadTo(
                    X(hx + side * 0.185f), Y(hy + 0.040f + k * 0.012f) - k * 0.010f * s,
                    X(hx + side * 0.235f), Y(hy + 0.032f + k * 0.030f),
                )
                canvas.drawPath(path, stroke)
            }
        }
    }

    private fun drawBlush(canvas: Canvas, f: CatFrame, hx: Float, hy: Float) {
        if (f.blush <= 0.02f) return
        for (side in intArrayOf(-1, 1)) {
            val cx = X(hx + side * 0.132f)
            val cy = Y(hy + 0.056f)
            val rx = s * 0.050f
            val ry = s * 0.026f
            rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
            shaderFill.shader = RadialGradient(
                cx, cy, rx.coerceAtLeast(1f),
                intArrayOf(
                    a(CHEEK, 0.62f * f.blush),
                    a(CHEEK, 0.20f * f.blush),
                    a(CHEEK, 0f),
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawOval(rect, shaderFill)
            if (f.blush > 0.55f) {
                stroke.color = a(HEART, 0.55f)
                stroke.strokeWidth = s * 0.007f
                for (k in -1..1) {
                    val bx = cx + k * rx * 0.38f
                    canvas.drawLine(bx - 0.004f * s, cy + ry * 0.45f, bx + 0.010f * s, cy - ry * 0.45f, stroke)
                }
            }
        }
    }

    private fun drawNoseAndMouth(canvas: Canvas, f: CatFrame, hx: Float, hy: Float) {
        val nx = X(hx)
        val ny = Y(hy + 0.044f)
        val nw = s * 0.026f
        val nh = s * 0.020f
        path.reset()
        path.moveTo(nx - nw * 0.72f, ny - nh * 0.35f)
        path.quadTo(nx, ny - nh * 0.60f, nx + nw * 0.72f, ny - nh * 0.35f)
        path.quadTo(nx + nw * 0.55f, ny + nh * 0.55f, nx, ny + nh * 0.60f)
        path.quadTo(nx - nw * 0.55f, ny + nh * 0.55f, nx - nw * 0.72f, ny - nh * 0.35f)
        path.close()
        fill.color = a(NOSE, 1f)
        canvas.drawPath(path, fill)
        stroke.color = a(0xFFE06A84.toInt(), 0.8f)
        stroke.strokeWidth = s * 0.0055f
        canvas.drawPath(path, stroke)
        fill.color = a(Color.WHITE, 0.75f)
        canvas.drawCircle(nx - nw * 0.24f, ny - nh * 0.16f, s * 0.006f, fill)

        val philtrumEnd = Y(hy + 0.073f)
        stroke.color = a(MOUTH, 0.9f)
        stroke.strokeWidth = s * 0.0085f
        canvas.drawLine(nx, ny + nh * 0.55f, nx, philtrumEnd, stroke)

        if (f.mouthOpen > 0.07f) {
            val mouthW = s * (0.030f + 0.008f * f.mouthOpen)
            val mouthH = s * (0.010f + 0.040f * f.mouthOpen)
            val mcy = philtrumEnd + mouthH * 0.55f
            path.reset()
            path.moveTo(nx - mouthW, philtrumEnd)
            path.quadTo(nx, philtrumEnd + mouthH * 0.28f, nx + mouthW, philtrumEnd)
            path.quadTo(nx + mouthW * 0.82f, mcy + mouthH * 0.70f, nx, mcy + mouthH * 0.60f)
            path.quadTo(nx - mouthW * 0.82f, mcy + mouthH * 0.70f, nx - mouthW, philtrumEnd)
            path.close()
            fill.color = a(MOUTH, 1f)
            canvas.drawPath(path, fill)
            if (f.mouthOpen > 0.25f) {
                canvas.save()
                canvas.clipPath(path)
                fill.color = a(TONGUE, 1f)
                rect.set(nx - mouthW * 0.62f, mcy + mouthH * 0.16f, nx + mouthW * 0.62f, mcy + mouthH * 0.91f)
                canvas.drawOval(rect, fill)
                canvas.restore()
            }
            stroke.color = a(MOUTH, 0.9f)
            stroke.strokeWidth = s * 0.007f
            canvas.drawPath(path, stroke)
        } else {
            val drop = s * 0.018f * (0.45f + 0.55f * f.smile)
            stroke.color = a(MOUTH, 0.9f)
            stroke.strokeWidth = s * 0.009f
            path.reset()
            path.moveTo(nx, philtrumEnd)
            path.quadTo(nx - s * 0.020f, philtrumEnd + drop, nx - s * 0.045f, philtrumEnd + drop * 0.18f)
            canvas.drawPath(path, stroke)
            path.reset()
            path.moveTo(nx, philtrumEnd)
            path.quadTo(nx + s * 0.020f, philtrumEnd + drop, nx + s * 0.045f, philtrumEnd + drop * 0.18f)
            canvas.drawPath(path, stroke)
        }
    }

    private fun drawParticles(canvas: Canvas, f: CatFrame, t: Float, hopPx: Float) {
        if (f.showHearts) {
            for (i in 0 until 3) {
                val phase = ((t * 0.55f + i * 0.33f) % 1f + 1f) % 1f
                val ha = sin(phase * PI).toFloat().coerceIn(0f, 1f) * 0.92f * globalAlpha
                if (ha > 0.02f) {
                    val hx = X(0.20f + i * 0.30f) + sin(t * 2.5f + i) * s * 0.022f
                    val hy = Y(0.31f) + hopPx - phase * s * 0.20f
                    val r = s * 0.032f * (0.72f + 0.36f * sin(phase * PI).toFloat())
                    heartPath(path, hx, hy, r)
                    fill.color = withAlpha(HEART, ha)
                    canvas.drawPath(path, fill)
                    fill.color = withAlpha(Color.WHITE, 0.7f * ha)
                    canvas.drawCircle(hx - r * 0.35f, hy - r * 0.28f, r * 0.20f, fill)
                }
            }
        }
        if (f.showSparkles) {
            val sx = floatArrayOf(0.19f, 0.82f, 0.11f, 0.89f)
            val sy = floatArrayOf(0.24f, 0.20f, 0.50f, 0.47f)
            val phases = floatArrayOf(0f, 1.3f, 2.4f, 3.3f)
            for (i in 0 until 4) {
                val pulse = 0.72f + 0.36f * abs(sin(t * 5.6f + phases[i]))
                val r = s * 0.030f * pulse
                val color = if (i % 2 == 0) GOLD else 0xFFFFB3D1.toInt()
                starPath(path, X(sx[i]), Y(sy[i]) + hopPx * 0.6f, r, r * 0.30f)
                fill.color = a(color, 0.9f)
                canvas.drawPath(path, fill)
            }
        }
        if (f.showZzz) {
            for (i in 0 until 3) {
                val phase = ((t * 0.42f + i * 0.33f) % 1f + 1f) % 1f
                val za = sin(phase * PI).toFloat().coerceIn(0f, 1f) * 0.9f * globalAlpha
                val sizeZ = s * (0.046f + i * 0.011f)
                val zx = X(0.73f) + i * s * 0.045f + sin(t * 2f + i) * s * 0.014f
                val zy = Y(0.33f) + hopPx - phase * s * 0.16f
                path.reset()
                path.moveTo(zx - sizeZ * 0.55f, zy - sizeZ * 0.55f)
                path.lineTo(zx + sizeZ * 0.55f, zy - sizeZ * 0.55f)
                path.lineTo(zx - sizeZ * 0.55f, zy + sizeZ * 0.55f)
                path.lineTo(zx + sizeZ * 0.55f, zy + sizeZ * 0.55f)
                stroke.color = withAlpha(if (i == 0) 0xFFCE93D8.toInt() else 0xFFF48FB1.toInt(), za)
                stroke.strokeWidth = sizeZ * 0.26f
                canvas.drawPath(path, stroke)
            }
        }
    }

    private fun heartPath(out: Path, cx: Float, cy: Float, r: Float) {
        out.reset()
        out.moveTo(cx, cy + r * 0.85f)
        out.cubicTo(cx - r * 1.25f, cy + r * 0.15f, cx - r * 0.95f, cy - r * 0.95f, cx, cy - r * 0.25f)
        out.cubicTo(cx + r * 0.95f, cy - r * 0.95f, cx + r * 1.25f, cy + r * 0.15f, cx, cy + r * 0.85f)
        out.close()
    }

    private fun starPath(out: Path, cx: Float, cy: Float, outer: Float, inner: Float) {
        out.reset()
        for (i in 0 until 8) {
            val angle = (-PI / 2.0) + i * (PI / 4.0)
            val r = if (i % 2 == 0) outer else inner
            val px = cx + (cos(angle) * r).toFloat()
            val py = cy + (sin(angle) * r).toFloat()
            if (i == 0) out.moveTo(px, py) else out.lineTo(px, py)
        }
        out.close()
    }

    private companion object {
        val OUTLINE = 0xFFC98E77.toInt()
        val FUR_DARK = 0xFFF4C8AE.toInt()
        val FUR_MID = 0xFFFFDCC5.toInt()
        val FUR_LIGHT = 0xFFFFF5EA.toInt()
        val BELLY = 0xFFFFFAF3.toInt()
        val PATCH = 0xFFF6BE98.toInt()
        val STRIPE = 0xFFE6A98A.toInt()
        val EAR_INNER = 0xFFFFD2DD.toInt()
        val EAR_INNER_DEEP = 0xFFFF9DB4.toInt()
        val EYE_WHITE = 0xFFFFFDF9.toInt()
        val EYE_DARK = 0xFF3A221A.toInt()
        val IRIS_TOP = 0xFF9C5A30.toInt()
        val IRIS_BOTTOM = 0xFFFFC56A.toInt()
        val NOSE = 0xFFFF8FA3.toInt()
        val MOUTH = 0xFF7A3B36.toInt()
        val TONGUE = 0xFFFF8FA8.toInt()
        val CHEEK = 0xFFFF6F9F.toInt()
        val HEART = 0xFFFF4D8D.toInt()
        val HEART_LIGHT = 0xFFFFA6C8.toInt()
        val GOLD = 0xFFFFC94D.toInt()
        val GOLD_DEEP = 0xFFE09A1F.toInt()
        val TEAR = 0xFF7CC4FF.toInt()
        val BOW = 0xFFFF6F9F.toInt()
        val BOW_DEEP = 0xFFE84E84.toInt()
    }
}

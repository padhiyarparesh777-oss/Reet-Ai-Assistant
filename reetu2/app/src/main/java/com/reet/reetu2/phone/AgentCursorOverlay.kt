// Adapted for REET AI & JARVIS AI from MuseDive for Android (Apache-2.0).
package com.reet.reetu2.phone

import android.accessibilityservice.AccessibilityService
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as Params

internal class CursorMotionState(
    val startMs: Long,
    private val x0: Float,
    private val y0: Float,
    val targetX: Float,
    val targetY: Float,
    private val travelMs: Long,
    val holdMs: Long,
    val swipe: Boolean = false,
    val secondTapOffsetMs: Long = 0L,
) {
    private fun progress(now: Long): Float {
        val t = ((now - startMs).toFloat() / travelMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
        return if (swipe) t else 1f - (1f - t) * (1f - t) * (1f - t)
    }

    fun x(now: Long): Float = x0 + (targetX - x0) * progress(now)
    fun y(now: Long): Float = y0 + (targetY - y0) * progress(now)
    fun opacity(now: Long): Float = 1f - ((now - startMs - holdMs - 480L) / 240f).coerceIn(0f, 1f)
}

/**
 * Renders a smooth visual accessibility pointer & tap ripple/swipe trail over active apps
 * dynamically themed for REET AI (Neon Pink) or JARVIS AI (Cyber Emerald).
 * Uses `TYPE_ACCESSIBILITY_OVERLAY` with `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE` so it
 * never blocks real touches or steals focus.
 */
class AgentCursorOverlay(private val service: AccessibilityService) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager by lazy { service.getSystemService(WindowManager::class.java) }

    @Volatile
    private var pointerView: PointerView? = null

    @Volatile
    private var motion: CursorMotionState? = null

    @Volatile
    var jarvisTheme: Boolean = false

    @Volatile
    var enabled: Boolean = true

    fun tap(xPx: Float, yPx: Float, holdMs: Long = 60L, secondTapOffsetMs: Long = 0L) {
        if (!enabled) return
        val start = SystemClock.uptimeMillis()
        mainHandler.post {
            val prev = motion
            show(
                CursorMotionState(
                    startMs = start,
                    x0 = prev?.x(start) ?: xPx,
                    y0 = prev?.y(start) ?: yPx,
                    targetX = xPx,
                    targetY = yPx,
                    travelMs = 125L,
                    holdMs = holdMs,
                    swipe = false,
                    secondTapOffsetMs = secondTapOffsetMs,
                ),
            )
        }
    }

    fun swipe(fromXPx: Float, fromYPx: Float, toXPx: Float, toYPx: Float, durationMs: Long) {
        if (!enabled) return
        val start = SystemClock.uptimeMillis()
        mainHandler.post {
            show(
                CursorMotionState(
                    startMs = start,
                    x0 = fromXPx,
                    y0 = fromYPx,
                    targetX = toXPx,
                    targetY = toYPx,
                    travelMs = durationMs.coerceAtLeast(90L),
                    holdMs = durationMs.coerceAtLeast(90L),
                    swipe = true,
                ),
            )
        }
    }

    private fun show(next: CursorMotionState) {
        if (!ReetAccessibilityService.isEnabled()) return
        motion = next
        if (pointerView == null) {
            val pv = PointerView()
            val flags = Params.FLAG_NOT_TOUCHABLE or
                Params.FLAG_NOT_FOCUSABLE or
                Params.FLAG_LAYOUT_IN_SCREEN or
                Params.FLAG_LAYOUT_NO_LIMITS
            val params = Params(
                Params.MATCH_PARENT,
                Params.MATCH_PARENT,
                Params.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setFitInsetsTypes(0)
                    layoutInDisplayCutoutMode = Params.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
            try {
                windowManager.addView(pv, params)
                pointerView = pv
            } catch (_: WindowManager.BadTokenException) {
                motion = null
            } catch (_: SecurityException) {
                motion = null
            } catch (_: WindowManager.InvalidDisplayException) {
                motion = null
            } catch (_: Throwable) {
                motion = null
            }
        }
        pointerView?.invalidate()
    }

    fun clear() {
        mainHandler.removeCallbacksAndMessages(null)
        motion = null
        mainHandler.post {
            pointerView?.let { view ->
                runCatching { windowManager.removeViewImmediate(view) }
            }
            pointerView = null
        }
    }

    private inner class PointerView : View(service) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
        private val origin = IntArray(2)
        private val density = resources.displayMetrics.density.coerceAtLeast(1f)
        private val arrow = Path().apply {
            moveTo(0f, 0f)
            lineTo(4f, 25f)
            lineTo(10f, 19f)
            lineTo(15f, 29f)
            lineTo(20f, 26f)
            lineTo(15f, 16f)
            lineTo(24f, 15f)
            close()
        }

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            isFocusable = false
        }

        override fun onDraw(canvas: Canvas) {
            val m = motion ?: return
            val now = SystemClock.uptimeMillis()
            val alpha = m.opacity(now)
            if (alpha <= 0f) {
                mainHandler.post { if (motion === m) clear() }
                return
            }
            getLocationOnScreen(origin)
            canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
            canvas.scale(density, density)

            val accent = if (jarvisTheme) JARVIS_SKY_BLUE else REET_NEON_PINK
            if (!m.swipe) {
                drawRipple(canvas, m, now - m.startMs, accent)
                if (m.secondTapOffsetMs > 0L) {
                    drawRipple(canvas, m, now - m.startMs - m.secondTapOffsetMs, accent)
                }
            }
            val xDp = m.x(now) / density
            val yDp = m.y(now) / density
            canvas.translate(xDp, yDp)
            canvas.scale(
                if (xDp + 26f > width / density) -1f else 1f,
                if (yDp + 31f > height / density) -1f else 1f,
            )

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = 0xFF0A0F1A.toInt()
            paint.alpha = (140f * alpha).toInt()
            canvas.drawPath(arrow, paint)

            paint.strokeWidth = 2.4f
            paint.color = android.graphics.Color.WHITE
            paint.alpha = (255f * alpha).toInt()
            canvas.drawPath(arrow, paint)

            paint.style = Paint.Style.FILL
            paint.color = accent
            paint.alpha = (255f * alpha).toInt()
            canvas.drawPath(arrow, paint)

            val age = now - m.startMs
            val settled = if (m.swipe) age >= m.holdMs else age >= m.secondTapOffsetMs + 380L
            if (settled && age < m.holdMs + 480L) {
                postInvalidateDelayed(m.holdMs + 480L - age)
            } else {
                postInvalidateOnAnimation()
            }
        }

        private fun drawRipple(canvas: Canvas, m: CursorMotionState, age: Long, accent: Int) {
            if (age !in 0..380L) return
            val t = age / 380f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f - 1.5f * t
            paint.color = accent
            paint.alpha = (225f * (1f - t)).toInt()
            canvas.drawCircle(
                m.targetX / density,
                m.targetY / density,
                5f + 29f * t * (2f - t),
                paint,
            )
        }
    }

    private companion object {
        const val REET_NEON_PINK = 0xFFFF5FA2.toInt()
        const val JARVIS_SKY_BLUE = 0xFF00E676.toInt()
    }
}

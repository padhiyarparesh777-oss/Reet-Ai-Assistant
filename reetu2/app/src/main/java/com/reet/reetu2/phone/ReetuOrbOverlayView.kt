package com.reet.reetu2.phone

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.provider.Settings
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.reet.reetu2.ui.hud.OrbState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Minimal 56dp Reetu orb rendered inside a 72dp floating overlay window.
 * Reflects the 5 OrbStates cleanly without mascot/cat/emoji visuals.
 */
class ReetuOrbOverlayView(context: Context) : View(context) {

    private var state: OrbState = OrbState.IDLE
    private var phase: Float = 0f
    private var activeAnimator: ValueAnimator? = null
    private var actPopScale: Float = 1f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F205070A")
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#FF1E2A36")
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private fun animatorScaleEnabled(): Boolean = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }.getOrDefault(true)

    fun setOrbState(next: OrbState) {
        if (state == next) return
        state = next
        contentDescription = when (next) {
            OrbState.IDLE -> "Reetu orb idle. Tap to talk."
            OrbState.LISTENING -> "Reetu listening"
            OrbState.THINKING -> "Reetu thinking"
            OrbState.ACTING -> "Reetu acting"
            OrbState.SPEAKING -> "Reetu speaking"
        }
        restartAnimatorForState()
        invalidate()
    }

    private fun restartAnimatorForState() {
        activeAnimator?.cancel()
        activeAnimator = null
        actPopScale = 1f

        if (!animatorScaleEnabled()) return

        when (state) {
            OrbState.IDLE -> {
                // Keep IDLE static or gently pulsed with low frequency to preserve battery.
                phase = 0f
            }
            OrbState.LISTENING -> {
                activeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1400L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        phase = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
            OrbState.THINKING -> {
                activeAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
                    duration = 900L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        phase = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
            OrbState.ACTING -> {
                activeAnimator = ValueAnimator.ofFloat(1f, 1.09f, 1f).apply {
                    duration = 200L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        actPopScale = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
            OrbState.SPEAKING -> {
                activeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 440L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        phase = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        }
    }

    fun stopAnimations() {
        activeAnimator?.cancel()
        activeAnimator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        restartAnimatorForState()
    }

    override fun onDetachedFromWindow() {
        stopAnimations()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val orbRadius = (28f * d) * actPopScale // 56dp orb inside 72dp window

        // Soft outer halo
        val haloAlpha = when (state) {
            OrbState.IDLE -> 30
            OrbState.LISTENING -> (48 * (1f - phase * 0.4f)).toInt()
            OrbState.THINKING -> 22
            OrbState.ACTING -> 64
            OrbState.SPEAKING -> (38 + 26 * phase).toInt()
        }
        haloPaint.color = Color.argb(haloAlpha, 110, 231, 242)
        canvas.drawCircle(cx, cy, orbRadius + 5f * d, haloPaint)

        // Core fill (#F205070A)
        canvas.drawCircle(cx, cy, orbRadius, bgPaint)

        when (state) {
            OrbState.IDLE -> {
                ringPaint.color = Color.argb(135, 110, 231, 242)
                ringPaint.strokeWidth = 1.4f * d
                canvas.drawCircle(cx, cy, orbRadius, ringPaint)

                corePaint.color = Color.argb(145, 110, 231, 242)
                canvas.drawCircle(cx, cy, 4f * d, corePaint)
            }

            OrbState.LISTENING -> {
                val expandR = orbRadius + 6f * d * phase
                val expandA = ((1f - phase) * 140).toInt().coerceIn(0, 255)
                if (expandA > 4) {
                    ringPaint.color = Color.argb(expandA, 110, 231, 242)
                    ringPaint.strokeWidth = 1.4f * d
                    canvas.drawCircle(cx, cy, expandR, ringPaint)
                }
                ringPaint.color = Color.argb(235, 110, 231, 242)
                ringPaint.strokeWidth = 2.0f * d
                canvas.drawCircle(cx, cy, orbRadius, ringPaint)

                corePaint.color = Color.argb(220, 110, 231, 242)
                canvas.drawCircle(cx, cy, 5.5f * d, corePaint)
            }

            OrbState.THINKING -> {
                trackPaint.strokeWidth = 1.2f * d
                canvas.drawCircle(cx, cy, orbRadius, trackPaint)

                ringPaint.color = Color.argb(220, 110, 231, 242)
                ringPaint.strokeWidth = 2.1f * d
                val l = cx - orbRadius
                val t = cy - orbRadius
                val r = cx + orbRadius
                val b = cy + orbRadius
                canvas.drawArc(l, t, r, b, phase, 90f, false, ringPaint)
                canvas.drawArc(l, t, r, b, -phase + 180f, 90f, false, ringPaint)
            }

            OrbState.ACTING -> {
                ringPaint.color = Color.argb(255, 110, 231, 242)
                ringPaint.strokeWidth = 2.2f * d
                canvas.drawCircle(cx, cy, orbRadius, ringPaint)

                corePaint.color = Color.argb(255, 110, 231, 242)
                canvas.drawCircle(cx, cy, 6f * d, corePaint)
            }

            OrbState.SPEAKING -> {
                ringPaint.color = Color.argb(200, 110, 231, 242)
                ringPaint.strokeWidth = 1.6f * d
                canvas.drawCircle(cx, cy, orbRadius, ringPaint)

                tickPaint.color = Color.argb(225, 110, 231, 242)
                tickPaint.strokeWidth = 1.8f * d
                val count = 5
                for (i in 0 until count) {
                    val deg = 45f + i * 22.5f
                    val rad = deg * (PI / 180.0)
                    val w = if (i % 2 == 0) phase else (1f - phase)
                    val len = (2.5f + 4.5f * w * (1f - abs(i - 2f) / 3f)) * d
                    val startR = orbRadius + 2f * d
                    val sx = cx + (startR * cos(rad)).toFloat()
                    val sy = cy + (startR * sin(rad)).toFloat()
                    val ex = cx + ((startR + len) * cos(rad)).toFloat()
                    val ey = cy + ((startR + len) * sin(rad)).toFloat()
                    canvas.drawLine(sx, sy, ex, ey, tickPaint)
                }
                corePaint.color = Color.argb((120 + 90 * phase).toInt(), 110, 231, 242)
                canvas.drawCircle(cx, cy, 5f * d, corePaint)
            }
        }
    }
}

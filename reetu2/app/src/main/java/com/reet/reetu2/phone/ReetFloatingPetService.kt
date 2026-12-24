package com.reet.reetu2.phone

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.reet.reetu2.MainActivity
import com.reet.reetu2.R
import com.reet.reetu2.ReetApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interactive floating Reet / Reetu / Reetly companion overlay that runs over all apps
 * inside a foreground service so the user can launch Voice or Chat in one tap.
 */
class ReetFloatingPetService : Service() {

    private var windowManager: WindowManager? = null
    private var rootLayout: LinearLayout? = null
    private var menuCard: LinearLayout? = null
    private var avatarView: FloatingPetAvatarView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var foregroundStarted = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val nicknameCycle = listOf("Reet", "Reetu", "Reetly")
    private var nicknameIdx = 0

    private val autoCollapseMenu = Runnable {
        setMenuExpanded(false)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForegroundNotification()
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    runCatching {
                        val repo = (application as ReetApp).settingsRepository
                        val cur = repo.current()
                        if (cur.floatingPetEnabled) repo.save(cur.copy(floatingPetEnabled = false))
                    }
                }
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (rootLayout == null) {
                    attachFloatingPetOverlay()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(autoCollapseMenu)
        snapAnimator?.cancel()
        avatarView?.stopAnimations()
        rootLayout?.let { view ->
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        rootLayout = null
        menuCard = null
        avatarView = null
        layoutParams = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Reet Floating Pet",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Keeps Reet • Reetu • Reetly floating companion active over other apps"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            501,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val voiceIntent = PendingIntent.getActivity(
            this,
            502,
            Intent(this, MainActivity::class.java).apply {
                putExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            503,
            Intent(this, ReetFloatingPetService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Reet · Reetu · Reetly active")
            .setContentText("Floating pet ready in background. Tap icon to talk.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, "Talk", voiceIntent)
            .addAction(0, "Hide", stopIntent)
            .build()

        if (!foregroundStarted) {
            foregroundStarted = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFloatingPetOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()

        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - dp(76f)
            y = (screenHeight * 0.34f).toInt()
        }
        layoutParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2f), dp(2f), dp(2f), dp(2f))
        }

        val avatar = FloatingPetAvatarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64f), dp(72f))
        }
        avatarView = avatar

        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#EE05070D"))
            cornerRadius = dp(18f).toFloat()
            setStroke(dp(1.2f), Color.parseColor("#FF3B82F6"))
        }
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(8f)
            }
        }
        menuCard = menu

        val titleView = TextView(this).apply {
            text = "Reet · Reetu · Reetly"
            setTextColor(Color.parseColor("#FF93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(2f), 0, dp(2f), dp(4f))
        }
        menu.addView(titleView)

        menu.addView(
            makeMenuButton(
                label = "🎙  Talk to Reetu",
                accentHex = "#FF2563EB",
            ) {
                setMenuExpanded(false)
                openMain(openVoice = true)
            },
        )
        menu.addView(
            makeMenuButton(
                label = "💬  Open Chat",
                accentHex = "#FF1E293B",
            ) {
                setMenuExpanded(false)
                openMain(openVoice = false)
            },
        )
        menu.addView(
            makeMenuButton(
                label = "✕  Hide Pet",
                accentHex = "#FF3F1D2B",
            ) {
                setMenuExpanded(false)
                serviceScope.launch {
                    runCatching {
                        val repo = (application as ReetApp).settingsRepository
                        val cur = repo.current()
                        repo.save(cur.copy(floatingPetEnabled = false))
                    }
                }
                stopSelf()
            },
        )

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        avatar.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    avatar.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                        setMenuExpanded(false)
                    }
                    if (moved) {
                        lp.x = (startX + dx).toInt().coerceIn(0, (screenWidth - dp(66f)).coerceAtLeast(0))
                        lp.y = (startY + dy).toInt().coerceIn(dp(24f), (screenHeight - dp(96f)).coerceAtLeast(dp(24f)))
                        runCatching { wm.updateViewLayout(container, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    avatar.animate().scaleX(1f).scaleY(1f).setDuration(130).start()
                    if (!moved) {
                        nicknameIdx = (nicknameIdx + 1) % nicknameCycle.size
                        avatar.setNickname(nicknameCycle[nicknameIdx])
                        setMenuExpanded(menu.visibility != View.VISIBLE)
                    } else {
                        snapToNearestEdge(container, lp, screenWidth, dp(70f))
                    }
                    true
                }
                else -> false
            }
        }

        container.addView(avatar)
        container.addView(menu)
        rootLayout = container
        wm.addView(container, params)
    }

    private fun makeMenuButton(
        label: String,
        accentHex: String,
        onClick: () -> Unit,
    ): TextView {
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor(accentHex))
            cornerRadius = dp(10f).toFloat()
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            background = bg
            setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(5f)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun setMenuExpanded(expanded: Boolean) {
        val menu = menuCard ?: return
        val container = rootLayout ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        mainHandler.removeCallbacks(autoCollapseMenu)
        if (expanded) {
            // Re-order so menu appears on screen side facing inward.
            val screenWidth = resources.displayMetrics.widthPixels
            val onRightHalf = lp.x > screenWidth / 2
            val avatar = avatarView
            if (avatar != null) {
                container.removeAllViews()
                if (onRightHalf) {
                    container.addView(menu)
                    container.addView(avatar)
                } else {
                    container.addView(avatar)
                    container.addView(menu)
                }
            }
            menu.visibility = View.VISIBLE
            menu.alpha = 0f
            menu.scaleX = 0.88f
            menu.scaleY = 0.88f
            menu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
            runCatching { wm.updateViewLayout(container, lp) }
            mainHandler.postDelayed(autoCollapseMenu, 5500L)
        } else if (menu.visibility == View.VISIBLE) {
            menu.visibility = View.GONE
            runCatching { wm.updateViewLayout(container, lp) }
        }
    }

    private fun snapToNearestEdge(
        container: LinearLayout,
        lp: WindowManager.LayoutParams,
        screenWidth: Int,
        petWidth: Int,
    ) {
        val wm = windowManager ?: return
        val targetX = if (lp.x + petWidth / 2 < screenWidth / 2) 0 else (screenWidth - petWidth).coerceAtLeast(0)
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(lp.x, targetX).apply {
            duration = 240L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                lp.x = anim.animatedValue as Int
                runCatching { wm.updateViewLayout(container, lp) }
            }
            start()
        }
    }

    private fun openMain(openVoice: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            if (openVoice) putExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    /** Animated pitch-black floating chibi Reet companion orb with blinking eyes and aura pulse. */
    private class FloatingPetAvatarView(context: Context) : View(context) {
        private var label = "Reet"
        private var phase = 0f
        private var blinkAmount = 0f

        private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF06080E")
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF60A5FA")
        }
        private val cheekPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFF43F5E")
        }
        private val earPath = Path()
        private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EE0A0E17")
        }
        private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#883B82F6")
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private val badgeRect = RectF()
        private val eyeRect = RectF()

        private val floatAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
            duration = 2800L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                phase = anim.animatedValue as Float
                val cycle = (phase / (Math.PI * 2.0)).toFloat()
                blinkAmount = if (cycle > 0.92f) {
                    val t = (cycle - 0.92f) / 0.08f
                    sin(t * Math.PI).toFloat()
                } else {
                    0f
                }
                invalidate()
            }
            start()
        }

        fun setNickname(name: String) {
            label = name
            invalidate()
        }

        fun stopAnimations() {
            floatAnimator.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val d = resources.displayMetrics.density
            val cx = width / 2f
            val bobY = sin(phase.toDouble()).toFloat() * 2.8f * d
            val cy = height * 0.41f + bobY
            val r = 20f * d

            // Glowing outer aura
            val pulse = 0.55f + 0.45f * cos(phase.toDouble()).toFloat()
            auraPaint.color = Color.argb((75 + 55 * pulse).toInt(), 59, 130, 246)
            canvas.drawCircle(cx, cy, r + 6f * d, auraPaint)

            // Cute cat-style companion ears
            earPath.reset()
            earPath.moveTo(cx - r * 0.72f, cy - r * 0.35f)
            earPath.lineTo(cx - r * 0.92f, cy - r * 1.15f)
            earPath.lineTo(cx - r * 0.25f, cy - r * 0.85f)
            earPath.close()
            canvas.drawPath(earPath, bodyPaint)

            earPath.reset()
            earPath.moveTo(cx + r * 0.72f, cy - r * 0.35f)
            earPath.lineTo(cx + r * 0.92f, cy - r * 1.15f)
            earPath.lineTo(cx + r * 0.25f, cy - r * 0.85f)
            earPath.close()
            canvas.drawPath(earPath, bodyPaint)

            // Pitch-black glossy orb head
            canvas.drawCircle(cx, cy, r, bodyPaint)

            // Animated gradient border ring
            ringPaint.strokeWidth = 2.1f * d
            ringPaint.shader = LinearGradient(
                cx - r,
                cy - r,
                cx + r,
                cy + r,
                Color.parseColor("#FF60A5FA"),
                Color.parseColor("#FFF43F5E"),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, r, ringPaint)

            // Expressive blinking eyes
            val eyeHalfH = (4.2f * d * (1f - 0.84f * blinkAmount)).coerceAtLeast(0.8f * d)
            val eyeOffsetX = 6.6f * d
            val eyeW = 3.1f * d
            eyeRect.set(cx - eyeOffsetX - eyeW, cy - eyeHalfH, cx - eyeOffsetX + eyeW, cy + eyeHalfH)
            canvas.drawRoundRect(eyeRect, 2.5f * d, 2.5f * d, eyePaint)
            eyeRect.set(cx + eyeOffsetX - eyeW, cy - eyeHalfH, cx + eyeOffsetX + eyeW, cy + eyeHalfH)
            canvas.drawRoundRect(eyeRect, 2.5f * d, 2.5f * d, eyePaint)

            // Tiny rose blush cheeks
            cheekPaint.alpha = 180
            canvas.drawCircle(cx - 11.2f * d, cy + 5.2f * d, 2.2f * d, cheekPaint)
            canvas.drawCircle(cx + 11.2f * d, cy + 5.2f * d, 2.2f * d, cheekPaint)

            // Bottom nickname pill: Reet / Reetu / Reetly
            textPaint.textSize = 9.5f * d
            val badgeW = 46f * d
            val badgeH = 14.5f * d
            val top = height - badgeH - 1.5f * d
            badgeRect.set(cx - badgeW / 2f, top, cx + badgeW / 2f, top + badgeH)
            canvas.drawRoundRect(badgeRect, 7f * d, 7f * d, badgePaint)
            badgeStrokePaint.strokeWidth = 0.9f * d
            canvas.drawRoundRect(badgeRect, 7f * d, 7f * d, badgeStrokePaint)
            canvas.drawText(label, cx, top + badgeH * 0.74f, textPaint)
        }
    }

    companion object {
        const val ACTION_START = "com.reet.reetu2.pet.START"
        const val ACTION_STOP = "com.reet.reetu2.pet.STOP"
        private const val CHANNEL_ID = "reet_floating_pet"
        private const val NOTIFICATION_ID = 4108

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, ReetFloatingPetService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ReetFloatingPetService::class.java))
            }
        }

        fun sync(context: Context, enabled: Boolean): Boolean {
            return if (enabled) {
                start(context)
            } else {
                stop(context)
                true
            }
        }
    }
}

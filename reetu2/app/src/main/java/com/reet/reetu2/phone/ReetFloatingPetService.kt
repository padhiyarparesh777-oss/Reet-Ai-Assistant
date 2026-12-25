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
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.reet.reetu2.MainActivity
import com.reet.reetu2.R
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetuOrbStateBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Floating Reetu orb overlay running inside a foreground service over other apps.
 * Tap starts voice listening; long-press opens a compact 3-item menu (Talk / Open Reetu / Hide).
 */
class ReetFloatingPetService : Service() {

    private var windowManager: WindowManager? = null
    private var rootLayout: LinearLayout? = null
    private var menuCard: LinearLayout? = null
    private var orbView: ReetuOrbOverlayView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var foregroundStarted = false
    private var preMenuX: Int? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var longPressTriggered = false
    private val longPressRunnable = Runnable {
        longPressTriggered = true
        setMenuExpanded(true)
    }
    private val autoCollapseMenu = Runnable {
        setMenuExpanded(false)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                // Notification actions are delivered via getForegroundService(), so satisfy the
                // startForeground contract only when this process wasn't already foreground.
                if (!foregroundStarted) {
                    ensureForegroundNotification(ReetuOrbStateBus.state.value)
                }
                hideAndStop()
                return START_NOT_STICKY
            }
            ACTION_STOP_ACTIVE -> {
                ReetuOrbStateBus.requestStop()
                if (!Settings.canDrawOverlays(this)) {
                    if (!foregroundStarted) {
                        ensureForegroundNotification(ReetuOrbStateBus.state.value)
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    foregroundStarted = false
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureForegroundNotification(ReetuOrbStateBus.state.value)
                if (rootLayout == null) {
                    attachOrbOverlay()
                    observeOrbState()
                }
                return START_STICKY
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    foregroundStarted = false
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureForegroundNotification(ReetuOrbStateBus.state.value)
                if (rootLayout == null) {
                    attachOrbOverlay()
                    observeOrbState()
                }
                return START_STICKY
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val container = rootLayout ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        setMenuExpanded(false)
        val bounds = currentScreenBounds(wm)
        val orbSizePx = (72f * resources.displayMetrics.density).toInt()
        val minY = (24f * resources.displayMetrics.density).toInt()
        val maxY = (bounds.height() - (96f * resources.displayMetrics.density).toInt()).coerceAtLeast(minY)
        lp.x = lp.x.coerceIn(0, (bounds.width() - orbSizePx).coerceAtLeast(0))
        lp.y = lp.y.coerceIn(minY, maxY)
        runCatching { wm.updateViewLayout(container, lp) }
        snapToNearestEdge(container, lp, bounds.width(), orbSizePx)
    }

    private fun hideAndStop() {
        foregroundStarted = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        serviceScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val repo = (application as ReetApp).settingsRepository
                    val cur = repo.current()
                    if (cur.floatingPetEnabled) repo.save(cur.copy(floatingPetEnabled = false))
                }
            }
            stopSelf()
        }
    }

    private fun currentScreenBounds(wm: WindowManager): Rect {
        val bounds = wm.currentWindowMetrics.bounds
        return Rect(0, 0, bounds.width(), bounds.height())
    }

    private fun observeOrbState() {
        serviceScope.launch {
            ReetuOrbStateBus.state.collect { state ->
                orbView?.setOrbState(state)
                if (foregroundStarted) {
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.notify(NOTIFICATION_ID, buildNotification(state))
                }
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(longPressRunnable)
        mainHandler.removeCallbacks(autoCollapseMenu)
        snapAnimator?.cancel()
        orbView?.stopAnimations()
        rootLayout?.let { view ->
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        rootLayout = null
        menuCard = null
        orbView = null
        layoutParams = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureForegroundNotification(state: OrbState) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reetu Voice Orb",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps the floating Reetu voice orb available over other apps"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)

        val notification = buildNotification(state)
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

    private fun buildNotification(state: OrbState): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            501,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val talkIntent = PendingIntent.getActivity(
            this,
            502,
            Intent(this, MainActivity::class.java).apply {
                putExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopActiveIntent = PendingIntent.getForegroundService(
            this,
            504,
            Intent(this, ReetFloatingPetService::class.java).setAction(ACTION_STOP_ACTIVE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val hideIntent = PendingIntent.getForegroundService(
            this,
            503,
            Intent(this, ReetFloatingPetService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = when (state) {
            OrbState.IDLE -> "Reetu ready"
            OrbState.LISTENING -> "Reetu · Listening"
            OrbState.THINKING -> "Reetu · Thinking"
            OrbState.ACTING -> "Reetu · Acting"
            OrbState.SPEAKING -> "Reetu · Speaking"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reet)
            .setContentTitle(title)
            .setContentText("Tap orb to talk. Long-press orb for options.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, "Talk", talkIntent)
            .addAction(0, "Stop", stopActiveIntent)
            .addAction(0, "Hide", hideIntent)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOrbOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()

        val initialBounds = currentScreenBounds(wm)
        val screenWidth = initialBounds.width()
        val screenHeight = initialBounds.height()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenWidth - dp(72f)).coerceAtLeast(0)
            y = (screenHeight * 0.34f).toInt()
        }
        layoutParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // 56dp orb inside 72dp touch window
        val orb = ReetuOrbOverlayView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(72f), dp(72f))
            setOrbState(ReetuOrbStateBus.state.value)
        }
        orbView = orb

        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#FF0B1016"))
            cornerRadius = dp(14f).toFloat()
            setStroke(dp(1f), Color.parseColor("#FF1E2A36"))
        }
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(6f)
                marginEnd = dp(6f)
            }
        }
        menuCard = menu

        menu.addView(
            makeMenuRow(label = "Talk", textColorHex = "#FF6EE7F2", fillHex = "#FF12303A") {
                setMenuExpanded(false)
                openMain(openVoice = true)
            },
        )
        menu.addView(
            makeMenuRow(label = "Open Reetu", textColorHex = "#FFF1F5F9", fillHex = "#FF111821") {
                setMenuExpanded(false)
                openMain(openVoice = false)
            },
        )
        menu.addView(
            makeMenuRow(label = "Hide", textColorHex = "#FFF87171", fillHex = "#FF111821") {
                setMenuExpanded(false)
                hideAndStop()
            },
        )

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

        orb.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    preMenuX = null
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    longPressTriggered = false
                    mainHandler.removeCallbacks(longPressRunnable)
                    mainHandler.postDelayed(longPressRunnable, longPressTimeout)
                    orb.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                        mainHandler.removeCallbacks(longPressRunnable)
                        setMenuExpanded(false)
                    }
                    if (moved) {
                        val bounds = currentScreenBounds(wm)
                        lp.x = (startX + dx).toInt().coerceIn(0, (bounds.width() - dp(72f)).coerceAtLeast(0))
                        lp.y = (startY + dy).toInt().coerceIn(dp(24f), (bounds.height() - dp(96f)).coerceAtLeast(dp(24f)))
                        runCatching { wm.updateViewLayout(container, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    orb.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    if (moved) {
                        snapToNearestEdge(container, lp, currentScreenBounds(wm).width(), dp(72f))
                    } else if (!longPressTriggered) {
                        if (menu.visibility == View.VISIBLE) {
                            setMenuExpanded(false)
                        } else {
                            openMain(openVoice = true)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        container.addView(orb)
        container.addView(menu)
        rootLayout = container
        wm.addView(container, params)
    }

    private fun makeMenuRow(
        label: String,
        textColorHex: String,
        fillHex: String,
        onClick: () -> Unit,
    ): TextView {
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dp(10f).toFloat()
            setStroke(dp(1f), Color.parseColor("#FF1E2A36"))
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textColorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            background = bg
            minHeight = dp(48f)
            minWidth = dp(120f)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(4f)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun setMenuExpanded(expanded: Boolean) {
        val menu = menuCard ?: return
        val container = rootLayout ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val orbWidth = (72f * density).toInt()
        val bounds = currentScreenBounds(wm)
        mainHandler.removeCallbacks(autoCollapseMenu)
        if (expanded) {
            val onRightHalf = lp.x + orbWidth / 2 > bounds.width() / 2
            val orb = orbView
            if (orb != null) {
                container.removeAllViews()
                if (onRightHalf) {
                    container.addView(menu)
                    container.addView(orb)
                } else {
                    container.addView(orb)
                    container.addView(menu)
                }
            }
            menu.visibility = View.VISIBLE
            if (onRightHalf) {
                if (preMenuX == null) preMenuX = lp.x
                menu.measure(
                    View.MeasureSpec.makeMeasureSpec(bounds.width(), View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                val menuWidthWithMargins = menu.measuredWidth + (12f * density).toInt()
                lp.x = ((preMenuX ?: lp.x) - menuWidthWithMargins).coerceAtLeast(0)
            }
            menu.alpha = 0f
            menu.scaleX = 0.92f
            menu.scaleY = 0.92f
            menu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start()
            runCatching { wm.updateViewLayout(container, lp) }
            mainHandler.postDelayed(autoCollapseMenu, 5500L)
        } else if (menu.visibility == View.VISIBLE) {
            menu.visibility = View.GONE
            preMenuX?.let { savedX ->
                lp.x = savedX.coerceIn(0, (bounds.width() - orbWidth).coerceAtLeast(0))
                preMenuX = null
            }
            runCatching { wm.updateViewLayout(container, lp) }
        }
    }

    private fun snapToNearestEdge(
        container: LinearLayout,
        lp: WindowManager.LayoutParams,
        screenWidth: Int,
        orbWidth: Int,
    ) {
        val wm = windowManager ?: return
        val targetX = if (lp.x + orbWidth / 2 < screenWidth / 2) 0 else (screenWidth - orbWidth).coerceAtLeast(0)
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
        runCatching {
            startActivity(intent)
        }.onFailure {
            runCatching {
                val pi = PendingIntent.getActivity(
                    this,
                    if (openVoice) 505 else 506,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Reetu Voice Orb",
                    NotificationManager.IMPORTANCE_LOW,
                )
                manager.createNotificationChannel(channel)
                val fallback = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_reet)
                    .setContentTitle(if (openVoice) "Tap to talk to Reetu" else "Tap to open Reetu")
                    .setContentText("Background launch was blocked by system settings.")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build()
                manager.notify(FALLBACK_OPEN_NOTIFICATION_ID, fallback)
            }
            runCatching {
                Toast.makeText(this, "Tap the Reetu notification to open.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        const val ACTION_START = "com.reet.reetu2.pet.START"
        const val ACTION_STOP = "com.reet.reetu2.pet.STOP"
        const val ACTION_STOP_ACTIVE = "com.reet.reetu2.pet.STOP_ACTIVE"
        private const val CHANNEL_ID = "reet_floating_pet"
        private const val NOTIFICATION_ID = 4108
        private const val FALLBACK_OPEN_NOTIFICATION_ID = 4109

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

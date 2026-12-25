package com.reet.reetu2.phone

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.reet.reetu2.MainActivity
import com.reet.reetu2.R
import com.reet.reetu2.ReetApp
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.ui.hud.OrbCaptionBus
import com.reet.reetu2.ui.hud.OrbCaptionPolicy
import com.reet.reetu2.ui.hud.OrbCaptionState
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetuOrbStateBus
import com.reet.reetu2.ui.hud.reduceOrbState
import com.reet.reetu2.vm.ChatUiState
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.voice.SpeechInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.abs

/**
 * Floating Reetu orb overlay running inside a foreground service over other apps.
 *
 * Tap starts in-place background voice listening when possible (otherwise opens Reetu's voice HUD);
 * long-press opens a compact 3-item menu (Talk / Open Reetu / Hide).
 * While Reetu is in the background the service also:
 *  - listens for voice commands (restarting Android's one-shot recognizer with backoff),
 *  - mirrors live microphone text + streamed/final replies in a touch-through caption card,
 *  - runs occasional proactive check-ins and remembers the user via the shared memory store.
 */
class ReetFloatingPetService : Service() {

    private var windowManager: WindowManager? = null
    private var rootLayout: LinearLayout? = null
    private var menuCard: LinearLayout? = null
    private var orbView: ReetuOrbOverlayView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var foregroundStarted = false
    private var micForegroundTypeEnabled = false
    private var preMenuX: Int? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app: ReetApp get() = application as ReetApp

    private val headlessStore = ViewModelStore()
    private var headlessVm: ChatViewModel? = null

    private var backgroundLoopsStarted = false
    private var settingsLoaded = false
    @Volatile
    private var stopping = false

    @Volatile
    private var latestStartId = 0

    @Volatile
    private var startGeneration = 0
    private var hideJob: Job? = null
    private var openFallbackToken = 0
    private var lastSettings: AppSettings = AppSettings()
    private var headlessState: ChatUiState = ChatUiState()
    private var previousHeadlessSpeaking = false
    private var previousHeadlessSpeechPending = false
    private var headlessSpeech: SpeechInput? = null
    private var headlessListening = false
    private var headlessTranscribing = false
    private var headlessStartPending = false
    private var headlessAwaitingReply = false
    private var headlessAwaitingReplySinceElapsed = 0L
    private var consecutiveSpeechErrors = 0
    private var listenNotBeforeElapsed = 0L
    private var watchdogToken = 0
    private var startWatchdogRunnable: Runnable? = null
    private var lastOrbPublished: OrbState? = null

    private var captionRoot: LinearLayout? = null
    private var captionUtteranceView: TextView? = null
    private var captionReplyView: TextView? = null
    private var captionStatusView: TextView? = null
    private var captionLayoutParams: WindowManager.LayoutParams? = null
    private var captionVisible = false
    private var lastCaptionSeqSeen = -1
    private var lastCaptionVisibleElapsed = 0L

    private var serviceStartedAtMs = 0L
    private var screenInteractive = true
    private var screenReceiverRegistered = false
    private var lastCheckinAtMs = 0L
    private var checkinLoaded = false
    private var checkinRunning = false
    private var checkinNotificationText: String? = null
    private var checkinNotificationUntilElapsed = 0L

    private var longPressTriggered = false
    private val longPressRunnable = Runnable {
        longPressTriggered = true
        setMenuExpanded(true)
    }
    private val autoCollapseMenu = Runnable {
        setMenuExpanded(false)
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            screenInteractive = when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> false
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> isScreenInteractive()
                else -> isScreenInteractive()
            }
            if (!screenInteractive) stopHeadlessListening()
            updateOrbAnimations()
            publishHeadlessOrbState()
            refreshCaptionOverlay()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        startGeneration++
        when (intent?.action) {
            ACTION_STOP -> {
                // Notification actions are delivered via getForegroundService(), so satisfy the
                // startForeground contract even when tearing down immediately.
                if (!foregroundStarted) {
                    ensureForegroundNotification(ReetuOrbStateBus.state.value)
                }
                hideAndStop(startId)
                return START_NOT_STICKY
            }
            ACTION_STOP_ACTIVE -> {
                if (!foregroundStarted) {
                    ensureForegroundNotification(ReetuOrbStateBus.state.value)
                }
                cancelHideForRestart()
                stopActiveTurn()
                if (!Settings.canDrawOverlays(this)) {
                    stopForegroundAndSelf(startId)
                    return START_NOT_STICKY
                }
                return startOverlayOrStop(startId)
            }
            else -> {
                cancelHideForRestart()
                if (!Settings.canDrawOverlays(this)) {
                    // Still honour the startForegroundService() contract before stopping.
                    if (!foregroundStarted) {
                        ensureForegroundNotification(ReetuOrbStateBus.state.value)
                    }
                    stopForegroundAndSelf(startId)
                    return START_NOT_STICKY
                }
                return startOverlayOrStop(startId)
            }
        }
    }

    private fun stopForegroundAndSelf(startId: Int) {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        foregroundStarted = false
        stopSelfResult(startId)
    }

    private fun cancelHideForRestart() {
        hideJob?.cancel()
        hideJob = null
        val wasStopping = stopping
        stopping = false
        if (FloatingOrbLifecyclePolicy.shouldRestoreOverlayOnRestart(wasStopping, rootLayout != null)) {
            rootLayout?.visibility = View.VISIBLE
        }
    }

    private fun startOverlayOrStop(startId: Int = latestStartId): Int {
        if (!ensureForegroundNotification(ReetuOrbStateBus.state.value)) {
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }
        if (rootLayout == null) {
            val attached = runCatching { attachOrbOverlay() }.isSuccess && rootLayout != null
            if (attached) observeOrbState()
        } else {
            rootLayout?.visibility = View.VISIBLE
        }
        if (rootLayout == null) {
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }
        updateOrbAnimations()
        startBackgroundEngine()
        return START_STICKY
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
        captionLayoutParams?.let { clp ->
            captionRoot?.let { root -> runCatching { wm.updateViewLayout(root, clp) } }
        }
    }

    private fun hideAndStop(startId: Int = latestStartId) {
        if (stopping) return
        stopping = true
        val hideGeneration = startGeneration
        foregroundStarted = false
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        hideJob?.cancel()
        hideJob = serviceScope.launch {
            withContext(Dispatchers.IO) {
                val stillCurrent = {
                    FloatingOrbLifecyclePolicy.isHideStillCurrent(
                        hideGeneration = hideGeneration,
                        currentGeneration = startGeneration,
                        hideStartId = startId,
                        latestStartId = latestStartId,
                    )
                }
                if (!stillCurrent()) return@withContext
                runCatching {
                    val repo = (application as ReetApp).settingsRepository
                    val cur = repo.current()
                    if (cur.floatingPetEnabled && stillCurrent()) {
                        repo.save(cur.copy(floatingPetEnabled = false))
                    }
                }
            }
            // A newer ACTION_START arrived while the settings write was in flight:
            // do not kill the freshly restarted overlay.
            if (FloatingOrbLifecyclePolicy.isHideStillCurrent(
                    hideGeneration = hideGeneration,
                    currentGeneration = startGeneration,
                    hideStartId = startId,
                    latestStartId = latestStartId,
                )
            ) {
                stopSelfResult(startId)
            }
        }
        stopHeadlessListening()
        headlessAwaitingReply = false
        runCatching { headlessVm?.stopSpeaking() }
        runCatching { headlessVm?.stop() }
        OrbCaptionBus.clear()
        rootLayout?.visibility = View.GONE
        captionRoot?.visibility = View.GONE
        captionVisible = false
        orbView?.stopAnimations()
    }

    private fun currentScreenBounds(wm: WindowManager): Rect {
        val bounds = wm.currentWindowMetrics.bounds
        return Rect(0, 0, bounds.width(), bounds.height())
    }

    private fun observeOrbState() {
        serviceScope.launch {
            ReetuOrbStateBus.state.collect { state ->
                orbView?.setOrbState(state)
                updateOrbAnimations()
                refreshNotification(state)
            }
        }
    }

    override fun onDestroy() {
        stopping = true
        startGeneration++
        hideJob?.cancel()
        hideJob = null
        openFallbackToken++
        serviceScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        cancelStartWatchdog()
        unregisterScreenReceiver()
        snapAnimator?.cancel()
        backgroundLoopsStarted = false
        headlessSpeech?.destroy()
        headlessSpeech = null
        headlessListening = false
        headlessTranscribing = false
        headlessStartPending = false
        runCatching { headlessVm?.stopSpeaking() }
        runCatching { headlessVm?.stop() }
        runCatching { headlessStore.clear() }
        headlessVm = null
        orbView?.stopAnimations()
        rootLayout?.let { view ->
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        captionRoot?.let { view ->
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        rootLayout = null
        menuCard = null
        orbView = null
        layoutParams = null
        captionRoot = null
        captionUtteranceView = null
        captionReplyView = null
        captionStatusView = null
        captionLayoutParams = null
        if (!ReetForegroundBus.isForeground.value) {
            ReetuOrbStateBus.publish(OrbState.IDLE)
        }
        OrbCaptionBus.clear()
        super.onDestroy()
    }

    // -- foreground notification & background engine ----------------------

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** On Android 14+ background microphone use requires an accepted microphone FGS type. */
    private fun isMicForegroundTypeReady(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || micForegroundTypeEnabled

    private fun updateOrbAnimations() {
        val powerSave = (getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.isPowerSaveMode ?: false
        val idle = ReetuOrbStateBus.state.value == OrbState.IDLE &&
            (ReetForegroundBus.isForeground.value || !headlessListening)
        val enabled = lastSettings.animations &&
            screenInteractive &&
            !isDeviceLocked() &&
            !(powerSave && idle)
        orbView?.setAnimationsEnabled(enabled)
        orbView?.refreshAnimationGate()
    }

    private fun isAudioBusy(ownSessionActive: Boolean): Boolean {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        if (audioManager.mode != AudioManager.MODE_NORMAL) return true
        val sources = runCatching {
            audioManager.activeRecordingConfigurations.map { it.clientAudioSource }
        }.getOrDefault(emptyList())
        return BackgroundListeningPolicy.recordingConflicts(
            clientSources = sources,
            ownSessionActive = ownSessionActive,
        )
    }

    private fun stopActiveTurn() {
        val foreground = ReetForegroundBus.isForeground.value
        stopHeadlessListening()
        headlessAwaitingReply = false
        listenNotBeforeElapsed = 0L
        consecutiveSpeechErrors = 0
        runCatching { headlessVm?.stop() }
        runCatching { headlessVm?.stopSpeaking() }
        OrbCaptionBus.publishStatus("Ruk gaya.")
        if (foreground) {
            ReetuOrbStateBus.requestStop()
        } else {
            publishHeadlessOrbState(force = true)
        }
        refreshCaptionOverlay()
    }

    /**
     * Orb tap: background tap starts/restarts an in-place one-shot listen (interrupting
     * TTS or an in-flight turn); when Reetu is already on screen it opens the voice HUD.
     */
    private fun onOrbTapped() {
        if (ReetForegroundBus.isForeground.value) {
            openMain(openVoice = true)
            return
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        if (headlessListening && !headlessTranscribing && !headlessStartPending) {
            return
        }
        val canTryBackgroundMic = hasMicPermission() &&
            isMicForegroundTypeReady() &&
            screenInteractive &&
            !isDeviceLocked()
        if (!canTryBackgroundMic) {
            if (!hasMicPermission() || !isMicForegroundTypeReady()) {
                // The OS will not grant background microphone use; open the voice HUD.
                openMain(openVoice = true)
            } else {
                OrbCaptionBus.publishStatus(
                    if (isDeviceLocked()) "Screen unlock karke orb tap karein."
                    else "Abhi call ya recording chal rahi hai — baad me bolein.",
                )
                lastCaptionVisibleElapsed = nowElapsed
                refreshCaptionOverlay()
            }
            return
        }
        if (isAudioBusy(ownSessionActive = true)) {
            OrbCaptionBus.publishStatus("Abhi call ya recording chal rahi hai — baad me bolein.")
            lastCaptionVisibleElapsed = nowElapsed
            refreshCaptionOverlay()
            return
        }
        stopHeadlessListening()
        headlessAwaitingReply = false
        runCatching { headlessVm?.stop() }
        listenNotBeforeElapsed = 0L
        consecutiveSpeechErrors = 0
        maybeEvaluateBackgroundListening(
            nowElapsed = nowElapsed,
            ignoreCooldown = true,
            interrupting = true,
        )
        if (headlessStartPending || headlessListening) {
            OrbCaptionBus.publishStatus("Sun rahi hoon…")
            lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
            refreshCaptionOverlay()
        } else {
            // Recognizer unavailable / gate blocked: fall back to opening Reetu's voice HUD.
            openMain(openVoice = true)
        }
    }

    private fun ensureForegroundNotification(state: OrbState): Boolean {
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

        if (!foregroundStarted) {
            val notification = buildNotification(state)
            foregroundStarted = startForegroundCompat(notification)
        }
        return foregroundStarted
    }

    private fun startForegroundCompat(notification: Notification): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var started = false
            var withMic = false
            if (hasMicPermission()) {
                started = runCatching {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                    )
                }.isSuccess
                withMic = started
            }
            if (!started) {
                started = runCatching {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                    )
                }.isSuccess
            }
            if (started) micForegroundTypeEnabled = withMic
            return started
        }
        val started = runCatching { startForeground(NOTIFICATION_ID, notification) }.isSuccess
        if (started) micForegroundTypeEnabled = true
        return started
    }

    /**
     * If the service first started without microphone permission (so only the special-use
     * type was granted), upgrade the foreground service type while the app is visible so
     * Android 14+ permits microphone access once Reetu goes back to the background.
     */
    private fun maybeUpgradeForegroundMic() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        if (!foregroundStarted || micForegroundTypeEnabled || !hasMicPermission()) return
        val ok = runCatching {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(ReetuOrbStateBus.state.value),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        }.isSuccess
        if (ok) micForegroundTypeEnabled = true
    }

    private fun refreshNotification(state: OrbState) {
        if (!foregroundStarted) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(state)) }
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

        val checkinText = checkinNotificationText?.takeIf {
            SystemClock.elapsedRealtime() < checkinNotificationUntilElapsed
        }
        val title = if (checkinText != null) {
            "Reetu · Check-in"
        } else {
            when (state) {
                OrbState.IDLE -> "Reetu ready"
                OrbState.LISTENING -> "Reetu · Listening"
                OrbState.THINKING -> "Reetu · Thinking"
                OrbState.ACTING -> "Reetu · Acting"
                OrbState.SPEAKING -> "Reetu · Speaking"
            }
        }
        val contentText = checkinText ?: when (state) {
            OrbState.IDLE -> "Tap orb to talk. Long-press orb for options."
            OrbState.LISTENING -> "Listening… bolkar command dein."
            OrbState.THINKING -> "Soch rahi hoon…"
            OrbState.ACTING -> "Phone par action chal raha hai…"
            OrbState.SPEAKING -> "Reply sun rahi hoon…"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reet)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, "Talk", talkIntent)
            .addAction(0, "Stop", stopActiveIntent)
            .addAction(0, "Hide", hideIntent)
            .build()
    }

    private fun headlessViewModel(): ChatViewModel = headlessVm ?: ViewModelProvider(
        headlessStore,
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
                    return ChatViewModel(application) as T
                }
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        },
    ).get(ChatViewModel::class.java).also { headlessVm = it }

    private fun startBackgroundEngine() {
        if (backgroundLoopsStarted) return
        backgroundLoopsStarted = true
        serviceStartedAtMs = System.currentTimeMillis()
        screenInteractive = isScreenInteractive()
        registerScreenReceiver()

        val vm = headlessViewModel()
        val startForeground = ReetForegroundBus.isForeground.value
        vm.orbCaptionPublishingEnabled = !startForeground
        vm.ttsPlaybackAllowed = !startForeground
        updateOrbAnimations()
        val initialCaption = OrbCaptionBus.state.value
        lastCaptionSeqSeen = initialCaption.seq
        val captionAge = (System.currentTimeMillis() - initialCaption.updatedAtMs).coerceAtLeast(0L)
        lastCaptionVisibleElapsed = SystemClock.elapsedRealtime() - captionAge
        bindCaptionViews(initialCaption)
        refreshCaptionOverlay()

        serviceScope.launch {
            app.settingsRepository.settings.collect { next ->
                lastSettings = next
                settingsLoaded = true
                if (!next.floatingPetEnabled) {
                    hideAndStop()
                    return@collect
                }
                if (!next.backgroundListeningEnabled) {
                    stopHeadlessListening()
                }
                if (ReetForegroundBus.isForeground.value) {
                    maybeUpgradeForegroundMic()
                }
                updateOrbAnimations()
                publishHeadlessOrbState()
            }
        }

        serviceScope.launch {
            vm.state.collect { state ->
                val wasSpeaking = previousHeadlessSpeaking
                val wasSpeechPending = previousHeadlessSpeechPending
                previousHeadlessSpeaking = state.speaking
                previousHeadlessSpeechPending = state.speechPending
                headlessState = state
                if (state.isStreaming || state.requestInFlight || state.pendingConfirmation != null) {
                    headlessAwaitingReply = false
                }
                val speakingNow = state.speaking || state.speechPending
                if (speakingNow && !(wasSpeaking || wasSpeechPending)) {
                    stopHeadlessListening()
                }
                if (speakingNow && ReetForegroundBus.isForeground.value) {
                    // The Compose HUD owns spoken output while Reetu is on screen.
                    runCatching { vm.stopSpeaking() }
                }
                if (!state.speaking && wasSpeaking) {
                    listenNotBeforeElapsed = maxOf(
                        listenNotBeforeElapsed,
                        SystemClock.elapsedRealtime() + SPEECH_END_GRACE_MS,
                    )
                }
                publishHeadlessOrbState()
                refreshCaptionOverlay()
            }
        }

        serviceScope.launch {
            ReetForegroundBus.isForeground.collect { foreground ->
                if (foreground) {
                    stopHeadlessListening()
                    headlessAwaitingReply = false
                    runCatching {
                        headlessVm?.let { vm ->
                            vm.orbCaptionPublishingEnabled = false
                            vm.ttsPlaybackAllowed = false
                            // Cancel any in-flight headless stream + TTS so it cannot
                            // speak or overwrite captions over the foreground app.
                            vm.stop()
                        }
                    }
                    OrbCaptionBus.clear()
                    runCatching {
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.cancel(FALLBACK_OPEN_NOTIFICATION_ID)
                    }
                    maybeUpgradeForegroundMic()
                    // The HUD publishes its own orb state while MainActivity is started.
                    lastOrbPublished = null
                } else {
                    runCatching {
                        headlessVm?.let { vm ->
                            vm.orbCaptionPublishingEnabled = true
                            vm.ttsPlaybackAllowed = true
                        }
                    }
                    lastOrbPublished = null
                    listenNotBeforeElapsed = maxOf(
                        listenNotBeforeElapsed,
                        SystemClock.elapsedRealtime() + BACKGROUND_START_GRACE_MS,
                    )
                    publishHeadlessOrbState(force = true)
                }
                updateOrbAnimations()
                refreshCaptionOverlay()
            }
        }

        serviceScope.launch {
            ReetForegroundBus.hudVisible.collect { refreshCaptionOverlay() }
        }

        serviceScope.launch {
            OrbCaptionBus.state.collect { cap ->
                if (cap.seq != lastCaptionSeqSeen) {
                    lastCaptionSeqSeen = cap.seq
                    lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                    bindCaptionViews(cap)
                    refreshCaptionOverlay()
                }
            }
        }

        serviceScope.launch {
            while (isActive) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val nowWall = System.currentTimeMillis()
                maybeExpireCheckinNotification(nowElapsed)
                if (headlessAwaitingReply &&
                    nowElapsed - headlessAwaitingReplySinceElapsed > AWAITING_REPLY_TIMEOUT_MS
                ) {
                    headlessAwaitingReply = false
                }
                val foreground = ReetForegroundBus.isForeground.value
                val locked = isDeviceLocked()
                if (foreground) {
                    maybeUpgradeForegroundMic()
                }
                updateOrbAnimations()
                maybeRunProactiveCheckin(nowWall)
                maybeEvaluateBackgroundListening(nowElapsed)
                var caption = OrbCaptionBus.state.value
                if (locked && !caption.isEmpty) {
                    OrbCaptionBus.clear()
                    caption = OrbCaptionBus.state.value
                }
                if (!caption.isEmpty && !foreground) {
                    val keepsAlive = OrbCaptionPolicy.keepsAlive(
                        caption = caption,
                        orbState = computeHeadlessOrbState(),
                        transcribing = headlessTranscribing,
                        awaitingReply = headlessAwaitingReply || headlessState.requestInFlight,
                    )
                    if (keepsAlive) {
                        lastCaptionVisibleElapsed = nowElapsed
                    } else if (OrbCaptionPolicy.isExpired(
                            caption = caption,
                            nowElapsedMs = nowElapsed,
                            lastVisibleElapsedMs = lastCaptionVisibleElapsed,
                            keepsAlive = keepsAlive,
                        )
                    ) {
                        OrbCaptionBus.clear()
                    }
                }
                refreshCaptionOverlay()
                delay(SERVICE_TICK_MS)
            }
        }
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isInteractive ?: true
    }

    private fun isDeviceLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return runCatching { km?.isDeviceLocked == true }.getOrDefault(false)
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }.onSuccess { screenReceiverRegistered = true }
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { unregisterReceiver(screenReceiver) }
        screenReceiverRegistered = false
    }

    private fun computeHeadlessOrbState(): OrbState {
        val preview = if (headlessState.isStreaming) {
            headlessState.messages
                .firstOrNull { it.id == headlessState.streamingMessageId }
                ?.content
                .orEmpty()
        } else {
            ""
        }
        val liveStep = if (headlessState.isStreaming) headlessState.currentActionSteps.lastOrNull() else null
        val liveStepLabel = liveStep?.let { step -> step.title.ifBlank { step.message } }.orEmpty()
        return reduceOrbState(
            listening = headlessListening && !headlessTranscribing,
            speaking = headlessState.speaking,
            isStreaming = headlessState.isStreaming ||
                headlessState.requestInFlight ||
                headlessAwaitingReply ||
                headlessState.speechPending,
            localActing = false,
            streamingPreview = preview,
            transcribing = headlessTranscribing,
            hasLiveSteps = headlessState.isStreaming && headlessState.currentActionSteps.isNotEmpty(),
            currentStepLabel = liveStepLabel,
        )
    }

    private fun publishHeadlessOrbState(force: Boolean = false) {
        if (stopping) return
        // While MainActivity is started the Compose HUD is the single orb-state owner.
        if (ReetForegroundBus.isForeground.value) return
        val next = computeHeadlessOrbState()
        if (!force && next == lastOrbPublished) return
        lastOrbPublished = next
        ReetuOrbStateBus.publish(next)
    }

    private fun ensureHeadlessSpeech(): SpeechInput = headlessSpeech ?: SpeechInput(this).also { speech ->
        speech.onPartial = { partial ->
            if (backgroundLoopsStarted) {
                OrbCaptionBus.publishUtterance(partial, final = false)
            }
        }
        speech.onListeningChanged = { active ->
            headlessListening = active
            if (active) {
                headlessTranscribing = false
                headlessStartPending = false
                cancelStartWatchdog()
            }
            // On end-of-speech SpeechInput emits onTranscribing(true) *before*
            // onListeningChanged(false), so never clear transcribing here.
            publishHeadlessOrbState()
            refreshCaptionOverlay()
        }
        speech.onTranscribing = { active ->
            headlessTranscribing = active
            if (active) {
                headlessListening = false
                headlessStartPending = false
                cancelStartWatchdog()
            }
            publishHeadlessOrbState()
        }
        speech.onRmsChanged = { /* OrbAudioBus is updated inside SpeechInput */ }
        speech.onFinal = { finalText ->
            headlessListening = false
            headlessTranscribing = false
            headlessStartPending = false
            cancelStartWatchdog()
            headlessSpeech?.stop()
            dispatchHeadlessCommand(finalText)
        }
        speech.onError = { message ->
            headlessListening = false
            headlessTranscribing = false
            headlessStartPending = false
            cancelStartWatchdog()
            val permissionIssue = message.contains("permission", ignoreCase = true)
            if (permissionIssue) {
                listenNotBeforeElapsed = SystemClock.elapsedRealtime() + 20_000L
            } else {
                consecutiveSpeechErrors = (consecutiveSpeechErrors + 1).coerceAtMost(5)
                listenNotBeforeElapsed = SystemClock.elapsedRealtime() + speechBackoffMs(consecutiveSpeechErrors)
            }
            publishHeadlessOrbState()
        }
    }

    private fun dispatchHeadlessCommand(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        OrbCaptionBus.publishUtterance(clean, final = true)
        OrbCaptionBus.beginTurn(clean)
        headlessAwaitingReply = true
        headlessAwaitingReplySinceElapsed = SystemClock.elapsedRealtime()
        listenNotBeforeElapsed = SystemClock.elapsedRealtime() + 900L
        consecutiveSpeechErrors = 0
        publishHeadlessOrbState(force = true)
        runCatching { headlessViewModel().sendVoiceCommand(clean) }
            .onFailure { error ->
                headlessAwaitingReply = false
                OrbCaptionBus.publishStatus(error.message ?: "Command nahi bhej paya.")
                publishHeadlessOrbState(force = true)
            }
    }

    private fun stopHeadlessListening() {
        cancelStartWatchdog()
        headlessStartPending = false
        headlessListening = false
        headlessTranscribing = false
        headlessSpeech?.stop()
        if (!ReetForegroundBus.isForeground.value) publishHeadlessOrbState()
    }

    private fun scheduleStartWatchdog() {
        cancelStartWatchdog()
        val token = ++watchdogToken
        val runnable = Runnable {
            if (token != watchdogToken) return@Runnable
            if (headlessStartPending && !headlessListening && !headlessTranscribing) {
                headlessStartPending = false
                headlessSpeech?.stop()
                consecutiveSpeechErrors = (consecutiveSpeechErrors + 1).coerceAtMost(5)
                listenNotBeforeElapsed = SystemClock.elapsedRealtime() + speechBackoffMs(consecutiveSpeechErrors)
                publishHeadlessOrbState()
            }
        }
        startWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, START_WATCHDOG_MS)
    }

    private fun cancelStartWatchdog() {
        watchdogToken++
        startWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        startWatchdogRunnable = null
    }

    private fun speechBackoffMs(errors: Int): Long = when (errors.coerceAtLeast(1)) {
        1 -> 1_200L
        2 -> 2_500L
        3 -> 5_000L
        else -> 8_000L
    }

    private fun maybeEvaluateBackgroundListening(
        nowElapsed: Long,
        ignoreCooldown: Boolean = false,
        interrupting: Boolean = false,
    ) {
        val activeOrPending = headlessListening || headlessTranscribing || headlessStartPending
        val settings = lastSettings
        val action = BackgroundListeningPolicy.decide(
            stopping = stopping,
            settingsLoaded = settingsLoaded,
            foreground = ReetForegroundBus.isForeground.value,
            screenInteractive = screenInteractive,
            deviceLocked = isDeviceLocked(),
            hasMicPermission = hasMicPermission(),
            micForegroundTypeReady = isMicForegroundTypeReady(),
            floatingPetEnabled = settings.floatingPetEnabled,
            backgroundListeningEnabled = settings.backgroundListeningEnabled,
            speaking = headlessState.speaking,
            speechPending = headlessState.speechPending,
            streaming = headlessState.isStreaming,
            requestInFlight = headlessState.requestInFlight,
            awaitingReply = headlessAwaitingReply,
            activeOrPending = activeOrPending,
            nowElapsed = nowElapsed,
            notBeforeElapsed = listenNotBeforeElapsed,
            audioBusy = isAudioBusy(activeOrPending || interrupting),
            ignoreCooldown = ignoreCooldown,
            interrupting = interrupting,
        )
        when (action) {
            BackgroundListeningAction.IGNORE, BackgroundListeningAction.WAIT -> return
            BackgroundListeningAction.PAUSE -> {
                if (activeOrPending) stopHeadlessListening()
                return
            }
            BackgroundListeningAction.START -> {
                if (activeOrPending) stopHeadlessListening()
                val speech = ensureHeadlessSpeech()
                if (!speech.isAvailable()) {
                    listenNotBeforeElapsed = nowElapsed + 15_000L
                    return
                }
                headlessTranscribing = false
                headlessStartPending = true
                headlessListening = false
                scheduleStartWatchdog()
                publishHeadlessOrbState()
                speech.start(settings.speechLanguage)
            }
        }
    }

    private suspend fun maybeRunProactiveCheckin(nowWallMs: Long) {
        if (stopping || !settingsLoaded || checkinRunning) return
        if (!checkinLoaded) {
            checkinLoaded = true
            lastCheckinAtMs = withContext(Dispatchers.IO) {
                runCatching { app.settingsRepository.lastCheckinAt() }.getOrDefault(0L)
            }
        }
        if (!lastSettings.proactiveCheckinsEnabled) return
        val busy = headlessState.speaking ||
            headlessState.speechPending ||
            headlessState.isStreaming ||
            headlessState.requestInFlight ||
            headlessListening ||
            headlessTranscribing ||
            headlessStartPending ||
            headlessAwaitingReply ||
            headlessState.pendingConfirmation != null
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val due = ProactiveCheckinPolicy.shouldCheckIn(
            nowMs = nowWallMs,
            lastCheckinAtMs = lastCheckinAtMs,
            enabled = lastSettings.proactiveCheckinsEnabled &&
                lastSettings.floatingPetEnabled &&
                !isDeviceLocked(),
            appInForeground = ReetForegroundBus.isForeground.value,
            screenInteractive = screenInteractive,
            userBusy = busy,
            hourOfDay = hour,
            firstEligibleAtMs = serviceStartedAtMs + ProactiveCheckinPolicy.FIRST_CHECKIN_DELAY_MS,
        )
        if (!due) return
        checkinRunning = true
        try {
            val variant = (nowWallMs / ProactiveCheckinPolicy.CHECKIN_INTERVAL_MS).toInt().coerceAtLeast(0)
            val message = ProactiveCheckinPolicy.buildMessage(
                hourOfDay = hour,
                userName = lastSettings.userName,
                variant = variant,
            )
            OrbCaptionBus.publishCheckin(message)
            lastCheckinAtMs = nowWallMs
            checkinNotificationText = message
            checkinNotificationUntilElapsed = SystemClock.elapsedRealtime() + CHECKIN_NOTIFICATION_MS
            refreshNotification(ReetuOrbStateBus.state.value)
            withContext(Dispatchers.IO) {
                runCatching { app.settingsRepository.markCheckinAt(nowWallMs) }
            }
        } finally {
            checkinRunning = false
        }
    }

    private fun maybeExpireCheckinNotification(nowElapsed: Long) {
        if (checkinNotificationText != null && nowElapsed >= checkinNotificationUntilElapsed) {
            checkinNotificationText = null
            checkinNotificationUntilElapsed = 0L
            refreshNotification(ReetuOrbStateBus.state.value)
        }
    }

    // -- translucent live caption overlay (touch-through) -----------------

    private fun attachCaptionOverlay(wm: WindowManager) {
        if (captionRoot != null) return
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()

        val shape = RoundedCornerShapeDrawable(
            radiusPx = dp(18f).toFloat(),
            fillColor = Color.argb(230, 10, 10, 10),
            strokeWidthPx = dp(1f),
            strokeColor = Color.argb(87, 255, 200, 61),
        )
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            visibility = View.GONE
        }
        fun captionText(color: Int, sizeSp: Float): TextView = TextView(this).apply {
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            maxWidth = dp(440f)
            setLineSpacing(0f, 1.08f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(3f)
            }
        }
        val utteranceView = captionText(Color.parseColor("#FFFFC83D"), 13f)
        val replyView = captionText(Color.parseColor("#FFFFFFFF"), 15f)
        val statusView = captionText(Color.parseColor("#FFA8A8A8"), 11f)
        root.addView(utteranceView)
        root.addView(replyView)
        root.addView(statusView)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(96f)
        }
        val added = runCatching {
            wm.addView(root, lp)
            true
        }.getOrDefault(false)
        if (!added) return
        captionRoot = root
        captionUtteranceView = utteranceView
        captionReplyView = replyView
        captionStatusView = statusView
        captionLayoutParams = lp
        captionVisible = false
        bindCaptionViews(OrbCaptionBus.state.value)
        refreshCaptionOverlay()
    }

    private fun bindCaptionViews(caption: OrbCaptionState) {
        captionUtteranceView?.apply {
            text = caption.utterance
            visibility = if (caption.utterance.isNotBlank()) View.VISIBLE else View.GONE
        }
        captionReplyView?.apply {
            text = caption.reply
            visibility = if (caption.reply.isNotBlank()) View.VISIBLE else View.GONE
        }
        captionStatusView?.apply {
            text = caption.status
            visibility = if (caption.status.isNotBlank()) View.VISIBLE else View.GONE
        }
    }

    private fun shouldShowCaption(): Boolean {
        if (stopping) return false
        // The overlay caption is background-only; foreground HUD/Screens own their UI.
        if (ReetForegroundBus.isForeground.value) return false
        if (isDeviceLocked() || !screenInteractive) return false
        val caption = OrbCaptionBus.state.value
        if (caption.isEmpty) return false
        val keepsAlive = OrbCaptionPolicy.keepsAlive(
            caption = caption,
            orbState = computeHeadlessOrbState(),
            transcribing = headlessTranscribing,
            awaitingReply = headlessAwaitingReply || headlessState.requestInFlight,
        )
        return OrbCaptionPolicy.shouldShow(
            caption = caption,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            lastVisibleElapsedMs = lastCaptionVisibleElapsed,
            keepsAlive = keepsAlive,
        )
    }

    private fun refreshCaptionOverlay() {
        val root = captionRoot ?: return
        val show = shouldShowCaption()
        val desired = if (show) View.VISIBLE else View.GONE
        if (captionVisible != show || root.visibility != desired) {
            captionVisible = show
            root.visibility = desired
        }
    }

    private class RoundedCornerShapeDrawable(
        radiusPx: Float,
        fillColor: Int,
        strokeWidthPx: Int,
        strokeColor: Int,
    ) : GradientDrawable() {
        init {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            setStroke(strokeWidthPx, strokeColor)
        }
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
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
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
            setColor(Color.parseColor("#FF0A0A0A"))
            cornerRadius = dp(14f).toFloat()
            setStroke(dp(1f), Color.parseColor("#FF2A2A2A"))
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
            makeMenuRow(label = "Talk", textColorHex = "#FFFFC83D", fillHex = "#FF2A2110") {
                setMenuExpanded(false)
                onOrbTapped()
            },
        )
        menu.addView(
            makeMenuRow(label = "Open Reetu", textColorHex = "#FFFFFFFF", fillHex = "#FF121212") {
                setMenuExpanded(false)
                openMain(openVoice = false)
            },
        )
        menu.addView(
            makeMenuRow(label = "Hide", textColorHex = "#FFFF5A52", fillHex = "#FF121212") {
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
                            onOrbTapped()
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
        attachCaptionOverlay(wm)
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
            setStroke(dp(1f), Color.parseColor("#FF2A2A2A"))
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
        val token = ++openFallbackToken
        val launched = runCatching { startActivity(intent) }.isSuccess
        if (!launched) {
            postOpenFallbackNotification(intent, openVoice)
            runCatching {
                Toast.makeText(this, "Tap the Reetu notification to open.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (ReetForegroundBus.isForeground.value) return
        // Android/ColorOS can silently drop background activity launches without throwing.
        // If MainActivity did not come to foreground shortly after, surface a tappable fallback.
        mainHandler.postDelayed({
            if (token == openFallbackToken && !ReetForegroundBus.isForeground.value) {
                postOpenFallbackNotification(intent, openVoice)
                runCatching {
                    Toast.makeText(
                        this,
                        "System ne background open roka — notification se kholen (ColorOS: background pop-up allow karein).",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }, OPEN_FALLBACK_CHECK_MS)
    }

    private fun postOpenFallbackNotification(intent: Intent, openVoice: Boolean) {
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
                .setContentText("Background open blocked. Tap here, or allow background pop-up / auto-launch in system settings.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            manager.notify(FALLBACK_OPEN_NOTIFICATION_ID, fallback)
        }
    }

    companion object {
        const val ACTION_START = "com.reet.reetu2.pet.START"
        const val ACTION_STOP = "com.reet.reetu2.pet.STOP"
        const val ACTION_STOP_ACTIVE = "com.reet.reetu2.pet.STOP_ACTIVE"
        private const val CHANNEL_ID = "reet_floating_pet"
        private const val NOTIFICATION_ID = 4108
        private const val FALLBACK_OPEN_NOTIFICATION_ID = 4109

        private const val SERVICE_TICK_MS = 350L
        private const val OPEN_FALLBACK_CHECK_MS = 1_500L
        private const val CHECKIN_NOTIFICATION_MS = 15_000L
        private const val AWAITING_REPLY_TIMEOUT_MS = 3_000L
        private const val START_WATCHDOG_MS = 6_000L
        private const val SPEECH_END_GRACE_MS = 650L
        private const val BACKGROUND_START_GRACE_MS = 180L

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, ReetFloatingPetService::class.java).setAction(ACTION_START)
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.isSuccess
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

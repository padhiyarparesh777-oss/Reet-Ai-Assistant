package com.reet.reetu2.phone

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.AlarmManager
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
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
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
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.CompanionVisualMode
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.ui.hud.OrbCaptionBus
import com.reet.reetu2.ui.hud.OrbCaptionPolicy
import com.reet.reetu2.ui.hud.OrbCaptionState
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetPose
import com.reet.reetu2.ui.hud.ReetThoughtBubbleEngine
import com.reet.reetu2.ui.hud.ReetuOrbStateBus
import com.reet.reetu2.ui.hud.reduceOrbState
import com.reet.reetu2.vision.ScreenVisionBus
import com.reet.reetu2.vision.ScreenVisionState
import com.reet.reetu2.vision.ScreenVisionStatus
import com.reet.reetu2.vm.ChatUiState
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.voice.ContinuousListeningPolicy
import com.reet.reetu2.voice.GeminiLivePhase
import com.reet.reetu2.voice.GeminiLiveState
import com.reet.reetu2.voice.SpeechInput
import com.reet.reetu2.voice.SilentSpeechTranscriber
import com.reet.reetu2.voice.VoiceSessionBus
import com.reet.reetu2.voice.VoiceSessionState
import com.reet.reetu2.voice.WakeWordMatcher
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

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
    private var characterContainer: FrameLayout? = null
    private var menuCard: LinearLayout? = null
    private var orbView: ReetuOrbOverlayView? = null
    private var stickerView: ReetStickerOverlayView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var edgePeekAnimator: ValueAnimator? = null
    private var isEdgePeeking = false
    private var isDraggingCharacter = false
    private var activeCharacterMode: CompanionVisualMode? = null
    private var activeCharacterSizeDp: Float = -1f
    private var lastAppliedPinkTheme: Boolean? = null
    private var lastAppliedThemeKey: String? = null
    private var lastAppliedBubbleSize: Float = -1f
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
    private var systemAnimationsEnabled = true
    private var systemAnimationsObserver: ContentObserver? = null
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
    private var headlessLiveState: GeminiLiveState = GeminiLiveState()
    private var previousLiveActive = false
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
    private var lastWakeActiveElapsedMs = 0L
    private var lastTapUpElapsedMs = 0L
    private var doubleTapFromPeeking = false
    private var preSingleTapVoicePaused = false
    private var bubbleHiddenByDoubleTap = false
    private var watchdogToken = 0
    private var startWatchdogRunnable: Runnable? = null
    private var lastOrbPublished: OrbState? = null

    private var captionRoot: LinearLayout? = null
    private var captionScrollView: ScrollView? = null
    private var captionHistoryContainer: LinearLayout? = null
    private var captionTitleView: TextView? = null
    private var captionUtteranceView: TextView? = null
    private var captionReplyView: TextView? = null
    private var captionStatusView: TextView? = null
    private var captionVisionBadge: TextView? = null
    private var captionStopVisionBtn: TextView? = null
    private var captionStopAgentBtn: TextView? = null
    private var captionOpenBtn: TextView? = null
    private var captionHideBtn: TextView? = null
    private var captionExpandBtn: TextView? = null
    private var captionMinBtn: TextView? = null
    private var captionCloseBtn: TextView? = null
    private var captionAttachBtn: TextView? = null
    private var captionLayoutParams: WindowManager.LayoutParams? = null
    private var captionVisible = false
    private var captionExpanded = false
    private var captionMinimized = false
    private var detachedCaptionMode = false
    private var voiceSessionPausedByUser = false
    /** True only between an explicit orb/tap talk request and the end of that single utterance. */
    private var backgroundVoiceArmed = false
    private var previousHeadlessBusy = false
    private var lastCaptionSeqSeen = -1
    private var lastCaptionVisibleElapsed = 0L
    private var statusInsetPx = 0
    private var navInsetPx = 0
    private var imeInsetPx = 0
    private var lastUtteranceSeen = ""
    private var lastHistoryUser = ""
    private var lastHistoryReply = ""
    private var lastCaptionHistoryRenderKey: CaptionHistoryRenderKey? = null
    private val sessionHistory = mutableListOf<Pair<Boolean, String>>()

    private var thoughtBubbleRoot: LinearLayout? = null
    private var thoughtBubblePill: TextView? = null
    private var thoughtBubbleDotMedium: View? = null
    private var thoughtBubbleDotSmall: View? = null
    private var thoughtBubbleLayoutParams: WindowManager.LayoutParams? = null
    private var thoughtBubbleVisible = false
    private var thoughtBubblePlacedAbove = true
    private var bubbleCycleStep = 0
    private var lastBubbleCycleElapsedMs = 0L
    private var lastBubbleTextShown = ""
    private var bubbleTemporaryOverrideText: String? = null
    private var bubbleTemporaryOverrideUntilMs = 0L

    private val resumeListeningRunnable = Runnable {
        if (!stopping && !ReetForegroundBus.isForeground.value) {
            maybeEvaluateBackgroundListening(SystemClock.elapsedRealtime(), ignoreCooldown = true)
        }
    }
    private val pendingSingleTapRunnable = Runnable {
        if (!stopping) {
            onOrbTapped()
        }
    }
    private val edgePeekRunnable = Runnable {
        if (canAutoEdgePeek()) {
            setEdgePeeking(peeking = true, animate = true)
        }
    }

    private data class CaptionHistoryRenderKey(
        val expanded: Boolean,
        val size: Int,
        val lastUser: String,
        val lastReply: String,
        val pinkTheme: Boolean,
        val themeKey: String = "",
        val agentName: String = "",
    )
    private var menuTalkRow: TextView? = null
    private var menuVisionRow: TextView? = null
    private var menuStopVisionRow: TextView? = null
    private var menuStopRow: TextView? = null
    private var menuOpenRow: TextView? = null
    private var menuHideRow: TextView? = null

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
        lastTapUpElapsedMs = 0L
        mainHandler.removeCallbacks(pendingSingleTapRunnable)
        setMenuExpanded(false)
        if (isEdgePeeking) {
            setEdgePeeking(peeking = false, animate = true)
        }
        performTapVibration()
        openMain(openVoice = false, openSettings = true)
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
            refreshThoughtBubbleOverlay()
        }
    }

    override fun onCreate() {
        super.onCreate()
        systemAnimationsEnabled = readSystemAnimationsEnabled()
        val observer = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                super.onChange(selfChange)
                val next = readSystemAnimationsEnabled()
                if (next == systemAnimationsEnabled) return
                systemAnimationsEnabled = next
                updateOrbAnimations()
                orbView?.refreshAnimationGate()
                stickerView?.refreshAnimationGate()
            }
        }
        systemAnimationsObserver = observer
        runCatching {
            contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
        }
    }

    private fun readSystemAnimationsEnabled(): Boolean = runCatching {
        Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }.getOrDefault(true)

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
                    ensureForegroundNotification(ReetuOrbStateBus.state.value, fromBoot = false)
                }
                cancelHideForRestart()
                stopActiveTurn()
                if (!Settings.canDrawOverlays(this)) {
                    stopForegroundAndSelf(startId)
                    return START_NOT_STICKY
                }
                return startOverlayOrStop(startId, fromBoot = false)
            }
            ACTION_TOGGLE_PAUSE -> {
                if (!foregroundStarted) {
                    ensureForegroundNotification(ReetuOrbStateBus.state.value, fromBoot = false)
                }
                cancelHideForRestart()
                val pausedNow = com.reet.reetu2.agent.AutomationControlBus.togglePause()
                OrbCaptionBus.publishStatus(
                    if (pausedNow) "Automation paused." else "Automation resumed.",
                )
                refreshNotification(ReetuOrbStateBus.state.value)
                refreshCaptionOverlay()
                if (!Settings.canDrawOverlays(this)) {
                    stopForegroundAndSelf(startId)
                    return START_NOT_STICKY
                }
                return startOverlayOrStop(startId, fromBoot = false)
            }
            else -> {
                val fromBoot = intent?.action == ACTION_BOOT_START
                cancelHideForRestart()
                if (!Settings.canDrawOverlays(this)) {
                    GuardianLog.warning(
                        component = GuardianComponent.BACKGROUND,
                        message = "Floating orb not started: overlay permission missing",
                        detail = "Draw-over-other-apps permission is not granted.",
                    )
                    // Still honour the startForegroundService() contract before stopping.
                    if (!foregroundStarted) {
                        ensureForegroundNotification(ReetuOrbStateBus.state.value, fromBoot = fromBoot)
                    }
                    stopForegroundAndSelf(startId)
                    return START_NOT_STICKY
                }
                return startOverlayOrStop(startId, fromBoot = fromBoot)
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
            setEdgePeeking(peeking = false, animate = false)
            refreshCaptionOverlay()
            refreshThoughtBubbleOverlay(forceTextRefresh = true)
        }
    }

    private fun startOverlayOrStop(startId: Int = latestStartId, fromBoot: Boolean = false): Int {
        cancelTaskReviveAlarm()
        if (!ensureForegroundNotification(ReetuOrbStateBus.state.value, fromBoot = fromBoot)) {
            GuardianLog.error(
                component = GuardianComponent.BACKGROUND,
                message = "Floating orb foreground notification failed",
                detail = "startForeground returned false; overlay service stopping.",
            )
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }
        if (!fromBoot) {
            maybeUpgradeForegroundMic()
        }
        val appInForeground = ReetForegroundBus.isForeground.value
        if (rootLayout == null) {
            val attached = runCatching { attachOrbOverlay() }
                .onFailure {
                    GuardianLog.error(
                        component = GuardianComponent.BACKGROUND,
                        message = "Failed to attach floating orb overlay",
                        throwable = it,
                    )
                }
                .isSuccess && rootLayout != null
            if (attached) observeOrbState()
        }
        rootLayout?.visibility = if (appInForeground) View.GONE else View.VISIBLE
        if (rootLayout == null) {
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }
        syncCharacterVisualAndSize()
        applyOverlayTheme(lastSettings.cutePinkThemeEnabled)
        updateOrbAnimations()
        startBackgroundEngine()
        if (!appInForeground) {
            scheduleEdgePeekIfEligible()
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val container = rootLayout ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        setMenuExpanded(false)
        setEdgePeeking(peeking = false, animate = false)
        val bounds = currentScreenBounds(wm)
        val sizePx = characterSizePx()
        val (minY, maxY) = safeYBounds(bounds.height(), sizePx)
        lp.x = lp.x.coerceIn(0, (bounds.width() - sizePx).coerceAtLeast(0))
        lp.y = lp.y.coerceIn(minY, maxY)
        runCatching { wm.updateViewLayout(container, lp) }
        positionCaptionAttachedToOrb(wm)
        positionThoughtBubble(wm)
        if (lastSettings.snapToEdge) {
            snapToNearestEdge(container, lp, bounds.width(), sizePx)
        } else {
            scheduleEdgePeekIfEligible()
        }
    }

    private fun hideAndStop(startId: Int = latestStartId, persistDisabled: Boolean = true) {
        // A newer ACTION_STOP must supersede an in-flight hide instead of returning
        // early: returning would let the old hide completion miss the newer startId
        // and strand the service.
        stopping = true
        cancelTaskReviveAlarm()
        openFallbackToken++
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
                if (persistDisabled) {
                    runCatching {
                        if (stillCurrent()) {
                            val repo = (application as ReetApp).settingsRepository
                            repo.disableFloatingPetIfEnabled()
                        }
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
        mainHandler.removeCallbacks(pendingSingleTapRunnable)
        mainHandler.removeCallbacks(edgePeekRunnable)
        snapAnimator?.cancel()
        edgePeekAnimator?.cancel()
        isEdgePeeking = false
        layoutParams?.let { it.flags = it.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv() }
        stopHeadlessListening()
        headlessAwaitingReply = false
        runCatching { headlessVm?.stopGeminiLive() }
        runCatching { headlessVm?.stopSpeaking() }
        runCatching { headlessVm?.stop() }
        OrbCaptionBus.clear()
        rootLayout?.visibility = View.GONE
        captionRoot?.visibility = View.GONE
        captionVisible = false
        thoughtBubbleRoot?.visibility = View.GONE
        thoughtBubbleVisible = false
        orbView?.stopAnimations()
        stickerView?.stopAnimations()
    }

    private fun currentScreenBounds(wm: WindowManager): Rect {
        val bounds = wm.currentWindowMetrics.bounds
        return Rect(0, 0, bounds.width(), bounds.height())
    }

    private fun observeOrbState() {
        serviceScope.launch {
            ReetuOrbStateBus.state.collect { state ->
                orbView?.setOrbState(state)
                stickerView?.setOrbState(state)
                if (state != OrbState.IDLE) {
                    unpeekIfNeeded()
                } else {
                    scheduleEdgePeekIfEligible()
                }
                updateOrbAnimations()
                refreshNotification(state)
                refreshThoughtBubbleOverlay(forceTextRefresh = true)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        ReetForegroundBus.setForeground(false)
        if (!FloatingOverlayVisualPolicy.shouldKeepAliveOnTaskRemoved(
                stopping = stopping,
                floatingPetEnabled = lastSettings.floatingPetEnabled,
                canDrawOverlays = Settings.canDrawOverlays(this),
            )
        ) {
            return
        }
        rootLayout?.let { container ->
            container.visibility = View.VISIBLE
            container.alpha = lastSettings.characterOpacity.coerceIn(0.30f, 1.0f)
        }
        setEdgePeeking(peeking = false, animate = false)
        orbView?.refreshAnimationGate()
        maybeUpgradeForegroundMic()
        publishHeadlessOrbState(force = true)
        scheduleEdgePeekIfEligible()
        scheduleTaskReviveAlarm()
    }

    override fun onDestroy() {
        stopping = true
        cancelTaskReviveAlarm()
        startGeneration++
        hideJob?.cancel()
        hideJob = null
        openFallbackToken++
        serviceScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        cancelStartWatchdog()
        unregisterScreenReceiver()
        snapAnimator?.cancel()
        snapAnimator = null
        edgePeekAnimator?.cancel()
        edgePeekAnimator = null
        characterContainer?.animate()?.cancel()
        orbView?.animate()?.cancel()
        stickerView?.animate()?.cancel()
        menuCard?.animate()?.cancel()
        systemAnimationsObserver?.let { observer ->
            runCatching { contentResolver.unregisterContentObserver(observer) }
        }
        systemAnimationsObserver = null
        backgroundLoopsStarted = false
        headlessSpeech?.destroy()
        headlessSpeech = null
        headlessListening = false
        headlessTranscribing = false
        headlessStartPending = false
        runCatching { headlessVm?.stopGeminiLive() }
        runCatching { headlessVm?.stopSpeaking() }
        runCatching { headlessVm?.stop() }
        runCatching { headlessStore.clear() }
        headlessVm = null
        orbView?.stopAnimations()
        stickerView?.stopAnimations()
        rootLayout?.let { view ->
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        captionRoot?.let { view ->
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        thoughtBubbleRoot?.let { view ->
            runCatching { windowManager?.removeViewImmediate(view) }
        }
        rootLayout = null
        characterContainer = null
        menuCard = null
        menuTalkRow = null
        menuVisionRow = null
        menuStopVisionRow = null
        menuStopRow = null
        menuOpenRow = null
        menuHideRow = null
        orbView = null
        stickerView = null
        layoutParams = null
        captionRoot = null
        captionScrollView = null
        captionHistoryContainer = null
        captionTitleView = null
        captionUtteranceView = null
        captionReplyView = null
        captionStatusView = null
        captionVisionBadge = null
        captionStopVisionBtn = null
        captionStopAgentBtn = null
        captionOpenBtn = null
        captionHideBtn = null
        captionExpandBtn = null
        captionMinBtn = null
        captionCloseBtn = null
        captionAttachBtn = null
        captionLayoutParams = null
        thoughtBubbleRoot = null
        thoughtBubblePill = null
        thoughtBubbleDotMedium = null
        thoughtBubbleDotSmall = null
        thoughtBubbleLayoutParams = null
        lastCaptionHistoryRenderKey = null
        preMenuX = null
        windowManager = null
        sessionHistory.clear()
        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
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
        val overlayVisible = rootLayout?.visibility == View.VISIBLE
        val enabled = overlayVisible &&
            !ReetForegroundBus.isForeground.value &&
            lastSettings.animations &&
            systemAnimationsEnabled &&
            screenInteractive &&
            !isDeviceLocked() &&
            !(powerSave && idle)
        orbView?.setAnimationsEnabled(enabled)
        stickerView?.setAnimationsEnabled(enabled)
    }

    private fun isAudioBusy(ownSessionActive: Boolean): Boolean {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        if (FloatingOverlayVisualPolicy.isAudioModeBlocking(audioManager.mode, ownSessionActive)) return true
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
        val nowElapsed = SystemClock.elapsedRealtime()
        com.reet.reetu2.agent.AutomationControlBus.emergencyStop("Stopped by user")
        backgroundVoiceArmed = false
        voiceSessionPausedByUser = true
        lastWakeActiveElapsedMs = 0L
        ReetForegroundTurnBus.clearWakeGrace()
        stopHeadlessListening()
        headlessAwaitingReply = false
        listenNotBeforeElapsed = maxOf(
            listenNotBeforeElapsed,
            nowElapsed + STOP_COOLDOWN_MS,
        )
        consecutiveSpeechErrors = 0
        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
        ReetForegroundTurnBus.requestStop()
        runCatching { headlessVm?.stopGeminiLive() }
        runCatching { headlessVm?.stop() }
        runCatching { headlessVm?.stopSpeaking() }
        OrbCaptionBus.publishStatus("Ruk gaya.")
        if (foreground) {
            ReetuOrbStateBus.requestStop()
        } else {
            publishHeadlessOrbState(force = true)
        }
        refreshCaptionOverlay()
        refreshThoughtBubbleOverlay(forceTextRefresh = true)
        scheduleEdgePeekIfEligible()
    }

    private fun isHeadlessGeminiLiveActive(): Boolean =
        headlessLiveState.phase != GeminiLivePhase.DISCONNECTED &&
            headlessLiveState.phase != GeminiLivePhase.ERROR

    /**
     * Orb tap: in background, toggles Gemini Live duplex (when configured with a Gemini key) or
     * starts/stops continuous speech listening; when foregrounded opens HUD.
     */
    private fun onOrbTapped() {
        if (ReetForegroundBus.isForeground.value) {
            openMain(openVoice = true)
            return
        }
        unpeekIfNeeded()
        val nowElapsed = SystemClock.elapsedRealtime()
        if (isHeadlessGeminiLiveActive()) {
            voiceSessionPausedByUser = true
            backgroundVoiceArmed = false
            lastWakeActiveElapsedMs = 0L
            runCatching { headlessVm?.stopGeminiLive() }
            VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
            OrbCaptionBus.publishStatus("Live voice band.")
            lastCaptionVisibleElapsed = nowElapsed
            publishHeadlessOrbState(force = true)
            refreshCaptionOverlay()
            refreshThoughtBubbleOverlay(forceTextRefresh = true)
            scheduleEdgePeekIfEligible()
            return
        }

        val preTapSessionActive = headlessListening || headlessTranscribing || headlessStartPending
        val busyExecutingOrSpeaking = headlessState.speaking ||
            headlessState.speechPending ||
            headlessState.isStreaming ||
            headlessState.requestInFlight ||
            headlessAwaitingReply ||
            headlessTranscribing

        if (headlessListening && !busyExecutingOrSpeaking) {
            voiceSessionPausedByUser = true
            backgroundVoiceArmed = false
            lastWakeActiveElapsedMs = 0L
            stopHeadlessListening()
            VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
            OrbCaptionBus.publishStatus("Voice band.")
            lastCaptionVisibleElapsed = nowElapsed
            publishHeadlessOrbState(force = true)
            refreshCaptionOverlay()
            refreshThoughtBubbleOverlay(forceTextRefresh = true)
            scheduleEdgePeekIfEligible()
            return
        }

        maybeUpgradeForegroundMic()
        val canTryBackgroundMic = hasMicPermission() &&
            isMicForegroundTypeReady() &&
            screenInteractive &&
            !isDeviceLocked()
        if (!canTryBackgroundMic) {
            voiceSessionPausedByUser = true
            VoiceSessionBus.publish(VoiceSessionState.PAUSED, sessionActive = false)
            if (!hasMicPermission() || !isMicForegroundTypeReady()) {
                OrbCaptionBus.publishStatus(ContinuousListeningPolicy.PERMISSION_REQUIRED_MESSAGE)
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
        if (isAudioBusy(ownSessionActive = preTapSessionActive)) {
            OrbCaptionBus.publishStatus("Abhi call ya recording chal rahi hai — baad me bolein.")
            lastCaptionVisibleElapsed = nowElapsed
            refreshCaptionOverlay()
            return
        }

        val preferLive = lastSettings.geminiLiveDuplexEnabled
        if (preferLive) {
            val vm = headlessViewModel()
            serviceScope.launch {
                val hasKey = vm.hasGeminiKeyForLive()
                if (stopping || ReetForegroundBus.isForeground.value) return@launch
                if (hasKey) {
                    voiceSessionPausedByUser = false
                    backgroundVoiceArmed = false
                    lastWakeActiveElapsedMs = SystemClock.elapsedRealtime()
                    ReetForegroundTurnBus.requestStop()
                    stopHeadlessListening()
                    headlessAwaitingReply = false
                    listenNotBeforeElapsed = 0L
                    consecutiveSpeechErrors = 0
                    VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = true)
                    val agentName = if (FloatingOverlayVisualPolicy.resolveAgentId(lastSettings) == AgentId.JARVIS) {
                        "Jarvis Live active…"
                    } else {
                        "Reet Live sun rahi hai…"
                    }
                    OrbCaptionBus.publishStatus(agentName)
                    lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                    refreshCaptionOverlay()
                    vm.startGeminiLive()
                } else {
                    startTapSpeechListening(SystemClock.elapsedRealtime())
                }
            }
            return
        }
        startTapSpeechListening(nowElapsed)
    }

    private fun startTapSpeechListening(nowElapsed: Long) {
        // One-shot explicit tap-to-talk: arm a single recognizer session (no auto-restart loop).
        backgroundVoiceArmed = true
        voiceSessionPausedByUser = false
        lastWakeActiveElapsedMs = nowElapsed
        ReetForegroundTurnBus.requestStop()
        stopHeadlessListening()
        headlessAwaitingReply = false
        runCatching { headlessVm?.stop() }
        listenNotBeforeElapsed = 0L
        consecutiveSpeechErrors = 0
        VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = true)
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
            backgroundVoiceArmed = false
            // Recognizer unavailable / gate blocked: fall back to opening Reetu's voice HUD.
            openMain(openVoice = true)
        }
    }

    private fun ensureForegroundNotification(state: OrbState, fromBoot: Boolean = false): Boolean {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reetu Voice Orb",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps the floating Reetu voice orb available over other apps"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }
        manager.createNotificationChannel(channel)

        if (!foregroundStarted) {
            val notification = buildNotification(state)
            foregroundStarted = startForegroundCompat(notification, fromBoot = fromBoot)
        }
        return foregroundStarted
    }

    private fun startForegroundCompat(notification: Notification, fromBoot: Boolean = false): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var started = false
            var withMic = false
            val allowMic = !fromBoot && FloatingOverlayVisualPolicy.canUseBackgroundMicFgs(
                hasMicPermission = hasMicPermission(),
                isForeground = ReetForegroundBus.isForeground.value,
                canDrawOverlays = Settings.canDrawOverlays(this),
            )
            if (allowMic) {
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
            if (started) {
                micForegroundTypeEnabled = withMic
            } else {
                GuardianLog.error(
                    component = GuardianComponent.BACKGROUND,
                    message = "Foreground service start failed (Android 14+)",
                    detail = "Both microphone and special-use foreground types were rejected.",
                )
            }
            return started
        }
        val started = runCatching { startForeground(NOTIFICATION_ID, notification) }
            .onFailure {
                GuardianLog.error(
                    component = GuardianComponent.BACKGROUND,
                    message = "Foreground service start failed",
                    throwable = it,
                )
            }
            .isSuccess
        if (started) micForegroundTypeEnabled = true
        return started
    }

    /**
     * If the service first started without microphone permission (so only the special-use
     * type was granted), upgrade the foreground service type while the app is visible or
     * while holding an active overlay so Android 14+ permits background microphone access.
     */
    private fun maybeUpgradeForegroundMic() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val allowMic = FloatingOverlayVisualPolicy.canUseBackgroundMicFgs(
            hasMicPermission = hasMicPermission(),
            isForeground = ReetForegroundBus.isForeground.value,
            canDrawOverlays = Settings.canDrawOverlays(this),
        )
        if (!foregroundStarted || micForegroundTypeEnabled || !allowMic) return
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
        val togglePauseIntent = PendingIntent.getForegroundService(
            this,
            508,
            Intent(this, ReetFloatingPetService::class.java).setAction(ACTION_TOGGLE_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val autoPaused = com.reet.reetu2.agent.AutomationControlBus.isPaused()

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
                OrbState.ANALYZING_SCREEN -> "Reetu · Screen Vision"
                OrbState.ACTING -> "Reetu · Acting"
                OrbState.SPEAKING -> "Reetu · Speaking"
                OrbState.SUCCESS -> "Reetu · Done"
                OrbState.ERROR -> "Reetu · Attention"
            }
        }
        val contentText = checkinText ?: when (state) {
            OrbState.IDLE -> "Tap Reet to talk. Long-press for Settings."
            OrbState.LISTENING -> "Listening… bolkar command dein."
            OrbState.THINKING -> "Soch rahi hoon…"
            OrbState.ANALYZING_SCREEN -> "Screen dekh kar samajh rahi hoon…"
            OrbState.ACTING -> "Phone par action chal raha hai…"
            OrbState.SPEAKING -> "Reply sun rahi hoon…"
            OrbState.SUCCESS -> "Kaam ho gaya."
            OrbState.ERROR -> "Kuch dikkat aayi — tap karke dekhein."
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reet)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, "Talk", talkIntent)
            .addAction(0, if (autoPaused) "Resume" else "Pause", togglePauseIntent)
            .addAction(0, "Stop", stopActiveIntent)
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
                val prev = lastSettings
                lastSettings = next
                settingsLoaded = true
                if (!next.floatingPetEnabled) {
                    // hideAndStop triggered by the settings flow must not persist the
                    // setting again or it would supersede its own in-flight stop job.
                    if (!stopping) hideAndStop(persistDisabled = false)
                    return@collect
                }
                if (!next.backgroundListeningEnabled) {
                    backgroundVoiceArmed = false
                    stopHeadlessListening()
                    runCatching { headlessVm?.stopGeminiLive() }
                } else {
                    if (!prev.backgroundListeningEnabled) {
                        voiceSessionPausedByUser = false
                    }
                    if (hasMicPermission() && !voiceSessionPausedByUser) {
                        if (!ReetForegroundBus.isForeground.value && SilentSpeechTranscriber.hasCloudSttCredentials(this@ReetFloatingPetService)) {
                            backgroundVoiceArmed = true
                        }
                    }
                }
                maybeUpgradeForegroundMic()
                syncCharacterVisualAndSize()
                applyOverlayTheme(next.cutePinkThemeEnabled)
                if (!next.autoHideOnEdge && isEdgePeeking) {
                    setEdgePeeking(peeking = false, animate = true)
                } else if (isEdgePeeking && next.edgeHidePercent != prev.edgeHidePercent) {
                    setEdgePeeking(peeking = true, animate = true)
                }
                if (next.thoughtBubbleSize != prev.thoughtBubbleSize) {
                    applyThoughtBubbleStyle()
                }
                if (next.bubbleCycleSeconds != prev.bubbleCycleSeconds ||
                    next.thoughtBubbleEnabled != prev.thoughtBubbleEnabled ||
                    next.companionVisualMode != prev.companionVisualMode ||
                    next.hudDashboardMode != prev.hudDashboardMode ||
                    next.jarvisModeEnabled != prev.jarvisModeEnabled ||
                    next.activeAgent != prev.activeAgent ||
                    next.petNameForUser != prev.petNameForUser ||
                    next.girlfriendPersonality != prev.girlfriendPersonality ||
                    next.reetuStyle != prev.reetuStyle
                ) {
                    refreshThoughtBubbleOverlay(forceTextRefresh = true)
                }
                updateOrbAnimations()
                publishHeadlessOrbState()
                scheduleEdgePeekIfEligible()
            }
        }

        serviceScope.launch {
            vm.geminiLiveState.collect { live ->
                val wasActive = previousLiveActive
                val activeNow = live.phase != GeminiLivePhase.DISCONNECTED &&
                    live.phase != GeminiLivePhase.ERROR
                previousLiveActive = activeNow
                headlessLiveState = live
                if (activeNow) {
                    if (headlessListening || headlessTranscribing || headlessStartPending) {
                        stopHeadlessListening()
                    }
                    unpeekIfNeeded()
                    val sessionState = when (live.phase) {
                        GeminiLivePhase.SPEAKING -> VoiceSessionState.SPEAKING
                        GeminiLivePhase.THINKING, GeminiLivePhase.CONNECTING -> VoiceSessionState.UNDERSTANDING
                        else -> VoiceSessionState.LISTENING
                    }
                    VoiceSessionBus.publish(sessionState, sessionActive = true)
                } else if (wasActive) {
                    if (hasMicPermission() && lastSettings.backgroundListeningEnabled) {
                        voiceSessionPausedByUser = false
                        lastWakeActiveElapsedMs = SystemClock.elapsedRealtime()
                        listenNotBeforeElapsed = SystemClock.elapsedRealtime() + 450L
                    }
                    VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                    scheduleEdgePeekIfEligible()
                }
                publishHeadlessOrbState(force = true)
                updateOrbAnimations()
                refreshCaptionOverlay()
            }
        }

        serviceScope.launch {
            vm.state.collect { state ->
                val wasSpeaking = previousHeadlessSpeaking
                val wasSpeechPending = previousHeadlessSpeechPending
                val wasBusy = previousHeadlessBusy
                previousHeadlessSpeaking = state.speaking
                previousHeadlessSpeechPending = state.speechPending
                val busyNow = state.isStreaming || state.requestInFlight || state.speaking || state.speechPending
                previousHeadlessBusy = busyNow
                headlessState = state
                if (state.isStreaming || state.requestInFlight || state.pendingConfirmation != null) {
                    headlessAwaitingReply = false
                }
                val speakingNow = state.speaking || state.speechPending
                if (speakingNow || busyNow) {
                    unpeekIfNeeded()
                }
                if (speakingNow && !(wasSpeaking || wasSpeechPending)) {
                    stopHeadlessListening()
                    VoiceSessionBus.publish(VoiceSessionState.SPEAKING)
                }
                if (speakingNow && ReetForegroundBus.isForeground.value) {
                    // The Compose HUD owns spoken output while Reetu is on screen.
                    runCatching { vm.stopSpeaking() }
                }
                if (state.isStreaming && !speakingNow) {
                    VoiceSessionBus.publish(
                        if (state.currentActionSteps.isNotEmpty()) VoiceSessionState.EXECUTING
                        else VoiceSessionState.UNDERSTANDING,
                    )
                }
                if ((!state.speaking && wasSpeaking) || (wasBusy && !busyNow)) {
                    if (!voiceSessionPausedByUser) {
                        lastWakeActiveElapsedMs = SystemClock.elapsedRealtime()
                    }
                    val delayMs = if (!state.speaking && wasSpeaking) SPEECH_END_GRACE_MS else 40L
                    listenNotBeforeElapsed = if (!state.speaking && wasSpeaking) {
                        SystemClock.elapsedRealtime() + SPEECH_END_GRACE_MS
                    } else {
                        0L
                    }
                    if (backgroundVoiceArmed &&
                        !voiceSessionPausedByUser &&
                        lastSettings.backgroundListeningEnabled &&
                        !ReetForegroundBus.isForeground.value &&
                        !stopping &&
                        SilentSpeechTranscriber.hasCloudSttCredentials(this@ReetFloatingPetService)
                    ) {
                        mainHandler.removeCallbacks(resumeListeningRunnable)
                        mainHandler.postDelayed(resumeListeningRunnable, delayMs)
                    }
                }
                publishHeadlessOrbState()
                refreshCaptionOverlay()
                refreshThoughtBubbleOverlay()
                if (!busyNow && !speakingNow) {
                    scheduleEdgePeekIfEligible()
                }
            }
        }

        serviceScope.launch {
            ReetForegroundBus.isForeground.collect { foreground ->
                if (foreground) {
                    openFallbackToken++
                    backgroundVoiceArmed = false
                    stopHeadlessListening()
                    headlessAwaitingReply = false
                    runCatching {
                        headlessVm?.let { vm ->
                            vm.orbCaptionPublishingEnabled = false
                            vm.ttsPlaybackAllowed = false
                            vm.stopGeminiLive()
                            // Cancel any in-flight headless stream + TTS so it cannot
                            // speak or overwrite captions over the foreground app.
                            vm.stop()
                        }
                    }
                    OrbCaptionBus.clear()
                    setMenuExpanded(false)
                    rootLayout?.visibility = View.GONE
                    thoughtBubbleRoot?.visibility = View.GONE
                    thoughtBubbleVisible = false
                    runCatching {
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.cancel(FALLBACK_OPEN_NOTIFICATION_ID)
                    }
                    maybeUpgradeForegroundMic()
                    // The HUD publishes its own orb state while MainActivity is started.
                    lastOrbPublished = null
                } else {
                    if (!stopping && lastSettings.floatingPetEnabled && Settings.canDrawOverlays(this@ReetFloatingPetService)) {
                        rootLayout?.let { container ->
                            container.visibility = View.VISIBLE
                            container.alpha = lastSettings.characterOpacity.coerceIn(0.30f, 1.0f)
                        }
                        if (isEdgePeeking) {
                            setEdgePeeking(peeking = false, animate = false)
                        }
                        syncCharacterVisualAndSize()
                        applyOverlayTheme(lastSettings.cutePinkThemeEnabled)
                    }
                    runCatching {
                        headlessVm?.let { vm ->
                            vm.orbCaptionPublishingEnabled = true
                            vm.ttsPlaybackAllowed = true
                        }
                    }
                    val nowBg = SystemClock.elapsedRealtime()
                    if (lastSettings.backgroundListeningEnabled && hasMicPermission()) {
                        voiceSessionPausedByUser = false
                        if (SilentSpeechTranscriber.hasCloudSttCredentials(this@ReetFloatingPetService)) {
                            backgroundVoiceArmed = true
                        }
                    }
                    if (ReetForegroundTurnBus.isWakeGraceActive(nowBg, WAKE_GRACE_WINDOW_MS)) {
                        lastWakeActiveElapsedMs = maxOf(lastWakeActiveElapsedMs, ReetForegroundTurnBus.lastWakeGraceElapsedMs)
                    }
                    maybeUpgradeForegroundMic()
                    lastOrbPublished = null
                    listenNotBeforeElapsed = maxOf(
                        listenNotBeforeElapsed,
                        nowBg + BACKGROUND_START_GRACE_MS,
                    )
                    publishHeadlessOrbState(force = true)
                    refreshThoughtBubbleOverlay(forceTextRefresh = true)
                    scheduleEdgePeekIfEligible()
                    maybeEvaluateBackgroundListening(nowBg)
                }
                updateOrbAnimations()
                refreshCaptionOverlay()
            }
        }

        serviceScope.launch {
            ReetForegroundBus.hudVisible.collect { refreshCaptionOverlay() }
        }

        var prevFgTurnBusy = ReetForegroundTurnBus.state.value.busy
        serviceScope.launch {
            ReetForegroundTurnBus.state.collect { fgTurn ->
                val wasBusy = prevFgTurnBusy
                prevFgTurnBusy = fgTurn.busy
                publishHeadlessOrbState()
                refreshCaptionOverlay()
                updateOrbAnimations()
                if (wasBusy && !fgTurn.busy && backgroundVoiceArmed &&
                    !ReetForegroundBus.isForeground.value &&
                    lastSettings.backgroundListeningEnabled && !voiceSessionPausedByUser && !stopping
                ) {
                    val nowBg = SystemClock.elapsedRealtime()
                    lastWakeActiveElapsedMs = maxOf(lastWakeActiveElapsedMs, nowBg)
                    ReetForegroundTurnBus.touchWakeGrace(nowBg)
                    listenNotBeforeElapsed = nowBg + SPEECH_END_GRACE_MS
                    maybeEvaluateBackgroundListening(nowBg)
                }
            }
        }

        serviceScope.launch {
            ScreenVisionBus.state.collect { vision ->
                val active = vision.status == ScreenVisionStatus.CAPTURING
                orbView?.setScreenVisionActive(active)
                stickerView?.setScreenVisionActive(active)
                refreshVisionControls(vision)
                publishHeadlessOrbState()
                refreshCaptionOverlay()
                refreshThoughtBubbleOverlay()
            }
        }

        serviceScope.launch {
            OrbCaptionBus.state.collect { cap ->
                if (cap.seq != lastCaptionSeqSeen) {
                    lastCaptionSeqSeen = cap.seq
                    lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                    if (!cap.isEmpty && (
                            (cap.utterance.isNotBlank() && cap.utterance != lastUtteranceSeen) ||
                                (cap.utterance.isNotBlank() && !cap.utteranceFinal)
                            )
                    ) {
                        captionMinimized = false
                    }
                    if (cap.utterance.isNotBlank()) {
                        lastUtteranceSeen = cap.utterance
                    }
                    recordCaptionToSessionHistory(cap)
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
                        awaitingReply = headlessAwaitingReply ||
                            headlessState.requestInFlight ||
                            ReetForegroundTurnBus.state.value.busy,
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
                refreshThoughtBubbleOverlay()
                evaluateEdgePeekOnTick()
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
        when (headlessLiveState.phase) {
            GeminiLivePhase.CONNECTING, GeminiLivePhase.THINKING -> return OrbState.THINKING
            GeminiLivePhase.LISTENING -> return OrbState.LISTENING
            GeminiLivePhase.SPEAKING -> return OrbState.SPEAKING
            GeminiLivePhase.ERROR -> if (!(headlessState.isStreaming || headlessState.requestInFlight)) return OrbState.ERROR
            GeminiLivePhase.DISCONNECTED -> Unit
        }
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
        val fgTurn = ReetForegroundTurnBus.state.value
        return reduceOrbState(
            listening = headlessListening && !headlessTranscribing,
            speaking = headlessState.speaking || fgTurn.speaking,
            isStreaming = headlessState.isStreaming || headlessAwaitingReply || fgTurn.thinking,
            localActing = false,
            streamingPreview = preview,
            transcribing = headlessTranscribing,
            hasLiveSteps = headlessState.isStreaming && headlessState.currentActionSteps.isNotEmpty(),
            currentStepLabel = liveStepLabel,
            speechPending = headlessState.speechPending,
            requestInFlight = headlessState.requestInFlight,
            analyzingScreen = headlessState.analyzingScreen ||
                ScreenVisionBus.state.value.status == ScreenVisionStatus.PROTECTED_SCREEN,
            recentOutcomeSuccess = headlessState.recentOutcomeSuccess,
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

    private fun inWakeGraceWindow(nowElapsed: Long): Boolean =
        (lastWakeActiveElapsedMs > 0L && (nowElapsed - lastWakeActiveElapsedMs) < WAKE_GRACE_WINDOW_MS) ||
            ReetForegroundTurnBus.isWakeGraceActive(nowElapsed, WAKE_GRACE_WINDOW_MS)

    private fun ensureHeadlessSpeech(): SpeechInput = headlessSpeech ?: SpeechInput(this).apply {
        silentActivation = true
    }.also { speech ->
        speech.onPartial = { partial ->
            if (backgroundLoopsStarted) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val shouldPublishPartial = !lastSettings.wakeWordEnabled ||
                    inWakeGraceWindow(nowElapsed) ||
                    WakeWordMatcher.extractCommandAfterWakeWord(
                        partial,
                        lastSettings.customWakeWord,
                    ).matched
                if (shouldPublishPartial) {
                    OrbCaptionBus.publishUtterance(partial, final = false)
                }
            }
        }
        speech.onListeningChanged = { active ->
            headlessListening = active
            if (active) {
                headlessTranscribing = false
                headlessStartPending = false
                cancelStartWatchdog()
                unpeekIfNeeded()
                VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = !voiceSessionPausedByUser)
            } else {
                scheduleEdgePeekIfEligible()
            }
            // On end-of-speech SpeechInput emits onTranscribing(true) *before*
            // onListeningChanged(false), so never clear transcribing here.
            publishHeadlessOrbState()
            refreshCaptionOverlay()
            refreshThoughtBubbleOverlay(forceTextRefresh = true)
        }
        speech.onTranscribing = { active ->
            headlessTranscribing = active
            if (active) {
                headlessListening = false
                headlessStartPending = false
                cancelStartWatchdog()
                unpeekIfNeeded()
                VoiceSessionBus.publish(VoiceSessionState.COMMAND_DETECTED)
            }
            publishHeadlessOrbState()
        }
        speech.onRmsChanged = { /* OrbAudioBus is updated inside SpeechInput */ }
        speech.onFinal = { finalText ->
            headlessListening = false
            headlessTranscribing = false
            headlessStartPending = false
            backgroundVoiceArmed = false
            cancelStartWatchdog()
            VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
            val nowElapsed = SystemClock.elapsedRealtime()
            val wakeResult = WakeWordMatcher.processTranscript(
                transcript = finalText,
                wakeWordEnabled = lastSettings.wakeWordEnabled,
                customWakeWord = lastSettings.customWakeWord,
                inActiveGraceWindow = inWakeGraceWindow(nowElapsed),
            )
            when {
                !wakeResult.matched -> {
                    OrbCaptionBus.finalizeUtterance()
                    consecutiveSpeechErrors = 0
                    listenNotBeforeElapsed = 0L
                    val canSilentContinue = !voiceSessionPausedByUser &&
                        lastSettings.backgroundListeningEnabled &&
                        !ReetForegroundBus.isForeground.value &&
                        !stopping &&
                        SilentSpeechTranscriber.hasCloudSttCredentials(this@ReetFloatingPetService)
                    backgroundVoiceArmed = canSilentContinue
                    publishHeadlessOrbState()
                    if (canSilentContinue) {
                        VoiceSessionBus.publish(VoiceSessionState.LISTENING_AGAIN, sessionActive = true)
                        mainHandler.removeCallbacks(resumeListeningRunnable)
                        mainHandler.postDelayed(resumeListeningRunnable, 40L)
                    } else {
                        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                    }
                    scheduleEdgePeekIfEligible()
                }
                wakeResult.strippedCommand.isBlank() -> {
                    val woken = wakeResult.detectedAgent
                    lastWakeActiveElapsedMs = nowElapsed
                    consecutiveSpeechErrors = 0
                    listenNotBeforeElapsed = 0L
                    serviceScope.launch {
                        val vm = headlessViewModel()
                        woken?.let { runCatching { vm.switchAgentFromWakeWord(it) } }
                        val activeNow = woken ?: FloatingOverlayVisualPolicy.resolveAgentId(lastSettings)
                        if (lastSettings.geminiLiveDuplexEnabled && vm.hasGeminiKeyForLive()) {
                            backgroundVoiceArmed = false
                            stopHeadlessListening()
                            VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = true)
                            val liveMsg = if (activeNow == AgentId.JARVIS) "Jarvis Live active…" else "Reet Live sun rahi hai…"
                            OrbCaptionBus.publishStatus(liveMsg)
                            lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                            refreshCaptionOverlay()
                            publishHeadlessOrbState()
                            vm.startGeminiLive()
                            return@launch
                        }
                        val petName = lastSettings.petNameForUser.trim().ifBlank { "Babyyy" }
                        val prompt = if (activeNow == AgentId.JARVIS) {
                            "Yes, Jarvis listening."
                        } else {
                            "Haan $petName, bolo!"
                        }
                        stickerView?.setPoseOverride(ReetPose.LISTENING, durationMs = 2_000L)
                        bubbleTemporaryOverrideText = prompt
                        bubbleTemporaryOverrideUntilMs = SystemClock.elapsedRealtime() + 3_200L
                        OrbCaptionBus.publishStatus(prompt)
                        lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                        refreshCaptionOverlay()
                        refreshThoughtBubbleOverlay(forceTextRefresh = true)
                        val canSilentContinue = !voiceSessionPausedByUser &&
                            lastSettings.backgroundListeningEnabled &&
                            !ReetForegroundBus.isForeground.value &&
                            !stopping &&
                            SilentSpeechTranscriber.hasCloudSttCredentials(this@ReetFloatingPetService)
                        backgroundVoiceArmed = canSilentContinue
                        publishHeadlessOrbState()
                        if (canSilentContinue) {
                            VoiceSessionBus.publish(VoiceSessionState.LISTENING_AGAIN, sessionActive = true)
                            mainHandler.removeCallbacks(resumeListeningRunnable)
                            mainHandler.postDelayed(resumeListeningRunnable, 40L)
                        } else {
                            VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                        }
                    }
                }
                else -> {
                    lastWakeActiveElapsedMs = nowElapsed
                    val cmd = wakeResult.strippedCommand
                    if (lastSettings.geminiLiveDuplexEnabled &&
                        !com.reet.reetu2.voice.VoiceInterruptPolicy.isExplicitStopCommand(cmd)
                    ) {
                        serviceScope.launch {
                            val vm = headlessViewModel()
                            if (vm.hasGeminiKeyForLive()) {
                                wakeResult.detectedAgent?.let { runCatching { vm.switchAgentFromWakeWord(it) } }
                                backgroundVoiceArmed = false
                                stopHeadlessListening()
                                OrbCaptionBus.publishUtterance(cmd, final = true)
                                OrbCaptionBus.beginTurn(cmd)
                                VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = true)
                                vm.startGeminiLive(initialPrompt = cmd)
                            } else {
                                backgroundVoiceArmed = !voiceSessionPausedByUser &&
                                    lastSettings.backgroundListeningEnabled &&
                                    SilentSpeechTranscriber.hasCloudSttCredentials(this@ReetFloatingPetService)
                                dispatchHeadlessCommand(cmd, wokenAgent = wakeResult.detectedAgent)
                            }
                        }
                    } else {
                        backgroundVoiceArmed = !voiceSessionPausedByUser &&
                            lastSettings.backgroundListeningEnabled &&
                            SilentSpeechTranscriber.hasCloudSttCredentials(this@ReetFloatingPetService)
                        dispatchHeadlessCommand(cmd, wokenAgent = wakeResult.detectedAgent)
                    }
                }
            }
        }
        speech.onErrorCode = { code, message ->
            headlessListening = false
            headlessTranscribing = false
            headlessStartPending = false
            mainHandler.removeCallbacks(resumeListeningRunnable)
            cancelStartWatchdog()
            OrbCaptionBus.finalizeUtterance()
            val silentCapable = SilentSpeechTranscriber.hasCloudSttCredentials(this@ReetFloatingPetService)
            when {
                ContinuousListeningPolicy.isFatalStopError(code) &&
                    !(code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS && hasMicPermission()) -> {
                    backgroundVoiceArmed = false
                    voiceSessionPausedByUser = true
                    listenNotBeforeElapsed = Long.MAX_VALUE / 2
                    VoiceSessionBus.publish(VoiceSessionState.PAUSED, sessionActive = false)
                    val shownMsg = if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        ContinuousListeningPolicy.PERMISSION_REQUIRED_MESSAGE
                    } else {
                        message
                    }
                    OrbCaptionBus.publishStatus(shownMsg)
                    lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                    refreshCaptionOverlay()
                }
                code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    maybeUpgradeForegroundMic()
                    if (silentCapable && !voiceSessionPausedByUser && lastSettings.backgroundListeningEnabled) {
                        consecutiveSpeechErrors = (consecutiveSpeechErrors + 1).coerceAtMost(5)
                        val delayMs = 900L * consecutiveSpeechErrors
                        listenNotBeforeElapsed = SystemClock.elapsedRealtime() + delayMs
                        mainHandler.postDelayed(resumeListeningRunnable, delayMs)
                    } else {
                        backgroundVoiceArmed = false
                        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                        OrbCaptionBus.publishStatus(message)
                        lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                        refreshCaptionOverlay()
                    }
                }
                ContinuousListeningPolicy.isFastRestartError(code) -> {
                    consecutiveSpeechErrors = 0
                    if (silentCapable && !voiceSessionPausedByUser &&
                        lastSettings.backgroundListeningEnabled &&
                        !ReetForegroundBus.isForeground.value &&
                        !stopping
                    ) {
                        backgroundVoiceArmed = true
                        listenNotBeforeElapsed = 0L
                        VoiceSessionBus.publish(VoiceSessionState.LISTENING_AGAIN, sessionActive = true)
                        mainHandler.postDelayed(resumeListeningRunnable, 40L)
                    } else {
                        backgroundVoiceArmed = false
                        listenNotBeforeElapsed = 0L
                        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                        OrbCaptionBus.publishStatus("Tap karke phir bolein.")
                        lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                        refreshCaptionOverlay()
                    }
                }
                else -> {
                    if (silentCapable && !voiceSessionPausedByUser &&
                        lastSettings.backgroundListeningEnabled &&
                        !ReetForegroundBus.isForeground.value &&
                        !stopping
                    ) {
                        backgroundVoiceArmed = true
                        consecutiveSpeechErrors = (consecutiveSpeechErrors + 1).coerceAtMost(5)
                        val delayMs = speechBackoffMs(consecutiveSpeechErrors)
                        listenNotBeforeElapsed = SystemClock.elapsedRealtime() + delayMs
                        mainHandler.postDelayed(resumeListeningRunnable, delayMs)
                    } else {
                        backgroundVoiceArmed = false
                        consecutiveSpeechErrors = 0
                        listenNotBeforeElapsed = 0L
                        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                        OrbCaptionBus.publishStatus(message)
                        lastCaptionVisibleElapsed = SystemClock.elapsedRealtime()
                        refreshCaptionOverlay()
                    }
                }
            }
            publishHeadlessOrbState()
        }
    }

    private fun dispatchHeadlessCommand(rawText: String, wokenAgent: AgentId? = null) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        listenNotBeforeElapsed = 0L
        consecutiveSpeechErrors = 0
        // Mid-task follow-up: keep the current task/caption intact and let the view model queue it.
        val midTaskBusy = headlessState.isStreaming ||
            headlessState.requestInFlight ||
            ReetForegroundTurnBus.state.value.busy
        if (!midTaskBusy) {
            OrbCaptionBus.publishUtterance(clean, final = true)
            OrbCaptionBus.beginTurn(clean)
            headlessAwaitingReply = true
            headlessAwaitingReplySinceElapsed = SystemClock.elapsedRealtime()
            VoiceSessionBus.publish(VoiceSessionState.UNDERSTANDING, sessionActive = !voiceSessionPausedByUser)
        }
        publishHeadlessOrbState(force = true)
        runCatching { headlessViewModel().sendVoiceCommand(clean, interrupt = true, wokenAgent = wokenAgent) }
            .onFailure { error ->
                if (!midTaskBusy) {
                    headlessAwaitingReply = false
                    OrbCaptionBus.publishStatus(error.message ?: "Command nahi bhej paya.")
                }
                publishHeadlessOrbState(force = true)
            }
    }

    private fun stopHeadlessListening() {
        mainHandler.removeCallbacks(resumeListeningRunnable)
        cancelStartWatchdog()
        headlessStartPending = false
        headlessListening = false
        headlessTranscribing = false
        headlessSpeech?.stop()
        OrbCaptionBus.finalizeUtterance()
        if (!ReetForegroundBus.isForeground.value) publishHeadlessOrbState()
    }

    private fun scheduleStartWatchdog() {
        cancelStartWatchdog()
        val token = ++watchdogToken
        val runnable = Runnable {
            if (token != watchdogToken) return@Runnable
            if (headlessStartPending && !headlessListening && !headlessTranscribing) {
                headlessStartPending = false
                backgroundVoiceArmed = false
                headlessSpeech?.stop()
                consecutiveSpeechErrors = 0
                listenNotBeforeElapsed = 0L
                VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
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
        else -> 9_000L
    }

    private fun maybeEvaluateBackgroundListening(
        nowElapsed: Long,
        ignoreCooldown: Boolean = false,
        interrupting: Boolean = false,
    ) {
        val activeOrPending = headlessListening || headlessTranscribing || headlessStartPending
        if (isHeadlessGeminiLiveActive()) {
            if (activeOrPending) stopHeadlessListening()
            return
        }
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
            backgroundListeningEnabled = settings.backgroundListeningEnabled &&
                !voiceSessionPausedByUser &&
                backgroundVoiceArmed,
            speaking = headlessState.speaking,
            speechPending = headlessState.speechPending,
            streaming = headlessState.isStreaming,
            requestInFlight = headlessState.requestInFlight,
            awaitingReply = headlessAwaitingReply,
            activeOrPending = activeOrPending,
            nowElapsed = nowElapsed,
            notBeforeElapsed = listenNotBeforeElapsed,
            audioBusy = isAudioBusy(activeOrPending || interrupting),
            otherBusy = ReetForegroundTurnBus.state.value.busy,
            ignoreCooldown = ignoreCooldown,
            interrupting = interrupting,
            // Keep the background mic available while phone actions/streaming run so the user
            // can speak the next step mid-task; TTS/speechPending still pauses listening.
            allowMidTaskListening = true,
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
            headlessState.pendingConfirmation != null ||
            ReetForegroundTurnBus.state.value.busy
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

    // -- interactive floating live text & conversation overlay -------------

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCaptionOverlay(wm: WindowManager) {
        if (captionRoot != null) return
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()
        val maxPanelWidth = min(
            (currentScreenBounds(wm).width() - dp(104f)).coerceAtLeast(dp(208f)),
            dp(336f),
        )

        val shape = RoundedCornerShapeDrawable(
            radiusPx = dp(18f).toFloat(),
            fillColor = Color.argb(236, 10, 10, 10),
            strokeWidthPx = dp(1f),
            strokeColor = Color.argb(105, 255, 200, 61),
        )
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape
            setPadding(dp(14f), dp(10f), dp(14f), dp(12f))
            visibility = View.GONE
        }

        fun makeActionChip(
            label: String,
            textColor: Int,
            fillColor: Int,
            onClick: () -> Unit,
        ): TextView = TextView(this).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            background = GradientDrawable().apply {
                setColor(fillColor)
                cornerRadius = dp(10f).toFloat()
                setStroke(dp(1f), Color.argb(56, 255, 255, 255))
            }
            setPadding(dp(9f), dp(5f), dp(9f), dp(5f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(6f)
            }
            setOnClickListener { onClick() }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val titleView = TextView(this).apply {
            text = "Reet Ai"
            setTextColor(Color.parseColor("#FFFFC83D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(2f), dp(4f), dp(8f), dp(4f))
        }
        val attachBtn = makeActionChip(
            label = if (detachedCaptionMode) "Free" else "Follow",
            textColor = if (detachedCaptionMode) Color.parseColor("#FFA8A8A8") else Color.parseColor("#FFFFC83D"),
            fillColor = Color.parseColor("#FF181818"),
        ) {
            detachedCaptionMode = !detachedCaptionMode
            captionAttachBtn?.apply {
                text = if (detachedCaptionMode) "Free" else "Follow"
                setTextColor(
                    if (detachedCaptionMode) Color.parseColor("#FFA8A8A8") else Color.parseColor("#FFFFC83D"),
                )
            }
            if (!detachedCaptionMode) {
                windowManager?.let { positionCaptionAttachedToOrb(it) }
            }
        }
        val visionBadge = makeActionChip(
            label = "Vision OFF",
            textColor = Color.parseColor("#FFA8A8A8"),
            fillColor = Color.parseColor("#FF181818"),
        ) {
            when (ScreenVisionBus.state.value.status) {
                ScreenVisionStatus.CAPTURING -> ScreenVisionBus.requestPause(this)
                ScreenVisionStatus.PAUSED -> ScreenVisionBus.requestResume(this)
                ScreenVisionStatus.STOPPED, ScreenVisionStatus.ERROR -> ScreenVisionBus.requestStart(this)
                else -> Unit
            }
        }
        val stopVisionBtn = makeActionChip(
            label = "Stop Share",
            textColor = Color.parseColor("#FFFF6B6B"),
            fillColor = Color.parseColor("#FF251313"),
        ) {
            ScreenVisionBus.requestStop(this)
        }.apply { visibility = View.GONE }
        val stopAgentBtn = makeActionChip(
            label = "Stop",
            textColor = Color.parseColor("#FFFF8E8E"),
            fillColor = Color.parseColor("#FF241414"),
        ) {
            stopActiveTurn()
        }
        val openBtn = makeActionChip(
            label = "Open",
            textColor = Color.parseColor("#FFFFFFFF"),
            fillColor = Color.parseColor("#FF181818"),
        ) {
            openMain(openVoice = false)
        }
        val hideBtn = makeActionChip(
            label = "Hide",
            textColor = Color.parseColor("#FFFF5A52"),
            fillColor = Color.parseColor("#FF241414"),
        ) {
            hideAndStop()
        }
        val expandBtn = makeActionChip(
            label = "Expand",
            textColor = Color.parseColor("#FFEBEBEB"),
            fillColor = Color.parseColor("#FF191919"),
        ) {
            captionExpanded = !captionExpanded
            bindCaptionViews(OrbCaptionBus.state.value)
            refreshCaptionOverlay()
        }
        val minBtn = makeActionChip(
            label = "–",
            textColor = Color.parseColor("#FFC8C8C8"),
            fillColor = Color.parseColor("#FF161616"),
        ) {
            captionMinimized = true
            captionExpanded = false
            refreshCaptionOverlay()
        }
        val closeBtn = makeActionChip(
            label = "×",
            textColor = Color.parseColor("#FFFFFFFF"),
            fillColor = Color.parseColor("#FF212121"),
        ) {
            captionExpanded = false
            captionMinimized = false
            OrbCaptionBus.clear()
            refreshCaptionOverlay()
        }

        val headerActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        headerActions.addView(attachBtn)
        headerActions.addView(visionBadge)
        headerActions.addView(stopVisionBtn)
        headerActions.addView(stopAgentBtn)
        headerActions.addView(openBtn)
        headerActions.addView(hideBtn)
        headerActions.addView(expandBtn)
        headerActions.addView(minBtn)
        headerActions.addView(closeBtn)
        val actionsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        actionsScroll.addView(headerActions)
        header.addView(titleView)
        header.addView(actionsScroll)
        root.addView(header)

        // Dragging the "Reet Ai" title grip moves the orb+panel pair (when Follow mode is active)
        // or moves the panel independently (when Free mode is selected).
        var capDownRawX = 0f
        var capDownRawY = 0f
        var capStartX = 0
        var capStartY = 0
        var capMoved = false
        val capSlop = ViewConfiguration.get(this).scaledTouchSlop
        titleView.setOnTouchListener { _, event ->
            val clp = captionLayoutParams ?: return@setOnTouchListener false
            val bounds = currentScreenBounds(wm)
            val sizePx = characterSizePx()
            val (minY, maxY) = safeYBounds(bounds.height(), sizePx)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    capDownRawX = event.rawX
                    capDownRawY = event.rawY
                    if (!detachedCaptionMode) {
                        val olp = layoutParams ?: return@setOnTouchListener false
                        capStartX = olp.x
                        capStartY = olp.y
                    } else {
                        capStartX = clp.x
                        capStartY = clp.y
                    }
                    capMoved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - capDownRawX
                    val dy = event.rawY - capDownRawY
                    if (!capMoved && (abs(dx) > capSlop || abs(dy) > capSlop)) {
                        capMoved = true
                        if (!detachedCaptionMode && isEdgePeeking) {
                            setEdgePeeking(peeking = false, animate = false)
                            val olp = layoutParams
                            if (olp != null) capStartX = olp.x
                        }
                    }
                    if (capMoved) {
                        if (!detachedCaptionMode) {
                            val olp = layoutParams ?: return@setOnTouchListener false
                            val orbContainer = rootLayout ?: return@setOnTouchListener false
                            olp.x = (capStartX + dx).toInt().coerceIn(0, (bounds.width() - sizePx).coerceAtLeast(0))
                            olp.y = (capStartY + dy).toInt().coerceIn(minY, maxY)
                            runCatching { wm.updateViewLayout(orbContainer, olp) }
                            positionCaptionAttachedToOrb(wm)
                            positionThoughtBubble(wm)
                        } else {
                            val w = root.width.takeIf { it > 0 } ?: maxPanelWidth
                            val h = root.height.takeIf { it > 0 } ?: dp(140f)
                            clp.x = (capStartX + dx).toInt().coerceIn(dp(8f), (bounds.width() - w - dp(8f)).coerceAtLeast(dp(8f)))
                            clp.y = (capStartY + dy).toInt().coerceIn(maxOf(dp(28f), statusInsetPx), (bounds.height() - navInsetPx - imeInsetPx - h - dp(8f)).coerceAtLeast(dp(28f)))
                            runCatching { wm.updateViewLayout(root, clp) }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (capMoved && !detachedCaptionMode) {
                        val olp = layoutParams
                        val orbContainer = rootLayout
                        if (olp != null && orbContainer != null) {
                            if (lastSettings.snapToEdge) {
                                snapToNearestEdge(orbContainer, olp, bounds.width(), sizePx)
                            } else {
                                scheduleEdgePeekIfEligible()
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }

        val historyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(6f)
            }
        }

        fun captionText(color: Int, sizeSp: Float): TextView = TextView(this).apply {
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            maxWidth = maxPanelWidth - dp(28f)
            setLineSpacing(0f, 1.12f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(4f)
            }
        }
        val utteranceView = captionText(Color.parseColor("#FFFFC83D"), 13f)
        val replyView = captionText(Color.parseColor("#FFFFFFFF"), 15f)
        val statusView = captionText(Color.parseColor("#FFA8A8A8"), 11f)

        val bodyColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        bodyColumn.addView(historyContainer)
        bodyColumn.addView(utteranceView)
        bodyColumn.addView(replyView)
        bodyColumn.addView(statusView)

        val scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(4f)
            }
        }
        scrollView.addView(bodyColumn)
        root.addView(scrollView)

        val lp = WindowManager.LayoutParams(
            maxPanelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16f)
            y = dp(96f)
        }

        root.setOnApplyWindowInsetsListener { v, insets ->
            val bottomInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.ime() or WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            val topInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.statusBars()).top
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop
            }
            val navOnly = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                bottomInset
            }
            statusInsetPx = topInset
            navInsetPx = navOnly
            if (imeInsetPx != bottomInset) {
                imeInsetPx = bottomInset
                updateCaptionWindowOffset(wm)
            }
            clampCaptionScrollHeight(scrollView, wm, topInset, bottomInset)
            positionCaptionAttachedToOrb(wm)
            v.onApplyWindowInsets(insets)
        }

        val added = runCatching {
            wm.addView(root, lp)
            true
        }.getOrDefault(false)
        if (!added) return
        captionRoot = root
        captionScrollView = scrollView
        captionHistoryContainer = historyContainer
        lastCaptionHistoryRenderKey = null
        captionTitleView = titleView
        captionUtteranceView = utteranceView
        captionReplyView = replyView
        captionStatusView = statusView
        captionVisionBadge = visionBadge
        captionStopVisionBtn = stopVisionBtn
        captionStopAgentBtn = stopAgentBtn
        captionOpenBtn = openBtn
        captionHideBtn = hideBtn
        captionExpandBtn = expandBtn
        captionMinBtn = minBtn
        captionCloseBtn = closeBtn
        captionAttachBtn = attachBtn
        captionLayoutParams = lp
        captionVisible = false
        lastAppliedPinkTheme = null
        lastAppliedThemeKey = null
        applyOverlayTheme(lastSettings.cutePinkThemeEnabled)
        positionCaptionAttachedToOrb(wm)
        refreshVisionControls(ScreenVisionBus.state.value)
        bindCaptionViews(OrbCaptionBus.state.value)
        refreshCaptionOverlay()
    }

    private fun updateCaptionWindowOffset(wm: WindowManager) {
        positionCaptionAttachedToOrb(wm)
    }

    private fun positionCaptionAttachedToOrb(wm: WindowManager) {
        val capRoot = captionRoot ?: return
        val clp = captionLayoutParams ?: return
        val bounds = currentScreenBounds(wm)
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()
        val panelWidth = clp.width.takeIf { it > 0 } ?: capRoot.width.takeIf { it > 0 } ?: dp(280f)
        val screenH = bounds.height()
        val topSafe = maxOf(dp(28f), statusInsetPx + dp(8f))
        val bottomSafe = maxOf(dp(36f), imeInsetPx + dp(12f))

        capRoot.measure(
            View.MeasureSpec.makeMeasureSpec(panelWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((screenH - topSafe - bottomSafe).coerceAtLeast(dp(100f)), View.MeasureSpec.AT_MOST),
        )
        val measuredH = capRoot.measuredHeight.coerceAtLeast(dp(72f))

        if (detachedCaptionMode) {
            val maxX = (bounds.width() - panelWidth - dp(8f)).coerceAtLeast(dp(8f))
            val minY = topSafe
            val maxY = (screenH - bottomSafe - measuredH).coerceAtLeast(minY)
            val cx = clp.x.coerceIn(dp(8f), maxX)
            val cy = clp.y.coerceIn(minY, maxY)
            if (clp.x != cx || clp.y != cy) {
                clp.x = cx
                clp.y = cy
                runCatching { wm.updateViewLayout(capRoot, clp) }
            }
            return
        }

        val olp = layoutParams ?: return
        val sizePx = characterSizePx()
        val visibleOrbX = EdgePeekPolicy.attachedVisibleOrbX(
            rawOrbX = olp.x,
            screenWidthPx = bounds.width(),
            orbSizePx = sizePx,
        )
        val coords = OrbAttachedPanelLayoutPolicy.compute(
            orbX = visibleOrbX,
            orbY = olp.y,
            orbSizePx = sizePx,
            panelWidthPx = panelWidth,
            panelHeightPx = measuredH,
            screenWidthPx = bounds.width(),
            screenHeightPx = screenH,
            gapPx = dp(8f),
            marginPx = dp(8f),
            topSafePx = topSafe,
            bottomSafePx = bottomSafe,
        )
        if (clp.x != coords.x || clp.y != coords.y) {
            clp.x = coords.x
            clp.y = coords.y
            runCatching { wm.updateViewLayout(capRoot, clp) }
        }
    }

    private fun captionScrollHeightCap(
        wm: WindowManager?,
        topInset: Int,
        bottomInset: Int,
    ): Int {
        val density = resources.displayMetrics.density
        val preferred = ((if (captionExpanded) 280f else 150f) * density).toInt()
        if (wm == null) return preferred
        val bounds = currentScreenBounds(wm)
        val reserved = topInset + bottomInset + (176f * density).toInt()
        val available = (bounds.height() - reserved).coerceAtLeast((72f * density).toInt())
        return min(preferred, available)
    }

    private fun clampCaptionScrollHeight(
        sv: ScrollView,
        wm: WindowManager?,
        topInset: Int,
        bottomInset: Int,
    ) {
        val lp = sv.layoutParams ?: return
        val cap = captionScrollHeightCap(wm, topInset, bottomInset)
        val shouldClamp = if (lp.height == LinearLayout.LayoutParams.WRAP_CONTENT) {
            val childHeight = sv.getChildAt(0)?.height ?: 0
            childHeight > cap
        } else {
            lp.height > cap
        }
        if (shouldClamp) {
            lp.height = cap
            sv.layoutParams = lp
        }
    }

    private fun refreshVisionControls(vision: ScreenVisionState) {
        val palette = FloatingOverlayVisualPolicy.resolveOverlayPalette(lastSettings)
        val activeColor = Color.parseColor(palette.primaryHex)
        val pausedColor = Color.parseColor(palette.accentHex)
        val protectedColor = Color.parseColor(palette.dangerHex)
        val idleColor = Color.parseColor(palette.statusHex)
        captionVisionBadge?.apply {
            when (vision.status) {
                ScreenVisionStatus.CAPTURING -> {
                    text = "Vision LIVE"
                    setTextColor(activeColor)
                }
                ScreenVisionStatus.PAUSED -> {
                    text = "Vision PAUSED"
                    setTextColor(pausedColor)
                }
                ScreenVisionStatus.PROTECTED_SCREEN -> {
                    text = "Protected"
                    setTextColor(protectedColor)
                }
                ScreenVisionStatus.REQUESTING_PERMISSION -> {
                    text = "Allowing…"
                    setTextColor(idleColor)
                }
                else -> {
                    text = "See Screen"
                    setTextColor(idleColor)
                }
            }
        }
        captionStopVisionBtn?.visibility = if (vision.isSharingActive) View.VISIBLE else View.GONE
        menuVisionRow?.text = when (vision.status) {
            ScreenVisionStatus.CAPTURING -> "Pause Screen Vision"
            ScreenVisionStatus.PAUSED -> "Resume Screen Vision"
            else -> "Start Screen Vision"
        }
        menuStopVisionRow?.visibility = if (vision.isSharingActive) View.VISIBLE else View.GONE
    }

    private fun recordCaptionToSessionHistory(cap: OrbCaptionState) {
        val cleanUser = cap.utterance.trim()
        if (cleanUser.isNotBlank() && cap.utteranceFinal && cleanUser != lastHistoryUser) {
            lastHistoryUser = cleanUser
            sessionHistory.add(true to cleanUser)
            if (sessionHistory.size > 20) sessionHistory.removeAt(0)
        }
        val cleanReply = cap.reply.trim()
        if (cleanReply.isNotBlank() && !cap.streaming && cleanReply != lastHistoryReply) {
            lastHistoryReply = cleanReply
            sessionHistory.add(false to cleanReply)
            if (sessionHistory.size > 20) sessionHistory.removeAt(0)
        }
    }

    private fun bindCaptionViews(caption: OrbCaptionState) {
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()
        captionExpandBtn?.text = if (captionExpanded) "Compact" else "Expand"
        val palette = FloatingOverlayVisualPolicy.resolveOverlayPalette(lastSettings)
        val activeAgent = FloatingOverlayVisualPolicy.resolveAgentId(lastSettings)
        val agentSpeaker = if (activeAgent == AgentId.JARVIS) "Jarvis: " else "Reet: "

        val historyBox = captionHistoryContainer
        if (historyBox != null) {
            val renderKey = CaptionHistoryRenderKey(
                expanded = captionExpanded,
                size = sessionHistory.size,
                lastUser = lastHistoryUser,
                lastReply = lastHistoryReply,
                pinkTheme = palette.lightSurface,
                themeKey = palette.key,
                agentName = agentSpeaker,
            )
            if (renderKey != lastCaptionHistoryRenderKey) {
                lastCaptionHistoryRenderKey = renderKey
                if (captionExpanded && sessionHistory.isNotEmpty()) {
                    historyBox.removeAllViews()
                    val prior = if (sessionHistory.size > 1) sessionHistory.dropLast(1) else emptyList()
                    val userHistColor = Color.parseColor(palette.accentHex)
                    val reetHistColor = Color.parseColor(palette.replyHex)
                    prior.takeLast(12).forEach { (isUser, line) ->
                        historyBox.addView(
                            TextView(this).apply {
                                text = (if (isUser) "You: " else agentSpeaker) + line
                                setTextColor(if (isUser) userHistColor else reetHistColor)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                                setPadding(0, dp(2f), 0, dp(4f))
                            },
                        )
                    }
                    historyBox.visibility = if (prior.isNotEmpty()) View.VISIBLE else View.GONE
                } else {
                    historyBox.visibility = View.GONE
                }
            }
        }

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

        captionScrollView?.let { sv ->
            if (!sv.isAttachedToWindow) return@let
            val wm = windowManager
            val maxScrollPx = captionScrollHeightCap(wm, 0, imeInsetPx)
            sv.post {
                if (!sv.isAttachedToWindow) return@post
                val childH = sv.getChildAt(0)?.height ?: 0
                val lp = sv.layoutParams
                val targetH = if (childH > maxScrollPx) maxScrollPx else LinearLayout.LayoutParams.WRAP_CONTENT
                if (lp.height != targetH) {
                    lp.height = targetH
                    sv.layoutParams = lp
                }
                if (captionExpanded) sv.fullScroll(View.FOCUS_DOWN)
                windowManager?.let { positionCaptionAttachedToOrb(it) }
            }
        }
        windowManager?.let { positionCaptionAttachedToOrb(it) }
    }

    private fun shouldShowCaption(): Boolean {
        if (stopping || captionMinimized) return false
        // The overlay caption is background-only; foreground HUD/Screens own their UI.
        if (ReetForegroundBus.isForeground.value) return false
        if (isDeviceLocked() || !screenInteractive) return false
        if (captionExpanded && (sessionHistory.isNotEmpty() || !OrbCaptionBus.state.value.isEmpty)) return true
        val caption = OrbCaptionBus.state.value
        if (caption.isEmpty) return false
        val keepsAlive = OrbCaptionPolicy.keepsAlive(
            caption = caption,
            orbState = computeHeadlessOrbState(),
            transcribing = headlessTranscribing,
            awaitingReply = headlessAwaitingReply ||
                headlessState.requestInFlight ||
                ReetForegroundTurnBus.state.value.busy,
        )
        return OrbCaptionPolicy.shouldShow(
            caption = caption,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            lastVisibleElapsedMs = lastCaptionVisibleElapsed,
            keepsAlive = keepsAlive,
        )
    }

    private fun refreshCaptionOverlay() {
        if (captionRoot == null) {
            if (stopping) return
            val wm = windowManager ?: return
            attachCaptionOverlay(wm)
            return
        }
        val root = captionRoot ?: return
        val show = shouldShowCaption()
        val desired = if (show) View.VISIBLE else View.GONE
        if (captionVisible != show || root.visibility != desired) {
            captionVisible = show
            root.visibility = desired
            refreshThoughtBubbleOverlay()
        }
        windowManager?.let { updateCaptionWindowOffset(it) }
    }

    private fun applyOverlayTheme(pink: Boolean) {
        val palette = FloatingOverlayVisualPolicy.resolveOverlayPalette(lastSettings)
        val activeAgent = FloatingOverlayVisualPolicy.resolveAgentId(lastSettings)
        if (lastAppliedThemeKey == palette.key && lastAppliedPinkTheme == pink) return
        lastAppliedThemeKey = palette.key
        lastAppliedPinkTheme = pink
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()

        val cardFill = Color.parseColor(palette.cardFillHex)
        val cardStroke = Color.parseColor(palette.cardStrokeHex)
        val accentHex = palette.accentHex
        val primaryHex = palette.primaryHex
        val secondaryHex = palette.secondaryHex
        val dangerHex = palette.dangerHex
        val chipFill = Color.parseColor(palette.chipFillHex)
        val chipDangerFill = Color.parseColor(palette.chipDangerFillHex)
        val chipStroke = Color.parseColor(palette.cardStrokeHex)

        captionRoot?.background = RoundedCornerShapeDrawable(
            radiusPx = dp(18f).toFloat(),
            fillColor = cardFill,
            strokeWidthPx = dp(1f),
            strokeColor = cardStroke,
        )
        captionTitleView?.apply {
            text = if (activeAgent == AgentId.JARVIS) "Jarvis AI" else "Reet AI"
            setTextColor(Color.parseColor(primaryHex))
        }
        captionUtteranceView?.setTextColor(Color.parseColor(palette.utteranceHex))
        captionReplyView?.setTextColor(Color.parseColor(palette.replyHex))
        captionStatusView?.setTextColor(Color.parseColor(palette.statusHex))

        fun styleChip(view: TextView?, textHex: String, fill: Int) {
            view ?: return
            view.setTextColor(Color.parseColor(textHex))
            view.background = GradientDrawable().apply {
                setColor(fill)
                cornerRadius = dp(10f).toFloat()
                setStroke(dp(1f), chipStroke)
            }
        }

        styleChip(
            captionAttachBtn,
            if (detachedCaptionMode) secondaryHex else accentHex,
            chipFill,
        )
        styleChip(captionVisionBadge, secondaryHex, chipFill)
        styleChip(captionStopVisionBtn, dangerHex, chipDangerFill)
        styleChip(captionStopAgentBtn, dangerHex, chipDangerFill)
        styleChip(captionOpenBtn, primaryHex, chipFill)
        styleChip(captionHideBtn, dangerHex, chipDangerFill)
        styleChip(captionExpandBtn, primaryHex, chipFill)
        styleChip(captionMinBtn, secondaryHex, chipFill)
        styleChip(captionCloseBtn, primaryHex, chipFill)
        refreshVisionControls(ScreenVisionBus.state.value)
        bindCaptionViews(OrbCaptionBus.state.value)

        menuCard?.background = GradientDrawable().apply {
            setColor(Color.parseColor(palette.menuFillHex))
            cornerRadius = dp(14f).toFloat()
            setStroke(dp(1f), cardStroke)
        }
        fun styleMenuRow(row: TextView?, textHex: String, fillHex: String) {
            row ?: return
            row.setTextColor(Color.parseColor(textHex))
            row.background = GradientDrawable().apply {
                setColor(Color.parseColor(fillHex))
                cornerRadius = dp(10f).toFloat()
                setStroke(dp(1f), cardStroke)
            }
        }
        styleMenuRow(menuTalkRow, accentHex, palette.chipFillHex)
        styleMenuRow(menuVisionRow, accentHex, palette.menuRowAltHex)
        styleMenuRow(menuStopVisionRow, dangerHex, palette.chipDangerFillHex)
        styleMenuRow(menuStopRow, primaryHex, palette.menuStopFillHex)
        styleMenuRow(menuOpenRow, primaryHex, palette.chipFillHex)
        styleMenuRow(menuHideRow, dangerHex, palette.chipDangerFillHex)
    }

    private fun attachThoughtBubbleOverlay(wm: WindowManager) {
        if (thoughtBubbleRoot != null) return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
        }
        val pill = TextView(this).apply {
            setTextColor(Color.parseColor("#FF331122"))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }
        val dotMedium = View(this)
        val dotSmall = View(this)

        root.addView(pill)
        root.addView(dotMedium)
        root.addView(dotSmall)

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
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        val added = runCatching {
            wm.addView(root, lp)
            true
        }.getOrDefault(false)
        if (!added) return

        thoughtBubbleRoot = root
        thoughtBubblePill = pill
        thoughtBubbleDotMedium = dotMedium
        thoughtBubbleDotSmall = dotSmall
        thoughtBubbleLayoutParams = lp
        thoughtBubblePlacedAbove = true
        thoughtBubbleVisible = false
        lastAppliedBubbleSize = -1f
        applyThoughtBubbleStyle()
        refreshThoughtBubbleOverlay(forceTextRefresh = true)
    }

    private fun applyThoughtBubbleStyle() {
        val pill = thoughtBubblePill ?: return
        val dotMed = thoughtBubbleDotMedium ?: return
        val dotSmall = thoughtBubbleDotSmall ?: return
        val scale = lastSettings.thoughtBubbleSize.coerceIn(0.75f, 1.5f)
        if (scale == lastAppliedBubbleSize) return
        lastAppliedBubbleSize = scale

        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density * scale).toInt().coerceAtLeast(1)
        val strokePx = maxOf(1, (1.5f * density).toInt())
        val borderColor = Color.parseColor("#FFF2B8D0")

        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * scale)
        pill.maxWidth = (180f * density * scale).toInt()
        pill.setPadding(dp(11f), dp(6f), dp(11f), dp(6f))
        pill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density * scale
            setColor(Color.WHITE)
            setStroke(strokePx, borderColor)
        }

        fun styleDot(dot: View, sizeDp: Float, marginDp: Float) {
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(strokePx, borderColor)
            }
            val size = dp(sizeDp)
            dot.layoutParams = LinearLayout.LayoutParams(size, size).apply {
                topMargin = dp(marginDp)
            }
        }
        styleDot(dotMed, 7f, 2f)
        styleDot(dotSmall, 4.5f, 2f)
        thoughtBubbleRoot?.let { windowManager?.let { wm -> positionThoughtBubble(wm) } }
    }

    private fun refreshThoughtBubbleOverlay(forceTextRefresh: Boolean = false) {
        val wm = windowManager ?: return
        if (thoughtBubbleRoot == null) {
            if (!stopping) attachThoughtBubbleOverlay(wm)
            return
        }
        val root = thoughtBubbleRoot ?: return
        val pill = thoughtBubblePill ?: return

        val inStickerMode = FloatingOverlayVisualPolicy.shouldShowThoughtBubble(lastSettings)
        val show = !stopping &&
            inStickerMode &&
            !captionVisible &&
            !bubbleHiddenByDoubleTap &&
            screenInteractive &&
            !isDeviceLocked() &&
            rootLayout?.visibility == View.VISIBLE

        if (!show) {
            if (thoughtBubbleVisible || root.visibility != View.GONE) {
                thoughtBubbleVisible = false
                root.visibility = View.GONE
            }
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val cycleMs = lastSettings.bubbleCycleSeconds.coerceIn(3, 30) * 1_000L
        if (lastBubbleCycleElapsedMs == 0L) {
            lastBubbleCycleElapsedMs = nowElapsed
        } else if (nowElapsed - lastBubbleCycleElapsedMs >= cycleMs) {
            lastBubbleCycleElapsedMs = nowElapsed
            bubbleCycleStep++
        }

        val tempText = bubbleTemporaryOverrideText?.takeIf { nowElapsed < bubbleTemporaryOverrideUntilMs }
        val resolvedText = tempText ?: run {
            if (nowElapsed >= bubbleTemporaryOverrideUntilMs) {
                bubbleTemporaryOverrideText = null
            }
            val orbState = ReetuOrbStateBus.state.value
            val pose = stickerView?.currentPose() ?: ReetThoughtBubbleEngine.poseFor(
                orbState = orbState,
                tapReactPose = null,
                idleStep = bubbleCycleStep,
                settings = lastSettings,
            )
            val cap = OrbCaptionBus.state.value
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            ReetThoughtBubbleEngine.resolveBubbleText(
                pose = pose,
                orbState = orbState,
                hourOfDay = hour,
                cycleStep = bubbleCycleStep,
                settings = lastSettings,
                liveUtterance = cap.utterance,
                liveReply = cap.reply,
                liveStatus = cap.status,
            )
        }

        if (forceTextRefresh || resolvedText != lastBubbleTextShown) {
            lastBubbleTextShown = resolvedText
            pill.text = resolvedText
        }
        if (!thoughtBubbleVisible || root.visibility != View.VISIBLE) {
            thoughtBubbleVisible = true
            root.visibility = View.VISIBLE
        }
        positionThoughtBubble(wm)
    }

    private fun positionThoughtBubble(wm: WindowManager) {
        val root = thoughtBubbleRoot ?: return
        val blp = thoughtBubbleLayoutParams ?: return
        val olp = layoutParams ?: return
        val pill = thoughtBubblePill ?: return
        val dotMed = thoughtBubbleDotMedium ?: return
        val dotSmall = thoughtBubbleDotSmall ?: return

        val bounds = currentScreenBounds(wm)
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()

        root.measure(
            View.MeasureSpec.makeMeasureSpec((bounds.width() - dp(16f)).coerceAtLeast(dp(80f)), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(bounds.height().coerceAtLeast(dp(80f)), View.MeasureSpec.AT_MOST),
        )
        val bubbleW = root.measuredWidth.coerceAtLeast(dp(64f))
        val bubbleH = root.measuredHeight.coerceAtLeast(dp(34f))
        val sizePx = characterSizePx()

        val visibleOrbX = EdgePeekPolicy.attachedVisibleOrbX(
            rawOrbX = olp.x,
            screenWidthPx = bounds.width(),
            orbSizePx = sizePx,
        )
        val rawX = visibleOrbX + (sizePx - bubbleW) / 2
        val maxX = (bounds.width() - bubbleW - dp(8f)).coerceAtLeast(dp(8f))
        val targetX = rawX.coerceIn(dp(8f), maxX)

        val topSafe = maxOf(dp(24f), statusInsetPx + dp(4f))
        val idealAboveY = olp.y - bubbleH - dp(6f)
        val placeAbove = idealAboveY >= topSafe
        if (placeAbove != thoughtBubblePlacedAbove) {
            thoughtBubblePlacedAbove = placeAbove
            root.removeAllViews()
            if (placeAbove) {
                root.addView(pill)
                root.addView(dotMed)
                root.addView(dotSmall)
            } else {
                root.addView(dotSmall)
                root.addView(dotMed)
                root.addView(pill)
            }
        }
        val targetY = if (placeAbove) {
            idealAboveY
        } else {
            val bottomSafe = maxOf(dp(24f), navInsetPx + imeInsetPx + dp(8f))
            val maxBelowY = (bounds.height() - bottomSafe - bubbleH).coerceAtLeast(topSafe)
            (olp.y + sizePx + dp(6f)).coerceIn(topSafe, maxBelowY)
        }

        if (blp.x != targetX || blp.y != targetY) {
            blp.x = targetX
            blp.y = targetY
            runCatching { wm.updateViewLayout(root, blp) }
        }
        val dotShiftX = ((visibleOrbX + sizePx * 0.5f) - (targetX + bubbleW * 0.5f))
            .coerceIn(-bubbleW * 0.28f, bubbleW * 0.28f)
        dotMed.translationX = dotShiftX * 0.7f
        dotSmall.translationX = dotShiftX
    }

    private fun characterSizePx(): Int =
        (lastSettings.characterSizeDp.coerceIn(50f, 250f) * resources.displayMetrics.density)
            .toInt()
            .coerceAtLeast(1)

    private fun safeYBounds(screenHeight: Int, sizePx: Int): Pair<Int, Int> {
        val density = resources.displayMetrics.density
        val minY = maxOf((24f * density).toInt(), statusInsetPx + (4f * density).toInt())
        val maxY = (screenHeight - navInsetPx - sizePx - (12f * density).toInt()).coerceAtLeast(minY)
        return minY to maxY
    }

    private fun syncCharacterVisualAndSize() {
        val holder = characterContainer ?: return
        val desiredMode = FloatingOverlayVisualPolicy.resolveVisualMode(lastSettings)
        val activeAgent = FloatingOverlayVisualPolicy.resolveAgentId(lastSettings)
        val sizePx = characterSizePx()

        if (activeCharacterMode != desiredMode ||
            (desiredMode == CompanionVisualMode.KITTEN_STICKER && stickerView == null) ||
            (desiredMode == CompanionVisualMode.OBSIDIAN_ORB && orbView == null)
        ) {
            orbView?.stopAnimations()
            stickerView?.stopAnimations()
            holder.removeAllViews()
            val visionActive = ScreenVisionBus.state.value.status == ScreenVisionStatus.CAPTURING
            val currentState = ReetuOrbStateBus.state.value
            if (desiredMode == CompanionVisualMode.KITTEN_STICKER) {
                orbView = null
                val sticker = ReetStickerOverlayView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    )
                    setOrbState(currentState)
                    setScreenVisionActive(visionActive)
                    applySettings(lastSettings)
                }
                stickerView = sticker
                holder.addView(sticker)
            } else {
                stickerView = null
                val orb = ReetuOrbOverlayView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    )
                    setOrbState(currentState)
                    setAgentId(activeAgent)
                    setScreenVisionActive(visionActive)
                }
                orbView = orb
                holder.addView(orb)
            }
            activeCharacterMode = desiredMode
        } else {
            stickerView?.applySettings(lastSettings)
            orbView?.setAgentId(activeAgent)
        }

        if (activeCharacterSizeDp != lastSettings.characterSizeDp) {
            val prevSizePx = if (activeCharacterSizeDp > 0f) {
                (activeCharacterSizeDp.coerceIn(50f, 250f) * resources.displayMetrics.density)
                    .toInt()
                    .coerceAtLeast(1)
            } else {
                sizePx
            }
            activeCharacterSizeDp = lastSettings.characterSizeDp
            holder.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            val wm = windowManager
            val container = rootLayout
            val lp = layoutParams
            if (wm != null && container != null && lp != null) {
                val bounds = currentScreenBounds(wm)
                val (minY, maxY) = safeYBounds(bounds.height(), sizePx)
                lp.y = lp.y.coerceIn(minY, maxY)
                if (isEdgePeeking) {
                    val onLeft = (lp.x + prevSizePx / 2) < (bounds.width() / 2)
                    lp.x = EdgePeekPolicy.computeEdgeX(
                        onLeftEdge = onLeft,
                        screenWidthPx = bounds.width(),
                        characterSizePx = sizePx,
                        peeking = true,
                        hidePercent = lastSettings.edgeHidePercent,
                    )
                } else {
                    val tol = (6f * resources.displayMetrics.density).toInt()
                    val wasOnRightEdge = abs(lp.x - (bounds.width() - prevSizePx)) <= tol
                    lp.x = if (wasOnRightEdge) {
                        (bounds.width() - sizePx).coerceAtLeast(0)
                    } else {
                        lp.x.coerceIn(0, (bounds.width() - sizePx).coerceAtLeast(0))
                    }
                }
                runCatching { wm.updateViewLayout(container, lp) }
                positionCaptionAttachedToOrb(wm)
                positionThoughtBubble(wm)
            }
        }
    }

    private fun isBusyOrActiveForPeek(): Boolean {
        val state = ReetuOrbStateBus.state.value
        return state != OrbState.IDLE ||
            headlessListening ||
            headlessTranscribing ||
            headlessStartPending ||
            headlessAwaitingReply ||
            headlessState.speaking ||
            headlessState.speechPending ||
            headlessState.isStreaming ||
            headlessState.requestInFlight ||
            ReetForegroundTurnBus.state.value.busy
    }

    private fun isOnLeftOrRightEdge(): Boolean {
        val wm = windowManager ?: return false
        val lp = layoutParams ?: return false
        val bounds = currentScreenBounds(wm)
        val sizePx = characterSizePx()
        val tol = (6f * resources.displayMetrics.density).toInt()
        val leftX = EdgePeekPolicy.computeEdgeX(true, bounds.width(), sizePx, peeking = false, lastSettings.edgeHidePercent)
        val rightX = EdgePeekPolicy.computeEdgeX(false, bounds.width(), sizePx, peeking = false, lastSettings.edgeHidePercent)
        return abs(lp.x - leftX) <= tol || abs(lp.x - rightX) <= tol
    }

    private fun canAutoEdgePeek(): Boolean {
        if (stopping || !lastSettings.autoHideOnEdge || isDraggingCharacter) return false
        if (rootLayout?.visibility != View.VISIBLE) return false
        if (menuCard?.visibility == View.VISIBLE) return false
        if (isBusyOrActiveForPeek()) return false
        return isOnLeftOrRightEdge()
    }

    private fun scheduleEdgePeekIfEligible() {
        mainHandler.removeCallbacks(edgePeekRunnable)
        if (!isEdgePeeking && canAutoEdgePeek()) {
            mainHandler.postDelayed(edgePeekRunnable, EDGE_PEEK_IDLE_MS)
        }
    }

    private fun unpeekIfNeeded() {
        mainHandler.removeCallbacks(edgePeekRunnable)
        if (isEdgePeeking) {
            setEdgePeeking(peeking = false, animate = true)
        }
    }

    private fun evaluateEdgePeekOnTick() {
        if (isBusyOrActiveForPeek() || isDraggingCharacter || menuCard?.visibility == View.VISIBLE) {
            unpeekIfNeeded()
        } else if (!isEdgePeeking && canAutoEdgePeek() && !mainHandler.hasCallbacks(edgePeekRunnable)) {
            mainHandler.postDelayed(edgePeekRunnable, EDGE_PEEK_IDLE_MS)
        }
    }

    private fun setEdgePeeking(peeking: Boolean, animate: Boolean = true) {
        val wm = windowManager ?: return
        val container = rootLayout ?: return
        val lp = layoutParams ?: return
        mainHandler.removeCallbacks(edgePeekRunnable)
        edgePeekAnimator?.cancel()

        val bounds = currentScreenBounds(wm)
        val sizePx = characterSizePx()
        val (minY, maxY) = safeYBounds(bounds.height(), sizePx)
        lp.y = lp.y.coerceIn(minY, maxY)

        val onLeft = (lp.x + sizePx / 2) < (bounds.width() / 2)
        val targetX = EdgePeekPolicy.computeEdgeX(
            onLeftEdge = onLeft,
            screenWidthPx = bounds.width(),
            characterSizePx = sizePx,
            peeking = peeking,
            hidePercent = lastSettings.edgeHidePercent,
        )
        isEdgePeeking = peeking
        if (!peeking) {
            bubbleHiddenByDoubleTap = false
        }

        if (peeking) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            runCatching { wm.updateViewLayout(container, lp) }
        }

        if (!animate || lp.x == targetX) {
            lp.x = targetX
            if (!peeking) {
                lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
            }
            runCatching { wm.updateViewLayout(container, lp) }
            positionCaptionAttachedToOrb(wm)
            positionThoughtBubble(wm)
            return
        }

        edgePeekAnimator = ValueAnimator.ofInt(lp.x, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                lp.x = anim.animatedValue as Int
                lp.y = lp.y.coerceIn(minY, maxY)
                runCatching { wm.updateViewLayout(container, lp) }
                positionCaptionAttachedToOrb(wm)
                positionThoughtBubble(wm)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isEdgePeeking) {
                        lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
                        runCatching { wm.updateViewLayout(container, lp) }
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (!isEdgePeeking) {
                        lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
                        runCatching { wm.updateViewLayout(container, lp) }
                    }
                }
            })
            start()
        }
    }

    private fun performTapVibration() {
        if (!lastSettings.vibrateOnTap) return
        val vibrated = runCatching {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            val vibrator = vm?.defaultVibrator
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!vibrated) {
            characterContainer?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    private fun handleCharacterDoubleTap() {
        performTapVibration()

        if (doubleTapFromPeeking) {
            // Un-hide Reet from edge peek on double-tap and restore silent standby if armed.
            captionMinimized = false
            bubbleHiddenByDoubleTap = false
            voiceSessionPausedByUser = !lastSettings.backgroundListeningEnabled
            backgroundVoiceArmed = !voiceSessionPausedByUser &&
                lastSettings.backgroundListeningEnabled &&
                SilentSpeechTranscriber.hasCloudSttCredentials(this)
            VoiceSessionBus.publish(
                if (backgroundVoiceArmed) VoiceSessionState.LISTENING else VoiceSessionState.STOPPED,
                sessionActive = backgroundVoiceArmed,
            )
            stickerView?.setPoseOverride(ReetPose.HAPPY_JUMP, durationMs = 1_400L)
            refreshCaptionOverlay()
            refreshThoughtBubbleOverlay(forceTextRefresh = true)
            if (backgroundVoiceArmed) {
                maybeEvaluateBackgroundListening(SystemClock.elapsedRealtime())
            }
            scheduleEdgePeekIfEligible()
        } else if (captionVisible || !bubbleHiddenByDoubleTap || !isEdgePeeking) {
            // Double-tap hide: pause background listening so 350ms tick does not immediately pop her out.
            backgroundVoiceArmed = false
            stopHeadlessListening()
            voiceSessionPausedByUser = true
            VoiceSessionBus.publish(VoiceSessionState.PAUSED, sessionActive = false)
            captionMinimized = true
            captionExpanded = false
            bubbleHiddenByDoubleTap = true
            refreshCaptionOverlay()
            refreshThoughtBubbleOverlay()
            setEdgePeeking(peeking = true, animate = true)
        } else {
            setEdgePeeking(peeking = false, animate = true)
            captionMinimized = false
            bubbleHiddenByDoubleTap = false
            voiceSessionPausedByUser = !lastSettings.backgroundListeningEnabled
            backgroundVoiceArmed = !voiceSessionPausedByUser &&
                lastSettings.backgroundListeningEnabled &&
                SilentSpeechTranscriber.hasCloudSttCredentials(this)
            VoiceSessionBus.publish(
                if (backgroundVoiceArmed) VoiceSessionState.LISTENING else VoiceSessionState.STOPPED,
                sessionActive = backgroundVoiceArmed,
            )
            stickerView?.setPoseOverride(ReetPose.HAPPY_JUMP, durationMs = 1_400L)
            refreshCaptionOverlay()
            refreshThoughtBubbleOverlay(forceTextRefresh = true)
            if (backgroundVoiceArmed) {
                maybeEvaluateBackgroundListening(SystemClock.elapsedRealtime())
            }
            scheduleEdgePeekIfEligible()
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
        val density = resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()

        val initialBounds = currentScreenBounds(wm)
        val screenWidth = initialBounds.width()
        val screenHeight = initialBounds.height()
        val sizePx = characterSizePx()
        val (minInitY, maxInitY) = safeYBounds(screenHeight, sizePx)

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
            x = (screenWidth - sizePx).coerceAtLeast(0)
            y = (screenHeight * 0.34f).toInt().coerceIn(minInitY, maxInitY)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val charContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
        }
        characterContainer = charContainer
        activeCharacterSizeDp = lastSettings.characterSizeDp
        syncCharacterVisualAndSize()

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

        val talkRow = makeMenuRow(label = "Talk", textColorHex = "#FFFFC83D", fillHex = "#FF2A2110") {
            setMenuExpanded(false)
            onOrbTapped()
        }
        menuTalkRow = talkRow
        menu.addView(talkRow)

        val visionRow = makeMenuRow(label = "Start Screen Vision", textColorHex = "#FFFFC83D", fillHex = "#FF191610") {
            setMenuExpanded(false)
            when (ScreenVisionBus.state.value.status) {
                ScreenVisionStatus.CAPTURING -> ScreenVisionBus.requestPause(this)
                ScreenVisionStatus.PAUSED -> ScreenVisionBus.requestResume(this)
                else -> ScreenVisionBus.requestStart(this)
            }
        }
        menuVisionRow = visionRow
        menu.addView(visionRow)

        val stopVisionRow = makeMenuRow(label = "Stop Screen Vision", textColorHex = "#FFFF8A80", fillHex = "#FF1F1212") {
            setMenuExpanded(false)
            ScreenVisionBus.requestStop(this)
        }.apply { visibility = View.GONE }
        menuStopVisionRow = stopVisionRow
        menu.addView(stopVisionRow)

        val stopRow = makeMenuRow(label = "Stop Agent", textColorHex = "#FFFFB74D", fillHex = "#FF191410") {
            setMenuExpanded(false)
            stopActiveTurn()
        }
        menuStopRow = stopRow
        menu.addView(stopRow)

        val openRow = makeMenuRow(label = "Open Reetu", textColorHex = "#FFFFFFFF", fillHex = "#FF121212") {
            setMenuExpanded(false)
            openMain(openVoice = false)
        }
        menuOpenRow = openRow
        menu.addView(openRow)

        val hideRow = makeMenuRow(label = "Hide", textColorHex = "#FFFF5A52", fillHex = "#FF121212") {
            setMenuExpanded(false)
            hideAndStop()
        }
        menuHideRow = hideRow
        menu.addView(hideRow)
        refreshVisionControls(ScreenVisionBus.state.value)

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

        charContainer.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    edgePeekAnimator?.cancel()
                    mainHandler.removeCallbacks(edgePeekRunnable)
                    isDraggingCharacter = false
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    longPressTriggered = false
                    mainHandler.removeCallbacks(longPressRunnable)
                    mainHandler.postDelayed(longPressRunnable, longPressTimeout)
                    charContainer.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start()
                    stickerView?.setTouchInteraction(true, 0f, 0f)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    val touchUnit = (characterSizePx() * 0.35f).coerceAtLeast(1f)
                    stickerView?.setTouchInteraction(
                        pressed = true,
                        dragX = (dx / touchUnit).coerceIn(-1f, 1f),
                        dragY = (dy / touchUnit).coerceIn(-1f, 1f),
                    )
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                        isDraggingCharacter = true
                        lastTapUpElapsedMs = 0L
                        mainHandler.removeCallbacks(longPressRunnable)
                        mainHandler.removeCallbacks(pendingSingleTapRunnable)
                        setMenuExpanded(false)
                        preMenuX = null
                        if (isEdgePeeking) {
                            setEdgePeeking(peeking = false, animate = false)
                        }
                        startX = lp.x
                    }
                    if (moved) {
                        val bounds = currentScreenBounds(wm)
                        val curSize = characterSizePx()
                        val (minY, maxY) = safeYBounds(bounds.height(), curSize)
                        lp.x = (startX + dx).toInt().coerceIn(0, (bounds.width() - curSize).coerceAtLeast(0))
                        lp.y = (startY + dy).toInt().coerceIn(minY, maxY)
                        runCatching { wm.updateViewLayout(container, lp) }
                        positionCaptionAttachedToOrb(wm)
                        positionThoughtBubble(wm)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    isDraggingCharacter = false
                    stickerView?.setTouchInteraction(false, 0f, 0f)
                    charContainer.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    val bounds = currentScreenBounds(wm)
                    val curSize = characterSizePx()
                    val (minY, maxY) = safeYBounds(bounds.height(), curSize)
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        lp.y = lp.y.coerceIn(minY, maxY)
                        if (moved && lastSettings.snapToEdge) {
                            snapToNearestEdge(container, lp, bounds.width(), curSize)
                        } else {
                            runCatching { wm.updateViewLayout(container, lp) }
                            scheduleEdgePeekIfEligible()
                        }
                        return@setOnTouchListener true
                    }
                    if (moved) {
                        lp.y = lp.y.coerceIn(minY, maxY)
                        if (lastSettings.snapToEdge) {
                            snapToNearestEdge(container, lp, bounds.width(), curSize)
                        } else {
                            runCatching { wm.updateViewLayout(container, lp) }
                            positionCaptionAttachedToOrb(wm)
                            positionThoughtBubble(wm)
                            scheduleEdgePeekIfEligible()
                        }
                    } else if (!longPressTriggered) {
                        if (menu.visibility == View.VISIBLE) {
                            setMenuExpanded(false)
                            scheduleEdgePeekIfEligible()
                        } else {
                            val nowElapsed = SystemClock.elapsedRealtime()
                            val isDoubleTap = lastTapUpElapsedMs > 0L &&
                                (nowElapsed - lastTapUpElapsedMs) <= DOUBLE_TAP_WINDOW_MS
                            if (isDoubleTap) {
                                lastTapUpElapsedMs = 0L
                                mainHandler.removeCallbacks(pendingSingleTapRunnable)
                                handleCharacterDoubleTap()
                            } else {
                                lastTapUpElapsedMs = nowElapsed
                                doubleTapFromPeeking = isEdgePeeking
                                if (isEdgePeeking) {
                                    val wasHiddenByDoubleTap = bubbleHiddenByDoubleTap
                                    setEdgePeeking(peeking = false, animate = true)
                                    performTapVibration()
                                    stickerView?.setPoseOverride(ReetPose.WINK_WAVE, durationMs = 1_400L)
                                    if (!wasHiddenByDoubleTap) {
                                        preSingleTapVoicePaused = voiceSessionPausedByUser
                                        mainHandler.removeCallbacks(pendingSingleTapRunnable)
                                        mainHandler.postDelayed(pendingSingleTapRunnable, DOUBLE_TAP_WINDOW_MS)
                                    } else {
                                        voiceSessionPausedByUser = !lastSettings.backgroundListeningEnabled
                                        refreshThoughtBubbleOverlay(forceTextRefresh = true)
                                        scheduleEdgePeekIfEligible()
                                    }
                                } else {
                                    preSingleTapVoicePaused = voiceSessionPausedByUser
                                    performTapVibration()
                                    val reactPose = if ((nowElapsed / 100L) % 2L == 0L) {
                                        ReetPose.HAPPY_JUMP
                                    } else {
                                        ReetPose.WINK_WAVE
                                    }
                                    stickerView?.setPoseOverride(reactPose, durationMs = 1_400L)
                                    mainHandler.removeCallbacks(pendingSingleTapRunnable)
                                    mainHandler.postDelayed(pendingSingleTapRunnable, DOUBLE_TAP_WINDOW_MS)
                                }
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }

        container.addView(charContainer)
        container.addView(menu)
        val added = runCatching { wm.addView(container, params) }
        if (added.isFailure) {
            characterContainer = null
            orbView = null
            stickerView = null
            menuCard = null
            menuTalkRow = null
            menuVisionRow = null
            menuStopVisionRow = null
            menuStopRow = null
            menuOpenRow = null
            menuHideRow = null
            layoutParams = null
            throw added.exceptionOrNull() ?: IllegalStateException("Could not attach orb overlay")
        }
        windowManager = wm
        rootLayout = container
        layoutParams = params
        lastAppliedPinkTheme = null
        lastAppliedThemeKey = null
        attachCaptionOverlay(wm)
        attachThoughtBubbleOverlay(wm)
        applyOverlayTheme(lastSettings.cutePinkThemeEnabled)
        scheduleEdgePeekIfEligible()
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
        val charWidth = characterSizePx()
        val bounds = currentScreenBounds(wm)
        mainHandler.removeCallbacks(autoCollapseMenu)
        if (expanded) {
            if (isEdgePeeking) setEdgePeeking(peeking = false, animate = false)
            val onRightHalf = lp.x + charWidth / 2 > bounds.width() / 2
            val charView = characterContainer
            if (charView != null) {
                container.removeAllViews()
                if (onRightHalf) {
                    container.addView(menu)
                    container.addView(charView)
                } else {
                    container.addView(charView)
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
                lp.x = savedX.coerceIn(0, (bounds.width() - charWidth).coerceAtLeast(0))
                preMenuX = null
            }
            runCatching { wm.updateViewLayout(container, lp) }
            scheduleEdgePeekIfEligible()
        }
    }

    private fun snapToNearestEdge(
        container: LinearLayout,
        lp: WindowManager.LayoutParams,
        screenWidth: Int,
        orbWidth: Int,
    ) {
        val wm = windowManager ?: return
        val bounds = currentScreenBounds(wm)
        val (minY, maxY) = safeYBounds(bounds.height(), orbWidth)
        lp.y = lp.y.coerceIn(minY, maxY)
        val targetX = if (lp.x + orbWidth / 2 < screenWidth / 2) 0 else (screenWidth - orbWidth).coerceAtLeast(0)
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(lp.x, targetX).apply {
            duration = 240L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                lp.x = anim.animatedValue as Int
                runCatching { wm.updateViewLayout(container, lp) }
                positionCaptionAttachedToOrb(wm)
                positionThoughtBubble(wm)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    scheduleEdgePeekIfEligible()
                }
            })
            start()
        }
    }

    private fun openMain(openVoice: Boolean, openSettings: Boolean = false) {
        val intent = Intent(this, MainActivity::class.java).apply {
            if (openVoice) putExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, true)
            if (openSettings) putExtra(EXTRA_OPEN_SETTINGS, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val token = ++openFallbackToken
        val launched = if (!ReetForegroundBus.isForeground.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val creatorBundle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    ActivityOptions.makeBasic()
                        .setPendingIntentCreatorBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                        )
                        .toBundle()
                } else {
                    null
                }
                val pi = PendingIntent.getActivity(
                    this,
                    508,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    creatorBundle,
                )
                val senderBundle = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                    )
                    .toBundle()
                pi.send(this, 0, null, null, null, null, senderBundle)
                true
            }.getOrElse {
                runCatching { startActivity(intent) }.isSuccess
            }
        } else {
            runCatching { startActivity(intent) }.isSuccess
        }
        if (!launched) {
            postOpenFallbackNotification(intent, openVoice, openSettings)
            runCatching {
                Toast.makeText(this, "Tap the Reetu notification to open.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (ReetForegroundBus.isForeground.value) return
        // Android/ColorOS can silently drop background activity launches without throwing.
        // If MainActivity did not come to foreground shortly after, surface a tappable fallback.
        mainHandler.postDelayed({
            if (FloatingOrbLifecyclePolicy.shouldPostOpenFallback(
                    requestToken = token,
                    currentToken = openFallbackToken,
                    foreground = ReetForegroundBus.isForeground.value,
                )
            ) {
                postOpenFallbackNotification(intent, openVoice, openSettings)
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

    private fun scheduleTaskReviveAlarm() {
        runCatching {
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = PendingIntent.getForegroundService(
                this,
                TASK_REVIVE_REQUEST_CODE,
                Intent(this, ReetFloatingPetService::class.java).setAction(ACTION_START),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 450L,
                pi,
            )
        }
    }

    private fun cancelTaskReviveAlarm() {
        runCatching {
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = PendingIntent.getForegroundService(
                this,
                TASK_REVIVE_REQUEST_CODE,
                Intent(this, ReetFloatingPetService::class.java).setAction(ACTION_START),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.cancel(pi)
            pi.cancel()
        }
    }

    private fun postOpenFallbackNotification(
        intent: Intent,
        openVoice: Boolean,
        openSettings: Boolean = false,
    ) {
        runCatching {
            val requestCode = when {
                openSettings -> 507
                openVoice -> 505
                else -> 506
            }
            val pi = PendingIntent.getActivity(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                FALLBACK_CHANNEL_ID,
                "Reetu Open Prompts",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Tappable fallback when Android blocks opening Reetu from the background orb"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
            val title = when {
                openSettings -> "Tap to open Reetu Settings"
                openVoice -> "Tap to talk to Reetu"
                else -> "Tap to open Reetu"
            }
            val fallback = NotificationCompat.Builder(this, FALLBACK_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_reet)
                .setContentTitle(title)
                .setContentText("Background open blocked. Tap here, or allow background pop-up / auto-launch in system settings.")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            manager.notify(FALLBACK_OPEN_NOTIFICATION_ID, fallback)
        }
    }

    companion object {
        const val ACTION_START = "com.reet.reetu2.pet.START"
        const val ACTION_BOOT_START = "com.reet.reetu2.pet.BOOT_START"
        const val ACTION_STOP = "com.reet.reetu2.pet.STOP"
        const val ACTION_STOP_ACTIVE = "com.reet.reetu2.pet.STOP_ACTIVE"
        const val ACTION_TOGGLE_PAUSE = "com.reet.reetu2.pet.TOGGLE_PAUSE"
        private const val EXTRA_OPEN_SETTINGS = "com.reet.reetu2.EXTRA_OPEN_SETTINGS"
        private const val CHANNEL_ID = "reet_floating_pet"
        private const val FALLBACK_CHANNEL_ID = "reet_floating_pet_fallback"
        private const val NOTIFICATION_ID = 4108
        private const val FALLBACK_OPEN_NOTIFICATION_ID = 4109
        private const val TASK_REVIVE_REQUEST_CODE = 4110

        private const val SERVICE_TICK_MS = 350L
        private const val OPEN_FALLBACK_CHECK_MS = 1_500L
        private const val CHECKIN_NOTIFICATION_MS = 15_000L
        private const val AWAITING_REPLY_TIMEOUT_MS = 12_000L
        private const val START_WATCHDOG_MS = 6_000L
        private const val SPEECH_END_GRACE_MS = 220L
        private const val STOP_COOLDOWN_MS = 1_000L
        private const val BACKGROUND_START_GRACE_MS = 60L
        private const val EDGE_PEEK_IDLE_MS = 2_600L
        private const val DOUBLE_TAP_WINDOW_MS = 260L
        private const val WAKE_GRACE_WINDOW_MS = 60_000L

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, ReetFloatingPetService::class.java).setAction(ACTION_START)
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.isSuccess
        }

        fun startFromBoot(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, ReetFloatingPetService::class.java).setAction(ACTION_BOOT_START)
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

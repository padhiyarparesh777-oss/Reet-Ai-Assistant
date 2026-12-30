package com.reet.reetu2.ui.hud

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.GeminiKeyPool
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.CompanionVisualMode
import com.reet.reetu2.core.DashboardOrientation
import com.reet.reetu2.core.HudDashboardMode
import com.reet.reetu2.core.Message
import com.reet.reetu2.core.Role as MessageRole
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.phone.ReetForegroundBus
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.MicButton
import com.reet.reetu2.ui.dashboard.ReetJarvisDashboard
import com.reet.reetu2.ui.permissions.PermissionPrefs
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vision.ScreenVisionBus
import com.reet.reetu2.vision.ScreenVisionStatus
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.voice.ContinuousListeningPolicy
import com.reet.reetu2.voice.GeminiLivePhase
import com.reet.reetu2.voice.SpeechInput
import com.reet.reetu2.voice.VoiceInterruptPolicy
import com.reet.reetu2.voice.VoiceQueueBus
import com.reet.reetu2.voice.VoiceSessionBus
import com.reet.reetu2.voice.VoiceSessionState
import com.reet.reetu2.voice.WakeWordMatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

private const val WAKE_GRACE_WINDOW_MS = 60_000L

/**
 * Voice-first Home HUD supporting both Cute Kitten Sticker Reet (Pink Cute default)
 * and Obsidian Gold 3D Particle Core mode, plus Start/Stop Reet, Talk to Reet,
 * Settings, Permission status summary, Wake-Word grace handling, and safety sheets.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceHudScreen(
    chatViewModel: ChatViewModel,
    autoListenTriggerSeq: Int = 0,
    handledAutoListenSeq: Int = 0,
    onAutoListenConsumed: ((Int) -> Unit)? = null,
    onOpenChat: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMemory: () -> Unit = {},
    onOpenProviders: () -> Unit = {},
    onOpenActivityLog: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
    onOpenExplore: () -> Unit = {},
    onOpenProjects: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenImageGen: () -> Unit = {},
    onOpenConversation: (Long) -> Unit = {},
    onOpenAccount: () -> Unit = {},
    pendingJarvisIntro: Boolean = false,
    onJarvisIntroConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val app = context.applicationContext as ReetApp
    val type = LocalReetuTypography.current
    val scope = rememberCoroutineScope()

    val chatState by chatViewModel.state.collectAsStateWithLifecycle()
    val liveState by chatViewModel.geminiLiveState.collectAsStateWithLifecycle()
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    var keyCheckSeq by remember { mutableIntStateOf(0) }
    var hasGeminiKey by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(keyCheckSeq, settings.geminiLiveDuplexEnabled, settings.activeAgent) {
        hasGeminiKey = null
        hasGeminiKey = chatViewModel.hasGeminiKeyForLive()
    }
    val poolRev by GeminiKeyPool.revision.collectAsStateWithLifecycle()
    val geminiRawPool by produceState(
        initialValue = "",
        key1 = keyCheckSeq,
        key2 = poolRev,
        key3 = settings.activeModelKey,
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            app.providerRepository.geminiKeysRaw()
        }
    }
    val geminiPoolSummary = remember(
        geminiRawPool,
        settings.geminiDailyTokenBudgetPerKey,
        chatState.usageSummary,
        poolRev,
    ) {
        GeminiKeyPool.summarizePool(
            rawPool = geminiRawPool,
            dailyBudgetPerKey = settings.geminiDailyTokenBudgetPerKey,
            fallbackUsedTokensToday = chatState.usageSummary.tokensInToday + chatState.usageSummary.tokensOutToday,
        )
    }
    val liveDuplexRequested = settings.geminiLiveDuplexEnabled
    val liveKeyPending = liveDuplexRequested && hasGeminiKey == null
    val useGeminiLiveDuplex = liveDuplexRequested && hasGeminiKey == true
    val useGeminiLiveDuplexLatest by rememberUpdatedState(useGeminiLiveDuplex)
    val liveKeyPendingLatest by rememberUpdatedState(liveKeyPending)
    val visionState by ScreenVisionBus.state.collectAsStateWithLifecycle()
    val stopBusSeq by ReetuOrbStateBus.stopSeq.collectAsStateWithLifecycle()
    val captionState by OrbCaptionBus.state.collectAsStateWithLifecycle()
    val queuedVoice by VoiceQueueBus.queued.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        ReetForegroundBus.setHudVisible(true)
        onDispose { ReetForegroundBus.setHudVisible(false) }
    }

    val speech = remember(context) { SpeechInput(context).apply { silentActivation = true } }
    val silentVadReady = remember(keyCheckSeq, hasGeminiKey, settings.transcriptionProvider) {
        speech.isSilentVadCapable()
    }

    var listening by remember { mutableStateOf(false) }
    var transcribing by remember { mutableStateOf(false) }
    var startPending by remember { mutableStateOf(false) }
    var rmsLevel by remember { mutableFloatStateOf(0f) }
    var continuousVoiceMode by rememberSaveable { mutableStateOf(false) }
    var hudWakeStandbyPaused by rememberSaveable { mutableStateOf(false) }
    var vadRestartTick by remember { mutableIntStateOf(0) }
    var vadRestartDelayMs by remember { mutableLongStateOf(40L) }
    var micDeniedNeedsSettings by remember {
        mutableStateOf(PermissionPrefs.isMicPermanentlyDenied(context))
    }
    var showRecentReply by remember { mutableStateOf(false) }

    var localActing by remember { mutableStateOf(false) }
    var actingTick by remember { mutableIntStateOf(0) }
    var baselineMessageId by remember { mutableStateOf(chatState.messages.lastOrNull()?.id ?: 0L) }
    var permsSnapshot by remember { mutableStateOf(PermissionHub.snapshot(context)) }
    var showRecentSheet by remember { mutableStateOf(false) }

    var lastManualOrWakeElapsedMs by remember { mutableLongStateOf(0L) }
    var tapReactPose by remember { mutableStateOf<ReetPose?>(null) }
    var tapReactSeq by remember { mutableIntStateOf(0) }

    var localHandledAutoListenSeq by remember { mutableIntStateOf(handledAutoListenSeq) }
    var handledStopBusSeq by remember { mutableIntStateOf(stopBusSeq) }
    var showJarvisIntro by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(settings.jarvisModeEnabled, pendingJarvisIntro) {
        if (!settings.jarvisModeEnabled) {
            showJarvisIntro = false
        } else if (pendingJarvisIntro) {
            // Play the cinematic tunnel intro once per real Jarvis Mode activation.
            showJarvisIntro = true
        }
    }

    val latestSettings by rememberUpdatedState(settings)
    val latestChatState by rememberUpdatedState(chatState)

    fun toast(message: String) {
        if (message.isBlank()) return
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
    }

    fun isRingerSilent(): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return am.ringerMode == AudioManager.RINGER_MODE_SILENT
    }

    fun refreshPermissions() {
        val snap = PermissionHub.snapshot(context)
        permsSnapshot = snap
        if (snap.micGranted) {
            micDeniedNeedsSettings = false
            PermissionPrefs.clearMicDenial(context)
        } else if (PermissionPrefs.isMicPermanentlyDenied(context)) {
            micDeniedNeedsSettings = true
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
                keyCheckSeq += 1
                hudWakeStandbyPaused = false
            }
            if (event == Lifecycle.Event.ON_STOP) {
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                if (lastManualOrWakeElapsedMs > 0L || continuousVoiceMode) {
                    com.reet.reetu2.phone.ReetForegroundTurnBus.touchWakeGrace(nowElapsed)
                }
                continuousVoiceMode = false
                startPending = false
                speech.stop()
                // Preserve an active Gemini Live session when automation launches another app or
                // the floating companion service takes over background audio routing.
                val keepLiveAcrossAppSwitch = chatViewModel.geminiLiveState.value.phase.let {
                    it != GeminiLivePhase.DISCONNECTED && it != GeminiLivePhase.ERROR
                } && (localActing || latestChatState.isStreaming || latestSettings.floatingPetEnabled)
                if (!keepLiveAcrossAppSwitch) {
                    chatViewModel.stopGeminiLive()
                    VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                }
                listening = false
                transcribing = false
                localActing = false
                rmsLevel = 0f
                OrbCaptionBus.finalizeUtterance()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        chatViewModel.refreshFromSettings()
        chatViewModel.warmUpVoiceEngine()
        refreshPermissions()
    }

    LaunchedEffect(chatState.banner) {
        val banner = chatState.banner ?: return@LaunchedEffect
        toast(banner)
        chatViewModel.dismissBanner()
    }

    LaunchedEffect(tapReactSeq) {
        if (tapReactSeq > 0) {
            delay(1_400L)
            tapReactPose = null
        }
    }

    fun dispatchCommand(rawText: String, wokenAgent: AgentId? = null) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        showRecentReply = true
        val busy = latestChatState.isStreaming || latestChatState.requestInFlight
        if (VoiceInterruptPolicy.isExplicitStopCommand(clean)) {
            localActing = false
        } else if (!busy) {
            localActing = false
            baselineMessageId = latestChatState.messages.lastOrNull()?.id ?: 0L
            val direct = PhoneActionProtocol.matchDirectCommand(clean)
            if (direct != null) {
                localActing = true
                actingTick += 1
            }
        }
        // Busy-state utterances are queued/steered by ChatViewModel; only explicit stop/cancel interrupts.
        chatViewModel.sendVoiceCommand(clean, wokenAgent = wokenAgent)
    }

    fun startSpeechNow() {
        if (listening || transcribing || startPending || speech.isBusyOrStarting()) return
        if (!speech.isAvailable()) {
            startPending = false
            localActing = false
            toast(SpeechInput.UNAVAILABLE_MESSAGE)
            return
        }
        startPending = true
        listening = false
        transcribing = false
        rmsLevel = 0f
        chatViewModel.stopSpeaking()
        chatViewModel.warmUpVoiceEngine()
        speech.start(latestSettings.speechLanguage)
    }

    fun startActiveVoiceCapture() {
        if (liveKeyPendingLatest) {
            startPending = false
            return
        }
        if (useGeminiLiveDuplexLatest) {
            startPending = false
            speech.stop()
            listening = false
            transcribing = false
            rmsLevel = 0f
            chatViewModel.startGeminiLive()
        } else {
            startSpeechNow()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        PermissionPrefs.markMicAsked(context)
        refreshPermissions()
        if (granted) {
            micDeniedNeedsSettings = false
            PermissionPrefs.clearMicDenial(context)
            lastManualOrWakeElapsedMs = SystemClock.elapsedRealtime()
            continuousVoiceMode = !useGeminiLiveDuplexLatest && speech.isSilentVadCapable()
            VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = true)
            startActiveVoiceCapture()
        } else {
            VoiceSessionBus.publish(VoiceSessionState.PAUSED, sessionActive = false)
            val activity = context as? Activity
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            val permanentlyDenied = !canAskAgain
            PermissionPrefs.setMicPermanentlyDenied(context, permanentlyDenied)
            micDeniedNeedsSettings = permanentlyDenied
            if (permanentlyDenied) {
                toast("Microphone permission blocked hai — Permissions Center me allow karein.")
                onOpenPermissions()
            } else {
                toast("Microphone permission chahiye sunne ke liye.")
            }
        }
    }

    fun beginListeningOrRequestMic() {
        if (liveKeyPendingLatest) {
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            PermissionPrefs.clearMicDenial(context)
            micDeniedNeedsSettings = false
            startActiveVoiceCapture()
        } else if (micDeniedNeedsSettings || PermissionPrefs.isMicPermanentlyDenied(context)) {
            micDeniedNeedsSettings = true
            toast("Microphone permission blocked hai — Permissions Center me allow karein.")
            onOpenPermissions()
        } else {
            PermissionPrefs.markMicAsked(context)
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(speech) {
        speech.onPartial = { partial ->
            val currentSettings = latestSettings
            val nowElapsed = SystemClock.elapsedRealtime()
            val inGrace = lastManualOrWakeElapsedMs > 0L &&
                (nowElapsed - lastManualOrWakeElapsedMs) <= WAKE_GRACE_WINDOW_MS
            val shouldPublish = !currentSettings.wakeWordEnabled ||
                inGrace ||
                WakeWordMatcher.extractCommandAfterWakeWord(
                    partial,
                    currentSettings.customWakeWord,
                ).matched
            if (shouldPublish) {
                OrbCaptionBus.publishUtterance(partial, final = false)
            }
        }
        speech.onListeningChanged = { active ->
            listening = active
            if (active) {
                startPending = false
                transcribing = false
            }
            if (!active) rmsLevel = 0f
        }
        speech.onTranscribing = { active ->
            transcribing = active
            if (active) {
                startPending = false
                listening = false
                rmsLevel = 0f
            }
        }
        speech.onRmsChanged = { rmsLevel = it }
        speech.onFinal = { finalText ->
            startPending = false
            listening = false
            transcribing = false
            rmsLevel = 0f

            val currentSettings = latestSettings
            val nowElapsed = SystemClock.elapsedRealtime()
            val inGrace = lastManualOrWakeElapsedMs > 0L &&
                (nowElapsed - lastManualOrWakeElapsedMs) <= WAKE_GRACE_WINDOW_MS
            val wake = WakeWordMatcher.processTranscript(
                transcript = finalText,
                wakeWordEnabled = currentSettings.wakeWordEnabled,
                customWakeWord = currentSettings.customWakeWord,
                inActiveGraceWindow = inGrace,
            )

            when {
                !wake.matched -> {
                    val wakeLabel = currentSettings.customWakeWord.trim().ifBlank { "Reet" }
                    if (speech.isSilentVadCapable() && !hudWakeStandbyPaused) {
                        continuousVoiceMode = true
                        vadRestartDelayMs = 40L
                        vadRestartTick += 1
                    } else {
                        continuousVoiceMode = false
                        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                        OrbCaptionBus.publishStatus("Bolo \"Hey $wakeLabel\" ya \"Hey Jarvis\"...")
                    }
                }
                wake.strippedCommand.isBlank() -> {
                    val woken = wake.detectedAgent
                    lastManualOrWakeElapsedMs = nowElapsed
                    com.reet.reetu2.phone.ReetForegroundTurnBus.touchWakeGrace(nowElapsed)
                    if (useGeminiLiveDuplexLatest) {
                        continuousVoiceMode = false
                        scope.launch {
                            woken?.let { chatViewModel.switchAgentFromWakeWord(it) }
                            speech.stop()
                            chatViewModel.startGeminiLive()
                        }
                    } else {
                        continuousVoiceMode = speech.isSilentVadCapable()
                        VoiceSessionBus.publish(
                            if (continuousVoiceMode) VoiceSessionState.LISTENING_AGAIN else VoiceSessionState.STOPPED,
                            sessionActive = continuousVoiceMode,
                        )
                        scope.launch {
                            woken?.let { chatViewModel.switchAgentFromWakeWord(it) }
                            val isJarvis = (woken ?: currentSettings.activeAgent) == AgentId.JARVIS
                            val greet = if (isJarvis) {
                                "Yes, Jarvis listening."
                            } else {
                                val pet = currentSettings.petNameForUser.trim().ifBlank { "Babyyy" }
                                "Haan $pet, bolo!"
                            }
                            OrbCaptionBus.publishReply(greet, streaming = false)
                            chatViewModel.speakMessage(
                                Message(
                                    conversationId = 0L,
                                    role = MessageRole.ASSISTANT,
                                    content = greet,
                                ),
                            )
                        }
                    }
                }
                else -> {
                    lastManualOrWakeElapsedMs = nowElapsed
                    com.reet.reetu2.phone.ReetForegroundTurnBus.touchWakeGrace(nowElapsed)
                    OrbCaptionBus.publishUtterance(wake.strippedCommand, final = true)
                    if (useGeminiLiveDuplexLatest && !VoiceInterruptPolicy.isExplicitStopCommand(wake.strippedCommand)) {
                        continuousVoiceMode = false
                        val woken = wake.detectedAgent
                        scope.launch {
                            woken?.let { chatViewModel.switchAgentFromWakeWord(it) }
                            speech.stop()
                            OrbCaptionBus.beginTurn(wake.strippedCommand)
                            chatViewModel.startGeminiLive(initialPrompt = wake.strippedCommand)
                        }
                    } else {
                        dispatchCommand(wake.strippedCommand, wokenAgent = wake.detectedAgent)
                    }
                }
            }
        }
        speech.onErrorCode = { code, err ->
            startPending = false
            listening = false
            transcribing = false
            rmsLevel = 0f
            localActing = false
            OrbCaptionBus.finalizeUtterance()
            when {
                ContinuousListeningPolicy.isFatalStopError(code) -> {
                    continuousVoiceMode = false
                    VoiceSessionBus.publish(VoiceSessionState.PAUSED, sessionActive = false)
                    toast(
                        if (err.contains("permission", ignoreCase = true)) {
                            ContinuousListeningPolicy.PERMISSION_REQUIRED_MESSAGE
                        } else {
                            err
                        },
                    )
                    if (err.contains("permission", ignoreCase = true)) onOpenPermissions()
                }
                ContinuousListeningPolicy.isFastRestartError(code) -> {
                    if (speech.isSilentVadCapable() && !hudWakeStandbyPaused && continuousVoiceMode) {
                        vadRestartDelayMs = 40L
                        vadRestartTick += 1
                    } else {
                        continuousVoiceMode = false
                        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                        OrbCaptionBus.publishStatus("Sunai nahi diya — dubara bolein.")
                    }
                }
                else -> {
                    if (err.isNotBlank()) {
                        OrbCaptionBus.publishStatus(err)
                    }
                    if (speech.isSilentVadCapable() && !hudWakeStandbyPaused && continuousVoiceMode) {
                        vadRestartDelayMs = 1_500L
                        vadRestartTick += 1
                    } else {
                        continuousVoiceMode = false
                        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                        toast(err)
                        if (!isRingerSilent()) {
                            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                        }
                    }
                }
            }
        }
        onDispose {
            speech.destroy()
            val current = latestChatState
            if (!current.isStreaming && !current.speaking) {
                ReetuOrbStateBus.publish(OrbState.IDLE)
            }
        }
    }

    // Refresh the 20s wake-word grace window whenever a reply/action turn completes.
    var wasBusyForGrace by remember { mutableStateOf(false) }
    val isBusyForGrace = chatState.isStreaming ||
        chatState.requestInFlight ||
        chatState.speaking ||
        chatState.speechPending ||
        localActing
    LaunchedEffect(isBusyForGrace) {
        if (wasBusyForGrace && !isBusyForGrace) {
            val nowElapsed = SystemClock.elapsedRealtime()
            lastManualOrWakeElapsedMs = nowElapsed
            com.reet.reetu2.phone.ReetForegroundTurnBus.touchWakeGrace(nowElapsed)
        }
        wasBusyForGrace = isBusyForGrace
    }

    // Auto-start listening when triggered from Quick Settings tile or Floating Orb.
    // Consumption is hoisted to the activity shell so Back/rotation never replays it.
    val effectiveHandledAutoListenSeq = maxOf(handledAutoListenSeq, localHandledAutoListenSeq)
    LaunchedEffect(autoListenTriggerSeq, effectiveHandledAutoListenSeq, hasGeminiKey) {
        if (autoListenTriggerSeq > effectiveHandledAutoListenSeq) {
            if (liveKeyPendingLatest) return@LaunchedEffect
            localHandledAutoListenSeq = autoListenTriggerSeq
            onAutoListenConsumed?.invoke(autoListenTriggerSeq)
            hudWakeStandbyPaused = false
            lastManualOrWakeElapsedMs = SystemClock.elapsedRealtime()
            continuousVoiceMode = !useGeminiLiveDuplexLatest && speech.isSilentVadCapable()
            beginListeningOrRequestMic()
        }
    }

    // Start-watchdog: recovers cleanly if recognition stalls before onReadyForSpeech().
    LaunchedEffect(startPending) {
        if (!startPending) return@LaunchedEffect
        delay(4_500L)
        if (startPending && !listening && !transcribing) {
            startPending = false
            speech.stop()
            if (speech.isSilentVadCapable() && !hudWakeStandbyPaused && continuousVoiceMode) {
                vadRestartDelayMs = 600L
                vadRestartTick += 1
            } else {
                continuousVoiceMode = false
                VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
            }
        }
    }

    // Silent AudioRecord VAD standby (only when Gemini or Groq STT credentials exist -> zero SpeechRecognizer loops & zero chimes).
    LaunchedEffect(
        settings.wakeWordEnabled,
        permsSnapshot.micGranted,
        hudWakeStandbyPaused,
        liveState.phase,
        silentVadReady,
    ) {
        val liveActiveNow = liveState.phase != GeminiLivePhase.DISCONNECTED &&
            liveState.phase != GeminiLivePhase.ERROR
        if (silentVadReady &&
            settings.wakeWordEnabled &&
            permsSnapshot.micGranted &&
            !hudWakeStandbyPaused &&
            !liveActiveNow &&
            !continuousVoiceMode
        ) {
            continuousVoiceMode = true
        } else if (!silentVadReady && continuousVoiceMode) {
            continuousVoiceMode = false
        }
    }

    // Re-arm silent AudioRecord VAD smoothly when idle, never opening system SpeechRecognizer on a loop.
    var prevSpeakingForVad by remember { mutableStateOf(false) }
    LaunchedEffect(
        continuousVoiceMode,
        silentVadReady,
        settings.wakeWordEnabled,
        useGeminiLiveDuplex,
        liveState.phase,
        vadRestartTick,
        listening,
        transcribing,
        startPending,
        chatState.speaking,
        chatState.speechPending,
    ) {
        if (!continuousVoiceMode || !silentVadReady) return@LaunchedEffect
        val allowWakeStandby = !useGeminiLiveDuplex || settings.wakeWordEnabled
        if (!allowWakeStandby) return@LaunchedEffect
        if (chatViewModel.isLiveStarting()) return@LaunchedEffect
        if (liveState.phase != GeminiLivePhase.DISCONNECTED && liveState.phase != GeminiLivePhase.ERROR) return@LaunchedEffect
        if (chatState.speaking || chatState.speechPending) {
            prevSpeakingForVad = true
            if (listening || transcribing || startPending || speech.isBusyOrStarting()) {
                startPending = false
                speech.stop()
                listening = false
                transcribing = false
                rmsLevel = 0f
            }
            return@LaunchedEffect
        }
        val extraEchoSettleMs = if (prevSpeakingForVad) 220L else 0L
        prevSpeakingForVad = false
        if (listening || transcribing || startPending || speech.isBusyOrStarting()) return@LaunchedEffect
        delay(maxOf(vadRestartDelayMs, extraEchoSettleMs))
        vadRestartDelayMs = 40L
        if (continuousVoiceMode && silentVadReady && !hudWakeStandbyPaused &&
            !chatViewModel.isLiveStarting() &&
            !listening && !transcribing && !startPending && !speech.isBusyOrStarting() &&
            !chatState.speaking && !chatState.speechPending
        ) {
            startSpeechNow()
        }
    }

    LaunchedEffect(stopBusSeq) {
        if (stopBusSeq > handledStopBusSeq) {
            handledStopBusSeq = stopBusSeq
            hudWakeStandbyPaused = true
            continuousVoiceMode = false
            startPending = false
            speech.stop()
            chatViewModel.stopGeminiLive()
            listening = false
            transcribing = false
            rmsLevel = 0f
            chatViewModel.stopSpeaking()
            chatViewModel.stop()
            localActing = false
            OrbCaptionBus.publishStatus("Ruk gaya.")
        }
    }

    // End fast-path localActing cleanly once a new assistant message lands, streaming/confirm takes over,
    // or a generous safety cap elapses (no premature 1.2s drop).
    val latestAssistant = chatState.messages.lastOrNull { it.role == MessageRole.ASSISTANT }
    LaunchedEffect(
        localActing,
        latestAssistant?.id,
        chatState.isStreaming,
        chatState.pendingConfirmation?.createdAtMs,
    ) {
        if (!localActing) return@LaunchedEffect
        if (chatState.isStreaming || chatState.pendingConfirmation != null) {
            localActing = false
        } else if (latestAssistant != null && latestAssistant.id > baselineMessageId) {
            delay(280L)
            localActing = false
        } else {
            delay(15_000L)
            localActing = false
        }
    }

    LaunchedEffect(chatState.isStreaming, chatState.currentActionSteps.size) {
        if (chatState.isStreaming && chatState.currentActionSteps.isNotEmpty()) {
            actingTick += 1
        }
    }

    // Inspect new assistant replies for permission blockers & subtle haptic confirmation.
    LaunchedEffect(latestAssistant?.id, latestAssistant?.content, latestAssistant?.isError) {
        if (!showRecentReply || latestAssistant == null || latestAssistant.id <= baselineMessageId) return@LaunchedEffect
        val text = latestAssistant.content
        if (text.isBlank()) return@LaunchedEffect
        val mentionsPerm = text.contains("Accessibility", ignoreCase = true) ||
            text.contains("permission", ignoreCase = true) ||
            text.contains("Modify system settings", ignoreCase = true) ||
            text.contains("Do Not Disturb", ignoreCase = true) ||
            text.contains("Device Admin", ignoreCase = true)
        if ((latestAssistant.isError || text.startsWith("⚠")) && mentionsPerm) {
            toast("Is command ke liye device permission chahiye.")
            if (!isRingerSilent()) {
                view.performHapticFeedback(HapticFeedbackConstants.REJECT)
            }
        } else if (!chatState.isStreaming && (text.startsWith("✓") || !latestAssistant.isError)) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
    }

    val streamingPreview = if (chatState.isStreaming) {
        chatState.messages.firstOrNull { it.id == chatState.streamingMessageId }?.content.orEmpty()
    } else {
        ""
    }
    val liveStep = if (chatState.isStreaming) chatState.currentActionSteps.lastOrNull() else null
    val liveStepLabel = liveStep?.let { step -> step.title.ifBlank { step.message } }.orEmpty()
    val baseOrbState = reduceOrbState(
        listening = listening && !transcribing,
        speaking = chatState.speaking,
        isStreaming = chatState.isStreaming,
        localActing = localActing,
        streamingPreview = streamingPreview,
        transcribing = transcribing,
        hasLiveSteps = chatState.isStreaming && chatState.currentActionSteps.isNotEmpty(),
        currentStepLabel = liveStepLabel,
        speechPending = chatState.speechPending,
        requestInFlight = chatState.requestInFlight,
        analyzingScreen = chatState.analyzingScreen ||
            visionState.status == ScreenVisionStatus.PROTECTED_SCREEN,
        recentOutcomeSuccess = chatState.recentOutcomeSuccess,
    )
    val liveSessionActive = liveState.phase != GeminiLivePhase.DISCONNECTED &&
        liveState.phase != GeminiLivePhase.ERROR
    val orbState = when (liveState.phase) {
        GeminiLivePhase.CONNECTING, GeminiLivePhase.THINKING -> OrbState.THINKING
        GeminiLivePhase.LISTENING -> OrbState.LISTENING
        GeminiLivePhase.SPEAKING -> OrbState.SPEAKING
        GeminiLivePhase.ERROR -> if (chatState.isStreaming || chatState.requestInFlight) baseOrbState else OrbState.ERROR
        GeminiLivePhase.DISCONNECTED -> baseOrbState
    }
    val effectiveRms = if (liveState.phase == GeminiLivePhase.LISTENING) liveState.micRms else rmsLevel

    LaunchedEffect(orbState) {
        ReetuOrbStateBus.publish(orbState)
    }

    fun handlePrimaryOrbOrMicTap() {
        if (latestSettings.vibrateOnTap) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        if (liveKeyPendingLatest) {
            toast("Gemini key check ho raha hai — ek second...")
            return
        }
        if (liveSessionActive) {
            startPending = false
            chatViewModel.stopGeminiLive()
            VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
            OrbCaptionBus.clear()
            return
        }
        when (orbState) {
            OrbState.IDLE, OrbState.SUCCESS, OrbState.ERROR -> {
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                hudWakeStandbyPaused = false
                val tapElapsed = SystemClock.elapsedRealtime()
                lastManualOrWakeElapsedMs = tapElapsed
                com.reet.reetu2.phone.ReetForegroundTurnBus.touchWakeGrace(tapElapsed)
                continuousVoiceMode = !useGeminiLiveDuplexLatest && speech.isSilentVadCapable()
                if (!useGeminiLiveDuplexLatest && hasMic && speech.isAvailable()) {
                    VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = true)
                }
                beginListeningOrRequestMic()
            }
            OrbState.LISTENING -> {
                hudWakeStandbyPaused = true
                continuousVoiceMode = false
                startPending = false
                VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                speech.stop()
                listening = false
                transcribing = false
                rmsLevel = 0f
                localActing = false
                OrbCaptionBus.clear()
            }
            OrbState.SPEAKING -> {
                chatViewModel.stopSpeaking()
                if (latestSettings.voiceBargeInEnabled) {
                    val hasMic = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    hudWakeStandbyPaused = false
                    lastManualOrWakeElapsedMs = SystemClock.elapsedRealtime()
                    continuousVoiceMode = !useGeminiLiveDuplexLatest && speech.isSilentVadCapable()
                    if (hasMic && speech.isAvailable()) {
                        VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = true)
                    }
                    beginListeningOrRequestMic()
                } else {
                    continuousVoiceMode = false
                }
            }
            OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING -> {
                hudWakeStandbyPaused = true
                continuousVoiceMode = false
                startPending = false
                VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                speech.stop()
                listening = false
                transcribing = false
                rmsLevel = 0f
                chatViewModel.stop()
                localActing = false
                OrbCaptionBus.publishStatus("Ruk gaya.")
            }
        }
    }

    fun toggleFloatingReet() {
        if (!Settings.canDrawOverlays(context)) {
            toast("Floating Reet dikhane ke liye 'Display over other apps' allow karein.")
            PermissionHub.openOverlaySettings(context)
            return
        }
        val next = !latestSettings.floatingPetEnabled
        scope.launch {
            app.settingsRepository.setFloatingPetEnabled(next)
            ReetFloatingPetService.sync(context, next)
            toast(if (next) "Reet floating companion active!" else "Reet floating companion stopped.")
        }
    }

    val isAgentBusy = orbState == OrbState.LISTENING ||
        orbState == OrbState.THINKING ||
        orbState == OrbState.ANALYZING_SCREEN ||
        orbState == OrbState.ACTING ||
        orbState == OrbState.SPEAKING

    val wordmarkAccent = if (ReetuColors.isPinkTheme) ReetuColors.accent else ReetuColors.energyGold
    val idleClock = rememberReetIdleTick(
        settings = settings,
        active = settings.companionVisualMode == CompanionVisualMode.KITTEN_STICKER && orbState == OrbState.IDLE,
    )
    val modelLabel = chatState.lastProviderLabel.ifBlank {
        chatState.activeModel?.label ?: settings.activeModelKey
    }
    val autoReady = permsSnapshot.accessibilityOn && permsSnapshot.overlayGranted
    val captionActive = OrbCaptionPolicy.keepsAlive(
        caption = captionState,
        orbState = orbState,
        transcribing = transcribing,
        awaitingReply = chatState.requestInFlight || chatState.speechPending,
    )

    val onStopListeningOnly: () -> Unit = {
        hudWakeStandbyPaused = true
        continuousVoiceMode = false
        startPending = false
        speech.stop()
        chatViewModel.stopGeminiLive()
        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
        listening = false
        transcribing = false
        localActing = false
        rmsLevel = 0f
    }

    val onStopAgentAll: () -> Unit = {
        startPending = false
        speech.stop()
        chatViewModel.stopGeminiLive()
        listening = false
        transcribing = false
        rmsLevel = 0f
        chatViewModel.stopSpeaking()
        chatViewModel.stop()
        localActing = false
        OrbCaptionBus.publishStatus("Ruk gaya.")
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        when {
            settings.hudDashboardMode == HudDashboardMode.JARVIS_DASHBOARD || settings.jarvisModeEnabled -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    ReetJarvisDashboard(
                        settings = settings,
                        orbState = orbState,
                        rmsLevel = effectiveRms,
                        actingStepTick = actingTick,
                        modelLabel = modelLabel,
                        conversationCount = chatState.conversations.size,
                        usageSummary = chatState.usageSummary,
                        geminiPoolSummary = geminiPoolSummary,
                        onToggleAutoAgent = chatViewModel::setAutoAgentSwitch,
                        visionStatus = visionState.status,
                        visionSharingActive = visionState.isSharingActive,
                        perms = permsSnapshot,
                        isAgentBusy = isAgentBusy,
                        caption = captionState,
                        captionActive = captionActive,
                        queuedVoice = queuedVoice,
                        onPrimaryOrbOrMicTap = ::handlePrimaryOrbOrMicTap,
                        onRunPrompt = ::dispatchCommand,
                        onOpenChat = {
                            onStopListeningOnly()
                            onOpenChat()
                        },
                        onShowRecent = { showRecentSheet = true },
                        onOpenSettings = {
                            onStopListeningOnly()
                            onOpenSettings()
                        },
                        onOpenAccount = {
                            onStopListeningOnly()
                            onOpenAccount()
                        },
                        onOpenProviders = {
                            onStopListeningOnly()
                            onOpenProviders()
                        },
                        onToggleVision = {
                            when (visionState.status) {
                                ScreenVisionStatus.CAPTURING -> ScreenVisionBus.requestPause(context)
                                ScreenVisionStatus.PAUSED -> ScreenVisionBus.requestResume(context)
                                ScreenVisionStatus.STOPPED, ScreenVisionStatus.ERROR -> ScreenVisionBus.requestStart(context)
                                else -> Unit
                            }
                        },
                        onStopVision = { ScreenVisionBus.requestStop(context) },
                        onOpenPermissions = {
                            onStopListeningOnly()
                            onOpenPermissions()
                        },
                        onStopAgent = onStopAgentAll,
                        onOpenMemory = {
                            onStopListeningOnly()
                            onOpenMemory()
                        },
                        onOpenExplore = {
                            onStopListeningOnly()
                            onOpenExplore()
                        },
                        onOpenProjects = {
                            onStopListeningOnly()
                            onOpenProjects()
                        },
                        onOpenLibrary = {
                            onStopListeningOnly()
                            onOpenLibrary()
                        },
                        onOpenImageGen = {
                            onStopListeningOnly()
                            onOpenImageGen()
                        },
                        onToggleFloatingOrb = ::toggleFloatingReet,
                        onClearQueue = chatViewModel::clearQueuedVoiceCommands,
                        onCycleOrientation = { next: DashboardOrientation ->
                            scope.launch {
                                app.settingsRepository.setDashboardOrientation(next)
                            }
                        },
                        onSwitchAgent = chatViewModel::switchAgent,
                        onSelectAgentMode = chatViewModel::setAgentMode,
                        onPersistGmailEmail = { email ->
                            app.settingsRepository.update { it.copy(gmailConnectedEmail = email) }
                        },
                        onRefreshPermissions = ::refreshPermissions,
                        onToast = ::toast,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (showJarvisIntro) {
                        JarvisTunnelIntro(
                            modifier = Modifier.fillMaxSize(),
                            onFinished = {
                                showJarvisIntro = false
                                onJarvisIntroConsumed()
                            },
                        )
                    }
                }
            }
            settings.companionVisualMode == CompanionVisualMode.KITTEN_STICKER -> {
            val stickerSize = minOf(maxWidth * 0.62f, maxHeight * 0.34f).coerceIn(150.dp, 260.dp)
            val hourOfDay = remember(idleClock.bubbleStep, orbState) {
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            }
            val currentPose = ReetThoughtBubbleEngine.poseFor(
                orbState = orbState,
                tapReactPose = tapReactPose,
                idleStep = idleClock.poseStep,
                settings = settings,
            )
            val bubbleText = ReetThoughtBubbleEngine.resolveBubbleText(
                pose = currentPose,
                orbState = orbState,
                hourOfDay = hourOfDay,
                cycleStep = idleClock.bubbleStep,
                settings = settings,
                liveUtterance = captionState.utterance,
                liveReply = captionState.reply,
                liveStatus = captionState.status,
            )

            Column(modifier = Modifier.fillMaxSize()) {
                HudHeader(
                    wordmarkAccent = wordmarkAccent,
                    conversationCount = chatState.conversations.size,
                    orbState = orbState,
                    modelLabel = modelLabel,
                    visionStatus = visionState.status,
                    visionSharingActive = visionState.isSharingActive,
                    autoReady = autoReady,
                    isAgentBusy = isAgentBusy,
                    onOpenChat = {
                        onStopListeningOnly()
                        onOpenChat()
                    },
                    onShowRecent = { showRecentSheet = true },
                    onOpenActivityLog = {
                        onStopListeningOnly()
                        onOpenActivityLog()
                    },
                    onOpenSettings = {
                        onStopListeningOnly()
                        onOpenSettings()
                    },
                    onOpenProviders = {
                        onStopListeningOnly()
                        onOpenProviders()
                    },
                    onToggleVision = {
                        when (visionState.status) {
                            ScreenVisionStatus.CAPTURING -> ScreenVisionBus.requestPause(context)
                            ScreenVisionStatus.PAUSED -> ScreenVisionBus.requestResume(context)
                            ScreenVisionStatus.STOPPED, ScreenVisionStatus.ERROR -> ScreenVisionBus.requestStart(context)
                            else -> Unit
                        }
                    },
                    onStopVision = { ScreenVisionBus.requestStop(context) },
                    onOpenPermissions = {
                        onStopListeningOnly()
                        onOpenPermissions()
                    },
                    onStopAgent = onStopAgentAll,
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ReetStickerCharacter(
                            pose = currentPose,
                            orbState = orbState,
                            settings = settings,
                            rmsLevel = effectiveRms,
                            bubbleText = bubbleText,
                            showBubble = settings.thoughtBubbleEnabled,
                            characterSize = stickerSize,
                            onTap = {
                                tapReactPose = if (tapReactSeq % 2 == 0) {
                                    ReetPose.HAPPY_JUMP
                                } else {
                                    ReetPose.WINK_WAVE
                                }
                                tapReactSeq += 1
                                handlePrimaryOrbOrMicTap()
                            },
                        )

                        // Quick-action row: Start/Stop Reet, Talk to Reet, Settings
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            val petRunning = settings.floatingPetEnabled
                            Button(
                                onClick = ::toggleFloatingReet,
                                shape = RoundedCornerShape(ReetuRadius.pill),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (petRunning) ReetuColors.surface2 else ReetuColors.accent,
                                    contentColor = if (petRunning) ReetuColors.danger else ReetuColors.accentInk,
                                ),
                                border = if (petRunning) BorderStroke(1.dp, ReetuColors.danger.copy(alpha = 0.45f)) else null,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.sizeIn(minHeight = 42.dp),
                            ) {
                                Icon(
                                    imageVector = if (petRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (petRunning) "Stop Reet" else "Start Reet",
                                    style = type.label,
                                )
                            }

                            Button(
                                onClick = ::handlePrimaryOrbOrMicTap,
                                shape = RoundedCornerShape(ReetuRadius.pill),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (listening) ReetuColors.accentSoft else ReetuColors.accent,
                                    contentColor = if (listening) ReetuColors.accent else ReetuColors.accentInk,
                                ),
                                border = if (listening) BorderStroke(1.dp, ReetuColors.accent) else null,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.sizeIn(minHeight = 42.dp),
                            ) {
                                Icon(
                                    imageVector = if (listening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when (orbState) {
                                        OrbState.LISTENING -> "Stop Talk"
                                        OrbState.SPEAKING -> "Interrupt"
                                        else -> "Talk to Reet"
                                    },
                                    style = type.label,
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    onStopListeningOnly()
                                    onOpenSettings()
                                },
                                shape = RoundedCornerShape(ReetuRadius.pill),
                                border = BorderStroke(1.dp, ReetuColors.hairline),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = ReetuColors.surface1.copy(alpha = 0.94f),
                                    contentColor = ReetuColors.textPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.sizeIn(minHeight = 42.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Settings", style = type.label)
                            }
                        }

                        // Permission Status summary pill (Overlay · Accessibility · Mic · Notifications)
                        HudPermissionSummaryPill(
                            overlayGranted = permsSnapshot.overlayGranted,
                            accessibilityGranted = permsSnapshot.accessibilityOn,
                            micGranted = permsSnapshot.micGranted,
                            notificationsGranted = permsSnapshot.notificationsGranted,
                            onClick = {
                                onStopListeningOnly()
                                onOpenPermissions()
                            },
                        )
                    }
                }

                HudBottomDock(
                    caption = captionState,
                    captionActive = captionActive,
                    queuedVoice = queuedVoice,
                    onClearQueue = chatViewModel::clearQueuedVoiceCommands,
                    orbState = orbState,
                    onPrimaryMicTap = ::handlePrimaryOrbOrMicTap,
                    onOpenChat = {
                        onStopListeningOnly()
                        onOpenChat()
                    },
                    onOpenMemory = {
                        onStopListeningOnly()
                        onOpenMemory()
                    },
                    onOpenPermissions = {
                        onStopListeningOnly()
                        onOpenPermissions()
                    },
                    onOpenPrivacy = {
                        onStopListeningOnly()
                        onOpenPrivacy()
                    },
                )
            }
        } else -> {
            val coreSize = minOf(maxWidth - 40.dp, maxHeight * 0.56f)
                .coerceAtLeast(140.dp)
                .coerceAtMost(480.dp)
            ReetuOrb(
                state = orbState,
                modifier = Modifier.align(Alignment.Center),
                orbSize = coreSize,
                rmsLevel = effectiveRms,
                actingStepTick = actingTick,
                onClick = ::handlePrimaryOrbOrMicTap,
            )
            Box(modifier = Modifier.align(Alignment.TopStart)) {
                HudHeader(
                    wordmarkAccent = wordmarkAccent,
                    conversationCount = chatState.conversations.size,
                    orbState = orbState,
                    modelLabel = modelLabel,
                    visionStatus = visionState.status,
                    visionSharingActive = visionState.isSharingActive,
                    autoReady = autoReady,
                    isAgentBusy = isAgentBusy,
                    onOpenChat = {
                        onStopListeningOnly()
                        onOpenChat()
                    },
                    onShowRecent = { showRecentSheet = true },
                    onOpenActivityLog = {
                        onStopListeningOnly()
                        onOpenActivityLog()
                    },
                    onOpenSettings = {
                        onStopListeningOnly()
                        onOpenSettings()
                    },
                    onOpenProviders = {
                        onStopListeningOnly()
                        onOpenProviders()
                    },
                    onToggleVision = {
                        when (visionState.status) {
                            ScreenVisionStatus.CAPTURING -> ScreenVisionBus.requestPause(context)
                            ScreenVisionStatus.PAUSED -> ScreenVisionBus.requestResume(context)
                            ScreenVisionStatus.STOPPED, ScreenVisionStatus.ERROR -> ScreenVisionBus.requestStart(context)
                            else -> Unit
                        }
                    },
                    onStopVision = { ScreenVisionBus.requestStop(context) },
                    onOpenPermissions = {
                        onStopListeningOnly()
                        onOpenPermissions()
                    },
                    onStopAgent = onStopAgentAll,
                )
            }
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                HudBottomDock(
                    caption = captionState,
                    captionActive = captionActive,
                    queuedVoice = queuedVoice,
                    onClearQueue = chatViewModel::clearQueuedVoiceCommands,
                    orbState = orbState,
                    onPrimaryMicTap = ::handlePrimaryOrbOrMicTap,
                    onOpenChat = {
                        onStopListeningOnly()
                        onOpenChat()
                    },
                    onOpenMemory = {
                        onStopListeningOnly()
                        onOpenMemory()
                    },
                    onOpenPermissions = {
                        onStopListeningOnly()
                        onOpenPermissions()
                    },
                    onOpenPrivacy = {
                        onStopListeningOnly()
                        onOpenPrivacy()
                    },
                )
            }
        }
        }
    }

    if (showRecentSheet) {
        ModalBottomSheet(
            onDismissRequest = { showRecentSheet = false },
            containerColor = ReetuColors.surface1,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Recent conversations",
                        style = type.section,
                        color = ReetuColors.textPrimary,
                    )
                    TextButton(
                        onClick = {
                            showRecentSheet = false
                            onStopListeningOnly()
                            onOpenChat()
                        },
                    ) {
                        Text("Open full chat", style = type.label, color = ReetuColors.accent)
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                chatState.conversations.take(6).forEach { convo ->
                    Surface(
                        onClick = {
                            showRecentSheet = false
                            onStopListeningOnly()
                            onOpenConversation(convo.id)
                        },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        color = ReetuColors.surface2,
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = convo.title.ifBlank { "Conversation" },
                            style = type.bodySmall,
                            color = ReetuColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    chatState.pendingConfirmation?.let { pending ->
        key(pending.createdAtMs) {
            var confirmed by remember(pending.createdAtMs) { mutableStateOf(false) }
            val remainingMillis = remember(pending.createdAtMs, pending.expiresAtMs) {
                (pending.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
            }
            if (remainingMillis <= 0L) {
                LaunchedEffect(pending.createdAtMs) {
                    chatViewModel.cancelPendingAction()
                }
            } else {
                val detailText = buildString {
                    if (pending.detail.isNotBlank()) {
                        append(pending.detail)
                        append("\n\n")
                    }
                    append("Haan/Nahi bol sakte ho ya buttons dabao")
                }
                ConfirmSheet(
                    title = pending.promptHinglish,
                    detail = detailText,
                    confirmLabel = "Haan, kar do",
                    cancelLabel = "Nahi",
                    autoCancelMillis = remainingMillis,
                    onDismiss = {
                        if (!confirmed) {
                            chatViewModel.cancelPendingAction()
                        }
                    },
                    onConfirm = {
                        confirmed = true
                        chatViewModel.confirmPendingAction()
                    },
                )
            }
        }
    }
}

@Composable
private fun HudHeader(
    wordmarkAccent: Color,
    conversationCount: Int,
    orbState: OrbState,
    modelLabel: String,
    visionStatus: ScreenVisionStatus,
    visionSharingActive: Boolean,
    autoReady: Boolean,
    isAgentBusy: Boolean,
    onOpenChat: () -> Unit,
    onShowRecent: () -> Unit,
    onOpenActivityLog: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProviders: () -> Unit,
    onToggleVision: () -> Unit,
    onStopVision: () -> Unit,
    onOpenPermissions: () -> Unit,
    onStopAgent: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ReetuSpacing.screenMarginHud,
                end = ReetuSpacing.screenMarginHud,
                top = ReetuSpacing.xs,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .sizeIn(
                        minWidth = ReetuSpacing.minTouchTarget,
                        minHeight = ReetuSpacing.minTouchTarget,
                    )
                    .clickable(role = Role.Button, onClick = onOpenChat)
                    .semantics { contentDescription = "Reet Ai, open chat" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Reet",
                    color = ReetuColors.textPrimary,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Ai",
                    color = wordmarkAccent,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                )
            }

            Spacer(Modifier.weight(1f))

            if (conversationCount > 0) {
                HudConsoleChip(
                    label = "Recent ($conversationCount)",
                    dotColor = wordmarkAccent,
                    onClick = onShowRecent,
                )
                Spacer(Modifier.width(6.dp))
            }

            IconButton(
                onClick = onOpenActivityLog,
                modifier = Modifier.sizeIn(
                    minWidth = ReetuSpacing.minTouchTarget,
                    minHeight = ReetuSpacing.minTouchTarget,
                ),
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = "Agent activity console",
                    tint = ReetuColors.textSecondary,
                    modifier = Modifier.size(21.dp),
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.sizeIn(
                    minWidth = ReetuSpacing.minTouchTarget,
                    minHeight = ReetuSpacing.minTouchTarget,
                ),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Open settings",
                    tint = ReetuColors.textPrimary,
                    modifier = Modifier.size(23.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (statusLabel, statusDot) = when (orbState) {
                OrbState.IDLE -> "Ready" to ReetuColors.textMuted
                OrbState.LISTENING -> "Listening" to wordmarkAccent
                OrbState.THINKING -> "Thinking" to ReetuColors.accent
                OrbState.ANALYZING_SCREEN -> "Reading screen" to wordmarkAccent
                OrbState.ACTING -> "Controlling phone" to ReetuColors.accent
                OrbState.SPEAKING -> "Speaking" to wordmarkAccent
                OrbState.SUCCESS -> "Verified" to ReetuColors.success
                OrbState.ERROR -> "Issue" to ReetuColors.danger
            }
            HudConsoleChip(
                label = statusLabel,
                dotColor = statusDot,
                onClick = onOpenActivityLog,
            )

            HudConsoleChip(
                label = modelLabel,
                dotColor = ReetuColors.success,
                onClick = onOpenProviders,
            )

            val (visionLabel, visionDot, visionBorder) = when (visionStatus) {
                ScreenVisionStatus.CAPTURING -> Triple("Vision LIVE", wordmarkAccent, wordmarkAccent.copy(alpha = 0.5f))
                ScreenVisionStatus.PAUSED -> Triple("Vision Paused", ReetuColors.warning, ReetuColors.warning.copy(alpha = 0.45f))
                ScreenVisionStatus.PROTECTED_SCREEN -> Triple("Protected", ReetuColors.warning, ReetuColors.warning.copy(alpha = 0.45f))
                ScreenVisionStatus.REQUESTING_PERMISSION -> Triple("Vision Consent…", ReetuColors.textSecondary, ReetuColors.hairline)
                else -> Triple("See Screen", ReetuColors.textMuted, ReetuColors.hairline)
            }
            HudConsoleChip(
                label = visionLabel,
                icon = Icons.Outlined.RemoveRedEye,
                dotColor = visionDot,
                borderColor = visionBorder,
                onClick = onToggleVision,
            )

            if (visionSharingActive) {
                HudConsoleChip(
                    label = "Stop Share",
                    icon = Icons.Outlined.Close,
                    dotColor = ReetuColors.danger,
                    borderColor = ReetuColors.danger.copy(alpha = 0.45f),
                    onClick = onStopVision,
                )
            }

            HudConsoleChip(
                label = if (autoReady) "Automation ON" else "Setup Access",
                icon = Icons.Outlined.TouchApp,
                dotColor = if (autoReady) ReetuColors.success else ReetuColors.warning,
                onClick = onOpenPermissions,
            )

            if (isAgentBusy) {
                HudConsoleChip(
                    label = "Stop Agent",
                    icon = Icons.Outlined.Stop,
                    dotColor = ReetuColors.danger,
                    borderColor = ReetuColors.danger.copy(alpha = 0.6f),
                    onClick = onStopAgent,
                )
            }
        }
    }
}

@Composable
private fun HudBottomDock(
    caption: OrbCaptionState,
    captionActive: Boolean,
    queuedVoice: List<String>,
    onClearQueue: () -> Unit,
    orbState: OrbState,
    onPrimaryMicTap: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HudQueuedInstructions(
            queued = queuedVoice,
            onClear = onClearQueue,
        )

        OrbCaptionCard(
            caption = caption,
            active = captionActive,
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ReetuColors.surface1.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, ReetuColors.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HudDockAction(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    label = "Chat",
                    onClick = onOpenChat,
                )
                HudDockAction(
                    icon = Icons.Outlined.Psychology,
                    label = "Memory",
                    onClick = onOpenMemory,
                )
                MicButton(
                    orbState = orbState,
                    onClick = onPrimaryMicTap,
                    size = 54.dp,
                )
                HudDockAction(
                    icon = Icons.Outlined.TouchApp,
                    label = "Access",
                    onClick = onOpenPermissions,
                )
                HudDockAction(
                    icon = Icons.Outlined.Security,
                    label = "Privacy",
                    onClick = onOpenPrivacy,
                )
            }
        }
    }
}

@Composable
private fun HudQueuedInstructions(
    queued: List<String>,
    onClear: () -> Unit,
) {
    if (queued.isEmpty()) return
    val type = LocalReetuTypography.current
    Surface(
        shape = RoundedCornerShape(ReetuRadius.lg),
        color = ReetuColors.accentSoft,
        border = BorderStroke(1.dp, ReetuColors.accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (queued.size == 1) "Queue me 1 instruction" else "Queue me ${queued.size} instructions",
                    style = type.meta.copy(fontWeight = FontWeight.Bold),
                    color = ReetuColors.accent,
                )
                Text(
                    text = queued.joinToString("  →  "),
                    style = type.bodySmall,
                    color = ReetuColors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Clear queued instructions",
                    tint = ReetuColors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HudPermissionSummaryPill(
    overlayGranted: Boolean,
    accessibilityGranted: Boolean,
    micGranted: Boolean,
    notificationsGranted: Boolean,
    onClick: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val items = listOf(
        "Overlay" to overlayGranted,
        "Accessibility" to accessibilityGranted,
        "Mic" to micGranted,
        "Notifications" to notificationsGranted,
    )
    val grantedCount = items.count { it.second }
    val greenColor = if (ReetuColors.isPinkTheme) ReetuColors.success else ReetuColors.hudGreen
    val redColor = ReetuColors.danger
    val summaryColor = if (grantedCount == items.size) greenColor else redColor

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ReetuRadius.pill),
        color = ReetuColors.surface1.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, summaryColor.copy(alpha = 0.38f)),
    ) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = "$grantedCount/${items.size}",
                style = type.meta.copy(fontWeight = FontWeight.Bold),
                color = summaryColor,
            )
            items.forEach { (label, granted) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (granted) greenColor else redColor),
                    )
                    Text(
                        text = label,
                        style = type.meta,
                        color = if (granted) ReetuColors.textSecondary else redColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun HudConsoleChip(
    label: String,
    dotColor: Color,
    icon: ImageVector? = null,
    borderColor: Color = ReetuColors.hairline,
    onClick: () -> Unit,
) {
    val type = LocalReetuTypography.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = ReetuColors.surface2.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.sizeIn(minHeight = 32.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = dotColor,
                    modifier = Modifier.size(13.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                text = label,
                style = type.meta,
                color = ReetuColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HudDockAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val type = LocalReetuTypography.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = ReetuColors.textSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = type.meta,
            color = ReetuColors.textMuted,
            maxLines = 1,
        )
    }
}

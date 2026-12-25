package com.reet.reetu2.ui.hud

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.Role as MessageRole
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.ReetForegroundBus
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.permissions.PermissionPrefs
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.voice.SpeechInput
import kotlinx.coroutines.delay

/**
 * Minimal voice-first Home HUD:
 * - Pure black canvas.
 * - Top-left "Reet Ai" wordmark (tap opens Chat), top-right minimal Settings gear.
 * - One large real-time 3D golden-orange particle core in the center; tap it to
 *   talk / stop listening / stop speaking / cancel thinking or acting.
 * - A transient bottom caption card shows live spoken text, streamed/final
 *   replies and brief status hints while a voice turn is active.
 *
 * Errors and banners surface as transient system Toasts so the HUD keeps no
 * persistent extra chrome. The pending-action confirmation sheet remains
 * unchanged for safety.
 */
@Composable
fun VoiceHudScreen(
    chatViewModel: ChatViewModel,
    autoListenTriggerSeq: Int = 0,
    handledAutoListenSeq: Int = 0,
    onAutoListenConsumed: ((Int) -> Unit)? = null,
    onOpenChat: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val app = context.applicationContext as ReetApp

    val chatState by chatViewModel.state.collectAsStateWithLifecycle()
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val stopBusSeq by ReetuOrbStateBus.stopSeq.collectAsStateWithLifecycle()
    val captionState by OrbCaptionBus.state.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        ReetForegroundBus.setHudVisible(true)
        onDispose { ReetForegroundBus.setHudVisible(false) }
    }

    val speech = remember(context) { SpeechInput(context) }

    var listening by remember { mutableStateOf(false) }
    var transcribing by remember { mutableStateOf(false) }
    var rmsLevel by remember { mutableFloatStateOf(0f) }
    var micDeniedNeedsSettings by remember {
        mutableStateOf(PermissionPrefs.isMicPermanentlyDenied(context))
    }
    var showRecentReply by remember { mutableStateOf(false) }

    var localActing by remember { mutableStateOf(false) }
    var actingTick by remember { mutableIntStateOf(0) }
    var baselineMessageId by remember { mutableStateOf(chatState.messages.lastOrNull()?.id ?: 0L) }

    var localHandledAutoListenSeq by remember { mutableIntStateOf(handledAutoListenSeq) }
    var handledStopBusSeq by remember { mutableIntStateOf(stopBusSeq) }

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
            }
            if (event == Lifecycle.Event.ON_STOP) {
                speech.stop()
                listening = false
                transcribing = false
                rmsLevel = 0f
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        chatViewModel.refreshFromSettings()
        refreshPermissions()
    }

    LaunchedEffect(chatState.banner) {
        val banner = chatState.banner ?: return@LaunchedEffect
        toast(banner)
        chatViewModel.dismissBanner()
    }

    fun dispatchCommand(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty() || latestChatState.isStreaming) return
        showRecentReply = true
        localActing = false
        baselineMessageId = latestChatState.messages.lastOrNull()?.id ?: 0L

        val direct = PhoneActionProtocol.matchDirectCommand(clean)
        if (direct != null) {
            localActing = true
            actingTick += 1
        }
        chatViewModel.sendVoiceCommand(clean)
    }

    fun startSpeechNow() {
        listening = false
        transcribing = false
        rmsLevel = 0f
        if (!speech.isAvailable()) {
            localActing = false
            toast(SpeechInput.UNAVAILABLE_MESSAGE)
            return
        }
        chatViewModel.stopSpeaking()
        speech.start(latestSettings.speechLanguage)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        PermissionPrefs.markMicAsked(context)
        refreshPermissions()
        if (granted) {
            micDeniedNeedsSettings = false
            PermissionPrefs.clearMicDenial(context)
            startSpeechNow()
        } else {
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
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            PermissionPrefs.clearMicDenial(context)
            micDeniedNeedsSettings = false
            startSpeechNow()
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
            OrbCaptionBus.publishUtterance(partial, final = false)
        }
        speech.onListeningChanged = { active ->
            listening = active
            if (active) transcribing = false
            if (!active) rmsLevel = 0f
        }
        speech.onTranscribing = { active ->
            transcribing = active
            if (active) {
                listening = false
                rmsLevel = 0f
            }
        }
        speech.onRmsChanged = { rmsLevel = it }
        speech.onFinal = { finalText ->
            listening = false
            transcribing = false
            rmsLevel = 0f
            OrbCaptionBus.publishUtterance(finalText, final = true)
            speech.stop()
            dispatchCommand(finalText)
        }
        speech.onError = { err ->
            listening = false
            transcribing = false
            rmsLevel = 0f
            localActing = false
            if (err.contains("permission", ignoreCase = true)) {
                toast("Microphone permission missing hai — Permissions Center kholen.")
                onOpenPermissions()
            } else {
                toast(err)
            }
            if (!isRingerSilent()) {
                view.performHapticFeedback(HapticFeedbackConstants.REJECT)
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

    // Auto-start listening when triggered from Quick Settings tile or Floating Orb.
    // Consumption is hoisted to the activity shell so Back/rotation never replays it.
    val effectiveHandledAutoListenSeq = maxOf(handledAutoListenSeq, localHandledAutoListenSeq)
    LaunchedEffect(autoListenTriggerSeq, effectiveHandledAutoListenSeq) {
        if (autoListenTriggerSeq > effectiveHandledAutoListenSeq) {
            localHandledAutoListenSeq = autoListenTriggerSeq
            onAutoListenConsumed?.invoke(autoListenTriggerSeq)
            beginListeningOrRequestMic()
        }
    }

    // Observe Stop action from notification.
    LaunchedEffect(stopBusSeq) {
        if (stopBusSeq > handledStopBusSeq) {
            handledStopBusSeq = stopBusSeq
            speech.stop()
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
    val orbState = reduceOrbState(
        listening = listening && !transcribing,
        speaking = chatState.speaking,
        isStreaming = chatState.isStreaming,
        localActing = localActing,
        streamingPreview = streamingPreview,
        transcribing = transcribing,
        hasLiveSteps = chatState.isStreaming && chatState.currentActionSteps.isNotEmpty(),
        currentStepLabel = liveStepLabel,
    )

    LaunchedEffect(orbState) {
        ReetuOrbStateBus.publish(orbState)
    }

    fun handlePrimaryOrbOrMicTap() {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        when (orbState) {
            OrbState.IDLE -> beginListeningOrRequestMic()
            OrbState.LISTENING -> {
                speech.stop()
                listening = false
                transcribing = false
                rmsLevel = 0f
                localActing = false
                OrbCaptionBus.clear()
            }
            OrbState.SPEAKING -> {
                chatViewModel.stopSpeaking()
            }
            OrbState.THINKING, OrbState.ACTING -> {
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg)
            .navigationBarsPadding(),
    ) {
        val coreSize = minOf(maxWidth - 32.dp, maxHeight * 0.74f)
            .coerceAtLeast(120.dp)
            .coerceAtMost(560.dp)
        ReetuOrb(
            state = orbState,
            modifier = Modifier.align(Alignment.Center),
            orbSize = coreSize,
            rmsLevel = rmsLevel,
            actingStepTick = actingTick,
            onClick = ::handlePrimaryOrbOrMicTap,
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(
                    start = ReetuSpacing.screenMarginHud,
                    end = ReetuSpacing.screenMarginHud,
                    top = ReetuSpacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .sizeIn(
                        minWidth = ReetuSpacing.minTouchTarget,
                        minHeight = ReetuSpacing.minTouchTarget,
                    )
                    .clickable(role = Role.Button) {
                        speech.stop()
                        listening = false
                        transcribing = false
                        rmsLevel = 0f
                        onOpenChat()
                    }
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
                    color = ReetuColors.energyGold,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                )
            }

            Spacer(Modifier.weight(1f))

            IconButton(
                onClick = {
                    speech.stop()
                    listening = false
                    transcribing = false
                    rmsLevel = 0f
                    onOpenSettings()
                },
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

        OrbCaptionCard(
            caption = captionState,
            active = OrbCaptionPolicy.keepsAlive(
                caption = captionState,
                orbState = orbState,
                transcribing = transcribing,
                awaitingReply = chatState.requestInFlight,
            ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 24.dp),
        )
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

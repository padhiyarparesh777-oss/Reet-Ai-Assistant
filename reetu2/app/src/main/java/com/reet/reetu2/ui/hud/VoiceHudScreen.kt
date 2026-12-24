package com.reet.reetu2.ui.hud

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.Role
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.MicButton
import com.reet.reetu2.ui.components.QuickChip
import com.reet.reetu2.ui.components.ReetuMark
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.voice.NeuralTtsUtils
import com.reet.reetu2.voice.SpeechInput
import kotlinx.coroutines.delay

private data class HudChipSpec(
    val label: String,
    val command: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private val defaultHudChips = listOf(
    HudChipSpec("Battery status", "Battery status", Icons.Outlined.BatteryFull),
    HudChipSpec("Open WhatsApp", "Open WhatsApp", Icons.Outlined.PhoneAndroid),
    HudChipSpec("Brightness 40%", "Brightness 40%", Icons.Outlined.Brightness6),
    HudChipSpec("Read screen", "Read screen", Icons.Outlined.Visibility),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceHudScreen(
    chatViewModel: ChatViewModel,
    autoListenTriggerSeq: Int = 0,
    onOpenChat: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val app = context.applicationContext as ReetApp
    val type = LocalReetuTypography.current
    val animations = LocalAnimationsEnabled.current

    val chatState by chatViewModel.state.collectAsStateWithLifecycle()
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val stopBusSeq by ReetuOrbStateBus.stopSeq.collectAsStateWithLifecycle()

    var perms by remember { mutableStateOf(PermissionHub.snapshot(context)) }
    val speech = remember(context) { SpeechInput(context) }

    var listening by remember { mutableStateOf(false) }
    var rmsLevel by remember { mutableFloatStateOf(0f) }
    var partialTranscript by remember { mutableStateOf("") }
    var lastCommand by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var speechUnavailable by remember { mutableStateOf(false) }
    var permissionBlockerMessage by remember { mutableStateOf<String?>(null) }
    var micDeniedNeedsSettings by remember { mutableStateOf(false) }
    var showRecentReply by remember { mutableStateOf(false) }

    var localActing by remember { mutableStateOf(false) }
    var actingHint by remember { mutableStateOf("") }
    var actingTick by remember { mutableIntStateOf(0) }
    var baselineMessageId by remember { mutableStateOf(chatState.messages.lastOrNull()?.id ?: 0L) }

    var handledAutoListenSeq by remember { mutableIntStateOf(0) }
    var handledStopBusSeq by remember { mutableIntStateOf(stopBusSeq) }

    val latestSettings by rememberUpdatedState(settings)
    val latestChatState by rememberUpdatedState(chatState)

    fun isRingerSilent(): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return am.ringerMode == AudioManager.RINGER_MODE_SILENT
    }

    fun refreshPermissions() {
        perms = PermissionHub.snapshot(context)
        if (perms.micGranted) {
            micDeniedNeedsSettings = false
            if (permissionBlockerMessage?.contains("Microphone", ignoreCase = true) == true) {
                permissionBlockerMessage = null
            }
        }
        if (perms.accessibilityOn && permissionBlockerMessage?.contains("Accessibility", ignoreCase = true) == true) {
            permissionBlockerMessage = null
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        chatViewModel.refreshFromSettings()
        refreshPermissions()
    }

    fun dispatchCommand(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty() || latestChatState.isStreaming) return
        errorMessage = null
        speechUnavailable = false
        permissionBlockerMessage = null
        lastCommand = clean
        showRecentReply = true
        baselineMessageId = latestChatState.messages.lastOrNull()?.id ?: 0L

        val direct = PhoneActionProtocol.matchDirectCommand(clean)
        if (direct != null) {
            actingHint = humanActingSummary(direct.tool)
            localActing = true
            actingTick += 1
        }
        chatViewModel.sendVoiceCommand(clean)
    }

    fun startSpeechNow() {
        if (!speech.isAvailable()) {
            listening = false
            rmsLevel = 0f
            localActing = false
            speechUnavailable = true
            errorMessage = SpeechInput.UNAVAILABLE_MESSAGE
            return
        }
        chatViewModel.stopSpeaking()
        errorMessage = null
        speechUnavailable = false
        permissionBlockerMessage = null
        partialTranscript = ""
        speech.start(latestSettings.speechLanguage)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refreshPermissions()
        if (granted) {
            micDeniedNeedsSettings = false
            startSpeechNow()
        } else {
            val activity = context as? Activity
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            micDeniedNeedsSettings = !canAskAgain
            permissionBlockerMessage = if (micDeniedNeedsSettings) {
                "Microphone permission blocked hai — Permissions Center ya App Info me allow karein."
            } else {
                "Microphone permission chahiye sunne ke liye."
            }
        }
    }

    fun beginListeningOrRequestMic() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startSpeechNow()
        } else if (micDeniedNeedsSettings) {
            permissionBlockerMessage = "Microphone permission blocked hai — Permissions Center me allow karein."
            onOpenPermissions()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(speech) {
        speech.onListeningChanged = { active ->
            listening = active
            if (!active) rmsLevel = 0f
        }
        speech.onRmsChanged = { rmsLevel = it }
        speech.onPartial = { partialTranscript = it }
        speech.onFinal = { finalText ->
            partialTranscript = ""
            listening = false
            rmsLevel = 0f
            speech.stop()
            dispatchCommand(finalText)
        }
        speech.onError = { err ->
            listening = false
            rmsLevel = 0f
            partialTranscript = ""
            localActing = false
            errorMessage = err
            speechUnavailable = err == SpeechInput.UNAVAILABLE_MESSAGE
            if (err.contains("permission", ignoreCase = true)) {
                permissionBlockerMessage = "Microphone permission missing hai — Permissions Center kholen."
            }
            if (!isRingerSilent()) {
                view.performHapticFeedback(HapticFeedbackConstants.REJECT)
            }
        }
        onDispose {
            speech.destroy()
            ReetuOrbStateBus.publish(OrbState.IDLE)
        }
    }

    // Auto-start listening when triggered from Quick Settings tile or Floating Orb.
    LaunchedEffect(autoListenTriggerSeq) {
        if (autoListenTriggerSeq > handledAutoListenSeq) {
            handledAutoListenSeq = autoListenTriggerSeq
            beginListeningOrRequestMic()
        }
    }

    // Observe Stop action from notification.
    LaunchedEffect(stopBusSeq) {
        if (stopBusSeq > handledStopBusSeq) {
            handledStopBusSeq = stopBusSeq
            speech.stop()
            listening = false
            rmsLevel = 0f
            partialTranscript = ""
            chatViewModel.stopSpeaking()
            chatViewModel.stop()
            localActing = false
        }
    }

    // End localActing phase cleanly once a new assistant message lands or timeout elapses.
    val latestAssistant = chatState.messages.lastOrNull { it.role == Role.ASSISTANT }
    LaunchedEffect(localActing, latestAssistant?.id) {
        if (localActing) {
            if (latestAssistant != null && latestAssistant.id > baselineMessageId) {
                delay(280L)
                localActing = false
            } else {
                delay(1200L)
                localActing = false
            }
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
            permissionBlockerMessage = "Is command ke liye device permission chahiye."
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
    val orbState = reduceOrbState(
        listening = listening,
        speaking = chatState.speaking,
        isStreaming = chatState.isStreaming,
        localActing = localActing,
        streamingPreview = streamingPreview,
    )

    LaunchedEffect(orbState) {
        ReetuOrbStateBus.publish(orbState)
    }

    val replyPreview = remember(latestAssistant?.content, showRecentReply) {
        if (!showRecentReply || latestAssistant == null) {
            ""
        } else {
            NeuralTtsUtils.prepareSpeechText(latestAssistant.content, maxChars = 160)
        }
    }

    val displayTranscript = when {
        orbState == OrbState.LISTENING -> partialTranscript
        orbState == OrbState.THINKING -> lastCommand
        orbState == OrbState.ACTING -> actingHint.ifBlank { lastCommand }
        orbState == OrbState.SPEAKING -> replyPreview.ifBlank { lastCommand }
        showRecentReply && replyPreview.isNotBlank() -> replyPreview
        else -> ""
    }
    val isSecondaryTranscript = orbState == OrbState.LISTENING || orbState == OrbState.THINKING

    val permSummary = perms.coreSummary()
    val showPermPill = !permSummary.essentialsReady || permSummary.readyCount < permSummary.totalCount

    fun handlePrimaryOrbOrMicTap() {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        when (orbState) {
            OrbState.IDLE -> beginListeningOrRequestMic()
            OrbState.LISTENING -> {
                speech.stop()
                listening = false
                rmsLevel = 0f
                partialTranscript = ""
                localActing = false
                errorMessage = null
            }
            OrbState.SPEAKING -> {
                chatViewModel.stopSpeaking()
                errorMessage = null
            }
            OrbState.THINKING, OrbState.ACTING -> {
                chatViewModel.stop()
                localActing = false
                errorMessage = null
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ReetuSpacing.maxContentWidth)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopBar(
                title = "Reetu",
                transparent = true,
                showHairline = false,
                leading = { ReetuMark(size = 22.dp) },
                actions = {
                    IconButton(
                        onClick = {
                            speech.stop()
                            onOpenChat()
                        },
                        modifier = Modifier.sizeIn(
                            minWidth = ReetuSpacing.minTouchTarget,
                            minHeight = ReetuSpacing.minTouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Open chat",
                            tint = ReetuColors.textPrimary,
                        )
                    }
                    IconButton(
                        onClick = {
                            speech.stop()
                            onOpenPermissions()
                        },
                        modifier = Modifier.sizeIn(
                            minWidth = ReetuSpacing.minTouchTarget,
                            minHeight = ReetuSpacing.minTouchTarget,
                        ),
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = Icons.Outlined.Security,
                                contentDescription = "Permissions Center",
                                tint = ReetuColors.textPrimary,
                            )
                            if (!permSummary.essentialsReady) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(ReetuColors.warning),
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            speech.stop()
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
                        )
                    }
                },
            )

            Spacer(Modifier.weight(0.18f))

            ReetuOrb(
                state = orbState,
                rmsLevel = rmsLevel,
                actingStepTick = actingTick,
                onClick = ::handlePrimaryOrbOrMicTap,
            )

            Spacer(Modifier.height(ReetuSpacing.sm))

            StateLabel(
                state = orbState,
                hasTranscript = displayTranscript.isNotBlank(),
                actingHint = actingHint,
            )

            Spacer(Modifier.height(ReetuSpacing.sm))

            TranscriptLine(
                text = displayTranscript,
                isSecondary = isSecondaryTranscript,
            )

            if ((orbState == OrbState.SPEAKING || (showRecentReply && replyPreview.isNotBlank())) &&
                chatState.messages.isNotEmpty()
            ) {
                Spacer(Modifier.height(ReetuSpacing.xs))
                TextButton(
                    onClick = {
                        speech.stop()
                        onOpenChat()
                    },
                    modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                ) {
                    Text(
                        text = "Open chat",
                        style = type.label.copy(fontWeight = FontWeight.Medium),
                        color = ReetuColors.accent,
                    )
                }
            }

            if (errorMessage != null) {
                Spacer(Modifier.height(ReetuSpacing.sm))
                InlineBanner(
                    message = errorMessage.orEmpty(),
                    tone = StatusTone.DANGER,
                    actionLabel = if (speechUnavailable) "Open Chat" else null,
                    onAction = if (speechUnavailable) {
                        {
                            speech.stop()
                            errorMessage = null
                            speechUnavailable = false
                            onOpenChat()
                        }
                    } else {
                        null
                    },
                    onDismiss = {
                        errorMessage = null
                        speechUnavailable = false
                    },
                    modifier = Modifier.padding(horizontal = ReetuSpacing.screenMarginHud),
                )
            } else if (chatState.banner != null) {
                Spacer(Modifier.height(ReetuSpacing.sm))
                InlineBanner(
                    message = chatState.banner.orEmpty(),
                    tone = StatusTone.WARNING,
                    onDismiss = chatViewModel::dismissBanner,
                    modifier = Modifier.padding(horizontal = ReetuSpacing.screenMarginHud),
                )
            }

            Spacer(Modifier.weight(0.28f))

            AnimatedVisibility(
                visible = orbState != OrbState.LISTENING,
                enter = fadeIn(tween(if (animations) ReetuMotion.stateCrossfadeMs else 0)),
                exit = fadeOut(tween(if (animations) ReetuMotion.stateCrossfadeMs else 0)),
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ReetuSpacing.screenMarginHud),
                    horizontalArrangement = Arrangement.spacedBy(ReetuSpacing.xs, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(ReetuSpacing.xs),
                ) {
                    defaultHudChips.forEach { chip ->
                        QuickChip(
                            label = chip.label,
                            icon = chip.icon,
                            enabled = !chatState.isStreaming,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                dispatchCommand(chip.command)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.weight(0.16f))

            if (permissionBlockerMessage != null) {
                InlineBanner(
                    message = permissionBlockerMessage.orEmpty(),
                    tone = StatusTone.WARNING,
                    actionLabel = "Open Permissions",
                    onAction = {
                        permissionBlockerMessage = null
                        onOpenPermissions()
                    },
                    onDismiss = { permissionBlockerMessage = null },
                    modifier = Modifier
                        .padding(horizontal = ReetuSpacing.screenMarginHud)
                        .padding(bottom = ReetuSpacing.sm),
                )
            } else if (!perms.micGranted) {
                InlineBanner(
                    message = "Microphone permission off hai — tap to allow voice input.",
                    tone = StatusTone.WARNING,
                    actionLabel = "Permissions",
                    onAction = onOpenPermissions,
                    modifier = Modifier
                        .padding(horizontal = ReetuSpacing.screenMarginHud)
                        .padding(bottom = ReetuSpacing.sm),
                )
            }

            if (showPermPill) {
                PermissionHealthPill(
                    snapshot = perms,
                    onClick = onOpenPermissions,
                )
                Spacer(Modifier.height(ReetuSpacing.md))
            }

            MicButton(
                orbState = orbState,
                onClick = ::handlePrimaryOrbOrMicTap,
            )

            Spacer(Modifier.height(ReetuSpacing.lg))
        }
    }
}

private fun humanActingSummary(tool: String): String = when (tool) {
    "open_app" -> "Opening app…"
    "close_app" -> "Closing app…"
    "list_apps" -> "Checking installed apps…"
    "read_screen" -> "Reading screen…"
    "set_brightness" -> "Adjusting brightness…"
    "set_volume" -> "Adjusting volume…"
    "toggle_flashlight" -> "Toggling flashlight…"
    "set_dnd" -> "Updating Do Not Disturb…"
    "lock_device" -> "Locking screen…"
    "device_status" -> "Checking device status…"
    "play_youtube" -> "Opening YouTube…"
    "play_spotify" -> "Opening Spotify…"
    "media_control" -> "Controlling playback…"
    "scroll", "swipe" -> "Scrolling screen…"
    "tap_text", "tap_node", "tap_xy", "tap_region" -> "Tapping element…"
    "type_text", "press_send" -> "Typing text…"
    "global_action" -> "Performing navigation…"
    "open_settings" -> "Opening settings…"
    else -> "Running command…"
}

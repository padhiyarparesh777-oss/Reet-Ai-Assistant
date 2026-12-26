package com.reet.reetu2.ui.settings

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.CompanionVisualMode
import com.reet.reetu2.core.GirlfriendPersonality
import com.reet.reetu2.core.ImageProviderType
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.ReetAnimSpeed
import com.reet.reetu2.core.ReetIdleAnim
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.QuickChip
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingRow
import com.reet.reetu2.ui.components.SettingToggleRow
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetPose
import com.reet.reetu2.ui.hud.ReetStickerCharacter
import com.reet.reetu2.ui.hud.ReetThoughtBubbleEngine
import com.reet.reetu2.ui.hud.ReetuOrb
import com.reet.reetu2.ui.hud.coreSummary
import com.reet.reetu2.ui.hud.rememberReetIdleTick
import com.reet.reetu2.ui.permissions.PermissionPrefs
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.ProviderUiState
import com.reet.reetu2.vm.SettingsUiState
import com.reet.reetu2.vm.SettingsViewModel
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsPage {
    ROOT,
    PROVIDERS,
    VOICE,
    PERSONA_AGENT,
    WEB_IMAGE,
    DISPLAY,
    DATA,
    SECURITY,
    LABS,
}

enum class SettingsStartPage { ROOT, PROVIDERS, WEB_IMAGE, SPECIAL_FEATURES, SECURITY }

private fun pageForStart(startPage: SettingsStartPage): SettingsPage = when (startPage) {
    SettingsStartPage.ROOT -> SettingsPage.ROOT
    SettingsStartPage.PROVIDERS -> SettingsPage.PROVIDERS
    SettingsStartPage.WEB_IMAGE -> SettingsPage.WEB_IMAGE
    SettingsStartPage.SPECIAL_FEATURES -> SettingsPage.PERSONA_AGENT
    SettingsStartPage.SECURITY -> SettingsPage.SECURITY
}

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenExplore: () -> Unit = {},
    onOpenProjects: () -> Unit = {},
    onOpenImageGen: () -> Unit = {},
    startPage: SettingsStartPage = SettingsStartPage.ROOT,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val animations = LocalAnimationsEnabled.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Saved as a String so rotation restores the current subpage reliably.
    var pageName by rememberSaveable(startPage) { mutableStateOf(pageForStart(startPage).name) }
    val page = SettingsPage.entries.firstOrNull { it.name == pageName } ?: SettingsPage.ROOT
    var editingProviderId by rememberSaveable { mutableStateOf("") }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmResetAll by rememberSaveable { mutableStateOf(false) }
    var perms by remember { mutableStateOf(PermissionHub.snapshot(context)) }

    fun navigateTo(target: SettingsPage) {
        pageName = target.name
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                perms = PermissionHub.snapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        perms = PermissionHub.snapshot(context)
        viewModel.updateSettings { it.copy(notificationsEnabled = granted) }
        if (!granted) {
            viewModel.notify("Notifications need permission in Android Settings.")
        }
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        perms = PermissionHub.snapshot(context)
        if (granted) {
            PermissionPrefs.clearMicDenial(context)
        } else {
            val activity = context as? Activity
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            PermissionPrefs.markMicDenied(context, canAskAgain)
            viewModel.notify(
                if (!canAskAgain) {
                    "Microphone permanently denied — tap Microphone again to open App Info."
                } else {
                    "Microphone permission denied — allow it to talk to Reet."
                },
            )
        }
    }

    if (confirmClear) {
        ConfirmSheet(
            title = "Clear all local data?",
            detail = "Every chat, message, project, library item, saved memory, note, reminder, and usage counter on this device will be deleted. Provider settings and API keys are kept (keys stay encrypted in Android Keystore).",
            confirmLabel = "Clear data",
            destructive = true,
            onDismiss = { confirmClear = false },
            onConfirm = viewModel::clearAllData,
        )
    }

    if (confirmResetAll) {
        ConfirmSheet(
            title = "Reset all settings?",
            detail = "Restores theme, character size, animations, voice, wake word, personality, and behavior settings back to defaults. Your saved API keys and chats are kept safe.",
            confirmLabel = "Reset all",
            destructive = true,
            onDismiss = { confirmResetAll = false },
            onConfirm = viewModel::resetAllSettings,
        )
    }

    BackHandler(enabled = page != SettingsPage.ROOT) { navigateTo(SettingsPage.ROOT) }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (!animations) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else if (targetState != SettingsPage.ROOT && initialState == SettingsPage.ROOT) {
                (fadeIn(tween(ReetuMotion.pushedSlideMs)) +
                    slideInHorizontally(tween(ReetuMotion.pushedSlideMs)) { (it * 0.08f).toInt() }) togetherWith
                    fadeOut(tween(120))
            } else if (targetState == SettingsPage.ROOT && initialState != SettingsPage.ROOT) {
                fadeIn(tween(ReetuMotion.pushedSlideMs)) togetherWith
                    (fadeOut(tween(ReetuMotion.pushedSlideMs)) +
                        slideOutHorizontally(tween(ReetuMotion.pushedSlideMs)) { (it * 0.08f).toInt() })
            } else {
                fadeIn(tween(160)) togetherWith fadeOut(tween(120))
            }
        },
        label = "settingsSubpage",
    ) { current ->
        when (current) {
            SettingsPage.ROOT -> SettingsRoot(
                state = state,
                viewModel = viewModel,
                perms = perms,
                onBack = onBack,
                onPage = { navigateTo(it) },
                onOpenPermissions = onOpenPermissions,
                onOpenMemory = onOpenMemory,
                onOpenAbout = onOpenAbout,
                onRequestMicPermission = {
                    if (!perms.micGranted && !PermissionPrefs.isMicPermanentlyDenied(context)) {
                        PermissionPrefs.markMicAsked(context)
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        PermissionHub.openAppDetailsSettings(context)
                    }
                },
                onRequestNotificationPermission = {
                    if (!perms.notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        PermissionHub.openAppDetailsSettings(context)
                    }
                },
                onToggleFloatingOrb = { enabled ->
                    if (enabled && !Settings.canDrawOverlays(context)) {
                        viewModel.notify("Allow 'Display over other apps' first for the Floating companion.")
                        PermissionHub.openOverlaySettings(context)
                    } else {
                        viewModel.setFloatingPetEnabled(enabled) { persisted ->
                            ReetFloatingPetService.sync(context, persisted)
                            viewModel.notify(
                                if (persisted) "Floating Reet active." else "Floating Reet hidden.",
                            )
                        }
                    }
                },
                onToggleNotifications = { enabled ->
                    val needsPerm = enabled &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    if (needsPerm) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.updateSettings { it.copy(notificationsEnabled = enabled) }
                    }
                },
                onToggleBackgroundListening = { enabled ->
                    viewModel.updateSettings { it.copy(backgroundListeningEnabled = enabled) }
                    if (enabled) {
                        val overlayOk = Settings.canDrawOverlays(context)
                        val micOk = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        viewModel.notify(
                            if (!overlayOk || !micOk) {
                                "Background listening needs Floating overlay and microphone permission."
                            } else {
                                "Background voice listening on."
                            },
                        )
                    }
                },
                onToggleProactiveCheckins = { enabled ->
                    viewModel.updateSettings { it.copy(proactiveCheckinsEnabled = enabled) }
                    if (enabled && !Settings.canDrawOverlays(context)) {
                        viewModel.notify("Proactive check-ins need Floating overlay permission.")
                    }
                },
                onRequestResetAll = { confirmResetAll = true },
                onDismissMessage = viewModel::dismissMessage,
            )

            SettingsPage.PROVIDERS -> ProvidersScreen(
                state = state,
                viewModel = viewModel,
                editingProviderId = editingProviderId.ifBlank { null },
                onEditProvider = { editingProviderId = it.orEmpty() },
                onBack = { navigateTo(SettingsPage.ROOT) },
            )

            SettingsPage.VOICE -> VoiceSettingsScreen(
                state = state,
                viewModel = viewModel,
                onUpdate = viewModel::updateSettings,
                onBack = { navigateTo(SettingsPage.ROOT) },
            )

            SettingsPage.PERSONA_AGENT -> PersonaAgentScreen(
                state = state,
                onUpdate = viewModel::updateSettings,
                onOpenMemory = onOpenMemory,
                onOpenPermissions = onOpenPermissions,
                onBack = { navigateTo(SettingsPage.ROOT) },
            )

            SettingsPage.WEB_IMAGE -> WebSearchProxyPage(
                state = state,
                viewModel = viewModel,
                onBack = { navigateTo(SettingsPage.ROOT) },
            )

            SettingsPage.DISPLAY -> DisplaySettingsPage(
                state = state,
                onUpdate = viewModel::updateSettings,
                onBack = { navigateTo(SettingsPage.ROOT) },
            )

            SettingsPage.DATA -> DataPage(
                state = state,
                onBack = { navigateTo(SettingsPage.ROOT) },
                onExport = viewModel::exportAllChats,
                onClear = { confirmClear = true },
            )

            SettingsPage.SECURITY -> SecurityPage(
                state = state,
                onUpdate = viewModel::updateSettings,
                onBack = { navigateTo(SettingsPage.ROOT) },
            )

            SettingsPage.LABS -> LabsPage(
                onBack = { navigateTo(SettingsPage.ROOT) },
                onOpenExplore = onOpenExplore,
                onOpenLibrary = onOpenLibrary,
                onOpenProjects = onOpenProjects,
                onOpenImageGen = onOpenImageGen,
                onOpenHelp = onOpenHelp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsRoot(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    perms: PermissionSnapshot,
    onBack: () -> Unit,
    onPage: (SettingsPage) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenAbout: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onToggleFloatingOrb: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleBackgroundListening: (Boolean) -> Unit,
    onToggleProactiveCheckins: (Boolean) -> Unit,
    onRequestResetAll: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    val context = LocalContext.current
    val type = LocalReetuTypography.current
    val settings = state.settings
    val permsSummary = perms.coreSummary()
    val usableModels = remember(state.providers, settings) { state.usableModels() }
    val activeModel = remember(usableModels, settings.activeModelKey) {
        ModelCatalog.resolveActive(usableModels, settings.activeModelKey)
    }

    // Local text field drafts synced with AppSettings so IME cursor stays smooth while persisting live.
    var wakeWordDraft by remember { mutableStateOf(settings.customWakeWord) }
    var userNameDraft by remember { mutableStateOf(settings.userName) }
    var petNameDraft by remember { mutableStateOf(settings.petNameForUser) }
    LaunchedEffect(settings.customWakeWord) {
        if (wakeWordDraft != settings.customWakeWord) wakeWordDraft = settings.customWakeWord
    }
    LaunchedEffect(settings.userName) {
        if (userNameDraft != settings.userName) userNameDraft = settings.userName
    }
    LaunchedEffect(settings.petNameForUser) {
        if (petNameDraft != settings.petNameForUser) petNameDraft = settings.petNameForUser
    }

    // Gemini API key draft stays in plain remember (never saved instance state).
    var geminiKeyInput by remember { mutableStateOf("") }
    val geminiProvider = state.providers.firstOrNull { it.config.type == ProviderType.GEMINI }
    val geminiMasked by produceState<String?>(
        initialValue = null,
        state.loaded,
        state.secretsVersion,
        geminiProvider?.config?.id,
    ) {
        value = geminiProvider?.let { viewModel.providerKeyMasked(it.config) }.orEmpty()
    }

    // Live Reet Preview state (cycles idle poses & lets tapping preview test poses immediately).
    var previewOverridePose by remember { mutableStateOf<ReetPose?>(null) }
    var previewOverrideSeq by remember { mutableIntStateOf(0) }
    LaunchedEffect(previewOverrideSeq) {
        if (previewOverrideSeq > 0) {
            delay(2_200L)
            previewOverridePose = null
        }
    }
    val idleTick = rememberReetIdleTick(settings = settings, active = true)
    val previewHour = remember(idleTick.bubbleStep) {
        Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    }
    val previewPose = previewOverridePose ?: ReetThoughtBubbleEngine.poseFor(
        orbState = OrbState.IDLE,
        tapReactPose = null,
        idleStep = idleTick.poseStep,
        settings = settings,
    )
    val previewBubbleText = ReetThoughtBubbleEngine.resolveBubbleText(
        pose = previewPose,
        orbState = OrbState.IDLE,
        hourOfDay = previewHour,
        cycleStep = idleTick.bubbleStep,
        settings = settings,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ReetuSpacing.maxContentWidth),
        ) {
            TopBar(title = "Settings", onBack = onBack)

            // Sticky Live Reet Preview Card — updates instantaneously as sliders/toggles change.
            Surface(
                shape = RoundedCornerShape(ReetuRadius.lg),
                color = ReetuColors.surface1,
                border = BorderStroke(1.dp, ReetuColors.hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 128.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val scaledPreviewDp = (48f + ((settings.characterSizeDp.coerceIn(50f, 250f) - 50f) / 200f) * 64f).dp
                    Box(
                        modifier = Modifier
                            .widthIn(min = 118.dp, max = 166.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (settings.companionVisualMode == CompanionVisualMode.KITTEN_STICKER) {
                            val previewSettings = settings.copy(
                                thoughtBubbleSize = (settings.thoughtBubbleSize * 0.80f).coerceIn(0.68f, 1.15f),
                            )
                            ReetStickerCharacter(
                                pose = previewPose,
                                orbState = OrbState.IDLE,
                                settings = previewSettings,
                                bubbleText = previewBubbleText,
                                showBubble = settings.thoughtBubbleEnabled,
                                characterSize = scaledPreviewDp,
                                onTap = {
                                    val cycle = listOf(
                                        ReetPose.HAPPY_JUMP,
                                        ReetPose.WINK_WAVE,
                                        ReetPose.LOVE_EYES,
                                        ReetPose.SHY,
                                    )
                                    previewOverridePose = cycle[previewOverrideSeq % cycle.size]
                                    previewOverrideSeq += 1
                                },
                            )
                        } else {
                            ReetuOrb(
                                state = OrbState.IDLE,
                                orbSize = scaledPreviewDp,
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Live Reet Preview",
                                style = type.label.copy(fontWeight = FontWeight.SemiBold),
                                color = ReetuColors.textPrimary,
                            )
                            StatusPill(
                                text = if (settings.cutePinkThemeEnabled) "Pink Cute" else "Obsidian",
                                tone = StatusTone.ACCENT,
                            )
                        }
                        Text(
                            text = "${settings.characterSizeDp.roundToInt()} dp · ${(settings.characterOpacity * 100).roundToInt()}% · ${settings.animationSpeed.label}",
                            style = type.meta,
                            color = ReetuColors.textSecondary,
                        )
                        Text(
                            text = if (settings.companionVisualMode == CompanionVisualMode.KITTEN_STICKER) {
                                "Pose: ${previewPose.name.lowercase(Locale.ROOT).replace('_', ' ')} · ${settings.girlfriendPersonality.label}"
                            } else {
                                "Obsidian Gold 3D Particle Core"
                            },
                            style = type.meta,
                            color = ReetuColors.accent,
                        )
                        Text(
                            text = "Tap Reet to preview pose",
                            style = type.meta,
                            color = ReetuColors.textMuted,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
            ) {
                state.message?.let { message ->
                    InlineBanner(
                        message = message,
                        tone = StatusTone.ACCENT,
                        onDismiss = onDismissMessage,
                    )
                }

                // 1) Appearance & Character
                SectionHeader("Appearance & Character")
                SettingsGroup {
                    SettingToggleRow(
                        title = "Cute Pink Theme",
                        subtitle = "Soft blossom pink UI vs Obsidian Gold dark AMOLED mode",
                        checked = settings.cutePinkThemeEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(cutePinkThemeEnabled = enabled) }
                        },
                        icon = Icons.Outlined.Palette,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(
                        modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Visual Mode", style = type.body, color = ReetuColors.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            QuickChip(
                                label = "Kitten Reet",
                                selected = settings.companionVisualMode == CompanionVisualMode.KITTEN_STICKER,
                                onClick = {
                                    viewModel.updateSettings {
                                        it.copy(companionVisualMode = CompanionVisualMode.KITTEN_STICKER)
                                    }
                                },
                            )
                            QuickChip(
                                label = "Obsidian Gold 3D Orb",
                                selected = settings.companionVisualMode == CompanionVisualMode.OBSIDIAN_ORB,
                                onClick = {
                                    viewModel.updateSettings {
                                        it.copy(companionVisualMode = CompanionVisualMode.OBSIDIAN_ORB)
                                    }
                                },
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingsSliderBlock(
                        label = "Character Size",
                        valueText = "${settings.characterSizeDp.roundToInt()} dp",
                        value = settings.characterSizeDp,
                        valueRange = 50f..250f,
                        onValueChange = { v ->
                            val rounded = v.roundToInt().toFloat().coerceIn(50f, 250f)
                            viewModel.updateSettings { it.copy(characterSizeDp = rounded) }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingsSliderBlock(
                        label = "Character Opacity",
                        valueText = "${(settings.characterOpacity * 100).roundToInt()}%",
                        value = settings.characterOpacity,
                        valueRange = 0.30f..1.0f,
                        onValueChange = { v ->
                            val snapped = ((v * 100f).roundToInt() / 100f).coerceIn(0.30f, 1.0f)
                            viewModel.updateSettings { it.copy(characterOpacity = snapped) }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Thought Bubble",
                        subtitle = "White cloud thoughts above Reet's head",
                        checked = settings.thoughtBubbleEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(thoughtBubbleEnabled = enabled) }
                        },
                        icon = Icons.Outlined.AutoAwesome,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingsSliderBlock(
                        label = "Bubble Size",
                        valueText = "${String.format(Locale.US, "%.2f", settings.thoughtBubbleSize)}×",
                        value = settings.thoughtBubbleSize,
                        valueRange = 0.75f..1.5f,
                        enabled = settings.thoughtBubbleEnabled,
                        onValueChange = { v ->
                            val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.75f, 1.5f)
                            viewModel.updateSettings { it.copy(thoughtBubbleSize = snapped) }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingsSliderBlock(
                        label = "Bubble Text Change Time",
                        valueText = "${settings.bubbleCycleSeconds} sec",
                        value = settings.bubbleCycleSeconds.toFloat(),
                        valueRange = 3f..30f,
                        enabled = settings.thoughtBubbleEnabled,
                        onValueChange = { v ->
                            val secs = v.roundToInt().coerceIn(3, 30)
                            viewModel.updateSettings { it.copy(bubbleCycleSeconds = secs) }
                        },
                    )
                }

                // 2) Animation & Overlay Behavior
                SectionHeader("Animation & Overlay Behavior")
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Animation Speed", style = type.body, color = ReetuColors.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ReetAnimSpeed.entries.forEach { speed ->
                                QuickChip(
                                    label = speed.label,
                                    selected = settings.animationSpeed == speed,
                                    onClick = {
                                        viewModel.updateSettings { it.copy(animationSpeed = speed) }
                                    },
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Idle Animation",
                        subtitle = "Cycle cute poses automatically when Reet is idle",
                        checked = settings.idleAnimationEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(idleAnimationEnabled = enabled) }
                        },
                        icon = Icons.Outlined.AutoAwesome,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(
                        modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Allowed Idle Poses (${settings.enabledIdleAnimations.size}/${ReetIdleAnim.entries.size})",
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ReetIdleAnim.entries.forEach { anim ->
                                val isSelected = settings.enabledIdleAnimations.contains(anim.name)
                                QuickChip(
                                    label = anim.label,
                                    selected = isSelected,
                                    onClick = {
                                        val nextSet = if (isSelected) {
                                            settings.enabledIdleAnimations - anim.name
                                        } else {
                                            settings.enabledIdleAnimations + anim.name
                                        }
                                        viewModel.updateSettings { it.copy(enabledIdleAnimations = nextSet) }
                                        if (!isSelected) {
                                            previewOverridePose = idleEnumToPose(anim)
                                            previewOverrideSeq += 1
                                        }
                                    },
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Floating Overlay (Start / Stop Reet)",
                        subtitle = "Show Reet floating over all apps · tap to talk, long-press for menu",
                        checked = settings.floatingPetEnabled,
                        onCheckedChange = onToggleFloatingOrb,
                        icon = Icons.Outlined.Layers,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Auto Hide on Edge",
                        subtitle = "Tuck Reet gently along the screen edge when resting",
                        checked = settings.autoHideOnEdge,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(autoHideOnEdge = enabled) }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingsSliderBlock(
                        label = "Edge Hide %",
                        valueText = "${settings.edgeHidePercent}%",
                        value = settings.edgeHidePercent.toFloat(),
                        valueRange = 15f..65f,
                        enabled = settings.autoHideOnEdge,
                        onValueChange = { v ->
                            val pct = v.roundToInt().coerceIn(15, 65)
                            viewModel.updateSettings { it.copy(edgeHidePercent = pct) }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Snap to Edge",
                        subtitle = "Magnetically snap floating Reet to nearest screen edge after drag",
                        checked = settings.snapToEdge,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(snapToEdge = enabled) }
                        },
                    )
                }

                // 3) Voice, Wake Word & Girlfriend Personality
                SectionHeader("Voice, Wake Word & Girlfriend Personality")
                SettingsGroup {
                    SettingToggleRow(
                        title = "Voice Replies",
                        subtitle = "Speak Reetu's responses aloud using neural female voice",
                        checked = settings.voiceEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(voiceEnabled = enabled) }
                        },
                        icon = Icons.Outlined.RecordVoiceOver,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingsSliderBlock(
                        label = "Voice Pitch",
                        valueText = "${String.format(Locale.US, "%.2f", settings.voicePitch)}×",
                        value = settings.voicePitch,
                        valueRange = 0.6f..1.6f,
                        enabled = settings.voiceEnabled,
                        onValueChange = { v ->
                            val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.6f, 1.6f)
                            viewModel.updateSettings { it.copy(voicePitch = snapped) }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingsSliderBlock(
                        label = "Voice Speed",
                        valueText = "${String.format(Locale.US, "%.2f", settings.voiceSpeed)}×",
                        value = settings.voiceSpeed,
                        valueRange = 0.6f..1.6f,
                        enabled = settings.voiceEnabled,
                        onValueChange = { v ->
                            val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.6f, 1.6f)
                            viewModel.updateSettings { it.copy(voiceSpeed = snapped) }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Wake Word",
                        subtitle = "Require \"${settings.customWakeWord.trim().ifBlank { "Reet" }}\" after 20s idle window",
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(wakeWordEnabled = enabled) }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(
                        modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = wakeWordDraft,
                            onValueChange = { v ->
                                wakeWordDraft = v
                                viewModel.updateSettings { it.copy(customWakeWord = v) }
                            },
                            label = { Text("Custom Wake Word") },
                            placeholder = { Text("Reet") },
                            enabled = settings.wakeWordEnabled,
                            singleLine = true,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Text("Persona", style = type.body, color = ReetuColors.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                ReetuStyle.GIRLFRIEND,
                                ReetuStyle.WARM,
                                ReetuStyle.JARVIS,
                            ).forEach { style ->
                                QuickChip(
                                    label = style.label,
                                    selected = settings.reetuStyle == style,
                                    onClick = {
                                        viewModel.updateSettings { it.copy(reetuStyle = style) }
                                    },
                                )
                            }
                        }

                        Text("Girlfriend Mood", style = type.body, color = ReetuColors.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GirlfriendPersonality.entries.forEach { mood ->
                                QuickChip(
                                    label = mood.label,
                                    selected = settings.girlfriendPersonality == mood,
                                    onClick = {
                                        viewModel.updateSettings { it.copy(girlfriendPersonality = mood) }
                                    },
                                )
                            }
                        }

                        OutlinedTextField(
                            value = userNameDraft,
                            onValueChange = { v ->
                                userNameDraft = v
                                viewModel.updateSettings { it.copy(userName = v) }
                            },
                            label = { Text("My Name") },
                            placeholder = { Text("Your name") },
                            singleLine = true,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = petNameDraft,
                            onValueChange = { v ->
                                petNameDraft = v
                                viewModel.updateSettings { it.copy(petNameForUser = v) }
                            },
                            label = { Text("What Reet calls me") },
                            placeholder = { Text("Babyyy") },
                            singleLine = true,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Text("Reply Language", style = type.body, color = ReetuColors.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                "Hinglish" to "Hinglish",
                                "Hindi" to "Hindi",
                                "English" to "English",
                                "auto" to "Auto",
                            ).forEach { (code, label) ->
                                QuickChip(
                                    label = label,
                                    selected = settings.language.equals(code, ignoreCase = true),
                                    onClick = {
                                        viewModel.updateSettings { it.copy(language = code) }
                                    },
                                )
                            }
                        }
                    }
                }

                // 4) Gemini API Key & Quick Test
                SectionHeader("Gemini API Key & Quick Test")
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = geminiKeyInput,
                            onValueChange = { geminiKeyInput = it },
                            label = { Text("Gemini API Key") },
                            placeholder = { Text(savedKeyPlaceholder(geminiMasked, "Paste AIza... key")) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val testing = geminiProvider?.testing == true
                            val hasSaved = geminiProvider?.hasKey == true || !geminiMasked.isNullOrBlank()
                            Button(
                                onClick = {
                                    val keyToSave = geminiKeyInput
                                    viewModel.saveAndTestGeminiKey(keyToSave)
                                    if (keyToSave.isNotBlank()) {
                                        geminiKeyInput = ""
                                    }
                                },
                                enabled = !testing && (geminiKeyInput.isNotBlank() || hasSaved),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ReetuColors.accent,
                                    contentColor = ReetuColors.accentInk,
                                ),
                                modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                            ) {
                                Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (testing) "Testing…" else "Save & Test Gemini",
                                    style = type.label,
                                )
                            }

                            when {
                                testing -> StatusPill("Testing…", tone = StatusTone.ACCENT, showDot = true)
                                geminiProvider?.testResult != null -> StatusPill(
                                    text = if (geminiProvider.testOk) "Connected" else "Failed",
                                    tone = if (geminiProvider.testOk) StatusTone.SUCCESS else StatusTone.DANGER,
                                    showDot = true,
                                )
                                hasSaved -> StatusPill("Key saved", tone = StatusTone.SUCCESS, showDot = true)
                                else -> StatusPill("No key", tone = StatusTone.WARNING, showDot = true)
                            }
                        }

                        geminiProvider?.testResult?.let { resultMsg ->
                            Text(
                                text = resultMsg,
                                style = type.meta,
                                color = if (geminiProvider.testOk) ReetuColors.success else ReetuColors.danger,
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "AI providers & models",
                        subtitle = providerSummary(state.providers, settings),
                        value = activeModel?.label,
                        icon = Icons.Outlined.Psychology,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.PROVIDERS) },
                    )
                }

                // 5) System, Behavior & Automation
                SectionHeader("System & Behavior")
                SettingsGroup {
                    SettingToggleRow(
                        title = "Start on Boot",
                        subtitle = "Restore Reet companion automatically after phone restart",
                        checked = settings.startOnBoot,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(startOnBoot = enabled) }
                        },
                        icon = Icons.Outlined.PowerSettingsNew,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Show on Lock Screen",
                        subtitle = "Keep Reet app window accessible over lock screen (note: Android restricts floating overlays on lock screen)",
                        checked = settings.showOnLockScreen,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(showOnLockScreen = enabled) }
                        },
                        icon = Icons.Outlined.Lock,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Vibrate on Tap",
                        subtitle = "Gentle haptic feedback when tapping Reet",
                        checked = settings.vibrateOnTap,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(vibrateOnTap = enabled) }
                        },
                        icon = Icons.Outlined.Vibration,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Sound Effects",
                        subtitle = "Soft tap chime when interacting with Reet",
                        checked = settings.soundEffectsEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(soundEffectsEnabled = enabled) }
                        },
                        icon = Icons.Outlined.VolumeUp,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Background voice listening",
                        subtitle = "Keep listening while floating over other apps",
                        checked = settings.backgroundListeningEnabled,
                        onCheckedChange = onToggleBackgroundListening,
                        icon = Icons.Outlined.RecordVoiceOver,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Proactive check-ins",
                        subtitle = "Sweet check-ins (8 AM–10 PM) remembered in local memory",
                        checked = settings.proactiveCheckinsEnabled,
                        onCheckedChange = onToggleProactiveCheckins,
                        icon = Icons.Outlined.AutoAwesome,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Notifications",
                        subtitle = "Reply-ready alerts when app is in background",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = onToggleNotifications,
                        icon = Icons.Outlined.Notifications,
                    )
                }

                // 6) Permissions (Green/Red live status)
                SectionHeader("Permissions")
                SettingsGroup {
                    SettingRow(
                        title = "Overlay",
                        subtitle = "Display Reet floating over other apps",
                        icon = Icons.Outlined.Layers,
                        trailing = { PermissionStatusChip(granted = perms.overlayGranted) },
                        onClick = { runCatching { PermissionHub.openOverlaySettings(context) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Accessibility",
                        subtitle = "Tap, scroll, type, and automate phone controls",
                        icon = Icons.Outlined.TouchApp,
                        trailing = { PermissionStatusChip(granted = perms.accessibilityOn) },
                        onClick = { runCatching { PermissionHub.openAccessibilitySettings(context) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Microphone",
                        subtitle = "Listen for voice commands & wake word",
                        icon = Icons.Outlined.Mic,
                        trailing = { PermissionStatusChip(granted = perms.micGranted) },
                        onClick = onRequestMicPermission,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Notification",
                        subtitle = "Show floating service status & reminder alerts",
                        icon = Icons.Outlined.Notifications,
                        trailing = { PermissionStatusChip(granted = perms.notificationsGranted) },
                        onClick = onRequestNotificationPermission,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Full Permissions Center",
                        subtitle = "Battery, DND, screen vision & optional runtime access",
                        value = "${permsSummary.readyCount}/${permsSummary.totalCount} ready",
                        icon = Icons.Outlined.Security,
                        showChevron = true,
                        onClick = onOpenPermissions,
                    )
                }

                // Subpages for advanced controls
                SectionHeader("Advanced & Data")
                SettingsGroup {
                    SettingRow(
                        title = "Voice & TTS engines",
                        subtitle = "${settings.ttsProvider.label} · ${settings.speechLanguage}",
                        icon = Icons.Outlined.RecordVoiceOver,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.VOICE) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Persona, instructions & phone agent",
                        subtitle = "Max ${settings.phoneAgentMaxSteps} steps · custom system prompt",
                        icon = Icons.Outlined.PhoneAndroid,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.PERSONA_AGENT) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Web search & proxy",
                        subtitle = if (settings.proxyEnabled && settings.proxyUrl.isNotBlank()) {
                            "Proxy active"
                        } else {
                            "Search: ${settings.searchProvider.label}"
                        },
                        icon = Icons.Outlined.Language,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.WEB_IMAGE) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Memory",
                        subtitle = "Local preferences and facts remembered on this device",
                        value = "${state.memories.size} facts",
                        icon = Icons.Outlined.Psychology,
                        showChevron = true,
                        onClick = onOpenMemory,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Display & motion",
                        subtitle = "Text size ${(settings.fontScale * 100).toInt()}% · ${if (settings.animations) "Motion on" else "Reduce motion"}",
                        icon = Icons.Outlined.Tune,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.DISPLAY) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Data & usage",
                        subtitle = "Export chats, token usage, clear local data",
                        icon = Icons.Outlined.Storage,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.DATA) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Security & app lock",
                        subtitle = if (settings.biometricLock) "Biometric lock ON" else "Biometric lock off",
                        icon = Icons.Outlined.Lock,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.SECURITY) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Labs & tools",
                        subtitle = "Assistants, Library, Projects, Image generation, Help",
                        icon = Icons.Outlined.Explore,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.LABS) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "About Reetu2.0",
                        subtitle = "Version ${BuildConfig.VERSION_NAME}",
                        icon = Icons.Outlined.Info,
                        showChevron = true,
                        onClick = onOpenAbout,
                    )
                }

                // 7) Reset All Settings
                SectionHeader("Reset")
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Restore theme, character size, animations, voice, wake word, and behavior settings back to defaults. Saved API keys and chats are kept.",
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                        )
                        OutlinedButton(
                            onClick = onRequestResetAll,
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.danger.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ReetuColors.danger.copy(alpha = 0.10f),
                                contentColor = ReetuColors.danger,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Reset All Settings", style = type.label)
                        }
                    }
                }

                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }
}

@Composable
private fun SettingsSliderBlock(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    enabled: Boolean = true,
) {
    val type = LocalReetuTypography.current
    val alpha = if (enabled) 1f else 0.45f
    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = type.body, color = ReetuColors.textPrimary.copy(alpha = alpha))
            Text(valueText, style = type.mono, color = ReetuColors.accent.copy(alpha = alpha))
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = ReetuColors.accent,
                activeTrackColor = ReetuColors.accent,
                inactiveTrackColor = ReetuColors.surface3,
            ),
        )
    }
}

@Composable
private fun PermissionStatusChip(granted: Boolean) {
    val green = if (ReetuColors.isPinkTheme) ReetuColors.success else Color(0xFF34D399)
    val tint = if (granted) green else ReetuColors.danger
    StatusPill(
        text = if (granted) "Granted" else "Missing",
        tone = if (granted) StatusTone.SUCCESS else StatusTone.DANGER,
        showDot = true,
        container = tint.copy(alpha = 0.13f),
        content = tint,
    )
}

private fun idleEnumToPose(idle: ReetIdleAnim): ReetPose = when (idle) {
    ReetIdleAnim.BREATHING -> ReetPose.IDLE_BREATHING
    ReetIdleAnim.BLINK -> ReetPose.IDLE_BLINK
    ReetIdleAnim.TAIL_WAG -> ReetPose.IDLE_TAIL_WAG
    ReetIdleAnim.SWAY -> ReetPose.IDLE_SWAY
    ReetIdleAnim.LOOK_AROUND -> ReetPose.IDLE_LOOK_AROUND
    ReetIdleAnim.WINK, ReetIdleAnim.PAW_WAVE -> ReetPose.WINK_WAVE
    ReetIdleAnim.HAPPY_JUMP -> ReetPose.HAPPY_JUMP
    ReetIdleAnim.SHY -> ReetPose.SHY
    ReetIdleAnim.SLEEP -> ReetPose.SLEEPING
    ReetIdleAnim.LOVE -> ReetPose.LOVE_EYES
}

private fun providerSummary(providers: List<ProviderUiState>, settings: AppSettings): String {
    val connected = providers.count { it.isUsable(settings) }
    return when {
        providers.isEmpty() -> "No provider configured"
        connected == 0 -> "${providers.size} configured, none ready"
        else -> "$connected ready · ${providers.size} total"
    }
}

@Composable
private fun WebSearchProxyPage(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val settings = state.settings
    // Typed secrets stay in plain remember (not saved instance state).
    var searchKey by remember { mutableStateOf("") }
    var imageKey by remember { mutableStateOf("") }
    var proxyToken by remember { mutableStateOf("") }
    // Keystore decryption runs on Dispatchers.IO, never during composition on Main.
    val searchMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.searchKeyMasked()
    }
    val imageMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.imageKeyMasked()
    }
    val proxyMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.proxyTokenMasked()
    }

    SettingsPageScaffold(title = "Web search & proxy", onBack = onBack) {
        state.message?.let { msg ->
            InlineBanner(message = msg, tone = StatusTone.ACCENT, onDismiss = viewModel::dismissMessage)
        }
        SectionHeader("Web search")
        SettingsGroup {
            Column(
                modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReetuSelectionRow(
                    label = "Search provider",
                    value = settings.searchProvider.label,
                    options = SearchProviderType.entries.map { it.name to it.label },
                    onSelect = { name ->
                        viewModel.updateSettings { it.copy(searchProvider = SearchProviderType.valueOf(name)) }
                    },
                )
                if (settings.searchProvider == SearchProviderType.CUSTOM) {
                    OutlinedTextField(
                        value = settings.searchEndpoint,
                        onValueChange = { value -> viewModel.updateSettings { it.copy(searchEndpoint = value) } },
                        label = { Text("Custom search endpoint") },
                        singleLine = true,
                        textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = reetuTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = searchKey,
                    onValueChange = { searchKey = it },
                    label = { Text("Search API key") },
                    placeholder = { Text(savedKeyPlaceholder(searchMasked, "Not set")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            if (searchKey.isNotBlank()) {
                                viewModel.setSearchKey(searchKey)
                                searchKey = ""
                                viewModel.notify("Search key saved.")
                            } else {
                                viewModel.notify("Type a key first.")
                            }
                        },
                    ) { Text("Save search key", color = ReetuColors.accent) }
                    if (searchMasked?.isNotBlank() == true) StatusPill("Key saved", tone = StatusTone.SUCCESS)
                }
                if (searchMasked?.isNotBlank() == true) {
                    TextButton(onClick = viewModel::clearSearchKey) {
                        Text("Clear saved search key", color = ReetuColors.danger)
                    }
                }
            }
        }

        SectionHeader("Image generation (Labs)")
        SettingsGroup {
            Column(
                modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReetuSelectionRow(
                    label = "Provider",
                    value = settings.imageProvider.label,
                    options = ImageProviderType.entries.map { it.name to it.label },
                    onSelect = { name ->
                        viewModel.updateSettings { it.copy(imageProvider = ImageProviderType.valueOf(name)) }
                    },
                )
                OutlinedTextField(
                    value = settings.imageEndpoint,
                    onValueChange = { value -> viewModel.updateSettings { it.copy(imageEndpoint = value) } },
                    label = { Text("Image endpoint") },
                    placeholder = { Text("https://api.openai.com/v1/images/generations") },
                    singleLine = true,
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = imageKey,
                    onValueChange = { imageKey = it },
                    label = { Text("Image API key") },
                    placeholder = { Text(savedKeyPlaceholder(imageMasked, "Not set")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            if (imageKey.isNotBlank()) {
                                viewModel.setImageKey(imageKey)
                                imageKey = ""
                                viewModel.notify("Image key saved.")
                            } else {
                                viewModel.notify("Type a key first.")
                            }
                        },
                    ) { Text("Save image key", color = ReetuColors.accent) }
                    if (imageMasked?.isNotBlank() == true) StatusPill("Key saved", tone = StatusTone.SUCCESS)
                }
                if (imageMasked?.isNotBlank() == true) {
                    TextButton(onClick = viewModel::clearImageKey) {
                        Text("Clear saved image key", color = ReetuColors.danger)
                    }
                }
            }
        }

        SectionHeader("Backend proxy")
        SettingsGroup {
            SettingToggleRow(
                title = "Use backend proxy",
                subtitle = "Route AI requests through your own proxy server",
                checked = settings.proxyEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(proxyEnabled = enabled) } },
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            Column(
                modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = settings.proxyUrl,
                    onValueChange = { value -> viewModel.updateSettings { it.copy(proxyUrl = value) } },
                    label = { Text("Proxy base URL") },
                    placeholder = { Text("https://your-server.example") },
                    singleLine = true,
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = proxyToken,
                    onValueChange = { proxyToken = it },
                    label = { Text("Client token (optional)") },
                    placeholder = { Text(savedKeyPlaceholder(proxyMasked, "Not set")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            if (proxyToken.isNotBlank()) {
                                viewModel.setProxyToken(proxyToken)
                                proxyToken = ""
                                viewModel.notify("Proxy token saved.")
                            } else {
                                viewModel.notify("Type a token first.")
                            }
                        },
                    ) { Text("Save token", color = ReetuColors.accent) }
                    if (proxyMasked?.isNotBlank() == true) StatusPill("Token saved", tone = StatusTone.SUCCESS)
                }
                if (proxyMasked?.isNotBlank() == true) {
                    TextButton(onClick = viewModel::clearProxyToken) {
                        Text("Clear saved proxy token", color = ReetuColors.danger)
                    }
                }
            }
        }
        Spacer(Modifier.height(ReetuSpacing.lg))
    }
}

@Composable
private fun DisplaySettingsPage(
    state: SettingsUiState,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val settings = state.settings
    SettingsPageScaffold(title = "Display & motion", onBack = onBack) {
        SectionHeader("Typography")
        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Text scale", style = type.body, color = ReetuColors.textPrimary)
                    Text("${(settings.fontScale * 100).toInt()}%", style = type.mono, color = ReetuColors.accent)
                }
                Slider(
                    value = settings.fontScale,
                    onValueChange = { value -> onUpdate { it.copy(fontScale = value) } },
                    valueRange = 0.85f..1.3f,
                    steps = 8,
                    colors = SliderDefaults.colors(
                        thumbColor = ReetuColors.accent,
                        activeTrackColor = ReetuColors.accent,
                        inactiveTrackColor = ReetuColors.surface3,
                    ),
                )
            }
        }

        SectionHeader("Motion")
        SettingsGroup {
            SettingToggleRow(
                title = "Animations",
                subtitle = "Orb pulse, state transitions, and step cards (also respects Android animator scale)",
                checked = settings.animations,
                onCheckedChange = { enabled -> onUpdate { it.copy(animations = enabled) } },
            )
        }
    }
}

@Composable
private fun DataPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onClear: () -> Unit,
) {
    val type = LocalReetuTypography.current
    SettingsPageScaffold(title = "Data & usage", onBack = onBack) {
        InlineBanner(
            message = "Chats, attachments, saved memories, notes, reminders, and usage counters are stored locally in this app unless you enable cloud sync.",
            tone = StatusTone.ACCENT,
        )
        SectionHeader("Usage")
        SettingsGroup {
            UsageRow("Requests today", state.usage.requestsToday.toString())
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            UsageRow("Input tokens today", state.usage.tokensInToday.toString())
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            UsageRow("Output tokens today", state.usage.tokensOutToday.toString())
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            UsageRow("Requests all time", state.usage.requestsTotal.toString())
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            UsageRow("Total tokens", (state.usage.tokensInTotal + state.usage.tokensOutTotal).toString())
        }
        SectionHeader("Export")
        SettingsGroup {
            SettingRow(
                title = "Export all chats as TXT",
                subtitle = "Opens Android share sheet",
                icon = Icons.Outlined.Description,
                showChevron = true,
                onClick = onExport,
            )
        }
        SectionHeader("Danger zone")
        SettingsGroup {
            SettingRow(
                title = "Clear all local data",
                subtitle = "Deletes chats, messages, projects, library items, memories, notes, reminders, and usage counters",
                icon = Icons.Outlined.Delete,
                onClick = onClear,
            )
        }
        Text(
            text = "Provider settings and API keys are kept (keys stay encrypted in Android Keystore). Token counts are measured from provider responses or estimated locally.",
            style = type.meta,
            color = ReetuColors.textMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(ReetuSpacing.lg))
    }
}

@Composable
private fun UsageRow(label: String, value: String) {
    val type = LocalReetuTypography.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ReetuSpacing.md, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = type.bodySmall.copy(color = ReetuColors.textPrimary), modifier = Modifier.weight(1f))
        Text(value, style = type.mono, color = ReetuColors.accent)
    }
}

@Composable
private fun SecurityPage(
    state: SettingsUiState,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val settings = state.settings
    val context = LocalContext.current
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val available = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    SettingsPageScaffold(title = "Security & privacy", onBack = onBack) {
        message?.let {
            InlineBanner(message = it, tone = StatusTone.WARNING, onDismiss = { message = null })
        }
        SettingsGroup {
            SettingToggleRow(
                title = "Biometric app lock",
                subtitle = if (available) {
                    "Require fingerprint or face unlock when Reetu2.0 opens"
                } else {
                    "No biometric unlock enrolled on this device"
                },
                checked = settings.biometricLock,
                onCheckedChange = { enabled ->
                    if (enabled && !available) {
                        message = "Set up a fingerprint or face unlock in phone settings first."
                    } else {
                        onUpdate { it.copy(biometricLock = enabled) }
                    }
                },
            )
        }
        SectionHeader("Privacy guarantees")
        SettingsGroup {
            SettingRow(
                title = "API keys",
                subtitle = "Encrypted with Android Keystore AES-GCM; excluded from backups",
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Local-first storage",
                subtitle = "No Reetu account, ads, or analytics. Local data has allowBackup=false.",
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Default Free AI",
                subtitle = "Without your own provider key, prompts are sent over the internet to a public third-party endpoint (currently text.pollinations.ai). Add a key or configure your own proxy for control.",
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Free Pro Female Voice",
                subtitle = "Default free professional Hindi + English female voice (Swara/Neerja/Aria/Jenny/Hollie) sends reply text to a third-party Hugging Face Space. Optional ElevenLabs or Fish Audio engines are online-only; no offline Android TTS fallback.",
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Cloud memory sync",
                subtitle = "Off by default. If enabled, memories sync only to the Firebase project you configure.",
            )
        }
    }
}

@Composable
private fun LabsPage(
    onBack: () -> Unit,
    onOpenExplore: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenImageGen: () -> Unit,
    onOpenHelp: () -> Unit,
) {
    SettingsPageScaffold(title = "Labs & tools", onBack = onBack) {
        SectionHeader("Secondary tools")
        SettingsGroup {
            SettingRow(
                title = "Explore assistants",
                subtitle = "Specialized system prompt presets",
                icon = Icons.Outlined.Explore,
                showChevron = true,
                onClick = onOpenExplore,
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Projects",
                subtitle = "Shared instructions and reference files",
                icon = Icons.Outlined.Folder,
                showChevron = true,
                onClick = onOpenProjects,
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Library",
                subtitle = "Uploaded attachments and files",
                icon = Icons.Outlined.FolderOpen,
                showChevron = true,
                onClick = onOpenLibrary,
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Create image",
                subtitle = "Text-to-image with configured image provider",
                icon = Icons.Outlined.Image,
                showChevron = true,
                onClick = onOpenImageGen,
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Help & FAQ",
                subtitle = "Quick setup answers",
                icon = Icons.Outlined.HelpOutline,
                showChevron = true,
                onClick = onOpenHelp,
            )
        }
    }
}

@Composable
internal fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ReetuSpacing.maxContentWidth),
        ) {
            TopBar(title = title, onBack = onBack)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
                content = content,
            )
        }
    }
}

@Composable
internal fun ReetuSelectionRow(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    val type = LocalReetuTypography.current
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = true }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = type.body,
                color = ReetuColors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = value,
                style = type.bodySmall,
                color = ReetuColors.accent,
            )
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = ReetuColors.textMuted,
                modifier = Modifier.padding(start = 4.dp).size(18.dp),
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = ReetuColors.surface2,
        ) {
            options.forEach { (code, title) ->
                DropdownMenuItem(
                    text = { Text(title, style = type.bodySmall, color = ReetuColors.textPrimary) },
                    onClick = {
                        open = false
                        onSelect(code)
                    },
                    trailingIcon = {
                        if (code == value || title == value) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = ReetuColors.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}

/** Shared placeholder text while a Keystore-backed key mask loads asynchronously. */
internal fun savedKeyPlaceholder(masked: String?, emptyHint: String): String = when {
    masked == null -> "Checking saved key…"
    masked.isBlank() -> emptyHint
    else -> "Saved: $masked"
}

@Composable
internal fun reetuTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = ReetuColors.surface2,
    unfocusedContainerColor = ReetuColors.surface2,
    focusedBorderColor = ReetuColors.accent,
    unfocusedBorderColor = ReetuColors.hairline,
    focusedTextColor = ReetuColors.textPrimary,
    unfocusedTextColor = ReetuColors.textPrimary,
    focusedLabelColor = ReetuColors.accent,
    unfocusedLabelColor = ReetuColors.textSecondary,
    cursorColor = ReetuColors.accent,
)

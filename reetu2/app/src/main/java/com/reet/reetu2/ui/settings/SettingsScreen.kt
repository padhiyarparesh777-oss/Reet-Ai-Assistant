package com.reet.reetu2.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Build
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
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.ai.HostedFreeLlmApi
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.CompanionVisualMode
import com.reet.reetu2.core.DashboardOrientation
import com.reet.reetu2.core.HudDashboardMode
import com.reet.reetu2.core.ImageProviderType
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.ReetAnimSpeed
import com.reet.reetu2.core.ReetIdleAnim
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.notifications.NotificationFeedBus
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.LongPressAdvancedCard
import com.reet.reetu2.ui.components.QuickChip
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingRow
import com.reet.reetu2.ui.components.SettingToggleRow
import com.reet.reetu2.ui.components.SettingsGridCard
import com.reet.reetu2.ui.components.SettingsGridPair
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.SettingsQuickToggleCard
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.hud.coreSummary
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.ProviderUiState
import com.reet.reetu2.vm.SettingsUiState
import com.reet.reetu2.vm.SettingsViewModel
import com.reet.reetu2.voice.GeminiVoiceCatalog
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsPage {
    ROOT,
    ACCOUNT,
    PROVIDERS,
    VOICE,
    PERSONA_AGENT,
    WEB_IMAGE,
    DISPLAY,
    DATA,
    SECURITY,
    LABS,
    DEVELOPER,
    GUARDIAN,
    TERMINAL,
}

enum class SettingsStartPage { ROOT, ACCOUNT, PROVIDERS, WEB_IMAGE, SPECIAL_FEATURES, SECURITY }

private fun pageForStart(startPage: SettingsStartPage): SettingsPage = when (startPage) {
    SettingsStartPage.ROOT -> SettingsPage.ROOT
    SettingsStartPage.ACCOUNT -> SettingsPage.ACCOUNT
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
    // A deep-linked start page (e.g. opened from Image generation or a notification) exits
    // Settings when going back instead of dropping the user onto the Settings root.
    val deepLinkPage = remember(startPage) {
        if (startPage == SettingsStartPage.ROOT) null else pageForStart(startPage)
    }
    var editingProviderId by rememberSaveable { mutableStateOf("") }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmResetAll by rememberSaveable { mutableStateOf(false) }
    var perms by remember { mutableStateOf(PermissionHub.snapshot(context)) }

    fun navigateTo(target: SettingsPage) {
        pageName = target.name
    }

    fun navigateBack() {
        when {
            page == SettingsPage.ROOT || page == deepLinkPage -> onBack()
            page == SettingsPage.GUARDIAN || page == SettingsPage.TERMINAL -> navigateTo(SettingsPage.DEVELOPER)
            else -> navigateTo(SettingsPage.ROOT)
        }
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

    BackHandler { navigateBack() }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val isPopBack = targetState == SettingsPage.ROOT ||
                ((initialState == SettingsPage.GUARDIAN || initialState == SettingsPage.TERMINAL) &&
                    targetState == SettingsPage.DEVELOPER)
            if (!animations) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else if (!isPopBack) {
                (fadeIn(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) +
                    slideInHorizontally(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) { (it * 0.14f).toInt() } +
                    scaleIn(initialScale = 0.97f, animationSpec = tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing))) togetherWith
                    (fadeOut(tween(170)) +
                        slideOutHorizontally(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) { -(it * 0.06f).toInt() })
            } else {
                (fadeIn(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) +
                    slideInHorizontally(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) { -(it * 0.10f).toInt() }) togetherWith
                    (fadeOut(tween(180)) +
                        slideOutHorizontally(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) { (it * 0.14f).toInt() } +
                        scaleOut(targetScale = 0.97f, animationSpec = tween(190)))
            }
        },
        label = "settingsSubpage",
    ) { current ->
        when (current) {
            SettingsPage.ROOT -> SettingsRoot(
                state = state,
                perms = perms,
                onBack = onBack,
                onPage = { navigateTo(it) },
                onOpenPermissions = onOpenPermissions,
                onOpenMemory = onOpenMemory,
                onOpenAbout = onOpenAbout,
                onOpenHelp = onOpenHelp,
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
                                "Floating orb tap-to-talk on — mic opens only when you tap."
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
                onUpdate = viewModel::updateSettings,
                onRequestResetAll = { confirmResetAll = true },
                onDismissMessage = viewModel::dismissMessage,
            )

            SettingsPage.ACCOUNT -> AccountScreen(
                state = state,
                viewModel = viewModel,
                onBack = { navigateBack() },
            )

            SettingsPage.PROVIDERS -> ProvidersScreen(
                state = state,
                viewModel = viewModel,
                editingProviderId = editingProviderId.ifBlank { null },
                onEditProvider = { editingProviderId = it.orEmpty() },
                onBack = { navigateBack() },
            )

            SettingsPage.VOICE -> VoiceSettingsScreen(
                state = state,
                viewModel = viewModel,
                onUpdate = viewModel::updateSettings,
                onBack = { navigateBack() },
            )

            SettingsPage.PERSONA_AGENT -> PersonaAgentScreen(
                state = state,
                onUpdate = viewModel::updateSettings,
                onOpenVoice = { navigateTo(SettingsPage.VOICE) },
                onBack = { navigateBack() },
            )

            SettingsPage.WEB_IMAGE -> WebSearchProxyPage(
                state = state,
                viewModel = viewModel,
                onBack = { navigateBack() },
            )

            SettingsPage.DISPLAY -> DisplaySettingsPage(
                state = state,
                onUpdate = viewModel::updateSettings,
                onBack = { navigateBack() },
            )

            SettingsPage.DATA -> DataPage(
                state = state,
                onBack = { navigateBack() },
                onExport = viewModel::exportAllChats,
                onClear = { confirmClear = true },
            )

            SettingsPage.SECURITY -> SecurityPage(
                state = state,
                onUpdate = viewModel::updateSettings,
                onBack = { navigateBack() },
            )

            SettingsPage.LABS -> LabsPage(
                onBack = { navigateBack() },
                onOpenExplore = onOpenExplore,
                onOpenLibrary = onOpenLibrary,
                onOpenProjects = onOpenProjects,
                onOpenImageGen = onOpenImageGen,
                onOpenHelp = onOpenHelp,
            )

            SettingsPage.DEVELOPER -> DeveloperToolsPage(
                onBack = { navigateBack() },
                onOpenGuardian = { navigateTo(SettingsPage.GUARDIAN) },
                onOpenTerminal = { navigateTo(SettingsPage.TERMINAL) },
            )

            SettingsPage.GUARDIAN -> GuardianDashboardScreen(
                onBack = { navigateBack() },
            )

            SettingsPage.TERMINAL -> TermuxTerminalScreen(
                onBack = { navigateBack() },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsRoot(
    state: SettingsUiState,
    perms: PermissionSnapshot,
    onBack: () -> Unit,
    onPage: (SettingsPage) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenHelp: () -> Unit,
    onToggleFloatingOrb: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleBackgroundListening: (Boolean) -> Unit,
    onToggleProactiveCheckins: (Boolean) -> Unit,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onRequestResetAll: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val context = LocalContext.current
    val guardian = remember(context) { (context.applicationContext as com.reet.reetu2.ReetApp).guardian }
    val guardianStats by guardian.stats.collectAsStateWithLifecycle()
    val guardianConfig by guardian.config.collectAsStateWithLifecycle()
    val guardianBadge = when {
        !guardianConfig.enabled -> "OFF"
        guardianConfig.paused -> "PAUSED"
        else -> "ACTIVE"
    }
    val settings = state.settings
    val permsSummary = perms.coreSummary()
    val usableModels = remember(state.providers, settings) { state.usableModels() }
    val activeModel = remember(usableModels, settings.activeModelKey) {
        ModelCatalog.resolveActive(usableModels, settings.activeModelKey)
    }
    val activeAgent = remember(settings) { AgentConfigPolicy.activeAgent(settings) }
    val activeProfile = remember(settings, activeAgent) {
        AgentConfigPolicy.profileFor(settings, activeAgent)
    }
    val enforcedGeminiVoice = remember(activeAgent, activeProfile.geminiVoiceName) {
        GeminiVoiceCatalog.enforceVoiceForAgent(activeAgent, activeProfile.geminiVoiceName)
    }
    val liveSpec = remember(settings.geminiLiveModel) {
        GeminiVoiceCatalog.liveModelSpec(settings.geminiLiveModel)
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
                .widthIn(max = ReetuSpacing.maxContentWidth),
        ) {
            TopBar(title = "Settings", onBack = onBack)

            var settingsQuery by rememberSaveable { mutableStateOf("") }
            val searchableItems = remember {
                listOf(
                    Triple("Account & Profile", "Google sign-in, name, email", SettingsPage.ACCOUNT),
                    Triple("AI Agents", "Reet AI / Jarvis AI personality, modes, auto-switch", SettingsPage.PERSONA_AGENT),
                    Triple("Voice & Gemini Live", "Live voice engine, barge-in, speech language", SettingsPage.VOICE),
                    Triple("AI Models & Providers", "Groq, OpenRouter, Gemini, DeepSeek, Ollama, LM Studio", SettingsPage.PROVIDERS),
                    Triple("Theme & HUD", "Emerald dark, Pink cute, Jarvis cyber, font scale, animations", SettingsPage.DISPLAY),
                    Triple("Web Search & Images", "Web search endpoint, image generation provider", SettingsPage.WEB_IMAGE),
                    Triple("Data & Usage", "Exports, token usage, local storage", SettingsPage.DATA),
                    Triple("Security & Lock", "Biometric lock, screen privacy", SettingsPage.SECURITY),
                    Triple("System Guardian & Logs", "Real-time AI bug hunter & error diagnostics", SettingsPage.GUARDIAN),
                    Triple("Termux Terminal", "Local HTTP API & RUN_COMMAND Linux bridge", SettingsPage.TERMINAL),
                    Triple("Developer Tools", "Diagnostics, Guardian, Termux Terminal", SettingsPage.DEVELOPER),
                    Triple("Labs & Automation", "Experimental controls & background features", SettingsPage.LABS),
                )
            }
            val cleanQuery = settingsQuery.trim().lowercase()
            val searchMatches = remember(cleanQuery, searchableItems) {
                if (cleanQuery.isEmpty()) emptyList()
                else searchableItems.filter { (t, d, _) ->
                    t.lowercase().contains(cleanQuery) || d.lowercase().contains(cleanQuery)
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
                OutlinedTextField(
                    value = settingsQuery,
                    onValueChange = { settingsQuery = it },
                    placeholder = { Text("Search settings…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(ReetuRadius.md),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (cleanQuery.isNotEmpty()) {
                    SectionHeader("Search results (${searchMatches.size})")
                    if (searchMatches.isEmpty()) {
                        Text(
                            text = "No matching settings.",
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        SettingsGroup {
                            searchMatches.forEachIndexed { idx, (title, subtitle, targetPage) ->
                                if (idx > 0) HorizontalDivider(color = ReetuColors.hairline)
                                SettingRow(
                                    title = title,
                                    subtitle = subtitle,
                                    onClick = {
                                        settingsQuery = ""
                                        onPage(targetPage)
                                    },
                                )
                            }
                        }
                    }
                    return@Column
                }

                state.message?.let { message ->
                    InlineBanner(
                        message = message,
                        tone = StatusTone.ACCENT,
                        onDismiss = onDismissMessage,
                    )
                }

                // 1) Account & AI Agents
                SectionHeader("Account & Agents")
                SettingsGridPair(
                    left = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = when {
                                settings.userName.isNotBlank() -> settings.userName
                                settings.userEmail.isNotBlank() -> settings.userEmail
                                else -> "Account"
                            },
                            subtitle = when {
                                settings.googleAccountId.isNotBlank() ->
                                    settings.userEmail.ifBlank { "Google linked" }
                                settings.userName.isNotBlank() || settings.userEmail.isNotBlank() ->
                                    "Local profile"
                                else -> "Google sign-in & profile"
                            },
                            icon = Icons.Outlined.AccountCircle,
                            badge = if (settings.googleAccountId.isNotBlank()) "Google" else null,
                            highlighted = settings.googleAccountId.isNotBlank(),
                            onClick = { onPage(SettingsPage.ACCOUNT) },
                        )
                    },
                    right = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "AI Agents",
                            subtitle = "${activeProfile.mode.label} · ${enforcedGeminiVoice.name}",
                            icon = Icons.Outlined.Psychology,
                            badge = activeAgent.shortName,
                            accentColor = ReetuColors.hudGreen,
                            highlighted = true,
                            onClick = { onPage(SettingsPage.PERSONA_AGENT) },
                        )
                    },
                )

                // 2) Core Intelligence, Voice & Diagnostics Grid
                SectionHeader("Intelligence, Voice & Monitor")
                SettingsGridPair(
                    left = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Voice & Live",
                            subtitle = "${liveSpec.displayName} · ${enforcedGeminiVoice.name}",
                            icon = Icons.Outlined.RecordVoiceOver,
                            badge = if (settings.voiceEnabled) "ON" else "OFF",
                            highlighted = settings.voiceEnabled,
                            onClick = { onPage(SettingsPage.VOICE) },
                        )
                    },
                    right = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "AI Models",
                            subtitle = activeModel?.label ?: providerSummary(state.providers, settings),
                            icon = Icons.Outlined.AutoAwesome,
                            badge = "${usableModels.size}",
                            onClick = { onPage(SettingsPage.PROVIDERS) },
                        )
                    },
                )
                SettingsGridPair(
                    left = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Memories",
                            subtitle = "On-device facts & context",
                            icon = Icons.Outlined.Psychology,
                            badge = "${state.memories.size}",
                            onClick = onOpenMemory,
                        )
                    },
                    right = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Theme & HUD",
                            subtitle = "${settings.hudDashboardMode.label} · ${(settings.fontScale * 100).toInt()}%",
                            icon = Icons.Outlined.Palette,
                            badge = if (settings.cutePinkThemeEnabled) "Pink" else "Green",
                            onClick = { onPage(SettingsPage.DISPLAY) },
                        )
                    },
                )
                SettingsGridPair(
                    left = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Permissions",
                            subtitle = "Listener ${if (perms.notificationListenerGranted) "ON" else "OFF"} · system access",
                            icon = Icons.Outlined.Security,
                            badge = "${permsSummary.readyCount}/${permsSummary.totalCount}",
                            accentColor = if (permsSummary.readyCount >= permsSummary.totalCount) ReetuColors.success else ReetuColors.warning,
                            onClick = onOpenPermissions,
                        )
                    },
                    right = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "System Guardian",
                            subtitle = "${guardianStats.totalErrors} errors · ${guardianStats.bugsUnresolved} open",
                            icon = Icons.Outlined.BugReport,
                            badge = guardianBadge,
                            accentColor = if (guardianStats.bugsUnresolved > 0) ReetuColors.warning else ReetuColors.hudGreen,
                            highlighted = guardianConfig.enabled && !guardianConfig.paused,
                            onClick = { onPage(SettingsPage.DEVELOPER) },
                        )
                    },
                )

                // 3) System, Privacy & Tools Grid
                SectionHeader("System, Privacy & Tools")
                SettingsGridPair(
                    left = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Data & Usage",
                            subtitle = "Exports, tokens & local storage",
                            icon = Icons.Outlined.Storage,
                            onClick = { onPage(SettingsPage.DATA) },
                        )
                    },
                    right = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Security & Lock",
                            subtitle = if (settings.biometricLock) "Biometric lock active" else "Screen & privacy lock",
                            icon = Icons.Outlined.Lock,
                            badge = if (settings.biometricLock) "ON" else null,
                            highlighted = settings.biometricLock,
                            onClick = { onPage(SettingsPage.SECURITY) },
                        )
                    },
                )
                SettingsGridPair(
                    left = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Web & Proxy",
                            subtitle = if (settings.proxyEnabled && settings.proxyUrl.isNotBlank()) "Proxy active" else settings.searchProvider.label,
                            icon = Icons.Outlined.Language,
                            onClick = { onPage(SettingsPage.WEB_IMAGE) },
                        )
                    },
                    right = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Labs & Tools",
                            subtitle = "Assistants, Library, Projects",
                            icon = Icons.Outlined.Explore,
                            onClick = { onPage(SettingsPage.LABS) },
                        )
                    },
                )
                SettingsGridPair(
                    left = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "About Reetu2.0",
                            subtitle = "App build & diagnostics",
                            icon = Icons.Outlined.Info,
                            badge = "v${BuildConfig.VERSION_NAME}",
                            onClick = onOpenAbout,
                        )
                    },
                    right = { m ->
                        SettingsGridCard(
                            modifier = m,
                            title = "Help & FAQ",
                            subtitle = "Setup guides & quick help",
                            icon = Icons.Outlined.HelpOutline,
                            onClick = onOpenHelp,
                        )
                    },
                )

                // 4) Quick System Toggles Grid
                SectionHeader("Quick Controls")
                SettingsGridPair(
                    left = { m ->
                        SettingsQuickToggleCard(
                            modifier = m,
                            title = "Floating Orb",
                            subtitle = "Overlay Reet on all apps",
                            icon = Icons.Outlined.Layers,
                            checked = settings.floatingPetEnabled,
                            onCheckedChange = onToggleFloatingOrb,
                        )
                    },
                    right = { m ->
                        SettingsQuickToggleCard(
                            modifier = m,
                            title = "Start on Boot",
                            subtitle = "Auto-restore after restart",
                            icon = Icons.Outlined.PowerSettingsNew,
                            checked = settings.startOnBoot,
                            onCheckedChange = { enabled -> onUpdate { it.copy(startOnBoot = enabled) } },
                        )
                    },
                )
                SettingsGridPair(
                    left = { m ->
                        SettingsQuickToggleCard(
                            modifier = m,
                            title = "Notifications",
                            subtitle = "Background reply alerts",
                            icon = Icons.Outlined.Notifications,
                            checked = settings.notificationsEnabled,
                            onCheckedChange = onToggleNotifications,
                        )
                    },
                    right = { m ->
                        SettingsQuickToggleCard(
                            modifier = m,
                            title = "Orb Tap Mic",
                            subtitle = "Mic opens only on tap",
                            icon = Icons.Outlined.RecordVoiceOver,
                            checked = settings.backgroundListeningEnabled,
                            onCheckedChange = onToggleBackgroundListening,
                        )
                    },
                )

                // 5) Non-essential & Power-User settings kept tucked behind Long-Press
                SectionHeader("Hidden Advanced")
                LongPressAdvancedCard(
                    title = "Advanced system, Labs & Reset",
                    subtitle = "Lock screen, haptics, check-ins, web proxy & Reset All · Long-press",
                    icon = Icons.Outlined.Tune,
                ) {
                    SettingToggleRow(
                        title = "Show on Lock Screen",
                        subtitle = "Keep Reet app window accessible over lock screen",
                        checked = settings.showOnLockScreen,
                        onCheckedChange = { enabled -> onUpdate { it.copy(showOnLockScreen = enabled) } },
                        icon = Icons.Outlined.Lock,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Vibrate on Tap",
                        subtitle = "Gentle haptic feedback when tapping Reet",
                        checked = settings.vibrateOnTap,
                        onCheckedChange = { enabled -> onUpdate { it.copy(vibrateOnTap = enabled) } },
                        icon = Icons.Outlined.Vibration,
                    )

                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Proactive check-ins",
                        subtitle = "Sweet check-ins (8 AM–10 PM) remembered locally",
                        checked = settings.proactiveCheckinsEnabled,
                        onCheckedChange = onToggleProactiveCheckins,
                        icon = Icons.Outlined.AutoAwesome,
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
                        title = "Labs & tools",
                        subtitle = "Assistants, Library, Projects, Image generation, Help",
                        icon = Icons.Outlined.Explore,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.LABS) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Restore theme, animations, voice, wake word, and behavior settings back to defaults. Saved API keys and chats are kept.",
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
    valueText: (Float) -> String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onCommit: (Float) -> Unit,
    enabled: Boolean = true,
) {
    val type = LocalReetuTypography.current
    val alpha = if (enabled) 1f else 0.45f
    var dragValue by remember(value) { mutableStateOf<Float?>(null) }
    val shown = (dragValue ?: value).coerceIn(valueRange.start, valueRange.endInclusive)
    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = type.body, color = ReetuColors.textPrimary.copy(alpha = alpha))
            Text(valueText(shown), style = type.mono, color = ReetuColors.accent.copy(alpha = alpha))
        }
        Slider(
            value = shown,
            onValueChange = { dragValue = it },
            onValueChangeFinished = {
                val finalValue = dragValue ?: value
                dragValue = null
                onCommit(finalValue)
            },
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
                    selectedCode = settings.searchProvider.name,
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
                    selectedCode = settings.imageProvider.name,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DisplaySettingsPage(
    state: SettingsUiState,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val settings = state.settings
    SettingsPageScaffold(title = "Dashboard & Appearance", onBack = onBack) {
        SectionHeader("Dashboard & HUD")
        SettingsGroup {
            Column(
                modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Home HUD Mode", style = type.body, color = ReetuColors.textPrimary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HudDashboardMode.entries.forEach { mode ->
                        QuickChip(
                            label = mode.label,
                            selected = settings.hudDashboardMode == mode,
                            onClick = { onUpdate { it.copy(hudDashboardMode = mode) } },
                        )
                    }
                }
                Text("Dashboard Orientation", style = type.bodySmall, color = ReetuColors.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DashboardOrientation.entries.forEach { orient ->
                        QuickChip(
                            label = orient.label,
                            selected = settings.dashboardOrientation == orient,
                            onClick = { onUpdate { it.copy(dashboardOrientation = orient) } },
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingToggleRow(
                title = "Live Notification Feed",
                subtitle = "Show real-time WhatsApp, Gmail, Instagram & Telegram alerts on the dashboard",
                checked = settings.notificationFeedEnabled,
                onCheckedChange = { enabled ->
                    NotificationFeedBus.setFeedEnabled(enabled)
                    onUpdate { it.copy(notificationFeedEnabled = enabled) }
                },
                icon = Icons.Outlined.Notifications,
            )
        }

        SectionHeader("Theme & Typography")
        SettingsGroup {
            SettingToggleRow(
                title = "Cute Pink Theme",
                subtitle = "Soft blossom pink UI vs Obsidian AMOLED mode",
                checked = settings.cutePinkThemeEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(cutePinkThemeEnabled = enabled) } },
                icon = Icons.Outlined.Palette,
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            Column(
                modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Companion Visual", style = type.body, color = ReetuColors.textPrimary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickChip(
                        label = "Kitten Reet",
                        selected = settings.hudDashboardMode == HudDashboardMode.CLASSIC_COMPANION &&
                            !settings.jarvisModeEnabled &&
                            settings.companionVisualMode == CompanionVisualMode.KITTEN_STICKER,
                        onClick = {
                            onUpdate {
                                it.copy(
                                    hudDashboardMode = HudDashboardMode.CLASSIC_COMPANION,
                                    companionVisualMode = CompanionVisualMode.KITTEN_STICKER,
                                )
                            }
                        },
                    )
                    QuickChip(
                        label = "3D Neural Core",
                        selected = settings.companionVisualMode == CompanionVisualMode.OBSIDIAN_ORB ||
                            settings.hudDashboardMode == HudDashboardMode.JARVIS_DASHBOARD ||
                            settings.jarvisModeEnabled,
                        onClick = { onUpdate { it.copy(companionVisualMode = CompanionVisualMode.OBSIDIAN_ORB) } },
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp)) {
                var fontDrag by remember(settings.fontScale) { mutableStateOf<Float?>(null) }
                val shownFont = (fontDrag ?: settings.fontScale).coerceIn(0.85f, 1.3f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Text scale", style = type.body, color = ReetuColors.textPrimary)
                    Text("${(shownFont * 100).toInt()}%", style = type.mono, color = ReetuColors.accent)
                }
                Slider(
                    value = shownFont,
                    onValueChange = { value -> fontDrag = value },
                    onValueChangeFinished = {
                        val finalValue = (fontDrag ?: settings.fontScale).coerceIn(0.85f, 1.3f)
                        fontDrag = null
                        if (finalValue != settings.fontScale) onUpdate { it.copy(fontScale = finalValue) }
                    },
                    valueRange = 0.85f..1.3f,
                    steps = 8,
                    colors = SliderDefaults.colors(
                        thumbColor = ReetuColors.accent,
                        activeTrackColor = ReetuColors.accent,
                        inactiveTrackColor = ReetuColors.surface3,
                    ),
                )
            }
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingToggleRow(
                title = "Animations",
                subtitle = "3D particle orbit, state transitions, and smooth motion",
                checked = settings.animations,
                onCheckedChange = { enabled -> onUpdate { it.copy(animations = enabled) } },
            )
        }

        SectionHeader("Advanced visual tweaks")
        LongPressAdvancedCard(
            title = "Overlay size, idle poses & telemetry",
            subtitle = "Notification previews, eco telemetry, size/opacity, 11 idle poses & edge hide · Long-press",
            icon = Icons.Outlined.Tune,
        ) {
            SettingToggleRow(
                title = "Show Notification Previews",
                subtitle = "Display message snippets and email subjects on dashboard",
                checked = settings.notificationPreviewVisible,
                onCheckedChange = { visible -> onUpdate { it.copy(notificationPreviewVisible = visible) } },
                icon = Icons.Outlined.Security,
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingToggleRow(
                title = "Eco Telemetry Mode",
                subtitle = "Lower system telemetry refresh rate (3.5s) to conserve battery",
                checked = settings.ecoTelemetryMode,
                onCheckedChange = { eco -> onUpdate { it.copy(ecoTelemetryMode = eco) } },
                icon = Icons.Outlined.Tune,
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingsSliderBlock(
                label = "Character Size",
                valueText = { "${it.roundToInt()} dp" },
                value = settings.characterSizeDp,
                valueRange = 50f..250f,
                onCommit = { v ->
                    val rounded = v.roundToInt().toFloat().coerceIn(50f, 250f)
                    if (rounded != settings.characterSizeDp) onUpdate { it.copy(characterSizeDp = rounded) }
                },
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingsSliderBlock(
                label = "Character Opacity",
                valueText = { "${(it * 100).roundToInt()}%" },
                value = settings.characterOpacity,
                valueRange = 0.30f..1.0f,
                onCommit = { v ->
                    val snapped = ((v * 100f).roundToInt() / 100f).coerceIn(0.30f, 1.0f)
                    if (snapped != settings.characterOpacity) onUpdate { it.copy(characterOpacity = snapped) }
                },
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingToggleRow(
                title = "Thought Bubble",
                subtitle = "Cloud thoughts above Reet",
                checked = settings.thoughtBubbleEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(thoughtBubbleEnabled = enabled) } },
                icon = Icons.Outlined.AutoAwesome,
            )
            SettingsSliderBlock(
                label = "Bubble Size",
                valueText = { String.format(Locale.US, "%.2f", it) + "×" },
                value = settings.thoughtBubbleSize,
                valueRange = 0.75f..1.5f,
                enabled = settings.thoughtBubbleEnabled,
                onCommit = { v ->
                    val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.75f, 1.5f)
                    if (snapped != settings.thoughtBubbleSize) onUpdate { it.copy(thoughtBubbleSize = snapped) }
                },
            )
            SettingsSliderBlock(
                label = "Bubble Text Change Time",
                valueText = { "${it.roundToInt()} sec" },
                value = settings.bubbleCycleSeconds.toFloat(),
                valueRange = 3f..30f,
                enabled = settings.thoughtBubbleEnabled,
                onCommit = { v ->
                    val secs = v.roundToInt().coerceIn(3, 30)
                    if (secs != settings.bubbleCycleSeconds) onUpdate { it.copy(bubbleCycleSeconds = secs) }
                },
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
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
                            onClick = { onUpdate { it.copy(animationSpeed = speed) } },
                        )
                    }
                }
            }
            SettingToggleRow(
                title = "Idle Animation",
                subtitle = "Cycle cute poses automatically when idle",
                checked = settings.idleAnimationEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(idleAnimationEnabled = enabled) } },
                icon = Icons.Outlined.AutoAwesome,
            )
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
                                onUpdate { it.copy(enabledIdleAnimations = nextSet) }
                            },
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingToggleRow(
                title = "Auto Hide on Edge",
                subtitle = "Tuck floating companion gently along the screen edge",
                checked = settings.autoHideOnEdge,
                onCheckedChange = { enabled -> onUpdate { it.copy(autoHideOnEdge = enabled) } },
            )
            SettingsSliderBlock(
                label = "Edge Hide %",
                valueText = { "${it.roundToInt()}%" },
                value = settings.edgeHidePercent.toFloat(),
                valueRange = 15f..65f,
                enabled = settings.autoHideOnEdge,
                onCommit = { v ->
                    val pct = v.roundToInt().coerceIn(15, 65)
                    if (pct != settings.edgeHidePercent) onUpdate { it.copy(edgeHidePercent = pct) }
                },
            )
            SettingToggleRow(
                title = "Snap to Edge",
                subtitle = "Magnetically snap floating companion after drag",
                checked = settings.snapToEdge,
                onCheckedChange = { enabled -> onUpdate { it.copy(snapToEdge = enabled) } },
            )
        }
        Spacer(Modifier.height(ReetuSpacing.lg))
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
            UsageRow("REET AI tokens today", state.usage.agentToday(com.reet.reetu2.core.AgentId.REET).tokensToday.toString())
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            UsageRow("JARVIS AI tokens today", state.usage.agentToday(com.reet.reetu2.core.AgentId.JARVIS).tokensToday.toString())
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
    val hostedFreeLlmApi = remember { HostedFreeLlmApi.current() }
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
                subtitle = "No Reetu account, ads, or analytics. Optional Google sign-in saves your name, email and photo only when you connect it. Local data has allowBackup=false.",
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Default Free AI",
                subtitle = if (hostedFreeLlmApi != null) {
                    "Prompts use this build's hosted FreeLLMAPI server (${hostedFreeLlmApi.baseUrl}) or the public Free AI endpoint when no own key is set. Add your own provider key or disable providers for full control."
                } else {
                    "Without your own provider key, prompts are sent over the internet to a public third-party endpoint (currently text.pollinations.ai). Add a key or configure your own proxy for control."
                },
            )
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Gemini Live & Neural Voice",
                subtitle = "Default live voice uses Google Gemini Live AI Agents with dedicated female voices for REET AI and male voices for JARVIS AI.",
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
private fun DeveloperToolsPage(
    onBack: () -> Unit,
    onOpenGuardian: () -> Unit,
    onOpenTerminal: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val guardian = remember(context) { (context.applicationContext as com.reet.reetu2.ReetApp).guardian }
    val stats by guardian.stats.collectAsStateWithLifecycle()
    val config by guardian.config.collectAsStateWithLifecycle()
    var termuxStatus by remember(context) {
        mutableStateOf(com.reet.reetu2.terminal.TermuxCommandExecutor.checkStatus(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                termuxStatus = com.reet.reetu2.terminal.TermuxCommandExecutor.checkStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val statusLabel = when {
        !config.enabled -> "DISABLED"
        config.paused -> "PAUSED"
        else -> "ACTIVE"
    }
    SettingsPageScaffold(title = "Developer Tools", onBack = onBack) {
        SectionHeader("Monitoring & debugging")
        SettingsGroup {
            SettingRow(
                title = "Reet System Guardian",
                subtitle = "$statusLabel · ${stats.totalErrors} error(s) · ${stats.bugsUnresolved} unresolved bug(s)",
                value = statusLabel,
                icon = Icons.Outlined.BugReport,
                showChevron = true,
                onClick = onOpenGuardian,
            )
        }
        SectionHeader("Terminal")
        SettingsGroup {
            SettingRow(
                title = "Termux Terminal",
                subtitle = "Sanctioned RUN_COMMAND API · ${termuxStatus.label.lowercase().replaceFirstChar { it.uppercase() }}",
                value = termuxStatus.label,
                icon = Icons.Outlined.Build,
                showChevron = true,
                onClick = onOpenTerminal,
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
        SectionHeader("Workspace tools")
        SettingsGridPair(
            left = { m ->
                SettingsGridCard(
                    modifier = m,
                    title = "Explore Assistants",
                    subtitle = "Specialized system presets",
                    icon = Icons.Outlined.Explore,
                    onClick = onOpenExplore,
                )
            },
            right = { m ->
                SettingsGridCard(
                    modifier = m,
                    title = "Projects",
                    subtitle = "Shared instructions & files",
                    icon = Icons.Outlined.Folder,
                    onClick = onOpenProjects,
                )
            },
        )
        SettingsGridPair(
            left = { m ->
                SettingsGridCard(
                    modifier = m,
                    title = "Library",
                    subtitle = "Uploaded attachments",
                    icon = Icons.Outlined.FolderOpen,
                    onClick = onOpenLibrary,
                )
            },
            right = { m ->
                SettingsGridCard(
                    modifier = m,
                    title = "Create Image",
                    subtitle = "Text-to-image generator",
                    icon = Icons.Outlined.Image,
                    onClick = onOpenImageGen,
                )
            },
        )
        SettingsGridPair(
            left = { m ->
                SettingsGridCard(
                    modifier = m,
                    title = "Help & FAQ",
                    subtitle = "Quick setup answers",
                    icon = Icons.Outlined.HelpOutline,
                    onClick = onOpenHelp,
                )
            },
        )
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
    selectedCode: String? = null,
) {
    val type = LocalReetuTypography.current
    var open by rememberSaveable { mutableStateOf(false) }
    val activeCode = selectedCode ?: options.firstOrNull { (code, title) ->
        code == value || title == value
    }?.first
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .widthIn(max = 180.dp),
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
                        if (code == activeCode) {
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

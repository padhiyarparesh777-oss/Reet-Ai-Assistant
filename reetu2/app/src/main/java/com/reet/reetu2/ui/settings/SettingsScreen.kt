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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.platform.LocalContext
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
import com.reet.reetu2.core.ImageProviderType
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingRow
import com.reet.reetu2.ui.components.SettingToggleRow
import com.reet.reetu2.ui.components.SettingsGroup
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
                permsSummary = perms.coreSummary(),
                onBack = onBack,
                onPage = { navigateTo(it) },
                onOpenPermissions = onOpenPermissions,
                onOpenMemory = onOpenMemory,
                onOpenAbout = onOpenAbout,
                onToggleFloatingOrb = { enabled ->
                    if (enabled && !Settings.canDrawOverlays(context)) {
                        viewModel.notify("Allow 'Display over other apps' first for the Floating orb.")
                        PermissionHub.openOverlaySettings(context)
                    } else {
                        viewModel.setFloatingPetEnabled(enabled) { persisted ->
                            ReetFloatingPetService.sync(context, persisted)
                            viewModel.notify(
                                if (persisted) "Floating orb active." else "Floating orb hidden.",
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
                                "Background listening needs Floating orb overlay and microphone permission."
                            } else {
                                "Background voice listening on."
                            },
                        )
                    }
                },
                onToggleProactiveCheckins = { enabled ->
                    viewModel.updateSettings { it.copy(proactiveCheckinsEnabled = enabled) }
                    if (enabled && !Settings.canDrawOverlays(context)) {
                        viewModel.notify("Proactive check-ins need Floating orb overlay permission.")
                    }
                },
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

@Composable
private fun SettingsRoot(
    state: SettingsUiState,
    permsSummary: com.reet.reetu2.ui.hud.CorePermissionSummary,
    onBack: () -> Unit,
    onPage: (SettingsPage) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenAbout: () -> Unit,
    onToggleFloatingOrb: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleBackgroundListening: (Boolean) -> Unit,
    onToggleProactiveCheckins: (Boolean) -> Unit,
    onDismissMessage: () -> Unit,
) {
    val settings = state.settings
    val usableModels = remember(state.providers, settings) { state.usableModels() }
    val activeModel = remember(usableModels, settings.activeModelKey) {
        ModelCatalog.resolveActive(usableModels, settings.activeModelKey)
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

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
            ) {
                state.message?.let { message ->
                    InlineBanner(
                        message = message,
                        tone = StatusTone.ACCENT,
                        onDismiss = onDismissMessage,
                    )
                }

                SectionHeader("AI & Voice")
                SettingsGroup {
                    SettingRow(
                        title = "AI providers & models",
                        subtitle = providerSummary(state.providers, settings),
                        value = activeModel?.label,
                        icon = Icons.Outlined.Psychology,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.PROVIDERS) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Voice & wake word",
                        subtitle = "${settings.ttsProvider.label} · ${settings.speechLanguage}",
                        icon = Icons.Outlined.RecordVoiceOver,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.VOICE) },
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
                }

                SectionHeader("Persona & Agent")
                SettingsGroup {
                    val personaLabel = settings.reetuStyle.label
                    SettingRow(
                        title = "Persona & instructions",
                        subtitle = "$personaLabel · ${settings.responseStyle.label} · ${settings.language}",
                        icon = Icons.Outlined.Tune,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.PERSONA_AGENT) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Agent & phone control",
                        subtitle = if (settings.phoneControlEnabled) {
                            "On · max ${settings.phoneAgentMaxSteps} steps"
                        } else {
                            "Off"
                        },
                        icon = Icons.Outlined.PhoneAndroid,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.PERSONA_AGENT) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Floating orb overlay",
                        subtitle = "56dp orb over other apps · tap to talk in place, long-press for menu",
                        checked = settings.floatingPetEnabled,
                        onCheckedChange = onToggleFloatingOrb,
                        icon = Icons.Outlined.Layers,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Background voice listening",
                        subtitle = "Keep listening for voice commands while the orb is over other apps (needs overlay + mic permission)",
                        checked = settings.backgroundListeningEnabled,
                        onCheckedChange = onToggleBackgroundListening,
                        icon = Icons.Outlined.RecordVoiceOver,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Proactive check-ins",
                        subtitle = "Occasionally ask how you're doing (8 AM–10 PM) and remember what you share",
                        checked = settings.proactiveCheckinsEnabled,
                        onCheckedChange = onToggleProactiveCheckins,
                        icon = Icons.Outlined.AutoAwesome,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Quick Settings tile",
                        subtitle = "Add 'Reetu' in Android Quick Settings shade to talk from anywhere",
                        icon = Icons.Outlined.AutoAwesome,
                    )
                }

                SectionHeader("Permissions & Memory")
                SettingsGroup {
                    SettingRow(
                        title = "Permissions Center",
                        subtitle = "Accessibility, overlay, mic, battery & runtime access",
                        value = "${permsSummary.readyCount}/${permsSummary.totalCount} ready",
                        icon = Icons.Outlined.Security,
                        showChevron = true,
                        onClick = onOpenPermissions,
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
                }

                SectionHeader("Data & App")
                SettingsGroup {
                    SettingRow(
                        title = "Display & motion",
                        subtitle = "Text size ${(settings.fontScale * 100).toInt()}% · ${if (settings.animations) "Motion on" else "Reduce motion"}",
                        icon = Icons.Outlined.Tune,
                        showChevron = true,
                        onClick = { onPage(SettingsPage.DISPLAY) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Notifications",
                        subtitle = "Reply-ready alert when app is in background",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = onToggleNotifications,
                        icon = Icons.Outlined.Notifications,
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

                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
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
                title = "Free Girl Voice",
                subtitle = "Default free Hindi + English female voice sends reply text to a third-party Hugging Face Space. No offline Android TTS fallback; ElevenLabs with your key is optional.",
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

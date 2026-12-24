package com.reet.reetu2.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AccentColor
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ImageProviderType
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.ResponseStyle
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.core.ThemeMode
import com.reet.reetu2.core.TranscriptionProviderType
import com.reet.reetu2.core.TtsProviderType
import com.reet.reetu2.ui.components.Avatar
import com.reet.reetu2.ui.components.BannerBar
import com.reet.reetu2.ui.components.ConfirmDialog
import com.reet.reetu2.ui.components.PreferenceRow
import com.reet.reetu2.ui.components.SaveTick
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingsCard
import com.reet.reetu2.ui.components.SimpleTopBar
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.ToggleRow
import com.reet.reetu2.ui.theme.palette
import com.reet.reetu2.vm.ProviderUiState
import com.reet.reetu2.vm.SettingsViewModel
import com.reet.reetu2.voice.NeuralTtsUtils
import com.reet.reetu2.voice.TtsPlayer

private enum class SettingsPage {
    ROOT,
    SPECIAL_FEATURES,
    PROVIDERS,
    WEB_IMAGE,
    PERSONALIZATION,
    APPEARANCE,
    VOICE,
    DATA,
    SECURITY,
    ABOUT,
}

enum class SettingsStartPage { ROOT, PROVIDERS, WEB_IMAGE, SPECIAL_FEATURES }

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    startPage: SettingsStartPage = SettingsStartPage.ROOT,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var page by remember(startPage) {
        mutableStateOf(
            when (startPage) {
                SettingsStartPage.ROOT -> SettingsPage.ROOT
                SettingsStartPage.PROVIDERS -> SettingsPage.PROVIDERS
                SettingsStartPage.WEB_IMAGE -> SettingsPage.WEB_IMAGE
                SettingsStartPage.SPECIAL_FEATURES -> SettingsPage.SPECIAL_FEATURES
            },
        )
    }
    var editingProviderId by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.updateSettings { it.copy(notificationsEnabled = granted) }
        if (!granted) {
            viewModel.notify("Notifications need permission. You can grant it later in system settings.")
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear all local data?",
            message = "Every chat, message, library item and usage counter on this device will be deleted. " +
                "Provider API keys stay saved. This cannot be undone.",
            confirmLabel = "Clear data",
            onDismiss = { confirmClear = false },
            onConfirm = viewModel::clearAllData,
        )
    }

    androidx.activity.compose.BackHandler(enabled = page != SettingsPage.ROOT) { page = SettingsPage.ROOT }

    when (page) {
        SettingsPage.ROOT -> SettingsRoot(
            state = state,
            onBack = onBack,
            onPage = { page = it },
            onToggleNotifications = { enabled ->
                val needsPermission = enabled &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                if (needsPermission) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.updateSettings { it.copy(notificationsEnabled = enabled) }
                }
            },
            onDismissMessage = viewModel::dismissMessage,
        )

        SettingsPage.SPECIAL_FEATURES -> SpecialFeaturesPage(
            state = state,
            viewModel = viewModel,
            onBack = { page = SettingsPage.ROOT },
            onEditProvider = { editingProviderId = it },
            onOpenProviders = { page = SettingsPage.PROVIDERS },
            onOpenWebImage = { page = SettingsPage.WEB_IMAGE },
            onOpenVoice = { page = SettingsPage.VOICE },
        )

        SettingsPage.PROVIDERS -> ProvidersPage(
            state = state,
            onBack = { page = SettingsPage.ROOT },
            onEdit = { editingProviderId = it },
            onAddCustom = viewModel::addCustomProvider,
            onToggle = { config, enabled -> viewModel.setProviderEnabled(config, enabled) },
            onUpdate = viewModel::updateSettings,
        )

        SettingsPage.WEB_IMAGE -> WebImagePage(
            state = state,
            viewModel = viewModel,
            onBack = { page = SettingsPage.ROOT },
        )

        SettingsPage.PERSONALIZATION -> PersonalizationPage(
            state = state,
            onUpdate = viewModel::updateSettings,
            onBack = { page = SettingsPage.ROOT },
        )

        SettingsPage.APPEARANCE -> AppearancePage(
            state = state,
            onUpdate = viewModel::updateSettings,
            onBack = { page = SettingsPage.ROOT },
        )

        SettingsPage.VOICE -> VoiceSettingsPage(
            state = state,
            viewModel = viewModel,
            onUpdate = viewModel::updateSettings,
            onBack = { page = SettingsPage.ROOT },
        )

        SettingsPage.DATA -> DataPage(
            state = state,
            onBack = { page = SettingsPage.ROOT },
            onExport = viewModel::exportAllChats,
            onClear = { confirmClear = true },
        )

        SettingsPage.SECURITY -> SecurityPage(
            state = state,
            onUpdate = viewModel::updateSettings,
            onBack = { page = SettingsPage.ROOT },
        )

        SettingsPage.ABOUT -> AboutPage(onBack = { page = SettingsPage.ROOT })
    }

    val editing = state.providers.firstOrNull { it.config.id == editingProviderId }
    if (editing != null) {
        ProviderEditorDialog(
            provider = editing,
            onDismiss = { editingProviderId = null },
            onSave = { config, key -> viewModel.saveProvider(config, key) },
            onTest = { config, key -> viewModel.testProvider(config, key) },
            onDelete = {
                viewModel.deleteProvider(editing.config)
                editingProviderId = null
            },
        )
    }
}

@Composable
private fun SettingsRoot(
    state: com.reet.reetu2.vm.SettingsUiState,
    onBack: () -> Unit,
    onPage: (SettingsPage) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onDismissMessage: () -> Unit,
) {
    val settings = state.settings
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SimpleTopBar(title = "Settings", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
        ) {
            state.message?.let { message ->
                BannerBar(message = message, onDismiss = onDismissMessage, modifier = Modifier.padding(bottom = 10.dp))
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPage(SettingsPage.PERSONALIZATION) },
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name = settings.userName.ifBlank { "You" }, size = 46)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            settings.userName.ifBlank { "Add your name" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Personalization and custom instructions",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null)
                }
            }

            SectionHeader("AI")
            SettingsCard {
                PreferenceRow(
                    title = "AI providers",
                    subtitle = providerSummary(state.providers),
                    icon = Icons.Outlined.Psychology,
                    onClick = { onPage(SettingsPage.PROVIDERS) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
                PreferenceRow(
                    title = "Web search & image generation",
                    subtitle = webSummary(settings),
                    icon = Icons.Outlined.Language,
                    onClick = { onPage(SettingsPage.WEB_IMAGE) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
            }

            SectionHeader("Special Features")
            SettingsCard {
                PreferenceRow(
                    title = "Special Features",
                    subtitle = buildString {
                        append(if (settings.phoneControlEnabled) "Phone control ON" else "Phone control OFF")
                        append(" · ${state.memories.size} memories")
                        if (settings.cloudSyncEnabled) append(" · Cloud ON")
                    },
                    icon = Icons.Outlined.AutoAwesome,
                    onClick = { onPage(SettingsPage.SPECIAL_FEATURES) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
            }

            SectionHeader("App")
            SettingsCard {
                PreferenceRow(
                    title = "Personalization",
                    subtitle = "Name, instructions, response style, language",
                    icon = Icons.Outlined.Person,
                    onClick = { onPage(SettingsPage.PERSONALIZATION) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
                PreferenceRow(
                    title = "Appearance",
                    subtitle = "${settings.themeMode.label} · ${settings.accent.label}",
                    icon = Icons.Outlined.Palette,
                    onClick = { onPage(SettingsPage.APPEARANCE) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
                PreferenceRow(
                    title = "Voice",
                    subtitle = "Read-aloud speed, language, auto-play",
                    icon = Icons.Outlined.RecordVoiceOver,
                    onClick = { onPage(SettingsPage.VOICE) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
                ToggleRow(
                    title = "Notifications",
                    subtitle = "Reply-ready alert when the app is in the background",
                    checked = settings.notificationsEnabled,
                    onCheckedChange = onToggleNotifications,
                    icon = Icons.Outlined.Notifications,
                )
                PreferenceRow(
                    title = "Data controls",
                    subtitle = "Usage, export, clear local data",
                    icon = Icons.Outlined.Storage,
                    onClick = { onPage(SettingsPage.DATA) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
                PreferenceRow(
                    title = "Security",
                    subtitle = if (settings.biometricLock) "App lock is on" else "Biometric app lock, privacy",
                    icon = Icons.Outlined.Lock,
                    onClick = { onPage(SettingsPage.SECURITY) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
            }

            SectionHeader("More")
            SettingsCard {
                PreferenceRow(
                    title = "About Reetu2.0",
                    subtitle = "Version ${BuildConfig.VERSION_NAME}",
                    icon = Icons.Outlined.Info,
                    onClick = { onPage(SettingsPage.ABOUT) },
                    trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
                )
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

private fun providerSummary(providers: List<ProviderUiState>): String {
    val connected = providers.count {
        it.config.baseUrl.isNotBlank() && (it.hasKey || !it.config.type.requiresKey)
    }
    return when {
        providers.isEmpty() -> "No provider configured"
        connected == 0 -> "${providers.size} configured, none ready"
        else -> "$connected ready · ${providers.size} configured"
    }
}

private fun webSummary(settings: AppSettings): String {
    val search = when (settings.searchProvider) {
        SearchProviderType.NONE -> "Search off"
        else -> settings.searchProvider.label
    }
    val image = when (settings.imageProvider) {
        ImageProviderType.NONE -> "images off"
        else -> settings.imageProvider.label
    }
    return "$search · $image"
}

// ---------------------------------------------------------------------------
// AI providers
// ---------------------------------------------------------------------------

@Composable
private fun ProvidersPage(
    state: com.reet.reetu2.vm.SettingsUiState,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onAddCustom: () -> Unit,
    onToggle: (ProviderConfig, Boolean) -> Unit,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
) {
    SettingsPageScaffold(title = "AI providers", onBack = onBack) {
        Text(
            "Keys are encrypted with the Android Keystore and never leave this device. " +
                "Reetu2.0 includes a built-in Free AI model with no key required, or you can add your own provider keys.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        val proxyActive = state.settings.proxyEnabled && state.settings.proxyUrl.isNotBlank()
        state.providers.forEach { provider ->
            val hasUrl = provider.config.baseUrl.isNotBlank()
            val connected = proxyActive || if (provider.config.type.requiresKey) {
                hasUrl && provider.hasKey
            } else {
                hasUrl
            }
            val missingLabel = if (!hasUrl) "Needs URL" else "Needs key"
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clickable { onEdit(provider.config.id) },
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                provider.config.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.width(8.dp))
                            StatusPill(
                                text = when {
                                    !connected -> missingLabel
                                    !provider.config.enabled -> "Disabled"
                                    else -> "Ready"
                                },
                                container = when {
                                    !connected -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    !provider.config.enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                },
                                content = if (connected && provider.config.enabled) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Text(
                            provider.config.model.ifBlank { "No model id" } + " · " + provider.config.type.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = provider.config.enabled,
                        onCheckedChange = { onToggle(provider.config, it) },
                    )
                }
            }
        }
        TextButton(onClick = onAddCustom) { Text("+ Add custom endpoint") }

        SectionHeader("Fallback model")
        val models = state.providers
            .filter { it.config.enabled }
            .flatMap { ModelCatalog.modelsFor(it.config) }
        val fallbackLabel = models.firstOrNull { it.key == state.settings.fallbackModelKey }
            ?.let { "${it.label} · ${it.providerLabel}" }
            ?: "None"
        SettingsCard {
            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                SelectionRow(
                    label = "Fallback if the first model fails",
                    value = fallbackLabel,
                    options = listOf("" to "None") + models.map {
                        it.key to "${it.label} · ${it.providerLabel}"
                    },
                    onSelect = { key -> onUpdate { it.copy(fallbackModelKey = key) } },
                )
            }
        }
        Text(
            "A fallback is used only when the first model fails before producing any text.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun ProviderEditorDialog(
    provider: ProviderUiState,
    onDismiss: () -> Unit,
    onSave: (ProviderConfig, String?) -> Unit,
    onTest: (ProviderConfig, String) -> Unit,
    onDelete: () -> Unit,
) {
    var label by remember(provider.config.id) { mutableStateOf(provider.config.label) }
    var baseUrl by remember(provider.config.id) { mutableStateOf(provider.config.baseUrl) }
    var model by remember(provider.config.id) { mutableStateOf(provider.config.model) }
    var apiKey by remember(provider.config.id) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(provider.config.label) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    placeholder = {
                        Text(
                            when (provider.config.type) {
                                ProviderType.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
                                ProviderType.ANTHROPIC -> "https://api.anthropic.com/v1"
                                ProviderType.GROQ -> "https://api.groq.com/openai/v1"
                                ProviderType.FREE -> "https://text.pollinations.ai/openai"
                                else -> "https://api.openai.com/v1"
                            },
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model id") },
                    placeholder = {
                        Text(
                            when (provider.config.type) {
                                ProviderType.GROQ -> "e.g. llama-3.3-70b-versatile"
                                ProviderType.FREE -> "e.g. openai-fast"
                                ProviderType.GEMINI -> "e.g. gemini-2.5-flash"
                                ProviderType.ANTHROPIC -> "e.g. claude-sonnet-4-5"
                                else -> "e.g. gpt-4o-mini"
                            },
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = {
                        Text(
                            when {
                                provider.hasKey -> "Replace API key (optional)"
                                !provider.config.type.requiresKey -> "API key (optional)"
                                else -> "API key"
                            },
                        )
                    },
                    placeholder = {
                        Text(
                            when {
                                provider.hasKey -> "A key is already saved"
                                provider.config.type == ProviderType.FREE -> "Not required for Free AI"
                                else -> "Paste your key"
                            },
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (provider.config.type == ProviderType.FREE) {
                        "No API key is required for the built-in Free AI endpoint. Wait briefly if rate-limited, " +
                            "or add your own provider key for dedicated quotas."
                    } else {
                        "Stored with AES-GCM in the Android Keystore. The app sends requests directly to " +
                            "the base URL above, unless the backend proxy is enabled in Web & Image."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (provider.testResult != null) {
                    Text(
                        provider.testResult,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (provider.testOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            onTest(
                                provider.config.copy(label = label, baseUrl = baseUrl, model = model),
                                apiKey,
                            )
                        },
                        enabled = !provider.testing,
                    ) {
                        Text(if (provider.testing) "Testing…" else "Test connection")
                    }
                    if (provider.config.type == ProviderType.CUSTOM) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDelete) {
                            Text("Remove", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val config = provider.config.copy(label = label.trim(), baseUrl = baseUrl.trim(), model = model.trim())
                    val key = when {
                        apiKey.isNotBlank() -> apiKey.trim()
                        provider.hasKey -> null
                        else -> ""
                    }
                    onSave(config, key)
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ---------------------------------------------------------------------------
// Web search & images
// ---------------------------------------------------------------------------

@Composable
private fun WebImagePage(
    state: com.reet.reetu2.vm.SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val settings = state.settings
    var searchKey by remember { mutableStateOf("") }
    var imageKey by remember { mutableStateOf("") }
    var proxyToken by remember { mutableStateOf("") }
    val searchMasked = remember(state.loaded, state.message) { viewModel.searchKeyMasked() }
    val imageMasked = remember(state.loaded, state.message) { viewModel.imageKeyMasked() }
    val proxyMasked = remember(state.loaded, state.message) { viewModel.proxyTokenMasked() }

    SettingsPageScaffold(title = "Web & image", onBack = onBack) {
        Text(
            "Optional integrations. Nothing is simulated: with no key the app shows a setup message.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionHeader("Web search")
        SettingsCard {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SelectionRow(
                    label = "Provider",
                    value = settings.searchProvider.label,
                    options = SearchProviderType.entries.map { it.name to it.label },
                    onSelect = { name ->
                        viewModel.updateSettings { it.copy(searchProvider = SearchProviderType.valueOf(name)) }
                    },
                )
                if (settings.searchProvider == SearchProviderType.CUSTOM) {
                    OutlinedTextField(
                        value = settings.searchEndpoint,
                        onValueChange = { value ->
                            viewModel.updateSettings { it.copy(searchEndpoint = value) }
                        },
                        label = { Text("Custom search endpoint") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    )
                }
                OutlinedTextField(
                    value = searchKey,
                    onValueChange = { searchKey = it },
                    label = { Text("Search API key") },
                    placeholder = { Text(if (searchMasked.isBlank()) "Not set" else "Saved: $searchMasked") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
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
                    ) { Text("Save search key") }
                    if (searchMasked.isNotBlank()) {
                        StatusPill("Key saved")
                    }
                }
            }
        }

        SectionHeader("Image generation")
        SettingsCard {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SelectionRow(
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
                    placeholder = {
                        Text(
                            if (settings.imageProvider == ImageProviderType.OPENAI) {
                                "https://api.openai.com/v1/images/generations"
                            } else {
                                "https://your-endpoint.example/v1/images"
                            },
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
                OutlinedTextField(
                    value = imageKey,
                    onValueChange = { imageKey = it },
                    label = { Text("Image API key") },
                    placeholder = { Text(if (imageMasked.isBlank()) "Not set" else "Saved: $imageMasked") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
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
                    ) { Text("Save image key") }
                    if (imageMasked.isNotBlank()) StatusPill("Key saved")
                }
            }
        }

        SectionHeader("Backend proxy")
        SettingsCard {
            ToggleRow(
                title = "Use my backend proxy",
                subtitle = "Chat requests go to your server, which holds the provider keys.",
                checked = settings.proxyEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updateSettings { it.copy(proxyEnabled = enabled) }
                },
            )
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                OutlinedTextField(
                    value = settings.proxyUrl,
                    onValueChange = { value -> viewModel.updateSettings { it.copy(proxyUrl = value) } },
                    label = { Text("Proxy base URL") },
                    placeholder = { Text("https://your-server.example") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
                OutlinedTextField(
                    value = proxyToken,
                    onValueChange = { proxyToken = it },
                    label = { Text("Client token (optional)") },
                    placeholder = { Text(if (proxyMasked.isBlank()) "Not set" else "Saved: $proxyMasked") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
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
                ) { Text("Save token") }
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

// ---------------------------------------------------------------------------
// Personalization / appearance / voice
// ---------------------------------------------------------------------------

@Composable
private fun PersonalizationPage(
    state: com.reet.reetu2.vm.SettingsUiState,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val settings = state.settings
    var name by remember { mutableStateOf(settings.userName) }
    var instructions by remember { mutableStateOf(settings.customInstructions) }
    var savedTick by remember { mutableStateOf(false) }
    LaunchedEffect(savedTick) {
        if (savedTick) {
            kotlinx.coroutines.delay(1400)
            savedTick = false
        }
    }

    SettingsPageScaffold(title = "Personalization", onBack = onBack) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Your name") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = instructions,
            onValueChange = { instructions = it },
            label = { Text("Custom instructions") },
            placeholder = {
                Text("Tell Reetu2.0 about your work, tone, and how you like answers.")
            },
            minLines = 4,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "These instructions are added to every new reply you request.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        SectionHeader("Response style")
        SettingsCard {
            ResponseStyle.entries.forEach { style ->
                PreferenceRow(
                    title = style.label,
                    subtitle = style.instruction,
                    onClick = { onUpdate { it.copy(responseStyle = style) } },
                    trailing = {
                        if (settings.responseStyle == style) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    },
                )
            }
        }

        SectionHeader("Language")
        SettingsCard {
            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                SelectionRow(
                    label = "Reply language",
                    value = languageLabel(settings.language),
                    options = languageOptions,
                    onSelect = { code -> onUpdate { it.copy(language = code) } },
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                onUpdate { it.copy(userName = name.trim(), customInstructions = instructions.trim()) }
                savedTick = true
            }) { Text("Save profile") }
            Spacer(Modifier.width(10.dp))
            SaveTick(visible = savedTick)
        }
        Spacer(Modifier.height(30.dp))
    }
}

private val languageOptions = listOf(
    "auto" to "Automatic",
    "English" to "English",
    "Hindi" to "हिन्दी (Hindi)",
    "Hinglish" to "Hinglish",
    "Marathi" to "मराठी (Marathi)",
    "Tamil" to "தமிழ் (Tamil)",
    "Bengali" to "বাংলা (Bengali)",
    "Spanish" to "Español",
    "French" to "Français",
    "German" to "Deutsch",
    "Arabic" to "العربية",
    "Japanese" to "日本語",
    "Chinese" to "中文",
)

private fun languageLabel(code: String): String =
    languageOptions.firstOrNull { it.first == code }?.second ?: "Automatic"

@Composable
private fun AppearancePage(
    state: com.reet.reetu2.vm.SettingsUiState,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val settings = state.settings
    SettingsPageScaffold(title = "Appearance", onBack = onBack) {
        SectionHeader("Theme")
        SettingsCard {
            ThemeMode.entries.forEach { mode ->
                PreferenceRow(
                    title = mode.label,
                    onClick = { onUpdate { it.copy(themeMode = mode) } },
                    trailing = {
                        if (settings.themeMode == mode) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    },
                )
            }
        }

        SectionHeader("Accent color")
        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AccentColor.entries.forEach { accent ->
                    val palette = accent.palette()
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(palette.primary)
                            .clickable { onUpdate { it.copy(accent = accent) } },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (settings.accent == accent) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = accent.label,
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }

        SectionHeader("Text size")
        SettingsCard {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(
                    "Chat text size: ${(settings.fontScale * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = settings.fontScale,
                    onValueChange = { value -> onUpdate { it.copy(fontScale = value) } },
                    valueRange = 0.85f..1.3f,
                    steps = 8,
                )
            }
            ToggleRow(
                title = "Animations",
                subtitle = "Typing dots, transitions and waveform motion",
                checked = settings.animations,
                onCheckedChange = { enabled -> onUpdate { it.copy(animations = enabled) } },
            )
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun VoiceSettingsPage(
    state: com.reet.reetu2.vm.SettingsUiState,
    viewModel: SettingsViewModel,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val settings = state.settings
    val context = LocalContext.current
    val tts = remember { TtsPlayer(context) }
    var speaking by remember { mutableStateOf(false) }
    var transcriptionKey by remember { mutableStateOf("") }
    var elevenLabsKey by remember { mutableStateOf("") }
    val transcriptionMasked = remember(state.loaded, state.message) { viewModel.transcriptionKeyMasked() }
    val elevenLabsMasked = remember(state.loaded, state.message) { viewModel.elevenLabsKeyMasked() }
    DisposableEffect(Unit) {
        tts.onSpeakingChanged = { speaking = it }
        tts.onError = { err -> viewModel.notify(err) }
        onDispose { tts.shutdown() }
    }

    SettingsPageScaffold(title = "Voice", onBack = onBack) {
        state.message?.let { message ->
            BannerBar(message = message, onDismiss = viewModel::dismissMessage, modifier = Modifier.padding(bottom = 10.dp))
        }
        Text(
            "Supports Free Neural female Hindi + English voices (Swara / Neerja, no key required), " +
                "ElevenLabs Multilingual v2 (free-tier or paid key), and offline Device Android TTS.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SectionHeader("Read aloud & voice identity")
        SettingsCard {
            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                SelectionRow(
                    label = "Voice engine",
                    value = settings.ttsProvider.label,
                    options = TtsProviderType.entries.map { it.name to it.label },
                    onSelect = { name ->
                        onUpdate { it.copy(ttsProvider = TtsProviderType.valueOf(name)) }
                    },
                )
            }
            if (settings.ttsProvider == TtsProviderType.EDGE_FREE) {
                Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SelectionRow(
                        label = "Free female voice",
                        value = NeuralTtsUtils.edgeVoiceLabel(settings.edgeVoice),
                        options = NeuralTtsUtils.EDGE_FEMALE_VOICES,
                        onSelect = { picked -> onUpdate { it.copy(edgeVoice = picked) } },
                    )
                }
            }
            if (settings.ttsProvider == TtsProviderType.ELEVENLABS) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    SelectionRow(
                        label = "ElevenLabs female preset",
                        value = NeuralTtsUtils.elevenLabsVoiceLabel(settings.elevenLabsVoiceId),
                        options = NeuralTtsUtils.ELEVENLABS_FEMALE_VOICES,
                        onSelect = { id -> onUpdate { it.copy(elevenLabsVoiceId = id) } },
                    )
                    OutlinedTextField(
                        value = settings.elevenLabsVoiceId,
                        onValueChange = { value -> onUpdate { it.copy(elevenLabsVoiceId = value) } },
                        label = { Text("ElevenLabs Voice ID") },
                        placeholder = { Text("e.g. cjdvj1xfq4kI74qe4wz1 (Nehal Hindi)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    )
                    OutlinedTextField(
                        value = settings.elevenLabsModel,
                        onValueChange = { value -> onUpdate { it.copy(elevenLabsModel = value) } },
                        label = { Text("Model id") },
                        placeholder = { Text("eleven_multilingual_v2") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    )
                    OutlinedTextField(
                        value = elevenLabsKey,
                        onValueChange = { elevenLabsKey = it },
                        label = { Text("ElevenLabs API key") },
                        placeholder = {
                            Text(if (elevenLabsMasked.isNotBlank()) "Saved: $elevenLabsMasked" else "Paste xi-api-key (free tier works)")
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                if (elevenLabsKey.isNotBlank()) {
                                    viewModel.setElevenLabsKey(elevenLabsKey)
                                    elevenLabsKey = ""
                                    viewModel.notify("ElevenLabs key saved.")
                                } else {
                                    viewModel.notify("Enter your ElevenLabs API key first.")
                                }
                            },
                        ) { Text("Save ElevenLabs key") }
                        if (elevenLabsMasked.isNotBlank()) StatusPill("Key saved")
                    }
                }
            }
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(
                    "Speed: ${String.format("%.2f", settings.voiceSpeed)}×",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = settings.voiceSpeed,
                    onValueChange = { value -> onUpdate { it.copy(voiceSpeed = value) } },
                    valueRange = 0.6f..1.6f,
                )
            }
            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                SelectionRow(
                    label = "Speech recognition language",
                    value = speechLanguageLabel(settings.speechLanguage),
                    options = speechLanguages,
                    onSelect = { code -> onUpdate { it.copy(speechLanguage = code) } },
                )
            }
            ToggleRow(
                title = "Speak replies to chat mic",
                subtitle = "Automatically read Reet's reply aloud when you use the mic next to Send",
                checked = settings.speakInlineVoiceReplies,
                onCheckedChange = { enabled -> onUpdate { it.copy(speakInlineVoiceReplies = enabled) } },
            )
            ToggleRow(
                title = "Auto-play all replies",
                subtitle = "Read every new typed or spoken assistant reply out loud",
                checked = settings.autoPlayResponses,
                onCheckedChange = { enabled -> onUpdate { it.copy(autoPlayResponses = enabled) } },
            )
            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                TextButton(onClick = {
                    viewModel.testVoice(
                        tts,
                        "Hi jaan, main Reet hoon! Aaj main tumhare saath Hindi aur English dono me baat kar sakti hoon.",
                    )
                }) { Text("Test voice") }
                if (speaking) {
                    TextButton(onClick = { tts.pauseOrStop() }) { Text("Stop") }
                }
            }
        }

        SectionHeader("Audio transcription")
        SettingsCard {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SelectionRow(
                    label = "Provider",
                    value = settings.transcriptionProvider.label,
                    options = TranscriptionProviderType.entries.map { it.name to it.label },
                    onSelect = { name ->
                        val picked = TranscriptionProviderType.valueOf(name)
                        onUpdate {
                            val nextModel = when (picked) {
                                TranscriptionProviderType.GROQ ->
                                    if (it.transcriptionModel.isBlank() || it.transcriptionModel == "whisper-1") {
                                        "whisper-large-v3-turbo"
                                    } else {
                                        it.transcriptionModel
                                    }
                                TranscriptionProviderType.OPENAI ->
                                    if (it.transcriptionModel.isBlank() || it.transcriptionModel == "whisper-large-v3-turbo") {
                                        "whisper-1"
                                    } else {
                                        it.transcriptionModel
                                    }
                                else -> it.transcriptionModel
                            }
                            it.copy(transcriptionProvider = picked, transcriptionModel = nextModel)
                        }
                    },
                )
                OutlinedTextField(
                    value = settings.transcriptionEndpoint,
                    onValueChange = { value ->
                        onUpdate { it.copy(transcriptionEndpoint = value) }
                    },
                    label = { Text("Transcription endpoint") },
                    placeholder = {
                        Text(
                            when (settings.transcriptionProvider) {
                                TranscriptionProviderType.OPENAI -> "https://api.openai.com/v1/audio/transcriptions"
                                TranscriptionProviderType.GROQ -> "https://api.groq.com/openai/v1/audio/transcriptions"
                                else -> "https://your-endpoint.example/v1/audio/transcriptions"
                            },
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
                OutlinedTextField(
                    value = settings.transcriptionModel,
                    onValueChange = { value ->
                        onUpdate { it.copy(transcriptionModel = value) }
                    },
                    label = { Text("Model id") },
                    placeholder = {
                        Text(
                            if (settings.transcriptionProvider == TranscriptionProviderType.GROQ) {
                                "whisper-large-v3-turbo"
                            } else {
                                "whisper-1"
                            },
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
                OutlinedTextField(
                    value = transcriptionKey,
                    onValueChange = { transcriptionKey = it },
                    label = { Text("Transcription API key") },
                    placeholder = {
                        Text(
                            when {
                                transcriptionMasked.isNotBlank() -> "Saved: $transcriptionMasked"
                                settings.transcriptionProvider == TranscriptionProviderType.GROQ ->
                                    "Optional (falls back to saved Groq key)"
                                else -> "Not set"
                            },
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            if (transcriptionKey.isNotBlank()) {
                                viewModel.setTranscriptionKey(transcriptionKey)
                                transcriptionKey = ""
                                viewModel.notify("Transcription key saved.")
                            } else {
                                viewModel.notify("Type a key first.")
                            }
                        },
                    ) { Text("Save transcription key") }
                    if (transcriptionMasked.isNotBlank()) StatusPill("Key saved")
                }
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

private val speechLanguages = listOf(
    "en-IN" to "English (India)",
    "en-US" to "English (US)",
    "en-GB" to "English (UK)",
    "hi-IN" to "हिन्दी (India)",
    "mr-IN" to "मराठी (India)",
    "ta-IN" to "தமிழ் (India)",
    "bn-IN" to "বাংলা (India)",
    "es-ES" to "Español (España)",
    "fr-FR" to "Français",
    "de-DE" to "Deutsch",
    "ar-SA" to "العربية",
    "ja-JP" to "日本語",
)

private fun speechLanguageLabel(code: String): String =
    speechLanguages.firstOrNull { it.first == code }?.second ?: code

// ---------------------------------------------------------------------------
// Data / security / about
// ---------------------------------------------------------------------------

@Composable
private fun DataPage(
    state: com.reet.reetu2.vm.SettingsUiState,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onClear: () -> Unit,
) {
    SettingsPageScaffold(title = "Data controls", onBack = onBack) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "This device only",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    "Chats, attachments and library items are stored in a local SQLite database. " +
                        "No cloud sync is configured, so nothing is uploaded except the messages you " +
                        "send to your chosen AI provider or proxy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        SectionHeader("Usage")
        SettingsCard {
            UsageRow("Requests today", state.usage.requestsToday.toString())
            UsageRow("Input tokens today", state.usage.tokensInToday.toString())
            UsageRow("Output tokens today", state.usage.tokensOutToday.toString())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            UsageRow("Requests all time", state.usage.requestsTotal.toString())
            UsageRow("Total tokens", (state.usage.tokensInTotal + state.usage.tokensOutTotal).toString())
            Text(
                "Counts are measured from provider responses or estimated when a provider omits usage. " +
                    "No plan limits are enforced locally.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        SectionHeader("Export")
        SettingsCard {
            PreferenceRow(
                title = "Export all chats as TXT",
                subtitle = "Opens the Android share sheet",
                onClick = onExport,
            )
        }

        SectionHeader("Danger zone")
        SettingsCard {
            PreferenceRow(
                title = "Clear all local data",
                subtitle = "Chats, messages, library and usage counters",
                onClick = onClear,
            )
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun UsageRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SecurityPage(
    state: com.reet.reetu2.vm.SettingsUiState,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val settings = state.settings
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    val available = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    SettingsPageScaffold(title = "Security", onBack = onBack) {
        message?.let {
            BannerBar(message = it, onDismiss = { message = null }, modifier = Modifier.padding(bottom = 10.dp))
        }
        SettingsCard {
            ToggleRow(
                title = "Biometric app lock",
                subtitle = if (available) {
                    "Require fingerprint or face unlock when Reetu2.0 opens"
                } else {
                    "No biometric unlock is enrolled on this device"
                },
                checked = settings.biometricLock,
                onCheckedChange = { enabled ->
                    if (enabled && !available) {
                        message = "Set up a fingerprint or face unlock in your phone settings first."
                    } else {
                        onUpdate { it.copy(biometricLock = enabled) }
                    }
                },
            )
        }
        SectionHeader("Privacy")
        SettingsCard {
            PreferenceRow(
                title = "API keys",
                subtitle = "Encrypted with Android Keystore AES-GCM; excluded from backups",
            )
            PreferenceRow(
                title = "Accounts and sessions",
                subtitle = "No account is required. Everything is local to this install.",
            )
            PreferenceRow(
                title = "Screen privacy",
                subtitle = "Lock the app automatically when it is left in the background",
            )
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun AboutPage(onBack: () -> Unit) {
    var legal by remember { mutableStateOf<String?>(null) }
    legal?.let { content ->
        AlertDialog(
            onDismissRequest = { legal = null },
            title = {
                Text(
                    when (content) {
                        "Privacy" -> "Privacy policy"
                        "Licenses" -> "Open-source licenses"
                        else -> "Terms of use"
                    },
                )
            },
            text = {
                Text(
                    when (content) {
                        "Privacy" ->
                            "Reetu2.0 stores chats, attachments and settings on your device. Messages you send go " +
                                "to the AI provider or proxy you configured, under that provider's privacy policy. " +
                                "The app does not include analytics, advertising or tracking SDKs. API keys are " +
                                "encrypted with the Android Keystore. Clearing app data deletes local content."
                        "Licenses" ->
                            "This app is built with AndroidX / Jetpack Compose (Apache 2.0), Kotlin coroutines " +
                                "(Apache 2.0), Coil image loader (Apache 2.0), PDFBox-Android (Apache 2.0) and " +
                                "Android platform APIs. Full license texts are available from each project."
                        else ->
                            "Reetu2.0 is a client for third-party AI providers. You are responsible for the keys " +
                                "you connect, the costs those providers charge, and the content you send. AI output " +
                                "can be wrong; verify important information. Do not use the app to violate the " +
                                "terms of your chosen provider or applicable law."
                    },
                )
            },
            confirmButton = { TextButton(onClick = { legal = null }) { Text("Close") } },
        )
    }

    SettingsPageScaffold(title = "About", onBack = onBack) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "R",
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                "Reetu2.0",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "A bring-your-own-key AI assistant for Android.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 18.dp),
            )
        }
        SettingsCard {
            PreferenceRow(title = "Terms of use", onClick = { legal = "Terms" })
            PreferenceRow(title = "Privacy policy", onClick = { legal = "Privacy" })
            PreferenceRow(
                title = "Open-source licenses",
                onClick = { legal = "Licenses" },
                subtitle = "Jetpack Compose, Coil, PDFBox-Android, Kotlin coroutines",
            )
        }
        Text(
            "Reetu2.0 is an independent app. It is not affiliated with OpenAI, Google or Anthropic.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 14.dp),
        )
        Spacer(Modifier.height(30.dp))
    }
}

// ---------------------------------------------------------------------------
// Shared bits
// ---------------------------------------------------------------------------

@Composable
internal fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SimpleTopBar(title = title, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 2.dp),
        ) {
            content()
        }
    }
}

@Composable
internal fun SelectionRow(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = true }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
            )
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (code, title) ->
                DropdownMenuItem(
                    text = { Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) },
                    onClick = {
                        open = false
                        onSelect(code)
                    },
                    trailingIcon = {
                        if (code == value || title == value) {
                            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    },
                )
            }
        }
    }
}

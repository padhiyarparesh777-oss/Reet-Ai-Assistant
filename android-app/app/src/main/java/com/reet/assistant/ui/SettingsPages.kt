package com.reet.assistant.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.assistant.data.AiProviderMode
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.PersonaPreset
import com.reet.assistant.data.TaskItem
import com.reet.assistant.engine.SquadChipMode
import com.reet.assistant.plugins.AiPluginRecord
import com.reet.assistant.plugins.CompanionMessageBank
import com.reet.assistant.plugins.McpRemoteToolMapper
import com.reet.assistant.plugins.ReminderScheduler
import com.reet.assistant.plugins.ShizukuStatus
import java.util.Locale

internal enum class SettingsPage(
    val title: String,
    val icon: ImageVector,
    val tint: Color,
) {
    MODEL_REET("Reet • Gemini AI", Icons.Rounded.AutoAwesome, Color(0xFF3B82F6)),
    MODEL_FRIDAY("Friday • Groq AI", Icons.Rounded.Bolt, Color(0xFFF97316)),
    MODEL_JARVIS("Jarvis • OpenRouter Free", Icons.Rounded.SmartToy, Color(0xFF10B981)),
    MODEL_CUSTOM("Custom AI Links", Icons.Rounded.Link, Color(0xFF06B6D4)),
    AI_MODE_PERSONA("AI Mode & Persona", Icons.Rounded.Tune, Color(0xFF8B5CF6)),
    PLUGINS_MODEL_WISE("AI Model Plugins", Icons.Rounded.Extension, Color(0xFF10A37F)),
    PLUGINS_BUILT_IN("Phone, Screen & Instagram", Icons.Rounded.Public, Color(0xFF0EA5E9)),
    CUSTOM_SKILLS("Custom Slash & Voice Skills", Icons.Rounded.Brush, Color(0xFFF59E0B)),
    MCP_SERVERS("MCP & GitHub Tools", Icons.Rounded.CloudSync, Color(0xFF6366F1)),
    APPEARANCE("Appearance & Black Theme", Icons.Rounded.AutoAwesome, Color(0xFFE11D48)),
    VOICE_WAKE("Voice & Wake Word", Icons.Rounded.Mic, Color(0xFFEC4899)),
    COMPANION("Daily Companion Check-ins", Icons.Rounded.Favorite, Color(0xFFF43F5E)),
    MEMORY_CLOUD("Memories & Firebase Sync", Icons.Rounded.Psychology, Color(0xFF14B8A6)),
    ORGANIZER("Tasks, Habits & Expenses", Icons.Rounded.Checklist, Color(0xFF22C55E)),
    SHORTCUTS_BACKUP("Shortcuts, Lock & Backups", Icons.Rounded.Lock, Color(0xFF94A3B8)),
}

@Composable
internal fun SettingsHubView(
    state: ReetUiState,
    initialPage: SettingsPage? = null,
    onClearInitialPage: () -> Unit = {},
    onActivateGeminiKey: (String) -> Unit,
    onApplyPersona: (PersonaPreset) -> Unit,
    onSelectAiProvider: (AiProviderMode) -> Unit,
    onSelectGeminiModel: (String) -> Unit,
    onSyncGeminiModels: () -> Unit,
    onActivateGroqKey: (String) -> Unit,
    onSelectGroqModel: (String) -> Unit,
    onSyncGroqModels: () -> Unit,
    onActivateOpenRouterKey: (String) -> Unit,
    onSelectOpenRouterModel: (String) -> Unit,
    onSaveCustomProvider: (String, String, String, String, Boolean) -> Unit,
    onSelectActiveCustomProvider: (String) -> Unit,
    onToggleCustomProviderSquad: (String, Boolean) -> Unit,
    onDeleteCustomProvider: (String) -> Unit,
    onTestCustomProvider: (String, String, String) -> Unit,
    onAddAiPlugin: (String, String, String, String, Set<String>, String) -> Unit,
    onToggleAiPluginEnabled: (String, Boolean) -> Unit,
    onToggleAiPluginAgent: (String, String) -> Unit,
    onDeleteAiPlugin: (String) -> Unit,
    onRestorePreInstalledPlugins: () -> Unit,
    onSaveCompanionSettings: (String, Boolean, String, String, String, String) -> Unit,
    onTestCompanionCheckIn: () -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSaveWakeWordConfig: (String, Boolean, Boolean) -> Unit,
    onSaveSettings: (String, String, String, Boolean, Float, Boolean, AppThemeMode, Boolean) -> Unit,
    onUseShortcutPrompt: (String) -> Unit,
    onUsePhotoCaptionShortcut: () -> Unit,
    onStartTemporaryChatShortcut: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRunQuickPhoneAction: (String) -> Unit,
    onSavePluginSettings: (Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, String, String, String) -> Unit,
    onTestInstagramConnection: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onAddCustomSkill: (String, String, String) -> Unit,
    onDeleteCustomSkill: (Long) -> Unit,
    onToggleMcpServer: (Boolean, String, Boolean) -> Unit,
    onRegenerateMcpToken: () -> Unit,
    onCopyMcpClientConfig: () -> String,
    onAddMcpServer: (String, String, String) -> Unit,
    onSyncMcpServer: (Long) -> Unit,
    onToggleRemoteMcpServer: (Long, Boolean) -> Unit,
    onDeleteMcpServer: (Long) -> Unit,
    onToggleFastGroqFallback: (Boolean) -> Unit,
    onToggleWorkspacePlugin: (Boolean) -> Unit,
    onSaveGitHubSettings: (String, String) -> Unit,
    onTestGitHubConnection: () -> Unit,
    onAddTask: (String, Int?, Int?, Int?, Int?) -> Unit,
    onToggleTaskDone: (TaskItem) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onAddHabit: (String, Int) -> Unit,
    onStepHabit: (Long) -> Unit,
    onDeleteHabit: (Long) -> Unit,
    onAddExpense: (String, String, String) -> Unit,
    onDeleteExpense: (Long) -> Unit,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onSaveFirebaseConfig: (String, String, String, Boolean) -> Unit,
    onImportFirebaseConfigJson: (String) -> Unit,
    onCloudSignUp: (String, String) -> Unit,
    onCloudSignIn: (String, String) -> Unit,
    onCloudSignOut: () -> Unit,
    onSyncCloudNow: () -> Unit,
    onExportTrainingJsonl: () -> Unit,
    onExportFullBackup: () -> Unit,
    onRestoreFullBackup: () -> Unit,
) {
    var activePage by remember(initialPage) { mutableStateOf(initialPage) }

    var systemPrompt by remember(state.systemPrompt) { mutableStateOf(state.systemPrompt) }
    var apiKey by remember(state.geminiApiKey) { mutableStateOf(state.geminiApiKey) }
    var modelName by remember(state.geminiModel) { mutableStateOf(state.geminiModel) }
    var handsFree by remember(state.handsFreeVoice) { mutableStateOf(state.handsFreeVoice) }
    var voiceRate by remember(state.voiceRate) { mutableFloatStateOf(state.voiceRate) }
    var biometricLock by remember(state.biometricLockEnabled) { mutableStateOf(state.biometricLockEnabled) }
    var selectedTheme by remember(state.themeMode) { mutableStateOf(state.themeMode) }
    var showMeta by remember(state.showResponseMeta) { mutableStateOf(state.showResponseMeta) }

    fun saveCoreSettings(
        nextPrompt: String = systemPrompt,
        nextKey: String = apiKey,
        nextModel: String = modelName,
        nextHandsFree: Boolean = handsFree,
        nextRate: Float = voiceRate,
        nextLock: Boolean = biometricLock,
        nextTheme: AppThemeMode = selectedTheme,
        nextMeta: Boolean = showMeta,
    ) {
        onSaveSettings(nextPrompt, nextKey, nextModel, nextHandsFree, nextRate, nextLock, nextTheme, nextMeta)
    }

    BackHandler(enabled = activePage != null) {
        activePage = null
        onClearInitialPage()
    }

    AnimatedContent(
        targetState = activePage,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(200)) { -it / 5 } + fadeOut(tween(160)))
            } else {
                (slideInHorizontally(tween(240)) { -it / 5 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(200)) { it / 4 } + fadeOut(tween(160)))
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        label = "settings-page-nav",
    ) { page ->
        if (page == null) {
            SettingsListOverview(
                state = state,
                onSelectPage = { activePage = it },
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                SettingsDetailTopBar(
                    page = page,
                    onBack = {
                        activePage = null
                        onClearInitialPage()
                    },
                )
                Spacer(Modifier.height(6.dp))
                when (page) {
                    SettingsPage.MODEL_REET -> GeminiModelSettingsPage(
                        state = state,
                        apiKey = apiKey,
                        onApiKeyChange = { apiKey = it },
                        modelName = modelName,
                        onModelNameChange = { modelName = it },
                        onActivateGeminiKey = onActivateGeminiKey,
                        onSelectGeminiModel = onSelectGeminiModel,
                        onSyncGeminiModels = onSyncGeminiModels,
                        onSave = { saveCoreSettings() },
                    )
                    SettingsPage.MODEL_FRIDAY -> GroqModelSettingsPage(
                        state = state,
                        onActivateGroqKey = onActivateGroqKey,
                        onSelectGroqModel = onSelectGroqModel,
                        onSyncGroqModels = onSyncGroqModels,
                    )
                    SettingsPage.MODEL_JARVIS -> OpenRouterSettingsPage(
                        state = state,
                        onActivateOpenRouterKey = onActivateOpenRouterKey,
                        onSelectOpenRouterModel = onSelectOpenRouterModel,
                    )
                    SettingsPage.MODEL_CUSTOM -> CustomProvidersSettingsPage(
                        state = state,
                        onSaveCustomProvider = onSaveCustomProvider,
                        onSelectActiveCustomProvider = onSelectActiveCustomProvider,
                        onToggleCustomProviderSquad = onToggleCustomProviderSquad,
                        onDeleteCustomProvider = onDeleteCustomProvider,
                        onTestCustomProvider = onTestCustomProvider,
                    )
                    SettingsPage.AI_MODE_PERSONA -> AiModeAndPersonaSettingsPage(
                        state = state,
                        systemPrompt = systemPrompt,
                        onSystemPromptChange = { systemPrompt = it },
                        onSelectAiProvider = onSelectAiProvider,
                        onToggleFastGroqFallback = onToggleFastGroqFallback,
                        onApplyPersona = onApplyPersona,
                        onSavePrompt = { saveCoreSettings(nextPrompt = systemPrompt) },
                    )
                    SettingsPage.PLUGINS_MODEL_WISE -> ModelWisePluginsSettingsPage(
                        state = state,
                        onAddAiPlugin = onAddAiPlugin,
                        onToggleAiPluginEnabled = onToggleAiPluginEnabled,
                        onToggleAiPluginAgent = onToggleAiPluginAgent,
                        onDeleteAiPlugin = onDeleteAiPlugin,
                        onRestorePreInstalledPlugins = onRestorePreInstalledPlugins,
                    )
                    SettingsPage.PLUGINS_BUILT_IN -> BuiltInCapabilitiesSettingsPage(
                        state = state,
                        onRequestContactsPermission = onRequestContactsPermission,
                        onRunQuickPhoneAction = onRunQuickPhoneAction,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onRequestShizukuPermission = onRequestShizukuPermission,
                        onSavePluginSettings = onSavePluginSettings,
                        onTestInstagramConnection = onTestInstagramConnection,
                    )
                    SettingsPage.CUSTOM_SKILLS -> CustomSkillsSettingsPage(
                        state = state,
                        onAddCustomSkill = onAddCustomSkill,
                        onDeleteCustomSkill = onDeleteCustomSkill,
                    )
                    SettingsPage.MCP_SERVERS -> McpServersSettingsPage(
                        state = state,
                        onToggleWorkspacePlugin = onToggleWorkspacePlugin,
                        onSaveGitHubSettings = onSaveGitHubSettings,
                        onTestGitHubConnection = onTestGitHubConnection,
                        onToggleMcpServer = onToggleMcpServer,
                        onRegenerateMcpToken = onRegenerateMcpToken,
                        onCopyMcpClientConfig = onCopyMcpClientConfig,
                        onAddMcpServer = onAddMcpServer,
                        onSyncMcpServer = onSyncMcpServer,
                        onToggleRemoteMcpServer = onToggleRemoteMcpServer,
                        onDeleteMcpServer = onDeleteMcpServer,
                    )
                    SettingsPage.APPEARANCE -> AppearanceSettingsPage(
                        selectedTheme = selectedTheme,
                        showMeta = showMeta,
                        onSelectTheme = { mode ->
                            selectedTheme = mode
                            onSelectThemeMode(mode)
                        },
                        onToggleMeta = { next ->
                            showMeta = next
                            saveCoreSettings(nextMeta = next)
                        },
                    )
                    SettingsPage.VOICE_WAKE -> VoiceAndWakeSettingsPage(
                        state = state,
                        handsFree = handsFree,
                        voiceRate = voiceRate,
                        onHandsFreeChange = { next ->
                            handsFree = next
                            saveCoreSettings(nextHandsFree = next)
                        },
                        onVoiceRateChange = { voiceRate = it },
                        onSaveVoiceSettings = { saveCoreSettings(nextRate = voiceRate, nextHandsFree = handsFree) },
                        onToggleWakeWord = onToggleWakeWord,
                        onSaveWakeWordConfig = onSaveWakeWordConfig,
                    )
                    SettingsPage.COMPANION -> CompanionSettingsPage(
                        state = state,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        onSaveCompanionSettings = onSaveCompanionSettings,
                        onTestCompanionCheckIn = onTestCompanionCheckIn,
                    )
                    SettingsPage.MEMORY_CLOUD -> MemorySection(
                        state = state,
                        onAddMemory = onAddMemory,
                        onDeleteMemory = onDeleteMemory,
                        onSaveFirebaseConfig = onSaveFirebaseConfig,
                        onImportFirebaseConfigJson = onImportFirebaseConfigJson,
                        onCloudSignUp = onCloudSignUp,
                        onCloudSignIn = onCloudSignIn,
                        onCloudSignOut = onCloudSignOut,
                        onSyncCloudNow = onSyncCloudNow,
                        onExportTrainingJsonl = onExportTrainingJsonl,
                        onExportFullBackup = onExportFullBackup,
                        onRestoreFullBackup = onRestoreFullBackup,
                    )
                    SettingsPage.ORGANIZER -> DailyOrganizerSection(
                        state = state,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        onAddTask = onAddTask,
                        onToggleTaskDone = onToggleTaskDone,
                        onDeleteTask = onDeleteTask,
                        onAddHabit = onAddHabit,
                        onStepHabit = onStepHabit,
                        onDeleteHabit = onDeleteHabit,
                        onAddExpense = onAddExpense,
                        onDeleteExpense = onDeleteExpense,
                    )
                    SettingsPage.SHORTCUTS_BACKUP -> ShortcutsSecuritySettingsPage(
                        state = state,
                        biometricLock = biometricLock,
                        onToggleBiometricLock = { next ->
                            biometricLock = next
                            saveCoreSettings(nextLock = next)
                        },
                        onStartTemporaryChatShortcut = onStartTemporaryChatShortcut,
                        onUsePhotoCaptionShortcut = onUsePhotoCaptionShortcut,
                        onUseShortcutPrompt = onUseShortcutPrompt,
                        onExportFullBackup = onExportFullBackup,
                        onRestoreFullBackup = onRestoreFullBackup,
                        onExportTrainingJsonl = onExportTrainingJsonl,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDetailTopBar(
    page: SettingsPage,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        WaterDropButton(
            onClick = onBack,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to settings",
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("Settings", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(page.tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = page.icon,
                contentDescription = null,
                tint = page.tint,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = page.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SettingsListOverview(
    state: ReetUiState,
    onSelectPage: (SettingsPage) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val pendingTasks = state.tasks.count { !it.isDone }
    val enabledPlugins = state.aiPlugins.count { it.enabled }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // ChatGPT-style Account / Squad Header Card
        LiquidGlassSurface(
            shape = RoundedCornerShape(22.dp),
            alphaTop = if (glass.isDark) 0.96f else 0.90f,
            alphaBottom = if (glass.isDark) 0.90f else 0.72f,
            elevation = if (glass.isDark) 6.dp else 10.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${state.companionNickname} • Reet AI",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = state.activeProviderLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        ObsidianGroupedSection(title = "AI Models & Squad") {
            ObsidianListRow(
                title = "Reet • Free AI / Gemini",
                subtitle = if (state.isGeminiReady) "Gemini • ${state.geminiModel}" else "Free Open AI Active • Optional Gemini Key",
                icon = SettingsPage.MODEL_REET.icon,
                iconTint = SettingsPage.MODEL_REET.tint,
                badgeText = if (state.isGeminiReady) "Gemini" else "Free",
                badgeColor = Color(0xFF10B981),
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.MODEL_REET) },
            )
            ObsidianListRow(
                title = "Friday • Llama 3.2 / Groq",
                subtitle = if (state.isGroqReady) "Groq • ${state.groqModel}" else "Llama 3.2 Free Active • Optional Groq Key",
                icon = SettingsPage.MODEL_FRIDAY.icon,
                iconTint = SettingsPage.MODEL_FRIDAY.tint,
                badgeText = if (state.isGroqReady) "Groq" else "Free",
                badgeColor = Color(0xFF10B981),
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.MODEL_FRIDAY) },
            )
            ObsidianListRow(
                title = "Jarvis • DeepSeek / OpenRouter",
                subtitle = if (state.isJarvisReady) "OpenRouter • ${state.openRouterModel}" else "DeepSeek V4 Free Active • Optional Key",
                icon = SettingsPage.MODEL_JARVIS.icon,
                iconTint = SettingsPage.MODEL_JARVIS.tint,
                badgeText = if (state.isJarvisReady) "OR Key" else "Free",
                badgeColor = Color(0xFF10B981),
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.MODEL_JARVIS) },
            )
            ObsidianListRow(
                title = "Custom AI Providers",
                subtitle = state.activeCustomProvider?.let { "${it.name} • ${it.endpointUrl}" }
                    ?: "Ollama, Pollinations, LM Studio, Nvidia NIM",
                icon = SettingsPage.MODEL_CUSTOM.icon,
                iconTint = SettingsPage.MODEL_CUSTOM.tint,
                badgeText = if (state.customProviders.isNotEmpty()) "${state.customProviders.size}" else null,
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.MODEL_CUSTOM) },
            )
            ObsidianListRow(
                title = "AI Mode, Persona & Prompt",
                subtitle = "Active: ${state.aiProvider.label}",
                icon = SettingsPage.AI_MODE_PERSONA.icon,
                iconTint = SettingsPage.AI_MODE_PERSONA.tint,
                showDividerAfter = false,
                onClick = { onSelectPage(SettingsPage.AI_MODE_PERSONA) },
            )
        }

        ObsidianGroupedSection(title = "Plugins & Automation") {
            ObsidianListRow(
                title = "AI Model Plugins (Model-Wise)",
                subtitle = "$enabledPlugins active • Reet, Friday, Jarvis & Custom",
                icon = SettingsPage.PLUGINS_MODEL_WISE.icon,
                iconTint = SettingsPage.PLUGINS_MODEL_WISE.tint,
                badgeText = "$enabledPlugins ON",
                badgeColor = Color(0xFF10A37F),
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.PLUGINS_MODEL_WISE) },
            )
            ObsidianListRow(
                title = "Phone, Screen & Instagram",
                subtitle = "Device actions, Accessibility, Shizuku, Web Search & IG",
                icon = SettingsPage.PLUGINS_BUILT_IN.icon,
                iconTint = SettingsPage.PLUGINS_BUILT_IN.tint,
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.PLUGINS_BUILT_IN) },
            )
            ObsidianListRow(
                title = "Custom Voice & Chat Skills",
                subtitle = if (state.customSkills.isEmpty()) "Create quick trigger shortcuts" else "${state.customSkills.size} custom skills saved",
                icon = SettingsPage.CUSTOM_SKILLS.icon,
                iconTint = SettingsPage.CUSTOM_SKILLS.tint,
                badgeText = if (state.customSkills.isNotEmpty()) "${state.customSkills.size}" else null,
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.CUSTOM_SKILLS) },
            )
            ObsidianListRow(
                title = "MCP, GitHub & Terminal Tools",
                subtitle = buildString {
                    if (state.githubToken.isNotBlank()) append("GitHub Connected • ") else append("GitHub Ready • ")
                    append(if (state.mcpServerRunning) "MCP LIVE" else "${state.mcpServers.size} MCP servers")
                },
                icon = SettingsPage.MCP_SERVERS.icon,
                iconTint = SettingsPage.MCP_SERVERS.tint,
                badgeText = if (state.mcpServerRunning || state.githubToken.isNotBlank()) "LIVE" else null,
                badgeColor = Color(0xFF10B981),
                showDividerAfter = false,
                onClick = { onSelectPage(SettingsPage.MCP_SERVERS) },
            )
        }

        ObsidianGroupedSection(title = "Personalization & Voice") {
            ObsidianListRow(
                title = "Appearance & Black UI Theme",
                subtitle = state.themeMode.label + if (state.showResponseMeta) " • Model metadata ON" else "",
                icon = SettingsPage.APPEARANCE.icon,
                iconTint = SettingsPage.APPEARANCE.tint,
                badgeText = if (state.themeMode == AppThemeMode.DARK) "Black" else null,
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.APPEARANCE) },
            )
            ObsidianListRow(
                title = "Voice & Wake Word (\"Hello Reet\")",
                subtitle = when {
                    state.wakeWordServiceRunning -> "Listening active in background"
                    state.handsFreeVoice -> "Hands-free ON • %.2fx".format(state.voiceRate)
                    else -> "Speed %.2fx • Wake Word config".format(state.voiceRate)
                },
                icon = SettingsPage.VOICE_WAKE.icon,
                iconTint = SettingsPage.VOICE_WAKE.tint,
                badgeText = if (state.wakeWordEnabled) "ON" else null,
                badgeColor = Color(0xFF10B981),
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.VOICE_WAKE) },
            )
            ObsidianListRow(
                title = "Daily Companion Check-ins",
                subtitle = "${state.companionNickname} • ${if (state.companionCheckInEnabled) "3-4 daily check-ins ON" else "Paused"}",
                icon = SettingsPage.COMPANION.icon,
                iconTint = SettingsPage.COMPANION.tint,
                showDividerAfter = false,
                onClick = { onSelectPage(SettingsPage.COMPANION) },
            )
        }

        ObsidianGroupedSection(title = "Memory, Planner & Backups") {
            ObsidianListRow(
                title = "Memories & Firebase Cloud Sync",
                subtitle = "${state.memories.size} memories • ${state.firebaseUserEmail ?: "Local storage"}",
                icon = SettingsPage.MEMORY_CLOUD.icon,
                iconTint = SettingsPage.MEMORY_CLOUD.tint,
                badgeText = if (state.memories.isNotEmpty()) "${state.memories.size}" else null,
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.MEMORY_CLOUD) },
            )
            ObsidianListRow(
                title = "Tasks, Habits & Expenses",
                subtitle = "$pendingTasks pending • ${state.habits.size} habits • ${state.expenses.size} expenses",
                icon = SettingsPage.ORGANIZER.icon,
                iconTint = SettingsPage.ORGANIZER.tint,
                badgeText = if (pendingTasks > 0) "$pendingTasks" else null,
                badgeColor = Color(0xFFF59E0B),
                showDividerAfter = true,
                onClick = { onSelectPage(SettingsPage.ORGANIZER) },
            )
            ObsidianListRow(
                title = "Shortcuts, Security & Backups",
                subtitle = "Quick prompts, App Lock (${if (state.biometricLockEnabled) "ON" else "OFF"}), JSON backup",
                icon = SettingsPage.SHORTCUTS_BACKUP.icon,
                iconTint = SettingsPage.SHORTCUTS_BACKUP.tint,
                showDividerAfter = false,
                onClick = { onSelectPage(SettingsPage.SHORTCUTS_BACKUP) },
            )
        }

        Text(
            text = "Reet AI • ChatGPT Obsidian Edition • Streaming, Vision, Plugins & Multi-AI Squad",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun GeminiModelSettingsPage(
    state: ReetUiState,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    modelName: String,
    onModelNameChange: (String) -> Unit,
    onActivateGeminiKey: (String) -> Unit,
    onSelectGeminiModel: (String) -> Unit,
    onSyncGeminiModels: () -> Unit,
    onSave: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Gemini Model", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        val geminiOptions = if (state.discoveredGeminiModels.isNotEmpty()) {
            val labelById = AppPreferences.GEMINI_MODEL_CHOICES.associate { it.id to it.label }
            state.discoveredGeminiModels.map { id -> id to (labelById[id] ?: id) }
        } else {
            AppPreferences.GEMINI_MODEL_CHOICES.map { it.id to it.label }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((gModelId, gModelLabel) in geminiOptions) {
                val active = modelName == gModelId
                WaterDropButton(
                    onClick = {
                        onModelNameChange(gModelId)
                        onSelectGeminiModel(gModelId)
                    },
                    accent = active,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = gModelLabel,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "1 tap mein Google AI Studio se free key banayein — Streaming Chat, Vision, Web Search & Plugins chalenge.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = { uriHandler.openUri(AppPreferences.GEMINI_API_KEY_URL) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Get Free Gemini Key", fontWeight = FontWeight.SemiBold) }
                    if (state.geminiApiKey.isNotBlank()) {
                        WaterDropButton(onClick = onSyncGeminiModels) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sync Models", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = onApiKeyChange,
                    label = { Text("Gemini API Key (AIzaSy...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                if (apiKey.isNotBlank() && apiKey.trim() != state.geminiApiKey) {
                    WaterDropButton(
                        onClick = { onActivateGeminiKey(apiKey) },
                        accent = true,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Activate Key Now", color = Color.White, fontWeight = FontWeight.Bold) }
                }
                OutlinedTextField(
                    value = modelName,
                    onValueChange = onModelNameChange,
                    label = { Text("Custom Gemini Model ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                WaterDropButton(onClick = onSave, accent = true, modifier = Modifier.fillMaxWidth()) {
                    Text("Save Gemini Settings", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun GroqModelSettingsPage(
    state: ReetUiState,
    onActivateGroqKey: (String) -> Unit,
    onSelectGroqModel: (String) -> Unit,
    onSyncGroqModels: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    var groqKey by remember(state.groqApiKey) { mutableStateOf(state.groqApiKey) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Free key console.groq.com se banayein — Friday instant 0.5s replies degi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = { uriHandler.openUri(AppPreferences.GROQ_API_KEY_URL) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Get Free Groq Key", fontWeight = FontWeight.SemiBold) }
                    if (state.groqApiKey.isNotBlank()) {
                        WaterDropButton(onClick = onSyncGroqModels) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sync Models", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                val groqOptions = if (state.discoveredGroqModels.isNotEmpty()) {
                    val labelById = AppPreferences.GROQ_MODEL_CHOICES.associate { it.id to it.label }
                    state.discoveredGroqModels.map { id -> id to (labelById[id] ?: id) }
                } else {
                    AppPreferences.GROQ_MODEL_CHOICES.map { it.id to it.label }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((modelId, modelLabel) in groqOptions) {
                        val active = state.groqModel == modelId
                        WaterDropButton(
                            onClick = { onSelectGroqModel(modelId) },
                            accent = active,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = modelLabel,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = groqKey,
                    onValueChange = { groqKey = it },
                    label = { Text("Groq API Key (gsk_...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                if (groqKey.isNotBlank() && groqKey.trim() != state.groqApiKey) {
                    WaterDropButton(
                        onClick = { onActivateGroqKey(groqKey) },
                        accent = true,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Activate Friday (Groq)", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun OpenRouterSettingsPage(
    state: ReetUiState,
    onActivateOpenRouterKey: (String) -> Unit,
    onSelectOpenRouterModel: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    var openRouterKey by remember(state.openRouterApiKey) { mutableStateOf(state.openRouterApiKey) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "OpenRouter par bina card ke free API key (sk-or-v1-...) banayein — Jarvis ke liye :free models chalenge.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                WaterDropButton(
                    onClick = { uriHandler.openUri(AppPreferences.OPENROUTER_API_KEY_URL) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Get Free OpenRouter Key", fontWeight = FontWeight.SemiBold) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (option in AppPreferences.OPENROUTER_MODEL_CHOICES) {
                        val active = state.openRouterModel == option.id
                        WaterDropButton(
                            onClick = { onSelectOpenRouterModel(option.id) },
                            accent = active,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = option.label,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = openRouterKey,
                    onValueChange = { openRouterKey = it },
                    label = { Text("OpenRouter API Key (sk-or-v1-...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                if (openRouterKey.isNotBlank() && openRouterKey.trim() != state.openRouterApiKey) {
                    WaterDropButton(
                        onClick = { onActivateOpenRouterKey(openRouterKey) },
                        accent = true,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Activate Jarvis (OpenRouter)", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun CustomProvidersSettingsPage(
    state: ReetUiState,
    onSaveCustomProvider: (String, String, String, String, Boolean) -> Unit,
    onSelectActiveCustomProvider: (String) -> Unit,
    onToggleCustomProviderSquad: (String, Boolean) -> Unit,
    onDeleteCustomProvider: (String) -> Unit,
    onTestCustomProvider: (String, String, String) -> Unit,
) {
    var customName by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    var customModel by remember { mutableStateOf("") }
    var customKey by remember { mutableStateOf("") }
    var customSquad by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Kisi bhi free link (OpenAI-compatible URL, Ollama, LM Studio, Nvidia NIM, Pollinations, OpenCode Zen, Cloudflare proxy) ko connect karein — API key optional hai.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (tpl in AppPreferences.CUSTOM_PROVIDER_TEMPLATES) {
                        WaterDropButton(
                            onClick = {
                                customName = tpl.defaultName
                                customUrl = tpl.endpointUrl
                                customModel = tpl.defaultModel
                            },
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
                        ) { Text(tpl.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold) }
                    }
                }
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text("Provider / AI Name (e.g. Nova, Ollama)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = customUrl,
                    onValueChange = { customUrl = it },
                    label = { Text("Endpoint Link / URL") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = customModel,
                    onValueChange = { customModel = it },
                    label = { Text("Model ID (Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = customKey,
                    onValueChange = { customKey = it },
                    label = { Text("API Key (Optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                if (state.discoveredCustomModels.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (discoveredId in state.discoveredCustomModels.take(12)) {
                            val selected = customModel == discoveredId
                            WaterDropButton(
                                onClick = { customModel = discoveredId },
                                accent = selected,
                                accentColor = Color(0xFF06B6D4),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = discoveredId,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Include in 'All' & 'Discuss' team",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = customSquad, onCheckedChange = { customSquad = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = { onTestCustomProvider(customUrl, customKey, customModel) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Test & Fetch", fontWeight = FontWeight.SemiBold) }
                    WaterDropButton(
                        onClick = {
                            onSaveCustomProvider(customName, customUrl, customModel, customKey, customSquad)
                            customName = ""
                            customUrl = ""
                            customModel = ""
                            customKey = ""
                        },
                        accent = customUrl.isNotBlank(),
                        accentColor = Color(0xFF06B6D4),
                        enabled = customUrl.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "Save Link",
                            color = if (customUrl.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (state.customProviders.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Saved Custom Links", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    for (cp in state.customProviders) {
                        val isActiveCustom = cp.id == state.activeCustomProvider?.id
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cp.name + if (isActiveCustom) " (Active)" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isActiveCustom) Color(0xFF06B6D4) else MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = "${cp.endpointUrl} • ${cp.modelId.ifBlank { "auto" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!isActiveCustom) {
                                WaterDropButton(
                                    onClick = { onSelectActiveCustomProvider(cp.id) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) { Text("Use", style = MaterialTheme.typography.labelSmall) }
                            }
                            IconButton(
                                onClick = { onToggleCustomProviderSquad(cp.id, !cp.includeInSquad) },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Groups,
                                    contentDescription = "Toggle in Squad",
                                    tint = if (cp.includeInSquad) Color(0xFF06B6D4) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            IconButton(
                                onClick = { onDeleteCustomProvider(cp.id) },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Remove Custom Link",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiModeAndPersonaSettingsPage(
    state: ReetUiState,
    systemPrompt: String,
    onSystemPromptChange: (String) -> Unit,
    onSelectAiProvider: (AiProviderMode) -> Unit,
    onToggleFastGroqFallback: (Boolean) -> Unit,
    onApplyPersona: (PersonaPreset) -> Unit,
    onSavePrompt: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Default AI Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (provider in AiProviderMode.entries) {
                val active = state.aiProvider == provider
                WaterDropButton(
                    onClick = { onSelectAiProvider(provider) },
                    accent = active,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = provider.label,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        LiquidGlassSurface(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Active: ${state.activeProviderLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Chat bar chips se kisi bhi ek AI (Reet / Friday / Jarvis / Custom), All, ya Discuss ko directly chun sakte ho.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fast Groq Acceleration (Reet & Jarvis <1s)", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Jab Gemini/OpenRouter key na ho ya slow ho, to Groq ke alag fast models (Qwen3 / GPT OSS) se turant reply do.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.fastGroqFallbackForSquad, onCheckedChange = onToggleFastGroqFallback)
                }
            }
        }
        Text("Personality Presets", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (preset in AppPreferences.PERSONA_PRESETS) {
                val resolvedPresetPrompt = AppPreferences.resolvePersonaPrompt(preset.prompt, state.companionNickname)
                val active = systemPrompt.trim() == resolvedPresetPrompt.trim()
                WaterDropButton(
                    onClick = {
                        onSystemPromptChange(resolvedPresetPrompt)
                        onApplyPersona(preset)
                    },
                    accent = active,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = preset.label,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = onSystemPromptChange,
                    label = { Text("System Prompt Instructions") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    shape = RoundedCornerShape(16.dp),
                )
                WaterDropButton(onClick = onSavePrompt, accent = true, modifier = Modifier.fillMaxWidth()) {
                    Text("Save Prompt", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ModelWisePluginsSettingsPage(
    state: ReetUiState,
    onAddAiPlugin: (String, String, String, String, Set<String>, String) -> Unit,
    onToggleAiPluginEnabled: (String, Boolean) -> Unit,
    onToggleAiPluginAgent: (String, String) -> Unit,
    onDeleteAiPlugin: (String) -> Unit,
    onRestorePreInstalledPlugins: () -> Unit,
) {
    var pluginFilterAgent by remember { mutableStateOf("ALL") }
    var newPluginName by remember { mutableStateOf("") }
    var newPluginDesc by remember { mutableStateOf("") }
    var newPluginTrigger by remember { mutableStateOf("") }
    var newPluginKind by remember { mutableStateOf("prompt") }
    var newPluginTarget by remember { mutableStateOf("") }
    var newPluginAgents by remember { mutableStateOf(AiPluginRecord.DEFAULT_ALL_AGENTS) }

    val modelOptions = listOf(
        Triple(AiPluginRecord.AGENT_REET, "Reet", SquadChipMode.REET),
        Triple(AiPluginRecord.AGENT_FRIDAY, "Friday", SquadChipMode.FRIDAY),
        Triple(AiPluginRecord.AGENT_JARVIS, "Jarvis", SquadChipMode.JARVIS),
        Triple(AiPluginRecord.AGENT_CUSTOM, "Custom", SquadChipMode.CUSTOM),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Pre-Installed & Model Plugins", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Har plugin ko model-wise ON/OFF aur assign karein.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    WaterDropButton(
                        onClick = onRestorePreInstalledPlugins,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restore", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    val allFilterActive = pluginFilterAgent == "ALL"
                    WaterDropButton(
                        onClick = { pluginFilterAgent = "ALL" },
                        accent = allFilterActive,
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "All (${state.aiPlugins.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (allFilterActive) Color.White else MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    for ((agentKey, label, chipMode) in modelOptions) {
                        val vis = squadChipVisual(chipMode, MaterialTheme.colorScheme.secondary)
                        val active = pluginFilterAgent == agentKey
                        val count = state.aiPlugins.count { it.assignedAgents.isEmpty() || agentKey in it.assignedAgents }
                        WaterDropButton(
                            onClick = { pluginFilterAgent = agentKey },
                            accent = active,
                            accentColor = vis.color,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = vis.icon,
                                    contentDescription = null,
                                    tint = if (active) Color.White else vis.color,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "$label ($count)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                    }
                }
                val visiblePlugins = remember(state.aiPlugins, pluginFilterAgent) {
                    if (pluginFilterAgent == "ALL") state.aiPlugins
                    else state.aiPlugins.filter { it.assignedAgents.isEmpty() || pluginFilterAgent in it.assignedAgents }
                }
                if (visiblePlugins.isEmpty()) {
                    Text(
                        text = "Is model par abhi koi plugin nahi hai. Niche naya plugin banayein ya Restore tap karein.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    for (plugin in visiblePlugins) {
                        LiquidGlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            elevation = 2.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = buildString {
                                                append(plugin.name)
                                                if (plugin.preInstalled) append(" • Built-in")
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = buildString {
                                                append(if (plugin.triggerPrefix.isBlank()) "Always ON" else "Trigger: ${plugin.triggerPrefix}")
                                                append(" • ${plugin.actionKind}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        if (plugin.description.isNotBlank()) {
                                            Text(
                                                text = plugin.description,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = plugin.enabled,
                                        onCheckedChange = { onToggleAiPluginEnabled(plugin.id, it) },
                                    )
                                    IconButton(
                                        onClick = { onDeleteAiPlugin(plugin.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Remove plugin",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    for ((agentKey, label, chipMode) in modelOptions) {
                                        val vis = squadChipVisual(chipMode, MaterialTheme.colorScheme.secondary)
                                        val assigned = plugin.assignedAgents.isEmpty() || agentKey in plugin.assignedAgents
                                        WaterDropButton(
                                            onClick = { onToggleAiPluginAgent(plugin.id, agentKey) },
                                            accent = assigned,
                                            accentColor = vis.color,
                                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Icon(
                                                    imageVector = vis.icon,
                                                    contentDescription = null,
                                                    tint = if (assigned) Color.White else vis.color,
                                                    modifier = Modifier.size(11.dp),
                                                )
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (assigned) Color.White else MaterialTheme.colorScheme.onBackground,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Add New Plugin (AI Model-Wise)", fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val quickTemplates = listOf(
                        Triple("News / API", "webhook", "https://hn.algolia.com/api/v1/search?query={query_or_ai}&hitsPerPage=3"),
                        Triple("Jokes API", "webhook", "https://official-joke-api.appspot.com/random_joke"),
                        Triple("AI Role", "prompt", "Give ultra-concise practical step-by-step guidance."),
                        Triple("Device Tool", "tool", "get_device_status"),
                    )
                    for ((lbl, knd, tgt) in quickTemplates) {
                        WaterDropButton(
                            onClick = {
                                newPluginName = lbl
                                newPluginKind = knd
                                newPluginTarget = tgt
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) { Text(lbl, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold) }
                    }
                }
                OutlinedTextField(
                    value = newPluginName,
                    onValueChange = { newPluginName = it },
                    label = { Text("Plugin Name (e.g. Tech News, Code Reviewer)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPluginTrigger,
                    onValueChange = { newPluginTrigger = it },
                    label = { Text("Trigger (Optional: /news — blank = Always ON)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val kindOptions = listOf(
                        "prompt" to "AI Prompt",
                        "webhook" to "Web API (GET)",
                        "tool" to "Built-in Tool",
                        "open_app" to "Open App",
                        "open_url" to "Open Link",
                    )
                    for ((code, lbl) in kindOptions) {
                        val active = newPluginKind == code
                        WaterDropButton(
                            onClick = { newPluginKind = code },
                            accent = active,
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = lbl,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = newPluginTarget,
                    onValueChange = { newPluginTarget = it },
                    label = {
                        Text(
                            when (newPluginKind) {
                                "webhook" -> "API URL (supports {query}, e.g. https://...)"
                                "open_url" -> "Link URL (supports {query})"
                                "open_app" -> "Android App Name"
                                "tool" -> "Tool: get_weather, wikipedia_search, get_device_status"
                                else -> "AI Instruction / System Skill Prompt"
                            }
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPluginDesc,
                    onValueChange = { newPluginDesc = it },
                    label = { Text("Short Description (Optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Kis AI Model Par Lagana Hai:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    val allPicked = newPluginAgents.containsAll(AiPluginRecord.DEFAULT_ALL_AGENTS)
                    WaterDropButton(
                        onClick = { newPluginAgents = AiPluginRecord.DEFAULT_ALL_AGENTS },
                        accent = allPicked,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "All AIs",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (allPicked) Color.White else MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    for ((agentKey, label, chipMode) in modelOptions) {
                        val vis = squadChipVisual(chipMode, MaterialTheme.colorScheme.secondary)
                        val picked = agentKey in newPluginAgents
                        WaterDropButton(
                            onClick = {
                                newPluginAgents = if (picked && newPluginAgents.size > 1) {
                                    newPluginAgents - agentKey
                                } else {
                                    newPluginAgents + agentKey
                                }
                            },
                            accent = picked,
                            accentColor = vis.color,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = vis.icon,
                                    contentDescription = null,
                                    tint = if (picked) Color.White else vis.color,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (picked) Color.White else MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                    }
                }
                WaterDropButton(
                    onClick = {
                        onAddAiPlugin(newPluginName, newPluginTrigger, newPluginKind, newPluginTarget, newPluginAgents, newPluginDesc)
                        newPluginName = ""
                        newPluginTrigger = ""
                        newPluginTarget = ""
                        newPluginDesc = ""
                    },
                    enabled = newPluginName.isNotBlank() && newPluginTarget.isNotBlank(),
                    accent = newPluginName.isNotBlank() && newPluginTarget.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Add Plugin",
                        color = if (newPluginName.isNotBlank() && newPluginTarget.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun BuiltInCapabilitiesSettingsPage(
    state: ReetUiState,
    onRequestContactsPermission: () -> Unit,
    onRunQuickPhoneAction: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onSavePluginSettings: (Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, String, String, String) -> Unit,
    onTestInstagramConnection: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    var enablePhone by remember(state.enablePhonePlugin) { mutableStateOf(state.enablePhonePlugin) }
    var enableIg by remember(state.enableInstagramPlugin) { mutableStateOf(state.enableInstagramPlugin) }
    var enableSearch by remember(state.enableWebSearch) { mutableStateOf(state.enableWebSearch) }
    var enableProductivity by remember(state.enableProductivityPlugin) { mutableStateOf(state.enableProductivityPlugin) }
    var enableScreenControl by remember(state.enableScreenControlPlugin) { mutableStateOf(state.enableScreenControlPlugin) }
    var enableUtilities by remember(state.enableUtilitiesPlugin) { mutableStateOf(state.enableUtilitiesPlugin) }
    var defaultCity by remember(state.defaultCity) { mutableStateOf(state.defaultCity) }
    var igAccountId by remember(state.instagramAccountId) { mutableStateOf(state.instagramAccountId) }
    var igToken by remember(state.instagramAccessToken) { mutableStateOf(state.instagramAccessToken) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Screen & Shizuku Control", fontWeight = FontWeight.Bold)
                        Text(
                            text = "App screen reading, auto-tap/scroll, screenshot + Shizuku ADB toggles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enableScreenControl, onCheckedChange = { enableScreenControl = it })
                }
                WaterDropButton(
                    onClick = onOpenAccessibilitySettings,
                    accent = !state.accessibilityEnabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (state.accessibilityEnabled) "Accessibility Screen Agent: Active" else "Enable Reet Accessibility Control",
                        color = if (!state.accessibilityEnabled) Color.White else MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = onRequestShizukuPermission,
                        accent = state.shizukuStatus == ShizukuStatus.NEEDS_PERMISSION,
                        modifier = Modifier.weight(1.3f),
                    ) {
                        val statusText = when (state.shizukuStatus) {
                            ShizukuStatus.READY -> "Shizuku: ${state.shizukuPrivilegeLabel}"
                            ShizukuStatus.NEEDS_PERMISSION -> "Grant Shizuku Access"
                            ShizukuStatus.NOT_RUNNING -> "Shizuku: Not Running"
                        }
                        Text(
                            text = statusText,
                            color = if (state.shizukuStatus == ShizukuStatus.NEEDS_PERMISSION) Color.White else MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    WaterDropButton(
                        onClick = { uriHandler.openUri(AppPreferences.SHIZUKU_DOWNLOAD_URL) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Get Shizuku", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Phone Control Plugin", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Installed Apps, Media & Volume, Contacts, WhatsApp, Alarm & Flashlight.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enablePhone, onCheckedChange = { enablePhone = it })
                }
                WaterDropButton(
                    onClick = onRequestContactsPermission,
                    accent = !state.contactsPermissionGranted,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (state.contactsPermissionGranted) "Contacts Permission: Granted" else "Grant Contacts Permission",
                        color = if (!state.contactsPermissionGranted) Color.White else MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val quickActions = listOf(
                        "routine_morning" to "Morning Brief",
                        "routine_study" to "Study Mode",
                        "routine_night" to "Night Mode",
                        "media_toggle" to "Play / Pause",
                        "vol_up" to "Vol +",
                        "vol_down" to "Vol -",
                        "read_screen" to "Read Screen",
                        "apps_list" to "Apps List",
                        "status" to "Device Status",
                        "flash_on" to "Flash ON",
                        "flash_off" to "Flash OFF",
                        "wifi" to "Wi-Fi Panel",
                    )
                    for ((actionKey, actionLabel) in quickActions) {
                        WaterDropButton(
                            onClick = { onRunQuickPhoneAction(actionKey) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) { Text(actionLabel, style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Live Google Web Search", fontWeight = FontWeight.SemiBold)
                        Text("Latest news, scores & live web answers.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = enableSearch, onCheckedChange = { enableSearch = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Tasks, Habits & Routines", fontWeight = FontWeight.SemiBold)
                        Text("Reminders, habits, expenses & checklists.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = enableProductivity, onCheckedChange = { enableProductivity = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Utilities (Zero API Key)", fontWeight = FontWeight.SemiBold)
                        Text("Open-Meteo Weather, FX, Dictionary & Wikipedia.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = enableUtilities, onCheckedChange = { enableUtilities = it })
                }
                OutlinedTextField(
                    value = defaultCity,
                    onValueChange = { defaultCity = it },
                    label = { Text("Default City for Weather & Morning Routine") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Instagram Official Plugin", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Meta Graph API: profile stats, posts, comments & publishing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enableIg, onCheckedChange = { enableIg = it })
                }
                WaterDropButton(
                    onClick = { uriHandler.openUri(AppPreferences.META_DEV_URL) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Meta Instagram API Docs", fontWeight = FontWeight.SemiBold) }
                OutlinedTextField(
                    value = igAccountId,
                    onValueChange = { igAccountId = it },
                    label = { Text("Instagram Business Account ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = igToken,
                    onValueChange = { igToken = it },
                    label = { Text("Meta Graph API Access Token") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = {
                            onSavePluginSettings(enablePhone, enableIg, enableSearch, enableProductivity, enableScreenControl, enableUtilities, defaultCity, igAccountId, igToken)
                            onTestInstagramConnection()
                        },
                        enabled = igAccountId.isNotBlank() && igToken.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) { Text("Test IG", fontWeight = FontWeight.SemiBold) }
                    WaterDropButton(
                        onClick = { onSavePluginSettings(enablePhone, enableIg, enableSearch, enableProductivity, enableScreenControl, enableUtilities, defaultCity, igAccountId, igToken) },
                        accent = true,
                        modifier = Modifier.weight(1f),
                    ) { Text("Save Plugins", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun CustomSkillsSettingsPage(
    state: ReetUiState,
    onAddCustomSkill: (String, String, String) -> Unit,
    onDeleteCustomSkill: (Long) -> Unit,
) {
    var skillTrigger by remember { mutableStateOf("") }
    var skillType by remember { mutableStateOf("open_app") }
    var skillTarget by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Apna khud ka voice/chat shortcut banayein — trigger bolte hi Reet turant action chala degi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = skillTrigger,
                    onValueChange = { skillTrigger = it },
                    label = { Text("Trigger Phrase (e.g. office jao)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val types = listOf("open_app" to "Open App", "open_url" to "Open URL", "routine" to "Routine", "prompt" to "AI Prompt")
                    for ((code, lbl) in types) {
                        val active = skillType == code
                        WaterDropButton(
                            onClick = { skillType = code },
                            accent = active,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = lbl,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = skillTarget,
                    onValueChange = { skillTarget = it },
                    label = {
                        Text(
                            when (skillType) {
                                "open_app" -> "App Name (e.g. Paytm, Maps)"
                                "open_url" -> "URL or Search (e.g. https://...)"
                                "routine" -> "Routine: morning, study, night, music"
                                else -> "Prompt Instruction"
                            }
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                WaterDropButton(
                    onClick = {
                        onAddCustomSkill(skillTrigger, skillType, skillTarget)
                        skillTrigger = ""
                        skillTarget = ""
                    },
                    enabled = skillTrigger.isNotBlank() && skillTarget.isNotBlank(),
                    accent = skillTrigger.isNotBlank() && skillTarget.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Save Custom Skill",
                        color = if (skillTrigger.isNotBlank() && skillTarget.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }
                for (skill in state.customSkills) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("\"${skill.triggerPhrase}\"", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            Text("${skill.actionType} -> ${skill.actionValue}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDeleteCustomSkill(skill.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete skill", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun McpServersSettingsPage(
    state: ReetUiState,
    onToggleWorkspacePlugin: (Boolean) -> Unit,
    onSaveGitHubSettings: (String, String) -> Unit,
    onTestGitHubConnection: () -> Unit,
    onToggleMcpServer: (Boolean, String, Boolean) -> Unit,
    onRegenerateMcpToken: () -> Unit,
    onCopyMcpClientConfig: () -> String,
    onAddMcpServer: (String, String, String) -> Unit,
    onSyncMcpServer: (Long) -> Unit,
    onToggleRemoteMcpServer: (Long, Boolean) -> Unit,
    onDeleteMcpServer: (Long) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var mcpPortText by remember(state.mcpServerPort) { mutableStateOf(state.mcpServerPort.toString()) }
    var mcpAllowLan by remember(state.mcpAllowLan) { mutableStateOf(state.mcpAllowLan) }
    var remoteMcpName by remember { mutableStateOf("") }
    var remoteMcpUrl by remember { mutableStateOf("") }
    var remoteMcpToken by remember { mutableStateOf("") }
    var ghTokenInput by remember(state.githubToken) { mutableStateOf(state.githubToken) }
    var ghRepoInput by remember(state.githubDefaultRepo) { mutableStateOf(state.githubDefaultRepo) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Built-In Terminal, Workspace & GitHub Tools", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Reet, Friday & Jarvis sabhi AIs terminal commands run kar sakte hain, apps bana sakte hain, aur GitHub par code push kar sakte hain.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.enableWorkspacePlugin, onCheckedChange = onToggleWorkspacePlugin)
                }
                OutlinedTextField(
                    value = ghTokenInput,
                    onValueChange = { ghTokenInput = it },
                    label = { Text("GitHub Personal Token (ghp_... / github_pat_...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = ghRepoInput,
                    onValueChange = { ghRepoInput = it },
                    label = { Text("Default GitHub Repo (owner/repo)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = {
                            onSaveGitHubSettings(ghTokenInput, ghRepoInput)
                            onTestGitHubConnection()
                        },
                        enabled = ghTokenInput.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) { Text("Test GitHub", fontWeight = FontWeight.SemiBold) }
                    WaterDropButton(
                        onClick = { onSaveGitHubSettings(ghTokenInput, ghRepoInput) },
                        accent = true,
                        modifier = Modifier.weight(1f),
                    ) { Text("Save GitHub", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Reet Built-in MCP Server", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (state.mcpServerRunning) {
                                "Running: ${state.mcpEndpointUrl}"
                            } else {
                                "Expose Reet phone & screen tools via Streamable HTTP (/mcp)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.mcpServerRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.mcpServerEnabled,
                        onCheckedChange = { enabled -> onToggleMcpServer(enabled, mcpPortText, mcpAllowLan) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = mcpPortText,
                        onValueChange = { mcpPortText = it },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    Row(modifier = Modifier.weight(1.4f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow Wi-Fi LAN", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Text("0.0.0.0 bind", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = mcpAllowLan, onCheckedChange = { mcpAllowLan = it })
                    }
                }
                Text("Bearer Token: ${state.mcpBearerToken}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = { clipboard.setText(AnnotatedString(onCopyMcpClientConfig())) },
                        accent = true,
                        modifier = Modifier.weight(1.3f),
                    ) { Text("Copy .mcp.json", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
                    WaterDropButton(onClick = onRegenerateMcpToken, modifier = Modifier.weight(1f)) {
                        Text("New Token", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Text("Connect Remote MCP Servers (ARC MCP / PC / Termux)", fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = remoteMcpName,
                    onValueChange = { remoteMcpName = it },
                    label = { Text("Server Name (e.g. ARC MCP)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = remoteMcpUrl,
                    onValueChange = { remoteMcpUrl = it },
                    label = { Text("MCP URL (e.g. http://127.0.0.1:8080/mcp)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = remoteMcpToken,
                    onValueChange = { remoteMcpToken = it },
                    label = { Text("Bearer Token (Optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                WaterDropButton(
                    onClick = {
                        onAddMcpServer(remoteMcpName, remoteMcpUrl, remoteMcpToken)
                        remoteMcpName = ""
                        remoteMcpUrl = ""
                        remoteMcpToken = ""
                    },
                    enabled = remoteMcpUrl.isNotBlank(),
                    accent = remoteMcpUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Connect & Sync MCP Tools",
                        color = if (remoteMcpUrl.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }
                for (srv in state.mcpServers) {
                    val toolCount = remember(srv.toolsJson) { McpRemoteToolMapper.parseCachedTools(srv).size }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${srv.name} ($toolCount tools)", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            Text(srv.serverUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onSyncMcpServer(srv.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Sync MCP tools", modifier = Modifier.size(16.dp))
                        }
                        Switch(checked = srv.enabled, onCheckedChange = { onToggleRemoteMcpServer(srv.id, it) })
                        IconButton(onClick = { onDeleteMcpServer(srv.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove MCP server", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettingsPage(
    selectedTheme: AppThemeMode,
    showMeta: Boolean,
    onSelectTheme: (AppThemeMode) -> Unit,
    onToggleMeta: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("UI Color Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (mode in AppThemeMode.entries) {
                val active = selectedTheme == mode
                WaterDropButton(
                    onClick = { onSelectTheme(mode) },
                    accent = active,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = mode.label,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Show Model Info in Chat", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Display model tag, latency & mode under replies.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = showMeta, onCheckedChange = onToggleMeta)
            }
        }
    }
}

@Composable
private fun VoiceAndWakeSettingsPage(
    state: ReetUiState,
    handsFree: Boolean,
    voiceRate: Float,
    onHandsFreeChange: (Boolean) -> Unit,
    onVoiceRateChange: (Float) -> Unit,
    onSaveVoiceSettings: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSaveWakeWordConfig: (String, Boolean, Boolean) -> Unit,
) {
    var wakePhrases by remember(state.wakeWordPhrases) { mutableStateOf(state.wakeWordPhrases) }
    var wakeCue by remember(state.wakeWordCueEnabled) { mutableStateOf(state.wakeWordCueEnabled) }
    var wakeSmart by remember(state.wakeWordSmartMatch) { mutableStateOf(state.wakeWordSmartMatch) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hands-Free Voice Conversation", fontWeight = FontWeight.SemiBold)
                        Text("Auto-speaks replies & restarts Mic after speaking.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = handsFree, onCheckedChange = onHandsFreeChange)
                }
                Text("Voice Speed: %.2fx".format(voiceRate), style = MaterialTheme.typography.labelMedium)
                Slider(value = voiceRate, onValueChange = onVoiceRateChange, valueRange = 0.75f..1.5f)
                WaterDropButton(onClick = onSaveVoiceSettings, accent = true, modifier = Modifier.fillMaxWidth()) {
                    Text("Save Voice Settings", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wake Word (Hello Reet / Reet)", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (state.wakeWordServiceRunning) {
                                "Listening active — say \"Hello Reet\" or \"Hello Reet + command\"."
                            } else {
                                "Hands-free wake detection via Android microphone service."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.wakeWordServiceRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.wakeWordEnabled, onCheckedChange = onToggleWakeWord)
                }
                OutlinedTextField(
                    value = wakePhrases,
                    onValueChange = { wakePhrases = it },
                    label = { Text("Wake Phrases (comma separated)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Speak 'Haan?' Reply Cue", fontWeight = FontWeight.SemiBold)
                        Text("Speaks a quick cue before listening when you say 'Hello Reet'.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = wakeCue, onCheckedChange = { wakeCue = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart Accent Match", fontWeight = FontWeight.SemiBold)
                        Text("Matches close speech variants like 'Hello Read' or 'Hey Rit'.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = wakeSmart, onCheckedChange = { wakeSmart = it })
                }
                WaterDropButton(
                    onClick = { onSaveWakeWordConfig(wakePhrases, wakeCue, wakeSmart) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save Wake Word Options", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun CompanionSettingsPage(
    state: ReetUiState,
    onRequestNotificationPermission: () -> Unit,
    onSaveCompanionSettings: (String, Boolean, String, String, String, String) -> Unit,
    onTestCompanionCheckIn: () -> Unit,
) {
    var nickname by remember(state.companionNickname) { mutableStateOf(state.companionNickname) }
    var checkInEnabled by remember(state.companionCheckInEnabled) { mutableStateOf(state.companionCheckInEnabled) }
    var slot1 by remember(state.checkInSlot1) { mutableStateOf(state.checkInSlot1) }
    var slot2 by remember(state.checkInSlot2) { mutableStateOf(state.checkInSlot2) }
    var slot3 by remember(state.checkInSlot3) { mutableStateOf(state.checkInSlot3) }
    var slot4 by remember(state.checkInSlot4) { mutableStateOf(state.checkInSlot4) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Check-in Notifications", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Roz 3-4 baar Reet baby / baabu / shona bolkar haal-chaal poochegi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = checkInEnabled, onCheckedChange = { checkInEnabled = it })
                }
                if (!state.notificationsPermissionGranted) {
                    WaterDropButton(onClick = onRequestNotificationPermission, accent = true, modifier = Modifier.fillMaxWidth()) {
                        Text("Allow Notification Permission", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text("Your Nickname (e.g. Tittu)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = slot1,
                        onValueChange = { slot1 = it },
                        label = { Text("Time 1 (${CompanionMessageBank.formatTimeDisplay(slot1)})") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = slot2,
                        onValueChange = { slot2 = it },
                        label = { Text("Time 2 (${CompanionMessageBank.formatTimeDisplay(slot2)})") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = slot3,
                        onValueChange = { slot3 = it },
                        label = { Text("Time 3 (${CompanionMessageBank.formatTimeDisplay(slot3)})") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = slot4,
                        onValueChange = { slot4 = it },
                        label = { Text("Time 4 (Optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = { onSaveCompanionSettings(nickname, checkInEnabled, slot1, slot2, slot3, slot4) },
                        accent = true,
                        modifier = Modifier.weight(1.3f),
                    ) { Text("Save Check-ins", color = Color.White, fontWeight = FontWeight.Bold) }
                    WaterDropButton(onClick = onTestCompanionCheckIn, modifier = Modifier.weight(1f)) {
                        Text("Test Now", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutsSecuritySettingsPage(
    state: ReetUiState,
    biometricLock: Boolean,
    onToggleBiometricLock: (Boolean) -> Unit,
    onStartTemporaryChatShortcut: () -> Unit,
    onUsePhotoCaptionShortcut: () -> Unit,
    onUseShortcutPrompt: (String) -> Unit,
    onExportFullBackup: () -> Unit,
    onRestoreFullBackup: () -> Unit,
    onExportTrainingJsonl: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Fingerprint / PIN App Lock", fontWeight = FontWeight.SemiBold)
                    Text("Protects your chats & personal memories on startup.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = biometricLock, onCheckedChange = onToggleBiometricLock)
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Prompt Shortcuts", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = onStartTemporaryChatShortcut,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.VisibilityOff, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Private Chat", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    WaterDropButton(
                        onClick = onUsePhotoCaptionShortcut,
                        accent = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Photo -> IG Caption", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
                    for ((label, template) in QUICK_PROMPT_SHORTCUTS) {
                        WaterDropButton(
                            onClick = { onUseShortcutPrompt(template) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) { Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backup & Learning (${state.trainingPairsCount} liked pairs)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(onClick = onExportFullBackup, accent = true, modifier = Modifier.weight(1f)) {
                        Text("Backup JSON", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    WaterDropButton(onClick = onRestoreFullBackup, modifier = Modifier.weight(1f)) {
                        Text("Restore JSON", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                WaterDropButton(
                    onClick = onExportTrainingJsonl,
                    enabled = state.trainingPairsCount > 0,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Training JSONL", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyOrganizerSection(
    state: ReetUiState,
    onRequestNotificationPermission: () -> Unit,
    onAddTask: (String, Int?, Int?, Int?, Int?) -> Unit,
    onToggleTaskDone: (TaskItem) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onAddHabit: (String, Int) -> Unit,
    onStepHabit: (Long) -> Unit,
    onDeleteHabit: (Long) -> Unit,
    onAddExpense: (String, String, String) -> Unit,
    onDeleteExpense: (Long) -> Unit,
) {
    var taskTitle by remember { mutableStateOf("") }
    var reminderChoice by remember { mutableIntStateOf(0) }
    var habitTitle by remember { mutableStateOf("") }
    var habitTarget by remember { mutableIntStateOf(1) }
    var expAmount by remember { mutableStateOf("") }
    var expCategory by remember { mutableStateOf("Food") }
    var expNote by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!state.notificationsPermissionGranted) {
            WaterDropButton(onClick = onRequestNotificationPermission, accent = true, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Notifications, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Allow Reminder Notifications", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tasks & Reminders (${state.tasks.count { !it.isDone }} pending)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = taskTitle,
                    onValueChange = { taskTitle = it },
                    label = { Text("Add task or reminder...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val chips = listOf(0 to "No alarm", 1 to "In 15m", 2 to "In 1h", 3 to "Tomorrow 9AM")
                    for ((idx, label) in chips) {
                        val active = reminderChoice == idx
                        WaterDropButton(onClick = { reminderChoice = idx }, accent = active, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                            Text(label, color = if (active) Color.White else MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                WaterDropButton(
                    onClick = {
                        when (reminderChoice) {
                            1 -> onAddTask(taskTitle, 15, null, null, null)
                            2 -> onAddTask(taskTitle, 60, null, null, null)
                            3 -> onAddTask(taskTitle, null, 9, 0, 1)
                            else -> onAddTask(taskTitle, null, null, null, null)
                        }
                        taskTitle = ""
                        reminderChoice = 0
                    },
                    enabled = taskTitle.isNotBlank(),
                    accent = taskTitle.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Add Task", color = if (taskTitle.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                }
                if (state.tasks.isEmpty()) {
                    Text("No tasks yet. You can also ask Reet in Chat to set reminders!", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    for (task in state.tasks.take(25)) {
                        Row(modifier = Modifier.fillMaxWidth().clickable { onToggleTaskDone(task) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (task.isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = "Toggle done",
                                tint = if (task.isDone) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
                                    color = if (task.isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                                )
                                task.dueAt?.let { due -> Text(ReminderScheduler.formatTimestamp(due), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                            }
                            IconButton(onClick = { onDeleteTask(task.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete task", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Color(0xFFF97316), modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Daily Habits (${state.habits.count { it.isCompletedToday }}/${state.habits.size} done)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = habitTitle,
                    onValueChange = { habitTitle = it },
                    label = { Text("Add habit (e.g. Workout, Drink Water)...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((target, label) in listOf(1 to "1x / day", 3 to "3x / day", 8 to "8x Water")) {
                        val active = habitTarget == target
                        WaterDropButton(onClick = { habitTarget = target }, accent = active, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                            Text(label, color = if (active) Color.White else MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                WaterDropButton(
                    onClick = {
                        onAddHabit(habitTitle, habitTarget)
                        habitTitle = ""
                        habitTarget = 1
                    },
                    enabled = habitTitle.isNotBlank(),
                    accent = habitTitle.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Add Habit", color = if (habitTitle.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                }
                for (habit in state.habits) {
                    Row(modifier = Modifier.fillMaxWidth().clickable { onStepHabit(habit.id) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (habit.isCompletedToday) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = "Progress habit",
                            tint = if (habit.isCompletedToday) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(habit.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("${habit.todayCount}/${habit.targetCount} today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (habit.streak > 0) {
                            Text("${habit.streak}d streak", style = MaterialTheme.typography.labelSmall, color = Color(0xFFF97316), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                        }
                        IconButton(onClick = { onDeleteHabit(habit.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete habit", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Expense Tracker", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassSurface(shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f), elevation = 2.dp) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(String.format(Locale.getDefault(), "%.2f", state.expenseStats.todayTotal), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    LiquidGlassSurface(shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f), elevation = 2.dp) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("This Month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(String.format(Locale.getDefault(), "%.2f", state.expenseStats.monthTotal), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (state.weeklySpendPoints.any { it.total > 0.0 }) {
                    val maxSpend = state.weeklySpendPoints.maxOfOrNull { it.total }?.coerceAtLeast(1.0) ?: 1.0
                    Text("Last 7 Days Chart", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        for (point in state.weeklySpendPoints) {
                            val ratio = (point.total / maxSpend).toFloat().coerceIn(0.06f, 1f)
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom,
                            ) {
                                if (point.total > 0.0) {
                                    Text("${point.total.toInt()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                }
                                Spacer(Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.65f)
                                        .height((62f * ratio).dp)
                                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                        .background(
                                            if (point.total > 0.0) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                        ),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(point.label.take(3), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (state.expenseStats.categoryTotals.isNotEmpty() && state.expenseStats.monthTotal > 0.0) {
                    Text("Category Breakdown", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    for ((cat, amt) in state.expenseStats.categoryTotals) {
                        val pct = ((amt / state.expenseStats.monthTotal) * 100.0).toInt().coerceIn(1, 100)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("$cat ($pct%)", style = MaterialTheme.typography.labelSmall)
                                Text(String.format(Locale.getDefault(), "%.0f", amt), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(pct / 100f)
                                        .height(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = expAmount,
                        onValueChange = { expAmount = it },
                        label = { Text("Amount") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = expNote,
                        onValueChange = { expNote = it },
                        label = { Text("Note") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1.4f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (cat in EXPENSE_CATEGORIES) {
                        val active = expCategory == cat
                        WaterDropButton(onClick = { expCategory = cat }, accent = active, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                            Text(cat, color = if (active) Color.White else MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                WaterDropButton(
                    onClick = {
                        onAddExpense(expAmount, expCategory, expNote)
                        expAmount = ""
                        expNote = ""
                    },
                    enabled = expAmount.isNotBlank(),
                    accent = expAmount.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Log Expense", color = if (expAmount.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                }
                for (exp in state.expenses.take(20)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = String.format(Locale.getDefault(), "%.2f • %s%s", exp.amount, exp.category, if (exp.note.isNotBlank()) " (${exp.note})" else ""),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(ReminderScheduler.formatTimestamp(exp.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDeleteExpense(exp.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete expense", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MemorySection(
    state: ReetUiState,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onSaveFirebaseConfig: (String, String, String, Boolean) -> Unit,
    onImportFirebaseConfigJson: (String) -> Unit,
    onCloudSignUp: (String, String) -> Unit,
    onCloudSignIn: (String, String) -> Unit,
    onCloudSignOut: () -> Unit,
    onSyncCloudNow: () -> Unit,
    onExportTrainingJsonl: () -> Unit,
    onExportFullBackup: () -> Unit,
    onRestoreFullBackup: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var newFact by remember { mutableStateOf("") }
    var projectId by remember(state.firebaseProjectId) { mutableStateOf(state.firebaseProjectId) }
    var appId by remember(state.firebaseAppId) { mutableStateOf(state.firebaseAppId) }
    var apiKey by remember(state.firebaseApiKey) { mutableStateOf(state.firebaseApiKey) }
    var autoSync by remember(state.firebaseAutoSync) { mutableStateOf(state.firebaseAutoSync) }
    var showConfigEditor by remember(state.isFirebaseConfigured) { mutableStateOf(!state.isFirebaseConfigured) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (state.firebaseUserEmail != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudSync,
                            contentDescription = null,
                            tint = if (state.firebaseUserEmail != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Firebase Cloud Sync", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = when {
                                    state.firebaseUserEmail != null -> "Connected: ${state.firebaseUserEmail}"
                                    state.isFirebaseConfigured -> "Project configured — sign in below"
                                    else -> "Memories, Chats, Tasks & Expenses cloud backup"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.isFirebaseConfigured) {
                            TextButton(onClick = { showConfigEditor = !showConfigEditor }) {
                                Text(if (showConfigEditor) "Hide" else "Config")
                            }
                        }
                    }

                    AnimatedVisibility(visible = showConfigEditor) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            WaterDropButton(
                                onClick = {
                                    val pasted = clipboard.getText()?.text.orEmpty()
                                    onImportFirebaseConfigJson(pasted)
                                },
                                accent = true,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.ContentPaste, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Paste Firebase Config JSON", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedTextField(value = projectId, onValueChange = { projectId = it }, label = { Text("Firebase Project ID") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = appId, onValueChange = { appId = it }, label = { Text("Firebase Android App ID") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Firebase API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                            WaterDropButton(
                                onClick = { onSaveFirebaseConfig(projectId, appId, apiKey, autoSync) },
                                enabled = projectId.isNotBlank() && appId.isNotBlank() && apiKey.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Save Firebase Config", fontWeight = FontWeight.SemiBold) }
                        }
                    }

                    if (state.isFirebaseConfigured) {
                        if (state.firebaseUserEmail == null) {
                            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password (6+ chars)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                WaterDropButton(onClick = { onCloudSignIn(email, password) }, enabled = !state.isCloudSyncing && email.isNotBlank() && password.isNotBlank(), accent = true, modifier = Modifier.weight(1f)) {
                                    Text("Sign In", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                WaterDropButton(onClick = { onCloudSignUp(email, password) }, enabled = !state.isCloudSyncing && email.isNotBlank() && password.length >= 6, modifier = Modifier.weight(1f)) {
                                    Text("Create Account", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto Cloud Sync", fontWeight = FontWeight.SemiBold)
                                    val syncedLabel = if (state.lastCloudSyncAt > 0L) "Last synced: ${ReminderScheduler.formatTimestamp(state.lastCloudSyncAt)}" else "Syncs memories, chats, tasks & expenses"
                                    Text(syncedLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = autoSync,
                                    onCheckedChange = { next ->
                                        autoSync = next
                                        onSaveFirebaseConfig(projectId, appId, apiKey, next)
                                    },
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                WaterDropButton(onClick = onSyncCloudNow, enabled = !state.isCloudSyncing, accent = true, modifier = Modifier.weight(1f)) {
                                    Text(if (state.isCloudSyncing) "Syncing..." else "Sync Now", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                WaterDropButton(onClick = onCloudSignOut, enabled = !state.isCloudSyncing, modifier = Modifier.weight(1f)) {
                                    Text("Sign Out", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Backup & Learning (${state.trainingPairsCount} liked pairs)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WaterDropButton(onClick = onExportFullBackup, accent = true, modifier = Modifier.weight(1f)) {
                            Text("Backup JSON", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        WaterDropButton(onClick = onRestoreFullBackup, modifier = Modifier.weight(1f)) {
                            Text("Restore JSON", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    WaterDropButton(onClick = onExportTrainingJsonl, enabled = state.trainingPairsCount > 0, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Training JSONL", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = newFact, onValueChange = { newFact = it }, label = { Text("Add memory manually") }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(20.dp))
                Spacer(Modifier.width(8.dp))
                WaterDropButton(
                    onClick = {
                        onAddMemory(newFact)
                        newFact = ""
                    },
                    enabled = newFact.isNotBlank(),
                    accent = newFact.isNotBlank(),
                ) {
                    Text("Save", color = if (newFact.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        item {
            Text("Stored Memories (${state.memories.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }

        items(state.memories, key = { it.id }) { item ->
            LiquidGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.fact, style = MaterialTheme.typography.bodyMedium)
                        Text("Source: ${item.source}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onDeleteMemory(item.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete memory")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

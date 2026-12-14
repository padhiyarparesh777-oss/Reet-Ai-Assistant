package com.reet.assistant.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.assistant.data.AiProviderMode
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.data.ChatSession
import com.reet.assistant.data.PersonaPreset
import com.reet.assistant.data.TaskItem
import com.reet.assistant.engine.CouncilMessageParser
import com.reet.assistant.engine.ImageMessageParser
import com.reet.assistant.engine.SquadChipMode
import com.reet.assistant.engine.WebCitation
import com.reet.assistant.plugins.AppPreviewSpec
import com.reet.assistant.plugins.AppPreviewTagParser
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

internal val QUICK_PROMPT_SHORTCUTS = listOf(
    "Live News" to "Aaj ki top India aur technology news web search karke batao.",
    "Phone Status" to "Mere phone ki battery, RAM, aur free storage check karo.",
    "Flashlight ON" to "Mere phone ki flashlight ON kar do.",
    "Task / Reminder" to "20 minute baad paani peene ka reminder set karo.",
    "Log Expense" to "Aaj 120rs chai aur snacks expense me likh do.",
    "IG Stats" to "Mere Instagram profile stats aur latest 3 posts dikhao.",
    "What do you know?" to "Mere baare mein abhi tak aapko kya-kya yaad hai?",
)

internal val EXPENSE_CATEGORIES = listOf("Food", "Travel", "Bills", "Shopping", "General")

@Composable
fun ReetAppScreen(
    state: ReetUiState,
    incomingDraftFlow: SharedFlow<String>,
    onRequestBiometricUnlock: () -> Unit,
    onActivateGeminiKey: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRegenerateLast: () -> Unit,
    onResolvePendingAction: (Boolean) -> Unit,
    onToggleSpeak: (ChatMessage) -> Unit,
    onToggleHandsFree: () -> Unit,
    onStartVoiceInput: ((String) -> Unit) -> Unit,
    onTakeCameraPhoto: () -> Unit,
    onPickGalleryImage: () -> Unit,
    onClearImage: () -> Unit,
    onAttachDocument: () -> Unit,
    onClearAttachment: () -> Unit,
    onReadClipboardPrompt: () -> String,
    onNewChat: () -> Unit,
    onStartTemporaryChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onTogglePinSession: (Long, Boolean) -> Unit,
    onRenameSession: (Long, String) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onShareCurrentChat: () -> Unit,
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
    onAddTask: (String, Int?, Int?, Int?, Int?) -> Unit,
    onToggleTaskDone: (TaskItem) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onAddHabit: (String, Int) -> Unit,
    onStepHabit: (Long) -> Unit,
    onDeleteHabit: (Long) -> Unit,
    onAddExpense: (String, String, String) -> Unit,
    onDeleteExpense: (Long) -> Unit,
    onSaveGeneratedImage: (String, String) -> Unit,
    onShareGeneratedImage: (String, String) -> Unit,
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
    onRateMessage: (Long, Int, String?) -> Unit,
    onApplyPersona: (PersonaPreset) -> Unit,
    onSelectAiProvider: (AiProviderMode) -> Unit,
    onSelectGeminiModel: (String) -> Unit,
    onSyncGeminiModels: () -> Unit,
    onActivateGroqKey: (String) -> Unit,
    onSelectGroqModel: (String) -> Unit,
    onSyncGroqModels: () -> Unit,
    onActivateOpenRouterKey: (String) -> Unit,
    onSelectOpenRouterModel: (String) -> Unit,
    onSelectSquadChip: (SquadChipMode) -> Unit,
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
    onToggleFastGroqFallback: (Boolean) -> Unit,
    onToggleWorkspacePlugin: (Boolean) -> Unit,
    onSaveGitHubSettings: (String, String) -> Unit,
    onTestGitHubConnection: () -> Unit,
    onRunTerminalCommand: (String) -> Unit,
    onClearTerminalLogs: () -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onReadWorkspaceFile: (String) -> String,
    onSaveWorkspaceFile: (String, String) -> Unit,
    onDeleteWorkspaceFile: (String) -> Unit,
    onOpenAppPreview: (AppPreviewSpec) -> Unit,
    onOpenActiveWorkspacePreview: () -> Unit,
    onCloseAppPreview: () -> Unit,
    onPushWorkspaceToGitHub: (String) -> Unit,
    onDismissBanner: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    if (state.isAppLocked) {
        LiquidGlassBackground {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LiquidGlassSurface(
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = "Reet AI",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        WaterDropButton(
                            onClick = onRequestBiometricUnlock,
                            accent = true,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Fingerprint, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Unlock", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var settingsInitialPage by remember { mutableStateOf<SettingsPage?>(null) }
    var correctionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var renameTarget by remember { mutableStateOf<ChatSession?>(null) }
    var draftPrompt by remember { mutableStateOf("") }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
        settingsInitialPage = null
    }

    LaunchedEffect(Unit) {
        incomingDraftFlow.collect { sharedPrompt ->
            draftPrompt = sharedPrompt
            selectedTab = 0
        }
    }

    LaunchedEffect(state.attachedImage, state.attachedDoc) {
        if (state.attachedImage != null || state.attachedDoc != null) {
            selectedTab = 0
        }
    }

    val mainTabs = listOf(
        WaterTabItem("chat", "Chat", Icons.Rounded.AutoAwesome),
        WaterTabItem("terminal", "Terminal", Icons.Rounded.Terminal),
        WaterTabItem("settings", "Settings", Icons.Rounded.Tune),
    )

    LiquidGlassBackground {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ChatHistoryDrawer(
                    sessions = state.sessions,
                    currentSessionId = state.currentSessionId,
                    isTemporaryChat = state.isTemporaryChat,
                    onNewChat = {
                        onNewChat()
                        selectedTab = 0
                        scope.launch { drawerState.close() }
                    },
                    onStartTemporaryChat = {
                        onStartTemporaryChat()
                        selectedTab = 0
                        scope.launch { drawerState.close() }
                    },
                    onSelectSession = { id ->
                        onSelectSession(id)
                        selectedTab = 0
                        scope.launch { drawerState.close() }
                    },
                    onTogglePin = onTogglePinSession,
                    onRequestRename = { renameTarget = it },
                    onDeleteSession = onDeleteSession,
                    onShareCurrentChat = {
                        onShareCurrentChat()
                        scope.launch { drawerState.close() }
                    },
                )
            },
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                topBar = {
                    GlassTopHeader(
                        state = state,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onToggleHandsFree = onToggleHandsFree,
                        onNewChat = {
                            onNewChat()
                            selectedTab = 0
                        },
                    )
                },
                bottomBar = {
                    Column(modifier = Modifier.navigationBarsPadding()) {
                        WaterDropBottomBar(
                            items = mainTabs,
                            selectedIndex = selectedTab,
                            onSelect = { selectedTab = it },
                        )
                    }
                },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    var lastBanner by remember { mutableStateOf("") }
                    state.statusBanner?.let { lastBanner = it }
                    AnimatedVisibility(
                        visible = state.statusBanner != null,
                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
                    ) {
                        val banner = lastBanner
                        LiquidGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(18.dp),
                            tint = glass.bannerTint,
                            borderTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            alphaTop = 0.88f,
                            alphaBottom = 0.70f,
                            elevation = 4.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.bannerText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = onDismissBanner,
                                    modifier = Modifier.size(22.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Dismiss",
                                        modifier = Modifier.size(16.dp),
                                        tint = glass.bannerText,
                                    )
                                }
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            if (targetState > initialState) {
                                (slideInHorizontally(tween(220)) { it / 5 } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(180)) { -it / 6 } + fadeOut(tween(150)))
                            } else {
                                (slideInHorizontally(tween(220)) { -it / 5 } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(180)) { it / 6 } + fadeOut(tween(150)))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = "main-tab-transition",
                    ) { tab ->
                        when (tab) {
                            0 -> ChatView(
                                state = state,
                                input = draftPrompt,
                                onInputChange = { draftPrompt = it },
                                onOpenSetupInSettings = {
                                    settingsInitialPage = SettingsPage.MODEL_REET
                                    selectedTab = 2
                                },
                                onSendMessage = { msg ->
                                    draftPrompt = ""
                                    onSendMessage(msg)
                                },
                                onStopGenerating = onStopGenerating,
                                onRegenerateLast = onRegenerateLast,
                                onResolvePendingAction = onResolvePendingAction,
                                onToggleSpeak = onToggleSpeak,
                                onStartVoiceInput = {
                                    onStartVoiceInput { spoken ->
                                        draftPrompt = if (draftPrompt.isBlank()) spoken else "$draftPrompt $spoken"
                                    }
                                },
                                onTakeCameraPhoto = onTakeCameraPhoto,
                                onPickGalleryImage = onPickGalleryImage,
                                onClearImage = onClearImage,
                                onAttachDocument = onAttachDocument,
                                onClearAttachment = onClearAttachment,
                                onPasteClipboard = {
                                    val pasted = onReadClipboardPrompt()
                                    if (pasted.isNotEmpty()) draftPrompt = pasted
                                },
                                onRateMessage = onRateMessage,
                                onRequestCorrection = { correctionTarget = it },
                                onSaveGeneratedImage = onSaveGeneratedImage,
                                onShareGeneratedImage = onShareGeneratedImage,
                                onSelectSquadChip = onSelectSquadChip,
                                onOpenAppPreview = onOpenAppPreview,
                                onOpenTerminalTab = { selectedTab = 1 },
                            )

                            1 -> TerminalWorkspaceTab(
                                state = state,
                                onRunCommand = onRunTerminalCommand,
                                onClearTerminal = onClearTerminalLogs,
                                onSelectWorkspace = onSelectWorkspace,
                                onReadFile = onReadWorkspaceFile,
                                onSaveFile = onSaveWorkspaceFile,
                                onDeleteFile = onDeleteWorkspaceFile,
                                onPreviewApp = onOpenActiveWorkspacePreview,
                                onPushWorkspaceToGitHub = onPushWorkspaceToGitHub,
                                onAskAiPrompt = { prompt ->
                                    draftPrompt = prompt
                                    selectedTab = 0
                                },
                            )

                            else -> SettingsHubView(
                                state = state,
                                initialPage = settingsInitialPage,
                                onClearInitialPage = { settingsInitialPage = null },
                                onActivateGeminiKey = onActivateGeminiKey,
                                onApplyPersona = onApplyPersona,
                                onSelectAiProvider = onSelectAiProvider,
                                onSelectGeminiModel = onSelectGeminiModel,
                                onSyncGeminiModels = onSyncGeminiModels,
                                onActivateGroqKey = onActivateGroqKey,
                                onSelectGroqModel = onSelectGroqModel,
                                onSyncGroqModels = onSyncGroqModels,
                                onActivateOpenRouterKey = onActivateOpenRouterKey,
                                onSelectOpenRouterModel = onSelectOpenRouterModel,
                                onSaveCustomProvider = onSaveCustomProvider,
                                onSelectActiveCustomProvider = onSelectActiveCustomProvider,
                                onToggleCustomProviderSquad = onToggleCustomProviderSquad,
                                onDeleteCustomProvider = onDeleteCustomProvider,
                                onTestCustomProvider = onTestCustomProvider,
                                onAddAiPlugin = onAddAiPlugin,
                                onToggleAiPluginEnabled = onToggleAiPluginEnabled,
                                onToggleAiPluginAgent = onToggleAiPluginAgent,
                                onDeleteAiPlugin = onDeleteAiPlugin,
                                onRestorePreInstalledPlugins = onRestorePreInstalledPlugins,
                                onSaveCompanionSettings = onSaveCompanionSettings,
                                onTestCompanionCheckIn = onTestCompanionCheckIn,
                                onSelectThemeMode = onSelectThemeMode,
                                onToggleWakeWord = onToggleWakeWord,
                                onSaveWakeWordConfig = onSaveWakeWordConfig,
                                onSaveSettings = onSaveSettings,
                                onUseShortcutPrompt = { prompt ->
                                    draftPrompt = prompt
                                    selectedTab = 0
                                },
                                onUsePhotoCaptionShortcut = {
                                    selectedTab = 0
                                    onPickGalleryImage()
                                },
                                onStartTemporaryChatShortcut = {
                                    onStartTemporaryChat()
                                    selectedTab = 0
                                },
                                onRequestContactsPermission = onRequestContactsPermission,
                                onRequestNotificationPermission = onRequestNotificationPermission,
                                onRunQuickPhoneAction = onRunQuickPhoneAction,
                                onSavePluginSettings = onSavePluginSettings,
                                onTestInstagramConnection = onTestInstagramConnection,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                                onRequestShizukuPermission = onRequestShizukuPermission,
                                onAddCustomSkill = onAddCustomSkill,
                                onDeleteCustomSkill = onDeleteCustomSkill,
                                onToggleMcpServer = onToggleMcpServer,
                                onRegenerateMcpToken = onRegenerateMcpToken,
                                onCopyMcpClientConfig = onCopyMcpClientConfig,
                                onAddMcpServer = onAddMcpServer,
                                onSyncMcpServer = onSyncMcpServer,
                                onToggleRemoteMcpServer = onToggleRemoteMcpServer,
                                onDeleteMcpServer = onDeleteMcpServer,
                                onToggleFastGroqFallback = onToggleFastGroqFallback,
                                onToggleWorkspacePlugin = onToggleWorkspacePlugin,
                                onSaveGitHubSettings = onSaveGitHubSettings,
                                onTestGitHubConnection = onTestGitHubConnection,
                                onAddTask = onAddTask,
                                onToggleTaskDone = onToggleTaskDone,
                                onDeleteTask = onDeleteTask,
                                onAddHabit = onAddHabit,
                                onStepHabit = onStepHabit,
                                onDeleteHabit = onDeleteHabit,
                                onAddExpense = onAddExpense,
                                onDeleteExpense = onDeleteExpense,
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
                        }
                    }
                }
            }
        }
    }

    correctionTarget?.let { targetMsg ->
        CorrectionDialog(
            initialReply = targetMsg.correctedReply ?: targetMsg.content,
            onDismiss = { correctionTarget = null },
            onSave = { corrected ->
                onRateMessage(targetMsg.id, -1, corrected)
                correctionTarget = null
            },
        )
    }

    renameTarget?.let { targetSession ->
        RenameChatDialog(
            currentTitle = targetSession.title,
            onDismiss = { renameTarget = null },
            onSave = { newTitle ->
                onRenameSession(targetSession.id, newTitle)
                renameTarget = null
            },
        )
    }

    state.activeAppPreview?.let { previewSpec ->
        InAppWebAppPreviewDialog(
            spec = previewSpec,
            onClose = onCloseAppPreview,
            onAskSquadEdit = { prompt ->
                draftPrompt = prompt
                selectedTab = 0
            },
        )
    }
}

@Composable
private fun GlassTopHeader(
    state: ReetUiState,
    onOpenDrawer: () -> Unit,
    onToggleHandsFree: () -> Unit,
    onNewChat: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WaterDropButton(
            onClick = onOpenDrawer,
            contentPadding = PaddingValues(10.dp),
        ) {
            Icon(Icons.Rounded.Menu, contentDescription = "Menu", modifier = Modifier.size(20.dp))
        }

        Spacer(Modifier.width(12.dp))

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusDotPulse = rememberInfiniteTransition(label = "header-dot-pulse")
            val pulseScale by statusDotPulse.animateFloat(
                initialValue = 1f,
                targetValue = if (state.isGenerating || (state.wakeWordEnabled && state.wakeWordServiceRunning)) 1.55f else 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot-scale",
            )
            Text(
                text = "Reet AI",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.width(7.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                    }
                    .clip(CircleShape)
                    .background(
                        when {
                            state.isTemporaryChat -> MaterialTheme.colorScheme.secondary
                            state.isGenerating -> Color(0xFF38BDF8)
                            state.wakeWordEnabled && state.wakeWordServiceRunning -> Color(0xFF10B981)
                            state.isAiReady -> MaterialTheme.colorScheme.primary
                            else -> Color(0xFFF59E0B)
                        }
                    )
            )
            if (state.isTemporaryChat) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Private",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold,
                )
            } else if (state.activeSquadChip != SquadChipMode.AUTO) {
                val headerVisual = squadChipVisual(state.activeSquadChip, MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(headerVisual.color.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = headerVisual.icon,
                        contentDescription = null,
                        tint = headerVisual.color,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = state.activeSquadChip.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = headerVisual.color,
                    )
                }
            }
        }

        WaterDropButton(
            onClick = onToggleHandsFree,
            accent = state.handsFreeVoice,
            contentPadding = PaddingValues(10.dp),
        ) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = "Voice mode",
                tint = if (state.handsFreeVoice) Color.White else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp),
            )
        }

        Spacer(Modifier.width(8.dp))

        WaterDropButton(
            onClick = onNewChat,
            contentPadding = PaddingValues(10.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "New chat", modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ChatHistoryDrawer(
    sessions: List<ChatSession>,
    currentSessionId: Long,
    isTemporaryChat: Boolean,
    onNewChat: () -> Unit,
    onStartTemporaryChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onRequestRename: (ChatSession) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onShareCurrentChat: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(sessions, query) {
        if (query.isBlank()) sessions else sessions.filter {
            it.title.contains(query, ignoreCase = true)
        }
    }

    ModalDrawerSheet(
        drawerContainerColor = glass.drawerContainer,
        drawerContentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.width(305.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Chats",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WaterDropButton(
                    onClick = onNewChat,
                    accent = !isTemporaryChat,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Add,
                            null,
                            tint = if (!isTemporaryChat) Color.White else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "New Chat",
                            color = if (!isTemporaryChat) Color.White else MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                WaterDropButton(
                    onClick = onStartTemporaryChat,
                    accent = isTemporaryChat,
                    contentPadding = PaddingValues(11.dp),
                ) {
                    Icon(
                        Icons.Rounded.VisibilityOff,
                        contentDescription = "Private chat",
                        tint = if (isTemporaryChat) Color.White else MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(18.dp),
                    )
                }
                WaterDropButton(
                    onClick = onShareCurrentChat,
                    contentPadding = PaddingValues(11.dp),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Export chat", modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            LiquidGlassSurface(
                shape = CircleShape,
                elevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onBackground,
                        ),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    "Search...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            inner()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        HorizontalDivider(color = glass.glassBorderStart.copy(alpha = 0.5f))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered, key = { it.id }) { session ->
                val isCurrent = !isTemporaryChat && session.id == currentSessionId
                LiquidGlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    tint = if (isCurrent) glass.userBubbleTint else null,
                    alphaTop = if (isCurrent) 0.90f else 0.72f,
                    alphaBottom = if (isCurrent) 0.70f else 0.50f,
                    elevation = if (isCurrent) 4.dp else 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSession(session.id) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (session.isPinned) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = session.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        )
                        IconButton(
                            onClick = { onTogglePin(session.id, session.isPinned) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = "Pin",
                                tint = if (session.isPinned) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        IconButton(
                            onClick = { onRequestRename(session) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Rename", modifier = Modifier.size(14.dp))
                        }
                        IconButton(
                            onClick = { onDeleteSession(session.id) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatView(
    state: ReetUiState,
    input: String,
    onInputChange: (String) -> Unit,
    onOpenSetupInSettings: () -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRegenerateLast: () -> Unit,
    onResolvePendingAction: (Boolean) -> Unit,
    onToggleSpeak: (ChatMessage) -> Unit,
    onStartVoiceInput: () -> Unit,
    onTakeCameraPhoto: () -> Unit,
    onPickGalleryImage: () -> Unit,
    onClearImage: () -> Unit,
    onAttachDocument: () -> Unit,
    onClearAttachment: () -> Unit,
    onPasteClipboard: () -> Unit,
    onRateMessage: (Long, Int, String?) -> Unit,
    onRequestCorrection: (ChatMessage) -> Unit,
    onSaveGeneratedImage: (String, String) -> Unit,
    onShareGeneratedImage: (String, String) -> Unit,
    onSelectSquadChip: (SquadChipMode) -> Unit,
    onOpenAppPreview: (AppPreviewSpec) -> Unit,
    onOpenTerminalTab: () -> Unit,
) {
    val listState = rememberLazyListState()
    val glass = LocalGlassPalette.current
    var attachTrayOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    LaunchedEffect(state.messages.lastOrNull()?.content?.length) {
        if (state.messages.isNotEmpty() && state.isGenerating) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        if (state.messages.isEmpty()) {
            val heroTransition = rememberInfiniteTransition(label = "welcome-hero")
            val floatY by heroTransition.animateFloat(
                initialValue = -5f,
                targetValue = 5f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "hero-float",
            )
            val auraScale by heroTransition.animateFloat(
                initialValue = 0.96f,
                targetValue = 1.07f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "hero-aura",
            )
            val heroVisual = squadChipVisual(state.activeSquadChip, MaterialTheme.colorScheme.secondary)
            val heroTint = if (state.activeSquadChip != SquadChipMode.AUTO) heroVisual.color else MaterialTheme.colorScheme.primary
            val heroIcon = when {
                state.isTemporaryChat -> Icons.Rounded.VisibilityOff
                state.activeSquadChip != SquadChipMode.AUTO -> heroVisual.icon
                else -> Icons.Rounded.AutoAwesome
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.graphicsLayer {
                            translationY = floatY
                        },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(86.dp)
                                .graphicsLayer {
                                    scaleX = auraScale
                                    scaleY = auraScale
                                }
                                .clip(CircleShape)
                                .background(heroTint.copy(alpha = 0.14f)),
                        )
                        LiquidGlassSurface(
                            shape = CircleShape,
                            tint = if (state.isTemporaryChat) glass.attachmentTint else glass.bannerTint,
                            borderTint = heroTint.copy(alpha = 0.6f),
                            elevation = 14.dp,
                            modifier = Modifier.size(68.dp),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = heroIcon,
                                    contentDescription = null,
                                    tint = heroTint,
                                    modifier = Modifier.size(31.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = if (state.isTemporaryChat) "Private Chat" else "What can I help with?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val heroAgents = buildList {
                            add(Triple(SquadChipMode.REET, true, SquadChipMode.REET.label))
                            add(Triple(SquadChipMode.FRIDAY, true, SquadChipMode.FRIDAY.label))
                            add(Triple(SquadChipMode.JARVIS, true, SquadChipMode.JARVIS.label))
                            state.activeCustomProvider?.let { custom ->
                                add(Triple(SquadChipMode.CUSTOM, true, custom.name.take(12)))
                            }
                        }
                        for ((chip, ready, chipTitle) in heroAgents) {
                            val vis = squadChipVisual(chip, MaterialTheme.colorScheme.secondary)
                            WaterDropButton(
                                onClick = {
                                    if (ready) onSelectSquadChip(chip) else onOpenSetupInSettings()
                                },
                                accent = state.activeSquadChip == chip,
                                accentColor = vis.color,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = vis.icon,
                                        contentDescription = null,
                                        tint = if (state.activeSquadChip == chip) Color.White else vis.color,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = chipTitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (state.activeSquadChip == chip) {
                                                    Color.White
                                                } else if (ready) {
                                                    Color(0xFF10B981)
                                                } else {
                                                    vis.color.copy(alpha = 0.28f)
                                                }
                                            ),
                                    )
                                }
                            }
                        }
                    }
                    if (!state.isAiReady) {
                        WaterDropButton(
                            onClick = onOpenSetupInSettings,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = "Add API Key in Settings or Chat",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else if (!state.isTemporaryChat) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val starters = listOf(
                                "Explain simply" to "Explain this clearly in simple Hinglish/English: ",
                                "Write clean code" to "Write clean, bug-free code for ",
                                "Latest news" to "Aaj ki top India aur tech news batao.",
                            )
                            for ((label, prompt) in starters) {
                                WaterDropButton(
                                    onClick = { onInputChange(prompt) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (!state.isAiReady) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    WaterDropButton(
                        onClick = onOpenSetupInSettings,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "Add Gemini Key in Settings",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { Spacer(Modifier.height(4.dp)) }
                items(state.messages, key = { it.id }) { msg ->
                    val isLastAssistant = msg.id == state.messages.lastOrNull()?.id && msg.role == "assistant"
                    ChatBubble(
                        message = msg,
                        citations = state.citationsByMessage[msg.id].orEmpty(),
                        isSpeaking = state.speakingMessageId == msg.id,
                        showRegenerate = isLastAssistant && !state.isGenerating && state.pendingAction == null,
                        showResponseMeta = state.showResponseMeta,
                        allowRating = !state.isTemporaryChat,
                        onToggleSpeak = { onToggleSpeak(msg) },
                        onRegenerate = onRegenerateLast,
                        onEditUserMessage = { onInputChange(msg.content) },
                        onRate = { fb -> onRateMessage(msg.id, fb, null) },
                        onCorrect = { onRequestCorrection(msg) },
                        onSaveGeneratedImage = onSaveGeneratedImage,
                        onShareGeneratedImage = onShareGeneratedImage,
                        onOpenAppPreview = onOpenAppPreview,
                        onOpenTerminalTab = onOpenTerminalTab,
                    )
                }
                item { Spacer(Modifier.height(4.dp)) }
            }
        }

        state.pendingAction?.let { pending ->
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(22.dp),
                tint = glass.confirmTint,
                alphaTop = 0.94f,
                alphaBottom = 0.78f,
                elevation = 10.dp,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = glass.confirmTitle,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Confirm Action",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = glass.confirmTitle,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = pending.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.confirmBody,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WaterDropButton(
                            onClick = { onResolvePendingAction(true) },
                            accent = true,
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Allow", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                        WaterDropButton(
                            onClick = { onResolvePendingAction(false) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Cancel", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (state.attachedImage != null || state.attachedDoc != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.attachedImage?.let { img ->
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        tint = glass.userBubbleTint,
                        elevation = 4.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                bitmap = img.previewBitmap.asImageBitmap(),
                                contentDescription = "Attached photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${img.sizeKb} KB",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove photo",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onClearImage() },
                            )
                        }
                    }
                }

                state.attachedDoc?.let { doc ->
                    LiquidGlassSurface(
                        shape = CircleShape,
                        tint = glass.attachmentTint,
                        elevation = 4.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.AttachFile, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = doc.name,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove attachment",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onClearAttachment() },
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = attachTrayOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WaterDropButton(
                    onClick = {
                        attachTrayOpen = false
                        onTakeCameraPhoto()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PhotoCamera, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Camera", style = MaterialTheme.typography.labelSmall)
                    }
                }
                WaterDropButton(
                    onClick = {
                        attachTrayOpen = false
                        onPickGalleryImage()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Image, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Photo", style = MaterialTheme.typography.labelSmall)
                    }
                }
                WaterDropButton(
                    onClick = {
                        attachTrayOpen = false
                        onAttachDocument()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AttachFile, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("File", style = MaterialTheme.typography.labelSmall)
                    }
                }
                WaterDropButton(
                    onClick = {
                        attachTrayOpen = false
                        onPasteClipboard()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Clipboard", style = MaterialTheme.typography.labelSmall)
                    }
                }
                WaterDropButton(
                    onClick = {
                        attachTrayOpen = false
                        onInputChange("/imagine ")
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Brush, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Imagine", style = MaterialTheme.typography.labelSmall)
                    }
                }
                WaterDropButton(
                    onClick = {
                        attachTrayOpen = false
                        if (state.activeSquadChip != SquadChipMode.DISCUSS) {
                            onSelectSquadChip(SquadChipMode.DISCUSS)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Forum, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Discuss", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        val squadBarChips = buildList {
            add(SquadChipMode.REET)
            add(SquadChipMode.FRIDAY)
            add(SquadChipMode.JARVIS)
            if (state.isCustomProviderReady) {
                add(SquadChipMode.CUSTOM)
            }
            add(SquadChipMode.ALL)
            add(SquadChipMode.DISCUSS)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (chip in squadBarChips) {
                val active = state.activeSquadChip == chip
                val visual = squadChipVisual(chip, MaterialTheme.colorScheme.secondary)
                val chipLabel = if (chip == SquadChipMode.CUSTOM) {
                    state.activeCustomProvider?.name?.take(12) ?: chip.label
                } else {
                    chip.label
                }
                val ready = when (chip) {
                    SquadChipMode.REET,
                    SquadChipMode.FRIDAY,
                    SquadChipMode.JARVIS,
                    SquadChipMode.ALL,
                    SquadChipMode.DISCUSS,
                    SquadChipMode.AUTO -> true
                    SquadChipMode.CUSTOM -> state.isCustomProviderReady
                }
                WaterDropButton(
                    onClick = { onSelectSquadChip(chip) },
                    accent = active,
                    accentColor = visual.color,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = visual.icon,
                            contentDescription = null,
                            tint = if (active) Color.White else visual.color,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = chipLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                        )
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        active -> Color.White.copy(alpha = 0.9f)
                                        ready -> Color(0xFF10B981)
                                        else -> visual.color.copy(alpha = 0.25f)
                                    }
                                ),
                        )
                    }
                }
            }
        }

        val activeComposeVisual = squadChipVisual(state.activeSquadChip, MaterialTheme.colorScheme.secondary)
        val composeBorderTint by animateColorAsState(
            targetValue = if (state.activeSquadChip == SquadChipMode.AUTO) {
                Color.Transparent
            } else {
                activeComposeVisual.color
            },
            animationSpec = tween(250),
            label = "compose-border-tint",
        )

        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(28.dp),
            borderTint = if (state.activeSquadChip == SquadChipMode.AUTO) null else composeBorderTint,
            alphaTop = 0.90f,
            alphaBottom = 0.72f,
            elevation = 10.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WaterDropButton(
                    onClick = { attachTrayOpen = !attachTrayOpen },
                    accent = attachTrayOpen,
                    contentPadding = PaddingValues(9.dp),
                ) {
                    Icon(
                        imageVector = if (attachTrayOpen) Icons.Rounded.Close else Icons.Rounded.Add,
                        contentDescription = "Attach",
                        tint = if (attachTrayOpen) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = {
                            if (attachTrayOpen) attachTrayOpen = false
                            onInputChange(it)
                        },
                        maxLines = 4,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground,
                        ),
                        decorationBox = { inner ->
                            if (input.isEmpty()) {
                                val placeholderText = when (state.activeSquadChip) {
                                    SquadChipMode.AUTO -> "Ask Reet, Friday or Jarvis..."
                                    SquadChipMode.REET -> if (state.isGeminiReady) "Ask Reet (Gemini)..." else "Ask Reet (Free Open AI)..."
                                    SquadChipMode.FRIDAY -> if (state.isGroqReady) "Ask Friday (Groq)..." else "Ask Friday (Llama 3.2 Free)..."
                                    SquadChipMode.JARVIS -> if (state.isJarvisReady) "Ask Jarvis (OpenRouter Free)..." else "Ask Jarvis (DeepSeek V4 Free)..."
                                    SquadChipMode.CUSTOM -> "Ask ${state.activeCustomProvider?.name ?: "Custom Link"}..."
                                    SquadChipMode.ALL -> "All jawab do..."
                                    SquadChipMode.DISCUSS -> "Apas main discuss karke jawab do..."
                                }
                                AnimatedContent(
                                    targetState = placeholderText,
                                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                                    label = "placeholder-anim",
                                ) { targetHint ->
                                    Text(
                                        text = targetHint,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            inner()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                IconButton(
                    onClick = onStartVoiceInput,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = "Voice",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }

                Spacer(Modifier.width(4.dp))

                AnimatedContent(
                    targetState = state.isGenerating,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "send-stop-anim",
                ) { generating ->
                    if (generating) {
                        WaterDropButton(
                            onClick = onStopGenerating,
                            accent = true,
                            accentColor = Color(0xFFEF4444),
                            contentPadding = PaddingValues(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Stop,
                                contentDescription = "Stop",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        val canSend = (input.isNotBlank() || state.attachedDoc != null || state.attachedImage != null) &&
                            state.pendingAction == null
                        WaterDropButton(
                            onClick = {
                                attachTrayOpen = false
                                onSendMessage(input.trim())
                            },
                            enabled = canSend,
                            accent = canSend,
                            accentColor = if (state.activeSquadChip != SquadChipMode.AUTO) activeComposeVisual.color else null,
                            contentPadding = PaddingValues(10.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send",
                                tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

internal data class SquadVisualStyle(
    val icon: ImageVector,
    val color: Color,
)

internal fun squadChipVisual(chip: SquadChipMode, secondary: Color): SquadVisualStyle = when (chip) {
    SquadChipMode.REET -> SquadVisualStyle(Icons.Rounded.AutoAwesome, Color(0xFF3B82F6))
    SquadChipMode.FRIDAY -> SquadVisualStyle(Icons.Rounded.Bolt, Color(0xFFF97316))
    SquadChipMode.JARVIS -> SquadVisualStyle(Icons.Rounded.SmartToy, Color(0xFF10B981))
    SquadChipMode.CUSTOM -> SquadVisualStyle(Icons.Rounded.Link, Color(0xFF06B6D4))
    SquadChipMode.ALL -> SquadVisualStyle(Icons.Rounded.Groups, Color(0xFF8B5CF6))
    SquadChipMode.DISCUSS, SquadChipMode.AUTO -> SquadVisualStyle(Icons.Rounded.Forum, secondary)
}

private fun councilSpeakerVisual(accentKey: String, primary: Color, secondary: Color): SquadVisualStyle = when (accentKey) {
    "reet", "gemini", "gemini_pro" -> SquadVisualStyle(Icons.Rounded.AutoAwesome, Color(0xFF3B82F6))
    "friday", "groq_70b", "groq_8b" -> SquadVisualStyle(Icons.Rounded.Bolt, Color(0xFFF97316))
    "jarvis", "openrouter" -> SquadVisualStyle(Icons.Rounded.SmartToy, Color(0xFF10B981))
    "custom" -> SquadVisualStyle(Icons.Rounded.Link, Color(0xFF06B6D4))
    "consensus" -> SquadVisualStyle(Icons.Rounded.Verified, secondary)
    else -> SquadVisualStyle(Icons.Rounded.Forum, primary)
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    citations: List<WebCitation>,
    isSpeaking: Boolean,
    showRegenerate: Boolean,
    showResponseMeta: Boolean,
    allowRating: Boolean,
    onToggleSpeak: () -> Unit,
    onRegenerate: () -> Unit,
    onEditUserMessage: () -> Unit,
    onRate: (Int) -> Unit,
    onCorrect: () -> Unit,
    onSaveGeneratedImage: (String, String) -> Unit,
    onShareGeneratedImage: (String, String) -> Unit,
    onOpenAppPreview: (AppPreviewSpec) -> Unit,
    onOpenTerminalTab: () -> Unit,
) {
    val isUser = message.role == "user"
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val glass = LocalGlassPalette.current
    val parsedCouncil = remember(message.content, isUser) {
        if (isUser) null else CouncilMessageParser.parse(message.content)
    }
    val resolvedSpeaker = remember(parsedCouncil, message.responseMeta, message.content, isUser) {
        if (isUser) {
            null
        } else if (parsedCouncil?.speaker != null) {
            Triple(parsedCouncil.speaker, parsedCouncil.stage, parsedCouncil.accentKey)
        } else {
            val meta = message.responseMeta.orEmpty().lowercase()
            val body = message.content.trim().lowercase()
            when {
                "friday" in meta || "groq" in meta || body.startsWith("ye message friday") ->
                    Triple("Friday", "Groq AI", "friday")
                "jarvis" in meta || "openrouter" in meta ->
                    Triple("Jarvis", "OpenRouter Free", "jarvis")
                "custom" in meta ->
                    Triple("Custom AI", "Custom Link", "custom")
                "free ai" in meta || "free image" in meta ->
                    Triple("Reet", "Free AI", "reet")
                body.startsWith("gemini error:") || "gemini" in meta ->
                    Triple("Reet", "Gemini AI", "reet")
                else -> Triple("Reet", "Assistant", "reet")
            }
        }
    }
    val cleanAssistantText = parsedCouncil?.cleanBody ?: message.content
    val parsedImage = remember(cleanAssistantText, isUser) {
        if (isUser) null else ImageMessageParser.parse(cleanAssistantText)
    }
    val textAfterImage = parsedImage?.textWithoutTags ?: cleanAssistantText
    val parsedApp = remember(textAfterImage, isUser) {
        if (isUser) null else AppPreviewTagParser.parse(textAfterImage)
    }
    val decodedGeneratedBitmap = remember(parsedImage?.imagePath) {
        parsedImage?.imagePath?.let { path ->
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }
    }
    var bubbleVisible by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(message.id) { bubbleVisible = true }
    val enterAlpha by animateFloatAsState(
        targetValue = if (bubbleVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "bubble-alpha",
    )
    val enterScale by animateFloatAsState(
        targetValue = if (bubbleVisible) 1f else 0.96f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "bubble-scale",
    )
    val enterOffsetY by animateFloatAsState(
        targetValue = if (bubbleVisible) 0f else 18f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "bubble-offset",
    )
    val speakerVisual = resolvedSpeaker?.let { (_, _, accentKey) ->
        councilSpeakerVisual(
            accentKey = accentKey,
            primary = MaterialTheme.colorScheme.primary,
            secondary = MaterialTheme.colorScheme.secondary,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = enterAlpha
                scaleX = enterScale
                scaleY = enterScale
                translationY = enterOffsetY
            },
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 20.dp,
            ),
            tint = if (isUser) glass.userBubbleTint else glass.assistantBubbleTint,
            borderTint = speakerVisual?.color,
            alphaTop = if (isUser) 0.95f else 0.94f,
            alphaBottom = if (isUser) 0.88f else 0.86f,
            elevation = if (glass.isDark) 4.dp else 6.dp,
            modifier = Modifier
                .widthIn(max = 325.dp)
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (isUser) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.userBubbleText,
                    )
                } else {
                    if (resolvedSpeaker != null && speakerVisual != null) {
                        val (speakerName, speakerStage, _) = resolvedSpeaker
                        val accent = speakerVisual.color
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.14f))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = speakerVisual.icon,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = speakerName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                            )
                            if (speakerStage.isNotBlank()) {
                                Text(
                                    text = "• $speakerStage",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                    }
                    if (decodedGeneratedBitmap != null && parsedImage?.imagePath != null) {
                        Image(
                            bitmap = decodedGeneratedBitmap.asImageBitmap(),
                            contentDescription = parsedImage.caption.ifBlank { "Generated image" },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WaterDropButton(
                                onClick = {
                                    onSaveGeneratedImage(parsedImage.imagePath, parsedImage.caption)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            WaterDropButton(
                                onClick = {
                                    onShareGeneratedImage(parsedImage.imagePath, parsedImage.caption)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Share", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (parsedImage.textWithoutTags.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    val displayMarkdown = parsedApp?.textWithoutTags ?: textAfterImage
                    val isWaitingText = displayMarkdown.isBlank() ||
                        displayMarkdown == "Thinking..." ||
                        displayMarkdown.startsWith("Reviewing ") ||
                        displayMarkdown.startsWith("Combining best points") ||
                        displayMarkdown.startsWith("Waiting ") ||
                        displayMarkdown.startsWith("Prompting ") ||
                        displayMarkdown.startsWith("Replying ")
                    if (isWaitingText && decodedGeneratedBitmap == null && parsedApp?.preview == null) {
                        AnimatedThinkingDots(
                            color = speakerVisual?.color ?: MaterialTheme.colorScheme.primary,
                            label = displayMarkdown.ifBlank { null },
                        )
                    } else if (displayMarkdown.isNotBlank() || (decodedGeneratedBitmap == null && parsedApp?.preview == null)) {
                        MarkdownMessageText(
                            markdown = displayMarkdown.ifBlank { "..." },
                            textColor = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    parsedApp?.preview?.let { appSpec ->
                        Spacer(Modifier.height(10.dp))
                        LiquidGlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            borderTint = Color(0xFF10A37F).copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = appSpec.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10A37F),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${appSpec.workspace}/${appSpec.entryFile}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                WaterDropButton(
                                    onClick = onOpenTerminalTab,
                                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp),
                                ) {
                                    Text("Files", style = MaterialTheme.typography.labelSmall)
                                }
                                WaterDropButton(
                                    onClick = { onOpenAppPreview(appSpec) },
                                    accent = true,
                                    accentColor = Color(0xFF10A37F),
                                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                        Text("Run App", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                if (citations.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (cite in citations) {
                            WaterDropButton(
                                onClick = { uriHandler.openUri(cite.url) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Public, null, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = cite.title.take(24),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }
                if (!message.correctedReply.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Ideal: ${message.correctedReply}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                if (showResponseMeta && !isUser && !message.responseMeta.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = message.responseMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (isUser) {
            IconButton(
                onClick = onEditUserMessage,
                modifier = Modifier.size(26.dp),
            ) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = "Reuse prompt",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        } else if (message.content.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(cleanAssistantText)) },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, "Copy", modifier = Modifier.size(15.dp))
                }
                IconButton(
                    onClick = onToggleSpeak,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        Icons.Rounded.VolumeUp,
                        "Speak",
                        tint = if (isSpeaking) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(15.dp),
                    )
                }
                if (showRegenerate) {
                    IconButton(
                        onClick = onRegenerate,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, "Regenerate", modifier = Modifier.size(15.dp))
                    }
                }
                if (allowRating) {
                    IconButton(
                        onClick = { onRate(1) },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            Icons.Rounded.ThumbUp,
                            "Good reply",
                            tint = if (message.feedback == 1) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    IconButton(
                        onClick = onCorrect,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            Icons.Rounded.ThumbDown,
                            "Fix reply",
                            tint = if (message.feedback == -1) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CorrectionDialog(
    initialReply: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val glass = LocalGlassPalette.current
    var edited by remember { mutableStateOf(initialReply) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.drawerContainer,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Teach Reet Better Answer") },
        text = {
            OutlinedTextField(
                value = edited,
                onValueChange = { edited = it },
                label = { Text("Ideal reply for training export") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(edited.trim()) },
                enabled = edited.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun RenameChatDialog(
    currentTitle: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val glass = LocalGlassPalette.current
    var title by remember { mutableStateOf(currentTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.drawerContainer,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Rename Chat") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(title.trim()) },
                enabled = title.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

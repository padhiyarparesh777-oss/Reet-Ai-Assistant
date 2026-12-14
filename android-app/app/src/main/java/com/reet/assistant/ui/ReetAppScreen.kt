package com.reet.assistant.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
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
import com.reet.assistant.plugins.AiPluginRecord
import com.reet.assistant.plugins.CompanionMessageBank
import com.reet.assistant.plugins.McpRemoteToolMapper
import com.reet.assistant.plugins.ReminderScheduler
import com.reet.assistant.plugins.ShizukuStatus
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.util.Locale

private val QUICK_PROMPT_SHORTCUTS = listOf(
    "Live News" to "Aaj ki top India aur technology news web search karke batao.",
    "Phone Status" to "Mere phone ki battery, RAM, aur free storage check karo.",
    "Flashlight ON" to "Mere phone ki flashlight ON kar do.",
    "Task / Reminder" to "20 minute baad paani peene ka reminder set karo.",
    "Log Expense" to "Aaj 120rs chai aur snacks expense me likh do.",
    "IG Stats" to "Mere Instagram profile stats aur latest 3 posts dikhao.",
    "What do you know?" to "Mere baare mein abhi tak aapko kya-kya yaad hai?",
)

private val EXPENSE_CATEGORIES = listOf("Food", "Travel", "Bills", "Shopping", "General")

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
    var settingsSubTab by remember { mutableIntStateOf(0) }
    var correctionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var renameTarget by remember { mutableStateOf<ChatSession?>(null) }
    var draftPrompt by remember { mutableStateOf("") }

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

                    when (selectedTab) {
                        0 -> ChatView(
                            state = state,
                            input = draftPrompt,
                            onInputChange = { draftPrompt = it },
                            onOpenSetupInSettings = {
                                settingsSubTab = 0
                                selectedTab = 1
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
                        )

                        1 -> SettingsHubView(
                            state = state,
                            subTab = settingsSubTab,
                            onSelectSubTab = { settingsSubTab = it },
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
                            state.isGeminiReady || state.isGroqReady || state.isJarvisReady || state.isCustomProviderReady -> MaterialTheme.colorScheme.primary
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
                        text = if (state.isTemporaryChat) "Private Chat" else "Reet AI Squad",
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
                            add(Triple(SquadChipMode.REET, state.isGeminiReady, SquadChipMode.REET.label))
                            add(Triple(SquadChipMode.FRIDAY, state.isGroqReady, SquadChipMode.FRIDAY.label))
                            add(Triple(SquadChipMode.JARVIS, state.isJarvisReady, SquadChipMode.JARVIS.label))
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
                    SquadChipMode.REET -> state.isGeminiReady
                    SquadChipMode.FRIDAY -> state.isGroqReady
                    SquadChipMode.JARVIS -> state.isJarvisReady
                    SquadChipMode.CUSTOM -> state.isCustomProviderReady
                    SquadChipMode.ALL -> state.isGeminiReady || state.isGroqReady || state.isJarvisReady || state.isCustomProviderReady
                    SquadChipMode.DISCUSS -> listOf(
                        state.isGeminiReady,
                        state.isGroqReady,
                        state.isJarvisReady,
                        state.customProviders.any { it.includeInSquad },
                    ).count { it } >= 2
                    SquadChipMode.AUTO -> true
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
                                    SquadChipMode.REET -> "Ask Reet (Gemini)..."
                                    SquadChipMode.FRIDAY -> "Ask Friday (Groq)..."
                                    SquadChipMode.JARVIS -> "Ask Jarvis (OpenRouter Free)..."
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

private data class SquadVisualStyle(
    val icon: ImageVector,
    val color: Color,
)

private fun squadChipVisual(chip: SquadChipMode, secondary: Color): SquadVisualStyle = when (chip) {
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
            alphaTop = if (isUser) 0.90f else 0.88f,
            alphaBottom = if (isUser) 0.72f else 0.66f,
            elevation = 6.dp,
            modifier = Modifier.widthIn(max = 325.dp),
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
                    val displayMarkdown = parsedImage?.textWithoutTags ?: cleanAssistantText
                    val isWaitingText = displayMarkdown.isBlank() ||
                        displayMarkdown == "Thinking..." ||
                        displayMarkdown.startsWith("Reviewing ") ||
                        displayMarkdown.startsWith("Combining best points")
                    if (isWaitingText && decodedGeneratedBitmap == null) {
                        AnimatedThinkingDots(
                            color = speakerVisual?.color ?: MaterialTheme.colorScheme.primary,
                            label = displayMarkdown.ifBlank { null },
                        )
                    } else if (displayMarkdown.isNotBlank() || decodedGeneratedBitmap == null) {
                        MarkdownMessageText(
                            markdown = displayMarkdown.ifBlank { "..." },
                            textColor = MaterialTheme.colorScheme.onBackground,
                        )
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
private fun SettingsHubView(
    state: ReetUiState,
    subTab: Int,
    onSelectSubTab: (Int) -> Unit,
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
    val pendingTasksCount = state.tasks.count { !it.isDone }
    val subTabs = listOf(
        WaterTabItem("general", "General", Icons.Rounded.Tune),
        WaterTabItem(
            "daily",
            "Daily",
            Icons.Rounded.Checklist,
            badge = if (pendingTasksCount > 0) "$pendingTasksCount" else null,
        ),
        WaterTabItem("plugins", "Plugins", Icons.Rounded.Extension),
        WaterTabItem(
            "memory",
            "Memory",
            Icons.Rounded.Psychology,
            badge = if (state.memories.isNotEmpty()) "${state.memories.size}" else null,
        ),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        WaterDropBottomBar(
            items = subTabs,
            selectedIndex = subTab,
            onSelect = onSelectSubTab,
            compact = true,
        )
        Spacer(Modifier.height(6.dp))

        when (subTab) {
            0 -> GeneralSettingsSection(
                state = state,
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
                onSaveCompanionSettings = onSaveCompanionSettings,
                onTestCompanionCheckIn = onTestCompanionCheckIn,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onSelectThemeMode = onSelectThemeMode,
                onToggleWakeWord = onToggleWakeWord,
                onSaveWakeWordConfig = onSaveWakeWordConfig,
                onSaveSettings = onSaveSettings,
                onUseShortcutPrompt = onUseShortcutPrompt,
                onUsePhotoCaptionShortcut = onUsePhotoCaptionShortcut,
                onStartTemporaryChatShortcut = onStartTemporaryChatShortcut,
            )

            1 -> DailyOrganizerSection(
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

            2 -> PluginsSection(
                state = state,
                onRequestContactsPermission = onRequestContactsPermission,
                onRunQuickPhoneAction = onRunQuickPhoneAction,
                onSavePluginSettings = onSavePluginSettings,
                onTestInstagramConnection = onTestInstagramConnection,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onRequestShizukuPermission = onRequestShizukuPermission,
                onAddAiPlugin = onAddAiPlugin,
                onToggleAiPluginEnabled = onToggleAiPluginEnabled,
                onToggleAiPluginAgent = onToggleAiPluginAgent,
                onDeleteAiPlugin = onDeleteAiPlugin,
                onRestorePreInstalledPlugins = onRestorePreInstalledPlugins,
                onAddCustomSkill = onAddCustomSkill,
                onDeleteCustomSkill = onDeleteCustomSkill,
                onToggleMcpServer = onToggleMcpServer,
                onRegenerateMcpToken = onRegenerateMcpToken,
                onCopyMcpClientConfig = onCopyMcpClientConfig,
                onAddMcpServer = onAddMcpServer,
                onSyncMcpServer = onSyncMcpServer,
                onToggleRemoteMcpServer = onToggleRemoteMcpServer,
                onDeleteMcpServer = onDeleteMcpServer,
            )

            3 -> MemorySection(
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
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneralSettingsSection(
    state: ReetUiState,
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
    onSaveCompanionSettings: (String, Boolean, String, String, String, String) -> Unit,
    onTestCompanionCheckIn: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSaveWakeWordConfig: (String, Boolean, Boolean) -> Unit,
    onSaveSettings: (String, String, String, Boolean, Float, Boolean, AppThemeMode, Boolean) -> Unit,
    onUseShortcutPrompt: (String) -> Unit,
    onUsePhotoCaptionShortcut: () -> Unit,
    onStartTemporaryChatShortcut: () -> Unit,
) {
    var systemPrompt by remember(state.systemPrompt) { mutableStateOf(state.systemPrompt) }
    var apiKey by remember(state.geminiApiKey) { mutableStateOf(state.geminiApiKey) }
    var modelName by remember(state.geminiModel) { mutableStateOf(state.geminiModel) }
    var groqKey by remember(state.groqApiKey) { mutableStateOf(state.groqApiKey) }
    var openRouterKey by remember(state.openRouterApiKey) { mutableStateOf(state.openRouterApiKey) }
    var customName by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    var customModel by remember { mutableStateOf("") }
    var customKey by remember { mutableStateOf("") }
    var customSquad by remember { mutableStateOf(true) }
    var nickname by remember(state.companionNickname) { mutableStateOf(state.companionNickname) }
    var checkInEnabled by remember(state.companionCheckInEnabled) { mutableStateOf(state.companionCheckInEnabled) }
    var slot1 by remember(state.checkInSlot1) { mutableStateOf(state.checkInSlot1) }
    var slot2 by remember(state.checkInSlot2) { mutableStateOf(state.checkInSlot2) }
    var slot3 by remember(state.checkInSlot3) { mutableStateOf(state.checkInSlot3) }
    var slot4 by remember(state.checkInSlot4) { mutableStateOf(state.checkInSlot4) }
    var handsFree by remember(state.handsFreeVoice) { mutableStateOf(state.handsFreeVoice) }
    var voiceRate by remember(state.voiceRate) { mutableFloatStateOf(state.voiceRate) }
    var biometricLock by remember(state.biometricLockEnabled) { mutableStateOf(state.biometricLockEnabled) }
    var selectedTheme by remember(state.themeMode) { mutableStateOf(state.themeMode) }
    var showMeta by remember(state.showResponseMeta) { mutableStateOf(state.showResponseMeta) }
    var wakePhrases by remember(state.wakeWordPhrases) { mutableStateOf(state.wakeWordPhrases) }
    var wakeCue by remember(state.wakeWordCueEnabled) { mutableStateOf(state.wakeWordCueEnabled) }
    var wakeSmart by remember(state.wakeWordSmartMatch) { mutableStateOf(state.wakeWordSmartMatch) }
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Liquid Glass Theme",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (mode in AppThemeMode.entries) {
                val active = selectedTheme == mode
                WaterDropButton(
                    onClick = {
                        selectedTheme = mode
                        onSelectThemeMode(mode)
                    },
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

        Text(
            text = "AI Mode",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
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
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Active: ${state.activeProviderLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Reet = Gemini AI • Friday = Groq Fast AI • Jarvis = OpenRouter Free AI (Owner: ${state.companionNickname}). Jiska naam chat mein loge wahi bolega, 'All jawab do' par teeno jawab denge, aur 'Apas main discuss' par team baat karke final solution degi. Keys seedha Chat box mein bhi paste kar sakte hain.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = Color(0xFFF97316),
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Friday • Groq Fast AI Setup (Free Key)", fontWeight = FontWeight.SemiBold)
                }
                Text(
                    text = "Free key console.groq.com se banayein — Friday instant 0.5s replies degi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WaterDropButton(
                        onClick = { uriHandler.openUri(AppPreferences.GROQ_API_KEY_URL) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Get Free Groq Key", fontWeight = FontWeight.SemiBold)
                    }
                    if (state.groqApiKey.isNotBlank()) {
                        WaterDropButton(
                            onClick = onSyncGroqModels,
                        ) {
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
                    ) {
                        Text("Activate Friday (Groq)", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SmartToy,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Jarvis • OpenRouter Free Setup", fontWeight = FontWeight.SemiBold)
                }
                Text(
                    text = "OpenRouter par bina card ke free API key (sk-or-v1-...) banayein — Jarvis ke liye :free models chalenge.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                WaterDropButton(
                    onClick = { uriHandler.openUri(AppPreferences.OPENROUTER_API_KEY_URL) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Get Free OpenRouter Key", fontWeight = FontWeight.SemiBold)
                }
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
                    ) {
                        Text("Activate Jarvis (OpenRouter)", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = Color(0xFF06B6D4),
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Custom AI Providers (Any Free Link)", fontWeight = FontWeight.SemiBold)
                }
                Text(
                    text = "Kisi bhi free link (OpenAI-compatible URL, Ollama, LM Studio, Nvidia NIM, Pollinations, OpenCode Zen, Cloudflare proxy) ko connect karke free AI chalayein — API key optional hai.",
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
                        ) {
                            Text(
                                text = tpl.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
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
                    label = { Text("Endpoint Link / URL (https://... or http://127.0.0.1:11434/v1)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = customModel,
                    onValueChange = { customModel = it },
                    label = { Text("Model ID (Optional — blank chhodne par auto detect)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = customKey,
                    onValueChange = { customKey = it },
                    label = { Text("API Key (Optional — free link ke liye blank rakhein)") },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Include in 'All' & 'Discuss' team",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = customSquad, onCheckedChange = { customSquad = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WaterDropButton(
                        onClick = { onTestCustomProvider(customUrl, customKey, customModel) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Test & Fetch", fontWeight = FontWeight.SemiBold)
                    }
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
                                ) {
                                    Text("Use", style = MaterialTheme.typography.labelSmall)
                                }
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

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Check-in Notifications", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Roz 3-4 baar Reet baby / baabu / shona bolkar haal-chaal poochegi. Girlfriend chat style ke liye niche 'Girlfriend Care' preset select karein.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = checkInEnabled, onCheckedChange = { checkInEnabled = it })
                }
                if (!state.notificationsPermissionGranted) {
                    WaterDropButton(
                        onClick = onRequestNotificationPermission,
                        accent = true,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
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
                        label = { Text("Time 4 (Optional, e.g. 18:30)") },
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
                    ) {
                        Text("Save Check-ins", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    WaterDropButton(
                        onClick = onTestCompanionCheckIn,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Test Now", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Text(
            text = "Gemini Model",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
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
                        modelName = gModelId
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF3B82F6),
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Reet • Gemini AI Setup", fontWeight = FontWeight.SemiBold)
                }
                Text(
                    text = "1 tap mein Google AI Studio se free key banayein aur niche paste karein — Streaming Chat, Vision, Web Search, Tasks, Phone Control & IG plugins chal jayenge.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WaterDropButton(
                        onClick = { uriHandler.openUri(AppPreferences.GEMINI_API_KEY_URL) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Get Free Gemini Key", fontWeight = FontWeight.SemiBold)
                    }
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
                    onValueChange = { apiKey = it },
                    label = { Text("Gemini API Key") },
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
                    ) {
                        Text("Activate Key Now", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("Custom Gemini Model ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hands-Free Voice Conversation", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Auto-speaks replies & restarts Mic after speaking.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = handsFree, onCheckedChange = { handsFree = it })
                }
                Text(
                    text = "Voice Speed: %.2fx".format(voiceRate),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = voiceRate,
                    onValueChange = { voiceRate = it },
                    valueRange = 0.75f..1.5f,
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show Model Info in Chat", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Display model tag, latency & mode under replies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = showMeta, onCheckedChange = { showMeta = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fingerprint / PIN App Lock", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Protects your chats & personal memories on startup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = biometricLock, onCheckedChange = { biometricLock = it })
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
                            color = if (state.wakeWordServiceRunning) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Switch(
                        checked = state.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                    )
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
                        Text(
                            text = "Speaks a quick cue before listening when you say only 'Hello Reet'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = wakeCue, onCheckedChange = { wakeCue = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart Accent Match", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Matches close speech variants like 'Hello Read' or 'Hey Rit'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = wakeSmart, onCheckedChange = { wakeSmart = it })
                }
                WaterDropButton(
                    onClick = { onSaveWakeWordConfig(wakePhrases, wakeCue, wakeSmart) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save Wake Word Options", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Text(
            text = "Personality Modes",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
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
                        systemPrompt = resolvedPresetPrompt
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
            Column(modifier = Modifier.padding(14.dp)) {
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    label = { Text("Reet System Prompt") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        }

        WaterDropButton(
            onClick = {
                onSaveSettings(
                    systemPrompt,
                    apiKey,
                    modelName,
                    handsFree,
                    voiceRate,
                    biometricLock,
                    selectedTheme,
                    showMeta,
                )
            },
            accent = true,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save Settings", color = Color.White, fontWeight = FontWeight.Bold)
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Prompt Shortcuts", fontWeight = FontWeight.SemiBold)
                Text(
                    text = "Tap any shortcut to jump back to Chat ready to go.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WaterDropButton(
                        onClick = onStartTemporaryChatShortcut,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.VisibilityOff, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Private Chat",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    WaterDropButton(
                        onClick = onUsePhotoCaptionShortcut,
                        accent = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Photo -> IG Caption",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    for ((label, template) in QUICK_PROMPT_SHORTCUTS) {
                        WaterDropButton(
                            onClick = { onUseShortcutPrompt(template) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("About Reet AI", fontWeight = FontWeight.SemiBold)
                Text(
                    text = "Streaming Replies, Share-to-Reet from any app, Photo Vision, PDF Reader, Live Web Search, Reminders & Expense Tracker, Phone Control, Instagram Graph API, Voice Chat, Private Mode & Memory Export.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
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
    var reminderChoice by remember { mutableIntStateOf(0) } // 0=none, 1=15m, 2=1h, 3=Tomorrow 9AM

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
            WaterDropButton(
                onClick = onRequestNotificationPermission,
                accent = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Notifications, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Allow Reminder Notifications", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Tasks & Reminders Card
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Tasks & Reminders (${state.tasks.count { !it.isDone }} pending)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedTextField(
                    value = taskTitle,
                    onValueChange = { taskTitle = it },
                    label = { Text("Add task or reminder...") },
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
                    val chips = listOf(0 to "No alarm", 1 to "In 15m", 2 to "In 1h", 3 to "Tomorrow 9AM")
                    for ((idx, label) in chips) {
                        val active = reminderChoice == idx
                        WaterDropButton(
                            onClick = { reminderChoice = idx },
                            accent = active,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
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
                    Text(
                        text = "Add Task",
                        color = if (taskTitle.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (state.tasks.isEmpty()) {
                    Text(
                        text = "No tasks yet. You can also ask Reet in Chat to set reminders!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    for (task in state.tasks.take(25)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleTaskDone(task) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
                                task.dueAt?.let { due ->
                                    Text(
                                        text = ReminderScheduler.formatTimestamp(due),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onDeleteTask(task.id) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete task", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Daily Habits Tracker Card
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = Color(0xFFF97316),
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Daily Habits (${state.habits.count { it.isCompletedToday }}/${state.habits.size} done)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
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
                        WaterDropButton(
                            onClick = { habitTarget = target },
                            accent = active,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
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
                    Text(
                        text = "Add Habit",
                        color = if (habitTitle.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (state.habits.isEmpty()) {
                    Text(
                        text = "No habits yet — add daily goals & build your streak!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    for (habit in state.habits) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onStepHabit(habit.id) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (habit.isCompletedToday) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = "Progress habit",
                                tint = if (habit.isCompletedToday) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = habit.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "${habit.todayCount}/${habit.targetCount} today",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (habit.streak > 0) {
                                Text(
                                    text = "${habit.streak}d streak",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFF97316),
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            IconButton(
                                onClick = { onDeleteHabit(habit.id) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete habit", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Expense Tracker Card
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.AccountBalanceWallet,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Expense Tracker",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                        elevation = 2.dp,
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = String.format(Locale.getDefault(), "%.2f", state.expenseStats.todayTotal),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                        elevation = 2.dp,
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("This Month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = String.format(Locale.getDefault(), "%.2f", state.expenseStats.monthTotal),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                if (state.weeklySpendPoints.any { it.total > 0.0 }) {
                    val maxSpend = state.weeklySpendPoints.maxOfOrNull { it.total }?.coerceAtLeast(1.0) ?: 1.0
                    Text(
                        text = "Last 7 Days Chart",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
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
                                    Text(
                                        text = "${point.total.toInt()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.65f)
                                        .height((62f * ratio).dp)
                                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                        .background(
                                            if (point.total > 0.0) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                            }
                                        ),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = point.label.take(3),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (state.expenseStats.categoryTotals.isNotEmpty() && state.expenseStats.monthTotal > 0.0) {
                    Text(
                        text = "Category Breakdown",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    for ((cat, amt) in state.expenseStats.categoryTotals) {
                        val pct = ((amt / state.expenseStats.monthTotal) * 100.0).toInt().coerceIn(1, 100)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("$cat ($pct%)", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    text = String.format(Locale.getDefault(), "%.0f", amt),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (cat in EXPENSE_CATEGORIES) {
                        val active = expCategory == cat
                        WaterDropButton(
                            onClick = { expCategory = cat },
                            accent = active,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = cat,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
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
                    Text(
                        text = "Log Expense",
                        color = if (expAmount.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }

                for (exp in state.expenses.take(20)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = String.format(
                                    Locale.getDefault(),
                                    "%.2f • %s%s",
                                    exp.amount,
                                    exp.category,
                                    if (exp.note.isNotBlank()) " (${exp.note})" else "",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = ReminderScheduler.formatTimestamp(exp.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onDeleteExpense(exp.id) },
                            modifier = Modifier.size(28.dp),
                        ) {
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
private fun PluginsSection(
    state: ReetUiState,
    onRequestContactsPermission: () -> Unit,
    onRunQuickPhoneAction: (String) -> Unit,
    onSavePluginSettings: (Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, String, String, String) -> Unit,
    onTestInstagramConnection: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onAddAiPlugin: (String, String, String, String, Set<String>, String) -> Unit,
    onToggleAiPluginEnabled: (String, Boolean) -> Unit,
    onToggleAiPluginAgent: (String, String) -> Unit,
    onDeleteAiPlugin: (String) -> Unit,
    onRestorePreInstalledPlugins: () -> Unit,
    onAddCustomSkill: (String, String, String) -> Unit,
    onDeleteCustomSkill: (Long) -> Unit,
    onToggleMcpServer: (Boolean, String, Boolean) -> Unit,
    onRegenerateMcpToken: () -> Unit,
    onCopyMcpClientConfig: () -> String,
    onAddMcpServer: (String, String, String) -> Unit,
    onSyncMcpServer: (Long) -> Unit,
    onToggleRemoteMcpServer: (Long, Boolean) -> Unit,
    onDeleteMcpServer: (Long) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var enablePhone by remember(state.enablePhonePlugin) { mutableStateOf(state.enablePhonePlugin) }
    var enableIg by remember(state.enableInstagramPlugin) { mutableStateOf(state.enableInstagramPlugin) }
    var enableSearch by remember(state.enableWebSearch) { mutableStateOf(state.enableWebSearch) }
    var enableProductivity by remember(state.enableProductivityPlugin) { mutableStateOf(state.enableProductivityPlugin) }
    var enableScreenControl by remember(state.enableScreenControlPlugin) { mutableStateOf(state.enableScreenControlPlugin) }
    var enableUtilities by remember(state.enableUtilitiesPlugin) { mutableStateOf(state.enableUtilitiesPlugin) }
    var defaultCity by remember(state.defaultCity) { mutableStateOf(state.defaultCity) }
    var igAccountId by remember(state.instagramAccountId) { mutableStateOf(state.instagramAccountId) }
    var igToken by remember(state.instagramAccessToken) { mutableStateOf(state.instagramAccessToken) }
    var pluginFilterAgent by remember { mutableStateOf("ALL") }
    var newPluginName by remember { mutableStateOf("") }
    var newPluginDesc by remember { mutableStateOf("") }
    var newPluginTrigger by remember { mutableStateOf("") }
    var newPluginKind by remember { mutableStateOf("prompt") }
    var newPluginTarget by remember { mutableStateOf("") }
    var newPluginAgents by remember { mutableStateOf(AiPluginRecord.DEFAULT_ALL_AGENTS) }
    var skillTrigger by remember { mutableStateOf("") }
    var skillType by remember { mutableStateOf("open_app") }
    var skillTarget by remember { mutableStateOf("") }
    var mcpPortText by remember(state.mcpServerPort) { mutableStateOf(state.mcpServerPort.toString()) }
    var mcpAllowLan by remember(state.mcpAllowLan) { mutableStateOf(state.mcpAllowLan) }
    var remoteMcpName by remember { mutableStateOf("") }
    var remoteMcpUrl by remember { mutableStateOf("") }
    var remoteMcpToken by remember { mutableStateOf("") }
    val uriHandler = LocalUriHandler.current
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
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Pre-Installed & AI Model Plugins", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Har plugin ko model-wise ON/OFF aur assign karein (Reet, Friday, Jarvis, Custom Link).",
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

                val filteredPlugins = state.aiPlugins.filter { plugin ->
                    pluginFilterAgent == "ALL" ||
                        plugin.assignedAgents.isEmpty() ||
                        pluginFilterAgent in plugin.assignedAgents
                }
                for (plugin in filteredPlugins) {
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        alphaTop = 0.72f,
                        alphaBottom = 0.52f,
                        elevation = 3.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = plugin.name + if (plugin.preInstalled) " • Built-in" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val triggerLabel = plugin.triggerPrefix.ifBlank { "Always ON" }
                                    Text(
                                        text = "${plugin.actionKind.uppercase()} • $triggerLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (plugin.description.isNotBlank()) {
                                        Text(
                                            text = plugin.description,
                                            style = MaterialTheme.typography.bodySmall,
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
                                        Icons.Rounded.Delete,
                                        contentDescription = "Delete plugin",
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
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = vis.icon,
                                                contentDescription = null,
                                                tint = if (assigned) Color.White else vis.color,
                                                modifier = Modifier.size(12.dp),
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

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Add New Plugin (AI Model-Wise)", fontWeight = FontWeight.Bold)
                Text(
                    text = "Naya Web API link, AI skill prompt, ya app plugin add karein aur chunein ki kaunse AI model mein lagana hai.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                        ) {
                            Text(lbl, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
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
                    label = { Text("Short Note / Description (Optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Kis AI Model Par Lagana Hai:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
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
                        onAddAiPlugin(
                            newPluginName,
                            newPluginTrigger,
                            newPluginKind,
                            newPluginTarget,
                            newPluginAgents,
                            newPluginDesc,
                        )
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
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Reet Built-in MCP Server", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (state.mcpServerRunning) {
                                "Running: ${state.mcpEndpointUrl}"
                            } else {
                                "Expose Reet phone & screen tools via Streamable HTTP (/mcp) so Claude, Cursor, AntiGem & scripts can control your phone."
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
                    Row(
                        modifier = Modifier.weight(1.4f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow Wi-Fi LAN", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Text("0.0.0.0 bind", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = mcpAllowLan, onCheckedChange = { mcpAllowLan = it })
                    }
                }
                Text(
                    text = "Bearer Token: ${state.mcpBearerToken}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = { clipboard.setText(AnnotatedString(onCopyMcpClientConfig())) },
                        accent = true,
                        modifier = Modifier.weight(1.3f),
                    ) {
                        Text("Copy .mcp.json", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    WaterDropButton(
                        onClick = onRegenerateMcpToken,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("New Token", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                Text("Connect Remote MCP Servers (ARC MCP / PC / Termux)", fontWeight = FontWeight.Bold)
                Text(
                    text = "Reet AI ko bahari Streamable HTTP MCP servers (jaise android-remote-control-mcp ya GitHub/PC MCP) se jodein.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    val toolCount = remember(srv.toolsJson) {
                        McpRemoteToolMapper.parseCachedTools(srv).size
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${srv.name} ($toolCount tools)", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = srv.serverUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { onSyncMcpServer(srv.id) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Sync MCP tools", modifier = Modifier.size(16.dp))
                        }
                        Switch(
                            checked = srv.enabled,
                            onCheckedChange = { onToggleRemoteMcpServer(srv.id, it) },
                        )
                        IconButton(
                            onClick = { onDeleteMcpServer(srv.id) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove MCP server", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Screen & Shizuku Control", fontWeight = FontWeight.Bold)
                        Text(
                            text = "App screen reading, auto-tap/scroll, screenshot, back/home + GitHub Shizuku ADB-level toggles.",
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
                        text = if (state.accessibilityEnabled) {
                            "Accessibility Screen Agent: Active"
                        } else {
                            "Enable Reet Accessibility Control"
                        },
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
                    ) {
                        Text("Get Shizuku", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Utilities Pack (Zero API Key)", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Open-Meteo Weather, Frankfurter Currency Converter, Free Dictionary, Wikipedia & Math Calculator.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Live Google Web Search", fontWeight = FontWeight.Bold)
                    Text(
                        text = "Latest news, scores, aur real-time web answers with source links.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enableSearch, onCheckedChange = { enableSearch = it })
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Daily Tasks, Habits & Routines", fontWeight = FontWeight.Bold)
                    Text(
                        text = "Reminders, Habit checkoffs, Expenses, aur Morning / Study / Night multi-step routines.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enableProductivity, onCheckedChange = { enableProductivity = it })
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Phone Control Plugin", fontWeight = FontWeight.Bold)
                        Text(
                            text = "All Installed Apps, Media & Volume, YouTube/Maps/Spotify, Contacts, WhatsApp, Alarm, Timer & Clipboard.",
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
                        text = if (state.contactsPermissionGranted) {
                            "Contacts Permission: Granted"
                        } else {
                            "Grant Contacts Permission (Call/WhatsApp by Name)"
                        },
                        color = if (!state.contactsPermissionGranted) Color.White else MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Text(
                    text = "Quick Controls & Routines",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("routine_morning") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Morning Brief", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("routine_study") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Study Mode", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("routine_night") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Night Mode", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("media_toggle") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Play / Pause", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("vol_up") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Vol +", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("vol_down") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Vol -", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("read_screen") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Read Screen", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("apps_list") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Apps List", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("status") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Device Status", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("flash_on") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Flash ON", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("flash_off") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Flash OFF", style = MaterialTheme.typography.labelMedium) }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("wifi") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("Wi-Fi Panel", style = MaterialTheme.typography.labelMedium) }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Teach Reet Custom Skill", fontWeight = FontWeight.Bold)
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
                    val types = listOf(
                        "open_app" to "Open App",
                        "open_url" to "Open URL",
                        "routine" to "Routine",
                        "prompt" to "AI Prompt",
                    )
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("\"${skill.triggerPhrase}\"", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "${skill.actionType} -> ${skill.actionValue}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onDeleteCustomSkill(skill.id) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete skill", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Instagram Official Plugin", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Meta Graph API (Business/Creator account): profile stats, posts, comments, comment replies, & image posts with confirmation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enableIg, onCheckedChange = { enableIg = it })
                }

                WaterDropButton(
                    onClick = { uriHandler.openUri(AppPreferences.META_DEV_URL) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Meta Instagram API Docs", fontWeight = FontWeight.SemiBold)
                }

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
                    ) {
                        Text("Test IG", fontWeight = FontWeight.SemiBold)
                    }
                    WaterDropButton(
                        onClick = { onSavePluginSettings(enablePhone, enableIg, enableSearch, enableProductivity, enableScreenControl, enableUtilities, defaultCity, igAccountId, igToken) },
                        accent = true,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save Plugins", color = Color.White, fontWeight = FontWeight.Bold)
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
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (state.firebaseUserEmail != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudSync,
                            contentDescription = null,
                            tint = if (state.firebaseUserEmail != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Firebase Cloud Sync",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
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
                            OutlinedTextField(
                                value = projectId,
                                onValueChange = { projectId = it },
                                label = { Text("Firebase Project ID") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = appId,
                                onValueChange = { appId = it },
                                label = { Text("Firebase Android App ID") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = apiKey,
                                onValueChange = { apiKey = it },
                                label = { Text("Firebase API Key") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            WaterDropButton(
                                onClick = { onSaveFirebaseConfig(projectId, appId, apiKey, autoSync) },
                                enabled = projectId.isNotBlank() && appId.isNotBlank() && apiKey.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Save Firebase Config", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (state.isFirebaseConfigured) {
                        if (state.firebaseUserEmail == null) {
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text("Email") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Password (6+ chars)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                WaterDropButton(
                                    onClick = { onCloudSignIn(email, password) },
                                    enabled = !state.isCloudSyncing && email.isNotBlank() && password.isNotBlank(),
                                    accent = true,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Sign In", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                WaterDropButton(
                                    onClick = { onCloudSignUp(email, password) },
                                    enabled = !state.isCloudSyncing && email.isNotBlank() && password.length >= 6,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Create Account", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto Cloud Sync", fontWeight = FontWeight.SemiBold)
                                    val syncedLabel = if (state.lastCloudSyncAt > 0L) {
                                        "Last synced: ${ReminderScheduler.formatTimestamp(state.lastCloudSyncAt)}"
                                    } else {
                                        "Syncs memories, chats, tasks & expenses"
                                    }
                                    Text(
                                        text = syncedLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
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
                                WaterDropButton(
                                    onClick = onSyncCloudNow,
                                    enabled = !state.isCloudSyncing,
                                    accent = true,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = if (state.isCloudSyncing) "Syncing..." else "Sync Now",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                WaterDropButton(
                                    onClick = onCloudSignOut,
                                    enabled = !state.isCloudSyncing,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Sign Out", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Backup & Learning Data (${state.trainingPairsCount} liked pairs)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WaterDropButton(
                            onClick = onExportFullBackup,
                            accent = true,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Backup JSON", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        WaterDropButton(
                            onClick = onRestoreFullBackup,
                            modifier = Modifier.weight(1f),
                        ) {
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

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newFact,
                    onValueChange = { newFact = it },
                    label = { Text("Add memory manually") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                WaterDropButton(
                    onClick = {
                        onAddMemory(newFact)
                        newFact = ""
                    },
                    enabled = newFact.isNotBlank(),
                    accent = newFact.isNotBlank(),
                ) {
                    Text(
                        text = "Save",
                        color = if (newFact.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        item {
            Text(
                text = "Stored Memories (${state.memories.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }

        items(state.memories, key = { it.id }) { item ->
            LiquidGlassSurface(
                shape = RoundedCornerShape(18.dp),
                elevation = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.fact, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Source: ${item.source}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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

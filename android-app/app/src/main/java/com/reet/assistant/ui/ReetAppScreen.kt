package com.reet.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.data.ChatSession
import com.reet.assistant.data.PersonaPreset
import com.reet.assistant.engine.ModelPreset
import com.reet.assistant.engine.ModelPresets
import kotlinx.coroutines.launch
import java.io.File

private val STARTER_PROMPTS = listOf(
    "Summarize notes" to "Summarize my key points cleanly in 3 bullets:",
    "Write code" to "Write a clean example for ",
    "Draft message" to "Write a polite, short message saying ",
    "Plan my day" to "Create a focused 3-hour study & productivity plan for today.",
    "What do you know?" to "Mere baare mein abhi tak aapko kya-kya yaad hai?",
)

@Composable
fun ReetAppScreen(
    state: ReetUiState,
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRegenerateLast: () -> Unit,
    onToggleSpeak: (ChatMessage) -> Unit,
    onStartVoiceInput: ((String) -> Unit) -> Unit,
    onAttachTextFile: () -> Unit,
    onClearAttachment: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onTogglePinSession: (Long, Boolean) -> Unit,
    onRenameSession: (Long, String) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onShareCurrentChat: () -> Unit,
    onPickModelFile: () -> Unit,
    onDownloadPreset: (ModelPreset) -> Unit,
    onLoadSavedModel: (File) -> Unit,
    onDeleteSavedModel: (File) -> Unit,
    onDownloadModelUrl: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onRateMessage: (Long, Int, String?) -> Unit,
    onExportTrainingJsonl: () -> Unit,
    onApplyPersona: (PersonaPreset) -> Unit,
    onSaveSettings: (String, Boolean, String, String) -> Unit,
    onDismissBanner: () -> Unit,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var correctionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var renameTarget by remember { mutableStateOf<ChatSession?>(null) }
    var draftPrompt by remember { mutableStateOf("") }

    val tabItems = listOf(
        WaterTabItem("chat", "Chat", Icons.Rounded.AutoAwesome),
        WaterTabItem(
            "memory",
            "Memory",
            Icons.Rounded.Psychology,
            badge = if (state.memories.isNotEmpty()) "${state.memories.size}" else null,
        ),
        WaterTabItem("models", "Models", Icons.Rounded.Memory),
        WaterTabItem("settings", "Settings", Icons.Rounded.Tune),
    )

    LiquidGlassBackground {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ChatHistoryDrawer(
                    sessions = state.sessions,
                    currentSessionId = state.currentSessionId,
                    onNewChat = {
                        onNewChat()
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
                topBar = {
                    GlassTopHeader(
                        state = state,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onNewChat = {
                            onNewChat()
                            selectedTab = 0
                        },
                        onTapStatus = { selectedTab = 2 },
                    )
                },
                bottomBar = {
                    Column(modifier = Modifier.navigationBarsPadding()) {
                        WaterDropBottomBar(
                            items = tabItems,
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
                    state.statusBanner?.let { banner ->
                        LiquidGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(18.dp),
                            tint = Color(0xFFE0F2FE),
                            alphaTop = 0.90f,
                            alphaBottom = 0.72f,
                            elevation = 4.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF0C4A6E),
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
                                        tint = Color(0xFF0C4A6E),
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
                            onSendMessage = { msg ->
                                draftPrompt = ""
                                onSendMessage(msg)
                            },
                            onStopGenerating = onStopGenerating,
                            onRegenerateLast = onRegenerateLast,
                            onToggleSpeak = onToggleSpeak,
                            onStartVoiceInput = {
                                onStartVoiceInput { spoken ->
                                    draftPrompt = if (draftPrompt.isBlank()) spoken else "$draftPrompt $spoken"
                                }
                            },
                            onAttachTextFile = onAttachTextFile,
                            onClearAttachment = onClearAttachment,
                            onPickModelFile = onPickModelFile,
                            onDownloadPreset = onDownloadPreset,
                            onCancelDownload = onCancelDownload,
                            onOpenModels = { selectedTab = 2 },
                            onOpenSettings = { selectedTab = 3 },
                            onRateMessage = onRateMessage,
                            onRequestCorrection = { correctionTarget = it },
                        )
                        1 -> MemoryView(
                            state = state,
                            onAddMemory = onAddMemory,
                            onDeleteMemory = onDeleteMemory,
                            onExportTrainingJsonl = onExportTrainingJsonl,
                        )
                        2 -> ModelSetupView(
                            state = state,
                            onPickModelFile = onPickModelFile,
                            onDownloadPreset = onDownloadPreset,
                            onLoadSavedModel = onLoadSavedModel,
                            onDeleteSavedModel = onDeleteSavedModel,
                            onDownloadModelUrl = onDownloadModelUrl,
                            onCancelDownload = onCancelDownload,
                        )
                        3 -> SettingsView(
                            state = state,
                            onApplyPersona = onApplyPersona,
                            onSaveSettings = onSaveSettings,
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
    onNewChat: () -> Unit,
    onTapStatus: () -> Unit,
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

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Reet AI",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            val subLabel = when {
                state.useCloudHybrid && state.geminiApiKey.isNotBlank() -> "Gemini Hybrid"
                state.isModelLoaded -> File(state.modelPath).name.take(26)
                else -> "Liquid Glass Assistant"
            }
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val statusPillText = when {
            state.useCloudHybrid && state.geminiApiKey.isNotBlank() -> "Gemini"
            state.isModelLoading -> "Loading"
            state.isModelLoaded -> "Offline"
            else -> "Setup"
        }
        WaterDropButton(
            onClick = onTapStatus,
            accent = state.isModelLoaded || (state.useCloudHybrid && state.geminiApiKey.isNotBlank()),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text(
                text = statusPillText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (state.isModelLoaded || (state.useCloudHybrid && state.geminiApiKey.isNotBlank())) {
                    Color.White
                } else {
                    MaterialTheme.colorScheme.primary
                },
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
    onNewChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onRequestRename: (ChatSession) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onShareCurrentChat: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(sessions, query) {
        if (query.isBlank()) sessions else sessions.filter {
            it.title.contains(query, ignoreCase = true)
        }
    }

    ModalDrawerSheet(
        drawerContainerColor = Color(0xFFF6FAFF).copy(alpha = 0.96f),
        modifier = Modifier.width(310.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Reet AI",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Liquid Glass Personal Assistant",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WaterDropButton(
                    onClick = onNewChat,
                    accent = true,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Chat", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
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
                                    "Search chats...",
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

        HorizontalDivider(color = Color.White.copy(alpha = 0.8f))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered, key = { it.id }) { session ->
                val isCurrent = session.id == currentSessionId
                LiquidGlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    tint = if (isCurrent) Color(0xFFDDF3FF) else Color.White,
                    alphaTop = if (isCurrent) 0.90f else 0.65f,
                    alphaBottom = if (isCurrent) 0.70f else 0.45f,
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
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Rename",
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        IconButton(
                            onClick = { onDeleteSession(session.id) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Delete",
                                modifier = Modifier.size(14.dp),
                            )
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
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRegenerateLast: () -> Unit,
    onToggleSpeak: (ChatMessage) -> Unit,
    onStartVoiceInput: () -> Unit,
    onAttachTextFile: () -> Unit,
    onClearAttachment: () -> Unit,
    onPickModelFile: () -> Unit,
    onDownloadPreset: (ModelPreset) -> Unit,
    onCancelDownload: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    onRateMessage: (Long, Int, String?) -> Unit,
    onRequestCorrection: (ChatMessage) -> Unit,
) {
    val listState = rememberLazyListState()
    val uriHandler = LocalUriHandler.current
    val hasEngine = state.isModelLoaded || (state.useCloudHybrid && state.geminiApiKey.isNotBlank())

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.content?.length) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        if (!hasEngine) {
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(24.dp),
                elevation = 10.dp,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Quick Start: Activate Reet AI",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "1 tap mein offline Google Gemma 3 1B download karein, apni Colab .gguf select karein, ya free Gemini API key lagayein.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (state.downloadProgress != null) {
                        LinearProgressIndicator(
                            progress = { state.downloadProgress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = state.downloadLabel ?: "Downloading...",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onCancelDownload) {
                                Text("Cancel")
                            }
                        }
                    } else {
                        val gemmaPreset = ModelPresets.OFFLINE_PRESETS.first()
                        WaterDropButton(
                            onClick = { onDownloadPreset(gemmaPreset) },
                            enabled = !state.isModelLoading,
                            accent = true,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Download, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (state.isModelLoading) {
                                        "Loading model..."
                                    } else {
                                        "1-Tap Offline: Google Gemma 3 1B (${gemmaPreset.sizeLabel})"
                                    },
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WaterDropButton(
                                onClick = onPickModelFile,
                                enabled = !state.isModelLoading,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Select .gguf", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            WaterDropButton(
                                onClick = onOpenModels,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text("All Models", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { uriHandler.openUri(ModelPresets.GEMINI_API_KEY_URL) }) {
                                Text("Get Free Gemini Key")
                            }
                            TextButton(onClick = onOpenSettings) {
                                Text("Paste Key in Settings")
                            }
                        }
                    }
                }
            }
        }

        if (state.messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        tint = Color(0xFFE0F2FE),
                        elevation = 12.dp,
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Namaste! Main Reet hoon.",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Chat, Voice, File Q&A, aur auto-learning Memory Bank — sab ek liquid glass app mein.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((label, template) in STARTER_PROMPTS) {
                            WaterDropButton(
                                onClick = { onInputChange(template) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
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
        } else {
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
                        isSpeaking = state.speakingMessageId == msg.id,
                        showRegenerate = isLastAssistant && !state.isGenerating,
                        onToggleSpeak = { onToggleSpeak(msg) },
                        onRegenerate = onRegenerateLast,
                        onEditUserMessage = { onInputChange(msg.content) },
                        onRate = { fb -> onRateMessage(msg.id, fb, null) },
                        onCorrect = { onRequestCorrection(msg) },
                    )
                }
                item { Spacer(Modifier.height(4.dp)) }
            }
        }

        state.attachedDoc?.let { doc ->
            LiquidGlassSurface(
                shape = CircleShape,
                tint = Color(0xFFCCFBF1),
                elevation = 4.dp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AttachFile, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${doc.name} (${doc.originalBytes / 1024 + 1} KB)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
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

        // Floating glass composer bar
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(28.dp),
            alphaTop = 0.90f,
            alphaBottom = 0.72f,
            elevation = 10.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onAttachTextFile,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.AttachFile,
                        contentDescription = "Attach text or code file",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = onStartVoiceInput,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = "Voice input",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = onInputChange,
                        maxLines = 4,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground,
                        ),
                        decorationBox = { inner ->
                            if (input.isEmpty()) {
                                Text(
                                    text = "Ask Reet anything...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            inner()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (state.isGenerating) {
                    WaterDropButton(
                        onClick = onStopGenerating,
                        accent = true,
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
                    val canSend = (input.isNotBlank() || state.attachedDoc != null) && !state.isModelLoading
                    WaterDropButton(
                        onClick = { onSendMessage(input.trim()) },
                        enabled = canSend,
                        accent = canSend,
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

@Composable
private fun ChatBubble(
    message: ChatMessage,
    isSpeaking: Boolean,
    showRegenerate: Boolean,
    onToggleSpeak: () -> Unit,
    onRegenerate: () -> Unit,
    onEditUserMessage: () -> Unit,
    onRate: (Int) -> Unit,
    onCorrect: () -> Unit,
) {
    val isUser = message.role == "user"
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 20.dp,
            ),
            tint = if (isUser) Color(0xFFDDF3FF) else Color.White,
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
                        color = Color(0xFF0C4A6E),
                    )
                } else {
                    MarkdownMessageText(
                        markdown = message.content.ifBlank { "..." },
                        textColor = MaterialTheme.colorScheme.onBackground,
                    )
                }
                if (!message.correctedReply.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Saved ideal reply: ${message.correctedReply}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                if (!isUser && !message.responseMeta.isNullOrBlank()) {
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
                    onClick = { clipboard.setText(AnnotatedString(message.content)) },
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

@Composable
private fun MemoryView(
    state: ReetUiState,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onExportTrainingJsonl: () -> Unit,
) {
    var newFact by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Self-Learning Training Data (${state.trainingPairsCount} pairs)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Jo replies aap 👍 karte ho ya 👎 se correct karte ho, unhe JSONL export karke Colab mein dubara train kar sakte ho.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                WaterDropButton(
                    onClick = onExportTrainingJsonl,
                    enabled = state.trainingPairsCount > 0,
                    accent = state.trainingPairsCount > 0,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Share,
                            null,
                            tint = if (state.trainingPairsCount > 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Export JSONL",
                            color = if (state.trainingPairsCount > 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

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

        Spacer(Modifier.height(12.dp))
        Text(
            text = "Stored Memories (${state.memories.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        }
    }
}

@Composable
private fun ModelSetupView(
    state: ReetUiState,
    onPickModelFile: () -> Unit,
    onDownloadPreset: (ModelPreset) -> Unit,
    onLoadSavedModel: (File) -> Unit,
    onDeleteSavedModel: (File) -> Unit,
    onDownloadModelUrl: (String) -> Unit,
    onCancelDownload: () -> Unit,
) {
    var urlInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Current Model", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                val fileName = if (state.modelPath.isNotBlank()) File(state.modelPath).name else "None loaded"
                Text(
                    text = if (state.isModelLoaded) "Loaded: $fileName" else "Status: $fileName",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (state.isModelLoading) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Loading GGUF into RAM...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (state.downloadProgress != null) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(20.dp),
                tint = Color(0xFFDDF3FF),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    LinearProgressIndicator(
                        progress = { state.downloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.downloadLabel ?: "Downloading...",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(6.dp))
                    WaterDropButton(onClick = onCancelDownload) {
                        Text("Cancel Download")
                    }
                }
            }
        }

        Text(
            text = "1-Tap Offline Models (Free, No API Key)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )

        for (preset in ModelPresets.OFFLINE_PRESETS) {
            val savedFile = state.savedModels.firstOrNull { it.name == preset.fileName }
            val isLoaded = savedFile != null && savedFile.absolutePath == state.modelPath && state.isModelLoaded

            LiquidGlassSurface(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(preset.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${preset.sizeLabel} • ${preset.subtitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val actionLabel = when {
                        isLoaded -> "Active"
                        savedFile != null -> "Load"
                        else -> "Get"
                    }
                    val enabled = !isLoaded && !state.isModelLoading && state.downloadProgress == null
                    WaterDropButton(
                        onClick = { onDownloadPreset(preset) },
                        enabled = enabled,
                        accent = enabled,
                    ) {
                        Text(
                            text = actionLabel,
                            color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        if (state.savedModels.isNotEmpty()) {
            Text(
                text = "Downloaded Models on Phone",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            for (file in state.savedModels) {
                val isLoaded = file.absolutePath == state.modelPath && state.isModelLoaded
                val sizeMb = file.length() / (1024f * 1024f)
                LiquidGlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    elevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text("%.1f MB".format(sizeMb), style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(
                            onClick = { onLoadSavedModel(file) },
                            enabled = !isLoaded && !state.isModelLoading,
                        ) {
                            Text(if (isLoaded) "Active" else "Load")
                        }
                        IconButton(
                            onClick = { onDeleteSavedModel(file) },
                            enabled = !state.isModelLoading,
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete model")
                        }
                    }
                }
            }
        }

        WaterDropButton(
            onClick = onPickModelFile,
            enabled = !state.isModelLoading && state.downloadProgress == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FolderOpen, null)
                Spacer(Modifier.width(8.dp))
                Text("Pick Your Colab .gguf File from Storage", fontWeight = FontWeight.SemiBold)
            }
        }

        OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            label = { Text("Custom direct https://...gguf URL") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
        )
        WaterDropButton(
            onClick = { onDownloadModelUrl(urlInput) },
            enabled = urlInput.isNotBlank() && !state.isModelLoading && state.downloadProgress == null,
            accent = urlInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Download,
                    null,
                    tint = if (urlInput.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Download & Load URL",
                    color = if (urlInput.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SettingsView(
    state: ReetUiState,
    onApplyPersona: (PersonaPreset) -> Unit,
    onSaveSettings: (String, Boolean, String, String) -> Unit,
) {
    var systemPrompt by remember(state.systemPrompt) { mutableStateOf(state.systemPrompt) }
    var useCloud by remember(state.useCloudHybrid) { mutableStateOf(state.useCloudHybrid) }
    var apiKey by remember(state.geminiApiKey) { mutableStateOf(state.geminiApiKey) }
    var modelName by remember(state.geminiModel) { mutableStateOf(state.geminiModel) }
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                val active = systemPrompt.trim() == preset.prompt.trim()
                WaterDropButton(
                    onClick = {
                        systemPrompt = preset.prompt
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

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart Online Hybrid Mode (Gemini)", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Uses Gemini cloud model while keeping Reet persona & local SQLite Memory Bank.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = useCloud, onCheckedChange = { useCloud = it })
                }

                WaterDropButton(
                    onClick = {
                        useCloud = true
                        uriHandler.openUri(ModelPresets.GEMINI_API_KEY_URL)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Get Free Gemini API Key (Google AI Studio)", fontWeight = FontWeight.SemiBold)
                }

                if (useCloud) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                    )
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelName = it },
                        label = { Text("Gemini Model ID") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                    )
                }
            }
        }

        WaterDropButton(
            onClick = { onSaveSettings(systemPrompt, useCloud, apiKey, modelName) },
            accent = true,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save Settings", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CorrectionDialog(
    initialReply: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var edited by remember { mutableStateOf(initialReply) }
    AlertDialog(
        onDismissRequest = onDismiss,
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
    var title by remember { mutableStateOf(currentTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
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

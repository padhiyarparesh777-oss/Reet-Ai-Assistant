package com.reet.assistant.ui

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.engine.ModelPreset
import com.reet.assistant.engine.ModelPresets
import kotlinx.coroutines.launch
import java.io.File

private enum class ActiveScreen {
    CHAT,
    MEMORY,
    MODELS,
    SETTINGS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReetAppScreen(
    state: ReetUiState,
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onDeleteSession: (Long) -> Unit,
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
    onSaveSettings: (String, Boolean, String, String) -> Unit,
    onDismissBanner: () -> Unit,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var activeScreen by remember { mutableStateOf(ActiveScreen.CHAT) }
    var correctionTarget by remember { mutableStateOf<ChatMessage?>(null) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(300.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Reet AI",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Offline Personal Assistant",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            onNewChat()
                            activeScreen = ActiveScreen.CHAT
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("New Chat")
                    }
                }
                HorizontalDivider()
                NavigationDrawerItem(
                    label = { Text("Chat") },
                    selected = activeScreen == ActiveScreen.CHAT,
                    icon = { Icon(Icons.Default.ChatBubbleOutline, null) },
                    onClick = {
                        activeScreen = ActiveScreen.CHAT
                        scope.launch { drawerState.close() }
                    },
                )
                NavigationDrawerItem(
                    label = { Text("Memory Bank (${state.memories.size})") },
                    selected = activeScreen == ActiveScreen.MEMORY,
                    icon = { Icon(Icons.Default.Psychology, null) },
                    onClick = {
                        activeScreen = ActiveScreen.MEMORY
                        scope.launch { drawerState.close() }
                    },
                )
                NavigationDrawerItem(
                    label = { Text("Model Setup") },
                    selected = activeScreen == ActiveScreen.MODELS,
                    icon = { Icon(Icons.Default.Memory, null) },
                    onClick = {
                        activeScreen = ActiveScreen.MODELS
                        scope.launch { drawerState.close() }
                    },
                )
                NavigationDrawerItem(
                    label = { Text("Settings") },
                    selected = activeScreen == ActiveScreen.SETTINGS,
                    icon = { Icon(Icons.Default.Settings, null) },
                    onClick = {
                        activeScreen = ActiveScreen.SETTINGS
                        scope.launch { drawerState.close() }
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = "Recent Chats",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(state.sessions, key = { it.id }) { session ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectSession(session.id)
                                    activeScreen = ActiveScreen.CHAT
                                    scope.launch { drawerState.close() }
                                }
                                .background(
                                    if (session.id == state.currentSessionId) {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = session.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            IconButton(
                                onClick = { onDeleteSession(session.id) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete chat",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    },
                    title = {
                        val title = when (activeScreen) {
                            ActiveScreen.CHAT -> "Reet AI"
                            ActiveScreen.MEMORY -> "Memory & Learning"
                            ActiveScreen.MODELS -> "Model Setup"
                            ActiveScreen.SETTINGS -> "Settings"
                        }
                        Text(title, fontWeight = FontWeight.SemiBold)
                    },
                    actions = {
                        val statusText = when {
                            state.useCloudHybrid && state.geminiApiKey.isNotBlank() -> "Online Hybrid"
                            state.isModelLoading -> "Loading..."
                            state.isModelLoaded -> "Offline Ready"
                            else -> "No Model"
                        }
                        AssistChip(
                            onClick = { activeScreen = ActiveScreen.MODELS },
                            label = { Text(statusText, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                state.statusBanner?.let { banner ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onDismissBanner,
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                when (activeScreen) {
                    ActiveScreen.CHAT -> ChatView(
                        state = state,
                        onSendMessage = onSendMessage,
                        onStopGenerating = onStopGenerating,
                        onPickModelFile = onPickModelFile,
                        onDownloadPreset = onDownloadPreset,
                        onCancelDownload = onCancelDownload,
                        onOpenModels = { activeScreen = ActiveScreen.MODELS },
                        onOpenSettings = { activeScreen = ActiveScreen.SETTINGS },
                        onRateMessage = onRateMessage,
                        onRequestCorrection = { correctionTarget = it },
                    )
                    ActiveScreen.MEMORY -> MemoryView(
                        state = state,
                        onAddMemory = onAddMemory,
                        onDeleteMemory = onDeleteMemory,
                        onExportTrainingJsonl = onExportTrainingJsonl,
                    )
                    ActiveScreen.MODELS -> ModelSetupView(
                        state = state,
                        onPickModelFile = onPickModelFile,
                        onDownloadPreset = onDownloadPreset,
                        onLoadSavedModel = onLoadSavedModel,
                        onDeleteSavedModel = onDeleteSavedModel,
                        onDownloadModelUrl = onDownloadModelUrl,
                        onCancelDownload = onCancelDownload,
                    )
                    ActiveScreen.SETTINGS -> SettingsView(
                        state = state,
                        onSaveSettings = onSaveSettings,
                    )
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
}

@Composable
private fun ChatView(
    state: ReetUiState,
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onPickModelFile: () -> Unit,
    onDownloadPreset: (ModelPreset) -> Unit,
    onCancelDownload: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    onRateMessage: (Long, Int, String?) -> Unit,
    onRequestCorrection: (ChatMessage) -> Unit,
) {
    var input by remember { mutableStateOf("") }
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
            .navigationBarsPadding()
    ) {
        if (!hasEngine) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
                        Button(
                            onClick = { onDownloadPreset(gemmaPreset) },
                            enabled = !state.isModelLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (state.isModelLoading) {
                                    "Loading model..."
                                } else {
                                    "1-Tap Offline: Google Gemma 3 1B (${gemmaPreset.sizeLabel})"
                                }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onPickModelFile,
                                enabled = !state.isModelLoading,
                            ) {
                                Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Select .gguf")
                            }
                            OutlinedButton(onClick = onOpenModels) {
                                Text("More Models")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Namaste! Main Reet hoon.",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Jo bhi bologe main samjhunga aur important personal baatein automatically Memory Bank mein yaad rakhunga.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                    ChatBubble(
                        message = msg,
                        onRate = { fb -> onRateMessage(msg.id, fb, null) },
                        onCorrect = { onRequestCorrection(msg) },
                    )
                }
                item { Spacer(Modifier.height(4.dp)) }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Reet se kuch poochein...") },
                modifier = Modifier.weight(1f),
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            if (state.isGenerating) {
                IconButton(onClick = onStopGenerating) {
                    Icon(Icons.Default.Stop, contentDescription = "Stop")
                }
            } else {
                IconButton(
                    onClick = {
                        val toSend = input.trim()
                        if (toSend.isNotEmpty()) {
                            input = ""
                            onSendMessage(toSend)
                        }
                    },
                    enabled = input.isNotBlank() && !state.isModelLoading,
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    onRate: (Int) -> Unit,
    onCorrect: () -> Unit,
) {
    val isUser = message.role == "user"
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                SelectionContainer {
                    Text(
                        text = message.content.ifBlank { "..." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isUser) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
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
            }
        }

        if (!isUser && message.content.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(message.content)) },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(Icons.Default.ContentCopy, "Copy", modifier = Modifier.size(15.dp))
                }
                IconButton(
                    onClick = { onRate(1) },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        Icons.Default.ThumbUp,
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
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        Icons.Default.ThumbDown,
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
            .padding(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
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
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onExportTrainingJsonl,
                    enabled = state.trainingPairsCount > 0,
                ) {
                    Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSONL")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newFact,
                onValueChange = { newFact = it },
                label = { Text("Add a memory manually") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    onAddMemory(newFact)
                    newFact = ""
                },
                enabled = newFact.isNotBlank(),
            ) {
                Text("Save")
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
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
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
                            Icon(Icons.Default.Delete, contentDescription = "Delete memory")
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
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
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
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
                    OutlinedButton(onClick = onCancelDownload) {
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

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${preset.sizeLabel} • ${preset.subtitle}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onDownloadPreset(preset) },
                            enabled = !isLoaded && !state.isModelLoading && state.downloadProgress == null,
                        ) {
                            Text(
                                when {
                                    isLoaded -> "Active"
                                    savedFile != null -> "Load"
                                    else -> "Get"
                                }
                            )
                        }
                    }
                }
            }
        }

        if (state.savedModels.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = "Downloaded Models on Phone",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            for (file in state.savedModels) {
                val isLoaded = file.absolutePath == state.modelPath && state.isModelLoaded
                val sizeMb = file.length() / (1024f * 1024f)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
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
                            Icon(Icons.Default.Delete, contentDescription = "Delete model")
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        Button(
            onClick = onPickModelFile,
            enabled = !state.isModelLoading && state.downloadProgress == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.FolderOpen, null)
            Spacer(Modifier.width(8.dp))
            Text("Pick Your Colab .gguf File from Storage")
        }

        Text(
            text = "Or Download Custom .gguf URL",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            label = { Text("Direct https://...gguf URL") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Button(
            onClick = { onDownloadModelUrl(urlInput) },
            enabled = urlInput.isNotBlank() && !state.isModelLoading && state.downloadProgress == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.Download, null)
            Spacer(Modifier.width(8.dp))
            Text("Download & Load URL")
        }
    }
}

@Composable
private fun SettingsView(
    state: ReetUiState,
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = systemPrompt,
            onValueChange = { systemPrompt = it },
            label = { Text("Reet System Prompt") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart Online Hybrid Mode (Gemini)", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Uses Gemini cloud model when enabled while keeping Reet persona & local SQLite Memory Bank.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = useCloud, onCheckedChange = { useCloud = it })
                }

                OutlinedButton(
                    onClick = {
                        useCloud = true
                        uriHandler.openUri(ModelPresets.GEMINI_API_KEY_URL)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Get Free Gemini API Key (Google AI Studio)")
                }
                Text(
                    text = "Tip: Key create karke copy karein, niche paste karein aur Save dabayein.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (useCloud) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelName = it },
                        label = { Text("Gemini Model ID") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
            }
        }

        Button(
            onClick = { onSaveSettings(systemPrompt, useCloud, apiKey, modelName) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save Settings")
        }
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

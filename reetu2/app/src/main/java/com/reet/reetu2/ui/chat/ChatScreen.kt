package com.reet.reetu2.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.ai.ModelCatalog
import androidx.compose.ui.graphics.graphicsLayer
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.Role
import com.reet.reetu2.ui.components.BannerBar
import com.reet.reetu2.ui.components.ConfirmDialog
import com.reet.reetu2.ui.components.ReetLogo
import com.reet.reetu2.ui.components.RenameDialog
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.sidebar.SidebarContent
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.voice.SpeechInput
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onOpenLibrary: () -> Unit,
    onOpenExplore: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenImageGen: () -> Unit,
    onOpenVoiceMode: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val inlineSpeech = remember(context) { SpeechInput(context) }
    var isVoiceListening by remember { mutableStateOf(false) }
    var voicePartial by remember { mutableStateOf("") }

    DisposableEffect(inlineSpeech) {
        inlineSpeech.onListeningChanged = { isVoiceListening = it }
        inlineSpeech.onPartial = { voicePartial = it }
        inlineSpeech.onFinal = { spoken ->
            voicePartial = ""
            isVoiceListening = false
            viewModel.sendVoiceCommand(spoken)
        }
        inlineSpeech.onError = { err ->
            isVoiceListening = false
            voicePartial = ""
            viewModel.notify(err)
        }
        onDispose { inlineSpeech.destroy() }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.stopSpeaking()
            voicePartial = ""
            inlineSpeech.start(state.speechLanguage)
        } else {
            viewModel.notify("Microphone permission is needed to talk with Reet.")
        }
    }

    var showModelPicker by remember { mutableStateOf(false) }
    var showProjectPicker by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Conversation?>(null) }
    var deleteTarget by remember { mutableStateOf<Conversation?>(null) }
    val activeConversation = state.conversations.firstOrNull { it.id == state.activeConversationId }
        ?: state.archivedConversations.firstOrNull { it.id == state.activeConversationId }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.addAttachments(listOf(uri))
            if (viewModel.state.value.draft.isBlank()) {
                viewModel.setDraft("Summarise this document and list the key points.")
            }
        }
    }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            runCatching { listState.scrollToItem(state.messages.lastIndex) }
        }
    }
    LaunchedEffect(state.messages.lastOrNull()?.content?.length, state.isStreaming) {
        if (state.isStreaming && state.messages.isNotEmpty()) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (lastVisible >= state.messages.lastIndex - 1) {
                runCatching { listState.scrollToItem(state.messages.lastIndex) }
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.widthIn(max = 330.dp),
            ) {
                SidebarContent(
                    conversations = state.conversations,
                    archivedConversations = state.archivedConversations,
                    searchResults = state.searchResults,
                    searchQuery = state.searchQuery,
                    activeConversationId = state.activeConversationId,
                    userName = state.userName,
                    onSearchQueryChange = viewModel::searchConversations,
                    onNewChat = {
                        viewModel.newChat()
                        scope.launch { drawerState.close() }
                    },
                    onOpenConversation = { id ->
                        viewModel.openConversation(id)
                        scope.launch { drawerState.close() }
                    },
                    onRename = { renameTarget = it },
                    onDelete = { deleteTarget = it },
                    onPin = { viewModel.togglePin(it.id) },
                    onArchive = { viewModel.archiveConversation(it.id) },
                    onUnarchive = { viewModel.unarchiveConversation(it.id) },
                    onOpenLibrary = {
                        scope.launch { drawerState.close() }
                        onOpenLibrary()
                    },
                    onOpenExplore = {
                        scope.launch { drawerState.close() }
                        onOpenExplore()
                    },
                    onOpenProjects = {
                        scope.launch { drawerState.close() }
                        onOpenProjects()
                    },
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        onOpenSettings()
                    },
                    onOpenHelp = {
                        scope.launch { drawerState.close() }
                        onOpenHelp()
                    },
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            ChatTopBar(
                modelLabel = modelLabel(state.models, state.activeModelKey),
                onMenu = { scope.launch { drawerState.open() } },
                onModelClick = { showModelPicker = true },
                onNewChat = { viewModel.newChat() },
                onMore = { showMoreMenu = true },
                moreMenu = {
                    DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                        if (state.activeConversationId != null) {
                            DropdownMenuItem(
                                text = { Text("Share chat") },
                                leadingIcon = { Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMoreMenu = false
                                    viewModel.shareConversation()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Export as TXT") },
                                leadingIcon = { Icon(Icons.Outlined.Description, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMoreMenu = false
                                    viewModel.exportConversation(false)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Export as PDF") },
                                leadingIcon = { Icon(Icons.Outlined.Description, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMoreMenu = false
                                    viewModel.exportConversation(true)
                                },
                            )
                        }
                        if (activeConversation != null) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Rename chat") },
                                leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMoreMenu = false
                                    renameTarget = activeConversation
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Move to project") },
                                leadingIcon = { Icon(Icons.Outlined.Folder, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMoreMenu = false
                                    showProjectPicker = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (activeConversation.archived) "Unarchive chat" else "Archive chat") },
                                leadingIcon = { Icon(Icons.Outlined.Archive, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMoreMenu = false
                                    if (activeConversation.archived) {
                                        viewModel.unarchiveConversation(activeConversation.id)
                                    } else {
                                        viewModel.archiveConversation(activeConversation.id)
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete chat", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    deleteTarget = activeConversation
                                },
                            )
                        }
                        if (state.activeConversationId == null) {
                            DropdownMenuItem(
                                text = { Text("Set project") },
                                leadingIcon = { Icon(Icons.Outlined.Folder, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMoreMenu = false
                                    showProjectPicker = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Start a new chat") },
                                leadingIcon = { Icon(Icons.Outlined.AddComment, null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMoreMenu = false
                                    viewModel.newChat()
                                },
                            )
                        }
                    }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (state.activeProjectId != null && state.activeProjectName.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Project: ${state.activeProjectName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenProjects),
                    )
                    TextButton(
                        onClick = { viewModel.assignProject(null) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                if (state.messages.isEmpty()) {
                    EmptyChat(
                        providerReady = state.models.isNotEmpty(),
                        onSuggestion = { prompt ->
                            viewModel.setDraft(prompt)
                        },
                        onCreateImage = onOpenImageGen,
                        onAnalyzeDocument = {
                            documentLauncher.launch(
                                arrayOf(
                                    "application/pdf",
                                    "text/plain",
                                    "text/csv",
                                    "application/msword",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                ),
                            )
                        },
                        onOpenSettings = onOpenSettings,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        items(state.messages, key = { it.id }) { message ->
                            Box(modifier = Modifier.animateItem()) {
                                MessageRow(
                                    message = message,
                                    isStreaming = state.isStreaming && message.id == state.streamingMessageId,
                                    speaking = state.speaking,
                                    onEdit = { target, text -> viewModel.editUserMessage(target, text) },
                                    onDelete = { viewModel.deleteMessage(it) },
                                    onRegenerate = { viewModel.regenerate(it.id) },
                                    onFeedback = { target, value -> viewModel.setFeedback(target, value) },
                                    onSpeak = { viewModel.speakMessage(it) },
                                    onStopSpeaking = { viewModel.stopSpeaking() },
                                )
                            }
                        }
                        item { Spacer(Modifier.height(100.dp)) }
                    }
                }
            }

            if (state.transcribingAudio) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        "Transcribing audio attachment…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            state.banner?.let { banner ->
                BannerBar(
                    message = banner,
                    onDismiss = viewModel::dismissBanner,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }

            ChatComposer(
                draft = state.draft,
                attachments = state.pendingAttachments,
                isStreaming = state.isStreaming,
                webSearchEnabled = state.webSearchOn,
                supportsImages = state.activeModel?.supportsImages ?: true,
                transcriptionConfigured = state.transcriptionConfigured,
                isListening = isVoiceListening,
                voicePartial = voicePartial,
                onDraftChange = viewModel::setDraft,
                onRemoveAttachment = viewModel::removePendingAttachment,
                onSend = viewModel::send,
                onStop = viewModel::stop,
                onToggleWebSearch = viewModel::toggleWebSearch,
                onAttachmentsPicked = viewModel::addAttachments,
                onToggleMic = {
                    if (isVoiceListening) {
                        inlineSpeech.stop()
                        voicePartial = ""
                    } else {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            viewModel.stopSpeaking()
                            voicePartial = ""
                            inlineSpeech.start(state.speechLanguage)
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                onOpenVoiceMode = {
                    inlineSpeech.stop()
                    onOpenVoiceMode()
                },
                onError = viewModel::notify,
            )
        }
    }

    if (showModelPicker) {
        ModelPickerSheet(
            models = state.models,
            activeKey = state.activeModelKey,
            onSelect = { key ->
                viewModel.selectModel(key)
                showModelPicker = false
            },
            onOpenSettings = {
                showModelPicker = false
                onOpenSettings()
            },
            onDismiss = { showModelPicker = false },
        )
    }

    renameTarget?.let { conversation ->
        RenameDialog(
            initial = conversation.title,
            title = "Rename chat",
            onDismiss = { renameTarget = null },
            onConfirm = { viewModel.renameConversation(conversation.id, it) },
        )
    }
    deleteTarget?.let { conversation ->
        ConfirmDialog(
            title = "Delete chat?",
            message = "\"${conversation.title}\" and its messages will be removed from this device.",
            onDismiss = { deleteTarget = null },
            onConfirm = { viewModel.deleteConversation(conversation.id) },
        )
    }
    if (showProjectPicker) {
        ProjectPickerDialog(
            projects = state.projects,
            activeProjectId = state.activeProjectId,
            onSelect = { projectId ->
                viewModel.assignProject(projectId)
                showProjectPicker = false
            },
            onOpenProjects = {
                showProjectPicker = false
                onOpenProjects()
            },
            onDismiss = { showProjectPicker = false },
        )
    }
}

@Composable
private fun ChatTopBar(
    modelLabel: String,
    onMenu: () -> Unit,
    onModelClick: () -> Unit,
    onNewChat: () -> Unit,
    onMore: () -> Unit,
    moreMenu: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onMenu) {
            Icon(Icons.Outlined.Menu, contentDescription = "Open navigation menu")
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onModelClick)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            ReetLogo(size = 26)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    text = "Reetu2.0",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = modelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 170.dp),
                    )
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = "Choose model",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        IconButton(onClick = onNewChat) {
            Icon(Icons.Outlined.AddComment, contentDescription = "New chat")
        }
        Box {
            IconButton(onClick = onMore) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
            }
            moreMenu()
        }
    }
}

@Composable
private fun EmptyChat(
    providerReady: Boolean,
    onSuggestion: (String) -> Unit,
    onCreateImage: () -> Unit,
    onAnalyzeDocument: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Spacer(Modifier.height(28.dp))
        }
        item {
            val animationsEnabled = LocalAnimationsEnabled.current
            val pulse by rememberInfiniteTransition(label = "logoFloat").animateFloat(
                initialValue = 1f,
                targetValue = 1.06f,
                animationSpec = infiniteRepeatable(tween(1900), RepeatMode.Reverse),
                label = "logoScale",
            )
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .graphicsLayer {
                        val s = if (animationsEnabled) pulse else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text("R", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
            }
        }
        item {
            Text(
                text = "What can I help you with?",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 18.dp),
            )
        }
        item {
            Text(
                text = "Ask anything. Create anything.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
            )
        }
        if (!providerReady) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Connect an AI provider to start",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            "No active AI model is enabled. Enable Free AI or add your OpenAI, Gemini, " +
                                "Anthropic, Groq or custom endpoint key in Settings, or point the app at your own proxy.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        TextButton(onClick = onOpenSettings, modifier = Modifier.padding(top = 2.dp)) {
                            Text("Set up a provider")
                        }
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SuggestionCard(
                    title = "Write something",
                    subtitle = "Emails, posts, drafts",
                    icon = Icons.Outlined.Edit,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onSuggestion("Write a short, friendly email to my team about tomorrow's schedule change.")
                    },
                )
                SuggestionCard(
                    title = "Learn something",
                    subtitle = "Explained simply",
                    icon = Icons.Outlined.School,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onSuggestion("Explain how the Indian monsoon works, in simple words with one analogy.")
                    },
                )
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SuggestionCard(
                    title = "Create an image",
                    subtitle = "Text to image",
                    icon = Icons.Outlined.Image,
                    modifier = Modifier.weight(1f),
                    onClick = onCreateImage,
                )
                SuggestionCard(
                    title = "Analyze a document",
                    subtitle = "PDF, TXT, DOCX",
                    icon = Icons.Outlined.Description,
                    modifier = Modifier.weight(1f),
                    onClick = onAnalyzeDocument,
                )
            }
        }
        item {
            Row(
                modifier = Modifier.padding(top = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Tip: tap the model name above to switch providers mid-chat.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(13.dp)) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(9.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPickerSheet(
    models: List<ModelSpec>,
    activeKey: String,
    onSelect: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            Text(
                "Choose a model",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Replies come only from providers you have connected.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )
            if (models.isEmpty()) {
                Column(modifier = Modifier.padding(vertical = 20.dp)) {
                    Text(
                        "No model is available yet.",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "Add an API key for OpenAI, Google Gemini, Anthropic or a custom endpoint. " +
                            "The model list appears here automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    TextButton(onClick = onOpenSettings, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Open AI provider settings")
                    }
                }
            } else {
                models.groupBy { it.providerLabel }.forEach { (provider, providerModels) ->
                    Text(
                        provider.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp, start = 2.dp),
                    )
                    providerModels.forEach { model ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelect(model.key) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = model.key == activeKey,
                                onClick = { onSelect(model.key) },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(model.label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    model.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (model.supportsImages) {
                                    StatusPill("vision")
                                }
                                if (model.supportsFiles) {
                                    StatusPill("docs")
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

private fun modelLabel(models: List<ModelSpec>, activeKey: String): String {
    val active = models.firstOrNull { it.key == activeKey } ?: models.firstOrNull()
    return active?.label ?: "Connect model"
}

@Composable
private fun ProjectPickerDialog(
    projects: List<Project>,
    activeProjectId: Long?,
    onSelect: (Long?) -> Unit,
    onOpenProjects: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (projects.isEmpty()) {
                    Text(
                        "No projects created yet. Create a project first to organize chats and shared reference files.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (activeProjectId != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(null) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("No project (general chat)", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    projects.forEach { project ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(project.id) }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = project.id == activeProjectId,
                                onClick = { onSelect(project.id) },
                            )
                            Text(
                                project.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenProjects) { Text("Manage projects") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

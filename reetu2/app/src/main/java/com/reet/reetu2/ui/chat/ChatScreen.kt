package com.reet.reetu2.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.Role
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.QuickChip
import com.reet.reetu2.ui.components.RenameDialog
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetuOrbStateBus
import com.reet.reetu2.ui.hud.reduceOrbState
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.util.TimeUtils
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.voice.SpeechInput

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProjects: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val type = LocalReetuTypography.current
    val listState = rememberLazyListState()

    val inlineSpeech = remember(context) { SpeechInput(context) }
    val revealedStepKeys = remember { mutableMapOf<String, Boolean>() }
    var isVoiceListening by remember { mutableStateOf(false) }
    var isVoiceTranscribing by remember { mutableStateOf(false) }
    var voicePartial by remember { mutableStateOf("") }
    val latestState = rememberUpdatedState(state)
    val stopBusSeq by ReetuOrbStateBus.stopSeq.collectAsStateWithLifecycle()
    var handledStopBusSeq by remember { mutableIntStateOf(stopBusSeq) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(inlineSpeech) {
        inlineSpeech.onListeningChanged = { active ->
            isVoiceListening = active
            if (active) isVoiceTranscribing = false
        }
        inlineSpeech.onTranscribing = { active ->
            isVoiceTranscribing = active
            if (active) isVoiceListening = false
        }
        inlineSpeech.onPartial = { voicePartial = it }
        inlineSpeech.onFinal = { spoken ->
            voicePartial = ""
            isVoiceListening = false
            isVoiceTranscribing = false
            inlineSpeech.stop()
            if (!latestState.value.isStreaming) {
                viewModel.sendVoiceCommand(spoken)
            }
        }
        inlineSpeech.onError = { err ->
            isVoiceListening = false
            isVoiceTranscribing = false
            voicePartial = ""
            viewModel.notify(err)
        }
        onDispose {
            inlineSpeech.destroy()
            val current = latestState.value
            if (!current.speaking && !current.isStreaming) {
                ReetuOrbStateBus.publish(OrbState.IDLE)
            }
        }
    }

    DisposableEffect(lifecycleOwner, inlineSpeech) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                inlineSpeech.stop()
                isVoiceListening = false
                isVoiceTranscribing = false
                voicePartial = ""
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(stopBusSeq) {
        if (stopBusSeq > handledStopBusSeq) {
            handledStopBusSeq = stopBusSeq
            inlineSpeech.stop()
            isVoiceListening = false
            isVoiceTranscribing = false
            voicePartial = ""
            viewModel.stopSpeaking()
            viewModel.stop()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.stopSpeaking()
            voicePartial = ""
            isVoiceTranscribing = false
            inlineSpeech.start(state.speechLanguage)
        } else {
            viewModel.notify("Microphone permission off hai — Permissions Center me allow karein ya yahan type karein.")
        }
    }

    var showHistorySheet by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showProjectPicker by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Conversation?>(null) }
    var deleteTarget by remember { mutableStateOf<Conversation?>(null) }

    val activeConversation = state.conversations.firstOrNull { it.id == state.activeConversationId }
        ?: state.archivedConversations.firstOrNull { it.id == state.activeConversationId }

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

    val activeModelShort = remember(state.models, state.activeModelKey) {
        modelLabel(state.models, state.activeModelKey)
    }
    val lastAssistantId = state.messages.lastOrNull { it.role == Role.ASSISTANT }?.id
    val streamingPreview = if (state.isStreaming) {
        state.messages.firstOrNull { it.id == state.streamingMessageId }?.content.orEmpty()
    } else {
        ""
    }
    val liveStepLabel = if (state.isStreaming) {
        state.currentActionSteps.lastOrNull()?.let { it.title.ifBlank { it.message } }.orEmpty()
    } else {
        ""
    }
    val orbState = reduceOrbState(
        listening = isVoiceListening,
        speaking = state.speaking,
        isStreaming = state.isStreaming,
        transcribing = isVoiceTranscribing,
        hasLiveSteps = state.isStreaming && state.currentActionSteps.isNotEmpty(),
        currentStepLabel = liveStepLabel,
        streamingPreview = streamingPreview,
        speechPending = state.speechPending,
        requestInFlight = state.requestInFlight,
        analyzingScreen = state.analyzingScreen,
        recentOutcomeSuccess = state.recentOutcomeSuccess,
    )
    LaunchedEffect(orbState) {
        ReetuOrbStateBus.publish(orbState)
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
            TopBar(
                title = state.activeTitle.ifBlank { "New chat" },
                subtitle = "${state.activeAgent.displayName} · ${state.agentMode.shortLabel} · $activeModelShort",
                onBack = {
                    inlineSpeech.stop()
                    onBack()
                },
                onTitleClick = { showModelPicker = true },
                actions = {
                    val otherAgent = if (state.activeAgent == AgentId.JARVIS) AgentId.REET else AgentId.JARVIS
                    Surface(
                        onClick = { viewModel.switchAgent(otherAgent) },
                        shape = RoundedCornerShape(999.dp),
                        color = ReetuColors.accentSoft,
                        border = BorderStroke(0.8.dp, ReetuColors.accent.copy(alpha = 0.7f)),
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        Text(
                            text = state.activeAgent.shortName,
                            style = type.mono,
                            fontWeight = FontWeight.Bold,
                            color = ReetuColors.accent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                    IconButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier.sizeIn(
                            minWidth = ReetuSpacing.minTouchTarget,
                            minHeight = ReetuSpacing.minTouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = "Chat history",
                            tint = ReetuColors.textPrimary,
                        )
                    }
                    IconButton(
                        onClick = { viewModel.newChat() },
                        modifier = Modifier.sizeIn(
                            minWidth = ReetuSpacing.minTouchTarget,
                            minHeight = ReetuSpacing.minTouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddComment,
                            contentDescription = "New chat",
                            tint = ReetuColors.textPrimary,
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.sizeIn(
                                minWidth = ReetuSpacing.minTouchTarget,
                                minHeight = ReetuSpacing.minTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More options",
                                tint = ReetuColors.textPrimary,
                            )
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            containerColor = ReetuColors.surface2,
                        ) {
                            DropdownMenuItem(
                                text = {
                                    val target = if (state.activeAgent == AgentId.JARVIS) AgentId.REET else AgentId.JARVIS
                                    Text("Switch to ${target.displayName}", color = ReetuColors.accent)
                                },
                                onClick = {
                                    showMoreMenu = false
                                    val target = if (state.activeAgent == AgentId.JARVIS) AgentId.REET else AgentId.JARVIS
                                    viewModel.switchAgent(target)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Switch model ($activeModelShort)", color = ReetuColors.textPrimary) },
                                onClick = {
                                    showMoreMenu = false
                                    showModelPicker = true
                                },
                            )
                            if (state.activeConversationId != null) {
                                DropdownMenuItem(
                                    text = { Text("Share chat", color = ReetuColors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.Share, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.shareConversation()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export as TXT", color = ReetuColors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.Description, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.exportConversation(false)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export as PDF", color = ReetuColors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.Description, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.exportConversation(true)
                                    },
                                )
                            }
                            if (activeConversation != null) {
                                HorizontalDivider(color = ReetuColors.hairline)
                                DropdownMenuItem(
                                    text = { Text("Rename", color = ReetuColors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        showMoreMenu = false
                                        renameTarget = activeConversation
                                    },
                                )
                                if (state.projects.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Move to project", color = ReetuColors.textPrimary) },
                                        leadingIcon = { Icon(Icons.Outlined.Folder, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            showMoreMenu = false
                                            showProjectPicker = true
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(if (activeConversation.archived) "Unarchive" else "Archive", color = ReetuColors.textPrimary) },
                                    leadingIcon = {
                                        Icon(
                                            if (activeConversation.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                            null,
                                            tint = ReetuColors.textSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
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
                                    text = { Text("Delete", color = ReetuColors.danger) },
                                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = ReetuColors.danger, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        showMoreMenu = false
                                        deleteTarget = activeConversation
                                    },
                                )
                            }
                        }
                    }
                },
            )

            if (state.activeProjectId != null && state.activeProjectName.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ReetuColors.surface1)
                        .padding(horizontal = ReetuSpacing.md, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = ReetuColors.accent,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Project: ${state.activeProjectName}",
                        style = type.meta,
                        color = ReetuColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenProjects),
                    )
                    TextButton(
                        onClick = { viewModel.assignProject(null) },
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Text("Clear", style = type.meta, color = ReetuColors.accent)
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            }

            Box(modifier = Modifier.weight(1f)) {
                if (state.messages.isEmpty()) {
                    MinimalEmptyChat(
                        providerReady = state.models.isNotEmpty(),
                        recentChats = state.conversations.take(3),
                        onOpenChat = viewModel::openConversation,
                        onQuickCommand = { prompt -> viewModel.sendVoiceCommand(prompt) },
                        onOpenSettings = onOpenSettings,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.sm),
                    ) {
                        items(state.messages, key = { it.id }) { message ->
                            Box(modifier = Modifier.animateItem()) {
                                val liveSteps = if (state.isStreaming && message.id == state.streamingMessageId) {
                                    state.currentActionSteps
                                } else {
                                    state.messageActionSteps[message.id].orEmpty()
                                }
                                MessageRow(
                                    message = message,
                                    isStreaming = state.isStreaming && message.id == state.streamingMessageId,
                                    speaking = state.speaking,
                                    isSpeakingTarget = state.speaking && message.id == lastAssistantId,
                                    onEdit = { target, text -> viewModel.editUserMessage(target, text) },
                                    onDelete = { viewModel.deleteMessage(it) },
                                    onRegenerate = { viewModel.regenerate(it.id) },
                                    onFeedback = { target, value -> viewModel.setFeedback(target, value) },
                                    onSpeak = { viewModel.speakMessage(it) },
                                    onStopSpeaking = { viewModel.stopSpeaking() },
                                    liveSteps = liveSteps,
                                    revealedStepKeys = revealedStepKeys,
                                )
                            }
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }

            if (state.transcribingAudio) {
                InlineBanner(
                    message = "Transcribing audio attachment…",
                    tone = StatusTone.ACCENT,
                    modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 4.dp),
                )
            }

            state.banner?.let { banner ->
                val isErr = banner.contains("fail", ignoreCase = true) ||
                    banner.contains("not ", ignoreCase = true) ||
                    banner.contains("error", ignoreCase = true) ||
                    banner.contains("configured", ignoreCase = true)
                InlineBanner(
                    message = banner,
                    tone = if (isErr) StatusTone.WARNING else StatusTone.ACCENT,
                    onDismiss = viewModel::dismissBanner,
                    modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 4.dp),
                )
            }

            ChatComposer(
                draft = state.draft,
                attachments = state.pendingAttachments,
                isStreaming = state.isStreaming,
                speaking = state.speaking,
                webSearchEnabled = state.webSearchOn,
                modelLabel = activeModelShort,
                supportsImages = state.activeModel?.supportsImages ?: true,
                transcriptionConfigured = state.transcriptionConfigured,
                isListening = isVoiceListening || isVoiceTranscribing,
                isTranscribing = isVoiceTranscribing,
                voicePartial = voicePartial,
                onDraftChange = viewModel::setDraft,
                onRemoveAttachment = viewModel::removePendingAttachment,
                onSend = viewModel::send,
                onStop = viewModel::stop,
                onStopSpeaking = viewModel::stopSpeaking,
                onToggleWebSearch = viewModel::toggleWebSearch,
                onOpenModelPicker = { showModelPicker = true },
                onAttachmentsPicked = viewModel::addAttachments,
                onToggleMic = {
                    if (isVoiceListening || isVoiceTranscribing) {
                        inlineSpeech.stop()
                        voicePartial = ""
                        isVoiceListening = false
                        isVoiceTranscribing = false
                    } else {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            viewModel.stopSpeaking()
                            voicePartial = ""
                            isVoiceTranscribing = false
                            inlineSpeech.start(state.speechLanguage)
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                onError = viewModel::notify,
            )
        }
    }

    if (showHistorySheet) {
        ChatHistorySheet(
            conversations = state.conversations,
            archivedConversations = state.archivedConversations,
            searchResults = state.searchResults,
            searchQuery = state.searchQuery,
            activeConversationId = state.activeConversationId,
            activeAgentLabel = state.activeAgent.displayName,
            onSearchQueryChange = viewModel::searchConversations,
            onNewChat = viewModel::newChat,
            onOpenConversation = viewModel::openConversation,
            onRename = { renameTarget = it },
            onDelete = { deleteTarget = it },
            onPin = { viewModel.togglePin(it.id) },
            onArchive = { viewModel.archiveConversation(it.id) },
            onUnarchive = { viewModel.unarchiveConversation(it.id) },
            onDismiss = { showHistorySheet = false },
        )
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
        ConfirmSheet(
            title = "Delete chat?",
            detail = "\"${conversation.title}\" and its messages will be removed from this device.",
            confirmLabel = "Delete",
            destructive = true,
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

    state.pendingConfirmation?.let { pending ->
        key(pending.createdAtMs) {
            var confirmed by remember(pending.createdAtMs) { mutableStateOf(false) }
            val remainingMillis = remember(pending.createdAtMs, pending.expiresAtMs) {
                (pending.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
            }
            if (remainingMillis <= 0L) {
                LaunchedEffect(pending.createdAtMs) {
                    viewModel.cancelPendingAction()
                }
            } else {
                val detailText = buildString {
                    if (pending.detail.isNotBlank()) {
                        append(pending.detail)
                        append("\n\n")
                    }
                    append("Haan/Nahi bol sakte ho ya buttons dabao")
                }
                ConfirmSheet(
                    title = pending.promptHinglish,
                    detail = detailText,
                    confirmLabel = "Haan, kar do",
                    cancelLabel = "Nahi",
                    autoCancelMillis = remainingMillis,
                    onDismiss = {
                        if (!confirmed) {
                            viewModel.cancelPendingAction()
                        }
                    },
                    onConfirm = {
                        confirmed = true
                        viewModel.confirmPendingAction()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MinimalEmptyChat(
    providerReady: Boolean,
    recentChats: List<Conversation>,
    onOpenChat: (Long) -> Unit,
    onQuickCommand: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val type = LocalReetuTypography.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(ReetuSpacing.md),
    ) {
        if (!providerReady) {
            InlineBanner(
                message = "No active AI provider. Enable Free AI or add an API key in Settings.",
                tone = StatusTone.WARNING,
                actionLabel = "Settings",
                onAction = onOpenSettings,
            )
        }

        if (recentChats.isNotEmpty()) {
            SectionHeader("Recent chats")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recentChats.forEach { conv ->
                    Surface(
                        onClick = { onOpenChat(conv.id) },
                        shape = RoundedCornerShape(ReetuRadius.md),
                        color = ReetuColors.surface1,
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .sizeIn(minHeight = 56.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = ReetuSpacing.md, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = conv.title,
                                style = type.body,
                                color = ReetuColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = TimeUtils.shortDate(conv.updatedAt),
                                style = type.meta,
                                color = ReetuColors.textSecondary,
                            )
                        }
                    }
                }
            }
        }

        SectionHeader("Start with a quick command")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "Battery status",
                "Read screen",
                "Brightness 40%",
                "Open WhatsApp",
            ).forEach { cmd ->
                QuickChip(
                    label = cmd,
                    onClick = { onQuickCommand(cmd) },
                )
            }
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
    val type = LocalReetuTypography.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        scrimColor = ReetuColors.scrim,
        shape = RoundedCornerShape(topStart = ReetuRadius.xl, topEnd = ReetuRadius.xl),
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ReetuSpacing.lg, vertical = ReetuSpacing.xs),
        ) {
            Text("Choose model", style = type.title, color = ReetuColors.textPrimary)
            Text(
                "Replies use only providers enabled in Settings.",
                style = type.bodySmall,
                color = ReetuColors.textSecondary,
                modifier = Modifier.padding(top = 2.dp, bottom = ReetuSpacing.sm),
            )
            if (models.isEmpty()) {
                Column(modifier = Modifier.padding(vertical = ReetuSpacing.md)) {
                    Text("No model ready.", style = type.body, color = ReetuColors.textPrimary)
                    Text(
                        "Enable Free AI or add a provider key in Settings → AI Models & Memory → AI providers & models.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    TextButton(onClick = onOpenSettings, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Open AI providers", color = ReetuColors.accent)
                    }
                }
            } else {
                models.groupBy { it.providerLabel }.forEach { (provider, providerModels) ->
                    SectionHeader(provider, modifier = Modifier.padding(top = 8.dp))
                    providerModels.forEach { model ->
                        val selected = model.key == activeKey
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = ReetuSpacing.minTouchTarget)
                                .clip(RoundedCornerShape(ReetuRadius.sm))
                                .clickable { onSelect(model.key) }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelect(model.key) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = ReetuColors.accent,
                                    unselectedColor = ReetuColors.textSecondary,
                                ),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    model.label,
                                    style = type.body.copy(
                                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                    ),
                                    color = ReetuColors.textPrimary,
                                )
                                Text(
                                    model.description,
                                    style = type.bodySmall,
                                    color = ReetuColors.textSecondary,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (model.supportsImages) StatusPill("vision", tone = StatusTone.ACCENT)
                                if (model.supportsFiles) StatusPill("docs", tone = StatusTone.NEUTRAL)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(ReetuSpacing.lg))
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
    val type = LocalReetuTypography.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        titleContentColor = ReetuColors.textPrimary,
        title = { Text("Move to project", style = type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (projects.isEmpty()) {
                    Text(
                        "No projects yet.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                } else {
                    if (activeProjectId != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = ReetuSpacing.minTouchTarget)
                                .clip(RoundedCornerShape(ReetuRadius.sm))
                                .clickable { onSelect(null) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("No project", style = type.bodySmall, color = ReetuColors.textPrimary)
                        }
                    }
                    projects.forEach { project ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = ReetuSpacing.minTouchTarget)
                                .clip(RoundedCornerShape(ReetuRadius.sm))
                                .clickable { onSelect(project.id) }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = project.id == activeProjectId,
                                onClick = { onSelect(project.id) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = ReetuColors.accent,
                                    unselectedColor = ReetuColors.textSecondary,
                                ),
                            )
                            Text(
                                project.name,
                                style = type.bodySmall,
                                color = ReetuColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenProjects) { Text("Manage projects", color = ReetuColors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ReetuColors.textSecondary) }
        },
    )
}

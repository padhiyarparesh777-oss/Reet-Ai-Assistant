package com.reet.reetu2.vm

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.ActionGate
import com.reet.reetu2.ai.ChatEngine
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.ConfirmIntent
import com.reet.reetu2.ai.GateDecision
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.PendingConfirmation
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.ai.ToolPermission
import com.reet.reetu2.ai.TranscriptionOutcome
import com.reet.reetu2.core.ActionStep
import com.reet.reetu2.core.ActionStepStatus
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.AttachmentKind
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.core.LibraryItem
import com.reet.reetu2.core.LibraryKind
import com.reet.reetu2.core.Message
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.Role
import com.reet.reetu2.core.SearchProviderType
import com.reet.reetu2.data.ChatRepository
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.phone.PhoneExecutionResult
import com.reet.reetu2.phone.ReetAccessibilityService
import com.reet.reetu2.util.FileIngest
import com.reet.reetu2.util.Notifier
import com.reet.reetu2.util.ShareUtils
import com.reet.reetu2.voice.TtsPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatUiState(
    val conversations: List<Conversation> = emptyList(),
    val archivedConversations: List<Conversation> = emptyList(),
    val searchResults: List<Conversation> = emptyList(),
    val searchQuery: String = "",
    val activeConversationId: Long? = null,
    val activeTitle: String = "",
    val activeAssistantId: Long? = null,
    val activeProjectId: Long? = null,
    val activeProjectName: String = "",
    val projects: List<Project> = emptyList(),
    val messages: List<Message> = emptyList(),
    val draft: String = "",
    val pendingAttachments: List<com.reet.reetu2.core.Attachment> = emptyList(),
    val isStreaming: Boolean = false,
    val streamingMessageId: Long? = null,
    val speaking: Boolean = false,
    val models: List<ModelSpec> = emptyList(),
    val activeModelKey: String = ModelCatalog.DEFAULT_GROQ_MODEL_KEY,
    val webSearchOn: Boolean = false,
    val transcriptionConfigured: Boolean = false,
    val transcribingAudio: Boolean = false,
    val speechLanguage: String = "en-IN",
    val userName: String = "",
    val banner: String? = null,
    // Reetu2.0 brain additions (additive for UI lane):
    val currentActionSteps: List<ActionStep> = emptyList(),
    val messageActionSteps: Map<Long, List<ActionStep>> = emptyMap(),
    val pendingConfirmation: PendingConfirmation? = null,
    val reetuStyle: ReetuStyle = ReetuStyle.WARM,
    val lastProviderLabel: String = "",
) {
    val isEmptyChat: Boolean get() = messages.isEmpty()
    val activeModel: ModelSpec? get() = ModelCatalog.resolveActive(models, activeModelKey)
}

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var streamingJob: Job? = null
    private var requestInFlight = false
    private var settings: AppSettings = AppSettings()

    private var ttsPlayer: TtsPlayer? = null

    private fun tts(): TtsPlayer = ttsPlayer ?: TtsPlayer(app).apply {
        onSpeakingChanged = { speaking -> _state.update { it.copy(speaking = speaking) } }
        onError = { message -> _state.update { it.copy(banner = message) } }
    }.also { ttsPlayer = it }

    init {
        viewModelScope.launch {
            app.ensureReetMemoriesSeeded()
            withContext(Dispatchers.IO) { app.providerRepository.ensureDefaults() }
            settings = app.settingsRepository.current()
            val transcriptionReady = withContext(Dispatchers.IO) {
                app.audioTranscriber.isConfigured(settings)
            }
            _state.update {
                it.copy(
                    activeModelKey = settings.activeModelKey,
                    webSearchOn = settings.webSearchEnabled,
                    transcriptionConfigured = transcriptionReady,
                    speechLanguage = settings.speechLanguage,
                    userName = settings.userName,
                    reetuStyle = settings.reetuStyle,
                )
            }
            refreshConversations()
            refreshModels()
        }
    }

    // -- conversation list ------------------------------------------------

    fun refreshConversations() {
        viewModelScope.launch {
            val all = withContext(Dispatchers.IO) {
                app.chatRepository.conversations(includeArchived = true)
            }
            val projects = withContext(Dispatchers.IO) { app.projectRepository.list() }
            val list = all.filterNot { it.archived }
            val archived = all.filter { it.archived }
            val active = _state.value.activeConversationId
            if (active != null && all.none { it.id == active }) {
                newChat()
            }
            val currentProjectName = _state.value.activeProjectId?.let { pid ->
                projects.firstOrNull { it.id == pid }?.name
            }.orEmpty()
            _state.update {
                it.copy(
                    conversations = list,
                    archivedConversations = archived,
                    projects = projects,
                    activeProjectName = currentProjectName,
                )
            }
        }
    }

    fun refreshFromSettings() {
        viewModelScope.launch {
            settings = app.settingsRepository.current()
            val transcriptionReady = withContext(Dispatchers.IO) {
                app.audioTranscriber.isConfigured(settings)
            }
            _state.update {
                it.copy(
                    activeModelKey = settings.activeModelKey,
                    webSearchOn = settings.webSearchEnabled,
                    transcriptionConfigured = transcriptionReady,
                    speechLanguage = settings.speechLanguage,
                    userName = settings.userName,
                    reetuStyle = settings.reetuStyle,
                )
            }
            refreshModels()
        }
    }

    fun refreshModels() {
        viewModelScope.launch {
            val models = withContext(Dispatchers.IO) { app.chatEngine.availableModels(settings) }
            _state.update { it.copy(models = models) }
        }
    }

    fun searchConversations(query: String) {
        _state.update { it.copy(searchQuery = query) }
        viewModelScope.launch {
            val results = if (query.isBlank()) {
                emptyList()
            } else {
                withContext(Dispatchers.IO) { app.chatRepository.search(query) }
            }
            _state.update { it.copy(searchResults = results) }
        }
    }

    // -- conversation actions ---------------------------------------------

    fun newChat() {
        stop()
        stopSpeaking()
        _state.update {
            it.copy(
                activeConversationId = null,
                activeTitle = "",
                activeAssistantId = null,
                activeProjectId = null,
                activeProjectName = "",
                messages = emptyList(),
                draft = "",
                pendingAttachments = emptyList(),
                banner = null,
                currentActionSteps = emptyList(),
                messageActionSteps = emptyMap(),
                pendingConfirmation = null,
                lastProviderLabel = "",
            )
        }
    }

    fun startInProject(projectId: Long) {
        stop()
        stopSpeaking()
        viewModelScope.launch {
            val project = withContext(Dispatchers.IO) { app.projectRepository.get(projectId) }
            _state.update {
                it.copy(
                    activeConversationId = null,
                    activeTitle = "",
                    activeAssistantId = null,
                    activeProjectId = project?.id,
                    activeProjectName = project?.name.orEmpty(),
                    messages = emptyList(),
                    draft = "",
                    pendingAttachments = emptyList(),
                    banner = null,
                    currentActionSteps = emptyList(),
                    messageActionSteps = emptyMap(),
                    pendingConfirmation = null,
                    lastProviderLabel = "",
                )
            }
        }
    }

    fun assignProject(projectId: Long?) {
        val conversationId = _state.value.activeConversationId
        viewModelScope.launch {
            val project = if (projectId != null) {
                withContext(Dispatchers.IO) { app.projectRepository.get(projectId) }
            } else {
                null
            }
            if (conversationId != null) {
                withContext(Dispatchers.IO) { app.chatRepository.setProject(conversationId, project?.id) }
                refreshConversations()
            }
            _state.update {
                it.copy(
                    activeProjectId = project?.id,
                    activeProjectName = project?.name.orEmpty(),
                    banner = if (project != null) "Added to project \"${project.name}\"." else "Removed from project.",
                )
            }
        }
    }

    fun openConversation(id: Long) {
        stop()
        stopSpeaking()
        viewModelScope.launch {
            val conversation = withContext(Dispatchers.IO) { app.chatRepository.conversation(id) }
            val messages = withContext(Dispatchers.IO) { app.chatRepository.messages(id) }
            val project = conversation?.projectId?.let { pid ->
                withContext(Dispatchers.IO) { app.projectRepository.get(pid) }
            }
            val stepsMap = messages
                .filter { it.actionSteps.isNotEmpty() }
                .associate { it.id to it.actionSteps }
            _state.update {
                it.copy(
                    activeConversationId = id,
                    activeTitle = conversation?.title.orEmpty(),
                    activeAssistantId = conversation?.assistantId,
                    activeProjectId = project?.id,
                    activeProjectName = project?.name.orEmpty(),
                    messages = messages,
                    draft = "",
                    pendingAttachments = emptyList(),
                    banner = null,
                    currentActionSteps = messages.lastOrNull()?.actionSteps.orEmpty(),
                    messageActionSteps = stepsMap,
                    pendingConfirmation = null,
                )
            }
        }
    }

    fun renameConversation(id: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.chatRepository.rename(id, clean) }
            if (_state.value.activeConversationId == id) {
                _state.update { it.copy(activeTitle = clean) }
            }
            refreshConversations()
        }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.chatRepository.delete(id) }
            if (_state.value.activeConversationId == id) newChat()
            refreshConversations()
        }
    }

    fun togglePin(id: Long) {
        viewModelScope.launch {
            val conversation = _state.value.conversations.firstOrNull { it.id == id } ?: return@launch
            withContext(Dispatchers.IO) { app.chatRepository.setPinned(id, !conversation.pinned) }
            refreshConversations()
        }
    }

    fun archiveConversation(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.chatRepository.setArchived(id, true) }
            if (_state.value.activeConversationId == id) newChat()
            refreshConversations()
        }
    }

    fun unarchiveConversation(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.chatRepository.setArchived(id, false) }
            refreshConversations()
        }
    }

    fun startWithAssistant(assistantId: Long, assistantName: String) {
        viewModelScope.launch {
            val current = app.settingsRepository.current()
            val id = withContext(Dispatchers.IO) {
                app.chatRepository.createConversation(
                    title = "Chat with $assistantName",
                    assistantId = assistantId,
                    modelKey = current.activeModelKey,
                )
            }
            refreshConversations()
            openConversation(id)
        }
    }

    // -- composing --------------------------------------------------------

    fun setDraft(text: String) = _state.update { it.copy(draft = text) }

    fun addAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val currentSettings = app.settingsRepository.current()
            val inspected = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching { FileIngest.inspect(app, uri) }.getOrNull()
                }
            }
            if (inspected.isEmpty()) {
                _state.update { it.copy(banner = "Could not read the selected file.") }
                return@launch
            }
            val activeModel = _state.value.activeModel
            val supportsImages = activeModel?.supportsImages ?: true
            val rejectedImages = if (!supportsImages) inspected.count { it.kind == AttachmentKind.IMAGE } else 0
            val accepted = if (!supportsImages) {
                inspected.filterNot { it.kind == AttachmentKind.IMAGE }
            } else {
                inspected
            }
            if (accepted.isEmpty()) {
                _state.update {
                    it.copy(
                        banner = "${activeModel?.label ?: "Selected model"} does not support images. Switch to a vision model first.",
                    )
                }
                return@launch
            }
            val imageWarning = if (rejectedImages > 0) {
                "${activeModel?.label ?: "Selected model"} does not support images; skipped $rejectedImages image(s)."
            } else {
                null
            }
            _state.update {
                it.copy(
                    pendingAttachments = it.pendingAttachments + accepted,
                    banner = imageWarning ?: it.banner,
                )
            }
            withContext(Dispatchers.IO) {
                accepted.forEach { attachment ->
                    app.libraryRepository.add(
                        LibraryItem(
                            kind = when (attachment.kind) {
                                AttachmentKind.IMAGE -> LibraryKind.IMAGE
                                AttachmentKind.AUDIO -> LibraryKind.AUDIO
                                AttachmentKind.PDF, AttachmentKind.DOCUMENT,
                                AttachmentKind.SPREADSHEET, AttachmentKind.TEXT,
                                -> LibraryKind.DOCUMENT
                                AttachmentKind.VIDEO, AttachmentKind.OTHER -> LibraryKind.FILE
                            },
                            title = attachment.name,
                            uri = attachment.uri,
                            mime = attachment.mime,
                            sizeBytes = attachment.sizeBytes,
                            conversationId = _state.value.activeConversationId,
                            textPreview = attachment.extractedText.take(200),
                        ),
                    )
                }
            }

            val audioItems = accepted.filter { it.kind == AttachmentKind.AUDIO }
            if (audioItems.isNotEmpty()) {
                val configured = withContext(Dispatchers.IO) { app.audioTranscriber.isConfigured(currentSettings) }
                if (!configured) {
                    _state.update {
                        it.copy(
                            banner = "Audio attached. Configure transcription in Settings → Voice to transcribe automatically.",
                        )
                    }
                } else {
                    _state.update { it.copy(transcribingAudio = true) }
                    try {
                        for (audio in audioItems) {
                            when (val outcome = app.audioTranscriber.transcribe(app, currentSettings, audio)) {
                                is TranscriptionOutcome.Success -> {
                                    _state.update { current ->
                                        current.copy(
                                            pendingAttachments = current.pendingAttachments.map { item ->
                                                if (item.uri == audio.uri) item.copy(extractedText = outcome.text)
                                                else item
                                            },
                                            banner = "Transcribed ${audio.name}.",
                                        )
                                    }
                                }
                                is TranscriptionOutcome.NotConfigured ->
                                    _state.update { it.copy(banner = outcome.message) }
                                is TranscriptionOutcome.Failure ->
                                    _state.update { it.copy(banner = outcome.message) }
                            }
                        }
                    } finally {
                        _state.update { it.copy(transcribingAudio = false) }
                    }
                }
            }
        }
    }

    fun removeAttachment(attachmentId: Long) {
        _state.update {
            it.copy(pendingAttachments = it.pendingAttachments.filterNot { a -> a.id == attachmentId })
        }
    }

    fun removePendingAttachment(index: Int) {
        _state.update { current ->
            val list = current.pendingAttachments.toMutableList()
            if (index in list.indices) list.removeAt(index)
            current.copy(pendingAttachments = list)
        }
    }

    fun selectModel(key: String) {
        viewModelScope.launch {
            app.settingsRepository.update { it.copy(activeModelKey = key) }
            settings = settings.copy(activeModelKey = key)
            _state.update { it.copy(activeModelKey = key) }
            val conversationId = _state.value.activeConversationId
            if (conversationId != null) {
                withContext(Dispatchers.IO) { app.chatRepository.setModel(conversationId, key) }
            }
        }
    }

    fun toggleWebSearch() {
        viewModelScope.launch {
            val next = !_state.value.webSearchOn
            app.settingsRepository.update { it.copy(webSearchEnabled = next) }
            settings = settings.copy(webSearchEnabled = next)
            val banner = if (next && settings.searchProvider == SearchProviderType.NONE) {
                "Web search is on, but no search provider is configured. Add a Tavily or Brave key in Settings → Web & Image."
            } else {
                null
            }
            _state.update { it.copy(webSearchOn = next, banner = banner ?: it.banner) }
        }
    }

    // -- T2 confirmation actions (for ConfirmSheet / inline UI / voice) ---

    fun confirmPendingAction() {
        val pending = _state.value.pendingConfirmation ?: return
        if (requestInFlight || _state.value.isStreaming) return
        stopSpeaking()
        launchRequest {
            settings = app.settingsRepository.current()
            val conversationId = pending.conversationId.takeIf { it > 0L }
                ?: ensureActiveConversation(pending.detail.ifBlank { "Action confirmation" }, settings)
            _state.update { it.copy(pendingConfirmation = null) }
            executeApprovedAction(
                conversationId = conversationId,
                call = pending.call,
                currentSettings = settings,
                speakOverride = pending.speakAfter,
            )
        }
    }

    fun cancelPendingAction() {
        val pending = _state.value.pendingConfirmation ?: return
        stopSpeaking()
        viewModelScope.launch {
            settings = app.settingsRepository.current()
            val conversationId = pending.conversationId.takeIf { it > 0L }
                ?: _state.value.activeConversationId
            _state.update { it.copy(pendingConfirmation = null) }
            if (conversationId != null) {
                val msg = Message(
                    conversationId = conversationId,
                    role = Role.ASSISTANT,
                    content = "Theek hai, cancel kar diya.",
                    modelLabel = phoneModelLabel(settings),
                )
                val id = withContext(Dispatchers.IO) { app.chatRepository.addMessage(msg) }
                _state.update { it.copy(messages = it.messages + msg.copy(id = id)) }
            }
            if (settings.autoPlayResponses || (pending.speakAfter && settings.speakInlineVoiceReplies)) {
                speakText("Theek hai, cancel kar diya.", settings)
            }
        }
    }

    // -- sending ----------------------------------------------------------

    fun send() = sendInternal(speakOverride = false)

    fun sendVoiceCommand(transcript: String) {
        val clean = transcript.trim()
        if (clean.isEmpty()) return
        setDraft(clean)
        sendInternal(speakOverride = true)
    }

    private fun sendInternal(speakOverride: Boolean) {
        val snapshot = _state.value
        if (snapshot.isStreaming || requestInFlight) return
        val text = snapshot.draft.trim()
        if (text.isEmpty() && snapshot.pendingAttachments.isEmpty()) return

        stopSpeaking()

        if (snapshot.pendingAttachments.any { it.kind == AttachmentKind.IMAGE } &&
            snapshot.activeModel?.supportsImages == false
        ) {
            _state.update {
                it.copy(
                    banner = "${snapshot.activeModel?.label ?: "Selected model"} does not support images. " +
                        "Switch to a vision model or remove the image.",
                )
            }
            return
        }

        launchRequest {
            app.ensureReetMemoriesSeeded()
            settings = app.settingsRepository.current()
            val conversationId = ensureActiveConversation(text, settings)

            val userMessage = Message(
                conversationId = conversationId,
                role = Role.USER,
                content = text,
                attachments = snapshot.pendingAttachments,
            )
            val insertedId = withContext(Dispatchers.IO) { app.chatRepository.addMessage(userMessage) }
            val stored = userMessage.copy(id = insertedId)
            _state.update {
                it.copy(
                    messages = it.messages + stored,
                    draft = "",
                    pendingAttachments = emptyList(),
                    banner = null,
                    currentActionSteps = emptyList(),
                )
            }

            // 1. Check active T2 confirmation first.
            val pending = _state.value.pendingConfirmation
            if (pending != null && snapshot.pendingAttachments.isEmpty()) {
                val intent = ActionGate.classifyConfirmation(text)
                if (ActionGate.isExpired(pending)) {
                    _state.update { it.copy(pendingConfirmation = null) }
                    if (intent != ConfirmIntent.UNRELATED) {
                        val expiredReply = "Confirmation time khatam ho gaya. Command dobara bolo."
                        appendAssistantOutcomeMessage(
                            conversationId = conversationId,
                            content = expiredReply,
                            modelLabel = phoneModelLabel(settings),
                            isError = false,
                            steps = emptyList(),
                            speakTextIfEnabled = expiredReply,
                            currentSettings = settings,
                            speakOverride = speakOverride,
                        )
                        return@launchRequest
                    }
                    // Expired + unrelated -> treat as new command below.
                } else {
                    when (intent) {
                        ConfirmIntent.APPROVE -> {
                            _state.update { it.copy(pendingConfirmation = null) }
                            executeApprovedAction(
                                conversationId = conversationId,
                                call = pending.call,
                                currentSettings = settings,
                                speakOverride = speakOverride || pending.speakAfter,
                            )
                            return@launchRequest
                        }
                        ConfirmIntent.REJECT -> {
                            _state.update { it.copy(pendingConfirmation = null) }
                            val cancelledText = "Theek hai, cancel kar diya."
                            appendAssistantOutcomeMessage(
                                conversationId = conversationId,
                                content = cancelledText,
                                modelLabel = phoneModelLabel(settings),
                                isError = false,
                                steps = emptyList(),
                                speakTextIfEnabled = cancelledText,
                                currentSettings = settings,
                                speakOverride = speakOverride || pending.speakAfter,
                            )
                            return@launchRequest
                        }
                        ConfirmIntent.UNRELATED -> {
                            _state.update { it.copy(pendingConfirmation = null) }
                        }
                    }
                }
            }

            // 2. Capture lasting personal facts mentioned in chat (no romance).
            if (settings.autoSaveMemories && text.isNotBlank()) {
                captureUserMemories(text, settings)
            }

            // 3. Deterministic fast-path (works offline even if every AI provider fails).
            val directAction = if (
                settings.phoneControlEnabled &&
                settings.autoExecuteActions &&
                snapshot.pendingAttachments.isEmpty()
            ) {
                PhoneActionProtocol.matchDirectCommand(text)
            } else {
                null
            }
            if (directAction != null) {
                handleDirectPhoneCommand(conversationId, directAction, settings, speakOverride)
                return@launchRequest
            }

            // 4. Multi-step LLM tool loop / chat stream.
            generateReply(conversationId, _state.value.messages, settings, speakOverride)
        }
    }

    private suspend fun ensureActiveConversation(seedTitle: String, currentSettings: AppSettings): Long {
        val snapshot = _state.value
        val existingId = snapshot.activeConversationId
        if (existingId != null) return existingId

        val title = if (seedTitle.isNotBlank()) {
            ChatRepository.deriveTitle(seedTitle)
        } else {
            "New chat"
        }
        val newId = withContext(Dispatchers.IO) {
            app.chatRepository.createConversation(
                title = title,
                assistantId = snapshot.activeAssistantId,
                modelKey = currentSettings.activeModelKey,
                projectId = snapshot.activeProjectId,
            )
        }
        _state.update {
            it.copy(
                activeConversationId = newId,
                activeTitle = title,
                activeAssistantId = snapshot.activeAssistantId,
            )
        }
        refreshConversations()
        return newId
    }

    private suspend fun handleDirectPhoneCommand(
        conversationId: Long,
        action: PhoneActionCall,
        currentSettings: AppSettings,
        speakOverride: Boolean,
    ) {
        when (
            val decision = ActionGate.evaluate(
                call = action,
                confirmTimeoutMs = ActionGate.DEFAULT_CHAT_TIMEOUT_MS,
            )
        ) {
            is GateDecision.Refuse -> {
                val step = ActionStep(
                    id = action.id.ifBlank { "fast_${System.currentTimeMillis()}" },
                    tool = action.tool,
                    title = ToolCatalog.titleFor(action.tool),
                    ok = false,
                    message = decision.reason,
                    status = ActionStepStatus.FAILED,
                    argsSummary = formatArgsSummary(action.args),
                )
                appendAssistantOutcomeMessage(
                    conversationId = conversationId,
                    content = decision.reason,
                    modelLabel = phoneModelLabel(currentSettings),
                    isError = true,
                    steps = listOf(step),
                    speakTextIfEnabled = decision.reason,
                    currentSettings = currentSettings,
                    speakOverride = speakOverride,
                )
            }

            is GateDecision.RequireConfirmation -> {
                val pending = PendingConfirmation(
                    call = decision.call,
                    promptHinglish = decision.promptHinglish,
                    detail = decision.detail,
                    createdAtMs = System.currentTimeMillis(),
                    expiresAtMs = decision.expiresAtMs,
                    conversationId = conversationId,
                    speakAfter = speakOverride,
                )
                val step = ActionStep(
                    id = action.id.ifBlank { "confirm_${System.currentTimeMillis()}" },
                    tool = action.tool,
                    title = ToolCatalog.titleFor(action.tool),
                    ok = false,
                    message = decision.promptHinglish,
                    status = ActionStepStatus.WARNING,
                    argsSummary = formatArgsSummary(action.args),
                )
                _state.update { it.copy(pendingConfirmation = pending) }
                appendAssistantOutcomeMessage(
                    conversationId = conversationId,
                    content = decision.promptHinglish,
                    modelLabel = phoneModelLabel(currentSettings),
                    isError = false,
                    steps = listOf(step),
                    speakTextIfEnabled = decision.promptHinglish,
                    currentSettings = currentSettings,
                    speakOverride = speakOverride,
                )
            }

            is GateDecision.Allow -> {
                executeApprovedAction(
                    conversationId = conversationId,
                    call = decision.call,
                    currentSettings = currentSettings,
                    speakOverride = speakOverride,
                )
            }
        }
    }

    private suspend fun executeApprovedAction(
        conversationId: Long,
        call: PhoneActionCall,
        currentSettings: AppSettings,
        speakOverride: Boolean,
    ) {
        val started = SystemClock.elapsedRealtime()
        val result = PhoneControlManager.execute(app, call, currentSettings)
        val durationMs = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
        val step = toActionStep(call, result, durationMs)
        appendAssistantOutcomeMessage(
            conversationId = conversationId,
            content = result.message,
            modelLabel = phoneModelLabel(currentSettings),
            isError = !result.ok,
            steps = listOf(step),
            speakTextIfEnabled = result.message,
            currentSettings = currentSettings,
            speakOverride = speakOverride,
        )
    }

    private suspend fun appendAssistantOutcomeMessage(
        conversationId: Long,
        content: String,
        modelLabel: String,
        isError: Boolean,
        steps: List<ActionStep>,
        speakTextIfEnabled: String,
        currentSettings: AppSettings,
        speakOverride: Boolean,
    ) {
        val msg = Message(
            conversationId = conversationId,
            role = Role.ASSISTANT,
            content = content,
            modelLabel = modelLabel,
            isError = isError,
            actionSteps = steps,
        )
        val msgId = withContext(Dispatchers.IO) { app.chatRepository.addMessage(msg) }
        val saved = msg.copy(id = msgId)
        _state.update { state ->
            state.copy(
                messages = state.messages + saved,
                currentActionSteps = steps,
                messageActionSteps = if (steps.isEmpty()) {
                    state.messageActionSteps
                } else {
                    state.messageActionSteps + (msgId to steps)
                },
                lastProviderLabel = modelLabel,
            )
        }
        refreshConversations()
        if (currentSettings.autoPlayResponses || (speakOverride && currentSettings.speakInlineVoiceReplies)) {
            speakText(conciseSpokenText(speakTextIfEnabled), currentSettings)
        }
    }

    private fun launchRequest(block: suspend () -> Unit) {
        if (requestInFlight) return
        requestInFlight = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                requestInFlight = false
            }
        }
    }

    private fun generateReply(
        conversationId: Long,
        history: List<Message>,
        currentSettings: AppSettings,
        speakOverride: Boolean = false,
    ) {
        streamingJob = viewModelScope.launch {
            val placeholder = Message(conversationId = conversationId, role = Role.ASSISTANT, content = "")
            val placeholderId = withContext(Dispatchers.IO) { app.chatRepository.addMessage(placeholder) }
            _state.update { current ->
                current.copy(
                    messages = current.messages + placeholder.copy(id = placeholderId),
                    isStreaming = true,
                    streamingMessageId = placeholderId,
                    currentActionSteps = emptyList(),
                )
            }

            val baseTurns = buildTurns(history)
            val assistant = _state.value.activeAssistantId?.let { id ->
                withContext(Dispatchers.IO) { app.assistantRepository.get(id) }
            }
            val project = _state.value.activeProjectId?.let { id ->
                withContext(Dispatchers.IO) { app.projectRepository.get(id) }
            }
            val projectFiles = project?.let {
                withContext(Dispatchers.IO) { app.projectRepository.files(it.id) }
            }.orEmpty()
            val memories = withContext(Dispatchers.IO) { app.memoryRepository.list() }
            val perms = PermissionHub.snapshot(app)
            val grantedSet = toToolPermissions(perms)
            val permsSummary =
                "Accessibility=${if (perms.accessibilityOn) "ON" else "OFF"}, " +
                    "DeviceAdmin=${if (perms.deviceAdminOn) "ON" else "OFF"}, " +
                    "WriteSettings=${if (perms.writeSettingsGranted) "ON" else "OFF"}, " +
                    "DndAccess=${if (perms.dndAccessGranted) "ON" else "OFF"}, " +
                    "Camera=${if (perms.cameraGranted) "ON" else "OFF"}, " +
                    "Contacts=${if (perms.contactsGranted) "ON" else "OFF"}, " +
                    "CallPhone=${if (perms.callPhoneGranted) "ON" else "OFF"}, " +
                    "Notifications=${if (perms.notificationsGranted) "ON" else "OFF"}"

            val workingTurns = baseTurns.toMutableList()
            val allActionOutcomes = mutableListOf<PhoneExecutionResult>()
            val allActionSteps = mutableListOf<ActionStep>()
            val savedMemoryFacts = mutableListOf<String>()
            // Cap multi-step agent rounds strictly at 6 per spec.
            val maxRounds = if (currentSettings.phoneControlEnabled && currentSettings.multiStepAgent) {
                currentSettings.phoneAgentMaxSteps.coerceIn(1, 6)
            } else {
                1
            }

            var finalResult: ChatEngine.Result? = null
            var latestVisibleText = ""
            var pendingFromLoop: PendingConfirmation? = null

            for (stepIndex in 0 until maxRounds) {
                val screenSnapshot = if (stepIndex > 0 && ReetAccessibilityService.isEnabled()) {
                    ReetAccessibilityService.readCurrentScreen()
                } else {
                    ""
                }

                val buffer = StringBuilder()
                var lastFlush = 0L
                val result = app.chatEngine.reply(
                    turns = workingTurns,
                    assistant = assistant,
                    settings = currentSettings,
                    project = project,
                    projectFiles = projectFiles,
                    memories = memories,
                    phonePermissionsSummary = permsSummary,
                    screenContext = screenSnapshot,
                    grantedPermissions = grantedSet,
                ) { chunk ->
                    buffer.append(chunk)
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastFlush >= 60L) {
                        lastFlush = now
                        val cleanPreview = PhoneActionProtocol.stripControlTagsForDisplay(buffer.toString())
                        _state.update { current ->
                            current.copy(
                                messages = current.messages.map {
                                    if (it.id == placeholderId) it.copy(content = cleanPreview) else it
                                },
                            )
                        }
                    }
                }
                finalResult = result
                if (!result.ok) break

                val (noMemText, aiMemories) = MemoryEngine.extractAiMemoryTags(result.text)
                if (currentSettings.autoSaveMemories && aiMemories.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        aiMemories.forEach { fact ->
                            if (!MemoryEngine.isSensitiveSecret(fact)) {
                                app.memoryRepository.saveFact(fact = fact, source = "ai")
                            }
                        }
                    }
                    savedMemoryFacts.addAll(aiMemories)
                }

                val (cleanVisible, actionCalls) = PhoneActionProtocol.extractActionTags(noMemText)
                latestVisibleText = cleanVisible

                val canExecute = currentSettings.phoneControlEnabled &&
                    currentSettings.allowAiPhoneActions &&
                    currentSettings.autoExecuteActions &&
                    actionCalls.isNotEmpty()
                if (!canExecute) break

                val roundOutcomes = mutableListOf<PhoneExecutionResult>()
                var hardStopOnFailure = false

                for (call in actionCalls) {
                    when (
                        val decision = ActionGate.evaluate(
                            call = call,
                            confirmTimeoutMs = ActionGate.DEFAULT_CHAT_TIMEOUT_MS,
                        )
                    ) {
                        is GateDecision.Refuse -> {
                            val outcome = PhoneExecutionResult(
                                tool = call.tool,
                                ok = false,
                                message = decision.reason,
                            )
                            roundOutcomes.add(outcome)
                            allActionOutcomes.add(outcome)
                            allActionSteps.add(toActionStep(call, outcome, 0L))
                            hardStopOnFailure = true
                            break
                        }

                        is GateDecision.RequireConfirmation -> {
                            pendingFromLoop = PendingConfirmation(
                                call = decision.call,
                                promptHinglish = decision.promptHinglish,
                                detail = decision.detail,
                                createdAtMs = System.currentTimeMillis(),
                                expiresAtMs = decision.expiresAtMs,
                                conversationId = conversationId,
                                speakAfter = speakOverride,
                            )
                            val step = ActionStep(
                                id = call.id.ifBlank { "confirm_${allActionSteps.size + 1}" },
                                tool = call.tool,
                                title = ToolCatalog.titleFor(call.tool),
                                ok = false,
                                message = decision.promptHinglish,
                                status = ActionStepStatus.WARNING,
                                argsSummary = formatArgsSummary(call.args),
                            )
                            allActionSteps.add(step)
                            _state.update {
                                it.copy(
                                    pendingConfirmation = pendingFromLoop,
                                    currentActionSteps = allActionSteps.toList(),
                                )
                            }
                            hardStopOnFailure = true
                            break
                        }

                        is GateDecision.Allow -> {
                            val started = SystemClock.elapsedRealtime()
                            val outcome = PhoneControlManager.execute(app, decision.call, currentSettings)
                            val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
                            roundOutcomes.add(outcome)
                            allActionOutcomes.add(outcome)
                            allActionSteps.add(toActionStep(decision.call, outcome, elapsed))
                            _state.update { it.copy(currentActionSteps = allActionSteps.toList()) }

                            if (!outcome.ok) {
                                // Stop immediately if permission missing, guided panel opened, or non-UI error.
                                if (outcome.missingPermission != null ||
                                    outcome.guided ||
                                    outcome.tool !in setOf("tap_text", "tap_node", "read_screen")
                                ) {
                                    hardStopOnFailure = true
                                }
                                break
                            }
                            if (outcome.needsObservation) delay(450L)
                        }
                    }
                }

                if (pendingFromLoop != null || hardStopOnFailure) break

                val lastUserPrompt = history.lastOrNull { it.role == Role.USER }?.content.orEmpty()
                val explicitObserve = roundOutcomes.any { it.ok && it.tool in setOf("read_screen", "list_apps", "wait") }
                val chainedUiStep = ReetAccessibilityService.isEnabled() &&
                    PhoneActionProtocol.looksMultiStepPrompt(lastUserPrompt) &&
                    roundOutcomes.any { it.ok && it.needsObservation }
                val retryableUiFail = ReetAccessibilityService.isEnabled() &&
                    roundOutcomes.any { !it.ok && it.tool in setOf("tap_text", "tap_node") }
                val needsFollowUp = currentSettings.multiStepAgent &&
                    stepIndex + 1 < maxRounds &&
                    (explicitObserve || chainedUiStep || retryableUiFail)
                if (!needsFollowUp) break
                if (!explicitObserve) delay(650L)

                workingTurns.add(ChatTurn(role = "assistant", text = cleanVisible.ifBlank { "Checking device..." }))
                val feedback = buildString {
                    appendLine("Device tool execution output:")
                    roundOutcomes.forEach { r ->
                        appendLine("- ${r.tool} (ok=${r.ok}): ${r.message}")
                    }
                    if (ReetAccessibilityService.isEnabled()) {
                        appendLine("\nUpdated screen:")
                        appendLine(ReetAccessibilityService.readCurrentScreen())
                    }
                    appendLine(
                        "Continue with the next action tag ONLY if more steps remain; " +
                            "if a tool failed (ok=false) and cannot be retried, report the failure honestly without claiming success.",
                    )
                }
                workingTurns.add(ChatTurn(role = "user", text = feedback))
            }

            if (savedMemoryFacts.isNotEmpty() && currentSettings.cloudSyncEnabled) {
                syncMemoriesInBackground(currentSettings)
            }

            val resolvedResult = finalResult
            val cleanedReplyText = PhoneActionProtocol.stripControlTagsForDisplay(latestVisibleText)
            val lastOutcome = allActionOutcomes.lastOrNull()
            val actionFailed = lastOutcome != null && !lastOutcome.ok

            val assembledBody = when {
                pendingFromLoop != null -> pendingFromLoop.promptHinglish
                resolvedResult?.ok == true -> {
                    val baseText = when {
                        lastOutcome != null && actionFailed -> lastOutcome.message
                        lastOutcome != null && cleanedReplyText.isBlank() -> lastOutcome.message
                        else -> cleanedReplyText
                    }
                    if (resolvedResult.sources.isNotEmpty()) {
                        appendSources(baseText, resolvedResult.sources)
                    } else {
                        baseText
                    }
                }
                allActionOutcomes.isNotEmpty() -> buildString {
                    lastOutcome?.let { appendLine(it.message) }
                    append(resolvedResult?.error?.ifBlank { null } ?: ProviderChain.ALL_FAILED_HINGLISH_ERROR)
                }.trim()
                else -> resolvedResult?.error?.ifBlank { null } ?: ProviderChain.ALL_FAILED_HINGLISH_ERROR
            }.ifBlank { "Done." }

            val ok = (resolvedResult?.ok == true && !actionFailed) || pendingFromLoop != null
            val modelLabel = resolvedResult?.modelLabel.orEmpty()
            val searchNote = resolvedResult?.searchNote.orEmpty()

            withContext(Dispatchers.IO) {
                app.chatRepository.updateMessageResult(
                    id = placeholderId,
                    content = assembledBody,
                    modelLabel = modelLabel,
                    isError = !ok,
                    actionSteps = allActionSteps,
                )
            }
            _state.update { current ->
                current.copy(
                    messages = current.messages.map {
                        if (it.id == placeholderId) {
                            it.copy(
                                content = assembledBody,
                                modelLabel = modelLabel,
                                isError = !ok,
                                actionSteps = allActionSteps,
                            )
                        } else {
                            it
                        }
                    },
                    isStreaming = false,
                    streamingMessageId = null,
                    currentActionSteps = allActionSteps,
                    messageActionSteps = if (allActionSteps.isEmpty()) {
                        current.messageActionSteps
                    } else {
                        current.messageActionSteps + (placeholderId to allActionSteps)
                    },
                    lastProviderLabel = modelLabel,
                    banner = searchNote.ifBlank { null } ?: current.banner,
                )
            }

            if (_state.value.activeTitle.startsWith("New chat") || _state.value.activeTitle == "New chat") {
                val firstUser = history.firstOrNull { it.role == Role.USER }
                if (firstUser != null) {
                    val title = ChatRepository.deriveTitle(firstUser.content)
                    withContext(Dispatchers.IO) { app.chatRepository.rename(conversationId, title) }
                    _state.update { it.copy(activeTitle = title) }
                    refreshConversations()
                }
            }

            val spokenSummary = when {
                pendingFromLoop != null -> pendingFromLoop.promptHinglish
                allActionOutcomes.isNotEmpty() -> conciseSpokenText(allActionOutcomes.last().message)
                resolvedResult?.ok == true -> conciseSpokenText(cleanedReplyText)
                else -> conciseSpokenText(assembledBody)
            }

            if (ok && currentSettings.notificationsEnabled) {
                Notifier.replyReady(
                    app,
                    _state.value.activeTitle.ifBlank { "Reetu2.0" },
                    spokenSummary,
                )
            }

            if (currentSettings.autoPlayResponses || (speakOverride && currentSettings.speakInlineVoiceReplies)) {
                speakText(spokenSummary, currentSettings)
            }
        }
    }

    private fun toToolPermissions(perms: PermissionSnapshot): Set<ToolPermission> = buildSet {
        add(ToolPermission.NONE)
        if (perms.accessibilityOn) add(ToolPermission.ACCESSIBILITY)
        if (perms.writeSettingsGranted) add(ToolPermission.WRITE_SETTINGS)
        if (perms.dndAccessGranted) add(ToolPermission.DND_ACCESS)
        if (perms.deviceAdminOn) add(ToolPermission.DEVICE_ADMIN)
        if (perms.cameraGranted) add(ToolPermission.CAMERA)
        if (perms.contactsGranted) add(ToolPermission.CONTACTS)
        if (perms.callPhoneGranted) add(ToolPermission.CALL_PHONE)
        if (perms.notificationsGranted) add(ToolPermission.NOTIFICATIONS)
    }

    private fun toActionStep(
        call: PhoneActionCall,
        result: PhoneExecutionResult,
        durationMs: Long,
    ): ActionStep {
        val status = when {
            result.ok -> ActionStepStatus.SUCCESS
            result.guided -> ActionStepStatus.WARNING
            else -> ActionStepStatus.FAILED
        }
        return ActionStep(
            id = call.id.ifBlank { "${call.tool}_${System.currentTimeMillis()}" },
            tool = result.tool,
            title = result.title,
            ok = result.ok,
            message = result.message,
            timestamp = System.currentTimeMillis(),
            status = status,
            durationMs = durationMs,
            valuePreview = result.message.take(64),
            argsSummary = formatArgsSummary(call.args),
        )
    }

    private fun formatArgsSummary(args: Map<String, String>): String =
        args.entries.filter { it.value.isNotBlank() }
            .joinToString(", ") { "${it.key}=${it.value.take(32)}" }

    private fun phoneModelLabel(currentSettings: AppSettings): String =
        if (currentSettings.reetuStyle == ReetuStyle.JARVIS) "Reetu · Jarvis" else "Reetu · Phone Control"

    /** Limits spoken replies to <= 25 words / 1-2 short sentences (outcome-first). */
    private fun conciseSpokenText(raw: String, maxWords: Int = 25): String {
        val clean = PhoneActionProtocol.stripControlTagsForDisplay(raw)
            .replace(Regex("""[*_`#>|~]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (clean.isEmpty()) return ""
        val words = clean.split(" ").filter { it.isNotBlank() }
        if (words.size <= maxWords) return clean
        return words.take(maxWords).joinToString(" ").trimEnd('.', ',', ';') + "."
    }

    private suspend fun captureUserMemories(userText: String, currentSettings: AppSettings) {
        val extracted = MemoryEngine.extractMemories(userText)
        if (extracted.isEmpty()) return
        withContext(Dispatchers.IO) {
            extracted.forEach { (fact, category) ->
                if (!MemoryEngine.isSensitiveSecret(fact)) {
                    app.memoryRepository.saveFact(fact = fact, category = category, source = "auto")
                }
            }
        }
        if (currentSettings.cloudSyncEnabled) {
            syncMemoriesInBackground(currentSettings)
        }
    }

    private fun syncMemoriesInBackground(currentSettings: AppSettings) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                app.cloudMemorySync.syncMemories(currentSettings)
                app.settingsRepository.update { it.copy(lastCloudSyncAt = System.currentTimeMillis()) }
            }
        }
    }

    fun stop() {
        val streamingId = _state.value.streamingMessageId
        streamingJob?.cancel()
        streamingJob = null
        if (streamingId != null) {
            val current = _state.value.messages.firstOrNull { it.id == streamingId }
            val text = current?.content?.ifBlank { "(stopped)" } ?: "(stopped)"
            val saved = Message(
                id = streamingId,
                conversationId = _state.value.activeConversationId ?: 0L,
                role = Role.ASSISTANT,
                content = text,
            )
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { app.chatRepository.updateMessageContent(saved.id, saved.content) }
            }
            _state.update { state ->
                state.copy(
                    isStreaming = false,
                    streamingMessageId = null,
                    messages = state.messages.map {
                        if (it.id == streamingId) it.copy(content = text) else it
                    },
                )
            }
        } else {
            _state.update { it.copy(isStreaming = false) }
        }
    }

    fun regenerate(messageId: Long) {
        val snapshot = _state.value
        if (snapshot.isStreaming || requestInFlight) return
        val conversationId = snapshot.activeConversationId ?: return
        val index = snapshot.messages.indexOfFirst { it.id == messageId }
        if (index < 0) return
        val target = snapshot.messages[index]
        launchRequest {
            if (target.role == Role.USER) {
                val remaining = snapshot.messages.take(index + 1)
                withContext(Dispatchers.IO) { app.chatRepository.truncateFrom(conversationId, messageId + 1) }
                _state.update { it.copy(messages = remaining, isStreaming = false, streamingMessageId = null) }
                val current = app.settingsRepository.current()
                generateReply(conversationId, remaining, current)
            } else {
                val remaining = snapshot.messages.take(index)
                withContext(Dispatchers.IO) { app.chatRepository.truncateFrom(conversationId, messageId) }
                _state.update { it.copy(messages = remaining, isStreaming = false, streamingMessageId = null) }
                if (remaining.isEmpty()) return@launchRequest
                val current = app.settingsRepository.current()
                generateReply(conversationId, remaining, current)
            }
        }
    }

    fun editUserMessage(message: Message, newText: String) {
        val snapshot = _state.value
        if (snapshot.isStreaming || requestInFlight) return
        val conversationId = snapshot.activeConversationId ?: return
        val index = snapshot.messages.indexOfFirst { it.id == message.id }
        if (index < 0) return
        val clean = newText.trim()
        if (clean.isEmpty()) return
        launchRequest {
            withContext(Dispatchers.IO) {
                app.chatRepository.updateMessageContent(message.id, clean)
                app.chatRepository.truncateFrom(conversationId, message.id + 1)
            }
            val updated = snapshot.messages.take(index) + message.copy(content = clean)
            _state.update { it.copy(messages = updated) }
            val current = app.settingsRepository.current()
            generateReply(conversationId, updated, current)
        }
    }

    fun deleteMessage(message: Message) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.chatRepository.deleteMessage(message.id) }
            _state.update { state ->
                state.copy(
                    messages = state.messages.filterNot { it.id == message.id },
                    messageActionSteps = state.messageActionSteps - message.id,
                )
            }
        }
    }

    fun setFeedback(message: Message, value: Int) {
        val next = if (message.feedback == value) 0 else value
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.chatRepository.setFeedback(message.id, next) }
            _state.update { state ->
                state.copy(
                    messages = state.messages.map {
                        if (it.id == message.id) it.copy(feedback = next) else it
                    },
                )
            }
        }
    }

    // -- voice ------------------------------------------------------------

    fun speakMessage(message: Message) {
        viewModelScope.launch {
            val current = app.settingsRepository.current()
            speakText(message.content, current)
        }
    }

    private fun speakText(text: String, current: AppSettings) {
        if (text.isBlank()) return
        tts().speak(text, current, app.providerRepository.elevenLabsKey())
    }

    fun stopSpeaking() {
        ttsPlayer?.pauseOrStop()
    }

    // -- export & share ---------------------------------------------------

    fun shareConversation() {
        val conversationId = _state.value.activeConversationId ?: return
        viewModelScope.launch {
            val title = _state.value.activeTitle.ifBlank { "Reetu2.0 chat" }
            val text = withContext(Dispatchers.IO) { app.chatRepository.exportAsText(conversationId) }
            ShareUtils.shareText(app, title, text)
        }
    }

    fun exportConversation(asPdf: Boolean) {
        val conversationId = _state.value.activeConversationId ?: return
        viewModelScope.launch {
            val title = _state.value.activeTitle.ifBlank { "Reetu2.0 chat" }
            val text = withContext(Dispatchers.IO) { app.chatRepository.exportAsText(conversationId) }
            val file = withContext(Dispatchers.IO) {
                if (asPdf) ShareUtils.exportPdf(app, title, text) else ShareUtils.exportTxt(app, title, text)
            }
            _state.update {
                it.copy(banner = "Exported ${file.name}. Choose where to send it.")
            }
            ShareUtils.shareFile(app, file, if (asPdf) "application/pdf" else "text/plain", title)
        }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }

    fun notify(message: String) = _state.update { it.copy(banner = message) }

    override fun onCleared() {
        ttsPlayer?.shutdown()
        streamingJob?.cancel()
        super.onCleared()
    }

    // -- helpers ----------------------------------------------------------

    private suspend fun buildTurns(history: List<Message>): List<ChatTurn> = withContext(Dispatchers.IO) {
        history
            .filter { it.content.isNotBlank() || it.attachments.isNotEmpty() }
            .filterNot { it.isError }
            .takeLast(20)
            .map { message ->
                val text = buildString {
                    append(message.content)
                    message.attachments.forEach { attachment ->
                        if (attachment.extractedText.isNotBlank()) {
                            val header = if (attachment.kind == AttachmentKind.AUDIO) {
                                "[Audio transcript: ${attachment.name}]"
                            } else {
                                "[Attached file: ${attachment.name}]"
                            }
                            append("\n\n$header\n")
                            append(attachment.extractedText.take(8000))
                        } else if (attachment.kind == AttachmentKind.AUDIO) {
                            append("\n\n[Audio file attached: ${attachment.name}. ")
                            append("Audio transcription is not configured; ")
                            append("configure it in Settings → Voice or describe what matters from it.]")
                        } else if (attachment.kind == AttachmentKind.VIDEO) {
                            append("\n\n[Video file attached: ${attachment.name}. ")
                            append("Video understanding is not enabled in this build; ")
                            append("describe the clip or attach key frames as images.]")
                        }
                    }
                }
                val images = message.attachments
                    .filter { it.kind == AttachmentKind.IMAGE }
                    .mapNotNull { runCatching { FileIngest.toDataUri(app, it) }.getOrNull() }
                ChatTurn(
                    role = if (message.role == Role.USER) "user" else "assistant",
                    text = text,
                    imageDataUris = images,
                )
            }
    }

    private fun appendSources(text: String, sources: List<com.reet.reetu2.core.SearchResult>): String =
        buildString {
            append(text.trimEnd())
            append("\n\n**Sources**\n")
            sources.forEachIndexed { index, source ->
                append("${index + 1}. [${source.title}](${source.url})\n")
            }
        }
}

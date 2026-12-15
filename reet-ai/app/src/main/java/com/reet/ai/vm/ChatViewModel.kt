package com.reet.ai.vm

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.ai.ReetApp
import com.reet.ai.ai.ChatTurn
import com.reet.ai.ai.ModelCatalog
import com.reet.ai.core.AppSettings
import com.reet.ai.core.AttachmentKind
import com.reet.ai.core.Conversation
import com.reet.ai.core.LibraryItem
import com.reet.ai.core.LibraryKind
import com.reet.ai.core.Message
import com.reet.ai.core.ModelSpec
import com.reet.ai.core.Role
import com.reet.ai.data.ChatRepository
import com.reet.ai.util.FileIngest
import com.reet.ai.util.Notifier
import com.reet.ai.util.ShareUtils
import com.reet.ai.voice.TtsPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    val messages: List<Message> = emptyList(),
    val draft: String = "",
    val pendingAttachments: List<com.reet.ai.core.Attachment> = emptyList(),
    val isStreaming: Boolean = false,
    val streamingMessageId: Long? = null,
    val speaking: Boolean = false,
    val models: List<ModelSpec> = emptyList(),
    val activeModelKey: String = "",
    val webSearchOn: Boolean = false,
    val userName: String = "",
    val banner: String? = null,
) {
    val isEmptyChat: Boolean get() = messages.isEmpty()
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
            settings = app.settingsRepository.current()
            _state.update {
                it.copy(
                    activeModelKey = settings.activeModelKey,
                    webSearchOn = settings.webSearchEnabled,
                    userName = settings.userName,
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
            val list = all.filterNot { it.archived }
            val archived = all.filter { it.archived }
            val active = _state.value.activeConversationId
            if (active != null && all.none { it.id == active }) {
                // The open chat no longer exists (deleted, or local data was cleared).
                newChat()
            }
            _state.update { it.copy(conversations = list, archivedConversations = archived) }
        }
    }

    fun refreshFromSettings() {
        viewModelScope.launch {
            settings = app.settingsRepository.current()
            _state.update {
                it.copy(
                    activeModelKey = settings.activeModelKey,
                    webSearchOn = settings.webSearchEnabled,
                    userName = settings.userName,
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
        _state.update {
            it.copy(
                activeConversationId = null,
                activeTitle = "",
                activeAssistantId = null,
                messages = emptyList(),
                draft = "",
                pendingAttachments = emptyList(),
                banner = null,
            )
        }
    }

    fun openConversation(id: Long) {
        stop()
        viewModelScope.launch {
            val conversation = withContext(Dispatchers.IO) { app.chatRepository.conversation(id) }
            val messages = withContext(Dispatchers.IO) { app.chatRepository.messages(id) }
            _state.update {
                it.copy(
                    activeConversationId = id,
                    activeTitle = conversation?.title.orEmpty(),
                    activeAssistantId = conversation?.assistantId,
                    messages = messages,
                    draft = "",
                    pendingAttachments = emptyList(),
                    banner = null,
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
            val inspected = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching { FileIngest.inspect(app, uri) }.getOrNull()
                }
            }
            if (inspected.isEmpty()) {
                _state.update { it.copy(banner = "Could not read the selected file.") }
                return@launch
            }
            _state.update { it.copy(pendingAttachments = it.pendingAttachments + inspected) }
            withContext(Dispatchers.IO) {
                inspected.forEach { attachment ->
                    app.libraryRepository.add(
                        LibraryItem(
                            kind = when (attachment.kind) {
                                AttachmentKind.IMAGE -> LibraryKind.IMAGE
                                AttachmentKind.AUDIO -> LibraryKind.AUDIO
                                AttachmentKind.PDF, AttachmentKind.DOCUMENT,
                                AttachmentKind.SPREADSHEET, AttachmentKind.TEXT,
                                -> LibraryKind.DOCUMENT
                                AttachmentKind.OTHER -> LibraryKind.FILE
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
            val banner = if (next && settings.searchProvider == com.reet.ai.core.SearchProviderType.NONE) {
                "Web search is on, but no search provider is configured. Add a Tavily or Brave key in Settings → Web & Image."
            } else {
                null
            }
            _state.update { it.copy(webSearchOn = next, banner = banner ?: it.banner) }
        }
    }

    // -- sending ----------------------------------------------------------

    fun send() {
        val snapshot = _state.value
        if (snapshot.isStreaming || requestInFlight) return
        val text = snapshot.draft.trim()
        if (text.isEmpty() && snapshot.pendingAttachments.isEmpty()) return

        launchRequest {
            settings = app.settingsRepository.current()
            val existingId = snapshot.activeConversationId
            val conversationId: Long
            if (existingId != null) {
                conversationId = existingId
            } else {
                val title = if (text.isNotBlank()) {
                    ChatRepository.deriveTitle(text)
                } else {
                    "New chat"
                }
                val newId = withContext(Dispatchers.IO) {
                    app.chatRepository.createConversation(title, snapshot.activeAssistantId, settings.activeModelKey)
                }
                conversationId = newId
                _state.update {
                    it.copy(
                        activeConversationId = newId,
                        activeTitle = title,
                        activeAssistantId = snapshot.activeAssistantId,
                    )
                }
                refreshConversations()
            }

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
                )
            }
            generateReply(conversationId, _state.value.messages, settings)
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

    private fun generateReply(conversationId: Long, history: List<Message>, currentSettings: AppSettings) {
        streamingJob = viewModelScope.launch {
            val placeholder = Message(conversationId = conversationId, role = Role.ASSISTANT, content = "")
            val placeholderId = withContext(Dispatchers.IO) { app.chatRepository.addMessage(placeholder) }
            _state.update { current ->
                current.copy(
                    messages = current.messages + placeholder.copy(id = placeholderId),
                    isStreaming = true,
                    streamingMessageId = placeholderId,
                )
            }

            val turns = buildTurns(history)
            val assistant = _state.value.activeAssistantId?.let { id ->
                withContext(Dispatchers.IO) { app.assistantRepository.get(id) }
            }

            val buffer = StringBuilder()
            var lastFlush = 0L
            val result = app.chatEngine.reply(turns, assistant, currentSettings) { chunk ->
                buffer.append(chunk)
                val now = SystemClock.elapsedRealtime()
                if (now - lastFlush >= 60L) {
                    lastFlush = now
                    val snapshot = buffer.toString()
                    _state.update { current ->
                        current.copy(
                            messages = current.messages.map {
                                if (it.id == placeholderId) it.copy(content = snapshot) else it
                            },
                        )
                    }
                }
            }

            val withSources = if (result.ok && result.sources.isNotEmpty()) {
                appendSources(result.text, result.sources)
            } else {
                result.text
            }
            val finalText = if (result.ok) withSources else result.error.ifBlank { "Something went wrong." }

            withContext(Dispatchers.IO) {
                app.chatRepository.updateMessageResult(
                    placeholderId,
                    finalText,
                    result.modelLabel,
                    !result.ok,
                )
            }
            _state.update { current ->
                current.copy(
                    messages = current.messages.map {
                        if (it.id == placeholderId) {
                            it.copy(
                                content = finalText,
                                modelLabel = result.modelLabel,
                                isError = !result.ok,
                            )
                        } else {
                            it
                        }
                    },
                    isStreaming = false,
                    streamingMessageId = null,
                    banner = result.searchNote.ifBlank { null } ?: current.banner,
                )
            }

            // Auto title from the first exchange.
            if (_state.value.activeTitle.startsWith("New chat") || _state.value.activeTitle == "New chat") {
                val firstUser = history.firstOrNull { it.role == Role.USER }
                if (firstUser != null) {
                    val title = ChatRepository.deriveTitle(firstUser.content)
                    withContext(Dispatchers.IO) { app.chatRepository.rename(conversationId, title) }
                    _state.update { it.copy(activeTitle = title) }
                    refreshConversations()
                }
            }

            if (result.ok && currentSettings.notificationsEnabled) {
                Notifier.replyReady(
                    app,
                    _state.value.activeTitle.ifBlank { "Reet AI" },
                    result.text,
                )
            }

            if (result.ok && currentSettings.autoPlayResponses) {
                speakText(result.text, currentSettings)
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
                // Keep the user prompt, drop everything after it, then answer again.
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
                state.copy(messages = state.messages.filterNot { it.id == message.id })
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
        tts().speak(text, current.voiceSpeed, current.speechLanguage)
    }

    fun stopSpeaking() {
        ttsPlayer?.pauseOrStop()
    }

    // -- export & share ---------------------------------------------------

    fun shareConversation() {
        val conversationId = _state.value.activeConversationId ?: return
        viewModelScope.launch {
            val title = _state.value.activeTitle.ifBlank { "Reet AI chat" }
            val text = withContext(Dispatchers.IO) { app.chatRepository.exportAsText(conversationId) }
            ShareUtils.shareText(app, title, text)
        }
    }

    fun exportConversation(asPdf: Boolean) {
        val conversationId = _state.value.activeConversationId ?: return
        viewModelScope.launch {
            val title = _state.value.activeTitle.ifBlank { "Reet AI chat" }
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
                            append("\n\n[Attached file: ${attachment.name}]\n")
                            append(attachment.extractedText.take(8000))
                        } else if (attachment.kind == AttachmentKind.AUDIO) {
                            append("\n\n[Audio file attached: ${attachment.name}. ")
                            append("Audio transcription is not enabled in this build; ")
                            append("describe or type what matters from it.]")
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

    private fun appendSources(text: String, sources: List<com.reet.ai.core.SearchResult>): String =
        buildString {
            append(text.trimEnd())
            append("\n\n**Sources**\n")
            sources.forEachIndexed { index, source ->
                append("${index + 1}. [${source.title}](${source.url})\n")
            }
        }
}

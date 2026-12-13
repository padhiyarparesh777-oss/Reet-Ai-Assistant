package com.reet.assistant.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.data.ChatSession
import com.reet.assistant.data.MemoryEngine
import com.reet.assistant.data.MemoryEntry
import com.reet.assistant.data.MemoryItem
import com.reet.assistant.data.PersonaPreset
import com.reet.assistant.data.ReetDatabase
import com.reet.assistant.data.TrainingExporter
import com.reet.assistant.engine.CloudHybridClient
import com.reet.assistant.engine.GeminiTurnResult
import com.reet.assistant.engine.VoiceHelper
import com.reet.assistant.plugins.InstagramPlugin
import com.reet.assistant.plugins.PendingPluginAction
import com.reet.assistant.plugins.PhoneControlPlugin
import com.reet.assistant.plugins.PluginRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class AttachedDocument(
    val name: String,
    val excerpt: String,
    val originalBytes: Long,
)

private data class PendingTurnContext(
    val sessionId: Long,
    val assistantMsgId: Long,
    val startedAt: Long,
    val result: GeminiTurnResult.NeedsConfirmation,
)

data class ReetUiState(
    val sessions: List<ChatSession> = emptyList(),
    val currentSessionId: Long = 0L,
    val messages: List<ChatMessage> = emptyList(),
    val memories: List<MemoryItem> = emptyList(),
    val isGenerating: Boolean = false,
    val speakingMessageId: Long? = null,
    val attachedDoc: AttachedDocument? = null,
    val pendingAction: PendingPluginAction? = null,
    val statusBanner: String? = null,
    val geminiApiKey: String = "",
    val geminiModel: String = AppPreferences.DEFAULT_GEMINI_MODEL,
    val systemPrompt: String = AppPreferences.DEFAULT_SYSTEM_PROMPT,
    val enablePhonePlugin: Boolean = true,
    val enableInstagramPlugin: Boolean = true,
    val instagramAccountId: String = "",
    val instagramAccessToken: String = "",
    val trainingPairsCount: Int = 0,
) {
    val isGeminiReady: Boolean
        get() = geminiApiKey.isNotBlank()
}

class ReetViewModel(application: Application) : AndroidViewModel(application) {
    private val db = ReetDatabase(application)
    private val prefs = AppPreferences(application)
    private val voiceHelper = VoiceHelper(application) { isSpeaking ->
        if (!isSpeaking) {
            _uiState.update { it.copy(speakingMessageId = null) }
        }
    }

    private val _uiState = MutableStateFlow(ReetUiState())
    val uiState: StateFlow<ReetUiState> = _uiState.asStateFlow()

    private var generationJob: Job? = null
    private var pendingTurnContext: PendingTurnContext? = null

    init {
        viewModelScope.launch {
            loadInitialData()
        }
    }

    private suspend fun loadInitialData() = withContext(Dispatchers.IO) {
        var sessions = db.listSessions()
        if (sessions.isEmpty()) {
            db.createSession("Reet Chat")
            sessions = db.listSessions()
        }
        val activeId = sessions.first().id
        val messages = db.getMessages(activeId)
        val memories = db.listMemories()
        val pairsCount = db.getTrainingPairs().size

        _uiState.update {
            it.copy(
                sessions = sessions,
                currentSessionId = activeId,
                messages = messages,
                memories = memories,
                geminiApiKey = prefs.geminiApiKey,
                geminiModel = prefs.geminiModel,
                systemPrompt = prefs.systemPrompt,
                enablePhonePlugin = prefs.enablePhonePlugin,
                enableInstagramPlugin = prefs.enableInstagramPlugin,
                instagramAccountId = prefs.instagramAccountId,
                instagramAccessToken = prefs.instagramAccessToken,
                trainingPairsCount = pairsCount,
            )
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun startNewChat() {
        if (_uiState.value.isGenerating) return
        pendingTurnContext = null
        viewModelScope.launch {
            val newId = withContext(Dispatchers.IO) { db.createSession("New Chat") }
            val sessions = withContext(Dispatchers.IO) { db.listSessions() }
            _uiState.update {
                it.copy(
                    sessions = sessions,
                    currentSessionId = newId,
                    messages = emptyList(),
                    pendingAction = null,
                )
            }
        }
    }

    fun selectSession(sessionId: Long) {
        if (_uiState.value.isGenerating || sessionId == _uiState.value.currentSessionId) return
        pendingTurnContext = null
        viewModelScope.launch {
            val msgs = withContext(Dispatchers.IO) { db.getMessages(sessionId) }
            _uiState.update {
                it.copy(currentSessionId = sessionId, messages = msgs, pendingAction = null)
            }
        }
    }

    fun togglePinSession(sessionId: Long, currentlyPinned: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.togglePinSession(sessionId, !currentlyPinned) }
            val sessions = withContext(Dispatchers.IO) { db.listSessions() }
            _uiState.update { it.copy(sessions = sessions) }
        }
    }

    fun renameSession(sessionId: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.updateSessionTitle(sessionId, clean) }
            val sessions = withContext(Dispatchers.IO) { db.listSessions() }
            _uiState.update { it.copy(sessions = sessions) }
        }
    }

    fun deleteSession(sessionId: Long) {
        if (_uiState.value.isGenerating) return
        pendingTurnContext = null
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.deleteSession(sessionId)
                if (db.listSessions().isEmpty()) {
                    db.createSession("New Chat")
                }
            }
            loadInitialData()
        }
    }

    fun attachTextFile(uri: Uri) {
        viewModelScope.launch {
            try {
                val doc = withContext(Dispatchers.IO) { readAttachedTextDocument(uri) }
                _uiState.update {
                    it.copy(
                        attachedDoc = doc,
                        statusBanner = "Attached ${doc.name} for Q&A.",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(statusBanner = e.message ?: "Unable to read attached file.")
                }
            }
        }
    }

    fun clearAttachment() {
        _uiState.update { it.copy(attachedDoc = null) }
    }

    private fun readAttachedTextDocument(uri: Uri): AttachedDocument {
        val resolver = getApplication<Application>().contentResolver
        var fileName = "attachment.txt"
        var fileSize = 0L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    fileName = cursor.getString(0) ?: fileName
                    fileSize = cursor.getLong(1)
                }
            }

        if (fileName.endsWith(".pdf", ignoreCase = true)) {
            throw IllegalArgumentException(
                "Scanned/binary PDF direct text extraction is not supported yet — attach .txt, .md, .csv, .json, or code files."
            )
        }

        val bytes = resolver.openInputStream(uri)?.use { input ->
            val maxRead = 32 * 1024
            val buffer = ByteArray(maxRead)
            val read = input.read(buffer)
            if (read <= 0) ByteArray(0) else buffer.copyOf(read)
        } ?: throw IllegalStateException("Could not open selected file.")

        val text = bytes.toString(Charsets.UTF_8).trim()
        if (text.isEmpty()) {
            throw IllegalArgumentException("Selected file is empty.")
        }
        return AttachedDocument(
            name = fileName,
            excerpt = text.take(4000),
            originalBytes = if (fileSize > 0) fileSize else bytes.size.toLong(),
        )
    }

    fun activateGeminiKey(apiKey: String) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Please paste a valid Gemini API key.") }
            return
        }
        prefs.geminiApiKey = clean
        _uiState.update {
            it.copy(
                geminiApiKey = clean,
                statusBanner = "Gemini AI & Plugins activated! Ask Reet anything.",
            )
        }
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val attached = _uiState.value.attachedDoc
        if ((text.isEmpty() && attached == null) || _uiState.value.isGenerating) return

        val displayUserText = if (attached != null) {
            val promptPart = text.ifEmpty { "Summarize and explain this file." }
            "[File: ${attached.name}]\n$promptPart"
        } else {
            text
        }
        val modelUserPrompt = if (attached != null) {
            val promptPart = text.ifEmpty { "Summarize and explain this file." }
            "Attached file (${attached.name}):\n```\n${attached.excerpt}\n```\n\nUser request: $promptPart"
        } else {
            text
        }
        _uiState.update { it.copy(attachedDoc = null) }

        executePromptTurn(
            displayUserText = displayUserText,
            modelUserText = modelUserPrompt,
            addUserMessageToDb = true,
        )
    }

    fun regenerateLastReply() {
        if (_uiState.value.isGenerating) return
        val msgs = _uiState.value.messages
        val lastMsg = msgs.lastOrNull() ?: return
        if (lastMsg.role != "assistant") return
        val userMsg = msgs.dropLast(1).lastOrNull { it.role == "user" } ?: return

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.deleteMessage(lastMsg.id)
            }
            val updated = withContext(Dispatchers.IO) { db.getMessages(_uiState.value.currentSessionId) }
            _uiState.update { it.copy(messages = updated) }
            executePromptTurn(
                displayUserText = userMsg.content,
                modelUserText = userMsg.content,
                addUserMessageToDb = false,
            )
        }
    }

    private fun executePromptTurn(
        displayUserText: String,
        modelUserText: String,
        addUserMessageToDb: Boolean,
    ) {
        val stateSnapshot = _uiState.value
        if (stateSnapshot.geminiApiKey.isBlank()) {
            _uiState.update {
                it.copy(statusBanner = "Get a free Gemini API key and paste it to activate Reet.")
            }
            return
        }

        generationJob = viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            val sessionId = stateSnapshot.currentSessionId
            val isFirstMessage = stateSnapshot.messages.isEmpty()
            val historyBeforeSend = if (addUserMessageToDb) {
                stateSnapshot.messages
            } else {
                stateSnapshot.messages.dropLast(1)
            }

            val newlyLearned = mutableListOf<String>()
            val relevantMemories = withContext(Dispatchers.IO) {
                if (addUserMessageToDb) {
                    db.addMessage(sessionId, "user", displayUserText)
                    if (isFirstMessage) {
                        db.updateSessionTitle(sessionId, displayUserText)
                    }
                    val extracted = MemoryEngine.extractMemories(displayUserText)
                    for (fact in extracted) {
                        val saved = db.saveMemory(fact, MemoryEngine.extractKeywords(fact), "auto")
                        if (saved) newlyLearned.add(fact)
                    }
                }
                val allMems = db.listMemories()
                val entries = allMems.map { MemoryEntry(it.id, it.fact, it.keywords, it.createdAt) }
                MemoryEngine.retrieveRelevant(modelUserText, entries, limit = 6)
            }

            val assistantMsgId = withContext(Dispatchers.IO) {
                db.addMessage(sessionId, "assistant", "")
            }

            val refreshedMemories = withContext(Dispatchers.IO) { db.listMemories() }
            val refreshedSessions = withContext(Dispatchers.IO) { db.listSessions() }
            val updatedMessages = withContext(Dispatchers.IO) { db.getMessages(sessionId) }

            val learnedBanner = if (newlyLearned.isNotEmpty()) {
                "Memory saved: ${newlyLearned.first()}"
            } else {
                null
            }

            _uiState.update {
                it.copy(
                    sessions = refreshedSessions,
                    messages = updatedMessages,
                    memories = refreshedMemories,
                    isGenerating = true,
                    pendingAction = null,
                    statusBanner = learnedBanner,
                )
            }

            val activeTools = PluginRegistry.activeTools(
                enablePhone = stateSnapshot.enablePhonePlugin,
                enableInstagram = stateSnapshot.enableInstagramPlugin,
            )
            val memoryContext = MemoryEngine.formatMemoryContext(relevantMemories)

            try {
                val turnResult = CloudHybridClient.generateWithPlugins(
                    context = getApplication(),
                    prefs = prefs,
                    apiKey = stateSnapshot.geminiApiKey,
                    modelName = stateSnapshot.geminiModel,
                    systemPrompt = stateSnapshot.systemPrompt,
                    history = historyBeforeSend,
                    memoryContext = memoryContext,
                    userMessage = modelUserText,
                    activeTools = activeTools,
                )
                handleTurnResult(sessionId, assistantMsgId, startedAt, stateSnapshot.geminiModel, turnResult)
            } catch (_: CancellationException) {
                finishAssistantMessage(sessionId, assistantMsgId, "(Stopped)", "Stopped")
            } catch (e: Exception) {
                val errText = "Gemini error: ${e.message ?: "Request failed"}"
                finishAssistantMessage(sessionId, assistantMsgId, errText, "Error")
            }
        }
    }

    fun resolvePendingAction(approved: Boolean) {
        val pendingCtx = pendingTurnContext ?: return
        pendingTurnContext = null
        val stateSnapshot = _uiState.value

        generationJob = viewModelScope.launch {
            _uiState.update { it.copy(pendingAction = null, isGenerating = true) }
            val activeTools = PluginRegistry.activeTools(
                enablePhone = stateSnapshot.enablePhonePlugin,
                enableInstagram = stateSnapshot.enableInstagramPlugin,
            )
            try {
                val nextResult = CloudHybridClient.resumeAfterConfirmation(
                    context = getApplication(),
                    prefs = prefs,
                    apiKey = stateSnapshot.geminiApiKey,
                    modelName = stateSnapshot.geminiModel,
                    systemPrompt = stateSnapshot.systemPrompt,
                    savedContents = pendingCtx.result.savedContents,
                    pendingAction = pendingCtx.result.pendingAction,
                    approved = approved,
                    activeTools = activeTools,
                    toolsUsedSoFar = pendingCtx.result.toolsUsedSoFar,
                )
                handleTurnResult(
                    pendingCtx.sessionId,
                    pendingCtx.assistantMsgId,
                    pendingCtx.startedAt,
                    stateSnapshot.geminiModel,
                    nextResult,
                )
            } catch (_: CancellationException) {
                finishAssistantMessage(pendingCtx.sessionId, pendingCtx.assistantMsgId, "(Stopped)", "Stopped")
            } catch (e: Exception) {
                finishAssistantMessage(
                    pendingCtx.sessionId,
                    pendingCtx.assistantMsgId,
                    "Plugin error: ${e.message ?: "Failed"}",
                    "Error",
                )
            }
        }
    }

    private suspend fun handleTurnResult(
        sessionId: Long,
        assistantMsgId: Long,
        startedAt: Long,
        geminiModel: String,
        result: GeminiTurnResult,
    ) {
        when (result) {
            is GeminiTurnResult.FinalText -> {
                val sec = (System.currentTimeMillis() - startedAt) / 1000.0
                val toolsSuffix = if (result.toolsUsed.isNotEmpty()) {
                    " • ${result.toolsUsed.distinct().joinToString(", ")}"
                } else {
                    ""
                }
                finishAssistantMessage(
                    sessionId = sessionId,
                    messageId = assistantMsgId,
                    content = result.text,
                    meta = "%.1fs • %s%s".format(sec, geminiModel, toolsSuffix),
                )
            }
            is GeminiTurnResult.NeedsConfirmation -> {
                pendingTurnContext = PendingTurnContext(
                    sessionId = sessionId,
                    assistantMsgId = assistantMsgId,
                    startedAt = startedAt,
                    result = result,
                )
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        pendingAction = result.pendingAction,
                    )
                }
            }
        }
    }

    private suspend fun finishAssistantMessage(
        sessionId: Long,
        messageId: Long,
        content: String,
        meta: String,
    ) {
        val clean = content.trim()
        val latest = withContext(NonCancellable + Dispatchers.IO) {
            db.updateMessageContent(messageId, clean, meta)
            db.getMessages(sessionId)
        }
        _uiState.update {
            it.copy(messages = latest, isGenerating = false, pendingAction = null)
        }
    }

    fun stopGenerating() {
        generationJob?.cancel()
        pendingTurnContext = null
        _uiState.update { it.copy(isGenerating = false, pendingAction = null) }
    }

    fun toggleSpeakMessage(message: ChatMessage) {
        if (_uiState.value.speakingMessageId == message.id) {
            voiceHelper.stop()
            _uiState.update { it.copy(speakingMessageId = null) }
        } else {
            _uiState.update { it.copy(speakingMessageId = message.id) }
            voiceHelper.speak(message.content)
        }
    }

    fun runQuickPhoneAction(actionKey: String) {
        try {
            val result = when (actionKey) {
                "flash_on" -> PhoneControlPlugin.toggleFlashlight(getApplication(), true)
                "flash_off" -> PhoneControlPlugin.toggleFlashlight(getApplication(), false)
                "wifi" -> PhoneControlPlugin.openSettingsPanel(getApplication(), "wifi")
                "instagram" -> PhoneControlPlugin.openApp(getApplication(), "instagram")
                else -> "Unknown test action"
            }
            _uiState.update { it.copy(statusBanner = result) }
        } catch (e: Exception) {
            _uiState.update { it.copy(statusBanner = e.message ?: "Action failed.") }
        }
    }

    fun savePluginSettings(
        enablePhone: Boolean,
        enableInstagram: Boolean,
        igAccountId: String,
        igAccessToken: String,
    ) {
        prefs.enablePhonePlugin = enablePhone
        prefs.enableInstagramPlugin = enableInstagram
        prefs.instagramAccountId = igAccountId.trim()
        prefs.instagramAccessToken = igAccessToken.trim()

        _uiState.update {
            it.copy(
                enablePhonePlugin = prefs.enablePhonePlugin,
                enableInstagramPlugin = prefs.enableInstagramPlugin,
                instagramAccountId = prefs.instagramAccountId,
                instagramAccessToken = prefs.instagramAccessToken,
                statusBanner = "Plugin settings saved!",
            )
        }
    }

    fun testInstagramConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(statusBanner = "Testing Instagram Graph API connection...") }
            try {
                val raw = InstagramPlugin.getProfile(
                    prefs.instagramAccountId,
                    prefs.instagramAccessToken,
                )
                val obj = JSONObject(raw)
                val user = obj.optString("username", "unknown")
                val followers = obj.optInt("followers_count", 0)
                _uiState.update {
                    it.copy(statusBanner = "Connected IG @$user ($followers followers)!")
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(statusBanner = e.message ?: "Instagram connection failed.")
                }
            }
        }
    }

    fun addManualMemory(fact: String) {
        val clean = fact.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                db.saveMemory(clean, MemoryEngine.extractKeywords(clean), "manual")
            }
            val memories = withContext(Dispatchers.IO) { db.listMemories() }
            _uiState.update {
                it.copy(
                    memories = memories,
                    statusBanner = if (saved) "Memory added." else "Duplicate memory skipped.",
                )
            }
        }
    }

    fun deleteMemory(memoryId: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteMemory(memoryId) }
            val memories = withContext(Dispatchers.IO) { db.listMemories() }
            _uiState.update { it.copy(memories = memories) }
        }
    }

    fun rateMessage(messageId: Long, feedback: Int, correctedReply: String? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.setMessageFeedback(messageId, feedback, correctedReply)
            }
            val msgs = withContext(Dispatchers.IO) { db.getMessages(_uiState.value.currentSessionId) }
            val pairsCount = withContext(Dispatchers.IO) { db.getTrainingPairs().size }
            _uiState.update {
                it.copy(
                    messages = msgs,
                    trainingPairsCount = pairsCount,
                    statusBanner = if (correctedReply != null) {
                        "Correction saved for future training!"
                    } else if (feedback == 1) {
                        "Marked helpful for future training."
                    } else {
                        "Feedback saved."
                    },
                )
            }
        }
    }

    fun applyPersonaPreset(preset: PersonaPreset) {
        prefs.systemPrompt = preset.prompt
        _uiState.update {
            it.copy(
                systemPrompt = preset.prompt,
                statusBanner = "Persona set to ${preset.label}.",
            )
        }
    }

    fun updateSettings(
        systemPrompt: String,
        geminiApiKey: String,
        geminiModel: String,
    ) {
        prefs.systemPrompt = systemPrompt.trim().ifBlank { AppPreferences.DEFAULT_SYSTEM_PROMPT }
        prefs.geminiApiKey = geminiApiKey.trim()
        prefs.geminiModel = geminiModel.trim().ifBlank { AppPreferences.DEFAULT_GEMINI_MODEL }

        _uiState.update {
            it.copy(
                systemPrompt = prefs.systemPrompt,
                geminiApiKey = prefs.geminiApiKey,
                geminiModel = prefs.geminiModel,
                statusBanner = if (prefs.geminiApiKey.isNotBlank()) {
                    "Settings saved — ${prefs.geminiModel} ready!"
                } else {
                    "Settings saved."
                },
            )
        }
    }

    suspend fun buildExportJsonl(): String = withContext(Dispatchers.IO) {
        val pairs = db.getTrainingPairs()
        TrainingExporter.buildTrainingJsonl(prefs.systemPrompt, pairs)
    }

    fun buildSessionMarkdownExport(): String {
        val currentTitle = _uiState.value.sessions
            .firstOrNull { it.id == _uiState.value.currentSessionId }
            ?.title ?: "Reet Chat"
        val sb = StringBuilder("# $currentTitle\n\n")
        for (msg in _uiState.value.messages) {
            val label = if (msg.role == "user") "**You**" else "**Reet**"
            sb.append("$label:\n${msg.content}\n\n")
        }
        return sb.toString().trim()
    }

    override fun onCleared() {
        voiceHelper.shutdown()
        super.onCleared()
    }
}

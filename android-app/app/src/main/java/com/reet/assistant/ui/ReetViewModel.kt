package com.reet.assistant.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.AttachedDocument
import com.reet.assistant.data.AttachedImage
import com.reet.assistant.data.BackupManager
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.data.ChatSession
import com.reet.assistant.data.DocumentChunker
import com.reet.assistant.data.DocumentProcessor
import com.reet.assistant.data.MemoryEngine
import com.reet.assistant.data.MemoryEntry
import com.reet.assistant.data.MemoryItem
import com.reet.assistant.data.PersonaPreset
import com.reet.assistant.data.ReetDatabase
import com.reet.assistant.data.TrainingExporter
import com.reet.assistant.engine.CloudHybridClient
import com.reet.assistant.engine.GeminiTurnResult
import com.reet.assistant.engine.VoiceHelper
import com.reet.assistant.engine.WebCitation
import com.reet.assistant.plugins.InstagramPlugin
import com.reet.assistant.plugins.PendingPluginAction
import com.reet.assistant.plugins.PhoneControlPlugin
import com.reet.assistant.plugins.PluginRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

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
    val citationsByMessage: Map<Long, List<WebCitation>> = emptyMap(),
    val memories: List<MemoryItem> = emptyList(),
    val isGenerating: Boolean = false,
    val speakingMessageId: Long? = null,
    val attachedDoc: AttachedDocument? = null,
    val attachedImage: AttachedImage? = null,
    val pendingAction: PendingPluginAction? = null,
    val statusBanner: String? = null,
    val geminiApiKey: String = "",
    val geminiModel: String = AppPreferences.DEFAULT_GEMINI_MODEL,
    val systemPrompt: String = AppPreferences.DEFAULT_SYSTEM_PROMPT,
    val enablePhonePlugin: Boolean = true,
    val enableInstagramPlugin: Boolean = true,
    val enableWebSearch: Boolean = true,
    val handsFreeVoice: Boolean = false,
    val voiceRate: Float = 1.0f,
    val biometricLockEnabled: Boolean = false,
    val isAppLocked: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val showResponseMeta: Boolean = false,
    val contactsPermissionGranted: Boolean = false,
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

    private val _voiceAutoListenEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val voiceAutoListenEvent: SharedFlow<Unit> = _voiceAutoListenEvent.asSharedFlow()

    private val voiceHelper = VoiceHelper(
        context = application,
        onSpeakingStateChanged = { isSpeaking ->
            if (!isSpeaking) {
                _uiState.update { it.copy(speakingMessageId = null) }
            }
        },
        onSpeakingFinished = {
            if (prefs.handsFreeVoice && !_uiState.value.isGenerating && _uiState.value.pendingAction == null) {
                _voiceAutoListenEvent.tryEmit(Unit)
            }
        },
    )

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
        val hasContacts = ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED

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
                enableWebSearch = prefs.enableWebSearch,
                handsFreeVoice = prefs.handsFreeVoice,
                voiceRate = prefs.voiceRate,
                biometricLockEnabled = prefs.biometricLockEnabled,
                isAppLocked = prefs.biometricLockEnabled,
                themeMode = AppThemeMode.fromPref(prefs.themeMode),
                showResponseMeta = prefs.showResponseMeta,
                contactsPermissionGranted = hasContacts,
                instagramAccountId = prefs.instagramAccountId,
                instagramAccessToken = prefs.instagramAccessToken,
                trainingPairsCount = pairsCount,
            )
        }
    }

    fun refreshContactsPermission() {
        val granted = ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        _uiState.update {
            it.copy(
                contactsPermissionGranted = granted,
                statusBanner = if (granted) "Contacts access granted! Now say 'Paresh ko call lagao'." else it.statusBanner,
            )
        }
    }

    fun unlockApp() {
        _uiState.update { it.copy(isAppLocked = false) }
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
            val sessions = withContext(Dispatchers.IO) { db.listSessions() }
            val activeId = sessions.first().id
            val msgs = withContext(Dispatchers.IO) { db.getMessages(activeId) }
            _uiState.update {
                it.copy(sessions = sessions, currentSessionId = activeId, messages = msgs)
            }
        }
    }

    fun attachDocumentUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusBanner = "Reading document...") }
            try {
                val doc = withContext(Dispatchers.IO) {
                    DocumentProcessor.readDocumentFromUri(getApplication(), uri)
                }
                _uiState.update {
                    it.copy(
                        attachedDoc = doc,
                        statusBanner = "Attached ${doc.name} (${doc.chunks.size} sections ready).",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(statusBanner = e.message ?: "Unable to read document.")
                }
            }
        }
    }

    fun clearAttachment() {
        _uiState.update { it.copy(attachedDoc = null) }
    }

    fun attachImageUri(uri: Uri, prefix: String = "photo") {
        viewModelScope.launch {
            try {
                val img = withContext(Dispatchers.IO) {
                    DocumentProcessor.compressImageFromUri(getApplication(), uri, prefix)
                }
                _uiState.update {
                    it.copy(
                        attachedImage = img,
                        statusBanner = "Photo ready (${img.sizeKb} KB). Ask Reet anything about it!",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(statusBanner = e.message ?: "Unable to process image.")
                }
            }
        }
    }

    fun clearAttachedImage() {
        _uiState.update { it.copy(attachedImage = null) }
    }

    fun readClipboardPrompt(): String {
        val text = PhoneControlPlugin.readClipboard(getApplication())
        return if (text.startsWith("Clipboard is") || text.startsWith("Clipboard has")) {
            _uiState.update { it.copy(statusBanner = text) }
            ""
        } else {
            "Is text ko summarize/explain karo:\n$text"
        }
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
                statusBanner = "Gemini AI, Vision, Web Search & Plugins activated!",
            )
        }
    }

    fun toggleHandsFreeMode() {
        val next = !_uiState.value.handsFreeVoice
        prefs.handsFreeVoice = next
        if (!next) voiceHelper.stop()
        _uiState.update {
            it.copy(
                handsFreeVoice = next,
                statusBanner = if (next) {
                    "Hands-Free Voice Mode ON — replies will speak & auto-listen."
                } else {
                    "Hands-Free Voice Mode OFF."
                },
            )
        }
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val attachedDoc = _uiState.value.attachedDoc
        val attachedImg = _uiState.value.attachedImage
        if ((text.isEmpty() && attachedDoc == null && attachedImg == null) || _uiState.value.isGenerating) {
            return
        }

        val defaultPrompt = when {
            attachedImg != null -> "Analyze this image clearly and helpfully."
            attachedDoc != null -> "Summarize and explain the key points from this document."
            else -> ""
        }
        val effectiveQuestion = text.ifEmpty { defaultPrompt }

        val prefixTags = buildList {
            if (attachedImg != null) add("[Photo: ${attachedImg.name}]")
            if (attachedDoc != null) add("[Doc: ${attachedDoc.name}]")
        }
        val displayUserText = if (prefixTags.isNotEmpty()) {
            "${prefixTags.joinToString(" ")}\n$effectiveQuestion"
        } else {
            effectiveQuestion
        }

        val modelUserPrompt = if (attachedDoc != null) {
            val topChunks = DocumentChunker.retrieveTopChunks(effectiveQuestion, attachedDoc.chunks, limit = 4)
            "Document (${attachedDoc.name}) relevant excerpts:\n```\n${topChunks.joinToString("\n---\n")}\n```\n\nUser request: $effectiveQuestion"
        } else {
            effectiveQuestion
        }

        _uiState.update { it.copy(attachedDoc = null, attachedImage = null) }

        executePromptTurn(
            displayUserText = displayUserText,
            modelUserText = modelUserPrompt,
            attachedImage = attachedImg,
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
                attachedImage = null,
                addUserMessageToDb = false,
            )
        }
    }

    private fun executePromptTurn(
        displayUserText: String,
        modelUserText: String,
        attachedImage: AttachedImage?,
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
                    attachedImage = attachedImage,
                    activeTools = activeTools,
                    enableWebSearch = stateSnapshot.enableWebSearch,
                )
                handleTurnResult(sessionId, assistantMsgId, startedAt, stateSnapshot.geminiModel, turnResult)
            } catch (_: CancellationException) {
                finishAssistantMessage(sessionId, assistantMsgId, "(Stopped)", "Stopped", emptyList())
            } catch (e: Exception) {
                val errText = "Gemini error: ${e.message ?: "Request failed"}"
                finishAssistantMessage(sessionId, assistantMsgId, errText, "Error", emptyList())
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
                    enableWebSearch = stateSnapshot.enableWebSearch,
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
                finishAssistantMessage(pendingCtx.sessionId, pendingCtx.assistantMsgId, "(Stopped)", "Stopped", emptyList())
            } catch (e: Exception) {
                finishAssistantMessage(
                    pendingCtx.sessionId,
                    pendingCtx.assistantMsgId,
                    "Plugin error: ${e.message ?: "Failed"}",
                    "Error",
                    emptyList(),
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
                } else if (result.citations.isNotEmpty()) {
                    " • Web"
                } else {
                    ""
                }
                finishAssistantMessage(
                    sessionId = sessionId,
                    messageId = assistantMsgId,
                    content = result.text,
                    meta = "%.1fs • %s%s".format(sec, geminiModel, toolsSuffix),
                    citations = result.citations,
                )
                if (_uiState.value.handsFreeVoice) {
                    _uiState.update { it.copy(speakingMessageId = assistantMsgId) }
                    voiceHelper.speak(result.text, prefs.voiceRate)
                }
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
        citations: List<WebCitation>,
    ) {
        val clean = content.trim()
        val latest = withContext(NonCancellable + Dispatchers.IO) {
            db.updateMessageContent(messageId, clean, meta)
            db.getMessages(sessionId)
        }
        _uiState.update { state ->
            val updatedCitations = if (citations.isNotEmpty()) {
                state.citationsByMessage + (messageId to citations)
            } else {
                state.citationsByMessage
            }
            state.copy(
                messages = latest,
                citationsByMessage = updatedCitations,
                isGenerating = false,
                pendingAction = null,
            )
        }
    }

    fun stopGenerating() {
        generationJob?.cancel()
        pendingTurnContext = null
        voiceHelper.stop()
        _uiState.update { it.copy(isGenerating = false, pendingAction = null, speakingMessageId = null) }
    }

    fun toggleSpeakMessage(message: ChatMessage) {
        if (_uiState.value.speakingMessageId == message.id) {
            voiceHelper.stop()
            _uiState.update { it.copy(speakingMessageId = null) }
        } else {
            _uiState.update { it.copy(speakingMessageId = message.id) }
            voiceHelper.speak(message.content, prefs.voiceRate)
        }
    }

    fun runQuickPhoneAction(actionKey: String) {
        try {
            val result = when (actionKey) {
                "flash_on" -> PhoneControlPlugin.toggleFlashlight(getApplication(), true)
                "flash_off" -> PhoneControlPlugin.toggleFlashlight(getApplication(), false)
                "status" -> PhoneControlPlugin.getDeviceStatus(getApplication())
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
        enableWebSearch: Boolean,
        igAccountId: String,
        igAccessToken: String,
    ) {
        prefs.enablePhonePlugin = enablePhone
        prefs.enableInstagramPlugin = enableInstagram
        prefs.enableWebSearch = enableWebSearch
        prefs.instagramAccountId = igAccountId.trim()
        prefs.instagramAccessToken = igAccessToken.trim()

        _uiState.update {
            it.copy(
                enablePhonePlugin = prefs.enablePhonePlugin,
                enableInstagramPlugin = prefs.enableInstagramPlugin,
                enableWebSearch = prefs.enableWebSearch,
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

    fun setThemeMode(mode: AppThemeMode) {
        prefs.themeMode = mode.prefValue
        _uiState.update { it.copy(themeMode = mode) }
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
        handsFree: Boolean,
        voiceRate: Float,
        biometricLock: Boolean,
        themeMode: AppThemeMode,
        showResponseMeta: Boolean,
    ) {
        prefs.systemPrompt = systemPrompt.trim().ifBlank { AppPreferences.DEFAULT_SYSTEM_PROMPT }
        prefs.geminiApiKey = geminiApiKey.trim()
        prefs.geminiModel = geminiModel.trim().ifBlank { AppPreferences.DEFAULT_GEMINI_MODEL }
        prefs.handsFreeVoice = handsFree
        prefs.voiceRate = voiceRate
        prefs.biometricLockEnabled = biometricLock
        prefs.themeMode = themeMode.prefValue
        prefs.showResponseMeta = showResponseMeta

        _uiState.update {
            it.copy(
                systemPrompt = prefs.systemPrompt,
                geminiApiKey = prefs.geminiApiKey,
                geminiModel = prefs.geminiModel,
                handsFreeVoice = prefs.handsFreeVoice,
                voiceRate = prefs.voiceRate,
                biometricLockEnabled = prefs.biometricLockEnabled,
                themeMode = themeMode,
                showResponseMeta = showResponseMeta,
                statusBanner = "Settings saved!",
            )
        }
    }

    suspend fun buildExportJsonl(): String = withContext(Dispatchers.IO) {
        val pairs = db.getTrainingPairs()
        TrainingExporter.buildTrainingJsonl(prefs.systemPrompt, pairs)
    }

    suspend fun buildFullBackupJson(): String = withContext(Dispatchers.IO) {
        val sessions = db.listSessions()
        val withMessages = sessions.map { it to db.getMessages(it.id) }
        val memories = db.listMemories()
        BackupManager.buildBackupJson(prefs.systemPrompt, memories, withMessages)
    }

    fun restoreBackupUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                        it.bufferedReader().readText()
                    } ?: throw IllegalStateException("Could not open backup file.")
                }
                val payload = BackupManager.parseBackupJson(raw)
                val (memCount, sessionCount) = withContext(Dispatchers.IO) {
                    db.importBackup(payload)
                }
                if (!payload.systemPrompt.isNullOrBlank()) {
                    prefs.systemPrompt = payload.systemPrompt
                }
                loadInitialData()
                _uiState.update {
                    it.copy(
                        isAppLocked = false,
                        statusBanner = "Restored $sessionCount chat(s) & $memCount new memories!",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(statusBanner = "Restore failed: ${e.message ?: "Invalid backup"}")
                }
            }
        }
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

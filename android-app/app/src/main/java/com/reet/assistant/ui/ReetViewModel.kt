package com.reet.assistant.ui

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.reet.assistant.MainActivity
import com.reet.assistant.R
import com.reet.assistant.cloud.FirebaseCloudSync
import com.reet.assistant.cloud.FirebaseConfigParser
import com.reet.assistant.voice.WakeEvent
import com.reet.assistant.voice.WakeWordBus
import com.reet.assistant.voice.WakeWordService
import com.reet.assistant.widget.ReetWidgetProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.assistant.data.AiProviderMode
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.AttachedDocument
import com.reet.assistant.data.AttachedImage
import com.reet.assistant.data.BackupManager
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.data.ChatSession
import com.reet.assistant.data.CustomProviderRecord
import com.reet.assistant.data.CustomSkillItem
import com.reet.assistant.data.DailySpendPoint
import com.reet.assistant.data.DocumentChunker
import com.reet.assistant.data.DocumentProcessor
import com.reet.assistant.data.ExpenseItem
import com.reet.assistant.data.ExpenseStats
import com.reet.assistant.data.HabitItem
import com.reet.assistant.data.McpServerRecord
import com.reet.assistant.data.MemoryEngine
import com.reet.assistant.data.MemoryEntry
import com.reet.assistant.data.MemoryItem
import com.reet.assistant.data.PersonaPreset
import com.reet.assistant.data.ReetDatabase
import com.reet.assistant.data.TaskItem
import com.reet.assistant.data.TrainingExporter
import com.reet.assistant.engine.AiCouncilEngine
import com.reet.assistant.engine.ApiKeyPasteDetector
import com.reet.assistant.engine.CloudHybridClient
import com.reet.assistant.engine.CouncilBackend
import com.reet.assistant.engine.CouncilMessageParser
import com.reet.assistant.engine.CouncilRosterBuilder
import com.reet.assistant.engine.CustomProviderUrlHelper
import com.reet.assistant.engine.DetectedApiKeys
import com.reet.assistant.engine.FreeAgentRole
import com.reet.assistant.engine.GeminiTurnResult
import com.reet.assistant.engine.ImageGenClient
import com.reet.assistant.engine.ImageMessageParser
import com.reet.assistant.engine.ImagePromptDetector
import com.reet.assistant.engine.OpenAiModelCatalog
import com.reet.assistant.engine.OpenSourceFreeClient
import com.reet.assistant.engine.ParsedSquadRequest
import com.reet.assistant.engine.PollinationsFreeClient
import com.reet.assistant.engine.SquadAgentId
import com.reet.assistant.engine.SquadChipMode
import com.reet.assistant.engine.SquadPendingConfirmationException
import com.reet.assistant.engine.SquadRequestRouter
import com.reet.assistant.engine.SquadTurnKind
import com.reet.assistant.engine.VoiceHelper
import com.reet.assistant.engine.WebCitation
import com.reet.assistant.plugins.AgentCallContextElement
import com.reet.assistant.plugins.AiPluginRecord
import com.reet.assistant.plugins.AppPreviewSpec
import com.reet.assistant.plugins.CompanionCheckInScheduler
import com.reet.assistant.plugins.CompanionMessageBank
import com.reet.assistant.plugins.GitHubPlugin
import com.reet.assistant.plugins.InstagramPlugin
import com.reet.assistant.plugins.InterAiAgentBus
import com.reet.assistant.plugins.LocalSkillRouter
import com.reet.assistant.plugins.McpClientManager
import com.reet.assistant.plugins.McpConfigBuilder
import com.reet.assistant.plugins.McpServerBus
import com.reet.assistant.plugins.ModelPluginsExecutor
import com.reet.assistant.plugins.PendingPluginAction
import com.reet.assistant.plugins.PhoneControlPlugin
import com.reet.assistant.plugins.PluginRegistry
import com.reet.assistant.plugins.PluginToolSpec
import com.reet.assistant.plugins.ReetAccessibilityService
import com.reet.assistant.plugins.ReetMcpServerService
import com.reet.assistant.plugins.ReminderScheduler
import com.reet.assistant.plugins.ShizukuBridgePlugin
import com.reet.assistant.plugins.ShizukuStatus
import com.reet.assistant.plugins.TeammateAskDelegate
import com.reet.assistant.plugins.TerminalBus
import com.reet.assistant.plugins.TerminalLogEntry
import com.reet.assistant.plugins.WorkspaceFileInfo
import com.reet.assistant.plugins.WorkspaceTerminalPlugin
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class PendingTurnContext(
    val sessionId: Long,
    val assistantMsgId: Long,
    val startedAt: Long,
    val firstTurnTitlePrompt: String?,
    val result: GeminiTurnResult.NeedsConfirmation,
)

data class ReetUiState(
    val sessions: List<ChatSession> = emptyList(),
    val currentSessionId: Long = 0L,
    val isTemporaryChat: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
    val citationsByMessage: Map<Long, List<WebCitation>> = emptyMap(),
    val memories: List<MemoryItem> = emptyList(),
    val tasks: List<TaskItem> = emptyList(),
    val habits: List<HabitItem> = emptyList(),
    val customSkills: List<CustomSkillItem> = emptyList(),
    val mcpServers: List<McpServerRecord> = emptyList(),
    val mcpServerEnabled: Boolean = false,
    val mcpServerRunning: Boolean = false,
    val mcpEndpointUrl: String = "",
    val mcpServerPort: Int = AppPreferences.DEFAULT_MCP_PORT,
    val mcpAllowLan: Boolean = false,
    val mcpBearerToken: String = "",
    val expenses: List<ExpenseItem> = emptyList(),
    val expenseStats: ExpenseStats = ExpenseStats(),
    val weeklySpendPoints: List<DailySpendPoint> = emptyList(),
    val isGenerating: Boolean = false,
    val speakingMessageId: Long? = null,
    val attachedDoc: AttachedDocument? = null,
    val attachedImage: AttachedImage? = null,
    val pendingAction: PendingPluginAction? = null,
    val statusBanner: String? = null,
    val geminiApiKey: String = "",
    val geminiModel: String = AppPreferences.DEFAULT_GEMINI_MODEL,
    val discoveredGeminiModels: List<String> = emptyList(),
    val groqApiKey: String = "",
    val groqModel: String = AppPreferences.DEFAULT_GROQ_MODEL,
    val discoveredGroqModels: List<String> = emptyList(),
    val openRouterApiKey: String = "",
    val openRouterModel: String = AppPreferences.DEFAULT_OPENROUTER_MODEL,
    val customProviders: List<CustomProviderRecord> = emptyList(),
    val activeCustomProviderId: String = "",
    val discoveredCustomModels: List<String> = emptyList(),
    val aiPlugins: List<AiPluginRecord> = emptyList(),
    val activeSquadChip: SquadChipMode = SquadChipMode.AUTO,
    val aiProvider: AiProviderMode = AppPreferences.DEFAULT_GEMINI_MODEL.let { AiProviderMode.AUTO },
    val systemPrompt: String = AppPreferences.DEFAULT_SYSTEM_PROMPT,
    val companionNickname: String = AppPreferences.DEFAULT_COMPANION_NICKNAME,
    val companionCheckInEnabled: Boolean = true,
    val checkInSlot1: String = AppPreferences.DEFAULT_CHECKIN_SLOT_1,
    val checkInSlot2: String = AppPreferences.DEFAULT_CHECKIN_SLOT_2,
    val checkInSlot3: String = AppPreferences.DEFAULT_CHECKIN_SLOT_3,
    val checkInSlot4: String = "",
    val enablePhonePlugin: Boolean = true,
    val enableInstagramPlugin: Boolean = true,
    val enableWebSearch: Boolean = true,
    val enableProductivityPlugin: Boolean = true,
    val enableScreenControlPlugin: Boolean = true,
    val enableUtilitiesPlugin: Boolean = true,
    val enableWorkspacePlugin: Boolean = true,
    val fastGroqFallbackForSquad: Boolean = true,
    val githubToken: String = "",
    val githubDefaultRepo: String = "",
    val activeWorkspaceName: String = "default",
    val workspaceList: List<String> = listOf("default"),
    val workspaceFiles: List<WorkspaceFileInfo> = emptyList(),
    val terminalLogs: List<TerminalLogEntry> = emptyList(),
    val activeAppPreview: AppPreviewSpec? = null,
    val defaultCity: String = AppPreferences.DEFAULT_CITY_FALLBACK,
    val accessibilityEnabled: Boolean = false,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val shizukuPrivilegeLabel: String = "Inactive",
    val handsFreeVoice: Boolean = false,
    val voiceRate: Float = 1.0f,
    val biometricLockEnabled: Boolean = false,
    val isAppLocked: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val showResponseMeta: Boolean = false,
    val contactsPermissionGranted: Boolean = false,
    val notificationsPermissionGranted: Boolean = false,
    val audioPermissionGranted: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val wakeWordServiceRunning: Boolean = false,
    val wakeWordPhrases: String = AppPreferences.DEFAULT_WAKE_PHRASES,
    val wakeWordCueEnabled: Boolean = true,
    val wakeWordSmartMatch: Boolean = true,
    val instagramAccountId: String = "",
    val instagramAccessToken: String = "",
    val trainingPairsCount: Int = 0,
    val firebaseProjectId: String = "",
    val firebaseAppId: String = "",
    val firebaseApiKey: String = "",
    val firebaseUserEmail: String? = null,
    val firebaseAutoSync: Boolean = true,
    val isCloudSyncing: Boolean = false,
    val lastCloudSyncAt: Long = 0L,
) {
    val isGeminiReady: Boolean
        get() = geminiApiKey.isNotBlank()

    val isGroqReady: Boolean
        get() = groqApiKey.isNotBlank()

    val isJarvisReady: Boolean
        get() = openRouterApiKey.isNotBlank()

    val isCustomProviderReady: Boolean
        get() = customProviders.any { it.endpointUrl.isNotBlank() }

    val activeCustomProvider: CustomProviderRecord?
        get() = customProviders.firstOrNull { it.id == activeCustomProviderId } ?: customProviders.firstOrNull()

    val resolvedProvider: AiProviderMode
        get() = when (aiProvider) {
            AiProviderMode.GEMINI -> AiProviderMode.GEMINI
            AiProviderMode.GROQ -> AiProviderMode.GROQ
            AiProviderMode.OPENROUTER -> AiProviderMode.OPENROUTER
            AiProviderMode.CUSTOM -> AiProviderMode.CUSTOM
            AiProviderMode.FREE_CLOUD -> AiProviderMode.FREE_CLOUD
            AiProviderMode.COUNCIL -> AiProviderMode.COUNCIL
            AiProviderMode.AUTO -> when {
                geminiApiKey.isNotBlank() -> AiProviderMode.GEMINI
                groqApiKey.isNotBlank() -> AiProviderMode.GROQ
                openRouterApiKey.isNotBlank() -> AiProviderMode.OPENROUTER
                isCustomProviderReady -> AiProviderMode.CUSTOM
                else -> AiProviderMode.FREE_CLOUD
            }
        }

    val usingFreeCloudNow: Boolean
        get() = resolvedProvider == AiProviderMode.FREE_CLOUD

    val isAiReady: Boolean
        get() = when (resolvedProvider) {
            AiProviderMode.CUSTOM -> activeCustomProvider != null
            else -> true
        }

    val activeProviderLabel: String
        get() = when (resolvedProvider) {
            AiProviderMode.FREE_CLOUD -> if (fastGroqFallbackForSquad && groqApiKey.isNotBlank()) {
                "Reet • Fast Groq Fallback"
            } else {
                "Reet • Free Open AI"
            }
            AiProviderMode.GROQ -> if (groqApiKey.isNotBlank()) {
                "Friday • " + (AppPreferences.GROQ_MODEL_CHOICES.firstOrNull { it.id == groqModel }?.label ?: groqModel)
            } else {
                "Friday • Llama 3.2 Free"
            }
            AiProviderMode.OPENROUTER -> if (openRouterApiKey.isNotBlank()) {
                "Jarvis • " + (AppPreferences.OPENROUTER_MODEL_CHOICES.firstOrNull { it.id == openRouterModel }?.label ?: openRouterModel)
            } else if (fastGroqFallbackForSquad && groqApiKey.isNotBlank()) {
                "Jarvis • Fast Groq Fallback"
            } else {
                "Jarvis • DeepSeek V4 Free"
            }
            AiProviderMode.CUSTOM -> "${activeCustomProvider?.name ?: "Custom"} • Custom Link"
            AiProviderMode.GEMINI, AiProviderMode.AUTO -> if (geminiApiKey.isNotBlank()) {
                "Reet • " + (AppPreferences.GEMINI_MODEL_CHOICES.firstOrNull { it.id == geminiModel }?.label ?: geminiModel)
            } else if (fastGroqFallbackForSquad && groqApiKey.isNotBlank()) {
                "Reet • Fast Groq Fallback"
            } else {
                "Reet • Free Open AI"
            }
            AiProviderMode.COUNCIL -> {
                val count = CouncilRosterBuilder.buildMembers(
                    geminiKey = geminiApiKey,
                    geminiModel = geminiModel,
                    groqKey = groqApiKey,
                    openRouterKey = openRouterApiKey,
                    openRouterModel = openRouterModel,
                    groqModel = groqModel,
                    customProviders = customProviders,
                    includeBuiltInFreeAgents = true,
                    fastGroqFallbackForSquad = fastGroqFallbackForSquad,
                    availableGroqModels = discoveredGroqModels,
                ).size
                "AI Council ($count AIs)"
            }
        }

    val isFirebaseConfigured: Boolean
        get() = firebaseProjectId.isNotBlank() && firebaseAppId.isNotBlank() && firebaseApiKey.isNotBlank()
}

class ReetViewModel(application: Application) : AndroidViewModel(application) {
    private val db = ReetDatabase(application)
    private val prefs = AppPreferences(application)

    private val _voiceAutoListenEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val voiceAutoListenEvent: SharedFlow<Unit> = _voiceAutoListenEvent.asSharedFlow()

    private val _incomingDraftEvent = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val incomingDraftEvent: SharedFlow<String> = _incomingDraftEvent.asSharedFlow()

    private val _wakePromptVoiceEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val wakePromptVoiceEvent: SharedFlow<Unit> = _wakePromptVoiceEvent.asSharedFlow()

    private val voiceHelper = VoiceHelper(
        context = application,
        onSpeakingStateChanged = { isSpeaking ->
            WakeWordBus.setTtsPaused(isSpeaking)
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
    private var tempMessageSeq = -10L
    private var speakNextReplyFromWake = false
    private var pendingCompanionGreeting: String? = null
    private var initialDataLoaded = false

    init {
        viewModelScope.launch {
            loadInitialData()
        }
        viewModelScope.launch {
            WakeWordBus.isServiceRunning.collect { running ->
                _uiState.update { it.copy(wakeWordServiceRunning = running) }
            }
        }
        viewModelScope.launch {
            WakeWordBus.serviceStoppedExternally.collect {
                _uiState.update { it.copy(wakeWordEnabled = false) }
            }
        }
        viewModelScope.launch {
            WakeWordBus.serviceStatus.collect { msg ->
                _uiState.update { it.copy(statusBanner = msg) }
            }
        }
        viewModelScope.launch {
            WakeWordBus.wakeEvents.collect { event ->
                handleWakeEvent(event)
            }
        }
        viewModelScope.launch {
            McpServerBus.isRunning.collect { running ->
                _uiState.update { it.copy(mcpServerRunning = running) }
            }
        }
        viewModelScope.launch {
            McpServerBus.endpointUrl.collect { url ->
                _uiState.update { it.copy(mcpEndpointUrl = url) }
            }
        }
        viewModelScope.launch {
            McpServerBus.statusNote.collect { note ->
                if (note.startsWith("MCP server error")) {
                    _uiState.update { it.copy(statusBanner = note, mcpServerEnabled = false) }
                    prefs.mcpServerEnabled = false
                }
            }
        }
        viewModelScope.launch {
            TerminalBus.logs.collect { logs ->
                _uiState.update { it.copy(terminalLogs = logs) }
            }
        }
        viewModelScope.launch {
            TerminalBus.revision.collect {
                refreshWorkspaceSnapshotAsync()
            }
        }
        viewModelScope.launch {
            TerminalBus.previewRequest.collect { spec ->
                if (spec != null) {
                    _uiState.update { it.copy(activeAppPreview = spec) }
                }
            }
        }
    }

    private suspend fun loadInitialData() = withContext(Dispatchers.IO) {
        var sessions = db.listSessions()
        if (sessions.isEmpty()) {
            db.createSession("New Chat")
            sessions = db.listSessions()
        }
        val activeId = sessions.first().id
        val messages = db.getMessages(activeId)
        val memories = db.listMemories()
        val tasks = db.listTasks(includeDone = true)
        val habits = db.listHabits()
        val customSkills = db.listCustomSkills()
        val mcpServers = db.listMcpServers()
        val expenses = db.listExpenses()
        val expenseStats = db.getExpenseStats()
        val weeklySpendPoints = db.getLast7DaysExpenses()
        val pairsCount = db.getTrainingPairs().size
        val hasContacts = ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        val hasNotifications = ReminderScheduler.hasNotificationPermission(getApplication())
        val hasAudio = hasAudioPermission()
        val firebaseEmail = FirebaseCloudSync.currentUserEmail(getApplication(), prefs)
        WorkspaceTerminalPlugin.seedStarterWorkspaceIfEmpty(getApplication())
        TerminalBus.setActiveWorkspace(prefs.activeWorkspaceName)
        val wsName = TerminalBus.activeWorkspace.value
        val wsList = WorkspaceTerminalPlugin.listWorkspaces(getApplication())
        val wsFiles = WorkspaceTerminalPlugin.listFiles(getApplication(), wsName)

        _uiState.update {
            it.copy(
                sessions = sessions,
                currentSessionId = activeId,
                isTemporaryChat = false,
                messages = messages,
                memories = memories,
                tasks = tasks,
                habits = habits,
                customSkills = customSkills,
                mcpServers = mcpServers,
                mcpServerEnabled = prefs.mcpServerEnabled,
                mcpServerPort = prefs.mcpServerPort,
                mcpAllowLan = prefs.mcpAllowLan,
                mcpBearerToken = prefs.mcpBearerToken,
                expenses = expenses,
                expenseStats = expenseStats,
                weeklySpendPoints = weeklySpendPoints,
                geminiApiKey = prefs.geminiApiKey,
                geminiModel = prefs.geminiModel,
                groqApiKey = prefs.groqApiKey,
                groqModel = prefs.groqModel,
                openRouterApiKey = prefs.openRouterApiKey,
                openRouterModel = prefs.openRouterModel,
                customProviders = prefs.customProviders,
                activeCustomProviderId = prefs.activeCustomProviderId,
                aiPlugins = prefs.aiPlugins,
                aiProvider = AiProviderMode.fromPref(prefs.aiProvider),
                systemPrompt = prefs.systemPrompt,
                companionNickname = prefs.companionNickname,
                companionCheckInEnabled = prefs.companionCheckInEnabled,
                checkInSlot1 = prefs.checkInSlot1,
                checkInSlot2 = prefs.checkInSlot2,
                checkInSlot3 = prefs.checkInSlot3,
                checkInSlot4 = prefs.checkInSlot4,
                enablePhonePlugin = prefs.enablePhonePlugin,
                enableInstagramPlugin = prefs.enableInstagramPlugin,
                enableWebSearch = prefs.enableWebSearch,
                enableProductivityPlugin = prefs.enableProductivityPlugin,
                enableScreenControlPlugin = prefs.enableScreenControlPlugin,
                enableUtilitiesPlugin = prefs.enableUtilitiesPlugin,
                enableWorkspacePlugin = prefs.enableWorkspacePlugin,
                fastGroqFallbackForSquad = prefs.fastGroqFallbackForSquad,
                githubToken = prefs.githubToken,
                githubDefaultRepo = prefs.githubDefaultRepo,
                activeWorkspaceName = wsName,
                workspaceList = wsList,
                workspaceFiles = wsFiles,
                defaultCity = prefs.defaultCity,
                accessibilityEnabled = ReetAccessibilityService.isEnabled(),
                shizukuStatus = ShizukuBridgePlugin.getStatus(),
                shizukuPrivilegeLabel = ShizukuBridgePlugin.getPrivilegeLabel(),
                handsFreeVoice = prefs.handsFreeVoice,
                voiceRate = prefs.voiceRate,
                biometricLockEnabled = prefs.biometricLockEnabled,
                isAppLocked = prefs.biometricLockEnabled,
                themeMode = AppThemeMode.fromPref(prefs.themeMode),
                showResponseMeta = prefs.showResponseMeta,
                contactsPermissionGranted = hasContacts,
                notificationsPermissionGranted = hasNotifications,
                audioPermissionGranted = hasAudio,
                wakeWordEnabled = prefs.wakeWordEnabled && hasAudio,
                wakeWordPhrases = prefs.wakeWordPhrases,
                wakeWordCueEnabled = prefs.wakeWordCueEnabled,
                wakeWordSmartMatch = prefs.wakeWordSmartMatch,
                instagramAccountId = prefs.instagramAccountId,
                instagramAccessToken = prefs.instagramAccessToken,
                trainingPairsCount = pairsCount,
                firebaseProjectId = prefs.firebaseProjectId,
                firebaseAppId = prefs.firebaseAppId,
                firebaseApiKey = prefs.firebaseApiKey,
                firebaseUserEmail = firebaseEmail,
                firebaseAutoSync = prefs.firebaseAutoSync,
                lastCloudSyncAt = prefs.lastCloudSyncAt,
            )
        }
        initialDataLoaded = true
        CompanionCheckInScheduler.rescheduleAll(getApplication(), prefs)
        if (prefs.mcpServerEnabled && !McpServerBus.isRunning.value) {
            runCatching { ReetMcpServerService.start(getApplication()) }
        }
        pendingCompanionGreeting?.let { greeting ->
            pendingCompanionGreeting = null
            viewModelScope.launch {
                injectGreetingIntoActiveChat(greeting)
            }
        }
        if (prefs.firebaseAutoSync && firebaseEmail != null) {
            syncCloudNow(silent = true)
        }
        if (prefs.geminiApiKey.isNotBlank()) {
            syncDiscoveredGeminiModelsAsync(prefs.geminiApiKey, showFeedback = false)
        }
        if (prefs.groqApiKey.isNotBlank()) {
            syncDiscoveredGroqModelsAsync(prefs.groqApiKey, showFeedback = false)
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
                statusBanner = if (granted) "Contacts access granted!" else it.statusBanner,
            )
        }
    }

    fun refreshNotificationPermission() {
        val granted = ReminderScheduler.hasNotificationPermission(getApplication())
        if (granted && prefs.companionCheckInEnabled) {
            CompanionCheckInScheduler.rescheduleAll(getApplication(), prefs)
        }
        _uiState.update {
            it.copy(
                notificationsPermissionGranted = granted,
                statusBanner = if (granted) "Reminder notifications enabled!" else it.statusBanner,
            )
        }
    }

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshAudioPermission(startWakeIfGranted: Boolean = false) {
        val granted = hasAudioPermission()
        _uiState.update { it.copy(audioPermissionGranted = granted) }
        if (granted && startWakeIfGranted) {
            setWakeWordEnabled(true)
        } else if (!granted && _uiState.value.wakeWordEnabled) {
            setWakeWordEnabled(false)
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        if (enabled && !hasAudioPermission()) {
            _uiState.update {
                it.copy(
                    wakeWordEnabled = false,
                    statusBanner = "Allow Microphone permission to enable Wake Word.",
                )
            }
            return
        }
        prefs.wakeWordEnabled = enabled
        _uiState.update {
            it.copy(
                wakeWordEnabled = enabled,
                statusBanner = if (enabled) {
                    "Wake Word ON — say \"Hello Reet\" or \"Reet\"!"
                } else {
                    "Wake Word OFF."
                },
            )
        }
        if (enabled) {
            WakeWordService.start(getApplication())
        } else {
            WakeWordService.stop(getApplication())
        }
    }

    fun updateWakeWordConfig(
        phrases: String,
        cueEnabled: Boolean,
        smartMatch: Boolean,
    ) {
        val cleanPhrases = phrases.trim().ifBlank { AppPreferences.DEFAULT_WAKE_PHRASES }
        prefs.wakeWordPhrases = cleanPhrases
        prefs.wakeWordCueEnabled = cueEnabled
        prefs.wakeWordSmartMatch = smartMatch
        _uiState.update {
            it.copy(
                wakeWordPhrases = cleanPhrases,
                wakeWordCueEnabled = cueEnabled,
                wakeWordSmartMatch = smartMatch,
                statusBanner = "Wake Word settings saved!",
            )
        }
    }

    fun notifyVoiceCaptureActive(active: Boolean) {
        WakeWordBus.setVoiceCapturePaused(active)
    }

    fun markNextVoiceReplySpeak() {
        speakNextReplyFromWake = true
    }

    private fun handleWakeEvent(event: WakeEvent) {
        val snap = _uiState.value
        if (snap.isAppLocked || snap.isGenerating || snap.pendingAction != null) return

        if (event.trailingCommand.isNotBlank()) {
            speakNextReplyFromWake = true
            sendMessage(event.trailingCommand)
            return
        }

        if (WakeWordBus.isAppForeground) {
            WakeWordBus.setVoiceCapturePaused(true)
            if (prefs.wakeWordCueEnabled) {
                voiceHelper.speakCueThen("Haan?", prefs.voiceRate) {
                    _wakePromptVoiceEvent.tryEmit(Unit)
                }
            } else {
                _wakePromptVoiceEvent.tryEmit(Unit)
            }
        } else {
            postBackgroundWakeNotification()
        }
    }

    private fun postBackgroundWakeNotification() {
        val app = getApplication<Application>()
        if (!ReminderScheduler.hasNotificationPermission(app)) return
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "reet_wake_cue"
        if (manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    "Reet Wake Alerts",
                    NotificationManager.IMPORTANCE_HIGH,
                )
            )
        }
        val launchIntent = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(ReetWidgetProvider.EXTRA_START_VOICE, true)
        }
        val pending = PendingIntent.getActivity(
            app,
            4099,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(app, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Reet heard you!")
            .setContentText("Tap to speak your question to Reet AI")
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        manager.notify(4099, notification)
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
                    isTemporaryChat = false,
                    messages = emptyList(),
                    pendingAction = null,
                    statusBanner = null,
                )
            }
        }
    }

    fun startTemporaryChat() {
        if (_uiState.value.isGenerating) return
        pendingTurnContext = null
        _uiState.update {
            it.copy(
                currentSessionId = -1L,
                isTemporaryChat = true,
                messages = emptyList(),
                pendingAction = null,
                citationsByMessage = emptyMap(),
                statusBanner = "Private chat started (history & memory not saved).",
            )
        }
    }

    fun selectSession(sessionId: Long) {
        if (_uiState.value.isGenerating) return
        if (!_uiState.value.isTemporaryChat && sessionId == _uiState.value.currentSessionId) return
        pendingTurnContext = null
        viewModelScope.launch {
            val msgs = withContext(Dispatchers.IO) { db.getMessages(sessionId) }
            _uiState.update {
                it.copy(
                    currentSessionId = sessionId,
                    isTemporaryChat = false,
                    messages = msgs,
                    pendingAction = null,
                )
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
                it.copy(
                    sessions = sessions,
                    currentSessionId = activeId,
                    isTemporaryChat = false,
                    messages = msgs,
                )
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
                        statusBanner = "Attached ${doc.name}.",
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
                        statusBanner = "Photo ready (${img.sizeKb} KB).",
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

    fun receiveSharedText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val prompt = if (clean.startsWith("http://") || clean.startsWith("https://")) {
            "Isko summarize karke key points batao:\n$clean"
        } else {
            clean
        }
        _incomingDraftEvent.tryEmit(prompt)
        _uiState.update { it.copy(statusBanner = "Shared content ready in composer.") }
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
                statusBanner = "Reet (Gemini) key saved! Checking active models...",
            )
        }
        syncDiscoveredGeminiModelsAsync(clean, showFeedback = true)
    }

    fun syncGeminiModelsNow() {
        val key = _uiState.value.geminiApiKey
        if (key.isBlank()) {
            _uiState.update { it.copy(statusBanner = "Pehle Reet (Gemini) API key add karein.") }
            return
        }
        _uiState.update { it.copy(statusBanner = "Fetching active Gemini models...") }
        syncDiscoveredGeminiModelsAsync(key, showFeedback = true)
    }

    fun setGeminiModel(modelId: String) {
        prefs.geminiModel = modelId
        _uiState.update { it.copy(geminiModel = prefs.geminiModel) }
    }

    private fun syncDiscoveredGeminiModelsAsync(apiKey: String, showFeedback: Boolean) {
        viewModelScope.launch {
            val models = CloudHybridClient.fetchAvailableGeminiModels(apiKey)
            if (models.isNotEmpty()) {
                val current = AppPreferences.normalizeGeminiModelId(prefs.geminiModel)
                val chosen = if (models.any { it.equals(current, ignoreCase = true) }) current else models.first()
                prefs.geminiModel = chosen
                _uiState.update {
                    it.copy(
                        discoveredGeminiModels = models,
                        geminiModel = chosen,
                        statusBanner = if (showFeedback) {
                            "Reet ready (${models.size} Gemini models found, active: $chosen)"
                        } else {
                            it.statusBanner
                        },
                    )
                }
            } else if (showFeedback) {
                _uiState.update {
                    it.copy(
                        discoveredGeminiModels = emptyList(),
                        statusBanner = "Gemini key saved (active: ${prefs.geminiModel}).",
                    )
                }
            }
        }
    }

    fun toggleHandsFreeMode() {
        val next = !_uiState.value.handsFreeVoice
        prefs.handsFreeVoice = next
        if (!next) voiceHelper.stop()
        _uiState.update {
            it.copy(
                handsFreeVoice = next,
                statusBanner = if (next) "Hands-Free Voice ON." else "Hands-Free Voice OFF.",
            )
        }
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val state = _uiState.value
        val attachedDoc = state.attachedDoc
        val attachedImg = state.attachedImage
        if ((text.isEmpty() && attachedDoc == null && attachedImg == null) || state.isGenerating) {
            return
        }
        val detectedKeys = if (attachedImg == null && attachedDoc == null) {
            ApiKeyPasteDetector.inspect(text)
        } else {
            null
        }
        if (detectedKeys != null && detectedKeys.shouldInterceptMessage) {
            handlePrivateKeyPaste(detectedKeys)
            return
        }

        val isImageRequest = attachedImg == null && ImagePromptDetector.extractImagePrompt(text) != null
        val sendLocalMatch = if (attachedImg == null && attachedDoc == null && !isImageRequest) {
            LocalSkillRouter.match(text, state.customSkills)
        } else {
            null
        }
        val directLocalSkill = sendLocalMatch != null && sendLocalMatch.customPromptOverride == null
        val provider = state.resolvedProvider
        val rawParsed = if (!isImageRequest && !directLocalSkill) {
            SquadRequestRouter.parse(text, state.activeSquadChip, provider, state.customProviders)
        } else {
            ParsedSquadRequest(SquadTurnKind.DEFAULT_SINGLE, emptyList(), text)
        }
        val squadParsed = normalizeSquadForProvider(rawParsed, provider, state.activeCustomProvider?.id, attachedImg, isImageRequest, directLocalSkill)
        val useSquadMultiEngine = shouldRouteViaSquadEngine(squadParsed, attachedImg)

        if (!isImageRequest && !directLocalSkill) {
            val validationError = validateSquadOrProviderKeys(
                state = state,
                provider = provider,
                parsed = squadParsed,
                attachedImage = attachedImg,
            )
            if (validationError != null) {
                _uiState.update { it.copy(statusBanner = validationError) }
                return
            }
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
            val docQuestion = if (useSquadMultiEngine) squadParsed.cleanPrompt else effectiveQuestion
            val topChunks = DocumentChunker.retrieveTopChunks(docQuestion, attachedDoc.chunks, limit = 4)
            "Document (${attachedDoc.name}) relevant excerpts:\n```\n${topChunks.joinToString("\n---\n")}\n```\n\nUser request: $docQuestion"
        } else {
            effectiveQuestion
        }

        _uiState.update { it.copy(attachedDoc = null, attachedImage = null) }

        executePromptTurn(
            displayUserText = displayUserText,
            modelUserText = modelUserPrompt,
            attachedImage = attachedImg,
            addUserMessageToDb = true,
            explicitSquadParsed = if (attachedDoc != null && useSquadMultiEngine) {
                squadParsed.copy(cleanPrompt = modelUserPrompt)
            } else {
                squadParsed
            },
        )
    }

    private fun normalizeSquadForProvider(
        parsed: ParsedSquadRequest,
        provider: AiProviderMode,
        activeCustomId: String?,
        attachedImage: AttachedImage?,
        isImageRequest: Boolean,
        runsLocalSkillDirectly: Boolean,
    ): ParsedSquadRequest {
        if (attachedImage != null || isImageRequest || runsLocalSkillDirectly) return parsed
        if (parsed.kind != SquadTurnKind.DEFAULT_SINGLE) return parsed
        return when (provider) {
            AiProviderMode.GROQ -> ParsedSquadRequest(SquadTurnKind.NAMED_DIRECT, listOf(SquadAgentId.FRIDAY), parsed.cleanPrompt)
            AiProviderMode.OPENROUTER -> ParsedSquadRequest(SquadTurnKind.NAMED_DIRECT, listOf(SquadAgentId.JARVIS), parsed.cleanPrompt)
            AiProviderMode.CUSTOM -> ParsedSquadRequest(
                SquadTurnKind.NAMED_DIRECT,
                listOf(SquadAgentId.CUSTOM),
                parsed.cleanPrompt,
                listOfNotNull(activeCustomId),
            )
            else -> parsed
        }
    }

    private fun shouldRouteViaSquadEngine(
        parsed: ParsedSquadRequest,
        attachedImage: AttachedImage?,
    ): Boolean {
        if (attachedImage != null) return false
        return when (parsed.kind) {
            SquadTurnKind.ALL_DIRECT, SquadTurnKind.DISCUSS -> true
            SquadTurnKind.NAMED_DIRECT -> parsed.targets != listOf(SquadAgentId.REET)
            SquadTurnKind.DEFAULT_SINGLE -> false
        }
    }

    private fun validateSquadOrProviderKeys(
        state: ReetUiState,
        provider: AiProviderMode,
        parsed: ParsedSquadRequest,
        attachedImage: AttachedImage?,
    ): String? {
        if (attachedImage != null) {
            val reetExplicit = parsed.kind == SquadTurnKind.NAMED_DIRECT && parsed.targets == listOf(SquadAgentId.REET)
            if (provider != AiProviderMode.GEMINI && !(reetExplicit && state.geminiApiKey.isNotBlank())) {
                return "Photo Vision needs Reet's Gemini API Key (add Gemini key in Settings or paste in Chat)."
            }
            return null
        }

        val membersList = CouncilRosterBuilder.buildMembers(
            geminiKey = state.geminiApiKey,
            geminiModel = state.geminiModel,
            groqKey = state.groqApiKey,
            openRouterKey = state.openRouterApiKey,
            openRouterModel = state.openRouterModel,
            groqModel = state.groqModel,
            customProviders = state.customProviders,
            onlySquadEnabledCustom = (parsed.kind != SquadTurnKind.NAMED_DIRECT),
            includeBuiltInFreeAgents = true,
        )
        val activeIds = membersList.map { it.agentId }.toSet()

        return when (parsed.kind) {
            SquadTurnKind.NAMED_DIRECT -> {
                if (parsed.targets == listOf(SquadAgentId.CUSTOM) && SquadAgentId.CUSTOM !in activeIds) {
                    "Settings -> Custom AI Providers mein koi AI link add karein."
                } else {
                    null
                }
            }
            SquadTurnKind.ALL_DIRECT -> null
            SquadTurnKind.DISCUSS -> null
            SquadTurnKind.DEFAULT_SINGLE -> when (provider) {
                AiProviderMode.CUSTOM -> if (state.activeCustomProvider == null) {
                    "Settings -> Custom AI Providers mein koi AI link add karein."
                } else {
                    null
                }
                else -> null
            }
        }
    }

    fun regenerateLastReply() {
        if (_uiState.value.isGenerating) return
        val msgs = _uiState.value.messages
        val lastMsg = msgs.lastOrNull() ?: return
        if (lastMsg.role != "assistant") return
        val userMsg = msgs.dropLast(1).lastOrNull { it.role == "user" } ?: return

        if (_uiState.value.isTemporaryChat) {
            _uiState.update { it.copy(messages = msgs.dropLast(1)) }
            executePromptTurn(
                displayUserText = userMsg.content,
                modelUserText = userMsg.content,
                attachedImage = null,
                addUserMessageToDb = false,
            )
            return
        }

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

    private fun formatSingleSpeaker(speakerTag: Triple<String, String, String>?, body: String): String {
        if (speakerTag == null) return body
        return CouncilMessageParser.format(speakerTag.first, speakerTag.second, speakerTag.third, body)
    }

    private fun makeStreamCallback(
        assistantMsgId: Long,
        speakerTag: Triple<String, String, String>? = null,
    ): suspend (String) -> Unit {
        var lastEmitAt = 0L
        return { partial ->
            val now = System.currentTimeMillis()
            if (now - lastEmitAt >= 45L) {
                lastEmitAt = now
                val formatted = formatSingleSpeaker(speakerTag, partial)
                _uiState.update { state ->
                    state.copy(
                        messages = state.messages.map { msg ->
                            if (msg.id == assistantMsgId) msg.copy(content = formatted) else msg
                        }
                    )
                }
            }
        }
    }

    private fun executePromptTurn(
        displayUserText: String,
        modelUserText: String,
        attachedImage: AttachedImage?,
        addUserMessageToDb: Boolean,
        explicitSquadParsed: ParsedSquadRequest? = null,
    ) {
        val stateSnapshot = _uiState.value
        val imagePrompt = if (attachedImage == null) ImagePromptDetector.extractImagePrompt(modelUserText) else null
        val localMatch = if (attachedImage == null && imagePrompt == null) {
            LocalSkillRouter.match(modelUserText, stateSnapshot.customSkills)
        } else {
            null
        }
        val runsLocalSkillDirectly = localMatch != null && localMatch.customPromptOverride == null
        val provider = stateSnapshot.resolvedProvider
        val squadParsed = explicitSquadParsed ?: run {
            val rawParsed = if (imagePrompt == null && !runsLocalSkillDirectly) {
                SquadRequestRouter.parse(modelUserText, stateSnapshot.activeSquadChip, provider, stateSnapshot.customProviders)
            } else {
                ParsedSquadRequest(SquadTurnKind.DEFAULT_SINGLE, emptyList(), modelUserText)
            }
            normalizeSquadForProvider(
                rawParsed,
                provider,
                stateSnapshot.activeCustomProvider?.id,
                attachedImage,
                imagePrompt != null,
                runsLocalSkillDirectly,
            )
        }
        val isSquadMultiTurn = !runsLocalSkillDirectly && imagePrompt == null && shouldRouteViaSquadEngine(squadParsed, attachedImage)
        val reetForcedSingle = !isSquadMultiTurn &&
            squadParsed.kind == SquadTurnKind.NAMED_DIRECT &&
            squadParsed.targets == listOf(SquadAgentId.REET)
        val effectiveUserPrompt = localMatch?.customPromptOverride
            ?: if (reetForcedSingle) squadParsed.cleanPrompt else modelUserText

        if (imagePrompt == null && !runsLocalSkillDirectly) {
            val err = validateSquadOrProviderKeys(
                state = stateSnapshot,
                provider = provider,
                parsed = squadParsed,
                attachedImage = attachedImage,
            )
            if (err != null) {
                _uiState.update { it.copy(statusBanner = err) }
                return
            }
        }

        generationJob = viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            val isTemp = stateSnapshot.isTemporaryChat
            val sessionId = if (isTemp) -1L else stateSnapshot.currentSessionId
            val isFirstMessage = stateSnapshot.messages.isEmpty()
            val historyRawBeforeSend = if (addUserMessageToDb) {
                stateSnapshot.messages
            } else {
                stateSnapshot.messages.dropLast(1)
            }

            val reetPreferredMode = if (stateSnapshot.geminiApiKey.isNotBlank()) AiProviderMode.GEMINI else AiProviderMode.FREE_CLOUD
            val effectiveSingleProviderForLabel = if (reetForcedSingle) reetPreferredMode else provider
            val singleSpeaker = when {
                runsLocalSkillDirectly -> Triple("Reet", "Local Tool", "reet")
                imagePrompt != null -> Triple("Reet", "Free Image AI", "reet")
                effectiveSingleProviderForLabel == AiProviderMode.FREE_CLOUD -> Triple("Reet", "Open-Source Free", "reet")
                effectiveSingleProviderForLabel == AiProviderMode.GROQ -> Triple(
                    "Friday",
                    if (stateSnapshot.groqApiKey.isNotBlank()) "Groq AI" else "Llama 3.2 Free",
                    "friday",
                )
                effectiveSingleProviderForLabel == AiProviderMode.OPENROUTER -> Triple(
                    "Jarvis",
                    if (stateSnapshot.openRouterApiKey.isNotBlank()) "OpenRouter Free" else "DeepSeek V4 Free",
                    "jarvis",
                )
                effectiveSingleProviderForLabel == AiProviderMode.CUSTOM -> Triple(
                    stateSnapshot.activeCustomProvider?.name ?: "Custom AI",
                    "Custom Link",
                    "custom",
                )
                else -> Triple("Reet", "Gemini AI", "reet")
            }
            val initialSinglePlaceholder = formatSingleSpeaker(singleSpeaker, "")

            var assistantMsgId = -1L
            val relevantMemories: List<MemoryEntry>
            var learnedBanner: String? = null

            if (isTemp) {
                relevantMemories = emptyList()
                val userTempId = tempMessageSeq--
                if (!isSquadMultiTurn) {
                    assistantMsgId = tempMessageSeq--
                }
                val nextMessages = buildList {
                    addAll(stateSnapshot.messages)
                    if (addUserMessageToDb) {
                        add(ChatMessage(id = userTempId, sessionId = -1L, role = "user", content = displayUserText))
                    }
                    if (!isSquadMultiTurn) {
                        add(ChatMessage(id = assistantMsgId, sessionId = -1L, role = "assistant", content = initialSinglePlaceholder))
                    }
                }
                _uiState.update {
                    it.copy(
                        messages = nextMessages,
                        isGenerating = true,
                        pendingAction = null,
                    )
                }
            } else {
                val newlyLearned = mutableListOf<String>()
                relevantMemories = withContext(Dispatchers.IO) {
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

                if (!isSquadMultiTurn) {
                    assistantMsgId = withContext(Dispatchers.IO) {
                        db.addMessage(sessionId, "assistant", initialSinglePlaceholder)
                    }
                }

                val refreshedMemories = withContext(Dispatchers.IO) { db.listMemories() }
                val refreshedSessions = withContext(Dispatchers.IO) { db.listSessions() }
                val updatedMessages = withContext(Dispatchers.IO) { db.getMessages(sessionId) }
                if (newlyLearned.isNotEmpty()) {
                    learnedBanner = "Memory saved: ${newlyLearned.first()}"
                    val newItems = refreshedMemories.filter { mem ->
                        newlyLearned.any { it.equals(mem.fact, ignoreCase = true) }
                    }
                    viewModelScope.launch {
                        FirebaseCloudSync.pushMemories(getApplication(), prefs, newItems)
                    }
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
            }

            val activeTools = PluginRegistry.activeToolsWithRemoteMcp(
                context = getApplication(),
                enablePhone = stateSnapshot.enablePhonePlugin,
                enableInstagram = stateSnapshot.enableInstagramPlugin,
                enableProductivity = stateSnapshot.enableProductivityPlugin,
                enableScreenControl = stateSnapshot.enableScreenControlPlugin,
                enableUtilities = stateSnapshot.enableUtilitiesPlugin,
                enableWorkspace = stateSnapshot.enableWorkspacePlugin,
                includeAgentCollab = true,
            )
            val memoryContext = MemoryEngine.formatMemoryContext(relevantMemories)
            val titlePrompt = if (isFirstMessage && !isTemp && addUserMessageToDb) displayUserText else null

            registerInterAiTurnDelegate(
                sessionId = sessionId,
                isTemp = isTemp,
                stateSnapshot = stateSnapshot,
                historyRaw = historyRawBeforeSend,
                memoryContext = memoryContext,
                activeTools = activeTools,
            )

            try {
                if (isSquadMultiTurn) {
                    executeCouncilDebateTurn(
                        sessionId = sessionId,
                        isTemp = isTemp,
                        stateSnapshot = stateSnapshot,
                        squadParsed = squadParsed,
                        historyBeforeSend = historyRawBeforeSend,
                        memoryContext = memoryContext,
                        activeTools = activeTools,
                        firstTurnTitlePrompt = titlePrompt,
                    )
                    return@launch
                }

                val historyBeforeSend = historyRawBeforeSend.map { msg ->
                    if (msg.role == "assistant") {
                        msg.copy(content = CouncilMessageParser.formatForViewerHistory(msg.content, singleSpeaker.first))
                    } else {
                        msg
                    }
                }

                val effectiveSingleProvider = if (reetForcedSingle) {
                    if (stateSnapshot.geminiApiKey.isNotBlank()) AiProviderMode.GEMINI else AiProviderMode.FREE_CLOUD
                } else {
                    provider
                }
                val singlePrompt = when (effectiveSingleProvider) {
                    AiProviderMode.GROQ -> AppPreferences.buildSquadIdentityPrompt(
                        agentName = "Friday",
                        engineLabel = if (stateSnapshot.groqApiKey.isNotBlank()) "Groq AI" else "Llama 3.2 Open-Source Free",
                        nickname = stateSnapshot.companionNickname,
                    )
                    AiProviderMode.OPENROUTER -> AppPreferences.buildSquadIdentityPrompt(
                        agentName = "Jarvis",
                        engineLabel = if (stateSnapshot.openRouterApiKey.isNotBlank()) "OpenRouter Free" else "DeepSeek V4 Open-Source Free",
                        nickname = stateSnapshot.companionNickname,
                    )
                    else -> AppPreferences.buildSquadIdentityPrompt(
                        agentName = "Reet",
                        engineLabel = if (effectiveSingleProvider == AiProviderMode.FREE_CLOUD || stateSnapshot.geminiApiKey.isBlank()) {
                            "Free Open-Source AI"
                        } else {
                            "Gemini AI"
                        },
                        nickname = stateSnapshot.companionNickname,
                        basePrompt = stateSnapshot.systemPrompt,
                    )
                } + "\nWorkspace folder active: '${stateSnapshot.activeWorkspaceName}'. Use ask_teammate to consult Friday/Jarvis/Reet or ws_*/github_* tools when building apps, running terminal commands, or pushing to GitHub."

                val modelLabel = when {
                    runsLocalSkillDirectly -> "Local Skill"
                    imagePrompt != null -> "Free Image AI"
                    effectiveSingleProvider == AiProviderMode.FREE_CLOUD -> "Reet • Free Open AI"
                    effectiveSingleProvider == AiProviderMode.GROQ -> if (stateSnapshot.groqApiKey.isNotBlank()) {
                        "Friday • ${stateSnapshot.groqModel}"
                    } else {
                        "Friday • Llama 3.2 Free"
                    }
                    effectiveSingleProvider == AiProviderMode.OPENROUTER -> if (stateSnapshot.openRouterApiKey.isNotBlank()) {
                        "Jarvis • ${stateSnapshot.openRouterModel}"
                    } else {
                        "Jarvis • DeepSeek V4 Free"
                    }
                    else -> "Reet • ${stateSnapshot.geminiModel}"
                }

                try {
                    val activeAgentKey = when (effectiveSingleProvider) {
                        AiProviderMode.GROQ -> AiPluginRecord.AGENT_FRIDAY
                        AiProviderMode.OPENROUTER -> AiPluginRecord.AGENT_JARVIS
                        AiProviderMode.CUSTOM -> AiPluginRecord.AGENT_CUSTOM
                        else -> AiPluginRecord.AGENT_REET
                    }
                    val reetPluginCtx = if (!runsLocalSkillDirectly && imagePrompt == null) {
                        ModelPluginsExecutor.resolveForAgent(
                            context = getApplication(),
                            prefs = prefs,
                            plugins = stateSnapshot.aiPlugins,
                            agentKey = activeAgentKey,
                            userText = effectiveUserPrompt,
                        )
                    } else {
                        com.reet.assistant.plugins.ResolvedAgentPluginContext()
                    }
                    val finalReetSys = if (reetPluginCtx.systemAddendum.isNotBlank()) {
                        "$singlePrompt\n\n${reetPluginCtx.systemAddendum}"
                    } else {
                        singlePrompt
                    }
                    val finalReetUser = if (reetPluginCtx.webhookFacts.isNotBlank()) {
                        "${reetPluginCtx.webhookFacts}\n\nUser request:\n$effectiveUserPrompt"
                    } else {
                        effectiveUserPrompt
                    }

                    var resolvedEngineNote: String? = null
                    val streamCb = makeStreamCallback(assistantMsgId, singleSpeaker)

                    suspend fun runFastGroqOrFree(
                        agentName: String,
                        role: FreeAgentRole,
                    ): GeminiTurnResult.FinalText {
                        if (stateSnapshot.fastGroqFallbackForSquad && stateSnapshot.groqApiKey.isNotBlank()) {
                            try {
                                val borrowed = OpenAiModelCatalog.pickGroqModelForAgent(
                                    availableIds = stateSnapshot.discoveredGroqModels,
                                    preferredGroqModel = stateSnapshot.groqModel,
                                    agentName = agentName,
                                )
                                resolvedEngineNote = "$agentName • Fast Groq (${borrowed.substringAfterLast('/')})"
                                return PollinationsFreeClient.generateGroqChat(
                                    apiKey = stateSnapshot.groqApiKey,
                                    modelName = borrowed,
                                    systemPrompt = finalReetSys,
                                    history = historyBeforeSend,
                                    memoryContext = memoryContext,
                                    userMessage = finalReetUser,
                                    context = getApplication(),
                                    prefs = prefs,
                                    activeTools = activeTools,
                                    onPartialText = streamCb,
                                )
                            } catch (gErr: Exception) {
                                if (gErr is CancellationException) throw gErr
                            }
                        }
                        val freeRes = OpenSourceFreeClient.generateForRole(
                            role = role,
                            systemPrompt = finalReetSys,
                            history = historyBeforeSend,
                            memoryContext = memoryContext,
                            userMessage = finalReetUser,
                            context = getApplication(),
                            prefs = prefs,
                            activeTools = activeTools,
                            onPartialText = streamCb,
                        )
                        resolvedEngineNote = "$agentName • ${freeRes.engineLabel}"
                        return GeminiTurnResult.FinalText(freeRes.text, reetPluginCtx.usedPluginNames, emptyList())
                    }

                    val turnResult = when {
                        localMatch != null && runsLocalSkillDirectly -> {
                            val toolOutput = PluginRegistry.executeTool(
                                context = getApplication(),
                                prefs = prefs,
                                toolName = localMatch.toolName,
                                args = localMatch.args,
                            )
                            GeminiTurnResult.FinalText(
                                text = toolOutput,
                                toolsUsed = listOf(localMatch.toolName),
                                citations = emptyList(),
                            )
                        }
                        imagePrompt != null -> {
                            streamCb.invoke("Creating image for \"$imagePrompt\"...")
                            val outFile = ImageGenClient.generateImageToLocalFile(getApplication(), imagePrompt)
                            val tag = ImageMessageParser.formatTag(outFile.absolutePath, imagePrompt)
                            GeminiTurnResult.FinalText(
                                text = "$tag\nYe lo ${stateSnapshot.companionNickname}, image ready hai!",
                                toolsUsed = listOf("image_gen"),
                                citations = emptyList(),
                            )
                        }
                        reetPluginCtx.directOutput != null -> {
                            GeminiTurnResult.FinalText(
                                text = reetPluginCtx.directOutput,
                                toolsUsed = reetPluginCtx.usedPluginNames,
                                citations = emptyList(),
                            )
                        }
                        effectiveSingleProvider == AiProviderMode.FREE_CLOUD ||
                            (effectiveSingleProvider == AiProviderMode.GEMINI && stateSnapshot.geminiApiKey.isBlank() && attachedImage == null) -> {
                            withContext(AgentCallContextElement("Reet", 0, listOf("Reet"))) {
                                runFastGroqOrFree("Reet", FreeAgentRole.REET)
                            }
                        }
                        effectiveSingleProvider == AiProviderMode.GROQ -> {
                            withContext(AgentCallContextElement("Friday", 0, listOf("Friday"))) {
                                if (stateSnapshot.groqApiKey.isBlank()) {
                                    val freeRes = OpenSourceFreeClient.generateForRole(
                                        role = FreeAgentRole.FRIDAY,
                                        systemPrompt = finalReetSys,
                                        history = historyBeforeSend,
                                        memoryContext = memoryContext,
                                        userMessage = finalReetUser,
                                        context = getApplication(),
                                        prefs = prefs,
                                        activeTools = activeTools,
                                        onPartialText = streamCb,
                                    )
                                    resolvedEngineNote = "Friday • ${freeRes.engineLabel}"
                                    GeminiTurnResult.FinalText(freeRes.text, reetPluginCtx.usedPluginNames, emptyList())
                                } else {
                                    try {
                                        PollinationsFreeClient.generateGroqChat(
                                            apiKey = stateSnapshot.groqApiKey,
                                            modelName = stateSnapshot.groqModel,
                                            systemPrompt = finalReetSys,
                                            history = historyBeforeSend,
                                            memoryContext = memoryContext,
                                            userMessage = finalReetUser,
                                            context = getApplication(),
                                            prefs = prefs,
                                            activeTools = activeTools,
                                            onModelAutoSwitched = { newModel ->
                                                prefs.groqModel = newModel
                                                _uiState.update {
                                                    it.copy(
                                                        groqModel = newModel,
                                                        statusBanner = "Friday model auto-switched to: $newModel",
                                                    )
                                                }
                                            },
                                            onPartialText = streamCb,
                                        )
                                    } catch (e: Exception) {
                                        if (e is CancellationException) throw e
                                        val freeRes = OpenSourceFreeClient.generateForRole(
                                            role = FreeAgentRole.FRIDAY,
                                            systemPrompt = finalReetSys,
                                            history = historyBeforeSend,
                                            memoryContext = memoryContext,
                                            userMessage = finalReetUser,
                                            context = getApplication(),
                                            prefs = prefs,
                                            activeTools = activeTools,
                                            onPartialText = streamCb,
                                        )
                                        resolvedEngineNote = "Friday • ${freeRes.engineLabel}"
                                        GeminiTurnResult.FinalText(freeRes.text, reetPluginCtx.usedPluginNames, emptyList())
                                    }
                                }
                            }
                        }
                        effectiveSingleProvider == AiProviderMode.OPENROUTER -> {
                            withContext(AgentCallContextElement("Jarvis", 0, listOf("Jarvis"))) {
                                if (stateSnapshot.openRouterApiKey.isBlank()) {
                                    runFastGroqOrFree("Jarvis", FreeAgentRole.JARVIS)
                                } else {
                                    try {
                                        PollinationsFreeClient.generateOpenRouterChat(
                                            apiKey = stateSnapshot.openRouterApiKey,
                                            modelName = stateSnapshot.openRouterModel,
                                            systemPrompt = finalReetSys,
                                            history = historyBeforeSend,
                                            memoryContext = memoryContext,
                                            userMessage = finalReetUser,
                                            context = getApplication(),
                                            prefs = prefs,
                                            activeTools = activeTools,
                                            onModelAutoSwitched = { newModel ->
                                                prefs.openRouterModel = newModel
                                                _uiState.update {
                                                    it.copy(
                                                        openRouterModel = newModel,
                                                        statusBanner = "Jarvis model auto-switched to: $newModel",
                                                    )
                                                }
                                            },
                                            onPartialText = streamCb,
                                        )
                                    } catch (e: Exception) {
                                        if (e is CancellationException) throw e
                                        runFastGroqOrFree("Jarvis", FreeAgentRole.JARVIS)
                                    }
                                }
                            }
                        }
                        else -> {
                            withContext(AgentCallContextElement("Reet", 0, listOf("Reet"))) {
                                try {
                                    CloudHybridClient.generateWithPlugins(
                                        context = getApplication(),
                                        prefs = prefs,
                                        apiKey = stateSnapshot.geminiApiKey,
                                        modelName = stateSnapshot.geminiModel,
                                        systemPrompt = finalReetSys,
                                        history = historyBeforeSend,
                                        memoryContext = memoryContext,
                                        userMessage = finalReetUser,
                                        attachedImage = attachedImage,
                                        activeTools = activeTools,
                                        enableWebSearch = stateSnapshot.enableWebSearch,
                                        onModelAutoSwitched = { newModel ->
                                            prefs.geminiModel = newModel
                                            _uiState.update {
                                                it.copy(
                                                    geminiModel = newModel,
                                                    statusBanner = "Reet model auto-switched to: $newModel",
                                                )
                                            }
                                        },
                                        onPartialText = streamCb,
                                    )
                                } catch (e: Exception) {
                                    if (e is CancellationException || attachedImage != null) throw e
                                    runFastGroqOrFree("Reet", FreeAgentRole.REET)
                                }
                            }
                        }
                    }
                    val finalModelLabel = resolvedEngineNote ?: when {
                        runsLocalSkillDirectly -> "Local Skill"
                        imagePrompt != null -> "Free Image AI"
                        effectiveSingleProvider == AiProviderMode.FREE_CLOUD -> "Reet • Free Open AI"
                        effectiveSingleProvider == AiProviderMode.GROQ -> "Friday • ${prefs.groqModel}"
                        effectiveSingleProvider == AiProviderMode.OPENROUTER -> "Jarvis • ${prefs.openRouterModel}"
                        else -> "Reet • ${prefs.geminiModel}"
                    }
                    handleTurnResult(
                        sessionId = sessionId,
                        assistantMsgId = assistantMsgId,
                        startedAt = startedAt,
                        geminiModel = finalModelLabel.ifBlank { modelLabel },
                        firstTurnTitlePrompt = titlePrompt,
                        result = turnResult,
                        allowSmartTitle = imagePrompt == null && !runsLocalSkillDirectly && stateSnapshot.geminiApiKey.isNotBlank(),
                        speakerTag = singleSpeaker,
                    )
                } catch (_: CancellationException) {
                    val currentPartial = CouncilMessageParser.stripTag(
                        _uiState.value.messages
                            .firstOrNull { it.id == assistantMsgId }
                            ?.content
                            .orEmpty()
                    ).let { body ->
                        if (body.isBlank() || body.startsWith("Waiting ")) "(Stopped)" else body
                    }
                    finishAssistantMessage(
                        sessionId,
                        assistantMsgId,
                        formatSingleSpeaker(singleSpeaker, currentPartial),
                        "Stopped",
                        emptyList(),
                    )
                } catch (e: Exception) {
                    val errText = if (imagePrompt != null || runsLocalSkillDirectly || effectiveSingleProvider != AiProviderMode.GEMINI) {
                        e.message ?: "Request failed"
                    } else {
                        "Gemini error: ${e.message ?: "Request failed"}"
                    }
                    finishAssistantMessage(
                        sessionId,
                        assistantMsgId,
                        formatSingleSpeaker(singleSpeaker, errText),
                        "Error",
                        emptyList(),
                    )
                }
            } finally {
                InterAiAgentBus.registerDelegate(null)
            }
        }
    }

    private fun handlePrivateKeyPaste(detected: DetectedApiKeys) {
        detected.geminiKey?.let { prefs.geminiApiKey = it }
        detected.groqKey?.let { prefs.groqApiKey = it }
        detected.openRouterKey?.let { prefs.openRouterApiKey = it }
        detected.githubToken?.let { prefs.githubToken = it }
        if (prefs.aiProvider == AiProviderMode.FREE_CLOUD.prefValue) {
            prefs.aiProvider = AiProviderMode.AUTO.prefValue
        }
        val nextProviderMode = AiProviderMode.fromPref(prefs.aiProvider)
        val state = _uiState.value
        val updatedGemini = prefs.geminiApiKey
        val updatedGroq = prefs.groqApiKey
        val updatedOpenRouter = prefs.openRouterApiKey
        val updatedGithub = prefs.githubToken
        val roster = CouncilRosterBuilder.buildMembers(
            geminiKey = updatedGemini,
            geminiModel = state.geminiModel,
            groqKey = updatedGroq,
            openRouterKey = updatedOpenRouter,
            openRouterModel = state.openRouterModel,
            groqModel = state.groqModel,
            customProviders = state.customProviders,
            includeBuiltInFreeAgents = true,
            fastGroqFallbackForSquad = state.fastGroqFallbackForSquad,
            availableGroqModels = state.discoveredGroqModels,
        )
        val savedLines = buildList {
            detected.geminiKey?.let {
                add("• **Reet (Gemini AI)** key saved: `${ApiKeyPasteDetector.maskKey(it)}`")
            }
            detected.groqKey?.let {
                add("• **Friday (Groq AI)** key saved: `${ApiKeyPasteDetector.maskKey(it)}`")
            }
            detected.openRouterKey?.let {
                add("• **Jarvis (OpenRouter Free)** key saved: `${ApiKeyPasteDetector.maskKey(it)}`")
            }
            detected.githubToken?.let {
                add("• **GitHub Personal Token** saved: `${ApiKeyPasteDetector.maskKey(it)}`")
            }
        }.joinToString("\n")

        val owner = state.companionNickname
        val teamReady = if (roster.isNotEmpty()) {
            "Active Team (${roster.size}): ${roster.joinToString(", ") { "${it.displayName} (${it.roleLabel})" }}.\n\n$owner, ab aap kisi ka bhi naam lekar baat kar sakte hain:\n• `Friday ye batao` (sirf Friday)\n• `Jarvis ye batao` (sirf Jarvis)\n• `All javab do` (sabhi jawab denge)\n• `Apas main discuss karke javab do` (team aapas mein baat karke final answer degi)"
        } else {
            "Key private device storage mein save ho gayi hai."
        }
        val confirmationMarkdown = CouncilMessageParser.format(
            "Reet",
            "Private Key Setup",
            "reet",
            "🔒 **Credentials Saved Privately (Phone Only)**\n\n$savedLines\n\n_Security ke liye aapki key/token chat history par nahi jaati._\n\n$teamReady",
        )

        if (state.isTemporaryChat) {
            val confirmMsg = ChatMessage(
                id = tempMessageSeq--,
                sessionId = -1L,
                role = "assistant",
                content = confirmationMarkdown,
                responseMeta = "Private Key Setup",
            )
            _uiState.update {
                it.copy(
                    geminiApiKey = updatedGemini,
                    groqApiKey = updatedGroq,
                    openRouterApiKey = updatedOpenRouter,
                    githubToken = updatedGithub,
                    aiProvider = nextProviderMode,
                    messages = it.messages + confirmMsg,
                    statusBanner = "Saved privately on device!",
                )
            }
            if (detected.geminiKey != null) {
                syncDiscoveredGeminiModelsAsync(updatedGemini, showFeedback = false)
            }
            if (detected.groqKey != null) {
                syncDiscoveredGroqModelsAsync(updatedGroq, showFeedback = false)
            }
            return
        }

        viewModelScope.launch {
            val sessionId = state.currentSessionId
            val updatedMsgs = withContext(Dispatchers.IO) {
                db.addMessage(sessionId, "assistant", confirmationMarkdown, "Private Key Setup")
                db.getMessages(sessionId)
            }
            _uiState.update {
                it.copy(
                    geminiApiKey = updatedGemini,
                    groqApiKey = updatedGroq,
                    openRouterApiKey = updatedOpenRouter,
                    githubToken = updatedGithub,
                    aiProvider = nextProviderMode,
                    messages = updatedMsgs,
                    statusBanner = "Saved privately on device!",
                )
            }
            if (detected.geminiKey != null) {
                syncDiscoveredGeminiModelsAsync(updatedGemini, showFeedback = false)
            }
            if (detected.groqKey != null) {
                syncDiscoveredGroqModelsAsync(updatedGroq, showFeedback = false)
            }
        }
    }

    private fun registerInterAiTurnDelegate(
        sessionId: Long,
        isTemp: Boolean,
        stateSnapshot: ReetUiState,
        historyRaw: List<ChatMessage>,
        memoryContext: String,
        activeTools: List<PluginToolSpec>,
    ) {
        val bubbleMutex = Mutex()
        InterAiAgentBus.registerDelegate(
            object : TeammateAskDelegate {
                override suspend fun askTeammate(
                    fromAgent: String,
                    targetTeammate: String,
                    prompt: String,
                ): String {
                    val roster = CouncilRosterBuilder.buildMembers(
                        geminiKey = stateSnapshot.geminiApiKey,
                        geminiModel = stateSnapshot.geminiModel,
                        groqKey = stateSnapshot.groqApiKey,
                        openRouterKey = stateSnapshot.openRouterApiKey,
                        openRouterModel = stateSnapshot.openRouterModel,
                        groqModel = stateSnapshot.groqModel,
                        customProviders = stateSnapshot.customProviders,
                        onlySquadEnabledCustom = false,
                        includeBuiltInFreeAgents = true,
                        fastGroqFallbackForSquad = stateSnapshot.fastGroqFallbackForSquad,
                        availableGroqModels = stateSnapshot.discoveredGroqModels,
                    )
                    val targetMember = roster.firstOrNull { it.displayName.equals(targetTeammate, ignoreCase = true) }
                        ?: return "Teammate '$targetTeammate' is currently unavailable."

                    val stage = "Asked by $fromAgent • ${targetMember.roleLabel}"
                    val initialBody = CouncilMessageParser.format(
                        targetMember.displayName,
                        stage,
                        targetMember.accentKey,
                        "Thinking...",
                    )
                    val msgId = bubbleMutex.withLock {
                        val id = if (isTemp) {
                            tempMessageSeq--
                        } else {
                            withContext(Dispatchers.IO) {
                                db.addMessage(sessionId, "assistant", initialBody)
                            }
                        }
                        _uiState.update { s ->
                            s.copy(
                                messages = s.messages + ChatMessage(
                                    id = id,
                                    sessionId = sessionId,
                                    role = "assistant",
                                    content = initialBody,
                                )
                            )
                        }
                        id
                    }

                    val t0 = System.currentTimeMillis()
                    var lastPush = 0L
                    val teammateSys = AppPreferences.buildSquadIdentityPrompt(
                        agentName = targetMember.displayName,
                        engineLabel = targetMember.roleLabel,
                        nickname = stateSnapshot.companionNickname,
                    ) + "\nYour teammate $fromAgent sent you a direct request. Reply clearly and helpfully for $fromAgent and owner ${stateSnapshot.companionNickname}."
                    val viewerHist = historyRaw.map { m ->
                        if (m.role == "assistant") {
                            m.copy(content = CouncilMessageParser.formatForViewerHistory(m.content, targetMember.displayName))
                        } else {
                            m
                        }
                    }

                    val reply = try {
                        AiCouncilEngine.callMember(
                            context = getApplication(),
                            prefs = prefs,
                            geminiKey = stateSnapshot.geminiApiKey,
                            groqKey = stateSnapshot.groqApiKey,
                            openRouterKey = stateSnapshot.openRouterApiKey,
                            groqModel = stateSnapshot.groqModel,
                            fastGroqFallbackForSquad = stateSnapshot.fastGroqFallbackForSquad,
                            availableGroqModels = stateSnapshot.discoveredGroqModels,
                            member = targetMember,
                            systemPrompt = teammateSys,
                            history = viewerHist,
                            memoryContext = memoryContext,
                            userPrompt = "Prompt from teammate $fromAgent:\n$prompt",
                            aiPlugins = stateSnapshot.aiPlugins,
                            activeTools = activeTools.filter { it.name != "ask_teammate" },
                            onNeedsConfirmation = { pending ->
                                pendingTurnContext = PendingTurnContext(
                                    sessionId = sessionId,
                                    assistantMsgId = msgId,
                                    startedAt = t0,
                                    firstTurnTitlePrompt = null,
                                    result = pending,
                                )
                                _uiState.update {
                                    it.copy(
                                        isGenerating = false,
                                        pendingAction = pending.pendingAction,
                                    )
                                }
                            },
                        ) { partial ->
                            val now = System.currentTimeMillis()
                            if (now - lastPush >= 65L) {
                                lastPush = now
                                val formatted = CouncilMessageParser.format(
                                    targetMember.displayName,
                                    stage,
                                    targetMember.accentKey,
                                    partial,
                                )
                                _uiState.update { s ->
                                    s.copy(messages = s.messages.map { m -> if (m.id == msgId) m.copy(content = formatted) else m })
                                }
                            }
                        }
                    } catch (e: SquadPendingConfirmationException) {
                        throw e
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        "($targetTeammate error: ${e.message ?: "Failed"})"
                    }.let(CouncilMessageParser::stripAccidentalSpeakerPrefix).ifBlank { "(No response)" }

                    val sec = (System.currentTimeMillis() - t0) / 1000.0
                    val finalFormatted = CouncilMessageParser.format(targetMember.displayName, stage, targetMember.accentKey, reply)
                    val meta = "%.1fs • Collaborated".format(sec)
                    if (!isTemp && sessionId > 0L) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            db.updateMessageContent(msgId, finalFormatted, meta)
                        }
                    }
                    _uiState.update { s ->
                        s.copy(messages = s.messages.map { m -> if (m.id == msgId) m.copy(content = finalFormatted, responseMeta = meta) else m })
                    }
                    return "${targetMember.displayName} replied:\n$reply"
                }
            }
        )
    }

    private suspend fun executeCouncilDebateTurn(
        sessionId: Long,
        isTemp: Boolean,
        stateSnapshot: ReetUiState,
        squadParsed: ParsedSquadRequest,
        historyBeforeSend: List<ChatMessage>,
        memoryContext: String,
        activeTools: List<PluginToolSpec>,
        firstTurnTitlePrompt: String?,
    ) {
        val bubbleMutex = Mutex()
        val councilBubbleIds = mutableListOf<Long>()
        val finalContentById = mutableMapOf<Long, Pair<String, String>>()
        try {
            val squadResult = AiCouncilEngine.runSquadTurn(
                context = getApplication(),
                prefs = prefs,
                kind = squadParsed.kind,
                requestedTargets = squadParsed.targets,
                requestedCustomIds = squadParsed.customProviderIds,
                geminiKey = stateSnapshot.geminiApiKey,
                geminiModel = stateSnapshot.geminiModel,
                groqKey = stateSnapshot.groqApiKey,
                groqModel = stateSnapshot.groqModel,
                openRouterKey = stateSnapshot.openRouterApiKey,
                openRouterModel = stateSnapshot.openRouterModel,
                customProviders = stateSnapshot.customProviders,
                activeCustomProviderId = stateSnapshot.activeCustomProviderId,
                aiPlugins = stateSnapshot.aiPlugins,
                activeTools = activeTools,
                fastGroqFallbackForSquad = stateSnapshot.fastGroqFallbackForSquad,
                availableGroqModels = stateSnapshot.discoveredGroqModels,
                ownerNickname = stateSnapshot.companionNickname,
                reetBaseSystemPrompt = stateSnapshot.systemPrompt,
                history = historyBeforeSend,
                memoryContext = memoryContext,
                userQuestion = squadParsed.cleanPrompt,
                onModelAutoSwitched = { backend, newModel, customId ->
                    when (backend) {
                        CouncilBackend.GROQ -> _uiState.update {
                            it.copy(groqModel = newModel, statusBanner = "Friday model auto-switched to: $newModel")
                        }
                        CouncilBackend.OPENROUTER -> _uiState.update {
                            it.copy(openRouterModel = newModel, statusBanner = "Jarvis model auto-switched to: $newModel")
                        }
                        CouncilBackend.CUSTOM -> {
                            val updatedList = prefs.customProviders.map { cp ->
                                if (cp.id == customId) cp.copy(modelId = newModel) else cp
                            }
                            prefs.customProviders = updatedList
                            _uiState.update {
                                it.copy(
                                    customProviders = updatedList,
                                    statusBanner = "Custom provider model auto-set to: $newModel",
                                )
                            }
                        }
                        CouncilBackend.GEMINI -> _uiState.update {
                            it.copy(geminiModel = newModel, statusBanner = "Reet model auto-switched to: $newModel")
                        }
                        CouncilBackend.FREE_OPEN -> Unit
                    }
                },
                onNeedsConfirmation = { pending, msgId, t0, _member ->
                    pendingTurnContext = PendingTurnContext(
                        sessionId = sessionId,
                        assistantMsgId = msgId,
                        startedAt = t0,
                        firstTurnTitlePrompt = firstTurnTitlePrompt,
                        result = pending,
                    )
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            pendingAction = pending.pendingAction,
                        )
                    }
                },
                onCreateBubble = { _, _, _, initialBody ->
                    bubbleMutex.withLock {
                        val newId = if (isTemp) {
                            tempMessageSeq--
                        } else {
                            withContext(Dispatchers.IO) {
                                db.addMessage(sessionId, "assistant", initialBody)
                            }
                        }
                        councilBubbleIds.add(newId)
                        _uiState.update { state ->
                            state.copy(
                                messages = state.messages + ChatMessage(
                                    id = newId,
                                    sessionId = sessionId,
                                    role = "assistant",
                                    content = initialBody,
                                )
                            )
                        }
                        newId
                    }
                },
                onUpdateBubble = { msgId, formattedContent ->
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { msg ->
                                if (msg.id == msgId) msg.copy(content = formattedContent) else msg
                            }
                        )
                    }
                },
                onFinalizeBubble = { msgId, formattedContent, meta ->
                    val clean = formattedContent.trim()
                    bubbleMutex.withLock {
                        finalContentById[msgId] = clean to meta
                    }
                    if (!isTemp && sessionId > 0L) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            db.updateMessageContent(msgId, clean, meta)
                        }
                    }
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { msg ->
                                if (msg.id == msgId) msg.copy(content = clean, responseMeta = meta) else msg
                            }
                        )
                    }
                },
            )
            refreshAndFinishPostTurn(
                sessionId = sessionId,
                focusMessageId = squadResult.finalMessageId,
                replyTextForExtras = squadResult.finalReplyText,
                firstTurnTitlePrompt = firstTurnTitlePrompt,
                allowSmartTitle = stateSnapshot.geminiApiKey.isNotBlank(),
                optionalBanner = if (squadResult.missingTargetHints.isNotEmpty() && squadParsed.kind != SquadTurnKind.NAMED_DIRECT) {
                    "Key add karke poori team chalayein: ${squadResult.missingTargetHints.joinToString(", ")}"
                } else {
                    null
                },
            )
        } catch (e: SquadPendingConfirmationException) {
            // Confirmation UI already surfaced by onNeedsConfirmation; keep pending state.
            // Do not call finalizeInterruptedCouncilTurn because they clear pendingAction.
            return
        } catch (_: CancellationException) {
            finalizeInterruptedCouncilTurn(
                sessionId = sessionId,
                isTemp = isTemp,
                bubbleIds = councilBubbleIds,
                finalizedMap = finalContentById,
                statusMeta = "Stopped",
                fallbackNote = "(Stopped)",
            )
        } catch (e: Exception) {
            finalizeInterruptedCouncilTurn(
                sessionId = sessionId,
                isTemp = isTemp,
                bubbleIds = councilBubbleIds,
                finalizedMap = finalContentById,
                statusMeta = "Error",
                fallbackNote = "Squad error: ${e.message ?: "Request failed"}",
            )
        }
    }

    private suspend fun finalizeInterruptedCouncilTurn(
        sessionId: Long,
        isTemp: Boolean,
        bubbleIds: List<Long>,
        finalizedMap: Map<Long, Pair<String, String>>,
        statusMeta: String,
        fallbackNote: String,
    ) {
        val currentMsgs = _uiState.value.messages.associateBy { it.id }
        val unfinishedIds = bubbleIds.filter { it !in finalizedMap }
        val resolvedUnfinished = unfinishedIds.associateWith { id ->
            val existing = currentMsgs[id]?.content.orEmpty()
            val parsed = CouncilMessageParser.parse(existing)
            val cleanBody = parsed.cleanBody.let { body ->
                if (body.isBlank() ||
                    body == "Thinking..." ||
                    body.startsWith("Reviewing ") ||
                    body.startsWith("Combining best points") ||
                    body.startsWith("Waiting ")
                ) {
                    fallbackNote
                } else {
                    body
                }
            }
            if (parsed.speaker != null) {
                CouncilMessageParser.format(parsed.speaker, parsed.stage, parsed.accentKey, cleanBody)
            } else {
                cleanBody
            }
        }
        withContext(NonCancellable + Dispatchers.IO) {
            if (!isTemp && sessionId > 0L) {
                for ((id, formatted) in resolvedUnfinished) {
                    db.updateMessageContent(id, formatted, statusMeta)
                }
                if (bubbleIds.isEmpty()) {
                    db.addMessage(sessionId, "assistant", fallbackNote, statusMeta)
                }
            }
        }
        val refreshedMsgs = if (!isTemp && sessionId > 0L) {
            withContext(NonCancellable + Dispatchers.IO) { db.getMessages(sessionId) }
        } else {
            null
        }
        _uiState.update { state ->
            val updated = refreshedMsgs ?: state.messages.map { msg ->
                val resolved = resolvedUnfinished[msg.id]
                if (resolved != null) {
                    msg.copy(content = resolved, responseMeta = statusMeta)
                } else {
                    msg
                }
            }.let { list ->
                if (bubbleIds.isEmpty()) {
                    list + ChatMessage(id = tempMessageSeq--, sessionId = sessionId, role = "assistant", content = fallbackNote, responseMeta = statusMeta)
                } else {
                    list
                }
            }
            state.copy(
                messages = updated,
                isGenerating = false,
                pendingAction = null,
            )
        }
    }

    private suspend fun refreshAndFinishPostTurn(
        sessionId: Long,
        focusMessageId: Long,
        replyTextForExtras: String,
        firstTurnTitlePrompt: String?,
        allowSmartTitle: Boolean,
        optionalBanner: String? = null,
    ) {
        val refreshBundle = withContext(NonCancellable + Dispatchers.IO) {
            val msgs = if (sessionId > 0L) db.getMessages(sessionId) else null
            PostTurnRefreshBundle(
                messages = msgs,
                tasks = db.listTasks(includeDone = true),
                habits = db.listHabits(),
                expenses = db.listExpenses(),
                stats = db.getExpenseStats(),
                weekly = db.getLast7DaysExpenses(),
            )
        }
        val latestMsgs = refreshBundle.messages
        _uiState.update { state ->
            state.copy(
                messages = latestMsgs ?: state.messages,
                systemPrompt = prefs.systemPrompt,
                tasks = refreshBundle.tasks,
                habits = refreshBundle.habits,
                expenses = refreshBundle.expenses,
                expenseStats = refreshBundle.stats,
                weeklySpendPoints = refreshBundle.weekly,
                isGenerating = false,
                pendingAction = null,
                statusBanner = optionalBanner ?: state.statusBanner,
            )
        }
        if (sessionId > 0L && prefs.firebaseAutoSync && _uiState.value.firebaseUserEmail != null) {
            val activeSession = _uiState.value.sessions.firstOrNull { it.id == sessionId }
            val msgs = latestMsgs.orEmpty()
            if (activeSession != null && msgs.isNotEmpty()) {
                viewModelScope.launch {
                    FirebaseCloudSync.pushSession(getApplication(), prefs, activeSession, msgs)
                }
            }
        }
        triggerPostReplyExtras(sessionId, focusMessageId, replyTextForExtras, firstTurnTitlePrompt, allowSmartTitle)
    }

    private fun triggerPostReplyExtras(
        sessionId: Long,
        assistantMsgId: Long,
        replyText: String,
        firstTurnTitlePrompt: String?,
        allowSmartTitle: Boolean,
    ) {
        if (firstTurnTitlePrompt != null && sessionId > 0L && allowSmartTitle) {
            val apiKey = _uiState.value.geminiApiKey
            val modelId = _uiState.value.geminiModel
            viewModelScope.launch {
                val smartTitle = CloudHybridClient.generateSmartTitle(apiKey, firstTurnTitlePrompt, replyText, modelId)
                if (!smartTitle.isNullOrBlank()) {
                    val updatedSessions = withContext(Dispatchers.IO) {
                        if (db.listSessions().any { it.id == sessionId }) {
                            db.updateSessionTitle(sessionId, smartTitle)
                        }
                        db.listSessions()
                    }
                    _uiState.update { it.copy(sessions = updatedSessions) }
                }
            }
        }
        val shouldSpeakReply = _uiState.value.handsFreeVoice || speakNextReplyFromWake
        speakNextReplyFromWake = false
        if (shouldSpeakReply) {
            _uiState.update { it.copy(speakingMessageId = assistantMsgId) }
            voiceHelper.speak(CouncilMessageParser.stripTag(replyText), prefs.voiceRate)
        }
    }

    fun resolvePendingAction(approved: Boolean) {
        val pendingCtx = pendingTurnContext ?: return
        pendingTurnContext = null
        val stateSnapshot = _uiState.value

        generationJob = viewModelScope.launch {
            _uiState.update { it.copy(pendingAction = null, isGenerating = true) }
            val activeTools = PluginRegistry.activeToolsWithRemoteMcp(
                context = getApplication(),
                enablePhone = stateSnapshot.enablePhonePlugin,
                enableInstagram = stateSnapshot.enableInstagramPlugin,
                enableProductivity = stateSnapshot.enableProductivityPlugin,
                enableScreenControl = stateSnapshot.enableScreenControlPlugin,
                enableUtilities = stateSnapshot.enableUtilitiesPlugin,
                enableWorkspace = stateSnapshot.enableWorkspacePlugin,
                includeAgentCollab = true,
            )
            val reetSpeaker = Triple("Reet", "Gemini AI", "reet")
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
                    onModelAutoSwitched = { newModel ->
                        prefs.geminiModel = newModel
                        _uiState.update {
                            it.copy(
                                geminiModel = newModel,
                                statusBanner = "Reet model auto-switched to: $newModel",
                            )
                        }
                    },
                    onPartialText = makeStreamCallback(pendingCtx.assistantMsgId, reetSpeaker),
                )
                handleTurnResult(
                    sessionId = pendingCtx.sessionId,
                    assistantMsgId = pendingCtx.assistantMsgId,
                    startedAt = pendingCtx.startedAt,
                    geminiModel = prefs.geminiModel,
                    firstTurnTitlePrompt = pendingCtx.firstTurnTitlePrompt,
                    result = nextResult,
                    speakerTag = reetSpeaker,
                )
            } catch (_: CancellationException) {
                finishAssistantMessage(
                    pendingCtx.sessionId,
                    pendingCtx.assistantMsgId,
                    formatSingleSpeaker(reetSpeaker, "(Stopped)"),
                    "Stopped",
                    emptyList(),
                )
            } catch (e: Exception) {
                finishAssistantMessage(
                    pendingCtx.sessionId,
                    pendingCtx.assistantMsgId,
                    formatSingleSpeaker(reetSpeaker, "Plugin error: ${e.message ?: "Failed"}"),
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
        firstTurnTitlePrompt: String?,
        result: GeminiTurnResult,
        allowSmartTitle: Boolean = true,
        speakerTag: Triple<String, String, String>? = null,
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
                    content = formatSingleSpeaker(speakerTag, result.text),
                    meta = "%.1fs • %s%s".format(sec, geminiModel, toolsSuffix),
                    citations = result.citations,
                )
                if (firstTurnTitlePrompt != null && sessionId > 0L && allowSmartTitle) {
                    triggerPostReplyExtras(sessionId, assistantMsgId, result.text, firstTurnTitlePrompt, true)
                } else {
                    triggerPostReplyExtras(sessionId, assistantMsgId, result.text, null, false)
                }
            }

            is GeminiTurnResult.NeedsConfirmation -> {
                pendingTurnContext = PendingTurnContext(
                    sessionId = sessionId,
                    assistantMsgId = assistantMsgId,
                    startedAt = startedAt,
                    firstTurnTitlePrompt = firstTurnTitlePrompt,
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
        val refreshBundle = withContext(NonCancellable + Dispatchers.IO) {
            val msgs = if (sessionId > 0L) {
                db.updateMessageContent(messageId, clean, meta)
                db.getMessages(sessionId)
            } else {
                null
            }
            PostTurnRefreshBundle(
                messages = msgs,
                tasks = db.listTasks(includeDone = true),
                habits = db.listHabits(),
                expenses = db.listExpenses(),
                stats = db.getExpenseStats(),
                weekly = db.getLast7DaysExpenses(),
            )
        }
        val latestMsgs = refreshBundle.messages
        _uiState.update { state ->
            val updatedMessages = latestMsgs ?: state.messages.map { msg ->
                if (msg.id == messageId) msg.copy(content = clean, responseMeta = meta) else msg
            }
            val updatedCitations = if (citations.isNotEmpty()) {
                state.citationsByMessage + (messageId to citations)
            } else {
                state.citationsByMessage
            }
            state.copy(
                messages = updatedMessages,
                systemPrompt = prefs.systemPrompt,
                tasks = refreshBundle.tasks,
                habits = refreshBundle.habits,
                expenses = refreshBundle.expenses,
                expenseStats = refreshBundle.stats,
                weeklySpendPoints = refreshBundle.weekly,
                citationsByMessage = updatedCitations,
                isGenerating = false,
                pendingAction = null,
            )
        }
        if (sessionId > 0L && clean.isNotBlank() && prefs.firebaseAutoSync && _uiState.value.firebaseUserEmail != null) {
            val activeSession = _uiState.value.sessions.firstOrNull { it.id == sessionId }
            val msgs = latestMsgs.orEmpty()
            if (activeSession != null) {
                viewModelScope.launch {
                    FirebaseCloudSync.pushSession(getApplication(), prefs, activeSession, msgs)
                }
            }
        }
    }

    private data class PostTurnRefreshBundle(
        val messages: List<ChatMessage>?,
        val tasks: List<TaskItem>,
        val habits: List<HabitItem>,
        val expenses: List<ExpenseItem>,
        val stats: ExpenseStats,
        val weekly: List<DailySpendPoint>,
    )

    fun refreshSystemBridgesStatus() {
        _uiState.update {
            it.copy(
                accessibilityEnabled = ReetAccessibilityService.isEnabled(),
                shizukuStatus = ShizukuBridgePlugin.getStatus(),
                shizukuPrivilegeLabel = ShizukuBridgePlugin.getPrivilegeLabel(),
            )
        }
    }

    fun openAccessibilitySettings() {
        val msg = ReetAccessibilityService.openAccessibilitySettings(getApplication())
        _uiState.update { it.copy(statusBanner = msg) }
    }

    fun requestShizukuPermission() {
        val msg = ShizukuBridgePlugin.requestPermission()
        refreshSystemBridgesStatus()
        _uiState.update { it.copy(statusBanner = msg) }
    }

    fun addCustomSkill(triggerPhrase: String, actionType: String, actionValue: String) {
        val cleanTrigger = triggerPhrase.trim()
        val cleanValue = actionValue.trim()
        if (cleanTrigger.isEmpty() || cleanValue.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Trigger phrase aur action target dono bharein.") }
            return
        }
        viewModelScope.launch {
            val skills = withContext(Dispatchers.IO) {
                db.addCustomSkill(cleanTrigger, actionType, cleanValue)
                db.listCustomSkills()
            }
            _uiState.update {
                it.copy(
                    customSkills = skills,
                    statusBanner = "Custom skill saved: \"$cleanTrigger\"!",
                )
            }
        }
    }

    fun deleteCustomSkill(skillId: Long) {
        viewModelScope.launch {
            val skills = withContext(Dispatchers.IO) {
                db.deleteCustomSkill(skillId)
                db.listCustomSkills()
            }
            _uiState.update { it.copy(customSkills = skills) }
        }
    }

    fun setMcpServerEnabled(enabled: Boolean, portText: String, allowLan: Boolean) {
        val port = portText.trim().toIntOrNull()?.coerceIn(1024, 65535) ?: prefs.mcpServerPort
        prefs.mcpServerPort = port
        prefs.mcpAllowLan = allowLan
        prefs.mcpServerEnabled = enabled
        val ctx = getApplication<Application>()
        if (enabled) {
            if (McpServerBus.isRunning.value) {
                ReetMcpServerService.stop(ctx)
            }
            ReetMcpServerService.start(ctx)
        } else {
            ReetMcpServerService.stop(ctx)
        }
        _uiState.update {
            it.copy(
                mcpServerEnabled = enabled,
                mcpServerPort = port,
                mcpAllowLan = allowLan,
                statusBanner = if (enabled) "Reet MCP Server started on port $port!" else "Reet MCP Server stopped.",
            )
        }
    }

    fun regenerateMcpToken() {
        val next = prefs.regenerateMcpBearerToken()
        val wasRunning = _uiState.value.mcpServerEnabled
        _uiState.update {
            it.copy(
                mcpBearerToken = next,
                statusBanner = "New MCP Bearer token generated!",
            )
        }
        if (wasRunning) {
            val ctx = getApplication<Application>()
            ReetMcpServerService.stop(ctx)
            ReetMcpServerService.start(ctx)
        }
    }

    fun buildMcpClientConfigJson(): String {
        val state = _uiState.value
        val url = state.mcpEndpointUrl.ifBlank { "http://127.0.0.1:${state.mcpServerPort}/mcp" }
        return McpConfigBuilder.buildClientConfigJson(url, state.mcpBearerToken)
    }

    fun addMcpServer(name: String, serverUrl: String, authToken: String) {
        val cleanName = name.trim().ifBlank { "MCP Server" }
        val cleanUrl = serverUrl.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            _uiState.update { it.copy(statusBanner = "MCP Server URL http:// ya https:// se shuru hona chahiye.") }
            return
        }
        viewModelScope.launch {
            val (newId, servers) = withContext(Dispatchers.IO) {
                val id = db.addMcpServer(cleanName, cleanUrl, authToken)
                id to db.listMcpServers()
            }
            _uiState.update {
                it.copy(
                    mcpServers = servers,
                    statusBanner = "Connecting & syncing MCP tools from $cleanName...",
                )
            }
            syncMcpServer(newId)
        }
    }

    fun syncMcpServer(serverId: Long) {
        viewModelScope.launch {
            val target = _uiState.value.mcpServers.firstOrNull { it.id == serverId } ?: return@launch
            try {
                val res = McpClientManager.syncServerTools(target)
                val servers = withContext(Dispatchers.IO) {
                    db.updateMcpServerTools(serverId, res.toolsJson)
                    db.listMcpServers()
                }
                _uiState.update {
                    it.copy(
                        mcpServers = servers,
                        statusBanner = "Synced ${res.toolCount} MCP tools from ${target.name} (${res.serverTitle})!",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(statusBanner = "MCP sync failed (${target.name}): ${e.message ?: "Unreachable"}")
                }
            }
        }
    }

    fun toggleMcpServer(serverId: Long, enabled: Boolean) {
        viewModelScope.launch {
            val servers = withContext(Dispatchers.IO) {
                db.toggleMcpServer(serverId, enabled)
                db.listMcpServers()
            }
            _uiState.update { it.copy(mcpServers = servers) }
        }
    }

    fun deleteMcpServer(serverId: Long) {
        viewModelScope.launch {
            val servers = withContext(Dispatchers.IO) {
                db.deleteMcpServer(serverId)
                db.listMcpServers()
            }
            _uiState.update { it.copy(mcpServers = servers) }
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
            voiceHelper.speak(CouncilMessageParser.stripTag(message.content), prefs.voiceRate)
        }
    }

    fun runQuickPhoneAction(actionKey: String) {
        viewModelScope.launch {
            try {
                val result = when (actionKey) {
                    "flash_on" -> PhoneControlPlugin.toggleFlashlight(getApplication(), true)
                    "flash_off" -> PhoneControlPlugin.toggleFlashlight(getApplication(), false)
                    "status" -> PhoneControlPlugin.getDeviceStatus(getApplication())
                    "wifi" -> PhoneControlPlugin.openSettingsPanel(getApplication(), "wifi")
                    "instagram" -> PhoneControlPlugin.openApp(getApplication(), "instagram")
                    "media_toggle" -> PhoneControlPlugin.controlMedia(getApplication(), "toggle")
                    "vol_up" -> PhoneControlPlugin.adjustVolume(getApplication(), "media", "up")
                    "vol_down" -> PhoneControlPlugin.adjustVolume(getApplication(), "media", "down")
                    "apps_list" -> PhoneControlPlugin.listInstalledApps(getApplication())
                    "read_screen" -> ReetAccessibilityService.readCurrentScreen()
                    "routine_morning" -> PluginRegistry.executeTool(getApplication(), prefs, "run_routine", mapOf("routine_name" to "morning"))
                    "routine_study" -> {
                        val out = PluginRegistry.executeTool(getApplication(), prefs, "run_routine", mapOf("routine_name" to "study"))
                        _uiState.update { it.copy(systemPrompt = prefs.systemPrompt) }
                        out
                    }
                    "routine_night" -> PluginRegistry.executeTool(getApplication(), prefs, "run_routine", mapOf("routine_name" to "night"))
                    else -> "Unknown test action"
                }
                _uiState.update { it.copy(statusBanner = result) }
            } catch (e: Exception) {
                _uiState.update { it.copy(statusBanner = e.message ?: "Action failed.") }
            }
        }
    }

    fun savePluginSettings(
        enablePhone: Boolean,
        enableInstagram: Boolean,
        enableWebSearch: Boolean,
        enableProductivity: Boolean,
        enableScreenControl: Boolean,
        enableUtilities: Boolean,
        defaultCity: String,
        igAccountId: String,
        igAccessToken: String,
    ) {
        prefs.enablePhonePlugin = enablePhone
        prefs.enableInstagramPlugin = enableInstagram
        prefs.enableWebSearch = enableWebSearch
        prefs.enableProductivityPlugin = enableProductivity
        prefs.enableScreenControlPlugin = enableScreenControl
        prefs.enableUtilitiesPlugin = enableUtilities
        prefs.defaultCity = defaultCity
        prefs.instagramAccountId = igAccountId.trim()
        prefs.instagramAccessToken = igAccessToken.trim()

        _uiState.update {
            it.copy(
                enablePhonePlugin = prefs.enablePhonePlugin,
                enableInstagramPlugin = prefs.enableInstagramPlugin,
                enableWebSearch = prefs.enableWebSearch,
                enableProductivityPlugin = prefs.enableProductivityPlugin,
                enableScreenControlPlugin = prefs.enableScreenControlPlugin,
                enableUtilitiesPlugin = prefs.enableUtilitiesPlugin,
                enableWorkspacePlugin = prefs.enableWorkspacePlugin,
                fastGroqFallbackForSquad = prefs.fastGroqFallbackForSquad,
                githubToken = prefs.githubToken,
                githubDefaultRepo = prefs.githubDefaultRepo,
                defaultCity = prefs.defaultCity,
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

    fun addManualTask(
        title: String,
        minutesFromNow: Int? = null,
        hour: Int? = null,
        minutes: Int? = null,
        daysFromToday: Int? = null,
    ) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val dueAt = ReminderScheduler.computeDueTimestamp(
                minutesFromNow = minutesFromNow,
                hour = hour,
                minutes = minutes,
                daysFromToday = daysFromToday,
            )
            val (taskId, refreshed) = withContext(Dispatchers.IO) {
                val id = db.addTask(title = clean, dueAt = dueAt)
                if (dueAt != null) {
                    ReminderScheduler.scheduleReminder(getApplication(), id, clean, "", dueAt)
                }
                id to db.listTasks(includeDone = true)
            }
            _uiState.update {
                it.copy(
                    tasks = refreshed,
                    statusBanner = if (dueAt != null) {
                        "Task #$taskId scheduled for ${ReminderScheduler.formatTimestamp(dueAt)}."
                    } else {
                        "Task added."
                    },
                )
            }
            refreshed.firstOrNull { it.id == taskId }?.let { created ->
                FirebaseCloudSync.pushTask(getApplication(), prefs, created)
            }
        }
    }

    fun toggleTaskDone(task: TaskItem) {
        val nextDone = !task.isDone
        viewModelScope.launch {
            val refreshed = withContext(Dispatchers.IO) {
                db.setTaskDone(task.id, nextDone)
                if (nextDone) {
                    ReminderScheduler.cancelReminder(getApplication(), task.id)
                } else if (task.dueAt != null && task.dueAt > System.currentTimeMillis()) {
                    ReminderScheduler.scheduleReminder(getApplication(), task.id, task.title, task.notes, task.dueAt)
                }
                db.listTasks(includeDone = true)
            }
            _uiState.update { it.copy(tasks = refreshed) }
            refreshed.firstOrNull { it.id == task.id }?.let { updated ->
                FirebaseCloudSync.pushTask(getApplication(), prefs, updated)
            }
        }
    }

    fun deleteTask(taskId: Long) {
        viewModelScope.launch {
            val target = _uiState.value.tasks.firstOrNull { it.id == taskId }
            val refreshed = withContext(Dispatchers.IO) {
                ReminderScheduler.cancelReminder(getApplication(), taskId)
                db.deleteTask(taskId)
                db.listTasks(includeDone = true)
            }
            _uiState.update { it.copy(tasks = refreshed) }
            if (target != null) {
                FirebaseCloudSync.deleteTask(getApplication(), prefs, target)
            }
        }
    }

    fun addManualExpense(amountText: String, category: String, note: String) {
        val amount = amountText.trim().toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            _uiState.update { it.copy(statusBanner = "Enter a valid positive amount.") }
            return
        }
        viewModelScope.launch {
            val bundle = withContext(Dispatchers.IO) {
                val id = db.addExpense(amount = amount, category = category, note = note)
                Triple(id, db.listExpenses(), db.getExpenseStats() to db.getLast7DaysExpenses())
            }
            val newId = bundle.first
            val expenses = bundle.second
            val (stats, weekly) = bundle.third
            _uiState.update {
                it.copy(
                    expenses = expenses,
                    expenseStats = stats,
                    weeklySpendPoints = weekly,
                    statusBanner = "Expense logged.",
                )
            }
            expenses.firstOrNull { it.id == newId }?.let { created ->
                FirebaseCloudSync.pushExpense(getApplication(), prefs, created)
            }
        }
    }

    fun deleteExpense(expenseId: Long) {
        viewModelScope.launch {
            val target = _uiState.value.expenses.firstOrNull { it.id == expenseId }
            val (expenses, stats, weekly) = withContext(Dispatchers.IO) {
                db.deleteExpense(expenseId)
                Triple(db.listExpenses(), db.getExpenseStats(), db.getLast7DaysExpenses())
            }
            _uiState.update {
                it.copy(
                    expenses = expenses,
                    expenseStats = stats,
                    weeklySpendPoints = weekly,
                )
            }
            if (target != null) {
                FirebaseCloudSync.deleteExpense(getApplication(), prefs, target)
            }
        }
    }

    fun addHabit(title: String, targetPerDay: Int) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                db.addHabit(clean, targetPerDay)
                db.listHabits()
            }
            _uiState.update {
                it.copy(
                    habits = updated,
                    statusBanner = "Habit added!",
                )
            }
        }
    }

    fun stepHabit(habitId: Long) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                db.stepHabit(habitId)
                db.listHabits()
            }
            _uiState.update { it.copy(habits = updated) }
        }
    }

    fun deleteHabit(habitId: Long) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                db.deleteHabit(habitId)
                db.listHabits()
            }
            _uiState.update { it.copy(habits = updated) }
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
            if (saved) {
                memories.firstOrNull { it.fact.equals(clean, ignoreCase = true) }?.let { item ->
                    FirebaseCloudSync.pushMemories(getApplication(), prefs, listOf(item))
                }
            }
        }
    }

    fun deleteMemory(memoryId: Long) {
        viewModelScope.launch {
            val target = _uiState.value.memories.firstOrNull { it.id == memoryId }
            withContext(Dispatchers.IO) { db.deleteMemory(memoryId) }
            val memories = withContext(Dispatchers.IO) { db.listMemories() }
            _uiState.update { it.copy(memories = memories) }
            if (target != null) {
                FirebaseCloudSync.deleteMemory(getApplication(), prefs, target)
            }
        }
    }

    fun saveFirebaseConfig(
        projectId: String,
        appId: String,
        apiKey: String,
        autoSync: Boolean,
    ) {
        prefs.firebaseProjectId = projectId.trim()
        prefs.firebaseAppId = appId.trim()
        prefs.firebaseApiKey = apiKey.trim()
        prefs.firebaseAutoSync = autoSync
        val email = FirebaseCloudSync.currentUserEmail(getApplication(), prefs)
        _uiState.update {
            it.copy(
                firebaseProjectId = prefs.firebaseProjectId,
                firebaseAppId = prefs.firebaseAppId,
                firebaseApiKey = prefs.firebaseApiKey,
                firebaseAutoSync = prefs.firebaseAutoSync,
                firebaseUserEmail = email,
                statusBanner = "Firebase config saved!",
            )
        }
    }

    fun importFirebaseConfigJson(rawJson: String) {
        val parsed = FirebaseConfigParser.parseJson(rawJson)
        if (parsed == null) {
            _uiState.update {
                it.copy(statusBanner = "Invalid Firebase config JSON (needs projectId, appId, apiKey).")
            }
            return
        }
        saveFirebaseConfig(
            projectId = parsed.projectId,
            appId = parsed.appId,
            apiKey = parsed.apiKey,
            autoSync = _uiState.value.firebaseAutoSync,
        )
    }

    fun cloudSignUp(email: String, password: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || password.length < 6) {
            _uiState.update {
                it.copy(statusBanner = "Enter valid email and 6+ character password.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isCloudSyncing = true, statusBanner = "Creating cloud account...") }
            try {
                val signedEmail = FirebaseCloudSync.signUp(getApplication(), prefs, cleanEmail, password)
                _uiState.update { it.copy(firebaseUserEmail = signedEmail) }
                syncCloudNow(silent = false)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCloudSyncing = false,
                        statusBanner = "Sign up failed: ${e.message ?: "Error"}",
                    )
                }
            }
        }
    }

    fun cloudSignIn(email: String, password: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || password.isEmpty()) {
            _uiState.update {
                it.copy(statusBanner = "Enter email and password.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isCloudSyncing = true, statusBanner = "Signing in to Firebase...") }
            try {
                val signedEmail = FirebaseCloudSync.signIn(getApplication(), prefs, cleanEmail, password)
                _uiState.update { it.copy(firebaseUserEmail = signedEmail) }
                syncCloudNow(silent = false)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCloudSyncing = false,
                        statusBanner = "Sign in failed: ${e.message ?: "Error"}",
                    )
                }
            }
        }
    }

    fun cloudSignOut() {
        FirebaseCloudSync.signOut(getApplication(), prefs)
        _uiState.update {
            it.copy(
                firebaseUserEmail = null,
                statusBanner = "Signed out from Firebase Cloud.",
            )
        }
    }

    fun syncCloudNow(silent: Boolean = false) {
        if (_uiState.value.isCloudSyncing && !silent) return
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isCloudSyncing = true, statusBanner = "Syncing with Firebase...") }
            } else {
                _uiState.update { it.copy(isCloudSyncing = true) }
            }
            try {
                val summary = FirebaseCloudSync.syncAll(getApplication(), prefs, db)
                val bundle = withContext(Dispatchers.IO) {
                    val s = db.listSessions()
                    val m = db.listMemories()
                    val t = db.listTasks(includeDone = true)
                    val e = db.listExpenses()
                    val st = db.getExpenseStats()
                    val wk = db.getLast7DaysExpenses()
                    val p = db.getTrainingPairs().size
                    SyncRefreshBundle(s, m, t, e, st, wk, p)
                }
                val activeId = _uiState.value.currentSessionId
                val refreshedMessages = if (activeId > 0L) {
                    withContext(Dispatchers.IO) { db.getMessages(activeId) }
                } else {
                    _uiState.value.messages
                }
                _uiState.update {
                    it.copy(
                        sessions = bundle.sessions,
                        messages = refreshedMessages,
                        memories = bundle.memories,
                        tasks = bundle.tasks,
                        expenses = bundle.expenses,
                        expenseStats = bundle.stats,
                        weeklySpendPoints = bundle.weekly,
                        trainingPairsCount = bundle.pairs,
                        lastCloudSyncAt = prefs.lastCloudSyncAt,
                        isCloudSyncing = false,
                        statusBanner = if (silent) {
                            it.statusBanner
                        } else {
                            "Cloud synced! +${summary.pulledMemories} memories, +${summary.pulledSessions} chats, ${summary.pushedDocs} docs saved."
                        },
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCloudSyncing = false,
                        statusBanner = if (silent) it.statusBanner else "Sync failed: ${e.message ?: "Error"}",
                    )
                }
            }
        }
    }

    private data class SyncRefreshBundle(
        val sessions: List<ChatSession>,
        val memories: List<MemoryItem>,
        val tasks: List<TaskItem>,
        val expenses: List<ExpenseItem>,
        val stats: ExpenseStats,
        val weekly: List<DailySpendPoint>,
        val pairs: Int,
    )

    fun rateMessage(messageId: Long, feedback: Int, correctedReply: String? = null) {
        if (_uiState.value.isTemporaryChat || _uiState.value.currentSessionId <= 0L) {
            _uiState.update {
                it.copy(statusBanner = "Temporary private chats aren't saved for training.")
            }
            return
        }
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

    fun activateGroqKey(apiKey: String) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Please paste a valid Groq API key.") }
            return
        }
        prefs.groqApiKey = clean
        _uiState.update {
            it.copy(
                groqApiKey = clean,
                statusBanner = "Friday (Groq) key saved! Checking active models...",
            )
        }
        syncDiscoveredGroqModelsAsync(clean, showFeedback = true)
    }

    fun syncGroqModelsNow() {
        val key = _uiState.value.groqApiKey
        if (key.isBlank()) {
            _uiState.update { it.copy(statusBanner = "Pehle Groq API key add karein.") }
            return
        }
        _uiState.update { it.copy(statusBanner = "Fetching active Groq models...") }
        syncDiscoveredGroqModelsAsync(key, showFeedback = true)
    }

    private fun syncDiscoveredGroqModelsAsync(apiKey: String, showFeedback: Boolean) {
        viewModelScope.launch {
            val models = PollinationsFreeClient.fetchAvailableGroqModels(apiKey)
            if (models.isNotEmpty()) {
                val current = prefs.groqModel
                val chosen = if (models.any { it.equals(current, ignoreCase = true) }) current else models.first()
                prefs.groqModel = chosen
                _uiState.update {
                    it.copy(
                        discoveredGroqModels = models,
                        groqModel = chosen,
                        statusBanner = if (showFeedback) {
                            "Friday ready (${models.size} models found, active: $chosen)"
                        } else {
                            it.statusBanner
                        },
                    )
                }
            } else if (showFeedback) {
                _uiState.update {
                    it.copy(
                        discoveredGroqModels = emptyList(),
                        statusBanner = "Groq key saved, par koi chat model list nahi hua — console.groq.com/settings/limits par models check karein.",
                    )
                }
            }
        }
    }

    fun setGroqModel(modelId: String) {
        prefs.groqModel = modelId
        _uiState.update { it.copy(groqModel = prefs.groqModel) }
    }

    fun activateOpenRouterKey(apiKey: String) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Please paste a valid OpenRouter API key.") }
            return
        }
        prefs.openRouterApiKey = clean
        _uiState.update {
            it.copy(
                openRouterApiKey = clean,
                statusBanner = "Jarvis (OpenRouter Free) activated!",
            )
        }
    }

    fun setOpenRouterModel(modelId: String) {
        prefs.openRouterModel = modelId
        _uiState.update { it.copy(openRouterModel = prefs.openRouterModel) }
    }

    fun selectSquadChip(chip: SquadChipMode) {
        _uiState.update { state ->
            val next = if (state.activeSquadChip == chip) SquadChipMode.AUTO else chip
            state.copy(activeSquadChip = next)
        }
    }

    fun saveCustomProvider(
        name: String,
        endpointUrl: String,
        modelId: String,
        apiKey: String,
        includeInSquad: Boolean,
    ) {
        val cleanUrl = endpointUrl.trim()
        if (cleanUrl.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Custom provider link (URL) zaroor daalein.") }
            return
        }
        val normalizedUrl = CustomProviderUrlHelper.normalizeBaseInput(cleanUrl)
        val cleanName = name.trim().ifBlank { "Custom AI" }
        val newRecord = CustomProviderRecord(
            id = "cp_${System.currentTimeMillis()}",
            name = cleanName,
            endpointUrl = normalizedUrl,
            modelId = modelId.trim(),
            apiKey = apiKey.trim(),
            includeInSquad = includeInSquad,
        )
        val updated = prefs.customProviders + newRecord
        prefs.customProviders = updated
        prefs.activeCustomProviderId = newRecord.id
        _uiState.update {
            it.copy(
                customProviders = updated,
                activeCustomProviderId = newRecord.id,
                discoveredCustomModels = emptyList(),
                statusBanner = "$cleanName custom link saved & activated!",
            )
        }
        if (newRecord.modelId.isBlank()) {
            testAndFetchCustomProviderModels(normalizedUrl, newRecord.apiKey, updateCustomId = newRecord.id)
        }
    }

    fun selectActiveCustomProvider(providerId: String) {
        prefs.activeCustomProviderId = providerId
        val chosen = prefs.customProviders.firstOrNull { it.id == providerId }
        _uiState.update {
            it.copy(
                activeCustomProviderId = providerId,
                statusBanner = if (chosen != null) "Active Custom AI: ${chosen.name}" else it.statusBanner,
            )
        }
    }

    fun toggleCustomProviderSquad(providerId: String, includeInSquad: Boolean) {
        val updated = prefs.customProviders.map {
            if (it.id == providerId) it.copy(includeInSquad = includeInSquad) else it
        }
        prefs.customProviders = updated
        _uiState.update { it.copy(customProviders = updated) }
    }

    fun deleteCustomProvider(providerId: String) {
        val updated = prefs.customProviders.filterNot { it.id == providerId }
        prefs.customProviders = updated
        val nextActive = if (prefs.activeCustomProviderId == providerId) {
            updated.firstOrNull()?.id.orEmpty()
        } else {
            prefs.activeCustomProviderId
        }
        prefs.activeCustomProviderId = nextActive
        _uiState.update { state ->
            val nextChip = if (updated.isEmpty() && state.activeSquadChip == SquadChipMode.CUSTOM) {
                SquadChipMode.AUTO
            } else {
                state.activeSquadChip
            }
            state.copy(
                customProviders = updated,
                activeCustomProviderId = nextActive,
                activeSquadChip = nextChip,
                statusBanner = "Custom provider removed.",
            )
        }
    }

    fun testAndFetchCustomProviderModels(
        endpointUrl: String,
        apiKey: String,
        modelId: String = "",
        updateCustomId: String? = null,
    ) {
        val cleanUrl = endpointUrl.trim()
        if (cleanUrl.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Pehle URL link daalein.") }
            return
        }
        _uiState.update { it.copy(statusBanner = "Link check aur models fetch ho rahe hain...") }
        viewModelScope.launch {
            val models = PollinationsFreeClient.fetchModelsForCustomUrl(cleanUrl, apiKey)
            if (models.isNotEmpty()) {
                val updatedList = if (updateCustomId != null) {
                    val list = prefs.customProviders.map { cp ->
                        if (cp.id == updateCustomId && cp.modelId.isBlank()) cp.copy(modelId = models.first()) else cp
                    }
                    prefs.customProviders = list
                    list
                } else {
                    prefs.customProviders
                }
                _uiState.update {
                    it.copy(
                        customProviders = updatedList,
                        discoveredCustomModels = models,
                        statusBanner = "Connected! ${models.size} models mile (${models.first()}).",
                    )
                }
            } else {
                val pingOk = runCatching {
                    PollinationsFreeClient.generateCustomProviderChat(
                        endpointUrl = cleanUrl,
                        apiKey = apiKey,
                        modelName = modelId.trim(),
                        providerLabel = "Custom Link",
                        systemPrompt = "Reply with OK in 1 word.",
                        history = emptyList(),
                        memoryContext = "",
                        userMessage = "ping",
                    ).text.isNotBlank()
                }
                _uiState.update {
                    it.copy(
                        discoveredCustomModels = emptyList(),
                        statusBanner = if (pingOk.getOrDefault(false)) {
                            "Custom link working hai! Ready to chat."
                        } else {
                            "Link test failed (${pingOk.exceptionOrNull()?.message ?: "Check URL / Model ID"})."
                        },
                    )
                }
            }
        }
    }

    fun saveCompanionSettings(
        nickname: String,
        enabled: Boolean,
        slot1: String,
        slot2: String,
        slot3: String,
        slot4: String,
    ) {
        val slots = listOf(slot1, slot2, slot3, slot4)
        val invalid = slots.firstOrNull { it.isNotBlank() && CompanionMessageBank.parseTimeSlot(it) == null }
        if (invalid != null) {
            _uiState.update {
                it.copy(statusBanner = "Time format HH:MM mein likhein (jaise 09:30 ya 21:30). Invalid: $invalid")
            }
            return
        }
        prefs.companionNickname = nickname
        prefs.companionCheckInEnabled = enabled
        prefs.checkInSlot1 = slot1.trim()
        prefs.checkInSlot2 = slot2.trim()
        prefs.checkInSlot3 = slot3.trim()
        prefs.checkInSlot4 = slot4.trim()
        CompanionCheckInScheduler.rescheduleAll(getApplication(), prefs)

        val activeCount = listOf(prefs.checkInSlot1, prefs.checkInSlot2, prefs.checkInSlot3, prefs.checkInSlot4)
            .count { CompanionMessageBank.parseTimeSlot(it) != null }
        _uiState.update {
            it.copy(
                companionNickname = prefs.companionNickname,
                companionCheckInEnabled = prefs.companionCheckInEnabled,
                checkInSlot1 = prefs.checkInSlot1,
                checkInSlot2 = prefs.checkInSlot2,
                checkInSlot3 = prefs.checkInSlot3,
                checkInSlot4 = prefs.checkInSlot4,
                statusBanner = if (enabled) {
                    "Saved! ${prefs.companionNickname} ke liye roz $activeCount check-ins scheduled."
                } else {
                    "Companion check-ins paused."
                },
            )
        }
    }

    fun testCompanionCheckInNow() {
        val text = CompanionCheckInScheduler.postCheckInNotification(getApplication(), prefs, slotIndex = 9)
        val msg = if (ReminderScheduler.hasNotificationPermission(getApplication())) {
            "Test notification bheji: \"$text\""
        } else {
            "Notification permission ON karein (Settings -> Daily). Preview: \"$text\""
        }
        _uiState.update { it.copy(statusBanner = msg) }
    }

    fun addAiPlugin(
        name: String,
        triggerPrefix: String,
        actionKind: String,
        actionTarget: String,
        assignedAgents: Set<String>,
        description: String = "",
    ) {
        val cleanName = name.trim()
        val cleanTarget = actionTarget.trim()
        if (cleanName.isEmpty() || cleanTarget.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Plugin ka naam aur action/URL/prompt dono bharein.") }
            return
        }
        val agents = assignedAgents.ifEmpty { AiPluginRecord.DEFAULT_ALL_AGENTS }
        val newPlugin = AiPluginRecord(
            id = "user_plug_${System.currentTimeMillis()}",
            name = cleanName,
            description = description.trim().ifBlank { "Custom $actionKind plugin" },
            triggerPrefix = triggerPrefix.trim(),
            actionKind = actionKind.trim().ifBlank { "prompt" },
            actionTarget = cleanTarget,
            assignedAgents = agents,
            enabled = true,
            preInstalled = false,
            category = "custom",
        )
        val updated = listOf(newPlugin) + prefs.aiPlugins
        prefs.aiPlugins = updated
        _uiState.update {
            it.copy(
                aiPlugins = updated,
                statusBanner = "Plugin '$cleanName' added for ${agents.joinToString(", ")}!",
            )
        }
    }

    fun toggleAiPluginEnabled(pluginId: String, enabled: Boolean) {
        val updated = prefs.aiPlugins.map {
            if (it.id == pluginId) it.copy(enabled = enabled) else it
        }
        prefs.aiPlugins = updated
        _uiState.update { it.copy(aiPlugins = updated) }
    }

    fun toggleAiPluginAgent(pluginId: String, agentKey: String) {
        val cleanAgent = agentKey.trim().uppercase()
        var blockedLast = false
        val updated = prefs.aiPlugins.map { plugin ->
            if (plugin.id != pluginId) {
                plugin
            } else {
                val current = plugin.assignedAgents.ifEmpty { AiPluginRecord.DEFAULT_ALL_AGENTS }.toMutableSet()
                if (cleanAgent in current) {
                    if (current.size <= 1) {
                        blockedLast = true
                    } else {
                        current.remove(cleanAgent)
                    }
                } else {
                    current.add(cleanAgent)
                }
                plugin.copy(assignedAgents = current)
            }
        }
        if (blockedLast) {
            _uiState.update { it.copy(statusBanner = "Kam se kam 1 AI model select rakhein (ya plugin switch OFF karein).") }
            return
        }
        prefs.aiPlugins = updated
        _uiState.update { it.copy(aiPlugins = updated) }
    }

    fun deleteAiPlugin(pluginId: String) {
        val updated = prefs.aiPlugins.filterNot { it.id == pluginId }
        prefs.aiPlugins = updated
        _uiState.update { it.copy(aiPlugins = updated, statusBanner = "Plugin removed.") }
    }

    fun restorePreInstalledPlugins() {
        val restored = prefs.restorePreInstalledPlugins()
        _uiState.update {
            it.copy(
                aiPlugins = restored,
                statusBanner = "Pre-installed plugins restored (${restored.count { p -> p.preInstalled }} built-in).",
            )
        }
    }

    fun handleIncomingCompanionGreeting(greeting: String) {
        val clean = greeting.trim()
        if (clean.isEmpty()) return
        if (!initialDataLoaded) {
            pendingCompanionGreeting = clean
            return
        }
        viewModelScope.launch {
            injectGreetingIntoActiveChat(clean)
        }
    }

    private suspend fun injectGreetingIntoActiveChat(greeting: String) {
        val formattedGreeting = CouncilMessageParser.format("Reet", "Check-in", "reet", greeting)
        val state = _uiState.value
        if (state.isTemporaryChat || state.currentSessionId <= 0L) {
            tempMessageSeq -= 1L
            _uiState.update {
                it.copy(
                    messages = it.messages + ChatMessage(
                        id = tempMessageSeq,
                        sessionId = -1L,
                        role = "assistant",
                        content = formattedGreeting,
                        responseMeta = "Check-in",
                    )
                )
            }
            return
        }
        val sessionId = state.currentSessionId
        val updated = withContext(Dispatchers.IO) {
            val existingLast = db.getMessages(sessionId).lastOrNull()
            if (existingLast?.content != formattedGreeting && existingLast?.content != greeting) {
                db.addMessage(sessionId, "assistant", formattedGreeting, responseMeta = "Check-in")
            }
            db.getMessages(sessionId)
        }
        _uiState.update { it.copy(messages = updated) }
    }

    fun saveImageToGallery(imagePath: String, caption: String) {
        viewModelScope.launch {
            try {
                val savedPath = ImageGenClient.saveImageFileToGallery(getApplication(), imagePath, caption)
                _uiState.update { it.copy(statusBanner = "Image saved to $savedPath!") }
            } catch (e: Exception) {
                _uiState.update { it.copy(statusBanner = "Save failed: ${e.message ?: "Error"}") }
            }
        }
    }

    fun buildShareImageIntent(imagePath: String, caption: String): Intent? {
        val uri = ImageGenClient.getShareableUri(getApplication(), imagePath) ?: return null
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            if (caption.isNotBlank()) {
                putExtra(Intent.EXTRA_TEXT, caption)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun setAiProvider(mode: AiProviderMode) {
        prefs.aiProvider = mode.prefValue
        _uiState.update {
            it.copy(
                aiProvider = mode,
                statusBanner = "AI Mode: ${mode.label}",
            )
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.themeMode = mode.prefValue
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun applyPersonaPreset(preset: PersonaPreset) {
        val resolved = AppPreferences.resolvePersonaPrompt(preset.prompt, prefs.companionNickname)
        prefs.systemPrompt = resolved
        _uiState.update {
            it.copy(
                systemPrompt = resolved,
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
        val tasks = db.listTasks(includeDone = true)
        val expenses = db.listExpenses(limit = 500)
        BackupManager.buildBackupJson(prefs.systemPrompt, memories, withMessages, tasks, expenses)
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
        val currentTitle = if (_uiState.value.isTemporaryChat) {
            "Private Chat"
        } else {
            _uiState.value.sessions
                .firstOrNull { it.id == _uiState.value.currentSessionId }
                ?.title ?: "Reet Chat"
        }
        val sb = StringBuilder("# $currentTitle\n\n")
        for (msg in _uiState.value.messages) {
            val parsed = if (msg.role == "user") null else CouncilMessageParser.parse(msg.content)
            val label = when {
                msg.role == "user" -> "**You**"
                parsed?.speaker != null -> "**${parsed.speaker}**" + if (parsed.stage.isNotBlank()) " (${parsed.stage})" else ""
                else -> "**Reet**"
            }
            val cleanContent = parsed?.cleanBody ?: msg.content
            sb.append("$label:\n$cleanContent\n\n")
        }
        return sb.toString().trim()
    }

    fun toggleFastGroqFallback(enabled: Boolean) {
        prefs.fastGroqFallbackForSquad = enabled
        _uiState.update {
            it.copy(
                fastGroqFallbackForSquad = enabled,
                statusBanner = if (enabled) {
                    "Reet & Jarvis Fast Groq acceleration ON!"
                } else {
                    "Reet & Jarvis free zero-key mode ON."
                },
            )
        }
    }

    fun toggleWorkspaceToolsPlugin(enabled: Boolean) {
        prefs.enableWorkspacePlugin = enabled
        _uiState.update {
            it.copy(
                enableWorkspacePlugin = enabled,
                statusBanner = if (enabled) "Terminal, Workspace & GitHub AI tools ON." else "Workspace & GitHub AI tools OFF.",
            )
        }
    }

    fun saveGitHubSettings(token: String, defaultRepo: String) {
        prefs.githubToken = token.trim()
        prefs.githubDefaultRepo = GitHubPlugin.normalizeRepoSlug(defaultRepo)
        _uiState.update {
            it.copy(
                githubToken = prefs.githubToken,
                githubDefaultRepo = prefs.githubDefaultRepo,
                statusBanner = "GitHub settings saved!",
            )
        }
    }

    fun testGitHubConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(statusBanner = "Checking GitHub connection...") }
            val result = GitHubPlugin.getAuthenticatedUser(prefs.githubToken)
            _uiState.update { it.copy(statusBanner = result) }
        }
    }

    fun pushActiveWorkspaceToGitHub(repoInput: String = "", commitMessage: String = "Push workspace via Reet AI") {
        viewModelScope.launch {
            val ws = _uiState.value.activeWorkspaceName
            _uiState.update { it.copy(statusBanner = "Pushing '$ws' files to GitHub...") }
            val out = GitHubPlugin.pushWorkspaceDirectory(
                context = getApplication(),
                token = prefs.githubToken,
                workspaceName = ws,
                ownerRepoRaw = repoInput,
                defaultRepo = prefs.githubDefaultRepo,
                commitMessage = commitMessage,
            )
            TerminalBus.appendLog(ws, "GitHub", "push workspace -> ${repoInput.ifBlank { prefs.githubDefaultRepo }}", out, 0)
            _uiState.update { it.copy(statusBanner = out) }
        }
    }

    fun runTerminalCommand(command: String) {
        val clean = command.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val ws = _uiState.value.activeWorkspaceName
            WorkspaceTerminalPlugin.runTerminalCommand(
                context = getApplication(),
                command = clean,
                workspaceName = ws,
                actor = _uiState.value.companionNickname,
            )
            refreshWorkspaceSnapshotAsync()
        }
    }

    fun selectOrCreateWorkspace(name: String) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                WorkspaceTerminalPlugin.selectOrCreateWorkspace(getApplication(), name)
            }
            prefs.activeWorkspaceName = TerminalBus.activeWorkspace.value
            refreshWorkspaceSnapshotAsync()
            _uiState.update { it.copy(statusBanner = msg) }
        }
    }

    fun readWorkspaceFilePreview(path: String): String =
        WorkspaceTerminalPlugin.readFile(getApplication(), path, _uiState.value.activeWorkspaceName)

    fun saveWorkspaceFileFromUi(path: String, content: String) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                WorkspaceTerminalPlugin.writeFile(
                    context = getApplication(),
                    relativePath = path,
                    content = content,
                    workspaceName = _uiState.value.activeWorkspaceName,
                    actor = _uiState.value.companionNickname,
                )
            }
            refreshWorkspaceSnapshotAsync()
            _uiState.update { it.copy(statusBanner = msg) }
        }
    }

    fun deleteWorkspaceFileFromUi(path: String) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                WorkspaceTerminalPlugin.deleteFile(
                    context = getApplication(),
                    relativePath = path,
                    workspaceName = _uiState.value.activeWorkspaceName,
                    actor = _uiState.value.companionNickname,
                )
            }
            refreshWorkspaceSnapshotAsync()
            _uiState.update { it.copy(statusBanner = msg) }
        }
    }

    fun openAppPreview(spec: AppPreviewSpec) {
        _uiState.update { it.copy(activeAppPreview = spec) }
    }

    fun openActiveWorkspacePreview() {
        val msg = WorkspaceTerminalPlugin.previewApp(getApplication(), _uiState.value.activeWorkspaceName)
        if (msg.contains("No HTML")) {
            _uiState.update { it.copy(statusBanner = msg) }
        }
    }

    fun closeAppPreview() {
        _uiState.update { it.copy(activeAppPreview = null) }
    }

    fun clearTerminalLogs() {
        TerminalBus.clearLogs()
    }

    private fun refreshWorkspaceSnapshotAsync() {
        viewModelScope.launch {
            val ws = TerminalBus.activeWorkspace.value
            val (list, files) = withContext(Dispatchers.IO) {
                WorkspaceTerminalPlugin.listWorkspaces(getApplication()) to
                    WorkspaceTerminalPlugin.listFiles(getApplication(), ws)
            }
            _uiState.update {
                it.copy(
                    activeWorkspaceName = ws,
                    workspaceList = list,
                    workspaceFiles = files,
                )
            }
        }
    }

    override fun onCleared() {
        voiceHelper.shutdown()
        super.onCleared()
    }
}

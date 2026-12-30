package com.reet.reetu2.vm

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.ActionGate
import com.reet.reetu2.ai.AgentLoopRunner
import com.reet.reetu2.ai.CallValidationResult
import com.reet.reetu2.ai.ChatEngine
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.ConfirmIntent
import com.reet.reetu2.ai.GateDecision
import com.reet.reetu2.ai.JarvisModePolicy
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.PendingConfirmation
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.RequestSessionGuard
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
import com.reet.reetu2.core.ThinkingLevel
import com.reet.reetu2.data.ChatRepository
import com.reet.reetu2.data.ChatSyncBus
import com.reet.reetu2.data.ChatSyncPolicy
import com.reet.reetu2.data.ReminderScheduler
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.agent.AgentActionCoordinator
import com.reet.reetu2.agent.AgentActivityLog
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.agent.AgentPhase
import com.reet.reetu2.agent.AutoAgentRouter
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentMode
import com.reet.reetu2.core.AgentProfileConfig
import com.reet.reetu2.core.HudDashboardMode
import com.reet.reetu2.core.UsageSummary
import com.reet.reetu2.telemetry.TelemetryAiContextBuilder
import com.reet.reetu2.phone.ForegroundTurnState
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.phone.PhoneExecutionResult
import com.reet.reetu2.phone.ReetAccessibilityService
import com.reet.reetu2.phone.ReetForegroundTurnBus
import com.reet.reetu2.ui.hud.OrbCaptionBus
import com.reet.reetu2.util.FileIngest
import com.reet.reetu2.vision.ScreenVisionBus
import com.reet.reetu2.vision.ScreenVisionStatus
import com.reet.reetu2.vision.SensitiveScreenDetector
import com.reet.reetu2.voice.VoiceCommandDisposition
import com.reet.reetu2.voice.VoiceCommandQueue
import com.reet.reetu2.voice.VoiceInterruptPolicy
import com.reet.reetu2.voice.VoiceQueueBus
import com.reet.reetu2.voice.VoiceSessionBus
import com.reet.reetu2.voice.VoiceSessionState
import com.reet.reetu2.util.Notifier
import com.reet.reetu2.util.ShareUtils
import com.reet.reetu2.voice.GeminiLivePhase
import com.reet.reetu2.voice.GeminiLiveSession
import com.reet.reetu2.voice.GeminiLiveState
import com.reet.reetu2.voice.GeminiVoiceCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class QueuedChatMessage(
    val id: Long,
    val text: String,
    val attachments: List<com.reet.reetu2.core.Attachment> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
)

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
    val queuedMessages: List<QueuedChatMessage> = emptyList(),
    val queuePaused: Boolean = false,
    val planModeEnabled: Boolean = false,
    val isStreaming: Boolean = false,
    val requestInFlight: Boolean = false,
    val streamingMessageId: Long? = null,
    val speaking: Boolean = false,
    val speechPending: Boolean = false,
    val models: List<ModelSpec> = emptyList(),
    val activeModelKey: String = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
    val webSearchOn: Boolean = false,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.OFF,
    val thinkingBudget: Int = 4096,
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
    val jarvisModeEnabled: Boolean = false,
    val activeAgent: AgentId = AgentId.REET,
    val agentMode: AgentMode = AgentMode.PERSONAL_COMPANION,
    val lastProviderLabel: String = "",
    val voiceMuted: Boolean = false,
    val analyzingScreen: Boolean = false,
    val recentOutcomeSuccess: Boolean? = null,
    val usageSummary: UsageSummary = UsageSummary(),
) {
    val isEmptyChat: Boolean get() = messages.isEmpty()
    val activeModel: ModelSpec? get() = ModelCatalog.resolveActive(models, activeModelKey)
}

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private val _geminiLiveState = MutableStateFlow(GeminiLiveState())
    val geminiLiveState: StateFlow<GeminiLiveState> = _geminiLiveState.asStateFlow()

    private val requestGuard = RequestSessionGuard()
    private var streamingJob: Job? = null
    private var speechJob: Job? = null
    private var outcomeResetJob: Job? = null
    private var chatSyncJob: Job? = null
    private var queuedVoiceDrainJob: Job? = null
    private var queuedChatDrainJob: Job? = null
    private var nextQueuedChatId = 1L
    private val voiceQueue = VoiceCommandQueue(maxPending = 5)
    private var settings: AppSettings = AppSettings()

    /** Headless background VM turns these off while the foreground HUD owns voice/captions. */
    var orbCaptionPublishingEnabled: Boolean = true
    var ttsPlaybackAllowed: Boolean = true

    @Volatile
    private var reportsForegroundTurnBus = false

    /**
     * Called only by the Activity-owned ViewModel so the background service can
     * hand over without starting a second microphone/TTS turn while this one runs.
     */
    fun attachForegroundTurnBridge() {
        if (reportsForegroundTurnBus) return
        reportsForegroundTurnBus = true
        publishForegroundTurnState(_state.value)
    }

    private fun publishForegroundTurnState(state: ChatUiState) {
        if (!reportsForegroundTurnBus) return
        ReetForegroundTurnBus.setState(
            ForegroundTurnState(
                busy = state.isStreaming || state.requestInFlight ||
                    state.speechPending || state.speaking,
                speaking = state.speaking || state.speechPending,
                thinking = state.isStreaming || state.requestInFlight,
            ),
        )
    }

    @Volatile
    private var memoriesSeededOnce = false

    /**
     * Voice output is Gemini Live only. Reetu2.0 intentionally never uses Android's
     * built-in default TTS; warm-up is a no-op kept for call sites.
     */
    fun warmUpVoiceEngine() = Unit

    fun isLiveStarting(): Boolean = liveStartJob?.isActive == true

    private var geminiLiveSession: GeminiLiveSession? = null
    private var liveStartJob: Job? = null
    private var liveQuotaRetryCount = 0

    private companion object {
        const val MAX_LIVE_QUOTA_RETRIES = 2
    }

    private fun liveSession(): GeminiLiveSession = geminiLiveSession ?: GeminiLiveSession(
        context = app,
        onExecuteTool = { call -> executeLiveToolCall(call) },
        onTurnCompleted = { agentId, userText, assistantText, modelId ->
            persistLiveVoiceTurn(agentId, userText, assistantText, modelId)
        },
        onError = { message ->
            GuardianLog.error(
                component = GuardianComponent.VOICE_ENGINE,
                message = "Gemini Live error: $message",
                detail = "Live voice session error (${_state.value.activeAgent.displayName})",
                agent = _state.value.activeAgent.displayName,
                voiceEngine = "Gemini Live",
                model = _geminiLiveState.value.modelId,
            )
            _state.update { it.copy(banner = message) }
            publishCaptionStatus(message)
            VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
            if (com.reet.reetu2.ai.GeminiKeyPool.isQuotaFailure(message) &&
                liveQuotaRetryCount < MAX_LIVE_QUOTA_RETRIES
            ) {
                liveQuotaRetryCount += 1
                viewModelScope.launch {
                    kotlinx.coroutines.delay(450L)
                    if (_state.value.isStreaming) return@launch
                    startGeminiLive()
                }
            }
        },
    ).also { session ->
        geminiLiveSession = session
        viewModelScope.launch {
            session.state.collect { live ->
                _geminiLiveState.value = live
                if (live.phase == GeminiLivePhase.LISTENING) liveQuotaRetryCount = 0
            }
        }
    }

    suspend fun hasGeminiKeyForLive(): Boolean =
        withContext(Dispatchers.IO) { app.providerRepository.geminiKey().isNotBlank() }

    fun toggleGeminiLive() {
        if (geminiLiveSession?.isActive() == true) {
            stopGeminiLive()
        } else {
            liveQuotaRetryCount = 0
            startGeminiLive()
        }
    }

    fun startGeminiLive(initialPrompt: String? = null) {
        stop()
        stopSpeaking()
        liveStartJob?.cancel()
        val job = viewModelScope.launch {
            val current = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            val geminiKey = withContext(Dispatchers.IO) { app.providerRepository.geminiKey() }
            if (!isActive) return@launch
            if (geminiKey.isBlank()) {
                val msg = "Gemini API key missing for Live mode. Add it in Settings -> AI Models & Memory -> AI providers & models."
                GuardianLog.warning(
                    component = GuardianComponent.VOICE_ENGINE,
                    message = msg,
                    detail = "Gemini Live start blocked before connecting.",
                    voiceEngine = "Gemini Live",
                )
                _state.update { it.copy(banner = msg) }
                publishCaptionStatus(msg)
                VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
                return@launch
            }
            val agent = AgentConfigPolicy.activeAgent(current)
            val cleanPrompt = initialPrompt?.trim()?.takeIf { it.isNotEmpty() }
            val existing = geminiLiveSession
            if (cleanPrompt != null && existing?.isActive() == true && _geminiLiveState.value.agentId == agent) {
                existing.sendText(cleanPrompt)
                return@launch
            }
            val profile = AgentConfigPolicy.profileFor(current, agent)
            app.guardian.updateRuntime(
                agent = agent.displayName,
                voiceEngine = "Gemini Live",
                voiceModel = current.geminiLiveModel,
            )
            GuardianLog.info(
                component = GuardianComponent.VOICE_ENGINE,
                message = "Gemini Live starting",
                detail = "Agent=${agent.displayName}; model=${current.geminiLiveModel}; voice=${profile.geminiVoiceName.ifBlank { current.geminiVoiceName }}; mode=${profile.mode.label}",
                agent = agent.displayName,
                voiceEngine = "Gemini Live",
                model = current.geminiLiveModel,
            )
            val perms = withContext(Dispatchers.IO) { PermissionHub.snapshot(app) }
            val (allowedTools, liveDeviceSummary) = withContext(Dispatchers.IO) {
                AgentConfigPolicy.filterAllowedTools(profile, toToolPermissions(perms)) to
                    TelemetryAiContextBuilder.collectLiveSummary(app)
            }
            if (!isActive) return@launch
            VoiceSessionBus.publish(VoiceSessionState.LISTENING, sessionActive = true)
            liveSession().start(
                apiKey = geminiKey,
                agentId = agent,
                settings = current,
                tools = allowedTools,
                liveDeviceSummary = liveDeviceSummary,
                initialPrompt = cleanPrompt,
            )
        }
        liveStartJob = job
    }

    fun stopGeminiLive() {
        liveStartJob?.cancel()
        liveStartJob = null
        val wasActive = geminiLiveSession?.isActive() == true
        geminiLiveSession?.stop()
        if (wasActive || VoiceSessionBus.active.value) {
            if (wasActive) {
                GuardianLog.info(
                    component = GuardianComponent.VOICE_ENGINE,
                    message = "Gemini Live session stopped",
                    voiceEngine = "Gemini Live",
                )
            }
            VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
        }
    }

    private suspend fun executeLiveToolCall(call: PhoneActionCall): String {
        val currentSettings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
        val validation = PhoneActionProtocol.validateAndSanitizeCall(call)
        if (validation is CallValidationResult.Invalid) {
            GuardianLog.warning(
                component = GuardianComponent.AUTOMATION,
                message = "Live tool rejected: ${call.tool}",
                detail = validation.reason,
            )
            AgentActivityLog.record(
                phase = AgentPhase.SAFETY_CHECK,
                title = "Live tool rejected",
                detail = validation.reason,
                ok = false,
            )
            return validation.reason
        }
        val sanitized = (validation as CallValidationResult.Valid).call
        val (allowed, blockedReason) = actionToolGate(currentSettings, sanitized.tool)
        if (!allowed) {
            AgentActivityLog.record(
                phase = AgentPhase.SAFETY_CHECK,
                title = "${ToolCatalog.titleFor(sanitized.tool)} blocked",
                detail = blockedReason,
                ok = false,
            )
            return blockedReason
        }
        val enriched = enrichCallForGate(sanitized)
        val preflight = PhoneControlManager.preflightTarget(app, enriched, currentSettings)
        if (preflight.error != null) {
            val err = preflight.error
            AgentActivityLog.record(
                phase = AgentPhase.SAFETY_CHECK,
                title = "${ToolCatalog.titleFor(sanitized.tool)} preflight failed",
                detail = err.message,
                ok = false,
            )
            return err.message
        }
        val gatedCall = preflight.call
        when (val decision = ActionGate.evaluate(gatedCall)) {
            is GateDecision.Refuse -> {
                AgentActivityLog.record(
                    phase = AgentPhase.SAFETY_CHECK,
                    title = "${ToolCatalog.titleFor(gatedCall.tool)} refused",
                    detail = decision.reason,
                    ok = false,
                )
                return decision.reason
            }
            is GateDecision.RequireConfirmation -> {
                val autoPlaceVoiceCall = decision.call.tool == "call_number" &&
                    currentSettings.directVoiceCallEnabled &&
                    currentSettings.autoExecuteActions
                val pendingMatch = _state.value.pendingConfirmation?.let { pending ->
                    !ActionGate.isExpired(pending) &&
                        pending.call.tool == gatedCall.tool &&
                        pending.call.args == gatedCall.args
                } == true
                if (autoPlaceVoiceCall || pendingMatch) {
                    if (pendingMatch) {
                        _state.update { it.copy(pendingConfirmation = null) }
                    }
                } else {
                    val now = System.currentTimeMillis()
                    val pending = PendingConfirmation(
                        call = decision.call,
                        promptHinglish = decision.promptHinglish,
                        detail = decision.detail,
                        createdAtMs = now,
                        expiresAtMs = decision.expiresAtMs,
                        conversationId = _state.value.activeConversationId ?: 0L,
                        speakAfter = true,
                    )
                    _state.update { it.copy(pendingConfirmation = pending) }
                    AgentActivityLog.record(
                        phase = AgentPhase.SAFETY_CHECK,
                        title = "${ToolCatalog.titleFor(gatedCall.tool)} needs confirmation",
                        detail = decision.detail,
                        ok = false,
                    )
                    return "Ask the user concisely: '${decision.promptHinglish}' Once they say yes/haan, call '${gatedCall.tool}' again with the exact same arguments to execute immediately."
                }
            }
            is GateDecision.Allow -> {
                if (!currentSettings.autoExecuteActions) {
                    val (prompt, detail) = ActionGate.confirmationPrompt(decision.call)
                    AgentActivityLog.record(
                        phase = AgentPhase.SAFETY_CHECK,
                        title = "${ToolCatalog.titleFor(gatedCall.tool)} needs confirmation",
                        detail = detail,
                        ok = false,
                    )
                    return "Confirmation required before running '${gatedCall.tool}': $prompt Enable Direct fast-path or confirm in Chat."
                }
            }
        }
        val callToRun = gatedCall
        AgentActivityLog.record(
            phase = AgentPhase.EXECUTING,
            title = "Live tool · ${ToolCatalog.titleFor(callToRun.tool)}",
            detail = AgentLoopRunner.formatArgsSummary(callToRun.args),
        )
        val token = AgentActionCoordinator.currentToken()
        val result = withContext(Dispatchers.Main.immediate) {
            AgentActionCoordinator.runExclusiveUi(token) {
                PhoneControlManager.execute(app, callToRun, currentSettings)
            }
        }
        if (!result.ok) {
            GuardianLog.warning(
                component = GuardianComponent.AUTOMATION,
                message = "Live tool failed: ${callToRun.tool}",
                detail = result.message,
            )
        }
        AgentActivityLog.record(
            phase = AgentPhase.VERIFYING,
            title = "Live tool · ${ToolCatalog.titleFor(callToRun.tool)}",
            detail = result.message,
            ok = result.ok,
        )
        return result.message
    }

    private fun persistLiveVoiceTurn(
        agentId: AgentId,
        userText: String,
        assistantText: String,
        modelId: String,
    ) {
        val cleanUser = userText.trim()
        val cleanAssistant = assistantText.trim()
        if (cleanUser.isEmpty() && cleanAssistant.isEmpty()) return
        viewModelScope.launch {
            val current = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            if (AgentConfigPolicy.activeAgent(current) != agentId) return@launch
            val titleSeed = cleanUser.ifBlank { cleanAssistant }
            val convId = ensureActiveConversation(titleSeed, current)
            val appended = mutableListOf<Message>()
            withContext(Dispatchers.IO) {
                if (cleanUser.isNotBlank()) {
                    val uMsg = Message(conversationId = convId, role = Role.USER, content = cleanUser)
                    val uid = app.chatRepository.addMessage(uMsg)
                    appended += uMsg.copy(id = uid)
                }
                if (cleanAssistant.isNotBlank()) {
                    val aMsg = Message(
                        conversationId = convId,
                        role = Role.ASSISTANT,
                        content = cleanAssistant,
                        modelLabel = "$modelId (${GeminiVoiceCatalog.enforceVoiceForAgent(agentId, current.geminiVoiceName).name})",
                    )
                    val aid = app.chatRepository.addMessage(aMsg)
                    appended += aMsg.copy(id = aid)
                }
            }
            if (appended.isNotEmpty() && _state.value.activeConversationId == convId) {
                _state.update { it.copy(messages = it.messages + appended, lastProviderLabel = modelId) }
            }
            refreshUsageSummary()
        }
    }

    private fun refreshUsageSummary() {
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) { runCatching { app.usageRepository.summary() }.getOrNull() }
            if (summary != null) {
                _state.update { it.copy(usageSummary = summary) }
            }
        }
    }

    fun setAutoAgentSwitch(enabled: Boolean) {
        viewModelScope.launch {
            app.settingsRepository.update { it.copy(autoAgentSwitchEnabled = enabled) }
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            publishCaptionStatus(if (enabled) "Auto Agent switching ON." else "Auto Agent switching OFF.")
        }
    }

    init {
        ReetForegroundTurnBus.registerStop(this) {
            stop()
            stopSpeaking()
        }
        viewModelScope.launch {
            _state.collect { state -> publishForegroundTurnState(state) }
        }
        viewModelScope.launch {
            app.ensureReetMemoriesSeeded()
            withContext(Dispatchers.IO) { app.providerRepository.ensureDefaults() }
            val rawSettings = app.settingsRepository.current()
            settings = AgentConfigPolicy.effectiveSettings(rawSettings)
            val activeAgent = AgentConfigPolicy.activeAgent(settings)
            val activeProfile = AgentConfigPolicy.profileFor(settings, activeAgent)
            AgentActivityLog.setActiveAgentContext(activeAgent, activeProfile.mode)
            app.guardian.updateRuntime(
                agent = activeAgent.displayName,
                model = settings.activeModelKey.substringAfter("::", ""),
                voiceEngine = "Gemini Live",
                voiceModel = settings.geminiLiveModel,
            )
            val transcriptionReady = withContext(Dispatchers.IO) {
                app.audioTranscriber.isConfigured(settings)
            }
            _state.update {
                it.copy(
                    activeAgent = activeAgent,
                    agentMode = activeProfile.mode,
                    activeModelKey = settings.activeModelKey,
                    webSearchOn = settings.webSearchEnabled,
                    thinkingLevel = settings.thinkingLevel,
                    thinkingBudget = settings.thinkingBudget,
                    transcriptionConfigured = transcriptionReady,
                    speechLanguage = settings.speechLanguage,
                    userName = settings.userName,
                    reetuStyle = settings.reetuStyle,
                    jarvisModeEnabled = settings.jarvisModeEnabled,
                )
            }
            refreshConversations()
            refreshModels()
            refreshUsageSummary()
            surfaceMissedRemindersIfAny()
        }
        viewModelScope.launch {
            // Keep active AI agent / mode / voice / model selection in sync with Settings & voice commands.
            app.settingsRepository.settings.collect { latest ->
                val effective = AgentConfigPolicy.effectiveSettings(latest)
                val nextAgent = AgentConfigPolicy.activeAgent(effective)
                val nextProfile = AgentConfigPolicy.profileFor(effective, nextAgent)
                val agentChanged = _state.value.activeAgent != nextAgent
                settings = effective
                app.guardian.updateRuntime(
                    agent = nextAgent.displayName,
                    model = effective.activeModelKey.substringAfter("::", ""),
                    voiceEngine = "Gemini Live",
                    voiceModel = effective.geminiLiveModel,
                )
                AgentActivityLog.setActiveAgentContext(nextAgent, nextProfile.mode)
                _state.update { current ->
                    current.copy(
                        activeAgent = nextAgent,
                        agentMode = nextProfile.mode,
                        jarvisModeEnabled = nextAgent == AgentId.JARVIS,
                        reetuStyle = effective.reetuStyle,
                        userName = effective.userName,
                        speechLanguage = effective.speechLanguage,
                        activeModelKey = effective.activeModelKey,
                        webSearchOn = effective.webSearchEnabled,
                        thinkingLevel = effective.thinkingLevel,
                        thinkingBudget = effective.thinkingBudget,
                    )
                }
                if (agentChanged) {
                    // Instantly halt previous personality's voice so REET/JARVIS never bleed across a switch.
                    val wasLive = geminiLiveSession?.isActive() == true
                    stopSpeaking()
                    if (wasLive) {
                        geminiLiveSession?.stop()
                        if (effective.geminiLiveDuplexEnabled) {
                            startGeminiLive()
                        }
                    }
                    warmUpVoiceEngine()
                    if (!isRequestActive() && !_state.value.isStreaming) {
                        restoreAgentConversation(nextAgent, effective)
                    } else {
                        refreshConversations()
                    }
                    refreshModels()
                }
            }
        }
        viewModelScope.launch {
            ReminderScheduler.missedAlerts.collect {
                surfaceMissedRemindersIfAny()
            }
        }
        viewModelScope.launch {
            // The floating-orb service owns a separate headless ChatViewModel over
            // the same SQLite store; refresh an already-open Chat tab when it writes.
            ChatSyncBus.version.drop(1).collect {
                scheduleStoreSync()
            }
        }
    }

    private fun scheduleStoreSync() {
        chatSyncJob?.cancel()
        chatSyncJob = viewModelScope.launch {
            delay(120)
            syncFromStoreIfIdle()
        }
    }

    private fun isRequestActive(): Boolean =
        requestGuard.requestInFlight || streamingJob?.isActive == true

    private suspend fun syncFromStoreIfIdle() {
        val snapshot = _state.value
        if (!ChatSyncPolicy.canAutoRefresh(
                isStreaming = snapshot.isStreaming,
                requestInFlight = snapshot.requestInFlight,
                localRequestInFlight = isRequestActive(),
            )
        ) {
            return
        }
        refreshConversations()
        val activeId = snapshot.activeConversationId ?: return
        val conversation = withContext(Dispatchers.IO) {
            app.chatRepository.conversation(activeId)
        } ?: return
        val messages = withContext(Dispatchers.IO) { app.chatRepository.messages(activeId) }
        val project = conversation.projectId?.let { pid ->
            withContext(Dispatchers.IO) { app.projectRepository.get(pid) }
        }
        val stepsMap = messages
            .filter { it.actionSteps.isNotEmpty() }
            .associate { it.id to it.actionSteps }
        _state.update { current ->
            if (!ChatSyncPolicy.shouldApplyActiveConversation(
                    targetConversationId = activeId,
                    currentConversationId = current.activeConversationId,
                    isStreaming = current.isStreaming,
                    requestInFlight = current.requestInFlight,
                    localRequestInFlight = isRequestActive(),
                )
            ) {
                current
            } else {
                val lastAssistant = messages.lastOrNull { it.role == Role.ASSISTANT }
                current.copy(
                    activeTitle = conversation.title,
                    activeAssistantId = conversation.assistantId,
                    activeProjectId = project?.id,
                    activeProjectName = project?.name.orEmpty(),
                    messages = messages,
                    messageActionSteps = stepsMap,
                    currentActionSteps = lastAssistant?.actionSteps.orEmpty(),
                    lastProviderLabel = lastAssistant?.modelLabel
                        ?.takeIf { it.isNotBlank() } ?: current.lastProviderLabel,
                )
            }
        }
    }

    private suspend fun surfaceMissedRemindersIfAny() {
        val missed = withContext(Dispatchers.IO) {
            ReminderScheduler.consumeMissedNotifications(app)
        }
        if (missed.isNotEmpty()) {
            val titles = missed.joinToString(", ") { it.title }
            _state.update {
                it.copy(
                    banner = "Reminder alert miss hua ($titles) kyunki Notifications permission OFF hai — Permissions Center me ON karo.",
                )
            }
        }
    }

    // -- conversation list ------------------------------------------------

    fun refreshConversations() {
        val currentAgent = _state.value.activeAgent
        viewModelScope.launch {
            val all = withContext(Dispatchers.IO) {
                app.chatRepository.conversations(includeArchived = true, agentId = currentAgent)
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
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            val activeAgent = AgentConfigPolicy.activeAgent(settings)
            val profile = AgentConfigPolicy.profileFor(settings, activeAgent)
            AgentActivityLog.setActiveAgentContext(activeAgent, profile.mode)
            val transcriptionReady = withContext(Dispatchers.IO) {
                app.audioTranscriber.isConfigured(settings)
            }
            _state.update {
                it.copy(
                    activeAgent = activeAgent,
                    agentMode = profile.mode,
                    activeModelKey = settings.activeModelKey,
                    webSearchOn = settings.webSearchEnabled,
                    thinkingLevel = settings.thinkingLevel,
                    thinkingBudget = settings.thinkingBudget,
                    transcriptionConfigured = transcriptionReady,
                    speechLanguage = settings.speechLanguage,
                    userName = settings.userName,
                    reetuStyle = settings.reetuStyle,
                    jarvisModeEnabled = activeAgent == AgentId.JARVIS,
                )
            }
            refreshConversations()
            refreshModels()
            refreshUsageSummary()
            surfaceMissedRemindersIfAny()
        }
    }

    fun refreshModels() {
        viewModelScope.launch {
            val models = withContext(Dispatchers.IO) { app.chatEngine.availableModels(settings) }
            _state.update { it.copy(models = models) }
        }
    }

    fun searchConversations(query: String) {
        val currentAgent = _state.value.activeAgent
        _state.update { it.copy(searchQuery = query) }
        viewModelScope.launch {
            val results = if (query.isBlank()) {
                emptyList()
            } else {
                withContext(Dispatchers.IO) { app.chatRepository.search(query, agentId = currentAgent) }
            }
            _state.update { it.copy(searchResults = results) }
        }
    }

    // -- dual agent switching & mode control -------------------------------

    fun switchAgent(target: AgentId) {
        if (_state.value.activeAgent == target) return
        val wasLive = geminiLiveSession?.isActive() == true
        stop()
        stopSpeaking()
        viewModelScope.launch {
            _state.update { it.copy(activeAgent = target, banner = null) }
            app.settingsRepository.switchActiveAgent(target)
            val latest = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            settings = latest
            val profile = AgentConfigPolicy.profileFor(latest, target)
            AgentActivityLog.setActiveAgentContext(target, profile.mode)
            app.guardian.updateRuntime(agent = target.displayName)
            GuardianLog.info(
                component = GuardianComponent.AI_MODEL,
                message = "Active agent switched to ${target.displayName}",
                detail = "Mode=${profile.mode.label}; model=${profile.modelKey.substringAfter("::")}",
                agent = target.displayName,
            )
            AgentActivityLog.record(
                phase = AgentPhase.PLANNING,
                title = "Switched active agent to ${target.displayName}",
                detail = "${profile.mode.label} · Model: ${profile.modelKey.substringAfter("::")}",
                agentId = target,
                agentMode = profile.mode,
            )
            restoreAgentConversation(target, latest)
            if (wasLive && latest.geminiLiveDuplexEnabled) {
                startGeminiLive()
            }
        }
    }

    fun setAgentMode(mode: AgentMode) {
        val target = _state.value.activeAgent
        viewModelScope.launch {
            app.settingsRepository.setAgentMode(target, mode)
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            AgentActivityLog.setActiveAgentContext(target, mode)
            AgentActivityLog.record(
                phase = AgentPhase.PLANNING,
                title = "${target.displayName} mode -> ${mode.label}",
                detail = mode.directive,
                agentId = target,
                agentMode = mode,
            )
            _state.update { it.copy(agentMode = mode, banner = null) }
        }
    }

    fun updateActiveAgentProfile(transform: (AgentProfileConfig) -> AgentProfileConfig) {
        val target = _state.value.activeAgent
        viewModelScope.launch {
            app.settingsRepository.updateAgentProfile(target, transform)
            refreshFromSettings()
        }
    }

    private suspend fun restoreAgentConversation(target: AgentId, currentSettings: AppSettings) {
        val targetConvId = AgentConfigPolicy.activeConversationId(currentSettings, target)
        val agentConvs = withContext(Dispatchers.IO) {
            app.chatRepository.conversations(includeArchived = true, agentId = target)
        }
        val projects = withContext(Dispatchers.IO) { app.projectRepository.list() }
        val nonArchived = agentConvs.filterNot { it.archived }
        val archived = agentConvs.filter { it.archived }
        val candidate = targetConvId?.let { id -> agentConvs.firstOrNull { it.id == id } }
            ?: nonArchived.firstOrNull()
        if (targetConvId != candidate?.id) {
            app.settingsRepository.setAgentActiveConversation(target, candidate?.id)
        }
        if (candidate != null) {
            val messages = withContext(Dispatchers.IO) { app.chatRepository.messages(candidate.id) }
            val project = candidate.projectId?.let { pid -> projects.firstOrNull { it.id == pid } }
            val stepsMap = messages.filter { it.actionSteps.isNotEmpty() }.associate { it.id to it.actionSteps }
            _state.update {
                it.copy(
                    activeAgent = target,
                    agentMode = AgentConfigPolicy.profileFor(currentSettings, target).mode,
                    activeModelKey = currentSettings.activeModelKey,
                    webSearchOn = currentSettings.webSearchEnabled,
                    speechLanguage = currentSettings.speechLanguage,
                    conversations = nonArchived,
                    archivedConversations = archived,
                    projects = projects,
                    activeConversationId = candidate.id,
                    activeTitle = candidate.title,
                    activeAssistantId = candidate.assistantId,
                    activeProjectId = project?.id,
                    activeProjectName = project?.name.orEmpty(),
                    messages = messages,
                    draft = "",
                    pendingAttachments = emptyList(),
                    banner = null,
                    currentActionSteps = messages.lastOrNull()?.actionSteps.orEmpty(),
                    messageActionSteps = stepsMap,
                    pendingConfirmation = null,
                    lastProviderLabel = messages.lastOrNull { m -> m.role == Role.ASSISTANT }?.modelLabel.orEmpty(),
                )
            }
        } else {
            _state.update {
                it.copy(
                    activeAgent = target,
                    agentMode = AgentConfigPolicy.profileFor(currentSettings, target).mode,
                    activeModelKey = currentSettings.activeModelKey,
                    webSearchOn = currentSettings.webSearchEnabled,
                    speechLanguage = currentSettings.speechLanguage,
                    conversations = nonArchived,
                    archivedConversations = archived,
                    projects = projects,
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
    }

    // -- conversation actions ---------------------------------------------

    fun newChat() {
        stop()
        stopGeminiLive()
        stopSpeaking()
        val agent = _state.value.activeAgent
        viewModelScope.launch {
            app.settingsRepository.setAgentActiveConversation(agent, null)
        }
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
        stopGeminiLive()
        stopSpeaking()
        viewModelScope.launch {
            app.settingsRepository.setAgentActiveConversation(_state.value.activeAgent, null)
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
        stopGeminiLive()
        stopSpeaking()
        viewModelScope.launch {
            val conversation = withContext(Dispatchers.IO) { app.chatRepository.conversation(id) }
            if (conversation == null) {
                refreshConversations()
                _state.update {
                    it.copy(banner = "Yeh chat ab available nahi hai — deleted ho sakti hai.")
                }
                return@launch
            }
            val messages = withContext(Dispatchers.IO) { app.chatRepository.messages(id) }
            val project = conversation.projectId?.let { pid ->
                withContext(Dispatchers.IO) { app.projectRepository.get(pid) }
            }
            if (conversation.agentId != _state.value.activeAgent) {
                _state.update { it.copy(activeAgent = conversation.agentId) }
                app.settingsRepository.switchActiveAgent(conversation.agentId)
                settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            }
            app.settingsRepository.setAgentActiveConversation(conversation.agentId, id)
            val stepsMap = messages
                .filter { it.actionSteps.isNotEmpty() }
                .associate { it.id to it.actionSteps }
            _state.update {
                it.copy(
                    activeAgent = conversation.agentId,
                    agentMode = AgentConfigPolicy.profileFor(settings, conversation.agentId).mode,
                    activeConversationId = id,
                    activeTitle = conversation.title,
                    activeAssistantId = conversation.assistantId,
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
            val current = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            val activeAgent = AgentConfigPolicy.activeAgent(current)
            val id = withContext(Dispatchers.IO) {
                app.chatRepository.createConversation(
                    title = "Chat with $assistantName",
                    assistantId = assistantId,
                    modelKey = current.activeModelKey,
                    agentId = activeAgent,
                )
            }
            app.settingsRepository.setAgentActiveConversation(activeAgent, id)
            refreshConversations()
            openConversation(id)
        }
    }

    // -- composing --------------------------------------------------------

    fun setDraft(text: String) = _state.update { it.copy(draft = text) }

    fun setVoiceMuted(muted: Boolean) {
        if (muted) {
            stopGeminiLive()
            stopSpeaking()
        }
        _state.update { it.copy(voiceMuted = muted) }
    }

    fun toggleVoiceMute() {
        setVoiceMuted(!_state.value.voiceMuted)
    }

    fun addAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val currentSettings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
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
                            banner = "Audio attached. Configure transcription in Settings → Voice & Gemini Live → Voice, Gemini Live & Speech to transcribe automatically.",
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
        val targetAgent = _state.value.activeAgent
        viewModelScope.launch {
            app.settingsRepository.updateAgentProfile(targetAgent) { it.copy(modelKey = key) }
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            _state.update { it.copy(activeModelKey = key) }
            val conversationId = _state.value.activeConversationId
            if (conversationId != null) {
                withContext(Dispatchers.IO) { app.chatRepository.setModel(conversationId, key) }
            }
        }
    }

    fun setThinkingLevel(level: ThinkingLevel) {
        viewModelScope.launch {
            app.settingsRepository.update { it.copy(thinkingLevel = level) }
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            _state.update { it.copy(thinkingLevel = settings.thinkingLevel) }
        }
    }

    fun setThinkingBudget(tokens: Int) {
        val safe = tokens.coerceIn(1, 32768)
        viewModelScope.launch {
            app.settingsRepository.update { it.copy(thinkingBudget = safe) }
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            _state.update { it.copy(thinkingBudget = settings.thinkingBudget) }
        }
    }

    fun toggleWebSearch() {
        val targetAgent = _state.value.activeAgent
        viewModelScope.launch {
            val next = !_state.value.webSearchOn
            app.settingsRepository.updateAgentProfile(targetAgent) {
                it.copy(permissions = it.permissions.copy(webSearchEnabled = next))
            }
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            val banner = if (next && settings.searchProvider == SearchProviderType.NONE) {
                "Web search is on, but no search provider is configured. Add a Tavily or Brave key in Settings → Hidden Advanced (long-press) → Web search & proxy."
            } else {
                null
            }
            _state.update { it.copy(webSearchOn = next, banner = banner ?: it.banner) }
        }
    }

    // -- T2 confirmation actions (for ConfirmSheet / inline UI / voice) ---

    fun confirmPendingAction() {
        val pending = _state.value.pendingConfirmation ?: return
        if (requestGuard.requestInFlight || _state.value.isStreaming) return
        stopSpeaking()
        launchRequest {
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            val conversationId = existingConversationIdOrNull(pending.conversationId)
                ?: ensureActiveConversation(pending.detail.ifBlank { "Action confirmation" }, settings)
            _state.update { it.copy(pendingConfirmation = null) }
            if (ActionGate.isExpired(pending)) {
                val expiredReply = "Confirmation time khatam ho gaya. Command dobara bolo."
                appendAssistantOutcomeMessage(
                    conversationId = conversationId,
                    content = expiredReply,
                    modelLabel = phoneModelLabel(settings),
                    isError = true,
                    steps = emptyList(),
                    speakTextIfEnabled = expiredReply,
                    currentSettings = settings,
                    speakOverride = pending.speakAfter,
                )
                return@launchRequest
            }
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
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            val conversationId = existingConversationIdOrNull(pending.conversationId)
                ?: existingConversationIdOrNull(_state.value.activeConversationId)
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
            if (shouldSpeakOutput(settings, pending.speakAfter)) {
                speakText("Theek hai, cancel kar diya.", settings)
            }
            publishCaptionReply("Theek hai, cancel kar diya.", streaming = false)
        }
    }

    // -- sending ----------------------------------------------------------

    fun send() = sendInternal(speakOverride = false)

    fun sendVoiceCommand(
        transcript: String,
        interrupt: Boolean = true,
        wokenAgent: AgentId? = null,
    ) {
        val clean = transcript.trim()
        if (clean.isEmpty()) return
        AgentConfigPolicy.parseVoiceAgentSwitch(clean)?.let { targetAgent ->
            handleAgentVoiceSwitch(targetAgent)
            return
        }
        JarvisModePolicy.parseCommand(clean)?.let { action ->
            handleJarvisModeVoiceToggle(action)
            return
        }
        val snapshot = _state.value
        val turnBusy = isRequestActive() || snapshot.isStreaming
        val activityActive = turnBusy || snapshot.speaking || snapshot.speechPending
        if (interrupt && activityActive && VoiceInterruptPolicy.isExplicitStopCommand(clean)) {
            // Only an explicit stop/cancel interrupts active work; queued follow-ups are dropped too.
            clearQueuedVoiceCommands()
            stopSpeaking()
            if (turnBusy) {
                stop()
            } else {
                publishCaptionStatus("Ruk gayi.")
            }
            return
        }
        when (VoiceInterruptPolicy.decide(clean, turnBusy)) {
            VoiceCommandDisposition.INTERRUPT_STOP -> {
                if (interrupt) {
                    clearQueuedVoiceCommands()
                    publishCaptionStatus("Ruk gayi.")
                    stop()
                }
            }
            VoiceCommandDisposition.QUEUE_FOR_TURN -> enqueueQueuedVoiceCommand(clean)
            VoiceCommandDisposition.SEND_NOW -> {
                // Voice turns prioritize the latest user instruction and must not overwrite an unsent Chat draft.
                sendInternal(speakOverride = true, voiceText = clean, interrupt = interrupt, wokenAgent = wokenAgent)
            }
        }
    }

    /** Switches active REET/JARVIS identity cleanly when woken via "Hey Reet" or "Hey Jarvis". */
    suspend fun switchAgentFromWakeWord(targetAgent: AgentId): AppSettings {
        val current = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
        if (AgentConfigPolicy.activeAgent(current) == targetAgent) return current
        app.settingsRepository.switchActiveAgent(targetAgent)
        val latest = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
        settings = latest
        val profile = AgentConfigPolicy.profileFor(latest, targetAgent)
        AgentActivityLog.setActiveAgentContext(targetAgent, profile.mode)
        app.guardian.updateRuntime(agent = targetAgent.displayName)
        GuardianLog.info(
            component = GuardianComponent.AI_MODEL,
            message = "Wake-word agent switch: ${targetAgent.displayName}",
            detail = "Mode=${profile.mode.label}; model=${profile.modelKey.substringAfter("::")}",
            agent = targetAgent.displayName,
        )
        restoreAgentConversation(targetAgent, latest)
        _state.update {
            it.copy(
                activeAgent = targetAgent,
                agentMode = profile.mode,
                jarvisModeEnabled = targetAgent == AgentId.JARVIS,
                activeModelKey = latest.activeModelKey,
                webSearchOn = latest.webSearchEnabled,
                speechLanguage = latest.speechLanguage,
                reetuStyle = latest.reetuStyle,
                banner = null,
            )
        }
        return latest
    }

    /** Persists a Jarvis / Reet agent transition and returns confirmation spoken to the user. */
    private suspend fun applyJarvisModeToggle(enabled: Boolean): String {
        val target = if (enabled) AgentId.JARVIS else AgentId.REET
        _state.update { it.copy(activeAgent = target, jarvisModeEnabled = enabled, banner = null) }
        app.settingsRepository.switchActiveAgent(target)
        val raw = app.settingsRepository.current()
        if (raw.hudDashboardMode != HudDashboardMode.JARVIS_DASHBOARD) {
            app.settingsRepository.setHudDashboardMode(
                if (enabled) HudDashboardMode.JARVIS_DASHBOARD
                else HudDashboardMode.CLASSIC_COMPANION,
            )
        }
        settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
        val profile = AgentConfigPolicy.profileFor(settings, target)
        app.guardian.updateRuntime(agent = target.displayName)
        GuardianLog.info(
            component = GuardianComponent.AI_MODEL,
            message = "Jarvis Mode ${if (enabled) "enabled" else "disabled"}",
            detail = "Active agent=${target.displayName}; mode=${profile.mode.label}",
            agent = target.displayName,
        )
        AgentActivityLog.setActiveAgentContext(target, profile.mode)
        val reply = JarvisModePolicy.confirmationFor(
            if (enabled) JarvisModePolicy.Action.ENABLE else JarvisModePolicy.Action.DISABLE,
        )
        _state.update {
            it.copy(
                activeAgent = target,
                agentMode = profile.mode,
                jarvisModeEnabled = enabled,
                activeModelKey = settings.activeModelKey,
                webSearchOn = settings.webSearchEnabled,
                speechLanguage = settings.speechLanguage,
                reetuStyle = settings.reetuStyle,
                banner = null,
            )
        }
        return reply
    }

    private fun handleAgentVoiceSwitch(target: AgentId) {
        stop()
        stopSpeaking()
        viewModelScope.launch {
            _state.update { it.copy(activeAgent = target, banner = null) }
            app.settingsRepository.switchActiveAgent(target)
            val latest = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            settings = latest
            val profile = AgentConfigPolicy.profileFor(latest, target)
            AgentActivityLog.setActiveAgentContext(target, profile.mode)
            restoreAgentConversation(target, latest)
            val reply = if (target == AgentId.JARVIS) {
                "Jarvis AI activated. Tactical assistant online."
            } else {
                "Reet AI activated. Haan bolo, main sun rahi hoon."
            }
            val conversationId = ensureActiveConversation(reply, latest)
            appendAssistantOutcomeMessage(
                conversationId = conversationId,
                content = reply,
                modelLabel = phoneModelLabel(latest),
                isError = false,
                steps = emptyList(),
                speakTextIfEnabled = reply,
                currentSettings = latest,
                speakOverride = true,
            )
        }
    }

    /** Voice toggle applies immediately, even mid-task, so the Jarvis HUD/intro can react at once. */
    private fun handleJarvisModeVoiceToggle(action: JarvisModePolicy.Action) {
        val enabled = action == JarvisModePolicy.Action.ENABLE
        viewModelScope.launch {
            val reply = applyJarvisModeToggle(enabled)
            if (!isRequestActive() && !_state.value.isStreaming) {
                val targetAgent = if (enabled) AgentId.JARVIS else AgentId.REET
                val switched = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
                settings = switched
                restoreAgentConversation(targetAgent, switched)
                val conversationId = ensureActiveConversation(reply, switched)
                appendAssistantOutcomeMessage(
                    conversationId = conversationId,
                    content = reply,
                    modelLabel = phoneModelLabel(switched),
                    isError = false,
                    steps = emptyList(),
                    speakTextIfEnabled = reply,
                    currentSettings = switched,
                    speakOverride = true,
                )
            } else {
                publishCaptionReply(reply, streaming = false)
                if (shouldSpeakOutput(settings, true)) {
                    speakText(reply, settings)
                }
            }
        }
    }

    /** Mid-task voice instruction: keep the active turn running and replay this after it ends. */
    private fun enqueueQueuedVoiceCommand(text: String) {
        if (!voiceQueue.enqueue(text)) return
        publishVoiceQueue()
        publishCaptionStatus("Note kar liya, baad me: $text")
    }

    fun clearQueuedVoiceCommands() {
        if (clearVoiceQueue()) {
            publishCaptionStatus("Queued instructions hata diye.")
        }
    }

    private fun clearVoiceQueue(): Boolean {
        val removed = voiceQueue.clear()
        queuedVoiceDrainJob?.cancel()
        queuedVoiceDrainJob = null
        VoiceQueueBus.publish(emptyList())
        return removed.isNotEmpty()
    }

    private fun publishVoiceQueue() {
        VoiceQueueBus.publish(voiceQueue.snapshot())
    }

    private fun hasQueuedVoiceCommands(): Boolean = !voiceQueue.isEmpty()

    private fun scheduleQueuedVoiceDrain() {
        if (voiceQueue.isEmpty()) return
        queuedVoiceDrainJob?.cancel()
        queuedVoiceDrainJob = viewModelScope.launch {
            // Let the finished turn publish its outcome state before replaying the queued command.
            delay(40)
            if (isRequestActive() || _state.value.isStreaming) return@launch
            val next = voiceQueue.poll() ?: return@launch
            publishVoiceQueue()
            publishCaptionStatus("Ab: $next")
            sendInternal(speakOverride = true, voiceText = next, interrupt = false)
        }
    }

    fun togglePlanMode() {
        _state.update { it.copy(planModeEnabled = !it.planModeEnabled) }
    }

    fun toggleQueuePaused() {
        val nextPaused = !_state.value.queuePaused
        _state.update { it.copy(queuePaused = nextPaused) }
        if (!nextPaused && !isRequestActive() && !_state.value.isStreaming) {
            scheduleChatQueueDrain()
        }
    }

    fun removeQueuedMessage(id: Long) {
        _state.update { current ->
            current.copy(queuedMessages = current.queuedMessages.filterNot { it.id == id })
        }
    }

    fun moveQueuedMessageUp(id: Long) {
        _state.update { current ->
            val list = current.queuedMessages.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            if (idx > 0) {
                val item = list.removeAt(idx)
                list.add(idx - 1, item)
            }
            current.copy(queuedMessages = list)
        }
    }

    fun sendQueuedNow(id: Long) {
        val item = _state.value.queuedMessages.firstOrNull { it.id == id } ?: return
        _state.update { current ->
            current.copy(queuedMessages = current.queuedMessages.filterNot { it.id == id })
        }
        sendInternal(
            speakOverride = false,
            queuedItem = item,
            interrupt = _state.value.isStreaming || requestGuard.requestInFlight,
        )
    }

    private fun scheduleChatQueueDrain() {
        val snap = _state.value
        if (snap.queuePaused || snap.queuedMessages.isEmpty()) return
        queuedChatDrainJob?.cancel()
        queuedChatDrainJob = viewModelScope.launch {
            delay(180L)
            val current = _state.value
            if (current.queuePaused || isRequestActive() || current.isStreaming) return@launch
            val next = current.queuedMessages.firstOrNull() ?: return@launch
            _state.update { s -> s.copy(queuedMessages = s.queuedMessages.drop(1)) }
            sendInternal(speakOverride = false, queuedItem = next, interrupt = false)
        }
    }

    private fun sendInternal(
        speakOverride: Boolean,
        voiceText: String? = null,
        interrupt: Boolean = false,
        wokenAgent: AgentId? = null,
        queuedItem: QueuedChatMessage? = null,
    ) {
        var snapshot = _state.value
        if (snapshot.isStreaming || requestGuard.requestInFlight) {
            if (!interrupt) {
                if (voiceText == null && queuedItem == null) {
                    val qText = snapshot.draft.trim()
                    val qAtts = snapshot.pendingAttachments
                    if (qText.isNotEmpty() || qAtts.isNotEmpty()) {
                        val queued = QueuedChatMessage(
                            id = nextQueuedChatId++,
                            text = qText,
                            attachments = qAtts,
                        )
                        _state.update {
                            it.copy(
                                queuedMessages = it.queuedMessages + queued,
                                draft = "",
                                pendingAttachments = emptyList(),
                            )
                        }
                    }
                }
                return
            }
            stopSpeaking()
            requestGuard.cancelActive()
            streamingJob?.cancel()
            streamingJob = null
            AgentActionCoordinator.nextCommandToken()
            _state.update {
                it.copy(
                    isStreaming = false,
                    requestInFlight = false,
                    streamingMessageId = null,
                    analyzingScreen = false,
                )
            }
            snapshot = _state.value
        }
        val text = (queuedItem?.text ?: voiceText ?: snapshot.draft).trim()
        val attachments = when {
            queuedItem != null -> queuedItem.attachments
            voiceText != null -> emptyList()
            else -> snapshot.pendingAttachments
        }
        if (text.isEmpty() && attachments.isEmpty()) return

        stopSpeaking()
        val commandToken = AgentActionCoordinator.nextCommandToken()
        if (voiceText != null) {
            VoiceSessionBus.publish(VoiceSessionState.COMMAND_DETECTED)
            beginCaptionTurn(text)
            warmUpVoiceEngine()
        }

        if (attachments.any { it.kind == AttachmentKind.IMAGE } &&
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
            if (!memoriesSeededOnce) {
                app.ensureReetMemoriesSeeded()
                memoriesSeededOnce = true
            }
            if (wokenAgent != null) {
                switchAgentFromWakeWord(wokenAgent)
            }
            settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
            val activePending = _state.value.pendingConfirmation
            val hasUnexpiredPending = activePending != null && !ActionGate.isExpired(activePending) && attachments.isEmpty()
            if (wokenAgent == null && !hasUnexpiredPending && text.isNotBlank()) {
                val routedAgent = AutoAgentRouter.decideAgent(
                    userText = text,
                    currentAgent = AgentConfigPolicy.activeAgent(settings),
                    explicitWakeAgent = null,
                    autoSwitchEnabled = settings.autoAgentSwitchEnabled,
                )
                if (routedAgent != AgentConfigPolicy.activeAgent(settings)) {
                    switchAgentFromWakeWord(routedAgent)
                    settings = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
                }
            }
            val conversationId = ensureActiveConversation(text, settings)

            val userMessage = Message(
                conversationId = conversationId,
                role = Role.USER,
                content = text,
                attachments = attachments,
            )
            val insertedId = withContext(Dispatchers.IO) { app.chatRepository.addMessage(userMessage) }
            val stored = userMessage.copy(id = insertedId)
            _state.update {
                it.copy(
                    messages = it.messages + stored,
                    draft = if (voiceText == null && queuedItem == null) "" else it.draft,
                    pendingAttachments = if (voiceText == null && queuedItem == null) emptyList() else it.pendingAttachments,
                    banner = null,
                    currentActionSteps = emptyList(),
                )
            }

            // 1. Check or clear active T2 confirmation.
            val pending = _state.value.pendingConfirmation
            if (pending != null) {
                if (attachments.isNotEmpty()) {
                    _state.update { it.copy(pendingConfirmation = null) }
                } else {
                    val intent = ActionGate.classifyConfirmation(text)
                    if (ActionGate.isExpired(pending)) {
                        _state.update { it.copy(pendingConfirmation = null) }
                        if (intent != ConfirmIntent.UNRELATED) {
                            val expiredReply = "Confirmation time khatam ho gaya. Command dobara bolo."
                            appendAssistantOutcomeMessage(
                                conversationId = conversationId,
                                content = expiredReply,
                                modelLabel = phoneModelLabel(settings),
                                isError = true,
                                steps = emptyList(),
                                speakTextIfEnabled = expiredReply,
                                currentSettings = settings,
                                speakOverride = speakOverride,
                            )
                            return@launchRequest
                        }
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
            }

            // 2. Capture lasting personal facts mentioned in chat (no romance).
            if (settings.autoSaveMemories && text.isNotBlank()) {
                captureUserMemories(text, settings)
            }

            // 3. Deterministic fast-path (works offline even if every AI provider fails).
            // Agent switching and Jarvis Mode on/off are always available, even when Phone Control is switched off.
            if (attachments.isEmpty()) {
                AgentConfigPolicy.parseVoiceAgentSwitch(text)?.let { targetAgent ->
                    _state.update { it.copy(activeAgent = targetAgent, banner = null) }
                    app.settingsRepository.switchActiveAgent(targetAgent)
                    val switched = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
                    settings = switched
                    val reply = if (targetAgent == AgentId.JARVIS) {
                        "Jarvis AI activated. Tactical systems ready."
                    } else {
                        "Reet AI activated. Haan bolo, main sun rahi hoon."
                    }
                    restoreAgentConversation(targetAgent, switched)
                    val targetConvId = ensureActiveConversation(reply, switched)
                    appendAssistantOutcomeMessage(
                        conversationId = targetConvId,
                        content = reply,
                        modelLabel = phoneModelLabel(switched),
                        isError = false,
                        steps = emptyList(),
                        speakTextIfEnabled = reply,
                        currentSettings = switched,
                        speakOverride = speakOverride,
                    )
                    return@launchRequest
                }
                JarvisModePolicy.parseCommand(text)?.let { action ->
                    val enabled = action == JarvisModePolicy.Action.ENABLE
                    val targetAgent = if (enabled) AgentId.JARVIS else AgentId.REET
                    val reply = applyJarvisModeToggle(enabled)
                    val switched = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
                    settings = switched
                    restoreAgentConversation(targetAgent, switched)
                    val targetConvId = ensureActiveConversation(reply, switched)
                    appendAssistantOutcomeMessage(
                        conversationId = targetConvId,
                        content = reply,
                        modelLabel = phoneModelLabel(switched),
                        isError = false,
                        steps = emptyList(),
                        speakTextIfEnabled = reply,
                        currentSettings = switched,
                        speakOverride = speakOverride,
                    )
                    return@launchRequest
                }
            }
            val directAction = if (
                settings.phoneControlEnabled &&
                attachments.isEmpty()
            ) {
                PhoneActionProtocol.matchDirectCommand(text)
            } else {
                null
            }
            if (directAction != null) {
                publishCaptionStatus(quickPreStatusFor(directAction))
                handleDirectPhoneCommand(conversationId, directAction, settings, speakOverride, commandToken)
                return@launchRequest
            }

            // 4. Multi-step LLM tool loop / chat stream.
            VoiceSessionBus.publish(VoiceSessionState.UNDERSTANDING)
            generateReply(conversationId, _state.value.messages, settings, speakOverride, commandToken)
        }
    }

    private fun quickPreStatusFor(call: PhoneActionCall): String = when (call.tool.lowercase(java.util.Locale.ROOT)) {
        "open_app" -> "${(call.args["app"] ?: call.args["name"]).orEmpty().ifBlank { "App" }} khol rahi hoon..."
        "play_youtube" -> "${call.args["query"].orEmpty().ifBlank { "Video" }} search kar rahi hoon..."
        "tap_text" -> "${(call.args["text"] ?: call.args["label"]).orEmpty().ifBlank { "Option" }} khol rahi hoon..."
        else -> "${ToolCatalog.titleFor(call.tool)}..."
    }

    private suspend fun existingConversationIdOrNull(id: Long?): Long? {
        if (id == null || id <= 0L) return null
        return withContext(Dispatchers.IO) {
            runCatching { app.chatRepository.conversation(id) }.getOrNull()?.id
        }
    }

    private suspend fun ensureActiveConversation(seedTitle: String, currentSettings: AppSettings): Long {
        val effectiveAgent = AgentConfigPolicy.activeAgent(currentSettings)
        var snapshot = _state.value
        if (snapshot.activeAgent != effectiveAgent) {
            restoreAgentConversation(effectiveAgent, currentSettings)
            snapshot = _state.value
        }
        val existingId = snapshot.activeConversationId
        if (existingId != null) {
            val existingConversation = withContext(Dispatchers.IO) {
                runCatching { app.chatRepository.conversation(existingId) }.getOrNull()
            }
            if (existingConversation != null && existingConversation.agentId == effectiveAgent) {
                return existingId
            }
            if (existingConversation != null && existingConversation.agentId != effectiveAgent) {
                // Active conversation belongs to the other agent: restore this agent's own
                // persisted conversation (or start fresh) instead of cross-contaminating history.
                restoreAgentConversation(effectiveAgent, currentSettings)
                snapshot = _state.value
                val restoredId = snapshot.activeConversationId
                if (restoredId != null && restoredId != existingId) return restoredId
            } else {
                // Active conversation was deleted or the database was cleared: never
                // write orphan messages under the stale id, start a fresh conversation.
                // Do not touch requestInFlight/isStreaming here: this runs inside the
                // active launchRequest and resetting them would drop follow-up commands
                // and open the background microphone gate mid-turn.
                _state.update {
                    it.copy(
                        activeConversationId = null,
                        activeTitle = "",
                        activeAssistantId = null,
                        activeProjectId = null,
                        activeProjectName = "",
                        messages = emptyList(),
                        currentActionSteps = emptyList(),
                        messageActionSteps = emptyMap(),
                        pendingConfirmation = null,
                        streamingMessageId = null,
                    )
                }
                snapshot = _state.value
            }
        }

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
                agentId = effectiveAgent,
            )
        }
        app.settingsRepository.setAgentActiveConversation(effectiveAgent, newId)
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

    private fun actionToolGate(currentSettings: AppSettings, tool: String): Pair<Boolean, String> {
        val profile = AgentConfigPolicy.profileFor(currentSettings)
        if (!profile.permissions.phoneControlEnabled || !profile.permissions.aiPhoneActionsEnabled) {
            return false to "${ToolCatalog.titleFor(tool)} is disabled for ${profile.agentId.displayName} (${profile.mode.label} mode). Phone Control & AI Phone Actions are OFF."
        }
        if (!currentSettings.agentProfilesConfigured) return true to ""
        val allowed = AgentConfigPolicy.filterAllowedTools(profile, null)
            .any { it.name.equals(tool, ignoreCase = true) }
        return if (allowed) {
            true to ""
        } else {
            false to "${ToolCatalog.titleFor(tool)} is disabled for ${profile.agentId.displayName} in ${profile.mode.label} mode."
        }
    }

    private suspend fun handleDirectPhoneCommand(
        conversationId: Long,
        action: PhoneActionCall,
        currentSettings: AppSettings,
        speakOverride: Boolean,
        commandToken: Long = AgentActionCoordinator.currentToken(),
    ) {
        val (toolAllowed, blockedReason) = actionToolGate(currentSettings, action.tool)
        if (!toolAllowed) {
            val blocked = PhoneExecutionResult(tool = action.tool, ok = false, message = blockedReason)
            val step = AgentLoopRunner.toActionStep(action, blocked, 0L)
            appendAssistantOutcomeMessage(
                conversationId = conversationId,
                content = blockedReason,
                modelLabel = phoneModelLabel(currentSettings),
                isError = true,
                steps = listOf(step),
                speakTextIfEnabled = blockedReason,
                currentSettings = currentSettings,
                speakOverride = speakOverride,
            )
            return
        }
        val enriched = enrichCallForGate(action)
        val preflight = PhoneControlManager.preflightTarget(app, enriched, currentSettings)
        if (preflight.error != null) {
            val err = preflight.error
            val step = AgentLoopRunner.toActionStep(enriched, err, 0L)
            appendAssistantOutcomeMessage(
                conversationId = conversationId,
                content = err.message,
                modelLabel = phoneModelLabel(currentSettings),
                isError = true,
                steps = listOf(step),
                speakTextIfEnabled = err.message,
                currentSettings = currentSettings,
                speakOverride = speakOverride,
            )
            return
        }

        val confirmTimeoutMs = if (speakOverride) {
            ActionGate.DEFAULT_VOICE_TIMEOUT_MS
        } else {
            ActionGate.DEFAULT_CHAT_TIMEOUT_MS
        }
        val call = preflight.call

        when (
            val decision = ActionGate.evaluate(
                call = call,
                confirmTimeoutMs = confirmTimeoutMs,
            )
        ) {
            is GateDecision.Refuse -> {
                val step = ActionStep(
                    id = call.id.ifBlank { "fast_${System.currentTimeMillis()}" },
                    tool = call.tool,
                    title = ToolCatalog.titleFor(call.tool),
                    ok = false,
                    message = decision.reason,
                    status = ActionStepStatus.FAILED,
                    argsSummary = AgentLoopRunner.formatArgsSummary(call.args),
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
                if (decision.call.tool == "call_number" &&
                    currentSettings.directVoiceCallEnabled &&
                    currentSettings.autoExecuteActions
                ) {
                    executeApprovedAction(
                        conversationId = conversationId,
                        call = decision.call,
                        currentSettings = currentSettings,
                        speakOverride = speakOverride,
                        commandToken = commandToken,
                    )
                    return
                }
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
                    id = call.id.ifBlank { "confirm_${System.currentTimeMillis()}" },
                    tool = call.tool,
                    title = ToolCatalog.titleFor(call.tool),
                    ok = false,
                    message = decision.promptHinglish,
                    status = ActionStepStatus.WARNING,
                    argsSummary = AgentLoopRunner.formatArgsSummary(call.args),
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
                if (!currentSettings.autoExecuteActions) {
                    val (prompt, detail) = ActionGate.confirmationPrompt(decision.call)
                    val now = System.currentTimeMillis()
                    val pending = PendingConfirmation(
                        call = decision.call,
                        promptHinglish = prompt,
                        detail = detail,
                        createdAtMs = now,
                        expiresAtMs = now + confirmTimeoutMs,
                        conversationId = conversationId,
                        speakAfter = speakOverride,
                    )
                    val step = ActionStep(
                        id = call.id.ifBlank { "confirm_${System.currentTimeMillis()}" },
                        tool = call.tool,
                        title = ToolCatalog.titleFor(call.tool),
                        ok = false,
                        message = prompt,
                        status = ActionStepStatus.WARNING,
                        argsSummary = AgentLoopRunner.formatArgsSummary(call.args),
                    )
                    _state.update { it.copy(pendingConfirmation = pending) }
                    appendAssistantOutcomeMessage(
                        conversationId = conversationId,
                        content = prompt,
                        modelLabel = phoneModelLabel(currentSettings),
                        isError = false,
                        steps = listOf(step),
                        speakTextIfEnabled = prompt,
                        currentSettings = currentSettings,
                        speakOverride = speakOverride,
                    )
                    return
                }
                executeApprovedAction(
                    conversationId = conversationId,
                    call = decision.call,
                    currentSettings = currentSettings,
                    speakOverride = speakOverride,
                    commandToken = commandToken,
                )
            }
        }
    }

    private suspend fun executeApprovedAction(
        conversationId: Long,
        call: PhoneActionCall,
        currentSettings: AppSettings,
        speakOverride: Boolean,
        commandToken: Long = AgentActionCoordinator.currentToken(),
    ) {
        val started = SystemClock.elapsedRealtime()
        VoiceSessionBus.publish(VoiceSessionState.EXECUTING)
        AgentActivityLog.record(
            phase = AgentPhase.EXECUTING,
            title = ToolCatalog.titleFor(call.tool),
            detail = AgentLoopRunner.formatArgsSummary(call.args),
        )
        val (toolAllowed, blockedReason) = actionToolGate(currentSettings, call.tool)
        val result = if (!toolAllowed) {
            PhoneExecutionResult(tool = call.tool, ok = false, message = blockedReason)
        } else {
            AgentActionCoordinator.runExclusiveUi(commandToken) {
                PhoneControlManager.execute(app, call, currentSettings)
            }
        }
        val durationMs = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
        VoiceSessionBus.publish(VoiceSessionState.VERIFYING)
        AgentActivityLog.record(
            phase = AgentPhase.VERIFYING,
            title = "${ToolCatalog.titleFor(call.tool)} · ${if (result.ok) "done" else "issue"}",
            detail = result.message,
            ok = result.ok,
        )
        if (!result.ok) {
            GuardianLog.warning(
                component = GuardianComponent.AUTOMATION,
                message = "Action failed: ${call.tool}",
                detail = result.message,
            )
        }
        val step = AgentLoopRunner.toActionStep(call, result, durationMs)
        flashOutcome(result.ok)
        val (displayMsg, spokenMsg) = decorateVoiceActionOutcome(
            conversationId = conversationId,
            call = call,
            result = result,
            speakOverride = speakOverride,
        )
        appendAssistantOutcomeMessage(
            conversationId = conversationId,
            content = displayMsg,
            modelLabel = phoneModelLabel(currentSettings),
            isError = !result.ok,
            steps = listOf(step),
            speakTextIfEnabled = spokenMsg,
            currentSettings = currentSettings,
            speakOverride = speakOverride,
        )
    }

    private fun decorateVoiceActionOutcome(
        conversationId: Long,
        call: PhoneActionCall,
        result: PhoneExecutionResult,
        speakOverride: Boolean,
    ): Pair<String, String> {
        if (!speakOverride || !result.ok) return result.message to result.message
        val tool = call.tool.lowercase(java.util.Locale.ROOT)
        val nowMs = System.currentTimeMillis()
        when {
            tool == "type_text" && !call.args["submit"].equals("true", ignoreCase = true) -> {
                val preview = call.args["text"].orEmpty().trim().take(36)
                val prompt = if (preview.isNotBlank()) {
                    "\"$preview\" type kar diya — send kar doon boss?"
                } else {
                    "Message type kar diya — send kar doon boss?"
                }
                _state.update {
                    it.copy(
                        pendingConfirmation = PendingConfirmation(
                            call = PhoneActionCall("press_send"),
                            promptHinglish = prompt,
                            detail = "Tap Send via Accessibility",
                            createdAtMs = nowMs,
                            expiresAtMs = nowMs + ActionGate.DEFAULT_VOICE_TIMEOUT_MS,
                            conversationId = conversationId,
                            speakAfter = true,
                        ),
                    )
                }
                ReetForegroundTurnBus.touchWakeGrace(SystemClock.elapsedRealtime())
                return prompt to prompt
            }
            (tool == "open_whatsapp" || tool == "compose_sms") && call.args["message"]?.isNotBlank() == true -> {
                val prompt = "Message ready kar diya — send kar doon boss?"
                _state.update {
                    it.copy(
                        pendingConfirmation = PendingConfirmation(
                            call = PhoneActionCall("press_send"),
                            promptHinglish = prompt,
                            detail = "Tap Send via Accessibility",
                            createdAtMs = nowMs,
                            expiresAtMs = nowMs + ActionGate.DEFAULT_VOICE_TIMEOUT_MS,
                            conversationId = conversationId,
                            speakAfter = true,
                        ),
                    )
                }
                ReetForegroundTurnBus.touchWakeGrace(SystemClock.elapsedRealtime())
                val cleanBase = result.message
                    .removeSuffix(" — send aap tap kar do.")
                    .trimEnd('.', ' ')
                val display = "$cleanBase — send kar doon boss?"
                return display to display
            }
            tool in setOf("open_app", "open_url", "play_youtube", "open_settings") -> {
                ReetForegroundTurnBus.touchWakeGrace(SystemClock.elapsedRealtime())
                val base = result.message.trimEnd('.', ' ')
                val spoken = if (base.contains("aage kya", ignoreCase = true) || base.endsWith("?")) {
                    base
                } else {
                    "$base — aage kya karu boss?"
                }
                return result.message to spoken
            }
            else -> return result.message to result.message
        }
    }

    private fun flashOutcome(success: Boolean) {
        outcomeResetJob?.cancel()
        _state.update { it.copy(recentOutcomeSuccess = success) }
        outcomeResetJob = viewModelScope.launch {
            delay(1_500L)
            _state.update { current ->
                if (current.recentOutcomeSuccess == success) current.copy(recentOutcomeSuccess = null) else current
            }
        }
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
        publishCaptionReply(content, streaming = false)
        if (shouldSpeakOutput(currentSettings, speakOverride)) {
            speakText(AgentLoopRunner.conciseSpokenText(speakTextIfEnabled), currentSettings)
        }
        refreshUsageSummary()
    }

    private fun publishCaptionStatus(status: String) {
        if (orbCaptionPublishingEnabled) OrbCaptionBus.publishStatus(status)
    }

    private fun publishCaptionReply(reply: String, streaming: Boolean) {
        if (orbCaptionPublishingEnabled) OrbCaptionBus.publishReply(reply, streaming = streaming)
    }

    private fun beginCaptionTurn(utterance: String) {
        if (orbCaptionPublishingEnabled) OrbCaptionBus.beginTurn(utterance)
    }

    private fun shouldSpeakOutput(currentSettings: AppSettings, speakOverride: Boolean): Boolean =
        ttsPlaybackAllowed && (
            currentSettings.autoPlayResponses ||
                (speakOverride && currentSettings.speakInlineVoiceReplies && !_state.value.voiceMuted)
            )

    private fun enrichCallForGate(call: PhoneActionCall): PhoneActionCall {
        val tool = call.tool.trim().lowercase(java.util.Locale.ROOT)
        if (tool != "tap_node") return call
        val existingLabel = listOfNotNull(
            call.args["label"],
            call.args["text"],
            call.args["target"],
        ).firstOrNull { it.isNotBlank() }
        if (existingLabel != null) return call
        val index = call.args["index"]?.toIntOrNull() ?: return call
        val nodeLabel = ReetAccessibilityService.labelForNodeIndex(index)?.trim().orEmpty()
        if (nodeLabel.isBlank()) return call
        val patched = call.args.toMutableMap().apply { put("label", nodeLabel) }
        return call.copy(args = patched)
    }

    private fun launchRequest(block: suspend () -> Unit) {
        val launched = requestGuard.tryLaunch(
            scope = viewModelScope,
            isStreamingNow = { _state.value.isStreaming },
            onFinallyReset = {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        streamingMessageId = null,
                        requestInFlight = false,
                        analyzingScreen = false,
                    )
                }
                scheduleQueuedVoiceDrain()
                scheduleChatQueueDrain()
            },
            onError = { t ->
                val message = t.message?.takeIf { m -> m.isNotBlank() } ?: "Request failed"
                GuardianLog.error(
                    component = GuardianComponent.APP,
                    message = "Request failed: $message",
                    throwable = t,
                    detail = "Unhandled error during chat/agent request.",
                    agent = _state.value.activeAgent.displayName,
                )
                _state.update { it.copy(banner = message) }
                publishCaptionStatus(message)
            },
            block = {
                _state.update { it.copy(requestInFlight = true) }
                block()
            },
        )
        if (launched != null) {
            streamingJob = launched
        }
    }

    private suspend fun generateReply(
        conversationId: Long,
        history: List<Message>,
        currentSettings: AppSettings,
        speakOverride: Boolean = false,
        commandToken: Long = AgentActionCoordinator.currentToken(),
    ) {
        _state.update { it.copy(isStreaming = true, currentActionSteps = emptyList()) }
        var placeholderId = -1L
        try {
            val placeholder = Message(conversationId = conversationId, role = Role.ASSISTANT, content = "")
            placeholderId = withContext(Dispatchers.IO) { app.chatRepository.addMessage(placeholder) }
            _state.update { current ->
                current.copy(
                    messages = current.messages + placeholder.copy(id = placeholderId),
                    isStreaming = true,
                    streamingMessageId = placeholderId,
                    currentActionSteps = emptyList(),
                )
            }

            val (baseTurns, assistant, project, projectFiles, memories, perms, liveDeviceSummary) = coroutineScope {
                val turnsDef = async(Dispatchers.IO) { buildTurns(history) }
                val liveSummaryDef = async(Dispatchers.IO) { TelemetryAiContextBuilder.collectLiveSummary(app) }
                val assistantDef = async(Dispatchers.IO) {
                    _state.value.activeAssistantId?.let { id -> app.assistantRepository.get(id) }
                }
                val projectDef = async(Dispatchers.IO) {
                    _state.value.activeProjectId?.let { id -> app.projectRepository.get(id) }
                }
                val memoriesDef = async(Dispatchers.IO) { app.memoryRepository.list() }
                val permsDef = async(Dispatchers.IO) { PermissionHub.snapshot(app) }
                val proj = projectDef.await()
                val files = proj?.let { withContext(Dispatchers.IO) { app.projectRepository.files(it.id) } }.orEmpty()
                ContextBundle(
                    turns = turnsDef.await(),
                    assistant = assistantDef.await(),
                    project = proj,
                    projectFiles = files,
                    memories = memoriesDef.await(),
                    perms = permsDef.await(),
                    liveDeviceSummary = liveSummaryDef.await(),
                )
            }
            val grantedSet = toToolPermissions(perms)
            val visionStatus = ScreenVisionBus.state.value.status
            val permsSummary =
                "Accessibility=${if (perms.accessibilityOn) "ON" else "OFF"}, " +
                    "ScreenVision=${if (visionStatus == ScreenVisionStatus.CAPTURING) "ON" else visionStatus.name}, " +
                    "DeviceAdmin=${if (perms.deviceAdminOn) "ON" else "OFF"}, " +
                    "WriteSettings=${if (perms.writeSettingsGranted) "ON" else "OFF"}, " +
                    "DndAccess=${if (perms.dndAccessGranted) "ON" else "OFF"}, " +
                    "Camera=${if (perms.cameraGranted) "ON" else "OFF"}, " +
                    "Contacts=${if (perms.contactsGranted) "ON" else "OFF"}, " +
                    "ContactsWrite=${if (perms.contactsWriteGranted) "ON" else "OFF"}, " +
                    "Calendar=${if (perms.calendarGranted) "ON" else "OFF"}, " +
                    "CalendarWrite=${if (perms.calendarWriteGranted) "ON" else "OFF"}, " +
                    "NotificationListener=${if (perms.notificationListenerGranted) "ON" else "OFF"}, " +
                    "CallPhone=${if (perms.callPhoneGranted) "ON" else "OFF"}, " +
                    "Notifications=${if (perms.notificationsGranted) "ON" else "OFF"}"
            val lastUserPrompt = history.lastOrNull { it.role == Role.USER }?.content.orEmpty()
            val planModeActive = _state.value.planModeEnabled
            val effectiveSettings = if (planModeActive) {
                currentSettings.copy(
                    allowAiPhoneActions = false,
                    customInstructions = buildString {
                        if (currentSettings.customInstructions.isNotBlank()) {
                            append(currentSettings.customInstructions.trim())
                            append("\n\n")
                        }
                        append("PLAN MODE ACTIVE: Outline a clear numbered plan, risks, and files/commands first. Do NOT execute destructive or device actions; wait for explicit user approval.")
                    },
                )
            } else {
                currentSettings
            }
            var lastUsageIn = 0L
            var lastUsageOut = 0L
            var lastUsageReasoning = 0L
            var lastReasoningTrace = ""
            AgentActivityLog.record(
                phase = AgentPhase.UNDERSTANDING,
                title = "Understanding request",
                detail = lastUserPrompt.ifBlank { "(multimodal attachment)" },
            )

            val runOutcome = AgentLoopRunner.run(
                initialTurns = baseTurns,
                settings = effectiveSettings,
                conversationId = conversationId,
                lastUserPrompt = lastUserPrompt,
                speakOverride = speakOverride,
                voiceMuted = _state.value.voiceMuted,
                streamRound = { turns, screenSnapshot, onDelta ->
                    val res = app.chatEngine.reply(
                        turns = turns,
                        assistant = assistant,
                        settings = effectiveSettings,
                        project = project,
                        projectFiles = projectFiles,
                        memories = memories,
                        phonePermissionsSummary = permsSummary,
                        screenContext = screenSnapshot,
                        liveDeviceSummary = liveDeviceSummary,
                        grantedPermissions = grantedSet,
                        isVoiceTurn = speakOverride,
                        onDelta = onDelta,
                    )
                    lastUsageIn += res.usage.input
                    lastUsageOut += res.usage.output
                    lastUsageReasoning += res.usage.reasoning
                    if (res.reasoning.isNotBlank()) lastReasoningTrace = res.reasoning
                    if (res.modelLabel.isNotBlank()) {
                        app.guardian.updateRuntime(provider = res.modelLabel)
                    }
                    AgentLoopRunner.StreamRoundResult(
                        ok = res.ok,
                        text = res.text,
                        modelLabel = res.modelLabel,
                        error = res.error,
                        sources = res.sources,
                        searchNote = res.searchNote,
                        toolCalls = res.toolCalls,
                    )
                },
                streamRoundMultimodal = { turns, screenSnapshot, screenFrameDataUri, onDelta ->
                    val res = app.chatEngine.reply(
                        turns = turns,
                        assistant = assistant,
                        settings = effectiveSettings,
                        project = project,
                        projectFiles = projectFiles,
                        memories = memories,
                        phonePermissionsSummary = permsSummary,
                        screenContext = screenSnapshot,
                        screenFrameDataUri = screenFrameDataUri,
                        liveDeviceSummary = liveDeviceSummary,
                        grantedPermissions = grantedSet,
                        isVoiceTurn = speakOverride,
                        onDelta = onDelta,
                    )
                    lastUsageIn += res.usage.input
                    lastUsageOut += res.usage.output
                    lastUsageReasoning += res.usage.reasoning
                    if (res.reasoning.isNotBlank()) lastReasoningTrace = res.reasoning
                    if (res.modelLabel.isNotBlank()) {
                        app.guardian.updateRuntime(provider = res.modelLabel)
                    }
                    AgentLoopRunner.StreamRoundResult(
                        ok = res.ok,
                        text = res.text,
                        modelLabel = res.modelLabel,
                        error = res.error,
                        sources = res.sources,
                        searchNote = res.searchNote,
                        toolCalls = res.toolCalls,
                    )
                },
                enrichCall = ::enrichCallForGate,
                preflightTool = { call -> PhoneControlManager.preflightTarget(app, call, currentSettings) },
                executeTool = { call, isFollowUpStep ->
                    val activeProfile = AgentConfigPolicy.profileFor(currentSettings)
                    val allowed = !currentSettings.agentProfilesConfigured ||
                        AgentConfigPolicy.filterAllowedTools(activeProfile, grantedSet)
                            .any { it.name == call.tool.lowercase(java.util.Locale.ROOT) }
                    if (!allowed) {
                        com.reet.reetu2.phone.PhoneExecutionResult(
                            tool = call.tool,
                            ok = false,
                            message = "${call.tool} is disabled for ${activeProfile.agentId.displayName} in ${activeProfile.mode.label} mode.",
                        )
                    } else {
                        AgentActionCoordinator.runExclusiveUi(commandToken) {
                            PhoneControlManager.execute(app, call, currentSettings, isFollowUpStep)
                        }
                    }
                },
                readScreen = { withContext(Dispatchers.IO) { ReetAccessibilityService.readCurrentScreen() } },
                observeScreen = { withContext(Dispatchers.IO) { ReetAccessibilityService.observeScreen() } },
                awaitUiTransition = { seq, timeoutMs ->
                    ReetAccessibilityService.awaitUiTransition(seq, timeoutMs)
                },
                awaitSettled = {
                    ReetAccessibilityService.awaitSettled(PhoneControlManager.lastActionStartUptimeMs)
                },
                captureAccessibilityFrame = {
                    val shot = ReetAccessibilityService.captureSafeScreenshot(quality = 0.60, maxSide = 768)
                    if (shot is com.reet.reetu2.agent.MuseScreenshotResult.Jpeg) shot.dataUri else ""
                },
                getScreenFrame = {
                    if (!currentSettings.screenVisionContextEnabled) {
                        ""
                    } else {
                        // Never hand a cached frame to the model if the live screen has since
                        // become sensitive (lock screen, password/OTP/PIN/UPI/banking app).
                        val keyguard = app.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                        val deviceLocked = runCatching { keyguard?.isDeviceLocked == true }.getOrDefault(false)
                        val a11yContext = if (ReetAccessibilityService.isEnabled()) {
                            runCatching { ReetAccessibilityService.inspectSensitivityContext() }.getOrNull()
                        } else {
                            null
                        }
                        val assessment = SensitiveScreenDetector.assess(
                            packageName = a11yContext?.packageName.orEmpty(),
                            activityClass = a11yContext?.activityClass.orEmpty(),
                            hasPasswordField = a11yContext?.hasPasswordField == true,
                            visibleLabels = a11yContext?.visibleLabels.orEmpty(),
                            secureWindowDetected = a11yContext?.hasSecureWindow == true,
                            deviceLocked = deviceLocked,
                        )
                        if (assessment.isSensitive) {
                            ScreenVisionBus.setProtectedScreen(assessment.reason)
                            ""
                        } else {
                            ScreenVisionBus.latestFreshFrame()?.dataUri.orEmpty()
                        }
                    }
                },
                isAccessibilityEnabled = { ReetAccessibilityService.isEnabled() },
                saveMemories = { facts ->
                    withContext(Dispatchers.IO) {
                        facts.forEach { fact ->
                            if (!MemoryEngine.isSensitiveSecret(fact)) {
                                app.memoryRepository.saveFact(fact = fact, source = "ai")
                            }
                        }
                    }
                },
                onVisiblePreview = { cleanPreview ->
                    _state.update { current ->
                        current.copy(
                            messages = current.messages.map {
                                if (it.id == placeholderId) it.copy(content = cleanPreview) else it
                            },
                        )
                    }
                    publishCaptionReply(cleanPreview, streaming = true)
                },
                onActionStepProgress = { steps ->
                    _state.update { it.copy(currentActionSteps = steps) }
                    steps.lastOrNull()?.let { step ->
                        publishCaptionStatus(step.message.ifBlank { step.title })
                    }
                },
                onPendingConfirmation = { pending ->
                    _state.update { it.copy(pendingConfirmation = pending) }
                },
                onSpeakEarlyChunk = { speechChunk ->
                    withContext(Dispatchers.Main) {
                        speakText(speechChunk, currentSettings)
                    }
                },
                onSpeakFollowUpChunk = { followUpChunk ->
                    withContext(Dispatchers.Main) {
                        enqueueFollowUpSpeech(followUpChunk, currentSettings)
                    }
                },
                onPhaseChanged = { phase ->
                    val inspecting = phase == AgentPhase.OBSERVING
                    _state.update { current ->
                        if (current.analyzingScreen == inspecting) current else current.copy(analyzingScreen = inspecting)
                    }
                    when (phase) {
                        AgentPhase.OBSERVING -> publishCaptionStatus("Screen analyze kar rahi hoon…")
                        AgentPhase.PLANNING -> publishCaptionStatus("Steps plan kar rahi hoon…")
                        AgentPhase.SAFETY_CHECK -> publishCaptionStatus("Safety check…")
                        AgentPhase.VERIFYING -> publishCaptionStatus("Action verify kar rahi hoon…")
                        else -> Unit
                    }
                },
                elapsedRealtimeMs = { SystemClock.elapsedRealtime() },
            )

            if (runOutcome.savedMemoryFacts.isNotEmpty() && currentSettings.cloudSyncEnabled) {
                syncMemoriesInBackground(currentSettings)
            }

            withContext(Dispatchers.IO) {
                app.chatRepository.updateMessageResult(
                    id = placeholderId,
                    content = runOutcome.assembledBody,
                    modelLabel = runOutcome.modelLabel,
                    isError = !runOutcome.ok,
                    actionSteps = runOutcome.actionSteps,
                    reasoningText = lastReasoningTrace,
                    tokensIn = lastUsageIn,
                    tokensOut = lastUsageOut,
                    tokensReasoning = lastUsageReasoning,
                )
            }
            _state.update { current ->
                current.copy(
                    messages = current.messages.map {
                        if (it.id == placeholderId) {
                            it.copy(
                                content = runOutcome.assembledBody,
                                modelLabel = runOutcome.modelLabel,
                                isError = !runOutcome.ok,
                                actionSteps = runOutcome.actionSteps,
                                reasoningText = lastReasoningTrace,
                                tokensIn = lastUsageIn,
                                tokensOut = lastUsageOut,
                                tokensReasoning = lastUsageReasoning,
                            )
                        } else {
                            it
                        }
                    },
                    isStreaming = false,
                    streamingMessageId = null,
                    currentActionSteps = runOutcome.actionSteps,
                    messageActionSteps = if (runOutcome.actionSteps.isEmpty()) {
                        current.messageActionSteps
                    } else {
                        current.messageActionSteps + (placeholderId to runOutcome.actionSteps)
                    },
                    lastProviderLabel = runOutcome.modelLabel,
                    banner = runOutcome.searchNote.ifBlank { null } ?: current.banner,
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

            publishCaptionReply(
                runOutcome.assembledBody.ifBlank { runOutcome.spokenSummary },
                streaming = false,
            )
            if (runOutcome.pendingConfirmation == null) {
                flashOutcome(runOutcome.ok)
            }

            if (runOutcome.ok && currentSettings.notificationsEnabled) {
                Notifier.replyReady(
                    app,
                    _state.value.activeTitle.ifBlank { "Reetu2.0" },
                    runOutcome.spokenSummary,
                    _state.value.activeConversationId ?: conversationId,
                )
            }

            var spokenOut = runOutcome.spokenSummary
            if (speakOverride && runOutcome.ok && runOutcome.pendingConfirmation == null) {
                val lastExecStep = runOutcome.actionSteps.lastOrNull { it.ok && it.tool != "done" }
                if (lastExecStep != null) {
                    val tool = lastExecStep.tool.lowercase(java.util.Locale.ROOT)
                    val nowMs = System.currentTimeMillis()
                    when {
                        tool == "type_text" &&
                            !lastExecStep.argsSummary.contains("submit=true", ignoreCase = true) &&
                            ReetAccessibilityService.isEnabled() -> {
                            val prompt = "Message type kar diya — send kar doon boss?"
                            _state.update {
                                it.copy(
                                    pendingConfirmation = PendingConfirmation(
                                        call = PhoneActionCall("press_send"),
                                        promptHinglish = prompt,
                                        detail = "Tap Send via Accessibility",
                                        createdAtMs = nowMs,
                                        expiresAtMs = nowMs + ActionGate.DEFAULT_VOICE_TIMEOUT_MS,
                                        conversationId = conversationId,
                                        speakAfter = true,
                                    ),
                                )
                            }
                            ReetForegroundTurnBus.touchWakeGrace(SystemClock.elapsedRealtime())
                            spokenOut = prompt
                        }
                        tool in setOf("open_app", "open_url", "play_youtube", "open_settings") -> {
                            ReetForegroundTurnBus.touchWakeGrace(SystemClock.elapsedRealtime())
                            if (!spokenOut.trimEnd().endsWith("?") &&
                                !spokenOut.contains("aage kya", ignoreCase = true)
                            ) {
                                spokenOut = "${spokenOut.trimEnd('.', ' ')} — aage kya karu boss?"
                            }
                        }
                    }
                }
            }

            if (runOutcome.shouldSpeakFinal) {
                speakText(spokenOut, currentSettings)
            }
            refreshUsageSummary()
        } catch (c: CancellationException) {
            throw c
        } finally {
            _state.update {
                it.copy(
                    isStreaming = false,
                    streamingMessageId = null,
                    analyzingScreen = false,
                )
            }
        }
    }

    private fun phoneModelLabel(currentSettings: AppSettings): String {
        val activeAgent = AgentConfigPolicy.activeAgent(currentSettings)
        val profile = AgentConfigPolicy.profileFor(currentSettings, activeAgent)
        return when {
            activeAgent == AgentId.JARVIS || currentSettings.jarvisModeEnabled ->
                "JARVIS · ${profile.mode.label}"
            currentSettings.agentProfilesConfigured ->
                "REET · ${profile.mode.label}"
            currentSettings.reetuStyle == ReetuStyle.JARVIS -> "Jarvis · Phone Control"
            else -> "Reetu · Phone Control"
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
        if (perms.contactsWriteGranted) add(ToolPermission.CONTACTS_WRITE)
        if (perms.calendarGranted) add(ToolPermission.CALENDAR)
        if (perms.calendarWriteGranted) add(ToolPermission.CALENDAR_WRITE)
        if (perms.notificationListenerGranted) add(ToolPermission.NOTIFICATION_LISTENER)
        if (perms.callPhoneGranted) add(ToolPermission.CALL_PHONE)
        if (perms.notificationsGranted) add(ToolPermission.NOTIFICATIONS)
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
        com.reet.reetu2.agent.AutomationControlBus.emergencyStop("Stopped by user")
        stopGeminiLive()
        clearVoiceQueue()
        stopSpeaking()
        outcomeResetJob?.cancel()
        AgentActionCoordinator.nextCommandToken()
        val streamingId = _state.value.streamingMessageId
        val preservedSteps = _state.value.currentActionSteps
        val preservedLabel = _state.value.lastProviderLabel
        requestGuard.cancelActive()
        streamingJob?.cancel()
        streamingJob = null
        VoiceSessionBus.publish(VoiceSessionState.STOPPED, sessionActive = false)
        AgentActivityLog.record(
            phase = AgentPhase.STOPPED,
            title = "Stopped by user",
            detail = "Active turn and device actions cancelled.",
        )
        if (streamingId != null) {
            val current = _state.value.messages.firstOrNull { it.id == streamingId }
            val fallbackText = if (preservedSteps.isNotEmpty()) {
                preservedSteps.last().message.ifBlank { "(stopped)" }
            } else {
                "(stopped)"
            }
            val text = current?.content?.ifBlank { fallbackText } ?: fallbackText
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    app.chatRepository.updateMessageResult(
                        id = streamingId,
                        content = text,
                        modelLabel = preservedLabel,
                        isError = false,
                        actionSteps = preservedSteps,
                    )
                }
            }
            _state.update { state ->
                state.copy(
                    isStreaming = false,
                    requestInFlight = false,
                    analyzingScreen = false,
                    recentOutcomeSuccess = null,
                    streamingMessageId = null,
                    currentActionSteps = preservedSteps,
                    messageActionSteps = if (preservedSteps.isEmpty()) {
                        state.messageActionSteps
                    } else {
                        state.messageActionSteps + (streamingId to preservedSteps)
                    },
                    messages = state.messages.map {
                        if (it.id == streamingId) {
                            it.copy(content = text, modelLabel = preservedLabel, actionSteps = preservedSteps)
                        } else {
                            it
                        }
                    },
                )
            }
        } else {
            _state.update {
                it.copy(
                    isStreaming = false,
                    requestInFlight = false,
                    analyzingScreen = false,
                    recentOutcomeSuccess = null,
                )
            }
        }
    }

    fun regenerate(messageId: Long) {
        val snapshot = _state.value
        if (snapshot.isStreaming || requestGuard.requestInFlight) return
        val conversationId = snapshot.activeConversationId ?: return
        val index = snapshot.messages.indexOfFirst { it.id == messageId }
        if (index < 0) return
        val target = snapshot.messages[index]
        launchRequest {
            _state.update { it.copy(pendingConfirmation = null) }
            if (target.role == Role.USER) {
                val remaining = snapshot.messages.take(index + 1)
                withContext(Dispatchers.IO) { app.chatRepository.truncateFrom(conversationId, messageId + 1) }
                _state.update { it.copy(messages = remaining, isStreaming = false, streamingMessageId = null) }
                val current = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
                generateReply(conversationId, remaining, current)
            } else {
                val remaining = snapshot.messages.take(index)
                withContext(Dispatchers.IO) { app.chatRepository.truncateFrom(conversationId, messageId) }
                _state.update { it.copy(messages = remaining, isStreaming = false, streamingMessageId = null) }
                if (remaining.isEmpty()) return@launchRequest
                val current = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
                generateReply(conversationId, remaining, current)
            }
        }
    }

    fun editUserMessage(message: Message, newText: String) {
        val snapshot = _state.value
        if (snapshot.isStreaming || requestGuard.requestInFlight) return
        val conversationId = snapshot.activeConversationId ?: return
        val index = snapshot.messages.indexOfFirst { it.id == message.id }
        if (index < 0) return
        val clean = newText.trim()
        if (clean.isEmpty()) return
        launchRequest {
            _state.update { it.copy(pendingConfirmation = null) }
            withContext(Dispatchers.IO) {
                app.chatRepository.updateMessageContent(message.id, clean)
                app.chatRepository.truncateFrom(conversationId, message.id + 1)
            }
            val updated = snapshot.messages.take(index) + message.copy(content = clean)
            _state.update { it.copy(messages = updated) }
            val current = AgentConfigPolicy.effectiveSettings(app.settingsRepository.current())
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
        if (!ttsPlaybackAllowed || message.content.isBlank()) return
        if (geminiLiveSession?.isActive() == true) {
            liveSession().sendText("Read this out clearly: ${AgentLoopRunner.conciseSpokenText(message.content)}")
            return
        }
        _state.update {
            it.copy(
                banner = "Tap the orb for live voice via Gemini Live AI Agents.",
                speechPending = false,
            )
        }
    }

    /**
     * Speaks arbitrary text through the active Gemini Live session (natural female/male AI voice).
     * Returns true only when the request was actually sent to the live session; never falls back
     * to Android's default TextToSpeech engine.
     */
    fun speakTextInLive(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty() || !ttsPlaybackAllowed) return false
        if (geminiLiveSession?.isActive() == true) {
            liveSession().sendText("Read this out clearly: ${AgentLoopRunner.conciseSpokenText(clean)}")
            return true
        }
        _state.update {
            it.copy(
                banner = "Tap the orb to start Gemini Live voice; natural AI voice is used (Android default TTS is disabled).",
                speechPending = false,
            )
        }
        return false
    }

    private data class ContextBundle(
        val turns: List<ChatTurn>,
        val assistant: com.reet.reetu2.core.Assistant?,
        val project: Project?,
        val projectFiles: List<com.reet.reetu2.core.ProjectFile>,
        val memories: List<com.reet.reetu2.core.MemoryItem>,
        val perms: PermissionSnapshot,
        val liveDeviceSummary: String,
    )

    private suspend fun enqueueFollowUpSpeech(text: String, current: AppSettings) {
        // Gemini Live handles spoken output; no Android default TTS fallback is allowed.
    }

    private suspend fun speakText(text: String, current: AppSettings) {
        // Gemini Live handles spoken output; no Android default TTS fallback is allowed.
    }

    fun stopSpeaking() {
        speechJob?.cancel()
        speechJob = null
        _state.update { current ->
            if (current.speechPending || current.speaking) current.copy(speechPending = false, speaking = false) else current
        }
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
        ReetForegroundTurnBus.unregisterStop(this)
        if (reportsForegroundTurnBus) ReetForegroundTurnBus.clear()
        reportsForegroundTurnBus = false
        speechJob?.cancel()
        geminiLiveSession?.shutdown()
        requestGuard.cancelActive()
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
                            append("configure it in Settings → Voice & Gemini Live → Voice, Gemini Live & Speech or describe what matters from it.]")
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
}

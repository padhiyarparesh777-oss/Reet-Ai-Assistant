package com.reet.reetu2.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.NoiseSuppressor
import androidx.core.content.ContextCompat
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.ToolSpec
import com.reet.reetu2.audio.CoreAudioAnalysis
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.ui.hud.OrbCaptionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

enum class GeminiLivePhase {
    DISCONNECTED,
    CONNECTING,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR,
}

data class GeminiLiveState(
    val phase: GeminiLivePhase = GeminiLivePhase.DISCONNECTED,
    val modelId: String = GeminiVoiceCatalog.DEFAULT_LIVE_MODEL_ID,
    val voiceName: String = GeminiVoiceCatalog.DEFAULT_REET_VOICE,
    val agentId: AgentId = AgentId.REET,
    val micRms: Float = 0f,
    val userTranscript: String = "",
    val assistantTranscript: String = "",
    val statusDetail: String = "",
)

/**
 * Bidirectional real-time voice client for Gemini Live API (`BidiGenerateContent` WebSocket).
 *
 * Supports `gemini-4-live`, `gemini-3.8-live`, `gemini-3.8-live-extended-thinking`
 * (automatically configuring `thinkingConfig.thinkingLevel="LOW"` so 1007 errors cannot occur),
 * and `gemini-3.1-flash-live-preview`, with strict female (REET AI) / male (JARVIS AI) voices,
 * hardware echo cancellation when available, barge-in interruption clearing, live transcriptions,
 * and asynchronous NON_BLOCKING device tool calls.
 */
class GeminiLiveSession(
    private val context: Context,
    private val onExecuteTool: (suspend (PhoneActionCall) -> String)? = null,
    private val onTurnCompleted: ((agentId: AgentId, userText: String, assistantText: String, modelId: String) -> Unit)? = null,
    private val onError: ((String) -> Unit)? = null,
) {

    enum class TurnDecision { COMPLETE, RETRY_EMPTY, FAIL_EMPTY }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(GeminiLiveState())
    val state: StateFlow<GeminiLiveState> = _state.asStateFlow()

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // WebSocket stays open indefinitely
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var echoCanceler: AcousticEchoCanceler? = null

    @Volatile
    private var noiseSuppressor: NoiseSuppressor? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    private var loudnessEnhancer: LoudnessEnhancer? = null

    private val audioLock = Any()
    private val audioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "gemini-live-audio").apply { isDaemon = true }
    }
    private val audioQueue = ConcurrentLinkedQueue<PlaybackChunk>()
    private val audioDrainScheduled = AtomicBoolean(false)

    @Volatile
    private var playbackEpoch = 0L

    @Volatile
    private var pendingTurnEnd = false

    @Volatile
    private var pendingTurnEndSeq = 0L

    @Volatile
    private var responseWatchdogJob: Job? = null

    @Volatile
    private var setupWatchdogJob: Job? = null

    private val watchdogGeneration = AtomicLong(0L)

    /** Text turns sent while the WebSocket is still completing setup. Guarded by [sessionLock]. */
    private val pendingClientTurns = ArrayDeque<String>()

    @Volatile
    private var turnAwaitingResponse = false

    @Volatile
    private var turnReceivedAudio = false

    @Volatile
    private var turnReceivedAssistantText = false

    @Volatile
    private var turnHadToolCall = false

    @Volatile
    private var emptyTurnRetryUsed = false

    @Volatile
    private var lastRequestedPrompt = ""

    /** Preserved user utterance across an empty-turn retry so history/captions keep the original text. */
    @Volatile
    private var pendingTurnUserText = ""

    private data class PlaybackChunk(
        val seq: Long,
        val epoch: Long,
        val samples: ShortArray,
    )

    private val activeSessionSeq = AtomicLong(0L)

    /** Serializes session start/stop/transport termination so stale callbacks cannot touch new sessions. */
    private val sessionLock = Any()

    @Volatile
    private var micJob: Job? = null

    private val cancelledToolIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var activeAgent: AgentId = AgentId.REET

    @Volatile
    private var activeModelId: String = GeminiVoiceCatalog.DEFAULT_LIVE_MODEL_ID

    @Volatile
    private var lastApiKey: String = ""

    @Volatile
    private var pendingInitialPrompt: String? = null

    private val setupCompletedForSeq = AtomicBoolean(false)

    @Volatile
    private var triedModelsForSession: Set<String> = emptySet()

    @Volatile
    private var lastSettingsForRetry: AppSettings? = null

    @Volatile
    private var lastToolsForRetry: List<ToolSpec> = emptyList()

    @Volatile
    private var lastSummaryForRetry: String = ""

    @Volatile
    private var lastWsUrlOverride: String? = null

    private val userTranscriptBuf = StringBuilder()
    private val assistantTranscriptBuf = StringBuilder()

    private fun isCurrentSeq(seq: Long): Boolean = activeSessionSeq.get() == seq

    fun isActive(): Boolean {
        val p = _state.value.phase
        return p == GeminiLivePhase.CONNECTING ||
            p == GeminiLivePhase.LISTENING ||
            p == GeminiLivePhase.THINKING ||
            p == GeminiLivePhase.SPEAKING
    }

    fun start(
        apiKey: String,
        agentId: AgentId,
        settings: AppSettings,
        tools: List<ToolSpec> = emptyList(),
        liveDeviceSummary: String = "",
        wsUrlOverride: String? = null,
        initialPrompt: String? = null,
        isFallbackRetry: Boolean = false,
    ) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            val msg = "Gemini API key needed for Live voice. Set it in Settings -> AI Models & Memory -> AI providers & models."
            GuardianLog.error(
                component = GuardianComponent.VOICE_ENGINE,
                message = "Gemini Live key missing",
                detail = "Agent=${agentId.displayName}; model=${settings.geminiLiveModel}",
                agent = agentId.displayName,
                voiceEngine = "Gemini Live",
                model = settings.geminiLiveModel,
            )
            _state.update { it.copy(phase = GeminiLivePhase.ERROR, statusDetail = msg) }
            onError?.invoke(msg)
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            val msg = "Microphone permission chahiye Gemini Live ke liye."
            GuardianLog.error(
                component = GuardianComponent.MIC,
                message = "Microphone permission missing for Gemini Live",
                detail = "RECORD_AUDIO is not granted for com.reet.reetu2.",
                agent = agentId.displayName,
                voiceEngine = "Gemini Live",
            )
            _state.update { it.copy(phase = GeminiLivePhase.ERROR, statusDetail = msg) }
            onError?.invoke(msg)
            return
        }

        val modelSpec = GeminiVoiceCatalog.liveModelSpec(settings.geminiLiveModel)
        val enforcedVoice = GeminiVoiceCatalog.enforceVoiceForAgent(agentId, settings.geminiVoiceName)
        val instruction = GeminiVoiceCatalog.buildLiveSystemInstruction(agentId, settings, liveDeviceSummary)
        val wsUrl = wsUrlOverride ?: buildWebSocketUrl(cleanKey)
        val setupPayload = buildSetupJson(
            modelId = modelSpec.id,
            voiceName = enforcedVoice.name,
            systemInstruction = instruction,
            tools = tools,
        )
        val request = Request.Builder().url(wsUrl).build()

        synchronized(sessionLock) {
            // Invalidate any previous session before tearing down its transport.
            val seq = activeSessionSeq.incrementAndGet()
            closeActiveLocked()
            lastApiKey = cleanKey
            lastSettingsForRetry = settings
            lastToolsForRetry = tools
            lastSummaryForRetry = liveDeviceSummary
            lastWsUrlOverride = wsUrlOverride
            pendingInitialPrompt = initialPrompt?.trim()?.takeIf { it.isNotEmpty() }
            triedModelsForSession = if (isFallbackRetry) {
                triedModelsForSession + modelSpec.id
            } else {
                setOf(modelSpec.id)
            }
            setupCompletedForSeq.set(false)
            activeAgent = agentId
            activeModelId = modelSpec.id
            userTranscriptBuf.setLength(0)
            assistantTranscriptBuf.setLength(0)
            _state.value = GeminiLiveState(
                phase = GeminiLivePhase.CONNECTING,
                modelId = modelSpec.id,
                voiceName = enforcedVoice.name,
                agentId = agentId,
                statusDetail = "Connecting ${modelSpec.displayName} (${enforcedVoice.name})...",
            )
            OrbCaptionBus.publishStatus("Connecting Gemini Live (${enforcedVoice.name})...")

            val ws = okHttp.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        if (!isCurrentSeq(seq)) {
                            runCatching { webSocket.close(1000, "Stale session") }
                            return
                        }
                        webSocket.send(setupPayload)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (!isCurrentSeq(seq)) return
                        handleServerJson(webSocket, seq, text)
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                        if (!isCurrentSeq(seq)) return
                        handleServerJson(webSocket, seq, bytes.utf8())
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        if (!isCurrentSeq(seq)) return
                        runCatching { webSocket.close(1000, null) }
                        val error = when {
                            code != 1000 ->
                                "Gemini Live closed ($code)${if (reason.isNotBlank()) ": $reason" else ""}"
                            !setupCompletedForSeq.get() ->
                                "Gemini Live closed before setup completed ($code)"
                            else -> null
                        }
                        terminateTransport(seq, error)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (!isCurrentSeq(seq)) return
                        val err = when {
                            code != 1000 -> "Gemini Live closed ($code)${if (reason.isNotBlank()) ": $reason" else ""}"
                            !setupCompletedForSeq.get() -> "Gemini Live closed before setup completed ($code)"
                            else -> null
                        }
                        terminateTransport(seq, err)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (!isCurrentSeq(seq)) return
                        val msg = t.message?.takeIf { it.isNotBlank() } ?: "Gemini Live connection failed."
                        terminateTransport(seq, msg)
                    }
                },
            )
            webSocket = ws
            armSetupWatchdog(seq)
        }
    }

    /**
     * Requests an ordered text turn. Gemini Live requires waiting for `setupComplete`
     * before sending any client message, so early calls are queued and flushed on setup.
     */
    fun sendText(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val seq = activeSessionSeq.get()
        var queued = false
        var wsToUse: WebSocket? = null
        synchronized(sessionLock) {
            if (webSocket == null || !isCurrentSeq(seq)) return
            if (!setupCompletedForSeq.get()) {
                while (pendingClientTurns.size >= 4) pendingClientTurns.removeFirst()
                pendingClientTurns.addLast(clean)
                queued = true
            } else {
                wsToUse = webSocket
            }
        }
        if (queued) {
            _state.update { it.copy(phase = GeminiLivePhase.THINKING, statusDetail = "Queued for Live…") }
            OrbCaptionBus.publishStatus("Live ready hone ka wait…")
            return
        }
        val ws = wsToUse ?: return
        dispatchTextTurn(ws, seq, clean)
    }

    fun stop() {
        synchronized(sessionLock) {
            activeSessionSeq.incrementAndGet()
            closeActiveLocked()
            OrbAudioBus.clearListening()
            OrbAudioBus.clearSpeaking()
            _state.value = GeminiLiveState(
                phase = GeminiLivePhase.DISCONNECTED,
                modelId = activeModelId,
                voiceName = _state.value.voiceName,
                agentId = activeAgent,
            )
        }
    }

    fun shutdown() {
        stop()
        scope.cancel()
        audioExecutor.shutdownNow()
        okHttp.dispatcher.executorService.shutdown()
    }

    /** Must be called while holding [sessionLock]. */
    private fun closeActiveLocked() {
        val ws = webSocket
        webSocket = null
        disarmSetupWatchdog()
        disarmResponseWatchdog()
        pendingClientTurns.clear()
        resetTurnTracking()
        clearPlaybackQueue()
        runCatching { ws?.send(buildAudioStreamEndJson()) }
        runCatching { ws?.close(1000, "Session ended") }
        cancelledToolIds.clear()
        stopCaptureAndPlayback()
    }

    /** Handles server-initiated close/failure exactly once and releases mic, playback and audio state. */
    private fun terminateTransport(
        seq: Long,
        errorMessage: String?,
        fallbackPrompt: String? = null,
        allowModelFallback: Boolean? = null,
    ) {
        var retryModelId: String? = null
        var retrySettings: AppSettings? = null
        var retryAgent: AgentId = activeAgent
        var retryPrompt: String? = null
        var retryKey = ""
        var retryTools: List<ToolSpec> = emptyList()
        var retrySummary = ""

        synchronized(sessionLock) {
            if (!isCurrentSeq(seq)) return
            // Invalidate the session seq first so the mic loop exits and stale playback skips.
            activeSessionSeq.incrementAndGet()
            disarmSetupWatchdog()
            disarmResponseWatchdog()
            pendingClientTurns.clear()
            resetTurnTracking()
            val quotaError = errorMessage != null && com.reet.reetu2.ai.GeminiKeyPool.isQuotaFailure(errorMessage)
            if (quotaError && lastApiKey.isNotBlank()) {
                com.reet.reetu2.ai.GeminiKeyPool.markQuotaExhausted(lastApiKey, errorMessage)
            }
            val canModelFallback = allowModelFallback ?: !setupCompletedForSeq.get()
            val fallbackId = if (
                errorMessage != null &&
                !quotaError &&
                canModelFallback &&
                lastWsUrlOverride == null
            ) {
                GeminiVoiceCatalog.fallbackLiveModelId(activeModelId, triedModelsForSession)
            } else {
                null
            }
            if (fallbackId != null && lastSettingsForRetry != null && lastApiKey.isNotBlank()) {
                retryModelId = fallbackId
                retrySettings = lastSettingsForRetry
                retryAgent = activeAgent
                retryPrompt = fallbackPrompt?.trim()?.takeIf { it.isNotEmpty() } ?: pendingInitialPrompt
                retryKey = lastApiKey
                retryTools = lastToolsForRetry
                retrySummary = lastSummaryForRetry
            }

            val ws = webSocket
            webSocket = null
            if (errorMessage == null) runCatching { ws?.close(1000, "Closed") }
            clearPlaybackQueue()
            cancelledToolIds.clear()
            stopCaptureAndPlayback()
            OrbAudioBus.clearListening()
            OrbAudioBus.clearSpeaking()
            if (retryModelId != null) {
                OrbCaptionBus.publishStatus("Switching Live model -> $retryModelId…")
            } else if (errorMessage != null) {
                _state.update {
                    it.copy(
                        phase = GeminiLivePhase.ERROR,
                        statusDetail = errorMessage,
                        micRms = 0f,
                    )
                }
                OrbCaptionBus.publishStatus(errorMessage)
            } else {
                _state.value = GeminiLiveState(
                    phase = GeminiLivePhase.DISCONNECTED,
                    modelId = activeModelId,
                    voiceName = _state.value.voiceName,
                    agentId = activeAgent,
                )
                OrbCaptionBus.publishStatus("Live call ended.")
            }
        }
        val nextModel = retryModelId
        val nextSettings = retrySettings
        if (nextModel != null && nextSettings != null) {
            GuardianLog.warning(
                component = GuardianComponent.VOICE_ENGINE,
                message = "Retrying Gemini Live on fallback model: $nextModel",
                detail = "Primary model $activeModelId failed before setup: ${errorMessage.orEmpty()}",
                agent = retryAgent.displayName,
                voiceEngine = "Gemini Live",
                model = nextModel,
            )
            scope.launch {
                start(
                    apiKey = retryKey,
                    agentId = retryAgent,
                    settings = nextSettings.copy(geminiLiveModel = nextModel),
                    tools = retryTools,
                    liveDeviceSummary = retrySummary,
                    initialPrompt = retryPrompt,
                    isFallbackRetry = true,
                )
            }
            return
        }
        if (errorMessage != null) {
            val state = _state.value
            GuardianLog.error(
                component = GuardianComponent.VOICE_ENGINE,
                message = "Gemini Live session error: $errorMessage",
                detail = "Agent=${state.agentId.displayName}; model=${state.modelId}; voice=${state.voiceName}",
                agent = state.agentId.displayName,
                voiceEngine = "Gemini Live",
                model = state.modelId,
            )
            onError?.invoke(errorMessage)
        }
    }

    private fun handleServerJson(ws: WebSocket, seq: Long, raw: String) {
        val event = runCatching { parseServerEvent(raw) }.getOrNull() ?: return
        if (!isCurrentSeq(seq)) return

        if (event.setupComplete && setupCompletedForSeq.compareAndSet(false, true)) {
            disarmSetupWatchdog()
            val queuedPrompt = synchronized(sessionLock) {
                val lastQueued = pendingClientTurns.lastOrNull()
                pendingClientTurns.clear()
                val initial = pendingInitialPrompt?.trim()?.takeIf { it.isNotEmpty() }
                pendingInitialPrompt = null
                lastQueued ?: initial
            }
            _state.update {
                it.copy(
                    phase = if (queuedPrompt != null) GeminiLivePhase.THINKING else GeminiLivePhase.LISTENING,
                    statusDetail = "${it.modelId} · ${it.voiceName} live",
                )
            }
            OrbCaptionBus.publishStatus("Live · Speak anytime")
            if (queuedPrompt != null) {
                dispatchTextTurn(ws, seq, queuedPrompt)
                scope.launch {
                    kotlinx.coroutines.delay(450L)
                    if (isCurrentSeq(seq)) startMicStreaming(ws, seq)
                }
            } else {
                startMicStreaming(ws, seq)
            }
        }

        if (event.interrupted) {
            playbackEpoch++
            audioQueue.clear()
            pendingTurnEnd = false
            disarmResponseWatchdog()
            turnAwaitingResponse = false
            flushAudioTrack()
            OrbAudioBus.clearSpeaking()
            _state.update { state ->
                if (state.phase == GeminiLivePhase.SPEAKING || state.phase == GeminiLivePhase.THINKING) {
                    state.copy(phase = GeminiLivePhase.LISTENING)
                } else {
                    state
                }
            }
        }

        if (event.toolCallCancellations.isNotEmpty()) {
            cancelledToolIds.addAll(event.toolCallCancellations)
        }

        if (event.inputTranscript.isNotBlank()) {
            userTranscriptBuf.append(event.inputTranscript)
            val txt = userTranscriptBuf.toString().trim()
            _state.update { it.copy(userTranscript = txt) }
            OrbCaptionBus.publishUtterance(txt, final = false)
            if (!turnAwaitingResponse) {
                turnAwaitingResponse = true
                turnReceivedAudio = false
                turnReceivedAssistantText = false
                turnHadToolCall = false
                emptyTurnRetryUsed = false
                lastRequestedPrompt = ""
            }
            if (!turnReceivedAudio && !turnReceivedAssistantText) {
                armResponseWatchdog(seq, RESPONSE_TIMEOUT_MS)
            }
        }

        if (event.outputTranscript.isNotBlank()) {
            assistantTranscriptBuf.append(event.outputTranscript)
            val txt = assistantTranscriptBuf.toString().trim()
            turnReceivedAssistantText = true
            disarmResponseWatchdog()
            _state.update { it.copy(assistantTranscript = txt) }
            OrbCaptionBus.publishReply(txt)
        }

        if (event.audioChunksBase64.isNotEmpty()) {
            turnReceivedAudio = true
            disarmResponseWatchdog()
            OrbAudioBus.clearListening()
            _state.update { state ->
                if (state.phase != GeminiLivePhase.SPEAKING) state.copy(phase = GeminiLivePhase.SPEAKING) else state
            }
            for (b64 in event.audioChunksBase64) {
                val pcmBytes = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: continue
                if (pcmBytes.isEmpty()) continue
                enqueueAudioChunk(seq, WavAudioCodec.pcm16LeBytesToShorts(pcmBytes))
            }
        }

        if (event.toolCalls.isNotEmpty()) {
            turnHadToolCall = true
            turnAwaitingResponse = false
            disarmResponseWatchdog()
            OrbAudioBus.clearListening()
            _state.update { it.copy(phase = GeminiLivePhase.THINKING) }
            val calls = event.toolCalls
            scope.launch {
                val responses = JSONArray()
                for (tc in calls) {
                    if (tc.id.isNotBlank() && tc.id in cancelledToolIds) continue
                    val resultText = if (onExecuteTool != null) {
                        runCatching { onExecuteTool.invoke(PhoneActionCall(tc.name, tc.args, id = tc.id)) }
                            .getOrElse { "Error: ${it.message}" }
                    } else {
                        "Device tool runner unavailable."
                    }
                    if (tc.id.isNotBlank() && tc.id in cancelledToolIds) continue
                    if (!isCurrentSeq(seq)) return@launch
                    val response = JSONObject()
                        .put("name", tc.name)
                        .put("response", JSONObject().put("result", resultText))
                    if (tc.id.isNotBlank()) response.put("id", tc.id)
                    responses.put(response)
                }
                if (isCurrentSeq(seq) && responses.length() > 0) {
                    val sent = ws.send(
                        JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses)).toString(),
                    )
                    if (!sent) {
                        terminateTransport(seq, "Gemini Live tool response send failed.")
                        return@launch
                    }
                    turnAwaitingResponse = true
                    turnReceivedAudio = false
                    turnReceivedAssistantText = false
                    // The earlier tool-call turn is not a spoken answer for the post-tool
                    // follow-up; require real audio/text or retry/fail honestly.
                    turnHadToolCall = false
                    _state.update {
                        if (it.phase == GeminiLivePhase.ERROR || it.phase == GeminiLivePhase.DISCONNECTED) {
                            it
                        } else {
                            it.copy(phase = GeminiLivePhase.THINKING, statusDetail = "Tool result bhej diya…")
                        }
                    }
                    armResponseWatchdog(seq, RESPONSE_TIMEOUT_MS)
                }
            }
        }

        if (event.interactionStatus == "IN_PROGRESS") {
            if (_state.value.phase != GeminiLivePhase.SPEAKING) {
                OrbAudioBus.clearListening()
                _state.update { it.copy(phase = GeminiLivePhase.THINKING) }
            }
        }

        // Extended-thinking filler turns can send turnComplete while interactionStatus stays
        // IN_PROGRESS; only finalize the transcript/phase when the interaction actually ends.
        // Proactive-audio models can instead stay silent and emit waitingForInput/IDLE.
        val proactiveIdle = event.waitingForInput &&
            event.interactionStatus.equals("IDLE", ignoreCase = true) &&
            !event.turnComplete
        val turnFinished = (event.turnComplete && event.interactionStatus != "IN_PROGRESS") || proactiveIdle
        if (turnFinished) {
            handleTurnFinished(ws, seq)
        }
    }

    private fun handleTurnFinished(ws: WebSocket, seq: Long) {
        if (!isCurrentSeq(seq)) return
        val userText = userTranscriptBuf.toString().trim()
        val assistantText = assistantTranscriptBuf.toString().trim()
        val expectedReply = turnAwaitingResponse || userText.isNotBlank() || lastRequestedPrompt.isNotBlank()
        val hadAudio = turnReceivedAudio
        val hadAssistantText = turnReceivedAssistantText || assistantText.isNotBlank()
        val hadTool = turnHadToolCall

        val turnUserText = userText
            .ifBlank { pendingTurnUserText }
            .ifBlank { lastRequestedPrompt }
        val retryBase = turnUserText
        when (
            decideTurnCompletion(
                expectedReply = expectedReply,
                hadAudio = hadAudio,
                hadAssistantText = hadAssistantText,
                hadTool = hadTool,
                retryUsed = emptyTurnRetryUsed,
                retryBaseAvailable = retryBase.isNotBlank(),
            )
        ) {
            TurnDecision.RETRY_EMPTY -> {
                // Proactive audio can silently drop a turn; retry once with an explicit instruction.
                emptyTurnRetryUsed = true
                pendingTurnUserText = retryBase
                turnAwaitingResponse = true
                turnReceivedAudio = false
                turnReceivedAssistantText = false
                turnHadToolCall = false
                userTranscriptBuf.setLength(0)
                assistantTranscriptBuf.setLength(0)
                _state.update {
                    it.copy(phase = GeminiLivePhase.THINKING, statusDetail = "Live reply retry…")
                }
                OrbCaptionBus.publishStatus("Live reply retry…")
                val sent = ws.send(buildTextTurnJson(buildRetryPrompt(retryBase)))
                if (!sent) {
                    terminateTransport(seq, "Gemini Live reply send failed.", fallbackPrompt = retryBase)
                } else {
                    armResponseWatchdog(seq, RETRY_TIMEOUT_MS)
                }
                return
            }
            TurnDecision.FAIL_EMPTY -> {
                terminateTransport(
                    seq,
                    "Gemini Live se koi spoken reply nahi aaya. Dobara bolein ya Live model badlein.",
                    fallbackPrompt = retryBase,
                    allowModelFallback = true,
                )
                return
            }
            TurnDecision.COMPLETE -> Unit
        }

        val preservePromptForToolContinuation = hadTool && assistantText.isBlank() && !hadAudio
        userTranscriptBuf.setLength(0)
        assistantTranscriptBuf.setLength(0)
        if (turnUserText.isNotBlank() || assistantText.isNotBlank()) {
            onTurnCompleted?.invoke(activeAgent, turnUserText, assistantText, activeModelId)
        }
        disarmResponseWatchdog()
        resetTurnTracking()
        if (preservePromptForToolContinuation && turnUserText.isNotBlank()) {
            // Keep the original user request across a tool-only turn so an empty post-tool
            // follow-up can retry with context (or surface an honest error) instead of Ready.
            pendingTurnUserText = turnUserText
        }
        pendingTurnEnd = true
        pendingTurnEndSeq = seq
        // Phase switches back to LISTENING only after queued playback drains,
        // so the orb never shows LISTENING while audio is still speaking.
        scheduleAudioDrain()
    }

    private fun dispatchTextTurn(ws: WebSocket, seq: Long, text: String) {
        if (!isCurrentSeq(seq)) return
        val clean = text.trim()
        if (clean.isEmpty()) return
        val sent = ws.send(buildTextTurnJson(clean))
        if (!sent) {
            terminateTransport(seq, "Gemini Live message send failed.")
            return
        }
        userTranscriptBuf.setLength(0)
        assistantTranscriptBuf.setLength(0)
        lastRequestedPrompt = clean
        pendingTurnUserText = clean
        turnAwaitingResponse = true
        turnReceivedAudio = false
        turnReceivedAssistantText = false
        turnHadToolCall = false
        emptyTurnRetryUsed = false
        OrbAudioBus.clearListening()
        _state.update { it.copy(phase = GeminiLivePhase.THINKING, statusDetail = "Soch raha hoon…") }
        armResponseWatchdog(seq, RESPONSE_TIMEOUT_MS)
    }

    private fun handleResponseTimeout(seq: Long) {
        if (!isCurrentSeq(seq)) return
        if (!turnAwaitingResponse) return
        if (turnReceivedAudio || turnReceivedAssistantText || turnHadToolCall) return
        val phase = _state.value.phase
        if (phase == GeminiLivePhase.ERROR || phase == GeminiLivePhase.DISCONNECTED) return
        val ws = webSocket ?: return
        val retryBase = userTranscriptBuf.toString().trim()
            .ifBlank { pendingTurnUserText }
            .ifBlank { lastRequestedPrompt }
        if (!emptyTurnRetryUsed && retryBase.isNotBlank()) {
            emptyTurnRetryUsed = true
            pendingTurnUserText = retryBase
            userTranscriptBuf.setLength(0)
            assistantTranscriptBuf.setLength(0)
            _state.update {
                it.copy(phase = GeminiLivePhase.THINKING, statusDetail = "Live reply retry…")
            }
            OrbCaptionBus.publishStatus("Live reply retry…")
            val sent = ws.send(buildTextTurnJson(buildRetryPrompt(retryBase)))
            if (!sent) {
                terminateTransport(seq, "Gemini Live reply send failed.", fallbackPrompt = retryBase)
                return
            }
            armResponseWatchdog(seq, RETRY_TIMEOUT_MS)
        } else {
            terminateTransport(
                seq,
                "Gemini Live reply timeout — koi spoken reply nahi aaya. Network ya Live model check karein.",
                fallbackPrompt = retryBase,
                allowModelFallback = true,
            )
        }
    }

    private fun armResponseWatchdog(seq: Long, delayMs: Long) {
        responseWatchdogJob?.cancel()
        val generation = watchdogGeneration.incrementAndGet()
        responseWatchdogJob = scope.launch {
            kotlinx.coroutines.delay(delayMs)
            if (!isCurrentSeq(seq) || generation != watchdogGeneration.get()) return@launch
            handleResponseTimeout(seq)
        }
    }

    private fun disarmResponseWatchdog() {
        watchdogGeneration.incrementAndGet()
        responseWatchdogJob?.cancel()
        responseWatchdogJob = null
    }

    private fun armSetupWatchdog(seq: Long) {
        setupWatchdogJob?.cancel()
        setupWatchdogJob = scope.launch {
            kotlinx.coroutines.delay(SETUP_TIMEOUT_MS)
            if (isCurrentSeq(seq) && !setupCompletedForSeq.get()) {
                terminateTransport(seq, "Gemini Live setup timeout (${SETUP_TIMEOUT_MS / 1000}s).")
            }
        }
    }

    private fun disarmSetupWatchdog() {
        setupWatchdogJob?.cancel()
        setupWatchdogJob = null
    }

    private fun resetTurnTracking() {
        turnAwaitingResponse = false
        turnReceivedAudio = false
        turnReceivedAssistantText = false
        turnHadToolCall = false
        emptyTurnRetryUsed = false
        lastRequestedPrompt = ""
        pendingTurnUserText = ""
    }

    private fun enqueueAudioChunk(seq: Long, samples: ShortArray) {
        if (!isCurrentSeq(seq) || samples.isEmpty()) return
        audioQueue.add(PlaybackChunk(seq = seq, epoch = playbackEpoch, samples = samples))
        scheduleAudioDrain()
    }

    private fun scheduleAudioDrain() {
        if (!audioDrainScheduled.compareAndSet(false, true)) return
        try {
            audioExecutor.execute { drainAudioQueue() }
        } catch (_: Throwable) {
            audioDrainScheduled.set(false)
        }
    }

    private fun drainAudioQueue() {
        try {
            while (true) {
                val chunk = audioQueue.poll()
                if (chunk != null) {
                    if (isCurrentSeq(chunk.seq) && chunk.epoch == playbackEpoch) {
                        val played = playLivePcmChunk(chunk)
                        if (!played) {
                            audioDrainScheduled.set(false)
                            terminateTransport(chunk.seq, "Gemini Live audio playback failed on this device.")
                            return
                        }
                    }
                    continue
                }
                audioDrainScheduled.set(false)
                if (!audioQueue.isEmpty() && audioDrainScheduled.compareAndSet(false, true)) continue
                finishLiveTurnIfPending(activeSessionSeq.get())
                if (pendingTurnEnd) {
                    if (audioDrainScheduled.compareAndSet(false, true)) continue
                    return
                }
                return
            }
        } catch (_: Throwable) {
            audioDrainScheduled.set(false)
            finishLiveTurnIfPending(activeSessionSeq.get())
            if (!audioQueue.isEmpty() || pendingTurnEnd) scheduleAudioDrain()
        }
    }

    private fun finishLiveTurnIfPending(seq: Long) {
        if (!pendingTurnEnd || pendingTurnEndSeq != seq) return
        pendingTurnEnd = false
        if (!isCurrentSeq(seq)) return
        OrbAudioBus.clearSpeaking()
        _state.update { state ->
            if (state.phase != GeminiLivePhase.ERROR && state.phase != GeminiLivePhase.LISTENING) {
                state.copy(phase = GeminiLivePhase.LISTENING)
            } else {
                state
            }
        }
    }

    private fun clearPlaybackQueue() {
        playbackEpoch++
        audioQueue.clear()
        pendingTurnEnd = false
    }

    private fun startMicStreaming(ws: WebSocket, seq: Long) {
        val previousJob = micJob
        val job = scope.launch {
            // Ensure any previous AudioRecord is fully stopped/released before opening a new one.
            previousJob?.cancel()
            previousJob?.join()
            if (!isCurrentSeq(seq)) return@launch

            val minBuf = AudioRecord.getMinBufferSize(
                GeminiVoiceCatalog.INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(1280)
            val rec = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    GeminiVoiceCatalog.INPUT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2,
                )
            }.getOrNull()

            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
                rec?.release()
                terminateTransport(seq, "Unable to initialize microphone AudioRecord for Gemini Live.")
                return@launch
            }
            if (!isCurrentSeq(seq)) {
                rec.release()
                return@launch
            }

            audioRecord = rec
            val ec = if (AcousticEchoCanceler.isAvailable()) {
                runCatching {
                    AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
                }.getOrNull()
            } else {
                null
            }
            if (ec != null) echoCanceler = ec
            val ns = if (NoiseSuppressor.isAvailable()) {
                runCatching {
                    NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
                }.getOrNull()
            } else {
                null
            }
            if (ns != null) noiseSuppressor = ns

            val started = runCatching { rec.startRecording(); rec.recordingState == AudioRecord.RECORDSTATE_RECORDING }
                .getOrDefault(false)
            if (!started) {
                runCatching { ns?.release() }
                if (noiseSuppressor === ns) noiseSuppressor = null
                runCatching { ec?.release() }
                if (echoCanceler === ec) echoCanceler = null
                runCatching { rec.release() }
                if (audioRecord === rec) audioRecord = null
                terminateTransport(seq, "Unable to start microphone streaming for Gemini Live.")
                return@launch
            }

            try {
                val chunkShorts = 640 // 40 ms @ 16 kHz
                val readBuf = ShortArray(chunkShorts)
                while (isActive && isCurrentSeq(seq)) {
                    val n = rec.read(readBuf, 0, chunkShorts)
                    if (n < 0) break
                    if (n == 0) continue

                    val bands = CoreAudioAnalysis.bandsFromPcm16(
                        readBuf,
                        offset = 0,
                        count = n,
                        sampleRate = GeminiVoiceCatalog.INPUT_SAMPLE_RATE,
                    )
                    _state.update { it.copy(micRms = bands.amplitude) }
                    // Only drive LISTENING orb reactivity while the model is not speaking;
                    // mic stays open for barge-in but never fights TTS/Live playback bands.
                    if (_state.value.phase == GeminiLivePhase.LISTENING) {
                        OrbAudioBus.publishListening(rms = bands.amplitude)
                    }

                    val leBytes = WavAudioCodec.shortsToPcm16LeBytes(readBuf, n)
                    val b64 = Base64.getEncoder().encodeToString(leBytes)
                    val ok = ws.send(buildAudioChunkJson(b64))
                    if (!ok) break
                }
            } finally {
                runCatching { rec.stop() }
                runCatching { rec.release() }
                if (audioRecord === rec) audioRecord = null
                if (noiseSuppressor === ns) {
                    noiseSuppressor = null
                    runCatching { ns?.release() }
                }
                if (echoCanceler === ec) {
                    echoCanceler = null
                    runCatching { ec?.release() }
                }
            }
        }
        micJob = job
    }

    /** Must be called while holding [audioLock]. Returns null if the device cannot play audio. */
    private fun ensureOutputTrackLocked(): AudioTrack? {
        val existing = audioTrack
        if (existing != null) {
            if (existing.state == AudioTrack.STATE_INITIALIZED) return existing
            runCatching { existing.release() }
            audioTrack = null
            VoiceSpeakerOutput.release(loudnessEnhancer)
            loudnessEnhancer = null
        }
        val minBuf = AudioTrack.getMinBufferSize(
            GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4800)
        val attrs = VoiceSpeakerOutput.liveDuplexAttributes()
        val fmt = AudioFormat.Builder()
            .setSampleRate(GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = runCatching {
            AudioTrack(
                attrs,
                fmt,
                minBuf * 2,
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE,
            )
        }.getOrNull() ?: return null
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return null
        }
        // Route Live duplex voice to the main bottom speaker and keep AEC on the communication path.
        loudnessEnhancer = VoiceSpeakerOutput.routeLiveDuplexToLoudspeaker(appContext, track)
        val playStarted = runCatching { track.play() }.isSuccess &&
            track.playState == AudioTrack.PLAYSTATE_PLAYING
        if (!playStarted) {
            VoiceSpeakerOutput.release(loudnessEnhancer)
            loudnessEnhancer = null
            runCatching { track.release() }
            return null
        }
        audioTrack = track
        return track
    }

    /** Returns false when audio playback failed and the session should report an honest error. */
    private fun playLivePcmChunk(chunk: PlaybackChunk): Boolean {
        val samples = WavAudioCodec.boostSpeechPcm16(
            chunk.samples,
            gain = VoiceSpeakerOutput.pcmBoostGain(appContext),
        )
        val sliceSize = 960 // 40 ms @ 24 kHz for fluid LiveMicWaveform & Core orb sync
        var pos = 0
        while (pos < samples.size) {
            if (!isCurrentSeq(chunk.seq) || chunk.epoch != playbackEpoch) return true
            val n = min(sliceSize, samples.size - pos)
            val bands = CoreAudioAnalysis.bandsFromPcm16(
                samples,
                offset = pos,
                count = n,
                sampleRate = GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE,
            )
            OrbAudioBus.publishSpeakingBands(bands)

            // Use non-blocking writes and never hold [audioLock] across a blocking write,
            // so stop()/barge-in teardown can never stall the main thread or wait for buffer space.
            var writtenTotal = 0
            var fullBufferRetries = 0
            while (writtenTotal < n) {
                if (!isCurrentSeq(chunk.seq) || chunk.epoch != playbackEpoch) return true
                var trackMissing = false
                val written = synchronized(audioLock) {
                    if (!isCurrentSeq(chunk.seq) || chunk.epoch != playbackEpoch) return true
                    val track = ensureOutputTrackLocked()
                    if (track == null) {
                        trackMissing = true
                        -1
                    } else {
                        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                            val resumed = runCatching { track.play() }.isSuccess &&
                                track.playState == AudioTrack.PLAYSTATE_PLAYING
                            if (!resumed) {
                                trackMissing = true
                                -1
                            } else {
                                runCatching {
                                    track.write(
                                        samples,
                                        pos + writtenTotal,
                                        n - writtenTotal,
                                        AudioTrack.WRITE_NON_BLOCKING,
                                    )
                                }.getOrDefault(-1)
                            }
                        } else {
                            runCatching {
                                track.write(
                                    samples,
                                    pos + writtenTotal,
                                    n - writtenTotal,
                                    AudioTrack.WRITE_NON_BLOCKING,
                                )
                            }.getOrDefault(-1)
                        }
                    }
                }
                if (trackMissing || written < 0) return false
                if (written == 0) {
                    fullBufferRetries++
                    if (fullBufferRetries > 2_000) return false
                    // Output buffer is full — yield briefly outside the lock and retry.
                    try {
                        Thread.sleep(4L)
                    } catch (_: InterruptedException) {
                        return true
                    }
                    continue
                }
                fullBufferRetries = 0
                writtenTotal += written
            }
            pos += n
        }
        return true
    }

    private fun flushAudioTrack() {
        synchronized(audioLock) {
            val t = audioTrack ?: return
            runCatching { t.pause() }
            runCatching { t.flush() }
        }
    }

    private fun stopCaptureAndPlayback() {
        val rec = audioRecord
        audioRecord = null
        // stop() unblocks the pending AudioRecord.read(); the mic coroutine's finally releases it.
        runCatching { rec?.stop() }
        val ec = echoCanceler
        echoCanceler = null
        runCatching { ec?.release() }
        val ns = noiseSuppressor
        noiseSuppressor = null
        runCatching { ns?.release() }
        synchronized(audioLock) {
            val t = audioTrack
            audioTrack = null
            val enhancer = loudnessEnhancer
            loudnessEnhancer = null
            VoiceSpeakerOutput.release(enhancer)
            if (t != null) {
                runCatching { t.pause() }
                runCatching { t.flush() }
                runCatching { t.stop() }
                runCatching { t.release() }
            }
        }
        VoiceSpeakerOutput.clearCommunicationRouting(appContext)
    }

    companion object {
        private const val RESPONSE_TIMEOUT_MS = 15_000L
        private const val RETRY_TIMEOUT_MS = 12_000L
        private const val SETUP_TIMEOUT_MS = 15_000L

        private fun buildRetryPrompt(userText: String): String =
            "Your previous response was empty or missing. Respond now to the user with a short, " +
                "natural spoken answer. Never stay silent. User said: $userText"

        /**
         * A turn that was expected to produce a spoken reply must never end silently.
         * One explicit retry is allowed (proactive audio can drop a turn); a second
         * empty turn is surfaced as an honest error instead of returning to Ready.
         */
        internal fun decideTurnCompletion(
            expectedReply: Boolean,
            hadAudio: Boolean,
            hadAssistantText: Boolean,
            hadTool: Boolean,
            retryUsed: Boolean,
            retryBaseAvailable: Boolean,
        ): TurnDecision {
            if (!expectedReply) return TurnDecision.COMPLETE
            if (hadAudio || hadAssistantText || hadTool) return TurnDecision.COMPLETE
            return if (!retryUsed && retryBaseAvailable) TurnDecision.RETRY_EMPTY else TurnDecision.FAIL_EMPTY
        }

        data class ParsedToolCall(val id: String, val name: String, val args: Map<String, String>)

        data class ParsedServerEvent(
            val setupComplete: Boolean = false,
            val interrupted: Boolean = false,
            val turnComplete: Boolean = false,
            val generationComplete: Boolean = false,
            val waitingForInput: Boolean = false,
            val interactionStatus: String = "",
            val inputTranscript: String = "",
            val outputTranscript: String = "",
            val audioChunksBase64: List<String> = emptyList(),
            val toolCalls: List<ParsedToolCall> = emptyList(),
            val toolCallCancellations: List<String> = emptyList(),
        )

        fun buildWebSocketUrl(apiKey: String): String =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"

        fun buildSetupJson(
            modelId: String,
            voiceName: String,
            systemInstruction: String,
            tools: List<ToolSpec> = emptyList(),
        ): String {
            val spec = GeminiVoiceCatalog.liveModelSpec(modelId)
            val genCfg = JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put(
                    "speechConfig",
                    JSONObject().put(
                        "voiceConfig",
                        JSONObject().put(
                            "prebuiltVoiceConfig",
                            JSONObject().put("voiceName", voiceName),
                        ),
                    ),
                )
            if (spec.requiresThinkingLevel) {
                // Extended-thinking live rejects setup without an explicit thinkingLevel (1007).
                genCfg.put("thinkingConfig", JSONObject().put("thinkingLevel", "LOW"))
            }

            val setup = JSONObject()
                .put("model", "models/${spec.id}")
                .put("generationConfig", genCfg)
                .put("inputAudioTranscription", JSONObject())
                .put("outputAudioTranscription", JSONObject())

            if (systemInstruction.isNotBlank()) {
                setup.put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))),
                )
            }

            if (tools.isNotEmpty()) {
                val decls = JSONArray()
                tools.forEach { tool ->
                    val props = JSONObject()
                    tool.argKeys.forEach { key ->
                        props.put(key, JSONObject().put("type", "STRING"))
                    }
                    val params = JSONObject().put("type", "OBJECT")
                    if (props.length() > 0) params.put("properties", props)
                    val decl = JSONObject()
                        .put("name", tool.name)
                        .put("description", tool.description)
                        .put("parameters", params)
                    if (spec.supportsAsyncTools) {
                        decl.put("behavior", "NON_BLOCKING")
                    }
                    decls.put(decl)
                }
                setup.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decls)))
            }

            return JSONObject().put("setup", setup).toString()
        }

        fun buildAudioChunkJson(base64Pcm16: String): String =
            JSONObject()
                .put(
                    "realtimeInput",
                    JSONObject().put(
                        "audio",
                        JSONObject()
                            .put("data", base64Pcm16)
                            .put("mimeType", "audio/pcm;rate=16000"),
                    ),
                )
                .toString()

        fun buildAudioStreamEndJson(): String =
            JSONObject()
                .put("realtimeInput", JSONObject().put("audioStreamEnd", true))
                .toString()

        /**
         * Ordered client turn. Unlike concurrent `realtimeInput` streams, `clientContent`
         * with `turnComplete=true` is ordered relative to audio and interrupts current
         * generation, so the Live model reliably answers a text prompt.
         */
        fun buildTextTurnJson(text: String): String =
            JSONObject()
                .put(
                    "clientContent",
                    JSONObject()
                        .put(
                            "turns",
                            JSONArray().put(
                                JSONObject()
                                    .put("role", "user")
                                    .put(
                                        "parts",
                                        JSONArray().put(JSONObject().put("text", text)),
                                    ),
                            ),
                        )
                        .put("turnComplete", true),
                )
                .toString()

        fun parseServerEvent(raw: String): ParsedServerEvent {
            val root = JSONObject(raw)
            val setupDone = root.has("setupComplete")
            val sc = root.optJSONObject("serverContent")
            val interrupted = sc?.optBoolean("interrupted", false) ?: false
            val turnComplete = sc?.optBoolean("turnComplete", false) ?: false
            val generationComplete = sc?.optBoolean("generationComplete", false) ?: false
            val waitingForInput = sc?.optBoolean("waitingForInput", false) ?: false
            val status = sc?.optString("interactionStatus")?.takeIf { it.isNotBlank() }
                ?: root.optString("interactionStatus")
            val inTr = sc?.optJSONObject("inputTranscription")?.optString("text").orEmpty()
            val outTr = sc?.optJSONObject("outputTranscription")?.optString("text").orEmpty()

            val audioList = mutableListOf<String>()
            val parts = sc?.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val p = parts.optJSONObject(i) ?: continue
                    val inline = p.optJSONObject("inlineData") ?: continue
                    val mime = inline.optString("mimeType")
                    val data = inline.optString("data")
                    if (data.isNotBlank() && (mime.isBlank() || mime.startsWith("audio/", ignoreCase = true))) {
                        audioList.add(data)
                    }
                }
            }

            val toolList = mutableListOf<ParsedToolCall>()
            val fCalls = root.optJSONObject("toolCall")?.optJSONArray("functionCalls")
            if (fCalls != null) {
                for (i in 0 until fCalls.length()) {
                    val fc = fCalls.optJSONObject(i) ?: continue
                    val name = fc.optString("name").trim()
                    if (name.isEmpty()) continue
                    val id = fc.optString("id")
                    val argsMap = linkedMapOf<String, String>()
                    val argsObj = fc.optJSONObject("args")
                    if (argsObj != null) {
                        val keys = argsObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            if (!argsObj.isNull(k)) argsMap[k] = argsObj.opt(k)?.toString().orEmpty()
                        }
                    }
                    toolList.add(ParsedToolCall(id = id, name = name, args = argsMap))
                }
            }

            val cancelledIds = mutableListOf<String>()
            val cancelIds = root.optJSONObject("toolCallCancellation")?.optJSONArray("ids")
            if (cancelIds != null) {
                for (i in 0 until cancelIds.length()) {
                    val id = cancelIds.optString(i).trim()
                    if (id.isNotEmpty()) cancelledIds.add(id)
                }
            }

            return ParsedServerEvent(
                setupComplete = setupDone,
                interrupted = interrupted,
                turnComplete = turnComplete,
                generationComplete = generationComplete,
                waitingForInput = waitingForInput,
                interactionStatus = status,
                inputTranscript = inTr,
                outputTranscript = outTr,
                audioChunksBase64 = audioList,
                toolCalls = toolList,
                toolCallCancellations = cancelledIds,
            )
        }
    }
}

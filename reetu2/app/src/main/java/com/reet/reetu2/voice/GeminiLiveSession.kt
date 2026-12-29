package com.reet.reetu2.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import androidx.core.content.ContextCompat
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.ToolSpec
import com.reet.reetu2.audio.CoreAudioAnalysis
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.ui.hud.OrbCaptionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import java.util.concurrent.TimeUnit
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
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var activeSessionSeq = 0L

    @Volatile
    private var activeAgent: AgentId = AgentId.REET

    @Volatile
    private var activeModelId: String = GeminiVoiceCatalog.DEFAULT_LIVE_MODEL_ID

    private val userTranscriptBuf = StringBuilder()
    private val assistantTranscriptBuf = StringBuilder()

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
        wsUrlOverride: String? = null,
    ) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            val msg = "Gemini API key needed for Live voice. Set it in Settings -> AI providers."
            _state.value = _state.value.copy(phase = GeminiLivePhase.ERROR, statusDetail = msg)
            onError?.invoke(msg)
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            val msg = "Microphone permission chahiye Gemini Live ke liye."
            _state.value = _state.value.copy(phase = GeminiLivePhase.ERROR, statusDetail = msg)
            onError?.invoke(msg)
            return
        }

        stop()
        val seq = ++activeSessionSeq
        activeAgent = agentId
        val modelSpec = GeminiVoiceCatalog.liveModelSpec(settings.geminiLiveModel)
        activeModelId = modelSpec.id
        val enforcedVoice = GeminiVoiceCatalog.enforceVoiceForAgent(agentId, settings.geminiVoiceName)
        val instruction = GeminiVoiceCatalog.buildLiveSystemInstruction(agentId, settings)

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

        val wsUrl = wsUrlOverride ?: buildWebSocketUrl(cleanKey)
        val setupPayload = buildSetupJson(
            modelId = modelSpec.id,
            voiceName = enforcedVoice.name,
            systemInstruction = instruction,
            tools = tools,
        )

        val request = Request.Builder().url(wsUrl).build()
        val ws = okHttp.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (activeSessionSeq != seq) {
                        webSocket.close(1000, "Stale session")
                        return
                    }
                    webSocket.send(setupPayload)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (activeSessionSeq != seq) return
                    handleServerJson(webSocket, seq, text)
                }

                override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                    if (activeSessionSeq != seq) return
                    handleServerJson(webSocket, seq, bytes.utf8())
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    if (activeSessionSeq != seq) return
                    if (code != 1000 && reason.isNotBlank()) {
                        val err = "Gemini Live closed ($code): $reason"
                        _state.value = _state.value.copy(phase = GeminiLivePhase.ERROR, statusDetail = err)
                        onError?.invoke(err)
                    } else {
                        stopInternal(seq)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (activeSessionSeq != seq) return
                    val msg = t.message?.takeIf { it.isNotBlank() } ?: "Gemini Live connection failed."
                    _state.value = _state.value.copy(phase = GeminiLivePhase.ERROR, statusDetail = msg)
                    stopCaptureAndPlayback()
                    onError?.invoke(msg)
                }
            },
        )
        webSocket = ws
    }

    fun sendText(prompt: String) {
        val ws = webSocket ?: return
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        ws.send(buildTextTurnJson(clean))
    }

    fun stop() {
        val seq = ++activeSessionSeq
        stopInternal(seq)
    }

    fun shutdown() {
        stop()
        scope.cancel()
        okHttp.dispatcher.executorService.shutdown()
    }

    private fun stopInternal(expectedSeq: Long) {
        val ws = webSocket
        webSocket = null
        runCatching { ws?.send(buildAudioStreamEndJson()) }
        runCatching { ws?.close(1000, "User stopped") }
        stopCaptureAndPlayback()
        if (activeSessionSeq == expectedSeq) {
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

    private fun handleServerJson(ws: WebSocket, seq: Long, raw: String) {
        val event = runCatching { parseServerEvent(raw) }.getOrNull() ?: return
        if (activeSessionSeq != seq) return

        if (event.setupComplete) {
            _state.value = _state.value.copy(
                phase = GeminiLivePhase.LISTENING,
                statusDetail = "${_state.value.modelId} · ${_state.value.voiceName} live",
            )
            OrbCaptionBus.publishStatus("Live · Speak anytime")
            startMicStreaming(ws, seq)
        }

        if (event.interrupted) {
            flushAudioTrack()
            OrbAudioBus.clearSpeaking()
            if (_state.value.phase == GeminiLivePhase.SPEAKING) {
                _state.value = _state.value.copy(phase = GeminiLivePhase.LISTENING)
            }
        }

        if (event.inputTranscript.isNotBlank()) {
            userTranscriptBuf.append(event.inputTranscript)
            val txt = userTranscriptBuf.toString().trim()
            _state.value = _state.value.copy(userTranscript = txt)
            OrbCaptionBus.publishUtterance(txt, final = false)
        }

        if (event.outputTranscript.isNotBlank()) {
            assistantTranscriptBuf.append(event.outputTranscript)
            val txt = assistantTranscriptBuf.toString().trim()
            _state.value = _state.value.copy(assistantTranscript = txt)
            OrbCaptionBus.publishReply(txt)
        }

        if (event.audioChunksBase64.isNotEmpty()) {
            if (_state.value.phase != GeminiLivePhase.SPEAKING) {
                _state.value = _state.value.copy(phase = GeminiLivePhase.SPEAKING)
            }
            for (b64 in event.audioChunksBase64) {
                val pcmBytes = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: continue
                if (pcmBytes.isEmpty()) continue
                val shorts = WavAudioCodec.pcm16LeBytesToShorts(pcmBytes)
                playLivePcmChunk(shorts)
            }
        }

        if (event.toolCalls.isNotEmpty()) {
            _state.value = _state.value.copy(phase = GeminiLivePhase.THINKING)
            scope.launch {
                val responses = JSONArray()
                for (tc in event.toolCalls) {
                    val resultText = if (onExecuteTool != null) {
                        runCatching { onExecuteTool.invoke(PhoneActionCall(tc.name, tc.args)) }
                            .getOrElse { "Error: ${it.message}" }
                    } else {
                        "Device tool runner unavailable."
                    }
                    responses.put(
                        JSONObject()
                            .put("id", tc.id)
                            .put("name", tc.name)
                            .put("response", JSONObject().put("result", resultText)),
                    )
                }
                if (activeSessionSeq == seq) {
                    ws.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses)).toString())
                }
            }
        }

        if (event.interactionStatus == "IN_PROGRESS") {
            if (_state.value.phase != GeminiLivePhase.SPEAKING) {
                _state.value = _state.value.copy(phase = GeminiLivePhase.THINKING)
            }
        }

        val turnFinished = event.turnComplete || event.interactionStatus == "IDLE"
        if (turnFinished) {
            val userText = userTranscriptBuf.toString().trim()
            val assistantText = assistantTranscriptBuf.toString().trim()
            userTranscriptBuf.setLength(0)
            assistantTranscriptBuf.setLength(0)
            if (userText.isNotBlank() || assistantText.isNotBlank()) {
                onTurnCompleted?.invoke(activeAgent, userText, assistantText, activeModelId)
            }
            OrbAudioBus.clearSpeaking()
            if (_state.value.phase != GeminiLivePhase.ERROR && activeSessionSeq == seq) {
                _state.value = _state.value.copy(phase = GeminiLivePhase.LISTENING)
            }
        }
    }

    private fun startMicStreaming(ws: WebSocket, seq: Long) {
        scope.launch {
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
                val msg = "Unable to initialize microphone AudioRecord for Gemini Live."
                _state.value = _state.value.copy(phase = GeminiLivePhase.ERROR, statusDetail = msg)
                onError?.invoke(msg)
                return@launch
            }

            audioRecord = rec
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = runCatching {
                    AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
                }.getOrNull()
            }

            runCatching { rec.startRecording() }
            val chunkShorts = 640 // 40 ms @ 16 kHz
            val readBuf = ShortArray(chunkShorts)
            while (isActive && activeSessionSeq == seq) {
                val n = rec.read(readBuf, 0, chunkShorts)
                if (n <= 0) continue

                val bands = CoreAudioAnalysis.bandsFromPcm16(
                    readBuf,
                    offset = 0,
                    count = n,
                    sampleRate = GeminiVoiceCatalog.INPUT_SAMPLE_RATE,
                )
                OrbAudioBus.publishListening(
                    rms = bands.amplitude,
                    sampleRate = GeminiVoiceCatalog.INPUT_SAMPLE_RATE,
                )
                _state.value = _state.value.copy(micRms = bands.amplitude)

                val leBytes = WavAudioCodec.shortsToPcm16LeBytes(readBuf, n)
                val b64 = Base64.getEncoder().encodeToString(leBytes)
                val ok = ws.send(buildAudioChunkJson(b64))
                if (!ok) break
            }
            runCatching { rec.stop() }
            runCatching { rec.release() }
            if (audioRecord === rec) audioRecord = null
            runCatching { echoCanceler?.release() }
            echoCanceler = null
        }
    }

    private fun ensureOutputTrack(): AudioTrack {
        val existing = audioTrack
        if (existing != null) return existing
        val minBuf = AudioTrack.getMinBufferSize(
            GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4800)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val fmt = AudioFormat.Builder()
            .setSampleRate(GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        return AudioTrack(
            attrs,
            fmt,
            minBuf * 2,
            AudioTrack.MODE_STREAM,
            AudioManager.AUDIO_SESSION_ID_GENERATE,
        ).apply {
            runCatching { play() }
            audioTrack = this
        }
    }

    private fun playLivePcmChunk(samples: ShortArray) {
        if (samples.isEmpty()) return
        val track = ensureOutputTrack()
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
            runCatching { track.play() }
        }
        val sliceSize = 960 // 40 ms @ 24 kHz for fluid LiveMicWaveform & Core orb sync
        var pos = 0
        while (pos < samples.size) {
            val n = min(sliceSize, samples.size - pos)
            val bands = CoreAudioAnalysis.bandsFromPcm16(
                samples,
                offset = pos,
                count = n,
                sampleRate = GeminiVoiceCatalog.OUTPUT_SAMPLE_RATE,
            )
            OrbAudioBus.publishSpeakingBands(bands)
            runCatching { track.write(samples, pos, n) }
            pos += n
        }
    }

    private fun flushAudioTrack() {
        val t = audioTrack ?: return
        runCatching { t.pause() }
        runCatching { t.flush() }
    }

    private fun stopCaptureAndPlayback() {
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        val t = audioTrack
        audioTrack = null
        if (t != null) {
            runCatching { t.pause() }
            runCatching { t.flush() }
            runCatching { t.stop() }
            runCatching { t.release() }
        }
    }

    companion object {
        data class ParsedToolCall(val id: String, val name: String, val args: Map<String, String>)

        data class ParsedServerEvent(
            val setupComplete: Boolean = false,
            val interrupted: Boolean = false,
            val turnComplete: Boolean = false,
            val interactionStatus: String = "",
            val inputTranscript: String = "",
            val outputTranscript: String = "",
            val audioChunksBase64: List<String> = emptyList(),
            val toolCalls: List<ParsedToolCall> = emptyList(),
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
                    decls.put(
                        JSONObject()
                            .put("name", tool.name)
                            .put("description", tool.description)
                            .put("parameters", params)
                            .put("behavior", "NON_BLOCKING"),
                    )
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

        fun buildTextTurnJson(text: String): String =
            JSONObject()
                .put("realtimeInput", JSONObject().put("text", text))
                .toString()

        fun parseServerEvent(raw: String): ParsedServerEvent {
            val root = JSONObject(raw)
            val setupDone = root.has("setupComplete")
            val sc = root.optJSONObject("serverContent")
            val interrupted = sc?.optBoolean("interrupted", false) ?: false
            val turnComplete = sc?.optBoolean("turnComplete", false) ?: false
            val status = root.optString("interactionStatus")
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

            return ParsedServerEvent(
                setupComplete = setupDone,
                interrupted = interrupted,
                turnComplete = turnComplete,
                interactionStatus = status,
                inputTranscript = inTr,
                outputTranscript = outTr,
                audioChunksBase64 = audioList,
                toolCalls = toolList,
            )
        }
    }
}

package com.reet.reetu2.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.PlaybackParams
import android.media.audiofx.LoudnessEnhancer
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.audio.CoreAudioAnalysis
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.VoiceEngineMode
import com.reet.reetu2.security.SecretsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.util.ArrayDeque
import kotlin.math.min

/**
 * Centralized voice synthesis player supporting:
 * 1) **Gemini 3.8 TTS** (default — zero GPU server needed, uses female voices for REET & male voices for JARVIS), and
 * 2) **OpenBMB/VoxCPM2** (optional custom GPU/Space server under Long-Press Advanced settings).
 */
class TtsPlayer(context: Context) {

    var onSpeakingChanged: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    data class VoiceMetrics(
        val voiceId: String,
        val isFemale: Boolean,
        val sampleRate: Int,
        val firstAudioMs: Long,
        val totalMs: Long,
        val audioDurationMs: Long,
        val transport: String,
    )

    @Volatile
    var lastMetrics: VoiceMetrics? = null
        private set

    private data class QueuedSpeech(
        val agentId: AgentId,
        val engine: VoiceEngineMode,
        val geminiApiKey: String,
        val geminiTtsModel: String,
        val geminiVoice: GeminiVoiceCatalog.GeminiVoiceSpec,
        val voice: VoxCpmVoiceCatalog.VoxCpmVoiceSpec,
        val controlInstruction: String,
        val cfgValue: Float,
        val inferenceSteps: Int,
        val normalizeText: Boolean,
        val denoiseRef: Boolean,
        val speed: Float,
        val pitch: Float,
        val languageHint: String,
        val serverUrl: String,
        val apiToken: String,
        val text: String,
    )

    @Suppress("unused")
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<QueuedSpeech>()
    private var drainJob: Job? = null
    private var synthesisToken = 0L

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    @Volatile
    private var activeLoudnessEnhancer: LoudnessEnhancer? = null

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    @Volatile
    private var released = false

    @Volatile
    private var activePlaybackAgent: AgentId? = null

    fun warmUp(settings: AppSettings? = null, apiToken: String = "") {
        if (released) return
        if (settings?.voiceEngine != VoiceEngineMode.VOXCPM2) return
        val url = settings.voxcpmServerUrl.trim()
        if (url.isBlank()) return
        scope.launch {
            runCatching { VoxCpmClient.checkHealth(url, apiToken) }
        }
    }

    /** Starts speaking a new utterance immediately, interrupting any active playback cleanly. */
    fun speak(
        text: String,
        settings: AppSettings,
        voxcpmToken: String = "",
        geminiApiKey: String = "",
    ): Boolean {
        if (released) return false
        val eff = AgentConfigPolicy.effectiveSettings(settings)
        if (!eff.voiceEnabled) {
            pauseOrStop()
            return false
        }
        val clean = VoxCpmTextProcessor.prepareSpeechText(text)
        if (clean.isBlank()) return false

        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)

        val request = buildQueuedSpeech(clean, eff, voxcpmToken, geminiApiKey)
        if (request.engine == VoiceEngineMode.VOXCPM2 && request.serverUrl.isBlank()) {
            onError?.invoke(
                "VoxCPM2 server URL not configured. Set it under Voice -> Long-press Advanced, or switch back to Gemini Live + 3.8 TTS.",
            )
            return false
        }
        if (request.engine == VoiceEngineMode.GEMINI_LIVE && request.geminiApiKey.isBlank()) {
            onError?.invoke(
                "Gemini API key missing for Voice. Add it in Settings -> AI providers.",
            )
            return false
        }

        val token: Long
        synchronized(queueLock) {
            token = ++synthesisToken
            activePlaybackAgent = request.agentId
            pendingQueue.clear()
            pendingQueue.addLast(request)
        }
        startQueueDrainIfIdle(token)
        return true
    }

    /** Enqueues follow-up sentences onto the active turn without interrupting first-chunk playback. */
    fun enqueueNext(
        text: String,
        settings: AppSettings,
        voxcpmToken: String = "",
        geminiApiKey: String = "",
    ): Boolean {
        if (released) return false
        val eff = AgentConfigPolicy.effectiveSettings(settings)
        if (!eff.voiceEnabled) return false
        val clean = VoxCpmTextProcessor.prepareSpeechText(text)
        if (clean.isBlank()) return false

        val agent = AgentConfigPolicy.activeAgent(eff)
        if (eff.voiceEngine == VoiceEngineMode.VOXCPM2) {
            if (VoxCpmClient.normalizeServerUrl(eff.voxcpmServerUrl).isBlank()) return false
        } else {
            if (resolveGeminiKey(geminiApiKey).isBlank()) return false
        }

        val shouldReplacePlayback: Boolean
        synchronized(queueLock) {
            val playingAgent = activePlaybackAgent
            shouldReplacePlayback = (drainJob?.isActive != true && pendingQueue.isEmpty()) ||
                (playingAgent != null && playingAgent != agent)
            if (!shouldReplacePlayback) {
                pendingQueue.addLast(buildQueuedSpeech(clean, eff, voxcpmToken, geminiApiKey))
                return true
            }
        }
        return speak(clean, eff, voxcpmToken, geminiApiKey)
    }

    private fun resolveGeminiKey(supplied: String): String {
        val clean = supplied.trim()
        if (clean.isNotEmpty()) return clean
        val stored = runCatching { SecretsStore(appContext).get(SecretsStore.KEY_GEMINI) }.getOrDefault("").trim()
        return stored.ifBlank { BuildConfig.PRESET_GEMINI_KEY.trim() }
    }

    private fun buildQueuedSpeech(
        clean: String,
        eff: AppSettings,
        apiToken: String,
        geminiApiKey: String,
    ): QueuedSpeech {
        val agent = AgentConfigPolicy.activeAgent(eff)
        val enforcedGeminiVoice = GeminiVoiceCatalog.enforceVoiceForAgent(agent, eff.geminiVoiceName)
        val enforcedVoice = VoxCpmVoiceCatalog.enforceVoiceForAgent(agent, eff.voxcpmVoiceId)
        val control = VoxCpmVoiceCatalog.resolveControlInstruction(
            agentId = agent,
            voiceId = enforcedVoice.id,
            customOverride = eff.voxcpmControlInstruction,
        )
        return QueuedSpeech(
            agentId = agent,
            engine = eff.voiceEngine,
            geminiApiKey = resolveGeminiKey(geminiApiKey),
            geminiTtsModel = GeminiVoiceCatalog.ttsModelSpec(eff.geminiTtsModel).id,
            geminiVoice = enforcedGeminiVoice,
            voice = enforcedVoice,
            controlInstruction = control,
            cfgValue = eff.voxcpmCfgValue.coerceIn(1.0f, 5.0f),
            inferenceSteps = eff.voxcpmInferenceSteps.coerceIn(4, 30),
            normalizeText = eff.voxcpmNormalizeText,
            denoiseRef = eff.voxcpmUseDenoiser,
            speed = eff.voiceSpeed.coerceIn(0.6f, 1.6f),
            pitch = eff.voicePitch.coerceIn(0.6f, 1.6f),
            languageHint = eff.speechLanguage,
            serverUrl = VoxCpmClient.normalizeServerUrl(eff.voxcpmServerUrl),
            apiToken = apiToken.trim(),
            text = clean,
        )
    }

    private fun startQueueDrainIfIdle(expectedToken: Long) {
        synchronized(queueLock) {
            if (drainJob?.isActive == true) return
            drainJob = scope.launch {
                drainQueueLoop(expectedToken)
            }
        }
    }

    private suspend fun drainQueueLoop(expectedToken: Long) {
        var track: AudioTrack? = null
        var trackSampleRate = 0
        var totalSamplesWritten = 0L

        try {
            while (true) {
                val item: QueuedSpeech? = synchronized(queueLock) {
                    if (released || synthesisToken != expectedToken) null
                    else if (pendingQueue.isEmpty()) null
                    else pendingQueue.removeFirst()
                }
                if (item == null) break

                var itemStartedPlaying = false

                fun handlePcmChunk(pcmChunk: ShortArray, sr: Int) {
                    if (released || synthesisToken != expectedToken) return
                    if (track == null || trackSampleRate != sr) {
                        if (track != null && totalSamplesWritten > 0L) {
                            kotlinx.coroutines.runBlocking {
                                waitForTrackDrain(track!!, totalSamplesWritten, trackSampleRate, expectedToken)
                            }
                            releaseTrackQuietly(track)
                            totalSamplesWritten = 0L
                        }
                        track = createStreamingTrack(sr, item.speed, item.pitch)
                        trackSampleRate = sr
                        activeAudioTrack = track
                    } else {
                        applyPlaybackParams(track!!, item.speed, item.pitch)
                    }

                    if (!itemStartedPlaying) {
                        itemStartedPlaying = true
                        withContextOrCallbackSpeaking(true)
                    }
                    val t = track!!
                    if (t.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        runCatching { t.play() }
                    }
                    totalSamplesWritten += writePcmSlicesToTrack(t, pcmChunk, sr, expectedToken)
                }

                if (item.engine == VoiceEngineMode.VOXCPM2) {
                    val safeVoice = VoxCpmVoiceCatalog.enforceVoiceForAgent(item.agentId, item.voice.id)
                    val stats = VoxCpmClient.streamSpeech(
                        rawServerUrl = item.serverUrl,
                        apiToken = item.apiToken,
                        text = item.text,
                        agentId = item.agentId,
                        voiceId = safeVoice.id,
                        controlInstruction = item.controlInstruction,
                        cfgValue = item.cfgValue,
                        inferenceSteps = item.inferenceSteps,
                        normalizeText = item.normalizeText,
                        denoiseRef = item.denoiseRef,
                        shouldStop = { released || synthesisToken != expectedToken },
                        onRegisterCancelable = { conn -> activeConnection = conn },
                        onPcmChunk = ::handlePcmChunk,
                    )
                    lastMetrics = VoiceMetrics(
                        voiceId = safeVoice.id,
                        isFemale = safeVoice.gender == VoxCpmVoiceCatalog.VoiceGender.FEMALE,
                        sampleRate = stats.sampleRate,
                        firstAudioMs = stats.firstAudioMs,
                        totalMs = stats.totalMs,
                        audioDurationMs = stats.audioDurationMs,
                        transport = "voxcpm-${stats.transport}",
                    )
                } else {
                    val safeGeminiVoice = GeminiVoiceCatalog.enforceVoiceForAgent(item.agentId, item.geminiVoice.name)
                    val stats = GeminiTtsClient.synthesise(
                        apiKey = item.geminiApiKey,
                        text = item.text,
                        agentId = item.agentId,
                        voiceName = safeGeminiVoice.name,
                        modelId = item.geminiTtsModel,
                        languageHint = item.languageHint,
                        shouldStop = { released || synthesisToken != expectedToken },
                        onRegisterCancelable = { conn -> activeConnection = conn },
                        onPcmChunk = ::handlePcmChunk,
                    )
                    lastMetrics = VoiceMetrics(
                        voiceId = safeGeminiVoice.name,
                        isFemale = safeGeminiVoice.gender == GeminiVoiceCatalog.VoiceGender.FEMALE,
                        sampleRate = stats.sampleRate,
                        firstAudioMs = stats.firstAudioMs,
                        totalMs = stats.totalMs,
                        audioDurationMs = stats.audioDurationMs,
                        transport = "gemini-${stats.modelId}",
                    )
                }
            }

            val playingTrack = track
            if (playingTrack != null && totalSamplesWritten > 0L && !released && synthesisToken == expectedToken) {
                waitForTrackDrain(playingTrack, totalSamplesWritten, trackSampleRate, expectedToken)
            }
        } catch (_: CancellationException) {
            // Interrupted cleanly by user / barge-in / agent switch.
        } catch (t: Throwable) {
            if (!released && synthesisToken == expectedToken) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Voice synthesis error"
                withContextMain { onError?.invoke(msg) }
            }
        } finally {
            activeConnection = null
            activePlaybackAgent = null
            OrbAudioBus.clearSpeaking()
            releaseTrackQuietly(track)
            if (activeAudioTrack === track) {
                activeAudioTrack = null
            }
            withContextMain { onSpeakingChanged?.invoke(false) }
        }
    }

    private fun writePcmSlicesToTrack(
        track: AudioTrack,
        samples: ShortArray,
        sampleRate: Int,
        expectedToken: Long,
    ): Int {
        val boosted = WavAudioCodec.boostSpeechPcm16(samples, gain = VoiceSpeakerOutput.pcmBoostGain(appContext))
        val sliceSize = (sampleRate / 25).coerceAtLeast(640) // ~40 ms frames for live visualizer updates
        var offset = 0
        var writtenSamples = 0
        while (offset < boosted.size && !released && synthesisToken == expectedToken) {
            val n = min(sliceSize, boosted.size - offset)
            val bands = CoreAudioAnalysis.bandsFromPcm16(boosted, offset, n, sampleRate)
            OrbAudioBus.publishSpeakingBands(bands)

            var writtenTotal = 0
            while (writtenTotal < n && !released && synthesisToken == expectedToken) {
                val w = runCatching { track.write(boosted, offset + writtenTotal, n - writtenTotal) }
                    .getOrDefault(-1)
                if (w <= 0) break
                writtenTotal += w
                writtenSamples += w
            }
            if (writtenTotal <= 0) break
            offset += n
        }
        return writtenSamples
    }

    private suspend fun waitForTrackDrain(
        track: AudioTrack,
        totalSamplesWritten: Long,
        sampleRate: Int,
        expectedToken: Long,
    ) {
        val sr = sampleRate.coerceAtLeast(8_000)
        val startNs = System.nanoTime()
        val maxWaitMs = ((totalSamplesWritten * 1000L) / sr).coerceIn(250L, 60_000L) + 500L
        while (!released && synthesisToken == expectedToken) {
            val head = runCatching { track.playbackHeadPosition.toLong() and 0xFFFF_FFFFL }
                .getOrDefault(totalSamplesWritten)
            if (head >= totalSamplesWritten) break
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            if (elapsedMs >= maxWaitMs) break
            delay(25L)
        }
    }

    private fun createStreamingTrack(sampleRate: Int, speed: Float, pitch: Float): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(sampleRate / 4 * 2)
        val attrs = VoiceSpeakerOutput.loudspeakerAttributes()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack(
            attrs,
            format,
            minBuf,
            AudioTrack.MODE_STREAM,
            AudioManager.AUDIO_SESSION_ID_GENERATE,
        )
        applyPlaybackParams(track, speed, pitch)
        activeLoudnessEnhancer = VoiceSpeakerOutput.routeToLoudspeaker(appContext, track)
        runCatching { track.play() }
        return track
    }

    private fun applyPlaybackParams(track: AudioTrack, speed: Float, pitch: Float) {
        runCatching {
            track.playbackParams = PlaybackParams()
                .setSpeed(speed.coerceIn(0.6f, 1.6f))
                .setPitch(pitch.coerceIn(0.6f, 1.6f))
        }
    }

    private fun withContextOrCallbackSpeaking(speaking: Boolean) {
        scope.launch(Dispatchers.Main) {
            if (!released) onSpeakingChanged?.invoke(speaking)
        }
    }

    private suspend fun withContextMain(block: () -> Unit) {
        withContext(Dispatchers.Main) { block() }
    }

    fun pauseOrStop() {
        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        released = true
        stopPlaybackOnly()
        scope.cancel()
        onSpeakingChanged = null
        onError = null
    }

    private fun stopPlaybackOnly() {
        synchronized(queueLock) {
            synthesisToken++
            activePlaybackAgent = null
            pendingQueue.clear()
            drainJob?.cancel()
            drainJob = null
        }
        val conn = activeConnection
        activeConnection = null
        if (conn != null) {
            scope.launch { runCatching { conn.disconnect() } }
        }
        OrbAudioBus.clearSpeaking()
        releaseTrackQuietly(activeAudioTrack)
        activeAudioTrack = null
    }

    private fun releaseTrackQuietly(track: AudioTrack?) {
        val enhancer = activeLoudnessEnhancer
        activeLoudnessEnhancer = null
        VoiceSpeakerOutput.release(enhancer)
        if (track == null) return
        runCatching { track.pause() }
        runCatching { track.flush() }
        runCatching { track.stop() }
        runCatching { track.release() }
    }
}

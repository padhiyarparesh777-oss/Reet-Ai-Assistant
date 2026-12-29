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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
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
    private val releaseExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tts-release").apply { isDaemon = true }
    }
    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<QueuedSpeech>()
    private var drainJob: Job? = null
    @Volatile
    private var synthesisToken = 0L

    /** Per-playback ownership of an AudioTrack and its LoudnessEnhancer; idempotently releasable. */
    private class ActivePlayback(
        val track: AudioTrack,
        val enhancer: LoudnessEnhancer?,
    ) {
        private val released = AtomicBoolean(false)

        fun release() {
            if (!released.compareAndSet(false, true)) return
            VoiceSpeakerOutput.release(enhancer)
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    @Volatile
    private var activePlayback: ActivePlayback? = null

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
                "VoxCPM2 server URL not configured. Set it under Settings -> Voice & Gemini Live -> Voice, Gemini Live & Speech -> long-press Advanced & custom server, or switch back to Gemini Live + 3.8 TTS.",
            )
            return false
        }
        if (request.engine == VoiceEngineMode.GEMINI_LIVE && request.geminiApiKey.isBlank()) {
            onError?.invoke(
                "Gemini API key missing for Voice. Add it in Settings -> AI Models & Memory -> AI providers & models.",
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

    private fun resolveGeminiKeys(supplied: String, dailyBudgetPerKey: Long): List<String> {
        com.reet.reetu2.ai.GeminiKeyPool.attach(appContext)
        val rawStored = runCatching { SecretsStore(appContext).get(SecretsStore.KEY_GEMINI) }.getOrDefault("").trim()
        val combinedPool = listOf(supplied.trim(), rawStored)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        return com.reet.reetu2.ai.GeminiKeyPool.orderedKeySlots(
            rawPool = combinedPool,
            presetKey = BuildConfig.PRESET_GEMINI_KEY.trim(),
            dailyBudgetPerKey = dailyBudgetPerKey,
        ).map { it.key }
    }

    private fun resolveGeminiKey(supplied: String): String =
        resolveGeminiKeys(supplied, com.reet.reetu2.ai.GeminiKeyPool.configuredBudgetPerKey)
            .firstOrNull()
            .orEmpty()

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
        var playback: ActivePlayback? = null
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

                fun releasePlayback(handle: ActivePlayback?) {
                    if (handle == null) return
                    if (activePlayback === handle) activePlayback = null
                    handle.release()
                }

                fun handlePcmChunk(pcmChunk: ShortArray, sr: Int) {
                    if (released || synthesisToken != expectedToken) return
                    if (playback == null || trackSampleRate != sr) {
                        if (playback != null && totalSamplesWritten > 0L) {
                            waitForTrackDrainBlocking(
                                playback!!.track,
                                totalSamplesWritten,
                                trackSampleRate,
                                expectedToken,
                            )
                            releasePlayback(playback)
                            totalSamplesWritten = 0L
                        }
                        val created = createStreamingTrack(sr, item.speed, item.pitch)
                        if (released || synthesisToken != expectedToken) {
                            created.release()
                            return
                        }
                        playback = created
                        activePlayback = created
                        trackSampleRate = sr
                    } else {
                        applyPlaybackParams(playback!!.track, item.speed, item.pitch)
                    }

                    if (!itemStartedPlaying) {
                        itemStartedPlaying = true
                        withContextOrCallbackSpeaking(true, expectedToken)
                    }
                    val t = playback!!.track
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
                        onRegisterCancelable = { conn ->
                            if (synthesisToken == expectedToken) activeConnection = conn
                        },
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
                    val candidateKeys = resolveGeminiKeys(
                        item.geminiApiKey,
                        com.reet.reetu2.ai.GeminiKeyPool.configuredBudgetPerKey,
                    )
                    if (candidateKeys.isEmpty()) {
                        throw IllegalStateException("Gemini API key missing for voice synthesis.")
                    }
                    var stats: GeminiTtsClient.SynthesisStats? = null
                    var lastErr: Throwable? = null
                    for ((idx, candidateKey) in candidateKeys.withIndex()) {
                        if (released || synthesisToken != expectedToken) break
                        try {
                            stats = GeminiTtsClient.synthesise(
                                apiKey = candidateKey,
                                text = item.text,
                                agentId = item.agentId,
                                voiceName = safeGeminiVoice.name,
                                modelId = item.geminiTtsModel,
                                languageHint = item.languageHint,
                                shouldStop = { released || synthesisToken != expectedToken },
                                onRegisterCancelable = { conn ->
                                    if (synthesisToken == expectedToken) activeConnection = conn
                                },
                                onPcmChunk = ::handlePcmChunk,
                            )
                            break
                        } catch (c: CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            lastErr = t
                            val errMsg = t.message.orEmpty()
                            if (com.reet.reetu2.ai.GeminiKeyPool.isQuotaFailure(errMsg)) {
                                com.reet.reetu2.ai.GeminiKeyPool.markQuotaExhausted(candidateKey, errMsg)
                            }
                            if (itemStartedPlaying || idx == candidateKeys.lastIndex) {
                                throw t
                            }
                        }
                    }
                    val resolvedStats = stats ?: throw (lastErr ?: IllegalStateException("Gemini TTS failed"))
                    lastMetrics = VoiceMetrics(
                        voiceId = safeGeminiVoice.name,
                        isFemale = safeGeminiVoice.gender == GeminiVoiceCatalog.VoiceGender.FEMALE,
                        sampleRate = resolvedStats.sampleRate,
                        firstAudioMs = resolvedStats.firstAudioMs,
                        totalMs = resolvedStats.totalMs,
                        audioDurationMs = resolvedStats.audioDurationMs,
                        transport = "gemini-${resolvedStats.modelId}",
                    )
                }
            }

            val playing = playback
            if (playing != null && totalSamplesWritten > 0L && !released && synthesisToken == expectedToken) {
                waitForTrackDrain(playing.track, totalSamplesWritten, trackSampleRate, expectedToken)
            }
        } catch (_: CancellationException) {
            // Interrupted cleanly by user / barge-in / agent switch.
        } catch (t: Throwable) {
            if (!released && synthesisToken == expectedToken) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Voice synthesis error"
                withContextMain { onError?.invoke(msg) }
            }
        } finally {
            val isCurrentToken = synthesisToken == expectedToken
            // A cancelled/older playback always releases its own track, but must never
            // clobber the global state of a newer utterance that already started.
            val finished = playback
            if (activePlayback === finished) activePlayback = null
            finished?.release()
            if (isCurrentToken) {
                activeConnection = null
                activePlaybackAgent = null
                OrbAudioBus.clearSpeaking()
                runCatching {
                    withContextMain {
                        if (synthesisToken == expectedToken) onSpeakingChanged?.invoke(false)
                    }
                }
            }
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

    /** Blocking drain used only from PCM callback before replacing a sample-rate track. */
    private fun waitForTrackDrainBlocking(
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
            try {
                Thread.sleep(25L)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    private fun createStreamingTrack(sampleRate: Int, speed: Float, pitch: Float): ActivePlayback {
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
        val enhancer = VoiceSpeakerOutput.routeToLoudspeaker(appContext, track)
        runCatching { track.play() }
        return ActivePlayback(track = track, enhancer = enhancer)
    }

    private fun applyPlaybackParams(track: AudioTrack, speed: Float, pitch: Float) {
        runCatching {
            track.playbackParams = PlaybackParams()
                .setSpeed(speed.coerceIn(0.6f, 1.6f))
                .setPitch(pitch.coerceIn(0.6f, 1.6f))
        }
    }

    private fun withContextOrCallbackSpeaking(speaking: Boolean, expectedToken: Long) {
        scope.launch(Dispatchers.Main) {
            if (!released && synthesisToken == expectedToken) onSpeakingChanged?.invoke(speaking)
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
        releaseExecutor.shutdown()
        onSpeakingChanged = null
        onError = null
    }

    private fun stopPlaybackOnly() {
        var oldPlayback: ActivePlayback? = null
        var conn: HttpURLConnection? = null
        synchronized(queueLock) {
            synthesisToken++
            activePlaybackAgent = null
            pendingQueue.clear()
            drainJob?.cancel()
            drainJob = null
            oldPlayback = activePlayback
            activePlayback = null
            conn = activeConnection
            activeConnection = null
        }
        if (conn != null) {
            releaseAsync { runCatching { conn.disconnect() } }
        }
        if (oldPlayback != null) {
            releaseAsync { oldPlayback.release() }
        }
        OrbAudioBus.clearSpeaking()
    }

    /** Never rejects after [shutdown] or on executor shutdown; releases inline as a last resort. */
    private fun releaseAsync(block: () -> Unit) {
        if (released || releaseExecutor.isShutdown) {
            runCatching(block)
            return
        }
        try {
            releaseExecutor.execute { runCatching(block) }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            runCatching(block)
        }
    }
}

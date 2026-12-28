package com.reet.reetu2.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.audio.CoreAudioAnalysis
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.ArrayDeque
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Process-wide singleton keeping Mithi v1 Edge models, native eSpeak-NG phonemizer,
 * and Chaquopy front-end warm across screens, agents, and services so subsequent speech
 * requests never incur cold model reload latency.
 */
object MithiVoiceRuntime {

    data class LoadedRuntime(
        val paths: MithiAssetManager.MithiRuntimePaths,
        val frontend: MithiFrontend,
        val engine: MithiOnnxEngine,
    )

    private val loadLock = Mutex()

    @Volatile
    private var cachedRuntime: LoadedRuntime? = null

    suspend fun getOrLoad(context: Context, warmEnglish: Boolean = false): LoadedRuntime {
        cachedRuntime?.let { existing ->
            if (warmEnglish) {
                withContext(Dispatchers.IO) {
                    runCatching { existing.frontend.warmUp(englishToo = true) }
                }
            }
            return existing
        }
        return loadLock.withLock {
            cachedRuntime?.let { existing ->
                if (warmEnglish) {
                    withContext(Dispatchers.IO) {
                        runCatching { existing.frontend.warmUp(englishToo = true) }
                    }
                }
                return@withLock existing
            }
            withContext(Dispatchers.IO) {
                val appContext = context.applicationContext
                val paths = MithiAssetManager.ensureExtracted(appContext)
                val frontend = ChaquopyMithiFrontend(appContext, paths)
                frontend.warmUp(englishToo = warmEnglish)
                val engine = MithiOnnxEngine.load(paths.rootDir)
                LoadedRuntime(paths, frontend, engine).also { cachedRuntime = it }
            }
        }
    }
}

/**
 * Centralized exclusive voice synthesis service:
 * AI Response -> Text Processing -> Mithi v1 Edge (Frontend + ONNX) -> AudioTrack (24 kHz Mono) + OrbAudioBus.
 *
 * Enforces strict per-agent gender isolation: REET AI always uses a female Mithi voice
 * and JARVIS AI always uses a male Mithi voice.
 */
class TtsPlayer(context: Context) {

    var onSpeakingChanged: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    data class VoiceMetrics(
        val voiceId: String,
        val gender: MithiVoiceCatalog.VoiceGender,
        val lang: String,
        val firstAudioMs: Long,
        val totalSynthesisMs: Long,
        val audioDurationMs: Long,
    )

    @Volatile
    var lastMetrics: VoiceMetrics? = null
        private set

    private data class QueuedSpeech(
        val agentId: AgentId,
        val voice: MithiVoiceCatalog.MithiVoiceSpec,
        val lang: String,
        val speed: Float,
        val pitchShiftSemitones: Float,
        val text: String,
        val piecesDeferred: CompletableDeferred<List<MithiPiece>>,
    )

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<QueuedSpeech>()
    private var drainJob: Job? = null
    private var synthesisToken = 0L

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    @Volatile
    private var released = false

    @Volatile
    private var activePlaybackAgent: AgentId? = null

    fun warmUp(includeEnglish: Boolean = false) {
        if (released) return
        scope.launch {
            runCatching { MithiVoiceRuntime.getOrLoad(appContext, warmEnglish = includeEnglish) }
        }
    }

    /** Starts speaking a new utterance immediately, interrupting any active playback cleanly. */
    fun speak(text: String, settings: AppSettings): Boolean {
        if (released) return false
        val eff = AgentConfigPolicy.effectiveSettings(settings)
        if (!eff.voiceEnabled) {
            pauseOrStop()
            return false
        }
        val clean = MithiTextProcessor.prepareSpeechText(text)
        if (clean.isBlank()) return false

        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)

        val request = buildQueuedSpeech(clean, eff)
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

    /** Enqueues follow-up sentences onto the active speaking turn without interrupting first chunk. */
    fun enqueueNext(text: String, settings: AppSettings): Boolean {
        if (released) return false
        val eff = AgentConfigPolicy.effectiveSettings(settings)
        if (!eff.voiceEnabled) return false
        val clean = MithiTextProcessor.prepareSpeechText(text)
        if (clean.isBlank()) return false

        val agent = AgentConfigPolicy.activeAgent(eff)
        val shouldReplacePlayback: Boolean
        synchronized(queueLock) {
            val playingAgent = activePlaybackAgent
            shouldReplacePlayback = (drainJob?.isActive != true && pendingQueue.isEmpty()) ||
                (playingAgent != null && playingAgent != agent)
            if (!shouldReplacePlayback) {
                pendingQueue.addLast(buildQueuedSpeech(clean, eff))
                return true
            }
        }
        return speak(clean, eff)
    }

    private fun buildQueuedSpeech(clean: String, eff: AppSettings): QueuedSpeech {
        val agent = AgentConfigPolicy.activeAgent(eff)
        val enforcedVoice = MithiVoiceCatalog.enforceVoiceForAgent(agent, eff.mithiVoiceId)
        val lang = MithiVoiceCatalog.resolveLanguageCode(eff.speechLanguage, clean)
        val speed = eff.voiceSpeed.coerceIn(0.6f, 1.6f)
        val pitchShift = MithiVoiceCatalog.pitchShiftSemitones(eff.voicePitch)
        val deferred = CompletableDeferred<List<MithiPiece>>()

        scope.launch {
            try {
                val needsEnglish = lang == "en" || clean.any { it in 'A'..'Z' || it in 'a'..'z' }
                val runtime = MithiVoiceRuntime.getOrLoad(appContext, warmEnglish = needsEnglish)
                val pieces = runtime.frontend.processPieces(
                    clean,
                    lang,
                    runtime.engine.meta.maxPhonemesPerPiece,
                )
                deferred.complete(pieces)
            } catch (t: Throwable) {
                deferred.completeExceptionally(t)
            }
        }

        return QueuedSpeech(
            agentId = agent,
            voice = enforcedVoice,
            lang = lang,
            speed = speed,
            pitchShiftSemitones = pitchShift,
            text = clean,
            piecesDeferred = deferred,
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
        val sampleRate = MithiVoiceCatalog.SAMPLE_RATE
        val silenceGap = ShortArray((sampleRate * 0.14f).toInt())
        var totalSamplesWritten = 0L

        try {
            val runtime = MithiVoiceRuntime.getOrLoad(appContext)
            var isFirstPieceOverall = true

            while (true) {
                val item: QueuedSpeech? = synchronized(queueLock) {
                    if (released || synthesisToken != expectedToken) null
                    else if (pendingQueue.isEmpty()) null
                    else pendingQueue.removeFirst()
                }
                if (item == null) break

                // Guard against personality mismatch mid-queue.
                val safeVoice = MithiVoiceCatalog.enforceVoiceForAgent(item.agentId, item.voice.id)
                val pieces = item.piecesDeferred.await()
                if (released || synthesisToken != expectedToken) break
                if (pieces.isEmpty()) continue

                if (track == null) {
                    track = createStreamingTrack(sampleRate)
                    activeAudioTrack = track
                }

                for (pIndex in pieces.indices) {
                    if (released || synthesisToken != expectedToken) break
                    val piece = pieces[pIndex]
                    if (!isFirstPieceOverall || pIndex > 0) {
                        totalSamplesWritten += writeGapSilence(track, silenceGap, expectedToken)
                    }
                    isFirstPieceOverall = false

                    var pieceStartedPlaying = false
                    val metrics = runtime.engine.synthesizePieceStreaming(
                        piece = piece,
                        lang = item.lang,
                        voiceId = safeVoice.id,
                        speed = item.speed,
                        pitchShiftSemitones = item.pitchShiftSemitones,
                        shouldStop = { released || synthesisToken != expectedToken },
                        onPcmChunk = { floatChunk ->
                            if (released || synthesisToken != expectedToken) return@synthesizePieceStreaming
                            if (!pieceStartedPlaying) {
                                pieceStartedPlaying = true
                                withContextOrCallbackSpeaking(true)
                            }
                            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                                runCatching { track.play() }
                            }
                            totalSamplesWritten += streamFloatFramesToTrack(track, floatChunk, sampleRate, expectedToken)
                        },
                    )
                    lastMetrics = VoiceMetrics(
                        voiceId = safeVoice.id,
                        gender = safeVoice.gender,
                        lang = item.lang,
                        firstAudioMs = metrics.firstAudioMs,
                        totalSynthesisMs = metrics.totalSynthesisMs,
                        audioDurationMs = metrics.audioDurationMs,
                    )
                }
            }

            // Wait cleanly for buffered PCM tail to finish playing out of AudioFlinger
            // unless interrupted by pauseOrStop() / new speak().
            val playingTrack = track
            if (playingTrack != null && totalSamplesWritten > 0L && !released && synthesisToken == expectedToken) {
                waitForTrackDrain(playingTrack, totalSamplesWritten, sampleRate, expectedToken)
            }
        } catch (_: CancellationException) {
            // Interrupted cleanly by user / barge-in / agent switch.
        } catch (t: Throwable) {
            if (!released && synthesisToken == expectedToken) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Mithi v1 Edge synthesis error"
                withContextMain { onError?.invoke("Mithi voice error: $msg") }
            }
        } finally {
            activePlaybackAgent = null
            OrbAudioBus.clearSpeaking()
            releaseTrackQuietly(track)
            if (activeAudioTrack === track) {
                activeAudioTrack = null
            }
            withContextMain { onSpeakingChanged?.invoke(false) }
        }
    }

    private fun writeGapSilence(track: AudioTrack, gap: ShortArray, expectedToken: Long): Int {
        if (released || synthesisToken != expectedToken || gap.isEmpty()) return 0
        OrbAudioBus.clearSpeaking()
        var offset = 0
        while (offset < gap.size && !released && synthesisToken == expectedToken) {
            val step = min(960, gap.size - offset)
            val written = track.write(gap, offset, step)
            if (written <= 0) break
            offset += written
        }
        return offset
    }

    private fun streamFloatFramesToTrack(
        track: AudioTrack,
        samples: FloatArray,
        sampleRate: Int,
        expectedToken: Long,
    ): Int {
        val frameSize = 960 // 40 ms @ 24 kHz for fluid UI visualizer updates
        val pcm16 = ShortArray(frameSize)
        var offset = 0
        while (offset < samples.size && !released && synthesisToken == expectedToken) {
            val n = min(frameSize, samples.size - offset)
            for (i in 0 until n) {
                val clamped = samples[offset + i].coerceIn(-1f, 1f)
                pcm16[i] = (clamped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            }
            val bands = CoreAudioAnalysis.bandsFromPcmFloat(samples, offset, n, sampleRate)
            OrbAudioBus.publishSpeakingBands(bands)

            var writtenTotal = 0
            while (writtenTotal < n && !released && synthesisToken == expectedToken) {
                val w = track.write(pcm16, writtenTotal, n - writtenTotal)
                if (w <= 0) break
                writtenTotal += w
            }
            offset += n
        }
        return offset
    }

    private suspend fun waitForTrackDrain(
        track: AudioTrack,
        totalSamplesWritten: Long,
        sampleRate: Int,
        expectedToken: Long,
    ) {
        val startNs = System.nanoTime()
        val maxWaitMs = ((totalSamplesWritten * 1000L) / sampleRate).coerceIn(250L, 60_000L) + 450L
        while (!released && synthesisToken == expectedToken) {
            val head = runCatching { track.playbackHeadPosition.toLong() and 0xFFFF_FFFFL }.getOrDefault(totalSamplesWritten)
            if (head >= totalSamplesWritten) break
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            if (elapsedMs >= maxWaitMs) break
            kotlinx.coroutines.delay(25L)
        }
    }

    private fun createStreamingTrack(sampleRate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(sampleRate / 4 * 2) // at least 250 ms buffer for glitch-free streaming
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        return AudioTrack(
            attrs,
            format,
            minBuf,
            AudioTrack.MODE_STREAM,
            android.media.AudioManager.AUDIO_SESSION_ID_GENERATE,
        ).apply {
            runCatching { play() }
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
        OrbAudioBus.clearSpeaking()
        releaseTrackQuietly(activeAudioTrack)
        activeAudioTrack = null
    }

    private fun releaseTrackQuietly(track: AudioTrack?) {
        if (track == null) return
        runCatching { track.pause() }
        runCatching { track.flush() }
        runCatching { track.stop() }
        runCatching { track.release() }
    }
}

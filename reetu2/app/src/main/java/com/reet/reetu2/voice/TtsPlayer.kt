package com.reet.reetu2.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.Visualizer
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.TtsProviderType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/**
 * Low-latency online neural voice playback for REET AI & JARVIS AI:
 * - Free Neural Voice (Direct Edge WS primary ~0.35-1.2s + HF Space fallback, zero key)
 * - ElevenLabs Multilingual v2 / Fish Audio when user supplies a key
 *
 * Android's built-in TextToSpeech engine (`android.speech.tts.TextToSpeech`) is NEVER used.
 * Supports pipelined sentence prefetching via [enqueueNext] so sentence N+1 synthesizes
 * concurrently while sentence N plays cleanly without mid-reply silence gaps.
 */
class TtsPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Volatile
    private var released = false

    @Volatile
    private var playbackToken = 0

    @Volatile
    private var synthesisToken = 0
    private var playbackDriverJob: Job? = null
    private val pendingQueue = ArrayDeque<Deferred<SynthesizedSpeech>>()
    private var queueDrainActive = false
    private var mediaPlayer: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private var currentAudioFile: File? = null

    var onSpeakingChanged: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    /** Pre-warms the Edge Neural WebSocket connection in the background while mic listens. */
    fun warmUp() {
        if (!released) {
            EdgeDirectTtsClient.warmUpAsync()
        }
    }

    /** Returns true when background synthesis actually started for [text] (interrupts prior playback). */
    fun speak(
        text: String,
        settings: AppSettings,
        elevenLabsKey: String = "",
        fishAudioKey: String = "",
    ): Boolean {
        if (released) return false
        if (!settings.voiceEnabled) {
            pauseOrStop()
            return false
        }
        val clean = NeuralTtsUtils.prepareSpeechText(text)
        if (clean.isBlank()) return false
        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)

        val token = ++synthesisToken
        val deferred = startChunkSynthesis(clean, settings, elevenLabsKey, fishAudioKey)
        pendingQueue.addLast(deferred)
        startQueueDrainIfIdle(token)
        return true
    }

    /**
     * Appends a follow-up sentence to the currently speaking/synthesizing turn and prefetches its
     * audio immediately so it plays seamlessly right after the active chunk finishes.
     */
    fun enqueueNext(
        text: String,
        settings: AppSettings,
        elevenLabsKey: String = "",
        fishAudioKey: String = "",
    ): Boolean {
        if (released || !settings.voiceEnabled) return false
        val clean = NeuralTtsUtils.prepareSpeechText(text)
        if (clean.isBlank()) return false
        val token = synthesisToken
        if (token == 0 || (!queueDrainActive && mediaPlayer == null)) {
            return speak(text, settings, elevenLabsKey, fishAudioKey)
        }
        if (pendingQueue.size >= 4) return false
        pendingQueue.addLast(startChunkSynthesis(clean, settings, elevenLabsKey, fishAudioKey))
        return true
    }

    private fun startChunkSynthesis(
        clean: String,
        settings: AppSettings,
        elevenLabsKey: String,
        fishAudioKey: String,
    ): Deferred<SynthesizedSpeech> = scope.async(Dispatchers.IO) {
        synthesizeWithFallback(clean, settings, elevenLabsKey, fishAudioKey)
    }

    private fun startQueueDrainIfIdle(token: Int) {
        if (queueDrainActive || token != synthesisToken) return
        queueDrainActive = true
        playbackDriverJob = scope.launch {
            val nextItem = pendingQueue.removeFirstOrNull()
            if (nextItem == null) {
                queueDrainActive = false
                if (token == synthesisToken && mediaPlayer == null) {
                    onSpeakingChanged?.invoke(false)
                }
                return@launch
            }
            val result = runCatching { nextItem.await() }
            if (token != synthesisToken || released) {
                result.getOrNull()?.let { runCatching { it.file.delete() } }
                return@launch
            }
            result.fold(
                onSuccess = { speech ->
                    if (token != synthesisToken || released) {
                        runCatching { speech.file.delete() }
                        return@fold
                    }
                    playMp3File(
                        file = speech.file,
                        speed = if (speech.provider == TtsProviderType.EDGE_FREE) 1.0f else speech.voiceSpeed,
                        pitch = if (speech.nativeProsodyApplied) 1.0f else speech.voicePitch,
                        sessionToken = token,
                    )
                },
                onFailure = { error ->
                    queueDrainActive = false
                    clearPendingQueue(error = true)
                    if (token != synthesisToken || error is CancellationException) return@fold
                    OrbAudioBus.clearSpeaking()
                    onSpeakingChanged?.invoke(false)
                    onError?.invoke(NeuralTtsUtils.friendlyTtsError(error))
                },
            )
        }
    }

    fun pauseOrStop() {
        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        released = true
        stopPlaybackOnly()
        scope.cancel()
    }

    private data class SynthesizedSpeech(
        val file: File,
        val provider: TtsProviderType,
        val nativeProsodyApplied: Boolean,
        val voiceSpeed: Float,
        val voicePitch: Float,
    )

    private suspend fun synthesizeWithFallback(
        text: String,
        settings: AppSettings,
        elevenLabsKey: String,
        fishAudioKey: String,
    ): SynthesizedSpeech {
        val primary = settings.ttsProvider
        if (primary == TtsProviderType.FISH_AUDIO && fishAudioKey.isBlank()) {
            throw IllegalStateException("Add your Fish Audio API key in Settings → Voice, or switch to Free Pro Female Voice.")
        }
        val providers = listOf(primary) + NeuralTtsUtils.fallbackProviders(
            primary = primary,
            hasElevenLabsKey = elevenLabsKey.isNotBlank(),
        )
        var combinedErrors = ""
        var lastError: Exception? = null
        for (provider in providers) {
            try {
                val res = NeuralTtsClient.synthesizeToMp3Result(
                    cacheDir = appContext.cacheDir,
                    text = text,
                    settings = settings.copy(ttsProvider = provider),
                    elevenLabsKey = elevenLabsKey,
                    fishAudioKey = fishAudioKey,
                )
                return SynthesizedSpeech(
                    file = res.file,
                    provider = provider,
                    nativeProsodyApplied = res.nativeProsodyApplied,
                    voiceSpeed = settings.voiceSpeed,
                    voicePitch = settings.voicePitch,
                )
            } catch (c: CancellationException) {
                throw c
            } catch (error: Exception) {
                lastError = error
                val message = error.message.orEmpty().trim()
                combinedErrors = if (combinedErrors.isBlank()) message else "$combinedErrors | $message"
            }
        }
        throw IllegalStateException(combinedErrors.ifBlank { "Voice synthesis failed." }, lastError)
    }

    private fun clearPendingQueue(error: Boolean = false) {
        val items = pendingQueue.toList()
        pendingQueue.clear()
        items.forEach { d ->
            d.invokeOnCompletion { throwable ->
                if (throwable == null) {
                    runCatching { d.getCompleted().file.delete() }
                }
            }
            if (!error || !d.isCompleted) d.cancel()
        }
    }

    private fun stopPlaybackOnly() {
        synthesisToken++
        playbackToken++
        queueDrainActive = false
        playbackDriverJob?.cancel()
        playbackDriverJob = null
        clearPendingQueue()
        releaseMediaPlayer()
    }

    private fun releaseMediaPlayer() {
        releaseVisualizer()
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { currentAudioFile?.delete() }
        currentAudioFile = null
        OrbAudioBus.clearSpeaking()
    }

    private fun releaseVisualizer() {
        val current = visualizer
        visualizer = null
        runCatching { current?.setEnabled(false) }
        runCatching { current?.release() }
    }

    private fun startVisualizer(player: MediaPlayer, token: Int) {
        releaseVisualizer()
        val sessionId = runCatching { player.audioSessionId }.getOrDefault(0)
        if (sessionId == 0) {
            OrbAudioBus.clearSpeaking()
            return
        }
        val created = runCatching {
            val v = Visualizer(sessionId)
            val range = Visualizer.getCaptureSizeRange()
            val captureSize = if (range != null && range.isNotEmpty() && range[range.size - 1] > 0) {
                range[range.size - 1]
            } else {
                1024
            }
            runCatching { v.setCaptureSize(captureSize) }
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (token != playbackToken || released) return
                        OrbAudioBus.publishSpeakingWaveform(waveform)
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (token != playbackToken || released) return
                        OrbAudioBus.publishSpeakingFft(fft, samplingRate)
                    }
                },
                Visualizer.getMaxCaptureRate() / 2,
                true,
                true,
            )
            v.setEnabled(true)
            v
        }.getOrNull()
        visualizer = created
        if (created == null) {
            OrbAudioBus.clearSpeaking()
        }
    }

    private fun playMp3File(
        file: File,
        speed: Float,
        pitch: Float,
        sessionToken: Int,
    ) {
        if (released || sessionToken != synthesisToken) {
            runCatching { file.delete() }
            return
        }
        releaseMediaPlayer()
        currentAudioFile = file
        val token = ++playbackToken
        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .build(),
                )
                setDataSource(file.absolutePath)
                setOnPreparedListener { mp ->
                    if (token != playbackToken || sessionToken != synthesisToken) return@setOnPreparedListener
                    val needCustomParams = kotlin.math.abs(speed - 1.0f) > 0.02f ||
                        kotlin.math.abs(pitch - 1.0f) > 0.02f
                    if (needCustomParams) {
                        runCatching {
                            mp.playbackParams = mp.playbackParams
                                .setSpeed(speed.coerceIn(0.6f, 1.6f))
                                .setPitch(pitch.coerceIn(0.6f, 1.6f))
                        }
                    }
                    val started = runCatching { mp.start() }.isSuccess
                    if (!started) {
                        if (token == playbackToken) {
                            playbackToken++
                            queueDrainActive = false
                            releaseMediaPlayer()
                            clearPendingQueue()
                            onSpeakingChanged?.invoke(false)
                            onError?.invoke("Voice audio play nahi hua. Dobara try karo.")
                        }
                        return@setOnPreparedListener
                    }
                    if (token == playbackToken) {
                        startVisualizer(mp, token)
                        onSpeakingChanged?.invoke(true)
                    }
                }
                setOnCompletionListener {
                    if (token != playbackToken || sessionToken != synthesisToken) return@setOnCompletionListener
                    playbackToken++
                    releaseMediaPlayer()
                    queueDrainActive = false
                    if (pendingQueue.isNotEmpty()) {
                        startQueueDrainIfIdle(sessionToken)
                    } else {
                        onSpeakingChanged?.invoke(false)
                    }
                }
                setOnErrorListener { _, _, _ ->
                    if (token == playbackToken && sessionToken == synthesisToken) {
                        playbackToken++
                        queueDrainActive = false
                        releaseMediaPlayer()
                        clearPendingQueue()
                        onSpeakingChanged?.invoke(false)
                        onError?.invoke("Voice audio play nahi hua. Dobara try karo.")
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        }.onFailure { err ->
            if (token == playbackToken && sessionToken == synthesisToken) {
                playbackToken++
                queueDrainActive = false
                releaseMediaPlayer()
                clearPendingQueue()
                onSpeakingChanged?.invoke(false)
                onError?.invoke("Voice audio play nahi hua: ${err.message ?: "error"}")
            }
        }
    }
}

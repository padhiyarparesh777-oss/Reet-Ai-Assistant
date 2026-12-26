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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/**
 * Online neural female voice playback for Reetu2.0:
 * - Free Girl Voice (Hindi + English female via Edge neural TTS, no key required)
 * - ElevenLabs Multilingual v2 female voices (preset or user key)
 *
 * Android's built-in TextToSpeech engine is intentionally never used. If the free
 * voice service fails and an ElevenLabs key is available, Reetu retries once with
 * ElevenLabs before reporting an honest error.
 *
 * `onSpeakingChanged(true)` is only emitted once audio playback actually starts,
 * never while remote synthesis is still in flight.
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
    private var synthesisJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private var currentAudioFile: File? = null

    var onSpeakingChanged: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    /** Returns true when background synthesis actually started for [text]. */
    fun speak(text: String, settings: AppSettings, elevenLabsKey: String = ""): Boolean {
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
        synthesisJob = scope.launch {
            val result = runCatching {
                synthesizeWithFallback(clean, settings, elevenLabsKey)
            }
            if (token != synthesisToken) return@launch
            result.fold(
                onSuccess = { mp3File ->
                    if (token != synthesisToken) {
                        runCatching { mp3File.delete() }
                        return@launch
                    }
                    playMp3File(
                        file = mp3File,
                        // EDGE_FREE already encodes voiceSpeed server-side via ratePercent.
                        speed = if (settings.ttsProvider == TtsProviderType.EDGE_FREE) 1.0f else settings.voiceSpeed,
                        pitch = settings.voicePitch,
                    )
                },
                onFailure = { error ->
                    if (token != synthesisToken) return@fold
                    if (error is CancellationException) return@fold
                    OrbAudioBus.clearSpeaking()
                    onSpeakingChanged?.invoke(false)
                    onError?.invoke(friendlySynthesisError(error))
                },
            )
        }
        return true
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

    private suspend fun synthesizeWithFallback(
        text: String,
        settings: AppSettings,
        elevenLabsKey: String,
    ): File {
        return try {
            NeuralTtsClient.synthesizeToMp3File(appContext.cacheDir, text, settings, elevenLabsKey)
        } catch (c: CancellationException) {
            throw c
        } catch (primary: Exception) {
            if (settings.ttsProvider == TtsProviderType.EDGE_FREE && elevenLabsKey.isNotBlank()) {
                try {
                    NeuralTtsClient.synthesizeToMp3File(
                        cacheDir = appContext.cacheDir,
                        text = text,
                        settings = settings.copy(ttsProvider = TtsProviderType.ELEVENLABS),
                        elevenLabsKey = elevenLabsKey,
                    )
                } catch (c: CancellationException) {
                    throw c
                } catch (fallback: Exception) {
                    throw IllegalStateException(
                        "${primary.message.orEmpty()} | ${fallback.message.orEmpty()}",
                        fallback,
                    )
                }
            } else {
                throw primary
            }
        }
    }

    private fun stopPlaybackOnly() {
        synthesisToken++
        playbackToken++
        synthesisJob?.cancel()
        synthesisJob = null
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

    private fun playMp3File(file: File, speed: Float, pitch: Float) {
        if (released) {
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
                    if (token != playbackToken) return@setOnPreparedListener
                    runCatching {
                        mp.playbackParams = mp.playbackParams
                            .setSpeed(speed.coerceIn(0.6f, 1.6f))
                            .setPitch(pitch.coerceIn(0.6f, 1.6f))
                    }
                    val started = runCatching { mp.start() }.isSuccess
                    if (!started) {
                        if (token == playbackToken) {
                            playbackToken++
                            releaseMediaPlayer()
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
                    if (token != playbackToken) return@setOnCompletionListener
                    playbackToken++
                    releaseMediaPlayer()
                    onSpeakingChanged?.invoke(false)
                }
                setOnErrorListener { _, _, _ ->
                    if (token == playbackToken) {
                        playbackToken++
                        releaseMediaPlayer()
                        onSpeakingChanged?.invoke(false)
                        onError?.invoke("Voice audio play nahi hua. Dobara try karo.")
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        }.onFailure { err ->
            if (token == playbackToken) {
                playbackToken++
                releaseMediaPlayer()
                onSpeakingChanged?.invoke(false)
                onError?.invoke("Voice audio play nahi hua: ${err.message ?: "error"}")
            }
        }
    }

    private fun friendlySynthesisError(error: Throwable): String {
        val raw = error.message?.trim().orEmpty()
        return when {
            raw.startsWith("Add your ElevenLabs") -> raw
            raw.contains("ElevenLabs", ignoreCase = true) && !raw.contains("Free Girl Voice", ignoreCase = true) -> raw
            raw.contains("Free Girl Voice", ignoreCase = true) ||
                raw.contains("Audio download", ignoreCase = true) ||
                raw.contains("Empty MP3", ignoreCase = true) ||
                raw.contains("Free Neural", ignoreCase = true) ->
                "Free Girl Voice abhi online nahi hai — internet check karo ya Settings → Voice me ElevenLabs voice chuno."
            else -> "Voice audio nahi mila — internet check karo ya Settings → Voice me doosri female voice chuno."
        }
    }
}

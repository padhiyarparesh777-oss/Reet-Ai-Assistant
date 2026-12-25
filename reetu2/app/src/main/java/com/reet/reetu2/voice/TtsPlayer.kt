package com.reet.reetu2.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Unified voice playback for Reetu2.0:
 * - Free Neural Hindi+English voice (Swara / Neerja via Edge-TTS Gradio; falls back to Device TTS on failure)
 * - ElevenLabs Multilingual v2 female voices (with user API key)
 * - Offline Android TextToSpeech fallback
 *
 * `onSpeakingChanged(true)` is only emitted once audio playback / device utterance actually starts,
 * never while remote synthesis is still in flight.
 */
class TtsPlayer(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val engine: TextToSpeech = TextToSpeech(appContext, this)
    private val utteranceSeq = AtomicInteger(0)

    @Volatile
    private var ready = false
    @Volatile
    private var initFailed = false
    @Volatile
    private var shutdown = false
    @Volatile
    private var activeUtteranceId: String? = null
    @Volatile
    private var playbackToken = 0
    @Volatile
    private var synthesisToken = 0
    private var engineListenerSet = false
    private var pendingDeviceSpeak: Triple<String, Float, String>? = null
    private var synthesisJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var currentAudioFile: File? = null

    private val initTimeoutRunnable = Runnable {
        if (!shutdown && !ready && !initFailed) {
            initFailed = true
            val hadPending = pendingDeviceSpeak != null
            pendingDeviceSpeak = null
            if (hadPending) {
                onSpeakingChanged?.invoke(false)
                onError?.invoke("Device text-to-speech engine is unavailable.")
            }
        }
    }

    init {
        mainHandler.postDelayed(initTimeoutRunnable, INIT_TIMEOUT_MS)
    }

    var onSpeakingChanged: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    override fun onInit(status: Int) {
        mainHandler.post {
            mainHandler.removeCallbacks(initTimeoutRunnable)
            if (shutdown) return@post
            if (status != TextToSpeech.SUCCESS) {
                ready = false
                initFailed = true
                val hadPending = pendingDeviceSpeak != null
                pendingDeviceSpeak = null
                if (hadPending) {
                    onSpeakingChanged?.invoke(false)
                    onError?.invoke("Device text-to-speech engine is unavailable.")
                }
                return@post
            }
            ready = true
            initFailed = false
            if (!engineListenerSet) {
                engineListenerSet = true
                runCatching {
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post {
                                if (utteranceId.isNullOrEmpty() || utteranceId != activeUtteranceId) return@post
                                onSpeakingChanged?.invoke(true)
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            finishUtterance(utteranceId)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            finishUtterance(utteranceId)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            finishUtterance(utteranceId)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            finishUtterance(utteranceId)
                        }
                    })
                }
            }
            val pending = pendingDeviceSpeak
            pendingDeviceSpeak = null
            if (pending != null) {
                speakDevice(pending.first, pending.second, pending.third)
            }
        }
    }

    private fun finishUtterance(utteranceId: String?) {
        mainHandler.post {
            if (utteranceId.isNullOrEmpty() || utteranceId != activeUtteranceId) return@post
            activeUtteranceId = null
            onSpeakingChanged?.invoke(false)
        }
    }

    fun speak(text: String, settings: AppSettings, elevenLabsKey: String = "") {
        val clean = NeuralTtsUtils.prepareSpeechText(text)
        if (clean.isBlank()) return
        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)

        if (settings.ttsProvider == TtsProviderType.DEVICE) {
            speakDeviceQueued(clean, settings.voiceSpeed, settings.speechLanguage)
            return
        }

        val allowDeviceFallback = settings.ttsProvider == TtsProviderType.EDGE_FREE
        val token = ++synthesisToken
        synthesisJob = scope.launch {
            val result = runCatching {
                NeuralTtsClient.synthesizeToMp3File(appContext.cacheDir, clean, settings, elevenLabsKey)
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
                        speed = settings.voiceSpeed,
                        onFallbackToDevice = if (allowDeviceFallback) {
                            { speakDeviceQueued(clean, settings.voiceSpeed, settings.speechLanguage) }
                        } else {
                            null
                        },
                    )
                },
                onFailure = { error ->
                    if (token != synthesisToken) return@fold
                    if (error is CancellationException) return@fold
                    if (!allowDeviceFallback) {
                        onError?.invoke(error.message ?: "ElevenLabs synthesis failed.")
                    } else {
                        // Offline / busy fallback so Free Neural voice gracefully uses local Hindi+English TTS.
                        speakDeviceQueued(clean, settings.voiceSpeed, settings.speechLanguage)
                    }
                },
            )
        }
    }

    fun speak(text: String, speed: Float = 1.0f, languageTag: String = "en-IN") {
        val clean = NeuralTtsUtils.prepareSpeechText(text)
        if (clean.isBlank()) return
        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)
        speakDeviceQueued(clean, speed, languageTag)
    }

    fun pauseOrStop() {
        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        shutdown = true
        stopPlaybackOnly()
        mainHandler.removeCallbacks(initTimeoutRunnable)
        scope.cancel()
        runCatching { engine.shutdown() }
        ready = false
    }

    private fun stopPlaybackOnly() {
        synthesisToken++
        playbackToken++
        pendingDeviceSpeak = null
        synthesisJob?.cancel()
        synthesisJob = null
        activeUtteranceId = null
        runCatching { engine.stop() }
        releaseMediaPlayer()
    }

    private fun releaseMediaPlayer() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { currentAudioFile?.delete() }
        currentAudioFile = null
    }

    private fun playMp3File(
        file: File,
        speed: Float,
        onFallbackToDevice: (() -> Unit)? = null,
    ) {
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
                        mp.playbackParams = mp.playbackParams.setSpeed(speed.coerceIn(0.6f, 1.6f))
                    }
                    val started = runCatching { mp.start() }.isSuccess
                    if (!started) {
                        if (token == playbackToken) {
                            playbackToken++
                            releaseMediaPlayer()
                            if (onFallbackToDevice != null) {
                                onFallbackToDevice()
                            } else {
                                onSpeakingChanged?.invoke(false)
                                onError?.invoke("Audio playback failed.")
                            }
                        }
                        return@setOnPreparedListener
                    }
                    if (token == playbackToken) {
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
                        if (onFallbackToDevice != null) {
                            onFallbackToDevice()
                        } else {
                            onSpeakingChanged?.invoke(false)
                            onError?.invoke("Audio playback failed.")
                        }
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
                if (onFallbackToDevice != null) {
                    onFallbackToDevice()
                } else {
                    onSpeakingChanged?.invoke(false)
                    onError?.invoke("Could not play audio: ${err.message ?: "error"}")
                }
            }
        }
    }

    private fun speakDeviceQueued(text: String, speed: Float, languageTag: String) {
        if (initFailed) {
            onError?.invoke("Device text-to-speech engine is unavailable.")
            return
        }
        if (!ready) {
            pendingDeviceSpeak = Triple(text, speed, languageTag)
            return
        }
        speakDevice(text, speed, languageTag)
    }

    private fun speakDevice(text: String, speed: Float, languageTag: String) {
        runCatching {
            val locale = runCatching { Locale.forLanguageTag(languageTag) }.getOrElse { Locale.forLanguageTag("hi-IN") }
            val availability = runCatching { engine.setLanguage(locale) }.getOrNull()
            if (availability == TextToSpeech.LANG_MISSING_DATA || availability == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.forLanguageTag("hi-IN"))
            }
            // Prefer an installed Indian female voice if the local TTS engine exposes one.
            runCatching {
                val femaleCandidate = engine.voices?.firstOrNull { v ->
                    val name = v.name.lowercase(Locale.ROOT)
                    (v.locale.language == "hi" || v.locale.country == "IN") &&
                        (name.contains("female") || name.contains("swara") || name.contains("neerja") || name.contains("-in-x-hia") || name.contains("-in-x-end"))
                }
                if (femaleCandidate != null) engine.voice = femaleCandidate
            }
            engine.setSpeechRate(speed.coerceIn(0.6f, 1.6f))
            val id = "reetu_${utteranceSeq.incrementAndGet()}"
            activeUtteranceId = id
            val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            if (res == TextToSpeech.ERROR) {
                activeUtteranceId = null
                onSpeakingChanged?.invoke(false)
                onError?.invoke("Could not start speech playback.")
            }
        }.onFailure {
            activeUtteranceId = null
            onSpeakingChanged?.invoke(false)
            onError?.invoke("Device speech playback failed.")
        }
    }

    companion object {
        private const val INIT_TIMEOUT_MS = 3000L
    }
}

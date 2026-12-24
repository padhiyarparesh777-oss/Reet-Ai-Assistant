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
 * - Free Neural Female Hindi+English voice (Swara / Neerja via Edge-TTS Gradio)
 * - ElevenLabs Multilingual v2 female voices (with user API key)
 * - Offline Android TextToSpeech fallback
 */
class TtsPlayer(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val engine: TextToSpeech = TextToSpeech(appContext, this)
    private val utteranceSeq = AtomicInteger(0)

    private var ready = false
    private var pendingDeviceSpeak: Triple<String, Float, String>? = null
    private var synthesisJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var currentAudioFile: File? = null

    var onSpeakingChanged: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        ready = true
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post { onSpeakingChanged?.invoke(true) }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post { onSpeakingChanged?.invoke(false) }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post { onSpeakingChanged?.invoke(false) }
            }
        })
        pendingDeviceSpeak?.let { (text, speed, lang) ->
            pendingDeviceSpeak = null
            speakDevice(text, speed, lang)
        }
    }

    fun speak(text: String, settings: AppSettings, elevenLabsKey: String = "") {
        val clean = NeuralTtsUtils.prepareSpeechText(text)
        if (clean.isBlank()) return
        stopPlaybackOnly()

        if (settings.ttsProvider == TtsProviderType.DEVICE) {
            speakDeviceQueued(clean, settings.voiceSpeed, settings.speechLanguage)
            return
        }

        synthesisJob = scope.launch {
            onSpeakingChanged?.invoke(true)
            val result = runCatching {
                NeuralTtsClient.synthesizeToMp3File(appContext.cacheDir, clean, settings, elevenLabsKey)
            }
            result.fold(
                onSuccess = { mp3File ->
                    playMp3File(mp3File, settings.voiceSpeed)
                },
                onFailure = { error ->
                    if (error is CancellationException) {
                        onSpeakingChanged?.invoke(false)
                        return@fold
                    }
                    if (settings.ttsProvider == TtsProviderType.ELEVENLABS) {
                        onSpeakingChanged?.invoke(false)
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
        speakDeviceQueued(clean, speed, languageTag)
    }

    fun pauseOrStop() {
        stopPlaybackOnly()
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        stopPlaybackOnly()
        scope.cancel()
        runCatching { engine.shutdown() }
        ready = false
    }

    private fun stopPlaybackOnly() {
        synthesisJob?.cancel()
        synthesisJob = null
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

    private fun playMp3File(file: File, speed: Float) {
        releaseMediaPlayer()
        currentAudioFile = file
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
                    runCatching {
                        mp.playbackParams = mp.playbackParams.setSpeed(speed.coerceIn(0.6f, 1.6f))
                    }
                    onSpeakingChanged?.invoke(true)
                    mp.start()
                }
                setOnCompletionListener {
                    releaseMediaPlayer()
                    onSpeakingChanged?.invoke(false)
                }
                setOnErrorListener { _, _, _ ->
                    releaseMediaPlayer()
                    onSpeakingChanged?.invoke(false)
                    onError?.invoke("Audio playback failed.")
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        }.onFailure { err ->
            releaseMediaPlayer()
            onSpeakingChanged?.invoke(false)
            onError?.invoke("Could not play audio: ${err.message ?: "error"}")
        }
    }

    private fun speakDeviceQueued(text: String, speed: Float, languageTag: String) {
        if (!ready) {
            pendingDeviceSpeak = Triple(text, speed, languageTag)
            return
        }
        speakDevice(text, speed, languageTag)
    }

    private fun speakDevice(text: String, speed: Float, languageTag: String) {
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
        val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        if (res == TextToSpeech.ERROR) {
            onSpeakingChanged?.invoke(false)
            onError?.invoke("Could not start speech playback.")
        }
    }
}

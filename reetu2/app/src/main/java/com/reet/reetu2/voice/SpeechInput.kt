package com.reet.reetu2.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.reet.reetu2.audio.OrbAudioBus

/**
 * Speech-to-text wrapper around Android's [SpeechRecognizer].
 *
 * Designed for continuous, low-latency hands-free sessions:
 * - Reuses an active [SpeechRecognizer] instance across consecutive turns when mode matches
 *   to minimize teardown/bind latency and redundant Google earcon chimes.
 * - Briefly suppresses system/media earcon beeps around `startListening()` and restores the
 *   exact original unmuted streams on `onReadyForSpeech()` (or a 350ms failsafe timeout).
 * - Reports raw error codes via [onErrorCode] so continuous callers can restart immediately on
 *   `ERROR_NO_MATCH` / `ERROR_SPEECH_TIMEOUT` while halting cleanly on permission denial.
 */
class SpeechInput(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    @Volatile
    private var sessionActive = false
    @Volatile
    private var resultDelivered = false
    private var sessionSeq = 0
    private var activeLanguageTag = "en-IN"
    private var usingOnDevice = false
    private var fallbackAttempted = false
    private var onDeviceAvailable = false
    private var recognizerOnDevice = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutedStreams = mutableListOf<Int>()
    private val unmuteRunnable = Runnable { restoreSuppressedEarconStreams() }

    /** Avoid earcon chimes on recognition activation when true. */
    var silentActivation: Boolean = true

    var onPartial: ((String) -> Unit)? = null
    var onFinal: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onErrorCode: ((Int, String) -> Unit)? = null
    var onListeningChanged: ((Boolean) -> Unit)? = null
    /** Emitted while the recognizer has stopped hearing speech and is finalizing results. */
    var onTranscribing: ((Boolean) -> Unit)? = null
    /** Normalized microphone RMS energy in 0f..1f for HUD orb reactivity. */
    var onRmsChanged: ((Float) -> Unit)? = null

    fun isAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false))

    fun start(languageTag: String = "en-IN") {
        cancelPendingSessionOnly()
        activeLanguageTag = languageTag
        onDeviceAvailable = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            } else {
                false
            }
        }.getOrDefault(false)
        if (!SpeechRecognizer.isRecognitionAvailable(context) && !onDeviceAvailable) {
            onListeningChanged?.invoke(false)
            onTranscribing?.invoke(false)
            val code = SpeechRecognizer.ERROR_CLIENT
            onErrorCode?.invoke(code, UNAVAILABLE_MESSAGE)
            onError?.invoke(UNAVAILABLE_MESSAGE)
            return
        }
        fallbackAttempted = false
        startInternal(useOnDevice = !SpeechRecognizer.isRecognitionAvailable(context) && onDeviceAvailable)
    }

    private fun startInternal(useOnDevice: Boolean) {
        val canReuse = recognizer != null && recognizerOnDevice == useOnDevice
        if (!canReuse) {
            cleanupRecognizer()
        } else {
            runCatching { recognizer?.cancel() }
        }
        sessionActive = false
        resultDelivered = false

        val speech = recognizer ?: runCatching {
            if (useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()?.also { created ->
            recognizer = created
            recognizerOnDevice = useOnDevice
            attachListener(created)
        }

        if (speech == null) {
            if (!useOnDevice && onDeviceAvailable && !fallbackAttempted) {
                fallbackAttempted = true
                startInternal(useOnDevice = true)
                return
            }
            onListeningChanged?.invoke(false)
            onTranscribing?.invoke(false)
            onErrorCode?.invoke(SpeechRecognizer.ERROR_CLIENT, UNAVAILABLE_MESSAGE)
            onError?.invoke(UNAVAILABLE_MESSAGE)
            return
        }

        usingOnDevice = useOnDevice
        sessionActive = true
        resultDelivered = false
        sessionSeq++

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLanguageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLanguageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 550L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 250L)
            if (useOnDevice) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
        if (silentActivation) {
            suppressStartEarconBriefly()
        }
        runCatching { speech.startListening(intent) }
            .onFailure { failure ->
                restoreSuppressedEarconStreams()
                cleanupRecognizer()
                if (!useOnDevice && onDeviceAvailable && !fallbackAttempted) {
                    fallbackAttempted = true
                    startInternal(useOnDevice = true)
                    return@onFailure
                }
                sessionActive = false
                emitRms(0f)
                onListeningChanged?.invoke(false)
                onTranscribing?.invoke(false)
                val msg = "Mic start nahi hua: ${failure.message ?: "unknown error"}"
                onErrorCode?.invoke(SpeechRecognizer.ERROR_CLIENT, msg)
                onError?.invoke(msg)
            }
    }

    private fun attachListener(speech: SpeechRecognizer) {
        speech.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                restoreSuppressedEarconStreams()
                if (!sessionActive) return
                onTranscribing?.invoke(false)
                onListeningChanged?.invoke(true)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (!sessionActive) return
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                emitRms(normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (!sessionActive || resultDelivered) return
                emitRms(0f)
                onTranscribing?.invoke(true)
                onListeningChanged?.invoke(false)
            }

            override fun onError(error: Int) {
                restoreSuppressedEarconStreams()
                if (!sessionActive || resultDelivered) return
                val canFallback = !usingOnDevice &&
                    onDeviceAvailable &&
                    !fallbackAttempted &&
                    (error == SpeechRecognizer.ERROR_NETWORK ||
                        error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                        error == SpeechRecognizer.ERROR_SERVER)
                if (canFallback) {
                    fallbackAttempted = true
                    sessionActive = false
                    cleanupRecognizer()
                    emitRms(0f)
                    onTranscribing?.invoke(false)
                    startInternal(useOnDevice = true)
                    return
                }
                sessionActive = false
                if (error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                    error == SpeechRecognizer.ERROR_AUDIO ||
                    error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                ) {
                    cleanupRecognizer()
                }
                emitRms(0f)
                onTranscribing?.invoke(false)
                onListeningChanged?.invoke(false)
                val msg = errorMessage(error)
                onErrorCode?.invoke(error, msg)
                onError?.invoke(msg)
            }

            override fun onResults(results: Bundle?) {
                restoreSuppressedEarconStreams()
                if (!sessionActive || resultDelivered) return
                resultDelivered = true
                sessionActive = false
                emitRms(0f)
                onTranscribing?.invoke(false)
                onListeningChanged?.invoke(false)
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    onFinal?.invoke(text)
                } else {
                    val msg = "Samajh nahi aaya — phir se bolo."
                    onErrorCode?.invoke(SpeechRecognizer.ERROR_NO_MATCH, msg)
                    onError?.invoke(msg)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!sessionActive || resultDelivered) return
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) onPartial?.invoke(text)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
    }

    /** Stops the active utterance cleanly without destroying a reusable recognizer. */
    fun stop() {
        cancelPendingSessionOnly()
        cleanupRecognizer()
    }

    private fun cancelPendingSessionOnly() {
        sessionSeq++
        sessionActive = false
        resultDelivered = false
        restoreSuppressedEarconStreams()
        runCatching { recognizer?.cancel() }
        emitRms(0f)
        onTranscribing?.invoke(false)
        onListeningChanged?.invoke(false)
    }

    fun destroy() {
        usingOnDevice = false
        cancelPendingSessionOnly()
        cleanupRecognizer()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun suppressStartEarconBriefly() {
        restoreSuppressedEarconStreams()
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull() ?: return
        runCatching {
            val candidates = buildList {
                add(AudioManager.STREAM_SYSTEM)
                if (!am.isMusicActive) add(AudioManager.STREAM_MUSIC)
            }
            for (stream in candidates) {
                if (!am.isStreamMute(stream)) {
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                    mutedStreams.add(stream)
                }
            }
            if (mutedStreams.isNotEmpty()) {
                mainHandler.postDelayed(unmuteRunnable, EARCON_MUTE_MAX_MS)
            }
        }
    }

    private fun restoreSuppressedEarconStreams() {
        mainHandler.removeCallbacks(unmuteRunnable)
        if (mutedStreams.isEmpty()) return
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
        val toRestore = mutedStreams.toList()
        mutedStreams.clear()
        if (am != null) {
            for (stream in toRestore) {
                runCatching { am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0) }
            }
        }
    }

    private fun emitRms(normalized: Float) {
        val value = normalized.coerceIn(0f, 1f)
        if (value > 0.001f) {
            OrbAudioBus.publishListening(value)
        } else {
            OrbAudioBus.clearListening()
        }
        onRmsChanged?.invoke(value)
    }

    private fun cleanupRecognizer() {
        val current = recognizer
        recognizer = null
        recognizerOnDevice = false
        runCatching {
            current?.cancel()
            current?.destroy()
        }
    }

    private fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO ->
            "Mic audio error — mic access ya dusri recording app check karein."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission off hai — Permissions Center me allow karein."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Network nahi mil raha — speech service ke liye internet check karein."
        SpeechRecognizer.ERROR_NO_MATCH ->
            "Samajh nahi aaya — thoda saaf phir se bolo."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Speech recognizer busy hai — ek second baad try karein."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Koi awaaz nahi aayi — bolte raho."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "Yeh speech language supported nahi hai — Settings → Voice me language badlein."
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "Is language ka speech pack unavailable hai — Settings → Voice me check karein."
        SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_SERVER ->
            "Speech service ruk gaya — phir se try karein ya Chat me type karein."
        else ->
            "Voice recognition fail hua — phir se try karein ya Chat me type karein."
    }

    companion object {
        private const val EARCON_MUTE_MAX_MS = 350L
        const val UNAVAILABLE_MESSAGE =
            "Voice recognition is device par available nahi hai — Chat me type karke use karein."
    }
}

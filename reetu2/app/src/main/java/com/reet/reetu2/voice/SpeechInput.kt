package com.reet.reetu2.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.reet.reetu2.audio.OrbAudioBus

/**
 * Speech-to-text wrapper around Android's [SpeechRecognizer].
 *
 * Must be created and driven from the main thread (Android requirement).
 * Uses session guards so a cancelled/completed recognition session never emits
 * duplicate [onFinal] callbacks or stale errors. Falls back to the on-device
 * recognizer (API 31+) when the network recognizer fails due to connectivity.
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

    var onPartial: ((String) -> Unit)? = null
    var onFinal: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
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
        stop()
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
            onError?.invoke(UNAVAILABLE_MESSAGE)
            return
        }
        fallbackAttempted = false
        startInternal(useOnDevice = !SpeechRecognizer.isRecognitionAvailable(context) && onDeviceAvailable)
    }

    private fun startInternal(useOnDevice: Boolean) {
        cleanupRecognizer()
        sessionActive = false
        resultDelivered = false
        val speech = runCatching {
            if (useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()
        if (speech == null) {
            if (!useOnDevice && onDeviceAvailable && !fallbackAttempted) {
                fallbackAttempted = true
                startInternal(useOnDevice = true)
                return
            }
            onListeningChanged?.invoke(false)
            onTranscribing?.invoke(false)
            onError?.invoke(UNAVAILABLE_MESSAGE)
            return
        }
        recognizer = speech
        usingOnDevice = useOnDevice
        sessionActive = true
        resultDelivered = false
        val token = ++sessionSeq

        speech.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (token != sessionSeq || !sessionActive) return
                onTranscribing?.invoke(false)
                onListeningChanged?.invoke(true)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (token != sessionSeq || !sessionActive) return
                // Android SpeechRecognizer typically reports rmsdB in ~[-2, 10].
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                emitRms(normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (token != sessionSeq || !sessionActive || resultDelivered) return
                emitRms(0f)
                // Transition LISTENING -> THINKING ("transcribing") until onResults/onError arrives.
                onTranscribing?.invoke(true)
                onListeningChanged?.invoke(false)
            }

            override fun onError(error: Int) {
                if (token != sessionSeq || !sessionActive || resultDelivered) return
                val canFallback = !usingOnDevice &&
                    onDeviceAvailable &&
                    !fallbackAttempted &&
                    (error == SpeechRecognizer.ERROR_NETWORK ||
                        error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                        error == SpeechRecognizer.ERROR_SERVER)
                if (canFallback) {
                    fallbackAttempted = true
                    sessionActive = false
                    emitRms(0f)
                    onTranscribing?.invoke(false)
                    startInternal(useOnDevice = true)
                    return
                }
                sessionActive = false
                cleanupRecognizer()
                emitRms(0f)
                onTranscribing?.invoke(false)
                onListeningChanged?.invoke(false)
                onError?.invoke(errorMessage(error))
            }

            override fun onResults(results: Bundle?) {
                if (token != sessionSeq || !sessionActive || resultDelivered) return
                resultDelivered = true
                sessionActive = false
                cleanupRecognizer()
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
                    onError?.invoke("Samajh nahi aaya — phir se bolo.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (token != sessionSeq || !sessionActive || resultDelivered) return
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) onPartial?.invoke(text)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLanguageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLanguageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (useOnDevice) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
        runCatching { speech.startListening(intent) }
            .onFailure { failure ->
                if (!useOnDevice && onDeviceAvailable && !fallbackAttempted) {
                    fallbackAttempted = true
                    startInternal(useOnDevice = true)
                    return@onFailure
                }
                sessionActive = false
                emitRms(0f)
                onListeningChanged?.invoke(false)
                onTranscribing?.invoke(false)
                onError?.invoke("Mic start nahi hua: ${failure.message ?: "unknown error"}")
            }
    }

    fun stop() {
        sessionSeq++
        sessionActive = false
        resultDelivered = false
        usingOnDevice = false
        cleanupRecognizer()
        emitRms(0f)
        onTranscribing?.invoke(false)
        onListeningChanged?.invoke(false)
    }

    fun destroy() = stop()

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
            "Koi awaaz nahi aayi — mic tap karke phir bolo."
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
        const val UNAVAILABLE_MESSAGE =
            "Voice recognition is device par available nahi hai — Chat me type karke use karein."
    }
}

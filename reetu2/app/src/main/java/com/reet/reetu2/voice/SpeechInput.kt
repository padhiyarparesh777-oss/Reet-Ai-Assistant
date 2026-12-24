package com.reet.reetu2.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Speech-to-text wrapper around Android's [SpeechRecognizer].
 *
 * Must be created and driven from the main thread (Android requirement).
 * Uses session guards so a cancelled/completed recognition session never emits
 * duplicate [onFinal] callbacks or stale errors.
 */
class SpeechInput(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    @Volatile
    private var sessionActive = false
    @Volatile
    private var resultDelivered = false

    var onPartial: ((String) -> Unit)? = null
    var onFinal: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onListeningChanged: ((Boolean) -> Unit)? = null
    /** Normalized microphone RMS energy in 0f..1f for HUD orb reactivity. */
    var onRmsChanged: ((Float) -> Unit)? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(languageTag: String = "en-IN") {
        stop()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onListeningChanged?.invoke(false)
            onError?.invoke(UNAVAILABLE_MESSAGE)
            return
        }
        val speech = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        if (speech == null) {
            onListeningChanged?.invoke(false)
            onError?.invoke(UNAVAILABLE_MESSAGE)
            return
        }
        recognizer = speech
        sessionActive = true
        resultDelivered = false

        speech.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (sessionActive) onListeningChanged?.invoke(true)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (!sessionActive) return
                // Android SpeechRecognizer typically reports rmsdB in ~[-2, 10].
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onRmsChanged?.invoke(normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                onRmsChanged?.invoke(0f)
                onListeningChanged?.invoke(false)
            }

            override fun onError(error: Int) {
                if (!sessionActive || resultDelivered) return
                sessionActive = false
                onRmsChanged?.invoke(0f)
                onListeningChanged?.invoke(false)
                onError?.invoke(errorMessage(error))
            }

            override fun onResults(results: Bundle?) {
                if (!sessionActive || resultDelivered) return
                resultDelivered = true
                sessionActive = false
                onRmsChanged?.invoke(0f)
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

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { speech.startListening(intent) }
            .onFailure {
                sessionActive = false
                onRmsChanged?.invoke(0f)
                onListeningChanged?.invoke(false)
                onError?.invoke("Mic start nahi hua: ${it.message ?: "unknown error"}")
            }
    }

    fun stop() {
        sessionActive = false
        resultDelivered = false
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
        onRmsChanged?.invoke(0f)
        onListeningChanged?.invoke(false)
    }

    fun destroy() = stop()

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

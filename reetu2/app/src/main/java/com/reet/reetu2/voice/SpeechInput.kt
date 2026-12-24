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
 */
class SpeechInput(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null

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
            onError?.invoke("Speech recognition is not available on this device.")
            return
        }
        val speech = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = speech
        speech.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                onListeningChanged?.invoke(true)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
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
                onRmsChanged?.invoke(0f)
                onListeningChanged?.invoke(false)
                onError?.invoke(errorMessage(error))
            }

            override fun onResults(results: Bundle?) {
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
                    onError?.invoke("Samajh nahi aaya, phir se bolo.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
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
                onListeningChanged?.invoke(false)
                onError?.invoke("Could not start listening: ${it.message ?: "unknown error"}")
            }
    }

    fun stop() {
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
        SpeechRecognizer.ERROR_AUDIO -> "Microphone error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech service needs a network connection."
        SpeechRecognizer.ERROR_NO_MATCH -> "Samajh nahi aaya, phir se bolo."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Koi awaaz nahi aayi."
        else -> "Speech recognition failed."
    }
}

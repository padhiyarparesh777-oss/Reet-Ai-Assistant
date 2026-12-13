package com.reet.assistant.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class VoiceHelper(
    context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit,
    private val onSpeakingFinished: () -> Unit,
) : TextToSpeech.OnInitListener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isReady = false
    private var pendingCueId: String? = null
    private var pendingCueCallback: (() -> Unit)? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    mainHandler.post { onSpeakingStateChanged(true) }
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        onSpeakingStateChanged(false)
                        if (!dispatchCueCallbackIfMatch(utteranceId)) {
                            onSpeakingFinished()
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        onSpeakingStateChanged(false)
                        dispatchCueCallbackIfMatch(utteranceId)
                    }
                }
            })
            isReady = true
        }
    }

    private fun dispatchCueCallbackIfMatch(utteranceId: String?): Boolean {
        if (utteranceId == null || utteranceId != pendingCueId) return false
        val cb = pendingCueCallback
        pendingCueId = null
        pendingCueCallback = null
        cb?.invoke()
        return true
    }

    fun speak(text: String, speechRate: Float = 1.0f) {
        if (!isReady || text.isBlank()) return
        pendingCueId = null
        pendingCueCallback = null
        val cleaned = text
            .replace(Regex("""```[\s\S]*?```"""), " code snippet ")
            .replace(Regex("""[*`#]"""), "")
            .trim()
        tts?.setSpeechRate(speechRate.coerceIn(0.75f, 1.5f))
        tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, "reet_tts_${System.currentTimeMillis()}")
    }

    fun speakCueThen(text: String, speechRate: Float = 1.0f, onFinished: () -> Unit) {
        if (!isReady || text.isBlank()) {
            onFinished()
            return
        }
        val cueId = "reet_cue_${System.currentTimeMillis()}"
        pendingCueId = cueId
        pendingCueCallback = onFinished
        tts?.setSpeechRate(speechRate.coerceIn(0.75f, 1.5f))
        val queued = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, cueId) ?: TextToSpeech.ERROR
        if (queued == TextToSpeech.ERROR) {
            pendingCueId = null
            pendingCueCallback = null
            onFinished()
        }
    }

    fun stop() {
        pendingCueId = null
        pendingCueCallback = null
        tts?.stop()
        mainHandler.post { onSpeakingStateChanged(false) }
    }

    fun shutdown() {
        pendingCueId = null
        pendingCueCallback = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }
}

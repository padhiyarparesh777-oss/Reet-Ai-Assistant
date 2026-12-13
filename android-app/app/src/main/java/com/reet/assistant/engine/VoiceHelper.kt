package com.reet.assistant.engine

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class VoiceHelper(
    context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit,
) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isReady = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = onSpeakingStateChanged(true)
                override fun onDone(utteranceId: String?) = onSpeakingStateChanged(false)
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = onSpeakingStateChanged(false)
            })
            isReady = true
        }
    }

    fun speak(text: String) {
        if (!isReady || text.isBlank()) return
        val cleaned = text
            .replace(Regex("""```[\s\S]*?```"""), " code snippet ")
            .replace(Regex("""[*`#]"""), "")
            .trim()
        tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, "reet_tts_${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
        onSpeakingStateChanged(false)
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }
}

package com.reet.ai.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Text-to-speech playback for assistant replies.
 *
 * Android's TTS engine has no true pause/resume, so [pauseOrStop] stops playback
 * (the UI labels it honestly) and speaking can be restarted from the beginning.
 */
class TtsPlayer(context: Context) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val engine: TextToSpeech = TextToSpeech(context.applicationContext, this)
    private val utteranceSeq = AtomicInteger(0)

    private var ready = false
    private var pendingText: String? = null
    private var pendingSpeed = 1.0f
    private var pendingLanguage = "en-IN"

    var onSpeakingChanged: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            onError?.invoke("Text-to-speech is not available on this device.")
            return
        }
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
        pendingText?.let { text ->
            val speed = pendingSpeed
            val language = pendingLanguage
            pendingText = null
            speakNow(text, speed, language)
        }
    }

    fun speak(text: String, speed: Float = 1.0f, languageTag: String = "en-IN") {
        val clean = stripMarkdown(text)
        if (clean.isBlank()) return
        if (!ready) {
            pendingText = clean
            pendingSpeed = speed
            pendingLanguage = languageTag
            return
        }
        speakNow(clean, speed, languageTag)
    }

    fun pauseOrStop() {
        runCatching { engine.stop() }
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        runCatching {
            engine.stop()
            engine.shutdown()
        }
        ready = false
    }

    private fun speakNow(text: String, speed: Float, languageTag: String) {
        val locale = runCatching { Locale.forLanguageTag(languageTag) }.getOrElse { Locale.getDefault() }
        val availability = runCatching { engine.setLanguage(locale) }.getOrNull()
        if (availability == TextToSpeech.LANG_MISSING_DATA ||
            availability == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            engine.setLanguage(Locale.getDefault())
        }
        engine.setSpeechRate(speed.coerceIn(0.6f, 1.6f))
        val id = "reet_${utteranceSeq.incrementAndGet()}"
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        if (result == TextToSpeech.ERROR) {
            onError?.invoke("Could not start speech playback.")
        }
    }

    private fun stripMarkdown(text: String): String = text
        .replace(Regex("```[\\s\\S]*?```"), " code block ")
        .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), " image ")
        .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        .replace(Regex("[*_`#>|]"), "")
        .replace(Regex("\\s{2,}"), " ")
        .trim()
}

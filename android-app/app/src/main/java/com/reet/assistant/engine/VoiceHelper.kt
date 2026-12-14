package com.reet.assistant.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class VoiceHelper(
    context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit,
    private val onSpeakingFinished: () -> Unit,
) : TextToSpeech.OnInitListener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isReady = false
    private var initFailed = false
    private var pendingCueId: String? = null
    private var pendingCueCallback: (() -> Unit)? = null
    private var pendingSpeakText: String? = null
    private var pendingSpeakRate: Float = 1.0f
    private val utteranceSeq = AtomicInteger(0)

    /** Optional hook for init failures; no constructor/signature change for existing callers. */
    var onTtsInitError: ((String) -> Unit)? = null
    val initErrorMessage: String?
        get() = if (initFailed) "TTS initialization failed" else null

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
                        val wasCue = dispatchCueCallbackIfMatch(utteranceId)
                        if (!wasCue) {
                            // Normal utterance failed: still signal completion so hands-free can re-arm.
                            onSpeakingFinished()
                        }
                    }
                }
            })
            isReady = true
            initFailed = false
            val queuedText = pendingSpeakText
            val queuedRate = pendingSpeakRate
            pendingSpeakText = null
            if (!queuedText.isNullOrBlank()) {
                speakInternal(queuedText, queuedRate)
            }
        } else {
            isReady = false
            initFailed = true
            pendingSpeakText = null
            mainHandler.post { onTtsInitError?.invoke("TTS initialization failed (status=$status)") }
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
        if (text.isBlank()) return
        if (!isReady) {
            // Queue latest request to speak once TTS becomes ready (init is async).
            // If init already failed, drop silently but expose initErrorMessage/onTtsInitError.
            if (!initFailed) {
                pendingSpeakText = text
                pendingSpeakRate = speechRate
            }
            return
        }
        pendingSpeakText = null
        speakInternal(text, speechRate)
    }

    private fun speakInternal(text: String, speechRate: Float) {
        pendingCueId = null
        pendingCueCallback = null
        val cleaned = text
            .replace(Regex("""```[\s\S]*?```"""), " code snippet ")
            .replace(Regex("""[*`#]"""), "")
            .trim()
        if (cleaned.isBlank()) return
        tts?.setSpeechRate(speechRate.coerceIn(0.75f, 1.5f))
        val utteranceId = "reet_tts_${utteranceSeq.incrementAndGet()}_${System.currentTimeMillis()}"
        val queued = tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, utteranceId) ?: TextToSpeech.ERROR
        if (queued == TextToSpeech.ERROR) {
            mainHandler.post {
                onSpeakingStateChanged(false)
                onSpeakingFinished()
            }
        }
    }

    fun speakCueThen(text: String, speechRate: Float = 1.0f, onFinished: () -> Unit) {
        if (text.isBlank()) {
            onFinished()
            return
        }
        if (!isReady) {
            // If TTS isn't ready we can't play the cue; fail fast so caller can continue.
            onFinished()
            return
        }
        pendingSpeakText = null
        val cueId = "reet_cue_${utteranceSeq.incrementAndGet()}_${System.currentTimeMillis()}"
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
        val cueCallback = pendingCueCallback
        val hadCue = pendingCueId != null && cueCallback != null
        pendingCueId = null
        pendingCueCallback = null
        pendingSpeakText = null
        tts?.stop()
        mainHandler.post {
            onSpeakingStateChanged(false)
            // If a cue was interrupted (e.g. user stops "Haan?" prompt), continue the flow.
            if (hadCue) {
                cueCallback?.invoke()
            }
        }
    }

    fun shutdown() {
        val cueCallback = pendingCueCallback
        val hadCue = pendingCueId != null && cueCallback != null
        pendingCueId = null
        pendingCueCallback = null
        pendingSpeakText = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
        // Best-effort: don't stall callers waiting on cue completion during teardown.
        if (hadCue) {
            mainHandler.post { cueCallback?.invoke() }
        }
    }
}

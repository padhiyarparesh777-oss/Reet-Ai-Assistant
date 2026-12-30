package com.reet.reetu2.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight built-in Android offline TextToSpeech fallback used ONLY when Gemini Live
 * is not actively connected (e.g., Groq/FreeLLM text replies, wake-command fallback,
 * offline replies, or manual read-aloud of messages). Requires zero external API keys.
 */
internal class AndroidFallbackTts(
    context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val lock = Any()
    private val shuttingDown = AtomicBoolean(false)

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var ready = false

    @Volatile
    private var initDeferred: CompletableDeferred<Boolean>? = null

    @Volatile
    private var activeUtteranceId: String? = null

    fun warmUp() {
        if (shuttingDown.get()) return
        ensureInitialized()
    }

    private fun ensureInitialized(): CompletableDeferred<Boolean> {
        synchronized(lock) {
            val existing = initDeferred
            if (existing != null) return existing
            val deferred = CompletableDeferred<Boolean>()
            initDeferred = deferred
            var engineRef: TextToSpeech? = null
            val created = runCatching {
                TextToSpeech(appContext) { status ->
                    val ok = status == TextToSpeech.SUCCESS && !shuttingDown.get()
                    ready = ok
                    if (ok) {
                        runCatching {
                            engineRef?.setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build(),
                            )
                        }
                    } else {
                        GuardianLog.warning(
                            component = GuardianComponent.TTS,
                            message = "Android fallback TTS init failed (status=$status)",
                            voiceEngine = "Android TTS Fallback",
                        )
                    }
                    deferred.complete(ok)
                }
            }.getOrNull()
            engineRef = created
            if (created == null) {
                ready = false
                deferred.complete(false)
            } else {
                created.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            if (utteranceId == activeUtteranceId) {
                                onSpeakingStateChanged(true)
                                OrbAudioBus.publishSpeaking(0.55f)
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == activeUtteranceId) {
                                activeUtteranceId = null
                                OrbAudioBus.clearSpeaking()
                                onSpeakingStateChanged(false)
                            }
                        }

                        @Deprecated("Deprecated in Android API")
                        override fun onError(utteranceId: String?) {
                            onDone(utteranceId)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            GuardianLog.warning(
                                component = GuardianComponent.TTS,
                                message = "Android fallback TTS playback error ($errorCode)",
                                voiceEngine = "Android TTS Fallback",
                            )
                            onDone(utteranceId)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            onDone(utteranceId)
                        }
                    },
                )
                tts = created
            }
            return deferred
        }
    }

    suspend fun speak(
        text: String,
        agentId: AgentId,
        languageTag: String = "en-IN",
        queueFlush: Boolean = true,
    ): Boolean {
        val clean = sanitizeForSpeech(text)
        if (clean.isBlank() || shuttingDown.get()) return false
        val ok = withTimeoutOrNull(4_000L) { ensureInitialized().await() } ?: false
        val engine = tts ?: return false
        if (!ok || !ready || shuttingDown.get()) return false

        val locale = if (GeminiVoiceCatalog.isHindiOrHinglish(clean, languageTag)) {
            Locale.forLanguageTag("hi-IN")
        } else {
            Locale.forLanguageTag(languageTag.ifBlank { "en-IN" })
        }
        runCatching {
            val langResult = engine.setLanguage(locale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
        }
        if (agentId == AgentId.JARVIS) {
            runCatching {
                engine.setPitch(0.86f)
                engine.setSpeechRate(1.03f)
            }
        } else {
            runCatching {
                engine.setPitch(1.06f)
                engine.setSpeechRate(1.00f)
            }
        }

        val uid = UUID.randomUUID().toString()
        activeUtteranceId = uid
        val mode = if (queueFlush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val queued = runCatching { engine.speak(clean, mode, params, uid) == TextToSpeech.SUCCESS }.getOrDefault(false)
        if (!queued) {
            activeUtteranceId = null
            OrbAudioBus.clearSpeaking()
            onSpeakingStateChanged(false)
        }
        return queued
    }

    fun stop() {
        activeUtteranceId = null
        runCatching { tts?.stop() }
        OrbAudioBus.clearSpeaking()
        onSpeakingStateChanged(false)
    }

    fun shutdown() {
        shuttingDown.set(true)
        stop()
        synchronized(lock) {
            runCatching { tts?.shutdown() }
            tts = null
            ready = false
            initDeferred = null
        }
    }

    private fun sanitizeForSpeech(raw: String): String =
        raw.replace(Regex("""```[\s\S]*?```"""), " ")
            .replace(Regex("""[*_`#>]+"""), " ")
            .replace(Regex("""https?://\S+"""), "link")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(900)
}

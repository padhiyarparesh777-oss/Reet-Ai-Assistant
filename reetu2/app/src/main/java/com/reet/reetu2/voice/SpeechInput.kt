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
import com.reet.reetu2.assist.ReetRecognitionService
import com.reet.reetu2.audio.OrbAudioBus

/**
 * Speech-to-text wrapper around Android's [SpeechRecognizer].
 *
 * Designed for glitch-free continuous hands-free sessions:
 * - Binds every [RecognitionListener] instance to a monotonic [sessionSeq] so late Binder IPC
 *   callbacks from an older cancelled/stopped recognizer can NEVER kill a newly started session.
 * - Uses a short settle delay when tearing down & recreating an active/errored recognizer so
 *   Android's RecognitionService & AudioRecord HAL release cleanly without `ERROR_RECOGNIZER_BUSY`.
 * - Avoids muting `STREAM_MUSIC` (which triggers OEM audio routing resets during capture).
 * - Configures conversational silence lengths so natural pauses while speaking do not chop words.
 */
class SpeechInput(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null

    @Volatile
    private var sessionActive = false

    @Volatile
    private var resultDelivered = false

    @Volatile
    private var sessionSeq = 0

    @Volatile
    private var recognizerBusyInService = false

    @Volatile
    private var speechDetectedInSession = false

    private var activeLanguageTag = "en-IN"
    private var usingOnDevice = false
    private var fallbackAttempted = false
    private var onDeviceAvailable = false
    private var pendingStartRunnable: Runnable? = null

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

    fun isBusyOrStarting(): Boolean = sessionActive || pendingStartRunnable != null

    fun isAvailable(): Boolean =
        ReetRecognitionService.findExternalRecognitionComponent(context) != null ||
            SpeechRecognizer.isRecognitionAvailable(context) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false))

    fun start(languageTag: String = "en-IN") {
        val hadActiveOrOldRecognizer = recognizer != null || recognizerBusyInService || pendingStartRunnable != null
        val settleMs = if (recognizerBusyInService) RESTART_AFTER_ACTIVE_DELAY_MS else if (recognizer != null) RESTART_AFTER_CLEAN_DELAY_MS else 0L
        cancelPendingSessionOnly()
        if (hadActiveOrOldRecognizer) {
            cleanupRecognizer()
        }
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
        val preferOnDevice = !SpeechRecognizer.isRecognitionAvailable(context) && onDeviceAvailable
        sessionActive = true
        resultDelivered = false
        val seq = ++sessionSeq
        if (settleMs > 0L) {
            val runnable = Runnable {
                pendingStartRunnable = null
                if (seq == sessionSeq && sessionActive) {
                    startInternal(useOnDevice = preferOnDevice, expectedSeq = seq)
                }
            }
            pendingStartRunnable = runnable
            mainHandler.postDelayed(runnable, settleMs)
        } else {
            startInternal(useOnDevice = preferOnDevice, expectedSeq = seq)
        }
    }

    private fun startInternal(useOnDevice: Boolean, expectedSeq: Int) {
        if (expectedSeq != sessionSeq || !sessionActive) return
        cleanupRecognizer()
        resultDelivered = false
        speechDetectedInSession = false

        val speech = runCatching {
            if (useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                val external = ReetRecognitionService.findExternalRecognitionComponent(context)
                if (external != null) {
                    SpeechRecognizer.createSpeechRecognizer(context, external)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(context)
                }
            }
        }.getOrNull()?.also { created ->
            recognizer = created
            attachListener(created, expectedSeq)
        }

        if (speech == null) {
            if (!useOnDevice && onDeviceAvailable && !fallbackAttempted) {
                fallbackAttempted = true
                startInternal(useOnDevice = true, expectedSeq = expectedSeq)
                return
            }
            sessionActive = false
            recognizerBusyInService = false
            onListeningChanged?.invoke(false)
            onTranscribing?.invoke(false)
            onErrorCode?.invoke(SpeechRecognizer.ERROR_CLIENT, UNAVAILABLE_MESSAGE)
            onError?.invoke(UNAVAILABLE_MESSAGE)
            return
        }

        usingOnDevice = useOnDevice

        val resolvedLang = when {
            activeLanguageTag.equals("hinglish", ignoreCase = true) -> "hi-IN"
            activeLanguageTag.isBlank() -> "en-IN"
            else -> activeLanguageTag
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolvedLang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, resolvedLang)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                (resolvedLang.endsWith("-IN", ignoreCase = true) || activeLanguageTag.equals("hinglish", ignoreCase = true))
            ) {
                // Enable seamless bilingual Hindi + Hinglish + English recognition on Android 14+.
                putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                    arrayListOf("hi-IN", "en-IN", "gu-IN"),
                )
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L)
            if (useOnDevice) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
        if (silentActivation) {
            suppressStartEarconBriefly()
        }
        recognizerBusyInService = true
        runCatching { speech.startListening(intent) }
            .onFailure { failure ->
                restoreSuppressedEarconStreams()
                cleanupRecognizer()
                if (!useOnDevice && onDeviceAvailable && !fallbackAttempted) {
                    fallbackAttempted = true
                    startInternal(useOnDevice = true, expectedSeq = expectedSeq)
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

    private fun attachListener(speech: SpeechRecognizer, boundSeq: Int) {
        speech.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (boundSeq != sessionSeq || !sessionActive) return
                // Keep earcon stream suppressed through EARCON_MUTE_MAX_MS so late start chimes stay silent.
                onTranscribing?.invoke(false)
                onListeningChanged?.invoke(true)
            }

            override fun onBeginningOfSpeech() {
                if (boundSeq != sessionSeq || !sessionActive) return
                speechDetectedInSession = true
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (boundSeq != sessionSeq || !sessionActive) return
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                emitRms(normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (boundSeq != sessionSeq || !sessionActive || resultDelivered) return
                if (silentActivation) {
                    suppressEarconBriefly()
                }
                emitRms(0f)
                if (speechDetectedInSession) {
                    onTranscribing?.invoke(true)
                }
                onListeningChanged?.invoke(false)
            }

            override fun onError(error: Int) {
                if (boundSeq != sessionSeq) return
                recognizerBusyInService = false
                if (!sessionActive || resultDelivered) return
                val canFallback = !usingOnDevice &&
                    onDeviceAvailable &&
                    !fallbackAttempted &&
                    (error == SpeechRecognizer.ERROR_NETWORK ||
                        error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                        error == SpeechRecognizer.ERROR_SERVER)
                if (canFallback) {
                    fallbackAttempted = true
                    cleanupRecognizer()
                    emitRms(0f)
                    onTranscribing?.invoke(false)
                    startInternal(useOnDevice = true, expectedSeq = boundSeq)
                    return
                }
                sessionActive = false
                cleanupRecognizer()
                emitRms(0f)
                onTranscribing?.invoke(false)
                onListeningChanged?.invoke(false)
                val msg = errorMessage(error)
                onErrorCode?.invoke(error, msg)
                onError?.invoke(msg)
            }

            override fun onResults(results: Bundle?) {
                if (boundSeq != sessionSeq) return
                recognizerBusyInService = false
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
                if (boundSeq != sessionSeq || !sessionActive || resultDelivered) return
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    speechDetectedInSession = true
                    onPartial?.invoke(text)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
    }

    /** Stops the active utterance cleanly and releases recognizer resources. */
    fun stop() {
        if (silentActivation && (sessionActive || recognizerBusyInService)) {
            suppressEarconBriefly()
        }
        cancelPendingSessionOnly()
        cleanupRecognizer()
    }

    private fun cancelPendingSessionOnly() {
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
        sessionSeq++
        sessionActive = false
        resultDelivered = false
        speechDetectedInSession = false
        emitRms(0f)
        onTranscribing?.invoke(false)
        onListeningChanged?.invoke(false)
    }

    fun destroy() {
        usingOnDevice = false
        cancelPendingSessionOnly()
        cleanupRecognizer()
        restoreSuppressedEarconStreams()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun suppressStartEarconBriefly() = suppressEarconBriefly()

    private fun suppressEarconBriefly() {
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull() ?: return
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        mainHandler.removeCallbacks(unmuteRunnable)
        runCatching {
            // Mute only STREAM_SYSTEM & STREAM_NOTIFICATION briefly so both start and stop recognizer chimes stay 100% silent
            // without touching STREAM_MUSIC, STREAM_RING, or HAL audio routing.
            val targetStreams = intArrayOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION)
            for (stream in targetStreams) {
                if (stream !in mutedStreams && !am.isStreamMute(stream)) {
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
        val wasBusy = recognizerBusyInService
        recognizerBusyInService = false
        runCatching {
            if (wasBusy) current?.cancel()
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
            "Yeh speech language supported nahi hai — Settings → Voice & Gemini Live → Voice, Gemini Live & Speech me language badlein."
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "Is language ka speech pack unavailable hai — Settings → Voice & Gemini Live → Voice, Gemini Live & Speech me check karein."
        SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_SERVER ->
            "Speech service ruk gaya — phir se try karein ya Chat me type karein."
        else ->
            "Voice recognition fail hua — phir se try karein ya Chat me type karein."
    }

    companion object {
        private const val EARCON_MUTE_MAX_MS = 580L
        private const val RESTART_AFTER_CLEAN_DELAY_MS = 70L
        private const val RESTART_AFTER_ACTIVE_DELAY_MS = 160L
        const val UNAVAILABLE_MESSAGE =
            "Voice recognition is device par available nahi hai — Chat me type karke use karein."
    }
}

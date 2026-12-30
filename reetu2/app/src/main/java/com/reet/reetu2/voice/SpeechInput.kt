package com.reet.reetu2.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.reet.reetu2.assist.ReetRecognitionService
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Unified hands-free & tap-to-talk speech recognizer:
 *
 * 1) **Silent On-Device `AudioRecord` VAD + Cloud STT** (default whenever a Gemini or
 *    Groq key is saved):
 *    - Keeps one steady low-power `AudioRecord` (`VOICE_RECOGNITION`) stream open cleanly.
 *    - NEVER invokes Android's `SpeechRecognizer` -> ZERO mic ON/OFF tunes/beeps and ZERO
 *      2-second silence restart blinking.
 *    - Ignores silence completely and only transcribes (via Groq Whisper / pooled Gemini Audio)
 *      when sustained human speech starts & finishes.
 *
 * 2) **No-Key Fallback `SpeechRecognizer`**:
 *    - Used only when no Gemini/Groq credentials exist yet, with brief multi-stream earcon
 *      suppression on start/stop.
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

    @Volatile
    private var usingSilentVad = false

    @Volatile
    private var vadStopRequested = false

    private var vadThread: Thread? = null
    private var vadRecord: AudioRecord? = null
    private val vadLock = Any()
    private val vadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vadTranscribeJob: Job? = null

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

    fun isSilentVadCapable(): Boolean =
        SilentSpeechTranscriber.hasCloudSttCredentials(context)

    fun isBusyOrStarting(): Boolean =
        sessionActive || pendingStartRunnable != null || vadTranscribeJob?.isActive == true

    fun isAvailable(): Boolean =
        isSilentVadCapable() ||
            ReetRecognitionService.findExternalRecognitionComponent(context) != null ||
            SpeechRecognizer.isRecognitionAvailable(context) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false))

    fun start(languageTag: String = "en-IN") {
        val hadActiveOrOldRecognizer = recognizer != null || recognizerBusyInService || pendingStartRunnable != null
        val settleMs = if (recognizerBusyInService) RESTART_AFTER_ACTIVE_DELAY_MS else if (recognizer != null) RESTART_AFTER_CLEAN_DELAY_MS else 0L
        stopActiveCaptureSync()
        if (hadActiveOrOldRecognizer) {
            cleanupRecognizer()
        }

        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            onListeningChanged?.invoke(false)
            onTranscribing?.invoke(false)
            val msg = errorMessage(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            GuardianLog.warning(
                component = GuardianComponent.MIC,
                message = "Microphone permission missing for speech input",
                detail = "RECORD_AUDIO is not granted",
            )
            onErrorCode?.invoke(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, msg)
            onError?.invoke(msg)
            return
        }

        activeLanguageTag = languageTag
        if (isSilentVadCapable()) {
            usingSilentVad = true
            sessionActive = true
            resultDelivered = false
            speechDetectedInSession = false
            val seq = ++sessionSeq
            startSilentVadInternal(expectedSeq = seq)
            return
        }

        usingSilentVad = false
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
            GuardianLog.warning(
                component = GuardianComponent.STT,
                message = "Speech recognition unavailable on this device",
                detail = UNAVAILABLE_MESSAGE,
            )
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

    // -----------------------------------------------------------------------
    // 1. Silent On-Device AudioRecord VAD + Groq/Gemini Transcription
    // -----------------------------------------------------------------------

    private fun startSilentVadInternal(expectedSeq: Int) {
        vadStopRequested = false
        val thread = Thread({
            var record: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null
            try {
                val sampleRate = AudioVadEngine.SAMPLE_RATE
                val minBuf = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(AudioVadEngine.FRAME_SAMPLES * 2 * 4)
                val bufSize = maxOf(minBuf, AudioVadEngine.FRAME_SAMPLES * 2 * 8)

                val candidateRecord = createBestAudioRecord(sampleRate, bufSize)
                if (candidateRecord == null || candidateRecord.state != AudioRecord.STATE_INITIALIZED) {
                    runCatching { candidateRecord?.release() }
                    mainHandler.post {
                        if (expectedSeq == sessionSeq && sessionActive && !vadStopRequested) {
                            sessionActive = false
                            usingSilentVad = false
                            emitRms(0f)
                            onTranscribing?.invoke(false)
                            onListeningChanged?.invoke(false)
                            val msg = errorMessage(SpeechRecognizer.ERROR_AUDIO)
                            onErrorCode?.invoke(SpeechRecognizer.ERROR_AUDIO, msg)
                            onError?.invoke(msg)
                        }
                    }
                    return@Thread
                }
                val activeRecord: AudioRecord = candidateRecord
                record = activeRecord

                synchronized(vadLock) {
                    if (vadStopRequested || expectedSeq != sessionSeq || !sessionActive) {
                        runCatching { activeRecord.release() }
                        record = null
                        return@Thread
                    }
                    vadRecord = activeRecord
                }

                if (AcousticEchoCanceler.isAvailable()) {
                    aec = runCatching {
                        AcousticEchoCanceler.create(activeRecord.audioSessionId)?.apply { enabled = true }
                    }.getOrNull()
                }
                if (NoiseSuppressor.isAvailable()) {
                    ns = runCatching {
                        NoiseSuppressor.create(activeRecord.audioSessionId)?.apply { enabled = true }
                    }.getOrNull()
                }

                activeRecord.startRecording()
                if (activeRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IllegalStateException("AudioRecord refused startRecording")
                }

                mainHandler.post {
                    if (expectedSeq == sessionSeq && sessionActive && !vadStopRequested) {
                        onTranscribing?.invoke(false)
                        onListeningChanged?.invoke(true)
                    }
                }

                val vad = AudioVadEngine()
                val frameBuf = ShortArray(AudioVadEngine.FRAME_SAMPLES)
                var wasSpeaking = false

                while (!vadStopRequested && expectedSeq == sessionSeq && sessionActive) {
                    val read = activeRecord.read(frameBuf, 0, frameBuf.size)
                    if (read <= 0) {
                        if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_DEAD_OBJECT) {
                            break
                        }
                        continue
                    }
                    val (rms, event) = vad.processFrame(frameBuf, read)
                    when (event) {
                        AudioVadEngine.Event.Idle -> {
                            if (wasSpeaking) {
                                wasSpeaking = false
                                mainHandler.post {
                                    if (expectedSeq == sessionSeq && sessionActive) emitRms(0f)
                                }
                            }
                        }
                        AudioVadEngine.Event.SpeechActive -> {
                            wasSpeaking = true
                            speechDetectedInSession = true
                            val level = rms.coerceIn(0f, 1f)
                            mainHandler.post {
                                if (expectedSeq == sessionSeq && sessionActive) emitRms(level)
                            }
                        }
                        is AudioVadEngine.Event.UtteranceReady -> {
                            resultDelivered = true
                            // Stop hardware capture cleanly before network transcription
                            synchronized(vadLock) {
                                if (vadRecord === activeRecord) vadRecord = null
                            }
                            runCatching { activeRecord.stop() }
                            runCatching { activeRecord.release() }
                            runCatching { aec?.release() }
                            runCatching { ns?.release() }
                            record = null
                            aec = null
                            ns = null

                            val pcm = event.pcm16
                            val lang = activeLanguageTag
                            mainHandler.post {
                                if (expectedSeq != sessionSeq || !sessionActive || vadStopRequested) return@post
                                emitRms(0f)
                                onListeningChanged?.invoke(false)
                                onTranscribing?.invoke(true)
                                launchSilentTranscription(expectedSeq, pcm, lang)
                            }
                            return@Thread
                        }
                    }
                }
            } catch (t: Throwable) {
                if (!vadStopRequested && expectedSeq == sessionSeq && sessionActive) {
                    GuardianLog.error(
                        component = GuardianComponent.AUDIO,
                        message = "AudioRecord VAD capture failed",
                        throwable = t,
                        detail = "Silent VAD thread failed on session $expectedSeq",
                    )
                    mainHandler.post {
                        if (expectedSeq == sessionSeq && sessionActive && !vadStopRequested) {
                            sessionActive = false
                            emitRms(0f)
                            onTranscribing?.invoke(false)
                            onListeningChanged?.invoke(false)
                            val msg = errorMessage(SpeechRecognizer.ERROR_AUDIO)
                            onErrorCode?.invoke(SpeechRecognizer.ERROR_AUDIO, msg)
                            onError?.invoke(msg)
                        }
                    }
                }
            } finally {
                synchronized(vadLock) {
                    if (vadRecord === record) vadRecord = null
                }
                runCatching { record?.stop() }
                runCatching { record?.release() }
                runCatching { aec?.release() }
                runCatching { ns?.release() }
            }
        }, "ReetSilentVad-$expectedSeq").apply {
            isDaemon = true
        }
        synchronized(vadLock) {
            vadThread = thread
        }
        thread.start()
    }

    private fun createBestAudioRecord(sampleRate: Int, bufSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize,
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }

    private fun launchSilentTranscription(expectedSeq: Int, pcm: ShortArray, languageTag: String) {
        vadTranscribeJob?.cancel()
        vadTranscribeJob = vadScope.launch {
            val wav = AudioVadEngine.encodePcm16Wav(pcm, AudioVadEngine.SAMPLE_RATE)
            val outcome = SilentSpeechTranscriber.transcribeWav(context, wav, languageTag)
            mainHandler.post {
                if (expectedSeq != sessionSeq || vadStopRequested) return@post
                sessionActive = false
                emitRms(0f)
                onTranscribing?.invoke(false)
                onListeningChanged?.invoke(false)
                when (outcome) {
                    is SilentSpeechTranscriber.Result.Text -> {
                        onFinal?.invoke(outcome.transcript)
                    }
                    SilentSpeechTranscriber.Result.EmptyNoise -> {
                        onErrorCode?.invoke(SpeechRecognizer.ERROR_NO_MATCH, "")
                    }
                    is SilentSpeechTranscriber.Result.Failure -> {
                        onErrorCode?.invoke(SpeechRecognizer.ERROR_NETWORK, outcome.message)
                        onError?.invoke(outcome.message)
                    }
                }
            }
        }
    }

    private fun stopSilentVadSync() {
        vadStopRequested = true
        vadTranscribeJob?.cancel()
        vadTranscribeJob = null
        val rec: AudioRecord?
        val thread: Thread?
        synchronized(vadLock) {
            rec = vadRecord
            vadRecord = null
            thread = vadThread
            vadThread = null
        }
        runCatching { rec?.stop() }
        if (thread != null && thread !== Thread.currentThread() && thread.isAlive) {
            runCatching { thread.join(350L) }
        }
        runCatching { rec?.release() }
    }

    // -----------------------------------------------------------------------
    // 2. Fallback System SpeechRecognizer (only when no Gemini/Groq key saved)
    // -----------------------------------------------------------------------

    private fun startInternal(useOnDevice: Boolean, expectedSeq: Int) {
        if (expectedSeq != sessionSeq || !sessionActive) return
        cleanupRecognizer()
        resultDelivered = false
        speechDetectedInSession = false
        if (silentActivation) {
            suppressStartEarconBriefly()
        }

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
                GuardianLog.warning(
                    component = GuardianComponent.STT,
                    message = "Speech recognizer failed to start",
                    throwable = failure,
                    detail = "onDevice=$useOnDevice",
                )
                onErrorCode?.invoke(SpeechRecognizer.ERROR_CLIENT, msg)
                onError?.invoke(msg)
            }
    }

    private fun attachListener(speech: SpeechRecognizer, boundSeq: Int) {
        speech.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (boundSeq != sessionSeq || !sessionActive) return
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
                restoreSuppressedEarconStreams()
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
                if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                    error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                ) {
                    GuardianLog.warning(
                        component = GuardianComponent.STT,
                        message = "Speech recognition error: $msg",
                        detail = "SpeechRecognizer code=$error; onDevice=$usingOnDevice",
                    )
                }
                onErrorCode?.invoke(error, msg)
                onError?.invoke(msg)
            }

            override fun onResults(results: Bundle?) {
                if (boundSeq != sessionSeq) return
                restoreSuppressedEarconStreams()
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

    /** Stops the active utterance/VAD cleanly and releases hardware resources synchronously. */
    fun stop() {
        if (!usingSilentVad && silentActivation && (sessionActive || recognizerBusyInService)) {
            suppressEarconBriefly()
        }
        stopActiveCaptureSync()
        cleanupRecognizer()
    }

    private fun stopActiveCaptureSync() {
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
        sessionSeq++
        sessionActive = false
        resultDelivered = false
        speechDetectedInSession = false
        stopSilentVadSync()
        usingSilentVad = false
        emitRms(0f)
        onTranscribing?.invoke(false)
        onListeningChanged?.invoke(false)
    }

    fun destroy() {
        usingOnDevice = false
        stopActiveCaptureSync()
        cleanupRecognizer()
        restoreSuppressedEarconStreams()
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { vadScope.cancel() }
    }

    private fun suppressStartEarconBriefly() = suppressEarconBriefly()

    private fun suppressEarconBriefly() {
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull() ?: return
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        mainHandler.removeCallbacks(unmuteRunnable)
        runCatching {
            val assistantStream = runCatching {
                AudioManager::class.java.getField("STREAM_ASSISTANT").getInt(null)
            }.getOrNull()
            val targetStreams = listOfNotNull(
                AudioManager.STREAM_MUSIC,
                AudioManager.STREAM_RING,
                AudioManager.STREAM_SYSTEM,
                AudioManager.STREAM_NOTIFICATION,
                AudioManager.STREAM_ACCESSIBILITY,
                assistantStream,
            )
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
        private const val EARCON_MUTE_MAX_MS = 900L
        private const val RESTART_AFTER_CLEAN_DELAY_MS = 70L
        private const val RESTART_AFTER_ACTIVE_DELAY_MS = 160L
        const val UNAVAILABLE_MESSAGE =
            "Voice recognition is device par available nahi hai — Chat me type karke use karein."
    }
}

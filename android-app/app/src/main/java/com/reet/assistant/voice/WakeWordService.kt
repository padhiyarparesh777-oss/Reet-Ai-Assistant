package com.reet.assistant.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.reet.assistant.MainActivity
import com.reet.assistant.R
import com.reet.assistant.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class WakeWordService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var prefs: AppPreferences
    private var recognizer: SpeechRecognizer? = null
    private var isListening = false
    private var isStopped = false
    private var lastPartialCandidates: List<String> = emptyList()
    private var lastWakeTriggeredAt = 0L

    private val restartRunnable = Runnable {
        if (!isStopped) startListeningCycle()
    }

    override fun onCreate() {
        super.onCreate()
        prefs = AppPreferences(applicationContext)
        ensureChannel()

        serviceScope.launch {
            WakeWordBus.isPausedFlow
                .distinctUntilChanged()
                .collect { paused ->
                    if (isStopped) return@collect
                    if (paused) {
                        pauseRecognizer()
                    } else {
                        scheduleRestart(350L)
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs.wakeWordEnabled = false
            WakeWordBus.emitStoppedExternally()
            WakeWordBus.emitStatus("Wake Word OFF.")
            stopCleanly()
            return START_NOT_STICKY
        }

        if (!hasRecordPermission()) {
            prefs.wakeWordEnabled = false
            WakeWordBus.emitStoppedExternally()
            WakeWordBus.emitStatus("Microphone permission needed for Wake Word.")
            stopCleanly()
            return START_NOT_STICKY
        }

        try {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: Exception) {
            prefs.wakeWordEnabled = false
            WakeWordBus.emitStoppedExternally()
            WakeWordBus.emitStatus("Wake Word foreground start blocked: ${e.message ?: "Denied"}")
            stopCleanly()
            return START_NOT_STICKY
        }

        isStopped = false
        WakeWordBus.setServiceRunning(true)
        if (!WakeWordBus.isPausedNow()) {
            scheduleRestart(250L)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isStopped = true
        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()
        serviceScope.cancel()
        WakeWordBus.setServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun pauseRecognizer() {
        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()
    }

    private fun scheduleRestart(delayMs: Long) {
        if (isStopped || WakeWordBus.isPausedNow()) return
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private fun destroyRecognizer() {
        isListening = false
        lastPartialCandidates = emptyList()
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    private fun createBestSpeechRecognizer(): SpeechRecognizer? {
        return try {
            when {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(this) ->
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
                SpeechRecognizer.isRecognitionAvailable(this) ->
                    SpeechRecognizer.createSpeechRecognizer(this)
                else -> null
            }
        } catch (_: Exception) {
            if (SpeechRecognizer.isRecognitionAvailable(this)) {
                SpeechRecognizer.createSpeechRecognizer(this)
            } else {
                null
            }
        }
    }

    private fun startListeningCycle() {
        if (isStopped || isListening || WakeWordBus.isPausedNow() || !hasRecordPermission()) return
        destroyRecognizer()

        val sr = createBestSpeechRecognizer()
        if (sr == null) {
            WakeWordBus.emitStatus("Speech recognition service unavailable on this device.")
            prefs.wakeWordEnabled = false
            WakeWordBus.emitStoppedExternally()
            stopCleanly()
            return
        }

        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {}

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                isListening = false
            }

            override fun onError(error: Int) {
                isListening = false
                if (!handleCandidates(lastPartialCandidates)) {
                    val delay = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 350L
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_CLIENT -> 900L
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            prefs.wakeWordEnabled = false
                            WakeWordBus.emitStoppedExternally()
                            WakeWordBus.emitStatus("Microphone permission revoked for Wake Word.")
                            stopCleanly()
                            return
                        }
                        else -> 1200L
                    }
                    scheduleRestart(delay)
                }
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val candidates = if (list.isNotEmpty()) list else lastPartialCandidates
                if (!handleCandidates(candidates)) {
                    scheduleRestart(300L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                if (list.isNotEmpty()) {
                    lastPartialCandidates = list
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        recognizer = sr
        val listenIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
        }

        try {
            sr.startListening(listenIntent)
        } catch (_: Exception) {
            isListening = false
            scheduleRestart(1200L)
        }
    }

    private fun handleCandidates(candidates: List<String>): Boolean {
        if (candidates.isEmpty() || WakeWordBus.isPausedNow()) return false
        val now = System.currentTimeMillis()
        if (now - lastWakeTriggeredAt < 1800L) return false

        val matched = WakeWordMatcher.findBestMatch(
            alternatives = candidates,
            rawPhrases = prefs.wakeWordPhrases,
            smartPhonetic = prefs.wakeWordSmartMatch,
        ) ?: return false

        lastWakeTriggeredAt = now
        pauseRecognizer()
        WakeWordBus.emitWake(
            WakeEvent(
                matchedPhrase = matched.matchedPhrase,
                trailingCommand = matched.trailingCommand,
                triggeredAt = now,
            )
        )
        // If Reet doesn't immediately pause for voice/TTS within 1.5s, resume listening cleanly.
        scheduleRestart(1600L)
        return true
    }

    private fun stopCleanly() {
        isStopped = true
        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()
        WakeWordBus.setServiceRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Reet Wake Word",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Keeps 'Hello Reet' / 'Reet' hands-free wake word active."
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            200,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, WakeWordService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            201,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Reet Wake Word Active")
            .setContentText("Say \"Hello Reet\" or \"Reet\" anytime")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_launcher_foreground),
                    "Stop",
                    stopPending,
                ).build()
            )
            .build()
    }

    companion object {
        const val CHANNEL_ID = "reet_wake_word"
        const val NOTIFICATION_ID = 4041
        const val ACTION_STOP = "com.reet.assistant.action.STOP_WAKE_WORD"

        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WakeWordService::class.java).apply {
                action = ACTION_STOP
            }
            // Prefer stopService(): starting a service from background can throw
            // ForegroundServiceStartNotAllowedException / IllegalStateException on newer targets.
            try {
                context.stopService(Intent(context, WakeWordService::class.java))
            } catch (_: Exception) {
                try {
                    context.startService(intent)
                } catch (_: Exception) {
                    // Best-effort; service may already be stopped.
                }
            }
        }
    }
}

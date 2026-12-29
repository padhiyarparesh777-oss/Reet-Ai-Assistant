package com.reet.reetu2.assist

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import com.reet.reetu2.MainActivity
import com.reet.reetu2.ReetApp
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.phone.ReetQuickTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Top-level Android Digital Assistant service so REET AI / JARVIS AI appears in
 * Settings -> Apps -> Default apps -> Digital assistant app (`RoleManager.ROLE_ASSISTANT`).
 */
class ReetVoiceInteractionService : VoiceInteractionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onReady() {
        super.onReady()
        scope.launch {
            val settings = runCatching { (application as ReetApp).settingsRepository.current() }.getOrNull()
            if (settings?.floatingPetEnabled == true && Settings.canDrawOverlays(this@ReetVoiceInteractionService)) {
                ReetFloatingPetService.start(this@ReetVoiceInteractionService)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

class ReetVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        ReetVoiceInteractionSession(this)
}

/**
 * Invoked immediately when the user triggers Android's hardware/gesture Digital Assistant
 * shortcut (power-button hold, home long-press, corner swipe, or headset assist key).
 */
class ReetVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        setUiEnabled(false)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            putExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, true)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
        }
        val launched = runCatching {
            startAssistantActivity(launchIntent)
            true
        }.getOrElse {
            sendBalPendingIntent(context, launchIntent)
        }
        if (!launched) {
            runCatching { context.startActivity(launchIntent) }
        }
        finish()
    }

    private fun sendBalPendingIntent(ctx: Context, intent: Intent): Boolean = runCatching {
        val creatorBundle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
        } else {
            null
        }
        val pi = PendingIntent.getActivity(
            ctx,
            ((SystemClock.elapsedRealtime() and 0x7FFF) + 900).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            creatorBundle,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val senderBundle = ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
            pi.send(ctx, 0, null, null, null, null, senderBundle)
        } else {
            pi.send()
        }
        true
    }.getOrDefault(false)
}

/**
 * RecognitionService declaration required alongside [ReetVoiceInteractionService] for Android
 * Digital Assistant qualification. Safely delegates to a non-self system/on-device recognizer
 * so selecting REET AI as Default Assistant never causes self-recursion.
 */
class ReetRecognitionService : RecognitionService() {

    private var delegate: SpeechRecognizer? = null

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        val cb = listener ?: return
        cleanupDelegate()
        val externalComponent = findExternalRecognitionComponent(this)
        val speech = runCatching {
            when {
                externalComponent != null -> SpeechRecognizer.createSpeechRecognizer(this, externalComponent)
                SpeechRecognizer.isOnDeviceRecognitionAvailable(this) ->
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
                else -> null
            }
        }.getOrNull()
        if (speech == null) {
            runCatching { cb.error(SpeechRecognizer.ERROR_CLIENT) }
            return
        }
        delegate = speech
        speech.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                runCatching { cb.readyForSpeech(params ?: Bundle.EMPTY) }
            }

            override fun onBeginningOfSpeech() {
                runCatching { cb.beginningOfSpeech() }
            }

            override fun onRmsChanged(rmsdB: Float) {
                runCatching { cb.rmsChanged(rmsdB) }
            }

            override fun onBufferReceived(buffer: ByteArray?) {
                if (buffer != null) runCatching { cb.bufferReceived(buffer) }
            }

            override fun onEndOfSpeech() {
                runCatching { cb.endOfSpeech() }
            }

            override fun onError(error: Int) {
                cleanupDelegate()
                runCatching { cb.error(error) }
            }

            override fun onResults(results: Bundle?) {
                cleanupDelegate()
                runCatching { cb.results(results ?: Bundle.EMPTY) }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                runCatching { cb.partialResults(partialResults ?: Bundle.EMPTY) }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        runCatching {
            speech.startListening(recognizerIntent ?: Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH))
        }.onFailure {
            cleanupDelegate()
            runCatching { cb.error(SpeechRecognizer.ERROR_CLIENT) }
        }
    }

    override fun onCancel(listener: Callback?) {
        cleanupDelegate()
    }

    override fun onStopListening(listener: Callback?) {
        runCatching { delegate?.stopListening() }
    }

    override fun onDestroy() {
        cleanupDelegate()
        super.onDestroy()
    }

    private fun cleanupDelegate() {
        val current = delegate
        delegate = null
        runCatching {
            current?.cancel()
            current?.destroy()
        }
    }

    companion object {
        private val PREFERRED_RECOGNIZER_PACKAGES = listOf(
            "com.google.android.tts",
            "com.google.android.as",
            "com.google.android.googlequicksearchbox",
        )

        /**
         * Resolves a system/Google [RecognitionService] outside this app's own package so
         * registering [ReetRecognitionService] for `ROLE_ASSISTANT` never loops back on itself.
         */
        fun findExternalRecognitionComponent(context: Context): ComponentName? {
            val matches = runCatching {
                val query = Intent(SERVICE_INTERFACE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.queryIntentServices(
                        query,
                        PackageManager.ResolveInfoFlags.of(0L),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.queryIntentServices(query, 0)
                }
            }.getOrNull().orEmpty()
                .mapNotNull { it.serviceInfo }
                .filter { info ->
                    info.packageName != context.packageName && info.enabled
                }
            if (matches.isEmpty()) return null
            val preferred = PREFERRED_RECOGNIZER_PACKAGES.firstNotNullOfOrNull { pkg ->
                matches.firstOrNull { it.packageName == pkg }
            } ?: matches.first()
            return ComponentName(preferred.packageName, preferred.name)
        }
    }
}

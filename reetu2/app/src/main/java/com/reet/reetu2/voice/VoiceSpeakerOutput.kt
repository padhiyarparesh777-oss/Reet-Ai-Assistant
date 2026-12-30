package com.reet.reetu2.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.media.audiofx.LoudnessEnhancer
import android.os.Build

/**
 * Routes REET/JARVIS speech to the phone's main bottom loudspeaker instead of the top
 * earpiece whenever no wired/Bluetooth headset is connected, and boosts speech loudness.
 *
 * - One-shot TTS uses the media usage path (`USAGE_MEDIA`) with an explicit built-in speaker
 *   preference when no headset is connected.
 * - Gemini Live duplex sessions use `USAGE_VOICE_COMMUNICATION` together with an explicit
 *   communication-device selection of the built-in speaker, so Android's hardware echo
 *   canceller keeps a valid output reference while audio still plays from the bottom speaker.
 */
internal object VoiceSpeakerOutput {

    /** LoudnessEnhancer gain in millibels for built-in speaker playback (1000 mB = +10 dB). */
    internal const val LOUDNESS_BOOST_MB = 1000

    /** Gentle LoudnessEnhancer gain when headphones or Bluetooth are active (+3 dB). */
    internal const val HEADSET_LOUDNESS_BOOST_MB = 300

    internal const val SPEAKER_PCM_BOOST = 2.0f
    internal const val HEADSET_PCM_BOOST = 1.25f

    /** Media-path attributes for one-shot TTS playback through the main loudspeaker. */
    fun loudspeakerAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    /** Communication-path attributes for duplex Live audio (keeps hardware AEC aligned). */
    fun liveDuplexAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    fun hasExternalAudioOutput(audioManager: AudioManager): Boolean {
        val outputs = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull()
            ?: return false
        return outputs.any { dev ->
            when {
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    dev.type == AudioDeviceInfo.TYPE_HEARING_AID -> true
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                    dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                    ) -> true
                else -> false
            }
        }
    }

    fun pcmBoostGain(context: Context): Float {
        val am = runCatching {
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }.getOrNull() ?: return SPEAKER_PCM_BOOST
        return if (hasExternalAudioOutput(am)) HEADSET_PCM_BOOST else SPEAKER_PCM_BOOST
    }

    /**
     * Routes one-shot TTS to the built-in bottom loudspeaker when no wired/Bluetooth headset
     * is active, maximizes track volume, and attaches a best-effort [LoudnessEnhancer].
     * Call before `track.play()` so device selection applies to the first frame.
     */
    fun routeToLoudspeaker(context: Context, track: AudioTrack): LoudnessEnhancer? =
        route(context, track, liveDuplex = false)

    /**
     * Routes a Gemini Live duplex track to the built-in bottom loudspeaker and selects it as
     * the active communication device on Android 12+ so hardware AEC keeps its echo reference.
     */
    fun routeLiveDuplexToLoudspeaker(context: Context, track: AudioTrack): LoudnessEnhancer? =
        route(context, track, liveDuplex = true)

    private fun route(context: Context, track: AudioTrack, liveDuplex: Boolean): LoudnessEnhancer? {
        val audioManager = runCatching {
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }.getOrNull()
        val externalConnected = audioManager?.let { hasExternalAudioOutput(it) } ?: false

        if (!externalConnected && audioManager != null) {
            runCatching {
                val speaker = audioManager
                    .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (speaker != null) {
                    track.setPreferredDevice(speaker)
                }
                if (liveDuplex && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val commSpeaker = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (commSpeaker != null) {
                        audioManager.setCommunicationDevice(commSpeaker)
                    }
                }
            }
        }
        runCatching { track.setVolume(AudioTrack.getMaxVolume()) }
        return runCatching {
            LoudnessEnhancer(track.audioSessionId).apply {
                setTargetGain(if (externalConnected) HEADSET_LOUDNESS_BOOST_MB else LOUDNESS_BOOST_MB)
                enabled = true
            }
        }.getOrNull()
    }

    fun clearCommunicationRouting(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.clearCommunicationDevice()
            }
        }
    }

    fun release(enhancer: LoudnessEnhancer?) {
        if (enhancer == null) return
        runCatching { enhancer.enabled = false }
        runCatching { enhancer.release() }
    }
}

package com.reet.reetu2.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.media.audiofx.LoudnessEnhancer

/**
 * Routes REET/JARVIS speech to the phone's main bottom loudspeaker instead of the top
 * earpiece, and boosts speech loudness.
 *
 * `USAGE_VOICE_COMMUNICATION` / `USAGE_ASSISTANT` can be routed by Android to the earpiece
 * (top speaker) when no communication device is selected, which makes Gemini Live/TTS sound
 * very quiet. `USAGE_MEDIA` uses the media path (main speaker) and we explicitly prefer the
 * built-in speaker when available; a [LoudnessEnhancer] adds a safe gain on top of full
 * track volume so replies stay clearly audible.
 */
internal object VoiceSpeakerOutput {

    /** LoudnessEnhancer gain in millibels (1000 mB = 10 dB). */
    internal const val LOUDNESS_BOOST_MB = 1000

    fun loudspeakerAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    /**
     * Prefers the built-in bottom loudspeaker, sets full track volume, and attaches a
     * best-effort [LoudnessEnhancer]. Call before `track.play()` so device selection applies
     * to the first frame. Returns the enhancer (may be null if unsupported) which the caller
     * must release together with the track.
     */
    fun routeToLoudspeaker(context: Context, track: AudioTrack): LoudnessEnhancer? {
        runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val speaker = audioManager
                ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            if (speaker != null) {
                track.setPreferredDevice(speaker)
            }
        }
        runCatching { track.setVolume(1.0f) }
        return runCatching {
            LoudnessEnhancer(track.audioSessionId).apply {
                setTargetGain(LOUDNESS_BOOST_MB)
                enabled = true
            }
        }.getOrNull()
    }

    fun release(enhancer: LoudnessEnhancer?) {
        if (enhancer == null) return
        runCatching { enhancer.enabled = false }
        runCatching { enhancer.release() }
    }
}

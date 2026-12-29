package com.reet.reetu2.audio

import android.os.SystemClock

/**
 * Thread-safe (lock-guarded) process-local bridge carrying live voice energy
 * from [com.reet.reetu2.voice.SpeechInput] (microphone RMS while listening) and
 * [com.reet.reetu2.voice.GeminiLiveSession] (real-time FFT + waveform while speaking)
 * to the OpenGL energy core renderer and floating overlay orb.
 */
object OrbAudioBus {

    enum class Source { NONE, LISTENING, SPEAKING }

    data class Snapshot(
        val amplitude: Float = 0f,
        val bass: Float = 0f,
        val mid: Float = 0f,
        val treble: Float = 0f,
        val source: Source = Source.NONE,
        val hasSpectrum: Boolean = false,
        val ageMs: Long = Long.MAX_VALUE,
    )

    private val lock = Any()
    private var amplitude = 0f
    private var bass = 0f
    private var mid = 0f
    private var treble = 0f
    private var source = Source.NONE
    private var hasSpectrum = false
    private var updatedAt = 0L
    private var waveformAt = 0L

    // Envelope-derived listening bands (SpeechRecognizer only exposes RMS).
    private var listenBass = 0f
    private var listenMid = 0f
    private var listenTreble = 0f
    private var previousRms = 0f

    fun publishListening(rms: Float) {
        synchronized(lock) {
            val a = rms.coerceIn(0f, 1f)
            listenBass += (a - listenBass) * 0.18f
            listenMid += (a - listenMid) * 0.35f
            val transient = (a - previousRms).coerceAtLeast(0f)
            val trebleTarget = (a * 0.35f + transient * 2.4f).coerceIn(0f, 1f)
            listenTreble += (trebleTarget - listenTreble) * 0.55f
            previousRms = a
            amplitude = a
            bass = listenBass
            mid = listenMid
            treble = listenTreble
            source = Source.LISTENING
            hasSpectrum = false
            updatedAt = SystemClock.elapsedRealtime()
        }
    }

    fun publishSpeakingWaveform(waveform: ByteArray?) {
        val rms = CoreAudioAnalysis.rmsFromWaveform(waveform)
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            amplitude = rms
            waveformAt = now
            source = Source.SPEAKING
            updatedAt = now
        }
    }

    fun publishSpeakingFft(fft: ByteArray?, sampleRate: Int) {
        val bands = CoreAudioAnalysis.bandsFromFft(fft, waveform = null, sampleRate = sampleRate)
        publishSpeakingBands(bands)
    }

    /** Publishes directly analyzed PCM spectral bands while VoxCPM AudioTrack plays. */
    fun publishSpeakingBands(bands: AudioBands) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            bass = bands.bass
            mid = bands.mid
            treble = bands.treble
            amplitude = bands.amplitude
            hasSpectrum = true
            source = Source.SPEAKING
            updatedAt = now
        }
    }

    fun clearListening() {
        synchronized(lock) {
            if (source != Source.LISTENING) return
            source = Source.NONE
            amplitude = 0f
            bass = 0f
            mid = 0f
            treble = 0f
            hasSpectrum = false
            listenBass = 0f
            listenMid = 0f
            listenTreble = 0f
            previousRms = 0f
            updatedAt = SystemClock.elapsedRealtime()
        }
    }

    fun clearSpeaking() {
        synchronized(lock) {
            if (source != Source.SPEAKING) return
            source = Source.NONE
            amplitude = 0f
            bass = 0f
            mid = 0f
            treble = 0f
            hasSpectrum = false
            waveformAt = 0L
            updatedAt = SystemClock.elapsedRealtime()
        }
    }

    fun clearAll() {
        synchronized(lock) {
            source = Source.NONE
            amplitude = 0f
            bass = 0f
            mid = 0f
            treble = 0f
            hasSpectrum = false
            waveformAt = 0L
            listenBass = 0f
            listenMid = 0f
            listenTreble = 0f
            previousRms = 0f
            updatedAt = SystemClock.elapsedRealtime()
        }
    }

    fun snapshot(): Snapshot = synchronized(lock) {
        val age = if (source == Source.NONE) {
            Long.MAX_VALUE
        } else {
            (SystemClock.elapsedRealtime() - updatedAt).coerceAtLeast(0L)
        }
        Snapshot(
            amplitude = amplitude,
            bass = bass,
            mid = mid,
            treble = treble,
            source = source,
            hasSpectrum = hasSpectrum,
            ageMs = age,
        )
    }
}

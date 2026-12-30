package com.reet.reetu2.audio

import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Normalized amplitude + spectral bands driving the 3D particle core.
 * All values are clamped to 0f..1f.
 */
data class AudioBands(
    val amplitude: Float = 0f,
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treble: Float = 0f,
)

/**
 * Pure-Kotlin audio analysis helpers shared by the OpenGL core renderer,
 * the floating overlay orb, and JVM unit tests.
 */
object CoreAudioAnalysis {

    /**
     * Converts Android [android.media.audiofx.Visualizer] unsigned 8-bit waveform
     * samples (centered around 128) into a normalized RMS amplitude.
     */
    fun rmsFromWaveform(waveform: ByteArray?): Float {
        if (waveform == null || waveform.isEmpty()) return 0f
        var sum = 0.0
        for (b in waveform) {
            val v = ((b.toInt() and 0xFF) - 128) / 128.0
            sum += v * v
        }
        val rms = sqrt(sum / waveform.size).toFloat()
        return (rms * 1.75f).coerceIn(0f, 1f)
    }

    /**
     * Extracts bass (35-220 Hz), mid (220-1800 Hz) and treble (1.8-7 kHz) energy
     * from a Visualizer FFT magnitude byte array. When waveform samples are also
     * available, their true RMS is used as amplitude; otherwise spectral energy
     * provides the amplitude estimate.
     */
    fun bandsFromFft(
        fft: ByteArray?,
        waveform: ByteArray? = null,
        sampleRate: Int = 44100,
    ): AudioBands {
        val waveRms = rmsFromWaveform(waveform)
        if (fft == null || fft.isEmpty()) {
            return AudioBands(amplitude = waveRms)
        }
        val bins = fft.size
        if (bins < 2) return AudioBands(amplitude = waveRms)
        val sr = if (sampleRate in 8000..192000) sampleRate.toFloat() else 44100f
        // Visualizer FFT has captureSize/2 bins spanning 0..Nyquist (sampleRate/2).
        val binHz = sr / (bins * 2f)

        fun averageBand(minHz: Float, maxHz: Float): Float {
            val lo = (minHz / binHz).toInt().coerceIn(1, bins - 1)
            val hi = (maxHz / binHz).toInt().coerceIn(lo, bins - 1)
            var sum = 0f
            var count = 0
            for (i in lo..hi) {
                sum += (fft[i].toInt() and 0xFF) / 255f
                count++
            }
            return if (count == 0) 0f else sum / count
        }

        fun perceptual(raw: Float): Float = sqrt(raw.coerceIn(0f, 1f))

        val bass = perceptual(averageBand(35f, 220f))
        val mid = perceptual(averageBand(220f, 1800f))
        val treble = perceptual(averageBand(1800f, 7000f))
        val spectralAmp = (bass * 0.42f + mid * 0.42f + treble * 0.16f).coerceIn(0f, 1f)
        val amplitude = if (waveRms > 0.03f) waveRms else (spectralAmp * 1.2f).coerceIn(0f, 1f)
        return AudioBands(
            amplitude = amplitude,
            bass = bass,
            mid = mid,
            treble = treble,
        )
    }

    /**
     * Lightweight amplitude-derived band estimate used while the Android
     * SpeechRecognizer reports only microphone RMS (no FFT available).
     */
    fun bandsFromRms(rms: Float): AudioBands {
        val a = rms.coerceIn(0f, 1f)
        return AudioBands(
            amplitude = a,
            bass = a * 0.65f,
            mid = a * 0.85f,
            treble = a * 0.35f,
        )
    }

    /**
     * Computes real-time amplitude and bass/mid/treble energy directly from 24 kHz PCM
     * float output frames without requiring Android's capture Visualizer permission.
     */
    fun bandsFromPcmFloat(
        samples: FloatArray,
        offset: Int = 0,
        count: Int = samples.size - offset,
        sampleRate: Int = 24_000,
    ): AudioBands {
        if (count <= 0 || offset < 0 || offset + count > samples.size) return AudioBands()
        val sr = sampleRate.coerceIn(8_000, 96_000).toFloat()
        val alphaLow = (2f * Math.PI.toFloat() * 240f / sr).coerceIn(0.01f, 0.5f)
        val alphaMid = (2f * Math.PI.toFloat() * 1900f / sr).coerceIn(0.05f, 0.7f)
        var lpLow = 0f
        var lpMid = 0f
        var sumTotal = 0.0
        var sumBass = 0.0
        var sumMid = 0.0
        var sumTreble = 0.0
        val end = offset + count
        for (i in offset until end) {
            val s = samples[i]
            lpLow += alphaLow * (s - lpLow)
            lpMid += alphaMid * (s - lpMid)
            val midSample = lpMid - lpLow
            val highSample = s - lpMid
            sumTotal += s * s
            sumBass += lpLow * lpLow
            sumMid += midSample * midSample
            sumTreble += highSample * highSample
        }
        val invN = 1.0 / count
        val amp = (sqrt(sumTotal * invN).toFloat() * 2.1f).coerceIn(0f, 1f)
        val bass = (sqrt(sumBass * invN).toFloat() * 2.6f).coerceIn(0f, 1f)
        val mid = (sqrt(sumMid * invN).toFloat() * 2.4f).coerceIn(0f, 1f)
        val treble = (sqrt(sumTreble * invN).toFloat() * 3.0f).coerceIn(0f, 1f)
        return AudioBands(amplitude = amp, bass = bass, mid = mid, treble = treble)
    }

    /**
     * Computes real-time amplitude and bass/mid/treble bands directly from streamed
     * mono 16-bit PCM frames (e.g., 48 kHz VoxCPM audio output).
     */
    fun bandsFromPcm16(
        samples: ShortArray,
        offset: Int = 0,
        count: Int = samples.size - offset,
        sampleRate: Int = 48_000,
    ): AudioBands {
        if (count <= 0 || offset < 0 || offset + count > samples.size) return AudioBands()
        val sr = sampleRate.coerceIn(8_000, 96_000).toFloat()
        val alphaLow = (2f * Math.PI.toFloat() * 240f / sr).coerceIn(0.01f, 0.5f)
        val alphaMid = (2f * Math.PI.toFloat() * 1900f / sr).coerceIn(0.05f, 0.7f)
        var lpLow = 0f
        var lpMid = 0f
        var sumTotal = 0.0
        var sumBass = 0.0
        var sumMid = 0.0
        var sumTreble = 0.0
        val end = offset + count
        for (i in offset until end) {
            val s = samples[i] / 32768f
            lpLow += alphaLow * (s - lpLow)
            lpMid += alphaMid * (s - lpMid)
            val midSample = lpMid - lpLow
            val highSample = s - lpMid
            sumTotal += s * s
            sumBass += lpLow * lpLow
            sumMid += midSample * midSample
            sumTreble += highSample * highSample
        }
        val invN = 1.0 / count
        val amp = (sqrt(sumTotal * invN).toFloat() * 2.1f).coerceIn(0f, 1f)
        val bass = (sqrt(sumBass * invN).toFloat() * 2.6f).coerceIn(0f, 1f)
        val mid = (sqrt(sumMid * invN).toFloat() * 2.4f).coerceIn(0f, 1f)
        val treble = (sqrt(sumTreble * invN).toFloat() * 3.0f).coerceIn(0f, 1f)
        return AudioBands(amplitude = amp, bass = bass, mid = mid, treble = treble)
    }

    /**
     * Speech-cadence fallback used when the core is in SPEAKING state but the
     * platform Visualizer is unavailable or still warming up.
     */
    fun syntheticSpeechBands(timeSec: Float): AudioBands {
        val syllable = (
            0.55f +
                0.35f * sin(timeSec * 9.3f) * sin(timeSec * 3.1f + 0.7f) +
                0.10f * sin(timeSec * 21.7f)
            ).coerceIn(0f, 1f)
        val amp = (0.38f + 0.48f * syllable).coerceIn(0f, 1f)
        val bass = (amp * (0.55f + 0.20f * sin(timeSec * 4.7f))).coerceIn(0f, 1f)
        val mid = (amp * (0.68f + 0.22f * sin(timeSec * 6.1f + 1.1f))).coerceIn(0f, 1f)
        val treble = (amp * (0.25f + 0.22f * sin(timeSec * 13.7f + 0.3f))).coerceIn(0f, 1f)
        return AudioBands(amp, bass, mid, treble)
    }
}

package com.reet.reetu2.voice

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure-Kotlin acoustic Voice Activity Detector (VAD) + pre-roll ring buffer.
 *
 * Replaces polling Android SpeechRecognizer loops during silence:
 * - Continuously keeps AudioRecord open silently with ZERO chime and ZERO restarts.
 * - Adapts ambient noise floor continuously when idle.
 * - Buffers [PRE_ROLL_FRAMES] (560ms) before speech onset so first syllables ("Hey Reet",
 *   "Hey Jarvis", "Instagram") are never clipped.
 * - Emits [Event.UtteranceReady] only when real sustained voice (`>= MIN_VOICED_FRAMES`)
 *   finishes with a natural pause (`>= TRAILING_SILENCE_FRAMES`).
 */
class AudioVadEngine(
    private val sampleRate: Int = SAMPLE_RATE,
    private val minSpeechRms: Float = MIN_SPEECH_RMS,
    private val minVoicedFrames: Int = MIN_VOICED_FRAMES,
    private val trailingSilenceFrames: Int = TRAILING_SILENCE_FRAMES,
    private val maxUtteranceFrames: Int = MAX_UTTERANCE_FRAMES,
) {

    sealed class Event {
        data object Idle : Event()
        data object SpeechActive : Event()
        data class UtteranceReady(val pcm16: ShortArray) : Event()
    }

    private val preRoll = ArrayDeque<ShortArray>(PRE_ROLL_FRAMES + 2)
    private val captured = ArrayList<ShortArray>(128)

    private var frameCount = 0
    private var noiseFloorRms = 0.012f
    private var onsetStreak = 0
    private var inSpeech = false
    private var voicedFrames = 0
    private var silentRun = 0
    private var peakRms = 0f

    val isSpeechActive: Boolean get() = inSpeech
    val currentNoiseFloor: Float get() = noiseFloorRms

    fun reset() {
        preRoll.clear()
        captured.clear()
        frameCount = 0
        noiseFloorRms = 0.012f
        onsetStreak = 0
        inSpeech = false
        voicedFrames = 0
        silentRun = 0
        peakRms = 0f
    }

    /**
     * Feeds one 20ms frame (`samples`) and returns the VAD state transition.
     * Note: copies incoming array internally so callers can safely reuse their AudioRecord read buffer.
     */
    fun processFrame(samples: ShortArray, count: Int = samples.size): Pair<Float, Event> {
        if (count <= 0) return 0f to Event.Idle
        val frameCopy = samples.copyOf(count)
        val rms = computeNormalizedRms(frameCopy, count)
        frameCount++

        val entryThreshold = max(minSpeechRms, noiseFloorRms * SPEECH_ENTRY_MULT)
        val exitThreshold = max(minSpeechRms * 0.68f, noiseFloorRms * SPEECH_EXIT_MULT)

        if (!inSpeech) {
            if (frameCount <= CALIBRATION_FRAMES) {
                noiseFloorRms = if (frameCount == 1) {
                    rms.coerceIn(0.004f, 0.08f)
                } else {
                    (noiseFloorRms * 0.72f + rms * 0.28f).coerceIn(0.004f, 0.08f)
                }
            } else if (rms < entryThreshold) {
                noiseFloorRms = (noiseFloorRms * 0.96f + rms * 0.04f).coerceIn(0.004f, 0.08f)
            }

            pushPreRoll(frameCopy)

            if (frameCount > CALIBRATION_FRAMES && rms >= entryThreshold) {
                onsetStreak++
                if (onsetStreak >= ONSET_CONFIRM_FRAMES) {
                    inSpeech = true
                    voicedFrames = onsetStreak
                    silentRun = 0
                    peakRms = rms
                    captured.clear()
                    preRoll.forEach { captured.add(it) }
                    preRoll.clear()
                    return rms to Event.SpeechActive
                }
            } else {
                onsetStreak = 0
            }
            return rms to Event.Idle
        }

        // Currently capturing active speech
        captured.add(frameCopy)
        if (rms > peakRms) peakRms = rms
        if (rms >= exitThreshold) {
            voicedFrames++
            silentRun = 0
        } else {
            silentRun++
        }

        val doneBySilence = silentRun >= trailingSilenceFrames
        val doneByMax = captured.size >= maxUtteranceFrames
        if (doneBySilence || doneByMax) {
            val validSpeech = voicedFrames >= minVoicedFrames && peakRms >= minSpeechRms * 1.15f
            val pcm = if (validSpeech) flattenCaptured() else null
            resetAfterUtterance(preserveNoiseFloor = true)
            return if (pcm != null) {
                rms to Event.UtteranceReady(pcm)
            } else {
                rms to Event.Idle
            }
        }
        return rms to Event.SpeechActive
    }

    private fun pushPreRoll(frame: ShortArray) {
        if (preRoll.size >= PRE_ROLL_FRAMES) {
            preRoll.removeFirst()
        }
        preRoll.addLast(frame)
    }

    private fun flattenCaptured(): ShortArray {
        val total = captured.sumOf { it.size }
        val out = ShortArray(total)
        var pos = 0
        for (chunk in captured) {
            System.arraycopy(chunk, 0, out, pos, chunk.size)
            pos += chunk.size
        }
        return out
    }

    private fun resetAfterUtterance(preserveNoiseFloor: Boolean) {
        val savedNoise = noiseFloorRms
        preRoll.clear()
        captured.clear()
        onsetStreak = 0
        inSpeech = false
        voicedFrames = 0
        silentRun = 0
        peakRms = 0f
        noiseFloorRms = if (preserveNoiseFloor) savedNoise else 0.012f
        frameCount = CALIBRATION_FRAMES + 1
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val FRAME_SAMPLES = 320 // 20ms @ 16kHz
        private const val PRE_ROLL_FRAMES = 28 // 560ms pre-roll
        private const val CALIBRATION_FRAMES = 8 // 160ms initial floor calibration
        private const val ONSET_CONFIRM_FRAMES = 4 // 80ms sustained speech to trigger
        private const val MIN_VOICED_FRAMES = 10 // >= 200ms of active speech energy
        private const val TRAILING_SILENCE_FRAMES = 40 // ~800ms pause ends utterance cleanly
        private const val MAX_UTTERANCE_FRAMES = 900 // 18s safety cap
        private const val MIN_SPEECH_RMS = 0.032f
        private const val SPEECH_ENTRY_MULT = 2.65f
        private const val SPEECH_EXIT_MULT = 1.75f

        fun computeNormalizedRms(samples: ShortArray, count: Int = samples.size): Float {
            if (count <= 0) return 0f
            var sumSq = 0.0
            for (i in 0 until count) {
                val n = samples[i].toDouble() / 32768.0
                sumSq += n * n
            }
            val rms = sqrt(sumSq / count).toFloat()
            return (rms * 2.4f).coerceIn(0f, 1f)
        }

        fun encodePcm16Wav(samples: ShortArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
            val dataBytes = samples.size * 2
            val out = ByteArrayOutputStream(44 + dataBytes)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(36 + dataBytes)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16) // PCM fmt chunk size
            header.putShort(1) // AudioFormat = PCM
            header.putShort(1) // Mono
            header.putInt(sampleRate)
            header.putInt(sampleRate * 2) // ByteRate
            header.putShort(2) // BlockAlign
            header.putShort(16) // BitsPerSample
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataBytes)
            out.write(header.array())
            if (dataBytes > 0) {
                val pcmBuf = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
                for (s in samples) pcmBuf.putShort(s)
                out.write(pcmBuf.array())
            }
            return out.toByteArray()
        }

        private val EXACT_ARTIFACTS = setOf(
            "",
            "empty",
            "[empty]",
            "[silence]",
            "(silence)",
            "[noise]",
            "(noise)",
            "[music]",
            "(music)",
            "[applause]",
            "[inaudible]",
            "(inaudible)",
            "thanks for watching",
            "thanks for watching!",
            "thank you for watching",
            "thank you for watching.",
            "please subscribe",
            "subscribe",
            "subtitles by the amara.org community",
        )

        fun filterHallucination(raw: String): String {
            val clean = raw.trim()
                .trim('"', '\'', '“', '”', '‘', '’')
                .trim()
            if (clean.isEmpty()) return ""
            val lower = clean.lowercase()
            if (lower in EXACT_ARTIFACTS) return ""
            // Reject punctuation-only / symbol-only outputs
            if (clean.none { it.isLetterOrDigit() }) return ""
            return clean
        }
    }
}

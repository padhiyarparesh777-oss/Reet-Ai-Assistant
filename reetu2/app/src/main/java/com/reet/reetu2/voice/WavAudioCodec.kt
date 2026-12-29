package com.reet.reetu2.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.tanh

/**
 * Shared 16-bit / 32-bit float RIFF/WAVE & raw PCM16 LE audio helpers used by
 * [GeminiLiveSession] and audio recording/playback.
 */
object WavAudioCodec {

    data class DecodedWav(val sampleRate: Int, val pcm: ShortArray)

    fun decodeWavPcm16(wavBytes: ByteArray, defaultSampleRate: Int = 24_000): DecodedWav {
        if (wavBytes.size < 44) throw IllegalArgumentException("Invalid WAV payload (${wavBytes.size} bytes)")
        val header = String(wavBytes, 0, 4, Charsets.US_ASCII)
        val wave = String(wavBytes, 8, 4, Charsets.US_ASCII)
        if (header != "RIFF" || wave != "WAVE") {
            throw IllegalArgumentException("Expected RIFF/WAVE audio response.")
        }

        val bb = ByteBuffer.wrap(wavBytes).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var channels = 1
        var sampleRate = defaultSampleRate
        var bitsPerSample = 16
        var audioFormat = 1
        var dataOffset = -1
        var dataSize = 0

        while (offset + 8 <= wavBytes.size) {
            val chunkId = String(wavBytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(offset + 4).coerceAtLeast(0)
            val bodyPos = offset + 8
            when (chunkId) {
                "fmt " -> if (bodyPos + 16 <= wavBytes.size) {
                    audioFormat = bb.getShort(bodyPos).toInt() and 0xFFFF
                    channels = (bb.getShort(bodyPos + 2).toInt() and 0xFFFF).coerceAtLeast(1)
                    sampleRate = bb.getInt(bodyPos + 4).coerceIn(8_000, 96_000)
                    bitsPerSample = bb.getShort(bodyPos + 14).toInt() and 0xFFFF
                }
                "data" -> {
                    dataOffset = bodyPos
                    dataSize = min(chunkSize, wavBytes.size - bodyPos)
                    break
                }
            }
            val padded = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
            offset = bodyPos + padded
        }

        if (dataOffset < 0 || dataSize <= 0) {
            throw IllegalArgumentException("WAV audio contained no sample data.")
        }

        val pcm: ShortArray = when {
            audioFormat == 3 && bitsPerSample == 32 -> {
                val frames = dataSize / (4 * channels)
                ShortArray(frames) { f ->
                    val sample = bb.getFloat(dataOffset + f * 4 * channels).coerceIn(-1f, 1f)
                    (sample * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                }
            }
            bitsPerSample == 16 -> {
                val frames = dataSize / (2 * channels)
                ShortArray(frames) { f ->
                    bb.getShort(dataOffset + f * 2 * channels)
                }
            }
            else -> throw IllegalArgumentException("Unsupported WAV format ($audioFormat, $bitsPerSample-bit).")
        }
        return DecodedWav(sampleRate = sampleRate, pcm = pcm)
    }

    fun pcm16LeBytesToShorts(bytes: ByteArray, length: Int = bytes.size): ShortArray {
        val count = length / 2
        if (count <= 0) return ShortArray(0)
        val bb = ByteBuffer.wrap(bytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN)
        return ShortArray(count) { bb.short }
    }

    fun shortsToPcm16LeBytes(samples: ShortArray, count: Int = samples.size): ByteArray {
        if (count <= 0) return ByteArray(0)
        val bb = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            bb.putShort(samples[i])
        }
        return bb.array()
    }

    /**
     * Amplifies conversational PCM16 speech cleanly with a smooth soft-knee limiter above
     * 68% full scale so quiet voice outputs sound loud and full without digital clipping.
     */
    fun boostSpeechPcm16(samples: ShortArray, gain: Float = 2.0f): ShortArray {
        if (samples.isEmpty() || gain <= 1.01f) return samples
        val g = gain.coerceIn(1.0f, 3.5f)
        val knee = 0.68f
        val headroom = 1.0f - knee
        val maxPeak = 32000f
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val s = samples[i].toInt()
            if (s == 0) {
                out[i] = 0
                continue
            }
            val norm = (s / 32768f) * g
            val mag = abs(norm)
            val shaped = if (mag <= knee) {
                norm
            } else {
                val compressed = knee + headroom * tanh((mag - knee) / headroom).toFloat()
                if (norm < 0f) -compressed else compressed
            }
            val scaled = (shaped * maxPeak).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = scaled.toShort()
        }
        return out
    }

    fun emitInSlices(
        pcm: ShortArray,
        sampleRate: Int,
        shouldStop: () -> Boolean,
        onPcmChunk: (ShortArray, Int) -> Unit,
    ): Int {
        val sliceSamples = (sampleRate / 20).coerceAtLeast(640) // ~40-50 ms slices for smooth orb sync
        var pos = 0
        var count = 0
        while (pos < pcm.size && !shouldStop()) {
            val len = min(sliceSamples, pcm.size - pos)
            onPcmChunk(pcm.copyOfRange(pos, pos + len), sampleRate)
            pos += len
            count++
        }
        return count
    }
}

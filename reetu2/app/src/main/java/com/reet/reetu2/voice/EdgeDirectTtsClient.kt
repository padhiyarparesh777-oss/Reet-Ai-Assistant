package com.reet.reetu2.voice

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.roundToInt

/**
 * Pure-Kotlin Edge DRM v2 token generator matching `edge-tts >= 7.x` (`2-143.0.3650.75`).
 * Uses unsigned 32-bit math via 64-bit [Long] masks for identical cross-platform JVM digests.
 */
internal object EdgeDrmV2 {

    const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    const val CHROMIUM_FULL_VERSION = "143.0.3650.75"
    const val CHROMIUM_MAJOR_VERSION = "143"
    const val SEC_MS_GEC_VERSION = "2-$CHROMIUM_FULL_VERSION"

    private const val WIN_EPOCH_SEC = 11644473600L
    private const val TICKS_PER_SEC = 10_000_000L
    private const val U32_MASK = 0xFFFF_FFFFL
    private const val SHA256_ADJUSTMENT = 0xC9DC06A7L
    private const val SHA256_SIGMA0_ADJ = 0x059C0B80L
    private const val SHA256_SIGMA1_ADJ = 0x000B92C0L
    private const val CS64_FACTOR = 0x82893933L
    private const val CS64_ADJ0 = 0xF2F90B1AL
    private const val CS64_ADJ1 = 0x0B1A0000L

    @Volatile
    var clockSkewSeconds: Long = 0L

    private val SHA256_INITIAL = longArrayOf(
        0x6A09E667L, 0xBB67AE85L, 0x3C6EF372L, 0xA54FF53AL,
        0x510E527FL, 0x9B05688CL, 0x1F83D9ABL, 0x5BE0CD19L,
    )

    private val SHA256_STATE = longArrayOf(
        0xFD9FBEA2L, 0x91243CE7L, 0xBE499094L, 0xCD2E1E0AL,
        0x6C006F49L, 0x04BD35ABL, 0xFEB0A7E4L, 0x03EFFBD2L,
    )

    private val SHA256_SCHEDULE = longArrayOf(
        0xEB24BF9EL, 0x1558691FL, 0xA0C09EE2L, 0x0CFA32BAL,
        0xA622EE8CL, 0xD1DD9491L, 0xC0DD25A0L, 0xF9E70AB6L,
        0xF0C31573L, 0x7058CE4EL, 0x7188E606L, 0x00E5AB33L,
        0xD258B060L, 0x72766564L,
    )

    private val SHA256_ROUND_CONSTANTS = longArrayOf(
        0x428A2F98L, 0x71374491L, 0xB5C0FBCFL, 0xE9B5DBA5L, 0x3956C25BL, 0x59F111F1L, 0x923F82A4L, 0xAB1C5ED5L,
        0xD807AA98L, 0x12835B01L, 0x243185BEL, 0x550C7DC3L, 0x72BE5D74L, 0x80DEB1FEL, 0x9BDC06A7L, 0xC19BF174L,
        0xE49B69C1L, 0xEFBE4786L, 0x0FC19DC6L, 0x240CA1CCL, 0x2DE92C6FL, 0x4A7484AAL, 0x5CB0A9DCL, 0x76F988DAL,
        0x983E5152L, 0xA831C66DL, 0xB00327C8L, 0xBF597FC7L, 0xC6E00BF3L, 0xD5A79147L, 0x06CA6351L, 0x14292967L,
        0x27B70A85L, 0x2E1B2138L, 0x4D2C6DFCL, 0x53380D13L, 0x650A7354L, 0x766A0ABBL, 0x81C2C92EL, 0x92722C85L,
        0xA2BFE8A1L, 0xA81A664BL, 0xC24B8B70L, 0xC76C51A3L, 0xD192E819L, 0xD6990624L, 0xF40E3585L, 0x106AA070L,
        0x19A4C116L, 0x1E376C08L, 0x2748774CL, 0x34B0BCB5L, 0x391C0CB3L, 0x4ED8AA4AL, 0x5B9CCA4FL, 0x682E6FF3L,
        0x748F82EEL, 0x78A5636FL, 0x84C87814L, 0x8CC70208L, 0x90BEFFFAL, 0xA4506CEBL, 0xBEF9A3F7L, 0xC67178F2L,
    )

    private val SHA256_BLOCK_CONSTANTS = LongArray(64) { idx ->
        if (idx == 14) SHA256_ADJUSTMENT else SHA256_ROUND_CONSTANTS[idx]
    }

    private val CS64_COEFFS = longArrayOf(
        0xE82E91B1L, 0x44DE24C6L, 0x3BEB65BCL, 0xC89C5933L,
        0x8D1EC211L, 0x314EF5D5L, 0xE92491B1L, 0xF0A5B9D5L,
        0x06064CF3L, 0xDA79FA60L, 0xBED20560L, 0x89F9C9F8L,
        0x35FA38C6L, 0xCB49E3C6L,
    )

    private val CS64_OFFSETS = longArrayOf(
        0xB32700D0L, 0x88DFF51DL, 0x29514038L, 0xB328CBDFL,
        0xD405B4D5L, 0x26E55F3CL, 0x607801C6L, 0x82B2C1FBL,
        0xFA51A3DAL, 0x207CC464L, 0x3C3C74F3L, 0xD2D14B61L,
        0xBB04A2C1L, 0xC5626167L,
    )

    private val TOKEN_CACHE = ConcurrentHashMap<Long, String>()

    fun generateSecMsGecV2(
        unixTimestampSeconds: Double = (System.currentTimeMillis() / 1000.0) + clockSkewSeconds.toDouble(),
    ): String {
        val rawSec = kotlin.math.floor(unixTimestampSeconds).toLong() + WIN_EPOCH_SEC
        val bucketSec = rawSec - (rawSec % 300L)
        TOKEN_CACHE[bucketSec]?.let { return it }
        val ticks = bucketSec * TICKS_PER_SEC
        val tokenInput = "${ticks}$TRUSTED_CLIENT_TOKEN".toByteArray(Charsets.US_ASCII)
        val digest = sha256Digest(tokenInput)
        val cs64 = cs64Digest(tokenInput, digest)
        val cs64Buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(cs64.first.toInt())
            .putInt(cs64.second.toInt())
            .array()
        val result = "${cs64Buf.toUpperHex()}-${digest.toUpperHex()}"
        if (TOKEN_CACHE.size > 4) TOKEN_CACHE.clear()
        TOKEN_CACHE[bucketSec] = result
        return result
    }

    fun adjustClockSkewFromDateHeader(
        dateHeader: String?,
        clientUnixSec: Long = System.currentTimeMillis() / 1000L,
    ): Boolean {
        if (dateHeader.isNullOrBlank()) return false
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
        )
        for (pattern in formats) {
            val parsedMs = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(dateHeader.trim())?.time
            }.getOrNull()
            if (parsedMs != null) {
                clockSkewSeconds = (parsedMs / 1000L) - clientUnixSec
                TOKEN_CACHE.clear()
                return true
            }
        }
        return false
    }

    fun generateMuid(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.toUpperHex()
    }

    private fun rotr32(v: Long, n: Int): Long =
        ((v ushr n) or (v shl (32 - n))) and U32_MASK

    private fun rol16(v: Long): Long =
        (((v and U32_MASK) shl 16) or ((v and U32_MASK) ushr 16)) and U32_MASK

    private fun sigma0(v: Long): Long =
        (rotr32(v, 7) xor rotr32(v, 18) xor (v ushr 3)) and U32_MASK

    private fun sigma1(v: Long): Long =
        (rotr32(v, 17) xor rotr32(v, 19) xor (v ushr 10)) and U32_MASK

    private fun sha256Rounds(state: LongArray, words: LongArray, firstRound: Int = 0): LongArray {
        var a = state[0]
        var b = state[1]
        var c = state[2]
        var d = state[3]
        var e = state[4]
        var f = state[5]
        var g = state[6]
        var h = state[7]
        val constants = if (firstRound == 14) SHA256_BLOCK_CONSTANTS else SHA256_ROUND_CONSTANTS
        for (idx in firstRound until 64) {
            val s1 = rotr32(e, 6) xor rotr32(e, 11) xor rotr32(e, 25)
            val ch = g xor (e and (f xor g))
            val t1 = (h + s1 + ch + constants[idx] + words[idx]) and U32_MASK
            val s0 = rotr32(a, 2) xor rotr32(a, 13) xor rotr32(a, 22)
            val maj = (a and b) or (c and (a or b))
            val t2 = (s0 + maj) and U32_MASK
            h = g
            g = f
            f = e
            e = (d + t1) and U32_MASK
            d = c
            c = b
            b = a
            a = (t1 + t2) and U32_MASK
        }
        return longArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun expandSchedule(words: LongArray, firstWord: Int) {
        for (idx in firstWord until 64) {
            val s1 = sigma1(words[idx - 2])
            val s0 = sigma0(words[idx - 15])
            words[idx] = (s1 + words[idx - 7] + s0 + words[idx - 16]) and U32_MASK
        }
    }

    private fun sha256Init(head7: ByteArray): LongArray {
        val words = LongArray(64)
        words[14] = ((head7[0].toLong() and 0xFFL) shl 16) or
            ((head7[1].toLong() and 0xFFL) shl 8) or
            (head7[2].toLong() and 0xFFL)
        words[15] = ((head7[3].toLong() and 0xFFL) shl 24) or
            ((head7[4].toLong() and 0xFFL) shl 16) or
            ((head7[5].toLong() and 0xFFL) shl 8) or
            (head7[6].toLong() and 0xFFL)
        for (idx in 16 until 30) {
            var value = SHA256_SCHEDULE[idx - 16]
            if (idx - 2 >= 14) {
                val s1 = sigma1(words[idx - 2])
                value += if (idx == 16) (s1 xor SHA256_SIGMA1_ADJ) else s1
            }
            if (idx - 7 >= 14) {
                value += words[idx - 7]
            }
            if (idx - 15 >= 14) {
                val s0 = sigma0(words[idx - 15])
                value += if (idx == 29) (s0 xor SHA256_SIGMA0_ADJ) else s0
            }
            words[idx] = value and U32_MASK
        }
        words[30] = (
            sigma1(words[28]) +
                words[23] +
                sigma0(words[15]) +
                words[14] +
                SHA256_ADJUSTMENT -
                SHA256_ROUND_CONSTANTS[14]
            ) and U32_MASK
        expandSchedule(words, 31)
        val working = sha256Rounds(SHA256_STATE, words, firstRound = 14)
        return LongArray(8) { idx -> (SHA256_INITIAL[idx] + working[idx]) and U32_MASK }
    }

    private fun sha256Digest(data: ByteArray): ByteArray {
        require(data.size >= 7) { "Token salt must contain at least 7 bytes" }
        val totalLen = 57L + data.size.toLong()
        val tailLen = data.size - 7
        val zeroPad = ((55 - (totalLen.toInt() % 64)) + 64) % 64
        val padded = ByteArray(tailLen + 1 + zeroPad + 8)
        System.arraycopy(data, 7, padded, 0, tailLen)
        padded[tailLen] = 0x80.toByte()
        ByteBuffer.wrap(padded, padded.size - 8, 8)
            .order(ByteOrder.BIG_ENDIAN)
            .putLong(totalLen * 8L)

        var state = sha256Init(data.copyOfRange(0, 7))
        var offset = 0
        while (offset < padded.size) {
            val words = LongArray(64)
            for (i in 0 until 16) {
                val b0 = padded[offset + i * 4].toLong() and 0xFFL
                val b1 = padded[offset + i * 4 + 1].toLong() and 0xFFL
                val b2 = padded[offset + i * 4 + 2].toLong() and 0xFFL
                val b3 = padded[offset + i * 4 + 3].toLong() and 0xFFL
                words[i] = (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
            }
            expandSchedule(words, 16)
            val working = sha256Rounds(state, words, firstRound = 0)
            state = LongArray(8) { idx -> (state[idx] + working[idx]) and U32_MASK }
            offset += 64
        }
        val out = ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN)
        state.forEach { out.putInt(it.toInt()) }
        return out.array()
    }

    private fun wordsLe4Even(data: ByteArray): LongArray {
        val rem = data.size % 4
        val paddedLen = if (rem == 0) data.size else data.size + (4 - rem)
        if (paddedLen == 0) return LongArray(0)
        val padded = ByteArray(paddedLen)
        System.arraycopy(data, 0, padded, 0, data.size)
        val wordCount = paddedLen / 4
        val evenCount = if (wordCount % 2 == 1) wordCount + 1 else wordCount
        val out = LongArray(evenCount)
        for (i in 0 until wordCount) {
            val base = i * 4
            out[i] = (padded[base].toLong() and 0xFFL) or
                ((padded[base + 1].toLong() and 0xFFL) shl 8) or
                ((padded[base + 2].toLong() and 0xFFL) shl 16) or
                ((padded[base + 3].toLong() and 0xFFL) shl 24)
        }
        return out
    }

    private fun cs64Digest(data: ByteArray, digest: ByteArray): Pair<Long, Long> {
        val digBuf = ByteBuffer.wrap(digest).order(ByteOrder.LITTLE_ENDIAN)
        val keyA = (digBuf.int.toLong() and U32_MASK) or 1L
        val keyB = (digBuf.int.toLong() and U32_MASK) or 1L
        val factorA = (keyA * CS64_FACTOR) and U32_MASK
        val factorB = (keyB * CS64_FACTOR) and U32_MASK

        val prefixed = ByteArray(1 + data.size)
        System.arraycopy(data, 0, prefixed, 1, data.size)
        val dataWords = wordsLe4Even(prefixed)

        val totalTerms = CS64_COEFFS.size + dataWords.size
        val terms = LongArray(totalTerms)
        val offsets = LongArray(totalTerms)
        for (i in CS64_COEFFS.indices) {
            terms[i] = (CS64_COEFFS[i] * if (i % 2 == 0) factorA else factorB) and U32_MASK
            offsets[i] = CS64_OFFSETS[i]
        }
        for (i in dataWords.indices) {
            val word = dataWords[i]
            val outIdx = CS64_COEFFS.size + i
            var term = word * (if (i % 2 == 0) keyA else keyB)
            var offset = rol16(word) * (if (i % 2 == 0) 0xEF0569FBL else 0xC31713DBL)
            if (i == 0) {
                term += CS64_ADJ0 * factorA
                offset += CS64_ADJ1
            }
            terms[outIdx] = term and U32_MASK
            offsets[outIdx] = offset and U32_MASK
        }

        var swapAcc = 0L
        var swapLast = 0L
        var state = 0L
        var acc = 0L
        var idx = 0
        while (idx < totalTerms) {
            val x = terms[idx]
            val y = terms[idx + 1]
            var t = rol16((offsets[idx] + x) and U32_MASK)
            var q = (t * 0x76F50F34L) and U32_MASK
            swapAcc = (swapAcc + ((rol16(q) * 0xC3EFEA97L + q) and U32_MASK)) and U32_MASK

            t = rol16((offsets[idx + 1] + y) and U32_MASK)
            q = (t * 0x1881CE3CL) and U32_MASK
            swapLast = (rol16(q) * 0x35BD1EC9L + q) and U32_MASK
            swapAcc = (swapAcc + swapLast) and U32_MASK

            state = (state * keyA + x) and U32_MASK
            state = (rol16(state) * 0xCF98B111L) and U32_MASK
            state = (rol16(state) * 0x87085B9FL) and U32_MASK
            state = (rol16(state) * 0x12CEB96DL) and U32_MASK
            state = (rol16(state) * 0x257E1D83L) and U32_MASK
            acc += state

            t = (state * keyB + y) and U32_MASK
            t = (rol16(t) * 0xA27416F5L) and U32_MASK
            t = (rol16(t) * 0xD38396FFL) and U32_MASK
            state = (rol16((rol16(t) * 0x7C932B89L) and U32_MASK) * 0xBFA49F69L) and U32_MASK
            acc += state
            idx += 2
        }
        return ((swapLast xor state) and U32_MASK) to ((swapAcc xor acc) and U32_MASK)
    }

    private fun ByteArray.toUpperHex(): String = buildString(size * 2) {
        val hexChars = "0123456789ABCDEF"
        for (b in this@toUpperHex) {
            val v = b.toInt() and 0xFF
            append(hexChars[v ushr 4])
            append(hexChars[v and 0x0F])
        }
    }
}

/**
 * Low-latency direct Microsoft Edge Neural TTS WebSocket client (`speech.platform.bing.com`),
 * supporting background pre-warming (`warmUpAsync`) during listening so TLS + HTTP/1.1 Upgrade
 * finishes before the user stops talking. Falls back cleanly to HF Gradio on errors.
 */
internal object EdgeDirectTtsClient {

    private const val HOST = "speech.platform.bing.com"
    private const val PORT = 443
    private const val OUTPUT_FORMAT = "audio-24khz-48kbitrate-mono-mp3"
    private const val CONNECT_TIMEOUT_MS = 5_500
    private const val READ_TIMEOUT_MS = 8_500
    private const val WARM_TTL_MS = 28_000L

    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val warmMutex = Mutex()

    @Volatile
    private var warmSocket: WarmConnection? = null

    @Volatile
    private var lastWarmAttemptMs: Long = 0L

    private data class WarmConnection(
        val socket: SSLSocket,
        val input: BufferedInputStream,
        val output: OutputStream,
        val createdAtMs: Long,
    ) {
        val isAlive: Boolean
            get() = !socket.isClosed && socket.isConnected &&
                (System.currentTimeMillis() - createdAtMs) < WARM_TTL_MS

        fun closeQuietly() {
            runCatching { socket.close() }
        }
    }

    /** Pre-warms a TLS + WebSocket connection in the background while microphone listens. */
    fun warmUpAsync() {
        val now = System.currentTimeMillis()
        val current = warmSocket
        if (current != null && current.isAlive) return
        if (now - lastWarmAttemptMs < 2_500L) return
        lastWarmAttemptMs = now
        warmupScope.launch {
            warmMutex.withLock {
                val existing = warmSocket
                if (existing != null && existing.isAlive) return@withLock
                existing?.closeQuietly()
                warmSocket = runCatching { openWebSocket() }.getOrNull()
            }
        }
    }

    fun parseVoiceShortAndLocale(rawVoice: String): Pair<String, String> {
        val shortName = rawVoice.substringBefore(" - ").trim()
            .ifBlank { "en-IN-NeerjaExpressiveNeural" }
        val dash = rawVoice.substringAfter(" - ", "")
        val localeFromParen = dash.substringBefore(" (").trim()
        val locale = if (localeFromParen.length in 4..12 && '-' in localeFromParen) {
            localeFromParen
        } else {
            val parts = shortName.split('-')
            if (parts.size >= 2) "${parts[0]}-${parts[1]}" else "en-IN"
        }
        return shortName to locale
    }

    fun escapeXml(raw: String): String = buildString(raw.length + 16) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    fun pitchHzTag(pitch: Float): String {
        val hz = ((pitch.coerceIn(0.6f, 1.6f) - 1.0f) * 80f).roundToInt().coerceIn(-40, 40)
        return if (hz >= 0) "+${hz}Hz" else "${hz}Hz"
    }

    fun rateTag(ratePercent: Int): String {
        val r = ratePercent.coerceIn(-40, 60)
        return if (r >= 0) "+${r}%" else "${r}%"
    }

    suspend fun synthesizeToMp3Bytes(
        text: String,
        voice: String,
        ratePercent: Int,
        pitch: Float,
    ): ByteArray = withContext(Dispatchers.IO) {
        val (shortName, locale) = parseVoiceShortAndLocale(voice)
        val pitchTag = pitchHzTag(pitch)
        val rateStr = rateTag(ratePercent)

        var conn = takeWarmConnection()
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < 2) {
            attempt++
            val activeConn = conn ?: openWebSocket()
            conn = null
            val cancelHook = currentCoroutineContext()[Job]?.invokeOnCompletion {
                activeConn.closeQuietly()
            }
            try {
                val mp3 = executeTurn(
                    conn = activeConn,
                    shortVoice = shortName,
                    locale = locale,
                    rateStr = rateStr,
                    pitchStr = pitchTag,
                    text = text,
                )
                require(mp3.size > 128) { "Direct Edge TTS returned empty audio." }
                activeConn.closeQuietly()
                // Silently replenish the warm socket for zero-latency follow-up sentence/turn.
                warmUpAsync()
                return@withContext mp3
            } catch (c: CancellationException) {
                activeConn.closeQuietly()
                throw c
            } catch (t: Throwable) {
                activeConn.closeQuietly()
                lastError = t
            } finally {
                cancelHook?.dispose()
            }
        }
        throw IllegalStateException(
            lastError?.message ?: "Direct Edge TTS failed.",
            lastError,
        )
    }

    suspend fun synthesizeToMp3File(
        cacheDir: File,
        text: String,
        voice: String,
        ratePercent: Int,
        pitch: Float,
    ): File {
        val bytes = synthesizeToMp3Bytes(text, voice, ratePercent, pitch)
        return withContext(Dispatchers.IO) {
            val out = File(cacheDir, "reet_edge_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.mp3")
            out.writeBytes(bytes)
            out
        }
    }

    private suspend fun takeWarmConnection(): WarmConnection? = warmMutex.withLock {
        val current = warmSocket
        warmSocket = null
        if (current != null && current.isAlive) {
            current
        } else {
            current?.closeQuietly()
            null
        }
    }

    private fun openWebSocket(retriedSkew: Boolean = false): WarmConnection {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val socket = (factory.createSocket() as SSLSocket).apply {
            soTimeout = READ_TIMEOUT_MS
            tcpNoDelay = true
            sslParameters = sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
            }
        }
        socket.connect(java.net.InetSocketAddress(HOST, PORT), CONNECT_TIMEOUT_MS)
        socket.startHandshake()

        val connId = UUID.randomUUID().toString().replace("-", "")
        val gec = EdgeDrmV2.generateSecMsGecV2()
        val muid = EdgeDrmV2.generateMuid()
        val path = "/consumer/speech/synthesize/readaloud/edge/v1" +
            "?TrustedClientToken=${EdgeDrmV2.TRUSTED_CLIENT_TOKEN}" +
            "&ConnectionId=$connId" +
            "&Sec-MS-GEC=$gec" +
            "&Sec-MS-GEC-Version=${EdgeDrmV2.SEC_MS_GEC_VERSION}"

        val wsKey = ByteArray(16).also { SecureRandom().nextBytes(it) }.let {
            Base64.getEncoder().encodeToString(it)
        }
        val request = buildString {
            append("GET $path HTTP/1.1\r\n")
            append("Host: $HOST\r\n")
            append("Pragma: no-cache\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $wsKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("Origin: chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold\r\n")
            append(
                "User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/${EdgeDrmV2.CHROMIUM_MAJOR_VERSION}.0.0.0 " +
                    "Safari/537.36 Edg/${EdgeDrmV2.CHROMIUM_MAJOR_VERSION}.0.0.0\r\n",
            )
            append("Cookie: muid=$muid;\r\n")
            append("\r\n")
        }
        val out = socket.outputStream
        out.write(request.toByteArray(Charsets.US_ASCII))
        out.flush()

        val input = BufferedInputStream(socket.inputStream, 16_384)
        val headerLines = readHttpHeaders(input)
        val statusLine = headerLines.firstOrNull().orEmpty()
        if (statusLine.contains("101")) {
            return WarmConnection(
                socket = socket,
                input = input,
                output = out,
                createdAtMs = System.currentTimeMillis(),
            )
        }
        val dateHeader = headerLines.firstOrNull { it.startsWith("Date:", ignoreCase = true) }
            ?.substringAfter(':', "")?.trim()
        socket.close()
        if (!retriedSkew && EdgeDrmV2.adjustClockSkewFromDateHeader(dateHeader)) {
            return openWebSocket(retriedSkew = true)
        }
        throw IOException("Direct Edge WS handshake failed: $statusLine")
    }

    private fun executeTurn(
        conn: WarmConnection,
        shortVoice: String,
        locale: String,
        rateStr: String,
        pitchStr: String,
        text: String,
    ): ByteArray {
        val ts = edgeTimestampString()
        val cfgMsg = "X-Timestamp:$ts\r\n" +
            "Content-Type:application/json; charset=utf-8\r\n" +
            "Path:speech.config\r\n\r\n" +
            """{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"$OUTPUT_FORMAT"}}}}""" +
            "\r\n"
        sendWsFrame(conn.output, opcode = 0x1, payload = cfgMsg.toByteArray(Charsets.UTF_8))

        val reqId = UUID.randomUUID().toString().replace("-", "")
        val escaped = escapeXml(text)
        val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='$locale'>" +
            "<voice name='$shortVoice'>" +
            "<prosody pitch='$pitchStr' rate='$rateStr' volume='+0%'>$escaped</prosody>" +
            "</voice></speak>"
        val ssmlMsg = "X-RequestId:$reqId\r\n" +
            "Content-Type:application/ssml+xml\r\n" +
            "X-Timestamp:${ts}Z\r\n" +
            "Path:ssml\r\n\r\n" +
            ssml
        sendWsFrame(conn.output, opcode = 0x1, payload = ssmlMsg.toByteArray(Charsets.UTF_8))
        conn.output.flush()

        val audioOut = ByteArrayOutputStream(32_768)
        while (true) {
            val frame = readWsFrame(conn.input)
            when (frame.opcode) {
                0x8 -> break // close frame
                0x9 -> sendWsFrame(conn.output, opcode = 0xA, payload = frame.payload) // pong
                0x1 -> {
                    val msg = String(frame.payload, Charsets.UTF_8)
                    if (msg.contains("Path:turn.end")) break
                }
                0x2 -> {
                    val bytes = frame.payload
                    if (bytes.size >= 2) {
                        val headerLen = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
                        val audioStart = 2 + headerLen
                        if (audioStart < bytes.size) {
                            audioOut.write(bytes, audioStart, bytes.size - audioStart)
                        }
                    }
                }
            }
        }
        return audioOut.toByteArray()
    }

    private fun readHttpHeaders(input: InputStream): List<String> {
        val buf = ByteArrayOutputStream(512)
        var prev1 = 0
        var prev2 = 0
        var prev3 = 0
        while (buf.size() < 8192) {
            val b = input.read()
            if (b < 0) throw EOFException("Unexpected EOF during WS handshake")
            buf.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return String(buf.toByteArray(), Charsets.US_ASCII)
            .split("\r\n")
            .filter { it.isNotBlank() }
    }

    private class WsFrame(val opcode: Int, val payload: ByteArray)

    private fun sendWsFrame(out: OutputStream, opcode: Int, payload: ByteArray) {
        val len = payload.size
        val header = ByteArrayOutputStream(14)
        header.write(0x80 or (opcode and 0x0F))
        when {
            len < 126 -> header.write(0x80 or len)
            len <= 0xFFFF -> {
                header.write(0x80 or 126)
                header.write((len ushr 8) and 0xFF)
                header.write(len and 0xFF)
            }
            else -> {
                header.write(0x80 or 127)
                val l = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    header.write(((l ushr shift) and 0xFFL).toInt())
                }
            }
        }
        val mask = ByteArray(4).also { SecureRandom().nextBytes(it) }
        header.write(mask)
        val masked = ByteArray(len)
        for (i in 0 until len) {
            masked[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
        }
        out.write(header.toByteArray())
        out.write(masked)
    }

    private fun readWsFrame(input: InputStream): WsFrame {
        val msgBuf = ByteArrayOutputStream(8192)
        var msgOpcode = -1
        while (true) {
            val b1 = input.read()
            if (b1 < 0) return WsFrame(0x8, ByteArray(0))
            val b2 = input.read()
            if (b2 < 0) return WsFrame(0x8, ByteArray(0))
            val fin = (b1 and 0x80) != 0
            val op = b1 and 0x0F
            if (msgOpcode < 0 && op != 0x0) msgOpcode = op
            val masked = (b2 and 0x80) != 0
            var len = (b2 and 0x7F).toLong()
            if (len == 126L) {
                val hi = input.read()
                val lo = input.read()
                len = (((hi and 0xFF) shl 8) or (lo and 0xFF)).toLong()
            } else if (len == 127L) {
                var full = 0L
                for (i in 0 until 8) {
                    full = (full shl 8) or (input.read().toLong() and 0xFFL)
                }
                len = full
            }
            val maskKey = if (masked) ByteArray(4).also { readFully(input, it) } else null
            val chunk = ByteArray(len.toInt())
            readFully(input, chunk)
            if (maskKey != null) {
                for (i in chunk.indices) {
                    chunk[i] = (chunk[i].toInt() xor maskKey[i and 3].toInt()).toByte()
                }
            }
            if (op == 0x8 || op == 0x9 || op == 0xA) {
                return WsFrame(op, chunk)
            }
            msgBuf.write(chunk)
            if (fin) break
        }
        return WsFrame(if (msgOpcode >= 0) msgOpcode else 0x2, msgBuf.toByteArray())
    }

    private fun readFully(input: InputStream, dest: ByteArray) {
        var read = 0
        while (read < dest.size) {
            val n = input.read(dest, read, dest.size - read)
            if (n < 0) throw EOFException("Unexpected EOF in WebSocket frame")
            read += n
        }
    }

    private fun edgeTimestampString(): String =
        SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("GMT") }
            .format(java.util.Date(System.currentTimeMillis() + EdgeDrmV2.clockSkewSeconds * 1000L))
}

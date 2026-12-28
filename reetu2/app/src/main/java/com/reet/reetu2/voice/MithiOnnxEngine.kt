package com.reet.reetu2.voice

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONObject
import java.io.File
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.ArrayDeque
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Frontend-produced token piece matching `mithi_tts.web.piece` JSON schema.
 */
data class MithiPiece(
    val text: String,
    val norm: String,
    val ps: String,
    val ids: LongArray,
    val words: List<String>,
    val tokWord: IntArray,
    val nGroups: Int,
    val bertIds: LongArray,
    val owner: IntArray,
)

data class MithiPieceLatency(
    val firstAudioMs: Long,
    val totalSynthesisMs: Long,
    val audioDurationMs: Long,
    val chunksEmitted: Int,
    val tokenCount: Int,
)

/**
 * Persistent ONNX Runtime inference engine for Mithi v1 Edge (bert, reader, writer_mem,
 * writer_kv, decoder + quantized depth heads). Pure Java/Kotlin API over Microsoft
 * onnxruntime so both Android devices and JVM unit tests execute the exact same graphs.
 */
class MithiOnnxEngine private constructor(
    private val env: OrtEnvironment,
    val meta: MithiDepthAndDecoder.MithiMeta,
    private val voices: Map<String, FloatArray>,
    private val depth: MithiDepthAndDecoder.MithiDepthModel,
    private val bertSession: OrtSession,
    private val readerSession: OrtSession,
    private val writerMemSession: OrtSession,
    private val writerKvSession: OrtSession,
    private val decoderSession: OrtSession,
) : AutoCloseable {

    private val inferenceLock = Any()

    companion object {
        private const val STREAM_FIRST_TOKENS = 14
        private const val STREAM_HOLD_TOKENS = 24
        private const val STREAM_SMALL_TOKENS = 12
        private const val STREAM_MAX_TOKENS = 64
        private const val STREAM_CTX_TOKENS = 6
        private const val STREAM_FADE_SAMPLES = 480

        fun load(modelDir: File, threads: Int = defaultThreadCount()): MithiOnnxEngine {
            val env = OrtEnvironment.getEnvironment()
            val meta = MithiDepthAndDecoder.MithiMeta.fromJson(
                File(modelDir, "mithi.json").readText(Charsets.UTF_8),
            )
            val depth = MithiDepthAndDecoder.MithiDepthModel.load(
                File(modelDir, "depth.json"),
                File(modelDir, "depth.bin"),
                meta,
            )
            val voicesJson = JSONObject(File(modelDir, "voices.json").readText(Charsets.UTF_8))
            val voices = HashMap<String, FloatArray>()
            val keys = voicesJson.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val arr = voicesJson.getJSONArray(k)
                val vec = FloatArray(128) { idx ->
                    if (idx < arr.length()) arr.getDouble(idx).toFloat() else 0f
                }
                voices[k] = vec
            }

            fun createSession(fileName: String, optLevel: OrtSession.SessionOptions.OptLevel): OrtSession {
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(threads)
                    setInterOpNumThreads(1)
                    setOptimizationLevel(optLevel)
                }
                return env.createSession(File(modelDir, fileName).absolutePath, opts)
            }

            val bert = createSession("bert.onnx", OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            val reader = createSession("reader.onnx", OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            val writerMem = createSession("writer_mem.onnx", OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            val writerKv = createSession("writer_kv.onnx", OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            // Decoder has dynamic control-flow / complex STFT nodes; BASIC_OPT or NO_OPT works reliably across ORT builds.
            val decoder = runCatching {
                createSession("decoder.onnx", OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            }.getOrElse {
                createSession("decoder.onnx", OrtSession.SessionOptions.OptLevel.NO_OPT)
            }

            return MithiOnnxEngine(
                env = env,
                meta = meta,
                voices = voices,
                depth = depth,
                bertSession = bert,
                readerSession = reader,
                writerMemSession = writerMem,
                writerKvSession = writerKv,
                decoderSession = decoder,
            )
        }

        private fun defaultThreadCount(): Int =
            Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    }

    /**
     * Synthesizes a single MithiPiece and invokes [onPcmChunk] as audio slices become ready.
     * Plays 24 kHz mono PCM samples in [-1f, 1f]. Supports instant interruption via [shouldStop].
     */
    fun synthesizePieceStreaming(
        piece: MithiPiece,
        lang: String,
        voiceId: String,
        speed: Float = 1.0f,
        pitchShiftSemitones: Float = meta.pitchShift,
        shouldStop: () -> Boolean = { false },
        onPcmChunk: (FloatArray) -> Unit,
    ): MithiPieceLatency = synchronized(inferenceLock) {
        val t0 = System.nanoTime()
        var firstAudioMs = -1L
        val styleVec = voices[voiceId] ?: voices[MithiVoiceCatalog.DEFAULT_REET_VOICE_ID]
            ?: error("Mithi voice '$voiceId' not found in voices.json")
        val spkIndex = meta.voices.indexOf(voiceId).let { if (it >= 0) it else 0 }
        val langIndex = meta.writerLangs.indexOf(lang).let { if (it >= 0) it else 0 }

        val H = readText(piece, spkIndex.toLong(), langIndex.toLong())
        val ne = piece.ids.size

        val d = depth.hiddenDim
        val rand = MithiDepthAndDecoder.DeterministicRng(meta.seed)
        val pauseIds = meta.pauseIds
        val breathId = meta.breathId
        val spaceId = meta.spaceId
        val clauseSet = HashSet<Int>(pauseIds.size + 1).apply {
            for (p in pauseIds) if (p != spaceId) add(p)
            add(breathId)
        }
        val names = meta.names
        val kCount = names.size
        val temps = FloatArray(kCount) { k ->
            val n = names[k]
            if (n == "voiced" || n == "uv0" || n == "uv1") meta.voicingTemp else meta.writerTemp
        }

        val queue = ArrayDeque<Pair<Long, Int>>(ne)
        for (i in piece.ids.indices) {
            queue.addLast(piece.ids[i] to i)
        }
        val decIds = ArrayList<Long>(ne + 8)
        val rows = ArrayList<IntArray>(ne + 8)
        val dur = ArrayList<Int>(ne + 8)

        var prevP5 = meta.refP
        var prevE3 = meta.refE
        var speedCarry = 0.0

        var done = 0
        var doneX = 0
        var tail: FloatArray? = null
        var chunksEmitted = 0
        var totalSamples = 0L

        fun half(c: Int): Int =
            if (decIds[c].toInt() in clauseSet) dur[c] / 2 else 0

        fun firstMatch(lo: Int, hi: Int, isClause: Boolean): Int {
            val end = min(hi, dur.size)
            for (c in lo until end) {
                val id = decIds[c].toInt()
                val match = if (isClause) id in clauseSet else id == spaceId
                if (match) return c
            }
            return -1
        }

        fun emitSlice(cut: Int, isFinal: Boolean, cutX: Int = 0) {
            val a = max(0, done - STREAM_CTX_TOKENS)
            val b = if (isFinal) dur.size else min(dur.size, cut + STREAM_CTX_TOKENS)
            val sliceCount = b - a
            if (sliceCount <= 0) return

            val sliceIds = LongArray(sliceCount) { idx -> decIds[a + idx] }
            val sliceRows = rows.subList(a, b)
            val sliceDur = IntArray(sliceCount) { idx -> dur[a + idx] }

            val rendered = renderSlice(sliceIds, sliceRows, sliceDur, styleVec, pitchShiftSemitones)
            val totalT = rendered.totalFrames
            val audio = rendered.audio
            val spu = if (totalT > 0) audio.size.toDouble() / totalT.toDouble() else 0.0

            fun offsetSample(absTokenIdx: Int, extraFrames: Int): Int {
                var sumFrames = 0
                val localIdx = absTokenIdx - a
                for (i in 0 until localIdx) {
                    if (i in sliceDur.indices) sumFrames += sliceDur[i]
                }
                return ((sumFrames + extraFrames).toDouble() * spu).roundToInt()
                    .coerceIn(0, audio.size)
            }

            val from = offsetSample(done, doneX)
            val to = if (isFinal) audio.size else offsetSample(cut, cutX).coerceAtLeast(from)
            val segEnd = if (isFinal) audio.size else min(audio.size, to + STREAM_FADE_SAMPLES)
            val segLen = segEnd - from
            if (segLen <= 0) {
                done = cut
                doneX = cutX
                return
            }

            val seg = audio.copyOfRange(from, segEnd)
            val prevTail = tail
            if (prevTail != null && prevTail.isNotEmpty()) {
                val overlap = min(prevTail.size, seg.size)
                for (i in 0 until overlap) {
                    val w = (i + 0.5f) / overlap.toFloat()
                    seg[i] = prevTail[i] * (1f - w) + seg[i] * w
                }
            }

            val outChunk: FloatArray
            if (isFinal) {
                outChunk = seg
                tail = null
            } else {
                val splitAt = (to - from).coerceIn(0, seg.size)
                outChunk = seg.copyOfRange(0, splitAt)
                tail = if (splitAt < seg.size) seg.copyOfRange(splitAt, seg.size) else null
            }

            done = cut
            doneX = cutX
            if (outChunk.isNotEmpty()) {
                if (firstAudioMs < 0L) {
                    firstAudioMs = (System.nanoTime() - t0) / 1_000_000L
                }
                chunksEmitted++
                totalSamples += outChunk.size
                onPcmChunk(outChunk)
            }
        }

        // Run writer_mem + step through writer_kv while streaming chunks out to decoder.onnx
        val hShape = longArrayOf(1L, ne.toLong(), d.toLong())
        val hTensorFull = OnnxTensor.createTensor(env, FloatBuffer.wrap(H), hShape)
        var memRes: OrtSession.Result? = null
        var pastKTensor: OnnxTensor? = null
        var pastVTensor: OnnxTensor? = null
        var memKOwned = false

        try {
            memRes = writerMemSession.run(mapOf("H" to hTensorFull))
            val memKTensor = memRes.get("mem_k").get() as OnnxTensor
            val memVTensor = memRes.get("mem_v").get() as OnnxTensor
            val memDims = memKTensor.info.shape // [L, 1, nh, Ne, hd]
            val emptyShape = longArrayOf(memDims[0], 1L, memDims[2], 0L, memDims[4])
            pastKTensor = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), emptyShape)
            pastVTensor = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), emptyShape)
            memKOwned = true

            val prevBuf = LongArray(kCount)
            val hRowBuf = FloatArray(d)
            val firstBuf = FloatArray(1)
            val decIdBuf = LongArray(1)

            while (queue.isNotEmpty()) {
                if (shouldStop()) break
                val (tok, srcIdx) = queue.removeFirst()
                val tokInt = tok.toInt()
                decIds.add(tok)

                val isFirst = rows.isEmpty()
                if (isFirst) {
                    prevBuf.fill(0L)
                    firstBuf[0] = 1f
                } else {
                    val lastRow = rows.last()
                    for (k in 0 until kCount) prevBuf[k] = lastRow[k].toLong()
                    firstBuf[0] = 0f
                }
                System.arraycopy(H, srcIdx * d, hRowBuf, 0, d)
                decIdBuf[0] = tok

                val acc = FloatArray(d)
                var nextK: OnnxTensor? = null
                var nextV: OnnxTensor? = null

                OnnxTensor.createTensor(env, FloatBuffer.wrap(hRowBuf), longArrayOf(1L, 1L, d.toLong())).use { hRowT ->
                    OnnxTensor.createTensor(env, LongBuffer.wrap(decIdBuf), longArrayOf(1L, 1L)).use { decIdT ->
                        OnnxTensor.createTensor(env, LongBuffer.wrap(prevBuf), longArrayOf(1L, kCount.toLong())).use { prevT ->
                            OnnxTensor.createTensor(env, FloatBuffer.wrap(firstBuf), longArrayOf(1L)).use { firstT ->
                                val inputs = mapOf(
                                    "hrow" to hRowT,
                                    "dec_id" to decIdT,
                                    "prev" to prevT,
                                    "first" to firstT,
                                    "past_k" to pastKTensor!!,
                                    "past_v" to pastVTensor!!,
                                    "mem_k" to memKTensor,
                                    "mem_v" to memVTensor,
                                )
                                val stepRes = writerKvSession.run(inputs)
                                val hOut = (stepRes.get("h").get() as OnnxTensor).floatBuffer
                                hOut.get(acc, 0, d)
                                val presK = stepRes.get("present_k").get() as OnnxTensor
                                val presV = stepRes.get("present_v").get() as OnnxTensor

                                // Copy present K/V buffers into fresh owned OnnxTensors so stepRes closes cleanly each step
                                val kShape = presK.info.shape
                                val vShape = presV.info.shape
                                val kCopy = copyFloatBuffer(presK.floatBuffer)
                                val vCopy = copyFloatBuffer(presV.floatBuffer)
                                nextK = OnnxTensor.createTensor(env, kCopy, kShape)
                                nextV = OnnxTensor.createTensor(env, vCopy, vShape)
                                stepRes.close()
                            }
                        }
                    }
                }

                pastKTensor?.close()
                pastVTensor?.close()
                pastKTensor = nextK
                pastVTensor = nextV

                val row = IntArray(kCount)
                for (k in 0 until kCount) {
                    var a: Int
                    if (k in 2..8 && row[1] == 0) {
                        a = if (k >= 4) meta.pitchNone else 0
                    } else {
                        val logits = depth.predictLogits(k, acc)
                        val c = MithiDepthAndDecoder.sampleLogits(logits, temps[k], rand)
                        a = when (k) {
                            4 -> (prevP5 + c - meta.dP).coerceIn(0, meta.nSt - 1)
                            in 5..8 -> (row[k - 1] + c - meta.dP).coerceIn(0, meta.nSt - 1)
                            9 -> (prevE3 + c - meta.dE).coerceIn(0, meta.nE - 1)
                            in 10..11 -> (row[k - 1] + c - meta.dE).coerceIn(0, meta.nE - 1)
                            else -> c
                        }
                    }
                    if (k == 12 && !(tokInt in pauseIds && tokInt != breathId && queue.isNotEmpty())) {
                        a = 0
                    }
                    row[k] = a
                    depth.addEmbedding(k, acc, a)
                }

                rows.add(row)
                if (row[1] == 1) prevP5 = row[8]
                prevE3 = row[11]
                if (row[12] == 1) {
                    queue.addFirst(breathId.toLong() to srcIdx)
                }

                val isLastStep = queue.isEmpty()
                var tokenDur = row[0]
                if (isFirst || isLastStep) {
                    tokenDur = min(tokenDur, meta.edgeMax)
                }
                val (adjDur, nextCarry) = MithiDepthAndDecoder.adjustDurationForSpeed(tokenDur, speed, speedCarry)
                speedCarry = nextCarry
                dur.add(adjDur)

                if (shouldStop()) break
                if (isLastStep) break

                // Intra-sentence progressive emission for fast time-to-first-audio
                val ready = dur.size - STREAM_CTX_TOKENS
                val pending = ready - done
                if (pending > 0) {
                    val minTokens = if (done == 0) STREAM_FIRST_TOKENS else STREAM_HOLD_TOKENS
                    if (pending >= minTokens) {
                        var cut = firstMatch(done + minTokens, min(ready, done + STREAM_MAX_TOKENS), isClause = true)
                        if (cut < 0 && pending >= STREAM_MAX_TOKENS) {
                            cut = firstMatch(done + minTokens, ready, isClause = false)
                            if (cut < 0) cut = ready
                        } else if (cut < 0 && done == 0 && pending >= 2 * minTokens) {
                            cut = firstMatch(done + minTokens, ready, isClause = false)
                            if (cut < 0) cut = ready
                        }
                        if (cut > done) {
                            emitSlice(cut, isFinal = false, cutX = half(cut))
                        }
                    }
                }
            }

            if (!shouldStop() && dur.isNotEmpty()) {
                emitSlice(dur.size, isFinal = true, cutX = 0)
            }
        } finally {
            pastKTensor?.close()
            pastVTensor?.close()
            if (memKOwned) memRes?.close()
            hTensorFull.close()
        }

        val totalMs = (System.nanoTime() - t0) / 1_000_000L
        val audioMs = (totalSamples * 1000L) / meta.sampleRate.toLong()
        return MithiPieceLatency(
            firstAudioMs = if (firstAudioMs >= 0L) firstAudioMs else totalMs,
            totalSynthesisMs = totalMs,
            audioDurationMs = audioMs,
            chunksEmitted = chunksEmitted,
            tokenCount = decIds.size,
        )
    }

    private fun readText(piece: MithiPiece, spk: Long, lang: Long): FloatArray {
        val ne = piece.ids.size
        val dim = 768
        val wordVec = FloatArray(ne * dim)
        val hasWord = BooleanArray(ne)

        if (piece.nGroups == piece.words.size && piece.words.isNotEmpty() && piece.bertIds.isNotEmpty()) {
            val np = piece.bertIds.size
            val bertOut = OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(piece.bertIds),
                longArrayOf(1L, np.toLong()),
            ).use { bertIn ->
                bertSession.run(mapOf("pieces" to bertIn)).use { res ->
                    val tb = res.get("hidden").get() as OnnxTensor
                    val fb = tb.floatBuffer
                    val arr = FloatArray(fb.remaining())
                    fb.get(arr)
                    arr
                }
            }

            val wordCount = piece.words.size
            val sum = FloatArray(wordCount * dim)
            val cnt = FloatArray(wordCount)
            for (i in 0 until np) {
                val w = piece.owner[i]
                if (w in 0 until wordCount) {
                    cnt[w] += 1f
                    val dstBase = w * dim
                    val srcBase = i * dim
                    for (c in 0 until dim) {
                        sum[dstBase + c] += bertOut[srcBase + c]
                    }
                }
            }
            for (w in 0 until wordCount) {
                val k = max(1f, cnt[w])
                val base = w * dim
                for (c in 0 until dim) {
                    sum[base + c] /= k
                }
            }
            for (t in 0 until ne) {
                val w = piece.tokWord[t]
                hasWord[t] = w >= 0
                val srcWord = w.coerceIn(0, wordCount - 1)
                System.arraycopy(sum, srcWord * dim, wordVec, t * dim, dim)
            }
        }

        val encIdsT = OnnxTensor.createTensor(env, LongBuffer.wrap(piece.ids), longArrayOf(1L, ne.toLong()))
        val wordVecT = OnnxTensor.createTensor(env, FloatBuffer.wrap(wordVec), longArrayOf(1L, ne.toLong(), dim.toLong()))
        val hasWordT = OnnxTensor.createTensor(env, arrayOf(hasWord))
        val spkT = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(spk)), longArrayOf(1L))
        val langT = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(lang)), longArrayOf(1L))

        return try {
            readerSession.run(
                mapOf(
                    "enc_ids" to encIdsT,
                    "word_vec" to wordVecT,
                    "has_word" to hasWordT,
                    "spk" to spkT,
                    "lang" to langT,
                ),
            ).use { res ->
                val hTensor = res.get("H").get() as OnnxTensor
                val out = FloatArray(ne * depth.hiddenDim)
                hTensor.floatBuffer.get(out)
                out
            }
        } finally {
            encIdsT.close()
            wordVecT.close()
            hasWordT.close()
            spkT.close()
            langT.close()
        }
    }

    private data class RenderedAudio(val audio: FloatArray, val totalFrames: Int)

    private fun renderSlice(
        decIds: LongArray,
        rows: List<IntArray>,
        dur: IntArray,
        styleVec: FloatArray,
        pitchShiftSemitones: Float,
    ): RenderedAudio {
        val prosody = MithiDepthAndDecoder.decodeProsody(meta, dur, rows, pitchShiftSemitones)
        val nd = decIds.size
        val totalFrames = prosody.totalFrames
        if (totalFrames <= 0 || nd <= 0) return RenderedAudio(FloatArray(0), 0)

        val aln = FloatArray(nd * totalFrames)
        var frameOffset = 0
        for (j in 0 until nd) {
            val d = dur[j]
            for (x in 0 until d) {
                aln[j * totalFrames + frameOffset] = 1.0f
                frameOffset++
            }
        }

        val idsT = OnnxTensor.createTensor(env, LongBuffer.wrap(decIds), longArrayOf(1L, nd.toLong()))
        val alnT = OnnxTensor.createTensor(env, FloatBuffer.wrap(aln), longArrayOf(1L, nd.toLong(), totalFrames.toLong()))
        val f0T = OnnxTensor.createTensor(env, FloatBuffer.wrap(prosody.f0), longArrayOf(1L, prosody.f0.size.toLong()))
        val enT = OnnxTensor.createTensor(env, FloatBuffer.wrap(prosody.en), longArrayOf(1L, prosody.en.size.toLong()))
        val styleT = OnnxTensor.createTensor(env, FloatBuffer.wrap(styleVec), longArrayOf(1L, 128L))

        return try {
            decoderSession.run(
                mapOf(
                    "ids" to idsT,
                    "aln" to alnT,
                    "f0" to f0T,
                    "en" to enT,
                    "style" to styleT,
                ),
            ).use { res ->
                val audioTensor = res.get("audio").get() as OnnxTensor
                val fb = audioTensor.floatBuffer
                val out = FloatArray(fb.remaining())
                fb.get(out)
                for (i in out.indices) {
                    if (out[i] < -1f) out[i] = -1f else if (out[i] > 1f) out[i] = 1f
                }
                RenderedAudio(out, totalFrames)
            }
        } finally {
            idsT.close()
            alnT.close()
            f0T.close()
            enT.close()
            styleT.close()
        }
    }

    private fun copyFloatBuffer(src: FloatBuffer): FloatBuffer {
        val dup = src.duplicate()
        val count = dup.remaining()
        val copy = java.nio.ByteBuffer.allocateDirect(count * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        copy.put(dup)
        copy.flip()
        return copy
    }

    override fun close() {
        runCatching { bertSession.close() }
        runCatching { readerSession.close() }
        runCatching { writerMemSession.close() }
        runCatching { writerKvSession.close() }
        runCatching { decoderSession.close() }
    }
}

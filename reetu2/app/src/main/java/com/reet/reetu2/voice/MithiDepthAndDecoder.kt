package com.reet.reetu2.voice

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure-Kotlin implementation of Mithi v1 Edge's quantized depth heads (13 prosody/duration/F0/energy/breath
 * predictors), deterministic Mulberry32 sampler, and F0/energy curve decoder. Zero Android UI
 * dependencies so host JVM tests verify bit-exact behavior directly against depth.bin & depth.json.
 */
object MithiDepthAndDecoder {

    data class MithiMeta(
        val name: String,
        val version: String,
        val sampleRate: Int,
        val languages: List<String>,
        val writerLangs: List<String>,
        val voices: List<String>,
        val writerTemp: Float,
        val writerTopP: Float,
        val voicingTemp: Float,
        val edgeMax: Int,
        val pitchShift: Float,
        val seed: Int,
        val maxPhonemesPerPiece: Int,
        val pauseIds: Set<Int>,
        val breathId: Int,
        val spaceId: Int,
        val names: List<String>,
        val dP: Int,
        val dE: Int,
        val refP: Int,
        val refE: Int,
        val pitchNone: Int,
        val nSt: Int,
        val nE: Int,
        val stLo: Float,
        val stStep: Float,
        val eLo: Float,
        val eStep: Float,
        val kPitch: Int,
    ) {
        companion object {
            fun fromJson(raw: String): MithiMeta {
                val j = JSONObject(raw)
                val inf = j.getJSONObject("inference")
                fun intList(arr: JSONArray): List<Int> = List(arr.length()) { arr.getInt(it) }
                fun strList(arr: JSONArray): List<String> = List(arr.length()) { arr.getString(it) }
                return MithiMeta(
                    name = j.getString("name"),
                    version = j.getString("version"),
                    sampleRate = j.optInt("sample_rate", 24_000),
                    languages = strList(j.getJSONArray("languages")),
                    writerLangs = strList(j.getJSONArray("writer_langs")),
                    voices = strList(j.getJSONArray("voices")),
                    writerTemp = inf.optDouble("writer_temp", 0.7).toFloat(),
                    writerTopP = inf.optDouble("writer_top_p", 1.0).toFloat(),
                    voicingTemp = inf.optDouble("voicing_temp", 0.0).toFloat(),
                    edgeMax = inf.optInt("edge_max", 2),
                    pitchShift = inf.optDouble("pitch_shift", 0.6).toFloat(),
                    seed = inf.optInt("seed", 0),
                    maxPhonemesPerPiece = inf.optInt("max_phonemes_per_piece", 400),
                    pauseIds = intList(j.getJSONArray("pause_ids")).toSet(),
                    breathId = j.optInt("breath_id", 7),
                    spaceId = j.optInt("space_id", 16),
                    names = strList(j.getJSONArray("names")),
                    dP = j.optInt("D_P", 80),
                    dE = j.optInt("D_E", 64),
                    refP = j.optInt("REF_P", 20),
                    refE = j.optInt("REF_E", 24),
                    pitchNone = j.optInt("PITCH_NONE", 81),
                    nSt = j.optInt("N_ST", 81),
                    nE = j.optInt("N_E", 65),
                    stLo = j.optDouble("ST_LO", -10.0).toFloat(),
                    stStep = j.optDouble("ST_STEP", 0.5).toFloat(),
                    eLo = j.optDouble("E_LO", -6.0).toFloat(),
                    eStep = j.optDouble("E_STEP", 0.25).toFloat(),
                    kPitch = j.optInt("K_PITCH", 5),
                )
            }
        }
    }

    internal data class TensorPart(
        val name: String,
        val part: String,
        val dtype: String,
        val shape: IntArray,
        val offset: Int,
    )

    internal class QuantMatrix(
        val rows: Int,
        val cols: Int,
        private val q: ByteArray?,
        private val s: FloatArray?,
        private val f: FloatArray?,
    ) {
        fun mv(x: FloatArray, bias: QuantMatrix?): FloatArray {
            val y = FloatArray(rows)
            val b = bias?.f
            if (q != null && s != null) {
                for (r in 0 until rows) {
                    var acc = 0f
                    val base = r * cols
                    for (c in 0 until cols) {
                        acc += q[base + c].toFloat() * x[c]
                    }
                    acc *= s[r]
                    y[r] = if (b != null) acc + b[r] else acc
                }
            } else if (f != null) {
                for (r in 0 until rows) {
                    var acc = 0f
                    val base = r * cols
                    for (c in 0 until cols) {
                        acc += f[base + c] * x[c]
                    }
                    y[r] = if (b != null) acc + b[r] else acc
                }
            }
            return y
        }

        fun addRow(acc: FloatArray, rowIndex: Int) {
            val o = rowIndex * cols
            if (q != null && s != null) {
                val scale = s[rowIndex]
                for (c in 0 until cols) {
                    acc[c] += q[o + c].toFloat() * scale
                }
            } else if (f != null) {
                for (c in 0 until cols) {
                    acc[c] += f[o + c]
                }
            }
        }
    }

    internal class DepthHead(
        val w1: QuantMatrix,
        val b1: QuantMatrix,
        val w2: QuantMatrix,
        val b2: QuantMatrix,
        val emb: QuantMatrix,
    )

    class MithiDepthModel private constructor(
        val hiddenDim: Int,
        internal val heads: List<DepthHead>,
    ) {
        fun predictLogits(headIndex: Int, acc: FloatArray): FloatArray {
            val h = heads[headIndex]
            val hidden = h.w1.mv(acc, h.b1)
            for (i in hidden.indices) {
                hidden[i] = gelu(hidden[i])
            }
            return h.w2.mv(hidden, h.b2)
        }

        fun addEmbedding(headIndex: Int, acc: FloatArray, valueIndex: Int) {
            heads[headIndex].emb.addRow(acc, valueIndex)
        }

        companion object {
            fun load(depthJsonFile: File, depthBinFile: File, meta: MithiMeta): MithiDepthModel =
                load(depthJsonFile.readText(Charsets.UTF_8), depthBinFile.readBytes(), meta)

            fun load(depthJsonRaw: String, depthBinBytes: ByteArray, meta: MithiMeta): MithiDepthModel {
                val root = JSONObject(depthJsonRaw)
                val hiddenDim = root.optInt("d", 256)
                val arr = root.getJSONArray("tensors")
                val partsByName = HashMap<String, HashMap<String, TensorPart>>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val sArr = o.getJSONArray("shape")
                    val shape = IntArray(sArr.length()) { sArr.getInt(it) }
                    val tp = TensorPart(
                        name = o.getString("name"),
                        part = o.getString("part"),
                        dtype = o.getString("dtype"),
                        shape = shape,
                        offset = o.getInt("offset"),
                    )
                    partsByName.getOrPut(tp.name) { HashMap() }[tp.part] = tp
                }

                val bb = ByteBuffer.wrap(depthBinBytes).order(ByteOrder.LITTLE_ENDIAN)
                fun readFloatArray(offset: Int, count: Int): FloatArray {
                    val out = FloatArray(count)
                    val view = bb.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                    view.position(offset)
                    for (i in 0 until count) out[i] = view.float
                    return out
                }

                fun buildMatrix(name: String): QuantMatrix {
                    val map = partsByName[name] ?: error("Missing depth tensor $name")
                    val p = map["q"] ?: map["f"] ?: error("Missing q/f part for $name")
                    val rows = if (p.shape.size == 2) p.shape[0] else 1
                    val cols = if (p.shape.size == 2) p.shape[1] else p.shape[0]
                    return if (map.containsKey("q")) {
                        val qPart = map.getValue("q")
                        val sPart = map.getValue("s")
                        val q = ByteArray(rows * cols)
                        System.arraycopy(depthBinBytes, qPart.offset, q, 0, q.size)
                        val s = readFloatArray(sPart.offset, rows)
                        QuantMatrix(rows, cols, q, s, null)
                    } else {
                        val f = readFloatArray(p.offset, rows * cols)
                        QuantMatrix(rows, cols, null, null, f)
                    }
                }

                val heads = meta.names.indices.map { k ->
                    DepthHead(
                        w1 = buildMatrix("w1_$k"),
                        b1 = buildMatrix("b1_$k"),
                        w2 = buildMatrix("w2_$k"),
                        b2 = buildMatrix("b2_$k"),
                        emb = buildMatrix("emb_$k"),
                    )
                }
                return MithiDepthModel(hiddenDim, heads)
            }
        }
    }

    /** Matches JS engine.mjs `rng(seed)` Mulberry32 PRNG. */
    class DeterministicRng(seed: Int) {
        private var state: UInt = if (seed == 0) 2654435769u else seed.toUInt()

        fun nextFloat(): Double {
            state += 1831565813u
            var t = state
            t = (t xor (t shr 15)) * (1u or t)
            t = t xor (t + (t xor (t shr 7)) * (61u or t))
            return ((t xor (t shr 14)).toDouble()) / 4294967296.0
        }
    }

    private const val SQRT1_2 = 0.7071067811865476

    internal fun gelu(x: Float): Float {
        val xd = x.toDouble()
        return (0.5 * xd * (1.0 + erfApprox(xd * SQRT1_2))).toFloat()
    }

    private fun erfApprox(x: Double): Double {
        val z = kotlin.math.abs(x)
        val t = 1.0 / (1.0 + 0.5 * z)
        val r = t * exp(
            -z * z - 1.26551223 + t * (
                1.00002368 + t * (
                    0.37409196 + t * (
                        0.09678418 + t * (
                            -0.18628806 + t * (
                                0.27886807 + t * (
                                    -1.13520398 + t * (
                                        1.48851587 + t * (
                                            -0.82215223 + t * 0.17087277
                                            )
                                        )
                                    )
                                )
                            )
                        )
                    )
                ),
        )
        return if (x >= 0.0) 1.0 - r else r - 1.0
    }

    internal fun sampleLogits(logits: FloatArray, temp: Float, rand: DeterministicRng): Int {
        var best = 0
        for (i in 1 until logits.size) {
            if (logits[i] > logits[best]) best = i
        }
        if (temp <= 0f) return best
        val p = DoubleArray(logits.size)
        var z = 0.0
        val invT = 1.0 / temp.toDouble()
        val maxVal = logits[best].toDouble()
        for (i in logits.indices) {
            val v = exp((logits[i].toDouble() - maxVal) * invT)
            p[i] = v
            z += v
        }
        var u = rand.nextFloat() * z
        for (i in p.indices) {
            u -= p[i]
            if (u <= 0.0) return i
        }
        return p.lastIndex
    }

    data class DecodedProsody(
        val f0: FloatArray,
        val en: FloatArray,
        val totalFrames: Int,
    )

    fun decodeProsody(
        meta: MithiMeta,
        durations: IntArray,
        rows: List<IntArray>,
        pitchShiftSemitones: Float,
    ): DecodedProsody {
        var totalFrames = 0
        for (d in durations) totalFrames += d
        val n = 2 * totalFrames
        val f0 = FloatArray(n)
        val en = FloatArray(n)

        fun interp(pts: FloatArray, len: Int, out: FloatArray, offset: Int) {
            val k = pts.size
            for (x in 0 until len) {
                val pos = (x + 0.5) * k / len - 0.5
                val v = when {
                    pos <= 0.0 -> pts[0]
                    pos >= k - 1 -> pts[k - 1]
                    else -> {
                        val j = floor(pos).toInt()
                        val frac = (pos - j).toFloat()
                        pts[j] * (1f - frac) + pts[j + 1] * frac
                    }
                }
                out[offset + x] = v
            }
        }

        val ePts = FloatArray(3)
        val pPts = FloatArray(meta.kPitch)
        var s = 0
        for (t in durations.indices) {
            val d = durations[t]
            if (d <= 0) continue
            val a = 2 * s
            val b = 2 * (s + d)
            s += d
            val r = rows[t]
            ePts[0] = meta.eLo + meta.eStep * r[9]
            ePts[1] = meta.eLo + meta.eStep * r[10]
            ePts[2] = meta.eLo + meta.eStep * r[11]
            interp(ePts, b - a, en, a)

            var hasUnvoiced = false
            for (pIdx in 0 until meta.kPitch) {
                val code = r[4 + pIdx]
                if (code == meta.pitchNone) {
                    hasUnvoiced = true
                    break
                }
                pPts[pIdx] = meta.stLo + meta.stStep * code
            }
            if (hasUnvoiced) continue

            val v0 = a + min(r[2], b - a)
            val v1 = b - min(r[3], b - a)
            if (v1 > v0) {
                val st = FloatArray(v1 - v0)
                interp(pPts, v1 - v0, st, 0)
                for (x in st.indices) {
                    f0[v0 + x] = (100.0 * 2.0.pow(st[x] / 12.0)).toFloat()
                }
            }
        }

        val shift = 2.0.pow(pitchShiftSemitones / 12.0).toFloat()
        if (shift != 1.0f) {
            for (i in f0.indices) {
                f0[i] *= shift
            }
        }
        return DecodedProsody(f0 = f0, en = en, totalFrames = totalFrames)
    }

    /** Adjusts single token duration cleanly with fractional residual carry across frames. */
    fun adjustDurationForSpeed(rawDur: Int, speed: Float, carryIn: Double): Pair<Int, Double> {
        if (speed == 1.0f || speed <= 0f) return rawDur to carryIn
        val x = rawDur.toDouble() / speed.toDouble() + carryIn
        val y = kotlin.math.round(x).toInt().coerceAtLeast(0)
        return y to (x - y)
    }
}

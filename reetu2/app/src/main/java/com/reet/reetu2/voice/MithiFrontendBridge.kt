package com.reet.reetu2.voice

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONArray
import java.io.File

/**
 * Interface abstracting Mithi v1 Edge's text-normalization + G2P + SentencePiece front-end.
 * On Android it delegates to [ChaquopyMithiFrontend] (backed by native libmithi_espeak.so);
 * JVM unit tests can supply a desktop Python / precomputed JSON implementation.
 */
interface MithiFrontend {
    fun warmUp(englishToo: Boolean = false)
    fun processPieces(text: String, lang: String, maxPhonemes: Int = 400): List<MithiPiece>
}

object MithiFrontendParser {

    /** Parses the JSON array returned by `mithi_tts.android_bridge.process(...)`. */
    fun parsePieces(jsonRaw: String): List<MithiPiece> {
        if (jsonRaw.isBlank()) return emptyList()
        val arr = JSONArray(jsonRaw)
        return List(arr.length()) { idx ->
            val obj = arr.getJSONObject(idx)
            val idsJson = obj.getJSONArray("ids")
            val wordsJson = obj.getJSONArray("words")
            val twJson = obj.getJSONArray("tok_word")
            val bertJson = obj.getJSONArray("bert_ids")
            val ownerJson = obj.getJSONArray("owner")
            MithiPiece(
                text = obj.optString("text"),
                norm = obj.optString("norm"),
                ps = obj.optString("ps"),
                ids = LongArray(idsJson.length()) { idsJson.getLong(it) },
                words = List(wordsJson.length()) { wordsJson.getString(it) },
                tokWord = IntArray(twJson.length()) { twJson.getInt(it) },
                nGroups = obj.optInt("n_groups"),
                bertIds = LongArray(bertJson.length()) { bertJson.getLong(it) },
                owner = IntArray(ownerJson.length()) { ownerJson.getInt(it) },
            )
        }
    }
}

/**
 * Production Android Mithi front-end running Mithi's exact Maya Indic text normalizer,
 * Misaki English lexicon G2P, native JNI eSpeak-NG phonemizer, and SentencePiece Unigram
 * tokenizer inside the persistent embedded Chaquopy Python runtime.
 */
class ChaquopyMithiFrontend(
    private val context: Context,
    private val paths: MithiAssetManager.MithiRuntimePaths,
) : MithiFrontend {

    private val lock = Any()

    @Volatile
    private var initialized = false

    @Volatile
    private var englishWarmed = false

    private fun ensureStarted(): File {
        if (!initialized) {
            synchronized(lock) {
                if (!initialized) {
                    val espeakOk = NativeEspeakG2p.init(paths.espeakDataDir.absolutePath)
                    check(espeakOk) { "Failed to initialize native eSpeak-NG data at ${paths.espeakDataDir}" }
                    if (!Python.isStarted()) {
                        Python.start(AndroidPlatform(context.applicationContext))
                    }
                    val py = Python.getInstance()
                    py.getModule("mithi_tts.android_bridge")
                        .callAttr("init", paths.rootDir.absolutePath)
                    initialized = true
                }
            }
        }
        return paths.rootDir
    }

    override fun warmUp(englishToo: Boolean) {
        val dir = ensureStarted()
        if (englishToo && !englishWarmed) {
            synchronized(lock) {
                if (!englishWarmed) {
                    Python.getInstance()
                        .getModule("mithi_tts.android_bridge")
                        .callAttr("warmup_english", dir.absolutePath)
                    englishWarmed = true
                }
            }
        }
    }

    override fun processPieces(text: String, lang: String, maxPhonemes: Int): List<MithiPiece> {
        val dir = ensureStarted()
        val jsonRaw = synchronized(lock) {
            Python.getInstance()
                .getModule("mithi_tts.android_bridge")
                .callAttr("process", dir.absolutePath, text, lang, maxPhonemes)
                .toString()
        }
        return MithiFrontendParser.parsePieces(jsonRaw)
    }
}

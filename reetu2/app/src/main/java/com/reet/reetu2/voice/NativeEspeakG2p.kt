package com.reet.reetu2.voice

/**
 * JNI bridge to native libmithi_espeak.so (eSpeak-NG 1.52.0 static core) plus
 * Mithi/Misaki tie-character formatting so Indic & fallback English G2P runs in
 * sub-millisecond native C on any thread without WebView or external processes.
 */
object NativeEspeakG2p {

    private val MARKS_REGEX = Regex("""[;:,.!?¡¿—…"“”(){}\[\]«»]+""")
    private val PAREN_NOTES_REGEX = Regex("""\([^)]*?\)""")
    private val PIPE_REGEX = Regex("""\s*\|\s*""")

    @Volatile
    private var nativeLoaded = false

    @Volatile
    private var initializedDataPath: String? = null

    private fun ensureLibraryLoaded() {
        if (nativeLoaded) return
        synchronized(this) {
            if (!nativeLoaded) {
                System.loadLibrary("mithi_espeak")
                nativeLoaded = true
            }
        }
    }

    fun init(espeakDataDir: String): Boolean {
        ensureLibraryLoaded()
        if (initializedDataPath == espeakDataDir) return true
        synchronized(this) {
            if (initializedDataPath == espeakDataDir) return true
            val sr = nativeInit(espeakDataDir)
            if (sr > 0) {
                initializedDataPath = espeakDataDir
                return true
            }
            return false
        }
    }

    /**
     * Called directly from Chaquopy Python (mithi_tts.misaki._phonemizer) to produce the exact
     * tied-IPA string expected by misaki.espeak.EspeakG2P & EspeakFallback.
     */
    @JvmStatic
    fun phonemizeForMisaki(text: String, lang: String): String {
        if (text.isBlank()) return ""
        val cleanVoice = mapEspeakVoice(lang)
        val matches = MARKS_REGEX.findAll(text).toList()
        if (matches.isEmpty()) return phonemizeLine(text, cleanVoice)
        val sb = StringBuilder()
        var last = 0
        for (m in matches) {
            val chunk = text.substring(last, m.range.first)
            if (chunk.isNotBlank()) {
                sb.append(phonemizeLine(chunk, cleanVoice).trimEnd())
            }
            sb.append(m.value).append(' ')
            last = m.range.last + 1
        }
        val tail = text.substring(last)
        if (tail.isNotBlank()) {
            sb.append(phonemizeLine(tail, cleanVoice))
        }
        return sb.toString()
    }

    internal fun mapEspeakVoice(lang: String): String = when (lang.trim().lowercase()) {
        "en-us", "en" -> "en-us"
        "en-gb" -> "en-gb"
        "or" -> "or"
        else -> lang.trim().lowercase().substringBefore('-').substringBefore('_').ifBlank { "hi" }
    }

    private fun phonemizeLine(text: String, voice: String): String {
        val raw = nativeRawPhonemize(text, voice)
        var line = PIPE_REGEX.replace(raw, " ")
            .trim()
            .replace('\n', ' ')
            .replace("  ", " ")
        line = PAREN_NOTES_REGEX.replace(line, "")
        if (line.isBlank()) return ""
        val sb = StringBuilder()
        for (word in line.split(' ')) {
            val pieces = word.trim().split('_').filter { it.isNotEmpty() }
            for (p in pieces) {
                sb.append(tiePhoneme(p))
            }
            sb.append(' ')
        }
        return sb.toString()
    }

    internal fun tiePhoneme(phoneme: String): String {
        val sb = StringBuilder(phoneme.length * 2)
        var i = 0
        while (i < phoneme.length && (phoneme[i] == 'ˈ' || phoneme[i] == 'ˌ')) {
            sb.append(phoneme[i])
            i++
        }
        var first = true
        while (i < phoneme.length) {
            val cp = phoneme.codePointAt(i)
            val charCount = Character.charCount(cp)
            if (!first && cp !in 688..879) {
                sb.append('^')
            }
            sb.appendCodePoint(cp)
            first = false
            i += charCount
        }
        return sb.toString()
    }

    @JvmStatic
    private external fun nativeInit(dataPath: String): Int

    @JvmStatic
    private external fun nativeRawPhonemize(text: String, lang: String): String
}

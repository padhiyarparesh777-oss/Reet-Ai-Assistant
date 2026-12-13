package com.reet.assistant.voice

data class WakeMatchResult(
    val matchedPhrase: String,
    val trailingCommand: String,
)

object WakeWordMatcher {
    private val PHONETIC_GREETING_ALIASES = listOf(
        "hello reeth",
        "hey reeth",
        "hello read",
        "hey read",
        "hi read",
        "ok read",
        "hello rit",
        "hey rit",
        "hi rit",
        "hello wreath",
        "hey wreath",
        "namaste reet",
        "namaste read",
        "halo reet",
    )

    fun parsePhrases(rawPhrases: String): List<String> {
        return rawPhrases
            .split(',', '\n')
            .map { it.trim().lowercase().replace(Regex("""\s+"""), " ") }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedByDescending { it.length }
    }

    fun match(
        transcript: String,
        rawPhrases: String,
        smartPhonetic: Boolean = true,
    ): WakeMatchResult? {
        val text = transcript.trim()
        if (text.isEmpty()) return null

        val basePhrases = parsePhrases(rawPhrases)
        val candidates = if (smartPhonetic) {
            (basePhrases + PHONETIC_GREETING_ALIASES)
                .distinct()
                .sortedByDescending { it.length }
        } else {
            basePhrases
        }

        var bestStart = Int.MAX_VALUE
        var bestLength = -1
        var bestMatchEnd = -1
        var bestPhrase = ""

        for (phrase in candidates) {
            val words = phrase.split(' ').filter { it.isNotBlank() }
            if (words.isEmpty()) continue
            val pattern = Regex(
                """(?:^|[\s,.!?])""" + words.joinToString("""[\s,.!?]+""") { Regex.escape(it) } + """(?:$|[\s,.!?:;-]+)""",
                RegexOption.IGNORE_CASE,
            )
            val m = pattern.find(text) ?: continue
            val start = m.range.first
            val end = m.range.last
            if (start < bestStart || (start == bestStart && phrase.length > bestLength)) {
                bestStart = start
                bestLength = phrase.length
                bestMatchEnd = end
                bestPhrase = phrase
            }
        }

        if (bestMatchEnd < 0) return null

        val trailing = text.substring(bestMatchEnd + 1)
            .trimStart(' ', ',', '.', '!', '?', ':', ';', '-')
            .trim()

        return WakeMatchResult(
            matchedPhrase = bestPhrase,
            trailingCommand = trailing,
        )
    }

    fun findBestMatch(
        alternatives: List<String>,
        rawPhrases: String,
        smartPhonetic: Boolean = true,
    ): WakeMatchResult? {
        for (alt in alternatives) {
            val matched = match(alt, rawPhrases, smartPhonetic)
            if (matched != null) return matched
        }
        return null
    }
}

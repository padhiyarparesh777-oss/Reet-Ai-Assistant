package com.reet.reetu2.ai

import java.util.Locale

/**
 * Pure-Kotlin detection of spoken/typed Jarvis Mode on/off commands.
 *
 * Supports Hinglish, English, Devanagari and Gujarati phrasings so toggling
 * Jarvis Mode never depends on an LLM round-trip or network connectivity.
 */
object JarvisModePolicy {
    enum class Action { ENABLE, DISABLE }

    private val LEADING_FILLERS = Regex(
        """^(?:(?:hey|ok|okay|arre|arrey|achha|accha|please|plz|zara|sun|suno|abhi|jaldi)\s+)+""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_FILLERS = Regex(
        """(?:\s+(?:please|plz|zara|abhi|jaldi|kar\s+do|kardo|krdo|karo|karna|do))+$""",
        RegexOption.IGNORE_CASE,
    )
    private val PUNCTUATION = Regex("""[.,!;:…।॥"'“”‘’()\-]+""")
    private val WHITESPACE = Regex("""\s+""")

    private val SCRIPT_REPLACEMENTS: List<Pair<String, String>> = listOf(
        "जार्विस" to "jarvis",
        "जार्वीस" to "jarvis",
        "જાર્વિસ" to "jarvis",
        "જારવિસ" to "jarvis",
        "मोड" to "mode",
        "મોડ" to "mode",
        "ऑन" to "on",
        "ऑफ" to "off",
        "ऑफ़" to "off",
        "ઑન" to "on",
        "ઓન" to "on",
        "ઑફ" to "off",
        "ઓફ" to "off",
        "ચાલુ" to "on",
        "ચાલૂ" to "on",
        "બંધ" to "off",
        "चालू" to "on",
        "बंद" to "off",
        "करो" to "karo",
        "कर" to "kar",
        "दो" to "do",
        "કરો" to "karo",
        "કર" to "kar",
        "આપો" to "do",
        "कृपया" to "please",
        "કૃપા" to "please",
        "કરીને" to "kar",
    )

    private val NEGATIVE_GUARD = Regex("""\b(?:mat|nahi|nahin|na|not|dont|don't|never)\b""", RegexOption.IGNORE_CASE)

    private val LEADING_GREETING = Regex("""^(?:(?:hey|ok|okay|hi|hello|arre|arrey|achha|accha|please|plz|zara|sun|suno|abhi|jaldi)\s+)+""", RegexOption.IGNORE_CASE)
    private val REETU_WAKE = Regex("""^(?:reetu2?\.?0?|reet)[,:\s]+(?=.*jarvis)""", RegexOption.IGNORE_CASE)
    private val DUPLICATE_JARVIS = Regex("""^jarvis[,:\s]+(?=jarvis\b)""", RegexOption.IGNORE_CASE)

    private val ENABLE_PATTERNS = listOf(
        // "turn on jarvis mode", "enable jarvis mode", "activate jarvis", "start jarvis mode"
        Regex("""^(?:turn\s+on|enable|activate|start|launch|switch\s+on)\s+(?:the\s+)?(?:jarvis|jarvis\s+(?:mode|ai|agent))$"""),
        // "turn jarvis mode on"
        Regex("""^turn\s+jarvis(?:\s+(?:mode|ai|agent))?\s+on$"""),
        // "jarvis mode on", "jarvis on", "jarvis mode ko on", "jarvis ko chalu" (karo stripped)
        Regex("""^jarvis(?:\s+(?:mode|ai|agent))?(?:\s+ko)?\s+(?:on|chalu|start|active|activate|enable)$"""),
        Regex("""^(?:jarvis(?:\s+mode)?\s+)?(?:chalu|on)\s+jarvis(?:\s+mode)?$"""),
    )

    private val DISABLE_PATTERNS = listOf(
        Regex("""^(?:turn\s+off|disable|deactivate|stop|exit|switch\s+off)\s+(?:the\s+)?(?:jarvis|jarvis\s+(?:mode|ai|agent))$"""),
        Regex("""^turn\s+jarvis(?:\s+(?:mode|ai|agent))?\s+off$"""),
        Regex("""^jarvis(?:\s+(?:mode|ai|agent))?(?:\s+ko)?\s+(?:off|band|disable|deactivate|stop|exit)$"""),
        Regex("""^(?:jarvis(?:\s+mode)?\s+)?(?:band|off)\s+jarvis(?:\s+mode)?$"""),
    )

    fun parseCommand(rawInput: String): Action? {
        val raw = rawInput.trim()
        if (raw.isEmpty() || raw.length > 80 || raw.contains('?')) return null
        var norm = raw.lowercase(Locale.ROOT)
        for ((from, to) in SCRIPT_REPLACEMENTS) {
            if (norm.contains(from)) norm = norm.replace(from, " $to ")
        }
        norm = PUNCTUATION.replace(norm, " ")
        norm = WHITESPACE.replace(norm, " ").trim()
        if (norm.isEmpty()) return null
        // Remove greeting/wake prefixes such as "Reetu, ..." / "Hey Jarvis, Jarvis mode on".
        norm = LEADING_GREETING.replace(norm, "").trim()
        norm = REETU_WAKE.replace(norm, "").trim()
        norm = DUPLICATE_JARVIS.replace(norm, "").trim()
        norm = LEADING_GREETING.replace(norm, "").trim()
        norm = DUPLICATE_JARVIS.replace(norm, "").trim()
        norm = TRAILING_FILLERS.replace(norm, "").trim()
        if (norm.isEmpty()) return null
        // Second pass for phrases like "jarvis mode please on karo" / repeated fillers.
        norm = LEADING_GREETING.replace(norm, "").trim()
        norm = DUPLICATE_JARVIS.replace(norm, "").trim()
        norm = TRAILING_FILLERS.replace(norm, "").trim()
        if (NEGATIVE_GUARD.containsMatchIn(norm)) return null
        if (ENABLE_PATTERNS.any { it.matches(norm) }) return Action.ENABLE
        if (DISABLE_PATTERNS.any { it.matches(norm) }) return Action.DISABLE
        return null
    }

    fun confirmationFor(action: Action): String = when (action) {
        Action.ENABLE -> "Jarvis Mode on. Main Jarvis hoon — boliye, kya karna hai?"
        Action.DISABLE -> "Jarvis Mode off. Reetu wapas aa gayi."
    }
}

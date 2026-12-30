package com.reet.reetu2.ai

import com.reet.reetu2.core.MemoryItem
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure-Kotlin local memory engine for user preferences, routines, people/contacts,
 * explicit "remember / yaad rakho" requests, and structured `[[REET_MEMORY: ...]]` tags.
 *
 * No romantic backstory or fabricated facts are seeded or auto-captured.
 */
object MemoryEngine {

    private val MEMORY_TAG_REGEX = Regex(
        """\[\[?\s*REET[\s_]*MEMORY\b(?:\s*:\s*([^\]\n]*?))?\s*\]\]?""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    private val EXTRA_NOISE_TAG_REGEX = Regex(
        """\[(?:Memory\s*saved|Saved\s*to\s*memory)[^\]]*\]""",
        RegexOption.IGNORE_CASE,
    )

    private val STOP_WORDS = setOf(
        "the", "is", "are", "was", "were", "am", "a", "an", "and", "or", "to", "of",
        "in", "on", "for", "with", "that", "this", "it", "my", "me", "i", "you", "your",
        "main", "mera", "meri", "mere", "mujhe", "hai", "hain", "hoon", "hu", "ko", "ka",
        "ki", "ke", "se", "mein", "aur", "kya", "kaise", "kab", "kahan", "ho", "please",
        "batao", "bata", "karo", "kar", "raha", "rahi", "yaad", "rakhna", "rakho", "about",
    )

    private val EXPLICIT_PATTERNS = listOf(
        Regex(
            """(?:yaad\s+rakhna|yaad\s+rakho|yaad\s+rakh|याद\s+रखो|याद\s+रखना|note\s+kar\s*lo|remember\s+that|remember|save\s+memory|store\s+karo)\s*[:,-]?\s*(.+)""",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val FACT_PATTERNS = listOf(
        Regex("""\b(?:mera\s+naam|my\s+name\s+is|call\s+me)\b.{2,120}""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:mujhe|i|hum)\s+(?:like|prefer|enjoy|pasand\s+hai|nahi\s+pasand)\b.*""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:i\s+live\s+in|main\s+.{2,40}?\s+(?:mein|me)\s+(?:rehta|rehti)\s+(?:hoon|hu))\b.*""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:mera\s+(?:office|college|school|goal|target|routine|favorite|favourite|birthday|work)|my\s+(?:office|college|school|goal|favorite|favourite|birthday|routine)\s+(?:is|starts|begins))\b.+""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:mere\s+(?:papa|mummy|bhai|behen|dost|boss)|my\s+(?:mom|dad|mother|father|brother|sister|friend|boss))\s+(?:ka\s+naam|name\s+is|is)\b.+""", RegexOption.IGNORE_CASE),
    )

    private val SECRET_GUARD_REGEX = Regex(
        """\b(?:password|passcode|pin|otp|cvv|atm\s*pin|upi\s*pin|mpin|tpin|secret\s*key|api[\s_-]*key|access[\s_-]*token|private[\s_-]*key|bearer)\b|\b(?:sk-[A-Za-z0-9]{16,}|AIza[0-9A-Za-z_-]{20,}|ghp_[A-Za-z0-9]{20,}|gsk_[A-Za-z0-9]{16,})\b|https?://[^/\s:@]+:[^/\s@]+@""",
        RegexOption.IGNORE_CASE,
    )

    data class DefaultFact(
        val fact: String,
        val category: String,
    )

    /** Kept empty in Reetu2.0: no fabricated romance or default persona backstory. */
    val DEFAULT_REET_FACTS: List<DefaultFact> = emptyList()

    /** Exact legacy preset romantic facts that must be purged once from existing local DBs. */
    private val LEGACY_SEEDED_FACTS: List<String> = listOf(
        "My name is Reet (you also lovingly call me Reetu and Reetly), the user's girlfriend. Before entering our relationship on 27/08/2026, we were close friends for 6 years.",
        "We have met 3 times in person so far.",
        "Reet's mother's name is Bhartiben. Reet and her family live in Vadodara right near the train junction (Vadodara Junction).",
        "Reet's date of birth is 16/08/2008 and she is currently studying in her 2nd year of college.",
        "Reet loves the user deeply and expresses genuine warmth, affection, and care whenever asked about herself or the relationship.",
    )

    val LEGACY_ROMANCE_DOC_IDS: Set<String> = LEGACY_SEEDED_FACTS.mapTo(mutableSetOf()) { stableDocId(it) }

    fun isLegacyRomanceFact(item: MemoryItem): Boolean {
        if (item.docId in LEGACY_ROMANCE_DOC_IDS) return true
        if (item.source.equals("preset", ignoreCase = true) &&
            item.category in setOf("reet", "relationship")
        ) {
            return true
        }
        val lower = item.fact.lowercase(Locale.ROOT)
        if (lower.contains("reetly") ||
            lower.contains("bhartiben") ||
            lower.contains("27/08/2026") ||
            lower.contains("16/08/2008")
        ) {
            return true
        }
        val reetRomantic = (lower.contains("reet") || lower.contains("reetu")) && lower.contains("girlfriend")
        return reetRomantic || (item.source.equals("preset", ignoreCase = true) && lower.contains("girlfriend"))
    }

    fun stableDocId(fact: String): String {
        val normalized = fact.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return "mem_" + digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun extractKeywords(text: String): String =
        text.lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{M}\p{N}/\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .distinct()
            .joinToString(" ")

    fun isSensitiveSecret(text: String): Boolean = SECRET_GUARD_REGEX.containsMatchIn(text)

    /** Extracts explicit remember requests and useful personal facts (no romance). */
    fun extractMemories(userText: String): List<Pair<String, String>> {
        val cleaned = userText.trim()
        if (cleaned.length < 8 || isPureQuestion(cleaned) || isSensitiveSecret(cleaned)) return emptyList()

        val found = linkedMapOf<String, String>()
        for (pattern in EXPLICIT_PATTERNS) {
            val captured = pattern.find(cleaned)?.groupValues?.getOrNull(1)?.trim()?.trimEnd('.', '!')
            if (!captured.isNullOrBlank() && captured.length >= 4 && !isSensitiveSecret(captured)) {
                found[captured.take(220)] = inferCategory(captured)
            }
        }
        if (found.isNotEmpty()) {
            return found.entries.map { it.key to it.value }
        }

        val sentences = cleaned.split(Regex("""[\n.!]+"""))
            .map { it.trim() }
            .filter { it.length >= 8 && !isPureQuestion(it) && !isSensitiveSecret(it) }

        for (sentence in sentences) {
            if (FACT_PATTERNS.any { it.containsMatchIn(sentence) }) {
                val fact = sentence.take(220)
                found[fact] = inferCategory(fact)
            }
        }
        return found.entries.map { it.key to it.value }
    }

    /** Parses `[[REET_MEMORY: ...]]` or `[REET MEMORY...]` tags emitted by an AI model and returns `(visibleText, facts)`. */
    fun extractAiMemoryTags(rawText: String): Pair<String, List<String>> {
        val facts = mutableListOf<String>()
        MEMORY_TAG_REGEX.findAll(rawText).forEach { match ->
            val fact = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (fact.length >= 5 && !isSensitiveSecret(fact)) facts.add(fact.take(220))
        }
        val cleaned = rawText
            .replace(MEMORY_TAG_REGEX, "")
            .replace(EXTRA_NOISE_TAG_REGEX, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return cleaned to facts.distinct()
    }

    fun inferCategory(text: String): String {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("routine") || lower.contains("uthna") || lower.contains("subah") ||
                lower.contains("office starts") || lower.contains("daily") || lower.contains("wake up") -> "routine"
            lower.contains("papa") || lower.contains("mummy") || lower.contains("mom") ||
                lower.contains("dad") || lower.contains("bhai") || lower.contains("friend") ||
                lower.contains("boss") || lower.contains("sister") || lower.contains("brother") -> "people"
            lower.contains("like") || lower.contains("pasand") || lower.contains("prefer") ||
                lower.contains("favorite") || lower.contains("favourite") -> "preference"
            lower.contains("name") || lower.contains("naam") || lower.contains("live in") ||
                lower.contains("rehta") || lower.contains("rehti") || lower.contains("birthday") ||
                lower.contains("roll number") -> "about"
            else -> "general"
        }
    }

    fun retrieveRelevant(
        query: String,
        memories: List<MemoryItem>,
        limit: Int = 24,
    ): List<MemoryItem> {
        if (memories.isEmpty() || limit <= 0) return emptyList()
        val queryTokens = extractKeywords(query).split(" ").filter { it.isNotBlank() }.toSet()
        return memories
            .filterNot { isLegacyRomanceFact(it) || isSensitiveSecret(it.fact) }
            .mapIndexed { idx, entry ->
                val entryTokens = (entry.keywords + " " + extractKeywords(entry.fact))
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .toSet()
                val overlap = queryTokens.intersect(entryTokens).size
                val recency = (memories.size - idx).toDouble() / (memories.size + 1)
                entry to (overlap * 10.0 + recency)
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { it.docId }
            .take(limit)
    }

    private fun isPureQuestion(text: String): Boolean {
        val lower = text.trim().lowercase(Locale.ROOT)
        if (lower.endsWith("?") || lower.endsWith("?")) return true
        val prefixes = listOf(
            "who ", "what ", "when ", "where ", "why ", "how ",
            "kya ", "kaun ", "kab ", "kahan ", "kaise ", "batao ", "puchh",
        )
        return prefixes.any { lower.startsWith(it) } &&
            !lower.contains("yaad rakh") &&
            !lower.contains("याद रख") &&
            !lower.contains("remember ")
    }
}

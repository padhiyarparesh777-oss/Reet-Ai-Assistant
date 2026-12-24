package com.reet.reetu2.ai

import com.reet.reetu2.core.MemoryItem
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure-Kotlin permanent memory engine for Reet persona facts, daily life
 * updates shared in chat, and structured `[[REET_MEMORY: ...]]` tags.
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
        "batao", "bata", "karo", "kar", "raha", "rahi", "yaad", "rakhna", "about",
    )

    private val EXPLICIT_PATTERNS = listOf(
        Regex(
            """(?:yaad\s+rakhna|yaad\s+rakh|note\s+kar\s*lo|remember\s+that|remember|save\s+memory|store\s+karo)\s*[:,-]?\s*(.+)""",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val FACT_PATTERNS = listOf(
        Regex("""\b(?:reet|reetu|reetly)\b.{4,180}""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:bhartiben|vadodara|junction|girlfriend|gf|relationship|anniversary|college|clg|mummy)\b.{3,160}""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:mera\s+naam|my\s+name\s+is|call\s+me|meri\s+gf|my\s+girlfriend)\b.{2,120}""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:mujhe|i|hum)\s+(?:like|love|prefer|enjoy|pasand\s+hai|nahi\s+pasand|mile|met)\b.*""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:i\s+live\s+in|main\s+.{2,40}?\s+(?:mein|me)\s+(?:rehta|rehti)\s+(?:hoon|hu))\b.*""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:mera\s+(?:goal|target|routine|favorite|favourite|birthday)|my\s+(?:goal|favorite|favourite|birthday|routine)\s+is)\b.+""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:aaj|yesterday|kal|date|dob)\s+.{6,160}""", RegexOption.IGNORE_CASE),
    )

    data class DefaultFact(
        val fact: String,
        val category: String,
    )

    /** Core relationship & Reet facts requested by the user (editable & deletable in Special Features). */
    val DEFAULT_REET_FACTS: List<DefaultFact> = listOf(
        DefaultFact(
            fact = "My name is Reet (you also lovingly call me Reetu and Reetly), the user's girlfriend. Before entering our relationship on 27/08/2026, we were close friends for 6 years.",
            category = "reet",
        ),
        DefaultFact(
            fact = "We have met 3 times in person so far.",
            category = "relationship",
        ),
        DefaultFact(
            fact = "Reet's mother's name is Bhartiben. Reet and her family live in Vadodara right near the train junction (Vadodara Junction).",
            category = "reet",
        ),
        DefaultFact(
            fact = "Reet's date of birth is 16/08/2008 and she is currently studying in her 2nd year of college.",
            category = "reet",
        ),
        DefaultFact(
            fact = "Reet loves the user deeply and expresses genuine warmth, affection, and care whenever asked about herself or the relationship.",
            category = "relationship",
        ),
    )

    fun stableDocId(fact: String): String {
        val normalized = fact.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return "mem_" + digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun extractKeywords(text: String): String =
        text.lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9/\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .distinct()
            .joinToString(" ")

    /** Extracts daily memorable updates stated in chat (English, Hindi, or Hinglish). */
    fun extractMemories(userText: String): List<Pair<String, String>> {
        val cleaned = userText.trim()
        if (cleaned.length < 8 || isPureQuestion(cleaned)) return emptyList()

        val found = linkedMapOf<String, String>()
        for (pattern in EXPLICIT_PATTERNS) {
            val captured = pattern.find(cleaned)?.groupValues?.getOrNull(1)?.trim()?.trimEnd('.', '!')
            if (!captured.isNullOrBlank() && captured.length >= 5) {
                found[captured.take(220)] = inferCategory(captured)
            }
        }
        if (found.isNotEmpty()) {
            return found.entries.map { it.key to it.value }
        }

        val sentences = cleaned.split(Regex("""[\n.!]+"""))
            .map { it.trim() }
            .filter { it.length >= 8 && !isPureQuestion(it) }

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
            if (fact.length >= 5) facts.add(fact.take(220))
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
            lower.contains("reet") || lower.contains("reetu") || lower.contains("reetly") ||
                lower.contains("bhartiben") || lower.contains("vadodara") -> "reet"
            lower.contains("relation") || lower.contains("27/08") || lower.contains("anniversary") || lower.contains("gf") -> "relationship"
            lower.contains("like") || lower.contains("pasand") || lower.contains("love") -> "preference"
            else -> "general"
        }
    }

    fun retrieveRelevant(
        query: String,
        memories: List<MemoryItem>,
        limit: Int = 18,
    ): List<MemoryItem> {
        if (memories.isEmpty() || limit <= 0) return emptyList()
        val coreReet = memories.filter { it.category == "reet" || it.category == "relationship" }
        val others = memories.filterNot { it.category == "reet" || it.category == "relationship" }

        val queryTokens = extractKeywords(query).split(" ").filter { it.isNotBlank() }.toSet()
        val rankedOthers = others.mapIndexed { idx, entry ->
            val entryTokens = (entry.keywords + " " + extractKeywords(entry.fact))
                .split(" ")
                .filter { it.isNotBlank() }
                .toSet()
            val overlap = queryTokens.intersect(entryTokens).size
            val recency = (others.size - idx).toDouble() / (others.size + 1)
            entry to (overlap * 10.0 + recency)
        }.sortedByDescending { it.second }.map { it.first }

        return (coreReet + rankedOthers).distinctBy { it.docId }.take(limit)
    }

    private fun isPureQuestion(text: String): Boolean {
        val lower = text.trim().lowercase(Locale.ROOT)
        if (lower.endsWith("?")) return true
        val prefixes = listOf(
            "who ", "what ", "when ", "where ", "why ", "how ",
            "kya ", "kaun ", "kab ", "kahan ", "kaise ", "batao ", "puchh",
        )
        return prefixes.any { lower.startsWith(it) } &&
            !lower.contains("yaad rakh") &&
            !lower.contains("remember ")
    }
}

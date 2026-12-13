package com.reet.assistant.data

data class MemoryEntry(
    val id: Long,
    val fact: String,
    val keywords: String,
    val createdAt: Long,
)

object MemoryEngine {
    private val STOP_WORDS = setOf(
        "the", "is", "are", "was", "were", "am", "a", "an", "and", "or", "to", "of",
        "in", "on", "for", "with", "that", "this", "it", "my", "me", "i", "you", "your",
        "main", "mera", "meri", "mere", "mujhe", "hai", "hain", "hoon", "hu", "ko", "ka",
        "ki", "ke", "se", "mein", "me", "aur", "kya", "kaise", "kab", "kahan", "ho",
        "please", "batao", "bata", "karo", "kar", "raha", "rahi", "yaad", "rakhna"
    )

    private val EXPLICIT_PATTERNS = listOf(
        Regex("""(?:yaad\s+rakhna|yaad\s+rakh|note\s+kar\s*lo|remember\s+that|remember|save\s+memory)\s*[:,-]?\s*(.+)""", RegexOption.IGNORE_CASE),
    )

    private val FACT_PATTERNS = listOf(
        Regex("""\b(?:mera\s+naam|my\s+name\s+is|call\s+me)\s+([a-zA-Z][a-zA-Z0-9 ._-]{1,40})""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:mujhe|i)\s+(?:like|love|prefer|enjoy|pasand\s+hai|nahi\s+pasand)\b.*""", RegexOption.IGNORE_CASE),
        Regex("""\bmujhe\s+.{3,80}?\s+(?:nahi\s+)?pasand\s+hai\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:i\s+live\s+in|main\s+.{2,40}?\s+(?:mein|me)\s+(?:rehta|rehti)\s+(?:hoon|hu))\b.*""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:mera\s+(?:goal|target|routine|favorite|favourite)|my\s+(?:goal|favorite|favourite|routine)\s+is)\b.+""", RegexOption.IGNORE_CASE),
        Regex("""\bmain\s+.{3,60}?\s+(?:seekh|padh|kaam\s+kar)\s+raha\s+(?:hoon|hu)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bi\s+(?:work\s+(?:at|as|on)|am\s+learning|am\s+building)\s+.{3,80}""", RegexOption.IGNORE_CASE),
    )

    fun extractMemories(userText: String): List<String> {
        val cleaned = userText.trim()
        if (cleaned.length < 6 || cleaned.endsWith("?")) {
            return emptyList()
        }

        val candidates = linkedSetOf<String>()
        for (pattern in EXPLICIT_PATTERNS) {
            val match = pattern.find(cleaned)
            val captured = match?.groupValues?.getOrNull(1)?.trim()?.trimEnd('.', '!')
            if (!captured.isNullOrBlank() && captured.length >= 4) {
                candidates.add(captured.take(180))
            }
        }
        if (candidates.isNotEmpty()) {
            return candidates.toList()
        }

        val sentences = cleaned.split(Regex("""[\n.!]+"""))
            .map { it.trim() }
            .filter { it.length >= 6 && !it.endsWith("?") }

        for (sentence in sentences) {
            for (pattern in FACT_PATTERNS) {
                if (pattern.containsMatchIn(sentence)) {
                    candidates.add(sentence.take(180))
                    break
                }
            }
        }
        return candidates.toList()
    }

    fun extractKeywords(text: String): String {
        return text.lowercase()
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .distinct()
            .joinToString(" ")
    }

    fun retrieveRelevant(
        query: String,
        memories: List<MemoryEntry>,
        limit: Int = 6,
    ): List<MemoryEntry> {
        if (memories.isEmpty() || limit <= 0) return emptyList()

        val queryTokens = extractKeywords(query).split(" ").filter { it.isNotBlank() }.toSet()
        return memories
            .mapIndexed { idx, entry ->
                val entryTokens = (entry.keywords + " " + extractKeywords(entry.fact))
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .toSet()
                val overlap = queryTokens.intersect(entryTokens).size
                val isIdentity = entry.fact.contains("naam", ignoreCase = true) ||
                    entry.fact.contains("name", ignoreCase = true)
                val recencyBoost = (memories.size - idx).toDouble() / (memories.size + 1)
                val score = overlap * 10.0 + (if (isIdentity) 2.5 else 0.0) + recencyBoost
                entry to score
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    fun formatMemoryContext(memories: List<MemoryEntry>): String {
        if (memories.isEmpty()) return ""
        return "[Memory context: " + memories.joinToString("; ") { it.fact } + "]"
    }
}

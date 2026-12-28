package com.reet.reetu2.voice

/**
 * Text sanitation for OpenBMB/VoxCPM synthesis. Strips Markdown, footers, emojis,
 * and parentheses (`()` / `（）`) so spoken text cannot collide with VoxCPM2's
 * `(control_instruction)target_text` prompt framing.
 */
object VoxCpmTextProcessor {

    private val phoneActionFooterRegex = Regex("""\n\n\*?\*?Phone Actions?\*?\*?[\s\S]*$""")
    private val memoryFooterRegex = Regex("""\n\n_Saved to memory:[\s\S]*$""")
    private val markdownLinkRegex = Regex("""\[([^\]]+)]\(([^)]+)\)""")
    private val urlRegex = Regex("""https?://\S+""")
    private val codeBlockRegex = Regex("""```[\s\S]*?```""")
    private val inlineCodeRegex = Regex("""`([^`]+)`""")
    private val markdownEmphasisRegex = Regex("""[*_~]+""")
    private val markdownHeaderOrRuleRegex = Regex("""[#>|]""")
    private val emojiAndSymbolsRegex = Regex("""[\p{So}\uFE0F\u200D✓✗•●▪]+""")
    private val parensRegex = Regex("""[()（）]""")
    private val multiSpaceRegex = Regex("""\s+""")
    private val spaceBeforePunctRegex = Regex("""\s+([.,!?;:])""")

    fun prepareSpeechText(raw: String): String {
        val cleaned = raw
            .replace(phoneActionFooterRegex, "")
            .replace(memoryFooterRegex, "")
            .replace(codeBlockRegex, " ")
            .replace(inlineCodeRegex, "$1")
            .replace(markdownLinkRegex, "$1")
            .replace(urlRegex, " link ")
            .replace(markdownEmphasisRegex, "")
            .replace(markdownHeaderOrRuleRegex, " ")
            .replace(emojiAndSymbolsRegex, " ")
            .replace(parensRegex, " ")
            .replace("—", ", ")
            .replace("–", ", ")
            .replace(multiSpaceRegex, " ")
            .replace(spaceBeforePunctRegex, "$1")
            .trim()
        if (cleaned.isBlank()) return ""
        return if (cleaned.length > 1100) {
            val cut = cleaned.lastIndexOf('.', 1100)
                .coerceAtLeast(cleaned.lastIndexOf('।', 1100))
                .coerceAtLeast(cleaned.lastIndexOf('?', 1100))
                .coerceAtLeast(cleaned.lastIndexOf(',', 1100))
            if (cut > 240) cleaned.substring(0, cut + 1).trim() else cleaned.take(1100).trim()
        } else {
            cleaned
        }
    }

    fun cleanControlInstruction(raw: String): String =
        raw.replace(parensRegex, "").replace(multiSpaceRegex, " ").trim()
}

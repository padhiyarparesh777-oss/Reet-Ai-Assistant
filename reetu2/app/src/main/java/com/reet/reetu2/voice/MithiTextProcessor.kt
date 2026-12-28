package com.reet.reetu2.voice

/**
 * Clean text preprocessing for spoken AI replies prior to Mithi v1 Edge G2P normalization.
 */
object MithiTextProcessor {

    private val phoneActionFooterRegex = Regex("""\n\n\*?\*?Phone Actions?\*?\*?[\s\S]*$""")
    private val memoryFooterRegex = Regex("""\n\n_Saved to memory:[\s\S]*$""")
    private val markdownLinkRegex = Regex("""\[([^\]]+)]\(([^)]+)\)""")
    private val urlRegex = Regex("""https?://\S+""")
    private val codeBlockRegex = Regex("""```[\s\S]*?```""")
    private val inlineCodeRegex = Regex("""`([^`]+)`""")
    private val markdownEmphasisRegex = Regex("""[*_~]+""")
    private val markdownHeaderOrRuleRegex = Regex("""[#>|]""")
    private val emojiAndSymbolsRegex = Regex("""[\p{So}\uFE0F\u200D✓✗•●▪]+""")
    private val multiSpaceRegex = Regex("""\s+""")

    /**
     * Strips Markdown formatting, tool audit footers, emojis, and code blocks while
     * keeping Hindi, Gujarati, all Indic scripts, English prose, and natural punctuation.
     */
    fun prepareSpeechText(raw: String): String {
        val noFooter = raw
            .replace(phoneActionFooterRegex, "")
            .replace(memoryFooterRegex, "")
            .replace(codeBlockRegex, " ")
            .replace(inlineCodeRegex, "$1")
            .replace(markdownLinkRegex, "$1")
            .replace(urlRegex, " link ")
            .replace(markdownEmphasisRegex, "")
            .replace(markdownHeaderOrRuleRegex, " ")
            .replace(emojiAndSymbolsRegex, " ")
            .replace("—", ", ")
            .replace("–", ", ")
            .replace(multiSpaceRegex, " ")
            .trim()
        if (noFooter.isBlank()) return ""
        val capped = if (noFooter.length > 1500) {
            val cut = noFooter.lastIndexOf('.', 1500)
                .coerceAtLeast(noFooter.lastIndexOf('।', 1500))
                .coerceAtLeast(noFooter.lastIndexOf(',', 1500))
            if (cut > 300) noFooter.substring(0, cut + 1) else noFooter.take(1500)
        } else {
            noFooter
        }
        return capped.trim()
    }
}

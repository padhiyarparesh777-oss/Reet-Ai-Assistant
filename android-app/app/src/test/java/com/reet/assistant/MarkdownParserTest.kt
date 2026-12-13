package com.reet.assistant

import com.reet.assistant.ui.MarkdownParser
import com.reet.assistant.ui.MarkdownSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun splitsTextAndFencedCodeBlocksCleanly() {
        val raw = """
            Here is Kotlin:
            ```kotlin
            println("Namaste Reet")
            ```
            Done!
        """.trimIndent()

        val segments = MarkdownParser.splitSegments(raw)
        assertEquals(3, segments.size)
        assertTrue(segments[0] is MarkdownSegment.TextBlock)
        val code = segments[1] as MarkdownSegment.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("""println("Namaste Reet")""", code.code)
        assertTrue(segments[2] is MarkdownSegment.TextBlock)
    }
}

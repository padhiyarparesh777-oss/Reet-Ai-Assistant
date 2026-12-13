package com.reet.assistant

import com.reet.assistant.data.DocumentChunker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentChunkerTest {
    @Test
    fun splitsLongTextAndRetrievesMatchingChunks() {
        val partA = "Alpha section about Python loops and dictionaries. " + "x ".repeat(350)
        val partB = "Beta section about Instagram captions and social media growth. " + "y ".repeat(350)
        val partC = "Gamma section about Android battery and storage optimization. " + "z ".repeat(350)
        val full = "$partA\n$partB\n$partC"

        val chunks = DocumentChunker.splitIntoChunks(full, chunkSize = 700, overlap = 100)
        assertTrue(chunks.size >= 3)

        val top = DocumentChunker.retrieveTopChunks("Instagram captions social media", chunks, limit = 1)
        assertEquals(1, top.size)
        assertTrue(top.first().contains("Instagram", ignoreCase = true))
    }
}

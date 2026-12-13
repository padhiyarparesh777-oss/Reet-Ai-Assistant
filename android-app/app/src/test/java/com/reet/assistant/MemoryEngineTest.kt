package com.reet.assistant

import com.reet.assistant.data.MemoryEngine
import com.reet.assistant.data.MemoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryEngineTest {
    @Test
    fun extractsExplicitAndNaturalHinglishMemories() {
        val explicit = MemoryEngine.extractMemories("Yaad rakhna mera exam 20 December ko hai")
        assertEquals(listOf("mera exam 20 December ko hai"), explicit)

        val natural = MemoryEngine.extractMemories("Mera naam Paresh hai. Mujhe black coffee pasand hai.")
        assertTrue(natural.any { it.contains("Paresh") })
        assertTrue(natural.any { it.contains("black coffee") })
    }

    @Test
    fun skipsQuestionsWhenExtractingMemories() {
        val q = MemoryEngine.extractMemories("Mera naam kya hai?")
        assertTrue(q.isEmpty())
    }

    @Test
    fun retrievesRelevantMemoriesByKeywords() {
        val memories = listOf(
            MemoryEntry(1L, "Mera naam Paresh hai", "naam paresh", 100L),
            MemoryEntry(2L, "Mujhe black coffee pasand hai", "black coffee", 200L),
            MemoryEntry(3L, "Main Kotlin Android app bana raha hoon", "kotlin android app", 300L),
        )
        val top = MemoryEngine.retrieveRelevant("Mujhe coffee peeni hai", memories, limit = 2)
        assertEquals("Mujhe black coffee pasand hai", top.first().fact)
        assertTrue(MemoryEngine.formatMemoryContext(top).startsWith("[Memory context:"))
    }
}

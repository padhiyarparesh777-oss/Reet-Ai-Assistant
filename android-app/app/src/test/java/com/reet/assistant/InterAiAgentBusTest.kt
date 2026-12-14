package com.reet.assistant

import com.reet.assistant.plugins.InterAiAgentBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterAiAgentBusTest {
    @Test
    fun normalizeTargetName_matchesExactOrTokenizedBuiltIns() {
        assertEquals("Reet", InterAiAgentBus.normalizeTargetName("reet"))
        assertEquals("Friday", InterAiAgentBus.normalizeTargetName("  FRIDAY "))
        assertEquals("Jarvis", InterAiAgentBus.normalizeTargetName("jarvis"))
        assertEquals("Reet", InterAiAgentBus.normalizeTargetName("Reet AI"))
        assertEquals("Friday", InterAiAgentBus.normalizeTargetName("ask friday now"))
    }

    @Test
    fun normalizeTargetName_doesNotSubstringMatchBuiltIns() {
        // "street" contains "reet" as substring but should NOT route to Reet.
        assertEquals("street", InterAiAgentBus.normalizeTargetName("street"))
        assertEquals("jarvison", InterAiAgentBus.normalizeTargetName("jarvison"))
    }

    @Test
    fun normalizeTargetName_handlesEmptyAndCustom() {
        assertNull(InterAiAgentBus.normalizeTargetName("   "))
        assertEquals("CustomAgent", InterAiAgentBus.normalizeTargetName("CustomAgent"))
    }

    @Test
    fun canDelegate_respectsDepthAndCycle() {
        assertTrue(InterAiAgentBus.canDelegate(listOf("Reet"), "Friday", 0))
        assertFalse(InterAiAgentBus.canDelegate(listOf("Reet", "Friday"), "Reet", 1))
        assertFalse(InterAiAgentBus.canDelegate(listOf("Reet"), "Friday", 2))
    }
}

package com.reet.assistant

import com.reet.assistant.data.AppPreferences
import com.reet.assistant.plugins.CheckInPeriod
import com.reet.assistant.plugins.CompanionMessageBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionMessageBankTest {
    @Test
    fun parsesAndFormatsTimeSlotsCleanly() {
        assertEquals(9 to 30, CompanionMessageBank.parseTimeSlot("09:30"))
        assertEquals(21 to 30, CompanionMessageBank.parseTimeSlot("21:30"))
        assertNull(CompanionMessageBank.parseTimeSlot(""))
        assertNull(CompanionMessageBank.parseTimeSlot("25:99"))
        assertEquals("9:30 AM", CompanionMessageBank.formatTimeDisplay("09:30"))
        assertEquals("3:00 PM", CompanionMessageBank.formatTimeDisplay("15:00"))
    }

    @Test
    fun rotatesVarietyWithoutRepeatingAndIncludesNicknameAndEndearments() {
        assertEquals(CheckInPeriod.MORNING, CompanionMessageBank.periodForHour(9))
        assertEquals(CheckInPeriod.AFTERNOON, CompanionMessageBank.periodForHour(15))
        assertEquals(CheckInPeriod.NIGHT, CompanionMessageBank.periodForHour(22))

        val seen = mutableListOf<String>()
        var lastIdx = -1
        repeat(4) {
            val (nextIdx, text) = CompanionMessageBank.pickMessage("Tittu", 15, lastIdx)
            assertNotEquals(lastIdx, nextIdx)
            assertTrue(text.contains("Tittu"))
            assertTrue(
                listOf("baby", "baabu", "shona", "jaana").any { word ->
                    text.contains(word, ignoreCase = true)
                }
            )
            seen.add(text)
            lastIdx = nextIdx
        }
        assertTrue(seen.distinct().size >= 3)
    }

    @Test
    fun resolvesGirlfriendPersonaNicknamePlaceholder() {
        val gfPreset = AppPreferences.PERSONA_PRESETS.first { it.id == "girlfriend" }
        val resolved = AppPreferences.resolvePersonaPrompt(gfPreset.prompt, "Tittu")
        assertTrue(resolved.contains("Tittu"))
        assertTrue(resolved.contains("baby"))
        assertTrue(resolved.contains("shona"))
        assertTrue(!resolved.contains("{NICKNAME}"))
    }
}

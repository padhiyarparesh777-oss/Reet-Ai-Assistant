package com.reet.reetu2

import com.reet.reetu2.ai.JarvisModePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JarvisModePolicyTests {
    @Test
    fun detectsJarvisModeOnAcrossLanguagesAndFillers() {
        val positives = listOf(
            "Jarvis mode on",
            "jarvis mode on karo",
            "Reetu, Jarvis mode on",
            "Hey Jarvis, Jarvis mode on",
            "turn on jarvis mode",
            "enable Jarvis Mode please",
            "jarvis ko chalu karo",
            "जार्विस मोड ऑन करो",
            "જાર્વિસ મોડ ઓન કરો",
            "jarvis on",
        )
        positives.forEach { phrase ->
            assertEquals("Should enable for '$phrase'", JarvisModePolicy.Action.ENABLE, JarvisModePolicy.parseCommand(phrase))
        }
    }

    @Test
    fun detectsJarvisModeOffAcrossLanguages() {
        val negatives = listOf(
            "Jarvis mode off",
            "jarvis mode off karo",
            "turn off jarvis mode",
            "exit jarvis mode",
            "jarvis band karo",
            "जार्विस मोड ऑफ करो",
            "જાર્વિસ મોડ ઓફ કરો",
        )
        negatives.forEach { phrase ->
            assertEquals("Should disable for '$phrase'", JarvisModePolicy.Action.DISABLE, JarvisModePolicy.parseCommand(phrase))
        }
    }

    @Test
    fun ignoresQuestionsNegationsAndUnrelatedChat() {
        val ignored = listOf(
            "jarvis mode kya hai?",
            "jarvis mode on nahi karo",
            "jarvis mode on mat karo",
            "jarvis kaun hai",
            "mujhe jarvis mode ke bare me batao",
            "jarvis mode off na karo",
            "",
        )
        ignored.forEach { phrase ->
            assertNull("Should ignore '$phrase'", JarvisModePolicy.parseCommand(phrase))
        }
    }

    @Test
    fun confirmationMessagesAreHonestAndNamedJarvis() {
        val on = JarvisModePolicy.confirmationFor(JarvisModePolicy.Action.ENABLE)
        val off = JarvisModePolicy.confirmationFor(JarvisModePolicy.Action.DISABLE)
        assertEquals(true, on.contains("Jarvis Mode on", ignoreCase = true))
        assertEquals(true, on.contains("Jarvis"))
        assertEquals(true, off.contains("Jarvis Mode off", ignoreCase = true))
        assertEquals(true, off.contains("Reetu"))
    }
}

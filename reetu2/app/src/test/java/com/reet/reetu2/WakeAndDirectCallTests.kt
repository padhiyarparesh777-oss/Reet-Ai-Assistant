package com.reet.reetu2

import com.reet.reetu2.ai.AgentLoopRunner
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.phone.PhoneExecutionResult
import com.reet.reetu2.voice.WakeWordMatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeAndDirectCallTests {

    @Test
    fun heyReetAndHeyJarvisIdentifyTargetAgentAndHandleCompoundSttErrorsSafely() {
        val reetWake = WakeWordMatcher.extractCommandAfterWakeWord("Hey Reet, Mummy ko call kar do", "Reet")
        assertTrue(reetWake.matched)
        assertEquals(AgentId.REET, reetWake.detectedAgent)
        assertEquals("Mummy ko call kar do", reetWake.strippedCommand)

        val jarvisWake = WakeWordMatcher.extractCommandAfterWakeWord("Hey Jarvis AI, WhatsApp kholo", "Reet")
        assertTrue(jarvisWake.matched)
        assertEquals(AgentId.JARVIS, jarvisWake.detectedAgent)
        assertEquals("WhatsApp kholo", jarvisWake.strippedCommand)

        val bareJarvisAi = WakeWordMatcher.extractCommandAfterWakeWord("Hey Jarvis AI", "Reet")
        assertTrue(bareJarvisAi.matched)
        assertEquals(AgentId.JARVIS, bareJarvisAi.detectedAgent)
        assertEquals("", bareJarvisAi.strippedCommand)

        val phoneticHeyRead = WakeWordMatcher.extractCommandAfterWakeWord("Hey read, screen padho", "Reet")
        assertTrue(phoneticHeyRead.matched)
        assertEquals(AgentId.REET, phoneticHeyRead.detectedAgent)
        assertEquals("screen padho", phoneticHeyRead.strippedCommand)

        // Ambiguous phonetic stems must NEVER fire without a greeting prefix
        assertFalse(WakeWordMatcher.extractCommandAfterWakeWord("read screen", "Reet").matched)
        assertFalse(WakeWordMatcher.extractCommandAfterWakeWord("rate this app", "Reet").matched)
        assertFalse(WakeWordMatcher.extractCommandAfterWakeWord("call history dikhao", "Reet").matched)
        assertNull(PhoneActionProtocol.matchDirectCommand("call history dikhao"))
    }

    @Test
    fun directVoiceCallPlacesUnambiguousCallsImmediatelyWhenEnabledAndAsksWhenDisabled() = runBlocking {
        assertTrue(AppSettings().directVoiceCallEnabled)

        var executedCount = 0
        val directOutcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "Mummy ko call kar do")),
            settings = AppSettings(
                phoneControlEnabled = true,
                allowAiPhoneActions = true,
                autoExecuteActions = true,
                directVoiceCallEnabled = true,
            ),
            conversationId = 1L,
            lastUserPrompt = "Mummy ko call kar do",
            speakOverride = true,
            voiceMuted = false,
            streamRound = { _, _, _ ->
                if (executedCount == 0) {
                    AgentLoopRunner.StreamRoundResult(
                        ok = true,
                        text = "[[REET_ACTION: {\"tool\":\"call_number\",\"args\":{\"name\":\"Mummy\"}}]]",
                    )
                } else {
                    AgentLoopRunner.StreamRoundResult(ok = true, text = "Mummy ko call laga diya.")
                }
            },
            preflightTool = { call -> PhoneControlManager.PreflightResult(call = call, error = null) },
            executeTool = { call, _ ->
                executedCount++
                PhoneExecutionResult(tool = call.tool, ok = true, message = "Mummy ko call laga diya.")
            },
            delayFn = {},
        )
        assertNull(directOutcome.pendingConfirmation)
        assertEquals(1, executedCount)
        assertTrue(directOutcome.ok)

        var gatedExecuted = 0
        val gatedOutcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "Mummy ko call kar do")),
            settings = AppSettings(
                phoneControlEnabled = true,
                allowAiPhoneActions = true,
                autoExecuteActions = true,
                directVoiceCallEnabled = false,
            ),
            conversationId = 1L,
            lastUserPrompt = "Mummy ko call kar do",
            speakOverride = true,
            voiceMuted = false,
            streamRound = { _, _, _ ->
                AgentLoopRunner.StreamRoundResult(
                    ok = true,
                    text = "[[REET_ACTION: {\"tool\":\"call_number\",\"args\":{\"name\":\"Mummy\"}}]]",
                )
            },
            preflightTool = { call -> PhoneControlManager.PreflightResult(call = call, error = null) },
            executeTool = { _, _ ->
                gatedExecuted++
                error("Should wait for confirmation when directVoiceCallEnabled=false")
            },
            delayFn = {},
        )
        assertEquals(0, gatedExecuted)
        assertNotNull(gatedOutcome.pendingConfirmation)
        assertTrue(gatedOutcome.pendingConfirmation!!.promptHinglish.contains("Mummy"))
    }
}

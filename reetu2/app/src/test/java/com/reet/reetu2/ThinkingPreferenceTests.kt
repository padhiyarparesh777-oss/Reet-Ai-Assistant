package com.reet.reetu2

import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.ai.ChatEngine
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ThinkingLevel
import com.reet.reetu2.core.ThinkingPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinkingPreferenceTests {

    @Test
    fun thinkingLevelsMapToBudgetsAndReasoningEffort() {
        assertEquals(0, ThinkingPreference(ThinkingLevel.OFF).activeTokens)
        assertFalse(ThinkingPreference(ThinkingLevel.OFF).isEnabled)
        assertNull(ThinkingPreference(ThinkingLevel.OFF).reasoningEffort)

        val low = ThinkingPreference(ThinkingLevel.LOW)
        assertEquals(1024, low.activeTokens)
        assertTrue(low.isEnabled)
        assertEquals("low", low.reasoningEffort)
        assertEquals("Low · 1K", low.displaySummary)

        val medium = ThinkingPreference(ThinkingLevel.MEDIUM)
        assertEquals(4096, medium.activeTokens)
        assertEquals("medium", medium.reasoningEffort)

        val high = ThinkingPreference(ThinkingLevel.HIGH)
        assertEquals(8192, high.activeTokens)
        assertEquals("high", high.reasoningEffort)

        // Custom budgets are clamped to 1..32768 and bucketed into provider efforts.
        assertEquals(1, ThinkingPreference(ThinkingLevel.CUSTOM, customTokens = 0).activeTokens)
        assertEquals(32768, ThinkingPreference(ThinkingLevel.CUSTOM, customTokens = 999999).activeTokens)
        assertEquals(32768, ThinkingPreference(ThinkingLevel.CUSTOM, customTokens = -5).activeTokens)
        assertEquals("low", ThinkingPreference(ThinkingLevel.CUSTOM, customTokens = 1500).reasoningEffort)
        assertEquals("medium", ThinkingPreference(ThinkingLevel.CUSTOM, customTokens = 5000).reasoningEffort)
        assertEquals("high", ThinkingPreference(ThinkingLevel.CUSTOM, customTokens = 12000).reasoningEffort)
        assertEquals("Custom · 5000 tokens", ThinkingPreference(ThinkingLevel.CUSTOM, 5000).displaySummary)
    }

    @Test
    fun reasoningEffortIsOnlySentToModelsThatSupportThinking() {
        val high = AppSettings(thinkingLevel = ThinkingLevel.HIGH, thinkingBudget = 12000)
        assertEquals("high", ChatEngine.reasoningEffortFor(high, supportsThinking = true))
        assertNull(ChatEngine.reasoningEffortFor(high, supportsThinking = false))
        assertNull(
            ChatEngine.reasoningEffortFor(
                high.copy(thinkingLevel = ThinkingLevel.OFF),
                supportsThinking = true,
            ),
        )

        val custom = high.copy(thinkingLevel = ThinkingLevel.CUSTOM)
        assertEquals("low", ChatEngine.reasoningEffortFor(custom.copy(thinkingBudget = 1024), true))
        assertEquals("medium", ChatEngine.reasoningEffortFor(custom.copy(thinkingBudget = 4096), true))
        assertEquals("high", ChatEngine.reasoningEffortFor(custom.copy(thinkingBudget = 16384), true))
    }

    @Test
    fun agentProfilesPersistIndependentThinkingPreferences() {
        val base = AgentConfigPolicy.defaultReetProfile()
            .copy(thinkingLevel = ThinkingLevel.HIGH, thinkingBudget = 9000)
        val decoded = AgentConfigPolicy.decodeProfileJson(
            raw = AgentConfigPolicy.encodeProfileJson(base),
            fallback = AgentConfigPolicy.defaultReetProfile(),
        )
        assertEquals(ThinkingLevel.HIGH, decoded.thinkingLevel)
        assertEquals(9000, decoded.thinkingBudget)

        val jarvis = AgentConfigPolicy.defaultJarvisProfile()
            .copy(thinkingLevel = ThinkingLevel.LOW, thinkingBudget = 2048)
        var settings = AppSettings(
            activeAgent = AgentId.REET,
            agentProfilesConfigured = true,
            reetProfile = base,
            jarvisProfile = jarvis,
        )
        val reetEffective = AgentConfigPolicy.effectiveSettings(settings)
        assertEquals(ThinkingLevel.HIGH, reetEffective.thinkingLevel)
        assertEquals(9000, reetEffective.thinkingBudget)

        settings = AgentConfigPolicy.switchAgent(settings, AgentId.JARVIS)
        assertEquals(AgentId.JARVIS, settings.activeAgent)
        assertEquals(ThinkingLevel.LOW, settings.thinkingLevel)
        assertEquals(2048, settings.thinkingBudget)
        assertEquals(
            ThinkingLevel.LOW,
            AgentConfigPolicy.decodeProfileJson(
                AgentConfigPolicy.encodeProfileJson(jarvis),
                AgentConfigPolicy.defaultJarvisProfile(),
            ).thinkingLevel,
        )
    }
}

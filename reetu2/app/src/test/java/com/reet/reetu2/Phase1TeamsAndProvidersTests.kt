package com.reet.reetu2

import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AiTeam
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.TeamChatPolicy
import com.reet.reetu2.core.TeamMember
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.data.TeamRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1TeamsAndProvidersTests {

    @Test
    fun teamMentionRoutingTargetsMentionedOrDefaultMembers() {
        val team = AiTeam(
            id = "t1",
            name = "Squad",
            description = "Test team",
            members = listOf(
                TeamMember("1", "Reet", "reet", "Planner"),
                TeamMember("2", "Coder", "coder", "Engineer"),
                TeamMember("3", "Jarvis", "jarvis", "System"),
            ),
        )

        val singleMention = TeamChatPolicy.targetMembersForPrompt(team, "@jarvis check battery")
        assertEquals(listOf("jarvis"), singleMention.map { it.handle })

        val multiMention = TeamChatPolicy.targetMembersForPrompt(team, "Ask @coder and @reet about this")
        assertEquals(listOf("reet", "coder"), multiMention.map { it.handle })

        val groupDefault = TeamChatPolicy.targetMembersForPrompt(team, "How should we organize the project?")
        assertEquals(2, groupDefault.size)
        assertEquals(listOf("reet", "coder"), groupDefault.map { it.handle })

        val dmTarget = TeamChatPolicy.targetMembersForPrompt(team, "Hello", dmMemberId = "3")
        assertEquals(listOf("jarvis"), dmTarget.map { it.handle })

        val dmPrompt = TeamChatPolicy.buildMemberSystemPrompt(team, team.members[1], isDm = true)
        assertTrue(dmPrompt.contains("@coder"))
        assertTrue(dmPrompt.contains("1-on-1"))

        val groupPrompt = TeamChatPolicy.buildMemberSystemPrompt(team, team.members[1], isDm = false)
        assertTrue(groupPrompt.contains("@reet"))
        assertTrue(groupPrompt.contains("@jarvis"))
    }

    @Test
    fun defaultTeamsAndExpandedProviderPresetsArePresent() {
        val teams = TeamRepository.defaultTeams()
        assertEquals(1, teams.size)
        assertTrue(teams.first().members.any { it.handle == "coder" && it.modelKey == ModelCatalog.DEFAULT_OPENROUTER_MODEL_KEY })

        val providers = ProviderRepository.defaults()
        assertTrue(providers.any { it.id == "deepseek" && it.type == ProviderType.OPENAI_COMPATIBLE })
        assertTrue(providers.any { it.id == "kimi" && it.type == ProviderType.OPENAI_COMPATIBLE })
        val ollama = providers.firstOrNull { it.id == "ollama" }
        assertTrue(ollama != null && ollama.type == ProviderType.CUSTOM && !ollama.enabled)
        assertFalse(ollama!!.type.requiresKey)
        val lmstudio = providers.firstOrNull { it.id == "lmstudio" }
        assertTrue(lmstudio != null && lmstudio.type == ProviderType.CUSTOM && !lmstudio.enabled)
    }
}

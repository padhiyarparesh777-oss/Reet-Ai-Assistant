package com.reet.reetu2.core

/**
 * Models for AntiGem-style multi-agent AI Teams and 1-to-1 member DMs.
 * Runs cleanly on-device over Reetu2.0's configured providers (`ProviderChain`).
 */
data class TeamMember(
    val id: String,
    val name: String,
    val handle: String,
    val role: String,
    val emoji: String = "🤖",
    val modelKey: String = "",
    val systemPrompt: String = "",
)

data class AiTeam(
    val id: String,
    val name: String,
    val description: String,
    val members: List<TeamMember>,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class TeamMessage(
    val id: String,
    val teamId: String,
    /** Empty string for Team group chat; set to [TeamMember.id] for 1-to-1 member DM. */
    val dmMemberId: String = "",
    val senderId: String,
    val senderName: String,
    val senderEmoji: String = "🤖",
    val isUser: Boolean,
    val text: String,
    val modelLabel: String = "",
    val isError: Boolean = false,
    val tokensIn: Long = 0L,
    val tokensOut: Long = 0L,
    val tokensReasoning: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
)

object TeamChatPolicy {

    /**
     * Resolves which team members should answer a group chat prompt:
     * 1) If user `@mentions` specific member handles (e.g. `@jarvis`, `@coder`), only those reply.
     * 2) Otherwise up to [maxDefaultResponders] members answer cleanly in turn order.
     */
    fun targetMembersForPrompt(
        team: AiTeam,
        prompt: String,
        dmMemberId: String = "",
        maxDefaultResponders: Int = 2,
    ): List<TeamMember> {
        if (team.members.isEmpty()) return emptyList()
        if (dmMemberId.isNotBlank()) {
            return team.members.filter { it.id == dmMemberId }.ifEmpty { listOf(team.members.first()) }
        }
        val clean = prompt.trim()
        val mentioned = team.members.filter { member ->
            val handlePattern = Regex("""(?<!\w)@${Regex.escape(member.handle)}(?!\w)""", RegexOption.IGNORE_CASE)
            handlePattern.containsMatchIn(clean)
        }
        if (mentioned.isNotEmpty()) return mentioned
        return team.members.take(maxDefaultResponders.coerceAtLeast(1))
    }

    fun buildMemberSystemPrompt(
        team: AiTeam,
        member: TeamMember,
        isDm: Boolean,
    ): String = buildString {
        append("You are ${member.name} (@${member.handle}), the ${member.role} on the '${team.name}' AI team. ")
        if (member.systemPrompt.isNotBlank()) {
            append(member.systemPrompt.trim())
            append(' ')
        }
        if (isDm) {
            append("You are in a 1-on-1 direct message with the user. Stay focused on your specialty and reply concisely.")
        } else {
            val teammates = team.members.filter { it.id != member.id }.joinToString { "${it.name} (@${it.handle}: ${it.role})" }
            if (teammates.isNotBlank()) {
                append("Teammates in this group chat: $teammates. ")
            }
            append("Reply directly from your ${member.role} perspective without repeating what another teammate already answered.")
        }
    }
}

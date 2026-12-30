package com.reet.reetu2.data

import android.content.Context
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AiTeam
import com.reet.reetu2.core.TeamMember
import com.reet.reetu2.core.TeamMessage
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local JSON-backed persistence for multi-agent AI Teams and 1-on-1 / group messages.
 */
class TeamRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun listTeams(): List<AiTeam> {
        val raw = prefs.getString(KEY_TEAMS, null)
        val parsed = if (raw.isNullOrBlank()) emptyList() else runCatching { decodeTeams(raw) }.getOrDefault(emptyList())
        if (parsed.isNotEmpty()) return parsed
        val defaults = defaultTeams()
        saveTeams(defaults)
        return defaults
    }

    fun saveTeams(teams: List<AiTeam>) {
        prefs.edit().putString(KEY_TEAMS, encodeTeams(teams)).apply()
    }

    fun upsertTeam(team: AiTeam): List<AiTeam> {
        val current = listTeams().toMutableList()
        val idx = current.indexOfFirst { it.id == team.id }
        if (idx >= 0) current[idx] = team else current.add(0, team)
        saveTeams(current)
        return current
    }

    fun deleteTeam(teamId: String): List<AiTeam> {
        val remaining = listTeams().filterNot { it.id == teamId }
        saveTeams(remaining)
        clearMessages(teamId, "")
        return remaining.ifEmpty {
            val defaults = defaultTeams()
            saveTeams(defaults)
            defaults
        }
    }

    fun listMessages(teamId: String, dmMemberId: String = ""): List<TeamMessage> {
        val raw = prefs.getString(messagesKey(teamId, dmMemberId), null) ?: return emptyList()
        return runCatching { decodeMessages(raw) }.getOrDefault(emptyList())
    }

    fun appendMessage(message: TeamMessage): List<TeamMessage> {
        val updated = (listMessages(message.teamId, message.dmMemberId) + message).takeLast(120)
        prefs.edit().putString(messagesKey(message.teamId, message.dmMemberId), encodeMessages(updated)).apply()
        return updated
    }

    fun clearMessages(teamId: String, dmMemberId: String = "") {
        prefs.edit().remove(messagesKey(teamId, dmMemberId)).apply()
    }

    private fun messagesKey(teamId: String, dmMemberId: String): String =
        if (dmMemberId.isBlank()) "msgs_${teamId}_group" else "msgs_${teamId}_dm_$dmMemberId"

    companion object {
        private const val PREFS_NAME = "reet_ai_teams"
        private const val KEY_TEAMS = "teams_json"

        fun newId(prefix: String = "t"): String = "${prefix}_${UUID.randomUUID().toString().take(8)}"

        fun defaultTeams(): List<AiTeam> = listOf(
            AiTeam(
                id = "squad_default",
                name = "Reetu AI Squad",
                description = "Companion, System Automation, Coder & Reviewer collaborating together.",
                members = listOf(
                    TeamMember(
                        id = "m_reet",
                        name = "Reet",
                        handle = "reet",
                        role = "Hinglish Lead & Planner",
                        emoji = "✨",
                        modelKey = ModelCatalog.DEFAULT_GROQ_MODEL_KEY,
                        systemPrompt = "Speak natural Hinglish/English, summarize clearly, and coordinate practical next steps.",
                    ),
                    TeamMember(
                        id = "m_coder",
                        name = "Coder",
                        handle = "coder",
                        role = "Software Engineer",
                        emoji = "💻",
                        modelKey = ModelCatalog.DEFAULT_OPENROUTER_MODEL_KEY,
                        systemPrompt = "Provide accurate, idiomatic code solutions, architecture notes, and concise debugging steps.",
                    ),
                    TeamMember(
                        id = "m_jarvis",
                        name = "Jarvis",
                        handle = "jarvis",
                        role = "System & Automation Specialist",
                        emoji = "⚡",
                        modelKey = ModelCatalog.DEFAULT_GEMINI_MODEL_KEY,
                        systemPrompt = "Focus on Android automation, Termux commands, diagnostics, and execution safety.",
                    ),
                ),
            ),
        )

        private fun encodeTeams(teams: List<AiTeam>): String = JSONArray().apply {
            teams.forEach { t ->
                put(
                    JSONObject()
                        .put("id", t.id)
                        .put("name", t.name)
                        .put("description", t.description)
                        .put("createdAtMs", t.createdAtMs)
                        .put(
                            "members",
                            JSONArray().apply {
                                t.members.forEach { m ->
                                    put(
                                        JSONObject()
                                            .put("id", m.id)
                                            .put("name", m.name)
                                            .put("handle", m.handle)
                                            .put("role", m.role)
                                            .put("emoji", m.emoji)
                                            .put("modelKey", m.modelKey)
                                            .put("systemPrompt", m.systemPrompt),
                                    )
                                }
                            },
                        ),
                )
            }
        }.toString()

        private fun decodeTeams(raw: String): List<AiTeam> {
            val arr = JSONArray(raw)
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val membersArr = o.optJSONArray("members") ?: JSONArray()
                    val members = buildList {
                        for (j in 0 until membersArr.length()) {
                            val mo = membersArr.optJSONObject(j) ?: continue
                            add(
                                TeamMember(
                                    id = mo.optString("id"),
                                    name = mo.optString("name"),
                                    handle = mo.optString("handle"),
                                    role = mo.optString("role"),
                                    emoji = mo.optString("emoji").ifBlank { "🤖" },
                                    modelKey = mo.optString("modelKey"),
                                    systemPrompt = mo.optString("systemPrompt"),
                                ),
                            )
                        }
                    }
                    if (o.optString("id").isNotBlank()) {
                        add(
                            AiTeam(
                                id = o.optString("id"),
                                name = o.optString("name").ifBlank { "AI Team" },
                                description = o.optString("description"),
                                members = members,
                                createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                            ),
                        )
                    }
                }
            }
        }

        private fun encodeMessages(list: List<TeamMessage>): String = JSONArray().apply {
            list.forEach { m ->
                put(
                    JSONObject()
                        .put("id", m.id)
                        .put("teamId", m.teamId)
                        .put("dmMemberId", m.dmMemberId)
                        .put("senderId", m.senderId)
                        .put("senderName", m.senderName)
                        .put("senderEmoji", m.senderEmoji)
                        .put("isUser", m.isUser)
                        .put("text", m.text)
                        .put("modelLabel", m.modelLabel)
                        .put("isError", m.isError)
                        .put("tokensIn", m.tokensIn)
                        .put("tokensOut", m.tokensOut)
                        .put("tokensReasoning", m.tokensReasoning)
                        .put("createdAtMs", m.createdAtMs),
                )
            }
        }.toString()

        private fun decodeMessages(raw: String): List<TeamMessage> {
            val arr = JSONArray(raw)
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        TeamMessage(
                            id = o.optString("id"),
                            teamId = o.optString("teamId"),
                            dmMemberId = o.optString("dmMemberId"),
                            senderId = o.optString("senderId"),
                            senderName = o.optString("senderName"),
                            senderEmoji = o.optString("senderEmoji").ifBlank { "🤖" },
                            isUser = o.optBoolean("isUser", false),
                            text = o.optString("text"),
                            modelLabel = o.optString("modelLabel"),
                            isError = o.optBoolean("isError", false),
                            tokensIn = o.optLong("tokensIn", 0L),
                            tokensOut = o.optLong("tokensOut", 0L),
                            tokensReasoning = o.optLong("tokensReasoning", 0L),
                            createdAtMs = o.optLong("createdAtMs", 0L),
                        ),
                    )
                }
            }
        }
    }
}

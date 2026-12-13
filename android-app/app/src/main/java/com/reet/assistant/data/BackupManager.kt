package com.reet.assistant.data

import org.json.JSONArray
import org.json.JSONObject

data class BackupSessionRecord(
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isPinned: Boolean,
    val messages: List<BackupMessageRecord>,
)

data class BackupMessageRecord(
    val role: String,
    val content: String,
    val feedback: Int,
    val correctedReply: String?,
    val responseMeta: String?,
    val createdAt: Long,
)

data class BackupMemoryRecord(
    val fact: String,
    val keywords: String,
    val source: String,
)

data class BackupPayload(
    val version: Int,
    val systemPrompt: String?,
    val memories: List<BackupMemoryRecord>,
    val sessions: List<BackupSessionRecord>,
)

object BackupManager {
    fun buildBackupJson(
        systemPrompt: String,
        memories: List<MemoryItem>,
        sessionsWithMessages: List<Pair<ChatSession, List<ChatMessage>>>,
    ): String {
        val memArray = JSONArray()
        for (mem in memories) {
            memArray.put(
                JSONObject().apply {
                    put("fact", mem.fact)
                    put("keywords", mem.keywords)
                    put("source", mem.source)
                }
            )
        }

        val sessionArray = JSONArray()
        for ((session, msgs) in sessionsWithMessages) {
            val msgArray = JSONArray()
            for (m in msgs) {
                msgArray.put(
                    JSONObject().apply {
                        put("role", m.role)
                        put("content", m.content)
                        put("feedback", m.feedback)
                        if (m.correctedReply != null) put("correctedReply", m.correctedReply)
                        if (m.responseMeta != null) put("responseMeta", m.responseMeta)
                        put("createdAt", m.createdAt)
                    }
                )
            }
            sessionArray.put(
                JSONObject().apply {
                    put("title", session.title)
                    put("createdAt", session.createdAt)
                    put("updatedAt", session.updatedAt)
                    put("isPinned", session.isPinned)
                    put("messages", msgArray)
                }
            )
        }

        return JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("systemPrompt", systemPrompt)
            put("memories", memArray)
            put("sessions", sessionArray)
        }.toString(2)
    }

    fun parseBackupJson(rawJson: String): BackupPayload {
        val root = JSONObject(rawJson)
        val version = root.optInt("version", 1)
        val sysPrompt = root.optString("systemPrompt", "").takeIf { it.isNotBlank() }

        val memList = mutableListOf<BackupMemoryRecord>()
        val memArr = root.optJSONArray("memories") ?: JSONArray()
        for (i in 0 until memArr.length()) {
            val obj = memArr.getJSONObject(i)
            val fact = obj.optString("fact", "").trim()
            if (fact.isNotEmpty()) {
                memList.add(
                    BackupMemoryRecord(
                        fact = fact,
                        keywords = obj.optString("keywords", MemoryEngine.extractKeywords(fact)),
                        source = obj.optString("source", "backup"),
                    )
                )
            }
        }

        val sessionList = mutableListOf<BackupSessionRecord>()
        val sesArr = root.optJSONArray("sessions") ?: JSONArray()
        for (i in 0 until sesArr.length()) {
            val obj = sesArr.getJSONObject(i)
            val msgList = mutableListOf<BackupMessageRecord>()
            val msgArr = obj.optJSONArray("messages") ?: JSONArray()
            for (j in 0 until msgArr.length()) {
                val m = msgArr.getJSONObject(j)
                msgList.add(
                    BackupMessageRecord(
                        role = m.optString("role", "user"),
                        content = m.optString("content", ""),
                        feedback = m.optInt("feedback", 0),
                        correctedReply = m.optString("correctedReply", "").takeIf { it.isNotBlank() },
                        responseMeta = m.optString("responseMeta", "").takeIf { it.isNotBlank() },
                        createdAt = m.optLong("createdAt", System.currentTimeMillis()),
                    )
                )
            }
            sessionList.add(
                BackupSessionRecord(
                    title = obj.optString("title", "Restored Chat"),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                    isPinned = obj.optBoolean("isPinned", false),
                    messages = msgList,
                )
            )
        }

        return BackupPayload(
            version = version,
            systemPrompt = sysPrompt,
            memories = memList,
            sessions = sessionList,
        )
    }
}

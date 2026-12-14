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

data class BackupTaskRecord(
    val title: String,
    val notes: String,
    val dueAt: Long?,
    val isDone: Boolean,
    val createdAt: Long,
)

data class BackupExpenseRecord(
    val amount: Double,
    val category: String,
    val note: String,
    val createdAt: Long,
)

data class BackupPayload(
    val version: Int,
    val systemPrompt: String?,
    val memories: List<BackupMemoryRecord>,
    val sessions: List<BackupSessionRecord>,
    val tasks: List<BackupTaskRecord> = emptyList(),
    val expenses: List<BackupExpenseRecord> = emptyList(),
)

object BackupManager {
    fun buildBackupJson(
        systemPrompt: String,
        memories: List<MemoryItem>,
        sessionsWithMessages: List<Pair<ChatSession, List<ChatMessage>>>,
        tasks: List<TaskItem> = emptyList(),
        expenses: List<ExpenseItem> = emptyList(),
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

        val taskArray = JSONArray()
        for (task in tasks) {
            taskArray.put(
                JSONObject().apply {
                    put("title", task.title)
                    put("notes", task.notes)
                    if (task.dueAt != null) put("dueAt", task.dueAt)
                    put("isDone", task.isDone)
                    put("createdAt", task.createdAt)
                }
            )
        }

        val expenseArray = JSONArray()
        for (exp in expenses) {
            expenseArray.put(
                JSONObject().apply {
                    put("amount", exp.amount)
                    put("category", exp.category)
                    put("note", exp.note)
                    put("createdAt", exp.createdAt)
                }
            )
        }

        return JSONObject().apply {
            put("version", 2)
            put("exportedAt", System.currentTimeMillis())
            put("systemPrompt", systemPrompt)
            put("memories", memArray)
            put("sessions", sessionArray)
            put("tasks", taskArray)
            put("expenses", expenseArray)
        }.toString(2)
    }

    fun parseBackupJson(rawJson: String): BackupPayload {
        val root = JSONObject(rawJson)
        val version = root.optInt("version", 1)
        // Reject clearly unsupported versions instead of silently misreading.
        // v1-v2 are supported (v1 lacks tasks/expenses; v2 adds them).
        if (version !in SUPPORTED_VERSIONS) {
            throw IllegalArgumentException(
                "Unsupported backup version: $version (supported: ${SUPPORTED_VERSIONS.joinToString()}). " +
                    "Please export a new backup from this app version."
            )
        }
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

        val taskList = mutableListOf<BackupTaskRecord>()
        val taskArr = root.optJSONArray("tasks") ?: JSONArray()
        for (i in 0 until taskArr.length()) {
            val t = taskArr.getJSONObject(i)
            val title = t.optString("title", "").trim()
            if (title.isNotEmpty()) {
                taskList.add(
                    BackupTaskRecord(
                        title = title,
                        notes = t.optString("notes", ""),
                        dueAt = if (t.has("dueAt") && !t.isNull("dueAt")) t.optLong("dueAt") else null,
                        isDone = t.optBoolean("isDone", false),
                        createdAt = t.optLong("createdAt", System.currentTimeMillis()),
                    )
                )
            }
        }

        val expenseList = mutableListOf<BackupExpenseRecord>()
        val expArr = root.optJSONArray("expenses") ?: JSONArray()
        for (i in 0 until expArr.length()) {
            val e = expArr.getJSONObject(i)
            val amt = e.optDouble("amount", 0.0)
            if (amt > 0.0) {
                expenseList.add(
                    BackupExpenseRecord(
                        amount = amt,
                        category = e.optString("category", "General"),
                        note = e.optString("note", ""),
                        createdAt = e.optLong("createdAt", System.currentTimeMillis()),
                    )
                )
            }
        }

        return BackupPayload(
            version = version,
            systemPrompt = sysPrompt,
            memories = memList,
            sessions = sessionList,
            tasks = taskList,
            expenses = expenseList,
        )
    }

    private val SUPPORTED_VERSIONS = setOf(1, 2)
}

package com.reet.assistant.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatSession(
    val id: Long,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isPinned: Boolean = false,
)

data class ChatMessage(
    val id: Long,
    val sessionId: Long,
    val role: String,
    val content: String,
    val feedback: Int = 0,
    val correctedReply: String? = null,
    val responseMeta: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

data class MemoryItem(
    val id: Long,
    val fact: String,
    val keywords: String,
    val source: String,
    val createdAt: Long,
)

class ReetDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sessions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                is_pinned INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id INTEGER NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                feedback INTEGER NOT NULL DEFAULT 0,
                corrected_reply TEXT,
                response_meta TEXT,
                created_at INTEGER NOT NULL,
                FOREIGN KEY(session_id) REFERENCES sessions(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fact TEXT NOT NULL,
                keywords TEXT NOT NULL,
                source TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE sessions ADD COLUMN is_pinned INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE messages ADD COLUMN response_meta TEXT")
        }
    }

    fun createSession(title: String = "New Chat"): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("title", title)
            put("created_at", now)
            put("updated_at", now)
            put("is_pinned", 0)
        }
        return writableDatabase.insert("sessions", null, values)
    }

    fun listSessions(): List<ChatSession> {
        val result = mutableListOf<ChatSession>()
        readableDatabase.rawQuery(
            "SELECT id, title, created_at, updated_at, is_pinned FROM sessions ORDER BY is_pinned DESC, updated_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ChatSession(
                        id = cursor.getLong(0),
                        title = cursor.getString(1),
                        createdAt = cursor.getLong(2),
                        updatedAt = cursor.getLong(3),
                        isPinned = cursor.getInt(4) == 1,
                    )
                )
            }
        }
        return result
    }

    fun updateSessionTitle(sessionId: Long, title: String) {
        val values = ContentValues().apply {
            put("title", title.take(48))
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("sessions", values, "id = ?", arrayOf(sessionId.toString()))
    }

    fun togglePinSession(sessionId: Long, pinned: Boolean) {
        val values = ContentValues().apply {
            put("is_pinned", if (pinned) 1 else 0)
        }
        writableDatabase.update("sessions", values, "id = ?", arrayOf(sessionId.toString()))
    }

    fun deleteSession(sessionId: Long) {
        writableDatabase.delete("sessions", "id = ?", arrayOf(sessionId.toString()))
    }

    fun addMessage(sessionId: Long, role: String, content: String, responseMeta: String? = null): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("session_id", sessionId)
            put("role", role)
            put("content", content)
            put("feedback", 0)
            put("response_meta", responseMeta)
            put("created_at", now)
        }
        val id = writableDatabase.insert("messages", null, values)
        val sessionValues = ContentValues().apply { put("updated_at", now) }
        writableDatabase.update("sessions", sessionValues, "id = ?", arrayOf(sessionId.toString()))
        return id
    }

    fun updateMessageContent(messageId: Long, content: String, responseMeta: String? = null) {
        val values = ContentValues().apply {
            put("content", content)
            if (responseMeta != null) {
                put("response_meta", responseMeta)
            }
        }
        writableDatabase.update("messages", values, "id = ?", arrayOf(messageId.toString()))
    }

    fun deleteMessage(messageId: Long) {
        writableDatabase.delete("messages", "id = ?", arrayOf(messageId.toString()))
    }

    fun setMessageFeedback(messageId: Long, feedback: Int, correctedReply: String? = null) {
        val values = ContentValues().apply {
            put("feedback", feedback)
            if (correctedReply != null) {
                put("corrected_reply", correctedReply)
            }
        }
        writableDatabase.update("messages", values, "id = ?", arrayOf(messageId.toString()))
    }

    fun getMessages(sessionId: Long): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            """
            SELECT id, session_id, role, content, feedback, corrected_reply, response_meta, created_at
            FROM messages WHERE session_id = ? ORDER BY id ASC
            """.trimIndent(),
            arrayOf(sessionId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ChatMessage(
                        id = cursor.getLong(0),
                        sessionId = cursor.getLong(1),
                        role = cursor.getString(2),
                        content = cursor.getString(3),
                        feedback = cursor.getInt(4),
                        correctedReply = cursor.getString(5),
                        responseMeta = cursor.getString(6),
                        createdAt = cursor.getLong(7),
                    )
                )
            }
        }
        return result
    }

    fun saveMemory(fact: String, keywords: String, source: String = "auto"): Boolean {
        val normalized = fact.trim()
        if (normalized.isEmpty()) return false

        val existing = listMemories()
        if (existing.any { it.fact.equals(normalized, ignoreCase = true) }) {
            return false
        }

        val values = ContentValues().apply {
            put("fact", normalized)
            put("keywords", keywords)
            put("source", source)
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insert("memories", null, values)
        return true
    }

    fun listMemories(): List<MemoryItem> {
        val result = mutableListOf<MemoryItem>()
        readableDatabase.rawQuery(
            "SELECT id, fact, keywords, source, created_at FROM memories ORDER BY id DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    MemoryItem(
                        id = cursor.getLong(0),
                        fact = cursor.getString(1),
                        keywords = cursor.getString(2),
                        source = cursor.getString(3),
                        createdAt = cursor.getLong(4),
                    )
                )
            }
        }
        return result
    }

    fun deleteMemory(memoryId: Long) {
        writableDatabase.delete("memories", "id = ?", arrayOf(memoryId.toString()))
    }

    fun getTrainingPairs(): List<Pair<String, String>> {
        val sessions = listSessions()
        val pairs = mutableListOf<Pair<String, String>>()
        for (session in sessions) {
            val msgs = getMessages(session.id)
            var lastUser: String? = null
            for (msg in msgs) {
                if (msg.role == "user") {
                    lastUser = msg.content.trim()
                } else if (msg.role == "assistant" && !lastUser.isNullOrBlank()) {
                    val idealReply = when {
                        !msg.correctedReply.isNullOrBlank() -> msg.correctedReply.trim()
                        msg.feedback == 1 && msg.content.isNotBlank() -> msg.content.trim()
                        else -> null
                    }
                    if (!idealReply.isNullOrBlank()) {
                        pairs.add(lastUser to idealReply)
                    }
                    lastUser = null
                }
            }
        }
        return pairs
    }

    fun importBackup(payload: BackupPayload): Pair<Int, Int> {
        var addedMemories = 0
        var addedSessions = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (mem in payload.memories) {
                if (saveMemory(mem.fact, mem.keywords, mem.source)) {
                    addedMemories++
                }
            }
            for (session in payload.sessions) {
                val sValues = ContentValues().apply {
                    put("title", session.title)
                    put("created_at", session.createdAt)
                    put("updated_at", session.updatedAt)
                    put("is_pinned", if (session.isPinned) 1 else 0)
                }
                val newSessionId = db.insert("sessions", null, sValues)
                if (newSessionId != -1L) {
                    addedSessions++
                    for (msg in session.messages) {
                        val mValues = ContentValues().apply {
                            put("session_id", newSessionId)
                            put("role", msg.role)
                            put("content", msg.content)
                            put("feedback", msg.feedback)
                            put("corrected_reply", msg.correctedReply)
                            put("response_meta", msg.responseMeta)
                            put("created_at", msg.createdAt)
                        }
                        db.insert("messages", null, mValues)
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return addedMemories to addedSessions
    }

    companion object {
        private const val DB_NAME = "reet_assistant.db"
        private const val DB_VERSION = 2
    }
}

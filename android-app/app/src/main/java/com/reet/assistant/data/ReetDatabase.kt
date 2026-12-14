package com.reet.assistant.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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

data class TaskItem(
    val id: Long,
    val title: String,
    val notes: String,
    val dueAt: Long?,
    val isDone: Boolean,
    val createdAt: Long,
)

data class ExpenseItem(
    val id: Long,
    val amount: Double,
    val category: String,
    val note: String,
    val createdAt: Long,
)

data class ExpenseStats(
    val todayTotal: Double = 0.0,
    val monthTotal: Double = 0.0,
    val categoryTotals: Map<String, Double> = emptyMap(),
    val count: Int = 0,
)

data class DailySpendPoint(
    val label: String,
    val dayKey: String,
    val total: Double,
)

data class HabitItem(
    val id: Long,
    val title: String,
    val targetCount: Int,
    val todayCount: Int,
    val streak: Int,
    val lastDate: String,
    val createdAt: Long,
) {
    val isCompletedToday: Boolean
        get() = todayCount >= targetCount
}

data class CustomSkillItem(
    val id: Long,
    val triggerPhrase: String,
    val actionType: String,
    val actionValue: String,
    val createdAt: Long,
)

data class McpServerRecord(
    val id: Long,
    val name: String,
    val serverUrl: String,
    val authToken: String,
    val enabled: Boolean,
    val toolsJson: String,
    val lastSyncedAt: Long,
    val createdAt: Long,
)

object HabitStreakLogic {
    fun dayKey(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
        )
    }

    fun yesterdayKey(todayMillis: Long): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = todayMillis
            add(Calendar.DAY_OF_YEAR, -1)
        }
        return dayKey(cal.timeInMillis)
    }

    fun effectiveTodayState(
        targetCount: Int,
        storedDoneCount: Int,
        storedStreak: Int,
        lastDate: String,
        todayKey: String,
        yesterdayKey: String,
    ): Pair<Int, Int> {
        val target = targetCount.coerceAtLeast(1)
        return when {
            lastDate == todayKey -> storedDoneCount.coerceAtLeast(0) to storedStreak.coerceAtLeast(0)
            lastDate == yesterdayKey && storedDoneCount >= target -> 0 to storedStreak.coerceAtLeast(0)
            else -> 0 to 0
        }
    }

    fun applyStep(
        targetCount: Int,
        storedDoneCount: Int,
        storedStreak: Int,
        lastDate: String,
        todayKey: String,
        yesterdayKey: String,
    ): Triple<Int, Int, String> {
        val target = targetCount.coerceAtLeast(1)
        val (todayDone, baseStreak) = effectiveTodayState(
            targetCount = target,
            storedDoneCount = storedDoneCount,
            storedStreak = storedStreak,
            lastDate = lastDate,
            todayKey = todayKey,
            yesterdayKey = yesterdayKey,
        )
        return if (todayDone >= target) {
            Triple(0, (baseStreak - 1).coerceAtLeast(0), todayKey)
        } else {
            val nextDone = todayDone + 1
            val nextStreak = if (nextDone >= target) baseStreak + 1 else baseStreak
            Triple(nextDone, nextStreak, todayKey)
        }
    }
}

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
        createProductivityTables(db)
    }

    private fun createProductivityTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS tasks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                notes TEXT NOT NULL DEFAULT '',
                due_at INTEGER,
                is_done INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS expenses (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                amount REAL NOT NULL,
                category TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS habits (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                target_count INTEGER NOT NULL DEFAULT 1,
                done_count INTEGER NOT NULL DEFAULT 0,
                streak INTEGER NOT NULL DEFAULT 0,
                last_date TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS custom_skills (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                trigger_phrase TEXT NOT NULL,
                action_type TEXT NOT NULL,
                action_value TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mcp_servers (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                server_url TEXT NOT NULL,
                auth_token TEXT NOT NULL DEFAULT '',
                enabled INTEGER NOT NULL DEFAULT 1,
                tools_json TEXT NOT NULL DEFAULT '[]',
                last_synced_at INTEGER NOT NULL DEFAULT 0,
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
        if (oldVersion < 6) {
            createProductivityTables(db)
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

    fun saveMemory(
        fact: String,
        keywords: String,
        source: String = "auto",
        createdAt: Long = System.currentTimeMillis(),
    ): Boolean {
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
            put("created_at", createdAt)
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

    fun addTask(title: String, notes: String = "", dueAt: Long? = null): Long {
        val clean = title.trim()
        require(clean.isNotEmpty()) { "Task title cannot be empty." }
        val values = ContentValues().apply {
            put("title", clean)
            put("notes", notes.trim())
            if (dueAt != null) put("due_at", dueAt) else putNull("due_at")
            put("is_done", 0)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("tasks", null, values)
    }

    fun listTasks(includeDone: Boolean = true): List<TaskItem> {
        val result = mutableListOf<TaskItem>()
        val where = if (includeDone) "" else "WHERE is_done = 0"
        readableDatabase.rawQuery(
            """
            SELECT id, title, notes, due_at, is_done, created_at
            FROM tasks $where
            ORDER BY is_done ASC, COALESCE(due_at, 9999999999999) ASC, id DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    TaskItem(
                        id = cursor.getLong(0),
                        title = cursor.getString(1),
                        notes = cursor.getString(2).orEmpty(),
                        dueAt = if (cursor.isNull(3)) null else cursor.getLong(3),
                        isDone = cursor.getInt(4) == 1,
                        createdAt = cursor.getLong(5),
                    )
                )
            }
        }
        return result
    }

    fun setTaskDone(taskId: Long, done: Boolean) {
        val values = ContentValues().apply {
            put("is_done", if (done) 1 else 0)
        }
        writableDatabase.update("tasks", values, "id = ?", arrayOf(taskId.toString()))
    }

    fun deleteTask(taskId: Long) {
        writableDatabase.delete("tasks", "id = ?", arrayOf(taskId.toString()))
    }

    fun addExpense(
        amount: Double,
        category: String = "General",
        note: String = "",
        createdAt: Long = System.currentTimeMillis(),
    ): Long {
        require(amount > 0.0) { "Expense amount must be positive." }
        val values = ContentValues().apply {
            put("amount", amount)
            put("category", category.trim().ifBlank { "General" })
            put("note", note.trim())
            put("created_at", createdAt)
        }
        return writableDatabase.insert("expenses", null, values)
    }

    fun listExpenses(limit: Int = 60): List<ExpenseItem> {
        val result = mutableListOf<ExpenseItem>()
        readableDatabase.rawQuery(
            "SELECT id, amount, category, note, created_at FROM expenses ORDER BY created_at DESC, id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ExpenseItem(
                        id = cursor.getLong(0),
                        amount = cursor.getDouble(1),
                        category = cursor.getString(2),
                        note = cursor.getString(3).orEmpty(),
                        createdAt = cursor.getLong(4),
                    )
                )
            }
        }
        return result
    }

    fun deleteExpense(expenseId: Long) {
        writableDatabase.delete("expenses", "id = ?", arrayOf(expenseId.toString()))
    }

    fun getExpenseStats(): ExpenseStats {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayStart = cal.timeInMillis
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val monthStart = cal.timeInMillis

        var todayTotal = 0.0
        var monthTotal = 0.0
        var count = 0
        val categories = linkedMapOf<String, Double>()

        readableDatabase.rawQuery(
            "SELECT amount, category, created_at FROM expenses WHERE created_at >= ? ORDER BY created_at DESC",
            arrayOf(monthStart.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val amt = cursor.getDouble(0)
                val cat = cursor.getString(1)
                val ts = cursor.getLong(2)
                monthTotal += amt
                count++
                if (ts >= todayStart) {
                    todayTotal += amt
                }
                categories[cat] = (categories[cat] ?: 0.0) + amt
            }
        }
        return ExpenseStats(
            todayTotal = todayTotal,
            monthTotal = monthTotal,
            categoryTotals = categories.entries
                .sortedByDescending { it.value }
                .associate { it.key to it.value },
            count = count,
        )
    }

    fun getLast7DaysExpenses(nowMillis: Long = System.currentTimeMillis()): List<DailySpendPoint> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -6)
        }
        val windowStart = cal.timeInMillis
        val totalsByDay = LinkedHashMap<String, Double>()
        val labelsByDay = LinkedHashMap<String, String>()
        val dayLabelFmt = SimpleDateFormat("EEE", Locale.US)

        for (i in 0 until 7) {
            val k = HabitStreakLogic.dayKey(cal.timeInMillis)
            totalsByDay[k] = 0.0
            labelsByDay[k] = dayLabelFmt.format(Date(cal.timeInMillis))
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        readableDatabase.rawQuery(
            "SELECT amount, created_at FROM expenses WHERE created_at >= ?",
            arrayOf(windowStart.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val amt = cursor.getDouble(0)
                val ts = cursor.getLong(1)
                val key = HabitStreakLogic.dayKey(ts)
                if (totalsByDay.containsKey(key)) {
                    totalsByDay[key] = (totalsByDay[key] ?: 0.0) + amt
                }
            }
        }

        return totalsByDay.keys.map { key ->
            DailySpendPoint(
                label = labelsByDay[key] ?: key.takeLast(2),
                dayKey = key,
                total = totalsByDay[key] ?: 0.0,
            )
        }
    }

    fun listHabits(nowMillis: Long = System.currentTimeMillis()): List<HabitItem> {
        val today = HabitStreakLogic.dayKey(nowMillis)
        val yesterday = HabitStreakLogic.yesterdayKey(nowMillis)
        val result = mutableListOf<HabitItem>()
        readableDatabase.rawQuery(
            "SELECT id, title, target_count, done_count, streak, last_date, created_at FROM habits ORDER BY id ASC",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val target = cursor.getInt(2).coerceAtLeast(1)
                val storedDone = cursor.getInt(3)
                val storedStreak = cursor.getInt(4)
                val lastDate = cursor.getString(5).orEmpty()
                val (todayCount, effectiveStreak) = HabitStreakLogic.effectiveTodayState(
                    targetCount = target,
                    storedDoneCount = storedDone,
                    storedStreak = storedStreak,
                    lastDate = lastDate,
                    todayKey = today,
                    yesterdayKey = yesterday,
                )
                result.add(
                    HabitItem(
                        id = cursor.getLong(0),
                        title = cursor.getString(1),
                        targetCount = target,
                        todayCount = todayCount,
                        streak = effectiveStreak,
                        lastDate = lastDate,
                        createdAt = cursor.getLong(6),
                    )
                )
            }
        }
        return result
    }

    fun addHabit(title: String, targetCount: Int = 1): Long {
        val values = ContentValues().apply {
            put("title", title.trim())
            put("target_count", targetCount.coerceIn(1, 20))
            put("done_count", 0)
            put("streak", 0)
            put("last_date", "")
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("habits", null, values)
    }

    fun stepHabit(habitId: Long, nowMillis: Long = System.currentTimeMillis()) {
        val today = HabitStreakLogic.dayKey(nowMillis)
        val yesterday = HabitStreakLogic.yesterdayKey(nowMillis)
        readableDatabase.rawQuery(
            "SELECT target_count, done_count, streak, last_date FROM habits WHERE id = ? LIMIT 1",
            arrayOf(habitId.toString()),
        ).use { cursor ->
            if (!cursor.moveToFirst()) return
            val target = cursor.getInt(0).coerceAtLeast(1)
            val storedDone = cursor.getInt(1)
            val storedStreak = cursor.getInt(2)
            val lastDate = cursor.getString(3).orEmpty()
            val (nextDone, nextStreak, nextDate) = HabitStreakLogic.applyStep(
                targetCount = target,
                storedDoneCount = storedDone,
                storedStreak = storedStreak,
                lastDate = lastDate,
                todayKey = today,
                yesterdayKey = yesterday,
            )
            val values = ContentValues().apply {
                put("done_count", nextDone)
                put("streak", nextStreak)
                put("last_date", nextDate)
            }
            writableDatabase.update("habits", values, "id = ?", arrayOf(habitId.toString()))
        }
    }

    fun deleteHabit(habitId: Long) {
        writableDatabase.delete("habits", "id = ?", arrayOf(habitId.toString()))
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

    data class CloudMergeResult(
        val addedMemories: Int,
        val addedSessions: Int,
        val addedTasks: Int,
        val addedExpenses: Int,
        // Non-null when the caller should apply a remote system prompt (see mergeCloudPayload).
        val resolvedSystemPrompt: String? = null,
    )

    private fun insertSessionWithMessages(
        db: SQLiteDatabase,
        session: BackupSessionRecord,
    ): Boolean {
        val sValues = ContentValues().apply {
            put("title", session.title)
            put("created_at", session.createdAt)
            put("updated_at", session.updatedAt)
            put("is_pinned", if (session.isPinned) 1 else 0)
        }
        val newSessionId = db.insert("sessions", null, sValues)
        if (newSessionId == -1L) return false
        for (msg in session.messages) {
            insertMessageRow(db, newSessionId, msg)
        }
        return true
    }

    private fun insertMessageRow(
        db: SQLiteDatabase,
        sessionId: Long,
        msg: BackupMessageRecord,
    ) {
        val mValues = ContentValues().apply {
            put("session_id", sessionId)
            put("role", msg.role)
            put("content", msg.content)
            put("feedback", msg.feedback)
            put("corrected_reply", msg.correctedReply)
            put("response_meta", msg.responseMeta)
            put("created_at", msg.createdAt)
        }
        db.insert("messages", null, mValues)
    }

    private fun insertTaskRow(
        db: SQLiteDatabase,
        task: BackupTaskRecord,
    ) {
        val tValues = ContentValues().apply {
            put("title", task.title)
            put("notes", task.notes)
            if (task.dueAt != null) put("due_at", task.dueAt) else putNull("due_at")
            put("is_done", if (task.isDone) 1 else 0)
            put("created_at", task.createdAt)
        }
        db.insert("tasks", null, tValues)
    }

    private fun insertExpenseRow(
        db: SQLiteDatabase,
        exp: BackupExpenseRecord,
    ) {
        val eValues = ContentValues().apply {
            put("amount", exp.amount)
            put("category", exp.category)
            put("note", exp.note)
            put("created_at", exp.createdAt)
        }
        db.insert("expenses", null, eValues)
    }

    fun importBackup(payload: BackupPayload): Pair<Int, Int> {
        var addedMemories = 0
        var addedSessions = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            val existingSessionKeys = listSessions()
                .map { sessionDedupKey(it.createdAt, it.title) }
                .toMutableSet()
            val existingTaskKeys = listTasks(includeDone = true)
                .map { taskDedupKey(it.createdAt, it.title) }
                .toMutableSet()
            val existingExpenseKeys = listExpenses(limit = Int.MAX_VALUE)
                .map { expenseDedupKey(it.createdAt, it.amount, it.category) }
                .toMutableSet()

            for (mem in payload.memories) {
                if (saveMemory(mem.fact, mem.keywords, mem.source)) {
                    addedMemories++
                }
            }
            for (session in payload.sessions) {
                val key = sessionDedupKey(session.createdAt, session.title)
                if (existingSessionKeys.add(key)) {
                    if (insertSessionWithMessages(db, session)) {
                        addedSessions++
                    }
                } else {
                    // Session already exists (idempotent restore): merge only missing messages.
                    val existing = listSessions().firstOrNull { sessionDedupKey(it.createdAt, it.title) == key }
                    if (existing != null) {
                        val existingMsgKeys = getMessages(existing.id)
                            .map { messageDedupKey(it.createdAt, it.role, it.content) }
                            .toMutableSet()
                        for (msg in session.messages) {
                            val msgKey = messageDedupKey(msg.createdAt, msg.role, msg.content)
                            if (existingMsgKeys.add(msgKey)) {
                                insertMessageRow(db, existing.id, msg)
                            }
                        }
                    }
                }
            }
            for (task in payload.tasks) {
                val key = taskDedupKey(task.createdAt, task.title)
                if (existingTaskKeys.add(key)) {
                    insertTaskRow(db, task)
                }
            }
            for (exp in payload.expenses) {
                val key = expenseDedupKey(exp.createdAt, exp.amount, exp.category)
                if (existingExpenseKeys.add(key)) {
                    insertExpenseRow(db, exp)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return addedMemories to addedSessions
    }

    fun mergeCloudPayload(payload: BackupPayload, localSystemPrompt: String? = null): CloudMergeResult {
        var addedMemories = 0
        var addedSessions = 0
        var addedTasks = 0
        var addedExpenses = 0

        val existingSessions = listSessions()
        val sessionByKey = existingSessions.associateBy { sessionDedupKey(it.createdAt, it.title) }
        val existingTaskKeys = listTasks(includeDone = true)
            .map { taskDedupKey(it.createdAt, it.title) }
            .toMutableSet()
        val existingExpenseKeys = listExpenses(limit = Int.MAX_VALUE)
            .map { expenseDedupKey(it.createdAt, it.amount, it.category) }
            .toMutableSet()

        val db = writableDatabase
        db.beginTransaction()
        try {
            for (mem in payload.memories) {
                if (saveMemory(mem.fact, mem.keywords, mem.source)) {
                    addedMemories++
                }
            }
            for (session in payload.sessions) {
                val existing = sessionByKey[sessionDedupKey(session.createdAt, session.title)]
                if (existing == null) {
                    if (insertSessionWithMessages(db, session)) {
                        addedSessions++
                    }
                } else {
                    val existingMsgKeys = getMessages(existing.id)
                        .map { messageDedupKey(it.createdAt, it.role, it.content) }
                        .toMutableSet()
                    for (msg in session.messages) {
                        val key = messageDedupKey(msg.createdAt, msg.role, msg.content)
                        if (existingMsgKeys.add(key)) {
                            insertMessageRow(db, existing.id, msg)
                        }
                    }
                }
            }
            for (task in payload.tasks) {
                val key = taskDedupKey(task.createdAt, task.title)
                if (existingTaskKeys.add(key)) {
                    insertTaskRow(db, task)
                    addedTasks++
                }
            }
            for (exp in payload.expenses) {
                val key = expenseDedupKey(exp.createdAt, exp.amount, exp.category)
                if (existingExpenseKeys.add(key)) {
                    insertExpenseRow(db, exp)
                    addedExpenses++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        // System prompt merge policy: prefer a non-empty remote prompt only when local is blank.
        // This prevents destructive one-way overwrite on fresh devices while preserving explicit
        // local customization. (If "remote explicitly newer" is needed, wire a prompt-updatedAt
        // through the ViewModel/caller into this overload; current callers do not pass it.)
        val resolvedSystemPrompt = when {
            localSystemPrompt.isNullOrBlank() && !payload.systemPrompt.isNullOrBlank() -> payload.systemPrompt
            else -> null
        }

        return CloudMergeResult(addedMemories, addedSessions, addedTasks, addedExpenses, resolvedSystemPrompt)
    }

    private fun sessionDedupKey(createdAt: Long, title: String): String {
        return "${createdAt}|${title.trim().lowercase(Locale.ROOT)}"
    }

    private fun taskDedupKey(createdAt: Long, title: String): String {
        return "${createdAt}|${title.trim().lowercase(Locale.ROOT)}"
    }

    private fun expenseDedupKey(createdAt: Long, amount: Double, category: String): String {
        // amount rounded to 2dp to avoid floating representation mismatches across restore paths.
        return "${createdAt}|${"%.2f".format(Locale.ROOT, amount)}|${category.trim().lowercase(Locale.ROOT)}"
    }

    private fun messageDedupKey(createdAt: Long, role: String, content: String): String {
        // Include content hash-ish suffix via length+prefix to avoid dropping distinct same-timestamp msgs
        // while still deduping exact duplicates on repeated restore/sync.
        val normalized = content.trim()
        return "${createdAt}|${role.trim().lowercase(Locale.ROOT)}|${normalized.length}|${normalized.take(64).lowercase(Locale.ROOT)}"
    }

    fun listCustomSkills(): List<CustomSkillItem> {
        val result = mutableListOf<CustomSkillItem>()
        readableDatabase.rawQuery(
            "SELECT id, trigger_phrase, action_type, action_value, created_at FROM custom_skills ORDER BY id DESC",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    CustomSkillItem(
                        id = cursor.getLong(0),
                        triggerPhrase = cursor.getString(1),
                        actionType = cursor.getString(2),
                        actionValue = cursor.getString(3),
                        createdAt = cursor.getLong(4),
                    )
                )
            }
        }
        return result
    }

    fun addCustomSkill(triggerPhrase: String, actionType: String, actionValue: String): Long {
        val values = ContentValues().apply {
            put("trigger_phrase", triggerPhrase.trim())
            put("action_type", actionType.trim())
            put("action_value", actionValue.trim())
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("custom_skills", null, values)
    }

    fun deleteCustomSkill(skillId: Long) {
        writableDatabase.delete("custom_skills", "id = ?", arrayOf(skillId.toString()))
    }

    fun listMcpServers(): List<McpServerRecord> {
        val result = mutableListOf<McpServerRecord>()
        readableDatabase.rawQuery(
            "SELECT id, name, server_url, auth_token, enabled, tools_json, last_synced_at, created_at FROM mcp_servers ORDER BY id DESC",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    McpServerRecord(
                        id = cursor.getLong(0),
                        name = cursor.getString(1),
                        serverUrl = cursor.getString(2),
                        authToken = cursor.getString(3).orEmpty(),
                        enabled = cursor.getInt(4) == 1,
                        toolsJson = cursor.getString(5).orEmpty().ifBlank { "[]" },
                        lastSyncedAt = cursor.getLong(6),
                        createdAt = cursor.getLong(7),
                    )
                )
            }
        }
        return result
    }

    fun addMcpServer(name: String, serverUrl: String, authToken: String): Long {
        val values = ContentValues().apply {
            put("name", name.trim())
            put("server_url", serverUrl.trim())
            put("auth_token", authToken.trim())
            put("enabled", 1)
            put("tools_json", "[]")
            put("last_synced_at", 0L)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("mcp_servers", null, values)
    }

    fun updateMcpServerTools(serverId: Long, toolsJson: String, syncedAt: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("tools_json", toolsJson)
            put("last_synced_at", syncedAt)
        }
        writableDatabase.update("mcp_servers", values, "id = ?", arrayOf(serverId.toString()))
    }

    fun toggleMcpServer(serverId: Long, enabled: Boolean) {
        val values = ContentValues().apply {
            put("enabled", if (enabled) 1 else 0)
        }
        writableDatabase.update("mcp_servers", values, "id = ?", arrayOf(serverId.toString()))
    }

    fun deleteMcpServer(serverId: Long) {
        writableDatabase.delete("mcp_servers", "id = ?", arrayOf(serverId.toString()))
    }

    companion object {
        private const val DB_NAME = "reet_assistant.db"
        private const val DB_VERSION = 6
    }
}

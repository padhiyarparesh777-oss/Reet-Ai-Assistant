package com.reet.reetu2.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.reet.reetu2.core.Assistant
import com.reet.reetu2.core.Attachment
import com.reet.reetu2.core.AttachmentKind
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.core.LibraryItem
import com.reet.reetu2.core.LibraryKind
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.Message
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.ProjectFile
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.Role
import com.reet.reetu2.core.UsageSummary
import java.time.LocalDate

/**
 * Single SQLite store for conversations, messages, attachments, library items,
 * assistants, provider configuration and usage counters.
 *
 * Uses [SQLiteOpenHelper] directly (no annotation processor) so the project
 * builds with plain Kotlin + Compose and stays fast to assemble.
 */
class ReetDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE conversations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                pinned INTEGER NOT NULL DEFAULT 0,
                archived INTEGER NOT NULL DEFAULT 0,
                assistant_id INTEGER,
                project_id INTEGER,
                model_key TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                conversation_id INTEGER NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                model_label TEXT NOT NULL DEFAULT '',
                feedback INTEGER NOT NULL DEFAULT 0,
                is_error INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE attachments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                message_id INTEGER NOT NULL,
                kind TEXT NOT NULL,
                uri TEXT NOT NULL,
                name TEXT NOT NULL,
                mime TEXT NOT NULL,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                extracted_text TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE library (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                title TEXT NOT NULL,
                uri TEXT NOT NULL,
                mime TEXT NOT NULL,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                conversation_id INTEGER,
                text_preview TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE assistants (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                description TEXT NOT NULL,
                instructions TEXT NOT NULL,
                category TEXT NOT NULL,
                emoji TEXT NOT NULL DEFAULT '🤖',
                custom INTEGER NOT NULL DEFAULT 0,
                knowledge TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE providers (
                id TEXT PRIMARY KEY,
                type TEXT NOT NULL,
                label TEXT NOT NULL,
                base_url TEXT NOT NULL,
                model TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE usage_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                day TEXT NOT NULL,
                model_key TEXT NOT NULL,
                tokens_in INTEGER NOT NULL DEFAULT 0,
                tokens_out INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE projects (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                instructions TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE project_files (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL,
                name TEXT NOT NULL,
                mime TEXT NOT NULL,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                uri TEXT NOT NULL,
                extracted_text TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                doc_id TEXT NOT NULL UNIQUE,
                fact TEXT NOT NULL,
                category TEXT NOT NULL DEFAULT 'general',
                keywords TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT 'auto',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                synced INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_messages_conversation ON messages(conversation_id)")
        db.execSQL("CREATE INDEX idx_attachments_message ON attachments(message_id)")
        db.execSQL("CREATE INDEX idx_usage_day ON usage_events(day)")
        db.execSQL("CREATE INDEX idx_project_files_project ON project_files(project_id)")
        db.execSQL("CREATE INDEX idx_memories_category ON memories(category)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN project_id INTEGER")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS projects (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    instructions TEXT NOT NULL DEFAULT '',
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS project_files (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    project_id INTEGER NOT NULL,
                    name TEXT NOT NULL,
                    mime TEXT NOT NULL,
                    size_bytes INTEGER NOT NULL DEFAULT 0,
                    uri TEXT NOT NULL,
                    extracted_text TEXT NOT NULL DEFAULT '',
                    created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_project_files_project ON project_files(project_id)")
        }
        if (oldVersion < 3) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS memories (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    doc_id TEXT NOT NULL UNIQUE,
                    fact TEXT NOT NULL,
                    category TEXT NOT NULL DEFAULT 'general',
                    keywords TEXT NOT NULL DEFAULT '',
                    source TEXT NOT NULL DEFAULT 'auto',
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    synced INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_memories_category ON memories(category)")
        }
    }

    // -- conversations ----------------------------------------------------

    fun listConversations(includeArchived: Boolean = false): List<Conversation> {
        val where = if (includeArchived) "" else "WHERE archived = 0"
        return readableDatabase.rawQuery(
            "SELECT * FROM conversations $where ORDER BY pinned DESC, updated_at DESC",
            null,
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toConversation())
            }
        }
    }

    fun getConversation(id: Long): Conversation? =
        readableDatabase.rawQuery("SELECT * FROM conversations WHERE id = ?", arrayOf(id.toString()))
            .use { cursor -> if (cursor.moveToFirst()) cursor.toConversation() else null }

    fun createConversation(
        title: String,
        assistantId: Long?,
        modelKey: String,
        projectId: Long? = null,
    ): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("title", title)
            put("created_at", now)
            put("updated_at", now)
            put("pinned", 0)
            put("archived", 0)
            if (assistantId != null) put("assistant_id", assistantId)
            if (projectId != null) put("project_id", projectId)
            put("model_key", modelKey)
        }
        return writableDatabase.insert("conversations", null, values)
    }

    fun setConversationProject(id: Long, projectId: Long?) {
        val values = ContentValues().apply {
            if (projectId != null) put("project_id", projectId) else putNull("project_id")
        }
        writableDatabase.update("conversations", values, "id = ?", arrayOf(id.toString()))
    }

    fun listConversationsForProject(projectId: Long): List<Conversation> =
        readableDatabase.rawQuery(
            "SELECT * FROM conversations WHERE project_id = ? AND archived = 0 ORDER BY pinned DESC, updated_at DESC",
            arrayOf(projectId.toString()),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toConversation()) }
        }

    fun renameConversation(id: Long, title: String) {
        val values = ContentValues().apply {
            put("title", title)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("conversations", values, "id = ?", arrayOf(id.toString()))
    }

    fun setConversationPinned(id: Long, pinned: Boolean) {
        val values = ContentValues().apply { put("pinned", if (pinned) 1 else 0) }
        writableDatabase.update("conversations", values, "id = ?", arrayOf(id.toString()))
    }

    fun setConversationArchived(id: Long, archived: Boolean) {
        val values = ContentValues().apply { put("archived", if (archived) 1 else 0) }
        writableDatabase.update("conversations", values, "id = ?", arrayOf(id.toString()))
    }

    fun setConversationModel(id: Long, modelKey: String) {
        val values = ContentValues().apply { put("model_key", modelKey) }
        writableDatabase.update("conversations", values, "id = ?", arrayOf(id.toString()))
    }

    fun touchConversation(id: Long) {
        val values = ContentValues().apply { put("updated_at", System.currentTimeMillis()) }
        writableDatabase.update("conversations", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteConversation(id: Long) {
        val db = writableDatabase
        db.delete("attachments", "message_id IN (SELECT id FROM messages WHERE conversation_id = ?)", arrayOf(id.toString()))
        db.delete("messages", "conversation_id = ?", arrayOf(id.toString()))
        db.delete("conversations", "id = ?", arrayOf(id.toString()))
    }

    fun searchConversations(query: String): List<Conversation> {
        val like = "%$query%"
        return readableDatabase.rawQuery(
            """
            SELECT DISTINCT c.* FROM conversations c
            LEFT JOIN messages m ON m.conversation_id = c.id
            WHERE c.title LIKE ? OR m.content LIKE ?
            ORDER BY c.updated_at DESC
            """.trimIndent(),
            arrayOf(like, like),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toConversation()) }
        }
    }

    // -- messages ---------------------------------------------------------

    fun listMessages(conversationId: Long): List<Message> {
        val messages = readableDatabase.rawQuery(
            "SELECT * FROM messages WHERE conversation_id = ? ORDER BY id ASC",
            arrayOf(conversationId.toString()),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toMessage()) }
        }
        if (messages.isEmpty()) return messages
        val attachments = listAttachmentsForConversation(conversationId)
        return messages.map { message ->
            message.copy(attachments = attachments[message.id].orEmpty())
        }
    }

    private fun listAttachmentsForConversation(conversationId: Long): Map<Long, List<Attachment>> {
        val result = mutableMapOf<Long, MutableList<Attachment>>()
        readableDatabase.rawQuery(
            """
            SELECT a.* FROM attachments a
            JOIN messages m ON m.id = a.message_id
            WHERE m.conversation_id = ?
            ORDER BY a.id ASC
            """.trimIndent(),
            arrayOf(conversationId.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val attachment = cursor.toAttachment()
                result.getOrPut(attachment.messageId) { mutableListOf() }.add(attachment)
            }
        }
        return result
    }

    fun insertMessage(message: Message): Long {
        val values = ContentValues().apply {
            put("conversation_id", message.conversationId)
            put("role", message.role.name)
            put("content", message.content)
            put("created_at", message.createdAt)
            put("model_label", message.modelLabel)
            put("feedback", message.feedback)
            put("is_error", if (message.isError) 1 else 0)
        }
        val id = writableDatabase.insert("messages", null, values)
        message.attachments.forEach { attachment ->
            insertAttachment(id, attachment)
        }
        return id
    }

    fun updateMessageContent(id: Long, content: String) {
        val values = ContentValues().apply { put("content", content) }
        writableDatabase.update("messages", values, "id = ?", arrayOf(id.toString()))
    }

    fun updateMessageResult(id: Long, content: String, modelLabel: String, isError: Boolean) {
        val values = ContentValues().apply {
            put("content", content)
            put("model_label", modelLabel)
            put("is_error", if (isError) 1 else 0)
        }
        writableDatabase.update("messages", values, "id = ?", arrayOf(id.toString()))
    }

    fun setMessageFeedback(id: Long, feedback: Int) {
        val values = ContentValues().apply { put("feedback", feedback) }
        writableDatabase.update("messages", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteMessage(id: Long) {
        writableDatabase.delete("attachments", "message_id = ?", arrayOf(id.toString()))
        writableDatabase.delete("messages", "id = ?", arrayOf(id.toString()))
    }

    /** Deletes every message with id >= [fromMessageId] in the conversation. */
    fun deleteMessagesFrom(conversationId: Long, fromMessageId: Long) {
        val db = writableDatabase
        db.delete(
            "attachments",
            "message_id IN (SELECT id FROM messages WHERE conversation_id = ? AND id >= ?)",
            arrayOf(conversationId.toString(), fromMessageId.toString()),
        )
        db.delete(
            "messages",
            "conversation_id = ? AND id >= ?",
            arrayOf(conversationId.toString(), fromMessageId.toString()),
        )
    }

    private fun insertAttachment(messageId: Long, attachment: Attachment) {
        val values = ContentValues().apply {
            put("message_id", messageId)
            put("kind", attachment.kind.name)
            put("uri", attachment.uri)
            put("name", attachment.name)
            put("mime", attachment.mime)
            put("size_bytes", attachment.sizeBytes)
            put("extracted_text", attachment.extractedText)
        }
        writableDatabase.insert("attachments", null, values)
    }

    // -- library ----------------------------------------------------------

    fun listLibrary(): List<LibraryItem> =
        readableDatabase.rawQuery("SELECT * FROM library ORDER BY created_at DESC", null)
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toLibraryItem()) } }

    fun insertLibrary(item: LibraryItem): Long {
        val values = ContentValues().apply {
            put("kind", item.kind.name)
            put("title", item.title)
            put("uri", item.uri)
            put("mime", item.mime)
            put("size_bytes", item.sizeBytes)
            put("created_at", item.createdAt)
            if (item.conversationId != null) put("conversation_id", item.conversationId)
            put("text_preview", item.textPreview)
        }
        return writableDatabase.insert("library", null, values)
    }

    fun renameLibraryItem(id: Long, title: String) {
        val values = ContentValues().apply { put("title", title) }
        writableDatabase.update("library", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteLibraryItem(id: Long) {
        writableDatabase.delete("library", "id = ?", arrayOf(id.toString()))
    }

    // -- projects ---------------------------------------------------------

    fun listProjects(): List<Project> =
        readableDatabase.rawQuery("SELECT * FROM projects ORDER BY updated_at DESC", null)
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toProject()) } }

    fun getProject(id: Long): Project? =
        readableDatabase.rawQuery("SELECT * FROM projects WHERE id = ?", arrayOf(id.toString()))
            .use { cursor -> if (cursor.moveToFirst()) cursor.toProject() else null }

    fun createProject(name: String, instructions: String): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("name", name)
            put("instructions", instructions)
            put("created_at", now)
            put("updated_at", now)
        }
        return writableDatabase.insert("projects", null, values)
    }

    fun updateProject(id: Long, name: String, instructions: String) {
        val values = ContentValues().apply {
            put("name", name)
            put("instructions", instructions)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("projects", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteProject(id: Long) {
        val db = writableDatabase
        val clearProject = ContentValues().apply { putNull("project_id") }
        db.update("conversations", clearProject, "project_id = ?", arrayOf(id.toString()))
        db.delete("project_files", "project_id = ?", arrayOf(id.toString()))
        db.delete("projects", "id = ?", arrayOf(id.toString()))
    }

    fun listProjectFiles(projectId: Long): List<ProjectFile> =
        readableDatabase.rawQuery(
            "SELECT * FROM project_files WHERE project_id = ? ORDER BY created_at DESC",
            arrayOf(projectId.toString()),
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toProjectFile()) } }

    fun insertProjectFile(file: ProjectFile): Long {
        val values = ContentValues().apply {
            put("project_id", file.projectId)
            put("name", file.name)
            put("mime", file.mime)
            put("size_bytes", file.sizeBytes)
            put("uri", file.uri)
            put("extracted_text", file.extractedText)
            put("created_at", file.createdAt)
        }
        val id = writableDatabase.insert("project_files", null, values)
        val touch = ContentValues().apply { put("updated_at", System.currentTimeMillis()) }
        writableDatabase.update("projects", touch, "id = ?", arrayOf(file.projectId.toString()))
        return id
    }

    fun deleteProjectFile(id: Long) {
        writableDatabase.delete("project_files", "id = ?", arrayOf(id.toString()))
    }

    // -- assistants -------------------------------------------------------

    fun listAssistants(): List<Assistant> =
        readableDatabase.rawQuery("SELECT * FROM assistants ORDER BY custom DESC, name ASC", null)
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toAssistant()) } }

    fun getAssistant(id: Long): Assistant? =
        readableDatabase.rawQuery("SELECT * FROM assistants WHERE id = ?", arrayOf(id.toString()))
            .use { cursor -> if (cursor.moveToFirst()) cursor.toAssistant() else null }

    fun insertAssistant(assistant: Assistant): Long {
        val values = ContentValues().apply {
            put("name", assistant.name)
            put("description", assistant.description)
            put("instructions", assistant.instructions)
            put("category", assistant.category)
            put("emoji", assistant.emoji)
            put("custom", if (assistant.custom) 1 else 0)
            put("knowledge", assistant.knowledge)
        }
        return writableDatabase.insert("assistants", null, values)
    }

    fun deleteAssistant(id: Long) {
        writableDatabase.delete("assistants", "id = ?", arrayOf(id.toString()))
    }

    fun countAssistants(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM assistants", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }

    // -- providers --------------------------------------------------------

    fun listProviders(): List<ProviderConfig> =
        readableDatabase.rawQuery("SELECT * FROM providers ORDER BY label ASC", null)
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toProvider()) } }

    fun upsertProvider(config: ProviderConfig) {
        val values = ContentValues().apply {
            put("id", config.id)
            put("type", config.type.name)
            put("label", config.label)
            put("base_url", config.baseUrl)
            put("model", config.model)
            put("enabled", if (config.enabled) 1 else 0)
        }
        writableDatabase.insertWithOnConflict(
            "providers",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun deleteProvider(id: String) {
        writableDatabase.delete("providers", "id = ?", arrayOf(id))
    }

    // -- usage ------------------------------------------------------------

    fun recordUsage(modelKey: String, tokensIn: Long, tokensOut: Long) {
        val values = ContentValues().apply {
            put("day", LocalDate.now().toString())
            put("model_key", modelKey)
            put("tokens_in", tokensIn)
            put("tokens_out", tokensOut)
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insert("usage_events", null, values)
    }

    fun usageSummary(): UsageSummary {
        val today = LocalDate.now().toString()
        val db = readableDatabase
        val todayRow = db.rawQuery(
            "SELECT COUNT(*), IFNULL(SUM(tokens_in),0), IFNULL(SUM(tokens_out),0) FROM usage_events WHERE day = ?",
            arrayOf(today),
        ).use { cursor -> if (cursor.moveToFirst()) Triple(cursor.getInt(0), cursor.getLong(1), cursor.getLong(2)) else Triple(0, 0L, 0L) }
        val totalRow = db.rawQuery(
            "SELECT COUNT(*), IFNULL(SUM(tokens_in),0), IFNULL(SUM(tokens_out),0) FROM usage_events",
            null,
        ).use { cursor -> if (cursor.moveToFirst()) Triple(cursor.getInt(0), cursor.getLong(1), cursor.getLong(2)) else Triple(0, 0L, 0L) }
        return UsageSummary(
            requestsToday = todayRow.first,
            tokensInToday = todayRow.second,
            tokensOutToday = todayRow.third,
            requestsTotal = totalRow.first,
            tokensInTotal = totalRow.second,
            tokensOutTotal = totalRow.third,
        )
    }

    // -- memories ---------------------------------------------------------

    fun listMemories(): List<MemoryItem> =
        readableDatabase.rawQuery(
            "SELECT * FROM memories ORDER BY updated_at DESC, id DESC",
            null,
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toMemoryItem()) }
        }

    fun upsertMemory(item: MemoryItem): Long {
        val values = ContentValues().apply {
            put("doc_id", item.docId)
            put("fact", item.fact.trim())
            put("category", item.category.ifBlank { "general" })
            put("keywords", item.keywords)
            put("source", item.source.ifBlank { "auto" })
            put("created_at", item.createdAt)
            put("updated_at", item.updatedAt)
            put("synced", if (item.synced) 1 else 0)
        }
        val existingId = readableDatabase.rawQuery(
            "SELECT id FROM memories WHERE doc_id = ?",
            arrayOf(item.docId),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

        return if (existingId != null) {
            writableDatabase.update("memories", values, "id = ?", arrayOf(existingId.toString()))
            existingId
        } else {
            writableDatabase.insert("memories", null, values)
        }
    }

    fun deleteMemory(id: Long) {
        writableDatabase.delete("memories", "id = ?", arrayOf(id.toString()))
    }

    fun markMemoriesSynced(docIds: Collection<String>) {
        if (docIds.isEmpty()) return
        val db = writableDatabase
        val values = ContentValues().apply { put("synced", 1) }
        docIds.forEach { docId ->
            db.update("memories", values, "doc_id = ?", arrayOf(docId))
        }
    }

    fun clearMemories() {
        writableDatabase.delete("memories", null, null)
    }

    fun clearAllData() {
        val db = writableDatabase
        db.delete("attachments", null, null)
        db.delete("messages", null, null)
        db.delete("conversations", null, null)
        db.delete("project_files", null, null)
        db.delete("projects", null, null)
        db.delete("library", null, null)
        db.delete("usage_events", null, null)
    }

    companion object {
        private const val DB_NAME = "reet_ai.db"
        private const val DB_VERSION = 3
    }
}

// ---------------------------------------------------------------------------
// Cursor mappers
// ---------------------------------------------------------------------------

private fun Cursor.str(column: String): String = getString(getColumnIndexOrThrow(column)) ?: ""

private fun Cursor.long(column: String): Long = getLong(getColumnIndexOrThrow(column))

private fun Cursor.int(column: String): Int = getInt(getColumnIndexOrThrow(column))

private fun Cursor.toConversation(): Conversation = Conversation(
    id = long("id"),
    title = str("title"),
    createdAt = long("created_at"),
    updatedAt = long("updated_at"),
    pinned = int("pinned") == 1,
    archived = int("archived") == 1,
    assistantId = if (isNull(getColumnIndexOrThrow("assistant_id"))) null else long("assistant_id"),
    projectId = run {
        val idx = getColumnIndex("project_id")
        if (idx < 0 || isNull(idx)) null else getLong(idx)
    },
    modelKey = str("model_key"),
)

private fun Cursor.toProject(): Project = Project(
    id = long("id"),
    name = str("name"),
    instructions = str("instructions"),
    createdAt = long("created_at"),
    updatedAt = long("updated_at"),
)

private fun Cursor.toProjectFile(): ProjectFile = ProjectFile(
    id = long("id"),
    projectId = long("project_id"),
    name = str("name"),
    mime = str("mime"),
    sizeBytes = long("size_bytes"),
    uri = str("uri"),
    extractedText = str("extracted_text"),
    createdAt = long("created_at"),
)

private fun Cursor.toMessage(): Message = Message(
    id = long("id"),
    conversationId = long("conversation_id"),
    role = runCatching { Role.valueOf(str("role")) }.getOrDefault(Role.ASSISTANT),
    content = str("content"),
    createdAt = long("created_at"),
    modelLabel = str("model_label"),
    feedback = int("feedback"),
    isError = int("is_error") == 1,
)

private fun Cursor.toAttachment(): Attachment = Attachment(
    id = long("id"),
    messageId = long("message_id"),
    kind = runCatching { AttachmentKind.valueOf(str("kind")) }.getOrDefault(AttachmentKind.OTHER),
    uri = str("uri"),
    name = str("name"),
    mime = str("mime"),
    sizeBytes = long("size_bytes"),
    extractedText = str("extracted_text"),
)

private fun Cursor.toLibraryItem(): LibraryItem = LibraryItem(
    id = long("id"),
    kind = runCatching { LibraryKind.valueOf(str("kind")) }.getOrDefault(LibraryKind.FILE),
    title = str("title"),
    uri = str("uri"),
    mime = str("mime"),
    sizeBytes = long("size_bytes"),
    createdAt = long("created_at"),
    conversationId = if (isNull(getColumnIndexOrThrow("conversation_id"))) null else long("conversation_id"),
    textPreview = str("text_preview"),
)

private fun Cursor.toAssistant(): Assistant = Assistant(
    id = long("id"),
    name = str("name"),
    description = str("description"),
    instructions = str("instructions"),
    category = str("category"),
    emoji = str("emoji"),
    custom = int("custom") == 1,
    knowledge = str("knowledge"),
)

private fun Cursor.toProvider(): ProviderConfig = ProviderConfig(
    id = str("id"),
    type = runCatching { ProviderType.valueOf(str("type")) }.getOrDefault(ProviderType.CUSTOM),
    label = str("label"),
    baseUrl = str("base_url"),
    model = str("model"),
    enabled = int("enabled") == 1,
)

private fun Cursor.toMemoryItem(): MemoryItem = MemoryItem(
    id = long("id"),
    docId = str("doc_id"),
    fact = str("fact"),
    category = str("category"),
    keywords = str("keywords"),
    source = str("source"),
    createdAt = long("created_at"),
    updatedAt = long("updated_at"),
    synced = int("synced") == 1,
)

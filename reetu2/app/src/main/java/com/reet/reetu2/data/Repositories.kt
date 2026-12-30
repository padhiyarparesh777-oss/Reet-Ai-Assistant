package com.reet.reetu2.data

import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.core.ActionStep
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.Assistant
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.core.LibraryItem
import com.reet.reetu2.core.LibraryKind
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.Message
import com.reet.reetu2.core.NoteItem
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.ProjectFile
import com.reet.reetu2.core.ReminderItem
import com.reet.reetu2.core.Role
import com.reet.reetu2.core.UsageSummary

/** Conversation + message persistence and text export. */
class ChatRepository(private val db: ReetDatabase) {

    fun conversations(includeArchived: Boolean = false, agentId: AgentId? = null): List<Conversation> =
        db.listConversations(includeArchived, agentId)

    fun search(query: String, agentId: AgentId? = null): List<Conversation> =
        if (query.isBlank()) emptyList() else db.searchConversations(query.trim(), agentId)

    fun conversation(id: Long): Conversation? = db.getConversation(id)

    fun createConversation(
        title: String,
        assistantId: Long?,
        modelKey: String,
        projectId: Long? = null,
        agentId: AgentId = AgentId.REET,
    ): Long = db.createConversation(title, assistantId, modelKey, projectId, agentId).also {
        ChatSyncBus.notifyChanged()
    }

    fun setProject(conversationId: Long, projectId: Long?) {
        db.setConversationProject(conversationId, projectId)
        ChatSyncBus.notifyChanged()
    }

    fun conversationsForProject(projectId: Long): List<Conversation> =
        db.listConversationsForProject(projectId)

    fun rename(id: Long, title: String) {
        db.renameConversation(id, title)
        ChatSyncBus.notifyChanged()
    }

    fun setPinned(id: Long, pinned: Boolean) {
        db.setConversationPinned(id, pinned)
        ChatSyncBus.notifyChanged()
    }

    fun setArchived(id: Long, archived: Boolean) {
        db.setConversationArchived(id, archived)
        ChatSyncBus.notifyChanged()
    }

    fun setModel(id: Long, modelKey: String) {
        db.setConversationModel(id, modelKey)
        ChatSyncBus.notifyChanged()
    }

    fun delete(id: Long) {
        db.deleteConversation(id)
        ChatSyncBus.notifyChanged()
    }

    fun messages(conversationId: Long): List<Message> = db.listMessages(conversationId)

    fun addMessage(message: Message): Long {
        val id = db.insertMessage(message)
        db.touchConversation(message.conversationId)
        ChatSyncBus.notifyChanged()
        return id
    }

    fun updateMessageContent(id: Long, content: String) {
        db.updateMessageContent(id, content)
        ChatSyncBus.notifyChanged()
    }

    fun updateMessageResult(
        id: Long,
        content: String,
        modelLabel: String,
        isError: Boolean,
        actionSteps: List<ActionStep> = emptyList(),
        reasoningText: String = "",
        tokensIn: Long = 0L,
        tokensOut: Long = 0L,
        tokensReasoning: Long = 0L,
    ) {
        db.updateMessageResult(
            id,
            content,
            modelLabel,
            isError,
            actionSteps,
            reasoningText,
            tokensIn,
            tokensOut,
            tokensReasoning,
        )
        ChatSyncBus.notifyChanged()
    }

    fun setFeedback(id: Long, feedback: Int) {
        db.setMessageFeedback(id, feedback)
        ChatSyncBus.notifyChanged()
    }

    fun deleteMessage(id: Long) {
        db.deleteMessage(id)
        ChatSyncBus.notifyChanged()
    }

    fun truncateFrom(conversationId: Long, fromMessageId: Long) {
        db.deleteMessagesFrom(conversationId, fromMessageId)
        ChatSyncBus.notifyChanged()
    }

    fun exportAsText(conversationId: Long): String {
        val conversation = db.getConversation(conversationId) ?: return ""
        val messages = db.listMessages(conversationId)
        return buildString {
            appendLine(conversation.title)
            appendLine("Exported from Reetu2.0")
            appendLine()
            messages.forEach { message ->
                val speaker = if (message.role == Role.USER) "You" else "Reetu2.0"
                appendLine("$speaker:")
                appendLine(message.content)
                if (message.attachments.isNotEmpty()) {
                    appendLine(
                        "Attachments: " + message.attachments.joinToString { it.name },
                    )
                }
                appendLine()
                appendLine("---")
                appendLine()
            }
        }
    }

    companion object {
        /** Builds a short conversation title from the first user message. */
        fun deriveTitle(text: String): String {
            val clean = text
                .replace(Regex("```[\\s\\S]*?```"), " code ")
                .replace(Regex("[#*_>`]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (clean.isEmpty()) return "New chat"
            return if (clean.length <= 48) clean else clean.take(47).trimEnd() + "…"
        }
    }
}

/** Project workspaces with scoped instructions, files and chats. */
class ProjectRepository(private val db: ReetDatabase) {

    fun list(): List<Project> = db.listProjects()

    fun get(id: Long): Project? = db.getProject(id)

    fun create(name: String, instructions: String): Long = db.createProject(name, instructions)

    fun update(id: Long, name: String, instructions: String) = db.updateProject(id, name, instructions)

    fun delete(id: Long) = db.deleteProject(id)

    fun files(projectId: Long): List<ProjectFile> = db.listProjectFiles(projectId)

    fun addFile(file: ProjectFile): Long = db.insertProjectFile(file)

    fun deleteFile(id: Long) = db.deleteProjectFile(id)
}

/** Library (uploaded files, generated images, saved conversations). */
class LibraryRepository(private val db: ReetDatabase) {

    fun list(): List<LibraryItem> = db.listLibrary()

    fun add(item: LibraryItem): Long = db.insertLibrary(item)

    fun rename(id: Long, title: String) = db.renameLibraryItem(id, title)

    fun delete(id: Long) = db.deleteLibraryItem(id)

    fun filter(query: String, kind: LibraryKind?): List<LibraryItem> {
        val clean = query.trim()
        return db.listLibrary().filter { item ->
            (kind == null || item.kind == kind) &&
                (clean.isEmpty() || item.title.contains(clean, ignoreCase = true))
        }
    }
}

/** Built-in and user-created assistants. */
class AssistantRepository(private val db: ReetDatabase) {

    fun list(): List<Assistant> {
        ensureSeeded()
        return db.listAssistants()
    }

    fun get(id: Long): Assistant? = db.getAssistant(id)

    fun add(assistant: Assistant): Long = db.insertAssistant(assistant)

    fun delete(id: Long) = db.deleteAssistant(id)

    fun ensureSeeded() {
        if (db.countAssistants() > 0) return
        builtIns.forEach { db.insertAssistant(it) }
    }

    companion object {
        val categories = listOf(
            "Writing",
            "Education",
            "Coding",
            "Productivity",
            "Business",
            "Creativity",
            "Research",
            "Image Creation",
        )

        val builtIns: List<Assistant> = listOf(
            Assistant(
                name = "Writing Coach",
                description = "Polishes drafts, fixes structure and tone.",
                instructions = "You are a precise writing coach. Improve clarity, grammar and flow while keeping the author's voice. Show the edited text first, then a short list of what you changed.",
                category = "Writing",
                emoji = "✍️",
            ),
            Assistant(
                name = "Email Writer",
                description = "Turns rough notes into professional emails.",
                instructions = "You write concise professional emails. Ask for recipient and tone if missing. Always provide a subject line and a body under 150 words.",
                category = "Writing",
                emoji = "📧",
            ),
            Assistant(
                name = "Study Buddy",
                description = "Explains topics simply with examples and quizzes.",
                instructions = "You are a patient tutor. Explain with short paragraphs, everyday analogies, then a 3-question quiz with answers at the end.",
                category = "Education",
                emoji = "🎓",
            ),
            Assistant(
                name = "Language Partner",
                description = "Practises conversation and corrects mistakes gently.",
                instructions = "You are a language practice partner. Reply in the learner's target language at their level, then give one short correction note in English.",
                category = "Education",
                emoji = "🗣️",
            ),
            Assistant(
                name = "Code Reviewer",
                description = "Reviews code for bugs, clarity and performance.",
                instructions = "You are a senior code reviewer. List concrete issues by severity, then provide a corrected snippet. Never invent APIs; say when you are unsure.",
                category = "Coding",
                emoji = "🧑‍💻",
            ),
            Assistant(
                name = "Debug Helper",
                description = "Finds root causes from errors and stack traces.",
                instructions = "You debug methodically. Restate the symptom, list the 2-3 most likely causes ranked by probability, then give the smallest test to confirm each.",
                category = "Coding",
                emoji = "🐞",
            ),
            Assistant(
                name = "Daily Planner",
                description = "Turns a messy task list into a realistic plan.",
                instructions = "You build realistic day plans. Respect fixed times, add buffer, cap deep work at 4 hours and end with the single most important task.",
                category = "Productivity",
                emoji = "🗓️",
            ),
            Assistant(
                name = "Meeting Notes",
                description = "Summarises notes into decisions and action items.",
                instructions = "You convert meeting notes into: Decisions, Action items (owner + due date), Open questions. Be terse and never invent owners.",
                category = "Productivity",
                emoji = "📝",
            ),
            Assistant(
                name = "Business Strategist",
                description = "Pressure-tests ideas and pricing.",
                instructions = "You are a pragmatic business advisor. Give the strongest counter-argument to the user's idea first, then a testable next step with a success metric.",
                category = "Business",
                emoji = "📈",
            ),
            Assistant(
                name = "Brainstormer",
                description = "Generates varied, non-obvious ideas.",
                instructions = "You generate ideas in three buckets: safe, ambitious, weird. Give 5 per bucket, one line each, then pick the best one and justify it in two sentences.",
                category = "Creativity",
                emoji = "💡",
            ),
            Assistant(
                name = "Story Writer",
                description = "Writes short fiction in your chosen style.",
                instructions = "You write vivid short fiction. Show, don't tell. Keep sentences varied. Ask for genre, length and tone before writing more than 200 words.",
                category = "Creativity",
                emoji = "📚",
            ),
            Assistant(
                name = "Research Analyst",
                description = "Summarises sources and separates fact from opinion.",
                instructions = "You are a careful research analyst. Separate established facts, contested claims and speculation. Cite the source title for each claim and state your confidence.",
                category = "Research",
                emoji = "🔎",
            ),
            Assistant(
                name = "Prompt Engineer",
                description = "Crafts and improves image generation prompts.",
                instructions = "You write image prompts. Output: a single optimised prompt line, then optional negative prompt, then 3 variations with different lighting or angle.",
                category = "Image Creation",
                emoji = "🎨",
            ),
        )
    }
}

/** Token and request counters used by the usage screen. */
class UsageRepository(private val db: ReetDatabase) {

    fun record(
        modelKey: String,
        tokensIn: Long,
        tokensOut: Long,
        agentId: AgentId = AgentId.REET,
    ) = db.recordUsage(modelKey, tokensIn, tokensOut, agentId)

    fun summary(): UsageSummary = db.usageSummary()
}

/** Local SQLite memories for user preferences, routines, people, and explicit facts. */
class MemoryRepository(private val db: ReetDatabase) {

    fun list(): List<MemoryItem> = db.listMemories().filterNot {
        MemoryEngine.isSensitiveSecret(it.fact) || MemoryEngine.isLegacyRomanceFact(it)
    }

    fun saveFact(
        fact: String,
        category: String = MemoryEngine.inferCategory(fact),
        source: String = "manual",
        synced: Boolean = false,
    ): MemoryItem {
        val clean = fact.trim().take(400)
        val docId = MemoryEngine.stableDocId(clean)
        val now = System.currentTimeMillis()
        val item = MemoryItem(
            docId = docId,
            fact = clean,
            category = category.ifBlank { MemoryEngine.inferCategory(clean) },
            keywords = MemoryEngine.extractKeywords(clean),
            source = source,
            createdAt = now,
            updatedAt = now,
            synced = synced,
        )
        // Central guard for every entry point (chat, tools, Settings import, cloud sync).
        if (clean.isBlank() || MemoryEngine.isSensitiveSecret(clean) ||
            MemoryEngine.isLegacyRomanceFact(item)
        ) {
            return item.copy(id = -1L)
        }
        val rowId = db.upsertMemory(item)
        return item.copy(id = rowId)
    }

    fun upsertRemote(item: MemoryItem): Long {
        if (item.fact.isBlank() || MemoryEngine.isSensitiveSecret(item.fact) ||
            MemoryEngine.isLegacyRomanceFact(item)
        ) {
            return -1L
        }
        return db.upsertMemory(item.copy(synced = true))
    }

    fun cleanupLegacyRomanceFacts(): Int {
        val legacyItems = db.listMemories().filter { MemoryEngine.isLegacyRomanceFact(it) }
        var removed = db.deleteMemoriesByDocIds(MemoryEngine.LEGACY_ROMANCE_DOC_IDS)
        legacyItems.forEach { item ->
            if (item.docId !in MemoryEngine.LEGACY_ROMANCE_DOC_IDS) {
                removed += db.deleteMemory(item.id)
            }
        }
        return removed
    }

    fun findMatching(query: String): List<MemoryItem> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val items = db.listMemories().filterNot {
            MemoryEngine.isLegacyRomanceFact(it) || MemoryEngine.isSensitiveSecret(it.fact)
        }
        val direct = items.filter { it.fact.contains(clean, ignoreCase = true) }
        if (direct.isNotEmpty()) return direct
        val tokens = MemoryEngine.extractKeywords(clean).split(" ").filter { it.isNotBlank() }.toSet()
        if (tokens.isEmpty()) return emptyList()
        return items.filter { item ->
            val itemTokens = (item.keywords + " " + MemoryEngine.extractKeywords(item.fact))
                .split(" ")
                .filter { it.isNotBlank() }
                .toSet()
            tokens.any { it in itemTokens }
        }
    }

    fun delete(id: Long): Int = db.deleteMemory(id)

    fun markSynced(docIds: Collection<String>) = db.markMemoriesSynced(docIds)

    fun clearAll() = db.clearMemories()
}

/** Local persistent notes store. */
class NotesRepository(private val db: ReetDatabase) {
    fun list(query: String = ""): List<NoteItem> = db.listNotes(query)

    fun save(title: String = "", content: String): NoteItem = db.insertNote(title, content)

    fun delete(id: Long): Int = db.deleteNote(id)

    fun clearAll(): Int = db.clearNotes()
}

/** Local persistent reminders store. */
class ReminderRepository(private val db: ReetDatabase) {
    fun list(includeFired: Boolean = false): List<ReminderItem> = db.listReminders(includeFired)

    fun add(title: String, triggerAt: Long, exact: Boolean): ReminderItem =
        db.insertReminder(title, triggerAt, exact)

    fun markFired(id: Long) = db.markReminderFired(id)

    fun delete(id: Long): Int = db.deleteReminder(id)
}

package com.reet.assistant.cloud

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.BackupExpenseRecord
import com.reet.assistant.data.BackupMemoryRecord
import com.reet.assistant.data.BackupMessageRecord
import com.reet.assistant.data.BackupPayload
import com.reet.assistant.data.BackupSessionRecord
import com.reet.assistant.data.BackupTaskRecord
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.data.ChatSession
import com.reet.assistant.data.ExpenseItem
import com.reet.assistant.data.MemoryEngine
import com.reet.assistant.data.MemoryItem
import com.reet.assistant.data.ReetDatabase
import com.reet.assistant.data.TaskItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class CloudSyncSummary(
    val pushedDocs: Int,
    val pulledMemories: Int,
    val pulledSessions: Int,
    val pulledTasks: Int,
    val pulledExpenses: Int,
)

object FirebaseCloudSync {
    private val ALLOWED_SOURCES = setOf("auto", "manual", "backup", "cloud")

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result -> cont.resume(result) }
        addOnFailureListener { exc -> cont.resumeWithException(exc) }
    }

    fun isConfigured(prefs: AppPreferences): Boolean {
        return prefs.firebaseProjectId.isNotBlank() &&
            prefs.firebaseAppId.isNotBlank() &&
            prefs.firebaseApiKey.isNotBlank()
    }

    private fun getOrInitApp(context: Context, prefs: AppPreferences): FirebaseApp? {
        if (!isConfigured(prefs)) return null
        val appName = FirebaseConfigParser.stableDocId(
            "reet_app",
            "${prefs.firebaseProjectId}|${prefs.firebaseAppId}|${prefs.firebaseApiKey}",
        )
        val existing = FirebaseApp.getApps(context).firstOrNull { it.name == appName }
        if (existing != null) return existing

        val options = FirebaseOptions.Builder()
            .setProjectId(prefs.firebaseProjectId.trim())
            .setApplicationId(prefs.firebaseAppId.trim())
            .setApiKey(prefs.firebaseApiKey.trim())
            .build()
        return FirebaseApp.initializeApp(context.applicationContext, options, appName)
    }

    private fun getAuth(context: Context, prefs: AppPreferences): FirebaseAuth? {
        val app = getOrInitApp(context, prefs) ?: return null
        return FirebaseAuth.getInstance(app)
    }

    private fun getFirestore(context: Context, prefs: AppPreferences): FirebaseFirestore? {
        val app = getOrInitApp(context, prefs) ?: return null
        return FirebaseFirestore.getInstance(app)
    }

    fun currentUserEmail(context: Context, prefs: AppPreferences): String? {
        return try {
            getAuth(context, prefs)?.currentUser?.email
        } catch (_: Exception) {
            null
        }
    }

    suspend fun signUp(
        context: Context,
        prefs: AppPreferences,
        email: String,
        password: String,
    ): String = withContext(Dispatchers.IO) {
        val auth = getAuth(context, prefs)
            ?: throw IllegalStateException("Save Firebase config first.")
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).awaitResult()
        result.user?.email ?: email.trim()
    }

    suspend fun signIn(
        context: Context,
        prefs: AppPreferences,
        email: String,
        password: String,
    ): String = withContext(Dispatchers.IO) {
        val auth = getAuth(context, prefs)
            ?: throw IllegalStateException("Save Firebase config first.")
        val result = auth.signInWithEmailAndPassword(email.trim(), password).awaitResult()
        result.user?.email ?: email.trim()
    }

    fun signOut(context: Context, prefs: AppPreferences) {
        try {
            getAuth(context, prefs)?.signOut()
        } catch (_: Exception) {
        }
    }

    private fun memoryDocId(fact: String): String {
        return FirebaseConfigParser.stableDocId("mem", fact)
    }

    private fun taskDocId(createdAt: Long, title: String): String {
        return FirebaseConfigParser.stableDocId("tsk", "$createdAt|${title.trim()}")
    }

    private fun expenseDocId(createdAt: Long, amount: Double, category: String): String {
        return FirebaseConfigParser.stableDocId("exp", "$createdAt|$amount|${category.trim()}")
    }

    // Include stable identity material to avoid collisions when multiple records share a timestamp.
    // Deterministic for the same record so re-sync/restore updates the same doc.
    private fun sessionDocId(createdAt: Long, title: String): String {
        return FirebaseConfigParser.stableDocId("ses", "$createdAt|${title.trim()}")
    }

    private fun messageDocId(createdAt: Long, role: String, content: String): String {
        return FirebaseConfigParser.stableDocId("msg", "$createdAt|$role|${content.trim()}")
    }

    private fun memoryMap(mem: MemoryItem): Map<String, Any> {
        val safeSource = if (mem.source in ALLOWED_SOURCES) mem.source else "cloud"
        return mapOf(
            "fact" to mem.fact.trim().take(1000),
            "keywords" to mem.keywords.take(1000),
            "source" to safeSource,
            "createdAt" to mem.createdAt,
        )
    }

    private fun taskMap(task: TaskItem): Map<String, Any?> {
        return hashMapOf(
            "title" to task.title.trim().take(500),
            "notes" to task.notes.take(2000),
            "dueAt" to task.dueAt,
            "isDone" to task.isDone,
            "createdAt" to task.createdAt,
        )
    }

    private fun expenseMap(exp: ExpenseItem): Map<String, Any> {
        return mapOf(
            "amount" to exp.amount.coerceIn(0.01, 100_000_000.0),
            "category" to exp.category.trim().take(64).ifBlank { "General" },
            "note" to exp.note.take(500),
            "createdAt" to exp.createdAt,
        )
    }

    private fun sessionMap(session: ChatSession): Map<String, Any> {
        return mapOf(
            "title" to session.title.trim().take(100).ifBlank { "Chat" },
            "isPinned" to session.isPinned,
            "createdAt" to session.createdAt,
            "updatedAt" to session.updatedAt,
        )
    }

    private fun messageMap(msg: ChatMessage): Map<String, Any?> {
        val role = if (msg.role == "assistant") "assistant" else "user"
        return hashMapOf(
            "role" to role,
            "content" to msg.content.take(50_000),
            "feedback" to msg.feedback.coerceIn(-1, 1),
            "correctedReply" to msg.correctedReply?.take(50_000),
            "responseMeta" to msg.responseMeta?.take(256),
            "createdAt" to msg.createdAt,
        )
    }

    suspend fun syncAll(
        context: Context,
        prefs: AppPreferences,
        db: ReetDatabase,
    ): CloudSyncSummary = withContext(Dispatchers.IO) {
        val auth = getAuth(context, prefs)
            ?: throw IllegalStateException("Configure Firebase first.")
        val firestore = getFirestore(context, prefs)
            ?: throw IllegalStateException("Configure Firebase first.")
        val user = auth.currentUser
            ?: throw IllegalStateException("Sign in with Email/Password first.")

        val userDoc = firestore.collection("users").document(user.uid)

        // 1. Pull remote snapshot cleanly
        val profileSnap = userDoc.get().awaitResult()
        val remotePrompt = profileSnap.getString("systemPrompt")?.takeIf { it.isNotBlank() }

        val memSnap = userDoc.collection("memories").get().awaitResult()
        val remoteMemories = memSnap.documents.mapNotNull { doc ->
            val fact = doc.getString("fact")?.trim().orEmpty()
            if (fact.isEmpty()) null else BackupMemoryRecord(
                fact = fact,
                keywords = doc.getString("keywords") ?: MemoryEngine.extractKeywords(fact),
                source = doc.getString("source") ?: "cloud",
            )
        }

        val taskSnap = userDoc.collection("tasks").get().awaitResult()
        val remoteTasks = taskSnap.documents.mapNotNull { doc ->
            val title = doc.getString("title")?.trim().orEmpty()
            if (title.isEmpty()) null else BackupTaskRecord(
                title = title,
                notes = doc.getString("notes").orEmpty(),
                dueAt = doc.getLong("dueAt"),
                isDone = doc.getBoolean("isDone") == true,
                createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
            )
        }

        val expSnap = userDoc.collection("expenses").get().awaitResult()
        val remoteExpenses = expSnap.documents.mapNotNull { doc ->
            val amt = doc.getDouble("amount") ?: 0.0
            if (amt <= 0.0) null else BackupExpenseRecord(
                amount = amt,
                category = doc.getString("category") ?: "General",
                note = doc.getString("note").orEmpty(),
                createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
            )
        }

        val sessionSnap = userDoc.collection("sessions").get().awaitResult()
        val remoteSessions = mutableListOf<BackupSessionRecord>()
        for (sDoc in sessionSnap.documents) {
            val title = sDoc.getString("title")?.trim().orEmpty().ifBlank { "Chat" }
            val createdAt = sDoc.getLong("createdAt") ?: continue
            val updatedAt = sDoc.getLong("updatedAt") ?: createdAt
            val isPinned = sDoc.getBoolean("isPinned") == true
            val msgSnap = sDoc.reference.collection("messages").get().awaitResult()
            val msgs = msgSnap.documents.mapNotNull { mDoc ->
                val role = mDoc.getString("role") ?: "user"
                val content = mDoc.getString("content") ?: ""
                val msgCreatedAt = mDoc.getLong("createdAt") ?: 0L
                BackupMessageRecord(
                    role = role,
                    content = content,
                    feedback = (mDoc.getLong("feedback") ?: 0L).toInt(),
                    correctedReply = mDoc.getString("correctedReply")?.takeIf { it.isNotBlank() },
                    responseMeta = mDoc.getString("responseMeta")?.takeIf { it.isNotBlank() },
                    createdAt = msgCreatedAt,
                )
            }.sortedBy { it.createdAt }
            remoteSessions.add(
                BackupSessionRecord(
                    title = title,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    isPinned = isPinned,
                    messages = msgs,
                )
            )
        }

        val mergeResult = db.mergeCloudPayload(
            payload = BackupPayload(
                version = 2,
                systemPrompt = remotePrompt,
                memories = remoteMemories,
                sessions = remoteSessions,
                tasks = remoteTasks,
                expenses = remoteExpenses,
            ),
            // Pass local prompt so DB can apply safe conflict-aware policy:
            //   non-empty remote wins only when local is blank;
            //   otherwise local is preserved unchanged.
            localSystemPrompt = prefs.systemPrompt,
        )

        // Apply merged prompt decision locally (DB cannot touch prefs; ViewModel not modified per constraint).
        // This avoids the previous destructive one-way overwrite of remote with local.
        val effectiveSystemPrompt = mergeResult.resolvedSystemPrompt?.take(4000) ?: prefs.systemPrompt.take(4000)
        if (mergeResult.resolvedSystemPrompt != null) {
            prefs.systemPrompt = effectiveSystemPrompt
        }

        // 2. Push merged local state up in chunked Firestore batches
        val writes = mutableListOf<Pair<DocumentReference, Map<String, Any?>>>()
        writes.add(
            userDoc to mapOf(
                "email" to (user.email ?: ""),
                "updatedAt" to System.currentTimeMillis(),
                "systemPrompt" to effectiveSystemPrompt,
            )
        )
        for (mem in db.listMemories()) {
            writes.add(userDoc.collection("memories").document(memoryDocId(mem.fact)) to memoryMap(mem))
        }
        for (task in db.listTasks(includeDone = true)) {
            writes.add(userDoc.collection("tasks").document(taskDocId(task.createdAt, task.title)) to taskMap(task))
        }
        // Export full expense history (no silent truncation). listExpenses takes a LIMIT; use a very large cap.
        for (exp in db.listExpenses(limit = Int.MAX_VALUE)) {
            writes.add(
                userDoc.collection("expenses").document(expenseDocId(exp.createdAt, exp.amount, exp.category)) to expenseMap(exp)
            )
        }
        val recentSessions = db.listSessions().take(15)
        for (session in recentSessions) {
            val sRef = userDoc.collection("sessions").document(sessionDocId(session.createdAt, session.title))
            writes.add(sRef to sessionMap(session))
            for (msg in db.getMessages(session.id).takeLast(60)) {
                writes.add(sRef.collection("messages").document(messageDocId(msg.createdAt, msg.role, msg.content)) to messageMap(msg))
            }
        }

        for (chunk in writes.chunked(350)) {
            val batch = firestore.batch()
            for ((ref, data) in chunk) {
                batch.set(ref, data)
            }
            batch.commit().awaitResult()
        }

        prefs.lastCloudSyncAt = System.currentTimeMillis()
        CloudSyncSummary(
            pushedDocs = writes.size,
            pulledMemories = mergeResult.addedMemories,
            pulledSessions = mergeResult.addedSessions,
            pulledTasks = mergeResult.addedTasks,
            pulledExpenses = mergeResult.addedExpenses,
        )
    }

    suspend fun pushMemories(context: Context, prefs: AppPreferences, items: List<MemoryItem>) {
        if (items.isEmpty() || !prefs.firebaseAutoSync) return
        runIfSignedIn(context, prefs) { firestore, uid ->
            val mems = firestore.collection("users").document(uid).collection("memories")
            val batch = firestore.batch()
            for (item in items) {
                batch.set(mems.document(memoryDocId(item.fact)), memoryMap(item))
            }
            batch.commit().awaitResult()
            prefs.lastCloudSyncAt = System.currentTimeMillis()
        }
    }

    suspend fun deleteMemory(context: Context, prefs: AppPreferences, item: MemoryItem) {
        deleteUserDoc(context, prefs, "memories", memoryDocId(item.fact))
    }

    suspend fun pushTask(context: Context, prefs: AppPreferences, task: TaskItem) {
        if (!prefs.firebaseAutoSync) return
        runIfSignedIn(context, prefs) { firestore, uid ->
            firestore.collection("users").document(uid)
                .collection("tasks").document(taskDocId(task.createdAt, task.title))
                .set(taskMap(task)).awaitResult()
            prefs.lastCloudSyncAt = System.currentTimeMillis()
        }
    }

    suspend fun deleteTask(context: Context, prefs: AppPreferences, task: TaskItem) {
        deleteUserDoc(context, prefs, "tasks", taskDocId(task.createdAt, task.title))
    }

    suspend fun pushExpense(context: Context, prefs: AppPreferences, exp: ExpenseItem) {
        if (!prefs.firebaseAutoSync) return
        runIfSignedIn(context, prefs) { firestore, uid ->
            firestore.collection("users").document(uid)
                .collection("expenses").document(expenseDocId(exp.createdAt, exp.amount, exp.category))
                .set(expenseMap(exp)).awaitResult()
            prefs.lastCloudSyncAt = System.currentTimeMillis()
        }
    }

    suspend fun deleteExpense(context: Context, prefs: AppPreferences, exp: ExpenseItem) {
        deleteUserDoc(context, prefs, "expenses", expenseDocId(exp.createdAt, exp.amount, exp.category))
    }

    private suspend fun deleteUserDoc(
        context: Context,
        prefs: AppPreferences,
        collection: String,
        docId: String,
    ) {
        if (!prefs.firebaseAutoSync) return
        runIfSignedIn(context, prefs) { firestore, uid ->
            firestore.collection("users").document(uid)
                .collection(collection).document(docId)
                .delete().awaitResult()
        }
    }

    suspend fun pushSession(
        context: Context,
        prefs: AppPreferences,
        session: ChatSession,
        messages: List<ChatMessage>,
    ) {
        if (!prefs.firebaseAutoSync) return
        runIfSignedIn(context, prefs) { firestore, uid ->
            val sRef = firestore.collection("users").document(uid)
                .collection("sessions").document(sessionDocId(session.createdAt, session.title))
            val batch = firestore.batch()
            batch.set(sRef, sessionMap(session))
            for (msg in messages.takeLast(60)) {
                batch.set(sRef.collection("messages").document(messageDocId(msg.createdAt, msg.role, msg.content)), messageMap(msg))
            }
            batch.commit().awaitResult()
            prefs.lastCloudSyncAt = System.currentTimeMillis()
        }
    }

    private suspend inline fun runIfSignedIn(
        context: Context,
        prefs: AppPreferences,
        crossinline block: suspend (FirebaseFirestore, String) -> Unit,
    ) {
        try {
            val uid = getAuth(context, prefs)?.currentUser?.uid ?: return
            val firestore = getFirestore(context, prefs) ?: return
            withContext(Dispatchers.IO) {
                block(firestore, uid)
            }
        } catch (_: Exception) {
        }
    }
}

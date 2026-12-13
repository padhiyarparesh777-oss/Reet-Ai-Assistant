package com.reet.assistant.plugins

import android.content.Context
import com.reet.assistant.data.ReetDatabase
import java.util.Locale

object ProductivityPlugin {
    private inline fun <T> withDb(context: Context, block: (ReetDatabase) -> T): T {
        val db = ReetDatabase(context)
        return try {
            block(db)
        } finally {
            db.close()
        }
    }

    fun addTaskReminder(
        context: Context,
        title: String,
        notes: String = "",
        minutesFromNow: Int? = null,
        hour: Int? = null,
        minutes: Int? = null,
        daysFromToday: Int? = null,
    ): String {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return "Task title cannot be empty."

        val dueAt = ReminderScheduler.computeDueTimestamp(
            minutesFromNow = minutesFromNow,
            hour = hour,
            minutes = minutes,
            daysFromToday = daysFromToday,
        )

        val taskId = withDb(context) { db ->
            db.addTask(title = cleanTitle, notes = notes, dueAt = dueAt)
        }

        if (dueAt != null) {
            ReminderScheduler.scheduleReminder(context, taskId, cleanTitle, notes, dueAt)
            val permHint = if (ReminderScheduler.hasNotificationPermission(context)) {
                ""
            } else {
                " Note: Notification permission is off — enable it in Settings -> Daily to receive popup alerts."
            }
            return "Saved task #$taskId '$cleanTitle' with reminder for ${ReminderScheduler.formatTimestamp(dueAt)}.$permHint"
        }

        return "Saved task #$taskId '$cleanTitle'."
    }

    fun listTasks(context: Context, includeCompleted: Boolean = false): String {
        val tasks = withDb(context) { db ->
            db.listTasks(includeDone = includeCompleted)
        }
        if (tasks.isEmpty()) {
            return if (includeCompleted) "No tasks saved yet." else "No pending tasks!"
        }
        return tasks.take(20).joinToString("\n") { t ->
            val status = if (t.isDone) "[Done]" else "[Pending]"
            val due = t.dueAt?.let { " | Due: ${ReminderScheduler.formatTimestamp(it)}" }.orEmpty()
            val extra = if (t.notes.isNotBlank()) " — ${t.notes}" else ""
            "#${t.id} $status ${t.title}$due$extra"
        }
    }

    fun completeTask(context: Context, queryOrId: String): String {
        val clean = queryOrId.trim()
        if (clean.isEmpty()) return "Specify task ID or task title."

        return withDb(context) { db ->
            val tasks = db.listTasks(includeDone = false)
            val idMatch = clean.removePrefix("#").toLongOrNull()
            val target = if (idMatch != null) {
                tasks.firstOrNull { it.id == idMatch }
            } else {
                tasks.firstOrNull { it.title.contains(clean, ignoreCase = true) }
            } ?: return@withDb "No pending task found matching '$clean'."

            db.setTaskDone(target.id, true)
            ReminderScheduler.cancelReminder(context, target.id)
            "Marked task #${target.id} '${target.title}' as completed."
        }
    }

    fun logExpense(
        context: Context,
        amount: Double,
        category: String = "General",
        note: String = "",
    ): String {
        if (amount <= 0.0 || amount.isNaN()) return "Expense amount must be greater than zero."
        val cleanCat = category.trim().ifBlank { "General" }

        val stats = withDb(context) { db ->
            db.addExpense(amount = amount, category = cleanCat, note = note)
            db.getExpenseStats()
        }

        val noteText = if (note.isNotBlank()) " ($note)" else ""
        return String.format(
            Locale.getDefault(),
            "Logged expense: %.2f in %s%s. Today's total: %.2f | This month's total: %.2f.",
            amount,
            cleanCat,
            noteText,
            stats.todayTotal,
            stats.monthTotal,
        )
    }

    fun getExpenseSummary(context: Context): String {
        val (stats, recent) = withDb(context) { db ->
            db.getExpenseStats() to db.listExpenses(limit = 5)
        }
        if (stats.count == 0 && recent.isEmpty()) {
            return "No expenses recorded yet."
        }
        val catLines = stats.categoryTotals.entries.joinToString("\n") { (cat, total) ->
            String.format(Locale.getDefault(), "- %s: %.2f", cat, total)
        }
        val recentLines = recent.joinToString("\n") { exp ->
            val n = if (exp.note.isNotBlank()) " (${exp.note})" else ""
            String.format(Locale.getDefault(), "- %.2f [%s]%s", exp.amount, exp.category, n)
        }
        return String.format(
            Locale.getDefault(),
            "Today: %.2f\nThis Month (%d entries): %.2f\nBy Category:\n%s\nRecent:\n%s",
            stats.todayTotal,
            stats.count,
            stats.monthTotal,
            catLines.ifBlank { "- None" },
            recentLines.ifBlank { "- None" },
        )
    }

    fun addHabit(context: Context, title: String, targetPerDay: Int = 1): String {
        val clean = title.trim()
        if (clean.isEmpty()) return "Habit title cannot be empty."
        val safeTarget = targetPerDay.coerceIn(1, 20)
        val id = withDb(context) { db ->
            db.addHabit(clean, safeTarget)
        }
        return "Added daily habit #$id '$clean' (target: $safeTarget/day)."
    }

    fun listHabits(context: Context): String {
        val habits = withDb(context) { db -> db.listHabits() }
        if (habits.isEmpty()) return "No daily habits added yet."
        return habits.joinToString("\n") { h ->
            val mark = if (h.isCompletedToday) "[Done]" else "[Open]"
            "#${h.id} $mark ${h.title}: ${h.todayCount}/${h.targetCount} today (streak: ${h.streak}d)"
        }
    }

    fun completeHabit(context: Context, queryOrId: String): String {
        val clean = queryOrId.trim()
        if (clean.isEmpty()) return "Specify habit title or ID."
        return withDb(context) { db ->
            val all = db.listHabits()
            val idMatch = clean.removePrefix("#").toLongOrNull()
            val target = if (idMatch != null) {
                all.firstOrNull { it.id == idMatch }
            } else {
                all.firstOrNull { it.title.contains(clean, ignoreCase = true) }
            } ?: return@withDb "No habit found matching '$clean'."
            db.stepHabit(target.id)
            val refreshed = db.listHabits().firstOrNull { it.id == target.id }
            if (refreshed != null) {
                "Updated habit '${refreshed.title}': ${refreshed.todayCount}/${refreshed.targetCount} today (streak: ${refreshed.streak}d)."
            } else {
                "Updated habit '${target.title}'."
            }
        }
    }
}

package com.reet.reetu2.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.reet.reetu2.ReetApp
import com.reet.reetu2.core.ReminderItem
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Schedules and reschedules local reminders using AlarmManager with graceful
 * exact-or-inexact fallback for Android 14+ devices where SCHEDULE_EXACT_ALARM
 * may be denied, and tracks missed reminders if notifications are blocked.
 */
object ReminderScheduler {

    private const val MISSED_PREFS = "reet_missed_reminders"
    private const val KEY_MISSED_LIST = "missed_entries"

    data class ScheduleResult(
        val item: ReminderItem,
        val exactScheduled: Boolean,
    )

    data class MissedReminderNotice(
        val reminderId: Long,
        val title: String,
        val missedAtMs: Long,
    )

    private val _missedAlerts = MutableSharedFlow<MissedReminderNotice>(extraBufferCapacity = 16)
    val missedAlerts: SharedFlow<MissedReminderNotice> = _missedAlerts.asSharedFlow()

    fun computeRescheduleTriggerMs(triggerAtMs: Long, nowMs: Long = System.currentTimeMillis()): Long =
        if (triggerAtMs > nowMs) triggerAtMs else nowMs + 3_000L

    fun schedule(
        context: Context,
        repo: ReminderRepository,
        title: String,
        triggerAtMs: Long,
    ): ScheduleResult {
        val canExact = canScheduleExact(context)
        val pendingRow = repo.add(title = title, triggerAt = triggerAtMs, exact = canExact)
        val exactUsed = schedulePendingAlarm(context, pendingRow.id, pendingRow.title, triggerAtMs, canExact)
        return ScheduleResult(item = pendingRow.copy(exact = exactUsed), exactScheduled = exactUsed)
    }

    fun reschedulePending(context: Context, nowMs: Long = System.currentTimeMillis()): Int {
        val repo = (context.applicationContext as? ReetApp)?.reminderRepository
            ?: ReminderRepository(ReetDatabase(context))
        val pending = repo.list(includeFired = false)
        if (pending.isEmpty()) return 0
        val canExact = canScheduleExact(context)
        var count = 0
        for (item in pending) {
            val effectiveTrigger = computeRescheduleTriggerMs(item.triggerAt, nowMs)
            schedulePendingAlarm(context, item.id, item.title, effectiveTrigger, canExact)
            count++
        }
        return count
    }

    fun cancel(context: Context, repo: ReminderRepository, reminderId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntentFor(context, reminderId, "")
        runCatching { alarmManager.cancel(pending) }
        clearMissedNotification(context, reminderId)
        repo.delete(reminderId)
    }

    fun recordMissedNotification(
        context: Context,
        reminderId: Long,
        title: String,
        missedAtMs: Long = System.currentTimeMillis(),
    ) {
        val notice = MissedReminderNotice(
            reminderId = reminderId,
            title = title.trim().ifBlank { "Reetu Reminder" },
            missedAtMs = missedAtMs,
        )
        synchronized(this) {
            val prefs = context.applicationContext.getSharedPreferences(MISSED_PREFS, Context.MODE_PRIVATE)
            val current = decodeMissedNotices(prefs.getString(KEY_MISSED_LIST, null).orEmpty())
                .filterNot { it.reminderId > 0L && it.reminderId == notice.reminderId }
                .toMutableList()
            current.add(notice)
            prefs.edit().putString(KEY_MISSED_LIST, encodeMissedNotices(current.takeLast(20))).apply()
        }
        _missedAlerts.tryEmit(notice)
    }

    fun consumeMissedNotifications(context: Context): List<MissedReminderNotice> {
        synchronized(this) {
            val prefs = context.applicationContext.getSharedPreferences(MISSED_PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_MISSED_LIST, null).orEmpty()
            if (raw.isBlank()) return emptyList()
            prefs.edit().remove(KEY_MISSED_LIST).apply()
            return decodeMissedNotices(raw)
        }
    }

    fun clearMissedNotification(context: Context, reminderId: Long) {
        if (reminderId <= 0L) return
        synchronized(this) {
            val prefs = context.applicationContext.getSharedPreferences(MISSED_PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_MISSED_LIST, null).orEmpty()
            if (raw.isBlank()) return
            val remaining = decodeMissedNotices(raw).filterNot { it.reminderId == reminderId }
            prefs.edit().putString(KEY_MISSED_LIST, encodeMissedNotices(remaining)).apply()
        }
    }

    internal fun encodeMissedNotices(notices: List<MissedReminderNotice>): String =
        notices.joinToString("\n") { notice ->
            val safeTitle = notice.title.replace("\t", " ").replace("\n", " ").trim()
            "${notice.reminderId}\t${notice.missedAtMs}\t$safeTitle"
        }

    internal fun decodeMissedNotices(raw: String): List<MissedReminderNotice> =
        raw.lineSequence()
            .mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val parts = line.split('\t', limit = 3)
                if (parts.size < 3) return@mapNotNull null
                val id = parts[0].toLongOrNull() ?: return@mapNotNull null
                val missedAt = parts[1].toLongOrNull() ?: 0L
                val title = parts[2].trim().ifBlank { "Reetu Reminder" }
                MissedReminderNotice(reminderId = id, title = title, missedAtMs = missedAt)
            }
            .toList()

    internal fun canScheduleExact(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }
    }

    private fun schedulePendingAlarm(
        context: Context,
        reminderId: Long,
        title: String,
        triggerAtMs: Long,
        canExact: Boolean,
    ): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntentFor(context, reminderId, title)
        return if (canExact) {
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
                true
            }.getOrElse {
                runCatching {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
                }
                false
            }
        } else {
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
            }
            false
        }
    }

    private fun pendingIntentFor(context: Context, reminderId: Long, title: String): PendingIntent {
        val intent = Intent(context.applicationContext, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_TRIGGER_REMINDER
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, reminderId)
            putExtra(ReminderReceiver.EXTRA_REMINDER_TITLE, title)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext,
            reminderId.toInt().coerceAtLeast(1),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

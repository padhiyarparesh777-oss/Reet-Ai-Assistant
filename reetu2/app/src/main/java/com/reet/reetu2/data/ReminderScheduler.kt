package com.reet.reetu2.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.reet.reetu2.core.ReminderItem

/**
 * Schedules local reminders using AlarmManager with graceful exact-or-inexact
 * fallback for Android 14+ devices where SCHEDULE_EXACT_ALARM may not be granted.
 */
object ReminderScheduler {

    data class ScheduleResult(
        val item: ReminderItem,
        val exactScheduled: Boolean,
    )

    fun schedule(
        context: Context,
        repo: ReminderRepository,
        title: String,
        triggerAtMs: Long,
    ): ScheduleResult {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }

        val item = repo.add(title = title, triggerAt = triggerAtMs, exact = canExact)
        val pending = pendingIntentFor(context, item.id, item.title)

        val exactUsed = if (canExact) {
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
                true
            }.getOrElse {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
                false
            }
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
            false
        }

        return ScheduleResult(item = item.copy(exact = exactUsed), exactScheduled = exactUsed)
    }

    fun cancel(context: Context, repo: ReminderRepository, reminderId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntentFor(context, reminderId, "")
        runCatching { alarmManager.cancel(pending) }
        repo.delete(reminderId)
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

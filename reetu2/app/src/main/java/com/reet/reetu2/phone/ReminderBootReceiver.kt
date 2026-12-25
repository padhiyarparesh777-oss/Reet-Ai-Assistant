package com.reet.reetu2.phone

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.reet.reetu2.ReetApp
import com.reet.reetu2.data.ReminderReceiver
import com.reet.reetu2.data.ReminderRepository
import com.reet.reetu2.data.ReetDatabase

/**
 * Re-arms persisted, unfired reminders after reboot, app update, or clock/timezone changes.
 * Overdue reminders are delivered immediately through [ReminderReceiver]; future ones are
 * re-scheduled with exact alarms when permitted, otherwise with an inexact fallback.
 */
class ReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> Unit
            else -> return
        }
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        Thread {
            try {
                restoreReminders(appContext)
            } catch (_: Throwable) {
                // Never crash the receiver; reminders remain persisted and can be re-armed next boot.
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    private fun restoreReminders(context: Context) {
        val app = context as? ReetApp
        val repo = app?.reminderRepository ?: ReminderRepository(ReetDatabase(context))
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val now = System.currentTimeMillis()
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmManager?.canScheduleExactAlarms() == true }.getOrDefault(false)
        } else {
            true
        }

        for (reminder in repo.list(includeFired = false)) {
            if (reminder.triggerAt <= now) {
                val trigger = Intent(context, ReminderReceiver::class.java).apply {
                    action = ReminderReceiver.ACTION_TRIGGER_REMINDER
                    putExtra(ReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
                    putExtra(ReminderReceiver.EXTRA_REMINDER_TITLE, reminder.title)
                }
                runCatching { context.sendBroadcast(trigger) }
            } else if (alarmManager != null) {
                val pending = PendingIntent.getBroadcast(
                    context,
                    reminder.id.toInt().coerceAtLeast(1),
                    Intent(context, ReminderReceiver::class.java).apply {
                        action = ReminderReceiver.ACTION_TRIGGER_REMINDER
                        putExtra(ReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
                        putExtra(ReminderReceiver.EXTRA_REMINDER_TITLE, reminder.title)
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val scheduled = if (canExact) {
                    runCatching {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            reminder.triggerAt,
                            pending,
                        )
                    }.isSuccess
                } else {
                    false
                }
                if (!scheduled) {
                    runCatching {
                        alarmManager.setAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            reminder.triggerAt,
                            pending,
                        )
                    }
                }
            }
        }
    }
}

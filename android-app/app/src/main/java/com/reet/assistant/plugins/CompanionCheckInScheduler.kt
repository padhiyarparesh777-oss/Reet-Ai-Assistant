package com.reet.assistant.plugins

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.reet.assistant.MainActivity
import com.reet.assistant.R
import com.reet.assistant.data.AppPreferences
import java.util.Calendar

object CompanionCheckInScheduler {
    const val CHANNEL_ID = "reet_companion_checkin"
    const val EXTRA_SLOT_INDEX = "extra_companion_slot_index"
    const val EXTRA_COMPANION_GREETING = "extra_companion_greeting"
    private const val REQUEST_CODE_BASE = 8400

    fun computeNextDailyTrigger(
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Reet Companion Check-ins",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Daily affectionate check-in messages from Reet."
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun rescheduleAll(context: Context, prefs: AppPreferences) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val slots = listOf(prefs.checkInSlot1, prefs.checkInSlot2, prefs.checkInSlot3, prefs.checkInSlot4)

        for (index in slots.indices) {
            cancelSlot(context, alarmManager, index)
            if (prefs.companionCheckInEnabled) {
                val parsed = CompanionMessageBank.parseTimeSlot(slots[index])
                if (parsed != null) {
                    val triggerAt = computeNextDailyTrigger(parsed.first, parsed.second)
                    scheduleExactOrIdle(context, alarmManager, index, triggerAt)
                }
            }
        }
    }

    fun scheduleSlot(context: Context, prefs: AppPreferences, slotIndex: Int) {
        if (!prefs.companionCheckInEnabled) return
        val slots = listOf(prefs.checkInSlot1, prefs.checkInSlot2, prefs.checkInSlot3, prefs.checkInSlot4)
        val raw = slots.getOrNull(slotIndex) ?: return
        val parsed = CompanionMessageBank.parseTimeSlot(raw) ?: return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = computeNextDailyTrigger(parsed.first, parsed.second)
        scheduleExactOrIdle(context, alarmManager, slotIndex, triggerAt)
    }

    private fun scheduleExactOrIdle(
        context: Context,
        alarmManager: AlarmManager,
        slotIndex: Int,
        triggerAtMillis: Long,
    ) {
        val intent = Intent(context, CompanionCheckInReceiver::class.java).apply {
            putExtra(EXTRA_SLOT_INDEX, slotIndex)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_BASE + slotIndex,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    private fun cancelSlot(context: Context, alarmManager: AlarmManager, slotIndex: Int) {
        val intent = Intent(context, CompanionCheckInReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_BASE + slotIndex,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    fun postCheckInNotification(context: Context, prefs: AppPreferences, slotIndex: Int): String {
        val hourNow = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val (msgIndex, body) = CompanionMessageBank.pickMessage(
            nickname = prefs.companionNickname,
            hourOfDay = hourNow,
            lastUsedIndex = prefs.lastCheckInMsgIndex,
        )
        prefs.lastCheckInMsgIndex = msgIndex

        if (!ReminderScheduler.hasNotificationPermission(context)) {
            return body
        }
        ensureChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_COMPANION_GREETING, body)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            REQUEST_CODE_BASE + 50 + slotIndex,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Reet (${prefs.companionNickname})")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(REQUEST_CODE_BASE + slotIndex, notification)
        return body
    }
}

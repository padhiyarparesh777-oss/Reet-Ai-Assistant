package com.reet.reetu2.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.reet.reetu2.MainActivity
import com.reet.reetu2.R
import com.reet.reetu2.ReetApp
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog

/**
 * Receives AlarmManager reminder broadcasts and displays a local notification,
 * marking the persisted reminder fired in SQLite only when actually delivered.
 * If notifications are blocked/denied, keeps the reminder unfired and records a
 * missed-reminder notice so the app surfaces it honestly instead of dropping silently.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        val title = intent.getStringExtra(EXTRA_REMINDER_TITLE)?.trim().orEmpty()
            .ifBlank { "Reetu Reminder" }

        val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val appNotificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()

        if (!hasPermission || !appNotificationsEnabled) {
            handleBlockedNotification(context, reminderId, title, "permission_or_app_disabled")
            return
        }

        val channelReady = runCatching { ensureChannelAndCheckEnabled(context) }.getOrDefault(false)
        if (!channelReady) {
            handleBlockedNotification(context, reminderId, title, "channel_muted_or_blocked")
            return
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val tapPending = PendingIntent.getActivity(
            context,
            reminderId.toInt().coerceAtLeast(1),
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reet)
            .setContentTitle("Reetu Reminder")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tapPending)
            .build()

        val notified = runCatching {
            val notifyId = (NOTIFICATION_BASE_ID + (reminderId.toInt().coerceAtLeast(0) % 10000))
            NotificationManagerCompat.from(context).notify(notifyId, notification)
            true
        }.getOrDefault(false)

        if (notified) {
            ReminderScheduler.clearMissedNotification(context, reminderId)
            if (reminderId > 0L) {
                runCatching {
                    val repo = (context.applicationContext as? ReetApp)?.reminderRepository
                        ?: ReminderRepository(ReetDatabase(context))
                    repo.markFired(reminderId)
                }
            }
        } else {
            handleBlockedNotification(context, reminderId, title, "notify_failed")
        }
    }

    private fun handleBlockedNotification(
        context: Context,
        reminderId: Long,
        title: String,
        reason: String,
    ) {
        Log.w(TAG, "Reminder $reminderId ('$title') could not notify ($reason); keeping unfired.")
        GuardianLog.warning(
            component = GuardianComponent.BACKGROUND,
            message = "Reminder notification blocked ($reason)",
            detail = "reminderId=$reminderId",
        )
        ReminderScheduler.recordMissedNotification(context, reminderId, title)
    }

    private fun ensureChannelAndCheckEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        var channel = manager.getNotificationChannel(CHANNEL_ID)
        if (channel == null) {
            channel = NotificationChannel(
                CHANNEL_ID,
                "Reminders",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Scheduled voice and chat reminders from Reetu2.0."
            }
            manager.createNotificationChannel(channel)
            channel = manager.getNotificationChannel(CHANNEL_ID)
        }
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    companion object {
        private const val TAG = "ReminderReceiver"
        const val ACTION_TRIGGER_REMINDER = "com.reet.reetu2.ACTION_TRIGGER_REMINDER"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_REMINDER_TITLE = "reminder_title"
        internal const val CHANNEL_ID = "reet_reminders"
        private const val NOTIFICATION_BASE_ID = 2000
    }
}

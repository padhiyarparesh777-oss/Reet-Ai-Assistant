package com.reet.reetu2.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.reet.reetu2.MainActivity
import com.reet.reetu2.R
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog

/**
 * Optional "reply ready" notification, used only while the app is in the
 * background and only when the user has enabled notifications and granted the
 * runtime permission.
 */
object Notifier {

    private const val CHANNEL_ID = "reet_replies"
    private const val NOTIFICATION_ID = 1001

    fun replyReady(
        context: Context,
        conversationTitle: String,
        reply: String,
        conversationId: Long = -1L,
    ) {
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            return
        }
        if (!hasPermission(context)) return
        ensureChannel(context)

        val preview = reply
            .replace(Regex("```[\\s\\S]*?```"), " code block ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(180)
            .ifBlank { "Your reply is ready." }

        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (conversationId > 0L) {
                putExtra(MainActivity.EXTRA_OPEN_CONVERSATION_ID, conversationId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reet)
            .setContentTitle(conversationTitle.ifBlank { "Reetu2.0" })
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        // Inline runtime-permission check so Android Lint can verify the guard, plus
        // explicit SecurityException handling if permission is revoked between check and call.
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            GuardianLog.warning(
                component = GuardianComponent.NOTIFICATION,
                message = "Reply notification blocked by SecurityException",
                throwable = e,
            )
        } catch (e: RuntimeException) {
            GuardianLog.warning(
                component = GuardianComponent.NOTIFICATION,
                message = "Reply notification blocked by system",
                throwable = e,
            )
        }
    }

    private fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Reply notifications",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Shown when a reply finishes while Reetu2.0 is in the background."
            },
        )
    }
}

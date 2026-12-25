package com.reet.reetu2.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Reschedules unfired SQLite reminders after reboot, app upgrade, clock change,
 * or timezone change.
 */
class ReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in HANDLED_ACTIONS) return
        val appContext = context.applicationContext ?: context
        val pendingResult = runCatching { goAsync() }.getOrNull()
        if (pendingResult != null) {
            Thread {
                try {
                    runCatching { ReminderScheduler.reschedulePending(appContext) }
                } finally {
                    runCatching { pendingResult.finish() }
                }
            }.start()
        } else {
            runCatching { ReminderScheduler.reschedulePending(appContext) }
        }
    }

    companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}

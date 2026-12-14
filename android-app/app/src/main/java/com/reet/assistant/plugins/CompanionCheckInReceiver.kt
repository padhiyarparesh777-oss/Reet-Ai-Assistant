package com.reet.assistant.plugins

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.reet.assistant.data.AppPreferences

class CompanionCheckInReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = AppPreferences(context)
        val slotIndex = intent.getIntExtra(CompanionCheckInScheduler.EXTRA_SLOT_INDEX, 0)
        if (!prefs.companionCheckInEnabled) return

        CompanionCheckInScheduler.postCheckInNotification(context, prefs, slotIndex)
        CompanionCheckInScheduler.scheduleSlot(context, prefs, slotIndex)
    }
}

class CompanionBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = AppPreferences(context)
            if (prefs.companionCheckInEnabled) {
                CompanionCheckInScheduler.rescheduleAll(context, prefs)
            }
            ReminderScheduler.rescheduleAll(context)
        }
    }
}

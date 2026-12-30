package com.reet.reetu2.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.settings.SettingsRepository
import kotlinx.coroutines.runBlocking

/**
 * Reschedules unfired SQLite reminders after reboot, app upgrade, clock change,
 * or timezone change, and optionally restarts the floating companion after boot/upgrade.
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
                    if (action in BOOT_LAUNCH_ACTIONS) {
                        maybeStartFloatingPetOnBoot(appContext)
                    }
                } finally {
                    runCatching { pendingResult.finish() }
                }
            }.start()
        } else {
            runCatching { ReminderScheduler.reschedulePending(appContext) }
            if (action in BOOT_LAUNCH_ACTIONS) {
                maybeStartFloatingPetOnBoot(appContext)
            }
        }
    }

    private fun maybeStartFloatingPetOnBoot(appContext: Context) {
        runCatching {
            val settings = runBlocking { SettingsRepository(appContext).current() }
            if (settings.startOnBoot &&
                settings.floatingPetEnabled &&
                Settings.canDrawOverlays(appContext)
            ) {
                ReetFloatingPetService.startFromBoot(appContext)
            }
        }
    }

    companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )

        val BOOT_LAUNCH_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}

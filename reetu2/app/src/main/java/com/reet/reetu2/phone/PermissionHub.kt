package com.reet.reetu2.phone

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.reet.reetu2.vision.ScreenVisionBus

data class PermissionSnapshot(
    val accessibilityOn: Boolean = false,
    val deviceAdminOn: Boolean = false,
    val overlayGranted: Boolean = false,
    val writeSettingsGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val dndAccessGranted: Boolean = false,
    val usageStatsGranted: Boolean = false,
    val allFilesGranted: Boolean = false,
    val micGranted: Boolean = false,
    val cameraGranted: Boolean = false,
    val contactsGranted: Boolean = false,
    val contactsWriteGranted: Boolean = false,
    val calendarGranted: Boolean = false,
    val calendarWriteGranted: Boolean = false,
    val notificationListenerGranted: Boolean = false,
    val callPhoneGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val bluetoothGranted: Boolean = false,
    val mediaGranted: Boolean = false,
    val locationGranted: Boolean = false,
    val activeInputMethodLabel: String = "",
    val exactAlarmGranted: Boolean = false,
    val screenVisionActive: Boolean = false,
    val defaultAssistantGranted: Boolean = false,
) {
    val allStates: List<Boolean>
        get() = listOf(
            accessibilityOn,
            deviceAdminOn,
            overlayGranted,
            writeSettingsGranted,
            batteryUnrestricted,
            dndAccessGranted,
            usageStatsGranted,
            allFilesGranted,
            micGranted,
            cameraGranted,
            contactsGranted,
            contactsWriteGranted,
            calendarGranted,
            calendarWriteGranted,
            notificationListenerGranted,
            callPhoneGranted,
            notificationsGranted,
            bluetoothGranted,
            mediaGranted,
            locationGranted,
            exactAlarmGranted,
        )

    val grantedCount: Int get() = allStates.count { it }
    val totalCount: Int get() = allStates.size
}

/**
 * Queries real Android system/runtime permission states and creates sanctioned
 * Android Settings intents for user-controlled activation.
 */
object PermissionHub {

    fun snapshot(context: Context): PermissionSnapshot {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val selectedIme = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD,
        ).orEmpty()
        val imeLabel = imm.enabledInputMethodList.firstOrNull { it.id == selectedIme }
            ?.loadLabel(context.packageManager)
            ?.toString()
            ?: if (selectedIme.contains("latin", ignoreCase = true) || selectedIme.contains("gboard", ignoreCase = true)) {
                "Gboard"
            } else {
                selectedIme.substringAfterLast('/').ifBlank { "System keyboard" }
            }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exactAlarm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmMgr.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }

        return PermissionSnapshot(
            accessibilityOn = ReetAccessibilityService.isEnabled() || isAccessibilitySettingOn(context),
            deviceAdminOn = ReetDeviceAdminReceiver.isAdminActive(context),
            overlayGranted = Settings.canDrawOverlays(context),
            writeSettingsGranted = Settings.System.canWrite(context),
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(context.packageName),
            dndAccessGranted = nm.isNotificationPolicyAccessGranted,
            usageStatsGranted = isUsageAccessGranted(context),
            allFilesGranted = Environment.isExternalStorageManager(),
            micGranted = hasPermission(context, Manifest.permission.RECORD_AUDIO),
            cameraGranted = hasPermission(context, Manifest.permission.CAMERA),
            contactsGranted = hasPermission(context, Manifest.permission.READ_CONTACTS),
            contactsWriteGranted = hasPermission(context, Manifest.permission.WRITE_CONTACTS),
            calendarGranted = hasPermission(context, Manifest.permission.READ_CALENDAR),
            calendarWriteGranted = hasPermission(context, Manifest.permission.WRITE_CALENDAR),
            notificationListenerGranted = MediaSessionBridge.isListenerEnabled(context),
            callPhoneGranted = hasPermission(context, Manifest.permission.CALL_PHONE),
            notificationsGranted = hasPermission(context, Manifest.permission.POST_NOTIFICATIONS),
            bluetoothGranted = hasPermission(context, Manifest.permission.BLUETOOTH_CONNECT),
            mediaGranted = hasPermission(context, Manifest.permission.READ_MEDIA_IMAGES) &&
                hasPermission(context, Manifest.permission.READ_MEDIA_AUDIO),
            locationGranted = hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION),
            activeInputMethodLabel = imeLabel,
            exactAlarmGranted = exactAlarm,
            screenVisionActive = ScreenVisionBus.state.value.isSharingActive,
            defaultAssistantGranted = isDefaultAssistant(context),
        )
    }

    fun isDefaultAssistant(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            val held = runCatching {
                rm != null &&
                    rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
                    rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
            }.getOrDefault(false)
            if (held) return true
        }
        val assistSetting = runCatching {
            Settings.Secure.getString(context.contentResolver, "assistant")
        }.getOrNull().orEmpty()
        val voiceService = runCatching {
            Settings.Secure.getString(context.contentResolver, "voice_interaction_service")
        }.getOrNull().orEmpty()
        val prefix = "${context.packageName}/"
        return assistSetting.startsWith(prefix) || voiceService.startsWith(prefix)
    }

    fun createDefaultAssistantIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null &&
                rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
                !rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
            ) {
                return runCatching { rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT) }.getOrNull()
            }
        }
        return null
    }

    fun openAssistantSettings(context: Context) {
        val candidates = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
        )
        for (candidate in candidates) {
            if (runCatching { launch(context, candidate); true }.getOrDefault(false)) return
        }
        openAppDetailsSettings(context)
    }

    private fun isUsageAccessGranted(context: Context): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun isAccessibilitySettingOn(context: Context): Boolean {
        val enabled = Settings.Secure.getInt(
            context.contentResolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            0,
        )
        if (enabled != 1) return false
        val expected = ComponentName(context, ReetAccessibilityService::class.java).flattenToString()
        val services = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        return services.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun openAccessibilitySettings(context: Context) {
        launch(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openOverlaySettings(context: Context) {
        launch(
            context,
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
        )
    }

    fun openWriteSettings(context: Context) {
        launch(
            context,
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")),
        )
    }

    fun openNotificationListenerSettings(context: Context) {
        launch(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openKeyboardSettings(context: Context) {
        launch(context, Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )
        runCatching { launch(context, intent) }
            .onFailure { launch(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }

    fun openDndSettings(context: Context) {
        runCatching { launch(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
    }

    fun openUsageAccessSettings(context: Context) {
        runCatching {
            launch(
                context,
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                },
            )
        }.onFailure {
            runCatching { launch(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        }
    }

    fun openAllFilesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        runCatching { launch(context, intent) }
            .onFailure { launch(context, Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }

    fun openAppDetailsSettings(context: Context) {
        runCatching {
            launch(
                context,
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
            )
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { launch(context, intent) }
                .onFailure { openAppDetailsSettings(context) }
        } else {
            openAppDetailsSettings(context)
        }
    }

    private fun launch(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

package com.reet.ai.phone

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat

data class PermissionSnapshot(
    val accessibilityOn: Boolean = false,
    val deviceAdminOn: Boolean = false,
    val overlayGranted: Boolean = false,
    val writeSettingsGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val micGranted: Boolean = false,
    val cameraGranted: Boolean = false,
    val contactsGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val activeInputMethodLabel: String = "",
)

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

        return PermissionSnapshot(
            accessibilityOn = ReetAccessibilityService.isEnabled() || isAccessibilitySettingOn(context),
            deviceAdminOn = ReetDeviceAdminReceiver.isAdminActive(context),
            overlayGranted = Settings.canDrawOverlays(context),
            writeSettingsGranted = Settings.System.canWrite(context),
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(context.packageName),
            micGranted = hasPermission(context, Manifest.permission.RECORD_AUDIO),
            cameraGranted = hasPermission(context, Manifest.permission.CAMERA),
            contactsGranted = hasPermission(context, Manifest.permission.READ_CONTACTS),
            notificationsGranted = hasPermission(context, Manifest.permission.POST_NOTIFICATIONS),
            activeInputMethodLabel = imeLabel,
        )
    }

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

    fun openAppDetailsSettings(context: Context) {
        launch(
            context,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
        )
    }

    private fun launch(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

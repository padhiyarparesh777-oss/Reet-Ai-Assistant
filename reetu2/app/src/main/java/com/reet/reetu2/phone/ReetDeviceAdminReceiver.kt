package com.reet.reetu2.phone

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Official Android Device Admin receiver enabling instant lock-screen control
 * when explicitly activated by the user in Android System Settings.
 */
class ReetDeviceAdminReceiver : DeviceAdminReceiver() {

    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, ReetDeviceAdminReceiver::class.java)

        fun isAdminActive(context: Context): Boolean {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            return dpm.isAdminActive(componentName(context))
        }

        fun requestActivationIntent(context: Context): Intent =
            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName(context))
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Allows Reetu2.0 to lock your phone screen when you command it.",
                )
            }

        fun deactivate(context: Context): Boolean {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val admin = componentName(context)
            if (!dpm.isAdminActive(admin)) return false
            dpm.removeActiveAdmin(admin)
            return true
        }

        fun lockScreen(context: Context): String {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (dpm.isAdminActive(componentName(context))) {
                dpm.lockNow()
                return "Locked the phone screen via Device Admin."
            }
            if (ReetAccessibilityService.isEnabled()) {
                return ReetAccessibilityService.performGlobal("lock_screen")
            }
            return "Enable Device Admin or Accessibility Service in Settings → Permissions, System & Data → Permissions & System Access to lock the screen."
        }
    }
}

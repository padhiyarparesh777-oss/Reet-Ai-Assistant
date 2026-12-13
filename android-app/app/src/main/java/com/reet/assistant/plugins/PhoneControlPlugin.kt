package com.reet.assistant.plugins

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import java.net.URLEncoder

object PhoneControlPlugin {
    private val APP_PACKAGES = mapOf(
        "instagram" to "com.instagram.android",
        "whatsapp" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "chrome" to "com.android.chrome",
        "spotify" to "com.spotify.music",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
    )

    fun openApp(context: Context, appName: String): String {
        val key = appName.trim().lowercase()
        return when {
            key.contains("setting") -> {
                startSafeActivity(context, Intent(Settings.ACTION_SETTINGS))
                "Opened Android Settings."
            }
            key.contains("camera") -> {
                startSafeActivity(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                "Opened Camera."
            }
            else -> {
                val pkg = APP_PACKAGES.entries.firstOrNull { key.contains(it.key) }?.value
                if (pkg != null) {
                    val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                    if (launch != null) {
                        startSafeActivity(context, launch)
                        "Opened $appName."
                    } else {
                        "App '$appName' ($pkg) is not installed on this device."
                    }
                } else {
                    "Unsupported app name '$appName'. Supported shortcuts: Instagram, WhatsApp, YouTube, Chrome, Spotify, Gmail, Maps, Camera, Settings."
                }
            }
        }
    }

    fun toggleFlashlight(context: Context, enabled: Boolean): String {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "No flashlight hardware found on this device."

        manager.setTorchMode(cameraId, enabled)
        return if (enabled) "Flashlight turned ON." else "Flashlight turned OFF."
    }

    fun setAlarm(context: Context, hour: Int, minutes: Int, message: String): String {
        val safeHour = hour.coerceIn(0, 23)
        val safeMin = minutes.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, safeHour)
            putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
            putExtra(AlarmClock.EXTRA_MESSAGE, message.ifBlank { "Reet Reminder" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        startSafeActivity(context, intent)
        return "Opened alarm setup for %02d:%02d (%s).".format(safeHour, safeMin, message.ifBlank { "Reet Reminder" })
    }

    fun setTimer(context: Context, seconds: Int, message: String): String {
        val safeSeconds = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, message.ifBlank { "Reet Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        startSafeActivity(context, intent)
        return "Opened timer setup for $safeSeconds seconds."
    }

    fun openSettingsPanel(context: Context, panel: String): String {
        val key = panel.trim().lowercase()
        val action = when {
            key.contains("wifi") || key.contains("wi-fi") -> Settings.Panel.ACTION_WIFI
            key.contains("internet") || key.contains("network") -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            key.contains("volume") || key.contains("sound") -> Settings.Panel.ACTION_VOLUME
            key.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        try {
            startSafeActivity(context, Intent(action))
        } catch (_: Exception) {
            startSafeActivity(context, Intent(Settings.ACTION_SETTINGS))
        }
        return "Opened settings panel: $panel."
    }

    fun openDialer(context: Context, phoneNumber: String): String {
        val clean = phoneNumber.replace(Regex("""[^0-9+*#]"""), "")
        require(clean.isNotBlank()) { "Phone number cannot be empty." }
        startSafeActivity(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
        return "Opened phone dialer for $clean."
    }

    fun composeSms(context: Context, phoneNumber: String, message: String): String {
        val clean = phoneNumber.replace(Regex("""[^0-9+]"""), "")
        require(clean.isNotBlank()) { "Phone number cannot be empty." }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
            putExtra("sms_body", message)
        }
        startSafeActivity(context, intent)
        return "Opened SMS composer for $clean."
    }

    fun openUrlOrSearch(context: Context, queryOrUrl: String): String {
        val trimmed = queryOrUrl.trim()
        val targetUrl = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://www.google.com/search?q=" + URLEncoder.encode(trimmed, "UTF-8")
        }
        startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
        return "Opened browser: $targetUrl"
    }

    private fun startSafeActivity(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

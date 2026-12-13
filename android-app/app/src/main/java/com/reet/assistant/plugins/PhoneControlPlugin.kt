package com.reet.assistant.plugins

import android.Manifest
import android.app.ActivityManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.util.Calendar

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

    fun openWhatsAppChat(context: Context, phoneNumber: String, message: String): String {
        val digits = phoneNumber.replace(Regex("""[^0-9]"""), "")
        require(digits.isNotBlank()) { "Phone number is required for WhatsApp chat." }
        val encodedMsg = URLEncoder.encode(message, "UTF-8")
        val url = "https://wa.me/$digits?text=$encodedMsg"
        startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        return "Opened WhatsApp chat for $digits."
    }

    fun findContact(context: Context, nameQuery: String): String {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return "Contacts permission not granted yet. Ask the user to tap 'Grant Contacts' in the Plugins tab."
        }

        val query = nameQuery.trim()
        require(query.isNotEmpty()) { "Contact name query cannot be empty." }

        val matches = linkedSetOf<String>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$query%")

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            selection,
            args,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
        )?.use { cursor ->
            while (cursor.moveToNext() && matches.size < 6) {
                val name = cursor.getString(0)?.trim().orEmpty()
                val number = cursor.getString(1)?.trim().orEmpty()
                if (name.isNotEmpty() && number.isNotEmpty()) {
                    matches.add("$name: $number")
                }
            }
        }

        return if (matches.isEmpty()) {
            "No phone contact found matching '$query'."
        } else {
            "Matching contacts:\n" + matches.joinToString("\n")
        }
    }

    fun getDeviceStatus(context: Context): String {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val actMgr = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actMgr.getMemoryInfo(memInfo)
        val availRamGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeStorageGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        val totalStorageGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)

        val batStr = if (pct >= 0) "$pct% (${if (charging) "Charging" else "Discharging"})" else "Unknown"
        return "Battery: $batStr | Free RAM: %.2f / %.2f GB | Free Storage: %.1f / %.1f GB".format(
            availRamGb,
            totalRamGb,
            freeStorageGb,
            totalStorageGb,
        )
    }

    fun createCalendarEvent(
        context: Context,
        title: String,
        hour: Int,
        minutes: Int,
        daysFromToday: Int,
        description: String,
    ): String {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, daysFromToday.coerceIn(0, 365))
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minutes.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
        }
        val startMillis = cal.timeInMillis
        val endMillis = startMillis + 60 * 60 * 1000L

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.ifBlank { "Reet Reminder" })
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        }
        startSafeActivity(context, intent)
        return "Opened Calendar event creator for '$title'."
    }

    fun readClipboard(context: Context): String {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = manager.primaryClip ?: return "Clipboard is currently empty."
        if (clip.itemCount == 0) return "Clipboard is currently empty."
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
        return if (text.isEmpty()) "Clipboard has no text." else text.take(3000)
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

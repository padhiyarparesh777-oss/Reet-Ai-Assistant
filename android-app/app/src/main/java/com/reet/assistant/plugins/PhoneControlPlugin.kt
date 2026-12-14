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
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.util.Calendar

object PhoneControlPlugin {
    private val APP_ALIASES = mapOf(
        "insta" to "instagram",
        "ig" to "instagram",
        "yt" to "youtube",
        "watsapp" to "whatsapp",
        "whats app" to "whatsapp",
        "gpay" to "google pay",
        "calc" to "calculator",
        "galary" to "gallery",
    )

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
        val rawKey = appName.trim().lowercase()
        val key = APP_ALIASES.entries.firstOrNull { rawKey == it.key || rawKey.contains(it.key) }?.value ?: rawKey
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
                val pm = context.packageManager
                val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolvedApps = pm.queryIntentActivities(launcherIntent, 0)
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                        label to pkg
                    }

                val matched = resolvedApps.firstOrNull { (label, _) ->
                    label.equals(key, ignoreCase = true)
                } ?: resolvedApps.firstOrNull { (label, _) ->
                    label.lowercase().startsWith(key)
                } ?: resolvedApps.firstOrNull { (label, pkg) ->
                    label.contains(key, ignoreCase = true) || pkg.contains(key, ignoreCase = true)
                }

                val targetPkg = matched?.second
                    ?: APP_PACKAGES.entries.firstOrNull { key.contains(it.key) }?.value

                if (targetPkg != null) {
                    val launch = pm.getLaunchIntentForPackage(targetPkg)
                    if (launch != null) {
                        startSafeActivity(context, launch)
                        "Opened ${matched?.first?.ifBlank { appName } ?: appName}."
                    } else {
                        "App '$appName' ($targetPkg) cannot be launched directly."
                    }
                } else {
                    "No installed app found matching '$appName'."
                }
            }
        }
    }

    fun listInstalledApps(context: Context, filter: String = ""): String {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val cleanFilter = filter.trim()
        val names = pm.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { it.loadLabel(pm)?.toString()?.trim()?.takeIf { lbl -> lbl.isNotEmpty() } }
            .distinct()
            .filter { cleanFilter.isEmpty() || it.contains(cleanFilter, ignoreCase = true) }
            .sortedBy { it.lowercase() }

        if (names.isEmpty()) {
            return if (cleanFilter.isEmpty()) "No launchable apps listed." else "No installed app matched '$cleanFilter'."
        }
        return "Installed apps (${names.size}):\n" + names.take(40).joinToString(", ")
    }

    fun controlMedia(context: Context, command: String): String {
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val clean = command.trim().lowercase()
        val keyCode = when {
            clean.contains("next") || clean.contains("skip") || clean.contains("aage") -> KeyEvent.KEYCODE_MEDIA_NEXT
            clean.contains("prev") || clean.contains("piche") || clean.contains("back") -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            clean.contains("stop") -> KeyEvent.KEYCODE_MEDIA_STOP
            clean.contains("pause") -> KeyEvent.KEYCODE_MEDIA_PAUSE
            clean.contains("play") -> KeyEvent.KEYCODE_MEDIA_PLAY
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        audioMgr.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioMgr.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return "Media command sent: ${command.ifBlank { "play/pause" }}."
    }

    fun adjustVolume(
        context: Context,
        streamName: String = "media",
        action: String = "status",
        percent: Int? = null,
    ): String {
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streamType = when {
            streamName.contains("ring", ignoreCase = true) -> AudioManager.STREAM_RING
            streamName.contains("alarm", ignoreCase = true) -> AudioManager.STREAM_ALARM
            streamName.contains("notif", ignoreCase = true) -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val maxVol = audioMgr.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val cleanAction = action.trim().lowercase()

        when {
            percent != null -> {
                val safePct = percent.coerceIn(0, 100)
                val target = ((maxVol * safePct) / 100.0).toInt().coerceIn(0, maxVol)
                audioMgr.setStreamVolume(streamType, target, AudioManager.FLAG_SHOW_UI)
            }
            cleanAction.contains("mute") && !cleanAction.contains("unmute") -> {
                audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            }
            cleanAction.contains("unmute") -> {
                audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
            }
            cleanAction.contains("max") || cleanAction.contains("full") -> {
                audioMgr.setStreamVolume(streamType, maxVol, AudioManager.FLAG_SHOW_UI)
            }
            cleanAction.contains("up") || cleanAction.contains("badha") || cleanAction.contains("increase") -> {
                audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            }
            cleanAction.contains("down") || cleanAction.contains("kam") || cleanAction.contains("decrease") || cleanAction.contains("low") -> {
                audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
        }
        val nowVol = audioMgr.getStreamVolume(streamType)
        val pct = (nowVol * 100) / maxVol
        return "Volume ($streamName): $pct% ($nowVol/$maxVol)."
    }

    fun openYouTubeSearch(context: Context, query: String): String {
        val clean = query.trim()
        require(clean.isNotEmpty()) { "YouTube search query cannot be empty." }
        val url = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(clean, "UTF-8")
        startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        return "Opened YouTube search for '$clean'."
    }

    fun openMapsNavigation(context: Context, destination: String): String {
        val clean = destination.trim()
        require(clean.isNotEmpty()) { "Destination cannot be empty." }
        val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(clean)))
        try {
            startSafeActivity(context, navIntent)
            return "Started Google Maps navigation to '$clean'."
        } catch (_: Exception) {
            val webUrl = "https://www.google.com/maps/search/?api=1&query=" + URLEncoder.encode(clean, "UTF-8")
            startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))
            return "Opened Maps for '$clean'."
        }
    }

    fun openSpotifySearch(context: Context, query: String): String {
        val clean = query.trim()
        require(clean.isNotEmpty()) { "Spotify query cannot be empty." }
        val spIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(clean)))
        try {
            startSafeActivity(context, spIntent)
            return "Opened Spotify search for '$clean'."
        } catch (_: Exception) {
            val webUrl = "https://open.spotify.com/search/" + Uri.encode(clean)
            startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))
            return "Opened Spotify web search for '$clean'."
        }
    }

    fun composeEmail(context: Context, to: String, subject: String, body: String): String {
        val uri = Uri.parse("mailto:${Uri.encode(to.trim())}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        startSafeActivity(context, intent)
        return "Opened email composer${if (to.isNotBlank()) " for $to" else ""}."
    }

    fun toggleFlashlight(context: Context, enabled: Boolean): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return "Camera permission is required to control the flashlight. Please grant Camera permission in app settings."
        }
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "No flashlight hardware found on this device."

            manager.setTorchMode(cameraId, enabled)
            if (enabled) "Flashlight turned ON." else "Flashlight turned OFF."
        } catch (e: SecurityException) {
            "Couldn't control flashlight due to missing camera permission or system restriction: ${e.message ?: "access denied"}."
        } catch (e: Exception) {
            "Couldn't control flashlight: ${e.message ?: "unknown error"}."
        }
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
            key.contains("internet") || key.contains("network") || key.contains("data") -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            key.contains("volume") || key.contains("sound") || key.contains("dnd") -> Settings.Panel.ACTION_VOLUME
            key.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            key.contains("display") || key.contains("bright") -> Settings.ACTION_DISPLAY_SETTINGS
            key.contains("battery") -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            key.contains("location") || key.contains("gps") -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            key.contains("access") -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            key.contains("app") -> Settings.ACTION_APPLICATION_SETTINGS
            key.contains("dev") -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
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

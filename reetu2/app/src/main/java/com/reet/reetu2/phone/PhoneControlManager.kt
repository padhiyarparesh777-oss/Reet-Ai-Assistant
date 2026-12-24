package com.reet.reetu2.phone

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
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
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.core.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale

data class PhoneExecutionResult(
    val tool: String,
    val ok: Boolean,
    val message: String,
    val needsObservation: Boolean = false,
)

/**
 * Executes phone automation, app lifecycle, YouTube direct playback, screen
 * interaction, keyboard input, and system controls via official Android APIs.
 */
object PhoneControlManager {

    private val APP_ALIASES = mapOf(
        "insta" to "instagram",
        "ig" to "instagram",
        "yt" to "youtube",
        "watsapp" to "whatsapp",
        "whats app" to "whatsapp",
        "gpay" to "google pay",
        "gboard" to "gboard",
        "calc" to "calculator",
        "galary" to "gallery",
    )

    private val APP_PACKAGES = mapOf(
        "instagram" to "com.instagram.android",
        "whatsapp" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "youtube music" to "com.google.android.apps.youtube.music",
        "chrome" to "com.android.chrome",
        "spotify" to "com.spotify.music",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "gboard" to "com.google.android.inputmethod.latin",
        "play store" to "com.android.vending",
    )

    private val OBSERVATION_TOOLS = setOf(
        "read_screen",
        "open_app",
        "tap_text",
        "tap_node",
        "tap_xy",
        "tap_region",
        "scroll",
        "swipe",
        "wait",
    )

    suspend fun execute(
        context: Context,
        call: PhoneActionCall,
        settings: AppSettings,
    ): PhoneExecutionResult {
        if (!settings.phoneControlEnabled) {
            return PhoneExecutionResult(
                tool = call.tool,
                ok = false,
                message = "Phone Control is OFF. Turn it on in Settings → Special Features.",
            )
        }

        val args = call.args
        val msg = runCatching {
            when (call.tool) {
                "wait" -> {
                    val ms = (args["ms"]?.toLongOrNull() ?: 700L).coerceIn(100L, 5000L)
                    delay(ms)
                    "Waited ${ms}ms."
                }
                "done" -> args["summary"].orEmpty().ifBlank { "Done." }
                "open_app" -> openApp(context, args["app"] ?: args["name"].orEmpty())
                "close_app" -> closeApp(context, args["app"] ?: args["name"].orEmpty())
                "list_apps" -> listInstalledApps(context, args["filter"].orEmpty())
                "play_youtube" -> playYouTubeDirect(
                    context = context,
                    query = args["query"] ?: args["song"].orEmpty(),
                    autoTapWithAccessibility = settings.youtubeAutoPlay,
                )
                "play_spotify" -> openSpotifySearch(context, args["query"].orEmpty())
                "read_screen" -> ReetAccessibilityService.readCurrentScreen()
                "tap_text" -> ReetAccessibilityService.clickByText(args["text"] ?: args["label"].orEmpty())
                "tap_node" -> ReetAccessibilityService.tapNodeByIndex(args["index"]?.toIntOrNull() ?: -1)
                "tap_xy" -> ReetAccessibilityService.tapCoordinates(
                    args["x"]?.toFloatOrNull() ?: 540f,
                    args["y"]?.toFloatOrNull() ?: 960f,
                )
                "tap_region" -> ReetAccessibilityService.tapRegion(args["region"].orEmpty())
                "swipe" -> {
                    val dir = args["direction"].orEmpty()
                    if (dir.isNotBlank()) {
                        ReetAccessibilityService.swipeDirection(dir)
                    } else {
                        ReetAccessibilityService.swipeGesture(
                            args["x1"]?.toFloatOrNull() ?: 540f,
                            args["y1"]?.toFloatOrNull() ?: 1400f,
                            args["x2"]?.toFloatOrNull() ?: 540f,
                            args["y2"]?.toFloatOrNull() ?: 500f,
                        )
                    }
                }
                "scroll" -> ReetAccessibilityService.scrollScreen(args["direction"] ?: "down")
                "type_text" -> ReetAccessibilityService.typeIntoActiveField(
                    text = args["text"].orEmpty(),
                    submitAfter = args["submit"]?.equals("true", ignoreCase = true) == true,
                )
                "press_send" -> ReetAccessibilityService.pressSendOrEnter()
                "global_action" -> ReetAccessibilityService.performGlobal(args["action"] ?: "back")
                "lock_device" -> ReetDeviceAdminReceiver.lockScreen(context)
                "toggle_flashlight" -> toggleFlashlight(
                    context,
                    args["enabled"]?.equals("false", ignoreCase = true) != true,
                )
                "set_volume" -> adjustVolume(
                    context = context,
                    streamName = args["stream"] ?: "media",
                    action = args["action"] ?: "status",
                    percent = args["percent"]?.toIntOrNull(),
                )
                "set_brightness" -> adjustBrightness(
                    context = context,
                    percent = args["percent"]?.toIntOrNull() ?: 60,
                )
                "media_control" -> controlMedia(context, args["command"] ?: "play_pause")
                "open_settings" -> openSettingsPanel(context, args["panel"] ?: "settings")
                "set_alarm" -> setAlarm(
                    context = context,
                    hour = args["hour"]?.toIntOrNull() ?: 7,
                    minutes = args["minute"]?.toIntOrNull() ?: 0,
                    message = args["message"].orEmpty(),
                )
                "set_timer" -> setTimer(
                    context = context,
                    seconds = args["seconds"]?.toIntOrNull() ?: 60,
                    message = args["message"].orEmpty(),
                )
                "create_calendar_event" -> createCalendarEvent(
                    context = context,
                    title = args["title"].orEmpty(),
                    hour = args["hour"]?.toIntOrNull() ?: 10,
                    minutes = args["minute"]?.toIntOrNull() ?: 0,
                    daysFromToday = args["days_from_today"]?.toIntOrNull() ?: 0,
                    description = args["description"].orEmpty(),
                )
                "dial_number" -> openDialer(context, args["phone"].orEmpty())
                "call_number" -> callNumber(context, args["phone"].orEmpty())
                "set_dnd" -> setDoNotDisturb(
                    context = context,
                    enabled = args["enabled"]?.equals("false", ignoreCase = true) != true,
                )
                "compose_sms" -> composeSms(context, args["phone"].orEmpty(), args["message"].orEmpty())
                "open_whatsapp" -> openWhatsAppChat(context, args["phone"].orEmpty(), args["message"].orEmpty())
                "find_contact" -> findContact(context, args["name"].orEmpty())
                "read_clipboard" -> readClipboard(context)
                "device_status" -> getDeviceStatus(context)
                "open_url" -> openUrlOrSearch(context, args["url"] ?: args["query"].orEmpty())
                else -> "Unknown phone action '${call.tool}'."
            }
        }.getOrElse { error ->
            "Action '${call.tool}' failed: ${error.message ?: "unknown error"}"
        }

        val failed = isFailureMessage(msg)
        return PhoneExecutionResult(
            tool = call.tool,
            ok = !failed,
            message = msg,
            needsObservation = !failed && call.tool in OBSERVATION_TOOLS,
        )
    }

    fun openApp(context: Context, appName: String): String {
        val rawKey = appName.trim().lowercase(Locale.ROOT)
        if (rawKey.isEmpty()) return "Specify which app to open."
        val key = APP_ALIASES.entries.firstOrNull { rawKey == it.key || rawKey.contains(it.key) }?.value ?: rawKey
        return when {
            key == "settings" || key.contains("phone setting") -> {
                startSafeActivity(context, Intent(Settings.ACTION_SETTINGS))
                "Opened Android Settings."
            }
            key.contains("camera") -> {
                startSafeActivity(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                "Opened Camera."
            }
            else -> {
                val (label, targetPkg) = resolvePackageForName(context, key)
                if (targetPkg != null) {
                    val launch = context.packageManager.getLaunchIntentForPackage(targetPkg)
                    if (launch != null) {
                        startSafeActivity(context, launch)
                        "Opened ${label.ifBlank { appName }}."
                    } else {
                        "App '$appName' ($targetPkg) cannot be launched directly."
                    }
                } else {
                    "No installed app found matching '$appName'."
                }
            }
        }
    }

    suspend fun closeApp(context: Context, appName: String): String {
        val target = appName.trim()
        val isCurrent = target.isBlank() ||
            target.lowercase(Locale.ROOT) in setOf("app", "current", "current app", "this", "screen")

        if (!isCurrent) {
            val (label, pkg) = resolvePackageForName(context, target.lowercase(Locale.ROOT))
            if (pkg != null && pkg != context.packageName) {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                @Suppress("DEPRECATION")
                am.killBackgroundProcesses(pkg)
                if (ReetAccessibilityService.isEnabled()) {
                    ReetAccessibilityService.performGlobal("home")
                }
                return "Sent background close for ${label.ifBlank { target }} ($pkg) and returned home."
            }
        }

        if (!ReetAccessibilityService.isEnabled()) {
            return "Accessibility Service is OFF. Enable 'Reetu2.0 Phone Assistant' in Special Features → Permissions to close foreground apps via Recents."
        }
        ReetAccessibilityService.performGlobal("recents")
        delay(450L)
        val dismissed = ReetAccessibilityService.dismissRecentsCard()
        delay(250L)
        ReetAccessibilityService.performGlobal("home")
        return dismissed
    }

    /**
     * Resolves the top YouTube watch URL directly on IO so YouTube starts
     * playing the song immediately instead of stopping at search results.
     */
    suspend fun playYouTubeDirect(
        context: Context,
        query: String,
        autoTapWithAccessibility: Boolean,
    ): String {
        val clean = query.trim()
        if (clean.isEmpty()) return "Specify a song or video name for YouTube."

        val videoId = withContext(Dispatchers.IO) { fetchTopYouTubeVideoId(clean) }
        if (videoId != null) {
            val watchUri = Uri.parse("https://www.youtube.com/watch?v=$videoId")
            val intent = Intent(Intent.ACTION_VIEW, watchUri).apply {
                setPackage("com.google.android.youtube")
            }
            val openedInApp = runCatching {
                startSafeActivity(context, intent)
                true
            }.getOrDefault(false)
            if (!openedInApp) {
                startSafeActivity(context, Intent(Intent.ACTION_VIEW, watchUri))
            }
            return "Playing '$clean' on YouTube."
        }

        val searchUri = Uri.parse(
            "https://www.youtube.com/results?search_query=" + URLEncoder.encode(clean, "UTF-8"),
        )
        startSafeActivity(context, Intent(Intent.ACTION_VIEW, searchUri))
        if (autoTapWithAccessibility && ReetAccessibilityService.isEnabled()) {
            delay(1700L)
            val tapOutcome = ReetAccessibilityService.clickFirstYouTubeResult()
            return "Opened YouTube for '$clean'. $tapOutcome"
        }
        return "Opened YouTube search for '$clean'."
    }

    fun openSpotifySearch(context: Context, query: String): String {
        val clean = query.trim()
        if (clean.isEmpty()) return "Specify what to play on Spotify."
        val spIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(clean)))
        return try {
            startSafeActivity(context, spIntent)
            "Opened Spotify for '$clean'."
        } catch (_: Exception) {
            val webUrl = "https://open.spotify.com/search/" + Uri.encode(clean)
            startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))
            "Opened Spotify web for '$clean'."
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
            .sortedBy { it.lowercase(Locale.ROOT) }
        return if (names.isEmpty()) {
            if (cleanFilter.isEmpty()) "No launchable apps found." else "No app matched '$cleanFilter'."
        } else {
            "Installed apps (${names.size}): " + names.take(40).joinToString(", ")
        }
    }

    fun controlMedia(context: Context, command: String): String {
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val clean = command.trim().lowercase(Locale.ROOT)
        val keyCode = when {
            clean.contains("next") || clean.contains("skip") -> KeyEvent.KEYCODE_MEDIA_NEXT
            clean.contains("prev") || clean.contains("back") -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            clean.contains("stop") -> KeyEvent.KEYCODE_MEDIA_STOP
            clean.contains("pause") -> KeyEvent.KEYCODE_MEDIA_PAUSE
            clean.contains("play") -> KeyEvent.KEYCODE_MEDIA_PLAY
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        audioMgr.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioMgr.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return "Sent media command: ${command.ifBlank { "play/pause" }}."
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
        val cleanAction = action.trim().lowercase(Locale.ROOT)
        when {
            percent != null -> {
                val target = ((maxVol * percent.coerceIn(0, 100)) / 100.0).toInt().coerceIn(0, maxVol)
                audioMgr.setStreamVolume(streamType, target, AudioManager.FLAG_SHOW_UI)
            }
            cleanAction.contains("mute") && !cleanAction.contains("unmute") ->
                audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            cleanAction.contains("unmute") ->
                audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
            cleanAction.contains("max") || cleanAction.contains("full") ->
                audioMgr.setStreamVolume(streamType, maxVol, AudioManager.FLAG_SHOW_UI)
            cleanAction.contains("up") || cleanAction.contains("badha") || cleanAction.contains("increase") ->
                audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            cleanAction.contains("down") || cleanAction.contains("kam") || cleanAction.contains("decrease") ->
                audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        }
        val nowVol = audioMgr.getStreamVolume(streamType)
        val pct = (nowVol * 100) / maxVol
        return "Volume ($streamName): $pct% ($nowVol/$maxVol)."
    }

    fun adjustBrightness(context: Context, percent: Int): String {
        if (!Settings.System.canWrite(context)) {
            PermissionHub.openWriteSettings(context)
            return "Opened Modify System Settings. Allow Reetu2.0 to change screen brightness."
        }
        val clampedPct = percent.coerceIn(5, 100)
        val value = (clampedPct * 255) / 100
        Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
        )
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        return "Screen brightness set to $clampedPct%."
    }

    fun toggleFlashlight(context: Context, enabled: Boolean): String {
        if (!PermissionHub.hasPermission(context, Manifest.permission.CAMERA)) {
            return "Camera permission is required for flashlight. Grant it in Settings → Special Features → Permissions."
        }
        return runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "No flashlight hardware found."
            manager.setTorchMode(cameraId, enabled)
            if (enabled) "Flashlight turned ON." else "Flashlight turned OFF."
        }.getOrElse { error ->
            "Could not control flashlight: ${error.message ?: "system restriction"}."
        }
    }

    fun openSettingsPanel(context: Context, panel: String): String {
        val key = panel.trim().lowercase(Locale.ROOT)
        val action = when {
            key.contains("wifi") || key.contains("wi-fi") -> Settings.Panel.ACTION_WIFI
            key.contains("internet") || key.contains("network") || key.contains("data") -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            key.contains("volume") || key.contains("sound") -> Settings.Panel.ACTION_VOLUME
            key.contains("dnd") || key.contains("disturb") -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            key.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            key.contains("display") || key.contains("bright") -> Settings.ACTION_DISPLAY_SETTINGS
            key.contains("battery") -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            key.contains("location") || key.contains("gps") -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            key.contains("access") -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            key.contains("keyboard") || key.contains("gboard") || key.contains("input") -> Settings.ACTION_INPUT_METHOD_SETTINGS
            key.contains("notif") -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            key.contains("admin") -> Settings.ACTION_SECURITY_SETTINGS
            key.contains("app") -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        runCatching { startSafeActivity(context, Intent(action)) }
            .onFailure { startSafeActivity(context, Intent(Settings.ACTION_SETTINGS)) }
        return "Opened settings panel: $panel."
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
        return "Opened alarm for %02d:%02d.".format(safeHour, safeMin)
    }

    fun setTimer(context: Context, seconds: Int, message: String): String {
        val safeSeconds = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, message.ifBlank { "Reet Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        startSafeActivity(context, intent)
        return "Opened timer for $safeSeconds seconds."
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
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.ifBlank { "Reet Event" })
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + 60 * 60 * 1000L)
        }
        startSafeActivity(context, intent)
        return "Opened Calendar event for '${title.ifBlank { "Reet Event" }}'."
    }

    fun openDialer(context: Context, phoneNumber: String): String {
        val clean = phoneNumber.replace(Regex("""[^0-9+*#]"""), "")
        if (clean.isBlank()) return "Specify a phone number to dial."
        startSafeActivity(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
        return "Opened dialer for $clean."
    }

    fun callNumber(context: Context, phoneNumber: String): String {
        val clean = phoneNumber.replace(Regex("""[^0-9+*#]"""), "")
        if (clean.isBlank()) return "Specify a phone number to call."
        return if (PermissionHub.hasPermission(context, Manifest.permission.CALL_PHONE)) {
            startSafeActivity(context, Intent(Intent.ACTION_CALL, Uri.parse("tel:$clean")))
            "Calling $clean directly."
        } else {
            startSafeActivity(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
            "Opened dialer for $clean (grant Phone Call permission for direct call)."
        }
    }

    fun setDoNotDisturb(context: Context, enabled: Boolean): String {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            runCatching { startSafeActivity(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
            return "Do Not Disturb permission is required. Please enable access for Reetu2.0."
        }
        nm.setInterruptionFilter(
            if (enabled) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL,
        )
        return if (enabled) "Do Not Disturb turned ON." else "Do Not Disturb turned OFF."
    }

    fun composeSms(context: Context, phoneNumber: String, message: String): String {
        val clean = phoneNumber.replace(Regex("""[^0-9+]"""), "")
        if (clean.isBlank()) return "Specify a phone number for SMS."
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
            putExtra("sms_body", message)
        }
        startSafeActivity(context, intent)
        return "Opened SMS composer for $clean."
    }

    fun openWhatsAppChat(context: Context, phoneNumber: String, message: String): String {
        val digits = phoneNumber.replace(Regex("""[^0-9]"""), "")
        if (digits.isBlank()) {
            return openApp(context, "whatsapp")
        }
        val url = "https://wa.me/$digits?text=" + URLEncoder.encode(message, "UTF-8")
        startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        return "Opened WhatsApp chat for $digits."
    }

    fun findContact(context: Context, nameQuery: String): String {
        if (!PermissionHub.hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            return "Contacts permission is required. Grant it in Settings → Special Features → Permissions."
        }
        val query = nameQuery.trim()
        if (query.isEmpty()) return "Specify a contact name."
        val matches = linkedSetOf<String>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$query%"),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
        )?.use { cursor ->
            while (cursor.moveToNext() && matches.size < 6) {
                val name = cursor.getString(0)?.trim().orEmpty()
                val num = cursor.getString(1)?.trim().orEmpty()
                if (name.isNotEmpty() && num.isNotEmpty()) matches.add("$name: $num")
            }
        }
        return if (matches.isEmpty()) "No contact matched '$query'." else matches.joinToString("\n")
    }

    fun readClipboard(context: Context): String {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = manager.primaryClip ?: return "Clipboard is empty."
        if (clip.itemCount == 0) return "Clipboard is empty."
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
        return if (text.isEmpty()) "Clipboard has no text." else text.take(2500)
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

    fun openUrlOrSearch(context: Context, queryOrUrl: String): String {
        val trimmed = queryOrUrl.trim()
        val url = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://www.google.com/search?q=" + URLEncoder.encode(trimmed, "UTF-8")
        }
        startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        return "Opened $url"
    }

    private fun resolvePackageForName(context: Context, key: String): Pair<String, String?> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = pm.queryIntentActivities(launcherIntent, 0).mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            label to pkg
        }
        val exact = resolved.firstOrNull { (label, _) -> label.equals(key, ignoreCase = true) }
            ?: resolved.firstOrNull { (label, _) -> label.lowercase(Locale.ROOT).startsWith(key) }
            ?: resolved.firstOrNull { (label, pkg) ->
                label.contains(key, ignoreCase = true) || pkg.contains(key, ignoreCase = true)
            }
        if (exact != null) return exact
        val fallbackPkg = APP_PACKAGES.entries.firstOrNull { key.contains(it.key) }?.value
        return (key to fallbackPkg)
    }

    private fun fetchTopYouTubeVideoId(query: String): String? = runCatching {
        val searchUrl = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(query, "UTF-8")
        val conn = (URL(searchUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4000
            readTimeout = 6000
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            Regex(""""videoRenderer"\s*:\s*\{\s*"videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
                .find(html)?.groupValues?.getOrNull(1)
                ?: Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
                    .find(html)?.groupValues?.getOrNull(1)
                ?: Regex("""watch\?v=([A-Za-z0-9_-]{11})""")
                    .find(html)?.groupValues?.getOrNull(1)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun isFailureMessage(msg: String): Boolean {
        val trimmed = msg.trim()
        if (trimmed.isEmpty()) return true
        val exactPrefixes = listOf(
            "Accessibility Service is OFF",
            "Phone Control is OFF",
            "Unknown phone action",
            "Action '",
            "No installed app",
            "No readable",
            "No visible",
            "No active",
            "No UI element",
            "No flashlight",
            "No contact",
            "No launchable",
            "No Send button",
            "Could not",
            "Specify ",
            "Enable Device Admin",
            "System declined",
            "Swipe gesture failed",
            "Screen touch gesture failed",
            "Opened Modify System Settings",
        )
        return exactPrefixes.any { trimmed.startsWith(it, ignoreCase = false) } ||
            trimmed.contains("permission is required", ignoreCase = true)
    }

    private fun startSafeActivity(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

package com.reet.reetu2.phone

import android.Manifest
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.data.MemoryRepository
import com.reet.reetu2.data.NotesRepository
import com.reet.reetu2.data.ReetDatabase
import com.reet.reetu2.data.ReminderRepository
import com.reet.reetu2.data.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class PhoneExecutionResult(
    val tool: String,
    val ok: Boolean,
    val message: String,
    val needsObservation: Boolean = false,
    val title: String = ToolCatalog.titleFor(tool),
    val guided: Boolean = false,
    val missingPermission: String? = null,
)

private data class ToolOutcome(
    val ok: Boolean,
    val message: String,
    val guided: Boolean = false,
    val missingPermission: String? = null,
)

private class BackgroundLaunchBlockedException : RuntimeException()

/**
 * Executes phone automation, system settings, contacts, notes, reminders,
 * local memory, and guided Quick Settings flows via sanctioned Android APIs.
 *
 * Heavy blocking work (PackageManager, Contacts, StatFs, Settings, SQLite, network)
 * runs on [Dispatchers.IO], while Activity launches and Clipboard access stay on the caller (Main).
 */
object PhoneControlManager {

    val SUPPORTED_TOOLS: Set<String> = setOf(
        "wait",
        "done",
        "open_app",
        "close_app",
        "list_apps",
        "play_youtube",
        "play_spotify",
        "read_screen",
        "tap_text",
        "tap_node",
        "tap_xy",
        "tap_region",
        "long_press",
        "swipe",
        "scroll",
        "type_text",
        "press_send",
        "global_action",
        "lock_device",
        "toggle_flashlight",
        "set_volume",
        "set_brightness",
        "set_dnd",
        "set_auto_rotate",
        "set_screen_timeout",
        "set_ringer_mode",
        "quick_toggle",
        "media_control",
        "open_settings",
        "set_alarm",
        "set_timer",
        "create_calendar_event",
        "set_reminder",
        "dial_number",
        "call_number",
        "compose_sms",
        "open_whatsapp",
        "find_contact",
        "read_clipboard",
        "device_status",
        "get_battery",
        "open_url",
        "remember_fact",
        "forget_fact",
        "list_memories",
        "save_note",
        "list_notes",
        "delete_note",
    )

    private val APP_ALIASES = mapOf(
        "insta" to "instagram",
        "ig" to "instagram",
        "yt" to "youtube",
        "yt music" to "youtube music",
        "watsapp" to "whatsapp",
        "whats app" to "whatsapp",
        "gpay" to "google pay",
        "gboard" to "gboard",
        "calc" to "calculator",
        "galary" to "gallery",
        "photos" to "photos",
        "msg" to "messages",
        "sms" to "messages",
        "dialer" to "phone",
    )

    private val APP_PACKAGES = mapOf(
        "instagram" to "com.instagram.android",
        "whatsapp" to "com.whatsapp",
        "whatsapp business" to "com.whatsapp.w4b",
        "youtube" to "com.google.android.youtube",
        "youtube music" to "com.google.android.apps.youtube.music",
        "chrome" to "com.android.chrome",
        "google chrome" to "com.android.chrome",
        "spotify" to "com.spotify.music",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "gboard" to "com.google.android.inputmethod.latin",
        "play store" to "com.android.vending",
        "telegram" to "org.telegram.messenger",
    )

    @Volatile
    private var cachedLauncherPackages: List<Pair<String, String>> = emptyList()

    @Volatile
    private var cachedLauncherAtMs: Long = 0L
    private const val LAUNCHER_CACHE_TTL_MS = 60_000L

    private val DIRECT_PHONE_REGEX = Regex("""^\+?[0-9*#]{5,16}$""")
    private val URL_SCHEME_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")
    private val HTTP_HOST_REGEX = Regex("""^https?://[^\s/]+""", RegexOption.IGNORE_CASE)

    data class PreflightResult(
        val call: PhoneActionCall,
        val error: PhoneExecutionResult? = null,
    )

    internal fun isDirectPhoneNumber(raw: String): Boolean {
        val cleaned = raw.trim().replace(Regex("""[\s()-]"""), "")
        return cleaned.isNotEmpty() && DIRECT_PHONE_REGEX.matches(cleaned)
    }

    internal fun normalizeWhatsAppNumber(raw: String): String {
        var digits = raw.replace(Regex("""[^0-9]"""), "")
        if (digits.startsWith("00") && digits.length > 10) {
            digits = digits.substring(2)
        }
        return when {
            digits.length == 10 && digits.first() in '6'..'9' -> "91$digits"
            digits.length == 11 && digits.startsWith("0") -> "91${digits.substring(1)}"
            digits.length == 12 && digits.startsWith("91") -> digits
            else -> digits
        }
    }

    internal fun validateOpenUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isISOControl() }) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        val scheme = URL_SCHEME_REGEX.find(trimmed)?.value?.dropLast(1)?.lowercase(Locale.ROOT)
        if (scheme != null && scheme != "http" && scheme != "https") return null
        if ((scheme == "http" || scheme == "https") && !HTTP_HOST_REGEX.containsMatchIn(trimmed)) return null
        if (lower.startsWith("//") || trimmed.startsWith("/") || trimmed.contains('\\')) return null
        return when {
            scheme == "http" || scheme == "https" -> trimmed
            !trimmed.contains(' ') && trimmed.contains('.') -> "https://$trimmed"
            else -> "https://www.google.com/search?q=" + URLEncoder.encode(trimmed, "UTF-8")
        }
    }

    /**
     * Resolves contact targets BEFORE T2 confirmation so ambiguous/unknown contacts fail
     * early instead of after the user already approved a call/message.
     */
    suspend fun preflightTarget(
        context: Context,
        call: PhoneActionCall,
        settings: AppSettings,
    ): PreflightResult {
        val tool = call.tool.trim().lowercase(Locale.ROOT)
        if (tool !in setOf("call_number", "dial_number", "compose_sms", "open_whatsapp")) {
            return PreflightResult(call)
        }
        val rawPhone = call.args["phone"].orEmpty().trim()
        val rawName = call.args["name"].orEmpty().trim()
        if (isDirectPhoneNumber(rawPhone)) return PreflightResult(call)

        val resolved = withContext(Dispatchers.IO) {
            resolvePhoneTarget(context, rawPhone, rawName)
        }
        if (resolved.error != null) {
            return PreflightResult(
                call = call,
                error = PhoneExecutionResult(
                    tool = tool,
                    ok = false,
                    message = resolved.error.message,
                    title = ToolCatalog.titleFor(tool),
                    guided = resolved.error.guided,
                    missingPermission = resolved.error.missingPermission,
                ),
            )
        }
        val digits = resolved.digits ?: return PreflightResult(call)
        val patchedArgs = call.args.toMutableMap().apply {
            put("phone", digits)
            resolved.displayLabel?.takeIf { it.isNotBlank() }?.let { put("name", it) }
        }
        return PreflightResult(call.copy(args = patchedArgs))
    }

    suspend fun executeDetailed(
        context: Context,
        call: PhoneActionCall,
        settings: AppSettings,
        isFollowUpStep: Boolean = false,
    ): PhoneExecutionResult = execute(context, call, settings, isFollowUpStep)

    suspend fun execute(
        context: Context,
        call: PhoneActionCall,
        settings: AppSettings,
        isFollowUpStep: Boolean = false,
    ): PhoneExecutionResult {
        val tool = call.tool.trim().lowercase(Locale.ROOT)
        if (!settings.phoneControlEnabled) {
            return PhoneExecutionResult(
                tool = tool,
                ok = false,
                message = "Phone Control OFF hai — Settings me enable karo.",
                title = ToolCatalog.titleFor(tool),
            )
        }

        val args = call.args
        val outcome = try {
            when (tool) {
                "wait" -> {
                    val ms = (args["ms"]?.toLongOrNull() ?: 700L).coerceIn(100L, 5000L)
                    delay(ms)
                    ToolOutcome(true, "Waited ${ms}ms.")
                }
                "done" -> ToolOutcome(true, args["summary"].orEmpty().ifBlank { "Done." })
                "open_app" -> openApp(context, args["app"] ?: args["name"].orEmpty(), isFollowUpStep)
                "close_app" -> closeApp(context, args["app"] ?: args["name"].orEmpty(), isFollowUpStep)
                "list_apps" -> withContext(Dispatchers.IO) {
                    listInstalledApps(context, args["filter"].orEmpty())
                }
                "play_youtube" -> playYouTubeDirect(
                    context = context,
                    query = args["query"] ?: args["song"].orEmpty(),
                    autoTapWithAccessibility = settings.youtubeAutoPlay,
                    isFollowUpStep = isFollowUpStep,
                )
                "play_spotify" -> openSpotifySearch(context, args["query"].orEmpty(), isFollowUpStep)
                "read_screen" -> {
                    val msg = withContext(Dispatchers.IO) { ReetAccessibilityService.readCurrentScreen() }
                    wrapAccessibilityRead(msg)
                }
                "tap_text" -> {
                    val longPress = args["long_press"]?.equals("true", ignoreCase = true) == true
                    wrapAccessibilityTap(
                        ReetAccessibilityService.clickByText(
                            labelQuery = args["text"] ?: args["label"].orEmpty(),
                            longPress = longPress,
                        ),
                    )
                }
                "tap_node" -> {
                    val longPress = args["long_press"]?.equals("true", ignoreCase = true) == true
                    wrapAccessibilityTap(
                        ReetAccessibilityService.tapNodeByIndex(
                            index = args["index"]?.toIntOrNull() ?: -1,
                            longPress = longPress,
                        ),
                    )
                }
                "tap_xy" -> {
                    val longPress = args["long_press"]?.equals("true", ignoreCase = true) == true
                    wrapAccessibilityTap(
                        ReetAccessibilityService.tapCoordinates(
                            x = args["x"]?.toFloatOrNull() ?: 540f,
                            y = args["y"]?.toFloatOrNull() ?: 960f,
                            longPress = longPress,
                        ),
                    )
                }
                "tap_region" -> wrapAccessibilityTap(ReetAccessibilityService.tapRegion(args["region"].orEmpty()))
                "long_press" -> {
                    val idx = args["index"]?.toIntOrNull()
                    val label = (args["text"] ?: args["label"]).orEmpty().trim()
                    val x = args["x"]?.toFloatOrNull()
                    val y = args["y"]?.toFloatOrNull()
                    val msg = when {
                        idx != null && idx >= 0 -> ReetAccessibilityService.tapNodeByIndex(idx, longPress = true)
                        label.isNotEmpty() -> ReetAccessibilityService.clickByText(label, longPress = true)
                        x != null && y != null -> ReetAccessibilityService.tapCoordinates(x, y, longPress = true)
                        else -> "Long-press ke liye text, index, ya coordinates chahiye."
                    }
                    wrapAccessibilityTap(msg)
                }
                "swipe" -> {
                    val dir = args["direction"].orEmpty()
                    val msg = if (dir.isNotBlank()) {
                        ReetAccessibilityService.swipeDirection(dir)
                    } else {
                        ReetAccessibilityService.swipeGesture(
                            args["x1"]?.toFloatOrNull() ?: 540f,
                            args["y1"]?.toFloatOrNull() ?: 1400f,
                            args["x2"]?.toFloatOrNull() ?: 540f,
                            args["y2"]?.toFloatOrNull() ?: 500f,
                        )
                    }
                    ToolOutcome(msg.startsWith("Swiped"), msg, missingPermission = missingAccessibilityIfNeeded(msg))
                }
                "scroll" -> {
                    val msg = ReetAccessibilityService.scrollScreen(args["direction"] ?: "down")
                    ToolOutcome(
                        msg.startsWith("Scrolled") || msg.startsWith("Swiped"),
                        msg,
                        missingPermission = missingAccessibilityIfNeeded(msg),
                    )
                }
                "type_text" -> {
                    val msg = ReetAccessibilityService.typeIntoActiveField(
                        text = args["text"].orEmpty(),
                        submitAfter = args["submit"]?.equals("true", ignoreCase = true) == true,
                        append = args["append"]?.equals("true", ignoreCase = true) == true,
                        targetQuery = args["target"].orEmpty(),
                        targetIndex = args["index"]?.toIntOrNull(),
                    )
                    ToolOutcome(
                        msg.startsWith("Typed text"),
                        msg,
                        missingPermission = missingAccessibilityIfNeeded(msg),
                    )
                }
                "press_send" -> {
                    val msg = ReetAccessibilityService.pressSendOrEnter()
                    ToolOutcome(
                        msg.startsWith("Submitted"),
                        msg,
                        missingPermission = missingAccessibilityIfNeeded(msg),
                    )
                }
                "global_action" -> {
                    val msg = ReetAccessibilityService.performGlobal(args["action"] ?: "back")
                    ToolOutcome(
                        msg.startsWith("Performed"),
                        msg,
                        missingPermission = missingAccessibilityIfNeeded(msg),
                    )
                }
                "lock_device" -> {
                    val msg = ReetDeviceAdminReceiver.lockScreen(context)
                    val ok = msg.startsWith("Locked") || msg.startsWith("Performed")
                    ToolOutcome(ok, msg, missingPermission = if (ok) null else "DEVICE_ADMIN")
                }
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
                    percent = args["percent"]?.toIntOrNull(),
                    action = args["action"].orEmpty(),
                    delta = args["delta"]?.toIntOrNull() ?: 20,
                )
                "set_dnd" -> setDoNotDisturb(
                    context = context,
                    enabledArg = args["enabled"],
                    modeArg = args["mode"],
                )
                "set_auto_rotate" -> setAutoRotate(context, args["enabled"] ?: "toggle")
                "set_screen_timeout" -> {
                    val sec = args["seconds"]?.toIntOrNull()
                        ?: args["minutes"]?.toIntOrNull()?.times(60)
                    setScreenTimeout(context, sec)
                }
                "set_ringer_mode" -> setRingerMode(context, args["mode"].orEmpty())
                "quick_toggle" -> quickToggle(
                    context = context,
                    setting = args["setting"].orEmpty(),
                    enabledArg = args["enabled"] ?: "toggle",
                    isFollowUpStep = isFollowUpStep,
                )
                "media_control" -> controlMedia(context, args["command"] ?: "play_pause")
                "open_settings" -> openSettingsPanel(context, args["panel"] ?: "settings", isFollowUpStep)
                "set_alarm" -> {
                    val hour = args["hour"]?.toIntOrNull()
                    if (hour == null || hour !in 0..23) {
                        ToolOutcome(false, "Alarm ka time batao (jaise '7 baje ka alarm lagao').")
                    } else {
                        setAlarm(
                            context = context,
                            hour = hour,
                            minutes = args["minute"]?.toIntOrNull() ?: 0,
                            message = args["message"].orEmpty(),
                            isFollowUpStep = isFollowUpStep,
                        )
                    }
                }
                "set_timer" -> {
                    val seconds = args["seconds"]?.toIntOrNull()
                    if (seconds == null || seconds <= 0) {
                        ToolOutcome(false, "Timer ka duration batao (jaise '10 minute ka timer lagao').")
                    } else {
                        setTimer(
                            context = context,
                            seconds = seconds,
                            message = args["message"].orEmpty(),
                            isFollowUpStep = isFollowUpStep,
                        )
                    }
                }
                "create_calendar_event" -> {
                    val hour = args["hour"]?.toIntOrNull()
                    if (hour == null || hour !in 0..23) {
                        ToolOutcome(false, "Calendar event ka time batao (hour/minute).")
                    } else {
                        createCalendarEvent(
                            context = context,
                            title = args["title"].orEmpty(),
                            hour = hour,
                            minutes = args["minute"]?.toIntOrNull() ?: 0,
                            daysFromToday = args["days_from_today"]?.toIntOrNull() ?: 0,
                            description = args["description"].orEmpty(),
                            isFollowUpStep = isFollowUpStep,
                        )
                    }
                }
                "set_reminder" -> setReminder(
                    context = context,
                    title = args["title"] ?: args["message"] ?: args["text"].orEmpty(),
                    delayMinutes = args["delay_minutes"]?.toIntOrNull() ?: args["minutes"]?.toIntOrNull(),
                    delaySeconds = args["delay_seconds"]?.toIntOrNull(),
                    hour = args["hour"]?.toIntOrNull(),
                    minute = args["minute"]?.toIntOrNull(),
                    timeMillis = args["time_millis"]?.toLongOrNull(),
                )
                "dial_number" -> openDialer(context, args["phone"].orEmpty(), args["name"].orEmpty(), isFollowUpStep)
                "call_number" -> callNumber(context, args["phone"].orEmpty(), args["name"].orEmpty(), isFollowUpStep)
                "compose_sms" -> composeSms(
                    context = context,
                    phoneNumber = args["phone"].orEmpty(),
                    contactName = args["name"].orEmpty(),
                    message = args["message"].orEmpty(),
                    isFollowUpStep = isFollowUpStep,
                )
                "open_whatsapp" -> openWhatsAppChat(
                    context = context,
                    phoneNumber = args["phone"].orEmpty(),
                    contactName = args["name"].orEmpty(),
                    message = args["message"].orEmpty(),
                    isFollowUpStep = isFollowUpStep,
                )
                "find_contact" -> withContext(Dispatchers.IO) {
                    findContact(context, args["name"].orEmpty())
                }
                "read_clipboard" -> readClipboard(context)
                "device_status" -> withContext(Dispatchers.IO) {
                    getDeviceStatus(context)
                }
                "get_battery" -> withContext(Dispatchers.IO) {
                    getBatteryInfo(context)
                }
                "open_url" -> openUrlOrSearch(context, args["url"] ?: args["query"].orEmpty(), isFollowUpStep)
                "remember_fact" -> withContext(Dispatchers.IO) {
                    rememberFact(
                        context = context,
                        fact = args["fact"] ?: args["text"] ?: args["memory"].orEmpty(),
                        category = args["category"].orEmpty(),
                    )
                }
                "forget_fact" -> withContext(Dispatchers.IO) {
                    forgetFact(
                        context = context,
                        query = args["query"] ?: args["fact"].orEmpty(),
                        id = args["id"]?.toLongOrNull(),
                        all = args["all"]?.equals("true", ignoreCase = true) == true,
                    )
                }
                "list_memories" -> withContext(Dispatchers.IO) {
                    listMemories(context, args["query"].orEmpty())
                }
                "save_note" -> withContext(Dispatchers.IO) {
                    saveNote(
                        context = context,
                        title = args["title"].orEmpty(),
                        content = args["content"] ?: args["text"] ?: args["note"].orEmpty(),
                    )
                }
                "list_notes" -> withContext(Dispatchers.IO) {
                    listNotes(context, args["query"].orEmpty())
                }
                "delete_note" -> withContext(Dispatchers.IO) {
                    deleteNote(
                        context = context,
                        id = args["id"]?.toLongOrNull(),
                        query = args["query"].orEmpty(),
                        all = args["all"]?.equals("true", ignoreCase = true) == true,
                    )
                }
                else -> ToolOutcome(false, "Unknown phone action '$tool'.")
            }
        } catch (_: BackgroundLaunchBlockedException) {
            ToolOutcome(
                ok = false,
                message = "Reetu background me hai — Android 14+ direct screen/app launch block karta hai. Accessibility Service ON karo ya Reetu app khol kar try karo.",
                guided = true,
                missingPermission = "ACCESSIBILITY",
            )
        } catch (error: Throwable) {
            ToolOutcome(false, "Action '$tool' fail hua: ${error.message ?: "unknown error"}.")
        }

        return PhoneExecutionResult(
            tool = tool,
            ok = outcome.ok,
            message = outcome.message,
            needsObservation = outcome.ok && tool in ToolCatalog.observationTools,
            title = ToolCatalog.titleFor(tool),
            guided = outcome.guided,
            missingPermission = outcome.missingPermission,
        )
    }

    private fun wrapAccessibilityRead(msg: String): ToolOutcome =
        if (msg.startsWith("Active app:")) ToolOutcome(true, msg)
        else ToolOutcome(false, msg, missingPermission = missingAccessibilityIfNeeded(msg))

    private fun wrapAccessibilityTap(msg: String): ToolOutcome =
        if (msg.startsWith("Touched") || msg.startsWith("Long-pressed")) ToolOutcome(true, msg)
        else ToolOutcome(false, msg, missingPermission = missingAccessibilityIfNeeded(msg))

    private fun missingAccessibilityIfNeeded(msg: String): String? =
        if (msg.startsWith("Accessibility Service is OFF")) "ACCESSIBILITY" else null

    private suspend fun openApp(
        context: Context,
        appName: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val rawTrim = appName.trim()
        val rawKey = rawTrim.lowercase(Locale.ROOT)
        if (rawKey.isEmpty()) return ToolOutcome(false, "Kaunsa app kholna hai, naam batao.")
        val cleanedSection = rawTrim.replace(Regex("""\s+(?:section|tab|page|option|menu)$""", RegexOption.IGNORE_CASE), "").trim()
        val key = APP_ALIASES.entries.firstOrNull { rawKey == it.key }?.value
            ?: APP_ALIASES.entries.firstOrNull { rawKey.contains(it.key) }?.value
            ?: rawKey
        return when {
            key == "settings" || key.contains("phone setting") -> {
                startSafeActivity(context, Intent(Settings.ACTION_SETTINGS), isFollowUpStep)
                ToolOutcome(true, "Settings khol diya.")
            }
            key.contains("camera") -> {
                startSafeActivity(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), isFollowUpStep)
                ToolOutcome(true, "Camera khol diya.")
            }
            else -> {
                val (label, targetPkg, launch) = withContext(Dispatchers.IO) {
                    val directPkg = APP_PACKAGES[key]
                    if (directPkg != null) {
                        val fastLaunch = context.packageManager.getLaunchIntentForPackage(directPkg)
                        if (fastLaunch != null) {
                            return@withContext Triple(
                                rawTrim.replaceFirstChar { it.uppercase() },
                                directPkg,
                                fastLaunch,
                            )
                        }
                    }
                    val (resolvedLabel, pkg) = resolvePackageForName(context, key)
                    val launchIntent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
                    Triple(resolvedLabel, pkg, launchIntent)
                }
                if (targetPkg != null && launch != null) {
                    startSafeActivity(context, launch, isFollowUpStep)
                    ToolOutcome(true, "${label.ifBlank { rawTrim }} khol diya.")
                } else {
                    // Fallback: if the spoken target refers to an in-app tab/section (e.g. "Reels section"),
                    // try semantic Accessibility resolution on the current foreground app before failing.
                    val uiTarget = cleanedSection.ifBlank { rawTrim }
                    if (ReetAccessibilityService.isEnabled()) {
                        val touched = ReetAccessibilityService.clickByText(uiTarget)
                        if (touched.startsWith("Touched")) {
                            return ToolOutcome(true, "$uiTarget khol diya.")
                        }
                    }
                    if (targetPkg != null) {
                        ToolOutcome(false, "'$rawTrim' directly launch nahi ho sakta.")
                    } else {
                        ToolOutcome(false, "'$rawTrim' phone me installed nahi mila.")
                    }
                }
            }
        }
    }

    private suspend fun closeApp(
        context: Context,
        appName: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val target = appName.trim()
        val isCurrent = target.isBlank() ||
            target.lowercase(Locale.ROOT) in setOf("app", "current", "current app", "this", "screen", "ye app")

        if (!isCurrent) {
            val (label, pkg, installed) = withContext(Dispatchers.IO) {
                val (resolvedLabel, resolvedPkg) = resolvePackageForName(context, target.lowercase(Locale.ROOT))
                val isInstalled = resolvedPkg != null && runCatching {
                    context.packageManager.getApplicationInfo(resolvedPkg, 0)
                }.isSuccess
                Triple(resolvedLabel, resolvedPkg, isInstalled)
            }
            if (installed && pkg != null && pkg != context.packageName) {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                @Suppress("DEPRECATION")
                am.killBackgroundProcesses(pkg)
                // Android 14+ restricts killing other apps' background processes; report honestly
                // and open the sanctioned App Info screen where the user can tap Force stop.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val infoIntent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$pkg"),
                    )
                    val opened = runCatching {
                        startSafeActivity(context, infoIntent, isFollowUpStep)
                        true
                    }.getOrDefault(false)
                    return if (opened) {
                        ToolOutcome(
                            ok = false,
                            message = "Android 14+ '$label' ko background se force-close nahi karne deta — App Info khol diya, wahan Force stop tap karo.",
                            guided = true,
                        )
                    } else {
                        ToolOutcome(
                            ok = false,
                            message = "Android 14+ '$label' ko background se force-close nahi karne deta (App Info open nahi ho paya).",
                            guided = true,
                        )
                    }
                }
                if (ReetAccessibilityService.isEnabled()) {
                    ReetAccessibilityService.performGlobal("home")
                }
                return ToolOutcome(
                    ok = true,
                    message = "${label.ifBlank { target }} ko background close request bheja aur home pe aa gayi.",
                    guided = true,
                )
            }
            return ToolOutcome(false, "'$target' app nahi mila.")
        }

        if (!ReetAccessibilityService.isEnabled()) {
            return ToolOutcome(
                ok = false,
                message = "Foreground app band karne ke liye Accessibility Service ON chahiye.",
                missingPermission = "ACCESSIBILITY",
            )
        }
        ReetAccessibilityService.performGlobal("recents")
        delay(450L)
        val dismissed = ReetAccessibilityService.dismissRecentsCard()
        delay(250L)
        ReetAccessibilityService.performGlobal("home")
        val ok = dismissed.startsWith("Dismissed")
        return if (ok) {
            ToolOutcome(
                ok = true,
                message = "Current app ke liye Recents dismiss gesture bheja aur home pe aa gaye — ColorOS pe padlock-locked app ho to recents me rah sakta hai.",
                guided = true,
            )
        } else {
            ToolOutcome(ok = false, message = dismissed)
        }
    }

    private suspend fun playYouTubeDirect(
        context: Context,
        query: String,
        autoTapWithAccessibility: Boolean,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val clean = query.trim()
        if (clean.isEmpty()) return ToolOutcome(false, "YouTube pe kya play karna hai, naam batao.")

        val videoId = withTimeoutOrNull(1_400L) {
            withContext(Dispatchers.IO) { fetchTopYouTubeVideoId(clean) }
        }
        if (videoId != null) {
            val watchUri = Uri.parse("https://www.youtube.com/watch?v=$videoId")
            val intent = Intent(Intent.ACTION_VIEW, watchUri).apply {
                setPackage("com.google.android.youtube")
            }
            val openedInApp = try {
                startSafeActivity(context, intent, isFollowUpStep)
                true
            } catch (b: BackgroundLaunchBlockedException) {
                throw b
            } catch (_: Exception) {
                false
            }
            if (!openedInApp) {
                startSafeActivity(context, Intent(Intent.ACTION_VIEW, watchUri), isFollowUpStep)
            }
            return ToolOutcome(true, "YouTube pe '$clean' play kar diya.")
        }

        val searchUri = Uri.parse(
            "https://www.youtube.com/results?search_query=" + URLEncoder.encode(clean, "UTF-8"),
        )
        startSafeActivity(context, Intent(Intent.ACTION_VIEW, searchUri), isFollowUpStep)
        if (autoTapWithAccessibility && ReetAccessibilityService.isEnabled()) {
            delay(1700L)
            val tapOutcome = ReetAccessibilityService.clickFirstYouTubeResult()
            val tapped = tapOutcome.startsWith("Started") || tapOutcome.startsWith("Touched")
            return ToolOutcome(
                ok = true,
                message = if (tapped) "YouTube pe '$clean' play kar diya." else "YouTube search khol diya ($tapOutcome).",
                guided = !tapped,
            )
        }
        return ToolOutcome(true, "YouTube search '$clean' ke liye khol diya.", guided = true)
    }

    private fun openSpotifySearch(
        context: Context,
        query: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val clean = query.trim()
        if (clean.isEmpty()) return ToolOutcome(false, "Spotify pe kya chalana hai, naam batao.")
        val spIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(clean)))
        return try {
            startSafeActivity(context, spIntent, isFollowUpStep)
            ToolOutcome(true, "Spotify '$clean' ke liye khol diya.", guided = true)
        } catch (b: BackgroundLaunchBlockedException) {
            throw b
        } catch (_: Exception) {
            val webUrl = "https://open.spotify.com/search/" + Uri.encode(clean)
            startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)), isFollowUpStep)
            ToolOutcome(true, "Spotify web '$clean' ke liye khol diya.", guided = true)
        }
    }

    private fun listInstalledApps(context: Context, filter: String): ToolOutcome {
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
            ToolOutcome(
                ok = false,
                message = if (cleanFilter.isEmpty()) "Koi launchable app nahi mila." else "'$cleanFilter' se milta koi app nahi mila.",
            )
        } else {
            ToolOutcome(true, "Installed apps (${names.size}): " + names.take(40).joinToString(", "))
        }
    }

    private fun controlMedia(context: Context, command: String): ToolOutcome {
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val clean = command.trim().lowercase(Locale.ROOT)
        val (keyCode, label) = when {
            clean.contains("next") || clean.contains("skip") -> KeyEvent.KEYCODE_MEDIA_NEXT to "Next track"
            clean.contains("prev") || clean.contains("back") -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Previous track"
            clean.contains("stop") -> KeyEvent.KEYCODE_MEDIA_STOP to "Media stop"
            clean.contains("pause") -> KeyEvent.KEYCODE_MEDIA_PAUSE to "Media pause"
            clean.contains("play") || clean.contains("resume") -> KeyEvent.KEYCODE_MEDIA_PLAY to "Media play"
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Media play/pause"
        }
        audioMgr.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioMgr.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return ToolOutcome(true, "$label kar diya.")
    }

    private fun adjustVolume(
        context: Context,
        streamName: String = "media",
        action: String = "status",
        percent: Int? = null,
    ): ToolOutcome {
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streamType = when {
            streamName.contains("ring", ignoreCase = true) -> AudioManager.STREAM_RING
            streamName.contains("alarm", ignoreCase = true) -> AudioManager.STREAM_ALARM
            streamName.contains("notif", ignoreCase = true) -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val maxVol = audioMgr.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val cleanAction = action.trim().lowercase(Locale.ROOT)
        val supportedActions = setOf("up", "down", "mute", "unmute", "max", "full", "status")
        if (percent == null && (cleanAction.isBlank() || cleanAction == "status")) {
            val nowVol = audioMgr.getStreamVolume(streamType)
            val pct = (nowVol * 100) / maxVol
            return ToolOutcome(true, "${streamName.replaceFirstChar { it.uppercase() }} volume abhi $pct% hai.")
        }
        if (percent == null && supportedActions.none {
                cleanAction.contains(it) ||
                    cleanAction.contains("badha") ||
                    cleanAction.contains("kam") ||
                    cleanAction.contains("increase") ||
                    cleanAction.contains("decrease")
            }
        ) {
            val nowVol = audioMgr.getStreamVolume(streamType)
            val pct = (nowVol * 100) / maxVol
            return ToolOutcome(false, "Volume action '$action' samajh nahi aaya — abhi volume $pct% hai.")
        }
        return try {
            when {
                percent != null -> {
                    val target = ((maxVol * percent.coerceIn(0, 100)) / 100.0).toInt().coerceIn(0, maxVol)
                    audioMgr.setStreamVolume(streamType, target, AudioManager.FLAG_SHOW_UI)
                }
                cleanAction.contains("unmute") ->
                    audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                cleanAction.contains("mute") ->
                    audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                cleanAction.contains("max") || cleanAction.contains("full") ->
                    audioMgr.setStreamVolume(streamType, maxVol, AudioManager.FLAG_SHOW_UI)
                cleanAction.contains("up") || cleanAction.contains("badha") || cleanAction.contains("increase") ->
                    audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                cleanAction.contains("down") || cleanAction.contains("kam") || cleanAction.contains("decrease") ->
                    audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
            val nowVol = audioMgr.getStreamVolume(streamType)
            val pct = (nowVol * 100) / maxVol
            ToolOutcome(true, "${streamName.replaceFirstChar { it.uppercase() }} volume $pct% kar diya.")
        } catch (_: SecurityException) {
            PermissionHub.openDndSettings(context)
            ToolOutcome(
                ok = false,
                message = "Ring/notification mute karne ke liye DND access chahiye — settings khol di hai.",
                guided = true,
                missingPermission = "ACCESS_NOTIFICATION_POLICY",
            )
        }
    }

    private suspend fun adjustBrightness(
        context: Context,
        percent: Int?,
        action: String,
        delta: Int = 20,
    ): ToolOutcome {
        if (!Settings.System.canWrite(context)) {
            PermissionHub.openWriteSettings(context)
            return ToolOutcome(
                ok = false,
                message = "Brightness badalne ke liye Modify System Settings permission chahiye — screen khol diya hai.",
                guided = true,
                missingPermission = "WRITE_SETTINGS",
            )
        }

        val cleanAct = action.trim().lowercase(Locale.ROOT)
        val (range, currentPct) = withContext(Dispatchers.IO) {
            val res = Resources.getSystem()
            fun frameworkInt(name: String): Int? {
                val id = res.getIdentifier(name, "integer", "android")
                if (id == 0) return null
                return runCatching { res.getInteger(id) }.getOrNull()
            }
            val rawMin = frameworkInt("config_screenBrightnessSettingMinimum")
            val rawMax = frameworkInt("config_screenBrightnessSettingMaximum")
            val rawDefault = frameworkInt("config_screenBrightnessSettingDefault")
            val cr = context.contentResolver
            val rawCurrent = Settings.System.getInt(
                cr,
                Settings.System.SCREEN_BRIGHTNESS,
                rawDefault ?: 128,
            ).coerceAtLeast(0)
            val resolvedRange = BrightnessScale.resolveRange(rawCurrent, rawMin, rawMax, rawDefault)
            val pctNow = BrightnessScale.percentOf(rawCurrent, resolvedRange).coerceIn(5, 100)
            resolvedRange to pctNow
        }

        if (percent == null && (cleanAct.isBlank() || cleanAct == "status" || cleanAct == "current")) {
            return ToolOutcome(true, "Brightness abhi $currentPct% hai.")
        }
        val targetPct = when {
            percent != null -> percent.coerceIn(5, 100)
            cleanAct in setOf("up", "increase", "badhao", "high", "brighter") ->
                (currentPct + delta.coerceIn(5, 50)).coerceIn(5, 100)
            cleanAct in setOf("down", "decrease", "kam", "low", "dim", "dimmer") ->
                (currentPct - delta.coerceIn(5, 50)).coerceIn(5, 100)
            cleanAct in setOf("max", "full") -> 100
            cleanAct in setOf("min") -> 5
            else -> return ToolOutcome(false, "Brightness action '$action' samajh nahi aaya — abhi $currentPct% hai.")
        }

        val value = BrightnessScale.valueForPercent(targetPct, range)
        val (wrote, readBack) = withContext(Dispatchers.IO) {
            val cr = context.contentResolver
            runCatching {
                Settings.System.putInt(
                    cr,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                )
            }
            val putOk = runCatching {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, value)
            }.getOrDefault(false)
            val rb = runCatching {
                Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, -1)
            }.getOrDefault(-1)
            putOk to rb
        }
        if (!wrote || readBack < 0) {
            return ToolOutcome(false, "System ne brightness update reject kar diya.")
        }
        val actualPct = BrightnessScale.percentOf(readBack, range)
        val rawTolerance = ((range.max - range.min) / 100).coerceAtLeast(1)
        if (kotlin.math.abs(readBack - value) <= rawTolerance || kotlin.math.abs(actualPct - targetPct) <= 1) {
            return ToolOutcome(true, "Brightness $targetPct% kar di.")
        }
        return ToolOutcome(
            ok = false,
            message = "Brightness $targetPct% set karne par system ne ${actualPct}% (raw $readBack) par rakha.",
        )
    }

    private suspend fun setAutoRotate(context: Context, enabledArg: String): ToolOutcome {
        if (!Settings.System.canWrite(context)) {
            PermissionHub.openWriteSettings(context)
            return ToolOutcome(
                ok = false,
                message = "Auto-rotate ke liye Modify System Settings permission chahiye — screen khol diya hai.",
                guided = true,
                missingPermission = "WRITE_SETTINGS",
            )
        }
        val (targetOn, actualOn) = withContext(Dispatchers.IO) {
            val cr = context.contentResolver
            val currentOn = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
            val desired = when (enabledArg.trim().lowercase(Locale.ROOT)) {
                "true", "on", "1", "enable" -> true
                "false", "off", "0", "disable" -> false
                else -> !currentOn
            }
            Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (desired) 1 else 0)
            val read = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, -1) == 1
            desired to read
        }
        return if (actualOn == targetOn) {
            ToolOutcome(true, if (targetOn) "Auto-rotate ON kar diya." else "Auto-rotate OFF kar diya.")
        } else {
            ToolOutcome(false, "Auto-rotate state change verify nahi hui.")
        }
    }

    private suspend fun setScreenTimeout(context: Context, rawSeconds: Int?): ToolOutcome {
        if (!Settings.System.canWrite(context)) {
            PermissionHub.openWriteSettings(context)
            return ToolOutcome(
                ok = false,
                message = "Screen timeout ke liye Modify System Settings permission chahiye — screen khol diya hai.",
                guided = true,
                missingPermission = "WRITE_SETTINGS",
            )
        }
        if (rawSeconds == null || rawSeconds <= 0) {
            return ToolOutcome(false, "Screen timeout kitne second ya minute rakhna hai batao (15s - 10min).")
        }
        val clampedSec = rawSeconds.coerceIn(15, 600)
        val ms = clampedSec * 1000
        val (wrote, actualMs) = withContext(Dispatchers.IO) {
            val cr = context.contentResolver
            val putOk = runCatching {
                Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, ms)
            }.getOrDefault(false)
            val read = runCatching {
                Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, -1)
            }.getOrDefault(-1)
            putOk to read
        }
        if (!wrote || actualMs <= 0) {
            return ToolOutcome(false, "Screen timeout update verify nahi hua.")
        }
        val actualSec = (actualMs / 1000).coerceAtLeast(1)
        fun labelFor(sec: Int): String =
            if (sec >= 60 && sec % 60 == 0) "${sec / 60} minute" else "$sec second"
        val snapped = kotlin.math.abs(actualSec - clampedSec) > 1
        return if (snapped) {
            ToolOutcome(
                true,
                "Screen timeout ${labelFor(actualSec)} rakha (system ne requested ${labelFor(clampedSec)} ko adjust kiya).",
            )
        } else {
            ToolOutcome(true, "Screen timeout ${labelFor(actualSec)} kar diya.")
        }
    }

    private fun setRingerMode(context: Context, rawMode: String): ToolOutcome {
        val mode = rawMode.trim().lowercase(Locale.ROOT)
        val targetMode = when {
            mode.contains("silent") || mode.contains("mute") -> AudioManager.RINGER_MODE_SILENT
            mode.contains("vibrate") -> AudioManager.RINGER_MODE_VIBRATE
            mode.contains("normal") || mode.contains("ring") || mode.contains("unmute") -> AudioManager.RINGER_MODE_NORMAL
            else -> return ToolOutcome(false, "Ringer mode specify karo: silent, vibrate, ya normal.")
        }

        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val needsDndPolicy = targetMode == AudioManager.RINGER_MODE_SILENT ||
            audioMgr.ringerMode == AudioManager.RINGER_MODE_SILENT
        if (needsDndPolicy && !nm.isNotificationPolicyAccessGranted) {
            PermissionHub.openDndSettings(context)
            return ToolOutcome(
                ok = false,
                message = "Silent mode badalne ke liye Do Not Disturb access chahiye — settings khol di hai.",
                guided = true,
                missingPermission = "ACCESS_NOTIFICATION_POLICY",
            )
        }

        return try {
            audioMgr.ringerMode = targetMode
            val actual = audioMgr.ringerMode
            if (actual != targetMode) {
                ToolOutcome(false, "System ne ringer mode change apply nahi kiya.")
            } else {
                when (targetMode) {
                    AudioManager.RINGER_MODE_SILENT ->
                        ToolOutcome(true, "Phone silent mode me kar diya (note: alarms silent ho sakte hain).")
                    AudioManager.RINGER_MODE_VIBRATE ->
                        ToolOutcome(true, "Phone vibrate mode me kar diya.")
                    else ->
                        ToolOutcome(true, "Ringtone normal mode me kar diya.")
                }
            }
        } catch (_: SecurityException) {
            PermissionHub.openDndSettings(context)
            ToolOutcome(
                ok = false,
                message = "Silent mode ke liye Do Not Disturb access chahiye — settings khol di hai.",
                guided = true,
                missingPermission = "ACCESS_NOTIFICATION_POLICY",
            )
        }
    }

    private suspend fun quickToggle(
        context: Context,
        setting: String,
        enabledArg: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val key = setting.trim().lowercase(Locale.ROOT)
        val desiredOn: Boolean? = when (enabledArg.trim().lowercase(Locale.ROOT)) {
            "true", "on", "1", "enable" -> true
            "false", "off", "0", "disable" -> false
            else -> null
        }

        data class QuickTarget(
            val label: String,
            val tileLabels: List<String>,
            val fallbackPanel: String,
            val readState: () -> Boolean?,
        )

        val target = when {
            key.contains("wifi") || key.contains("wi-fi") -> QuickTarget(
                label = "Wi-Fi",
                tileLabels = listOf("Wi-Fi", "WiFi", "WLAN"),
                fallbackPanel = "wifi",
                readState = {
                    runCatching {
                        @Suppress("DEPRECATION")
                        (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled
                    }.getOrNull()
                },
            )
            key.contains("bluetooth") || key == "bt" -> QuickTarget(
                label = "Bluetooth",
                tileLabels = listOf("Bluetooth"),
                fallbackPanel = "bluetooth",
                readState = {
                    if (PermissionHub.hasPermission(context, Manifest.permission.BLUETOOTH_CONNECT)) {
                        runCatching {
                            (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled
                        }.getOrNull()
                    } else {
                        null
                    }
                },
            )
            key.contains("data") || key.contains("mobile") || key.contains("cellular") -> QuickTarget(
                label = "Mobile Data",
                tileLabels = listOf("Mobile data", "Cellular data", "Data"),
                fallbackPanel = "internet",
                readState = { null },
            )
            key.contains("airplane") || key.contains("flight") -> QuickTarget(
                label = "Airplane Mode",
                tileLabels = listOf("Airplane mode", "Flight mode", "Aeroplane mode"),
                fallbackPanel = "airplane",
                readState = {
                    runCatching {
                        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
                    }.getOrNull()
                },
            )
            key.contains("hotspot") || key.contains("tether") -> QuickTarget(
                label = "Hotspot",
                tileLabels = listOf("Hotspot", "Personal hotspot", "Wi-Fi hotspot"),
                fallbackPanel = "hotspot",
                readState = { null },
            )
            key.contains("location") || key.contains("gps") -> QuickTarget(
                label = "Location",
                tileLabels = listOf("Location", "GPS"),
                fallbackPanel = "location",
                readState = {
                    runCatching {
                        (context.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled
                    }.getOrNull()
                },
            )
            else -> return ToolOutcome(false, "Unknown quick toggle '$setting'.")
        }

        val currentState = withContext(Dispatchers.IO) { target.readState() }
        if (desiredOn != null && currentState == desiredOn) {
            return ToolOutcome(true, "${target.label} pehle se ${if (desiredOn) "ON" else "OFF"} hai.")
        }

        if (!ReetAccessibilityService.isEnabled()) {
            openSettingsPanel(context, target.fallbackPanel, isFollowUpStep)
            return ToolOutcome(
                ok = false,
                message = "${target.label} direct toggle Android block karta hai — Settings panel khol diya, yahan se toggle kar do.",
                guided = true,
                missingPermission = "ACCESSIBILITY",
            )
        }

        val attempt = ReetAccessibilityService.toggleQuickSettingsTile(target.tileLabels, desiredOn)
        if (!attempt.tileFound) {
            delay(250L)
            openSettingsPanel(context, target.fallbackPanel, isFollowUpStep)
            return ToolOutcome(
                ok = false,
                message = "Quick Settings me ${target.label} tile nahi mila — Settings panel khol diya, yahan se toggle kar do.",
                guided = true,
            )
        }

        if (!attempt.tapped && desiredOn != null && attempt.preStateOn == desiredOn) {
            return ToolOutcome(
                ok = true,
                message = "${target.label} pehle se ${if (desiredOn) "ON" else "OFF"} hai.",
                guided = true,
            )
        }

        delay(250L)
        val systemPost = withContext(Dispatchers.IO) { target.readState() }
        val effectivePost = systemPost ?: attempt.postStateOn
        val verified = when {
            desiredOn != null && effectivePost != null -> effectivePost == desiredOn
            desiredOn == null && effectivePost != null && (currentState != null || attempt.preStateOn != null) ->
                effectivePost != (currentState ?: attempt.preStateOn)
            else -> false
        }

        return if (verified) {
            val finalLabel = if (effectivePost == true) "ON" else "OFF"
            ToolOutcome(true, "${target.label} $finalLabel kar diya.", guided = true)
        } else {
            delay(250L)
            openSettingsPanel(context, target.fallbackPanel, isFollowUpStep)
            ToolOutcome(
                ok = false,
                message = "${target.label} tile tap kiya par change verify nahi hua — ${target.label} settings panel khol diya, yahan se confirm karo.",
                guided = true,
            )
        }
    }

    private fun toggleFlashlight(context: Context, enabled: Boolean): ToolOutcome {
        if (!PermissionHub.hasPermission(context, Manifest.permission.CAMERA)) {
            return ToolOutcome(
                ok = false,
                message = "Torch ke liye Camera permission chahiye — Permissions Center me allow karo.",
                missingPermission = "CAMERA",
            )
        }
        return runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ToolOutcome(false, "Is phone me flashlight hardware nahi mila.")
            manager.setTorchMode(cameraId, enabled)
            ToolOutcome(true, if (enabled) "Torch ON kar di." else "Torch OFF kar di.")
        }.getOrElse { error ->
            ToolOutcome(false, "Torch control fail hua: ${error.message ?: "system restriction"}.")
        }
    }

    private fun openSettingsPanel(
        context: Context,
        panel: String,
        isFollowUpStep: Boolean = false,
    ): ToolOutcome {
        val key = panel.trim().lowercase(Locale.ROOT)
        val intent: Intent = when {
            key.contains("wifi") || key.contains("wi-fi") ->
                Intent(Settings.Panel.ACTION_WIFI)
            key.contains("internet") || key.contains("network") || key.contains("data") ->
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            key.contains("volume") || key.contains("sound") ->
                Intent(Settings.Panel.ACTION_VOLUME)
            key.contains("nfc") ->
                Intent(Settings.Panel.ACTION_NFC)
            key.contains("dnd") || key.contains("disturb") ->
                Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
            key.contains("notif") -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            key.contains("bluetooth") -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            key.contains("display") || key.contains("bright") -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            key.contains("battery") -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            key.contains("location") || key.contains("gps") -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            key.contains("airplane") || key.contains("flight") -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            key.contains("hotspot") || key.contains("tether") || key.contains("wireless") ->
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            key.contains("access") -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            key.contains("keyboard") || key.contains("gboard") || key.contains("input") ->
                Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
            key.contains("admin") -> Intent(Settings.ACTION_SECURITY_SETTINGS)
            key.contains("app") -> Intent(Settings.ACTION_APPLICATION_SETTINGS)
            else -> Intent(Settings.ACTION_SETTINGS)
        }
        val primary = try {
            startSafeActivity(context, intent, isFollowUpStep)
            true
        } catch (b: BackgroundLaunchBlockedException) {
            throw b
        } catch (_: Exception) {
            false
        }
        if (primary) {
            return ToolOutcome(true, "${panel.replaceFirstChar { it.uppercase() }} settings khol diya.", guided = true)
        }
        if (intent.action != Settings.ACTION_SETTINGS) {
            val fallback = try {
                startSafeActivity(context, Intent(Settings.ACTION_SETTINGS), isFollowUpStep)
                true
            } catch (b: BackgroundLaunchBlockedException) {
                throw b
            } catch (_: Exception) {
                false
            }
            if (fallback) {
                return ToolOutcome(
                    ok = false,
                    message = "Is phone pe '${panel}' ka direct panel nahi khula — main Settings khol diya, yahan se dhoondo.",
                    guided = true,
                )
            }
        }
        return ToolOutcome(false, "Settings panel kholne ke liye koi Settings app nahi mila.")
    }

    private fun setAlarm(
        context: Context,
        hour: Int,
        minutes: Int,
        message: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val safeHour = hour.coerceIn(0, 23)
        val safeMin = minutes.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, safeHour)
            putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
            putExtra(AlarmClock.EXTRA_MESSAGE, message.ifBlank { "Reetu Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return try {
            startSafeActivity(context, intent, isFollowUpStep)
            ToolOutcome(true, "Alarm %02d:%02d ke liye set screen khol diya.".format(safeHour, safeMin), guided = true)
        } catch (_: ActivityNotFoundException) {
            ToolOutcome(false, "Is phone me compatible Clock/Alarm app nahi mila.")
        }
    }

    private fun setTimer(
        context: Context,
        seconds: Int,
        message: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val safeSeconds = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, message.ifBlank { "Reetu Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return try {
            startSafeActivity(context, intent, isFollowUpStep)
            val label = if (safeSeconds >= 60 && safeSeconds % 60 == 0) {
                "${safeSeconds / 60} minute"
            } else {
                "$safeSeconds second"
            }
            ToolOutcome(true, "$label ka timer khol diya.", guided = true)
        } catch (_: ActivityNotFoundException) {
            ToolOutcome(false, "Is phone me compatible Timer app nahi mila.")
        }
    }

    private fun createCalendarEvent(
        context: Context,
        title: String,
        hour: Int,
        minutes: Int,
        daysFromToday: Int,
        description: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, daysFromToday.coerceIn(0, 365))
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minutes.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
        }
        val startMillis = cal.timeInMillis
        val finalTitle = title.ifBlank { "Reetu Event" }
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, finalTitle)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + 60 * 60 * 1000L)
        }
        return try {
            startSafeActivity(context, intent, isFollowUpStep)
            ToolOutcome(true, "Calendar me '$finalTitle' event prefill kar diya — save aap kar do.", guided = true)
        } catch (_: ActivityNotFoundException) {
            ToolOutcome(false, "Phone me Calendar app nahi mila.")
        }
    }

    private suspend fun setReminder(
        context: Context,
        title: String,
        delayMinutes: Int?,
        delaySeconds: Int?,
        hour: Int?,
        minute: Int?,
        timeMillis: Long?,
    ): ToolOutcome {
        val cleanTitle = title.trim().ifBlank { "Reetu Reminder" }
        val now = System.currentTimeMillis()
        val triggerAtMs = when {
            timeMillis != null && timeMillis > now -> timeMillis
            delaySeconds != null && delaySeconds > 0 -> now + delaySeconds.coerceAtLeast(5) * 1000L
            delayMinutes != null && delayMinutes > 0 -> now + delayMinutes * 60_000L
            hour != null -> {
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                    set(Calendar.MINUTE, (minute ?: 0).coerceIn(0, 59))
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
                }
                cal.timeInMillis
            }
            else -> return ToolOutcome(false, "Reminder ka time ya minute batao, jaise '15 minute me chai'.")
        }

        val scheduled = withContext(Dispatchers.IO) {
            ReminderScheduler.schedule(context, reminderRepo(context), cleanTitle, triggerAtMs)
        }
        val timeLabel = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(triggerAtMs))
        val hasNotifPerm = PermissionHub.hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        val appNotifEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(false)
        val exactNote = if (scheduled.exactScheduled) "" else " (inexact timing)"
        return when {
            !hasNotifPerm || !appNotifEnabled -> ToolOutcome(
                ok = false,
                message = "Reminder '$cleanTitle' $timeLabel ke liye save kar diya$exactNote, lekin Notifications permission OFF hai — alert abhi nahi aayega. Settings me Notifications ON karo.",
                guided = true,
                missingPermission = "POST_NOTIFICATIONS",
            )
            !scheduled.exactScheduled -> ToolOutcome(
                ok = true,
                message = "Reminder '$cleanTitle' $timeLabel ke liye laga diya (inexact timing — bilkul exact time ke liye Permissions Center me Exact Alarms allow karo).",
                guided = true,
            )
            else -> ToolOutcome(true, "Reminder '$cleanTitle' $timeLabel ke liye laga diya.")
        }
    }

    private suspend fun openDialer(
        context: Context,
        phoneNumber: String,
        contactName: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val resolved = withContext(Dispatchers.IO) { resolvePhoneTarget(context, phoneNumber, contactName) }
        if (resolved.error != null) return resolved.error
        val clean = resolved.digits!!
        startSafeActivity(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")), isFollowUpStep)
        val label = resolved.displayLabel ?: clean
        return ToolOutcome(true, "$label ke liye dialer khol diya.", guided = true)
    }

    private suspend fun callNumber(
        context: Context,
        phoneNumber: String,
        contactName: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val resolved = withContext(Dispatchers.IO) { resolvePhoneTarget(context, phoneNumber, contactName) }
        if (resolved.error != null) return resolved.error
        val clean = resolved.digits!!
        val label = resolved.displayLabel ?: clean
        return if (PermissionHub.hasPermission(context, Manifest.permission.CALL_PHONE)) {
            startSafeActivity(context, Intent(Intent.ACTION_CALL, Uri.parse("tel:$clean")), isFollowUpStep)
            ToolOutcome(true, "$label ko call laga diya.")
        } else {
            startSafeActivity(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")), isFollowUpStep)
            ToolOutcome(
                ok = false,
                message = "$label ke liye dialer khol diya (direct call ke liye Phone Call permission chahiye).",
                guided = true,
                missingPermission = "CALL_PHONE",
            )
        }
    }

    private suspend fun setDoNotDisturb(
        context: Context,
        enabledArg: String?,
        modeArg: String?,
    ): ToolOutcome {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            PermissionHub.openDndSettings(context)
            return ToolOutcome(
                ok = false,
                message = "Do Not Disturb ke liye notification policy access chahiye — settings khol di hai.",
                guided = true,
                missingPermission = "ACCESS_NOTIFICATION_POLICY",
            )
        }
        val mode = modeArg?.trim()?.lowercase(Locale.ROOT).orEmpty()
        fun filterForMode(raw: String): Int = when (raw) {
            "all", "off" -> NotificationManager.INTERRUPTION_FILTER_ALL
            "none" -> NotificationManager.INTERRUPTION_FILTER_NONE
            "alarms" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
            else -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
        }
        val explicitEnabled: Boolean? = when (enabledArg?.trim()?.lowercase(Locale.ROOT)) {
            "true", "on", "1" -> true
            "false", "off", "0" -> false
            else -> null
        }
        val filter = when {
            explicitEnabled == false -> NotificationManager.INTERRUPTION_FILTER_ALL
            explicitEnabled == true -> filterForMode(mode.ifBlank { "priority" })
            mode.isNotBlank() -> filterForMode(mode)
            nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL ->
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else -> NotificationManager.INTERRUPTION_FILTER_ALL
        }
        return try {
            nm.setInterruptionFilter(filter)
            delay(250L)
            val actual = nm.currentInterruptionFilter
            val turningOn = filter != NotificationManager.INTERRUPTION_FILTER_ALL
            if (actual == filter) {
                ToolOutcome(true, if (turningOn) "Do Not Disturb ON kar diya." else "Do Not Disturb OFF kar diya.")
            } else {
                val actualOn = actual != NotificationManager.INTERRUPTION_FILTER_ALL
                ToolOutcome(
                    ok = false,
                    message = "Do Not Disturb change verify nahi hua (abhi ${if (actualOn) "ON" else "OFF"} hai). Android 15+ pe active automatic schedule ya app rules manual override block kar sakte hain — Settings → Do Not Disturb check karo.",
                    guided = true,
                )
            }
        } catch (_: SecurityException) {
            PermissionHub.openDndSettings(context)
            ToolOutcome(
                ok = false,
                message = "Do Not Disturb ke liye notification policy access chahiye — settings khol di hai.",
                guided = true,
                missingPermission = "ACCESS_NOTIFICATION_POLICY",
            )
        }
    }

    private suspend fun composeSms(
        context: Context,
        phoneNumber: String,
        contactName: String,
        message: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val resolved = withContext(Dispatchers.IO) { resolvePhoneTarget(context, phoneNumber, contactName) }
        if (resolved.error != null) return resolved.error
        val clean = resolved.digits!!
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
            putExtra("sms_body", message)
        }
        startSafeActivity(context, intent, isFollowUpStep)
        val label = resolved.displayLabel ?: clean
        return ToolOutcome(true, "$label ke liye SMS likh diya — send aap tap kar do.", guided = true)
    }

    private suspend fun openWhatsAppChat(
        context: Context,
        phoneNumber: String,
        contactName: String,
        message: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val trimmedPhone = phoneNumber.trim()
        val trimmedName = contactName.trim()
        if (trimmedPhone.isBlank() && trimmedName.isBlank()) {
            return openApp(context, "whatsapp", isFollowUpStep)
        }
        val resolved = withContext(Dispatchers.IO) { resolvePhoneTarget(context, trimmedPhone, trimmedName) }
        if (resolved.error != null) return resolved.error
        val digits = normalizeWhatsAppNumber(resolved.digits!!)
        if (digits.isBlank()) return ToolOutcome(false, "WhatsApp ke liye valid phone number nahi mila.")
        val label = resolved.displayLabel ?: digits
        val encodedMessage = URLEncoder.encode(message, "UTF-8")
        val url = "https://wa.me/$digits" + if (message.isNotBlank()) "?text=$encodedMessage" else ""
        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.whatsapp")
        }
        val openedInApp = try {
            startSafeActivity(context, appIntent, isFollowUpStep)
            true
        } catch (b: BackgroundLaunchBlockedException) {
            throw b
        } catch (_: Exception) {
            false
        }
        if (openedInApp) {
            return ToolOutcome(true, "WhatsApp pe $label ka chat khol diya — send aap tap kar do.", guided = true)
        }
        val webOpened = try {
            startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), isFollowUpStep)
            true
        } catch (b: BackgroundLaunchBlockedException) {
            throw b
        } catch (_: Exception) {
            false
        }
        return if (webOpened) {
            ToolOutcome(
                ok = true,
                message = "WhatsApp app install nahi mila — browser me $label ka WhatsApp chat khol diya.",
                guided = true,
            )
        } else {
            ToolOutcome(false, "WhatsApp app ya browser nahi mila — chat nahi khol saka.")
        }
    }

    private fun findContact(context: Context, nameQuery: String): ToolOutcome {
        if (!PermissionHub.hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            return ToolOutcome(
                ok = false,
                message = "Contacts dekhne ke liye Contacts permission chahiye — Permissions Center me allow karo.",
                missingPermission = "CONTACTS",
            )
        }
        val query = nameQuery.trim()
        if (query.isEmpty()) return ToolOutcome(false, "Contact ka naam batao.")
        val matches = queryContacts(context, query)
        return if (matches.isEmpty()) {
            ToolOutcome(false, "'$query' naam ka koi contact nahi mila.")
        } else {
            ToolOutcome(true, matches.joinToString("\n") { "${it.first}: ${it.second}" })
        }
    }

    private data class ResolvedPhoneTarget(
        val digits: String? = null,
        val displayLabel: String? = null,
        val error: ToolOutcome? = null,
    )

    private fun resolvePhoneTarget(
        context: Context,
        rawPhone: String,
        rawName: String,
    ): ResolvedPhoneTarget {
        val phoneCandidate = rawPhone.trim().replace(Regex("""[\s()-]"""), "")
        if (isDirectPhoneNumber(phoneCandidate)) {
            val directDigits = phoneCandidate.replace(Regex("""[^0-9+*#]"""), "")
            return ResolvedPhoneTarget(digits = directDigits, displayLabel = rawName.ifBlank { null })
        }
        val lookupName = rawName.ifBlank { rawPhone }.trim()
        if (lookupName.isBlank()) {
            return ResolvedPhoneTarget(error = ToolOutcome(false, "Phone number ya contact naam batao."))
        }
        if (!PermissionHub.hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            return ResolvedPhoneTarget(
                error = ToolOutcome(
                    ok = false,
                    message = "'$lookupName' dhundhne ke liye Contacts permission chahiye.",
                    missingPermission = "CONTACTS",
                ),
            )
        }
        val matches = queryContacts(context, lookupName)
        return when {
            matches.isEmpty() -> ResolvedPhoneTarget(
                error = ToolOutcome(false, "'$lookupName' naam ka contact nahi mila."),
            )
            matches.size == 1 -> {
                val (name, number) = matches.first()
                ResolvedPhoneTarget(
                    digits = number.replace(Regex("""[^0-9+*#]"""), ""),
                    displayLabel = name,
                )
            }
            else -> {
                val list = matches.take(4).joinToString(", ") { "${it.first} (${it.second})" }
                ResolvedPhoneTarget(
                    error = ToolOutcome(
                        ok = false,
                        message = "Kai contacts mile: $list. Kaunse number pe karun?",
                        guided = true,
                    ),
                )
            }
        }
    }

    private fun queryContacts(context: Context, query: String): List<Pair<String, String>> {
        val matches = linkedMapOf<String, Pair<String, String>>()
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
                val norm = num.replace(Regex("""\s+"""), "")
                if (name.isNotEmpty() && norm.isNotEmpty()) {
                    matches.putIfAbsent("$name|$norm", name to num)
                }
            }
        }
        return matches.values.toList()
    }

    private fun readClipboard(context: Context): ToolOutcome {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = manager.primaryClip
        if (clip == null || clip.itemCount == 0) {
            return ToolOutcome(
                false,
                "Clipboard khali hai ya Android ne background me clipboard access block kiya — app foreground me dobara try karo.",
            )
        }
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return ToolOutcome(false, "Clipboard me koi text nahi hai.")
        // Never expose clipboard contents to the LLM or TTS: they may contain OTPs, passwords or private text.
        return ToolOutcome(
            true,
            "Clipboard me text maujood hai (${text.length} characters). Privacy ke liye content read ya speak nahi kiya — chahiye to khud paste kar lo.",
        )
    }

    private fun getBatteryInfo(context: Context): ToolOutcome {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val powerMgr = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val saverOn = powerMgr.isPowerSaveMode

        val chargeStr = when {
            status == BatteryManager.BATTERY_STATUS_FULL -> "Full"
            status == BatteryManager.BATTERY_STATUS_CHARGING -> when (plugged) {
                BatteryManager.BATTERY_PLUGGED_AC -> "AC charging"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB charging"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless charging"
                else -> "Charging"
            }
            else -> "Discharging"
        }
        val tempPart = if (tempTenths > 0) ", %.1f°C".format(tempTenths / 10.0) else ""
        val saverPart = if (saverOn) ", Battery Saver ON" else ""
        return if (pct >= 0) {
            ToolOutcome(true, "Battery $pct% hai ($chargeStr$tempPart$saverPart).")
        } else {
            ToolOutcome(false, "Battery reading nahi mil paayi.")
        }
    }

    private fun getDeviceStatus(context: Context): ToolOutcome {
        val batMsg = getBatteryInfo(context).message
        val actMgr = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actMgr.getMemoryInfo(memInfo)
        val availRamGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeStorageGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        val totalStorageGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)

        return ToolOutcome(
            true,
            "$batMsg | Free RAM: %.2f/%.2f GB | Free Storage: %.1f/%.1f GB".format(
                availRamGb,
                totalRamGb,
                freeStorageGb,
                totalStorageGb,
            ),
        )
    }

    private fun openUrlOrSearch(
        context: Context,
        queryOrUrl: String,
        isFollowUpStep: Boolean,
    ): ToolOutcome {
        val trimmed = queryOrUrl.trim()
        if (trimmed.isEmpty()) return ToolOutcome(false, "URL ya search query batao.")
        val url = validateOpenUrl(trimmed)
            ?: return ToolOutcome(false, "Unsafe URL scheme allowed nahi hai.")
        return try {
            startSafeActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), isFollowUpStep)
            ToolOutcome(true, "Browser me khol diya: $url")
        } catch (_: ActivityNotFoundException) {
            ToolOutcome(false, "Is phone me koi browser nahi mila.")
        }
    }

    private fun rememberFact(context: Context, fact: String, category: String): ToolOutcome {
        val clean = fact.trim()
        if (clean.length < 3) return ToolOutcome(false, "Kya yaad rakhna hai, detail batao.")
        if (MemoryEngine.isSensitiveSecret(clean)) {
            return ToolOutcome(false, "Passwords, PIN, aur OTP memory me save nahi kar sakti.")
        }
        val saved = memoryRepo(context).saveFact(
            fact = clean,
            category = category.ifBlank { MemoryEngine.inferCategory(clean) },
            source = "tool",
        )
        if (saved.id < 0L) {
            return ToolOutcome(false, "Yeh memory policy ke karan save nahi ki gayi.")
        }
        return ToolOutcome(true, "Yaad rakh liya: ${saved.fact}")
    }

    private fun forgetFact(context: Context, query: String, id: Long?, all: Boolean): ToolOutcome {
        val repo = memoryRepo(context)
        if (all) {
            repo.clearAll()
            return ToolOutcome(true, "Saari saved memories delete kar di.")
        }
        if (id != null && id > 0L) {
            val count = repo.delete(id)
            return if (count > 0) ToolOutcome(true, "Memory delete kar di.")
            else ToolOutcome(false, "Memory id $id nahi mili.")
        }
        val clean = query.trim()
        if (clean.isEmpty()) return ToolOutcome(false, "Kaunsi memory delete karni hai, keyword batao.")
        val matches = repo.findMatching(clean)
        return when {
            matches.isEmpty() -> ToolOutcome(false, "'$clean' se milti koi memory nahi mili.")
            matches.size == 1 -> {
                val target = matches.first()
                repo.delete(target.id)
                ToolOutcome(true, "Memory bhula di: ${target.fact}")
            }
            else -> {
                val exact = matches.firstOrNull { it.fact.equals(clean, ignoreCase = true) }
                if (exact != null) {
                    repo.delete(exact.id)
                    ToolOutcome(true, "Memory bhula di: ${exact.fact}")
                } else {
                    val preview = matches.take(3).joinToString("; ") { it.fact.take(40) }
                    ToolOutcome(false, "Kai memories mili ($preview) — thoda aur specific batao.", guided = true)
                }
            }
        }
    }

    private fun listMemories(context: Context, query: String): ToolOutcome {
        val all = memoryRepo(context).list().filterNot { MemoryEngine.isLegacyRomanceFact(it) }
        val clean = query.trim()
        val filtered = if (clean.isEmpty()) all else all.filter { it.fact.contains(clean, ignoreCase = true) }
        return if (filtered.isEmpty()) {
            ToolOutcome(true, if (clean.isEmpty()) "Abhi koi memory saved nahi hai." else "'$clean' se milti koi memory nahi mili.")
        } else {
            val preview = filtered.take(12).joinToString("\n") { "- ${it.fact}" }
            ToolOutcome(true, "Saved memories (${filtered.size}):\n$preview")
        }
    }

    private fun saveNote(context: Context, title: String, content: String): ToolOutcome {
        val cleanContent = content.trim()
        if (cleanContent.isBlank()) return ToolOutcome(false, "Note me kya likhna hai batao.")
        if (MemoryEngine.isSensitiveSecret("$title $cleanContent")) {
            return ToolOutcome(false, "Passwords, PIN, OTP ya API keys note me save nahi kar sakti.")
        }
        val saved = notesRepo(context).save(title = title.trim(), content = cleanContent)
        val preview = (saved.title.ifBlank { saved.content }).take(60)
        return ToolOutcome(true, "Note save kar liya: $preview")
    }

    private fun listNotes(context: Context, query: String): ToolOutcome {
        val notes = notesRepo(context).list(query)
        return if (notes.isEmpty()) {
            ToolOutcome(true, if (query.isBlank()) "Abhi koi note saved nahi hai." else "'$query' se milta koi note nahi mila.")
        } else {
            val lines = notes.take(10).joinToString("\n") { note ->
                val head = if (note.title.isNotBlank()) "${note.title}: " else ""
                "- [${note.id}] $head${note.content.take(80)}"
            }
            ToolOutcome(true, "Saved notes (${notes.size}):\n$lines")
        }
    }

    private fun deleteNote(context: Context, id: Long?, query: String, all: Boolean): ToolOutcome {
        val repo = notesRepo(context)
        if (all) {
            repo.clearAll()
            return ToolOutcome(true, "Saare notes delete kar diye.")
        }
        if (id != null && id > 0L) {
            val count = repo.delete(id)
            return if (count > 0) ToolOutcome(true, "Note #$id delete kar diya.")
            else ToolOutcome(false, "Note #$id nahi mila.")
        }
        val clean = query.trim()
        if (clean.isEmpty()) return ToolOutcome(false, "Kaunsa note delete karna hai, id ya keyword batao.")
        val matches = repo.list(clean)
        return when {
            matches.isEmpty() -> ToolOutcome(false, "'$clean' se milta koi note nahi mila.")
            matches.size == 1 -> {
                val target = matches.first()
                repo.delete(target.id)
                ToolOutcome(true, "Note delete kar diya: ${target.content.take(50)}")
            }
            else -> {
                val preview = matches.take(3).joinToString("; ") { "[${it.id}] ${it.content.take(30)}" }
                ToolOutcome(false, "Kai notes mile ($preview) — note id batao.", guided = true)
            }
        }
    }

    private fun db(context: Context): ReetDatabase =
        (context.applicationContext as? ReetApp)?.database ?: ReetDatabase(context)

    private fun memoryRepo(context: Context): MemoryRepository =
        (context.applicationContext as? ReetApp)?.memoryRepository ?: MemoryRepository(db(context))

    private fun notesRepo(context: Context): NotesRepository =
        (context.applicationContext as? ReetApp)?.notesRepository ?: NotesRepository(db(context))

    private fun reminderRepo(context: Context): ReminderRepository =
        (context.applicationContext as? ReetApp)?.reminderRepository ?: ReminderRepository(db(context))

    private fun resolvePackageForName(context: Context, key: String): Pair<String, String?> {
        val now = SystemClock.elapsedRealtime()
        val resolved = if (cachedLauncherPackages.isNotEmpty() && now - cachedLauncherAtMs < LAUNCHER_CACHE_TTL_MS) {
            cachedLauncherPackages
        } else {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            pm.queryIntentActivities(launcherIntent, 0).mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                label to pkg
            }.also { list ->
                if (list.isNotEmpty()) {
                    cachedLauncherPackages = list
                    cachedLauncherAtMs = now
                }
            }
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

    private fun isAppInForeground(): Boolean = runCatching {
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }.getOrDefault(true)

    private fun startSafeActivity(
        context: Context,
        intent: Intent,
        isFollowUpStep: Boolean = false,
    ) {
        val launchIntent = Intent(intent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        if (ReetAccessibilityService.launchActivity(launchIntent)) return
        val hasOverlay = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        val inForeground = isAppInForeground()
        if (!inForeground && !hasOverlay) {
            throw BackgroundLaunchBlockedException()
        }
        val directStarted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !inForeground && hasOverlay) {
                val opts = ActivityOptions.makeBasic()
                context.startActivity(launchIntent, opts.toBundle())
            } else {
                context.startActivity(launchIntent)
            }
            true
        }.getOrDefault(false)
        if (directStarted) return

        if (hasOverlay) {
            val piStarted = runCatching {
                val pi = PendingIntent.getActivity(
                    context,
                    (SystemClock.elapsedRealtime() and 0x7FFF).toInt(),
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                        )
                    pi.send(context, 0, null, null, null, null, opts.toBundle())
                } else {
                    pi.send()
                }
                true
            }.getOrDefault(false)
            if (piStarted) return
        }

        if (isFollowUpStep || !inForeground) {
            throw BackgroundLaunchBlockedException()
        }
        context.startActivity(launchIntent)
    }
}

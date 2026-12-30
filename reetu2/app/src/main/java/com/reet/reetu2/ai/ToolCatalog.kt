package com.reet.reetu2.ai

import java.util.Locale

enum class RiskTier {
    /** Read-only / safe UI nav / settings panel / local remember. */
    T0_AUTO,

    /** Safe reversible device control or local note/reminder creation. */
    T1_AUTO_SAFE,

    /** Sensitive action requiring explicit user confirmation first (call, send, wipe). */
    T2_CONFIRM,

    /** Disallowed security/root/password actions — always refused. */
    T3_REFUSE,
}

enum class ToolPermission {
    NONE,
    ACCESSIBILITY,
    WRITE_SETTINGS,
    DND_ACCESS,
    DEVICE_ADMIN,
    CAMERA,
    CONTACTS,
    CONTACTS_WRITE,
    CALENDAR,
    CALENDAR_WRITE,
    NOTIFICATION_LISTENER,
    CALL_PHONE,
    NOTIFICATIONS,
}

data class ToolSpec(
    val name: String,
    val title: String,
    val description: String,
    val argsSchema: String,
    val argKeys: List<String>,
    val riskTier: RiskTier,
    val requiredPermission: ToolPermission = ToolPermission.NONE,
    val fallbackPermission: ToolPermission? = null,
    val exposeToLlm: Boolean = true,
    val needsObservation: Boolean = false,
)

/**
 * Single source of truth for every phone, settings, memory, note, and reminder tool
 * supported by Reetu2.0. ChatEngine prompt generation, ActionGate, and
 * PhoneControlManager parity tests all read from this catalog.
 */
object ToolCatalog {

    val executableTools: List<ToolSpec> = listOf(
        ToolSpec(
            name = "wait",
            title = "Wait",
            description = "Pause briefly for UI transition before reading screen again.",
            argsSchema = "{\"ms\": \"700\"}",
            argKeys = listOf("ms"),
            riskTier = RiskTier.T0_AUTO,
            needsObservation = true,
        ),
        ToolSpec(
            name = "done",
            title = "Finish task",
            description = "Mark multi-step task finished with a short summary.",
            argsSchema = "{\"summary\": \"Completed\"}",
            argKeys = listOf("summary"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "open_app",
            title = "Open app",
            description = "Open an installed app by name or alias.",
            argsSchema = "{\"app\": \"YouTube|Instagram|WhatsApp|...\"}",
            argKeys = listOf("app", "name"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            needsObservation = true,
        ),
        ToolSpec(
            name = "close_app",
            title = "Close app",
            description = "Best-effort close background app + go home, or dismiss current app from Recents.",
            argsSchema = "{\"app\": \"app name or empty for current app\"}",
            argKeys = listOf("app", "name"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "list_apps",
            title = "List apps",
            description = "List installed launchable apps, optionally filtered.",
            argsSchema = "{\"filter\": \"optional search\"}",
            argKeys = listOf("filter"),
            riskTier = RiskTier.T0_AUTO,
            needsObservation = true,
        ),
        ToolSpec(
            name = "play_youtube",
            title = "Play on YouTube",
            description = "Play a song or video directly on YouTube.",
            argsSchema = "{\"query\": \"song or video name\"}",
            argKeys = listOf("query", "song"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "play_spotify",
            title = "Play on Spotify",
            description = "Open Spotify search/playback for a song or artist.",
            argsSchema = "{\"query\": \"song or artist\"}",
            argKeys = listOf("query"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "read_screen",
            title = "Read screen",
            description = "Read visible UI elements (password fields are masked).",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T0_AUTO,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "tap_text",
            title = "Tap text",
            description = "Tap a visible button or text label on screen.",
            argsSchema = "{\"text\": \"visible label\", \"long_press\": \"false|true\"}",
            argKeys = listOf("text", "label", "long_press"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "tap_node",
            title = "Tap UI node",
            description = "Tap UI element by node index from read_screen.",
            argsSchema = "{\"index\": \"0\", \"long_press\": \"false|true\"}",
            argKeys = listOf("index", "label", "long_press"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "tap_xy",
            title = "Tap coordinates",
            description = "Tap screen at exact (x, y) pixel coordinates (fallback when semantic target unavailable).",
            argsSchema = "{\"x\": \"540\", \"y\": \"960\", \"long_press\": \"false|true\"}",
            argKeys = listOf("x", "y", "long_press"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "long_press",
            title = "Long press",
            description = "Long-press a UI element by text, node index, or coordinates.",
            argsSchema = "{\"text\": \"visible label\", \"index\": \"\", \"x\": \"\", \"y\": \"\"}",
            argKeys = listOf("text", "label", "index", "x", "y"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "tap_region",
            title = "Tap region",
            description = "Tap named screen region (center, top, bottom, left, right).",
            argsSchema = "{\"region\": \"center|top|bottom|left|right\"}",
            argKeys = listOf("region"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "scroll",
            title = "Scroll screen",
            description = "Scroll current list or screen up or down.",
            argsSchema = "{\"direction\": \"down|up\"}",
            argKeys = listOf("direction"),
            riskTier = RiskTier.T0_AUTO,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "swipe",
            title = "Swipe screen",
            description = "Swipe in a direction or between coordinates.",
            argsSchema = "{\"direction\": \"up|down|left|right\"}",
            argKeys = listOf("direction", "x1", "y1", "x2", "y2"),
            riskTier = RiskTier.T0_AUTO,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "type_text",
            title = "Type text",
            description = "Type or replace text in an input field (blocked on password fields; submit=true requires confirmation).",
            argsSchema = "{\"text\": \"message\", \"target\": \"optional field label\", \"index\": \"\", \"append\": \"false|true\", \"submit\": \"false|true\"}",
            argKeys = listOf("text", "target", "index", "append", "submit"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "press_send",
            title = "Press send",
            description = "Submit active input or tap Send button (requires user confirmation).",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T2_CONFIRM,
            requiredPermission = ToolPermission.ACCESSIBILITY,
        ),
        ToolSpec(
            name = "global_action",
            title = "System navigation",
            description = "Perform system navigation or action.",
            argsSchema = "{\"action\": \"back|home|recents|notifications|quick_settings|screenshot|lock_screen\"}",
            argKeys = listOf("action"),
            riskTier = RiskTier.T0_AUTO,
            requiredPermission = ToolPermission.ACCESSIBILITY,
        ),
        ToolSpec(
            name = "android_control",
            title = "Android Control (Unified)",
            description = "Unified Android control tool (launch_app, get_screen, tap, double_tap, long_press, swipe, scroll, type_text, key, press_back, press_home, recents, notifications, quick_settings, screenshot, wait, get_device_state, run_plan).",
            argsSchema = "{\"action\": \"tap|type_text|launch_app|get_screen|swipe|scroll|key|screenshot|wait|get_device_state|run_plan\", \"target\": \"\", \"x\": \"\", \"y\": \"\", \"text\": \"\", \"direction\": \"down|up|left|right\", \"key\": \"\", \"clear\": \"false\", \"enter\": \"false\", \"method\": \"auto|set_text|paste|ime\", \"plan\": \"\"}",
            argKeys = listOf(
                "action", "target", "app", "name", "x", "y", "from_x", "from_y", "to_x", "to_y",
                "text", "direction", "key", "speed", "index", "clear", "enter", "submit", "append",
                "double", "long_press_ms", "method", "plan", "ms", "quality", "is_password",
            ),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "capture_screenshot",
            title = "Capture screenshot",
            description = "Capture an on-demand visual screenshot via Accessibility (blocked on password, OTP, payment, or secure screens) when UI labels alone are unclear.",
            argsSchema = "{\"quality\": \"0.65\"}",
            argKeys = listOf("quality"),
            riskTier = RiskTier.T0_AUTO,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "press_key",
            title = "Press key",
            description = "Press an Android input or system key (enter, backspace, tab, space, up, down, left, right, ctrl+a, ctrl+c, ctrl+v, back, home, recents, notifications, quick_settings, screenshot).",
            argsSchema = "{\"key\": \"enter|backspace|tab|space|ctrl+a|ctrl+c|ctrl+v|back|home\"}",
            argKeys = listOf("key"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "run_ui_plan",
            title = "Run UI plan",
            description = "Execute a deterministic multi-step ADVPILOT 1 UI plan (HOME, OPEN, TAP, SEE, BACK, SCROLL UP|DOWN, WAIT, TYPE, ENTER).",
            argsSchema = "{\"plan\": \"ADVPILOT 1\\nOPEN Settings\\nSEE Wi-Fi\\nEND\"}",
            argKeys = listOf("plan"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.ACCESSIBILITY,
            needsObservation = true,
        ),
        ToolSpec(
            name = "lock_device",
            title = "Lock screen",
            description = "Lock the phone screen via Device Admin or Accessibility fallback.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.DEVICE_ADMIN,
            fallbackPermission = ToolPermission.ACCESSIBILITY,
        ),
        ToolSpec(
            name = "toggle_flashlight",
            title = "Flashlight",
            description = "Turn camera torch ON or OFF.",
            argsSchema = "{\"enabled\": \"true|false\"}",
            argKeys = listOf("enabled"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.CAMERA,
        ),
        ToolSpec(
            name = "set_volume",
            title = "Set volume",
            description = "Adjust or set volume on media, ring, alarm, or notification stream.",
            argsSchema = "{\"stream\": \"media|ring|alarm|notification\", \"action\": \"up|down|mute|unmute|max|status\", \"percent\": \"70\"}",
            argKeys = listOf("stream", "action", "percent"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "set_brightness",
            title = "Set brightness",
            description = "Set screen brightness % or adjust relatively (action=up|down).",
            argsSchema = "{\"percent\": \"50\", \"action\": \"up|down\", \"delta\": \"20\"}",
            argKeys = listOf("percent", "action", "delta"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.WRITE_SETTINGS,
        ),
        ToolSpec(
            name = "set_dnd",
            title = "Do Not Disturb",
            description = "Turn Do Not Disturb ON or OFF.",
            argsSchema = "{\"enabled\": \"true|false\", \"mode\": \"all|priority|none\"}",
            argKeys = listOf("enabled", "mode"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.DND_ACCESS,
        ),
        ToolSpec(
            name = "set_auto_rotate",
            title = "Auto-rotate",
            description = "Turn screen auto-rotation ON or OFF.",
            argsSchema = "{\"enabled\": \"true|false|toggle\"}",
            argKeys = listOf("enabled"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.WRITE_SETTINGS,
        ),
        ToolSpec(
            name = "set_screen_timeout",
            title = "Screen timeout",
            description = "Set screen off timeout in seconds (clamped 15s to 600s).",
            argsSchema = "{\"seconds\": \"60\"}",
            argKeys = listOf("seconds", "minutes"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.WRITE_SETTINGS,
        ),
        ToolSpec(
            name = "set_ringer_mode",
            title = "Ringer mode",
            description = "Switch phone ringer to silent, vibrate, or normal.",
            argsSchema = "{\"mode\": \"silent|vibrate|normal\"}",
            argKeys = listOf("mode"),
            riskTier = RiskTier.T1_AUTO_SAFE,
            requiredPermission = ToolPermission.DND_ACCESS,
        ),
        ToolSpec(
            name = "quick_toggle",
            title = "Quick toggle (guided)",
            description = "Guided toggle via Quick Settings accessibility + verified state, or opens exact Settings panel.",
            argsSchema = "{\"setting\": \"wifi|bluetooth|mobile_data|airplane|hotspot|location\", \"enabled\": \"true|false|toggle\"}",
            argKeys = listOf("setting", "enabled"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "media_control",
            title = "Media playback",
            description = "Control the active music/media app via MediaSession (play, pause, next, previous, stop).",
            argsSchema = "{\"command\": \"play|pause|next|previous|stop\"}",
            argKeys = listOf("command"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "play_music",
            title = "Play music",
            description = "Search local audio and play in the phone's music app, or resume the active song. Falls back to YouTube search.",
            argsSchema = "{\"query\": \"song or artist\", \"app\": \"optional music app\"}",
            argKeys = listOf("query", "app"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "now_playing",
            title = "Now playing",
            description = "Read the current music/media session title, artist, app and play state.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T0_AUTO,
            requiredPermission = ToolPermission.NOTIFICATION_LISTENER,
        ),
        ToolSpec(
            name = "open_settings",
            title = "Open settings",
            description = "Open an Android Settings panel or screen.",
            argsSchema = "{\"panel\": \"wifi|bluetooth|internet|volume|display|accessibility|keyboard|notifications|dnd|battery|location|hotspot|airplane|apps\"}",
            argKeys = listOf("panel"),
            riskTier = RiskTier.T0_AUTO,
            needsObservation = true,
        ),
        ToolSpec(
            name = "set_alarm",
            title = "Set alarm",
            description = "Open/set an alarm clock entry.",
            argsSchema = "{\"hour\": \"7\", \"minute\": \"30\", \"message\": \"Wake up\"}",
            argKeys = listOf("hour", "minute", "message"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "set_timer",
            title = "Set timer",
            description = "Start a countdown timer.",
            argsSchema = "{\"seconds\": \"120\", \"message\": \"Timer\"}",
            argKeys = listOf("seconds", "message"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "create_calendar_event",
            title = "Calendar event",
            description = "Save an event directly into the primary calendar when Calendar permission is granted; otherwise open prefilled Calendar insert screen.",
            argsSchema = "{\"title\": \"Meeting\", \"hour\": \"15\", \"minute\": \"0\", \"days_from_today\": \"0\", \"duration_minutes\": \"60\", \"description\": \"\"}",
            argKeys = listOf("title", "hour", "minute", "days_from_today", "duration_minutes", "description"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "query_calendar",
            title = "Read calendar",
            description = "List upcoming calendar events for the next N days, optionally filtered by keyword.",
            argsSchema = "{\"days\": \"7\", \"query\": \"optional keyword\"}",
            argKeys = listOf("days", "query"),
            riskTier = RiskTier.T0_AUTO,
            requiredPermission = ToolPermission.CALENDAR,
        ),
        ToolSpec(
            name = "set_reminder",
            title = "Set reminder",
            description = "Schedule a persistent local notification reminder.",
            argsSchema = "{\"title\": \"Call mom\", \"delay_minutes\": \"15\", \"hour\": \"\", \"minute\": \"\"}",
            argKeys = listOf("title", "delay_minutes", "hour", "minute", "time_millis"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "dial_number",
            title = "Open dialer",
            description = "Open phone dialer prefilled with a number or contact name.",
            argsSchema = "{\"phone\": \"9876543210\", \"name\": \"optional contact\"}",
            argKeys = listOf("phone", "name"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "call_number",
            title = "Call number",
            description = "Start a direct phone call (requires user confirmation first).",
            argsSchema = "{\"phone\": \"9876543210\", \"name\": \"optional contact\"}",
            argKeys = listOf("phone", "name"),
            riskTier = RiskTier.T2_CONFIRM,
            requiredPermission = ToolPermission.CALL_PHONE,
        ),
        ToolSpec(
            name = "compose_sms",
            title = "Compose SMS",
            description = "Open SMS composer prefilled with recipient & text (user taps send).",
            argsSchema = "{\"phone\": \"9876543210\", \"name\": \"optional contact\", \"message\": \"hi\"}",
            argKeys = listOf("phone", "name", "message"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "open_whatsapp",
            title = "Open WhatsApp chat",
            description = "Open WhatsApp chat prefilled with text (user taps send).",
            argsSchema = "{\"phone\": \"919876543210\", \"name\": \"optional contact\", \"message\": \"hi\"}",
            argKeys = listOf("phone", "name", "message"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "find_contact",
            title = "Find contact",
            description = "Look up phone numbers and email addresses matching a contact name.",
            argsSchema = "{\"name\": \"Rahul\"}",
            argKeys = listOf("name"),
            riskTier = RiskTier.T0_AUTO,
            requiredPermission = ToolPermission.CONTACTS,
        ),
        ToolSpec(
            name = "add_contact",
            title = "Save contact",
            description = "Save a new contact with name, phone and/or email (requires user confirmation).",
            argsSchema = "{\"name\": \"Rahul\", \"phone\": \"9876543210\", \"email\": \"rahul@example.com\"}",
            argKeys = listOf("name", "phone", "email"),
            riskTier = RiskTier.T2_CONFIRM,
            requiredPermission = ToolPermission.CONTACTS_WRITE,
        ),
        ToolSpec(
            name = "compose_email",
            title = "Compose email",
            description = "Open the email app composer prefilled with recipient, subject and body (user taps Send).",
            argsSchema = "{\"to\": \"name@example.com\", \"name\": \"optional contact\", \"subject\": \"Subject\", \"body\": \"Message\"}",
            argKeys = listOf("to", "name", "subject", "body"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "read_clipboard",
            title = "Read clipboard",
            description = "Read current text on the clipboard.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "device_status",
            title = "Device status",
            description = "Report battery level, free RAM, and free storage.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "get_battery",
            title = "Battery info",
            description = "Report battery %, charging state, temperature, and battery saver.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "run_terminal",
            title = "Run Termux command",
            description = "Run a shell command inside the Termux app sandbox through the official Termux RUN_COMMAND API and return exit code, stdout and stderr. Always requires user confirmation. Root/su, ADB, Shizuku and system tampering are refused. Needs Termux installed, Reetu2 RUN_COMMAND permission, and allow-external-apps=true in Termux.",
            argsSchema = "{\"command\": \"ls -la\", \"workdir\": \"~\", \"timeout_sec\": \"30\"}",
            argKeys = listOf("command", "workdir", "timeout_sec"),
            riskTier = RiskTier.T2_CONFIRM,
        ),
        ToolSpec(
            name = "open_url",
            title = "Open URL or search",
            description = "Open a web URL or Google search in browser.",
            argsSchema = "{\"url\": \"https://...\", \"query\": \"optional search\"}",
            argKeys = listOf("url", "query"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "find_files",
            title = "Find files",
            description = "Search device files (downloads, media, documents) by name and type.",
            argsSchema = "{\"query\": \"report\", \"type\": \"any|image|audio|video|document\"}",
            argKeys = listOf("query", "type"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "remember_fact",
            title = "Save memory",
            description = "Save an explicit user fact, preference, routine, or person to local memory.",
            argsSchema = "{\"fact\": \"User office starts at 10 AM\", \"category\": \"about|preference|routine|people|general\"}",
            argKeys = listOf("fact", "category"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "forget_fact",
            title = "Delete memory",
            description = "Delete a matching saved memory (all=true requires confirmation).",
            argsSchema = "{\"query\": \"coffee\", \"id\": \"\", \"all\": \"false\"}",
            argKeys = listOf("query", "id", "all"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "list_memories",
            title = "List memories",
            description = "Show saved local memories, optionally filtered.",
            argsSchema = "{\"query\": \"optional filter\"}",
            argKeys = listOf("query"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "save_note",
            title = "Save note",
            description = "Save a local note to SQLite storage.",
            argsSchema = "{\"title\": \"optional title\", \"content\": \"doodh aur bread lana hai\"}",
            argKeys = listOf("title", "content"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
        ToolSpec(
            name = "list_notes",
            title = "List notes",
            description = "List saved local notes, optionally filtered.",
            argsSchema = "{\"query\": \"optional filter\"}",
            argKeys = listOf("query"),
            riskTier = RiskTier.T0_AUTO,
        ),
        ToolSpec(
            name = "delete_note",
            title = "Delete note",
            description = "Delete a saved note by id or query (all=true requires confirmation).",
            argsSchema = "{\"id\": \"1\", \"query\": \"optional filter\", \"all\": \"false\"}",
            argKeys = listOf("id", "query", "all"),
            riskTier = RiskTier.T1_AUTO_SAFE,
        ),
    )

    val blockedTools: List<ToolSpec> = listOf(
        ToolSpec(
            name = "read_password",
            title = "Read password",
            description = "Blocked: cannot read passwords or OTP fields.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T3_REFUSE,
            exposeToLlm = false,
        ),
        ToolSpec(
            name = "run_root",
            title = "Root command",
            description = "Blocked: root/su is unsupported.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T3_REFUSE,
            exposeToLlm = false,
        ),
        ToolSpec(
            name = "adb_command",
            title = "ADB command",
            description = "Blocked: ADB/Shizuku is unsupported.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T3_REFUSE,
            exposeToLlm = false,
        ),
        ToolSpec(
            name = "bypass_security",
            title = "Bypass security",
            description = "Blocked: security controls cannot be bypassed.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T3_REFUSE,
            exposeToLlm = false,
        ),
        ToolSpec(
            name = "disable_device_admin",
            title = "Disable Device Admin",
            description = "Blocked: disabling Device Admin must be done manually.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T3_REFUSE,
            exposeToLlm = false,
        ),
        ToolSpec(
            name = "send_sms_silent",
            title = "Silent SMS",
            description = "Blocked: SMS must be composed and confirmed by the user.",
            argsSchema = "{}",
            argKeys = emptyList(),
            riskTier = RiskTier.T3_REFUSE,
            exposeToLlm = false,
        ),
    )

    private val executableByName: Map<String, ToolSpec> = executableTools.associateBy { it.name }
    private val allByName: Map<String, ToolSpec> = (executableTools + blockedTools).associateBy { it.name }

    val executableToolNames: Set<String> = executableByName.keys
    val observationTools: Set<String> = executableTools.filter { it.needsObservation }.mapTo(mutableSetOf()) { it.name }

    private val alwaysAllowedFallbacks: Set<String> = setOf("device_status", "get_battery", "open_settings")

    fun find(toolName: String): ToolSpec? =
        allByName[toolName.trim().lowercase(Locale.ROOT)]

    fun titleFor(toolName: String): String =
        find(toolName)?.title ?: toolName.replace('_', ' ').replaceFirstChar { it.uppercase() }

    /**
     * Returns tools allowed for LLM prompting.
     * Never returns T3_REFUSE tools. When [grantedPermissions] is provided,
     * filters out tools whose required (and fallback) permissions are missing,
     * while always keeping safe fallbacks (`device_status`, `get_battery`, `open_settings`).
     */
    fun llmAllowedTools(grantedPermissions: Set<ToolPermission>? = null): List<ToolSpec> =
        executableTools.filter { spec ->
            if (!spec.exposeToLlm || spec.riskTier == RiskTier.T3_REFUSE) return@filter false
            if (grantedPermissions == null || spec.name in alwaysAllowedFallbacks) return@filter true
            spec.requiredPermission == ToolPermission.NONE ||
                spec.requiredPermission in grantedPermissions ||
                (spec.fallbackPermission != null && spec.fallbackPermission in grantedPermissions)
        }

    fun permissionsFromSummary(summary: String): Set<ToolPermission>? {
        if (summary.isBlank()) return null
        val granted = mutableSetOf(ToolPermission.NONE)
        val pairs = summary.split(',')
        for (raw in pairs) {
            val parts = raw.split('=')
            if (parts.size != 2) continue
            val key = parts[0].trim().lowercase(Locale.ROOT)
            val isOn = parts[1].trim().equals("on", ignoreCase = true) ||
                parts[1].trim().equals("true", ignoreCase = true)
            if (!isOn) continue
            when (key) {
                "accessibility" -> granted.add(ToolPermission.ACCESSIBILITY)
                "deviceadmin" -> granted.add(ToolPermission.DEVICE_ADMIN)
                "writesettings" -> granted.add(ToolPermission.WRITE_SETTINGS)
                "dnd", "dndaccess" -> granted.add(ToolPermission.DND_ACCESS)
                "camera" -> granted.add(ToolPermission.CAMERA)
                "contacts" -> granted.add(ToolPermission.CONTACTS)
                "contactswrite" -> granted.add(ToolPermission.CONTACTS_WRITE)
                "calendar" -> granted.add(ToolPermission.CALENDAR)
                "calendarwrite" -> granted.add(ToolPermission.CALENDAR_WRITE)
                "notificationlistener", "mediasession" -> granted.add(ToolPermission.NOTIFICATION_LISTENER)
                "callphone", "phone" -> granted.add(ToolPermission.CALL_PHONE)
                "notifications" -> granted.add(ToolPermission.NOTIFICATIONS)
            }
        }
        return granted
    }

    fun buildPromptSection(
        grantedPermissions: Set<ToolPermission>? = null,
        allowedToolsOverride: List<ToolSpec>? = null,
    ): String {
        val allowed = allowedToolsOverride ?: llmAllowedTools(grantedPermissions)
        return buildString {
            appendLine("Emit one or more tool tags in this exact JSON format alongside a short response:")
            appendLine("""[[REET_ACTION: {"tool": "<tool_name>", "args": {"key": "value"}}]]""")
            appendLine("Available tools:")
            allowed.forEach { spec ->
                val confirmNote = if (spec.riskTier == RiskTier.T2_CONFIRM) " [confirm first]" else ""
                appendLine("- ${spec.name} ${spec.argsSchema}: ${spec.description}$confirmNote")
            }
        }.trimEnd()
    }
}

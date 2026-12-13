package com.reet.assistant.plugins

import android.content.Context
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.ReetDatabase

data class ToolParamSpec(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = true,
)

data class PluginToolSpec(
    val name: String,
    val category: String,
    val description: String,
    val requiresConfirmation: Boolean,
    val params: List<ToolParamSpec>,
)

data class PendingPluginAction(
    val toolName: String,
    val summary: String,
    val argsMap: Map<String, String>,
)

object PluginRegistry {
    val PHONE_TOOLS = listOf(
        PluginToolSpec(
            name = "open_app",
            category = "phone",
            description = "Open an installed app on the phone (Instagram, WhatsApp, YouTube, Chrome, Spotify, Gmail, Maps, Camera, Settings).",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("app_name", "STRING", "Name of the app to open")),
        ),
        PluginToolSpec(
            name = "toggle_flashlight",
            category = "phone",
            description = "Turn the phone flashlight torch ON or OFF.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("enabled", "BOOLEAN", "true to turn ON, false to turn OFF")),
        ),
        PluginToolSpec(
            name = "get_device_status",
            category = "phone",
            description = "Get live phone battery percentage, charging state, free RAM, and free internal storage.",
            requiresConfirmation = false,
            params = emptyList(),
        ),
        PluginToolSpec(
            name = "find_contact",
            category = "phone",
            description = "Search saved phone contacts by name to find their phone number before calling, texting, or messaging on WhatsApp.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("name_query", "STRING", "Contact name or partial name to search")),
        ),
        PluginToolSpec(
            name = "set_alarm",
            category = "phone",
            description = "Open Android Alarm Clock to set an alarm at a specific 24-hour time.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("hour", "INTEGER", "Hour in 24-hour format (0-23)"),
                ToolParamSpec("minutes", "INTEGER", "Minutes (0-59)"),
                ToolParamSpec("message", "STRING", "Alarm label", required = false),
            ),
        ),
        PluginToolSpec(
            name = "set_timer",
            category = "phone",
            description = "Start a countdown timer in seconds.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("seconds", "INTEGER", "Duration in seconds"),
                ToolParamSpec("message", "STRING", "Timer label", required = false),
            ),
        ),
        PluginToolSpec(
            name = "create_calendar_event",
            category = "phone",
            description = "Open Android Calendar to schedule an event or reminder.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("title", "STRING", "Event title"),
                ToolParamSpec("hour", "INTEGER", "Start hour in 24-hour format (0-23)"),
                ToolParamSpec("minutes", "INTEGER", "Start minutes (0-59)"),
                ToolParamSpec("days_from_today", "INTEGER", "0 for today, 1 for tomorrow, etc.", required = false),
                ToolParamSpec("description", "STRING", "Event notes", required = false),
            ),
        ),
        PluginToolSpec(
            name = "read_clipboard",
            category = "phone",
            description = "Read the latest text currently copied to the phone clipboard.",
            requiresConfirmation = false,
            params = emptyList(),
        ),
        PluginToolSpec(
            name = "open_settings_panel",
            category = "phone",
            description = "Open a quick Android settings panel: wifi, internet, volume, bluetooth, or settings.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("panel", "STRING", "Panel name: wifi, internet, volume, bluetooth, or settings")),
        ),
        PluginToolSpec(
            name = "open_url_or_search",
            category = "phone",
            description = "Open a web URL or run a Google search in the browser.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("query_or_url", "STRING", "Full https:// URL or search query")),
        ),
        PluginToolSpec(
            name = "open_dialer",
            category = "phone",
            description = "Open the phone dialer with a number ready to call.",
            requiresConfirmation = true,
            params = listOf(ToolParamSpec("phone_number", "STRING", "Phone number to dial")),
        ),
        PluginToolSpec(
            name = "compose_sms",
            category = "phone",
            description = "Open SMS composer with a recipient number and message body.",
            requiresConfirmation = true,
            params = listOf(
                ToolParamSpec("phone_number", "STRING", "Recipient phone number"),
                ToolParamSpec("message", "STRING", "SMS message text"),
            ),
        ),
        PluginToolSpec(
            name = "open_whatsapp_chat",
            category = "phone",
            description = "Open a WhatsApp chat with a phone number and pre-filled message.",
            requiresConfirmation = true,
            params = listOf(
                ToolParamSpec("phone_number", "STRING", "Phone number with country code if possible (e.g. 9198...)"),
                ToolParamSpec("message", "STRING", "Message text to prefill"),
            ),
        ),
        PluginToolSpec(
            name = "list_installed_apps",
            category = "phone",
            description = "List installed launchable Android apps on the phone (optionally filtered by keyword).",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("filter", "STRING", "Optional partial app name filter", required = false)),
        ),
        PluginToolSpec(
            name = "control_media",
            category = "phone",
            description = "Control current playing music/video media directly: play, pause, toggle, next, previous, stop.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("command", "STRING", "play, pause, toggle, next, previous, or stop")),
        ),
        PluginToolSpec(
            name = "adjust_volume",
            category = "phone",
            description = "Check or adjust phone volume (media, ring, alarm, notification): up, down, mute, unmute, max, or exact percent 0-100.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("stream", "STRING", "media, ring, alarm, or notification", required = false),
                ToolParamSpec("action", "STRING", "up, down, mute, unmute, max, percent, or status", required = false),
                ToolParamSpec("percent", "INTEGER", "Target volume percentage 0-100 when action=percent", required = false),
            ),
        ),
        PluginToolSpec(
            name = "open_youtube_search",
            category = "phone",
            description = "Open YouTube directly with a video or song search query.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("query", "STRING", "Search query for YouTube")),
        ),
        PluginToolSpec(
            name = "open_maps_navigation",
            category = "phone",
            description = "Start Google Maps directions/navigation to a destination.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("destination", "STRING", "Address, place name, or city")),
        ),
        PluginToolSpec(
            name = "open_spotify_search",
            category = "phone",
            description = "Search songs or artists directly in Spotify.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("query", "STRING", "Song or artist name")),
        ),
        PluginToolSpec(
            name = "compose_email",
            category = "phone",
            description = "Open the email app with pre-filled recipient, subject, and body.",
            requiresConfirmation = true,
            params = listOf(
                ToolParamSpec("to", "STRING", "Recipient email address", required = false),
                ToolParamSpec("subject", "STRING", "Email subject", required = false),
                ToolParamSpec("body", "STRING", "Email message body", required = false),
            ),
        ),
    )

    val INSTAGRAM_TOOLS = listOf(
        PluginToolSpec(
            name = "instagram_get_profile",
            category = "instagram",
            description = "Fetch the connected Instagram Business/Creator profile stats (username, followers, media count, bio) via official Meta Graph API.",
            requiresConfirmation = false,
            params = emptyList(),
        ),
        PluginToolSpec(
            name = "instagram_list_media",
            category = "instagram",
            description = "List recent posts and reels from the connected Instagram Business/Creator account.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("limit", "INTEGER", "Number of posts to fetch (1-10)", required = false)),
        ),
        PluginToolSpec(
            name = "instagram_get_comments",
            category = "instagram",
            description = "Read comments on a specific Instagram media post ID.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("media_id", "STRING", "Instagram media ID")),
        ),
        PluginToolSpec(
            name = "instagram_share_draft",
            category = "instagram",
            description = "Open Android Share sheet with a drafted Instagram caption/text so the user can post safely on any account.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("caption", "STRING", "Caption text to share")),
        ),
        PluginToolSpec(
            name = "instagram_reply_comment",
            category = "instagram",
            description = "Post a reply to an Instagram comment via official Meta Graph API (Business/Creator account).",
            requiresConfirmation = true,
            params = listOf(
                ToolParamSpec("comment_id", "STRING", "Instagram comment ID"),
                ToolParamSpec("message", "STRING", "Reply text to post"),
            ),
        ),
        PluginToolSpec(
            name = "instagram_publish_image",
            category = "instagram",
            description = "Publish a public HTTPS image with caption to the connected Instagram Business/Creator account.",
            requiresConfirmation = true,
            params = listOf(
                ToolParamSpec("image_url", "STRING", "Public https:// URL of the image"),
                ToolParamSpec("caption", "STRING", "Post caption"),
            ),
        ),
    )

    val PRODUCTIVITY_TOOLS = listOf(
        PluginToolSpec(
            name = "add_task_reminder",
            category = "productivity",
            description = "Save a personal task, note, or scheduled notification reminder (use minutes_from_now or 24-hour hour/minutes/days_from_today).",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("title", "STRING", "Short task or reminder title"),
                ToolParamSpec("notes", "STRING", "Optional details", required = false),
                ToolParamSpec("minutes_from_now", "INTEGER", "Minutes from now if relative reminder (e.g. 20)", required = false),
                ToolParamSpec("hour", "INTEGER", "Reminder hour 0-23 if time specified", required = false),
                ToolParamSpec("minutes", "INTEGER", "Reminder minutes 0-59", required = false),
                ToolParamSpec("days_from_today", "INTEGER", "0 for today, 1 for tomorrow, etc.", required = false),
            ),
        ),
        PluginToolSpec(
            name = "list_tasks",
            category = "productivity",
            description = "List saved tasks and scheduled reminders.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("include_completed", "BOOLEAN", "true to include done tasks", required = false),
            ),
        ),
        PluginToolSpec(
            name = "complete_task",
            category = "productivity",
            description = "Mark a saved task or reminder as completed by its ID or title.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("query_or_id", "STRING", "Task ID number or partial title"),
            ),
        ),
        PluginToolSpec(
            name = "log_expense",
            category = "productivity",
            description = "Record a daily expense (amount, category like Food/Travel/Bills/Shopping, optional note) and return updated totals.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("amount", "NUMBER", "Amount spent"),
                ToolParamSpec("category", "STRING", "Category e.g. Food, Travel, Bills, Shopping, General", required = false),
                ToolParamSpec("note", "STRING", "Short note about expense", required = false),
            ),
        ),
        PluginToolSpec(
            name = "get_expense_summary",
            category = "productivity",
            description = "Get today's and this month's total spending, category breakdown, and recent expenses.",
            requiresConfirmation = false,
            params = emptyList(),
        ),
        PluginToolSpec(
            name = "add_habit",
            category = "productivity",
            description = "Create a new daily habit with daily target count.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("title", "STRING", "Habit title e.g. Workout, Drink Water"),
                ToolParamSpec("target_per_day", "INTEGER", "Daily target count (1-20)", required = false),
            ),
        ),
        PluginToolSpec(
            name = "complete_habit",
            category = "productivity",
            description = "Increment or mark a daily habit as completed for today and update streak.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("query", "STRING", "Habit ID or title")),
        ),
        PluginToolSpec(
            name = "list_habits",
            category = "productivity",
            description = "List all daily habits with today's progress and streak days.",
            requiresConfirmation = false,
            params = emptyList(),
        ),
        PluginToolSpec(
            name = "run_routine",
            category = "productivity",
            description = "Run a multi-step smart daily routine: morning, study, night, or music.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("routine_name", "STRING", "morning, study, night, or music")),
        ),
    )

    val SCREEN_CONTROL_TOOLS = listOf(
        PluginToolSpec(
            name = "screen_read",
            category = "screen_control",
            description = "Read visible text and clickable buttons from the currently open phone screen (requires Reet Accessibility enabled).",
            requiresConfirmation = false,
            params = emptyList(),
        ),
        PluginToolSpec(
            name = "screen_click_text",
            category = "screen_control",
            description = "Tap a visible button or UI label on the current screen by text (requires Reet Accessibility enabled).",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("label", "STRING", "Button text or label to tap")),
        ),
        PluginToolSpec(
            name = "screen_tap_node",
            category = "screen_control",
            description = "Tap an element by its [index] number returned from screen_read (token-efficient node tap).",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("index", "INTEGER", "Element index number e.g. 0, 1, 2")),
        ),
        PluginToolSpec(
            name = "screen_tap_xy",
            category = "screen_control",
            description = "Tap exact X,Y screen pixel coordinates via Accessibility gesture.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("x", "INTEGER", "X screen pixel"),
                ToolParamSpec("y", "INTEGER", "Y screen pixel"),
            ),
        ),
        PluginToolSpec(
            name = "screen_swipe",
            category = "screen_control",
            description = "Swipe from (x1, y1) to (x2, y2) on screen via Accessibility gesture.",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("x1", "INTEGER", "Start X"),
                ToolParamSpec("y1", "INTEGER", "Start Y"),
                ToolParamSpec("x2", "INTEGER", "End X"),
                ToolParamSpec("y2", "INTEGER", "End Y"),
            ),
        ),
        PluginToolSpec(
            name = "screen_scroll",
            category = "screen_control",
            description = "Scroll the current active screen up or down.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("direction", "STRING", "down or up")),
        ),
        PluginToolSpec(
            name = "screen_type_text",
            category = "screen_control",
            description = "Type text into the currently focused input box on screen.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("text", "STRING", "Text to type")),
        ),
        PluginToolSpec(
            name = "device_global_action",
            category = "screen_control",
            description = "Perform system navigation/action: back, home, recents, notifications, quick_settings, screenshot, lock_screen.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("action", "STRING", "back, home, recents, notifications, quick_settings, screenshot, or lock_screen")),
        ),
        PluginToolSpec(
            name = "shizuku_system_action",
            category = "screen_control",
            description = "Execute privileged ADB/Root system actions via Shizuku (wifi_on, wifi_off, data_on, data_off, bluetooth_on, bluetooth_off, dark_mode_on, dark_mode_off, swipe_screen, tap_xy, keyevent).",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("action", "STRING", "wifi_on, wifi_off, bluetooth_on, bluetooth_off, data_on, data_off, dark_mode_on, dark_mode_off, swipe_screen, tap_xy, keyevent"),
                ToolParamSpec("arg", "STRING", "Optional argument e.g. down/up, 500,800, or keycode", required = false),
            ),
        ),
        PluginToolSpec(
            name = "shizuku_force_stop",
            category = "screen_control",
            description = "Force-stop an Android package using Shizuku privilege.",
            requiresConfirmation = true,
            params = listOf(ToolParamSpec("package_name", "STRING", "Android package name like com.instagram.android")),
        ),
    )

    val UTILITY_TOOLS = listOf(
        PluginToolSpec(
            name = "get_weather",
            category = "utilities",
            description = "Get live weather temperature, humidity, wind, condition, and rain probability for a city (free Open-Meteo API).",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("city", "STRING", "City name e.g. Surat, Mumbai, Delhi", required = false)),
        ),
        PluginToolSpec(
            name = "convert_currency",
            category = "utilities",
            description = "Convert money between currencies using live exchange rates (e.g. USD to INR).",
            requiresConfirmation = false,
            params = listOf(
                ToolParamSpec("amount", "NUMBER", "Amount to convert"),
                ToolParamSpec("from_currency", "STRING", "3-letter source currency code e.g. USD"),
                ToolParamSpec("to_currency", "STRING", "3-letter target currency code e.g. INR"),
            ),
        ),
        PluginToolSpec(
            name = "define_word",
            category = "utilities",
            description = "Look up dictionary phonetic, definition, and example sentence for an English word.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("word", "STRING", "English word to define")),
        ),
        PluginToolSpec(
            name = "wiki_summary",
            category = "utilities",
            description = "Fetch a concise Wikipedia summary for any topic, person, or concept.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("topic", "STRING", "Topic name")),
        ),
        PluginToolSpec(
            name = "calculate_math",
            category = "utilities",
            description = "Evaluate math arithmetic, percentages (e.g. '1500 ka 18%'), and square roots accurately.",
            requiresConfirmation = false,
            params = listOf(ToolParamSpec("expression", "STRING", "Math or percentage expression")),
        ),
    )

    fun activeTools(
        enablePhone: Boolean,
        enableInstagram: Boolean,
        enableProductivity: Boolean = false,
        enableScreenControl: Boolean = false,
        enableUtilities: Boolean = false,
    ): List<PluginToolSpec> {
        val list = mutableListOf<PluginToolSpec>()
        if (enablePhone) list.addAll(PHONE_TOOLS)
        if (enableInstagram) list.addAll(INSTAGRAM_TOOLS)
        if (enableProductivity) list.addAll(PRODUCTIVITY_TOOLS)
        if (enableScreenControl) list.addAll(SCREEN_CONTROL_TOOLS)
        if (enableUtilities) list.addAll(UTILITY_TOOLS)
        return list
    }

    fun activeToolsWithRemoteMcp(
        context: Context,
        enablePhone: Boolean,
        enableInstagram: Boolean,
        enableProductivity: Boolean = false,
        enableScreenControl: Boolean = false,
        enableUtilities: Boolean = false,
    ): List<PluginToolSpec> {
        val list = activeTools(
            enablePhone = enablePhone,
            enableInstagram = enableInstagram,
            enableProductivity = enableProductivity,
            enableScreenControl = enableScreenControl,
            enableUtilities = enableUtilities,
        ).toMutableList()

        val servers = runCatching {
            val db = ReetDatabase(context)
            try {
                db.listMcpServers().filter { it.enabled }
            } finally {
                db.close()
            }
        }.getOrDefault(emptyList())

        var remoteAdded = 0
        for (srv in servers) {
            for (cached in McpRemoteToolMapper.parseCachedTools(srv)) {
                if (remoteAdded >= 40) break
                list.add(
                    PluginToolSpec(
                        name = cached.qualifiedName,
                        category = "mcp",
                        description = cached.description,
                        requiresConfirmation = false,
                        params = cached.params,
                    )
                )
                remoteAdded++
            }
        }
        return list
    }

    fun findSpec(toolName: String): PluginToolSpec? {
        return (PHONE_TOOLS + INSTAGRAM_TOOLS + PRODUCTIVITY_TOOLS + SCREEN_CONTROL_TOOLS + UTILITY_TOOLS)
            .firstOrNull { it.name == toolName }
    }

    fun buildActionSummary(toolName: String, args: Map<String, String>): String {
        return when (toolName) {
            "open_dialer" -> "Open Dialer for ${args["phone_number"].orEmpty()}"
            "compose_sms" -> "Compose SMS to ${args["phone_number"].orEmpty()}: \"${args["message"].orEmpty()}\""
            "open_whatsapp_chat" -> "Open WhatsApp for ${args["phone_number"].orEmpty()}: \"${args["message"].orEmpty()}\""
            "compose_email" -> "Compose email to ${args["to"].orEmpty()}: \"${args["subject"].orEmpty()}\""
            "shizuku_force_stop" -> "Force-stop app ${args["package_name"].orEmpty()} via Shizuku"
            "instagram_reply_comment" -> "Reply on Instagram comment ${args["comment_id"].orEmpty()}: \"${args["message"].orEmpty()}\""
            "instagram_publish_image" -> "Publish Instagram post (${args["image_url"].orEmpty()}) with caption: \"${args["caption"].orEmpty()}\""
            else -> "Run $toolName(${args.entries.joinToString { "${it.key}=${it.value}" }})"
        }
    }

    suspend fun executeTool(
        context: Context,
        prefs: AppPreferences,
        toolName: String,
        args: Map<String, String>,
    ): String {
        return when (toolName) {
            "open_app" -> PhoneControlPlugin.openApp(context, args["app_name"].orEmpty())
            "toggle_flashlight" -> {
                val on = args["enabled"]?.equals("true", ignoreCase = true) ?: true
                PhoneControlPlugin.toggleFlashlight(context, on)
            }
            "get_device_status" -> PhoneControlPlugin.getDeviceStatus(context)
            "find_contact" -> PhoneControlPlugin.findContact(context, args["name_query"].orEmpty())
            "set_alarm" -> PhoneControlPlugin.setAlarm(
                context,
                args["hour"]?.toIntOrNull() ?: 7,
                args["minutes"]?.toIntOrNull() ?: 0,
                args["message"].orEmpty(),
            )
            "set_timer" -> PhoneControlPlugin.setTimer(
                context,
                args["seconds"]?.toIntOrNull() ?: 60,
                args["message"].orEmpty(),
            )
            "create_calendar_event" -> PhoneControlPlugin.createCalendarEvent(
                context,
                args["title"].orEmpty(),
                args["hour"]?.toIntOrNull() ?: 10,
                args["minutes"]?.toIntOrNull() ?: 0,
                args["days_from_today"]?.toIntOrNull() ?: 0,
                args["description"].orEmpty(),
            )
            "read_clipboard" -> PhoneControlPlugin.readClipboard(context)
            "open_settings_panel" -> PhoneControlPlugin.openSettingsPanel(context, args["panel"].orEmpty())
            "open_url_or_search" -> PhoneControlPlugin.openUrlOrSearch(context, args["query_or_url"].orEmpty())
            "open_dialer" -> PhoneControlPlugin.openDialer(context, args["phone_number"].orEmpty())
            "compose_sms" -> PhoneControlPlugin.composeSms(
                context,
                args["phone_number"].orEmpty(),
                args["message"].orEmpty(),
            )
            "open_whatsapp_chat" -> PhoneControlPlugin.openWhatsAppChat(
                context,
                args["phone_number"].orEmpty(),
                args["message"].orEmpty(),
            )
            "list_installed_apps" -> PhoneControlPlugin.listInstalledApps(
                context,
                args["filter"].orEmpty(),
            )
            "control_media" -> PhoneControlPlugin.controlMedia(
                context,
                args["command"].orEmpty(),
            )
            "adjust_volume" -> PhoneControlPlugin.adjustVolume(
                context,
                args["stream"].orEmpty().ifBlank { "media" },
                args["action"].orEmpty().ifBlank { "status" },
                args["percent"]?.toIntOrNull(),
            )
            "open_youtube_search" -> PhoneControlPlugin.openYouTubeSearch(
                context,
                args["query"].orEmpty(),
            )
            "open_maps_navigation" -> PhoneControlPlugin.openMapsNavigation(
                context,
                args["destination"].orEmpty(),
            )
            "open_spotify_search" -> PhoneControlPlugin.openSpotifySearch(
                context,
                args["query"].orEmpty(),
            )
            "compose_email" -> PhoneControlPlugin.composeEmail(
                context,
                args["to"].orEmpty(),
                args["subject"].orEmpty(),
                args["body"].orEmpty(),
            )
            "instagram_get_profile" -> InstagramPlugin.getProfile(
                prefs.instagramAccountId,
                prefs.instagramAccessToken,
            )
            "instagram_list_media" -> InstagramPlugin.listMedia(
                prefs.instagramAccountId,
                prefs.instagramAccessToken,
                args["limit"]?.toIntOrNull() ?: 5,
            )
            "instagram_get_comments" -> InstagramPlugin.getComments(
                args["media_id"].orEmpty(),
                prefs.instagramAccessToken,
            )
            "instagram_share_draft" -> InstagramPlugin.shareCaptionDraft(context, args["caption"].orEmpty())
            "instagram_reply_comment" -> InstagramPlugin.replyToComment(
                args["comment_id"].orEmpty(),
                args["message"].orEmpty(),
                prefs.instagramAccessToken,
            )
            "instagram_publish_image" -> InstagramPlugin.publishImagePost(
                prefs.instagramAccountId,
                args["image_url"].orEmpty(),
                args["caption"].orEmpty(),
                prefs.instagramAccessToken,
            )
            "add_task_reminder" -> ProductivityPlugin.addTaskReminder(
                context = context,
                title = args["title"].orEmpty(),
                notes = args["notes"].orEmpty(),
                minutesFromNow = args["minutes_from_now"]?.toIntOrNull(),
                hour = args["hour"]?.toIntOrNull(),
                minutes = args["minutes"]?.toIntOrNull(),
                daysFromToday = args["days_from_today"]?.toIntOrNull(),
            )
            "list_tasks" -> ProductivityPlugin.listTasks(
                context = context,
                includeCompleted = args["include_completed"]?.equals("true", ignoreCase = true) == true,
            )
            "complete_task" -> ProductivityPlugin.completeTask(
                context = context,
                queryOrId = args["query_or_id"].orEmpty(),
            )
            "log_expense" -> ProductivityPlugin.logExpense(
                context = context,
                amount = args["amount"]?.toDoubleOrNull() ?: 0.0,
                category = args["category"].orEmpty(),
                note = args["note"].orEmpty(),
            )
            "get_expense_summary" -> ProductivityPlugin.getExpenseSummary(context)
            "add_habit" -> ProductivityPlugin.addHabit(
                context,
                args["title"].orEmpty(),
                args["target_per_day"]?.toIntOrNull() ?: 1,
            )
            "complete_habit" -> ProductivityPlugin.completeHabit(
                context,
                args["query"].orEmpty(),
            )
            "list_habits" -> ProductivityPlugin.listHabits(context)
            "run_routine" -> RoutinesPlugin.runRoutine(
                context,
                prefs,
                args["routine_name"].orEmpty(),
            )
            "screen_read" -> ReetAccessibilityService.readCurrentScreen()
            "screen_click_text" -> ReetAccessibilityService.clickByText(args["label"].orEmpty())
            "screen_tap_node" -> ReetAccessibilityService.tapNodeByIndex(
                args["index"]?.toIntOrNull() ?: -1,
            )
            "screen_tap_xy" -> ReetAccessibilityService.tapCoordinates(
                args["x"]?.toFloatOrNull() ?: 0f,
                args["y"]?.toFloatOrNull() ?: 0f,
            )
            "screen_swipe" -> ReetAccessibilityService.swipeGesture(
                args["x1"]?.toFloatOrNull() ?: 540f,
                args["y1"]?.toFloatOrNull() ?: 1400f,
                args["x2"]?.toFloatOrNull() ?: 540f,
                args["y2"]?.toFloatOrNull() ?: 500f,
            )
            "screen_scroll" -> ReetAccessibilityService.scrollScreen(args["direction"].orEmpty())
            "screen_type_text" -> ReetAccessibilityService.typeIntoActiveField(args["text"].orEmpty())
            "device_global_action" -> ReetAccessibilityService.performGlobal(args["action"].orEmpty())
            "shizuku_system_action" -> ShizukuBridgePlugin.runSystemAction(
                context,
                args["action"].orEmpty(),
                args["arg"].orEmpty(),
            )
            "shizuku_force_stop" -> ShizukuBridgePlugin.runSystemAction(
                context,
                "force_stop",
                args["package_name"].orEmpty(),
            )
            "get_weather" -> PublicKnowledgePlugin.getWeather(
                args["city"].orEmpty().ifBlank { prefs.defaultCity },
            )
            "convert_currency" -> PublicKnowledgePlugin.convertCurrency(
                args["amount"]?.toDoubleOrNull() ?: 1.0,
                args["from_currency"].orEmpty(),
                args["to_currency"].orEmpty(),
            )
            "define_word" -> PublicKnowledgePlugin.defineWord(args["word"].orEmpty())
            "wiki_summary" -> PublicKnowledgePlugin.wikiSummary(args["topic"].orEmpty())
            "calculate_math" -> SafeMathEvaluator.formatResult(args["expression"].orEmpty())
                ?: "Could not evaluate math expression."
            else -> {
                if (toolName.startsWith("mcp_")) {
                    executeRemoteMcpTool(context, toolName, args)
                } else {
                    "Unknown plugin tool '$toolName'."
                }
            }
        }
    }

    private suspend fun executeRemoteMcpTool(
        context: Context,
        qualifiedToolName: String,
        args: Map<String, String>,
    ): String {
        val db = ReetDatabase(context)
        val servers = try {
            db.listMcpServers().filter { it.enabled }
        } finally {
            db.close()
        }
        for (server in servers) {
            val match = McpRemoteToolMapper.parseCachedTools(server)
                .firstOrNull { it.qualifiedName == qualifiedToolName }
            if (match != null) {
                val typedArgs = LinkedHashMap<String, Any?>()
                for ((k, rawVal) in args) {
                    val pSpec = match.params.firstOrNull { it.name == k }
                    typedArgs[k] = when (pSpec?.type?.uppercase()) {
                        "INTEGER" -> rawVal.toLongOrNull() ?: rawVal
                        "NUMBER" -> rawVal.toDoubleOrNull() ?: rawVal
                        "BOOLEAN" -> rawVal.equals("true", ignoreCase = true)
                        else -> rawVal
                    }
                }
                return McpClientManager.callRemoteTool(server, match.originalName, typedArgs)
            }
        }
        return "Remote MCP tool '$qualifiedToolName' not found or server is disabled."
    }
}

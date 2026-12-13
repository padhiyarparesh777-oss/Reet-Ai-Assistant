package com.reet.assistant.plugins

import android.content.Context
import com.reet.assistant.data.AppPreferences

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
    )

    fun activeTools(
        enablePhone: Boolean,
        enableInstagram: Boolean,
        enableProductivity: Boolean = false,
    ): List<PluginToolSpec> {
        val list = mutableListOf<PluginToolSpec>()
        if (enablePhone) list.addAll(PHONE_TOOLS)
        if (enableInstagram) list.addAll(INSTAGRAM_TOOLS)
        if (enableProductivity) list.addAll(PRODUCTIVITY_TOOLS)
        return list
    }

    fun findSpec(toolName: String): PluginToolSpec? {
        return (PHONE_TOOLS + INSTAGRAM_TOOLS + PRODUCTIVITY_TOOLS).firstOrNull { it.name == toolName }
    }

    fun buildActionSummary(toolName: String, args: Map<String, String>): String {
        return when (toolName) {
            "open_dialer" -> "Open Dialer for ${args["phone_number"].orEmpty()}"
            "compose_sms" -> "Compose SMS to ${args["phone_number"].orEmpty()}: \"${args["message"].orEmpty()}\""
            "open_whatsapp_chat" -> "Open WhatsApp for ${args["phone_number"].orEmpty()}: \"${args["message"].orEmpty()}\""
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
            else -> "Unknown plugin tool '$toolName'."
        }
    }
}

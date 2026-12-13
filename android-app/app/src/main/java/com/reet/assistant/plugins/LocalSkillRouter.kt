package com.reet.assistant.plugins

import com.reet.assistant.data.CustomSkillItem
import java.util.Locale

data class LocalSkillMatch(
    val toolName: String,
    val args: Map<String, String>,
    val customPromptOverride: String? = null,
)

object LocalSkillRouter {
    private val QUESTION_GUARD = Regex(
        """\b(how\s+to|what\s+is\s+the\s+code|kaise\s+banta|code\s+likho|python|kotlin|java|explain\s+why)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val WEATHER_HI_BEFORE = Regex("""^(.+?)\s+(?:ka|ke|ki)\s+(?:weather|mausam|temp(?:erature)?)\s*(?:batao|bata\s+do|dikhao|check\s+karo|kaisa\s+hai)?[?.!]*$""", RegexOption.IGNORE_CASE)
    private val WEATHER_EN = Regex("""^(?:what(?:'s|\s+is)\s+(?:the\s+)?)?(?:weather|temperature|mausam)\s*(?:in|of|at|for)?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val CURRENCY_REGEX = Regex("""^(\d+(?:\.\d+)?)\s*([a-zA-Z]{3})\s+(?:to|in|into|me)\s+([a-zA-Z]{3})[?.!]*$""", RegexOption.IGNORE_CASE)
    private val DEFINE_REGEX = Regex("""^(?:define|meaning\s+of|matlab\s+batao)\s+([a-zA-Z-]+)[?.!]*$""", RegexOption.IGNORE_CASE)
    private val WIKI_REGEX = Regex("""^(?:wiki|wikipedia)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val YOUTUBE_HI = Regex("""^(?:youtube|yt)\s+(?:par|pe|mein|me|search)?\s*(.+?)\s*(?:chalao|play\s+karo|search\s+karo|dikhao)?$""", RegexOption.IGNORE_CASE)
    private val MAPS_HI = Regex("""^(?:maps|map|navigation)\s+(?:par|pe|me|mein|to)?\s*(.+?)\s*(?:jao|navigate\s+karo|rasta\s+dikhao|open\s+karo)?$""", RegexOption.IGNORE_CASE)
    private val SPOTIFY_HI = Regex("""^spotify\s+(?:par|pe|me|mein|search|play)?\s*(.+?)\s*(?:chalao|play\s+karo|bajao|search\s+karo)?$""", RegexOption.IGNORE_CASE)
    private val OPEN_APP_EN = Regex("""^(?:open|launch|start)\s+(?:app\s+)?(.+)$""", RegexOption.IGNORE_CASE)
    private val OPEN_APP_HI = Regex("""^(.+?)\s+(?:app\s+)?(?:kholo|khol\s+do|open\s+karo|chalu\s+karo|start\s+karo)[.!?]*$""", RegexOption.IGNORE_CASE)
    private val VOL_PERCENT = Regex("""(?:volume|awaaz)\s*(?:ko|to|at)?\s*(\d{1,3})\s*%?""", RegexOption.IGNORE_CASE)
    private val CLICK_TEXT = Regex("""^(?:tap|click)\s+(?:on\s+)?["']?(.+?)["']?$""", RegexOption.IGNORE_CASE)
    private val HABIT_DONE_HI = Regex("""^(.+?)\s+habit\s+(?:done|complete|completed|mark|hogaya|ho\s+gaya)[.!?]*$""", RegexOption.IGNORE_CASE)

    fun match(
        rawInput: String,
        customSkills: List<CustomSkillItem> = emptyList(),
    ): LocalSkillMatch? {
        val text = rawInput.trim()
        if (text.isEmpty() || QUESTION_GUARD.containsMatchIn(text)) return null
        val lower = text.lowercase(Locale.US)

        // 1. User-taught Custom Skills (highest priority!)
        for (skill in customSkills) {
            if (skill.triggerPhrase.isNotBlank() && lower == skill.triggerPhrase.trim().lowercase(Locale.US)) {
                return when (skill.actionType.lowercase(Locale.US)) {
                    "open_app" -> LocalSkillMatch("open_app", mapOf("app_name" to skill.actionValue))
                    "open_url" -> LocalSkillMatch("open_url_or_search", mapOf("query_or_url" to skill.actionValue))
                    "routine" -> LocalSkillMatch("run_routine", mapOf("routine_name" to skill.actionValue))
                    else -> LocalSkillMatch("custom_prompt", emptyMap(), customPromptOverride = skill.actionValue)
                }
            }
        }

        // 2. Pure Calculator / % Math
        if (text.any { it.isDigit() } && SafeMathEvaluator.formatResult(text) != null && !CURRENCY_REGEX.matches(text)) {
            return LocalSkillMatch("calculate_math", mapOf("expression" to text))
        }

        // 3. Currency Conversion ("100 USD to INR")
        CURRENCY_REGEX.matchEntire(text)?.let { m ->
            return LocalSkillMatch(
                "convert_currency",
                mapOf(
                    "amount" to m.groupValues[1],
                    "from_currency" to m.groupValues[2].uppercase(Locale.US),
                    "to_currency" to m.groupValues[3].uppercase(Locale.US),
                ),
            )
        }

        // 4. Flashlight
        if (lower.contains("flashlight") || lower.contains("torch")) {
            val turnOff = lower.contains("off") || lower.contains("band") || lower.contains("close")
            return LocalSkillMatch("toggle_flashlight", mapOf("enabled" to (!turnOff).toString()))
        }

        // 5. Device battery / storage status
        if (lower in setOf("battery", "phone status", "device status") ||
            (lower.contains("battery") && (lower.contains("batao") || lower.contains("kitni") || lower.contains("check") || lower.contains("status")))
        ) {
            return LocalSkillMatch("get_device_status", emptyMap())
        }

        // 6. Media Controls
        when {
            lower in setOf("pause music", "music pause", "gaana roko", "gaana pause karo", "pause song", "song pause") ->
                return LocalSkillMatch("control_media", mapOf("command" to "pause"))
            lower in setOf("play music", "music play", "gaana chalao", "play song", "resume music") ->
                return LocalSkillMatch("control_media", mapOf("command" to "play"))
            lower in setOf("next song", "next track", "agla gaana", "music next", "next gaana", "skip song") ->
                return LocalSkillMatch("control_media", mapOf("command" to "next"))
            lower in setOf("previous song", "prev song", "pichla gaana", "music back") ->
                return LocalSkillMatch("control_media", mapOf("command" to "previous"))
        }

        // 7. Volume Controls
        if (lower.contains("volume") || lower.contains("awaaz") || lower == "mute") {
            val pctMatch = VOL_PERCENT.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return when {
                pctMatch != null -> LocalSkillMatch("adjust_volume", mapOf("stream" to "media", "action" to "percent", "percent" to pctMatch.toString()))
                lower.contains("unmute") -> LocalSkillMatch("adjust_volume", mapOf("stream" to "media", "action" to "unmute"))
                lower.contains("mute") -> LocalSkillMatch("adjust_volume", mapOf("stream" to "media", "action" to "mute"))
                lower.contains("up") || lower.contains("badha") || lower.contains("tej") || lower.contains("full") ->
                    LocalSkillMatch("adjust_volume", mapOf("stream" to "media", "action" to if (lower.contains("full")) "max" else "up"))
                lower.contains("down") || lower.contains("kam") || lower.contains("slow") || lower.contains("low") ->
                    LocalSkillMatch("adjust_volume", mapOf("stream" to "media", "action" to "down"))
                else -> null
            }
        }

        // 8. Smart Routines
        if (lower.contains("morning routine") || lower == "morning brief" || lower == "good morning brief") {
            return LocalSkillMatch("run_routine", mapOf("routine_name" to "morning"))
        }
        if (lower.contains("study mode") || lower.contains("focus mode") || lower.contains("study routine")) {
            return LocalSkillMatch("run_routine", mapOf("routine_name" to "study"))
        }
        if (lower.contains("night mode") || lower.contains("sleep mode") || lower.contains("night routine")) {
            return LocalSkillMatch("run_routine", mapOf("routine_name" to "night"))
        }

        // 9. Weather
        WEATHER_HI_BEFORE.matchEntire(text)?.let { m ->
            val city = m.groupValues[1].trim()
            if (city.isNotEmpty() && city.length <= 40) {
                return LocalSkillMatch("get_weather", mapOf("city" to city))
            }
        }
        if (lower.startsWith("weather") || lower.startsWith("mausam") || lower.contains("weather in ") || lower.contains("weather of ")) {
            WEATHER_EN.matchEntire(text)?.let { m ->
                return LocalSkillMatch("get_weather", mapOf("city" to m.groupValues[1].trim()))
            }
        }

        // 10. Dictionary & Wikipedia
        DEFINE_REGEX.matchEntire(text)?.let { m ->
            return LocalSkillMatch("define_word", mapOf("word" to m.groupValues[1].trim()))
        }
        WIKI_REGEX.matchEntire(text)?.let { m ->
            return LocalSkillMatch("wiki_summary", mapOf("topic" to m.groupValues[1].trim()))
        }

        // 11. Screen / Accessibility Controls
        when {
            lower in setOf("read screen", "screen padho", "screen read", "what is on screen", "screen pe kya hai") ->
                return LocalSkillMatch("screen_read", emptyMap())
            lower in setOf("scroll down", "screen scroll down", "niche scroll karo", "neeche scroll") ->
                return LocalSkillMatch("screen_scroll", mapOf("direction" to "down"))
            lower in setOf("scroll up", "screen scroll up", "upar scroll karo") ->
                return LocalSkillMatch("screen_scroll", mapOf("direction" to "up"))
            lower in setOf("take screenshot", "screenshot lo", "screenshot") ->
                return LocalSkillMatch("device_global_action", mapOf("action" to "screenshot"))
            lower in setOf("go back", "piche jao") ->
                return LocalSkillMatch("device_global_action", mapOf("action" to "back"))
            lower in setOf("go home", "home screen", "home jao") ->
                return LocalSkillMatch("device_global_action", mapOf("action" to "home"))
            lower in setOf("lock screen", "screen lock karo") ->
                return LocalSkillMatch("device_global_action", mapOf("action" to "lock_screen"))
        }
        CLICK_TEXT.matchEntire(text)?.let { m ->
            val target = m.groupValues[1].trim()
            val idxMatch = Regex("""^#(\d+)$""").matchEntire(target)
            if (idxMatch != null) {
                return LocalSkillMatch("screen_tap_node", mapOf("index" to idxMatch.groupValues[1]))
            }
            if (target.length in 1..40) {
                return LocalSkillMatch("screen_click_text", mapOf("label" to target))
            }
        }

        // 12. Shizuku Toggles (safe toggles only; works cleanly with Shizuku)
        when {
            lower in setOf("wifi on", "wifi on karo", "turn on wifi") ->
                return LocalSkillMatch("shizuku_system_action", mapOf("action" to "wifi_on"))
            lower in setOf("wifi off", "wifi band karo", "turn off wifi") ->
                return LocalSkillMatch("shizuku_system_action", mapOf("action" to "wifi_off"))
            lower in setOf("bluetooth on", "bluetooth on karo") ->
                return LocalSkillMatch("shizuku_system_action", mapOf("action" to "bluetooth_on"))
            lower in setOf("bluetooth off", "bluetooth band karo") ->
                return LocalSkillMatch("shizuku_system_action", mapOf("action" to "bluetooth_off"))
            lower in setOf("system dark mode on", "phone dark mode on") ->
                return LocalSkillMatch("shizuku_system_action", mapOf("action" to "dark_mode_on"))
        }

        // 13. Installed apps & Deep-links
        if (lower in setOf("list installed apps", "installed apps", "apps list", "installed apps dikhao")) {
            return LocalSkillMatch("list_installed_apps", emptyMap())
        }
        YOUTUBE_HI.matchEntire(text)?.let { m ->
            val q = m.groupValues[1].trim()
            val blocked = setOf("kholo", "open", "open karo", "khol do", "chalu karo")
            if (q.length >= 2 && q.lowercase(Locale.US) !in blocked) {
                return LocalSkillMatch("open_youtube_search", mapOf("query" to q))
            }
        }
        MAPS_HI.matchEntire(text)?.let { m ->
            val dest = m.groupValues[1].trim()
            val blocked = setOf("kholo", "open", "open karo", "khol do", "chalu karo")
            if (dest.length >= 2 && dest.lowercase(Locale.US) !in blocked) {
                return LocalSkillMatch("open_maps_navigation", mapOf("destination" to dest))
            }
        }
        SPOTIFY_HI.matchEntire(text)?.let { m ->
            val q = m.groupValues[1].trim()
            val blocked = setOf("kholo", "open", "open karo", "khol do", "chalu karo")
            if (q.length >= 2 && q.lowercase(Locale.US) !in blocked) {
                return LocalSkillMatch("open_spotify_search", mapOf("query" to q))
            }
        }

        // 14. Habits & Expenses & Tasks fast shortcuts
        HABIT_DONE_HI.matchEntire(text)?.let { m ->
            return LocalSkillMatch("complete_habit", mapOf("query" to m.groupValues[1].trim()))
        }
        if (lower in setOf("expense summary", "expenses", "aaj ka kharcha", "kharcha batao")) {
            return LocalSkillMatch("get_expense_summary", emptyMap())
        }

        // 15. Any App Launch ("open Paytm", "Paytm kholo")
        OPEN_APP_EN.matchEntire(text)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.length in 2..36 && !app.contains("http")) {
                return LocalSkillMatch("open_app", mapOf("app_name" to app))
            }
        }
        OPEN_APP_HI.matchEntire(text)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.length in 2..36 && !lower.contains("flashlight") && !lower.contains("torch") && !lower.contains("wifi")) {
                return LocalSkillMatch("open_app", mapOf("app_name" to app))
            }
        }

        return null
    }
}

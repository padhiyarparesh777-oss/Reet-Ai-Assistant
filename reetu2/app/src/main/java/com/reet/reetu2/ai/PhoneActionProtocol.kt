package com.reet.reetu2.ai

import java.util.Locale

data class PhoneActionCall(
    val tool: String,
    val args: Map<String, String> = emptyMap(),
)

/**
 * Pure-Kotlin action protocol for:
 * 1) Fast direct command matching (Hindi, Hinglish, English) when hands-free auto-execute is ON.
 * 2) Parsing structured `[[REET_ACTION: {"tool":"...","args":{...}}]]` tags from any LLM reply.
 */
object PhoneActionProtocol {

    private val ACTION_HEADER_REGEX = Regex(
        """\[\[?\s*REET[\s_]*ACTION\s*:\s*""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_CONTROL_PREFIX_REGEX = Regex(
        """\[\[?\s*REET(?:[\s_]*(?:MEMORY|ACTION)\b[^\n]*)?$""",
        RegexOption.IGNORE_CASE,
    )

    fun extractActionTags(rawText: String): Pair<String, List<PhoneActionCall>> {
        val actions = mutableListOf<PhoneActionCall>()
        val visible = StringBuilder()
        var cursor = 0

        while (cursor < rawText.length) {
            val match = ACTION_HEADER_REGEX.find(rawText, cursor)
            if (match == null) {
                visible.append(rawText.substring(cursor))
                break
            }
            visible.append(rawText.substring(cursor, match.range.first))
            var idx = match.range.last + 1
            while (idx < rawText.length && rawText[idx].isWhitespace()) idx++

            if (idx < rawText.length && rawText[idx] == '{') {
                val braceEnd = findMatchingBrace(rawText, idx)
                if (braceEnd < 0) {
                    visible.append(rawText.substring(match.range.first))
                    break
                }
                val payload = rawText.substring(idx, braceEnd + 1).trim()
                parseActionJson(payload)?.let { actions.add(it) }
                var next = braceEnd + 1
                while (next < rawText.length && rawText[next].isWhitespace()) next++
                if (next < rawText.length && rawText[next] == ']') next++
                if (next < rawText.length && rawText[next] == ']') next++
                cursor = next
            } else {
                val dblEnd = rawText.indexOf("]]", idx)
                val sglEnd = rawText.indexOf(']', idx)
                val end = when {
                    dblEnd >= 0 && (sglEnd < 0 || dblEnd <= sglEnd) -> dblEnd
                    sglEnd >= 0 -> sglEnd
                    else -> -1
                }
                if (end < 0) {
                    visible.append(rawText.substring(match.range.first))
                    break
                }
                val payload = rawText.substring(idx, end).trim()
                parseActionJson(payload)?.let { actions.add(it) }
                cursor = end + if (rawText.startsWith("]]", end)) 2 else 1
            }
        }

        val cleaned = visible.toString()
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return cleaned to actions
    }

    fun looksMultiStepPrompt(rawPrompt: String): Boolean {
        val lower = rawPrompt.trim().lowercase(Locale.ROOT)
        val connectors = listOf(" and ", " aur ", " then ", " fir ", " karke ", " ke ", " pe click", " pe touch", " aur send")
        return connectors.any { lower.contains(it) }
    }

    /** Strips completed AND incomplete trailing `[[REET_...` / `[REET MEMORY]` tags during UI rendering. */
    fun stripControlTagsForDisplay(rawText: String): String {
        val noActions = extractActionTags(rawText).first
        val noMemories = MemoryEngine.extractAiMemoryTags(noActions).first
        val clipped = TRAILING_CONTROL_PREFIX_REGEX.replace(noMemories, "")
        return clipped.replace(Regex("""\n{3,}"""), "\n\n").trimEnd()
    }

    /**
     * Pure-Kotlin parser for `{"tool": "...", "args": {"k": "v", ...}}` so JVM unit
     * tests run without mocked `org.json.JSONObject`.
     */
    internal fun parseActionJson(jsonText: String): PhoneActionCall? {
        val text = jsonText.trim()
        if (!text.startsWith("{") || !text.endsWith("}")) return null
        val tool = Regex(""""tool"\s*:\s*"((?:[^"\\]|\\.)*)"""")
            .find(text)
            ?.groupValues
            ?.getOrNull(1)
            ?.let(::unescapeJson)
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?: return null
        if (tool.isEmpty()) return null

        val args = linkedMapOf<String, String>()
        val argsHeader = Regex(""""args"\s*:\s*\{""").find(text)
        if (argsHeader != null) {
            val bodyStart = argsHeader.range.last + 1
            val bodyEnd = findMatchingBrace(text, bodyStart - 1)
            if (bodyEnd > bodyStart) {
                val argsBody = text.substring(bodyStart, bodyEnd)
                val strPair = Regex(""""((?:[^"\\]|\\.)+)"\s*:\s*"((?:[^"\\]|\\.)*)"""")
                strPair.findAll(argsBody).forEach { m ->
                    args[unescapeJson(m.groupValues[1])] = unescapeJson(m.groupValues[2])
                }
                val primPair = Regex(""""((?:[^"\\]|\\.)+)"\s*:\s*(-?\d+(?:\.\d+)?|true|false)""")
                primPair.findAll(argsBody).forEach { m ->
                    val k = unescapeJson(m.groupValues[1])
                    if (k !in args) args[k] = m.groupValues[2]
                }
            }
        }
        return PhoneActionCall(tool = tool, args = args)
    }

    private fun findMatchingBrace(text: String, openIdx: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in openIdx until text.length) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }

    private fun unescapeJson(raw: String): String =
        raw.replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\t", "\t")

    /**
     * Recognizes direct unambiguous device commands in English, Hindi, or Hinglish
     * so simple voice/text commands act instantaneously. Conversational prompts
     * (like asking about Reet or open-ended questions) fall through to null.
     */
    fun matchDirectCommand(rawInput: String): PhoneActionCall? {
        val text = rawInput.trim()
        if (text.length < 3 || text.length > 220) return null
        val lower = text.lowercase(Locale.ROOT)

        // Never intercept questions about Reet / Reetu / Reetly or personal chat questions.
        val isAboutReet = lower.contains("reet") || lower.contains("reetu") || lower.contains("reetly")
        if (
            isAboutReet &&
            (lower.contains("?") || lower.contains("batao") || lower.contains("puch") || lower.contains("kaun") ||
                lower.contains("dob") || lower.contains("mummy") || lower.contains("vadodara") ||
                lower.contains("pyar") || lower.contains("love") || lower.contains("birthday"))
        ) {
            return null
        }

        // 1. Direct YouTube song/video playback without asking.
        val youtubeMatch = Regex(
            """^(?:youtube|yt)\s+(?:pe|par|me|mein|on)?\s*(.+?)\s*(?:song|gaana|gana|video|music)?\s*(?:play|chala|chalao|chala\s*do|baja|bajao|lagao|start)(?:\s+(?:karo|krdo|do|direct|without\s+asking|bina\s+puche))*$""",
            RegexOption.IGNORE_CASE,
        ).find(text)
            ?: Regex(
                """^(?:play|chala|chalao|bajao)\s+(.+?)\s+(?:song|gaana|gana|video)?\s*(?:on|in|pe|par|me)\s+(?:youtube|yt)(?:\s+(?:without\s+asking|direct|karo|bina\s+puche))*$""",
                RegexOption.IGNORE_CASE,
            ).find(text)
        if (youtubeMatch != null) {
            val query = youtubeMatch.groupValues[1].trim()
            if (query.isNotBlank()) {
                return PhoneActionCall("play_youtube", mapOf("query" to query))
            }
        }

        // 2. Direct Spotify playback.
        val spotifyMatch = Regex(
            """^(?:spotify)\s+(?:pe|par|me|on)?\s*(.+?)\s*(?:play|chala|chalao|bajao)(?:\s+karo)?$""",
            RegexOption.IGNORE_CASE,
        ).find(text)
            ?: Regex(
                """^(?:play|chala)\s+(.+?)\s+(?:on|in|pe)\s+spotify$""",
                RegexOption.IGNORE_CASE,
            ).find(text)
        if (spotifyMatch != null) {
            val query = spotifyMatch.groupValues[1].trim()
            if (query.isNotBlank()) return PhoneActionCall("play_spotify", mapOf("query" to query))
        }

        // 3. Device Admin / Lock screen.
        if (lower in setOf("lock screen", "lock phone", "phone lock karo", "screen lock karo", "mobile lock karo", "phone lock")) {
            return PhoneActionCall("lock_device")
        }

        // 4. Global navigation keys.
        when (lower) {
            "back", "go back", "piche jao", "back karo", "back jao" -> return PhoneActionCall("global_action", mapOf("action" to "back"))
            "home", "go home", "home screen", "home screen pe jao", "home jao" -> return PhoneActionCall("global_action", mapOf("action" to "home"))
            "recents", "recent apps", "open recents" -> return PhoneActionCall("global_action", mapOf("action" to "recents"))
            "notifications", "open notifications", "notification kholo" -> return PhoneActionCall("global_action", mapOf("action" to "notifications"))
            "quick settings", "open quick settings" -> return PhoneActionCall("global_action", mapOf("action" to "quick_settings"))
            "screenshot", "take screenshot", "screenshot lo" -> return PhoneActionCall("global_action", mapOf("action" to "screenshot"))
            "read screen", "screen read karo", "screen pe kya hai" -> return PhoneActionCall("read_screen")
            "battery status", "device status", "phone status" -> return PhoneActionCall("device_status")
            "read clipboard", "clipboard read karo" -> return PhoneActionCall("read_clipboard")
        }

        // 5. Screen touch / tap by coordinates or region or text.
        val coordMatch = Regex("""^(?:tap|touch|click)(?:\s+at|\s+screen|\s+karo)?\s+(\d{1,4})[\s,]+(\d{1,4})$""", RegexOption.IGNORE_CASE).find(text)
        if (coordMatch != null) {
            return PhoneActionCall(
                "tap_xy",
                mapOf("x" to coordMatch.groupValues[1], "y" to coordMatch.groupValues[2]),
            )
        }
        if (lower in setOf("touch screen", "screen touch", "screen touch karo", "tap screen", "screen pe touch karo")) {
            return PhoneActionCall("tap_region", mapOf("region" to "center"))
        }
        val tapTextMatch = Regex(
            """^(?:tap|touch|click)\s+(?:on\s+)?["']?(.+?)["']?(?:\s+pe\s+(?:touch|click|tap)\s+karo|\s+karo)?$""",
            RegexOption.IGNORE_CASE,
        ).find(text)
            ?: Regex("""^["']?(.+?)["']?\s+(?:pe|par)\s+(?:touch|click|tap)\s+karo$""", RegexOption.IGNORE_CASE).find(text)
        if (tapTextMatch != null) {
            val target = tapTextMatch.groupValues[1].trim()
            if (target.isNotBlank() && !target.equals("screen", ignoreCase = true)) {
                return PhoneActionCall("tap_text", mapOf("text" to target))
            }
        }

        // 6. Scroll / swipe.
        if (lower in setOf("scroll down", "niche scroll karo", "swipe up")) {
            return PhoneActionCall("scroll", mapOf("direction" to "down"))
        }
        if (lower in setOf("scroll up", "upar scroll karo", "swipe down")) {
            return PhoneActionCall("scroll", mapOf("direction" to "up"))
        }

        // 7. Keyboard / typing into active field.
        val typeSendMatch = Regex(
            """^(?:type|likho|write)\s+(.+?)\s+(?:and\s+send|aur\s+send\s+karo|and\s+enter)$""",
            RegexOption.IGNORE_CASE,
        ).find(text)
        if (typeSendMatch != null) {
            val content = typeSendMatch.groupValues[1].trim()
            if (content.isNotBlank()) return PhoneActionCall("type_text", mapOf("text" to content, "submit" to "true"))
        }
        val typeMatch = Regex("""^(?:type|likho)\s+(.+)$""", RegexOption.IGNORE_CASE).find(text)
        if (typeMatch != null) {
            val content = typeMatch.groupValues[1].trim()
            if (content.isNotBlank()) return PhoneActionCall("type_text", mapOf("text" to content, "submit" to "false"))
        }
        if (lower in setOf("press send", "press enter", "send button dabao", "click send")) {
            return PhoneActionCall("press_send")
        }

        // 8. Flashlight, volume, brightness, media.
        if (lower in setOf("flashlight on", "torch on", "flashlight on karo", "torch jalao", "turn on flashlight")) {
            return PhoneActionCall("toggle_flashlight", mapOf("enabled" to "true"))
        }
        if (lower in setOf("flashlight off", "torch off", "flashlight off karo", "torch band karo", "turn off flashlight")) {
            return PhoneActionCall("toggle_flashlight", mapOf("enabled" to "false"))
        }
        val brightMatch = Regex("""^(?:set\s+)?brightness\s+(?:to\s+)?(\d{1,3})\s*%?$""", RegexOption.IGNORE_CASE).find(text)
            ?: Regex("""^brightness\s+(\d{1,3})\s*%?\s*(?:karo|rakho)$""", RegexOption.IGNORE_CASE).find(text)
        if (brightMatch != null) {
            return PhoneActionCall("set_brightness", mapOf("percent" to brightMatch.groupValues[1]))
        }
        val volPctMatch = Regex("""^(?:set\s+)?volume\s+(?:to\s+)?(\d{1,3})\s*%?$""", RegexOption.IGNORE_CASE).find(text)
            ?: Regex("""^volume\s+(\d{1,3})\s*%?\s*(?:karo|rakho)$""", RegexOption.IGNORE_CASE).find(text)
        if (volPctMatch != null) {
            return PhoneActionCall("set_volume", mapOf("percent" to volPctMatch.groupValues[1]))
        }
        if (lower in setOf("volume up", "volume badhao", "awaz badhao", "sound up")) {
            return PhoneActionCall("set_volume", mapOf("action" to "up"))
        }
        if (lower in setOf("volume down", "volume kam karo", "awaz kam karo", "sound down")) {
            return PhoneActionCall("set_volume", mapOf("action" to "down"))
        }
        if (lower in setOf("mute volume", "volume mute", "phone mute karo")) {
            return PhoneActionCall("set_volume", mapOf("action" to "mute"))
        }
        if (lower in setOf("dnd on", "do not disturb on", "dnd chalu karo", "dnd active karo", "silent mode on")) {
            return PhoneActionCall("set_dnd", mapOf("enabled" to "true"))
        }
        if (lower in setOf("dnd off", "do not disturb off", "dnd band karo", "silent mode off")) {
            return PhoneActionCall("set_dnd", mapOf("enabled" to "false"))
        }
        if (lower in setOf("next song", "next track", "agla gaana", "skip song")) {
            return PhoneActionCall("media_control", mapOf("command" to "next"))
        }
        if (lower in setOf("previous song", "pichhla gaana", "prev song")) {
            return PhoneActionCall("media_control", mapOf("command" to "previous"))
        }
        if (lower in setOf("pause music", "pause song", "gaana roko", "pause media")) {
            return PhoneActionCall("media_control", mapOf("command" to "pause"))
        }
        if (lower in setOf("play music", "resume music", "gaana chalao", "resume song")) {
            return PhoneActionCall("media_control", mapOf("command" to "play"))
        }

        // 9. Close app vs Open app vs Settings panel.
        val closeMatch = Regex(
            """^(?:close|band\s+karo|exit)\s+(.+?)(?:\s+app)?$""",
            RegexOption.IGNORE_CASE,
        ).find(text)
            ?: Regex("""^(.+?)\s+(?:app\s+)?(?:close|band)\s+karo$""", RegexOption.IGNORE_CASE).find(text)
        if (closeMatch != null) {
            val target = closeMatch.groupValues[1].trim()
            return PhoneActionCall("close_app", mapOf("app" to target))
        }

        val settingsMatch = Regex(
            """^(?:open|kholo)\s+(wifi|wi-fi|bluetooth|display|brightness|accessibility|keyboard|gboard|battery|location|volume|internet|device admin)\s*(?:settings|panel)?$""",
            RegexOption.IGNORE_CASE,
        ).find(text)
        if (settingsMatch != null) {
            return PhoneActionCall("open_settings", mapOf("panel" to settingsMatch.groupValues[1].trim()))
        }

        val openMatch = Regex("""^(?:open|launch|start)\s+([a-zA-Z0-9 ._-]{2,40})$""", RegexOption.IGNORE_CASE).find(text)
            ?: Regex("""^([a-zA-Z0-9 ._-]{2,40})\s+(?:open\s+karo|kholo|chalao)$""", RegexOption.IGNORE_CASE).find(text)
        if (openMatch != null) {
            val target = openMatch.groupValues[1].trim()
            return PhoneActionCall("open_app", mapOf("app" to target))
        }

        return null
    }
}

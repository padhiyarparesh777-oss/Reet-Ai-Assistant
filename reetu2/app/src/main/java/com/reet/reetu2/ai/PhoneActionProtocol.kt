package com.reet.reetu2.ai

import com.reet.reetu2.agent.KeyMapEngine
import com.reet.reetu2.agent.PilotPlanParser
import java.util.Locale

data class PhoneActionCall(
    val tool: String,
    val args: Map<String, String> = emptyMap(),
    val id: String = "",
    val risk: String = "",
)

sealed class CallValidationResult {
    data class Valid(val call: PhoneActionCall) : CallValidationResult()
    data class Invalid(val reason: String) : CallValidationResult()
}

/**
 * Pure-Kotlin action protocol for:
 * 1) Deterministic fast-path matching (Hindi Devanagari, Hinglish, Indian English)
 *    with zero LLM round-trips.
 * 2) Parsing structured `[[REET_ACTION: {"tool":"...","args":{...}}]]` tags from LLM replies.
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

    private val WAKE_PREFIX_REGEX = Regex(
        """^(?:(?:hey|ok|hi|hello|सुनो|अरे)\s+)?(?:reetu2?\.?0?|reet|रीतू|रीतु|रीत)[,:\s]+(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    private val MULTI_STEP_CONNECTOR_REGEX = Regex(
        """\b(?:aur|and|then|fir|phir|karke)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val QUESTION_WORD_REGEX = Regex(
        """\b(?:kya|kaise|kaisa|kaisi|kab|kaun|kahan|kaha|kyun|kyu|kitna|kitni|kitne|kaunsa|kaunsi|kaunse|batao|bata|who|what|when|where|why|how|should|can|could|did|does|will|would|explain|define|meaning|matlab|samjhao|is\s+(?:it|this|that|there|my|the)|are\s+(?:you|there|we)|do\s+(?:i|you|we))\b""",
        RegexOption.IGNORE_CASE,
    )

    private val NEGATIVE_IMPERATIVE_REGEX = Regex(
        """\b(?:mat|nahi|nahin|never|dont|don['’]?t|do\s+not|didnt|didn['’]?t|not|stop)\b|\bna\s+(?:karo|kar|kardo|lagao|laga|kholo|khol|chalao|chala|jalao|jala|bhejo|bhej|dabao|daba|badhao|band|jao|likho|type|open|set|turn|call|do|dial)\b|^na\b""",
        RegexOption.IGNORE_CASE,
    )

    private val NUMBER_WORDS: Map<String, Int> = mapOf(
        "zero" to 0, "shunya" to 0,
        "ek" to 1, "one" to 1,
        "two" to 2,
        "teen" to 3, "three" to 3,
        "char" to 4, "chaar" to 4, "four" to 4,
        "paanch" to 5, "panch" to 5, "five" to 5,
        "chhah" to 6, "chhe" to 6, "che" to 6, "six" to 6,
        "saat" to 7, "sat" to 7, "seven" to 7,
        "aath" to 8, "ath" to 8, "eight" to 8,
        "nau" to 9, "nine" to 9,
        "das" to 10, "ten" to 10,
        "gyarah" to 11, "eleven" to 11,
        "barah" to 12, "twelve" to 12,
        "pandrah" to 15, "fifteen" to 15,
        "bees" to 20, "bis" to 20, "twenty" to 20,
        "pachees" to 25, "pachis" to 25, "twenty five" to 25,
        "tees" to 30, "tis" to 30, "thirty" to 30,
        "chalis" to 40, "forty" to 40,
        "pachas" to 50, "fifty" to 50, "aadha" to 50, "half" to 50,
        "saath" to 60, "sixty" to 60,
        "sattar" to 70, "seventy" to 70,
        "assi" to 80, "eighty" to 80,
        "nabbe" to 90, "ninety" to 90,
        "sau" to 100, "hundred" to 100, "full" to 100,
    )

    private val DEVANAGARI_DIGITS = mapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9',
        '૦' to '0', '૧' to '1', '૨' to '2', '૩' to '3', '૪' to '4',
        '૫' to '5', '૬' to '6', '૭' to '7', '૮' to '8', '૯' to '9',
    )

    // Ordered longer phrases first so multi-word verbs match cleanly before single words.
    private val DEVANAGARI_REPLACEMENTS: List<Pair<String, String>> = listOf(
        "व्हाट्सऐप" to "whatsapp",
        "व्हाट्सएप" to "whatsapp",
        "वॉट्सएप" to "whatsapp",
        "यूट्यूब" to "youtube",
        "इंस्टाग्राम" to "instagram",
        "इंस्टा" to "instagram",
        "स्पॉटिफाई" to "spotify",
        "कैलकुलेटर" to "calculator",
        "स्क्रीनशॉट" to "screenshot",
        "नोटिफिकेशन" to "notifications",
        "डू नॉट डिस्टर्ब" to "do not disturb",
        "ऑटो रोटेट" to "auto rotate",
        "ऑटो-रोटेट" to "auto rotate",
        "मोबाइल डेटा" to "mobile data",
        "क्लिपबोर्ड" to "clipboard",
        "फ्लैशलाइट" to "flashlight",
        "ब्राइटनेस" to "brightness",
        "रिमाइंडर" to "reminder",
        "वाई-फाई" to "wifi",
        "वाईफाई" to "wifi",
        "ब्लूटूथ" to "bluetooth",
        "हॉटस्पॉट" to "hotspot",
        "एयरप्लेन" to "airplane",
        "लोकेशन" to "location",
        "वॉल्यूम" to "volume",
        "आवाज़" to "volume",
        "आवाज" to "volume",
        "रोटेशन" to "rotation",
        "सेटिंग्स" to "settings",
        "सेटिंग" to "settings",
        "कैलेंडर" to "calendar",
        "अलार्म" to "alarm",
        "टाइमर" to "timer",
        "टॉर्च" to "torch",
        "स्क्रीन" to "screen",
        "बैटरी" to "battery",
        "कैमरा" to "camera",
        "गैलरी" to "gallery",
        "क्रोम" to "chrome",
        "साइलेंट" to "silent",
        "वाइब्रेट" to "vibrate",
        "नॉर्मल" to "normal",
        "फ्लाइट" to "flight",
        "डेटा" to "data",
        "फ़ोन" to "phone",
        "फोन" to "phone",
        "मोबाइल" to "phone",
        "डायलर" to "dialer",
        "ये ऐप" to "current app",
        "यह ऐप" to "current app",
        "ऐप" to "app",
        "नोट्स" to "notes",
        "नोट" to "note",
        "गाना" to "gaana",
        "कॉल" to "call",
        "કોલ" to "call",
        "ફોન" to "phone",
        "કરી દો" to "karo",
        "કરો" to "karo",
        "લગાવો" to "lagao",
        "ને" to "ne",
        "याद दिलाना" to "yaad dilana",
        "याद दिलाओ" to "yaad dilao",
        "याद रखना" to "yaad rakhna",
        "याद रखो" to "yaad rakho",
        "बंद कर दो" to "band karo",
        "बंद करो" to "band karo",
        "बंद" to "band",
        "चालू कर दो" to "chalu karo",
        "चालू करो" to "chalu karo",
        "चालू" to "chalu",
        "चला दो" to "chalao",
        "चलाओ" to "chalao",
        "खोल दो" to "kholo",
        "खोलिए" to "kholo",
        "खोलो" to "kholo",
        "जला दो" to "jalao",
        "जलाओ" to "jalao",
        "बढ़ा दो" to "badhao",
        "बढ़ाओ" to "badhao",
        "कम कर दो" to "kam karo",
        "कम करो" to "kam karo",
        "घटाओ" to "kam karo",
        "फुल करो" to "full karo",
        "म्यूट करो" to "mute karo",
        "म्यूट" to "mute",
        "लॉक करो" to "lock karo",
        "लगा दो" to "lagao",
        "लगाओ" to "lagao",
        "सेट करो" to "set karo",
        "पढ़िए" to "padho",
        "पढ़ो" to "padho",
        "रोको" to "roko",
        "लिखो" to "likho",
        "बनाओ" to "banao",
        "बताओ" to "batao",
        "दिखाओ" to "dikhao",
        "दबाओ" to "dabao",
        "भेजो" to "bhejo",
        "जाओ" to "jao",
        "कर दो" to "karo",
        "करिए" to "karo",
        "करो" to "karo",
        "लगा" to "laga",
        "लो" to "lo",
        "डायल" to "dial",
        "स्क्रॉल" to "scroll",
        "स्वाइप" to "swipe",
        "टैप" to "tap",
        "क्लिक" to "click",
        "टच" to "touch",
        "नीचे" to "niche",
        "ऊपर" to "upar",
        "पीछे" to "piche",
        "आगे" to "aage",
        "अगला" to "agla",
        "पिछला" to "pichhla",
        "सुबह" to "subah",
        "दोपहर" to "dopahar",
        "शाम" to "shaam",
        "रात" to "raat",
        "बजे" to "baje",
        "मिनट" to "minute",
        "सेकंड" to "second",
        "घंटे" to "hours",
        "घंटा" to "hour",
        "साढ़े" to "saade",
        "साढे" to "saade",
        "पौने" to "paune",
        "सवा" to "sawa",
        "प्रतिशत" to "%",
        "परसेंट" to "%",
        "ऑन" to "on",
        "ऑफ" to "off",
        "कितनी" to "kitni",
        "कितना" to "kitna",
        "क्या" to "kya",
        "कैसे" to "kaise",
        "कब" to "kab",
        "कौन" to "kaun",
        "कहाँ" to "kahan",
        "कहां" to "kahan",
        "मेरा" to "mera",
        "मेरी" to "meri",
        "मुझे" to "mujhe",
        "मैं" to "main",
        "पे" to "pe",
        "पर" to "par",
        "में" to "mein",
        "मे" to "me",
        "को" to "ko",
        "का" to "ka",
        "की" to "ki",
        "के" to "ke",
        "से" to "se",
        "और" to "aur",
        "नहीं" to "nahi",
        "मत" to "mat",
        "ना" to "na",
        "हैं" to "hain",
        "है" to "hai",
        "पचास" to "pachas",
        "चालीस" to "chalis",
        "तीस" to "tees",
        "बीस" to "bees",
        "पंद्रह" to "pandrah",
        "साठ" to "saath",
        "दस" to "das",
        "नौ" to "nau",
        "आठ" to "aath",
        "सात" to "saat",
        "छह" to "chhah",
        "छः" to "chhah",
        "पाँच" to "paanch",
        "पांच" to "paanch",
        "चार" to "char",
        "तीन" to "teen",
        "दो" to "do",
        "एक" to "ek",
        "आधा" to "aadha",
        // Gujarati common phone-assistant tokens
        "વોટ્સએપ" to "whatsapp",
        "યૂટ્યૂબ" to "youtube",
        "ઇન્સ્ટાગ્રામ" to "instagram",
        "સેટિંગ્સ" to "settings",
        "બ્રાઇટનેસ" to "brightness",
        "વોલ્યુમ" to "volume",
        "વૉલ્યૂમ" to "volume",
        "ટૉર્ચ" to "torch",
        "ફ્લેશલાઇટ" to "flashlight",
        "બેટરી" to "battery",
        "સ્ક્રીન" to "screen",
        "વાઇફાઇ" to "wifi",
        "બ્લૂટૂથ" to "bluetooth",
        "અલાર્મ" to "alarm",
        "ટાઇમર" to "timer",
        "રીમાઇન્ડર" to "reminder",
        "ખોલો" to "kholo",
        "બંધ કરો" to "band karo",
        "ચાલુ કરો" to "chalu karo",
        "વધારો" to "badhao",
        "ઓછું કરો" to "kam karo",
        "પાછા જાઓ" to "back",
        "વાંચો" to "padho",
        "કેટલી" to "kitni",
        "શું છે" to "kya hai",
        "અને" to "aur",
    )

    private val DEVANAGARI_REPLACEMENT_REGEXES: List<Pair<Regex, String>> by lazy {
        DEVANAGARI_REPLACEMENTS.map { (src, dst) ->
            val pattern = "(?<![\\p{L}\\p{M}])" + Regex.escape(src) + "(?![\\p{L}\\p{M}])"
            Regex(pattern) to " $dst "
        }
    }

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

    /**
     * Validates tool existence, filters unknown args against [ToolCatalog], checks
     * numeric bounds, and guarantees required args before dispatching to Android services.
     */
    fun validateAndSanitizeCall(raw: PhoneActionCall): CallValidationResult {
        val tool = raw.tool.trim().lowercase(Locale.ROOT)
        if (tool.isEmpty()) return CallValidationResult.Invalid("Tool name missing.")
        val spec = ToolCatalog.find(tool)
            ?: return CallValidationResult.Invalid("Unsupported tool '$tool'.")
        if (spec.riskTier == RiskTier.T3_REFUSE) {
            return CallValidationResult.Invalid("Security policy blocks '$tool'.")
        }

        val allowedKeys = spec.argKeys.toSet() + setOf("is_password")
        val sanitized = linkedMapOf<String, String>()
        for ((k, v) in raw.args) {
            val cleanKey = k.trim()
            val cleanVal = v.trim()
            if (cleanKey.isEmpty() || cleanKey !in allowedKeys) continue
            if (cleanVal.length > 2_000) {
                return CallValidationResult.Invalid("Argument '$cleanKey' for '$tool' exceeds safe length.")
            }
            sanitized[cleanKey] = cleanVal
        }

        when (tool) {
            "open_app" -> {
                if ((sanitized["app"] ?: sanitized["name"]).isNullOrBlank()) {
                    return CallValidationResult.Invalid("open_app requires 'app' name.")
                }
            }
            "tap_text" -> {
                if ((sanitized["text"] ?: sanitized["label"]).isNullOrBlank()) {
                    return CallValidationResult.Invalid("tap_text requires 'text'.")
                }
            }
            "tap_node" -> {
                val idx = sanitized["index"]?.toIntOrNull()
                if (idx == null || idx < 0 || idx > 500) {
                    return CallValidationResult.Invalid("tap_node requires a valid non-negative integer 'index'.")
                }
            }
            "tap_xy" -> {
                val x = sanitized["x"]?.toFloatOrNull()
                val y = sanitized["y"]?.toFloatOrNull()
                if (x == null || y == null || !x.isFinite() || !y.isFinite() || x < 0f || y < 0f || x > 10000f || y > 10000f) {
                    return CallValidationResult.Invalid("tap_xy requires valid screen coordinates (x, y).")
                }
            }
            "long_press" -> {
                val hasText = !(sanitized["text"] ?: sanitized["label"]).isNullOrBlank()
                val idx = sanitized["index"]?.toIntOrNull()
                val hasIdx = idx != null && idx >= 0
                val x = sanitized["x"]?.toFloatOrNull()
                val y = sanitized["y"]?.toFloatOrNull()
                val hasXy = x != null && y != null && x >= 0f && y >= 0f
                if (!hasText && !hasIdx && !hasXy) {
                    return CallValidationResult.Invalid("long_press requires 'text', 'index', or ('x','y').")
                }
            }
            "type_text" -> {
                if (sanitized["text"].isNullOrBlank()) {
                    return CallValidationResult.Invalid("type_text requires non-blank 'text'.")
                }
            }
            "set_brightness" -> {
                sanitized["percent"]?.let { rawPct ->
                    val pct = rawPct.toIntOrNull()
                    if (pct == null || pct !in 0..100) {
                        return CallValidationResult.Invalid("set_brightness 'percent' must be 0..100.")
                    }
                }
            }
            "set_volume" -> {
                sanitized["percent"]?.let { rawPct ->
                    if (rawPct.isNotBlank()) {
                        val pct = rawPct.toIntOrNull()
                        if (pct == null || pct !in 0..100) {
                            return CallValidationResult.Invalid("set_volume 'percent' must be 0..100.")
                        }
                    }
                }
            }
            "set_alarm" -> {
                val hr = sanitized["hour"]?.toIntOrNull()
                val min = sanitized["minute"]?.toIntOrNull() ?: 0
                if (hr == null || hr !in 0..23 || min !in 0..59) {
                    return CallValidationResult.Invalid("set_alarm requires hour (0..23) and minute (0..59).")
                }
            }
            "set_timer" -> {
                val sec = sanitized["seconds"]?.toIntOrNull()
                if (sec == null || sec <= 0 || sec > 86_400) {
                    return CallValidationResult.Invalid("set_timer requires seconds between 1 and 86400.")
                }
            }
            "open_url" -> {
                if ((sanitized["url"] ?: sanitized["query"]).isNullOrBlank()) {
                    return CallValidationResult.Invalid("open_url requires 'url' or 'query'.")
                }
            }
            "add_contact" -> {
                val name = sanitized["name"].orEmpty().trim()
                val phone = sanitized["phone"].orEmpty().trim()
                val email = sanitized["email"].orEmpty().trim()
                if (name.isBlank()) return CallValidationResult.Invalid("add_contact requires 'name'.")
                if (phone.isBlank() && email.isBlank()) {
                    return CallValidationResult.Invalid("add_contact requires 'phone' or 'email'.")
                }
            }
            "compose_email" -> {
                val hasTarget = listOf("to", "name", "subject", "body").any { !sanitized[it].isNullOrBlank() }
                if (!hasTarget) return CallValidationResult.Invalid("compose_email requires a recipient or message.")
            }
            "wait" -> {
                val ms = sanitized["ms"]?.toLongOrNull() ?: 700L
                sanitized["ms"] = ms.coerceIn(100L, 5000L).toString()
            }
            "press_key" -> {
                val key = sanitized["key"].orEmpty()
                if (KeyMapEngine.resolve(key) == null) {
                    return CallValidationResult.Invalid(KeyMapEngine.unsupportedMessage(key))
                }
            }
            "capture_screenshot" -> {
                sanitized["quality"]?.toDoubleOrNull()?.let { q ->
                    if (!q.isFinite() || q < 0.1 || q > 1.0) {
                        return CallValidationResult.Invalid("capture_screenshot 'quality' must be 0.3..0.85.")
                    }
                }
            }
            "run_ui_plan" -> {
                val planText = sanitized["plan"].orEmpty()
                try {
                    PilotPlanParser.parse(planText)
                } catch (e: PilotPlanParser.ParseError) {
                    return CallValidationResult.Invalid("Invalid UI plan: ${e.message}")
                }
            }
            "android_control" -> {
                val action = sanitized["action"]?.lowercase(Locale.ROOT).orEmpty()
                if (action !in SUPPORTED_ANDROID_CONTROL_ACTIONS) {
                    return CallValidationResult.Invalid("Unsupported android_control action '$action'.")
                }
                sanitized["action"] = action
                if (action == "key") {
                    val key = sanitized["key"].orEmpty()
                    if (KeyMapEngine.resolve(key) == null) {
                        return CallValidationResult.Invalid(KeyMapEngine.unsupportedMessage(key))
                    }
                }
                if (action == "type_text" && sanitized["text"].isNullOrBlank()) {
                    return CallValidationResult.Invalid("android_control type_text requires non-blank 'text'.")
                }
                if (action == "launch_app" && (sanitized["target"] ?: sanitized["app"] ?: sanitized["name"]).isNullOrBlank()) {
                    return CallValidationResult.Invalid("android_control launch_app requires 'target' or 'app'.")
                }
                if (action == "run_plan") {
                    val planText = sanitized["plan"].orEmpty()
                    try {
                        PilotPlanParser.parse(planText)
                    } catch (e: PilotPlanParser.ParseError) {
                        return CallValidationResult.Invalid("Invalid UI plan: ${e.message}")
                    }
                }
                listOf("x", "y", "from_x", "from_y", "to_x", "to_y").forEach { coordKey ->
                    sanitized[coordKey]?.let { rawCoord ->
                        val c = rawCoord.toFloatOrNull()
                        if (c == null || !c.isFinite() || c < 0f || c > 10_000f) {
                            return CallValidationResult.Invalid("Invalid coordinate '$coordKey' for android_control.")
                        }
                    }
                }
            }
        }

        return CallValidationResult.Valid(raw.copy(tool = tool, args = sanitized))
    }

    fun looksMultiStepPrompt(rawPrompt: String): Boolean {
        val lower = normalizeCommandInput(rawPrompt)
        val connectors = listOf(" and ", " aur ", " then ", " fir ", " phir ", " karke ", " pe click", " pe touch", " aur send")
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
     * Pure-Kotlin parser for `{"tool": "...", "args": {"k": "v", ...}, "id": "...", "risk": "..."}`
     * so JVM unit tests run without mocked `org.json.JSONObject`. Ignores unknown keys.
     */
    internal fun parseActionJson(jsonText: String): PhoneActionCall? {
        val text = jsonText.trim()
        if (!text.startsWith("{") || !text.endsWith("}")) return null
        val tool = extractTopLevelStringField(text, "tool")
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?: return null
        if (tool.isEmpty()) return null

        val id = extractTopLevelStringField(text, "id").orEmpty().trim()
        val risk = extractTopLevelStringField(text, "risk").orEmpty().trim()

        val args = linkedMapOf<String, String>()
        // Support MuseDive schema `{"tool":"android_control","action":...,"target":...,"parameters":{...}}`
        // as well as Reet's `{"tool":"...","args":{...}}`.
        for (objField in listOf("args", "parameters")) {
            val body = extractTopLevelObjectField(text, objField)
            if (!body.isNullOrEmpty()) {
                val strPair = Regex(""""((?:[^"\\]|\\.)+)"\s*:\s*"((?:[^"\\]|\\.)*)"""")
                strPair.findAll(body).forEach { m ->
                    val k = unescapeJson(m.groupValues[1])
                    if (k !in args) args[k] = unescapeJson(m.groupValues[2])
                }
                val primPair = Regex(""""((?:[^"\\]|\\.)+)"\s*:\s*(-?\d+(?:\.\d+)?|true|false)""")
                primPair.findAll(body).forEach { m ->
                    val k = unescapeJson(m.groupValues[1])
                    if (k !in args) args[k] = m.groupValues[2]
                }
            }
        }
        for (topKey in listOf("action", "target", "text", "direction", "key", "plan", "method", "ms", "app", "name")) {
            if (topKey !in args) {
                extractTopLevelStringField(text, topKey)?.takeIf { it.isNotBlank() }?.let {
                    args[topKey] = it
                }
            }
        }
        return PhoneActionCall(tool = tool, args = args, id = id, risk = risk)
    }

    internal val SUPPORTED_ANDROID_CONTROL_ACTIONS: Set<String> = setOf(
        "launch_app",
        "get_screen",
        "tap",
        "double_tap",
        "long_press",
        "swipe",
        "scroll",
        "type_text",
        "key",
        "press_back",
        "press_home",
        "recents",
        "notifications",
        "quick_settings",
        "screenshot",
        "wait",
        "get_device_state",
        "run_plan",
    )

    /**
     * Strict pure-Kotlin JSON object parser for tool call arguments.
     * Returns `null` on truncated/malformed JSON so partial SSE tool streams
     * never execute default side effects, and works in JVM tests without `org.json` stubs.
     */
    internal fun parseToolArgsObject(jsonText: String): Map<String, String>? {
        val text = jsonText.trim()
        if (text.isEmpty() || !text.startsWith("{")) return null
        if (findMatchingBrace(text, 0) != text.length - 1) return null
        val end = text.length - 1
        var i = 1
        fun skipWs() {
            while (i < end && text[i].isWhitespace()) i++
        }
        skipWs()
        if (i >= end) return emptyMap()
        val out = linkedMapOf<String, String>()
        while (i < end) {
            skipWs()
            if (i >= end || text[i] != '"') return null
            val keyPair = readJsonString(text, i) ?: return null
            val key = keyPair.first
            i = keyPair.second
            skipWs()
            if (i >= end || text[i] != ':') return null
            i++
            skipWs()
            if (i >= end) return null
            when {
                text[i] == '"' -> {
                    val valPair = readJsonString(text, i) ?: return null
                    out[key] = valPair.first
                    i = valPair.second
                }
                text.startsWith("null", i) -> i += 4
                text.startsWith("true", i) -> {
                    out[key] = "true"
                    i += 4
                }
                text.startsWith("false", i) -> {
                    out[key] = "false"
                    i += 5
                }
                text[i] == '{' && (key == "parameters" || key == "args") -> {
                    val closeIdx = findMatchingBrace(text, i)
                    if (closeIdx <= i) return null
                    val nested = parseToolArgsObject(text.substring(i, closeIdx + 1)) ?: return null
                    nested.forEach { (nk, nv) -> if (nk !in out) out[nk] = nv }
                    i = closeIdx + 1
                }
                else -> {
                    val numMatch = Regex("""^-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?""")
                        .find(text.substring(i, end)) ?: return null
                    out[key] = numMatch.value
                    i += numMatch.value.length
                }
            }
            skipWs()
            if (i < end) {
                if (text[i] != ',') return null
                i++
                skipWs()
                if (i >= end) return null
            }
        }
        return out
    }

    private fun extractTopLevelObjectField(json: String, field: String): String? {
        var depth = 0
        var i = 0
        while (i < json.length) {
            val ch = json[i]
            when {
                ch == '"' -> {
                    val parsed = readJsonString(json, i) ?: return null
                    val value = parsed.first
                    val end = parsed.second
                    if (depth == 1) {
                        var j = end
                        while (j < json.length && json[j].isWhitespace()) j++
                        if (j < json.length && json[j] == ':') {
                            var k = j + 1
                            while (k < json.length && json[k].isWhitespace()) k++
                            if (value == field) {
                                if (k < json.length && json[k] == '{') {
                                    val closeIdx = findMatchingBrace(json, k)
                                    return if (closeIdx > k) json.substring(k + 1, closeIdx) else null
                                }
                                return null
                            }
                            if (k < json.length && json[k] == '"') {
                                val nestedValue = readJsonString(json, k)
                                if (nestedValue != null) {
                                    i = nestedValue.second
                                    continue
                                }
                            }
                            i = k
                            continue
                        }
                    }
                    i = end
                }
                ch == '{' || ch == '[' -> {
                    depth++
                    i++
                }
                ch == '}' || ch == ']' -> {
                    depth--
                    i++
                }
                else -> i++
            }
        }
        return null
    }

    private fun readJsonString(text: String, quoteIndex: Int): Pair<String, Int>? {
        if (quoteIndex !in text.indices || text[quoteIndex] != '"') return null
        var escaped = false
        val raw = StringBuilder()
        var i = quoteIndex + 1
        while (i < text.length) {
            val ch = text[i]
            if (escaped) {
                raw.append('\\').append(ch)
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == '"') {
                return unescapeJson(raw.toString()) to (i + 1)
            } else {
                raw.append(ch)
            }
            i++
        }
        return null
    }

    private fun extractTopLevelStringField(json: String, field: String): String? {
        var depth = 0
        var i = 0
        while (i < json.length) {
            val ch = json[i]
            when {
                ch == '"' -> {
                    val parsed = readJsonString(json, i) ?: return null
                    val value = parsed.first
                    val end = parsed.second
                    if (depth == 1) {
                        var j = end
                        while (j < json.length && json[j].isWhitespace()) j++
                        if (j < json.length && json[j] == ':') {
                            if (value == field) {
                                var k = j + 1
                                while (k < json.length && json[k].isWhitespace()) k++
                                if (k < json.length && json[k] == '"') {
                                    return readJsonString(json, k)?.first
                                }
                                return null
                            }
                            var k = j + 1
                            while (k < json.length && json[k].isWhitespace()) k++
                            if (k < json.length && json[k] == '"') {
                                val nestedValue = readJsonString(json, k)
                                if (nestedValue != null) {
                                    i = nestedValue.second
                                    continue
                                }
                            }
                            i = k
                            continue
                        }
                    }
                    i = end
                }
                ch == '{' || ch == '[' -> {
                    depth++
                    i++
                }
                ch == '}' || ch == ']' -> {
                    depth--
                    i++
                }
                else -> i++
            }
        }
        return null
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

    private fun unescapeJson(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    '"' -> { out.append('"'); i += 2 }
                    '\\' -> { out.append('\\'); i += 2 }
                    '/' -> { out.append('/'); i += 2 }
                    'n' -> { out.append('\n'); i += 2 }
                    'r' -> { out.append('\r'); i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    'b' -> { out.append('\b'); i += 2 }
                    'f' -> { out.append('\u000C'); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val hex = raw.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                out.append(code.toChar())
                                i += 6
                            } else {
                                out.append(next)
                                i += 2
                            }
                        } else {
                            out.append(next)
                            i += 2
                        }
                    }
                    else -> { out.append(next); i += 2 }
                }
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    /**
     * Normalizes Hindi Devanagari digits/verbs, wake prefixes, whitespace, and
     * lowercase Latin text for deterministic command matching.
     */
    fun normalizeCommandInput(rawInput: String): String {
        val stripped = stripWakePrefix(rawInput.trim())
        val digitMapped = buildString(stripped.length) {
            for (ch in stripped) {
                append(DEVANAGARI_DIGITS[ch] ?: ch)
            }
        }
        var out = digitMapped
        for ((pattern, replacement) in DEVANAGARI_REPLACEMENT_REGEXES) {
            if (pattern.containsMatchIn(out)) {
                out = pattern.replace(out, replacement)
            }
        }
        return out.lowercase(Locale.ROOT)
            .replace(Regex("""\s+"""), " ")
            .replace(Regex("""(\d)\s+%"""), "$1%")
            .trim()
    }

    private fun stripWakePrefix(raw: String): String {
        val m = WAKE_PREFIX_REGEX.find(raw.trim()) ?: return raw.trim()
        val tail = m.groupValues[1].trim()
        return if (tail.isNotEmpty()) tail else raw.trim()
    }

    /** Parses an integer or Hindi/English number word (`ek`, `paanch`, `aadha`, `40`, etc.). */
    fun parseNumberWordOrInt(raw: String): Int? {
        val clean = raw.trim().lowercase(Locale.ROOT).removeSuffix("%").trim()
        clean.toIntOrNull()?.let { return it }
        return NUMBER_WORDS[clean]
    }

    /** Hindi "do" (2) is only a number before a unit (baje/minute/second), not English "do". */
    private fun parseUnitNumber(raw: String): Int? {
        val clean = raw.trim().lowercase(Locale.ROOT)
        if (clean == "do") return 2
        return parseNumberWordOrInt(clean)
    }

    /**
     * Parses alarm/reminder clock time:
     * `7:30`, `7:30 pm`, `19:30`, `7 baje`, `7 baje 30`, `subah 6:30`,
     * `shaam 5 baje`, `saade 7`, `paune 8`, `sawa 7`, `dedh`, `dhai`.
     */
    fun parseAlarmTime(raw: String): Pair<Int, Int>? {
        val norm = normalizeCommandInput(raw)
        val isPmHint = Regex("""\b(?:pm|shaam|sham|raat|night|evening|afternoon|dopahar)\b""").containsMatchIn(norm)
        val isAmHint = Regex("""\b(?:am|subah|morning)\b""").containsMatchIn(norm)

        fun adjustMeridiem(hour24: Int): Int {
            var h = hour24
            if (isPmHint && h in 1..11) h += 12
            if (isAmHint && h == 12) h = 0
            return h.coerceIn(0, 23)
        }

        // Special Hindi half/quarter idioms.
        if (Regex("""\bdedh\b""").containsMatchIn(norm)) {
            return adjustMeridiem(1) to 30
        }
        if (Regex("""\bdhai\b""").containsMatchIn(norm)) {
            return adjustMeridiem(2) to 30
        }
        Regex("""\b(?:saade|sade)\s+([a-z0-9]+)\b""").find(norm)?.let { m ->
            val h = parseUnitNumber(m.groupValues[1]) ?: return@let
            if (h in 1..23) return adjustMeridiem(h) to 30
        }
        Regex("""\bpaune\s+([a-z0-9]+)\b""").find(norm)?.let { m ->
            val targetH = parseUnitNumber(m.groupValues[1]) ?: return@let
            if (targetH in 1..23) {
                val baseH = if (targetH == 1) 12 else targetH - 1
                val finalH = if (targetH == 1 && !isPmHint && isAmHint) 0 else adjustMeridiem(baseH)
                return finalH to 45
            }
        }
        Regex("""\bsawa\s+([a-z0-9]+)\b""").find(norm)?.let { m ->
            val h = parseUnitNumber(m.groupValues[1]) ?: return@let
            if (h in 1..23) return adjustMeridiem(h) to 15
        }

        // HH:MM [am|pm]
        Regex("""\b(\d{1,2})\s*:\s*(\d{1,2})(?:\s*(am|pm))?\b""").find(norm)?.let { m ->
            var h = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: return@let
            val mer = m.groupValues[3]
            if (h !in 0..23 || min !in 0..59) return@let
            if (mer == "pm" && h in 1..11) h += 12
            else if (mer == "am" && h == 12) h = 0
            else h = adjustMeridiem(h)
            return h to min
        }

        // `7 baje 30` or `7 baje` or `at 5`
        Regex("""\b([a-z0-9]+)\s+baje(?:\s+(\d{1,2}))?\b""").find(norm)?.let { m ->
            val h = parseUnitNumber(m.groupValues[1]) ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: 0
            if (h in 0..23 && min in 0..59) return adjustMeridiem(h) to min
        }

        Regex("""\b(?:at|for)\s+(\d{1,2})(?:\s*(am|pm))?\b""").find(norm)?.let { m ->
            var h = m.groupValues[1].toIntOrNull() ?: return@let
            val mer = m.groupValues[2]
            if (h !in 0..23) return@let
            if (mer == "pm" && h in 1..11) h += 12
            else if (mer == "am" && h == 12) h = 0
            else h = adjustMeridiem(h)
            return h to 0
        }

        return null
    }

    /** Parses duration expressions like `10 minute`, `30 second`, `paanch minute`, `aadha ghanta`. */
    fun parseDurationSeconds(raw: String): Int? {
        val norm = normalizeCommandInput(raw)
        if (Regex("""\b(?:aadha|half)\s+(?:hour|ghanta)\b""").containsMatchIn(norm)) return 1800
        if (Regex("""\b(?:aadha|half)\s+(?:minute|min)\b""").containsMatchIn(norm)) return 30

        Regex("""\b([a-z0-9]+)\s*(?:seconds?|secs?|sec)\b""").find(norm)?.let { m ->
            val v = parseUnitNumber(m.groupValues[1]) ?: return@let
            if (v > 0) return v
        }
        Regex("""\b([a-z0-9]+)\s*(?:minutes?|mins?|min)\b""").find(norm)?.let { m ->
            val v = parseUnitNumber(m.groupValues[1]) ?: return@let
            if (v > 0) return v * 60
        }
        Regex("""\b([a-z0-9]+)\s*(?:hours?|hrs?|hr|ghanta|ghante)\b""").find(norm)?.let { m ->
            val v = parseUnitNumber(m.groupValues[1]) ?: return@let
            if (v > 0) return v * 3600
        }
        return null
    }

    /**
     * Recognizes single, unambiguous device commands across English, Hinglish, and Devanagari Hindi.
     * Never intercepts questions (`?`, `kya/kaise/kab/kaun`), chit-chat, or multi-step chains.
     */
    fun matchDirectCommand(rawInput: String): PhoneActionCall? {
        val raw = rawInput.trim()
        if (raw.length < 3 || raw.length > 240) return null

        // Never fast-path questions containing '?'.
        if (raw.contains('?')) return null

        val rawNoWake = stripWakePrefix(raw)
            .replace(Regex("""^(?:ab|abhi|accha|achha|ok|okay)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
        val norm = normalizeCommandInput(rawNoWake)
        if (norm.length < 3) return null

        // Never intercept questions about Reet/Reetu/Reetly or personal/conversational topics.
        val isAboutReet = norm.contains("reet") || norm.contains("reetu") || norm.contains("reetly")
        if (isAboutReet && (
                QUESTION_WORD_REGEX.containsMatchIn(norm) ||
                    norm.contains("batao") || norm.contains("puch") ||
                    norm.contains("dob") || norm.contains("mummy") ||
                    norm.contains("vadodara") || norm.contains("pyar") ||
                    norm.contains("love") || norm.contains("birthday")
                )
        ) {
            return null
        }

        // 0. Exact read/status intents (including fixed Hinglish phrasings like "screen pe kya hai", "battery kitna hai").
        when (norm) {
            "read screen", "screen read karo", "screen pe kya hai", "screen padho" ->
                return PhoneActionCall("read_screen")
            "read clipboard", "clipboard read karo", "clipboard me kya hai", "clipboard mein kya hai", "clipboard dikhao" ->
                return PhoneActionCall("read_clipboard")
            "battery kitna hai", "battery kitni hai", "kitni charge bachi hai", "battery percentage",
            "battery check karo", "check battery", "battery level", "battery batao",
            -> return PhoneActionCall("get_battery")
            "device status", "phone status", "phone status batao", "device status batao",
            "battery status", "storage kitni bachi hai",
            -> return PhoneActionCall("device_status")
            "kaun kaun se apps hain", "installed apps batao", "list apps", "show installed apps", "apps batao" ->
                return PhoneActionCall("list_apps")
            "tum kya yaad rakhti ho", "saved memories dikhao", "list memories", "memories batao", "kya yaad hai" ->
                return PhoneActionCall("list_memories")
            "list notes", "mere notes dikhao", "notes dikhao", "notes batao", "saved notes" ->
                return PhoneActionCall("list_notes")
        }

        // 1. Explicit single-tool payload commands that may contain "aur"/"and" inside their content:
        // 1a. Remember fact
        val rememberRegex = Regex(
            """^(?:yaad\s+rakho|yaad\s+rakhna|yaad\s+rakh|remember\s+that|remember|याद\s+रखो|याद\s+रखना)\s*[:,-]?\s*(.+)$""",
            RegexOption.IGNORE_CASE,
        )
        rememberRegex.find(rawNoWake)?.let { m ->
            val fact = stripOuterQuotes(m.groupValues[1])
            if (fact.length >= 4 && !fact.endsWith("?")) {
                return PhoneActionCall("remember_fact", mapOf("fact" to fact))
            }
        }

        // 1b. Save note
        val noteRegex = Regex(
            """^(?:note\s+banao|note\s+save\s+karo|save\s+note|नोट\s+बनाओ|नोट\s+सेव\s+करो)\s*[:,-]?\s*(.+)$""",
            RegexOption.IGNORE_CASE,
        )
        noteRegex.find(rawNoWake)?.let { m ->
            val content = stripOuterQuotes(m.groupValues[1])
            if (content.length >= 3) {
                return PhoneActionCall("save_note", mapOf("content" to content))
            }
        }

        // 1c. Type & send (kept compatible with existing test: "type Good morning and send")
        val typeSendMatch = Regex(
            """^(?:type|likho|write)\s+(.+?)\s+(?:and\s+send|aur\s+send\s+karo|and\s+enter)$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
        if (typeSendMatch != null) {
            val content = stripOuterQuotes(typeSendMatch.groupValues[1])
            if (content.isNotBlank()) return PhoneActionCall("type_text", mapOf("text" to content, "submit" to "true"))
        }

        // 1d. Explicitly quoted type payload (e.g. type "don't worry") preserved before negative guard.
        val quotedTypeMatch = Regex(
            """^(?:type|likho|write)\s+(?:"([^"]+)"|'([^']+)'|“([^”]+)”|‘([^’]+)’)$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
        if (quotedTypeMatch != null) {
            val content = (1..4).firstNotNullOfOrNull { idx ->
                quotedTypeMatch.groupValues.getOrNull(idx)?.takeIf { it.isNotEmpty() }
            }?.trim().orEmpty()
            if (content.isNotBlank()) return PhoneActionCall("type_text", mapOf("text" to content, "submit" to "false"))
        }

        // 2. Reject any question words, negative imperatives, or multi-step conjunctions for all remaining commands.
        if (QUESTION_WORD_REGEX.containsMatchIn(norm)) return null
        if (MULTI_STEP_CONNECTOR_REGEX.containsMatchIn(norm)) return null
        val negativeCheckBase = norm.replace("do not disturb", "dnd")
        if (NEGATIVE_IMPERATIVE_REGEX.containsMatchIn(negativeCheckBase)) return null

        // Type without send (after conjunction rejection so "type X and Y" isn't split strangely if unintended)
        val typeMatch = Regex("""^(?:type|likho|write)\s+(.+)$""", RegexOption.IGNORE_CASE).find(rawNoWake)
            ?: Regex("""^(?:type|likho|write)\s+(.+)$""", RegexOption.IGNORE_CASE).find(norm)
        if (typeMatch != null) {
            val content = stripOuterQuotes(typeMatch.groupValues[1])
            val lowerContent = content.lowercase(Locale.ROOT)
            val looksMeta = Regex("""^(?:of|about|a|an|the)\b""").containsMatchIn(lowerContent) ||
                lowerContent in setOf("phone", "message", "text")
            if (content.isNotBlank() && !looksMeta) return PhoneActionCall("type_text", mapOf("text" to content, "submit" to "false"))
        }
        if (norm in setOf(
                "press send", "press enter", "send button dabao", "click send", "send dabao",
                "send karo", "send kar do", "send kardo", "send it", "bhej do", "bhejo", "send",
            )
        ) {
            return PhoneActionCall("press_send")
        }

        // 3. YouTube & Spotify playback (preserve original Latin casing from rawNoWake first).
        val ytRegex1 = Regex(
            """^(?:youtube|yt)\s+(?:pe|par|me|mein|on)?\s*(.+?)\s*(?:song|gaana|gana|video|music)?\s*(?:play|chala|chalao|baja|bajao|lagao|start)(?:\s+(?:karo|krdo|do|direct|without\s+asking|bina\s+puche))*$""",
            RegexOption.IGNORE_CASE,
        )
        val ytRegex2 = Regex(
            """^(?:play|chala|chalao|bajao)\s+(.+?)\s+(?:song|gaana|gana|video)?\s*(?:on|in|pe|par|me)\s+(?:youtube|yt)(?:\s+(?:without\s+asking|direct|karo|bina\s+puche))*$""",
            RegexOption.IGNORE_CASE,
        )
        val youtubeMatch = ytRegex1.find(rawNoWake)
            ?: ytRegex2.find(rawNoWake)
            ?: ytRegex1.find(norm)
            ?: ytRegex2.find(norm)
        if (youtubeMatch != null) {
            val query = youtubeMatch.groupValues[1].trim()
            if (query.isNotBlank()) {
                return PhoneActionCall("play_youtube", mapOf("query" to query))
            }
        }

        // Named song/bhajan play command without explicit app name:
        // e.g. "Koi Krishna song play karo" or "Ek Krishna song play karo" (keeps generic "koi gaana chalao" as non-fast-path)
        val namedSongMatch = Regex(
            """^(?:(?:koi|ek)\s+)?(.+?)\s+(?:song|bhajan|track)\s+(?:play|chalao|chala|bajao|lagao)(?:\s+(?:karo|krdo|do))?$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
        if (namedSongMatch != null) {
            val subject = namedSongMatch.groupValues[1].trim()
            val lowerSub = subject.lowercase(Locale.ROOT)
            if (subject.length >= 2 && lowerSub !in setOf("koi", "ek", "achha", "good", "new", "naya", "gaana", "gana")) {
                return PhoneActionCall("play_youtube", mapOf("query" to "$subject song"))
            }
        }

        val spRegex1 = Regex(
            """^(?:spotify)\s+(?:pe|par|me|mein|on)?\s*(.+?)\s*(?:play|chala|chalao|bajao)(?:\s+karo)?$""",
            RegexOption.IGNORE_CASE,
        )
        val spRegex2 = Regex(
            """^(?:play|chala|chalao)\s+(.+?)\s+(?:on|in|pe|par)\s+spotify$""",
            RegexOption.IGNORE_CASE,
        )
        val spotifyMatch = spRegex1.find(rawNoWake)
            ?: spRegex2.find(rawNoWake)
            ?: spRegex1.find(norm)
            ?: spRegex2.find(norm)
        if (spotifyMatch != null) {
            val query = spotifyMatch.groupValues[1].trim()
            if (query.isNotBlank()) return PhoneActionCall("play_spotify", mapOf("query" to query))
        }

        // 4. Lock screen & Global navigation.
        if (norm in setOf("lock screen", "lock phone", "phone lock karo", "screen lock karo", "mobile lock karo", "phone lock")) {
            return PhoneActionCall("lock_device")
        }
        when (norm) {
            "back", "go back", "piche jao", "back karo", "back jao" ->
                return PhoneActionCall("global_action", mapOf("action" to "back"))
            "home", "go home", "home screen", "home screen pe jao", "home jao" ->
                return PhoneActionCall("global_action", mapOf("action" to "home"))
            "recents", "recent apps", "open recents", "recents kholo" ->
                return PhoneActionCall("global_action", mapOf("action" to "recents"))
            "notifications", "open notifications", "notification kholo", "notification dekho" ->
                return PhoneActionCall("global_action", mapOf("action" to "notifications"))
            "quick settings", "open quick settings", "quick settings kholo" ->
                return PhoneActionCall("global_action", mapOf("action" to "quick_settings"))
            "screenshot", "take screenshot", "screenshot lo" ->
                return PhoneActionCall("global_action", mapOf("action" to "screenshot"))
        }

        // 5. Screen touch / tap by coordinates, region, or text.
        val coordMatch = Regex("""^(?:tap|touch|click)(?:\s+at|\s+screen|\s+karo)?\s+(\d{1,4})[\s,]+(\d{1,4})$""").find(norm)
        if (coordMatch != null) {
            return PhoneActionCall(
                "tap_xy",
                mapOf("x" to coordMatch.groupValues[1], "y" to coordMatch.groupValues[2]),
            )
        }
        if (norm in setOf("touch screen", "screen touch", "screen touch karo", "tap screen", "screen pe touch karo", "screen ke beech me touch karo")) {
            return PhoneActionCall("tap_region", mapOf("region" to "center"))
        }
        val tapTextMatch = Regex(
            """^(?:tap|touch|click)\s+(?:on\s+)?["']?(.+?)["']?(?:\s+pe\s+(?:touch|click|tap)\s+karo|\s+karo)?$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
            ?: Regex("""^["']?(.+?)["']?\s+(?:pe|par)\s+(?:touch|click|tap)\s+karo$""", RegexOption.IGNORE_CASE).find(rawNoWake)
        if (tapTextMatch != null) {
            val target = stripOuterQuotes(tapTextMatch.groupValues[1])
            val lowerTarget = target.lowercase(Locale.ROOT)
            val looksNonCommand = lowerTarget.startsWith("here") ||
                lowerTarget.contains("to see") ||
                lowerTarget.contains("meaning") ||
                lowerTarget.contains("matlab")
            if (target.isNotBlank() && !target.equals("screen", ignoreCase = true) && !looksNonCommand) {
                return PhoneActionCall("tap_text", mapOf("text" to target))
            }
        }

        // 6. Scroll & Swipe.
        if (norm in setOf("scroll down", "niche scroll karo", "swipe up")) {
            return PhoneActionCall("scroll", mapOf("direction" to "down"))
        }
        if (norm in setOf("scroll up", "upar scroll karo", "swipe down")) {
            return PhoneActionCall("scroll", mapOf("direction" to "up"))
        }
        if (norm in setOf("next page swipe karo", "swipe left", "agla page swipe karo")) {
            return PhoneActionCall("swipe", mapOf("direction" to "left"))
        }
        if (norm in setOf("previous page swipe karo", "swipe right", "pichhla page swipe karo")) {
            return PhoneActionCall("swipe", mapOf("direction" to "right"))
        }

        // 7. Flashlight.
        if (norm in setOf(
                "flashlight on", "torch on", "flashlight on karo", "torch on karo",
                "torch on kar do", "flashlight on kar do", "torch jalao", "flashlight jalao",
                "torch chalao", "torch chala do", "flashlight chalao", "flashlight chala do",
                "turn on flashlight", "turn flashlight on", "turn on torch", "turn torch on",
                "torch chalu karo",
            )
        ) {
            return PhoneActionCall("toggle_flashlight", mapOf("enabled" to "true"))
        }
        if (norm in setOf(
                "flashlight off", "torch off", "flashlight off karo", "torch off karo",
                "torch off kar do", "flashlight off kar do", "torch band karo", "flashlight band karo",
                "turn off flashlight", "turn flashlight off", "turn off torch", "turn torch off",
            )
        ) {
            return PhoneActionCall("toggle_flashlight", mapOf("enabled" to "false"))
        }

        // 8. Brightness (absolute + relative).
        Regex("""^(?:set\s+)?brightness\s+(?:to\s+)?([a-z0-9]+)\s*%?(?:\s*(?:karo|rakho|set\s+karo))?$""").find(norm)?.let { m ->
            val pct = parseNumberWordOrInt(m.groupValues[1])
            if (pct != null && pct in 0..100) {
                return PhoneActionCall("set_brightness", mapOf("percent" to pct.toString()))
            }
        }
        if (norm in setOf("brightness kam karo", "brightness down", "decrease brightness", "brightness kam", "brightness thodi kam karo")) {
            return PhoneActionCall("set_brightness", mapOf("action" to "down"))
        }
        if (norm in setOf("brightness badhao", "brightness up", "increase brightness", "brightness zyada karo")) {
            return PhoneActionCall("set_brightness", mapOf("action" to "up"))
        }

        // 9. Volume (stream-aware, absolute & relative).
        Regex("""^(?:set\s+)?(?:(media|ring|alarm|notification)\s+)?volume\s+(?:to\s+)?([a-z0-9]+)\s*%?(?:\s*(?:karo|rakho))?$""").find(norm)?.let { m ->
            val stream = m.groupValues[1].ifBlank { "media" }
            val pct = parseNumberWordOrInt(m.groupValues[2])
            if (pct != null && pct in 0..100) {
                return if (m.groupValues[2] == "full") {
                    PhoneActionCall("set_volume", mapOf("stream" to stream, "action" to "max"))
                } else {
                    PhoneActionCall("set_volume", mapOf("stream" to stream, "percent" to pct.toString()))
                }
            }
        }
        if (norm in setOf("volume up", "volume badhao", "awaz badhao", "aawaz badhao", "sound up")) {
            return PhoneActionCall("set_volume", mapOf("action" to "up"))
        }
        if (norm in setOf("volume down", "volume kam karo", "volume thoda kam karo", "volume thodi kam karo", "volume kam kar do", "awaz kam karo", "aawaz kam karo", "sound down")) {
            return PhoneActionCall("set_volume", mapOf("action" to "down"))
        }
        if (norm in setOf("mute volume", "volume mute", "phone mute karo", "mute karo", "awaz band karo")) {
            return PhoneActionCall("set_volume", mapOf("action" to "mute"))
        }
        if (norm in setOf("unmute volume", "volume unmute", "unmute karo")) {
            return PhoneActionCall("set_volume", mapOf("action" to "unmute"))
        }

        // 10. Auto-rotate, Screen timeout, Ringer mode, DND.
        if (norm in setOf("auto rotate on", "auto-rotate on", "auto rotate on karo", "auto rotate chalu karo", "rotation unlock karo")) {
            return PhoneActionCall("set_auto_rotate", mapOf("enabled" to "true"))
        }
        if (norm in setOf("auto rotate off", "auto-rotate off", "auto rotate band karo", "auto-rotate band karo", "rotation lock karo")) {
            return PhoneActionCall("set_auto_rotate", mapOf("enabled" to "false"))
        }
        if (norm.contains("screen timeout") || Regex("""^screen\s+.+?\s+pe\s+band\s+ho$""").matches(norm)) {
            val secs = parseDurationSeconds(norm)
            if (secs != null) {
                return PhoneActionCall("set_screen_timeout", mapOf("seconds" to secs.toString()))
            }
        }

        if (norm in setOf(
                "dnd on", "dnd on karo", "do not disturb on", "do not disturb on karo",
                "dnd chalu karo", "dnd active karo", "do not disturb chalu karo", "silent mode on",
            )
        ) {
            return PhoneActionCall("set_dnd", mapOf("enabled" to "true"))
        }
        if (norm in setOf(
                "dnd off", "dnd off karo", "do not disturb off", "do not disturb off karo",
                "dnd band karo", "do not disturb band karo", "silent mode off",
            )
        ) {
            return PhoneActionCall("set_dnd", mapOf("enabled" to "false"))
        }
        if (norm in setOf("phone silent karo", "silent mode karo", "silent karo", "phone ko silent pe daalo")) {
            return PhoneActionCall("set_ringer_mode", mapOf("mode" to "silent"))
        }
        if (norm in setOf("vibrate mode karo", "phone vibrate karo", "vibrate mode on", "vibrate karo")) {
            return PhoneActionCall("set_ringer_mode", mapOf("mode" to "vibrate"))
        }
        if (norm in setOf("ringtone wapas chalu karo", "normal mode karo", "ring mode on", "ringer normal karo")) {
            return PhoneActionCall("set_ringer_mode", mapOf("mode" to "normal"))
        }

        // 11. Media control.
        if (norm in setOf("next song", "next track", "agla gaana", "skip song")) {
            return PhoneActionCall("media_control", mapOf("command" to "next"))
        }
        if (norm in setOf("previous song", "pichhla gaana", "prev song")) {
            return PhoneActionCall("media_control", mapOf("command" to "previous"))
        }
        if (norm in setOf("pause music", "pause song", "gaana roko", "pause media", "pause karo")) {
            return PhoneActionCall("media_control", mapOf("command" to "pause"))
        }
        if (norm in setOf("play music", "resume music", "gaana chalao", "resume song", "resume karo")) {
            return PhoneActionCall("media_control", mapOf("command" to "play"))
        }
        if (norm in setOf(
                "now playing", "kya chal raha hai", "kya gaana chal raha hai", "kaunsa gaana chal raha hai",
                "kaun sa gaana chal raha hai", "which song is playing", "current song", "abhi kya gaana chal raha hai",
            )
        ) {
            return PhoneActionCall("now_playing")
        }
        if (norm in setOf("music app kholo", "open music app", "music kholo", "gaana app kholo", "music app open karo")) {
            return PhoneActionCall("open_app", mapOf("app" to "music"))
        }
        if (norm in setOf("files kholo", "file manager kholo", "open files", "my files kholo", "files open karo")) {
            return PhoneActionCall("open_app", mapOf("app" to "files"))
        }
        val musicOnAppMatch = Regex(
            """^(?:play|chalao|chala|bajao)\s+(.+?)\s+(?:on|in|pe|par|me|mein)\s+(?:music|music app|local music|phone music)$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
            ?: Regex(
                """^(?:local music|phone music|music app)\s+(?:me|mein|pe|par|on)?\s*(.+?)\s*(?:play|chalao|chala|bajao)(?:\s+karo)?$""",
                RegexOption.IGNORE_CASE,
            ).find(rawNoWake)
        if (musicOnAppMatch != null) {
            val query = musicOnAppMatch.groupValues[1].trim()
            if (query.isNotBlank()) {
                return PhoneActionCall("play_music", mapOf("query" to query))
            }
        }
        when (norm) {
            "aaj ka schedule", "aaj ke events", "aaj ka calendar", "today schedule", "today's schedule",
            "today events",
            -> return PhoneActionCall("query_calendar", mapOf("days" to "1"))
            "calendar dikhao", "calendar events dikhao", "upcoming events", "upcoming schedule", "calendar events",
            -> return PhoneActionCall("query_calendar", mapOf("days" to "7"))
            "calendar kholo", "calendar open karo", "calendar open" ->
                return PhoneActionCall("open_app", mapOf("app" to "calendar"))
        }
        val emailAddressMatch = Regex(
            """^(?:send\s+)?(?:email|mail)\s+(?:to\s+)?([^\s@]+@[^\s@]+\.[a-zA-Z]{2,})(?:\s+(?:about|subject|regarding|ke\s+bare\s+me|ke\s+baare\s+me)\s+(.+))?$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
        if (emailAddressMatch != null) {
            val to = emailAddressMatch.groupValues[1].trim()
            val topic = emailAddressMatch.groupValues[2].trim()
            val args = buildMap {
                put("to", to)
                if (topic.isNotBlank()) {
                    put("subject", topic)
                    put("body", topic)
                }
            }
            return PhoneActionCall("compose_email", args)
        }
        val emailContactMatch = Regex(
            """^(.+?)\s+(?:ko|se)\s+(?:email|mail)\s+(?:karo|kar\s+do|bhejo|likho)(?:\s+(?:about|subject)\s+(.+))?$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
        if (emailContactMatch != null) {
            val target = emailContactMatch.groupValues[1].trim()
            val topic = emailContactMatch.groupValues[2].trim()
            val args = buildMap {
                if (target.contains('@')) put("to", target) else put("name", target)
                if (topic.isNotBlank()) {
                    put("subject", topic)
                    put("body", topic)
                }
            }
            return PhoneActionCall("compose_email", args)
        }
        val saveContactMatch = Regex(
            """^(?:(?:save|add)\s+contact|contact\s+(?:save|add)\s+karo)\s+(.+?)\s+((?:\+?\d[\d\s-]{5,}\d))$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
        if (saveContactMatch != null) {
            val name = saveContactMatch.groupValues[1].trim()
            val phone = saveContactMatch.groupValues[2].trim()
            if (name.isNotBlank() && phone.isNotBlank()) {
                return PhoneActionCall("add_contact", mapOf("name" to name, "phone" to phone))
            }
        }
        val findFileMatch = Regex(
            """^(?:find|search|dhundo|dhoondo)\s+(?:file|files)\s+(.+)$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
            ?: Regex(
                """^(.+?)\s+(?:file|files)\s+(?:dhundo|dhoondo|find\s+karo|search\s+karo)$""",
                RegexOption.IGNORE_CASE,
            ).find(rawNoWake)
        if (findFileMatch != null) {
            val query = findFileMatch.groupValues[1].trim()
            if (query.isNotBlank()) return PhoneActionCall("find_files", mapOf("query" to query))
        }

        // 12. Settings panels (check BEFORE quick_toggle so "wifi settings kholo" opens settings, not quick toggle!).
        val bareSettingsPattern = "(?:wifi|wi-fi|bluetooth|display|brightness|accessibility|keyboard|gboard|battery|location|volume|internet|device admin|hotspot|airplane|dnd|do not disturb|notification|notifications|apps|nfc|security|sound)"
        val qualifiedSettingsPattern = "(?:$bareSettingsPattern|app)"
        val settingsMatch = Regex(
            """^(?:open|kholo)\s+($bareSettingsPattern)$""",
            RegexOption.IGNORE_CASE,
        ).find(norm)
            ?: Regex(
                """^(?:open|kholo)\s+($qualifiedSettingsPattern)\s+(?:settings|panel)$""",
                RegexOption.IGNORE_CASE,
            ).find(norm)
            ?: Regex(
                """^($qualifiedSettingsPattern)\s+(?:settings|panel)(?:\s+(?:kholo|open))?$""",
                RegexOption.IGNORE_CASE,
            ).find(norm)
        if (settingsMatch != null) {
            return PhoneActionCall("open_settings", mapOf("panel" to settingsMatch.groupValues[1].trim()))
        }

        // 13. Guided Quick Settings toggles (Wi-Fi, Bluetooth, Mobile Data, Airplane, Hotspot, Location).
        matchQuickToggle(norm)?.let { return it }

        // 14. Alarms, Timers, Reminders.
        if (norm.contains("alarm")) {
            parseAlarmTime(norm)?.let { (h, min) ->
                return PhoneActionCall("set_alarm", mapOf("hour" to h.toString(), "minute" to min.toString()))
            }
        }
        if (norm.contains("timer")) {
            parseDurationSeconds(norm)?.let { sec ->
                return PhoneActionCall("set_timer", mapOf("seconds" to sec.toString()))
            }
        }
        matchReminder(rawNoWake, norm)?.let { return it }

        // 15. Calls & Dialer.
        matchCallOrDial(rawNoWake, norm)?.let { return it }

        // 16. Forget memory / Delete note.
        Regex("""^(?:ye\s+memory\s+delete\s+karo|forget\s+that|forget\s+memory)\s*[:,-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
            .find(rawNoWake)?.let { m ->
                val q = stripOuterQuotes(m.groupValues[1])
                if (q.isNotBlank()) return PhoneActionCall("forget_fact", mapOf("query" to q))
            }

        // 17. Close app vs Open app (preserve Latin app name casing via rawNoWake first).
        val closeRegex1 = Regex("""^(?:close|band\s+karo|exit)\s+(.+?)(?:\s+app)?$""", RegexOption.IGNORE_CASE)
        val closeRegex2 = Regex("""^(.+?)\s+(?:app\s+)?(?:close|band)\s+karo$""", RegexOption.IGNORE_CASE)
        val closeMatch = closeRegex1.find(rawNoWake)
            ?: closeRegex2.find(rawNoWake)
            ?: closeRegex1.find(norm)
            ?: closeRegex2.find(norm)
        if (closeMatch != null) {
            val target = stripOuterQuotes(closeMatch.groupValues[1])
            val normalizedTarget = if (target == "ये ऐप" || target == "यह ऐप") "current" else target
            return PhoneActionCall("close_app", mapOf("app" to normalizedTarget))
        }

        val sectionMatch = Regex(
            """^([a-zA-Z0-9 ._-]{2,32})\s+(?:section|tab)\s+(?:open\s+karo|kholo|open)$""",
            RegexOption.IGNORE_CASE,
        ).find(rawNoWake)
        if (sectionMatch != null) {
            val tabTarget = stripOuterQuotes(sectionMatch.groupValues[1])
            if (tabTarget.isNotBlank()) {
                return PhoneActionCall("tap_text", mapOf("text" to tabTarget))
            }
        }

        val openRegex1 = Regex("""^(?:open|launch|start)\s+([a-zA-Z0-9 ._-]{2,40})$""", RegexOption.IGNORE_CASE)
        val openRegex2 = Regex("""^([a-zA-Z0-9 ._-]{2,40})\s+(?:open\s+karo|kholo|chalu\s+karo|chalao)$""", RegexOption.IGNORE_CASE)
        val openMatch = openRegex1.find(rawNoWake)
            ?: openRegex2.find(rawNoWake)
            ?: openRegex1.find(norm)
            ?: openRegex2.find(norm)
        if (openMatch != null) {
            val target = stripOuterQuotes(openMatch.groupValues[1])
            val lowerTarget = target.lowercase(Locale.ROOT)
            val invalidOpen = Regex("""^(?:typing|type|to|a|an|the|source)\b""").containsMatchIn(lowerTarget) ||
                Regex("""\b(?:gaana|gana|song|video|torch|flashlight)\b""").containsMatchIn(lowerTarget) ||
                lowerTarget.startsWith("koi ") ||
                lowerTarget in setOf("app", "apps", "it", "this", "that", "something", "anything", "settings", "karo")
            if (target.isNotBlank() && !invalidOpen) {
                return PhoneActionCall("open_app", mapOf("app" to target))
            }
        }

        return null
    }

    private fun matchQuickToggle(norm: String): PhoneActionCall? {
        val settingPattern = "(wifi|wi-fi|bluetooth|mobile\\s+data|data|airplane\\s+mode|flight\\s+mode|airplane|hotspot|location)"
        data class Match(val setting: String, val stateWord: String)

        val parsed: Match? = Regex(
            """^(?:turn|switch)\s+(on|off)\s+$settingPattern$""",
            RegexOption.IGNORE_CASE,
        ).find(norm)?.let { m ->
            Match(m.groupValues[2].trim(), m.groupValues[1])
        } ?: Regex(
            """^(?:turn|switch)\s+$settingPattern\s+(on|off)$""",
            RegexOption.IGNORE_CASE,
        ).find(norm)?.let { m ->
            Match(m.groupValues[1].trim(), m.groupValues[2])
        } ?: Regex(
            """^$settingPattern\s+(?:ko\s+)?(on|off|chalu|band)(?:\s+(?:karo|kar\s+do|kardo))?$""",
            RegexOption.IGNORE_CASE,
        ).find(norm)?.let { m ->
            Match(m.groupValues[1].trim(), m.groupValues[2])
        }
        if (parsed == null || parsed.setting.isBlank() || parsed.stateWord.isBlank()) return null

        val enabled = if (parsed.stateWord in setOf("on", "chalu")) "true" else "false"
        val rawSetting = parsed.setting
        val setting = when {
            rawSetting.contains("wifi") || rawSetting.contains("wi-fi") -> "wifi"
            rawSetting.contains("bluetooth") -> "bluetooth"
            rawSetting.contains("data") -> "mobile_data"
            rawSetting.contains("airplane") || rawSetting.contains("flight") -> "airplane"
            rawSetting.contains("hotspot") -> "hotspot"
            rawSetting.contains("location") -> "location"
            else -> return null
        }
        return PhoneActionCall("quick_toggle", mapOf("setting" to setting, "enabled" to enabled))
    }

    private fun matchReminder(rawNoWake: String, norm: String): PhoneActionCall? {
        if (!norm.contains("remind") && !norm.contains("yaad dila")) return null

        // "15 minute me yaad dilana chai"
        Regex("""^(.+?)\s+(?:me|mein|baad)\s+(?:yaad\s+dilana|yaad\s+dilao|remind\s+me)\s+(.+)$""").find(norm)?.let { m ->
            val secs = parseDurationSeconds(m.groupValues[1])
            val title = m.groupValues[2].trim()
            if (secs != null && title.isNotBlank()) {
                val mins = (secs / 60).coerceAtLeast(1)
                return PhoneActionCall("set_reminder", mapOf("title" to title, "delay_minutes" to mins.toString()))
            }
        }

        // "remind me in 10 minutes to drink water"
        Regex("""^remind\s+me\s+in\s+(.+?)\s+to\s+(.+)$""", RegexOption.IGNORE_CASE).find(rawNoWake)?.let { m ->
            val secs = parseDurationSeconds(m.groupValues[1])
            val title = m.groupValues[2].trim()
            if (secs != null && title.isNotBlank()) {
                val mins = (secs / 60).coerceAtLeast(1)
                return PhoneActionCall("set_reminder", mapOf("title" to title, "delay_minutes" to mins.toString()))
            }
        }

        // "remind me at 5 to call mom"
        Regex("""^remind\s+me\s+at\s+(.+?)\s+to\s+(.+)$""", RegexOption.IGNORE_CASE).find(rawNoWake)?.let { m ->
            val time = parseAlarmTime("at " + m.groupValues[1])
            val title = m.groupValues[2].trim()
            if (time != null && title.isNotBlank()) {
                return PhoneActionCall(
                    "set_reminder",
                    mapOf("title" to title, "hour" to time.first.toString(), "minute" to time.second.toString()),
                )
            }
        }

        // "5 baje yaad dilana call mom"
        Regex("""^(.+?)\s+(?:yaad\s+dilana|yaad\s+dilao)\s+(.+)$""").find(norm)?.let { m ->
            val time = parseAlarmTime(m.groupValues[1])
            val title = m.groupValues[2].trim()
            if (time != null && title.isNotBlank()) {
                return PhoneActionCall(
                    "set_reminder",
                    mapOf("title" to title, "hour" to time.first.toString(), "minute" to time.second.toString()),
                )
            }
        }

        return null
    }

    private fun matchCallOrDial(rawNoWake: String, norm: String): PhoneActionCall? {
        val pronounPrefixRegex = Regex("""^(?:me|mujhe|mere|meri|mera|i|we|us|him|her|them)\b""", RegexOption.IGNORE_CASE)
        val nonCallNounRegex = Regex("""\b(?:log|history|record(?:ing)?|settings|forwarding|waiting|volume)\b""", RegexOption.IGNORE_CASE)
        fun cleanPolite(raw: String): String = raw.trim()
            .replace(Regex("""^(?:please|plz|zara|ek\s+baar|abhi)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:please|plz|zara|ek\s+baar|abhi|fatafat)$""", RegexOption.IGNORE_CASE), "")
            .trim()

        val rawClean = cleanPolite(rawNoWake)
        val normClean = cleanPolite(norm)

        // Dialer prefill: "9876543210 dial karo", "dial 9876543210", "dial Rahul", "Rahul ko dial karo"
        val dialRaw = Regex("""^dial\s+(.+)$""", RegexOption.IGNORE_CASE).find(rawClean)?.groupValues?.getOrNull(1)?.trim()
            ?: Regex("""^(.+?)\s+(?:ko\s+|ne\s+)?dial\s+(?:karo|kar\s+do|kardo)$""", RegexOption.IGNORE_CASE).find(rawClean)?.groupValues?.getOrNull(1)?.trim()
            ?: Regex("""^dial\s+(.+)$""", RegexOption.IGNORE_CASE).find(normClean)?.groupValues?.getOrNull(1)?.trim()
            ?: Regex("""^(.+?)\s+(?:ko\s+|ne\s+)?dial\s+(?:karo|kar\s+do|kardo)$""", RegexOption.IGNORE_CASE).find(normClean)?.groupValues?.getOrNull(1)?.trim()
        if (!dialRaw.isNullOrBlank()) {
            val target = stripOuterQuotes(dialRaw)
            val digits = target.replace(Regex("""[\s-]"""), "")
            return when {
                digits.matches(Regex("""^\+?[0-9*#]{5,16}$""")) ->
                    PhoneActionCall("dial_number", mapOf("phone" to digits))
                target.length in 2..40 &&
                    !target.contains('?') &&
                    !pronounPrefixRegex.containsMatchIn(target) &&
                    target.lowercase(Locale.ROOT) !in setOf("pad", "tone", "number") ->
                    PhoneActionCall("dial_number", mapOf("name" to target))
                else -> null
            }
        }

        // Direct call (always passes through ActionGate / direct-call policy):
        // "9876543210 pe call karo" / "Rahul ko call karo" / "Mummy ko call kar do" / "राहुल को कॉल करो" / "call Rahul"
        val callPattern = Regex(
            """^(.+?)\s*(?:pe|par|ko|ne)\s+(?:call\s+(?:karo|kar\s+do|kardo|lagao|laga\s+do|laga)|phone\s+(?:lagao|laga\s+do|laga|karo|kar\s+do|kardo))$""",
            RegexOption.IGNORE_CASE,
        )
        val verbFirstHindi = Regex(
            """^(?:call|phone)\s+(?:lagao|laga\s+do|karo|kar\s+do|kardo)\s+(.+?)\s*(?:ko|pe|par|ne)?$""",
            RegexOption.IGNORE_CASE,
        )
        val englishCallPattern = Regex(
            """^(?:please\s+)?(?:make\s+a\s+call\s+to|place\s+(?:a\s+)?call\s+to|call\s+to|call|phone|ring)\s+(.+)$""",
            RegexOption.IGNORE_CASE,
        )
        val hindiTarget = callPattern.find(rawClean)?.groupValues?.getOrNull(1)?.trim()
            ?: verbFirstHindi.find(rawClean)?.groupValues?.getOrNull(1)?.trim()
            ?: englishCallPattern.find(rawClean)?.groupValues?.getOrNull(1)?.trim()
            ?: callPattern.find(normClean)?.groupValues?.getOrNull(1)?.trim()
            ?: verbFirstHindi.find(normClean)?.groupValues?.getOrNull(1)?.trim()
            ?: englishCallPattern.find(normClean)?.groupValues?.getOrNull(1)?.trim()

        if (!hindiTarget.isNullOrBlank()) {
            val cleanTarget = cleanPolite(stripOuterQuotes(hindiTarget))
            if (cleanTarget.isBlank() ||
                pronounPrefixRegex.containsMatchIn(cleanTarget) ||
                nonCallNounRegex.containsMatchIn(cleanTarget)
            ) {
                return null
            }
            val digits = cleanTarget.replace(Regex("""[\s-]"""), "")
            return if (digits.matches(Regex("""^\+?\d{5,15}$"""))) {
                PhoneActionCall("call_number", mapOf("phone" to digits))
            } else if (cleanTarget.length in 2..40 && !cleanTarget.contains('?')) {
                PhoneActionCall("call_number", mapOf("name" to cleanTarget))
            } else {
                null
            }
        }
        return null
    }

    private fun stripOuterQuotes(raw: String): String {
        var text = raw.trim()
        val pairs = listOf('"' to '"', '\'' to '\'', '“' to '”', '‘' to '’')
        while (true) {
            var changed = false
            for ((open, close) in pairs) {
                if (text.length >= 2 && text.first() == open && text.last() == close) {
                    text = text.substring(1, text.length - 1).trim()
                    changed = true
                }
            }
            if (!changed) break
        }
        return text
    }
}

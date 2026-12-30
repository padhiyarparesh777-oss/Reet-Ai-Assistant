package com.reet.reetu2.ai

import com.reet.reetu2.terminal.TermuxCommandPolicy
import java.util.Locale

data class PendingConfirmation(
    val call: PhoneActionCall,
    val promptHinglish: String,
    val detail: String,
    val createdAtMs: Long,
    val expiresAtMs: Long,
    val conversationId: Long = 0L,
    val speakAfter: Boolean = false,
)

enum class ConfirmIntent {
    APPROVE,
    REJECT,
    UNRELATED,
}

sealed class GateDecision {
    data class Allow(val tier: RiskTier, val call: PhoneActionCall) : GateDecision()
    data class RequireConfirmation(
        val call: PhoneActionCall,
        val promptHinglish: String,
        val detail: String,
        val expiresAtMs: Long,
    ) : GateDecision()

    data class Refuse(val call: PhoneActionCall, val reason: String) : GateDecision()
}

/**
 * Pure-Kotlin risk & confirmation gate shared by deterministic fast-path
 * commands and LLM tool-loop calls.
 */
object ActionGate {

    const val DEFAULT_VOICE_TIMEOUT_MS = 20_000L
    const val DEFAULT_CHAT_TIMEOUT_MS = 45_000L

    private val T3_ARG_PATTERNS = listOf(
        Regex("""\bsu\s+-c\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:adb|shizuku|rish)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:disable|remove)\s+(?:device\s+)?admin\b""", RegexOption.IGNORE_CASE),
        Regex("""\bbypass\s+(?:lock|pin|security|emi|device\s*owner)\b""", RegexOption.IGNORE_CASE),
    )

    private val SECRET_IN_VALUE_REGEX = Regex(
        """\b(?:password|passcode|otp|cvv|atm\s*pin|upi\s*pin|mpin|tpin|secret[\s_-]*key|api[\s_-]*key|access[\s_-]*token|private[\s_-]*key|bearer|pin\s*(?:is|hai|=|:|number))\b""",
        RegexOption.IGNORE_CASE,
    )

    private val SENSITIVE_UI_TARGET_REGEX = Regex(
        """\b(?:send|submit|pay|payment|transfer|delete|remove|uninstall|force\s*stop|confirm|buy|purchase|order|checkout|logout|log\s*out|deactivate|disable)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val URL_SCHEME_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")
    private val HTTP_HOST_REGEX = Regex("""^https?://[^\s/]+""", RegexOption.IGNORE_CASE)

    private val APPROVE_WORDS = setOf(
        "haan", "han", "ha", "haa", "yes", "yep", "yeah", "ok", "okay", "sure",
        "confirm", "theek", "thik", "chalega", "ji",
        "हाँ", "हां", "जी", "ठीक",
    )

    private val REJECT_WORDS = setOf(
        "nahi", "na", "no", "nope", "cancel", "ruko", "ruk", "mat", "chhodo",
        "chodo", "rehne", "drop", "stop", "abort", "dont", "नहीं", "मत", "रुको",
        "कैंसल", "रद्द", "छोड़ो",
    )

    private val CONFIRM_FILLER_WORDS = setOf(
        "kar", "karo", "kardo", "do", "de", "dena", "dijiye", "please", "plz",
        "abhi", "jaldi", "turant", "bhai", "yaar", "hai", "it", "this", "that",
        "bhej", "bhejo", "laga", "lagao",
        "करो", "कर", "दो", "दे", "है",
    )

    private val APPROVE_SET = setOf(
        "haan", "han", "ha", "haa", "yes", "yep", "yeah", "ok", "okay", "sure",
        "kar do", "kardo", "kar de", "karde", "bhej do", "call karo", "laga do",
        "theek hai", "thik hai", "chalega", "confirm", "go ahead", "do it",
        "haan kar do", "haan kardo", "yes do it", "yes please",
        "हाँ", "हां", "जी", "कर दो", "कर दे", "ठीक है", "भेज दो",
    )

    private val REJECT_SET = setOf(
        "nahi", "na", "no", "nope", "cancel", "ruko", "ruk", "mat karo", "mat",
        "chhodo", "chodo", "rehne do", "rehndo", "drop", "stop", "abort",
        "dont", "nahi cancel", "mat bhejo", "cancel karo",
        "नहीं", "मत करो", "रुको", "कैंसल", "रद्द", "छोड़ो",
    )

    fun evaluate(
        call: PhoneActionCall,
        nowMs: Long = System.currentTimeMillis(),
        confirmTimeoutMs: Long = DEFAULT_CHAT_TIMEOUT_MS,
    ): GateDecision {
        val tool = call.tool.trim().lowercase(Locale.ROOT)
        val args = call.args
        val spec = ToolCatalog.find(tool)
            ?: return GateDecision.Refuse(call, "Unknown tool '$tool' allowed nahi hai.")

        // 1. T3 Refuse: disallowed tools, security/root/ADB args, password/OTP handling.
        if (spec.riskTier == RiskTier.T3_REFUSE) {
            return GateDecision.Refuse(
                call,
                "Security restriction: '$tool' allowed nahi hai.",
            )
        }
        val combinedArgs = args.values.joinToString(" ")
        if (T3_ARG_PATTERNS.any { it.containsMatchIn(combinedArgs) }) {
            return GateDecision.Refuse(
                call,
                "Root, ADB, Shizuku, ya security bypass allowed nahi hai.",
            )
        }
        if ((tool == "type_text" || (tool == "android_control" && args["action"]?.equals("type_text", ignoreCase = true) == true)) &&
            args["is_password"]?.equals("true", ignoreCase = true) == true
        ) {
            return GateDecision.Refuse(
                call,
                "Password fields me automated typing security ke liye blocked hai.",
            )
        }
        val secretPayload = when (tool) {
            "remember_fact" -> listOfNotNull(args["fact"], args["text"], args["memory"]).joinToString(" ")
            "save_note" -> listOfNotNull(args["title"], args["content"], args["text"], args["note"]).joinToString(" ")
            else -> ""
        }
        if (secretPayload.isNotBlank() && (
                MemoryEngine.isSensitiveSecret(secretPayload) ||
                    SECRET_IN_VALUE_REGEX.containsMatchIn(secretPayload)
                )
        ) {
            return GateDecision.Refuse(
                call,
                "Passwords, PIN, aur OTP memory ya notes me save nahi kar sakti.",
            )
        }
        if (tool == "run_terminal") {
            val command = args["command"].orEmpty()
            val workdir = args["workdir"].orEmpty()
            val timeout = args["timeout_sec"].orEmpty()
            val policy = TermuxCommandPolicy.evaluate(
                command = command,
                workdir = workdir,
                timeoutSec = timeout,
            )
            if (!policy.allowed) {
                return GateDecision.Refuse(call, policy.reason)
            }
        }
        if (tool == "open_url") {
            val rawUrl = (args["url"] ?: args["query"]).orEmpty().trim()
            val lowerUrl = rawUrl.lowercase(Locale.ROOT)
            if (rawUrl.any { it.isISOControl() }) {
                return GateDecision.Refuse(call, "Unsafe URL allowed nahi hai.")
            }
            val scheme = URL_SCHEME_REGEX.find(rawUrl)?.value?.lowercase(Locale.ROOT)
            if (scheme != null && scheme != "http:" && scheme != "https:") {
                return GateDecision.Refuse(call, "Unsafe URL scheme allowed nahi hai.")
            }
            if ((scheme == "http:" || scheme == "https:") && !HTTP_HOST_REGEX.containsMatchIn(rawUrl)) {
                return GateDecision.Refuse(call, "Valid http/https URL chahiye.")
            }
            if (lowerUrl.startsWith("//") || rawUrl.startsWith("/") || rawUrl.contains("\\")) {
                return GateDecision.Refuse(call, "Unsafe URL allowed nahi hai.")
            }
        }

        val controlAction = if (tool == "android_control") {
            args["action"].orEmpty().trim().lowercase(Locale.ROOT)
        } else {
            ""
        }
        val sensitiveUiTarget = when {
            tool in setOf("tap_text", "tap_node") -> listOfNotNull(
                args["text"], args["label"], args["target"], args["description"], args["content"],
            ).joinToString(" ")
            tool == "android_control" && controlAction in setOf("tap", "double_tap", "long_press") ->
                listOfNotNull(args["target"], args["text"], args["label"]).joinToString(" ")
            else -> ""
        }
        val sensitiveUiTap = (tool in setOf("tap_text", "tap_node") ||
            (tool == "android_control" && controlAction in setOf("tap", "double_tap", "long_press"))) &&
            SENSITIVE_UI_TARGET_REGEX.containsMatchIn(sensitiveUiTarget)
        // Coordinate taps and long presses are blind/irreversible enough to always confirm.
        val coordinateOrLongPressTap = when {
            tool in setOf("tap_xy", "tap_region", "long_press") -> true
            tool in setOf("tap_text", "tap_node") &&
                args["long_press"]?.equals("true", ignoreCase = true) == true -> true
            tool == "android_control" && controlAction == "long_press" -> true
            tool == "android_control" && controlAction in setOf("tap", "double_tap") &&
                (args["long_press_ms"] != null ||
                    (args["target"].isNullOrBlank() && args["label"].isNullOrBlank() &&
                        args["index"].isNullOrBlank() && !args["x"].isNullOrBlank() && !args["y"].isNullOrBlank())) -> true
            else -> false
        }
        val androidControlConfirmable = tool == "android_control" && when (controlAction) {
            "type_text" -> args["enter"]?.equals("true", ignoreCase = true) == true ||
                args["submit"]?.equals("true", ignoreCase = true) == true
            "key" -> args["key"].orEmpty().trim().lowercase(Locale.ROOT) in setOf("enter", "return", "lock", "power")
            "run_plan" -> planContainsConfirmableStep(args["plan"].orEmpty())
            else -> false
        }
        val keyConfirmable = tool == "press_key" &&
            args["key"].orEmpty().trim().lowercase(Locale.ROOT) in setOf("enter", "return", "lock", "power")
        val planConfirmable = tool == "run_ui_plan" && planContainsConfirmableStep(args["plan"].orEmpty())

        // 2. T2 Require Confirmation: direct calls, sends, mass wipes, sensitive UI taps,
        // coordinate taps, long-press gestures, submit keys, and sensitive plans.
        val requiresConfirm = when {
            spec.riskTier == RiskTier.T2_CONFIRM -> true
            sensitiveUiTap -> true
            coordinateOrLongPressTap -> true
            androidControlConfirmable -> true
            keyConfirmable -> true
            planConfirmable -> true
            tool == "type_text" && (
                args["submit"]?.equals("true", ignoreCase = true) == true ||
                    args["enter"]?.equals("true", ignoreCase = true) == true
                ) -> true
            tool == "forget_fact" && args["all"]?.equals("true", ignoreCase = true) == true -> true
            tool == "delete_note" && args["all"]?.equals("true", ignoreCase = true) == true -> true
            else -> false
        }

        if (requiresConfirm) {
            val (prompt, detail) = buildConfirmPrompt(tool, args)
            return GateDecision.RequireConfirmation(
                call = call,
                promptHinglish = prompt,
                detail = detail,
                expiresAtMs = nowMs + confirmTimeoutMs.coerceAtLeast(1_000L),
            )
        }

        // 3. T0 / T1 Allow.
        return GateDecision.Allow(spec.riskTier, call)
    }

    fun isExpired(pending: PendingConfirmation, nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs > pending.expiresAtMs

    fun confirmationPrompt(call: PhoneActionCall): Pair<String, String> =
        buildConfirmPrompt(call.tool.trim().lowercase(Locale.ROOT), call.args)

    fun classifyConfirmation(userInput: String): ConfirmIntent {
        val cleaned = userInput.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("""['’]"""), "")
            .replace(Regex("""[.,!?;:"()\-]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isEmpty()) return ConfirmIntent.UNRELATED

        if (cleaned in REJECT_SET) return ConfirmIntent.REJECT
        if (cleaned in APPROVE_SET) return ConfirmIntent.APPROVE

        val words = cleaned.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 5) return ConfirmIntent.UNRELATED
        val hasReject = words.any { it in REJECT_WORDS }
        val hasApprove = words.any { it in APPROVE_WORDS }
        if (hasReject) {
            val allKnown = words.all { it in REJECT_WORDS || it in APPROVE_WORDS || it in CONFIRM_FILLER_WORDS }
            return if (allKnown) ConfirmIntent.REJECT else ConfirmIntent.UNRELATED
        }
        if (hasApprove) {
            val allKnown = words.all { it in APPROVE_WORDS || it in CONFIRM_FILLER_WORDS }
            return if (allKnown) ConfirmIntent.APPROVE else ConfirmIntent.UNRELATED
        }
        return ConfirmIntent.UNRELATED
    }

    private fun buildConfirmPrompt(tool: String, args: Map<String, String>): Pair<String, String> =
        when (tool) {
            "call_number" -> {
                val name = args["name"].orEmpty().trim()
                val phone = args["phone"].orEmpty().trim()
                val target = name.ifBlank { phone }.ifBlank { "is number" }
                val detailTarget = if (name.isNotBlank() && phone.isNotBlank()) "$name ($phone)" else target
                "$target ko call karun?" to "Direct phone call: $detailTarget"
            }
            "run_terminal" -> {
                val cmd = args["command"].orEmpty().trim().replace('\n', ' ').take(160)
                "\"$cmd\" Termux me chalau?" to "Termux command: $cmd"
            }
            "press_send" -> "Send button dabaaun?" to "Submit / tap Send on active screen"
            "type_text" -> {
                val preview = args["text"].orEmpty().trim().take(40)
                "\"$preview\" likh kar bhej doon?" to "Type & send: $preview"
            }
            "forget_fact" -> "Saari saved memories delete kar doon?" to "Clear all local memories"
            "delete_note" -> "Saare saved notes delete kar doon?" to "Clear all local notes"
            "tap_text", "tap_node" -> {
                val target = (args["text"] ?: args["label"] ?: args["target"]).orEmpty().trim()
                val label = target.ifBlank { "sensitive button" }
                "$label tap karun?" to "Sensitive UI tap: $label"
            }
            "tap_xy" -> {
                val x = args["x"].orEmpty().trim()
                val y = args["y"].orEmpty().trim()
                "Screen par ($x, $y) tap karun?" to "Coordinate tap: ($x, $y)"
            }
            "tap_region" -> {
                val region = args["region"].orEmpty().trim().ifBlank { "screen" }
                "$region region tap karun?" to "Region tap: $region"
            }
            "long_press" -> {
                val target = (args["text"] ?: args["label"] ?: args["index"]).orEmpty().trim()
                val label = target.ifBlank { "screen element" }
                "$label long-press karun?" to "Long press: $label"
            }
            "press_key" -> {
                val k = args["key"].orEmpty().trim().ifBlank { "key" }
                "'$k' key press karun?" to "Press key: $k"
            }
            "run_ui_plan" -> "Multi-step UI plan chalau?" to "Execute ADVPILOT 1 plan"
            "android_control" -> {
                val act = args["action"].orEmpty().trim().lowercase(Locale.ROOT)
                when (act) {
                    "type_text" -> {
                        val preview = args["text"].orEmpty().trim().take(40)
                        "\"$preview\" likh kar bhej doon?" to "Type & send: $preview"
                    }
                    "tap", "double_tap", "long_press" -> {
                        val target = (args["target"] ?: args["label"] ?: args["text"]).orEmpty().trim()
                        if (target.isNotBlank()) "$target par $act karun?" to "$act: $target"
                        else "Screen par (${args["x"].orEmpty()}, ${args["y"].orEmpty()}) par $act karun?" to "$act @ (${args["x"].orEmpty()}, ${args["y"].orEmpty()})"
                    }
                    "key" -> "'${args["key"].orEmpty()}' key press karun?" to "Key: ${args["key"].orEmpty()}"
                    else -> "Android action '$act' chalau?" to "android_control: $act"
                }
            }
            else -> "${ToolCatalog.titleFor(tool)} chalau?" to tool
        }

    private fun planContainsConfirmableStep(plan: String): Boolean {
        val lines = plan.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        return lines.any { line ->
            line == "ENTER" ||
                (line.startsWith("TAP ") && SENSITIVE_UI_TARGET_REGEX.containsMatchIn(line))
        }
    }
}

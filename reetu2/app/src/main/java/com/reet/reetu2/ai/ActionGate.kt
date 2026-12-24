package com.reet.reetu2.ai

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

    const val DEFAULT_VOICE_TIMEOUT_MS = 8_000L
    const val DEFAULT_CHAT_TIMEOUT_MS = 45_000L

    private val T3_ARG_PATTERNS = listOf(
        Regex("""\bsu\s+-c\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:adb|shizuku|rish)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:disable|remove)\s+(?:device\s+)?admin\b""", RegexOption.IGNORE_CASE),
        Regex("""\bbypass\s+(?:lock|pin|security|emi|device\s*owner)\b""", RegexOption.IGNORE_CASE),
    )

    private val SECRET_IN_VALUE_REGEX = Regex(
        """\b(?:password|passcode|otp|cvv|atm\s*pin|pin\s*(?:is|hai|=|:))\b""",
        RegexOption.IGNORE_CASE,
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
        "dont", "don't", "nahi cancel", "mat bhejo", "cancel karo",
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

        // 1. T3 Refuse: disallowed tools, security/root/ADB args, password/OTP handling.
        if (spec?.riskTier == RiskTier.T3_REFUSE) {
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
        if (tool == "type_text" && args["is_password"]?.equals("true", ignoreCase = true) == true) {
            return GateDecision.Refuse(
                call,
                "Password fields me automated typing security ke liye blocked hai.",
            )
        }
        if (tool == "remember_fact" && SECRET_IN_VALUE_REGEX.containsMatchIn(args["fact"].orEmpty())) {
            return GateDecision.Refuse(
                call,
                "Passwords, PIN, aur OTP memory me save nahi kar sakti.",
            )
        }
        if (tool == "open_url") {
            val rawUrl = (args["url"] ?: args["query"]).orEmpty().trim().lowercase(Locale.ROOT)
            if (rawUrl.startsWith("javascript:") || rawUrl.startsWith("file://")) {
                return GateDecision.Refuse(call, "Unsafe URL scheme allowed nahi hai.")
            }
        }

        // 2. T2 Require Confirmation: direct calls, sends, mass wipes.
        val requiresConfirm = when {
            spec?.riskTier == RiskTier.T2_CONFIRM -> true
            tool == "type_text" && args["submit"]?.equals("true", ignoreCase = true) == true -> true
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
        val tier = spec?.riskTier ?: RiskTier.T1_AUTO_SAFE
        return GateDecision.Allow(tier, call)
    }

    fun isExpired(pending: PendingConfirmation, nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs > pending.expiresAtMs

    fun classifyConfirmation(userInput: String): ConfirmIntent {
        val cleaned = userInput.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("""[.,!?;:'"()]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isEmpty()) return ConfirmIntent.UNRELATED

        if (cleaned in REJECT_SET) return ConfirmIntent.REJECT
        if (cleaned in APPROVE_SET) return ConfirmIntent.APPROVE

        val words = cleaned.split(" ")
        if (words.size <= 4) {
            if (words.any { it in setOf("nahi", "no", "cancel", "ruko", "mat", "नहीं", "रुको") }) {
                return ConfirmIntent.REJECT
            }
            if (words.any { it in setOf("haan", "han", "yes", "ok", "okay", "हाँ", "हां") }) {
                return ConfirmIntent.APPROVE
            }
        }
        return ConfirmIntent.UNRELATED
    }

    private fun buildConfirmPrompt(tool: String, args: Map<String, String>): Pair<String, String> =
        when (tool) {
            "call_number" -> {
                val target = (args["name"] ?: args["phone"]).orEmpty().trim().ifBlank { "is number" }
                "$target ko call karun?" to "Direct phone call: $target"
            }
            "press_send" -> "Send button dabaaun?" to "Submit / tap Send on active screen"
            "type_text" -> {
                val preview = args["text"].orEmpty().trim().take(40)
                "\"$preview\" likh kar bhej doon?" to "Type & send: $preview"
            }
            "forget_fact" -> "Saari saved memories delete kar doon?" to "Clear all local memories"
            "delete_note" -> "Saare saved notes delete kar doon?" to "Clear all local notes"
            else -> "${ToolCatalog.titleFor(tool)} chalau?" to tool
        }
}

package com.reet.reetu2.monitor

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure-Kotlin sanitizer/fingerprint helpers for Reet System Guardian.
 *
 * Diagnostics must never persist API keys, auth tokens, passwords/OTP/PIN values
 * or email addresses. Microphone audio and conversation bodies are never captured
 * by the monitor in the first place; this sanitizer is the second line of defense.
 */
object GuardianSanitizer {

    const val DEFAULT_MAX_MESSAGE = 800
    const val DEFAULT_MAX_DETAIL = 2_000
    const val DEFAULT_MAX_STACK = 4_500

    private val bearerPattern = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/\-]+=*""")
    private val authorizationHeader = Regex("""(?i)(authorization["']?\s*[:=]\s*["']?)(?:[A-Za-z0-9._~+/\-]+\s+)?[A-Za-z0-9._~+/\-]+=*""")
    private val jsonSecret = Regex("""(?i)("(?:api_?key|key|token|access_?token|refresh_?token|secret|password|passwd|authorization|client_?secret)"\s*:\s*")([^"]*)(")""")
    private val querySecret = Regex("""(?i)((?:api_?key|key|token|access_?token|secret|password|passwd|sig|signature)=)([^&\s"'<>]+)""")
    private val keyValueSecret = Regex("""(?i)\b(password|passwd|pwd|otp|pin|api_?key|token|secret)\s*[:=]\s*["']?[^\s"',;]+["']?""")
    private val googleKey = Regex("""\bAIza[0-9A-Za-z_\-]{16,}\b""")
    private val openAiStyleKey = Regex("""\b(?:sk|pk|rk|gsk|xai|hf|re)_[A-Za-z0-9_\-]{12,}\b""")
    private val genericLongToken = Regex("""\b[A-Za-z0-9_\-]{40,}\b""")
    private val emailPattern = Regex("""\b[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}\b""")
    private val uuidPattern = Regex("""\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b""")
    private val hexLongPattern = Regex("""\b[0-9a-fA-F]{16,}\b""")
    private val numberPattern = Regex("""\d+""")
    private val whitespacePattern = Regex("""\s+""")

    private val httpPatterns = listOf(
        Regex("""\((\d{3})\)"""),
        Regex("""(?i)HTTP\s*(?:status)?\s*[:=]?\s*(\d{3})"""),
        Regex("""(?i)status(?:\s*code)?\s*[:=]?\s*(\d{3})"""),
        Regex("""\b([45]\d{2})\b"""),
    )

    fun sanitizeText(
        raw: String?,
        maxLength: Int = DEFAULT_MAX_MESSAGE,
    ): String {
        if (raw.isNullOrEmpty()) return ""
        var text = raw
        text = bearerPattern.replace(text, "Bearer [redacted]")
        text = authorizationHeader.replace(text) { m -> "${m.groupValues[1]}[redacted]" }
        text = jsonSecret.replace(text) { m -> "${m.groupValues[1]}[redacted]${m.groupValues[3]}" }
        text = keyValueSecret.replace(text) { m -> "${m.groupValues[1]}=[redacted]" }
        text = querySecret.replace(text) { m -> "${m.groupValues[1]}[redacted]" }
        text = googleKey.replace(text, "[redacted-api-key]")
        text = openAiStyleKey.replace(text, "[redacted-api-key]")
        text = genericLongToken.replace(text, "[redacted-token]")
        text = emailPattern.replace(text, "[redacted-email]")
        if (text.length > maxLength) {
            val cut = maxLength.coerceAtLeast(64)
            text = text.take(cut).trimEnd() + "\n…[truncated]"
        }
        return text
    }

    fun exceptionTypeOf(throwable: Throwable?): String {
        if (throwable == null) return ""
        val name = throwable.javaClass.name
        return sanitizeText(name, 160)
    }

    fun stackTraceOf(throwable: Throwable?): String {
        if (throwable == null) return ""
        return sanitizeText(runCatching { throwable.stackTraceToString() }.getOrDefault(throwable.toString()), DEFAULT_MAX_STACK)
    }

    /** Stable short fingerprint used to dedupe events and notebook entries. */
    fun fingerprint(
        component: GuardianComponent,
        message: String,
        exceptionType: String = "",
    ): String {
        val normalized = message
            .lowercase(Locale.ROOT)
            .replace(uuidPattern, "#")
            .replace(hexLongPattern, "#")
            .replace(numberPattern, "#")
            .replace(whitespacePattern, " ")
            .trim()
            .take(220)
        val basis = "${component.name}|${exceptionType.trim().lowercase(Locale.ROOT)}|$normalized"
        val digest = MessageDigest.getInstance("SHA-256").digest(basis.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private val errorIdFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    fun errorId(timestamp: Long, fingerprint: String): String {
        val stamp = Instant.ofEpochMilli(timestamp)
            .atZone(ZoneId.systemDefault())
            .format(errorIdFormatter)
        val suffix = fingerprint.filter { it.isLetterOrDigit() }.take(4).uppercase(Locale.ROOT).padEnd(4, '0')
        return "ERR-$stamp-$suffix"
    }

    /** Extracts an HTTP status code (400..599) from provider/network error text if present. */
    fun extractHttpCode(message: String?): Int? {
        if (message.isNullOrBlank()) return null
        for (pattern in httpPatterns) {
            val match = pattern.find(message) ?: continue
            val code = match.groupValues.getOrNull(1)?.toIntOrNull() ?: continue
            if (code in 400..599) return code
        }
        return null
    }

    fun severityForHttp(code: Int?): GuardianSeverity = when {
        code == null -> GuardianSeverity.ERROR
        code == 401 || code == 403 || code == 429 || code in 500..599 -> GuardianSeverity.ERROR
        code in 400..499 -> GuardianSeverity.WARNING
        else -> GuardianSeverity.INFO
    }

    fun isTimeoutMessage(message: String?): Boolean {
        val text = message?.lowercase(Locale.ROOT).orEmpty()
        return listOf("timeout", "timed out", "deadline exceeded", "read timed out", "connect timed out").any {
            text.contains(it)
        }
    }

    fun shortComponentLabel(component: GuardianComponent, agent: String?): GuardianComponent {
        if (component != GuardianComponent.VOICE_ENGINE) return component
        return if (agent?.contains("JARVIS", ignoreCase = true) == true) {
            GuardianComponent.JARVIS_VOICE
        } else {
            GuardianComponent.REET_VOICE
        }
    }
}

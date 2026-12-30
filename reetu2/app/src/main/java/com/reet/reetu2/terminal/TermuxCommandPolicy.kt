package com.reet.reetu2.terminal

import java.util.Locale

/**
 * Pure-Kotlin safety policy for Termux `RUN_COMMAND` execution.
 *
 * Termux commands run inside Termux's own unprivileged app sandbox (UID `u0_aXXX`).
 * Reetu2.0 never requests root, ADB, Shizuku or privileged system APIs; this policy
 * additionally refuses root escalation, device/security tampering and destructive
 * system-partition commands before anything is sent to Termux.
 */
data class TerminalPolicyDecision(
    val allowed: Boolean,
    val reason: String = "",
    val normalizedCommand: String = "",
    val workdirArg: String = TERMUX_HOME,
    val timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
) {
    companion object {
        const val TERMUX_HOME = "/data/data/com.termux/files/home"
        const val DEFAULT_TIMEOUT_SECONDS = 30
        const val MIN_TIMEOUT_SECONDS = 5
        const val MAX_TIMEOUT_SECONDS = 120
        const val MAX_COMMAND_LENGTH = 4_000
    }
}

object TermuxCommandPolicy {
    val TERMUX_HOME: String = TerminalPolicyDecision.TERMUX_HOME
    val TERMUX_HOME_ALIAS: String = "/data/user/0/com.termux/files/home"
    const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"

    private val BLOCKED_RULES: List<Pair<Regex, String>> = listOf(
        Regex(
            """(?<![\w-])(?:su|sudo|tsu|magisk|supersu|superuser|ksu|kernel-su)(?![\w-])""",
            RegexOption.IGNORE_CASE,
        ) to "Root/su privilege escalation Reetu2 me allowed nahi hai. Termux unprivileged sandbox me hi chalega.",
        Regex(
            """(?<![\w-])(?:adb|shizuku|rish)(?![\w-])""",
            RegexOption.IGNORE_CASE,
        ) to "ADB, Shizuku aur Rish commands allowed nahi hain — sirf sanctioned Termux RUN_COMMAND API use hota hai.",
        Regex(
            """(?:^|[;&|()\n]\s*)(?:/\S*/)?(?:setenforce|fastboot|mkfs(?:\.\w+)?|fdisk|parted|debuggerd)\b""",
            RegexOption.IGNORE_CASE,
        ) to "System/security tampering command refused.",
        Regex(
            """\b(?:reboot|shutdown|poweroff|halt)\b""",
            RegexOption.IGNORE_CASE,
        ) to "Device power commands allowed nahi hain.",
        Regex(
            """\b(?:pm|cmd|am)\s+(?:(?:package|activity|user|appops|device_config|window|display|input|media|notification|overlay|permission|role|shortcut|statusbar|storage|telephony|connectivity)\s+)?(?:install|uninstall|clear|grant|revoke|disable|enable|hide|unhide|suspend|unsuspend|force-stop|kill|set-|start|broadcast|device_config|appops)\b""",
            RegexOption.IGNORE_CASE,
        ) to "Package/activity/system control shell commands allowed nahi hain (use sanctioned Reetu2 device tools).",
        Regex(
            """\b(?:settings\s+put|appops\s+set|device_policy|dpm\s+|service\s+call)\b""",
            RegexOption.IGNORE_CASE,
        ) to "Privileged Android shell commands allowed nahi hain.",
        Regex(
            """\bmount\s+(?:-[a-zA-Z]+\s+)*-[a-zA-Z]*o\s+remount\b|\bremount\b""",
            RegexOption.IGNORE_CASE,
        ) to "System partition remount allowed nahi hai.",
        Regex(
            """(?:>>?|\btee\b(?:\s+-a)?|\bdd\s+[^\n]*\bof=)\s*\S*(?:/system/|/vendor/|/product/|/data/system/|/data/adb/|/dev/block/|/proc/sys/|/sys/)""",
            RegexOption.IGNORE_CASE,
        ) to "System partition ya raw block device me write allowed nahi hai.",
        Regex(
            """\b(?:rm)\s+(?:-[a-zA-Z]*[rR][a-zA-Z]*f|-[a-zA-Z]*f[a-zA-Z]*[rR])\s+(?:--no-preserve-root\s+)?/(?:\s|$|\*)""",
            RegexOption.IGNORE_CASE,
        ) to "Root filesystem delete (rm -rf /) refused.",
        Regex(
            """\bdd\s+[^\n]*\bof=/dev/(?:block|mmcblk|sda|sdb|nvme)""",
            RegexOption.IGNORE_CASE,
        ) to "Raw block device write allowed nahi hai.",
    )

    private val SAFE_READ_ONLY_HEADS: Set<String> = setOf(
        "ls", "pwd", "whoami", "id", "uname", "date", "cal", "echo", "cat", "head", "tail",
        "wc", "grep", "egrep", "fgrep", "find", "which", "type", "df", "du", "free",
        "uptime", "ps", "termux-info", "stat", "file", "tree", "basename", "dirname",
        "sort", "uniq", "cut", "tr", "printf", "test", "printenv",
    )

    fun evaluate(
        command: String,
        workdir: String = "",
        timeoutSec: String = "",
        maxCommandLength: Int = TerminalPolicyDecision.MAX_COMMAND_LENGTH,
    ): TerminalPolicyDecision {
        val normalized = command.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) {
            return TerminalPolicyDecision(allowed = false, reason = "Terminal command khali hai.")
        }
        if (normalized.length > maxCommandLength) {
            return TerminalPolicyDecision(
                allowed = false,
                reason = "Command bahut lamba hai (max $maxCommandLength characters).",
            )
        }
        if (normalized.any { it.isISOControl() && it != '\n' && it != '\t' }) {
            return TerminalPolicyDecision(allowed = false, reason = "Command me unsupported control characters hain.")
        }
        for ((pattern, reason) in BLOCKED_RULES) {
            if (pattern.containsMatchIn(normalized)) {
                return TerminalPolicyDecision(allowed = false, reason = reason)
            }
        }
        val normalizedWorkdir = normalizeWorkdir(workdir)
            ?: return TerminalPolicyDecision(
                allowed = false,
                reason = "Workdir sirf Termux home (~) ya uske subfolder / shared storage ka ho sakta hai.",
            )
        val timeout = timeoutSec.trim().toIntOrNull()
            ?.coerceIn(TerminalPolicyDecision.MIN_TIMEOUT_SECONDS, TerminalPolicyDecision.MAX_TIMEOUT_SECONDS)
            ?: TerminalPolicyDecision.DEFAULT_TIMEOUT_SECONDS
        return TerminalPolicyDecision(
            allowed = true,
            normalizedCommand = normalized,
            workdirArg = normalizedWorkdir,
            timeoutSeconds = timeout,
        )
    }

    /** Returns a workdir value Termux accepts (`~/...` or an absolute allowed path), or null if invalid. */
    fun normalizeWorkdir(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "~" || trimmed == "~/") return TERMUX_HOME
        if (trimmed.contains('\u0000') || trimmed.any { it.isISOControl() }) return null
        val segments = trimmed.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == ".." || it == "." }) return null
        return when {
            trimmed.startsWith("~/") -> {
                val rel = trimmed.removePrefix("~/").trim('/')
                if (rel.isEmpty()) TERMUX_HOME else "$TERMUX_HOME/$rel"
            }
            trimmed.startsWith("/") -> {
                val normalized = "/" + segments.joinToString("/")
                val allowedRoots = listOf(
                    TERMUX_HOME,
                    TERMUX_HOME_ALIAS,
                    TERMUX_PREFIX + "/tmp",
                    "/sdcard",
                    "/storage/emulated/0",
                )
                if (allowedRoots.any { root -> normalized == root || normalized.startsWith("$root/") }) {
                    if (normalized.startsWith(TERMUX_HOME_ALIAS)) {
                        TERMUX_HOME + normalized.removePrefix(TERMUX_HOME_ALIAS)
                    } else {
                        normalized
                    }
                } else {
                    null
                }
            }
            else -> {
                val rel = trimmed.trim('/')
                if (rel.isEmpty()) TERMUX_HOME else "$TERMUX_HOME/$rel"
            }
        }
    }

    /** Rough UX hint only — actual safety is enforced per-command by [evaluate]. */
    fun isLikelyReadOnly(command: String): Boolean {
        val first = command.trim().lineSequence().firstOrNull()
            ?.trim()
            ?.split(Regex("""\s+"""))
            ?.firstOrNull()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        if (first.isEmpty()) return false
        if (Regex("""[;&|><`$()]""").containsMatchIn(command)) return false
        return first in SAFE_READ_ONLY_HEADS
    }
}

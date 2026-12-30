package com.reet.reetu2.terminal

/** Raw outcome of one sanctioned Termux `RUN_COMMAND` execution. */
data class TermuxExecutionResult(
    val ok: Boolean,
    val command: String = "",
    val workdir: String = TermuxCommandPolicy.TERMUX_HOME,
    val exitCode: Int? = null,
    val stdout: String = "",
    val stderr: String = "",
    val termuxError: String = "",
    val timedOut: Boolean = false,
    val truncated: Boolean = false,
    val durationMs: Long = 0L,
    val setupRequired: Boolean = false,
)

object TermuxResultFormatter {
    const val MAX_TOOL_OUTPUT_CHARS = 12_000
    private const val MAX_UI_OUTPUT_CHARS = 30_000

    /** Compact, honest textual result returned to the assistant tool loop / Gemini Live. */
    fun formatForTool(result: TermuxExecutionResult): String = buildString {
        if (result.timedOut) {
            appendLine("status: timed out")
            appendLine(
                "note: Command ran ${result.durationMs}ms in Termux and did not return a result within the timeout. " +
                    "It may still be running in Termux; Termux app must be version >= 0.109 for RUN_COMMAND results.",
            )
        } else if (result.termuxError.isNotBlank()) {
            appendLine("status: termux_error")
            appendLine("error: ${result.termuxError}")
        } else {
            appendLine("status: ${if (result.ok) "ok" else "failed"}")
            appendLine("exit_code: ${result.exitCode ?: "unknown"}")
        }
        val out = clip(result.stdout, MAX_TOOL_OUTPUT_CHARS)
        val err = clip(result.stderr, MAX_TOOL_OUTPUT_CHARS / 2)
        if (out.isNotEmpty()) {
            appendLine("stdout:")
            append(out.trimEnd())
            appendLine()
        }
        if (err.isNotEmpty()) {
            appendLine("stderr:")
            append(err.trimEnd())
            appendLine()
        }
        if (out.isEmpty() && err.isEmpty() && result.termuxError.isBlank() && !result.timedOut) {
            appendLine("(no output)")
        }
        if (result.truncated) {
            appendLine("(output was truncated by Termux or Reetu2.0 length limits)")
        }
        if (result.durationMs > 0L && !result.timedOut) {
            appendLine("duration_ms: ${result.durationMs}")
        }
    }.trimEnd()

    /** Multi-line transcript for the manual Terminal settings screen. */
    fun formatForDisplay(result: TermuxExecutionResult): String = buildString {
        if (result.command.isNotBlank()) {
            appendLine("$ ${result.command}")
        }
        if (result.timedOut) {
            appendLine("[timeout after ${result.durationMs}ms]")
        }
        val out = clip(result.stdout, MAX_UI_OUTPUT_CHARS)
        val err = clip(result.stderr, MAX_UI_OUTPUT_CHARS)
        if (out.isNotEmpty()) append(out.trimEnd())
        if (err.isNotEmpty()) {
            if (isNotEmpty() && !endsWith("\n")) appendLine()
            append("stderr:\n")
            append(err.trimEnd())
        }
        if (result.termuxError.isNotBlank()) {
            if (isNotEmpty() && !endsWith("\n")) appendLine()
            append("error: ${result.termuxError}")
        }
        if (result.exitCode != null) {
            if (isNotEmpty() && !endsWith("\n")) appendLine()
            append("[exit ${result.exitCode}]")
        }
        if (result.truncated) {
            if (isNotEmpty() && !endsWith("\n")) appendLine()
            append("[output truncated]")
        }
    }.trimEnd()

    private fun clip(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        return text.take(maxChars) + "\n…[truncated ${text.length - maxChars} chars]"
    }
}

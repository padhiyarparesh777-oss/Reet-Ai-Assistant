package com.reet.reetu2.monitor

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formats persisted guardian events and AI debugging notebook entries into readable
 * reports for clipboard copy, TXT export and JSON export.
 */
object GuardianReportFormatter {

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)
    private val isoFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun formatLineTime(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(timeFormatter)

    private fun clock(ms: Long): String = formatLineTime(ms)

    fun formatAllLogs(
        events: List<GuardianEvent>,
        bugs: List<GuardianBug>,
        appVersion: String,
        androidVersion: String,
        generatedAt: Long = System.currentTimeMillis(),
    ): String = buildEventReport(
        title = "REET AI SYSTEM DIAGNOSTIC REPORT",
        events = events,
        bugs = bugs,
        appVersion = appVersion,
        androidVersion = androidVersion,
        generatedAt = generatedAt,
    )

    fun formatErrorsOnly(
        events: List<GuardianEvent>,
        bugs: List<GuardianBug>,
        appVersion: String,
        androidVersion: String,
        generatedAt: Long = System.currentTimeMillis(),
    ): String = buildEventReport(
        title = "REET AI SYSTEM DIAGNOSTIC REPORT — ERRORS ONLY",
        events = events.filter { it.severity.isErrorOrCritical },
        bugs = bugs,
        appVersion = appVersion,
        androidVersion = androidVersion,
        generatedAt = generatedAt,
    )

    fun formatUnresolvedBugs(
        bugs: List<GuardianBug>,
        appVersion: String,
        androidVersion: String,
        generatedAt: Long = System.currentTimeMillis(),
    ): String {
        val unresolved = bugs.filter { it.status == GuardianBugStatus.UNRESOLVED }
        return buildEventReport(
            title = "REET AI SYSTEM DIAGNOSTIC REPORT — UNRESOLVED BUGS",
            events = emptyList(),
            bugs = unresolved,
            appVersion = appVersion,
            androidVersion = androidVersion,
            generatedAt = generatedAt,
            includeAllBugs = true,
        )
    }

    fun formatAiAnalysis(
        bugs: List<GuardianBug>,
        appVersion: String,
        androidVersion: String,
        generatedAt: Long = System.currentTimeMillis(),
    ): String = buildString {
        appendHeader(
            title = "REET AI SYSTEM DIAGNOSTIC REPORT — AI ANALYSIS",
            appVersion = appVersion,
            androidVersion = androidVersion,
            generatedAt = generatedAt,
            summary = "${bugs.size} AI-analyzed bug(s)",
        )
        if (bugs.isEmpty()) {
            appendLine("No AI-analyzed bugs yet. Errors are analyzed automatically in the background using the free monitoring model.")
            return@buildString
        }
        bugs.sortedBy { it.timestamp }.forEach { bug ->
            appendBugBlock(bug)
        }
    }

    private fun buildEventReport(
        title: String,
        events: List<GuardianEvent>,
        bugs: List<GuardianBug>,
        appVersion: String,
        androidVersion: String,
        generatedAt: Long,
        includeAllBugs: Boolean = false,
    ): String = buildString {
        val errors = events.count { it.severity.isErrorOrCritical }
        val critical = events.count { it.severity == GuardianSeverity.CRITICAL }
        val warnings = events.count { it.severity == GuardianSeverity.WARNING }
        val unresolved = bugs.count { it.status == GuardianBugStatus.UNRESOLVED }
        appendHeader(
            title = title,
            appVersion = appVersion,
            androidVersion = androidVersion,
            generatedAt = generatedAt,
            summary = "${events.size} event(s) · $errors error(s) · $critical critical · $warnings warning(s) · " +
                "${bugs.size} notebook bug(s) ($unresolved unresolved)",
        )
        val bugByErrorId = bugs.associateBy { it.errorId }
        val bugByFingerprint = bugs.filter { it.fingerprint.isNotBlank() }.associateBy { it.fingerprint }
        val usedBugIds = mutableSetOf<Long>()
        events.sortedBy { it.timestamp }.forEach { event ->
            val bug = bugByErrorId[event.errorId] ?: event.fingerprint.takeIf { it.isNotBlank() }?.let { bugByFingerprint[it] }
            if (bug != null) usedBugIds += bug.id
            appendLine("------------------------------------------------------------")
            appendLine("ERROR ID: ${event.errorId}")
            appendLine("Timestamp: ${GuardianAnalysisParser.formatTimestamp(event.timestamp)}")
            appendLine("Component: ${event.component.label}")
            appendLine("Severity: ${event.severity.label}")
            appendLine("Exception: ${event.exceptionType.ifBlank { "N/A" }}")
            appendLine("Error Message: ${event.message}")
            if (event.detail.isNotBlank()) {
                appendLine("Detail: ${event.detail}")
            }
            if (event.httpCode != null) {
                appendLine("HTTP Code: ${event.httpCode}")
            }
            if (event.agent.isNotBlank()) appendLine("Agent: ${event.agent}")
            if (event.provider.isNotBlank() || event.model.isNotBlank()) {
                appendLine("Provider / Model: ${listOf(event.provider, event.model).filter { it.isNotBlank() }.joinToString(" · ")}")
            }
            if (event.voiceEngine.isNotBlank()) appendLine("Voice Engine: ${event.voiceEngine}")
            appendLine("App Version: ${event.appVersion.ifBlank { appVersion }}")
            appendLine("Android Version: ${event.androidVersion.ifBlank { androidVersion }}")
            if (event.deviceModel.isNotBlank()) appendLine("Device: ${event.deviceModel}")
            if (event.stackTrace.isNotBlank()) {
                appendLine("Stack Trace:")
                appendLine(event.stackTrace)
            } else {
                appendLine("Stack Trace: N/A")
            }
            appendLine("Recent Events:")
            appendLine(event.recentEvents.ifBlank { "N/A" })
            if (bug != null) {
                appendLine("Root Cause Analysis: ${bug.probableRootCause}")
                appendLine("Technical Explanation: ${bug.technicalExplanation}")
                appendLine("Suggested Fix: ${bug.suggestedFix}")
                appendLine("Relevant File / Class: ${bug.fileOrClass.ifBlank { GuardianAnalysisParser.NOT_IDENTIFIABLE }}")
                appendLine("Confidence: ${GuardianPolicy.confidenceLabel(bug.confidence)} (${bug.confidence}%)")
                appendLine("Reproduction Steps:")
                appendLine(bug.reproductionSteps.ifBlank { "Not enough diagnostic detail to determine steps." })
                appendLine("AI Analysis Model: ${bug.modelLabel.ifBlank { "N/A" }}")
                appendLine("Fix Verification Status: ${bug.status.label}")
                appendLine("Status: ${bug.status.label}")
            } else {
                appendLine("Root Cause Analysis: ${if (event.severity.isErrorOrCritical) "Pending AI analysis" else "Not applicable"}")
                appendLine("Technical Explanation: N/A")
                appendLine("Suggested Fix: N/A")
                appendLine("Relevant File / Class: ${GuardianAnalysisParser.NOT_IDENTIFIABLE}")
                appendLine("Confidence: Unknown (0%)")
                appendLine("Reproduction Steps: N/A")
                appendLine("Fix Verification Status: UNRESOLVED")
                appendLine("Status: ${if (event.severity.isErrorOrCritical) "UNRESOLVED" else "LOGGED"}")
            }
            appendLine()
        }
        val extraBugs = if (includeAllBugs) {
            bugs
        } else {
            bugs.filter { it.id !in usedBugIds }
        }
        if (extraBugs.isNotEmpty()) {
            appendLine("============================================================")
            appendLine("NOTEBOOK ENTRIES (NO LINKED EVENT)")
            appendLine("============================================================")
            extraBugs.sortedBy { it.timestamp }.forEach { bug ->
                appendBugBlock(bug)
            }
        }
    }

    private fun StringBuilder.appendHeader(
        title: String,
        appVersion: String,
        androidVersion: String,
        generatedAt: Long,
        summary: String,
    ) {
        appendLine(title)
        appendLine()
        appendLine("Generated By: Reet System Guardian")
        appendLine("App Version: $appVersion")
        appendLine("Android Version: $androidVersion")
        appendLine("Report Generated: ${GuardianAnalysisParser.formatTimestamp(generatedAt)}")
        appendLine("Summary: $summary")
        appendLine()
    }

    private fun StringBuilder.appendBugBlock(bug: GuardianBug) {
        appendLine("------------------------------------------------------------")
        appendLine("ERROR ID: ${bug.errorId}")
        appendLine("Bug Title: ${bug.title}")
        appendLine("Timestamp: ${GuardianAnalysisParser.formatTimestamp(bug.timestamp)}")
        appendLine("Last Seen: ${GuardianAnalysisParser.formatTimestamp(bug.lastSeen)} · ${bug.occurrences} occurrence(s)")
        appendLine("Component: ${bug.component.label}")
        appendLine("Severity: ${bug.severity.label}")
        appendLine("Exception: ${bug.exceptionType.ifBlank { "N/A" }}")
        appendLine("Error Message: ${bug.description}")
        if (bug.httpCode != null) appendLine("HTTP Code: ${bug.httpCode}")
        if (bug.agent.isNotBlank()) appendLine("Agent: ${bug.agent}")
        if (bug.provider.isNotBlank()) appendLine("Provider: ${bug.provider}")
        if (bug.voiceEngine.isNotBlank()) appendLine("Voice Engine: ${bug.voiceEngine}")
        appendLine("Stack Trace:")
        appendLine(bug.stackTrace.ifBlank { "N/A" })
        appendLine("Recent Events:")
        appendLine(bug.recentEvents.ifBlank { "N/A" })
        appendLine("Root Cause Analysis: ${bug.probableRootCause}")
        appendLine("Technical Explanation: ${bug.technicalExplanation}")
        appendLine("Suggested Fix: ${bug.suggestedFix}")
        appendLine("Relevant File / Class: ${bug.fileOrClass.ifBlank { GuardianAnalysisParser.NOT_IDENTIFIABLE }}")
        appendLine("Confidence: ${GuardianPolicy.confidenceLabel(bug.confidence)} (${bug.confidence}%)")
        appendLine("Reproduction Steps:")
        appendLine(bug.reproductionSteps.ifBlank { "Not enough diagnostic detail to determine steps." })
        appendLine("AI Analysis Model: ${bug.modelLabel.ifBlank { "N/A" }}")
        appendLine("Fix Verification Status: ${bug.status.label}")
        appendLine("Status: ${bug.status.label}")
        appendLine()
    }

    fun formatNotebookLine(event: GuardianEvent): String = buildString {
        append("[${clock(event.timestamp)}] ${event.severity.label}\n")
        append("Component: ${event.component.label}\n")
        if (event.exceptionType.isNotBlank()) append("Exception: ${event.exceptionType}\n")
        append("Issue: ${event.message}\n")
        if (event.httpCode != null) append("HTTP: ${event.httpCode}\n")
    }.trimEnd()

    fun formatJson(
        events: List<GuardianEvent>,
        bugs: List<GuardianBug>,
        appVersion: String,
        androidVersion: String,
        generatedAt: Long = System.currentTimeMillis(),
    ): String {
        val root = JSONObject()
        root.put("app", "Reetu2.0")
        root.put("package", "com.reet.reetu2")
        root.put("app_version", appVersion)
        root.put("android_version", androidVersion)
        root.put("generated_at", Instant.ofEpochMilli(generatedAt).atZone(ZoneId.systemDefault()).format(isoFormatter))
        root.put("generated_at_ms", generatedAt)
        root.put("summary", JSONObject().apply {
            put("events", events.size)
            put("errors", events.count { it.severity.isErrorOrCritical })
            put("critical", events.count { it.severity == GuardianSeverity.CRITICAL })
            put("warnings", events.count { it.severity == GuardianSeverity.WARNING })
            put("bugs", bugs.size)
            put("unresolved_bugs", bugs.count { it.status == GuardianBugStatus.UNRESOLVED })
        })
        root.put("events", JSONArray().apply { events.forEach { put(eventJson(it)) } })
        root.put("bugs", JSONArray().apply { bugs.forEach { put(bugJson(it)) } })
        return root.toString(2)
    }

    private fun eventJson(e: GuardianEvent): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("error_id", e.errorId)
        put("timestamp", e.timestamp)
        put("timestamp_text", GuardianAnalysisParser.formatTimestamp(e.timestamp))
        put("severity", e.severity.label)
        put("component", e.component.label)
        put("message", e.message)
        put("detail", e.detail)
        put("exception_type", e.exceptionType)
        put("stack_trace", e.stackTrace)
        put("http_code", e.httpCode ?: JSONObject.NULL)
        put("agent", e.agent)
        put("provider", e.provider)
        put("model", e.model)
        put("voice_engine", e.voiceEngine)
        put("app_version", e.appVersion)
        put("android_version", e.androidVersion)
        put("device_model", e.deviceModel)
        put("fingerprint", e.fingerprint)
        put("recent_events", e.recentEvents)
        put("analysis_state", e.analysisState.name)
        put("analysis_attempts", e.analysisAttempts)
        put("occurrences", e.occurrences)
    }

    private fun bugJson(b: GuardianBug): JSONObject = JSONObject().apply {
        put("id", b.id)
        put("error_id", b.errorId)
        put("fingerprint", b.fingerprint)
        put("title", b.title)
        put("timestamp", b.timestamp)
        put("last_seen", b.lastSeen)
        put("occurrences", b.occurrences)
        put("severity", b.severity.label)
        put("component", b.component.label)
        put("description", b.description)
        put("probable_root_cause", b.probableRootCause)
        put("technical_explanation", b.technicalExplanation)
        put("suggested_fix", b.suggestedFix)
        put("file_or_class", b.fileOrClass)
        put("confidence", b.confidence)
        put("reproduction_steps", b.reproductionSteps)
        put("status", b.status.label)
        put("model_label", b.modelLabel)
        put("agent", b.agent)
        put("provider", b.provider)
        put("voice_engine", b.voiceEngine)
        put("http_code", b.httpCode ?: JSONObject.NULL)
        put("exception_type", b.exceptionType)
        put("stack_trace", b.stackTrace)
        put("recent_events", b.recentEvents)
        put("analyzed_at", b.analyzedAt)
        put("updated_at", b.updatedAt)
    }
}

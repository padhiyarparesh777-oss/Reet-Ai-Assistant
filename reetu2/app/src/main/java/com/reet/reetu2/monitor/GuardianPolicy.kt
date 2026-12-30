package com.reet.reetu2.monitor

import java.util.Locale

/**
 * Pure scheduling, dedupe, filtering and formatting policies for System Guardian.
 * Kept Android-free for JVM tests.
 */
object GuardianPolicy {

    const val DEFAULT_MONITOR_INTERVAL_MS = 15_000L
    const val MIN_MONITOR_INTERVAL_MS = 3_000L
    const val MAX_MONITOR_INTERVAL_MS = 120_000L

    const val DEFAULT_ANALYSIS_INTERVAL_MS = 60_000L
    const val MIN_ANALYSIS_INTERVAL_MS = 15_000L
    const val MAX_ANALYSIS_INTERVAL_MS = 600_000L

    const val DEFAULT_MAX_EVENTS = 1_500
    const val MAX_EVENTS_LIMIT = 5_000
    const val DEFAULT_RETENTION_DAYS = 7
    const val MAX_BUGS_STORED = 500

    const val DEDUPE_WINDOW_MS = 60_000L
    const val MAX_ANALYSIS_ATTEMPTS = 3
    const val ANALYSIS_BATCH_SIZE = 3
    const val ANALYSIS_RETRY_BASE_MS = 30_000L
    const val ANALYSIS_RETRY_MAX_MS = 600_000L
    const val RECENT_CONTEXT_EVENTS = 15
    const val MAIN_THREAD_FREEZE_THRESHOLD_MS = 3_500L
    const val WATCHDOG_INTERVAL_MS = 2_000L
    const val REFRESH_DEBOUNCE_MS = 120L

    /**
     * Only report a main-thread stall while the user can actually see the app.
     * Background/foreground-service processes can be frozen by OEM app standby or Doze;
     * those scheduling gaps are not UI freezes and must not be reported as ANR errors.
     */
    fun shouldReportMainThreadStall(
        activityForeground: Boolean,
        screenInteractive: Boolean,
        deviceIdle: Boolean,
        keyguardLocked: Boolean,
    ): Boolean = activityForeground && screenInteractive && !deviceIdle && !keyguardLocked

    fun mainThreadStallLagMs(nowUptimeMs: Long, probePostedAtUptimeMs: Long): Long =
        (nowUptimeMs - probePostedAtUptimeMs).coerceAtLeast(0L)

    fun isMainThreadStall(lagMs: Long): Boolean = lagMs >= MAIN_THREAD_FREEZE_THRESHOLD_MS

    /** True when the background watchdog thread itself was paused far past [WATCHDOG_INTERVAL_MS]. */
    fun isSchedulerSuspendedGap(tickDeltaMs: Long): Boolean =
        tickDeltaMs > WATCHDOG_INTERVAL_MS * 3L

    val MONITOR_INTERVAL_OPTIONS_MS = listOf(5_000L, 15_000L, 30_000L, 60_000L)
    val ANALYSIS_INTERVAL_OPTIONS_MS = listOf(30_000L, 60_000L, 120_000L, 300_000L)
    val RETENTION_OPTIONS_DAYS = listOf(3, 7, 14)

    fun clampConfig(config: GuardianConfig): GuardianConfig = config.copy(
        monitorIntervalMs = config.monitorIntervalMs.coerceIn(MIN_MONITOR_INTERVAL_MS, MAX_MONITOR_INTERVAL_MS),
        analysisIntervalMs = config.analysisIntervalMs.coerceIn(MIN_ANALYSIS_INTERVAL_MS, MAX_ANALYSIS_INTERVAL_MS),
        maxStoredEvents = config.maxStoredEvents.coerceIn(100, MAX_EVENTS_LIMIT),
        retentionDays = config.retentionDays.coerceIn(1, 30),
    )

    /**
     * Drops repeated identical failures inside [windowMs] so a tight error loop cannot
     * flood the log or send redundant AI analyses.
     */
    class DedupeTracker(
        private val windowMs: Long = DEDUPE_WINDOW_MS,
        private val maxKeys: Int = 256,
    ) {
        data class Decision(val emit: Boolean, val suppressedBefore: Int)

        private data class Entry(val firstAt: Long, var suppressed: Int)

        private val entries = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
                size > maxKeys
        }

        @Synchronized
        fun check(fingerprint: String, nowMs: Long): Decision {
            val existing = entries[fingerprint]
            if (existing != null && nowMs - existing.firstAt < windowMs) {
                existing.suppressed += 1
                return Decision(emit = false, suppressedBefore = existing.suppressed)
            }
            val suppressed = existing?.suppressed ?: 0
            entries[fingerprint] = Entry(firstAt = nowMs, suppressed = 0)
            return Decision(emit = true, suppressedBefore = suppressed)
        }

        @Synchronized
        fun clear() = entries.clear()
    }

    fun nextAnalysisAttemptAt(nowMs: Long, failuresSoFar: Int): Long? {
        if (failuresSoFar >= MAX_ANALYSIS_ATTEMPTS) return null
        val exp = (failuresSoFar - 1).coerceIn(0, 5)
        val delay = (ANALYSIS_RETRY_BASE_MS shl exp).coerceAtMost(ANALYSIS_RETRY_MAX_MS)
        return nowMs + delay
    }

    fun shouldAnalyze(severity: GuardianSeverity, explicitlyRequested: Boolean = false): Boolean =
        explicitlyRequested || severity.isErrorOrCritical

    fun filterEvents(events: List<GuardianEvent>, filter: GuardianFilter): List<GuardianEvent> {
        val query = filter.query.trim().lowercase(Locale.ROOT)
        return events.filter { event ->
            if (filter.severity != null && event.severity != filter.severity) return@filter false
            if (filter.component != null && event.component != filter.component) return@filter false
            if (filter.agent.isNotBlank() && !event.agent.contains(filter.agent, ignoreCase = true)) return@filter false
            if (filter.provider.isNotBlank()) {
                val haystack = "${event.provider} ${event.model}".lowercase(Locale.ROOT)
                if (!haystack.contains(filter.provider.lowercase(Locale.ROOT))) return@filter false
            }
            if (filter.fromMs != null && event.timestamp < filter.fromMs) return@filter false
            if (filter.toMs != null && event.timestamp > filter.toMs) return@filter false
            if (query.isNotEmpty()) {
                val haystack = listOf(
                    event.errorId, event.message, event.detail, event.exceptionType,
                    event.component.label, event.provider, event.model, event.agent,
                    event.voiceEngine, event.httpCode?.toString().orEmpty(),
                ).joinToString(" ").lowercase(Locale.ROOT)
                if (!haystack.contains(query)) return@filter false
            }
            true
        }
    }

    fun filterBugs(bugs: List<GuardianBug>, filter: GuardianFilter): List<GuardianBug> {
        val query = filter.query.trim().lowercase(Locale.ROOT)
        return bugs.filter { bug ->
            if (filter.severity != null && bug.severity != filter.severity) return@filter false
            if (filter.component != null && bug.component != filter.component) return@filter false
            if (filter.agent.isNotBlank() && !bug.agent.contains(filter.agent, ignoreCase = true)) return@filter false
            if (filter.provider.isNotBlank()) {
                val haystack = "${bug.provider} ${bug.voiceEngine} ${bug.modelLabel}".lowercase(Locale.ROOT)
                if (!haystack.contains(filter.provider.lowercase(Locale.ROOT))) return@filter false
            }
            if (filter.status != null && bug.status != filter.status) return@filter false
            if (filter.unresolvedOnly && bug.status != GuardianBugStatus.UNRESOLVED) return@filter false
            if (filter.fromMs != null && bug.timestamp < filter.fromMs) return@filter false
            if (filter.toMs != null && bug.timestamp > filter.toMs) return@filter false
            if (query.isNotEmpty()) {
                val haystack = listOf(
                    bug.errorId, bug.title, bug.description, bug.probableRootCause,
                    bug.technicalExplanation, bug.suggestedFix, bug.fileOrClass,
                    bug.component.label, bug.provider, bug.agent, bug.voiceEngine,
                    bug.modelLabel, bug.exceptionType, bug.httpCode?.toString().orEmpty(),
                    bug.status.label,
                ).joinToString(" ").lowercase(Locale.ROOT)
                if (!haystack.contains(query)) return@filter false
            }
            true
        }
    }

    fun formatDuration(totalMs: Long): String {
        val seconds = (totalMs.coerceAtLeast(0L) / 1000L)
        val hours = seconds / 3600L
        val minutes = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return when {
            hours > 0L -> "${hours}h ${minutes}m"
            minutes > 0L -> "${minutes}m ${secs}s"
            else -> "${secs}s"
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun confidenceLabel(confidence: Int): String = when {
        confidence >= 75 -> "High"
        confidence >= 45 -> "Medium"
        confidence > 0 -> "Low"
        else -> "Unknown"
    }
}

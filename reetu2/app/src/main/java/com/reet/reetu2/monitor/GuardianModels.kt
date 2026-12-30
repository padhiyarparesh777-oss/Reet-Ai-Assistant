package com.reet.reetu2.monitor

/**
 * Data model for Reet System Guardian: structured diagnostic events, AI-analyzed
 * debugging notebook entries, live runtime metrics, and filter/query criteria.
 *
 * Pure Kotlin (no Android imports) so JVM unit tests can exercise filtering,
 * formatting and analysis parsing without an emulator.
 */

enum class GuardianSeverity(val label: String, val priority: Int) {
    INFO("INFO", 0),
    WARNING("WARNING", 1),
    ERROR("ERROR", 2),
    CRITICAL("CRITICAL", 3),
    ;

    val isErrorOrCritical: Boolean get() = priority >= ERROR.priority

    companion object {
        fun fromStored(raw: String?): GuardianSeverity =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: INFO
    }
}

enum class GuardianComponent(val label: String) {
    APP("App Core"),
    CRASH("App Crash"),
    UI("UI Rendering"),
    NAVIGATION("Navigation"),
    ANR("ANR / Freeze"),
    MEMORY("Memory / CPU"),
    BATTERY("Battery / Performance"),
    NETWORK("Network"),
    PROVIDER("AI Provider"),
    AI_MODEL("AI Model Dispatcher"),
    REET_VOICE("Reet Voice Engine"),
    JARVIS_VOICE("Jarvis Voice Engine"),
    VOICE_ENGINE("Voice Engine"),
    STT("Speech-to-Text"),
    TTS("Text-to-Speech"),
    AUDIO("Audio I/O"),
    MIC("Microphone / Permission"),
    BACKGROUND("Background Service"),
    AUTOMATION("Automation / Actions"),
    DATABASE("Database / Storage"),
    NOTIFICATION("Notifications"),
    SETTINGS("Settings"),
    MONITOR("System Guardian"),
    ;

    companion object {
        fun fromStored(raw: String?): GuardianComponent {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty()) return APP
            return entries.firstOrNull {
                it.name.equals(clean, ignoreCase = true) || it.label.equals(clean, ignoreCase = true)
            } ?: APP
        }
    }
}

enum class GuardianAnalysisState {
    NONE,
    PENDING,
    DONE,
    FAILED,
    ;

    companion object {
        fun fromStored(raw: String?): GuardianAnalysisState =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NONE
    }
}

enum class GuardianBugStatus(val label: String) {
    UNRESOLVED("UNRESOLVED"),
    FIXED("FIXED"),
    VERIFIED("VERIFIED"),
    IGNORED("IGNORED"),
    ;

    companion object {
        fun fromStored(raw: String?): GuardianBugStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: UNRESOLVED
    }
}

/** One structured diagnostic event captured by [SystemGuardian]. */
data class GuardianEvent(
    val id: Long = 0L,
    val errorId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val severity: GuardianSeverity,
    val component: GuardianComponent,
    val message: String,
    val detail: String = "",
    val exceptionType: String = "",
    val stackTrace: String = "",
    val appVersion: String = "",
    val androidVersion: String = "",
    val deviceModel: String = "",
    val agent: String = "",
    val provider: String = "",
    val model: String = "",
    val voiceEngine: String = "",
    val httpCode: Int? = null,
    val threadName: String = "",
    val fingerprint: String = "",
    val recentEvents: String = "",
    val analysisState: GuardianAnalysisState = GuardianAnalysisState.NONE,
    val analysisAttempts: Int = 0,
    val analysisNextAttemptAt: Long = 0L,
    val occurrences: Int = 1,
    val lastSeen: Long = timestamp,
)

/** Persistent AI-analyzed notebook entry for an error (deduped by fingerprint). */
data class GuardianBug(
    val id: Long = 0L,
    val errorId: String,
    val eventId: Long = 0L,
    val fingerprint: String = "",
    val title: String,
    val timestamp: Long = System.currentTimeMillis(),
    val lastSeen: Long = timestamp,
    val occurrences: Int = 1,
    val severity: GuardianSeverity,
    val component: GuardianComponent,
    val description: String = "",
    val probableRootCause: String = "",
    val technicalExplanation: String = "",
    val suggestedFix: String = "",
    val fileOrClass: String = "",
    val confidence: Int = 0,
    val reproductionSteps: String = "",
    val status: GuardianBugStatus = GuardianBugStatus.UNRESOLVED,
    val modelLabel: String = "",
    val agent: String = "",
    val provider: String = "",
    val voiceEngine: String = "",
    val httpCode: Int? = null,
    val exceptionType: String = "",
    val stackTrace: String = "",
    val recentEvents: String = "",
    val analyzedAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Live runtime metrics sourced from real Android runtime APIs. */
data class GuardianMetrics(
    val timestamp: Long = 0L,
    val uptimeMs: Long = 0L,
    val appVersion: String = "Unknown",
    val androidVersion: String = "Unknown",
    val deviceModel: String = "",
    val deviceRamTotalBytes: Long = 0L,
    val deviceRamUsedBytes: Long = 0L,
    val appMemoryBytes: Long = 0L,
    val cpuPercent: Float? = null,
    val batteryPercent: Int? = null,
    val batteryCharging: Boolean? = null,
    val networkLabel: String = "Unknown",
    val activeAgent: String = "REET AI",
    val voiceEngine: String = "Gemini Live",
    val monitorModelLabel: String = "Not selected",
    val monitorStatus: String = "PAUSED",
    val lastProviderModel: String = "",
)

data class GuardianStats(
    val totalEvents: Int = 0,
    val totalErrors: Int = 0,
    val criticalErrors: Int = 0,
    val warnings: Int = 0,
    val infoEvents: Int = 0,
    val bugsTotal: Int = 0,
    val bugsFixed: Int = 0,
    val bugsUnresolved: Int = 0,
)

/** Runtime config persisted in GuardianSettingsStore (not in main AppSettings). */
data class GuardianConfig(
    val enabled: Boolean = true,
    val paused: Boolean = false,
    val aiAnalysisEnabled: Boolean = true,
    val monitorIntervalMs: Long = 15_000L,
    val analysisIntervalMs: Long = 60_000L,
    val maxStoredEvents: Int = 1_500,
    val retentionDays: Int = 7,
    val updatedAt: Long = 0L,
)

/** Filter/search criteria for the persistent log and notebook. */
data class GuardianFilter(
    val query: String = "",
    val severity: GuardianSeverity? = null,
    val component: GuardianComponent? = null,
    val provider: String = "",
    val agent: String = "",
    val status: GuardianBugStatus? = null,
    val unresolvedOnly: Boolean = false,
    val fromMs: Long? = null,
    val toMs: Long? = null,
)

/** Snapshot of what the assistant is currently doing, updated by app hooks. */
data class GuardianRuntimeState(
    val agent: String = "REET AI",
    val provider: String = "",
    val model: String = "",
    val voiceEngine: String = "",
    val voiceModel: String = "",
) {
    val providerModelLabel: String
        get() = listOf(provider, model).filter { it.isNotBlank() }.joinToString(" · ")
}

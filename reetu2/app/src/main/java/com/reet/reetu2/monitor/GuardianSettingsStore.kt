package com.reet.reetu2.monitor

import android.content.Context

/**
 * Small SharedPreferences store for Guardian's own config and last-used monitor
 * model label. Kept separate from the main [com.reet.reetu2.settings.SettingsRepository]
 * DataStore so high-frequency Guardian updates never race chat/settings edits.
 */
class GuardianSettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): GuardianConfig = GuardianPolicy.clampConfig(
        GuardianConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            paused = prefs.getBoolean(KEY_PAUSED, false),
            aiAnalysisEnabled = prefs.getBoolean(KEY_AI_ENABLED, true),
            monitorIntervalMs = prefs.getLong(KEY_MONITOR_INTERVAL, GuardianConfig().monitorIntervalMs),
            analysisIntervalMs = prefs.getLong(KEY_ANALYSIS_INTERVAL, GuardianConfig().analysisIntervalMs),
            maxStoredEvents = prefs.getInt(KEY_MAX_EVENTS, GuardianConfig().maxStoredEvents),
            retentionDays = prefs.getInt(KEY_RETENTION_DAYS, GuardianConfig().retentionDays),
            updatedAt = prefs.getLong(KEY_UPDATED_AT, 0L),
        ),
    )

    fun save(config: GuardianConfig) {
        val clean = GuardianPolicy.clampConfig(config)
        prefs.edit()
            .putBoolean(KEY_ENABLED, clean.enabled)
            .putBoolean(KEY_PAUSED, clean.paused)
            .putBoolean(KEY_AI_ENABLED, clean.aiAnalysisEnabled)
            .putLong(KEY_MONITOR_INTERVAL, clean.monitorIntervalMs)
            .putLong(KEY_ANALYSIS_INTERVAL, clean.analysisIntervalMs)
            .putInt(KEY_MAX_EVENTS, clean.maxStoredEvents)
            .putInt(KEY_RETENTION_DAYS, clean.retentionDays)
            .putLong(KEY_UPDATED_AT, clean.updatedAt)
            .apply()
    }

    fun lastMonitorModel(): String = prefs.getString(KEY_LAST_MODEL, "").orEmpty()

    fun setLastMonitorModel(label: String) {
        prefs.edit().putString(KEY_LAST_MODEL, label).apply()
    }

    private companion object {
        const val PREFS = "reet_guardian_prefs"
        const val KEY_ENABLED = "enabled"
        const val KEY_PAUSED = "paused"
        const val KEY_AI_ENABLED = "ai_analysis_enabled"
        const val KEY_MONITOR_INTERVAL = "monitor_interval_ms"
        const val KEY_ANALYSIS_INTERVAL = "analysis_interval_ms"
        const val KEY_MAX_EVENTS = "max_events"
        const val KEY_RETENTION_DAYS = "retention_days"
        const val KEY_UPDATED_AT = "updated_at"
        const val KEY_LAST_MODEL = "last_monitor_model"
    }
}

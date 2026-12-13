package com.reet.assistant.plugins

import android.content.Context
import com.reet.assistant.data.AppPreferences

object RoutinesPlugin {
    suspend fun runRoutine(
        context: Context,
        prefs: AppPreferences,
        routineName: String,
    ): String {
        val key = routineName.trim().lowercase()
        return when {
            key.contains("morn") || key.contains("subah") -> runMorningRoutine(context, prefs)
            key.contains("study") || key.contains("focus") || key.contains("padh") -> runStudyRoutine(context, prefs)
            key.contains("night") || key.contains("sleep") || key.contains("raat") -> runNightRoutine(context, prefs)
            key.contains("music") || key.contains("chill") -> runChillRoutine(context)
            else -> runMorningRoutine(context, prefs)
        }
    }

    private suspend fun runMorningRoutine(context: Context, prefs: AppPreferences): String {
        val weather = try {
            PublicKnowledgePlugin.getWeather(prefs.defaultCity)
        } catch (e: Exception) {
            "Weather (${prefs.defaultCity}): unavailable (${e.message ?: "offline"})"
        }
        val tasks = ProductivityPlugin.listTasks(context, includeCompleted = false)
        val habits = ProductivityPlugin.listHabits(context)
        val expenses = ProductivityPlugin.getExpenseSummary(context)
        val nick = prefs.companionNickname
        return """
            Good Morning $nick! Morning Routine Brief:

            [Weather]
            $weather

            [Pending Tasks]
            $tasks

            [Daily Habits]
            $habits

            [Expenses]
            $expenses
        """.trimIndent()
    }

    private fun runStudyRoutine(context: Context, prefs: AppPreferences): String {
        val studyPreset = AppPreferences.PERSONA_PRESETS.firstOrNull { it.id == "tutor" }
        if (studyPreset != null) {
            prefs.systemPrompt = studyPreset.prompt
        }
        val mediaMsg = runCatching { PhoneControlPlugin.controlMedia(context, "pause") }.getOrElse { "Media paused skipped" }
        val timerMsg = runCatching { PhoneControlPlugin.setTimer(context, 45 * 60, "Reet Study Focus") }.getOrElse { "Timer setup skipped" }
        return """
            Study / Focus Mode Activated!
            - AI Persona switched to Study Tutor
            - $mediaMsg
            - $timerMsg
        """.trimIndent()
    }

    private fun runNightRoutine(context: Context, prefs: AppPreferences): String {
        val torchMsg = runCatching { PhoneControlPlugin.toggleFlashlight(context, false) }.getOrElse { "Torch unchanged" }
        val volMsg = runCatching { PhoneControlPlugin.adjustVolume(context, "media", "percent", 20) }.getOrElse { "Volume unchanged" }
        val expenses = ProductivityPlugin.getExpenseSummary(context)
        return """
            Night / Sleep Mode Activated for ${prefs.companionNickname}!
            - $torchMsg
            - $volMsg
            - Today's Expense Recap:
            $expenses
        """.trimIndent()
    }

    private fun runChillRoutine(context: Context): String {
        val volMsg = runCatching { PhoneControlPlugin.adjustVolume(context, "media", "percent", 70) }.getOrElse { "Volume unchanged" }
        val appMsg = runCatching { PhoneControlPlugin.openApp(context, "spotify") }.getOrElse { "Spotify unavailable" }
        return "Chill Mode Ready!\n- $volMsg\n- $appMsg"
    }
}

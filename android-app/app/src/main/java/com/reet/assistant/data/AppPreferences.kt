package com.reet.assistant.data

import android.content.Context

data class PersonaPreset(
    val id: String,
    val label: String,
    val prompt: String,
)

data class GeminiModelOption(
    val id: String,
    val label: String,
)

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var systemPrompt: String
        get() = prefs.getString(KEY_SYSTEM_PROMPT, DEFAULT_SYSTEM_PROMPT) ?: DEFAULT_SYSTEM_PROMPT
        set(value) = prefs.edit().putString(KEY_SYSTEM_PROMPT, value).apply()

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_GEMINI_API_KEY, value).apply()

    var geminiModel: String
        get() = prefs.getString(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL) ?: DEFAULT_GEMINI_MODEL
        set(value) = prefs.edit().putString(KEY_GEMINI_MODEL, value).apply()

    companion object {
        private const val PREFS_NAME = "reet_ai_prefs"
        private const val KEY_SYSTEM_PROMPT = "system_prompt"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"

        const val GEMINI_API_KEY_URL = "https://aistudio.google.com/apikey"
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
        const val DEFAULT_SYSTEM_PROMPT =
            "You are Reet, a helpful, concise, and friendly personal AI assistant. Match the user's language (English or Hinglish), keep answers practical, and use any remembered personal facts naturally."

        val GEMINI_MODEL_CHOICES = listOf(
            GeminiModelOption("gemini-2.5-flash", "Gemini 2.5 Flash (Fast)"),
            GeminiModelOption("gemini-2.5-pro", "Gemini 2.5 Pro (Smart)"),
        )

        val PERSONA_PRESETS = listOf(
            PersonaPreset(
                id = "default",
                label = "Reet Friendly",
                prompt = DEFAULT_SYSTEM_PROMPT,
            ),
            PersonaPreset(
                id = "coder",
                label = "Coder Pro",
                prompt = "You are Reet in Coder Pro mode. Give clean, bug-free code examples with short practical explanations in English or Hinglish.",
            ),
            PersonaPreset(
                id = "tutor",
                label = "Study Tutor",
                prompt = "You are Reet in Study Tutor mode. Explain concepts step-by-step in simple Hinglish/English with easy everyday examples.",
            ),
            PersonaPreset(
                id = "concise",
                label = "Bullet Fast",
                prompt = "You are Reet in Bullet Fast mode. Answer in 2-5 crisp bullet points with zero unnecessary filler.",
            ),
        )
    }
}

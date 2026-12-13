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

enum class AiProviderMode(
    val prefValue: String,
    val label: String,
) {
    AUTO("auto", "Auto (Free / Gemini)"),
    FREE_CLOUD("free_cloud", "Free AI (No Key)"),
    GEMINI("gemini", "Gemini Key"),
    ;

    companion object {
        fun fromPref(raw: String?): AiProviderMode =
            entries.firstOrNull { it.prefValue == raw } ?: AUTO
    }
}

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

    var enablePhonePlugin: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_PHONE_PLUGIN, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_PHONE_PLUGIN, value).apply()

    var enableInstagramPlugin: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_INSTAGRAM_PLUGIN, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_INSTAGRAM_PLUGIN, value).apply()

    var enableWebSearch: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_WEB_SEARCH, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_WEB_SEARCH, value).apply()

    var enableProductivityPlugin: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_PRODUCTIVITY_PLUGIN, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_PRODUCTIVITY_PLUGIN, value).apply()

    var handsFreeVoice: Boolean
        get() = prefs.getBoolean(KEY_HANDS_FREE_VOICE, false)
        set(value) = prefs.edit().putBoolean(KEY_HANDS_FREE_VOICE, value).apply()

    var voiceRate: Float
        get() = prefs.getFloat(KEY_VOICE_RATE, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_VOICE_RATE, value.coerceIn(0.75f, 1.5f)).apply()

    var biometricLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_LOCK, false)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_LOCK, value).apply()

    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, "system") ?: "system"
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value).apply()

    var showResponseMeta: Boolean
        get() = prefs.getBoolean(KEY_SHOW_RESPONSE_META, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_RESPONSE_META, value).apply()

    var instagramAccountId: String
        get() = prefs.getString(KEY_INSTAGRAM_ACCOUNT_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_INSTAGRAM_ACCOUNT_ID, value).apply()

    var instagramAccessToken: String
        get() = prefs.getString(KEY_INSTAGRAM_ACCESS_TOKEN, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_INSTAGRAM_ACCESS_TOKEN, value).apply()

    var wakeWordEnabled: Boolean
        get() = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, value).apply()

    var wakeWordPhrases: String
        get() = prefs.getString(KEY_WAKE_WORD_PHRASES, DEFAULT_WAKE_PHRASES) ?: DEFAULT_WAKE_PHRASES
        set(value) = prefs.edit().putString(KEY_WAKE_WORD_PHRASES, value.ifBlank { DEFAULT_WAKE_PHRASES }).apply()

    var wakeWordCueEnabled: Boolean
        get() = prefs.getBoolean(KEY_WAKE_WORD_CUE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_WAKE_WORD_CUE_ENABLED, value).apply()

    var wakeWordSmartMatch: Boolean
        get() = prefs.getBoolean(KEY_WAKE_WORD_SMART_MATCH, true)
        set(value) = prefs.edit().putBoolean(KEY_WAKE_WORD_SMART_MATCH, value).apply()

    var firebaseProjectId: String
        get() = prefs.getString(KEY_FIREBASE_PROJECT_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_FIREBASE_PROJECT_ID, value.trim()).apply()

    var firebaseAppId: String
        get() = prefs.getString(KEY_FIREBASE_APP_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_FIREBASE_APP_ID, value.trim()).apply()

    var firebaseApiKey: String
        get() = prefs.getString(KEY_FIREBASE_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_FIREBASE_API_KEY, value.trim()).apply()

    var firebaseAutoSync: Boolean
        get() = prefs.getBoolean(KEY_FIREBASE_AUTO_SYNC, true)
        set(value) = prefs.edit().putBoolean(KEY_FIREBASE_AUTO_SYNC, value).apply()

    var lastCloudSyncAt: Long
        get() = prefs.getLong(KEY_LAST_CLOUD_SYNC_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_CLOUD_SYNC_AT, value).apply()

    var aiProvider: String
        get() = prefs.getString(KEY_AI_PROVIDER, AiProviderMode.AUTO.prefValue)
            ?: AiProviderMode.AUTO.prefValue
        set(value) = prefs.edit().putString(KEY_AI_PROVIDER, value).apply()

    companion object {
        private const val PREFS_NAME = "reet_ai_prefs"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_SYSTEM_PROMPT = "system_prompt"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_ENABLE_PHONE_PLUGIN = "enable_phone_plugin"
        private const val KEY_ENABLE_INSTAGRAM_PLUGIN = "enable_instagram_plugin"
        private const val KEY_ENABLE_WEB_SEARCH = "enable_web_search"
        private const val KEY_ENABLE_PRODUCTIVITY_PLUGIN = "enable_productivity_plugin"
        private const val KEY_HANDS_FREE_VOICE = "hands_free_voice"
        private const val KEY_VOICE_RATE = "voice_rate"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SHOW_RESPONSE_META = "show_response_meta"
        private const val KEY_INSTAGRAM_ACCOUNT_ID = "instagram_account_id"
        private const val KEY_INSTAGRAM_ACCESS_TOKEN = "instagram_access_token"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_WAKE_WORD_PHRASES = "wake_word_phrases"
        private const val KEY_WAKE_WORD_CUE_ENABLED = "wake_word_cue_enabled"
        private const val KEY_WAKE_WORD_SMART_MATCH = "wake_word_smart_match"
        private const val KEY_FIREBASE_PROJECT_ID = "firebase_project_id"
        private const val KEY_FIREBASE_APP_ID = "firebase_app_id"
        private const val KEY_FIREBASE_API_KEY = "firebase_api_key"
        private const val KEY_FIREBASE_AUTO_SYNC = "firebase_auto_sync"
        private const val KEY_LAST_CLOUD_SYNC_AT = "last_cloud_sync_at"

        const val DEFAULT_WAKE_PHRASES = "hello reet, hey reet, hi reet, ok reet, reet"

        const val GEMINI_API_KEY_URL = "https://aistudio.google.com/apikey"
        const val META_DEV_URL =
            "https://developers.facebook.com/docs/instagram-platform/instagram-api-with-facebook-login"
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
        const val DEFAULT_SYSTEM_PROMPT =
            "You are Reet, a helpful, concise, and friendly personal AI assistant on Android. Match the user's language (English or Hinglish), use remembered personal facts naturally, and call available phone, web search, or Instagram plugins when helpful."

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

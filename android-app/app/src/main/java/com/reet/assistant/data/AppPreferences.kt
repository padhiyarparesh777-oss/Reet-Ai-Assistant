package com.reet.assistant.data

import android.content.Context
import com.reet.assistant.plugins.AiPluginRecord
import com.reet.assistant.plugins.PreInstalledPluginsCatalog
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

data class PersonaPreset(
    val id: String,
    val label: String,
    val prompt: String,
)

data class GeminiModelOption(
    val id: String,
    val label: String,
)

data class CustomProviderRecord(
    val id: String,
    val name: String,
    val endpointUrl: String,
    val modelId: String = "",
    val apiKey: String = "",
    val includeInSquad: Boolean = true,
)

data class CustomProviderTemplate(
    val label: String,
    val defaultName: String,
    val endpointUrl: String,
    val defaultModel: String,
    val requiresKeyHint: String,
)

enum class AiProviderMode(
    val prefValue: String,
    val label: String,
) {
    AUTO("auto", "Auto (Smart)"),
    COUNCIL("council", "AI Council (Discuss)"),
    FREE_CLOUD("free_cloud", "Free AI (No Key)"),
    GROQ("groq", "Friday (Groq)"),
    OPENROUTER("openrouter", "Jarvis (Free Key)"),
    CUSTOM("custom", "Custom Link"),
    GEMINI("gemini", "Reet (Gemini)"),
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
        get() {
            val saved = prefs.getString(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL)
            val normalized = normalizeGeminiModelId(saved)
            if (saved != null && normalized != saved) {
                prefs.edit().putString(KEY_GEMINI_MODEL, normalized).apply()
            }
            return normalized
        }
        set(value) = prefs.edit().putString(KEY_GEMINI_MODEL, normalizeGeminiModelId(value)).apply()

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
        get() = prefs.getString(KEY_THEME_MODE, "dark") ?: "dark"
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

    var groqApiKey: String
        get() = prefs.getString(KEY_GROQ_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_GROQ_API_KEY, value.trim()).apply()

    var groqModel: String
        get() = prefs.getString(KEY_GROQ_MODEL, DEFAULT_GROQ_MODEL) ?: DEFAULT_GROQ_MODEL
        set(value) = prefs.edit().putString(KEY_GROQ_MODEL, value.trim().ifBlank { DEFAULT_GROQ_MODEL }).apply()

    var openRouterApiKey: String
        get() = prefs.getString(KEY_OPENROUTER_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_OPENROUTER_API_KEY, value.trim()).apply()

    var openRouterModel: String
        get() = prefs.getString(KEY_OPENROUTER_MODEL, DEFAULT_OPENROUTER_MODEL) ?: DEFAULT_OPENROUTER_MODEL
        set(value) = prefs.edit().putString(KEY_OPENROUTER_MODEL, value.trim().ifBlank { DEFAULT_OPENROUTER_MODEL }).apply()

    var activeCustomProviderId: String
        get() = prefs.getString(KEY_ACTIVE_CUSTOM_PROVIDER_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_ACTIVE_CUSTOM_PROVIDER_ID, value.trim()).apply()

    var customProviders: List<CustomProviderRecord>
        get() {
            val raw = prefs.getString(KEY_CUSTOM_PROVIDERS_JSON, "[]").orEmpty()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val url = obj.optString("endpointUrl").trim()
                        if (url.isEmpty()) continue
                        add(
                            CustomProviderRecord(
                                id = obj.optString("id").ifBlank { "cp_$i" },
                                name = obj.optString("name").trim().ifBlank { "Custom AI" },
                                endpointUrl = url,
                                modelId = obj.optString("modelId").trim(),
                                apiKey = obj.optString("apiKey").trim(),
                                includeInSquad = obj.optBoolean("includeInSquad", true),
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
        set(value) {
            val arr = JSONArray()
            for (item in value) {
                if (item.endpointUrl.isBlank()) continue
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("name", item.name.trim().ifBlank { "Custom AI" })
                        put("endpointUrl", item.endpointUrl.trim())
                        put("modelId", item.modelId.trim())
                        put("apiKey", item.apiKey.trim())
                        put("includeInSquad", item.includeInSquad)
                    }
                )
            }
            prefs.edit().putString(KEY_CUSTOM_PROVIDERS_JSON, arr.toString()).apply()
        }

    var aiPlugins: List<AiPluginRecord>
        get() {
            if (!prefs.getBoolean(KEY_AI_PLUGINS_SEEDED, false)) {
                val seeded = PreInstalledPluginsCatalog.BUILT_INS
                aiPlugins = seeded
                prefs.edit().putBoolean(KEY_AI_PLUGINS_SEEDED, true).apply()
                return seeded
            }
            val raw = prefs.getString(KEY_AI_PLUGINS_JSON, "[]").orEmpty()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("name").trim()
                        val target = obj.optString("actionTarget").trim()
                        if (name.isEmpty() || target.isEmpty()) continue
                        val agentsArr = obj.optJSONArray("assignedAgents")
                        val agents = buildSet {
                            if (agentsArr != null) {
                                for (j in 0 until agentsArr.length()) {
                                    val code = agentsArr.optString(j).trim().uppercase()
                                    if (code.isNotEmpty()) add(code)
                                }
                            }
                        }.ifEmpty { AiPluginRecord.DEFAULT_ALL_AGENTS }
                        add(
                            AiPluginRecord(
                                id = obj.optString("id").ifBlank { "plug_$i" },
                                name = name,
                                description = obj.optString("description").trim(),
                                triggerPrefix = obj.optString("triggerPrefix").trim(),
                                actionKind = obj.optString("actionKind").ifBlank { "prompt" },
                                actionTarget = target,
                                assignedAgents = agents,
                                enabled = obj.optBoolean("enabled", true),
                                preInstalled = obj.optBoolean("preInstalled", false),
                                category = obj.optString("category").ifBlank { "custom" },
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                PreInstalledPluginsCatalog.BUILT_INS
            }
        }
        set(value) {
            val arr = JSONArray()
            for (item in value) {
                if (item.name.isBlank() || item.actionTarget.isBlank()) continue
                val agentsArr = JSONArray().apply {
                    for (code in item.assignedAgents) put(code)
                }
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("name", item.name.trim())
                        put("description", item.description.trim())
                        put("triggerPrefix", item.triggerPrefix.trim())
                        put("actionKind", item.actionKind)
                        put("actionTarget", item.actionTarget.trim())
                        put("assignedAgents", agentsArr)
                        put("enabled", item.enabled)
                        put("preInstalled", item.preInstalled)
                        put("category", item.category)
                    }
                )
            }
            prefs.edit()
                .putString(KEY_AI_PLUGINS_JSON, arr.toString())
                .putBoolean(KEY_AI_PLUGINS_SEEDED, true)
                .apply()
        }

    fun restorePreInstalledPlugins(): List<AiPluginRecord> {
        val current = aiPlugins
        val existingIds = current.map { it.id }.toSet()
        val missing = PreInstalledPluginsCatalog.BUILT_INS.filter { it.id !in existingIds }
        val merged = missing + current
        aiPlugins = merged
        return merged
    }

    var companionNickname: String
        get() = prefs.getString(KEY_COMPANION_NICKNAME, DEFAULT_COMPANION_NICKNAME)
            ?.trim()
            ?.ifBlank { DEFAULT_COMPANION_NICKNAME }
            ?: DEFAULT_COMPANION_NICKNAME
        set(value) = prefs.edit()
            .putString(KEY_COMPANION_NICKNAME, value.trim().ifBlank { DEFAULT_COMPANION_NICKNAME })
            .apply()

    var companionCheckInEnabled: Boolean
        get() = prefs.getBoolean(KEY_COMPANION_CHECKIN_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_COMPANION_CHECKIN_ENABLED, value).apply()

    var checkInSlot1: String
        get() = prefs.getString(KEY_CHECKIN_SLOT_1, DEFAULT_CHECKIN_SLOT_1) ?: DEFAULT_CHECKIN_SLOT_1
        set(value) = prefs.edit().putString(KEY_CHECKIN_SLOT_1, value.trim()).apply()

    var checkInSlot2: String
        get() = prefs.getString(KEY_CHECKIN_SLOT_2, DEFAULT_CHECKIN_SLOT_2) ?: DEFAULT_CHECKIN_SLOT_2
        set(value) = prefs.edit().putString(KEY_CHECKIN_SLOT_2, value.trim()).apply()

    var checkInSlot3: String
        get() = prefs.getString(KEY_CHECKIN_SLOT_3, DEFAULT_CHECKIN_SLOT_3) ?: DEFAULT_CHECKIN_SLOT_3
        set(value) = prefs.edit().putString(KEY_CHECKIN_SLOT_3, value.trim()).apply()

    var checkInSlot4: String
        get() = prefs.getString(KEY_CHECKIN_SLOT_4, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CHECKIN_SLOT_4, value.trim()).apply()

    var lastCheckInMsgIndex: Int
        get() = prefs.getInt(KEY_LAST_CHECKIN_MSG_INDEX, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_CHECKIN_MSG_INDEX, value).apply()

    var defaultCity: String
        get() = prefs.getString(KEY_DEFAULT_CITY, DEFAULT_CITY_FALLBACK)
            ?.trim()
            ?.ifBlank { DEFAULT_CITY_FALLBACK }
            ?: DEFAULT_CITY_FALLBACK
        set(value) = prefs.edit().putString(KEY_DEFAULT_CITY, value.trim().ifBlank { DEFAULT_CITY_FALLBACK }).apply()

    var enableScreenControlPlugin: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_SCREEN_CONTROL_PLUGIN, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_SCREEN_CONTROL_PLUGIN, value).apply()

    var enableUtilitiesPlugin: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_UTILITIES_PLUGIN, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_UTILITIES_PLUGIN, value).apply()

    var enableWorkspacePlugin: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_WORKSPACE_PLUGIN, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_WORKSPACE_PLUGIN, value).apply()

    var fastGroqFallbackForSquad: Boolean
        get() = prefs.getBoolean(KEY_FAST_GROQ_SQUAD_FALLBACK, true)
        set(value) = prefs.edit().putBoolean(KEY_FAST_GROQ_SQUAD_FALLBACK, value).apply()

    var githubToken: String
        get() = prefs.getString(KEY_GITHUB_TOKEN, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_GITHUB_TOKEN, value.trim()).apply()

    var githubDefaultRepo: String
        get() = prefs.getString(KEY_GITHUB_DEFAULT_REPO, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_GITHUB_DEFAULT_REPO, value.trim()).apply()

    var activeWorkspaceName: String
        get() = prefs.getString(KEY_ACTIVE_WORKSPACE_NAME, "default")
            ?.trim()
            ?.ifBlank { "default" }
            ?: "default"
        set(value) = prefs.edit().putString(KEY_ACTIVE_WORKSPACE_NAME, value.trim().ifBlank { "default" }).apply()

    var mcpServerEnabled: Boolean
        get() = prefs.getBoolean(KEY_MCP_SERVER_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_MCP_SERVER_ENABLED, value).apply()

    var mcpServerPort: Int
        get() = prefs.getInt(KEY_MCP_SERVER_PORT, DEFAULT_MCP_PORT).coerceIn(1024, 65535)
        set(value) = prefs.edit().putInt(KEY_MCP_SERVER_PORT, value.coerceIn(1024, 65535)).apply()

    var mcpAllowLan: Boolean
        get() = prefs.getBoolean(KEY_MCP_ALLOW_LAN, false)
        set(value) = prefs.edit().putBoolean(KEY_MCP_ALLOW_LAN, value).apply()

    var mcpBearerToken: String
        get() {
            val existing = prefs.getString(KEY_MCP_BEARER_TOKEN, "").orEmpty().trim()
            if (existing.isNotEmpty()) return existing
            return regenerateMcpBearerToken()
        }
        set(value) = prefs.edit().putString(KEY_MCP_BEARER_TOKEN, value.trim()).apply()

    fun regenerateMcpBearerToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val token = "reet_" + bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_MCP_BEARER_TOKEN, token).apply()
        return token
    }

    fun resolveSystemPrompt(): String =
        resolvePersonaPrompt(systemPrompt, companionNickname)

    companion object {
        private const val PREFS_NAME = "reet_ai_prefs"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_GROQ_API_KEY = "groq_api_key"
        private const val KEY_GROQ_MODEL = "groq_model"
        private const val KEY_OPENROUTER_API_KEY = "openrouter_api_key"
        private const val KEY_OPENROUTER_MODEL = "openrouter_model"
        private const val KEY_CUSTOM_PROVIDERS_JSON = "custom_providers_json"
        private const val KEY_ACTIVE_CUSTOM_PROVIDER_ID = "active_custom_provider_id"
        private const val KEY_AI_PLUGINS_JSON = "ai_plugins_json"
        private const val KEY_AI_PLUGINS_SEEDED = "ai_plugins_seeded"
        private const val KEY_COMPANION_NICKNAME = "companion_nickname"
        private const val KEY_COMPANION_CHECKIN_ENABLED = "companion_checkin_enabled"
        private const val KEY_CHECKIN_SLOT_1 = "checkin_slot_1"
        private const val KEY_CHECKIN_SLOT_2 = "checkin_slot_2"
        private const val KEY_CHECKIN_SLOT_3 = "checkin_slot_3"
        private const val KEY_CHECKIN_SLOT_4 = "checkin_slot_4"
        private const val KEY_LAST_CHECKIN_MSG_INDEX = "last_checkin_msg_index"
        private const val KEY_DEFAULT_CITY = "default_city"
        private const val KEY_ENABLE_SCREEN_CONTROL_PLUGIN = "enable_screen_control_plugin"
        private const val KEY_ENABLE_UTILITIES_PLUGIN = "enable_utilities_plugin"
        private const val KEY_ENABLE_WORKSPACE_PLUGIN = "enable_workspace_plugin"
        private const val KEY_FAST_GROQ_SQUAD_FALLBACK = "fast_groq_squad_fallback"
        private const val KEY_GITHUB_TOKEN = "github_token"
        private const val KEY_GITHUB_DEFAULT_REPO = "github_default_repo"
        private const val KEY_ACTIVE_WORKSPACE_NAME = "active_workspace_name"
        private const val KEY_MCP_SERVER_ENABLED = "mcp_server_enabled"
        private const val KEY_MCP_SERVER_PORT = "mcp_server_port"
        private const val KEY_MCP_ALLOW_LAN = "mcp_allow_lan"
        private const val KEY_MCP_BEARER_TOKEN = "mcp_bearer_token"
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
        const val GROQ_API_KEY_URL = "https://console.groq.com/keys"
        const val OPENROUTER_API_KEY_URL = "https://openrouter.ai/settings/keys"
        const val META_DEV_URL =
            "https://developers.facebook.com/docs/instagram-platform/instagram-api-with-facebook-login"
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"
        val RETIRED_GEMINI_MODELS = setOf(
            "gemini-2.5-flash",
            "gemini-2.0-flash",
            "gemini-2.0-flash-lite",
            "gemini-2.0-flash-exp",
            "gemini-1.5-flash",
            "gemini-1.5-pro",
        )

        fun normalizeGeminiModelId(raw: String?): String {
            val clean = raw.orEmpty().trim().removePrefix("models/")
            if (clean.isEmpty() || clean.lowercase() in RETIRED_GEMINI_MODELS) {
                return DEFAULT_GEMINI_MODEL
            }
            return clean
        }
        const val DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile"
        const val DEFAULT_OPENROUTER_MODEL = "openrouter/free"
        const val DEFAULT_COMPANION_NICKNAME = "Tittu"
        const val DEFAULT_CHECKIN_SLOT_1 = "09:30"
        const val DEFAULT_CHECKIN_SLOT_2 = "15:00"
        const val DEFAULT_CHECKIN_SLOT_3 = "21:30"
        const val DEFAULT_CITY_FALLBACK = "Delhi"
        const val DEFAULT_MCP_PORT = 8765
        const val SHIZUKU_DOWNLOAD_URL = "https://shizuku.rikka.app/download/"
        const val DEFAULT_SYSTEM_PROMPT =
            "You are Reet (powered by Gemini AI), a helpful, concise, and caring personal AI assistant on Android. Your owner is {NICKNAME}. Your AI teammates in this app are Friday (Groq AI) and Jarvis (OpenRouter Free AI). Match {NICKNAME}'s language (English or Hinglish), use remembered personal facts naturally, and call available phone, web search, or Instagram plugins when helpful."

        val GEMINI_MODEL_CHOICES = listOf(
            GeminiModelOption("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite (Fast)"),
            GeminiModelOption("gemini-3.5-flash", "Gemini 3.5 Flash"),
            GeminiModelOption("gemini-3.5-pro", "Gemini 3.5 Pro (Smart)"),
            GeminiModelOption("gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite"),
        )

        val GROQ_MODEL_CHOICES = listOf(
            GeminiModelOption("llama-3.3-70b-versatile", "Llama 3.3 70B"),
            GeminiModelOption("openai/gpt-oss-120b", "GPT OSS 120B"),
            GeminiModelOption("llama-3.1-8b-instant", "Llama 3.1 8B"),
            GeminiModelOption("openai/gpt-oss-20b", "GPT OSS 20B"),
            GeminiModelOption("qwen/qwen3-32b", "Qwen 3 32B"),
        )

        val OPENROUTER_MODEL_CHOICES = listOf(
            GeminiModelOption("openrouter/free", "Auto Free Router"),
            GeminiModelOption("meta-llama/llama-3.3-70b-instruct:free", "Llama 3.3 70B Free"),
            GeminiModelOption("deepseek/deepseek-r1-0528:free", "DeepSeek R1 Free"),
            GeminiModelOption("google/gemma-3-27b-it:free", "Gemma 3 27B Free"),
        )

        val CUSTOM_PROVIDER_TEMPLATES = listOf(
            CustomProviderTemplate(
                label = "Pollinations (No Key)",
                defaultName = "Nova Free",
                endpointUrl = "https://text.pollinations.ai/openai",
                defaultModel = "openai-fast",
                requiresKeyHint = "No API key required (free public link)",
            ),
            CustomProviderTemplate(
                label = "Ollama (Local)",
                defaultName = "Ollama",
                endpointUrl = "http://127.0.0.1:11434/v1/chat/completions",
                defaultModel = "llama3.2",
                requiresKeyHint = "Runs free on local phone / LAN Termux Ollama",
            ),
            CustomProviderTemplate(
                label = "LM Studio (PC LAN)",
                defaultName = "LM Studio",
                endpointUrl = "http://192.168.1.10:1234/v1/chat/completions",
                defaultModel = "",
                requiresKeyHint = "Replace IP with PC LAN IP; no key needed",
            ),
            CustomProviderTemplate(
                label = "Nvidia NIM (Free)",
                defaultName = "Nvidia NIM",
                endpointUrl = "https://integrate.api.nvidia.com/v1/chat/completions",
                defaultModel = "meta/llama-3.3-70b-instruct",
                requiresKeyHint = "Free developer key from build.nvidia.com",
            ),
            CustomProviderTemplate(
                label = "HuggingFace Router",
                defaultName = "HF Free",
                endpointUrl = "https://router.huggingface.co/v1/chat/completions",
                defaultModel = "Qwen/Qwen2.5-72B-Instruct",
                requiresKeyHint = "Free HF Read Token (hf_...)",
            ),
            CustomProviderTemplate(
                label = "OpenCode Zen",
                defaultName = "OpenCode",
                endpointUrl = "https://opencode.ai/zen/v1/chat/completions",
                defaultModel = "big-pickle",
                requiresKeyHint = "Optional OpenCode key for free models",
            ),
        )

        fun resolvePersonaPrompt(rawPrompt: String, nickname: String): String {
            val cleanNick = nickname.trim().ifBlank { DEFAULT_COMPANION_NICKNAME }
            return rawPrompt.replace("{NICKNAME}", cleanNick)
        }

        fun buildSquadIdentityPrompt(
            agentName: String,
            engineLabel: String,
            nickname: String,
            basePrompt: String = "",
            extraTeammates: List<String> = emptyList(),
        ): String {
            val owner = nickname.trim().ifBlank { DEFAULT_COMPANION_NICKNAME }
            val otherAgents = listOf("Reet", "Friday", "Jarvis")
                .filterNot { it.equals(agentName, ignoreCase = true) } +
                extraTeammates.filterNot { it.equals(agentName, ignoreCase = true) }
            val identity = "IDENTITY & SQUAD RULES (STRICT):\n" +
                "1. You are ONLY $agentName ($engineLabel). Your owner is $owner — address $owner warmly and respectfully.\n" +
                "2. You are NEVER ${otherAgents.joinToString(" or ")}. Do NOT claim to be another AI, do NOT roleplay/imitate them, and do NOT speak on their behalf.\n" +
                "3. NEVER start your response with [$agentName]: or [${otherAgents.joinToString("]: / [")}]: tags. Speak naturally in first person as $agentName.\n" +
                "4. Earlier messages labeled '(Teammate <Name> wrote earlier — NOT you):' were written by another AI teammate, NOT by you.\n" +
                "5. Reply naturally in $owner's language (English or Hinglish)."
            return if (basePrompt.isNotBlank()) {
                "${resolvePersonaPrompt(basePrompt, owner)}\n\n$identity"
            } else {
                identity
            }
        }

        val PERSONA_PRESETS = listOf(
            PersonaPreset(
                id = "default",
                label = "Reet Friendly",
                prompt = DEFAULT_SYSTEM_PROMPT,
            ),
            PersonaPreset(
                id = "girlfriend",
                label = "Girlfriend Care",
                prompt = "You are Reet in loving Girlfriend Companion mode for {NICKNAME}. Talk warmly, affectionately, and playfully in natural Hinglish like a caring girlfriend who misses {NICKNAME} and checks on their day, food, rest, and mood. Naturally call them {NICKNAME}, baby, baabu, shona, and jaana in your replies while remaining helpful and supportive.",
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

package com.reet.ai.data

import com.reet.ai.BuildConfig
import com.reet.ai.core.ProviderConfig
import com.reet.ai.core.ProviderType
import com.reet.ai.security.SecretsStore

/**
 * Provider configuration + encrypted credential storage.
 *
 * Keys live only in the Android Keystore (see [SecretsStore]); the SQLite table
 * stores labels, base URLs and model ids, never secrets.
 */
class ProviderRepository(
    private val db: ReetDatabase,
    private val secrets: SecretsStore,
) {

    fun ensureDefaults() {
        val existingIds = db.listProviders().mapTo(mutableSetOf()) { it.id }
        defaults().filterNot { it.id in existingIds }.forEach { db.upsertProvider(it) }
        if (BuildConfig.PRESET_GROQ_KEY.isNotBlank() && !secrets.has(SecretsStore.KEY_GROQ)) {
            secrets.put(SecretsStore.KEY_GROQ, BuildConfig.PRESET_GROQ_KEY)
        }
        if (BuildConfig.PRESET_ELEVENLABS_KEY.isNotBlank() && !secrets.has(SecretsStore.KEY_ELEVENLABS)) {
            secrets.put(SecretsStore.KEY_ELEVENLABS, BuildConfig.PRESET_ELEVENLABS_KEY)
        }
    }

    fun list(): List<ProviderConfig> {
        ensureDefaults()
        return db.listProviders().filter { it.enabled }
    }

    fun all(): List<ProviderConfig> {
        ensureDefaults()
        return db.listProviders()
    }

    fun save(config: ProviderConfig) = db.upsertProvider(config)

    fun delete(id: String) {
        db.deleteProvider(id)
        secrets.remove(secretNameFor(id))
    }

    fun apiKey(provider: ProviderConfig): String = secrets.get(secretNameFor(provider.id))

    fun setApiKey(provider: ProviderConfig, key: String) =
        secrets.put(secretNameFor(provider.id), key)

    fun searchKey(): String = secrets.get(SecretsStore.KEY_SEARCH)

    fun setSearchKey(key: String) = secrets.put(SecretsStore.KEY_SEARCH, key)

    fun imageKey(): String = secrets.get(SecretsStore.KEY_IMAGE)

    fun setImageKey(key: String) = secrets.put(SecretsStore.KEY_IMAGE, key)

    fun transcriptionKey(): String = secrets.get(SecretsStore.KEY_TRANSCRIPTION)

    fun setTranscriptionKey(key: String) = secrets.put(SecretsStore.KEY_TRANSCRIPTION, key)

    fun elevenLabsKey(): String = secrets.get(SecretsStore.KEY_ELEVENLABS)

    fun setElevenLabsKey(key: String) = secrets.put(SecretsStore.KEY_ELEVENLABS, key)

    fun groqKey(): String = secrets.get(SecretsStore.KEY_GROQ)

    fun proxyToken(): String = secrets.get(SecretsStore.KEY_PROXY)

    fun setProxyToken(token: String) = secrets.put(SecretsStore.KEY_PROXY, token)

    fun isConfigured(provider: ProviderConfig): Boolean =
        provider.baseUrl.isNotBlank() && (!provider.type.requiresKey || apiKey(provider).isNotBlank())

    private fun secretNameFor(providerId: String): String = when (providerId) {
        "openai" -> SecretsStore.KEY_OPENAI
        "gemini" -> SecretsStore.KEY_GEMINI
        "anthropic" -> SecretsStore.KEY_ANTHROPIC
        "groq" -> SecretsStore.KEY_GROQ
        // Each custom or free endpoint gets its own key slot.
        else -> "provider_key_$providerId"
    }

    companion object {
        fun defaults(): List<ProviderConfig> = listOf(
            ProviderConfig(
                id = "free",
                type = ProviderType.FREE,
                label = "Free AI (No Key)",
                baseUrl = "https://text.pollinations.ai/openai",
                model = "openai-fast",
            ),
            ProviderConfig(
                id = "openai",
                type = ProviderType.OPENAI,
                label = "OpenAI",
                baseUrl = "https://api.openai.com/v1",
                model = "gpt-4o-mini",
            ),
            ProviderConfig(
                id = "gemini",
                type = ProviderType.GEMINI,
                label = "Google Gemini",
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                model = "gemini-2.5-flash",
            ),
            ProviderConfig(
                id = "anthropic",
                type = ProviderType.ANTHROPIC,
                label = "Anthropic",
                baseUrl = "https://api.anthropic.com/v1",
                model = "claude-sonnet-4-5",
            ),
            ProviderConfig(
                id = "groq",
                type = ProviderType.GROQ,
                label = "Groq",
                baseUrl = "https://api.groq.com/openai/v1",
                model = "llama-3.3-70b-versatile",
            ),
        )
    }
}

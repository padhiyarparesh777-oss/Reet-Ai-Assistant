package com.reet.reetu2.data

import com.reet.reetu2.BuildConfig
import com.reet.reetu2.ai.HostedFreeLlmApi
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.security.SecretsStore
import java.security.MessageDigest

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
        // Migrate any persisted SQLite Gemini row pointing at a retired 404 model (e.g. gemini-2.5-flash).
        db.listProviders().firstOrNull { it.type == ProviderType.GEMINI }?.let { gem ->
            if (gem.model in ModelCatalog.RETIRED_GEMINI_MODEL_IDS) {
                db.upsertProvider(gem.copy(model = ModelCatalog.DEFAULT_GEMINI_MODEL_ID))
            }
        }
        applyPresetSecret(
            secretName = SecretsStore.KEY_GROQ,
            hashName = SecretsStore.KEY_PRESET_GROQ_HASH,
            presetValue = BuildConfig.PRESET_GROQ_KEY,
        ) {
            val groq = db.listProviders().firstOrNull { it.id == ModelCatalog.DEFAULT_GROQ_PROVIDER_ID }
            if (groq != null && (!groq.enabled || groq.model.isBlank())) {
                db.upsertProvider(
                    groq.copy(
                        enabled = true,
                        model = groq.model.ifBlank { ModelCatalog.DEFAULT_GROQ_MODEL_ID },
                    ),
                )
            }
        }
        applyPresetSecret(
            secretName = SecretsStore.KEY_GEMINI,
            hashName = SecretsStore.KEY_PRESET_GEMINI_HASH,
            presetValue = BuildConfig.PRESET_GEMINI_KEY,
        ) {
            val gem = db.listProviders().firstOrNull { it.id == ModelCatalog.DEFAULT_GEMINI_PROVIDER_ID }
            if (gem != null && (!gem.enabled || gem.model.isBlank() || gem.model in ModelCatalog.RETIRED_GEMINI_MODEL_IDS)) {
                db.upsertProvider(
                    gem.copy(
                        enabled = true,
                        model = if (gem.model.isBlank() || gem.model in ModelCatalog.RETIRED_GEMINI_MODEL_IDS) {
                            ModelCatalog.DEFAULT_GEMINI_MODEL_ID
                        } else {
                            gem.model
                        },
                    ),
                )
            }
        }
        applyPresetSecret(
            secretName = SecretsStore.KEY_OPENROUTER,
            hashName = SecretsStore.KEY_PRESET_OPENROUTER_HASH,
            presetValue = BuildConfig.PRESET_OPENROUTER_KEY,
        ) {
            val openRouter = db.listProviders().firstOrNull { it.id == ModelCatalog.DEFAULT_OPENROUTER_PROVIDER_ID }
            if (openRouter != null && (!openRouter.enabled || openRouter.model.isBlank())) {
                db.upsertProvider(
                    openRouter.copy(
                        enabled = true,
                        model = openRouter.model.ifBlank { ModelCatalog.DEFAULT_OPENROUTER_MODEL_ID },
                    ),
                )
            }
        }
        applyHostedFreeLlmApi()
    }

    /**
     * In private hosted builds, transparently connects the FreeLLMAPI provider to the
     * deployed server and build-managed Unified API Key (zero manual setup). Hosted
     * key rotation updates only keys that came from a previous build; an explicitly
     * changed key on the same hosted URL is preserved.
     */
    private fun applyHostedFreeLlmApi() {
        val hosted = HostedFreeLlmApi.current() ?: return
        val providerId = ModelCatalog.DEFAULT_FREELLMAPI_PROVIDER_ID
        val existing = db.listProviders().firstOrNull { it.id == providerId }
        val alreadyHostedUrl = existing != null && HostedFreeLlmApi.isSameHostedUrl(existing.baseUrl, hosted)
        applyHostedSecretWithStore(
            getSecret = secrets::get,
            putSecret = secrets::put,
            secretName = secretNameFor(providerId),
            hashName = SecretsStore.KEY_PRESET_FREELLMAPI_HASH,
            hostedKey = hosted.apiKey,
            switchingToHosted = !alreadyHostedUrl,
        )
        val updated = HostedFreeLlmApi.applyToProvider(existing, hosted)
        if (updated != existing) db.upsertProvider(updated)
    }

    private fun applyPresetSecret(
        secretName: String,
        hashName: String,
        presetValue: String,
        onApplied: () -> Unit = {},
    ) {
        applyPresetSecretWithStore(
            getSecret = secrets::get,
            putSecret = secrets::put,
            secretName = secretName,
            hashName = hashName,
            presetValue = presetValue,
            onApplied = onApplied,
        )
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

    fun groqKey(): String = secrets.get(SecretsStore.KEY_GROQ)

    fun geminiKeysRaw(): String {
        ensureDefaults()
        return secrets.get(SecretsStore.KEY_GEMINI).ifBlank { BuildConfig.PRESET_GEMINI_KEY }
    }

    fun geminiKeys(): List<String> =
        com.reet.reetu2.ai.GeminiKeyPool.parseKeys(geminiKeysRaw())

    fun geminiKey(dailyBudgetPerKey: Long = com.reet.reetu2.ai.GeminiKeyPool.configuredBudgetPerKey): String {
        ensureDefaults()
        return com.reet.reetu2.ai.GeminiKeyPool.selectActiveKey(
            rawPool = secrets.get(SecretsStore.KEY_GEMINI),
            presetKey = BuildConfig.PRESET_GEMINI_KEY,
            dailyBudgetPerKey = dailyBudgetPerKey,
        )
    }

    fun proxyToken(): String = secrets.get(SecretsStore.KEY_PROXY)

    fun setProxyToken(token: String) = secrets.put(SecretsStore.KEY_PROXY, token)

    fun isConfigured(provider: ProviderConfig): Boolean =
        provider.baseUrl.isNotBlank() && (!provider.type.requiresKey || apiKey(provider).isNotBlank())

    private fun secretNameFor(providerId: String): String = when (providerId) {
        "openai" -> SecretsStore.KEY_OPENAI
        "gemini" -> SecretsStore.KEY_GEMINI
        "anthropic" -> SecretsStore.KEY_ANTHROPIC
        "groq" -> SecretsStore.KEY_GROQ
        "openrouter" -> SecretsStore.KEY_OPENROUTER
        "freellmapi" -> SecretsStore.KEY_FREELLMAPI
        // Each custom or free endpoint gets its own key slot.
        else -> "provider_key_$providerId"
    }

    companion object {
        internal fun applyPresetSecretWithStore(
            getSecret: (String) -> String,
            putSecret: (String, String) -> Unit,
            secretName: String,
            hashName: String,
            presetValue: String,
            onApplied: () -> Unit = {},
        ) {
            if (presetValue.isBlank()) return
            val newDigest = sha256(presetValue)
            val existingValue = getSecret(secretName)
            val prevHash = getSecret(hashName)
            if (existingValue.isBlank()) {
                putSecret(secretName, presetValue)
                putSecret(hashName, newDigest)
                onApplied()
                return
            }
            // Never overwrite a non-empty user-entered key; only rotate if stored value matches the prior preset hash.
            if (prevHash.isNotBlank() && sha256(existingValue) == prevHash && prevHash != newDigest) {
                putSecret(secretName, presetValue)
                putSecret(hashName, newDigest)
                onApplied()
            }
        }

        internal fun applyHostedSecretWithStore(
            getSecret: (String) -> String,
            putSecret: (String, String) -> Unit,
            secretName: String,
            hashName: String,
            hostedKey: String,
            switchingToHosted: Boolean,
        ) {
            if (hostedKey.isBlank()) return
            val newHash = sha256(hostedKey)
            val storedKey = getSecret(secretName)
            val prevHash = getSecret(hashName)
            val shouldWrite = when {
                storedKey.isBlank() -> true
                switchingToHosted -> true
                prevHash.isNotBlank() && sha256(storedKey) == prevHash && prevHash != newHash -> true
                else -> false
            }
            if (shouldWrite) {
                putSecret(secretName, hostedKey)
                putSecret(hashName, newHash)
            }
        }

        private fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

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
                id = ModelCatalog.DEFAULT_GEMINI_PROVIDER_ID,
                type = ProviderType.GEMINI,
                label = "Google Gemini",
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                model = ModelCatalog.DEFAULT_GEMINI_MODEL_ID,
            ),
            ProviderConfig(
                id = "anthropic",
                type = ProviderType.ANTHROPIC,
                label = "Anthropic",
                baseUrl = "https://api.anthropic.com/v1",
                model = "claude-sonnet-4-5",
            ),
            ProviderConfig(
                id = ModelCatalog.DEFAULT_GROQ_PROVIDER_ID,
                type = ProviderType.GROQ,
                label = "Groq",
                baseUrl = "https://api.groq.com/openai/v1",
                model = ModelCatalog.DEFAULT_GROQ_MODEL_ID,
            ),
            ProviderConfig(
                id = ModelCatalog.DEFAULT_OPENROUTER_PROVIDER_ID,
                type = ProviderType.OPENROUTER,
                label = "OpenRouter",
                baseUrl = ModelCatalog.OPENROUTER_BASE_URL,
                model = ModelCatalog.DEFAULT_OPENROUTER_MODEL_ID,
            ),
            ProviderConfig(
                id = ModelCatalog.DEFAULT_FREELLMAPI_PROVIDER_ID,
                type = ProviderType.FREELLMAPI,
                label = "FreeLLMAPI (Local)",
                baseUrl = ModelCatalog.FREELLMAPI_LOCAL_BASE_URL,
                model = ModelCatalog.DEFAULT_FREELLMAPI_MODEL_ID,
            ),
            ProviderConfig(
                id = "deepseek",
                type = ProviderType.OPENAI_COMPATIBLE,
                label = "DeepSeek",
                baseUrl = "https://api.deepseek.com/v1",
                model = "deepseek-chat",
            ),
            ProviderConfig(
                id = "kimi",
                type = ProviderType.OPENAI_COMPATIBLE,
                label = "Moonshot Kimi",
                baseUrl = "https://api.moonshot.ai/v1",
                model = "kimi-k2-0711-preview",
            ),
            ProviderConfig(
                id = "ollama",
                type = ProviderType.CUSTOM,
                label = "Ollama (Local)",
                baseUrl = "http://127.0.0.1:11434/v1",
                model = "llama3.2",
                enabled = false,
            ),
            ProviderConfig(
                id = "lmstudio",
                type = ProviderType.CUSTOM,
                label = "LM Studio (Local)",
                baseUrl = "http://127.0.0.1:1234/v1",
                model = "local-model",
                enabled = false,
            ),
        )
    }
}

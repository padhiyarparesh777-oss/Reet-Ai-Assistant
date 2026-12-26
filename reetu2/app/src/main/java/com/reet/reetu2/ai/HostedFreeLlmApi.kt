package com.reet.reetu2.ai

import com.reet.reetu2.BuildConfig
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional build-time hosted FreeLLMAPI configuration.
 *
 * Private CI builds can bake a hosted server URL + Unified API Key into
 * BuildConfig through repository secrets. Public/local builds leave both
 * fields blank, which keeps the original local-only FreeLLMAPI behavior.
 * Values are never logged or written to git.
 */
object HostedFreeLlmApi {

    const val HOSTED_PROVIDER_LABEL = "FreeLLMAPI (Hosted)"
    const val HOSTED_CONNECT_TIMEOUT_MS = 20_000
    const val HOSTED_READ_TIMEOUT_MS = 120_000
    const val HOSTED_COLD_START_RETRIES = 2

    data class Hosted(
        val baseUrl: String,
        val apiKey: String,
    )

    fun fromBuildConfig(
        rawBaseUrl: String = BuildConfig.FREELLMAPI_BASE_URL,
        rawApiKey: String = BuildConfig.FREELLMAPI_API_KEY,
    ): Hosted? {
        val baseUrl = normalizeBaseUrl(rawBaseUrl)
        val apiKey = rawApiKey.trim()
        if (baseUrl.isBlank() || apiKey.isBlank()) return null
        if (!baseUrl.startsWith("https://", ignoreCase = true)) return null
        return Hosted(baseUrl = baseUrl, apiKey = apiKey)
    }

    fun current(): Hosted? = fromBuildConfig()

    /** Accepts a host root or /v1 URL and normalizes it to a single /v1 base. */
    fun normalizeBaseUrl(raw: String): String {
        val clean = raw.trim().trimEnd('/')
        if (clean.isBlank()) return ""
        return when {
            clean.endsWith("/chat/completions", ignoreCase = true) -> clean
            clean.endsWith("/v1", ignoreCase = true) -> clean
            else -> "$clean/v1"
        }
    }

    /** Health endpoint used to wake a sleeping hosted instance before chatting. */
    fun livezUrl(baseUrl: String): String {
        var root = normalizeBaseUrl(baseUrl)
        if (root.isBlank()) return ""
        if (root.endsWith("/chat/completions", ignoreCase = true)) {
            root = root.dropLast("/chat/completions".length)
        }
        if (root.endsWith("/v1", ignoreCase = true)) {
            root = root.dropLast("/v1".length)
        }
        return "${root.trimEnd('/')}/livez"
    }

    fun isSameHostedUrl(baseUrl: String, hosted: Hosted?): Boolean {
        if (hosted == null) return false
        return normalizeBaseUrl(baseUrl).equals(hosted.baseUrl, ignoreCase = true)
    }

    fun isHostedConfig(config: ProviderConfig, hosted: Hosted? = current()): Boolean =
        config.type == ProviderType.FREELLMAPI && isSameHostedUrl(config.baseUrl, hosted)

    /**
     * Applies the build-managed hosted URL/key/name while preserving the user's
     * selected FreeLLMAPI model (defaults to "auto" when blank).
     */
    fun applyToProvider(existing: ProviderConfig?, hosted: Hosted): ProviderConfig {
        val model = existing?.model?.trim().orEmpty().ifBlank { ModelCatalog.DEFAULT_FREELLMAPI_MODEL_ID }
        return (existing ?: ProviderConfig(
            id = ModelCatalog.DEFAULT_FREELLMAPI_PROVIDER_ID,
            type = ProviderType.FREELLMAPI,
            label = HOSTED_PROVIDER_LABEL,
            baseUrl = hosted.baseUrl,
            model = model,
        )).copy(
            type = ProviderType.FREELLMAPI,
            label = HOSTED_PROVIDER_LABEL,
            baseUrl = hosted.baseUrl,
            model = model,
            enabled = true,
        )
    }

    /** Best-effort warm-up GET so opening the app wakes Render's free instance. */
    fun warmUp(hosted: Hosted): Boolean {
        val url = livezUrl(hosted.baseUrl)
        if (url.isBlank()) return false
        return runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = HOSTED_CONNECT_TIMEOUT_MS
                readTimeout = HOSTED_READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = connection.responseCode
                connection.inputStream?.use { it.read() }
                code in 200..299
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }
}

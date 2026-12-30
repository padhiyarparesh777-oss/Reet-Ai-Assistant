package com.reet.reetu2.ai

import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType

/** Optional server-side proxy so API keys can live on a backend instead of the phone. */
data class ProxyConfig(
    val enabled: Boolean = false,
    val url: String = "",
    val token: String = "",
)

/** Builds the right transport for a provider configuration. */
object ProviderFactory {

    fun create(config: ProviderConfig, apiKey: String, proxy: ProxyConfig): AiProvider? {
        if (proxy.enabled && proxy.url.isNotBlank()) {
            val headers = buildMap {
                put("X-Reet-Provider", config.type.name)
                put("X-Reet-Provider-Id", config.id)
                if (proxy.token.isNotBlank()) put("X-Reet-Client-Token", proxy.token)
            }
            return OpenAiCompatibleProvider(
                baseUrl = proxyBaseUrl(proxy.url),
                apiKey = proxy.token,
                extraHeaders = headers,
                label = "${config.label} (proxy)",
            )
        }

        return when (config.type) {
            ProviderType.OPENAI,
            ProviderType.GROQ,
            ProviderType.OPENAI_COMPATIBLE,
            ProviderType.FREELLMAPI,
            -> OpenAiCompatibleProvider(config.baseUrl, apiKey, label = config.label)

            ProviderType.OPENROUTER -> OpenAiCompatibleProvider(
                baseUrl = config.baseUrl,
                apiKey = apiKey,
                extraHeaders = mapOf(
                    "X-Title" to "Reetu2.0",
                    "HTTP-Referer" to "https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant",
                ),
                label = config.label,
                includeStreamUsage = true,
            )

            ProviderType.FREE -> FreeAiProvider(config.baseUrl, apiKey, label = config.label)

            ProviderType.CUSTOM ->
                if (config.baseUrl.isBlank()) null
                else OpenAiCompatibleProvider(config.baseUrl, apiKey, label = config.label)

            ProviderType.GEMINI -> GeminiProvider(config.baseUrl, apiKey, config.label)
            ProviderType.ANTHROPIC -> AnthropicProvider(config.baseUrl, apiKey, config.label)
        }
    }

    internal fun proxyBaseUrl(raw: String): String {
        val root = raw.trim().trimEnd('/').removeSuffix("/v1")
        return "$root/v1"
    }
}

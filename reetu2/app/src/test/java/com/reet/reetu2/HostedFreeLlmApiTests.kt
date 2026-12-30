package com.reet.reetu2

import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.HostedFreeLlmApi
import com.reet.reetu2.ai.AiProvider
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ProviderReply
import com.reet.reetu2.ai.ProviderChain.ExecutionResult
import com.reet.reetu2.ai.TokenUsage
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.settings.SettingsMigrationPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class HostedFreeLlmApiTests {

    private val hosted = HostedFreeLlmApi.Hosted(
        baseUrl = "https://reet-freellmapi.onrender.com/v1",
        apiKey = "freellmapi-hosted-key",
    )

    @Test
    fun fromBuildConfigRequiresHttpsUrlAndKey() {
        assertNull(HostedFreeLlmApi.fromBuildConfig("", ""))
        assertNull(HostedFreeLlmApi.fromBuildConfig("https://host.example.com", ""))
        assertNull(HostedFreeLlmApi.fromBuildConfig("http://host.example.com", "key"))
        assertNull(HostedFreeLlmApi.fromBuildConfig("http://127.0.0.1:3001/v1", "key"))
        val parsed = HostedFreeLlmApi.fromBuildConfig(" https://host.example.com/ ", " key ")
        assertNotNull(parsed)
        assertEquals("https://host.example.com/v1", parsed!!.baseUrl)
        assertEquals("key", parsed.apiKey)
    }

    @Test
    fun normalizeBaseUrlAndLivezAreIdempotent() {
        assertEquals("", HostedFreeLlmApi.normalizeBaseUrl("  "))
        assertEquals("https://x.example.com/v1", HostedFreeLlmApi.normalizeBaseUrl("https://x.example.com"))
        assertEquals("https://x.example.com/v1", HostedFreeLlmApi.normalizeBaseUrl("https://x.example.com/"))
        assertEquals("https://x.example.com/v1", HostedFreeLlmApi.normalizeBaseUrl("https://x.example.com/v1/"))
        assertEquals(
            "https://x.example.com/v1/chat/completions",
            HostedFreeLlmApi.normalizeBaseUrl("https://x.example.com/v1/chat/completions"),
        )
        assertEquals("https://x.example.com/livez", HostedFreeLlmApi.livezUrl("https://x.example.com"))
        assertEquals("https://x.example.com/livez", HostedFreeLlmApi.livezUrl("https://x.example.com/v1"))
        assertEquals("", HostedFreeLlmApi.livezUrl(""))
    }

    @Test
    fun applyToProviderSetsHostedUrlLabelAndModel() {
        val created = HostedFreeLlmApi.applyToProvider(null, hosted)
        assertEquals("freellmapi", created.id)
        assertEquals(ProviderType.FREELLMAPI, created.type)
        assertEquals(HostedFreeLlmApi.HOSTED_PROVIDER_LABEL, created.label)
        assertEquals(hosted.baseUrl, created.baseUrl)
        assertEquals(ModelCatalog.DEFAULT_FREELLMAPI_MODEL_ID, created.model)
        assertTrue(created.enabled)

        val local = ProviderConfig(
            id = "freellmapi",
            type = ProviderType.FREELLMAPI,
            label = "FreeLLMAPI (Local)",
            baseUrl = ModelCatalog.FREELLMAPI_LOCAL_BASE_URL,
            model = "auto:fast",
            enabled = false,
        )
        val migrated = HostedFreeLlmApi.applyToProvider(local, hosted)
        assertEquals("auto:fast", migrated.model)
        assertEquals(hosted.baseUrl, migrated.baseUrl)
        assertTrue(migrated.enabled)
        assertTrue(HostedFreeLlmApi.isHostedConfig(migrated, hosted))
        assertFalse(HostedFreeLlmApi.isHostedConfig(local, hosted))
    }

    @Test
    fun hostedKeySeedsRotatesAndPreservesCustomKeyOnHostedUrl() {
        val store = mutableMapOf<String, String>()
        fun apply(key: String, switching: Boolean) {
            ProviderRepository.applyHostedSecretWithStore(
                getSecret = { store[it].orEmpty() },
                putSecret = { k, v -> store[k] = v },
                secretName = "provider_key_freellmapi",
                hashName = "preset_freellmapi_key_hash",
                hostedKey = key,
                switchingToHosted = switching,
            )
        }

        apply("key-v1", switching = true)
        assertEquals("key-v1", store["provider_key_freellmapi"])

        // Build rotation on the same hosted URL replaces the old build-managed key.
        apply("key-v2", switching = false)
        assertEquals("key-v2", store["provider_key_freellmapi"])

        // A user-entered key on the hosted URL is never overwritten.
        store["provider_key_freellmapi"] = "user-own-key"
        apply("key-v3", switching = false)
        assertEquals("user-own-key", store["provider_key_freellmapi"])

        // Switching from local URL to hosted URL always applies the build-managed key.
        apply("key-v3", switching = true)
        assertEquals("key-v3", store["provider_key_freellmapi"])
        assertEquals(
            sha256("key-v3"),
            store["preset_freellmapi_key_hash"],
        )
    }

    @Test
    fun settingsMigrationChoosesHostedDefaultOnlyUntilUserPicks() {
        val legacy = setOf(ModelCatalog.DEFAULT_FREE_MODEL_KEY, ModelCatalog.DEFAULT_GROQ_MODEL_KEY)
        assertEquals(
            ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY,
            SettingsMigrationPolicy.activeModelKeyWithHostedDefault(
                stored = null,
                migrated = null,
                legacyDefaultKeys = legacy,
                hostedDefaultKey = ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY,
                keylessDefaultKey = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
            ),
        )
        assertEquals(
            ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY,
            SettingsMigrationPolicy.activeModelKeyWithHostedDefault(
                stored = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
                migrated = false,
                legacyDefaultKeys = legacy,
                hostedDefaultKey = ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY,
                keylessDefaultKey = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
            ),
        )
        // Explicit non-legacy selection survives migration.
        assertEquals(
            "gemini::gemini-3.5-flash-lite",
            SettingsMigrationPolicy.activeModelKeyWithHostedDefault(
                stored = "gemini::gemini-3.5-flash-lite",
                migrated = false,
                legacyDefaultKeys = legacy,
                hostedDefaultKey = ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY,
                keylessDefaultKey = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
            ),
        )
        // After migration, even the keyless free default is preserved if user picked it.
        assertEquals(
            ModelCatalog.DEFAULT_FREE_MODEL_KEY,
            SettingsMigrationPolicy.activeModelKeyWithHostedDefault(
                stored = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
                migrated = true,
                legacyDefaultKeys = legacy,
                hostedDefaultKey = ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY,
                keylessDefaultKey = ModelCatalog.DEFAULT_FREE_MODEL_KEY,
            ),
        )
    }

    @Test
    fun hostedColdStartFailureRetriesAfterWarmUpThenSucceeds() = runBlocking {
        val config = ProviderConfig(
            id = "freellmapi",
            type = ProviderType.FREELLMAPI,
            label = HostedFreeLlmApi.HOSTED_PROVIDER_LABEL,
            baseUrl = hosted.baseUrl,
            model = "auto",
        )
        val candidate = ProviderChain.Candidate(
            config = config,
            model = ModelCatalog.modelsFor(config).first(),
            apiKey = hosted.apiKey,
            label = "FreeLLMAPI Auto · FreeLLMAPI (Hosted)",
        )
        var calls = 0
        var warmUps = 0
        var emitted = ""
        val provider = object : AiProvider {
            override val label: String = config.label
            override suspend fun stream(request: ChatRequest, onDelta: suspend (String) -> Unit): ProviderReply {
                calls += 1
                if (calls == 1) return ProviderReply.Failure("Could not reach FreeLLMAPI (Hosted): connection refused")
                onDelta("Namaste")
                return ProviderReply.Success("Namaste", TokenUsage(1, 1))
            }
        }
        val result: ExecutionResult = ProviderChain.execute(
            candidates = listOf(candidate),
            requestFor = { ChatRequest("auto", "", listOf(ChatTurn("user", "hi"))) },
            providerFor = { provider },
            onDelta = { emitted += it },
            hostedFor = { hosted },
            warmUpHosted = { warmUps += 1 },
        )
        assertTrue(result.ok)
        assertEquals("Namaste", emitted)
        assertEquals(2, calls)
        assertEquals(1, warmUps)
    }

    @Test
    fun hostedAuthFailureDoesNotRetryColdStart() = runBlocking {
        val config = ProviderConfig(
            id = "freellmapi",
            type = ProviderType.FREELLMAPI,
            label = HostedFreeLlmApi.HOSTED_PROVIDER_LABEL,
            baseUrl = hosted.baseUrl,
            model = "auto",
        )
        val candidate = ProviderChain.Candidate(
            config = config,
            model = ModelCatalog.modelsFor(config).first(),
            apiKey = hosted.apiKey,
        )
        var calls = 0
        var warmUps = 0
        val provider = object : AiProvider {
            override val label: String = config.label
            override suspend fun stream(request: ChatRequest, onDelta: suspend (String) -> Unit): ProviderReply {
                calls += 1
                return ProviderReply.Failure("API key was rejected (401). Check the key in Settings → AI Providers.")
            }
        }
        val result = ProviderChain.execute(
            candidates = listOf(candidate),
            requestFor = { ChatRequest("auto", "", listOf(ChatTurn("user", "hi"))) },
            providerFor = { provider },
            onDelta = {},
            hostedFor = { hosted },
            warmUpHosted = { warmUps += 1 },
        )
        assertFalse(result.ok)
        assertEquals(1, calls)
        assertEquals(0, warmUps)
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

package com.reet.reetu2

import com.reet.reetu2.ai.AiProvider
import com.reet.reetu2.ai.AnthropicProvider
import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.GeminiProvider
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ProviderReply
import com.reet.reetu2.ai.ProxyConfig
import com.reet.reetu2.ai.TokenUsage
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.data.ProviderRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ProviderChainAndMemoryTests {

    private fun sampleConfigs(): List<ProviderConfig> = listOf(
        ProviderConfig("gemini", ProviderType.GEMINI, "Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash"),
        ProviderConfig("groq", ProviderType.GROQ, "Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-20b"),
        ProviderConfig("free", ProviderType.FREE, "Free AI (No Key)", "https://text.pollinations.ai/openai", "openai-fast"),
        ProviderConfig("openrouter", ProviderType.OPENAI_COMPATIBLE, "OpenRouter", "https://openrouter.ai/api/v1", "qwen/qwen3-32b"),
    )

    @Test
    fun candidateOrderPrioritizesActiveFreeModelAndProxyWithFallbacksInOrder() {
        // With proxy enabled and default activeModelKey ("free::openai-fast"),
        // proxy routes via activeModelKey's provider ("free") FIRST, then direct
        // free -> Groq -> Gemini -> OpenRouter -> free is already leading.
        val withProxy = ProviderChain.buildCandidates(
            configs = sampleConfigs(),
            settings = AppSettings(),
            proxy = ProxyConfig(enabled = true, url = "https://proxy.example.com", token = "tok"),
            apiKeyFor = { cfg -> if (cfg.id == "gemini" || cfg.id == "openrouter") "key_${cfg.id}" else "" },
            presetGroqKey = "gsk_preset_123",
        )

        assertEquals(
            listOf("free", "free", "groq", "gemini", "openrouter"),
            withProxy.map { it.config.id },
        )
        assertTrue(withProxy.first().useProxy)
        assertEquals("free", withProxy.first().config.id)
        assertEquals("openai-fast", withProxy.first().model.id)
        assertFalse(withProxy[1].useProxy)
        assertEquals("", withProxy[1].apiKey)
        assertEquals("gsk_preset_123", withProxy[2].apiKey)
        assertEquals("gemini", withProxy[3].config.id)
        assertEquals("openrouter", withProxy[4].config.id)

        // Without proxy, the default keyless free model leads and Groq stays next in failover order.
        val defaultDirect = ProviderChain.buildCandidates(
            configs = sampleConfigs(),
            settings = AppSettings(),
            proxy = ProxyConfig(enabled = false),
            apiKeyFor = { cfg -> if (cfg.id == "gemini" || cfg.id == "openrouter") "key_${cfg.id}" else "" },
            presetGroqKey = "gsk_preset_123",
        )
        assertEquals(
            listOf("free", "groq", "gemini", "openrouter"),
            defaultDirect.map { it.config.id },
        )
        assertEquals(ModelCatalog.DEFAULT_FREE_MODEL_KEY, defaultDirect.first().model.key)
        assertEquals("openai-fast", defaultDirect.first().model.id)

        // When user selects Gemini + OpenRouter fallback without proxy, selected precedes Groq and Free is last.
        val geminiFirst = ProviderChain.buildCandidates(
            configs = sampleConfigs(),
            settings = AppSettings(
                activeModelKey = "gemini::gemini-2.5-pro",
                fallbackModelKey = "openrouter::qwen/qwen3-32b",
            ),
            proxy = ProxyConfig(enabled = false),
            apiKeyFor = { cfg -> if (cfg.id == "gemini" || cfg.id == "openrouter") "key_${cfg.id}" else "" },
            presetGroqKey = "gsk_preset_123",
        )
        assertEquals(
            listOf("gemini", "openrouter", "groq", "free"),
            geminiFirst.map { it.config.id },
        )
        assertEquals("gemini-2.5-pro", geminiFirst.first().model.id)
        assertEquals("qwen/qwen3-32b", geminiFirst[1].model.id)
    }

    @Test
    fun candidateOrderRespectsCustomOrderAndSkipsUnconfigured() {
        val candidates = ProviderChain.buildCandidates(
            configs = sampleConfigs(),
            settings = AppSettings(providerOrder = listOf("openrouter", "free")),
            proxy = ProxyConfig(enabled = false),
            apiKeyFor = { cfg -> if (cfg.id == "openrouter") "or_key" else "" },
            presetGroqKey = "",
        )

        // Groq & Gemini have no keys, so only openrouter then free remain.
        assertEquals(listOf("openrouter", "free"), candidates.map { it.config.id })
    }

    @Test
    fun freeLlmApiProviderRequiresKeyAndFollowsSelectedModel() {
        val freeLlm = ProviderConfig(
            id = "freellmapi",
            type = ProviderType.FREELLMAPI,
            label = "FreeLLMAPI (Local)",
            baseUrl = "http://127.0.0.1:3001/v1",
            model = "auto",
        )
        val configs = listOf(
            ProviderConfig(
                "free",
                ProviderType.FREE,
                "Free AI (No Key)",
                "https://text.pollinations.ai/openai",
                "openai-fast",
            ),
            freeLlm,
        )

        // No unified key: FreeLLMAPI is skipped, so the default free model works alone.
        val withoutKey = ProviderChain.buildCandidates(
            configs = configs,
            settings = AppSettings(),
            proxy = ProxyConfig(),
            apiKeyFor = { "" },
        )
        assertEquals(listOf("free"), withoutKey.map { it.config.id })

        // With its unified key, default active Free AI still leads and FreeLLMAPI is an automatic fallback.
        val asFallback = ProviderChain.buildCandidates(
            configs = configs,
            settings = AppSettings(),
            proxy = ProxyConfig(),
            apiKeyFor = { cfg -> if (cfg.id == "freellmapi") "freellmapi-unified-key" else "" },
        )
        assertEquals(listOf("free", "freellmapi"), asFallback.map { it.config.id })
        assertEquals("auto", asFallback[1].model.id)
        assertEquals("freellmapi-unified-key", asFallback[1].apiKey)

        // Selecting a FreeLLMAPI model puts it first and preserves auto:<strategy> ids.
        val selected = ProviderChain.buildCandidates(
            configs = configs,
            settings = AppSettings(activeModelKey = "freellmapi::auto:fast"),
            proxy = ProxyConfig(),
            apiKeyFor = { cfg -> if (cfg.id == "freellmapi") "freellmapi-unified-key" else "" },
        )
        assertEquals(listOf("freellmapi", "free"), selected.map { it.config.id })
        assertEquals("auto:fast", selected.first().model.id)
        assertEquals("freellmapi::auto:fast", selected.first().model.key)
        assertEquals("FreeLLMAPI Fast · FreeLLMAPI (Local)", selected.first().label)
    }

    @Test
    fun failoverAdvancesOnlyAtZeroEmittedChars() = runBlocking {
        val configs = sampleConfigs()
        val candidates = ProviderChain.buildCandidates(
            configs = configs,
            settings = AppSettings(activeModelKey = ModelCatalog.DEFAULT_GROQ_MODEL_KEY),
            proxy = ProxyConfig(),
            apiKeyFor = { cfg -> if (cfg.id == "gemini") "gem_key" else "" },
            presetGroqKey = "groq_key",
        )
        val req = ChatRequest("m", "sys", listOf(ChatTurn("user", "hi")))

        val emittedChunks = mutableListOf<String>()
        val result = ProviderChain.execute(
            candidates = candidates,
            requestFor = { req },
            providerFor = { candidate ->
                object : AiProvider {
                    override val label = candidate.label
                    override suspend fun stream(request: ChatRequest, onDelta: suspend (String) -> Unit): ProviderReply =
                        when (candidate.config.id) {
                            "groq" -> ProviderReply.Failure("429 busy")
                            "gemini" -> {
                                onDelta("Gemini ")
                                onDelta("answered")
                                ProviderReply.Success("Gemini answered", TokenUsage(10, 5))
                            }
                            else -> error("Should not reach ${candidate.config.id}")
                        }
                }
            },
            onDelta = { emittedChunks.add(it) },
        )

        assertTrue(result.ok)
        assertTrue(result.switchedAfterZeroChars)
        assertEquals("Gemini answered", result.text)
        assertEquals("Gemini answered", emittedChunks.joinToString(""))
        assertEquals(2, result.attemptedLabels.size)
    }

    @Test
    fun failoverDoesNotSwitchMidStreamAfterPartialChars() = runBlocking {
        val candidates = ProviderChain.buildCandidates(
            configs = sampleConfigs(),
            settings = AppSettings(activeModelKey = ModelCatalog.DEFAULT_GROQ_MODEL_KEY),
            proxy = ProxyConfig(),
            apiKeyFor = { "" },
            presetGroqKey = "groq_key",
        )
        val req = ChatRequest("m", "sys", listOf(ChatTurn("user", "hi")))

        val result = ProviderChain.execute(
            candidates = candidates,
            requestFor = { req },
            providerFor = { candidate ->
                object : AiProvider {
                    override val label = candidate.label
                    override suspend fun stream(request: ChatRequest, onDelta: suspend (String) -> Unit): ProviderReply {
                        return if (candidate.config.id == "groq") {
                            onDelta("Partial ")
                            ProviderReply.Failure("stream dropped")
                        } else {
                            error("Must NOT switch to ${candidate.config.id} mid-stream!")
                        }
                    }
                }
            },
            onDelta = {},
        )

        assertFalse(result.ok)
        assertEquals(1, result.attemptedLabels.size)
        assertTrue(result.error.contains("stream dropped"))
    }

    @Test
    fun allProvidersFailReturnsClearHinglishError() = runBlocking {
        val candidates = ProviderChain.buildCandidates(
            configs = sampleConfigs(),
            settings = AppSettings(),
            proxy = ProxyConfig(),
            apiKeyFor = { "" },
            presetGroqKey = "",
        )
        val req = ChatRequest("m", "sys", listOf(ChatTurn("user", "hi")))
        val result = ProviderChain.execute(
            candidates = candidates,
            requestFor = { req },
            providerFor = { candidate ->
                object : AiProvider {
                    override val label = candidate.label
                    override suspend fun stream(request: ChatRequest, onDelta: suspend (String) -> Unit): ProviderReply =
                        ProviderReply.Failure("offline")
                }
            },
            onDelta = {},
        )

        assertFalse(result.ok)
        assertTrue(result.error.startsWith(ProviderChain.ALL_FAILED_HINGLISH_ERROR))
    }

    @Test
    fun freeProviderConcurrencyGuardSerializesConcurrentCalls() = runBlocking {
        val candidates = ProviderChain.buildCandidates(
            configs = listOf(sampleConfigs().first { it.id == "free" }),
            settings = AppSettings(),
            proxy = ProxyConfig(),
            apiKeyFor = { "" },
        )
        val req = ChatRequest("m", "sys", listOf(ChatTurn("user", "hi")))
        val activeCount = AtomicInteger(0)
        val maxObserved = AtomicInteger(0)

        val jobs = (1..3).map { idx ->
            async {
                ProviderChain.execute(
                    candidates = candidates,
                    requestFor = { req },
                    providerFor = {
                        object : AiProvider {
                            override val label = "Free"
                            override suspend fun stream(request: ChatRequest, onDelta: suspend (String) -> Unit): ProviderReply {
                                val cur = activeCount.incrementAndGet()
                                maxObserved.updateAndGet { prev -> maxOf(prev, cur) }
                                delay(40)
                                activeCount.decrementAndGet()
                                onDelta("ok $idx")
                                return ProviderReply.Success("ok $idx")
                            }
                        }
                    },
                    onDelta = {},
                )
            }
        }
        val results = jobs.awaitAll()
        assertTrue(results.all { it.ok })
        assertEquals("Free AI calls must be serialized (max concurrent = 1)", 1, maxObserved.get())
    }

    @Test
    fun applyPresetSecretPreservesUserKeyAndRotatesOldPreset() {
        val store = mutableMapOf("groq_api_key" to "gsk_user_custom_key")
        var appliedCount = 0

        ProviderRepository.applyPresetSecretWithStore(
            getSecret = { store[it].orEmpty() },
            putSecret = { k, v -> store[k] = v },
            secretName = "groq_api_key",
            hashName = "preset_groq_key_hash",
            presetValue = "gsk_preset_v1",
            onApplied = { appliedCount++ },
        )
        assertEquals("gsk_user_custom_key", store["groq_api_key"])
        assertEquals(0, appliedCount)

        // When empty, preset is seeded; when preset rotates from old hash, it updates.
        val freshStore = mutableMapOf<String, String>()
        ProviderRepository.applyPresetSecretWithStore(
            getSecret = { freshStore[it].orEmpty() },
            putSecret = { k, v -> freshStore[k] = v },
            secretName = "groq_api_key",
            hashName = "preset_groq_key_hash",
            presetValue = "gsk_preset_v1",
            onApplied = { appliedCount++ },
        )
        assertEquals("gsk_preset_v1", freshStore["groq_api_key"])
        assertEquals(1, appliedCount)

        ProviderRepository.applyPresetSecretWithStore(
            getSecret = { freshStore[it].orEmpty() },
            putSecret = { k, v -> freshStore[k] = v },
            secretName = "groq_api_key",
            hashName = "preset_groq_key_hash",
            presetValue = "gsk_preset_v2",
            onApplied = { appliedCount++ },
        )
        assertEquals("gsk_preset_v2", freshStore["groq_api_key"])
        assertEquals(2, appliedCount)
    }

    @Test
    fun memoryEnginePreservesDevanagariMatrasAndFiltersSecretsAndRomance() {
        val legacy = MemoryItem(
            id = 1L,
            docId = MemoryEngine.stableDocId("We have met 3 times in person so far."),
            fact = "We have met 3 times in person so far.",
            category = "relationship",
            source = "preset",
        )
        val importedRomance = MemoryItem(
            id = 2L,
            docId = "imp_1",
            fact = "Reet is the user's girlfriend",
            category = "reet",
            source = "import",
        )
        val validHindi = MemoryItem(
            id = 3L,
            docId = MemoryEngine.stableDocId("मेरा ऑफिस सुबह दस बजे शुरू होता है"),
            fact = "मेरा ऑफिस सुबह दस बजे शुरू होता है",
            category = "routine",
            keywords = MemoryEngine.extractKeywords("मेरा ऑफिस सुबह दस बजे शुरू होता है"),
            source = "tool",
        )

        assertTrue(MemoryEngine.isLegacyRomanceFact(legacy))
        assertTrue(MemoryEngine.isLegacyRomanceFact(importedRomance))
        assertFalse(MemoryEngine.isLegacyRomanceFact(validHindi))

        // Devanagari matras (\p{M}) must stay intact in extracted keywords!
        assertTrue(validHindi.keywords.contains("ऑफिस"))
        assertTrue(validHindi.keywords.contains("सुबह"))

        val retrieved = MemoryEngine.retrieveRelevant("ऑफिस", listOf(legacy, importedRomance, validHindi), limit = 24)
        assertEquals(listOf(validHindi), retrieved)

        // Secrets & API tokens rejected.
        assertTrue(MemoryEngine.extractMemories("yaad rakho mera roll number 21BCE1234 hai").isNotEmpty())
        assertTrue(MemoryEngine.extractMemories("remember that my office starts at 10").isNotEmpty())
        assertTrue(MemoryEngine.extractMemories("yaad rakho my OTP is 123456").isEmpty())
        assertTrue(MemoryEngine.isSensitiveSecret("my upi pin is 1234"))
        assertTrue(MemoryEngine.isSensitiveSecret("token sk-1234567890abcdef1234"))
        assertTrue(MemoryEngine.isSensitiveSecret("AIzaSyDummyKeyValue1234567890"))
    }

    @Test
    fun geminiUsesKeyHeaderAndAnthropicNormalizesTurns() {
        val url = GeminiProvider.buildRequestUrl("https://generativelanguage.googleapis.com/v1beta/", "gemini-2.5-flash")
        assertFalse("Gemini URL must not expose API key", url.contains("key="))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse",
            url,
        )
        assertEquals(mapOf("x-goog-api-key" to "gem_secret"), GeminiProvider.buildHeaders("gem_secret"))

        val normalized = AnthropicProvider.normalizeTurnsForAnthropic(
            listOf(
                ChatTurn("assistant", "Stale leading assistant turn"),
                ChatTurn("user", "First"),
                ChatTurn("user", "Second"),
                ChatTurn("assistant", "   "),
                ChatTurn("assistant", "Reply 1"),
                ChatTurn("assistant", "Reply 2"),
            ),
        )
        assertEquals(2, normalized.size)
        assertEquals("user", normalized[0].role)
        assertEquals(2, normalized[0].blocks.size)
        assertEquals("assistant", normalized[1].role)
        assertEquals(2, normalized[1].blocks.size)
    }
}

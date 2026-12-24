package com.reet.reetu2

import com.reet.reetu2.ai.AiProvider
import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ProviderReply
import com.reet.reetu2.ai.ProxyConfig
import com.reet.reetu2.ai.TokenUsage
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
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
    fun candidateOrderFollowsFreeThenGroqThenUserProvidersThenProxy() {
        val candidates = ProviderChain.buildCandidates(
            configs = sampleConfigs(),
            settings = AppSettings(),
            proxy = ProxyConfig(enabled = true, url = "https://proxy.example.com", token = "tok"),
            apiKeyFor = { cfg -> if (cfg.id == "gemini" || cfg.id == "openrouter") "key_${cfg.id}" else "" },
            presetGroqKey = "gsk_preset_123",
        )

        assertEquals(
            listOf("free", "groq", "gemini", "openrouter", "free"),
            candidates.map { it.config.id },
        )
        assertFalse(candidates.first().useProxy)
        assertTrue(candidates.last().useProxy)
        assertEquals("gsk_preset_123", candidates[1].apiKey)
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
    fun failoverAdvancesOnlyAtZeroEmittedChars() = runBlocking {
        val configs = sampleConfigs()
        val candidates = ProviderChain.buildCandidates(
            configs = configs,
            settings = AppSettings(),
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
                            "free" -> ProviderReply.Failure("429 busy")
                            "groq" -> {
                                onDelta("Groq ")
                                onDelta("answered")
                                ProviderReply.Success("Groq answered", TokenUsage(10, 5))
                            }
                            else -> error("Should not reach ${candidate.config.id}")
                        }
                }
            },
            onDelta = { emittedChunks.add(it) },
        )

        assertTrue(result.ok)
        assertTrue(result.switchedAfterZeroChars)
        assertEquals("Groq answered", result.text)
        assertEquals("Groq answered", emittedChunks.joinToString(""))
        assertEquals(2, result.attemptedLabels.size)
    }

    @Test
    fun failoverDoesNotSwitchMidStreamAfterPartialChars() = runBlocking {
        val candidates = ProviderChain.buildCandidates(
            configs = sampleConfigs(),
            settings = AppSettings(),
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
                        return if (candidate.config.id == "free") {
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
    fun memoryEngineFiltersLegacyRomanceAndSupportsUsefulMemories() {
        val legacy = MemoryItem(
            id = 1L,
            docId = MemoryEngine.stableDocId("We have met 3 times in person so far."),
            fact = "We have met 3 times in person so far.",
            category = "relationship",
            source = "preset",
        )
        val valid = MemoryItem(
            id = 2L,
            docId = MemoryEngine.stableDocId("Mera roll number 21BCE1234 hai"),
            fact = "Mera roll number 21BCE1234 hai",
            category = "about",
            keywords = "roll number 21bce1234",
            source = "tool",
        )

        assertTrue(MemoryEngine.isLegacyRomanceFact(legacy))
        assertFalse(MemoryEngine.isLegacyRomanceFact(valid))

        val retrieved = MemoryEngine.retrieveRelevant("roll number", listOf(legacy, valid), limit = 24)
        assertEquals(listOf(valid), retrieved)

        // Explicit remember works in Hindi/Hinglish/English; secrets rejected.
        assertTrue(MemoryEngine.extractMemories("yaad rakho mera roll number 21BCE1234 hai").isNotEmpty())
        assertTrue(MemoryEngine.extractMemories("remember that my office starts at 10").isNotEmpty())
        assertTrue(MemoryEngine.extractMemories("yaad rakho my OTP is 123456").isEmpty())
    }
}

package com.reet.reetu2

import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.OpenAiCompatibleProvider
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ProviderFactory
import com.reet.reetu2.ai.ProxyConfig
import com.reet.reetu2.ai.RiskTier
import com.reet.reetu2.ai.TokenUsage
import com.reet.reetu2.ai.ToolSpec
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.vm.ProviderUiState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterTests {

    @Test
    fun defaultProviderCatalogAndTransportAreConfigured() {
        val config = ProviderRepository.defaults()
            .firstOrNull { it.id == ModelCatalog.DEFAULT_OPENROUTER_PROVIDER_ID }
        assertNotNull(config)
        config!!
        assertEquals(ProviderType.OPENROUTER, config.type)
        assertEquals("OpenRouter", config.label)
        assertEquals("https://openrouter.ai/api/v1", config.baseUrl)
        assertEquals("google/gemma-4-31b-it:free", config.model)
        assertTrue(config.enabled)
        assertTrue(ProviderType.OPENROUTER.requiresKey)
        assertEquals("openrouter::google/gemma-4-31b-it:free", ModelCatalog.DEFAULT_OPENROUTER_MODEL_KEY)
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            OpenAiCompatibleProvider.completionsUrl(config.baseUrl),
        )

        val models = ModelCatalog.modelsFor(config)
        val gemma = models.first { it.id == "google/gemma-4-31b-it:free" }
        assertTrue(gemma.supportsImages)
        assertTrue(gemma.supportsToolCalling)
        assertTrue(gemma.supportsStreaming)
        assertTrue(gemma.supportsThinking)
        assertFalse(gemma.supportsAudioInput)
        assertTrue(models.any { it.id == "google/gemma-4-26b-a4b-it:free" })
        assertTrue(models.any { it.id == "openrouter/free" })
        assertTrue(models.size >= 15)
        assertTrue(models.all { it.id.endsWith(":free") || it.id == "openrouter/free" })
        val audioModel = models.first { it.id == "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free" }
        assertTrue(audioModel.supportsAudioInput)
        assertTrue(audioModel.supportsImages)
        assertTrue(audioModel.supportsToolCalling)
        val toolOnly = models.first { it.id == "scaledown/toolcall:free" }
        assertTrue(toolOnly.supportsToolCalling)
        assertFalse(toolOnly.supportsThinking)
        assertEquals(
            "openrouter::google/gemma-4-26b-a4b-it:free",
            ModelCatalog.modelsFor(config)
                .first { it.id == "google/gemma-4-26b-a4b-it:free" }
                .key,
        )

        val transport = ProviderFactory.create(config, "sk-or-test", ProxyConfig())
        assertTrue(transport is OpenAiCompatibleProvider)
        assertEquals("OpenRouter", transport?.label)
        assertTrue((transport as OpenAiCompatibleProvider).includeStreamUsage)

        // Generic OpenAI-compatible providers must not receive OpenRouter-only stream_options.
        val generic = ProviderConfig(
            id = "custom",
            type = ProviderType.OPENAI_COMPATIBLE,
            label = "Generic",
            baseUrl = "https://example.com/v1",
            model = "some-model",
        )
        val genericTransport = ProviderFactory.create(generic, "key", ProxyConfig())
        assertTrue(genericTransport is OpenAiCompatibleProvider)
        assertFalse((genericTransport as OpenAiCompatibleProvider).includeStreamUsage)
    }

    @Test
    fun openRouterRequestStreamsAndRequestsUsageIncludingTools() {
        val request = ChatRequest(
            model = ModelCatalog.DEFAULT_OPENROUTER_MODEL_ID,
            systemPrompt = "You are Reetu.",
            turns = listOf(ChatTurn("user", "How many r's are in strawberry?")),
            temperature = 0.6,
            maxTokens = 512,
            tools = listOf(
                ToolSpec(
                    name = "get_battery",
                    title = "Battery",
                    description = "Read battery level",
                    argsSchema = "{}",
                    argKeys = emptyList(),
                    riskTier = RiskTier.T0_AUTO,
                ),
            ),
        )
        val body = OpenAiCompatibleProvider.buildRequestBody(
            request = request,
            includeTools = true,
            includeTemperature = true,
            includeReasoningEffort = true,
            useMaxCompletionTokens = false,
            includeStreamUsage = true,
        )
        assertEquals("google/gemma-4-31b-it:free", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        assertTrue(body.getJSONObject("stream_options").getBoolean("include_usage"))
        assertEquals(512, body.getInt("max_tokens"))
        assertEquals(0.6, body.getDouble("temperature"), 0.0001)
        assertEquals("auto", body.getString("tool_choice"))
        assertEquals(1, body.getJSONArray("tools").length())
        assertEquals("get_battery", body.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name"))
        assertFalse(body.has("reasoning_effort"))
        assertEquals("system", body.getJSONArray("messages").getJSONObject(0).getString("role"))

        val withReasoning = OpenAiCompatibleProvider.buildRequestBody(
            request = request.copy(reasoningEffort = "high"),
            includeTools = true,
            includeTemperature = true,
            includeReasoningEffort = true,
            useMaxCompletionTokens = false,
            includeStreamUsage = true,
        )
        assertEquals("high", withReasoning.getString("reasoning_effort"))

        val invalidReasoning = OpenAiCompatibleProvider.buildRequestBody(
            request = request.copy(reasoningEffort = "extreme"),
            includeTools = false,
            includeTemperature = true,
            includeReasoningEffort = true,
            useMaxCompletionTokens = false,
            includeStreamUsage = false,
        )
        assertFalse(invalidReasoning.has("reasoning_effort"))
        assertEquals("user", body.getJSONArray("messages").getJSONObject(1).getString("role"))

        val withoutUsage = OpenAiCompatibleProvider.buildRequestBody(
            request = request,
            includeTools = false,
            includeTemperature = false,
            includeReasoningEffort = false,
            useMaxCompletionTokens = true,
            includeStreamUsage = false,
        )
        assertFalse(withoutUsage.has("stream_options"))
        assertFalse(withoutUsage.has("tools"))
        assertTrue(withoutUsage.has("max_completion_tokens"))
        assertEquals(512, withoutUsage.getInt("max_completion_tokens"))
    }

    @Test
    fun streamUsageParsesReasoningTokensFromOpenRouterFinalChunk() {
        val usage = OpenAiCompatibleProvider.parseStreamUsage(
            JSONObject(
                """
                {
                  "id": "chatcmpl-1",
                  "choices": [],
                  "usage": {
                    "prompt_tokens": 14,
                    "completion_tokens": 87,
                    "total_tokens": 101,
                    "completion_tokens_details": { "reasoning_tokens": 64 }
                  }
                }
                """.trimIndent(),
            ),
        )
        assertNotNull(usage)
        usage!!
        assertEquals(14L, usage.promptTokens)
        assertEquals(87L, usage.completionTokens)
        assertEquals(64L, usage.reasoningTokens)

        // Alternate OpenAI-style field names and missing reasoning details.
        val alternate = OpenAiCompatibleProvider.parseStreamUsage(
            JSONObject("""{"usage":{"input_tokens":"9","output_tokens":12}}"""),
        )
        assertEquals(9L, alternate?.promptTokens)
        assertEquals(12L, alternate?.completionTokens)
        assertNull(alternate?.reasoningTokens)

        val reasoningOnly = OpenAiCompatibleProvider.parseStreamUsage(
            JSONObject("""{"usage":{"output_tokens_details":{"reasoning_tokens":5}}}"""),
        )
        assertEquals(5L, reasoningOnly?.reasoningTokens)
        assertNull(reasoningOnly?.promptTokens)

        assertNull(OpenAiCompatibleProvider.parseStreamUsage(JSONObject("""{"choices":[{"delta":{"content":"hi"}}]}""")))
        assertNull(OpenAiCompatibleProvider.parseStreamUsage(JSONObject("""{"usage":{}}""")))
        assertNull(OpenAiCompatibleProvider.parseStreamUsage(JSONObject("""{"usage":null}""")))
    }

    @Test
    fun failoverUsesOpenRouterModelAndPresetKeyWhenSelected() {
        val configs = listOf(
            ProviderRepository.defaults().first { it.id == ModelCatalog.DEFAULT_OPENROUTER_PROVIDER_ID },
            ProviderRepository.defaults().first { it.id == "free" },
        )

        // Without any key OpenRouter is skipped, leaving keyless Free AI usable.
        val keyless = ProviderChain.buildCandidates(
            configs = configs,
            settings = AppSettings(),
            proxy = ProxyConfig(),
            apiKeyFor = { "" },
        )
        assertEquals(listOf("free"), keyless.map { it.config.id })

        // A build-time preset key makes OpenRouter usable without writing it to SQLite.
        val withPreset = ProviderChain.buildCandidates(
            configs = configs,
            settings = AppSettings(activeModelKey = ModelCatalog.DEFAULT_OPENROUTER_MODEL_KEY),
            proxy = ProxyConfig(),
            apiKeyFor = { "" },
            presetOpenRouterKey = "sk-or-preset-test",
        )
        assertEquals(ModelCatalog.DEFAULT_OPENROUTER_MODEL_KEY, withPreset.first().model.key)
        assertEquals("openrouter", withPreset.first().config.id)
        assertEquals(ModelCatalog.DEFAULT_OPENROUTER_MODEL_ID, withPreset.first().model.id)
        assertEquals("sk-or-preset-test", withPreset.first().apiKey)
        assertTrue(withPreset.any { it.config.id == "free" })

        // A saved user key takes precedence over any build-time preset key.
        val withUserKey = ProviderChain.buildCandidates(
            configs = configs,
            settings = AppSettings(activeModelKey = ModelCatalog.DEFAULT_OPENROUTER_MODEL_KEY),
            proxy = ProxyConfig(),
            apiKeyFor = { cfg -> if (cfg.id == "openrouter") "sk-or-user" else "" },
            presetOpenRouterKey = "sk-or-preset-test",
        )
        assertEquals("sk-or-user", withUserKey.first { it.config.id == "openrouter" }.apiKey)
    }

    @Test
    fun savedOpenRouterKeyMakesProviderUiUsableAndTokenUsageCarriesReasoning() {
        val config = ProviderRepository.defaults()
            .first { it.id == ModelCatalog.DEFAULT_OPENROUTER_PROVIDER_ID }
        assertEquals(
            BuildConfig.PRESET_OPENROUTER_KEY.isNotBlank(),
            ProviderUiState(config, hasKey = false).isUsable(AppSettings()),
        )
        assertFalse(ProviderUiState(config.copy(enabled = false), hasKey = true).isUsable(AppSettings()))
        assertTrue(ProviderUiState(config, hasKey = true).isUsable(AppSettings()))
        assertEquals(64L, TokenUsage(input = 14, output = 87, reasoning = 64).reasoning)
        assertEquals(0L, TokenUsage(input = 14, output = 87).reasoning)
    }
}

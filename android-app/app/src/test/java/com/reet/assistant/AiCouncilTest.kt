package com.reet.assistant

import com.reet.assistant.data.AiProviderMode
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.CustomProviderRecord
import com.reet.assistant.engine.ApiKeyPasteDetector
import com.reet.assistant.engine.CouncilBackend
import com.reet.assistant.engine.CouncilMessageParser
import com.reet.assistant.engine.CouncilRosterBuilder
import com.reet.assistant.engine.CustomProviderUrlHelper
import com.reet.assistant.engine.FreeAgentRole
import com.reet.assistant.engine.FreeOpenEngine
import com.reet.assistant.engine.GeminiModelCatalog
import com.reet.assistant.engine.GradioSseParser
import com.reet.assistant.engine.OpenAiModelCatalog
import com.reet.assistant.engine.OpenAiSseParser
import com.reet.assistant.engine.OpenSourceFreeClient
import com.reet.assistant.engine.SquadAgentId
import com.reet.assistant.engine.SquadChipMode
import com.reet.assistant.engine.SquadRequestRouter
import com.reet.assistant.engine.SquadTurnKind
import com.reet.assistant.plugins.AiPluginRecord
import com.reet.assistant.plugins.AppPreviewTagParser
import com.reet.assistant.plugins.GitHubPlugin
import com.reet.assistant.plugins.InterAiAgentBus
import com.reet.assistant.plugins.LocalSkillRouter
import com.reet.assistant.plugins.ModelPluginsRouter
import com.reet.assistant.plugins.PluginRegistry
import com.reet.assistant.plugins.PreInstalledPluginsCatalog
import com.reet.assistant.plugins.UniversalToolCallParser
import com.reet.assistant.plugins.WorkspacePathHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AiCouncilTest {
    @Test
    fun detectsAndMasksAllThreeApiKeysSafelyWithoutSwallowingNormalQuestions() {
        val allThree = ApiKeyPasteDetector.inspect(
            "reet gemini: AIzaSyDemoTestKey123456789012345 friday groq gsk_DemoGroqKey123456789012345678 jarvis openrouter sk-or-v1-DemoOpenRouterKey1234567890"
        )
        assertEquals("AIzaSyDemoTestKey123456789012345", allThree.geminiKey)
        assertEquals("gsk_DemoGroqKey123456789012345678", allThree.groqKey)
        assertEquals("sk-or-v1-DemoOpenRouterKey1234567890", allThree.openRouterKey)
        assertTrue(allThree.shouldInterceptMessage)

        val openRouterOnly = ApiKeyPasteDetector.inspect("sk-or-v1-DemoOpenRouterKey1234567890")
        assertNull(openRouterOnly.geminiKey)
        assertNull(openRouterOnly.groqKey)
        assertEquals("sk-or-v1-DemoOpenRouterKey1234567890", openRouterOnly.openRouterKey)
        assertTrue(openRouterOnly.shouldInterceptMessage)

        val debugQuestion = ApiKeyPasteDetector.inspect("Why is curl failing with key sk-or-v1-DemoOpenRouterKey1234567890 on Ubuntu?")
        assertEquals("sk-or-v1-DemoOpenRouterKey1234567890", debugQuestion.openRouterKey)
        assertFalse(debugQuestion.shouldInterceptMessage)

        val naturalPaste = ApiKeyPasteDetector.inspect("nayi mera new gemini key AIzaSyDemoTestKey123456789012345")
        assertEquals("AIzaSyDemoTestKey123456789012345", naturalPaste.geminiKey)
        assertTrue(naturalPaste.shouldInterceptMessage)

        val normal = ApiKeyPasteDetector.inspect("Namaste Reet kaise ho")
        assertNull(normal.geminiKey)
        assertNull(normal.groqKey)
        assertNull(normal.openRouterKey)
        assertFalse(normal.shouldInterceptMessage)

        assertEquals("AIzaSyDe...2345", ApiKeyPasteDetector.maskKey("AIzaSyDemoTestKey123456789012345"))
        assertEquals("sk-or-v1...7890", ApiKeyPasteDetector.maskKey("sk-or-v1-DemoOpenRouterKey1234567890"))
    }

    @Test
    fun parsesAndStripsCouncilSpeakerTagsCleanly() {
        val formatted = CouncilMessageParser.format(
            speaker = "Friday",
            stage = "Apas Mein Discussion",
            accentKey = "friday",
            body = "@Reet aur @Jarvis ke points sahi hain, par step 2 fix karte hain.",
        )
        val parsed = CouncilMessageParser.parse(formatted)
        assertEquals("Friday", parsed.speaker)
        assertEquals("Apas Mein Discussion", parsed.stage)
        assertEquals("friday", parsed.accentKey)
        assertEquals("@Reet aur @Jarvis ke points sahi hain, par step 2 fix karte hain.", parsed.cleanBody)
        assertEquals(parsed.cleanBody, CouncilMessageParser.stripTag(formatted))
    }

    @Test
    fun buildsSquadRosterAndIdentifiesMissingKeys() {
        val fullSquad = CouncilRosterBuilder.buildMembers(
            geminiKey = "AIzaSyFakeKey",
            geminiModel = AppPreferences.DEFAULT_GEMINI_MODEL,
            groqKey = "gsk_FakeKey",
            openRouterKey = "sk-or-v1-FakeKey",
            openRouterModel = AppPreferences.DEFAULT_OPENROUTER_MODEL,
            groqModel = "openai/gpt-oss-120b",
        )
        assertEquals(3, fullSquad.size)
        assertEquals(SquadAgentId.REET, fullSquad[0].agentId)
        assertEquals(CouncilBackend.GEMINI, fullSquad[0].backend)
        assertEquals(SquadAgentId.FRIDAY, fullSquad[1].agentId)
        assertEquals(CouncilBackend.GROQ, fullSquad[1].backend)
        assertEquals("openai/gpt-oss-120b", fullSquad[1].modelId)
        assertEquals(SquadAgentId.JARVIS, fullSquad[2].agentId)
        assertEquals(CouncilBackend.OPENROUTER, fullSquad[2].backend)

        val missing = CouncilRosterBuilder.missingHintsForTargets(
            requestedTargets = listOf(SquadAgentId.REET, SquadAgentId.FRIDAY, SquadAgentId.JARVIS),
            geminiKey = "AIzaSyFakeKey",
            groqKey = "",
            openRouterKey = "",
        )
        assertEquals(2, missing.size)
        assertTrue(missing[0].contains("Friday"))
        assertTrue(missing[1].contains("Jarvis"))
    }

    @Test
    fun routesNamedAllDiscussAndPreventsWeekdayFalsePositives() {
        val fridayAsk = SquadRequestRouter.parse("Friday ye Python code fix karo")
        assertEquals(SquadTurnKind.NAMED_DIRECT, fridayAsk.kind)
        assertEquals(listOf(SquadAgentId.FRIDAY), fridayAsk.targets)

        val jarvisAsk = SquadRequestRouter.parse("Jarvis koi free idea batao")
        assertEquals(SquadTurnKind.NAMED_DIRECT, jarvisAsk.kind)
        assertEquals(listOf(SquadAgentId.JARVIS), jarvisAsk.targets)

        val pairAsk = SquadRequestRouter.parse("Reet aur Jarvis dono explain karo")
        assertEquals(SquadTurnKind.NAMED_DIRECT, pairAsk.kind)
        assertEquals(listOf(SquadAgentId.REET, SquadAgentId.JARVIS), pairAsk.targets)

        val weekdayStart = SquadRequestRouter.parse("Friday ko office party hai")
        assertEquals(SquadTurnKind.DEFAULT_SINGLE, weekdayStart.kind)
        assertTrue(weekdayStart.targets.isEmpty())

        val weekdayEnd = SquadRequestRouter.parse("Meeting rakhte hain on Friday")
        assertEquals(SquadTurnKind.DEFAULT_SINGLE, weekdayEnd.kind)
        assertTrue(weekdayEnd.targets.isEmpty())

        val allDirect = SquadRequestRouter.parse("All javab do Python vs Kotlin konsa seekhu?")
        assertEquals(SquadTurnKind.ALL_DIRECT, allDirect.kind)
        assertEquals(SquadAgentId.entries, allDirect.targets)

        val discussAsk = SquadRequestRouter.parse("Apas main discuss karke mujhe javab do startup kaise shuru karein")
        assertEquals(SquadTurnKind.DISCUSS, discussAsk.kind)
        assertEquals(SquadAgentId.entries, discussAsk.targets)

        val chipOverride = SquadRequestRouter.parse("Explain quantum computing", SquadChipMode.JARVIS, AiProviderMode.AUTO)
        assertEquals(SquadTurnKind.NAMED_DIRECT, chipOverride.kind)
        assertEquals(listOf(SquadAgentId.JARVIS), chipOverride.targets)

        val councilSetting = SquadRequestRouter.parse("Simple question", SquadChipMode.AUTO, AiProviderMode.COUNCIL)
        assertEquals(SquadTurnKind.DISCUSS, councilSetting.kind)

        val ownerIdentityPrompt = AppPreferences.buildSquadIdentityPrompt("Friday", "Groq AI", "Tittu")
        assertTrue(ownerIdentityPrompt.contains("Friday"))
        assertTrue(ownerIdentityPrompt.contains("Tittu"))
        assertTrue(ownerIdentityPrompt.contains("Jarvis"))
        assertTrue(ownerIdentityPrompt.contains("Reet"))
    }

    @Test
    fun matchesHinglishFridayGreetingsAndAutoDiscoversGroqModels() {
        val hyFriday = SquadRequestRouter.parse("hy friday")
        assertEquals(SquadTurnKind.NAMED_DIRECT, hyFriday.kind)
        assertEquals(listOf(SquadAgentId.FRIDAY), hyFriday.targets)

        val hyFridayMid = SquadRequestRouter.parse("hy friday kaise ho")
        assertEquals(SquadTurnKind.NAMED_DIRECT, hyFridayMid.kind)
        assertEquals(listOf(SquadAgentId.FRIDAY), hyFridayMid.targets)

        val sampleModelsJson = """
            {
              "object": "list",
              "data": [
                {"id": "whisper-large-v3", "active": true},
                {"id": "llama-3.3-70b-versatile", "active": true},
                {"id": "openai/gpt-oss-120b", "active": true},
                {"id": "meta-llama/llama-prompt-guard-2-86m", "active": true},
                {"id": "openai/gpt-oss-20b", "active": true},
                {"id": "inactive-old-model", "active": false}
              ]
            }
        """.trimIndent()
        val parsed = OpenAiSseParser.parseModelIds(sampleModelsJson)
        assertFalse(parsed.contains("inactive-old-model"))
        val ranked = OpenAiModelCatalog.rankGroqChatModels(parsed)
        assertFalse(ranked.contains("whisper-large-v3"))
        assertFalse(ranked.contains("meta-llama/llama-prompt-guard-2-86m"))
        assertEquals("openai/gpt-oss-120b", ranked.first())

        val fallback = OpenAiModelCatalog.pickFallbackGroqModel(
            parsed,
            failedModel = "openai/gpt-oss-120b",
        )
        assertEquals("llama-3.3-70b-versatile", fallback)
    }

    @Test
    fun normalizesCustomLinksParsesNonSseRepliesAndRoutesNamedCustomProviders() {
        assertEquals(
            "http://127.0.0.1:11434/v1/chat/completions",
            CustomProviderUrlHelper.normalizeChatUrl("127.0.0.1:11434/v1"),
        )
        assertEquals(
            "https://my-free-ai.workers.dev/v1/chat/completions",
            CustomProviderUrlHelper.normalizeChatUrl("my-free-ai.workers.dev/"),
        )
        assertEquals(
            "https://text.pollinations.ai/openai",
            CustomProviderUrlHelper.normalizeChatUrl("https://text.pollinations.ai/openai"),
        )
        assertEquals(
            "https://my-free-ai.workers.dev/chat/completions",
            CustomProviderUrlHelper.alternateChatUrl("https://my-free-ai.workers.dev/v1/chat/completions"),
        )
        assertEquals(
            "http://127.0.0.1:11434/v1/models",
            CustomProviderUrlHelper.deriveModelsUrl("http://127.0.0.1:11434/v1/chat/completions"),
        )

        val ollamaTags = """{"models":[{"name":"llama3.2"},{"name":"qwen2.5:7b"}]}"""
        assertEquals(listOf("llama3.2", "qwen2.5:7b"), OpenAiSseParser.parseModelIds(ollamaTags))

        val nonSse = """
            {
              "choices": [
                {
                  "message": {
                    "role": "assistant",
                    "content": "Namaste Tittu, custom link ready hai!"
                  }
                }
              ]
            }
        """.trimIndent()
        assertEquals("Namaste Tittu, custom link ready hai!", OpenAiSseParser.extractNonStreamingReply(nonSse))

        val customList = listOf(
            CustomProviderRecord(
                id = "cp_1",
                name = "Nova",
                endpointUrl = "https://text.pollinations.ai/openai",
                modelId = "openai-fast",
                apiKey = "",
                includeInSquad = true,
            )
        )
        val namedCustom = SquadRequestRouter.parse("Nova aaj ki tip batao", SquadChipMode.AUTO, AiProviderMode.AUTO, customList)
        assertEquals(SquadTurnKind.NAMED_DIRECT, namedCustom.kind)
        assertEquals(listOf(SquadAgentId.CUSTOM), namedCustom.targets)
        assertEquals(listOf("cp_1"), namedCustom.customProviderIds)

        val members = CouncilRosterBuilder.buildMembers(
            geminiKey = "",
            geminiModel = "",
            groqKey = "gsk_Fake",
            customProviders = customList,
        )
        assertEquals(2, members.size)
        assertEquals(CouncilBackend.CUSTOM, members[1].backend)
        assertEquals("Nova", members[1].displayName)
    }

    @Test
    fun validatesPreInstalledPluginsPerModelRoutingAndWebhookFormatting() {
        val builtins = PreInstalledPluginsCatalog.BUILT_INS
        assertEquals(10, builtins.size)
        assertTrue(builtins.all { it.preInstalled && it.enabled })

        val architect = builtins.first { it.name.contains("Senior Code Architect") }
        assertTrue(architect.appliesToAgent(AiPluginRecord.AGENT_FRIDAY))
        assertFalse(architect.appliesToAgent(AiPluginRecord.AGENT_REET))

        val (fridayCodePlugins, _) = ModelPluginsRouter.selectApplicablePlugins(
            plugins = builtins,
            agentKey = AiPluginRecord.AGENT_FRIDAY,
            userText = "write kotlin code",
        )
        assertTrue(fridayCodePlugins.any { it.name.contains("Senior Code Architect") })
        assertFalse(fridayCodePlugins.any { it.triggerPrefix == "/crypto" })
        assertFalse(fridayCodePlugins.any { it.triggerPrefix == "/tr" })

        val (reetCodePlugins, _) = ModelPluginsRouter.selectApplicablePlugins(
            plugins = builtins,
            agentKey = AiPluginRecord.AGENT_REET,
            userText = "write kotlin code",
        )
        assertFalse(reetCodePlugins.any { it.name.contains("Senior Code Architect") })

        val (fridayCryptoPrompts, fridayCryptoMatches) = ModelPluginsRouter.selectApplicablePlugins(
            plugins = builtins,
            agentKey = AiPluginRecord.AGENT_FRIDAY,
            userText = "/crypto ethereum",
        )
        assertFalse(fridayCryptoPrompts.any { it.triggerPrefix.isNotBlank() })
        assertTrue(fridayCryptoMatches.any { it.plugin.id == "builtin_crypto_live" && it.extractedQuery == "ethereum" })

        val (_, jarvisCryptoMatches) = ModelPluginsRouter.selectApplicablePlugins(
            plugins = builtins,
            agentKey = AiPluginRecord.AGENT_JARVIS,
            userText = "/crypto ethereum",
        )
        assertTrue(jarvisCryptoMatches.any { it.plugin.id == "builtin_crypto_live" && it.extractedQuery == "ethereum" })

        val (_, reetCryptoMatches) = ModelPluginsRouter.selectApplicablePlugins(
            plugins = builtins,
            agentKey = AiPluginRecord.AGENT_REET,
            userText = "/crypto ethereum",
        )
        assertFalse(reetCryptoMatches.any { it.plugin.id == "builtin_crypto_live" })

        val (_, reetTrMatches) = ModelPluginsRouter.selectApplicablePlugins(
            plugins = builtins,
            agentKey = AiPluginRecord.AGENT_REET,
            userText = "/tr Namaste",
        )
        assertTrue(reetTrMatches.any { it.plugin.id == "builtin_hinglish_translator" && it.extractedQuery == "Namaste" })

        val customPlugin = AiPluginRecord(
            id = "custom_test_1",
            name = "Custom News",
            description = "Fetch news",
            triggerPrefix = "/news",
            actionKind = "webhook",
            actionTarget = "https://example.com/search?q={query}",
            assignedAgents = setOf(AiPluginRecord.AGENT_CUSTOM),
            enabled = true,
            preInstalled = false,
            category = "Custom",
        )
        val (_, customMatches) = ModelPluginsRouter.selectApplicablePlugins(
            plugins = builtins + customPlugin,
            agentKey = AiPluginRecord.AGENT_CUSTOM,
            userText = "/news AI update",
        )
        assertTrue(customMatches.any { it.plugin.id == "custom_test_1" && it.extractedQuery == "AI update" })

        val (_, reetCustomIgnoredMatches) = ModelPluginsRouter.selectApplicablePlugins(
            plugins = builtins + customPlugin,
            agentKey = AiPluginRecord.AGENT_REET,
            userText = "/news AI update",
        )
        assertFalse(reetCustomIgnoredMatches.any { it.plugin.id == "custom_test_1" })

        val formatted = ModelPluginsRouter.formatWebhookUrl("https://api.example.com?q={query}", "New Delhi")
        assertEquals("https://api.example.com?q=New%20Delhi", formatted)

        val defaultFormatted = ModelPluginsRouter.formatWebhookUrl(
            "https://api.coingecko.com/api/v3/simple/price?ids={query_or_bitcoin}&vs_currencies=usd,inr",
            "",
        )
        assertEquals("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd,inr", defaultFormatted)
    }

    @Test
    fun validatesGeminiModelCatalogDiscoveryAndDeprecatedModelMigration() {
        assertEquals("gemini-3.5-flash-lite", AppPreferences.DEFAULT_GEMINI_MODEL)
        assertEquals("gemini-3.5-flash-lite", AppPreferences.normalizeGeminiModelId("gemini-2.5-flash"))
        assertEquals("gemini-3.5-flash-lite", AppPreferences.normalizeGeminiModelId("models/gemini-2.0-flash"))
        assertEquals("gemini-3.5-flash", AppPreferences.normalizeGeminiModelId("models/gemini-3.5-flash"))

        val fakeModelsJson = """
            {
              "models": [
                {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.5-flash", "supportedGenerationMethods": ["generateContent", "countTokens"]},
                {"name": "models/gemini-3.5-flash-lite", "supportedGenerationMethods": ["generateContent"]}
              ]
            }
        """.trimIndent()
        val discovered = GeminiModelCatalog.extractSupportedGenerateContentModels(fakeModelsJson)
        assertFalse("text-embedding-004" in discovered)
        assertFalse("gemini-2.5-flash" in discovered)
        assertEquals("gemini-3.5-flash-lite", discovered.first())

        val fallback = GeminiModelCatalog.pickFallbackGeminiModel(discovered, setOf("gemini-3.5-flash-lite"))
        assertEquals("gemini-3.5-flash", fallback)

        assertTrue(
            GeminiModelCatalog.isModelUnavailableError(
                "Cloud API error (404): This model models/gemini-2.5-flash is no longer available to new users."
            )
        )
        assertFalse(GeminiModelCatalog.isModelUnavailableError("Rate limit 429 exceeded"))
    }

    @Test
    fun preservesSpeakerAttributionForHistoryAndPreventsDoubleTagging() {
        val tagged = CouncilMessageParser.format("Friday", "Groq AI", "friday", "Hello Tittu")
        val nested = CouncilMessageParser.format("Friday", "Groq AI", "friday", tagged)
        val parsed = CouncilMessageParser.parse(nested)
        assertEquals("Friday", parsed.speaker)
        assertEquals("Hello Tittu", parsed.cleanBody)
        assertEquals("[Friday]: Hello Tittu", CouncilMessageParser.formatForHistory(tagged))
        assertEquals("Plain message", CouncilMessageParser.formatForHistory("Plain message"))
    }

    @Test
    fun parsesGradioSseOutputsAndCascadeRolesForZeroKeyFreeSquad() {
        assertEquals("ev-987", GradioSseParser.extractEventId("""{"event_id":"ev-987"}"""))

        val deepSeekChatbotData = """[[{"role":"assistant","content":"<think>check</think>\n2+2=4"}],null]"""
        assertEquals("2+2=4", GradioSseParser.extractTextFromDataJson(deepSeekChatbotData))

        val multiTurnChatbotData = """[[{"role":"user","content":"hi"},{"role":"assistant","content":"Hello Tittu!"}],null]"""
        assertEquals("Hello Tittu!", GradioSseParser.extractTextFromDataJson(multiTurnChatbotData))

        val llamaGenerateData = """["Llama 3.2 ready!",null]"""
        assertEquals("Llama 3.2 ready!", GradioSseParser.extractTextFromDataJson(llamaGenerateData))

        val gemma4DictData = """[{"reasoning":"","content":"Gemma 4 online"}]"""
        assertEquals("Gemma 4 online", GradioSseParser.extractTextFromDataJson(gemma4DictData))

        assertEquals("ZeroGPU worker busy", GradioSseParser.extractErrorFromDataJson("null"))
        assertEquals("Quota exceeded", GradioSseParser.extractErrorFromDataJson("""{"error":"Quota exceeded"}"""))

        val jarvisCascade = OpenSourceFreeClient.cascadeOrderForRole(FreeAgentRole.JARVIS, pollinationsCoolingDown = false)
        assertEquals(FreeOpenEngine.DEEPSEEK_QWEN35_MAIN, jarvisCascade[0])
        assertEquals(FreeOpenEngine.DEEPSEEK_QWEN35_MIRROR, jarvisCascade[1])

        val fridayCascade = OpenSourceFreeClient.cascadeOrderForRole(FreeAgentRole.FRIDAY, pollinationsCoolingDown = false)
        assertEquals(FreeOpenEngine.LLAMA_3_2_3B, fridayCascade[0])

        val reetReadyCascade = OpenSourceFreeClient.cascadeOrderForRole(FreeAgentRole.REET, pollinationsCoolingDown = false)
        assertEquals(FreeOpenEngine.POLLINATIONS_FAST, reetReadyCascade[0])
        val reetCooldownCascade = OpenSourceFreeClient.cascadeOrderForRole(FreeAgentRole.REET, pollinationsCoolingDown = true)
        assertFalse(reetCooldownCascade.any { it.isPollinations })
        assertEquals(FreeOpenEngine.GEMMA_4_E4B, reetCooldownCascade[0])

        val zeroKeySquad = CouncilRosterBuilder.buildMembers(
            geminiKey = "",
            geminiModel = AppPreferences.DEFAULT_GEMINI_MODEL,
            groqKey = "",
            openRouterKey = "",
            includeBuiltInFreeAgents = true,
        )
        assertEquals(3, zeroKeySquad.size)
        assertEquals(SquadAgentId.REET, zeroKeySquad[0].agentId)
        assertEquals(CouncilBackend.FREE_OPEN, zeroKeySquad[0].backend)
        assertEquals(SquadAgentId.FRIDAY, zeroKeySquad[1].agentId)
        assertEquals(CouncilBackend.FREE_OPEN, zeroKeySquad[1].backend)
        assertEquals("Llama 3.2 Free", zeroKeySquad[1].roleLabel)
        assertEquals(SquadAgentId.JARVIS, zeroKeySquad[2].agentId)
        assertEquals(CouncilBackend.FREE_OPEN, zeroKeySquad[2].backend)
        assertEquals("DeepSeek V4 Free", zeroKeySquad[2].roleLabel)
    }

    @Test
    fun routesAllChipFridayQuestionAndIsolatesSpeakerIdentityCleanly() {
        // Verify non-skill prompts never evaluate LocalSkillRouter match as directLocalSkill
        val fridayMatch = LocalSkillRouter.match("Friday kidhar hai?", emptyList())
        assertNull(fridayMatch)
        assertFalse(fridayMatch != null && fridayMatch.customPromptOverride == null)

        val helloMatch = LocalSkillRouter.match("heyy", emptyList())
        assertNull(helloMatch)
        assertFalse(helloMatch != null && helloMatch.customPromptOverride == null)

        // With All chip active, plain messages target ALL_DIRECT
        val allHey = SquadRequestRouter.parse("heyy", SquadChipMode.ALL, AiProviderMode.AUTO)
        assertEquals(SquadTurnKind.ALL_DIRECT, allHey.kind)
        assertTrue(SquadAgentId.REET in allHey.targets)
        assertTrue(SquadAgentId.FRIDAY in allHey.targets)
        assertTrue(SquadAgentId.JARVIS in allHey.targets)

        // Addressing Friday directly while All chip is active routes to Friday (including Hinglish "Friday ko bolo")
        val askFriday = SquadRequestRouter.parse("Friday kidhar hai?", SquadChipMode.ALL, AiProviderMode.AUTO)
        assertEquals(SquadTurnKind.NAMED_DIRECT, askFriday.kind)
        assertEquals(listOf(SquadAgentId.FRIDAY), askFriday.targets)

        val askFridayKoBolo = SquadRequestRouter.parse("Friday ko bolo", SquadChipMode.AUTO, AiProviderMode.AUTO)
        assertEquals(SquadTurnKind.NAMED_DIRECT, askFridayKoBolo.kind)
        assertEquals(listOf(SquadAgentId.FRIDAY), askFridayKoBolo.targets)

        val weekdayFriday = SquadRequestRouter.parse("Friday ko meeting hai", SquadChipMode.AUTO, AiProviderMode.AUTO)
        assertEquals(SquadTurnKind.DEFAULT_SINGLE, weekdayFriday.kind)

        // Addressing Reet directly routes to Reet
        val askReet = SquadRequestRouter.parse("Aree yaar tum reet ho", SquadChipMode.ALL, AiProviderMode.AUTO)
        assertEquals(SquadTurnKind.NAMED_DIRECT, askReet.kind)
        assertEquals(listOf(SquadAgentId.REET), askReet.targets)

        // Hallucinated [Friday]: / [Reet]: prefixes are stripped while viewer history separates self vs teammate
        assertEquals("Yahin hoon, Tittu!", CouncilMessageParser.stripAccidentalSpeakerPrefix("[Friday]: Yahin hoon, Tittu!"))
        assertEquals("Hello Tittu!", CouncilMessageParser.stripAccidentalSpeakerPrefix("[Reet]: Hello Tittu!"))

        val reetBubble = CouncilMessageParser.format("Reet", "Open-Source Free", "reet", "Flashlight ON.")
        assertEquals("Flashlight ON.", CouncilMessageParser.formatForViewerHistory(reetBubble, "Reet"))
        assertEquals(
            "(Teammate Reet wrote earlier — NOT you): Flashlight ON.",
            CouncilMessageParser.formatForViewerHistory(reetBubble, "Friday"),
        )
    }

    @Test
    fun validatesFastGroqSquadAssignmentTerminalWorkspaceGitHubAndAgentTools() {
        // 1. GitHub token paste detection
        val ghPaste = ApiKeyPasteDetector.inspect("github token ghp_DemoGitHubToken123456789012345")
        assertEquals("ghp_DemoGitHubToken123456789012345", ghPaste.githubToken)
        assertTrue(ghPaste.shouldInterceptMessage)
        assertEquals(
            "owner/my-repo",
            GitHubPlugin.normalizeRepoSlug("https://github.com/owner/my-repo.git"),
        )

        // 2. Distinct fast Groq models per agent when Groq key exists
        val groqPool = listOf(
            "llama-3.3-70b-versatile",
            "openai/gpt-oss-120b",
            "qwen/qwen3-32b",
            "openai/gpt-oss-20b",
            "llama-3.1-8b-instant",
        )
        val reetGroq = OpenAiModelCatalog.pickGroqModelForAgent(groqPool, "llama-3.3-70b-versatile", "Reet")
        val jarvisGroq = OpenAiModelCatalog.pickGroqModelForAgent(groqPool, "llama-3.3-70b-versatile", "Jarvis")
        assertNotEquals("llama-3.3-70b-versatile", reetGroq)
        assertNotEquals("llama-3.3-70b-versatile", jarvisGroq)
        assertNotEquals(reetGroq, jarvisGroq)

        val fastGroqSquad = CouncilRosterBuilder.buildMembers(
            geminiKey = "",
            geminiModel = AppPreferences.DEFAULT_GEMINI_MODEL,
            groqKey = "gsk_FakeKey123456789012345678",
            groqModel = "llama-3.3-70b-versatile",
            openRouterKey = "",
            includeBuiltInFreeAgents = true,
            fastGroqFallbackForSquad = true,
            availableGroqModels = groqPool,
        )
        assertEquals(3, fastGroqSquad.size)
        assertEquals(CouncilBackend.GROQ, fastGroqSquad[0].backend)
        assertEquals(CouncilBackend.GROQ, fastGroqSquad[1].backend)
        assertEquals(CouncilBackend.GROQ, fastGroqSquad[2].backend)

        // 3. Universal text tool-call extraction & stripping (supports nested JSON braces)
        val rawModelOut = """
            Creating app now...
            [TOOL_CALL:ws_write_file|{"path":"index.html","content":"<style>body{color:#fff;}</style><h1>Hi</h1>"}]
            Done!
        """.trimIndent()
        val parsedCalls = UniversalToolCallParser.extractToolCalls(rawModelOut)
        assertEquals(1, parsedCalls.size)
        assertEquals("ws_write_file", parsedCalls[0].toolName)
        assertEquals("index.html", parsedCalls[0].args["path"])
        assertEquals("<style>body{color:#fff;}</style><h1>Hi</h1>", parsedCalls[0].args["content"])
        assertEquals("Creating app now...\n\nDone!", UniversalToolCallParser.stripToolCalls(rawModelOut))

        // 4. OpenAI delta tool_calls chunk parsing
        val sseDelta = """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"ws_run_terminal","arguments":"{\"command\":\"ls\"}"}}]}}]}"""
        val parsedDelta = OpenAiSseParser.parseDeltaLine(sseDelta)
        assertEquals(1, parsedDelta.toolChunks.size)
        assertEquals("call_1", parsedDelta.toolChunks[0].id)
        assertEquals("ws_run_terminal", parsedDelta.toolChunks[0].nameDelta)

        // 5. App preview tag & workspace traversal guard
        val taggedApp = "Built cleanly.\n${AppPreviewTagParser.formatTag("calc app!", "dist/index.html", "Calc Pro")}"
        val appParsed = AppPreviewTagParser.parse(taggedApp)
        assertEquals("Built cleanly.", appParsed.textWithoutTags)
        assertEquals("calc-app", appParsed.preview?.workspace)
        assertEquals("dist/index.html", appParsed.preview?.entryFile)
        assertEquals("Calc Pro", appParsed.preview?.title)

        val wsDir = File(System.getProperty("java.io.tmpdir"), "reet_ws_test")
        val inside = WorkspacePathHelper.resolveSafePath(wsDir, "sub/app.js")
        assertTrue(inside.path.contains("sub"))
        var blockedEscape = false
        try {
            WorkspacePathHelper.resolveSafePath(wsDir, "../../etc/passwd")
        } catch (_: SecurityException) {
            blockedEscape = true
        }
        assertTrue(blockedEscape)

        // 6. Inter-AI collaboration cycle/depth protection & workspace tool registration
        assertTrue(InterAiAgentBus.canDelegate(listOf("Reet"), "Jarvis", depth = 0))
        assertFalse(InterAiAgentBus.canDelegate(listOf("Reet", "Friday"), "Reet", depth = 1))
        assertFalse(InterAiAgentBus.canDelegate(listOf("Reet", "Friday"), "Jarvis", depth = 2))
        assertTrue(PluginRegistry.findSpec("ask_teammate") != null)
        assertTrue(PluginRegistry.findSpec("ws_run_terminal") != null)
        assertTrue(PluginRegistry.findSpec("github_push_workspace") != null)
    }
}

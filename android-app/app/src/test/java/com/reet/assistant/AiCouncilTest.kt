package com.reet.assistant

import com.reet.assistant.data.AiProviderMode
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.engine.ApiKeyPasteDetector
import com.reet.assistant.engine.CouncilBackend
import com.reet.assistant.engine.CouncilMessageParser
import com.reet.assistant.engine.CouncilRosterBuilder
import com.reet.assistant.engine.OpenAiModelCatalog
import com.reet.assistant.engine.OpenAiSseParser
import com.reet.assistant.engine.SquadAgentId
import com.reet.assistant.engine.SquadChipMode
import com.reet.assistant.engine.SquadRequestRouter
import com.reet.assistant.engine.SquadTurnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
            geminiModel = "gemini-2.5-flash",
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
}

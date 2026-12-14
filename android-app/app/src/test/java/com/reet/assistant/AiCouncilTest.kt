package com.reet.assistant

import com.reet.assistant.data.AiProviderMode
import com.reet.assistant.engine.ApiKeyPasteDetector
import com.reet.assistant.engine.CouncilBackend
import com.reet.assistant.engine.CouncilMessageParser
import com.reet.assistant.engine.CouncilRosterBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCouncilTest {
    @Test
    fun detectsAndMasksApiKeysSafelyWithoutSwallowingNormalQuestions() {
        val both = ApiKeyPasteDetector.inspect("gemini: AIzaSyDemoTestKey123456789012345 aur groq gsk_DemoGroqKey123456789012345678")
        assertEquals("AIzaSyDemoTestKey123456789012345", both.geminiKey)
        assertEquals("gsk_DemoGroqKey123456789012345678", both.groqKey)
        assertTrue(both.shouldInterceptMessage)

        val single = ApiKeyPasteDetector.inspect("gsk_DemoGroqKey123456789012345678")
        assertNull(single.geminiKey)
        assertEquals("gsk_DemoGroqKey123456789012345678", single.groqKey)
        assertTrue(single.shouldInterceptMessage)

        val debugQuestion = ApiKeyPasteDetector.inspect("Why is curl failing with key AIzaSyDemoTestKey123456789012345 on Ubuntu?")
        assertEquals("AIzaSyDemoTestKey123456789012345", debugQuestion.geminiKey)
        assertFalse(debugQuestion.shouldInterceptMessage)

        val normal = ApiKeyPasteDetector.inspect("Namaste Reet kaise ho")
        assertNull(normal.geminiKey)
        assertNull(normal.groqKey)
        assertFalse(normal.shouldInterceptMessage)

        assertEquals("AIzaSy...2345", ApiKeyPasteDetector.maskKey("AIzaSyDemoTestKey123456789012345"))
    }

    @Test
    fun parsesAndStripsCouncilSpeakerTagsCleanly() {
        val formatted = CouncilMessageParser.format(
            speaker = "Groq Llama 3.3 70B",
            stage = "Peer Debate",
            accentKey = "groq_70b",
            body = "@Gemini points look solid, par point #2 fix karo.",
        )
        val parsed = CouncilMessageParser.parse(formatted)
        assertEquals("Groq Llama 3.3 70B", parsed.speaker)
        assertEquals("Peer Debate", parsed.stage)
        assertEquals("groq_70b", parsed.accentKey)
        assertEquals("@Gemini points look solid, par point #2 fix karo.", parsed.cleanBody)
        assertEquals(parsed.cleanBody, CouncilMessageParser.stripTag(formatted))
    }

    @Test
    fun buildsCouncilMembersAndExtractsSlashCommand() {
        val all3 = CouncilRosterBuilder.buildMembers("AIzaSyFakeKey", "gemini-2.5-flash", "gsk_FakeKey")
        assertEquals(3, all3.size)
        assertEquals(CouncilBackend.GEMINI, all3[0].backend)
        assertEquals(CouncilBackend.GROQ, all3[1].backend)
        assertEquals("llama-3.3-70b-versatile", all3[1].modelId)
        assertEquals("llama-3.1-8b-instant", all3[2].modelId)

        val groqOnly = CouncilRosterBuilder.buildMembers("", "gemini-2.5-flash", "gsk_FakeKey")
        assertEquals(2, groqOnly.size)
        assertTrue(groqOnly.all { it.backend == CouncilBackend.GROQ })

        val geminiOnly = CouncilRosterBuilder.buildMembers("AIzaSyFakeKey", "gemini-2.5-flash", "")
        assertEquals(2, geminiOnly.size)
        assertTrue(geminiOnly.all { it.backend == CouncilBackend.GEMINI })

        val slash = CouncilRosterBuilder.extractCouncilRequest("/council Best business idea batao", AiProviderMode.AUTO)
        assertEquals(true to "Best business idea batao", slash)

        val autoNormal = CouncilRosterBuilder.extractCouncilRequest("Hello Reet", AiProviderMode.AUTO)
        assertEquals(false to "Hello Reet", autoNormal)

        val modeNormal = CouncilRosterBuilder.extractCouncilRequest("Solve bug", AiProviderMode.COUNCIL)
        assertEquals(true to "Solve bug", modeNormal)
    }
}

package com.reet.assistant

import com.reet.assistant.engine.OpenAiSseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PollinationsParserTest {
    @Test
    fun parsesStreamingDeltaChunksAndDoneMarker() {
        val chunk1 = """data: {"id":"1","object":"chat.completion.chunk","choices":[{"index":0,"delta":{"content":"Namaste "},"finish_reason":null}]}"""
        val chunk2 = """data: {"id":"1","object":"chat.completion.chunk","choices":[{"index":0,"delta":{"content":"Reet!\n\"Ready\" \\ ok"},"finish_reason":null}]}"""
        val emptyDelta = """data: {"id":"1","object":"chat.completion.chunk","choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":null}]}"""
        val reasoningOnly = """data: {"id":"1","object":"chat.completion.chunk","choices":[{"index":0,"delta":{"reasoning_content":"hidden step"},"finish_reason":null}]}"""

        assertEquals("Namaste ", OpenAiSseParser.parseChunkLine(chunk1))
        assertEquals("Reet!\n\"Ready\" \\ ok", OpenAiSseParser.parseChunkLine(chunk2))
        assertNull(OpenAiSseParser.parseChunkLine(emptyDelta))
        assertNull(OpenAiSseParser.parseChunkLine(reasoningOnly))
        assertNull(OpenAiSseParser.parseChunkLine("data: [DONE]"))
        assertNull(OpenAiSseParser.parseChunkLine(": keepalive"))
        assertNull(OpenAiSseParser.parseChunkLine(""))
    }

    @Test
    fun parsesNonStreamingMessageFallback() {
        val json = """{"choices":[{"index":0,"message":{"role":"assistant","content":"OK"}}]}"""
        assertEquals("OK", OpenAiSseParser.parseChunkLine(json))
    }

    @Test
    fun formatsPollinationsRateLimitAndGenericErrorsCleanly() {
        val raw402 = """{"status":402,"success":false,"error":{"code":"FREE_LIMIT","message":"Free limit reached: 1 reply every 45 seconds per IP. Retry after 28s, or get unlimited replies with a Pollinations API key"}}"""
        val formatted402 = OpenAiSseParser.parseRateLimitMessage(raw402, 402)
        assertTrue(formatted402.contains("28s"))
        assertTrue(formatted402.contains("45s"))
        assertTrue(formatted402.contains("Gemini"))

        val formatted500 = OpenAiSseParser.parseRateLimitMessage("""{"error":{"message":"Upstream busy"}}""", 500)
        assertTrue(formatted500.contains("500"))
        assertTrue(formatted500.contains("Upstream busy"))
    }
}

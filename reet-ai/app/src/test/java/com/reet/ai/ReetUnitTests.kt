package com.reet.ai

import com.reet.ai.ai.AnthropicProvider
import com.reet.ai.ai.AudioTranscriber
import com.reet.ai.ai.GeminiProvider
import com.reet.ai.ai.HttpSse
import com.reet.ai.ai.ModelCatalog
import com.reet.ai.ai.OpenAiCompatibleProvider
import com.reet.ai.ai.ProviderFactory
import com.reet.ai.ai.ProxyConfig
import com.reet.ai.ai.parseDataUri
import com.reet.ai.core.AttachmentKind
import com.reet.ai.core.Conversation
import com.reet.ai.core.DateBucket
import com.reet.ai.core.Project
import com.reet.ai.core.ProviderConfig
import com.reet.ai.core.ProviderType
import com.reet.ai.data.ChatRepository
import com.reet.ai.data.ProviderRepository
import com.reet.ai.util.FileIngest
import com.reet.ai.util.TimeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ReetUnitTests {

    @Test
    fun modelCatalogSplitsAndFindsBuiltInAndCustomModels() {
        val openAi = ProviderConfig(
            id = "openai",
            type = ProviderType.OPENAI,
            label = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            model = "gpt-4o-mini",
        )
        val custom = ProviderConfig(
            id = "local",
            type = ProviderType.CUSTOM,
            label = "Local",
            baseUrl = "http://127.0.0.1:8080/v1",
            model = "org/model:q4",
        )

        val openAiModels = ModelCatalog.modelsFor(openAi)
        assertTrue(openAiModels.any { it.id == "gpt-4o-mini" })
        assertEquals(1, openAiModels.count { it.id == "gpt-4o-mini" })

        val foundCustom = ModelCatalog.findModel(listOf(openAi, custom), "local::org/model:q4")
        assertEquals("org/model:q4", foundCustom?.id)
        assertEquals("local::org/model:q4", foundCustom?.key)
        assertEquals(false, foundCustom?.supportsImages)
        assertEquals(true, foundCustom?.supportsFiles)

        val gpt4oMini = openAiModels.first { it.id == "gpt-4o-mini" }
        val o4Mini = openAiModels.first { it.id == "o4-mini" }
        assertTrue(gpt4oMini.supportsImages)
        assertEquals(false, o4Mini.supportsImages)
        assertEquals(
            "local::org/model:q4",
            ModelCatalog.resolveActive(openAiModels + listOfNotNull(foundCustom), "local::org/model:q4")?.key,
        )
        assertEquals(
            openAiModels.first().key,
            ModelCatalog.resolveActive(openAiModels, "missing::id")?.key,
        )

        assertNull(ModelCatalog.splitKey(""))
        assertNull(ModelCatalog.splitKey("openai"))
        assertNull(ModelCatalog.splitKey("::gpt-4o"))
        assertNull(ModelCatalog.splitKey("openai::"))
        assertEquals("local" to "org/model:q4", ModelCatalog.splitKey("local::org/model:q4"))
    }

    @Test
    fun chatTitleDerivationCleansMarkdownAndTruncates() {
        assertEquals("New chat", ChatRepository.deriveTitle("   \n\t  "))
        assertEquals(
            "Explain code please",
            ChatRepository.deriveTitle("## Explain ```val x = 1``` please"),
        )
        val longPrompt = "How should I structure a multi-screen Android Jetpack Compose app cleanly?"
        val derived = ChatRepository.deriveTitle(longPrompt)
        assertTrue(derived.endsWith("…"))
        assertTrue(derived.length <= 48)
    }

    @Test
    fun fileIngestClassifiesCommonExtensionsAndMimes() {
        assertEquals(AttachmentKind.IMAGE, FileIngest.kindFor("image/png", "photo.png"))
        assertEquals(AttachmentKind.IMAGE, FileIngest.kindFor("application/octet-stream", "pic.webp"))
        assertEquals(AttachmentKind.PDF, FileIngest.kindFor("application/pdf", "notes.pdf"))
        assertEquals(AttachmentKind.AUDIO, FileIngest.kindFor("audio/mpeg", "clip.mp3"))
        assertEquals(AttachmentKind.VIDEO, FileIngest.kindFor("video/mp4", "clip.mp4"))
        assertEquals(AttachmentKind.DOCUMENT, FileIngest.kindFor("application/octet-stream", "report.docx"))
        assertEquals(AttachmentKind.SPREADSHEET, FileIngest.kindFor("text/csv", "table.csv"))
        assertEquals(AttachmentKind.SPREADSHEET, FileIngest.kindFor("application/octet-stream", "book.xlsx"))
        assertEquals(AttachmentKind.TEXT, FileIngest.kindFor("text/plain", "readme.md"))
        assertEquals(AttachmentKind.TEXT, FileIngest.kindFor("application/json", "config.json"))
        assertEquals(AttachmentKind.OTHER, FileIngest.kindFor("application/zip", "archive.zip"))
    }

    @Test
    fun providerFactorySelectsTransportAndNormalizesProxyUrl() {
        assertEquals("https://ai.example.com/v1", ProviderFactory.proxyBaseUrl("https://ai.example.com"))
        assertEquals("https://ai.example.com/v1", ProviderFactory.proxyBaseUrl("https://ai.example.com/"))
        assertEquals("https://ai.example.com/v1", ProviderFactory.proxyBaseUrl("https://ai.example.com/v1/"))

        val blankCustom = ProviderConfig("c1", ProviderType.CUSTOM, "Custom", "", "m")
        assertNull(ProviderFactory.create(blankCustom, "", ProxyConfig()))

        val gemini = ProviderConfig("gemini", ProviderType.GEMINI, "Gemini", "https://example.com", "gemini-2.5-flash")
        assertTrue(ProviderFactory.create(gemini, "key", ProxyConfig()) is GeminiProvider)

        val anthropic = ProviderConfig("anthropic", ProviderType.ANTHROPIC, "Anthropic", "https://example.com", "claude-sonnet-4-5")
        assertTrue(ProviderFactory.create(anthropic, "key", ProxyConfig()) is AnthropicProvider)

        val groq = ProviderConfig("groq", ProviderType.GROQ, "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile")
        val groqTransport = ProviderFactory.create(groq, "gsk-test", ProxyConfig())
        assertTrue(groqTransport is OpenAiCompatibleProvider)
        assertEquals("Groq", groqTransport?.label)

        val groqModels = ModelCatalog.modelsFor(groq)
        assertTrue(groqModels.any { it.id == "llama-3.3-70b-versatile" })
        assertTrue(groqModels.any { it.id == "openai/gpt-oss-120b" })
        assertTrue(groqModels.first { it.id == "meta-llama/llama-4-scout-17b-16e-instruct" }.supportsImages)
        assertTrue(ProviderRepository.defaults().any { it.id == "groq" && it.type == ProviderType.GROQ })

        val proxied = ProviderFactory.create(
            gemini,
            "",
            ProxyConfig(enabled = true, url = "https://proxy.example.com/v1", token = "secret"),
        )
        assertTrue(proxied is OpenAiCompatibleProvider)
        assertEquals("Gemini (proxy)", proxied?.label)
    }

    @Test
    fun freeProviderDefaultsAndEndpointNormalization() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            OpenAiCompatibleProvider.completionsUrl("https://api.openai.com/v1"),
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            OpenAiCompatibleProvider.completionsUrl("https://api.openai.com/v1/"),
        )
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            OpenAiCompatibleProvider.completionsUrl("https://api.groq.com/openai/v1"),
        )
        assertEquals(
            "https://text.pollinations.ai/openai",
            OpenAiCompatibleProvider.completionsUrl("https://text.pollinations.ai/openai"),
        )
        assertEquals(
            "https://example.com/v1/chat/completions",
            OpenAiCompatibleProvider.completionsUrl("https://example.com/v1/chat/completions"),
        )

        val free = ProviderRepository.defaults().firstOrNull { it.id == "free" }
        assertTrue(free != null && free.type == ProviderType.FREE)
        assertFalse(ProviderType.FREE.requiresKey)
        assertTrue(ProviderType.OPENAI.requiresKey)

        val freeModels = ModelCatalog.modelsFor(free!!)
        assertTrue(freeModels.any { it.id == "openai-fast" && !it.supportsImages })
        val freeTransport = ProviderFactory.create(free, "", ProxyConfig())
        assertTrue(freeTransport is OpenAiCompatibleProvider)
        assertEquals("Free AI (No Key)", freeTransport?.label)
    }

    @Test
    fun timeUtilsGroupsDateBucketsAndFormatsSizes() {
        val today = LocalDate.of(2026, 12, 15)
        val zone = ZoneId.systemDefault()
        fun millisDaysAgo(days: Long): Long =
            today.minusDays(days).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

        assertEquals(DateBucket.TODAY, TimeUtils.bucketFor(millisDaysAgo(0), today))
        assertEquals(DateBucket.YESTERDAY, TimeUtils.bucketFor(millisDaysAgo(1), today))
        assertEquals(DateBucket.PREVIOUS_7_DAYS, TimeUtils.bucketFor(millisDaysAgo(5), today))
        assertEquals(DateBucket.PREVIOUS_30_DAYS, TimeUtils.bucketFor(millisDaysAgo(20), today))
        assertEquals(DateBucket.OLDER, TimeUtils.bucketFor(millisDaysAgo(60), today))

        val grouped = TimeUtils.groupByBucket(
            listOf(
                millisDaysAgo(60) to "old",
                millisDaysAgo(0) to "now",
                millisDaysAgo(1) to "yest",
            ),
            today = today,
        )
        assertEquals(
            listOf(
                DateBucket.TODAY to listOf("now"),
                DateBucket.YESTERDAY to listOf("yest"),
                DateBucket.OLDER to listOf("old"),
            ),
            grouped,
        )

        assertEquals("—", TimeUtils.humanSize(0))
        assertEquals("2 KB", TimeUtils.humanSize(2048))
    }

    @Test
    fun sseTokenEstimationHandlesBlankAndShortInputs() {
        assertEquals(0L, HttpSse.estimateTokens(""))
        assertEquals(0L, HttpSse.estimateTokens("   "))
        assertEquals(1L, HttpSse.estimateTokens("hi"))
        assertEquals(3L, HttpSse.estimateTokensFromChars(12))
    }

    @Test
    fun parseDataUriExtractsMimeAndPayload() {
        assertEquals("image/png" to "AAAA", parseDataUri("data:image/png;base64,AAAA"))
        assertEquals("image/jpeg" to "BBBB", parseDataUri("data:;base64,BBBB"))
        assertNull(parseDataUri("https://example.com/pic.png"))
        assertNull(parseDataUri("data:,abc"))
    }

    @Test
    fun audioHeaderSanitizationAndProjectDefaultsAreSafe() {
        assertEquals("clip_name_.mp3_", AudioTranscriber.sanitizeHeaderValue(" clip\"name\n.mp3\r "))
        val project = Project(id = 7L, name = "Android Docs", instructions = "Be concise")
        val chat = Conversation(
            id = 12L,
            title = "Setup",
            createdAt = 100L,
            updatedAt = 200L,
            projectId = project.id,
        )
        assertEquals(7L, chat.projectId)
    }
}

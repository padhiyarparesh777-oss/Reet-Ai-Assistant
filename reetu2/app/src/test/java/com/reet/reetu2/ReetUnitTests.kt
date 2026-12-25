package com.reet.reetu2

import com.reet.reetu2.ai.AnthropicProvider
import com.reet.reetu2.ai.AudioTranscriber
import com.reet.reetu2.ai.FreeAiProvider
import com.reet.reetu2.ai.GeminiProvider
import com.reet.reetu2.ai.GradioSseUtils
import com.reet.reetu2.ai.HttpSse
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.OpenAiCompatibleProvider
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.ai.ProviderFactory
import com.reet.reetu2.ai.ProxyConfig
import com.reet.reetu2.ai.parseDataUri
import com.reet.reetu2.cloud.FirebaseConfigParser
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.AttachmentKind
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.core.DateBucket
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.core.TtsProviderType
import com.reet.reetu2.data.ChatRepository
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.util.FileIngest
import com.reet.reetu2.util.TimeUtils
import com.reet.reetu2.voice.NeuralTtsUtils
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
        assertEquals("openai/gpt-oss-20b", groqModels.first().id)
        assertEquals("groq::openai/gpt-oss-20b", ModelCatalog.DEFAULT_GROQ_MODEL_KEY)
        assertEquals(ModelCatalog.DEFAULT_GROQ_MODEL_KEY, AppSettings().activeModelKey)
        val defaultModels = ProviderRepository.defaults().flatMap { ModelCatalog.modelsFor(it) }
        assertEquals("GPT-OSS 20B", ModelCatalog.resolveActive(defaultModels, AppSettings().activeModelKey)?.label)
        assertTrue(groqModels.first { it.id == "meta-llama/llama-4-scout-17b-16e-instruct" }.supportsImages)
        assertTrue(ProviderRepository.defaults().any { it.id == "groq" && it.type == ProviderType.GROQ && it.model == "openai/gpt-oss-20b" })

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
        assertTrue(freeModels.any { it.id == "llama-3.2-3b-free" && !it.supportsImages })
        val freeTransport = ProviderFactory.create(free, "", ProxyConfig())
        assertTrue(freeTransport is FreeAiProvider)
        assertEquals("Free AI (No Key)", freeTransport?.label)

        assertEquals(
            "Main Vadodara mein \nrehti",
            GradioSseUtils.extractCumulativeText("""["Main Vadodara mein \nrehti", null]"""),
        )
        assertEquals("rehti", GradioSseUtils.computeDelta("Main ", "Main rehti"))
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

    @Test
    fun directPhoneCommandMatchingAndActionTagParsingWork() {
        val ytHindi = PhoneActionProtocol.matchDirectCommand("YouTube pe Kesariya song play karo")
        assertEquals("play_youtube", ytHindi?.tool)
        assertEquals("Kesariya", ytHindi?.args?.get("query"))

        val ytEnglish = PhoneActionProtocol.matchDirectCommand("play Believer on YouTube without asking")
        assertEquals("play_youtube", ytEnglish?.tool)
        assertEquals("Believer", ytEnglish?.args?.get("query"))

        val openInsta = PhoneActionProtocol.matchDirectCommand("Instagram open karo")
        assertEquals("open_app", openInsta?.tool)
        assertEquals("Instagram", openInsta?.args?.get("app"))

        val closeApp = PhoneActionProtocol.matchDirectCommand("close Instagram app")
        assertEquals("close_app", closeApp?.tool)
        assertEquals("Instagram", closeApp?.args?.get("app"))

        val lockCmd = PhoneActionProtocol.matchDirectCommand("phone lock karo")
        assertEquals("lock_device", lockCmd?.tool)

        val tapCmd = PhoneActionProtocol.matchDirectCommand("Subscribe pe touch karo")
        assertEquals("tap_text", tapCmd?.tool)
        assertEquals("Subscribe", tapCmd?.args?.get("text"))

        val typeSend = PhoneActionProtocol.matchDirectCommand("type Good morning and send")
        assertEquals("type_text", typeSend?.tool)
        assertEquals("Good morning", typeSend?.args?.get("text"))
        assertEquals("true", typeSend?.args?.get("submit"))

        // Conversational questions about Reet / Reetu / Reetly must NEVER be hijacked as device commands.
        assertNull(PhoneActionProtocol.matchDirectCommand("Reet ka birthday kab hai?"))
        assertNull(PhoneActionProtocol.matchDirectCommand("Reet kaha rehti hai batao"))
        assertNull(PhoneActionProtocol.matchDirectCommand("Reetu mujhe kitna pyar karti hai?"))
        assertNull(PhoneActionProtocol.matchDirectCommand("Reetly kaha rehti hai batao"))

        val dndCmd = PhoneActionProtocol.matchDirectCommand("dnd on")
        assertEquals("set_dnd", dndCmd?.tool)
        assertEquals("true", dndCmd?.args?.get("enabled"))

        val rawReply = "Theek hai, abhi play kar rahi hoon! " +
            "[[REET_ACTION: {\"tool\": \"play_youtube\", \"args\": {\"query\": \"Raataan Lambiyan\", \"auto\": true}}]]" +
            "\n[[REET_MEMORY: User loves listening to Raataan Lambiyan.]]"
        val (noMem, memFacts) = MemoryEngine.extractAiMemoryTags(rawReply)
        assertEquals(listOf("User loves listening to Raataan Lambiyan."), memFacts)
        val (cleanVisible, actions) = PhoneActionProtocol.extractActionTags(noMem)
        assertEquals("Theek hai, abhi play kar rahi hoon!", cleanVisible)
        assertEquals(1, actions.size)
        assertEquals("play_youtube", actions[0].tool)
        assertEquals("Raataan Lambiyan", actions[0].args["query"])

        // Ensure single-bracket, bare [REET MEMORY], and partial tags never leak into visible chat.
        val noisyReply = "Main yahi hoon! [REET_ACTION: {\"tool\": \"device_status\"}]\n" +
            "[REET MEMORY: User called her Reetu]\n[REET MEMORY]"
        assertEquals("Main yahi hoon!", PhoneActionProtocol.stripControlTagsForDisplay(noisyReply))
        assertEquals(1, PhoneActionProtocol.extractActionTags(noisyReply).second.size)

        assertEquals(
            "Opening now...",
            PhoneActionProtocol.stripControlTagsForDisplay("Opening now...\n[[REET_ACTION: {\"tool\":"),
        )
        assertEquals(
            "Hello",
            PhoneActionProtocol.stripControlTagsForDisplay("Hello\n[REET MEMORY: "),
        )
    }

    @Test
    fun memoryEngineDefaultsAndFirebaseConfigParserWork() {
        assertTrue(MemoryEngine.DEFAULT_REET_FACTS.isEmpty())

        val extracted = MemoryEngine.extractMemories("Yaad rakhna mujhe cold coffee bahut pasand hai")
        assertTrue(extracted.any { it.first.contains("cold coffee") })
        assertTrue(MemoryEngine.extractMemories("Reetly ko panipuri pasand hai").isEmpty())
        assertTrue(MemoryEngine.extractMemories("Meri girlfriend ko coffee pasand hai").isEmpty())
        assertTrue(MemoryEngine.extractMemories("Reet ka birthday kab hai?").isEmpty())

        val items = listOf(
            MemoryItem(id = 1L, docId = "m1", fact = "Likes coffee", category = "preference", keywords = "coffee"),
            MemoryItem(id = 2L, docId = "m2", fact = "Office starts at 10 AM", category = "routine", keywords = "office 10"),
        )
        val retrieved = MemoryEngine.retrieveRelevant("coffee", items, limit = 5)
        assertEquals(2, retrieved.size)
        assertEquals("m1", retrieved.first().docId)

        val parsed = FirebaseConfigParser.parseJson(
            """
            {
              "project_info": { "project_id": "reet-cloud-123", "firebase_url": "https://reet-cloud-123-default-rtdb.firebaseio.com" },
              "client": [{ "client_info": { "mobilesdk_app_id": "1:123:android:abc" }, "api_key": [{ "current_key": "AIzaTestKey123" }] }]
            }
            """.trimIndent(),
        )
        assertEquals("reet-cloud-123", parsed?.projectId)
        assertEquals("1:123:android:abc", parsed?.appId)
        assertEquals("AIzaTestKey123", parsed?.apiKey)
        assertEquals("https://reet-cloud-123-default-rtdb.firebaseio.com", parsed?.databaseUrl)
        assertNull(FirebaseConfigParser.parseJson("{}"))
    }

    @Test
    fun neuralTtsUtilsCleansTextAndParsesGradioAudioUrl() {
        val cleaned = NeuralTtsUtils.prepareSpeechText(
            "Theek hai **User**, [link](https://example.com)!\n\n**Phone Actions**\n- ✓ `open_app`: Opened\n\n_Saved to memory: X_",
        )
        assertEquals("Theek hai User, link!", cleaned)

        val sse = """event: complete
data: [{"url": "https://innoai-edge-tts-text-to-speech.hf.space/gradio_api/file=/tmp/test.mp3", "size": null}]"""
        assertEquals(
            "https://innoai-edge-tts-text-to-speech.hf.space/gradio_api/file=/tmp/test.mp3",
            NeuralTtsUtils.extractGradioFileUrl(sse),
        )
        assertEquals(20, NeuralTtsUtils.ratePercentFromSpeed(1.2f))
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.any { it.first.contains("SwaraNeural") })
        assertTrue(NeuralTtsUtils.ELEVENLABS_FEMALE_VOICES.any { it.first == "cjdvj1xfq4kI74qe4wz1" })
    }

    @Test
    fun ttsProviderMigrationRemovesDeviceTtsAndKeepsFreeFemaleDefaults() {
        assertFalse("Android Device TTS must be removed", TtsProviderType.entries.any { it.name == "DEVICE" })
        assertEquals(TtsProviderType.EDGE_FREE, TtsProviderType.fromStored("DEVICE"))
        assertEquals(TtsProviderType.EDGE_FREE, TtsProviderType.fromStored(null))
        assertEquals(TtsProviderType.EDGE_FREE, TtsProviderType.fromStored("garbage"))
        assertEquals(TtsProviderType.ELEVENLABS, TtsProviderType.fromStored("ELEVENLABS"))
        assertEquals(TtsProviderType.EDGE_FREE, AppSettings().ttsProvider)
        assertEquals("hi-IN-SwaraNeural - hi-IN (Female)", AppSettings().edgeVoice)

        assertEquals(3, NeuralTtsUtils.EDGE_FEMALE_VOICES.size)
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.all { it.first.contains("(Female)") })
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.all { it.second.contains("Girl") || it.second.contains("Free") })
        assertTrue(NeuralTtsUtils.elevenLabsVoiceLabel("").contains("Nehal"))
        assertEquals("Swara", NeuralTtsUtils.edgeVoiceLabel("").substringBefore(" ·"))
        assertEquals(
            "custom-voice-id",
            NeuralTtsUtils.elevenLabsVoiceLabel("custom-voice-id"),
        )
    }
}

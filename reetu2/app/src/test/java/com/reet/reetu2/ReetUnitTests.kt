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
import com.reet.reetu2.audio.CoreAudioAnalysis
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
import com.reet.reetu2.ui.hud.CoreParticleGeometry
import com.reet.reetu2.ui.hud.CoreQualityGovernor
import com.reet.reetu2.ui.hud.CoreQualityTier
import com.reet.reetu2.ui.hud.CoreReactionModel
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ParticleCoreGeometryFactory
import com.reet.reetu2.util.FileIngest
import com.reet.reetu2.util.TimeUtils
import com.reet.reetu2.voice.NeuralTtsUtils
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sqrt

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
        assertEquals("free::openai-fast", ModelCatalog.DEFAULT_FREE_MODEL_KEY)
        assertEquals(ModelCatalog.DEFAULT_FREE_MODEL_KEY, AppSettings().activeModelKey)
        assertTrue(ProviderRepository.defaults().any { it.id == "free" && it.type == ProviderType.FREE && it.model == "openai-fast" })
        val defaultModels = ProviderRepository.defaults().flatMap { ModelCatalog.modelsFor(it) }
        assertEquals("Free AI Fast · Free Default", ModelCatalog.resolveActive(defaultModels, AppSettings().activeModelKey)?.label)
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
    fun freeLlmApiDefaultPresetCatalogAndLocalTransport() {
        val config = ProviderRepository.defaults()
            .firstOrNull { it.id == ModelCatalog.DEFAULT_FREELLMAPI_PROVIDER_ID }
        assertTrue(config != null)
        assertEquals(ProviderType.FREELLMAPI, config!!.type)
        assertEquals("FreeLLMAPI (Local)", config.label)
        assertEquals(ModelCatalog.FREELLMAPI_LOCAL_BASE_URL, config.baseUrl)
        assertEquals("http://127.0.0.1:3001/v1", config.baseUrl)
        assertEquals("auto", config.model)
        assertTrue(config.enabled)
        assertTrue(ProviderType.FREELLMAPI.requiresKey)
        assertTrue(ProviderType.FREELLMAPI.label.contains("FreeLLMAPI"))
        assertEquals("freellmapi::auto", ModelCatalog.DEFAULT_FREELLMAPI_MODEL_KEY)

        val models = ModelCatalog.modelsFor(config)
        val ids = models.map { it.id }
        assertTrue(
            ids.containsAll(
                listOf("auto", "auto:fast", "auto:smart", "auto:cheap", "auto:reliable", "auto:balanced"),
            ),
        )
        assertTrue(models.all { it.supportsToolCalling && it.supportsStreaming && !it.supportsImages })
        assertEquals(
            "freellmapi::auto:fast",
            ModelCatalog.findModel(listOf(config), "freellmapi::auto:fast")?.key,
        )
        assertEquals("auto:smart", ModelCatalog.splitKey("freellmapi::auto:smart")?.second)

        val transport = ProviderFactory.create(config, "freellmapi-test-key", ProxyConfig())
        assertTrue(transport is OpenAiCompatibleProvider)
        assertEquals("FreeLLMAPI (Local)", transport?.label)
        assertEquals(
            "http://127.0.0.1:3001/v1/chat/completions",
            OpenAiCompatibleProvider.completionsUrl(config.baseUrl),
        )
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
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.any { it.first.contains("en-US-AriaNeural") && it.second.contains("Female") })
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.any { it.first.contains("en-US-JennyNeural") && it.second.contains("Professional") })
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.any { it.first.contains("en-GB-HollieNeural") })
        assertTrue(NeuralTtsUtils.ELEVENLABS_FEMALE_VOICES.any { it.first == "cjdvj1xfq4kI74qe4wz1" })
    }

    @Test
    fun ttsProviderMigrationRemovesDeviceTtsAndKeepsFreeFemaleDefaults() {
        assertFalse("Android Device TTS must be removed", TtsProviderType.entries.any { it.name == "DEVICE" })
        assertEquals(TtsProviderType.EDGE_FREE, TtsProviderType.fromStored("DEVICE"))
        assertEquals(TtsProviderType.EDGE_FREE, TtsProviderType.fromStored(null))
        assertEquals(TtsProviderType.EDGE_FREE, TtsProviderType.fromStored("garbage"))
        assertEquals(TtsProviderType.ELEVENLABS, TtsProviderType.fromStored("ELEVENLABS"))
        assertEquals(TtsProviderType.FISH_AUDIO, TtsProviderType.fromStored("FISH_AUDIO"))
        assertEquals(TtsProviderType.EDGE_FREE, AppSettings().ttsProvider)
        assertEquals("hi-IN-SwaraNeural - hi-IN (Female)", AppSettings().edgeVoice)
        assertEquals(1.0f, AppSettings().voicePitch, 0.001f)
        assertEquals("933563129e564b19a115bedd57b7406a", AppSettings().fishAudioReferenceId)
        assertEquals("s3-pro-free", AppSettings().fishAudioModel)

        assertEquals(6, NeuralTtsUtils.EDGE_FEMALE_VOICES.size)
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.all { it.first.contains("(Female)") })
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.all { it.second.contains("Female") && it.second.contains("Free") })
        assertTrue(NeuralTtsUtils.EDGE_FEMALE_VOICES.first().second.contains("Professional"))
        assertTrue(NeuralTtsUtils.elevenLabsVoiceLabel("").contains("Nehal"))
        assertEquals("Swara", NeuralTtsUtils.edgeVoiceLabel("").substringBefore(" ·"))
        assertEquals(
            "custom-voice-id",
            NeuralTtsUtils.elevenLabsVoiceLabel("custom-voice-id"),
        )
    }

    @Test
    fun fishAudioRequestAndFallbackHelpersAreHonest() {
        assertEquals("https://api.fish.audio/v1/tts", NeuralTtsUtils.FISH_AUDIO_ENDPOINT)
        assertEquals("s3-pro-free", NeuralTtsUtils.fishAudioModelOrDefault("  "))
        assertEquals("custom-model", NeuralTtsUtils.fishAudioModelOrDefault(" custom-model "))
        assertEquals("933563129e564b19a115bedd57b7406a", NeuralTtsUtils.fishAudioReferenceOrDefault(""))
        assertEquals("ref-123", NeuralTtsUtils.fishAudioReferenceOrDefault(" ref-123 "))

        assertEquals(
            "{\"text\":\"Namaste \\\"Reetu\\\"\\nline\",\"reference_id\":\"ref-123\",\"format\":\"mp3\"}",
            NeuralTtsUtils.fishAudioPayload("Namaste \"Reetu\"\nline", "ref-123"),
        )
        assertTrue(
            NeuralTtsUtils.fishAudioPayload("hi", "").contains("\"reference_id\":\"933563129e564b19a115bedd57b7406a\""),
        )

        val headers = NeuralTtsUtils.fishAudioHeaders(" fish_key_test ", "")
        assertEquals("Bearer fish_key_test", headers["Authorization"])
        assertEquals("application/json", headers["Content-Type"])
        assertEquals("audio/mpeg", headers["Accept"])
        assertEquals("s3-pro-free", headers["model"])
        assertEquals("fish-s2", NeuralTtsUtils.fishAudioHeaders("k", "fish-s2")["model"])

        assertTrue(NeuralTtsUtils.looksLikeMp3("audio/mpeg", "ID3audio".toByteArray()))
        assertTrue(NeuralTtsUtils.looksLikeMp3(null, byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte())))
        assertFalse(NeuralTtsUtils.looksLikeMp3("application/json", "{\"message\":\"bad\"}".toByteArray()))
        assertFalse(NeuralTtsUtils.looksLikeMp3(null, ByteArray(0)))

        assertEquals(
            emptyList<TtsProviderType>(),
            NeuralTtsUtils.fallbackProviders(TtsProviderType.ELEVENLABS, hasElevenLabsKey = true),
        )
        assertEquals(
            listOf(TtsProviderType.ELEVENLABS),
            NeuralTtsUtils.fallbackProviders(TtsProviderType.EDGE_FREE, hasElevenLabsKey = true),
        )
        assertEquals(
            emptyList<TtsProviderType>(),
            NeuralTtsUtils.fallbackProviders(TtsProviderType.EDGE_FREE, hasElevenLabsKey = false),
        )
        assertEquals(
            listOf(TtsProviderType.EDGE_FREE, TtsProviderType.ELEVENLABS),
            NeuralTtsUtils.fallbackProviders(TtsProviderType.FISH_AUDIO, hasElevenLabsKey = true),
        )
        assertEquals(
            listOf(TtsProviderType.EDGE_FREE),
            NeuralTtsUtils.fallbackProviders(TtsProviderType.FISH_AUDIO, hasElevenLabsKey = false),
        )

        assertEquals(
            "Add your Fish Audio API key in Settings → Voice, or switch to Free Pro Female Voice.",
            NeuralTtsUtils.friendlyTtsError(
                IllegalStateException("Add your Fish Audio API key in Settings → Voice, or switch to Free Pro Female Voice."),
            ),
        )
        assertTrue(
            NeuralTtsUtils.friendlyTtsError(IllegalStateException("Fish Audio returned HTTP 503."))
                .contains("Fish Audio"),
        )
        assertTrue(
            NeuralTtsUtils.friendlyTtsError(IllegalStateException("Fish Audio returned HTTP 503. | Free Pro Female Voice HTTP 502"))
                .contains("Voice audio nahi mila"),
        )
        assertTrue(
            NeuralTtsUtils.friendlyTtsError(IllegalStateException("Free Girl Voice returned no audio URL."))
                .contains("Free Pro Female Voice"),
        )
    }

    @Test
    fun audioAnalysisNormalizesWaveformAndBands() {
        assertEquals(0f, CoreAudioAnalysis.rmsFromWaveform(null), 0.0001f)
        assertEquals(0f, CoreAudioAnalysis.rmsFromWaveform(ByteArray(0)), 0.0001f)
        val silence = ByteArray(64) { 128.toByte() }
        assertEquals(0f, CoreAudioAnalysis.rmsFromWaveform(silence), 0.0001f)
        val fullScale = ByteArray(64) { i -> if (i % 2 == 0) 0.toByte() else 255.toByte() }
        val fullRms = CoreAudioAnalysis.rmsFromWaveform(fullScale)
        assertTrue(fullRms in 0.9f..1f)
        val loud = ByteArray(128) { 200.toByte() }
        assertEquals(0.98f, CoreAudioAnalysis.rmsFromWaveform(loud), 0.03f)

        val fft = ByteArray(512)
        for (i in 1..5) fft[i] = 200.toByte()
        for (i in 6..40) fft[i] = 120.toByte()
        for (i in 42..160) fft[i] = 60.toByte()
        val bands = CoreAudioAnalysis.bandsFromFft(fft, waveform = null, sampleRate = 44100)
        assertTrue(bands.amplitude in 0.4f..1f)
        assertTrue(bands.bass > bands.mid)
        assertTrue(bands.mid > bands.treble)
        assertTrue(bands.treble > 0f)
        val withWave = CoreAudioAnalysis.bandsFromFft(fft, waveform = loud, sampleRate = 44100)
        assertEquals(0.98f, withWave.amplitude, 0.03f)
        assertEquals(bands.bass, withWave.bass, 0.0001f)
        val emptyFft = CoreAudioAnalysis.bandsFromFft(null, waveform = loud, sampleRate = 44100)
        assertEquals(withWave.amplitude, emptyFft.amplitude, 0.0001f)
        assertEquals(0f, emptyFft.bass, 0.0001f)

        val fromRms = CoreAudioAnalysis.bandsFromRms(1.4f)
        assertEquals(1f, fromRms.amplitude, 0.0001f)
        assertEquals(0.65f, fromRms.bass, 0.0001f)
        assertEquals(0.85f, fromRms.mid, 0.0001f)
        assertEquals(0.35f, fromRms.treble, 0.0001f)
        assertEquals(0f, CoreAudioAnalysis.bandsFromRms(-0.5f).amplitude, 0.0001f)

        var minSynth = 1f
        var maxSynth = 0f
        for (step in 0..200) {
            val s = CoreAudioAnalysis.syntheticSpeechBands(step * 0.037f)
            listOf(s.amplitude, s.bass, s.mid, s.treble).forEach { v ->
                assertTrue(v in 0f..1f)
            }
            minSynth = minOf(minSynth, s.amplitude)
            maxSynth = maxOf(maxSynth, s.amplitude)
        }
        assertTrue(minSynth > 0.25f)
        assertTrue(maxSynth - minSynth > 0.1f)
    }

    @Test
    fun coreReactionModelSmoothsAttackAndDecayWithoutJumps() {
        val model = CoreReactionModel()
        val staticIdle = model.settleStatic(OrbState.IDLE)
        assertEquals(0f, staticIdle.amplitude, 0.0001f)
        assertEquals(CoreReactionModel.IDLE_ENERGY, staticIdle.energy, 0.0001f)
        assertEquals(CoreReactionModel.IDLE_SPEED, staticIdle.rotationSpeed, 0.0001f)
        assertEquals(staticIdle, model.settleStatic(OrbState.IDLE))

        var frame = model.step(1f / 60f, OrbState.IDLE, timeSec = 0f)
        val idleEnergy = frame.energy
        val idleSpeed = frame.rotationSpeed
        for (i in 0 until 120) {
            frame = model.step(1f / 60f, OrbState.IDLE, timeSec = i / 60f)
            assertTrue(frame.energy.isFinite() && frame.rotationSpeed.isFinite())
            assertTrue(frame.energy in 0.18f..1.35f)
            assertTrue(frame.rotationSpeed in 0.24f..1.60f)
        }
        assertEquals(CoreReactionModel.IDLE_ENERGY, frame.energy, 0.02f)
        assertEquals(CoreReactionModel.IDLE_SPEED, frame.rotationSpeed, 0.03f)

        var prev = frame
        var maxAmpStep = 0f
        for (i in 0 until 90) {
            frame = model.step(1f / 60f, OrbState.LISTENING, micRms = 1f, timeSec = 2f + i / 60f)
            assertTrue(frame.amplitude >= prev.amplitude - 0.001f)
            maxAmpStep = maxOf(maxAmpStep, frame.amplitude - prev.amplitude)
            assertTrue(frame.energy - prev.energy < 0.2f)
            prev = frame
        }
        assertTrue(maxAmpStep > 0f && maxAmpStep < 0.3f)
        assertTrue(frame.amplitude > 0.85f)
        assertTrue(frame.bass > 0.5f)
        assertTrue(frame.energy > idleEnergy + 0.2f)
        assertTrue(frame.rotationSpeed > idleSpeed + 0.2f)

        val live = model.step(
            dtRaw = 1f / 60f,
            state = OrbState.SPEAKING,
            liveAudio = true,
            liveAmplitude = 0.9f,
            liveBass = 0.8f,
            liveMid = 0.7f,
            liveTreble = 0.6f,
            timeSec = 4f,
        )
        assertTrue(live.amplitude > 0.85f)

        val syntheticModel = CoreReactionModel()
        syntheticModel.settleStatic(OrbState.SPEAKING)
        var synth = syntheticModel.step(1f / 60f, OrbState.SPEAKING, liveAudio = false, timeSec = 1f)
        for (i in 0 until 60) {
            synth = syntheticModel.step(1f / 60f, OrbState.SPEAKING, liveAudio = false, timeSec = 1f + i / 60f)
        }
        assertTrue(synth.amplitude > 0.25f)

        prev = model.step(1f / 60f, OrbState.IDLE, timeSec = 6f)
        for (i in 0 until 240) {
            frame = model.step(1f / 60f, OrbState.IDLE, timeSec = 6f + i / 60f)
            assertTrue(frame.amplitude <= prev.amplitude + 0.001f)
            assertTrue(frame.energy <= prev.energy + 0.001f)
            assertTrue(prev.energy - frame.energy < 0.06f)
            prev = frame
        }
        assertTrue(frame.amplitude < 0.02f)
        assertEquals(CoreReactionModel.IDLE_ENERGY, frame.energy, 0.03f)
        assertEquals(CoreReactionModel.IDLE_SPEED, frame.rotationSpeed, 0.04f)
        val thinking = model.step(1f / 60f, OrbState.THINKING, timeSec = 12f)
        assertTrue(thinking.energy > frame.energy)
        assertTrue(thinking.energy - frame.energy < 0.2f)
    }

    @Test
    fun coreQualityGovernorAdaptsToFramePacing() {
        val governor = CoreQualityGovernor(CoreQualityTier.HIGH)
        assertEquals(CoreQualityTier.HIGH, governor.tier)
        assertFalse(governor.update(0f))
        assertFalse(governor.update(0.5f))
        var changes = 0
        var frames = 0
        while (governor.tier == CoreQualityTier.HIGH && frames < 300) {
            if (governor.update(0.032f)) changes++
            frames++
        }
        assertEquals(CoreQualityTier.MEDIUM, governor.tier)
        assertEquals(1, changes)
        assertTrue(frames in 10..200)
        frames = 0
        while (governor.tier == CoreQualityTier.MEDIUM && frames < 600) {
            if (governor.update(0.032f)) changes++
            frames++
        }
        assertEquals(CoreQualityTier.LOW, governor.tier)
        assertEquals(2, changes)
        for (i in 0 until 300) {
            assertFalse(governor.update(0.032f))
        }
        assertEquals(CoreQualityTier.LOW, governor.tier)
        frames = 0
        while (governor.tier != CoreQualityTier.HIGH && frames < 1500) {
            if (governor.update(1f / 60f)) changes++
            frames++
        }
        assertEquals(CoreQualityTier.HIGH, governor.tier)
        assertEquals(4, changes)
        governor.reset(CoreQualityTier.MEDIUM)
        assertEquals(CoreQualityTier.MEDIUM, governor.tier)
        assertTrue(CoreQualityTier.LOW.particleFraction < CoreQualityTier.HIGH.particleFraction)
        assertTrue(CoreQualityTier.LOW.renderScale < CoreQualityTier.HIGH.renderScale)
        assertTrue(CoreQualityTier.LOW.bloomIterations <= CoreQualityTier.HIGH.bloomIterations)
    }

    @Test
    fun particleCoreGeometryIsDeterministicOrganicAndBounded() {
        val a = ParticleCoreGeometryFactory.generate(1200, seed = 424242L)
        val b = ParticleCoreGeometryFactory.generate(1200, seed = 424242L)
        assertArrayEquals(a.particleVertices, b.particleVertices, 0f)
        assertArrayEquals(a.linkVertices, b.linkVertices, 0f)
        assertArrayEquals(a.filamentVertices, b.filamentVertices, 0f)
        assertArrayEquals(a.shardVertices, b.shardVertices, 0f)
        assertTrue(a.linkEdgeMaxParticle.contentEquals(b.linkEdgeMaxParticle))

        assertEquals(1200, a.particleCount)
        assertEquals(1200 * CoreParticleGeometry.STRIDE_PARTICLE, a.particleVertices.size)
        assertEquals(a.linkEdgeCount * 2 * CoreParticleGeometry.STRIDE_LINE, a.linkVertices.size)
        assertEquals(a.linkEdgeCount, a.linkEdgeMaxParticle.size)
        assertEquals(0, a.filamentVertexCount % 2)
        assertTrue(a.filamentVertexCount > 0)
        assertEquals(0, a.shardVertexCount % 3)
        assertTrue(a.shardVertexCount > 0)
        assertEquals(a.filamentVertexCount * CoreParticleGeometry.STRIDE_LINE, a.filamentVertices.size)
        assertEquals(a.shardVertexCount * CoreParticleGeometry.STRIDE_SHARD, a.shardVertices.size)

        val n = a.particleCount
        val radii = FloatArray(n)
        var sumX = 0f
        var sumY = 0f
        var sumZ = 0f
        var maxRadius = 0f
        val octants = IntArray(8)
        val radialBins = IntArray(12)
        val strideP = CoreParticleGeometry.STRIDE_PARTICLE
        for (i in 0 until n) {
            val base = i * strideP
            val x = a.particleVertices[base]
            val y = a.particleVertices[base + 1]
            val z = a.particleVertices[base + 2]
            val size = a.particleVertices[base + 3]
            val phase = a.particleVertices[base + 4]
            val heat = a.particleVertices[base + 5]
            val kind = a.particleVertices[base + 6]
            assertTrue(x.isFinite() && y.isFinite() && z.isFinite())
            assertTrue(size in 0.5f..10f)
            assertTrue(phase in 0f..6.2832f)
            assertTrue(heat in 0f..1f)
            assertTrue(kind == 0f || kind == 1f || kind == 2f)
            val r = sqrt(x * x + y * y + z * z)
            radii[i] = r
            maxRadius = maxOf(maxRadius, r)
            assertTrue(r <= 1.1801f)
            sumX += x
            sumY += y
            sumZ += z
            val oct = (if (x >= 0f) 1 else 0) or (if (y >= 0f) 2 else 0) or (if (z >= 0f) 4 else 0)
            octants[oct]++
            radialBins[(r / 0.1f).toInt().coerceIn(0, 11)]++
        }
        assertTrue(maxRadius > 0.9f)
        val meanR = radii.sum() / n
        var varR = 0f
        for (r in radii) varR += (r - meanR) * (r - meanR)
        val stdR = sqrt(varR / n)
        assertTrue(stdR > 0.14f)
        assertTrue((radialBins.maxOrNull() ?: 0) < n * 0.35f)
        assertTrue(radialBins.count { it > 0 } >= 8)
        val minOct = octants.minOrNull() ?: 0
        val maxOct = octants.maxOrNull() ?: 0
        assertTrue(minOct > 0)
        assertTrue(maxOct > minOct * 1.15f)
        val centroid = sqrt(sumX * sumX + sumY * sumY + sumZ * sumZ) / n
        assertTrue(centroid > 0.015f)
    }

    @Test
    fun particleCoreGeometrySupportsThousandsAndAdaptivePrefixes() {
        val geometry = ParticleCoreGeometryFactory.shared
        assertTrue(geometry.particleCount >= 3000)
        assertTrue(geometry.linkEdgeCount > geometry.particleCount / 3)
        var last = -1
        for (j in geometry.linkEdgeMaxParticle) {
            assertTrue(j in 1 until geometry.particleCount)
            assertTrue(j >= last)
            last = j
        }
        for (drawParticles in intArrayOf(0, 1, 100, geometry.particleCount / 2, geometry.particleCount)) {
            val expectedEdges = geometry.linkEdgeMaxParticle.count { it < drawParticles }
            assertEquals(expectedEdges * 2, geometry.linkVertexCountFor(drawParticles, 1f))
            assertEquals((expectedEdges * 0.6f).toInt() * 2, geometry.linkVertexCountFor(drawParticles, 0.6f))
            assertEquals(drawParticles.coerceIn(0, geometry.particleCount), geometry.particleVertexCount(drawParticles))
        }
        assertEquals(geometry.linkEdgeCount * 2, geometry.linkVertexCountFor(geometry.particleCount * 2, 1f))
        assertEquals(0, geometry.linkVertexCountFor(0, 1f))
        val f = geometry.filamentVertexCount
        assertEquals(f, geometry.filamentVertexCountFor(1f))
        assertEquals(((f * 0.55f).toInt() / 2) * 2, geometry.filamentVertexCountFor(0.55f))
        val s = geometry.shardVertexCount
        assertEquals(s, geometry.shardVertexCountFor(1f))
        assertEquals((((s * 0.7f).toInt()) / 3) * 3, geometry.shardVertexCountFor(0.7f))
        assertTrue(CoreQualityTier.LOW.particleFraction * geometry.particleCount > 2000f)
    }

}

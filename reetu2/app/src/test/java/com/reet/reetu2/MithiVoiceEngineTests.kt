package com.reet.reetu2

import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.audio.CoreAudioAnalysis
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.voice.MithiDepthAndDecoder
import com.reet.reetu2.voice.MithiOnnxEngine
import com.reet.reetu2.voice.MithiPiece
import com.reet.reetu2.voice.MithiTextProcessor
import com.reet.reetu2.voice.MithiVoiceCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * Verifies the unified Mithi v1 Edge voice architecture on real model assets,
 * including per-agent female/male isolation, multilingual synthesis across Hindi,
 * Gujarati, and English via ONNX Runtime, streaming interruption, and latency reporting.
 */
class MithiVoiceEngineTests {

    private fun resolveAssetsDir(): File {
        val candidates = listOf(
            File("src/main/assets/mithi"),
            File("app/src/main/assets/mithi"),
            File("reetu2/app/src/main/assets/mithi"),
        )
        return candidates.firstOrNull { File(it, "mithi.json").isFile }
            ?: error("Could not locate Mithi assets directory from ${File("").absolutePath}")
    }

    private fun decompressAssetsToTemp(assetsDir: File): Pair<File, Long> {
        val tmp = kotlin.io.path.createTempDirectory("mithi-jvm-test").toFile()
        tmp.deleteOnExit()
        var compressedBytes = 0L
        val gzPairs = listOf(
            "bert.onnx.mgz" to "bert.onnx",
            "decoder.onnx.mgz" to "decoder.onnx",
            "reader.onnx.mgz" to "reader.onnx",
            "writer_kv.onnx.mgz" to "writer_kv.onnx",
            "writer_mem.onnx.mgz" to "writer_mem.onnx",
            "depth.bin.mgz" to "depth.bin",
            "spiece.model.mgz" to "spiece.model",
            "old2new.npy.mgz" to "old2new.npy",
        )
        for ((srcName, dstName) in gzPairs) {
            val src = File(assetsDir, srcName)
            assertTrue("Missing $srcName", src.isFile && src.length() > 0L)
            compressedBytes += src.length()
            GZIPInputStream(src.inputStream().buffered()).use { gz ->
                File(tmp, dstName).outputStream().buffered().use { out ->
                    gz.copyTo(out)
                }
            }
        }
        for (plain in listOf("depth.json", "mithi.json", "voices.json")) {
            val src = File(assetsDir, plain)
            assertTrue("Missing $plain", src.isFile)
            compressedBytes += src.length()
            src.copyTo(File(tmp, plain), overwrite = true)
        }
        for (extra in listOf("espeak-ng-data.zip", "us_gold.json.mgz", "us_silver.json.mgz")) {
            val f = File(assetsDir, extra)
            assertTrue("Missing frontend asset $extra", f.isFile)
            compressedBytes += f.length()
        }
        return tmp to compressedBytes
    }

    @Test
    fun catalogStrictlyIsolatesFemaleAndMaleVoicesPerAgent() {
        assertEquals(5, MithiVoiceCatalog.FEMALE_VOICES.size)
        assertEquals(5, MithiVoiceCatalog.MALE_VOICES.size)
        assertEquals(11, MithiVoiceCatalog.SUPPORTED_LANGUAGES.size)

        // REET AI never accepts a male voice.
        assertEquals("charvi", MithiVoiceCatalog.enforceVoiceForAgent(AgentId.REET, "satvik").id)
        assertEquals("ahana", MithiVoiceCatalog.enforceVoiceForAgent(AgentId.REET, "ahana").id)
        assertEquals("charvi", MithiVoiceCatalog.enforceVoiceForAgent(AgentId.REET, "en-IN-NeerjaExpressiveNeural").id)

        // JARVIS AI never accepts a female voice.
        assertEquals("satvik", MithiVoiceCatalog.enforceVoiceForAgent(AgentId.JARVIS, "charvi").id)
        assertEquals("anirban", MithiVoiceCatalog.enforceVoiceForAgent(AgentId.JARVIS, "anirban").id)
        assertEquals("satvik", MithiVoiceCatalog.enforceVoiceForAgent(AgentId.JARVIS, "en-IN-PrabhatNeural").id)

        // Switching agents swaps personality voices cleanly without cross-leak.
        val reetSettings = AgentConfigPolicy.switchAgent(AppSettings(), AgentId.REET)
        val jarvisSettings = AgentConfigPolicy.switchAgent(reetSettings, AgentId.JARVIS)
        assertEquals("charvi", reetSettings.mithiVoiceId)
        assertEquals("satvik", jarvisSettings.mithiVoiceId)
        assertNotEquals(reetSettings.mithiVoiceId, jarvisSettings.mithiVoiceId)

        // Language resolution auto-detects Devanagari / Gujarati / English cleanly,
        // while keeping selected Indic language for Romanized Hinglish/Gujlish text.
        assertEquals("hi", MithiVoiceCatalog.resolveLanguageCode("en-IN", "नमस्ते मैं रीत हूँ"))
        assertEquals("gu", MithiVoiceCatalog.resolveLanguageCode("en-IN", "નમસ્તે કેમ છો"))
        assertEquals("hi", MithiVoiceCatalog.resolveLanguageCode("hi-IN", "Aaj mausam achha hai."))
        assertEquals("en", MithiVoiceCatalog.resolveLanguageCode("en-IN", "Jarvis online."))
    }

    @Test
    fun textProcessorAndProsodyDecoderBehaveAccurately() {
        val cleaned = MithiTextProcessor.prepareSpeechText(
            "Hello **friend**, check [this](https://example.com)!\n\n**Phone Actions**\n- ✓ `open_app`",
        )
        assertEquals("Hello friend, check this!", cleaned)

        val assetsDir = resolveAssetsDir()
        val meta = MithiDepthAndDecoder.MithiMeta.fromJson(File(assetsDir, "mithi.json").readText())
        assertEquals(24_000, meta.sampleRate)
        assertEquals(11, meta.languages.size)
        assertEquals(10, meta.voices.size)
    }

    @Test
    fun realOnnxEngineSynthesizesFemaleAndMaleVoicesWithMeasuredLatency() {
        val assetsDir = resolveAssetsDir()
        val (modelDir, compressedBundleBytes) = decompressAssetsToTemp(assetsDir)
        var uncompressedBytes = 0L
        modelDir.listFiles()?.forEach { f -> if (f.isFile) uncompressedBytes += f.length() }

        println(
            "MITHI_BENCH bundle_compressed_bytes=$compressedBundleBytes " +
                "onnx_uncompressed_bytes=$uncompressedBytes",
        )

        val pieces = listOf(
            "hi" to MithiPiece(
                text = "नमस्ते, मैं रीत हूँ।",
                norm = "नमस्ते, मैं रीत हूँ।",
                ps = "nəmˈʌsteː, mɛ̃ ɾˈiːt hũ.",
                ids = longArrayOf(0, 56, 83, 55, 156, 138, 61, 62, 47, 158, 3, 16, 55, 86, 17, 16, 125, 156, 51, 158, 62, 16, 50, 63, 17, 4, 0),
                words = listOf("नमस्ते,", "मैं", "रीत", "हूँ."),
                tokWord = intArrayOf(-1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, 1, 1, 1, -1, 2, 2, 2, 2, 2, -1, 3, 3, 3, 3, -1),
                nGroups = 4,
                bertIds = longArrayOf(2, 22659, 93599, 12, 558, 72537, 3343, 9, 3),
                owner = intArrayOf(-1, 0, 0, 0, 1, 2, 3, 3, -1),
            ),
            "gu" to MithiPiece(
                text = "નમસ્તે, કેમ છો?",
                norm = "નમસ્તે, કેમ છો?",
                ps = "nəmˈʌsteː, kˈeːm cʰˈoː?",
                ids = longArrayOf(0, 56, 83, 55, 156, 138, 61, 62, 47, 158, 3, 16, 53, 156, 47, 158, 55, 16, 45, 162, 156, 57, 158, 6, 0),
                words = listOf("નમસ્તે,", "કેમ", "છો?"),
                tokWord = intArrayOf(-1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, 1, 1, 1, 1, 1, -1, 2, 2, 2, 2, 2, 2, -1),
                nGroups = 3,
                bertIds = longArrayOf(2, 441, 28024, 12025, 12, 4507, 500, 266, 3),
                owner = intArrayOf(-1, 0, 0, 0, 0, 1, 2, 2, -1),
            ),
            "en" to MithiPiece(
                text = "Jarvis online and ready.",
                norm = "Jarvis online and ready.",
                ps = "ʤˈɑɹvɪs ˌɑnlˈIn ænd ɹˈɛdi.",
                ids = longArrayOf(0, 82, 156, 69, 123, 64, 102, 61, 16, 157, 69, 56, 54, 156, 25, 56, 16, 72, 56, 46, 16, 123, 156, 86, 46, 51, 4, 0),
                words = listOf("Jarvis", "online", "and", "ready."),
                tokWord = intArrayOf(-1, 0, 0, 0, 0, 0, 0, 0, -1, 1, 1, 1, 1, 1, 1, 1, -1, 2, 2, 2, -1, 3, 3, 3, 3, 3, 3, -1),
                nGroups = 4,
                bertIds = longArrayOf(2, 8, 34640, 34728, 4677, 24, 7662, 9, 3),
                owner = intArrayOf(-1, 0, 0, 0, 1, 2, 3, 3, -1),
            ),
        )

        val loadStart = System.nanoTime()
        MithiOnnxEngine.load(modelDir).use { engine ->
            val loadMs = (System.nanoTime() - loadStart) / 1_000_000L
            println("MITHI_BENCH engine_load_ms=$loadMs")

            // Warm-up run + timed synthesis across female (charvi -> REET) & male (satvik -> JARVIS)
            val reetChunks = ArrayList<FloatArray>()
            val warmupLatency = engine.synthesizePieceStreaming(
                piece = pieces[0].second,
                lang = "hi",
                voiceId = "charvi",
                pitchShiftSemitones = MithiVoiceCatalog.pitchShiftSemitones(1.03f),
            ) { reetChunks.add(it) }
            assertTrue("Warmup synthesis produced empty audio", reetChunks.sumOf { it.size } > 12_000)

            for ((lang, piece) in pieces) {
                for ((voiceId, pitch) in listOf("charvi" to 1.03f, "satvik" to 0.97f)) {
                    val pcmParts = ArrayList<FloatArray>()
                    val lat = engine.synthesizePieceStreaming(
                        piece = piece,
                        lang = lang,
                        voiceId = voiceId,
                        pitchShiftSemitones = MithiVoiceCatalog.pitchShiftSemitones(pitch),
                    ) { pcmParts.add(it) }

                    val totalSamples = pcmParts.sumOf { it.size }
                    assertTrue("Expected audible waveform for $lang/$voiceId", totalSamples > 8_000)
                    val merged = FloatArray(totalSamples)
                    var pos = 0
                    for (c in pcmParts) {
                        System.arraycopy(c, 0, merged, pos, c.size)
                        pos += c.size
                    }
                    val bands = CoreAudioAnalysis.bandsFromPcmFloat(merged, sampleRate = 24_000)
                    assertTrue("Synthesized audio RMS too low for $lang/$voiceId: ${bands.amplitude}", bands.amplitude > 0.04f)
                    println(
                        "MITHI_BENCH lang=$lang voice=$voiceId first_audio_ms=${lat.firstAudioMs} " +
                            "total_ms=${lat.totalSynthesisMs} audio_ms=${lat.audioDurationMs} " +
                            "chunks=${lat.chunksEmitted} rms=${bands.amplitude} warmup_first=${warmupLatency.firstAudioMs}",
                    )
                }
            }

            // Verify fast barge-in interruption stops streaming early cleanly.
            var emitted = 0
            engine.synthesizePieceStreaming(
                piece = pieces[2].second,
                lang = "en",
                voiceId = "satvik",
                shouldStop = { emitted >= 1 },
            ) { emitted++ }
            assertTrue("Expected streaming stop after first chunk, emitted=$emitted", emitted <= 1)
        }
    }
}

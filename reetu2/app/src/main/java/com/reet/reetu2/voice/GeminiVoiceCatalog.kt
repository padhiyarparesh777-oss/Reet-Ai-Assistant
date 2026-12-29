package com.reet.reetu2.voice

import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings

/**
 * Verified catalog of live WebSocket (`BidiGenerateContent`) and TTS models + gender-isolated
 * prebuilt voices for REET AI (female) and JARVIS AI (male).
 *
 * Every model ID and voice name listed here was verified against Google's Gemini API
 * (`2026-12-29`): Live models produced native audio over WebSocket, TTS models returned WAV/PCM
 * audio from `/v1beta/interactions`, and each voice was confirmed with a Live or TTS request.
 * Other prebuilt voices that hit quota/unavailable responses during verification are omitted.
 */
object GeminiVoiceCatalog {

    const val DEFAULT_LIVE_MODEL_ID = "gemini-4-live"
    const val DEFAULT_TTS_MODEL_ID = "gemini-3.8-flash-tts"
    const val DEFAULT_REET_VOICE = "Aoede"
    const val DEFAULT_JARVIS_VOICE = "Charon"
    const val INPUT_SAMPLE_RATE = 16_000
    const val OUTPUT_SAMPLE_RATE = 24_000

    enum class VoiceGender { FEMALE, MALE }

    data class LiveModelSpec(
        val id: String,
        val displayName: String,
        val description: String,
        val requiresThinkingLevel: Boolean = false,
        /** Gemini Live `v1beta` only supports NON_BLOCKING function declarations on some models. */
        val supportsAsyncTools: Boolean = true,
    )

    data class TtsModelSpec(
        val id: String,
        val displayName: String,
        val description: String,
    )

    data class GeminiVoiceSpec(
        val name: String,
        val gender: VoiceGender,
        val description: String,
    ) {
        val dropdownLabel: String
            get() = "$name · $description"
    }

    val LIVE_MODELS: List<LiveModelSpec> = listOf(
        LiveModelSpec(
            id = "gemini-4-live",
            displayName = "Gemini 4 Live",
            description = "Default ultra-low-latency 4th-gen native audio live model",
        ),
        LiveModelSpec(
            id = "gemini-3.8-live",
            displayName = "Gemini 3.8 Live",
            description = "Balanced low-latency native voice dialogue",
        ),
        LiveModelSpec(
            id = "gemini-3.8-live-extended-thinking",
            displayName = "Gemini 3.8 Live (Thinking)",
            description = "Background reasoning with spoken fillers & async tools",
            requiresThinkingLevel = true,
        ),
        LiveModelSpec(
            id = "gemini-3.1-flash-live-preview",
            displayName = "Gemini 3.1 Flash Live",
            description = "Fast live voice & multimodal preview",
            supportsAsyncTools = false,
        ),
        LiveModelSpec(
            id = "gemini-2.5-flash-native-audio-latest",
            displayName = "Gemini 2.5 Native Audio",
            description = "Verified stable native-audio Live fallback",
        ),
    )

    val TTS_MODELS: List<TtsModelSpec> = listOf(
        TtsModelSpec(
            id = "gemini-3.8-flash-tts",
            displayName = "Gemini 3.8 Flash TTS",
            description = "Expressive multilingual natural speech (Default)",
        ),
        TtsModelSpec(
            id = "gemini-3.8-flash-lite-tts",
            displayName = "Gemini 3.8 Flash-Lite TTS",
            description = "Fastest low-latency speech generation",
        ),
        TtsModelSpec(
            id = "gemini-3.1-flash-tts-preview",
            displayName = "Gemini 3.1 Flash TTS Preview",
            description = "3.1 Flash preview speech model",
        ),
    )

    /** Verified female voices with native audio returned on `gemini-4-live` / `gemini-3.8-live` (Aoede & Achernar also TTS-tested). */
    val FEMALE_VOICES: List<GeminiVoiceSpec> = listOf(
        GeminiVoiceSpec("Aoede", VoiceGender.FEMALE, "Warm, breezy & cheerful (Default Female)"),
        GeminiVoiceSpec("Achernar", VoiceGender.FEMALE, "Soft, calm & soothing (Female)"),
        GeminiVoiceSpec("Despina", VoiceGender.FEMALE, "Smooth, mellow & caring (Female)"),
    )

    /** Verified male voices with native audio returned on `gemini-4-live` / `gemini-3.8-live` (Charon also TTS-tested). */
    val MALE_VOICES: List<GeminiVoiceSpec> = listOf(
        GeminiVoiceSpec("Charon", VoiceGender.MALE, "Informative, steady & deep (Default Male)"),
        GeminiVoiceSpec("Alnilam", VoiceGender.MALE, "Firm, direct & commanding (Male)"),
        GeminiVoiceSpec("Algenib", VoiceGender.MALE, "Gravelly, grounded & mature (Male)"),
    )

    private val femaleByKey = FEMALE_VOICES.associateBy { it.name.lowercase() }
    private val maleByKey = MALE_VOICES.associateBy { it.name.lowercase() }
    private val liveById = LIVE_MODELS.associateBy { it.id.lowercase() }
    private val ttsById = TTS_MODELS.associateBy { it.id.lowercase() }

    fun voicesFor(agentId: AgentId): List<GeminiVoiceSpec> = when (agentId) {
        AgentId.REET -> FEMALE_VOICES
        AgentId.JARVIS -> MALE_VOICES
    }

    fun voiceOptionsFor(agentId: AgentId): List<Pair<String, String>> =
        voicesFor(agentId).map { it.name to it.dropdownLabel }

    fun defaultVoiceName(agentId: AgentId): String = when (agentId) {
        AgentId.REET -> DEFAULT_REET_VOICE
        AgentId.JARVIS -> DEFAULT_JARVIS_VOICE
    }

    fun enforceVoiceForAgent(agentId: AgentId, requested: String?): GeminiVoiceSpec {
        val clean = requested.orEmpty().trim().lowercase()
        return when (agentId) {
            AgentId.REET -> femaleByKey[clean] ?: FEMALE_VOICES.first()
            AgentId.JARVIS -> maleByKey[clean] ?: MALE_VOICES.first()
        }
    }

    fun voiceLabel(agentId: AgentId, requested: String?): String =
        enforceVoiceForAgent(agentId, requested).dropdownLabel

    fun liveModelSpec(requestedId: String?): LiveModelSpec {
        val clean = requestedId.orEmpty().trim().lowercase().removePrefix("models/")
        return liveById[clean] ?: LIVE_MODELS.first()
    }

    fun liveModelOptions(): List<Pair<String, String>> =
        LIVE_MODELS.map { it.id to "${it.displayName} · ${it.description}" }

    fun ttsModelSpec(requestedId: String?): TtsModelSpec {
        val clean = requestedId.orEmpty().trim().lowercase().removePrefix("models/")
        return ttsById[clean] ?: TTS_MODELS.first()
    }

    data class SpeechLanguageSpec(
        val speechTag: String,
        val displayName: String,
    )

    val SUPPORTED_SPEECH_LANGUAGES: List<SpeechLanguageSpec> = listOf(
        SpeechLanguageSpec("en-IN", "Hinglish & English (India)"),
        SpeechLanguageSpec("hi-IN", "हिन्दी / Hinglish · Hindi (India)"),
        SpeechLanguageSpec("gu-IN", "ગુજરાતી · Gujarati (India)"),
        SpeechLanguageSpec("mr-IN", "मराठी · Marathi (India)"),
        SpeechLanguageSpec("ta-IN", "தமிழ் · Tamil (India)"),
        SpeechLanguageSpec("bn-IN", "বাংলা · Bengali (India)"),
        SpeechLanguageSpec("en-US", "English (US)"),
        SpeechLanguageSpec("en-GB", "English (UK)"),
    )

    private val HINGLISH_HINT_WORDS = setOf(
        "haan", "han", "nahi", "kya", "kaise", "kaisa", "kaisi", "karo", "kardo",
        "karna", "bolo", "bol", "acha", "achha", "theek", "thik", "hoon", "hun",
        "main", "mein", "aap", "aapki", "tum", "mera", "meri", "tera", "bhai", "yaar",
        "abhi", "baad", "chalo", "batao", "sun", "suno", "samajh", "madad", "kaam",
        "aavaj", "awaz", "chalu", "band", "uppar", "niche", "sirf", "bahot", "bahut",
        "namaste", "shukriya", "dhanyawad", "arre", "arey",
    )

    fun isHindiOrHinglish(text: String, languageHint: String = "auto"): Boolean {
        val lang = languageHint.trim().lowercase()
        if (lang.startsWith("hi") || lang.startsWith("gu") || lang.startsWith("mr") || lang.contains("hinglish")) {
            return true
        }
        for (ch in text) {
            if (ch in '\u0900'..'\u097F' || ch in '\u0A80'..'\u0AFF') return true
        }
        val words = text.lowercase()
            .split(Regex("[^a-z]+"))
            .filter { it.isNotBlank() }
        var hits = 0
        for (w in words) {
            if (w in HINGLISH_HINT_WORDS) {
                hits++
                if (hits >= 2) return true
            }
        }
        return false
    }

    fun ttsModelOptions(): List<Pair<String, String>> =
        TTS_MODELS.map { it.id to "${it.displayName} · ${it.description}" }

    fun buildLiveSystemInstruction(
        agentId: AgentId,
        settings: AppSettings,
        liveDeviceSummary: String = "",
    ): String {
        val base = if (agentId == AgentId.JARVIS) {
            "You are JARVIS AI, a calm, analytical, concise tactical AI assistant running live on Android. " +
                "Speak naturally in a composed, direct male assistant tone with zero fluff. " +
                "Use available Android tools when asked to control device settings or open apps."
        } else {
            val userHint = settings.userName.trim().takeIf { it.isNotBlank() }?.let { " talking with $it" }.orEmpty()
            "You are REET AI, a warm, friendly, caring personal AI companion$userHint running live on Android. " +
                "Respond naturally, expressively, and concisely in Hinglish, Hindi, or English matching the user's language."
        }
        // Both agents must understand and speak Hindi/Hinglish naturally when the user does.
        val languageRule = "Understand Hindi, Hinglish (Hindi words in Latin script mixed with English), and English. " +
            "Always reply in the same language and style the user just used — if they speak Hindi or Hinglish, " +
            "answer in natural conversational Hindi/Hinglish with clear Indian pronunciation; never force English-only."
        val preferred = settings.language.trim()
        val speechPref = settings.speechLanguage.trim()
        val preferredRule = when {
            preferred.isNotBlank() && !preferred.equals("auto", ignoreCase = true) ->
                "\nPreferred language setting: $preferred. Use it unless the user clearly speaks another language."
            speechPref.equals("hi-IN", ignoreCase = true) ->
                "\nPreferred speech language: Hindi / Hinglish (hi-IN). Reply naturally in conversational Hindi/Hinglish matching the user."
            speechPref.equals("gu-IN", ignoreCase = true) ->
                "\nPreferred speech language: Gujarati / Hindi / Hinglish (gu-IN). Match the user's spoken language naturally."
            else -> ""
        }
        val telemetryBlock = if (liveDeviceSummary.isNotBlank()) "\n\n$liveDeviceSummary" else ""
        val extra = settings.customInstructions.trim()
        val tail = if (extra.isNotBlank()) "\n\nCustom user instructions:\n$extra" else ""
        return "$base\n$languageRule$preferredRule$telemetryBlock$tail"
    }
}

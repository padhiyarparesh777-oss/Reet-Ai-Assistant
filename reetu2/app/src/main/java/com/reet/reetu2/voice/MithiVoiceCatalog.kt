package com.reet.reetu2.voice

import com.reet.reetu2.core.AgentId
import kotlin.math.ln

/**
 * Metadata and strict per-personality voice selection catalog for the on-device
 * Mithi v1 Edge neural text-to-speech engine (Apache-2.0, Oomni/mithi-v1-edge).
 */
object MithiVoiceCatalog {

    const val MODEL_ID = "Oomni/mithi-v1-edge"
    const val MODEL_DISPLAY_NAME = "Mithi v1 Edge (On-Device)"
    const val SAMPLE_RATE = 24_000
    const val DEFAULT_REET_VOICE_ID = "charvi"
    const val DEFAULT_JARVIS_VOICE_ID = "satvik"
    const val BASE_PITCH_SHIFT_SEMITONES = 0.6f

    enum class VoiceGender { FEMALE, MALE }

    data class MithiVoiceSpec(
        val id: String,
        val displayName: String,
        val gender: VoiceGender,
        val description: String,
    ) {
        val dropdownLabel: String
            get() = "$displayName · $description"
    }

    data class MithiLanguageSpec(
        val code: String,
        val speechTag: String,
        val displayName: String,
    )

    val SUPPORTED_LANGUAGES: List<MithiLanguageSpec> = listOf(
        MithiLanguageSpec("hi", "hi-IN", "हिन्दी · Hindi"),
        MithiLanguageSpec("en", "en-IN", "English (India / Global)"),
        MithiLanguageSpec("gu", "gu-IN", "ગુજરાતી · Gujarati"),
        MithiLanguageSpec("mr", "mr-IN", "मराठी · Marathi"),
        MithiLanguageSpec("bn", "bn-IN", "বাংলা · Bengali"),
        MithiLanguageSpec("ta", "ta-IN", "தமிழ் · Tamil"),
        MithiLanguageSpec("te", "te-IN", "తెలుగు · Telugu"),
        MithiLanguageSpec("kn", "kn-IN", "ಕನ್ನಡ · Kannada"),
        MithiLanguageSpec("ml", "ml-IN", "മലയാളം · Malayalam"),
        MithiLanguageSpec("pa", "pa-IN", "ਪੰਜਾਬੀ · Punjabi"),
        MithiLanguageSpec("or", "or-IN", "ଓଡ଼ିଆ · Odia"),
    )

    val FEMALE_VOICES: List<MithiVoiceSpec> = listOf(
        MithiVoiceSpec("charvi", "Charvi", VoiceGender.FEMALE, "Warm, soft & expressive (Default Female)"),
        MithiVoiceSpec("ahana", "Ahana", VoiceGender.FEMALE, "Bright, sweet & friendly (Female)"),
        MithiVoiceSpec("vaidehi", "Vaidehi", VoiceGender.FEMALE, "Clear, natural & gentle (Female)"),
        MithiVoiceSpec("malini", "Malini", VoiceGender.FEMALE, "Smooth & soothing companion (Female)"),
        MithiVoiceSpec("jahnavi", "Jahnavi", VoiceGender.FEMALE, "Delicate conversational tone (Female)"),
    )

    val MALE_VOICES: List<MithiVoiceSpec> = listOf(
        MithiVoiceSpec("satvik", "Satvik", VoiceGender.MALE, "Calm, deep & composed (Default Male)"),
        MithiVoiceSpec("anirban", "Anirban", VoiceGender.MALE, "Mature & confident assistant (Male)"),
        MithiVoiceSpec("nakul", "Nakul", VoiceGender.MALE, "Crisp & analytical delivery (Male)"),
        MithiVoiceSpec("vasant", "Vasant", VoiceGender.MALE, "Rich, authoritative voice (Male)"),
        MithiVoiceSpec("siddhant", "Siddhant", VoiceGender.MALE, "Steady & articulate tactical (Male)"),
    )

    val ALL_VOICES: List<MithiVoiceSpec> = FEMALE_VOICES + MALE_VOICES

    private val femaleById = FEMALE_VOICES.associateBy { it.id }
    private val maleById = MALE_VOICES.associateBy { it.id }
    private val supportedLangCodes = SUPPORTED_LANGUAGES.map { it.code }.toSet()

    fun voicesFor(agentId: AgentId): List<MithiVoiceSpec> = when (agentId) {
        AgentId.REET -> FEMALE_VOICES
        AgentId.JARVIS -> MALE_VOICES
    }

    fun voiceOptionsFor(agentId: AgentId): List<Pair<String, String>> =
        voicesFor(agentId).map { it.id to it.dropdownLabel }

    fun defaultVoiceId(agentId: AgentId): String = when (agentId) {
        AgentId.REET -> DEFAULT_REET_VOICE_ID
        AgentId.JARVIS -> DEFAULT_JARVIS_VOICE_ID
    }

    /**
     * Enforces strict personality isolation: REET AI always uses a female Mithi voice
     * and JARVIS AI always uses a male Mithi voice. Invalid or cross-gender IDs fall
     * back cleanly to the active personality's default voice.
     */
    fun enforceVoiceForAgent(agentId: AgentId, requestedVoiceId: String?): MithiVoiceSpec {
        val clean = requestedVoiceId.orEmpty().trim().lowercase()
        return when (agentId) {
            AgentId.REET -> femaleById[clean] ?: FEMALE_VOICES.first()
            AgentId.JARVIS -> maleById[clean] ?: MALE_VOICES.first()
        }
    }

    fun voiceLabel(agentId: AgentId, voiceId: String?): String =
        enforceVoiceForAgent(agentId, voiceId).dropdownLabel

    /**
     * Converts the 0.6x–1.6x UI pitch multiplier into Mithi's semitone pitch shift.
     * Calibrated so REET's 1.03x default gives warm female resonance (+1.1 st) and
     * JARVIS's 0.97x default gives calm mature male resonance (+0.07 st).
     */
    fun pitchShiftSemitones(voicePitch: Float): Float {
        val clamped = voicePitch.coerceIn(0.6f, 1.6f).toDouble()
        val deltaSemitones = (12.0 * ln(clamped) / ln(2.0)).toFloat()
        return (BASE_PITCH_SHIFT_SEMITONES + deltaSemitones).coerceIn(-6.0f, 6.0f)
    }

    /**
     * Selects the Mithi language code using dominant native Indic script detection first,
     * then falls back to the configured speech recognition/output BCP-47 tag.
     */
    fun resolveLanguageCode(speechLanguage: String, text: String): String {
        val scriptCounts = IntArray(10)
        // Indices: 0=Deva, 1=Guj, 2=Beng, 3=Tamil, 4=Tel, 5=Kann, 6=Maly, 7=Guru, 8=Oriya, 9=Latin
        for (ch in text) {
            when (ch.code) {
                in 0x0900..0x097F -> scriptCounts[0]++
                in 0x0A80..0x0AFF -> scriptCounts[1]++
                in 0x0980..0x09FF -> scriptCounts[2]++
                in 0x0B80..0x0BFF -> scriptCounts[3]++
                in 0x0C00..0x0C7F -> scriptCounts[4]++
                in 0x0C80..0x0CFF -> scriptCounts[5]++
                in 0x0D00..0x0D7F -> scriptCounts[6]++
                in 0x0A00..0x0A7F -> scriptCounts[7]++
                in 0x0B00..0x0B7F -> scriptCounts[8]++
                in 'A'.code..'Z'.code, in 'a'.code..'z'.code -> scriptCounts[9]++
            }
        }
        val tagPrefix = speechLanguage.trim().lowercase().substringBefore('-').substringBefore('_')
        val indicMaxIdx = (0..8).maxByOrNull { scriptCounts[it] } ?: -1
        if (indicMaxIdx >= 0 && scriptCounts[indicMaxIdx] > 0) {
            return when (indicMaxIdx) {
                0 -> if (tagPrefix == "mr") "mr" else "hi"
                1 -> "gu"
                2 -> "bn"
                3 -> "ta"
                4 -> "te"
                5 -> "kn"
                6 -> "ml"
                7 -> "pa"
                8 -> "or"
                else -> "hi"
            }
        }
        return if (tagPrefix in supportedLangCodes) tagPrefix else "en"
    }
}

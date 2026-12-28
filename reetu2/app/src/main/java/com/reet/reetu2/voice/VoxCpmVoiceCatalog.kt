package com.reet.reetu2.voice

import com.reet.reetu2.core.AgentId

/**
 * Voice identity catalog and strict per-personality isolation policy for
 * OpenBMB/VoxCPM (VoxCPM2 48 kHz multilingual TTS & Voice Design).
 */
object VoxCpmVoiceCatalog {

    const val ENGINE_REPO_URL = "https://github.com/OpenBMB/VoxCPM"
    const val ENGINE_DISPLAY_NAME = "OpenBMB VoxCPM2 (48 kHz)"
    const val DEFAULT_MODEL_ID = "openbmb/VoxCPM2"
    const val DEFAULT_SAMPLE_RATE = 48_000
    const val DEFAULT_REET_VOICE_ID = "reet_warm"
    const val DEFAULT_JARVIS_VOICE_ID = "jarvis_tactical"
    const val DEFAULT_CFG_VALUE = 2.0f
    const val DEFAULT_INFERENCE_STEPS = 10

    enum class VoiceGender { FEMALE, MALE }

    data class VoxCpmVoiceSpec(
        val id: String,
        val displayName: String,
        val gender: VoiceGender,
        val description: String,
        val controlInstruction: String,
    ) {
        val dropdownLabel: String
            get() = "$displayName · $description"
    }

    data class VoxCpmLanguageSpec(
        val speechTag: String,
        val displayName: String,
    )

    val SUPPORTED_LANGUAGES: List<VoxCpmLanguageSpec> = listOf(
        VoxCpmLanguageSpec("en-IN", "English (India)"),
        VoxCpmLanguageSpec("hi-IN", "हिन्दी · Hindi"),
        VoxCpmLanguageSpec("en-US", "English (US)"),
        VoxCpmLanguageSpec("en-GB", "English (UK)"),
        VoxCpmLanguageSpec("ja-JP", "Japanese"),
        VoxCpmLanguageSpec("ko-KR", "Korean"),
        VoxCpmLanguageSpec("fr-FR", "French"),
        VoxCpmLanguageSpec("de-DE", "German"),
        VoxCpmLanguageSpec("es-ES", "Spanish"),
        VoxCpmLanguageSpec("ar-SA", "Arabic"),
        VoxCpmLanguageSpec("zh-CN", "Chinese"),
    )

    val FEMALE_VOICES: List<VoxCpmVoiceSpec> = listOf(
        VoxCpmVoiceSpec(
            id = "reet_warm",
            displayName = "Reet Warm",
            gender = VoiceGender.FEMALE,
            description = "Warm, soft & expressive (Default Female)",
            controlInstruction = "A young warm gentle friendly Indian woman speaking naturally with soft caring emotional expression and clear diction",
        ),
        VoxCpmVoiceSpec(
            id = "reet_sweet",
            displayName = "Reet Sweet",
            gender = VoiceGender.FEMALE,
            description = "Bright, cheerful & affectionate (Female)",
            controlInstruction = "A bright cheerful sweet young woman with playful affectionate energy and natural conversational flow",
        ),
        VoxCpmVoiceSpec(
            id = "reet_calm",
            displayName = "Reet Calm",
            gender = VoiceGender.FEMALE,
            description = "Gentle, soothing & intimate (Female)",
            controlInstruction = "A soft calm gentle young woman speaking smoothly in a soothing companion tone",
        ),
    )

    val MALE_VOICES: List<VoxCpmVoiceSpec> = listOf(
        VoxCpmVoiceSpec(
            id = "jarvis_tactical",
            displayName = "Jarvis Tactical",
            gender = VoiceGender.MALE,
            description = "Calm, deep & composed (Default Male)",
            controlInstruction = "A mature calm deep confident male AI assistant with composed analytical authority and crisp articulation",
        ),
        VoxCpmVoiceSpec(
            id = "jarvis_deep",
            displayName = "Jarvis Deep",
            gender = VoiceGender.MALE,
            description = "Resonant & authoritative (Male)",
            controlInstruction = "A deep resonant authoritative male AI operating system voice speaking with steady deliberate clarity",
        ),
        VoxCpmVoiceSpec(
            id = "jarvis_analytic",
            displayName = "Jarvis Analytic",
            gender = VoiceGender.MALE,
            description = "Crisp & analytical (Male)",
            controlInstruction = "A poised intelligent adult male assistant with balanced mid-deep timbre and precise professional delivery",
        ),
    )

    val ALL_VOICES: List<VoxCpmVoiceSpec> = FEMALE_VOICES + MALE_VOICES

    private val femaleById = FEMALE_VOICES.associateBy { it.id }
    private val maleById = MALE_VOICES.associateBy { it.id }

    fun voicesFor(agentId: AgentId): List<VoxCpmVoiceSpec> = when (agentId) {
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
     * Enforces strict personality separation: REET AI always resolves to a female
     * VoxCPM preset, and JARVIS AI always resolves to a male VoxCPM preset.
     */
    fun enforceVoiceForAgent(agentId: AgentId, requestedId: String?): VoxCpmVoiceSpec {
        val clean = requestedId.orEmpty().trim().lowercase()
        return when (agentId) {
            AgentId.REET -> femaleById[clean] ?: FEMALE_VOICES.first()
            AgentId.JARVIS -> maleById[clean] ?: MALE_VOICES.first()
        }
    }

    fun voiceLabel(agentId: AgentId, requestedId: String?): String =
        enforceVoiceForAgent(agentId, requestedId).dropdownLabel

    /**
     * Produces the sanitized VoxCPM2 Voice Design control instruction for an agent,
     * applying optional user style overrides while keeping gender identity explicit.
     */
    fun resolveControlInstruction(
        agentId: AgentId,
        voiceId: String?,
        customOverride: String? = null,
    ): String {
        val spec = enforceVoiceForAgent(agentId, voiceId)
        val cleanOverride = VoxCpmTextProcessor.cleanControlInstruction(customOverride.orEmpty())
        if (cleanOverride.isBlank()) return spec.controlInstruction

        val lower = cleanOverride.lowercase()
        val hasGenderHint = if (agentId == AgentId.JARVIS) {
            "male" in lower || "man" in lower || "gentleman" in lower
        } else {
            "female" in lower || "woman" in lower || "girl" in lower || "lady" in lower
        }
        return if (hasGenderHint) {
            cleanOverride
        } else {
            val prefix = if (agentId == AgentId.JARVIS) "Adult male assistant voice, " else "Warm female voice, "
            prefix + cleanOverride
        }
    }
}

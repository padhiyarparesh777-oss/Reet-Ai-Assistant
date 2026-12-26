package com.reet.reetu2.settings

import com.reet.reetu2.core.ThemeMode

/**
 * Pure settings migration/default decisions extracted from [SettingsRepository]
 * so they can be unit-tested without Android DataStore.
 */
object SettingsMigrationPolicy {
    fun themeMode(stored: String?, migrated: Boolean?): ThemeMode {
        if (migrated != true && stored != ThemeMode.LIGHT.name) return ThemeMode.DARK
        return ThemeMode.entries.firstOrNull { it.name == stored } ?: ThemeMode.DARK
    }

    fun activeModelKey(stored: String?, migrated: Boolean?, defaultKey: String): String {
        if (migrated != true) return defaultKey
        return stored?.takeIf { it.isNotBlank() } ?: defaultKey
    }

    /**
     * Switches untouched legacy Groq defaults to the new keyless free AI default,
     * while preserving any explicit user model selection.
     */
    fun activeModelKeyWithFreeDefault(
        stored: String?,
        migrated: Boolean?,
        legacyDefaultKey: String,
        defaultKey: String,
    ): String {
        val clean = stored?.trim().orEmpty()
        if (migrated == true) return clean.ifBlank { defaultKey }
        return if (clean.isBlank() || clean == legacyDefaultKey) defaultKey else clean
    }

    /**
     * Hosted FreeLLMAPI builds auto-select the hosted router on first run and migrate
     * untouched legacy defaults (keyless Free AI / old Groq default) while preserving
     * any model the user explicitly chose afterwards.
     */
    fun activeModelKeyWithHostedDefault(
        stored: String?,
        migrated: Boolean?,
        legacyDefaultKeys: Set<String>,
        hostedDefaultKey: String,
        keylessDefaultKey: String,
    ): String {
        val clean = stored?.trim().orEmpty()
        if (migrated == true) return clean.ifBlank { hostedDefaultKey }
        return when {
            clean.isBlank() -> hostedDefaultKey
            clean in legacyDefaultKeys -> hostedDefaultKey
            clean == keylessDefaultKey -> hostedDefaultKey
            else -> clean
        }
    }

    /**
     * The old 1.15 default made every online voice sound artificially high/pitched.
     * Drop that untouched legacy default to neutral 1.0 while preserving explicit choices.
     */
    fun voicePitch(stored: Float?, migrated: Boolean?): Float {
        val clean = stored?.coerceIn(0.6f, 1.6f)
        if (migrated == true) return clean ?: DEFAULT_VOICE_PITCH
        if (clean == null || kotlin.math.abs(clean - LEGACY_VOICE_PITCH) < 0.0001f) return DEFAULT_VOICE_PITCH
        return clean
    }

    const val DEFAULT_VOICE_PITCH = 1.0f
    const val LEGACY_VOICE_PITCH = 1.15f

    fun floatingPetEnabled(stored: Boolean?, migrated: Boolean?): Boolean =
        if (migrated != true) true else stored ?: true

    fun lastCheckinAt(stored: Long?): Long = stored?.coerceAtLeast(0L) ?: 0L
}

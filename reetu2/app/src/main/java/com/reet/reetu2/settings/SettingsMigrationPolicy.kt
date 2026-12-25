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

    fun floatingPetEnabled(stored: Boolean?, migrated: Boolean?): Boolean =
        if (migrated != true) true else stored ?: true

    fun lastCheckinAt(stored: Long?): Long = stored?.coerceAtLeast(0L) ?: 0L
}

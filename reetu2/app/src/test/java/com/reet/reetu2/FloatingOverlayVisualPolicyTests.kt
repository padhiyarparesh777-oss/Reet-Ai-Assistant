package com.reet.reetu2

import android.media.AudioManager
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.CompanionVisualMode
import com.reet.reetu2.core.HudDashboardMode
import com.reet.reetu2.phone.FloatingOverlayVisualPolicy
import com.reet.reetu2.phone.FloatingOverlayVisualPolicy.OverlayThemeVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingOverlayVisualPolicyTests {

    @Test
    fun jarvisDashboardReplacesKittenWithNeuralCoreAndMatchesActiveAgentTheme() {
        val defaultSettings = AppSettings()
        assertEquals(HudDashboardMode.JARVIS_DASHBOARD, defaultSettings.hudDashboardMode)
        assertEquals(CompanionVisualMode.OBSIDIAN_ORB, FloatingOverlayVisualPolicy.resolveVisualMode(defaultSettings))
        assertFalse(FloatingOverlayVisualPolicy.shouldShowThoughtBubble(defaultSettings))
        assertEquals(
            OverlayThemeVariant.REET_NEURAL_PINK,
            FloatingOverlayVisualPolicy.resolveOverlayPalette(defaultSettings),
        )

        val jarvisSelected = defaultSettings.copy(activeAgent = AgentId.JARVIS)
        assertEquals(CompanionVisualMode.OBSIDIAN_ORB, FloatingOverlayVisualPolicy.resolveVisualMode(jarvisSelected))
        assertEquals(
            OverlayThemeVariant.JARVIS_CYBER,
            FloatingOverlayVisualPolicy.resolveOverlayPalette(jarvisSelected),
        )

        val jarvisModeLegacyFlag = defaultSettings.copy(
            hudDashboardMode = HudDashboardMode.CLASSIC_COMPANION,
            companionVisualMode = CompanionVisualMode.KITTEN_STICKER,
            jarvisModeEnabled = true,
        )
        assertEquals(CompanionVisualMode.OBSIDIAN_ORB, FloatingOverlayVisualPolicy.resolveVisualMode(jarvisModeLegacyFlag))
        assertEquals(
            OverlayThemeVariant.JARVIS_CYBER,
            FloatingOverlayVisualPolicy.resolveOverlayPalette(jarvisModeLegacyFlag),
        )
    }

    @Test
    fun classicCompanionPreservesKittenStickerAndThoughtBubbleWhenExplicitlySelected() {
        val classicPinkKitten = AppSettings(
            hudDashboardMode = HudDashboardMode.CLASSIC_COMPANION,
            companionVisualMode = CompanionVisualMode.KITTEN_STICKER,
            cutePinkThemeEnabled = true,
            thoughtBubbleEnabled = true,
        )
        assertEquals(CompanionVisualMode.KITTEN_STICKER, FloatingOverlayVisualPolicy.resolveVisualMode(classicPinkKitten))
        assertTrue(FloatingOverlayVisualPolicy.shouldShowThoughtBubble(classicPinkKitten))
        assertEquals(
            OverlayThemeVariant.CLASSIC_PINK,
            FloatingOverlayVisualPolicy.resolveOverlayPalette(classicPinkKitten),
        )
    }

    @Test
    fun backgroundMicFgsAndAudioModeGatingAllowLiveAndOverlayListening() {
        assertTrue(
            FloatingOverlayVisualPolicy.canUseBackgroundMicFgs(
                hasMicPermission = true,
                isForeground = false,
                canDrawOverlays = true,
            ),
        )
        assertFalse(
            FloatingOverlayVisualPolicy.canUseBackgroundMicFgs(
                hasMicPermission = false,
                isForeground = true,
                canDrawOverlays = true,
            ),
        )
        assertFalse(FloatingOverlayVisualPolicy.isAudioModeBlocking(AudioManager.MODE_NORMAL, ownSessionActive = false))
        assertFalse(
            FloatingOverlayVisualPolicy.isAudioModeBlocking(
                AudioManager.MODE_IN_COMMUNICATION,
                ownSessionActive = true,
            ),
        )
        assertTrue(
            FloatingOverlayVisualPolicy.isAudioModeBlocking(
                AudioManager.MODE_IN_COMMUNICATION,
                ownSessionActive = false,
            ),
        )
        assertTrue(FloatingOverlayVisualPolicy.isAudioModeBlocking(AudioManager.MODE_IN_CALL, ownSessionActive = true))
        assertTrue(FloatingOverlayVisualPolicy.isAudioModeBlocking(AudioManager.MODE_RINGTONE, ownSessionActive = false))
    }

    @Test
    fun taskRemovalAndAppBackgroundKeepFloatingOrbitAlive() {
        val enabled = AppSettings(floatingPetEnabled = true)
        assertTrue(FloatingOverlayVisualPolicy.shouldAutoStartOverlayOnBackground(enabled, canDrawOverlays = true))
        assertFalse(FloatingOverlayVisualPolicy.shouldAutoStartOverlayOnBackground(enabled, canDrawOverlays = false))

        assertTrue(
            FloatingOverlayVisualPolicy.shouldKeepAliveOnTaskRemoved(
                stopping = false,
                floatingPetEnabled = true,
                canDrawOverlays = true,
            ),
        )
        assertFalse(
            FloatingOverlayVisualPolicy.shouldKeepAliveOnTaskRemoved(
                stopping = true,
                floatingPetEnabled = true,
                canDrawOverlays = true,
            ),
        )
    }
}

package com.reet.reetu2.phone

import android.media.AudioManager
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.CompanionVisualMode
import com.reet.reetu2.core.HudDashboardMode

/**
 * Pure-Kotlin visual, lifecycle, and background-mic policy for the floating overlay.
 */
object FloatingOverlayVisualPolicy {

    enum class OverlayThemeVariant(
        val key: String,
        val primaryHex: String,
        val accentHex: String,
        val secondaryHex: String,
        val cardFillHex: String,
        val cardStrokeHex: String,
        val chipFillHex: String,
        val chipDangerFillHex: String,
        val dangerHex: String,
        val replyHex: String,
        val statusHex: String,
        val utteranceHex: String,
        val menuFillHex: String,
        val menuRowAltHex: String,
        val menuStopFillHex: String,
        val lightSurface: Boolean,
    ) {
        REET_NEURAL_PINK(
            key = "reet_neural_pink",
            primaryHex = "#FFFF4FA8",
            accentHex = "#FFFF80C4",
            secondaryHex = "#FFE91E8C",
            cardFillHex = "#EC0A050D",
            cardStrokeHex = "#FF541C3A",
            chipFillHex = "#FF220C1A",
            chipDangerFillHex = "#FF2D0D18",
            dangerHex = "#FFFF5C8A",
            replyHex = "#FFFFF2F8",
            statusHex = "#FFE6A9C8",
            utteranceHex = "#FFFF9FD2",
            menuFillHex = "#FF0D070F",
            menuRowAltHex = "#FF1C0C16",
            menuStopFillHex = "#FF24101B",
            lightSurface = false,
        ),
        JARVIS_CYBER(
            key = "jarvis_cyber",
            primaryHex = "#FF38BDF8",
            accentHex = "#FF7DD3FC",
            secondaryHex = "#FF0EA5E9",
            cardFillHex = "#EC040A12",
            cardStrokeHex = "#FF13486B",
            chipFillHex = "#FF092030",
            chipDangerFillHex = "#FF261016",
            dangerHex = "#FFFF5A6E",
            replyHex = "#FFEAF7FF",
            statusHex = "#FF9CD9F8",
            utteranceHex = "#FF7DD3FC",
            menuFillHex = "#FF050C14",
            menuRowAltHex = "#FF091B2A",
            menuStopFillHex = "#FF181410",
            lightSurface = false,
        ),
        CLASSIC_PINK(
            key = "classic_pink",
            primaryHex = "#FFE91E63",
            accentHex = "#FFD81B60",
            secondaryHex = "#FF9C27B0",
            cardFillHex = "#F7FFF0F6",
            cardStrokeHex = "#FFF2B8D0",
            chipFillHex = "#FFFFE5F0",
            chipDangerFillHex = "#FFFFE4EA",
            dangerHex = "#FFC62828",
            replyHex = "#FF3A1025",
            statusHex = "#FF94486D",
            utteranceHex = "#FFC2185B",
            menuFillHex = "#FFFFF4F8",
            menuRowAltHex = "#FFFFE5F0",
            menuStopFillHex = "#FFFFF0E0",
            lightSurface = true,
        ),
        CLASSIC_OBSIDIAN(
            key = "classic_obsidian",
            primaryHex = "#FFFFFFFF",
            accentHex = "#FFFFC83D",
            secondaryHex = "#FF7CE0FF",
            cardFillHex = "#F0050505",
            cardStrokeHex = "#FF262626",
            chipFillHex = "#FF161616",
            chipDangerFillHex = "#FF261010",
            dangerHex = "#FFFF6E6E",
            replyHex = "#FFFFFFFF",
            statusHex = "#FFA8A8A8",
            utteranceHex = "#FFFFC83D",
            menuFillHex = "#FF0A0A0A",
            menuRowAltHex = "#FF191610",
            menuStopFillHex = "#FF191410",
            lightSurface = false,
        ),
    }

    /**
     * New futuristic Jarvis/REET dashboard and Jarvis Mode always mount the 3D Neural Orbit
     * in place of the legacy cat sticker. Kitten sticker remains selectable only inside
     * [HudDashboardMode.CLASSIC_COMPANION].
     */
    fun resolveVisualMode(settings: AppSettings): CompanionVisualMode =
        if (settings.hudDashboardMode == HudDashboardMode.JARVIS_DASHBOARD ||
            settings.jarvisModeEnabled ||
            settings.companionVisualMode == CompanionVisualMode.OBSIDIAN_ORB
        ) {
            CompanionVisualMode.OBSIDIAN_ORB
        } else {
            CompanionVisualMode.KITTEN_STICKER
        }

    fun resolveAgentId(settings: AppSettings): AgentId =
        AgentConfigPolicy.activeAgent(settings)

    fun resolveOverlayPalette(settings: AppSettings): OverlayThemeVariant {
        val visualMode = resolveVisualMode(settings)
        val agent = resolveAgentId(settings)
        if (visualMode == CompanionVisualMode.KITTEN_STICKER) {
            return if (settings.cutePinkThemeEnabled) {
                OverlayThemeVariant.CLASSIC_PINK
            } else {
                OverlayThemeVariant.CLASSIC_OBSIDIAN
            }
        }
        return when {
            agent == AgentId.JARVIS -> OverlayThemeVariant.JARVIS_CYBER
            settings.hudDashboardMode == HudDashboardMode.JARVIS_DASHBOARD ||
                settings.cutePinkThemeEnabled -> OverlayThemeVariant.REET_NEURAL_PINK
            else -> OverlayThemeVariant.CLASSIC_OBSIDIAN
        }
    }

    fun shouldShowThoughtBubble(settings: AppSettings): Boolean =
        resolveVisualMode(settings) == CompanionVisualMode.KITTEN_STICKER && settings.thoughtBubbleEnabled

    fun isAudioModeBlocking(audioMode: Int, ownSessionActive: Boolean): Boolean =
        when (audioMode) {
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_RINGTONE -> true
            AudioManager.MODE_IN_COMMUNICATION -> !ownSessionActive
            else -> false
        }

    /**
     * Android 14+ grants FOREGROUND_SERVICE_MICROPHONE when the app holds SYSTEM_ALERT_WINDOW
     * (active floating overlay) OR when MainActivity is currently in foreground.
     */
    fun canUseBackgroundMicFgs(
        hasMicPermission: Boolean,
        isForeground: Boolean,
        canDrawOverlays: Boolean,
    ): Boolean = hasMicPermission && (isForeground || canDrawOverlays)

    fun shouldAutoStartOverlayOnBackground(
        settings: AppSettings,
        canDrawOverlays: Boolean,
    ): Boolean = settings.floatingPetEnabled && canDrawOverlays

    fun shouldKeepAliveOnTaskRemoved(
        stopping: Boolean,
        floatingPetEnabled: Boolean,
        canDrawOverlays: Boolean,
    ): Boolean = !stopping && floatingPetEnabled && canDrawOverlays
}

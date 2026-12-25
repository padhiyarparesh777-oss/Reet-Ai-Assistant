package com.reet.reetu2.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Reetu2.0 visual tokens — "Obsidian Gold" monochrome theme.
 *
 * Pure AMOLED black canvas with stark white/grey chrome. The single chromatic
 * energy source is the molten golden-orange radio-frequency galaxy core on the
 * Home HUD (see [ReetuColors.energyCore] → [ReetuColors.energyEmber]).
 * Never hardcode hex colors in feature screens.
 */
object ReetuColors {
    val bg = Color(0xFF000000)
    val bgOverlay = Color(0xF2000000)
    val surface1 = Color(0xFF0A0A0A)
    val surface2 = Color(0xFF121212)
    val surface3 = Color(0xFF1C1C1C)
    val hairline = Color(0xFF2A2A2A)

    val textPrimary = Color(0xFFFFFFFF)
    val textSecondary = Color(0xFFA8A8A8)
    val textMuted = Color(0xFF6B6B6B)

    /** Monochrome UI accent: white fills/ink for primary actions and selection. */
    val accent = Color(0xFFFFFFFF)
    val accentSoft = Color(0xFF232323)
    val accentInk = Color(0xFF000000)

    /** Holographic galaxy core energy ramp: white-hot → yellow-gold → molten orange. */
    val energyCore = Color(0xFFFFF6D8)
    val energyGold = Color(0xFFFFC83D)
    val energyAmber = Color(0xFFFF8A1E)
    val energyEmber = Color(0xFFC2570A)
    val energyDeep = Color(0xFF3A1C03)

    // Semantic tones stay legible inside monochrome chrome; warning shares the energy gold.
    val success = Color(0xFFF2F2F2)
    val warning = Color(0xFFFFC83D)
    val danger = Color(0xFFFF5A52)

    val scrim = Color(0xD9000000)
}

object ReetuSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp

    val screenMarginHud = 20.dp
    val screenMarginList = 16.dp
    val topBarHeight = 56.dp
    val minTouchTarget = 48.dp
    val maxContentWidth = 600.dp
}

object ReetuRadius {
    val sm = 10.dp
    val md = 14.dp
    val lg = 20.dp
    val xl = 28.dp
    val pill = 999.dp
}

object ReetuMotion {
    const val stateCrossfadeMs = 160
    const val orbMorphMs = 220
    const val stepRiseMs = 180
    const val stepStaggerMs = 60
    const val hudChatTransitionMs = 200
    const val pushedSlideMs = 180
    const val pressMs = 120
    const val confirmSheetMs = 220
    const val confirmAutoCancelMs = 8000L

    const val idlePulseMs = 4000
    const val listeningPulseMs = 1400
    const val thinkingRevMs = 900
    const val actingFlashMs = 180
    const val speakingTickMs = 220
    const val activeStepShimmerMs = 600
}

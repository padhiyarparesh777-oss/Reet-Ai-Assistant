package com.reet.reetu2.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Reetu2.0 visual tokens — AMOLED black canvas with a single icy-cyan accent
 * and semantic outcome colors only. Never hardcode hex colors in feature screens.
 */
object ReetuColors {
    val bg = Color(0xFF05070A)
    val bgOverlay = Color(0xF205070A)
    val surface1 = Color(0xFF0B1016)
    val surface2 = Color(0xFF111821)
    val surface3 = Color(0xFF18212C)
    val hairline = Color(0xFF1E2A36)

    val textPrimary = Color(0xFFF1F5F9)
    val textSecondary = Color(0xFF94A3B8)
    val textMuted = Color(0xFF5E6E80)

    val accent = Color(0xFF6EE7F2)
    val accentSoft = Color(0xFF12303A)
    val accentInk = Color(0xFF04222A)

    val success = Color(0xFF4ADE80)
    val warning = Color(0xFFFBBF24)
    val danger = Color(0xFFF87171)

    val scrim = Color(0xCC000000)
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

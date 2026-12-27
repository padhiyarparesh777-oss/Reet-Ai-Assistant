package com.reet.reetu2.ui.theme

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Reetu2.0 visual tokens — switchable between the default "Pink Cute" theme and
 * the original monochrome "Obsidian Gold" AMOLED theme.
 *
 * All colors live in a [ReetuPalette] held in Compose snapshot state, so reading
 * any [ReetuColors] property inside composition recomposes automatically when
 * [ReetuColors.applyPinkTheme] switches palettes. Never hardcode hex colors in
 * feature screens.
 */
internal data class ReetuPalette(
    val bg: Color,
    val bgOverlay: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentInk: Color,
    val energyCore: Color,
    val energyGold: Color,
    val energyAmber: Color,
    val energyEmber: Color,
    val energyDeep: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val scrim: Color,
    val isPink: Boolean,
)

/** Default "Pink Cute" palette: soft blossom pink, crisp white cards and berry-plum text. */
internal val PINK_PALETTE = ReetuPalette(
    bg = Color(0xFFFFF4F8),
    bgOverlay = Color(0xF2FFF4F8),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFFFE5F0),
    surface3 = Color(0xFFFFD1E4),
    hairline = Color(0xFFF2B8D0),
    textPrimary = Color(0xFF331122),
    textSecondary = Color(0xFF7A4560),
    textMuted = Color(0xFFA4758C),
    accent = Color(0xFFE91E63),
    accentSoft = Color(0xFFFFD8E7),
    accentInk = Color(0xFFFFFFFF),
    energyCore = Color(0xFFFFF6D8),
    energyGold = Color(0xFFFFC83D),
    energyAmber = Color(0xFFFF8A1E),
    energyEmber = Color(0xFFC2570A),
    energyDeep = Color(0xFF3A1C03),
    success = Color(0xFF1F9D55),
    warning = Color(0xFFE68A00),
    danger = Color(0xFFD93025),
    scrim = Color(0x882E0C1D),
    isPink = true,
)

/** Original "Obsidian Gold" palette: pure AMOLED black, white chrome, molten gold energy. */
internal val OBSIDIAN_PALETTE = ReetuPalette(
    bg = Color(0xFF000000),
    bgOverlay = Color(0xF2000000),
    surface1 = Color(0xFF0A0A0A),
    surface2 = Color(0xFF121212),
    surface3 = Color(0xFF1C1C1C),
    hairline = Color(0xFF2A2A2A),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA8A8A8),
    textMuted = Color(0xFF6B6B6B),
    accent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFF232323),
    accentInk = Color(0xFF000000),
    energyCore = Color(0xFFFFF6D8),
    energyGold = Color(0xFFFFC83D),
    energyAmber = Color(0xFFFF8A1E),
    energyEmber = Color(0xFFC2570A),
    energyDeep = Color(0xFF3A1C03),
    success = Color(0xFFF2F2F2),
    warning = Color(0xFFFFC83D),
    danger = Color(0xFFFF5A52),
    scrim = Color(0xD9000000),
    isPink = false,
)

/** Futuristic REET AI JARVIS palette: pure AMOLED black, neon cyan, electric green, subtle amber. */
internal val JARVIS_CYBER_PALETTE = ReetuPalette(
    bg = Color(0xFF000000),
    bgOverlay = Color(0xF2000409),
    surface1 = Color(0xFF040B12),
    surface2 = Color(0xFF081421),
    surface3 = Color(0xFF0E2336),
    hairline = Color(0xFF104056),
    textPrimary = Color(0xFFE6FAFF),
    textSecondary = Color(0xFF8CD5E8),
    textMuted = Color(0xFF4F8294),
    accent = Color(0xFF00F0FF),
    accentSoft = Color(0xFF08313D),
    accentInk = Color(0xFF00141A),
    energyCore = Color(0xFFD8FFF0),
    energyGold = Color(0xFF00FF88),
    energyAmber = Color(0xFF00E5FF),
    energyEmber = Color(0xFF0088AA),
    energyDeep = Color(0xFF021A24),
    success = Color(0xFF00FF88),
    warning = Color(0xFFF59E0B),
    danger = Color(0xFFFF4D6D),
    scrim = Color(0xD9000000),
    isPink = false,
)

object ReetuColors {
    private val paletteState = mutableStateOf(JARVIS_CYBER_PALETTE)
    private val jarvisCyberState = mutableStateOf(true)

    var isPinkTheme: Boolean
        get() = paletteState.value.isPink
        set(value) {
            applyTheme(pinkTheme = value, jarvisCyberTheme = false)
        }

    val isJarvisCyberTheme: Boolean
        get() = jarvisCyberState.value

    fun applyPinkTheme(enabled: Boolean) {
        applyTheme(pinkTheme = enabled, jarvisCyberTheme = false)
    }

    fun applyTheme(pinkTheme: Boolean, jarvisCyberTheme: Boolean) {
        val target = when {
            jarvisCyberTheme -> JARVIS_CYBER_PALETTE
            pinkTheme -> PINK_PALETTE
            else -> OBSIDIAN_PALETTE
        }
        if (jarvisCyberState.value != jarvisCyberTheme) {
            jarvisCyberState.value = jarvisCyberTheme
        }
        if (paletteState.value != target) {
            paletteState.value = target
        }
    }

    // Dedicated futuristic HUD accent tokens for REET AI JARVIS components
    val hudCyan: Color get() = Color(0xFF00F0FF)
    val hudCyanDim: Color get() = Color(0xFF22D3EE)
    val hudGreen: Color get() = Color(0xFF00FF88)
    val hudGreenDim: Color get() = Color(0xFF22C55E)
    val hudAmber: Color get() = Color(0xFFF59E0B)
    val hudAmberSoft: Color get() = Color(0xFFFBBF24)
    val hudBorder: Color get() = Color(0x5500F0FF)
    val hudCardBg: Color get() = Color(0xE6030910)

    val bg: Color get() = paletteState.value.bg
    val bgOverlay: Color get() = paletteState.value.bgOverlay
    val surface1: Color get() = paletteState.value.surface1
    val surface2: Color get() = paletteState.value.surface2
    val surface3: Color get() = paletteState.value.surface3
    val hairline: Color get() = paletteState.value.hairline

    val textPrimary: Color get() = paletteState.value.textPrimary
    val textSecondary: Color get() = paletteState.value.textSecondary
    val textMuted: Color get() = paletteState.value.textMuted

    /** UI accent: cute rose pink in Pink Cute, white in Obsidian Gold. */
    val accent: Color get() = paletteState.value.accent
    val accentSoft: Color get() = paletteState.value.accentSoft
    val accentInk: Color get() = paletteState.value.accentInk

    /** Holographic galaxy core energy ramp shared by both themes. */
    val energyCore: Color get() = paletteState.value.energyCore
    val energyGold: Color get() = paletteState.value.energyGold
    val energyAmber: Color get() = paletteState.value.energyAmber
    val energyEmber: Color get() = paletteState.value.energyEmber
    val energyDeep: Color get() = paletteState.value.energyDeep

    val success: Color get() = paletteState.value.success
    val warning: Color get() = paletteState.value.warning
    val danger: Color get() = paletteState.value.danger

    val scrim: Color get() = paletteState.value.scrim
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

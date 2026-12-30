package com.reet.reetu2.ui.theme

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.reet.reetu2.core.AgentId

/**
 * Reetu2.0 visual tokens — switchable across:
 * - REET AI Cyber Neon Pink + Magenta + Pure AMOLED Black (default HUD)
 * - JARVIS AI Cyber Cyan + Emerald Green + Pure AMOLED Black (tactical HUD)
 * - Legacy Pink Cute & Obsidian Gold palettes for Classic Companion mode.
 *
 * All colors live in a [ReetuPalette] held in Compose snapshot state, so reading
 * any [ReetuColors] property inside composition recomposes smoothly when
 * [ReetuColors.applyTheme] or [ReetuColors.applyCyberMix] interpolates palettes.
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
    val hudPrimary: Color,
    val hudSecondary: Color,
    val hudAmber: Color,
    val hudBorder: Color,
    val hudCardBg: Color,
    val hudNavBg: Color,
    val hudRowBg: Color,
)

/** Default "Pink Cute" classic palette: soft blossom pink, crisp white cards and berry-plum text. */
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
    hudPrimary = Color(0xFFFF2E93),
    hudSecondary = Color(0xFFE879F9),
    hudAmber = Color(0xFFFFB020),
    hudBorder = Color(0x66FF2E93),
    hudCardBg = Color(0xE6FFFFFF),
    hudNavBg = Color(0xF0FFF4F8),
    hudRowBg = Color(0x66FFE5F0),
)

/** AntiGem-inspired Emerald Studio dark palette: deep slate-charcoal, warm elevated surfaces, crisp emerald accent. */
internal val OBSIDIAN_PALETTE = ReetuPalette(
    bg = Color(0xFF0A0E0D),
    bgOverlay = Color(0xF20A0E0D),
    surface1 = Color(0xFF121816),
    surface2 = Color(0xFF18221F),
    surface3 = Color(0xFF212E2A),
    hairline = Color(0xFF2B3B35),
    textPrimary = Color(0xFFF0F5F3),
    textSecondary = Color(0xFFA7B8B1),
    textMuted = Color(0xFF6B8078),
    accent = Color(0xFF10B981),
    accentSoft = Color(0xFF123529),
    accentInk = Color(0xFF031A12),
    energyCore = Color(0xFFD8FFF0),
    energyGold = Color(0xFF34D399),
    energyAmber = Color(0xFF10B981),
    energyEmber = Color(0xFF059669),
    energyDeep = Color(0xFF042218),
    success = Color(0xFF22C55E),
    warning = Color(0xFFF59E0B),
    danger = Color(0xFFEF4444),
    scrim = Color(0xD9000000),
    isPink = false,
    hudPrimary = Color(0xFF10B981),
    hudSecondary = Color(0xFF34D399),
    hudAmber = Color(0xFFF59E0B),
    hudBorder = Color(0x5510B981),
    hudCardBg = Color(0xE60D1512),
    hudNavBg = Color(0xF00A100E),
    hudRowBg = Color(0x6613211C),
)

/** Futuristic REET AI default palette: pure AMOLED black, neon pink & vivid magenta accents. */
internal val REET_NEON_PINK_PALETTE = ReetuPalette(
    bg = Color(0xFF000000),
    bgOverlay = Color(0xF2080106),
    surface1 = Color(0xFF0C0209),
    surface2 = Color(0xFF170412),
    surface3 = Color(0xFF26081E),
    hairline = Color(0xFF5A1642),
    textPrimary = Color(0xFFFFF0F7),
    textSecondary = Color(0xFFF6A8D5),
    textMuted = Color(0xFFA8648D),
    accent = Color(0xFFFF2E93),
    accentSoft = Color(0xFF3E0927),
    accentInk = Color(0xFF1C0011),
    energyCore = Color(0xFFFFE5F4),
    energyGold = Color(0xFFFF2E93),
    energyAmber = Color(0xFFE879F9),
    energyEmber = Color(0xFFA21CAF),
    energyDeep = Color(0xFF2A041E),
    success = Color(0xFFFF6AD5),
    warning = Color(0xFFFFB020),
    danger = Color(0xFFFF4D6D),
    scrim = Color(0xD9000000),
    isPink = false,
    hudPrimary = Color(0xFFFF2E93),
    hudSecondary = Color(0xFFE879F9),
    hudAmber = Color(0xFFFFB020),
    hudBorder = Color(0x66FF2E93),
    hudCardBg = Color(0xE60B0208),
    hudNavBg = Color(0xF0080106),
    hudRowBg = Color(0x661C0615),
)

/** Futuristic JARVIS AI tactical palette: pure AMOLED black, neon cyan & electric emerald green. */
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
    hudPrimary = Color(0xFF00F0FF),
    hudSecondary = Color(0xFF00FF88),
    hudAmber = Color(0xFFF59E0B),
    hudBorder = Color(0x5500F0FF),
    hudCardBg = Color(0xE6030910),
    hudNavBg = Color(0xF002070D),
    hudRowBg = Color(0x66081421),
)

internal fun lerpPalette(a: ReetuPalette, b: ReetuPalette, rawT: Float): ReetuPalette {
    val t = rawT.coerceIn(0f, 1f)
    if (t <= 0.001f) return a
    if (t >= 0.999f) return b
    return ReetuPalette(
        bg = lerp(a.bg, b.bg, t),
        bgOverlay = lerp(a.bgOverlay, b.bgOverlay, t),
        surface1 = lerp(a.surface1, b.surface1, t),
        surface2 = lerp(a.surface2, b.surface2, t),
        surface3 = lerp(a.surface3, b.surface3, t),
        hairline = lerp(a.hairline, b.hairline, t),
        textPrimary = lerp(a.textPrimary, b.textPrimary, t),
        textSecondary = lerp(a.textSecondary, b.textSecondary, t),
        textMuted = lerp(a.textMuted, b.textMuted, t),
        accent = lerp(a.accent, b.accent, t),
        accentSoft = lerp(a.accentSoft, b.accentSoft, t),
        accentInk = lerp(a.accentInk, b.accentInk, t),
        energyCore = lerp(a.energyCore, b.energyCore, t),
        energyGold = lerp(a.energyGold, b.energyGold, t),
        energyAmber = lerp(a.energyAmber, b.energyAmber, t),
        energyEmber = lerp(a.energyEmber, b.energyEmber, t),
        energyDeep = lerp(a.energyDeep, b.energyDeep, t),
        success = lerp(a.success, b.success, t),
        warning = lerp(a.warning, b.warning, t),
        danger = lerp(a.danger, b.danger, t),
        scrim = lerp(a.scrim, b.scrim, t),
        isPink = a.isPink,
        hudPrimary = lerp(a.hudPrimary, b.hudPrimary, t),
        hudSecondary = lerp(a.hudSecondary, b.hudSecondary, t),
        hudAmber = lerp(a.hudAmber, b.hudAmber, t),
        hudBorder = lerp(a.hudBorder, b.hudBorder, t),
        hudCardBg = lerp(a.hudCardBg, b.hudCardBg, t),
        hudNavBg = lerp(a.hudNavBg, b.hudNavBg, t),
        hudRowBg = lerp(a.hudRowBg, b.hudRowBg, t),
    )
}

object ReetuColors {
    private val paletteState = mutableStateOf(REET_NEON_PINK_PALETTE)
    private val jarvisCyberState = mutableStateOf(false)
    private val activeAgentState = mutableStateOf(AgentId.REET)
    private val cyberMixState = mutableStateOf(0f)

    var isPinkTheme: Boolean
        get() = paletteState.value.isPink
        set(value) {
            applyTheme(pinkTheme = value, jarvisCyberTheme = false)
        }

    val isJarvisCyberTheme: Boolean
        get() = jarvisCyberState.value

    val activeAgent: AgentId
        get() = activeAgentState.value

    /** Smoothly animated 0f (REET Pink/Magenta) -> 1f (JARVIS Cyan/Emerald) interpolation factor. */
    val cyberThemeMix: Float
        get() = cyberMixState.value

    fun applyPinkTheme(enabled: Boolean) {
        applyTheme(pinkTheme = enabled, jarvisCyberTheme = false)
    }

    fun applyTheme(
        pinkTheme: Boolean,
        jarvisCyberTheme: Boolean,
        activeAgent: AgentId = AgentId.REET,
    ) {
        val target = when {
            jarvisCyberTheme -> if (activeAgent == AgentId.JARVIS) JARVIS_CYBER_PALETTE else REET_NEON_PINK_PALETTE
            pinkTheme -> PINK_PALETTE
            else -> OBSIDIAN_PALETTE
        }
        val mixTarget = if (activeAgent == AgentId.JARVIS) 1f else 0f
        if (jarvisCyberState.value != jarvisCyberTheme) jarvisCyberState.value = jarvisCyberTheme
        if (activeAgentState.value != activeAgent) activeAgentState.value = activeAgent
        if (cyberMixState.value != mixTarget) cyberMixState.value = mixTarget
        if (paletteState.value != target) paletteState.value = target
    }

    fun applyCyberMix(
        mix: Float,
        activeAgent: AgentId,
        jarvisCyberTheme: Boolean = true,
    ) {
        val clamped = mix.coerceIn(0f, 1f)
        val blended = lerpPalette(REET_NEON_PINK_PALETTE, JARVIS_CYBER_PALETTE, clamped)
        if (jarvisCyberState.value != jarvisCyberTheme) jarvisCyberState.value = jarvisCyberTheme
        if (activeAgentState.value != activeAgent) activeAgentState.value = activeAgent
        if (cyberMixState.value != clamped) cyberMixState.value = clamped
        if (paletteState.value != blended) paletteState.value = blended
    }

    // Dynamic futuristic HUD accent tokens — morph smoothly between REET Neon Pink/Magenta & JARVIS Cyan/Emerald
    val hudCyan: Color get() = paletteState.value.hudPrimary
    val hudCyanDim: Color get() = paletteState.value.hudPrimary.copy(alpha = 0.82f)
    val hudGreen: Color get() = paletteState.value.hudSecondary
    val hudGreenDim: Color get() = paletteState.value.hudSecondary.copy(alpha = 0.82f)
    val hudAmber: Color get() = paletteState.value.hudAmber
    val hudAmberSoft: Color get() = paletteState.value.hudAmber.copy(alpha = 0.86f)
    val hudBorder: Color get() = paletteState.value.hudBorder
    val hudCardBg: Color get() = paletteState.value.hudCardBg
    val hudNavBg: Color get() = paletteState.value.hudNavBg
    val hudRowBg: Color get() = paletteState.value.hudRowBg

    val bg: Color get() = paletteState.value.bg
    val bgOverlay: Color get() = paletteState.value.bgOverlay
    val surface1: Color get() = paletteState.value.surface1
    val surface2: Color get() = paletteState.value.surface2
    val surface3: Color get() = paletteState.value.surface3
    val hairline: Color get() = paletteState.value.hairline

    val textPrimary: Color get() = paletteState.value.textPrimary
    val textSecondary: Color get() = paletteState.value.textSecondary
    val textMuted: Color get() = paletteState.value.textMuted

    val accent: Color get() = paletteState.value.accent
    val accentSoft: Color get() = paletteState.value.accentSoft
    val accentInk: Color get() = paletteState.value.accentInk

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
    const val stateCrossfadeMs = 220
    const val orbMorphMs = 240
    const val stepRiseMs = 200
    const val stepStaggerMs = 60
    const val hudChatTransitionMs = 260
    const val pushedSlideMs = 260
    const val pressMs = 120
    const val confirmSheetMs = 240
    const val confirmAutoCancelMs = 8000L

    const val idlePulseMs = 4000
    const val listeningPulseMs = 1400
    const val thinkingRevMs = 900
    const val actingFlashMs = 180
    const val speakingTickMs = 220
    const val activeStepShimmerMs = 600
}

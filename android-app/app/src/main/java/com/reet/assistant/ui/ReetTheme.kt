package com.reet.assistant.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class AppThemeMode(val prefValue: String, val label: String) {
    DARK("dark", "Obsidian Black"),
    SYSTEM("system", "Auto"),
    LIGHT("light", "White Glass");

    companion object {
        fun fromPref(raw: String): AppThemeMode {
            return entries.firstOrNull { it.prefValue == raw } ?: DARK
        }
    }
}

data class ReetGlassPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val orbA: Color,
    val orbB: Color,
    val orbC: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val glassBorderStart: Color,
    val glassBorderMid: Color,
    val glassBorderEnd: Color,
    val buttonTop: Color,
    val buttonBottom: Color,
    val buttonText: Color,
    val waterTabActiveTop: Color,
    val waterTabActiveBottom: Color,
    val userBubbleTint: Color,
    val userBubbleText: Color,
    val assistantBubbleTint: Color,
    val bannerTint: Color,
    val bannerText: Color,
    val confirmTint: Color,
    val confirmTitle: Color,
    val confirmBody: Color,
    val attachmentTint: Color,
    val drawerContainer: Color,
    val inlineCodeBg: Color,
)

val LightGlassPalette = ReetGlassPalette(
    isDark = false,
    bgTop = Color(0xFFFFFFFF),
    bgMid = Color(0xFFF3F8FF),
    bgBottom = Color(0xFFEEF6FD),
    orbA = Color(0xFFBAE6FD).copy(alpha = 0.55f),
    orbB = Color(0xFFDDD6FE).copy(alpha = 0.42f),
    orbC = Color(0xFFCCFBF1).copy(alpha = 0.55f),
    glassTop = Color.White.copy(alpha = 0.86f),
    glassBottom = Color.White.copy(alpha = 0.58f),
    glassBorderStart = Color.White.copy(alpha = 0.98f),
    glassBorderMid = Color.White.copy(alpha = 0.45f),
    glassBorderEnd = Color(0xFF93C5FD).copy(alpha = 0.52f),
    buttonTop = Color.White.copy(alpha = 0.92f),
    buttonBottom = Color(0xFFE0F2FE).copy(alpha = 0.72f),
    buttonText = Color(0xFF0F172A),
    waterTabActiveTop = Color.White.copy(alpha = 0.96f),
    waterTabActiveBottom = Color(0xFFDDF3FF).copy(alpha = 0.88f),
    userBubbleTint = Color(0xFFDDF3FF),
    userBubbleText = Color(0xFF0C4A6E),
    assistantBubbleTint = Color.White,
    bannerTint = Color(0xFFE0F2FE),
    bannerText = Color(0xFF0C4A6E),
    confirmTint = Color(0xFFFEF3C7),
    confirmTitle = Color(0xFF78350F),
    confirmBody = Color(0xFF451A03),
    attachmentTint = Color(0xFFCCFBF1),
    drawerContainer = Color(0xFFF6FAFF).copy(alpha = 0.96f),
    inlineCodeBg = Color(0xFFBAE6FD).copy(alpha = 0.45f),
)

val DarkGlassPalette = ReetGlassPalette(
    isDark = true,
    bgTop = Color(0xFF000000),
    bgMid = Color(0xFF050507),
    bgBottom = Color(0xFF09090C),
    orbA = Color(0xFF1E293B).copy(alpha = 0.22f),
    orbB = Color(0xFF10A37F).copy(alpha = 0.11f),
    orbC = Color(0xFF27272A).copy(alpha = 0.22f),
    glassTop = Color(0xFF16161B).copy(alpha = 0.94f),
    glassBottom = Color(0xFF101014).copy(alpha = 0.90f),
    glassBorderStart = Color.White.copy(alpha = 0.16f),
    glassBorderMid = Color.White.copy(alpha = 0.08f),
    glassBorderEnd = Color.White.copy(alpha = 0.04f),
    buttonTop = Color(0xFF1F1F26).copy(alpha = 0.96f),
    buttonBottom = Color(0xFF141419).copy(alpha = 0.92f),
    buttonText = Color(0xFFF5F5F7),
    waterTabActiveTop = Color(0xFF282831),
    waterTabActiveBottom = Color(0xFF1C1C23),
    userBubbleTint = Color(0xFF232329),
    userBubbleText = Color(0xFFF7F7F8),
    assistantBubbleTint = Color(0xFF111115),
    bannerTint = Color(0xFF18181D),
    bannerText = Color(0xFFF4F4F5),
    confirmTint = Color(0xFF291D09),
    confirmTitle = Color(0xFFFCD34D),
    confirmBody = Color(0xFFFEF3C7),
    attachmentTint = Color(0xFF14241F),
    drawerContainer = Color(0xFF0A0A0D).copy(alpha = 0.98f),
    inlineCodeBg = Color(0xFF272730),
)

val LocalGlassPalette = staticCompositionLocalOf { LightGlassPalette }

private val ReetWhiteGlassColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDF3FF),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF134E4A),
    background = Color(0xFFF6FAFF),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF8FBFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEAF2FC),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
)

private val ReetDarkGlassColors = darkColorScheme(
    primary = Color(0xFF10A37F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF152A24),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF022C22),
    secondaryContainer = Color(0xFF122620),
    onSecondaryContainer = Color(0xFFA7F3D0),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF111115),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF1C1C22),
    onSurfaceVariant = Color(0xFFA1A1AA),
    outline = Color(0xFF3F3F46),
    error = Color(0xFFF87171),
)

@Composable
fun resolveIsDarkGlass(themeMode: AppThemeMode): Boolean {
    return when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
}

@Composable
fun ReetTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val isDark = resolveIsDarkGlass(themeMode)
    val palette = if (isDark) DarkGlassPalette else LightGlassPalette
    val colorScheme = if (isDark) ReetDarkGlassColors else ReetWhiteGlassColors

    CompositionLocalProvider(LocalGlassPalette provides palette) {
        MaterialTheme(colorScheme = colorScheme) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
                content()
            }
        }
    }
}

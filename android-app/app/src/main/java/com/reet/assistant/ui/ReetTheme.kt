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
    SYSTEM("system", "Auto"),
    LIGHT("light", "White Glass"),
    DARK("dark", "Dark Glass");

    companion object {
        fun fromPref(raw: String): AppThemeMode {
            return entries.firstOrNull { it.prefValue == raw } ?: SYSTEM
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
    bgTop = Color(0xFF050A14),
    bgMid = Color(0xFF0A1326),
    bgBottom = Color(0xFF081424),
    orbA = Color(0xFF0EA5E9).copy(alpha = 0.28f),
    orbB = Color(0xFF8B5CF6).copy(alpha = 0.24f),
    orbC = Color(0xFF14B8A6).copy(alpha = 0.24f),
    glassTop = Color(0xFF1E293B).copy(alpha = 0.78f),
    glassBottom = Color(0xFF0F172A).copy(alpha = 0.58f),
    glassBorderStart = Color.White.copy(alpha = 0.34f),
    glassBorderMid = Color.White.copy(alpha = 0.12f),
    glassBorderEnd = Color(0xFF38BDF8).copy(alpha = 0.42f),
    buttonTop = Color(0xFF1E293B).copy(alpha = 0.90f),
    buttonBottom = Color(0xFF0F172A).copy(alpha = 0.76f),
    buttonText = Color.White,
    waterTabActiveTop = Color(0xFF1E3A5F).copy(alpha = 0.94f),
    waterTabActiveBottom = Color(0xFF0C4A6E).copy(alpha = 0.86f),
    userBubbleTint = Color(0xFF0C4A6E),
    userBubbleText = Color.White,
    assistantBubbleTint = Color(0xFF1E293B),
    bannerTint = Color(0xFF0C4A6E),
    bannerText = Color.White,
    confirmTint = Color(0xFF451A03),
    confirmTitle = Color(0xFFFDE68A),
    confirmBody = Color(0xFFFEF3C7),
    attachmentTint = Color(0xFF134E4A),
    drawerContainer = Color(0xFF0B1324).copy(alpha = 0.96f),
    inlineCodeBg = Color(0xFF0284C7).copy(alpha = 0.35f),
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
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF041E30),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF134E4A),
    onSecondaryContainer = Color(0xFFCCFBF1),
    background = Color(0xFF070D19),
    onBackground = Color.White,
    surface = Color(0xFF0F172A),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF64748B),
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
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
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

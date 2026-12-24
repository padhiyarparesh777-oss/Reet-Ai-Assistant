package com.reet.reetu2.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.reet.reetu2.core.AccentColor
import com.reet.reetu2.core.ThemeMode

/** Accent palettes. Each accent keeps the same contrast behaviour in light/dark. */
data class AccentPalette(
    val primary: Color,
    val primaryDark: Color,
    val container: Color,
    val containerDark: Color,
)

fun AccentColor.palette(): AccentPalette = when (this) {
    AccentColor.BLUE -> AccentPalette(Color(0xFF2563EB), Color(0xFF3B82F6), Color(0xFFDBEAFE), Color(0xFF1E3A8A))
    AccentColor.INDIGO -> AccentPalette(Color(0xFF4F46E5), Color(0xFF6366F1), Color(0xFFE0E7FF), Color(0xFF312E81))
    AccentColor.TEAL -> AccentPalette(Color(0xFF0D9488), Color(0xFF14B8A6), Color(0xFFCCFBF1), Color(0xFF134E4A))
    AccentColor.VIOLET -> AccentPalette(Color(0xFF7C3AED), Color(0xFF8B5CF6), Color(0xFFEDE9FE), Color(0xFF4C1D95))
    AccentColor.ROSE -> AccentPalette(Color(0xFFE11D48), Color(0xFFF43F5E), Color(0xFFFFE4E6), Color(0xFF881337))
    AccentColor.AMBER -> AccentPalette(Color(0xFFB45309), Color(0xFFF59E0B), Color(0xFFFEF3C7), Color(0xFF78350F))
}

private val Ink = Color(0xFF0F172A)
private val InkSoft = Color(0xFF475569)
private val SurfaceLight = Color(0xFFFFFFFF)
private val BackgroundLight = Color(0xFFF7F8FA)
private val OutlineLight = Color(0xFFE2E8F0)

private val NightBg = Color(0xFF000000)
private val NightSurface = Color(0xFF0B0E14)
private val NightSurfaceHigh = Color(0xFF141A24)
private val OutlineDark = Color(0xFF232B3A)

@Composable
fun ReetTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accent: AccentColor = AccentColor.BLUE,
    fontScale: Float = 1.0f,
    animations: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = accent.palette()

    val colorScheme = if (dark) {
        darkColorScheme(
            primary = palette.primaryDark,
            onPrimary = Color.White,
            primaryContainer = palette.containerDark,
            onPrimaryContainer = Color(0xFFDBEAFE),
            secondary = Color(0xFF94A3B8),
            background = NightBg,
            onBackground = Color(0xFFE2E8F0),
            surface = NightSurface,
            onSurface = Color(0xFFE2E8F0),
            surfaceVariant = NightSurfaceHigh,
            onSurfaceVariant = Color(0xFF94A3B8),
            surfaceContainer = NightSurface,
            surfaceContainerHigh = NightSurfaceHigh,
            surfaceContainerHighest = Color(0xFF1B2230),
            outline = OutlineDark,
            outlineVariant = Color(0xFF171D28),
            error = Color(0xFFF87171),
            onError = Color(0xFF450A0A),
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = Color.White,
            primaryContainer = palette.container,
            onPrimaryContainer = palette.containerDark,
            secondary = InkSoft,
            background = BackgroundLight,
            onBackground = Ink,
            surface = SurfaceLight,
            onSurface = Ink,
            surfaceVariant = Color(0xFFF1F5F9),
            onSurfaceVariant = InkSoft,
            surfaceContainer = Color(0xFFF8FAFC),
            surfaceContainerHigh = Color(0xFFF1F5F9),
            surfaceContainerHighest = Color(0xFFE2E8F0),
            outline = OutlineLight,
            outlineVariant = Color(0xFFEDF1F6),
            error = Color(0xFFDC2626),
            onError = Color.White,
        )
    }

    val base = Typography()
    val scaled = fontScale.coerceIn(0.85f, 1.3f)
    val typography = Typography(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
        bodyLarge = base.bodyLarge.copy(fontSize = (17 * scaled).sp, lineHeight = (26 * scaled).sp),
        bodyMedium = base.bodyMedium.copy(fontSize = (15 * scaled).sp, lineHeight = (23 * scaled).sp),
        bodySmall = base.bodySmall.copy(fontSize = (13 * scaled).sp, lineHeight = (19 * scaled).sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium),
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = androidx.compose.material3.Shapes(
            extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
            small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
            extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        ),
    ) {
        CompositionLocalProviderAnimations(animations, colorScheme.onBackground) {
            content()
        }
    }
}

@Composable
private fun CompositionLocalProviderAnimations(
    enable: Boolean,
    contentColor: Color,
    content: @Composable () -> Unit,
) {
    // Exposed through a local so screens can skip transitions when requested,
    // and ensure root containers without a Surface inherit theme foreground contrast.
    androidx.compose.runtime.CompositionLocalProvider(
        LocalAnimationsEnabled provides enable,
        LocalContentColor provides contentColor,
        content = content,
    )
}

val LocalAnimationsEnabled = androidx.compose.runtime.staticCompositionLocalOf { true }

// Shared text styles used by markdown and chat rows.
val InlineCodeStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 14.sp,
    background = Color(0x2864748B),
)

val MonospaceBlockStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 19.sp,
)

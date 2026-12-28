package com.reet.reetu2.ui.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.compose.foundation.shape.RoundedCornerShape
import com.reet.reetu2.core.AccentColor
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.ThemeMode

@Immutable
data class ReetuTypographyTokens(
    val display: TextStyle,
    val title: TextStyle,
    val section: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
    val meta: TextStyle,
    val mono: TextStyle,
    val hudState: TextStyle,
)

private fun buildReetuTypography(scale: Float): ReetuTypographyTokens {
    val s = scale.coerceIn(0.85f, 1.3f)
    return ReetuTypographyTokens(
        display = TextStyle(
            fontSize = (30f * s).sp,
            lineHeight = (38f * s).sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.4f).sp,
            color = ReetuColors.textPrimary,
        ),
        title = TextStyle(
            fontSize = (22f * s).sp,
            lineHeight = (30f * s).sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.2f).sp,
            color = ReetuColors.textPrimary,
        ),
        section = TextStyle(
            fontSize = (12f * s).sp,
            lineHeight = (16f * s).sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.0.sp,
            color = ReetuColors.textSecondary,
        ),
        body = TextStyle(
            fontSize = (16f * s).sp,
            lineHeight = (25f * s).sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
            color = ReetuColors.textPrimary,
        ),
        bodySmall = TextStyle(
            fontSize = (14f * s).sp,
            lineHeight = (22f * s).sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
            color = ReetuColors.textSecondary,
        ),
        label = TextStyle(
            fontSize = (13f * s).sp,
            lineHeight = (18f * s).sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            color = ReetuColors.textPrimary,
        ),
        meta = TextStyle(
            fontSize = (12f * s).sp,
            lineHeight = (16f * s).sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
            color = ReetuColors.textSecondary,
        ),
        mono = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = (13f * s).sp,
            lineHeight = (20f * s).sp,
            fontWeight = FontWeight.Normal,
            fontFeatureSettings = "tnum",
            color = ReetuColors.textPrimary,
        ),
        hudState = TextStyle(
            fontSize = (13f * s).sp,
            lineHeight = (18f * s).sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.4.sp,
            color = ReetuColors.textSecondary,
        ),
    )
}

private fun buildReetuColorScheme(pinkTheme: Boolean) = if (pinkTheme) {
    lightColorScheme(
        primary = ReetuColors.accent,
        onPrimary = ReetuColors.accentInk,
        primaryContainer = ReetuColors.accentSoft,
        onPrimaryContainer = ReetuColors.textPrimary,
        secondary = ReetuColors.textSecondary,
        onSecondary = ReetuColors.bg,
        secondaryContainer = ReetuColors.surface2,
        onSecondaryContainer = ReetuColors.textPrimary,
        tertiary = ReetuColors.accent,
        onTertiary = ReetuColors.accentInk,
        background = ReetuColors.bg,
        onBackground = ReetuColors.textPrimary,
        surface = ReetuColors.surface1,
        onSurface = ReetuColors.textPrimary,
        surfaceVariant = ReetuColors.surface2,
        onSurfaceVariant = ReetuColors.textSecondary,
        surfaceContainerLowest = ReetuColors.bg,
        surfaceContainerLow = ReetuColors.surface1,
        surfaceContainer = ReetuColors.surface1,
        surfaceContainerHigh = ReetuColors.surface2,
        surfaceContainerHighest = ReetuColors.surface3,
        outline = ReetuColors.hairline,
        outlineVariant = ReetuColors.hairline,
        error = ReetuColors.danger,
        onError = Color(0xFFFFFFFF),
        errorContainer = ReetuColors.danger.copy(alpha = 0.14f),
        onErrorContainer = ReetuColors.danger,
        scrim = ReetuColors.scrim,
    )
} else {
    darkColorScheme(
        primary = ReetuColors.accent,
        onPrimary = ReetuColors.accentInk,
        primaryContainer = ReetuColors.accentSoft,
        onPrimaryContainer = ReetuColors.accent,
        secondary = ReetuColors.textSecondary,
        onSecondary = ReetuColors.bg,
        secondaryContainer = ReetuColors.surface2,
        onSecondaryContainer = ReetuColors.textPrimary,
        tertiary = ReetuColors.accent,
        onTertiary = ReetuColors.accentInk,
        background = ReetuColors.bg,
        onBackground = ReetuColors.textPrimary,
        surface = ReetuColors.surface1,
        onSurface = ReetuColors.textPrimary,
        surfaceVariant = ReetuColors.surface2,
        onSurfaceVariant = ReetuColors.textSecondary,
        surfaceContainerLowest = ReetuColors.bg,
        surfaceContainerLow = ReetuColors.surface1,
        surfaceContainer = ReetuColors.surface1,
        surfaceContainerHigh = ReetuColors.surface2,
        surfaceContainerHighest = ReetuColors.surface3,
        outline = ReetuColors.hairline,
        outlineVariant = ReetuColors.hairline,
        error = ReetuColors.danger,
        onError = Color(0xFF2E0808),
        errorContainer = ReetuColors.danger.copy(alpha = 0.14f),
        onErrorContainer = ReetuColors.danger,
        scrim = ReetuColors.scrim,
    )
}

@Composable
fun ReetuTheme(
    fontScale: Float = 1.0f,
    animations: Boolean = true,
    pinkTheme: Boolean = ReetuColors.isPinkTheme,
    jarvisCyberTheme: Boolean = false,
    activeAgent: AgentId = AgentId.REET,
    content: @Composable () -> Unit,
) {
    val effectivePink = pinkTheme && !jarvisCyberTheme
    val context = LocalContext.current
    val systemAnimatorScale = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }
    val effectiveAnimations = animations && systemAnimatorScale > 0f
    val cyberMix by animateFloatAsState(
        targetValue = if (activeAgent == AgentId.JARVIS) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (effectiveAnimations && jarvisCyberTheme) 560 else 0,
            easing = FastOutSlowInEasing,
        ),
        label = "agentPaletteMix",
    )
    if (jarvisCyberTheme) {
        ReetuColors.applyCyberMix(
            mix = cyberMix,
            activeAgent = activeAgent,
            jarvisCyberTheme = true,
        )
    } else {
        ReetuColors.applyTheme(
            pinkTheme = effectivePink,
            jarvisCyberTheme = false,
            activeAgent = activeAgent,
        )
    }
    val tokens = remember(fontScale, effectivePink, jarvisCyberTheme, activeAgent) { buildReetuTypography(fontScale) }
    val colorScheme = remember(effectivePink, jarvisCyberTheme, activeAgent) { buildReetuColorScheme(effectivePink) }

    val base = Typography()
    val materialTypography = Typography(
        displaySmall = tokens.display,
        headlineMedium = tokens.display,
        headlineSmall = tokens.title,
        titleLarge = tokens.title,
        titleMedium = tokens.title.copy(
            fontSize = (18f * fontScale.coerceIn(0.85f, 1.3f)).sp,
            lineHeight = (24f * fontScale.coerceIn(0.85f, 1.3f)).sp,
        ),
        titleSmall = tokens.body.copy(fontWeight = FontWeight.Medium),
        bodyLarge = tokens.body,
        bodyMedium = tokens.bodySmall,
        bodySmall = tokens.meta,
        labelLarge = tokens.label,
        labelMedium = tokens.meta,
        labelSmall = tokens.section,
        displayLarge = base.displayLarge.copy(color = ReetuColors.textPrimary),
        displayMedium = base.displayMedium.copy(color = ReetuColors.textPrimary),
        headlineLarge = base.headlineLarge.copy(color = ReetuColors.textPrimary),
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = effectivePink
                isAppearanceLightNavigationBars = effectivePink
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = materialTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(ReetuRadius.sm),
            small = RoundedCornerShape(ReetuRadius.sm),
            medium = RoundedCornerShape(ReetuRadius.md),
            large = RoundedCornerShape(ReetuRadius.lg),
            extraLarge = RoundedCornerShape(ReetuRadius.xl),
        ),
    ) {
        CompositionLocalProvider(
            LocalAnimationsEnabled provides effectiveAnimations,
            LocalReetuTypography provides tokens,
            LocalContentColor provides ReetuColors.textPrimary,
            content = content,
        )
    }
}

/** Compat wrapper preserving existing call sites while enforcing the Reetu2.0 Obsidian Gold theme. */
@Composable
fun ReetTheme(
    @Suppress("UNUSED_PARAMETER") themeMode: ThemeMode = ThemeMode.DARK,
    @Suppress("UNUSED_PARAMETER") accent: AccentColor = AccentColor.BLUE,
    fontScale: Float = 1.0f,
    animations: Boolean = true,
    content: @Composable () -> Unit,
) {
    ReetuTheme(
        fontScale = fontScale,
        animations = animations,
        content = content,
    )
}

val LocalAnimationsEnabled = staticCompositionLocalOf { true }
val LocalReetuTypography = staticCompositionLocalOf { buildReetuTypography(1.0f) }

val InlineCodeStyle: TextStyle
    get() = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        background = ReetuColors.surface2,
        color = ReetuColors.textPrimary,
    )

val MonospaceBlockStyle: TextStyle
    get() = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
        color = ReetuColors.textPrimary,
    )

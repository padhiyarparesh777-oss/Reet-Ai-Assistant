package com.reet.assistant.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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

@Composable
fun ReetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ReetWhiteGlassColors,
        content = content,
    )
}

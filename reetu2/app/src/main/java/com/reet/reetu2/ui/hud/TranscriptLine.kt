package com.reet.reetu2.ui.hud

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion
import com.reet.reetu2.ui.theme.ReetuSpacing

@Composable
fun TranscriptLine(
    text: String,
    isSecondary: Boolean,
    modifier: Modifier = Modifier,
) {
    val type = LocalReetuTypography.current
    val animations = LocalAnimationsEnabled.current
    val fontScale = LocalDensity.current.fontScale
    val maxLines = if (fontScale > 1.15f) 3 else 2

    AnimatedContent(
        targetState = text to isSecondary,
        transitionSpec = {
            if (!animations) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                fadeIn(tween(ReetuMotion.stateCrossfadeMs)) togetherWith
                    fadeOut(tween(ReetuMotion.stateCrossfadeMs))
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ReetuSpacing.lg),
        label = "transcriptLine",
    ) { (value, muted) ->
        if (value.isNotBlank()) {
            Text(
                text = value,
                style = type.body,
                color = if (muted) ReetuColors.textPrimary.copy(alpha = 0.60f) else ReetuColors.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

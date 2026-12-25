package com.reet.reetu2.ui.hud

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion

@Composable
fun StateLabel(
    state: OrbState,
    hasTranscript: Boolean,
    modifier: Modifier = Modifier,
    actingHint: String = "",
) {
    val type = LocalReetuTypography.current
    val animations = LocalAnimationsEnabled.current

    val label = when (state) {
        OrbState.IDLE -> if (hasTranscript) "READY" else "TAP TO TALK"
        OrbState.LISTENING -> "LISTENING"
        OrbState.THINKING -> "THINKING…"
        OrbState.ACTING -> actingHint.ifBlank { "ACTING" }.uppercase()
        OrbState.SPEAKING -> "SPEAKING"
    }
    val color = when (state) {
        OrbState.LISTENING, OrbState.ACTING, OrbState.SPEAKING -> ReetuColors.energyGold
        OrbState.THINKING -> ReetuColors.textPrimary
        OrbState.IDLE -> ReetuColors.textSecondary
    }

    AnimatedContent(
        targetState = label to color,
        transitionSpec = {
            if (!animations) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                fadeIn(tween(ReetuMotion.stateCrossfadeMs)) togetherWith
                    fadeOut(tween(ReetuMotion.stateCrossfadeMs))
            }
        },
        modifier = modifier,
        label = "hudStateLabel",
    ) { (text, tint) ->
        Text(
            text = text,
            style = type.hudState,
            color = tint,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

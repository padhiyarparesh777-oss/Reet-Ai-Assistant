package com.reet.reetu2.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion

@Composable
fun MicButton(
    orbState: OrbState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
) {
    val animations = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val isStopMode = orbState == OrbState.LISTENING ||
        orbState == OrbState.SPEAKING ||
        orbState == OrbState.THINKING ||
        orbState == OrbState.ANALYZING_SCREEN ||
        orbState == OrbState.ACTING

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(durationMillis = if (animations) ReetuMotion.pressMs else 0),
        label = "micPressScale",
    )
    val containerColor by animateColorAsState(
        targetValue = if (isStopMode) ReetuColors.surface2 else ReetuColors.accent,
        animationSpec = tween(durationMillis = if (animations) ReetuMotion.stateCrossfadeMs else 0),
        label = "micContainer",
    )
    val contentTint by animateColorAsState(
        targetValue = if (isStopMode) ReetuColors.accent else ReetuColors.accentInk,
        animationSpec = tween(durationMillis = if (animations) ReetuMotion.stateCrossfadeMs else 0),
        label = "micTint",
    )
    val border = if (isStopMode) {
        BorderStroke(1.5.dp, ReetuColors.accent)
    } else {
        null
    }

    val cd = when (orbState) {
        OrbState.IDLE -> "Tap to talk to Reetu"
        OrbState.LISTENING -> "Stop listening"
        OrbState.THINKING -> "Cancel request"
        OrbState.ANALYZING_SCREEN -> "Cancel screen analysis"
        OrbState.ACTING -> "Cancel action"
        OrbState.SPEAKING -> "Interrupt speaking"
        OrbState.SUCCESS -> "Done — tap to talk again"
        OrbState.ERROR -> "Tap to retry with Reetu"
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = containerColor,
        border = border,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics {
                role = Role.Button
                contentDescription = cd
            },
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isStopMode) Icons.Outlined.Stop else Icons.Outlined.Mic,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

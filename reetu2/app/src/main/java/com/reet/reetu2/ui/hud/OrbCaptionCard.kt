package com.reet.reetu2.ui.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.ui.theme.ReetuColors
import kotlinx.coroutines.delay

/**
 * Transient Obsidian Gold caption card for the HUD: live spoken text (gold),
 * streamed/final reply (white) and a muted status line. It never stays on
 * screen indefinitely: after the orb becomes idle it hides 10s after the last
 * caption update, or immediately when the caption bus is cleared.
 */
@Composable
fun OrbCaptionCard(
    caption: OrbCaptionState,
    active: Boolean,
    modifier: Modifier = Modifier,
    darkJarvisStyle: Boolean = false,
) {
    val idleHideMs = OrbCaptionPolicy.IDLE_HIDE_MS
    var visible by remember { mutableStateOf(false) }
    var lastActiveWallMs by remember { mutableLongStateOf(0L) }
    var lastShownSeq by remember { mutableIntStateOf(-1) }

    LaunchedEffect(caption.seq, caption.updatedAtMs, caption.isEmpty, active) {
        if (caption.isEmpty) {
            visible = false
            lastActiveWallMs = 0L
            lastShownSeq = -1
            return@LaunchedEffect
        }
        val now = System.currentTimeMillis()
        val isNewCaption = lastShownSeq != caption.seq
        if (!active && isNewCaption) {
            // Fresh composition (navigation/rotation): never resurrect a caption that
            // already outlived its idle window just because the card was recreated.
            val remaining = OrbCaptionPolicy.remainingMs(caption, now, keepsAlive = false, idleHideMs = idleHideMs)
            if (remaining <= 0L) {
                visible = false
                lastActiveWallMs = 0L
                if (OrbCaptionBus.state.value.seq == caption.seq) OrbCaptionBus.clear()
                return@LaunchedEffect
            }
            lastActiveWallMs = now - (idleHideMs - remaining)
        } else {
            if (isNewCaption || active) lastActiveWallMs = now
        }
        lastShownSeq = caption.seq
        visible = true
        val shownSeq = caption.seq
        while (true) {
            if (active) lastActiveWallMs = System.currentTimeMillis()
            val idleFor = (System.currentTimeMillis() - lastActiveWallMs).coerceAtLeast(0L)
            if (!active && idleFor >= idleHideMs) break
            val waitMs = if (active) 500L else (idleHideMs - idleFor).coerceAtLeast(150L)
            delay(waitMs)
        }
        if (caption.seq == shownSeq) {
            visible = false
            if (OrbCaptionBus.state.value.seq == shownSeq) OrbCaptionBus.clear()
        }
    }

    if (!visible || caption.isEmpty) return

    val shape = RoundedCornerShape(18.dp)
    val cardBg = if (darkJarvisStyle) ReetuColors.hudCardBg.copy(alpha = 0.94f) else ReetuColors.surface1.copy(alpha = 0.94f)
    val borderColor = when {
        darkJarvisStyle -> ReetuColors.hudCyan.copy(alpha = 0.62f)
        ReetuColors.isPinkTheme -> ReetuColors.hairline
        else -> ReetuColors.energyGold.copy(alpha = 0.34f)
    }
    val utteranceColor = when {
        darkJarvisStyle -> ReetuColors.hudAmber
        ReetuColors.isPinkTheme -> ReetuColors.accent
        else -> ReetuColors.energyGold
    }
    val replyColor = ReetuColors.textPrimary
    val statusColor = if (darkJarvisStyle) ReetuColors.hudCyan.copy(alpha = 0.78f) else ReetuColors.textSecondary
    Column(
        modifier = modifier
            .widthIn(max = 460.dp)
            .background(cardBg, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (caption.utterance.isNotBlank()) {
            Text(
                text = caption.utterance,
                color = utteranceColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (caption.reply.isNotBlank()) {
            Text(
                text = caption.reply,
                color = replyColor,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (caption.status.isNotBlank()) {
            Text(
                text = caption.status,
                color = statusColor,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

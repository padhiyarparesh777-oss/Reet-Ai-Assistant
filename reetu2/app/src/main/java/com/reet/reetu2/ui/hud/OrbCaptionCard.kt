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

private const val CAPTION_IDLE_HIDE_MS = 10_000L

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
) {
    var visible by remember { mutableStateOf(false) }
    var lastActiveWallMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(caption.seq, caption.updatedAtMs, caption.isEmpty, active) {
        if (caption.isEmpty) {
            visible = false
            lastActiveWallMs = 0L
            return@LaunchedEffect
        }
        visible = true
        lastActiveWallMs = System.currentTimeMillis()
        val shownSeq = caption.seq
        while (true) {
            if (active) lastActiveWallMs = System.currentTimeMillis()
            val idleFor = (System.currentTimeMillis() - lastActiveWallMs).coerceAtLeast(0L)
            if (!active && idleFor >= CAPTION_IDLE_HIDE_MS) break
            val waitMs = if (active) 500L else (CAPTION_IDLE_HIDE_MS - idleFor).coerceAtLeast(150L)
            delay(waitMs)
        }
        if (caption.seq == shownSeq) visible = false
    }

    if (!visible || caption.isEmpty) return

    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .widthIn(max = 460.dp)
            .background(Color(0xD90A0A0A), shape)
            .border(1.dp, ReetuColors.energyGold.copy(alpha = 0.34f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (caption.utterance.isNotBlank()) {
            Text(
                text = caption.utterance,
                color = ReetuColors.energyGold,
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
                color = ReetuColors.textPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (caption.status.isNotBlank()) {
            Text(
                text = caption.status,
                color = ReetuColors.textSecondary,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

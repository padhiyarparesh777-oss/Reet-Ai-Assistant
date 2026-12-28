package com.reet.reetu2.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.audio.CoreAudioAnalysis
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.ui.hud.OrbCaptionState
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.ReetuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.sin

private enum class AssistantStatusStage(val label: String, val icon: ImageVector) {
    LISTENING("Listening", Icons.Outlined.Mic),
    THINKING("Thinking", Icons.Outlined.Psychology),
    PROCESSING("Processing", Icons.Outlined.Memory),
    SPEAKING("Speaking", Icons.Outlined.GraphicEq),
    READY("Ready", Icons.Outlined.CheckCircle),
}

private fun stageForOrbState(state: OrbState): AssistantStatusStage = when (state) {
    OrbState.LISTENING -> AssistantStatusStage.LISTENING
    OrbState.THINKING -> AssistantStatusStage.THINKING
    OrbState.ANALYZING_SCREEN, OrbState.ACTING -> AssistantStatusStage.PROCESSING
    OrbState.SPEAKING -> AssistantStatusStage.SPEAKING
    OrbState.IDLE, OrbState.SUCCESS, OrbState.ERROR -> AssistantStatusStage.READY
}

/**
 * Live AI Assistant Status panel showing Listening / Thinking / Processing / Speaking / Ready,
 * a real audio-reactive microphone & TTS waveform, live transcript/caption, and Mic/Stop control.
 */
@Composable
fun AssistantStatusPanel(
    orbState: OrbState,
    rmsLevel: Float,
    caption: OrbCaptionState,
    compact: Boolean = false,
    onPrimaryMicTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeStage = stageForOrbState(orbState)
    val isBusy = orbState != OrbState.IDLE && orbState != OrbState.SUCCESS && orbState != OrbState.ERROR

    val statusHeadline = when (orbState) {
        OrbState.LISTENING -> "Listening..."
        OrbState.THINKING -> "Thinking..."
        OrbState.ANALYZING_SCREEN -> "Reading screen..."
        OrbState.ACTING -> "Executing..."
        OrbState.SPEAKING -> "Speaking..."
        OrbState.SUCCESS -> "Completed"
        OrbState.ERROR -> "Attention needed"
        OrbState.IDLE -> "Ready"
    }
    val subLine = when {
        caption.utterance.isNotBlank() && orbState == OrbState.LISTENING -> caption.utterance
        caption.reply.isNotBlank() && (orbState == OrbState.SPEAKING || !caption.isEmpty) -> caption.reply
        caption.status.isNotBlank() -> caption.status
        orbState == OrbState.LISTENING -> "Speak now, I'm here."
        orbState == OrbState.THINKING -> "Routing through neural core..."
        orbState == OrbState.ANALYZING_SCREEN || orbState == OrbState.ACTING -> "Running phone tool action..."
        orbState == OrbState.SPEAKING -> "Audio output synchronized..."
        else -> "Tap mic or say wake word"
    }

    HudPanelFrame(
        title = "AI Assistant Status",
        icon = Icons.Outlined.GraphicEq,
        badgeText = if (orbState == OrbState.ERROR) "ISSUE" else activeStage.label.uppercase(),
        badgeColor = when (orbState) {
            OrbState.ERROR -> ReetuColors.danger
            OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING -> ReetuColors.hudAmber
            OrbState.LISTENING, OrbState.SPEAKING -> ReetuColors.hudGreen
            else -> ReetuColors.hudCyan
        },
        liveDot = isBusy,
        modifier = modifier,
    ) {
        // 5-stage indicator strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AssistantStatusStage.entries.forEach { stage ->
                val selected = activeStage == stage
                val stageColor = when {
                    !selected -> ReetuColors.textMuted
                    orbState == OrbState.ERROR && stage == AssistantStatusStage.READY -> ReetuColors.danger
                    stage == AssistantStatusStage.LISTENING || stage == AssistantStatusStage.SPEAKING -> ReetuColors.hudGreen
                    stage == AssistantStatusStage.THINKING || stage == AssistantStatusStage.PROCESSING -> ReetuColors.hudAmber
                    else -> ReetuColors.hudCyan
                }
                val bg = if (selected) stageColor.copy(alpha = 0.16f) else ReetuColors.hudRowBg
                val border = if (selected) stageColor.copy(alpha = 0.85f) else ReetuColors.hairline.copy(alpha = 0.55f)
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = bg,
                    border = BorderStroke(if (selected) 1.dp else 0.6.dp, border),
                    modifier = Modifier.weight(1f),
                ) {
                    if (compact) {
                        Row(
                            modifier = Modifier.padding(vertical = 4.dp, horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                        ) {
                            Icon(
                                imageVector = stage.icon,
                                contentDescription = stage.label,
                                tint = stageColor,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = stage.label,
                                color = if (selected) ReetuColors.textPrimary else ReetuColors.textMuted,
                                fontSize = 8.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.padding(vertical = 5.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = stage.icon,
                                contentDescription = stage.label,
                                tint = stageColor,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stage.label,
                                color = if (selected) ReetuColors.textPrimary else ReetuColors.textMuted,
                                fontSize = 9.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Real animated waveform + status text + Mic/Stop orb button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LiveMicWaveform(
                orbState = orbState,
                rmsLevel = rmsLevel,
                modifier = Modifier
                    .weight(1f)
                    .height(if (compact) 28.dp else 40.dp),
            )
            Column(
                modifier = Modifier.width(if (compact) 96.dp else 120.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = statusHeadline,
                    color = if (orbState == OrbState.ERROR) ReetuColors.danger else ReetuColors.hudGreen,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
                Text(
                    text = subLine,
                    color = ReetuColors.textSecondary,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            JarvisMicControlButton(
                orbState = orbState,
                onClick = onPrimaryMicTap,
                sizeDp = if (compact) 40 else 46,
            )
        }
    }
}

/**
 * 36-bar spectrum waveform synchronized with real Microphone RMS when LISTENING,
 * real TTS Audio Visualizer FFT/RMS when SPEAKING, harmonic pulse when THINKING/PROCESSING,
 * and calm baseline when READY.
 */
@Composable
fun LiveMicWaveform(
    orbState: OrbState,
    rmsLevel: Float,
    modifier: Modifier = Modifier,
) {
    val animations = LocalAnimationsEnabled.current
    val barCount = 34
    val bars = remember {
        mutableStateListOf<Float>().apply { repeat(barCount) { add(0.06f) } }
    }

    LaunchedEffect(orbState, animations) {
        if (!animations) {
            for (i in 0 until barCount) bars[i] = 0.08f
            return@LaunchedEffect
        }
        var t = 0f
        while (isActive) {
            val snap = OrbAudioBus.snapshot()
            val dt = 0.045f
            t += dt
            val rms = rmsLevel.coerceIn(0f, 1f)
            when (orbState) {
                OrbState.LISTENING -> {
                    val live = if (snap.source == OrbAudioBus.Source.LISTENING && snap.ageMs <= 350L) {
                        maxOf(rms, snap.amplitude)
                    } else {
                        rms
                    }
                    // Shift wave outward from center / animate spectrum using real mic RMS
                    val mid = (barCount - 1) / 2f
                    for (i in 0 until barCount) {
                        val dist = abs(i - mid) / mid
                        val envelope = 1f - dist * 0.55f
                        val mod = 0.58f + 0.42f * sin(t * 14f + i * 0.65f)
                        val target = (0.08f + live * 0.92f * envelope * mod).coerceIn(0.06f, 1f)
                        bars[i] = bars[i] * 0.45f + target * 0.55f
                    }
                }
                OrbState.SPEAKING -> {
                    val livePresent = snap.source == OrbAudioBus.Source.SPEAKING && snap.ageMs <= 400L &&
                        (snap.amplitude > 0.004f || snap.bass > 0.004f || snap.mid > 0.004f)
                    val bands = if (livePresent) {
                        snap
                    } else {
                        val syn = CoreAudioAnalysis.syntheticSpeechBands(t)
                        OrbAudioBus.Snapshot(
                            source = OrbAudioBus.Source.SPEAKING,
                            amplitude = syn.amplitude,
                            bass = syn.bass,
                            mid = syn.mid,
                            treble = syn.treble,
                        )
                    }
                    for (i in 0 until barCount) {
                        val norm = i.toFloat() / (barCount - 1)
                        val bandEnergy = when {
                            norm < 0.33f -> bands.bass
                            norm < 0.68f -> bands.mid
                            else -> bands.treble
                        }
                        val wave = 0.55f + 0.45f * sin(t * 11f + i * 0.8f)
                        val target = (0.08f + (bands.amplitude * 0.45f + bandEnergy * 0.55f) * wave).coerceIn(0.06f, 1f)
                        bars[i] = bars[i] * 0.50f + target * 0.50f
                    }
                }
                OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING -> {
                    for (i in 0 until barCount) {
                        val sweep = 0.5f + 0.5f * sin(t * 7.5f - i * 0.42f)
                        val target = (0.10f + 0.36f * sweep).coerceIn(0.06f, 0.65f)
                        bars[i] = bars[i] * 0.65f + target * 0.35f
                    }
                }
                else -> {
                    for (i in 0 until barCount) {
                        val idle = 0.06f + 0.03f * (0.5f + 0.5f * sin(t * 2.2f + i * 0.4f))
                        bars[i] = bars[i] * 0.78f + idle * 0.22f
                    }
                }
            }
            delay(if (orbState == OrbState.IDLE) 120L else 45L)
        }
    }

    val cyan = ReetuColors.hudCyan
    val green = ReetuColors.hudGreen
    val amber = ReetuColors.hudAmber

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val cy = h * 0.5f
        val barW = (w / (barCount * 1.65f)).coerceIn(1.5.dp.toPx(), 4.dp.toPx())
        val step = w / barCount

        // Center baseline
        drawLine(
            color = cyan.copy(alpha = 0.22f),
            start = Offset(0f, cy),
            end = Offset(w, cy),
            strokeWidth = 0.8.dp.toPx(),
        )

        val midIdx = (barCount - 1) * 0.5f
        for (i in 0 until barCount) {
            val amp = bars[i].coerceIn(0.04f, 1f)
            val barH = maxOf(2.dp.toPx(), h * 0.90f * amp)
            val x = i * step + (step - barW) * 0.5f
            val centerRatio = 1f - (abs(i - midIdx) / midIdx)
            val col = when (orbState) {
                OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING ->
                    if (centerRatio > 0.55f) amber else cyan
                OrbState.ERROR -> ReetuColors.danger
                else -> if (centerRatio > 0.45f) green else cyan
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(col.copy(alpha = 0.95f), cyan.copy(alpha = 0.75f), col.copy(alpha = 0.95f)),
                ),
                topLeft = Offset(x, cy - barH * 0.5f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f),
            )
        }
    }
}

@Composable
private fun JarvisMicControlButton(
    orbState: OrbState,
    onClick: () -> Unit,
    sizeDp: Int,
) {
    val isStopMode = orbState == OrbState.LISTENING ||
        orbState == OrbState.SPEAKING ||
        orbState == OrbState.THINKING ||
        orbState == OrbState.ANALYZING_SCREEN ||
        orbState == OrbState.ACTING
    val ringColor = if (isStopMode) ReetuColors.hudGreen else ReetuColors.hudCyan
    val fillColor = if (isStopMode) ReetuColors.hudGreen.copy(alpha = 0.20f) else ReetuColors.hudCyan.copy(alpha = 0.16f)
    val cd = if (isStopMode) "Stop assistant" else "Tap to talk"

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = fillColor,
        border = BorderStroke(1.5.dp, ringColor),
        modifier = Modifier
            .size(sizeDp.dp)
            .semantics {
                role = Role.Button
                contentDescription = cd
            },
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isStopMode) Icons.Outlined.Stop else Icons.Outlined.Mic,
                contentDescription = null,
                tint = ringColor,
                modifier = Modifier.size((sizeDp * 0.48f).dp),
            )
        }
    }
}

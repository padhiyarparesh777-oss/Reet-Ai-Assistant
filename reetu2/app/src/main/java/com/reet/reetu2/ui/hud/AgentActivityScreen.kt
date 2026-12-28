package com.reet.reetu2.ui.hud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.agent.AgentActivityEntry
import com.reet.reetu2.agent.AgentActivityLog
import com.reet.reetu2.agent.AgentPhase
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.phone.ReetAccessibilityService
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vision.ScreenVisionBus
import com.reet.reetu2.vision.ScreenVisionStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentActivityScreen(
    agentActive: Boolean,
    activeModelLabel: String,
    onStopAgent: () -> Unit,
    onOpenPermissions: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val type = LocalReetuTypography.current
    val visionState by ScreenVisionBus.state.collectAsStateWithLifecycle()
    val entries by AgentActivityLog.entries.collectAsStateWithLifecycle()
    val accessibilityOn = ReetAccessibilityService.isEnabled()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ReetuSpacing.maxContentWidth),
        ) {
            TopBar(
                title = "Agent Console & Activity",
                onBack = onBack,
                actions = {
                    if (entries.isNotEmpty()) {
                        IconButton(onClick = { AgentActivityLog.clear() }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Clear log",
                                tint = ReetuColors.textSecondary,
                            )
                        }
                    }
                },
            )

            AgentActivityContent(
                agentActive = agentActive,
                activeModelLabel = activeModelLabel,
                onStopAgent = onStopAgent,
                onOpenPermissions = onOpenPermissions,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentActivityContent(
    agentActive: Boolean,
    activeModelLabel: String,
    onStopAgent: () -> Unit,
    onOpenPermissions: () -> Unit,
    applyNavPadding: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val type = LocalReetuTypography.current
    val visionState by ScreenVisionBus.state.collectAsStateWithLifecycle()
    val entries by AgentActivityLog.entries.collectAsStateWithLifecycle()
    val accessibilityOn = ReetAccessibilityService.isEnabled()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .then(if (applyNavPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ReetuSpacing.md),
    ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(ReetuRadius.md),
                        color = ReetuColors.surface1,
                        border = BorderStroke(
                            1.dp,
                            if (visionState.status == ScreenVisionStatus.CAPTURING) {
                                ReetuColors.energyGold.copy(alpha = 0.55f)
                            } else {
                                ReetuColors.hairline
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(ReetuSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.RemoveRedEye,
                                        contentDescription = null,
                                        tint = if (visionState.status == ScreenVisionStatus.CAPTURING) {
                                            ReetuColors.energyGold
                                        } else {
                                            ReetuColors.textSecondary
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Live Screen Vision",
                                        style = type.section,
                                        color = ReetuColors.textPrimary,
                                    )
                                }
                                val (statusText, tone) = when (visionState.status) {
                                    ScreenVisionStatus.CAPTURING -> "LIVE" to StatusTone.ACCENT
                                    ScreenVisionStatus.PAUSED -> "PAUSED" to StatusTone.WARNING
                                    ScreenVisionStatus.PROTECTED_SCREEN -> "PROTECTED" to StatusTone.WARNING
                                    ScreenVisionStatus.REQUESTING_PERMISSION -> "CONSENT…" to StatusTone.NEUTRAL
                                    ScreenVisionStatus.ERROR -> "ERROR" to StatusTone.DANGER
                                    ScreenVisionStatus.STOPPED -> "OFF" to StatusTone.NEUTRAL
                                }
                                StatusPill(statusText, tone = tone)
                            }

                            val detailText = when (visionState.status) {
                                ScreenVisionStatus.CAPTURING -> {
                                    val frame = visionState.latestFrame
                                    val pkg = frame?.activePackage?.takeIf { it.isNotBlank() } ?: "screen active"
                                    "Foreground app: $pkg · Captured: ${visionState.framesCaptured} · Deduplicated: ${visionState.framesSkippedDuplicate} · Interval: ${visionState.adaptiveIntervalMs} ms"
                                }
                                ScreenVisionStatus.PAUSED ->
                                    "Screen sharing is paused. Resume anytime or Stop to release MediaProjection."
                                ScreenVisionStatus.PROTECTED_SCREEN ->
                                    visionState.protectedReason.ifBlank {
                                        "Password, OTP, banking, or FLAG_SECURE window active — pixels hidden automatically."
                                    }
                                ScreenVisionStatus.ERROR ->
                                    visionState.lastError.ifBlank { "Screen sharing encountered an error." }
                                ScreenVisionStatus.REQUESTING_PERMISSION ->
                                    "Waiting for Android screen sharing consent…"
                                ScreenVisionStatus.STOPPED ->
                                    "Disabled by default. Start Screen Vision only when you want Reet to see your live screen."
                            }
                            Text(
                                text = detailText,
                                style = type.bodySmall,
                                color = ReetuColors.textSecondary,
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                when (visionState.status) {
                                    ScreenVisionStatus.STOPPED, ScreenVisionStatus.ERROR -> {
                                        Button(
                                            onClick = { ScreenVisionBus.requestStart(context) },
                                            shape = RoundedCornerShape(ReetuRadius.sm),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ReetuColors.accent,
                                                contentColor = ReetuColors.accentInk,
                                            ),
                                        ) {
                                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Start Screen Vision", style = type.label)
                                        }
                                    }
                                    ScreenVisionStatus.CAPTURING, ScreenVisionStatus.PROTECTED_SCREEN -> {
                                        OutlinedButton(
                                            onClick = { ScreenVisionBus.requestPause(context) },
                                            shape = RoundedCornerShape(ReetuRadius.sm),
                                        ) {
                                            Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Pause", style = type.label, color = ReetuColors.textPrimary)
                                        }
                                        OutlinedButton(
                                            onClick = { ScreenVisionBus.requestStop(context) },
                                            shape = RoundedCornerShape(ReetuRadius.sm),
                                        ) {
                                            Icon(Icons.Outlined.Stop, contentDescription = null, tint = ReetuColors.danger, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Stop Sharing", style = type.label, color = ReetuColors.danger)
                                        }
                                    }
                                    ScreenVisionStatus.PAUSED -> {
                                        Button(
                                            onClick = { ScreenVisionBus.requestResume(context) },
                                            shape = RoundedCornerShape(ReetuRadius.sm),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ReetuColors.accent,
                                                contentColor = ReetuColors.accentInk,
                                            ),
                                        ) {
                                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Resume", style = type.label)
                                        }
                                        OutlinedButton(
                                            onClick = { ScreenVisionBus.requestStop(context) },
                                            shape = RoundedCornerShape(ReetuRadius.sm),
                                        ) {
                                            Icon(Icons.Outlined.Stop, contentDescription = null, tint = ReetuColors.danger, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Stop Sharing", style = type.label, color = ReetuColors.danger)
                                        }
                                    }
                                    ScreenVisionStatus.REQUESTING_PERMISSION -> {
                                        Text(
                                            text = "Waiting for Android permission…",
                                            style = type.meta,
                                            color = ReetuColors.textSecondary,
                                            modifier = Modifier.padding(vertical = 8.dp),
                                        )
                                    }
                                }

                                if (agentActive) {
                                    OutlinedButton(
                                        onClick = onStopAgent,
                                        shape = RoundedCornerShape(ReetuRadius.sm),
                                        border = BorderStroke(1.dp, ReetuColors.danger.copy(alpha = 0.6f)),
                                    ) {
                                        Icon(Icons.Outlined.Stop, contentDescription = null, tint = ReetuColors.danger, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stop Agent", style = type.label, color = ReetuColors.danger)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Surface(
                        shape = RoundedCornerShape(ReetuRadius.md),
                        color = ReetuColors.surface1,
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(ReetuSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.TouchApp, contentDescription = null, tint = ReetuColors.accent, modifier = Modifier.size(17.dp))
                                    Text("Phone Automation & Privacy", style = type.body, fontWeight = FontWeight.Medium, color = ReetuColors.textPrimary)
                                }
                                StatusPill(
                                    if (accessibilityOn) "Accessibility ON" else "Accessibility OFF",
                                    tone = if (accessibilityOn) StatusTone.SUCCESS else StatusTone.WARNING,
                                )
                            }
                            Text(
                                text = "Active model: ${activeModelLabel.ifBlank { "Configured provider" }}",
                                style = type.meta,
                                color = ReetuColors.textSecondary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Outlined.Security, contentDescription = null, tint = ReetuColors.textMuted, modifier = Modifier.size(15.dp))
                                Text(
                                    text = "Password/OTP/UPI fields are masked automatically. Messages, calls, deletes & payments always ask confirmation.",
                                    style = type.meta,
                                    color = ReetuColors.textMuted,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (!accessibilityOn) {
                                TextButton(onClick = onOpenPermissions) {
                                    Text("Open Permissions Center", style = type.label, color = ReetuColors.accent)
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionHeader("Agent Activity Timeline (${entries.size})")
                        if (entries.isNotEmpty()) {
                            TextButton(onClick = { AgentActivityLog.clear() }) {
                                Text("Clear", style = type.label, color = ReetuColors.accent)
                            }
                        }
                    }
                }

                if (entries.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(ReetuRadius.md),
                            color = ReetuColors.surface1,
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "No agent steps recorded in this session yet. Speak or send a task to watch live screen observation, planning, execution, and verification.",
                                style = type.bodySmall,
                                color = ReetuColors.textSecondary,
                                modifier = Modifier.padding(ReetuSpacing.md),
                            )
                        }
                    }
                } else {
                    items(entries.asReversed(), key = { it.id }) { entry ->
                        AgentActivityCard(entry = entry)
                    }
                }

        item { Spacer(Modifier.height(ReetuSpacing.lg)) }
    }
}

@Composable
private fun AgentActivityCard(entry: AgentActivityEntry) {
    val type = LocalReetuTypography.current
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val dotColor = when {
        !entry.ok || entry.phase == AgentPhase.ERROR -> ReetuColors.danger
        entry.phase == AgentPhase.OBSERVING -> ReetuColors.energyGold
        entry.phase == AgentPhase.SAFETY_CHECK || entry.phase == AgentPhase.STOPPED -> ReetuColors.warning
        else -> ReetuColors.success
    }
    Surface(
        shape = RoundedCornerShape(ReetuRadius.sm),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    val agentBadgeColor = if (entry.agentId == AgentId.JARVIS) {
                        androidx.compose.ui.graphics.Color(0xFF00E5FF)
                    } else {
                        androidx.compose.ui.graphics.Color(0xFFFF2E93)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = agentBadgeColor.copy(alpha = 0.16f),
                        border = BorderStroke(0.6.dp, agentBadgeColor.copy(alpha = 0.65f)),
                    ) {
                        Text(
                            text = "${entry.agentId.shortBadge} · ${entry.agentMode.shortLabel}",
                            style = type.mono,
                            color = agentBadgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    Text(
                        text = entry.phase.label,
                        style = type.meta,
                        color = ReetuColors.textMuted,
                    )
                }
                Text(
                    text = timeFormat.format(Date(entry.timestampMs)),
                    style = type.mono,
                    color = ReetuColors.textMuted,
                )
            }
            Text(
                text = entry.title,
                style = type.bodySmall,
                fontWeight = FontWeight.Medium,
                color = ReetuColors.textPrimary,
            )
            if (entry.detail.isNotBlank()) {
                HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                Text(
                    text = entry.detail,
                    style = type.meta,
                    color = ReetuColors.textSecondary,
                )
            }
        }
    }
}

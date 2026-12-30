package com.reet.reetu2.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius

data class SlashCommandSpec(
    val command: String,
    val description: String,
    val icon: ImageVector,
)

val BUILT_IN_SLASH_COMMANDS: List<SlashCommandSpec> = listOf(
    SlashCommandSpec("/plan", "Toggle Plan Mode (outline steps before acting)", Icons.Outlined.Checklist),
    SlashCommandSpec("/orb", "Open Reet / Jarvis Voice Orb & HUD", Icons.Outlined.GraphicEq),
    SlashCommandSpec("/teams", "Open Multi-Agent AI Teams", Icons.Outlined.Groups),
    SlashCommandSpec("/model", "Switch AI model or provider", Icons.Outlined.AutoAwesome),
    SlashCommandSpec("/terminal", "Open Termux Terminal", Icons.Outlined.Terminal),
    SlashCommandSpec("/new", "Start a fresh conversation", Icons.Outlined.AddComment),
    SlashCommandSpec("/memory", "Manage saved AI memories", Icons.Outlined.Psychology),
    SlashCommandSpec("/settings", "Open App Settings", Icons.Outlined.Settings),
    SlashCommandSpec("/help", "Show available slash commands", Icons.Outlined.HelpOutline),
)

@Composable
fun SlashCommandOverlay(
    draft: String,
    onSelectCommand: (SlashCommandSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val trimmed = draft.trimStart()
    val showMenu = trimmed.startsWith("/") && !trimmed.contains('\n') && !trimmed.substringAfter('/').contains(' ')
    val matches = remember(trimmed) {
        if (!showMenu) {
            emptyList()
        } else {
            val q = trimmed.lowercase()
            BUILT_IN_SLASH_COMMANDS.filter { it.command.startsWith(q) || it.description.lowercase().contains(q.drop(1)) }
        }
    }
    val type = LocalReetuTypography.current

    AnimatedVisibility(
        visible = showMenu && matches.isNotEmpty(),
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(ReetuRadius.md),
            color = ReetuColors.surface1,
            border = BorderStroke(1.dp, ReetuColors.hairline),
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
            ) {
                matches.forEachIndexed { idx, spec ->
                    if (idx > 0) {
                        HorizontalDivider(color = ReetuColors.hairline.copy(alpha = 0.5f))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ReetuRadius.sm))
                            .clickable { onSelectCommand(spec) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = null,
                            tint = ReetuColors.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = spec.command,
                                style = type.mono.copy(fontWeight = FontWeight.SemiBold),
                                color = ReetuColors.textPrimary,
                            )
                            Text(
                                text = spec.description,
                                style = type.meta,
                                color = ReetuColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

package com.reet.reetu2.ui.teams

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.core.AiTeam
import com.reet.reetu2.core.TeamMember
import com.reet.reetu2.core.TeamMessage
import com.reet.reetu2.data.TeamRepository
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.markdown.MarkdownText
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.TeamsViewModel

/**
 * AntiGem-style Multi-Agent AI Teams screen:
 * switch teams, chat with all `@members` in a group thread or tap a member for a 1-on-1 DM,
 * and customize each member's role & backing AI model.
 */
@Composable
fun TeamsScreen(
    viewModel: TeamsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val type = LocalReetuTypography.current
    val listState = rememberLazyListState()

    var showTeamPicker by remember { mutableStateOf(false) }
    var showCreateTeam by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<TeamMember?>(null) }

    val team = state.activeTeam
    val dmMember = state.activeDmMember

    LaunchedEffect(state.messages.size, state.streamingText.length) {
        if (state.messages.isNotEmpty() || state.streamingText.isNotBlank()) {
            val idx = state.messages.size
            runCatching { listState.scrollToItem(idx.coerceAtLeast(0)) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ReetuSpacing.maxContentWidth),
        ) {
            TopBar(
                title = dmMember?.let { "${it.emoji} ${it.name}" } ?: (team?.name ?: "AI Teams"),
                subtitle = dmMember?.let { "1-on-1 DM · ${it.role}" } ?: "${team?.members?.size ?: 0} members · @mention or discuss",
                onBack = onBack,
                onTitleClick = { showTeamPicker = true },
                actions = {
                    Box {
                        IconButton(onClick = { showTeamPicker = true }) {
                            Icon(Icons.Outlined.Groups, contentDescription = "Switch team", tint = ReetuColors.textPrimary)
                        }
                        DropdownMenu(
                            expanded = showTeamPicker,
                            onDismissRequest = { showTeamPicker = false },
                            containerColor = ReetuColors.surface2,
                        ) {
                            state.teams.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.name, color = if (t.id == team?.id) ReetuColors.accent else ReetuColors.textPrimary) },
                                    onClick = {
                                        showTeamPicker = false
                                        viewModel.selectTeam(t.id, "")
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("+ New AI Team", color = ReetuColors.accent) },
                                leadingIcon = { Icon(Icons.Outlined.Add, null, tint = ReetuColors.accent) },
                                onClick = {
                                    showTeamPicker = false
                                    showCreateTeam = true
                                },
                            )
                        }
                    }
                    if (team != null) {
                        IconButton(
                            onClick = {
                                editingMember = TeamMember(
                                    id = TeamRepository.newId("m"),
                                    name = "",
                                    handle = "",
                                    role = "",
                                    emoji = "🤖",
                                    modelKey = state.availableModels.firstOrNull()?.key.orEmpty(),
                                )
                            },
                        ) {
                            Icon(Icons.Outlined.PersonAdd, contentDescription = "Add member", tint = ReetuColors.textPrimary)
                        }
                    }
                    IconButton(onClick = { viewModel.clearActiveMessages() }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear thread", tint = ReetuColors.textSecondary)
                    }
                },
            )

            // Member Strip (Group + 1-on-1 DM switcher)
            if (team != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = ReetuSpacing.md, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val groupSelected = state.activeDmMemberId.isBlank()
                    Surface(
                        onClick = { viewModel.selectTeam(team.id, "") },
                        shape = RoundedCornerShape(ReetuRadius.pill),
                        color = if (groupSelected) ReetuColors.accentSoft else ReetuColors.surface2,
                        border = BorderStroke(1.dp, if (groupSelected) ReetuColors.accent else ReetuColors.hairline),
                    ) {
                        Text(
                            text = "Group",
                            style = type.label,
                            color = if (groupSelected) ReetuColors.accent else ReetuColors.textSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                    team.members.forEach { member ->
                        val selected = state.activeDmMemberId == member.id
                        Surface(
                            onClick = { viewModel.selectTeam(team.id, member.id) },
                            shape = RoundedCornerShape(ReetuRadius.pill),
                            color = if (selected) ReetuColors.accentSoft else ReetuColors.surface2,
                            border = BorderStroke(1.dp, if (selected) ReetuColors.accent else ReetuColors.hairline),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(member.emoji, style = type.label)
                                Text(
                                    text = member.name,
                                    style = type.label,
                                    color = if (selected) ReetuColors.accent else ReetuColors.textPrimary,
                                )
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit ${member.name}",
                                    tint = ReetuColors.textMuted,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { editingMember = member },
                                )
                            }
                        }
                    }
                }
            }

            state.banner?.let { msg ->
                InlineBanner(
                    message = msg,
                    tone = StatusTone.WARNING,
                    onDismiss = viewModel::dismissBanner,
                    modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 4.dp),
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                if (state.messages.isEmpty() && !state.isSending) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = dmMember?.let { "${it.emoji} Direct chat with ${it.name}" } ?: "👥 ${team?.name ?: "AI Squad"}",
                            style = type.title,
                            color = ReetuColors.textPrimary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = dmMember?.role ?: (team?.description ?: "Mention @member handles or ask the whole team."),
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.messages, key = { it.id }) { msg ->
                            TeamMessageCard(message = msg)
                        }
                        if (state.isSending && state.workingMemberName.isNotBlank()) {
                            item(key = "streaming_member") {
                                TeamMessageCard(
                                    message = TeamMessage(
                                        id = "live",
                                        teamId = team?.id.orEmpty(),
                                        senderId = "live",
                                        senderName = state.workingMemberName,
                                        senderEmoji = "",
                                        isUser = false,
                                        text = state.streamingText.ifBlank { "Thinking…" },
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // Quick @mention chips in Group mode
            if (team != null && state.activeDmMemberId.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = ReetuSpacing.md, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    team.members.forEach { member ->
                        Surface(
                            onClick = {
                                val next = buildString {
                                    if (state.draft.isNotBlank()) {
                                        append(state.draft.trimEnd())
                                        append(' ')
                                    }
                                    append("@${member.handle} ")
                                }
                                viewModel.setDraft(next)
                            },
                            shape = RoundedCornerShape(ReetuRadius.pill),
                            color = ReetuColors.surface2,
                            border = BorderStroke(0.75.dp, ReetuColors.hairline),
                        ) {
                            Text(
                                text = "@${member.handle}",
                                style = type.meta,
                                color = ReetuColors.accent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = viewModel::setDraft,
                    placeholder = {
                        Text(
                            if (dmMember != null) "Message ${dmMember.name}…" else "Message ${team?.name ?: "team"} (@mention or ask all)…",
                        )
                    },
                    maxLines = 4,
                    shape = RoundedCornerShape(ReetuRadius.lg),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ReetuColors.accent,
                        unfocusedBorderColor = ReetuColors.hairline,
                        focusedTextColor = ReetuColors.textPrimary,
                        unfocusedTextColor = ReetuColors.textPrimary,
                    ),
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(
                    onClick = { if (state.isSending) viewModel.stop() else viewModel.send() },
                    enabled = state.isSending || state.draft.isNotBlank(),
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.isSending) ReetuColors.surface2 else ReetuColors.accent,
                        contentColor = if (state.isSending) ReetuColors.accent else ReetuColors.accentInk,
                    ),
                ) {
                    Icon(
                        imageVector = if (state.isSending) Icons.Outlined.Stop else Icons.Filled.Send,
                        contentDescription = if (state.isSending) "Stop" else "Send",
                    )
                }
            }
        }
    }

    if (showCreateTeam) {
        CreateTeamDialog(
            onDismiss = { showCreateTeam = false },
            onCreate = { name, desc ->
                viewModel.createTeam(name, desc)
                showCreateTeam = false
            },
        )
    }

    val targetMember = editingMember
    if (targetMember != null && team != null) {
        EditMemberDialog(
            initial = targetMember,
            canDelete = team.members.any { it.id == targetMember.id } && team.members.size > 1,
            onDismiss = { editingMember = null },
            onSave = { saved ->
                viewModel.upsertMember(team.id, saved)
                editingMember = null
            },
            onDelete = {
                viewModel.removeMember(team.id, targetMember.id)
                editingMember = null
            },
        )
    }
}

@Composable
private fun TeamMessageCard(message: TeamMessage) {
    val type = LocalReetuTypography.current
    Surface(
        shape = RoundedCornerShape(ReetuRadius.md),
        color = if (message.isUser) ReetuColors.surface2 else ReetuColors.surface1,
        border = BorderStroke(
            width = 0.75.dp,
            color = if (message.isError) ReetuColors.danger.copy(alpha = 0.6f) else ReetuColors.hairline,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = buildString {
                        if (message.senderEmoji.isNotBlank()) {
                            append(message.senderEmoji)
                            append(' ')
                        }
                        append(message.senderName)
                    },
                    style = type.label.copy(fontWeight = FontWeight.SemiBold),
                    color = if (message.isUser) ReetuColors.accent else ReetuColors.textPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (message.modelLabel.isNotBlank()) {
                    StatusPill(message.modelLabel.substringAfterLast('·').trim(), tone = StatusTone.NEUTRAL)
                }
            }
            if (message.isUser) {
                Text(message.text, style = type.body, color = ReetuColors.textPrimary)
            } else {
                MarkdownText(text = message.text)
            }
            if (message.tokensIn > 0L || message.tokensOut > 0L) {
                val stats = buildString {
                    append("${message.tokensIn} in · ${message.tokensOut} out")
                    if (message.tokensReasoning > 0L) append(" · ${message.tokensReasoning} think")
                }
                Text(stats, style = type.meta, color = ReetuColors.textMuted)
            }
        }
    }
}

@Composable
private fun CreateTeamDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    val type = LocalReetuTypography.current
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        title = { Text("New AI Team", style = type.title, color = ReetuColors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Team name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Purpose") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name, desc) }) {
                Text("Create", color = ReetuColors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ReetuColors.textSecondary) }
        },
    )
}

@Composable
private fun EditMemberDialog(
    initial: TeamMember,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (TeamMember) -> Unit,
    onDelete: () -> Unit,
) {
    val type = LocalReetuTypography.current
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var handle by remember(initial.id) { mutableStateOf(initial.handle) }
    var role by remember(initial.id) { mutableStateOf(initial.role) }
    var emoji by remember(initial.id) { mutableStateOf(initial.emoji.ifBlank { "🤖" }) }
    var modelKey by remember(initial.id) { mutableStateOf(initial.modelKey) }
    var prompt by remember(initial.id) { mutableStateOf(initial.systemPrompt) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        title = {
            Text(
                if (initial.name.isBlank()) "Add Team Member" else "Edit ${initial.name}",
                style = type.title,
                color = ReetuColors.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = emoji,
                        onValueChange = { emoji = it.take(4) },
                        label = { Text("Emoji") },
                        singleLine = true,
                        modifier = Modifier.width(80.dp),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it.lowercase().replace(" ", "") },
                    label = { Text("@handle") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = role,
                    onValueChange = { role = it },
                    label = { Text("Specialty role") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = modelKey,
                    onValueChange = { modelKey = it },
                    label = { Text("Model key (provider::model)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Custom instructions") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val cleanHandle = handle.trim().ifBlank { name.trim().lowercase().replace(Regex("""[^a-z0-9]+"""), "") }
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            handle = cleanHandle.ifBlank { "member" },
                            role = role.trim().ifBlank { "Assistant" },
                            emoji = emoji.ifBlank { "🤖" },
                            modelKey = modelKey.trim(),
                            systemPrompt = prompt.trim(),
                        ),
                    )
                },
            ) {
                Text("Save", color = ReetuColors.accent)
            }
        },
        dismissButton = {
            Row {
                if (canDelete) {
                    TextButton(onClick = onDelete) { Text("Remove", color = ReetuColors.danger) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = ReetuColors.textSecondary) }
            }
        },
    )
}

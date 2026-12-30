package com.reet.reetu2.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.core.DateBucket
import com.reet.reetu2.ui.components.EmptyState
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.util.TimeUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatHistorySheet(
    conversations: List<Conversation>,
    archivedConversations: List<Conversation>,
    searchResults: List<Conversation>,
    searchQuery: String,
    activeConversationId: Long?,
    activeAgentLabel: String = "",
    onSearchQueryChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenConversation: (Long) -> Unit,
    onRename: (Conversation) -> Unit,
    onDelete: (Conversation) -> Unit,
    onPin: (Conversation) -> Unit,
    onArchive: (Conversation) -> Unit,
    onUnarchive: (Conversation) -> Unit,
    onDismiss: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ReetuColors.surface1,
        scrimColor = ReetuColors.scrim,
        shape = RoundedCornerShape(topStart = ReetuRadius.xl, topEnd = ReetuRadius.xl),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (activeAgentLabel.isNotBlank()) "$activeAgentLabel · History" else "History",
                    style = type.title,
                    color = ReetuColors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        onNewChat()
                        onDismiss()
                    },
                    modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddComment,
                        contentDescription = null,
                        tint = ReetuColors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("New chat", style = type.label, color = ReetuColors.accent)
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search chats…", style = type.bodySmall, color = ReetuColors.textSecondary) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = ReetuColors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                },
                singleLine = true,
                textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                shape = RoundedCornerShape(ReetuRadius.sm),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ReetuColors.surface2,
                    unfocusedContainerColor = ReetuColors.surface2,
                    focusedBorderColor = ReetuColors.accent,
                    unfocusedBorderColor = ReetuColors.hairline,
                    cursorColor = ReetuColors.accent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.xs),
            )

            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)

            val list = if (searchQuery.isBlank()) conversations else searchResults
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (list.isEmpty() && archivedConversations.isEmpty()) {
                    item {
                        EmptyState(
                            title = if (searchQuery.isBlank()) "No conversations yet" else "No matching chats",
                            message = if (searchQuery.isBlank()) {
                                "Start talking from the HUD or write a message in Chat."
                            } else {
                                "Try a different search term."
                            },
                        )
                    }
                }

                if (searchQuery.isBlank()) {
                    val pinned = list.filter { it.pinned }
                    if (pinned.isNotEmpty()) {
                        item { SectionHeader("Pinned") }
                        items(pinned, key = { "pin-${it.id}" }) { conv ->
                            HistoryRow(
                                conversation = conv,
                                active = conv.id == activeConversationId,
                                onClick = {
                                    onOpenConversation(conv.id)
                                    onDismiss()
                                },
                                onRename = { onRename(conv) },
                                onPin = { onPin(conv) },
                                onArchive = { onArchive(conv) },
                                onUnarchive = { onUnarchive(conv) },
                                onDelete = { onDelete(conv) },
                            )
                        }
                    }

                    val grouped = list.filterNot { it.pinned }
                        .groupBy { TimeUtils.bucketFor(it.updatedAt) }
                    DateBucket.entries.forEach { bucket ->
                        val itemsInBucket = grouped[bucket].orEmpty()
                        if (itemsInBucket.isNotEmpty()) {
                            item { SectionHeader(bucket.label) }
                            items(itemsInBucket, key = { "c-${it.id}" }) { conv ->
                                HistoryRow(
                                    conversation = conv,
                                    active = conv.id == activeConversationId,
                                    onClick = {
                                        onOpenConversation(conv.id)
                                        onDismiss()
                                    },
                                    onRename = { onRename(conv) },
                                    onPin = { onPin(conv) },
                                    onArchive = { onArchive(conv) },
                                    onUnarchive = { onUnarchive(conv) },
                                    onDelete = { onDelete(conv) },
                                )
                            }
                        }
                    }

                    if (archivedConversations.isNotEmpty()) {
                        item { SectionHeader("Archived") }
                        items(archivedConversations, key = { "a-${it.id}" }) { conv ->
                            HistoryRow(
                                conversation = conv,
                                active = conv.id == activeConversationId,
                                archived = true,
                                onClick = {
                                    onOpenConversation(conv.id)
                                    onDismiss()
                                },
                                onRename = { onRename(conv) },
                                onPin = { onPin(conv) },
                                onArchive = { onArchive(conv) },
                                onUnarchive = { onUnarchive(conv) },
                                onDelete = { onDelete(conv) },
                            )
                        }
                    }
                } else {
                    items(list, key = { "s-${it.id}" }) { conv ->
                        HistoryRow(
                            conversation = conv,
                            active = conv.id == activeConversationId,
                            archived = conv.archived,
                            onClick = {
                                onOpenConversation(conv.id)
                                onDismiss()
                            },
                            onRename = { onRename(conv) },
                            onPin = { onPin(conv) },
                            onArchive = { onArchive(conv) },
                            onUnarchive = { onUnarchive(conv) },
                            onDelete = { onDelete(conv) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(
    conversation: Conversation,
    active: Boolean,
    archived: Boolean = false,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onUnarchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val type = LocalReetuTypography.current
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        Surface(
            shape = RoundedCornerShape(ReetuRadius.md),
            color = if (active) ReetuColors.surface3 else ReetuColors.surface2,
            border = BorderStroke(
                width = 1.dp,
                color = if (active) ReetuColors.accent.copy(alpha = 0.45f) else ReetuColors.hairline,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 64.dp)
                .clip(RoundedCornerShape(ReetuRadius.md))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = ReetuSpacing.md, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (conversation.pinned) {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = "Pinned",
                        tint = ReetuColors.accent,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = conversation.title,
                        style = type.body.copy(
                            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        ),
                        color = ReetuColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = TimeUtils.dateTime(conversation.updatedAt),
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                }
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreHoriz,
                        contentDescription = "Chat actions",
                        tint = ReetuColors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            containerColor = ReetuColors.surface2,
        ) {
            DropdownMenuItem(
                text = { Text("Rename", color = ReetuColors.textPrimary) },
                leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = ReetuColors.textSecondary) },
                onClick = {
                    menuOpen = false
                    onRename()
                },
            )
            DropdownMenuItem(
                text = { Text(if (conversation.pinned) "Unpin" else "Pin", color = ReetuColors.textPrimary) },
                leadingIcon = { Icon(Icons.Outlined.PushPin, null, tint = ReetuColors.textSecondary) },
                onClick = {
                    menuOpen = false
                    onPin()
                },
            )
            DropdownMenuItem(
                text = { Text(if (archived) "Unarchive" else "Archive", color = ReetuColors.textPrimary) },
                leadingIcon = {
                    Icon(
                        if (archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        null,
                        tint = ReetuColors.textSecondary,
                    )
                },
                onClick = {
                    menuOpen = false
                    if (archived) onUnarchive() else onArchive()
                },
            )
            DropdownMenuItem(
                text = { Text("Delete", color = ReetuColors.danger) },
                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = ReetuColors.danger) },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

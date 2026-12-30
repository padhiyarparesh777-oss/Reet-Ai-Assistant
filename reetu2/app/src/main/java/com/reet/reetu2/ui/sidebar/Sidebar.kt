package com.reet.reetu2.ui.sidebar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.reet.reetu2.ui.components.Avatar
import com.reet.reetu2.ui.components.ReetuMark
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.util.TimeUtils

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SidebarContent(
    conversations: List<Conversation>,
    archivedConversations: List<Conversation>,
    searchResults: List<Conversation>,
    searchQuery: String,
    activeConversationId: Long?,
    userName: String,
    onSearchQueryChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenConversation: (Long) -> Unit,
    onRename: (Conversation) -> Unit,
    onDelete: (Conversation) -> Unit,
    onPin: (Conversation) -> Unit,
    onArchive: (Conversation) -> Unit,
    onUnarchive: (Conversation) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenExplore: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenOrb: (() -> Unit)? = null,
    onOpenTeams: (() -> Unit)? = null,
    onOpenTerminal: (() -> Unit)? = null,
    onOpenMemory: (() -> Unit)? = null,
    onOpenPermissions: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(312.dp)
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 10.dp, top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReetuMark(size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                "Reetu2.0",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onNewChat) {
                Icon(Icons.Outlined.AddComment, contentDescription = "New chat")
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Search chats") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
        )

        SidebarAction(
            label = "New chat",
            icon = Icons.Outlined.AddComment,
            highlighted = true,
            onClick = onNewChat,
        )
        if (onOpenOrb != null) {
            SidebarAction(label = "Voice Orb / Jarvis HUD", icon = Icons.Outlined.GraphicEq, onClick = onOpenOrb)
        }
        if (onOpenTeams != null) {
            SidebarAction(label = "AI Teams", icon = Icons.Outlined.Groups, onClick = onOpenTeams)
        }
        if (onOpenTerminal != null) {
            SidebarAction(label = "Termux Terminal", icon = Icons.Outlined.Terminal, onClick = onOpenTerminal)
        }
        SidebarAction(label = "Projects", icon = Icons.Outlined.Folder, onClick = onOpenProjects)
        SidebarAction(label = "Library", icon = Icons.Outlined.FolderOpen, onClick = onOpenLibrary)
        SidebarAction(label = "Explore assistants", icon = Icons.Outlined.Explore, onClick = onOpenExplore)
        if (onOpenMemory != null) {
            SidebarAction(label = "Agent Memory", icon = Icons.Outlined.Psychology, onClick = onOpenMemory)
        }
        if (onOpenPermissions != null) {
            SidebarAction(label = "Permissions", icon = Icons.Outlined.Security, onClick = onOpenPermissions)
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        LazyColumn(modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
            val list = if (searchQuery.isBlank()) conversations else searchResults
            if (list.isEmpty()) {
                item {
                    Text(
                        text = if (searchQuery.isBlank()) "No conversations yet. Start a new chat." else "No matching chats.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            if (searchQuery.isBlank()) {
                val pinned = list.filter { it.pinned }
                if (pinned.isNotEmpty()) {
                    item { SectionHeader("Pinned", Modifier.padding(horizontal = 12.dp)) }
                    items(pinned, key = { "pin-${it.id}" }) { conversation ->
                        ConversationRow(
                            conversation = conversation,
                            active = conversation.id == activeConversationId,
                            onClick = { onOpenConversation(conversation.id) },
                            onRename = { onRename(conversation) },
                            onDelete = { onDelete(conversation) },
                            onPin = { onPin(conversation) },
                            onArchive = { onArchive(conversation) },
                            onUnarchive = { onUnarchive(conversation) },
                        )
                    }
                }
                val grouped = list.filterNot { it.pinned }
                    .groupBy { TimeUtils.bucketFor(it.updatedAt) }
                DateBucket.entries.forEach { bucket ->
                    val items = grouped[bucket].orEmpty()
                    if (items.isNotEmpty()) {
                        item { SectionHeader(bucket.label, Modifier.padding(horizontal = 12.dp)) }
                        items(items, key = { "c-${it.id}" }) { conversation ->
                            ConversationRow(
                                conversation = conversation,
                                active = conversation.id == activeConversationId,
                                onClick = { onOpenConversation(conversation.id) },
                                onRename = { onRename(conversation) },
                                onDelete = { onDelete(conversation) },
                                onPin = { onPin(conversation) },
                                onArchive = { onArchive(conversation) },
                                onUnarchive = { onUnarchive(conversation) },
                            )
                        }
                    }
                }
                if (archivedConversations.isNotEmpty()) {
                    item { SectionHeader("Archived", Modifier.padding(horizontal = 12.dp)) }
                    items(archivedConversations, key = { "a-${it.id}" }) { conversation ->
                        ConversationRow(
                            conversation = conversation,
                            active = conversation.id == activeConversationId,
                            archived = true,
                            onClick = { onOpenConversation(conversation.id) },
                            onRename = { onRename(conversation) },
                            onDelete = { onDelete(conversation) },
                            onPin = { onPin(conversation) },
                            onArchive = { onArchive(conversation) },
                            onUnarchive = { onUnarchive(conversation) },
                        )
                    }
                }
            } else {
                items(list, key = { "s-${it.id}" }) { conversation ->
                    ConversationRow(
                        conversation = conversation,
                        active = conversation.id == activeConversationId,
                        archived = conversation.archived,
                        onClick = { onOpenConversation(conversation.id) },
                        onRename = { onRename(conversation) },
                        onDelete = { onDelete(conversation) },
                        onPin = { onPin(conversation) },
                        onArchive = { onArchive(conversation) },
                        onUnarchive = { onUnarchive(conversation) },
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(name = userName.ifBlank { "You" }, size = 34)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    userName.ifBlank { "You" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Chats stored on this device",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Settings, contentDescription = "Settings", modifier = Modifier.size(21.dp))
            }
        }

        SidebarAction(label = "Help center", icon = Icons.Outlined.HelpOutline, onClick = onOpenHelp)
        SidebarAction(label = "Settings", icon = Icons.Outlined.Settings, onClick = onOpenSettings)
        Spacer(Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conversation: Conversation,
    active: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onUnarchive: () -> Unit,
    archived: Boolean = false,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 1.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(
                    if (active) MaterialTheme.colorScheme.surfaceContainerHighest
                    else MaterialTheme.colorScheme.surface,
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                )
                .padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (conversation.pinned) {
                Icon(
                    imageVector = Icons.Outlined.PushPin,
                    contentDescription = "Pinned",
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = conversation.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = Icons.Outlined.MoreHoriz,
                    contentDescription = "Chat options",
                    modifier = Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    menuOpen = false
                    onRename()
                },
            )
            DropdownMenuItem(
                text = { Text(if (conversation.pinned) "Unpin" else "Pin") },
                leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    menuOpen = false
                    onPin()
                },
            )
            DropdownMenuItem(
                text = { Text(if (archived) "Unarchive" else "Archive") },
                leadingIcon = { Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    menuOpen = false
                    if (archived) onUnarchive() else onArchive()
                },
            )
            DropdownMenuItem(
                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(11.dp))
            .then(
                if (highlighted) Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                else Modifier,
            )
            .combinedClickable(onClick = onClick, onLongClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            tint = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlighted) FontWeight.Medium else FontWeight.Normal,
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        )
    }
}

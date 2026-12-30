package com.reet.reetu2.ui.library

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.reet.reetu2.core.LibraryItem
import com.reet.reetu2.core.LibraryKind
import com.reet.reetu2.ui.chat.modelFor
import com.reet.reetu2.ui.components.BannerBar
import com.reet.reetu2.ui.components.ConfirmDialog
import com.reet.reetu2.ui.components.EmptyState
import com.reet.reetu2.ui.components.RenameDialog
import com.reet.reetu2.ui.components.SimpleTopBar
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.util.MediaSaver
import com.reet.reetu2.util.ShareUtils
import com.reet.reetu2.util.TimeUtils
import com.reet.reetu2.vm.LibraryFilter
import com.reet.reetu2.vm.LibrarySort
import com.reet.reetu2.vm.LibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onOpenChat: (Long) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<LibraryItem?>(null) }
    var deleteTarget by remember { mutableStateOf<LibraryItem?>(null) }
    var preview by remember { mutableStateOf<LibraryItem?>(null) }
    var sortOpen by remember { mutableStateOf(false) }

    if (preview != null) {
        val item = preview!!
        Dialog(onDismissRequest = { preview = null }) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(12.dp)) {
                    AsyncImage(
                        model = modelFor(item.uri),
                        contentDescription = item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }

    renameTarget?.let { item ->
        RenameDialog(
            initial = item.title,
            title = "Rename item",
            onDismiss = { renameTarget = null },
            onConfirm = { viewModel.rename(item, it) },
        )
    }
    deleteTarget?.let { item ->
        ConfirmDialog(
            title = if (item.kind == LibraryKind.CONVERSATION) "Delete chat?" else "Delete item?",
            message = if (item.kind == LibraryKind.CONVERSATION) {
                "\"${item.title}\" and its messages will be removed from this device."
            } else {
                "\"${item.title}\" will be removed from the library. The original file on your phone is not touched."
            },
            onDismiss = { deleteTarget = null },
            onConfirm = { viewModel.delete(item) },
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SimpleTopBar(title = "Library", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 14.dp)) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                placeholder = { Text("Search the library") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                LibraryFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.filter == filter,
                        onClick = { viewModel.setFilter(filter) },
                        label = { Text(filter.label) },
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${state.visible.size} item${if (state.visible.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    TextButton(onClick = { sortOpen = true }) {
                        Text(state.sort.label)
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        LibrarySort.entries.forEach { sort ->
                            DropdownMenuItem(
                                text = { Text(sort.label) },
                                onClick = {
                                    sortOpen = false
                                    viewModel.setSort(sort)
                                },
                            )
                        }
                    }
                }
            }
            message?.let {
                BannerBar(
                    message = it,
                    onDismiss = { message = null },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }

        if (state.visible.isEmpty() && state.loaded) {
            EmptyState(
                title = "Nothing here yet",
                message = "Files you attach and images you generate appear here. Chats are listed too, " +
                    "so you can find them without the sidebar.",
                icon = Icons.Outlined.FolderOpen,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            ) {
                items(state.visible, key = { it.id }) { item ->
                    LibraryRow(
                        item = item,
                        onOpen = {
                            if (item.kind == LibraryKind.CONVERSATION && item.conversationId != null) {
                                onOpenChat(item.conversationId)
                            } else if (item.kind == LibraryKind.IMAGE || item.kind == LibraryKind.GENERATED_IMAGE) {
                                preview = item
                            } else {
                                scope.launch {
                                    val result = runCatching { openFile(context, item) }
                                    if (result.isFailure) {
                                        message = result.exceptionOrNull()?.message ?: "Could not open this file."
                                    }
                                }
                            }
                        },
                        onRename = { renameTarget = item },
                        onDelete = { deleteTarget = item },
                        onShare = {
                            scope.launch {
                                if (item.kind == LibraryKind.CONVERSATION) {
                                    val text = viewModel.exportText(item)
                                    if (text.isNullOrBlank()) {
                                        message = "This chat has no content to share yet."
                                    } else {
                                        ShareUtils.shareText(context, item.title, text)
                                    }
                                } else {
                                    try {
                                        shareItem(context, item)
                                    } catch (error: Exception) {
                                        message = error.message ?: "Could not share this item."
                                    }
                                }
                            }
                        },
                        onDownload = {
                            scope.launch {
                                message = runCatching { downloadItem(context, item, viewModel) }
                                    .getOrElse { "Download failed: ${it.message ?: "unknown error"}" }
                            }
                        },
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun LibraryRow(
    item: LibraryItem,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onDownload: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.kind == LibraryKind.IMAGE || item.kind == LibraryKind.GENERATED_IMAGE) {
                AsyncImage(
                    model = modelFor(item.uri),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = iconFor(item),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        kindLabel(item),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        " · ${TimeUtils.shortDate(item.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (item.sizeBytes > 0) {
                        Text(
                            " · ${TimeUtils.humanSize(item.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (item.textPreview.isNotBlank() && item.kind != LibraryKind.CONVERSATION) {
                StatusPill("text", modifier = Modifier.padding(end = 2.dp))
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Item options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Open") },
                        leadingIcon = { Icon(Icons.Outlined.OpenInNew, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuOpen = false
                            onOpen()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuOpen = false
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Download") },
                        leadingIcon = { Icon(Icons.Outlined.Download, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuOpen = false
                            onDownload()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Delete,
                                null,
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
    }
}

private fun iconFor(item: LibraryItem) = when (item.kind) {
    LibraryKind.IMAGE, LibraryKind.GENERATED_IMAGE -> Icons.Outlined.Image
    LibraryKind.DOCUMENT -> if (item.mime == "application/pdf") Icons.Outlined.PictureAsPdf else Icons.Outlined.Description
    LibraryKind.AUDIO -> Icons.Outlined.AudioFile
    LibraryKind.CONVERSATION -> Icons.Outlined.ChatBubbleOutline
    LibraryKind.FILE -> Icons.Outlined.InsertDriveFile
}

private fun kindLabel(item: LibraryItem): String = when (item.kind) {
    LibraryKind.IMAGE -> "Image"
    LibraryKind.GENERATED_IMAGE -> "Generated image"
    LibraryKind.DOCUMENT -> if (item.mime == "application/pdf") "PDF" else "Document"
    LibraryKind.AUDIO -> "Audio"
    LibraryKind.CONVERSATION -> "Chat"
    LibraryKind.FILE -> "File"
}

private suspend fun openFile(context: android.content.Context, item: LibraryItem) {
    val uri = withContext(Dispatchers.IO) { uriForItem(context, item) }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, item.mime.ifBlank { "*/*" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

private suspend fun shareItem(context: android.content.Context, item: LibraryItem) {
    val uri = withContext(Dispatchers.IO) { uriForItem(context, item) }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = item.mime.ifBlank { "*/*" }
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, item.title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(Intent.createChooser(intent, "Share with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun uriForItem(context: android.content.Context, item: LibraryItem): Uri = when {
    item.uri.startsWith("content://") -> {
        val bytes = readBytes(context, item.uri)
            ?: throw IllegalStateException("The source file is no longer available.")
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val name = item.title.replace(Regex("""[^A-Za-z0-9._-]"""), "_").takeLast(60).ifBlank { "file" }
        val file = File(dir, name)
        file.writeBytes(bytes)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
    item.uri.startsWith("/") -> FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        File(item.uri),
    )
    else -> Uri.parse(item.uri)
}

private suspend fun downloadItem(
    context: android.content.Context,
    item: LibraryItem,
    viewModel: LibraryViewModel,
): String {
    if (item.kind == LibraryKind.CONVERSATION) {
        val text = viewModel.exportText(item)
            ?: return "This chat has no content to export yet."
        val name = item.title.replace(Regex("""[^A-Za-z0-9 _-]"""), "").trim().ifBlank { "reet-chat" }
        withContext(Dispatchers.IO) {
            MediaSaver.saveDocument(context, text.toByteArray(), "$name.txt", "text/plain")
        }
        return "Saved to Downloads/Reetu2.0."
    }

    val bytes = withContext(Dispatchers.IO) { readBytes(context, item.uri) }
        ?: return "Could not read this file. It may have been moved or deleted."
    val name = item.title.ifBlank { "reet-file" }
    withContext(Dispatchers.IO) {
        if (item.kind == LibraryKind.IMAGE || item.kind == LibraryKind.GENERATED_IMAGE) {
            MediaSaver.saveImage(context, bytes, name, item.mime.ifBlank { "image/png" })
        } else {
            MediaSaver.saveDocument(context, bytes, name, item.mime.ifBlank { "application/octet-stream" })
        }
    }
    val label = if (item.kind == LibraryKind.IMAGE || item.kind == LibraryKind.GENERATED_IMAGE) {
        "Pictures/Reetu2.0"
    } else {
        "Downloads/Reetu2.0"
    }
    return "Saved to $label."
}

private fun readBytes(context: android.content.Context, uri: String): ByteArray? = runCatching {
    when {
        uri.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
        uri.startsWith("/") -> File(uri).takeIf { it.exists() }?.readBytes()
        uri.startsWith("file://") -> File(Uri.parse(uri).path.orEmpty())
            .takeIf { it.exists() && it.isFile }?.readBytes()
        else -> null
    }
}.getOrNull()

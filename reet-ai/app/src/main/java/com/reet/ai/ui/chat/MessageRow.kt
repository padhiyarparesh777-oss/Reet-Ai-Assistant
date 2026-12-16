package com.reet.ai.ui.chat

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.reet.ai.ai.PhoneActionProtocol
import com.reet.ai.core.Attachment
import com.reet.ai.ai.PhoneActionProtocol
import com.reet.ai.core.AttachmentKind
import com.reet.ai.core.Message
import com.reet.ai.core.Role
import com.reet.ai.ui.components.ConfirmDialog
import com.reet.ai.ui.components.ReetLogo
import com.reet.ai.ui.components.TypingDots
import com.reet.ai.ui.markdown.MarkdownText
import com.reet.ai.ui.theme.LocalAnimationsEnabled
import com.reet.ai.util.ShareUtils
import com.reet.ai.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageRow(
    message: Message,
    isStreaming: Boolean,
    speaking: Boolean,
    onEdit: (Message, String) -> Unit,
    onDelete: (Message) -> Unit,
    onRegenerate: (Message) -> Unit,
    onFeedback: (Message, Int) -> Unit,
    onSpeak: (Message) -> Unit,
    onStopSpeaking: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var previewingImage by remember { mutableStateOf<String?>(null) }
    val animationsEnabled = LocalAnimationsEnabled.current
    var entered by remember(message.id) { mutableStateOf(!animationsEnabled) }
    LaunchedEffect(message.id, animationsEnabled) { entered = true }
    val entryAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 240 else 0),
        label = "msgAlpha",
    )
    val entryOffset by animateFloatAsState(
        targetValue = if (entered) 0f else 18f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 260 else 0),
        label = "msgOffset",
    )

    if (editing) {
        var value by remember { mutableStateOf(message.content) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Edit message") },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (value.isNotBlank()) onEdit(message, value)
                        editing = false
                    },
                ) { Text("Save & resend") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
    if (confirmingDelete) {
        ConfirmDialog(
            title = "Delete message?",
            message = "This message will be removed from this conversation on this device.",
            onDismiss = { confirmingDelete = false },
            onConfirm = { onDelete(message) },
        )
    }
    previewingImage?.let { uri ->
        Dialog(onDismissRequest = { previewingImage = null }) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Box(modifier = Modifier.fillMaxSize(0.9f)) {
                    AsyncImage(
                        model = modelFor(uri),
                        contentDescription = "Attachment preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    if (message.role == Role.USER) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = entryAlpha
                    translationY = entryOffset
                }
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.End,
        ) {
            if (message.attachments.isNotEmpty()) {
                attachmentStrip(message.attachments) { previewingImage = it }
            }
            if (message.content.isNotBlank()) {
                Box {
                    Surface(
                        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { menuOpen = true },
                            ),
                    ) {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Copy") },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                clipboard.setText(AnnotatedString(message.content))
                                menuOpen = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                menuOpen = false
                                editing = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Regenerate from here") },
                            leadingIcon = { Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                menuOpen = false
                                onRegenerate(message)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                menuOpen = false
                                ShareUtils.shareText(context, "Reet AI message", message.content)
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
                                confirmingDelete = true
                            },
                        )
                    }
                }
            }
            Text(
                text = TimeUtils.dateTime(message.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 4.dp, end = 4.dp),
            )
        }
    } else {
        val displayContent = remember(message.content, message.isError) {
            if (message.isError) {
                message.content
            } else {
                PhoneActionProtocol.stripControlTagsForDisplay(message.content)
                    .replace(Regex("""\n*_Saved to memory:[^\n]*_""", RegexOption.IGNORE_CASE), "")
                    .trimEnd()
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = entryAlpha
                    translationY = entryOffset
                }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ReetLogo(size = 26, modifier = Modifier.padding(top = 2.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(if (animationsEnabled) Modifier.animateContentSize(tween(180)) else Modifier),
            ) {
                if (isStreaming && displayContent.isBlank()) {
                    TypingDots(modifier = Modifier.padding(vertical = 8.dp))
                }
                if (displayContent.isNotBlank()) {
                    if (message.isError) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = displayContent,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    } else {
                        MarkdownText(text = displayContent)
                    }
                }
                if (message.attachments.isNotEmpty()) {
                    attachmentStrip(message.attachments) { previewingImage = it }
                }

                AnimatedVisibility(
                    visible = !isStreaming && displayContent.isNotBlank(),
                    enter = if (animationsEnabled) fadeIn(tween(200)) + expandVertically() else fadeIn(tween(0)),
                    exit = fadeOut(tween(120)),
                ) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        ActionIcon(
                            icon = Icons.Outlined.ContentCopy,
                            description = "Copy reply",
                            onClick = { clipboard.setText(AnnotatedString(displayContent)) },
                        )
                        ActionIcon(
                            icon = if (message.feedback == 1) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                            description = "Good response",
                            tint = if (message.feedback == 1) MaterialTheme.colorScheme.primary else null,
                            onClick = { onFeedback(message, 1) },
                        )
                        ActionIcon(
                            icon = Icons.Outlined.ThumbDown,
                            description = "Bad response",
                            tint = if (message.feedback == -1) MaterialTheme.colorScheme.error else null,
                            onClick = { onFeedback(message, -1) },
                        )
                        ActionIcon(
                            icon = if (speaking) Icons.Outlined.StopCircle else Icons.Outlined.VolumeUp,
                            description = if (speaking) "Stop reading" else "Read aloud",
                            tint = if (speaking) MaterialTheme.colorScheme.primary else null,
                            onClick = { if (speaking) onStopSpeaking() else onSpeak(message) },
                        )
                        ActionIcon(
                            icon = Icons.Outlined.Refresh,
                            description = "Regenerate",
                            onClick = { onRegenerate(message) },
                        )
                        ActionIcon(
                            icon = Icons.Outlined.Share,
                            description = "Share reply",
                            onClick = { ShareUtils.shareText(context, "Reet AI reply", displayContent) },
                        )
                        Box {
                            ActionIcon(
                                icon = Icons.Outlined.MoreHoriz,
                                description = "More actions",
                                onClick = { menuOpen = true },
                            )
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Share") },
                                    onClick = {
                                        menuOpen = false
                                        ShareUtils.shareText(context, "Reet AI reply", displayContent)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export as PDF") },
                                    onClick = {
                                        menuOpen = false
                                        scope.launch {
                                            val file = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    ShareUtils.exportPdf(context, "Reet AI reply", displayContent)
                                                }.getOrNull()
                                            }
                                            if (file == null) {
                                                Toast.makeText(
                                                    context,
                                                    "Could not create the PDF.",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            } else {
                                                ShareUtils.shareFile(context, file, "application/pdf", "Reet AI reply")
                                            }
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Regenerate") },
                                    onClick = {
                                        menuOpen = false
                                        onRegenerate(message)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuOpen = false
                                        confirmingDelete = true
                                    },
                                )
                            }
                        }
                    }
                }

                if (message.modelLabel.isNotBlank()) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(10.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = message.modelLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color? = null,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(16.dp),
            tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun attachmentStrip(attachments: List<Attachment>, onPreview: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attachments.forEach { attachment ->
            if (attachment.kind == AttachmentKind.IMAGE) {
                AsyncImage(
                    model = modelFor(attachment.uri),
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        .clickable { onPreview(attachment.uri) },
                )
            } else {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(
                        imageVector = when (attachment.kind) {
                            AttachmentKind.PDF -> Icons.Outlined.PictureAsPdf
                            AttachmentKind.DOCUMENT -> Icons.Outlined.Description
                            AttachmentKind.IMAGE -> Icons.Outlined.Image
                            else -> Icons.Outlined.InsertDriveFile
                        },
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(modifier = Modifier.widthIn(max = 130.dp)) {
                        Text(
                            attachment.name,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            TimeUtils.humanSize(attachment.sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    }
                }
            }
        }
    }
}

fun modelFor(uri: String): Any = when {
    uri.startsWith("content://") || uri.startsWith("file://") -> uri
    uri.startsWith("/") -> File(uri)
    else -> uri
}

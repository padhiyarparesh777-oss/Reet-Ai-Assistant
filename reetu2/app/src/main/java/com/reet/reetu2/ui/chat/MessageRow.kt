package com.reet.reetu2.ui.chat

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.MenuBook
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.core.ActionStep
import com.reet.reetu2.core.ActionStepStatus as CoreActionStepStatus
import com.reet.reetu2.core.Attachment
import com.reet.reetu2.core.AttachmentKind
import com.reet.reetu2.core.Message
import com.reet.reetu2.core.Role
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.ReetuMark
import com.reet.reetu2.ui.components.TypingDots
import com.reet.reetu2.ui.markdown.MarkdownText
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.util.ShareUtils
import com.reet.reetu2.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeOnlyFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun formatMessageTime(timestamp: Long): String = runCatching {
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(timeOnlyFormatter)
}.getOrDefault("")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageRow(
    message: Message,
    isStreaming: Boolean,
    speaking: Boolean,
    isSpeakingTarget: Boolean = false,
    onEdit: (Message, String) -> Unit,
    onDelete: (Message) -> Unit,
    onRegenerate: (Message) -> Unit,
    onFeedback: (Message, Int) -> Unit,
    onSpeak: (Message) -> Unit,
    onStopSpeaking: () -> Unit,
    onReadAloud: ((Message) -> Unit)? = null,
    liveSteps: List<ActionStep> = emptyList(),
    revealedStepKeys: MutableMap<String, Boolean>? = null,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val type = LocalReetuTypography.current
    val animationsEnabled = LocalAnimationsEnabled.current

    var menuOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var previewingImage by remember { mutableStateOf<String?>(null) }
    var reasoningOpen by remember(message.id) { mutableStateOf(false) }

    var entered by remember(message.id) { mutableStateOf(!animationsEnabled) }
    LaunchedEffect(message.id, animationsEnabled) { entered = true }
    val entryAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 200 else 0),
        label = "msgAlpha",
    )
    val entryOffset by animateFloatAsState(
        targetValue = if (entered) 0f else 12f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 200 else 0),
        label = "msgOffset",
    )

    if (editing) {
        var value by remember { mutableStateOf(message.content) }
        AlertDialog(
            onDismissRequest = { editing = false },
            containerColor = ReetuColors.surface1,
            titleContentColor = ReetuColors.textPrimary,
            title = { Text("Edit message", style = type.title) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    textStyle = type.body.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ReetuColors.accent,
                        unfocusedBorderColor = ReetuColors.hairline,
                        cursorColor = ReetuColors.accent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (value.isNotBlank()) onEdit(message, value)
                        editing = false
                    },
                ) { Text("Save & resend", color = ReetuColors.accent) }
            },
            dismissButton = {
                TextButton(onClick = { editing = false }) {
                    Text("Cancel", color = ReetuColors.textSecondary)
                }
            },
        )
    }

    if (confirmingDelete) {
        ConfirmSheet(
            title = "Delete message?",
            detail = "This message will be removed from this conversation on this device.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { confirmingDelete = false },
            onConfirm = { onDelete(message) },
        )
    }

    previewingImage?.let { uri ->
        Dialog(onDismissRequest = { previewingImage = null }) {
            Surface(
                shape = RoundedCornerShape(ReetuRadius.lg),
                color = ReetuColors.surface1,
                border = BorderStroke(1.dp, ReetuColors.hairline),
            ) {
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
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = entryAlpha
                    translationY = entryOffset
                }
                .padding(vertical = 6.dp),
        ) {
            val bubbleMaxWidth = maxWidth * 0.78f
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
            ) {
                if (message.attachments.isNotEmpty()) {
                    AttachmentStrip(message.attachments) { previewingImage = it }
                }
                if (message.content.isNotBlank()) {
                    Box {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 20.dp,
                                topEnd = 20.dp,
                                bottomStart = 20.dp,
                                bottomEnd = 6.dp,
                            ),
                            color = ReetuColors.surface1,
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                            modifier = Modifier
                                .widthIn(max = bubbleMaxWidth)
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = { menuOpen = true },
                                ),
                        ) {
                            Text(
                                text = message.content,
                                style = type.body,
                                color = ReetuColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = ReetuColors.surface2,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Copy", color = ReetuColors.textPrimary) },
                                leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    clipboard.setText(AnnotatedString(message.content))
                                    menuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Edit", color = ReetuColors.textPrimary) },
                                leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuOpen = false
                                    editing = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Regenerate from here", color = ReetuColors.textPrimary) },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuOpen = false
                                    onRegenerate(message)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Share", color = ReetuColors.textPrimary) },
                                leadingIcon = { Icon(Icons.Outlined.Share, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuOpen = false
                                    ShareUtils.shareText(context, "Reetu2.0 message", message.content)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = ReetuColors.danger) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = ReetuColors.danger, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuOpen = false
                                    confirmingDelete = true
                                },
                            )
                        }
                    }
                }
            }
        }
    } else {
        val structuredSteps = if (liveSteps.isNotEmpty()) liveSteps else message.actionSteps
        val parsed = remember(
            message.content,
            message.modelLabel,
            message.isError,
            isStreaming,
            structuredSteps,
        ) {
            if (structuredSteps.isNotEmpty()) {
                ParsedAssistantContent(
                    prose = PhoneActionProtocol.stripControlTagsForDisplay(message.content).trim(),
                    steps = structuredSteps.mapIndexed { index, step -> coreStepToItem(step, index) },
                )
            } else {
                ActionStepParser.parse(
                    rawContent = message.content,
                    modelLabel = message.modelLabel,
                    isError = message.isError,
                    isStreaming = isStreaming,
                )
            }
        }
        val cleanModelLabel = remember(message.modelLabel) {
            message.modelLabel
                .replace("Reet · Phone Control", "Phone Control")
                .replace("Reet ·", "Reetu ·")
        }
        val speakingPulse = if (isSpeakingTarget && speaking && animationsEnabled) {
            val inf = rememberInfiniteTransition(label = "speakRail")
            val a by inf.animateFloat(
                initialValue = 0.25f,
                targetValue = 0.85f,
                animationSpec = infiniteRepeatable(tween(450), RepeatMode.Reverse),
                label = "railAlpha",
            )
            a
        } else if (isSpeakingTarget && speaking) {
            0.5f
        } else {
            0f
        }

        // Blinking caret during active text streaming
        var caretOn by remember(isStreaming) { mutableStateOf(true) }
        if (isStreaming && animationsEnabled) {
            LaunchedEffect(isStreaming) {
                while (true) {
                    delay(500L)
                    caretOn = !caretOn
                }
            }
        }

        val copyableText = remember(parsed, message.content) {
            buildString {
                if (parsed.prose.isNotBlank()) append(parsed.prose)
                if (parsed.steps.isNotEmpty()) {
                    if (isNotBlank()) append("\n\n")
                    parsed.steps.forEach { step ->
                        append("${step.title}: ${step.detail}\n")
                    }
                }
            }.trim().ifBlank { message.content }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .graphicsLayer {
                    alpha = entryAlpha
                    translationY = entryOffset
                }
                .padding(vertical = 10.dp),
        ) {
            if (speakingPulse > 0f) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(ReetuColors.accent.copy(alpha = speakingPulse)),
                )
                Spacer(Modifier.width(10.dp))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(if (animationsEnabled) Modifier.animateContentSize(tween(180)) else Modifier),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ReetuMark(size = 14.dp)
                    val metaLine = buildString {
                        append("Reetu")
                        val t = formatMessageTime(message.createdAt)
                        if (t.isNotBlank()) append(" · $t")
                        if (cleanModelLabel.isNotBlank()) append(" · $cleanModelLabel")
                    }
                    Text(
                        text = metaLine,
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(6.dp))

                if (message.reasoningText.isNotBlank()) {
                    Surface(
                        onClick = { reasoningOpen = !reasoningOpen },
                        shape = RoundedCornerShape(ReetuRadius.md),
                        color = ReetuColors.surface2,
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "Thought process",
                                    style = type.label,
                                    color = ReetuColors.textSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = if (reasoningOpen) "Hide" else "Show",
                                    style = type.meta,
                                    color = ReetuColors.textMuted,
                                )
                                Icon(
                                    imageVector = if (reasoningOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (reasoningOpen) "Hide thought process" else "Show thought process",
                                    tint = ReetuColors.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            AnimatedVisibility(visible = reasoningOpen) {
                                Text(
                                    text = message.reasoningText,
                                    style = type.bodySmall,
                                    color = ReetuColors.textSecondary,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (isStreaming && parsed.prose.isBlank() && parsed.steps.isEmpty()) {
                    TypingDots(modifier = Modifier.padding(vertical = 6.dp))
                }

                if (parsed.prose.isNotBlank()) {
                    if (message.isError && parsed.steps.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(ReetuRadius.md),
                            color = ReetuColors.surface2,
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.5.dp)
                                        .fillMaxHeight()
                                        .background(ReetuColors.danger),
                                )
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = "Error",
                                    tint = ReetuColors.danger,
                                    modifier = Modifier
                                        .padding(start = 12.dp)
                                        .size(18.dp),
                                )
                                Text(
                                    text = parsed.prose,
                                    style = type.bodySmall.copy(color = ReetuColors.textPrimary),
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    } else {
                        val rendered = if (isStreaming && caretOn) "${parsed.prose} ▌" else parsed.prose
                        MarkdownText(text = rendered)
                    }
                }

                if (parsed.steps.isNotEmpty()) {
                    if (parsed.prose.isNotBlank()) {
                        Spacer(Modifier.height(ReetuSpacing.xs))
                    }
                    ActionTimeline(
                        steps = parsed.steps,
                        revealedStepKeys = revealedStepKeys,
                        revealScopeKey = "m${message.id}",
                    )
                }

                if (message.attachments.isNotEmpty()) {
                    Spacer(Modifier.height(ReetuSpacing.xs))
                    AttachmentStrip(message.attachments) { previewingImage = it }
                }

                AnimatedVisibility(
                    visible = !isStreaming && (parsed.prose.isNotBlank() || parsed.steps.isNotEmpty()),
                    enter = if (animationsEnabled) fadeIn(tween(180)) + expandVertically() else fadeIn(tween(0)),
                    exit = fadeOut(tween(100)),
                ) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MessageActionIcon(
                            icon = Icons.Outlined.ContentCopy,
                            description = "Copy",
                            onClick = { clipboard.setText(AnnotatedString(copyableText)) },
                        )
                        MessageActionIcon(
                            icon = if (isSpeakingTarget && speaking) Icons.Outlined.StopCircle else Icons.Outlined.VolumeUp,
                            description = if (isSpeakingTarget && speaking) "Stop reading" else "Speak",
                            tint = if (isSpeakingTarget && speaking) ReetuColors.accent else ReetuColors.textSecondary,
                            onClick = {
                                if (isSpeakingTarget && speaking) onStopSpeaking() else onSpeak(message)
                            },
                        )
                        if (onReadAloud != null && copyableText.isNotBlank()) {
                            MessageActionIcon(
                                icon = Icons.Outlined.MenuBook,
                                description = "Read aloud fullscreen",
                                onClick = { onReadAloud(message) },
                            )
                        }
                        MessageActionIcon(
                            icon = Icons.Outlined.Refresh,
                            description = "Retry",
                            onClick = { onRegenerate(message) },
                        )
                        if (message.tokensIn > 0L || message.tokensOut > 0L || message.tokensReasoning > 0L) {
                            Surface(
                                shape = RoundedCornerShape(ReetuRadius.pill),
                                color = ReetuColors.surface2.copy(alpha = 0.7f),
                                modifier = Modifier.padding(horizontal = 4.dp),
                            ) {
                                val usageLabel = buildString {
                                    append("${message.tokensIn}↗ ${message.tokensOut}↘")
                                    if (message.tokensReasoning > 0L) append(" · 🧠${message.tokensReasoning}")
                                }
                                Text(
                                    text = usageLabel,
                                    style = type.meta,
                                    color = ReetuColors.textMuted,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Box {
                            MessageActionIcon(
                                icon = Icons.Outlined.MoreHoriz,
                                description = "More actions",
                                onClick = { menuOpen = true },
                            )
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                                containerColor = ReetuColors.surface2,
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Share", color = ReetuColors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.Share, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        menuOpen = false
                                        ShareUtils.shareText(context, "Reetu2.0 reply", copyableText)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export as PDF", color = ReetuColors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null, tint = ReetuColors.textSecondary, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        menuOpen = false
                                        scope.launch {
                                            val file = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    ShareUtils.exportPdf(context, "Reetu2.0 reply", copyableText)
                                                }.getOrNull()
                                            }
                                            if (file == null) {
                                                Toast.makeText(context, "Could not create the PDF.", Toast.LENGTH_SHORT).show()
                                            } else {
                                                ShareUtils.shareFile(context, file, "application/pdf", "Reetu2.0 reply")
                                            }
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (message.feedback == 1) "Liked ✓" else "Helpful", color = ReetuColors.textPrimary) },
                                    leadingIcon = {
                                        Icon(
                                            if (message.feedback == 1) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                            null,
                                            tint = if (message.feedback == 1) ReetuColors.accent else ReetuColors.textSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onFeedback(message, 1)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (message.feedback == -1) "Flagged ✓" else "Not helpful", color = ReetuColors.textPrimary) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.ThumbDown,
                                            null,
                                            tint = if (message.feedback == -1) ReetuColors.danger else ReetuColors.textSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onFeedback(message, -1)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete", color = ReetuColors.danger) },
                                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = ReetuColors.danger, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        menuOpen = false
                                        confirmingDelete = true
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun coreStepToItem(step: ActionStep, index: Int): ActionStepItem {
    val status = when (step.status) {
        CoreActionStepStatus.RUNNING -> ActionStepStatus.RUNNING
        CoreActionStepStatus.SUCCESS -> ActionStepStatus.SUCCESS
        CoreActionStepStatus.WARNING -> ActionStepStatus.WARNING
        CoreActionStepStatus.FAILED -> ActionStepStatus.FAILED
    }
    val duration = when {
        step.durationMs <= 0L -> ""
        step.durationMs >= 1000L -> String.format(Locale.US, "%.1fs", step.durationMs / 1000.0)
        else -> "${step.durationMs}ms"
    }
    val raw = buildList {
        if (step.argsSummary.isNotBlank()) add("Args: ${step.argsSummary}")
        val preview = step.valuePreview.trim()
        if (preview.isNotBlank() && !step.message.startsWith(preview)) {
            add(preview)
        }
    }.joinToString("\n")
    return ActionStepItem(
        id = step.id.ifBlank { "core-$index-${step.tool}-${step.timestamp}" },
        tool = step.tool,
        title = step.title.ifBlank { ActionStepParser.humanToolTitle(step.tool) },
        detail = step.message,
        status = status,
        rawDetails = raw,
        durationLabel = duration,
    )
}

@Composable
private fun MessageActionIcon(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color = ReetuColors.textSecondary,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.sizeIn(
            minWidth = ReetuSpacing.minTouchTarget,
            minHeight = ReetuSpacing.minTouchTarget,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(16.dp),
            tint = tint,
        )
    }
}

@Composable
private fun AttachmentStrip(attachments: List<Attachment>, onPreview: (String) -> Unit) {
    val type = LocalReetuTypography.current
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
                        .size(72.dp)
                        .clip(RoundedCornerShape(ReetuRadius.md))
                        .border(1.dp, ReetuColors.hairline, RoundedCornerShape(ReetuRadius.md))
                        .clickable { onPreview(attachment.uri) },
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(ReetuRadius.md),
                    color = ReetuColors.surface2,
                    border = BorderStroke(1.dp, ReetuColors.hairline),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
                            tint = ReetuColors.textSecondary,
                        )
                        Column(modifier = Modifier.widthIn(max = 130.dp)) {
                            Text(
                                attachment.name,
                                style = type.label,
                                color = ReetuColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                TimeUtils.humanSize(attachment.sizeBytes),
                                style = type.meta,
                                color = ReetuColors.textSecondary,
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

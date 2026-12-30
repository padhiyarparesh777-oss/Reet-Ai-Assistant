package com.reet.reetu2.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.reet.reetu2.core.Attachment
import com.reet.reetu2.core.AttachmentKind
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.util.TimeUtils
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatComposer(
    draft: String,
    attachments: List<Attachment>,
    isStreaming: Boolean,
    speaking: Boolean = false,
    webSearchEnabled: Boolean,
    planModeEnabled: Boolean = false,
    modelLabel: String = "Model",
    supportsImages: Boolean = true,
    transcriptionConfigured: Boolean = false,
    isListening: Boolean = false,
    isTranscribing: Boolean = false,
    voicePartial: String = "",
    onDraftChange: (String) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onStopSpeaking: () -> Unit = {},
    onToggleWebSearch: () -> Unit,
    onTogglePlanMode: (() -> Unit)? = null,
    onOpenModelPicker: () -> Unit = {},
    onAttachmentsPicked: (List<Uri>) -> Unit,
    onToggleMic: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val type = LocalReetuTypography.current
    val animationsEnabled = LocalAnimationsEnabled.current
    var showSheet by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(8),
    ) { uris -> if (uris.isNotEmpty()) onAttachmentsPicked(uris) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onAttachmentsPicked(listOf(uri)) }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onAttachmentsPicked(listOf(uri)) }

    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onAttachmentsPicked(listOf(uri)) }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) onAttachmentsPicked(listOf(uri)) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = cameraUri
        if (success && uri != null) onAttachmentsPicked(listOf(uri))
    }

    fun launchCamera() {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "reetu_photo_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraUri = uri
        cameraLauncher.launch(uri)
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) launchCamera() else onError("Camera permission is needed to take a photo.")
    }

    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            containerColor = ReetuColors.surface1,
            scrimColor = ReetuColors.scrim,
            shape = RoundedCornerShape(topStart = ReetuRadius.xl, topEnd = ReetuRadius.xl),
        ) {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.lg, vertical = ReetuSpacing.xs),
            ) {
                Text(
                    "Attach",
                    style = type.title,
                    color = ReetuColors.textPrimary,
                    modifier = Modifier.padding(vertical = ReetuSpacing.xs),
                )
                SheetOption(
                    title = "Image",
                    subtitle = if (supportsImages) "JPG, PNG or WEBP" else "Not supported by active model",
                    icon = Icons.Outlined.Image,
                    enabled = supportsImages,
                ) {
                    showSheet = false
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                }
                SheetOption(
                    title = "Camera",
                    subtitle = if (supportsImages) "Capture a photo" else "Not supported by active model",
                    icon = Icons.Outlined.PhotoCamera,
                    enabled = supportsImages,
                ) {
                    showSheet = false
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) launchCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
                }
                SheetOption("File", "TXT, DOCX, CSV, XLSX and more", Icons.Outlined.UploadFile) {
                    showSheet = false
                    filePicker.launch(arrayOf("*/*"))
                }
                SheetOption("Document", "PDF or Word, text extracted locally", Icons.Outlined.Description) {
                    showSheet = false
                    documentPicker.launch(
                        arrayOf(
                            "application/pdf",
                            "application/msword",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "text/plain",
                            "text/csv",
                        ),
                    )
                }
                SheetOption("PDF", "Pages of text and tables", Icons.Outlined.PictureAsPdf) {
                    showSheet = false
                    pdfPicker.launch(arrayOf("application/pdf"))
                }
                SheetOption(
                    title = "Audio",
                    subtitle = if (transcriptionConfigured) {
                        "MP3, WAV or M4A (auto-transcribed)"
                    } else {
                        "Configure transcription in Settings → Voice & Gemini Live → Voice, Gemini Live & Speech"
                    },
                    icon = Icons.Outlined.AudioFile,
                ) {
                    showSheet = false
                    audioPicker.launch("audio/*")
                }
                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = ReetuSpacing.md)
            .padding(bottom = ReetuSpacing.sm),
    ) {
        if (attachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = ReetuSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                attachments.forEachIndexed { index, attachment ->
                    Box {
                        Surface(
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            color = ReetuColors.surface2,
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .widthIn(max = 180.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 36.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (attachment.kind == AttachmentKind.IMAGE) {
                                    AsyncImage(
                                        model = modelFor(attachment.uri),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.InsertDriveFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = ReetuColors.textSecondary,
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(
                                        attachment.name,
                                        style = type.label,
                                        color = ReetuColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (attachment.extractedText.isNotBlank()) {
                                        Text(
                                            if (attachment.kind == AttachmentKind.AUDIO) "Transcribed" else "Text extracted",
                                            style = type.meta,
                                            color = ReetuColors.accent,
                                        )
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(ReetuSpacing.minTouchTarget)
                                .clip(CircleShape)
                                .clickable { onRemoveAttachment(index) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Remove attachment",
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(ReetuColors.surface1)
                                    .padding(3.dp),
                                tint = ReetuColors.textSecondary,
                            )
                        }
                    }
                }
            }
        }

        val micScale = if (isListening && animationsEnabled) {
            val infinite = rememberInfiniteTransition(label = "micPulse")
            val rawPulse by infinite.animateFloat(
                initialValue = 1f,
                targetValue = 1.1f,
                animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse),
                label = "micScale",
            )
            rawPulse
        } else {
            1f
        }

        val micContainerColor by animateColorAsState(
            targetValue = when {
                isListening || speaking -> ReetuColors.accentSoft
                else -> ReetuColors.surface2
            },
            animationSpec = tween(durationMillis = if (animationsEnabled) 180 else 0),
            label = "micBg",
        )
        val canSend = draft.isNotBlank() || attachments.isNotEmpty()
        val sendScale by animateFloatAsState(
            targetValue = if (canSend) 1f else 0.94f,
            animationSpec = tween(durationMillis = if (animationsEnabled) 120 else 0),
            label = "sendScale",
        )

        Surface(
            shape = RoundedCornerShape(ReetuRadius.lg),
            color = ReetuColors.surface1,
            border = BorderStroke(
                width = 1.dp,
                color = if (isListening) ReetuColors.accent.copy(alpha = 0.75f) else ReetuColors.hairline,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .then(if (animationsEnabled) Modifier.animateContentSize(tween(180)) else Modifier)
                    .padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (draft.isBlank()) {
                        Text(
                            text = when {
                                isTranscribing -> "Transcribing…"
                                isListening -> "Listening… ${voicePartial.ifBlank { "boliye" }}"
                                else -> "Message Reetu…"
                            },
                            style = type.body,
                            color = if (isListening || isTranscribing) ReetuColors.accent else ReetuColors.textSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = onDraftChange,
                        textStyle = type.body.copy(color = ReetuColors.textPrimary),
                        cursorBrush = SolidColor(ReetuColors.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp, max = 160.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { showSheet = true },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add attachment",
                            tint = ReetuColors.textSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    WebSearchChip(enabled = webSearchEnabled, onClick = onToggleWebSearch)
                    if (onTogglePlanMode != null) {
                        Spacer(Modifier.width(6.dp))
                        PlanModeChip(enabled = planModeEnabled, onClick = onTogglePlanMode)
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        ModelPillButton(
                            label = modelLabel,
                            onClick = onOpenModelPicker,
                        )
                    }

                    if (!isStreaming) {
                        FilledIconButton(
                            onClick = {
                                if (speaking && !isListening && !isTranscribing) onStopSpeaking() else onToggleMic()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .graphicsLayer {
                                    scaleX = micScale
                                    scaleY = micScale
                                },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = micContainerColor,
                                contentColor = if (isListening || speaking || isTranscribing) ReetuColors.accent else ReetuColors.textSecondary,
                            ),
                        ) {
                            Icon(
                                imageVector = if (isListening || speaking || isTranscribing) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = when {
                                    isTranscribing -> "Stop transcribing"
                                    isListening -> "Stop listening"
                                    speaking -> "Stop speaking"
                                    else -> "Voice input"
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        FilledIconButton(
                            onClick = onSend,
                            enabled = canSend,
                            modifier = Modifier
                                .size(48.dp)
                                .graphicsLayer {
                                    scaleX = sendScale
                                    scaleY = sendScale
                                },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = ReetuColors.accent,
                                contentColor = ReetuColors.accentInk,
                                disabledContainerColor = ReetuColors.surface2,
                                disabledContentColor = ReetuColors.textMuted,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Send,
                                contentDescription = "Send message",
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    } else {
                        if (canSend) {
                            FilledIconButton(
                                onClick = onSend,
                                modifier = Modifier.size(48.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = ReetuColors.accentSoft,
                                    contentColor = ReetuColors.accent,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Send,
                                    contentDescription = "Queue follow-up message",
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        FilledIconButton(
                            onClick = onStop,
                            modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = ReetuColors.surface2,
                                contentColor = ReetuColors.accent,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Stop,
                                contentDescription = "Stop generating",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanModeChip(enabled: Boolean, onClick: () -> Unit) {
    val type = LocalReetuTypography.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ReetuRadius.pill),
        color = if (enabled) ReetuColors.accentSoft else ReetuColors.surface2,
        border = BorderStroke(
            1.dp,
            if (enabled) ReetuColors.accent.copy(alpha = 0.5f) else ReetuColors.hairline,
        ),
        modifier = Modifier.sizeIn(minHeight = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Checklist,
                contentDescription = "Toggle plan mode",
                modifier = Modifier.size(14.dp),
                tint = if (enabled) ReetuColors.accent else ReetuColors.textSecondary,
            )
            Text(
                text = "Plan",
                style = type.meta,
                color = if (enabled) ReetuColors.accent else ReetuColors.textSecondary,
            )
        }
    }
}

@Composable
private fun WebSearchChip(enabled: Boolean, onClick: () -> Unit) {
    val type = LocalReetuTypography.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ReetuRadius.pill),
        color = if (enabled) ReetuColors.accentSoft else ReetuColors.surface2,
        border = BorderStroke(
            1.dp,
            if (enabled) ReetuColors.accent.copy(alpha = 0.5f) else ReetuColors.hairline,
        ),
        modifier = Modifier.sizeIn(minHeight = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Language,
                contentDescription = "Toggle web search",
                modifier = Modifier.size(14.dp),
                tint = if (enabled) ReetuColors.accent else ReetuColors.textSecondary,
            )
            Text(
                text = "Search",
                style = type.meta,
                color = if (enabled) ReetuColors.accent else ReetuColors.textSecondary,
            )
        }
    }
}

@Composable
private fun ModelPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = LocalReetuTypography.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ReetuRadius.pill),
        color = ReetuColors.surface2,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        modifier = modifier.sizeIn(minHeight = 48.dp, maxWidth = 140.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = label,
                style = type.meta,
                color = ReetuColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = "Choose model",
                tint = ReetuColors.textSecondary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun SheetOption(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val alpha = if (enabled) 1f else 0.45f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = 56.dp)
            .clip(RoundedCornerShape(ReetuRadius.md))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = CircleShape,
            color = ReetuColors.surface2,
            border = BorderStroke(1.dp, ReetuColors.hairline),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = ReetuColors.textPrimary.copy(alpha = alpha),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                title,
                style = type.body,
                color = ReetuColors.textPrimary.copy(alpha = alpha),
            )
            Text(
                subtitle,
                style = type.bodySmall,
                color = ReetuColors.textSecondary.copy(alpha = alpha),
            )
        }
    }
}

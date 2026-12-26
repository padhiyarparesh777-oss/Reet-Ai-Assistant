package com.reet.reetu2.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import kotlinx.coroutines.delay

enum class StatusTone { NEUTRAL, ACCENT, SUCCESS, WARNING, DANGER }

@Composable
fun ReetLogo(modifier: Modifier = Modifier, size: Int = 30) {
    ReetuMark(modifier = modifier, size = size.dp)
}

@Composable
fun BrandTitle(modifier: Modifier = Modifier) {
    val type = LocalReetuTypography.current
    Text(
        text = "Reetu",
        style = type.body.copy(fontWeight = FontWeight.Medium),
        color = ReetuColors.textPrimary,
        modifier = modifier,
    )
}

@Composable
fun Avatar(name: String, size: Int = 34, modifier: Modifier = Modifier) {
    val initials = remember(name) {
        name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .take(2).joinToString("") { it.first().uppercase() }
            .ifBlank { "U" }
    }
    Surface(
        modifier = modifier.size(size.dp),
        shape = CircleShape,
        color = ReetuColors.surface2,
        border = BorderStroke(1.dp, ReetuColors.hairline),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = initials,
                color = ReetuColors.accent,
                fontWeight = FontWeight.Medium,
                fontSize = (size * 0.36).sp,
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    tone: StatusTone = StatusTone.NEUTRAL,
    showDot: Boolean = false,
    container: Color? = null,
    content: Color? = null,
) {
    val type = LocalReetuTypography.current
    val resolvedContainer = container ?: when (tone) {
        StatusTone.NEUTRAL -> ReetuColors.surface2
        StatusTone.ACCENT -> ReetuColors.accentSoft
        StatusTone.SUCCESS -> ReetuColors.success.copy(alpha = 0.12f)
        StatusTone.WARNING -> ReetuColors.warning.copy(alpha = 0.12f)
        StatusTone.DANGER -> ReetuColors.danger.copy(alpha = 0.12f)
    }
    val resolvedContent = content ?: when (tone) {
        StatusTone.NEUTRAL -> ReetuColors.textSecondary
        StatusTone.ACCENT -> ReetuColors.accent
        StatusTone.SUCCESS -> ReetuColors.success
        StatusTone.WARNING -> ReetuColors.warning
        StatusTone.DANGER -> ReetuColors.danger
    }
    val border = when (tone) {
        StatusTone.NEUTRAL -> ReetuColors.hairline
        else -> resolvedContent.copy(alpha = 0.28f)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ReetuRadius.pill),
        color = resolvedContainer,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(resolvedContent),
                )
            }
            Text(
                text = text,
                style = type.meta,
                color = resolvedContent,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    val type = LocalReetuTypography.current
    Text(
        text = text.uppercase(),
        style = type.section,
        color = ReetuColors.textSecondary,
        modifier = modifier.padding(horizontal = ReetuSpacing.xxs, vertical = ReetuSpacing.xs),
    )
}

@Composable
fun PreferenceRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    SettingRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        trailing = trailing,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
) {
    SettingToggleRow(
        title = title,
        checked = checked,
        onCheckedChange = onCheckedChange,
        subtitle = subtitle,
        icon = icon,
    )
}

@Composable
fun SettingsCard(content: @Composable () -> Unit) {
    SettingsGroup { content() }
}

@Composable
fun SimpleTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    TopBar(
        title = title,
        onBack = onBack,
        actions = { actions() },
    )
}

@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val type = LocalReetuTypography.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(ReetuSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = ReetuColors.textSecondary,
            )
            Spacer(Modifier.height(ReetuSpacing.md))
        }
        Text(
            text = title,
            style = type.body.copy(fontWeight = FontWeight.Medium),
            color = ReetuColors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = type.bodySmall,
            color = ReetuColors.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(ReetuSpacing.md))
            action()
        }
    }
}

@Composable
fun TypingDots(modifier: Modifier = Modifier) {
    val animations = LocalAnimationsEnabled.current
    val transition = rememberInfiniteTransition(label = "typing")
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(3) { index ->
            val alpha = if (animations) {
                val animated by transition.animateFloat(
                    initialValue = 0.28f,
                    targetValue = 0.95f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(520, delayMillis = index * 140, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "dot$index",
                )
                animated
            } else {
                0.7f
            }
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(ReetuColors.accent.copy(alpha = alpha)),
            )
        }
    }
}

@Composable
fun RenameDialog(
    initial: String,
    title: String = "Rename",
    label: String = "Name",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    val type = LocalReetuTypography.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ReetuColors.surface1,
        titleContentColor = ReetuColors.textPrimary,
        textContentColor = ReetuColors.textSecondary,
        title = { Text(title, style = type.title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                shape = RoundedCornerShape(ReetuRadius.sm),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ReetuColors.accent,
                    unfocusedBorderColor = ReetuColors.hairline,
                    focusedTextColor = ReetuColors.textPrimary,
                    unfocusedTextColor = ReetuColors.textPrimary,
                    cursorColor = ReetuColors.accent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (value.isNotBlank()) {
                        onConfirm(value.trim())
                        onDismiss()
                    }
                },
            ) { Text("Save", color = ReetuColors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ReetuColors.textSecondary)
            }
        },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "Delete",
    destructive: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ConfirmSheet(
        title = title,
        detail = message,
        confirmLabel = confirmLabel,
        destructive = destructive,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

@Composable
fun InlineBanner(
    message: String,
    modifier: Modifier = Modifier,
    tone: StatusTone = StatusTone.ACCENT,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    autoDismissMs: Long? = if (tone == StatusTone.SUCCESS) 4000L else null,
) {
    val type = LocalReetuTypography.current
    if (autoDismissMs != null && onDismiss != null) {
        LaunchedEffect(message) {
            delay(autoDismissMs)
            onDismiss()
        }
    }
    val railColor = when (tone) {
        StatusTone.NEUTRAL -> ReetuColors.textSecondary
        StatusTone.ACCENT -> ReetuColors.accent
        StatusTone.SUCCESS -> ReetuColors.success
        StatusTone.WARNING -> ReetuColors.warning
        StatusTone.DANGER -> ReetuColors.danger
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ReetuColors.surface2,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        shape = RoundedCornerShape(ReetuRadius.md),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(railColor),
            )
            Text(
                text = message,
                style = type.bodySmall,
                color = ReetuColors.textPrimary,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = ReetuSpacing.sm, vertical = 10.dp),
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                ) {
                    Text(actionLabel, style = type.label, color = railColor)
                }
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss",
                        tint = ReetuColors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun BannerBar(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val isError = message.contains("fail", ignoreCase = true) ||
        message.contains("error", ignoreCase = true) ||
        message.contains("needed", ignoreCase = true) ||
        message.contains("not ", ignoreCase = true)
    InlineBanner(
        message = message,
        tone = if (isError) StatusTone.WARNING else StatusTone.ACCENT,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

@Composable
fun SaveTick(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Icon(
            imageVector = Icons.Outlined.Check,
            contentDescription = "Saved",
            tint = ReetuColors.success,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun DelayedAppear(content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(60)
        visible = true
    }
    AnimatedVisibility(visible = visible, enter = fadeIn()) { content() }
}

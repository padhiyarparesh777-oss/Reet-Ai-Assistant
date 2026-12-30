package com.reet.reetu2.ui.permissions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

@Composable
fun PermissionRow(
    title: String,
    purpose: String,
    granted: Boolean,
    icon: ImageVector,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    isEssential: Boolean = true,
    hint: String? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    grantedActionLabel: String = "Open system settings",
    onGrantedAction: (() -> Unit)? = onAction,
) {
    val type = LocalReetuTypography.current
    var expanded by remember { mutableStateOf(false) }

    val dotColor = when {
        granted -> ReetuColors.success
        isEssential -> ReetuColors.warning
        else -> ReetuColors.textMuted
    }
    val statusText = if (granted) "On" else "Off"
    val cd = "$title, $statusText. $purpose"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = cd },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 64.dp)
                .clip(RoundedCornerShape(ReetuRadius.md))
                .clickable {
                    if (granted) expanded = !expanded else onAction()
                }
                .padding(horizontal = ReetuSpacing.md, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(12.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (!granted && isEssential) ReetuColors.accent else ReetuColors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = type.body,
                    color = ReetuColors.textPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = purpose,
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
            }
            Spacer(Modifier.width(ReetuSpacing.sm))
            if (granted) {
                StatusPill(
                    text = "On",
                    tone = StatusTone.SUCCESS,
                    showDot = true,
                )
            } else {
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    border = BorderStroke(
                        1.dp,
                        if (isEssential) ReetuColors.accent.copy(alpha = 0.65f) else ReetuColors.hairline,
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (isEssential) ReetuColors.accent else ReetuColors.textPrimary,
                    ),
                    modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                ) {
                    Text(
                        text = actionLabel,
                        style = type.label,
                        maxLines = 1,
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded || (!granted && !hint.isNullOrBlank())) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 52.dp, end = ReetuSpacing.md, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!hint.isNullOrBlank()) {
                    Text(
                        text = hint,
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                }
                if (!granted && !secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                    TextButton(
                        onClick = onSecondaryAction,
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Text(
                            text = secondaryActionLabel,
                            style = type.label,
                            color = ReetuColors.accent,
                        )
                    }
                }
                if (granted && onGrantedAction != null) {
                    TextButton(
                        onClick = onGrantedAction,
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Text(
                            text = grantedActionLabel,
                            style = type.label,
                            color = ReetuColors.accent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionSectionCard(
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 2.dp)) {
            content()
        }
    }
}

@Composable
fun PermissionRowDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = ReetuColors.hairline,
        modifier = Modifier.padding(start = 52.dp),
    )
}

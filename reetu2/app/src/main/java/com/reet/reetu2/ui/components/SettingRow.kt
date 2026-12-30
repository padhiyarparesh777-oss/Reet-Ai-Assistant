package com.reet.reetu2.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.view.HapticFeedbackConstants
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

@Composable
fun SettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(vertical = 2.dp), content = content)
    }
}

@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    icon: ImageVector? = null,
    showChevron: Boolean = false,
    enabled: Boolean = true,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val type = LocalReetuTypography.current
    val alpha = if (enabled) 1f else 0.45f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .sizeIn(minHeight = 56.dp)
            .clip(RoundedCornerShape(ReetuRadius.md))
            .clickable(enabled = enabled && onClick != null) { onClick?.invoke() }
            .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ReetuColors.textSecondary.copy(alpha = alpha),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = type.body,
                color = ReetuColors.textPrimary.copy(alpha = alpha),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary.copy(alpha = alpha),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Spacer(Modifier.width(ReetuSpacing.xs))
            Text(
                text = value,
                style = type.bodySmall,
                color = ReetuColors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 132.dp),
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(ReetuSpacing.sm))
            trailing()
        } else if (showChevron) {
            Spacer(Modifier.width(ReetuSpacing.xs))
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = ReetuColors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun SettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val type = LocalReetuTypography.current
    val alpha = if (enabled) 1f else 0.45f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .sizeIn(minHeight = 56.dp)
            .clip(RoundedCornerShape(ReetuRadius.md))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ReetuColors.textSecondary.copy(alpha = alpha),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = type.body,
                color = ReetuColors.textPrimary.copy(alpha = alpha),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary.copy(alpha = alpha),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(Modifier.width(ReetuSpacing.sm))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {},
            colors = SwitchDefaults.colors(
                checkedThumbColor = ReetuColors.accentInk,
                checkedTrackColor = ReetuColors.accent,
                checkedBorderColor = ReetuColors.accent,
                uncheckedThumbColor = ReetuColors.textSecondary,
                uncheckedTrackColor = ReetuColors.surface2,
                uncheckedBorderColor = ReetuColors.hairline,
            ),
        )
    }
}

/**
 * Collapsible settings group that stays closed on normal taps and opens only on a
 * deliberate long-press, keeping secondary or power-user controls out of everyday view.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LongPressAdvancedCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val type = LocalReetuTypography.current
    val view = LocalView.current
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    var holdHint by remember { mutableStateOf(false) }

    val animations = LocalAnimationsEnabled.current
    SettingsGroup(
        modifier = modifier.then(
            if (animations) {
                Modifier.animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            } else {
                Modifier
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 56.dp)
                .clip(RoundedCornerShape(ReetuRadius.md))
                .combinedClickable(
                    onClickLabel = "Show long-press hint",
                    onLongClickLabel = "Unlock advanced options",
                    onClick = {
                        if (expanded) {
                            expanded = false
                            holdHint = false
                        } else {
                            holdHint = true
                        }
                    },
                    onLongClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        expanded = !expanded
                        holdHint = false
                    },
                )
                .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (expanded) ReetuColors.accent else ReetuColors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = type.body,
                    color = ReetuColors.textPrimary,
                )
                Text(
                    text = when {
                        expanded -> "Unlocked · Tap header or hold to hide"
                        holdHint -> "Press & hold for 0.5s to unlock"
                        else -> subtitle
                    },
                    style = type.bodySmall,
                    color = if (holdHint) ReetuColors.accent else ReetuColors.textSecondary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(ReetuRadius.pill),
                color = if (expanded) ReetuColors.accentSoft else ReetuColors.surface2,
                border = BorderStroke(
                    1.dp,
                    if (expanded) ReetuColors.accent.copy(alpha = 0.6f) else ReetuColors.hairline,
                ),
            ) {
                Text(
                    text = if (expanded) "OPEN" else "HOLD",
                    style = type.meta,
                    fontWeight = FontWeight.SemiBold,
                    color = if (expanded) ReetuColors.accent else ReetuColors.textMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = if (animations) {
                expandVertically(tween(240, easing = FastOutSlowInEasing)) + fadeIn(tween(220))
            } else {
                fadeIn(tween(0))
            },
            exit = if (animations) {
                shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(150))
            } else {
                fadeOut(tween(0))
            },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                content()
            }
        }
    }
}

/** Pair of equal-height 2-column grid cells inside a scrollable settings page. */
@Composable
fun SettingsGridPair(
    modifier: Modifier = Modifier,
    left: @Composable (Modifier) -> Unit,
    right: (@Composable (Modifier) -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
    ) {
        left(Modifier.weight(1f).fillMaxHeight())
        if (right != null) {
            right(Modifier.weight(1f).fillMaxHeight())
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

/** Minimal futuristic 2-column settings grid tile with icon container, optional badge & spring press feedback. */
@Composable
fun SettingsGridCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    accentColor: Color = ReetuColors.accent,
    highlighted: Boolean = false,
) {
    val type = LocalReetuTypography.current
    val animations = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animations) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "gridCardScale",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            pressed -> accentColor.copy(alpha = 0.72f)
            highlighted -> accentColor.copy(alpha = 0.45f)
            else -> ReetuColors.hairline
        },
        animationSpec = tween(if (animations) 180 else 0),
        label = "gridCardBorder",
    )

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(ReetuRadius.lg))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(ReetuRadius.lg),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                if (!badge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(ReetuRadius.pill),
                        color = accentColor.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = badge,
                            style = type.meta,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = type.label.copy(fontWeight = FontWeight.SemiBold),
                    color = ReetuColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = type.meta,
                    color = ReetuColors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Interactive 2-column quick toggle grid tile with animated icon accent, switch & spring feedback. */
@Composable
fun SettingsQuickToggleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val type = LocalReetuTypography.current
    val animations = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animations) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "toggleCardScale",
    )
    val iconBg by animateColorAsState(
        targetValue = if (checked) ReetuColors.accent.copy(alpha = 0.16f) else ReetuColors.surface2,
        animationSpec = tween(if (animations) 200 else 0),
        label = "toggleIconBg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (checked) ReetuColors.accent else ReetuColors.textSecondary,
        animationSpec = tween(if (animations) 200 else 0),
        label = "toggleIconTint",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) ReetuColors.accent.copy(alpha = 0.45f) else ReetuColors.hairline,
        animationSpec = tween(if (animations) 200 else 0),
        label = "toggleBorder",
    )

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(ReetuRadius.lg))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = onCheckedChange,
            ),
        shape = RoundedCornerShape(ReetuRadius.lg),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(iconBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    modifier = Modifier.clearAndSetSemantics {},
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ReetuColors.accentInk,
                        checkedTrackColor = ReetuColors.accent,
                        checkedBorderColor = ReetuColors.accent,
                        uncheckedThumbColor = ReetuColors.textSecondary,
                        uncheckedTrackColor = ReetuColors.surface2,
                        uncheckedBorderColor = ReetuColors.hairline,
                    ),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = type.label.copy(fontWeight = FontWeight.SemiBold),
                    color = ReetuColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = type.meta,
                    color = ReetuColors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

package com.reet.reetu2.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

enum class ActionStepStatus {
    RUNNING,
    SUCCESS,
    WARNING,
    FAILED,
}

data class ActionStepItem(
    val id: String,
    val tool: String,
    val title: String,
    val detail: String,
    val status: ActionStepStatus,
    val rawDetails: String = "",
    val durationLabel: String = "",
)

@Composable
fun ActionStepCard(
    step: ActionStepItem,
    modifier: Modifier = Modifier,
) {
    val type = LocalReetuTypography.current
    val animations = LocalAnimationsEnabled.current
    var expanded by remember(step.id) { mutableStateOf(false) }
    var textOverflows by remember(step.id, step.detail) { mutableStateOf(false) }

    val shimmerAlpha = if (step.status == ActionStepStatus.RUNNING && animations) {
        val transition = rememberInfiniteTransition(label = "stepShimmer")
        val a by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(ReetuMotion.activeStepShimmerMs, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "railAlpha",
        )
        a
    } else {
        1f
    }

    val statusColor = when (step.status) {
        ActionStepStatus.RUNNING -> ReetuColors.accent
        ActionStepStatus.SUCCESS -> ReetuColors.success
        ActionStepStatus.WARNING -> ReetuColors.warning
        ActionStepStatus.FAILED -> ReetuColors.danger
    }
    val statusGlyph = when (step.status) {
        ActionStepStatus.RUNNING -> "●"
        ActionStepStatus.SUCCESS -> "✓"
        ActionStepStatus.WARNING -> "!"
        ActionStepStatus.FAILED -> "✕"
    }
    val statusName = when (step.status) {
        ActionStepStatus.RUNNING -> "running"
        ActionStepStatus.SUCCESS -> "succeeded"
        ActionStepStatus.WARNING -> "needs attention"
        ActionStepStatus.FAILED -> "failed"
    }

    val hasExtraRaw = step.rawDetails.isNotBlank() && step.rawDetails != step.detail
    val isMultilineOrLong = step.detail.contains('\n') || textOverflows
    val hasExpandableDetails = hasExtraRaw || isMultilineOrLong || expanded
    val cd = "Step: ${step.title}, $statusName. ${step.detail}"

    Surface(
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface2,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = cd }
            .then(
                if (hasExpandableDetails) {
                    Modifier
                        .sizeIn(minHeight = ReetuSpacing.minTouchTarget)
                        .clip(RoundedCornerShape(ReetuRadius.md))
                        .clickable { expanded = !expanded }
                } else {
                    Modifier
                },
            ),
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
                    .background(statusColor.copy(alpha = shimmerAlpha)),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = ReetuSpacing.sm, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = statusGlyph,
                            style = type.meta.copy(fontWeight = FontWeight.Bold),
                            color = statusColor,
                        )
                    }

                    val headerText = if (step.detail.isNotBlank()) {
                        "${step.title}  →  ${step.detail}"
                    } else {
                        step.title
                    }
                    Text(
                        text = headerText,
                        style = type.bodySmall.copy(
                            color = ReetuColors.textPrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layoutResult ->
                            if (layoutResult.hasVisualOverflow) {
                                textOverflows = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )

                    if (hasExpandableDetails) {
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "Collapse step details" else "Expand step details",
                            tint = ReetuColors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                val metaText = buildString {
                    append(step.tool)
                    if (step.durationLabel.isNotBlank()) {
                        append(" · ")
                        append(step.durationLabel)
                    }
                }
                Text(
                    text = metaText,
                    style = type.mono.copy(
                        fontSize = type.meta.fontSize,
                        lineHeight = type.meta.lineHeight,
                        color = ReetuColors.textSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                AnimatedVisibility(visible = expanded && hasExtraRaw) {
                    Column {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            color = ReetuColors.surface1,
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = step.rawDetails,
                                style = type.mono.copy(color = ReetuColors.textSecondary),
                                modifier = Modifier.padding(ReetuSpacing.xs),
                            )
                        }
                    }
                }
            }
        }
    }
}

package com.reet.reetu2.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmSheet(
    title: String,
    detail: String = "",
    confirmLabel: String = "Confirm",
    cancelLabel: String = "Cancel",
    destructive: Boolean = false,
    autoCancelMillis: Long? = null,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val animations = LocalAnimationsEnabled.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var progress by remember(autoCancelMillis) { mutableFloatStateOf(1f) }

    if (autoCancelMillis != null && autoCancelMillis > 0L) {
        LaunchedEffect(autoCancelMillis) {
            val start = System.currentTimeMillis()
            while (true) {
                val elapsed = System.currentTimeMillis() - start
                val remaining = (1f - elapsed.toFloat() / autoCancelMillis.toFloat()).coerceIn(0f, 1f)
                progress = remaining
                if (elapsed >= autoCancelMillis) {
                    onDismiss()
                    break
                }
                delay(50L)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ReetuColors.surface1,
        scrimColor = ReetuColors.scrim,
        shape = RoundedCornerShape(topStart = ReetuRadius.xl, topEnd = ReetuRadius.xl),
        dragHandle = null,
    ) {
        Surface(
            color = ReetuColors.surface1,
            border = BorderStroke(1.dp, ReetuColors.hairline),
            shape = RoundedCornerShape(topStart = ReetuRadius.xl, topEnd = ReetuRadius.xl),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.lg, vertical = ReetuSpacing.lg),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = type.title,
                            color = ReetuColors.textPrimary,
                        )
                        if (detail.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = detail,
                                style = type.bodySmall,
                                color = ReetuColors.textSecondary,
                            )
                        }
                    }
                    if (autoCancelMillis != null) {
                        Box(
                            modifier = Modifier.size(36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val ringColor = if (destructive) ReetuColors.danger else ReetuColors.warning
                            Canvas(modifier = Modifier.size(32.dp)) {
                                drawCircle(
                                    color = ReetuColors.hairline,
                                    style = Stroke(width = 2.5.dp.toPx()),
                                )
                                drawArc(
                                    color = ringColor,
                                    startAngle = -90f,
                                    sweepAngle = (if (animations) progress else 1f) * 360f,
                                    useCenter = false,
                                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(ReetuSpacing.lg))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ReetuSpacing.sm, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Text(
                            text = cancelLabel,
                            style = type.label,
                            color = ReetuColors.textSecondary,
                        )
                    }
                    Button(
                        onClick = {
                            onConfirm()
                            onDismiss()
                        },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (destructive) ReetuColors.danger else ReetuColors.accent,
                            contentColor = ReetuColors.accentInk,
                        ),
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Text(
                            text = confirmLabel,
                            style = type.label,
                            color = ReetuColors.accentInk,
                        )
                    }
                }
            }
        }
    }
}

val DefaultT2ConfirmTimeoutMs: Long = ReetuMotion.confirmAutoCancelMs

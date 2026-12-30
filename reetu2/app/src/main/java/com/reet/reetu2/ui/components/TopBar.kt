package com.reet.reetu2.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

@Composable
fun TopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    transparent: Boolean = false,
    showHairline: Boolean = !transparent,
    leading: (@Composable () -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val type = LocalReetuTypography.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (transparent) ReetuColors.bg.copy(alpha = 0f) else ReetuColors.bg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ReetuSpacing.topBarHeight)
                .padding(horizontal = ReetuSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.sizeIn(
                        minWidth = ReetuSpacing.minTouchTarget,
                        minHeight = ReetuSpacing.minTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = ReetuColors.textPrimary,
                    )
                }
            } else if (leading != null) {
                Spacer(Modifier.width(ReetuSpacing.xs))
                leading()
                Spacer(Modifier.width(ReetuSpacing.sm))
            } else {
                Spacer(Modifier.width(ReetuSpacing.sm))
            }

            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = ReetuSpacing.minTouchTarget)
                    .then(
                        if (onTitleClick != null) {
                            Modifier
                                .clip(RoundedCornerShape(ReetuRadius.sm))
                                .clickable(role = Role.Button) { onTitleClick() }
                                .padding(horizontal = ReetuSpacing.xxs)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Text(
                    text = title,
                    style = type.title,
                    color = ReetuColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                content = actions,
            )
        }
        if (showHairline) {
            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
        }
    }
}

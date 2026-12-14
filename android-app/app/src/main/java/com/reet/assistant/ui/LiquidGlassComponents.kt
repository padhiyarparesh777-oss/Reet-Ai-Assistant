package com.reet.assistant.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassPalette.current
    val transition = rememberInfiniteTransition(label = "liquid-orbs")
    val driftA by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "driftA",
    )
    val driftB by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 15000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "driftB",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(glass.bgTop, glass.bgMid, glass.bgBottom)
                )
            )
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .blur(if (glass.isDark) 75.dp else 55.dp)
        ) {
            val w = size.width
            val h = size.height
            drawCircle(
                color = glass.orbA,
                radius = w * 0.45f,
                center = Offset(w * (0.18f + 0.14f * driftA), h * (0.16f + 0.08f * driftB)),
            )
            drawCircle(
                color = glass.orbB,
                radius = w * 0.42f,
                center = Offset(w * (0.85f - 0.16f * driftA), h * (0.42f + 0.10f * driftA)),
            )
            drawCircle(
                color = glass.orbC,
                radius = w * 0.48f,
                center = Offset(w * (0.28f + 0.20f * driftB), h * (0.82f - 0.08f * driftA)),
            )
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    alphaTop: Float = 0.84f,
    alphaBottom: Float = 0.58f,
    tint: Color? = null,
    borderTint: Color? = null,
    elevation: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassPalette.current
    val fillColors = if (tint != null) {
        listOf(
            tint.copy(alpha = alphaTop),
            tint.copy(alpha = alphaBottom),
        )
    } else {
        listOf(glass.glassTop, glass.glassBottom)
    }
    val borderBrush = if (borderTint != null) {
        Brush.linearGradient(
            colors = listOf(
                borderTint.copy(alpha = 0.55f),
                glass.glassBorderMid,
                borderTint.copy(alpha = 0.28f),
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                glass.glassBorderStart,
                glass.glassBorderMid,
                glass.glassBorderEnd,
            )
        )
    }

    val defaultShadowSpot = if (glass.isDark) Color.Black else Color(0xFF38BDF8)
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = (borderTint ?: Color(0xFF000000)).copy(alpha = if (glass.isDark) 0.55f else 0.16f),
                spotColor = (borderTint ?: defaultShadowSpot).copy(alpha = if (glass.isDark) 0.24f else 0.18f),
            )
            .clip(shape)
            .background(Brush.verticalGradient(colors = fillColors))
            .border(
                width = if (borderTint != null) 1.2.dp else if (glass.isDark) 0.9.dp else 1.2.dp,
                brush = borderBrush,
                shape = shape,
            ),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

@Composable
fun WaterDropButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    accentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed && enabled -> 0.93f
            accent -> 1.03f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "water-btn-scale",
    )

    val defaultAccentTop = if (glass.isDark) Color(0xFF10A37F) else Color(0xFF38BDF8)
    val defaultAccentBottom = if (glass.isDark) Color(0xFF0B7D60) else Color(0xFF0284C7)

    val topTarget = when {
        accent && accentColor != null -> accentColor.copy(alpha = if (enabled) 0.94f else 0.45f)
        accent -> defaultAccentTop.copy(alpha = if (enabled) 0.96f else 0.42f)
        else -> glass.buttonTop.copy(alpha = if (enabled) glass.buttonTop.alpha else 0.45f)
    }
    val bottomTarget = when {
        accent && accentColor != null -> Color(
            red = (accentColor.red * 0.78f).coerceIn(0f, 1f),
            green = (accentColor.green * 0.78f).coerceIn(0f, 1f),
            blue = (accentColor.blue * 0.85f).coerceIn(0f, 1f),
            alpha = if (enabled) 0.96f else 0.45f,
        )
        accent -> defaultAccentBottom.copy(alpha = if (enabled) 0.98f else 0.42f)
        else -> glass.buttonBottom.copy(alpha = if (enabled) glass.buttonBottom.alpha else 0.35f)
    }
    val animTop by animateColorAsState(targetValue = topTarget, animationSpec = tween(220), label = "btn-top")
    val animBottom by animateColorAsState(targetValue = bottomTarget, animationSpec = tween(220), label = "btn-bottom")

    val bgBrush = Brush.verticalGradient(colors = listOf(animTop, animBottom))

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            glass.glassBorderStart,
            if (accent) {
                (accentColor ?: defaultAccentTop).copy(alpha = 0.75f)
            } else {
                glass.glassBorderEnd
            },
        )
    )

    val fgColor = if (accent) {
        Color.White
    } else {
        glass.buttonText.copy(alpha = if (enabled) 1f else 0.55f)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (enabled) (if (accent) 9.dp else 5.dp) else 1.dp,
                shape = CircleShape,
                ambientColor = (accentColor ?: Color.Black).copy(alpha = if (glass.isDark) 0.40f else 0.20f),
                spotColor = (accentColor ?: defaultAccentTop).copy(alpha = if (glass.isDark) 0.22f else 0.28f),
            )
            .clip(CircleShape)
            .background(bgBrush)
            .border(if (glass.isDark) 0.9.dp else 1.2.dp, borderBrush, CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            content()
        }
    }
}

@Composable
fun AnimatedThinkingDots(
    color: Color,
    label: String? = null,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "thinking-dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "dot-phase",
    )
    Row(
        modifier = modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(3) { idx ->
            val distance = kotlin.math.abs(phase - idx).let { d -> if (d > 1.5f) 3f - d else d }
            val active = (1f - (distance / 1.2f)).coerceIn(0.25f, 1f)
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        scaleX = 0.78f + 0.42f * active
                        scaleY = 0.78f + 0.42f * active
                        alpha = active
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
        if (!label.isNullOrBlank()) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

data class WaterTabItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val badge: String? = null,
)

@Composable
fun WaterDropBottomBar(
    items: List<WaterTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val glass = LocalGlassPalette.current
    val outerPadding = if (compact) PaddingValues(horizontal = 0.dp, vertical = 4.dp) else PaddingValues(horizontal = 14.dp, vertical = 8.dp)
    val barHeight = if (compact) 48.dp else 60.dp
    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(outerPadding)
            .height(barHeight),
        shape = RoundedCornerShape(30.dp),
        elevation = if (compact) 6.dp else 14.dp,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp),
        ) {
            val tabWidth = maxWidth / items.size.coerceAtLeast(1)
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "water-drop-tab",
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .padding(2.dp)
                    .shadow(
                        elevation = if (glass.isDark) 4.dp else 6.dp,
                        shape = RoundedCornerShape(26.dp),
                        spotColor = if (glass.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFF38BDF8).copy(alpha = 0.28f),
                    )
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(glass.waterTabActiveTop, glass.waterTabActiveBottom)
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = glass.glassBorderStart,
                        shape = RoundedCornerShape(26.dp),
                    )
            )

            Row(modifier = Modifier.fillMaxSize()) {
                items.forEachIndexed { index, item ->
                    val isSelected = index == selectedIndex
                    val scale by animateFloatAsState(
                        targetValue = if (isSelected) 1.04f else 0.96f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "tab-item-scale",
                    )
                    val contentColor = if (isSelected) {
                        if (glass.isDark) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(26.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelect(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (compact) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = contentColor,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!item.badge.isNullOrBlank()) {
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = item.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = contentColor,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label,
                                        tint = contentColor,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    if (!item.badge.isNullOrBlank()) {
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = item.badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = contentColor,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ObsidianGroupedSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlassPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        LiquidGlassSurface(
            shape = RoundedCornerShape(20.dp),
            alphaTop = if (glass.isDark) 0.96f else 0.88f,
            alphaBottom = if (glass.isDark) 0.92f else 0.68f,
            elevation = if (glass.isDark) 4.dp else 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
fun ObsidianListRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    badgeText: String? = null,
    badgeColor: Color = iconTint,
    showDividerAfter: Boolean = false,
    onClick: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "list-row-scale",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconTint.copy(alpha = if (glass.isDark) 0.16f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeColor.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(20.dp),
            )
        }
        if (showDividerAfter) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 62.dp, end = 14.dp),
                thickness = 0.6.dp,
                color = if (glass.isDark) Color.White.copy(alpha = 0.07f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            )
        }
    }
}

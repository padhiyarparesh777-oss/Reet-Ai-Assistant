package com.reet.reetu2.ui.dashboard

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.ui.theme.ReetuColors

enum class JarvisNavTab(
    val label: String,
    val icon: ImageVector,
) {
    VOICE("Voice", Icons.Outlined.Mic),
    SKILLS("Skills", Icons.Outlined.GridView),
    CONTROL("Control", Icons.Outlined.Tune),
    LOGS("Logs", Icons.Outlined.Description),
    SETTINGS("Settings", Icons.Outlined.Settings),
}

/**
 * Futuristic angled HUD bottom navigation bar for Voice, Skills, Control, Logs, and Settings.
 */
@Composable
fun JarvisBottomNavBar(
    selectedTab: JarvisNavTab,
    onSelectTab: (JarvisNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cyan = ReetuColors.hudCyan
    val green = ReetuColors.hudGreen

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(ReetuColors.hudNavBg)
            .drawBehind {
                val w = size.width
                val cut = 26.dp.toPx()
                val drop = 6.dp.toPx()
                val path = Path().apply {
                    moveTo(0f, drop)
                    lineTo(w * 0.24f - cut, drop)
                    lineTo(w * 0.24f, 0f)
                    lineTo(w * 0.76f, 0f)
                    lineTo(w * 0.76f + cut, drop)
                    lineTo(w, drop)
                }
                drawPath(path, color = cyan.copy(alpha = 0.65f), style = Stroke(width = 1.2.dp.toPx()))
                // Subtle center node dots
                drawCircle(green, radius = 2.dp.toPx(), center = Offset(w * 0.24f, 0f))
                drawCircle(green, radius = 2.dp.toPx(), center = Offset(w * 0.76f, 0f))
            }
            .padding(top = 6.dp, bottom = 4.dp, start = 10.dp, end = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            JarvisNavTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                val tint = if (selected) green else ReetuColors.textSecondary
                val bg = if (selected) green.copy(alpha = 0.14f) else Color.Transparent

                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg)
                        .clickable(role = Role.Tab) { onSelectTab(tab) }
                        .sizeIn(minWidth = 56.dp, minHeight = 46.dp)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .semantics {
                            role = Role.Tab
                            contentDescription = "${tab.label} section"
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        color = if (selected) green else ReetuColors.textMuted,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                    )
                    if (selected) {
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 18.dp, height = 2.dp)
                                .background(green, RoundedCornerShape(999.dp)),
                        )
                    }
                }
            }
        }
    }
}

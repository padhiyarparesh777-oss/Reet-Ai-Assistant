package com.reet.reetu2.ui.hud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

data class CorePermissionSummary(
    val readyCount: Int,
    val totalCount: Int,
    val essentialsReady: Boolean,
)

fun PermissionSnapshot.coreSummary(): CorePermissionSummary {
    val core = listOf(
        accessibilityOn,
        overlayGranted,
        micGranted,
        batteryUnrestricted,
        notificationsGranted,
        dndAccessGranted,
        writeSettingsGranted,
    )
    return CorePermissionSummary(
        readyCount = core.count { it },
        totalCount = core.size,
        essentialsReady = accessibilityOn && overlayGranted && micGranted,
    )
}

@Composable
fun PermissionHealthPill(
    snapshot: PermissionSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = LocalReetuTypography.current
    val summary = snapshot.coreSummary()
    val dotColor = if (summary.essentialsReady) ReetuColors.success else ReetuColors.warning

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ReetuRadius.pill),
        color = ReetuColors.surface2,
        border = BorderStroke(1.dp, ReetuColors.hairline),
        tonalElevation = 0.dp,
        modifier = modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = "${summary.readyCount}/${summary.totalCount} ready",
                style = type.meta,
                color = ReetuColors.textPrimary,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open Permissions Center",
                tint = ReetuColors.textSecondary,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

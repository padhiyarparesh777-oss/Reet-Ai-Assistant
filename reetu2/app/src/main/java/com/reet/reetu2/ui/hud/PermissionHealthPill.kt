package com.reet.reetu2.ui.hud

import com.reet.reetu2.phone.PermissionSnapshot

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

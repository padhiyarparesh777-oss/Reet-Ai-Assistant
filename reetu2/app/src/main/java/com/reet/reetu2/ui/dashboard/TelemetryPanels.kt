package com.reet.reetu2.ui.dashboard

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.email.GmailApiParser
import com.reet.reetu2.email.GmailEmailItem
import com.reet.reetu2.email.GmailPanelState
import com.reet.reetu2.email.GmailRepository
import com.reet.reetu2.notifications.LiveNotificationItem
import com.reet.reetu2.notifications.NotificationCategory
import com.reet.reetu2.notifications.NotificationFeedBus
import com.reet.reetu2.notifications.NotificationFeedState
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.telemetry.TelemetryFormatters
import com.reet.reetu2.telemetry.TelemetrySnapshot
import com.reet.reetu2.ui.theme.ReetuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

@Composable
fun BatteryPanel(
    t: TelemetrySnapshot,
    modifier: Modifier = Modifier,
) {
    val pct = t.batteryPercent
    val pctText = pct?.let { "$it%" } ?: "N/A"
    val statusCol = when {
        t.isCharging -> ReetuColors.hudGreen
        pct != null && pct <= 18 -> ReetuColors.danger
        t.powerSaveMode -> ReetuColors.hudAmber
        else -> ReetuColors.hudCyan
    }
    val eta = TelemetryFormatters.formatChargeEta(t.timeToFullMs)
    val tempStr = t.batteryTempC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "N/A"

    HudPanelFrame(
        title = "Battery",
        icon = if (t.isCharging) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryFull,
        badgeText = if (t.powerSaveMode) "SAVER" else "LIVE",
        badgeColor = if (t.powerSaveMode) ReetuColors.hudAmber else ReetuColors.hudGreen,
        liveDot = true,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HudArcGauge(
                percent = pct,
                centerLabel = pctText,
                accentColor = statusCol,
                size = 62.dp,
                subIcon = if (t.isCharging) Icons.Outlined.BatteryChargingFull else null,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = if (t.isCharging) "${t.batteryStatus} · ${t.pluggedType}" else t.batteryStatus,
                    color = statusCol,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    MetricChipPair(label = "TEMP", value = tempStr)
                    MetricChipPair(
                        label = if (eta != null) "TO FULL" else "HEALTH",
                        value = eta ?: t.batteryHealth,
                    )
                }
                if (t.batteryVoltageMv != null) {
                    Text(
                        text = String.format(Locale.US, "%.2f V", t.batteryVoltageMv / 1000f),
                        color = ReetuColors.textMuted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        HudSegmentedBar(
            percent = pct ?: 0,
            segments = 16,
            height = 6.dp,
            fillColorStart = ReetuColors.hudCyan,
            fillColorEnd = statusCol,
        )
    }
}

@Composable
fun RamUsagePanel(
    t: TelemetrySnapshot,
    modifier: Modifier = Modifier,
) {
    val totalStr = TelemetryFormatters.formatBytesGb(t.ramTotalBytes.takeIf { it > 0L })
    val usedStr = TelemetryFormatters.formatBytesGb(t.ramUsedBytes.takeIf { t.ramTotalBytes > 0L })
    val availStr = TelemetryFormatters.formatBytesGb(t.ramAvailBytes.takeIf { t.ramTotalBytes > 0L })
    val cachedStr = t.ramCachedBytes?.let { TelemetryFormatters.formatBytesGb(it) } ?: "N/A"
    val freeStr = t.ramFreeBytes?.let { TelemetryFormatters.formatBytesCompact(it) } ?: availStr

    HudPanelFrame(
        title = "RAM Usage",
        icon = Icons.Outlined.Memory,
        badgeText = "$totalStr TOTAL",
        badgeColor = ReetuColors.hudCyan,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = usedStr,
                    color = ReetuColors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = " / $totalStr",
                    color = ReetuColors.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            Text(
                text = "${t.ramUsedPercent}%",
                color = if (t.ramLowMemory) ReetuColors.hudAmber else ReetuColors.hudGreen,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
        HudSegmentedBar(
            percent = t.ramUsedPercent,
            segments = 18,
            height = 7.dp,
            fillColorStart = ReetuColors.hudCyan,
            fillColorEnd = if (t.ramUsedPercent > 86) ReetuColors.hudAmber else ReetuColors.hudGreen,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MetricChipPair("Avail", availStr)
            MetricChipPair("Cached", cachedStr)
            MetricChipPair("Free", freeStr)
        }
    }
}

@Composable
fun StoragePanel(
    t: TelemetrySnapshot,
    onRequestUsageAccess: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val totalStr = TelemetryFormatters.formatBytesGb(t.storageTotalBytes.takeIf { it > 0L })
    val usedStr = TelemetryFormatters.formatBytesGb(t.storageUsedBytes.takeIf { t.storageTotalBytes > 0L })
    val freeStr = TelemetryFormatters.formatBytesGb(t.storageFreeBytes.takeIf { t.storageTotalBytes > 0L })

    HudPanelFrame(
        title = "Storage",
        icon = Icons.Outlined.SdStorage,
        badgeText = totalStr,
        badgeColor = ReetuColors.hudCyan,
        modifier = modifier,
    ) {
        HudSegmentedBar(
            percent = t.storageUsedPercent,
            segments = 18,
            height = 7.dp,
            fillColorStart = ReetuColors.hudCyan,
            fillColorEnd = if (t.storageUsedPercent > 90) ReetuColors.hudAmber else ReetuColors.hudGreen,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "$usedStr Used",
                color = ReetuColors.textPrimary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "$freeStr Free",
                color = ReetuColors.textSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "${t.storageUsedPercent}%",
                color = ReetuColors.hudGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
        if (t.storageAppsBytes != null && t.storageMediaBytes != null && t.storageOtherBytes != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricChipPair("Apps", TelemetryFormatters.formatBytesCompact(t.storageAppsBytes))
                MetricChipPair("Media", TelemetryFormatters.formatBytesCompact(t.storageMediaBytes))
                MetricChipPair("Other", TelemetryFormatters.formatBytesCompact(t.storageOtherBytes))
            }
        } else if (onRequestUsageAccess != null) {
            Text(
                text = "Tap for Usage Access storage breakdown",
                color = ReetuColors.textMuted,
                fontSize = 9.sp,
                modifier = Modifier.clickable(onClick = onRequestUsageAccess),
            )
        }
    }
}

@Composable
fun NetworkAndTrafficPanel(
    t: TelemetrySnapshot,
    modifier: Modifier = Modifier,
) {
    val upStr = TelemetryFormatters.formatSpeed(t.uploadBps, t.trafficSupported)
    val downStr = TelemetryFormatters.formatSpeed(t.downloadBps, t.trafficSupported)
    val dlMbps = remember(t.trafficHistory) {
        t.trafficHistory.map { (it.downloadBps * 8f) / 1_000_000f }
    }
    val ulMbps = remember(t.trafficHistory) {
        t.trafficHistory.map { (it.uploadBps * 8f) / 1_000_000f }
    }
    val peakMbps = remember(dlMbps, ulMbps) {
        max(1f, max(dlMbps.maxOrNull() ?: 0f, ulMbps.maxOrNull() ?: 0f) * 1.25f)
    }

    HudPanelFrame(
        title = "Internet & Traffic",
        icon = Icons.Outlined.NetworkCheck,
        badgeText = if (t.trafficSupported) "LIVE" else "UNSUPPORTED",
        badgeColor = if (t.trafficSupported) ReetuColors.hudGreen else ReetuColors.hudAmber,
        liveDot = t.trafficSupported,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Outlined.ArrowUpward, null, tint = ReetuColors.hudCyan, modifier = Modifier.size(13.dp))
                Column {
                    Text("UPLOAD", color = ReetuColors.textMuted, fontSize = 8.sp, letterSpacing = 0.8.sp)
                    Text(
                        text = upStr,
                        color = ReetuColors.hudCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Outlined.ArrowDownward, null, tint = ReetuColors.hudGreen, modifier = Modifier.size(13.dp))
                Column {
                    Text("DOWNLOAD", color = ReetuColors.textMuted, fontSize = 8.sp, letterSpacing = 0.8.sp)
                    Text(
                        text = downStr,
                        color = ReetuColors.hudGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        HudLiveLineGraph(
            primarySeries = dlMbps,
            secondarySeries = ulMbps,
            maxScale = peakMbps,
            primaryColor = ReetuColors.hudGreen,
            secondaryColor = ReetuColors.hudCyan,
            height = 42.dp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Scale: ${String.format(Locale.US, "%.1f", peakMbps)} Mbps", color = ReetuColors.textMuted, fontSize = 8.sp)
            Text("Now", color = ReetuColors.hudGreen, fontSize = 8.sp)
        }
    }
}

private enum class FeedTab(val label: String) {
    ALL("All"),
    GMAIL("Gmail"),
    APPS("Apps"),
}

@Composable
fun EmailsAndNotificationsPanel(
    gmailState: GmailPanelState,
    notificationState: NotificationFeedState,
    notificationAccessGranted: Boolean,
    showPreviews: Boolean,
    feedEnabled: Boolean,
    onConnectGmail: () -> Unit,
    onRefreshGmail: () -> Unit,
    onOpenEmail: (GmailEmailItem) -> Unit,
    onOpenNotification: (LiveNotificationItem) -> Unit,
    onEnableNotificationAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableStateOf(FeedTab.ALL) }
    val mergedEmails = remember(gmailState.oauthEmails, notificationState, showPreviews) {
        GmailApiParser.mergeEmails(gmailState.oauthEmails, notificationState, showPreviews)
    }
    val nonGmailNotifications = remember(notificationState.items) {
        notificationState.items.filter { it.category != NotificationCategory.GMAIL }
    }
    val unreadBadgeCount = gmailState.unreadCount ?: (mergedEmails.size + nonGmailNotifications.size)
    val badgeLabel = when {
        gmailState.unreadCount != null -> "${gmailState.unreadCount} UNREAD"
        unreadBadgeCount > 0 -> "$unreadBadgeCount NEW"
        else -> "SYNC"
    }

    HudPanelFrame(
        title = "Emails & Notifications",
        icon = Icons.Outlined.NotificationsActive,
        badgeText = badgeLabel,
        badgeColor = if (unreadBadgeCount > 0) ReetuColors.hudAmber else ReetuColors.hudCyan,
        modifier = modifier,
    ) {
        // Gmail connection & tab filter row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            FeedTab.entries.forEach { tab ->
                val active = selectedTab == tab
                Surface(
                    onClick = { selectedTab = tab },
                    shape = RoundedCornerShape(6.dp),
                    color = if (active) ReetuColors.hudCyan.copy(alpha = 0.18f) else Color.Transparent,
                    border = BorderStroke(
                        0.7.dp,
                        if (active) ReetuColors.hudCyan else ReetuColors.hairline,
                    ),
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) ReetuColors.hudCyan else ReetuColors.textMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (gmailState.oauthConnected) {
                Surface(
                    onClick = onRefreshGmail,
                    shape = RoundedCornerShape(6.dp),
                    color = ReetuColors.hudGreen.copy(alpha = 0.14f),
                    border = BorderStroke(0.7.dp, ReetuColors.hudGreen.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(Icons.Outlined.Refresh, null, tint = ReetuColors.hudGreen, modifier = Modifier.size(10.dp))
                        Text(
                            text = if (gmailState.loading) "Sync…" else "Gmail",
                            color = ReetuColors.hudGreen,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else {
                Surface(
                    onClick = onConnectGmail,
                    shape = RoundedCornerShape(6.dp),
                    color = ReetuColors.hudAmber.copy(alpha = 0.14f),
                    border = BorderStroke(0.7.dp, ReetuColors.hudAmber.copy(alpha = 0.6f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(Icons.Outlined.Email, null, tint = ReetuColors.hudAmber, modifier = Modifier.size(10.dp))
                        Text(
                            text = "Connect Gmail",
                            color = ReetuColors.hudAmber,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        if (gmailState.oauthConnected && gmailState.accountEmail.isNotBlank()) {
            Text(
                text = "OAuth: ${gmailState.accountEmail}",
                color = ReetuColors.hudGreen,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (!gmailState.oauthConfigured) {
            Text(
                text = "Gmail OAuth not configured — using Notification Access.",
                color = ReetuColors.hudAmber,
                fontSize = 9.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        gmailState.statusError?.let { err ->
            Text(
                text = err,
                color = ReetuColors.hudAmber,
                fontSize = 9.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!notificationAccessGranted) {
            Surface(
                onClick = onEnableNotificationAccess,
                shape = RoundedCornerShape(8.dp),
                color = ReetuColors.hudCyan.copy(alpha = 0.09f),
                border = BorderStroke(0.8.dp, ReetuColors.hudCyan.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Enable Notification Access for WhatsApp, Gmail, Instagram & Telegram",
                        color = ReetuColors.textSecondary,
                        fontSize = 9.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Outlined.ChevronRight, null, tint = ReetuColors.hudCyan, modifier = Modifier.size(14.dp))
                }
            }
        } else if (!feedEnabled) {
            Text(
                text = "Notification feed paused in Settings.",
                color = ReetuColors.textMuted,
                fontSize = 9.sp,
                modifier = Modifier.clickable(onClick = onOpenSettings),
            )
        }

        // Combined live entries
        val showEmails = selectedTab == FeedTab.ALL || selectedTab == FeedTab.GMAIL
        val showApps = selectedTab == FeedTab.ALL || selectedTab == FeedTab.APPS
        val visibleEmails = if (showEmails) mergedEmails.take(3) else emptyList()
        val visibleApps = if (showApps) nonGmailNotifications.take(4) else emptyList()

        if (visibleEmails.isEmpty() && visibleApps.isEmpty()) {
            Text(
                text = when {
                    gmailState.loading -> "Syncing Gmail metadata…"
                    notificationAccessGranted || gmailState.oauthConnected -> "No recent emails or notifications."
                    else -> "Waiting for permission or Gmail OAuth."
                },
                color = ReetuColors.textMuted,
                fontSize = 10.sp,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                visibleEmails.forEach { email ->
                    FeedRow(
                        badge = "G",
                        badgeColor = Color(0xFFEA4335),
                        headline = email.sender,
                        subline = if (showPreviews) email.subject else "Protected email subject",
                        timeText = TelemetryFormatters.formatRelativeTime(email.receivedAtMs),
                        unread = email.isUnread,
                        onClick = { onOpenEmail(email) },
                    )
                }
                visibleApps.forEach { item ->
                    val (tag, color) = when (item.category) {
                        NotificationCategory.WHATSAPP -> "WA" to ReetuColors.hudGreen
                        NotificationCategory.INSTAGRAM -> "IG" to Color(0xFFE1306C)
                        NotificationCategory.TELEGRAM -> "TG" to Color(0xFF29B6F6)
                        NotificationCategory.SYSTEM -> "SYS" to ReetuColors.hudAmber
                        else -> item.appName.take(2).uppercase() to ReetuColors.hudCyan
                    }
                    FeedRow(
                        badge = tag,
                        badgeColor = color,
                        headline = "${item.appName} · ${item.title}",
                        // Privacy-safe: notification body/snippets are never stored or shown.
                        subline = "Tap to open in ${item.appName}",
                        timeText = TelemetryFormatters.formatRelativeTime(item.postTimeMs),
                        unread = true,
                        onClick = { onOpenNotification(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedRow(
    badge: String,
    badgeColor: Color,
    headline: String,
    subline: String,
    timeText: String,
    unread: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x66081421))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(badgeColor.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = badge,
                color = badgeColor,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = headline,
                    color = if (unread) ReetuColors.textPrimary else ReetuColors.textSecondary,
                    fontSize = 10.sp,
                    fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (timeText.isNotBlank()) {
                    Text(
                        text = timeText,
                        color = ReetuColors.textMuted,
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
            Text(
                text = subline,
                color = ReetuColors.textSecondary,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = ReetuColors.hudCyan.copy(alpha = 0.6f), modifier = Modifier.size(12.dp))
    }
}

@Composable
fun CpuUsagePanel(
    t: TelemetrySnapshot,
    modifier: Modifier = Modifier,
) {
    val pct = t.cpuUsagePercent
    val tempStr = t.cpuTempC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "N/A"
    val coreTitle = when (t.cpuCoreCount) {
        8 -> "Octa-Core"
        6 -> "Hexa-Core"
        4 -> "Quad-Core"
        else -> "${t.cpuCoreCount}-Core"
    }
    val cpuSeries = remember(t.cpuHistory) { t.cpuHistory.map { it.toFloat() } }

    HudPanelFrame(
        title = "CPU Usage",
        icon = Icons.Outlined.Speed,
        badgeText = if (pct != null) "LIVE" else "N/A",
        badgeColor = if (pct != null) ReetuColors.hudGreen else ReetuColors.hudAmber,
        liveDot = pct != null,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.width(74.dp)) {
                Text(
                    text = pct?.let { "$it%" } ?: "N/A",
                    color = ReetuColors.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = "$coreTitle · ${t.cpuMetricLabel}",
                    color = ReetuColors.textSecondary,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Temp: $tempStr",
                    color = if (t.cpuTempC != null) ReetuColors.hudAmber else ReetuColors.textMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                HudLiveLineGraph(
                    primarySeries = cpuSeries,
                    maxScale = 100f,
                    primaryColor = ReetuColors.hudGreen,
                    secondaryColor = ReetuColors.hudCyan,
                    height = 46.dp,
                )
            }
        }
        if (t.perCorePercent.isNotEmpty()) {
            val shownCount = minOf(t.perCorePercent.size, 4)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (i in 0 until shownCount) {
                    val cPct = t.perCorePercent[i]
                    val mhz = t.perCoreMhz.getOrNull(i)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("C${i + 1}", color = ReetuColors.textMuted, fontSize = 8.sp)
                            Text(
                                text = if (mhz != null) "$cPct%" else "$cPct%",
                                color = ReetuColors.hudCyan,
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        HudSegmentedBar(
                            percent = cPct,
                            segments = 8,
                            height = 4.dp,
                            fillColorStart = ReetuColors.hudCyan,
                            fillColorEnd = ReetuColors.hudGreen,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DeviceInfoPanel(
    t: TelemetrySnapshot,
    modifier: Modifier = Modifier,
) {
    val gpuName = t.gpuRenderer ?: "Detecting..."
    val gpuMetric = t.gpuLoadPercent?.let { "$it% load" }
        ?: t.gpuVersion?.substringBefore("OpenGL ES")?.ifBlank { null }
        ?: "Load: N/A"

    HudPanelFrame(
        title = "Device Information",
        icon = Icons.Outlined.PhoneAndroid,
        modifier = modifier,
    ) {
        InfoKeyValueRow("Model", t.deviceModel, ReetuColors.textPrimary)
        InfoKeyValueRow("OS", t.androidVersion, ReetuColors.hudGreen)
        InfoKeyValueRow(
            "GPU",
            gpuName,
            ReetuColors.hudCyan,
            subtitle = t.gpuLoadPercent?.let { "Load: $it%" } ?: "Load: N/A · ${t.gpuVersion ?: "GL ES"}",
        )
        InfoKeyValueRow("Biometrics", t.biometricsStatus, ReetuColors.textSecondary)
    }
}

@Composable
fun ConnectivityPanel(
    t: TelemetrySnapshot,
    onRequestBtPermission: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val wifiDetail = when {
        !t.wifiConnected -> "Disconnected"
        t.wifiSsid != null && t.wifiLinkSpeedMbps != null -> "${t.wifiSsid} · ${t.wifiLinkSpeedMbps} Mbps"
        t.wifiLinkSpeedMbps != null -> "Connected · ${t.wifiLinkSpeedMbps} Mbps"
        else -> "Connected"
    }
    val mobileDetail = when {
        t.mobileDataConnected && t.mobileNetworkType != null && t.mobileOperator != null ->
            "${t.mobileNetworkType} · ${t.mobileOperator}"
        t.mobileDataConnected -> t.mobileNetworkType ?: "Connected"
        t.mobileOperator != null -> "Standby · ${t.mobileOperator}"
        else -> "Off / No SIM"
    }
    val btDetail = when {
        !t.bluetoothSupported -> "Unsupported"
        !t.bluetoothEnabled -> "Off"
        !t.bluetoothPermGranted -> "On · Grant perm"
        t.bluetoothConnectedCount != null -> "On · ${t.bluetoothConnectedCount} connected"
        else -> "On"
    }

    HudPanelFrame(
        title = "Connectivity",
        icon = Icons.Outlined.Wifi,
        badgeText = t.activeTransportBadge,
        badgeColor = if (t.wifiConnected || t.mobileDataConnected) ReetuColors.hudGreen else ReetuColors.hudAmber,
        modifier = modifier,
    ) {
        InfoKeyValueRow(
            "Wi-Fi",
            wifiDetail,
            if (t.wifiConnected) ReetuColors.hudGreen else ReetuColors.textMuted,
        )
        InfoKeyValueRow(
            "Mobile Data",
            mobileDetail,
            if (t.mobileDataConnected) ReetuColors.hudCyan else ReetuColors.textSecondary,
        )
        InfoKeyValueRow(
            "Bluetooth",
            btDetail,
            if (t.bluetoothEnabled) ReetuColors.hudCyan else ReetuColors.textMuted,
            onClick = if (t.bluetoothEnabled && !t.bluetoothPermGranted) onRequestBtPermission else null,
        )
        InfoKeyValueRow(
            "Location",
            if (t.locationEnabled) "Enabled" else "Off",
            if (t.locationEnabled) ReetuColors.hudGreen else ReetuColors.textMuted,
        )
    }
}

@Composable
fun TimeAndSystemPanel(
    t: TelemetrySnapshot,
    modifier: Modifier = Modifier,
) {
    // 1-second local clock & uptime ticker with near-zero CPU cost
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var uptimeMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            nowMs = System.currentTimeMillis()
            uptimeMs = SystemClock.elapsedRealtime()
            delay(1_000L)
        }
    }

    val timeStr = remember(nowMs / 1000L) {
        SimpleDateFormat("hh:mm:ss", Locale.getDefault()).format(Date(nowMs))
    }
    val amPmStr = remember(nowMs / 60_000L) {
        SimpleDateFormat("a", Locale.getDefault()).format(Date(nowMs))
    }
    val dateStr = remember(nowMs / 60_000L) {
        SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(Date(nowMs))
    }
    val uptimeStr = TelemetryFormatters.formatUptime(uptimeMs)
    val signalText = when {
        t.signalDbm != null -> "${t.signalQuality} ${t.signalDbm} dBm"
        t.wifiConnected || t.mobileDataConnected -> "Connected · dBm N/A"
        else -> "N/A"
    }

    HudPanelFrame(
        title = "Time & System",
        icon = Icons.Outlined.Schedule,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = timeStr,
                        color = ReetuColors.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = amPmStr,
                        color = ReetuColors.hudCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                Text(
                    text = dateStr,
                    color = ReetuColors.textSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HudRadarGraphic(size = 42.dp)
        }
        InfoKeyValueRow("System Uptime", uptimeStr, ReetuColors.hudGreen)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Network Signal", color = ReetuColors.textMuted, fontSize = 10.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                SignalBarsIndicator(bars = t.signalBars ?: 0)
                Text(
                    text = signalText,
                    color = if (t.signalDbm != null) ReetuColors.hudGreen else ReetuColors.textSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
fun SignalBarsIndicator(bars: Int, modifier: Modifier = Modifier) {
    val active = bars.coerceIn(0, 5)
    val green = ReetuColors.hudGreen
    val dim = ReetuColors.hudCyan.copy(alpha = 0.2f)
    Canvas(modifier = modifier.size(width = 22.dp, height = 12.dp)) {
        val barW = 3.dp.toPx()
        val gap = (size.width - barW * 5f) / 4f
        for (i in 0 until 5) {
            val frac = (i + 1) / 5f
            val h = size.height * frac
            drawRoundRect(
                color = if (i < active) green else dim,
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
            )
        }
    }
}

@Composable
private fun MetricChipPair(label: String, value: String) {
    Column {
        Text(
            text = label.uppercase(),
            color = ReetuColors.textMuted,
            fontSize = 8.sp,
            letterSpacing = 0.6.sp,
        )
        Text(
            text = value,
            color = ReetuColors.textPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun InfoKeyValueRow(
    key: String,
    value: String,
    valueColor: Color,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = key,
                color = ReetuColors.textMuted,
                fontSize = 10.sp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                color = valueColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = ReetuColors.textMuted,
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

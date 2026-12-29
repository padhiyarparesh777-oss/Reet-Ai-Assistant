package com.reet.reetu2.telemetry

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import com.reet.reetu2.email.GmailRepository
import com.reet.reetu2.notifications.NotificationFeedBus
import com.reet.reetu2.phone.ReetAccessibilityService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Builds a truthful, compact real-time Android device telemetry summary to inject into
 * AI system context (both standard turns and Gemini Live). Reports N/A or Unsupported
 * whenever hardware telemetry or optional permissions are unavailable.
 */
object TelemetryAiContextBuilder {

    fun formatSummary(
        t: TelemetrySnapshot,
        foregroundAppLabel: String = "",
        unreadEmails: Int = 0,
        latestEmailSummary: String = "",
        liveNotificationsCount: Int = 0,
        latestNotificationSummary: String = "",
    ): String {
        val dateTime = SimpleDateFormat("EEE dd MMM yyyy, hh:mm a", Locale.US).format(Date(t.nowMillis))
        val battery = buildString {
            append(t.batteryPercent?.let { "$it%" } ?: "N/A")
            append(" (${t.batteryStatus}")
            if (t.isCharging) append(", ${t.pluggedType}")
            t.batteryTempC?.let { append(", %.1f°C".format(Locale.US, it)) }
            t.timeToFullMs?.let { eta ->
                TelemetryFormatters.formatChargeEta(eta)?.let { append(", full in $it") }
            }
            if (t.powerSaveMode) append(", PowerSaver ON")
            append(")")
        }
        val ram = "${TelemetryFormatters.formatBytesCompact(t.ramUsedBytes)} / " +
            "${TelemetryFormatters.formatBytesCompact(t.ramTotalBytes)} (${t.ramUsedPercent}% used)"
        val storage = "${TelemetryFormatters.formatBytesCompact(t.storageUsedBytes)} / " +
            "${TelemetryFormatters.formatBytesCompact(t.storageTotalBytes)} (${t.storageUsedPercent}% used, " +
            "${TelemetryFormatters.formatBytesCompact(t.storageFreeBytes)} free)"
        val cpu = buildString {
            append(t.cpuUsagePercent?.let { "$it%" } ?: t.cpuMetricLabel.ifBlank { "Unsupported" })
            append(" (${t.cpuCoreCount} cores")
            t.cpuTempC?.let { append(", %.1f°C".format(Locale.US, it)) }
            append(")")
        }
        val gpu = listOfNotNull(
            t.gpuRenderer?.takeIf { it.isNotBlank() },
            t.gpuLoadPercent?.let { "Load $it%" },
        ).joinToString(" · ").ifBlank { "N/A" }

        val wifi = if (t.wifiConnected) {
            listOfNotNull(
                t.wifiSsid?.takeIf { it.isNotBlank() },
                t.wifiLinkSpeedMbps?.let { "${it}Mbps" },
            ).joinToString(" ").ifBlank { "Connected" }
        } else {
            "Disconnected"
        }
        val mobile = if (t.mobileDataConnected) {
            listOfNotNull(t.mobileNetworkType, t.mobileOperator).joinToString(" ").ifBlank { "Connected" }
        } else {
            "Off"
        }
        val bt = when {
            !t.bluetoothSupported -> "Unsupported"
            !t.bluetoothEnabled -> "Off"
            t.bluetoothConnectedCount != null -> "On (${t.bluetoothConnectedCount} connected)"
            else -> "On"
        }
        val netSpeed = if (t.trafficSupported) {
            "Down ${TelemetryFormatters.formatSpeed(t.downloadBps)} / Up ${TelemetryFormatters.formatSpeed(t.uploadBps)}"
        } else {
            "Unsupported"
        }
        val uptime = TelemetryFormatters.formatUptime(t.uptimeMillis)
        val signal = if (t.signalDbm != null) "${t.signalQuality} (${t.signalDbm} dBm)" else t.signalQuality

        return buildString {
            appendLine("Device Telemetry Snapshot (Live OS readings; never invent missing values):")
            appendLine("- Device: ${t.deviceModel} · ${t.androidVersion} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("- Date & Time: $dateTime · Uptime: $uptime")
            appendLine("- Battery: $battery · CPU: $cpu · GPU: $gpu")
            appendLine("- RAM: $ram · Storage: $storage")
            appendLine("- Connectivity: ${t.activeTransportBadge} · Wi-Fi: $wifi · Mobile: $mobile · Signal: $signal · BT: $bt · Location: ${if (t.locationEnabled) "On" else "Off"} · Speed: $netSpeed")
            if (foregroundAppLabel.isNotBlank()) {
                appendLine("- Active foreground app: $foregroundAppLabel")
            }
            val alertParts = buildList {
                if (unreadEmails > 0 || latestEmailSummary.isNotBlank()) {
                    val mailTail = if (latestEmailSummary.isNotBlank()) " ($latestEmailSummary)" else ""
                    add("Gmail unread=$unreadEmails$mailTail")
                }
                if (liveNotificationsCount > 0 || latestNotificationSummary.isNotBlank()) {
                    val notifTail = if (latestNotificationSummary.isNotBlank()) " ($latestNotificationSummary)" else ""
                    add("Notifications=$liveNotificationsCount$notifTail")
                }
            }
            if (alertParts.isNotEmpty()) {
                appendLine("- Alerts: ${alertParts.joinToString("; ")}")
            }
        }.trimEnd()
    }

    fun collectLiveSummary(context: Context): String = runCatching {
        val collector = SystemTelemetryCollector(context.applicationContext)
        val snapshot = collector.sample(forceSlowRefresh = true)
        val sensitivity = if (ReetAccessibilityService.isEnabled()) {
            runCatching { ReetAccessibilityService.inspectSensitivityContext() }.getOrNull()
        } else {
            null
        }
        val activeApp = sensitivity?.packageName?.takeIf { it.isNotBlank() }.orEmpty()
        val gmail = GmailRepository.state.value
        val latestMail = gmail.oauthEmails.firstOrNull()?.let { "${it.sender}: ${it.subject}" }.orEmpty()
        val notifState = NotificationFeedBus.state.value
        val latestNotif = notifState.items.firstOrNull()?.let { "${it.appName}: ${it.title}" }.orEmpty()
        val base = formatSummary(
            t = snapshot,
            foregroundAppLabel = activeApp,
            unreadEmails = gmail.unreadCount ?: 0,
            latestEmailSummary = latestMail.take(80),
            liveNotificationsCount = notifState.items.size,
            latestNotificationSummary = latestNotif.take(80),
        )
        val deviceExtras = collectDeviceExtras(context.applicationContext)
        if (deviceExtras.isBlank()) base else "$base\n$deviceExtras"
    }.getOrDefault("")

    /**
     * Extra real device profile details (locale/timezone, display, service states,
     * keyboard IME, launchable apps) so the agent can operate the actual phone.
     */
    internal fun collectDeviceExtras(context: Context): String = runCatching {
        val res = context.resources
        val dm = res.displayMetrics
        val cfg = res.configuration
        val orientation = if (cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) "Landscape" else "Portrait"
        val locale = Locale.getDefault()
        val tz = TimeZone.getDefault().id
        val ime = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            .orEmpty()
            .substringBefore('/')
            .substringAfterLast('.')
            .ifBlank { "N/A" }
        val accessibility = if (ReetAccessibilityService.isEnabled()) "ON" else "OFF"
        val overlay = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        val listener = if (NotificationFeedBus.state.value.listenerConnected) "ON" else "OFF"
        val apps = runCatching {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    val label = runCatching { info.loadLabel(pm)?.toString()?.trim() }.getOrNull().orEmpty()
                    val shown = label.ifBlank { pkg }
                    "$shown($pkg)"
                }
                .distinct()
                .sortedBy { it.lowercase(Locale.ROOT) }
        }.getOrDefault(emptyList())
        buildString {
            appendLine("Device & Services Profile (real live state):")
            appendLine("- Build: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) · Locale: ${locale.toLanguageTag()} · Time zone: $tz")
            appendLine("- Display: ${dm.widthPixels}x${dm.heightPixels} px @ ${dm.densityDpi} dpi · ${orientation} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("- Services: Accessibility=$accessibility · Overlay=${if (overlay) "ON" else "OFF"} · NotificationListener=$listener · Keyboard IME=$ime")
            if (apps.isNotEmpty()) {
                appendLine("- Installed launchable apps (${apps.size}; use exact label or package with open_app): ${apps.take(80).joinToString(", ")}")
            } else {
                appendLine("- Installed launchable apps: N/A (package visibility unavailable)")
            }
        }.trimEnd()
    }.getOrDefault("")
}

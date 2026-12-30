package com.reet.reetu2.ui.settings

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.ReetApp
import com.reet.reetu2.monitor.GuardianBug
import com.reet.reetu2.monitor.GuardianBugStatus
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianEvent
import com.reet.reetu2.monitor.GuardianFilter
import com.reet.reetu2.monitor.GuardianMetrics
import com.reet.reetu2.monitor.GuardianPolicy
import com.reet.reetu2.monitor.GuardianReportFormatter
import com.reet.reetu2.monitor.GuardianSeverity
import com.reet.reetu2.monitor.GuardianAnalysisParser
import com.reet.reetu2.monitor.GuardianStats
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.QuickChip
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingRow
import com.reet.reetu2.ui.components.SettingToggleRow
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.util.MediaSaver
import com.reet.reetu2.util.ShareUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private enum class GuardianTimeWindow(val label: String) {
    ALL("All time"),
    HOUR("Last 1h"),
    TODAY("Today"),
    DAY("Last 24h"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GuardianDashboardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val guardian = remember(context) { (context.applicationContext as ReetApp).guardian }
    val events by guardian.events.collectAsStateWithLifecycle()
    val bugs by guardian.bugs.collectAsStateWithLifecycle()
    val stats by guardian.stats.collectAsStateWithLifecycle()
    val config by guardian.config.collectAsStateWithLifecycle()
    val metrics by guardian.metrics.collectAsStateWithLifecycle()
    val type = LocalReetuTypography.current
    val scope = rememberCoroutineScope()

    var query by rememberSaveable { mutableStateOf("") }
    var providerFilter by rememberSaveable { mutableStateOf("") }
    var severityName by rememberSaveable { mutableStateOf("") }
    var componentName by rememberSaveable { mutableStateOf("") }
    var agentName by rememberSaveable { mutableStateOf("") }
    var unresolvedOnly by rememberSaveable { mutableStateOf(false) }
    var timeWindowName by rememberSaveable { mutableStateOf(GuardianTimeWindow.ALL.name) }
    var expandedEventId by rememberSaveable { mutableStateOf(-1L) }
    var expandedBugId by rememberSaveable { mutableStateOf(-1L) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(guardian) { guardian.refreshNow() }

    val severity = severityName.takeIf { it.isNotBlank() }?.let { GuardianSeverity.fromStored(it) }
    val component = componentName.takeIf { it.isNotBlank() }?.let { GuardianComponent.fromStored(it) }
    val timeWindow = GuardianTimeWindow.entries.firstOrNull { it.name == timeWindowName } ?: GuardianTimeWindow.ALL
    val now = metrics.timestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
    val fromMs = when (timeWindow) {
        GuardianTimeWindow.ALL -> null
        GuardianTimeWindow.HOUR -> now - 60L * 60L * 1000L
        GuardianTimeWindow.TODAY -> LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        GuardianTimeWindow.DAY -> now - 24L * 60L * 60L * 1000L
    }
    val filter = GuardianFilter(
        query = query,
        severity = severity,
        component = component,
        provider = providerFilter,
        agent = agentName,
        unresolvedOnly = unresolvedOnly,
        fromMs = fromMs,
    )
    val filteredEvents = remember(events, filter) { GuardianPolicy.filterEvents(events, filter) }
    val filteredBugs = remember(bugs, filter) { GuardianPolicy.filterBugs(bugs, filter) }

    val appVersion = metrics.appVersion.ifBlank { BuildConfig.VERSION_NAME }
    val androidVersion = metrics.androidVersion.ifBlank {
        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }
    val active = config.enabled && !config.paused

    fun copyReport(label: String, text: String) {
        ShareUtils.copyToClipboard(context, "Reet Guardian", text)
        Toast.makeText(context, "$label copied (${text.length} chars)", Toast.LENGTH_SHORT).show()
    }

    fun exportReport(label: String, extension: String, mime: String, content: String) {
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(java.util.Date())
                    MediaSaver.saveDocument(
                        context = context.applicationContext,
                        bytes = content.toByteArray(Charsets.UTF_8),
                        name = "reet_guardian_${stamp}.$extension",
                        mime = mime,
                    )
                }
            }
            val message = result.fold(
                onSuccess = { "Saved $label: $it" },
                onFailure = { "Export $label failed: ${it.message ?: "unknown error"}" },
            )
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    if (confirmClear) {
        ConfirmSheet(
            title = "Clear all Guardian logs?",
            detail = "This deletes all captured diagnostic events and the AI bug notebook. It does not clear chats, memories, providers or settings.",
            confirmLabel = "Clear logs",
            destructive = true,
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                guardian.clearLogs()
                Toast.makeText(context, "Guardian logs cleared", Toast.LENGTH_SHORT).show()
            },
        )
    }

    SettingsPageScaffold(title = "Reet System Guardian", onBack = onBack) {
        // Status / runtime header
        SettingsGroup {
            Column(
                modifier = Modifier.padding(ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "System Guardian",
                            style = type.body.copy(fontWeight = FontWeight.SemiBold),
                            color = ReetuColors.textPrimary,
                        )
                        Text(
                            text = "Real-time monitor & AI bug hunter · read-only diagnostics",
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                        )
                    }
                    StatusPill(
                        text = when {
                            !config.enabled -> "DISABLED"
                            config.paused -> "PAUSED"
                            else -> "ACTIVE"
                        },
                        tone = if (active) StatusTone.SUCCESS else StatusTone.WARNING,
                        showDot = true,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { guardian.setPaused(!config.paused) },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (config.paused) ReetuColors.accent else ReetuColors.surface3,
                            contentColor = if (config.paused) ReetuColors.accentInk else ReetuColors.textPrimary,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (config.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (config.paused) "Resume" else "Pause", style = type.label)
                    }
                    OutlinedButton(
                        onClick = { guardian.refreshNow() },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Refresh", style = type.label, color = ReetuColors.textPrimary)
                    }
                }
            }
            androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "AI monitor model",
                subtitle = "Free LLM used for background bug analysis",
                value = metrics.monitorModelLabel,
                icon = Icons.Outlined.BugReport,
            )
            androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Active agent",
                subtitle = metrics.lastProviderModel.ifBlank { "Provider / model not selected yet" },
                value = metrics.activeAgent,
            )
            androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            SettingRow(
                title = "Voice engine",
                subtitle = "Active REET / JARVIS voice pipeline",
                value = metrics.voiceEngine,
            )
        }

        // Runtime metrics
        SectionHeader("Runtime metrics")
        MetricsGroup(metrics = metrics, stats = stats)

        // Totals
        SectionHeader("Diagnostics totals")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatTile("Events", stats.totalEvents.toString(), ReetuColors.accent, Modifier.weight(1f))
                StatTile("Errors", stats.totalErrors.toString(), ReetuColors.danger, Modifier.weight(1f))
                StatTile("Critical", stats.criticalErrors.toString(), Color(0xFFFF1744), Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatTile("Warnings", stats.warnings.toString(), ReetuColors.warning, Modifier.weight(1f))
                StatTile("Fixed", stats.bugsFixed.toString(), ReetuColors.success, Modifier.weight(1f))
                StatTile("Unresolved", stats.bugsUnresolved.toString(), ReetuColors.warning, Modifier.weight(1f))
            }
        }

        // Actions
        SectionHeader("Reports & actions")
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GuardianActionChip("Copy All Logs", Icons.Outlined.ContentCopy) {
                copyReport(
                    "All logs",
                    GuardianReportFormatter.formatAllLogs(events, bugs, appVersion, androidVersion),
                )
            }
            GuardianActionChip("Copy Errors Only", Icons.Outlined.ContentCopy) {
                copyReport(
                    "Errors only",
                    GuardianReportFormatter.formatErrorsOnly(events, bugs, appVersion, androidVersion),
                )
            }
            GuardianActionChip("Copy AI Analysis", Icons.Outlined.ContentCopy) {
                copyReport(
                    "AI analysis",
                    GuardianReportFormatter.formatAiAnalysis(bugs, appVersion, androidVersion),
                )
            }
            GuardianActionChip("Copy Unresolved Bugs", Icons.Outlined.ContentCopy) {
                copyReport(
                    "Unresolved bugs",
                    GuardianReportFormatter.formatUnresolvedBugs(bugs, appVersion, androidVersion),
                )
            }
            GuardianActionChip("Export TXT", Icons.Outlined.BugReport) {
                exportReport(
                    label = "TXT",
                    extension = "txt",
                    mime = "text/plain",
                    content = GuardianReportFormatter.formatAllLogs(events, bugs, appVersion, androidVersion),
                )
            }
            GuardianActionChip("Export JSON", Icons.Outlined.BugReport) {
                exportReport(
                    label = "JSON",
                    extension = "json",
                    mime = "application/json",
                    content = GuardianReportFormatter.formatJson(events, bugs, appVersion, androidVersion),
                )
            }
            GuardianActionChip("Clear Logs", Icons.Outlined.Delete, danger = true) {
                confirmClear = true
            }
        }

        // Configuration
        SectionHeader("Monitoring settings")
        SettingsGroup {
            SettingToggleRow(
                title = "AI Bug Hunter",
                subtitle = "Batch errors to a free LLM in the background (offline queue + retries)",
                checked = config.aiAnalysisEnabled,
                onCheckedChange = { enabled -> guardian.updateConfig { it.copy(aiAnalysisEnabled = enabled) } },
            )
            androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            ReetuSelectionRow(
                label = "Monitor interval",
                value = "${config.monitorIntervalMs / 1000}s",
                options = GuardianPolicy.MONITOR_INTERVAL_OPTIONS_MS.map { "${it / 1000}s" to "${it / 1000} seconds" },
                selectedCode = "${config.monitorIntervalMs / 1000}s",
                onSelect = { label ->
                    val secs = label.removeSuffix("s").toLongOrNull() ?: return@ReetuSelectionRow
                    guardian.updateConfig { it.copy(monitorIntervalMs = secs * 1000L) }
                },
            )
            androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            ReetuSelectionRow(
                label = "AI analysis frequency",
                value = "${config.analysisIntervalMs / 1000}s",
                options = GuardianPolicy.ANALYSIS_INTERVAL_OPTIONS_MS.map { "${it / 1000}s" to "${it / 1000} seconds" },
                selectedCode = "${config.analysisIntervalMs / 1000}s",
                onSelect = { label ->
                    val secs = label.removeSuffix("s").toLongOrNull() ?: return@ReetuSelectionRow
                    guardian.updateConfig { it.copy(analysisIntervalMs = secs * 1000L) }
                },
            )
            androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            ReetuSelectionRow(
                label = "Log retention",
                value = "${config.retentionDays} days",
                options = GuardianPolicy.RETENTION_OPTIONS_DAYS.map { "$it days" to "$it days" },
                selectedCode = "${config.retentionDays} days",
                onSelect = { label ->
                    val days = label.substringBefore(" ").toIntOrNull() ?: return@ReetuSelectionRow
                    guardian.updateConfig { it.copy(retentionDays = days) }
                },
            )
            androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
            ReetuSelectionRow(
                label = "Max stored events",
                value = "${config.maxStoredEvents}",
                options = listOf(500, 1500, 3000, 5000).map { "$it" to "$it events" },
                selectedCode = "${config.maxStoredEvents}",
                onSelect = { label ->
                    val value = label.toIntOrNull() ?: return@ReetuSelectionRow
                    guardian.updateConfig { it.copy(maxStoredEvents = value) }
                },
            )
        }

        // Search & filters
        SectionHeader("Search & filters")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search logs, bugs, error ID, class, message") },
            textStyle = type.bodySmall,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = ReetuColors.textPrimary,
                unfocusedTextColor = ReetuColors.textPrimary,
                focusedBorderColor = ReetuColors.accent,
                unfocusedBorderColor = ReetuColors.hairline,
                focusedLabelColor = ReetuColors.accent,
                unfocusedLabelColor = ReetuColors.textSecondary,
                cursorColor = ReetuColors.accent,
                focusedContainerColor = ReetuColors.surface1,
                unfocusedContainerColor = ReetuColors.surface1,
            ),
            shape = RoundedCornerShape(ReetuRadius.sm),
        )
        OutlinedTextField(
            value = providerFilter,
            onValueChange = { providerFilter = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Filter by provider / model") },
            textStyle = type.bodySmall,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = ReetuColors.textPrimary,
                unfocusedTextColor = ReetuColors.textPrimary,
                focusedBorderColor = ReetuColors.accent,
                unfocusedBorderColor = ReetuColors.hairline,
                focusedLabelColor = ReetuColors.accent,
                unfocusedLabelColor = ReetuColors.textSecondary,
                cursorColor = ReetuColors.accent,
                focusedContainerColor = ReetuColors.surface1,
                unfocusedContainerColor = ReetuColors.surface1,
            ),
            shape = RoundedCornerShape(ReetuRadius.sm),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickChip(
                label = "All severities",
                selected = severityName.isBlank(),
                onClick = { severityName = "" },
            )
            GuardianSeverity.entries.forEach { item ->
                QuickChip(
                    label = item.label,
                    selected = severityName == item.name,
                    onClick = { severityName = if (severityName == item.name) "" else item.name },
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickChip(label = "All agents", selected = agentName.isBlank(), onClick = { agentName = "" })
            QuickChip(label = "REET AI", selected = agentName == "REET", onClick = { agentName = if (agentName == "REET") "" else "REET" })
            QuickChip(label = "JARVIS AI", selected = agentName == "JARVIS", onClick = { agentName = if (agentName == "JARVIS") "" else "JARVIS" })
            QuickChip(
                label = "Unresolved only",
                selected = unresolvedOnly,
                onClick = { unresolvedOnly = !unresolvedOnly },
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GuardianTimeWindow.entries.forEach { window ->
                QuickChip(
                    label = window.label,
                    selected = timeWindow == window,
                    onClick = { timeWindowName = window.name },
                )
            }
        }
        SettingsGroup {
            ReetuSelectionRow(
                label = "Component",
                value = component?.label ?: "All components",
                options = listOf("" to "All components") +
                    GuardianComponent.entries.map { it.name to it.label },
                selectedCode = component?.name ?: "",
                onSelect = { code -> componentName = code },
            )
        }

        // Live event log
        SectionHeader("Live event log")
        Text(
            text = if (filteredEvents.isEmpty()) {
                "No matching events yet."
            } else {
                "Showing ${filteredEvents.take(MAX_VISIBLE_EVENTS).size} of ${filteredEvents.size} matching event(s) · newest first"
            },
            style = type.bodySmall,
            color = ReetuColors.textSecondary,
        )
        if (filteredEvents.isEmpty()) {
            SettingsGroup {
                Column(modifier = Modifier.padding(ReetuSpacing.md)) {
                    Text(
                        text = "Guardian is listening for app, network, AI provider, voice, background and storage errors. Suspicious events appear here in real time.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                filteredEvents.take(MAX_VISIBLE_EVENTS).forEach { event ->
                    GuardianEventCard(
                        event = event,
                        expanded = expandedEventId == event.id,
                        onToggle = {
                            expandedEventId = if (expandedEventId == event.id) -1L else event.id
                        },
                    )
                }
            }
            if (filteredEvents.size > MAX_VISIBLE_EVENTS) {
                Text(
                    text = "Older events are hidden here to keep the dashboard fast. Use Copy All Logs / Export for the complete history.",
                    style = type.bodySmall,
                    color = ReetuColors.textMuted,
                )
            }
        }

        // AI bug notebook
        SectionHeader("AI bug notebook")
        Text(
            text = if (filteredBugs.isEmpty()) {
                "No matching notebook entries yet."
            } else {
                "Showing ${filteredBugs.take(MAX_VISIBLE_BUGS).size} of ${filteredBugs.size} AI-analyzed bug(s) · newest first"
            },
            style = type.bodySmall,
            color = ReetuColors.textSecondary,
        )
        if (filteredBugs.isEmpty()) {
            SettingsGroup {
                Column(modifier = Modifier.padding(ReetuSpacing.md)) {
                    Text(
                        text = "When ERROR or CRITICAL events are captured, Guardian sends a sanitized summary to a free LLM and saves the root cause, suggested fix and verification status here.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filteredBugs.take(MAX_VISIBLE_BUGS).forEach { bug ->
                    GuardianBugCard(
                        bug = bug,
                        expanded = expandedBugId == bug.id,
                        onToggle = {
                            expandedBugId = if (expandedBugId == bug.id) -1L else bug.id
                        },
                        onStatus = { status -> guardian.setBugStatus(bug.id, status) },
                        onDelete = { guardian.deleteBug(bug.id) },
                    )
                }
            }
        }

        Spacer(Modifier.height(ReetuSpacing.xl))
    }
}

private const val MAX_VISIBLE_EVENTS = 150
private const val MAX_VISIBLE_BUGS = 60

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetricsGroup(metrics: GuardianMetrics, stats: GuardianStats) {
    val type = LocalReetuTypography.current
    SettingsGroup {
        Column(
            modifier = Modifier.padding(ReetuSpacing.md),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricLine("App uptime", GuardianPolicy.formatDuration(metrics.uptimeMs))
            MetricLine("App version", metrics.appVersion.ifBlank { BuildConfig.VERSION_NAME })
            MetricLine("Android / device", metrics.androidVersion + if (metrics.deviceModel.isNotBlank()) " · ${metrics.deviceModel}" else "")
            MetricLine(
                "Device RAM",
                if (metrics.deviceRamTotalBytes > 0L) {
                    "${GuardianPolicy.formatBytes(metrics.deviceRamUsedBytes)} / ${GuardianPolicy.formatBytes(metrics.deviceRamTotalBytes)} used"
                } else {
                    "N/A"
                },
            )
            MetricLine("App memory (PSS)", if (metrics.appMemoryBytes > 0L) GuardianPolicy.formatBytes(metrics.appMemoryBytes) else "N/A")
            MetricLine(
                "CPU",
                metrics.cpuPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/A (unsupported on this device)",
            )
            MetricLine("Network", metrics.networkLabel.ifBlank { "Unavailable" })
            MetricLine(
                "Battery",
                metrics.batteryPercent?.let { pct ->
                    val charging = when (metrics.batteryCharging) {
                        true -> " · charging"
                        false -> " · not charging"
                        null -> ""
                    }
                    "$pct%$charging"
                } ?: "N/A",
            )
            MetricLine(
                "Events captured",
                "${stats.totalEvents} total · ${stats.infoEvents} info · ${stats.warnings} warn · ${stats.totalErrors} error · ${stats.criticalErrors} critical",
            )
            Text(
                text = "CPU is read from /proc/stat when accessible; unsupported readings show N/A. No root/ADB/privileged access is used.",
                style = type.bodySmall,
                color = ReetuColors.textMuted,
            )
        }
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    val type = LocalReetuTypography.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = type.bodySmall,
            color = ReetuColors.textSecondary,
            modifier = Modifier.width(128.dp),
        )
        Text(
            text = value,
            style = type.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = ReetuColors.textPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val type = LocalReetuTypography.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = type.body.copy(fontWeight = FontWeight.Bold),
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = type.bodySmall,
                color = ReetuColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun GuardianActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val content = if (danger) ReetuColors.danger else ReetuColors.textPrimary
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(ReetuRadius.sm),
        border = BorderStroke(1.dp, if (danger) ReetuColors.danger.copy(alpha = 0.5f) else ReetuColors.hairline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = content),
        modifier = Modifier.height(40.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = type.bodySmall)
    }
}

@Composable
private fun severityColor(severity: GuardianSeverity): Color = when (severity) {
    GuardianSeverity.INFO -> ReetuColors.accent
    GuardianSeverity.WARNING -> ReetuColors.warning
    GuardianSeverity.ERROR -> Color(0xFFFF7043)
    GuardianSeverity.CRITICAL -> Color(0xFFFF1744)
}

@Composable
private fun severityTone(severity: GuardianSeverity): StatusTone = when (severity) {
    GuardianSeverity.INFO -> StatusTone.ACCENT
    GuardianSeverity.WARNING -> StatusTone.WARNING
    GuardianSeverity.ERROR -> StatusTone.DANGER
    GuardianSeverity.CRITICAL -> StatusTone.DANGER
}

@Composable
private fun GuardianEventCard(
    event: GuardianEvent,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val color = severityColor(event.severity)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() },
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, color.copy(alpha = if (event.severity.isErrorOrCritical) 0.45f else 0.22f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .background(color, RoundedCornerShape(50)),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = GuardianReportFormatter.formatLineTime(event.timestamp),
                    style = type.bodySmall,
                    color = ReetuColors.textMuted,
                )
                Spacer(Modifier.width(7.dp))
                StatusPill(
                    text = event.severity.label,
                    tone = severityTone(event.severity),
                    showDot = false,
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = event.component.label,
                    style = type.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = ReetuColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (event.occurrences > 1) {
                    Text(
                        text = "×${event.occurrences}",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = event.message,
                style = type.bodySmall,
                color = ReetuColors.textPrimary,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (event.agent.isNotBlank() || event.provider.isNotBlank() || event.model.isNotBlank() || event.voiceEngine.isNotBlank() || event.httpCode != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = buildString {
                        if (event.agent.isNotBlank()) append("Agent: ${event.agent} · ")
                        if (event.provider.isNotBlank() || event.model.isNotBlank()) {
                            append("Model: ${listOf(event.provider, event.model).filter { it.isNotBlank() }.joinToString(" / ")} · ")
                        }
                        if (event.voiceEngine.isNotBlank()) append("Voice: ${event.voiceEngine} · ")
                        if (event.httpCode != null) append("HTTP ${event.httpCode}")
                    }.trim().trimEnd('·').trim(),
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                    maxLines = if (expanded) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Error ID: ${event.errorId}",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                if (event.exceptionType.isNotBlank()) {
                    Text(
                        text = "Exception: ${event.exceptionType}",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                }
                if (event.detail.isNotBlank()) {
                    Text(
                        text = "Detail: ${event.detail}",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                }
                Text(
                    text = "AI analysis: ${event.analysisState.name}" +
                        if (event.analysisAttempts > 0) " (attempts ${event.analysisAttempts})" else "",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                if (event.stackTrace.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = event.stackTrace,
                        style = type.bodySmall,
                        color = ReetuColors.textMuted,
                    )
                }
                if (event.recentEvents.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Recent events before this error:\n${event.recentEvents}",
                        style = type.bodySmall,
                        color = ReetuColors.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun GuardianBugCard(
    bug: GuardianBug,
    expanded: Boolean,
    onToggle: () -> Unit,
    onStatus: (GuardianBugStatus) -> Unit,
    onDelete: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val color = severityColor(bug.severity)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() },
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface1,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(text = bug.severity.label, tone = severityTone(bug.severity))
                Spacer(Modifier.width(7.dp))
                StatusPill(
                    text = bug.status.label,
                    tone = when (bug.status) {
                        GuardianBugStatus.FIXED, GuardianBugStatus.VERIFIED -> StatusTone.SUCCESS
                        GuardianBugStatus.IGNORED -> StatusTone.NEUTRAL
                        GuardianBugStatus.UNRESOLVED -> StatusTone.WARNING
                    },
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "Confidence: ${GuardianPolicy.confidenceLabel(bug.confidence)} (${bug.confidence}%)",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = bug.title.ifBlank { bug.description },
                style = type.body.copy(fontWeight = FontWeight.SemiBold),
                color = ReetuColors.textPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${GuardianAnalysisParser.formatTimestamp(bug.timestamp)} · ${bug.component.label} · ${bug.errorId}",
                style = type.bodySmall,
                color = ReetuColors.textMuted,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Root cause: ${bug.probableRootCause.ifBlank { "N/A" }}",
                style = type.bodySmall,
                color = ReetuColors.textPrimary,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!expanded) {
                Text(
                    text = "Tap to expand technical explanation, suggested fix, file/class & reproduction steps",
                    style = type.bodySmall,
                    color = ReetuColors.textMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            } else {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Description: ${bug.description.ifBlank { "N/A" }}",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                Text(
                    text = "Technical explanation: ${bug.technicalExplanation.ifBlank { "N/A" }}",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                Text(
                    text = "Suggested fix: ${bug.suggestedFix.ifBlank { "N/A" }}",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                Text(
                    text = "File / class: ${bug.fileOrClass.ifBlank { "Not identifiable from provided diagnostics" }}",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                Text(
                    text = "Reproduction steps:\n${bug.reproductionSteps.ifBlank { "Not enough diagnostic detail to determine steps." }}",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                if (bug.stackTrace.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = bug.stackTrace,
                        style = type.bodySmall,
                        color = ReetuColors.textMuted,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Analyzed by: ${bug.modelLabel.ifBlank { "N/A" }}" +
                        (if (bug.lastSeen > bug.timestamp) " · last seen ${GuardianAnalysisParser.formatTimestamp(bug.lastSeen)}" else "") +
                        " · ${bug.occurrences} occurrence(s)",
                    style = type.bodySmall,
                    color = ReetuColors.textMuted,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (bug.status == GuardianBugStatus.UNRESOLVED) {
                    TextButton(onClick = { onStatus(GuardianBugStatus.FIXED) }) {
                        Text("Mark Fixed", style = type.bodySmall, color = ReetuColors.success)
                    }
                    TextButton(onClick = { onStatus(GuardianBugStatus.IGNORED) }) {
                        Text("Ignore", style = type.bodySmall, color = ReetuColors.textSecondary)
                    }
                } else {
                    TextButton(onClick = { onStatus(GuardianBugStatus.UNRESOLVED) }) {
                        Text("Reopen", style = type.bodySmall, color = ReetuColors.accent)
                    }
                }
                TextButton(onClick = onDelete) {
                    Text("Remove", style = type.bodySmall, color = ReetuColors.danger)
                }
            }
            Text(
                text = "Fix verification: ${bug.status.label}. Marking fixed is your manual verification; Guardian never auto-verifies a fix.",
                style = type.bodySmall,
                color = ReetuColors.textMuted,
            )
        }
    }
}

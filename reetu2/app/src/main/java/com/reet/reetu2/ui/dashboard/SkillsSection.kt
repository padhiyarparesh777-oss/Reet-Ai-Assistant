package com.reet.reetu2.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.ToolCatalog
import com.reet.reetu2.ai.ToolPermission
import com.reet.reetu2.ai.ToolSpec
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.ui.theme.ReetuColors
import kotlinx.coroutines.launch

private enum class SkillDomain(val label: String) {
    ALL("All"),
    QUICK("Quick Run"),
    DEVICE("Device & System"),
    MEDIA("Media & Apps"),
    SCREEN("Screen & Vision"),
    COMMS("Comms & Calendar"),
    MEMORY("Memory & Notes"),
}

private fun domainOf(tool: ToolSpec): SkillDomain = when (tool.name) {
    "device_status", "get_battery", "now_playing", "list_apps", "query_calendar", "list_notes", "list_memories" ->
        SkillDomain.QUICK
    "set_brightness", "set_volume", "set_dnd", "set_auto_rotate", "set_screen_timeout", "set_ringer_mode",
    "toggle_flashlight", "quick_toggle", "open_settings", "lock_device", "set_alarm", "set_timer", "find_files",
    -> SkillDomain.DEVICE
    "open_app", "close_app", "play_music", "media_control", "play_youtube", "play_spotify", "open_url" ->
        SkillDomain.MEDIA
    "read_screen", "tap_text", "tap_node", "tap_xy", "tap_region", "long_press", "scroll", "swipe",
    "type_text", "press_send", "global_action", "android_control", "capture_screenshot", "press_key", "run_ui_plan",
    "wait", "done",
    -> SkillDomain.SCREEN
    "find_contact", "add_contact", "dial_number", "call_number", "compose_sms", "open_whatsapp",
    "compose_email", "create_calendar_event", "read_clipboard",
    -> SkillDomain.COMMS
    "remember_fact", "forget_fact", "save_note", "delete_note", "set_reminder" ->
        SkillDomain.MEMORY
    else -> SkillDomain.DEVICE
}

private fun isPermissionReady(perm: ToolPermission, snap: PermissionSnapshot): Boolean = when (perm) {
    ToolPermission.NONE -> true
    ToolPermission.ACCESSIBILITY -> snap.accessibilityOn
    ToolPermission.WRITE_SETTINGS -> snap.writeSettingsGranted
    ToolPermission.DND_ACCESS -> snap.dndAccessGranted
    ToolPermission.DEVICE_ADMIN -> snap.deviceAdminOn
    ToolPermission.CAMERA -> snap.cameraGranted
    ToolPermission.CONTACTS -> snap.contactsGranted
    ToolPermission.CONTACTS_WRITE -> snap.contactsWriteGranted
    ToolPermission.CALENDAR -> snap.calendarGranted
    ToolPermission.CALENDAR_WRITE -> snap.calendarWriteGranted
    ToolPermission.NOTIFICATION_LISTENER -> snap.notificationListenerGranted
    ToolPermission.CALL_PHONE -> snap.callPhoneGranted
    ToolPermission.NOTIFICATIONS -> snap.notificationsGranted
}

private val SAFE_RUNNABLE_TOOLS = setOf(
    "device_status",
    "get_battery",
    "now_playing",
    "query_calendar",
    "list_notes",
    "list_memories",
    "list_apps",
    "find_files",
)

/**
 * Functional Skills & Tools Matrix displaying all 54 real Reet AI tools,
 * live permission readiness, 1-tap safe diagnostic execution, and AI workspace modules.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SkillsSection(
    settings: AppSettings,
    perms: PermissionSnapshot,
    onRunVoiceOrPrompt: (String) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenExplore: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenImageGen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedDomain by remember { mutableStateOf(SkillDomain.ALL) }
    var lastOutputTitle by remember { mutableStateOf<String?>(null) }
    var lastOutputText by remember { mutableStateOf<String?>(null) }
    var lastOutputOk by remember { mutableStateOf(true) }

    val tools = remember { ToolCatalog.executableTools }
    val filteredTools = remember(selectedDomain, tools) {
        when (selectedDomain) {
            SkillDomain.ALL -> tools
            SkillDomain.QUICK -> tools.filter { it.name in SAFE_RUNNABLE_TOOLS }
            else -> tools.filter { domainOf(it) == selectedDomain }
        }
    }

    fun executeSafeSkill(spec: ToolSpec) {
        scope.launch {
            val res = PhoneControlManager.execute(
                context = context,
                call = PhoneActionCall(tool = spec.name, args = emptyMap()),
                settings = settings,
            )
            lastOutputTitle = spec.title
            lastOutputText = res.message
            lastOutputOk = res.ok
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            HudPanelFrame(
                title = "AI Workspaces & Modules",
                icon = Icons.Outlined.AutoAwesome,
                badgeText = "${tools.size} TOOLS",
                badgeColor = ReetuColors.hudGreen,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SkillWorkspaceTile(
                        label = "Assistants",
                        icon = Icons.Outlined.AutoAwesome,
                        accent = ReetuColors.hudCyan,
                        onClick = onOpenExplore,
                    )
                    SkillWorkspaceTile(
                        label = "Memory",
                        icon = Icons.Outlined.Psychology,
                        accent = ReetuColors.hudGreen,
                        onClick = onOpenMemory,
                    )
                    SkillWorkspaceTile(
                        label = "Projects",
                        icon = Icons.Outlined.FolderOpen,
                        accent = ReetuColors.hudCyan,
                        onClick = onOpenProjects,
                    )
                    SkillWorkspaceTile(
                        label = "Library",
                        icon = Icons.Outlined.FolderOpen,
                        accent = ReetuColors.hudAmber,
                        onClick = onOpenLibrary,
                    )
                    SkillWorkspaceTile(
                        label = "Image Gen",
                        icon = Icons.Outlined.Image,
                        accent = ReetuColors.hudCyan,
                        onClick = onOpenImageGen,
                    )
                }
            }
        }

        if (lastOutputText != null) {
            item {
                HudPanelFrame(
                    title = "Skill Output · ${lastOutputTitle.orEmpty()}",
                    icon = Icons.Outlined.PlayArrow,
                    badgeText = if (lastOutputOk) "OK" else "INFO",
                    badgeColor = if (lastOutputOk) ReetuColors.hudGreen else ReetuColors.hudAmber,
                ) {
                    Text(
                        text = lastOutputText.orEmpty(),
                        color = ReetuColors.textPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkillDomain.entries.forEach { domain ->
                    val active = selectedDomain == domain
                    Surface(
                        onClick = { selectedDomain = domain },
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) ReetuColors.hudCyan.copy(alpha = 0.18f) else ReetuColors.hudRowBg,
                        border = BorderStroke(
                            0.8.dp,
                            if (active) ReetuColors.hudCyan else ReetuColors.hairline,
                        ),
                    ) {
                        Text(
                            text = domain.label,
                            color = if (active) ReetuColors.hudCyan else ReetuColors.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        items(filteredTools, key = { it.name }) { spec ->
            val primaryReady = isPermissionReady(spec.requiredPermission, perms)
            val fallbackReady = spec.fallbackPermission?.let { isPermissionReady(it, perms) } ?: false
            val ready = primaryReady || fallbackReady
            val canQuickRun = spec.name in SAFE_RUNNABLE_TOOLS

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = ReetuColors.hudCardBg,
                border = BorderStroke(0.7.dp, if (ready) ReetuColors.hudBorder else ReetuColors.hudAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (ready) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = if (ready) ReetuColors.hudGreen else ReetuColors.hudAmber,
                        modifier = Modifier.size(16.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = spec.title,
                                color = ReetuColors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = spec.name,
                                color = ReetuColors.textMuted,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Text(
                            text = spec.description,
                            color = ReetuColors.textSecondary,
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!ready && spec.requiredPermission != ToolPermission.NONE) {
                            Text(
                                text = "Requires ${spec.requiredPermission.name.lowercase().replace('_', ' ')} — tap Access",
                                color = ReetuColors.hudAmber,
                                fontSize = 9.sp,
                                modifier = Modifier.clickable(onClick = onOpenPermissions),
                            )
                        }
                    }
                    when {
                        !ready -> {
                            Surface(
                                onClick = onOpenPermissions,
                                shape = RoundedCornerShape(6.dp),
                                color = ReetuColors.hudAmber.copy(alpha = 0.14f),
                                border = BorderStroke(0.7.dp, ReetuColors.hudAmber),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Outlined.Security, null, tint = ReetuColors.hudAmber, modifier = Modifier.size(12.dp))
                                    Text("Grant", color = ReetuColors.hudAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        canQuickRun -> {
                            Surface(
                                onClick = { executeSafeSkill(spec) },
                                shape = RoundedCornerShape(6.dp),
                                color = ReetuColors.hudGreen.copy(alpha = 0.14f),
                                border = BorderStroke(0.7.dp, ReetuColors.hudGreen),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, null, tint = ReetuColors.hudGreen, modifier = Modifier.size(12.dp))
                                    Text("Run", color = ReetuColors.hudGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        else -> {
                            Surface(
                                onClick = { onRunVoiceOrPrompt("Use ${spec.title} (${spec.name})") },
                                shape = RoundedCornerShape(6.dp),
                                color = ReetuColors.hudCyan.copy(alpha = 0.12f),
                                border = BorderStroke(0.7.dp, ReetuColors.hudCyan.copy(alpha = 0.65f)),
                            ) {
                                Text(
                                    text = "Ask AI",
                                    color = ReetuColors.hudCyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SkillWorkspaceTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
            Text(label, color = ReetuColors.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

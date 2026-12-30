package com.reet.reetu2.ui.dashboard

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.agent.AutomationControlBus
import com.reet.reetu2.agent.AutomationStatus
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.phone.MediaSessionBridge
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.phone.ReetAccessibilityService
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.vision.ScreenVisionBus
import com.reet.reetu2.vision.ScreenVisionStatus
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Real functional Device Control & Routines deck wired directly to Android system services
 * and [PhoneControlManager]. Every slider/toggle reads and mutates real system state.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlSection(
    settings: AppSettings,
    perms: PermissionSnapshot,
    floatingOrbEnabled: Boolean,
    visionStatus: ScreenVisionStatus,
    onToggleFloatingOrb: () -> Unit,
    onToggleVision: () -> Unit,
    onOpenPermissions: () -> Unit,
    onRunPrompt: (String) -> Unit,
    onStopAgent: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioMgr = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val notifMgr = remember(context) { context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    val autoState by AutomationControlBus.state.collectAsStateWithLifecycle()

    var brightnessPct by remember { mutableFloatStateOf(readSystemBrightnessPct(context)) }
    var mediaVolPct by remember { mutableFloatStateOf(readStreamPct(audioMgr, AudioManager.STREAM_MUSIC)) }
    var ringVolPct by remember { mutableFloatStateOf(readStreamPct(audioMgr, AudioManager.STREAM_RING)) }
    var alarmVolPct by remember { mutableFloatStateOf(readStreamPct(audioMgr, AudioManager.STREAM_ALARM)) }
    var autoRotateOn by remember { mutableStateOf(readAutoRotate(context)) }
    var dndOn by remember {
        mutableStateOf(notifMgr.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL)
    }
    var torchOn by remember { mutableStateOf(false) }
    var feedbackLine by remember { mutableStateOf<String?>(null) }
    var nowPlaying by remember { mutableStateOf<MediaSessionBridge.SessionInfo?>(null) }

    fun refreshLiveHardware() {
        brightnessPct = readSystemBrightnessPct(context)
        mediaVolPct = readStreamPct(audioMgr, AudioManager.STREAM_MUSIC)
        ringVolPct = readStreamPct(audioMgr, AudioManager.STREAM_RING)
        alarmVolPct = readStreamPct(audioMgr, AudioManager.STREAM_ALARM)
        autoRotateOn = readAutoRotate(context)
        dndOn = notifMgr.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        nowPlaying = MediaSessionBridge.currentInfo(context)
    }

    LaunchedEffect(Unit) { refreshLiveHardware() }

    fun runTool(tool: String, args: Map<String, String> = emptyMap(), onAfter: (() -> Unit)? = null) {
        scope.launch {
            val res = PhoneControlManager.execute(context, PhoneActionCall(tool = tool, args = args), settings)
            feedbackLine = res.message
            refreshLiveHardware()
            onAfter?.invoke()
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (feedbackLine != null) {
            item {
                HudPanelFrame(
                    title = "Command Telemetry",
                    icon = Icons.Outlined.Tune,
                    badgeText = "EXECUTED",
                    badgeColor = ReetuColors.hudGreen,
                ) {
                    Text(
                        text = feedbackLine.orEmpty(),
                        color = ReetuColors.textPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        item {
            val a11yLive = perms.accessibilityOn && ReetAccessibilityService.isEnabled()
            val badgeText = when {
                !perms.accessibilityOn -> "A11Y OFF"
                autoState.paused -> "PAUSED"
                autoState.status == AutomationStatus.ACTING -> "ACTING"
                a11yLive -> "READY"
                else -> "CONNECTING"
            }
            val badgeColor = when {
                !perms.accessibilityOn -> ReetuColors.hudAmber
                autoState.paused -> ReetuColors.hudAmber
                autoState.status == AutomationStatus.ACTING -> ReetuColors.hudCyan
                a11yLive -> ReetuColors.hudGreen
                else -> ReetuColors.hudAmber
            }
            HudPanelFrame(
                title = "Android Control Engine (Shared REET / JARVIS)",
                icon = Icons.Outlined.TouchApp,
                badgeText = badgeText,
                badgeColor = badgeColor,
            ) {
                val capSummary = buildString {
                    append(if (a11yLive) "Accessibility ON" else "Accessibility OFF")
                    append(" • IME: ")
                    append(if (ReetAccessibilityService.hasImeInputAccess()) "API33 Ready" else "Basic")
                    append(" • Cursor: ")
                    append(if (autoState.cursorEnabled) "ON" else "OFF")
                    if (autoState.activeTaskLabel.isNotBlank()) {
                        append(" • Task: ").append(autoState.activeTaskLabel)
                    }
                }
                Text(
                    text = capSummary,
                    color = ReetuColors.textSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                if (!perms.accessibilityOn) {
                    Text(
                        text = "Device taps, typing, scrolling, and screenshots require Accessibility Service. Enable manually in Android Accessibility Settings.",
                        color = ReetuColors.hudAmber,
                        fontSize = 10.sp,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (!perms.accessibilityOn) {
                        ControlToggleTile(
                            label = "Enable Accessibility",
                            icon = Icons.Outlined.TouchApp,
                            active = false,
                            onClick = onOpenPermissions,
                        )
                    }
                    ControlToggleTile(
                        label = if (autoState.paused) "Resume Automation" else "Pause Automation",
                        icon = if (autoState.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                        active = !autoState.paused,
                        onClick = {
                            val nowPaused = AutomationControlBus.togglePause()
                            feedbackLine = if (nowPaused) "Android automation paused." else "Android automation resumed."
                        },
                    )
                    ControlDangerTile(
                        label = "Emergency Stop",
                        icon = Icons.Outlined.StopCircle,
                        onClick = {
                            AutomationControlBus.emergencyStop("Emergency stop pressed")
                            onStopAgent()
                            feedbackLine = "Emergency stop: cancelled active tasks, plans, and overlays."
                        },
                    )
                    ControlToggleTile(
                        label = if (autoState.cursorEnabled) "Visual Cursor ON" else "Visual Cursor OFF",
                        icon = Icons.Outlined.TouchApp,
                        active = autoState.cursorEnabled,
                        onClick = {
                            val next = !autoState.cursorEnabled
                            AutomationControlBus.setCursorEnabled(next)
                            feedbackLine = if (next) "Agent visual cursor enabled." else "Agent visual cursor hidden."
                        },
                    )
                    ControlToggleTile(
                        label = "Read Active Screen",
                        icon = Icons.Outlined.RemoveRedEye,
                        active = false,
                        onClick = { runTool("read_screen") },
                    )
                }
            }
        }

        item {
            HudPanelFrame(
                title = "Display & Audio Levels",
                icon = Icons.Outlined.VolumeUp,
                badgeText = if (perms.writeSettingsGranted) "DIRECT" else "WRITE_SETTINGS",
                badgeColor = if (perms.writeSettingsGranted) ReetuColors.hudGreen else ReetuColors.hudAmber,
            ) {
                ControlSliderRow(
                    icon = Icons.Outlined.Brightness6,
                    label = "Brightness",
                    valueText = "${brightnessPct.roundToInt()}%",
                    value = brightnessPct,
                    enabled = perms.writeSettingsGranted,
                    onValueChange = { brightnessPct = it },
                    onValueChangeFinished = {
                        runTool("set_brightness", mapOf("percent" to brightnessPct.roundToInt().toString()))
                    },
                    onDisabledClick = { PermissionHub.openWriteSettings(context) },
                )
                ControlSliderRow(
                    icon = Icons.Outlined.VolumeUp,
                    label = "Media Volume",
                    valueText = "${mediaVolPct.roundToInt()}%",
                    value = mediaVolPct,
                    enabled = true,
                    onValueChange = { mediaVolPct = it },
                    onValueChangeFinished = {
                        runTool("set_volume", mapOf("stream" to "media", "percent" to mediaVolPct.roundToInt().toString()))
                    },
                )
                ControlSliderRow(
                    icon = Icons.Outlined.VolumeUp,
                    label = "Ring Volume",
                    valueText = "${ringVolPct.roundToInt()}%",
                    value = ringVolPct,
                    enabled = true,
                    onValueChange = { ringVolPct = it },
                    onValueChangeFinished = {
                        runTool("set_volume", mapOf("stream" to "ring", "percent" to ringVolPct.roundToInt().toString()))
                    },
                )
                ControlSliderRow(
                    icon = Icons.Outlined.VolumeUp,
                    label = "Alarm Volume",
                    valueText = "${alarmVolPct.roundToInt()}%",
                    value = alarmVolPct,
                    enabled = true,
                    onValueChange = { alarmVolPct = it },
                    onValueChangeFinished = {
                        runTool("set_volume", mapOf("stream" to "alarm", "percent" to alarmVolPct.roundToInt().toString()))
                    },
                )
            }
        }

        item {
            HudPanelFrame(
                title = "System & Hardware Controls",
                icon = Icons.Outlined.Tune,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ControlToggleTile(
                        label = if (torchOn) "Flashlight ON" else "Flashlight",
                        icon = Icons.Outlined.FlashlightOn,
                        active = torchOn,
                        onClick = {
                            val next = !torchOn
                            runTool("toggle_flashlight", mapOf("enabled" to next.toString())) {
                                torchOn = next
                            }
                        },
                    )
                    ControlToggleTile(
                        label = if (autoRotateOn) "Auto-Rotate ON" else "Auto-Rotate OFF",
                        icon = Icons.Outlined.ScreenRotation,
                        active = autoRotateOn,
                        onClick = {
                            val next = !autoRotateOn
                            runTool("set_auto_rotate", mapOf("enabled" to next.toString()))
                        },
                    )
                    ControlToggleTile(
                        label = if (dndOn) "DND Active" else "Do Not Disturb",
                        icon = Icons.Outlined.DoNotDisturbOn,
                        active = dndOn,
                        onClick = {
                            val next = !dndOn
                            runTool("set_dnd", mapOf("enabled" to next.toString()))
                        },
                    )
                    ControlToggleTile(
                        label = if (floatingOrbEnabled) "Floating Core ON" else "Floating Core",
                        icon = Icons.Outlined.Layers,
                        active = floatingOrbEnabled,
                        onClick = onToggleFloatingOrb,
                    )
                    ControlToggleTile(
                        label = if (visionStatus == ScreenVisionStatus.CAPTURING) "Screen Vision LIVE" else "Screen Vision",
                        icon = Icons.Outlined.RemoveRedEye,
                        active = visionStatus == ScreenVisionStatus.CAPTURING,
                        onClick = onToggleVision,
                    )
                    ControlToggleTile(
                        label = "Screenshot",
                        icon = Icons.Outlined.Screenshot,
                        active = false,
                        onClick = { runTool("global_action", mapOf("action" to "screenshot")) },
                    )
                    ControlToggleTile(
                        label = "Lock Screen",
                        icon = Icons.Outlined.Lock,
                        active = false,
                        onClick = { runTool("lock_device") },
                    )
                }
            }
        }

        item {
            val session = nowPlaying
            HudPanelFrame(
                title = "Media Transport",
                icon = Icons.Outlined.MusicNote,
                badgeText = session?.stateLabel?.uppercase()
                    ?: if (perms.notificationListenerGranted) "IDLE" else "ACCESS NEEDED",
                badgeColor = if (session?.isPlaying == true) ReetuColors.hudGreen else ReetuColors.hudCyan,
            ) {
                Text(
                    text = session?.displayLine ?: if (perms.notificationListenerGranted) {
                        "No active media session detected"
                    } else {
                        "Grant Notification Access for live track metadata"
                    },
                    color = ReetuColors.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ControlActionButton(
                        label = "Prev",
                        icon = Icons.Outlined.SkipPrevious,
                        onClick = { runTool("media_control", mapOf("command" to "previous")) },
                        modifier = Modifier.weight(1f),
                    )
                    ControlActionButton(
                        label = if (session?.isPlaying == true) "Pause" else "Play",
                        icon = if (session?.isPlaying == true) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        onClick = {
                            runTool("media_control", mapOf("command" to if (session?.isPlaying == true) "pause" else "play"))
                        },
                        modifier = Modifier.weight(1f),
                    )
                    ControlActionButton(
                        label = "Next",
                        icon = Icons.Outlined.SkipNext,
                        onClick = { runTool("media_control", mapOf("command" to "next")) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item {
            HudPanelFrame(
                title = "Guided System Panels & Routines",
                icon = Icons.Outlined.Wifi,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ControlToggleTile("Wi-Fi Panel", Icons.Outlined.Wifi, false) {
                        runTool("open_settings", mapOf("panel" to "wifi"))
                    }
                    ControlToggleTile("Bluetooth", Icons.Outlined.Bluetooth, false) {
                        runTool("open_settings", mapOf("panel" to "bluetooth"))
                    }
                    ControlToggleTile("Internet / Data", Icons.Outlined.Wifi, false) {
                        runTool("open_settings", mapOf("panel" to "internet"))
                    }
                    ControlToggleTile("Location", Icons.Outlined.LocationOn, false) {
                        runTool("open_settings", mapOf("panel" to "location"))
                    }
                    ControlToggleTile("Battery", Icons.Outlined.BatteryStd, false) {
                        runTool("open_settings", mapOf("panel" to "battery"))
                    }
                    ControlToggleTile("Focus Routine", Icons.Outlined.DoNotDisturbOn, false) {
                        scope.launch {
                            val dnd = PhoneControlManager.execute(context, PhoneActionCall("set_dnd", mapOf("enabled" to "true")), settings)
                            val bright = PhoneControlManager.execute(context, PhoneActionCall("set_brightness", mapOf("percent" to "35")), settings)
                            feedbackLine = "${dnd.message} | ${bright.message}"
                            refreshLiveHardware()
                        }
                    }
                    ControlToggleTile("Morning Brief", Icons.Outlined.PlayArrow, false) {
                        onRunPrompt("Give me a crisp system status, battery, and calendar briefing.")
                    }
                    ControlToggleTile("Permissions", Icons.Outlined.Tune, false, onClick = onOpenPermissions)
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun ControlSliderRow(
    icon: ImageVector,
    label: String,
    valueText: String,
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    onDisabledClick: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = if (enabled) ReetuColors.hudCyan else ReetuColors.textMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = ReetuColors.textPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
            if (!enabled && onDisabledClick != null) {
                Surface(
                    onClick = onDisabledClick,
                    shape = RoundedCornerShape(5.dp),
                    color = ReetuColors.hudAmber.copy(alpha = 0.14f),
                    border = BorderStroke(0.7.dp, ReetuColors.hudAmber),
                ) {
                    Text(
                        text = "Grant Access",
                        color = ReetuColors.hudAmber,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            } else {
                Text(
                    text = valueText,
                    color = ReetuColors.hudGreen,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Slider(
            value = value.coerceIn(0f, 100f),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = 0f..100f,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = ReetuColors.hudGreen,
                activeTrackColor = ReetuColors.hudCyan,
                inactiveTrackColor = ReetuColors.surface3,
            ),
            modifier = Modifier.height(28.dp),
        )
    }
}

@Composable
private fun ControlToggleTile(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
) {
    val accent = if (active) ReetuColors.hudGreen else ReetuColors.hudCyan
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) accent.copy(alpha = 0.16f) else ReetuColors.hudRowBg,
        border = BorderStroke(0.8.dp, if (active) accent else ReetuColors.hairline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                color = if (active) ReetuColors.textPrimary else ReetuColors.textSecondary,
                fontSize = 10.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ControlDangerTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = ReetuColors.danger.copy(alpha = 0.16f),
        border = BorderStroke(0.9.dp, ReetuColors.danger),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, null, tint = ReetuColors.danger, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                color = ReetuColors.textPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ControlActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = ReetuColors.hudCyan.copy(alpha = 0.10f),
        border = BorderStroke(0.8.dp, ReetuColors.hudCyan.copy(alpha = 0.55f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = ReetuColors.hudCyan, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = ReetuColors.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun readSystemBrightnessPct(context: Context): Float = runCatching {
    val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
    ((raw.coerceIn(0, 255) * 100f) / 255f)
}.getOrDefault(50f)

private fun readStreamPct(audioMgr: AudioManager, stream: Int): Float = runCatching {
    val cur = audioMgr.getStreamVolume(stream)
    val max = audioMgr.getStreamMaxVolume(stream).coerceAtLeast(1)
    (cur * 100f) / max
}.getOrDefault(50f)

private fun readAutoRotate(context: Context): Boolean = runCatching {
    Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
}.getOrDefault(false)

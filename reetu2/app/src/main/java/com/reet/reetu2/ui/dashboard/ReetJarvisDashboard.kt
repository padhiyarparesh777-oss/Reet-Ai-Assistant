package com.reet.reetu2.ui.dashboard

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.ai.GeminiKeyPool
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentMode
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.DashboardOrientation
import com.reet.reetu2.core.UsageSummary
import com.reet.reetu2.email.GmailRepository
import com.reet.reetu2.notifications.NotificationFeedBus
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.telemetry.TelemetryFormatters
import com.reet.reetu2.telemetry.TelemetrySnapshot
import com.reet.reetu2.telemetry.rememberSystemTelemetry
import com.reet.reetu2.ui.hud.AgentActivityContent
import com.reet.reetu2.ui.hud.JarvisEnergyCore
import com.reet.reetu2.ui.hud.OrbCaptionBus
import com.reet.reetu2.ui.hud.OrbCaptionCard
import com.reet.reetu2.ui.hud.OrbCaptionState
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.vision.ScreenVisionStatus
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full futuristic REET AI JARVIS Operating System Dashboard:
 * - Landscape 3-column cockpit (Left telemetry | Center 3D RF core + Status + Mic waveform | Right telemetry)
 * - Adaptive Portrait layout for upright phone screens
 * - Real Android system telemetry, Gmail OAuth + NotificationListenerService feed,
 *   5-tab bottom navigation (Voice, Skills, Control, Logs, Settings).
 */
@Composable
fun ReetJarvisDashboard(
    settings: AppSettings,
    orbState: OrbState,
    rmsLevel: Float,
    actingStepTick: Int,
    modelLabel: String,
    conversationCount: Int,
    usageSummary: UsageSummary = UsageSummary(),
    geminiPoolSummary: GeminiKeyPool.PoolSummary = GeminiKeyPool.PoolSummary(),
    onToggleAutoAgent: (Boolean) -> Unit = {},
    visionStatus: ScreenVisionStatus,
    visionSharingActive: Boolean,
    perms: PermissionSnapshot,
    isAgentBusy: Boolean,
    caption: OrbCaptionState,
    captionActive: Boolean,
    queuedVoice: List<String>,
    onPrimaryOrbOrMicTap: () -> Unit,
    onRunPrompt: (String) -> Unit,
    onOpenChat: () -> Unit,
    onShowRecent: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenProviders: () -> Unit,
    onToggleVision: () -> Unit,
    onStopVision: () -> Unit,
    onOpenPermissions: () -> Unit,
    onStopAgent: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenExplore: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenImageGen: () -> Unit,
    onToggleFloatingOrb: () -> Unit,
    onClearQueue: () -> Unit,
    onCycleOrientation: (DashboardOrientation) -> Unit,
    onSwitchAgent: (AgentId) -> Unit,
    onSelectAgentMode: (AgentMode) -> Unit,
    onPersistGmailEmail: suspend (String) -> Unit,
    onRefreshPermissions: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableStateOf(JarvisNavTab.VOICE) }

    val telemetry by rememberSystemTelemetry(
        enabled = selectedTab == JarvisNavTab.VOICE,
        ecoMode = settings.ecoTelemetryMode,
    )
    val gmailState by GmailRepository.state.collectAsStateWithLifecycle()
    val notificationState by NotificationFeedBus.state.collectAsStateWithLifecycle()

    LaunchedEffect(settings.gmailConnectedEmail) {
        // Restores Keystore-encrypted App Password if remembered; OAuth tokens stay memory-only.
        GmailRepository.restoreSession(
            context = context,
            savedEmail = settings.gmailConnectedEmail,
            onPersistEmail = onPersistGmailEmail,
        )
    }
    LaunchedEffect(gmailState.oauthConnected, settings.ecoTelemetryMode, selectedTab) {
        if (!gmailState.oauthConnected || settings.ecoTelemetryMode || selectedTab != JarvisNavTab.VOICE) {
            return@LaunchedEffect
        }
        while (true) {
            kotlinx.coroutines.delay(120_000L)
            GmailRepository.refreshEmails(onPersistEmail = onPersistGmailEmail)
        }
    }
    LaunchedEffect(settings.notificationFeedEnabled) {
        NotificationFeedBus.setFeedEnabled(settings.notificationFeedEnabled)
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { onRefreshPermissions() }

    val autoReady = perms.accessibilityOn && perms.overlayGranted
    val activeAgent = AgentConfigPolicy.activeAgent(settings)
    val activeAgentMode = AgentConfigPolicy.profileFor(settings, activeAgent).mode

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HudCircuitBackground(modifier = Modifier.fillMaxSize())

        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopStatusBar(
                telemetry = telemetry,
                orbState = orbState,
                activeAgent = activeAgent,
                activeAgentMode = activeAgentMode,
                autoAgentEnabled = settings.autoAgentSwitchEnabled,
                usageSummary = usageSummary,
                geminiPoolSummary = geminiPoolSummary,
                orientation = settings.dashboardOrientation,
                conversationCount = conversationCount,
                onSwitchAgent = onSwitchAgent,
                onToggleAutoAgent = { onToggleAutoAgent(!settings.autoAgentSwitchEnabled) },
                onSelectAgentMode = onSelectAgentMode,
                onOpenProviders = onOpenProviders,
                onCycleOrientation = {
                    val next = when (settings.dashboardOrientation) {
                        DashboardOrientation.AUTO -> DashboardOrientation.LANDSCAPE
                        DashboardOrientation.LANDSCAPE -> DashboardOrientation.PORTRAIT
                        DashboardOrientation.PORTRAIT -> DashboardOrientation.AUTO
                    }
                    onCycleOrientation(next)
                },
                onOpenChat = onOpenChat,
                onShowRecent = onShowRecent,
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (selectedTab) {
                    JarvisNavTab.VOICE -> {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val isLandscape = maxWidth >= 560.dp && maxWidth > maxHeight
                            if (isLandscape) {
                                LandscapeCockpitBody(
                                    telemetry = telemetry,
                                    settings = settings,
                                    orbState = orbState,
                                    rmsLevel = rmsLevel,
                                    actingStepTick = actingStepTick,
                                    modelLabel = modelLabel,
                                    visionStatus = visionStatus,
                                    visionSharingActive = visionSharingActive,
                                    autoReady = autoReady,
                                    isAgentBusy = isAgentBusy,
                                    caption = caption,
                                    captionActive = captionActive,
                                    queuedVoice = queuedVoice,
                                    gmailState = gmailState,
                                    notificationState = notificationState,
                                    notificationAccessGranted = perms.notificationListenerGranted,
                                    compactHeight = maxHeight < 460.dp,
                                    onPrimaryOrbOrMicTap = onPrimaryOrbOrMicTap,
                                    onOpenProviders = onOpenProviders,
                                    onToggleVision = onToggleVision,
                                    onStopVision = onStopVision,
                                    onOpenPermissions = onOpenPermissions,
                                    onStopAgent = onStopAgent,
                                    onClearQueue = onClearQueue,
                                    onConnectGmail = onOpenAccount,
                                    onRefreshGmail = {
                                        scope.launch {
                                            GmailRepository.refreshEmails(onPersistEmail = onPersistGmailEmail)
                                        }
                                    },
                                    onOpenEmail = { email ->
                                        if (!GmailRepository.openEmail(context, email)) {
                                            onToast("Unable to open Gmail app for this email.")
                                        }
                                    },
                                    onOpenNotification = { item ->
                                        if (!NotificationFeedBus.openNotification(context, item)) {
                                            onToast("Unable to launch ${item.appName}.")
                                        }
                                    },
                                    onEnableNotificationAccess = {
                                        runCatching { PermissionHub.openNotificationListenerSettings(context) }
                                    },
                                    onRequestUsageAccess = {
                                        runCatching { PermissionHub.openUsageAccessSettings(context) }
                                    },
                                    onRequestBtPermission = {
                                        btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    },
                                    onOpenSettings = onOpenSettings,
                                )
                            } else {
                                PortraitAdaptiveBody(
                                    telemetry = telemetry,
                                    settings = settings,
                                    orbState = orbState,
                                    rmsLevel = rmsLevel,
                                    actingStepTick = actingStepTick,
                                    modelLabel = modelLabel,
                                    visionStatus = visionStatus,
                                    visionSharingActive = visionSharingActive,
                                    autoReady = autoReady,
                                    isAgentBusy = isAgentBusy,
                                    caption = caption,
                                    captionActive = captionActive,
                                    queuedVoice = queuedVoice,
                                    gmailState = gmailState,
                                    notificationState = notificationState,
                                    notificationAccessGranted = perms.notificationListenerGranted,
                                    onPrimaryOrbOrMicTap = onPrimaryOrbOrMicTap,
                                    onOpenProviders = onOpenProviders,
                                    onToggleVision = onToggleVision,
                                    onStopVision = onStopVision,
                                    onOpenPermissions = onOpenPermissions,
                                    onStopAgent = onStopAgent,
                                    onClearQueue = onClearQueue,
                                    onConnectGmail = onOpenAccount,
                                    onRefreshGmail = {
                                        scope.launch {
                                            GmailRepository.refreshEmails(onPersistEmail = onPersistGmailEmail)
                                        }
                                    },
                                    onOpenEmail = { email ->
                                        if (!GmailRepository.openEmail(context, email)) {
                                            onToast("Unable to open Gmail app for this email.")
                                        }
                                    },
                                    onOpenNotification = { item ->
                                        if (!NotificationFeedBus.openNotification(context, item)) {
                                            onToast("Unable to launch ${item.appName}.")
                                        }
                                    },
                                    onEnableNotificationAccess = {
                                        runCatching { PermissionHub.openNotificationListenerSettings(context) }
                                    },
                                    onRequestUsageAccess = {
                                        runCatching { PermissionHub.openUsageAccessSettings(context) }
                                    },
                                    onRequestBtPermission = {
                                        btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    },
                                    onOpenSettings = onOpenSettings,
                                )
                            }
                        }
                    }

                    JarvisNavTab.SKILLS -> SkillsSection(
                        settings = settings,
                        perms = perms,
                        onRunVoiceOrPrompt = { prompt ->
                            selectedTab = JarvisNavTab.VOICE
                            onRunPrompt(prompt)
                        },
                        onOpenPermissions = onOpenPermissions,
                        onOpenMemory = onOpenMemory,
                        onOpenExplore = onOpenExplore,
                        onOpenProjects = onOpenProjects,
                        onOpenLibrary = onOpenLibrary,
                        onOpenImageGen = onOpenImageGen,
                    )

                    JarvisNavTab.CONTROL -> ControlSection(
                        settings = settings,
                        perms = perms,
                        floatingOrbEnabled = settings.floatingPetEnabled,
                        visionStatus = visionStatus,
                        onToggleFloatingOrb = onToggleFloatingOrb,
                        onToggleVision = onToggleVision,
                        onOpenPermissions = onOpenPermissions,
                        onRunPrompt = { prompt ->
                            selectedTab = JarvisNavTab.VOICE
                            onRunPrompt(prompt)
                        },
                        onStopAgent = onStopAgent,
                    )

                    JarvisNavTab.LOGS -> AgentActivityContent(
                        agentActive = isAgentBusy,
                        activeModelLabel = modelLabel,
                        onStopAgent = onStopAgent,
                        onOpenPermissions = onOpenPermissions,
                        applyNavPadding = false,
                    )

                    JarvisNavTab.SETTINGS -> Unit
                }
            }

            JarvisBottomNavBar(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    if (tab == JarvisNavTab.SETTINGS) {
                        onOpenSettings()
                    } else {
                        selectedTab = tab
                    }
                },
            )
        }
    }
}

@Composable
private fun JarvisTopStatusBar(
    telemetry: TelemetrySnapshot,
    orbState: OrbState,
    activeAgent: AgentId,
    activeAgentMode: AgentMode,
    autoAgentEnabled: Boolean,
    usageSummary: UsageSummary,
    geminiPoolSummary: GeminiKeyPool.PoolSummary,
    orientation: DashboardOrientation,
    conversationCount: Int,
    onSwitchAgent: (AgentId) -> Unit,
    onToggleAutoAgent: () -> Unit,
    onSelectAgentMode: (AgentMode) -> Unit,
    onOpenProviders: () -> Unit,
    onCycleOrientation: () -> Unit,
    onOpenChat: () -> Unit,
    onShowRecent: () -> Unit,
) {
    val timeStr = remember(telemetry.nowMillis / 60_000L) {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(telemetry.nowMillis))
    }
    val dateStr = remember(telemetry.nowMillis / 60_000L) {
        SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(Date(telemetry.nowMillis))
    }
    val statusText = when (orbState) {
        OrbState.ERROR -> "ATTN REQUIRED"
        OrbState.LISTENING -> "VOICE INPUT LIVE"
        OrbState.THINKING -> "NEURAL PROCESSING"
        OrbState.ANALYZING_SCREEN, OrbState.ACTING -> "SYSTEM AUTOMATION"
        OrbState.SPEAKING -> "AUDIO OUTPUT LIVE"
        else -> if (activeAgent == AgentId.JARVIS) "ALL SYSTEMS OPERATIONAL" else "COMPANION ONLINE"
    }
    val statusCol = when (orbState) {
        OrbState.ERROR -> ReetuColors.danger
        OrbState.THINKING, OrbState.ANALYZING_SCREEN, OrbState.ACTING -> ReetuColors.hudAmber
        else -> ReetuColors.hudGreen
    }
    val brandTitle = if (activeAgent == AgentId.JARVIS) "JARVIS AI" else "REET AI"
    val brandSubtitle = if (activeAgent == AgentId.JARVIS) "TACTICAL OPERATING SYSTEM" else "PERSONAL AI COMPANION"

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(ReetuColors.hudNavBg)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        val wide = maxWidth >= 560.dp
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenChat)
                        .padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    HudHexMark(size = 24.dp)
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = brandTitle,
                                color = ReetuColors.hudCyan,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.sp,
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                color = ReetuColors.hudGreen,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Text(
                            text = brandSubtitle,
                            color = ReetuColors.textMuted,
                            fontSize = 7.sp,
                            letterSpacing = 1.1.sp,
                        )
                    }
                }

                if (wide) {
                    Spacer(Modifier.weight(1f))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AgentIdentitySegmentedPill(
                                activeAgent = activeAgent,
                                compact = false,
                                onSwitchAgent = onSwitchAgent,
                            )
                            AutoAgentSwitchChip(
                                enabled = autoAgentEnabled,
                                onToggle = onToggleAutoAgent,
                            )
                            AgentModeSelectorChip(
                                mode = activeAgentMode,
                                onSelectMode = onSelectAgentMode,
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "SYSTEM STATUS",
                                    color = ReetuColors.textMuted,
                                    fontSize = 8.sp,
                                    letterSpacing = 1.4.sp,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(statusCol),
                                    )
                                    Text(
                                        text = statusText,
                                        color = statusCol,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        letterSpacing = 1.sp,
                                    )
                                }
                            }
                        }
                        AgentTokenUsageBar(
                            usageSummary = usageSummary,
                            poolSummary = geminiPoolSummary,
                            onClick = onOpenProviders,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SignalBarsIndicator(bars = telemetry.signalBars ?: 0)
                    Text(
                        text = telemetry.activeTransportBadge,
                        color = ReetuColors.hudCyan,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = ReetuColors.hudRowBg,
                        border = BorderStroke(0.7.dp, ReetuColors.hudBorder),
                    ) {
                        Text(
                            text = telemetry.batteryPercent?.let { "$it%" } ?: "N/A",
                            color = ReetuColors.hudGreen,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                    if (wide) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = timeStr,
                                color = ReetuColors.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = dateStr,
                                color = ReetuColors.textMuted,
                                fontSize = 8.sp,
                            )
                        }
                    }
                    Surface(
                        onClick = onCycleOrientation,
                        shape = RoundedCornerShape(6.dp),
                        color = ReetuColors.hudRowBg,
                        border = BorderStroke(0.7.dp, ReetuColors.hudBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ScreenRotation,
                                contentDescription = "Orientation: ${orientation.label}",
                                tint = ReetuColors.hudCyan,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = when (orientation) {
                                    DashboardOrientation.AUTO -> "AUTO"
                                    DashboardOrientation.LANDSCAPE -> "LAND"
                                    DashboardOrientation.PORTRAIT -> "PORT"
                                },
                                color = ReetuColors.textSecondary,
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                    if (conversationCount > 0) {
                        IconButton(
                            onClick = onShowRecent,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = "Recent conversations",
                                tint = ReetuColors.hudCyan,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenChat,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Open chat",
                            tint = ReetuColors.hudGreen,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

            if (!wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    AgentIdentitySegmentedPill(
                        activeAgent = activeAgent,
                        compact = true,
                        onSwitchAgent = onSwitchAgent,
                    )
                    AutoAgentSwitchChip(
                        enabled = autoAgentEnabled,
                        onToggle = onToggleAutoAgent,
                    )
                    AgentModeSelectorChip(
                        mode = activeAgentMode,
                        onSelectMode = onSelectAgentMode,
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(statusCol),
                    )
                    Text(
                        text = if (orbState == OrbState.IDLE) activeAgentMode.shortLabel.uppercase(Locale.ROOT) else statusText,
                        color = statusCol,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AgentTokenUsageBar(
                    usageSummary = usageSummary,
                    poolSummary = geminiPoolSummary,
                    onClick = onOpenProviders,
                )
            }
        }
    }
}

@Composable
private fun AutoAgentSwitchChip(
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(999.dp),
        color = if (enabled) ReetuColors.hudCyan.copy(alpha = 0.16f) else ReetuColors.hudRowBg,
        border = BorderStroke(
            0.8.dp,
            if (enabled) ReetuColors.hudCyan.copy(alpha = 0.85f) else ReetuColors.hairline,
        ),
    ) {
        Text(
            text = if (enabled) "AUTO ON" else "AUTO OFF",
            color = if (enabled) ReetuColors.hudCyan else ReetuColors.textMuted,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AgentTokenUsageBar(
    usageSummary: UsageSummary,
    poolSummary: GeminiKeyPool.PoolSummary,
    onClick: () -> Unit,
) {
    val usedToday = maxOf(
        poolSummary.totalTokensToday,
        usageSummary.tokensInToday + usageSummary.tokensOutToday,
    )
    val hasBudget = poolSummary.hasBudgetLimit && poolSummary.totalDailyBudget > 0L
    val remaining = if (hasBudget) (poolSummary.totalDailyBudget - usedToday).coerceAtLeast(0L) else 0L
    val remPct = if (hasBudget) ((remaining * 100.0) / poolSummary.totalDailyBudget).toInt().coerceIn(0, 100) else 100
    val barColor = if (hasBudget && remPct <= 20) ReetuColors.hudAmber else ReetuColors.hudCyan
    val keyTag = if (poolSummary.keyCount > 1) {
        "KEY #${poolSummary.activeSlot.coerceAtLeast(1)}/${poolSummary.keyCount}"
    } else if (poolSummary.keyCount == 1) {
        "KEY #1"
    } else {
        "NO KEY"
    }
    val quotaText = if (hasBudget) {
        "TOKENS ${formatHudTokens(usedToday)}/${formatHudTokens(poolSummary.totalDailyBudget)} · ${formatHudTokens(remaining)} LEFT ($remPct%) · $keyTag"
    } else {
        "TOKENS ${formatHudTokens(usedToday)} USED · UNLIMITED · $keyTag"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = ReetuColors.hudRowBg.copy(alpha = 0.78f),
        border = BorderStroke(0.6.dp, ReetuColors.hudBorder.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = quotaText,
                    color = ReetuColors.textSecondary,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "REQS ${usageSummary.requestsToday}",
                    color = ReetuColors.textMuted,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val reetUsed = usageSummary.agentToday(AgentId.REET).tokensToday
                val jarvisUsed = usageSummary.agentToday(AgentId.JARVIS).tokensToday
                Text(
                    text = "REET ${formatHudTokens(reetUsed)} USED",
                    color = Color(0xFFFF5CA8),
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "JARVIS ${formatHudTokens(jarvisUsed)} USED",
                    color = Color(0xFF00FF88),
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasBudget) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(ReetuColors.hairline.copy(alpha = 0.45f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((remPct / 100f).coerceIn(0.03f, 1f))
                            .height(2.5.dp)
                            .background(barColor),
                    )
                }
            }
        }
    }
}

private fun formatHudTokens(tokens: Long): String = when {
    tokens >= 1_000_000L -> String.format(Locale.US, "%.2fM", tokens / 1_000_000.0)
    tokens >= 1_000L -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
    else -> tokens.toString()
}

@Composable
private fun AgentIdentitySegmentedPill(
    activeAgent: AgentId,
    compact: Boolean,
    onSwitchAgent: (AgentId) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ReetuColors.hudRowBg,
        border = BorderStroke(0.9.dp, ReetuColors.hudBorder),
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AgentId.entries.forEach { agent ->
                val selected = activeAgent == agent
                Surface(
                    onClick = { onSwitchAgent(agent) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) ReetuColors.hudCyan.copy(alpha = 0.22f) else Color.Transparent,
                    border = if (selected) BorderStroke(0.8.dp, ReetuColors.hudCyan.copy(alpha = 0.85f)) else null,
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (compact) 8.dp else 10.dp,
                            vertical = if (compact) 4.dp else 5.dp,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) ReetuColors.hudGreen else ReetuColors.textMuted.copy(alpha = 0.45f),
                                ),
                        )
                        Text(
                            text = if (compact) agent.shortName else agent.displayName,
                            color = if (selected) ReetuColors.hudCyan else ReetuColors.textSecondary,
                            fontSize = if (compact) 9.sp else 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.7.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentModeSelectorChip(
    mode: AgentMode,
    onSelectMode: (AgentMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(999.dp),
            color = ReetuColors.hudRowBg,
            border = BorderStroke(0.8.dp, ReetuColors.hudBorder),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = mode.shortLabel,
                    color = ReetuColors.hudGreen,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Outlined.ArrowDropDown,
                    contentDescription = "Select agent mode",
                    tint = ReetuColors.hudCyan,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = ReetuColors.surface1,
        ) {
            AgentMode.entries.forEach { candidate ->
                val selected = candidate == mode
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = candidate.label,
                                color = if (selected) ReetuColors.hudCyan else ReetuColors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                            Text(
                                text = candidate.shortLabel,
                                color = ReetuColors.textMuted,
                                fontSize = 10.sp,
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectMode(candidate)
                    },
                )
            }
        }
    }
}

@Composable
private fun LandscapeCockpitBody(
    telemetry: TelemetrySnapshot,
    settings: AppSettings,
    orbState: OrbState,
    rmsLevel: Float,
    actingStepTick: Int,
    modelLabel: String,
    visionStatus: ScreenVisionStatus,
    visionSharingActive: Boolean,
    autoReady: Boolean,
    isAgentBusy: Boolean,
    caption: OrbCaptionState,
    captionActive: Boolean,
    queuedVoice: List<String>,
    gmailState: com.reet.reetu2.email.GmailPanelState,
    notificationState: com.reet.reetu2.notifications.NotificationFeedState,
    notificationAccessGranted: Boolean,
    compactHeight: Boolean,
    onPrimaryOrbOrMicTap: () -> Unit,
    onOpenProviders: () -> Unit,
    onToggleVision: () -> Unit,
    onStopVision: () -> Unit,
    onOpenPermissions: () -> Unit,
    onStopAgent: () -> Unit,
    onClearQueue: () -> Unit,
    onConnectGmail: () -> Unit,
    onRefreshGmail: () -> Unit,
    onOpenEmail: (com.reet.reetu2.email.GmailEmailItem) -> Unit,
    onOpenNotification: (com.reet.reetu2.notifications.LiveNotificationItem) -> Unit,
    onEnableNotificationAccess: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestBtPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // LEFT TELEMETRY COLUMN
        Column(
            modifier = Modifier
                .weight(0.30f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            BatteryPanel(t = telemetry)
            RamUsagePanel(t = telemetry)
            StoragePanel(t = telemetry, onRequestUsageAccess = onRequestUsageAccess)
            NetworkAndTrafficPanel(t = telemetry)
            EmailsAndNotificationsPanel(
                gmailState = gmailState,
                notificationState = notificationState,
                notificationAccessGranted = notificationAccessGranted,
                showPreviews = settings.notificationPreviewVisible,
                feedEnabled = settings.notificationFeedEnabled,
                onConnectGmail = onConnectGmail,
                onRefreshGmail = onRefreshGmail,
                onOpenEmail = onOpenEmail,
                onOpenNotification = onOpenNotification,
                onEnableNotificationAccess = onEnableNotificationAccess,
                onOpenSettings = onOpenSettings,
            )
            Spacer(Modifier.height(4.dp))
        }

        // CENTER COMMAND CORE + ASSISTANT STATUS
        BoxWithConstraints(
            modifier = Modifier
                .weight(0.40f)
                .fillMaxHeight(),
        ) {
            val coreSize = minOf(maxWidth * 0.68f, maxHeight * 0.43f).coerceIn(92.dp, 240.dp)
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                CoreMicroTelemetryStrip(
                    modelLabel = modelLabel,
                    visionStatus = visionStatus,
                    visionSharingActive = visionSharingActive,
                    autoReady = autoReady,
                    isAgentBusy = isAgentBusy,
                    onOpenProviders = onOpenProviders,
                    onToggleVision = onToggleVision,
                    onStopVision = onStopVision,
                    onOpenPermissions = onOpenPermissions,
                    onStopAgent = onStopAgent,
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val activeAgent = AgentConfigPolicy.activeAgent(settings)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        JarvisEnergyCore(
                            state = orbState,
                            orbSize = coreSize,
                            rmsLevel = rmsLevel,
                            actingStepTick = actingStepTick,
                            themeMix = ReetuColors.cyberThemeMix,
                            agentLabel = activeAgent.displayName,
                            onClick = onPrimaryOrbOrMicTap,
                        )
                        Text(
                            text = if (activeAgent == AgentId.JARVIS) "JARVIS AI" else "REET AI",
                            color = ReetuColors.textPrimary,
                            fontSize = if (compactHeight) 14.sp else 17.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 5.sp,
                        )
                        if (!compactHeight) {
                            Text(
                                text = if (activeAgent == AgentId.JARVIS) {
                                    "TACTICAL CORE ONLINE · READY, SIR"
                                } else {
                                    "PERSONAL AI COMPANION · HERE FOR YOU"
                                },
                                color = ReetuColors.textSecondary,
                                fontSize = 9.sp,
                                letterSpacing = 1.6.sp,
                            )
                        }
                    }

                    if (captionActive && !caption.isEmpty) {
                        OrbCaptionCard(
                            caption = caption,
                            active = captionActive,
                            darkJarvisStyle = true,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 4.dp),
                        )
                    }
                }

                if (queuedVoice.isNotEmpty()) {
                    QueuedVoiceBanner(queued = queuedVoice, onClear = onClearQueue)
                }

                AssistantStatusPanel(
                    orbState = orbState,
                    rmsLevel = rmsLevel,
                    caption = caption,
                    compact = compactHeight,
                    onPrimaryMicTap = onPrimaryOrbOrMicTap,
                )
            }
        }

        // RIGHT TELEMETRY COLUMN
        Column(
            modifier = Modifier
                .weight(0.30f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            CpuUsagePanel(t = telemetry)
            DeviceInfoPanel(t = telemetry)
            ConnectivityPanel(t = telemetry, onRequestBtPermission = onRequestBtPermission)
            TimeAndSystemPanel(t = telemetry)
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun PortraitAdaptiveBody(
    telemetry: TelemetrySnapshot,
    settings: AppSettings,
    orbState: OrbState,
    rmsLevel: Float,
    actingStepTick: Int,
    modelLabel: String,
    visionStatus: ScreenVisionStatus,
    visionSharingActive: Boolean,
    autoReady: Boolean,
    isAgentBusy: Boolean,
    caption: OrbCaptionState,
    captionActive: Boolean,
    queuedVoice: List<String>,
    gmailState: com.reet.reetu2.email.GmailPanelState,
    notificationState: com.reet.reetu2.notifications.NotificationFeedState,
    notificationAccessGranted: Boolean,
    onPrimaryOrbOrMicTap: () -> Unit,
    onOpenProviders: () -> Unit,
    onToggleVision: () -> Unit,
    onStopVision: () -> Unit,
    onOpenPermissions: () -> Unit,
    onStopAgent: () -> Unit,
    onClearQueue: () -> Unit,
    onConnectGmail: () -> Unit,
    onRefreshGmail: () -> Unit,
    onOpenEmail: (com.reet.reetu2.email.GmailEmailItem) -> Unit,
    onOpenNotification: (com.reet.reetu2.notifications.LiveNotificationItem) -> Unit,
    onEnableNotificationAccess: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestBtPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val coreSize = minOf(maxWidth * 0.56f, 224.dp).coerceAtLeast(148.dp)
        val twoColumns = maxWidth >= 360.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CoreMicroTelemetryStrip(
                modelLabel = modelLabel,
                visionStatus = visionStatus,
                visionSharingActive = visionSharingActive,
                autoReady = autoReady,
                isAgentBusy = isAgentBusy,
                onOpenProviders = onOpenProviders,
                onToggleVision = onToggleVision,
                onStopVision = onStopVision,
                onOpenPermissions = onOpenPermissions,
                onStopAgent = onStopAgent,
            )

            val activeAgent = AgentConfigPolicy.activeAgent(settings)
            JarvisEnergyCore(
                state = orbState,
                orbSize = coreSize,
                rmsLevel = rmsLevel,
                actingStepTick = actingStepTick,
                themeMix = ReetuColors.cyberThemeMix,
                agentLabel = activeAgent.displayName,
                onClick = onPrimaryOrbOrMicTap,
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (activeAgent == AgentId.JARVIS) "JARVIS AI" else "REET AI",
                    color = ReetuColors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 5.sp,
                )
                Text(
                    text = if (activeAgent == AgentId.JARVIS) {
                        "TACTICAL CORE ONLINE · READY, SIR"
                    } else {
                        "PERSONAL AI COMPANION · HERE FOR YOU"
                    },
                    color = ReetuColors.textSecondary,
                    fontSize = 10.sp,
                    letterSpacing = 1.6.sp,
                )
            }

            if (captionActive && !caption.isEmpty) {
                OrbCaptionCard(
                    caption = caption,
                    active = captionActive,
                    darkJarvisStyle = true,
                )
            }
            if (queuedVoice.isNotEmpty()) {
                QueuedVoiceBanner(queued = queuedVoice, onClear = onClearQueue)
            }

            AssistantStatusPanel(
                orbState = orbState,
                rmsLevel = rmsLevel,
                caption = caption,
                compact = false,
                onPrimaryMicTap = onPrimaryOrbOrMicTap,
            )

            // Quick 4-metric vital bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                QuickVitalCell(
                    label = "BATTERY",
                    value = telemetry.batteryPercent?.let { "$it%" } ?: "N/A",
                    accent = ReetuColors.hudGreen,
                    modifier = Modifier.weight(1f),
                )
                QuickVitalCell(
                    label = "RAM",
                    value = "${telemetry.ramUsedPercent}%",
                    accent = ReetuColors.hudCyan,
                    modifier = Modifier.weight(1f),
                )
                QuickVitalCell(
                    label = "CPU",
                    value = telemetry.cpuUsagePercent?.let { "$it%" } ?: "N/A",
                    accent = ReetuColors.hudGreen,
                    modifier = Modifier.weight(1f),
                )
                QuickVitalCell(
                    label = "NET ↓",
                    value = TelemetryFormatters.formatSpeed(telemetry.downloadBps, telemetry.trafficSupported),
                    accent = ReetuColors.hudCyan,
                    modifier = Modifier.weight(1f),
                )
            }

            EmailsAndNotificationsPanel(
                gmailState = gmailState,
                notificationState = notificationState,
                notificationAccessGranted = notificationAccessGranted,
                showPreviews = settings.notificationPreviewVisible,
                feedEnabled = settings.notificationFeedEnabled,
                onConnectGmail = onConnectGmail,
                onRefreshGmail = onRefreshGmail,
                onOpenEmail = onOpenEmail,
                onOpenNotification = onOpenNotification,
                onEnableNotificationAccess = onEnableNotificationAccess,
                onOpenSettings = onOpenSettings,
            )

            if (twoColumns) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BatteryPanel(t = telemetry, modifier = Modifier.weight(1f))
                    CpuUsagePanel(t = telemetry, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RamUsagePanel(t = telemetry, modifier = Modifier.weight(1f))
                    StoragePanel(t = telemetry, onRequestUsageAccess = onRequestUsageAccess, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NetworkAndTrafficPanel(t = telemetry, modifier = Modifier.weight(1f))
                    ConnectivityPanel(t = telemetry, onRequestBtPermission = onRequestBtPermission, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DeviceInfoPanel(t = telemetry, modifier = Modifier.weight(1f))
                    TimeAndSystemPanel(t = telemetry, modifier = Modifier.weight(1f))
                }
            } else {
                BatteryPanel(t = telemetry)
                CpuUsagePanel(t = telemetry)
                RamUsagePanel(t = telemetry)
                StoragePanel(t = telemetry, onRequestUsageAccess = onRequestUsageAccess)
                NetworkAndTrafficPanel(t = telemetry)
                ConnectivityPanel(t = telemetry, onRequestBtPermission = onRequestBtPermission)
                DeviceInfoPanel(t = telemetry)
                TimeAndSystemPanel(t = telemetry)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun CoreMicroTelemetryStrip(
    modelLabel: String,
    visionStatus: ScreenVisionStatus,
    visionSharingActive: Boolean,
    autoReady: Boolean,
    isAgentBusy: Boolean,
    onOpenProviders: () -> Unit,
    onToggleVision: () -> Unit,
    onStopVision: () -> Unit,
    onOpenPermissions: () -> Unit,
    onStopAgent: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HudMicroChip(
            label = modelLabel.ifBlank { "Auto AI" },
            dotColor = ReetuColors.hudGreen,
            onClick = onOpenProviders,
        )
        val (visLabel, visCol) = when (visionStatus) {
            ScreenVisionStatus.CAPTURING -> "Vision LIVE" to ReetuColors.hudGreen
            ScreenVisionStatus.PAUSED -> "Vision Paused" to ReetuColors.hudAmber
            ScreenVisionStatus.PROTECTED_SCREEN -> "Protected" to ReetuColors.hudAmber
            else -> "Vision" to ReetuColors.textMuted
        }
        HudMicroChip(
            label = visLabel,
            icon = Icons.Outlined.RemoveRedEye,
            dotColor = visCol,
            onClick = onToggleVision,
        )
        if (visionSharingActive) {
            HudMicroChip(
                label = "Stop Share",
                icon = Icons.Outlined.Close,
                dotColor = ReetuColors.danger,
                onClick = onStopVision,
            )
        }
        HudMicroChip(
            label = if (autoReady) "Auto ON" else "Access",
            icon = Icons.Outlined.TouchApp,
            dotColor = if (autoReady) ReetuColors.hudGreen else ReetuColors.hudAmber,
            onClick = onOpenPermissions,
        )
        if (isAgentBusy) {
            HudMicroChip(
                label = "Stop",
                icon = Icons.Outlined.Stop,
                dotColor = ReetuColors.danger,
                onClick = onStopAgent,
            )
        }
    }
}

@Composable
private fun HudMicroChip(
    label: String,
    dotColor: Color,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = ReetuColors.hudCardBg,
        border = BorderStroke(0.7.dp, dotColor.copy(alpha = 0.45f)),
        modifier = Modifier.sizeIn(minHeight = 26.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(icon, null, tint = dotColor, modifier = Modifier.size(11.dp))
            } else {
                Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(dotColor))
            }
            Text(
                text = label,
                color = ReetuColors.textPrimary,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickVitalCell(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = ReetuColors.hudCardBg,
        border = BorderStroke(0.7.dp, ReetuColors.hudBorder),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, color = ReetuColors.textMuted, fontSize = 8.sp, letterSpacing = 0.8.sp)
            Text(
                text = value,
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun QueuedVoiceBanner(
    queued: List<String>,
    onClear: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = ReetuColors.hudCardBg,
        border = BorderStroke(0.8.dp, ReetuColors.hudCyan.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Queued (${queued.size}): ${queued.joinToString(" → ")}",
                color = ReetuColors.hudCyan,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClear, modifier = Modifier.size(22.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = "Clear queue", tint = ReetuColors.textMuted, modifier = Modifier.size(13.dp))
            }
        }
    }
}

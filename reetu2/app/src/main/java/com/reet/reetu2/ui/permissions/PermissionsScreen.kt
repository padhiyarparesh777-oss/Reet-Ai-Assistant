package com.reet.reetu2.ui.permissions

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.phone.ReetDeviceAdminReceiver
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.hud.coreSummary
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vision.ScreenVisionBus
import com.reet.reetu2.vision.ScreenVisionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val type = LocalReetuTypography.current

    var perms by remember { mutableStateOf(PermissionSnapshot()) }
    val visionState by ScreenVisionBus.state.collectAsStateWithLifecycle()
    var showGrantAll by remember { mutableStateOf(false) }
    var showSideloadGuide by remember(perms.accessibilityOn, perms.overlayGranted, perms.batteryUnrestricted) {
        mutableStateOf(!perms.accessibilityOn || !perms.overlayGranted || !perms.batteryUnrestricted)
    }
    var showOptional by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }
    var lastSinglePermission by rememberSaveable { mutableStateOf<String?>(null) }
    var micPermanentlyDenied by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun refreshMicDenialFlag() {
        micPermanentlyDenied = PermissionPrefs.isMicPermanentlyDenied(context)
    }

    fun refresh() {
        scope.launch {
            val (snapshot, micDenied) = withContext(Dispatchers.IO) {
                PermissionHub.snapshot(context) to PermissionPrefs.isMicPermanentlyDenied(context)
            }
            perms = snapshot
            micPermanentlyDenied = micDenied
        }
    }

    LaunchedEffect(context) {
        refresh()
    }

    fun openSafely(label: String, block: () -> Unit) {
        runCatching(block).onFailure { err ->
            banner = "$label screen is unavailable on this device (${err.javaClass.simpleName}). " +
                "Open App Info → permissions/settings manually."
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val singlePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val requested = lastSinglePermission
        lastSinglePermission = null
        val activity = context as? Activity
        val canAskAgain = activity != null &&
            requested != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(activity, requested)
        if (requested == Manifest.permission.RECORD_AUDIO) {
            if (granted) {
                PermissionPrefs.clearMicDenial(context)
            } else {
                PermissionPrefs.markMicDenied(context, canAskAgain)
            }
            refreshMicDenialFlag()
        }
        if (!granted) {
            banner = if (requested == Manifest.permission.RECORD_AUDIO && !canAskAgain) {
                "Microphone permanently denied hai. App Info → Permissions me jakar Allow karein."
            } else {
                "Permission denied. App Info → Permissions me jakar allow kar sakte hain."
            }
        }
        refresh()
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        if (results.containsKey(Manifest.permission.RECORD_AUDIO)) {
            val micGranted = results[Manifest.permission.RECORD_AUDIO] == true
            if (micGranted) {
                PermissionPrefs.clearMicDenial(context)
            } else {
                val activity = context as? Activity
                val canAskAgain = activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
                PermissionPrefs.markMicDenied(context, canAskAgain)
            }
            refreshMicDenialFlag()
        }
        val denied = results.filterValues { !it }.keys
        if (denied.isNotEmpty()) {
            val micPermanent = Manifest.permission.RECORD_AUDIO in denied &&
                PermissionPrefs.isMicPermanentlyDenied(context)
            banner = if (micPermanent) {
                "Microphone permission permanently denied hai — App Info → Permissions se Allow karein."
            } else {
                "${denied.size} permission(s) denied. App Info → Permissions me jakar allow kar sakte hain."
            }
        }
        refresh()
    }

    val adminLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        refresh()
    }

    val assistantRoleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        refresh()
    }

    fun launchDefaultAssistantPicker() {
        val roleIntent = PermissionHub.createDefaultAssistantIntent(context)
        if (roleIntent != null) {
            runCatching { assistantRoleLauncher.launch(roleIntent) }
                .onFailure {
                    openSafely("Default Assistant") { PermissionHub.openAssistantSettings(context) }
                }
        } else {
            openSafely("Default Assistant") { PermissionHub.openAssistantSettings(context) }
        }
    }

    fun launchSinglePermission(permission: String) {
        if (permission == Manifest.permission.RECORD_AUDIO) {
            PermissionPrefs.markMicAsked(context)
        }
        lastSinglePermission = permission
        runCatching { singlePermLauncher.launch(permission) }
            .onFailure { banner = "Permission prompt unavailable. Open App Info → Permissions and allow manually." }
    }

    fun launchDeviceAdmin() {
        runCatching {
            adminLauncher.launch(ReetDeviceAdminReceiver.requestActivationIntent(context))
        }.onFailure {
            banner = "Device Admin screen is blocked on this device (EMI/Device Owner restriction). " +
                "Use App Info or system Device Admin settings manually."
        }
    }

    fun requestCoreRuntimeBatch() {
        val missing = buildList {
            if (!perms.micGranted) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !perms.notificationsGranted) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (missing.isNotEmpty()) {
            if (Manifest.permission.RECORD_AUDIO in missing) {
                PermissionPrefs.markMicAsked(context)
            }
            runCatching { multiPermLauncher.launch(missing.toTypedArray()) }
                .onFailure { banner = "Runtime permission prompt unavailable. Open App Info → Permissions manually." }
        } else {
            banner = "Core microphone and notification permissions are already granted."
        }
    }

    fun requestOptionalRuntimeBatch() {
        val missing = buildList {
            if (!perms.cameraGranted) add(Manifest.permission.CAMERA)
            if (!perms.contactsGranted) add(Manifest.permission.READ_CONTACTS)
            if (!perms.contactsWriteGranted) add(Manifest.permission.WRITE_CONTACTS)
            if (!perms.calendarGranted) add(Manifest.permission.READ_CALENDAR)
            if (!perms.calendarWriteGranted) add(Manifest.permission.WRITE_CALENDAR)
            if (!perms.callPhoneGranted) add(Manifest.permission.CALL_PHONE)
            if (!perms.bluetoothGranted) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (!perms.locationGranted) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        if (missing.isNotEmpty()) {
            PermissionPrefs.markOptionalRuntimeAsked(context)
            runCatching { multiPermLauncher.launch(missing.toTypedArray()) }
                .onFailure { banner = "Optional permission prompt unavailable. Open App Info → Permissions manually." }
        } else {
            banner = "All optional runtime permissions are already granted."
        }
    }

    val summary = perms.coreSummary()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ReetuSpacing.maxContentWidth),
        ) {
            TopBar(title = "Permissions", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
            ) {
                banner?.let { msg ->
                    InlineBanner(
                        message = msg,
                        tone = StatusTone.WARNING,
                        actionLabel = "App Info",
                        onAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                        onDismiss = { banner = null },
                    )
                }

                Surface(
                    shape = RoundedCornerShape(ReetuRadius.md),
                    color = ReetuColors.surface1,
                    border = BorderStroke(1.dp, ReetuColors.hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(ReetuSpacing.md)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${summary.readyCount} of ${summary.totalCount} core ready",
                                    style = type.body.copy(color = ReetuColors.textPrimary),
                                )
                                Text(
                                    text = "${perms.grantedCount} of ${perms.totalCount} total permissions on",
                                    style = type.meta,
                                    color = ReetuColors.textSecondary,
                                )
                            }
                            if (summary.readyCount < summary.totalCount) {
                                Button(
                                    onClick = { showGrantAll = true },
                                    shape = RoundedCornerShape(ReetuRadius.sm),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ReetuColors.accent,
                                        contentColor = ReetuColors.accentInk,
                                    ),
                                    modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                                ) {
                                    Text("Grant all", style = type.label, color = ReetuColors.accentInk)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { summary.readyCount.toFloat() / summary.totalCount.toFloat() },
                            color = ReetuColors.accent,
                            trackColor = ReetuColors.surface3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                        )
                    }
                }

                SideloadOnboardingCard(
                    expanded = showSideloadGuide,
                    needsAttention = !perms.accessibilityOn || !perms.overlayGranted || !perms.batteryUnrestricted,
                    onToggle = { showSideloadGuide = !showSideloadGuide },
                    onOpenAppInfo = {
                        openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                    },
                    onOpenAccessibility = {
                        openSafely("Accessibility") { PermissionHub.openAccessibilitySettings(context) }
                    },
                    onOpenBattery = {
                        openSafely("Battery optimization") { PermissionHub.openBatteryOptimizationSettings(context) }
                    },
                    onOpenOverlay = {
                        openSafely("Display over other apps") { PermissionHub.openOverlaySettings(context) }
                    },
                )

                SectionHeader("P0 Essentials")
                PermissionSectionCard {
                    val liveA11yCaps = buildString {
                        if (perms.accessibilityOn) {
                            append("Connected: UI Tree + Gestures")
                            if (com.reet.reetu2.phone.ReetAccessibilityService.hasImeInputAccess()) {
                                append(" + API 33 IME")
                            }
                            append(" + On-Demand Screenshot + Visual Cursor. ")
                        } else {
                            append("REQUIRED for Reet & Jarvis to open screens, tap buttons, type text, scroll, or take screenshots. ")
                        }
                        append("Restricted setting (Android 13+): Agar toggle grey ho, pehle App Info → ⋮ → Allow restricted settings karein. Phir Settings → Accessibility → Downloaded apps → Reetu2.0 → ON.")
                    }
                    PermissionRow(
                        title = "Accessibility Service",
                        purpose = "Screen padhna, tap, scroll, IME typing aur screenshot control ke liye.",
                        hint = liveA11yCaps,
                        secondaryActionLabel = "Open App Info",
                        onSecondaryAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                        granted = perms.accessibilityOn,
                        icon = Icons.Outlined.TouchApp,
                        actionLabel = if (perms.accessibilityOn) "Check" else "Enable",
                        onAction = {
                            openSafely("Accessibility") { PermissionHub.openAccessibilitySettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Display over other apps",
                        purpose = "Floating Reetu orb ko dusre apps ke upar dikhane ke liye.",
                        hint = "Display over other apps → Reetu2.0 → ON. ColorOS/Realme: Settings → Apps → Reetu2.0 → Battery me Allow background activity / Allow auto-launch ON karein aur 'Display pop-up windows while running in background' allow karein (warna orb tap par app background se nahi khulega).",
                        granted = perms.overlayGranted,
                        icon = Icons.Outlined.Layers,
                        actionLabel = "Allow",
                        onAction = {
                            openSafely("Display over other apps") { PermissionHub.openOverlaySettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Microphone",
                        purpose = "Voice commands aur speech recognition sunne ke liye.",
                        hint = if (micPermanentlyDenied && !perms.micGranted) {
                            "Microphone permanently denied hai — Android prompt dobara nahi aayega. App Info → Permissions → Microphone se Allow karein."
                        } else {
                            null
                        },
                        granted = perms.micGranted,
                        icon = Icons.Outlined.Mic,
                        actionLabel = if (micPermanentlyDenied && !perms.micGranted) "App Info" else "Allow",
                        onAction = {
                            if (micPermanentlyDenied && !perms.micGranted) {
                                openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                            } else {
                                launchSinglePermission(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Default Digital Assistant (REET / JARVIS)",
                        purpose = "Power/Home assist gesture par turant REET/JARVIS voice start karne ke liye.",
                        hint = "Set REET / JARVIS AI as default Digital assistant app. Agar prompt na khule to System Settings → Default apps → Digital assistant app → REET / JARVIS AI select karein.",
                        secondaryActionLabel = "System Settings",
                        onSecondaryAction = {
                            openSafely("Default Assistant") { PermissionHub.openAssistantSettings(context) }
                        },
                        granted = perms.defaultAssistantGranted,
                        icon = Icons.Outlined.Mic,
                        actionLabel = "Set Default",
                        grantedActionLabel = "Change",
                        onAction = { launchDefaultAssistantPicker() },
                        onGrantedAction = {
                            openSafely("Default Assistant") { PermissionHub.openAssistantSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Notifications",
                        purpose = "Active voice orb status aur background replies dikhane ke liye.",
                        granted = perms.notificationsGranted,
                        icon = Icons.Outlined.Notifications,
                        actionLabel = "Allow",
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                launchSinglePermission(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                            }
                        },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                }

                SectionHeader("Live Screen Vision (MediaProjection)")
                PermissionSectionCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RemoveRedEye,
                                contentDescription = null,
                                tint = if (visionState.status == ScreenVisionStatus.CAPTURING) {
                                    ReetuColors.energyGold
                                } else {
                                    ReetuColors.textSecondary
                                },
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Screen sharing & multimodal vision",
                                    style = type.body,
                                    color = ReetuColors.textPrimary,
                                )
                                Text(
                                    text = when (visionState.status) {
                                        ScreenVisionStatus.CAPTURING ->
                                            "LIVE · Frames: ${visionState.framesCaptured} · Deduplicated: ${visionState.framesSkippedDuplicate}"
                                        ScreenVisionStatus.PAUSED ->
                                            "Paused · MediaProjection is held ready until you Resume or Stop."
                                        ScreenVisionStatus.PROTECTED_SCREEN ->
                                            visionState.protectedReason.ifBlank {
                                                "Protected/password/OTP screen detected — frames paused automatically."
                                            }
                                        ScreenVisionStatus.REQUESTING_PERMISSION ->
                                            "Waiting for Android system screen capture approval…"
                                        ScreenVisionStatus.ERROR ->
                                            visionState.lastError.ifBlank { "Screen sharing failed." }
                                        ScreenVisionStatus.STOPPED ->
                                            "Per-session Android consent required. Reet never captures your screen unless you start sharing here or via the orb."
                                    },
                                    style = type.meta,
                                    color = ReetuColors.textSecondary,
                                )
                            }
                            val (pillText, pillTone) = when (visionState.status) {
                                ScreenVisionStatus.CAPTURING -> "LIVE" to StatusTone.ACCENT
                                ScreenVisionStatus.PAUSED -> "PAUSED" to StatusTone.WARNING
                                ScreenVisionStatus.PROTECTED_SCREEN -> "PROTECTED" to StatusTone.WARNING
                                ScreenVisionStatus.REQUESTING_PERMISSION -> "CONSENT" to StatusTone.NEUTRAL
                                ScreenVisionStatus.ERROR -> "ERROR" to StatusTone.DANGER
                                ScreenVisionStatus.STOPPED -> "OFF" to StatusTone.NEUTRAL
                            }
                            StatusPill(pillText, tone = pillTone)
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            when (visionState.status) {
                                ScreenVisionStatus.STOPPED, ScreenVisionStatus.ERROR -> {
                                    Button(
                                        onClick = { ScreenVisionBus.requestStart(context) },
                                        shape = RoundedCornerShape(ReetuRadius.sm),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ReetuColors.accent,
                                            contentColor = ReetuColors.accentInk,
                                        ),
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Start Screen Vision", style = type.label)
                                    }
                                }
                                ScreenVisionStatus.CAPTURING, ScreenVisionStatus.PROTECTED_SCREEN -> {
                                    OutlinedButton(
                                        onClick = { ScreenVisionBus.requestPause(context) },
                                        shape = RoundedCornerShape(ReetuRadius.sm),
                                    ) {
                                        Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Pause", style = type.label, color = ReetuColors.textPrimary)
                                    }
                                    OutlinedButton(
                                        onClick = { ScreenVisionBus.requestStop(context) },
                                        shape = RoundedCornerShape(ReetuRadius.sm),
                                    ) {
                                        Icon(Icons.Outlined.Stop, contentDescription = null, tint = ReetuColors.danger, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stop Sharing", style = type.label, color = ReetuColors.danger)
                                    }
                                }
                                ScreenVisionStatus.PAUSED -> {
                                    Button(
                                        onClick = { ScreenVisionBus.requestResume(context) },
                                        shape = RoundedCornerShape(ReetuRadius.sm),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ReetuColors.accent,
                                            contentColor = ReetuColors.accentInk,
                                        ),
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Resume", style = type.label)
                                    }
                                    OutlinedButton(
                                        onClick = { ScreenVisionBus.requestStop(context) },
                                        shape = RoundedCornerShape(ReetuRadius.sm),
                                    ) {
                                        Icon(Icons.Outlined.Stop, contentDescription = null, tint = ReetuColors.danger, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stop Sharing", style = type.label, color = ReetuColors.danger)
                                    }
                                }
                                ScreenVisionStatus.REQUESTING_PERMISSION -> {
                                    Text(
                                        text = "Waiting for system consent…",
                                        style = type.meta,
                                        color = ReetuColors.textSecondary,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                SectionHeader("System access")
                PermissionSectionCard {
                    PermissionRow(
                        title = "Modify system settings",
                        purpose = "Brightness, rotation aur screen timeout seedha change karne ke liye.",
                        granted = perms.writeSettingsGranted,
                        icon = Icons.Outlined.Tune,
                        actionLabel = "Allow",
                        onAction = {
                            openSafely("Modify system settings") { PermissionHub.openWriteSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Do Not Disturb access",
                        purpose = "DND aur silent mode ON/OFF karne ke liye.",
                        granted = perms.dndAccessGranted,
                        icon = Icons.Outlined.Notifications,
                        actionLabel = "Allow",
                        onAction = {
                            openSafely("Do Not Disturb access") { PermissionHub.openDndSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Battery unrestricted",
                        purpose = "ColorOS background me voice aur floating orb band na kare.",
                        hint = "ColorOS/Realme: App Info → Battery usage me Allow auto-launch, Allow background activity, aur Allow background pop-up/Display pop-up windows while running in background ON karein; Battery → Unrestricted ON karein aur Recents me Reetu Lock karein.",
                        secondaryActionLabel = "Open App Info",
                        onSecondaryAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                        granted = perms.batteryUnrestricted,
                        icon = Icons.Outlined.BatteryFull,
                        actionLabel = "Allow",
                        onAction = {
                            openSafely("Battery optimization") { PermissionHub.openBatteryOptimizationSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Device Administrator",
                        purpose = "Instant lock screen command ke liye.",
                        granted = perms.deviceAdminOn,
                        icon = Icons.Outlined.AdminPanelSettings,
                        actionLabel = "Enable",
                        onAction = { launchDeviceAdmin() },
                        grantedActionLabel = "Deactivate Admin",
                        onGrantedAction = {
                            runCatching { ReetDeviceAdminReceiver.deactivate(context) }
                                .onFailure { banner = "Could not deactivate Device Admin. Remove it from system Device Admin settings." }
                            refresh()
                        },
                    )
                }

                SectionHeader("Runtime")
                PermissionSectionCard {
                    PermissionRow(
                        title = "Camera",
                        purpose = "Torch/flashlight aur photo attach karne ke liye.",
                        granted = perms.cameraGranted,
                        icon = Icons.Outlined.PhotoCamera,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = { launchSinglePermission(Manifest.permission.CAMERA) },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Contacts",
                        purpose = "Naam se call, WhatsApp chat ya email kholne ke liye.",
                        granted = perms.contactsGranted,
                        icon = Icons.Outlined.Contacts,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = { launchSinglePermission(Manifest.permission.READ_CONTACTS) },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Contacts editing",
                        purpose = "Naya contact seedha phone me save karne ke liye.",
                        granted = perms.contactsWriteGranted,
                        icon = Icons.Outlined.Contacts,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = { launchSinglePermission(Manifest.permission.WRITE_CONTACTS) },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Calendar",
                        purpose = "Events direct save aur upcoming schedule padhne ke liye.",
                        granted = perms.calendarGranted && perms.calendarWriteGranted,
                        icon = Icons.Outlined.CalendarMonth,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = {
                            runCatching {
                                multiPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.READ_CALENDAR,
                                        Manifest.permission.WRITE_CALENDAR,
                                    ),
                                )
                            }.onFailure { banner = "Calendar permission prompt unavailable. Open App Info → Permissions." }
                        },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Call phone",
                        purpose = "Confirm ke baad seedha phone call lagane ke liye.",
                        granted = perms.callPhoneGranted,
                        icon = Icons.Outlined.Call,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = { launchSinglePermission(Manifest.permission.CALL_PHONE) },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Location",
                        purpose = "Local context-aware tools ke liye.",
                        granted = perms.locationGranted,
                        icon = Icons.Outlined.LocationOn,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = {
                            runCatching {
                                multiPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ),
                                )
                            }.onFailure { banner = "Location permission prompt unavailable. Open App Info → Permissions." }
                        },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Bluetooth",
                        purpose = "Headset aur Bluetooth audio devices ke liye.",
                        granted = perms.bluetoothGranted,
                        icon = Icons.Outlined.Bluetooth,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = { launchSinglePermission(Manifest.permission.BLUETOOTH_CONNECT) },
                        onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sizeIn(minHeight = ReetuSpacing.minTouchTarget)
                        .clip(RoundedCornerShape(ReetuRadius.sm))
                        .clickable { showOptional = !showOptional }
                        .padding(vertical = ReetuSpacing.xs, horizontal = ReetuSpacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "OPTIONAL",
                        style = type.section,
                        color = ReetuColors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = if (showOptional) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showOptional) "Hide optional permissions" else "Show optional permissions",
                        tint = ReetuColors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                AnimatedVisibility(visible = showOptional) {
                    PermissionSectionCard {
                        PermissionRow(
                            title = "Usage access",
                            purpose = "Foreground app samajhne ke liye (optional).",
                            granted = perms.usageStatsGranted,
                            icon = Icons.Outlined.History,
                            actionLabel = "Open",
                            isEssential = false,
                            onAction = {
                                openSafely("Usage access") { PermissionHub.openUsageAccessSettings(context) }
                            },
                        )
                        PermissionRowDivider()
                        PermissionRow(
                            title = "All files access",
                            purpose = "Device files aur PDF exports ke liye (optional).",
                            granted = perms.allFilesGranted,
                            icon = Icons.Outlined.FolderOpen,
                            actionLabel = "Open",
                            isEssential = false,
                            onAction = {
                                openSafely("All files access") { PermissionHub.openAllFilesSettings(context) }
                            },
                        )
                        PermissionRowDivider()
                        PermissionRow(
                            title = "Media (Images & Audio)",
                            purpose = "Chat me photos aur audio attach karne ke liye.",
                            granted = perms.mediaGranted,
                            icon = Icons.Outlined.FolderOpen,
                            actionLabel = "Allow",
                            isEssential = false,
                            onAction = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    runCatching {
                                        multiPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.READ_MEDIA_IMAGES,
                                                Manifest.permission.READ_MEDIA_AUDIO,
                                            ),
                                        )
                                    }.onFailure { banner = "Media permission prompt unavailable. Open App Info → Permissions." }
                                } else {
                                    openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                                }
                            },
                            onGrantedAction = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                        )
                        PermissionRowDivider()
                        PermissionRow(
                            title = "Notifications & Media access",
                            purpose = "NotificationListenerService — real-time WhatsApp, Gmail, Instagram, Telegram updates aur active music session controls ke liye.",
                            granted = perms.notificationListenerGranted,
                            icon = Icons.Outlined.Notifications,
                            actionLabel = "Open",
                            isEssential = false,
                            onAction = {
                                openSafely("Notification access") { PermissionHub.openNotificationListenerSettings(context) }
                            },
                        )
                        PermissionRowDivider()
                        PermissionRow(
                            title = "Keyboard (${perms.activeInputMethodLabel})",
                            purpose = "Input methods aur Gboard typing settings.",
                            granted = perms.activeInputMethodLabel.isNotBlank(),
                            icon = Icons.Outlined.Keyboard,
                            actionLabel = "Open",
                            isEssential = false,
                            onAction = {
                                openSafely("Keyboard settings") { PermissionHub.openKeyboardSettings(context) }
                            },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TextButton(
                        onClick = {
                            openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
                        },
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Text(
                            text = "Open Android App Info",
                            style = type.label,
                            color = ReetuColors.textSecondary,
                        )
                    }
                }

                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }

    if (showGrantAll) {
        GrantAllSheet(
            snapshot = perms,
            onRequestCoreRuntime = { requestCoreRuntimeBatch() },
            onRequestOptionalRuntime = { requestOptionalRuntimeBatch() },
            onOpenAppInfo = {
                openSafely("App Info") { PermissionHub.openAppDetailsSettings(context) }
            },
            onOpenAccessibility = {
                openSafely("Accessibility") { PermissionHub.openAccessibilitySettings(context) }
            },
            onOpenOverlay = {
                openSafely("Display over other apps") { PermissionHub.openOverlaySettings(context) }
            },
            onOpenBattery = {
                openSafely("Battery optimization") { PermissionHub.openBatteryOptimizationSettings(context) }
            },
            onOpenWriteSettings = {
                openSafely("Modify system settings") { PermissionHub.openWriteSettings(context) }
            },
            onOpenDnd = {
                openSafely("Do Not Disturb access") { PermissionHub.openDndSettings(context) }
            },
            onRequestDeviceAdmin = { launchDeviceAdmin() },
            statusMessage = banner,
            onDismissStatus = { banner = null },
            onDismiss = { showGrantAll = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SideloadOnboardingCard(
    expanded: Boolean,
    needsAttention: Boolean,
    onToggle: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenOverlay: () -> Unit,
) {
    val type = LocalReetuTypography.current
    Surface(
        shape = RoundedCornerShape(ReetuRadius.md),
        color = ReetuColors.surface1,
        border = BorderStroke(
            width = 1.dp,
            color = if (needsAttention) ReetuColors.warning.copy(alpha = 0.45f) else ReetuColors.hairline,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .sizeIn(minHeight = ReetuSpacing.minTouchTarget)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = ReetuSpacing.md, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (needsAttention) ReetuColors.warning else ReetuColors.success),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sideload setup · Zaroori steps (Realme / ColorOS)",
                        style = type.body.copy(color = ReetuColors.textPrimary),
                    )
                    Text(
                        text = if (expanded) {
                            "Restricted settings unlock, Accessibility, Battery & Overlay"
                        } else {
                            "Tap to view ColorOS / Android 13+ sideload steps"
                        },
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse sideload setup" else "Expand sideload setup",
                    tint = ReetuColors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = ReetuSpacing.md, end = ReetuSpacing.md, bottom = ReetuSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)

                    OnboardingStepBlock(
                        title = "1. Restricted settings (Android 13+)",
                        detail = "Agar Accessibility toggle greyed / 'Restricted setting' dikhe: App Info → ⋮ (top-right) → Allow restricted settings karein, phir wapas aayein.",
                        buttonLabel = "Open App Info",
                        onClick = onOpenAppInfo,
                    )

                    OnboardingStepBlock(
                        title = "2. Accessibility ON karein",
                        detail = "Settings → Accessibility → Downloaded apps → Reetu2.0 → ON.",
                        buttonLabel = "Open Accessibility",
                        onClick = onOpenAccessibility,
                    )

                    OnboardingStepBlock(
                        title = "3. ColorOS reliability (background kill rokein)",
                        detail = "App Info → Battery usage: Allow auto-launch ON, Allow background activity ON, Battery → Unrestricted ON karein, aur Recents me Reetu card Lock (padlock) karein.",
                        buttonLabel = "Open App Info",
                        onClick = onOpenAppInfo,
                        secondaryLabel = "Battery settings",
                        onSecondaryClick = onOpenBattery,
                    )

                    OnboardingStepBlock(
                        title = "4. Floating orb overlay",
                        detail = "Display over other apps → Reetu2.0 → ON.",
                        buttonLabel = "Open Overlay",
                        onClick = onOpenOverlay,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingStepBlock(
    title: String,
    detail: String,
    buttonLabel: String,
    onClick: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
) {
    val type = LocalReetuTypography.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = type.label.copy(color = ReetuColors.textPrimary),
        )
        Text(
            text = detail,
            style = type.bodySmall,
            color = ReetuColors.textSecondary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(ReetuSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(ReetuSpacing.xs),
        ) {
            OutlinedButton(
                onClick = onClick,
                shape = RoundedCornerShape(ReetuRadius.sm),
                border = BorderStroke(1.dp, ReetuColors.accent.copy(alpha = 0.55f)),
                modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
            ) {
                Text(text = buttonLabel, style = type.label, color = ReetuColors.accent)
            }
            if (!secondaryLabel.isNullOrBlank() && onSecondaryClick != null) {
                OutlinedButton(
                    onClick = onSecondaryClick,
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    border = BorderStroke(1.dp, ReetuColors.hairline),
                    modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                ) {
                    Text(text = secondaryLabel, style = type.label, color = ReetuColors.textPrimary)
                }
            }
        }
    }
}

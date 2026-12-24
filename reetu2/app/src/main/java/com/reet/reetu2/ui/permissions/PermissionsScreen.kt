package com.reet.reetu2.ui.permissions

import android.Manifest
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
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Security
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.ReetDeviceAdminReceiver
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.hud.coreSummary
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val type = LocalReetuTypography.current

    var perms by remember { mutableStateOf(PermissionHub.snapshot(context)) }
    var showGrantAll by remember { mutableStateOf(false) }
    var showSideloadGuide by remember(perms.accessibilityOn, perms.overlayGranted, perms.batteryUnrestricted) {
        mutableStateOf(!perms.accessibilityOn || !perms.overlayGranted || !perms.batteryUnrestricted)
    }
    var showOptional by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        perms = PermissionHub.snapshot(context)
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
        refresh()
        if (!granted) {
            banner = "Permission denied. App Info → Permissions me jakar allow kar sakte hain."
        }
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refresh()
    }

    val adminLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        refresh()
    }

    fun requestMissingRuntimeBatch() {
        val missing = buildList {
            if (!perms.micGranted) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !perms.notificationsGranted) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (!perms.cameraGranted) add(Manifest.permission.CAMERA)
            if (!perms.contactsGranted) add(Manifest.permission.READ_CONTACTS)
            if (!perms.callPhoneGranted) add(Manifest.permission.CALL_PHONE)
            if (!perms.bluetoothGranted) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (!perms.locationGranted) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        if (missing.isNotEmpty()) {
            multiPermLauncher.launch(missing.toTypedArray())
        } else {
            banner = "All runtime permissions are already granted."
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
                        onAction = { PermissionHub.openAppDetailsSettings(context) },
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
                                    modifier = Modifier.sizeIn(minHeight = 40.dp),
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
                    onOpenAppInfo = { PermissionHub.openAppDetailsSettings(context) },
                    onOpenAccessibility = { PermissionHub.openAccessibilitySettings(context) },
                    onOpenBattery = { PermissionHub.openBatteryOptimizationSettings(context) },
                    onOpenOverlay = { PermissionHub.openOverlaySettings(context) },
                )

                SectionHeader("P0 Essentials")
                PermissionSectionCard {
                    PermissionRow(
                        title = "Accessibility Service",
                        purpose = "Screen padhna, tap, scroll aur text type karne ke liye.",
                        hint = "Restricted setting (Android 13+): Agar toggle grey ho, pehle App Info → ⋮ → Allow restricted settings karein. Phir Settings → Accessibility → Downloaded apps → Reetu2.0 → ON (aur ColorOS Recents me Lock karein).",
                        secondaryActionLabel = "Open App Info",
                        onSecondaryAction = { PermissionHub.openAppDetailsSettings(context) },
                        granted = perms.accessibilityOn,
                        icon = Icons.Outlined.TouchApp,
                        actionLabel = "Open",
                        onAction = { PermissionHub.openAccessibilitySettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Display over other apps",
                        purpose = "Floating Reetu orb ko dusre apps ke upar dikhane ke liye.",
                        hint = "Display over other apps → Reetu2.0 → ON.",
                        granted = perms.overlayGranted,
                        icon = Icons.Outlined.Layers,
                        actionLabel = "Allow",
                        onAction = { PermissionHub.openOverlaySettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Microphone",
                        purpose = "Voice commands aur speech recognition sunne ke liye.",
                        granted = perms.micGranted,
                        icon = Icons.Outlined.Mic,
                        actionLabel = "Allow",
                        onAction = { singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onGrantedAction = { PermissionHub.openAppDetailsSettings(context) },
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
                                singlePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                PermissionHub.openAppDetailsSettings(context)
                            }
                        },
                        onGrantedAction = { PermissionHub.openAppDetailsSettings(context) },
                    )
                }

                SectionHeader("System access")
                PermissionSectionCard {
                    PermissionRow(
                        title = "Modify system settings",
                        purpose = "Brightness, rotation aur screen timeout seedha change karne ke liye.",
                        granted = perms.writeSettingsGranted,
                        icon = Icons.Outlined.Tune,
                        actionLabel = "Allow",
                        onAction = { PermissionHub.openWriteSettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Do Not Disturb access",
                        purpose = "DND aur silent mode ON/OFF karne ke liye.",
                        granted = perms.dndAccessGranted,
                        icon = Icons.Outlined.Notifications,
                        actionLabel = "Allow",
                        onAction = { PermissionHub.openDndSettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Battery unrestricted",
                        purpose = "ColorOS background me voice aur floating orb band na kare.",
                        hint = "ColorOS: App Info → Battery usage me Allow auto-launch, Allow background activity, Battery → Unrestricted ON karein, aur Recents me Reetu Lock karein.",
                        secondaryActionLabel = "Open App Info",
                        onSecondaryAction = { PermissionHub.openAppDetailsSettings(context) },
                        granted = perms.batteryUnrestricted,
                        icon = Icons.Outlined.BatteryFull,
                        actionLabel = "Allow",
                        onAction = { PermissionHub.openBatteryOptimizationSettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Device Administrator",
                        purpose = "Instant lock screen command ke liye.",
                        granted = perms.deviceAdminOn,
                        icon = Icons.Outlined.AdminPanelSettings,
                        actionLabel = "Enable",
                        onAction = {
                            adminLauncher.launch(ReetDeviceAdminReceiver.requestActivationIntent(context))
                        },
                        grantedActionLabel = "Deactivate Admin",
                        onGrantedAction = {
                            ReetDeviceAdminReceiver.deactivate(context)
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
                        onAction = { singlePermLauncher.launch(Manifest.permission.CAMERA) },
                        onGrantedAction = { PermissionHub.openAppDetailsSettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Contacts",
                        purpose = "Naam se call ya WhatsApp chat kholne ke liye.",
                        granted = perms.contactsGranted,
                        icon = Icons.Outlined.Contacts,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = { singlePermLauncher.launch(Manifest.permission.READ_CONTACTS) },
                        onGrantedAction = { PermissionHub.openAppDetailsSettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Call phone",
                        purpose = "Confirm ke baad seedha phone call lagane ke liye.",
                        granted = perms.callPhoneGranted,
                        icon = Icons.Outlined.Call,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = { singlePermLauncher.launch(Manifest.permission.CALL_PHONE) },
                        onGrantedAction = { PermissionHub.openAppDetailsSettings(context) },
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
                            multiPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        },
                        onGrantedAction = { PermissionHub.openAppDetailsSettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Bluetooth",
                        purpose = "Headset aur Bluetooth audio devices ke liye.",
                        granted = perms.bluetoothGranted,
                        icon = Icons.Outlined.Bluetooth,
                        actionLabel = "Allow",
                        isEssential = false,
                        onAction = { singlePermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                        onGrantedAction = { PermissionHub.openAppDetailsSettings(context) },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                        tint = ReetuColors.textMuted,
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
                            onAction = { PermissionHub.openUsageAccessSettings(context) },
                        )
                        PermissionRowDivider()
                        PermissionRow(
                            title = "All files access",
                            purpose = "Device files aur PDF exports ke liye (optional).",
                            granted = perms.allFilesGranted,
                            icon = Icons.Outlined.FolderOpen,
                            actionLabel = "Open",
                            isEssential = false,
                            onAction = { PermissionHub.openAllFilesSettings(context) },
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
                                    multiPermLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_MEDIA_IMAGES,
                                            Manifest.permission.READ_MEDIA_AUDIO,
                                        ),
                                    )
                                } else {
                                    PermissionHub.openAppDetailsSettings(context)
                                }
                            },
                            onGrantedAction = { PermissionHub.openAppDetailsSettings(context) },
                        )
                        PermissionRowDivider()
                        PermissionRow(
                            title = "Notification listener",
                            purpose = "Future notification reading ke liye system access.",
                            granted = false,
                            icon = Icons.Outlined.Security,
                            actionLabel = "Open",
                            isEssential = false,
                            onAction = { PermissionHub.openNotificationListenerSettings(context) },
                        )
                        PermissionRowDivider()
                        PermissionRow(
                            title = "Keyboard (${perms.activeInputMethodLabel})",
                            purpose = "Input methods aur Gboard typing settings.",
                            granted = perms.accessibilityOn,
                            icon = Icons.Outlined.Keyboard,
                            actionLabel = "Open",
                            isEssential = false,
                            onAction = { PermissionHub.openKeyboardSettings(context) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TextButton(
                        onClick = { PermissionHub.openAppDetailsSettings(context) },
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
            onRequestRuntimeBatch = { requestMissingRuntimeBatch() },
            onOpenAppInfo = { PermissionHub.openAppDetailsSettings(context) },
            onOpenAccessibility = { PermissionHub.openAccessibilitySettings(context) },
            onOpenOverlay = { PermissionHub.openOverlaySettings(context) },
            onOpenBattery = { PermissionHub.openBatteryOptimizationSettings(context) },
            onOpenWriteSettings = { PermissionHub.openWriteSettings(context) },
            onOpenDnd = { PermissionHub.openDndSettings(context) },
            onRequestDeviceAdmin = {
                adminLauncher.launch(ReetDeviceAdminReceiver.requestActivationIntent(context))
            },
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
                        detail = "Allow auto-launch, Allow background activity, Battery → Unrestricted ON karein, aur Recents me Reetu card Lock (padlock) karein.",
                        buttonLabel = "Battery settings",
                        onClick = onOpenBattery,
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

@Composable
private fun OnboardingStepBlock(
    title: String,
    detail: String,
    buttonLabel: String,
    onClick: () -> Unit,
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
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(ReetuRadius.sm),
            border = BorderStroke(1.dp, ReetuColors.accent.copy(alpha = 0.55f)),
            modifier = Modifier.sizeIn(minHeight = 38.dp),
        ) {
            Text(text = buttonLabel, style = type.label, color = ReetuColors.accent)
        }
    }
}

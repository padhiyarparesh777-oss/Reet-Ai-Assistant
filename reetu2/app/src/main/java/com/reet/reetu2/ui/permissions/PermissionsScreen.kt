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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
            banner = "Permission denied. You can also allow it from App Info if Android stopped prompting."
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

                SectionHeader("P0 Essentials")
                PermissionSectionCard {
                    PermissionRow(
                        title = "Accessibility Service",
                        purpose = "Screen padhna, tap, scroll aur text type karne ke liye.",
                        hint = "Settings me 'Reetu2.0 Phone Assistant' choose karke ON karein.",
                        granted = perms.accessibilityOn,
                        icon = Icons.Outlined.TouchApp,
                        actionLabel = "Open",
                        onAction = { PermissionHub.openAccessibilitySettings(context) },
                    )
                    PermissionRowDivider()
                    PermissionRow(
                        title = "Display over other apps",
                        purpose = "Floating Reetu orb ko dusre apps ke upar dikhane ke liye.",
                        hint = "Overlay list me Reetu2.0 allow karein.",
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
                        hint = "ColorOS: Battery settings me 'Allow background activity' ON karein.",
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

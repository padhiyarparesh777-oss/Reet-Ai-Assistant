package com.reet.reetu2.ui.permissions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing

data class GuidedPermissionStep(
    val id: String,
    val title: String,
    val why: String,
    val hint: String,
    val actionLabel: String,
    val granted: Boolean,
    val launch: () -> Unit,
    val secondaryLabel: String? = null,
    val secondaryLaunch: (() -> Unit)? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GrantAllSheet(
    snapshot: PermissionSnapshot,
    onRequestCoreRuntime: () -> Unit,
    onRequestOptionalRuntime: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenDnd: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    statusMessage: String? = null,
    onDismissStatus: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val type = LocalReetuTypography.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var skippedIds by remember { mutableStateOf(setOf<String>()) }

    val coreRuntimeGranted = snapshot.micGranted && snapshot.notificationsGranted
    val optionalRuntimeGranted = snapshot.cameraGranted &&
        snapshot.contactsGranted &&
        snapshot.callPhoneGranted &&
        snapshot.locationGranted &&
        snapshot.bluetoothGranted
    val micPermanentlyDenied = PermissionPrefs.isMicPermanentlyDenied(context)
    val optionalAttempted = PermissionPrefs.wasOptionalRuntimeAsked(context)

    val steps = listOf(
        GuidedPermissionStep(
            id = "runtime_core",
            title = "Core runtime: Microphone & Notifications",
            why = "Voice commands sunne aur active orb/background replies dikhane ke liye — yeh Reetu ke core features hain.",
            hint = if (micPermanentlyDenied && !snapshot.micGranted) {
                "Microphone permanently denied lag raha hai. Android prompt dobara nahi aayega — App Info → Permissions se Microphone ON karein (ya Settings → Apps → Reetu2.0 → Permissions)."
            } else {
                "Android prompt par 'Allow' / 'While using the app' chunein. Dono allow karne se voice HUD aur notifications kaam karenge."
            },
            actionLabel = "Allow core",
            granted = coreRuntimeGranted,
            launch = onRequestCoreRuntime,
            secondaryLabel = "Open App Info",
            secondaryLaunch = onOpenAppInfo,
        ),
        GuidedPermissionStep(
            id = "runtime_optional",
            title = "Optional runtime: Camera, Contacts, Calls, Location & Bluetooth",
            why = "Camera (photo/torch), Contacts (naam se call/WhatsApp), Call (confirm ke baad call), Location (local context) aur Bluetooth (headset). Inke bina bhi Reetu chalta hai.",
            hint = if (optionalAttempted && !optionalRuntimeGranted) {
                "Agar Android prompt nahi aa raha (permanently denied), App Info → Permissions me jakar zaroorat ke permissions ON karein."
            } else {
                "Sirf zaroorat ke permissions allow karein; baad me bhi App Info → Permissions se enable kar sakte hain."
            },
            actionLabel = "Allow optional",
            granted = optionalRuntimeGranted,
            launch = onRequestOptionalRuntime,
            secondaryLabel = "Open App Info",
            secondaryLaunch = onOpenAppInfo,
        ),
        GuidedPermissionStep(
            id = "accessibility",
            title = "Accessibility Service",
            why = "Screen padhne, tap, scroll aur type karne ke liye zaroori hai.",
            hint = "Sideloaded APK: Agar toggle grey / 'Restricted setting' ho to pehle App Info → ⋮ (top-right) → Allow restricted settings karein. Phir Settings → Accessibility → Downloaded apps → Reetu2.0 → ON karein.",
            actionLabel = "Open Accessibility",
            granted = snapshot.accessibilityOn,
            launch = onOpenAccessibility,
            secondaryLabel = "Open App Info",
            secondaryLaunch = onOpenAppInfo,
        ),
        GuidedPermissionStep(
            id = "overlay",
            title = "Display over other apps",
            why = "Floating voice orb ko dusre apps ke upar dikhane ke liye.",
            hint = "Display over other apps → Reetu2.0 → ON karein.",
            actionLabel = "Open Overlay",
            granted = snapshot.overlayGranted,
            launch = onOpenOverlay,
        ),
        GuidedPermissionStep(
            id = "battery",
            title = "Battery & ColorOS reliability",
            why = "ColorOS background me voice aur Accessibility band na kare.",
            hint = "Allow auto-launch, Allow background activity, Battery → Unrestricted ON karein, aur Recents me Reetu card Lock (padlock) karein.",
            actionLabel = "Open Battery",
            granted = snapshot.batteryUnrestricted,
            launch = onOpenBattery,
            secondaryLabel = "Open App Info",
            secondaryLaunch = onOpenAppInfo,
        ),
        GuidedPermissionStep(
            id = "write_settings",
            title = "Modify system settings",
            why = "Brightness, rotation aur screen timeout seedhe badalne ke liye.",
            hint = "'Allow modifying system settings' toggle ON karein.",
            actionLabel = "Open Settings access",
            granted = snapshot.writeSettingsGranted,
            launch = onOpenWriteSettings,
        ),
        GuidedPermissionStep(
            id = "dnd",
            title = "Do Not Disturb access",
            why = "Voice se DND aur silent mode ON/OFF karne ke liye.",
            hint = "Reetu2.0 ko DND policy access allow karein.",
            actionLabel = "Open DND access",
            granted = snapshot.dndAccessGranted,
            launch = onOpenDnd,
        ),
        GuidedPermissionStep(
            id = "admin",
            title = "Device Administrator",
            why = "'Phone lock karo' command se screen turant lock karne ke liye.",
            hint = "System confirmation screen par 'Activate' tap karein.",
            actionLabel = "Enable Admin",
            granted = snapshot.deviceAdminOn,
            launch = onRequestDeviceAdmin,
        ),
    )

    val pendingSteps = steps.filter { !it.granted && it.id !in skippedIds }
    val currentStep = pendingSteps.firstOrNull()
    val grantedCount = steps.count { it.granted }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ReetuColors.surface1,
        scrimColor = ReetuColors.scrim,
        shape = RoundedCornerShape(topStart = ReetuRadius.xl, topEnd = ReetuRadius.xl),
        dragHandle = null,
    ) {
        Surface(
            color = ReetuColors.surface1,
            border = BorderStroke(1.dp, ReetuColors.hairline),
            shape = RoundedCornerShape(topStart = ReetuRadius.xl, topEnd = ReetuRadius.xl),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.lg, vertical = ReetuSpacing.lg),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Guided permission setup",
                        style = type.title,
                        color = ReetuColors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "$grantedCount/${steps.size} ready",
                        style = type.meta,
                        color = ReetuColors.accent,
                    )
                }

                Spacer(Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = { grantedCount.toFloat() / steps.size.toFloat() },
                    color = ReetuColors.accent,
                    trackColor = ReetuColors.surface3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                )

                Spacer(Modifier.height(ReetuSpacing.lg))

                statusMessage?.let { msg ->
                    InlineBanner(
                        message = msg,
                        tone = StatusTone.WARNING,
                        actionLabel = "App Info",
                        onAction = onOpenAppInfo,
                        onDismiss = onDismissStatus,
                    )
                    Spacer(Modifier.height(ReetuSpacing.md))
                }

                if (currentStep == null) {
                    Text(
                        text = if (grantedCount == steps.size) {
                            "All core permissions are active."
                        } else {
                            "Guided walkthrough finished. ${steps.size - grantedCount} step(s) skipped — you can grant them anytime from this screen."
                        },
                        style = type.body,
                        color = ReetuColors.textPrimary,
                    )
                    Spacer(Modifier.height(ReetuSpacing.lg))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ReetuColors.accent,
                                contentColor = ReetuColors.accentInk,
                            ),
                            modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                        ) {
                            Text("Done", style = type.label, color = ReetuColors.accentInk)
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(ReetuRadius.md),
                        color = ReetuColors.surface2,
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(ReetuSpacing.md)) {
                            Text(
                                text = currentStep.title,
                                style = type.body.copy(color = ReetuColors.textPrimary),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = currentStep.why,
                                style = type.bodySmall,
                                color = ReetuColors.textSecondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = currentStep.hint,
                                style = type.meta,
                                color = ReetuColors.accent,
                            )
                        }
                    }

                    Spacer(Modifier.height(ReetuSpacing.lg))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ReetuSpacing.xs, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(ReetuSpacing.xs),
                    ) {
                        TextButton(
                            onClick = { skippedIds = skippedIds + currentStep.id },
                            modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                        ) {
                            Text("Skip", style = type.label, color = ReetuColors.textSecondary)
                        }
                        if (!currentStep.secondaryLabel.isNullOrBlank() && currentStep.secondaryLaunch != null) {
                            OutlinedButton(
                                onClick = currentStep.secondaryLaunch,
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                border = BorderStroke(1.dp, ReetuColors.hairline),
                                modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                            ) {
                                Text(
                                    text = currentStep.secondaryLabel,
                                    style = type.label,
                                    color = ReetuColors.textPrimary,
                                )
                            }
                        }
                        Button(
                            onClick = currentStep.launch,
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ReetuColors.accent,
                                contentColor = ReetuColors.accentInk,
                            ),
                            modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                        ) {
                            Text(currentStep.actionLabel, style = type.label, color = ReetuColors.accentInk)
                        }
                    }
                }
            }
        }
    }
}

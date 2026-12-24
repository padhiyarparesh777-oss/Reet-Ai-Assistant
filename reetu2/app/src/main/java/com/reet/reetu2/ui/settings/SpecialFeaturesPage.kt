package com.reet.reetu2.ui.settings

import android.Manifest
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.phone.PermissionSnapshot
import com.reet.reetu2.phone.ReetDeviceAdminReceiver
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.ui.components.BannerBar
import com.reet.reetu2.ui.components.PreferenceRow
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingsCard
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.ToggleRow
import com.reet.reetu2.vm.SettingsUiState
import com.reet.reetu2.vm.SettingsViewModel
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private enum class SpecialTab(val label: String) {
    PHONE("Phone Control"),
    PERMISSIONS("Permissions"),
    API("API & Engine"),
    REET_CLOUD("Reet & Cloud"),
}

@Composable
internal fun SpecialFeaturesPage(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onEditProvider: (String) -> Unit,
    onOpenProviders: () -> Unit,
    onOpenWebImage: () -> Unit,
    onOpenVoice: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var activeTab by remember { mutableStateOf(SpecialTab.PHONE) }
    var perms by remember { mutableStateOf(PermissionHub.snapshot(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                perms = PermissionHub.snapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val adminLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        perms = PermissionHub.snapshot(context)
    }

    val runtimePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        perms = PermissionHub.snapshot(context)
    }

    SettingsPageScaffold(title = "Special Features", onBack = onBack) {
        state.message?.let { message ->
            BannerBar(
                message = message,
                onDismiss = viewModel::dismissMessage,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }

        HeroOverviewCard(settings = state.settings, perms = perms, memoryCount = state.memories.size)
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SpecialTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInHorizontally(tween(220)) {
                    if (targetState.ordinal >= initialState.ordinal) it / 8 else -it / 8
                }) togetherWith fadeOut(tween(140))
            },
            label = "specialTab",
        ) { tab ->
            when (tab) {
                SpecialTab.PHONE -> PhoneControlTab(
                    context = context,
                    settings = state.settings,
                    onUpdate = viewModel::updateSettings,
                    onRunTest = viewModel::runQuickPhoneTest,
                    onNotify = viewModel::notify,
                )

                SpecialTab.PERMISSIONS -> PermissionsTab(
                    context = context,
                    perms = perms,
                    onRequestAdmin = {
                        adminLauncher.launch(ReetDeviceAdminReceiver.requestActivationIntent(context))
                    },
                    onDeactivateAdmin = {
                        ReetDeviceAdminReceiver.deactivate(context)
                        perms = PermissionHub.snapshot(context)
                        viewModel.notify("Device Admin deactivated.")
                    },
                    onRequestRuntimePerms = {
                        val list = buildList {
                            add(Manifest.permission.RECORD_AUDIO)
                            add(Manifest.permission.CAMERA)
                            add(Manifest.permission.READ_CONTACTS)
                            add(Manifest.permission.CALL_PHONE)
                            add(Manifest.permission.BLUETOOTH_CONNECT)
                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                            add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                                add(Manifest.permission.READ_MEDIA_IMAGES)
                                add(Manifest.permission.READ_MEDIA_AUDIO)
                            }
                        }.toTypedArray()
                        runtimePermLauncher.launch(list)
                    },
                    onRefresh = { perms = PermissionHub.snapshot(context) },
                )

                SpecialTab.API -> ApiAndEngineTab(
                    state = state,
                    viewModel = viewModel,
                    onUpdate = viewModel::updateSettings,
                    onEditProvider = onEditProvider,
                    onOpenProviders = onOpenProviders,
                    onOpenWebImage = onOpenWebImage,
                    onOpenVoice = onOpenVoice,
                )

                SpecialTab.REET_CLOUD -> ReetPersonaAndCloudTab(
                    state = state,
                    viewModel = viewModel,
                )
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun HeroOverviewCard(
    settings: AppSettings,
    perms: PermissionSnapshot,
    memoryCount: Int,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Phone Control · Permissions · Reet Memory",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(text = if (settings.phoneControlEnabled) "Phone Control ON" else "Phone Control OFF")
                StatusPill(text = if (perms.accessibilityOn) "Accessibility ON" else "Accessibility OFF")
                StatusPill(text = if (perms.deviceAdminOn) "Admin ON" else "Admin OFF")
                StatusPill(text = "${perms.grantedCount}/${perms.totalCount} perms")
                StatusPill(text = "$memoryCount memories")
            }
        }
    }
}

@Composable
private fun PhoneControlTab(
    context: Context,
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onRunTest: (PhoneActionCall) -> Unit,
    onNotify: (String) -> Unit,
) {
    SectionHeader("Floating pet & overlay")
    SettingsCard {
        ToggleRow(
            title = "Floating Reet Pet (Overlay)",
            subtitle = "Animated Reet · Reetu · Reetly companion stays over any app for instant Voice & Chat",
            checked = settings.floatingPetEnabled,
            onCheckedChange = { enabled ->
                if (enabled && !Settings.canDrawOverlays(context)) {
                    onNotify("Grant Display over other apps first to show the floating pet.")
                    PermissionHub.openOverlaySettings(context)
                } else {
                    onUpdate { it.copy(floatingPetEnabled = enabled) }
                    ReetFloatingPetService.sync(context, enabled)
                    onNotify(
                        if (enabled) "Floating Reet · Reetu · Reetly pet is now active over apps!"
                        else "Floating Reet pet hidden.",
                    )
                }
            },
            icon = Icons.Outlined.Favorite,
        )
    }

    SectionHeader("Hands-free AI control")
    SettingsCard {
        ToggleRow(
            title = "Enable AI phone control",
            subtitle = "Allow commands & AI tool calls to control apps, media, screen & system settings",
            checked = settings.phoneControlEnabled,
            onCheckedChange = { enabled -> onUpdate { it.copy(phoneControlEnabled = enabled) } },
            icon = Icons.Outlined.PhoneAndroid,
        )
        ToggleRow(
            title = "Direct auto-execute (no asking)",
            subtitle = "Run spoken or typed commands immediately without asking confirmation",
            checked = settings.autoExecuteActions,
            onCheckedChange = { enabled -> onUpdate { it.copy(autoExecuteActions = enabled) } },
            icon = Icons.Outlined.TouchApp,
        )
        ToggleRow(
            title = "YouTube direct auto-play",
            subtitle = "Jump directly into the top song/video instead of stopping on search results",
            checked = settings.youtubeAutoPlay,
            onCheckedChange = { enabled -> onUpdate { it.copy(youtubeAutoPlay = enabled) } },
            icon = Icons.Outlined.AutoAwesome,
        )
        ToggleRow(
            title = "Voice Mode auto-send",
            subtitle = "Execute voice commands right away as soon as speech ends",
            checked = settings.voiceAutoExecute,
            onCheckedChange = { enabled -> onUpdate { it.copy(voiceAutoExecute = enabled) } },
            icon = Icons.Outlined.RecordVoiceOver,
        )
        ToggleRow(
            title = "AI model tool bridge",
            subtitle = "Allow Free AI, Groq, OpenAI, Gemini & Anthropic to control the phone",
            checked = settings.allowAiPhoneActions,
            onCheckedChange = { enabled -> onUpdate { it.copy(allowAiPhoneActions = enabled) } },
            icon = Icons.Outlined.Psychology,
        )
        ToggleRow(
            title = "Multi-step screen agent",
            subtitle = "Let the AI read the screen and chain taps/typing across steps",
            checked = settings.multiStepAgent,
            onCheckedChange = { enabled -> onUpdate { it.copy(multiStepAgent = enabled) } },
            icon = Icons.Outlined.TouchApp,
        )
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(
                "Max multi-step actions: ${settings.phoneAgentMaxSteps}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Slider(
                value = settings.phoneAgentMaxSteps.toFloat(),
                onValueChange = { valSteps ->
                    onUpdate { it.copy(phoneAgentMaxSteps = valSteps.roundToInt().coerceIn(1, 12)) }
                },
                valueRange = 2f..10f,
                steps = 7,
            )
        }
    }

    SectionHeader("Quick live tests")
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { onRunTest(PhoneActionCall("device_status")) }) {
                Text("Device Status")
            }
            OutlinedButton(onClick = { onRunTest(PhoneActionCall("read_screen")) }) {
                Text("Read Screen")
            }
            OutlinedButton(onClick = { onRunTest(PhoneActionCall("play_youtube", mapOf("query" to "Kesariya song"))) }) {
                Text("Play YouTube")
            }
            OutlinedButton(onClick = { onRunTest(PhoneActionCall("lock_device")) }) {
                Text("Lock Screen")
            }
        }
    }

    SectionHeader("Supported commands")
    SettingsCard {
        Text(
            "• \"YouTube pe [song] play karo\" → Plays song directly without asking\n" +
                "• \"[App] open karo\" / \"[App] close karo\" → Launch or close apps\n" +
                "• \"Screen touch karo\" / \"[Text] pe touch karo\" / \"Scroll down\"\n" +
                "• \"Type [message] and send\" → Types into active box (Gboard) & hits Send\n" +
                "• \"DND on\" / \"Phone lock karo\" / \"Flashlight on\" / \"Volume 80%\"",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun PermissionsTab(
    context: Context,
    perms: PermissionSnapshot,
    onRequestAdmin: () -> Unit,
    onDeactivateAdmin: () -> Unit,
    onRequestRuntimePerms: () -> Unit,
    onRefresh: () -> Unit,
) {
    SectionHeader("Permission overview")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${perms.grantedCount} of ${perms.totalCount} permissions active",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            LinearProgressIndicator(
                progress = { perms.grantedCount.toFloat() / perms.totalCount.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { PermissionHub.openBatteryOptimizationSettings(context) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (perms.batteryUnrestricted) "Battery Unrestricted ✓" else "Allow Battery BG")
                }
                OutlinedButton(
                    onClick = onRequestRuntimePerms,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Grant Runtime")
                }
            }
        }
    }

    SectionHeader("Core automation permissions")
    SettingsCard {
        PermissionRow(
            title = "Accessibility Service",
            subtitle = "Required for screen touch, scroll, reading screen elements, typing with Gboard & closing apps",
            granted = perms.accessibilityOn,
            icon = Icons.Outlined.TouchApp,
            actionLabel = if (perms.accessibilityOn) "Settings" else "Enable",
            onAction = { PermissionHub.openAccessibilitySettings(context) },
        )
        PermissionRow(
            title = "Device Administrator",
            subtitle = "Enables immediate lock screen via Android DevicePolicyManager",
            granted = perms.deviceAdminOn,
            icon = Icons.Outlined.AdminPanelSettings,
            actionLabel = if (perms.deviceAdminOn) "Deactivate" else "Activate",
            onAction = { if (perms.deviceAdminOn) onDeactivateAdmin() else onRequestAdmin() },
        )
        PermissionRow(
            title = "Gboard & keyboard typing",
            subtitle = "Active keyboard: ${perms.activeInputMethodLabel}. Input typing works through Accessibility.",
            granted = perms.accessibilityOn,
            icon = Icons.Outlined.Keyboard,
            actionLabel = "Keyboard",
            onAction = { PermissionHub.openKeyboardSettings(context) },
        )
    }

    SectionHeader("Background, battery & system access")
    SettingsCard {
        PermissionRow(
            title = "Battery unrestricted (Background)",
            subtitle = "Prevents Android from killing Floating Pet, Voice & Accessibility in background",
            granted = perms.batteryUnrestricted,
            icon = Icons.Outlined.Lock,
            actionLabel = if (perms.batteryUnrestricted) "Allowed" else "Allow",
            onAction = { PermissionHub.openBatteryOptimizationSettings(context) },
        )
        PermissionRow(
            title = "Display over other apps (Floating Pet)",
            subtitle = "Allows Reet · Reetu · Reetly pet overlay to appear above all apps",
            granted = perms.overlayGranted,
            icon = Icons.Outlined.PhoneAndroid,
            actionLabel = if (perms.overlayGranted) "Allowed" else "Allow",
            onAction = { PermissionHub.openOverlaySettings(context) },
        )
        PermissionRow(
            title = "Modify system settings",
            subtitle = "Direct screen brightness changes without opening Display settings",
            granted = perms.writeSettingsGranted,
            icon = Icons.Outlined.Security,
            actionLabel = if (perms.writeSettingsGranted) "Allowed" else "Allow",
            onAction = { PermissionHub.openWriteSettings(context) },
        )
        PermissionRow(
            title = "Do Not Disturb policy",
            subtitle = "Allows turning DND silent mode ON or OFF by command",
            granted = perms.dndAccessGranted,
            icon = Icons.Outlined.Notifications,
            actionLabel = if (perms.dndAccessGranted) "Allowed" else "Allow",
            onAction = { PermissionHub.openDndSettings(context) },
        )
        PermissionRow(
            title = "App usage stats",
            subtitle = "Lets Reet detect foreground apps cleanly for smarter automation",
            granted = perms.usageStatsGranted,
            icon = Icons.Outlined.Psychology,
            actionLabel = if (perms.usageStatsGranted) "Allowed" else "Allow",
            onAction = { PermissionHub.openUsageAccessSettings(context) },
        )
        PermissionRow(
            title = "All files access",
            subtitle = "Full storage access for exporting PDFs, notes & attachments",
            granted = perms.allFilesGranted,
            icon = Icons.Outlined.AutoAwesome,
            actionLabel = if (perms.allFilesGranted) "Allowed" else "Allow",
            onAction = { PermissionHub.openAllFilesSettings(context) },
        )
        PreferenceRow(
            title = "Notification listener settings",
            subtitle = "Manage system notification access permissions",
            icon = Icons.Outlined.Notifications,
            onClick = { PermissionHub.openNotificationListenerSettings(context) },
            trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
        )
    }

    SectionHeader("Runtime device permissions")
    SettingsCard {
        PermissionRow(
            title = "Microphone (Voice & Mic button)",
            subtitle = "Voice mode and inline chat mic speech recognition",
            granted = perms.micGranted,
            icon = Icons.Outlined.RecordVoiceOver,
            actionLabel = "Grant",
            onAction = onRequestRuntimePerms,
        )
        PermissionRow(
            title = "Notifications & background service",
            subtitle = "Required for Floating Pet foreground notification & alerts",
            granted = perms.notificationsGranted,
            icon = Icons.Outlined.Notifications,
            actionLabel = "Grant",
            onAction = onRequestRuntimePerms,
        )
        PermissionRow(
            title = "Camera (Flashlight & Photo)",
            subtitle = "Camera torch / flashlight control and camera capture",
            granted = perms.cameraGranted,
            icon = Icons.Outlined.AutoAwesome,
            actionLabel = "Grant",
            onAction = onRequestRuntimePerms,
        )
        PermissionRow(
            title = "Contacts (Dial / WhatsApp)",
            subtitle = "Find contacts when you ask Reet to message or call someone",
            granted = perms.contactsGranted,
            icon = Icons.Outlined.PhoneAndroid,
            actionLabel = "Grant",
            onAction = onRequestRuntimePerms,
        )
        PermissionRow(
            title = "Direct phone calls",
            subtitle = "Place direct calls without stopping at the dialer screen",
            granted = perms.callPhoneGranted,
            icon = Icons.Outlined.PhoneAndroid,
            actionLabel = "Grant",
            onAction = onRequestRuntimePerms,
        )
        PermissionRow(
            title = "Bluetooth & audio accessories",
            subtitle = "Manage headset & Bluetooth audio routing cleanly",
            granted = perms.bluetoothGranted,
            icon = Icons.Outlined.Language,
            actionLabel = "Grant",
            onAction = onRequestRuntimePerms,
        )
        PermissionRow(
            title = "Media (Images & Audio files)",
            subtitle = "Read images and audio files cleanly when attaching or indexing",
            granted = perms.mediaGranted,
            icon = Icons.Outlined.AutoAwesome,
            actionLabel = "Grant",
            onAction = onRequestRuntimePerms,
        )
        PermissionRow(
            title = "Location access",
            subtitle = "Context for location-aware routines and automation",
            granted = perms.locationGranted,
            icon = Icons.Outlined.Language,
            actionLabel = "Grant",
            onAction = onRequestRuntimePerms,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onRequestRuntimePerms, modifier = Modifier.weight(1f)) {
                Text("Grant All Runtime")
            }
            OutlinedButton(onClick = {
                PermissionHub.openAppDetailsSettings(context)
                onRefresh()
            }) {
                Text("App Info")
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    actionLabel: String,
    onAction: () -> Unit,
) {
    PreferenceRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onClick = onAction,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    text = if (granted) "Active" else "Off",
                    container = if (granted) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    content = if (granted) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(Modifier.width(6.dp))
                TextButton(onClick = onAction) { Text(actionLabel) }
            }
        },
    )
}

@Composable
private fun ApiAndEngineTab(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onEditProvider: (String) -> Unit,
    onOpenProviders: () -> Unit,
    onOpenWebImage: () -> Unit,
    onOpenVoice: () -> Unit,
) {
    val settings = state.settings
    val enabledModels = state.providers.filter { it.config.enabled }.flatMap { ModelCatalog.modelsFor(it.config) }
    val activeModel = ModelCatalog.resolveActive(enabledModels, settings.activeModelKey)
    val fallbackLabel = enabledModels.firstOrNull { it.key == settings.fallbackModelKey }
        ?.let { "${it.label} · ${it.providerLabel}" }
        ?: "None"

    var groqInput by remember { mutableStateOf("") }
    var elevenInput by remember { mutableStateOf("") }
    val groqMasked = remember(state.loaded, state.message) { viewModel.groqKeyMasked() }
    val elevenMasked = remember(state.loaded, state.message) { viewModel.elevenLabsKeyMasked() }

    SectionHeader("Quick preset API keys (Groq + ElevenLabs)")
    SettingsCard {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Enter your Groq and ElevenLabs keys once. They are encrypted with AES-GCM in Android Keystore " +
                    "and preserved across signed APK updates.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = groqInput,
                onValueChange = { groqInput = it },
                label = { Text("Groq API key (Chat + Whisper)") },
                placeholder = { Text(if (groqMasked.isNotBlank()) "Saved: $groqMasked" else "gsk_...") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = elevenInput,
                onValueChange = { elevenInput = it },
                label = { Text("ElevenLabs API key (Hindi+English voice)") },
                placeholder = { Text(if (elevenMasked.isNotBlank()) "Saved: $elevenMasked" else "Paste xi-api-key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        viewModel.savePresetKeys(
                            groqKey = groqInput,
                            elevenLabsKey = elevenInput,
                            activateElevenLabsVoice = true,
                        )
                        groqInput = ""
                        elevenInput = ""
                    },
                    enabled = groqInput.isNotBlank() || elevenInput.isNotBlank(),
                ) {
                    Text("Save Preset Keys")
                }
                if (groqMasked.isNotBlank()) StatusPill("Groq ✓")
                if (elevenMasked.isNotBlank()) StatusPill("ElevenLabs ✓")
            }
        }
    }

    SectionHeader("Model selection & fallback")
    SettingsCard {
        Column(modifier = Modifier.padding(horizontal = 12.dp)) {
            if (enabledModels.isNotEmpty()) {
                SelectionRow(
                    label = "Active AI model",
                    value = activeModel?.let { "${it.label} · ${it.providerLabel}" } ?: "Auto",
                    options = enabledModels.map { it.key to "${it.label} · ${it.providerLabel}" },
                    onSelect = { key -> onUpdate { it.copy(activeModelKey = key) } },
                )
            }
            SelectionRow(
                label = "Fallback model",
                value = fallbackLabel,
                options = listOf("" to "None") + enabledModels.map { it.key to "${it.label} · ${it.providerLabel}" },
                onSelect = { key -> onUpdate { it.copy(fallbackModelKey = key) } },
            )
        }
    }

    SectionHeader("API keys & endpoints (tap to configure)")
    SettingsCard {
        state.providers.forEach { provider ->
            val ready = (settings.proxyEnabled && settings.proxyUrl.isNotBlank()) ||
                (provider.config.baseUrl.isNotBlank() && (provider.hasKey || !provider.config.type.requiresKey))
            PreferenceRow(
                title = provider.config.label,
                subtitle = "${provider.config.model.ifBlank { "No model" }} · ${if (!provider.config.enabled) "Disabled" else if (ready) "Ready" else "Needs API key"}",
                icon = Icons.Outlined.Psychology,
                onClick = { onEditProvider(provider.config.id) },
                trailing = {
                    StatusPill(
                        text = if (!provider.config.enabled) "Off" else if (ready) "Ready" else "Setup",
                        container = if (ready && provider.config.enabled) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        content = if (ready && provider.config.enabled) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
            )
        }
    }

    SectionHeader("More API & engine settings")
    SettingsCard {
        PreferenceRow(
            title = "All AI provider settings",
            subtitle = "Add custom OpenAI-compatible endpoints or toggle providers",
            icon = Icons.Outlined.Psychology,
            onClick = onOpenProviders,
            trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
        )
        PreferenceRow(
            title = "Web search, images & backend proxy",
            subtitle = if (settings.proxyEnabled && settings.proxyUrl.isNotBlank()) {
                "Proxy active: ${settings.proxyUrl}"
            } else {
                "Search: ${settings.searchProvider.label} · Images: ${settings.imageProvider.label}"
            },
            icon = Icons.Outlined.Language,
            onClick = onOpenWebImage,
            trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
        )
        PreferenceRow(
            title = "Voice & audio transcription",
            subtitle = "Language: ${settings.speechLanguage} · Transcription: ${settings.transcriptionProvider.label}",
            icon = Icons.Outlined.RecordVoiceOver,
            onClick = onOpenVoice,
            trailing = { Icon(Icons.Outlined.ChevronRight, contentDescription = null) },
        )
        if (settings.proxyUrl.isNotBlank()) {
            ToggleRow(
                title = "Use backend proxy",
                subtitle = settings.proxyUrl,
                checked = settings.proxyEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(proxyEnabled = enabled) } },
                icon = Icons.Outlined.Sync,
            )
        }
    }
}

@Composable
private fun ReetPersonaAndCloudTab(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
) {
    val settings = state.settings
    var newFact by remember { mutableStateOf("") }
    var newCategory by remember { mutableStateOf("reet") }
    var showPasteFirebase by remember { mutableStateOf(false) }
    var showImportMemories by remember { mutableStateOf(false) }

    var projectId by remember(settings.firebaseProjectId) { mutableStateOf(settings.firebaseProjectId) }
    var appId by remember(settings.firebaseAppId) { mutableStateOf(settings.firebaseAppId) }
    var dbUrl by remember(settings.firebaseDbUrl) { mutableStateOf(settings.firebaseDbUrl) }
    var apiKeyInput by remember { mutableStateOf("") }
    var dbSecretInput by remember { mutableStateOf("") }
    var authEmail by remember(settings.firebaseUserEmail) { mutableStateOf(settings.firebaseUserEmail) }
    var authPassword by remember { mutableStateOf("") }

    if (showPasteFirebase) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteFirebase = false },
            title = { Text("Paste Firebase Config JSON") },
            text = {
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    label = { Text("google-services.json or Web SDK snippet") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (viewModel.importFirebaseConfigJson(jsonInput)) showPasteFirebase = false
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showPasteFirebase = false }) { Text("Cancel") }
            },
        )
    }

    if (showImportMemories) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportMemories = false },
            title = { Text("Import Memories JSON") },
            text = {
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    label = { Text("Paste exported JSON") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.importMemoriesJson(jsonInput)
                    showImportMemories = false
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportMemories = false }) { Text("Cancel") }
            },
        )
    }

    SectionHeader("Reet · Reetu · Reetly companion & auto-learning")
    SettingsCard {
        ToggleRow(
            title = "Reet · Reetu · Reetly girlfriend mode",
            subtitle = "AI answers affectionately as Reet / Reetu / Reetly using all permanent relationship memories",
            checked = settings.reetPersonaEnabled,
            onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(reetPersonaEnabled = enabled) } },
            icon = Icons.Outlined.Favorite,
        )
        ToggleRow(
            title = "Auto-save daily updates (silently)",
            subtitle = "Saves updates about Reet / Reetu / Reetly silently without showing [REET MEMORY] in replies",
            checked = settings.autoSaveMemories,
            onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(autoSaveMemories = enabled) } },
            icon = Icons.Outlined.AutoAwesome,
        )
    }

    SectionHeader("Permanent memory bank (${state.memories.size})")
    SettingsCard {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newFact,
                onValueChange = { newFact = it },
                label = { Text("Add permanent memory about Reet or you") },
                placeholder = { Text("e.g. Reet ko pani puri bahut pasand hai") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("reet", "relationship", "preference", "general").forEach { cat ->
                    FilterChip(
                        selected = newCategory == cat,
                        onClick = { newCategory = cat },
                        label = { Text(cat) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.addMemory(newFact, newCategory)
                        newFact = ""
                    },
                    enabled = newFact.isNotBlank(),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Memory")
                }
                OutlinedButton(onClick = viewModel::resetDefaultReetMemories) {
                    Text("Restore Reet Profile")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = viewModel::exportMemoriesJson) { Text("Export JSON") }
                TextButton(onClick = { showImportMemories = true }) { Text("Import JSON") }
            }
        }
    }

    Spacer(Modifier.height(6.dp))
    state.memories.take(30).forEach { mem ->
        MemoryRowCard(item = mem, onDelete = { viewModel.deleteMemory(mem.id) })
    }

    SectionHeader("Firebase & Cloud Memory Sync")
    SettingsCard {
        ToggleRow(
            title = "Auto cloud memory sync",
            subtitle = if (settings.lastCloudSyncAt > 0L) {
                "Last synced: ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(settings.lastCloudSyncAt))}"
            } else {
                "Sync memories automatically with Firebase or Reet backend proxy"
            },
            checked = settings.cloudSyncEnabled,
            onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(cloudSyncEnabled = enabled) } },
            icon = Icons.Outlined.Sync,
        )
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showPasteFirebase = true }) {
                    Text("Paste Firebase JSON")
                }
                Button(
                    onClick = viewModel::syncMemoriesNow,
                    enabled = !state.syncingMemories,
                ) {
                    Text(if (state.syncingMemories) "Syncing…" else "Sync Now")
                }
            }

            OutlinedTextField(
                value = dbUrl,
                onValueChange = { dbUrl = it },
                label = { Text("Firebase Realtime DB URL (easiest)") },
                placeholder = { Text("https://your-project-default-rtdb.firebaseio.com") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = dbSecretInput,
                onValueChange = { dbSecretInput = it },
                label = { Text("RTDB Secret / Auth token (optional)") },
                placeholder = { Text(viewModel.firebaseDbSecretMasked().ifBlank { "Optional" }) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = projectId,
                onValueChange = { projectId = it },
                label = { Text("Firebase Project ID (for Firestore)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = appId,
                onValueChange = { appId = it },
                label = { Text("Firebase App ID") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text("Firebase Web API Key") },
                placeholder = { Text(viewModel.firebaseApiKeyMasked().ifBlank { "AIza..." }) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    viewModel.setFirebaseSecrets(apiKeyInput, dbSecretInput)
                    viewModel.updateSettings {
                        it.copy(
                            firebaseProjectId = projectId.trim(),
                            firebaseAppId = appId.trim(),
                            firebaseDbUrl = dbUrl.trim().trimEnd('/'),
                        )
                    }
                    apiKeyInput = ""
                    dbSecretInput = ""
                    viewModel.notify("Cloud settings saved.")
                },
            ) { Text("Save Cloud Config") }

            Text(
                "Firebase Auth (for Firestore user isolation):",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (settings.firebaseUserId.isNotBlank()) {
                Text(
                    "Signed in as ${settings.firebaseUserEmail.ifBlank { settings.firebaseUserId }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = viewModel::signOutFirebase) { Text("Sign Out") }
            } else {
                OutlinedTextField(
                    value = authEmail,
                    onValueChange = { authEmail = it },
                    label = { Text("Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = authPassword,
                    onValueChange = { authPassword = it },
                    label = { Text("Password (6+ chars)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.signInFirebase(authEmail, authPassword) },
                        enabled = !state.firebaseAuthBusy,
                    ) { Text("Sign In") }
                    OutlinedButton(
                        onClick = { viewModel.signUpFirebase(authEmail, authPassword) },
                        enabled = !state.firebaseAuthBusy,
                    ) { Text("Create Account") }
                }
            }
        }
    }
}

@Composable
private fun MemoryRowCard(
    item: MemoryItem,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.fact, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(text = item.category)
                    StatusPill(text = if (item.synced) "Cloud ✓" else "Local")
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Delete memory",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

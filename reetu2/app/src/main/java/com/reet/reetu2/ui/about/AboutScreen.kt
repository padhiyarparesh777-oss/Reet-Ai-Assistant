package com.reet.reetu2.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.phone.PermissionHub
import com.reet.reetu2.ui.components.ConfirmSheet
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingRow
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetuOrb
import com.reet.reetu2.ui.hud.coreSummary
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.SettingsViewModel

@Composable
fun AboutScreen(
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHelp: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val type = LocalReetuTypography.current
    val state by settingsViewModel.state.collectAsStateWithLifecycle()

    var perms by remember { mutableStateOf(PermissionHub.snapshot(context)) }
    val permsSummary = perms.coreSummary()
    var legalDialog by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                perms = PermissionHub.snapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        banner = msg
        settingsViewModel.dismissMessage()
    }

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
            TopBar(title = "About", onBack = onBack)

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
                        tone = StatusTone.SUCCESS,
                        onDismiss = { banner = null },
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = ReetuSpacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ReetuOrb(state = OrbState.IDLE, orbSize = 72.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Reetu2.0",
                        style = type.display,
                        color = ReetuColors.textPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}",
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Your on-device voice assistant for everyday phone tasks.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }

                SectionHeader("Privacy")
                SettingsGroup {
                    SettingRow(
                        title = "Local-first storage",
                        subtitle = "Chats, attachments, memories, notes, reminders, and settings stay on this device with allowBackup=false. No Reetu account, ads, or analytics SDKs.",
                        icon = Icons.Outlined.Lock,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "API keys",
                        subtitle = "Encrypted with Android Keystore AES-GCM and excluded from backups.",
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Default Free AI",
                        subtitle = "Without your own provider key, prompts are sent over the internet to a public third-party endpoint (currently text.pollinations.ai). Add your own provider key or configure a custom endpoint/proxy to use the provider you select.",
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Free Pro Female Voice",
                        subtitle = "Default free professional Hindi + English female voice (Swara default, plus Neerja/Aria/Jenny/Hollie) sends reply text to a third-party Hugging Face Space. Optional ElevenLabs or Fish Audio engines are online-only; no offline Android TTS fallback.",
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Cloud memory sync",
                        subtitle = "Off by default. If enabled, memories sync only to the Firebase project you configure.",
                    )
                }

                SectionHeader("Device access")
                SettingsGroup {
                    SettingRow(
                        title = "Permissions Center",
                        subtitle = "Accessibility, overlay, microphone, system settings",
                        value = "${permsSummary.readyCount}/${permsSummary.totalCount} ready",
                        icon = Icons.Outlined.Security,
                        showChevron = true,
                        onClick = onOpenPermissions,
                    )
                }

                SectionHeader("Documentation & legal")
                SettingsGroup {
                    SettingRow(
                        title = "Help & FAQ",
                        subtitle = "Setup guide for providers, voice, and permissions",
                        icon = Icons.Outlined.HelpOutline,
                        showChevron = true,
                        onClick = onOpenHelp,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Open-source licenses",
                        subtitle = "Jetpack Compose, Coroutines, Coil, PDFBox-Android",
                        icon = Icons.Outlined.Description,
                        showChevron = true,
                        onClick = { legalDialog = "Licenses" },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Privacy policy",
                        icon = Icons.Outlined.Lock,
                        showChevron = true,
                        onClick = { legalDialog = "Privacy" },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Terms of use",
                        icon = Icons.Outlined.Description,
                        showChevron = true,
                        onClick = { legalDialog = "Terms" },
                    )
                }

                SectionHeader("Reset")
                SettingsGroup {
                    SettingRow(
                        title = "Reset local data",
                        subtitle = "Delete all chats, messages, projects, library items, memories, notes, reminders, and usage counters",
                        icon = Icons.Outlined.Delete,
                        onClick = { confirmReset = true },
                    )
                }

                Text(
                    text = "Reetu2.0 is an independent local-first assistant app.",
                    style = type.meta,
                    color = ReetuColors.textMuted,
                    modifier = Modifier.padding(top = ReetuSpacing.sm),
                )
                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }

    legalDialog?.let { kind ->
        AlertDialog(
            onDismissRequest = { legalDialog = null },
            containerColor = ReetuColors.surface1,
            titleContentColor = ReetuColors.textPrimary,
            textContentColor = ReetuColors.textSecondary,
            title = {
                Text(
                    when (kind) {
                        "Privacy" -> "Privacy policy"
                        "Licenses" -> "Open-source licenses"
                        else -> "Terms of use"
                    },
                    style = type.title,
                )
            },
            text = {
                Text(
                    when (kind) {
                        "Privacy" ->
                            "Reetu2.0 stores chats, attachments, memories, notes, reminders, and settings locally on this device, " +
                                "and API keys are encrypted with AES-GCM in Android Keystore. Cloud memory sync is off by default; " +
                                "if you enable it, memories sync only to the Firebase project you configure. " +
                                "With the default Free AI (no key), prompts are sent over the internet to a public third-party endpoint " +
                                "(currently text.pollinations.ai). If you add your own provider key or configure a custom endpoint or proxy, " +
                                "requests go to that provider or proxy you configured. The default Free Pro Female voice also sends reply text to a " +
                                "third-party Hugging Face Space; optional ElevenLabs or Fish Audio voices send reply text to those online services. " +
                                "No offline Android TTS fallback is used. " +
                                "There are no Reetu accounts, ads, or analytics SDKs."
                        "Licenses" ->
                            "Built with AndroidX / Jetpack Compose (Apache 2.0), Kotlin Coroutines (Apache 2.0), " +
                                "Coil (Apache 2.0), PDFBox-Android (Apache 2.0), and Android platform APIs."
                        else ->
                            "Reetu2.0 is an assistant interface for local device controls and third-party AI providers. " +
                                "Verify important responses and review confirmation prompts before calls or destructive actions."
                    },
                    style = type.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { legalDialog = null }) {
                    Text("Close", color = ReetuColors.accent)
                }
            },
        )
    }

    if (confirmReset) {
        ConfirmSheet(
            title = "Reset local data?",
            detail = "This deletes all chats, messages, projects, library items, saved memories, notes, reminders, and usage counters on this device. Settings, provider configs, and API keys stay (keys encrypted in Android Keystore).",
            confirmLabel = "Reset",
            destructive = true,
            onDismiss = { confirmReset = false },
            onConfirm = { settingsViewModel.clearAllData() },
        )
    }
}

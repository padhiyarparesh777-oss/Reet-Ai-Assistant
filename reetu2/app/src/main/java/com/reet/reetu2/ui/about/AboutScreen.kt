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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.ReetApp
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AboutScreen(
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHelp: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as ReetApp
    val scope = rememberCoroutineScope()
    val type = LocalReetuTypography.current

    val perms = remember { PermissionHub.snapshot(context) }.coreSummary()
    var legalDialog by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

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
                        subtitle = "Chats and memories stay on this device. No account, no telemetry. API keys are encrypted in Android Keystore. allowBackup=false.",
                        icon = Icons.Outlined.Lock,
                    )
                }

                SectionHeader("Device access")
                SettingsGroup {
                    SettingRow(
                        title = "Permissions Center",
                        subtitle = "Accessibility, overlay, microphone, system settings",
                        value = "${perms.readyCount}/${perms.totalCount} ready",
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
                        subtitle = "Delete all chats, memories, library items, and usage counters",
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
                            "Reetu2.0 stores chats, memories, attachments, and settings locally on this device. " +
                                "Messages sent to AI providers go only to the endpoint you configure. " +
                                "There are no accounts, ads, or analytics SDKs. API keys are encrypted in Android Keystore."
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
            detail = "This deletes all chats, saved memories, library items, and usage counters on this device. API keys stay encrypted in Keystore.",
            confirmLabel = "Reset",
            destructive = true,
            onDismiss = { confirmReset = false },
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        app.database.clearAllData()
                        app.memoryRepository.clearAll()
                    }
                    settingsViewModel.load()
                    banner = "Local chats, memories, and counters cleared."
                }
            },
        )
    }
}

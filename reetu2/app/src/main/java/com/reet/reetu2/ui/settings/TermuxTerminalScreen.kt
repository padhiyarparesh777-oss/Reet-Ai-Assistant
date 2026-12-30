package com.reet.reetu2.ui.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.ReetApp
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.security.SecretsStore
import com.reet.reetu2.terminal.TermuxCommandExecutor
import com.reet.reetu2.terminal.TermuxCommandPolicy
import com.reet.reetu2.terminal.TermuxInfoResult
import com.reet.reetu2.terminal.TermuxResultFormatter
import com.reet.reetu2.terminal.TermuxTerminalClient
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch

private const val START_TERMUX_API_COMMAND = "bash scripts/start-termux-api.sh"

@Composable
internal fun TermuxTerminalScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as ReetApp }
    val secrets = remember(context) { SecretsStore(context.applicationContext) }
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val type = LocalReetuTypography.current

    var status by remember { mutableStateOf(TermuxCommandExecutor.checkStatus(context)) }
    var httpHealth by remember { mutableStateOf<TermuxInfoResult?>(null) }
    var checkingApi by remember { mutableStateOf(false) }
    var apiUrl by rememberSaveable {
        mutableStateOf(settings.termuxApiUrl.ifBlank { TermuxTerminalClient.DEFAULT_API_BASE })
    }
    var apiToken by rememberSaveable {
        mutableStateOf(secrets.get(SecretsStore.KEY_TERMINAL_TOKEN))
    }
    var showToken by rememberSaveable { mutableStateOf(false) }
    var command by rememberSaveable { mutableStateOf("") }
    var workdir by rememberSaveable { mutableStateOf("~") }
    var transcript by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf("") }

    fun refreshHttpStatus(urlToCheck: String = apiUrl) {
        if (checkingApi) return
        checkingApi = true
        scope.launch {
            httpHealth = TermuxTerminalClient.checkHttpHealth(context, urlToCheck)
            checkingApi = false
        }
    }

    LaunchedEffect(settings.termuxApiUrl) {
        val configured = settings.termuxApiUrl.ifBlank { TermuxTerminalClient.DEFAULT_API_BASE }
        if (apiUrl.isBlank() || apiUrl == TermuxTerminalClient.DEFAULT_API_BASE) {
            apiUrl = configured
        }
        httpHealth = TermuxTerminalClient.checkHttpHealth(context, configured)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = TermuxCommandExecutor.checkStatus(context)
                refreshHttpStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun saveAndTestApi() {
        if (apiUrl.trim().isNotEmpty() && !TermuxTerminalClient.isAllowedApiBaseUrl(
                apiUrl.trim().let { base ->
                    base.removeSuffix("/v1/terminal/exec")
                        .removeSuffix("/terminal/exec")
                        .removeSuffix("/v1/terminal/info")
                        .removeSuffix("/terminal/info")
                        .trimEnd('/')
                },
            )
        ) {
            httpHealth = TermuxInfoResult(
                httpApiOnline = false,
                detail = "Sirf localhost / 127.0.0.1 terminal API URL allowed hai.",
            )
            toast("Sirf http://localhost ya http://127.0.0.1 URL allowed hai.")
            return
        }
        val normalizedUrl = TermuxTerminalClient.normalizeApiBaseUrl(apiUrl)
        val cleanToken = apiToken.trim()
        apiUrl = normalizedUrl
        apiToken = cleanToken
        if (cleanToken.isBlank()) {
            secrets.remove(SecretsStore.KEY_TERMINAL_TOKEN)
        } else {
            secrets.put(SecretsStore.KEY_TERMINAL_TOKEN, cleanToken)
        }
        scope.launch {
            app.settingsRepository.update { it.copy(termuxApiUrl = normalizedUrl) }
            checkingApi = true
            val info = TermuxTerminalClient.checkHttpHealth(context, normalizedUrl)
            httpHealth = info
            checkingApi = false
            toast(if (info.httpApiOnline) "Termux HTTP API connected" else info.detail.ifBlank { "HTTP API offline" })
        }
    }

    fun runCommand() {
        if (running) return
        val clean = command.trim()
        if (clean.isEmpty()) {
            lastError = "Command likho pehle."
            return
        }
        val policy = TermuxCommandPolicy.evaluate(clean, workdir, "30")
        if (!policy.allowed) {
            lastError = policy.reason
            return
        }
        lastError = ""
        running = true
        scope.launch {
            val activeSettings = settings.copy(
                termuxApiUrl = TermuxTerminalClient.normalizeApiBaseUrl(apiUrl),
            )
            val result = TermuxTerminalClient.executeUnified(
                context = context,
                settings = activeSettings,
                command = clean,
                workdir = workdir,
                timeoutSec = "30",
            )
            val entry = TermuxResultFormatter.formatForDisplay(result)
            transcript = buildString {
                if (transcript.isNotBlank()) {
                    append(transcript.trimEnd())
                    append("\n\n")
                }
                append(entry)
            }.takeLast(24_000)
            running = false
            status = TermuxCommandExecutor.checkStatus(context)
            httpHealth = TermuxTerminalClient.checkHttpHealth(context, activeSettings.termuxApiUrl)
        }
    }

    SettingsPageScaffold(title = "Termux Terminal", onBack = onBack) {
        SectionHeader("Termux HTTP API (AntiGem style)")
        SettingsGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Local HTTP Terminal API", style = type.body, color = ReetuColors.textPrimary)
                        val infoText = when {
                            checkingApi -> "Checking Termux HTTP API…"
                            httpHealth?.httpApiOnline == true -> {
                                val shellName = httpHealth?.shell?.substringAfterLast('/').orEmpty().ifBlank { "bash" }
                                val cwd = httpHealth?.cwd.orEmpty().ifBlank { "~" }
                                "Online ($shellName · $cwd)"
                            }
                            else -> httpHealth?.detail?.ifBlank { "Offline — fallback RUN_COMMAND use hoga" }
                                ?: "Offline — Termux me API script start karein"
                        }
                        Text(
                            text = infoText,
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    StatusPill(
                        text = if (httpHealth?.httpApiOnline == true) "HTTP ONLINE" else "OFFLINE",
                        tone = if (httpHealth?.httpApiOnline == true) StatusTone.SUCCESS else StatusTone.WARNING,
                        showDot = true,
                    )
                }

                Text(
                    "Full real-time stdout/stderr/exit code ke liye Termux me ye script run karein aur jo REET_TERMINAL_TOKEN print ho wo niche save karein:",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                SelectionContainer {
                    Surface(
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        color = ReetuColors.surface2,
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = START_TERMUX_API_COMMAND,
                            style = type.mono,
                            color = ReetuColors.accent,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                val activeMode = settings.termuxRunMode.ifBlank { TermuxTerminalClient.MODE_AUTO }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        TermuxTerminalClient.MODE_AUTO to "Auto",
                        TermuxTerminalClient.MODE_HTTP_API to "HTTP API",
                        TermuxTerminalClient.MODE_RUN_COMMAND to "RUN_CMD",
                    ).forEach { (modeKey, modeLabel) ->
                        val selected = activeMode == modeKey
                        if (selected) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        app.settingsRepository.update { it.copy(termuxRunMode = modeKey) }
                                    }
                                },
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ReetuColors.accent,
                                    contentColor = ReetuColors.bg,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(modeLabel, style = type.label, maxLines = 1)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        app.settingsRepository.update { it.copy(termuxRunMode = modeKey) }
                                    }
                                },
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(modeLabel, style = type.label, maxLines = 1)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = apiUrl,
                    onValueChange = { apiUrl = it },
                    label = { Text("Terminal HTTP API URL") },
                    placeholder = { Text(TermuxTerminalClient.DEFAULT_API_BASE) },
                    singleLine = true,
                    textStyle = type.mono.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiToken,
                    onValueChange = { apiToken = it },
                    label = { Text("Terminal Bearer Token (REET_TERMINAL_TOKEN)") },
                    placeholder = { Text("Paste token printed by start-termux-api.sh") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { showToken = !showToken }) {
                            Text(if (showToken) "Hide" else "Show", style = type.label)
                        }
                    },
                    textStyle = type.mono.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { saveAndTestApi() },
                        enabled = !checkingApi,
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ReetuColors.accent,
                            contentColor = ReetuColors.bg,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (checkingApi) "Testing…" else "Save & Test API", style = type.label)
                    }
                    OutlinedButton(
                        onClick = { refreshHttpStatus() },
                        enabled = !checkingApi,
                        shape = RoundedCornerShape(ReetuRadius.sm),
                    ) {
                        Text("Refresh", style = type.label)
                    }
                }
            }
        }

        SectionHeader("Setup status (RUN_COMMAND fallback)")
        SettingsGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Termux RUN_COMMAND bridge", style = type.body, color = ReetuColors.textPrimary)
                        Text(
                            if (status.installed) {
                                "Termux ${status.versionName.ifBlank { "" }} · sanctioned API (no root/ADB/Shizuku)"
                            } else {
                                "Termux app (com.termux) install nahi hai"
                            },
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    StatusPill(
                        text = status.label,
                        tone = if (status.ready) StatusTone.SUCCESS else StatusTone.WARNING,
                        showDot = true,
                    )
                }
                StatusCheckLine("1. Termux >= 0.109 installed", status.installed)
                StatusCheckLine("2. Reetu2 RUN_COMMAND permission granted", status.runCommandPermissionGranted)
                StatusCheckLine("3. Termux RunCommandService available", status.runCommandServiceAvailable)
                Text(
                    "Termux me allow-external-apps=true bhi zaroori hai. Termux kholo aur ye command chalao:",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                SelectionContainer {
                    Surface(
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        color = ReetuColors.surface2,
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = TermuxCommandExecutor.SETUP_PROPERTIES_COMMAND,
                            style = type.mono,
                            color = ReetuColors.accent,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            if (!TermuxCommandExecutor.openTermux(context)) {
                                toast("Termux install nahi hai — pehle F-Droid se install karo.")
                            }
                        },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        contentPadding = ButtonDefaults.ContentPadding,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Open Termux", style = type.label)
                    }
                    OutlinedButton(
                        onClick = {
                            if (!TermuxCommandExecutor.openAppDetails(context, context.packageName)) {
                                toast("App settings open nahi ho payi.")
                            }
                        },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        contentPadding = ButtonDefaults.ContentPadding,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Reetu2 Permissions", style = type.label)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!status.installed) {
                        OutlinedButton(
                            onClick = {
                                if (!TermuxCommandExecutor.openTermuxInstallPage(context)) {
                                    toast("Browser open nahi ho paya.")
                                }
                            },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Get Termux (F-Droid)", style = type.label)
                        }
                    }
                    if (status.installed && !status.runCommandPermissionGranted) {
                        OutlinedButton(
                            onClick = {
                                if (!TermuxCommandExecutor.openAppDetails(context, "com.termux")) {
                                    toast("Termux app info open nahi ho paya.")
                                }
                            },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Termux Info", style = type.label)
                        }
                    }
                }
            }
        }

        SectionHeader("Terminal")
        SettingsGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ReetuSpacing.md, vertical = ReetuSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Commands Termux ke apne unprivileged sandbox me chalti hain. Root/su, ADB, Shizuku aur system tampering blocked hain. Assistant se chalne wali har command pehle confirmation maangti hai.",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                OutlinedTextField(
                    value = workdir,
                    onValueChange = { workdir = it },
                    label = { Text("Working directory") },
                    placeholder = { Text("~/project") },
                    singleLine = true,
                    textStyle = type.mono.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Command") },
                    placeholder = { Text("ls -la") },
                    minLines = 2,
                    maxLines = 4,
                    textStyle = type.mono.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (lastError.isNotBlank()) {
                    Text(
                        text = lastError,
                        style = type.bodySmall,
                        color = ReetuColors.danger,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { runCommand() },
                        enabled = !running,
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ReetuColors.accent,
                            contentColor = ReetuColors.bg,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (running) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = ReetuColors.bg,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Running…", style = type.label, fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Run", style = type.label, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            transcript = ""
                            lastError = ""
                        },
                        enabled = transcript.isNotBlank() && !running,
                        shape = RoundedCornerShape(ReetuRadius.sm),
                    ) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear", style = type.label)
                    }
                }
            }
        }

        SectionHeader("Output")
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 140.dp)
                .border(1.dp, ReetuColors.hairline, RoundedCornerShape(ReetuRadius.md)),
            shape = RoundedCornerShape(ReetuRadius.md),
            color = ReetuColors.surface2,
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (transcript.isBlank()) {
                    Text(
                        text = if (running) "Command chal rahi hai…" else "Output yahan dikhega.",
                        style = type.mono,
                        color = ReetuColors.textSecondary,
                        modifier = Modifier.padding(12.dp),
                    )
                } else {
                    SelectionContainer {
                        Text(
                            text = transcript,
                            style = type.mono,
                            color = ReetuColors.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                        )
                    }
                }
            }
        }
        Text(
            "Note: Auto mode me pehle local HTTP Terminal API (/v1/terminal/exec) try hota hai, offline hone par Termux RUN_COMMAND fallback chalta hai (timeout 30s).",
            style = type.bodySmall,
            color = ReetuColors.textSecondary,
        )
    }
}

@Composable
private fun StatusCheckLine(label: String, ok: Boolean) {
    val type = LocalReetuTypography.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(
                    color = if (ok) ReetuColors.success else ReetuColors.warning,
                    shape = RoundedCornerShape(4.dp),
                ),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = type.bodySmall,
            color = if (ok) ReetuColors.textPrimary else ReetuColors.textSecondary,
        )
    }
}

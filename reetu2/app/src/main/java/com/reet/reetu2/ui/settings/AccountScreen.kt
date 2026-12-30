package com.reet.reetu2.ui.settings

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.cloud.ProfileIdentity
import com.reet.reetu2.email.GmailAuthMode
import com.reet.reetu2.email.GmailRepository
import com.reet.reetu2.email.rememberGmailAuthConnector
import com.reet.reetu2.ui.components.Avatar
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.SettingsUiState
import com.reet.reetu2.vm.SettingsViewModel
import kotlinx.coroutines.launch

/**
 * Account & profile: real Google Sign-In through Android Credential Manager when the
 * build embeds an OAuth Web Client ID, plus an honest local-profile fallback.
 */
@Composable
fun AccountScreen(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val type = LocalReetuTypography.current
    val settings = state.settings
    val scope = rememberCoroutineScope()
    val openCloudUrl: (String) -> Unit = { url ->
        val opened = runCatching {
            uriHandler.openUri(url)
            true
        }.getOrDefault(false)
        if (!opened) viewModel.notify("Unable to open browser link.")
    }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val effectiveWebClientId = GmailRepository.effectiveGoogleWebClientId(
        BuildConfig.GOOGLE_WEB_CLIENT_ID,
        settings.customGoogleWebClientId,
    )
    val googleConfig = remember(effectiveWebClientId) {
        ProfileIdentity.googleSignInConfig(effectiveWebClientId)
    }
    val signingSha1 = remember(context) { GmailRepository.apkSigningSha1(context) }

    var busy by remember { mutableStateOf(false) }
    var googleError by remember { mutableStateOf<String?>(null) }
    var webClientIdDraft by remember { mutableStateOf(settings.customGoogleWebClientId) }
    var nameDraft by remember { mutableStateOf(settings.userName) }
    var emailDraft by remember { mutableStateOf(settings.userEmail) }
    var gmailEmailDraft by remember { mutableStateOf(settings.gmailConnectedEmail) }
    var gmailAppPasswordDraft by remember { mutableStateOf("") }
    var gmailAppPasswordBusy by remember { mutableStateOf(false) }
    var firebaseJsonDraft by remember { mutableStateOf("") }
    var showFirebaseManual by remember { mutableStateOf(false) }

    val googleServicesPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val rawJson = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }.orEmpty()
            if (rawJson.isBlank()) {
                viewModel.notify("Selected file could not be read.")
            } else {
                viewModel.importFirebaseConfigJson(rawJson)
            }
        }
    }

    LaunchedEffect(settings.customGoogleWebClientId) {
        if (webClientIdDraft != settings.customGoogleWebClientId) {
            webClientIdDraft = settings.customGoogleWebClientId
        }
    }

    LaunchedEffect(settings.userName) {
        if (nameDraft != settings.userName) nameDraft = settings.userName
    }
    LaunchedEffect(settings.userEmail) {
        if (emailDraft != settings.userEmail) emailDraft = settings.userEmail
    }
    LaunchedEffect(settings.gmailConnectedEmail) {
        if (gmailEmailDraft != settings.gmailConnectedEmail) {
            gmailEmailDraft = settings.gmailConnectedEmail
        }
        GmailRepository.restoreSession(
            context = context,
            savedEmail = settings.gmailConnectedEmail,
            onPersistEmail = { email -> viewModel.updateSettings { it.copy(gmailConnectedEmail = email) } },
        )
    }

    val googleConnected = settings.googleAccountId.isNotBlank()
    val hasLocalProfile = settings.userName.isNotBlank() || settings.userEmail.isNotBlank()
    val photoUrl = settings.userAvatarUri.trim()

    SettingsPageScaffold(title = "Account & profile", onBack = onBack) {
        state.message?.let { msg ->
            InlineBanner(
                message = msg,
                tone = StatusTone.ACCENT,
                onDismiss = viewModel::dismissMessage,
            )
        }

        Surface(
            shape = RoundedCornerShape(ReetuRadius.lg),
            color = ReetuColors.surface1,
            border = BorderStroke(1.dp, ReetuColors.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(ReetuSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (photoUrl.startsWith("https://", ignoreCase = true)) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = "Profile photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape),
                    )
                } else {
                    Avatar(name = settings.userName.ifBlank { "You" }, size = 56)
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = settings.userName.ifBlank { "Not signed in" },
                        style = type.body.copy(fontWeight = FontWeight.SemiBold),
                        color = ReetuColors.textPrimary,
                    )
                    Text(
                        text = settings.userEmail.ifBlank { "Connect Google or save a local profile" },
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                    StatusPill(
                        text = when {
                            googleConnected -> "Google connected"
                            hasLocalProfile -> "Local profile"
                            else -> "No profile"
                        },
                        tone = when {
                            googleConnected -> StatusTone.SUCCESS
                            hasLocalProfile -> StatusTone.ACCENT
                            else -> StatusTone.NEUTRAL
                        },
                    )
                }
            }
        }

        SectionHeader("Firebase & Google Cloud 1-Tap Import")
        SettingsGroup {
            Column(
                modifier = Modifier.padding(ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val fbReady = settings.firebaseProjectId.isNotBlank()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (fbReady) "Firebase: ${settings.firebaseProjectId}" else "Firebase not configured",
                        style = type.body.copy(fontWeight = FontWeight.SemiBold),
                        color = ReetuColors.textPrimary,
                    )
                    StatusPill(
                        text = if (fbReady && settings.cloudSyncEnabled) "Sync ON" else if (fbReady) "Configured" else "Optional",
                        tone = if (fbReady) StatusTone.SUCCESS else StatusTone.NEUTRAL,
                        showDot = fbReady,
                    )
                }
                Text(
                    text = "Import google-services.json from Firebase Console (Project Settings -> Your Android App). " +
                        "This auto-fills Firebase Cloud Sync AND your Google OAuth Web Client ID in one tap.",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { googleServicesPicker.launch(arrayOf("application/json", "*/*")) },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ReetuColors.accent,
                            contentColor = ReetuColors.accentInk,
                        ),
                    ) {
                        Text("Import google-services.json", style = type.label, color = ReetuColors.accentInk)
                    }
                    OutlinedButton(
                        onClick = { showFirebaseManual = !showFirebaseManual },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                    ) {
                        Text(if (showFirebaseManual) "Hide JSON" else "Paste JSON", style = type.label, color = ReetuColors.textPrimary)
                    }
                }
                if (showFirebaseManual) {
                    OutlinedTextField(
                        value = firebaseJsonDraft,
                        onValueChange = { firebaseJsonDraft = it },
                        label = { Text("Paste google-services.json or Firebase web config") },
                        minLines = 3,
                        maxLines = 6,
                        textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = reetuTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            if (viewModel.importFirebaseConfigJson(firebaseJsonDraft)) {
                                firebaseJsonDraft = ""
                                showFirebaseManual = false
                            }
                        },
                        enabled = firebaseJsonDraft.isNotBlank(),
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ReetuColors.accent,
                            contentColor = ReetuColors.accentInk,
                        ),
                    ) {
                        Text("Apply Config", style = type.label, color = ReetuColors.accentInk)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { openCloudUrl("https://console.firebase.google.com/") },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        border = BorderStroke(1.dp, ReetuColors.hairline),
                    ) {
                        Text("Firebase Console", style = type.label, color = ReetuColors.textPrimary)
                    }
                    if (signingSha1.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                context.getSystemService(ClipboardManager::class.java)
                                    ?.setPrimaryClip(ClipData.newPlainText("APK SHA-1", signingSha1))
                                viewModel.notify("SHA-1 copied: $signingSha1")
                            },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                        ) {
                            Text("Copy SHA-1", style = type.label, color = ReetuColors.textPrimary)
                        }
                    }
                }
            }
        }

        SectionHeader("Google account")
        if (googleConfig.ready) {
            SettingsGroup {
                Column(
                    modifier = Modifier.padding(ReetuSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Sign in with your real Google account. Reetu saves your name, photo and email on this device; nothing is uploaded unless Cloud Sync is configured.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                    googleError?.let { err ->
                        InlineBanner(message = err, tone = StatusTone.DANGER)
                    }
                    if (googleConnected) {
                        Text(
                            text = "Connected as ${settings.userEmail.ifBlank { "Google account" }}",
                            style = type.body,
                            color = ReetuColors.textPrimary,
                        )
                        if (settings.firebaseUserId.isNotBlank()) {
                            StatusPill("Cloud sync linked", tone = StatusTone.SUCCESS, showDot = true)
                        }
                        OutlinedButton(
                            onClick = {
                                googleError = null
                                viewModel.signOutGoogleAccount()
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                            modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                        ) {
                            Text("Sign out of Google", color = ReetuColors.textPrimary, style = type.label)
                        }
                    } else {
                        Button(
                            onClick = {
                                val activityContext = context.findActivity() ?: context
                                scope.launch {
                                    busy = true
                                    googleError = null
                                    try {
                                        val option = GetGoogleIdOption.Builder()
                                            .setServerClientId(googleConfig.webClientId)
                                            .setFilterByAuthorizedAccounts(false)
                                            .setAutoSelectEnabled(false)
                                            .build()
                                        val request = GetCredentialRequest.Builder()
                                            .addCredentialOption(option)
                                            .build()
                                        val response = credentialManager.getCredential(activityContext, request)
                                        val credential = response.credential
                                        if (
                                            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
                                            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL
                                        ) {
                                            val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
                                            val profile = ProfileIdentity.parseGoogleIdToken(googleCredential.idToken)
                                            if (profile == null) {
                                                googleError = "Google returned an unreadable ID token. Please try again."
                                            } else {
                                                viewModel.completeGoogleSignIn(profile, googleCredential.idToken)
                                            }
                                        } else {
                                            googleError = "Google Sign-In returned an unsupported credential type."
                                        }
                                    } catch (e: GetCredentialCancellationException) {
                                        googleError = "Google sign-in cancelled."
                                    } catch (e: GetCredentialException) {
                                        googleError = "Google Sign-In failed: ${e.message ?: e.type}. " +
                                            "Check Google Play Services and that the OAuth Android client matches package com.reet.reetu2 + this APK's signing SHA-1."
                                    } catch (e: Exception) {
                                        googleError = "Google Sign-In failed: ${e.message ?: "unknown error"}"
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ReetuColors.accent,
                                contentColor = ReetuColors.accentInk,
                            ),
                            modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                        ) {
                            Icon(
                                Icons.Outlined.AccountCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (busy) "Connecting…" else "Continue with Google",
                                style = type.label,
                                color = ReetuColors.accentInk,
                            )
                        }
                    }
                    if (settings.customGoogleWebClientId.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                googleError = null
                                viewModel.updateSettings { it.copy(customGoogleWebClientId = "") }
                                webClientIdDraft = ""
                                viewModel.notify("Custom Web Client ID cleared.")
                            },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                        ) {
                            Text("Clear custom Web Client ID", style = type.label, color = ReetuColors.textSecondary)
                        }
                    }
                }
            }
        } else {
            SettingsGroup {
                Column(
                    modifier = Modifier.padding(ReetuSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Configure Google Sign-In (optional)",
                        style = type.body.copy(fontWeight = FontWeight.SemiBold),
                        color = ReetuColors.textPrimary,
                    )
                    Text(
                        text = "Credential Manager sign-in uses an OAuth Web Client ID (*.apps.googleusercontent.com). " +
                            "Paste one below to enable Google Sign-In in this build, or set REET_GOOGLE_WEB_CLIENT_ID in CI.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                    OutlinedTextField(
                        value = webClientIdDraft,
                        onValueChange = { webClientIdDraft = it },
                        label = { Text("Google Web Client ID") },
                        placeholder = { Text("1234567890-abc.apps.googleusercontent.com") },
                        singleLine = true,
                        textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = reetuTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            val trimmed = webClientIdDraft.trim()
                            if (trimmed.isEmpty() || ProfileIdentity.googleSignInConfig(trimmed).ready) {
                                viewModel.updateSettings { it.copy(customGoogleWebClientId = trimmed) }
                                viewModel.notify(
                                    if (trimmed.isEmpty()) "Google Web Client ID cleared."
                                    else "Google Web Client ID saved.",
                                )
                            } else {
                                viewModel.notify("Enter a valid *.apps.googleusercontent.com Web Client ID.")
                            }
                        },
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ReetuColors.accent,
                            contentColor = ReetuColors.accentInk,
                        ),
                    ) {
                        Text("Save Web Client ID", style = type.label, color = ReetuColors.accentInk)
                    }
                    Text(
                        text = "You can also save a local profile below, or connect Gmail directly below using Play Services Android OAuth.",
                        style = type.meta,
                        color = ReetuColors.textMuted,
                    )
                }
            }
        }

        SectionHeader("Gmail integration")
        val gmailState by GmailRepository.state.collectAsStateWithLifecycle()
        val connectGmail = rememberGmailAuthConnector(
            onPersistEmail = { email ->
                viewModel.updateSettings { it.copy(gmailConnectedEmail = email) }
            },
            onResultMessage = { msg -> viewModel.notify(msg) },
        )
        SettingsGroup {
            Column(
                modifier = Modifier.padding(ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Connect Gmail metadata-only (sender, subject, time, unread count). " +
                        "Message bodies and attachments are never requested, stored or exposed. " +
                        "Two options: App Password (no Google Cloud setup) or Google OAuth.",
                    style = type.bodySmall,
                    color = ReetuColors.textSecondary,
                )
                gmailState.statusError?.let { err ->
                    InlineBanner(message = err, tone = StatusTone.WARNING)
                }
                if (gmailState.oauthConnected) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val methodLabel = when (gmailState.authMode) {
                            GmailAuthMode.APP_PASSWORD -> "App Password"
                            GmailAuthMode.OAUTH -> "Google OAuth"
                            GmailAuthMode.NONE -> "Gmail"
                        }
                        StatusPill(
                            text = "$methodLabel: ${gmailState.accountEmail.ifBlank { "connected" }}",
                            tone = StatusTone.SUCCESS,
                            showDot = true,
                        )
                        gmailState.unreadCount?.let { count ->
                            StatusPill(text = "$count unread", tone = StatusTone.ACCENT)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    GmailRepository.refreshEmails { email ->
                                        viewModel.updateSettings { it.copy(gmailConnectedEmail = email) }
                                    }
                                }
                            },
                            enabled = !gmailState.loading,
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ReetuColors.accent,
                                contentColor = ReetuColors.accentInk,
                            ),
                        ) {
                            Text(if (gmailState.loading) "Syncing…" else "Sync inbox", style = type.label, color = ReetuColors.accentInk)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    GmailRepository.disconnect {
                                        viewModel.updateSettings { it.copy(gmailConnectedEmail = "") }
                                    }
                                    gmailAppPasswordDraft = ""
                                }
                            },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                        ) {
                            Text("Disconnect", style = type.label, color = ReetuColors.danger)
                        }
                    }
                    Text(
                        text = if (gmailState.authMode == GmailAuthMode.APP_PASSWORD) {
                            "Connected with a Google App Password over IMAP/TLS. The App Password is stored encrypted on this device with Android Keystore and removed by Disconnect."
                        } else {
                            "Connected with Google OAuth (gmail.metadata + userinfo.email). The access token stays in memory only and clears when the app closes."
                        },
                        style = type.meta,
                        color = ReetuColors.textMuted,
                    )
                } else {
                    Text(
                        text = "Option 1 — Gmail App Password (no Google Cloud setup needed)",
                        style = type.body.copy(fontWeight = FontWeight.SemiBold),
                        color = ReetuColors.textPrimary,
                    )
                    Text(
                        text = "Uses Gmail IMAP over TLS (imap.gmail.com:993) and requests only headers + unread count. " +
                            "Requires 2-Step Verification on your Google account; Workspace admins may disable App Passwords.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                    OutlinedTextField(
                        value = gmailEmailDraft,
                        onValueChange = { gmailEmailDraft = it },
                        label = { Text("Gmail address") },
                        placeholder = { Text("you@gmail.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = reetuTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = gmailAppPasswordDraft,
                        onValueChange = { gmailAppPasswordDraft = it },
                        label = { Text("16-character App Password") },
                        placeholder = { Text("xxxx xxxx xxxx xxxx") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = reetuTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            if (!gmailAppPasswordBusy) {
                                gmailAppPasswordBusy = true
                                scope.launch {
                                    try {
                                        val connected = GmailRepository.connectWithAppPassword(
                                            context = context,
                                            email = gmailEmailDraft,
                                            rawAppPassword = gmailAppPasswordDraft,
                                            onPersistEmail = { email ->
                                                viewModel.updateSettings { it.copy(gmailConnectedEmail = email) }
                                            },
                                        )
                                        if (connected) {
                                            gmailAppPasswordDraft = ""
                                            viewModel.notify("Gmail connected via App Password (metadata only).")
                                        }
                                    } finally {
                                        gmailAppPasswordBusy = false
                                    }
                                }
                            }
                        },
                        enabled = !gmailAppPasswordBusy && !gmailState.loading,
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ReetuColors.accent,
                            contentColor = ReetuColors.accentInk,
                        ),
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (gmailAppPasswordBusy || gmailState.loading) "Connecting…" else "Connect with App Password",
                            style = type.label,
                            color = ReetuColors.accentInk,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { openCloudUrl("https://myaccount.google.com/signinoptions/twosv") },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                        ) {
                            Text("1. 2-Step Verification", style = type.label, color = ReetuColors.textPrimary)
                        }
                        OutlinedButton(
                            onClick = { openCloudUrl("https://myaccount.google.com/apppasswords") },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                        ) {
                            Text("2. Create App Password", style = type.label, color = ReetuColors.textPrimary)
                        }
                    }
                    Text(
                        text = "Steps: 1) Turn ON 2-Step Verification (otherwise Google hides App Passwords). " +
                            "2) Tap Create App Password, name it 'Reet AI', and copy the 16-letter code. " +
                            "3) Paste your Gmail + code above (spaces allowed) and connect. " +
                            "Encrypted on this device with Android Keystore and removed on Disconnect — zero Google Cloud Console setup needed.",
                        style = type.meta,
                        color = ReetuColors.textMuted,
                    )

                    HorizontalDivider(color = ReetuColors.hairline)

                    Text(
                        text = "Option 2 — Google OAuth (requires Google Cloud Console setup)",
                        style = type.body.copy(fontWeight = FontWeight.SemiBold),
                        color = ReetuColors.textPrimary,
                    )
                    Text(
                        text = "Play Services Android OAuth uses gmail.metadata + userinfo.email only. " +
                            "The access token stays in memory only and clears when the app closes.",
                        style = type.bodySmall,
                        color = ReetuColors.textSecondary,
                    )
                    Button(
                        onClick = connectGmail,
                        shape = RoundedCornerShape(ReetuRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ReetuColors.accent,
                            contentColor = ReetuColors.accentInk,
                        ),
                        modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                    ) {
                        Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Connect Gmail with Google OAuth",
                            style = type.label,
                            color = ReetuColors.accentInk,
                        )
                    }
                    Text(
                        text = "Android OAuth package: ${context.packageName}\n" +
                            "APK signing SHA-1: ${signingSha1.ifBlank { "Unavailable" }}",
                        style = type.meta,
                        color = ReetuColors.textMuted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (signingSha1.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(ClipData.newPlainText("APK SHA-1", signingSha1))
                                    viewModel.notify("APK signing SHA-1 copied.")
                                },
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                border = BorderStroke(1.dp, ReetuColors.hairline),
                            ) {
                                Text("Copy SHA-1", style = type.label, color = ReetuColors.textPrimary)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                context.getSystemService(ClipboardManager::class.java)
                                    ?.setPrimaryClip(ClipData.newPlainText("Package", context.packageName))
                                viewModel.notify("Package name copied.")
                            },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                        ) {
                            Text("Copy Package", style = type.label, color = ReetuColors.textPrimary)
                        }
                    }
                    Text(
                        text = "One-time Google Cloud setup (optional; no GitHub secret or app rebuild needed):\n" +
                            "1. Enable the Gmail API.\n" +
                            "2. Configure Google Auth Platform (External → Testing), add your Gmail as a test user, " +
                            "and add gmail.metadata + userinfo.email under Data Access.\n" +
                            "3. Create an OAuth client ID → Android with the exact package + SHA-1 above.\n" +
                            "Then tap Connect Gmail with Google OAuth.",
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { openCloudUrl("https://console.cloud.google.com/apis/library/gmail.googleapis.com") },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                        ) {
                            Text("Enable Gmail API", style = type.label, color = ReetuColors.textPrimary)
                        }
                        OutlinedButton(
                            onClick = { openCloudUrl("https://console.cloud.google.com/auth/clients") },
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            border = BorderStroke(1.dp, ReetuColors.hairline),
                        ) {
                            Text("OAuth clients", style = type.label, color = ReetuColors.textPrimary)
                        }
                    }
                }
            }
        }

        SectionHeader("Saved profile")
        SettingsGroup {
            Column(
                modifier = Modifier.padding(ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Your name") },
                    placeholder = { Text("e.g. Parsh") },
                    singleLine = true,
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = emailDraft,
                    onValueChange = { emailDraft = it },
                    label = { Text("Email (optional)") },
                    placeholder = { Text("you@example.com") },
                    singleLine = true,
                    textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = reetuTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { viewModel.saveLocalProfile(nameDraft, emailDraft) },
                    shape = RoundedCornerShape(ReetuRadius.sm),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ReetuColors.accent,
                        contentColor = ReetuColors.accentInk,
                    ),
                    modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                ) {
                    Text("Save profile", style = type.label, color = ReetuColors.accentInk)
                }
                Text(
                    text = "Saved on this device and used by Reetu for greetings, chat context and personalization. Google sign-in fills this automatically.",
                    style = type.meta,
                    color = ReetuColors.textMuted,
                )
            }
        }

        Spacer(Modifier.height(ReetuSpacing.lg))
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

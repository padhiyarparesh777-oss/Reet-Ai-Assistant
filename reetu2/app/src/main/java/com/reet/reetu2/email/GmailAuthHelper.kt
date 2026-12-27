package com.reet.reetu2.email

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.reet.reetu2.BuildConfig
import kotlinx.coroutines.launch

/**
 * Reusable Compose launcher for Google OAuth (`gmail.metadata` + `userinfo.email` only)
 * using Play Services [com.google.android.gms.auth.api.identity.AuthorizationClient].
 * Gated on a valid OAuth Web Client ID baked into BuildConfig; otherwise shows honest
 * NOT_CONFIGURED guidance and falls back to notification-based Gmail alerts.
 */
@Composable
fun rememberGmailAuthConnector(
    onPersistEmail: suspend (String) -> Unit,
    onResultMessage: (String) -> Unit = {},
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember(context) { Identity.getAuthorizationClient(context) }

    val resolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            runCatching {
                val authResult = client.getAuthorizationResultFromIntent(result.data)
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    scope.launch {
                        GmailRepository.onAccessTokenGranted(token, onPersistEmail)
                        onResultMessage("Gmail connected.")
                    }
                } else {
                    val msg = "Gmail OAuth returned no access token."
                    GmailRepository.reportAuthError(msg)
                    onResultMessage(msg)
                }
            }.onFailure { err ->
                val msg = formatAuthException(err)
                GmailRepository.reportAuthError(msg)
                onResultMessage(msg)
            }
        } else {
            val msg = "Gmail authorization cancelled."
            GmailRepository.reportAuthError(msg)
            onResultMessage(msg)
        }
    }

    return remember(client, context) {
        {
            if (!GmailRepository.isOAuthConfigured(BuildConfig.GOOGLE_WEB_CLIENT_ID)) {
                GmailRepository.reportNotConfigured()
                onResultMessage(GmailRepository.NOT_CONFIGURED_MESSAGE)
            } else {
                val activity = context.findActivityOrNull()
                if (activity == null) {
                    val msg = "Gmail OAuth must be started from an active screen."
                    GmailRepository.reportAuthError(msg)
                    onResultMessage(msg)
                } else {
                    val request = AuthorizationRequest.builder()
                        .setRequestedScopes(
                            listOf(
                                Scope(GmailRepository.GMAIL_METADATA_SCOPE),
                                Scope(GmailRepository.USERINFO_EMAIL_SCOPE),
                            ),
                        )
                        .build()
                    client.authorize(request)
                        .addOnSuccessListener { authResult ->
                            if (authResult.hasResolution()) {
                                val pi = authResult.pendingIntent
                                if (pi != null) {
                                    runCatching {
                                        resolutionLauncher.launch(IntentSenderRequest.Builder(pi).build())
                                    }.onFailure { err ->
                                        val msg = formatAuthException(err)
                                        GmailRepository.reportAuthError(msg)
                                        onResultMessage(msg)
                                    }
                                } else {
                                    val msg = "Google OAuth consent intent unavailable."
                                    GmailRepository.reportAuthError(msg)
                                    onResultMessage(msg)
                                }
                            } else {
                                val token = authResult.accessToken
                                if (!token.isNullOrBlank()) {
                                    scope.launch {
                                        GmailRepository.onAccessTokenGranted(token, onPersistEmail)
                                        onResultMessage("Gmail connected.")
                                    }
                                } else {
                                    val msg = "No Gmail access token returned."
                                    GmailRepository.reportAuthError(msg)
                                    onResultMessage(msg)
                                }
                            }
                        }
                        .addOnFailureListener { err ->
                            val msg = formatAuthException(err)
                            GmailRepository.reportAuthError(msg)
                            onResultMessage(msg)
                        }
                }
            }
        }
    }
}

private fun formatAuthException(t: Throwable): String {
    val api = t as? ApiException
    return when (api?.statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR ->
            "Google OAuth client is not configured for com.reet.reetu2 + this APK signing SHA-1. " +
                "Register the Android OAuth client and enable the Gmail API in Google Cloud Console. " +
                "Meanwhile enable Notification Access for Gmail alerts."
        CommonStatusCodes.SIGN_IN_REQUIRED ->
            "Please add or select a Google account on this device to authorize Gmail."
        CommonStatusCodes.NETWORK_ERROR ->
            "Network error while connecting to Google OAuth."
        else -> "Gmail OAuth unavailable: ${t.message ?: "unknown error"}"
    }
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

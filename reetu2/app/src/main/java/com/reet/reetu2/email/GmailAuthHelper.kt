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
import kotlinx.coroutines.launch

/**
 * Reusable Compose launcher for Google OAuth (`gmail.readonly`) using Play Services
 * [com.google.android.gms.auth.api.identity.AuthorizationClient].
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
                        GmailRepository.onAccessTokenGranted(context, token, onPersistEmail)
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
            val activity = context.findActivityOrNull()
            if (activity == null) {
                val msg = "Gmail OAuth must be started from an active screen."
                GmailRepository.reportAuthError(msg)
                onResultMessage(msg)
            } else {
                val request = AuthorizationRequest.builder()
                    .setRequestedScopes(listOf(Scope(GmailRepository.GMAIL_READONLY_SCOPE)))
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
                                GmailRepository.reportAuthError("Google OAuth consent intent unavailable.")
                            }
                        } else {
                            val token = authResult.accessToken
                            if (!token.isNullOrBlank()) {
                                scope.launch {
                                    GmailRepository.onAccessTokenGranted(context, token, onPersistEmail)
                                    onResultMessage("Gmail connected.")
                                }
                            } else {
                                GmailRepository.reportAuthError("No Gmail access token returned.")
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

private fun formatAuthException(t: Throwable): String {
    val api = t as? ApiException
    return when (api?.statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR ->
            "Google OAuth Client not configured for com.reet.reetu2 + APK SHA-1 in Google Cloud Console. Enable Gmail notifications via Notification Access meanwhile."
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

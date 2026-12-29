package com.reet.reetu2.email

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.reet.reetu2.notifications.LiveNotificationItem
import com.reet.reetu2.notifications.NotificationCategory
import com.reet.reetu2.notifications.NotificationFeedState
import com.reet.reetu2.security.SecretsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

enum class EmailItemSource { OAUTH_API, IMAP_API, NOTIFICATION }

enum class GmailAuthMode { NONE, OAUTH, APP_PASSWORD }

data class GmailEmailItem(
    val id: String,
    val threadId: String,
    val sender: String,
    val subject: String,
    val receivedAtMs: Long,
    val isUnread: Boolean,
    val source: EmailItemSource,
    val pendingIntent: PendingIntent? = null,
    val messageId: String = "",
)

data class GmailPanelState(
    val oauthConnected: Boolean = false,
    val accountEmail: String = "",
    val unreadCount: Int? = null,
    val oauthEmails: List<GmailEmailItem> = emptyList(),
    val loading: Boolean = false,
    val statusError: String? = null,
    val lastSyncMs: Long = 0L,
    val authMode: GmailAuthMode = GmailAuthMode.NONE,
)

/**
 * Pure Kotlin parser for Gmail REST API `format=metadata` responses only
 * (from/subject/date headers, labels and timestamps; bodies are never requested or persisted).
 * Unit-tested on JVM.
 */
object GmailApiParser {

    private const val NOTIF_DEDUPE_WINDOW_MS = 20 * 60_000L

    fun parseUserInfoEmail(json: String): String? = runCatching {
        val obj = JSONObject(json)
        val email = obj.optString("email").ifBlank { obj.optString("emailAddress") }
        email.trim().takeIf { it.isNotBlank() }
    }.getOrNull()

    fun parseLabelUnreadCount(json: String): Int? = runCatching {
        val obj = JSONObject(json)
        if (obj.has("messagesUnread")) obj.optInt("messagesUnread").coerceAtLeast(0)
        else if (obj.has("threadsUnread")) obj.optInt("threadsUnread").coerceAtLeast(0)
        else null
    }.getOrNull()

    fun parseMessageIds(json: String): List<String> = runCatching {
        val arr = JSONObject(json).optJSONArray("messages") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val id = arr.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                if (id.isNotEmpty()) add(id)
            }
        }
    }.getOrDefault(emptyList())

    fun parseMessageMetadata(json: String): GmailEmailItem? = runCatching {
        val obj = JSONObject(json)
        val id = obj.optString("id").trim()
        if (id.isEmpty()) return@runCatching null
        val threadId = obj.optString("threadId").trim().ifEmpty { id }
        val internalDateMs = obj.optString("internalDate").toLongOrNull() ?: 0L

        val labels = obj.optJSONArray("labelIds")
        var unread = false
        if (labels != null) {
            for (i in 0 until labels.length()) {
                if (labels.optString(i) == "UNREAD") {
                    unread = true
                    break
                }
            }
        }

        val headers = obj.optJSONObject("payload")?.optJSONArray("headers")
        var rawFrom = ""
        var subject = ""
        var rawDate = ""
        if (headers != null) {
            for (i in 0 until headers.length()) {
                val h = headers.optJSONObject(i) ?: continue
                when (h.optString("name").lowercase(Locale.ROOT)) {
                    "from" -> rawFrom = h.optString("value")
                    "subject" -> subject = h.optString("value")
                    "date" -> rawDate = h.optString("value")
                }
            }
        }

        val sender = cleanSenderName(rawFrom).ifBlank { "Unknown sender" }
        val cleanSubject = subject.trim().ifBlank { "(No subject)" }
        val receivedMs = if (internalDateMs > 0L) internalDateMs else parseRfc2822Millis(rawDate)

        GmailEmailItem(
            id = id,
            threadId = threadId,
            sender = sender,
            subject = cleanSubject,
            receivedAtMs = receivedMs,
            isUnread = unread,
            source = EmailItemSource.OAUTH_API,
        )
    }.getOrNull()

    fun cleanSenderName(rawFrom: String): String {
        val trimmed = rawFrom.trim()
        if (trimmed.isEmpty()) return ""
        val lt = trimmed.indexOf('<')
        if (lt > 0) {
            val name = trimmed.substring(0, lt).trim().removeSurrounding("\"").trim()
            if (name.isNotEmpty()) return name
        }
        return trimmed.removePrefix("<").removeSuffix(">").trim()
    }

    fun parseRfc2822Millis(raw: String): Long {
        val clean = raw.trim().replace(Regex("\\s*\\([^)]*\\)\\s*$"), "").trim()
        if (clean.isEmpty()) return 0L
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "dd MMM yyyy HH:mm:ss Z",
            "d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, d MMM yyyy HH:mm:ss z",
            "dd MMM yyyy HH:mm:ss z",
            "EEE, dd MMM yyyy HH:mm Z",
        )
        for (pattern in formats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).parse(clean)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }

    /**
     * Maps a privacy-safe notification (sender/title only, no body) to an inbox row.
     * The actual Gmail subject/body is never available from the notification listener.
     */
    fun mapNotificationToEmail(item: LiveNotificationItem): GmailEmailItem = GmailEmailItem(
        id = "notif:${item.key}",
        threadId = "",
        sender = item.title.ifBlank { "Gmail" },
        subject = "New Gmail notification",
        receivedAtMs = item.postTimeMs,
        isUnread = true,
        source = EmailItemSource.NOTIFICATION,
        pendingIntent = item.contentIntent,
    )

    fun mergeEmails(
        oauthEmails: List<GmailEmailItem>,
        notificationFeed: NotificationFeedState,
        showPreviews: Boolean,
    ): List<GmailEmailItem> {
        val notifEmails = notificationFeed.items
            .filter { it.category == NotificationCategory.GMAIL }
            .map { item ->
                val mapped = mapNotificationToEmail(item)
                if (showPreviews) mapped else mapped.copy(subject = "New Gmail notification (hidden)")
            }
        // Drop a generic notification row when the metadata sync already has the same sender nearby.
        val extraNotifs = notifEmails.filterNot { n ->
            oauthEmails.any { o ->
                o.sender.equals(n.sender, ignoreCase = true) &&
                    abs(o.receivedAtMs - n.receivedAtMs) <= NOTIF_DEDUPE_WINDOW_MS
            }
        }
        return (extraNotifs + oauthEmails).sortedByDescending { it.receivedAtMs }
    }
}

/**
 * Coordinates Gmail OAuth (`gmail.metadata` + `userinfo.email` only) and real-time
 * notification-derived Gmail alerts. Access tokens are kept strictly in memory and are
 * wiped on disconnect or process death; nothing is written to disk.
 */
object GmailRepository {

    const val GMAIL_METADATA_SCOPE = "https://www.googleapis.com/auth/gmail.metadata"
    const val USERINFO_EMAIL_SCOPE = "https://www.googleapis.com/auth/userinfo.email"

    private const val GMAIL_API_BASE = "https://gmail.googleapis.com/gmail/v1/users/me"
    private const val USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v3/userinfo"

    /**
     * Pure validation shared with tests for a Google OAuth Web Client ID.
     * Gmail OAuth via Play Services AuthorizationClient does not need this ID
     * (it authorizes against the Android OAuth client + package + signing SHA-1);
     * the Web Client ID is only for optional Google profile Sign-In.
     */
    fun isOAuthConfigured(webClientId: String): Boolean {
        val clean = webClientId.trim()
        return clean.isNotBlank() &&
            clean.endsWith(".apps.googleusercontent.com") &&
            !clean.contains(' ') &&
            !clean.contains('\n')
    }

    private const val GMAIL_IMAP_APP_PASSWORD_KEY = "gmail_imap_app_password"
    private const val OAUTH_EXPIRED_MESSAGE = "Gmail OAuth session expired — tap Connect to re-authorize."

    @Volatile
    private var accessToken: String = ""

    @Volatile
    private var appPassword: String = ""

    @Volatile
    private var appPasswordEmail: String = ""

    @Volatile
    private var authMode: GmailAuthMode = GmailAuthMode.NONE

    @Volatile
    private var appContext: Context? = null

    private val _state = MutableStateFlow(GmailPanelState())
    val state: StateFlow<GmailPanelState> = _state.asStateFlow()

    @Volatile
    private var runtimePackageName: String = "com.reet.reetu2"

    @Volatile
    private var runtimeSigningSha1: String = ""

    fun formatCertSha1(certBytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(certBytes)
        return digest.joinToString(":") { b -> "%02X".format(b.toInt() and 0xFF) }
    }

    fun apkSigningSha1(context: android.content.Context): String {
        runtimePackageName = context.packageName.ifBlank { "com.reet.reetu2" }
        val sha1 = runCatching {
            val flags = android.content.pm.PackageManager.PackageInfoFlags.of(
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES.toLong(),
            )
            val info = context.packageManager.getPackageInfo(context.packageName, flags)
            val signer = info.signingInfo?.apkContentsSigners?.firstOrNull()
                ?: info.signingInfo?.signingCertificateHistory?.firstOrNull()
            signer?.toByteArray()?.let(::formatCertSha1).orEmpty()
        }.getOrDefault("")
        if (sha1.isNotBlank()) {
            runtimeSigningSha1 = sha1
        }
        return runtimeSigningSha1
    }

    fun developerErrorMessage(context: android.content.Context? = null): String {
        if (context != null) {
            apkSigningSha1(context)
        }
        val shaPart = runtimeSigningSha1.takeIf { it.isNotBlank() }?.let { " with SHA-1 $it" }
            ?: " + this APK signing SHA-1"
        return "Google Play Services rejected Gmail OAuth (DEVELOPER_ERROR). " +
            "Register an Android OAuth 2.0 client in Google Cloud Console for $runtimePackageName$shaPart " +
            "and enable the Gmail API (copy both in Settings -> Account & Agents -> Sign in / profile). Meanwhile use Notification Access."
    }

    fun effectiveGoogleWebClientId(buildConfigId: String, customId: String): String {
        val custom = customId.trim()
        if (isOAuthConfigured(custom)) return custom
        val build = buildConfigId.trim()
        if (isOAuthConfigured(build)) return build
        return ""
    }

    /** Restores only the saved email label; OAuth tokens are never restored from disk. */
    fun loadInitialSession(savedEmail: String) {
        val connected = accessToken.isNotBlank() ||
            (appPassword.isNotBlank() && appPasswordEmail.isNotBlank())
        val mode = when {
            accessToken.isNotBlank() -> GmailAuthMode.OAUTH
            appPassword.isNotBlank() && appPasswordEmail.isNotBlank() -> GmailAuthMode.APP_PASSWORD
            else -> GmailAuthMode.NONE
        }
        authMode = mode
        _state.value = _state.value.copy(
            oauthConnected = connected,
            authMode = mode,
            accountEmail = if (connected) _state.value.accountEmail.ifBlank { savedEmail } else savedEmail,
            statusError = null,
        )
    }

    /**
     * Restores a remembered App Password (Android Keystore-encrypted) if one was saved,
     * or falls back to the memory-only OAuth session state. OAuth access tokens are never persisted.
     */
    suspend fun restoreSession(
        context: Context,
        savedEmail: String,
        onPersistEmail: (suspend (String) -> Unit)? = null,
    ) {
        appContext = context.applicationContext
        val cleanEmail = savedEmail.trim()
        if (authMode == GmailAuthMode.APP_PASSWORD &&
            appPassword.isNotBlank() &&
            appPasswordEmail == cleanEmail &&
            _state.value.oauthConnected
        ) {
            return
        }
        if (accessToken.isNotBlank() && _state.value.oauthConnected) {
            loadInitialSession(cleanEmail)
            return
        }
        val storedPassword = withContext(Dispatchers.IO) {
            runCatching {
                SecretsStore(context.applicationContext).get(GMAIL_IMAP_APP_PASSWORD_KEY)
            }.getOrDefault("")
        }
        if (storedPassword.isNotBlank() && cleanEmail.isNotBlank()) {
            accessToken = ""
            appPassword = storedPassword
            appPasswordEmail = cleanEmail
            authMode = GmailAuthMode.APP_PASSWORD
            _state.value = _state.value.copy(
                oauthConnected = true,
                accountEmail = cleanEmail,
                authMode = GmailAuthMode.APP_PASSWORD,
                statusError = null,
            )
            refreshEmails(onPersistEmail = onPersistEmail)
        } else {
            loadInitialSession(cleanEmail)
        }
    }

    suspend fun onAccessTokenGranted(
        accessToken: String,
        onPersistEmail: suspend (String) -> Unit,
    ) {
        val clean = accessToken.trim()
        if (clean.isBlank()) return
        this.accessToken = clean
        appPassword = ""
        appPasswordEmail = ""
        authMode = GmailAuthMode.OAUTH
        appContext?.let { ctx ->
            withContext(Dispatchers.IO) {
                runCatching { SecretsStore(ctx).remove(GMAIL_IMAP_APP_PASSWORD_KEY) }
            }
        }
        _state.value = _state.value.copy(
            oauthConnected = true,
            authMode = GmailAuthMode.OAUTH,
            statusError = null,
        )
        refreshEmails(onPersistEmail = onPersistEmail)
    }

    /**
     * Connects Gmail using a 16-character Google App Password over IMAP/TLS (no Google Cloud
     * Console setup). Metadata-only: only sender/subject/date/message-id headers, flags and
     * unread count are requested. On success the app password is stored encrypted with
     * Android Keystore via SecretsStore and removed by disconnect().
     */
    suspend fun connectWithAppPassword(
        context: Context,
        email: String,
        rawAppPassword: String,
        onPersistEmail: suspend (String) -> Unit,
    ): Boolean {
        val cleanEmail = email.trim()
        val cleanPassword = GmailImapClient.normalizeAppPassword(rawAppPassword)
        val validation = GmailImapClient.validateCredentials(cleanEmail, cleanPassword)
        if (validation != null) {
            reportAuthError(validation)
            return false
        }
        appContext = context.applicationContext
        _state.value = _state.value.copy(loading = true, statusError = null)
        val result = withContext(Dispatchers.IO) {
            GmailImapClient.fetchInboxMetadata(cleanEmail, cleanPassword)
        }
        return when (result) {
            is GmailImapClient.ImapFetchResult.Success -> {
                accessToken = ""
                appPassword = cleanPassword
                appPasswordEmail = cleanEmail
                authMode = GmailAuthMode.APP_PASSWORD
                withContext(Dispatchers.IO) {
                    runCatching {
                        SecretsStore(context.applicationContext).put(GMAIL_IMAP_APP_PASSWORD_KEY, cleanPassword)
                    }
                }
                _state.value = GmailPanelState(
                    oauthConnected = true,
                    authMode = GmailAuthMode.APP_PASSWORD,
                    accountEmail = cleanEmail,
                    unreadCount = result.unreadCount,
                    oauthEmails = result.items,
                    loading = false,
                    statusError = null,
                    lastSyncMs = System.currentTimeMillis(),
                )
                onPersistEmail(cleanEmail)
                true
            }
            is GmailImapClient.ImapFetchResult.AuthFailure -> {
                appPassword = ""
                appPasswordEmail = ""
                authMode = GmailAuthMode.NONE
                withContext(Dispatchers.IO) {
                    runCatching {
                        SecretsStore(context.applicationContext).remove(GMAIL_IMAP_APP_PASSWORD_KEY)
                    }
                }
                _state.value = _state.value.copy(
                    oauthConnected = false,
                    authMode = GmailAuthMode.NONE,
                    loading = false,
                    statusError = result.message,
                )
                false
            }
            is GmailImapClient.ImapFetchResult.Failure -> {
                _state.value = _state.value.copy(
                    loading = false,
                    statusError = result.message,
                )
                false
            }
        }
    }

    fun reportAuthError(message: String) {
        _state.value = _state.value.copy(
            loading = false,
            statusError = message,
        )
    }

    suspend fun disconnect(onClearEmail: suspend () -> Unit) {
        accessToken = ""
        appPassword = ""
        appPasswordEmail = ""
        authMode = GmailAuthMode.NONE
        val ctx = appContext
        if (ctx != null) {
            withContext(Dispatchers.IO) {
                runCatching { SecretsStore(ctx).remove(GMAIL_IMAP_APP_PASSWORD_KEY) }
            }
        }
        onClearEmail()
        _state.value = GmailPanelState()
    }

    suspend fun refreshEmails(
        onPersistEmail: (suspend (String) -> Unit)? = null,
    ) {
        val token = accessToken
        val imapEmail = appPasswordEmail
        val imapPassword = appPassword
        val usingOAuth = token.isNotBlank()
        if (!usingOAuth && (imapPassword.isBlank() || imapEmail.isBlank())) {
            _state.value = _state.value.copy(
                oauthConnected = false,
                authMode = GmailAuthMode.NONE,
                loading = false,
            )
            return
        }
        _state.value = _state.value.copy(loading = true, statusError = null)
        val outcome = withContext(Dispatchers.IO) {
            if (usingOAuth) {
                fetchInboxMetadata(token)
            } else {
                when (val result = GmailImapClient.fetchInboxMetadata(imapEmail, imapPassword)) {
                    is GmailImapClient.ImapFetchResult.Success -> FetchOutcome.Success(
                        email = result.email,
                        unreadCount = result.unreadCount,
                        items = result.items,
                    )
                    is GmailImapClient.ImapFetchResult.AuthFailure -> FetchOutcome.Unauthorized(
                        "Gmail App Password was rejected or revoked — create a new App Password and reconnect.",
                    )
                    is GmailImapClient.ImapFetchResult.Failure -> FetchOutcome.Failure(result.message)
                }
            }
        }
        when (outcome) {
            is FetchOutcome.Success -> {
                if (outcome.email.isNotBlank() && onPersistEmail != null) {
                    onPersistEmail(outcome.email)
                }
                _state.value = GmailPanelState(
                    oauthConnected = true,
                    authMode = if (usingOAuth) GmailAuthMode.OAUTH else GmailAuthMode.APP_PASSWORD,
                    accountEmail = outcome.email.ifBlank { _state.value.accountEmail },
                    unreadCount = outcome.unreadCount,
                    oauthEmails = outcome.items,
                    loading = false,
                    statusError = null,
                    lastSyncMs = System.currentTimeMillis(),
                )
            }
            is FetchOutcome.Unauthorized -> {
                if (usingOAuth) {
                    accessToken = ""
                    authMode = GmailAuthMode.NONE
                    _state.value = _state.value.copy(
                        oauthConnected = false,
                        authMode = GmailAuthMode.NONE,
                        loading = false,
                        statusError = outcome.message,
                    )
                } else {
                    appPassword = ""
                    appPasswordEmail = ""
                    authMode = GmailAuthMode.NONE
                    val ctx = appContext
                    if (ctx != null) {
                        withContext(Dispatchers.IO) {
                            runCatching { SecretsStore(ctx).remove(GMAIL_IMAP_APP_PASSWORD_KEY) }
                        }
                    }
                    _state.value = _state.value.copy(
                        oauthConnected = false,
                        authMode = GmailAuthMode.NONE,
                        loading = false,
                        statusError = outcome.message,
                    )
                }
            }
            is FetchOutcome.Failure -> {
                _state.value = _state.value.copy(
                    loading = false,
                    statusError = outcome.message,
                )
            }
        }
    }

    fun openEmail(context: Context, item: GmailEmailItem): Boolean {
        val pi = item.pendingIntent
        if (pi != null) {
            val sent = runCatching {
                pi.send()
                true
            }.getOrDefault(false)
            if (sent) return true
        }
        val urlThreadId = if (item.source == EmailItemSource.IMAP_API) {
            item.threadId.toULongOrNull()?.toString(16) ?: item.threadId
        } else {
            item.threadId
        }
        val urls = buildList {
            if (urlThreadId.isNotBlank()) {
                add("https://mail.google.com/mail/u/0/#inbox/${Uri.encode(urlThreadId)}")
            }
            if (item.messageId.isNotBlank()) {
                add("https://mail.google.com/mail/u/0/#search/${Uri.encode("rfc822msgid:${item.messageId}")}")
            }
        }
        for (url in urls) {
            val uri = Uri.parse(url)
            val gmailTargeted = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.google.android.gm")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(gmailTargeted); true }.getOrDefault(false)) return true
            val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(browserIntent); true }.getOrDefault(false)) return true
        }
        val launchGmail = context.packageManager.getLaunchIntentForPackage("com.google.android.gm")?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        return runCatching { context.startActivity(launchGmail); true }.getOrDefault(false)
    }

    private sealed class FetchOutcome {
        data class Success(
            val email: String,
            val unreadCount: Int?,
            val items: List<GmailEmailItem>,
        ) : FetchOutcome()

        data class Unauthorized(val message: String) : FetchOutcome()
        data class Failure(val message: String) : FetchOutcome()
    }

    private fun fetchInboxMetadata(token: String): FetchOutcome {
        return try {
            val userRes = httpGet(USERINFO_ENDPOINT, token)
            if (userRes.first == 401) return FetchOutcome.Unauthorized(OAUTH_EXPIRED_MESSAGE)
            val email = if (userRes.first in 200..299) {
                GmailApiParser.parseUserInfoEmail(userRes.second).orEmpty()
            } else {
                ""
            }

            val labelRes = httpGet("$GMAIL_API_BASE/labels/INBOX", token)
            if (labelRes.first == 401) return FetchOutcome.Unauthorized(OAUTH_EXPIRED_MESSAGE)
            val unreadCount = if (labelRes.first in 200..299) {
                GmailApiParser.parseLabelUnreadCount(labelRes.second)
            } else {
                null
            }

            // gmail.metadata scope does not allow `q`; filter by labelId + metadata format only.
            val listRes = httpGet("$GMAIL_API_BASE/messages?labelIds=INBOX&maxResults=6", token)
            if (listRes.first == 401) return FetchOutcome.Unauthorized(OAUTH_EXPIRED_MESSAGE)
            if (listRes.first !in 200..299) {
                return FetchOutcome.Failure("Unable to list inbox metadata (HTTP ${listRes.first})")
            }

            val ids = GmailApiParser.parseMessageIds(listRes.second)
            val items = ids.mapNotNull { id ->
                val url = "$GMAIL_API_BASE/messages/$id?format=metadata" +
                    "&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date"
                val msgRes = httpGet(url, token)
                when {
                    msgRes.first == 401 -> return FetchOutcome.Unauthorized(OAUTH_EXPIRED_MESSAGE)
                    msgRes.first in 200..299 -> GmailApiParser.parseMessageMetadata(msgRes.second)
                    else -> null
                }
            }
            FetchOutcome.Success(email = email, unreadCount = unreadCount, items = items)
        } catch (e: Exception) {
            FetchOutcome.Failure("Gmail sync failed: ${e.message ?: "network error"}")
        }
    }

    private fun httpGet(url: String, token: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            conn.disconnect()
        }
    }
}

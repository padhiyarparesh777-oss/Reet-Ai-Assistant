package com.reet.reetu2.email

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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

enum class EmailItemSource { OAUTH_API, NOTIFICATION }

data class GmailEmailItem(
    val id: String,
    val threadId: String,
    val sender: String,
    val subject: String,
    val receivedAtMs: Long,
    val isUnread: Boolean,
    val source: EmailItemSource,
    val pendingIntent: PendingIntent? = null,
)

data class GmailPanelState(
    val oauthConnected: Boolean = false,
    val accountEmail: String = "",
    val unreadCount: Int? = null,
    val oauthEmails: List<GmailEmailItem> = emptyList(),
    val loading: Boolean = false,
    val statusError: String? = null,
    val lastSyncMs: Long = 0L,
)

/**
 * Pure Kotlin parser for Gmail REST API responses (`format=metadata` only;
 * email bodies are never requested or persisted). Unit-tested on JVM.
 */
object GmailApiParser {

    fun parseProfileEmail(json: String): String? = runCatching {
        JSONObject(json).optString("emailAddress").trim().takeIf { it.isNotBlank() }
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
        val clean = raw.trim()
        if (clean.isEmpty()) return 0L
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
        )
        for (pattern in formats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).parse(clean)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }

    fun mapNotificationToEmail(item: LiveNotificationItem): GmailEmailItem = GmailEmailItem(
        id = "notif:${item.key}",
        threadId = "",
        sender = item.title.ifBlank { "Gmail" },
        subject = item.preview.ifBlank { item.title },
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
        if (oauthEmails.isEmpty()) return notifEmails
        val existingTitles = oauthEmails.map { it.subject.lowercase(Locale.ROOT) }.toSet()
        val extraNotifs = notifEmails.filterNot { n ->
            n.subject.lowercase(Locale.ROOT) in existingTitles
        }
        return (extraNotifs + oauthEmails).sortedByDescending { it.receivedAtMs }
    }
}

/**
 * Coordinates Gmail OAuth (`gmail.readonly` metadata-only queries) and real-time Gmail notifications.
 * Access tokens live only in AES-GCM encrypted [SecretsStore] and are wiped on disconnect.
 */
object GmailRepository {

    const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
    private const val GMAIL_API_BASE = "https://gmail.googleapis.com/gmail/v1/users/me"

    private val _state = MutableStateFlow(GmailPanelState())
    val state: StateFlow<GmailPanelState> = _state.asStateFlow()

    fun loadInitialSession(context: Context, savedEmail: String) {
        val token = SecretsStore(context).get(SecretsStore.KEY_GMAIL_ACCESS_TOKEN)
        if (token.isNotBlank() && savedEmail.isNotBlank()) {
            _state.value = _state.value.copy(
                oauthConnected = true,
                accountEmail = savedEmail,
            )
        }
    }

    suspend fun onAccessTokenGranted(
        context: Context,
        accessToken: String,
        onPersistEmail: suspend (String) -> Unit,
    ) {
        val clean = accessToken.trim()
        if (clean.isBlank()) return
        withContext(Dispatchers.IO) {
            SecretsStore(context).put(SecretsStore.KEY_GMAIL_ACCESS_TOKEN, clean)
        }
        _state.value = _state.value.copy(
            oauthConnected = true,
            statusError = null,
        )
        refreshEmails(context, onPersistEmail = onPersistEmail)
    }

    fun reportAuthError(message: String) {
        _state.value = _state.value.copy(
            loading = false,
            statusError = message,
        )
    }

    suspend fun disconnect(context: Context, onClearEmail: suspend () -> Unit) {
        withContext(Dispatchers.IO) {
            SecretsStore(context).remove(SecretsStore.KEY_GMAIL_ACCESS_TOKEN)
        }
        onClearEmail()
        _state.value = GmailPanelState()
    }

    suspend fun refreshEmails(
        context: Context,
        onPersistEmail: (suspend (String) -> Unit)? = null,
    ) {
        val token = withContext(Dispatchers.IO) {
            SecretsStore(context).get(SecretsStore.KEY_GMAIL_ACCESS_TOKEN)
        }
        if (token.isBlank()) {
            _state.value = _state.value.copy(oauthConnected = false, loading = false)
            return
        }
        _state.value = _state.value.copy(loading = true, statusError = null)
        val outcome = withContext(Dispatchers.IO) { fetchInboxMetadata(token) }
        when (outcome) {
            is FetchOutcome.Success -> {
                if (outcome.email.isNotBlank() && onPersistEmail != null) {
                    onPersistEmail(outcome.email)
                }
                _state.value = GmailPanelState(
                    oauthConnected = true,
                    accountEmail = outcome.email.ifBlank { _state.value.accountEmail },
                    unreadCount = outcome.unreadCount,
                    oauthEmails = outcome.items,
                    loading = false,
                    statusError = null,
                    lastSyncMs = System.currentTimeMillis(),
                )
            }
            is FetchOutcome.Unauthorized -> {
                withContext(Dispatchers.IO) {
                    SecretsStore(context).remove(SecretsStore.KEY_GMAIL_ACCESS_TOKEN)
                }
                _state.value = _state.value.copy(
                    oauthConnected = false,
                    loading = false,
                    statusError = "Gmail OAuth session expired — tap Connect to re-authorize.",
                )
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
        if (item.threadId.isNotBlank()) {
            val uri = Uri.parse("https://mail.google.com/mail/u/0/#inbox/${Uri.encode(item.threadId)}")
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

        data object Unauthorized : FetchOutcome()
        data class Failure(val message: String) : FetchOutcome()
    }

    private fun fetchInboxMetadata(token: String): FetchOutcome {
        return try {
            val profileRes = httpGet("$GMAIL_API_BASE/profile", token)
            if (profileRes.first == 401) return FetchOutcome.Unauthorized
            if (profileRes.first !in 200..299) {
                return FetchOutcome.Failure("Gmail API error HTTP ${profileRes.first}")
            }
            val email = GmailApiParser.parseProfileEmail(profileRes.second).orEmpty()

            val labelRes = httpGet("$GMAIL_API_BASE/labels/INBOX", token)
            val unreadCount = if (labelRes.first in 200..299) {
                GmailApiParser.parseLabelUnreadCount(labelRes.second)
            } else {
                null
            }

            val listRes = httpGet("$GMAIL_API_BASE/messages?q=in:inbox&maxResults=8", token)
            if (listRes.first == 401) return FetchOutcome.Unauthorized
            if (listRes.first !in 200..299) {
                return FetchOutcome.Failure("Unable to list inbox messages (HTTP ${listRes.first})")
            }

            val ids = GmailApiParser.parseMessageIds(listRes.second)
            val items = ids.mapNotNull { id ->
                val url = "$GMAIL_API_BASE/messages/$id?format=metadata" +
                    "&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date"
                val msgRes = httpGet(url, token)
                if (msgRes.first in 200..299) {
                    GmailApiParser.parseMessageMetadata(msgRes.second)
                } else {
                    null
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

package com.reet.reetu2.notifications

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class NotificationCategory(val label: String) {
    GMAIL("Gmail"),
    WHATSAPP("WhatsApp"),
    INSTAGRAM("Instagram"),
    TELEGRAM("Telegram"),
    SYSTEM("System"),
    OTHER("App"),
}

/**
 * Privacy-safe live notification entry: only app/package, sender/title (sanitized),
 * post time, keys and the original content PendingIntent are retained.
 * Message bodies, snippets, OTPs and other notification content are never read or stored.
 */
data class LiveNotificationItem(
    val key: String,
    val packageName: String,
    val category: NotificationCategory,
    val appName: String,
    val title: String,
    val postTimeMs: Long,
    val isOngoing: Boolean = false,
    val contentIntent: PendingIntent? = null,
)

data class NotificationFeedState(
    val listenerConnected: Boolean = false,
    val items: List<LiveNotificationItem> = emptyList(),
    val lastUpdatedMs: Long = 0L,
) {
    val gmailCount: Int get() = items.count { it.category == NotificationCategory.GMAIL }
}

/**
 * Pure Kotlin mapper & filter for Android StatusBarNotification data so
 * categorization, noise filtering and title sanitization are unit-tested on JVM.
 * Never reads EXTRA_TEXT / EXTRA_BIG_TEXT / EXTRA_TEXT_LINES / EXTRA_MESSAGES.
 */
object NotificationFeedMapper {

    private val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    private val GMAIL_PACKAGES = setOf("com.google.android.gm")
    private val INSTAGRAM_PACKAGES = setOf("com.instagram.android")
    private val TELEGRAM_PACKAGES = setOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram",
    )

    const val SENSITIVE_ALERT_TITLE = "Sensitive alert"
    const val MAX_TITLE_LENGTH = 80

    private val SENSITIVE_TITLE_REGEX = Regex(
        "(?i)\\b(" +
            "otp|one[-\\s]?time\\s?(code|password|pin)?|password|passcode|pin|cvv|" +
            "verification\\s?(code|link)?|verify|2fa|two[-\\s]?factor|" +
            "login\\s?code|security\\s?code|recovery\\s?code|reset\\s?code" +
            ")\\b",
    )

    fun categorize(packageName: String): NotificationCategory = when {
        packageName in GMAIL_PACKAGES -> NotificationCategory.GMAIL
        packageName in WHATSAPP_PACKAGES -> NotificationCategory.WHATSAPP
        packageName in INSTAGRAM_PACKAGES -> NotificationCategory.INSTAGRAM
        packageName in TELEGRAM_PACKAGES -> NotificationCategory.TELEGRAM
        packageName == "android" || packageName.startsWith("com.android.settings") ->
            NotificationCategory.SYSTEM
        else -> NotificationCategory.OTHER
    }

    /**
     * Sanitizes notification title/sender text: collapses whitespace to a single line,
     * redacts sensitive OTP/password/PIN style headings, and caps the display length.
     */
    fun sanitizeTitle(raw: CharSequence?): String {
        val singleLine = raw?.toString().orEmpty()
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (singleLine.isEmpty()) return ""
        if (SENSITIVE_TITLE_REGEX.containsMatchIn(singleLine)) return SENSITIVE_ALERT_TITLE
        return singleLine.take(MAX_TITLE_LENGTH)
    }

    fun shouldIgnore(
        packageName: String,
        selfPackageName: String,
        isOngoing: Boolean,
        isGroupSummary: Boolean,
        title: String,
        hasContentIntent: Boolean,
    ): Boolean {
        if (packageName.isBlank() || packageName == selfPackageName) return true
        if (isGroupSummary) return true
        if (isOngoing) return true
        if (!hasContentIntent) return true
        if (title.isBlank()) return true
        return false
    }

    fun defaultAppName(packageName: String, resolvedLabel: String?): String {
        val clean = resolvedLabel?.trim().orEmpty()
        if (clean.isNotEmpty()) return clean
        return when (categorize(packageName)) {
            NotificationCategory.GMAIL -> "Gmail"
            NotificationCategory.WHATSAPP -> "WhatsApp"
            NotificationCategory.INSTAGRAM -> "Instagram"
            NotificationCategory.TELEGRAM -> "Telegram"
            NotificationCategory.SYSTEM -> "System"
            NotificationCategory.OTHER -> packageName.substringAfterLast('.').replaceFirstChar {
                it.titlecase(Locale.ROOT)
            }
        }
    }
}

/**
 * In-memory reactive bus of active notifications captured by [ReetNotificationListenerService]
 * strictly after explicit Android Notification Access is granted.
 * Nothing is written to disk and all entries clear immediately when access is revoked or disabled.
 */
object NotificationFeedBus {

    private const val MAX_ITEMS = 40

    private val lock = Any()
    private val itemsMap = linkedMapOf<String, LiveNotificationItem>()
    private val _state = MutableStateFlow(NotificationFeedState())
    val state: StateFlow<NotificationFeedState> = _state.asStateFlow()

    @Volatile
    var feedEnabled: Boolean = true
        private set

    fun setFeedEnabled(enabled: Boolean) {
        feedEnabled = enabled
        if (!enabled) {
            clear()
        }
    }

    fun setListenerConnected(connected: Boolean) {
        if (!connected) {
            synchronized(lock) {
                itemsMap.clear()
                _state.value = NotificationFeedState(listenerConnected = false, items = emptyList())
            }
        } else {
            synchronized(lock) {
                _state.value = _state.value.copy(listenerConnected = true)
            }
        }
    }

    fun replaceAll(context: Context, notifications: Array<StatusBarNotification>?) {
        if (!feedEnabled) {
            clear()
            return
        }
        val mapped = notifications.orEmpty().mapNotNull { toItem(context, it) }
        synchronized(lock) {
            itemsMap.clear()
            mapped.sortedByDescending { it.postTimeMs }.take(MAX_ITEMS).forEach {
                itemsMap[it.key] = it
            }
            publishLocked(connected = true)
        }
    }

    fun upsert(context: Context, sbn: StatusBarNotification?) {
        if (!feedEnabled || sbn == null) return
        val item = toItem(context, sbn) ?: return
        synchronized(lock) {
            itemsMap[item.key] = item
            if (itemsMap.size > MAX_ITEMS) {
                val sorted = itemsMap.values.sortedByDescending { it.postTimeMs }.take(MAX_ITEMS)
                itemsMap.clear()
                sorted.forEach { itemsMap[it.key] = it }
            }
            publishLocked(connected = true)
        }
    }

    fun remove(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        synchronized(lock) {
            if (itemsMap.remove(key) != null) {
                publishLocked(connected = _state.value.listenerConnected)
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            itemsMap.clear()
            _state.value = _state.value.copy(items = emptyList(), lastUpdatedMs = System.currentTimeMillis())
        }
    }

    fun openNotification(context: Context, item: LiveNotificationItem): Boolean {
        val pi = item.contentIntent
        if (pi != null) {
            val sent = runCatching {
                pi.send()
                true
            }.getOrDefault(false)
            if (sent) return true
        }
        val launch = context.packageManager.getLaunchIntentForPackage(item.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launch)
            true
        }.getOrDefault(false)
    }

    private fun publishLocked(connected: Boolean) {
        val sorted = itemsMap.values.sortedByDescending { it.postTimeMs }
        _state.value = NotificationFeedState(
            listenerConnected = connected,
            items = sorted,
            lastUpdatedMs = System.currentTimeMillis(),
        )
    }

    private fun toItem(context: Context, sbn: StatusBarNotification): LiveNotificationItem? {
        val pkg = sbn.packageName.orEmpty()
        val notif = sbn.notification ?: return null
        val extras = notif.extras
        val isOngoing = (notif.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (notif.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val isGroupSummary = (notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0

        // Strictly title/sender only — never read EXTRA_TEXT, EXTRA_BIG_TEXT,
        // EXTRA_TEXT_LINES, EXTRA_MESSAGES or any body/snippet extras.
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)
            ?: extras?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
        val title = NotificationFeedMapper.sanitizeTitle(rawTitle)
        val contentIntent = notif.contentIntent

        if (NotificationFeedMapper.shouldIgnore(
                packageName = pkg,
                selfPackageName = context.packageName,
                isOngoing = isOngoing,
                isGroupSummary = isGroupSummary,
                title = title,
                hasContentIntent = contentIntent != null,
            )
        ) {
            return null
        }

        val resolvedLabel = resolveAppLabel(context.packageManager, pkg)
        val appName = NotificationFeedMapper.defaultAppName(pkg, resolvedLabel)
        return LiveNotificationItem(
            key = sbn.key,
            packageName = pkg,
            category = NotificationFeedMapper.categorize(pkg),
            appName = appName,
            title = title,
            postTimeMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            isOngoing = isOngoing,
            contentIntent = contentIntent,
        )
    }

    private fun resolveAppLabel(pm: PackageManager, packageName: String): String? = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, 0)
        }
        pm.getApplicationLabel(info)?.toString()
    }.getOrNull()
}

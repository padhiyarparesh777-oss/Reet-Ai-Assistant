package com.reet.reetu2.notifications

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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

data class LiveNotificationItem(
    val key: String,
    val packageName: String,
    val category: NotificationCategory,
    val appName: String,
    val title: String,
    val preview: String,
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
 * categorization, noise filtering, and preview extraction are unit-tested on JVM.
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
    private val NOISE_PACKAGES = setOf(
        "com.android.systemui",
        "com.google.android.gms",
        "com.android.providers.downloads",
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

    fun shouldIgnore(
        packageName: String,
        selfPackageName: String,
        isOngoing: Boolean,
        isGroupSummary: Boolean,
        title: String,
        preview: String,
    ): Boolean {
        if (packageName.isBlank() || packageName == selfPackageName) return true
        if (isGroupSummary) return true
        if (isOngoing && packageName in NOISE_PACKAGES) return true
        if (isOngoing && categorize(packageName) == NotificationCategory.OTHER) return true
        if (title.isBlank() && preview.isBlank()) return true
        return false
    }

    fun extractBestPreview(
        text: CharSequence?,
        bigText: CharSequence?,
        subText: CharSequence?,
        textLines: Array<CharSequence>?,
        messagingLine: String?,
    ): String {
        val candidates = listOf(
            messagingLine,
            textLines?.lastOrNull()?.toString(),
            bigText?.toString(),
            text?.toString(),
            subText?.toString(),
        )
        return candidates
            .firstOrNull { !it.isNullOrBlank() }
            ?.trim()
            ?.replace('\n', ' ')
            ?.replace(Regex("""\s+"""), " ")
            ?.take(220)
            .orEmpty()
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
        val extras = notif.extras ?: Bundle.EMPTY
        val isOngoing = (notif.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (notif.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val isGroupSummary = (notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
            ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()
            ?: ""

        val messagingLine = extractLatestMessagingLine(extras)
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        val preview = NotificationFeedMapper.extractBestPreview(
            text = extras.getCharSequence(Notification.EXTRA_TEXT),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT),
            textLines = textLines,
            messagingLine = messagingLine,
        )

        if (NotificationFeedMapper.shouldIgnore(
                packageName = pkg,
                selfPackageName = context.packageName,
                isOngoing = isOngoing,
                isGroupSummary = isGroupSummary,
                title = title,
                preview = preview,
            )
        ) {
            return null
        }

        val resolvedLabel = resolveAppLabel(context.packageManager, pkg)
        val appName = NotificationFeedMapper.defaultAppName(pkg, resolvedLabel)
        val displayTitle = title.ifBlank { appName }
        return LiveNotificationItem(
            key = sbn.key,
            packageName = pkg,
            category = NotificationFeedMapper.categorize(pkg),
            appName = appName,
            title = displayTitle,
            preview = preview.ifBlank { displayTitle },
            postTimeMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            isOngoing = isOngoing,
            contentIntent = notif.contentIntent,
        )
    }

    @Suppress("DEPRECATION")
    private fun extractLatestMessagingLine(extras: Bundle): String? {
        val rawMsgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
        } else {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.filterIsInstance<Bundle>()?.toTypedArray()
        } ?: return null
        val last = rawMsgs.lastOrNull() ?: return null
        val sender = last.getCharSequence("sender")?.toString()?.trim().orEmpty()
        val text = last.getCharSequence("text")?.toString()?.trim().orEmpty()
        return when {
            sender.isNotEmpty() && text.isNotEmpty() -> "$sender: $text"
            text.isNotEmpty() -> text
            else -> null
        }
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

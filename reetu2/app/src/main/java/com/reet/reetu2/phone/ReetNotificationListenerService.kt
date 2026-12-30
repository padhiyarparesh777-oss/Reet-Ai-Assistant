package com.reet.reetu2.phone

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.notifications.NotificationFeedBus

/**
 * Enables sanctioned MediaSession discovery and real-time notification feed updates
 * via Android Notification access (only when explicitly enabled by the user).
 */
class ReetNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationFeedBus.setListenerConnected(true)
        GuardianLog.info(
            component = GuardianComponent.NOTIFICATION,
            message = "Notification listener connected",
        )
        runCatching { NotificationFeedBus.replaceAll(applicationContext, activeNotifications) }
            .onFailure {
                GuardianLog.error(
                    component = GuardianComponent.NOTIFICATION,
                    message = "Failed to read active notifications",
                    throwable = it,
                )
            }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        NotificationFeedBus.setListenerConnected(false)
        GuardianLog.warning(
            component = GuardianComponent.NOTIFICATION,
            message = "Notification listener disconnected",
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        runCatching { NotificationFeedBus.upsert(applicationContext, sbn) }
            .onFailure {
                GuardianLog.error(
                    component = GuardianComponent.NOTIFICATION,
                    message = "Failed to process posted notification",
                    throwable = it,
                    detail = "Package: ${sbn?.packageName.orEmpty()}",
                )
            }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        runCatching { NotificationFeedBus.remove(sbn) }
            .onFailure {
                GuardianLog.warning(
                    component = GuardianComponent.NOTIFICATION,
                    message = "Failed to process removed notification",
                    throwable = it,
                )
            }
    }
}

object MediaSessionBridge {
    data class SessionInfo(
        val packageName: String,
        val title: String,
        val artist: String,
        val state: Int,
    ) {
        val isPlaying: Boolean get() = state == PlaybackState.STATE_PLAYING
        val stateLabel: String
            get() = when (state) {
                PlaybackState.STATE_PLAYING -> "Playing"
                PlaybackState.STATE_PAUSED -> "Paused"
                PlaybackState.STATE_STOPPED -> "Stopped"
                PlaybackState.STATE_BUFFERING -> "Buffering"
                PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING -> "Seeking"
                PlaybackState.STATE_NONE -> "Idle"
                else -> "Ready"
            }
        val displayLine: String
            get() = buildString {
                if (title.isNotBlank()) append(title) else append("Unknown track")
                if (artist.isNotBlank()) append(" — ").append(artist)
            }
    }

    data class ControlResult(
        val session: SessionInfo,
        val transportWorked: Boolean,
    )

    fun isListenerEnabled(context: Context): Boolean = runCatching {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }.getOrDefault(false)

    fun activeControllers(context: Context): List<MediaController> {
        if (!isListenerEnabled(context)) return emptyList()
        return runCatching {
            val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return emptyList()
            val component = ComponentName(context, ReetNotificationListenerService::class.java)
            manager.getActiveSessions(component)
                ?.sortedByDescending { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    fun currentController(context: Context): MediaController? = activeControllers(context).firstOrNull()

    fun infoOf(controller: MediaController): SessionInfo {
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: controller.sessionActivity?.toString().orEmpty()
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        return SessionInfo(
            packageName = controller.packageName.orEmpty(),
            title = title.orEmpty(),
            artist = artist.orEmpty(),
            state = controller.playbackState?.state ?: PlaybackState.STATE_NONE,
        )
    }

    fun currentInfo(context: Context): SessionInfo? =
        currentController(context)?.let { infoOf(it) }

    /**
     * Sends a transport command to the active media session. Returns null when no
     * media session is available (caller may fall back to dispatchMediaKeyEvent).
     */
    fun control(context: Context, command: String): ControlResult? {
        val controller = currentController(context) ?: return null
        val info = infoOf(controller)
        val transports = controller.transportControls ?: return ControlResult(info, false)
        val clean = command.trim().lowercase()
        when {
            clean.contains("next") || clean.contains("skip") -> transports.skipToNext()
            clean.contains("prev") || clean.contains("back") -> transports.skipToPrevious()
            clean.contains("stop") -> transports.stop()
            clean == "pause" || (clean.contains("pause") && !clean.contains("play")) -> transports.pause()
            clean.contains("play") || clean.contains("resume") -> transports.play()
            else -> {
                if (info.isPlaying) transports.pause() else transports.play()
            }
        }
        return ControlResult(info, true)
    }
}

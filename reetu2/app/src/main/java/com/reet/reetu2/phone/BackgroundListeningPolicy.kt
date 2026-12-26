package com.reet.reetu2.phone

/** What the foreground overlay service should do with background voice listening on a tick. */
enum class BackgroundListeningAction {
    /** Service is stopping or settings are not loaded yet; leave everything untouched. */
    IGNORE,
    /** Keep waiting: either a turn is busy, cooldown is active, or a gate is closed. */
    WAIT,
    /** Stop an already-active/pending recognition session because a hard gate closed. */
    PAUSE,
    /** Start a fresh recognition session. */
    START,
}

/**
 * Pure gating for background microphone listening in [ReetFloatingPetService].
 *
 * On Android 14+ a background service can only use the microphone if its
 * microphone foreground-service type was accepted; a special-use fallback must
 * not keep retrying SpeechRecognizer in the background. Calls/ringing and
 * active recordings by other apps also pause listening.
 */
object BackgroundListeningPolicy {
    /** Mirrors MediaRecorder.AudioSource.VOICE_RECOGNITION without an Android dependency. */
    const val VOICE_RECOGNITION_SOURCE = 6

    fun decide(
        stopping: Boolean,
        settingsLoaded: Boolean,
        foreground: Boolean,
        screenInteractive: Boolean,
        deviceLocked: Boolean,
        hasMicPermission: Boolean,
        micForegroundTypeReady: Boolean,
        floatingPetEnabled: Boolean,
        backgroundListeningEnabled: Boolean,
        speaking: Boolean,
        speechPending: Boolean,
        streaming: Boolean,
        requestInFlight: Boolean,
        awaitingReply: Boolean,
        activeOrPending: Boolean,
        nowElapsed: Long,
        notBeforeElapsed: Long,
        audioBusy: Boolean,
        otherBusy: Boolean = false,
        ignoreCooldown: Boolean = false,
        interrupting: Boolean = false,
        allowMidTaskListening: Boolean = false,
    ): BackgroundListeningAction {
        if (stopping || !settingsLoaded) return BackgroundListeningAction.IGNORE
        val turnBusy = !interrupting && (
            speaking ||
                speechPending ||
                (!allowMidTaskListening && (streaming || requestInFlight)) ||
                awaitingReply ||
                otherBusy
            )
        val hardBlocked = foreground ||
            !screenInteractive ||
            deviceLocked ||
            !hasMicPermission ||
            !micForegroundTypeReady ||
            !floatingPetEnabled ||
            (!backgroundListeningEnabled && !interrupting) ||
            turnBusy ||
            audioBusy
        if (hardBlocked) {
            return if (activeOrPending) BackgroundListeningAction.PAUSE else BackgroundListeningAction.WAIT
        }
        if (activeOrPending && !interrupting) return BackgroundListeningAction.WAIT
        if (!ignoreCooldown && nowElapsed < notBeforeElapsed) return BackgroundListeningAction.WAIT
        return BackgroundListeningAction.START
    }

    /**
     * Whether active capture sessions should block the assistant microphone.
     * While our own recognizer session is active it appears in the system list as
     * [VOICE_RECOGNITION_SOURCE]; other captures (camera, recorder, call recording,
     * or another app's recognition session when we are idle) still conflict.
     */
    fun recordingConflicts(clientSources: List<Int>, ownSessionActive: Boolean): Boolean {
        if (!ownSessionActive) return clientSources.isNotEmpty()
        val ownRecognitionSessions = clientSources.count { it == VOICE_RECOGNITION_SOURCE }
        if (ownRecognitionSessions > 1) return true
        return clientSources.any { it != VOICE_RECOGNITION_SOURCE }
    }
}

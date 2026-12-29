package com.reet.reetu2

import com.reet.reetu2.core.ThemeMode
import com.reet.reetu2.phone.BackgroundListeningAction
import com.reet.reetu2.phone.BackgroundListeningPolicy
import com.reet.reetu2.phone.FloatingOrbLifecyclePolicy
import com.reet.reetu2.phone.ForegroundTurnState
import com.reet.reetu2.phone.ReetForegroundTurnBus
import com.reet.reetu2.settings.SettingsMigrationPolicy
import com.reet.reetu2.ui.hud.OrbCaptionPolicy
import com.reet.reetu2.ui.hud.OrbCaptionState
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.reduceOrbState
import com.reet.reetu2.voice.SpeechRequestGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayVoicePolicyTests {

    private fun decide(
        stopping: Boolean = false,
        settingsLoaded: Boolean = true,
        foreground: Boolean = false,
        screenInteractive: Boolean = true,
        deviceLocked: Boolean = false,
        hasMicPermission: Boolean = true,
        micForegroundTypeReady: Boolean = true,
        floatingPetEnabled: Boolean = true,
        backgroundListeningEnabled: Boolean = true,
        speaking: Boolean = false,
        speechPending: Boolean = false,
        streaming: Boolean = false,
        requestInFlight: Boolean = false,
        awaitingReply: Boolean = false,
        activeOrPending: Boolean = false,
        nowElapsed: Long = 10_000L,
        notBeforeElapsed: Long = 0L,
        audioBusy: Boolean = false,
        otherBusy: Boolean = false,
        ignoreCooldown: Boolean = false,
        interrupting: Boolean = false,
    ) = BackgroundListeningPolicy.decide(
        stopping = stopping,
        settingsLoaded = settingsLoaded,
        foreground = foreground,
        screenInteractive = screenInteractive,
        deviceLocked = deviceLocked,
        hasMicPermission = hasMicPermission,
        micForegroundTypeReady = micForegroundTypeReady,
        floatingPetEnabled = floatingPetEnabled,
        backgroundListeningEnabled = backgroundListeningEnabled,
        speaking = speaking,
        speechPending = speechPending,
        streaming = streaming,
        requestInFlight = requestInFlight,
        awaitingReply = awaitingReply,
        activeOrPending = activeOrPending,
        nowElapsed = nowElapsed,
        notBeforeElapsed = notBeforeElapsed,
        audioBusy = audioBusy,
        otherBusy = otherBusy,
        ignoreCooldown = ignoreCooldown,
        interrupting = interrupting,
    )

    @Test
    fun micForegroundTypeFallbackStopsListeningAndNeverSpins() {
        // API 34+ special-use fallback: background mic is not allowed; pause active session.
        assertEquals(
            BackgroundListeningAction.PAUSE,
            decide(micForegroundTypeReady = false, activeOrPending = true),
        )
        // Idle service waits instead of re-arming SpeechRecognizer every backoff tick.
        assertEquals(
            BackgroundListeningAction.WAIT,
            decide(micForegroundTypeReady = false, activeOrPending = false),
        )
        // Foreground app resumes -> startForeground upgrades mic type -> listening may start.
        assertEquals(
            BackgroundListeningAction.START,
            decide(micForegroundTypeReady = true, activeOrPending = false),
        )
    }

    @Test
    fun speechPendingAndTurnBusyGateListening() {
        assertEquals(BackgroundListeningAction.WAIT, decide(speechPending = true))
        assertEquals(
            BackgroundListeningAction.PAUSE,
            decide(speechPending = true, activeOrPending = true),
        )
        assertEquals(BackgroundListeningAction.WAIT, decide(speaking = true))
        assertEquals(BackgroundListeningAction.WAIT, decide(streaming = true))
        assertEquals(BackgroundListeningAction.WAIT, decide(requestInFlight = true))
        assertEquals(BackgroundListeningAction.WAIT, decide(awaitingReply = true))
    }

    @Test
    fun callsAndOtherRecordingsPauseListening() {
        assertEquals(BackgroundListeningAction.WAIT, decide(audioBusy = true))
        assertEquals(
            BackgroundListeningAction.PAUSE,
            decide(audioBusy = true, activeOrPending = true),
        )
        assertTrue(BackgroundListeningPolicy.recordingConflicts(listOf(1), ownSessionActive = false))
        assertTrue(BackgroundListeningPolicy.recordingConflicts(listOf(1), ownSessionActive = true))
        assertTrue(BackgroundListeningPolicy.recordingConflicts(listOf(6), ownSessionActive = false))
        assertFalse(BackgroundListeningPolicy.recordingConflicts(listOf(6), ownSessionActive = true))
        assertTrue(BackgroundListeningPolicy.recordingConflicts(listOf(6, 1), ownSessionActive = true))
        assertTrue(BackgroundListeningPolicy.recordingConflicts(listOf(6, 6), ownSessionActive = true))
        assertTrue(BackgroundListeningPolicy.recordingConflicts(listOf(6, 6), ownSessionActive = false))
        assertFalse(BackgroundListeningPolicy.recordingConflicts(emptyList(), ownSessionActive = true))
    }

    @Test
    fun foregroundTurnBusyBlocksBackgroundMicUntilSettledOrInterrupted() {
        assertEquals(BackgroundListeningAction.WAIT, decide(otherBusy = true))
        assertEquals(
            BackgroundListeningAction.PAUSE,
            decide(otherBusy = true, activeOrPending = true),
        )
        // An explicit orb tap interrupts the foreground turn instead of waiting forever.
        assertEquals(
            BackgroundListeningAction.START,
            decide(otherBusy = true, interrupting = true),
        )
    }

    @Test
    fun orbStateIncludesSpeechPendingAndRequestInFlight() {
        assertEquals(
            OrbState.SPEAKING,
            reduceOrbState(
                listening = false,
                speaking = false,
                isStreaming = false,
                speechPending = true,
            ),
        )
        assertEquals(
            OrbState.THINKING,
            reduceOrbState(
                listening = false,
                speaking = false,
                isStreaming = false,
                requestInFlight = true,
            ),
        )
        assertEquals(
            OrbState.LISTENING,
            reduceOrbState(
                listening = true,
                speaking = false,
                isStreaming = false,
                speechPending = true,
            ),
        )
    }

    @Test
    fun foregroundTurnBusStopsEveryRegisteredOwnerAndReplacesByOwner() {
        val ownerA = Any()
        val ownerB = Any()
        var stoppedA = 0
        var stoppedB = 0
        try {
            ReetForegroundTurnBus.clear()
            ReetForegroundTurnBus.registerStop(ownerA) { stoppedA++ }
            ReetForegroundTurnBus.registerStop(ownerA) { stoppedA += 10 }
            ReetForegroundTurnBus.registerStop(ownerB) { stoppedB++ }
            ReetForegroundTurnBus.setState(
                ForegroundTurnState(busy = true, speaking = true, thinking = false),
            )
            assertTrue(ReetForegroundTurnBus.state.value.busy)
            assertTrue(ReetForegroundTurnBus.state.value.speaking)

            ReetForegroundTurnBus.requestStop()
            assertEquals(10, stoppedA)
            assertEquals(1, stoppedB)

            ReetForegroundTurnBus.unregisterStop(ownerA)
            ReetForegroundTurnBus.requestStop()
            assertEquals(10, stoppedA)
            assertEquals(2, stoppedB)
        } finally {
            ReetForegroundTurnBus.unregisterStop(ownerA)
            ReetForegroundTurnBus.unregisterStop(ownerB)
            ReetForegroundTurnBus.clear()
        }
    }

    @Test
    fun foregroundLockAndDisabledSettingsBlockContinuousListening() {
        assertEquals(BackgroundListeningAction.WAIT, decide(foreground = true))
        assertEquals(
            BackgroundListeningAction.PAUSE,
            decide(foreground = true, activeOrPending = true),
        )
        assertEquals(BackgroundListeningAction.WAIT, decide(deviceLocked = true))
        assertEquals(BackgroundListeningAction.WAIT, decide(backgroundListeningEnabled = false))
        assertEquals(
            BackgroundListeningAction.PAUSE,
            decide(floatingPetEnabled = false, activeOrPending = true),
        )
        // Explicit orb tap (interrupting) may still do a one-shot listen when continuous is off.
        assertEquals(
            BackgroundListeningAction.START,
            decide(backgroundListeningEnabled = false, interrupting = true),
        )
        assertEquals(
            BackgroundListeningAction.WAIT,
            decide(foreground = true, interrupting = true),
        )
    }

    @Test
    fun cooldownAndInterruptingSemantics() {
        assertEquals(
            BackgroundListeningAction.WAIT,
            decide(nowElapsed = 5_000L, notBeforeElapsed = 9_000L),
        )
        assertEquals(
            BackgroundListeningAction.START,
            decide(nowElapsed = 5_000L, notBeforeElapsed = 9_000L, ignoreCooldown = true),
        )
        assertEquals(
            BackgroundListeningAction.WAIT,
            decide(activeOrPending = true),
        )
        assertEquals(
            BackgroundListeningAction.START,
            decide(activeOrPending = true, interrupting = true),
        )
        assertEquals(BackgroundListeningAction.IGNORE, decide(stopping = true))
        assertEquals(BackgroundListeningAction.IGNORE, decide(settingsLoaded = false))
    }

    @Test
    fun hideCoroutineCannotStopOrOverwriteRestartedService() {
        assertTrue(
            FloatingOrbLifecyclePolicy.isHideStillCurrent(
                hideGeneration = 3,
                currentGeneration = 3,
                hideStartId = 12,
                latestStartId = 12,
            ),
        )
        // ACTION_START arrived while hide IO was in flight.
        assertFalse(
            FloatingOrbLifecyclePolicy.isHideStillCurrent(
                hideGeneration = 3,
                currentGeneration = 4,
                hideStartId = 12,
                latestStartId = 13,
            ),
        )
        assertFalse(
            FloatingOrbLifecyclePolicy.isHideStillCurrent(
                hideGeneration = 3,
                currentGeneration = 3,
                hideStartId = 12,
                latestStartId = 13,
            ),
        )
        // A second ACTION_STOP during hide supersedes the first hide's generation/startId.
        assertFalse(
            FloatingOrbLifecyclePolicy.isHideStillCurrent(
                hideGeneration = 4,
                currentGeneration = 5,
                hideStartId = 13,
                latestStartId = 14,
            ),
        )
        assertTrue(FloatingOrbLifecyclePolicy.shouldRestoreOverlayOnRestart(stopping = true, hasOverlayRoot = true))
        assertFalse(FloatingOrbLifecyclePolicy.shouldRestoreOverlayOnRestart(stopping = false, hasOverlayRoot = true))
        assertFalse(FloatingOrbLifecyclePolicy.shouldRestoreOverlayOnRestart(stopping = true, hasOverlayRoot = false))
    }

    @Test
    fun delayedOpenFallbackOnlyPostsForLatestStillBackgroundRequest() {
        assertTrue(
            FloatingOrbLifecyclePolicy.shouldPostOpenFallback(
                requestToken = 2,
                currentToken = 2,
                foreground = false,
            ),
        )
        // MainActivity arrived before the 1.5s timer.
        assertFalse(
            FloatingOrbLifecyclePolicy.shouldPostOpenFallback(
                requestToken = 2,
                currentToken = 3,
                foreground = true,
            ),
        )
        // hideAndStop or another open invalidated the request token.
        assertFalse(
            FloatingOrbLifecyclePolicy.shouldPostOpenFallback(
                requestToken = 2,
                currentToken = 3,
                foreground = false,
            ),
        )
    }

    @Test
    fun bareListeningNeverKeepsSettledCaptionAliveButPartialDoes() {
        val settled = OrbCaptionState(
            utterance = "kya haal hai",
            reply = "Main theek hoon",
            utteranceFinal = true,
            streaming = false,
            updatedAtMs = 1_000L,
            seq = 4,
        )
        assertFalse(
            OrbCaptionPolicy.keepsAlive(
                caption = settled,
                orbState = OrbState.LISTENING,
            ),
        )
        assertTrue(
            OrbCaptionPolicy.shouldShow(
                caption = settled,
                nowElapsedMs = 10_999L,
                lastVisibleElapsedMs = 1_000L,
                keepsAlive = false,
            ),
        )
        assertFalse(
            OrbCaptionPolicy.shouldShow(
                caption = settled,
                nowElapsedMs = 11_000L,
                lastVisibleElapsedMs = 1_000L,
                keepsAlive = false,
            ),
        )
        assertTrue(
            OrbCaptionPolicy.isExpired(
                caption = settled,
                nowElapsedMs = 11_000L,
                lastVisibleElapsedMs = 1_000L,
                keepsAlive = false,
            ),
        )

        val partial = settled.copy(utterance = "kya haal", utteranceFinal = false, reply = "")
        assertTrue(
            OrbCaptionPolicy.keepsAlive(
                caption = partial,
                orbState = OrbState.LISTENING,
            ),
        )
        assertTrue(
            OrbCaptionPolicy.keepsAlive(
                caption = settled.copy(streaming = true),
                orbState = OrbState.IDLE,
            ),
        )
        assertTrue(OrbCaptionPolicy.keepsAlive(settled, OrbState.THINKING))
        assertTrue(OrbCaptionPolicy.keepsAlive(settled, OrbState.ACTING))
        assertTrue(OrbCaptionPolicy.keepsAlive(settled, OrbState.SPEAKING))
        assertTrue(OrbCaptionPolicy.keepsAlive(settled, OrbState.IDLE, awaitingReply = true))
        assertTrue(OrbCaptionPolicy.keepsAlive(settled, OrbState.IDLE, transcribing = true))
        assertFalse(OrbCaptionPolicy.keepsAlive(settled, OrbState.IDLE))
    }

    @Test
    fun freshCompositionUsesWallClockAgeForCachedCaption() {
        val caption = OrbCaptionState(
            reply = "purana jawab",
            streaming = false,
            updatedAtMs = 50_000L,
            seq = 9,
        )
        // Caption is older than the 10s idle window when HUD/overlay composes fresh.
        assertEquals(
            0L,
            OrbCaptionPolicy.remainingMs(
                caption = caption,
                nowWallMs = 60_000L,
                keepsAlive = false,
            ),
        )
        assertEquals(
            7_000L,
            OrbCaptionPolicy.remainingMs(
                caption = caption,
                nowWallMs = 53_000L,
                keepsAlive = false,
            ),
        )
        assertEquals(
            OrbCaptionPolicy.IDLE_HIDE_MS,
            OrbCaptionPolicy.remainingMs(
                caption = caption,
                nowWallMs = 60_000L,
                keepsAlive = true,
            ),
        )
    }

    @Test
    fun speechRequestGateCancelsPendingSynthesisAndNewSpeechWins() {
        val gate = SpeechRequestGate()
        val first = gate.begin()
        assertTrue(gate.isCurrent(first))
        // stopSpeaking() while VoxCPM synthesis is still pending.
        gate.cancel()
        assertFalse(gate.isCurrent(first))
        val second = gate.begin()
        assertTrue(gate.isCurrent(second))
        val third = gate.begin()
        assertFalse(gate.isCurrent(second))
        assertTrue(gate.isCurrent(third))
        gate.cancel()
        assertFalse(gate.isCurrent(third))
    }

    @Test
    fun settingsMigrationsMatchDefaultOnRules() {
        assertEquals(ThemeMode.DARK, SettingsMigrationPolicy.themeMode(stored = null, migrated = null))
        assertEquals(ThemeMode.DARK, SettingsMigrationPolicy.themeMode(stored = "SYSTEM", migrated = false))
        assertEquals(ThemeMode.LIGHT, SettingsMigrationPolicy.themeMode(stored = "LIGHT", migrated = false))
        assertEquals(ThemeMode.SYSTEM, SettingsMigrationPolicy.themeMode(stored = "SYSTEM", migrated = true))
        assertEquals(ThemeMode.DARK, SettingsMigrationPolicy.themeMode(stored = "junk", migrated = true))

        assertEquals("default", SettingsMigrationPolicy.activeModelKey("custom", false, "default"))
        assertEquals("default", SettingsMigrationPolicy.activeModelKey("custom", null, "default"))
        assertEquals("custom", SettingsMigrationPolicy.activeModelKey("custom", true, "default"))
        assertEquals("default", SettingsMigrationPolicy.activeModelKey("   ", true, "default"))
        assertEquals("default", SettingsMigrationPolicy.activeModelKey(null, true, "default"))

        assertEquals(
            "free::openai-fast",
            SettingsMigrationPolicy.activeModelKeyWithFreeDefault(
                stored = "groq::openai/gpt-oss-20b",
                migrated = null,
                legacyDefaultKey = "groq::openai/gpt-oss-20b",
                defaultKey = "free::openai-fast",
            ),
        )
        assertEquals(
            "free::openai-fast",
            SettingsMigrationPolicy.activeModelKeyWithFreeDefault(
                stored = null,
                migrated = true,
                legacyDefaultKey = "groq::openai/gpt-oss-20b",
                defaultKey = "free::openai-fast",
            ),
        )
        assertEquals(
            "gemini::gemini-3.5-flash-lite",
            SettingsMigrationPolicy.activeModelKeyWithFreeDefault(
                stored = "gemini::gemini-3.5-flash-lite",
                migrated = null,
                legacyDefaultKey = "groq::openai/gpt-oss-20b",
                defaultKey = "free::openai-fast",
            ),
        )
        assertEquals(
            "custom::model",
            SettingsMigrationPolicy.activeModelKeyWithFreeDefault(
                stored = "custom::model",
                migrated = true,
                legacyDefaultKey = "groq::openai/gpt-oss-20b",
                defaultKey = "free::openai-fast",
            ),
        )

        assertEquals(1.0f, SettingsMigrationPolicy.voicePitch(stored = null, migrated = null), 0.001f)
        assertEquals(1.0f, SettingsMigrationPolicy.voicePitch(stored = 1.15f, migrated = null), 0.001f)
        assertEquals(1.0f, SettingsMigrationPolicy.voicePitch(stored = 1.15f, migrated = false), 0.001f)
        assertEquals(1.25f, SettingsMigrationPolicy.voicePitch(stored = 1.25f, migrated = null), 0.001f)
        assertEquals(1.15f, SettingsMigrationPolicy.voicePitch(stored = 1.15f, migrated = true), 0.001f)
        assertEquals(1.0f, SettingsMigrationPolicy.voicePitch(stored = null, migrated = true), 0.001f)

        assertTrue(SettingsMigrationPolicy.floatingPetEnabled(stored = null, migrated = null))
        assertTrue(SettingsMigrationPolicy.floatingPetEnabled(stored = false, migrated = false))
        assertTrue(SettingsMigrationPolicy.floatingPetEnabled(stored = false, migrated = null))
        assertFalse(SettingsMigrationPolicy.floatingPetEnabled(stored = false, migrated = true))
        assertTrue(SettingsMigrationPolicy.floatingPetEnabled(stored = null, migrated = true))
        assertTrue(SettingsMigrationPolicy.floatingPetEnabled(stored = true, migrated = true))

        assertEquals(0L, SettingsMigrationPolicy.lastCheckinAt(null))
        assertEquals(0L, SettingsMigrationPolicy.lastCheckinAt(-50L))
        assertEquals(1_700_000_000_000L, SettingsMigrationPolicy.lastCheckinAt(1_700_000_000_000L))
    }
}

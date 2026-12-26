package com.reet.reetu2

import com.reet.reetu2.phone.BackgroundListeningAction
import com.reet.reetu2.phone.BackgroundListeningPolicy
import com.reet.reetu2.voice.VoiceCommandDisposition
import com.reet.reetu2.voice.VoiceCommandQueue
import com.reet.reetu2.voice.VoiceInterruptPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandQueueTests {

    @Test
    fun explicitStopPhrasesAreRecognizedAcrossLanguages() {
        val stops = listOf(
            "ruko",
            "Ruko zara!",
            "Reet, ruk jao",
            "Reetu stop",
            "stop it",
            "please stop",
            "cancel",
            "cancel karo",
            "task cancel karo",
            "band karo",
            "band kar do",
            "bas karo",
            "chhod do",
            "rehne do",
            "abhi mat karo",
            "ok mat karna",
            "ek second ruko",
            "wait a second",
            "रुको",
            "बंद करो",
            "छोड़ दो",
            "स्टॉप",
        )
        stops.forEach { phrase ->
            assertTrue("Expected stop phrase: '$phrase'", VoiceInterruptPolicy.isExplicitStopCommand(phrase))
        }
    }

    @Test
    fun actionCommandsAndQuestionsAreNeverTreatedAsStop() {
        val notStops = listOf(
            "music band karo",
            "gaana band karo",
            "video stop karo",
            "alarm cancel karo",
            "torch band karo",
            "wifi band karo",
            "Instagram band karo",
            "call cut karo",
            "stop the music",
            "ruko kya kar rahi ho?",
            "send karo",
            "reels section open karo",
            "",
            "   ",
        )
        notStops.forEach { phrase ->
            assertFalse("Must not be stop phrase: '$phrase'", VoiceInterruptPolicy.isExplicitStopCommand(phrase))
        }
    }

    @Test
    fun busyTurnQueuesNormalSpeechAndOnlyStopInterrupts() {
        assertEquals(
            VoiceCommandDisposition.SEND_NOW,
            VoiceInterruptPolicy.decide("Instagram kholo", turnBusy = false),
        )
        assertEquals(
            VoiceCommandDisposition.QUEUE_FOR_TURN,
            VoiceInterruptPolicy.decide("reels section kholo", turnBusy = true),
        )
        assertEquals(
            VoiceCommandDisposition.QUEUE_FOR_TURN,
            VoiceInterruptPolicy.decide("type karo main bolta hoon", turnBusy = true),
        )
        assertEquals(
            VoiceCommandDisposition.INTERRUPT_STOP,
            VoiceInterruptPolicy.decide("ruko", turnBusy = true),
        )
        assertEquals(
            VoiceCommandDisposition.SEND_NOW,
            VoiceInterruptPolicy.decide("ruko", turnBusy = false),
        )
    }

    @Test
    fun queueKeepsFifoOrderAndDropsConsecutiveDuplicates() {
        val queue = VoiceCommandQueue(maxPending = 3)
        assertTrue(queue.isEmpty())
        assertTrue(queue.enqueue("reels section kholo"))
        assertFalse(queue.enqueue("  reels section kholo  "))
        assertTrue(queue.enqueue("message kholo"))
        assertTrue(queue.enqueue("send karo"))
        assertFalse(queue.enqueue("fourth instruction"))
        assertEquals(3, queue.size())
        assertEquals(
            listOf("reels section kholo", "message kholo", "send karo"),
            queue.snapshot(),
        )
        assertEquals("reels section kholo", queue.first())
        assertEquals("reels section kholo", queue.poll())
        assertEquals("message kholo", queue.poll())
        assertEquals(listOf("send karo"), queue.snapshot())
        assertEquals(listOf("send karo"), queue.clear())
        assertTrue(queue.isEmpty())
        assertNull(queue.poll())
    }

    @Test
    fun queueIgnoresBlankInputAndAllowsRepeatingAfterPoll() {
        val queue = VoiceCommandQueue()
        assertFalse(queue.enqueue("   "))
        assertTrue(queue.enqueue("home jao"))
        assertEquals("home jao", queue.poll())
        assertTrue(queue.enqueue("home jao"))
        assertEquals(1, queue.size())
    }

    @Test
    fun midTaskListeningAllowedUnlessSpeakingOrAwaitingReply() {
        fun decide(
            speaking: Boolean = false,
            speechPending: Boolean = false,
            streaming: Boolean = false,
            requestInFlight: Boolean = false,
            awaitingReply: Boolean = false,
            otherBusy: Boolean = false,
            activeOrPending: Boolean = false,
            allowMidTaskListening: Boolean = true,
        ) = BackgroundListeningPolicy.decide(
            stopping = false,
            settingsLoaded = true,
            foreground = false,
            screenInteractive = true,
            deviceLocked = false,
            hasMicPermission = true,
            micForegroundTypeReady = true,
            floatingPetEnabled = true,
            backgroundListeningEnabled = true,
            speaking = speaking,
            speechPending = speechPending,
            streaming = streaming,
            requestInFlight = requestInFlight,
            awaitingReply = awaitingReply,
            activeOrPending = activeOrPending,
            nowElapsed = 10_000L,
            notBeforeElapsed = 0L,
            audioBusy = false,
            otherBusy = otherBusy,
            allowMidTaskListening = allowMidTaskListening,
        )

        // Mid-task: phone actions are executing -> keep/start listening for the next spoken step.
        assertEquals(BackgroundListeningAction.START, decide(streaming = true))
        assertEquals(BackgroundListeningAction.START, decide(requestInFlight = true))
        assertEquals(BackgroundListeningAction.WAIT, decide(streaming = true, activeOrPending = true))
        // TTS / pending speech still pauses the mic to avoid feedback.
        assertEquals(BackgroundListeningAction.WAIT, decide(speaking = true, streaming = true))
        assertEquals(BackgroundListeningAction.PAUSE, decide(speechPending = true, activeOrPending = true))
        assertEquals(BackgroundListeningAction.WAIT, decide(awaitingReply = true))
        assertEquals(BackgroundListeningAction.WAIT, decide(otherBusy = true, streaming = true))
        // Default behavior stays strict for existing callers.
        assertEquals(BackgroundListeningAction.WAIT, decide(streaming = true, allowMidTaskListening = false))
    }
}

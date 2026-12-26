package com.reet.reetu2

import com.reet.reetu2.ui.hud.OrbCaptionBus
import com.reet.reetu2.ui.hud.OrbCaptionPolicy
import com.reet.reetu2.ui.hud.OrbState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OrbCaptionBusTests {

    @Before
    fun resetCaptionBus() {
        OrbCaptionBus.clear()
        OrbCaptionBus.publishStatus("")
    }

    @Test
    fun partialAndFinalUtteranceFlowIntoThinkingTurnThenStreamingReply() {
        var state = OrbCaptionBus.state.value
        assertTrue(state.isEmpty)
        val initialSeq = state.seq

        OrbCaptionBus.publishUtterance("kya haal", final = false, nowMs = 1_000L)
        state = OrbCaptionBus.state.value
        assertEquals("kya haal", state.utterance)
        assertFalse(state.utteranceFinal)
        assertFalse(state.streaming)
        assertEquals(1_000L, state.updatedAtMs)
        assertTrue(state.seq > initialSeq)

        OrbCaptionBus.publishUtterance("kya haal hai", final = true, nowMs = 1_200L)
        state = OrbCaptionBus.state.value
        assertEquals("kya haal hai", state.utterance)
        assertTrue(state.utteranceFinal)

        val seqBeforeTurn = state.seq
        OrbCaptionBus.beginTurn("kya haal hai", nowMs = 1_500L)
        state = OrbCaptionBus.state.value
        assertEquals(seqBeforeTurn + 1, state.seq)
        assertEquals("kya haal hai", state.utterance)
        assertTrue(state.utteranceFinal)
        assertEquals("", state.reply)
        assertTrue(state.status.contains("Soch"))
        assertFalse(state.streaming)

        OrbCaptionBus.publishReply("Main theek hoon", streaming = true, nowMs = 1_700L)
        state = OrbCaptionBus.state.value
        assertEquals("Main theek hoon", state.reply)
        assertTrue(state.streaming)
        assertEquals("", state.status)

        OrbCaptionBus.publishReply("Main theek hoon, tum batao?", streaming = false, nowMs = 2_000L)
        state = OrbCaptionBus.state.value
        assertEquals("Main theek hoon, tum batao?", state.reply)
        assertFalse(state.streaming)

        OrbCaptionBus.publishUtterance("naya sawal", final = false, nowMs = 2_500L)
        state = OrbCaptionBus.state.value
        assertEquals("naya sawal", state.utterance)
        assertFalse(state.utteranceFinal)
        assertEquals("", state.reply)
        assertEquals("", state.status)
        assertFalse(state.streaming)
    }

    @Test
    fun checkinReplacesCaptionAndNextSpeechStartsFreshTurn() {
        OrbCaptionBus.publishReply("Purana jawab", streaming = false, nowMs = 100L)
        OrbCaptionBus.publishCheckin("Tittu, kaise ho? Kahan ho?", nowMs = 200L)
        var state = OrbCaptionBus.state.value
        assertEquals("Tittu, kaise ho? Kahan ho?", state.reply)
        assertEquals("", state.utterance)
        assertTrue(state.isCheckin)
        assertTrue(state.utteranceFinal)
        assertFalse(state.streaming)
        assertEquals(200L, state.updatedAtMs)

        OrbCaptionBus.publishUtterance("main theek hoon", final = false, nowMs = 300L)
        state = OrbCaptionBus.state.value
        assertEquals("main theek hoon", state.utterance)
        assertFalse(state.isCheckin)
        assertEquals("", state.reply)
        assertFalse(state.utteranceFinal)

        OrbCaptionBus.clear()
        state = OrbCaptionBus.state.value
        assertTrue(state.isEmpty)
        assertEquals(0L, state.updatedAtMs)
    }

    @Test
    fun whitespaceIsCollapsedEmptyUpdatesIgnoredAndLongTextTruncated() {
        val seqBefore = OrbCaptionBus.state.value.seq
        OrbCaptionBus.publishUtterance("   \n  ", final = false)
        OrbCaptionBus.publishStatus("   ")
        OrbCaptionBus.publishReply("   ", streaming = true)
        assertEquals(seqBefore, OrbCaptionBus.state.value.seq)
        assertTrue(OrbCaptionBus.state.value.isEmpty)

        OrbCaptionBus.publishUtterance("  hello \n\t duniya  ", final = true, nowMs = 10L)
        assertEquals("hello duniya", OrbCaptionBus.state.value.utterance)

        OrbCaptionBus.publishReply("r".repeat(1_500), streaming = false, nowMs = 20L)
        assertTrue(OrbCaptionBus.state.value.reply.length in 100..900)

        OrbCaptionBus.publishUtterance("u".repeat(600), final = true, nowMs = 30L)
        assertTrue(OrbCaptionBus.state.value.utterance.length in 100..360)
    }

    @Test
    fun publishingSamePartialTwiceDoesNotBumpSequence() {
        OrbCaptionBus.publishUtterance("haan", final = false, nowMs = 50L)
        val first = OrbCaptionBus.state.value
        OrbCaptionBus.publishUtterance("haan", final = false, nowMs = 60L)
        assertEquals(first, OrbCaptionBus.state.value)

        OrbCaptionBus.publishUtterance("haan", final = true, nowMs = 70L)
        assertTrue(OrbCaptionBus.state.value.seq > first.seq)
        assertTrue(OrbCaptionBus.state.value.utteranceFinal)
    }

    @Test
    fun statusInterruptsStreamingAndFinalizesPartialUtterance() {
        OrbCaptionBus.publishUtterance("adhoora", final = false, nowMs = 100L)
        OrbCaptionBus.publishReply("jawab", streaming = true, nowMs = 200L)
        var state = OrbCaptionBus.state.value
        assertTrue(state.streaming)
        assertFalse(state.utteranceFinal)

        OrbCaptionBus.publishStatus("Ruk gaya.", nowMs = 300L)
        state = OrbCaptionBus.state.value
        assertEquals("Ruk gaya.", state.status)
        assertFalse(state.streaming)
        assertTrue(state.utteranceFinal)
        assertEquals(300L, state.updatedAtMs)
        assertFalse(OrbCaptionPolicy.keepsAlive(caption = state, orbState = OrbState.IDLE))
        assertTrue(OrbCaptionPolicy.keepsAlive(caption = state, orbState = OrbState.SPEAKING))
    }

    @Test
    fun finalizeUtteranceMarksPartialOnceAndNoopsWhenFinalOrEmpty() {
        OrbCaptionBus.publishUtterance("adhoora", final = false, nowMs = 100L)
        val partialSeq = OrbCaptionBus.state.value.seq
        OrbCaptionBus.finalizeUtterance(nowMs = 200L)
        var state = OrbCaptionBus.state.value
        assertTrue(state.utteranceFinal)
        assertEquals(partialSeq + 1, state.seq)
        assertEquals(200L, state.updatedAtMs)

        OrbCaptionBus.finalizeUtterance(nowMs = 300L)
        state = OrbCaptionBus.state.value
        assertTrue(state.utteranceFinal)
        assertEquals(partialSeq + 1, state.seq)

        OrbCaptionBus.clear()
        val clearedSeq = OrbCaptionBus.state.value.seq
        OrbCaptionBus.finalizeUtterance(nowMs = 400L)
        assertEquals(clearedSeq, OrbCaptionBus.state.value.seq)
        assertTrue(OrbCaptionBus.state.value.isEmpty)
    }

    @Test
    fun clearingStatusWhileStreamingAlsoFinalizes() {
        OrbCaptionBus.publishReply("stream", streaming = true, nowMs = 100L)
        OrbCaptionBus.publishStatus("", nowMs = 150L)
        val state = OrbCaptionBus.state.value
        assertFalse(state.streaming)
        assertTrue(state.utteranceFinal)
        assertEquals("stream", state.reply)
        assertEquals("", state.status)
        assertEquals(150L, state.updatedAtMs)
    }
}

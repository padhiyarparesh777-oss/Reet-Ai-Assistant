package com.reet.reetu2

import android.content.Intent
import com.reet.reetu2.ai.ActionGate
import com.reet.reetu2.ai.AgentLoopRunner
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.PhoneActionCall
import com.reet.reetu2.ai.RequestSessionGuard
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.data.ReminderBootReceiver
import com.reet.reetu2.data.ReminderScheduler
import com.reet.reetu2.phone.BrightnessScale
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.phone.PhoneExecutionResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopAndDeviceTests {

    @Test
    fun brightnessScaleHandlesColorOs2047And4095Panels() {
        val range255 = BrightnessScale.resolveRange(observed = 128, rawMin = 1, rawMax = 255)
        assertEquals(BrightnessScale.Range(1, 255), range255)

        val range2047 = BrightnessScale.resolveRange(observed = 900, rawMin = 10, rawMax = 2047)
        assertEquals(BrightnessScale.Range(10, 2047), range2047)
        val val2047 = BrightnessScale.valueForPercent(40, range2047)
        assertEquals(825, val2047)
        assertEquals(40, BrightnessScale.percentOf(val2047, range2047))

        // Even if observed current brightness is low (<=255), rawMax or rawDefault resolves real panel max.
        val range4095FromDefault = BrightnessScale.resolveRange(observed = 100, rawMin = 0, rawMax = null, rawDefault = 2048)
        assertEquals(BrightnessScale.Range(0, 4095), range4095FromDefault)
        val val4095 = BrightnessScale.valueForPercent(100, range4095FromDefault)
        assertEquals(4095, val4095)
        assertEquals(100, BrightnessScale.percentOf(val4095, range4095FromDefault))
    }

    @Test
    fun reminderSchedulerAndBootReceiverHelpersWork() {
        assertEquals(10_000L, ReminderScheduler.computeRescheduleTriggerMs(triggerAtMs = 10_000L, nowMs = 5_000L))
        assertEquals(8_000L, ReminderScheduler.computeRescheduleTriggerMs(triggerAtMs = 4_000L, nowMs = 5_000L))

        val encoded = ReminderScheduler.encodeMissedNotices(
            listOf(ReminderScheduler.MissedReminderNotice(7L, "Drink water", 123456L)),
        )
        val decoded = ReminderScheduler.decodeMissedNotices(encoded)
        assertEquals(1, decoded.size)
        assertEquals(7L, decoded[0].reminderId)
        assertEquals("Drink water", decoded[0].title)
        assertEquals(123456L, decoded[0].missedAtMs)

        assertTrue(Intent.ACTION_BOOT_COMPLETED in ReminderBootReceiver.HANDLED_ACTIONS)
        assertTrue(Intent.ACTION_MY_PACKAGE_REPLACED in ReminderBootReceiver.HANDLED_ACTIONS)
        assertTrue(Intent.ACTION_TIME_CHANGED in ReminderBootReceiver.HANDLED_ACTIONS)
        assertTrue(Intent.ACTION_TIMEZONE_CHANGED in ReminderBootReceiver.HANDLED_ACTIONS)
    }

    @Test
    fun phoneControlManagerPureHelpersValidateTargetsAndUrls() {
        assertFalse(PhoneControlManager.isDirectPhoneNumber("Rahul 2"))
        assertTrue(PhoneControlManager.isDirectPhoneNumber("9876543210"))
        assertTrue(PhoneControlManager.isDirectPhoneNumber("+91 98765-43210"))

        assertEquals("919876543210", PhoneControlManager.normalizeWhatsAppNumber("9876543210"))
        assertEquals("919876543210", PhoneControlManager.normalizeWhatsAppNumber("09876543210"))
        assertEquals("919876543210", PhoneControlManager.normalizeWhatsAppNumber("+91 98765 43210"))

        assertNull(PhoneControlManager.validateOpenUrl("javascript:alert(1)"))
        assertNull(PhoneControlManager.validateOpenUrl("file:///etc/passwd"))
        assertNull(PhoneControlManager.validateOpenUrl("content://media/1"))
        assertEquals("https://example.com", PhoneControlManager.validateOpenUrl("https://example.com"))
        assertEquals("https://example.com", PhoneControlManager.validateOpenUrl("example.com"))
        assertTrue(PhoneControlManager.validateOpenUrl("weather delhi")!!.startsWith("https://www.google.com/search?q="))
    }

    @Test
    fun agentLoopContinuesConnectorLessObservationAndStopsOnDone() = runBlocking {
        var rounds = 0
        val followUpFlags = mutableListOf<Boolean>()
        val outcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "WhatsApp pe Rahul ko hi bhejo")),
            settings = AppSettings(phoneControlEnabled = true, allowAiPhoneActions = true, autoExecuteActions = true, multiStepAgent = true),
            conversationId = 1L,
            lastUserPrompt = "WhatsApp pe Rahul ko hi bhejo",
            speakOverride = false,
            voiceMuted = false,
            streamRound = { _, _, _ ->
                rounds++
                when (rounds) {
                    1 -> AgentLoopRunner.StreamRoundResult(
                        ok = true,
                        text = "WhatsApp khol rahi hoon [[REET_ACTION: {\"tool\":\"open_app\",\"args\":{\"app\":\"WhatsApp\"}}]]",
                        modelLabel = "Groq",
                    )
                    2 -> AgentLoopRunner.StreamRoundResult(
                        ok = true,
                        text = "Rahul ko tap kiya [[REET_ACTION: {\"tool\":\"tap_text\",\"args\":{\"text\":\"Rahul\"}}]]",
                        modelLabel = "Groq",
                    )
                    else -> AgentLoopRunner.StreamRoundResult(
                        ok = true,
                        text = "Ho gaya [[REET_ACTION: {\"tool\":\"done\",\"args\":{\"summary\":\"Rahul ka chat khol diya.\"}}]]",
                        modelLabel = "Groq",
                    )
                }
            },
            executeTool = { call, isFollowUpStep ->
                followUpFlags.add(isFollowUpStep)
                PhoneExecutionResult(
                    tool = call.tool,
                    ok = true,
                    message = if (call.tool == "done") call.args["summary"].orEmpty() else "${call.tool} ok",
                    needsObservation = call.tool in setOf("open_app", "tap_text"),
                )
            },
            isAccessibilityEnabled = { true },
            readScreen = { "Active app: com.whatsapp\n[0] (button) \"Rahul\"" },
            delayFn = {},
        )

        assertEquals(3, rounds)
        assertEquals(listOf(false, true, true), followUpFlags)
        assertTrue(outcome.ok)
        assertEquals("Ho gaya", outcome.assembledBody)
    }

    @Test
    fun agentLoopQueuesConfirmationWhenAutoExecuteIsFalse() = runBlocking {
        var executed = false
        val outcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "Brightness 40% karo")),
            settings = AppSettings(phoneControlEnabled = true, allowAiPhoneActions = true, autoExecuteActions = false),
            conversationId = 9L,
            lastUserPrompt = "Brightness 40% karo",
            speakOverride = true,
            voiceMuted = false,
            streamRound = { _, _, _ ->
                AgentLoopRunner.StreamRoundResult(
                    ok = true,
                    text = "Done! [[REET_ACTION: {\"tool\":\"set_brightness\",\"args\":{\"percent\":\"40\"}}]]",
                    modelLabel = "Groq",
                )
            },
            executeTool = { _, _ ->
                executed = true
                PhoneExecutionResult("set_brightness", true, "Brightness 40% kar di.")
            },
            nowMs = { 10_000L },
            delayFn = {},
        )

        assertFalse("Action must NOT execute when autoExecuteActions=false", executed)
        assertNotNull("Must queue PendingConfirmation", outcome.pendingConfirmation)
        assertFalse("Must NOT display LLM premature 'Done!'", outcome.assembledBody.contains("Done!"))
        assertEquals(10_000L + ActionGate.DEFAULT_VOICE_TIMEOUT_MS, outcome.pendingConfirmation!!.expiresAtMs)
    }

    @Test
    fun agentLoopEnrichesTapNodeLabelAndPreflightsContactsBeforeConfirm() = runBlocking {
        // 1) tap_node pointing to "Send" must escalate to T2 confirmation
        var executedTap = false
        val tapOutcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "tap node 2")),
            settings = AppSettings(),
            conversationId = 1L,
            lastUserPrompt = "tap node 2",
            speakOverride = false,
            voiceMuted = false,
            streamRound = { _, _, _ ->
                AgentLoopRunner.StreamRoundResult(
                    ok = true,
                    text = "[[REET_ACTION: {\"tool\":\"tap_node\",\"args\":{\"index\":\"2\"}}]]",
                )
            },
            enrichCall = { call ->
                if (call.tool == "tap_node") call.copy(args = call.args + ("label" to "Send")) else call
            },
            executeTool = { _, _ ->
                executedTap = true
                PhoneExecutionResult("tap_node", true, "Touched")
            },
            delayFn = {},
        )
        assertFalse(executedTap)
        assertNotNull(tapOutcome.pendingConfirmation)
        assertTrue(tapOutcome.pendingConfirmation!!.promptHinglish.contains("Send"))

        // 2) Ambiguous contact fails in preflight BEFORE creating PendingConfirmation
        val callOutcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "call Rahul")),
            settings = AppSettings(),
            conversationId = 1L,
            lastUserPrompt = "call Rahul",
            speakOverride = false,
            voiceMuted = false,
            streamRound = { _, _, _ ->
                AgentLoopRunner.StreamRoundResult(
                    ok = true,
                    text = "[[REET_ACTION: {\"tool\":\"call_number\",\"args\":{\"name\":\"Rahul\"}}]]",
                )
            },
            preflightTool = { call ->
                com.reet.reetu2.phone.PhoneControlManager.PreflightResult(
                    call = call,
                    error = PhoneExecutionResult(
                        tool = "call_number",
                        ok = false,
                        message = "Kai contacts mile: Rahul A, Rahul B. Kaunse number pe karun?",
                        guided = true,
                    ),
                )
            },
            executeTool = { _, _ -> error("Should not run") },
            delayFn = {},
        )
        assertNull("Ambiguous contact must fail before T2 confirm", callOutcome.pendingConfirmation)
        assertFalse(callOutcome.ok)
        assertTrue(callOutcome.assembledBody.contains("Kai contacts mile"))
    }

    @Test
    fun streamingTtsChunksFirstSentenceInVoiceModeAndRespectsMute() = runBlocking {
        val earlyChunks = mutableListOf<String>()
        val outcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "Explain gravity")),
            settings = AppSettings(autoPlayResponses = false),
            conversationId = 1L,
            lastUserPrompt = "Explain gravity",
            speakOverride = true,
            voiceMuted = false,
            streamRound = { _, _, onDelta ->
                onDelta("Gravity ek fundamental ")
                onDelta("force hai jo mass ko attract karti hai. ")
                onDelta("Iske bina planets orbit nahi kar sakte.")
                AgentLoopRunner.StreamRoundResult(
                    ok = true,
                    text = "Gravity ek fundamental force hai jo mass ko attract karti hai. Iske bina planets orbit nahi kar sakte.",
                )
            },
            executeTool = { _, _ -> error("No tools") },
            onSpeakEarlyChunk = { earlyChunks.add(it) },
            delayFn = {},
        )

        assertTrue(outcome.earlySpoken)
        assertEquals(listOf("Gravity ek fundamental force hai jo mass ko attract karti hai."), earlyChunks)
        assertFalse("Should not re-interrupt already streaming first sentence", outcome.shouldSpeakFinal)

        // When muted, nothing is spoken.
        val mutedChunks = mutableListOf<String>()
        val mutedOutcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "Explain gravity")),
            settings = AppSettings(autoPlayResponses = false),
            conversationId = 1L,
            lastUserPrompt = "Explain gravity",
            speakOverride = true,
            voiceMuted = true,
            streamRound = { _, _, onDelta ->
                onDelta("Gravity ek fundamental force hai jo mass ko attract karti hai.")
                AgentLoopRunner.StreamRoundResult(ok = true, text = "Gravity ek fundamental force hai jo mass ko attract karti hai.")
            },
            executeTool = { _, _ -> error("No tools") },
            onSpeakEarlyChunk = { mutedChunks.add(it) },
            delayFn = {},
        )
        assertTrue(mutedChunks.isEmpty())
        assertFalse(mutedOutcome.shouldSpeakFinal)

        // When "Speak voice replies" is toggled off, inline voice mode stays silent.
        val disabledChunks = mutableListOf<String>()
        val disabledOutcome = AgentLoopRunner.run(
            initialTurns = listOf(ChatTurn("user", "Explain gravity")),
            settings = AppSettings(autoPlayResponses = false, speakInlineVoiceReplies = false),
            conversationId = 1L,
            lastUserPrompt = "Explain gravity",
            speakOverride = true,
            voiceMuted = false,
            streamRound = { _, _, onDelta ->
                onDelta("Gravity ek fundamental force hai jo mass ko attract karti hai.")
                AgentLoopRunner.StreamRoundResult(ok = true, text = "Gravity ek fundamental force hai jo mass ko attract karti hai.")
            },
            executeTool = { _, _ -> error("No tools") },
            onSpeakEarlyChunk = { disabledChunks.add(it) },
            delayFn = {},
        )
        assertTrue(disabledChunks.isEmpty())
        assertFalse(disabledOutcome.shouldSpeakFinal)
    }

    @Test
    fun requestSessionGuardPreventsDoubleSendAndResetsOnFailureOrCancel() = runBlocking {
        val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> },
        )
        try {
            val guard = RequestSessionGuard()
            var isStreaming = false
            val gate = CompletableDeferred<Unit>()

            val job1 = guard.tryLaunch(
                scope = scope,
                isStreamingNow = { isStreaming },
                onFinallyReset = { isStreaming = false },
            ) {
                isStreaming = true
                gate.await()
            }
            assertNotNull(job1)
            assertTrue(guard.requestInFlight)

            // Second launch while first is in flight must be rejected.
            val job2 = guard.tryLaunch(
                scope = scope,
                isStreamingNow = { isStreaming },
                onFinallyReset = { isStreaming = false },
            ) {
                error("Should not run")
            }
            assertNull(job2)

            // Cancelling resets guard immediately.
            guard.cancelActive()
            job1!!.join()
            assertFalse(guard.requestInFlight)
            assertFalse(isStreaming)

            // Exception inside block still resets both flags.
            val failingJob = guard.tryLaunch(
                scope = scope,
                isStreamingNow = { isStreaming },
                onFinallyReset = { isStreaming = false },
            ) {
                isStreaming = true
                delay(10)
                throw IllegalStateException("boom")
            }
            failingJob?.join()
            assertFalse(guard.requestInFlight)
            assertFalse(isStreaming)

            // onError callback also prevents uncaught crash while resetting both flags.
            var caught: Throwable? = null
            val handledFailingJob = guard.tryLaunch(
                scope = this,
                isStreamingNow = { isStreaming },
                onFinallyReset = { isStreaming = false },
                onError = { caught = it },
            ) {
                isStreaming = true
                delay(10)
                throw IllegalStateException("handled-boom")
            }
            handledFailingJob?.join()
            assertEquals("handled-boom", caught?.message)
            assertFalse(guard.requestInFlight)
            assertFalse(isStreaming)
        } finally {
            scope.cancel()
        }
    }

}

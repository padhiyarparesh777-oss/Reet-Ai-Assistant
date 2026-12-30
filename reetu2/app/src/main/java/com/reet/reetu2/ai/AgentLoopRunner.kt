package com.reet.reetu2.ai

import com.reet.reetu2.agent.AgentActivityLog
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.agent.AgentPhase
import com.reet.reetu2.agent.AutomationControlBus
import com.reet.reetu2.agent.ScreenObservation
import com.reet.reetu2.agent.StateVerificationEngine
import com.reet.reetu2.core.ActionStep
import com.reet.reetu2.core.ActionStepStatus
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.SearchResult
import com.reet.reetu2.phone.PhoneControlManager
import com.reet.reetu2.phone.PhoneExecutionResult
import com.reet.reetu2.vision.SensitiveScreenDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Pure-Kotlin request & streaming lifecycle coordinator preventing double-send races
 * and wedged `isStreaming`/`requestInFlight` flags on errors or cancellation.
 */
class RequestSessionGuard {
    @Volatile
    var requestInFlight: Boolean = false
        private set

    @Volatile
    var activeJob: Job? = null
        private set

    private val lock = Any()
    private var sessionToken = 0L

    fun tryLaunch(
        scope: CoroutineScope,
        isStreamingNow: () -> Boolean,
        onFinallyReset: () -> Unit,
        onError: (Throwable) -> Unit = {},
        block: suspend () -> Unit,
    ): Job? {
        val job: Job
        synchronized(lock) {
            if (requestInFlight || isStreamingNow()) return null
            requestInFlight = true
            val token = ++sessionToken
            job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    block()
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    runCatching { onError(t) }
                } finally {
                    val currentJob = coroutineContext[Job]
                    synchronized(lock) {
                        val isCurrent = activeJob === currentJob && sessionToken == token
                        if (isCurrent) {
                            requestInFlight = false
                            activeJob = null
                        }
                        if (isCurrent || !requestInFlight) {
                            // Either this was the latest request, or it was cancelled and no newer
                            // request has started. Run the UI reset while holding the lock so a
                            // concurrent new launch cannot have its streaming state cleared.
                            onFinallyReset()
                        }
                    }
                }
            }
            activeJob = job
        }
        job.start()
        return job
    }

    fun cancelActive(): Job? {
        val job: Job?
        synchronized(lock) {
            sessionToken++
            job = activeJob
            activeJob = null
            requestInFlight = false
        }
        job?.cancel()
        return job
    }
}

/**
 * Pure-Kotlin multi-step tool loop, T2 confirmation gating, BAL guard, and
 * chunked streaming TTS coordinator used by ChatViewModel and JVM unit tests.
 */
object AgentLoopRunner {

    data class RunOutcome(
        val assembledBody: String,
        val ok: Boolean,
        val modelLabel: String,
        val searchNote: String,
        val actionSteps: List<ActionStep>,
        val actionOutcomes: List<PhoneExecutionResult>,
        val pendingConfirmation: PendingConfirmation?,
        val savedMemoryFacts: List<String>,
        val spokenSummary: String,
        val shouldSpeakFinal: Boolean,
        val earlySpoken: Boolean,
        val usage: TokenUsage = TokenUsage(),
        val reasoning: String = "",
    )

    data class StreamRoundResult(
        val ok: Boolean,
        val text: String,
        val modelLabel: String = "",
        val error: String = "",
        val sources: List<SearchResult> = emptyList(),
        val searchNote: String = "",
        val toolCalls: List<PhoneActionCall> = emptyList(),
        val usage: TokenUsage = TokenUsage(),
        val reasoning: String = "",
    )

    suspend fun run(
        initialTurns: List<ChatTurn>,
        settings: AppSettings,
        conversationId: Long,
        lastUserPrompt: String,
        speakOverride: Boolean,
        voiceMuted: Boolean,
        streamRound: suspend (turns: List<ChatTurn>, screenSnapshot: String, onDelta: suspend (String) -> Unit) -> StreamRoundResult,
        streamRoundMultimodal: (suspend (turns: List<ChatTurn>, screenSnapshot: String, screenFrameDataUri: String, onDelta: suspend (String) -> Unit) -> StreamRoundResult)? = null,
        enrichCall: (PhoneActionCall) -> PhoneActionCall = { it },
        preflightTool: suspend (PhoneActionCall) -> PhoneControlManager.PreflightResult = { PhoneControlManager.PreflightResult(it) },
        executeTool: suspend (call: PhoneActionCall, isFollowUpStep: Boolean) -> PhoneExecutionResult,
        readScreen: suspend () -> String = { "" },
        observeScreen: suspend () -> ScreenObservation? = { null },
        awaitUiTransition: suspend (sinceSeq: Long, timeoutMs: Long) -> Boolean = { _, _ -> false },
        awaitSettled: (suspend () -> Boolean)? = null,
        getScreenFrame: () -> String = { "" },
        captureAccessibilityFrame: (suspend () -> String)? = null,
        isAccessibilityEnabled: () -> Boolean = { false },
        saveMemories: suspend (List<String>) -> Unit = {},
        onVisiblePreview: (String) -> Unit = {},
        onActionStepProgress: (List<ActionStep>) -> Unit = {},
        onPendingConfirmation: (PendingConfirmation) -> Unit = {},
        onSpeakEarlyChunk: suspend (String) -> Unit = {},
        onSpeakFollowUpChunk: suspend (String) -> Unit = {},
        onPhaseChanged: (AgentPhase) -> Unit = {},
        nowMs: () -> Long = { System.currentTimeMillis() },
        elapsedRealtimeMs: () -> Long = { System.nanoTime() / 1_000_000L },
        delayFn: suspend (Long) -> Unit = { delay(it) },
    ): RunOutcome {
        val workingTurns = initialTurns.toMutableList()
        val allActionOutcomes = mutableListOf<PhoneExecutionResult>()
        val allActionSteps = mutableListOf<ActionStep>()
        val savedMemoryFacts = mutableListOf<String>()

        // Agent Mode capability gate: only enforce when multi-agent profiles are configured,
        // preserving legacy flat-settings behavior for existing installs/tests.
        val agentProfile = if (settings.agentProfilesConfigured) AgentConfigPolicy.profileFor(settings) else null
        val allowedToolNames: Set<String>? = agentProfile?.let { profile ->
            AgentConfigPolicy.filterAllowedTools(profile, null)
                .map { it.name.lowercase(Locale.ROOT) }
                .toSet()
        }
        fun agentGateOutcome(call: PhoneActionCall): PhoneExecutionResult? {
            val profile = agentProfile ?: return null
            val toolName = call.tool.lowercase(Locale.ROOT)
            if (allowedToolNames?.contains(toolName) == true) return null
            return PhoneExecutionResult(
                tool = call.tool,
                ok = false,
                message = "${call.tool} is disabled for ${profile.agentId.displayName} in ${profile.mode.label} mode.",
            )
        }

        val maxRounds = if (settings.phoneControlEnabled && settings.multiStepAgent) {
            settings.phoneAgentMaxSteps.coerceIn(1, 12)
        } else {
            1
        }
        val confirmTimeoutMs = if (speakOverride) {
            ActionGate.DEFAULT_VOICE_TIMEOUT_MS
        } else {
            ActionGate.DEFAULT_CHAT_TIMEOUT_MS
        }
        val shouldSpeak = settings.autoPlayResponses ||
            (speakOverride && settings.speakInlineVoiceReplies && !voiceMuted)

        var finalResult: StreamRoundResult? = null
        var totalTokensIn = 0L
        var totalTokensOut = 0L
        var totalReasoningTokens = 0L
        val reasoningParts = mutableListOf<String>()
        var latestVisibleText = ""
        var pendingFromLoop: PendingConfirmation? = null
        var earlySpoken = false
        var spokenRawCursor = 0
        var spokenWordCount = 0
        var firstRoundRawText = ""

        onPhaseChanged(AgentPhase.UNDERSTANDING)
        AgentActivityLog.record(
            phase = AgentPhase.UNDERSTANDING,
            title = "Understanding request",
            detail = lastUserPrompt.take(120),
            nowMs = nowMs(),
        )

        var latestObs: ScreenObservation? = null
        var pendingOnDemandFrame = ""

        for (stepIndex in 0 until maxRounds) {
            if (AutomationControlBus.isPaused() && settings.phoneControlEnabled && settings.allowAiPhoneActions) {
                if (stepIndex > 0) {
                    latestVisibleText = "Automation paused — Control panel se Resume karein."
                    break
                }
            }
            val currentObs = if (isAccessibilityEnabled() && (stepIndex > 0 || pendingOnDemandFrame.isNotBlank() || settings.screenVisionContextEnabled)) {
                observeScreen()
            } else {
                null
            }
            if (currentObs != null) latestObs = currentObs
            var frameDataUri = pendingOnDemandFrame
            pendingOnDemandFrame = ""
            if (frameDataUri.isBlank() && settings.screenVisionContextEnabled) {
                frameDataUri = getScreenFrame()
                // Smart on-demand Accessibility screenshot fallback ONLY when screen has <= 2 readable UI items
                // (e.g., WebView/canvas/media views) to avoid battery drain on normal accessible UIs.
                if (frameDataUri.isBlank() &&
                    captureAccessibilityFrame != null &&
                    stepIndex > 0 &&
                    isAccessibilityEnabled() &&
                    (currentObs == null || currentObs.elements.size <= 2) &&
                    currentObs?.hasPasswordField != true
                ) {
                    frameDataUri = captureAccessibilityFrame()
                }
            }
            if (stepIndex > 0 || frameDataUri.isNotBlank()) {
                onPhaseChanged(AgentPhase.OBSERVING)
                if (frameDataUri.isNotBlank()) {
                    AgentActivityLog.record(
                        phase = AgentPhase.OBSERVING,
                        title = "Inspecting live screen vision",
                        detail = if (isAccessibilityEnabled()) "Frame + Accessibility UI context" else "Live visual frame",
                        nowMs = nowMs(),
                    )
                }
            }
            val screenSnapshot = when {
                currentObs != null -> currentObs.toPromptSummary()
                stepIndex > 0 && isAccessibilityEnabled() -> readScreen()
                frameDataUri.isNotBlank() && isAccessibilityEnabled() -> readScreen()
                else -> ""
            }

            val buffer = StringBuilder()
            var lastFlush = 0L
            var roundEarlySpoken = false
            val onDelta: suspend (String) -> Unit = { chunk ->
                buffer.append(chunk)
                val now = elapsedRealtimeMs()
                if (now - lastFlush >= 60L) {
                    lastFlush = now
                    onVisiblePreview(PhoneActionProtocol.stripControlTagsForDisplay(buffer.toString()))
                }
                if (shouldSpeak && stepIndex == 0) {
                    val snapshot = buffer.toString()
                    if (!earlySpoken && !roundEarlySpoken) {
                        extractFirstSpeechChunkWithCursor(
                            rawStream = snapshot,
                            minChars = 12,
                            maxChars = 85,
                        )?.let { (earlyChunk, cursor) ->
                            roundEarlySpoken = true
                            earlySpoken = true
                            spokenRawCursor = cursor
                            spokenWordCount += countWords(earlyChunk)
                            onSpeakEarlyChunk(earlyChunk)
                        }
                    } else if (earlySpoken && spokenWordCount < 32 && spokenRawCursor < snapshot.length) {
                        extractNextSpeechChunk(
                            rawStream = snapshot,
                            fromIndex = spokenRawCursor,
                        )?.let { (nextChunk, nextCursor) ->
                            spokenRawCursor = nextCursor
                            spokenWordCount += countWords(nextChunk)
                            onSpeakFollowUpChunk(nextChunk)
                        }
                    }
                }
            }
            val result = if (streamRoundMultimodal != null) {
                streamRoundMultimodal(workingTurns, screenSnapshot, frameDataUri, onDelta)
            } else {
                streamRound(workingTurns, screenSnapshot, onDelta)
            }
            finalResult = result
            totalTokensIn += result.usage.input
            totalTokensOut += result.usage.output
            totalReasoningTokens += result.usage.reasoning
            if (result.reasoning.isNotBlank()) reasoningParts.add(result.reasoning.trim())
            if (stepIndex == 0 && result.ok && firstRoundRawText.isEmpty()) {
                firstRoundRawText = buffer.toString().ifBlank { result.text }
            }
            if (!result.ok) {
                onPhaseChanged(AgentPhase.ERROR)
                AgentActivityLog.record(
                    phase = AgentPhase.ERROR,
                    title = "Provider error",
                    detail = result.error,
                    ok = false,
                    nowMs = nowMs(),
                )
                break
            }

            val (noMemText, aiMemories) = MemoryEngine.extractAiMemoryTags(result.text)
            if (settings.autoSaveMemories && aiMemories.isNotEmpty()) {
                val safeFacts = aiMemories.filterNot { MemoryEngine.isSensitiveSecret(it) }
                if (safeFacts.isNotEmpty()) {
                    saveMemories(safeFacts)
                    savedMemoryFacts.addAll(safeFacts)
                }
            }

            val (cleanVisible, tagActionCalls) = PhoneActionProtocol.extractActionTags(noMemText)
            latestVisibleText = cleanVisible

            val rawActionCalls = buildList {
                addAll(result.toolCalls)
                tagActionCalls.forEach { tagCall ->
                    val dup = any { it.tool.equals(tagCall.tool, ignoreCase = true) && it.args == tagCall.args }
                    if (!dup) add(tagCall)
                }
            }

            if (rawActionCalls.isEmpty()) break
            if (!settings.phoneControlEnabled || !settings.allowAiPhoneActions) break

            onPhaseChanged(AgentPhase.PLANNING)
            AgentActivityLog.record(
                phase = AgentPhase.PLANNING,
                title = "Planned ${rawActionCalls.size} action(s)",
                detail = rawActionCalls.joinToString(", ") { it.tool },
                nowMs = nowMs(),
            )

            // Validate every tool call schema before ActionGate or execution.
            val validatedCalls = mutableListOf<PhoneActionCall>()
            var validationError: PhoneExecutionResult? = null
            for (raw in rawActionCalls) {
                when (val v = PhoneActionProtocol.validateAndSanitizeCall(raw)) {
                    is CallValidationResult.Valid -> validatedCalls.add(v.call)
                    is CallValidationResult.Invalid -> {
                        val err = PhoneExecutionResult(
                            tool = raw.tool,
                            ok = false,
                            message = "Invalid tool arguments: ${v.reason}",
                        )
                        validationError = err
                        allActionOutcomes.add(err)
                        allActionSteps.add(toActionStep(raw, err, 0L))
                        onActionStepProgress(allActionSteps.toList())
                        AgentActivityLog.record(
                            phase = AgentPhase.SAFETY_CHECK,
                            title = "Blocked invalid args (${raw.tool})",
                            detail = v.reason,
                            ok = false,
                            nowMs = nowMs(),
                        )
                        break
                    }
                }
            }
            if (validationError != null || validatedCalls.isEmpty()) break

            // When autoExecuteActions is OFF, queue the first actionable call for explicit user approval
            // instead of silently dropping action tags and displaying LLM prose as completed.
            if (!settings.autoExecuteActions) {
                val rawFirst = validatedCalls.firstOrNull { !it.tool.equals("done", ignoreCase = true) }
                    ?: break
                val blockedFirst = agentGateOutcome(rawFirst)
                if (blockedFirst != null) {
                    allActionOutcomes.add(blockedFirst)
                    allActionSteps.add(toActionStep(rawFirst, blockedFirst, 0L))
                    onActionStepProgress(allActionSteps.toList())
                    AgentActivityLog.record(
                        phase = AgentPhase.SAFETY_CHECK,
                        title = "Blocked by ${agentProfile?.agentId?.displayName ?: "agent"} policy (${rawFirst.tool})",
                        detail = blockedFirst.message,
                        ok = false,
                        nowMs = nowMs(),
                    )
                    break
                }
                val enriched = enrichCall(rawFirst)
                val preflight = preflightTool(enriched)
                if (preflight.error != null) {
                    val err = preflight.error
                    allActionOutcomes.add(err)
                    allActionSteps.add(toActionStep(enriched, err, 0L))
                    onActionStepProgress(allActionSteps.toList())
                    break
                }
                when (
                    val decision = ActionGate.evaluate(
                        call = preflight.call,
                        nowMs = nowMs(),
                        confirmTimeoutMs = confirmTimeoutMs,
                    )
                ) {
                    is GateDecision.Refuse -> {
                        val outcome = PhoneExecutionResult(
                            tool = preflight.call.tool,
                            ok = false,
                            message = decision.reason,
                        )
                        allActionOutcomes.add(outcome)
                        allActionSteps.add(toActionStep(preflight.call, outcome, 0L))
                        onActionStepProgress(allActionSteps.toList())
                    }
                    is GateDecision.RequireConfirmation -> {
                        pendingFromLoop = PendingConfirmation(
                            call = decision.call,
                            promptHinglish = decision.promptHinglish,
                            detail = decision.detail,
                            createdAtMs = nowMs(),
                            expiresAtMs = decision.expiresAtMs,
                            conversationId = conversationId,
                            speakAfter = speakOverride,
                        )
                        allActionSteps.add(
                            ActionStep(
                                id = preflight.call.id.ifBlank { "confirm_${allActionSteps.size + 1}" },
                                tool = preflight.call.tool,
                                title = ToolCatalog.titleFor(preflight.call.tool),
                                ok = false,
                                message = decision.promptHinglish,
                                status = ActionStepStatus.WARNING,
                                argsSummary = formatArgsSummary(preflight.call.args),
                            ),
                        )
                        onPendingConfirmation(pendingFromLoop)
                        onActionStepProgress(allActionSteps.toList())
                    }
                    is GateDecision.Allow -> {
                        val (prompt, detail) = ActionGate.confirmationPrompt(decision.call)
                        val created = nowMs()
                        pendingFromLoop = PendingConfirmation(
                            call = decision.call,
                            promptHinglish = prompt,
                            detail = detail,
                            createdAtMs = created,
                            expiresAtMs = created + confirmTimeoutMs.coerceAtLeast(1_000L),
                            conversationId = conversationId,
                            speakAfter = speakOverride,
                        )
                        allActionSteps.add(
                            ActionStep(
                                id = decision.call.id.ifBlank { "confirm_${allActionSteps.size + 1}" },
                                tool = decision.call.tool,
                                title = ToolCatalog.titleFor(decision.call.tool),
                                ok = false,
                                message = prompt,
                                status = ActionStepStatus.WARNING,
                                argsSummary = formatArgsSummary(decision.call.args),
                            ),
                        )
                        onPendingConfirmation(pendingFromLoop)
                        onActionStepProgress(allActionSteps.toList())
                    }
                }
                break
            }

            val roundOutcomes = mutableListOf<PhoneExecutionResult>()
            val roundVerificationNotes = mutableListOf<String>()
            var hardStopOnFailure = false
            var doneCalled = false

            for (rawCall in validatedCalls) {
                val blockedCall = agentGateOutcome(rawCall)
                if (blockedCall != null) {
                    roundOutcomes.add(blockedCall)
                    allActionOutcomes.add(blockedCall)
                    allActionSteps.add(toActionStep(rawCall, blockedCall, 0L))
                    onActionStepProgress(allActionSteps.toList())
                    AgentActivityLog.record(
                        phase = AgentPhase.SAFETY_CHECK,
                        title = "Blocked by ${agentProfile?.agentId?.displayName ?: "agent"} policy (${rawCall.tool})",
                        detail = blockedCall.message,
                        ok = false,
                        nowMs = nowMs(),
                    )
                    hardStopOnFailure = true
                    break
                }
                val enrichedCall = enrichCall(rawCall)
                val preflight = preflightTool(enrichedCall)
                if (preflight.error != null) {
                    val err = preflight.error
                    roundOutcomes.add(err)
                    allActionOutcomes.add(err)
                    allActionSteps.add(toActionStep(enrichedCall, err, 0L))
                    onActionStepProgress(allActionSteps.toList())
                    hardStopOnFailure = true
                    break
                }

                onPhaseChanged(AgentPhase.SAFETY_CHECK)
                val evaluated = ActionGate.evaluate(
                    call = preflight.call,
                    nowMs = nowMs(),
                    confirmTimeoutMs = confirmTimeoutMs,
                )
                val effectiveDecision = if (
                    evaluated is GateDecision.RequireConfirmation &&
                    evaluated.call.tool == "call_number" &&
                    settings.directVoiceCallEnabled &&
                    settings.autoExecuteActions
                ) {
                    GateDecision.Allow(RiskTier.T2_CONFIRM, evaluated.call)
                } else {
                    evaluated
                }
                when (val decision = effectiveDecision) {
                    is GateDecision.Refuse -> {
                        val outcome = PhoneExecutionResult(
                            tool = preflight.call.tool,
                            ok = false,
                            message = decision.reason,
                        )
                        roundOutcomes.add(outcome)
                        allActionOutcomes.add(outcome)
                        allActionSteps.add(toActionStep(preflight.call, outcome, 0L))
                        onActionStepProgress(allActionSteps.toList())
                        AgentActivityLog.record(
                            phase = AgentPhase.SAFETY_CHECK,
                            title = "Refused ${preflight.call.tool}",
                            detail = decision.reason,
                            ok = false,
                            nowMs = nowMs(),
                        )
                        hardStopOnFailure = true
                        break
                    }

                    is GateDecision.RequireConfirmation -> {
                        // T2-confirmed typing/tap on a sensitive screen still needs refusal (typing)
                        // or a sensitivity-aware confirmation prompt (taps/long-press).
                        val sensitiveScreenTool = decision.call.tool in setOf(
                            "type_text",
                            "tap_text",
                            "tap_node",
                            "tap_xy",
                            "tap_region",
                            "long_press",
                        )
                        val confirmObs = if (sensitiveScreenTool) {
                            if (isAccessibilityEnabled()) {
                                observeScreen() ?: latestObs
                            } else {
                                latestObs
                            }
                        } else {
                            null
                        }
                        val confirmSens = confirmObs?.let { assessSensitiveScreen(it) }
                        if (confirmSens != null &&
                            confirmSens.isSensitive &&
                            decision.call.tool == "type_text"
                        ) {
                            val blockedOutcome = PhoneExecutionResult(
                                tool = decision.call.tool,
                                ok = false,
                                message = confirmSens.reason,
                            )
                            roundOutcomes.add(blockedOutcome)
                            allActionOutcomes.add(blockedOutcome)
                            allActionSteps.add(toActionStep(decision.call, blockedOutcome, 0L))
                            onActionStepProgress(allActionSteps.toList())
                            AgentActivityLog.record(
                                phase = AgentPhase.SAFETY_CHECK,
                                title = "Blocked typing on sensitive screen",
                                detail = confirmSens.reason,
                                ok = false,
                                nowMs = nowMs(),
                            )
                            hardStopOnFailure = true
                            break
                        }
                        val sensitiveTapReason = confirmSens
                            ?.takeIf { it.isSensitive }
                            ?.reason
                            ?.takeIf {
                                decision.call.tool in setOf(
                                    "tap_text",
                                    "tap_node",
                                    "tap_xy",
                                    "tap_region",
                                    "long_press",
                                )
                            }
                        val prompt = if (sensitiveTapReason != null) {
                            "Sensitive screen par ${decision.call.tool} karna hai? $sensitiveTapReason"
                        } else {
                            decision.promptHinglish
                        }
                        val detail = if (sensitiveTapReason != null) {
                            "Sensitive screen confirmation: $sensitiveTapReason"
                        } else {
                            decision.detail
                        }
                        val created = nowMs()
                        pendingFromLoop = PendingConfirmation(
                            call = decision.call,
                            promptHinglish = prompt,
                            detail = detail,
                            createdAtMs = created,
                            expiresAtMs = decision.expiresAtMs,
                            conversationId = conversationId,
                            speakAfter = speakOverride,
                        )
                        val step = ActionStep(
                            id = preflight.call.id.ifBlank { "confirm_${allActionSteps.size + 1}" },
                            tool = preflight.call.tool,
                            title = ToolCatalog.titleFor(preflight.call.tool),
                            ok = false,
                            message = prompt,
                            status = ActionStepStatus.WARNING,
                            argsSummary = formatArgsSummary(preflight.call.args),
                        )
                        allActionSteps.add(step)
                        onPendingConfirmation(pendingFromLoop)
                        onActionStepProgress(allActionSteps.toList())
                        AgentActivityLog.record(
                            phase = AgentPhase.SAFETY_CHECK,
                            title = if (sensitiveTapReason != null) {
                                "Confirmation needed on sensitive screen (${preflight.call.tool})"
                            } else {
                                "Confirmation needed (${preflight.call.tool})"
                            },
                            detail = prompt,
                            ok = true,
                            nowMs = nowMs(),
                        )
                        hardStopOnFailure = true
                        break
                    }

                    is GateDecision.Allow -> {
                        val preActionObs = if (isAccessibilityEnabled()) {
                            observeScreen() ?: latestObs
                        } else {
                            latestObs
                        }
                        if (preActionObs != null &&
                            decision.call.tool in setOf(
                                "type_text",
                                "tap_text",
                                "tap_node",
                                "tap_xy",
                                "tap_region",
                                "long_press",
                            )
                        ) {
                            val sens = assessSensitiveScreen(preActionObs)
                            if (sens.isSensitive && decision.call.tool == "type_text") {
                                val blockedOutcome = PhoneExecutionResult(
                                    tool = decision.call.tool,
                                    ok = false,
                                    message = sens.reason,
                                )
                                roundOutcomes.add(blockedOutcome)
                                allActionOutcomes.add(blockedOutcome)
                                allActionSteps.add(toActionStep(decision.call, blockedOutcome, 0L))
                                onActionStepProgress(allActionSteps.toList())
                                AgentActivityLog.record(
                                    phase = AgentPhase.SAFETY_CHECK,
                                    title = "Blocked typing on sensitive screen",
                                    detail = sens.reason,
                                    ok = false,
                                    nowMs = nowMs(),
                                )
                                hardStopOnFailure = true
                                break
                            }
                            if (sens.isSensitive &&
                                decision.call.tool in setOf(
                                    "tap_text",
                                    "tap_node",
                                    "tap_xy",
                                    "tap_region",
                                    "long_press",
                                )
                            ) {
                                val created = nowMs()
                                val prompt = "Sensitive screen par ${decision.call.tool} karna hai? ${sens.reason}"
                                pendingFromLoop = PendingConfirmation(
                                    call = decision.call,
                                    promptHinglish = prompt,
                                    detail = "Sensitive screen confirmation: ${sens.reason}",
                                    createdAtMs = created,
                                    expiresAtMs = created + confirmTimeoutMs.coerceAtLeast(1_000L),
                                    conversationId = conversationId,
                                    speakAfter = speakOverride,
                                )
                                allActionSteps.add(
                                    ActionStep(
                                        id = decision.call.id.ifBlank { "confirm_${allActionSteps.size + 1}" },
                                        tool = decision.call.tool,
                                        title = ToolCatalog.titleFor(decision.call.tool),
                                        ok = false,
                                        message = prompt,
                                        status = ActionStepStatus.WARNING,
                                        argsSummary = formatArgsSummary(decision.call.args),
                                    ),
                                )
                                onPendingConfirmation(pendingFromLoop)
                                onActionStepProgress(allActionSteps.toList())
                                AgentActivityLog.record(
                                    phase = AgentPhase.SAFETY_CHECK,
                                    title = "Confirmation needed on sensitive screen (${decision.call.tool})",
                                    detail = prompt,
                                    ok = true,
                                    nowMs = created,
                                )
                                hardStopOnFailure = true
                                break
                            }
                        }

                        onPhaseChanged(AgentPhase.EXECUTING)
                        val started = elapsedRealtimeMs()
                        val outcome = try {
                            executeTool(decision.call, stepIndex > 0)
                        } catch (c: CancellationException) {
                            onPhaseChanged(AgentPhase.STOPPED)
                            throw c
                        }
                        val elapsed = (elapsedRealtimeMs() - started).coerceAtLeast(1L)
                        roundOutcomes.add(outcome)
                        allActionOutcomes.add(outcome)
                        allActionSteps.add(toActionStep(decision.call, outcome, elapsed))
                        onActionStepProgress(allActionSteps.toList())
                        AgentActivityLog.record(
                            phase = AgentPhase.EXECUTING,
                            title = ToolCatalog.titleFor(decision.call.tool),
                            detail = outcome.message,
                            ok = outcome.ok,
                            nowMs = nowMs(),
                        )

                        if (decision.call.tool.equals("done", ignoreCase = true)) {
                            doneCalled = true
                            break
                        }

                        if (!outcome.ok) {
                            if (outcome.missingPermission != null ||
                                outcome.guided ||
                                outcome.tool !in setOf("tap_text", "tap_node", "long_press")
                            ) {
                                hardStopOnFailure = true
                            }
                            break
                        }
                        if (outcome.needsObservation || (outcome.ok && decision.call.tool in ToolCatalog.observationTools)) {
                            onPhaseChanged(AgentPhase.VERIFYING)
                            if (outcome.capturedFrameDataUri.isNotBlank()) {
                                pendingOnDemandFrame = outcome.capturedFrameDataUri
                            }
                            val transitioned = if (awaitSettled != null) {
                                awaitSettled()
                            } else if (preActionObs != null) {
                                awaitUiTransition(preActionObs.uiEventSeq, 950L)
                            } else {
                                false
                            }
                            if (!transitioned && awaitSettled == null) delayFn(450L)
                            val postObs = if (isAccessibilityEnabled()) observeScreen() else null
                            if (postObs != null) {
                                latestObs = postObs
                                val ver = StateVerificationEngine.verify(
                                    tool = decision.call.tool,
                                    args = decision.call.args,
                                    before = preActionObs,
                                    after = postObs,
                                )
                                roundVerificationNotes.add(ver.summary)
                                AgentActivityLog.record(
                                    phase = AgentPhase.VERIFYING,
                                    title = "Verified ${decision.call.tool}",
                                    detail = ver.summary,
                                    ok = ver.verified && ver.errorDetected == null,
                                    nowMs = nowMs(),
                                )
                            }
                        }
                    }
                }
            }

            if (pendingFromLoop != null || hardStopOnFailure || doneCalled) break

            val needsObservation = roundOutcomes.any { it.ok && it.needsObservation }
            val chainedSettingsOrUi = isAccessibilityEnabled() &&
                PhoneActionProtocol.looksMultiStepPrompt(lastUserPrompt) &&
                roundOutcomes.any { it.ok && it.tool in setOf("open_settings", "open_whatsapp", "compose_sms") }
            val retryableUiFail = isAccessibilityEnabled() &&
                roundOutcomes.any {
                    !it.ok && !it.guided && it.missingPermission == null && it.tool in setOf("tap_text", "tap_node", "long_press")
                }
            val needsFollowUp = settings.multiStepAgent &&
                !doneCalled &&
                stepIndex + 1 < maxRounds &&
                (needsObservation || chainedSettingsOrUi || retryableUiFail)
            if (!needsFollowUp) break

            val explicitObserve = roundOutcomes.any {
                it.ok && it.tool in setOf("read_screen", "list_apps", "wait", "capture_screenshot")
            }
            if (!explicitObserve) {
                if (awaitSettled != null) {
                    awaitSettled()
                } else {
                    val preSeq = latestObs?.uiEventSeq ?: 0L
                    val transitioned = if (preSeq > 0L) awaitUiTransition(preSeq, 750L) else false
                    if (!transitioned) delayFn(650L)
                }
            }

            workingTurns.add(ChatTurn(role = "assistant", text = cleanVisible.ifBlank { "Checking device..." }))
            val postScreenObs = if (isAccessibilityEnabled()) observeScreen() else null
            if (postScreenObs != null) latestObs = postScreenObs
            val screenNow = postScreenObs?.toPromptSummary() ?: if (isAccessibilityEnabled()) readScreen() else ""
            val feedback = buildString {
                appendLine("Device tool execution output:")
                roundOutcomes.forEach { r ->
                    appendLine("- ${r.tool} (ok=${r.ok}): ${r.message}")
                }
                if (roundVerificationNotes.isNotEmpty()) {
                    appendLine("State verification:")
                    roundVerificationNotes.forEach { note -> appendLine("- $note") }
                }
                if (screenNow.isNotBlank()) {
                    appendLine("\nUpdated screen:")
                    appendLine(screenNow)
                }
                appendLine(
                    "Continue with the next action tag/tool call ONLY if more steps remain; " +
                        "call `done` or reply concisely when finished; " +
                        "never claim an action succeeded unless verification or tool output confirms it.",
                )
            }
            workingTurns.add(ChatTurn(role = "user", text = feedback))
        }

        val resolvedResult = finalResult
        val cleanedReplyText = PhoneActionProtocol.stripControlTagsForDisplay(latestVisibleText)
        val nonDoneOutcomes = allActionOutcomes.filterNot { it.tool == "done" }
        val doneOutcome = allActionOutcomes.lastOrNull { it.tool == "done" }
        val lastOutcome = nonDoneOutcomes.lastOrNull() ?: doneOutcome
        val actionFailed = lastOutcome != null && !lastOutcome.ok

        val assembledBody = when {
            pendingFromLoop != null -> pendingFromLoop.promptHinglish
            resolvedResult?.ok == true -> {
                val baseText = when {
                    lastOutcome != null && actionFailed -> lastOutcome.message
                    lastOutcome != null && cleanedReplyText.isBlank() ->
                        doneOutcome?.message?.takeIf { it.isNotBlank() && it != "Done." } ?: lastOutcome.message
                    else -> cleanedReplyText
                }
                if (resolvedResult.sources.isNotEmpty()) {
                    appendSources(baseText, resolvedResult.sources)
                } else {
                    baseText
                }
            }
            allActionOutcomes.isNotEmpty() -> buildString {
                lastOutcome?.let { appendLine(it.message) }
                append(resolvedResult?.error?.ifBlank { null } ?: ProviderChain.ALL_FAILED_HINGLISH_ERROR)
            }.trim()
            else -> resolvedResult?.error?.ifBlank { null } ?: ProviderChain.ALL_FAILED_HINGLISH_ERROR
        }.ifBlank { "Done." }

        val ok = (resolvedResult?.ok == true && !actionFailed) || pendingFromLoop != null
        val spokenSummary = when {
            pendingFromLoop != null -> pendingFromLoop.promptHinglish
            allActionOutcomes.isNotEmpty() -> {
                val summarySource = if (!actionFailed && doneOutcome != null && doneOutcome.message.isNotBlank() && doneOutcome.message != "Done.") {
                    doneOutcome.message
                } else {
                    lastOutcome!!.message
                }
                conciseSpokenText(summarySource)
            }
            resolvedResult?.ok == true -> conciseSpokenText(cleanedReplyText, appendDetailsHintIfLong = true)
            else -> conciseSpokenText(assembledBody)
        }

        val shouldSpeakFinal = shouldSpeak &&
            spokenSummary.isNotBlank() &&
            (!earlySpoken || allActionOutcomes.isNotEmpty() || pendingFromLoop != null)

        if (shouldSpeak &&
            earlySpoken &&
            allActionOutcomes.isEmpty() &&
            pendingFromLoop == null &&
            resolvedResult?.ok == true &&
            spokenWordCount < 35 &&
            firstRoundRawText.length > spokenRawCursor
        ) {
            val rawTail = firstRoundRawText.substring(spokenRawCursor)
            if (!rawTail.contains('[') && !rawTail.contains("REET_ACTION", ignoreCase = true)) {
                val tailClean = conciseSpokenText(
                    raw = rawTail,
                    maxWords = (36 - spokenWordCount).coerceAtLeast(6),
                )
                if (tailClean.length >= 3) {
                    onSpeakFollowUpChunk(tailClean)
                }
            }
        }

        return RunOutcome(
            assembledBody = assembledBody,
            ok = ok,
            modelLabel = resolvedResult?.modelLabel.orEmpty(),
            searchNote = resolvedResult?.searchNote.orEmpty(),
            actionSteps = allActionSteps,
            actionOutcomes = allActionOutcomes,
            pendingConfirmation = pendingFromLoop,
            savedMemoryFacts = savedMemoryFacts,
            spokenSummary = spokenSummary,
            shouldSpeakFinal = shouldSpeakFinal,
            earlySpoken = earlySpoken,
            usage = TokenUsage(
                input = totalTokensIn,
                output = totalTokensOut,
                reasoning = totalReasoningTokens,
            ),
            reasoning = reasoningParts.joinToString("\n\n"),
        )
    }

    /**
     * Buffers streamed reply deltas to the first sentence boundary (or ~120 chars)
     * in voice mode so TTS starts with minimal latency while deferring if an action tag starts.
     */
    fun extractFirstSpeechChunk(
        rawStream: String,
        minChars: Int = 20,
        maxChars: Int = 120,
    ): String? = extractFirstSpeechChunkWithCursor(rawStream, minChars, maxChars)?.first

    private fun extractFirstSpeechChunkWithCursor(
        rawStream: String,
        minChars: Int = 12,
        maxChars: Int = 85,
    ): Pair<String, Int>? {
        if (rawStream.contains('[') || rawStream.contains("REET_ACTION", ignoreCase = true)) {
            return null
        }
        val clean = rawStream
            .substringBefore("**Phone Actions**")
            .substringBefore("**Sources**")
        var nonSpace = 0
        var lastSpaceIdx = -1
        for (idx in clean.indices) {
            val ch = clean[idx]
            if (!ch.isWhitespace()) nonSpace++ else lastSpaceIdx = idx
            if (nonSpace < minChars) continue
            val isTerminator = ch == '।' || ch == '!' || ch == '?' || ch == '\n' ||
                (ch == '.' && (idx == clean.lastIndex || clean[idx + 1].isWhitespace()))
            if (isTerminator) {
                val text = conciseSpokenText(clean.substring(0, idx + 1))
                return if (text.isNotBlank()) text to (idx + 1) else null
            }
            if (nonSpace >= maxChars) {
                val cutIdx = if (lastSpaceIdx > 0) lastSpaceIdx else (idx + 1)
                val text = conciseSpokenText(clean.substring(0, cutIdx))
                return if (text.isNotBlank()) text to cutIdx else null
            }
        }
        return null
    }

    private fun extractNextSpeechChunk(
        rawStream: String,
        fromIndex: Int,
        minChars: Int = 12,
        maxChars: Int = 110,
    ): Pair<String, Int>? {
        if (fromIndex >= rawStream.length) return null
        val slice = rawStream.substring(fromIndex)
        if (slice.contains('[') || slice.contains("REET_ACTION", ignoreCase = true)) return null
        val pair = extractFirstSpeechChunkWithCursor(slice, minChars, maxChars) ?: return null
        return pair.first to (fromIndex + pair.second)
    }

    private fun countWords(text: String): Int =
        text.trim().split(Regex("""\s+""")).count { it.isNotBlank() }

    /** Limits spoken replies to <= 25 words / 1-2 short sentences (outcome-first). */
    fun conciseSpokenText(
        raw: String,
        maxWords: Int = 25,
        appendDetailsHintIfLong: Boolean = false,
    ): String {
        val clean = PhoneActionProtocol.stripControlTagsForDisplay(raw)
            .replace(Regex("""[*_`#>|~]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (clean.isEmpty()) return ""
        val words = clean.split(" ").filter { it.isNotBlank() }
        if (words.size <= maxWords) return clean
        val shortened = words.take(maxWords).joinToString(" ").trimEnd('.', ',', ';') + "."
        return if (appendDetailsHintIfLong) "$shortened Details chat me hain." else shortened
    }

    private fun assessSensitiveScreen(observation: ScreenObservation) =
        SensitiveScreenDetector.assess(
            packageName = observation.packageName,
            activityClass = observation.activityClass,
            hasPasswordField = observation.hasPasswordField,
            visibleLabels = observation.elements.map { it.label },
            secureWindowDetected = observation.hasSecureWindow,
        )

    fun toActionStep(
        call: PhoneActionCall,
        result: PhoneExecutionResult,
        durationMs: Long,
    ): ActionStep {
        val status = when {
            result.ok -> ActionStepStatus.SUCCESS
            result.guided -> ActionStepStatus.WARNING
            else -> ActionStepStatus.FAILED
        }
        return ActionStep(
            id = call.id.ifBlank { "${call.tool}_${System.currentTimeMillis()}" },
            tool = result.tool,
            title = result.title,
            ok = result.ok,
            message = result.message,
            timestamp = System.currentTimeMillis(),
            status = status,
            durationMs = durationMs,
            valuePreview = result.message.take(64),
            argsSummary = formatArgsSummary(call.args),
        )
    }

    fun formatArgsSummary(args: Map<String, String>): String =
        args.entries.filter { it.value.isNotBlank() }
            .joinToString(", ") { "${it.key}=${it.value.take(32)}" }

    private fun appendSources(text: String, sources: List<SearchResult>): String =
        buildString {
            append(text.trimEnd())
            append("\n\n**Sources**\n")
            sources.forEachIndexed { index, source ->
                append("${index + 1}. [${source.title}](${source.url})\n")
            }
        }
}

package com.reet.assistant.engine

import android.content.Context
import com.reet.assistant.data.AiProviderMode
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.ChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class DetectedApiKeys(
    val geminiKey: String?,
    val groqKey: String?,
    val shouldInterceptMessage: Boolean,
)

object ApiKeyPasteDetector {
    private val GEMINI_KEY_REGEX = Regex("""\bAIzaSy[0-9A-Za-z_-]{20,}\b""")
    private val GROQ_KEY_REGEX = Regex("""\bgsk_[0-9A-Za-z_]{20,}\b""")
    private val ALLOWED_FILLER_WORDS = setOf(
        "ye", "lo", "le", "mera", "meri", "mere", "apni", "apna", "add", "kar", "karo", "kardo",
        "lagao", "laga", "set", "save", "paste", "api", "key", "keys", "gemini", "groq",
        "hai", "aur", "and", "or", "ya", "here", "is", "are", "my", "the", "for", "please", "plz", "ok",
    )

    fun inspect(rawInput: String): DetectedApiKeys {
        val text = rawInput.trim()
        if (text.isEmpty()) return DetectedApiKeys(null, null, false)

        val geminiMatch = GEMINI_KEY_REGEX.find(text)?.value
        val groqMatch = GROQ_KEY_REGEX.find(text)?.value
        if (geminiMatch == null && groqMatch == null) {
            return DetectedApiKeys(null, null, false)
        }

        var remainder = text
        geminiMatch?.let { remainder = remainder.replace(it, " ") }
        groqMatch?.let { remainder = remainder.replace(it, " ") }

        val leftoverTokens = remainder
            .lowercase()
            .replace(Regex("""[:=,;\-\n\r\t"'()]+"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() && it !in ALLOWED_FILLER_WORDS }

        return DetectedApiKeys(
            geminiKey = geminiMatch,
            groqKey = groqMatch,
            shouldInterceptMessage = leftoverTokens.isEmpty(),
        )
    }

    fun maskKey(key: String): String {
        val clean = key.trim()
        if (clean.length <= 12) return "****"
        return "${clean.take(6)}...${clean.takeLast(4)}"
    }
}

data class ParsedCouncilMessage(
    val speaker: String? = null,
    val stage: String = "",
    val accentKey: String = "",
    val cleanBody: String,
)

object CouncilMessageParser {
    private val TAG_REGEX = Regex("""^\[\[COUNCIL_SPEAKER:([^|\]]+)\|([^|\]]*)\|([^\]]*)\]\]\s*""")

    fun format(speaker: String, stage: String, accentKey: String, body: String): String {
        val s1 = speaker.replace("|", " ").replace("]", "").trim()
        val s2 = stage.replace("|", " ").replace("]", "").trim()
        val s3 = accentKey.replace("|", " ").replace("]", "").trim()
        return "[[COUNCIL_SPEAKER:$s1|$s2|$s3]]\n$body"
    }

    fun parse(content: String): ParsedCouncilMessage {
        val match = TAG_REGEX.find(content) ?: return ParsedCouncilMessage(cleanBody = content)
        return ParsedCouncilMessage(
            speaker = match.groupValues[1].trim().ifBlank { null },
            stage = match.groupValues[2].trim(),
            accentKey = match.groupValues[3].trim(),
            cleanBody = content.removeRange(match.range).trimStart(),
        )
    }

    fun stripTag(content: String): String = parse(content).cleanBody
}

enum class CouncilBackend {
    GEMINI,
    GROQ,
}

data class CouncilMember(
    val id: String,
    val displayName: String,
    val roleLabel: String,
    val accentKey: String,
    val backend: CouncilBackend,
    val modelId: String,
)

object CouncilRosterBuilder {
    fun buildMembers(
        geminiKey: String,
        geminiModel: String,
        groqKey: String,
    ): List<CouncilMember> {
        val hasGemini = geminiKey.isNotBlank()
        val hasGroq = groqKey.isNotBlank()
        val list = mutableListOf<CouncilMember>()

        if (hasGemini) {
            val cleanModel = geminiModel.trim().ifBlank { AppPreferences.DEFAULT_GEMINI_MODEL }
            val shortLabel = if (cleanModel.contains("pro", ignoreCase = true)) "Gemini Pro" else "Gemini Flash"
            list.add(
                CouncilMember(
                    id = "gemini_main",
                    displayName = shortLabel,
                    roleLabel = "Architect & Solution Lead",
                    accentKey = "gemini",
                    backend = CouncilBackend.GEMINI,
                    modelId = cleanModel,
                )
            )
        }
        if (hasGroq) {
            list.add(
                CouncilMember(
                    id = "groq_70b",
                    displayName = "Groq Llama 3.3 70B",
                    roleLabel = if (hasGemini) "Deep Critic & Alternative Strategist" else "Lead Architect",
                    accentKey = "groq_70b",
                    backend = CouncilBackend.GROQ,
                    modelId = "llama-3.3-70b-versatile",
                )
            )
            list.add(
                CouncilMember(
                    id = "groq_8b",
                    displayName = "Groq Llama 3.1 8B",
                    roleLabel = "Fast Edge-Case & Practical Checker",
                    accentKey = "groq_8b",
                    backend = CouncilBackend.GROQ,
                    modelId = "llama-3.1-8b-instant",
                )
            )
        } else if (hasGemini) {
            val altGemini = if (geminiModel.contains("pro", ignoreCase = true)) "gemini-2.5-flash" else "gemini-2.5-pro"
            val altLabel = if (altGemini.contains("pro")) "Gemini 2.5 Pro" else "Gemini 2.5 Flash"
            list.add(
                CouncilMember(
                    id = "gemini_alt",
                    displayName = altLabel,
                    roleLabel = "Critical Reviewer",
                    accentKey = "gemini_pro",
                    backend = CouncilBackend.GEMINI,
                    modelId = altGemini,
                )
            )
        }
        return list
    }

    fun extractCouncilRequest(rawInput: String, mode: AiProviderMode): Pair<Boolean, String> {
        val trimmed = rawInput.trim()
        if (trimmed.startsWith("/council", ignoreCase = true)) {
            val rest = trimmed.removeRange(0, 8).trim().trimStart(':', '-', ' ')
            return true to rest.ifBlank { trimmed }
        }
        return (mode == AiProviderMode.COUNCIL) to trimmed
    }
}

object AiCouncilEngine {
    data class CouncilResult(
        val finalConsensusText: String,
        val finalMessageId: Long,
        val activeNames: List<String>,
    )

    suspend fun runCouncilDebate(
        context: Context,
        prefs: AppPreferences,
        geminiKey: String,
        geminiModel: String,
        groqKey: String,
        baseSystemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userQuestion: String,
        onCreateBubble: suspend (speaker: String, stage: String, accentKey: String, initialBody: String) -> Long,
        onUpdateBubble: suspend (msgId: Long, formattedContent: String) -> Unit,
        onFinalizeBubble: suspend (msgId: Long, formattedContent: String, meta: String) -> Unit,
    ): CouncilResult = coroutineScope {
        val members = CouncilRosterBuilder.buildMembers(geminiKey, geminiModel, groqKey)
        require(members.size >= 2) {
            "Add your Gemini and/or Groq API keys (paste directly in Chat or Settings) to start AI Council."
        }

        val cleanHistory = history.map { it.copy(content = CouncilMessageParser.stripTag(it.content)) }

        // Round 1: Open bubbles & run all active AI models in parallel!
        val round1MsgIds = members.map { member ->
            onCreateBubble(
                member.displayName,
                "Round 1 • ${member.roleLabel}",
                member.accentKey,
                CouncilMessageParser.format(
                    member.displayName,
                    "Round 1 • ${member.roleLabel}",
                    member.accentKey,
                    "Thinking...",
                ),
            )
        }

        val round1Answers = members.mapIndexed { idx, member ->
            async {
                val msgId = round1MsgIds[idx]
                val t0 = System.currentTimeMillis()
                val stage = "Round 1 • ${member.roleLabel}"
                val sys = "$baseSystemPrompt\n\n[COUNCIL ROLE: You are ${member.displayName}, acting as '${member.roleLabel}'. Give a sharp, practical, independent answer in the user's language (concise, max ~180 words) so the AI Council can compare approaches.]"
                var lastUiPush = 0L
                val reply = try {
                    callMember(
                        context = context,
                        prefs = prefs,
                        geminiKey = geminiKey,
                        groqKey = groqKey,
                        member = member,
                        systemPrompt = sys,
                        history = cleanHistory,
                        memoryContext = memoryContext,
                        userPrompt = userQuestion,
                    ) { partial ->
                        val now = System.currentTimeMillis()
                        if (now - lastUiPush >= 70L) {
                            lastUiPush = now
                            onUpdateBubble(msgId, CouncilMessageParser.format(member.displayName, stage, member.accentKey, partial))
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    "(Error from ${member.displayName}: ${e.message ?: "Request failed"})"
                }.ifBlank { "(No response)" }
                val sec = (System.currentTimeMillis() - t0) / 1000.0
                val formatted = CouncilMessageParser.format(member.displayName, stage, member.accentKey, reply)
                onFinalizeBubble(msgId, formatted, "%.1fs • %s".format(sec, member.modelId))
                member to reply
            }
        }.awaitAll()

        val summaryForDebate = round1Answers.joinToString("\n\n") { (m, txt) ->
            "### ${m.displayName} (${m.roleLabel}):\n$txt"
        }

        // Round 2: Direct AI-to-AI Peer Debate Bubble
        val debater = members[1]
        val debateStage = "Peer Discussion"
        val debateMsgId = onCreateBubble(
            debater.displayName,
            debateStage,
            debater.accentKey,
            CouncilMessageParser.format(debater.displayName, debateStage, debater.accentKey, "Reviewing other AIs' points..."),
        )
        val tDebate = System.currentTimeMillis()
        val debatePrompt = """
            User problem:
            $userQuestion

            Other AI answers in Round 1:
            $summaryForDebate

            Now talk directly to the other AI models by name (e.g., "@${members[0].displayName}", etc.):
            1. Say clearly where you agree or disagree with each AI's answer.
            2. Catch any bugs, missing steps, or risky assumptions.
            3. Propose improvements to combine the strongest ideas.
            Keep it crisp, natural, and in the user's language (English or Hinglish).
        """.trimIndent()

        var lastDebatePush = 0L
        val debateText = try {
            callMember(
                context = context,
                prefs = prefs,
                geminiKey = geminiKey,
                groqKey = groqKey,
                member = debater,
                systemPrompt = "$baseSystemPrompt\n\nYou are ${debater.displayName} in a live multi-AI roundtable discussion.",
                history = emptyList(),
                memoryContext = "",
                userPrompt = debatePrompt,
            ) { partial ->
                val now = System.currentTimeMillis()
                if (now - lastDebatePush >= 55L) {
                    lastDebatePush = now
                    onUpdateBubble(debateMsgId, CouncilMessageParser.format(debater.displayName, debateStage, debater.accentKey, partial))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            "Peer discussion unavailable: ${e.message ?: "Error"}"
        }.ifBlank { "(No response)" }
        val debateSec = (System.currentTimeMillis() - tDebate) / 1000.0
        onFinalizeBubble(
            debateMsgId,
            CouncilMessageParser.format(debater.displayName, debateStage, debater.accentKey, debateText),
            "%.1fs • Debate".format(debateSec),
        )

        // Round 3: Final Consensus Solution Bubble
        val chair = members[0]
        val consensusSpeaker = "Council Final Solution"
        val consensusStage = "Consensus (${chair.displayName})"
        val consensusMsgId = onCreateBubble(
            consensusSpeaker,
            consensusStage,
            "consensus",
            CouncilMessageParser.format(consensusSpeaker, consensusStage, "consensus", "Combining best points into final answer..."),
        )
        val tCons = System.currentTimeMillis()
        val consensusPrompt = """
            User problem:
            $userQuestion

            Round 1 AI Perspectives:
            $summaryForDebate

            Round 2 Peer Discussion (${debater.displayName}):
            $debateText

            Now deliver the FINAL COMBINED SOLUTION for the user. Merge the best verified ideas from every AI, fix every flaw pointed out in the debate, and give a clear, actionable step-by-step final answer in the user's language (English or Hinglish).
        """.trimIndent()

        var lastConsPush = 0L
        val finalSolution = try {
            callMember(
                context = context,
                prefs = prefs,
                geminiKey = geminiKey,
                groqKey = groqKey,
                member = chair,
                systemPrompt = "$baseSystemPrompt\n\nYou are the AI Council Chair delivering the final verified consensus solution.",
                history = cleanHistory,
                memoryContext = memoryContext,
                userPrompt = consensusPrompt,
            ) { partial ->
                val now = System.currentTimeMillis()
                if (now - lastConsPush >= 55L) {
                    lastConsPush = now
                    onUpdateBubble(consensusMsgId, CouncilMessageParser.format(consensusSpeaker, consensusStage, "consensus", partial))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            "Combined summary fallback (${round1Answers.firstOrNull()?.second ?: e.message})"
        }.ifBlank { round1Answers.firstOrNull()?.second.orEmpty().ifBlank { "(No response)" } }
        val consSec = (System.currentTimeMillis() - tCons) / 1000.0
        onFinalizeBubble(
            consensusMsgId,
            CouncilMessageParser.format(consensusSpeaker, consensusStage, "consensus", finalSolution),
            "%.1fs • Consensus".format(consSec),
        )

        CouncilResult(
            finalConsensusText = finalSolution,
            finalMessageId = consensusMsgId,
            activeNames = members.map { it.displayName },
        )
    }

    private suspend fun callMember(
        context: Context,
        prefs: AppPreferences,
        geminiKey: String,
        groqKey: String,
        member: CouncilMember,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userPrompt: String,
        onPartial: suspend (String) -> Unit,
    ): String {
        return when (member.backend) {
            CouncilBackend.GEMINI -> {
                val res = CloudHybridClient.generateWithPlugins(
                    context = context,
                    prefs = prefs,
                    apiKey = geminiKey,
                    modelName = member.modelId,
                    systemPrompt = systemPrompt,
                    history = history,
                    memoryContext = memoryContext,
                    userMessage = userPrompt,
                    attachedImage = null,
                    activeTools = emptyList(),
                    enableWebSearch = false,
                    onPartialText = onPartial,
                )
                when (res) {
                    is GeminiTurnResult.FinalText -> res.text
                    is GeminiTurnResult.NeedsConfirmation -> res.pendingAction.summary
                }
            }
            CouncilBackend.GROQ -> {
                PollinationsFreeClient.generateGroqChat(
                    apiKey = groqKey,
                    modelName = member.modelId,
                    systemPrompt = systemPrompt,
                    history = history,
                    memoryContext = memoryContext,
                    userMessage = userPrompt,
                    onPartialText = onPartial,
                ).text
            }
        }
    }
}

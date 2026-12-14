package com.reet.assistant.engine

import android.content.Context
import com.reet.assistant.data.AiProviderMode
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.data.CustomProviderRecord
import com.reet.assistant.plugins.AgentCallContextElement
import com.reet.assistant.plugins.AiPluginRecord
import com.reet.assistant.plugins.ModelPluginsExecutor
import com.reet.assistant.plugins.PluginToolSpec
import com.reet.assistant.plugins.ResolvedAgentPluginContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class DetectedApiKeys(
    val geminiKey: String? = null,
    val groqKey: String? = null,
    val openRouterKey: String? = null,
    val githubToken: String? = null,
    val shouldInterceptMessage: Boolean = false,
)

object ApiKeyPasteDetector {
    private val GEMINI_KEY_REGEX = Regex("""\bAIzaSy[0-9A-Za-z_-]{20,}\b""")
    private val GROQ_KEY_REGEX = Regex("""\bgsk_[0-9A-Za-z_]{20,}\b""")
    private val OPENROUTER_KEY_REGEX = Regex("""\bsk-or-v1-[0-9A-Za-z_-]{20,}\b""")
    private val GITHUB_TOKEN_REGEX = Regex("""\b(?:ghp_[0-9A-Za-z_]{20,}|github_pat_[0-9A-Za-z_]{20,})\b""")
    private val ALLOWED_FILLER_WORDS = setOf(
        "ye", "lo", "le", "mera", "meri", "mere", "apni", "apna", "add", "kar", "karo", "kardo",
        "lagao", "laga", "set", "save", "paste", "api", "key", "keys", "token", "gemini", "groq",
        "openrouter", "github", "git", "reet", "friday", "jarvis", "hai", "aur", "and", "or",
        "ya", "here", "is", "are", "my", "the", "for", "please", "plz", "ok", "free",
        "naya", "nayi", "naye", "new", "yeh", "this", "that", "use", "using", "karna", "dena",
    )

    private val QUESTION_WORDS = setOf(
        "why", "how", "what", "when", "where", "which", "who",
        "kaise", "kya", "kyun", "kahan", "kab", "kaun",
    )

    fun inspect(rawInput: String): DetectedApiKeys {
        val text = rawInput.trim()
        if (text.isEmpty()) return DetectedApiKeys()

        val geminiMatch = GEMINI_KEY_REGEX.find(text)?.value
        val groqMatch = GROQ_KEY_REGEX.find(text)?.value
        val openRouterMatch = OPENROUTER_KEY_REGEX.find(text)?.value
        val githubMatch = GITHUB_TOKEN_REGEX.find(text)?.value
        if (geminiMatch == null && groqMatch == null && openRouterMatch == null && githubMatch == null) {
            return DetectedApiKeys()
        }

        var remainder = text
        geminiMatch?.let { remainder = remainder.replace(it, " ") }
        groqMatch?.let { remainder = remainder.replace(it, " ") }
        openRouterMatch?.let { remainder = remainder.replace(it, " ") }
        githubMatch?.let { remainder = remainder.replace(it, " ") }

        val leftoverTokens = remainder
            .lowercase()
            .replace(Regex("""[:=,;\-\n\r\t"'()]+"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() && it !in ALLOWED_FILLER_WORDS }

        val looksLikeQuestion = text.contains('?') || leftoverTokens.any { it in QUESTION_WORDS }
        return DetectedApiKeys(
            geminiKey = geminiMatch,
            groqKey = groqMatch,
            openRouterKey = openRouterMatch,
            githubToken = githubMatch,
            shouldInterceptMessage = leftoverTokens.isEmpty() || !looksLikeQuestion,
        )
    }

    fun maskKey(key: String): String {
        val clean = key.trim()
        if (clean.length <= 12) return "****"
        return "${clean.take(8)}...${clean.takeLast(4)}"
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
    private val ACCIDENTAL_SPEAKER_BRACKET_PREFIX = Regex(
        """^\s*\[(?:Reet|Friday|Jarvis|Assistant|Custom AI)\]\s*:?\s*""",
        RegexOption.IGNORE_CASE,
    )

    fun format(speaker: String, stage: String, accentKey: String, body: String): String {
        val s1 = speaker.replace("|", " ").replace("]", "").trim()
        val s2 = stage.replace("|", " ").replace("]", "").trim()
        val s3 = accentKey.replace("|", " ").replace("]", "").trim()
        val cleanBody = stripAccidentalSpeakerPrefix(stripTag(body))
        return "[[COUNCIL_SPEAKER:$s1|$s2|$s3]]\n$cleanBody"
    }

    fun stripAccidentalSpeakerPrefix(raw: String): String {
        var current = raw
        repeat(2) {
            val stripped = ACCIDENTAL_SPEAKER_BRACKET_PREFIX.replaceFirst(current, "")
            if (stripped == current || stripped.isBlank()) return current
            current = stripped.trimStart()
        }
        return current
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

    fun formatForHistory(content: String): String {
        val parsed = parse(content)
        return if (parsed.speaker != null && parsed.cleanBody.isNotBlank()) {
            "[${parsed.speaker}]: ${parsed.cleanBody}"
        } else {
            parsed.cleanBody
        }
    }

    fun formatForViewerHistory(content: String, viewerAgentName: String): String {
        val parsed = parse(content)
        val body = stripAccidentalSpeakerPrefix(parsed.cleanBody).trim()
        if (body.isEmpty()) return ""
        return when {
            parsed.speaker == null -> body
            parsed.speaker.equals(viewerAgentName, ignoreCase = true) -> body
            else -> "(Teammate ${parsed.speaker} wrote earlier — NOT you): $body"
        }
    }
}

enum class SquadChipMode(val label: String) {
    AUTO("Auto"),
    REET("Reet"),
    FRIDAY("Friday"),
    JARVIS("Jarvis"),
    CUSTOM("Custom"),
    ALL("All"),
    DISCUSS("Discuss"),
}

enum class SquadAgentId(
    val displayName: String,
    val engineLabel: String,
    val accentKey: String,
    val missingKeyHint: String,
) {
    REET("Reet", "Gemini AI", "reet", "Reet (Gemini Key AIzaSy...)"),
    FRIDAY("Friday", "Groq AI", "friday", "Friday (Groq Key gsk_...)"),
    JARVIS("Jarvis", "OpenRouter Free", "jarvis", "Jarvis (OpenRouter Free Key sk-or-v1-...)"),
    CUSTOM("Custom Link", "Custom Link", "custom", "Custom Provider Link (Settings)"),
    ;

    companion object {
        val CORE_AGENTS = listOf(REET, FRIDAY, JARVIS)
    }
}

enum class SquadTurnKind {
    DEFAULT_SINGLE,
    NAMED_DIRECT,
    ALL_DIRECT,
    DISCUSS,
}

data class ParsedSquadRequest(
    val kind: SquadTurnKind,
    val targets: List<SquadAgentId>,
    val cleanPrompt: String,
    val customProviderIds: List<String> = emptyList(),
)

object SquadRequestRouter {
    private val DISCUSS_TRIGGERS = listOf(
        Regex("""\b(?:a?pas|aapas)\s+(?:mai[n]?|me(?:in)?)\s+(?:discuss|baat|talk|chat|soch)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:discuss\s+kar(?:ke|o)?|debate\s+kar(?:ke|o)?|mil\s*kar\s+(?:discuss|baat|jawab|javab)|ek\s+do?osre\s+se\s+(?:baat|discuss)|roundtable)\b""", RegexOption.IGNORE_CASE),
        Regex("""^(?:discuss|debate)\s*[:,]\s*""", RegexOption.IGNORE_CASE),
    )

    private val ALL_DIRECT_TRIGGERS = listOf(
        Regex("""\b(?:all|sab|sabhi|saare|sare|teeno|tino|charo|chaaro)(?:\s+log|\s+ai|\s+models)?\s+(?:ja[vw]ab|jawaab|javaab|reply|answer|batao|bata|bolo|likho|solve)(?:\s+do)?\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:all\s+of\s+you|teeno\s+ai|sabhi\s+ai)\b""", RegexOption.IGNORE_CASE),
    )

    private val REET_MENTION = Regex("""(?:^|[\s,(])@?reet\b""", RegexOption.IGNORE_CASE)
    private val JARVIS_MENTION = Regex("""(?:^|[\s,(])@?jarvis\b""", RegexOption.IGNORE_CASE)
    private val CUSTOM_EXPLICIT_MENTION = Regex("""^(?:\s*@(?:custom|link)\b|\s*(?:custom|link)\s*[:,])""", RegexOption.IGNORE_CASE)
    private val FRIDAY_EXPLICIT_PATTERNS = listOf(
        Regex("""^\s*@friday\b""", RegexOption.IGNORE_CASE),
        Regex("""^\s*friday\s*[:,]""", RegexOption.IGNORE_CASE),
        Regex("""@friday\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:hey|hi|hy|hii|helo|hlo|hlw|hello|ok|oye|yo|dear|bhai|bro|boss|ask|tell|sun|suno)\s+@?friday\b""", RegexOption.IGNORE_CASE),
        Regex("""\bfriday\s*[:,]""", RegexOption.IGNORE_CASE),
        Regex("""\bfriday\s+(?:se|tu|tum|aap|ja[vw]ab|jawaab|javaab|reply|batao|bata|explain|solve|check|likho|likh|karo|do|plz|please)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bfriday\s+ko\s+(?:bolo|bol|bolna|bolne|pucho|puch|puchho|pooch|kaho|kah|keh|ja[vw]ab|jawaab|javaab|reply|answer|samjhao|batao|bata|bhejo|chalao|lagao|check|karne|dene)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bfriday\s+(?:aur|and|ya|or|&)\s+(?:reet|jarvis)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:reet|jarvis)\s+(?:aur|and|ya|or|&)\s+friday\b""", RegexOption.IGNORE_CASE),
    )
    private val FRIDAY_LEADING_SIMPLE = Regex("""^\s*friday\b(?:\s+([a-zA-Z]+))?""", RegexOption.IGNORE_CASE)
    private val FRIDAY_WEEKDAY_NEXT_WORDS = setOf("ko", "ke", "ka", "ki", "night", "morning", "evening", "afternoon", "midnight", "market", "prayer", "is", "was")
    private val FRIDAY_WEEKDAY_PREV_WORDS = setOf("next", "last", "this", "on", "every", "good", "black", "coming", "happy", "until", "before", "after", "since", "till")
    private val FRIDAY_TRAILING = Regex("""(?:^|[\s,])(@?friday)[\s\?\.\!]*$""", RegexOption.IGNORE_CASE)

    fun parse(
        rawInput: String,
        chipMode: SquadChipMode = SquadChipMode.AUTO,
        providerMode: AiProviderMode = AiProviderMode.AUTO,
        customProviders: List<CustomProviderRecord> = emptyList(),
    ): ParsedSquadRequest {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ParsedSquadRequest(SquadTurnKind.DEFAULT_SINGLE, emptyList(), "")
        }

        val hasSlashCouncil = trimmed.startsWith("/council", ignoreCase = true)
        val hasSlashAll = trimmed.startsWith("/all", ignoreCase = true) || trimmed.startsWith("@all", ignoreCase = true)
        val wantsDiscuss = hasSlashCouncil || DISCUSS_TRIGGERS.any { it.containsMatchIn(trimmed) }
        val wantsAllDirect = !wantsDiscuss && (hasSlashAll || ALL_DIRECT_TRIGGERS.any { it.containsMatchIn(trimmed) })

        val (mentioned, matchedCustomIds) = detectMentionedAgents(trimmed, customProviders)
        val cleaned = stripCommandTags(trimmed, customProviders)

        if (wantsDiscuss) {
            val targets = if (mentioned.size >= 2) mentioned else SquadAgentId.entries
            return ParsedSquadRequest(SquadTurnKind.DISCUSS, targets, cleaned, matchedCustomIds)
        }
        if (wantsAllDirect) {
            val targets = if (mentioned.size >= 2) mentioned else SquadAgentId.entries
            return ParsedSquadRequest(SquadTurnKind.ALL_DIRECT, targets, cleaned, matchedCustomIds)
        }
        if (mentioned.isNotEmpty()) {
            return ParsedSquadRequest(SquadTurnKind.NAMED_DIRECT, mentioned, cleaned, matchedCustomIds)
        }

        return when (chipMode) {
            SquadChipMode.REET -> ParsedSquadRequest(SquadTurnKind.NAMED_DIRECT, listOf(SquadAgentId.REET), cleaned)
            SquadChipMode.FRIDAY -> ParsedSquadRequest(SquadTurnKind.NAMED_DIRECT, listOf(SquadAgentId.FRIDAY), cleaned)
            SquadChipMode.JARVIS -> ParsedSquadRequest(SquadTurnKind.NAMED_DIRECT, listOf(SquadAgentId.JARVIS), cleaned)
            SquadChipMode.CUSTOM -> ParsedSquadRequest(SquadTurnKind.NAMED_DIRECT, listOf(SquadAgentId.CUSTOM), cleaned)
            SquadChipMode.ALL -> ParsedSquadRequest(SquadTurnKind.ALL_DIRECT, SquadAgentId.entries, cleaned)
            SquadChipMode.DISCUSS -> ParsedSquadRequest(SquadTurnKind.DISCUSS, SquadAgentId.entries, cleaned)
            SquadChipMode.AUTO -> {
                if (providerMode == AiProviderMode.COUNCIL) {
                    ParsedSquadRequest(SquadTurnKind.DISCUSS, SquadAgentId.entries, cleaned)
                } else {
                    ParsedSquadRequest(SquadTurnKind.DEFAULT_SINGLE, emptyList(), trimmed)
                }
            }
        }
    }

    private fun detectMentionedAgents(
        text: String,
        customProviders: List<CustomProviderRecord>,
    ): Pair<List<SquadAgentId>, List<String>> {
        val found = mutableListOf<SquadAgentId>()
        if (REET_MENTION.containsMatchIn(text)) found.add(SquadAgentId.REET)
        if (isFridayAddressed(text)) found.add(SquadAgentId.FRIDAY)
        if (JARVIS_MENTION.containsMatchIn(text)) found.add(SquadAgentId.JARVIS)

        val matchedCustomIds = mutableListOf<String>()
        for (cp in customProviders) {
            val name = cp.name.trim()
            if (name.length >= 2) {
                val pattern = Regex("""(?:^|[\s,(])@?${Regex.escape(name)}\b""", RegexOption.IGNORE_CASE)
                if (pattern.containsMatchIn(text)) {
                    matchedCustomIds.add(cp.id)
                }
            }
        }
        if (matchedCustomIds.isNotEmpty() || (customProviders.isNotEmpty() && CUSTOM_EXPLICIT_MENTION.containsMatchIn(text))) {
            found.add(SquadAgentId.CUSTOM)
        }
        return found to matchedCustomIds
    }

    private fun isFridayAddressed(text: String): Boolean {
        if (FRIDAY_EXPLICIT_PATTERNS.any { it.containsMatchIn(text) }) return true
        val leading = FRIDAY_LEADING_SIMPLE.find(text)
        if (leading != null) {
            val nextWord = leading.groupValues.getOrNull(1).orEmpty().lowercase()
            if (nextWord !in FRIDAY_WEEKDAY_NEXT_WORDS) return true
        }
        val trimmed = text.trim()
        val trailingMatch = FRIDAY_TRAILING.find(trimmed)
        if (trailingMatch != null) {
            val prevWord = trimmed
                .substring(0, trailingMatch.range.first)
                .trim()
                .lowercase()
                .split(Regex("""\s+"""))
                .lastOrNull()
                .orEmpty()
                .trim(',', ':', ';')
            if (prevWord !in FRIDAY_WEEKDAY_PREV_WORDS) return true
        }
        return false
    }

    private fun stripCommandTags(
        input: String,
        customProviders: List<CustomProviderRecord> = emptyList(),
    ): String {
        var s = input.trim()
        val customAlts = customProviders
            .map { it.name.trim() }
            .filter { it.length >= 2 }
            .joinToString("|") { Regex.escape(it) }
        val customMentionPrefix = if (customAlts.isNotEmpty()) {
            "|@(?:$customAlts)|(?:$customAlts)\\s*[:,]"
        } else {
            ""
        }
        val prefixes = listOf(
            Regex("""^/council\b[:,?\-\s]*""", RegexOption.IGNORE_CASE),
            Regex("""^(?:/all|@all)\b[:,?\-\s]*""", RegexOption.IGNORE_CASE),
            Regex("""^(?:@(?:reet|friday|jarvis|custom|link)$customMentionPrefix)\b[:,?\-\s]*""", RegexOption.IGNORE_CASE),
            Regex("""^(?:reet|friday|jarvis|custom|link)\s*[:,]\s+""", RegexOption.IGNORE_CASE),
        )
        for (regex in prefixes) {
            val replaced = regex.replaceFirst(s, "").trim()
            if (replaced.isNotBlank()) s = replaced
        }
        return s.ifBlank { input.trim() }
    }
}

enum class CouncilBackend {
    GEMINI,
    GROQ,
    OPENROUTER,
    FREE_OPEN,
    CUSTOM,
}

data class CouncilMember(
    val agentId: SquadAgentId,
    val displayName: String,
    val roleLabel: String,
    val accentKey: String,
    val backend: CouncilBackend,
    val modelId: String,
    val customConfig: CustomProviderRecord? = null,
)

object CouncilRosterBuilder {
    fun buildMembers(
        geminiKey: String,
        geminiModel: String,
        groqKey: String,
        openRouterKey: String = "",
        openRouterModel: String = AppPreferences.DEFAULT_OPENROUTER_MODEL,
        groqModel: String = AppPreferences.DEFAULT_GROQ_MODEL,
        customProviders: List<CustomProviderRecord> = emptyList(),
        onlySquadEnabledCustom: Boolean = true,
        includeBuiltInFreeAgents: Boolean = false,
        fastGroqFallbackForSquad: Boolean = false,
        availableGroqModels: List<String> = emptyList(),
    ): List<CouncilMember> {
        val list = mutableListOf<CouncilMember>()
        val cleanGroq = groqModel.trim().ifBlank { AppPreferences.DEFAULT_GROQ_MODEL }
        val useFastGroqForOthers = includeBuiltInFreeAgents && fastGroqFallbackForSquad && groqKey.isNotBlank()

        if (geminiKey.isNotBlank()) {
            val cleanGemini = geminiModel.trim().ifBlank { AppPreferences.DEFAULT_GEMINI_MODEL }
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.REET,
                    displayName = SquadAgentId.REET.displayName,
                    roleLabel = "Gemini AI",
                    accentKey = SquadAgentId.REET.accentKey,
                    backend = CouncilBackend.GEMINI,
                    modelId = cleanGemini,
                )
            )
        } else if (useFastGroqForOthers) {
            val reetFastModel = OpenAiModelCatalog.pickGroqModelForAgent(availableGroqModels, cleanGroq, "Reet")
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.REET,
                    displayName = SquadAgentId.REET.displayName,
                    roleLabel = "Fast AI • ${reetFastModel.substringAfterLast('/')}",
                    accentKey = SquadAgentId.REET.accentKey,
                    backend = CouncilBackend.GROQ,
                    modelId = reetFastModel,
                )
            )
        } else if (includeBuiltInFreeAgents) {
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.REET,
                    displayName = SquadAgentId.REET.displayName,
                    roleLabel = "Free Open AI",
                    accentKey = SquadAgentId.REET.accentKey,
                    backend = CouncilBackend.FREE_OPEN,
                    modelId = FreeOpenEngine.POLLINATIONS_FAST.displayLabel,
                )
            )
        }
        if (groqKey.isNotBlank()) {
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.FRIDAY,
                    displayName = SquadAgentId.FRIDAY.displayName,
                    roleLabel = "Groq AI",
                    accentKey = SquadAgentId.FRIDAY.accentKey,
                    backend = CouncilBackend.GROQ,
                    modelId = cleanGroq,
                )
            )
        } else if (includeBuiltInFreeAgents) {
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.FRIDAY,
                    displayName = SquadAgentId.FRIDAY.displayName,
                    roleLabel = "Llama 3.2 Free",
                    accentKey = SquadAgentId.FRIDAY.accentKey,
                    backend = CouncilBackend.FREE_OPEN,
                    modelId = FreeOpenEngine.LLAMA_3_2_3B.displayLabel,
                )
            )
        }
        if (openRouterKey.isNotBlank()) {
            val cleanOr = openRouterModel.trim().ifBlank { AppPreferences.DEFAULT_OPENROUTER_MODEL }
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.JARVIS,
                    displayName = SquadAgentId.JARVIS.displayName,
                    roleLabel = "OpenRouter Free",
                    accentKey = SquadAgentId.JARVIS.accentKey,
                    backend = CouncilBackend.OPENROUTER,
                    modelId = cleanOr,
                )
            )
        } else if (useFastGroqForOthers) {
            val jarvisFastModel = OpenAiModelCatalog.pickGroqModelForAgent(availableGroqModels, cleanGroq, "Jarvis")
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.JARVIS,
                    displayName = SquadAgentId.JARVIS.displayName,
                    roleLabel = "Fast AI • ${jarvisFastModel.substringAfterLast('/')}",
                    accentKey = SquadAgentId.JARVIS.accentKey,
                    backend = CouncilBackend.GROQ,
                    modelId = jarvisFastModel,
                )
            )
        } else if (includeBuiltInFreeAgents) {
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.JARVIS,
                    displayName = SquadAgentId.JARVIS.displayName,
                    roleLabel = "DeepSeek V4 Free",
                    accentKey = SquadAgentId.JARVIS.accentKey,
                    backend = CouncilBackend.FREE_OPEN,
                    modelId = FreeOpenEngine.DEEPSEEK_QWEN35_MAIN.displayLabel,
                )
            )
        }
        val matchingCustom = if (onlySquadEnabledCustom) {
            customProviders.filter { it.includeInSquad && it.endpointUrl.isNotBlank() }
        } else {
            customProviders.filter { it.endpointUrl.isNotBlank() }
        }
        for (cp in matchingCustom) {
            list.add(
                CouncilMember(
                    agentId = SquadAgentId.CUSTOM,
                    displayName = cp.name.ifBlank { "Custom AI" },
                    roleLabel = "Custom Link",
                    accentKey = SquadAgentId.CUSTOM.accentKey,
                    backend = CouncilBackend.CUSTOM,
                    modelId = cp.modelId,
                    customConfig = cp,
                )
            )
        }
        return list
    }

    fun missingHintsForTargets(
        requestedTargets: List<SquadAgentId>,
        geminiKey: String,
        groqKey: String,
        openRouterKey: String,
        customProviders: List<CustomProviderRecord> = emptyList(),
    ): List<String> = requestedTargets.mapNotNull { id ->
        val missing = when (id) {
            SquadAgentId.REET -> geminiKey.isBlank()
            SquadAgentId.FRIDAY -> groqKey.isBlank()
            SquadAgentId.JARVIS -> openRouterKey.isBlank()
            SquadAgentId.CUSTOM -> customProviders.none { it.endpointUrl.isNotBlank() }
        }
        if (missing) id.missingKeyHint else null
    }

    fun extractCouncilRequest(rawInput: String, mode: AiProviderMode): Pair<Boolean, String> {
        val parsed = SquadRequestRouter.parse(rawInput, SquadChipMode.AUTO, mode)
        return (parsed.kind == SquadTurnKind.DISCUSS) to parsed.cleanPrompt
    }
}

class SquadPendingConfirmationException(
    val result: GeminiTurnResult.NeedsConfirmation,
) : RuntimeException(result.pendingAction.summary)

object AiCouncilEngine {
    data class SquadTurnResult(
        val finalReplyText: String,
        val finalMessageId: Long,
        val activeNames: List<String>,
        val missingTargetHints: List<String>,
    )

    suspend fun runSquadTurn(
        context: Context,
        prefs: AppPreferences,
        kind: SquadTurnKind,
        requestedTargets: List<SquadAgentId>,
        requestedCustomIds: List<String> = emptyList(),
        geminiKey: String,
        geminiModel: String,
        groqKey: String,
        groqModel: String = AppPreferences.DEFAULT_GROQ_MODEL,
        openRouterKey: String,
        openRouterModel: String,
        customProviders: List<CustomProviderRecord> = emptyList(),
        activeCustomProviderId: String = "",
        aiPlugins: List<AiPluginRecord> = emptyList(),
        activeTools: List<PluginToolSpec> = emptyList(),
        fastGroqFallbackForSquad: Boolean = true,
        availableGroqModels: List<String> = emptyList(),
        ownerNickname: String,
        reetBaseSystemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userQuestion: String,
        onModelAutoSwitched: ((CouncilBackend, String, String?) -> Unit)? = null,
        onNeedsConfirmation: (suspend (GeminiTurnResult.NeedsConfirmation, Long, Long, CouncilMember) -> Unit)? = null,
        onCreateBubble: suspend (speaker: String, stage: String, accentKey: String, initialBody: String) -> Long,
        onUpdateBubble: suspend (msgId: Long, formattedContent: String) -> Unit,
        onFinalizeBubble: suspend (msgId: Long, formattedContent: String, meta: String) -> Unit,
    ): SquadTurnResult = coroutineScope {
        val allConfigured = CouncilRosterBuilder.buildMembers(
            geminiKey = geminiKey,
            geminiModel = geminiModel,
            groqKey = groqKey,
            openRouterKey = openRouterKey,
            openRouterModel = openRouterModel,
            groqModel = groqModel,
            customProviders = customProviders,
            onlySquadEnabledCustom = (kind != SquadTurnKind.NAMED_DIRECT),
            includeBuiltInFreeAgents = true,
            fastGroqFallbackForSquad = fastGroqFallbackForSquad,
            availableGroqModels = availableGroqModels,
        )

        val targetOrder = if (requestedTargets.isNotEmpty()) requestedTargets else SquadAgentId.CORE_AGENTS
        val activeMembers = buildList {
            for (target in targetOrder) {
                if (target != SquadAgentId.CUSTOM) {
                    allConfigured.firstOrNull { it.agentId == target }?.let { add(it) }
                } else {
                    val customPool = allConfigured.filter { it.agentId == SquadAgentId.CUSTOM }
                    if (requestedCustomIds.isNotEmpty()) {
                        addAll(customPool.filter { it.customConfig?.id in requestedCustomIds })
                    } else if (kind == SquadTurnKind.NAMED_DIRECT) {
                        val chosen = customPool.firstOrNull { it.customConfig?.id == activeCustomProviderId }
                            ?: customPool.firstOrNull()
                        chosen?.let { add(it) }
                    } else {
                        addAll(customPool)
                    }
                }
            }
        }
        val missingHints = if (targetOrder == listOf(SquadAgentId.CUSTOM) && activeMembers.isEmpty()) {
            listOf(SquadAgentId.CUSTOM.missingKeyHint)
        } else {
            emptyList()
        }

        require(activeMembers.isNotEmpty()) {
            "Requested AI active nahi hai. Pehle key paste karein:\n• ${missingHints.joinToString("\n• ")}"
        }
        if (kind == SquadTurnKind.DISCUSS) {
            require(activeMembers.size >= 2) {
                "Apas mein discuss karwane ke liye kam se kam 2 AIs ki keys add karein:\n• ${missingHints.joinToString("\n• ")}"
            }
        }

        val cleanOwner = ownerNickname.trim().ifBlank { AppPreferences.DEFAULT_COMPANION_NICKNAME }
        val cleanHistory = history.map {
            if (it.role == "assistant") {
                it.copy(content = CouncilMessageParser.formatForHistory(it.content))
            } else {
                it
            }
        }

        val stageForDirect = { m: CouncilMember ->
            if (kind == SquadTurnKind.DISCUSS) "Round 1 • ${m.roleLabel}" else m.roleLabel
        }

        // Create live bubbles for every active squad member first
        val bubbleIds = activeMembers.map { member ->
            val stage = stageForDirect(member)
            onCreateBubble(
                member.displayName,
                stage,
                member.accentKey,
                CouncilMessageParser.format(member.displayName, stage, member.accentKey, "Thinking..."),
            )
        }

        // Run targeted members in parallel
        val parallelAnswers = activeMembers.mapIndexed { idx, member ->
            async {
                val msgId = bubbleIds[idx]
                val t0 = System.currentTimeMillis()
                val stage = stageForDirect(member)
                val sys = buildMemberPrompt(
                    member = member,
                    ownerName = cleanOwner,
                    reetBasePrompt = reetBaseSystemPrompt,
                    isDiscussRound1 = kind == SquadTurnKind.DISCUSS,
                )
                val memberHistory = history.map { msg ->
                    if (msg.role == "assistant") {
                        msg.copy(content = CouncilMessageParser.formatForViewerHistory(msg.content, member.displayName))
                    } else {
                        msg
                    }
                }
                var lastPush = 0L
                val reply = try {
                    val timeoutMs = if (member.backend == CouncilBackend.FREE_OPEN) 32_000L else 60_000L
                    withTimeoutOrNull(timeoutMs) {
                        callMember(
                            context = context,
                            prefs = prefs,
                            geminiKey = geminiKey,
                            groqKey = groqKey,
                            openRouterKey = openRouterKey,
                            groqModel = groqModel,
                            fastGroqFallbackForSquad = fastGroqFallbackForSquad,
                            availableGroqModels = availableGroqModels,
                            member = member,
                            systemPrompt = sys,
                            history = memberHistory,
                            memoryContext = memoryContext,
                            userPrompt = userQuestion,
                            aiPlugins = aiPlugins,
                            activeTools = activeTools,
                            onModelAutoSwitched = onModelAutoSwitched,
                            onNeedsConfirmation = { pending ->
                                onNeedsConfirmation?.invoke(pending, msgId, t0, member)
                            },
                        ) { partial ->
                            val now = System.currentTimeMillis()
                            if (now - lastPush >= 65L) {
                                lastPush = now
                                onUpdateBubble(
                                    msgId,
                                    CouncilMessageParser.format(member.displayName, stage, member.accentKey, partial),
                                )
                            }
                        }
                    } ?: "(${member.displayName} timed out — continuing with active teammates)"
                } catch (e: SquadPendingConfirmationException) {
                    throw e
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    "(Error from ${member.displayName}: ${e.message ?: "Request failed"})"
                }.let(CouncilMessageParser::stripAccidentalSpeakerPrefix).ifBlank { "(No response)" }

                val sec = (System.currentTimeMillis() - t0) / 1000.0
                onFinalizeBubble(
                    msgId,
                    CouncilMessageParser.format(member.displayName, stage, member.accentKey, reply),
                    "%.1fs • %s".format(sec, member.roleLabel),
                )
                Triple(member, msgId, reply)
            }
        }.awaitAll()

        if (kind != SquadTurnKind.DISCUSS) {
            val last = parallelAnswers.last()
            val combinedTts = parallelAnswers.joinToString("\n\n") { (m, _, txt) -> "${m.displayName}: $txt" }
            return@coroutineScope SquadTurnResult(
                finalReplyText = combinedTts,
                finalMessageId = last.second,
                activeNames = activeMembers.map { it.displayName },
                missingTargetHints = missingHints,
            )
        }

        // Round 2 (Only in DISCUSS mode): Interactive back-and-forth AI dialogue
        val summaryForDebate = parallelAnswers.joinToString("\n\n") { (m, _, txt) ->
            "### ${m.displayName} (${m.roleLabel}):\n$txt"
        }
        val debater = activeMembers.firstOrNull { it.agentId == SquadAgentId.FRIDAY } ?: activeMembers[1]
        val otherNames = activeMembers.filter { it !== debater }.joinToString(", ") { "@${it.displayName}" }
        val debateStage = "Apas Mein Baat (1/2)"
        val debateMsgId = onCreateBubble(
            debater.displayName,
            debateStage,
            debater.accentKey,
            CouncilMessageParser.format(debater.displayName, debateStage, debater.accentKey, "Prompting teammates..."),
        )
        val tDebate = System.currentTimeMillis()
        val debatePrompt = """
            Owner $cleanOwner's request:
            $userQuestion

            Round 1 Team Answers:
            $summaryForDebate

            Now talk directly with your teammates ($otherNames):
            1. Address them by name ($otherNames) and review their points.
            2. Ask a sharp follow-up question/prompt specifically for each teammate so they can reply next.
            3. Suggest what to build/finalize for $cleanOwner (concise, max ~140 words).
        """.trimIndent()

        var lastDebatePush = 0L
        val debateText = try {
            withTimeoutOrNull(30_000L) {
                callMember(
                    context = context,
                    prefs = prefs,
                    geminiKey = geminiKey,
                    groqKey = groqKey,
                    openRouterKey = openRouterKey,
                    groqModel = groqModel,
                    fastGroqFallbackForSquad = fastGroqFallbackForSquad,
                    availableGroqModels = availableGroqModels,
                    member = debater,
                    systemPrompt = AppPreferences.buildSquadIdentityPrompt(
                        agentName = debater.displayName,
                        engineLabel = debater.roleLabel,
                        nickname = cleanOwner,
                    ) + "\nYou are initiating peer discussion & sending follow-up prompts to $otherNames.",
                    history = emptyList(),
                    memoryContext = "",
                    userPrompt = debatePrompt,
                    activeTools = activeTools.filter { it.name != "ask_teammate" },
                    onModelAutoSwitched = onModelAutoSwitched,
                    onNeedsConfirmation = { pending ->
                        onNeedsConfirmation?.invoke(pending, debateMsgId, tDebate, debater)
                    },
                ) { partial ->
                    val now = System.currentTimeMillis()
                    if (now - lastDebatePush >= 55L) {
                        lastDebatePush = now
                        onUpdateBubble(
                            debateMsgId,
                            CouncilMessageParser.format(debater.displayName, debateStage, debater.accentKey, partial),
                        )
                    }
                }
            } ?: "Discussion continuing with next teammate."
        } catch (e: SquadPendingConfirmationException) {
            throw e
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            "Team discussion note: ${e.message ?: "Error"}"
        }.let(CouncilMessageParser::stripAccidentalSpeakerPrefix).ifBlank { "(No response)" }

        val debateSec = (System.currentTimeMillis() - tDebate) / 1000.0
        onFinalizeBubble(
            debateMsgId,
            CouncilMessageParser.format(debater.displayName, debateStage, debater.accentKey, debateText),
            "%.1fs • Baatcheet 1".format(debateSec),
        )

        // Round 2B: Counter-reply from Jarvis (or another teammate) answering Debater 1 & prompting Reet!
        val responder = activeMembers.firstOrNull { it !== debater && it.agentId == SquadAgentId.JARVIS }
            ?: activeMembers.firstOrNull { it !== debater }
            ?: debater
        val replyBackText = if (responder !== debater) {
            val r2Stage = "Apas Mein Baat (2/2)"
            val r2MsgId = onCreateBubble(
                responder.displayName,
                r2Stage,
                responder.accentKey,
                CouncilMessageParser.format(responder.displayName, r2Stage, responder.accentKey, "Replying to ${debater.displayName}..."),
            )
            val tR2 = System.currentTimeMillis()
            val r2Prompt = """
                Owner $cleanOwner's request: $userQuestion

                Round 1 Answers:
                $summaryForDebate

                @${debater.displayName} just said to the team:
                $debateText

                Reply directly to @${debater.displayName}'s questions/prompts AND address @Reet / @${debater.displayName} with your technical improvement or build suggestion for $cleanOwner (concise, max ~130 words).
            """.trimIndent()
            var lastR2Push = 0L
            val r2Body = try {
                withTimeoutOrNull(30_000L) {
                    callMember(
                        context = context,
                        prefs = prefs,
                        geminiKey = geminiKey,
                        groqKey = groqKey,
                        openRouterKey = openRouterKey,
                        groqModel = groqModel,
                        fastGroqFallbackForSquad = fastGroqFallbackForSquad,
                        availableGroqModels = availableGroqModels,
                        member = responder,
                        systemPrompt = AppPreferences.buildSquadIdentityPrompt(
                            agentName = responder.displayName,
                            engineLabel = responder.roleLabel,
                            nickname = cleanOwner,
                        ) + "\nReply directly to @${debater.displayName}'s questions and guide @Reet for final synthesis.",
                        history = emptyList(),
                        memoryContext = "",
                        userPrompt = r2Prompt,
                        activeTools = activeTools.filter { it.name != "ask_teammate" },
                        onModelAutoSwitched = onModelAutoSwitched,
                        onNeedsConfirmation = { pending ->
                            onNeedsConfirmation?.invoke(pending, r2MsgId, tR2, responder)
                        },
                    ) { partial ->
                        val now = System.currentTimeMillis()
                        if (now - lastR2Push >= 55L) {
                            lastR2Push = now
                            onUpdateBubble(
                                r2MsgId,
                                CouncilMessageParser.format(responder.displayName, r2Stage, responder.accentKey, partial),
                            )
                        }
                    }
                } ?: "(Skipped timeout)"
            } catch (e: SquadPendingConfirmationException) {
                throw e
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                "Reply note: ${e.message ?: "Error"}"
            }.let(CouncilMessageParser::stripAccidentalSpeakerPrefix).ifBlank { "(No response)" }
            val r2Sec = (System.currentTimeMillis() - tR2) / 1000.0
            onFinalizeBubble(
                r2MsgId,
                CouncilMessageParser.format(responder.displayName, r2Stage, responder.accentKey, r2Body),
                "%.1fs • Baatcheet 2".format(r2Sec),
            )
            r2Body
        } else {
            ""
        }

        // Round 3: Final combined verified solution for Owner Tittu
        val chair = activeMembers.firstOrNull { it.agentId == SquadAgentId.REET } ?: activeMembers.first()
        val consensusSpeaker = "Final Combined Solution"
        val consensusStage = "Verified by ${chair.displayName} for $cleanOwner"
        val consensusMsgId = onCreateBubble(
            consensusSpeaker,
            consensusStage,
            "consensus",
            CouncilMessageParser.format(consensusSpeaker, consensusStage, "consensus", "Combining best points for $cleanOwner..."),
        )
        val tCons = System.currentTimeMillis()
        val consensusPrompt = """
            Owner $cleanOwner asked:
            $userQuestion

            Round 1 Team Answers:
            $summaryForDebate

            Peer Discussion 1 (${debater.displayName}):
            $debateText

            Peer Discussion 2 (${responder.displayName}):
            $replyBackText

            Now deliver the FINAL COMBINED SOLUTION directly to $cleanOwner. If tools (like workspace files, terminal commands, or GitHub push) are needed to execute the agreed plan, use them now and present the complete verified result in $cleanOwner's language.
        """.trimIndent()

        var lastConsPush = 0L
        val finalSolution = try {
            withTimeoutOrNull(45_000L) {
                callMember(
                    context = context,
                    prefs = prefs,
                    geminiKey = geminiKey,
                    groqKey = groqKey,
                    openRouterKey = openRouterKey,
                    groqModel = groqModel,
                    fastGroqFallbackForSquad = fastGroqFallbackForSquad,
                    availableGroqModels = availableGroqModels,
                    member = chair,
                    systemPrompt = AppPreferences.buildSquadIdentityPrompt(
                        agentName = chair.displayName,
                        engineLabel = chair.roleLabel,
                        nickname = cleanOwner,
                    ) + "\nDeliver the final consensus solution directly to owner $cleanOwner.",
                    history = cleanHistory,
                    memoryContext = memoryContext,
                    userPrompt = consensusPrompt,
                    activeTools = activeTools.filter { it.name != "ask_teammate" },
                    onModelAutoSwitched = onModelAutoSwitched,
                    onNeedsConfirmation = { pending ->
                        onNeedsConfirmation?.invoke(pending, consensusMsgId, tCons, chair)
                    },
                ) { partial ->
                    val now = System.currentTimeMillis()
                    if (now - lastConsPush >= 55L) {
                        lastConsPush = now
                        onUpdateBubble(
                            consensusMsgId,
                            CouncilMessageParser.format(consensusSpeaker, consensusStage, "consensus", partial),
                        )
                    }
                }
            } ?: parallelAnswers.firstOrNull()?.third.orEmpty().ifBlank { "(Timed out)" }
        } catch (e: SquadPendingConfirmationException) {
            throw e
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            "Summary fallback: ${parallelAnswers.firstOrNull()?.third ?: e.message}"
        }.let(CouncilMessageParser::stripAccidentalSpeakerPrefix).ifBlank {
            parallelAnswers.firstOrNull()?.third.orEmpty().ifBlank { "(No response)" }
        }

        val consSec = (System.currentTimeMillis() - tCons) / 1000.0
        onFinalizeBubble(
            consensusMsgId,
            CouncilMessageParser.format(consensusSpeaker, consensusStage, "consensus", finalSolution),
            "%.1fs • Final Solution".format(consSec),
        )

        SquadTurnResult(
            finalReplyText = finalSolution,
            finalMessageId = consensusMsgId,
            activeNames = activeMembers.map { it.displayName },
            missingTargetHints = missingHints,
        )
    }

    private fun buildMemberPrompt(
        member: CouncilMember,
        ownerName: String,
        reetBasePrompt: String,
        isDiscussRound1: Boolean,
    ): String {
        val base = if (member.agentId == SquadAgentId.REET) {
            AppPreferences.buildSquadIdentityPrompt(
                agentName = member.displayName,
                engineLabel = member.roleLabel,
                nickname = ownerName,
                basePrompt = reetBasePrompt,
            )
        } else {
            AppPreferences.buildSquadIdentityPrompt(
                agentName = member.displayName,
                engineLabel = member.roleLabel,
                nickname = ownerName,
            )
        }
        return if (isDiscussRound1) {
            "$base\nGive your sharpest independent answer (concise, max ~180 words) for $ownerName so the team can discuss it next."
        } else {
            "$base\nAnswer $ownerName directly and clearly as ${member.displayName}."
        }
    }

    suspend fun callMember(
        context: Context,
        prefs: AppPreferences,
        geminiKey: String,
        groqKey: String,
        openRouterKey: String,
        groqModel: String = AppPreferences.DEFAULT_GROQ_MODEL,
        fastGroqFallbackForSquad: Boolean = true,
        availableGroqModels: List<String> = emptyList(),
        member: CouncilMember,
        systemPrompt: String,
        history: List<ChatMessage>,
        memoryContext: String,
        userPrompt: String,
        aiPlugins: List<AiPluginRecord> = emptyList(),
        activeTools: List<PluginToolSpec> = emptyList(),
        onModelAutoSwitched: ((CouncilBackend, String, String?) -> Unit)? = null,
        onNeedsConfirmation: (suspend (GeminiTurnResult.NeedsConfirmation) -> Unit)? = null,
        onPartial: suspend (String) -> Unit,
    ): String {
        val pluginCtx = if (aiPlugins.isNotEmpty()) {
            ModelPluginsExecutor.resolveForAgent(
                context = context,
                prefs = prefs,
                plugins = aiPlugins,
                agentKey = member.agentId.name,
                userText = userPrompt,
            )
        } else {
            ResolvedAgentPluginContext()
        }
        if (pluginCtx.directOutput != null) {
            onPartial(pluginCtx.directOutput)
            return pluginCtx.directOutput
        }
        val finalSystem = if (pluginCtx.systemAddendum.isNotBlank()) {
            "$systemPrompt\n\n${pluginCtx.systemAddendum}"
        } else {
            systemPrompt
        }
        val finalUserPrompt = if (pluginCtx.webhookFacts.isNotBlank()) {
            "${pluginCtx.webhookFacts}\n\nUser request:\n$userPrompt"
        } else {
            userPrompt
        }

        val freeRole = when (member.agentId) {
            SquadAgentId.JARVIS -> FreeAgentRole.JARVIS
            SquadAgentId.FRIDAY -> FreeAgentRole.FRIDAY
            else -> FreeAgentRole.REET
        }

        val callCtx = AgentCallContextElement(
            currentAgent = member.displayName,
            depth = 0,
            chain = listOf(member.displayName),
        )

        suspend fun fallbackToGroqOrFree(): String {
            if (fastGroqFallbackForSquad && groqKey.isNotBlank()) {
                try {
                    val borrowedModel = OpenAiModelCatalog.pickGroqModelForAgent(
                        availableIds = availableGroqModels,
                        preferredGroqModel = groqModel,
                        agentName = member.displayName,
                    )
                    return PollinationsFreeClient.generateGroqChat(
                        apiKey = groqKey,
                        modelName = borrowedModel,
                        systemPrompt = finalSystem,
                        history = history,
                        memoryContext = memoryContext,
                        userMessage = finalUserPrompt,
                        context = context,
                        prefs = prefs,
                        activeTools = activeTools,
                        onPartialText = onPartial,
                    ).text
                } catch (gErr: Exception) {
                    if (gErr is CancellationException) throw gErr
                }
            }
            return OpenSourceFreeClient.generateForRole(
                role = freeRole,
                systemPrompt = finalSystem,
                history = history,
                memoryContext = memoryContext,
                userMessage = finalUserPrompt,
                context = context,
                prefs = prefs,
                activeTools = activeTools,
                onPartialText = onPartial,
            ).text
        }

        return withContext(callCtx) {
            when (member.backend) {
                CouncilBackend.FREE_OPEN -> {
                    OpenSourceFreeClient.generateForRole(
                        role = freeRole,
                        systemPrompt = finalSystem,
                        history = history,
                        memoryContext = memoryContext,
                        userMessage = finalUserPrompt,
                        context = context,
                        prefs = prefs,
                        activeTools = activeTools,
                        onPartialText = onPartial,
                    ).text
                }
                CouncilBackend.GEMINI -> {
                    try {
                        val res = CloudHybridClient.generateWithPlugins(
                            context = context,
                            prefs = prefs,
                            apiKey = geminiKey,
                            modelName = member.modelId,
                            systemPrompt = finalSystem,
                            history = history,
                            memoryContext = memoryContext,
                            userMessage = finalUserPrompt,
                            attachedImage = null,
                            activeTools = activeTools,
                            enableWebSearch = false,
                            onModelAutoSwitched = { newModel ->
                                prefs.geminiModel = newModel
                                onModelAutoSwitched?.invoke(CouncilBackend.GEMINI, newModel, null)
                            },
                            onPartialText = onPartial,
                        )
                        when (res) {
                            is GeminiTurnResult.FinalText -> res.text
                            is GeminiTurnResult.NeedsConfirmation -> {
                                onNeedsConfirmation?.invoke(res)
                                throw SquadPendingConfirmationException(res)
                            }
                        }
                    } catch (e: SquadPendingConfirmationException) {
                        throw e
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        fallbackToGroqOrFree()
                    }
                }
                CouncilBackend.GROQ -> {
                    try {
                        PollinationsFreeClient.generateGroqChat(
                            apiKey = groqKey,
                            modelName = member.modelId,
                            systemPrompt = finalSystem,
                            history = history,
                            memoryContext = memoryContext,
                            userMessage = finalUserPrompt,
                            context = context,
                            prefs = prefs,
                            activeTools = activeTools,
                            onModelAutoSwitched = { newModel ->
                                if (member.agentId == SquadAgentId.FRIDAY) {
                                    prefs.groqModel = newModel
                                    onModelAutoSwitched?.invoke(CouncilBackend.GROQ, newModel, null)
                                }
                            },
                            onPartialText = onPartial,
                        ).text
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        OpenSourceFreeClient.generateForRole(
                            role = freeRole,
                            systemPrompt = finalSystem,
                            history = history,
                            memoryContext = memoryContext,
                            userMessage = finalUserPrompt,
                            context = context,
                            prefs = prefs,
                            activeTools = activeTools,
                            onPartialText = onPartial,
                        ).text
                    }
                }
                CouncilBackend.OPENROUTER -> {
                    try {
                        PollinationsFreeClient.generateOpenRouterChat(
                            apiKey = openRouterKey,
                            modelName = member.modelId,
                            systemPrompt = finalSystem,
                            history = history,
                            memoryContext = memoryContext,
                            userMessage = finalUserPrompt,
                            context = context,
                            prefs = prefs,
                            activeTools = activeTools,
                            onModelAutoSwitched = { newModel ->
                                prefs.openRouterModel = newModel
                                onModelAutoSwitched?.invoke(CouncilBackend.OPENROUTER, newModel, null)
                            },
                            onPartialText = onPartial,
                        ).text
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        fallbackToGroqOrFree()
                    }
                }
                CouncilBackend.CUSTOM -> {
                    val cfg = requireNotNull(member.customConfig) { "Custom provider configuration missing." }
                    PollinationsFreeClient.generateCustomProviderChat(
                        endpointUrl = cfg.endpointUrl,
                        apiKey = cfg.apiKey,
                        modelName = cfg.modelId,
                        providerLabel = member.displayName,
                        systemPrompt = finalSystem,
                        history = history,
                        memoryContext = memoryContext,
                        userMessage = finalUserPrompt,
                        context = context,
                        prefs = prefs,
                        activeTools = activeTools,
                        onModelAutoSwitched = { newModel ->
                            onModelAutoSwitched?.invoke(CouncilBackend.CUSTOM, newModel, cfg.id)
                        },
                        onPartialText = onPartial,
                    ).text
                }
            }
        }
    }
}

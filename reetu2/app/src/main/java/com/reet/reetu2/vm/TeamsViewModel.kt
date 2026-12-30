package com.reet.reetu2.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AiTeam
import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.TeamChatPolicy
import com.reet.reetu2.core.TeamMember
import com.reet.reetu2.core.TeamMessage
import com.reet.reetu2.data.TeamRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TeamsUiState(
    val teams: List<AiTeam> = emptyList(),
    val activeTeamId: String = "",
    /** Empty string = Team Group Chat; non-empty = 1-on-1 DM with that member. */
    val activeDmMemberId: String = "",
    val messages: List<TeamMessage> = emptyList(),
    val availableModels: List<ModelSpec> = emptyList(),
    val draft: String = "",
    val workingMemberName: String = "",
    val streamingText: String = "",
    val isSending: Boolean = false,
    val banner: String? = null,
) {
    val activeTeam: AiTeam? get() = teams.firstOrNull { it.id == activeTeamId } ?: teams.firstOrNull()
    val activeDmMember: TeamMember? get() = activeTeam?.members?.firstOrNull { it.id == activeDmMemberId }
}

/**
 * Orchestrates AntiGem-style multi-agent AI Teams and 1-on-1 Member DMs
 * using Reetu2.0's configured providers via [com.reet.reetu2.ai.ChatEngine].
 */
class TeamsViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()
    private val teamRepository = TeamRepository(application)

    private val _state = MutableStateFlow(TeamsUiState())
    val state: StateFlow<TeamsUiState> = _state.asStateFlow()

    private var activeJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val settings = app.settingsRepository.current()
            val (teams, models) = withContext(Dispatchers.IO) {
                app.providerRepository.ensureDefaults()
                teamRepository.listTeams() to app.chatEngine.availableModels(settings)
            }
            val currentTeamId = _state.value.activeTeamId
                .takeIf { id -> teams.any { it.id == id } }
                ?: teams.firstOrNull()?.id.orEmpty()
            val dmId = _state.value.activeDmMemberId
            val msgs = withContext(Dispatchers.IO) {
                if (currentTeamId.isBlank()) emptyList() else teamRepository.listMessages(currentTeamId, dmId)
            }
            _state.update {
                it.copy(
                    teams = teams,
                    activeTeamId = currentTeamId,
                    messages = msgs,
                    availableModels = models,
                )
            }
        }
    }

    fun selectTeam(teamId: String, dmMemberId: String = "") {
        activeJob?.cancel()
        viewModelScope.launch {
            val msgs = withContext(Dispatchers.IO) {
                teamRepository.listMessages(teamId, dmMemberId)
            }
            _state.update {
                it.copy(
                    activeTeamId = teamId,
                    activeDmMemberId = dmMemberId,
                    messages = msgs,
                    isSending = false,
                    workingMemberName = "",
                    streamingText = "",
                )
            }
        }
    }

    fun setDraft(text: String) {
        _state.update { it.copy(draft = text) }
    }

    fun dismissBanner() {
        _state.update { it.copy(banner = null) }
    }

    fun clearActiveMessages() {
        val teamId = _state.value.activeTeam?.id ?: return
        val dmId = _state.value.activeDmMemberId
        viewModelScope.launch {
            withContext(Dispatchers.IO) { teamRepository.clearMessages(teamId, dmId) }
            _state.update { it.copy(messages = emptyList()) }
        }
    }

    fun createTeam(name: String, description: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val handleBase = cleanName.lowercase().replace(Regex("""[^a-z0-9]+"""), "").ifBlank { "lead" }
        val team = AiTeam(
            id = TeamRepository.newId("team"),
            name = cleanName,
            description = description.trim().ifBlank { "Custom multi-agent AI squad" },
            members = listOf(
                TeamMember(
                    id = TeamRepository.newId("m"),
                    name = "$cleanName Lead",
                    handle = handleBase,
                    role = "Coordinator & Strategist",
                    emoji = "✨",
                    modelKey = _state.value.availableModels.firstOrNull()?.key ?: ModelCatalog.DEFAULT_GROQ_MODEL_KEY,
                ),
                TeamMember(
                    id = TeamRepository.newId("m"),
                    name = "Specialist",
                    handle = "specialist",
                    role = "Technical Problem Solver",
                    emoji = "🛠",
                    modelKey = ModelCatalog.DEFAULT_OPENROUTER_MODEL_KEY,
                ),
            ),
        )
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { teamRepository.upsertTeam(team) }
            _state.update {
                it.copy(
                    teams = updated,
                    activeTeamId = team.id,
                    activeDmMemberId = "",
                    messages = emptyList(),
                )
            }
        }
    }

    fun upsertMember(teamId: String, member: TeamMember) {
        val team = _state.value.teams.firstOrNull { it.id == teamId } ?: return
        val nextMembers = team.members.toMutableList()
        val idx = nextMembers.indexOfFirst { it.id == member.id }
        if (idx >= 0) nextMembers[idx] = member else nextMembers.add(member)
        val updatedTeam = team.copy(members = nextMembers)
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { teamRepository.upsertTeam(updatedTeam) }
            _state.update { it.copy(teams = updated) }
        }
    }

    fun removeMember(teamId: String, memberId: String) {
        val team = _state.value.teams.firstOrNull { it.id == teamId } ?: return
        if (team.members.size <= 1) {
            _state.update { it.copy(banner = "Team me kam se kam 1 member zaroori hai.") }
            return
        }
        val updatedTeam = team.copy(members = team.members.filterNot { it.id == memberId })
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { teamRepository.upsertTeam(updatedTeam) }
            val nextDm = if (_state.value.activeDmMemberId == memberId) "" else _state.value.activeDmMemberId
            val msgs = withContext(Dispatchers.IO) { teamRepository.listMessages(teamId, nextDm) }
            _state.update { it.copy(teams = updated, activeDmMemberId = nextDm, messages = msgs) }
        }
    }

    fun deleteTeam(teamId: String) {
        viewModelScope.launch {
            val remaining = withContext(Dispatchers.IO) { teamRepository.deleteTeam(teamId) }
            val nextId = remaining.firstOrNull()?.id.orEmpty()
            val msgs = withContext(Dispatchers.IO) {
                if (nextId.isBlank()) emptyList() else teamRepository.listMessages(nextId, "")
            }
            _state.update {
                it.copy(
                    teams = remaining,
                    activeTeamId = nextId,
                    activeDmMemberId = "",
                    messages = msgs,
                )
            }
        }
    }

    fun send(explicitPrompt: String? = null) {
        val snap = _state.value
        if (snap.isSending) return
        val team = snap.activeTeam ?: return
        val prompt = (explicitPrompt ?: snap.draft).trim()
        if (prompt.isEmpty()) return

        val dmId = snap.activeDmMemberId
        val targets = TeamChatPolicy.targetMembersForPrompt(team, prompt, dmMemberId = dmId)
        if (targets.isEmpty()) return

        val userMsg = TeamMessage(
            id = TeamRepository.newId("msg"),
            teamId = team.id,
            dmMemberId = dmId,
            senderId = "user",
            senderName = "You",
            senderEmoji = "🧑",
            isUser = true,
            text = prompt,
        )

        activeJob = viewModelScope.launch {
            val initialMsgs = withContext(Dispatchers.IO) { teamRepository.appendMessage(userMsg) }
            _state.update {
                it.copy(
                    messages = initialMsgs,
                    draft = if (explicitPrompt == null) "" else it.draft,
                    isSending = true,
                    banner = null,
                    streamingText = "",
                )
            }

            try {
                val baseSettings = app.settingsRepository.current()
                val usableModels = withContext(Dispatchers.IO) { app.chatEngine.availableModels(baseSettings) }
                val memories = withContext(Dispatchers.IO) { app.memoryRepository.list().take(12) }

                for (member in targets) {
                    _state.update {
                        it.copy(
                            workingMemberName = "${member.emoji} ${member.name}",
                            streamingText = "",
                        )
                    }
                    val effectiveModelKey = member.modelKey
                        .takeIf { key -> usableModels.any { it.key == key } }
                        ?: baseSettings.activeModelKey
                    val memberSettings = baseSettings.copy(
                        activeModelKey = effectiveModelKey,
                        allowAiPhoneActions = false,
                        webSearchEnabled = false,
                        customInstructions = TeamChatPolicy.buildMemberSystemPrompt(
                            team = team,
                            member = member,
                            isDm = dmId.isNotBlank(),
                        ),
                    )
                    val recentHistory = _state.value.messages.takeLast(14).map { msg ->
                        if (msg.isUser) {
                            ChatTurn("user", msg.text)
                        } else {
                            ChatTurn("assistant", "[${msg.senderName} (@${msg.senderId})]: ${msg.text}")
                        }
                    }

                    val liveBuf = StringBuilder()
                    val result = app.chatEngine.reply(
                        turns = recentHistory,
                        assistant = null,
                        settings = memberSettings,
                        memories = memories,
                        isVoiceTurn = false,
                        onDelta = { delta ->
                            liveBuf.append(delta)
                            _state.update { it.copy(streamingText = liveBuf.toString()) }
                        },
                    )
                    val replyMsg = TeamMessage(
                        id = TeamRepository.newId("msg"),
                        teamId = team.id,
                        dmMemberId = dmId,
                        senderId = member.handle,
                        senderName = member.name,
                        senderEmoji = member.emoji,
                        isUser = false,
                        text = if (result.ok) result.text else result.error.ifBlank { "Reply failed." },
                        modelLabel = result.modelLabel,
                        isError = !result.ok,
                        tokensIn = result.usage.input,
                        tokensOut = result.usage.output,
                        tokensReasoning = result.usage.reasoning,
                    )
                    val updatedMsgs = withContext(Dispatchers.IO) { teamRepository.appendMessage(replyMsg) }
                    _state.update {
                        it.copy(
                            messages = updatedMsgs,
                            streamingText = "",
                        )
                    }
                }
            } finally {
                _state.update {
                    it.copy(
                        isSending = false,
                        workingMemberName = "",
                        streamingText = "",
                    )
                }
            }
        }
    }

    fun stop() {
        activeJob?.cancel()
        activeJob = null
        _state.update {
            it.copy(isSending = false, workingMemberName = "", streamingText = "")
        }
    }
}

package com.reet.reetu2.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.ai.ModelCatalog
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AgentMode
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.GirlfriendPersonality
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.ResponseStyle
import com.reet.reetu2.ui.components.LongPressAdvancedCard
import com.reet.reetu2.ui.components.QuickChip
import com.reet.reetu2.ui.components.SaveTick
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingRow
import com.reet.reetu2.ui.components.SettingToggleRow
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.StatusPill
import com.reet.reetu2.ui.components.StatusTone
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.SettingsUiState
import com.reet.reetu2.voice.GeminiVoiceCatalog
import kotlin.math.roundToInt

private val replyLanguageOptions = listOf(
    "auto" to "Automatic (match command)",
    "Hinglish" to "Hinglish",
    "Hindi" to "हिन्दी (Hindi)",
    "Gujarati" to "ગુજરાતી (Gujarati)",
    "English" to "English",
    "Marathi" to "मराठी (Marathi)",
    "Tamil" to "தமிழ் (Tamil)",
    "Bengali" to "বাংলা (Bengali)",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonaAgentScreen(
    state: SettingsUiState,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onOpenVoice: () -> Unit = {},
    onBack: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val settings = state.settings
    val activeAgent = AgentConfigPolicy.activeAgent(settings)
    var editingAgent by rememberSaveable { mutableStateOf(activeAgent) }
    val editedProfile = remember(settings, editingAgent) {
        AgentConfigPolicy.profileFor(settings, editingAgent)
    }
    val usableModels = remember(state.providers, settings) { state.usableModels() }
    var instructions by rememberSaveable(editingAgent, editedProfile.customInstructions) {
        mutableStateOf(editedProfile.customInstructions)
    }
    var petNameDraft by remember(settings.petNameForUser) { mutableStateOf(settings.petNameForUser) }
    var sliderSteps by rememberSaveable(settings.phoneAgentMaxSteps) {
        mutableFloatStateOf(settings.phoneAgentMaxSteps.toFloat().coerceIn(2f, 10f))
    }
    var savedTick by remember { mutableStateOf(false) }

    LaunchedEffect(savedTick) {
        if (savedTick) {
            kotlinx.coroutines.delay(1400L)
            savedTick = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReetuColors.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ReetuSpacing.maxContentWidth),
        ) {
            TopBar(title = "REET & JARVIS Agents", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
            ) {
                SectionHeader("Select & activate AI personality")
                SettingsGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(ReetuSpacing.md),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AgentId.entries.forEach { agent ->
                            val isActive = activeAgent == agent
                            val isEditing = editingAgent == agent
                            Surface(
                                onClick = { editingAgent = agent },
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                color = if (isEditing) ReetuColors.accentSoft else ReetuColors.surface2,
                                border = BorderStroke(
                                    1.dp,
                                    if (isEditing) ReetuColors.accent else ReetuColors.hairline,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = agent.displayName,
                                            style = type.label,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isEditing) ReetuColors.accent else ReetuColors.textPrimary,
                                        )
                                        if (isActive) {
                                            StatusPill("Active", tone = StatusTone.SUCCESS)
                                        }
                                    }
                                    Text(
                                        text = if (agent == AgentId.REET) {
                                            "Pink · Female · Companion"
                                        } else {
                                            "Emerald & Cyan · Male · Tactical"
                                        },
                                        style = type.meta,
                                        color = ReetuColors.textSecondary,
                                    )
                                    if (!isActive) {
                                        TextButton(
                                            onClick = {
                                                editingAgent = agent
                                                onUpdate { AgentConfigPolicy.switchAgent(it, agent) }
                                            },
                                        ) {
                                            Text("Activate on HUD", style = type.meta, color = ReetuColors.accent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SectionHeader("${editingAgent.displayName} · Agent Mode")
                SettingsGroup {
                    AgentMode.entries.forEachIndexed { idx, mode ->
                        if (idx > 0) HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        SettingRow(
                            title = mode.label,
                            subtitle = mode.directive,
                            onClick = {
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p -> p.copy(mode = mode) }
                                }
                            },
                            trailing = {
                                if (editedProfile.mode == mode) {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = ReetuColors.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                        )
                    }
                }

                if (editingAgent == AgentId.REET) {
                    SectionHeader("REET AI · Companion tone & mood")
                    SettingsGroup {
                        ReetuStyle.entries.forEachIndexed { idx, style ->
                            if (idx > 0) HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                            val title = when (style) {
                                ReetuStyle.WARM -> "Warm Reet"
                                ReetuStyle.JARVIS -> "Crisp Tactical"
                                ReetuStyle.GIRLFRIEND -> "Caring Companion"
                            }
                            val subtitle = when (style) {
                                ReetuStyle.WARM -> "Warm, expressive, intelligent everyday companion."
                                ReetuStyle.JARVIS -> "Concise, structured, precision-first."
                                ReetuStyle.GIRLFRIEND -> "Affectionate, supportive companion style."
                            }
                            SettingRow(
                                title = title,
                                subtitle = subtitle,
                                onClick = { onUpdate { it.copy(reetuStyle = style) } },
                                trailing = {
                                    if (settings.reetuStyle == style) {
                                        Icon(
                                            Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            tint = ReetuColors.accent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                },
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        Column(
                            modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("Personality Mood", style = type.bodySmall, color = ReetuColors.textSecondary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                GirlfriendPersonality.entries.forEach { mood ->
                                    QuickChip(
                                        label = mood.label,
                                        selected = settings.girlfriendPersonality == mood,
                                        onClick = {
                                            onUpdate { it.copy(girlfriendPersonality = mood) }
                                        },
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = petNameDraft,
                                onValueChange = { v ->
                                    petNameDraft = v
                                    onUpdate { it.copy(petNameForUser = v) }
                                },
                                label = { Text("What Reet calls me") },
                                placeholder = { Text("Babyyy") },
                                singleLine = true,
                                textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = reetuTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                SectionHeader("${editingAgent.displayName} · Model, Voice & Reply")
                SettingsGroup {
                    if (usableModels.isNotEmpty()) {
                        val activeModel = ModelCatalog.resolveActive(usableModels, editedProfile.modelKey)
                        val fallbackModel = ModelCatalog.resolveActive(usableModels, editedProfile.fallbackModelKey)
                        Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md)) {
                            ReetuSelectionRow(
                                label = "Primary model",
                                value = activeModel?.let { "${it.label} · ${it.providerLabel}" } ?: "Auto",
                                selectedCode = activeModel?.key,
                                options = usableModels.map { it.key to "${it.label} · ${it.providerLabel}" },
                                onSelect = { key ->
                                    onUpdate {
                                        AgentConfigPolicy.updateProfile(it, editingAgent) { p -> p.copy(modelKey = key) }
                                    }
                                },
                            )
                            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                            ReetuSelectionRow(
                                label = "Fallback model",
                                value = if (editedProfile.fallbackModelKey.isBlank()) "Auto failover" else fallbackModel?.label ?: "Auto",
                                selectedCode = editedProfile.fallbackModelKey,
                                options = listOf("" to "Auto failover") + usableModels.map { it.key to "${it.label} · ${it.providerLabel}" },
                                onSelect = { key ->
                                    onUpdate {
                                        AgentConfigPolicy.updateProfile(it, editingAgent) { p -> p.copy(fallbackModelKey = key) }
                                    }
                                },
                            )
                            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        }
                    }
                    val enforcedVoice = GeminiVoiceCatalog.enforceVoiceForAgent(editingAgent, editedProfile.geminiVoiceName)
                    SettingRow(
                        title = if (editingAgent == AgentId.REET) "Female Live & TTS voice" else "Male Live & TTS voice",
                        subtitle = GeminiVoiceCatalog.voiceLabel(editingAgent, enforcedVoice.name),
                        value = enforcedVoice.name,
                        icon = Icons.Outlined.RecordVoiceOver,
                        showChevron = true,
                        onClick = onOpenVoice,
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md)) {
                        val langLabel = replyLanguageOptions.firstOrNull { it.first == editedProfile.language }?.second
                            ?: "Automatic"
                        ReetuSelectionRow(
                            label = "Reply language",
                            value = langLabel,
                            selectedCode = editedProfile.language,
                            options = replyLanguageOptions,
                            onSelect = { code ->
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p -> p.copy(language = code) }
                                }
                            },
                        )
                    }
                    ResponseStyle.entries.forEach { style ->
                        HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        SettingRow(
                            title = style.label,
                            subtitle = style.instruction,
                            onClick = {
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p -> p.copy(responseStyle = style) }
                                }
                            },
                            trailing = {
                                if (editedProfile.responseStyle == style) {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = ReetuColors.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                        )
                    }
                }

                SectionHeader("${editingAgent.displayName} · System instructions")
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = instructions,
                            onValueChange = { instructions = it },
                            label = { Text("${editingAgent.displayName} custom instructions") },
                            placeholder = { Text("Independent instructions and formatting rules for ${editingAgent.displayName}.") },
                            minLines = 3,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = {
                                    onUpdate {
                                        AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                            p.copy(customInstructions = instructions.trim())
                                        }
                                    }
                                    savedTick = true
                                },
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ReetuColors.accent,
                                    contentColor = ReetuColors.accentInk,
                                ),
                                modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
                            ) {
                                Text("Save for ${editingAgent.displayName}", style = type.label, color = ReetuColors.accentInk)
                            }
                            Spacer(Modifier.width(10.dp))
                            SaveTick(visible = savedTick)
                        }
                    }
                }

                SectionHeader("${editingAgent.displayName} · Tool capabilities")
                SettingsGroup {
                    val perms = editedProfile.permissions
                    SettingToggleRow(
                        title = "Phone control",
                        subtitle = "Allow ${editingAgent.displayName} to open apps and adjust device settings",
                        checked = perms.phoneControlEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate {
                                AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                    p.copy(permissions = p.permissions.copy(phoneControlEnabled = enabled))
                                }
                            }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "AI model tool bridge",
                        subtitle = "Expose allowed device tools to ${editingAgent.displayName}'s model",
                        checked = perms.aiPhoneActionsEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate {
                                AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                    p.copy(permissions = p.permissions.copy(aiPhoneActionsEnabled = enabled))
                                }
                            }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Multi-step automation",
                        subtitle = "Chain multi-step screen observations and actions",
                        checked = perms.multiStepAutomationEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate {
                                AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                    p.copy(permissions = p.permissions.copy(multiStepAutomationEnabled = enabled))
                                }
                            }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Live Screen Vision",
                        subtitle = "Share active MediaProjection screen frame with ${editingAgent.displayName}",
                        checked = perms.screenVisionEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate {
                                AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                    p.copy(permissions = p.permissions.copy(screenVisionEnabled = enabled))
                                }
                            }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Web search tool",
                        subtitle = "Use configured search API when available",
                        checked = perms.webSearchEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate {
                                AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                    p.copy(permissions = p.permissions.copy(webSearchEnabled = enabled))
                                }
                            }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Conversation memory",
                        subtitle = "Remember and recall personal facts",
                        checked = perms.memoryEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate {
                                AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                    p.copy(permissions = p.permissions.copy(memoryEnabled = enabled))
                                }
                            }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Notifications & Gmail context",
                        subtitle = "Permit notification/email awareness for this agent",
                        checked = perms.notificationsAndEmailEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate {
                                AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                    p.copy(permissions = p.permissions.copy(notificationsAndEmailEnabled = enabled))
                                }
                            }
                        },
                    )
                }

                LongPressAdvancedCard(
                    title = "Advanced automation tuning",
                    subtitle = "Direct fast-path, barge-in, YouTube direct play & max steps · Long-press",
                    icon = Icons.Outlined.Tune,
                ) {
                    SettingToggleRow(
                        title = "Direct fast-path execution",
                        subtitle = "Run unambiguous device commands immediately without an LLM round-trip",
                        checked = settings.autoExecuteActions,
                        onCheckedChange = { enabled -> onUpdate { it.copy(autoExecuteActions = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Voice barge-in interrupt",
                        subtitle = "Tap the orb while speaking to immediately listen again",
                        checked = settings.voiceBargeInEnabled,
                        onCheckedChange = { enabled -> onUpdate { it.copy(voiceBargeInEnabled = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "YouTube direct play",
                        subtitle = "Open top result automatically when playing YouTube",
                        checked = settings.youtubeAutoPlay,
                        onCheckedChange = { enabled -> onUpdate { it.copy(youtubeAutoPlay = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Max agent steps", style = type.body, color = ReetuColors.textPrimary)
                            Text(
                                "${sliderSteps.roundToInt()}",
                                style = type.mono,
                                color = ReetuColors.accent,
                            )
                        }
                        Slider(
                            value = sliderSteps,
                            onValueChange = { v -> sliderSteps = v },
                            onValueChangeFinished = {
                                val next = sliderSteps.roundToInt().coerceIn(1, 12)
                                if (next != settings.phoneAgentMaxSteps) {
                                    onUpdate { it.copy(phoneAgentMaxSteps = next) }
                                }
                            },
                            valueRange = 2f..10f,
                            steps = 7,
                            colors = SliderDefaults.colors(
                                thumbColor = ReetuColors.accent,
                                activeTrackColor = ReetuColors.accent,
                                inactiveTrackColor = ReetuColors.surface3,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }
}

package com.reet.reetu2.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.core.ResponseStyle
import com.reet.reetu2.ui.components.SaveTick
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SettingRow
import com.reet.reetu2.ui.components.SettingToggleRow
import com.reet.reetu2.ui.components.SettingsGroup
import com.reet.reetu2.ui.components.TopBar
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.vm.SettingsUiState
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

@Composable
fun PersonaAgentScreen(
    state: SettingsUiState,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onOpenMemory: () -> Unit,
    onOpenPermissions: () -> Unit,
    onBack: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val settings = state.settings
    var name by rememberSaveable(settings.userName) { mutableStateOf(settings.userName) }
    var instructions by rememberSaveable(settings.customInstructions) { mutableStateOf(settings.customInstructions) }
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
            TopBar(title = "Persona & agent", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
            ) {
                SectionHeader("Assistant persona")
                SettingsGroup {
                    ReetuStyle.entries.forEachIndexed { idx, style ->
                        if (idx > 0) HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        val title = when (style) {
                            ReetuStyle.WARM -> "Warm Reetu"
                            ReetuStyle.JARVIS -> "Crisp Jarvis"
                            ReetuStyle.GIRLFRIEND -> "Cute Girlfriend (Default)"
                        }
                        val subtitle = when (style) {
                            ReetuStyle.WARM -> "Calm, warm, efficient everyday assistant."
                            ReetuStyle.JARVIS -> "Terse, technical, precision-first assistant."
                            ReetuStyle.GIRLFRIEND -> "Sweet, caring girlfriend companion."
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
                }

                SectionHeader("Reply style & language")
                SettingsGroup {
                    ResponseStyle.entries.forEachIndexed { idx, style ->
                        if (idx > 0) HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        SettingRow(
                            title = style.label,
                            subtitle = style.instruction,
                            onClick = { onUpdate { it.copy(responseStyle = style) } },
                            trailing = {
                                if (settings.responseStyle == style) {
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
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md)) {
                        val langLabel = replyLanguageOptions.firstOrNull { it.first == settings.language }?.second
                            ?: "Automatic"
                        ReetuSelectionRow(
                            label = "Reply language",
                            value = langLabel,
                            options = replyLanguageOptions,
                            onSelect = { code -> onUpdate { it.copy(language = code) } },
                        )
                    }
                }

                SectionHeader("Profile & custom instructions")
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Your name") },
                            singleLine = true,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = instructions,
                            onValueChange = { instructions = it },
                            label = { Text("Standing instructions") },
                            placeholder = { Text("How Reetu should respond or format outputs.") },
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
                                        it.copy(
                                            userName = name.trim(),
                                            customInstructions = instructions.trim(),
                                        )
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
                                Text("Save profile", style = type.label, color = ReetuColors.accentInk)
                            }
                            Spacer(Modifier.width(10.dp))
                            SaveTick(visible = savedTick)
                        }
                    }
                }

                SectionHeader("Phone control & agent")
                SettingsGroup {
                    SettingToggleRow(
                        title = "Phone control",
                        subtitle = "Allow voice & AI tool calls to control apps and device settings",
                        checked = settings.phoneControlEnabled,
                        onCheckedChange = { enabled -> onUpdate { it.copy(phoneControlEnabled = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Direct fast-path execution",
                        subtitle = "Run unambiguous device commands immediately without an LLM round-trip",
                        checked = settings.autoExecuteActions,
                        onCheckedChange = { enabled -> onUpdate { it.copy(autoExecuteActions = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "AI model tool bridge",
                        subtitle = "Expose device tools to the active LLM",
                        checked = settings.allowAiPhoneActions,
                        onCheckedChange = { enabled -> onUpdate { it.copy(allowAiPhoneActions = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Multi-step screen agent",
                        subtitle = "Re-read screen and chain actions across steps",
                        checked = settings.multiStepAgent,
                        onCheckedChange = { enabled -> onUpdate { it.copy(multiStepAgent = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Live Screen Vision context",
                        subtitle = "Attach active MediaProjection screen frame when replying",
                        checked = settings.screenVisionContextEnabled,
                        onCheckedChange = { enabled -> onUpdate { it.copy(screenVisionContextEnabled = enabled) } },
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
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Device access & permissions",
                        subtitle = "Accessibility, overlay, system settings, DND",
                        showChevron = true,
                        onClick = onOpenPermissions,
                    )
                }

                SectionHeader("Memory")
                SettingsGroup {
                    SettingToggleRow(
                        title = "Memory auto-save",
                        subtitle = "Save user preferences and 'yaad rakho' facts locally",
                        checked = settings.autoSaveMemories,
                        onCheckedChange = { enabled -> onUpdate { it.copy(autoSaveMemories = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingRow(
                        title = "Manage saved memories",
                        value = "${state.memories.size} facts",
                        showChevron = true,
                        onClick = onOpenMemory,
                    )
                }

                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }
}

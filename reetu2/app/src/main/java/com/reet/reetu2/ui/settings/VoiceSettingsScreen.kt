package com.reet.reetu2.ui.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.reet.reetu2.agent.AgentConfigPolicy
import com.reet.reetu2.core.AgentId
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.TranscriptionProviderType
import com.reet.reetu2.core.VoiceEngineMode
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.LongPressAdvancedCard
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
import com.reet.reetu2.vm.SettingsViewModel
import com.reet.reetu2.voice.GeminiVoiceCatalog
import com.reet.reetu2.voice.TtsPlayer
import com.reet.reetu2.voice.VoxCpmVoiceCatalog
import java.util.Locale
import kotlin.math.roundToInt

private val speechLanguages = GeminiVoiceCatalog.SUPPORTED_SPEECH_LANGUAGES.map { it.speechTag to it.displayName }

@Composable
fun VoiceSettingsScreen(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val type = LocalReetuTypography.current
    val settings = state.settings
    val activeAgent = AgentConfigPolicy.activeAgent(settings)
    var editingAgent by rememberSaveable { mutableStateOf(activeAgent) }
    val editedProfile = remember(settings, editingAgent) {
        AgentConfigPolicy.profileFor(settings, editingAgent)
    }
    val tts = remember { TtsPlayer(context) }

    // Typed key inputs are secrets: keep them in plain remember, not saved instance state.
    var speaking by remember { mutableStateOf(false) }
    var transcriptionKey by remember { mutableStateOf("") }
    var voxcpmTokenInput by remember { mutableStateOf("") }
    var wakeWordInput by remember { mutableStateOf(settings.customWakeWord) }
    LaunchedEffect(settings.customWakeWord) {
        if (wakeWordInput != settings.customWakeWord) {
            wakeWordInput = settings.customWakeWord
        }
    }

    // Keystore reads run off Main thread.
    val geminiKeyMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.geminiKeyMasked()
    }
    val transcriptionMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.transcriptionKeyMasked()
    }
    val voxcpmTokenMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.voxcpmTokenMasked()
    }

    DisposableEffect(Unit) {
        tts.onSpeakingChanged = { speaking = it }
        tts.onError = { err -> viewModel.notify(err) }
        onDispose { tts.shutdown() }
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
            TopBar(title = "Voice & Gemini Live", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ReetuSpacing.screenMarginList, vertical = ReetuSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ReetuSpacing.sm),
            ) {
                state.message?.let { msg ->
                    InlineBanner(
                        message = msg,
                        tone = StatusTone.ACCENT,
                        onDismiss = viewModel::dismissMessage,
                    )
                }

                SectionHeader("Voice profile")
                SettingsGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(ReetuSpacing.md),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AgentId.entries.forEach { agent ->
                            val selected = editingAgent == agent
                            Surface(
                                onClick = { editingAgent = agent },
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                color = if (selected) ReetuColors.accentSoft else ReetuColors.surface2,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ReetuColors.accent else ReetuColors.hairline,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(
                                        text = "${agent.displayName} Voice",
                                        style = type.label,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) ReetuColors.accent else ReetuColors.textPrimary,
                                    )
                                    Text(
                                        text = if (agent == AgentId.REET) "Female natural voices" else "Male deep voices",
                                        style = type.meta,
                                        color = ReetuColors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }

                SectionHeader("${editingAgent.displayName} · Gemini Live & Neural Speech")
                SettingsGroup {
                    SettingRow(
                        title = "Active voice engine",
                        subtitle = if (settings.voiceEngine == VoiceEngineMode.GEMINI_LIVE) {
                            "Gemini Live + 3.8 Flash TTS · 24 kHz native neural audio"
                        } else {
                            "Custom OpenBMB VoxCPM2 GPU Server · 48 kHz streaming PCM"
                        },
                        trailing = {
                            StatusPill(
                                text = when {
                                    settings.voiceEngine == VoiceEngineMode.VOXCPM2 -> "VoxCPM2"
                                    geminiKeyMasked?.isNotBlank() == true -> "Gemini Ready"
                                    else -> "Needs Gemini Key"
                                },
                                tone = when {
                                    settings.voiceEngine == VoiceEngineMode.VOXCPM2 -> StatusTone.ACCENT
                                    geminiKeyMasked?.isNotBlank() == true -> StatusTone.SUCCESS
                                    else -> StatusTone.WARNING
                                },
                            )
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Voice replies",
                        subtitle = "Speak AI replies aloud automatically",
                        checked = settings.voiceEnabled,
                        onCheckedChange = { enabled -> onUpdate { it.copy(voiceEnabled = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Gemini Live 2-way voice call",
                        subtitle = "Tap mic orb for real-time BidiGenerateContent streaming with barge-in",
                        checked = settings.geminiLiveDuplexEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate {
                                it.copy(
                                    geminiLiveDuplexEnabled = enabled,
                                    voiceEngine = if (enabled) VoiceEngineMode.GEMINI_LIVE else it.voiceEngine,
                                )
                            }
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md)) {
                        val selectedLiveModel = GeminiVoiceCatalog.liveModelSpec(settings.geminiLiveModel)
                        ReetuSelectionRow(
                            label = "Gemini Live model",
                            value = selectedLiveModel.displayName,
                            options = GeminiVoiceCatalog.liveModelOptions(),
                            onSelect = { modelId ->
                                onUpdate { it.copy(geminiLiveModel = modelId) }
                            },
                        )
                        HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        val enforcedVoice = GeminiVoiceCatalog.enforceVoiceForAgent(editingAgent, editedProfile.geminiVoiceName)
                        ReetuSelectionRow(
                            label = if (editingAgent == AgentId.JARVIS) "Male Gemini voice" else "Female Gemini voice",
                            value = "${enforcedVoice.name} · ${enforcedVoice.description}",
                            options = GeminiVoiceCatalog.voiceOptionsFor(editingAgent),
                            onSelect = { picked ->
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(
                                            geminiVoiceName = GeminiVoiceCatalog.enforceVoiceForAgent(
                                                editingAgent,
                                                picked,
                                            ).name,
                                        )
                                    }
                                }
                            },
                        )
                        HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        val selectedTtsModel = GeminiVoiceCatalog.ttsModelSpec(settings.geminiTtsModel)
                        ReetuSelectionRow(
                            label = "Gemini TTS model (chat replies)",
                            value = selectedTtsModel.displayName,
                            options = GeminiVoiceCatalog.ttsModelOptions(),
                            onSelect = { modelId ->
                                onUpdate { it.copy(geminiTtsModel = modelId) }
                            },
                        )
                        HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        val langLabel = speechLanguages.firstOrNull { it.first == editedProfile.speechLanguage }?.second
                            ?: editedProfile.speechLanguage
                        ReetuSelectionRow(
                            label = "Speech language",
                            value = langLabel,
                            options = speechLanguages,
                            onSelect = { code ->
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(speechLanguage = code)
                                    }
                                }
                            },
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Speak voice command outcomes",
                        subtitle = "Read short outcomes aloud after voice actions",
                        checked = settings.speakInlineVoiceReplies,
                        onCheckedChange = { enabled -> onUpdate { it.copy(speakInlineVoiceReplies = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Auto-play typed chat replies",
                        subtitle = "Speak every chat response automatically",
                        checked = settings.autoPlayResponses,
                        onCheckedChange = { enabled -> onUpdate { it.copy(autoPlayResponses = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(
                        modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    if (!settings.voiceEnabled) {
                                        viewModel.notify("Turn Voice replies ON above to test voice.")
                                    } else {
                                        val sample = if (editingAgent == AgentId.JARVIS) {
                                            if (editedProfile.speechLanguage.startsWith("hi", ignoreCase = true)) {
                                                "Namaste Sir, Jarvis online hai. Sab systems active aur ready hain."
                                            } else {
                                                "Jarvis online. Tactical subsystems nominal and awaiting instructions."
                                            }
                                        } else {
                                            "Namaste, main Reet hoon. Aaj main aapki kya madad kar sakti hoon?"
                                        }
                                        viewModel.testVoice(tts, sample, agentOverride = editingAgent)
                                    }
                                },
                            ) {
                                Text("Test ${editingAgent.displayName} voice", color = ReetuColors.accent)
                            }
                            Button(
                                onClick = { viewModel.testGeminiLiveConnection(agentOverride = editingAgent) },
                                enabled = !state.geminiLiveTesting,
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ReetuColors.accent,
                                    contentColor = ReetuColors.accentInk,
                                ),
                            ) {
                                if (state.geminiLiveTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = ReetuColors.accentInk,
                                    )
                                } else {
                                    Text("Test Live WS", style = type.label, color = ReetuColors.accentInk)
                                }
                            }
                            if (speaking) {
                                TextButton(onClick = { tts.pauseOrStop() }) {
                                    Text("Stop", color = ReetuColors.danger)
                                }
                            }
                        }
                        state.geminiLiveTestResult?.let { result ->
                            StatusPill(
                                text = result,
                                tone = if (state.geminiLiveTestOk) StatusTone.SUCCESS else StatusTone.DANGER,
                            )
                        }
                    }
                }

                // Hidden power-user options kept cleanly behind deliberate long-press
                SectionHeader("Advanced & custom server")
                LongPressAdvancedCard(
                    title = "Advanced voice, wake word & VoxCPM2 server",
                    subtitle = "Engine override, speed/pitch, wake word, Whisper STT & VoxCPM2 URL · Long-press",
                    icon = Icons.Outlined.Tune,
                ) {
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md)) {
                        ReetuSelectionRow(
                            label = "Voice engine mode",
                            value = settings.voiceEngine.label,
                            options = VoiceEngineMode.entries.map { it.name to it.label },
                            onSelect = { name ->
                                val picked = VoiceEngineMode.valueOf(name)
                                onUpdate { it.copy(voiceEngine = picked) }
                            },
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Speaking speed", style = type.body, color = ReetuColors.textPrimary)
                            Text(
                                "${String.format(Locale.US, "%.2f", editedProfile.voiceSpeed)}×",
                                style = type.mono,
                                color = ReetuColors.accent,
                            )
                        }
                        Slider(
                            value = editedProfile.voiceSpeed,
                            onValueChange = { value ->
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(voiceSpeed = value)
                                    }
                                }
                            },
                            valueRange = 0.6f..1.6f,
                            colors = SliderDefaults.colors(
                                thumbColor = ReetuColors.accent,
                                activeTrackColor = ReetuColors.accent,
                                inactiveTrackColor = ReetuColors.surface3,
                            ),
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Voice pitch", style = type.body, color = ReetuColors.textPrimary)
                            Text(
                                "${String.format(Locale.US, "%.2f", editedProfile.voicePitch)}×",
                                style = type.mono,
                                color = ReetuColors.accent,
                            )
                        }
                        Slider(
                            value = editedProfile.voicePitch,
                            onValueChange = { value ->
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(voicePitch = value)
                                    }
                                }
                            },
                            valueRange = 0.6f..1.6f,
                            colors = SliderDefaults.colors(
                                thumbColor = ReetuColors.accent,
                                activeTrackColor = ReetuColors.accent,
                                inactiveTrackColor = ReetuColors.surface3,
                            ),
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Wake word",
                        subtitle = "Listen for \"${settings.customWakeWord.trim().ifBlank { "Reet" }}\" in classic STT mode",
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { enabled -> onUpdate { it.copy(wakeWordEnabled = enabled) } },
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = wakeWordInput,
                            onValueChange = { value ->
                                wakeWordInput = value
                                onUpdate { it.copy(customWakeWord = value) }
                            },
                            label = { Text("Custom wake word") },
                            placeholder = { Text("Reet") },
                            enabled = settings.wakeWordEnabled,
                            singleLine = true,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "OpenBMB VoxCPM2 Server (Optional Self-Hosted)",
                            style = type.label,
                            fontWeight = FontWeight.SemiBold,
                            color = ReetuColors.textPrimary,
                        )
                        val selectedVoxVoice = VoxCpmVoiceCatalog.enforceVoiceForAgent(editingAgent, editedProfile.voxcpmVoiceId)
                        ReetuSelectionRow(
                            label = "VoxCPM2 voice preset",
                            value = VoxCpmVoiceCatalog.voiceLabel(editingAgent, editedProfile.voxcpmVoiceId),
                            options = VoxCpmVoiceCatalog.voiceOptionsFor(editingAgent),
                            onSelect = { picked ->
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(voxcpmVoiceId = VoxCpmVoiceCatalog.enforceVoiceForAgent(editingAgent, picked).id)
                                    }
                                }
                            },
                        )
                        OutlinedTextField(
                            value = editedProfile.voxcpmControlInstruction,
                            onValueChange = { value ->
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(voxcpmControlInstruction = value.take(240))
                                    }
                                }
                            },
                            label = { Text("Custom Voice Design style (optional)") },
                            placeholder = { Text(selectedVoxVoice.controlInstruction) },
                            minLines = 2,
                            maxLines = 3,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("CFG guidance", style = type.bodySmall, color = ReetuColors.textPrimary)
                            Text(
                                String.format(Locale.US, "%.1f", editedProfile.voxcpmCfgValue),
                                style = type.mono,
                                color = ReetuColors.accent,
                            )
                        }
                        Slider(
                            value = editedProfile.voxcpmCfgValue,
                            onValueChange = { value ->
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(voxcpmCfgValue = value.coerceIn(1.0f, 4.0f))
                                    }
                                }
                            },
                            valueRange = 1.0f..4.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = ReetuColors.accent,
                                activeTrackColor = ReetuColors.accent,
                                inactiveTrackColor = ReetuColors.surface3,
                            ),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Inference timesteps (DiT)", style = type.bodySmall, color = ReetuColors.textPrimary)
                            Text(
                                "${editedProfile.voxcpmInferenceSteps} steps",
                                style = type.mono,
                                color = ReetuColors.accent,
                            )
                        }
                        Slider(
                            value = editedProfile.voxcpmInferenceSteps.toFloat(),
                            onValueChange = { value ->
                                val steps = value.roundToInt().coerceIn(4, 20)
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(voxcpmInferenceSteps = steps)
                                    }
                                }
                            },
                            valueRange = 4f..20f,
                            steps = 15,
                            colors = SliderDefaults.colors(
                                thumbColor = ReetuColors.accent,
                                activeTrackColor = ReetuColors.accent,
                                inactiveTrackColor = ReetuColors.surface3,
                            ),
                        )
                        OutlinedTextField(
                            value = settings.voxcpmServerUrl,
                            onValueChange = { value -> onUpdate { it.copy(voxcpmServerUrl = value) } },
                            label = { Text("VoxCPM2 server or Space URL") },
                            placeholder = { Text("https://your-tunnel.trycloudflare.com") },
                            singleLine = true,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = voxcpmTokenInput,
                            onValueChange = { voxcpmTokenInput = it },
                            label = { Text("Server bearer / HF token (optional)") },
                            placeholder = { Text(savedKeyPlaceholder(voxcpmTokenMasked, "Optional")) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                onClick = {
                                    if (voxcpmTokenInput.isNotBlank()) {
                                        viewModel.setVoxcpmToken(voxcpmTokenInput)
                                        voxcpmTokenInput = ""
                                        viewModel.notify("VoxCPM access token saved in Android Keystore.")
                                    } else {
                                        viewModel.notify("Enter a token first.")
                                    }
                                },
                            ) { Text("Save token", color = ReetuColors.accent) }
                            if (voxcpmTokenMasked?.isNotBlank() == true) {
                                StatusPill("Token saved", tone = StatusTone.SUCCESS)
                                TextButton(onClick = viewModel::clearVoxcpmToken) {
                                    Text("Clear", color = ReetuColors.danger)
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = viewModel::testVoxcpmConnection,
                                enabled = !state.voxcpmTesting && settings.voxcpmServerUrl.isNotBlank(),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ReetuColors.accent,
                                    contentColor = ReetuColors.accentInk,
                                ),
                            ) {
                                if (state.voxcpmTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = ReetuColors.accentInk,
                                    )
                                } else {
                                    Text("Test VoxCPM2", style = type.label, color = ReetuColors.accentInk)
                                }
                            }
                            if (settings.voxcpmServerUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onUpdate { it.copy(voxcpmServerUrl = "") } },
                                    shape = RoundedCornerShape(ReetuRadius.sm),
                                ) {
                                    Text("Clear URL", style = type.label, color = ReetuColors.textSecondary)
                                }
                            }
                        }
                        state.voxcpmTestResult?.let { result ->
                            StatusPill(
                                text = result,
                                tone = if (state.voxcpmTestOk) StatusTone.SUCCESS else StatusTone.DANGER,
                            )
                        }
                    }
                    SettingToggleRow(
                        title = "Normalize speech text (VoxCPM2)",
                        subtitle = "Enable VoxCPM wetext number/date verbalization",
                        checked = settings.voxcpmNormalizeText,
                        onCheckedChange = { enabled -> onUpdate { it.copy(voxcpmNormalizeText = enabled) } },
                    )
                    SettingToggleRow(
                        title = "Denoise reference audio (VoxCPM2)",
                        subtitle = "Run built-in ZipEnhancer cleanup",
                        checked = settings.voxcpmUseDenoiser,
                        onCheckedChange = { enabled -> onUpdate { it.copy(voxcpmUseDenoiser = enabled) } },
                    )

                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Audio transcription (chat attachments)",
                            style = type.label,
                            fontWeight = FontWeight.SemiBold,
                            color = ReetuColors.textPrimary,
                        )
                        ReetuSelectionRow(
                            label = "Provider",
                            value = settings.transcriptionProvider.label,
                            options = TranscriptionProviderType.entries.map { it.name to it.label },
                            onSelect = { name ->
                                val picked = TranscriptionProviderType.valueOf(name)
                                onUpdate {
                                    val nextModel = when (picked) {
                                        TranscriptionProviderType.GROQ ->
                                            if (it.transcriptionModel.isBlank() || it.transcriptionModel == "whisper-1") {
                                                "whisper-large-v3-turbo"
                                            } else {
                                                it.transcriptionModel
                                            }
                                        TranscriptionProviderType.OPENAI ->
                                            if (it.transcriptionModel.isBlank() || it.transcriptionModel == "whisper-large-v3-turbo") {
                                                "whisper-1"
                                            } else {
                                                it.transcriptionModel
                                            }
                                        else -> it.transcriptionModel
                                    }
                                    it.copy(transcriptionProvider = picked, transcriptionModel = nextModel)
                                }
                            },
                        )
                        OutlinedTextField(
                            value = settings.transcriptionEndpoint,
                            onValueChange = { value -> onUpdate { it.copy(transcriptionEndpoint = value) } },
                            label = { Text("Endpoint URL") },
                            placeholder = {
                                Text(
                                    when (settings.transcriptionProvider) {
                                        TranscriptionProviderType.OPENAI -> "https://api.openai.com/v1/audio/transcriptions"
                                        TranscriptionProviderType.GROQ -> "https://api.groq.com/openai/v1/audio/transcriptions"
                                        else -> "https://your-endpoint.example/v1/audio/transcriptions"
                                    },
                                )
                            },
                            singleLine = true,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = settings.transcriptionModel,
                            onValueChange = { value -> onUpdate { it.copy(transcriptionModel = value) } },
                            label = { Text("Model id") },
                            singleLine = true,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = transcriptionKey,
                            onValueChange = { transcriptionKey = it },
                            label = { Text("Transcription API key") },
                            placeholder = {
                                Text(
                                    savedKeyPlaceholder(
                                        transcriptionMasked,
                                        if (settings.transcriptionProvider == TranscriptionProviderType.GROQ) {
                                            "Optional (uses Groq key if set)"
                                        } else {
                                            "Not set"
                                        },
                                    ),
                                )
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    if (transcriptionKey.isNotBlank()) {
                                        viewModel.setTranscriptionKey(transcriptionKey)
                                        transcriptionKey = ""
                                        viewModel.notify("Transcription key saved.")
                                    } else {
                                        viewModel.notify("Enter a key first.")
                                    }
                                },
                            ) { Text("Save key", color = ReetuColors.accent) }
                            if (transcriptionMasked?.isNotBlank() == true) StatusPill("Key saved", tone = StatusTone.SUCCESS)
                        }
                        if (transcriptionMasked?.isNotBlank() == true) {
                            TextButton(onClick = viewModel::clearTranscriptionKey) {
                                Text("Clear saved transcription key", color = ReetuColors.danger)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(ReetuSpacing.lg))
            }
        }
    }
}

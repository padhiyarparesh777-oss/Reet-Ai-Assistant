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
import java.util.Locale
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
import com.reet.reetu2.ui.components.InlineBanner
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
import com.reet.reetu2.voice.TtsPlayer
import com.reet.reetu2.voice.VoxCpmVoiceCatalog
import kotlin.math.roundToInt

private val speechLanguages = VoxCpmVoiceCatalog.SUPPORTED_LANGUAGES.map { it.speechTag to it.displayName }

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
    // Keystore decryption runs on Dispatchers.IO, never during composition on Main.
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
            TopBar(title = "Voice & speech", onBack = onBack)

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
                                Text(
                                    text = "${agent.displayName} Voice",
                                    style = type.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) ReetuColors.accent else ReetuColors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }

                SectionHeader("${editingAgent.displayName} · Voice output")
                SettingsGroup {
                    SettingToggleRow(
                        title = "Voice replies",
                        subtitle = "Enable spoken neural voice responses",
                        checked = settings.voiceEnabled,
                        onCheckedChange = { enabled -> onUpdate { it.copy(voiceEnabled = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md)) {
                        SettingRow(
                            title = "Voice engine",
                            subtitle = "${VoxCpmVoiceCatalog.ENGINE_DISPLAY_NAME} · Streaming 48 kHz PCM",
                        )
                        HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                        val selectedVoice = VoxCpmVoiceCatalog.enforceVoiceForAgent(editingAgent, editedProfile.voxcpmVoiceId)
                        ReetuSelectionRow(
                            label = if (editingAgent == AgentId.JARVIS) "Male voice" else "Female voice",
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
                        Text(
                            text = if (editingAgent == AgentId.JARVIS) {
                                "JARVIS AI exclusively uses male VoxCPM2 Voice Design presets (Jarvis Tactical, Deep, Analytic) in 48 kHz high-fidelity audio."
                            } else {
                                "REET AI exclusively uses female VoxCPM2 Voice Design presets (Reet Warm, Sweet, Calm) with natural Hindi & English diction."
                            },
                            style = type.meta,
                            color = ReetuColors.textSecondary,
                            modifier = Modifier.padding(bottom = 10.dp),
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
                            placeholder = { Text(selectedVoice.controlInstruction) },
                            minLines = 2,
                            maxLines = 3,
                            textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                            shape = RoundedCornerShape(ReetuRadius.sm),
                            colors = reetuTextFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)

                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("CFG guidance", style = type.body, color = ReetuColors.textPrimary)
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
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Inference timesteps (DiT)", style = type.body, color = ReetuColors.textPrimary)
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
                    }

                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)

                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp)) {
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

                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            onClick = {
                                if (!settings.voiceEnabled) {
                                    viewModel.notify("Turn Voice replies ON above to test voice.")
                                } else {
                                    if (activeAgent != editingAgent) {
                                        onUpdate { AgentConfigPolicy.switchAgent(it, editingAgent) }
                                    }
                                    val sample = if (editingAgent == AgentId.JARVIS) {
                                        "Jarvis online. Tactical subsystems nominal and awaiting instructions."
                                    } else {
                                        "Namaste, main Reet hoon. Aaj main aapki kya madad kar sakti hoon?"
                                    }
                                    viewModel.testVoice(tts, sample)
                                }
                            },
                        ) {
                            Text("Test ${editingAgent.displayName} voice", color = ReetuColors.accent)
                        }
                        if (speaking) {
                            TextButton(onClick = { tts.pauseOrStop() }) {
                                Text("Stop", color = ReetuColors.danger)
                            }
                        }
                    }
                }

                SectionHeader("OpenBMB VoxCPM2 Server")
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(ReetuSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Run free OpenBMB/VoxCPM2 on Google Colab T4, Kaggle, a private Hugging Face Space, or your own GPU (see backend/VOXCPM_SETUP.md) and paste the HTTPS server URL below.",
                            style = type.bodySmall,
                            color = ReetuColors.textSecondary,
                        )
                        OutlinedTextField(
                            value = settings.voxcpmServerUrl,
                            onValueChange = { value -> onUpdate { it.copy(voxcpmServerUrl = value) } },
                            label = { Text("VoxCPM2 server or Space URL") },
                            placeholder = { Text("https://your-tunnel.trycloudflare.com or https://user-voxcpm2.hf.space") },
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
                            placeholder = { Text(savedKeyPlaceholder(voxcpmTokenMasked, "Optional unless your server or Space is private")) },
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
                                    Text("Test connection", style = type.label, color = ReetuColors.accentInk)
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
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Normalize speech text",
                        subtitle = "Enable VoxCPM wetext number/date verbalization",
                        checked = settings.voxcpmNormalizeText,
                        onCheckedChange = { enabled -> onUpdate { it.copy(voxcpmNormalizeText = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Denoise reference audio",
                        subtitle = "Run built-in ZipEnhancer cleanup when reference prompts are used",
                        checked = settings.voxcpmUseDenoiser,
                        onCheckedChange = { enabled -> onUpdate { it.copy(voxcpmUseDenoiser = enabled) } },
                    )
                }

                SectionHeader("${editingAgent.displayName} · Speech recognition & playback")
                SettingsGroup {
                    Column(modifier = Modifier.padding(horizontal = ReetuSpacing.md)) {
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
                        title = "Speak voice replies",
                        subtitle = "Read outcomes aloud after voice commands",
                        checked = settings.speakInlineVoiceReplies,
                        onCheckedChange = { enabled -> onUpdate { it.copy(speakInlineVoiceReplies = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Auto-play all replies",
                        subtitle = "Speak every typed chat reply automatically",
                        checked = settings.autoPlayResponses,
                        onCheckedChange = { enabled -> onUpdate { it.copy(autoPlayResponses = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    SettingToggleRow(
                        title = "Wake word",
                        subtitle = "Listen for \"${settings.customWakeWord.trim().ifBlank { "Reet" }}\" after the 20s hands-free grace window",
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { enabled -> onUpdate { it.copy(wakeWordEnabled = enabled) } },
                    )
                    HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                    Column(
                        modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 10.dp),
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
                        Text(
                            text = "Default: Reet (also matches Reetu / रीत when set to Reet).",
                            style = type.meta,
                            color = ReetuColors.textMuted,
                        )
                    }
                }

                SectionHeader("Audio transcription (attachments)")
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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

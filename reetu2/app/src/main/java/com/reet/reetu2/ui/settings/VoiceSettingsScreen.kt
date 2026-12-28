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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import com.reet.reetu2.core.TtsProviderType
import com.reet.reetu2.ui.components.InlineBanner
import com.reet.reetu2.ui.components.SectionHeader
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
import com.reet.reetu2.voice.NeuralTtsUtils
import com.reet.reetu2.voice.TtsPlayer

private val speechLanguages = listOf(
    "en-IN" to "English (India)",
    "hi-IN" to "हिन्दी (India)",
    "gu-IN" to "ગુજરાતી (India)",
    "en-US" to "English (US)",
    "en-GB" to "English (UK)",
    "mr-IN" to "मराठी (India)",
    "ta-IN" to "தமிழ் (India)",
    "bn-IN" to "বাংলা (India)",
)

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
    var elevenLabsKey by remember { mutableStateOf("") }
    var fishAudioKey by remember { mutableStateOf("") }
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
    val elevenLabsMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.elevenLabsKeyMasked()
    }
    val fishAudioMasked by produceState<String?>(initialValue = null, state.loaded, state.secretsVersion) {
        value = viewModel.fishAudioKeyMasked()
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
                        ReetuSelectionRow(
                            label = "TTS engine",
                            value = editedProfile.ttsProvider.label,
                            options = TtsProviderType.entries.map { it.name to it.label },
                            onSelect = { name ->
                                val provider = TtsProviderType.valueOf(name)
                                onUpdate {
                                    AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                        p.copy(ttsProvider = provider)
                                    }
                                }
                            },
                        )
                        if (editedProfile.ttsProvider == TtsProviderType.EDGE_FREE) {
                            HorizontalDivider(thickness = 1.dp, color = ReetuColors.hairline)
                            ReetuSelectionRow(
                                label = "Voice",
                                value = NeuralTtsUtils.edgeVoiceLabel(editedProfile.edgeVoice),
                                options = NeuralTtsUtils.edgeVoicesFor(editingAgent),
                                onSelect = { picked ->
                                    onUpdate {
                                        AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                            p.copy(edgeVoice = picked)
                                        }
                                    }
                                },
                            )
                            Text(
                                text = "Privacy note: Free Edge Neural TTS sends reply text over the internet to Hugging Face Space. REET AI defaults to Neerja Expressive / Swara (Female); JARVIS AI defaults to Prabhat / Madhur / Guy (Male).",
                                style = type.meta,
                                color = ReetuColors.textSecondary,
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }
                    }

                    if (editedProfile.ttsProvider == TtsProviderType.ELEVENLABS) {
                        Column(
                            modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ReetuSelectionRow(
                                label = "Preset",
                                value = NeuralTtsUtils.elevenLabsVoiceLabel(editedProfile.elevenLabsVoiceId),
                                options = NeuralTtsUtils.ELEVENLABS_FEMALE_VOICES,
                                onSelect = { id ->
                                    onUpdate {
                                        AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                            p.copy(elevenLabsVoiceId = id)
                                        }
                                    }
                                },
                            )
                            OutlinedTextField(
                                value = editedProfile.elevenLabsVoiceId,
                                onValueChange = { value ->
                                    onUpdate {
                                        AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                            p.copy(elevenLabsVoiceId = value)
                                        }
                                    }
                                },
                                label = { Text("Voice ID") },
                                singleLine = true,
                                textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = reetuTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = settings.elevenLabsModel,
                                onValueChange = { value -> onUpdate { it.copy(elevenLabsModel = value) } },
                                label = { Text("Model id") },
                                singleLine = true,
                                textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = reetuTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = elevenLabsKey,
                                onValueChange = { elevenLabsKey = it },
                                label = { Text("ElevenLabs API key") },
                                placeholder = {
                                    Text(savedKeyPlaceholder(elevenLabsMasked, "Paste xi-api-key"))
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
                                        if (elevenLabsKey.isNotBlank()) {
                                            viewModel.setElevenLabsKey(elevenLabsKey)
                                            elevenLabsKey = ""
                                            viewModel.notify("ElevenLabs key saved.")
                                        } else {
                                            viewModel.notify("Enter your ElevenLabs API key first.")
                                        }
                                    },
                                ) { Text("Save ElevenLabs key", color = ReetuColors.accent) }
                                if (elevenLabsMasked?.isNotBlank() == true) StatusPill("Key saved", tone = StatusTone.SUCCESS)
                            }
                            if (elevenLabsMasked?.isNotBlank() == true) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { viewModel.clearElevenLabsKey() }) {
                                        Text("Clear saved key", color = ReetuColors.danger)
                                    }
                                    Text(
                                        text = "A built-in preset ElevenLabs key may still work if present.",
                                        style = type.meta,
                                        color = ReetuColors.textMuted,
                                    )
                                }
                            }
                        }
                    }

                    if (editedProfile.ttsProvider == TtsProviderType.FISH_AUDIO) {
                        Column(
                            modifier = Modifier.padding(horizontal = ReetuSpacing.md, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = editedProfile.fishAudioReferenceId,
                                onValueChange = { value ->
                                    onUpdate {
                                        AgentConfigPolicy.updateProfile(it, editingAgent) { p ->
                                            p.copy(fishAudioReferenceId = value)
                                        }
                                    }
                                },
                                label = { Text("Voice reference ID") },
                                placeholder = { Text("933563129e564b19a115bedd57b7406a") },
                                singleLine = true,
                                textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = reetuTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = settings.fishAudioModel,
                                onValueChange = { value -> onUpdate { it.copy(fishAudioModel = value) } },
                                label = { Text("Model id (header)") },
                                placeholder = { Text("s3-pro-free") },
                                singleLine = true,
                                textStyle = type.bodySmall.copy(color = ReetuColors.textPrimary),
                                shape = RoundedCornerShape(ReetuRadius.sm),
                                colors = reetuTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = fishAudioKey,
                                onValueChange = { fishAudioKey = it },
                                label = { Text("Fish Audio API key") },
                                placeholder = {
                                    Text(savedKeyPlaceholder(fishAudioMasked, "Paste Fish Audio API key"))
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
                                        if (fishAudioKey.isNotBlank()) {
                                            viewModel.setFishAudioKey(fishAudioKey)
                                            fishAudioKey = ""
                                            viewModel.notify("Fish Audio key saved.")
                                        } else {
                                            viewModel.notify("Enter your Fish Audio API key first.")
                                        }
                                    },
                                ) { Text("Save Fish Audio key", color = ReetuColors.accent) }
                                if (fishAudioMasked?.isNotBlank() == true) StatusPill("Key saved", tone = StatusTone.SUCCESS)
                            }
                            if (fishAudioMasked?.isNotBlank() == true) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { viewModel.clearFishAudioKey() }) {
                                        Text("Clear saved key", color = ReetuColors.danger)
                                    }
                                    Text(
                                        text = "A built-in preset Fish Audio key may still work if present.",
                                        style = type.meta,
                                        color = ReetuColors.textMuted,
                                    )
                                }
                            }
                            Text(
                                text = "Privacy note: Fish Audio sends reply text over the internet to api.fish.audio (S3 Pro Free by default). A built-in preset key may be used if present; voice speed is applied during playback.",
                                style = type.meta,
                                color = ReetuColors.textSecondary,
                            )
                        }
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

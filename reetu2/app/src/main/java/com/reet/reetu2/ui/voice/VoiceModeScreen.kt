package com.reet.reetu2.ui.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reet.reetu2.ReetApp
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.Role
import com.reet.reetu2.ui.components.ReetLogo
import com.reet.reetu2.ui.components.SimpleTopBar
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.voice.SpeechInput
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.sin

private val voiceLanguages = listOf(
    "en-IN" to "English (IN)",
    "en-US" to "English (US)",
    "hi-IN" to "हिन्दी",
    "mr-IN" to "मराठी",
    "ta-IN" to "தமிழ்",
    "bn-IN" to "বাংলা",
    "es-ES" to "Español",
    "fr-FR" to "Français",
)

@Composable
fun VoiceModeScreen(
    chatViewModel: ChatViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as ReetApp
    val chatState by chatViewModel.state.collectAsStateWithLifecycle()
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()

    val speech = remember { SpeechInput(context) }
    var listening by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var language by remember(settings.speechLanguage) { mutableStateOf(settings.speechLanguage) }

    val startListening = {
        if (!speech.isAvailable()) {
            error = "Speech recognition is not available on this device."
        } else {
            chatViewModel.stopSpeaking()
            error = null
            partial = ""
            speech.start(language)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startListening() else error = "Microphone permission is required for voice input."
    }

    val latestAutoExecute by rememberUpdatedState(settings.voiceAutoExecute)

    DisposableEffect(speech) {
        speech.onListeningChanged = { listening = it }
        speech.onPartial = { partial = it }
        speech.onFinal = { finalText ->
            if (latestAutoExecute && !chatViewModel.state.value.isStreaming && finalText.isNotBlank()) {
                speech.stop()
                chatViewModel.sendVoiceCommand(finalText)
                transcript = ""
                partial = ""
            } else {
                transcript = finalText
                partial = ""
            }
        }
        speech.onError = {
            error = it
            listening = false
        }
        onDispose {
            speech.destroy()
        }
    }

    val latestReply = chatState.messages.lastOrNull { it.role == Role.ASSISTANT && it.content.isNotBlank() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                        MaterialTheme.colorScheme.background,
                    ),
                    radius = 1400f,
                ),
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            SimpleTopBar(
                title = "Voice mode",
                onBack = {
                    speech.stop()
                    onBack()
                },
                actions = {
                    IconButton(onClick = {
                        speech.stop()
                        onBack()
                    }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close voice mode")
                    }
                },
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(10.dp))
                ReetLogo(size = 44)
                Text(
                    text = when {
                        chatState.speaking -> "Reet is speaking"
                        listening -> "Listening…"
                        chatState.isStreaming -> "Reet is answering…"
                        partial.isNotBlank() -> "Hearing you"
                        transcript.isNotBlank() -> "Ready to send"
                        else -> "Talk to Reetu2.0"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    text = if (listening || partial.isNotBlank()) {
                        "Speak naturally. Tap stop when you are done."
                    } else {
                        "Tap the mic, ask anything, then send. Reet answers using your connected model."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )

                Spacer(Modifier.height(16.dp))
                Waveform(active = listening || chatState.speaking || chatState.isStreaming)
                Spacer(Modifier.height(16.dp))

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val display = when {
                            partial.isNotBlank() -> partial
                            transcript.isNotBlank() -> transcript
                            listening -> "Listening…"
                            else -> "Your words will appear here."
                        }
                        Text(
                            text = display,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (transcript.isBlank() && partial.isBlank()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        if (transcript.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = {
                                    transcript = ""
                                    partial = ""
                                }) {
                                    Icon(Icons.Outlined.Delete, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear")
                                }
                                Spacer(Modifier.weight(1f))
                                Button(
                                    onClick = {
                                        val text = transcript.trim()
                                        if (text.isNotEmpty()) {
                                            speech.stop()
                                            chatViewModel.sendVoiceCommand(text)
                                            transcript = ""
                                            partial = ""
                                        }
                                    },
                                    enabled = !chatState.isStreaming,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Outlined.Send, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Send")
                                }
                            }
                        }
                    }
                }

                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }

                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    voiceLanguages.forEach { (code, label) ->
                        FilterChip(
                            selected = language == code,
                            onClick = {
                                language = code
                                scope.launch {
                                    app.settingsRepository.update { it.copy(speechLanguage = code) }
                                }
                            },
                            label = { Text(label) },
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                Row(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    IconButton(
                        onClick = {
                            speech.stop()
                            chatViewModel.setDraft(transcript.ifBlank { partial })
                            onBack()
                        },
                        enabled = transcript.isNotBlank() || partial.isNotBlank(),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Check,
                            contentDescription = "Use text in chat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(86.dp)
                            .background(
                                if (listening) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary,
                                CircleShape,
                            )
                            .padding(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        IconButton(
                            onClick = {
                                if (listening) {
                                    speech.stop()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) startListening() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Icon(
                                imageVector = if (listening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = if (listening) "Stop listening" else "Start listening",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            if (chatState.speaking) chatViewModel.stopSpeaking()
                            else latestReply?.let { chatViewModel.speakMessage(it) }
                        },
                        enabled = chatState.speaking || latestReply != null,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            Icons.Outlined.VolumeUp,
                            contentDescription = if (chatState.speaking) "Stop playback" else "Play latest reply",
                            tint = if (chatState.speaking) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    text = "Speech speed ${String.format("%.2f", settings.voiceSpeed)}× · " +
                        "read-aloud language ${settings.speechLanguage}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun Waveform(active: Boolean) {
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase",
    )
    val color = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp),
    ) {
        val bars = 29
        val barWidth = size.width / (bars * 1.9f)
        for (index in 0 until bars) {
            val x = size.width * (index + 0.5f) / bars
            val factor = if (active) {
                0.28f + 0.72f * abs(sin(phase + index * 0.42f))
            } else {
                0.10f + 0.05f * abs(sin(index * 0.9f))
            }
            val height = size.height * factor
            drawRoundRect(
                color = color.copy(alpha = if (active) 0.9f else 0.4f),
                topLeft = Offset(x - barWidth / 2f, (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

package com.reet.reetu2.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius

/**
 * Full-screen AntiGem-style Read Aloud reader with sentence-by-sentence navigation,
 * auto-scroll and natural Gemini Live speech routing. Android's default
 * `android.speech.tts.TextToSpeech` engine is intentionally not used; playback only
 * happens through an active Gemini Live session and reports honestly when it is inactive.
 */
@Composable
fun ReadAloudReaderDialog(
    text: String,
    languageTag: String = "en-IN",
    speaking: Boolean = false,
    onSpeakText: ((String) -> Boolean)? = null,
    onStopSpeaking: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val type = LocalReetuTypography.current
    val sentences = remember(text) { splitIntoReadableSentences(text) }
    val listState = rememberLazyListState()
    var autoScroll by remember { mutableStateOf(true) }
    var activeSentenceIdx by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<String?>(null) }

    fun closeReader() {
        onStopSpeaking?.invoke()
        onDismiss()
    }

    fun speakSentence(index: Int) {
        if (index !in sentences.indices) return
        activeSentenceIdx = index
        val speak = onSpeakText
        if (speak == null) {
            hint = "Voice playback is unavailable in this view."
            return
        }
        val sent = speak(sentences[index])
        hint = if (sent) {
            null
        } else {
            "Gemini Live voice is not active. Close the reader and tap the orb to start natural AI voice — Android default TTS is disabled."
        }
    }

    LaunchedEffect(activeSentenceIdx, autoScroll) {
        if (autoScroll && activeSentenceIdx in sentences.indices) {
            runCatching { listState.animateScrollToItem(activeSentenceIdx) }
        }
    }

    Dialog(
        onDismissRequest = { closeReader() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ReetuColors.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Read Aloud",
                        style = type.title,
                        color = ReetuColors.textPrimary,
                    )
                    Text(
                        text = "${sentences.size} sentences · Gemini Live natural voice · $languageTag",
                        style = type.meta,
                        color = ReetuColors.textSecondary,
                    )
                }
                Text(
                    text = "Auto-scroll",
                    style = type.meta,
                    color = ReetuColors.textSecondary,
                )
                Spacer(Modifier.width(6.dp))
                Switch(
                    checked = autoScroll,
                    onCheckedChange = { autoScroll = it },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = ReetuColors.accent,
                        checkedThumbColor = ReetuColors.accentInk,
                    ),
                )
                IconButton(onClick = { closeReader() }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close reader", tint = ReetuColors.textPrimary)
                }
            }

            hint?.let { message ->
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(ReetuRadius.md),
                    color = ReetuColors.accentSoft,
                    border = BorderStroke(1.dp, ReetuColors.accent.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = message,
                        style = type.bodySmall,
                        color = ReetuColors.textPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(sentences) { idx, sentence ->
                    val isCurrent = idx == activeSentenceIdx
                    Surface(
                        shape = RoundedCornerShape(ReetuRadius.md),
                        color = if (isCurrent) ReetuColors.surface2 else ReetuColors.surface1,
                        border = BorderStroke(
                            width = if (isCurrent) 1.2.dp else 0.75.dp,
                            color = if (isCurrent) ReetuColors.accent else ReetuColors.hairline,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ReetuRadius.md))
                            .clickable { speakSentence(idx) },
                    ) {
                        Text(
                            text = sentence,
                            style = type.body,
                            color = if (isCurrent) ReetuColors.textPrimary else ReetuColors.textSecondary,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = if (speaking) {
                    "Speaking through Gemini Live…"
                } else {
                    "Tap a sentence or Play to read it aloud through Gemini Live."
                },
                style = type.meta,
                color = if (speaking) ReetuColors.accent else ReetuColors.textSecondary,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        activeSentenceIdx = (activeSentenceIdx - 1).coerceAtLeast(0)
                    },
                    enabled = activeSentenceIdx > 0,
                ) {
                    Icon(Icons.Outlined.SkipPrevious, contentDescription = "Previous sentence")
                }

                FilledIconButton(
                    onClick = {
                        if (speaking) {
                            onStopSpeaking?.invoke()
                        } else {
                            speakSentence(activeSentenceIdx)
                        }
                    },
                    enabled = sentences.isNotEmpty(),
                    modifier = Modifier.size(56.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = ReetuColors.accent,
                        contentColor = ReetuColors.accentInk,
                    ),
                ) {
                    Icon(
                        imageVector = if (speaking) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = if (speaking) "Stop speaking" else "Read aloud",
                        modifier = Modifier.size(26.dp),
                    )
                }

                OutlinedButton(
                    onClick = {
                        onStopSpeaking?.invoke()
                    },
                    enabled = speaking,
                ) {
                    Icon(Icons.Outlined.Stop, contentDescription = "Stop")
                }

                OutlinedButton(
                    onClick = {
                        activeSentenceIdx = (activeSentenceIdx + 1).coerceAtMost((sentences.size - 1).coerceAtLeast(0))
                    },
                    enabled = activeSentenceIdx < sentences.lastIndex,
                ) {
                    Icon(Icons.Outlined.SkipNext, contentDescription = "Next sentence")
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun splitIntoReadableSentences(raw: String): List<String> {
    val clean = raw
        .replace(Regex("""```[\s\S]*?```"""), " [code block] ")
        .replace(Regex("""[*_`#>]+"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
    if (clean.isEmpty()) return listOf("Nothing to read.")
    return clean
        .split(Regex("""(?<=[.!?।])\s+"""))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

package com.reet.reetu2.ui.chat

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.voice.GeminiVoiceCatalog
import java.util.Locale

/**
 * Full-screen AntiGem-style Read Aloud reader for inspecting any chat message cleanly
 * with sentence-by-sentence navigation, live word highlight, and 0.5x..2.0x speed control.
 * Isolated from Gemini Live voice turns.
 */
@Composable
fun ReadAloudReaderDialog(
    text: String,
    languageTag: String = "en-IN",
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val type = LocalReetuTypography.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val sentences = remember(text) { splitIntoReadableSentences(text) }
    val listState = rememberLazyListState()

    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var autoScroll by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var activeSentenceIdx by remember { mutableIntStateOf(0) }
    var highlightStart by remember { mutableIntStateOf(-1) }
    var highlightEnd by remember { mutableIntStateOf(-1) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }

    fun speakSentence(index: Int, tts: TextToSpeech?, rate: Float) {
        val engine = tts ?: return
        if (index !in sentences.indices) {
            playing = false
            highlightStart = -1
            highlightEnd = -1
            return
        }
        val sentence = sentences[index]
        activeSentenceIdx = index
        highlightStart = -1
        highlightEnd = -1
        val locale = if (GeminiVoiceCatalog.isHindiOrHinglish(sentence, languageTag)) {
            Locale.forLanguageTag("hi-IN")
        } else {
            Locale.forLanguageTag(languageTag.ifBlank { "en-IN" })
        }
        runCatching {
            val res = engine.setLanguage(locale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
            engine.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
            engine.speak(sentence, TextToSpeech.QUEUE_FLUSH, Bundle(), "read_${index}_${System.nanoTime()}")
        }
        playing = true
    }

    DisposableEffect(context, sentences) {
        var disposed = false
        var localTts: TextToSpeech? = null
        localTts = TextToSpeech(context.applicationContext) { status ->
            if (!disposed) {
                ready = status == TextToSpeech.SUCCESS
            }
        }
        localTts.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    mainHandler.post {
                        if (!disposed) {
                            highlightStart = start
                            highlightEnd = end
                        }
                    }
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        if (disposed || !playing) return@post
                        val next = activeSentenceIdx + 1
                        if (next in sentences.indices) {
                            speakSentence(next, localTts, speed)
                        } else {
                            playing = false
                            highlightStart = -1
                            highlightEnd = -1
                        }
                    }
                }

                @Deprecated("Deprecated in Android API")
                override fun onError(utteranceId: String?) {
                    mainHandler.post { playing = false }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post { playing = false }
                }
            },
        )
        ttsEngine = localTts
        onDispose {
            disposed = true
            runCatching {
                localTts.stop()
                localTts.shutdown()
            }
            ttsEngine = null
        }
    }

    LaunchedEffect(activeSentenceIdx, autoScroll, playing) {
        if (autoScroll && activeSentenceIdx in sentences.indices) {
            runCatching { listState.animateScrollToItem(activeSentenceIdx) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                Text(
                    text = "Read Aloud",
                    style = type.title,
                    color = ReetuColors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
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
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close reader", tint = ReetuColors.textPrimary)
                }
            }

            Spacer(Modifier.height(8.dp))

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
                            .clickable {
                                if (ready) speakSentence(idx, ttsEngine, speed) else activeSentenceIdx = idx
                            },
                    ) {
                        val annotated = if (isCurrent && highlightStart in 0 until highlightEnd && highlightEnd <= sentence.length) {
                            buildAnnotatedString {
                                append(sentence.substring(0, highlightStart))
                                withStyle(
                                    SpanStyle(
                                        background = ReetuColors.accentSoft,
                                        color = ReetuColors.accent,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                ) {
                                    append(sentence.substring(highlightStart, highlightEnd))
                                }
                                append(sentence.substring(highlightEnd))
                            }
                        } else {
                            buildAnnotatedString { append(sentence) }
                        }
                        Text(
                            text = annotated,
                            style = type.body,
                            color = if (isCurrent) ReetuColors.textPrimary else ReetuColors.textSecondary,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { s ->
                    val selected = kotlin.math.abs(speed - s) < 0.05f
                    Surface(
                        onClick = {
                            speed = s
                            if (playing && ready) speakSentence(activeSentenceIdx, ttsEngine, s)
                        },
                        shape = CircleShape,
                        color = if (selected) ReetuColors.accentSoft else ReetuColors.surface2,
                        border = BorderStroke(1.dp, if (selected) ReetuColors.accent else ReetuColors.hairline),
                    ) {
                        Text(
                            text = "${s}x",
                            style = type.meta.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) ReetuColors.accent else ReetuColors.textSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        val prev = (activeSentenceIdx - 1).coerceAtLeast(0)
                        if (ready) speakSentence(prev, ttsEngine, speed) else activeSentenceIdx = prev
                    },
                    enabled = activeSentenceIdx > 0,
                ) {
                    Icon(Icons.Outlined.SkipPrevious, contentDescription = "Previous sentence")
                }

                FilledIconButton(
                    onClick = {
                        if (!ready) return@FilledIconButton
                        if (playing) {
                            playing = false
                            runCatching { ttsEngine?.stop() }
                        } else {
                            speakSentence(activeSentenceIdx, ttsEngine, speed)
                        }
                    },
                    enabled = ready && sentences.isNotEmpty(),
                    modifier = Modifier.size(56.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = ReetuColors.accent,
                        contentColor = ReetuColors.accentInk,
                    ),
                ) {
                    Icon(
                        imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        modifier = Modifier.size(26.dp),
                    )
                }

                OutlinedButton(
                    onClick = {
                        playing = false
                        activeSentenceIdx = 0
                        highlightStart = -1
                        highlightEnd = -1
                        runCatching { ttsEngine?.stop() }
                    },
                ) {
                    Icon(Icons.Outlined.Stop, contentDescription = "Stop")
                }

                OutlinedButton(
                    onClick = {
                        val next = (activeSentenceIdx + 1).coerceAtMost((sentences.size - 1).coerceAtLeast(0))
                        if (ready) speakSentence(next, ttsEngine, speed) else activeSentenceIdx = next
                    },
                    enabled = activeSentenceIdx < sentences.lastIndex,
                ) {
                    Icon(Icons.Outlined.SkipNext, contentDescription = "Next sentence")
                }
            }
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

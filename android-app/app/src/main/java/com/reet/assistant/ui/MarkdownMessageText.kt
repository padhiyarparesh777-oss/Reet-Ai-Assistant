package com.reet.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

sealed class MarkdownSegment {
    data class TextBlock(val text: String) : MarkdownSegment()
    data class CodeBlock(val language: String, val code: String) : MarkdownSegment()
}

object MarkdownParser {
    private val CODE_BLOCK_REGEX = Regex("""```([a-zA-Z0-9_+-]*)\n?([\s\S]*?)```""")

    fun splitSegments(raw: String): List<MarkdownSegment> {
        if (raw.isEmpty()) return emptyList()
        val segments = mutableListOf<MarkdownSegment>()
        var cursor = 0
        for (match in CODE_BLOCK_REGEX.findAll(raw)) {
            if (match.range.first > cursor) {
                val prose = raw.substring(cursor, match.range.first).trim()
                if (prose.isNotEmpty()) segments.add(MarkdownSegment.TextBlock(prose))
            }
            val lang = match.groupValues[1].ifBlank { "code" }
            val code = match.groupValues[2].trimEnd()
            segments.add(MarkdownSegment.CodeBlock(lang, code))
            cursor = match.range.last + 1
        }
        if (cursor < raw.length) {
            val tail = raw.substring(cursor).trim()
            if (tail.isNotEmpty()) segments.add(MarkdownSegment.TextBlock(tail))
        }
        if (segments.isEmpty()) {
            segments.add(MarkdownSegment.TextBlock(raw))
        }
        return segments
    }
}

@Composable
fun MarkdownMessageText(
    markdown: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    val segments = MarkdownParser.splitSegments(markdown)
    val clipboard = LocalClipboardManager.current
    val glass = LocalGlassPalette.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (segment in segments) {
            when (segment) {
                is MarkdownSegment.TextBlock -> {
                    SelectionContainer {
                        Text(
                            text = formatInlineMarkdown(segment.text, glass.inlineCodeBg),
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor,
                        )
                    }
                }
                is MarkdownSegment.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0F172A).copy(alpha = 0.92f))
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .padding(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = segment.language,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF7DD3FC),
                                fontWeight = FontWeight.SemiBold,
                            )
                            WaterDropButton(
                                onClick = { clipboard.setText(AnnotatedString(segment.code)) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy code",
                                        tint = glass.buttonText,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Copy",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = glass.buttonText,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        SelectionContainer {
                            Text(
                                text = segment.code,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = Color(0xFFF8FAFC),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatInlineMarkdown(input: String, inlineCodeBg: Color): AnnotatedString {
    val tokenRegex = Regex("""(\*\*[^*]+\*\*|`[^`]+`)""")
    return buildAnnotatedString {
        var idx = 0
        for (match in tokenRegex.findAll(input)) {
            if (match.range.first > idx) {
                append(input.substring(idx, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("**") && token.endsWith("**") && token.length > 4 -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(token.substring(2, token.length - 2))
                    }
                }
                token.startsWith("`") && token.endsWith("`") && token.length > 2 -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = inlineCodeBg,
                            fontWeight = FontWeight.Medium,
                        )
                    ) {
                        append(" ${token.substring(1, token.length - 1)} ")
                    }
                }
                else -> append(token)
            }
            idx = match.range.last + 1
        }
        if (idx < input.length) {
            append(input.substring(idx))
        }
    }
}

package com.reet.reetu2.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------
// Block model + parser
// ---------------------------------------------------------------------------

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletList(val items: List<String>) : MdBlock
    data class NumberedList(val items: List<String>) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Math(val expression: String) : MdBlock
    data object Rule : MdBlock
}

object MarkdownParser {

    fun parse(source: String): List<MdBlock> {
        val text = source.replace("\r\n", "\n")
        val lines = text.split("\n")
        val blocks = mutableListOf<MdBlock>()
        var index = 0

        while (index < lines.size) {
            val line = lines[index]
            val trimmed = line.trim()

            when {
                trimmed.isEmpty() -> index += 1

                trimmed.startsWith("```") -> {
                    val language = trimmed.removePrefix("```").trim()
                    val code = StringBuilder()
                    index += 1
                    while (index < lines.size && !lines[index].trim().startsWith("```")) {
                        code.appendLine(lines[index])
                        index += 1
                    }
                    if (index < lines.size) index += 1
                    blocks.add(MdBlock.Code(language, code.toString().trimEnd('\n')))
                }

                trimmed.startsWith("$$") -> {
                    val builder = StringBuilder()
                    var rest = trimmed.removePrefix("$$")
                    if (rest.trimEnd().endsWith("$$") && rest.length > 1) {
                        builder.append(rest.removeSuffix("$$").trim())
                        index += 1
                    } else {
                        if (rest.isNotBlank()) builder.appendLine(rest)
                        index += 1
                        while (index < lines.size && !lines[index].trim().endsWith("$$")) {
                            builder.appendLine(lines[index])
                            index += 1
                        }
                        if (index < lines.size) {
                            builder.append(lines[index].trim().removeSuffix("$$"))
                            index += 1
                        }
                    }
                    blocks.add(MdBlock.Math(builder.toString().trim()))
                }

                isTableStart(lines, index) -> {
                    val header = splitRow(trimmed)
                    index += 2
                    val rows = mutableListOf<List<String>>()
                    while (index < lines.size && lines[index].trim().startsWith("|")) {
                        rows.add(splitRow(lines[index].trim()))
                        index += 1
                    }
                    blocks.add(MdBlock.Table(header, rows))
                }

                trimmed.startsWith("#") -> {
                    var level = 0
                    while (level < trimmed.length && trimmed[level] == '#') level += 1
                    if (level in 1..6 && trimmed.length > level && trimmed[level] == ' ') {
                        blocks.add(MdBlock.Heading(level, trimmed.substring(level + 1).trim()))
                        index += 1
                    } else {
                        blocks.add(MdBlock.Paragraph(trimmed))
                        index += 1
                    }
                }

                isRule(trimmed) -> {
                    blocks.add(MdBlock.Rule)
                    index += 1
                }

                trimmed.startsWith(">") -> {
                    val quote = StringBuilder()
                    while (index < lines.size && lines[index].trim().startsWith(">")) {
                        quote.appendLine(lines[index].trim().removePrefix(">").trim())
                        index += 1
                    }
                    blocks.add(MdBlock.Quote(quote.toString().trim()))
                }

                isBullet(trimmed) -> {
                    val items = mutableListOf<String>()
                    while (index < lines.size && isBullet(lines[index].trim())) {
                        items.add(stripBullet(lines[index].trim()))
                        index += 1
                    }
                    blocks.add(MdBlock.BulletList(items))
                }

                isNumbered(trimmed) -> {
                    val items = mutableListOf<String>()
                    while (index < lines.size && isNumbered(lines[index].trim())) {
                        items.add(stripNumbered(lines[index].trim()))
                        index += 1
                    }
                    blocks.add(MdBlock.NumberedList(items))
                }

                else -> {
                    val paragraph = StringBuilder()
                    while (index < lines.size) {
                        val current = lines[index].trim()
                        if (current.isEmpty()) break
                        if (paragraph.isNotEmpty() && isBlockStart(lines, index)) break
                        if (paragraph.isNotEmpty()) paragraph.append(' ')
                        paragraph.append(current)
                        index += 1
                    }
                    if (paragraph.isNotEmpty()) blocks.add(MdBlock.Paragraph(paragraph.toString()))
                }
            }
        }
        return blocks
    }

    private fun isBlockStart(lines: List<String>, index: Int): Boolean {
        val trimmed = lines[index].trim()
        return trimmed.startsWith("```") || trimmed.startsWith("#") || trimmed.startsWith(">") ||
            isBullet(trimmed) || isNumbered(trimmed) || isRule(trimmed) ||
            trimmed.startsWith("$$") || isTableStart(lines, index)
    }

    private fun isTableStart(lines: List<String>, index: Int): Boolean {
        if (index + 1 >= lines.size) return false
        val header = lines[index].trim()
        val separator = lines[index + 1].trim()
        if (!header.startsWith("|") || !separator.startsWith("|")) return false
        val cells = splitRow(separator)
        return cells.isNotEmpty() && cells.all { cell ->
            val clean = cell.replace(":", "").replace("-", "").replace(" ", "")
            clean.isEmpty() && cell.contains("-")
        }
    }

    private fun splitRow(row: String): List<String> =
        row.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

    private fun isRule(trimmed: String): Boolean {
        val compact = trimmed.replace(" ", "")
        return compact.length >= 3 && (compact.all { it == '-' } || compact.all { it == '*' } || compact.all { it == '_' })
    }

    private fun isBullet(trimmed: String): Boolean =
        (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ "))

    private fun stripBullet(trimmed: String): String = trimmed.substring(2).trim()

    private fun isNumbered(trimmed: String): Boolean {
        val match = Regex("^\\d{1,3}[.)]\\s+").find(trimmed) ?: return false
        return match.range.first == 0
    }

    private fun stripNumbered(trimmed: String): String =
        trimmed.replaceFirst(Regex("^\\d{1,3}[.)]\\s+"), "")
}

// ---------------------------------------------------------------------------
// Renderer
// ---------------------------------------------------------------------------

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)? = null,
) {
    val blocks = remember(text) { MarkdownParser.parse(text) }
    SelectionContainer {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { block -> MarkdownBlockView(block, onLinkClick) }
        }
    }
}

@Composable
private fun MarkdownBlockView(block: MdBlock, onLinkClick: ((String) -> Unit)?) {
    when (block) {
        is MdBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall
                2 -> MaterialTheme.typography.titleLarge
                3 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            }
            InlineMarkdown(
                text = block.text,
                style = style.copy(fontWeight = FontWeight.SemiBold),
                onLinkClick = onLinkClick,
            )
        }

        is MdBlock.Paragraph ->
            InlineMarkdown(text = block.text, style = MaterialTheme.typography.bodyLarge, onLinkClick = onLinkClick)

        is MdBlock.BulletList -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEach { item ->
                Row {
                    Text("•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(18.dp))
                    InlineMarkdown(
                        text = item,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                        onLinkClick = onLinkClick,
                    )
                }
            }
        }

        is MdBlock.NumberedList -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEachIndexed { number, item ->
                Row {
                    Text(
                        "${number + 1}.",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.width(24.dp),
                        fontWeight = FontWeight.Medium,
                    )
                    InlineMarkdown(
                        text = item,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                        onLinkClick = onLinkClick,
                    )
                }
            }
        }

        is MdBlock.Code -> CodeBlock(block.language, block.code)

        is MdBlock.Table -> DataTable(block)

        is MdBlock.Quote -> Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .padding(vertical = 2.dp)
                    .background(MaterialTheme.colorScheme.primary)
                    .align(Alignment.CenterVertically),
            ) {
                Spacer(Modifier.size(3.dp, 1.dp))
            }
            Spacer(Modifier.width(10.dp))
            InlineMarkdown(
                text = block.text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontStyle = FontStyle.Italic,
                ),
                modifier = Modifier.weight(1f),
                onLinkClick = onLinkClick,
            )
        }

        is MdBlock.Math -> MathCard(block.expression)

        MdBlock.Rule -> Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outline),
        )
    }
}

@Composable
private fun MathCard(expression: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        Text(
            text = expression,
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun DataTable(block: MdBlock.Table) {
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .horizontalScroll(scroll),
    ) {
        Row(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(vertical = 10.dp),
        ) {
            block.header.forEach { cell ->
                InlineMarkdown(
                    text = cell,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .width(140.dp)
                        .padding(horizontal = 10.dp),
                )
            }
        }
        block.rows.forEachIndexed { rowIndex, row ->
            Row(
                modifier = Modifier
                    .background(
                        if (rowIndex % 2 == 0) Color.Transparent
                        else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
                    )
                    .padding(vertical = 8.dp),
            ) {
                row.forEach { cell ->
                    InlineMarkdown(
                        text = cell,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .width(140.dp)
                            .padding(horizontal = 10.dp),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Inline formatting
// ---------------------------------------------------------------------------

@Composable
fun InlineMarkdown(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)? = null,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val annotated = remember(text, style, linkColor, codeBg) {
        inlineAnnotated(text, linkColor, codeBg)
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val uriHandler = LocalUriHandler.current

    Text(
        text = annotated,
        style = style,
        modifier = modifier.pointerInput(annotated) {
            detectTapGestures { offset ->
                val position = layout?.let { safeOffset(it, offset) } ?: return@detectTapGestures
                val url = annotated.getStringAnnotations("URL", position, position)
                    .firstOrNull()?.item
                    ?: return@detectTapGestures
                if (onLinkClick != null) {
                    onLinkClick(url)
                } else {
                    runCatching { uriHandler.openUri(url) }
                }
            }
        },
        onTextLayout = { layout = it },
    )
}

private fun safeOffset(layout: TextLayoutResult, offset: androidx.compose.ui.geometry.Offset): Int =
    runCatching { layout.getOffsetForPosition(offset) }.getOrDefault(0)

fun inlineAnnotated(text: String, linkColor: Color, codeBg: Color): AnnotatedString =
    buildAnnotatedString { appendInlineInto(text, linkColor, codeBg) }

private fun AnnotatedString.Builder.appendInlineInto(
    text: String,
    linkColor: Color,
    codeBg: Color,
) {
    var i = 0
    while (i < text.length) {
        val rest = text.substring(i)
        when {
            rest.startsWith("**") || rest.startsWith("__") -> {
                val marker = rest.substring(0, 2)
                val end = rest.indexOf(marker, 2)
                if (end > 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    appendInlineInto(rest.substring(2, end), linkColor, codeBg)
                    pop()
                    i += end + 2
                } else {
                    append(marker)
                    i += 2
                }
            }

            rest.startsWith("~~") -> {
                val end = rest.indexOf("~~", 2)
                if (end > 2) {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    appendInlineInto(rest.substring(2, end), linkColor, codeBg)
                    pop()
                    i += end + 2
                } else {
                    append("~")
                    i += 1
                }
            }

            rest.startsWith("`") -> {
                val end = rest.indexOf('`', 1)
                if (end > 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            background = codeBg,
                        ),
                    )
                    append(rest.substring(1, end))
                    pop()
                    i += end + 1
                } else {
                    append('`')
                    i += 1
                }
            }

            rest.startsWith("![") -> {
                val labelEnd = rest.indexOf(']')
                val urlStart = if (labelEnd > 0) rest.indexOf("](", labelEnd) else -1
                if (labelEnd > 0 && urlStart == labelEnd) {
                    val urlEnd = rest.indexOf(')', urlStart + 2)
                    if (urlEnd > 0) {
                        val alt = rest.substring(2, labelEnd)
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = MaterialThemeColorFallback.tertiary))
                        append("[image: ${alt.ifBlank { "attachment" }}]")
                        pop()
                        i += urlEnd + 1
                        continue
                    }
                }
                append(rest.substring(0, 2))
                i += 2
            }

            rest.startsWith("[") -> {
                val labelEnd = rest.indexOf(']')
                val urlStart = if (labelEnd > 0) rest.indexOf("](", labelEnd) else -1
                if (labelEnd > 0 && urlStart == labelEnd) {
                    val urlEnd = rest.indexOf(')', urlStart + 2)
                    if (urlEnd > 0) {
                        val label = rest.substring(1, labelEnd)
                        val url = rest.substring(urlStart + 2, urlEnd).trim()
                        val start = length
                        pushStyle(
                            SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                            ),
                        )
                        append(label.ifBlank { url })
                        pop()
                        addStringAnnotation("URL", url, start, length)
                        i += urlEnd + 1
                        continue
                    }
                }
                append('[')
                i += 1
            }

            rest.startsWith("$") -> {
                val end = rest.indexOf('$', 1)
                if (end > 1) {
                    pushStyle(
                        SpanStyle(
                            fontStyle = FontStyle.Italic,
                            fontFamily = FontFamily.Serif,
                            background = codeBg,
                        ),
                    )
                    append(rest.substring(1, end))
                    pop()
                    i += end + 1
                } else {
                    append('$')
                    i += 1
                }
            }

            rest.startsWith("*") || rest.startsWith("_") -> {
                val marker = rest[0]
                val end = rest.indexOf(marker, 1)
                if (end > 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    appendInlineInto(rest.substring(1, end), linkColor, codeBg)
                    pop()
                    i += end + 1
                } else {
                    append(marker)
                    i += 1
                }
            }

            else -> {
                append(rest[0])
                i += 1
            }
        }
    }
}

/** Used only for image placeholder styling; resolved from theme at composition time elsewhere. */
private object MaterialThemeColorFallback {
    val tertiary = Color(0xFF7C3AED)
}

// ---------------------------------------------------------------------------
// Code blocks
// ---------------------------------------------------------------------------

@Composable
private fun CodeBlock(language: String, code: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    val highlighted = remember(code, language) { highlight(code, language) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0D1526), RoundedCornerShape(14.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF13203A), RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = language.ifBlank { "code" }.lowercase(),
                color = Color(0xFF93A4C3),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                clipboard.setText(AnnotatedString(code))
                copied = true
            }) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = if (copied) "Copied" else "Copy code",
                    tint = Color(0xFF93A4C3),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Text(
                text = highlighted,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                ),
                color = Color(0xFFDCE6F5),
                modifier = Modifier.padding(14.dp),
                softWrap = false,
            )
        }
    }
}

private val keywords = mapOf(
    "kotlin" to setOf(
        "fun", "val", "var", "class", "object", "interface", "data", "sealed", "enum", "when",
        "if", "else", "for", "while", "return", "import", "package", "private", "public",
        "internal", "override", "suspend", "null", "true", "false", "this", "it", "in", "is",
        "as", "try", "catch", "finally", "throw", "by", "companion", "init", "constructor",
    ),
    "java" to setOf(
        "class", "interface", "enum", "public", "private", "protected", "static", "final",
        "void", "int", "long", "double", "float", "boolean", "if", "else", "for", "while",
        "return", "new", "null", "true", "false", "import", "package", "try", "catch",
    ),
    "python" to setOf(
        "def", "class", "import", "from", "as", "return", "if", "elif", "else", "for", "while",
        "in", "not", "and", "or", "None", "True", "False", "try", "except", "finally", "with",
        "lambda", "yield", "async", "await", "pass", "break", "continue", "raise",
    ),
    "javascript" to setOf(
        "const", "let", "var", "function", "return", "if", "else", "for", "while", "class",
        "extends", "new", "this", "null", "undefined", "true", "false", "async", "await",
        "import", "export", "from", "try", "catch", "finally", "throw", "=>",
    ),
    "typescript" to setOf(
        "const", "let", "var", "function", "return", "if", "else", "for", "while", "class",
        "interface", "type", "extends", "implements", "new", "this", "null", "undefined",
        "true", "false", "async", "await", "import", "export", "from", "public", "private",
    ),
    "sql" to setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set", "delete",
        "create", "table", "drop", "alter", "join", "left", "right", "inner", "outer", "on",
        "group", "by", "order", "having", "limit", "and", "or", "not", "null", "as",
    ),
    "bash" to setOf(
        "if", "then", "else", "fi", "for", "do", "done", "while", "case", "esac", "function",
        "return", "export", "echo", "cd", "sudo",
    ),
    "json" to emptySet(),
    "xml" to emptySet(),
)

private fun highlight(code: String, language: String): AnnotatedString {
    val lang = language.lowercase().substringBefore(' ').ifBlank { "text" }
    val keywordSet = keywords[lang]?.map { it.lowercase() }?.toSet().orEmpty()
    val default = Color(0xFFDCE6F5)
    val keywordColor = Color(0xFF93C5FD)
    val stringColor = Color(0xFF86EFAC)
    val commentColor = Color(0xFF64748B)
    val numberColor = Color(0xFFFCA5A5)

    return buildAnnotatedString {
        var i = 0
        val text = code
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\n' -> {
                    append(c)
                    i += 1
                }

                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> {
                    val end = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    pushStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic))
                    append(text.substring(i, end))
                    pop()
                    i = end
                }

                c == '#' && (lang == "python" || lang == "bash" || lang == "yaml") -> {
                    val end = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    pushStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic))
                    append(text.substring(i, end))
                    pop()
                    i = end
                }

                c == '"' || c == '\'' || c == '`' -> {
                    val quote = c
                    var end = i + 1
                    while (end < text.length) {
                        if (text[end] == '\\') {
                            end += 2
                            continue
                        }
                        if (text[end] == quote) {
                            end += 1
                            break
                        }
                        if (text[end] == '\n') break
                        end += 1
                    }
                    pushStyle(SpanStyle(color = stringColor))
                    append(text.substring(i, end.coerceAtMost(text.length)))
                    pop()
                    i = end.coerceAtMost(text.length)
                }

                c.isDigit() -> {
                    var end = i
                    while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '.' || text[end] == '_')) {
                        end += 1
                    }
                    pushStyle(SpanStyle(color = numberColor))
                    append(text.substring(i, end))
                    pop()
                    i = end
                }

                c.isLetter() || c == '_' -> {
                    var end = i
                    while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_' || text[end] == '-')) {
                        end += 1
                    }
                    val word = text.substring(i, end)
                    if (word.lowercase() in keywordSet) {
                        pushStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.Medium))
                        append(word)
                        pop()
                    } else {
                        pushStyle(SpanStyle(color = default))
                        append(word)
                        pop()
                    }
                    i = end
                }

                else -> {
                    append(c)
                    i += 1
                }
            }
        }
    }
}

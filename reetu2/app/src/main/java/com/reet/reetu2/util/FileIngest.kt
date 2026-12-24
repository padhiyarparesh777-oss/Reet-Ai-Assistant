package com.reet.reetu2.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.reet.reetu2.core.Attachment
import com.reet.reetu2.core.AttachmentKind
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Turns picked files into [Attachment]s: extracts readable text for the model
 * and prepares images for vision providers.
 */
object FileIngest {

    private const val MAX_TEXT_CHARS = 60_000
    private const val MAX_IMAGE_EDGE = 1024

    fun kindFor(mime: String, name: String): AttachmentKind {
        val lower = name.lowercase()
        val cleanMime = mime.lowercase()
        return when {
            cleanMime.startsWith("image/") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp") -> AttachmentKind.IMAGE
            cleanMime == "application/pdf" || lower.endsWith(".pdf") -> AttachmentKind.PDF
            cleanMime.startsWith("audio/") || lower.endsWith(".mp3") || lower.endsWith(".wav") ||
                lower.endsWith(".m4a") || lower.endsWith(".ogg") || lower.endsWith(".aac") -> AttachmentKind.AUDIO
            cleanMime.startsWith("video/") || lower.endsWith(".mp4") || lower.endsWith(".mov") ||
                lower.endsWith(".mkv") || lower.endsWith(".webm") -> AttachmentKind.VIDEO
            lower.endsWith(".docx") || lower.endsWith(".doc") -> AttachmentKind.DOCUMENT
            lower.endsWith(".xlsx") || lower.endsWith(".xls") || lower.endsWith(".csv") ||
                cleanMime.contains("spreadsheet") -> AttachmentKind.SPREADSHEET
            isPlainText(cleanMime, lower) -> AttachmentKind.TEXT
            else -> AttachmentKind.OTHER
        }
    }

    private fun isPlainText(cleanMime: String, lowerName: String): Boolean =
        cleanMime.startsWith("text/") ||
            cleanMime == "application/json" ||
            cleanMime == "application/xml" ||
            lowerName.endsWith(".txt") ||
            lowerName.endsWith(".md") ||
            lowerName.endsWith(".json") ||
            lowerName.endsWith(".xml") ||
            lowerName.endsWith(".kt") ||
            lowerName.endsWith(".java") ||
            lowerName.endsWith(".py") ||
            lowerName.endsWith(".js") ||
            lowerName.endsWith(".ts") ||
            lowerName.endsWith(".yaml") ||
            lowerName.endsWith(".yml")

    suspend fun inspect(context: Context, uri: Uri, fallbackName: String = "attachment"): Attachment =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            var name = fallbackName
            var size = 0L
            runCatching {
                resolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIndex >= 0) cursor.getString(nameIndex)?.let { name = it }
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                    }
                }
            }
            val mime = resolver.getType(uri) ?: guessMime(name)
            val kind = kindFor(mime, name)

            // Copy into app storage so previews, re-sends and library entries keep
            // working after a reboot or when the source provider revokes access.
            val local = runCatching { copyToAppStorage(context, uri, name) }.getOrNull()
            val finalUri = local?.absolutePath ?: uri.toString()
            val finalSize = local?.length()?.takeIf { it > 0 } ?: size

            val text = if (
                kind == AttachmentKind.IMAGE ||
                kind == AttachmentKind.AUDIO ||
                kind == AttachmentKind.VIDEO ||
                kind == AttachmentKind.OTHER
            ) {
                ""
            } else {
                val readUri = local?.let { Uri.fromFile(it) } ?: uri
                runCatching { extractText(context, readUri, kind, name) }.getOrDefault("")
            }
            Attachment(
                kind = kind,
                uri = finalUri,
                name = name,
                mime = mime,
                sizeBytes = finalSize,
                extractedText = text,
            )
        }

    private fun copyToAppStorage(context: Context, uri: Uri, name: String): File {
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80).ifBlank { "attachment" }
        val target = File(dir, "${System.currentTimeMillis()}_$safe")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open the selected file.")
        input.use { source -> target.outputStream().use { sink -> source.copyTo(sink) } }
        return target
    }

    fun extractText(context: Context, uri: Uri, kind: AttachmentKind, name: String): String {
        val resolver = context.contentResolver
        return when (kind) {
            AttachmentKind.PDF -> {
                PDFBoxResourceLoader.init(context.applicationContext)
                resolver.openInputStream(uri)?.use { stream ->
                    PDDocument.load(stream).use { document ->
                        PDFTextStripper().getText(document).take(MAX_TEXT_CHARS)
                    }
                }.orEmpty()
            }
            AttachmentKind.DOCUMENT -> docxText(resolver.openInputStream(uri))
            AttachmentKind.SPREADSHEET -> if (name.lowercase().endsWith(".csv")) {
                resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(MAX_TEXT_CHARS) }.orEmpty()
            } else {
                xlsxText(resolver.openInputStream(uri))
            }
            AttachmentKind.TEXT ->
                resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(MAX_TEXT_CHARS) }.orEmpty()
            AttachmentKind.IMAGE, AttachmentKind.AUDIO, AttachmentKind.VIDEO, AttachmentKind.OTHER -> ""
        }
    }

    /** Downscaled JPEG data URI for vision models, or null if unreadable. */
    suspend fun toDataUri(context: Context, attachment: Attachment): String? = withContext(Dispatchers.IO) {
        if (attachment.kind != AttachmentKind.IMAGE) return@withContext null
        val uri = Uri.parse(attachment.uri)
        val bytes = runCatching {
            if (attachment.uri.startsWith("/") || attachment.uri.startsWith("file://")) {
                File(attachment.uri.removePrefix("file://")).readBytes()
            } else {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
        }.getOrNull() ?: return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while ((bounds.outWidth / sample) > MAX_IMAGE_EDGE * 2 || (bounds.outHeight / sample) > MAX_IMAGE_EDGE * 2) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return@withContext null

        val scale = minOf(
            1f,
            MAX_IMAGE_EDGE.toFloat() / decoded.width,
            MAX_IMAGE_EDGE.toFloat() / decoded.height,
        )
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            decoded
        }
        val output = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, output)
        val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        "data:image/jpeg;base64,$encoded"
    }

    fun displayName(context: Context, uri: Uri): String {
        var name = "attachment"
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index)?.let { name = it }
                }
            }
        }
        return name
    }

    private fun docxText(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return runCatching {
            var result = ""
            ZipInputStream(stream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        result = xmlToText(zip.readBytes().toString(Charsets.UTF_8))
                        break
                    }
                    entry = zip.nextEntry
                }
            }
            result
        }.getOrDefault("")
    }

    private fun xlsxText(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return runCatching {
            var shared: String? = null
            var sheet: String? = null
            ZipInputStream(stream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    when {
                        entry.name == "xl/sharedStrings.xml" -> shared = zip.readBytes().toString(Charsets.UTF_8)
                        entry.name.startsWith("xl/worksheets/sheet1") ->
                            sheet = zip.readBytes().toString(Charsets.UTF_8)
                    }
                    entry = zip.nextEntry
                }
            }
            val strings = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                .findAll(shared.orEmpty())
                .map { it.groupValues[1] }
                .toList()
            val values = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                .findAll(sheet.orEmpty())
                .map { it.groupValues[1] }
                .toList()
            buildString {
                if (strings.isNotEmpty()) appendLine(strings.joinToString("\t"))
                values.chunked(8).forEach { row -> appendLine(row.joinToString("\t")) }
            }.take(MAX_TEXT_CHARS)
        }.getOrDefault("")
    }

    private fun xmlToText(xml: String): String {
        val withBreaks = xml
            .replace("</w:p>", "\n")
            .replace("<w:tab/>", "\t")
            .replace("<w:br/>", "\n")
        return Regex("<[^>]+>").replace(withBreaks, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
            .take(MAX_TEXT_CHARS)
    }

    private fun guessMime(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".txt") || lower.endsWith(".md") -> "text/plain"
            lower.endsWith(".csv") -> "text/csv"
            lower.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            lower.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            lower.endsWith(".mp3") -> "audio/mpeg"
            lower.endsWith(".wav") -> "audio/wav"
            else -> "application/octet-stream"
        }
    }
}

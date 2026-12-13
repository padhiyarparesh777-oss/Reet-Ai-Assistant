package com.reet.assistant.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class AttachedDocument(
    val name: String,
    val fullText: String,
    val chunks: List<String>,
    val originalBytes: Long,
)

data class AttachedImage(
    val name: String,
    val mimeType: String,
    val base64Data: String,
    val previewBitmap: Bitmap,
    val sizeKb: Int,
)

object DocumentChunker {
    fun splitIntoChunks(
        rawText: String,
        chunkSize: Int = 700,
        overlap: Int = 100,
    ): List<String> {
        val clean = rawText.replace(Regex("""\r\n?"""), "\n").trim()
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= chunkSize) return listOf(clean)

        val step = (chunkSize - overlap).coerceAtLeast(100)
        val chunks = mutableListOf<String>()
        var start = 0
        while (start < clean.length) {
            val end = (start + chunkSize).coerceAtMost(clean.length)
            chunks.add(clean.substring(start, end).trim())
            if (end >= clean.length) break
            start += step
        }
        return chunks
    }

    fun retrieveTopChunks(
        query: String,
        chunks: List<String>,
        limit: Int = 4,
    ): List<String> {
        if (chunks.size <= limit) return chunks
        val queryTokens = MemoryEngine.extractKeywords(query)
            .split(" ")
            .filter { it.isNotBlank() }
            .toSet()

        if (queryTokens.isEmpty()) return chunks.take(limit)

        return chunks
            .mapIndexed { idx, chunk ->
                val chunkTokens = MemoryEngine.extractKeywords(chunk)
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .toSet()
                val overlap = queryTokens.intersect(chunkTokens).size
                Triple(idx, chunk, overlap)
            }
            .sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenBy { it.first })
            .take(limit)
            .sortedBy { it.first }
            .map { it.second }
    }
}

object DocumentProcessor {
    @Volatile
    private var pdfInitialized = false

    fun readDocumentFromUri(context: Context, uri: Uri): AttachedDocument {
        val resolver = context.contentResolver
        var fileName = "document.txt"
        var fileSize = 0L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    fileName = cursor.getString(0) ?: fileName
                    fileSize = cursor.getLong(1)
                }
            }

        val rawBytes = resolver.openInputStream(uri)?.use { input ->
            val maxBytes = 6 * 1024 * 1024 // 6 MB cap
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (total < maxBytes) {
                val read = input.read(buf)
                if (read == -1) break
                out.write(buf, 0, read)
                total += read
            }
            out.toByteArray()
        } ?: throw IllegalStateException("Could not open selected file.")

        val extracted = if (fileName.endsWith(".pdf", ignoreCase = true)) {
            extractPdfText(context, rawBytes)
        } else {
            rawBytes.toString(Charsets.UTF_8).trim()
        }

        if (extracted.isBlank()) {
            throw IllegalArgumentException(
                if (fileName.endsWith(".pdf", ignoreCase = true)) {
                    "No selectable text found in PDF (it may be scanned images — use Photo/Screenshot Vision instead!)."
                } else {
                    "Selected file is empty."
                }
            )
        }

        val cappedText = extracted.take(120_000)
        return AttachedDocument(
            name = fileName,
            fullText = cappedText,
            chunks = DocumentChunker.splitIntoChunks(cappedText),
            originalBytes = if (fileSize > 0) fileSize else rawBytes.size.toLong(),
        )
    }

    private fun extractPdfText(context: Context, pdfBytes: ByteArray): String {
        if (!pdfInitialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            pdfInitialized = true
        }
        return ByteArrayInputStream(pdfBytes).use { stream ->
            PDDocument.load(stream).use { doc ->
                PDFTextStripper().getText(doc).trim()
            }
        }
    }

    fun compressImageFromUri(context: Context, uri: Uri, labelPrefix: String = "photo"): AttachedImage {
        val resolver = context.contentResolver
        var fileName = "$labelPrefix-${System.currentTimeMillis()}.jpg"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                fileName = cursor.getString(0) ?: fileName
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

        val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxDim / sample > 1600) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: throw IllegalArgumentException("Unable to decode selected image.")

        val scaled = scaleBitmapIfNeeded(decoded, 1024)
        val jpegBytes = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            out.toByteArray()
        }
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        return AttachedImage(
            name = fileName,
            mimeType = "image/jpeg",
            base64Data = b64,
            previewBitmap = scaled,
            sizeKb = (jpegBytes.size / 1024).coerceAtLeast(1),
        )
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = max(w, h)
        if (longest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val targetW = (w * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}

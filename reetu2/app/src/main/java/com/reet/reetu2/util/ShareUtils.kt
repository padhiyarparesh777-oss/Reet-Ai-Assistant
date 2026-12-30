package com.reet.reetu2.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.File

/** Copies, shares and exports chat content through the Android share sheet. */
object ShareUtils {

    fun copyToClipboard(context: Context, label: String, text: String) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun shareText(context: Context, subject: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareFile(context: Context, file: File, mime: String, subject: String) {
        val uri = uriFor(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun exportTxt(context: Context, title: String, text: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "${safeName(title)}.txt")
        file.writeText(text)
        return file
    }

    fun exportMarkdown(context: Context, title: String, text: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "${safeName(title)}.md")
        file.writeText(text)
        return file
    }

    /**
     * Renders text to a PDF with [PdfDocument], paginating at blank lines.
     * No external PDF library is needed for export.
     */
    fun exportPdf(context: Context, title: String, body: String): File {
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f
        val contentWidth = (pageWidth - margin * 2).toInt()

        val titlePaint = TextPaint().apply {
            color = Color.BLACK
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
        }
        val bodyPaint = TextPaint().apply {
            color = Color.rgb(30, 41, 59)
            textSize = 11f
            isAntiAlias = true
        }

        val chunks = paginate(body, contentWidth, bodyPaint, availableHeight = pageHeight - 150)
        chunks.forEachIndexed { index, chunk ->
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create(),
            )
            val canvas = page.canvas
            canvas.drawText(title.take(60), margin, margin + 10f, titlePaint)
            if (index == 0) {
                canvas.drawText("Generated with Reetu2.0", margin, margin + 28f, bodyPaint)
            }
            val layout = StaticLayout.Builder
                .obtain(chunk, 0, chunk.length, bodyPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.18f)
                .build()
            canvas.save()
            canvas.translate(margin, margin + 60f)
            layout.draw(canvas)
            canvas.restore()
            document.finishPage(page)
        }
        if (chunks.isEmpty()) {
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create(),
            )
            page.canvas.drawText(title.take(60), margin, margin + 10f, titlePaint)
            document.finishPage(page)
        }

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "${safeName(title)}.pdf")
        file.outputStream().use { document.writeTo(it) }
        document.close()
        return file
    }

    private fun paginate(text: String, width: Int, paint: TextPaint, availableHeight: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val pages = mutableListOf<String>()
        var remaining = text
        while (remaining.isNotEmpty()) {
            val layout = StaticLayout.Builder
                .obtain(remaining, 0, remaining.length, paint, width)
                .setLineSpacing(0f, 1.18f)
                .build()
            if (layout.height <= availableHeight || remaining.length < 400) {
                pages.add(remaining)
                break
            }
            var lastLine = layout.getLineForVertical(availableHeight)
            if (lastLine < 1) lastLine = 1
            var cut = layout.getLineEnd(lastLine)
            if (cut <= 0 || cut >= remaining.length) cut = remaining.length
            pages.add(remaining.substring(0, cut))
            remaining = remaining.substring(cut)
        }
        return pages
    }

    private fun safeName(title: String): String {
        val clean = title.replace(Regex("""[^A-Za-z0-9 _-]"""), "").trim().ifBlank { "reet-chat" }
        return clean.take(48).replace(' ', '-')
    }
}

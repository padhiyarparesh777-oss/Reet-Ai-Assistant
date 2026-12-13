package com.reet.assistant.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

data class ParsedImageMessage(
    val textWithoutTags: String,
    val imagePath: String? = null,
    val caption: String = "",
)

object ImageMessageParser {
    private val TAG_REGEX = Regex("""\[\[REET_IMAGE:([^|\]]+)(?:\|([^\]]*))?\]\]""")

    fun formatTag(filePath: String, caption: String): String {
        val safeCaption = caption.replace("]", "").replace("|", " ").trim()
        return "[[REET_IMAGE:$filePath|$safeCaption]]"
    }

    fun parse(content: String): ParsedImageMessage {
        val match = TAG_REGEX.find(content) ?: return ParsedImageMessage(textWithoutTags = content)
        val path = match.groupValues[1].trim()
        val caption = match.groupValues.getOrNull(2)?.trim().orEmpty()
        val cleanedText = content.replace(match.value, "").trim()
        return ParsedImageMessage(
            textWithoutTags = cleanedText,
            imagePath = path.takeIf { it.isNotBlank() },
            caption = caption,
        )
    }
}

object ImagePromptDetector {
    private val CODE_OR_HOWTO_GUARD = Regex(
        """\b(code|python|kotlin|java|javascript|html|css|script|function|api|how\s+to|kaise\s+banate|explain|tutorial)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val EN_GENERATE_PREFIX = Regex(
        """^(?:please\s+)?(?:can\s+you\s+)?(?:generate|create|make|render|design|draw|paint)\s+(?:an?\s+)?(?:ai\s+)?(?:image|photo|pic|picture|wallpaper|art|illustration|logo|portrait|poster)?\s*(?:of|for|about|showing|:)?\s*(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val HI_BEFORE_NOUN = Regex(
        """^(?:please\s+)?(?:mujhe\s+)?(?:mere\s+liye\s+)?(?:ek\s+)?(.+?)\s+(?:ki|ka|ke)?\s*(?:photo|image|pic|picture|tasveer|wallpaper|art|drawing)\s+(?:banao|bana\s+do|banado|generate\s+karo|create\s+karo|bana\s+de)(?:\s+na)?[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val HI_AFTER_NOUN = Regex(
        """^(?:please\s+)?(?:ek\s+)?(?:photo|image|pic|picture|tasveer|wallpaper|art)\s+(?:banao|bana\s+do|banado|generate\s+karo|create\s+karo)\s*(?:of|for|jis\s*me|jisme|:|-)?\s*(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    fun extractImagePrompt(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("/imagine", ignoreCase = true)) {
            val rest = trimmed.removeRange(0, 8).trim().trimStart(':', '-', ' ')
            return rest.takeIf { it.length >= 2 }
        }

        if (CODE_OR_HOWTO_GUARD.containsMatchIn(trimmed)) {
            return null
        }

        val candidate = when {
            HI_BEFORE_NOUN.matches(trimmed) -> HI_BEFORE_NOUN.find(trimmed)?.groupValues?.getOrNull(1)
            HI_AFTER_NOUN.matches(trimmed) -> HI_AFTER_NOUN.find(trimmed)?.groupValues?.getOrNull(1)
            EN_GENERATE_PREFIX.matches(trimmed) -> {
                val lower = trimmed.lowercase()
                val explicitVisual = listOf("image", "photo", "pic", "picture", "wallpaper", "art", "illustration", "logo", "portrait", "poster", "draw ", "paint ")
                    .any { lower.contains(it) }
                if (!explicitVisual) null else EN_GENERATE_PREFIX.find(trimmed)?.groupValues?.getOrNull(1)
            }
            else -> null
        } ?: return null

        val cleaned = candidate
            .trim()
            .trim('"', '\'', '.', '!', '?')
            .replace(Regex("""^(?:ek|an?|the|of|for)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()

        return cleaned.takeIf { it.length >= 3 }
    }
}

object ImageGenClient {
    suspend fun generateImageToLocalFile(
        context: Context,
        prompt: String,
    ): File = withContext(Dispatchers.IO) {
        val encodedPrompt = URLEncoder.encode(prompt.trim(), "UTF-8").replace("+", "%20")
        val seed = Random.nextInt(1, 999_999)
        val urlString = "https://image.pollinations.ai/prompt/$encodedPrompt?width=768&height=768&nologo=true&seed=$seed"

        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Reet-AI-Android/1.0")
        }

        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw IllegalStateException(
                    OpenAiSseParser.parseRateLimitMessage(errText, code, "Free Image AI")
                )
            }

            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.isEmpty() || BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null) {
                throw IllegalStateException("Generated output was not a valid image. Please try another prompt.")
            }

            val outDir = File(context.filesDir, "generated_images").apply { mkdirs() }
            val outFile = File(outDir, "reet_img_${System.currentTimeMillis()}.jpg")
            outFile.writeBytes(bytes)
            outFile
        } finally {
            conn.disconnect()
        }
    }

    suspend fun saveImageFileToGallery(
        context: Context,
        imagePath: String,
        caption: String,
    ): String = withContext(Dispatchers.IO) {
        val source = File(imagePath)
        require(source.exists()) { "Image file no longer exists on device." }

        val slug = caption.lowercase()
            .replace(Regex("""[^a-z0-9]+"""), "_")
            .trim('_')
            .take(28)
            .ifBlank { "reet_art" }
        val fileName = "${slug}_${System.currentTimeMillis()}.jpg"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Reet AI")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Could not create MediaStore entry in Gallery.")

        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                source.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("Could not write image to Gallery.")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            "Pictures/Reet AI/$fileName"
        } catch (e: Exception) {
            resolver.delete(itemUri, null, null)
            throw e
        }
    }

    fun getShareableUri(context: Context, imagePath: String): Uri? {
        val file = File(imagePath)
        if (!file.exists()) return null
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}

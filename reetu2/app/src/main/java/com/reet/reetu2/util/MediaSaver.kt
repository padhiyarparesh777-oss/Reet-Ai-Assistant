package com.reet.reetu2.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.Locale

/** Saves generated or downloaded images so other apps can open them. */
object MediaSaver {

    /** Inserts into the shared Pictures collection (API 29+), else app storage. */
    fun saveImage(context: Context, bytes: ByteArray, displayName: String, mime: String = "image/png"): String {
        val requested = mime.lowercase(Locale.ROOT)
        val normalized = when (requested) {
            "image/jpg", "image/pjpeg" -> "image/jpeg"
            else -> if (requested.startsWith("image/")) requested else "image/png"
        }
        val extension = when (normalized) {
            "image/jpeg" -> "jpg"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/heic", "image/heif" -> "heic"
            "image/svg+xml" -> "svg"
            else -> "png"
        }
        val base = displayName
            .substringBeforeLast('.')
            .replace(Regex("""[^A-Za-z0-9 _-]"""), "")
            .trim()
            .take(60)
            .ifBlank { "reet-image" }
        val name = "$base.$extension"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, normalized)
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Reetu2.0")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return saveToAppFolder(context, bytes, name)
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri.toString()
        }
        return saveToAppFolder(context, bytes, name)
    }

    fun saveToAppFolder(context: Context, bytes: ByteArray, name: String): String {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "images")
        dir.mkdirs()
        val file = File(dir, name)
        file.writeBytes(bytes)
        return file.absolutePath
    }

    /** Saves any file into the shared Downloads collection (API 29+). */
    fun saveDocument(context: Context, bytes: ByteArray, name: String, mime: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Reetu2.0")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return saveToAppFolder(context, bytes, name)
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri.toString()
        }
        return saveToAppFolder(context, bytes, name)
    }

    /** Copies a picked/generated file into app storage and returns the new path. */
    fun cacheBytes(context: Context, bytes: ByteArray, name: String, folder: String = "images"): File {
        val dir = File(context.filesDir, folder).apply { mkdirs() }
        val file = File(dir, name)
        file.writeBytes(bytes)
        return file
    }
}

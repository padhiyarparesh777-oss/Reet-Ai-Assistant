package com.reet.reetu2.voice

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Unpacks the bundled Mithi v1 Edge ONNX models, SentencePiece files, Misaki English
 * dictionaries, and eSpeak-NG data directory from APK assets into app-internal storage
 * once cleanly using a version stamp so warm-ups stay near-instant afterwards.
 */
object MithiAssetManager {

    private const val ASSET_PREFIX = "mithi"
    private const val STAMP_NAME = ".mithi_v1_edge_ready_2"

    data class MithiRuntimePaths(
        val rootDir: File,
        val espeakDataDir: File,
        val uncompressedBytes: Long,
    ) {
        fun file(name: String): File = File(rootDir, name)
    }

    private val GZIPPED_FILES = listOf(
        "bert.onnx.mgz" to "bert.onnx",
        "decoder.onnx.mgz" to "decoder.onnx",
        "reader.onnx.mgz" to "reader.onnx",
        "writer_kv.onnx.mgz" to "writer_kv.onnx",
        "writer_mem.onnx.mgz" to "writer_mem.onnx",
        "depth.bin.mgz" to "depth.bin",
        "spiece.model.mgz" to "spiece.model",
        "old2new.npy.mgz" to "old2new.npy",
        "us_gold.json.mgz" to "us_gold.json",
        "us_silver.json.mgz" to "us_silver.json",
    )

    private val PLAIN_FILES = listOf(
        "depth.json",
        "mithi.json",
        "voices.json",
    )

    private val lock = Any()

    fun ensureExtracted(context: Context): MithiRuntimePaths {
        synchronized(lock) {
            val root = File(context.filesDir, "mithi_v1_edge")
            val espeakDir = File(root, "espeak-ng-data")
            val stamp = File(root, STAMP_NAME)

            val allPresent = stamp.isFile &&
                GZIPPED_FILES.all { (_, dst) -> File(root, dst).let { it.isFile && it.length() > 0L } } &&
                PLAIN_FILES.all { name -> File(root, name).let { it.isFile && it.length() > 0L } } &&
                File(espeakDir, "phontab").isFile

            if (allPresent) {
                return MithiRuntimePaths(root, espeakDir, totalFileBytes(root))
            }

            if (!root.exists()) root.mkdirs()
            val assets = context.assets

            for ((gzName, outName) in GZIPPED_FILES) {
                val target = File(root, outName)
                val tmp = File(root, "$outName.tmp")
                assets.open("$ASSET_PREFIX/$gzName").use { raw ->
                    GZIPInputStream(BufferedInputStream(raw, 32 * 1024)).use { gz ->
                        BufferedOutputStream(FileOutputStream(tmp), 64 * 1024).use { out ->
                            gz.copyTo(out, 64 * 1024)
                        }
                    }
                }
                if (target.exists()) target.delete()
                check(tmp.renameTo(target)) { "Failed renaming $tmp -> $target" }
            }

            for (plainName in PLAIN_FILES) {
                val target = File(root, plainName)
                val tmp = File(root, "$plainName.tmp")
                assets.open("$ASSET_PREFIX/$plainName").use { inp ->
                    BufferedOutputStream(FileOutputStream(tmp), 32 * 1024).use { out ->
                        inp.copyTo(out, 32 * 1024)
                    }
                }
                if (target.exists()) target.delete()
                check(tmp.renameTo(target)) { "Failed renaming $tmp -> $target" }
            }

            espeakDir.deleteRecursively()
            espeakDir.mkdirs()
            val canonicalBase = espeakDir.canonicalPath
            assets.open("$ASSET_PREFIX/espeak-ng-data.zip").use { raw ->
                ZipInputStream(BufferedInputStream(raw, 32 * 1024)).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) continue
                        val outFile = File(espeakDir, entry.name)
                        val canonTarget = outFile.canonicalPath
                        check(canonTarget.startsWith(canonicalBase + File.separator)) {
                            "Blocked unsafe zip entry: ${entry.name}"
                        }
                        outFile.parentFile?.mkdirs()
                        BufferedOutputStream(FileOutputStream(outFile), 16 * 1024).use { out ->
                            zip.copyTo(out, 16 * 1024)
                        }
                    }
                }
            }

            stamp.writeText("ready\n")
            return MithiRuntimePaths(root, espeakDir, totalFileBytes(root))
        }
    }

    private fun totalFileBytes(dir: File): Long {
        var sum = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) sum += f.length() }
        return sum
    }
}

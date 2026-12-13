package com.reet.assistant.engine

import android.content.Context
import java.io.File

data class ModelPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val sizeLabel: String,
    val fileName: String,
    val downloadUrl: String,
)

object ModelPresets {
    const val GEMINI_API_KEY_URL = "https://aistudio.google.com/apikey"

    val OFFLINE_PRESETS = listOf(
        ModelPreset(
            id = "gemma-3-1b",
            name = "Google Gemma 3 1B (Q4_K_M)",
            subtitle = "Google open-weights Gemini-family model • Best balance for 6–8 GB RAM",
            sizeLabel = "769 MB",
            fileName = "gemma-3-1b-it-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf",
        ),
        ModelPreset(
            id = "qwen-2.5-0.5b",
            name = "Qwen 2.5 0.5B Instruct (Q4_K_M)",
            subtitle = "Fastest offline speed • Great Hinglish/English for 4 GB+ RAM",
            sizeLabel = "469 MB",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
        ),
        ModelPreset(
            id = "qwen-2.5-1.5b",
            name = "Qwen 2.5 1.5B Instruct (Q4_K_M)",
            subtitle = "Smarter coding & reasoning • Needs 6–8 GB+ RAM",
            sizeLabel = "1.07 GB",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        ),
    )

    fun listSavedModels(context: Context): List<File> {
        val dir = File(context.filesDir, "models")
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles { file ->
            file.isFile && file.name.endsWith(".gguf", ignoreCase = true)
        }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }
}

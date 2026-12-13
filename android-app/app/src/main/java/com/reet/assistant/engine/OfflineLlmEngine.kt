package com.reet.assistant.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import com.arm.aichat.isModelLoaded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class OfflineLlmEngine(private val context: Context) {
    private val engine: InferenceEngine by lazy {
        AiChat.getInferenceEngine(context.applicationContext)
    }

    val stateFlow get() = engine.state

    var loadedModelPath: String? = null
        private set

    private suspend fun awaitInitializedOrReset() {
        val current = engine.state.first {
            it !is InferenceEngine.State.Uninitialized &&
                it !is InferenceEngine.State.Initializing
        }
        when (current) {
            is InferenceEngine.State.Initialized -> Unit
            is InferenceEngine.State.ModelReady,
            is InferenceEngine.State.Error -> engine.cleanUp()
            else -> throw IllegalStateException("Engine busy in state: ${current::class.simpleName}")
        }
    }

    suspend fun loadWithSystemPrompt(modelPath: String, systemPrompt: String) =
        withContext(Dispatchers.IO) {
            val file = File(modelPath)
            require(file.exists() && file.isFile) { "Model file not found at $modelPath" }
            require(hasGgufHeader(file)) { "Selected file is not a valid GGUF model." }

            awaitInitializedOrReset()
            engine.loadModel(file.absolutePath)
            if (systemPrompt.isNotBlank()) {
                engine.setSystemPrompt(systemPrompt)
            }
            loadedModelPath = file.absolutePath
        }

    fun generateStream(prompt: String, predictLength: Int = 512): Flow<String> {
        return engine.sendUserPrompt(prompt, predictLength)
    }

    fun isReady(): Boolean = engine.state.value.isModelLoaded

    fun unloadIfLoaded() {
        val state = engine.state.value
        if (state is InferenceEngine.State.ModelReady || state is InferenceEngine.State.Error) {
            engine.cleanUp()
        }
        loadedModelPath = null
    }

    fun destroy() {
        engine.destroy()
    }

    suspend fun importModelFromUri(uri: Uri): File = withContext(Dispatchers.IO) {
        val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
        val fileName = resolveFileName(uri)
        val safeName = if (fileName.endsWith(".gguf", ignoreCase = true)) {
            fileName
        } else {
            "$fileName.gguf"
        }
        val targetFile = File(modelsDir, safeName)
        val tempFile = File(modelsDir, "$safeName.part")

        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tempFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Unable to read selected file.")

        if (!hasGgufHeader(tempFile)) {
            tempFile.delete()
            throw IllegalArgumentException("Selected file does not have a valid GGUF header.")
        }
        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
        targetFile
    }

    private fun resolveFileName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) {
                        return name.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                    }
                }
            }
        return "reet-model-${System.currentTimeMillis()}.gguf"
    }

    companion object {
        fun hasGgufHeader(file: File): Boolean {
            if (!file.exists() || file.length() < 4) return false
            val header = ByteArray(4)
            file.inputStream().use { input ->
                if (input.read(header) < 4) return false
            }
            return header[0] == 'G'.code.toByte() &&
                header[1] == 'G'.code.toByte() &&
                header[2] == 'U'.code.toByte() &&
                header[3] == 'F'.code.toByte()
        }
    }
}

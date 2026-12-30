package com.reet.reetu2.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.ReetApp
import com.reet.reetu2.ai.ImageGenerator
import com.reet.reetu2.ai.ImageOutcome
import com.reet.reetu2.core.AspectRatio
import com.reet.reetu2.core.ImageProviderType
import com.reet.reetu2.core.ImageQuality
import com.reet.reetu2.core.ImageStyle
import com.reet.reetu2.core.LibraryItem
import com.reet.reetu2.core.LibraryKind
import com.reet.reetu2.util.MediaSaver
import com.reet.reetu2.util.ShareUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ImageUiState(
    val prompt: String = "",
    val style: ImageStyle = ImageStyle.NONE,
    val aspect: AspectRatio = AspectRatio.SQUARE,
    val quality: ImageQuality = ImageQuality.STANDARD,
    val generating: Boolean = false,
    val resultFile: String? = null,
    val resultPrompt: String = "",
    val error: String? = null,
    val message: String? = null,
    val configured: Boolean = false,
    val providerLabel: String = "",
    val savedToLibrary: Boolean = false,
)

class ImageViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()
    private val _state = MutableStateFlow(ImageUiState())
    val state: StateFlow<ImageUiState> = _state.asStateFlow()

    init {
        loadConfig()
    }

    private fun loadConfig() {
        viewModelScope.launch {
            val settings = app.settingsRepository.current()
            val ready = when (settings.imageProvider) {
                ImageProviderType.NONE -> false
                ImageProviderType.OPENAI -> app.providerRepository.imageKey().isNotBlank()
                ImageProviderType.CUSTOM -> settings.imageEndpoint.isNotBlank()
            }
            _state.update {
                it.copy(
                    configured = ready,
                    providerLabel = settings.imageProvider.label,
                )
            }
        }
    }

    fun setPrompt(prompt: String) = _state.update { it.copy(prompt = prompt) }
    fun setStyle(style: ImageStyle) = _state.update { it.copy(style = style) }
    fun setAspect(aspect: AspectRatio) = _state.update { it.copy(aspect = aspect) }
    fun setQuality(quality: ImageQuality) = _state.update { it.copy(quality = quality) }
    fun dismissError() = _state.update { it.copy(error = null) }
    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun refreshConfig() = loadConfig()

    fun generate() {
        val snapshot = _state.value
        if (snapshot.generating) return
        if (snapshot.prompt.isBlank()) {
            _state.update { it.copy(error = "Describe the image you want first.") }
            return
        }
        _state.update { it.copy(generating = true, error = null, savedToLibrary = false) }
        viewModelScope.launch {
            val settings = app.settingsRepository.current()
            when (
                val outcome = app.imageGenerator.generate(
                    settings = settings,
                    prompt = snapshot.prompt,
                    style = snapshot.style,
                    aspect = snapshot.aspect,
                    quality = snapshot.quality,
                )
            ) {
                is ImageOutcome.Success -> {
                    val file = withContext(Dispatchers.IO) {
                        val dir = File(app.filesDir, "generated").apply { mkdirs() }
                        val extension = when (outcome.mime) {
                            "image/webp" -> "webp"
                            "image/jpeg" -> "jpg"
                            else -> "png"
                        }
                        val target = File(dir, "reet_${System.currentTimeMillis()}.$extension")
                        target.writeBytes(outcome.bytes)
                        target
                    }
                    _state.update {
                        it.copy(
                            generating = false,
                            resultFile = file.absolutePath,
                            resultPrompt = snapshot.prompt,
                            savedToLibrary = false,
                        )
                    }
                }

                is ImageOutcome.NotConfigured ->
                    _state.update { it.copy(generating = false, error = outcome.message) }

                is ImageOutcome.Failure ->
                    _state.update { it.copy(generating = false, error = outcome.message) }
            }
        }
    }

    fun saveToLibrary() {
        val snapshot = _state.value
        val path = snapshot.resultFile ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.libraryRepository.add(
                    LibraryItem(
                        kind = LibraryKind.GENERATED_IMAGE,
                        title = snapshot.resultPrompt.take(60).ifBlank { "Generated image" },
                        uri = path,
                        mime = if (path.endsWith(".webp")) "image/webp" else "image/png",
                        sizeBytes = File(path).length(),
                        textPreview = snapshot.resultPrompt,
                    ),
                )
            }
            _state.update { it.copy(savedToLibrary = true, message = "Saved to your library.") }
        }
    }

    fun download() {
        val snapshot = _state.value
        val path = snapshot.resultFile ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = File(path).readBytes()
                    val mime = when {
                        path.endsWith(".webp") -> "image/webp"
                        path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
                        else -> "image/png"
                    }
                    MediaSaver.saveImage(app, bytes, "reet-${System.currentTimeMillis()}", mime)
                }
            }
            _state.update {
                it.copy(
                    message = result.fold(
                        onSuccess = { "Saved to Pictures/Reetu2.0." },
                        onFailure = { "Download failed: ${it.message ?: "unknown error"}" },
                    ),
                )
            }
        }
    }

    fun share() {
        val snapshot = _state.value
        val path = snapshot.resultFile ?: return
        val mime = when {
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
            else -> "image/png"
        }
        ShareUtils.shareFile(app, File(path), mime, "Reetu2.0 image")
    }
}

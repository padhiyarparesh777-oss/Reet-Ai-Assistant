package com.reet.reetu2.ai

import android.util.Base64
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.AspectRatio
import com.reet.reetu2.core.ImageProviderType
import com.reet.reetu2.core.ImageQuality
import com.reet.reetu2.core.ImageStyle
import com.reet.reetu2.data.ProviderRepository
import org.json.JSONObject

sealed class ImageOutcome {
    data class Success(val bytes: ByteArray, val mime: String) : ImageOutcome()
    data class NotConfigured(val message: String) : ImageOutcome()
    data class Failure(val message: String) : ImageOutcome()
}

/**
 * Text-to-image through a configured provider.
 *
 * With no provider configured the caller shows [ImageOutcome.NotConfigured]
 * instead of a fake image.
 */
class ImageGenerator(private val providers: ProviderRepository) {

    suspend fun generate(
        settings: AppSettings,
        prompt: String,
        style: ImageStyle,
        aspect: AspectRatio,
        quality: ImageQuality,
    ): ImageOutcome {
        val clean = prompt.trim()
        if (clean.isEmpty()) return ImageOutcome.Failure("Describe the image you want first.")

        val provider = settings.imageProvider
        val endpoint = when (provider) {
            ImageProviderType.NONE -> return ImageOutcome.NotConfigured(
                "Image generation is off. Configure a provider in Settings → Hidden Advanced (long-press) → Web search & proxy.",
            )
            ImageProviderType.OPENAI ->
                settings.imageEndpoint.trim().ifBlank { "https://api.openai.com/v1/images/generations" }
            ImageProviderType.CUSTOM -> settings.imageEndpoint.trim()
        }
        if (endpoint.isBlank()) {
            return ImageOutcome.NotConfigured("Custom image endpoint is empty. Set it in Settings → Hidden Advanced (long-press) → Web search & proxy.")
        }

        val key = providers.imageKey()
        if (provider == ImageProviderType.OPENAI && key.isBlank()) {
            return ImageOutcome.NotConfigured("OpenAI image key missing. Add it in Settings → Hidden Advanced (long-press) → Web search & proxy.")
        }

        val finalPrompt = if (style.suffix.isBlank()) clean else "$clean, ${style.suffix}"
        val body = JSONObject()
            .put("prompt", finalPrompt)
            .put("n", 1)
            .put("size", aspect.size)
        if (provider == ImageProviderType.OPENAI) {
            body.put("model", "gpt-image-1")
            // gpt-image-1 accepts low / medium / high, not the DALL-E names.
            body.put("quality", if (quality == ImageQuality.HD) "high" else "medium")
        }

        val headers = if (key.isNotBlank()) mapOf("Authorization" to "Bearer $key") else emptyMap()
        val response = runCatching {
            JsonHttp.post(endpoint, headers, body.toString(), timeoutMs = 180_000)
        }.getOrElse {
            return ImageOutcome.Failure("Image request failed: ${it.message ?: "network error"}")
        }
        if (!response.ok) {
            return ImageOutcome.Failure(HttpSse.friendlyHttpError(response.code, response.body))
        }

        val root = runCatching { JSONObject(response.body) }.getOrElse {
            return ImageOutcome.Failure("Provider returned an unexpected response.")
        }
        val first = root.optJSONArray("data")?.optJSONObject(0)
            ?: return ImageOutcome.Failure("Provider returned no image data.")

        val base64 = first.nonNullString("b64_json")
        if (base64.isNotBlank()) {
            val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrElse {
                return ImageOutcome.Failure("Could not decode the generated image.")
            }
            return ImageOutcome.Success(bytes, "image/png")
        }

        val url = first.nonNullString("url")
        if (url.isBlank()) return ImageOutcome.Failure("Provider returned no image URL.")
        val bytes = runCatching { JsonHttp.getBytes(url) }.getOrElse {
            return ImageOutcome.Failure("Could not download the image: ${it.message ?: "network error"}")
        }
        return ImageOutcome.Success(bytes, if (url.contains(".webp")) "image/webp" else "image/png")
    }
}

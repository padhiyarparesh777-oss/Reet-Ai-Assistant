// Adapted for REET AI & JARVIS AI from MuseDive for Android (Apache-2.0).
package com.reet.reetu2.phone

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.util.Base64
import android.view.Display
import com.reet.reetu2.agent.MuseScreenshotResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * On-demand Accessibility screenshot capturer (`API 30+`, built-in for Reetu2.0 `minSdk = 33`)
 * with rate-limit backoff retry, capped longest-side JPEG encoding, and `FLAG_SECURE` awareness.
 * Captures ONLY when explicitly needed or on canvas-only/WebView screens, never polling continuously.
 */
class ReetAccessibilityScreenshotter(private val service: AccessibilityService) {
    private val executor = Executors.newSingleThreadExecutor()

    suspend fun captureJpeg(
        maxSide: Int = 768,
        quality: Double = 0.65,
    ): MuseScreenshotResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return MuseScreenshotResult.Unavailable("api_level")
        }
        var shot = takeOnce()
        if (shot is Shot.Failed && shot.code == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
            delay(RETRY_MS)
            shot = takeOnce()
        }
        return when (shot) {
            is Shot.Taken -> encode(shot.bitmap, maxSide, quality)
            is Shot.Failed -> MuseScreenshotResult.Unavailable(reasonForCode(shot.code))
        }
    }

    fun shutdown() {
        runCatching { executor.shutdownNow() }
    }

    private sealed class Shot {
        class Taken(val bitmap: Bitmap) : Shot()
        class Failed(val code: Int) : Shot()
    }

    private suspend fun takeOnce(): Shot = suspendCancellableCoroutine { cont ->
        val started = runCatching {
            service.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                executor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val buffer = result.hardwareBuffer
                        val hardware = runCatching {
                            Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                        }.getOrNull()
                        val software = hardware?.copy(Bitmap.Config.ARGB_8888, false)
                        hardware?.recycle()
                        runCatching { buffer.close() }
                        if (cont.isActive) {
                            cont.resume(
                                if (software != null) Shot.Taken(software) else Shot.Failed(-1),
                            )
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(Shot.Failed(errorCode))
                    }
                },
            )
        }.isSuccess
        if (!started && cont.isActive) {
            cont.resume(Shot.Failed(-1))
        }
    }

    private fun encode(bitmap: Bitmap, maxSide: Int, quality: Double): MuseScreenshotResult {
        val scale = minOf(1.0, maxSide.toDouble() / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1))
        val scaled = if (scale < 1.0) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, (quality * 100.0).toInt().coerceIn(25, 92), out)
        val bytes = out.toByteArray()
        val width = scaled.width
        val height = scaled.height
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return MuseScreenshotResult.Jpeg(
            bytes = bytes,
            width = width,
            height = height,
            dataUri = "data:image/jpeg;base64,$b64",
        )
    }

    private fun reasonForCode(code: Int): String = when (code) {
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "rate_limited"
        SECURE_WINDOW -> "secure_window"
        else -> "failed"
    }

    private companion object {
        const val RETRY_MS = 400L
        const val SECURE_WINDOW = 6 // ERROR_TAKE_SCREENSHOT_SECURE_WINDOW (API 34+)
    }
}

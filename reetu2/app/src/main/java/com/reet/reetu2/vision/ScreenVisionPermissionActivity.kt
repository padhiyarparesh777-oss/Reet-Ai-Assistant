package com.reet.reetu2.vision

import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Translucent consent activity requesting explicit Android MediaProjection
 * screen capture permission from the user and starting [ScreenVisionService]
 * only when consent is granted.
 */
class ScreenVisionPermissionActivity : ComponentActivity() {

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val started = ScreenVisionService.startWithConsent(
                context = applicationContext,
                resultCode = result.resultCode,
                data = data,
            )
            if (!started) {
                ScreenVisionBus.setError("Screen Vision foreground service start nahi ho payi.")
            }
        } else {
            ScreenVisionBus.resetStopped()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        ScreenVisionBus.setRequestingPermission()
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        runCatching {
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        }.onFailure { err ->
            ScreenVisionBus.setError(err.message ?: "Screen capture consent prompt unavailable.")
            finish()
        }
    }
}

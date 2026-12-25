package com.reet.reetu2.vision

import android.app.Activity
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.Base64
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.reet.reetu2.MainActivity
import com.reet.reetu2.R
import com.reet.reetu2.phone.ReetAccessibilityService
import com.reet.reetu2.phone.ReetForegroundTurnBus
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetuOrbStateBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/**
 * Foreground MediaProjection service providing real-time, consent-driven
 * screen vision frames with adaptive intervals, frame diff deduplication,
 * pause/resume/stop controls, and sensitive/protected screen privacy guards.
 */
class ScreenVisionService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var captureWidth = 540
    private var captureHeight = 1080
    private var foregroundStarted = false

    @Volatile
    private var paused = false

    @Volatile
    private var tearingDown = false

    private var lastSignature: LongArray? = null
    private var lastChangeAtMs = 0L
    private var lastPublishedAtMs = 0L
    private var frameSeq = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            if (!tearingDown) {
                teardownCaptureAndStop(errorMessage = "")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ScreenVisionBus.onPauseRequested = { pauseCapture() }
        ScreenVisionBus.onResumeRequested = { resumeCapture() }
        ScreenVisionBus.onStopRequested = { teardownCaptureAndStop("") }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ensureForeground(paused = paused, protected = false)
                teardownCaptureAndStop("")
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                if (mediaProjection == null) {
                    ensureForeground(paused = true, protected = false)
                    teardownCaptureAndStop("")
                    return START_NOT_STICKY
                }
                pauseCapture()
                return START_STICKY
            }
            ACTION_RESUME -> {
                if (mediaProjection == null) {
                    ensureForeground(paused = false, protected = false)
                    teardownCaptureAndStop("")
                    return START_NOT_STICKY
                }
                resumeCapture()
                return START_STICKY
            }
            ACTION_START -> {
                if (!ensureForeground(paused = false, protected = false)) {
                    ScreenVisionBus.setError("Screen Vision foreground service start nahi ho payi.")
                    stopSelfResult(startId)
                    return START_NOT_STICKY
                }
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    ScreenVisionBus.resetStopped()
                    stopForegroundAndSelf(startId)
                    return START_NOT_STICKY
                }
                startProjection(resultCode, resultData, startId)
                return START_STICKY
            }
            else -> {
                if (!foregroundStarted) {
                    ensureForeground(paused = true, protected = false)
                    stopForegroundAndSelf(startId)
                }
                return START_NOT_STICKY
            }
        }
    }

    private fun startProjection(resultCode: Int, resultData: Intent, startId: Int) {
        teardownProjectionResourcesOnly()
        paused = false
        tearingDown = false
        lastSignature = null
        lastChangeAtMs = System.currentTimeMillis()
        lastPublishedAtMs = 0L

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = runCatching { mpm.getMediaProjection(resultCode, resultData) }.getOrNull()
        if (projection == null) {
            ScreenVisionBus.setError("MediaProjection permission invalid ya expire ho gayi.")
            stopForegroundAndSelf(startId)
            return
        }

        val thread = HandlerThread("ReetuScreenVision").apply { start() }
        val handler = Handler(thread.looper)
        captureThread = thread
        captureHandler = handler

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = wm.currentWindowMetrics.bounds
        val rawW = metrics.width().coerceAtLeast(360)
        val rawH = metrics.height().coerceAtLeast(640)
        val scale = (ScreenCapturePolicy.MAX_CAPTURE_EDGE_PX.toFloat() / maxOf(rawW, rawH).toFloat())
            .coerceAtMost(1f)
        captureWidth = (rawW * scale).toInt().coerceAtLeast(240)
        captureHeight = (rawH * scale).toInt().coerceAtLeast(320)
        val dpi = resources.displayMetrics.densityDpi.coerceAtLeast(160)

        val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        mediaProjection = projection
        projection.registerCallback(projectionCallback, handler)

        val vd = runCatching {
            projection.createVirtualDisplay(
                "ReetuScreenVision",
                captureWidth,
                captureHeight,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler,
            )
        }.getOrNull()
        if (vd == null) {
            ScreenVisionBus.setError("Screen mirror VirtualDisplay create nahi ho paya.")
            teardownCaptureAndStop("Screen mirror VirtualDisplay create nahi ho paya.")
            return
        }
        virtualDisplay = vd
        ScreenVisionBus.setCapturingStarted(continuousObservation = true)
        updateNotification(paused = false, protected = false)
        startCaptureLoop()
    }

    private fun startCaptureLoop() {
        captureJob?.cancel()
        captureJob = serviceScope.launch {
            // Brief settle time for VirtualDisplay first frame.
            delay(280L)
            while (isActive && !tearingDown) {
                val now = System.currentTimeMillis()
                val agentActing = ReetForegroundTurnBus.state.value.busy ||
                    ReetuOrbStateBus.state.value in setOf(
                        OrbState.LISTENING,
                        OrbState.THINKING,
                        OrbState.ANALYZING_SCREEN,
                        OrbState.ACTING,
                    )
                val intervalMs = ScreenCapturePolicy.adaptiveIntervalMs(
                    sessionActive = ScreenVisionBus.state.value.continuousObservation,
                    agentActing = agentActing,
                    lastChangeAgeMs = (now - lastChangeAtMs).coerceAtLeast(0L),
                )
                ScreenVisionBus.updateAdaptiveInterval(intervalMs)

                if (!paused) {
                    sampleAndProcessLatestFrame(now, intervalMs)
                }
                delay(intervalMs)
            }
        }
    }

    private fun sampleAndProcessLatestFrame(nowMs: Long, intervalMs: Long) {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val screenInteractive = pm?.isInteractive ?: true
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val locked = runCatching { km?.isDeviceLocked == true }.getOrDefault(false)

        if (!ScreenCapturePolicy.shouldProcessFrame(ScreenVisionBus.state.value.status, screenInteractive, locked)) {
            if (locked) {
                ScreenVisionBus.setProtectedScreen("Device locked — screen sharing paused.")
                updateNotification(paused = paused, protected = true)
            }
            drainImageReader()
            return
        }

        // Accessibility sensitivity check BEFORE reading/encoding pixel data.
        val a11yContext = if (ReetAccessibilityService.isEnabled()) {
            runCatching { ReetAccessibilityService.inspectSensitivityContext() }.getOrNull()
        } else {
            null
        }
        if (a11yContext != null) {
            val sensitivity = SensitiveScreenDetector.assess(
                packageName = a11yContext.packageName,
                activityClass = a11yContext.activityClass,
                hasPasswordField = a11yContext.hasPasswordField,
                visibleLabels = a11yContext.visibleLabels,
                secureWindowDetected = a11yContext.hasSecureWindow,
                deviceLocked = locked,
            )
            if (sensitivity.isSensitive) {
                drainImageReader()
                ScreenVisionBus.setProtectedScreen(sensitivity.reason)
                updateNotification(paused = paused, protected = true)
                return
            }
        }

        val reader = imageReader ?: return
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        var rawBitmap: Bitmap? = null
        var croppedBitmap: Bitmap? = null
        try {
            rawBitmap = imageToBitmap(image) ?: return
            croppedBitmap = if (rawBitmap.width != captureWidth || rawBitmap.height != captureHeight) {
                Bitmap.createBitmap(
                    rawBitmap,
                    0,
                    0,
                    captureWidth.coerceAtMost(rawBitmap.width),
                    captureHeight.coerceAtMost(rawBitmap.height),
                )
            } else {
                rawBitmap
            }

            if (isAllZeroSecureFrame(croppedBitmap)) {
                ScreenVisionBus.setProtectedScreen(
                    "Protected / FLAG_SECURE screen active — frame hidden by Android.",
                )
                updateNotification(paused = paused, protected = true)
                return
            }

            if (ScreenVisionBus.state.value.status == ScreenVisionStatus.PROTECTED_SCREEN) {
                ScreenVisionBus.clearProtectedScreenIfActive()
                updateNotification(paused = paused, protected = false)
            }

            val signature = computeBitmapSignature(croppedBitmap)
            val changed = ScreenCapturePolicy.isMeaningfulChange(lastSignature, signature)
            val ageSinceLastPublish = nowMs - lastPublishedAtMs
            if (!changed && lastPublishedAtMs > 0L && ageSinceLastPublish < ScreenCapturePolicy.FORCE_REFRESH_AGE_MS) {
                ScreenVisionBus.recordDuplicateSkipped(intervalMs)
                return
            }

            val output = ByteArrayOutputStream()
            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, ScreenCapturePolicy.JPEG_QUALITY, output)
            val b64 = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            val dataUri = "data:image/jpeg;base64,$b64"

            lastSignature = signature
            if (changed) lastChangeAtMs = nowMs
            lastPublishedAtMs = nowMs
            frameSeq++

            ScreenVisionBus.publishFrame(
                ScreenFrameSnapshot(
                    dataUri = dataUri,
                    width = croppedBitmap.width,
                    height = croppedBitmap.height,
                    capturedAtMs = nowMs,
                    lumaSignature = signature,
                    activePackage = a11yContext?.packageName.orEmpty(),
                    activeScreenLabel = a11yContext?.activityClass.orEmpty(),
                    frameNumber = frameSeq,
                    changedFromPrevious = changed,
                ),
            )
        } finally {
            if (croppedBitmap != null && croppedBitmap !== rawBitmap) {
                runCatching { croppedBitmap.recycle() }
            }
            if (rawBitmap != null) {
                runCatching { rawBitmap.recycle() }
            }
            runCatching { image.close() }
        }
    }

    private fun drainImageReader() {
        val image = runCatching { imageReader?.acquireLatestImage() }.getOrNull() ?: return
        runCatching { image.close() }
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride.coerceAtLeast(1)
        val rowStride = plane.rowStride
        val rowPadding = (rowStride - pixelStride * image.width).coerceAtLeast(0)
        val paddedWidth = image.width + rowPadding / pixelStride
        if (paddedWidth <= 0 || image.height <= 0) return null
        buffer.rewind()
        return Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888).apply {
            copyPixelsFromBuffer(buffer)
        }
    }

    private fun isAllZeroSecureFrame(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val stepX = (w / 10).coerceAtLeast(1)
        val stepY = (h / 10).coerceAtLeast(1)
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                if (r > 0 || g > 0 || b > 0) return false
                x += stepX
            }
            y += stepY
        }
        return true
    }

    private fun computeBitmapSignature(bitmap: Bitmap): LongArray {
        val sw = 32
        val sh = 32
        val scaled = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        return try {
            val pixels = IntArray(sw * sh)
            scaled.getPixels(pixels, 0, sw, 0, 0, sw, sh)
            val luma = IntArray(pixels.size) { idx ->
                val c = pixels[idx]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                (r * 299 + g * 587 + b * 114) / 1000
            }
            ScreenCapturePolicy.computeBlockSignature(luma, sw, sh, grid = 8)
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }

    private fun pauseCapture() {
        paused = true
        drainImageReader()
        ScreenVisionBus.setPaused(true)
        updateNotification(paused = true, protected = false)
    }

    private fun resumeCapture() {
        paused = false
        lastChangeAtMs = System.currentTimeMillis()
        ScreenVisionBus.setPaused(false)
        updateNotification(paused = false, protected = false)
    }

    private fun teardownProjectionResourcesOnly() {
        captureJob?.cancel()
        captureJob = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        val proj = mediaProjection
        mediaProjection = null
        if (proj != null) {
            runCatching { proj.unregisterCallback(projectionCallback) }
            runCatching { proj.stop() }
        }
        runCatching { captureThread?.quitSafely() }
        captureThread = null
        captureHandler = null
    }

    private fun teardownCaptureAndStop(errorMessage: String) {
        if (tearingDown) return
        tearingDown = true
        teardownProjectionResourcesOnly()
        if (errorMessage.isNotBlank()) {
            ScreenVisionBus.setError(errorMessage)
        } else {
            ScreenVisionBus.resetStopped()
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        foregroundStarted = false
        stopSelf()
    }

    private fun stopForegroundAndSelf(startId: Int) {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        foregroundStarted = false
        stopSelfResult(startId)
    }

    private fun ensureForeground(paused: Boolean, protected: Boolean): Boolean {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reetu Live Screen Vision",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Unmistakable live indicator while screen sharing with Reetu is active"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
        val notification = buildNotification(paused = paused, protected = protected)
        if (!foregroundStarted) {
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
                    )
                }.isSuccess
            } else {
                runCatching { startForeground(NOTIFICATION_ID, notification) }.isSuccess
            }
            foregroundStarted = started
        } else {
            runCatching { manager.notify(NOTIFICATION_ID, notification) }
        }
        return foregroundStarted
    }

    private fun updateNotification(paused: Boolean, protected: Boolean) {
        if (!foregroundStarted) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(paused, protected)) }
    }

    private fun buildNotification(paused: Boolean, protected: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            610,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val toggleActionIntent = PendingIntent.getForegroundService(
            this,
            611,
            Intent(this, ScreenVisionService::class.java)
                .setAction(if (paused) ACTION_RESUME else ACTION_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getForegroundService(
            this,
            612,
            Intent(this, ScreenVisionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = when {
            protected -> "Reetu Screen Vision · Protected screen"
            paused -> "Reetu Screen Vision · Paused"
            else -> "Reetu Screen Vision · LIVE"
        }
        val text = when {
            protected -> "Sensitive/protected screen hidden automatically for privacy."
            paused -> "Screen sharing paused. Tap Resume or Stop anytime."
            else -> "Reetu can see your screen when you ask. Tap Stop to end."
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reet)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, if (paused) "Resume" else "Pause", toggleActionIntent)
            .addAction(0, "Stop sharing", stopIntent)
            .build()
    }

    override fun onDestroy() {
        ScreenVisionBus.onPauseRequested = null
        ScreenVisionBus.onResumeRequested = null
        ScreenVisionBus.onStopRequested = null
        teardownProjectionResourcesOnly()
        if (ScreenVisionBus.state.value.isSharingActive) {
            ScreenVisionBus.resetStopped()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.reet.reetu2.vision.START"
        const val ACTION_PAUSE = "com.reet.reetu2.vision.PAUSE"
        const val ACTION_RESUME = "com.reet.reetu2.vision.RESUME"
        const val ACTION_STOP = "com.reet.reetu2.vision.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private const val CHANNEL_ID = "reet_screen_vision"
        private const val NOTIFICATION_ID = 4115

        fun startWithConsent(context: Context, resultCode: Int, data: Intent): Boolean {
            val intent = Intent(context, ScreenVisionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.isSuccess
        }
    }
}

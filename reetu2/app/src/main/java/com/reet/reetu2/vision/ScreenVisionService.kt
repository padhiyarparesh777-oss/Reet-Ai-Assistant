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

    /** Guards projection resources and frame-tracking state across capture/teardown threads. */
    private val captureLock = Any()

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    @Volatile
    private var captureWidth = 540

    @Volatile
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
                val isPaused = synchronized(captureLock) { paused }
                ensureForeground(paused = isPaused, protected = false)
                teardownCaptureAndStop("")
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                if (!hasProjection()) {
                    ensureForeground(paused = true, protected = false)
                    teardownCaptureAndStop("")
                    return START_NOT_STICKY
                }
                pauseCapture()
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                if (!hasProjection()) {
                    ensureForeground(paused = false, protected = false)
                    teardownCaptureAndStop("")
                    return START_NOT_STICKY
                }
                resumeCapture()
                return START_NOT_STICKY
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
                // MediaProjection consent cannot be restored after process death, so never restart.
                return START_NOT_STICKY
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

    private fun hasProjection(): Boolean = synchronized(captureLock) { mediaProjection != null }

    private fun startProjection(resultCode: Int, resultData: Intent, startId: Int) {
        teardownProjectionResourcesOnly()
        synchronized(captureLock) {
            paused = false
            tearingDown = false
            lastSignature = null
            lastChangeAtMs = System.currentTimeMillis()
            lastPublishedAtMs = 0L
            frameSeq = 0L
        }

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = runCatching { mpm.getMediaProjection(resultCode, resultData) }.getOrNull()
        if (projection == null) {
            ScreenVisionBus.setError("MediaProjection permission invalid ya expire ho gayi.")
            stopForegroundAndSelf(startId)
            return
        }

        val thread = HandlerThread("ReetuScreenVision").apply { start() }
        val handler = Handler(thread.looper)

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
        synchronized(captureLock) {
            captureThread = thread
            captureHandler = handler
            imageReader = reader
            mediaProjection = projection
        }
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
        val registered = synchronized(captureLock) {
            if (imageReader === reader && mediaProjection === projection) {
                virtualDisplay = vd
                true
            } else {
                false
            }
        }
        if (!registered) {
            runCatching { vd.release() }
            return
        }
        ScreenVisionBus.setCapturingStarted(continuousObservation = true)
        updateNotification(paused = false, protected = false)
        startCaptureLoop()
    }

    private fun startCaptureLoop() {
        synchronized(captureLock) {
            captureJob?.cancel()
            captureJob = null
        }
        val job = serviceScope.launch {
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
                val lastChangeAt = synchronized(captureLock) { lastChangeAtMs }
                val intervalMs = ScreenCapturePolicy.adaptiveIntervalMs(
                    sessionActive = ScreenVisionBus.state.value.continuousObservation,
                    agentActing = agentActing,
                    lastChangeAgeMs = (now - lastChangeAt).coerceAtLeast(0L),
                )
                ScreenVisionBus.updateAdaptiveInterval(intervalMs)

                val isPaused = synchronized(captureLock) { paused }
                if (!isPaused) {
                    sampleAndProcessLatestFrame(now, intervalMs)
                }
                delay(intervalMs)
            }
        }
        val attached = synchronized(captureLock) {
            if (imageReader != null && !tearingDown) {
                captureJob = job
                true
            } else {
                false
            }
        }
        if (!attached) {
            job.cancel()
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
                updateNotification(paused = synchronized(captureLock) { paused }, protected = true)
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
                updateNotification(paused = synchronized(captureLock) { paused }, protected = true)
                return
            }
        }

        // Acquire and copy the frame into a Bitmap while holding captureLock so
        // pause/teardown can never close the ImageReader or race acquireLatestImage().
        val rawBitmap: Bitmap = synchronized(captureLock) {
            if (paused) return
            val reader = imageReader ?: return
            val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
            try {
                imageToBitmap(image) ?: return
            } finally {
                runCatching { image.close() }
            }
        }
        var croppedBitmap: Bitmap? = null
        try {
            val frameBitmap = if (rawBitmap.width != captureWidth || rawBitmap.height != captureHeight) {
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
            croppedBitmap = frameBitmap

            // Single 32x32 scale pass detects all-zero FLAG_SECURE frames and builds the signature.
            val analysis = analyzeBitmap(frameBitmap)
            if (analysis.allZero) {
                ScreenVisionBus.setProtectedScreen(
                    "Protected / FLAG_SECURE screen active — frame hidden by Android.",
                )
                updateNotification(paused = synchronized(captureLock) { paused }, protected = true)
                return
            }
            val signature = analysis.signature ?: return

            if (ScreenVisionBus.state.value.status == ScreenVisionStatus.PROTECTED_SCREEN) {
                ScreenVisionBus.clearProtectedScreenIfActive()
                updateNotification(paused = synchronized(captureLock) { paused }, protected = false)
            }

            var changed = false
            var skipDuplicate = false
            synchronized(captureLock) {
                if (paused || imageReader == null) return
                changed = ScreenCapturePolicy.isMeaningfulChange(lastSignature, signature)
                val ageSinceLastPublish = nowMs - lastPublishedAtMs
                if (!changed && lastPublishedAtMs > 0L && ageSinceLastPublish < ScreenCapturePolicy.FORCE_REFRESH_AGE_MS) {
                    skipDuplicate = true
                }
            }
            if (skipDuplicate) {
                ScreenVisionBus.recordDuplicateSkipped(intervalMs)
                return
            }

            // JPEG compress/encode outside the lock so pause and teardown stay responsive.
            val output = ByteArrayOutputStream()
            frameBitmap.compress(Bitmap.CompressFormat.JPEG, ScreenCapturePolicy.JPEG_QUALITY, output)
            val b64 = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            val dataUri = "data:image/jpeg;base64,$b64"

            var frameNumber = 0L
            synchronized(captureLock) {
                if (paused || imageReader == null) return
                lastSignature = signature
                if (changed) lastChangeAtMs = nowMs
                lastPublishedAtMs = nowMs
                frameSeq++
                frameNumber = frameSeq
            }

            ScreenVisionBus.publishFrame(
                ScreenFrameSnapshot(
                    dataUri = dataUri,
                    width = frameBitmap.width,
                    height = frameBitmap.height,
                    capturedAtMs = nowMs,
                    lumaSignature = signature,
                    activePackage = a11yContext?.packageName.orEmpty(),
                    activeScreenLabel = a11yContext?.activityClass.orEmpty(),
                    frameNumber = frameNumber,
                    changedFromPrevious = changed,
                ),
            )
        } finally {
            if (croppedBitmap != null && croppedBitmap !== rawBitmap) {
                runCatching { croppedBitmap.recycle() }
            }
            runCatching { rawBitmap.recycle() }
        }
    }

    private fun drainImageReader() {
        synchronized(captureLock) {
            drainImageReaderLocked()
        }
    }

    private fun drainImageReaderLocked() {
        val reader = imageReader ?: return
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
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

    private data class FrameAnalysis(
        val allZero: Boolean,
        val signature: LongArray?,
    )

    private fun analyzeBitmap(bitmap: Bitmap): FrameAnalysis {
        val sw = 32
        val sh = 32
        val scaled = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        return try {
            val pixels = IntArray(sw * sh)
            scaled.getPixels(pixels, 0, sw, 0, 0, sw, sh)
            if (pixels.all { (it and 0x00FFFFFF) == 0 }) {
                FrameAnalysis(allZero = true, signature = null)
            } else {
                val luma = IntArray(pixels.size) { idx ->
                    val c = pixels[idx]
                    val r = (c ushr 16) and 0xFF
                    val g = (c ushr 8) and 0xFF
                    val b = c and 0xFF
                    (r * 299 + g * 587 + b * 114) / 1000
                }
                FrameAnalysis(
                    allZero = false,
                    signature = ScreenCapturePolicy.computeBlockSignature(luma, sw, sh, grid = 8),
                )
            }
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }

    private fun pauseCapture() {
        synchronized(captureLock) {
            paused = true
            drainImageReaderLocked()
        }
        ScreenVisionBus.setPaused(true)
        updateNotification(paused = true, protected = false)
    }

    private fun resumeCapture() {
        synchronized(captureLock) {
            paused = false
            lastChangeAtMs = System.currentTimeMillis()
        }
        ScreenVisionBus.setPaused(false)
        updateNotification(paused = false, protected = false)
    }

    private fun teardownProjectionResourcesOnly() {
        val (jobToCancel, projectionToStop, threadToQuit) = synchronized(captureLock) {
            val job = captureJob
            captureJob = null
            runCatching { virtualDisplay?.release() }
            virtualDisplay = null
            runCatching { imageReader?.close() }
            imageReader = null
            val projection = mediaProjection
            mediaProjection = null
            val thread = captureThread
            captureThread = null
            captureHandler = null
            Triple(job, projection, thread)
        }
        jobToCancel?.cancel()
        if (projectionToStop != null) {
            runCatching { projectionToStop.unregisterCallback(projectionCallback) }
            runCatching { projectionToStop.stop() }
        }
        runCatching { threadToQuit?.quitSafely() }
    }

    private fun teardownCaptureAndStop(errorMessage: String) {
        val alreadyTearingDown = synchronized(captureLock) {
            if (tearingDown) {
                true
            } else {
                tearingDown = true
                false
            }
        }
        if (alreadyTearingDown) return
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
            setSound(null, null)
            enableVibration(false)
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
            .setSilent(true)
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

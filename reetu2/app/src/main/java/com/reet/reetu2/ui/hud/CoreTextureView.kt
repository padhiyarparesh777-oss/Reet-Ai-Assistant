package com.reet.reetu2.ui.hud

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.util.Log
import android.view.TextureView
import android.view.View

/**
 * [TextureView] host for the real-time 3D particle core.
 *
 * The core is rendered with OpenGL ES 3.0 on a dedicated render thread into
 * the view's [SurfaceTexture]. Unlike a [android.opengl.GLSurfaceView], a
 * TextureView is composited inside the normal view/window hierarchy, so it
 * cannot be hidden behind an opaque Compose window or clipped by a graphics
 * layer, and Compose fallbacks/overlays always layer predictably with it.
 *
 * Rendering pauses on [onPause], resumes on [onResume], and switches between
 * continuous ~60 FPS frames and on-demand static frames via [update].
 */
internal class CoreTextureView(
    context: Context,
    private val coreRenderer: CoreGlHostRenderer = CoreGlRenderer(),
) : TextureView(context), TextureView.SurfaceTextureListener {

    private val lock = Object()

    var onFirstFrame: (() -> Unit)? = null

    var onRenderFailure: (() -> Unit)? = null

    @Volatile
    private var alive = true

    @Volatile
    private var paused = true

    @Volatile
    private var dirty = true

    @Volatile
    private var viewWidth = 0

    @Volatile
    private var viewHeight = 0

    private var renderThread: RenderThread? = null

    init {
        isOpaque = false
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this
    }

    fun update(state: OrbState, rms: Float, animations: Boolean, themeMix: Float = 1f) {
        coreRenderer.orbState = state
        coreRenderer.rmsLevel = rms.coerceIn(0f, 1f)
        coreRenderer.animated = animations
        coreRenderer.targetThemeMix = themeMix.coerceIn(0f, 1f)
        wake(dirtyFrame = true)
    }

    fun pulse() {
        coreRenderer.requestActingPulse()
        wake(dirtyFrame = true)
    }

    fun onResume() {
        paused = false
        wake(dirtyFrame = true)
    }

    fun onPause() {
        paused = true
        notifyWorker()
    }

    private fun wake(dirtyFrame: Boolean) {
        synchronized(lock) {
            if (dirtyFrame) dirty = true
            lock.notifyAll()
        }
    }

    private fun notifyWorker() {
        synchronized(lock) { lock.notifyAll() }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        viewWidth = width
        viewHeight = height
        startRenderThread(surface)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        viewWidth = width
        viewHeight = height
        wake(dirtyFrame = true)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stopRenderThread()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onDetachedFromWindow() {
        stopRenderThread()
        super.onDetachedFromWindow()
    }

    private fun startRenderThread(surface: SurfaceTexture) {
        stopRenderThread()
        val thread = RenderThread(surface, viewWidth, viewHeight)
        synchronized(lock) {
            if (!alive) return
            renderThread = thread
        }
        thread.start()
    }

    private fun stopRenderThread() {
        val thread: RenderThread?
        synchronized(lock) {
            thread = renderThread
            renderThread = null
            lock.notifyAll()
        }
        if (thread == null) return
        thread.shutdown()
        if (thread !== Thread.currentThread()) {
            try {
                thread.join(1500L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            if (thread.isAlive) {
                Log.w(TAG, "Render thread still exiting")
            }
        }
    }

    private inner class RenderThread(
        private val surfaceTexture: SurfaceTexture,
        startWidth: Int,
        startHeight: Int,
    ) : Thread("CoreTextureRender") {
        @Volatile
        private var running = true

        private val egl = CoreEglWindow()
        private var lastWidth = startWidth
        private var lastHeight = startHeight
        private var firstFramePresented = false

        fun shutdown() {
            running = false
            synchronized(lock) { lock.notifyAll() }
        }

        private fun isActiveThread(): Boolean = synchronized(lock) {
            running && alive && renderThread === this
        }

        private fun reportRenderFailure() {
            if (isActiveThread()) {
                this@CoreTextureView.post { onRenderFailure?.invoke() }
            }
        }

        override fun run() {
            var created = false
            try {
                created = egl.create(surfaceTexture)
                if (!created) {
                    Log.e(TAG, "Unable to create ES3 EGL surface")
                    reportRenderFailure()
                    return
                }
                coreRenderer.onSurfaceCreated()
                if (lastWidth > 0 && lastHeight > 0) {
                    coreRenderer.onSurfaceChanged(lastWidth, lastHeight)
                }
                while (true) {
                    val w: Int
                    val h: Int
                    val continuous: Boolean
                    synchronized(lock) {
                        while (running && alive && (paused || (!dirty && !coreRenderer.animated))) {
                            lock.wait()
                        }
                        if (!running || !alive) break
                        w = viewWidth
                        h = viewHeight
                        if (w > 0 && h > 0) dirty = false
                        continuous = coreRenderer.animated
                    }
                    if (w <= 0 || h <= 0) {
                        synchronized(lock) { lock.wait(16L) }
                        continue
                    }
                    if (w != lastWidth || h != lastHeight) {
                        lastWidth = w
                        lastHeight = h
                        coreRenderer.onSurfaceChanged(w, h)
                    }
                    val startedNs = System.nanoTime()
                    val rendered = coreRenderer.onDrawFrame()
                    if (!rendered) {
                        Log.e(TAG, "Core frame render failed")
                        reportRenderFailure()
                        break
                    }
                    if (!egl.swap()) {
                        Log.e(TAG, "eglSwapBuffers failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
                        reportRenderFailure()
                        break
                    }
                    // Report health only after the first validated frame was
                    // actually presented to the SurfaceTexture.
                    if (!firstFramePresented) {
                        firstFramePresented = true
                        Log.i(TAG, "First GL core frame presented (${w}x${h})")
                        if (isActiveThread()) {
                            this@CoreTextureView.post { onFirstFrame?.invoke() }
                        }
                    }
                    if (continuous) {
                        val elapsedNs = System.nanoTime() - startedNs
                        val remainingNs = FRAME_INTERVAL_NS - elapsedNs
                        if (remainingNs > 1_000_000L) {
                            synchronized(lock) {
                                if (running && alive && !paused && coreRenderer.animated) {
                                    lock.wait(
                                        remainingNs / 1_000_000L,
                                        (remainingNs % 1_000_000L).toInt(),
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (_: InterruptedException) {
                // Shutdown.
            } catch (t: Throwable) {
                if (running && alive) {
                    Log.e(TAG, "Core renderer failed", t)
                    reportRenderFailure()
                }
            } finally {
                if (created) egl.release()
                synchronized(lock) {
                    if (renderThread === this) renderThread = null
                    lock.notifyAll()
                }
            }
        }
    }

    private class CoreEglWindow {
        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var context: EGLContext = EGL14.EGL_NO_CONTEXT
        private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

        fun create(surfaceTexture: SurfaceTexture): Boolean {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return false
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                release()
                return false
            }
            if (!EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API)) {
                release()
                return false
            }
            val config = chooseConfig(display)
            if (config == null) {
                release()
                return false
            }
            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                EGL14.EGL_NONE,
            )
            context = EGL14.eglCreateContext(
                display,
                config,
                EGL14.EGL_NO_CONTEXT,
                contextAttribs,
                0,
            )
            if (context == EGL14.EGL_NO_CONTEXT) {
                release()
                return false
            }
            surface = EGL14.eglCreateWindowSurface(
                display,
                config,
                surfaceTexture,
                intArrayOf(EGL14.EGL_NONE),
                0,
            )
            if (surface == EGL14.EGL_NO_SURFACE) {
                release()
                return false
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                release()
                return false
            }
            return true
        }

        fun swap(): Boolean = EGL14.eglSwapBuffers(display, surface)

        fun release() {
            if (display != EGL14.EGL_NO_DISPLAY) {
                runCatching {
                    EGL14.eglMakeCurrent(
                        display,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT,
                    )
                }
                if (surface != EGL14.EGL_NO_SURFACE) {
                    runCatching { EGL14.eglDestroySurface(display, surface) }
                }
                if (context != EGL14.EGL_NO_CONTEXT) {
                    runCatching { EGL14.eglDestroyContext(display, context) }
                }
                runCatching { EGL14.eglReleaseThread() }
            }
            surface = EGL14.EGL_NO_SURFACE
            context = EGL14.EGL_NO_CONTEXT
            display = EGL14.EGL_NO_DISPLAY
        }

        private fun chooseConfig(display: EGLDisplay): EGLConfig? {
            val specs = arrayOf(
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 0,
                    EGL14.EGL_STENCIL_SIZE, 0,
                    EGL14.EGL_NONE,
                ),
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_NONE,
                ),
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            for (spec in specs) {
                val ok = EGL14.eglChooseConfig(display, spec, 0, configs, 0, configs.size, numConfigs, 0)
                if (ok && numConfigs[0] > 0 && configs[0] != null) return configs[0]
            }
            Log.e(TAG, "No ES3 window EGL config, error=0x${Integer.toHexString(EGL14.eglGetError())}")
            return null
        }
    }

    companion object {
        private const val TAG = "CoreTextureView"
        private const val FRAME_INTERVAL_NS = 16_666_667L
    }
}

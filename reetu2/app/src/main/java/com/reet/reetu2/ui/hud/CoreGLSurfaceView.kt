package com.reet.reetu2.ui.hud

import android.content.Context
import android.graphics.Color
import android.opengl.EGLExt
import android.opengl.GLSurfaceView
import android.view.View
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/**
 * [GLSurfaceView] host for the real-time 3D particle core.
 *
 * Lives inside the HUD only for large cores; Compose drives state, microphone
 * RMS and the stop-motion/battery-saver clock through [update] and [pulse].
 */
internal class CoreGLSurfaceView(context: Context) : GLSurfaceView(context) {

    private val coreRenderer = CoreGlRenderer()

    var onFirstFrame: (() -> Unit)? = null

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(CoreEglConfigChooser())
        setPreserveEGLContextOnPause(true)
        coreRenderer.onFirstFrame = {
            post { onFirstFrame?.invoke() }
        }
        setRenderer(coreRenderer)
        setBackgroundColor(Color.BLACK)
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY)
    }

    fun update(state: OrbState, rms: Float, animations: Boolean) {
        coreRenderer.orbState = state
        coreRenderer.rmsLevel = rms.coerceIn(0f, 1f)
        coreRenderer.animated = animations
        val mode = if (animations) GLSurfaceView.RENDERMODE_CONTINUOUSLY else GLSurfaceView.RENDERMODE_WHEN_DIRTY
        if (getRenderMode() != mode) {
            setRenderMode(mode)
        }
        if (!animations) {
            requestRender()
        }
    }

    fun pulse() {
        coreRenderer.requestActingPulse()
        requestRender()
    }
}

/**
 * Picks a window-capable OpenGL ES 3.0 RGB config, preferring an opaque
 * RGBX surface (no alpha/depth/stencil) to match GLSurfaceView's opaque
 * SurfaceView, with a broader ES3 window fallback.
 */
private class CoreEglConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10?, display: EGLDisplay?): EGLConfig? {
        if (egl == null || display == null) return null
        val specs = arrayOf(
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 0,
                EGL10.EGL_DEPTH_SIZE, 0,
                EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_NONE,
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_NONE,
            ),
        )
        for (spec in specs) {
            val count = IntArray(1)
            if (!egl.eglChooseConfig(display, spec, null, 0, count) || count[0] <= 0) {
                continue
            }
            val configs = arrayOfNulls<EGLConfig>(count[0])
            if (!egl.eglChooseConfig(display, spec, configs, count[0], count)) {
                continue
            }
            val chosen = configs.firstOrNull { it != null }
            if (chosen != null) return chosen
        }
        throw IllegalArgumentException("No OpenGL ES 3.0 window EGL config")
    }
}

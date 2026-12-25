package com.reet.reetu2.ui.hud

import android.content.Context
import android.graphics.Color
import android.opengl.GLSurfaceView
import android.view.View

/**
 * [GLSurfaceView] host for the real-time 3D particle core.
 *
 * Lives inside the HUD only for large cores; Compose drives state, microphone
 * RMS and the stop-motion/battery-saver clock through [update] and [pulse].
 */
internal class CoreGLSurfaceView(context: Context) : GLSurfaceView(context) {

    private val coreRenderer = CoreGlRenderer()

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        setPreserveEGLContextOnPause(true)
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

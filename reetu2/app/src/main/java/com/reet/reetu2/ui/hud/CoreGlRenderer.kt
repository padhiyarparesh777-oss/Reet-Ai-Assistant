package com.reet.reetu2.ui.hud

import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.Matrix
import android.util.Log
import com.reet.reetu2.audio.OrbAudioBus
import com.reet.reetu2.telemetry.GpuTelemetryBus
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

internal interface CoreGlHostRenderer {
    var orbState: OrbState
    var rmsLevel: Float
    var animated: Boolean
    var targetThemeMix: Float
        get() = 1f
        set(_) {}
    fun requestActingPulse()
    fun onSurfaceCreated()
    fun onSurfaceChanged(width: Int, height: Int)
    fun onDrawFrame(): Boolean
}

/**
 * Real-time OpenGL ES 3.0 renderer for the golden-orange nano-particle core.
 *
 * Thousands of additive point-sprite particles, glowing neighbor links, flowing
 * energy filaments and holographic shards are displaced in the vertex shader,
 * rotated continuously through 360 degrees on all three axes, and rendered into
 * an offscreen HDR-style buffer. A bright-pass + separable Gaussian bloom pass
 * feeds a filmic composite on pure black. Live amplitude/bass/mid/treble from
 * [OrbAudioBus] (and microphone RMS from the HUD) drives expansion, vibration,
 * brightness and rotation speed with smooth attack/release envelopes.
 */
internal class CoreGlRenderer : CoreGlHostRenderer {

    @Volatile
    override var orbState: OrbState = OrbState.IDLE

    @Volatile
    override var rmsLevel: Float = 0f

    @Volatile
    override var animated: Boolean = true

    @Volatile
    private var actingPulse: Float = 0f

    override fun requestActingPulse() {
        actingPulse = 1f
    }

    private val geometry = ParticleCoreGeometryFactory.shared
    private val reaction = CoreReactionModel()
    private val governor = CoreQualityGovernor(CoreQualityTier.HIGH)

    private var particleProgram = 0
    private var lineProgram = 0
    private var shardProgram = 0
    private var brightProgram = 0
    private var blurProgram = 0
    private var compositeProgram = 0

    private var particleVao = 0
    private var linkVao = 0
    private var filamentVao = 0
    private var shardVao = 0
    private var fullscreenVao = 0

    private class RenderTarget(
        val fbo: Int,
        val texture: Int,
        val width: Int,
        val height: Int,
    )

    private var sceneTarget: RenderTarget? = null
    private var bloomA: RenderTarget? = null
    private var bloomB: RenderTarget? = null
    private var allocatedTier: CoreQualityTier? = null
    private var allocatedSurfaceW = -1
    private var allocatedSurfaceH = -1

    private var surfaceW = 0
    private var surfaceH = 0
    private var maxPointSize = 38f

    private var timeSec = STATIC_TIME
    private var rotXDeg = STATIC_ROT_X
    private var rotYDeg = STATIC_ROT_Y
    private var rotZDeg = STATIC_ROT_Z
    private var lastFrameNs = 0L
    private var wasAnimated = true
    private var staticState: OrbState? = null
    private var sceneValidated = false

    private val projM = FloatArray(16)
    private val viewM = FloatArray(16)
    private val modelM = FloatArray(16)
    private val viewModelM = FloatArray(16)
    private val viewProjM = FloatArray(16)

    override fun onSurfaceCreated() {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GpuTelemetryBus.update(
            renderer = GLES20.glGetString(GLES20.GL_RENDERER),
            vendor = GLES20.glGetString(GLES20.GL_VENDOR),
            glVersion = GLES20.glGetString(GLES20.GL_VERSION),
        )
        val pointRange = FloatArray(2)
        GLES30.glGetFloatv(GLES20.GL_ALIASED_POINT_SIZE_RANGE, pointRange, 0)
        maxPointSize = pointRange[1].takeIf { it.isFinite() && it > 0f }?.coerceIn(1f, 64f) ?: 38f

        // A new EGL context invalidates all previous object handles.
        particleProgram = 0
        lineProgram = 0
        shardProgram = 0
        brightProgram = 0
        blurProgram = 0
        compositeProgram = 0
        particleVao = 0
        linkVao = 0
        filamentVao = 0
        shardVao = 0
        fullscreenVao = 0
        sceneTarget = null
        bloomA = null
        bloomB = null
        allocatedTier = null
        allocatedSurfaceW = -1
        allocatedSurfaceH = -1
        lastFrameNs = 0L
        sceneValidated = false

        buildResources()
    }

    override fun onSurfaceChanged(width: Int, height: Int) {
        surfaceW = width
        surfaceH = height
        governor.reset(CoreQualityTier.HIGH)
        allocatedTier = null
        allocatedSurfaceW = -1
        allocatedSurfaceH = -1
    }

    /** Draws one frame. Returns false when the frame could not be rendered. */
    override fun onDrawFrame(): Boolean {
        if (surfaceW <= 0 || surfaceH <= 0) return false
        val nowNs = System.nanoTime()
        val rawDt = if (lastFrameNs == 0L) {
            1f / 60f
        } else {
            (nowNs - lastFrameNs) / 1_000_000_000f
        }
        lastFrameNs = nowNs
        val state = orbState
        val isAnimated = animated
        val frame: CoreFrame
        val timeValue: Float
        val energyValue: Float
        if (isAnimated) {
            var dt = rawDt.coerceIn(0f, 0.05f)
            if (!wasAnimated) {
                wasAnimated = true
                staticState = null
                dt = 1f / 60f
            }
            timeSec += dt
            governor.update(dt)
            var pulse = actingPulse
            if (pulse > 0f) {
                pulse = (pulse - dt * 3.2f).coerceAtLeast(0f)
                actingPulse = pulse
            }
            val snapshot = OrbAudioBus.snapshot()
            val live = when (state) {
                OrbState.LISTENING ->
                    snapshot.source == OrbAudioBus.Source.LISTENING && snapshot.ageMs <= 400L
                OrbState.SPEAKING ->
                    snapshot.source == OrbAudioBus.Source.SPEAKING && snapshot.ageMs <= 400L
                else -> false
            }
            frame = reaction.step(
                dtRaw = dt,
                state = state,
                micRms = rmsLevel,
                liveAudio = live,
                liveAmplitude = snapshot.amplitude,
                liveBass = snapshot.bass,
                liveMid = snapshot.mid,
                liveTreble = snapshot.treble,
                timeSec = timeSec,
            )
            val speed = frame.rotationSpeed
            rotXDeg = (rotXDeg + dt * speed * 27f) % 360f
            rotYDeg = (rotYDeg + dt * speed * 44f) % 360f
            rotZDeg = (rotZDeg + dt * speed * 19f) % 360f
            timeValue = timeSec
            energyValue = (frame.energy + pulse * 0.35f).coerceAtMost(1.5f)
        } else {
            if (wasAnimated || staticState != state) {
                wasAnimated = false
                staticState = state
                timeSec = STATIC_TIME
                rotXDeg = STATIC_ROT_X
                rotYDeg = STATIC_ROT_Y
                rotZDeg = STATIC_ROT_Z
                reaction.settleStatic(state)
            }
            actingPulse = 0f
            frame = reaction.current()
            timeValue = STATIC_TIME
            energyValue = frame.energy
        }
        return renderFrame(frame, timeValue, energyValue)
    }

    private fun buildResources() {
        particleProgram = buildProgram(
            CoreShaders.PARTICLE_VERTEX,
            CoreShaders.PARTICLE_FRAGMENT,
        )
        lineProgram = buildProgram(CoreShaders.LINE_VERTEX, CoreShaders.LINE_FRAGMENT)
        shardProgram = buildProgram(CoreShaders.SHARD_VERTEX, CoreShaders.SHARD_FRAGMENT)
        brightProgram = buildProgram(CoreShaders.FULLSCREEN_VERTEX, CoreShaders.BRIGHT_FRAGMENT)
        blurProgram = buildProgram(CoreShaders.FULLSCREEN_VERTEX, CoreShaders.BLUR_FRAGMENT)
        compositeProgram = buildProgram(CoreShaders.FULLSCREEN_VERTEX, CoreShaders.COMPOSITE_FRAGMENT)

        particleVao = createParticleVao()
        linkVao = createLineVao(geometry.linkVertices)
        filamentVao = createLineVao(geometry.filamentVertices)
        shardVao = createShardVao()
        fullscreenVao = createEmptyVao()
    }

    private fun buildProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
        if (vs == 0) return 0
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        if (fs == 0) {
            GLES30.glDeleteShader(vs)
            return 0
        }
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES30.glGetProgramInfoLog(program)}")
            GLES30.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile failed: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun uploadFloatBuffer(data: FloatArray): Int {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        val buffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(data)
        buffer.position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buffer, GLES30.GL_STATIC_DRAW)
        return ids[0]
    }

    private fun createParticleVao(): Int {
        val vaoIds = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoIds, 0)
        GLES30.glBindVertexArray(vaoIds[0])
        val vbo = uploadFloatBuffer(geometry.particleVertices)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val stride = CoreParticleGeometry.STRIDE_PARTICLE * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 4 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, stride, 5 * 4)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return vaoIds[0]
    }

    private fun createLineVao(data: FloatArray): Int {
        val vaoIds = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoIds, 0)
        GLES30.glBindVertexArray(vaoIds[0])
        val vbo = uploadFloatBuffer(data)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val stride = CoreParticleGeometry.STRIDE_LINE * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 4 * 4)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return vaoIds[0]
    }

    private fun createShardVao(): Int {
        val vaoIds = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoIds, 0)
        GLES30.glBindVertexArray(vaoIds[0])
        val vbo = uploadFloatBuffer(geometry.shardVertices)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val stride = CoreParticleGeometry.STRIDE_SHARD * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, stride, 9 * 4)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, stride, 10 * 4)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return vaoIds[0]
    }

    private fun createEmptyVao(): Int {
        val vaoIds = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoIds, 0)
        return vaoIds[0]
    }

    private fun ensureTargets(tier: CoreQualityTier) {
        if (surfaceW <= 0 || surfaceH <= 0) return
        if (sceneTarget != null &&
            bloomA != null &&
            bloomB != null &&
            allocatedTier == tier &&
            allocatedSurfaceW == surfaceW &&
            allocatedSurfaceH == surfaceH
        ) {
            return
        }
        deleteTargets()
        val scale = tier.renderScale
        val sw = max(64, (surfaceW * scale).toInt())
        val sh = max(64, (surfaceH * scale).toInt())
        val bw = max(32, sw / 2)
        val bh = max(32, sh / 2)
        val scene = createTarget(sw, sh)
        val a = createTarget(bw, bh)
        val b = createTarget(bw, bh)
        if (scene == null || a == null || b == null) {
            scene?.let { deleteTarget(it) }
            a?.let { deleteTarget(it) }
            b?.let { deleteTarget(it) }
            return
        }
        sceneTarget = scene
        bloomA = a
        bloomB = b
        allocatedTier = tier
        allocatedSurfaceW = surfaceW
        allocatedSurfaceH = surfaceH
    }

    private fun createTarget(width: Int, height: Int): RenderTarget? {
        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texIds[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_RGBA8,
            width,
            height,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            null,
        )
        val fboIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboIds[0])
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D,
            texIds[0],
            0,
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            Log.w(TAG, "Incomplete framebuffer (${width}x$height): $status")
            GLES30.glDeleteFramebuffers(1, fboIds, 0)
            GLES30.glDeleteTextures(1, texIds, 0)
            return null
        }
        return RenderTarget(fboIds[0], texIds[0], width, height)
    }

    private fun deleteTargets() {
        sceneTarget?.let { deleteTarget(it) }
        bloomA?.let { deleteTarget(it) }
        bloomB?.let { deleteTarget(it) }
        sceneTarget = null
        bloomA = null
        bloomB = null
        allocatedTier = null
    }

    private fun deleteTarget(target: RenderTarget) {
        val fbos = intArrayOf(target.fbo)
        val texs = intArrayOf(target.texture)
        GLES30.glDeleteFramebuffers(1, fbos, 0)
        GLES30.glDeleteTextures(1, texs, 0)
    }

    private fun renderFrame(frame: CoreFrame, time: Float, energy: Float): Boolean {
        val tier = governor.tier
        ensureTargets(tier)
        val scene = sceneTarget
        val bloomTargetA = bloomA
        val bloomTargetB = bloomB
        if (scene == null || bloomTargetA == null || bloomTargetB == null ||
            particleProgram == 0 || lineProgram == 0 || shardProgram == 0 ||
            brightProgram == 0 || blurProgram == 0 || compositeProgram == 0 ||
            fullscreenVao == 0
        ) {
            clearScreen()
            return false
        }
        updateViewProjection()

        // ---- 1. Additive scene pass into offscreen target ----
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, scene.fbo)
        GLES30.glViewport(0, 0, scene.width, scene.height)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)

        val drawParticles = geometry.particleVertexCount(
            (geometry.particleCount * tier.particleFraction).toInt().coerceAtLeast(1),
        )

        if (lineProgram != 0) {
            val linkVerts = geometry.linkVertexCountFor(drawParticles, tier.lineFraction)
            if (linkVao != 0 && linkVerts > 0) {
                GLES30.glUseProgram(lineProgram)
                setCommonUniforms(lineProgram, frame, time, energy)
                uniform1f(lineProgram, "uLineAlpha", 0.55f)
                GLES30.glBindVertexArray(linkVao)
                GLES30.glDrawArrays(GLES30.GL_LINES, 0, linkVerts)
            }
            val filamentVerts = geometry.filamentVertexCountFor(tier.lineFraction)
            if (filamentVao != 0 && filamentVerts > 0) {
                GLES30.glUseProgram(lineProgram)
                setCommonUniforms(lineProgram, frame, time, energy)
                uniform1f(lineProgram, "uLineAlpha", 0.88f)
                GLES30.glBindVertexArray(filamentVao)
                GLES30.glDrawArrays(GLES30.GL_LINES, 0, filamentVerts)
            }
        }

        if (shardProgram != 0 && shardVao != 0) {
            val shardVerts = geometry.shardVertexCountFor(0.70f + 0.30f * tier.particleFraction)
            if (shardVerts > 0) {
                GLES30.glUseProgram(shardProgram)
                setCommonUniforms(shardProgram, frame, time, energy)
                uniform1f(shardProgram, "uShardAlpha", 0.78f)
                GLES30.glBindVertexArray(shardVao)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, shardVerts)
            }
        }

        if (particleProgram != 0 && particleVao != 0 && drawParticles > 0) {
            GLES30.glUseProgram(particleProgram)
            setCommonUniforms(particleProgram, frame, time, energy)
            uniform1f(particleProgram, "uPointScale", scene.height / 520f)
            uniform1f(particleProgram, "uMaxPointSize", maxPointSize)
            uniform1f(
                particleProgram,
                "uSizeBoost",
                1.0f + (1.0f - tier.particleFraction) * 0.42f,
            )
            GLES30.glBindVertexArray(particleVao)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, drawParticles)
        }
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)

        // Validate the very first scene once. If the geometry/shaders produced a
        // completely black target, refuse to present it as a healthy frame so
        // the host shows its visible Canvas particle-core fallback instead.
        if (!sceneValidated) {
            if (!sceneHasVisiblePixels(scene)) {
                Log.w(TAG, "First GL scene read-back was completely black")
                clearScreen()
                return false
            }
            sceneValidated = true
        }

        // ---- 2. Bright-pass extraction ----
        GLES30.glUseProgram(brightProgram)
        bindTexture(0, scene.texture)
        uniform1i(brightProgram, "uScene", 0)
        uniform1f(brightProgram, "uThreshold", 0.38f)
        drawFullscreen(bloomTargetA)

        // ---- 3. Separable Gaussian blur ping-pong ----
        val iterations = tier.bloomIterations.coerceIn(1, 3)
        for (iteration in 0 until iterations) {
            val spread = if (iteration == 0) 1.15f else 2.05f
            GLES30.glUseProgram(blurProgram)
            bindTexture(0, bloomTargetA.texture)
            uniform1i(blurProgram, "uTex", 0)
            uniform2f(blurProgram, "uTexel", spread / bloomTargetA.width, 0f)
            drawFullscreen(bloomTargetB)

            GLES30.glUseProgram(blurProgram)
            bindTexture(0, bloomTargetB.texture)
            uniform1i(blurProgram, "uTex", 0)
            uniform2f(blurProgram, "uTexel", 0f, spread / bloomTargetB.height)
            drawFullscreen(bloomTargetA)
        }

        // ---- 4. Filmic composite to screen ----
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceW, surfaceH)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(compositeProgram)
        bindTexture(0, scene.texture)
        bindTexture(1, bloomTargetA.texture)
        uniform1i(compositeProgram, "uScene", 0)
        uniform1i(compositeProgram, "uBloom", 1)
        uniform1f(compositeProgram, "uExposure", 1.18f)
        uniform1f(compositeProgram, "uEnergy", energy)
        uniform1f(compositeProgram, "uAmp", frame.amplitude)
        uniform1f(compositeProgram, "uGlow", frame.glow)
        uniform1f(compositeProgram, "uAlertTint", frame.alertTint)
        uniform1f(compositeProgram, "uScanPulse", frame.scanPulse)
        GLES30.glBindVertexArray(fullscreenVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return true
    }

    private fun sceneHasVisiblePixels(scene: RenderTarget): Boolean {
        val w = scene.width
        val h = scene.height
        if (w <= 0 || h <= 0) return false
        // Fast path: read a small center patch (the core occupies the center).
        val patchW = minOf(w, 160)
        val patchH = minOf(h, 160)
        val patch = ByteBuffer.allocateDirect(patchW * patchH * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(
            (w - patchW) / 2,
            (h - patchH) / 2,
            patchW,
            patchH,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            patch,
        )
        if (hasVisiblePixel(patch, patchW * patchH * 4)) return true
        if (patchW == w && patchH == h) return false
        // Full read-back fallback in case the core is off-center on this aspect.
        val full = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(
            0,
            0,
            w,
            h,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            full,
        )
        return hasVisiblePixel(full, w * h * 4)
    }

    private fun hasVisiblePixel(buffer: ByteBuffer, byteCount: Int): Boolean {
        var i = 0
        while (i + 2 < byteCount) {
            val r = buffer.get(i).toInt() and 0xFF
            val g = buffer.get(i + 1).toInt() and 0xFF
            val b = buffer.get(i + 2).toInt() and 0xFF
            if (r + g + b > 24) return true
            i += 4
        }
        return false
    }

    private fun drawFullscreen(target: RenderTarget) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.fbo)
        GLES30.glViewport(0, 0, target.width, target.height)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glBindVertexArray(fullscreenVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
    }

    private fun clearScreen() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceW, surfaceH)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
    }

    private fun updateViewProjection() {
        val aspect = if (surfaceH > 0) surfaceW.toFloat() / surfaceH.toFloat() else 1f
        Matrix.perspectiveM(projM, 0, FOV_Y_DEG, aspect, 0.1f, 60f)
        Matrix.setLookAtM(viewM, 0, 0f, 0f, CAMERA_Z, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.setIdentityM(modelM, 0)
        Matrix.rotateM(modelM, 0, rotXDeg, 1f, 0f, 0f)
        Matrix.rotateM(modelM, 0, rotYDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelM, 0, rotZDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(viewModelM, 0, viewM, 0, modelM, 0)
        Matrix.multiplyMM(viewProjM, 0, projM, 0, viewModelM, 0)
    }

    private fun setCommonUniforms(
        program: Int,
        frame: CoreFrame,
        time: Float,
        energy: Float,
    ) {
        uniform1f(program, "uTime", time)
        uniform1f(program, "uEnergy", energy)
        uniform1f(program, "uAmp", frame.amplitude)
        uniform1f(program, "uBass", frame.bass)
        uniform1f(program, "uMid", frame.mid)
        uniform1f(program, "uTreble", frame.treble)
        uniform1f(program, "uGlow", frame.glow)
        uniform1f(program, "uAlertTint", frame.alertTint)
        uniform1f(program, "uScanPulse", frame.scanPulse)
        uniformMatrix4(program, "uViewProj", viewProjM)
    }

    private fun bindTexture(unit: Int, texture: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
    }

    private fun uniform1f(program: Int, name: String, value: Float) {
        val loc = GLES30.glGetUniformLocation(program, name)
        if (loc >= 0) GLES30.glUniform1f(loc, value)
    }

    private fun uniform1i(program: Int, name: String, value: Int) {
        val loc = GLES30.glGetUniformLocation(program, name)
        if (loc >= 0) GLES30.glUniform1i(loc, value)
    }

    private fun uniform2f(program: Int, name: String, x: Float, y: Float) {
        val loc = GLES30.glGetUniformLocation(program, name)
        if (loc >= 0) GLES30.glUniform2f(loc, x, y)
    }

    private fun uniformMatrix4(program: Int, name: String, value: FloatArray) {
        val loc = GLES30.glGetUniformLocation(program, name)
        if (loc >= 0) GLES30.glUniformMatrix4fv(loc, 1, false, value, 0)
    }

    companion object {
        private const val TAG = "CoreGlRenderer"
        private const val CAMERA_Z = 4.1f
        private const val FOV_Y_DEG = 40f
        private const val STATIC_TIME = 4.2f
        private const val STATIC_ROT_X = 26f
        private const val STATIC_ROT_Y = 18f
        private const val STATIC_ROT_Z = 9f
    }
}

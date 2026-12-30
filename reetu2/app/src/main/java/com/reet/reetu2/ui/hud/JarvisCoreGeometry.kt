package com.reet.reetu2.ui.hud

import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val TWO_PI = 6.2831855f

/**
 * GPU-ready geometry buffers for the upgraded organic 3D Neural Orbit Core:
 * - Organic twisting central plasma lobes & synaptic eddies (no rigid geometric sphere)
 * - 3D inner & outer drifting micro-particle cloud + luminous synaptic nodes
 * - 7 irregular, eccentric, harmonic-warped 3D orbital streams at diverse 3D angles
 * - Connected energy filaments (`GL_LINES`), undulating orbital strands & radial
 *   frequency micro-ticks (`GL_LINES`), and holographic RF diamond shards (`GL_TRIANGLES`).
 *
 * Vertex layouts:
 * - particles: 7 floats — pos.xyz, size, phase, heat (0=outer wave -> 1=luminous center), kind (0=lobe core, 1=rf cloud/node, 2=orbital stream)
 * - links/orbits: 5 floats — pos.xyz, phase, heat
 * - shards: 11 floats — center.xyz, corner.xyz, bary.xyz, phase, heat
 */
internal class JarvisCoreGeometry(
    val particleVertices: FloatArray,
    val particleCount: Int,
    val linkVertices: FloatArray,
    val linkEdgeCount: Int,
    val linkEdgeMaxParticle: IntArray,
    val orbitVertices: FloatArray,
    val orbitVertexCount: Int,
    val shardVertices: FloatArray,
    val shardVertexCount: Int,
) {
    fun particleVertexCount(drawParticles: Int): Int = drawParticles.coerceIn(0, particleCount)

    fun linkVertexCountFor(drawParticles: Int, lineFraction: Float = 1f): Int {
        if (linkEdgeCount == 0 || drawParticles <= 0) return 0
        var lo = 0
        var hi = linkEdgeMaxParticle.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (linkEdgeMaxParticle[mid] < drawParticles) lo = mid + 1 else hi = mid
        }
        val edges = (lo * lineFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, lo)
        return edges * 2
    }

    fun orbitVertexCountFor(lineFraction: Float): Int {
        val vertices = (orbitVertexCount * lineFraction.coerceIn(0f, 1f)).toInt()
        return if (vertices < 2) 0 else (vertices / 2) * 2
    }

    fun shardVertexCountFor(fraction: Float): Int {
        val vertices = (shardVertexCount * fraction.coerceIn(0f, 1f)).toInt()
        return (vertices / 3) * 3
    }

    companion object {
        const val STRIDE_PARTICLE = 7
        const val STRIDE_LINE = 5
        const val STRIDE_SHARD = 11
    }
}

internal object JarvisCoreGeometryFactory {
    const val FULL_PARTICLE_COUNT = 5600
    const val DEFAULT_SEED = 20261228L

    val shared: JarvisCoreGeometry by lazy { generate(FULL_PARTICLE_COUNT, DEFAULT_SEED) }

    private data class OrbitSpec(
        val radiusX: Float,
        val radiusY: Float,
        val tiltX: Float,
        val tiltY: Float,
        val tiltZ: Float,
        val wobbleAmp: Float,
        val wobbleFreq: Int,
        val zWaveAmp: Float,
        val heat: Float,
    )

    // Seven non-coplanar, irregular, eccentric harmonic ellipses (no rigid circles)
    private val ORBITS = listOf(
        OrbitSpec(0.76f, 0.52f, 0.42f, -0.34f, 0.22f, 0.095f, 3, 0.065f, 0.56f),
        OrbitSpec(0.94f, 0.62f, -0.74f, 0.48f, -0.29f, 0.115f, 5, 0.080f, 0.34f),
        OrbitSpec(0.68f, 0.98f, 1.12f, 0.27f, 0.61f, 0.082f, 4, 0.055f, 0.48f),
        OrbitSpec(1.12f, 0.68f, -0.26f, -0.96f, 0.38f, 0.105f, 6, 0.090f, 0.22f),
        OrbitSpec(0.84f, 1.08f, 0.66f, 0.88f, -0.44f, 0.088f, 3, 0.072f, 0.28f),
        OrbitSpec(1.22f, 0.78f, -0.94f, -0.38f, 0.82f, 0.110f, 5, 0.095f, 0.15f),
        OrbitSpec(0.58f, 0.86f, 0.22f, 1.16f, -0.68f, 0.092f, 4, 0.060f, 0.62f),
    )

    fun generate(
        particleCount: Int = FULL_PARTICLE_COUNT,
        seed: Long = DEFAULT_SEED,
    ): JarvisCoreGeometry {
        require(particleCount > 0) { "particleCount must be positive" }
        val rnd = Random(seed)

        val strideP = JarvisCoreGeometry.STRIDE_PARTICLE
        val particleVertices = FloatArray(particleCount * strideP)
        val px = FloatArray(particleCount)
        val py = FloatArray(particleCount)
        val pz = FloatArray(particleCount)
        val pheat = FloatArray(particleCount)
        val tmp = FloatArray(3)

        for (i in 0 until particleCount) {
            val roll = rnd.nextFloat()
            val x: Float
            val y: Float
            val z: Float
            val heat: Float
            val size: Float
            val kind: Int

            when {
                roll < 0.22f -> {
                    // Organic twisting multi-lobe neural plasma heart (never a uniform sphere)
                    val t = rnd.nextFloat() * TWO_PI
                    val lobe = i % 5
                    val twist = t * 2f + lobe * 1.256637f
                    val spread = 0.035f + 0.29f * rnd.nextFloat().pow(1.25f)
                    val ribbon = 0.14f + 0.16f * sin(twist * 1.5f)
                    val lx = cos(t) * spread * 1.15f + cos(twist) * ribbon * 0.45f + gauss(rnd) * 0.025f
                    val ly = sin(t * 2f + lobe) * spread * 0.78f + sin(twist) * ribbon * 0.35f + gauss(rnd) * 0.025f
                    val lz = sin(t - lobe * 0.7f) * spread * 0.92f + gauss(rnd) * 0.028f
                    rotate3D(lx, ly, lz, lobe * 0.42f, lobe * 0.68f, -lobe * 0.31f, tmp)
                    x = tmp[0]
                    y = tmp[1]
                    z = tmp[2]
                    val dist = sqrt(x * x + y * y + z * z)
                    heat = (0.76f + 0.24f * (1f - (dist / 0.46f).coerceIn(0f, 1f))).coerceIn(0.68f, 1f)
                    size = 1.6f + 2.4f * rnd.nextFloat() + 1.4f * heat
                    kind = if (rnd.nextFloat() < 0.18f) 1 else 0
                }
                roll < 0.56f -> {
                    // Free-floating 3D neural particle nebula both INSIDE & OUTSIDE orbital rings
                    unitVector(rnd, tmp)
                    val outside = rnd.nextFloat() < 0.42f
                    val r = if (outside) {
                        0.82f + 0.50f * rnd.nextFloat().pow(0.88f)
                    } else {
                        0.20f + 0.62f * rnd.nextFloat().pow(0.82f)
                    }
                    val armAngle = r * 2.2f + tmp[1] * 1.4f + gauss(rnd) * 0.22f
                    val cs = cos(armAngle)
                    val sn = sin(armAngle)
                    val sx = tmp[0] * cs - tmp[2] * sn
                    val sz = tmp[0] * sn + tmp[2] * cs
                    // Organic anisotropic stretch so silhouette stays non-spherical
                    x = sx * r * 1.08f + gauss(rnd) * 0.032f
                    y = tmp[1] * r * 0.84f + 0.06f * sin(armAngle * 2f) + gauss(rnd) * 0.028f
                    z = sz * r * 0.96f + gauss(rnd) * 0.032f
                    heat = (0.72f - 0.62f * ((r - 0.20f) / 1.12f) + 0.16f * rnd.nextFloat()).coerceIn(0.08f, 0.86f)
                    val isHubNode = rnd.nextFloat() < 0.15f
                    size = if (isHubNode) 2.2f + rnd.nextFloat() * 2.0f else 0.75f + heat * 1.65f + rnd.nextFloat() * 1.05f
                    kind = if (isHubNode) 1 else 0
                }
                else -> {
                    // 7 irregular tilted 3D orbital particle streams with harmonic flutter & trails
                    val orbit = ORBITS[i % ORBITS.size]
                    val theta = rnd.nextFloat() * TWO_PI
                    val radialScatter = gauss(rnd) * (0.028f + 0.018f * rnd.nextFloat())
                    val zScatter = gauss(rnd) * 0.028f
                    val angleOffset = (i % 7) * 0.35f
                    val wobble = 1f +
                        orbit.wobbleAmp * sin(theta * orbit.wobbleFreq + orbit.tiltX * 3f) +
                        0.045f * cos(theta * 2f - orbit.tiltY * 2f + angleOffset)
                    val lx = cos(theta) * orbit.radiusX * wobble + radialScatter
                    val ly = sin(theta) * orbit.radiusY * wobble + radialScatter * 0.85f
                    val lz = orbit.zWaveAmp * sin(theta * 3f + orbit.tiltZ) + zScatter
                    rotate3D(lx, ly, lz, orbit.tiltX, orbit.tiltY, orbit.tiltZ, tmp)
                    x = tmp[0]
                    y = tmp[1]
                    z = tmp[2]
                    heat = (orbit.heat + 0.26f * rnd.nextFloat()).coerceIn(0.05f, 0.80f)
                    size = 0.75f + rnd.nextFloat() * 1.75f + (if (rnd.nextFloat() < 0.14f) 1.5f else 0f)
                    kind = 2
                }
            }

            px[i] = x
            py[i] = y
            pz[i] = z
            pheat[i] = heat

            val base = i * strideP
            particleVertices[base] = x
            particleVertices[base + 1] = y
            particleVertices[base + 2] = z
            particleVertices[base + 3] = size
            particleVertices[base + 4] = rnd.nextFloat()
            particleVertices[base + 5] = heat
            particleVertices[base + 6] = kind.toFloat()
        }

        // Delicate neural filament links spanning core <-> clouds <-> irregular orbital nodes
        val strideL = JarvisCoreGeometry.STRIDE_LINE
        val edgeList = ArrayList<IntArray>(2600)
        val candidateLimit = minOf(particleCount, 1800)
        val maxDistSq = 0.31f * 0.31f
        val minDistSq = 0.04f * 0.04f
        for (i in 0 until candidateLimit) {
            var linked = 0
            var j = i + 1
            while (j < candidateLimit && linked < 2) {
                val dx = px[i] - px[j]
                val dy = py[i] - py[j]
                val dz = pz[i] - pz[j]
                val d2 = dx * dx + dy * dy + dz * dz
                if (d2 in minDistSq..maxDistSq) {
                    edgeList.add(intArrayOf(i, j))
                    linked++
                }
                j += 4
            }
        }
        edgeList.sortBy { maxOf(it[0], it[1]) }

        val linkEdgeCount = edgeList.size
        val linkVertices = FloatArray(linkEdgeCount * 2 * strideL)
        val linkEdgeMaxParticle = IntArray(linkEdgeCount)
        for (e in 0 until linkEdgeCount) {
            val a = edgeList[e][0]
            val b = edgeList[e][1]
            linkEdgeMaxParticle[e] = maxOf(a, b)
            val base = e * 2 * strideL
            linkVertices[base] = px[a]
            linkVertices[base + 1] = py[a]
            linkVertices[base + 2] = pz[a]
            linkVertices[base + 3] = (e % 97) / 97f
            linkVertices[base + 4] = pheat[a]

            linkVertices[base + strideL] = px[b]
            linkVertices[base + strideL + 1] = py[b]
            linkVertices[base + strideL + 2] = pz[b]
            linkVertices[base + strideL + 3] = ((e + 17) % 97) / 97f
            linkVertices[base + strideL + 4] = pheat[b]
        }

        // Irregular 3D orbital energy curve segments + integrated radial micro-ticks along orbits
        val segsPerOrbit = 104
        val orbitSegments = ArrayList<Float>(ORBITS.size * segsPerOrbit * 3 * strideL)
        val aPos = FloatArray(3)
        val bPos = FloatArray(3)
        val tickOuter = FloatArray(3)
        ORBITS.forEachIndexed { oIdx, orbit ->
            for (s in 0 until segsPerOrbit) {
                // Organic asymmetric gaps so filaments shimmer & breathe instead of forming closed circles
                val modGap = (s + oIdx * 9) % 19
                if (modGap in 14..18) continue
                val t0 = (s.toFloat() / segsPerOrbit) * TWO_PI
                val t1 = ((s + 1).toFloat() / segsPerOrbit) * TWO_PI
                sampleOrbitPoint(orbit, t0, aPos, oIdx)
                sampleOrbitPoint(orbit, t1, bPos, oIdx)
                val phase0 = s.toFloat() / segsPerOrbit + oIdx * 0.19f
                val phase1 = (s + 1).toFloat() / segsPerOrbit + oIdx * 0.19f
                orbitSegments.add(aPos[0]); orbitSegments.add(aPos[1]); orbitSegments.add(aPos[2])
                orbitSegments.add(phase0); orbitSegments.add(orbit.heat)
                orbitSegments.add(bPos[0]); orbitSegments.add(bPos[1]); orbitSegments.add(bPos[2])
                orbitSegments.add(phase1); orbitSegments.add(orbit.heat)

                // Fine 3D radial micro-ticks protruding along selected outer orbital nodes
                if (s % 4 == 0) {
                    val tickScale = if (s % 12 == 0) 1.075f else 1.038f
                    tickOuter[0] = aPos[0] * tickScale
                    tickOuter[1] = aPos[1] * tickScale
                    tickOuter[2] = aPos[2] * tickScale
                    orbitSegments.add(aPos[0]); orbitSegments.add(aPos[1]); orbitSegments.add(aPos[2])
                    orbitSegments.add(phase0); orbitSegments.add((orbit.heat + 0.18f).coerceAtMost(0.95f))
                    orbitSegments.add(tickOuter[0]); orbitSegments.add(tickOuter[1]); orbitSegments.add(tickOuter[2])
                    orbitSegments.add(phase0 + 0.15f); orbitSegments.add(orbit.heat)
                }
            }
        }
        val orbitVertices = orbitSegments.toFloatArray()
        val orbitVertexCount = orbitVertices.size / strideL

        // Holographic RF diamond nodes/shards orbiting dynamically inside & outside strands
        val shardCount = 48
        val strideS = JarvisCoreGeometry.STRIDE_SHARD
        val shardVertices = FloatArray(shardCount * 3 * strideS)
        val bary = arrayOf(
            floatArrayOf(1f, 0f, 0f),
            floatArrayOf(0f, 1f, 0f),
            floatArrayOf(0f, 0f, 1f),
        )
        for (sh in 0 until shardCount) {
            val orbit = ORBITS[sh % ORBITS.size]
            val theta = (sh.toFloat() / shardCount) * TWO_PI + rnd.nextFloat() * 0.3f
            sampleOrbitPoint(orbit, theta, aPos, sh % ORBITS.size)
            val scale = 0.018f + rnd.nextFloat() * 0.022f
            val corners = Array(3) { cIdx ->
                val ang = cIdx * 2.094395f + rnd.nextFloat() * 0.45f
                floatArrayOf(
                    cos(ang) * scale,
                    sin(ang) * scale * 0.72f,
                    (rnd.nextFloat() - 0.5f) * scale * 0.55f,
                )
            }
            val phase = rnd.nextFloat() * TWO_PI
            val heat = 0.30f + 0.52f * rnd.nextFloat()
            for (v in 0 until 3) {
                val base = (sh * 3 + v) * strideS
                shardVertices[base] = aPos[0]
                shardVertices[base + 1] = aPos[1]
                shardVertices[base + 2] = aPos[2]
                shardVertices[base + 3] = corners[v][0]
                shardVertices[base + 4] = corners[v][1]
                shardVertices[base + 5] = corners[v][2]
                shardVertices[base + 6] = bary[v][0]
                shardVertices[base + 7] = bary[v][1]
                shardVertices[base + 8] = bary[v][2]
                shardVertices[base + 9] = phase
                shardVertices[base + 10] = heat
            }
        }

        return JarvisCoreGeometry(
            particleVertices = particleVertices,
            particleCount = particleCount,
            linkVertices = linkVertices,
            linkEdgeCount = linkEdgeCount,
            linkEdgeMaxParticle = linkEdgeMaxParticle,
            orbitVertices = orbitVertices,
            orbitVertexCount = orbitVertexCount,
            shardVertices = shardVertices,
            shardVertexCount = shardCount * 3,
        )
    }

    private fun sampleOrbitPoint(orbit: OrbitSpec, theta: Float, out: FloatArray, seedIdx: Int) {
        val wobble = 1f +
            orbit.wobbleAmp * sin(theta * orbit.wobbleFreq + orbit.tiltX * 3f) +
            0.045f * cos(theta * 2f - orbit.tiltY * 2f + seedIdx * 0.35f)
        val lx = cos(theta) * orbit.radiusX * wobble
        val ly = sin(theta) * orbit.radiusY * wobble
        val lz = orbit.zWaveAmp * sin(theta * 3f + orbit.tiltZ)
        rotate3D(lx, ly, lz, orbit.tiltX, orbit.tiltY, orbit.tiltZ, out)
    }

    private fun rotate3D(
        x: Float,
        y: Float,
        z: Float,
        rx: Float,
        ry: Float,
        rz: Float,
        out: FloatArray,
    ) {
        val cx = cos(rx); val sx = sin(rx)
        val y1 = y * cx - z * sx
        val z1 = y * sx + z * cx
        val cy = cos(ry); val sy = sin(ry)
        val x2 = x * cy + z1 * sy
        val z2 = -x * sy + z1 * cy
        val cz = cos(rz); val sz = sin(rz)
        out[0] = x2 * cz - y1 * sz
        out[1] = x2 * sz + y1 * cz
        out[2] = z2
    }

    private fun unitVector(rnd: Random, out: FloatArray) {
        var lenSq: Float
        var x: Float
        var y: Float
        var z: Float
        do {
            x = rnd.nextFloat() * 2f - 1f
            y = rnd.nextFloat() * 2f - 1f
            z = rnd.nextFloat() * 2f - 1f
            lenSq = x * x + y * y + z * z
        } while (lenSq < 0.0004f || lenSq > 1f)
        val inv = 1f / sqrt(lenSq)
        out[0] = x * inv
        out[1] = y * inv
        out[2] = z * inv
    }

    private fun gauss(rnd: Random): Float =
        (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat() - 1.5f) * 0.6666667f
}

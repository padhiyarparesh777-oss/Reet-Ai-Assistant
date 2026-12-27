package com.reet.reetu2.ui.hud

import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val TWO_PI = 6.2831855f

/**
 * GPU-ready geometry buffers for the REET AI JARVIS 3D RF Particle Core:
 * - Dense glowing emerald-green core sphere/cluster (~1,150 particles)
 * - Cyan radio-frequency particle clouds & trailing streams (~1,550 particles)
 * - 4 irregular tilted 3D orbital rings with flowing particle trails (~1,700 particles)
 * - Connected RF neighbor links (`GL_LINES`), irregular 3D orbital ring curves (`GL_LINES`),
 *   and RF diamond-hex shards (`GL_TRIANGLES`).
 *
 * Vertex layouts:
 * - particles: 7 floats — pos.xyz, size, phase, heat (0=outer cyan -> 1=hot green center), kind (0=core/cloud, 1=bright node, 2=orbital trail)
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
    const val FULL_PARTICLE_COUNT = 4400
    const val DEFAULT_SEED = 20261227L

    val shared: JarvisCoreGeometry by lazy { generate(FULL_PARTICLE_COUNT, DEFAULT_SEED) }

    private data class OrbitSpec(
        val radiusX: Float,
        val radiusY: Float,
        val tiltX: Float,
        val tiltY: Float,
        val tiltZ: Float,
        val wobbleAmp: Float,
        val wobbleFreq: Int,
        val heat: Float,
    )

    private val ORBITS = listOf(
        OrbitSpec(0.84f, 0.72f, 0.48f, -0.32f, 0.18f, 0.055f, 5, 0.34f),
        OrbitSpec(0.96f, 0.66f, -0.68f, 0.44f, -0.25f, 0.072f, 4, 0.24f),
        OrbitSpec(0.74f, 0.88f, 1.05f, 0.24f, 0.54f, 0.048f, 6, 0.42f),
        OrbitSpec(1.06f, 0.78f, -0.24f, -0.92f, 0.36f, 0.068f, 3, 0.18f),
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
                roll < 0.27f -> {
                    // Dense glowing emerald-green center core
                    unitVector(rnd, tmp)
                    val radius = 0.03f + 0.38f * rnd.nextFloat().pow(1.45f)
                    x = tmp[0] * radius + gauss(rnd) * 0.014f
                    y = tmp[1] * radius + gauss(rnd) * 0.014f
                    z = tmp[2] * radius + gauss(rnd) * 0.014f
                    heat = (0.76f + 0.24f * (1f - radius / 0.45f)).coerceIn(0.68f, 1f)
                    size = 1.9f + 2.3f * rnd.nextFloat() + 1.5f * heat
                    kind = if (rnd.nextFloat() < 0.14f) 1 else 0
                }
                roll < 0.62f -> {
                    // Cyan-to-green RF particle shell & trailing arcs around the core
                    unitVector(rnd, tmp)
                    val r = 0.34f + 0.56f * rnd.nextFloat().pow(0.85f)
                    val swirl = r * 1.45f + gauss(rnd) * 0.18f
                    val cs = cos(swirl)
                    val sn = sin(swirl)
                    val sx = tmp[0] * cs - tmp[2] * sn
                    val sz = tmp[0] * sn + tmp[2] * cs
                    x = sx * r + gauss(rnd) * 0.025f
                    y = tmp[1] * r * 0.86f + gauss(rnd) * 0.025f
                    z = sz * r + gauss(rnd) * 0.025f
                    heat = (0.68f - 0.55f * ((r - 0.34f) / 0.56f) + 0.12f * rnd.nextFloat()).coerceIn(0.12f, 0.82f)
                    size = 1.0f + heat * 1.9f + rnd.nextFloat() * 1.2f
                    kind = if (rnd.nextFloat() < 0.12f) 1 else 0
                }
                else -> {
                    // Irregular tilted 3D orbital rings with cyan RF particle trails
                    val orbit = ORBITS[i % ORBITS.size]
                    val theta = rnd.nextFloat() * TWO_PI
                    val radialNoise = gauss(rnd) * 0.032f
                    val verticalNoise = gauss(rnd) * 0.024f
                    val wobble = 1f + orbit.wobbleAmp * sin(theta * orbit.wobbleFreq + orbit.tiltX * 3f) +
                        0.03f * cos(theta * 3f - orbit.tiltY * 2f)
                    val lx = cos(theta) * orbit.radiusX * wobble + radialNoise
                    val ly = sin(theta) * orbit.radiusY * wobble + radialNoise
                    val lz = verticalNoise
                    rotate3D(lx, ly, lz, orbit.tiltX, orbit.tiltY, orbit.tiltZ, tmp)
                    x = tmp[0]
                    y = tmp[1]
                    z = tmp[2]
                    heat = (orbit.heat + 0.22f * rnd.nextFloat()).coerceIn(0.06f, 0.68f)
                    size = 0.9f + rnd.nextFloat() * 1.8f + (if (rnd.nextFloat() < 0.15f) 1.4f else 0f)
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

        // Connected RF neighbor links across a deterministic sample so links stay fast & rich
        val strideL = JarvisCoreGeometry.STRIDE_LINE
        val edgeList = ArrayList<IntArray>(1800)
        val candidateLimit = minOf(particleCount, 1200)
        val maxDistSq = 0.22f * 0.22f
        val minDistSq = 0.03f * 0.03f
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
                j += 3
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
            linkVertices[base + strideL + 3] = ((e + 11) % 97) / 97f
            linkVertices[base + strideL + 4] = pheat[b]
        }

        // Irregular 3D orbital ring line segments
        val segsPerOrbit = 96
        val orbitSegments = ArrayList<Float>(ORBITS.size * segsPerOrbit * 2 * strideL)
        val aPos = FloatArray(3)
        val bPos = FloatArray(3)
        ORBITS.forEachIndexed { oIdx, orbit ->
            for (s in 0 until segsPerOrbit) {
                // Leave small asymmetric gaps so rings look like technical HUD telemetry arcs
                if ((s + oIdx * 7) % 16 in 13..15) continue
                val t0 = (s.toFloat() / segsPerOrbit) * TWO_PI
                val t1 = ((s + 1).toFloat() / segsPerOrbit) * TWO_PI
                sampleOrbitPoint(orbit, t0, aPos)
                sampleOrbitPoint(orbit, t1, bPos)
                val phase0 = s.toFloat() / segsPerOrbit + oIdx * 0.23f
                val phase1 = (s + 1).toFloat() / segsPerOrbit + oIdx * 0.23f
                orbitSegments.add(aPos[0]); orbitSegments.add(aPos[1]); orbitSegments.add(aPos[2])
                orbitSegments.add(phase0); orbitSegments.add(orbit.heat)
                orbitSegments.add(bPos[0]); orbitSegments.add(bPos[1]); orbitSegments.add(bPos[2])
                orbitSegments.add(phase1); orbitSegments.add(orbit.heat)
            }
        }
        val orbitVertices = orbitSegments.toFloatArray()
        val orbitVertexCount = orbitVertices.size / strideL

        // RF holographic shards along inner/mid orbits
        val shardCount = 36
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
            sampleOrbitPoint(orbit, theta, aPos)
            val scale = 0.022f + rnd.nextFloat() * 0.025f
            val corners = Array(3) { cIdx ->
                val ang = cIdx * 2.094395f + rnd.nextFloat() * 0.4f
                floatArrayOf(
                    cos(ang) * scale,
                    sin(ang) * scale * 0.72f,
                    (rnd.nextFloat() - 0.5f) * scale * 0.5f,
                )
            }
            val phase = rnd.nextFloat() * TWO_PI
            val heat = 0.32f + 0.45f * rnd.nextFloat()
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

    private fun sampleOrbitPoint(orbit: OrbitSpec, theta: Float, out: FloatArray) {
        val wobble = 1f + orbit.wobbleAmp * sin(theta * orbit.wobbleFreq + orbit.tiltX * 3f) +
            0.03f * cos(theta * 3f - orbit.tiltY * 2f)
        val lx = cos(theta) * orbit.radiusX * wobble
        val ly = sin(theta) * orbit.radiusY * wobble
        val lz = 0.025f * sin(theta * 2f + orbit.tiltZ)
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

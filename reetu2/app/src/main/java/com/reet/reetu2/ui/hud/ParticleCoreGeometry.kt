package com.reet.reetu2.ui.hud

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val TWO_PI = 6.2831855f
private const val MAX_CORE_RADIUS = 1.18f

/**
 * GPU-ready geometry buffers for the organic 3D particle core.
 *
 * Layouts (all little-endian float arrays uploaded directly to OpenGL):
 * - particles: 7 floats/vertex — pos.xyz, size, phase, heat, kind
 * - links/filaments: 5 floats/vertex — pos.xyz, phase, heat (pairs for GL_LINES)
 * - shards: 11 floats/vertex — center.xyz, corner.xyz, bary.xyz, phase, heat
 *
 * Links are stored in ascending order of their highest particle endpoint so a
 * lower-quality tier can draw a prefix of particles together with exactly the
 * links whose endpoints are both present. No rings, orbits, or circular HUD
 * geometry are generated: the shape is an asymmetric 3D cluster of lobes,
 * uneven tendrils, drifting wisps, bright knots and holographic shards.
 */
internal class CoreParticleGeometry(
    val particleVertices: FloatArray,
    val particleCount: Int,
    val linkVertices: FloatArray,
    val linkEdgeCount: Int,
    val linkEdgeMaxParticle: IntArray,
    val filamentVertices: FloatArray,
    val filamentVertexCount: Int,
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

    fun filamentVertexCountFor(lineFraction: Float): Int {
        val vertices = (filamentVertexCount * lineFraction.coerceIn(0f, 1f)).toInt()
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

internal object ParticleCoreGeometryFactory {
    const val FULL_PARTICLE_COUNT = 4200
    const val DEFAULT_SEED = 20261225L

    val shared: CoreParticleGeometry by lazy { generate(FULL_PARTICLE_COUNT, DEFAULT_SEED) }

    fun generate(
        particleCount: Int = FULL_PARTICLE_COUNT,
        seed: Long = DEFAULT_SEED,
    ): CoreParticleGeometry {
        require(particleCount > 0) { "particleCount must be positive" }
        val rnd = Random(seed)

        // ---------------------------------------------------------------
        // Asymmetric 3D lobe clusters (the main living-galaxy silhouette).
        // ---------------------------------------------------------------
        val lobeCount = 7
        val lobeCenter = FloatArray(lobeCount * 3)
        val lobeU = FloatArray(lobeCount * 3)
        val lobeV = FloatArray(lobeCount * 3)
        val lobeW = FloatArray(lobeCount * 3)
        val lobeScale = FloatArray(lobeCount * 3)
        val lobeCum = FloatArray(lobeCount)
        val dir = FloatArray(3)
        val basisU = FloatArray(3)
        val basisV = FloatArray(3)
        var lobeWeightSum = 0f
        for (l in 0 until lobeCount) {
            unitVector(rnd, dir)
            val dist = 0.26f + 0.34f * rnd.nextFloat()
            lobeCenter[l * 3] = dir[0] * dist
            lobeCenter[l * 3 + 1] = dir[1] * dist
            lobeCenter[l * 3 + 2] = dir[2] * dist
            buildBasis(dir, basisU, basisV)
            for (k in 0 until 3) {
                lobeU[l * 3 + k] = basisU[k]
                lobeV[l * 3 + k] = basisV[k]
                lobeW[l * 3 + k] = dir[k]
            }
            lobeScale[l * 3] = 0.14f + 0.26f * rnd.nextFloat()
            lobeScale[l * 3 + 1] = 0.08f + 0.18f * rnd.nextFloat()
            lobeScale[l * 3 + 2] = 0.06f + 0.15f * rnd.nextFloat()
            lobeWeightSum += 0.55f + 0.90f * rnd.nextFloat()
            lobeCum[l] = lobeWeightSum
        }

        // ---------------------------------------------------------------
        // Uneven 3D tendril arms: different starts, lengths, wind directions
        // and out-of-plane tilts so no ring/spiral symmetry can form.
        // ---------------------------------------------------------------
        val armCount = 5
        val armAngle0 = floatArrayOf(-0.62f, 1.12f, 2.48f, 3.72f, 4.96f)
        val armWind = floatArrayOf(2.75f, 2.10f, -2.55f, 1.70f, 3.15f)
        val armLength = floatArrayOf(1.00f, 0.76f, 1.06f, 0.60f, 0.86f)
        val armStart = floatArrayOf(0.13f, 0.17f, 0.11f, 0.19f, 0.15f)
        val armTiltX = floatArrayOf(0.20f, -0.34f, 0.42f, -0.20f, 0.30f)
        val armTiltY = floatArrayOf(-0.16f, 0.28f, 0.12f, -0.38f, 0.34f)
        val armWeight = floatArrayOf(1.20f, 0.85f, 0.95f, 0.60f, 0.80f)
        val armCum = FloatArray(armCount)
        var armWeightSum = 0f
        for (a in 0 until armCount) {
            armWeightSum += armWeight[a]
            armCum[a] = armWeightSum
        }

        val strideP = CoreParticleGeometry.STRIDE_PARTICLE
        val particleVertices = FloatArray(particleCount * strideP)
        val px = FloatArray(particleCount)
        val py = FloatArray(particleCount)
        val pz = FloatArray(particleCount)
        val pheat = FloatArray(particleCount)
        val tmp = FloatArray(3)

        for (i in 0 until particleCount) {
            val roll = rnd.nextFloat()
            var x: Float
            var y: Float
            var z: Float
            var heat: Float
            var size: Float
            var kind: Int

            if (roll < 0.11f) {
                // Dense white-hot core knot, offset by irregular jitter.
                unitVector(rnd, tmp)
                val radius = 0.035f + 0.33f * rnd.nextFloat().pow(1.55f)
                x = tmp[0] * radius + gauss(rnd) * 0.018f
                y = tmp[1] * radius + gauss(rnd) * 0.018f
                z = tmp[2] * radius + gauss(rnd) * 0.018f
                heat = (0.86f + 0.14f * rnd.nextFloat()).coerceAtMost(1f)
                size = 2.0f + 2.4f * rnd.nextFloat() + 1.6f * heat
                kind = if (rnd.nextFloat() < 0.10f) 1 else 0
            } else if (roll < 0.56f) {
                // Curved 3D tendril arm.
                val pick = rnd.nextFloat() * armWeightSum
                var arm = armCount - 1
                for (a in 0 until armCount) {
                    if (pick <= armCum[a]) {
                        arm = a
                        break
                    }
                }
                val t = rnd.nextFloat().pow(0.92f)
                val theta = armAngle0[arm] + armWind[arm] * t +
                    gauss(rnd) * (0.035f + 0.070f * t)
                val r = armStart[arm] + (armLength[arm] - armStart[arm]) * t
                val thick = gauss(rnd) * (0.016f + 0.085f * t)
                val ax = cos(theta) * r - sin(theta) * thick
                val ay = sin(theta) * r + cos(theta) * thick
                val az = gauss(rnd) * (0.020f + 0.115f * t)
                val tx = armTiltX[arm] * t
                val ty = armTiltY[arm] * t
                val cxt = cos(tx)
                val sxt = sin(tx)
                val y1 = ay * cxt - az * sxt
                val z1 = ay * sxt + az * cxt
                val cyt = cos(ty)
                val syt = sin(ty)
                x = ax * cyt + z1 * syt
                y = y1
                z = -ax * syt + z1 * cyt
                heat = (0.92f - 0.64f * t + 0.12f * rnd.nextFloat()).coerceIn(0.16f, 1f)
                size = 1.0f + heat * 2.2f + rnd.nextFloat() * 1.3f
                val kr = rnd.nextFloat()
                kind = when {
                    kr < 0.72f -> 0
                    kr < 0.90f -> 1
                    else -> 2
                }
            } else if (roll < 0.86f) {
                // Lumpy anisotropic cloud lobe.
                val target = rnd.nextFloat() * lobeWeightSum
                var lobe = lobeCount - 1
                for (l in 0 until lobeCount) {
                    if (target <= lobeCum[l]) {
                        lobe = l
                        break
                    }
                }
                val gx = gauss(rnd) * lobeScale[lobe * 3]
                val gy = gauss(rnd) * lobeScale[lobe * 3 + 1]
                val gz = gauss(rnd) * lobeScale[lobe * 3 + 2]
                x = lobeCenter[lobe * 3] +
                    lobeU[lobe * 3] * gx + lobeV[lobe * 3] * gy + lobeW[lobe * 3] * gz
                y = lobeCenter[lobe * 3 + 1] +
                    lobeU[lobe * 3 + 1] * gx + lobeV[lobe * 3 + 1] * gy + lobeW[lobe * 3 + 1] * gz
                z = lobeCenter[lobe * 3 + 2] +
                    lobeU[lobe * 3 + 2] * gx + lobeV[lobe * 3 + 2] * gy + lobeW[lobe * 3 + 2] * gz
                val centerDist = sqrt(x * x + y * y + z * z)
                heat = (0.24f + 0.38f * rnd.nextFloat() +
                    (0.62f - centerDist).coerceAtLeast(0f) * 0.35f).coerceIn(0.12f, 0.9f)
                size = 0.85f + heat * 2.1f + rnd.nextFloat() * 1.1f
                val kr = rnd.nextFloat()
                kind = when {
                    kr < 0.72f -> 0
                    kr < 0.90f -> 1
                    else -> 2
                }
            } else if (roll < 0.965f) {
                // Sparse outer wisps biased toward the lobe directions.
                val target = rnd.nextFloat() * lobeWeightSum
                var lobe = lobeCount - 1
                for (l in 0 until lobeCount) {
                    if (target <= lobeCum[l]) {
                        lobe = l
                        break
                    }
                }
                val cx = lobeCenter[lobe * 3]
                val cy = lobeCenter[lobe * 3 + 1]
                val cz = lobeCenter[lobe * 3 + 2]
                val clen = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(0.001f)
                unitVector(rnd, tmp)
                var dx = cx / clen * 0.55f + tmp[0] * 0.85f
                var dy = cy / clen * 0.55f + tmp[1] * 0.85f
                var dz = cz / clen * 0.55f + tmp[2] * 0.85f
                val dlen = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.001f)
                dx /= dlen
                dy /= dlen
                dz /= dlen
                val radius = 0.55f + 0.58f * rnd.nextFloat()
                x = dx * radius + gauss(rnd) * 0.035f
                y = dy * radius + gauss(rnd) * 0.035f
                z = dz * radius + gauss(rnd) * 0.035f
                heat = 0.10f + 0.32f * rnd.nextFloat()
                size = 0.75f + 1.6f * heat + rnd.nextFloat() * 0.9f
                kind = if (rnd.nextFloat() < 0.16f) 2 else 0
            } else {
                // Bright hero shards scattered through the lobes.
                val target = rnd.nextFloat() * lobeWeightSum
                var lobe = lobeCount - 1
                for (l in 0 until lobeCount) {
                    if (target <= lobeCum[l]) {
                        lobe = l
                        break
                    }
                }
                val gx = gauss(rnd) * lobeScale[lobe * 3] * 1.15f
                val gy = gauss(rnd) * lobeScale[lobe * 3 + 1] * 1.15f
                val gz = gauss(rnd) * lobeScale[lobe * 3 + 2] * 1.15f
                x = lobeCenter[lobe * 3] +
                    lobeU[lobe * 3] * gx + lobeV[lobe * 3] * gy + lobeW[lobe * 3] * gz
                y = lobeCenter[lobe * 3 + 1] +
                    lobeU[lobe * 3 + 1] * gx + lobeV[lobe * 3 + 1] * gy + lobeW[lobe * 3 + 1] * gz
                z = lobeCenter[lobe * 3 + 2] +
                    lobeU[lobe * 3 + 2] * gx + lobeV[lobe * 3 + 2] * gy + lobeW[lobe * 3 + 2] * gz
                heat = 0.90f + 0.10f * rnd.nextFloat()
                size = 4.0f + 2.8f * rnd.nextFloat()
                kind = if (rnd.nextFloat() < 0.65f) 1 else 0
            }

            // Low-frequency organic warp prevents any clean geometric silhouette.
            val wx = x + 0.085f * sin(y * 3.7f + 0.8f) + 0.032f * sin(z * 5.9f + 2.1f)
            val wy = y + 0.085f * sin(z * 4.1f + 1.9f) + 0.032f * sin(x * 6.3f + 0.4f)
            val wz = z + 0.085f * sin(x * 3.9f + 3.2f) + 0.032f * sin(y * 5.7f + 1.2f)
            val len = sqrt(wx * wx + wy * wy + wz * wz)
            val scale = if (len > MAX_CORE_RADIUS) MAX_CORE_RADIUS / len else 1f
            val fx = wx * scale
            val fy = wy * scale
            val fz = wz * scale
            val clampedHeat = heat.coerceIn(0f, 1f)
            px[i] = fx
            py[i] = fy
            pz[i] = fz
            pheat[i] = clampedHeat

            val base = i * strideP
            particleVertices[base] = fx
            particleVertices[base + 1] = fy
            particleVertices[base + 2] = fz
            particleVertices[base + 3] = size
            particleVertices[base + 4] = rnd.nextFloat() * TWO_PI
            particleVertices[base + 5] = clampedHeat
            particleVertices[base + 6] = kind.toFloat()
        }

        // ---------------------------------------------------------------
        // Glowing neighbor connections via a deterministic spatial hash.
        // Each particle is linked to its closest higher-index neighbour so
        // sorting by the higher index gives valid prefix draw counts.
        // ---------------------------------------------------------------
        val cellSize = 0.13f
        val grid = HashMap<Long, MutableList<Int>>(particleCount * 2)
        val ix = IntArray(particleCount)
        val iy = IntArray(particleCount)
        val iz = IntArray(particleCount)
        for (i in 0 until particleCount) {
            ix[i] = floor(px[i] / cellSize).toInt()
            iy[i] = floor(py[i] / cellSize).toInt()
            iz[i] = floor(pz[i] / cellSize).toInt()
            val list = grid.getOrPut(cellKey(ix[i], iy[i], iz[i])) { ArrayList(6) }
            list.add(i)
        }
        val edgeI = ArrayList<Int>(particleCount)
        val edgeJ = ArrayList<Int>(particleCount)
        val maxDist2 = cellSize * cellSize
        for (i in 0 until particleCount) {
            var bestJ = -1
            var bestD2 = maxDist2
            for (dx in -1..1) {
                for (dy in -1..1) {
                    for (dz in -1..1) {
                        val list = grid[cellKey(ix[i] + dx, iy[i] + dy, iz[i] + dz)]
                            ?: continue
                        for (j in list) {
                            if (j <= i) continue
                            val ddx = px[j] - px[i]
                            val ddy = py[j] - py[i]
                            val ddz = pz[j] - pz[i]
                            val d2 = ddx * ddx + ddy * ddy + ddz * ddz
                            if (d2 < bestD2) {
                                bestD2 = d2
                                bestJ = j
                            }
                        }
                    }
                }
            }
            if (bestJ >= 0) {
                edgeI.add(i)
                edgeJ.add(bestJ)
            }
        }
        val edgeOrder = (0 until edgeI.size).sortedWith(
            compareBy<Int> { edgeJ[it] }.thenBy { edgeI[it] },
        )
        val strideL = CoreParticleGeometry.STRIDE_LINE
        val linkEdgeCount = edgeOrder.size
        val linkVertices = FloatArray(linkEdgeCount * 2 * strideL)
        val linkMaxParticle = IntArray(linkEdgeCount)
        for (k in 0 until linkEdgeCount) {
            val edge = edgeOrder[k]
            val i = edgeI[edge]
            val j = edgeJ[edge]
            val phase = rnd.nextFloat() * TWO_PI
            val heat = ((pheat[i] + pheat[j]) * 0.5f).coerceIn(0f, 1f)
            val baseA = (k * 2) * strideL
            linkVertices[baseA] = px[i]
            linkVertices[baseA + 1] = py[i]
            linkVertices[baseA + 2] = pz[i]
            linkVertices[baseA + 3] = phase
            linkVertices[baseA + 4] = heat
            val baseB = baseA + strideL
            linkVertices[baseB] = px[j]
            linkVertices[baseB + 1] = py[j]
            linkVertices[baseB + 2] = pz[j]
            linkVertices[baseB + 3] = phase
            linkVertices[baseB + 4] = heat
            linkMaxParticle[k] = j
        }

        // ---------------------------------------------------------------
        // Flowing energy filaments: curved 3D line strips radiating into
        // the lobes with travelling brightness pulses.
        // ---------------------------------------------------------------
        val filamentCurves = 9
        val filamentSegments = 22
        val filamentVertices = FloatArray(
            filamentCurves * filamentSegments * 2 * strideL,
        )
        var fvi = 0
        val prev = FloatArray(3)
        val cur = FloatArray(3)
        for (c in 0 until filamentCurves) {
            unitVector(rnd, dir)
            buildBasis(dir, basisU, basisV)
            val start = 0.07f + 0.10f * rnd.nextFloat()
            val length = 0.58f + 0.50f * rnd.nextFloat()
            val bend1 = 0.16f + 0.26f * rnd.nextFloat()
            val bend2 = 0.12f + 0.24f * rnd.nextFloat()
            val freq1 = (1.1f + 1.7f * rnd.nextFloat()) * TWO_PI
            val freq2 = (0.9f + 1.8f * rnd.nextFloat()) * TWO_PI
            val phase = rnd.nextFloat() * TWO_PI
            val phaseOff = rnd.nextFloat() * TWO_PI

            fun pointAt(t: Float, out: FloatArray) {
                val r = start + length * t
                val b1 = bend1 * sin(t * freq1 + phase) * t
                val b2 = bend2 * cos(t * freq2 + phase * 0.7f) * t
                val qx = dir[0] * r + basisU[0] * b1 + basisV[0] * b2
                val qy = dir[1] * r + basisU[1] * b1 + basisV[1] * b2
                val qz = dir[2] * r + basisU[2] * b1 + basisV[2] * b2
                val qlen = sqrt(qx * qx + qy * qy + qz * qz)
                val sc = if (qlen > 1.20f) 1.20f / qlen else 1f
                out[0] = qx * sc
                out[1] = qy * sc
                out[2] = qz * sc
            }

            for (seg in 0 until filamentSegments) {
                val t0 = seg / filamentSegments.toFloat()
                val t1 = (seg + 1) / filamentSegments.toFloat()
                pointAt(t0, prev)
                pointAt(t1, cur)
                val h0 = (0.90f - 0.45f * t0).coerceIn(0.2f, 1f)
                val h1 = (0.90f - 0.45f * t1).coerceIn(0.2f, 1f)
                filamentVertices[fvi] = prev[0]
                filamentVertices[fvi + 1] = prev[1]
                filamentVertices[fvi + 2] = prev[2]
                filamentVertices[fvi + 3] = phaseOff + t0 * 7.5f
                filamentVertices[fvi + 4] = h0
                fvi += strideL
                filamentVertices[fvi] = cur[0]
                filamentVertices[fvi + 1] = cur[1]
                filamentVertices[fvi + 2] = cur[2]
                filamentVertices[fvi + 3] = phaseOff + t1 * 7.5f
                filamentVertices[fvi + 4] = h1
                fvi += strideL
            }
        }

        // ---------------------------------------------------------------
        // Floating holographic shards (barycentric triangles).
        // ---------------------------------------------------------------
        val shardCount = maxOf(24, particleCount / 36)
        val strideS = CoreParticleGeometry.STRIDE_SHARD
        val shardVertices = FloatArray(shardCount * 3 * strideS)
        var svi = 0
        val corner = FloatArray(3)
        val bary = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        for (s in 0 until shardCount) {
            unitVector(rnd, dir)
            buildBasis(dir, basisU, basisV)
            val radius = 0.34f + 0.78f * rnd.nextFloat()
            val cx = dir[0] * radius
            val cy = dir[1] * radius
            val cz = dir[2] * radius
            val s1 = 0.016f + 0.042f * rnd.nextFloat()
            val s2 = 0.014f + 0.038f * rnd.nextFloat()
            val skew = rnd.nextFloat() * 0.6f - 0.3f
            val phase = rnd.nextFloat() * TWO_PI
            val heat = 0.55f + 0.45f * rnd.nextFloat()
            for (v in 0 until 3) {
                val cu = when (v) {
                    0 -> s1
                    1 -> -s1 * 0.60f
                    else -> s1 * skew
                }
                val cv = when (v) {
                    0 -> 0f
                    1 -> s2
                    else -> -s2 * 0.80f
                }
                corner[0] = basisU[0] * cu + basisV[0] * cv
                corner[1] = basisU[1] * cu + basisV[1] * cv
                corner[2] = basisU[2] * cu + basisV[2] * cv
                shardVertices[svi] = cx
                shardVertices[svi + 1] = cy
                shardVertices[svi + 2] = cz
                shardVertices[svi + 3] = corner[0]
                shardVertices[svi + 4] = corner[1]
                shardVertices[svi + 5] = corner[2]
                shardVertices[svi + 6] = bary[v * 3]
                shardVertices[svi + 7] = bary[v * 3 + 1]
                shardVertices[svi + 8] = bary[v * 3 + 2]
                shardVertices[svi + 9] = phase
                shardVertices[svi + 10] = heat
                svi += strideS
            }
        }

        return CoreParticleGeometry(
            particleVertices = particleVertices,
            particleCount = particleCount,
            linkVertices = linkVertices,
            linkEdgeCount = linkEdgeCount,
            linkEdgeMaxParticle = linkMaxParticle,
            filamentVertices = filamentVertices,
            filamentVertexCount = fvi / strideL,
            shardVertices = shardVertices,
            shardVertexCount = svi / strideS,
        )
    }

    private fun gauss(rnd: Random): Float {
        val u1 = rnd.nextFloat().coerceAtLeast(1e-5f)
        val u2 = rnd.nextFloat()
        return sqrt(-2f * ln(u1)) * cos(TWO_PI * u2)
    }

    private fun unitVector(rnd: Random, out: FloatArray) {
        while (true) {
            val x = gauss(rnd)
            val y = gauss(rnd)
            val z = gauss(rnd)
            val len = sqrt(x * x + y * y + z * z)
            if (len > 1e-4f) {
                out[0] = x / len
                out[1] = y / len
                out[2] = z / len
                return
            }
        }
    }

    private fun buildBasis(d: FloatArray, u: FloatArray, v: FloatArray) {
        val refX = if (abs(d[0]) < 0.8f) 1f else 0f
        val refY = if (abs(d[0]) < 0.8f) 0f else 1f
        var ux = d[1] * 0f - d[2] * refY
        var uy = d[2] * refX - d[0] * 0f
        var uz = d[0] * refY - d[1] * refX
        val ul = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-5f)
        ux /= ul
        uy /= ul
        uz /= ul
        u[0] = ux
        u[1] = uy
        u[2] = uz
        v[0] = d[1] * uz - d[2] * uy
        v[1] = d[2] * ux - d[0] * uz
        v[2] = d[0] * uy - d[1] * ux
    }

    private fun cellKey(ix: Int, iy: Int, iz: Int): Long =
        ((ix + 128).toLong() shl 16) or
            ((iy + 128).toLong() shl 8) or
            (iz + 128).toLong()
}

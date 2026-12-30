package com.reet.reetu2.phone

/**
 * Pure-Kotlin brightness scaling helpers so JVM tests can verify ColorOS
 * 0..2047 / 0..4095 panels without Android framework dependencies.
 */
object BrightnessScale {

    data class Range(val min: Int, val max: Int)

    fun resolveRange(
        observed: Int,
        rawMin: Int? = null,
        rawMax: Int? = null,
        rawDefault: Int? = null,
    ): Range {
        val min = (rawMin ?: 0).coerceAtLeast(0)
        val probe = maxOf(observed, rawDefault ?: 0)
        val observedMax = when {
            probe > 4095 -> maxOf(8191, probe)
            probe > 2047 -> 4095
            probe > 255 -> 2047
            else -> 255
        }
        val max = (rawMax?.takeIf { it > min && it >= probe } ?: observedMax)
            .coerceAtLeast(min + 1)
        return Range(min, max)
    }

    fun percentOf(value: Int, range: Range): Int {
        val span = range.max - range.min
        if (span <= 0) return 0
        val clamped = (value - range.min).coerceIn(0, span)
        return (((clamped.toLong() * 100L) + (span.toLong() / 2L)) / span.toLong())
            .toInt()
            .coerceIn(0, 100)
    }

    fun valueForPercent(percent: Int, range: Range): Int {
        val pct = percent.coerceIn(0, 100)
        val span = (range.max - range.min).toLong()
        return (range.min + (((span * pct) + 50L) / 100L).toInt()).coerceIn(range.min, range.max)
    }
}

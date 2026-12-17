package com.cehome.app.hub

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** The filters of the Hub's equalizer, with the number each one has on the wire. */
enum class FilterType(val code: Int, val hasQ: Boolean, val hasGain: Boolean) {
    PEAK(7, true, true),
    LOW_SHELF(6, false, true),
    HIGH_SHELF(5, false, true),
    HIGH_PASS(2, true, false),
    HIGH_PASS_SOFT(1, false, false),
    LOW_PASS(4, true, false),
    LOW_PASS_SOFT(3, false, false),
}

/**
 * One filter of a speaker's curve. The Hub does no sums: whoever writes a filter also sends its five coefficients,
 * worked out here as Platin's app does (Ce/docs/SURROUND_HUB.md). [q] is in hundredths and [gain] in whole dB.
 */
data class HubFilter(val type: FilterType, val hz: Int, val q: Int = 100, val gain: Int = 0) {

    /** b2, b1, b0, -a2 and -a1, with a0 = 1: the order of the wire. */
    fun coefficients(): DoubleArray {
        val w = 2 * PI * hz / SAMPLE_RATE
        val c = cos(w)
        val s = sin(w)
        val a = 10.0.pow(gain / 40.0)
        val alpha = s / (2 * q / 100.0)
        val b: DoubleArray
        val d: DoubleArray
        when (type) {
            FilterType.PEAK -> {
                b = doubleArrayOf(1 + alpha * a, -2 * c, 1 - alpha * a)
                d = doubleArrayOf(1 + alpha / a, -2 * c, 1 - alpha / a)
            }
            FilterType.LOW_SHELF, FilterType.HIGH_SHELF -> {
                val low = if (type == FilterType.LOW_SHELF) 1 else -1
                val k = 2 * sqrt(a) * s / sqrt(2.0)
                b = doubleArrayOf(a * ((a + 1) - low * (a - 1) * c + k), low * 2 * a * ((a - 1) - low * (a + 1) * c), a * ((a + 1) - low * (a - 1) * c - k))
                d = doubleArrayOf((a + 1) + low * (a - 1) * c + k, -low * 2 * ((a - 1) + low * (a + 1) * c), (a + 1) + low * (a - 1) * c - k)
            }
            FilterType.HIGH_PASS -> {
                b = doubleArrayOf((1 + c) / 2, -(1 + c), (1 + c) / 2)
                d = doubleArrayOf(1 + alpha, -2 * c, 1 - alpha)
            }
            FilterType.LOW_PASS -> {
                b = doubleArrayOf((1 - c) / 2, 1 - c, (1 - c) / 2)
                d = doubleArrayOf(1 + alpha, -2 * c, 1 - alpha)
            }
            FilterType.HIGH_PASS_SOFT, FilterType.LOW_PASS_SOFT -> {
                val k = tan(w / 2)
                b = if (type == FilterType.HIGH_PASS_SOFT) doubleArrayOf(1.0, -1.0, 0.0) else doubleArrayOf(k, k, 0.0)
                d = doubleArrayOf(1 + k, k - 1, 0.0)
            }
        }
        return doubleArrayOf(b[2] / d[0], b[1] / d[0], b[0] / d[0], -d[2] / d[0], -d[1] / d[0])
    }

    /** The coefficients as the Hub wants them: fixed point with 24 binary places. */
    fun words(): IntArray = coefficients().map { (it * (1 shl 24)).roundToLong().toInt() }.toIntArray()

    companion object {
        const val SAMPLE_RATE = 96_000.0
        const val LOWEST = 20
        const val HIGHEST = 20_000

        /** How many dB [filters] raise or lower each of [frequencies]. */
        fun response(filters: Collection<HubFilter>, frequencies: List<Double>): List<Double> {
            val all = filters.map { it.coefficients() }
            return frequencies.map { hz ->
                val w = 2 * PI * hz / SAMPLE_RATE
                val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
                all.sumOf { (b2, b1, b0, a2, a1) ->
                    val up = (b0 + b1 * c1 + b2 * c2).pow(2) + (b1 * s1 + b2 * s2).pow(2)
                    val down = (1 - a1 * c1 - a2 * c2).pow(2) + (a1 * s1 + a2 * s2).pow(2)
                    10 * log10((up / down).coerceAtLeast(1e-12))
                }
            }
        }

        /** [count] frequencies from 20 Hz to 20 kHz, evenly spaced to the ear. */
        fun spread(count: Int): List<Double> = List(count) { LOWEST * exp(ln(HIGHEST / LOWEST.toDouble()) * it / (count - 1)) }

        /** The whole dB the curve needs free so that raising a zone does not distort. */
        fun headroom(filters: Collection<HubFilter>): Int {
            if (filters.isEmpty()) return 0
            val top = response(filters, spread(400)).max()
            return if (abs(top) < 0.1) 0 else ceil(top - 0.1).toInt().coerceIn(0, 40)
        }
    }
}

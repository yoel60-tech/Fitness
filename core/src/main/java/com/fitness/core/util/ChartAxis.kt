package com.fitness.core.util

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * The value range a chart's y axis covers, snapped so the gridlines land on
 * readable numbers rather than on whatever the data happens to reach.
 *
 * Two factories, because bars and lines want opposite things:
 *
 * [fromZero] is what a bar chart needs. A bar's length *is* its value, so a
 * bar chart that starts anywhere but zero draws a 5% difference as a 3× one.
 *
 * [fitted] is what a trend line needs. A waist going 95 → 105 cm against a
 * zero baseline occupies eight percent of the chart and reads as a flat line —
 * the change, which is the entire reason the chart exists, becomes invisible.
 * A line's meaning is its slope, not its distance from the frame, so cropping
 * the axis to the data costs nothing and shows everything.
 */
data class ChartAxis(val min: Float, val max: Float) {

    val span: Float get() = max - min

    /** The value at gridline [index], 0 being the bottom. */
    fun tickValue(index: Int): Float = min + span * index / TICKS

    /** How far up the plot [value] sits, 0f at [min] and 1f at [max]. */
    fun fraction(value: Float): Float =
        if (span <= 0f) 0f else (value - min) / span

    /** The gap between gridlines — what decides whether labels need a decimal. */
    val step: Float get() = span / TICKS

    companion object {
        /** Gridline intervals. Four gaps, five labels. */
        const val TICKS = 4

        private const val EPS = 1e-6f

        /** How much of the data's own range to leave as breathing room. */
        private const val PADDING = 0.10f

        /**
         * Zero-based, rounded up. Byte-for-byte the behaviour the bar chart has
         * always had — do not "improve" it without re-checking every bar chart.
         */
        fun fromZero(rawMax: Float): ChartAxis {
            if (!rawMax.isFinite() || rawMax <= 0f) return ChartAxis(0f, TICKS.toFloat())
            return ChartAxis(0f, (niceStep(rawMax / TICKS) * TICKS).toFloat())
        }

        /**
         * Cropped to the data, padded, and snapped outward onto nice steps.
         *
         * A flat series gets a symmetric window rather than a zero-height one:
         * dividing by a zero span would put NaN into every coordinate, and a
         * line pinned to the frame edge reads as an error rather than as "this
         * did not change".
         */
        fun fitted(rawMin: Float, rawMax: Float, minimumStep: Float = 0f): ChartAxis {
            if (!rawMin.isFinite() || !rawMax.isFinite()) return fromZero(0f)

            val lo = minOf(rawMin, rawMax)
            val hi = maxOf(rawMin, rawMax)

            if (hi - lo < EPS) {
                val pad = if (abs(hi) < EPS) 1f else abs(hi) * 0.05f
                return snapped(lo - pad, hi + pad, minimumStep)
            }

            val pad = (hi - lo) * PADDING
            return snapped(lo - pad, hi + pad, minimumStep)
        }

        /**
         * Flooring the minimum onto a step can leave the top short of the data,
         * so the step grows until the window actually covers it. Bounded rather
         * than `while (true)`: a pathological input must degrade to an unsnapped
         * axis, not hang the frame.
         */
        private fun snapped(lo: Float, hi: Float, minimumStep: Float): ChartAxis {
            val floorStep = minimumStep.takeIf { it.isFinite() && it > 0f } ?: 0f
            var step = niceStep(maxOf((hi - lo) / TICKS, floorStep))
            repeat(6) {
                val min = floor(lo / step) * step
                val max = min + step * TICKS
                if (max >= hi) return ChartAxis(min.toFloat(), max.toFloat())
                step = nextNiceStep(step)
            }
            return ChartAxis(lo, hi)
        }

        /** The smallest 1/2/5×10ⁿ at or above [rough]. */
        private fun niceStep(rough: Double): Double {
            if (rough <= 0.0 || !rough.isFinite()) return 1.0
            val magnitude = 10.0.pow(floor(log10(rough)))
            val normalized = rough / magnitude
            return when {
                normalized <= 1.0 -> 1.0
                normalized <= 2.0 -> 2.0
                normalized <= 5.0 -> 5.0
                else -> 10.0
            } * magnitude
        }

        private fun niceStep(rough: Float): Double = niceStep(rough.toDouble())

        private fun nextNiceStep(step: Double): Double {
            val magnitude = 10.0.pow(floor(log10(step)))
            return when {
                step < magnitude * 1.5 -> magnitude * 2
                step < magnitude * 3.5 -> magnitude * 5
                else -> magnitude * 10
            }
        }
    }
}

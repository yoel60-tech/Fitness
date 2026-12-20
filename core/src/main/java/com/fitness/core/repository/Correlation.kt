package com.fitness.core.repository

import com.fitness.core.model.BodyMeasurement
import com.fitness.core.model.MeasurementField
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.sqrt

/**
 * How closely calorie intake moved with a body measurement.
 *
 * Deliberately conservative about saying anything at all. A weekly measurement
 * log produces eight or twelve points in a normal year of use, and Pearson's r
 * on that few points swings wildly — the number is easy to compute and easy to
 * over-read, so everything here is built to make the sample size impossible to
 * ignore rather than to squeeze out a coefficient.
 */
object Correlation {

    /** Below this the coefficient is too unstable to put a number on screen. */
    const val MIN_WEEKS_TO_SHOW = 6

    /** A week with fewer logged days than this has no meaningful average. */
    const val MIN_LOGGED_DAYS = 4

    private const val EPS = 1e-9

    data class Result(
        val r: Double,
        /** How many weeks the coefficient was computed from. */
        val n: Int,
    ) {
        /** True while the sample is too small for the number to mean much. */
        val isThin: Boolean get() = n < MIN_WEEKS_TO_SHOW
    }

    /**
     * Pearson's r, or null when there is nothing to say: fewer than three
     * points, or one of the two series never varies (a constant has no
     * direction to correlate with, and its zero variance would divide by zero).
     */
    fun pearson(pairs: List<Pair<Double, Double>>): Double? {
        if (pairs.size < 3) return null

        val n = pairs.size
        val meanX = pairs.sumOf { it.first } / n
        val meanY = pairs.sumOf { it.second } / n

        var covariance = 0.0
        var varianceX = 0.0
        var varianceY = 0.0
        for ((x, y) in pairs) {
            val dx = x - meanX
            val dy = y - meanY
            covariance += dx * dy
            varianceX += dx * dx
            varianceY += dy * dy
        }

        if (varianceX < EPS || varianceY < EPS) return null

        return (covariance / sqrt(varianceX * varianceY)).coerceIn(-1.0, 1.0)
    }

    /**
     * Pairs each weekly measurement with the mean daily calories of the seven
     * days before it — the window that could plausibly have moved it.
     *
     * The measurement day itself is excluded: a Friday reading is taken in the
     * morning, before most of Friday has been eaten, so counting Friday would
     * credit a week with food that came after it was weighed.
     *
     * [excludeWeekend] drops Friday and Saturday from the average. In this
     * household those are the two days that look nothing like the other five,
     * and one Shabbat meal can lift a week's mean enough to invent a trend that
     * is not there — or hide one that is.
     *
     * A week with fewer than [minLoggedDays] logged days is skipped rather than
     * averaged: the mean of two days is not a week, and letting it through
     * would put a confident-looking point on a chart built from almost nothing.
     */
    fun weeklyPairs(
        measurements: List<BodyMeasurement>,
        field: MeasurementField,
        /** ISO date (yyyy-MM-dd) to that day's total calories. Absent or zero means "not logged". */
        dailyCalories: Map<String, Int>,
        excludeWeekend: Boolean,
        minLoggedDays: Int = MIN_LOGGED_DAYS,
    ): List<Pair<Double, Double>> = measurements.mapNotNull { measurement ->
        val value = field.of(measurement) ?: return@mapNotNull null
        val date = runCatching { LocalDate.parse(measurement.date) }.getOrNull()
            ?: return@mapNotNull null

        val window = (1..7)
            .map { date.minusDays(it.toLong()) }
            .filterNot { excludeWeekend && it.isWeekend() }
            .mapNotNull { day -> dailyCalories[day.toString()]?.takeIf { it > 0 } }

        if (window.size < minLoggedDays) return@mapNotNull null

        window.average() to value
    }

    /** Convenience: the pairs and their coefficient in one call. */
    fun of(
        measurements: List<BodyMeasurement>,
        field: MeasurementField,
        dailyCalories: Map<String, Int>,
        excludeWeekend: Boolean,
    ): Result? {
        val pairs = weeklyPairs(measurements, field, dailyCalories, excludeWeekend)
        val r = pearson(pairs) ?: return null
        return Result(r = r, n = pairs.size)
    }

    /**
     * A plain-Hebrew reading of the coefficient.
     *
     * Bands rather than a raw number because "0.42" invites a precision the
     * data cannot support; the direction and the rough strength are all that
     * eight weekly points can honestly carry.
     */
    fun describe(r: Double): String {
        val strength = when {
            kotlin.math.abs(r) < 0.2 -> "כמעט ללא קשר"
            kotlin.math.abs(r) < 0.4 -> "קשר חלש"
            kotlin.math.abs(r) < 0.6 -> "קשר בינוני"
            kotlin.math.abs(r) < 0.8 -> "קשר חזק"
            else -> "קשר חזק מאוד"
        }
        if (kotlin.math.abs(r) < 0.2) return strength
        return if (r > 0) "$strength חיובי" else "$strength שלילי"
    }

    private fun LocalDate.isWeekend(): Boolean =
        dayOfWeek == DayOfWeek.FRIDAY || dayOfWeek == DayOfWeek.SATURDAY
}

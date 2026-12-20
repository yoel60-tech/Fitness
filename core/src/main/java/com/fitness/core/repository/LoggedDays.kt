package com.fitness.core.repository

import com.fitness.core.model.DailySummary

/**
 * Which days are complete enough to average.
 *
 * A day someone forgot to finish logging is not a light day, and letting it
 * into an average quietly understates how they actually eat — the number on
 * the charts screen ends up describing the logging, not the eating.
 *
 * Deliberately **not** a standard-deviation filter, despite that being the
 * obvious reach:
 *
 *  - Under-logging is one-sided. It only ever makes a day look low, while a
 *    symmetric filter would also throw out a genuinely big day — a holiday
 *    dinner is real data, not noise.
 *  - The outliers inflate the very σ meant to catch them, so a few near-empty
 *    days widen the threshold until it stops excluding them.
 *  - Over a seven-day range σ is too unstable to trust at all.
 *
 * So the test is not "far from the mean" but "implausibly low for a person",
 * measured against the **median**, which — unlike the mean — barely moves when
 * a few days are near empty.
 */
object LoggedDays {

    /**
     * Below this a day was not eaten, it was half-logged. Deliberately well
     * under any real intake so a genuinely light day still counts.
     */
    const val MIN_PLAUSIBLE_CALORIES = 500

    /** Under half a typical day is the signature of a day that stopped early. */
    const val MEDIAN_FRACTION = 0.5

    /** Fewer than this and there is no typical day to compare against yet. */
    const val MIN_DAYS_TO_JUDGE = 3

    /**
     * The days worth averaging. Days with nothing logged never count; days
     * with a little logged count only if that little is plausible.
     */
    fun complete(days: List<DailySummary>): List<DailySummary> {
        val logged = days.filter { it.calories > 0 }
        if (logged.size < MIN_DAYS_TO_JUDGE) return logged

        val floor = maxOf(
            MIN_PLAUSIBLE_CALORIES.toDouble(),
            median(logged.map { it.calories.toDouble() }) * MEDIAN_FRACTION,
        )
        val kept = logged.filter { it.calories >= floor }

        // If the floor rejects everything, it is the floor that is wrong for
        // this person rather than every one of their days — better to average
        // what there is than to show nothing.
        return kept.ifEmpty { logged }
    }

    /** True when [day] was dropped from the averages, for a "why" caption. */
    fun isIncomplete(day: DailySummary, days: List<DailySummary>): Boolean =
        day.calories > 0 && complete(days).none { it.date == day.date }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else (sorted[middle - 1] + sorted[middle]) / 2
    }
}

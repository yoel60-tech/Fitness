package com.fitness.core.repository

import com.fitness.core.model.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.sqrt

enum class TrainingMetric(val label: String, val unit: String, val explanation: String) {
    LOAD("משקל עבודה", "ק״ג", "המשקל הגבוה ביותר בסט בכל אימון; יש לפרש לצד מספר החזרות"),
    REPS("חזרות במשקל קבוע", "חזרות", "מספר החזרות הגבוה ביותר בסט, רק במשקל שנבחר"),
    VOLUME("נפח", "ק״ג·חזרות", "סכום משקל × חזרות; אינו כולל סטים ללא משקל מתועד"),
    SETS("מספר סטים", "סטים", "מספר הסטים שבוצעו בתרגיל")
}

data class WeeklyTrainingPoint(val week: LocalDate, val value: Double, val observations: Int)
data class TrainingSeries(val id: String, val name: String, val unit: String, val points: List<WeeklyTrainingPoint>)
data class TrainingSummary(val n: Int, val first: Double, val last: Double, val mean: Double,
    val sampleSd: Double?, val slopePerWeek: Double?, val percentChange: Double?)
data class PairedTrainingPoint(val week: LocalDate, val x: Double, val y: Double)

/** All series use Monday–Sunday calendar bins; missing weeks are never zero-filled. */
object TrainingAnalytics {
    fun week(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun exercise(workouts: List<StrengthWorkout>, id: String, name: String, metric: TrainingMetric,
        load: Double?, from: LocalDate, until: LocalDate): TrainingSeries {
        val observations = workouts.distinctBy { it.id }.filter { it.finishedAt != null }.mapNotNull { workout ->
            val date = runCatching { LocalDate.parse(workout.date) }.getOrNull() ?: return@mapNotNull null
            if (date < from || date > until) return@mapNotNull null
            val sets = workout.exercises.filter { it.exerciseId == id }.flatMap { it.sets }
            if (sets.isEmpty()) return@mapNotNull null
            val value = when (metric) {
                TrainingMetric.LOAD -> sets.mapNotNull { it.weightKg }.maxOrNull()
                TrainingMetric.REPS -> sets.filter { it.weightKg == load }.maxOfOrNull { it.reps }?.toDouble()
                TrainingMetric.VOLUME -> sets.mapNotNull { it.volume }.takeIf { it.isNotEmpty() }?.sum()
                TrainingMetric.SETS -> sets.size.toDouble()
            } ?: return@mapNotNull null
            week(date) to value
        }
        // Mean per session makes training frequency explicit rather than mixing it into performance.
        return TrainingSeries(id, name, metric.unit, aggregate(observations))
    }

    fun body(measurements: List<BodyMeasurement>, field: MeasurementField, from: LocalDate, until: LocalDate): TrainingSeries {
        val observations = measurements.mapNotNull { measurement ->
            val date = runCatching { LocalDate.parse(measurement.date) }.getOrNull() ?: return@mapNotNull null
            val value = field.of(measurement) ?: return@mapNotNull null
            if (date < from || date > until) null else week(date) to value
        }
        return TrainingSeries("body:${field.id}", "גוף · ${field.label}", field.unit, aggregate(observations))
    }

    private fun aggregate(observations: List<Pair<LocalDate, Double>>) = observations
        .filter { it.second.isFinite() }.groupBy { it.first }.toSortedMap().map { (week, values) ->
            WeeklyTrainingPoint(week, values.map { it.second }.average(), values.size)
        }

    fun percent(series: TrainingSeries): TrainingSeries {
        val base = series.points.firstOrNull()?.value
        if (base == null || base == 0.0) return series.copy(unit = "%", points = emptyList())
        return series.copy(unit = "%", points = series.points.map { it.copy(value = (it.value / base - 1) * 100) })
    }

    /** Change from the first observation, in sample SDs of the selected weekly series.
     * Translation and positive unit conversion cannot change this scale.
     * This is descriptive variability across time, not measurement error or a significance test.
     */
    fun normalizedChange(series: TrainingSeries): TrainingSeries {
        val unavailable = series.copy(unit = "סטיות תקן", points = emptyList())
        if (series.points.size < 3 || series.points.any { !it.value.isFinite() }) return unavailable
        val sd = summary(series)?.sampleSd ?: return unavailable
        if (!sd.isFinite() || sd <= 0) return unavailable
        val base = series.points.first().value
        return series.copy(unit = "סטיות תקן", points = series.points.map { it.copy(value = (it.value - base) / sd) })
    }

    fun summary(series: TrainingSeries): TrainingSummary? {
        val points = series.points
        if (points.isEmpty()) return null
        val mean = points.map { it.value }.average()
        val sd = if (points.size < 2) null else sqrt(points.sumOf { (it.value - mean) * (it.value - mean) } / (points.size - 1))
        val x = points.map { (it.week.toEpochDay() - points.first().week.toEpochDay()) / 7.0 }
        val mx = x.average()
        val varianceX = x.sumOf { (it - mx) * (it - mx) }
        val slope = if (varianceX == 0.0) null else points.indices.sumOf { (x[it] - mx) * (points[it].value - mean) } / varianceX
        return TrainingSummary(points.size, points.first().value, points.last().value, mean, sd, slope,
            points.first().value.takeIf { it != 0.0 }?.let { (points.last().value / it - 1) * 100 })
    }

    fun pair(x: TrainingSeries, y: TrainingSeries): List<PairedTrainingPoint> {
        val ys = y.points.associateBy { it.week }
        return x.points.mapNotNull { p -> ys[p.week]?.let { PairedTrainingPoint(p.week, p.value, it.value) } }
    }
    /** Differences only across consecutive observed weeks, not across gaps. */
    fun differences(pairs: List<PairedTrainingPoint>): List<Pair<Double, Double>> = pairs.zipWithNext()
        .filter { (a, b) -> a.week.plusWeeks(1) == b.week }.map { (a, b) -> b.x - a.x to b.y - a.y }

    fun spearman(pairs: List<Pair<Double, Double>>): Double? = Correlation.pearson(
        ranks(pairs.map { it.first }).zip(ranks(pairs.map { it.second })))

    private fun ranks(values: List<Double>): List<Double> {
        val sorted = values.sorted()
        val ranks = sorted.withIndex().groupBy { it.value }.mapValues { (_, items) -> items.map { it.index + 1.0 }.average() }
        return values.map { ranks.getValue(it) }
    }
}

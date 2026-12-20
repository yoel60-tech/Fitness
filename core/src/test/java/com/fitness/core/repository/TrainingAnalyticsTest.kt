package com.fitness.core.repository

import com.fitness.core.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TrainingAnalyticsTest {
    private val from = LocalDate.parse("2026-09-07")
    private val end = from.plusWeeks(4)
    private fun workout(day: Int, reps: List<Int> = listOf(15, 15), load: Double? = 40.0, finished: Boolean = true,
        id: String = "w$day", name: String = "ישן") = StrengthWorkout(id = id, date = from.plusDays(day.toLong()).toString(),
        startedAt = day.toLong(), finishedAt = if (finished) day + 1L else null,
        exercises = listOf(WorkoutExercise(exerciseId = "e", name = name, sets = reps.map { StrengthSet(weightKg = load, reps = it) })))

    @Test fun `requires the latest three completed exercise sessions not cherry picked successes`() {
        assertNotNull(weightProgression("e", listOf(workout(0), workout(7), workout(14))))
        assertNull(weightProgression("e", listOf(workout(0), workout(7))))
        assertNull(weightProgression("e", listOf(workout(0), workout(7), workout(14), workout(21, listOf(14)))))
        assertNotNull(weightProgression("e", listOf(workout(0), workout(7), workout(14), workout(21, listOf(1), finished = false))))
    }
    @Test fun `any and all rules differ and null weights never trigger load hints`() {
        val data = listOf(workout(0, listOf(15, 10)), workout(7), workout(14))
        assertNull(weightProgression("e", data, "all"))
        assertNotNull(weightProgression("e", data, "any"))
        assertNull(weightProgression("e", listOf(workout(0, load = null), workout(7, load = null), workout(14, load = null)), "any"))
    }
    @Test fun `higher current load and changed session load reset the hint`() {
        assertNull(weightProgression("e", listOf(workout(0), workout(7), workout(14)), currentLoad = 42.5))
        assertNull(weightProgression("e", listOf(workout(0), workout(7), workout(14, load = 42.5))))
    }
    @Test fun `duplicate records do not count as separate sessions`() {
        val w = workout(0)
        assertNull(weightProgression("e", listOf(w, w, w)))
    }
    @Test fun `rename does not split series because identity is the exercise id`() {
        val series = TrainingAnalytics.exercise(listOf(workout(0), workout(7, name = "חדש")), "e", "חדש", TrainingMetric.LOAD, null, from, end)
        assertEquals(2, series.points.size)
        assertEquals("חדש", series.name)
    }
    @Test fun `weekly means use session metrics not pooled sets and missing weeks stay missing`() {
        val series = TrainingAnalytics.exercise(listOf(workout(0, listOf(10), 10.0), workout(1, listOf(10, 10, 10), 10.0), workout(14, listOf(10), 10.0)),
            "e", "תרגיל", TrainingMetric.VOLUME, null, from, end)
        assertEquals(2, series.points.size)
        assertEquals(200.0, series.points[0].value, 0.001)
        assertEquals(2, series.points[0].observations)
        assertEquals(from.plusWeeks(2), series.points[1].week)
    }
    @Test fun `unweighted volume is missing and reps use exact selected load`() {
        assertTrue(TrainingAnalytics.exercise(listOf(workout(0, load = null)), "e", "", TrainingMetric.VOLUME, null, from, end).points.isEmpty())
        val series = TrainingAnalytics.exercise(listOf(workout(0, load = 40.0), workout(7, load = 42.5)), "e", "", TrainingMetric.REPS, 40.0, from, end)
        assertEquals(1, series.points.size)
    }
    private fun series(vararg values: Pair<Int, Double>) = TrainingSeries("x", "x", "kg", values.map {
        WeeklyTrainingPoint(from.plusWeeks(it.first.toLong()), it.second, 1)
    })
    @Test fun `normalization is per first observed week and zero baseline stays unavailable`() {
        val normalized = TrainingAnalytics.percent(series(1 to 40.0, 3 to 44.0))
        assertEquals(0.0, normalized.points.first().value, 0.001)
        assertEquals(10.0, normalized.points.last().value, 0.001)
        assertTrue(TrainingAnalytics.percent(series(0 to 0.0, 1 to 3.0)).points.isEmpty())
    }
    @Test fun `slope respects real elapsed weeks and sample SD is undefined for singleton`() {
        assertEquals(2.0, TrainingAnalytics.summary(series(0 to 10.0, 2 to 14.0))!!.slopePerWeek!!, 0.001)
        assertNull(TrainingAnalytics.summary(series(0 to 10.0))!!.sampleSd)
    }
    @Test fun `pairing uses common weeks and differences do not bridge missing weeks`() {
        val pairs = TrainingAnalytics.pair(series(0 to 1.0, 1 to 2.0, 3 to 4.0), series(0 to 2.0, 1 to 4.0, 2 to 6.0, 3 to 8.0))
        assertEquals(3, pairs.size)
        assertEquals(listOf(1.0 to 2.0), TrainingAnalytics.differences(pairs))
    }
    @Test fun `spearman handles ties and constant series`() {
        assertEquals(1.0, TrainingAnalytics.spearman(listOf(1.0 to 2.0, 1.0 to 2.0, 3.0 to 9.0))!!, 0.001)
        assertNull(TrainingAnalytics.spearman(listOf(1.0 to 1.0, 1.0 to 2.0, 1.0 to 3.0)))
    }
}

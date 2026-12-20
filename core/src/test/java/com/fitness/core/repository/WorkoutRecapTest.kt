package com.fitness.core.repository

import com.fitness.core.model.*
import org.junit.Assert.*
import org.junit.Test

class WorkoutRecapTest {
    private fun w(time: Long, vararg sets: Pair<Double?, Int>) = StrengthWorkout(id = "$time", startedAt = time,
        finishedAt = time + 1, exercises = listOf(WorkoutExercise(exerciseId = "e", name = "name",
            sets = sets.map { StrengthSet(weightKg = it.first, reps = it.second) })))
    private fun compare(now: StrengthWorkout, vararg old: StrengthWorkout) = exerciseRecap(now, "e", old.toList())

    @Test fun `extra identical sets change volume but not performance`() {
        assertEquals(RecapChange.SAME, compare(w(2, 40.0 to 12, 40.0 to 12), w(1, 40.0 to 12)).change)
    }
    @Test fun `higher reps or load dominate previous performance`() {
        assertEquals(RecapChange.IMPROVED, compare(w(2, 40.0 to 15), w(1, 40.0 to 12)).change)
        assertEquals(RecapChange.IMPROVED, compare(w(2, 45.0 to 12), w(1, 40.0 to 12)).change)
        assertEquals(RecapChange.LOWER, compare(w(2, 40.0 to 10), w(1, 40.0 to 12)).change)
    }
    @Test fun `heavier with fewer reps is a tradeoff not an improvement or decline`() {
        assertEquals(RecapChange.MIXED, compare(w(2, 45.0 to 10), w(1, 40.0 to 12)).change)
    }
    @Test fun `bodyweight stays separate from entered weight`() {
        assertEquals(RecapChange.IMPROVED, compare(w(2, null to 15), w(1, null to 12)).change)
        assertEquals(RecapChange.MIXED, compare(w(2, 20.0 to 15), w(1, null to 12)).change)
    }
    @Test fun `all previous best combinations must be matched`() {
        assertEquals(RecapChange.MIXED, compare(w(2, 50.0 to 9, 30.0 to 14), w(1, 50.0 to 8, 30.0 to 15)).change)
    }
    @Test fun `uses previous completed session only and caps deduplicated baseline at three`() {
        val current = w(9, 40.0 to 15)
        val previous = w(8, 40.0 to 12)
        val result = compare(current, current, w(10, 40.0 to 99), w(7, 40.0 to 99).copy(finishedAt = null),
            previous, previous, w(6, 40.0 to 10), w(5, 40.0 to 10), w(4, 40.0 to 10))
        assertEquals(RecapChange.IMPROVED, result.change)
        assertEquals(3, result.recent.size)
        assertEquals(12, result.previous.single().reps)
    }
    @Test fun `stable ids aggregate repeated exercise entries regardless of rename`() {
        val current = w(2, 40.0 to 10).let { it.copy(exercises = it.exercises +
            WorkoutExercise(exerciseId = "e", name = "new name", sets = listOf(StrengthSet(weightKg = 40.0, reps = 15)))) }
        assertEquals(RecapChange.IMPROVED, compare(current, w(1, 40.0 to 12)).change)
        assertEquals(2, compare(current).current.size)
        assertEquals(RecapChange.NEW, compare(current).change)
    }
}

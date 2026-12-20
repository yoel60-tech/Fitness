package com.fitness.core.repository

import com.fitness.core.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

class WorkoutsTest {
    @Test fun setsRetainIndependentLoadsAndRepetitions() {
        val exercise = WorkoutExercise(exerciseId = "squat", name = "סקוואט", sets = listOf(
            StrengthSet(weightKg = 60.0, reps = 10), StrengthSet(weightKg = 62.5, reps = 8), StrengthSet(reps = 12)))
        val workout = StrengthWorkout(exercises = listOf(exercise))
        assertEquals(1100.0, workout.volume!!, 0.001)
        assertEquals(3, workout.setCount)
        assertNull(exercise.sets.last().volume)
        val restored = Json.decodeFromString<StrengthWorkout>(Json.encodeToString(workout))
        assertEquals(workout, restored)
    }
    @Test fun bodyweightVolumeIsUnknownRatherThanZero() {
        assertNull(StrengthWorkout(exercises = listOf(WorkoutExercise(exerciseId = "pull", name = "מתח",
            sets = listOf(StrengthSet(reps = 8))))).volume)
    }
    @Test fun copyingBodyweightDoesNotRestoreAnOlderWeightedSuggestion() {
        val source = WorkoutExercise(exerciseId = "pull", name = "מתח", suggestedWeightKg = 10.0,
            sets = listOf(StrengthSet(reps = 8)))
        assertNull(listOf(source).asPrescription().single().suggestedWeightKg)
    }
    @Test fun copyingAnExerciseNeverCopiesCompletedSetsOrIdentity() {
        val source = WorkoutExercise(exerciseId = "bench", name = "לחיצה", sets = listOf(StrengthSet(weightKg = 50.0, reps = 8)))
        val copy = listOf(source).asPrescription().single()
        assertTrue(copy.sets.isEmpty())
        assertNotEquals(source.id, copy.id)
        assertEquals(source.exerciseId, copy.exerciseId)
        assertEquals(50.0, copy.suggestedWeightKg!!, 0.001)
        assertEquals(8, copy.suggestedReps)
        assertEquals(1, source.sets.size)
    }
    @Test fun heavierWithFewerRepsIsNotAutomaticallyImprovement() {
        assertNull(strengthFeedback(StrengthSet(weightKg = 65.0, reps = 5), listOf(StrengthSet(weightKg = 60.0, reps = 10))))
    }
    @Test fun feedbackComparesLikeForLike() {
        assertNotNull(strengthFeedback(StrengthSet(reps = 10), listOf(StrengthSet(reps = 8))))
        assertNull(strengthFeedback(StrengthSet(reps = 10), listOf(StrengthSet(weightKg = 20.0, reps = 8))))
        assertNotNull(strengthFeedback(StrengthSet(weightKg = 62.5, reps = 8), listOf(StrengthSet(weightKg = 60.0, reps = 8))))
    }
    @Test fun invalidNumbersAreRejectedButBlankWeightIsValid() {
        assertTrue(validStrengthSet(null, 8))
        assertTrue(validStrengthSet(2.5, 12))
        assertFalse(validStrengthSet(Double.NaN, 8))
        assertFalse(validStrengthSet(Double.POSITIVE_INFINITY, 8))
        assertFalse(validStrengthSet(-2.5, 8))
        assertFalse(validStrengthSet(0.0, 8))
        assertFalse(validStrengthSet(null, 0))
    }
}

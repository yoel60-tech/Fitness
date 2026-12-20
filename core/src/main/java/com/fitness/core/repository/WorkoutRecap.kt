package com.fitness.core.repository

import com.fitness.core.model.*

enum class RecapChange { IMPROVED, LOWER, SAME, MIXED, NEW }

data class ExerciseRecap(
    val exerciseId: String,
    val current: List<StrengthSet>,
    val previous: List<StrengthSet>,
    val previousDate: String?,
    val change: RecapChange,
    val recent: List<List<StrengthSet>>,
)

/** Compares best load/repetition combinations, independently of set count.
 * Missing load is its own category; never infer body mass or treat it as zero.
 */
fun exerciseRecap(workout: StrengthWorkout, exerciseId: String, history: List<StrengthWorkout>): ExerciseRecap {
    fun sets(w: StrengthWorkout) = w.exercises.filter { it.exerciseId == exerciseId }.flatMap { it.sets }
    val current = sets(workout)
    val earlier = history.distinctBy { it.id }.filter {
        it.id != workout.id && it.finishedAt != null && it.startedAt < workout.startedAt && sets(it).isNotEmpty()
    }.sortedByDescending { it.startedAt }.take(3)
    val previous = earlier.firstOrNull()?.let(::sets).orEmpty()
    fun covers(a: List<StrengthSet>, b: List<StrengthSet>) = b.all { old -> a.any { new ->
        new.reps >= old.reps && when {
            old.weightKg == null -> new.weightKg == null
            new.weightKg == null -> false
            else -> new.weightKg >= old.weightKg
        }
    } }
    val forward = covers(current, previous)
    val backward = covers(previous, current)
    val change = when {
        previous.isEmpty() -> RecapChange.NEW
        forward && backward -> RecapChange.SAME
        forward -> RecapChange.IMPROVED
        backward -> RecapChange.LOWER
        else -> RecapChange.MIXED
    }
    return ExerciseRecap(exerciseId, current, previous, earlier.firstOrNull()?.date, change, earlier.map(::sets))
}

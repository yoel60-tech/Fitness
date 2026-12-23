package com.fitness.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

fun workoutId(): String = UUID.randomUUID().toString()

@Serializable
data class StrengthSet(
    val id: String = workoutId(),
    val weightKg: Double? = null,
    val reps: Int,
    val performedAt: Long = System.currentTimeMillis(),
) {
    val volume: Double? get() = weightKg?.times(reps)
}

@Serializable
data class StrengthExercise(
    val id: String = workoutId(),
    val name: String,
    val kind: String = "compound",
    val restSeconds: Int = 120,
    val lastWeightKg: Double? = null,
    val progressionRule: String = "all",
)

@Serializable
data class WorkoutExercise(
    val id: String = workoutId(),
    val exerciseId: String,
    val name: String,
    val restSeconds: Int = 120,
    val suggestedWeightKg: Double? = null,
    val suggestedReps: Int? = null,
    val targetSets: Int = 3,
    val sets: List<StrengthSet> = emptyList(),
)

@Serializable
data class WorkoutPlan(
    val id: String = workoutId(),
    val name: String,
    val exercises: List<WorkoutExercise> = emptyList(),
    val cycleSlot: String? = null,
)

@Serializable
data class StrengthWorkout(
    val id: String = workoutId(),
    val name: String = "אימון חופשי",
    val startedAt: Long = System.currentTimeMillis(),
    val date: String = java.time.LocalDate.now().toString(),
    val zoneId: String = java.time.ZoneId.systemDefault().id,
    val finishedAt: Long? = null,
    val planId: String? = null,
    val restUntil: Long? = null,
    val exercises: List<WorkoutExercise> = emptyList(),
    val activityType: String = "strength",
    val durationMinutes: Double? = null,
    val distanceKm: Double? = null,
    val videoUrl: String? = null,
    val videoDurationSeconds: Int? = null,
    /** Reported by another app, or estimated from its duration. Display only. */
    val caloriesBurned: Int? = null,
    val caloriesEstimated: Boolean = false,
) {
    val setCount: Int get() = exercises.sumOf { it.sets.size }
    val volume: Double? get() = exercises.flatMap { it.sets }.mapNotNull { it.volume }
        .takeIf { it.isNotEmpty() }?.sum()
}

/** Copies prescriptions, never performed sets or their identities. */
fun List<WorkoutExercise>.asPrescription(): List<WorkoutExercise> = map {
    it.copy(id = workoutId(), sets = emptyList(),
        targetSets = it.sets.size.takeIf { count -> count > 0 } ?: it.targetSets,
        suggestedWeightKg = if (it.sets.isNotEmpty()) it.sets.last().weightKg else it.suggestedWeightKg,
        suggestedReps = it.sets.lastOrNull()?.reps ?: it.suggestedReps)
}

fun strengthFeedback(current: StrengthSet, previous: List<StrengthSet>): String? {
    val sameLoad = previous.filter { it.weightKg == current.weightKg }
    val bestReps = sameLoad.maxOfOrNull { it.reps }
    if (bestReps != null && current.reps > bestReps) {
        return "עוד ${current.reps - bestReps} חזרות ${if (current.weightKg == null) "ללא משקל נוסף" else "באותו משקל"} לעומת האימון הקודם!"
    }
    val comparable = previous.filter { it.weightKg != null && it.reps == current.reps }
    val bestWeight = comparable.maxOfOrNull { it.weightKg!! }
    if (current.weightKg != null && bestWeight != null && current.weightKg > bestWeight) {
        return "עלית במשקל ושמרת על ${current.reps} חזרות — יפה!"
    }
    return null
}

fun validStrengthSet(weight: Double?, reps: Int): Boolean =
    reps in 1..10000 && (weight == null || (weight.isFinite() && weight > 0 && weight <= 10000))

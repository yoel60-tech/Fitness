package com.fitness.core.repository

import com.fitness.core.model.*

data class WeightProgression(val weightKg: Double, val evidence: List<StrengthWorkout>, val exerciseId: String)

/** User-defined tracking rule, not an estimate of an appropriate next load. */
fun weightProgression(exerciseId: String, history: List<StrengthWorkout>, rule: String = "all",
    currentLoad: Double? = null): WeightProgression? {
    val latest = history.distinctBy { it.id }.filter { it.finishedAt != null && it.startedAt <= System.currentTimeMillis() }
        .filter { w -> w.exercises.any { it.exerciseId == exerciseId && it.sets.isNotEmpty() } }
        .sortedByDescending { it.startedAt }.take(3)
    if (latest.size < 3) return null
    val sets = latest.map { w -> w.exercises.filter { it.exerciseId == exerciseId }.flatMap { it.sets } }
    val loads = sets.map { session ->
        if (rule == "any") session.filter { it.reps >= 15 }.mapNotNull { it.weightKg }.toSet()
        else if (session.all { it.reps >= 15 && it.weightKg != null } && session.map { it.weightKg }.distinct().size == 1)
            setOf(session.first().weightKg!!) else emptySet()
    }
    val commonLoad = loads.reduce { a, b -> a intersect b }.filter { it > 0 && it.isFinite() }.maxOrNull() ?: return null
    if (currentLoad != null && currentLoad > commonLoad) return null
    if (sets.first().any { (it.weightKg ?: 0.0) > commonLoad }) return null
    return WeightProgression(commonLoad, latest, exerciseId)
}

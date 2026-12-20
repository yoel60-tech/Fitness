package com.fitness.core.repository

import com.fitness.core.model.*

/** Only completed workouts in the two assigned plans advance the personal rotation. */
fun nextWorkoutPlan(plans: List<WorkoutPlan>, history: List<StrengthWorkout>): WorkoutPlan? {
    val a = plans.singleOrNull { it.cycleSlot == "A" } ?: return null
    val b = plans.singleOrNull { it.cycleSlot == "B" } ?: return null
    val last = history.filter { it.finishedAt != null && it.activityType == "strength" && it.planId in listOf(a.id, b.id) }
        .maxByOrNull { it.startedAt }
    return if (last?.planId == a.id) b else a
}

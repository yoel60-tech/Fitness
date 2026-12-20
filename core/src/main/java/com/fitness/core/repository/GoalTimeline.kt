package com.fitness.core.repository

import com.fitness.core.model.GoalRecord

/**
 * Answers "what was the goal on this date" from the recorded history.
 *
 * The rule is deliberately one-directional: a record applies from its own date
 * *forward*, never backward. Raising today's target says nothing about how last
 * week was meant to go, and a chart that redraws last week's goal line is
 * telling the user something untrue about days they can no longer change.
 *
 * [fallback] covers everything older than the earliest record — including all
 * history from before goals were tracked at all, which is why adopting this is
 * not a behaviour change for anything already logged.
 */
class GoalTimeline(
    records: List<GoalRecord>,
    private val fallback: Pair<Int?, Int?> = null to null,
) {

    /** Newest first, so the first hit while scanning is the one in force. */
    private val ordered = records
        .filter { it.effectiveFrom.isNotEmpty() }
        .sortedByDescending { it.effectiveFrom }

    /** The calorie and protein goals in force on [date] (ISO yyyy-MM-dd). */
    fun goalsOn(date: String): Pair<Int?, Int?> {
        val record = ordered.firstOrNull { it.effectiveFrom <= date } ?: return fallback
        return record.calorieGoal to record.proteinGoal
    }

    fun calorieGoalOn(date: String): Int? = goalsOn(date).first

    fun proteinGoalOn(date: String): Int? = goalsOn(date).second

    fun macroGoalsOn(date: String): Pair<Int?, Int?> {
        val record = ordered.firstOrNull { it.effectiveFrom <= date }
        return record?.carbGoal to record?.fatGoal
    }

    /**
     * Dates within [dates] where the calorie goal differs from the day before —
     * the points a chart should mark, so a step in the line has a visible cause.
     *
     * The first date is never a change: there is no earlier day on screen to
     * have changed from.
     */
    fun calorieChangesWithin(dates: List<String>): Set<String> =
        dates.filterIndexed { index, date ->
            index > 0 && calorieGoalOn(date) != calorieGoalOn(dates[index - 1])
        }.toSet()

    companion object {
        /** ISO dates sort lexicographically, which is what [goalsOn] relies on. */
        fun of(records: List<GoalRecord>, currentCalorie: Int?, currentProtein: Int?) =
            GoalTimeline(records, currentCalorie to currentProtein)
    }
}

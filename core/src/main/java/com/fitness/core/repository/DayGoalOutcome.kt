package com.fitness.core.repository

import com.fitness.core.model.DailySummary

/** How one goal turned out on one finished day. */
enum class GoalOutcome {
    /** Nothing logged, or too little to judge. Not a failure. */
    NotLogged,
    Missed,
    /** Outside the target, but inside the forgiving band. */
    Close,
    Met,
    ;

    /** True when the day counted, however narrowly. */
    val counts: Boolean get() = this == Met || this == Close
}

/** Both goals for one day, judged after the fact. */
data class DayGoals(
    val date: String,
    val calories: GoalOutcome,
    val protein: GoalOutcome,
) {
    /** Nothing to draw — the day was never logged, or had no goals to judge. */
    val isBlank: Boolean
        get() = calories == GoalOutcome.NotLogged && protein == GoalOutcome.NotLogged

    /** Both goals held. What a streak is built from. */
    val isFullDay: Boolean get() = calories.counts && protein.counts
}

/**
 * Whether a finished day met its goals.
 *
 * Deliberately separate from [DayGrades], which answers a different question —
 * *how is today going*, scored against the time of day. That one is about a day
 * still in progress and has no notion of passing or failing; this one is only
 * ever asked about days that are over.
 *
 * The asymmetry is the whole point, and nothing else in the codebase encodes
 * it: **calories are a ceiling** and anything under counts, while **protein is
 * a floor** and anything over counts. Two goals pointing in opposite directions.
 */
object DayGoalOutcomes {

    /** Over the ceiling by this much still counts, faded. */
    const val CALORIE_TOLERANCE = 200

    /** Under the floor by this much still counts, faded. */
    const val PROTEIN_TOLERANCE = 15.0

    /**
     * [isTreatDay] short-circuits everything below it.
     *
     * A treat day is a **declaration, not a measurement** — the point of
     * choosing one in advance is that the day is not going to be judged. So it
     * passes even with nothing logged at all, which means it also passes the
     * MIN_PLAUSIBLE_CALORIES guard below. That guard exists to stop a
     * half-logged day from counting as a win nobody claimed; here the win was
     * claimed explicitly, by hand, at most once a week.
     *
     * Note that this changes the verdict and nothing else. Calories eaten,
     * protein logged, goals and every average stay exactly as they were.
     */
    fun of(
        summary: DailySummary,
        calorieGoal: Int?,
        proteinGoal: Int?,
        isTreatDay: Boolean = false,
    ): DayGoals {
        if (isTreatDay) {
            return DayGoals(summary.date, GoalOutcome.Met, GoalOutcome.Met)
        }

        // A day holding one coffee is not a triumph against a calorie ceiling —
        // it is a day somebody forgot to finish logging, and letting it pass
        // would put the longest streaks on the weeks of worst record-keeping.
        // Same threshold and same reasoning as LoggedDays.
        if (summary.calories < LoggedDays.MIN_PLAUSIBLE_CALORIES) {
            return DayGoals(summary.date, GoalOutcome.NotLogged, GoalOutcome.NotLogged)
        }

        return DayGoals(
            date = summary.date,
            calories = ceiling(summary.calories.toDouble(), calorieGoal?.toDouble(), CALORIE_TOLERANCE.toDouble()),
            protein = floor(summary.protein, proteinGoal?.toDouble(), PROTEIN_TOLERANCE),
        )
    }

    /** Under the limit is a pass; a little over is still a pass, but a faded one. */
    private fun ceiling(actual: Double, goal: Double?, tolerance: Double): GoalOutcome {
        if (goal == null || goal <= 0) return GoalOutcome.NotLogged
        return when {
            actual <= goal -> GoalOutcome.Met
            actual <= goal + tolerance -> GoalOutcome.Close
            else -> GoalOutcome.Missed
        }
    }

    /** Over the target is a pass; a little under is still a pass, but a faded one. */
    private fun floor(actual: Double, goal: Double?, tolerance: Double): GoalOutcome {
        if (goal == null || goal <= 0) return GoalOutcome.NotLogged
        return when {
            actual >= goal -> GoalOutcome.Met
            actual >= goal - tolerance -> GoalOutcome.Close
            else -> GoalOutcome.Missed
        }
    }
}

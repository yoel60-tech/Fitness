package com.fitness.core.repository

/** What the calendar's summary card says. */
data class StreakSummary(
    /** Days in a row up to the most recent judged day. */
    val current: Int,
    val longest: Int,
    /** Days where both goals held. */
    val fullDays: Int,
    /** Days that were actually judged — the denominator [fullDays] is out of. */
    val judgedDays: Int,
)

/**
 * Runs of days where both goals held.
 *
 * A day nobody logged is **neutral**: it neither extends a streak nor breaks
 * one. Breaking on it would punish a forgotten entry exactly as hard as a day
 * that genuinely went over, and the two are not the same thing — one is a fact
 * about eating, the other a fact about record-keeping.
 *
 * Extending on it would be worse still: it would let a fortnight of logging
 * nothing read as a fortnight of perfect days.
 */
object GoalStreaks {

    /** [days] oldest first. */
    fun of(days: List<DayGoals>): StreakSummary {
        var longest = 0
        var running = 0
        var judged = 0
        var full = 0

        for (day in days) {
            if (day.isBlank) continue
            judged += 1
            if (day.isFullDay) {
                full += 1
                running += 1
                if (running > longest) longest = running
            } else {
                running = 0
            }
        }

        // The current streak is the tail: count back from the newest judged day
        // until something breaks it, skipping the unlogged in between.
        var current = 0
        for (day in days.asReversed()) {
            if (day.isBlank) continue
            if (!day.isFullDay) break
            current += 1
        }

        return StreakSummary(
            current = current,
            longest = longest,
            fullDays = full,
            judgedDays = judged,
        )
    }
}

package com.fitness.core.repository

/** How the day is going against the clock, not just against the goal. */
enum class PaceState {
    /** No goal set, so there is no pace to be on. */
    Unknown,

    /** Eaten less than a day this far along usually accounts for. */
    Behind,
    OnPace,

    /** Eaten more than this hour accounts for — the day will run short. */
    Ahead,

    /** Already past the goal. */
    Over,
}

/**
 * What the day's numbers do not say on their own.
 *
 * 1,240 calories left at 14:00 is a comfortable day; the same 1,240 at 21:00
 * means barely anything was eaten. The remaining figure is identical and the
 * meaning is opposite, so the screen needs the clock to say anything useful —
 * this is the piece that supplies it.
 */
object DayPace {

    /** Eating starts here; nothing before it counts against the day's pace. */
    const val WINDOW_START_MINUTE = 7 * 60

    /**
     * By here a day is done, whatever the clock says afterwards.
     *
     * Nine rather than ten: people do not eat late, so a window that ran to
     * 22:00 still showed a tenth of the day owing at half past eight — the
     * gauge read "there is time" when there was not.
     */
    const val WINDOW_END_MINUTE = 21 * 60

    /**
     * How far off pace counts as off pace. Eating is lumpy — a big lunch puts
     * anyone ahead for an hour — so a tight band would spend the day flipping
     * between states and mean nothing.
     */
    const val TOLERANCE = 0.12

    /**
     * The share of the day's calories a person this far into the day would
     * usually have eaten.
     *
     * Linear across the eating window rather than stepped at meal times: the
     * step model claims to know when this household eats, and it doesn't.
     * Linear is honest about being an approximation.
     */
    fun expectedFraction(minuteOfDay: Int): Double {
        val elapsed = minuteOfDay - WINDOW_START_MINUTE
        val window = WINDOW_END_MINUTE - WINDOW_START_MINUTE
        return (elapsed.toDouble() / window).coerceIn(0.0, 1.0)
    }

    fun state(consumed: Int, goal: Int?, minuteOfDay: Int): PaceState {
        if (goal == null || goal <= 0) return PaceState.Unknown
        if (consumed > goal) return PaceState.Over

        val eaten = consumed.toDouble() / goal
        val due = expectedFraction(minuteOfDay)
        return when {
            eaten > due + TOLERANCE -> PaceState.Ahead
            eaten < due - TOLERANCE -> PaceState.Behind
            else -> PaceState.OnPace
        }
    }

    /**
     * The two levels the gauge draws, as fractions of the vessel from empty
     * to full: what is actually left, and what should still be left by now.
     */
    fun levels(consumed: Int, goal: Int?, minuteOfDay: Int): Pair<Double, Double>? {
        if (goal == null || goal <= 0) return null
        val left = ((goal - consumed).toDouble() / goal).coerceIn(0.0, 1.0)
        val due = (1.0 - expectedFraction(minuteOfDay)).coerceIn(0.0, 1.0)
        return left to due
    }
}

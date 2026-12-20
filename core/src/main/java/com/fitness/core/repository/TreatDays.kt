package com.fitness.core.repository

import java.time.LocalDate
import kotlin.math.abs

/**
 * The treat days that have been marked, and whether we actually know them.
 *
 * [loaded] is the whole reason this is not a bare `Set`. Everywhere else in
 * this app a failed read degrades to an empty list and the screen shows
 * nothing — harmless, because nothing is all there is to show. Here an empty
 * set is a *claim*: it says no day is marked, which is exactly the answer that
 * lets somebody spend a second treat day in the same week. A read that has not
 * arrived has to be distinguishable from a read that came back empty.
 */
data class TreatMarks(
    val dates: Set<LocalDate> = emptySet(),
    /** Epoch millis per marked date, for resolving a collision. */
    val markedAt: Map<LocalDate, Long> = emptyMap(),
    val loaded: Boolean = false,
) {
    companion object {
        /** Nothing known yet. Not the same as "nothing marked". */
        val UNKNOWN = TreatMarks()
    }
}

/** Whether one date may be marked, and if not, why. */
sealed interface TreatEligibility {
    data object Available : TreatEligibility

    data object AlreadyMarked : TreatEligibility

    /** Cannot mark a day that has not happened. */
    data object FutureDate : TreatEligibility

    /** Too close to [conflicts] — one on each side is possible. */
    data class Blocked(val conflicts: List<LocalDate>) : TreatEligibility

    /** The marks have not loaded, or the read failed. Nothing can be promised. */
    data object Unknown : TreatEligibility
}

/**
 * One treat day per seven, in any seven.
 *
 * The rule is **symmetric** — a date is free only when no marked day lies
 * within six days *either side* of it. The obvious reading, "no treat day in
 * the last seven", breaks the moment back-filling is allowed: mark Monday,
 * then go back and mark the Sunday before it, and neither day sees the other
 * in its own backward window. Two treat days, one apart. Looking both ways is
 * what makes the promise true regardless of the order things were marked in.
 */
object TreatDays {

    /** Marked days must be at least this many days apart. */
    const val SPACING_DAYS = 7L

    fun eligibility(date: LocalDate, marks: TreatMarks, today: LocalDate): TreatEligibility {
        if (!marks.loaded) return TreatEligibility.Unknown
        if (date.isAfter(today)) return TreatEligibility.FutureDate

        val settled = effective(marks)
        if (date in settled) return TreatEligibility.AlreadyMarked

        val conflicts = settled.filter { collides(date, it) }.sorted()
        return if (conflicts.isEmpty()) {
            TreatEligibility.Available
        } else {
            TreatEligibility.Blocked(conflicts)
        }
    }

    /** The soonest day on or after [from] that could be marked. */
    fun nextAvailable(marks: TreatMarks, from: LocalDate): LocalDate {
        val settled = effective(marks)
        var day = from
        // Bounded by construction: each marked day can push the answer at most
        // six days, and there are finitely many of them.
        while (settled.any { collides(day, it) }) day = day.plusDays(1)
        return day
    }

    /**
     * The marks that actually count, with any collision resolved.
     *
     * Two devices signed in as the same person can both pass the check against
     * the same snapshot and write days that sit too close together. Rather than
     * hold the write until a server can arbitrate — which would make this the
     * one feature in the app that needs a network — the collision is settled
     * here, the same way on every device that reads it: **whoever marked first
     * keeps it.** [markedAt] is the tiebreak, the date itself only when two
     * writes share a millisecond, so every reader lands on the same answer
     * without talking to any of the others.
     */
    fun effective(marks: TreatMarks): Set<LocalDate> {
        // Fast path: the overwhelmingly normal case is that nothing collides,
        // and it costs one pass to find out.
        val ordered = marks.dates.sortedWith(
            compareBy({ marks.markedAt[it] ?: Long.MAX_VALUE }, { it }),
        )

        val kept = mutableListOf<LocalDate>()
        for (date in ordered) {
            if (kept.none { collides(date, it) }) kept += date
        }
        return kept.toSet()
    }

    /** True when two marked days would be closer together than the rule allows. */
    private fun collides(a: LocalDate, b: LocalDate): Boolean =
        abs(a.toEpochDay() - b.toEpochDay()) < SPACING_DAYS
}

package com.fitness.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The promise these pin down: at most one treat day in any seven consecutive
 * days, whatever order they were marked in.
 */
class TreatDaysTest {

    private val today = LocalDate.of(2026, 9, 7)

    private fun marks(vararg dates: LocalDate) = TreatMarks(
        dates = dates.toSet(),
        markedAt = dates.mapIndexed { i, d -> d to i.toLong() }.toMap(),
        loaded = true,
    )

    private fun eligibility(date: LocalDate, marks: TreatMarks) =
        TreatDays.eligibility(date, marks, today)

    // ---- the spacing rule ----

    @Test
    fun `nothing marked means anything goes`() {
        assertEquals(TreatEligibility.Available, eligibility(today, marks()))
    }

    @Test
    fun `six days apart is too close`() {
        val result = eligibility(today, marks(today.minusDays(6)))

        assertEquals(TreatEligibility.Blocked(listOf(today.minusDays(6))), result)
    }

    @Test
    fun `seven days apart is far enough`() {
        assertEquals(TreatEligibility.Available, eligibility(today, marks(today.minusDays(7))))
    }

    @Test
    fun `the rule looks forward too`() {
        // Back-filling a day that sits just before an existing treat day is the
        // case a backward-only window would let through.
        val result = eligibility(today.minusDays(3), marks(today.minusDays(1)))

        assertEquals(TreatEligibility.Blocked(listOf(today.minusDays(1))), result)
    }

    @Test
    fun `marking in the reverse order gives the same answer`() {
        val forward = eligibility(today, marks(today.minusDays(6)))
        val backward = eligibility(today.minusDays(6), marks(today))

        assertTrue(forward is TreatEligibility.Blocked)
        assertTrue(backward is TreatEligibility.Blocked)
    }

    @Test
    fun `a day can be blocked from both sides at once`() {
        // The two marks are a legal seven apart; the day between them is
        // within six of each, so both have to be named.
        val before = today.minusDays(10)
        val after = today.minusDays(3)
        val result = eligibility(today.minusDays(7), marks(before, after))

        assertEquals(TreatEligibility.Blocked(listOf(before, after)), result)
    }

    @Test
    fun `the same day again is already marked, not blocked`() {
        // Re-tapping is idempotent, and has to say so — "blocked by itself"
        // would be a nonsense the UI would have to translate.
        assertEquals(TreatEligibility.AlreadyMarked, eligibility(today, marks(today)))
    }

    // ---- what cannot be marked ----

    @Test
    fun `tomorrow is not a day anyone has had`() {
        assertEquals(TreatEligibility.FutureDate, eligibility(today.plusDays(1), marks()))
    }

    @Test
    fun `a future date is refused even with nothing marked and no conflict`() {
        // The navigation arrow already stops this on the screen. That is UI,
        // not enforcement, and the rule has to hold on its own.
        assertEquals(TreatEligibility.FutureDate, eligibility(today.plusDays(30), marks()))
    }

    @Test
    fun `marks that have not loaded promise nothing`() {
        // The bug this exists to prevent: a failed read looking exactly like an
        // empty one, and handing out a second treat day in the same week.
        assertEquals(TreatEligibility.Unknown, eligibility(today, TreatMarks.UNKNOWN))
    }

    @Test
    fun `loaded and genuinely empty is not unknown`() {
        assertEquals(
            TreatEligibility.Available,
            eligibility(today, TreatMarks(loaded = true)),
        )
    }

    // ---- calendar edges ----

    @Test
    fun `spacing counts days, not month boundaries`() {
        val endOfMonth = LocalDate.of(2026, 8, 31)
        val marks = TreatMarks(setOf(endOfMonth), mapOf(endOfMonth to 1L), loaded = true)

        assertTrue(
            TreatDays.eligibility(LocalDate.of(2026, 9, 5), marks, today)
                is TreatEligibility.Blocked,
        )
        assertEquals(
            TreatEligibility.Available,
            TreatDays.eligibility(LocalDate.of(2026, 9, 7), marks, today),
        )
    }

    @Test
    fun `spacing crosses a leap day and a year boundary`() {
        val leapDay = LocalDate.of(2024, 2, 29)
        val leap = TreatMarks(setOf(leapDay), mapOf(leapDay to 1L), loaded = true)
        assertTrue(
            TreatDays.eligibility(LocalDate.of(2024, 3, 5), leap, LocalDate.of(2024, 3, 31))
                is TreatEligibility.Blocked,
        )

        val newYearsEve = LocalDate.of(2025, 12, 31)
        val turn = TreatMarks(setOf(newYearsEve), mapOf(newYearsEve to 1L), loaded = true)
        assertEquals(
            TreatEligibility.Available,
            TreatDays.eligibility(LocalDate.of(2026, 1, 7), turn, LocalDate.of(2026, 1, 31)),
        )
    }

    // ---- nextAvailable ----

    @Test
    fun `next available clears the whole window`() {
        assertEquals(
            today.plusDays(1),
            TreatDays.nextAvailable(marks(today.minusDays(6)), today),
        )
    }

    @Test
    fun `next available steps past a run of marks`() {
        // Two legally spaced marks; the answer is a week clear of the later.
        val marks = marks(today.minusDays(13), today.minusDays(6))

        assertEquals(today.plusDays(1), TreatDays.nextAvailable(marks, today.minusDays(13)))
    }

    @Test
    fun `next available is today when today is free`() {
        assertEquals(today, TreatDays.nextAvailable(marks(today.minusDays(9)), today))
    }

    // ---- collisions ----

    @Test
    fun `a collision is settled for whoever marked first`() {
        // Only reachable if the same person marks on two devices against the
        // same stale snapshot. Every reader must land on the same winner.
        val early = today.minusDays(3)
        val late = today
        val marks = TreatMarks(
            dates = setOf(early, late),
            markedAt = mapOf(early to 500L, late to 100L),
            loaded = true,
        )

        // `late` carries the earlier timestamp, so it is the one that stands.
        assertEquals(setOf(late), TreatDays.effective(marks))
    }

    @Test
    fun `settling is stable when two writes share a millisecond`() {
        val a = today.minusDays(2)
        val b = today
        val marks = TreatMarks(setOf(a, b), mapOf(a to 7L, b to 7L), loaded = true)

        assertEquals(TreatDays.effective(marks), TreatDays.effective(marks))
        assertEquals(setOf(a), TreatDays.effective(marks))
    }

    @Test
    fun `days that do not collide all survive`() {
        val marks = marks(today.minusDays(14), today.minusDays(7), today)

        assertEquals(3, TreatDays.effective(marks).size)
    }

    @Test
    fun `a day dropped by settling stops blocking anything`() {
        val early = today.minusDays(3)
        val late = today
        val marks = TreatMarks(
            dates = setOf(early, late),
            markedAt = mapOf(early to 500L, late to 100L),
            loaded = true,
        )

        // `early` lost, so a day seven from `late` is free even though it is
        // only four from the discarded one.
        assertEquals(
            TreatEligibility.Available,
            TreatDays.eligibility(today.plusDays(7), marks, today.plusDays(30)),
        )
    }

    // ---- the property the whole feature promises ----

    @Test
    fun `no two effective marks are ever closer than seven days`() {
        val dates = listOf(0L, 1L, 3L, 6L, 7L, 8L, 13L, 14L, 20L, 21L, 22L, 40L)
            .map { today.minusDays(it) }
        val marks = TreatMarks(
            dates = dates.toSet(),
            markedAt = dates.mapIndexed { i, d -> d to i.toLong() }.toMap(),
            loaded = true,
        )

        val settled = TreatDays.effective(marks).sorted()

        settled.zipWithNext { a, b ->
            assertTrue(
                "$a and $b are closer than ${TreatDays.SPACING_DAYS} days",
                b.toEpochDay() - a.toEpochDay() >= TreatDays.SPACING_DAYS,
            )
        }
    }
}

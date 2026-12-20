package com.fitness.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DayPaceTest {

    private fun at(hour: Int, minute: Int = 0) = hour * 60 + minute

    @Test
    fun `nothing is due before the eating window opens`() {
        assertEquals(0.0, DayPace.expectedFraction(at(5)), 0.001)
        assertEquals(0.0, DayPace.expectedFraction(at(7)), 0.001)
    }

    @Test
    fun `the whole day is due once the window closes`() {
        assertEquals(1.0, DayPace.expectedFraction(at(21)), 0.001)
        assertEquals(1.0, DayPace.expectedFraction(at(23, 30)), 0.001)
    }

    @Test
    fun `by nine the whole day is accounted for`() {
        // Reported from real use: at half past eight the gauge still showed a
        // tenth of the day owing, which reads as "there is time" when there is
        // not. Nobody eats a tenth of their day after nine.
        assertEquals(1.0, DayPace.expectedFraction(at(21)), 0.001)
        assertEquals(0.964, DayPace.expectedFraction(at(20, 30)), 0.01)
    }

    @Test
    fun `half the window is half the day`() {
        // 07:00 to 21:00, so the midpoint is 14:00.
        assertEquals(0.5, DayPace.expectedFraction(at(14)), 0.001)
    }

    @Test
    fun `the same number means opposite things at different hours`() {
        // The whole reason this file exists: 760 of 2000 is comfortable at
        // lunchtime and a barely-eaten day by nine in the evening.
        assertEquals(PaceState.OnPace, DayPace.state(760, 2000, at(12, 30)))
        assertEquals(PaceState.Behind, DayPace.state(760, 2000, at(21)))
    }

    @Test
    fun `eating the day early reads as ahead`() {
        assertEquals(PaceState.Ahead, DayPace.state(1600, 2000, at(12)))
    }

    @Test
    fun `past the goal is over, whatever the hour`() {
        assertEquals(PaceState.Over, DayPace.state(2100, 2000, at(9)))
        assertEquals(PaceState.Over, DayPace.state(2100, 2000, at(21)))
    }

    @Test
    fun `a lumpy lunch does not flip the state on its own`() {
        // Tolerance exists so a single meal does not spend the afternoon
        // toggling the caption.
        assertEquals(PaceState.OnPace, DayPace.state(900, 2000, at(14)))
    }

    @Test
    fun `no goal means no pace`() {
        assertEquals(PaceState.Unknown, DayPace.state(760, null, at(12)))
        assertEquals(PaceState.Unknown, DayPace.state(760, 0, at(12)))
    }

    @Test
    fun `levels are what is left and what should still be left`() {
        val (left, due) = DayPace.levels(760, 2000, at(14))!!
        assertEquals(0.62, left, 0.001)
        assertEquals(0.5, due, 0.001)
    }

    @Test
    fun `the vessel empties rather than going negative`() {
        val (left, _) = DayPace.levels(2600, 2000, at(20))!!
        assertEquals(0.0, left, 0.001)
    }

    @Test
    fun `no goal draws no gauge`() {
        assertNull(DayPace.levels(760, null, at(12)))
    }
}

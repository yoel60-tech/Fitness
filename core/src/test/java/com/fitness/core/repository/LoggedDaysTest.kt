package com.fitness.core.repository

import com.fitness.core.model.DailySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoggedDaysTest {

    private var n = 0
    private fun day(calories: Int) =
        DailySummary("2026-08-%02d".format(++n), calories, calories / 20.0, 2000, 120)

    private fun names(days: List<DailySummary>) = days.map { it.calories }

    @Test
    fun `a day with nothing logged never counts`() {
        val days = listOf(day(1900), day(0), day(2100), day(2000))
        assertFalse(names(LoggedDays.complete(days)).contains(0))
    }

    @Test
    fun `a half-logged day is dropped`() {
        // The case this exists for: breakfast logged, the rest forgotten.
        val days = listOf(day(1900), day(2100), day(2000), day(320))
        assertEquals(listOf(1900, 2100, 2000), names(LoggedDays.complete(days)))
    }

    @Test
    fun `a genuinely big day is kept`() {
        // A symmetric filter would call this an outlier. It is a holiday.
        val days = listOf(day(1900), day(2100), day(2000), day(4200))
        assertTrue(names(LoggedDays.complete(days)).contains(4200))
    }

    @Test
    fun `a genuinely light day is kept`() {
        // Well above the floor and above half the median, so it is eating,
        // not a logging gap.
        val days = listOf(day(2000), day(2200), day(2100), day(1300))
        assertTrue(names(LoggedDays.complete(days)).contains(1300))
    }

    @Test
    fun `several near-empty days do not mask each other`() {
        // Exactly what a standard-deviation filter gets wrong: these four
        // inflate the spread until the threshold stops catching them.
        val days = listOf(
            day(2000), day(2100), day(1950), day(2050),
            day(210), day(180), day(300), day(240),
        )
        val kept = names(LoggedDays.complete(days))
        assertEquals(listOf(2000, 2100, 1950, 2050), kept)
    }

    @Test
    fun `the floor is absolute, not only relative`() {
        // Half the median would allow 350 here; a person did not eat 350.
        val days = listOf(day(700), day(720), day(680), day(350))
        assertFalse(names(LoggedDays.complete(days)).contains(350))
    }

    @Test
    fun `too few days to judge means judging none of them`() {
        val days = listOf(day(2000), day(400))
        assertEquals(listOf(2000, 400), names(LoggedDays.complete(days)))
    }

    @Test
    fun `a range with nothing logged yields nothing`() {
        assertTrue(LoggedDays.complete(listOf(day(0), day(0))).isEmpty())
    }

    @Test
    fun `when every day looks low the days are kept rather than the screen emptied`() {
        // The floor is wrong for this person, not every one of their days.
        val days = listOf(day(300), day(280), day(320))
        assertEquals(3, LoggedDays.complete(days).size)
    }

    @Test
    fun `an excluded day can be named as excluded`() {
        val days = listOf(day(1900), day(2100), day(2000), day(320))
        val dropped = days.last()
        assertTrue(LoggedDays.isIncomplete(dropped, days))
        assertFalse(LoggedDays.isIncomplete(days.first(), days))
    }

    @Test
    fun `an empty day is not called incomplete — it is simply empty`() {
        val days = listOf(day(1900), day(2100), day(2000), day(0))
        assertFalse(LoggedDays.isIncomplete(days.last(), days))
    }
}

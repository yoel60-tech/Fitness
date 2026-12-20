package com.fitness.core.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class GoalStreaksTest {

    private var n = 0

    private fun full() = DayGoals("d${n++}", GoalOutcome.Met, GoalOutcome.Met)
    private fun close() = DayGoals("d${n++}", GoalOutcome.Close, GoalOutcome.Close)
    private fun missed() = DayGoals("d${n++}", GoalOutcome.Missed, GoalOutcome.Met)
    private fun blank() = DayGoals("d${n++}", GoalOutcome.NotLogged, GoalOutcome.NotLogged)

    @Test
    fun `a run of good days is the streak`() {
        val summary = GoalStreaks.of(listOf(full(), full(), full()))

        assertEquals(3, summary.current)
        assertEquals(3, summary.longest)
        assertEquals(3, summary.fullDays)
    }

    @Test
    fun `close still counts — that is what the faded heart means`() {
        val summary = GoalStreaks.of(listOf(full(), close(), full()))

        assertEquals(3, summary.current)
    }

    @Test
    fun `a missed day breaks the run`() {
        val summary = GoalStreaks.of(listOf(full(), full(), missed(), full()))

        assertEquals(1, summary.current)
        assertEquals(2, summary.longest)
    }

    @Test
    fun `a day nobody logged neither breaks nor extends`() {
        // Breaking here would punish a forgotten entry as hard as going over,
        // and those are not the same kind of fact.
        val summary = GoalStreaks.of(listOf(full(), blank(), full()))

        assertEquals(2, summary.current)
        assertEquals(2, summary.longest)
        // And it must not be counted as a win either.
        assertEquals(2, summary.fullDays)
        assertEquals(2, summary.judgedDays)
    }

    @Test
    fun `a stretch of nothing logged does not become a perfect stretch`() {
        val summary = GoalStreaks.of(List(14) { blank() })

        assertEquals(0, summary.current)
        assertEquals(0, summary.longest)
        assertEquals(0, summary.judgedDays)
    }

    @Test
    fun `the current streak is the tail, not the best run`() {
        val summary = GoalStreaks.of(
            listOf(full(), full(), full(), full(), missed(), full(), full()),
        )

        assertEquals(2, summary.current)
        assertEquals(4, summary.longest)
    }

    @Test
    fun `unlogged days at the end do not end the streak`() {
        val summary = GoalStreaks.of(listOf(full(), full(), blank(), blank()))

        assertEquals(2, summary.current)
    }

    @Test
    fun `a treat day carries the streak across a day that went over`() {
        // What the whole feature is for: the run survives a planned blowout.
        val treat = DayGoalOutcomes.of(
            com.fitness.core.model.DailySummary("d-treat", 3200, 40.0, 2000, 120),
            2000,
            120,
            isTreatDay = true,
        )
        val summary = GoalStreaks.of(listOf(full(), full(), treat, full()))

        assertEquals(4, summary.current)
        assertEquals(4, summary.longest)
    }

    @Test
    fun `no history is zero, not a crash`() {
        val summary = GoalStreaks.of(emptyList())

        assertEquals(0, summary.current)
        assertEquals(0, summary.longest)
        assertEquals(0, summary.fullDays)
        assertEquals(0, summary.judgedDays)
    }
}

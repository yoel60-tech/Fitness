package com.fitness.core.repository

import com.fitness.core.model.GoalRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalTimelineTest {

    private val history = listOf(
        GoalRecord("2026-01-01", calorieGoal = 2000, proteinGoal = 120),
        GoalRecord("2026-03-15", calorieGoal = 1800, proteinGoal = 140),
    )

    private val timeline = GoalTimeline(history, fallback = 2500 to 100)

    @Test
    fun `a day uses the goal that was in force that day`() {
        assertEquals(2000, timeline.calorieGoalOn("2026-02-10"))
        assertEquals(1800, timeline.calorieGoalOn("2026-04-01"))
    }

    @Test
    fun `a goal applies from its own date onward, never backward`() {
        // The reported problem: raising today's target must not redraw last
        // month as if it had always been that.
        assertEquals(2000, timeline.calorieGoalOn("2026-03-14"))
        assertEquals(1800, timeline.calorieGoalOn("2026-03-15"))
    }

    @Test
    fun `days older than every record fall back to the current goal`() {
        // All history from before goals were tracked — unchanged behaviour.
        assertEquals(2500, timeline.calorieGoalOn("2025-12-31"))
        assertEquals(100, timeline.proteinGoalOn("2025-12-31"))
    }

    @Test
    fun `protein follows the same record as calories`() {
        assertEquals(120, timeline.proteinGoalOn("2026-02-10"))
        assertEquals(140, timeline.proteinGoalOn("2026-04-01"))
    }

    @Test
    fun `records given out of order still resolve correctly`() {
        val shuffled = GoalTimeline(history.reversed(), fallback = 2500 to 100)
        assertEquals(2000, shuffled.calorieGoalOn("2026-02-10"))
        assertEquals(1800, shuffled.calorieGoalOn("2026-04-01"))
    }

    @Test
    fun `no records at all means the current goal everywhere`() {
        val empty = GoalTimeline(emptyList(), fallback = 2200 to 130)
        assertEquals(2200, empty.calorieGoalOn("2020-01-01"))
        assertEquals(2200, empty.calorieGoalOn("2030-01-01"))
    }

    @Test
    fun `an unset goal stays unset rather than becoming zero`() {
        val none = GoalTimeline(listOf(GoalRecord("2026-01-01")), fallback = 2000 to 100)
        assertNull(none.calorieGoalOn("2026-06-01"))
        assertNull(none.proteinGoalOn("2026-06-01"))
    }

    @Test
    fun `records with no date are ignored`() {
        val withBlank = GoalTimeline(history + GoalRecord("", 9999, 999), fallback = 2500 to 100)
        assertEquals(2000, withBlank.calorieGoalOn("2026-02-10"))
    }

    @Test
    fun `change points are the days the goal actually moved`() {
        val week = listOf("2026-03-13", "2026-03-14", "2026-03-15", "2026-03-16")
        assertEquals(setOf("2026-03-15"), timeline.calorieChangesWithin(week))
    }

    @Test
    fun `the first day on screen is never a change point`() {
        // Nothing earlier is visible to have changed from.
        assertTrue(timeline.calorieChangesWithin(listOf("2026-03-15", "2026-03-16")).isEmpty())
    }

    @Test
    fun `a steady goal has no change points`() {
        val week = listOf("2026-02-01", "2026-02-02", "2026-02-03")
        assertTrue(timeline.calorieChangesWithin(week).isEmpty())
    }
}

class GoalTimelineSeedingTest {

    @Test
    fun `a single record dated today leaves the whole past on the new goal`() {
        // The bug this is here to describe. One record from today is the
        // earliest one, so every earlier day finds nothing and falls back to
        // the goal being set right now — the entire history redraws.
        val onlyToday = GoalTimeline(
            listOf(GoalRecord("2026-08-24", calorieGoal = 1700)),
            fallback = 1700 to 120,
        )
        assertEquals(1700, onlyToday.calorieGoalOn("2026-08-01"))
    }

    @Test
    fun `seeding the previous goal keeps the past on the old number`() {
        // What ProfileRepository.setGoals now writes: the goal in force until
        // now, dated as far back as the app goes, then the new one from today.
        val seeded = GoalTimeline(
            listOf(
                GoalRecord("1970-01-01", calorieGoal = 2000, proteinGoal = 150),
                GoalRecord("2026-08-24", calorieGoal = 1700, proteinGoal = 120),
            ),
            fallback = 1700 to 120,
        )
        assertEquals(2000, seeded.calorieGoalOn("2026-08-01"))
        assertEquals(150, seeded.proteinGoalOn("2026-08-01"))
        assertEquals(1700, seeded.calorieGoalOn("2026-08-24"))
        assertEquals(1700, seeded.calorieGoalOn("2026-09-10"))
    }

    @Test
    fun `a second change only moves days from its own date on`() {
        val twice = GoalTimeline(
            listOf(
                GoalRecord("1970-01-01", calorieGoal = 2000),
                GoalRecord("2026-08-24", calorieGoal = 1700),
                GoalRecord("2026-09-01", calorieGoal = 1500),
            ),
            fallback = 1500 to 120,
        )
        assertEquals(2000, twice.calorieGoalOn("2026-08-20"))
        assertEquals(1700, twice.calorieGoalOn("2026-08-28"))
        assertEquals(1500, twice.calorieGoalOn("2026-09-05"))
    }
}

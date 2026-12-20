package com.fitness.core.repository

import com.fitness.core.model.DailySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The asymmetry these pin down: calories are a ceiling, protein is a floor.
 */
class DayGoalOutcomeTest {

    private fun day(calories: Int, protein: Double = 150.0) =
        DailySummary("2026-09-04", calories, protein, calorieGoal = null, proteinGoal = null)

    private fun judge(
        calories: Int = 1800,
        protein: Double = 150.0,
        calorieGoal: Int? = 2000,
        proteinGoal: Int? = 120,
    ) =
        DayGoalOutcomes.of(day(calories, protein), calorieGoal, proteinGoal)

    // ---- calories: a ceiling ----

    @Test
    fun `well under the calorie ceiling is a pass`() {
        assertEquals(GoalOutcome.Met, judge(calories = 1600).calories)
    }

    @Test
    fun `exactly on the calorie goal is a pass`() {
        assertEquals(GoalOutcome.Met, judge(calories = 2000).calories)
    }

    @Test
    fun `a little over is still a pass, but a faded one`() {
        assertEquals(GoalOutcome.Close, judge(calories = 2001).calories)
        assertEquals(GoalOutcome.Close, judge(calories = 2200).calories)
    }

    @Test
    fun `one calorie past the tolerance is a miss`() {
        assertEquals(GoalOutcome.Missed, judge(calories = 2201).calories)
    }

    // ---- protein: a floor ----

    @Test
    fun `over the protein goal is a pass`() {
        assertEquals(GoalOutcome.Met, judge(protein = 160.0).protein)
    }

    @Test
    fun `exactly on the protein goal is a pass`() {
        assertEquals(GoalOutcome.Met, judge(protein = 120.0).protein)
    }

    @Test
    fun `a little under is still a pass, but a faded one`() {
        assertEquals(GoalOutcome.Close, judge(protein = 119.0).protein)
        assertEquals(GoalOutcome.Close, judge(protein = 105.0).protein)
    }

    @Test
    fun `one gram past the tolerance is a miss`() {
        assertEquals(GoalOutcome.Missed, judge(protein = 104.9).protein)
    }

    @Test
    fun `the two goals are judged in opposite directions`() {
        // The same "short of the number" is a pass for protein and would be a
        // pass for calories too — that is the asymmetry, stated once.
        val lowBoth = judge(calories = 1000, protein = 50.0)

        assertEquals(GoalOutcome.Met, lowBoth.calories)
        assertEquals(GoalOutcome.Missed, lowBoth.protein)
    }

    // ---- what cannot be judged ----

    @Test
    fun `a day with no goal is not judged`() {
        val result = judge(calories = 1800, calorieGoal = null, proteinGoal = null)

        assertEquals(GoalOutcome.NotLogged, result.calories)
        assertEquals(GoalOutcome.NotLogged, result.protein)
        assertTrue(result.isBlank)
    }

    @Test
    fun `a day holding almost nothing was not logged, not won`() {
        // Under a ceiling, one coffee would otherwise be a perfect day — and it
        // is exactly the day somebody forgot to finish logging.
        val result = judge(calories = 90)

        assertEquals(GoalOutcome.NotLogged, result.calories)
        assertEquals(GoalOutcome.NotLogged, result.protein)
    }

    @Test
    fun `a genuinely light day still counts`() {
        val result = judge(calories = LoggedDays.MIN_PLAUSIBLE_CALORIES, protein = 130.0)

        assertEquals(GoalOutcome.Met, result.calories)
        assertEquals(GoalOutcome.Met, result.protein)
    }

    @Test
    fun `only one goal set still judges that one`() {
        val result = judge(calories = 1800, proteinGoal = null)

        assertEquals(GoalOutcome.Met, result.calories)
        assertEquals(GoalOutcome.NotLogged, result.protein)
        assertFalse(result.isBlank)
        // Half a verdict is not a full day.
        assertFalse(result.isFullDay)
    }

    @Test
    fun `a full day needs both, and close counts`() {
        assertTrue(judge(calories = 2100, protein = 110.0).isFullDay)
        assertFalse(judge(calories = 2400, protein = 130.0).isFullDay)
    }

    // ---- a treat day ----

    private fun treat(calories: Int = 1800, protein: Double = 150.0) =
        DayGoalOutcomes.of(day(calories, protein), 2000, 120, isTreatDay = true)

    @Test
    fun `a treat day passes however far over it went`() {
        val result = treat(calories = 2900, protein = 60.0)

        assertEquals(GoalOutcome.Met, result.calories)
        assertEquals(GoalOutcome.Met, result.protein)
        assertTrue(result.isFullDay)
    }

    @Test
    fun `a treat day with nothing logged still counts`() {
        // The declaration is the point. Requiring a day whose whole purpose is
        // not to be counted to nonetheless be logged would defeat it — so this
        // deliberately passes the MIN_PLAUSIBLE_CALORIES guard.
        val result = treat(calories = 0, protein = 0.0)

        assertEquals(GoalOutcome.Met, result.calories)
        assertEquals(GoalOutcome.Met, result.protein)
        assertFalse(result.isBlank)
    }

    @Test
    fun `a treat day passes with no goals set at all`() {
        val result = DayGoalOutcomes.of(day(3000), null, null, isTreatDay = true)

        assertTrue(result.isFullDay)
    }

    @Test
    fun `not marking the flag leaves every verdict where it was`() {
        // The parameter defaults to false, so no existing caller changed.
        assertEquals(judge(calories = 2900, protein = 60.0), DayGoalOutcomes.of(
            day(2900, 60.0), 2000, 120,
        ))
    }
}

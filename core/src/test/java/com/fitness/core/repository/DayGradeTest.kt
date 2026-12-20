package com.fitness.core.repository

import com.fitness.core.model.DailySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayGradeTest {

    private fun day(
        calories: Int,
        protein: Double = 0.0,
        goal: Int? = 2000,
        proteinGoal: Int? = 120,
        date: String = "2026-08-23",
    ) = DailySummary(date, calories, protein, goal, proteinGoal)

    private fun at(hour: Int, minute: Int = 0) = hour * 60 + minute

    @Test
    fun `too early to judge says nothing`() {
        // At eight in the morning everyone is perfectly on track, and saying
        // so devalues the praise that comes later.
        val grade = DayGrades.of(day(0), at(7, 30))
        assertEquals(GradeLevel.Unknown, grade.level)
        assertTrue(grade.note.isEmpty())
        assertTrue(grade.headline.isEmpty())
    }

    // ---- the headline names the actual gap ----

    @Test
    fun `the headline counts the calories still owing`() {
        assertEquals("1,000 קק״ל נותרו היום".replace(",", ""),
            DayGrades.of(day(1000, protein = 60.0), at(14)).headline)
    }

    @Test
    fun `protein is named when it is the weaker of the two`() {
        // Hitting the calories on nothing but carbohydrate is the failure a
        // calorie count alone cannot see, so it is the one said out loud.
        val grade = DayGrades.of(day(1400, protein = 10.0), at(16))
        assertTrue(grade.headline, grade.headline.contains("חלבון"))
        assertTrue(grade.headline, grade.headline.contains("110"))
    }

    @Test
    fun `finishing the protein is called out`() {
        val grade = DayGrades.of(day(1200, protein = 130.0), at(16))
        assertTrue(grade.headline, grade.headline.contains("החלבון הושלם"))
    }

    @Test
    fun `landing exactly on the goal is said plainly`() {
        assertEquals("היעד הושלם בדיוק", DayGrades.of(day(2000, protein = 120.0), at(20)).headline)
    }

    @Test
    fun `the headline holds still through the day`() {
        val a = DayGrades.of(day(1000, protein = 60.0), at(14))
        val b = DayGrades.of(day(1000, protein = 60.0), at(14, 20))
        assertEquals(a.headline, b.headline)
        assertEquals(a.note, b.note)
    }

    @Test
    fun `no goal means no grade`() {
        assertEquals(GradeLevel.Unknown, DayGrades.of(day(900, goal = null), at(15)).level)
    }

    @Test
    fun `a day right on pace grades well`() {
        // 14:30 is halfway through the window, so half of each goal.
        val grade = DayGrades.of(day(1000, protein = 60.0), at(14, 30))
        assertTrue(grade.level == GradeLevel.Excellent || grade.level == GradeLevel.Good)
    }

    @Test
    fun `barely eating by evening grades poor`() {
        assertEquals(GradeLevel.Poor, DayGrades.of(day(300, protein = 10.0), at(21)).level)
    }

    @Test
    fun `over the goal is graded poor and spoken to differently`() {
        val grade = DayGrades.of(day(2800, protein = 130.0), at(20))
        assertEquals(GradeLevel.Poor, grade.level)
        // The headline states the overshoot in numbers rather than leaving
        // the reader to guess what "poor" was based on.
        assertEquals("עברת ב־800 קק״ל", grade.headline)
        // And the note never tells someone who ate 2,800 to eat more.
        listOf("לסגור", "קח משהו", "ארוחה אחת טובה").forEach {
            assertTrue(grade.note, !grade.note.contains(it))
        }
    }

    @Test
    fun `hitting calories on nothing but sugar is not an excellent day`() {
        // Same calories, no protein: the day should grade lower.
        val balanced = DayGrades.of(day(1000, protein = 60.0), at(14, 30)).level
        val sugary = DayGrades.of(day(1000, protein = 2.0), at(14, 30)).level
        assertTrue(sugary.filled < balanced.filled)
    }

    @Test
    fun `protein is ignored when no protein goal is set`() {
        val grade = DayGrades.of(day(1000, protein = 0.0, proteinGoal = null), at(14, 30))
        assertTrue(grade.level == GradeLevel.Excellent || grade.level == GradeLevel.Good)
    }

    @Test
    fun `a different day gets a different line`() {
        val monday = DayGrades.of(day(300, date = "2026-08-23"), at(21)).note
        val tuesday = DayGrades.of(day(300, date = "2026-08-24"), at(21)).note
        assertNotEquals(monday, tuesday)
    }

    @Test
    fun `nothing in any pool scolds`() {
        // The level carries the bad news; the sentence carries the way out.
        val scolding = listOf("גרוע", "נכשלת", "אכזבה", "רע מאוד", "בושה")
        val everyLine: List<String> = listOf(0, 300, 1000, 1400, 2800).flatMap { calories ->
            listOf(at(12), at(16), at(21)).flatMap { minute ->
                val grade = DayGrades.of(day(calories), minute)
                listOf(grade.note, grade.headline)
            }
        }
        everyLine.forEach { line ->
            scolding.forEach { word -> assertTrue(line, !line.contains(word)) }
        }
    }

    @Test
    fun `the meter fills with the level`() {
        assertEquals(0, GradeLevel.Unknown.filled)
        assertEquals(1, GradeLevel.Poor.filled)
        assertEquals(4, GradeLevel.Excellent.filled)
    }
}

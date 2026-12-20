package com.fitness.core.repository

import com.fitness.core.model.BodyMeasurement
import com.fitness.core.model.MeasurementField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CorrelationTest {

    // 2026-09-04 is a Friday.
    private val firstFriday = LocalDate.of(2026, 9, 4)

    private fun fridays(count: Int) = (0 until count).map { firstFriday.plusWeeks(it.toLong()) }

    private fun weighIns(vararg kg: Double): List<BodyMeasurement> =
        kg.mapIndexed { index, value ->
            BodyMeasurement(date = firstFriday.plusWeeks(index.toLong()).toString(), weightKg = value)
        }

    /** Every day from a week before the first Friday onward gets [calories]. */
    private fun everyDay(weeks: Int, calories: (LocalDate) -> Int): Map<String, Int> {
        val start = firstFriday.minusDays(8)
        val end = firstFriday.plusWeeks(weeks.toLong())
        return generateSequence(start) { it.plusDays(1) }
            .takeWhile { !it.isAfter(end) }
            .associate { it.toString() to calories(it) }
    }

    // ---- pearson ----

    @Test
    fun `a perfect straight line comes back as one`() {
        val r = Correlation.pearson(listOf(1.0 to 2.0, 2.0 to 4.0, 3.0 to 6.0, 4.0 to 8.0))
        assertEquals(1.0, r!!, 1e-9)
    }

    @Test
    fun `a perfectly inverse line comes back as minus one`() {
        val r = Correlation.pearson(listOf(1.0 to 8.0, 2.0 to 6.0, 3.0 to 4.0, 4.0 to 2.0))
        assertEquals(-1.0, r!!, 1e-9)
    }

    @Test
    fun `fewer than three points says nothing rather than something`() {
        assertNull(Correlation.pearson(listOf(1.0 to 2.0, 2.0 to 4.0)))
        assertNull(Correlation.pearson(emptyList()))
    }

    @Test
    fun `a series that never varies has no direction to correlate with`() {
        // Zero variance would divide by zero; the honest answer is "unknown".
        assertNull(Correlation.pearson(listOf(1.0 to 5.0, 2.0 to 5.0, 3.0 to 5.0)))
        assertNull(Correlation.pearson(listOf(5.0 to 1.0, 5.0 to 2.0, 5.0 to 3.0)))
    }

    @Test
    fun `r never escapes minus one to one`() {
        val r = Correlation.pearson(listOf(0.0 to 0.0, 1e8 to 1e8, 2e8 to 2e8, 3e8 to 3e8))
        assertTrue(r!! in -1.0..1.0)
    }

    // ---- weeklyPairs ----

    @Test
    fun `each measurement is paired with the week that came before it`() {
        val measurements = weighIns(80.0, 79.0, 78.0, 77.0)
        val calories = everyDay(4) { 2_000 }

        val pairs = Correlation.weeklyPairs(
            measurements, MeasurementField.WEIGHT, calories, excludeWeekend = false,
        )

        assertEquals(4, pairs.size)
        pairs.forEach { assertEquals(2_000.0, it.first, 1e-9) }
        assertEquals(listOf(80.0, 79.0, 78.0, 77.0), pairs.map { it.second })
    }

    @Test
    fun `the measurement day itself is not counted`() {
        // A Friday reading is taken before most of Friday has been eaten, so
        // counting Friday would credit the week with food that came after it.
        val measurements = weighIns(80.0, 79.0, 78.0)
        val calories = everyDay(3) { if (it.dayOfWeek == java.time.DayOfWeek.FRIDAY) 9_000 else 2_000 }

        val pairs = Correlation.weeklyPairs(
            measurements, MeasurementField.WEIGHT, calories, excludeWeekend = false,
        )

        // Exactly one Friday falls inside each seven-day window (the one before).
        val expected = (6 * 2_000 + 9_000) / 7.0
        pairs.forEach { assertEquals(expected, it.first, 1e-9) }
    }

    @Test
    fun `excluding the weekend drops Friday and Saturday from the average`() {
        val measurements = weighIns(80.0, 79.0, 78.0)
        val calories = everyDay(3) {
            when (it.dayOfWeek) {
                java.time.DayOfWeek.FRIDAY, java.time.DayOfWeek.SATURDAY -> 5_000
                else -> 2_000
            }
        }

        val withWeekend = Correlation.weeklyPairs(
            measurements, MeasurementField.WEIGHT, calories, excludeWeekend = false,
        )
        val without = Correlation.weeklyPairs(
            measurements, MeasurementField.WEIGHT, calories, excludeWeekend = true,
        )

        assertEquals(3, without.size)
        without.forEach { assertEquals(2_000.0, it.first, 1e-9) }
        assertTrue(withWeekend.first().first > without.first().first)
    }

    @Test
    fun `a thinly logged week is skipped rather than averaged`() {
        // Two logged days is not a week. Letting it through would put a
        // confident-looking point on a chart built from almost nothing.
        val measurements = weighIns(80.0, 79.0)
        val fullWeek = everyDay(2) { 2_000 }
        val sparse = fullWeek.filterKeys {
            LocalDate.parse(it).isAfter(firstFriday.minusDays(3)) || it >= firstFriday.toString()
        }

        val pairs = Correlation.weeklyPairs(
            measurements, MeasurementField.WEIGHT, sparse, excludeWeekend = false,
        )

        assertTrue("the first week had too few logged days", pairs.size < 2)
    }

    @Test
    fun `a day with zero calories counts as not logged`() {
        val measurements = weighIns(80.0)
        val calories = everyDay(1) { 0 }

        val pairs = Correlation.weeklyPairs(
            measurements, MeasurementField.WEIGHT, calories, excludeWeekend = false,
        )

        assertTrue(pairs.isEmpty())
    }

    @Test
    fun `a week where the field was not measured is skipped`() {
        val measurements = listOf(
            BodyMeasurement(date = fridays(2)[0].toString(), weightKg = 80.0),
            // Only the waist that week — no weight to correlate.
            BodyMeasurement(date = fridays(2)[1].toString(), waistCm = 95.0),
        )
        val calories = everyDay(2) { 2_000 }

        val pairs = Correlation.weeklyPairs(
            measurements, MeasurementField.WEIGHT, calories, excludeWeekend = false,
        )

        assertEquals(1, pairs.size)
    }

    @Test
    fun `a malformed date is skipped rather than thrown`() {
        val measurements = listOf(BodyMeasurement(date = "not-a-date", weightKg = 80.0))

        val pairs = Correlation.weeklyPairs(
            measurements, MeasurementField.WEIGHT, everyDay(1) { 2_000 }, excludeWeekend = false,
        )

        assertTrue(pairs.isEmpty())
    }

    // ---- of / describe ----

    @Test
    fun `a thin sample is reported as thin`() {
        val measurements = weighIns(80.0, 79.5, 79.0, 78.5)
        var day = 0
        val calories = everyDay(4) { 2_000 + (day++ % 5) * 100 }

        val result = Correlation.of(
            measurements, MeasurementField.WEIGHT, calories, excludeWeekend = false,
        )

        assertEquals(4, result!!.n)
        assertTrue("four weeks is below the display floor", result.isThin)
    }

    @Test
    fun `the description names the direction`() {
        assertTrue(Correlation.describe(0.75).contains("חיובי"))
        assertTrue(Correlation.describe(-0.75).contains("שלילי"))
        // Near zero there is no direction worth naming.
        assertTrue(!Correlation.describe(0.05).contains("חיובי"))
    }
}

package com.fitness.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartAxisTest {
    @Test
    fun `small increases in working weight remain visible`() {
        val axis = ChartAxis.fitted(100f, 102.5f)
        assertTrue(axis.min <= 100f && axis.max >= 102.5f)
        assertTrue(axis.fraction(102.5f) - axis.fraction(100f) >= 0.3f)
    }

    @Test
    fun `repetition axis uses whole numbers even for one rep improvement`() {
        listOf(8f to 9f, 8f to 8f, 1f to 2f, 20f to 50f).forEach { (lo, hi) ->
            val axis = ChartAxis.fitted(lo, hi, minimumStep = 1f)
            assertTrue(axis.min <= lo && axis.max >= hi)
            (0..ChartAxis.TICKS).forEach { tick ->
                assertEquals(axis.tickValue(tick).toInt().toFloat(), axis.tickValue(tick), 0.001f)
            }
        }
    }

    @Test
    fun `volume is fitted to its own magnitude`() {
        val axis = ChartAxis.fitted(4000f, 4200f)
        assertTrue(axis.min > 3000f)
        assertTrue(axis.fraction(4200f) - axis.fraction(4000f) >= 0.3f)
    }

    // ---- fromZero: the bar-chart behaviour, which must not drift ----

    @Test
    fun `a zero-based axis still rounds up to readable gridlines`() {
        // 1,847 kcal must not put the top gridline on 1,847.
        val axis = ChartAxis.fromZero(1_847f)

        assertEquals(0f, axis.min, 0f)
        assertEquals(2_000f, axis.max, 0f)
    }

    @Test
    fun `an empty series gets a usable axis instead of a zero-height one`() {
        val axis = ChartAxis.fromZero(0f)

        assertEquals(0f, axis.min, 0f)
        assertTrue(axis.span > 0f)
    }

    // ---- fitted: the reported bug ----

    @Test
    fun `a waist going 95 to 105 fills the chart instead of hugging the bottom`() {
        // The reported bug: against a zero baseline this range occupied ~8% of
        // the chart and read as a flat line.
        val axis = ChartAxis.fitted(95f, 105f)

        assertTrue("axis must not start at zero", axis.min > 50f)
        assertTrue("95 must sit well above the floor", axis.fraction(95f) > 0.05f)
        assertTrue("105 must sit well below the ceiling", axis.fraction(105f) < 0.95f)
        // Was 0.08 of the chart height before the fix. It is not 1.0 now and
        // should not be: snapping the gridlines onto round numbers (90, 95,
        // 100, 105, 110) costs some tightness, and a readable axis is worth
        // more than a perfectly filled one.
        assertTrue(
            "data should fill much of the plot, was ${axis.fraction(105f) - axis.fraction(95f)}",
            axis.fraction(105f) - axis.fraction(95f) >= 0.45f,
        )
    }

    @Test
    fun `the fitted window always contains the data`() {
        listOf(
            74.2f to 76.8f,
            95f to 105f,
            0.4f to 0.9f,
            1_800f to 2_400f,
            29.5f to 30.5f,
        ).forEach { (lo, hi) ->
            val axis = ChartAxis.fitted(lo, hi)
            assertTrue("$lo below ${axis.min}", axis.min <= lo)
            assertTrue("$hi above ${axis.max}", axis.max >= hi)
        }
    }

    @Test
    fun `a series that never changed gets a window instead of a divide by zero`() {
        val axis = ChartAxis.fitted(80f, 80f)

        assertTrue(axis.span > 0f)
        assertTrue(axis.fraction(80f).isFinite())
        // Centred, so a flat line sits mid-chart rather than on the frame.
        assertEquals(0.5f, axis.fraction(80f), 0.35f)
    }

    @Test
    fun `a flat series at zero does not produce NaN`() {
        val axis = ChartAxis.fitted(0f, 0f)

        assertTrue(axis.span > 0f)
        assertTrue(axis.fraction(0f).isFinite())
    }

    @Test
    fun `arguments in either order describe the same axis`() {
        assertEquals(ChartAxis.fitted(95f, 105f), ChartAxis.fitted(105f, 95f))
    }

    @Test
    fun `negative values are handled — a percent-change series crosses zero`() {
        // Normalised mode plots change from the first reading, so a loss is
        // genuinely negative and the axis has to reach below zero.
        val axis = ChartAxis.fitted(-4.2f, 1.5f)

        assertTrue(axis.min <= -4.2f)
        assertTrue(axis.max >= 1.5f)
        assertTrue(axis.fraction(0f) in 0f..1f)
    }

    @Test
    fun `gridlines are evenly spaced and span the axis`() {
        val axis = ChartAxis.fitted(95f, 105f)

        assertEquals(axis.min, axis.tickValue(0), 1e-3f)
        assertEquals(axis.max, axis.tickValue(ChartAxis.TICKS), 1e-3f)
        val gap = axis.tickValue(1) - axis.tickValue(0)
        (1 until ChartAxis.TICKS).forEach {
            assertEquals(gap, axis.tickValue(it + 1) - axis.tickValue(it), 1e-3f)
        }
    }

    @Test
    fun `a non-finite input degrades instead of throwing`() {
        assertTrue(ChartAxis.fitted(Float.NaN, 10f).span > 0f)
        assertTrue(ChartAxis.fromZero(Float.POSITIVE_INFINITY).span > 0f)
    }
}

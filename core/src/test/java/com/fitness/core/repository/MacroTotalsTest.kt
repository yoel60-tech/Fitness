package com.fitness.core.repository

import com.fitness.core.model.MacroTotal
import com.fitness.core.model.MealItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one invariant the whole macro feature rests on: a missing figure means
 * nobody measured it, and it must never become a zero.
 */
class MacroTotalsTest {

    private fun item(calories: Int, carbs: Double? = null) =
        MealItem(name = "x", quantity = 1.0, unit = "יחידה", calories = calories, carbsG = carbs)

    @Test
    fun `a new item knows none of its macros`() {
        // If this ever defaults to 0.0, every unmeasured food in the app starts
        // claiming it was measured and found to contain nothing.
        val fresh = MealItem()

        assertNull(fresh.carbsG)
        assertNull(fresh.fatG)
        assertNull(fresh.fiberG)
    }

    @Test
    fun `a sum of nothing known is null, not zero`() {
        assertNull(listOf(item(100), item(200)).knownSum { it.carbsG })
    }

    @Test
    fun `a sum counts only what was known`() {
        val sum = listOf(item(100, 20.0), item(200), item(50, 5.5)).knownSum { it.carbsG }

        assertEquals(25.5, sum!!, 1e-9)
    }

    @Test
    fun `coverage is weighted by calories, not by how many rows there are`() {
        // A 40-kcal cucumber with no figure barely dents a day; a 600-kcal
        // shawarma with none wrecks it. Counting rows would rate them the same.
        val total = listOf(item(40), item(600, 50.0)).carbsTotal()

        assertEquals(50.0, total.grams, 1e-9)
        assertEquals(600, total.coveredCalories)
        assertEquals(640, total.totalCalories)
        assertTrue(total.coverage > 0.9f)
    }

    @Test
    fun `a day where nothing was measured reports unknown`() {
        val total = listOf(item(100), item(200)).carbsTotal()

        assertTrue(total.isUnknown)
        assertFalse(total.isPartial)
    }

    @Test
    fun `a mostly unmeasured day reports partial, not a confident number`() {
        val total = listOf(item(100, 20.0), item(900)).carbsTotal()

        assertFalse(total.isUnknown)
        assertTrue(total.isPartial)
        assertEquals(20.0, total.grams, 1e-9)
    }

    @Test
    fun `a fully measured day is neither unknown nor partial`() {
        val total = listOf(item(100, 20.0), item(200, 30.0)).carbsTotal()

        assertFalse(total.isUnknown)
        assertFalse(total.isPartial)
        assertEquals(50.0, total.grams, 1e-9)
    }

    @Test
    fun `an empty day does not divide by zero`() {
        val total = emptyList<MealItem>().carbsTotal()

        assertEquals(0f, total.coverage, 0f)
        assertTrue(total.isUnknown)
    }

    @Test
    fun `merging per-meal totals keeps both grams and coverage`() {
        val merged = listOf(
            MacroTotal(grams = 20.0, coveredCalories = 100, totalCalories = 100),
            MacroTotal(grams = 5.0, coveredCalories = 0, totalCalories = 400),
        ).merge()

        assertEquals(25.0, merged.grams, 1e-9)
        assertEquals(100, merged.coveredCalories)
        assertEquals(500, merged.totalCalories)
        assertTrue(merged.isPartial)
    }

    @Test
    fun `a saved meal refuses a total unless every row knew its figure`() {
        // A diary total can say "of what was measured" because coverage is
        // shown beside it. A saved meal becomes the measurement, so a partial
        // sum stored there understates it every time it is logged again.
        assertNull(listOf(item(100, 20.0), item(200)).knownSumIfComplete { it.carbsG })
        assertEquals(
            50.0,
            listOf(item(100, 20.0), item(200, 30.0)).knownSumIfComplete { it.carbsG }!!,
            1e-9,
        )
        assertNull(emptyList<MealItem>().knownSumIfComplete { it.carbsG })
    }

    @Test
    fun `rescaling a portion never turns unknown into a number`() {
        val unmeasured = MealItem(name = "אורז", quantity = 100.0, unit = "גרם", calories = 130)

        val doubled = unmeasured.scaledTo(unmeasured, 200.0)

        assertEquals(260, doubled.calories)
        assertNull(doubled.carbsG)
    }

    @Test
    fun `rescaling a known figure scales it`() {
        val rice = MealItem(
            name = "אורז", quantity = 100.0, unit = "גרם", calories = 130, carbsG = 28.0,
        )

        val doubled = rice.scaledTo(rice, 200.0)

        assertEquals(56.0, doubled.carbsG!!, 1e-9)
    }
}

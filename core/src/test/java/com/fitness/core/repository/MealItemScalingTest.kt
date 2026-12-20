package com.fitness.core.repository

import com.fitness.core.model.MealItem
import org.junit.Assert.assertEquals
import org.junit.Test

class MealItemScalingTest {

    private val egg = MealItem(
        name = "ביצה",
        quantity = 1.0,
        unit = "יחידה",
        calories = 78,
        proteinG = 6.0,
    )

    private val rice = MealItem(
        name = "אורז",
        quantity = 100.0,
        unit = "גרם",
        calories = 130,
        proteinG = 2.7,
    )

    @Test
    fun `doubling the quantity doubles the values`() {
        val scaled = egg.scaledTo(egg, 2.0)
        assertEquals(2.0, scaled.quantity, 0.001)
        assertEquals(156, scaled.calories)
        assertEquals(12.0, scaled.proteinG, 0.001)
    }

    @Test
    fun `halving the quantity halves the values`() {
        val scaled = egg.scaledTo(egg, 0.5)
        assertEquals(39, scaled.calories)
        assertEquals(3.0, scaled.proteinG, 0.001)
    }

    @Test
    fun `scaling a weight-based item works off its own base`() {
        val scaled = rice.scaledTo(rice, 150.0)
        assertEquals(150.0, scaled.quantity, 0.001)
        assertEquals(195, scaled.calories)
    }

    /**
     * The reason the anchor exists. Retyping 100 as 150 walks the field through
     * these intermediate values; every one of them must be computed from the
     * original 100/130, never from the previous (already rounded) result.
     */
    @Test
    fun `intermediate keystrokes do not accumulate rounding error`() {
        var current = rice
        listOf(10.0, 1.0, 15.0, 150.0).forEach { typed ->
            current = current.scaledTo(rice, typed)
        }
        assertEquals(195, current.calories)
        assertEquals(150.0, current.quantity, 0.001)
    }

    @Test
    fun `a zero anchor quantity leaves the values untouched`() {
        val broken = egg.copy(quantity = 0.0)
        val scaled = broken.scaledTo(broken, 5.0)
        assertEquals(5.0, scaled.quantity, 0.001)
        assertEquals(78, scaled.calories)
        assertEquals(6.0, scaled.proteinG, 0.001)
    }

    @Test
    fun `a negative quantity is clamped to zero`() {
        val scaled = egg.scaledTo(egg, -3.0)
        assertEquals(0.0, scaled.quantity, 0.001)
        assertEquals(0, scaled.calories)
        assertEquals(0.0, scaled.proteinG, 0.001)
    }

    @Test
    fun `scaling from a corrected anchor uses the corrected values`() {
        // The user fixed the calories by hand; the row re-anchors, so the next
        // quantity change must build on 200, not on the original 78.
        val corrected = egg.copy(calories = 200)
        val scaled = corrected.scaledTo(corrected, 2.0)
        assertEquals(400, scaled.calories)
    }
}

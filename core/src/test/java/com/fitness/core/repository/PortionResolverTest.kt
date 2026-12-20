package com.fitness.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule the new add-meal screen is built on: the pick says which food, the
 * typed text says how much.
 */
class PortionResolverTest {

    /** Watermelon as the household measured it: 100 g is 30 kcal. */
    private fun watermelon(
        typedQuantity: Double?,
        typedUnit: String?,
        conversions: Map<String, Double> = emptyMap(),
    ) = PortionResolver.resolve(
        name = "אבטיח",
        calories = 30,
        proteinG = 0.6,
        savedQuantity = 100.0,
        savedUnit = "גרם",
        typedQuantity = typedQuantity,
        typedUnit = typedUnit,
        conversions = conversions,
    )

    @Test
    fun `picking a food without saying how much uses the saved measurement`() {
        val portion = watermelon(null, null) as Portion.Resolved

        assertEquals(100.0, portion.item.quantity, 1e-9)
        assertEquals("גרם", portion.item.unit)
        assertEquals(30, portion.item.calories)
    }

    @Test
    fun `the typed amount wins over the saved one`() {
        // The reported requirement: watermelon is saved at 100 g, the user ate
        // 50, and picking it from the list must not force 100 onto them.
        val portion = watermelon(50.0, "גרם") as Portion.Resolved

        assertEquals(50.0, portion.item.quantity, 1e-9)
        assertEquals(15, portion.item.calories)
        assertEquals(0.3, portion.item.proteinG, 1e-9)
    }

    @Test
    fun `an amount with no unit is read in the saved unit`() {
        val portion = watermelon(200.0, null) as Portion.Resolved

        assertEquals(200.0, portion.item.quantity, 1e-9)
        assertEquals(60, portion.item.calories)
    }

    @Test
    fun `a plural spelling of the saved unit still scales`() {
        val rice = PortionResolver.resolve(
            name = "אורז", calories = 200, proteinG = 4.0,
            savedQuantity = 1.0, savedUnit = "כף",
            typedQuantity = 3.0, typedUnit = "כפות",
        ) as Portion.Resolved

        assertEquals(600, rice.item.calories)
    }

    @Test
    fun `a unit the food is not measured in asks to be taught`() {
        val portion = watermelon(2.0, "כוס")

        assertTrue(portion is Portion.NeedsConversion)
        portion as Portion.NeedsConversion
        assertEquals("אבטיח", portion.food)
        assertEquals("כוס", portion.typedUnit)
        assertEquals("גרם", portion.savedUnit)
        assertEquals(2.0, portion.typedQuantity, 1e-9)
    }

    @Test
    fun `once taught, the conversion is free forever`() {
        // One cup of watermelon is 150 g, so two cups against a 100 g
        // measurement is three times the saved figures.
        val portion = watermelon(2.0, "כוס", conversions = mapOf("כוס" to 150.0)) as Portion.Resolved

        assertEquals(90, portion.item.calories)
        // Labelled in what the user actually ate, not in grams.
        assertEquals(2.0, portion.item.quantity, 1e-9)
        assertEquals("כוס", portion.item.unit)
    }

    @Test
    fun `a learned conversion is found through a plural spelling`() {
        val portion = watermelon(1.0, "כוסות", conversions = mapOf("כוס" to 150.0)) as Portion.Resolved

        assertEquals(45, portion.item.calories)
    }

    @Test
    fun `a saved entry with no measured amount treats one as the baseline`() {
        val egg = PortionResolver.resolve(
            name = "ביצה", calories = 70, proteinG = 6.0,
            savedQuantity = null, savedUnit = null,
            typedQuantity = 2.0, typedUnit = null,
        ) as Portion.Resolved

        assertEquals(140, egg.item.calories)
        assertEquals("יחידה", egg.item.unit)
    }

    @Test
    fun `a nonsensical saved amount does not divide by zero`() {
        val portion = PortionResolver.resolve(
            name = "משהו", calories = 100, proteinG = 1.0,
            savedQuantity = 0.0, savedUnit = "גרם",
            typedQuantity = 2.0, typedUnit = "גרם",
        ) as Portion.Resolved

        assertTrue(portion.item.calories.toDouble().isFinite())
        assertEquals(200, portion.item.calories)
    }
}

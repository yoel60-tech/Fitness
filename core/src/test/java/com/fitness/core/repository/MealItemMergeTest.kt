package com.fitness.core.repository

import com.fitness.core.model.MealItem
import org.junit.Assert.assertEquals
import org.junit.Test

class MealItemMergeTest {

    private fun item(name: String, calories: Int) =
        MealItem(name = name, quantity = 1.0, unit = "יחידה", calories = calories)

    @Test
    fun `the same food from both halves appears once`() {
        // The reported case: watermelon recognised from the saved items, then
        // named again in the answer to the AI's clarifying question.
        val merged = mergeMealItems(
            exact = listOf(item("אבטיח", 18)),
            estimated = listOf(item("אבטיח", 30)),
        )
        assertEquals(1, merged.size)
    }

    @Test
    fun `the measured numbers win over the estimated ones`() {
        val merged = mergeMealItems(
            exact = listOf(item("אבטיח", 18)),
            estimated = listOf(item("אבטיח", 30)),
        )
        assertEquals(18, merged.single().calories)
    }

    @Test
    fun `a food only the AI knew is kept`() {
        val merged = mergeMealItems(
            exact = listOf(item("אבטיח", 18)),
            estimated = listOf(item("שוקולד", 210)),
        )
        assertEquals(listOf("אבטיח", "שוקולד"), merged.map { it.name })
    }

    @Test
    fun `matching ignores punctuation and spacing`() {
        val merged = mergeMealItems(
            exact = listOf(item("חלב סויה", 60)),
            estimated = listOf(item("חלב  סויה!", 80)),
        )
        assertEquals(1, merged.size)
    }

    @Test
    fun `either half being empty changes nothing`() {
        assertEquals(1, mergeMealItems(listOf(item("אבטיח", 18)), emptyList()).size)
        assertEquals(1, mergeMealItems(emptyList(), listOf(item("אבטיח", 30))).size)
    }

    @Test
    fun `a blank name is not treated as a collision`() {
        // Empty rows are placeholders the user is still filling in; two of them
        // are not the same food.
        val merged = mergeMealItems(listOf(item("", 0)), listOf(item("", 0)))
        assertEquals(2, merged.size)
    }
}

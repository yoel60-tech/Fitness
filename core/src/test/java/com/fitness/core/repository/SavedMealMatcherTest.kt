package com.fitness.core.repository

import com.fitness.core.model.SavedMeal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedMealMatcherTest {

    private fun meal(name: String, calories: Int = 200, protein: Double = 30.0) =
        SavedMeal(id = name, ownerId = "u", name = name, calories = calories, proteinG = protein)

    private val shake = meal("שייק חלבון", calories = 250, protein = 32.0)
    private val omelette = meal("חביתה", calories = 180, protein = 14.0)
    private val meals = listOf(shake, omelette)

    @Test
    fun `matches an exact name`() {
        val match = SavedMealMatcher.match("שייק חלבון", meals)
        assertEquals(shake, match?.meal)
        assertEquals(1.0, match?.quantity)
    }

    @Test
    fun `ignores the words people wrap a meal name in`() {
        val match = SavedMealMatcher.match("אכלתי היום חביתה", meals)
        assertEquals(omelette, match?.meal)
    }

    @Test
    fun `reads a leading digit as the number of portions`() {
        val match = SavedMealMatcher.match("2 שייק חלבון", meals)
        assertEquals(shake, match?.meal)
        assertEquals(2.0, match?.quantity)
    }

    @Test
    fun `reads a Hebrew number word as the number of portions`() {
        assertEquals(2.0, SavedMealMatcher.match("שתי חביתה", meals)?.quantity)
        assertEquals(0.5, SavedMealMatcher.match("חצי שייק חלבון", meals)?.quantity)
    }

    @Test
    fun `punctuation and niqqud do not defeat a match`() {
        assertEquals(omelette, SavedMealMatcher.match("חֲבִיתָה!", meals)?.meal)
    }

    @Test
    fun `prefers the longest name when one contains another`() {
        val withShorter = meals + meal("שייק", calories = 90, protein = 2.0)
        assertEquals(shake, SavedMealMatcher.match("שייק חלבון", withShorter)?.meal)
    }

    @Test
    fun `refuses to guess between two equally plausible meals`() {
        val twins = listOf(meal("סלט ירוק"), meal("סלט אדום"))
        assertNull(SavedMealMatcher.match("סלט", twins))
    }

    @Test
    fun `typing part of a multi-word name does not match it`() {
        // The real case this came from: a saved meal "נאמס דפי אורז", where
        // both "אורז" and "דפי אורז" name only an ingredient of the dish
        // rather than the dish. Neither selects it; the full name still does,
        // with or without words around it.
        val nems = meal("נאמס דפי אורז", calories = 320, protein = 12.0)
        assertNull(SavedMealMatcher.match("אורז", listOf(nems)))
        assertNull(SavedMealMatcher.match("דפי אורז", listOf(nems)))
        assertEquals(nems, SavedMealMatcher.match("נאמס דפי אורז", listOf(nems))?.meal)
        assertEquals(nems, SavedMealMatcher.match("אכלתי נאמס דפי אורז בערב", listOf(nems))?.meal)
    }

    @Test
    fun `a name that merely contains the typed word is not a match`() {
        // Reported from real use: typing "אורז" selected a saved "דפי אורז",
        // which is a completely different food. Naming part of something is
        // not naming it.
        val ricePaper = meal("דפי אורז", calories = 30, protein = 0.5)
        assertNull(SavedMealMatcher.match("אורז", listOf(ricePaper)))
    }

    @Test
    fun `the saved name must appear as whole words, not as a substring`() {
        val rice = meal("אורז", calories = 130, protein = 2.7)
        assertNull(SavedMealMatcher.match("מאורז", listOf(rice)))
    }

    @Test
    fun `extra words around a full saved name still match`() {
        // The supported direction: everything the saved meal is named is
        // present, plus words that only describe it.
        assertEquals(shake, SavedMealMatcher.match("שייק חלבון גדול", meals)?.meal)
    }

    @Test
    fun `a short saved name is matched inside a longer sentence`() {
        // Used to be blocked by a minimum-length guard that whole-word
        // matching made unnecessary.
        val tea = meal("תה", calories = 2, protein = 0.0)
        assertEquals(tea, SavedMealMatcher.match("תה עם לימון", listOf(tea))?.meal)
    }

    @Test
    fun `returns nothing for food that was never saved`() {
        assertNull(SavedMealMatcher.match("פיצה משפחתית", meals))
    }

    @Test
    fun `returns nothing when there is nothing to match against`() {
        assertNull(SavedMealMatcher.match("שייק חלבון", emptyList()))
    }

    @Test
    fun `returns nothing when the text is only filler`() {
        assertNull(SavedMealMatcher.match("אכלתי היום", meals))
    }

    @Test
    fun `scales the logged item by the number of portions`() {
        val item = SavedMealMatcher.match("2 שייק חלבון", meals)!!.toMealItem()
        assertEquals(500, item.calories)
        assertEquals(64.0, item.proteinG, 0.001)
        assertEquals(2.0, item.quantity, 0.001)
    }

    @Test
    fun `a half portion halves the numbers`() {
        val item = SavedMealMatcher.match("חצי חביתה", meals)!!.toMealItem()
        assertEquals(90, item.calories)
        assertEquals(7.0, item.proteinG, 0.001)
    }
}

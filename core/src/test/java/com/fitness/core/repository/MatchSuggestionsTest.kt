package com.fitness.core.repository

import com.fitness.core.model.SavedItem
import com.fitness.core.model.SavedMeal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchSuggestionsTest {

    private fun item(
        name: String,
        calories: Int = 100,
        protein: Double = 5.0,
        quantity: Double? = null,
        unit: String? = null,
    ) = SavedItem(
        id = name,
        ownerId = "u",
        name = name,
        calories = calories,
        proteinG = protein,
        defaultQuantity = quantity,
        defaultUnit = unit,
    )

    private fun meal(name: String, calories: Int = 200, protein: Double = 30.0) =
        SavedMeal(id = name, ownerId = "u", name = name, calories = calories, proteinG = protein)

    private val nems = meal("נאמס דפי אורז", calories = 320, protein = 12.0)
    private val ricePaper = item("דפי אורז", calories = 30, protein = 0.5)

    private fun suggest(text: String, meals: List<SavedMeal> = emptyList(), items: List<SavedItem> = emptyList()) =
        MatchSuggestions.forText(text, meals, items)

    @Test
    fun `offers the saved names that contain what was typed`() {
        // The case this exists for: "אורז" is too little to select either of
        // these outright, but both are worth putting in front of the user.
        val names = suggest("אורז", meals = listOf(nems), items = listOf(ricePaper)).map { it.label }
        assertEquals(listOf("דפי אורז", "נאמס דפי אורז"), names)
    }

    @Test
    fun `offers nothing when nothing saved is related`() {
        assertTrue(suggest("פיצה", meals = listOf(nems), items = listOf(ricePaper)).isEmpty())
    }

    @Test
    fun `does not offer a name that was typed in full`() {
        // That is a real match, handled before suggestions are ever asked for.
        assertTrue(suggest("דפי אורז", items = listOf(ricePaper)).isEmpty())
    }

    @Test
    fun `matches whole words only`() {
        // "אורז" is a substring of "מאורז" but has nothing to do with it.
        assertTrue(suggest("מאורז", meals = listOf(nems)).isEmpty())
    }

    @Test
    fun `carries the numbers each suggestion would log`() {
        val suggestion = suggest("אורז", items = listOf(ricePaper)).single()
        assertEquals(30, suggestion.calories)
        assertEquals(0.5, suggestion.proteinG, 0.001)
        assertEquals("דפי אורז", suggestion.item.name)
    }

    @Test
    fun `a typed amount scales the suggestion`() {
        // Rice measured per 100 g: asking for 200 of it offers double.
        val rice = item("אורז לבן", calories = 130, protein = 2.7, quantity = 100.0, unit = "גרם")
        val suggestion = suggest("200 אורז", items = listOf(rice)).single()
        assertEquals(260, suggestion.calories)
        assertEquals(200.0, suggestion.item.quantity, 0.001)
    }

    @Test
    fun `a typed portion count scales a suggested meal`() {
        val suggestion = suggest("2 אורז", meals = listOf(nems)).single()
        assertEquals(640, suggestion.calories)
    }

    @Test
    fun `handles a plural of the typed word`() {
        val egg = item("ביצה קשה", calories = 78, protein = 6.0)
        assertEquals(listOf("ביצה קשה"), suggest("ביצים", items = listOf(egg)).map { it.label })
    }

    @Test
    fun `offers nothing for empty or number-only text`() {
        assertTrue(suggest("", items = listOf(ricePaper)).isEmpty())
        assertTrue(suggest("200", items = listOf(ricePaper)).isEmpty())
    }

    @Test
    fun `shows the shortest names first`() {
        // Fewer extra words means closer to what was actually typed.
        val long = meal("נאמס דפי אורז עם ירקות", calories = 400, protein = 15.0)
        val names = suggest("אורז", meals = listOf(long, nems), items = listOf(ricePaper)).map { it.label }
        assertEquals(listOf("דפי אורז", "נאמס דפי אורז", "נאמס דפי אורז עם ירקות"), names)
    }
}

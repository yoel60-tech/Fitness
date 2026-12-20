package com.fitness.core.repository

import com.fitness.core.model.SavedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A number written as a weight must never be read as part of a food's name.
 *
 * Saved names are allowed to contain digits — "לחם 180 גרם" is a perfectly
 * ordinary thing to save — and the matcher normalises digits like any other
 * character. So the 180 in "180 גרם קוטג׳" could match the 180 in the saved
 * name, swallowing the quantity and offering the wrong food.
 */
class SavedItemNumberClashTest {

    private val breadWithNumber = SavedItem(
        id = "bread", ownerId = "u", name = "לחם 180 גרם",
        calories = 480, proteinG = 16.0,
    )
    private val cottage = SavedItem(
        id = "cottage", ownerId = "u", name = "קוטג׳",
        calories = 96, proteinG = 11.0,
        defaultQuantity = 100.0, defaultUnit = "גרם",
    )

    @Test
    fun `a written weight does not match a saved name that contains that number`() {
        val result = SavedItemExtractor.extractBySegments(
            "180 גרם קוטג׳",
            listOf(breadWithNumber, cottage),
        )
        assertEquals(listOf("קוטג׳"), result.items.map { it.item.name })
    }

    @Test
    fun `the weight still reaches the food it belongs to`() {
        val result = SavedItemExtractor.extractBySegments(
            "180 גרם קוטג׳",
            listOf(breadWithNumber, cottage),
        )
        assertEquals(180.0, result.items.single().amount)
        assertEquals(173, result.items.single().toMealItem().calories)
    }

    @Test
    fun `a saved name with a number is still found when it is actually named`() {
        // The guard must not make these items unreachable — typing the name
        // has to keep working.
        val result = SavedItemExtractor.extractBySegments(
            "לחם 180 גרם",
            listOf(breadWithNumber, cottage),
        )
        assertEquals(listOf("לחם 180 גרם"), result.items.map { it.item.name })
    }

    @Test
    fun `a weight before an unknown food leaves the food for the AI`() {
        val result = SavedItemExtractor.extractBySegments(
            "180 גרם סלמון",
            listOf(breadWithNumber),
        )
        assertTrue(result.items.isEmpty())
        assertTrue(result.remainder, result.remainder.contains("סלמון"))
    }

    @Test
    fun `a bare number is not offered as a suggestion`() {
        val suggestions = MatchSuggestions.forText(
            "180 גרם",
            savedMeals = emptyList(),
            savedItems = listOf(breadWithNumber),
        )
        assertTrue(suggestions.map { it.label }.toString(), suggestions.isEmpty())
    }
}

/**
 * Measurements name no food, so nothing may be offered on the strength of one.
 */
class MeasurementSuggestionTest {

    private fun item(name: String) =
        SavedItem(id = name, ownerId = "u", name = name, calories = 100, proteinG = 5.0)

    private val breadWithNumber = item("לחם 180 גרם")
    private val riceCup = item("אורז כוס")

    @Test
    fun `a unit word alone offers nothing`() {
        // The reported case: "180 גרם" suggested every saved name containing
        // "גרם", so a weight was enough to pick a food.
        assertTrue(
            MatchSuggestions.forText("180 גרם", emptyList(), listOf(breadWithNumber)).isEmpty(),
        )
        assertTrue(MatchSuggestions.forText("כוס", emptyList(), listOf(riceCup)).isEmpty())
    }

    @Test
    fun `a number alone offers nothing`() {
        assertTrue(MatchSuggestions.forText("180", emptyList(), listOf(breadWithNumber)).isEmpty())
    }

    @Test
    fun `a real name beside a measurement still offers`() {
        // The measurement is dropped, the name is not.
        val suggestions = MatchSuggestions.forText(
            "200 גרם אורז",
            emptyList(),
            listOf(item("אורז מלא")),
        )
        assertEquals(listOf("אורז מלא"), suggestions.map { it.label })
    }

    @Test
    fun `a name made only of measurements is unreachable, and that is correct`() {
        // Someone could save an item literally called "כוס". Nothing can
        // distinguish typing it from typing a unit, so it is left alone rather
        // than offered on every measured entry.
        assertTrue(MatchSuggestions.forText("כוס", emptyList(), listOf(item("כוס"))).isEmpty())
    }
}

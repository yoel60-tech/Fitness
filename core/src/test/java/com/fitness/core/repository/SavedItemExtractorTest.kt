package com.fitness.core.repository

import com.fitness.core.model.SavedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedItemExtractorTest {

    private fun item(name: String, calories: Int = 100, protein: Double = 5.0) =
        SavedItem(id = name, ownerId = "u", name = name, calories = calories, proteinG = protein)

    private val pita = item("פיתה", calories = 165, protein = 5.0)
    private val egg = item("ביצה", calories = 78, protein = 6.0)
    private val soyMilk = item("חלב סויה", calories = 60, protein = 3.0)
    private val milk = item("חלב", calories = 60, protein = 3.0)

    @Test
    fun `finds one saved item inside a longer sentence`() {
        val result = SavedItemExtractor.extract("פיתה עם חומוס וסלט", listOf(pita))
        // No number was written, so the amount is null — one whole base
        // portion, whatever that base happens to be.
        assertEquals(listOf(SavedItemMatch(pita, null)), result.items)
        assertEquals("עם חומוס וסלט", result.remainder)
    }

    @Test
    fun `finds two saved items from the same sentence`() {
        val result = SavedItemExtractor.extract("פיתה עם ביצה וסלט", listOf(pita, egg))
        assertEquals(2, result.items.size)
        assertTrue(result.items.any { it.item == pita })
        assertTrue(result.items.any { it.item == egg })
        assertEquals("עם וסלט", result.remainder)
    }

    @Test
    fun `reads a quantity immediately before an embedded item`() {
        // "2 פיתה" rather than the grammatical plural "2 פיתות" — matching is
        // exact-token, so this isolates the quantity logic from that limitation.
        val result = SavedItemExtractor.extract("אכלתי 2 פיתה עם חומוס", listOf(pita))
        assertEquals(2.0, result.items.single().amount!!, 0.001)
        assertEquals("אכלתי עם חומוס", result.remainder)
    }

    @Test
    fun `a sentence entirely made of saved items has an empty remainder`() {
        val result = SavedItemExtractor.extract("פיתה וביצה", listOf(pita, egg))
        assertEquals(2, result.items.size)
        assertEquals("", result.remainder)
        assertTrue(!result.hasRemainder)
    }

    @Test
    fun `nothing recognised leaves the remainder unchanged`() {
        val result = SavedItemExtractor.extract("פיצה משפחתית עם זיתים", listOf(pita, egg))
        assertEquals(emptyList<SavedItemMatch>(), result.items)
        assertEquals("פיצה משפחתית עם זיתים", result.remainder)
    }

    @Test
    fun `no saved items at all returns the original text untouched`() {
        val result = SavedItemExtractor.extract("פיתה עם חומוס", emptyList())
        assertEquals(emptyList<SavedItemMatch>(), result.items)
        assertEquals("פיתה עם חומוס", result.remainder)
    }

    @Test
    fun `prefers the longer two-word name over the shorter one it contains`() {
        val result = SavedItemExtractor.extract("שתיתי כוס חלב סויה קר", listOf(milk, soyMilk))
        assertEquals(soyMilk, result.items.single().item)
        assertEquals("שתיתי כוס קר", result.remainder)
    }

    @Test
    fun `refuses to guess between two items sharing a name`() {
        val twinA = item("סלט ירוק", calories = 50)
        val twinB = SavedItem(id = "other-id", ownerId = "u2", name = "סלט ירוק", calories = 200)
        val result = SavedItemExtractor.extract("סלט ירוק גדול", listOf(twinA, twinB))
        assertEquals(emptyList<SavedItemMatch>(), result.items)
        assertEquals("סלט ירוק גדול", result.remainder)
    }

    @Test
    fun `recognises an item fused with a leading vav meaning and`() {
        // Hebrew writes "pita and egg" as one word for "and-egg" — "פיתה
        // וביצה", not "פיתה ו ביצה". Without stripping the ו, "וביצה" would
        // never equal the saved item's own name "ביצה".
        val result = SavedItemExtractor.extract("פיתה וביצה", listOf(pita, egg))
        assertEquals(2, result.items.size)
        assertTrue(result.items.any { it.item == egg })
    }

    @Test
    fun `punctuation does not defeat a match`() {
        val result = SavedItemExtractor.extract("פיתה, חומוס וטחינה", listOf(pita))
        assertEquals(pita, result.items.single().item)
    }

    // ---- extractBySegments: the comma contract ----

    private val spelt = item("פיתה כוסמין", calories = 246, protein = 10.0)

    @Test
    fun `every comma segment recognised means nothing goes to the AI`() {
        val result = SavedItemExtractor.extractBySegments("פיתה, ביצה", listOf(pita, egg))
        assertEquals(2, result.items.size)
        assertEquals("", result.remainder)
    }

    @Test
    fun `only the unrecognised segment is left for the AI`() {
        val result = SavedItemExtractor.extractBySegments(
            "חצי פיתה כוסמין, קפה שחור",
            listOf(spelt),
        )
        assertEquals(spelt, result.items.single().item)
        assertEquals(0.5, result.items.single().amount!!, 0.001)
        assertEquals("קפה שחור", result.remainder)
    }

    @Test
    fun `a leading count applies to the whole segment`() {
        val result = SavedItemExtractor.extractBySegments("2 פיתה, קפה", listOf(pita))
        assertEquals(2.0, result.items.single().amount!!, 0.001)
        assertEquals("קפה", result.remainder)
    }

    @Test
    fun `a plural is recognised as its saved singular`() {
        val result = SavedItemExtractor.extractBySegments("2 ביצים", listOf(egg))
        assertEquals(egg, result.items.single().item)
        assertEquals(2.0, result.items.single().amount!!, 0.001)
        assertEquals("", result.remainder)
    }

    @Test
    fun `a segment naming nothing known survives word for word`() {
        val result = SavedItemExtractor.extractBySegments("פיצה עם זיתים", listOf(pita, egg))
        assertEquals(emptyList<SavedItemMatch>(), result.items)
        assertEquals("פיצה עם זיתים", result.remainder)
    }

    @Test
    fun `falls back to an embedded scan when a segment is a whole phrase`() {
        // No comma between "פיתה" and the rest — the whole-segment match fails,
        // so the embedded scan has to carry it.
        val result = SavedItemExtractor.extractBySegments("פיתה עם חומוס", listOf(pita))
        assertEquals(pita, result.items.single().item)
        assertEquals("עם חומוס", result.remainder)
    }

    @Test
    fun `two saved items with the same name are left for the AI`() {
        val twinA = item("סלט ירוק", calories = 50)
        val twinB = SavedItem(id = "other", ownerId = "u2", name = "סלט ירוק", calories = 200)
        val result = SavedItemExtractor.extractBySegments("סלט ירוק", listOf(twinA, twinB))
        assertEquals(emptyList<SavedItemMatch>(), result.items)
        assertEquals("סלט ירוק", result.remainder)
    }

    @Test
    fun `scales calories and protein by the recognised quantity`() {
        // Matching is exact-token, not plural-aware (same as SavedMealMatcher) —
        // "2 ביצה" rather than the grammatical "2 ביצים" is deliberate here,
        // to isolate the scaling math from that known limitation.
        val match = SavedItemExtractor.extract("2 ביצה", listOf(egg)).items.single()
        val mealItem = match.toMealItem()
        assertEquals(156, mealItem.calories)
        assertEquals(12.0, mealItem.proteinG, 0.001)
        assertEquals(2.0, mealItem.quantity, 0.001)
    }

    // ---- weight-based items, where the written number is not a multiplier ----

    private val rice = SavedItem(
        id = "rice",
        ownerId = "u",
        name = "אורז",
        calories = 130,
        proteinG = 2.7,
        defaultQuantity = 100.0,
        defaultUnit = "גרם",
    )

    @Test
    fun `a number for a weight item is an amount in its own unit, not a multiplier`() {
        val match = SavedItemExtractor.extractBySegments("200 אורז", listOf(rice)).items.single()
        val mealItem = match.toMealItem()
        // 200g against a 100g base is twice the numbers — not two hundred times.
        assertEquals(260, mealItem.calories)
        assertEquals(200.0, mealItem.quantity, 0.001)
        assertEquals("גרם", mealItem.unit)
    }

    @Test
    fun `the item's own unit between the number and the name is stepped over`() {
        val result = SavedItemExtractor.extractBySegments("200 גרם אורז", listOf(rice))
        assertEquals(260, result.items.single().toMealItem().calories)
        assertEquals("", result.remainder)
    }

    @Test
    fun `an amount smaller than the base scales down`() {
        // The base is a measuring convention, not a minimum: 30g of a 100g/130
        // kcal item is 39, and the logged quantity is the 30 that was written.
        val mealItem = SavedItemExtractor.extractBySegments("30 גרם אורז", listOf(rice))
            .items.single().toMealItem()
        assertEquals(39, mealItem.calories)
        assertEquals(30.0, mealItem.quantity, 0.001)
        assertEquals("גרם", mealItem.unit)
    }

    @Test
    fun `a weight item with no number logs one whole base portion`() {
        val match = SavedItemExtractor.extractBySegments("אורז", listOf(rice)).items.single()
        val mealItem = match.toMealItem()
        assertEquals(130, mealItem.calories)
        assertEquals(100.0, mealItem.quantity, 0.001)
    }

    @Test
    fun `the unit is only stepped over when it belongs to that item`() {
        // "כוס" is not rice's unit, so it must stay in the remainder rather than
        // being swallowed to reach the number behind it.
        val result = SavedItemExtractor.extractBySegments("2 כוס אורז", listOf(rice))
        assertEquals(rice, result.items.single().item)
        assertTrue(result.remainder.contains("כוס"))
    }

    @Test
    fun `an embedded weight item still reads its amount through the unit word`() {
        val result = SavedItemExtractor.extract("אכלתי 200 גרם אורז בצהריים", listOf(rice))
        assertEquals(260, result.items.single().toMealItem().calories)
        assertEquals("אכלתי בצהריים", result.remainder)
    }
}

class SavedItemExtractorForwardAmountTest {

    private val melon = SavedItem(
        id = "melon", ownerId = "u", name = "אבטיח",
        calories = 30, proteinG = 0.6,
        defaultQuantity = 100.0, defaultUnit = "גרם",
    )
    private val pita = SavedItem(
        id = "pita", ownerId = "u", name = "פיתה",
        calories = 165, proteinG = 5.0,
    )
    private val egg = SavedItem(
        id = "egg", ownerId = "u", name = "ביצה",
        calories = 78, proteinG = 6.0,
    )

    @Test
    fun `an amount written after the food is read`() {
        // The reported case: this used to log a whole 100g portion and send
        // "60 גרם" to the AI as a separate, unanswerable question.
        val result = SavedItemExtractor.extractBySegments("אבטיח 60 גרם", listOf(melon))
        val item = result.items.single().toMealItem()
        assertEquals(18, item.calories)
        assertEquals(60.0, item.quantity, 0.001)
        assertEquals("", result.remainder)
    }

    @Test
    fun `an amount after the food with no unit word is read`() {
        val result = SavedItemExtractor.extractBySegments("אבטיח 60", listOf(melon))
        assertEquals(18, result.items.single().toMealItem().calories)
        assertEquals("", result.remainder)
    }

    @Test
    fun `a number belonging to the next food is not stolen`() {
        // "פיתה 2 ביצים" — the 2 is the eggs', and taking it would log two
        // pitas and one egg.
        val result = SavedItemExtractor.extractBySegments("פיתה 2 ביצים", listOf(pita, egg))
        val byName = result.items.associate { it.item.name to it.amount }
        assertEquals(null, byName["פיתה"])
        assertEquals(2.0, byName["ביצה"])
    }

    @Test
    fun `a leading amount still wins over a trailing one`() {
        // "200 גרם אבטיח 60" is contradictory; the leading form is the one
        // the extractor has always honoured, so it stays authoritative.
        val result = SavedItemExtractor.extractBySegments("200 גרם אבטיח", listOf(melon))
        assertEquals(200.0, result.items.single().amount)
    }

    @Test
    fun `a trailing word that is not the unit blocks the amount`() {
        // "אבטיח 3 כוסות" is not 3 of this item's grams, so it is left to the
        // AI rather than guessed at.
        val result = SavedItemExtractor.extractBySegments("אבטיח 3 כוסות", listOf(melon))
        assertEquals(null, result.items.single().amount)
        assertTrue(result.remainder.contains("כוסות"))
    }
}

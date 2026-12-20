package com.fitness.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodUnitsTest {

    @Test
    fun `a plural is stored as the singular the picker offers`() {
        // The extractor steps over a saved entry's own unit by exact comparison,
        // so "כפות" stored against "כף" typed would silently stop matching.
        assertEquals("כף", FoodUnits.canonical("כפות"))
        assertEquals("כוס", FoodUnits.canonical("כוסות"))
        assertEquals("גרם", FoodUnits.canonical("גרמים"))
    }

    @Test
    fun `an abbreviation resolves to the full word`() {
        assertEquals("גרם", FoodUnits.canonical("גר"))
        assertEquals("גרם", FoodUnits.canonical("ג"))
        assertEquals("מ\"ל", FoodUnits.canonical("מל"))
    }

    @Test
    fun `a unit nobody listed passes through untouched`() {
        // The list is what the picker offers first, not a gate. An Israeli
        // kitchen says "לאפה", and refusing it would lose a real portion.
        assertEquals("לאפה", FoodUnits.canonical("לאפה"))
        assertEquals("צנצנת", FoodUnits.canonical("צנצנת"))
    }

    @Test
    fun `whitespace is trimmed but nothing else is invented`() {
        assertEquals("גרם", FoodUnits.canonical("  גרם  "))
        assertEquals("", FoodUnits.canonical("   "))
    }

    @Test
    fun `two spellings of the same measure compare equal`() {
        assertTrue(FoodUnits.sameUnit("כף", "כפות"))
        assertTrue(FoodUnits.sameUnit("מל", "מ\"ל"))
        assertFalse(FoodUnits.sameUnit("כף", "כפית"))
        // Blank is not a unit, so it matches nothing — including other blanks.
        assertFalse(FoodUnits.sameUnit("", "גרם"))
        assertFalse(FoodUnits.sameUnit(null, null))
    }

    @Test
    fun `every offered unit survives a round trip through canonical`() {
        FoodUnits.COMMON.forEach {
            assertEquals("$it is not its own canonical form", it, FoodUnits.canonical(it))
        }
    }

    @Test
    fun `the measure vocabulary still covers what the matcher relied on`() {
        // These came from HebrewFoodText before the list moved; the negative
        // filter that drops units from suggestions depends on all of them.
        listOf("גרם", "גר", "ג", "קג", "קילו", "מל", "ליטר", "כוס", "כוסות",
            "כף", "כפות", "כפית", "כפיות", "יחידה", "יחידות", "מנה", "מנות",
            "פרוסה", "פרוסות", "חתיכה", "חתיכות")
            .forEach {
                assertTrue("$it stopped counting as a unit", FoodUnits.isMeasureWord(it))
            }
    }

    @Test
    fun `a food name is not a unit`() {
        assertFalse(FoodUnits.isMeasureWord("פיתה"))
        assertFalse(FoodUnits.isMeasureWord("אבוקדו"))
    }
}
